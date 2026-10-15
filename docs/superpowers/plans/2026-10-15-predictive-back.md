# Predictive Back Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking. The user already selected in-session execution; do not ask them to choose an executor again.

**Goal:** 在当前分支接入随手势预览、取消回弹和提交一次返回，覆盖播放浮层、歌词、详情/设置页与主标签历史，保留分支定制和刚验收的云端最近播放修复。

**Architecture:** 从固定上游提取两个小型手势组件和主标签预测返回控制逻辑，接入现有 app 内导航；不搬入上游模块化、整份播放页或平板布局。手势进度只改变过渡；导航提交和历史弹栈发生在松手确认后。保留页面状态、子弹窗优先级及普通返回动画。

**Tech Stack:** Kotlin、现有 AndroidX Activity 1.13.0、Compose BOM 2026.06.01、Navigation Compose、SeekableTransitionState、现有 JUnit/Compose instrumentation 测试；不升级构建工具或添加 Robolectric。

**Spec:** `docs/superpowers/specs/2026-10-15-selective-upstream-sync-design.md`，本计划落实第 2 节“返回导航”、第 3 节导航边界、第 6 节保留行为和第 7–8 节验证。DSP/USB、其他歌词增强和剩余播放稳定性由后续批次落实，不以本批完成替代全部同步完成。用户最新指示：先预测性返回，DSP 随后。

## Global Constraints

- 固定上游：`0dfa1d90eff4aa53141e260f056ce999dc573b4d`；来源为 #506/#532 的相关最终实现，不整提交 cherry-pick。
- 保留当前 `:app`、KSP 和歌词子模块结构。
- 手势进度驱动界面过渡，只有提交后才真正更改导航状态；取消时恢复当前页面。
- Release `applicationId` 仍为 `com.zoinve.neriplayer`，namespace 不因移植变化。
- 不替换签名密钥或密码，不读取/记录秘密；Debug 不等于原签名正式升级包。
- 保留网易云最近播放/周榜/总榜、真实收听时长上报及去重；不得修改这些代码来实现返回动画。
- 保留默认线性进度条、可观察进度预测状态及封面歌词定制，不以复制上游播放页整体覆盖。
- 保留缓存描述符 JSON null 行为、用户设置、账号、歌单、历史和文件。
- 不引入 `.debug` 包名后缀，不改变发布 ABI 策略，不清空模拟器或应用数据。
- 不引入无关平板布局改版、新导航所有者架构、数据库/同步协议迁移或全仓模块化。
- 保留原 master；不自动合并、推送或发布。来源、适配、实际测试和未验证项写入报告。

## Review Focus

1. 手势期间导航来源/目标改变、快速切标签或打开浮层：旧手势不得弹出新历史；Task 1/4 增加来源失效测试。
2. 退出动画仍挂载、立即重新打开和左右边缘手势：不残留缩放、不重复关闭，背景只显示不穿透点击；Task 2 集成夹具验证。
3. 歌词、更多菜单、队列选择及歌词编辑确认优先于播放页关闭；Task 2 保留子回调并验证子层先消费。
4. 保留标签/退出中的详情和设置双栏：不可消费当前页返回、不可重复挂载设置左栏或丢失滚动；Task 3/4 运行几何、滚动和隔离回归。
5. 普通返回、下载页分阶段退出及降低动画速度时：仍完成一次导航，无卡在半途、提前卸载或跳过中间页；Task 1/3/4 验证非手势和中途取消。

## Starting state and verification policy

- Workspace: `D:/lab/NeriPlayer/.worktrees/startup-offload`, branch `sync/startup-offload`, implementation starting HEAD `4ce3ecc3023bc88bbddb647ee1ef5e53f3784ce2`.
- 用户验收的最近播放修复仍是未提交改动（播放器/网易云 API/RecentViewModel、新 tracker/reporter/queue 测试和报告）。保留其完整 diff；不 stash/reset，不用 `git add .`，不把它们混入本批提交。新提交只逐路径暂存本批文件；报告已有未提交内容在最终记录时一并保留。
- 上轮完整单测实际为 3210 个、3204 通过、4 个原有 Windows 路径失败、2 个跳过。四项为 `ManagedDownloadStorageDeleteSemanticsTest.file delete guard rejects paths outside managed root`、`CustomSongCoverStorageTest.local original cover is copied to a stable private file`、`LocalPlaylistRepositoryTest.downloaded favorite removal and readd retain the remote source`、`LocalPlaylistRepositoryTest.adding downloaded copy to regular playlist retains remote source and sync identity`。每次完整回归比较失败集合；新失败必须调查。不得把这些失败隐藏、关闭测试或标为全绿。
- 旧启动批次的两个 Important（暂停队列同步重试、450ms 内状态失效）仍未解决，lint 曾取消且未通过；本批不得宣称整个集成分支可合并。
- 测试命令用 PowerShell，长日志保存本计划自己的 SDD workspace。一次只运行一个 Gradle；设备命令明确 `-s emulator-5554`，先核实设备在线。instrumentation 使用真实设备断言，不增加 assume/ignore 规避失败。
- 先恢复并记录基线：`git status --short --branch`、`git diff --stat`、`git submodule status`；执行 `:app:assembleDebugAndroidTest` 和现有导航设备测试，记录实际运行/失败/跳过数。若环境阻塞，不把未执行写成通过。

## File map and fixed-source retrieval

