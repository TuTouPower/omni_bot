# Task review t0131（reviewer_focus: 测试）

- task：`t0131_multi_vlm_profiles_and_multimodal_probe`
- spec：`docs/tasks/t0131_multi_vlm_profiles_and_multimodal_probe/task.md`
- diff_anchor：`0025037a9d6b1e0d9dabf76a0873eac21922ecbf`
- target：`git diff 0025037a9d6b1e0d9dabf76a0873eac21922ecbf`
- round：1
- reviewed_at：2026-12-09T07:20:00+08:00

reviewed_scope: 8ef427ce302f42a4

复查方式：以 `git diff 0025037a9d6b1e0d9dabf76a0873eac21922ecbf` 全量交付为准；重跑 `MultiVlmProfileTest`、`VlmProbeTest`、`VlmNonMultimodalAbortTest`、`VlmClientTest`、`MultiVlmSettingsUiTest`、`ReadinessCheckupTest`、`LocalAgentConfigTest` 共 33 项，全部通过（0 fail / 0 skip）。真机侧只做了只读核对：设备为 MEIZU 20 且已安装 debug APK，`.env` 与 `src/local.properties` 中 `DEEPSEEK_MODEL=deepseek-flash`、`OPENCODE_GO_MODEL=deepseek-v4.1-flash`，diff 与全部 git 跟踪文件中未出现本地密钥值。

## Findings

### t0131_test_f0001 - 视觉真值通过用例用被测生产者自己产出的答案自证，未校验生成图片的实际像素

- 严重度：important
- 锚点：AC-0002「模型返回的实际文本内容准确命中当次生成的图像视觉特征真值」「真实识别出图像视觉特征的多模态模型正常判定通过」
- 位置：`src/app/src/test/java/com/aiou/agent/agent/VlmProbeTest.kt:93`（`probe sends image with session headers and large token budget then passes on exact colors`）与 `VlmProbeTest.kt:68`（`challenge image is a random high contrast png data uri`）
- 问题：判绿用例先在测试里 `VlmProbeChallenge.random(Random(11))` 生成 challenge，再用同一个 `challenge.leftColor.name` / `rightColor.name` 拼出 Mock 服务的回复；Mock 服务完全不解析收到的 Data URI。也就是说，只要 `matches()` 认为「回复文本等于 challenge 字段」成立，测试就绿，与图片里实际画了什么无关。图片结构用例只断言 PNG 魔数与宽高，未解码 IDAT 采样左右像素。后果：若手写 PNG 编码出现左右互换、RGB 通道顺序错、某侧填错颜色等真实缺陷，模型看到的颜色与 `challenge` 字段不一致，真机探测会对正常多模态模型恒判失败，而全部单测仍然绿；反向地，一个生成空白/纯色错误图片的探测器也无法被现有用例发现。这正是 AC-0002 的核心判据（图片视觉真值）没有被测试证明。
- 建议：新增/扩展用例，对 `challenge.imageDataUri()` 解码出 PNG 像素（可用 `Inflater` 解 IDAT 后按 stride 采样 `x=10` 与 `x=width-10` 的 RGBA，避免依赖 Robolectric 图形阴影），断言左侧像素 == `leftColor`、右侧像素 == `rightColor`（含通道顺序）；再保留现有 Mock 回复用例验证匹配语义。

### t0131_test_f0002 - 「编辑已有模型并保存」整条路径无断言

- 严重度：minor
- 锚点：AC-0001「编辑……已有模型项」
- 位置：`src/app/src/test/java/com/aiou/agent/agent/MultiVlmProfileTest.kt:50`、`src/app/src/test/java/com/aiou/agent/ui/MultiVlmSettingsUiTest.kt:141`（`:169` 仅点「编辑」后立即删除）
- 问题：`MultiVlmProfileTest` 只覆盖 `upsertVlmProfile` 的新增分支（p1、p2 都是新 id），从未走同 id 替换分支；UI 用例点「编辑」后直接 `pressDeleteProfile()`，既未断言编辑器回填既有显示名/地址/模型，也未断言改字段后保存会更新原记录而不会新增一条、且激活状态不丢。AC-0001 的四类操作里「编辑」实际上没有行为证据。
- 建议：补一条用例：保存 p1 → 点 p1 的「编辑」→ 断言字段回填 → 改模型名/显示名 → 保存 → 断言 `vlmProfiles.size` 不变、同 id 内容已更新、`activeVlmProfileId` 保持；config 层补 `upsertVlmProfile` 同 id 替换断言。

