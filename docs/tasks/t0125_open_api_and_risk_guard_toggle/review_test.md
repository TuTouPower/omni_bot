# Task review t0125（reviewer_focus: 测试）

- task：`t0125_open_api_and_risk_guard_toggle`
- spec：`docs/tasks/t0125_open_api_and_risk_guard_toggle/task.md`
- diff_anchor：`372739cbb4e5707527e6217b3d8057270693c4ac`
- target：`git diff 372739cbb4e5707527e6217b3d8057270693c4ac`
- round：1
- reviewed_at：2026-12-09T10:10:51+08:00

reviewed_scope: 17bda7b75c70dbe8

## Findings

### t0125_test_f0001 - AC-0002 多个点名端点只有 Skill 文档字符串断言，没有任何 HTTP 请求级测试

- 严重度：important
- 锚点：AC-0002（完整开放屏幕观测、App 自身外设解绑、任务历史查询、多模型配置切换）
- 位置：`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:68`（另 `:88-103`、`:315-355`）
- 问题：`FakeRuntime` 实现了 `observation(...)` 与 `unpairPeripheral()`，但全文件没有任何测试真正请求 `/v1/observation`、`/v1/peripheral/unpair`、`/v1/tasks/stop`、`GET /v1/history` 或 `/v1/vlm-profiles/{id}/activate`；这些路径只作为字符串出现在 `open_api_skill_contract_test.kt:20-50` 的文档片段列表里。`app self management endpoints...` 只覆盖了外设 connect、唤醒词、TTS、收音、history DELETE、settings、VLM create/probe/delete。后果：把 `open_api_controller.kt:315` 的 `include_screenshot` 解析、`screenshot_base64` 字段、`activate` 的激活 ID 切换或 `unpair` 路由改坏，28 个测试仍然全绿，AC-0002“完整开放”的打勾没有对应证据。
- 建议：逐端点补环回 HTTP 断言——`GET /v1/observation?include_screenshot=true/false` 断言 elements/screenshot 字段；`POST /v1/vlm-profiles/{id}/activate` 断言 `active_profile_id` 与落盘配置；`POST /v1/peripheral/unpair`、`disconnect` 断言 FakeRuntime 调用计数；`GET /v1/history` 断言返回任务；`POST /v1/tasks/stop` 断言 `stopped` 与任务终态。

### t0125_test_f0002 - AC-0004 的 ObservationIndexer 与 AccessibilityNodeFieldInspector 新分支零测试，唯一密码输入用例把 inspector 换成 fake

- 严重度：important
- 锚点：AC-0004（解除 `ObservationIndexer` 对密码框定位限制、解除 `AccessibilityNodeFieldInspector` 对密码框清空/写入/回读限制）
- 位置：`src/app/src/test/java/com/aiou/agent/agent/risk_guard_toggle_test.kt:187-232`；`src/app/src/main/java/com/aiou/agent/input/ime_commit_and_readback.kt:134`、`:152`；`src/app/src/main/java/com/aiou/agent/service/observation_indexer.kt:54`、`:81-82`
- 问题：AC-0004 点名的两个类没有任何测试触达新增放行分支。`grep allowPasswordTargets|protectedFieldsAllowed` 在测试源里零命中；`ObservationIndexer.index(..., allowPasswordTargets = true)` 输出真实密码标签的行为无断言，现有 `OnDemandCaptureTest.kt:377` 只验证默认 `***` 掩码。`risk_guard_toggle_test.kt:203-212` 把 `NodeFieldInspector` 完全替换为固定返回 `••••••••••` 的 fake，真实 `AccessibilityNodeFieldInspector` 的 `passwordFieldsAllowed()` 分支（清空放行、密码回读提取 `actualText`）从未执行；因此若生产 inspector 忽略开关、回读恒为 null 或清空恒失败，该“密码框 clear_first/submit 成功”用例仍会通过。带 `passwordFieldsAllowed={true}` 的 TextInputRouter 用例也仅测了放行侧，未与拒绝侧形成策略要求的双态对比。
- 建议：补 `ObservationIndexerTest` 双态（密码节点标签 `***` vs 原文）；用现有 `AndroidTextSinksTest.kt:240-282` 的 Robolectric service/节点构造方式，补真实 `AccessibilityNodeFieldInspector(serviceProvider=..., passwordFieldsAllowed={true})` 的清空与掩码回读断言，并补 false 时的拒绝断言；`TextInputRouter` 补 `passwordFieldsAllowed={false}` 的 `PASSWORD_FIELD_RESTRICTED` 断言。

