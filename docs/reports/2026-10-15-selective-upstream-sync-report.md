# 上游选择性同步：实施启动报告

日期：2026-10-15。状态：**首批 #477 正在隔离分支实现；不代表全部选定功能已同步**。

## 结论

可以继续按批准的选择性移植方案推进，不需要先整体合并上游。当前分支能够构建 Debug APK，但全量单元测试不是全绿：3186 个测试中，3180 通过、4 失败、2 跳过。必须把这 4 个原有失败与移植回归区分开；不能屏蔽测试后宣称全量通过。

设计依据：[选择性同步设计](../superpowers/specs/2026-10-15-selective-upstream-sync-design.md)。用户已要求“写报告并开始工作”，本报告记录实际开始的检查和后续执行边界。

## 版本与保护边界

| 项目 | 固定值或要求 |
| --- | --- |
| 本地功能基线 | `07c05d68597ae34d89b5b3b804934451a4ac0d4f` |
| 上游参照 | `0dfa1d90eff4aa53141e260f056ce999dc573b4d` |
| 当前文档分支 | `docs/selective-upstream-sync-design`；设计提交 `28c00993` |
| master / origin/master | 保留在 `07c05d68`，不自动合并或推送 |
| Release 包名 | 保留 `com.zoinve.neriplayer`；不变更原有签名或 ABI 策略 |
| 分支功能 | 保留网易云服务端记录/榜单/结束及单曲循环上报、线性进度条和封面歌词定制、JSON null 缓存修复 |
| 数据与范围 | 不清空用户数据，不迁移 WebDAV/ZSTD 协议，不引入全仓模块化及无关功能 |

正式功能修改使用独立集成分支或 worktree；不在文档分支上混入实现。

## 已实际执行

1. 检查 Git 状态：开始检查时只有自建 `.planning/` 未跟踪，没有业务源码差异。
2. 检查四个子模块：均已初始化，工作树提交与记录的 gitlink 一致。
3. 检查工具链：Gradle 9.4.1；Gradle 实际使用 Android Studio JBR 25.0.2。普通终端 `java -version` 是 Oracle 17.0.12，两者不能混为一谈。
4. Android SDK 通过既有 `local.properties` 定位；无需更改全局环境或安装新工具。
5. 执行 offload 策略与启动服务规划器两个现有测试类：通过，48 秒。
6. 执行全量单元测试：失败，39 秒，3186 个测试、4 失败、2 跳过。组合命令中的 APK 打包因此未完成。
7. 单独执行 `:app:assembleDebug`：通过，15 秒；四种 Debug ABI 的原生构建均通过。