### t0131_test_f0003 - 探测器的 HTTP 400/422 与非法响应分支未覆盖

- 严重度：minor
- 锚点：AC-0002「不仅拦截 HTTP `400/401/422/5xx` 及超时」；测试策略「HTTP `400/401/503` 与超时分类报错清晰」
- 位置：`src/app/src/test/java/com/aiou/agent/agent/VlmProbeTest.kt:149`（只测 401、503、超时、连不上）
- 问题：`VlmMultimodalProbe` 对 400/422 的图片拒绝与 401/403 走不同分支（前者归 `HTTP_FAILED` 并回显 body），但没有任何探测用例覆盖 400/422；同时 `evaluateContent` 的空 `content`（思考 token 耗尽）、缺 `choices`/`message`、非 JSON body 三个 `INVALID_RESPONSE` 分支也没有用例。AC 明确点名 400/422，注入的测试策略也点名 400，属于已声明要覆盖的分支缺失（同分支已由 503 覆盖，故不定 blocking）。
- 建议：Mock 服务分别返回 400 `image_url is not supported`、422 与「空 content / 缺 choices / 非 JSON」，断言状态为 `HTTP_FAILED`/`INVALID_RESPONSE` 且中文诊断可区分。

### t0131_test_f0004 - 体检空模型态的「配置→ReadinessInput」绑定只测了诊断层，未测采集层

- 严重度：minor
- 锚点：AC-0004「运行体检、主页异常提示条与任务启动门禁均绑定当前激活的多模态模型配置」
- 位置：`src/app/src/test/java/com/aiou/agent/ui/ReadinessCheckupTest.kt:139`（直接构造 `ReadinessInput(vlmProfileCount = 0)`）
- 问题：新增用例绕过 `ReadinessCollector.collect`，直接向 `ReadinessDiagnostics.evaluate` 喂空模型输入；采集层只有既有正向用例（`ReadinessCheckupTest.kt:380`，一个已保存 profile → ready）。若 `ReadinessCollector` 对空配置未正确产出 `vlmProfileCount = 0`（或误用 `vlmValidationError`），诊断层用例仍绿，主页异常条/体检的空态接线不会被发现。
- 建议：补一条 `ReadinessCollector.collect(..., config = AgentConfig(), ...)` + `evaluate` 的用例，断言 `vlm_config` 为未就绪且与新引导文案/`OPEN_AGENT_SETTINGS` 修复动作对应。

### t0131_test_f0005 - AC-0005 真机证据无留档产物，只能靠进度叙述复核

- 严重度：minor
- 锚点：AC-0005（真机验证留证）
- 位置：`docs/tasks/t0131_multi_vlm_profiles_and_multimodal_probe/progress.md:34`、`:48`
- 问题：真机证据仅为收尾报告的叙述（注入两套配置、逐一点「测试连接与多模态」、保存、切换、两次看屏回复），工作区内没有脱敏日志、截图或设备侧导出物；logcat 当前也已无相关记录。只能确认设备存在、APK 已安装、env 模型名符合限制、diff 无密钥泄露，无法复核「两套模型当时确实通过探测并保存入列表」「切换后各执行一次看屏任务」。另外「新增」走 debug `exec:apply_config` 注入而非 UI，真机上的 UI 新增/保存手输流程没有留证（进度报告自己列为遗留）。
- 建议：后续真机验收把脱敏会话记录（测试/保存状态、列表快照、两次任务 reply/steps、切换前后截图）落到 `artifacts/` 或 task 目录之外的产物区并在报告中引用路径；本次不阻断（`[deploy]` 项按 trust_prior 处理）。