### t0125_test_f0003 - AC-0003 只验证了“任务占用→原子操作 409”，任务占用时再下发任务、原子占用时下发任务/原子均无测试

- 严重度：important
- 锚点：AC-0003（运行期间收到任何新的任务或原子操作请求直接返回 409；只读查询与急停豁免）
- 位置：`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:250-251`、`:280-292`
- 问题：AC 明确“收到其他任务或原子操作指令”两半，现有 409 断言只覆盖任务运行中发 tap；没有任何用例在任务运行中 `POST /v1/tasks`（`open_api_controller.kt:188` 的 busy 分支），也没有原子占用中再发任务/原子、任务占用中 `reply` 的断言。若 `createTask` 的 `gate.isBusy() || runtime.isExecutionBusy()` 检查被删或写错，全部测试仍绿。另：409 用 `FakeRuntime.busy` 顺序模拟，未构造两个并行请求，真实 `ApiExecutionGate.tryAcquire` 并发路径无断言；只读豁免只验证了 `GET /v1/tasks/{id}`，AC 列出的配置/历史/留存日志/截图豁免未覆盖。
- 建议：在 `full task lifecycle` 补 busy 时第二次 `POST /v1/tasks` 与 `POST /v1/tasks/{id}/reply` 的 409；补 atomic 占用时任务/原子 409；用 `CountDownLatch` 起两线程并发同一原子端点，断言恰一 200 一 409；busy 时断言 `/v1/settings`、`/v1/history`、`/v1/runtime-logs`、截图端点均为 200。

### t0125_test_f0004 - “reset token”用例名不副实，旧 Token 失效行为无测试

- 严重度：minor
- 锚点：AC-0001（Token 重置）；spec 测试策略“Token 重置后旧 Token 立即失效”
- 位置：`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:207`、`:168`
- 问题：`missing wrong and reset tokens are rejected while the active token works` 只断言缺失、错误、当前三种 Token；`tokenProvider` 是常量闭包，无任何用例在重生成后断言旧 Token 401、新 Token 200。设置页用例（`open_api_settings_ui_test.kt:82-88`）只断言 token 字符串变化与长度，未验证监听端凭据切换。
- 建议：manager/服务层用可变 token 起重放：token A 可用 → 切 token B → A 返回 401、B 返回 200；同时修正用例名或补齐 reset 场景。

### t0125_test_f0005 - 设置页端点展示与开关独立性断言偏弱，关闭开关停监听未在 UI 层验证

- 严重度：minor
- 锚点：AC-0001（开启后展示可访问端点信息、两个独立开关、随开关关闭即时停止监听）
- 位置：`src/app/src/test/java/com/aiou/agent/ui/open_api_settings_ui_test.kt:72-75`
- 问题：端点断言为 `contains("已开启") || contains("监听")`，而启用后的两个分支文本都含“监听”，实际没有断言 `OpenApiEndpoints.display(port)` 给出的可访问地址与端口。开启 API 后未断言 `riskGuardEnabled` 仍为 true（两个开关独立）；关闭开关用例缺失，未验证 `apiEnabled=false` 与停止监听路径。
- 建议：断言端点文本包含 `http://` 与已保存端口；开启 API 后断言风险开关仍为开；关闭开关后断言配置 `apiEnabled=false` 且监听已停止（Robolectric 下可断言 `OpenApiServiceHost.isRunning()` 或 manager 状态）。

### t0125_test_f0006 - Skill 契约测试是手写片段表，无法证明与路由“一一对应”