新文件职责：
- `app/src/main/java/moe/ouom/neriplayer/ui/component/common/PredictiveBackDismiss.kt`：浮层绘制变换和手势关闭状态。
- `app/src/main/java/moe/ouom/neriplayer/ui/component/common/NowPlayingBackLayer.kt`：无业务状态的播放浮层接入边界，组合根 handler、全屏点击屏障和内层视觉变换，供真实页面与设备测试共同使用。
- `app/src/main/java/moe/ouom/neriplayer/ui/screen/host/HostPredictiveBackTransition.kt`：普通导航与可 seek 的同一个 Transition，取消回弹。
- `app/src/main/java/moe/ouom/neriplayer/ui/MainTabPredictiveBackHandler.kt`：只负责校验真实 NavController 历史、驱动预览和一次提交。

现有所有者保持不变：`NeriApp.kt` 管播放浮层和主标签；`NowPlayingScreen.kt` 管歌词开关；四个 `*HostScreen.kt` 管详情；`SettingsScreen.kt` 管设置选中页；`MiuixSettingsScaffold.kt` 管设置双栏内部详情；`MainTabLayerHost.kt` 保持配对水平位移、缓存与恢复。

以下辅助命令只在执行各任务到达相应 RED/GREEN 步骤时使用，不在计划审核前写入产品。取文件时检查 `$LASTEXITCODE`，禁止读取失败后覆盖已有文件。使用 PowerShell UTF-8 无 BOM，保留上游许可证注释。

```powershell
$Upstream = '0dfa1d90eff4aa53141e260f056ce999dc573b4d'
function Read-Upstream([string]$Path) {
    $lines = git show "${Upstream}:$Path"
    if ($LASTEXITCODE -ne 0) { throw "Cannot read fixed upstream: $Path" }
    return ($lines -join "`n") + "`n"
}
function Write-Utf8([string]$Path, [string]$Text) {
    [IO.Directory]::CreateDirectory((Split-Path -Parent $Path)) | Out-Null
    [IO.File]::WriteAllText((Join-Path (Get-Location) $Path), $Text,
        [Text.UTF8Encoding]::new($false))
}
```

迁移测试时将 `src/test/` 映射为 `src/androidTest/`，将 `androidx.compose.ui.test.junit4.createAndroidComposeRule` 改为本分支的 `androidx.compose.ui.test.junit4.v2.createAndroidComposeRule`。不复制上游 Gradle 配置；不删除断言。新增测试使用 `ComponentActivity` 及其真实 `onBackPressedDispatcher`。

---

### Task 1: Shared dismiss and seekable host primitives

**Files:**
- Create: 上述 `PredictiveBackDismiss.kt`、`HostPredictiveBackTransition.kt`。
- Test: `app/src/androidTest/java/moe/ouom/neriplayer/ui/component/common/PredictiveBackDismissTest.kt`。
- Test: `app/src/androidTest/java/moe/ouom/neriplayer/ui/screen/host/HostPredictiveBackTransitionTest.kt`。

**Interfaces:**
- Consumes: 现有 Activity predictive dispatcher、Compose 动画和协程，无播放器依赖。
- Produces: `PredictiveDismissState`，`rememberPredictiveDismissState()`，`rememberRevealsUnderlying(state): Boolean`，`PredictiveDismissHandler(state, enabled, onDismiss)`，`Modifier.predictiveDismissTransform(state)`。
- Produces: `rememberHostPredictiveBackTransition<S>(targetState: S, backEnabled: Boolean, backTargetState: S, onBack: (Boolean) -> Unit, label: String, seekEnabled: Boolean = true): Transition<S>`；Boolean 表示已 seek，调用者提交时须立即更新目标。

- [ ] **Step 1: Write fixed-upstream regression tests first.**

取同路径上游 `src/test` 文件到本地 `src/androidTest`，仅替换 Compose rule import。具体执行循环：

```powershell
$Tests = @(
 'app/src/test/java/moe/ouom/neriplayer/ui/component/common/PredictiveBackDismissTest.kt',
 'app/src/test/java/moe/ouom/neriplayer/ui/screen/host/HostPredictiveBackTransitionTest.kt'
)
foreach ($source in $Tests) {
    $text = (Read-Upstream $source).Replace(
      'androidx.compose.ui.test.junit4.createAndroidComposeRule',
      'androidx.compose.ui.test.junit4.v2.createAndroidComposeRule')
    Write-Utf8 ($source.Replace('/src/test/', '/src/androidTest/')) $text
}
```

保留 5 个 dismiss 和 7 个 host 测试的全部断言：0.5 进度、左右边缘、取消、普通返回、disabled/re-enabled、seek 禁用、提交保持退出形状、reset，以及 150ms 取消时长。host 测试再加入下列来源失效用例（复用该文件现有 `selected`/`seekedBacks`/dispatcher 夹具）：

```kotlin
@Test
fun staleGestureDoesNotCloseNewDetail() {
    setHost()
    startGesture(0.5f)
    composeRule.runOnIdle { selected = "replacement-detail" }
    composeRule.waitForIdle()
    composeRule.runOnIdle { dispatcher.onBackPressed() }
    composeRule.waitForIdle()
    assertEquals("replacement-detail", selected)
    assertTrue(seekedBacks.isEmpty())
    assertEquals("replacement-detail", transition.currentState)
}
```

- [ ] **Step 2: Observe RED.**