## 结论

- 前轮 finding 复核（Round 1）：不适用。
- 改测方向复核：无「迁就实现」的改测。逐处核对：`EncryptedAgentStateTest` 把 `vlmModel` 断言改为 `assertNull(activeVlmProfile())` 对应非范围「不保留旧单模型扁平字段兼容代码」，属规格变更；`LocalAgentConfigTest`/`StandaloneRuntimeWiringTest` 改的是空配置错误文案（新结构下语义变为「尚未添加」），非放宽；`TaskNotebookTest` 的 legacy JSON 升到 v2 是零兼容结构的必然调整；`VoiceScopeSettingsUiTest` 删除的三处 VLM 输入是旧扁平字段，占位配置改由 store 预置，同文件其余断言未弱化；其余为 `testAgentConfig` 夹具替换或 UI 文案同步。无删测试、无 `.skip`/`@Ignore`、无恒真断言、无注释掉断言。
- 本轮新发现：5 条（1 important + 4 minor）。
- 未进表的提示：`VlmProbeTest` 只证明两个不同 seed 产生不同 challenge，未证明同一探测器连续两次 `probe()` 的挑战会变化（可补一条连续调用断言）；`MultiVlmSettingsUiTest` 通过 `vlmTesterFactory` 注入 FakeTester，生产默认接线 `?: VlmMultimodalProbe()` 未被任何测试触达，属可选补测；`matches()` 只接受「左…右…」顺序且 `右` 必须出现在 `左` 之后，模型若先答右再答左会被判非多模态（提示词已约束格式，未出 finding）。实现侧核对：`VlmProbeChallenge.pngBytes()` 当前确实按 `x < width/2` 取 `leftColor`、`R,G,B` 顺序写入，故 f0001 是测试证明力缺口而非已确认的实现 bug。
- 总体判断：AC-0002 的核心「图片视觉真值」判绿用例是自证式（回复由同一 challenge 对象生成），属假绿风险，阻断 PASS；其余覆盖与改测方向可信。
- 系统性 follow-up：无（未发现跨 task 的测试基础设施缺口）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`MultiVlmProfileTest` 验证多模型增删切换、AES-GCM 快照与口令备份整表往返、模板仅公开接口；`MultiVlmSettingsUiTest` 经界面新增/切换/删除并落库；`VlmClientTest`/`VlmProbeTest` 断言 `User-Agent` 与 `x-opencode-session`；仅「编辑保存」为 minor 缺口（f0002）。
- AC-0002：TICK-VOID，re_verified。拒绝分支（200「无图」、错误颜色、401、503、超时、`reasoning_content`）有真实 Mock HTTP 用例，但「识别出图像特征」的判绿用例用同一 challenge 字段生成回复且未校验 PNG 像素真值（f0001），400/422 也未覆盖（f0003），该 AC 的视觉真值判据未被测试证明。
- AC-0003：TICK-VALID，re_verified。`MultiVlmSettingsUiTest` 保存时探测失败阻断落库、通过才入表；`VlmClientTest` 把 400 图片拒绝映射为 `vlm_non_multimodal`；`VlmNonMultimodalAbortTest` 断言只决策一次即中止、反馈含中文多模态错误。
- AC-0004：TICK-VALID，re_verified。`ReadinessCheckupTest` 空模型态未就绪与启动阻断、既有主页异常条显隐与跳转、`StandaloneRuntimeWiringTest` 空配置启动只报一次错误；回退逻辑由 `MultiVlmProfileTest` 与 UI 删除激活项用例覆盖；采集层空态绑定为 minor 缺口（f0004）。
- AC-0005：TICK-VALID，trust_prior。不可独立复验，依赖 `progress.md` 的真机叙述（魅族 20、两套 Flash 模型测试/保存/切换/看屏），辅以只读核对：设备在线且已装 APK、env 模型名限定正确、diff 与跟踪文件无真实密钥；无脱敏日志/截图留档（f0005）。

