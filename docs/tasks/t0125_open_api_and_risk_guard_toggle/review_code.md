# Task review t0125（reviewer_focus: 代码）

- task：`t0125_open_api_and_risk_guard_toggle`
- spec：`docs/tasks/t0125_open_api_and_risk_guard_toggle/task.md`
- diff_anchor：`372739cbb4e5707527e6217b3d8057270693c4ac`
- target：`git diff 372739cbb4e5707527e6217b3d8057270693c4ac`
- round：1
- reviewed_at：2026-12-09T10:16:09+08:00

reviewed_scope: 17bda7b75c70dbe8

## Findings

### t0125_code_f0001 - 运行日志列表接口把整任务全部步骤截图读进堆，只为列出步骤号

- 严重度：important
- 锚点：行为缺陷（`GET /v1/runtime-logs/{task_id}` 在长任务上触发 OOM / 卡顿，影响 AC-0002 的运行日志只读拉取）
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:516`，调用链 `src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:350-358`
- 问题：`runtimeLogs()` 在 `rest.size == 1` 分支调用 `reader.readTask(taskId)`，而 `RuntimeLogStore.readTask` 会 `stepFiles(dir).associate { stepNumberOf(...) to file.readBytes() }`，把该任务**每一个**步骤 JPEG 全量读入内存并持有 `synchronized(lock)`；控制器只用 `task.screenshotSteps = task.screenshots.keys.sorted()`（第 517 行）与 `task.summary`。默认 `maxSteps=256`，按每步截图 100–300 KB 估算，单次请求即 25–75 MB 堆占用；`OpenApiHttpServer` 固定 4 个 worker（`open_api_http.kt:48`），4 个并发拉取即可把整机内存打爆，崩溃时正在执行的 API/本地任务一并失败；同时长读取阻塞 `RuntimeLogStore.lock`，与日志写入队列互相排队。现有测试 `open_api_server_test.kt:116-133` 的 `FakeRuntime.readTask` 只返回 1 字节截图，掩盖了真实数据规模。
- 建议：`RuntimeLogReader` 增加只看步骤号/摘要的轻量接口（如 `listScreenshotSteps(taskId)` 或返回 `RuntimeLogTaskSummary` + 步骤号列表），列表接口不再调用 `readTask`；`readTask` 仅保留给确实需要字节集合的场景（导出/测试）。

### t0125_code_f0002 - 接受连接不设上限、排队 socket 无超时，未认证即可耗尽资源并使监听状态失真

- 严重度：important
- 锚点：行为缺陷（未带任何 Token 的对端即可让 App 连接/内存耗尽或让监听线程停摆，直接冲击 AC-0003 的「急停接口随时可用」与 AC-0002 的服务可用性）
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:48`、`:82-99`、`:106`
- 问题：三处叠加。(1) `Executors.newFixedThreadPool(MAX_WORKERS)` 使用无界 `LinkedBlockingQueue`，`acceptLoop` 对每个新连接无条件 `pool.execute`；4 个 worker 占满后所有后续连接（含未认证连接）只入队不处理，队列无上限。(2) `client.soTimeout` 只在 worker 真正开始 `serve()` 时设置（第 106 行），排队的 socket 没有任何读超时，客户端可长时间静默占用。(3) `accept` 失败分支不对称：`SocketException → break` 会让 accept 线程永久退出而 `running` 仍为 `true`（`isRunning()` 继续为真，设置页仍显示「监听中」，端口仍 bind 但再无人 accept，客户端表现为连上后挂死）；`IOException → continue` 在持续失败（如 EMFILE）时会变成 100% CPU 空转。复现路径：局域网内 `for i in $(seq 1 5000); do nc -z <phone> <port> & done` 或若干条不发数据的连接即可堆队列/占满 fd，无需 Token。
- 建议：改用有界队列的 `ThreadPoolExecutor`（队列满即 `close()` 新连接并计数，必要时回 503）；在 `accept` 之后立刻设置 `soTimeout` 或改用带超时的 selector；`accept` 异常分支持续失败时置 `running=false` 并记录日志，避免假监听；对同一来源限制并发连接数。

### t0125_code_f0003 - `atomic()` 在未持有门闩时仍调用 `release`，会释放别的原子请求持有的锁

- 严重度：minor
- 锚点：AC-0003 的互斥实现（`ApiExecutionGate` 所有权被破坏；当前由宿主 `atomicRunning`/`executionLock` 兜底，故未产生真实并发执行）
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:327-330`
- 问题：`if (!gate.tryAcquire(owner) || runtime.isExecutionBusy()) { gate.release(owner); return 409 }` 中 `owner` 恒为 `"atomic"`。当并发第二个原子请求因 `tryAcquire` 失败进入该分支时，`release("atomic")` 恰好匹配第一个在途原子请求持有的 owner，把它的门闩提前清空（不符合 `ApiExecutionGate.release` 只在自身持有时生效的语义）。后果：`health()`/`createTask()` 在该窗口看到的 `gate.isBusy()` 为假，互斥只剩宿主标志一层；当前 `executeAtomicAction` 在 `executionLock` 内二次校验才没有出现双执行，但门闩已不是可信的互斥依据，后续任何只依赖 `gate` 的新入口都会立刻变成真实并发洞。
- 建议：拆成两个分支——只有 `tryAcquire` 成功后才 `release`；`runtime.isExecutionBusy()` 为真时先 `release` 再拒绝，`tryAcquire` 失败时直接拒绝不得 release。

### t0125_code_f0004 - `secure_frame` 仅在请求截图时才推导，且靠错误文案字符串判定

- 严重度：minor
- 锚点：行为缺陷（默认 `GET /v1/observation` 对 FLAG_SECURE 窗口恒报 `secure_frame=false`，与 Skill 文档字段语义不符）
- 位置：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:541`、`:549`
- 问题：`secureFrame = screenshotError == "受保护窗口禁止截图"`。`include_screenshot=false`（默认）时根本不截图，`screenshotError` 为 null，于是受保护窗口也返回 `secure_frame=false`；即使截图，也只是把某条中文文案当布尔值反推。`AccessibilityUiObserver` 的 `secureFrameProvider` 在 `captureObservation` 里未接（默认 `{ false }`），因此没有第二条来源可交叉验证。Skill（`.repo_template/skills/omni-bot-api/SKILL.md:114-126`）把这个字段作为观测契约的一部分对外承诺。
- 建议：给 `captureObservation` 的 observer 接上真实 `secureFrameProvider`（如 `frameSource.lastFrameSecure` 或窗口 flag 判定），用独立布尔字段而非字符串比较；`include_screenshot=false` 时也如实返回。