Run: `./gradlew.bat :app:assembleDebugAndroidTest --console=plain`.
Expected: 新 helper/type 未定义，而非依赖或测试宿主配置错误。随后仅建立签名可编译的无行为实现（host 返回普通 `updateTransition`、dismiss 不消费进度）；运行下列设备测试，确认进度/取消断言实际失败，不能把编译失败当行为覆盖。

Run: `./gradlew.bat :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=moe.ouom.neriplayer.ui.component.common.PredictiveBackDismissTest,moe.ouom.neriplayer.ui.screen.host.HostPredictiveBackTransitionTest' --console=plain`.
Expected: 手势进度不是 0.5 或旧手势错误提交，保存具体失败名。

- [ ] **Step 3: Port the two fixed-source implementations, then add the source guard.**

```powershell
foreach ($path in @(
 'app/src/main/java/moe/ouom/neriplayer/ui/component/common/PredictiveBackDismiss.kt',
 'app/src/main/java/moe/ouom/neriplayer/ui/screen/host/HostPredictiveBackTransition.kt'
)) { Write-Utf8 $path (Read-Upstream $path) }
```

保留 dismiss 的绘制层读取（不在每帧重组整个播放器）、最小 scale 0.9、宽度 1/20 减 8dp 位移、28dp 圆角和 200ms 取消回弹。保留 host 的 `SeekableTransitionState`、普通 `animateTo` 和取消 settle。

host 另外用 `rememberUpdatedState` 持有当前 `targetState`、`backEnabled`、`backTargetState`。在回调开始捕获 origin/target；定义 `ownsGesture() = currentEnabled && currentTarget == origin && currentBackTarget == capturedBackTarget`。只在 owns 时 seek、收流结束后只在 owns 时调用 `onBack`；不拥有时清空 gesture 并让正常 target settle。取消必须清空 gesture 并重新抛出 `CancellationException`。不得在手势进度回调中写外部导航状态。

- [ ] **Step 4: Re-run the same device tests GREEN.**

Expected: 至少这 13 个测试全部执行、零失败零跳过。记录实际数量和行为 RED→GREEN；若 Android 环境暴露 upstream 测试兼容问题，修正夹具而非删除行为断言。

- [ ] **Step 5: Commit only the four Task 1 files.**

Run: `git diff --check`，逐路径 `git add` 上述两个 source/两个 test，`git diff --cached --stat`，`git commit -m "feat(navigation): add seekable predictive back primitives"`。
Expected: 不包含现有网易云/播放器改动或报告；任务 ledger 记录该范围和设备命令。

### Task 2: Now-playing overlay and lyric-page integration

**Files:**
- Create: `app/src/main/java/moe/ouom/neriplayer/ui/component/common/NowPlayingBackLayer.kt`。
- Modify: `app/src/main/java/moe/ouom/neriplayer/ui/NeriApp.kt`（浮层状态、底栏/迷你播放条、浮层根 Box）。
- Modify: `app/src/main/java/moe/ouom/neriplayer/ui/screen/NowPlayingScreen.kt`（`lyrics_transition` 区域）。
- Modify: `app/src/main/java/moe/ouom/neriplayer/ui/screen/LyricsScreen.kt`（仅根返回回调）。
- Test: `app/src/androidTest/java/moe/ouom/neriplayer/ui/NowPlayingPredictiveBackTest.kt`。

**Interfaces:**
- Consumes: Task 1 两个 helper；现有 `showNowPlaying`/`showNowPlayingLyrics`、`onShowLyricsScreenChange`、歌词 AnimatedContent 和子弹窗 BackHandler。
- Produces: 根浮层 dismiss、歌词 false 目标的 seekable Transition；对主标签提供本地 `nowPlayingMounted` 和 `showNowPlaying`，浮层挂载期间不允许底层主标签弹栈。
- Produces: `NowPlayingBackLayer(state: PredictiveDismissState, enabled: Boolean, onDismiss: () -> Unit, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit)`；只组合 UI，不持有账号、播放器或页面状态。

- [ ] **Step 1: Add an integration fixture and watch its missing-wiring RED.**

新增测试完整夹具如下；它直接调用将用于真实页面的 `NowPlayingBackLayer`，因此未建立该接入边界时先编译 RED，只有 handler/没有屏障时点击穿透用例行为 RED。Task 1 已通过不代表本任务通过。