coverage = 4 / 5

verdict: FAIL

## Round 2 (2026-12-09T07:35:11+08:00)

reviewed_scope: 90e2287ab326f51f

复查方式：`task.py review-status` 重算指纹为 `90e2287ab326f51f`，与当前 worktree 一致（无审查后再改动）。重跑 `:app:testDebugUnitTest` 全量 69 个测试类、360 项，0 fail / 0 error / 0 skip；`VlmProbeTest` 9 项含新增像素真值用例全部通过。真机只读核对：设备在线，`com.aiou.agent` 已安装；`.env` 中 `DEEPSEEK_MODEL=deepseek-flash`、`OPENCODE_GO_MODEL=deepseek-v4.1-flash`；git 跟踪文件与全量 diff 未出现密钥字面值。以下结论以当前 worktree 代码与测试为准。

### 前轮 finding 复核

- t0131_test_f0001：已消除（important）。`VlmProbeTest.kt:94` 新增 `challenge png pixels encode the declared left and right colors`：把 `imageDataUri()` 解成字节后用平台 `BitmapFactory.decodeByteArray` 解码，按 `x=8` 与 `x=width-8` 采样左右像素，逐通道断言等于 `leftColor` / `rightColor` 的 R/G/B。真值来源是 challenge 声明色、解码器与手写编码器相互独立，能判别左右互换、RGB 通道错序、单侧填错色；原自证用例 `VlmProbeTest.kt:134` 仍在，但已由该像素用例托底，不再是唯一证据。
- t0131_test_f0002：部分修复，UI 部分仍存在（minor，遗留转 `t0133`）。配置层补了同 id 替换用例 `MultiVlmProfileTest.kt:82`（`vlmProfiles.size` 不变、同 id 内容更新、激活 id 保持）；设置页仍是 `MultiVlmSettingsUiTest.kt:169` 点「编辑」后直接删除，未断言回填、改字段保存更新原记录、编辑态保存同样过探测门禁。`t0133` 的 task.md 已列为第 2 项，指向有效。
- t0131_test_f0003：已消除（minor）。`VlmProbeTest.kt:216` 覆盖 400/415/422 归 `NON_MULTIMODAL` 且含「不支持图片输入」，空 `content`、缺 `choices`、非 JSON 分别归 `NON_MULTIMODAL` / `INVALID_RESPONSE`，非法 Base URL 归 `INVALID_RESPONSE` 且提示「接口地址格式无效」。
- t0131_test_f0004：已消除（minor）。`ReadinessCheckupTest.kt:400` 经 `ReadinessCollector.collect(..., config = AgentConfig())` 到 `ReadinessDiagnostics.evaluate` 断言 `MODEL_API` 未就绪、`vlm_config` 未就绪且原因为「尚未添加多模态大模型」，补上了采集层空态绑定；诊断层另有 `ReadinessCheckupTest.kt:139` 覆盖引导文案与启动阻断。
- t0131_test_f0005：仍存在（minor，遗留转 `t0133`）。真机证据仍只有进度叙述，无脱敏日志/截图/设备侧导出物，纯 UI 手输新增全流程仍走 debug 配置通道；`t0133` task.md 已列为第 3 项，指向有效。

### 改测方向复核

无「迁就实现」的改测。本轮新增/调整为补强：像素真值解码、自然语序与英文语序、左右错配拒绝、400/415/422 与非法响应分类、采集层空态绑定。`VlmProbeTest.kt:125` 的错配拒绝断言是收紧而非放宽；`ReadinessCheckupTest` 的 `testAgentConfig` 替换属新结构夹具同步。无删测试、无 `.skip` / `.only` / `@Ignore`、无恒真或注释掉断言、无阈值放大。

### 本轮新发现

