# Task review t0131（reviewer_focus: 代码）

- task：`t0131_multi_vlm_profiles_and_multimodal_probe`
- spec：`docs/tasks/t0131_multi_vlm_profiles_and_multimodal_probe/task.md`
- diff_anchor：`0025037a9d6b1e0d9dabf76a0873eac21922ecbf`
- target：`git diff 0025037a9d6b1e0d9dabf76a0873eac21922ecbf`
- round：1
- reviewed_at：2026-12-09T07:20:13+08:00

reviewed_scope: 8ef427ce302f42a4

## Findings

### t0131_code_f0001 - 非法 Base URL 在探测/保存时抛未捕获 IllegalArgumentException，设置页崩溃

- 严重度：important
- 锚点：行为缺陷。输入含空格或非法端口的 Base URL（如 `http://exa mple.com/v1`、`http://api.x.com:abc/v1`）后点「测试连接与多模态」或「保存模型」，设置页不显示中文诊断而是崩溃/按钮永久禁用；同时偏离 AC-0002「展示清晰可诊断的中文报错」。
- 位置：`src/app/src/main/java/com/aiou/agent/agent/vlm_probe.kt:183`（请求构造位于 `189` 行 `try` 之外）、`src/app/src/main/java/com/aiou/agent/agent/vlm_profile.kt:29`、`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1037`
- 问题：`VlmProfile.validationError()` 只校验 `http://`/`https://` 前缀（`vlm_profile.kt:29-32`），不校验 URL 能否解析。`VlmMultimodalProbe.probe` 在进入 `try` 前执行 `Request.Builder().url(profile.endpoint())`；OkHttp 4.12.0 对含空格 host、非数字端口、非法 IPv6 抛 `IllegalArgumentException`（本地实测：`http://exa mple.com/v1`、`http://foo:abc/v1`、`http://[::1/v1` 均抛）。该异常经 `withContext(Dispatchers.IO)` 抛回 `lifecycleScope.launch`，全仓无 `CoroutineExceptionHandler`（已 grep 确认），走 Android 默认主线程未捕获处理器 → Activity 崩溃；即使被系统吞掉，`testButton/saveButton.isEnabled = true` 也永不执行，界面卡死。同一未保护构造在 `src/app/src/main/java/com/aiou/agent/agent/vlm_client.kt:36` 的运行期路径，只是被 `runManagedGoal` 的外层 catch 变成「任务异常：Invalid URL host」，用户仍拿不到配置类诊断。
- 建议：把请求构造移入 `try`，捕获 `IllegalArgumentException` 返回 `INVALID_RESPONSE` + 「接口地址格式不正确，请检查 Base URL」；或在 `VlmProfile.validationError()` 用 `HttpUrl.parse` 做可解析校验；`VlmClient.decide` 同步加固。

### t0131_code_f0002 - 视觉真值匹配仅接受「左…右…」语序，合法多模态回复会被误判为非多模态并阻止保存

- 严重度：important
- 锚点：行为缺陷。真实能看图的模型若回答「红色在左，蓝色在右」或英文「left red, right blue」，被判为非多模态、弹「该模型不支持图片输入…欧宝强制要求使用多模态视觉大模型」且无法保存；AC-0002 要求真实识别出图像特征的多模态模型正常判定通过。
- 位置：`src/app/src/main/java/com/aiou/agent/agent/vlm_probe.kt:48`
- 问题：`matches()` 只取第一个「左」到第一个「右」之间的子串再查左色，右色只查「右」之后。回复「红色在左，蓝色在右」压缩为 `红色在左蓝色在右`，`leftPart = "左蓝色在"` 不含「红」→ 直接 false；「红左蓝右」同理；英文回复无「左/右」字符一律 false。失败统一映射为 `VlmProbeStatus.NON_MULTIMODAL`（`vlm_probe.kt:259`），把「格式不合」误诊成「模型不支持图片输入」，用户会误换模型。
- 建议：提升匹配容错而不是只看方位词前后顺序：同时接受「X 在左 / Y 在右」、方位词前后固定窗口内出现对应颜色、以及 `left/right` + 英文色名；仍要求左右两半各自命中对应颜色，且整段不含「无图」才判绿。

### t0131_code_f0003 - 视觉真值随机空间仅 8 种组合，纯文本模型固定瞎猜每轮有 1/8 概率蒙过保存门禁