### t0125_code_f0005 - 设置页操作结果提示被随后的 `renderOpenApiSheet()` 覆盖

- 严重度：minor
- 锚点：行为缺陷（开关/端口保存的成功与失败提示用户看不到）
- 位置：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:840-866`、`:907-920`、`:834-839`
- 问题：`applyOpenApiToggle`/`saveApiPort` 先写 `tvOpenApiStatus.text`（"已关闭，端口已停止监听"/"已保存开启状态；请确认无障碍服务已启用"/"端口已保存并重新监听"），紧接着调用 `renderOpenApiSheet()`，而它在第 834-839 行无条件把同一 TextView 改写成风险拦截说明。失败分支（`:849-852`）同样被自己随后的重绘吞掉。只有 `confirmRegenerateApiToken`（`:946-949`）因为在重绘之后赋值才保住提示。用户因此拿不到「开启失败/需启用无障碍服务/端口已重新监听」这类关键反馈。
- 建议：状态提示与「风险拦截说明」用两个不同的 TextView（或状态提示放在重绘之后写入），重绘函数只负责控件回填。

### t0125_code_f0006 - `GET /v1/vlm-profiles` 明文回显模型 `api_key`

- 严重度：minor
- 锚点：安全（敏感数据经未加密 HTTP 外泄）、AC-0002 的多模型配置读取面
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:586`
- 问题：`profileJson()` 原样返回 `api_key`；该 JSON 既用于列表 `GET /v1/vlm-profiles`，也用于 `POST` 回执。VLM 密钥与开放 API Token 是两套不同凭据，任何持有 Token 的对端（或链路上窃听明文的第三方，服务本身没有 TLS）都能一次性拿到全部模型密钥，而管理模型并不需要读回密钥。对照同一文件的 `configJson` 已刻意只输出 `api_token_configured` 布尔值（`:578`），此处标准不一致。
- 建议：列表/回执只返回 `api_key_configured: true/false` 或掩码（如后 4 位）；需要校对时由手机端设置页查看。

### t0125_code_f0007 - 风险拦截开启时 `clear_first=true` 仍可写入密码框，新 API 使其可远程触达

- 严重度：minor
- 锚点：安全边界（AC-0004 要求「开启时保持原有全部拦截行为」，行为确实未变；但本 task 把该路径暴露成远程端点）
- 位置：`src/app/src/main/java/com/aiou/agent/input/text_input_router.kt:203`
- 问题：密码框写入门禁条件是 `preField?.isPassword == true && !passwordFieldsAllowed() && !options.clearFirst`，即风险拦截开启时只要带 `clear_first=true` 就放行级联，`ACTION_SET_TEXT` / IME 直交会真的写进密码框（随后因 `passwordFieldsAllowed()==false` 回读不可观测而不触发提交）。这是既有分支，但此前只能由端侧模型循环触发；现在 `POST /v1/actions/type {"clear_first":true,"text":"...","submit":false}` 可由任意持 Token 客户端直接写入密码框，且 `text_committed` 会按 `unobservable` 记为 true。
- 建议：风险拦截开启时对密码框一律拒绝写入（把 `clearFirst` 从豁免条件里去掉，仅保留「清空」这一独立动作用户显式请求），或在 API 层对密码框目标统一回 `PASSWORD_FIELD_RESTRICTED`。

### t0125_code_f0008 - 掩码回读把「非空」当「回读一致」，可提交旧值并给出不诚实回执

- 严重度：minor
- 锚点：行为缺陷（AC-0004 允许密码框输入/提交，但回执语义与仓库「诚实回执」原则相悖）
- 位置：`src/app/src/main/java/com/aiou/agent/input/text_input_router.kt:459-470`
- 问题：`passwordFieldsAllowed()` 为真时 `matched = masked.isNotEmpty()`，随后 `RouteReadback.Matched(null)` → `verified=true` → `formatHonestSummary` 输出「回读一致」并触发 `submit()`。当 `clear_first=false`（API 默认）且密码框已有前值、写入通道实际失败时，非空的旧掩码同样被判为匹配，于是提交的是旧密码且回执声称已核验；账号锁定类后果由用户承担。`progress.md` 已把「非空即已写入」写成有意取舍，但实现把它伪装成「回读一致」，而不是「掩码不可核验但已放行提交」。
- 建议：为掩码密码框引入独立回执状态（如 `verified=false, masked=true`），允许提交但回执与日志明确「仅确认非空，未核验内容」；`clear_first=false` 时至少要求清空后重新输入，或强制 `clear_first=true` 才允许 `submit`。

### t0125_code_f0009 - 风险拦截关闭后提示词仍禁止点击来电横幅

- 严重度：minor
- 锚点：AC-0004（`ActionGuardrailState` 已放开来电横幅，但提示词层仍在指令禁止）
- 位置：`src/app/src/main/java/com/aiou/agent/agent/agent_observation_runtime.kt:35-39`、`:84`
- 问题：`callBannerHint` 无条件生成「顶栏存在来电悬浮横幅（禁点区域：…），严禁点击或滑动该区域」，且不读 `config.riskGuardEnabled`。护栏（`action_guardrails.kt:112`）在风险拦截关闭后已允许横幅区域动作，模型却仍被要求停手，形成「代码放行、提示词拒绝」的双态不一致，实际表现是任务在来电横幅出现时绕行/放弃。
- 建议：`callBannerHint` 按 `config.riskGuardEnabled` 分态生成（关闭时只提示「顶栏存在来电横幅」而不禁止）。