```kotlin
package moe.ouom.neriplayer.ui

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.test.ext.junit.runners.AndroidJUnit4
import moe.ouom.neriplayer.ui.component.common.NowPlayingBackLayer
import moe.ouom.neriplayer.ui.component.common.PredictiveDismissState
import moe.ouom.neriplayer.ui.screen.host.rememberHostPredictiveBackTransition
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NowPlayingPredictiveBackTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()
    private var open by mutableStateOf(true)
    private var lyrics by mutableStateOf(true)
    private var modal by mutableStateOf(true)
    private val dismiss = PredictiveDismissState()
    private var rootCount = 0
    private var lyricCount = 0
    private var backgroundClicks = 0
    private var lyricFraction = 1f
    private val dispatcher get() = composeRule.activity.onBackPressedDispatcher

    private fun setHost() {
        composeRule.setContent {
            LaunchedEffect(open) { if (open) dismiss.reset() }
            Box(Modifier.fillMaxSize().testTag("root")) {
                Box(Modifier.fillMaxSize().clickable { backgroundClicks++ })
                AnimatedVisibility(visible = open, exit = fadeOut(tween(300))) {
                    NowPlayingBackLayer(dismiss, open, { rootCount++; open = false }) {
                        val transition = rememberHostPredictiveBackTransition(
                            targetState = lyrics,
                            backEnabled = open && lyrics,
                            backTargetState = false,
                            onBack = { lyricCount++; lyrics = false },
                            label = "test_lyrics"
                        )
                        val fraction by transition.animateFloat(label = "lyrics_fraction") {
                            if (it) 1f else 0f
                        }
                        lyricFraction = fraction
                        transition.AnimatedContent { Text(if (it) "Lyrics" else "Player") }
                        BackHandler(enabled = modal) { modal = false }
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }
    private fun start(progress: Float) {
        composeRule.runOnIdle {
            dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
        }
        composeRule.runOnIdle {
            dispatcher.dispatchOnBackProgressed(BackEventCompat(0f, 0f, progress, BackEventCompat.EDGE_LEFT))
        }
        composeRule.waitForIdle()
    }
    private fun finish(cancel: Boolean = false) {
        composeRule.runOnIdle {
            if (cancel) dispatcher.dispatchOnBackCancelled() else dispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
    }
    @Test fun modalClosesBeforeLyricsOrPlayer() {
        setHost(); start(0.5f); finish()
        assertFalse(modal); assertTrue(lyrics); assertTrue(open)
        assertEquals(0, rootCount); assertEquals(0, lyricCount)
    }
    @Test fun lyricCancelRestoresWithoutNavigation() {
        modal = false; setHost(); start(0.5f)
        assertTrue(lyricFraction > 0f && lyricFraction < 1f)
        assertTrue(lyrics); assertTrue(open)
        finish(cancel = true)
        assertEquals(1f, lyricFraction, 0.001f)
        assertEquals(0, lyricCount); assertEquals(0, rootCount)
    }
    @Test fun lyricCommitDoesNotDismissPlayer() {
        modal = false; setHost(); start(0.5f); finish()
        assertFalse(lyrics); assertTrue(open)
        assertEquals(1, lyricCount); assertEquals(0, rootCount)
    }
    @Test fun playerCancelRestoresWithoutDismissal() {
        modal = false; lyrics = false; setHost(); start(0.5f)
        assertEquals(0.5f, dismiss.progress, 0.001f)
        assertTrue(dismiss.revealsUnderlying); assertTrue(open)
        finish(cancel = true)
        assertEquals(0f, dismiss.progress, 0.001f); assertTrue(open)
        assertEquals(0, rootCount)
    }
    @Test fun releasedShapeSurvivesExitAndReopenResetsIt() {
        modal = false; lyrics = false; setHost(); start(0.7f)
        composeRule.mainClock.autoAdvance = false
        finish()
        assertEquals(1, rootCount); assertFalse(open)
        assertEquals(0.7f, dismiss.progress, 0.001f)
        composeRule.mainClock.advanceTimeBy(600)
        composeRule.runOnIdle { open = true }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals(0f, dismiss.progress, 0.001f)
        assertEquals(1, rootCount)
    }
    @Test fun revealedBackgroundCannotBeClickedDuringExit() {
        modal = false; lyrics = false; setHost(); start(0.8f)
        composeRule.mainClock.autoAdvance = false
        finish()
        composeRule.onNodeWithTag("root").performTouchInput { click(Offset(1f, 1f)) }
        assertEquals(0, backgroundClicks)
        composeRule.mainClock.autoAdvance = true
    }
}
```

这些测试验证真实接入边界与回调优先级；真实 `NowPlayingScreen` 的共享歌词内容和底栏布局仍需下述源码核对与最终 app 手工验证，不能宣称夹具覆盖整个应用。

Run: `./gradlew.bat :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=moe.ouom.neriplayer.ui.NowPlayingPredictiveBackTest' --console=plain`.
Expected RED: 先缺失 `NowPlayingBackLayer`；仅保留普通 full-screen Box 的最小实现后，根进度断言失败；只给内层加变换而没有外层屏障时，露边点击用例失败。保留这些实际失败记录后实现。

- [ ] **Step 2: Wire the actual root overlay without replacing player UI.**

在 `showNowPlaying` 的外层 remember dismiss state、reveal boolean、`nowPlayingMounted`；开启时 reset，退出期间不 reset。现有 DisposableEffect 同时记录 mounted true/false，保留 `latestOnNowPlayingVisibilityChanged` 调用。替换**仅根** `BackHandler { showNowPlaying = false }`：

```kotlin
PredictiveDismissHandler(
    state = nowPlayingDismissState,
    enabled = showNowPlaying
) { showNowPlaying = false }
```

`NowPlayingBackLayer.kt` 实现体如下，补上 Compose Box/BoxScope/Modifier/Composable imports，helper 与屏障在同包：

```kotlin
@Composable
internal fun NowPlayingBackLayer(
    state: PredictiveDismissState,
    enabled: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    PredictiveDismissHandler(state, enabled, onDismiss)
    Box(modifier.fillMaxSize().blockUnderlyingTouches()) {
        Box(Modifier.fillMaxSize().predictiveDismissTransform(state), content = content)
    }
}
```

