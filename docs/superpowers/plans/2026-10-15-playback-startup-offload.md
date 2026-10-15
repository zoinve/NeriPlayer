# 后台启动与过期 Offload 回调 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在当前 app 架构中移植 #477 的后台服务启动修复与过期音频响应回调过滤，作为选择性同步的第一个独立交付批次。

**Architecture:** 保留本地 PlayerManager、启动规划器和 Compose 入口。协调器不再依赖 UI 帧，显式保存失败请求；仅在恢复前台且窗口获得焦点时重试。音频回调执行时读取实时开关状态，过期事件不得重建音频链。

**Tech Stack:** Kotlin、Coroutines/StateFlow、Compose、Android Lifecycle、JUnit4、Mockito、Gradle 9.4.1；本批不新增依赖。

**Spec:** `docs/superpowers/specs/2026-10-15-selective-upstream-sync-design.md`；基线报告：`docs/reports/2026-10-15-selective-upstream-sync-report.md`。

## Global Constraints

- 本地：`07c05d68597ae34d89b5b3b804934451a4ac0d4f`。
- 上游：`0dfa1d90eff4aa53141e260f056ce999dc573b4d`。
- 实施期间不自动追随新的上游提交；需要扩大范围时先征求用户同意。
- Release `applicationId` 仍为 `com.zoinve.neriplayer`，namespace 不因移植变化。
- 不替换签名密钥或密码，不读取/记录秘密；升级安装仍需用户原有签名，Debug 构建不等于可覆盖正式版。
- 网易云服务端最近播放、周榜/总榜、播放结束上报与单曲循环上报全部保留。
- 保留默认线性进度条、可观察进度预测状态及封面歌词定制，不以复制上游播放页整体覆盖。
- 保留已修复的缓存描述符 JSON null 行为；上游已有等价修复，不重复移植。
- 保留 `_neri` 的现有 USB/崩溃处理职责与 16 KB 页面兼容，不因新增 DSP 破坏现有 native 库加载。
- 保留既有用户设置、账号状态、歌单、历史与文件，不为本次同步清空数据。
- 不自动引入上游 `.debug` 包名后缀或改变本地发布 ABI 策略；如验证隔离确有需要，单独说明并征得同意。
- 实施使用隔离的集成分支/worktree，保留原 master 作为可回退基线；不会自动合并回 master、推送或发布。设计文档提交与功能实现提交分开。
- 必要依赖只限于实现、编译或测试所必需的类型、接口、资源、清单项、JNI 保留规则与第三方库。每项需记录引入理由。
- 若发现必须迁移数据库/同步协议、整体模块化或重构无关导航才能继续，则暂停该批次，说明依赖与替代办法，不能自行扩大范围。

## Review Focus

1. 快速开关音频响应，旧 enabled/disabled 事件晚到：无论播放中或空闲，旧事件均不重建音频链（Task 1 真值表）。
2. 后台没有 UI 帧或请求强制前台启动：不能无限等帧，也不能套用普通本地命令的 450ms 延时（Task 2 时间断言）。
3. 系统拒绝启动，后续又恢复允许启动：请求保留，重试成功后清除，重复拒绝不忙循环（Task 2 拒绝/恢复测试）。
4. 延迟期间清空队列、关闭抢占焦点或停止前台播放：过期请求丢弃或重新规划，不复活旧服务意图（Task 2 失效测试）。
5. 本地播放服务已就绪：被动同步不重复启动，旧 pending 被清除（Task 2 被动同步测试）。

---

## 范围、来源与执行准备

只实现上游 `0a0f4787b7181f4f76cc6a8e76fab033deda61ed`（#477）的两项修复。本计划**不等于三类功能的全部实施计划**；DSP、歌词、其余播放稳定性与预测性返回仍按报告后续批次保留。

先对照固定上游最终版本检查这几个相关文件的后续修复，但不自动导入新架构：