0 条。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`MultiVlmProfileTest` 6 项覆盖模板仅公开接口、增改（同 id 替换）删切换、AES-GCM 快照与口令备份整表往返、状态编码无旧扁平字段；`MultiVlmSettingsUiTest` 3 项经界面新增/切换/删除激活项回退与保存阻断；`VlmClientTest` 断言 `AiOuAgent/` UA 与两次调用同会话头；设置页「编辑并保存」回填与更新仍缺断言（f0002，t0133）。
- AC-0002：TICK-VALID，re_verified。`VlmProbeTest.kt:94` 解码 PNG 像素并核对左右 RGB 真值；`VlmProbeTest.kt:134` 断言请求含 PNG Data URI、`max_tokens >= 1024`、会话头；200「无图」、错误颜色、空内容判 `NON_MULTIMODAL`，400/415/422 判图片拒绝，401 判鉴权，503 判 HTTP，超时/不可达判网络，缺 `choices`/非 JSON 判 `INVALID_RESPONSE`；带长 `reasoning_content` 且内容正确判通过；自然/英文语序通过、左右错配拒绝。
- AC-0003：TICK-VALID，re_verified。`MultiVlmSettingsUiTest.kt:93` 保存时探测失败阻止落库并展示中文诊断；`VlmClientTest.kt:107` 上游 400 图片拒绝映射 `ERROR_NON_MULTIMODAL`；`VlmNonMultimodalAbortTest` 断言仅决策 1 次即中止、反馈含「不支持图片输入/多模态」、状态为 `STATUS_BLOCKED_NON_MULTIMODAL`。
- AC-0004：TICK-VALID，re_verified。`ReadinessCheckupTest.kt:400` 采集层空模型列表产出未配置引导，`:139` 断言文案、`vlm_config` 首阻断与 `去添加模型` 修复标签；既有主页异常条显隐/跳转用例未变；删除激活项回退由 `MultiVlmProfileTest.kt:71` 与 UI 删除用例覆盖；空配置启动只报一次错误由 `StandaloneRuntimeWiringTest` 覆盖。
- AC-0005：TICK-VALID，trust_prior。不可独立复验，依赖 `progress.md` 的真机叙述（魅族 20 上两套 Flash 模型测试/保存/切换/各执行一次看屏任务、本地回环「无图」拒绝保存）；只读旁证：设备在线且已装 debug 包、`.env` 模型名限定为 `deepseek-flash` 与 `deepseek-v4.1-flash`、diff 与跟踪文件无密钥字面值；无脱敏日志/截图留档（f0005，t0133）。

coverage = 4 / 5

- 未进表的提示：像素用例验证的是 `challenge.imageDataUri()`，未解码 `recorded.request.body` 中实际发送的 `imageUrl`；两者当前同源，但可再补一条「解码请求体图片并核对像素」把端到端链路闭合（可选扩展，不阻断）。`matches()` 现按分段包含判定，理论上对同时枚举左右两色的对冲回答可能放行，属低概率；如要收紧可补模糊回答拒绝用例（可选）。其余「可以再加 case」类均不阻断。
- 总体判断：前轮唯一阻断项 f0001 已用独立像素解码消除，f0003/f0004 已补，f0002/f0005 按 minor 转 `t0133`；五条 AC 打勾均有可信证据，无未解决 critical / important。
- 改测方向复核：无。
- 系统性 follow-up：已有 `t0133`（探测取消、编辑 UI 覆盖、真机留证），不另建。

verdict: PASS

## Round 3 (2026-12-09T07:48:17+08:00)

reviewed_scope: 352e7d51ad839d10