实际命令：

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests moe.ouom.neriplayer.core.player.policy.offload.PlaybackAudioOffloadPolicyTest --tests moe.ouom.neriplayer.core.startup.player.PlayerStartupServiceSyncPlannerTest --console=plain
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --console=plain
.\gradlew.bat :app:assembleDebug --console=plain
```

基线 APK：`app/build/outputs/apk/debug/app-debug.apk`，本次构建大小 53,947,787 字节。**它仍是原有功能基线，不包含本次待同步功能，也不代表可覆盖原签名正式版。**

日志：`.planning/2026-10-15-upstream-sync-assessment/baseline-build.log`。JUnit XML：`app/build/test-results/testDebugUnitTest/`；HTML：`app/build/reports/tests/testDebugUnitTest/index.html`。

## 原有测试失败与初步定位

| 测试 | 失败位置与证据 | 当前判断 |
| --- | --- | --- |
| `ManagedDownloadStorageDeleteSemanticsTest`：file delete guard rejects paths outside managed root | 第 157 行，受管目录内文件的正向断言失败 | 测试生成 Windows 临时路径；删除保护只将 `/` 开头的引用当文件路径，其余走文档树分支 |
| `CustomSongCoverStorageTest`：local original cover is copied to a stable private file | 断言实际在第 53 行；结果不是 `file:` 引用 | Windows 绝对路径未进入本地文件解析；需核对文件 URI 测试输入与解析器约定 |
| `LocalPlaylistRepositoryTest`：downloaded favorite removal and readd retain the remote source | 第 240 行；应清空的 mediaUri 仍为 `C:\...\downloaded-song.mp3` | 本地路径识别与宿主平台路径格式不一致，需继续追踪下载源还原链 |
| 同类：adding downloaded copy to regular playlist retains remote source and sync identity | 第 320 行，同样保留 Windows 路径 | 与上一项同类，不是本次修改产生的回归 |

现有证据指向 Windows 测试输入与 Android 路径约定差异，但尚未通过修改及重跑证明全部根因。**不为测试通过而扩大删除权限，不跳过或删除这些测试，也不把这四项直接归因于 Android 设备故障。** 后续基线修正应独立提交并保留安全边界测试；在解决前，全量回归持续报告为未通过。

## 分批交付路线

这些是交付批次，不是允许直接 cherry-pick 的整提交清单。每个子系统另写可执行计划，防止把 DSP、权限、歌词、导航混成一个不可审查的大补丁。

| 批次 | 交付内容 | 上游来源与验收重点 | 状态 |
| --- | --- | --- | --- |
| 0 | 基线与分支定制保护 | Git/子模块/工具链、现有测试及 Debug 构建 | 已检查；4 个原有测试失败待解决 |
| 1 | 后台启动与过期 offload 回调 | `0a0f4787`（#477）；不等 UI 帧、启动失败保留请求、前台恢复重试、过期回调不重建音频链 | 两项已实现；定向测试和 Debug 构建通过，审核与 lint 进行中 |
| 2 | 其余播放稳定性和本地格式 | `8b5a9fcd`、`6bf049b0`、`c54884d3`、相关后续修复；旧任务身份校验、切歌/停滞/AAC/MP3 | 未移植 |
| 3 | 歌词源/音译/快捷开关 | `b1cc3b6e`、`86f16f00`、`2fe5996b`、`2aa95880`、`c536c0d8`；缓存优先、时间轴/偏移、跨歌隔离 | 未移植 |
| 4 | 原生 DSP、扬声器与 USB | `285beb6b`、`cdba30d2` 及直接相关修复；native ABI、总开关、路由、bit-perfect、失败降级 | 未移植 |
| 5 | 悬浮歌词与超级岛 | `b2eeff1d`、`d43ee119`；默认关闭、权限显式授权、不支持设备降级 | 未移植 |
| 6 | 预测性返回与联合回归 | 按文件提取 `400e278f`、`0dfa1d90`；取消恢复/提交一次、分支定制回归 | 未移植 |

第一批计划：[后台服务启动与过期回调](../superpowers/plans/2026-10-15-playback-startup-offload.md)。选择 #477 作为首批，是因为对应类已存在于当前 app 架构，能独立测试，无需先引入新模块结构。

## 风险与尚未执行的验证

- 首批上游使用新的 `setEnabledChangeListener` 接口；本地只有 `AudioReactive.onEnabledChanged`。只适配行为，不照搬不存在的接口。
- 服务启动已返回 Boolean，但本地协调器丢弃结果，且等待 UI 帧。修改必须同时覆盖协调器与 Compose 生命周期接线。
- DSP/USB Kotlin、JNI 与 C++ 必须成组接入；构建通过不等于 DAC 可用。
- lint 已执行但两次超时，尚无通过结论；正在单独诊断。未执行 instrumentation、设备安装或人工操作验证；没有确认可用的手机、USB DAC 或超级岛授权。
- 未读取账号 Cookie、签名密码，未发布 Release、未推送远程。后续不得为测试请求真实凭据入库。

## 下一交付门槛

用户已选择“本会话完成”，首批在 `sync/startup-offload`、`.worktrees/startup-offload/` 按红—绿测试循环实施；每批保留来源和适配记录。基线失败没有修正前，不能宣称“全部测试通过”，更不能将部分完成表述为三类功能已经同步完毕。

## 首批执行记录

### Task 1：过期 AudioReactive 回调

- 来源：`0a0f4787`；固定上游最终版策略一致，未复制其后 DSP/模块化变更。
- 本地适配：保留 `AudioReactive.onEnabledChanged`，在 `mainScope` 回调实际执行时读取 `AudioReactive.enabled`，与事件值不同则跳过音频链更新。
- 回归：完整 8 行独立字面量真值表，保留原 6 个策略测试。先出现缺少参数的编译失败；补签名保留旧逻辑后，7 个测试中 1 个断言失败；修复后 7 个全部通过（17 秒）。
- 全量：3187 个测试，4 个原有失败、2 个跳过（23 秒），失败名称与基线一致。未禁用测试，也未改动文件删除/封面/歌单逻辑。
- 实施裁定：用独立字面量期望值代替计划示例中的期望值计算，避免测试复制实现逻辑；成本是需人工核对 8 种组合。
- 实施裁定：原有 Windows 路径测试失败单独保留并报告，不扩大删除权限、不混入无关修复；全量测试门槛仍未通过。

### Task 2：服务请求延期与前台重试

- 来源：`0a0f4787`；保留本地日志/命令包和现有服务接口，不引入模块化依赖。
- 协调器不再等待 UI 帧；强制前台请求立即执行，普通本地命令保留 450ms 延时。启动返回 false 时保存 pending；重试时按队列、最新 bootstrap 规划及播放意图判断是否仍有效。
- Compose 接线仅在 RESUMED 且窗口聚焦时收集 pending；失焦取消收集，同一失败请求不重复发射，不设置轮询。播放器初始化原有的单独帧等待不变。
- TDD：先写 7 个测试，因缺少请求/延期 API 出现预期编译失败（16 秒）；实现后协调器 7、规划器 7、offload 7，共 21 个定向测试通过，无跳过（19 秒）。
- 全量：3194 个测试，3188 通过、4 失败、2 跳过（42 秒）。失败逐项与基线第 47 节所列四项一致，没有新增失败。
- 独立 `:app:assembleDebug` 通过（16 秒，99 个任务）；四种 Debug ABI 的原生构建执行。APK 在当前隔离 worktree 的 `app/build/outputs/apk/debug/app-debug.apk`，包含本批修复，不含后续 DSP/歌词等功能。
- `:app:assembleDebug :app:lintDebug` 分别在工具 120 秒和 600 秒上限中断，均到达 APK 组装，未产出 lint 结论。daemon 日志记录客户端断开/取消超时；单独无工具时限的 lint 正在诊断，未压制规则。
- 设备限制、真实生命周期/焦点切换和无 UI 帧启动仍未实机验证；单元测试不能证明系统前台服务策略允许启动。没有安装、发布、合并 master 或推送。