- 严重度：minor
- 锚点：AC-0005（与端侧实际接口实现一一对应）
- 位置：`src/app/src/test/java/com/aiou/agent/api/open_api_skill_contract_test.kt:19-58`
- 问题：required 列表是硬编码字符串，不从 `open_api_controller.kt:93-174` 的路由派生，也不校验方法、参数、返回字段与状态码语义（仅查字面 `"409"`）；列表还漏了文档中存在的 `/v1/tasks/current`、`/v1/runtime-logs/clear`。实现与文档同步漂移时测试仍会通过，不能支撑 AC-0005 的对应性结论。
- 建议：从服务端暴露只读路由清单或建立单一路由表，测试遍历该表断言 Skill 路径与关键字段；至少补齐别名并校验方法/状态码段落。

### t0125_test_f0007 - HTTP 层 429 未覆盖，限流只在纯类上验证

- 严重度：minor
- 锚点：覆盖扩展（限流对外行为）
- 位置：`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:374-384`
- 问题：限流只用注入时钟的 `ApiRateLimiter` 验证 `allow()`；`open_api_http.kt:168-170` 的 429 响应码、`WWW-Authenticate` 之外的响应体与审计行没有环回断言。启动服务的用例把 maxRequests 抬到 1000，生产默认 120/min 的对外路径未验证。
- 建议：新增一个 `maxRequests=2` 的服务实例，第 3 个请求断言 429 与审计 status=429。

### t0125_test_f0008 - AC-0006 只有叙述性自述，无可复核的命令输出/日志/截图证据

- 严重度：minor
- 锚点：AC-0006（[deploy] 真机验收）
- 位置：`docs/tasks/t0125_open_api_and_risk_guard_toggle/progress.md:36`
- 问题：真机证据是一段文字结论（局域网地址、401/409/急停、WebView 密码提交），没有 curl 响应、任务状态 JSON、日志/截图文件或 adb 记录；“原子级截图控件观测”也未在文字中单独说明。评审只能 trust_prior，无法独立复核，也无法确认该次测试对应的构建版本。
- 建议：在 task 目录或 progress 附上脱敏的最小证据链（关键请求状态码与响应片段、任务状态与 `runtime_log_id`、截图/日志引用、APK 版本或 commit），供合并前人工抽查。

## 结论

- 前轮 finding 复核：Round 1，无前轮。
- 改测方向复核：无。diff 中既有测试文件零修改（`git diff --name-status` 仅新增 5 个测试文件），不存在“就地改预期迁就实现”的改测。
- 本轮新发现：8 条（3 important，5 minor）。
- 未进表的提示：409 断言是顺序模拟而非真实并发，但 `FakeRuntime.busy` 属于运行时接缝，断言本身可判别；限流用注入时钟，断言可判别；AC-0006 依赖实施侧自述，建议合并前人工抽查真机链路。锁屏底线、`DEV_TEST` 围栏、风险开关默认值与二次确认均有真实断言。
- 总体判断：核心 HTTP/鉴权/互斥/设置页测试可运行且全部通过，但 AC-0002 点名端点、AC-0003 任务互斥分支、AC-0004 两个点名类的放行分支缺少有效测试，打勾证据不足，需补测后重审。
- 系统性 follow-up：无。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`open_api_risk_config_test` 覆盖默认值与快照/口令备份往返，`open_api_settings_ui_test` 覆盖两开关、Token 复制/重生成、端口校验，`open_api_server_test:217-239` 覆盖关闭不监听/开启监听/停止后端口释放（端点地址断言偏弱见 f0005）。
- AC-0002：TICK-VOID，re_verified。`/v1/observation`、`/v1/vlm-profiles/{id}/activate`、`/v1/peripheral/unpair`、`GET /v1/history` 等 AC 点名能力没有任何请求级测试（f0001）。
- AC-0003：TICK-VOID，re_verified。仅断言“任务占用→原子操作 409”与 stop 豁免，任务占用时再下发任务/回复及原子占用反向互斥无测试（f0003）。
- AC-0004：TICK-VOID，re_verified。`ObservationIndexer.allowPasswordTargets=true` 与真实 `AccessibilityNodeFieldInspector` 密码清空/回读分支无测试，唯一密码输入用例用 fake inspector 顶替（f0002）。
- AC-0005：TICK-VALID，re_verified。人工比对 `SKILL.md` 与 `open_api_controller.kt` 路由/状态码一致，且存在存在性契约测试（其对应性强度见 f0006）。
- AC-0006：TICK-VALID，trust_prior。依赖 `progress.md:36` 的魅族 20 + ESP32-S3 真机自述，无独立可复核产物（f0008）。