实际 NeriApp 用该组件替代根 handler 和根视觉 Box，传 state/enabled/onDismiss，包住背景/模糊和现有播放器。不要同时保留另一个根 PredictiveDismissHandler。外层不变形、全屏屏障和内层视觉变换使露边不点穿。

底栏目标与两个迷你播放条可见性表达式统一用 `!showNowPlaying || revealsNowPlayingUnderlying`；原先真正关闭时的布局逻辑保留，避免手势进度引起内容高度每帧改变。reset 在重新开启而非确认关闭，确保退出形状不闪回。

- [ ] **Step 3: Make lyrics use the parent seekable transition.**

在现有 SharedTransitionLayout 内创建：

```kotlin
val lyricsTransition = rememberHostPredictiveBackTransition(
    targetState = showLyricsScreen,
    backEnabled = showLyricsScreen,
    backTargetState = false,
    onBack = { onShowLyricsScreenChange(false) },
    label = "lyrics_transition"
)
```

将当前 `AnimatedContent(targetState = showLyricsScreen, ...)` 改为 `lyricsTransition.AnimatedContent(...)`，删除 targetState 参数，保留当前 fade 规格、shared/animated scopes、两分支内容及原文封面歌词逻辑。删除 `LyricsScreen` 根 `BackHandler(onNavigateBack)`，保留页面按钮调用。不要动 NowPlayingScreen 队列选择/导出、MoreOptions 子页、歌词编辑/匹配/确认的 BackHandler；它们在父 helper 之后组合，继续优先。

- [ ] **Step 4: GREEN and fork regressions.**

Run: Task 2 的设备命令及 `./gradlew.bat :app:testDebugUnitTest --tests '*NowPlayingScreenTest' --tests '*WaveformSliderTest' --tests '*NeteaseScrobbleTrackerTest' --tests '*NeteaseRecentPlayReporterTest' --tests '*NeteaseRecentPlayQueueTest' --console=plain`。
Expected: 指定用例实际执行且零新增失败；记录每类数量。真实播放页手工左右滑到中途取消、歌词返回、打开更多菜单再返回、关闭重开；不用自动播放账号歌曲制造记录。

- [ ] **Step 5: Commit only Task 2 UI and test paths.**

Run: `git diff --check`；逐路径暂存本任务新组件、三个 UI 文件和测试，检查 staged diff；`git commit -m "feat(navigation): preview player and lyric back gestures"`。

### Task 3: Detail hosts and settings, preserving staged navigation

**Files:**
- Modify: `app/src/main/java/moe/ouom/neriplayer/ui/screen/host/{HomeHostScreen,ExploreHostScreen,LibraryHostScreen,SettingsHostScreen}.kt`。
- Modify: `app/src/main/java/moe/ouom/neriplayer/ui/screen/tab/SettingsScreen.kt`。
- Modify: `app/src/main/java/moe/ouom/neriplayer/ui/screen/tab/settings/page/MiuixSettingsScaffold.kt`。
- Test: `app/src/androidTest/java/moe/ouom/neriplayer/ui/screen/tab/PhoneSettingsPredictiveBackTest.kt`、`SettingsSplitPredictiveBackTest.kt`。
- Test: extend existing `app/src/test/java/moe/ouom/neriplayer/ui/screen/host/SettingsHostNavigationStateTest.kt` only if extracting a settled-state predicate.

**Interfaces:**
- Consumes: Task 1 `rememberHostPredictiveBackTransition`；现有详情 close/backTarget、`SettingsPage.backTargetPage()`、`SettingsScreenState.nextTowards()`。
- Produces: `SettingsPageHost(..., backEnabled: Boolean = false, onBack: () -> Unit = {}, content)`，默认值保持已有调用可编译；split 分支仍只挂一份左栏。
- Produces: `MiuixSettingsResponsiveDetailScaffold(..., predictiveBackEnabled: Boolean = false, ...)`，仅 split 内部 nested detail 使用，不创建第二层整页返回回调。

- [ ] **Step 1: Port phone settings tests and add split/staging assertions first.**

读取固定上游 `app/src/test/java/moe/ouom/neriplayer/ui/screen/tab/settings/navigation/PhoneSettingsPredictiveBackTest.kt`，移动到本地 `src/androidTest/.../ui/screen/tab/`，包改为 `moe.ouom.neriplayer.ui.screen.tab`；替换 rule import、`PhoneSettingsPageTransitionHost`→`SettingsPageHost`，添加 `splitLayout = false`，将上游 `canNavigateBackFromSettingsPage(...)` 改为 `activePage != null`。保留 UsbExclusive→Playback→home 和 cancel 不导航的全部断言。

split 测试直接组合现有 `MiuixSettingsResponsiveDetailScaffold`，依照现有 `SettingsPageHostTest.splitDetailKeepsAnimationForNestedPage` 的真实 Row/列表夹具，加入 `predictiveBackEnabled = activePage.backTargetPage() != null` 和真实 `onBack`。测试从 UsbExclusive 手势 0.5 时仍是 UsbExclusive、两个详情被绘制、左栏节点数等于 1；取消保持 UsbExclusive 和列表 index/offset；提交只变 Playback，根 Playback 没有额外回调；从 General→Accounts 普通切换仍不保留旧页面。不要把 upstream TabletSettingsNavigationState 所有者一并导入。

`SettingsSplitPredictiveBackTest.kt` 内容：

