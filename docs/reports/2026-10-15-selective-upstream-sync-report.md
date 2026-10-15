# 上游选择性同步：实施启动报告

## 预见性返回：已实现，最终复核/部署进行中
- 用户确认书面计划，按 Native 在隔离分支实施；DSP 尚未开始，保留此前用户验收的云端记录修复，数据保护仍是要求，但模拟器测试卸载事故及其影响必须如实记录，见下。固定参照 `0dfa1d90`，不整提交引入 #506/#532 的其他改版。
- 已接入播放浮层跟手缩放/位移/圆角与全屏点击屏障、歌词层优先返回、四类详情、手机及分栏设置内部返回、真实主标签历史预览与失效 entry 防护。取消复原，提交才修改导航；保留线性进度条/封面歌词和旧水平标签布局，不引入新模块/构建依赖。
- Tasks 1–3 提交 `c8ea431f`、`28d91bd0`、`9bc48356`；主标签接线与最终复核修正一起归档。已验收听歌修复独立提交 `c6a01b6c`，纳入本次用户要求的本地主线合并。
- TDD：新共享 helper、播放/歌词、手机/双栏、历史 handler 均先观察到接口 RED 和真实设备行为 RED，再通过。32 个新增设备用例全通过（2分43秒，0跳过）；详情/设置已有几何与滚动回归加新设置用例14个通过（72秒）。旧主标签导航/隔离21项单独重跑通过（3分21秒，0跳过）。先前组合53项执行超时并出现 ActivityScenario teardown 超时，不能把该次运行算通过；未屏蔽测试。
- 最新全量 `:app:testDebugUnitTest`：3210个，3204通过、原有4失败、2跳过（26秒），失败名称仍为下文四项；没有新增单元测试失败。全量不绿，原启动批次两个 Important 未关闭。用户随后明确要求“原有失败不处理，直接并入master”，因此按显式例外准备本地合并；不能把这一指令称为测试通过，也不会自动推送。
- 独立只读审查完成：0 Critical、5 Important、0 Minor。逐项核实并以一次 TDD 修正：NavHost 注册顺序抢占标签 handler，滑动退出会带走点击屏障，退出连续 Back 可退底层，禁用 retained 场景不使已开始手势失效，分栏父/子页共用滚动/appbar 状态。新增真实生产边界、真实 slideOut/二次 Back、overlay/切页/重新启用所有权及不等长页面保存位置回归；先观察22项10失败，再修正4项后21通过/仅旧手势失效失败，最终38项全部通过。不能用之前32项通过代替这些检查。
- 原后台 lint 在分析阶段由代理明确取消以运行已审查的源码修正（只停止核实的当前 worktree client/daemon）；无 lint 结果，未禁用规则。最终修正包、真实系统边缘手势尚未完成；下面历史包版本/哈希不是本批最终包。
- 最终修正后的38项新增设备用例全部通过（3分22秒，0失败/跳过）；旧手势在 overlay 打开、切页及重新启用后均不再修改旧详情，slideOut 过程中点击和二次返回均被屏障消耗，父/子页不等长时保留各自滚动位置。旧导航/几何/滚动最终30项全部通过（4分4秒，0失败/跳过）。
- **设备数据风险更正：** connected 测试后 `pm list packages` 和 `-u` 均找不到 `com.zoinve.neriplayer`，启动返回 Activity 不存在。核对本机 AGP9.2.1 源码，`android.injected.androidTest.leaveApksInstalledAfterRun` 默认 false，即测试结束卸载所装 APK。这是代理未预先防止的测试工具副作用；虽然没有手动卸载/清数据命令，不能声称本批保持了该模拟器的登录数据。已告知用户，后续测试强制该参数为 true，最终重新安装；可能需要用户重新登录。没有读取账号存储或尝试伪造/恢复凭据。