coverage = 5 / 6

verdict: FAIL

## Round 2 (2026-12-09T10:52:00+08:00)

reviewed_scope: 8e7cf09338a3ce5b

复审方式：以 `git diff 372739cbb4e5707527e6217b3d8057270693c4ac` 为准逐条比对前轮 blocker 的实际代码，并重跑
`./src/gradlew -p src :app:testDebugUnitTest --rerun-tasks`（421 tests, 0 failures, 0 skipped）。

### 前轮 finding 复核

- t0125_test_f0001：已消除。5 个点名端点均已有请求级用例：`observation endpoint returns elements and only embeds screenshots when requested`（`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:446`，断言 elements、`screenshot_base64` 空/非空切换、`include_screenshot` 透传计数、非 GET 405）、`activate endpoint switches the persisted active profile and rejects unknown ids`（`:470`，断言落盘 `activeVlmProfileId` 与未知 id 404）、`peripheral unpair and disconnect dispatch the dedicated runtime calls`（`:491`，断言 unpair/disconnect 调用计数各 1）、`history query returns retained task entries over http`（`:503`，断言 `tasks[0]` 字段）、`global stop endpoint stops every running task and releases the gate`（`:519`，断言 `stopped`/`elapsed_ms`、任务转 `stopped`、随后原子动作 200）。均为真实 ServerSocket + 真实 controller，仅运行时接缝用 `FakeRuntime`。用例实际执行且通过。
- t0125_test_f0002：已消除。真实 `AccessibilityNodeFieldInspector` 双态用例 `field inspector gates password readback and clearing on the runtime policy`（`src/app/src/test/java/com/aiou/agent/input/AndroidTextSinksTest.kt:278`）用 Robolectric 服务与真实密码节点断言：策略关闭时回读为 null、清空返回 false 且未派发 `ACTION_SET_TEXT`；`passwordFieldsAllowed={true}` 时回读掩码原文、清空成功且实参为 ""。`ObservationIndexer` 双态用例 `password node label is masked by default and exposed only when explicitly allowed`（`src/app/src/test/java/com/aiou/agent/service/observation_indexer_test.kt:42`）断言默认 `***`、放行后原文与角色 `密码框`、`formattedText` 不泄露明文。`TextInputRouter` 拒绝侧 `text router rejects password writes with clear first while risk guard stays on`（`src/app/src/test/java/com/aiou/agent/agent/risk_guard_toggle_test.kt:237`）断言 `PASSWORD_FIELD_RESTRICTED` 且零写入零清空。若生产侧忽略开关，这三处断言会失败，非假绿。
- t0125_test_f0003：已消除。任务占用下发/回复 409（`open_api_server_test.kt:536`，第二任务 409、追问回复在端侧占用时 409、释放后 202）、原子占用时任务与原子 409 且配置/历史/运行日志/截图端点均 200（`:555`）、两线程真实并发恰一 200 一 409 且只执行一次（`:591`）、失败获取门闩不得释放他人占用（`:621`）、急停豁免并在任务占用时立即释放（`:323`、`:519`）。门闩并发路径由真实 `ApiExecutionGate` 执行，不再是顺序模拟。
- t0125_test_f0004：仍存在（minor，遗留 `t0135`）。`missing wrong and reset tokens are rejected while the active token works`（`open_api_server_test.kt:250`）仍未在 Token 重生成后重放旧 Token，`tokenProvider` 仍是常量闭包。
- t0125_test_f0005：仍存在（minor，遗留 `t0135`）。`src/app/src/test/java/com/aiou/agent/ui/open_api_settings_ui_test.kt:72-75` 端点断言仍为 `contains("已开启") || contains("监听")`，未断言地址/端口，也未在 UI 层验证关闭开关停监听与两开关独立。
- t0125_test_f0006：仍存在（minor，遗留 `t0135`）。`src/app/src/test/java/com/aiou/agent/api/open_api_skill_contract_test.kt` 仍是手写片段表，不从路由派生，不校验方法/参数/返回字段。
- t0125_test_f0007：仍存在（minor，遗留 `t0135`）。429 仍只在 `ApiRateLimiter` 纯类上验证（`open_api_server_test.kt:418`），无 `maxRequests` 小值的 HTTP 429 与审计断言。
- t0125_test_f0008：仍存在（minor，遗留 `t0135`）。AC-0006 仍只有 `progress.md` 叙述性真机自述，无可复核的请求/日志/截图/版本证据。