- 严重度：minor
- 锚点：行为缺陷（门禁强度）。纯文本模型不返回「无图」而固定回答「左红，右蓝」时，遇到当次挑战恰为红/蓝顺序即可通过探测并被保存。
- 位置：`src/app/src/main/java/com/aiou/agent/agent/vlm_probe.kt:30`、`src/app/src/main/java/com/aiou/agent/agent/vlm_probe.kt:135`
- 问题：`HIGH_CONTRAST_PAIRS` 固定 4 组 × 左右交换 = 8 种均匀挑战；任何确定性猜测（如单个模型常见猜测「左红，右蓝」，正好是第一组未交换）单轮命中概率 1/8，用户重复点「保存模型」5 轮累计约 49%。`AC-0002` 声称能「精准拦截」HTTP 200 吞图纯文本模型，8 组合的熵偏低。
- 建议：从 `PALETTE` 中独立抽两种互异颜色（56 组合），或连续两轮挑战都命中才判通过；改动量极小，且现有 `matches()` 逻辑可直接复用。

### t0131_code_f0004 - 运行期非多模态中止复用 `STATUS_STOPPED_STUCK`，历史卡片显示「无变化中止」

- 严重度：minor
- 锚点：行为缺陷（状态语义）。上游拒绝图片导致任务立即中止后，任务历史/卡片状态文案是「无变化中止」，与真实原因不符。
- 位置：`src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt:161`、`src/app/src/main/java/com/aiou/agent/agent/task_notebook.kt:98`
- 问题：中止分支 `session.finishWith(LocalAgentRuntime.STATUS_STOPPED_STUCK, …)`，而 `statusLabel` 把 `stopped_stuck` 渲染为「无变化中止」。用户虽然能通过 `feedback.notify` 收到多模态文案（`local_agent_runtime.kt:162`）和 `blockedReason`，但历史记录标签语义错误，后续按状态统计/引导也会归到「卡住」类。
- 建议：新增专用终态（如 `blocked_multimodal`）并在 `statusLabel` 映射「模型不支持图片输入中止」；或至少在该状态携带多模态 `blockedReason` 时展示专用文案。

### t0131_code_f0005 - `AgentConfig.vlmEndpoint()` 成为死代码

- 严重度：minor
- 锚点：死代码。
- 位置：`src/app/src/main/java/com/aiou/agent/agent/agent_config.kt:78`
- 问题：`VlmClient` 改用 `profile.endpoint()` 后，`vlmEndpoint()` 在主源码、debug 源与测试中均无引用（全仓 grep 仅定义处），属于本次改动遗留的不可达 API。
- 建议：删除该函数；后续若需要统一入口，应直接暴露 `activeVlmProfile()?.endpoint()`。

### t0131_code_f0006 - blueprint 文档把 HTTP 400/415/422 描述为「均判非多模态」，与实现分支不一致

- 严重度：minor
- 锚点：文档与实现不一致。
- 位置：`docs/blueprint/architecture.md:55`、`docs/blueprint/domain.md:32`
- 问题：文档写「HTTP 200 静默吞图…与 HTTP 400/415/422 图片不支持均判非多模态」。实际探测器中 400/415/422 走 `!response.isSuccessful` 分支返回 `HTTP_FAILED` +「接口返回异常（HTTP xxx）」（`vlm_probe.kt:197`）；运行期 `VlmClient` 也只在 400/415/422 且命中 `IMAGE_REJECTION_HINTS` 时才返回 `vlm_non_multimodal`，否则是普通 `http_xxx`。文档口径大于实现口径，后续排障会误以为这些状态已被归类为非多模态。
- 建议：改为「HTTP 200 吞图判非多模态；HTTP 400/415/422 图片拒绝拦截并给中文诊断；运行期仅在错误体命中图片相关关键词时归类非多模态」。

### t0131_code_f0007 - 探测请求无法取消释放，Activity 销毁后阻塞调用最长持续 50s

- 严重度：minor
- 锚点：spec「风险与回退」要求探测请求「提供防重入与取消释放」；防重入已由按钮禁用实现，取消释放缺失。
- 位置：`src/app/src/main/java/com/aiou/agent/agent/vlm_probe.kt:189`、`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1031`
- 问题：`VlmMultimodalProbe` 使用同步 `call.execute()`，没有 `call.cancel()` 或协程取消检查；`lifecycleScope` 销毁时协程被取消，但阻塞中的 OkHttp 调用仍会占着 IO 线程与连接直到 `callTimeout` 50s 结束。用户快速退出设置页会留下最多 50s 的后台占用。
- 建议：探测器实现 `suspend`/可取消接口（`suspendCancellableCoroutine` + `invokeOnCancellation { call.cancel() }`），或在 Activity 持有当前 `Call` 并在 `onDestroy` 取消；同时保持现有按钮防重入。

### t0131_code_f0008 - 切换激活模型的失败路径不回滚内存状态，且 `runCatching` 吞掉协程取消