```powershell
git show 0a0f4787 -- app/src/main/java/moe/ouom/neriplayer/core/startup/player/PlayerStartupServiceSyncCoordinator.kt app/src/main/java/moe/ouom/neriplayer/ui/NeriApp.kt
git show 0a0f4787 -- modules/playback/logic/src/main/java/moe/ouom/neriplayer/core/player/policy/offload/PlaybackAudioOffloadPolicy.kt modules/playback/runtime/src/main/java/moe/ouom/neriplayer/core/player/lifecycle/PlayerManagerLifecycleExtensions.kt
git log --oneline 0a0f4787..0dfa1d90 -- app/src/main/java/moe/ouom/neriplayer/core/startup/player/PlayerStartupServiceSyncCoordinator.kt
```

执行前使用 using-git-worktrees 技能建立隔离集成分支，检查工作树与子模块；不把已有未提交工作覆盖过去。worktree 的子模块及本地 SDK 配置须独立准备，不复制任何凭据。基线全量有 4 个已知失败，见报告；不禁用这些测试。

## File Structure

| 文件 | 职责 |
| --- | --- |
| `app/src/main/java/moe/ouom/neriplayer/core/player/policy/offload/PlaybackAudioOffloadPolicy.kt` | 纯函数，判断事件是否仍有效且值得更新 offload |
| `app/src/main/java/moe/ouom/neriplayer/core/player/lifecycle/PlayerManagerLifecycleExtensions.kt` | 回调协程执行时读取 AudioReactive.enabled，向纯策略传递快照 |
| `app/src/test/java/moe/ouom/neriplayer/core/player/policy/offload/PlaybackAudioOffloadPolicyTest.kt` | 保留原 PCM/流播放策略测试，添加 stale 回调真值表 |
| `app/src/main/java/moe/ouom/neriplayer/core/startup/player/PlayerStartupServiceSyncCoordinator.kt` | 请求、延时、失败暂存、重新规划与重试 |
| `app/src/main/java/moe/ouom/neriplayer/ui/NeriApp.kt` | 将现有 Boolean 服务启动结果返回协调器；RESUMED 且窗口聚焦时订阅 pending |
| `app/src/test/java/moe/ouom/neriplayer/core/startup/player/PlayerStartupServiceSyncCoordinatorTest.kt` | 注入启动结果和实时条件，测试协调器，无真实 Android 服务 |

只在现有大文件的指定接点修改，不重排整页 UI，不迁移上游模块。现有 `PlayerStartupServicePlanner`、`PlayerStartupServiceSyncPlanner` 和 `AudioPlayerService.startSyncService(...): Boolean` 可直接复用。

### Task 1: 拒绝过期 AudioReactive Offload 回调

**Files:**
- Modify: `app/src/main/java/moe/ouom/neriplayer/core/player/policy/offload/PlaybackAudioOffloadPolicy.kt:36-41`
- Modify: `app/src/main/java/moe/ouom/neriplayer/core/player/lifecycle/PlayerManagerLifecycleExtensions.kt:458-476`
- Test: `app/src/test/java/moe/ouom/neriplayer/core/player/policy/offload/PlaybackAudioOffloadPolicyTest.kt`
- Modify: `docs/reports/2026-10-15-selective-upstream-sync-report.md`（记录来源与实际结果）

**Interfaces:**
- Consumes: 现有 `AudioReactive.enabled: Boolean` 与 `AudioReactive.onEnabledChanged: ((Boolean) -> Unit)?`；保留本地接口，不引入上游 `setEnabledChangeListener`。
- Produces: `internal fun shouldUpdateAudioOffloadForReactiveChange(audioReactiveEnabled: Boolean, playbackActive: Boolean, currentAudioReactiveEnabled: Boolean = audioReactiveEnabled): Boolean`。
- 相同状态的旧调用保持原语义；事件值与实时状态不同则返回 false。