### 本轮新发现

0 条。新增与修改的测试未出现 `.skip`/`.only`/注释断言/恒真断言/条件跳过；既有测试文件仅新增用例，无把预期改成当前实现的改测。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`OpenApiRiskConfigTest`（默认值、版本 2 旧快照回落、加密快照与口令备份往返、强 Token/端口校验）、`OpenApiSettingsUiTest`（两开关、生成/复制/重生成、端口）与 `disabled manager never listens and enabling binds then frees the port`（关闭不监听、开启监听、停止后端口释放）均通过。
- AC-0002：TICK-VALID，re_verified。任务级、8 个原子动作、observation、外设 connect/disconnect/unpair、唤醒词、TTS、收音、history GET/DELETE、settings、VLM 列表/创建/探测/激活/删除、运行日志与截图均有请求级断言，全量 421 项通过。
- AC-0003：TICK-VALID，re_verified。任务占用与原子占用双向 409、真实两线程并发恰一成功、失败获取不误释放、只读端点（settings/history/runtime-logs/详情/截图）占用期间 200、急停豁免并释放门闩均有断言。
- AC-0004：TICK-VALID，re_verified。`RiskGuard`、`ActionGuardrailState`、`ElementTargetResolver`、`PromptAssembler`、`TextInputRouter` 及新增的真实 `ObservationIndexer`、`AccessibilityNodeFieldInspector` 双态断言覆盖开关两侧；锁屏与 `DEV_TEST` 围栏作为关闭后的保留底线也有断言。
- AC-0005：TICK-VALID，re_verified。`OpenApiSkillContractTest` 存在性断言加人工比对 `SKILL.md` 与 `open_api_controller.kt` 的路径/鉴权/409 语义一致；对应性的机械强度仍见遗留 f0006。
- AC-0006：TICK-VALID，trust_prior。仅依赖 `progress.md` 的魅族 20 + ESP32-S3 真机自述，无可独立复核产物（遗留 f0008）。

coverage = 5 / 6

### 结论

- 改测方向复核：无。diff 中 `runtime_log_store_test.kt`、`AndroidTextSinksTest.kt`、`observation_indexer_test.kt` 均为纯新增用例，无既有断言改写。
- 未进表的提示：生产适配器 `StandaloneOpenApiRuntime` 仍无直接测试，端点字段序列化（如 `secure_frame`）由 `FakeRuntime` 假值承担，属可选覆盖扩展（`secure_frame` 缺陷已由 f0004 登记 `t0135`）；任务占用下的并发 `POST /v1/tasks` 未用双线程实测（仅顺序 409 与原子并发）；本地先跑过滤子集再跑未过滤全量时曾出现 62 个 `initializationError`（ClassNotFoundException），`--rerun-tasks` 全量 421 项通过，判定为 Gradle 增量产物陈旧而非交付缺陷，门禁前建议 `--rerun-tasks` 或 clean。
- 总体判断：前轮 3 条 important 均由真实请求级/双态用例消除并经重跑验证，剩余 5 条 minor 已由 `t0135` 承接，本轮无新 blocker。
- 系统性 follow-up：无新增；已有 `t0135_open_api_http_hardening_and_audit`（draft）。