- 严重度：minor
- 锚点：行为缺陷（错误路径状态一致性）。
- 位置：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:979`
- 问题：`activateVlmProfile` 先 `currentConfig = updated` 并刷新列表/摘要，再异步 `store.saveConfig`；保存失败只把状态文案改成「切换模型保存失败」，界面仍显示已切换，重启后回退，内存与磁盘不一致。对比 `persistVlmProfile`（保存成功后才赋 `currentConfig`，`AgentSettingsActivity.kt:1049`）口径不统一。另外 `runCatching { withContext(IO) { … } }` 会把 `CancellationException` 一起捕获，破坏结构化取消语义。
- 建议：按 `persistVlmProfile` 的顺序处理（保存成功后再更新内存/渲染），失败时保持旧激活项；使用 `try/catch (CancellationException) { throw }` 显式放过取消。

## 结论

- 本轮新发现：8 条（important 2、minor 6）。
- 未进表的提示：
    - 文件过大：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1458 行（本 task 净增 185），超实现源码 800 行阈值；`src/app/src/main/java/com/aiou/agent/ui/settings_ui_builder.kt` 413 行（净增 89），过 400 行阈值；`src/app/src/main/res/layout/include_settings_sheets.xml` 917 行（净增 125，手写布局）。均无不可拆硬约束，建议后续把模型/密钥分组抽成独立 sheet 控制器与布局。
    - 圈复杂度：`AgentSettingsActivity.onCreate` 长期偏大（≥10，属既有结构，本 task 仅少量新增分支）；本 task 新增函数 `VlmMultimodalProbe.probe` ≈7、`evaluateContent` ≈6、`matches` ≈4，未达「本 task 新增函数 ≥15」门槛。
    - 范围外观察：`docs/tasks/t0130_vlm_provider_presets_opencode_go_deepseek/task.md` 仍受 Git 跟踪并记录私有网关地址与私有模型名（来自 t0119 合入），本 diff 未触及；spec 声明 t0131 替代 t0130，建议收尾时将其标 `dropped` 或清理，避免私有预设长期留在仓库。
    - 范围外观察：快照版本 1→2 且 `AgentState.decode` 无条件要求 `vlm_profiles`，旧加密快照与旧口令备份均不可读；设置页与主页会落 `localDataError` 并提示「恢复备份」，但该引导对 v1 备份无效。符合「零兼容」决策（progress 已记录真机 `pm clear`），仅建议发布说明明确「升级需清空本机数据」。
    - 范围外观察：已核对 Git 跟踪文件无任何真实密钥（`sk-`/`oc_sk_`/`gsk_`/`wbk_` 模式 `git grep` 零命中），未跟踪交付文件已 `git add -N` 齐全，不构成 INCOMPLETE。
    - 独立复验：`JAVA_HOME=openjdk-17 ./src/gradlew -p src :app:testDebugUnitTest` 通过，355 tests / 0 fail / 0 skip；本 task 相关 8 个测试类 42 项全绿。
- 总体判断：多模型持久化、动态视觉真值探测主链路、保存门禁与运行期中止均已落地且单测/真机证据基本成立，但探测器请求构造存在可触发的崩溃路径、真值匹配会误杀合法多模态模型，均为未解决的 important。
- 系统性 follow-up：无（t0130 清理属本 task 收尾动作，不单开 task）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`AgentConfig`/`AgentState` 多模型列表与激活 ID 加密快照、`AgentBackup` 口令备份往返由 `MultiVlmProfileTest` 与 `EncryptedAgentStateTest` 覆盖并实测通过；`VlmTemplate` 仅 DeepSeek 官方与自定义兼容两项，`VlmClient`/探测器共用 `VlmRequestHeaders` 携带 UA 与 `x-opencode-session`（`VlmClientTest`/`VlmProbeTest` 断言）。
- AC-0002：TICK-VALID，re_verified。`VlmProbeTest` 本地回环验证随机 PNG Data URI、`max_tokens=1024`、HTTP 200「无图」与错误颜色判非多模态、带 `reasoning_content` 正确内容判绿、401/503/超时分类，均实际通过（f0002/f0003 为匹配边界缺陷，不改变该 AC 列举行为成立）。
- AC-0003：TICK-VALID，re_verified。「保存模型」先探测后落盘（`MultiVlmSettingsUiTest` 失败不入表）、运行期 `ERROR_NON_MULTIMODAL` 一步中止并输出中文（`VlmNonMultimodalAbortTest` 断言 decisions==1、feedback 与 blockedReason 含提示），实测通过。
- AC-0004：TICK-VALID，re_verified。`ReadinessCollector` 取激活模型字段并新增 `vlmProfileCount==0` 未配置分支，体检项参与 `firstBlockerForLaunch`；`AgentConfig.removeVlmProfile` 删除激活项回退首个，均有单测（`ReadinessCheckupTest`、`MultiVlmProfileTest`）并通过。
- AC-0005：TICK-VALID，trust_prior。依赖 `progress.md` 记录的真机证据（魅族 20 上两套 Flash 模型测试/保存/切换/看屏、回环端点拒绝保存、日志脱敏），仓库未留存截图或日志产物，无法独立复验；已确认无真实密钥入库。

coverage = 4/5

verdict: FAIL

## Round 2 (2026-12-09T07:37:00+08:00)

reviewed_scope: 90e2287ab326f51f

复查方式：重算 review scope 指纹为 `90e2287ab326f51f`，与派审时一致（审查后无再改动）；`git status --short` 中交付文件均已进入 diff，仅 `review_code.md` / `review_test.md` 为未跟踪过程文件。独立重跑 `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./src/gradlew -p src :app:testDebugUnitTest --tests ...`（VlmProbeTest / MultiVlmSettingsUiTest / VlmNonMultimodalAbortTest / MultiVlmProfileTest / ReadinessCheckupTest / VlmClientTest / VlmProtocolTest / TaskNotebookTest）结果 55 tests / 0 fail / 0 skip。以下以当前 worktree 代码与测试本身为准。

### 前轮 finding 复核

- t0131_code_f0001（important）：已消除。`vlm_profile.kt:24` 增加 `toHttpUrlOrNull` 可解析校验（含空格/非法端口/非法 IPv6 返回「接口地址格式无效」），`vlm_probe.kt:214-226` 把 `Request.Builder()` 构造移入 `try` 并捕获 `IllegalArgumentException` 返回 `INVALID_RESPONSE`，`vlm_client.kt:33-44` 运行期同口径返回 `invalid_base_url` 不再抛出。`VlmProbeTest.kt:246-250`（非法 URL）与 `MultiVlmProfileTest.kt:43-46` 用例实测通过，「按钮永久禁用/崩溃」路径消失（`AgentSettingsActivity.kt:1033-1040` 在禁用按钮前先做 `validationError` 早退）。
- t0131_code_f0002（important）：已消除。`vlm_probe.kt:62-87` 改为按左右标记分段（支持中文「X在左/Y在右」与英文 left/right，方位词前后窗口均判），`VlmProbeTest.kt:109-131` 用同一 challenge 验证自然语序、英文语序通过且左右互换被拒。前轮点名的「红色在左，蓝色在右」现可命中；英文左红右蓝亦通过。
- t0131_code_f0003（minor）：已消除。`vlm_probe.kt:36-49` 扩为 12 组互异高对比色对 × 左右交换 = 24 种均匀挑战，确定性猜测单轮蒙过概率由 1/8 降到 1/24。
- t0131_code_f0004（minor）：已消除。`local_agent_runtime.kt:161-166` 非多模态中止改用 `STATUS_BLOCKED_NON_MULTIMODAL`（`:270` 定义），`task_notebook.kt:99` 映射「多模态不兼容中止」；`VlmNonMultimodalAbortTest.kt:58` 断言该终态。
- t0131_code_f0005（minor）：已消除。`AgentConfig.vlmEndpoint()` 已删除，全仓 `grep vlmEndpoint` 零命中。
- t0131_code_f0006（minor）：已消除。`vlm_probe.kt:235-237` 与 `:317` 将 400/415/422 显式归 `NON_MULTIMODAL`，`docs/blueprint/architecture.md:55` 与 `domain.md:32` 改为「HTTP 200 吞图与 400/415/422 图片拒绝均判非多模态」，实现与文档口径一致（运行期仍按错误体关键词判定，文档已如实写明）。
- t0131_code_f0007（minor）：按 progress 处置为「遗留 → t0133」。`t0133_vlm_probe_cancel_and_profile_edit_ui_coverage/task.md` 第 1 项覆盖该诉求，指向有效。本轮仅见总超时收紧到 25s（`vlm_probe.kt:324`），`call.execute()` 仍不可取消，非阻断，随 t0133 处理。
- t0131_code_f0008（minor）：已消除。`AgentSettingsActivity.kt:979-1001` 保存失败回滚 `currentConfig` 并重渲染，`CancellationException` 显式重抛；与 `persistVlmProfile`（`:1056-1073`）「先落盘再更新内存」口径一致。

### 本轮 Finding

#### t0131_code_f0009 - 探测在途时可删除正在保存的模型，探测通过后该模型被复活

- 严重度：minor
- 锚点：行为缺陷（AC-0001 删除语义）。编辑已有模型 → 点「保存模型」（探测最长 25s）→ 探测期间点「删除此模型」→ 删除成功且界面移除 → 探测返回通过后 `persistVlmProfile` 用旧的 `profile` 再 `upsert`，模型重新出现在列表并落盘，删除被静默撤销。
- 位置：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1042-1043`（探测仅禁用测试/保存按钮）、`:1075-1103`（删除）、`:1056-1073`（探测返回后 upsert）
- 问题：`probeEditorProfile` 只禁用 `btnTestVlm` / `btnSaveVlmProfile`，`btnDeleteVlmProfile` 全程可点；`persistVlmProfile` 在探测返回时以 `currentConfig.upsertVlmProfile(profile)` 无条件按原 id 写回，不校验该 id 是否仍存在。同一窗口内「删除 → 探测通过」的时序确定得到「删除后被复活」的最终状态（store 写入本身 `synchronized`，不是文件损坏，而是业务状态回退）。同类交叉操作（探测期间切换激活模型、删除与保存并发）也缺少串行化。
- 建议：探测期间一并禁用删除按钮，或在 `probeEditorProfile`/`deleteEditingProfile` 维护递增的操作标记，探测返回时标记失效则丢弃结果；`persistVlmProfile` 落盘前校验 `currentConfig.vlmProfiles.any { it.id == profile.id }` 或 `editingVlmProfileId` 未被清空。