```kotlin
package moe.ouom.neriplayer.ui.screen.tab

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import moe.ouom.neriplayer.ui.screen.tab.settings.page.MiuixSettingsResponsiveDetailScaffold
import moe.ouom.neriplayer.ui.screen.tab.settings.page.SettingsPage
import moe.ouom.neriplayer.ui.screen.tab.settings.page.backTargetPage
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalMaterial3Api::class)
@RunWith(AndroidJUnit4::class)
class SettingsSplitPredictiveBackTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()
    private var page by mutableStateOf(SettingsPage.UsbExclusive)
    private var backs = 0
    private lateinit var homeList: LazyListState
    private lateinit var detailList: LazyListState
    private val dispatcher get() = composeRule.activity.onBackPressedDispatcher
    private fun setHost() {
        composeRule.setContent {
            homeList = rememberLazyListState(7, 13)
            detailList = rememberLazyListState(5, 11)
            MaterialTheme {
                MiuixSettingsResponsiveDetailScaffold(
                    title = page.name,
                    onBack = { backs++; page = page.backTargetPage() ?: page },
                    listState = detailList,
                    topAppBarState = rememberTopAppBarState(),
                    splitLayout = true,
                    selectedPage = page,
                    predictiveBackEnabled = page.backTargetPage() != null,
                    homeListState = homeList,
                    homeTopAppBarState = rememberTopAppBarState(),
                    homeTitle = { Text("Home", Modifier.testTag("left-pane")) },
                    homeContent = {
                        items(40) { Box(Modifier.height(100.dp)) }
                    },
                    detailContent = { shown ->
                        items(40) { index ->
                            Text("$shown-$index", Modifier.height(100.dp).testTag("detail-${shown.name}-$index"))
                        }
                    },
                    content = {}
                )
            }
        }
        composeRule.waitForIdle()
    }
    private fun start() {
        composeRule.runOnIdle {
            dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
        }
        composeRule.runOnIdle {
            dispatcher.dispatchOnBackProgressed(BackEventCompat(0f, 0f, 0.5f, BackEventCompat.EDGE_LEFT))
        }
        composeRule.waitForIdle()
    }
    @Test fun cancelKeepsOnePaneAndScroll() {
        setHost()
        val before = listOf(homeList.firstVisibleItemIndex, homeList.firstVisibleItemScrollOffset,
            detailList.firstVisibleItemIndex, detailList.firstVisibleItemScrollOffset)
        start()
        assertEquals(SettingsPage.UsbExclusive, page)
        composeRule.onAllNodesWithTag("left-pane").assertCountEquals(1)
        composeRule.onAllNodesWithTag("detail-UsbExclusive-5").assertCountEquals(1)
        composeRule.onAllNodesWithTag("detail-Playback-5").assertCountEquals(1)
        composeRule.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        composeRule.waitForIdle()
        assertEquals(SettingsPage.UsbExclusive, page)
        assertEquals(0, backs)
        assertEquals(before, listOf(homeList.firstVisibleItemIndex, homeList.firstVisibleItemScrollOffset,
            detailList.firstVisibleItemIndex, detailList.firstVisibleItemScrollOffset))
        composeRule.onAllNodesWithTag("left-pane").assertCountEquals(1)
    }
    @Test fun commitStopsAtPrimaryPage() {
        setHost(); start()
        composeRule.runOnIdle { dispatcher.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(SettingsPage.Playback, page)
        assertEquals(1, backs)
        composeRule.onAllNodesWithTag("left-pane").assertCountEquals(1)
        composeRule.runOnIdle { assertFalse(dispatcher.hasEnabledCallbacks()) }
    }
    @Test fun primarySwitchDoesNotKeepOldDetail() {
        page = SettingsPage.General; setHost()
        composeRule.runOnIdle { page = SettingsPage.Accounts }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("detail-General-5").assertCountEquals(0)
        composeRule.onAllNodesWithTag("detail-Accounts-5").assertCountEquals(1)
        composeRule.onAllNodesWithTag("left-pane").assertCountEquals(1)
    }
}
```

Run: `./gradlew.bat :app:assembleDebugAndroidTest --console=plain`，然后设备 class filter 为 `moe.ouom.neriplayer.ui.screen.tab.PhoneSettingsPredictiveBackTest,moe.ouom.neriplayer.ui.screen.tab.SettingsSplitPredictiveBackTest`。
Expected: 新参数未定义 RED；签名接通后继续观察未 seek 行为 RED，之后才替换转场。

- [ ] **Step 2: Replace collect-only host callbacks, retaining local back targets.**

Home/Explore/Library 在现有 `navigationTransition` 创建处换为 helper，`targetState` 仍为当前选中详情；`onBack` 调用当前关闭方法，不重写 warmup、saveable scroll 或删除关闭路径。Home target null；Explore 用已有 `resolveExploreSelectedDetailBackTarget(selectedDetail)`；Library 仅保持现有 NeteaseArtistAlbum→NeteaseArtist、其他→null，不新加关注/创作者页面。删除各自旧 collect-only handler，避免注册两个。

SettingsHost 将 helper 移到局部 `requestScreen` 定义之后，仍在消费 `navigationTransition` 之前。back target 是 `screenState.nextTowards(Settings)`；enabled 是 `requestedScreenState != Settings`；seek 仅在 `screenState == requestedScreenState && renderedScreenStates.toSet() == setOf(screenState)` 时开启；onBack 先 `requestScreen(requestedScreenState.nextTowards(Settings))`，若 Boolean 为 true，同步 `screenState = screenState.nextTowards(Settings)`。保留现有 queued advance、退出节点卸载等待、三个列表恢复和原动画规格。删除旧 handler。