verdict: PASS

## Round 3 (2026-12-09T11:15:55+08:00)

- round：3
- reviewed_at：2026-12-09T11:15:55+08:00

reviewed_scope: d49691c5fdd8f7bb

复审方式：以 `git diff 372739cbb4e5707527e6217b3d8057270693c4ac` 与完整 worktree 为准，重点复核 Round 2 critical（accept 空闲超时自停）的修复及其新增用例；`JAVA_HOME=… ANDROID_HOME=… ./src/gradlew -p src :app:testDebugUnitTest --rerun-tasks --no-build-cache` 全量重跑 422 用例，0 失败 0 跳过；对 `OpenApiServerTest` 重复执行 21 次观察稳定性。

### 前轮 finding 复核

- t0125_test_f0001：仍已消除。5 个点名端点的请求级用例仍在且通过：`observation endpoint returns elements and only embeds screenshots when requested`（`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:446`）、`activate endpoint switches the persisted active profile and rejects unknown ids`（`:470`）、`peripheral unpair and disconnect dispatch the dedicated runtime calls`（`:491`）、`history query returns retained task entries over http`（`:503`）、`global stop endpoint stops every running task and releases the gate`（`:519`），断言仍落在 elements/截图开关、落盘 `activeVlmProfileId`、调用计数、history 字段与 `stopped` 上。
- t0125_test_f0002：仍已消除。真实类双态用例均在：`src/app/src/test/java/com/aiou/agent/input/AndroidTextSinksTest.kt:278`（真实 `AccessibilityNodeFieldInspector`，策略关闭回读 null、清空 false 且未派发 `ACTION_SET_TEXT`；放行后回读 `••••••`、清空实参 ""）、`src/app/src/test/java/com/aiou/agent/service/observation_indexer_test.kt:42`（默认 `***`，放行后原文与角色 `密码框`、`formattedText` 不泄露明文）、`src/app/src/test/java/com/aiou/agent/agent/risk_guard_toggle_test.kt:237`（风险开启时 `PASSWORD_FIELD_RESTRICTED`）。
- t0125_test_f0003：仍已消除。任务占用下发/回复 409（`open_api_server_test.kt:536`）、原子占用双向 409 且只读端点 200（`:555`）、两线程真实并发恰一 200 一 409（`:591`）、失败获取不误释放（`:621`）、急停豁免（`:323`、`:519`）均在且通过。
- t0125_test_f0004：仍存在（minor，遗留 `t0135`）。`open_api_server_test.kt:250` 的 `missing wrong and reset tokens are rejected while the active token works` 仍未在重生成后重放旧 Token，`tokenProvider` 仍是常量闭包。
- t0125_test_f0005：仍存在（minor，遗留 `t0135`）。`src/app/src/test/java/com/aiou/agent/ui/open_api_settings_ui_test.kt:72-75` 仍是 `contains("已开启") || contains("监听")`，未断言地址/端口，也未在 UI 层验证关闭开关停监听与两开关独立。
- t0125_test_f0006：仍存在（minor，遗留 `t0135`）。`src/app/src/test/java/com/aiou/agent/api/open_api_skill_contract_test.kt:19-58` 仍是手写片段表，不从路由派生，不校验方法/参数/返回字段。
- t0125_test_f0007：仍存在（minor，遗留 `t0135`）。429 仍只在 `ApiRateLimiter` 纯类上验证（`open_api_server_test.kt:417-427`），两处服务实例仍把 `maxRequests` 抬到 1000。
- t0125_test_f0008：仍存在（minor，遗留 `t0135`）。AC-0006 仍只有 `progress.md` 叙述性真机自述，无请求/日志/截图/版本证据链；且该证据早于本轮 accept 循环修复。

### 本轮新发现

### t0125_test_f0009 - `accept failure` 用例在 `running` 与 `boundPort` 两次赋值之间断言，重复运行出现间歇性假红