### t0125_code_f0010 - 409 语义靠中文 reason 前缀判断，契约脆弱

- 严重度：minor
- 锚点：契约（AC-0003 的 `409` 拒绝语义）
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:356`
- 问题：`val status = if (result.reason.startsWith("已有任务或原子操作")) 409 else 400`，把状态码绑定到 `StandaloneAgentHost.executeAtomicAction` 的一条中文文案（`standalone_agent_host.kt:470-473`）。任一文案调整、本地化或包装（如前缀加「风险拦截：」）都会把互斥拒绝降级成 400，客户端按 Skill 写的「409 退避重试」逻辑失效。
- 建议：让 `ExecutionResult`/`OpenApiRuntime.execute` 返回类型化错误码（如 `BUSY`），或由宿主抛出专用异常；不要匹配自然语言。

### t0125_code_f0011 - 新增代码里的死代码与死参数

- 严重度：minor
- 锚点：代码质量（未使用 import / 未使用函数 / 无效参数）
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:10`、`:394`；`src/app/src/main/java/com/aiou/agent/api/open_api_models.kt:54`；`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:137`
- 问题：(1) `import com.aiou.agent.agent.VlmProbeOutcome` 全文仅此一处出现；(2) `ApiHttpResponse.base64()` 与随之引入的 `java.util.Base64` 无调用方（截图走 `ApiHttpResponse.jpeg`）；(3) `StandaloneAgentHost.isAtomicRunning()` 零引用；(4) `typeAction()` 读取 `body["target"]` 塞进 `AgentAction.Type.target`，但 `PeripheralActuator.handleType` 只用 `resolvedTargetX/Y`，从未解析 `target`，客户端传 `target:"@3"` 会被静默忽略（Skill 未文档化该参数，属隐藏语义）。
- 建议：删除上述未用项；若确实要支持按 `@编号` 输入，应在控制器里走 `ElementTargetResolver` 解析并落 `withResolvedPoint`，否则直接移除 `target` 读取。

### t0125_code_f0012 - 运行日志清空接口超出「只读拉取」范围，且可在任务运行期删除取证数据

- 严重度：minor
- 锚点：AC-0002（「运行日志/步骤截图只读拉取」）、spec 范围（「只读列举与下载」）；范围外行为
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:152-162`
- 问题：除 `GET` 外额外开放 `DELETE /v1/runtime-logs` 与 `POST /v1/runtime-logs/clear`，且不经互斥锁，任务运行中可以清空全部留存日志与截图。t0122 刻意「不做敏感帧过滤、原样留存」，本 task 又给远程调用方加了一个不可逆的删除入口，与 AC 的只读定位相反；`progress.md` 未记录这条扩展的理由。
- 建议：删除该端点（清理继续留在手机设置页），或至少在 spec/AC 中显式登记并加二次确认语义。

### t0125_code_f0013 - 监听 `0.0.0.0` 无接口/来源白名单，端点展示还可能优先给出蜂窝地址

- 严重度：minor
- 锚点：安全配置（暴露面）、AC-0001「默认安全、显式放开」的边界说明
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:40`；`src/app/src/main/java/com/aiou/agent/api/open_api_endpoints.kt:8-20`
- 问题：服务以默认 `bindAddress = "0.0.0.0"` 绑定，对所有已接入网络生效（Wi-Fi 之外的蜂窝数据 `rmnet`、USB/蓝牙网络共享、热点客户端），而文档与 Skill 只承诺「同一局域网 / VPN / 用户自备穿透」。叠加纯 HTTP 明文传输 Bearer Token，共享网络上的旁路监听者拿到 Token 即获得整机操控权（风险拦截关闭时含密码输入）。`OpenApiEndpoints.urls()` 又不过滤接口类型、直接 `.sorted()`，`10.x`（常见蜂窝地址）会排在 `192.168.x` 之前，`display()` 取首条，设置页可能把蜂窝地址当成推荐端点展示。当前测试用 `127.0.0.1` 显式绑定，从未覆盖生产绑定面。无 Token 时仅得 401，故不构成直接越权，但暴露面与文档承诺不一致，且决策未记录。
- 建议：优先只绑定 Wi-Fi/VPN 接口地址，或对 `remoteAddress` 做本网段白名单；端点展示时优先 Wi-Fi、剔除 `rmnet`/`usb`/`bt-pan` 等接口。若确认要保持 `0.0.0.0`，请在 `docs/blueprint/decisions/` 记录理由与威胁模型。

## 结论