- [ ] **Step 1: 在现有测试类添加完整真值表测试**

```kotlin
@Test
fun `offload update rejects stale callbacks in every playback state`() {
    for (event in listOf(false, true)) {
        for (current in listOf(false, true)) {
            for (active in listOf(false, true)) {
                val expected = when {
                    event != current -> false
                    current -> true
                    else -> !active
                }
                org.junit.Assert.assertEquals(
                    "event=$event current=$current active=$active",
                    expected,
                    shouldUpdateAudioOffloadForReactiveChange(
                        audioReactiveEnabled = event,
                        playbackActive = active,
                        currentAudioReactiveEnabled = current
                    )
                )
            }
        }
    }
}
```

- [ ] **Step 2: 验证 RED**

Run:
```powershell
.\gradlew.bat :app:testDebugUnitTest --tests moe.ouom.neriplayer.core.player.policy.offload.PlaybackAudioOffloadPolicyTest --console=plain
```
Expected: 新参数尚不存在，测试编译失败。添加参数但暂时保留旧函数体后再跑一次，必须出现 stale 事件的断言失败，证明不是仅补签名就能通过。

- [ ] **Step 3: 实现最小策略及实际调用接线**

替换策略函数：

```kotlin
internal fun shouldUpdateAudioOffloadForReactiveChange(
    audioReactiveEnabled: Boolean,
    playbackActive: Boolean,
    currentAudioReactiveEnabled: Boolean = audioReactiveEnabled,
): Boolean {
    return audioReactiveEnabled == currentAudioReactiveEnabled &&
        (currentAudioReactiveEnabled || !playbackActive)
}
```

替换本地 `AudioReactive.onEnabledChanged` 回调；必须在协程内部读取实时值，不能在入队前捕获：

```kotlin
AudioReactive.onEnabledChanged = { enabled ->
    mainScope.launch {
        val currentAudioReactiveEnabled = AudioReactive.enabled
        val playbackActive = isTransportActiveWithoutInitialization()
        if (
            shouldUpdateAudioOffloadForReactiveChange(
                audioReactiveEnabled = enabled,
                playbackActive = playbackActive,
                currentAudioReactiveEnabled = currentAudioReactiveEnabled
            )
        ) {
            updateAudioOffloadPreferences("audio_reactive_$enabled")
        } else {
            NPLogger.d(
                "NERI-PlayerManager",
                "skip audio offload preference update: " +
                    "audioReactive=$enabled currentAudioReactive=$currentAudioReactiveEnabled " +
                    "playbackActive=$playbackActive"
            )
        }
    }
}
```

- [ ] **Step 4: 验证 GREEN 与原策略未变**

重跑 Step 2 命令，要求新真值表和所有原有 PCM/网易云/B站策略用例通过。检查 diff 中没有修改 scrobble、重复播放、缓存或音量策略；在报告记录 RED/GREEN 命令与结果。

- [ ] **Step 5: 提交独立修复**

```powershell
git diff --check
git add app/src/main/java/moe/ouom/neriplayer/core/player/policy/offload/PlaybackAudioOffloadPolicy.kt app/src/main/java/moe/ouom/neriplayer/core/player/lifecycle/PlayerManagerLifecycleExtensions.kt app/src/test/java/moe/ouom/neriplayer/core/player/policy/offload/PlaybackAudioOffloadPolicyTest.kt docs/reports/2026-10-15-selective-upstream-sync-report.md
git diff --cached --check
git commit -m "fix(playback): ignore stale reactive offload callbacks"
```

### Task 2: 不等 UI 帧的服务请求、延期与前台重试

**Files:**
- Modify: `app/src/main/java/moe/ouom/neriplayer/core/startup/player/PlayerStartupServiceSyncCoordinator.kt`
- Modify: `app/src/main/java/moe/ouom/neriplayer/ui/NeriApp.kt:1729-1761`（及 import）
- Create/Test: `app/src/test/java/moe/ouom/neriplayer/core/startup/player/PlayerStartupServiceSyncCoordinatorTest.kt`
- Modify: `docs/reports/2026-10-15-selective-upstream-sync-report.md`