## 最新检查包：最近播放请求复核修正
- 独立复核发现新请求未遵循动态代理设置、并发切歌请求可能乱序；另指出 EAPI 加密鉴权/设备头的兼容性验证不足。核对现有 `DynamicProxySelector` 和公开请求封装后修正，不使用共享可变账号 CookieJar，不修改持久化 Cookie。
- startplay 请求在播放退出边界先按顺序入队，再在 IO 执行；原 NCBL 文件上报仍独立执行。补齐加密 `header` 和 `e_r=false`，保留捕获的登录/CSRF/设备上下文，仅请求本身使用 os=osx；HTTP Cookie 值编码，支持带中文/空格的设备名。未构造虚假完整播放或本地伪云端记录。
- 回归先因缺队列接口编译失败，再在原传输/无 header/并发队列下观察到 7 个测试中 3 个断言失败；修正后通过。另一个中文设备名用例先失败再通过。最终 25 个定向测试全通过（reporter6、queue2、client9、tracker8，17秒）；全量 3210 个测试，3204通过、仍为原有4失败、2跳过、0错误（24秒）。原有失败名称在下文保留，未屏蔽测试。lint 未重新运行，首批两个启动审查问题仍未修复。
- 最新 `:app:assembleDebug` 30秒成功、99项任务；覆盖安装 `emulator-5554` 返回 Success，MainActivity WARM2721ms / Status=ok，PID6836。安装版本 `4ce3ecc3.10151934` / code26101519，包含尚未提交的修复；SHA256 `4C6C4EA72303BD65B71769FF29D8F774259D6256E18C93853576E2D4FB6394A0`。未卸载、清除数据或更换登录态。
- 部署时未独立观察 startplay/云端列表；随后用户回复“可以了”，按用户验收关闭此修复阶段，而非声称代理独立查询了网易云账号入库结果。此前版本的部署记录是历史证据。

## 云端最近播放仍缺失：第二阶段排查与修复
- 用户复现“播放几秒切歌，云端最近播放还是无记录”。模拟器 PID5569 日志确认15次真实切歌已发送 NCBL，实际时长约1–35秒，均通过 code200/successfiles 的文件接收检查。该检查只证明日志文件被接收，不证明云端最近播放已经入库；不能据此声称服务端同步正常或认定是几秒门槛。
- 当前协议缺少云端最近播放使用的 EAPI `/api/feedback/weblog`、`action=startplay`；现有 `_plv/_pld` 与此不是同一事件。公开 api-enhanced 的 scrobble/record_recent_song 协议参考与本地读取端点一致。继续原已授权修复，新增独立 startplay 请求，不伪造 time/end/完整播放，不替换原 NCBL 排行上报。
- 请求使用切歌时捕获的登录快照，仅本次请求设置 os=osx，不改持久化凭据；成功回执通知最近播放页面重新拉取服务端列表，避免先于上传完成的旧列表一直留在页面。日志分别记录 startplay HTTP/业务码、最近播放读取数量，原“上报成功”明确改成“文件接收成功，未验证云端入库”。
- 新增4个请求边界测试，先观测缺 API 编译失败，再观测空实现下成功路径断言失败；实现后21个定向测试通过（21秒：新 reporter4、client9、tracker8）。全量3206个测试：3200通过、仍为下文4个原有失败、2跳过、0错误（28秒），未新增失败。未运行 lint。
- `:app:assembleDebug` 29秒成功、99项任务；`adb install -r` 成功，MainActivity Status=ok（WARM3050ms），PID6552，保留数据和登录态。版本 `4ce3ecc3.10151923` / code26101519；APK SHA256 `34C136FF9DD52043C1DD36BC497B7FD4A59E01A65D6E85B7C59277D33B2CB889`。独立审查已启动尚待结果，真实 startplay 回执和云端列表可见结果仍待用户实际播放验证，不使用本地列表假冒云端结果，不声称上传文件成功等于云端入库。