复查方式：`review-status` 重算指纹为 `352e7d51ad839d10`，与当前 worktree 一致；相对 Round 2 的 `90e2287ab326f51f` 只差两处生产改动（`AgentSettingsActivity.kt` 探测 generation 令牌、`chat_stream_renderer.kt` 零模型折叠文案），全部测试文件 mtime ≤ 07:26，Round 2 后无测试改动。删除 `test-results/testDebugUnitTest` 后以 `--no-build-cache --rerun-tasks` 重跑 `:app:testDebugUnitTest`：69 个测试类、360 项，0 fail / 0 error / 0 skip；本轮关注的 `VlmProbeTest` 9、`MultiVlmProfileTest` 6、`MultiVlmSettingsUiTest` 3、`ReadinessCheckupTest` 10、`VlmClientTest` 6、`VlmProtocolTest` 15、`VlmNonMultimodalAbortTest` 1 全绿。首次重跑时 Gradle 报 9 个测试类「Could not write XML test results」并以非零退出，重跑即消失，属构建环境瞬时写盘问题，不作用例失败计。真机只读旁证：设备在线且 `com.aiou.agent` 已安装，`.env` 与 `src/local.properties` 模型名为 `deepseek-flash` / `deepseek-v4.1-flash`，diff 无密钥字面值。以下结论以当前 worktree 代码与测试为准。

### 前轮 finding 复核

- t0131_test_f0001：仍为已消除（important）。像素用例 `VlmProbeTest.kt:94-106` 未变且本轮通过，解码 PNG 后逐通道断言左/右 RGB 等于 challenge 声明色；自证用例 `VlmProbeTest.kt:134` 仍由像素用例托底，不再承担唯一证据。
- t0131_test_f0002：仍存在（minor，遗留 `t0133`）。`MultiVlmSettingsUiTest.kt:168-172` 点「编辑」后直接删除，未断言回填、改字段保存更新原记录；配置层同 id 替换 `MultiVlmProfileTest.kt:82-92` 仍在。`t0133` 第 2 项覆盖该点，task 为 draft。
- t0131_test_f0003：已消除（minor）。`VlmProbeTest.kt:216-251` 覆盖 400/415/422、空 content、缺 choices、非 JSON、非法 URL，本轮通过。
- t0131_test_f0004：已消除（minor）。`ReadinessCheckupTest.kt:400-416` 走 `ReadinessCollector.collect(..., config = AgentConfig())` 到诊断层；`:139-155` 断言引导文案、`vlm_config` 首阻断与「去添加模型」修复标签。
- t0131_test_f0005：仍存在（minor，遗留 `t0133`）。task 目录仍无脱敏日志/截图/设备侧导出物，真机证据只有 `progress.md` 叙述；`t0133` 第 3 项覆盖该点。
- Round 2 本轮新发现为 0 条，无需复核；其 AC 行证据与当前 diff 一致。

### 本轮 Finding

#### t0131_test_f0006 - Round 2 后新增的探测失效丢弃与零模型文案无测试托底