- 前轮 finding 复核：Round 1，无前轮。
- 本轮新发现：13 条（2 important，11 minor）。
- 未进表的提示：
    - 文件过大（按 `wc -l` 物理行数，仅提示不阻断）：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1823 行（本 task 净增约 199 行，已远超实现源码 800 行阈值）；`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 1915 行（净增约 216 行，已远超阈值）；新建 `src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt` 636 行（超过 400 行建议拆分线，路由/账本/序列化可再拆）。
    - 圈复杂度：`OpenApiController.route` 为大 `when` 分发（表驱动、每支转发，按规则排除）；`OpenApiHttpServer.serve` 约 12，属「≥10 建议拆分」，建议把请求解析/鉴权/响应写入拆成独立函数。
    - `POST /v1/vlm-profiles/{id}/probe` 在 HTTP worker 线程上同步执行最长 25 s 的外部调用（`vlm_probe.kt:321-324`），4 个 worker 可被 4 个探测请求占满，期间 `POST /v1/tasks/stop` 也排队；建议移出固定池或单列探测器。
    - `.repo_template/` 写权：`.repo_template/docs/usage.md:22-24` 明确「`.repo_template/skills/` 为 skill 正文、`.agents/skills` 只是软链」，故新建 skill 正文 + `registry.json` 登记属既定架构，不算越界；但 `usage.md` 是模板托管文档，下一次模板同步可能覆盖该行（表由 `skill_registry.py --write` 重生成，重跑即可恢复），建议在交接中注明。`python3 .repo_template/scripts/skill_registry.py` 校验通过。
    - 既有测试零修改（diff 中测试文件全为新增），未发现就地改预期；本轮独立重跑 `:app:testDebugUnitTest`（OpenApi\*/RiskGuardToggle/OpenApiSettingsUi，28 用例）与 `pytest .repo_template/tests -m contract`（408 passed, 1 skipped）均通过，`--rerun-tasks --no-build-cache` 强制重跑同样全绿。
    - `progress.md:36` 记录了真机 adb 序列号与局域网 IP；非密钥但属可避免的设备标识落库，建议后续脱敏。
- 总体判断：鉴权、审计、鉴权失败不读请求体、常量时间比较、Token 与开关的加密快照/口令备份往返、风险拦截双态的七处放行点、`DEV_TEST` 围栏保留均实现正确；但新增 HTTP 面存在两处资源类实现缺陷（日志列表全量读截图导致 OOM、连接无上限无超时导致未认证资源耗尽并可能假监听），本 task 在修复前不可信。
- 系统性 follow-up：无（两项 important 属本 task 实现缺陷，应在本 task 内修复；连接池/日志读取接口的加固不需要另立 task）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`local_agent_store.kt:47-62`、`agent_state.kt:38-41,113-121` 实现加密快照与口令备份往返；`AgentConfig` 默认值 `apiEnabled=false`/`riskGuardEnabled=true`/端口 8765（`agent_config.kt:29-32,102-107`）；设置页开关、Token 生成/复制/重置、端口校验与 `OpenApiServiceHost.sync/stop` 接线在 `AgentSettingsActivity.kt:811-952`；独立重跑 `OpenApiRiskConfigTest`(5)、`OpenApiSettingsUiTest`(5)、`OpenApiServerTest:217-239` 全绿。
- AC-0002：TICK-VALID，re_verified。`open_api_http.kt:162-180` 在任何路由前强制 `Authorization: Bearer`（`MessageDigest.isEqual`），`open_api_controller.kt:93-174` 覆盖任务级/原子级/App 自身/运行日志截图全部端点，原子动作统一走 `StandaloneAgentHost.executeAtomicAction` → `PeripheralActuator`（`standalone_agent_host.kt:460-519`），未新增无障碍手势（manifest 未改）。
- AC-0003：TICK-VALID，re_verified。`ApiExecutionGate` + 宿主 `taskRunning/atomicRunning/executionLock` 双层互斥，`open_api_server_test.kt:250-251,280-292` 断言任务占用时原子 409、只读与 stop 豁免并释放；门闩所有权瑕疵见 f0003（不影响当前可观测互斥），状态码脆弱性见 f0010。
- AC-0004：TICK-VALID，re_verified。`risk_guard.kt:22-34` 保留锁屏底线，`agent_observation_runtime.kt:105-116` 保留 `DEV_TEST` 围栏、关闭后放行，`action_guardrails.kt:104-120`、`observation_indexer.kt:54,81-82`、`observation_models.kt:163-184`、`text_input_router.kt:203,456-470`、`ime_commit_and_readback.kt:119-155`、`prompt_assembler.kt:74-91,181-198` 均已分态；独立重跑 `RiskGuardToggleTest`(8) 全绿。
- AC-0005：TICK-VALID，re_verified。`.agents/skills/omni-bot-api/SKILL.md`（软链至 `.repo_template/skills/omni-bot-api/SKILL.md`）逐条比对路由、方法、参数与 401/409/413/429 语义一致，含「任务级 vs 原子级」决策指南与 curl 示例；`OpenApiSkillContractTest`(2) 通过。
- AC-0006：TICK-VALID，trust_prior。依赖 `progress.md:36` 的魅族 20 + ESP32-S3 真机自述（局域网 401/409/急停、WebView 密码框提交），评审侧无独立可复核产物，无法重放。

coverage = 5 / 6

verdict: FAIL

## Round 2 (2026-12-09T11:52:00+08:00)

- round：2
- reviewed_at：2026-12-09T11:52:00+08:00

reviewed_scope: 8e7cf09338a3ce5b

### Findings

### t0125_code_f0014 - accept 读超时被计为失败，开放 API 空闲约 3 秒后自行停止监听

- 严重度：critical
- 锚点：AC-0001（「开放 API」开启后应持续可访问，仅在开关关闭时停止监听）；可观测行为缺陷：开启后无客户端或轮询间隔超过 3 秒，端口即拒绝连接
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:60`、`:114-139`、`:365`
- 问题：`start()` 给监听 `ServerSocket` 设置 `soTimeout = ACCEPT_TIMEOUT_MS`（1000 ms）。没有新连接时 `accept()` 抛 `SocketTimeoutException`，它是 `IOException` 子类；`acceptLoop` 的 `catch (_: IOException)` 把超时和真实监听故障一并累加 `consecutiveFailures`，连续 3 次（约 3 秒）即 `break`，随后 `markListenerStopped` 置 `running=false`、关闭监听 socket 并把 `boundPort` 归 0。后果：开启「开放 API」后只要 3 秒没有新连接（包括任务正在运行、客户端查询间隔稍长、或暂时没有客户端），服务就永久停止监听；设置页仍显示「已开启，等待无障碍前台服务启动监听」，实际端口已拒绝连接，且不会自动恢复。现有 `OpenApiServerTest` 每个用例启动后立即发请求，`accept failure` 用例只模拟 `SocketException`，因此全绿没有覆盖这条路径。本地 JDK 17 复现：`ServerSocket(0).setSoTimeout(300).accept()` 抛出 `java.net.SocketTimeoutException`。
- 建议：`acceptLoop` 单独捕获 `SocketTimeoutException` 并 `continue`，不增加失败计数；只对真实 `IOException` 计数并保留 `markListenerStopped` 的停止语义。补一条「启动后空闲超过 accept 超时仍能 `/v1/health`」的测试。