#### t0131_code_f0010 - 未添加任何模型时主页异常条折叠文案仍写「密钥未配置」

- 严重度：minor
- 锚点：AC-0004「无已保存模型时呈未配置引导态」的文案一致性。新用户/删空模型后，主页顶栏异常条折叠态显示「多模态大模型密钥未配置」，与实际状态（未添加模型，而非密钥为空）不符。
- 位置：`src/app/src/main/java/com/aiou/agent/ui/chat_stream_renderer.kt:991`（`"vlm_config" -> "多模态大模型密钥未配置"`）；状态来源 `src/app/src/main/java/com/aiou/agent/ui/readiness_checkup.kt:186-196`（新增 `vlmProfileCount == 0` 分支，reason 为「尚未添加多模态大模型…」）
- 问题：该折叠文案是 `vlm_config` 的固定映射，早于本 task 存在；本 task 新增「零模型」状态后首次可被该文案承接，用户在空列表时看到的诊断是「密钥未配置」而不是「未添加模型」。修复入口仍正确（`fixAction=OPEN_AGENT_SETTINGS`，打开即自动展开新增编辑器），故仅影响文案准确性。
- 建议：折叠文案按 `item.reason` 细分，`reason` 含「尚未添加」时显示「尚未添加多模态大模型」，其余保留密钥/配置异常文案。