- 严重度：minor
- 锚点：AC-0001「删除已有模型项」/ AC-0004「无已保存模型时呈未配置引导态」的回归防线
- 位置：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1048-1055`（`vlmEditorGeneration` 失效即丢弃探测结果）、`src/app/src/main/java/com/aiou/agent/ui/chat_stream_renderer.kt:991`（折叠文案「多模态大模型未配置」）
- 问题：两处行为由 Round 2 code finding 修复后零测试覆盖。`MultiVlmSettingsUiTest` 的 3 条用例没有「保存探测在途时删除模型」时序，若 generation 校验失效，删除的模型会被探测回来的 upsert 复活而测试仍绿；`ReadinessCheckupTest` 只断言 `item.reason` 与 `fixLabel`，未断言主页异常条折叠文案，文案回归为「密钥未配置」不会被发现。属覆盖缺口（非假绿），不改变两条 AC 的既有打勾成立性。
- 建议：给 `FakeTester` 增加可控挂起，模拟「保存探测中点删除 → 放行探测 → 断言 `vlmProfiles` 仍为空且编辑器不复活」；补一条零模型主页折叠条文案断言，可与现有主页异常条用例合并。

### 改测方向复核

无「迁就实现」的改测。Round 2 后无测试文件改动（mtime ≤ 07:26），本轮 diff 中既有测试调整仍为规格变更驱动：`encrypted_agent_state_test.kt:33` 改为 `assertNull(activeVlmProfile())` 对应「不保留旧扁平字段」；`LocalAgentConfigTest.kt:24`、`StandaloneRuntimeWiringTest.kt:543` 更换空配置文案；`OmniVisualAndEndToEndTest.kt:1207` 摘要文案改为多模型格式；其余为 `testAgentConfig` 夹具替换。无删测试、无 `.skip` / `.only` / `@Ignore`、无恒真或注释掉断言、无阈值放大。

### 本轮新发现

1 条（minor）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`MultiVlmProfileTest` 6 项覆盖模板仅公开接口、增/改（同 id 替换）/删/切换、AES-GCM 快照与口令备份整表往返、状态编码无旧扁平字段；`MultiVlmSettingsUiTest` 3 项经界面新增、切换、删除激活项回退与保存阻断；`VlmClientTest.kt:90-104` 断言 `AiOuAgent/` UA 与两次调用同会话头；设置页「编辑并保存」回填/更新仍缺断言（f0002，t0133）。
- AC-0002：TICK-VALID，re_verified。`VlmProbeTest.kt:94-106` 解码 PNG 像素核对左右 RGB 真值；`:134-156` 断言请求含 PNG Data URI、`max_tokens >= 1024`、会话头；200「无图」与错误颜色判 `NON_MULTIMODAL`，400/415/422 判图片拒绝，401 判鉴权，503 判 HTTP，超时/不可达判网络，空 content 判非多模态，缺 choices/非 JSON/非法 URL 判 `INVALID_RESPONSE`；带长 `reasoning_content` 且内容正确判通过；自然/英文语序通过、左右错配拒绝。
- AC-0003：TICK-VALID，re_verified。`MultiVlmSettingsUiTest.kt:102-120` 保存时探测失败阻止落库并展示中文诊断；`VlmClientTest.kt:106-115` 上游 400 图片拒绝映射 `ERROR_NON_MULTIMODAL`；`VlmNonMultimodalAbortTest.kt:14-59` 断言仅决策 1 次即中止、反馈与 blockedReason 含中文多模态提示、状态为 `STATUS_BLOCKED_NON_MULTIMODAL`。
- AC-0004：TICK-VALID，re_verified。`ReadinessCheckupTest.kt:400-416` 采集层空模型列表产出未配置引导，`:139-155` 断言原因、首阻断与修复标签，`:215-235` 主页异常条显隐与 `OPEN_AGENT_SETTINGS` 跳转未变；删除激活项回退由 `MultiVlmProfileTest.kt:71-78` 与 `MultiVlmSettingsUiTest.kt:171-174` 覆盖；空配置启动只报一次错误由 `StandaloneRuntimeWiringTest` 覆盖。折叠文案无断言见 f0006。
- AC-0005：TICK-VALID，trust_prior。不可独立复验，依赖 `progress.md` 的真机叙述（魅族 20 上两套 Flash 模型测试/保存/切换/各执行一次看屏、本地回环「无图」拒绝保存）；只读旁证：设备在线且已装 debug 包、`.env` 与 `local.properties` 模型名限定为 `deepseek-flash` / `deepseek-v4.1-flash`、diff 无密钥字面值；无脱敏日志/截图留档（f0005，t0133）。

coverage = 4 / 5

### 未进表的提示

- `VlmProbeTest` 仍只证明两个 seed 产出不同 challenge，未直接断言同一探测器连续两次 `probe()` 的挑战变化（可选扩展，不阻断）。
- 生产默认接线 `vlmTesterFactory ?: VlmMultimodalProbe()` 未被 UI 用例触达（FakeTester 注入）；真实探测器行为由 `VlmProbeTest` 单独覆盖，组合层无测试（可选）。
- 像素用例解码的是 `challenge.imageDataUri()` 本身，未解码 `recorded` 请求体中的 image URL；当前同源，可再补端到端一条（可选）。
- AC-0005 真机证据产自判据修订前构建（`vlm_probe.kt` 07:26 修改），建议合并前抽查一次「测试连接与多模态 + 一次看屏」。
- 首次重跑 Gradle 的 XML 写盘失败属环境瞬时 I/O，重跑 360 项全绿，不影响 verdict。

verdict: PASS