### t0125_code_f0015 - 风险拦截开关保存失败无提示，界面静默回弹

- 严重度：minor
- 锚点：行为缺陷（持久化失败时用户看不到失败原因，无法区分「保存失败」与「操作取消」）
- 位置：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:872`、`:890`
- 问题：`applyRiskGuardToggle` 在开启和确认关闭两个分支都直接调用 `saveOpenApiConfig(...)` 并忽略返回值。若本地加密存储保存失败，`currentConfig` 不变，随后 `renderOpenApiSheet()` 会把开关恢复原状，但 `tvOpenApiStatus` 不写任何错误提示；同一文件里 `applyOpenApiToggle`/`saveApiPort`/`confirmRegenerateApiToken` 都处理了失败分支。用户会看到开关自行回弹而不知道风险拦截仍保持开启。
- 建议：两个 `saveOpenApiConfig` 调用都检查返回值，失败时写入 `tvOpenApiStatus`（如「保存风险拦截开关失败，请重试」）并停止后续重绘/摘要刷新。

### 结论

- 前轮 finding 复核：
    - `t0125_code_f0001`：已消除。`runtime_log_store.kt:374-385` 新增 `readTaskMeta`，只读摘要、步骤日志原文与步骤号，不读 JPEG；`open_api_controller.kt:519-527` 改用该接口；`open_api_server_test.kt:439-440` 断言 `readTaskCalls == 0`。
    - `t0125_code_f0002`：原三点已修但不彻底，且引入新回归。`open_api_http.kt:98-111` 改为有界 `ThreadPoolExecutor`（队列满回 503 并计数），`:128` 在 accept 后立即设置客户端读超时，`:118-139` 让 accept 持续失败时停止假监听；但 `:60` 给监听 socket 设置 1 秒超时，空闲超时被 `:119` 当成故障，约 3 秒后自停，见 f0014。
    - `t0125_code_f0003`：已消除。`open_api_controller.kt:326-334` 仅在 `tryAcquire` 成功后释放门闩，失败直接 409；`open_api_server_test.kt` 的 `failed atomic acquire never releases the in flight atomic latch` 通过。
    - `t0125_code_f0004`：仍存在，遗留处置成立。`standalone_agent_host.kt:541` 仍以 `screenshotError == "受保护窗口禁止截图"` 反推 `secure_frame`；`docs/tasks/t0135_open_api_http_hardening_and_audit/task.md:10` 已登记。
    - `t0125_code_f0005`：已消除。`AgentSettingsActivity.kt:811-840` 的 `renderOpenApiSheet` 只回填控件与 `tvRiskGuardState`，不再覆盖 `tvOpenApiStatus`；开关/端口/Token 结果提示在重绘后保留。
    - `t0125_code_f0006`：已消除。`open_api_controller.kt:584-590` 列表与回执只返回 `api_key_configured` 布尔值；请求级用例断言响应不含明文密钥。
    - `t0125_code_f0007`：已消除。`text_input_router.kt:204-208` 不再把 `clear_first` 当作密码框写入豁免；`ime_commit_and_readback.kt:134` 的清空入口同样受 `passwordFieldsAllowed()` 约束；`risk_guard_toggle_test.kt` 双态用例通过。
    - `t0125_code_f0008`：仍存在，遗留处置成立。`text_input_router.kt:460-470` 在密码框放行时仍以「非空」作为 `Matched`；`t0135/task.md:11` 已登记。
    - `t0125_code_f0009`：仍存在，遗留处置成立。`agent_observation_runtime.kt:35-39` 的 `callBannerHint` 仍无条件禁止点击来电横幅；`t0135/task.md:12` 已登记。
    - `t0125_code_f0010`：仍存在，遗留处置成立。`open_api_controller.kt:360` 仍用中文 reason 前缀映射 409；`t0135/task.md:13` 已登记。
    - `t0125_code_f0011`：仍存在，遗留处置成立。未使用的 `VlmProbeOutcome` import、`ApiHttpResponse.base64()`、`StandaloneAgentHost.isAtomicRunning()` 与未解析的 `target` 参数仍在；`t0135/task.md:14` 已登记。
    - `t0125_code_f0012`：仍存在，遗留处置成立。`open_api_controller.kt:152-162` 的 `DELETE /v1/runtime-logs` 与 `POST /v1/runtime-logs/clear` 仍在，且不经互斥锁；`t0135/task.md:15` 已登记。
    - `t0125_code_f0013`：仍存在，遗留处置成立。`open_api_http.kt` 仍默认监听 `0.0.0.0`，`OpenApiEndpoints` 仍不过滤接口类型；`t0135/task.md:16` 已登记。
- 本轮新发现：2 条（1 critical，1 minor）。
- 未进表的提示：
    - 文件过大（按 `wc -l` 物理行数，仅提示不阻断）：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1824 行；`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 1915 行；`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt` 639 行；新建 `src/app/src/main/java/com/aiou/agent/api/open_api_http.kt` 422 行（已超过实现源码建议拆分线）；测试 `src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt` 718 行（超过测试源码 600 行建议线）。
    - 圈复杂度：`OpenApiController.route` 仍是表驱动大 `when`（每支转发，按规则排除）；`OpenApiHttpServer.serve` 约 12，建议把请求解析、鉴权与响应写入拆成独立函数；`acceptLoop` 本轮新增超时分支后约 7，尚可。
    - 测试：独立重跑 `:app:testDebugUnitTest --rerun-tasks` 共 421 用例全绿，但无「空闲超过 accept 超时」用例，故不能证明 f0014；`OpenApiServerTest` 21 个用例均启动后立即请求。
    - `t0135` 处置：`docs/tasks/t0135_open_api_http_hardening_and_audit/` 已逐条登记 code f0004/f0008/f0009/f0010/f0011/f0012/f0013 与 test f0004-f0008，属 draft 形态；作为 minor 承接可接受，但需在 `t0128` 前 promote 为 `todo` 并补完整契约区，否则 f0012 的远程删除端点与 f0013 的暴露面会继续留在可发布代码中。
    - `progress.md:36` 仍记录真机 adb 序列号与局域网 IP；非密钥但属设备标识，建议后续脱敏。