## 手动切歌上报修复（用户确认：加入再编译）
- 已补中央切歌/重播、实际播放状态、自然结束和原生单曲循环接线；使用单调时钟累计每次播放的实际收听时间，不使用进度条位置或最后一次本地统计增量。
- 暂停/缓冲不计时；同一曲目资料更新不切断会话，显式重播关闭旧会话；自然结束后切歌不再次上报旧会话。少于 1 秒不发送零秒记录，发送时不超过已知曲长；保留原网易云鉴权和上报协议。
- 8 个新增测试先在空实现下全部断言失败，再实现通过；连同本地统计、offload 和启动协调器共 31 个定向测试通过。全量 3202 个测试：3196 通过、4 个原有失败、2 跳过。四项失败名称见下文，未新增失败、未屏蔽测试。
- `:app:assembleDebug` 成功（28 秒，99 项任务，四种 native Debug ABI）。覆盖安装到 `emulator-5554` 成功，MainActivity 启动 Status=ok（WARM，2431ms，PID 5569），未卸载或清除数据；安装版本 `4ce3ecc3.10151911` / code `26101519`，包含此次尚未提交的切歌修复。
- APK：`app/build/outputs/apk/debug/app-debug.apk`，SHA256 `57D25799A117570005155C52B12685EF3571518101274B98BED86FC3E6D3697E`。独立只读复核完成，此次切歌上报修复未发现新增 Critical/Important/Minor 问题；复核后未修改源码，已安装包无需更换。这是客户端触发修复，不代表已验证网易云服务端接受或排行即时更新；未读取凭据、未伪造测试听歌记录。此前两个启动审查问题仍未修复，本包不代表分支可以合并。

日期：2026-10-15。历史首批 #477 状态：测试包已安装并启动于模拟器，审查发现两项待修复边界；这两项仍未修复。本批导航验证与用户明确要求的合并例外见顶部，不代表全部选定功能（如 DSP）已同步。

## 结论

可以继续按批准的选择性移植方案推进，不需要先整体合并上游。当前分支能够构建 Debug APK，但全量单元测试不是全绿：最新 3210 个测试中，3204 通过、4 失败、2 跳过（移植前为 3186 个）。必须把这 4 个原有失败与移植回归区分开；不能屏蔽测试后宣称全量通过。

设计依据：[选择性同步设计](../superpowers/specs/2026-10-15-selective-upstream-sync-design.md)。用户已要求“写报告并开始工作”，本报告记录实际开始的检查和后续执行边界。

## 版本与保护边界

| 项目 | 固定值或要求 |
| --- | --- |
| 本地功能基线 | `07c05d68597ae34d89b5b3b804934451a4ac0d4f` |
| 上游参照 | `0dfa1d90eff4aa53141e260f056ce999dc573b4d` |
| 初始文档分支 | `docs/selective-upstream-sync-design`；设计提交 `28c00993` |
| master / origin/master | 用户明确要求测试后本地合并到 `master`；`origin/master` 保持 `07c05d68`，不自动推送 |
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
| 6 | 预测性返回与联合回归 | 按文件提取 `400e278f`、`0dfa1d90`；取消恢复/提交一次、分支定制回归 | 已实现，32项新增与21项旧导航设备测试通过；最终审查/lint/部署进行中 |

第一批计划：[后台服务启动与过期回调](../superpowers/plans/2026-10-15-playback-startup-offload.md)。选择 #477 作为首批，是因为对应类已存在于当前 app 架构，能独立测试，无需先引入新模块结构。

## 风险与尚未执行的验证

- 首批上游使用新的 `setEnabledChangeListener` 接口；本地只有 `AudioReactive.onEnabledChanged`。只适配行为，不照搬不存在的接口。
- 服务启动已返回 Boolean，但本地协调器丢弃结果，且等待 UI 帧。修改必须同时覆盖协调器与 Compose 生命周期接线。
- DSP/USB Kotlin、JNI 与 C++ 必须成组接入；构建通过不等于 DAC 可用。
- lint 已执行但两次超时，单独诊断随后因用户优先要求安装测试包而停止，尚无通过结论。已执行模拟器安装和冷启动，未执行 instrumentation、完整生命周期/播放验证；没有确认可用的手机、USB DAC 或超级岛授权。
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
- `:app:assembleDebug :app:lintDebug` 分别在工具 120 秒和 600 秒上限中断，均到达 APK 组装，未产出 lint 结论。daemon 日志记录客户端断开/取消超时；单独诊断因用户要求优先部署而停止，未压制规则。
- 设备限制、真实生命周期/焦点切换和无 UI 帧启动仍未实机验证；单元测试不能证明系统前台服务策略允许启动。随后仅按用户要求安装 Debug 模拟器测试包，没有发布、合并 master 或推送。