- [ ] **Step 3: Wire settings phone and split paths without duplicating panes.**

phone `SettingsPageHost` 用 helper(target=activePage, backTarget=activePage?.backTargetPage(), backEnabled=backEnabled, onBack={onBack()}) 返回的 `transition.AnimatedContent`，保留旧 `isForwardSettingsPageTransition`、玻璃隔离和尺寸策略。split 分支维持原样，不对整个 Row 做 AnimatedContent。

SettingsScreen 删除原 activeSettingsPage BackHandler，在 `SettingsPageHost` 调用传 `backEnabled = !isSettingsSplitLayout && activeSettingsPage != null`、`onBack = ::navigateBackFromActiveSettingsPage`；在现有 responsive scaffold 调用传 `predictiveBackEnabled = isSettingsSplitLayout && selectedPage == activeSettingsPage && selectedPage.backTargetPage() != null`。保留所有返回按钮。

scaffold 只在现有 split nested `else -> AnimatedContent` 分支用 helper(target=selectedPage, backTarget=selectedPage.backTargetPage() ?: selectedPage, backEnabled=predictiveBackEnabled, onBack={onBack()}) 改为 transition.AnimatedContent。其他 primary 页直接绘制仍不动画；0.42/0.58 比例、左栏列表和原始转场/内容全部保留。

- [ ] **Step 4: GREEN and existing navigation regressions.**

Run: 上述 phone/split 新测试，外加设备 class filter `moe.ouom.neriplayer.ui.screen.tab.SettingsPageHostTest,moe.ouom.neriplayer.ui.screen.host.HostNavigationTransitionGeometryTest,moe.ouom.neriplayer.ui.screen.host.HostScrollPositionTest`；单测 `./gradlew.bat :app:testDebugUnitTest --tests '*SettingsHostNavigationStateTest' --tests '*ExploreHostScreenTest' --console=plain`。
Expected: 全部实际执行、零新增失败；验证 DownloadProgress→DownloadManager→Settings，动画中重复 back 只排队不跳页，取消不改 list index/offset。

- [ ] **Step 5: Commit scoped host/settings/test files.**

Run: `git diff --check`、逐文件暂存上述六个生产文件和新增/确有修改的测试；检查 staged diff；`git commit -m "feat(navigation): seek detail and settings back transitions"`。

### Task 4: Main-tab history ownership, isolation and final delivery

**Files:**
- Create: `app/src/main/java/moe/ouom/neriplayer/ui/MainTabPredictiveBackHandler.kt`。
- Modify: `app/src/main/java/moe/ouom/neriplayer/ui/MainTabLayerHost.kt`、`ui/NeriApp.kt`。
- Test: `app/src/androidTest/java/moe/ouom/neriplayer/ui/MainTabPredictiveBackHandlerTest.kt`。
- Update: `docs/reports/2026-10-15-selective-upstream-sync-report.md`（保留所有前批未提交内容）。

**Interfaces:**
- Consumes: Task 2 浮层 open/mounted；真实 `NavHostController` 历史；现有 layer controller、selected/pending route。
- Produces: `MainTabLayerTransitionState.beginPredictiveBack(targetRoute: String): Boolean`、`seekPredictiveBack(progress: Float)`、`cancelPredictiveBack()`、`commitPredictiveBack()`。
- Produces: `MainTabPredictiveBackHandler(navController, transitionState, selectedRoute, enabled, onBackCommitted: (String) -> Unit)`；`MainTabLayerHost` 显式 state 重载新增 `backHandlingEnabled: Boolean = true`。

- [ ] **Step 1: Port real-history tests first and observe RED.**

取固定上游 `app/src/test/java/moe/ouom/neriplayer/ui/navigation/MainTabPredictiveBackHandlerTest.kt`，移动到本地 `src/androidTest/.../ui/`；package/import `moe.ouom.neriplayer.ui.navigation`→`moe.ouom.neriplayer.ui`，替换 Compose rule import。保留 8 个真实 NavHost 测试：前一真实 entry 预览不改 selected/history；cancel/commit 保存滚动；普通 back；nested handler 优先；外部 detail 不被隐藏 tab 截获；in-flight tab 切换取消保留最新场景；手势中 history 改变不可弹出新 entry。

Run: `./gradlew.bat :app:assembleDebugAndroidTest --console=plain`，然后 `./gradlew.bat :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=moe.ouom.neriplayer.ui.MainTabPredictiveBackHandlerTest' --console=plain`。
Expected: 先接口缺失；最小接口存根后真实预览/历史所有权断言失败。不能以 target helper 测试代替真实 NavController 测试。

- [ ] **Step 2: Port only the controller and history handler, not the renderer redesign.**

handler 用固定上游 `app/src/main/java/moe/ouom/neriplayer/ui/navigation/MainTabPredictiveBackHandler.kt`，本地放 `ui/`，包名适配。保留捕获 originEntry/targetEntry identity、current enabled/selected 更新、`ownsHistory()`、`popBackStack()` 成功后才 commit/callback、取消 rollback 的完整逻辑。