- 总体判断：f0001 与 f0003/f0005/f0006/f0007 四个便宜 minor 已真修；f0002 的三项表面修复到位但引入监听空闲自停回归，开放 API 在正常空闲后不可用，AC-0001 打勾作废，本 task 在修复前不可信。
- 系统性 follow-up：已有 `t0135`（draft）承接剩余 minor；f0014 必须在本 task 内修复，并在修复后重跑真机 `AC-0006`。

### AC 复验方式

- AC-0001：TICK-VOID，re_verified。配置默认值与加密快照、口令备份、设置页开关/Token/端口往返仍由 `agent_config.kt:29-32`、`agent_state.kt:38-41,113-121`、`AgentSettingsActivity.kt:811-955` 支撑，`OpenApiRiskConfigTest`(5) 与 `OpenApiSettingsUiTest`(6) 通过；但 `open_api_http.kt:60` 的监听 socket 超时与 `:119-139` 的失败分支使服务空闲约 3 秒即停止监听，不满足「开启后可访问、仅关闭时停监听」。
- AC-0002：TICK-VALID，re_verified。`open_api_http.kt:265-285` 在任何路由前强制 `Authorization: Bearer`（`MessageDigest.isEqual`），`open_api_controller.kt:93-174` 覆盖任务级/原子级/App 自身/运行日志截图全部端点，原子动作统一走 `StandaloneAgentHost.executeAtomicAction` → `PeripheralActuator`；独立重跑 `OpenApiServerTest` 21 用例通过。运行期可用性缺陷归 f0014（AC-0001 生命周期）。
- AC-0003：TICK-VALID，re_verified。`ApiExecutionGate`（`open_api_controller.kt:18-39`）与宿主 `taskRunning/atomicRunning/executionLock` 双层互斥，`atomic()` 仅在自持门闩时释放；`open_api_server_test.kt` 的任务占用 409、原子并发恰一 200 一 409、只读与 stop 豁免用例通过；409 文案匹配的脆弱性仍是 f0010（已登记 t0135）。
- AC-0004：TICK-VALID，re_verified。`risk_guard.kt` 保留锁屏底线，`agent_observation_runtime.kt:105-116` 保留 `DEV_TEST` 围栏、关闭后放行，`action_guardrails.kt`、`observation_indexer.kt`、`observation_models.kt`、`text_input_router.kt:204-208,456-470`、`ime_commit_and_readback.kt:134-155`、`prompt_assembler.kt` 均已分态；`RiskGuardToggleTest` 9 用例通过，新增的密码框 `clear_first` 拒绝用例覆盖本轮修复。来电横幅提示词分态仍是 f0009（已登记 t0135）。
- AC-0005：TICK-VALID，re_verified。`.agents/skills/omni-bot-api/SKILL.md` 存在且逐条覆盖鉴权、任务级/原子级/App 自身与运行日志截图端点、401/409/413/429 语义及任务级/原子级决策指南；`OpenApiSkillContractTest` 2 用例通过。
- AC-0006：TICK-VALID，trust_prior。依赖 `progress.md:36` 的魅族 20 + ESP32-S3 真机自述（局域网 401/409/急停、WebView 密码框提交），评审侧无法独立复验；该自述早于 Round 1 HTTP 修复，f0014 修复后必须重新实测并在 task 目录留存可复核证据。

coverage = 4 / 6

verdict: FAIL

## Round 3 (2026-12-09T11:06:00+08:00)

- round：3
- reviewed_at：2026-12-09T11:06:00+08:00

reviewed_scope: d49691c5fdd8f7bb

### Findings

### t0125_code_f0016 - accept 连续失败计数不因空闲超时归零，跨期三次瞬时故障即永久停监听