**Interfaces:**
- Consumes: `PlayerStartupServiceStart(source: String, forceForeground: Boolean)`；`PlayerStartupServicePlanner.plan(hasItems: Boolean, shouldBootstrapPlaybackService: Boolean, preemptAudioFocus: Boolean, allowMixedPlayback: Boolean): PlayerStartupServiceStart?`。
- 类型位置：`PlayerStartupServiceStart` 已定义在 `app/src/main/java/moe/ouom/neriplayer/core/startup/player/PlayerStartupBootstrapResult.kt`，不要另建重复类型。
- Consumes: 既有 `AudioPlayerService.startSyncService(context, source, forceForeground): Boolean`，false 表示未启动，不能丢弃。
- Produces: 协调器 `suspend fun requestServiceStart(source: String, forceForeground: Boolean): Boolean`、`fun retryPendingServiceStart(): Unit`、`val pendingServiceStartFlow: StateFlow<PlayerStartupServiceStart?>`。
- Constructor: 去掉 `awaitUiFrame`；增加 `currentBootstrapServiceStart: () -> PlayerStartupServiceStart?`；`startService` 返回值由 Unit 改为 Boolean。其余注入项保留。

- [ ] **Step 1: 新建协调器回归测试**

```kotlin
package moe.ouom.neriplayer.core.startup.player

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerStartupServiceSyncCoordinatorTest {
    private class Fixture {
        var accepted = false
        var items = true
        var foreground = true
        var ready = false
        var bootstrap: PlayerStartupServiceStart? =
            PlayerStartupServiceStart(PlayerStartupServicePlanner.APP_BOOTSTRAP_SOURCE, true)
        val attempts = mutableListOf<PlayerStartupServiceStart>()
        val coordinator = PlayerStartupServiceSyncCoordinator(
            isServiceReadyForPassiveLocalPlaybackSync = { ready },
            hasItems = { items },
            hasLocalCurrentSong = { true },
            isUsbExclusivePlaybackActiveForForegroundService = { false },
            shouldRunPlaybackServiceInForeground = { foreground },
            currentBootstrapServiceStart = { bootstrap },
            startService = { source, force ->
                attempts += PlayerStartupServiceStart(source, force)
                accepted
            }
        )
    }

    @Test
    fun `forced local request starts immediately without a frame or delay`() = runTest {
        val f = Fixture().apply { accepted = true }
        assertTrue(f.coordinator.requestServiceStart("local_playback_command_play", true))
        assertEquals(0L, testScheduler.currentTime)
        assertEquals(1, f.attempts.size)
    }

    @Test
    fun `ordinary local request retains the 450ms delay`() = runTest {
        val f = Fixture().apply { accepted = true }
        assertTrue(f.coordinator.requestServiceStart("local_playback_command_play", false))
        assertEquals(450L, testScheduler.currentTime)
    }

    @Test
    fun `denied request survives repeated denial and clears after acceptance`() = runTest {
        val f = Fixture()
        assertFalse(f.coordinator.requestServiceStart("local_playback_command_play", true))
        assertNotNull(f.coordinator.pendingServiceStartFlow.value)
        f.coordinator.retryPendingServiceStart()
        assertEquals(2, f.attempts.size)
        assertNotNull(f.coordinator.pendingServiceStartFlow.value)
        f.accepted = true
        f.coordinator.retryPendingServiceStart()
        assertEquals(3, f.attempts.size)
        assertNull(f.coordinator.pendingServiceStartFlow.value)
        f.coordinator.retryPendingServiceStart()
        assertEquals(3, f.attempts.size)
    }

    @Test
    fun `cleared queue invalidates pending startup`() = runTest {
        val f = Fixture()
        f.coordinator.requestServiceStart("local_playback_command_play", true)
        f.items = false
        f.coordinator.retryPendingServiceStart()
        assertEquals(1, f.attempts.size)
        assertNull(f.coordinator.pendingServiceStartFlow.value)
    }

    @Test
    fun `bootstrap retry uses fresh plan and drops removed focus request`() = runTest {
        val f = Fixture()
        f.coordinator.requestServiceStart(PlayerStartupServicePlanner.APP_BOOTSTRAP_SOURCE, true)
        f.bootstrap = PlayerStartupServiceStart(
            PlayerStartupServicePlanner.PREEMPT_AUDIO_FOCUS_BOOTSTRAP_SOURCE, false
        )
        f.coordinator.retryPendingServiceStart()
        assertEquals(f.bootstrap, f.attempts.last())
        f.bootstrap = null
        f.coordinator.retryPendingServiceStart()
        assertEquals(2, f.attempts.size)
        assertNull(f.coordinator.pendingServiceStartFlow.value)
    }

    @Test
    fun `stopped foreground playback invalidates ordinary pending request`() = runTest {
        val f = Fixture()
        f.coordinator.requestServiceStart("local_playback_command_play", true)
        f.foreground = false
        f.coordinator.retryPendingServiceStart()
        assertEquals(1, f.attempts.size)
        assertNull(f.coordinator.pendingServiceStartFlow.value)
    }

    @Test
    fun `ready passive local service clears pending without another start`() = runTest {
        val f = Fixture()
        f.coordinator.requestServiceStart("local_playback_command_play", false)
        f.ready = true
        f.coordinator.retryPendingServiceStart()
        assertEquals(1, f.attempts.size)
        assertNull(f.coordinator.pendingServiceStartFlow.value)
    }
}
```