### 结论

- 前轮 finding 复核：f0001、f0002、f0004、f0005、f0006、f0008 已按 diff 核实真修；f0003 已消除（熵提升）；f0007 按 progress 遗留 `t0133`，目标 task 存在且覆盖该点。
- 本轮新发现：2 条（均 minor，无 blocking）。
- 未进表的提示：
    - 文件过大：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1467 行（本 task 净增约 194，超实现源码 800 行阈值）；`src/app/src/main/java/com/aiou/agent/ui/settings_ui_builder.kt` 413 行（净增 89）；`src/app/src/main/res/layout/include_settings_sheets.xml` 917 行（净增 207，手写布局）。均无不可拆硬约束，建议后续抽独立 sheet 控制器/布局。
    - 圈复杂度：`AgentSettingsActivity.onCreate` 为既有大函数（本 task 少量新增分支）；本 task 新增 `VlmMultimodalProbe.probe` ≈8、`evaluateContent` ≈7、`sideMatches` ≈6，未达「本 task 新增函数 ≥15」门槛。
    - 残留观察：运行期非法 Base URL 仅返回内部 token `invalid_base_url`（`vlm_client.kt:43`），会被运行期归为普通 `stopped_stuck`，用户看不到中文配置诊断；正常路径下配置已被保存前校验拦截，仅在备份/外部注入异常配置时可见，非阻断。
    - 残留观察：`matches()` 对「同时罗列左右两色且两侧都出现对应色名」的对冲回答仍可能放行（本 task 未新增该风险，概率低），已由测试侧同口径提示，可留待后续收紧。
    - 真机证据时效：AC-0005 依赖 `progress.md` 的 Round 1 前构建真机叙述；本轮探测器判据修订与 25s 总超时未在魅族 20 复跑，建议合并前抽查一次「测试连接与多模态 + 一次看屏任务」。
    - 密钥与范围核对：`git grep` 跟踪文件无真实密钥字面值；diff 无私有网关/私有模型预设（`VlmTemplate` 仅 DeepSeek 官方与自定义兼容）；无范围外生产模块改动。