- 严重度：minor
- 锚点：AC-0001（「开放 API」开启后应持续可访问，仅在开关关闭时停止监听）；可观测行为缺陷：三次瞬时 accept 故障即使相隔数小时的空闲期也会累计触发停监听，且无自动恢复
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:116-130`、`:143-165`
- 问题：`consecutiveFailures` 只在 `accept()` 成功时归零（`:119` 的 `.also { consecutiveFailures = 0 }`）。新加的 `SocketTimeoutException` 分支只做 `continue`（`:120-122`），既不计失败**也不归零**。空闲超时恰恰证明监听 socket 仍在正常工作，但计数会跨过任意长的空闲期保留：例如 t0 出现 1 次瞬时 `IOException`（fd 耗尽 `EMFILE`/`ENFILE` 或底层瞬时错误），随后两小时全是正常超时心跳，t2 再来 1 次、t4 再来 1 次，第 3 次即 `break`，`markListenerStopped`（`:154-165`）置 `running=false`、关闭监听并清 `boundPort`。此后只能靠设置页操作或无障碍服务重启触发 `OpenApiServiceHost.sync` 才恢复，期间服务端拒绝连接、设置页退回「已开启，等待无障碍前台服务启动监听」。与 f0014 的修复目标（开启后不应自行停服）属同一类可用性缺陷，只是触发概率更低。
- 建议：在 `SocketTimeoutException` 分支把 `consecutiveFailures = 0`（超时即证明监听可用），只对真正连续的 `IOException` 累计；或改为时间窗判定（如同 10 s 内连续失败）。

### 结论

- 前轮 finding 复核（以当前 worktree 与 `git diff 372739cbb4e5707527e6217b3d8057270693c4ac` 为准）：
    - `t0125_code_f0001`：已消除。`runtime_log_store.kt:374-385` 的 `readTaskMeta` 只读摘要、`steps.jsonl` 与步骤号，不读 JPEG；`open_api_controller.kt:519-527` 的列表/详情改走该接口；`open_api_server_test.kt:430-443` 断言 `readTaskCalls == 0`。
    - `t0125_code_f0002`：已消除。`open_api_http.kt:98-113` 有界 `ThreadPoolExecutor`（`ArrayBlockingQueue(8)` / `SynchronousQueue` + `AbortPolicy`），`:133-140` 队列满回 `503` 并累加 `rejectedConnections`；`:131-132` 在 accept 后立即设客户端读超时；`:123-130,142-165` 真实 accept 故障持续 3 次即置 `running=false` 并关监听。三点均在，且新增两个方向相反的用例（过载 503、accept 失败停监听）。
    - `t0125_code_f0003`：已消除。`open_api_controller.kt:326-343` 仅在 `tryAcquire` 成功后 `release`，失败分支直接 409；`open_api_server_test.kt:621-643` 的 `failed atomic acquire never releases the in flight atomic latch` 通过。
    - `t0125_code_f0014`：已消除（本轮重点）。`open_api_http.kt:11` 引入 `SocketTimeoutException`，`:120-122` 单列该分支 `continue`，不再进入失败计数与 `MAX_ACCEPT_FAILURES_BEFORE_STOP` 路径；`open_api_server_test.kt:670-677` 的 `idle listener survives repeated accept timeouts and keeps serving` 在真实 loopback socket 上空闲 3.2 s（超过 3 次 1 s accept 超时）后仍断言 `isRunning()`、`/v1/health` 200 与 `boundPort > 0`，旧实现会在约 3 s 后自停故该用例必红；`open_api_server_test.kt:679-699` 的 `accept failure stops advertising a running listener` 用抛 `SocketException` 的 `ServerSocket` 替身守住反向语义（仍须停监听且 `boundPort == 0`）。两用例独立重跑均通过。
    - `t0125_code_f0004`：仍存在，遗留处置成立。`standalone_agent_host.kt:541`、`:549` 仍以 `screenshotError == "受保护窗口禁止截图"` 反推 `secure_frame`；`t0135/task.md:10` 已登记。
    - `t0125_code_f0008`：仍存在，遗留处置成立。`text_input_router.kt:456-470` 密码框放行时仍把「非空」当 `Matched`；`t0135/task.md:11` 已登记。
    - `t0125_code_f0009`：仍存在，遗留处置成立。`agent_observation_runtime.kt:35-39` 的 `callBannerHint` 仍无条件禁止点击来电横幅；`t0135/task.md:12` 已登记。
    - `t0125_code_f0010`：仍存在，遗留处置成立。`open_api_controller.kt:360` 仍用中文 `reason` 前缀映射 `409`；`t0135/task.md:13` 已登记。
    - `t0125_code_f0011`：仍存在，遗留处置成立。`open_api_controller.kt:10` 的 `VlmProbeOutcome` 未使用、`open_api_models.kt:54` 的 `base64()` 仍无调用方、`standalone_agent_host.kt:137` 的 `isAtomicRunning()` 仍零引用、`open_api_controller.kt:398` 仍读取未解析的 `target`；`t0135/task.md:14` 已登记。
    - `t0125_code_f0012`：仍存在，遗留处置成立。`open_api_controller.kt:152-162` 的 `DELETE /v1/runtime-logs` 与 `POST /v1/runtime-logs/clear` 仍在且不经互斥锁；`t0135/task.md:15` 已登记。
    - `t0125_code_f0013`：仍存在，遗留处置成立。`open_api_http.kt:54` 默认 `bindAddress = "0.0.0.0"`，`open_api_endpoints.kt` 仍不过滤接口类型；`t0135/task.md:16` 已登记。
    - `t0125_code_f0015`：仍存在，遗留处置成立。`AgentSettingsActivity.kt:872`、`:890` 两处 `saveOpenApiConfig(...)` 返回值仍被忽略，保存失败时界面静默回弹；`t0135/task.md:17` 已登记。
- 本轮新发现：1 条（1 minor：accept 失败计数不因空闲超时归零）。
- 未进表的提示：
    - 文件过大（`wc -l`，仅提示不阻断）：`ui/AgentSettingsActivity.kt` 1824 行、`agent/standalone_agent_host.kt` 1915 行、`api/open_api_controller.kt` 639 行均超实现源码 800 行 important 线；`api/open_api_http.kt` 426 行（本轮净增 4 行，仍略超 400 行建议线）；测试 `api/open_api_server_test.kt` 727 行（超测试源码 600 行建议线）。
    - 圈复杂度：`OpenApiController.route` 为大 `when` 表驱动分发（每支仅转发，按规则排除）；`OpenApiHttpServer.serve` 约 12、`acceptLoop` 约 8，均属「建议拆分」量级，不阻断。
    - 验证记录：独立重跑 `:app:testDebugUnitTest --tests "com.aiou.agent.api.*" --tests "com.aiou.agent.agent.RiskGuardToggleTest" --tests "com.aiou.agent.agent.OpenApiRiskConfigTest" --tests "com.aiou.agent.ui.OpenApiSettingsUiTest" --rerun-tasks` → 44 用例全绿（含新增 idle 3.218 s、accept failure 0.231 s）；全量 `:app:testDebugUnitTest` 结果 422 用例 0 失败。需要说明：首次对全量套件强制 `--rerun-tasks` 时出现 2 个 `OmniVisualAndEndToEndTest` 的 `NoClassDefFoundError: ...$FakeTtsProbe`，单独重跑该类与正常全量跑均绿，且该类与 `MainActivity.ttsProbeFactory` 都不在 diff 内，判定为强制重编译后 Robolectric sandbox 的类加载噪声，与本 task 交付无关；建议门禁留干净构建结果。
    - 测试层（交 test 复核，仅提示）：`idle listener survives...` 用固定 3.2 s 等待 3 次 1 s 超时，余量约 200 ms；机器极慢时旧实现可能侥幸未累计到 3 次而假绿，可改为断言内部失败计数或注入更短 accept 超时。
    - 可用性观察（不单列 finding）：3 次真实 accept 失败（100 ms 退避）即停监听且无自动重试，恢复依赖 `OpenApiServiceHost.sync`；f0016 只覆盖计数归零一面，自动重连策略可并入 `t0135`。
    - `t0135` 处置：`task.py list` 确认 `t0135` 仍为 `draft`，`task.md` 已逐条登记 code f0004/f0008/f0009/f0010/f0011/f0012/f0013/f0015 与 test f0004-f0008，但尚无契约区/AC。作为 minor 承接可接受；必须在 `t0128` 前 promote 为 `todo` 并补完整契约区，否则 f0012 的远程清空端点与 f0013 的 `0.0.0.0` 暴露面会随可发布代码进入下游。
    - `progress.md:36` 仍记录真机 adb 序列号与局域网 IP；非密钥但属可避免的设备标识，建议脱敏。
- 总体判断：f0014 已真修并有正反两个用例；AC-0001 打勾恢复成立；剩余未解决项全部是已登记 `t0135` 的 minor，本轮无 critical/important。
- 系统性 follow-up：已有 `t0135`（draft）承接全部剩余 minor，需在 `t0128` 前 promote；f0016 建议并入 `t0135`，或在本 task 一行修复（超时分支归零失败计数）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`agent_config.kt:29-32` 默认 `apiEnabled=false`/`riskGuardEnabled=true`/端口 8765；`agent_state.kt:38-41,113-121` 加密快照与口令备份字段齐全（`LocalAgentStore.exportBackup` 封装同一份 `state.encode()`）；`AgentSettingsActivity.kt:811-953` 开关、端口、Token 查看/复制/重新生成与 `OpenApiServiceHost.sync/stop` 接线，`:827-833` 展示端点；`standalone_open_api_runtime.kt:183-208` 关闭即 `stop()`；`open_api_http.kt:120-122` 空闲不再停监听；独立重跑 `OpenApiRiskConfigTest`(5)、`OpenApiSettingsUiTest`(6)、`OpenApiServerTest` 生命周期用例全绿。
- AC-0002：TICK-VALID，re_verified。`open_api_http.kt:269-284` 任何路由前强制 `Authorization: Bearer` 并 `MessageDigest.isEqual` 比较，缺失/错误/空 Token 均 401；`open_api_controller.kt:93-174` 覆盖任务级、原子级（tap/long_press/swipe/type/key/launch/back/home）、App 自身、多模型与运行日志/截图端点；原子动作统一经 `runtime.execute` → `StandaloneAgentHost.executeAtomicAction` → `PeripheralActuator`，manifest 无 `canPerformGestures` 改动；独立重跑 `OpenApiServerTest` 全量通过。运行期可用性归 AC-0001。
- AC-0003：TICK-VALID，re_verified。`open_api_controller.kt:18-39` 的 `ApiExecutionGate` 与宿主 `taskRunning/atomicRunning/executionLock` 双层互斥；`:184-223` 任务占用、`:323-343` 原子占用；只读与 `stopAll`（`:292-311`）豁免并 `forceRelease`；`open_api_server_test.kt` 的「任务占用 409」「原子占用并发恰一 200/409」「只读与 stop 豁免」用例通过。409 文案匹配脆弱性仍是 f0010（已登记 t0135）。
- AC-0004：TICK-VALID，re_verified。逐点核对 diff：`risk_guard.kt:22-34` 关闭后放行一切但 `locked` 仍优先（锁屏底线）；`action_guardrails.kt:101-120` `enforceRiskZones` 分态；`observation_indexer.kt:78-132` `allowPasswordTargets` 分态；`text_input_router.kt:200-210,454-470` 与 `ime_commit_and_readback.kt:131-155` 按 `passwordFieldsAllowed()` 放行清空/写入/回读；`prompt_assembler.kt:71-91,178-198` 提示词分态；`DEV_TEST` 包名围栏独立于该开关（`agent_observation_runtime.kt:105-116`）；`RiskGuardToggleTest`(9) 双态用例全绿。
- AC-0005：TICK-VALID，re_verified。`.agents/skills/omni-bot-api/SKILL.md`（软链 `.repo_template/skills/omni-bot-api/SKILL.md`，237 行）含前置条件、鉴权头（:26）、`409` 互斥与退避（:33-37）、任务级（:39-99）、原子级（:101-165）、App 自身/模型/运行日志截图（:188-204）、任务级 vs 原子级决策；`GET /v1/vlm-profiles` 只回 `api_key_configured` 与实现一致；`OpenApiSkillContractTest`(2) 通过。
- AC-0006：TICK-VALID，trust_prior。依赖 `progress.md:36`（魅族 20 + ESP32-S3，`192.168.31.78:8765` 上 401/409/急停、WebView 密码框提交）与收尾报告的黑盒叙述，评审侧无 curl 响应/任务 JSON/adb 记录可重放；该自述产生于本轮 HTTP 修复之前，建议合并前补一次修复后真机重放并留脱敏证据（对应 `t0135` test f0008）。

coverage = 5 / 6

verdict: PASS