从上游 `ui/navigation/MainTabLayerHost.kt` **只提取** `@Stable\ninternal class MainTabLayerTransitionController` 到文件末尾，替换本地同名 class；保留本地顶部数据模型、水平 paired-offset renderer 和常量。逐项核对该 class 仅依赖本地已有类型/常量，添加必要 imports，不移植上游 alpha/scale/平板渲染代码。

State wrapper 添加 forwarding 方法：begin 用 `restored = !visitedRoutes.add(targetRoute)`；seek/cancel/commit 原样转发。controller 必须保留 progress nonfinite 忽略/clamp、从已有切换进度继续、generation 抑制旧 job、取消回源、提交清队列和 request 新目标时中断手势的上游处理。

- [ ] **Step 3: Isolate inactive scene callbacks and wire root ownership.**

从固定上游相同文件提取完整 `MainTabSceneBackScope` 私有 composable。其逻辑首先使用 `LocalNavigationEventDispatcherOwner` 的 child owner enabled，fallback 使用 `LocalOnBackPressedDispatcherOwner` 加隔离 dispatcher；不要只支持 legacy dispatcher。适配 imports 后将本地 SaveableStateProvider/恢复/预备帧 effects 包入 scope(enabled=`backHandlingEnabled && scene.route == selectedRoute`)；保留当前 composition locals、玻璃 owner、滚动和帧准备逻辑。

NeriApp 中在 MainTabLayerHost 前注册 handler，确保子详情回调组合更晚。enabled 必须 `!showNowPlaying && !nowPlayingMounted && pendingMainTabRoute == null`；onBackCommitted 只更新 `selectedMainTabRoute = route`，不再次 navigate/pop。LayerHost 的 `backHandlingEnabled` 限制 `currentRoute == selectedMainTabRoute && !showNowPlaying && !nowPlayingMounted`，防止 retained tabs 或 overlay 下层抢返回。

- [ ] **Step 4: GREEN, whole-suite evidence and fresh review.**

Run: 新 main-tab class 命令，现有 `moe.ouom.neriplayer.ui.NeriAppNavigationTransitionTest,moe.ouom.neriplayer.ui.NeriAppNavigationIsolationTest`，再运行本计划所有新增设备测试；最后无 filter 的 `./gradlew.bat :app:testDebugUnitTest --console=plain`、`./gradlew.bat :app:assembleDebug --console=plain`、`./gradlew.bat :app:lintDebug --console=plain`，分开运行并记录各自 exit code/数量。lint 如需后台运行，等待完成通知，不重复启动占用 CPU；不能未完成就写通过。
Expected: 本批新增设备用例全部执行通过；完整单测没有超出原四项的新失败；APK 构建成功。完整单测仍红和旧 startup Important 未关闭时明确阻止合并，不以局部绿替代。

使用 requesting-code-review 做本批一次新上下文整批 review，范围是本计划提交/未提交 UI 接入，提供 spec、plan、ledger、Review Focus 和旧未解决事项边界。按实际用户影响处理 Important/Critical，修复必须有 RED→GREEN；不自动修复无关旧批问题、不重复重跑 reviewer 来代替测试。

- [ ] **Step 5: Build the reviewed version, upgrade-install and record provenance.**

Run: 最后 source 改动后再 `./gradlew.bat :app:assembleDebug --console=plain`，读取 `app/build/outputs/apk/debug/output-metadata.json` 和 APK SHA256；`adb devices -l` 核实后 `adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk`，`adb -s emulator-5554 shell am start -W -n com.zoinve.neriplayer/moe.ouom.neriplayer.activity.MainActivity`。
Expected: build exit 0、install Success、launch Status ok，包版本经 dumpsys 核实；不 wipe/uninstall。不把安装启动等同于手势测试通过。

在 Fusion API 35 开启手势导航（若需更改用户设置先说明），手工检查左右边缘取消/提交、播放页露出底栏/迷你条且不点穿、歌词/弹窗优先、主标签真实历史与滚动、设置手机/分栏行为。报告区分自动 dispatcher 测试、实际系统边缘手势和未验证的其他 Android 版本；不擅自更改登录状态。

报告记录固定来源、逐批适配、测试命令/数量、APK version/hash、用户数据保留、原四项失败/旧 startup Important/lint 真实状态、DSP 尚未开始；git diff 检查无签名/账号数据。逐路径提交本任务 UI/test 和报告时检查报告包含的是已记录的前批真实证据而非新功能混入；提交信息 `feat(navigation): preview main-tab back history safely`。不自动合并 master 或 push。

## Plan self-review and handoff

- [x] Spec coverage: 返回行和取消/提交覆盖 Task 1–4；分支定制保护见 Task 2/最终回归；DSP/其他歌词/剩余稳定性明确后续，未删除目标。
- [x] File/type mapping: 当前扁平 `ui/`、SettingsScreen 本地 host、双栏 scaffold 和四个 host 的现有路径已核对；不引用上游新增 settings/navigation 所有者。
- [x] TDD: 每个代码任务先测试和行为 RED，后实现和相同 GREEN；共享 helper、真实 history、手机/双栏、overlay 优先级均有归属。
- [x] Review Focus: 五类输入均落实到所属任务；原有 failures/旧 review issues 不伪装为本批已解决。
- [x] Scope: 无官网/评论/关注/WebDAV/批量导入/全仓模块化/构建工具升级；保留已验收未提交修复。
- [x] User reviewed this written plan: “确认”. 已选执行方式继续为本会话 Native，不重复询问。