- 总体判断：前轮两条 important 均已真修并有可复跑用例托底，其余 minor 已修或（f0007）按 minor 转 `t0133`；本轮仅新增 2 条非阻断 minor，不存在未解决 critical / important。
- 系统性 follow-up：已有 `t0133`（探测取消、编辑 UI 覆盖、真机留证），不另建。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`MultiVlmProfileTest` 6 项覆盖模板仅公开接口、增/改（同 id 替换）/删/切换、AES-GCM 快照与口令备份整表往返、状态编码无旧扁平字段；`MultiVlmSettingsUiTest` 经界面新增、切换、删除激活项回退；`VlmClientTest`/`VlmProbeTest` 断言 `AiOuAgent/` UA 与稳定 `x-opencode-session`；本轮重跑全绿。编辑回填 UI 断言缺口属测试轴 minor（t0133），不改变实现存在性。
- AC-0002：TICK-VALID，re_verified。`vlm_probe.kt:62-87` 支持自然/英文语序并按左右分段判真值，`VlmProbeTest` 9 项断言 PNG Data URI、`max_tokens>=1024`、200「无图」与错误颜色判 `NON_MULTIMODAL`、400/415/422 图片拒绝、401 鉴权、503 HTTP、超时/不可达网络、带 `reasoning_content` 判绿、左右错配拒绝；本轮重跑 0 fail。
- AC-0003：TICK-VALID，re_verified。`AgentSettingsActivity.kt:1033-1054` 保存按钮复用同一探测，未通过不落盘（`MultiVlmSettingsUiTest` 断言 store 为空 + 中文诊断）；`vlm_client.kt:51-57` 把 400/415/422 图片拒绝映射 `vlm_non_multimodal`，`local_agent_runtime.kt:161-166` 一步中止并输出中文，`VlmNonMultimodalAbortTest` 断言 decisions==1、feedback/blockedReason 含提示；本轮重跑通过。
- AC-0004：TICK-VALID，re_verified。`readiness_actions.kt:127-156` 取激活模型字段与 `vlmProfileCount`，`readiness_checkup.kt:186-196` 新增零模型未配置引导并参与 `firstBlockerForLaunch`，主页异常条消费同一 `CheckupReport`（`chat_stream_renderer.kt:90`）；删除激活项回退首个由 `agent_config.kt:50-58` 与 UI 删除用例覆盖；`ReadinessCheckupTest` 空态/采集层用例本轮通过。
- AC-0005：TICK-VALID，trust_prior。不可独立复验，依赖 `progress.md` 记录的真机证据（魅族 20 两套 Flash 模型测试/保存/切换/各一次看屏、本地回环「无图」拒绝保存、日志脱敏），旁证为 diff 与跟踪文件无真实密钥、模板无私有网关；该证据产自本轮修复前的构建，25s 超时与判据修订未复跑（见提示）。

coverage = 4/5

verdict: PASS

## Round 3 (2026-12-09T07:47:47+08:00)

reviewed_scope: 352e7d51ad839d10

复查方式：按当前 worktree（相对 `0025037a9d6b1e0d9dabf76a0873eac21922ecbf`）重算指纹为 `352e7d51ad839d10`，与派审值一致；`git status --short` 中交付文件全部在 diff 内，未跟踪仅 `review_code.md` / `review_test.md` 两个过程文件，不构成 INCOMPLETE。本轮改动面收敛到两个文件（`AgentSettingsActivity.kt`、`chat_stream_renderer.kt`，mtime 07:38），其余交付内容与前轮相同。独立重跑 `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./src/gradlew -p src :app:testDebugUnitTest --offline --tests MultiVlmSettingsUiTest --tests ReadinessCheckupTest --tests VlmProbeTest --tests MultiVlmProfileTest --tests VlmNonMultimodalAbortTest --tests VlmClientTest --tests TaskNotebookTest`：40 tests / 0 fail / 0 skip。

### 前轮 finding 复核

- t0131_code_f0009（minor）：已修，主路径有效，残留窗口列入提示。`AgentSettingsActivity.kt:1048` 在启动探测前捕获 `vlmEditorGeneration`，`:1051-1055` 在返回时比对；`openVlmEditor`（`:1007`）与 `closeVlmEditor`（`:1020`）分别递增，因此「编辑中切到另一条模型 / 关闭编辑器后再返回」的探测结果会被丢弃，不再对已离开的编辑上下文落盘。删除路径经 `closeVlmEditor`（`:1101`）同样使令牌失效，故「删除完成 → 探测随后返回」不再复活模型，前轮可稳定复现的时序已消失。残留：删除按钮在探测期间仍可点（`:1084` 未禁用），且令牌只在 `store.saveConfig` 成功后递增（`:1092`→`:1101`），「删除写盘尚未完成即探测返回」仍存在毫秒级竞争窗口，见提示。
- t0131_code_f0010（minor）：已修，有效。`chat_stream_renderer.kt:991` 折叠文案由「多模态大模型密钥未配置」改为「多模态大模型未配置」，与 `readiness_checkup.kt:186-196` 新增的零模型分支（reason「尚未添加多模态大模型…」）不再相互矛盾；`git grep` 确认旧文案零残留，且无测试断言依赖旧字符串（未引入回归）。文案仍不区分「未添加」与「配置异常」，属可接受的降级表述。