- 严重度：minor
- 锚点：测试可信 / 异步时序（非 AC 差距；门禁稳定性）
- 位置：`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:694-698`；`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:154-163`
- 问题：`markListenerStopped` 先在锁外 `running.set(false)`（`:155`），再在锁内把 `boundPort` 归 0（`:161`）；测试轮询 `isRunning()` 一变为 false 就立即 `assertEquals(0, created.boundPort)`（`:697-698`），恰好落进两次写入之间即读到旧值。`FailingAcceptServerSocket.bind` 是 no-op，`start()` 记录的 `boundPort` 初值为 `-1`，因此失败表现是 `expected:<0> but was:<-1>`。21 次重复执行中命中 1 次；该失败只会假红不会假绿。首批 `--rerun-tasks` 同批还出现过 18 个 `initializationError`，不排除该次失败叠加陈旧构建产物，但状态发布窗口本身真实存在。
- 建议：生产侧把 `boundPort = 0` 移进锁内并放在 `running.set(false)` 之前，对外发布一致快照；或测试改为在截止时间内轮询 `boundPort == 0` 再断言，避免在 `isRunning` 翻转瞬间取值。

### t0125_test_f0010 - 新增空闲超时用例只睡 3.2s，恰等于旧实现的停服时点，回归保护余量不足

- 严重度：minor
- 锚点：测试可信（critical 修复的回归用例）
- 位置：`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:670-677`；`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:367-369`
- 问题：`ACCEPT_TIMEOUT_MS=1000`、`ACCEPT_FAILURE_BACKOFF_MS=100`、`MAX_ACCEPT_FAILURES_BEFORE_STOP=3`，旧实现连续 3 次超时即停，停服时点约在 1.0s、2.1s、3.2s；用例固定 `Thread.sleep(3_200L)` 后立刻断言，取值点与旧实现停服点重合，在较快机器上旧实现可能尚未完成最后一跳，存在漏报（假绿）窗口。修复后的正确实现不受影响，因此失败方向是保护力不足而非误报。
- 建议：空闲时长改为 ≥4.5s，或先确认已跨过 4 个 accept 周期再断言，留出稳定余量。

### t0125_test_f0011 - AC-0003 的「急停中止在途外设动作」只有任务侧用例，原子操作在途时急停未覆盖

- 严重度：minor
- 锚点：AC-0003（急停可立即中止当前在途任务或外设动作并释放执行锁）
- 位置：`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:555-588`、`:323-335`
- 问题：`stop is exempt from the execution lock and immediately releases it` 只在任务占用时急停；原子占用用例（`:555`）靠 `release.countDown()` 放行，未调用 `POST /v1/tasks/stop`。因此「原子操作在途时急停 200、门闩释放、后续原子动作恢复」这条 AC 分支无 JVM 断言，只能依赖 `[deploy] AC-0006`（其自述也未单列该场景）。
- 建议：在 `atomic occupancy` 用例中追加一次 `POST /v1/tasks/stop`，断言 200 与随后 `POST /v1/actions/back` 200，覆盖急停释放原子门闩的路径。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`agent/open_api_risk_config_test.kt`（默认开关值、版本 2 旧快照回落、加密快照与口令备份往返、Token/端口校验）与 `ui/open_api_settings_ui_test.kt`（两开关、生成/复制/重生成、端口拒绝与保存反馈）通过；`open_api_server_test.kt:260-282` 断言关闭不监听、开启绑定并响应、`stop` 后端口释放；本轮全量 422 用例通过。端点地址展示断言偏弱与停止状态发布窗口见 f0005、f0009。
- AC-0002：TICK-VALID，re_verified。鉴权缺失/错误/正确与超大请求体（401/413）、任务级生命周期、8 个原子动作参数落库、observation 截图开关、外设 connect/disconnect/unpair、唤醒词、TTS、收音、history GET/DELETE、settings、VLM 列表/创建/探测/激活/删除、运行日志与截图读取均有请求级断言并通过。
- AC-0003：TICK-VALID，re_verified。任务占用与原子占用双向 409、真实两线程并发恰一成功、失败获取不误释放、只读端点（settings/history/runtime-logs/详情/截图/health）占用期间 200、任务侧急停豁免并释放门闩均有断言；原子操作在途急停缺口见 f0011（minor）。
- AC-0004：TICK-VALID，re_verified。`RiskGuard`、`ActionGuardrailState`、`ElementTargetResolver`、`PromptAssembler`、`TextInputRouter` 与真实 `ObservationIndexer`、`AccessibilityNodeFieldInspector` 的开关两侧断言齐备；锁屏与 `DEV_TEST` 围栏作为关闭后的保留底线亦有断言，全部通过。
- AC-0005：TICK-VALID，re_verified。`OpenApiSkillContractTest` 存在性断言通过，人工比对 `SKILL.md` 与 `open_api_controller.kt` 的路径、鉴权头、401/409/413/429 语义与任务级/原子级指南一致；机械对应强度仍见遗留 f0006。
- AC-0006：TICK-VALID，trust_prior。仅依赖 `progress.md` 的魅族 20 + ESP32-S3 真机自述，无可独立复盘的请求/日志/截图/版本证据；该自述早于本轮 accept 修复，建议合并前按 code review 要求重跑真机并留存证据（遗留 f0008）。