- [ ] **Step 2: 验证 RED**

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests moe.ouom.neriplayer.core.startup.player.PlayerStartupServiceSyncCoordinatorTest --console=plain
```
Expected: 当前协调器没有新构造参数、请求 API 与 pending flow，测试不能编译。实现后还要逐条确认断言被执行，不能删除测试绕过。

- [ ] **Step 3: 替换协调器实现，保留本地包名与日志/命令类型**

```kotlin
package moe.ouom.neriplayer.core.startup.player

import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import moe.ouom.neriplayer.core.logging.NPLogger
import moe.ouom.neriplayer.core.player.policy.command.PlaybackCommand

internal class PlayerStartupServiceSyncCoordinator(
    private val isServiceReadyForPassiveLocalPlaybackSync: () -> Boolean,
    private val hasItems: () -> Boolean,
    private val hasLocalCurrentSong: () -> Boolean,
    private val isUsbExclusivePlaybackActiveForForegroundService: () -> Boolean,
    private val shouldRunPlaybackServiceInForeground: () -> Boolean,
    private val currentBootstrapServiceStart: () -> PlayerStartupServiceStart?,
    private val isServiceInstanceActiveForDiagnostics: () -> Boolean = { false },
    private val isServiceForegroundActiveForDiagnostics: () -> Boolean = { false },
    private val startService: (source: String, forceForeground: Boolean) -> Boolean,
    private val playbackCommandFlow: Flow<PlaybackCommand>? = null
) {
    private val pendingServiceStart = MutableStateFlow<PlayerStartupServiceStart?>(null)
    val pendingServiceStartFlow = pendingServiceStart.asStateFlow()

    suspend fun requestServiceStart(source: String, forceForeground: Boolean): Boolean {
        if (!forceForeground && PlayerStartupServiceSyncPlanner.isLocalPlaybackCommandSource(source)) {
            delay(PlayerStartupServiceSyncPlanner.LOCAL_PLAYBACK_COMMAND_DELAY_MS)
        }
        return startServiceOrDefer(PlayerStartupServiceStart(source, forceForeground))
    }

    fun retryPendingServiceStart() {
        val request = pendingServiceStart.value ?: return
        if (!hasItems()) {
            pendingServiceStart.value = null
            return
        }
        val retry = when (request.source) {
            PlayerStartupServicePlanner.APP_BOOTSTRAP_SOURCE,
            PlayerStartupServicePlanner.PREEMPT_AUDIO_FOCUS_BOOTSTRAP_SOURCE ->
                currentBootstrapServiceStart()
            else -> request.takeIf { shouldRunPlaybackServiceInForeground() }
        }
        if (retry == null) {
            pendingServiceStart.value = null
            return
        }
        startServiceOrDefer(retry)
    }

    private fun startServiceOrDefer(request: PlayerStartupServiceStart): Boolean {
        val plan = PlayerStartupServiceSyncPlanner.planServiceStart(
            source = request.source,
            forceForeground = request.forceForeground,
            serviceReady = isServiceReadyForPassiveLocalPlaybackSync(),
            hasItems = hasItems(),
            hasLocalCurrentSong = hasLocalCurrentSong(),
            usbExclusivePlaybackActive = isUsbExclusivePlaybackActiveForForegroundService()
        )
        if (!plan.shouldStartService) {
            NPLogger.d(
                "NERI-App",
                "Skipping audio service sync: source=${plan.source} " +
                    "serviceInstance=${isServiceInstanceActiveForDiagnostics()} " +
                    "serviceForeground=${isServiceForegroundActiveForDiagnostics()}"
            )
            pendingServiceStart.value = null
            return true
        }
        NPLogger.d("NERI-App", "Starting audio service: source=${plan.source}")
        val started = startService(plan.source, plan.forceForeground)
        pendingServiceStart.value = if (started) null else request
        return started
    }

    suspend fun collectLocalPlaybackCommands() {
        val commands = playbackCommandFlow ?: return
        coroutineScope {
            commands.collect { command ->
                val request = PlayerStartupServiceSyncPlanner.planLocalPlaybackCommand(
                    command = command,
                    hasItems = hasItems(),
                    shouldRunServiceInForeground = shouldRunPlaybackServiceInForeground()
                ) ?: return@collect
                launch {
                    requestServiceStart(request.source, request.forceForeground)
                }
            }
        }
    }
}
```

- [ ] **Step 4: 接入现有 NeriApp 调用点及生命周期**

增加 imports：`androidx.compose.runtime.snapshotFlow`、`androidx.compose.ui.platform.LocalWindowInfo`、`androidx.lifecycle.repeatOnLifecycle`、`kotlinx.coroutines.flow.collectLatest`、`moe.ouom.neriplayer.core.startup.player.PlayerStartupServicePlanner`；已有 import 不重复。保留 elsewhere 使用的 `withFrameNanos`，只删除协调器的 awaitUiFrame 参数，不改播放器 bootstrap 的帧策略。

在创建 `serviceSyncCoordinator` 前增加：

```kotlin
val currentBootstrapServiceStart by rememberUpdatedState {
    PlayerStartupServicePlanner.plan(
        hasItems = PlayerManager.hasItems(),
        shouldBootstrapPlaybackService = PlayerManager.shouldBootstrapPlaybackServiceOnAppLaunch(),
        preemptAudioFocus = preemptAudioFocus,
        allowMixedPlayback = allowMixedPlayback
    )
}
```

保留 `remember(context)` 与其他本地注入，删除 `awaitUiFrame = ...`，在构造参数中增加：

```kotlin
currentBootstrapServiceStart = { currentBootstrapServiceStart() },
```

现有 startService lambda 最后一项仍是 `AudioPlayerService.startSyncService(context, source, forceForeground = forceForeground)`，不能追加 `Unit` 丢弃返回值。把 `scheduleAudioServiceStart` 中调用更名为 `requestServiceStart`。紧随协调器创建后加入：

```kotlin
val windowInfo = LocalWindowInfo.current
LaunchedEffect(serviceSyncCoordinator, lifecycleOwner, windowInfo) {
    lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
        snapshotFlow { windowInfo.isWindowFocused }.collectLatest { focused ->
            if (focused) {
                serviceSyncCoordinator.pendingServiceStartFlow.collect { pending ->
                    if (pending != null) {
                        serviceSyncCoordinator.retryPendingServiceStart()
                    }
                }
            }
        }
    }
}
```

不要加 while/retry 定时器：相同失败请求在 StateFlow 中不会反复发射；失焦或离开 RESUMED 会取消收集，重新恢复后才重新尝试。

- [ ] **Step 5: 验证 GREEN、构建与相邻回归**

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests moe.ouom.neriplayer.core.startup.player.PlayerStartupServiceSyncCoordinatorTest --tests moe.ouom.neriplayer.core.startup.player.PlayerStartupServiceSyncPlannerTest --tests moe.ouom.neriplayer.core.player.policy.offload.PlaybackAudioOffloadPolicyTest --console=plain
.\gradlew.bat :app:assembleDebug :app:lintDebug --console=plain
```