## 模拟器检查包与独立审查

- 用户要求“编译一个包到虚拟机，我检查一下”。无已连接设备时启动本机唯一 AVD `Fusion_API_35`，设备 `emulator-5554`（x86_64）。未擦除 AVD，未卸载应用或清除数据。
- 优先部署前，核对 lint 客户端确为当前 worktree 的 `:app:lintDebug --no-daemon` 和所属 daemon 后，仅停止这两个进程；后台命令退出1，不能称为 lint 通过。
- 重新执行 `:app:assembleDebug` 成功（20秒，99任务）；包名 `com.zoinve.neriplayer`，版本 `4ce3ecc3.10151849`。APK：`app/build/outputs/apk/debug/app-debug.apk`；SHA256 `47A324899580C6E1BB16EFC7BCE5A435583FE69C551CD471E8A01252921063DC`。
- `adb -s emulator-5554 install -r` 返回 Success；启动 `moe.ouom.neriplayer.activity.MainActivity` 返回 Status:ok，冷启动2891ms，进程3782且 topResumedActivity 为本应用。仅证明安装/启动成功，不代表播放测试通过。
- 独立审查无 Critical/Minor，发现两项 Important：暂停队列的有效被动同步在重试时被错误丢弃；普通本地命令450ms延迟结束前缺少首次请求失效复查（后者为继承问题，但计划的失效覆盖未完整实现）。两项保留为待修复，不接受合并，当前用户检查包仍含这些边界问题。
- 审查建议补焦点/生命周期收集层自动测试；DSP/歌词等明确后续批次、四项原有路径失败及播放器初始化单独帧等待均不作为本批修复项。当前按用户要求先提供检查包，没有在部署过程中修改产品代码。

## 听歌记录排查：手动切歌不上报

- 用户确认现象是“新播放不上报”，具体操作是“手动切歌后没增加”。
- 当前上报入口仅在自然结束 `handleTrackEnded()` 和单曲循环回绕 `handleRepeatOneTrackLooped()` 调用；分别位于 `PlayerManagerPlaybackExtensions.kt:542`、`:1493`。`nextImpl()` 直接切换到下一首，没有调用上报入口（`:1838–1904`）。因此手动切歌不会发起 PLV/PLD 上传，不是已观测到的网络上传失败。
- 模拟器进程3782的缓冲日志中存在多次手动 NEXT / playAtIndex，查询时自然结束、循环回绕和 NeteaseScrobble 条目均为0。日志仅筛选相关事件并脱敏，不读取 Cookie 存储；没有发送调试上报、修改服务端听歌记录或操作播放进度来伪造完整播放。
- 与原 master `07c05d68` 对比，播放切换文件、网易云上报入口和协议实现的 Git diff 均为空；上述行为是原有实现限制，不是本批移除/遗漏了手动切歌上报逻辑。
- 另一个相关限制：现有入口固定令 `playedMs = durationMs`，只适合其原定的完整播放场景。若扩展手动切歌，应按实际有效收听时长上报并与自然结束/循环事件去重，不能直接在 next 中把未听完的歌按整首上报。
- 本轮仅检查，未修改产品代码、重新打包或运行 Gradle 测试；尚未验证自然完整播放后的服务端接收及排行更新情况，也未断言该链路正常。后续修改上报行为需单独确认。

## 再次编译部署

- 按用户“重新编译到虚拟机”要求，再次执行 `:app:assembleDebug`，16秒成功；通过 `adb install -r` 覆盖安装到 `emulator-5554`，未卸载或清除数据。
- 版本 `4ce3ecc3.10151900`；启动 MainActivity 返回 `Status: ok`，进程4967。APK SHA256：`2083CDA1626984E305600DBDEE78CBAD597BD0114FE0693202EE3AC0E689367D`。
- 本次只重新构建部署，没有产品代码改动，尚未加入手动切歌上报修复；未重跑测试或 lint，不改变此前验证限制。