coverage = 5 / 6

### 结论

- 前轮 finding 复核：f0001/f0002/f0003 的修复仍完整存在并经本轮重跑验证；f0004/f0005/f0006/f0007/f0008 五条 minor 原样存在，均已由 `t0135` 承接，未修不阻断。Round 2 唯一 critical（accept 空闲超时自停，code f0014）已由 `open_api_http.kt:120-122` 单列 `SocketTimeoutException` 并新增 `idle listener survives repeated accept timeouts and keeps serving`（`open_api_server_test.kt:670`）覆盖，用例用真实回环服务、空闲 3.2s 后断言 `isRunning()` 与 `/v1/health` 200，本轮全量通过。
- 改测方向复核：无。本轮测试改动只有新增空闲超时用例；`runtime_log_store_test.kt`、`AndroidTextSinksTest.kt`、`observation_indexer_test.kt` 相对 anchor 均为纯新增用例（`git diff --numstat` 无删除的既有断言），不存在「就地改预期迁就实现」。未发现 `.skip`/`.only`/注释断言/恒真断言/条件跳过/弱化断言。
- 本轮新发现：3 条（0 blocking，3 minor）：门禁用例状态发布窗口（f0009）、空闲回归用例余量不足（f0010）、原子在途急停缺口（f0011）。
- 未进表的提示：
    - 首批 `--rerun-tasks` 运行出现 18 个 `initializationError`（`ClassNotFoundException`/`NoClassDefFoundError`），随后 `--rerun-tasks --no-build-cache` 全量 422 用例全绿，与本 worktree 陈旧增量产物一致，非交付缺陷；门禁前建议 clean 或显式 `--no-build-cache`。
    - AC-0006 真机证据早于本轮 accept 修复且无独立产物，合并前建议重跑并留存脱敏证据（已由 `t0135` f0008 承接）。
    - `t0135` 仍为 `draft` 且契约区未展开；代码侧遗留含 `DELETE /v1/runtime-logs` 与 `0.0.0.0` 暴露面，建议在 `t0128` 前 promote 为 `todo`。
    - 生产适配器 `StandaloneOpenApiRuntime` 仍无直接测试，端点字段由 `FakeRuntime` 假值承担，属可选覆盖扩展。
- 总体判断：Round 2 critical 已真修并有可信回归用例，6 条 AC 打勾均有测试或真机证据支撑，全量 422 用例 0 失败 0 跳过；剩余仅 minor（5 条遗留 + 3 条本轮），不阻断。
- 系统性 follow-up：已有 `t0135_open_api_http_hardening_and_audit`（draft，承接全部遗留 minor）；f0009/f0010 属本 task 测试代码内小修，建议就地处理，不另立 task。

verdict: PASS