Expected: 定向测试、Debug 构建通过；lint 若失败必须读具体诊断并区分基线，不禁用规则。核对所有新用例执行且无跳过。用 `grep` 检查源码没有残留 `startServiceAfterUiFrame` 调用和不存在的上游包引用。

设备验证（有设备且用户允许安装时）：后台发起播放，不依赖新 UI 帧；被系统限制时回前台聚焦可启动；失焦不持续重试；清空队列后回前台不复活播放。无设备时将这些标记为未验证，单元测试不能替代系统服务限制测试。

- [ ] **Step 6: 记录来源、实际验证并提交**

在报告记明来源 `0a0f4787`、本地 import/AudioReactive 接口适配、GREEN 结果及仍存在的基线失败。只提交精确文件：

```powershell
git diff --check
git add app/src/main/java/moe/ouom/neriplayer/core/startup/player/PlayerStartupServiceSyncCoordinator.kt app/src/main/java/moe/ouom/neriplayer/ui/NeriApp.kt app/src/test/java/moe/ouom/neriplayer/core/startup/player/PlayerStartupServiceSyncCoordinatorTest.kt docs/reports/2026-10-15-selective-upstream-sync-report.md
git diff --cached --check
git commit -m "fix(startup): defer rejected playback service starts without awaiting a frame"
```