### 本轮 Finding

#### t0131_code_f0011 - 旧探测返回时无条件重开按钮，可绕过新一轮探测的防重入

- 严重度：minor
- 锚点：spec「风险与回退」要求探测请求「提供防重入」；generation 失配分支使该保证在交叠场景下失效。
- 位置：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1051-1055`
- 问题：失配分支不看当前编辑器的状态，直接 `testButton.isEnabled = true` / `saveButton.isEnabled = true`。复现路径：对模型 X 点「保存模型」（探测 A 在途，gen=5）→ 点列表 Y 的「编辑」（gen=6）→ 点「保存模型」启动探测 B（按钮被禁用）→ 探测 A 返回，5≠6 命中失配分支 → B 仍在途时按钮被重新启用。用户此时再点「保存模型」会并发发出探测 C，网络请求与潜在计费重复；「测试连接与多模态」同理会与在途探测叠加。若期间再点「删除此模型」，删除成功后 B 的结果按令牌被丢弃（不会复活），故无数据损坏，仅破坏防重入语义。
- 建议：失配分支不触碰按钮状态（新一轮编辑器打开时按钮本已默认启用，由当前探测的返回路径负责收尾）；或改按「该按钮当前归属的探测令牌」判断后再恢复。

#### t0131_code_f0012 - 探测通过的「已保存」状态行被 `closeVlmEditor` 立即清空

- 严重度：minor
- 锚点：代码质量（dead store）。
- 位置：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1078-1079`
- 问题：`persistVlmProfile` 先把 `tvVlmProbeStatus.text` 写成 `outcome.message + "，已保存。"`，紧接着 `closeVlmEditor()` 在 `:1022` 把同一控件清成空串并隐藏编辑器。该赋值对用户永不可见，属死写；真实反馈只来自下一行 `tvConfigStatus`（「已保存模型：…」）。因为仍有 `tvConfigStatus` 兜底，不影响可观测结论，仅为无效代码与后续维护误导。
- 建议：删除 `:1078` 的赋值（保留 `tvConfigStatus` 反馈），或先 `closeVlmEditor()` 再在编辑区外的状态位展示「已保存」。

### 本轮新发现之外的扫描结论

- 规格合规：AC 主链路复核无偏离——模板仅 `DEEPSEEK_OFFICIAL` / `CUSTOM_OPENAI_COMPATIBLE`（`vlm_profile.kt:6-9`），探测/运行期共用 `VlmRequestHeaders`（`vlm_profile.kt:45-47`），保存门禁复用同一 `VlmMultimodalProbe`（`AgentSettingsActivity.kt:1057-1058`），运行期 `ERROR_NON_MULTIMODAL` 一步中止（`local_agent_runtime.kt:159-166`），体检/异常条/启动门禁共用 `vlm_config` 项（`readiness_checkup.kt:174-226`、`:99-100`）。
- 安全：全仓跟踪文件 `git grep` 无 `sk-` / `oc_sk_` 真实密钥字面值；`vlm_probe.kt:308-312` 对回显内容做密钥脱敏与截断；API Key 仅进加密快照（`agent_state.kt:22`），未进日志或明文 prefs。
- 正确性/边界：非法 Base URL 在 `validationError`（`vlm_profile.kt:24`）与 `probe`/`decide` 的 `try` 内被拦截返回中文诊断（`vlm_probe.kt:214-226`、`vlm_client.kt:33-44`），前轮 f0001 修复未被本轮改动破坏。
- 性能：探测与保存均为后台 `withContext(Dispatchers.IO)`，无主线程阻塞；无循环内查库或 N+1。

### 结论