## 批次交付检查

- [ ] 运行全量 `.\gradlew.bat :app:testDebugUnitTest --console=plain`，记录测试总数与每个失败；与报告的四个原有失败逐项比较，不以“已知失败”为由接受新增失败。
- [ ] 对照设计第 6 节查看 `git diff 07c05d68 -- app/src`：没有包名/签名、网易云上报、进度条、缓存与数据兼容意外变化。
- [ ] 核对每个生产改动都能归入 #477，未搬入上游模块化、DSP 或其他待计划子系统。
- [ ] 记录最终分支/提交、Debug APK 路径、lint 与定向/全量测试结果、设备未验证项；不宣称其他批次完成。
- [ ] 按选择的执行方式完成代码审核；不得自动合并 master、推送或发布。

## 计划自审

- 本计划覆盖设计中的“后台服务启动”和“过期 offload 回调”两个首批条目；其余已选功能保留在实施报告路线，不在本批暗中删减。
- Review Focus 五项分别由真值表、时间断言、拒绝/恢复、三类失效、被动同步用例覆盖；Compose/Android 系统层仍需设备验证。
- Kotlin 方法名、包名、构造签名在测试、实现与 UI 接线中保持一致；只使用当前仓库已存在的规划器和服务接口。
- 推荐 Native 执行：本批只有两个紧密相关、可独立提交的任务，由当前会话实施更节省上下文；完成后仍需独立审核。