- 前轮 finding 复核：f0009 已修（generation 令牌覆盖编辑/关闭/删除主路径，稳定复现路径消失；毫秒级残留见提示）；f0010 已修（文案改为「多模态大模型未配置」，无旧断言残留）。
- 本轮新发现：2 条（均 minor，无 blocking）。
- 未进表的提示：
    - 残留并发：探测期间「删除此模型」仍可点，且令牌在 `store.saveConfig` 成功后才递增（`AgentSettingsActivity.kt:1084-1110`）；「删除写盘未完成即探测返回」仍可能让 `persistVlmProfile` 用旧 `currentConfig` 落盘后再被删除写覆盖，最终状态取决于两次写盘顺序。窗口为毫秒级且需探测恰在此刻返回，属 f0009 建议中的「串行化交叉操作」残留，建议与探测取消一并归入 `t0133`。
    - 文件过大：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1476 行（本 task 净增约 194，超实现源码 800 行阈值）；`src/app/src/main/java/com/aiou/agent/ui/settings_ui_builder.kt` 413 行（净增 89，过 400 行阈值）；`src/app/src/main/res/layout/include_settings_sheets.xml` 917 行（净增 207，手写布局）。均无不可拆硬约束，建议后续把模型/密钥分组抽成独立 sheet 控制器与布局。
    - 圈复杂度：`AgentSettingsActivity.onCreate` 为既有大函数（本 task 仅少量新增分支）；本 task 新增函数 `probeEditorProfile`/`VlmMultimodalProbe.probe` ≈8、`evaluateContent` ≈7、`sideMatches` ≈6，均未达「本 task 新增函数 ≥15」门槛。
    - 残留观察：`VlmRequestHeaders.USER_AGENT` 硬编码 `0.3.0`（`vlm_profile.kt:40`），与 `src/app/build.gradle.kts:15` 的 `versionName` 是一处人工同步点，升级版本时 UA 可能滞留旧值；当前两处一致，不计 finding。
    - 残留观察：`matches()` 对「左右两半都罗列两色」的对冲回答仍可能放行（前轮已提示，概率低，测试轴同口径）。
    - 真机证据时效：AC-0005 依赖 Round 1 前构建的魅族 20 叙述；本轮判据与文案改动未在真机复跑，建议合并前抽查一次「测试连接与多模态 + 一次看屏任务」。
    - 密钥与范围核对：diff 无私有网关/私有模型预设，无范围外生产模块改动；`t0130` 遗留的私有预设文本仍受 Git 跟踪（本 diff 未触及），属收尾清理事项。
- 总体判断：两条前轮 minor 均已真修，本轮仅新增 2 条非阻断 minor（探测交叠时按钮恢复与一处死赋值），无未解决 critical / important，行为与实现层 AC 一致。
- 系统性 follow-up：已有 `t0133`（探测取消、交叉操作串行化、编辑 UI 覆盖、真机留证），不另建。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`MultiVlmProfileTest` 6 项覆盖模板仅两个公开接口、增/改（同 id 原位替换）/删/切换、激活回退、AES-GCM 快照与口令备份整表往返、编码无旧扁平字段；`MultiVlmSettingsUiTest` 经界面新增、切换、删除激活项回退；`VlmClientTest`/`VlmProbeTest` 断言 `AiOuAgent/` UA 与稳定 `x-opencode-session`；本轮重跑全绿。编辑回填 UI 断言缺口属测试轴 minor（`t0133`），不影响实现存在性。
- AC-0002：TICK-VALID，re_verified。`vlm_probe.kt:56-176` 动态随机 12 色对 × 左右交换、PNG 像素与声明一致，`max_tokens=1024`（`vlm_probe.kt:315`）、25s 总超时（`:324`）；`VlmProbeTest` 9 项断言合法 Data URI、方位语序与英文 left/right 判绿、左右错配/「无图」/错误颜色判 `NON_MULTIMODAL`、400/415/422 图片拒绝、401 鉴权、503 HTTP、超时与不可达、带 `reasoning_content` 判绿；本轮重跑 0 fail。
- AC-0003：TICK-VALID，re_verified。`AgentSettingsActivity.kt:1036-1082` 保存按钮复用同一探测，未通过不落盘（`MultiVlmSettingsUiTest` 断言 store 为空 + 中文诊断）；`vlm_client.kt:51-57` 将 400/415/422 图片拒绝映射 `vlm_non_multimodal`，`local_agent_runtime.kt:159-166` 一步中止并输出中文，`VlmNonMultimodalAbortTest` 断言 decisions==1、feedback/blockedReason 含提示、终态 `blocked_non_multimodal`；本轮重跑通过。
- AC-0004：TICK-VALID，re_verified。`readiness_actions.kt:127-156` 取激活模型字段与 `vlmProfileCount`，`readiness_checkup.kt:174-226` 含零模型未配置引导并参与 `firstBlockerForLaunch`（`:95-106`），主页异常条消费同一 `CheckupReport`（`chat_stream_renderer.kt:90`、`:991`）；删除激活项回退首个由 `agent_config.kt:50-58` 与 UI 删除用例覆盖；`ReadinessCheckupTest` 本轮通过。
- AC-0005：TICK-VALID，trust_prior。不可独立复验，依赖 `progress.md` 记录的真机证据（魅族 20 两套 Flash 模型测试/保存/切换/各一次看屏、本地回环「无图」拒绝保存、日志脱敏），旁证为跟踪文件无真实密钥、模板无私有网关；该证据产自本轮修复前的构建，25s 超时与判据修订未复跑（见提示）。

coverage = 4/5

verdict: PASS
