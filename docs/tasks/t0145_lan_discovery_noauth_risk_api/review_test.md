# Task review t0145（reviewer_focus: 测试）

- task：`t0145_lan_discovery_noauth_risk_api`
- spec：`docs/tasks/t0145_lan_discovery_noauth_risk_api/task.md`
- diff_anchor：`464c3e63692008c32086777e5e9c2c21f22e73e1`
- target：`git diff 464c3e63692008c32086777e5e9c2c21f22e73e1`
- round：1
- reviewed_at：2026-12-10T07:09:15+08:00

reviewed_scope: 94b88f44c4dd6589

## 复跑结果

- `pytest tests/unit -q`：459 passed，0 failed。
- 指定 9 个 JVM 测试类：97 tests / 0 failures / 0 errors / 0 skipped。
    - `OpenApiServerTest` 33，`ReadinessCheckupTest` 23，`OpenApiSettingsUiTest` 11，`OpenApiRiskConfigTest` 7，`BoardPairingTest` 7，`AtomicGuardPolicyTest` 6，`LanDiscoveryTest` 5，`AtomicGuardWiringTest` 3，`OpenApiSkillContractTest` 2。
- `git status` 无 reviewer 看不到的未跟踪交付文件。

## Findings

### t0145_test_f0001 - 设备身份快照/备份往返断言空洞，恒真通过

- 严重度：important
- 锚点：行为缺陷（spec 范围「`device_id` 首次生成后随加密快照与备份往返」实际无覆盖）+ 危险模式「恒真断言」
- 位置：`src/app/src/test/java/com/aiou/agent/agent/open_api_risk_config_test.kt:51,62,63`、`src/app/src/test/java/com/aiou/agent/ui/open_api_settings_ui_test.kt:250`
- 问题：这两个用例构造的 `AgentConfig` 都没有设置 `deviceId` / `deviceName`（默认 `""`），快照与备份两条链路拿到的两侧都是空串：
    - `open_api_risk_config_test.kt:51` `assertEquals(saved.deviceId, LocalAgentStore(context, secrets).loadConfig().deviceId)` → `"" == ""`；
    - `open_api_risk_config_test.kt:62-63` `assertEquals(saved.deviceId, restored.deviceId)` / `assertEquals(saved.deviceName, restored.deviceName)` → 均为空串比较；同用例中唯一有值的身份字段是 `deviceGroup = "B-02"`（第 64 行）。
    - `open_api_settings_ui_test.kt:250` `assertEquals(config.deviceId, restored.deviceId)` 同为 `"" == ""`（该行替换掉原 `assertNotEquals("", restored.apiToken)`，替换后不再有任何有效断言）。
    - 结果：把 `AgentState` 编码里的 `device_id` / `device_name` 字段整段删掉，这些断言仍全绿；真实设备上已生成的 `device_id`（evidence 第 9/23 行为 `1b538e...`）经备份恢复后是否保持不变无自动化证据。
- 建议：在用例中显式给 `deviceId` / `deviceName` 赋非空值（或先 `store.deviceConfig()` 物化再导出），断言 export→restore 后 id/name 与原物化值一致；不要在空串上做相等比较。

### t0145_test_f0002 - 候选列表回退用例的断言可无条件命中，且分支与用例名矛盾

- 严重度：important
- 锚点：危险模式「弱化断言 / 存在即通过」；用例名声明行为与断言不符
- 位置：`src/app/src/test/java/com/aiou/agent/ui/open_api_settings_ui_test.kt:118-130`（`candidate fallback reports no device when bluetooth is unavailable`）
- 问题：`offerBoardCandidates()` 同步先把 `tvComputerControlStatus` 置为 `"正在扫描附近的 AI Fei 设备…"`（`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1003`），随后断言：
    `status.contains("AI Fei") || status.contains("未发现") || status.contains("扫描")`
    - 即使 `boardScanner.scan` 回调从未触发，"扫描" 分支也命中初始提示文本；
    - "AI Fei" 分支与用例名「reports no device」相反（真扫到设备也通过），空结果文案本身也含 "AI Fei"（`AgentSettingsActivity.kt:1007`）；
    - 因此该断言无法区分「扫描完成且无设备」「回调丢失」「扫到了设备」三种状态。
- 建议：删掉 "AI Fei" 分支，只断言空结果精确文案「未发现 AI Fei 设备：…」；或引入 scanner seam 返回空列表/非空列表两组用例，分别精确断言「未发现」与候选弹窗内容。

### t0145_test_f0003 - 原全对象快照相等断言被替换为局部字段断言，静默丢失覆盖

- 严重度：minor
- 锚点：改测方向复核（削弱既有断言，无归因说明）
- 位置：`src/app/src/test/java/com/aiou/agent/agent/open_api_risk_config_test.kt:49-51`
- 问题：diff 删除了 `assertEquals(config, LocalAgentStore(context, secrets).loadConfig())`，改为仅比较 `apiToken` 与 `deviceId`。该用例当前不触发设备身份惰性补齐，旧断言在现实现下依然成立；替换后 `vlmModel`、`hidToken`、`scopeMode`、`captureMaxShortSide` 等字段的快照往返不再由本用例保证，属无说明弱化。
- 建议：恢复全对象相等断言；若确需排除惰性补齐字段，写成 `assertEquals(config, saved.copy(deviceId = config.deviceId, deviceName = config.deviceName))` 并在注释说明。

### t0145_test_f0004 - 空快照 fail-closed 矩阵漏掉 `TapElement`，枚举覆盖靠抽样

- 严重度：minor
- 锚点：AC-0004(2) 覆盖广度
- 位置：`src/app/src/test/java/com/aiou/agent/agent/atomic_guard_policy_test.kt:14-30`
- 问题：`RiskGuard.isEffectfulAction` 认定 8 个效应动作（`Tap/TapElement/LongPress/Swipe/Type/Key/Launch/Back`），空快照 fail-closed 用例只列了 7 个，缺 `AgentAction.TapElement`（第 3 条单测只验证它是效应动作，未验证策略在空快照下对它返回 `SNAPSHOT_UNAVAILABLE`）。实现里的 `else -> false` 兜底加上抽样矩阵，意味着以后新增效应动作时漏列不会被测试发现。
- 建议：把 `AgentAction.TapElement` 补进空快照矩阵；更彻底的做法是用显式动作全集列表参数化断言「效应动作集合 == 期望集合」，让新增动作必须显式归类。

### t0145_test_f0005 - mDNS 生产接线（开启注册 / PATCH 刷新 / 关闭注销）无自动化测试

- 严重度：minor
- 锚点：AC-0002「经 `PATCH /v1/device` … 触发 mDNS 重注册；关闭监听后注销」的验证层
- 位置：`src/app/src/test/java/com/aiou/agent/api/lan_discovery_test.kt`（只测 `LanDiscoveryTxt` / `LanDiscoveryPublisher`）；`OpenApiServiceHost.startDiscovery/refreshDiscovery/stopDiscovery` 在 `src/app/src/test` 中零引用
- 问题：改名重注册、关闭注销只验证了 publisher 纯函数收到新 identity 后的行为；生产侧 `StandaloneOpenApiRuntime.saveDeviceIdentity` 是否真的调用 `refreshDiscovery`、`OpenApiServiceHost.stop` 是否真的注销、`sync` 是否在空 Token 下启动监听，均无 JVM 测试。删掉 `saveDeviceIdentity` 里的 `OpenApiServiceHost.refreshDiscovery(store)` 后全部测试仍绿。`evidence/device_verification.md` 第 2/3 节的真机探针输出补偿了行为证据，因此不按阻断处理；但 `可测试性声明` 的「其余 AC 均通过 JVM 单测自动验证」对这条接线不成立。
- 建议：为 `OpenApiServiceHost.discoveryIdentity(store)` 与 `refreshDiscovery` 补 JVM 用例（registry 可注入 seam），至少断言「开启且 name 变化 → 产生一次新 register」「关闭 → unregister」。

### t0145_test_f0006 - AC-0003 的「支付类动作放行」与「改回 true 后 GET 回读」未覆盖

- 严重度：minor
- 锚点：AC-0003
- 位置：`src/app/src/test/java/com/aiou/agent/agent/atomic_guard_policy_test.kt:63-74`、`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:396-434`
- 问题：risk 关闭的放行用例只覆盖 `passwordField` / `secureFrame` / `allowedPackage=false`，未覆盖 AC 明写的「支付类原子动作放行」（如 `suspiciousText="确认支付"`）；HTTP 用例改回 `true` 后只断言 `runtime.saved`，未再 `GET /v1/settings` 回读。两者均属可补 case，现有断言未失真。
- 建议：补一条支付标签 + `riskGuardEnabled=false` 的放行断言；re-enable 后追加 GET 回读断言 `true`。

### t0145_test_f0007 - 电脑控制就绪用例的「空 hidToken / 零 VLM」断言不作用于被测判定

- 严重度：minor
- 锚点：AC-0005 首句
- 位置：`src/app/src/test/java/com/aiou/agent/ui/ReadinessCheckupTest.kt:966-977`
- 问题：`ComputerControlReadiness.isReady/blocker` 不接受配置参数，`emptyConfig.hidToken.isBlank()` / `emptyConfig.vlmProfiles.isEmpty()` 只是构造默认值的恒真断言，无法证明「空口令/零 VLM 不阻断」；判定对象本身与被删的 `hidTokenConfigured` 输入没有数据联系。UI 侧「就绪」文案分支（`AgentSettingsActivity.kt:924`）也没有用例覆盖，只有「未开启」分支。
- 建议：在设置页用例中预置真实 store（`hidToken=""`、零 VLM、外设已连、无障碍就绪），操作后断言 `tvComputerControlReadiness` 显示「就绪」；这样重新引入配置门禁时能被拦住。

## 结论

- 前轮 finding 复核：Round 1，无前轮。
- 改测方向复核：未发现把断言预期改成当前实现输出的「迁就实现」改测。但发现两处断言弱化/空洞化：原全对象快照相等断言被局部字段断言替换（f0003），原 `assertNotEquals("", restored.apiToken)` 被空洞的 `deviceId` 相等断言替换（f0001）。
- 既有测试删除/修改复核（逐条，按 diff）：
    - `open_api_risk_config_test.kt`：删除 `api token generator produces high entropy url safe tokens`（`ApiTokenGenerator` 类随规格删除，合法）；`enabled api requires strong token` 的两条 Token 断言删除、保留端口断言（规格改为零鉴权，合法）；`missing token` 语义改为「开启不再需要 Token」（合法）。
    - `open_api_server_test.kt`：删除 `missing and wrong tokens are rejected…`、`token rotation invalidates the old token at request level`、`token rotation through the server manager rebuild…` 三组的 401/Token 断言（Token 鉴权已删除，合法）；`server manager rebinds on port change and keeps zero auth` 保留了服务端重建断言；`assertFalse(audit.contains(token))` 因凭据不复存在删除，保留「审计不含请求体」断言（合法）；`assertEquals(config, loadConfig())` 的删除见 f0003（不算合法，列入 finding）。
    - `open_api_settings_ui_test.kt`：删除 Token 生成 43 位、复制剪贴板、轮换弹窗三组断言（Token 入口按规格移除，合法）；`assertNotEquals("", restored.apiToken)` 删除后替换为空洞断言，见 f0001。
    - `ReadinessCheckupTest.kt`：删除 `hidTokenConfigured = true` 夹具字段（生产 `ReadinessInput` 字段已删除，合法）；无该分支的断言被删。
    - `open_api_skill_contract_test.kt`：契约片段由 Bearer/401 改为零鉴权/`_aiou._tcp`/`/v1/device`，并新增「不得出现 Bearer Token 前置要求」反向断言（规格驱动的契约更新，合法）。
- 本轮新发现：7 条（important 2、minor 5）。
- 未进表的提示：
    - `AtomicGuardPolicy.evaluate` 在 `riskGuardEnabled=true` 且锁屏时走 `RiskGuard.reason`，连 `Wait`/`ReadScreen` 也会被拦；`riskGuardEnabled=false` 分支只拦效应动作。新测试只固化了后者（`risk guard off allows …` 断言 `Wait` 放行），该不对称行为未固化，建议 code review 确认语义。
    - `BoardCandidates.isCandidate` 注释称「或完整前缀」，实现与测试对 `"AI Fei"` 返回 `false`（`board_pairing_test.kt:83`），注释与实现不一致，属代码维度。
    - AC-0006 未勾选与 `evidence/device_verification.md` 第 6 节一致：扫码/选板免口令绑板因板插在 Mac 上 BLE 广播被抑制未完成，未虚构实测值，记录诚实；但按机器门禁未勾选 AC 记 `TICK-VOID`。
- 总体判断：AC-0001~AC-0005 有可信自动化覆盖且复跑全绿，但存在 2 条 important 测试可信问题（空洞身份往返断言、可无条件命中的回退断言），且 AC-0006 未完成，故 FAIL。
- 系统性 follow-up：未发现跨 task 的测试基础设施缺口需另立 tid；AC-0006 真机验证属本 task 未完成项，不另立。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`OpenApiServerTest.zero auth request matrix serves headerless and arbitrary authorization headers` 覆盖无头/Bearer/垃圾/空 Authorization 四种变体 × health/observation/settings/动作，断言 200 且显式断言不出现 401；`disabled manager never listens and enabling binds then frees the port` 覆盖关闭后端口拒绝连接。
- AC-0002：TICK-VALID，re_verified。`LanDiscoveryTest` 断言 `_aiou._tcp`、实例名= device_name、TXT 含 device_id/port/edition/link/peripheral 三态、改名/链路变化重注册、stop 注销；`OpenApiServerTest.device patch updates name and group and rejects invalid input` 覆盖改名/分组落盘与校验，`OpenApiSettingsUiTest` 用真实 store 验证改名持久化；生产接线无 JVM 测试（f0005），由 `evidence/device_verification.md` 第 2/3 节真机 mDNS 探针补偿。
- AC-0003：TICK-VALID，re_verified。`OpenApiServerTest.risk guard setting reads back and audits old to new values` 断言 PATCH false → GET false、再改 true、`"no"` → 400 且原值不变、审计含 old/new 与 `api:127.0.0.1`；`AtomicGuardPolicyTest.risk guard off allows actions on unlocked ordinary apps` 断言密码框/受保护帧放行，`risk guard on still blocks …` 断言改回 true 后恢复拦截。
- AC-0004：TICK-VALID，re_verified。`AtomicGuardPolicyTest` 覆盖 risk off + 锁屏下 Tap/Type 硬拒绝、null 快照效应动作 fail-closed；`AtomicGuardWiringTest` 经生产入口 `StandaloneAgentHost.executeAtomicAction` 断言 Tap/Type 返回 `RISK_BLOCKED`；`OpenApiServerTest.emergency stop bypasses exhausted inbound rate limit` 在限流耗尽（health 429）下断言 `/v1/tasks/stop` 200 + `stopped=true` + stop 被调用，`/v1/tasks/api-1/stop` 未被 429 拦（返回 404）。
- AC-0005：TICK-VALID，re_verified。`ReadinessCheckupTest.computer control readiness needs only accessibility and connected peripheral` 断言就绪与两种阻断原因；`BoardPairingTest` 覆盖大小写/分隔符/无分隔 MAC、`aiou://` 参数与非法串拒绝、RSSI 降序 + 同 MAC 取最强 + 仅 `AI Fei` 前缀过滤，并覆盖已绑定直连与 `createBond` 后自动建连。首句「空 hidToken/零 VLM」证据偏弱（f0007），但判定函数本身已与配置解耦且就绪分支有断言。
- AC-0006：TICK-VOID，trust_prior。`[deploy]` 真机项未打勾，依赖真机相机/蓝牙配对弹窗与同网 mDNS 联调；`evidence/device_verification.md` 第 6 节如实记录扫码/选板绑板未完成，仅有零鉴权/关闭监听/mDNS/改名等真机输出，不能覆盖该 AC 全链路。

coverage = 5 / 6

verdict: FAIL

## Round 2 (2026-12-10T07:36:31+08:00)

- round：2
- reviewed_at：2026-12-10T07:36:31+08:00

reviewed_scope: a10cd515e8c5ad35

### 复跑结果

- `pytest tests/unit -q`：459 passed，0 failed（174.07s）。
- 指定 9 个 JVM 测试类：103 tests / 0 failures / 0 errors / 0 skipped。
    - `OpenApiServerTest` 33，`ReadinessCheckupTest` 23，`OpenApiSettingsUiTest` 12，`LanDiscoveryTest` 9，`BoardPairingTest` 7，`OpenApiRiskConfigTest` 7，`AtomicGuardPolicyTest` 7，`AtomicGuardWiringTest` 3，`OpenApiSkillContractTest` 2。
- `git status --short` 除本轮追加的本报告外全部为 staged 交付改动，无 reviewer 看不到的未跟踪交付文件。

### Findings

#### t0145_test_f0008 - 就绪文案断言恒真：三个分支都含「就绪」，无法区分就绪与待处理

- 严重度：important
- 锚点：危险模式「存在即通过 / 弱化断言」；AC-0005「空 `hidToken` 与零 VLM 配置下外设已连且无障碍就绪时电脑控制判定为就绪」的界面证据失效
- 位置：`src/app/src/test/java/com/aiou/agent/ui/open_api_settings_ui_test.kt:293`（用例 `computer control readiness shows ready with empty token zero vlm and connected peripheral`）
- 问题：被测文案三个分支都带同一前缀「电脑控制就绪判定：」：
    - `src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:947`「电脑控制就绪判定：未开启」
    - `src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:948`「电脑控制就绪判定：就绪（…）」
    - `src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:949`「电脑控制就绪判定：待处理 · $blocker」
        断言 `text.contains("就绪")` 在前缀「就绪判定」上即可命中，因此无障碍绑定或外设连接接线回退、界面落到「待处理 · 外设未连接」时该用例仍绿。它正是 Round 1 f0007 要补的「UI 就绪分支」，补上后未真正验证分支，属以恒真形式覆盖。
- 建议：改为精确断言就绪分支，例如 `assertTrue(text.contains("：就绪（"))` 并追加 `assertFalse(text.contains("待处理"))`；或断言完整前缀之后的文案段。

#### t0145_test_f0009 - `OpenApiServiceHost.sync` 的开启/关闭 → mDNS 启停接线仍无 JVM 用例

- 严重度：minor
- 锚点：AC-0002「开启期间注册 `_aiou._tcp`」「关闭监听后注销广播」的生产接线（Round 1 f0005 残留）
- 位置：`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:267`；`src/app/src/test/java/com/aiou/agent/api/lan_discovery_test.kt:245-265`
- 问题：新增的接线用例手工 `controller.start(app, store)` 后直接调 `runtime.saveDeviceIdentity` 与 `OpenApiServiceHost.stop()`，从未调用 `OpenApiServiceHost.sync(...)`。把 `sync` 末尾的 `if (running) startDiscovery(context, store) else stopDiscovery()` 整行删除，9 个 `LanDiscoveryTest` 仍全绿：开关开启触发注册、开关关闭触发注销这两段生产接线没有 JVM 证据（真机 `device_verification.md` 第 7 节补偿了行为证据，故不阻断）。
- 建议：为 `sync` 增加可注入的监听状态 seam，或用 fake manager 驱动 `sync`，断言「apiEnabled=true → register 一次」「apiEnabled=false → unregister 一次」。

### 前轮 finding 复核

- f0001：已消除。`open_api_risk_config_test.kt:41-53` 显式赋非空 `deviceId`/`deviceName` 后断言 `assertEquals(config, saved)`；`open_api_risk_config_test.kt:61-68` 备份恢复到新建 `LocalAgentStore(context, InMemorySecretStore())` 再读回；`open_api_settings_ui_test.kt:242-260` 先 `store.deviceConfig()` 物化身份，再恢复到新建 store。核实 store 状态存于 `SecretStore` 而非共享 `SharedPreferences`，新实例 + 新 secret store 是真实 export→restore，不再是同一存储回读。删掉 `device_id`/`device_name` 编码字段这两处断言会失败。
- f0002：已消除。`open_api_settings_ui_test.kt:127-135` 断言 `status.startsWith("未发现 AI Fei 设备：")` 且显式 `assertFalse(status.contains("正在扫描"))`；用例名「reports no device when bluetooth is unavailable」与空结果分支一致，初始提示不再能兜底命中。
- f0003：已消除。`open_api_risk_config_test.kt:53` 恢复 `assertEquals(config, saved)` 全对象相等，且 config 的身份字段非空，不再是局部字段比较。
- f0004：已消除。空快照矩阵补入 `AgentAction.TapElement`（`atomic_guard_policy_test.kt:17`）；生产 `isEffectfulAction` 为 fail-safe 白名单（`risk_guard.kt:65-75`，未列出即 `else -> true`）；新增 `every agent action subclass is explicitly classified`（`atomic_guard_policy_test.kt:125-137`）用 `AgentAction::class.java.declaredClasses` 做集合相等，编译产物中 `AgentAction` 的 15 个嵌套子类与两集合完全对应，新增嵌套子类会立即失败。
- f0005：主要部分已消除，残留 f0009。新增 `DiscoveryController` 生命周期用例（`lan_discovery_test.kt:209-243`：开启注册 / 改名重注册 / stop 注销 / 停止后迟到 refresh 与状态发射不重注册）与生产接线用例（`lan_discovery_test.kt:245-265`：`runtime.saveDeviceIdentity` → 广播重注册、`OpenApiServiceHost.stop` → unregister），并有 NSD 失败上报 + 单次重试用例（`lan_discovery_test.kt:190-207`）。未覆盖 `sync` 的 start/stop 分支，见 f0009。
- f0006：已消除。`atomic_guard_policy_test.kt:78-84` 补 `suspiciousText = "确认支付"` + `riskGuardEnabled=false` 放行；`open_api_server_test.kt:401-433` 改回 true 后追加 `GET /v1/settings` 回读 `true`。
- f0007：部分消除。`ReadinessCheckupTest.kt:967-975` 直接断言 `ComputerControlReadiness.isReady/blocker`（有效）；但设置页「就绪」分支断言恒真，见 f0008。

### 改测方向复核

本轮修复整体是恢复/加强既有断言（f0001 全对象相等、f0003 全对象相等），未发现把预期改成当前实现输出的「迁就实现」改测。新增的 f0007 UI 用例以「前缀恒真」形式落地，属弱化断言（f0008），不是规格驱动的合法改测。

### 本轮新发现

2 条（important 1、minor 1）。

### 未进表的提示

- f0004 的全集对账用 `declaredClasses`，只能看见 `AgentAction` 内部嵌套子类；若未来把新动作写成同包顶层 `sealed` 子类，集合相等不会发现。可改用 Kotlin 反射 `AgentAction::class.sealedSubclasses` 或同时断言编译产物中的全部直接子类。
- `open_api_settings_ui_test.kt:76-77`（端点「已开启」/「监听」二选一）与 `:102-103`（状态「广播已刷新」/「已保存」二选一）仍是析取式弱断言，均为成功文案、非本轮引入；可顺手收敛为精确文案。
- AC-0006 未勾选与 `evidence/device_verification.md` 第 6 节一致：扫码/选板免口令绑板因板插在 Mac 上 BLE 广播被抑制未完成，未虚构实测值；target-MAC 主机侧连接路径仍只有 JVM seam 测试。按机器门禁记 `TICK-VOID`。
- 既有 Token 相关测试删除（`open_api_server_test`、`open_api_settings_ui_test`、`open_api_risk_config_test` 的 401/复制/轮换）与规格「移除 Token 入口」一致，复核后仍判合法删除，未发现新增的覆盖删除。

### 结论

- 前轮 finding 复核：f0001、f0002、f0003、f0004、f0006 已消除；f0005 主要消除但残留 `sync` 接线（f0009）；f0007 判定层已修、UI 分支断言仍恒真（f0008）。
- 改测方向复核：无「迁就实现」改测；f0007 修复引入一处弱化断言（f0008）。
- 本轮新发现：2 条。
- 总体判断：复跑全绿且多数前轮问题已真修，但仍有一条 important 弱化断言（就绪文案恒真）和 AC-0006 未完成，FAIL。
- 系统性 follow-up：无新增跨 task 缺口建议；AC-0006 属本 task 未完成项。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`OpenApiServerTest.zero auth request matrix serves headerless and arbitrary authorization headers` 覆盖 4 种 Authorization 变体 × health/observation/settings/动作均 200 且显式排除 401；`disabled manager never listens and enabling binds then frees the port` 断言关闭后端口拒绝连接、再开启恢复。33 tests 全绿。
- AC-0002：TICK-VALID，re_verified。`LanDiscoveryTest` 9 例覆盖 `_aiou._tcp`、实例名= `device_name`、TXT 五字段与三态 link/peripheral、改名/链路重注册去重、stop 注销、控制器生命周期、生产 `saveDeviceIdentity`→重注册→stop 注销、NSD 失败上报+单次重试；`OpenApiServerTest.device patch updates name and group and rejects invalid input` 覆盖 PATCH 落盘与校验。`sync` 启停接线残留见 f0009。
- AC-0003：TICK-VALID，re_verified。`OpenApiServerTest.risk guard setting reads back and audits old to new values` 断言 false→GET false、改回 true→GET true、非布尔 400 且原值不变、审计含两组 old/new 与 `api:127.0.0.1`；`AtomicGuardPolicyTest` 的 `suspiciousText="确认支付"` 用例断言 risk off 时支付类放行、risk on 时密码框/受保护帧/来电仍拦。
- AC-0004：TICK-VALID，re_verified。`AtomicGuardPolicyTest` 覆盖 risk off + 锁屏 Tap/Type 硬拒绝、null 快照 8 个效应动作 fail-closed（含 TapElement）、非效应动作放行；`AtomicGuardWiringTest` 经生产入口 `StandaloneAgentHost.executeAtomicAction` 断言 `RISK_BLOCKED`；`OpenApiServerTest.emergency stop bypasses exhausted inbound rate limit` 在 health 429 下断言 `/v1/tasks/stop` 200 + `stopped=true` + `runtime.stops==1`，且 GET stop/非法 id 仍 429。
- AC-0005：TICK-VALID，re_verified。`ReadinessCheckupTest.computer control readiness needs only accessibility and connected peripheral` 直接断言 `ComputerControlReadiness.isReady(true,true)` 与两种 blocker；`BoardPairingTest` 7 例覆盖大小写/分隔符/无分隔 MAC、`aiou://` 参数、非法串拒绝、RSSI 降序 + 同 MAC 取最强 + 仅 `AI Fei` 前缀、已绑定直连与 `createBond` 后自动建连。设置页就绪分支断言恒真（f0008），但判定函数本身有直接有效断言，故打勾成立。
- AC-0006：TICK-VOID，trust_prior。`[deploy]` 真机项未打勾；`evidence/device_verification.md` 第 6 节如实记录扫码/选板绑板未完成、`peripheral_link` 仅覆盖三态映射，target-MAC 主机侧路径无 JVM 测试，无法覆盖该 AC 全链路。

coverage = 5 / 6

verdict: FAIL

## Round 3 (2026-12-10T08:05:23+08:00)

- round：3
- reviewed_at：2026-12-10T08:05:23+08:00

reviewed_scope: f61aa3e2589f009d

### 复跑结果

- `pytest tests/unit -q`：459 passed，0 failed（168.10s）。
- 指定 8 个 JVM 测试类：111 tests / 0 failures / 0 errors / 0 skipped。
    - `OpenApiServerTest` 33，`ReadinessCheckupTest` 25，`OpenApiSettingsUiTest` 13，`OtaSettingsUiTest` 13，`LanDiscoveryTest` 11，`BoardPairingTest` 7，`AtomicGuardPolicyTest` 7，`LocalAgentStoreTest` 2。
- `git status --short`：34 M / 14 A / 1 D 全部 staged，0 未跟踪交付文件。

### Findings

本轮无新 finding（0 条）。

### 前轮 finding 复核

- f0008：已消除。`open_api_settings_ui_test.kt:294-298` 改为 `text.contains("：就绪（无障碍与外设均在位")` 且 `assertFalse(text.contains("待处理"))`；被测文案三分支（`AgentSettingsActivity.kt:945-947`）前缀均为「电脑控制就绪判定：」，旧 `contains("就绪")` 恒真已不可能命中。新增负例 `open_api_settings_ui_test.kt:305-325` 用 `assertEquals("电脑控制就绪判定：待处理 · 外设未连接", text)` 精确锁定待处理分支（`ComputerControlReadiness.blocker(true,false)="外设未连接"`，`readiness_checkup.kt:607`）。就绪分支若回退成「待处理」正例即红；文案改字则精确子串断言失败。判修成立。
- f0009：已消除。`lan_discovery_test.kt:271-295` 经生产入口 `OpenApiServiceHost.sync`（`standalone_open_api_runtime.kt:248-275`）断言 `apiEnabled=true` → `startDiscovery` 使 `controller.isPublished()==true` 且 `registry.events==["register:A"]`；关闭 → `sync` 走 `stop()` → `unregister`，事件序列 `["register:A","unregister"]`。删除 `standalone_open_api_runtime.kt:273` 的 `if (running) startDiscovery(...) else stopDiscovery()` 后开启分支不再注册、`isPublished()` 为 false，用例必红。`sync` 是 `AgentSettingsActivity.kt:967/1140` 与 `AiOuAccessibilityService.kt:92` 的生产调用，接线真实可达。

### 本轮新增测试复核

- LanDiscoveryTest +2（11 例）：
    - `service host sync starts discovery when enabled and stops it when disabled`（`lan_discovery_test.kt:271`）：真实 `sync` + `accessibilityBoundProbe` seam，断言注册/注销事件序列，非 mock 自身逻辑。
    - `nsd unregister keeps listener when unregister throws and late registration is revoked`（`:297`）：注入抛异常的 `NsdRegistrationHost`，断言注销失败后保留引用并恰好重试一次（`unregisterAttempts==2`）、`UNREGISTER_FAILED` 上报、迟到 `onServiceRegistered` 立即撤销（==3），直接验证 `lan_discovery.kt:296-321` 的注销窗口，无恒真。
- OpenApiSettingsUiTest +1（13 例）：`computer control readiness shows pending when peripheral is disconnected`（`:305`）精确断言待处理全文，与正例互补，分支可区分。
- OtaSettingsUiTest +1（13 例）：`one click upgrade proceeds without hid token in passwordless session`（`:576`）空口令框、点击一键升级、断言「升级成功」且不含「请先填写外设鉴权口令」，并 `assertEquals(listOf(""), requestedTokens)` 证明空串透传到 OTA 传输工厂，端到端可达。
- ReadinessCheckupTest +2（25 例）：`passwordless paired detection...`（`:306`）与 `passwordless reconnect fix...`（`:331`）分别驱动生产 `MainActivity.hasPairedPeripheral()` 与 `reconnectPeripheralAsync`（经 `peripheralReconnectRunner` seam），断言缺权限时按自动重连偏好判定、已绑板时空口令仍发起重连（`reconnectedToken==""`），覆盖 Round-2 code f0013 行为。
- LocalAgentStoreTest +1（2 例）：`config update applies only touched fields on the latest snapshot`（`:37`）驱动生产 `LocalAgentStore.updateConfig`（`local_agent_store.kt:35`），断言只改分组不回滚并发写入的风险开关、transform 返回 null 不落盘。

### 删除测试复核

- `OtaSettingsUiTest.startOta button shows token error on tvOtaProgress when no token is provided`（原 `:618-653`）已删除。该用例固化「OTA 需先填口令」语义，与本 task 明确移除的 Token 前置/免口令链路冲突（spec「彻底移除…`hidTokenConfigured` 拦截项」；`progress.md` Round-2「改测说明」已写明归因与替代）。新增 `one click upgrade proceeds without hid token in passwordless session` 覆盖新语义，属规格驱动的合法契约更新，非静默覆盖丢失。

### 改测方向复核

本轮修复均为加强断言（就绪分支由 `contains("就绪")` 收紧为精确文案段；新增负例精确全文）与新增生产接线用例；未发现把预期改成当前实现输出的「迁就实现」改测。

### 结论

- 前轮 finding 复核：f0008 已消除；f0009 已消除。
- 改测方向复核：无。
- 本轮新发现：0 条。
- 未进表的提示：
    - `lan_discovery_test.kt:272` 的 sync 用例经生产 `OpenApiServerManager.apply` 真绑定配置端口 8765，若本机端口被占则 `sync` 返回 false 直接红；同仓 `OpenApiServerTest` 用 `freePort()` 规避，建议该用例改用空闲端口以降低环境抖动（非行为缺陷）。
    - `atomic_guard_wiring_test.kt:44` `assertNotEquals(RISK_BLOCKED, result.error?.code)` 在 error 为 null 时也通过，符合「Wait 不被拦」意图，仅提示该断言不能区分成功与其他错误码。
    - Round 2 遗留提示仍成立：动作全集对账用 `declaredClasses` 只能看见嵌套子类；设置页端点/状态两处析取式成功文案仍可收敛为精确文案（`open_api_settings_ui_test.kt:75-78/101-104`）。
- 总体判断：Round 2 唯一 important（f0008）与 minor（f0009）均按可证伪方式真修，本轮新增测试全部触达生产逻辑且无恒真/弱化/删除断言；无新的 critical/important。仍因 AC-0006 未勾选记 TICK-VOID，FAIL。
- 系统性 follow-up：无新增跨 task 缺口；AC-0006 属本 task 未完成项。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`OpenApiServerTest.zero auth request matrix serves headerless and arbitrary authorization headers` 覆盖 4 种 Authorization 变体 × health/observation/settings/动作均 200 且显式排除 401；`disabled manager never listens and enabling binds then frees the port` 断言关闭后端口拒绝连接、再开启恢复；33 例全绿。
- AC-0002：TICK-VALID，re_verified。`LanDiscoveryTest` 11 例覆盖 `_aiou._tcp`、实例名= `device_name`、TXT 五字段与三态 link/peripheral、改名/链路重注册去重、stop 注销、生产 `saveDeviceIdentity`→重注册→stop 注销、`sync` 开启注册/关闭注销、NSD 失败上报+单次重试、注销失败保留+迟到注册撤销；`OpenApiServerTest.device patch updates name and group and rejects invalid input` 覆盖 PATCH 落盘与校验。
- AC-0003：TICK-VALID，re_verified。`OpenApiServerTest.risk guard setting reads back and audits old to new values` 断言 false→GET false、改回 true→GET true、非布尔 400 且原值不变、审计含两组 old/new 与 `api:127.0.0.1`；`AtomicGuardPolicyTest` 的 `suspiciousText="确认支付"` 用例断言 risk off 时支付类放行、risk on 时密码框/受保护帧/来电仍拦。
- AC-0004：TICK-VALID，re_verified。`AtomicGuardPolicyTest` 覆盖 risk off + 锁屏 Tap/Type 硬拒绝、null 快照 8 个效应动作 fail-closed（含 TapElement）、非效应动作放行、动作全集对账；`AtomicGuardWiringTest` 经生产入口 `StandaloneAgentHost.executeAtomicAction` 断言 `RISK_BLOCKED`；`OpenApiServerTest.emergency stop bypasses exhausted inbound rate limit` 在 health 429 下断言 `/v1/tasks/stop` 200 + `stopped=true` + `runtime.stops==1`，且 GET stop/非法 id 仍 429。
- AC-0005：TICK-VALID，re_verified。`ReadinessCheckupTest.computer control readiness needs only accessibility and connected peripheral` 直接断言 `ComputerControlReadiness.isReady/blocker`；`OpenApiSettingsUiTest` 正例断言真实设置页显示「：就绪（无障碍与外设均在位…」且排除「待处理」，负例精确断言「待处理 · 外设未连接」；`BoardPairingTest` 7 例覆盖大小写/分隔符/无分隔 MAC、`aiou://` 参数、非法串拒绝、RSSI 降序 + 同 MAC 取最强 + 仅 `AI Fei` 前缀、已绑定直连与 `createBond` 后自动建连；`ReadinessCheckupTest` 两个免口令用例覆盖已配对判定与空口令重连。
- AC-0006：TICK-VOID，trust_prior。`[deploy]` 真机项未打勾；`evidence/device_verification.md` 第 6 节如实记录扫码/选板绑板未完成（板插 Mac 上 BLE 广播被抑制），无该 AC 全链路真机证据。

coverage = 5 / 6

verdict: FAIL

## Round 4 (2026-12-10T08:34:20+08:00)

- round：4
- reviewed_at：2026-12-10T08:34:20+08:00

reviewed_scope: e2425a303ff1b0e3

### 复跑结果

- `pytest tests/unit -q`：459 passed，0 failed（169.01s）。
- 指定 8 个 JVM 测试类：113 tests / 0 failures / 0 errors / 0 skipped。
    - `OpenApiServerTest` 34，`ReadinessCheckupTest` 25，`OpenApiSettingsUiTest` 13，`OtaSettingsUiTest` 13，`LanDiscoveryTest` 11，`BoardPairingTest` 7，`AtomicGuardPolicyTest` 7，`LocalAgentStoreTest` 3。
- 与 Round 3 相比：`OpenApiServerTest` 33→34（+1）、`LocalAgentStoreTest` 2→3（+1），其余 6 类计数不变；无测试文件或用例删除。
- `git status --short`：51 条全部为 staged 的 M/A/D，无 `??` 未跟踪交付文件；`review_code.md` / `review_test.md` 属流程文件，不计入审查指纹。

### Findings

#### t0145_test_f0011 - 并发回滚用例只在末轮交错时失败，中间轮的丢失更新被后续轮次掩盖

- 严重度：minor
- 锚点：AC-0002「经 `PATCH /v1/device` 修改 … 后快照往返一致」的并发保证（对应 code f0014/f0016 修复）；测试可信度（race 检测能力）
- 位置：`src/app/src/test/java/com/aiou/agent/agent/LocalAgentStoreTest.kt:37-63`（`concurrent device field updates cannot roll each other back`）
- 问题：用例 2 线程 × 50 轮各写单字段，仅在 `:61-62` 断言最终快照。无锁实现下每次落盘写整份 config，最终值由最后一次写所读到的快照决定：中间轮若丢失对方写入，紧接的后续轮会重新读到并写回，自愈；只有两线程**最后一轮**的读-写窗口恰好交错时断言才会红，`persist` 的回读校验（`src/app/src/main/java/com/aiou/agent/agent/local_agent_store.kt:121-124`）也只是偶发命中。用例没有 `CyclicBarrier`/`CountDownLatch` 或注入 seam 固定交错点，回归时变红的概率随调度与机器负载浮动，不满足「删掉 `synchronized` 必红」。同一修复的确定性证据来自本轮 `OpenApiServerTest.device patch writes only supplied fields and cannot roll back a concurrent group write`（hook 在事务窗口内单点触发），store 侧因此不是阻断缺口。
- 建议：用 `CyclicBarrier(2)` 让两线程每轮在同一屏障处读、写后汇合，并在汇合点断言两字段都不是过期值；或在 `LocalAgentStore` 暴露可注入的 `beforePersist` 观察点，像 `FakeRuntime.beforeDeviceCommit` 一样单点制造交错。

### 本轮新增测试复核（f0016 修复的验证）

- `OpenApiServerTest.device patch writes only supplied fields and cannot roll back a concurrent group write`（`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:416-437`）：真实 `OpenApiHttpServer` + 回环 `ServerSocket` 发 `PATCH /v1/device {"device_name":"#01号机"}`；`FakeRuntime.beforeDeviceCommit`（`:157-169`）在 `saveDeviceIdentity` 读取快照之前把分组改成 `G1`，断言落盘、`GET /v1/device`、`GET /v1/health` 三处均保留 `G1`。被测逻辑是生产 `src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:207-225`：字段是否出现与缺省取值都在 transform 内对锁内最新 config 判定；若改回锁外 `runtime.deviceJson()` 取缺省值，hook 之后 transform 会写回 `G0`，`:431` 必红，判为确定性有效。fake 只替换 `OpenApiRuntime`（存储边界）的持久化实现，未替换被测的控制器逻辑。
- `LocalAgentStoreTest.concurrent device field updates cannot roll each other back`（`:37-63`）：真 `LocalAgentStore` + `FakeSecrets`（系统边界），直接驱动生产 `local_agent_store.kt:35-41` 的锁内读-改-写，未 import 内部函数或平行实现；断言为用户可观察的最终落盘快照，非恒真。行为可达，但回归检测非确定性，见 f0011。
- `src/app/src/test/java/com/aiou/agent/api/lan_discovery_test.kt:263`：仅把 `saveDeviceIdentity(name, group)` 改为 `saveDeviceIdentity { it.withDeviceNameAndGroup("B","G") }` 以适配接口签名；`:264-269` 的实例名、TXT 分组、stop 注销断言原样保留。
- `FakeRuntime.beforeDeviceCommit` 默认 `null`，其余用例未设置，行为不变（`OpenApiServerTest` 34 例全绿）。

### 前轮 finding 复核

- f0001（important，Round 1）：仍已消除。`src/app/src/test/java/com/aiou/agent/agent/open_api_risk_config_test.kt:41-56` 保持显式非空 `deviceId`/`deviceName` + `assertEquals(config, saved)` 全对象相等，本轮未改。
- f0002（important，Round 1）：仍已消除。`src/app/src/test/java/com/aiou/agent/ui/open_api_settings_ui_test.kt:127-135` 精确 `startsWith("未发现 AI Fei 设备：")` + `assertFalse(contains("正在扫描"))` 未变。
- f0003（minor，Round 1）：仍已消除（全对象相等断言保留，同上）。
- f0004、f0006（minor，Round 1）：仍已消除，`atomic_guard_policy_test.kt` 与 `open_api_server_test.kt` 相应断言本轮未改。
- f0005（minor，Round 1）：仍已消除（f0009 补齐的 `sync` 接线用例仍在 `lan_discovery_test.kt:273-296`）。
- f0007（minor，Round 1）：仍已消除；f0008 的就绪分支精确断言（`open_api_settings_ui_test.kt:293-298`）与待处理负例（`:305-325`）原样保留。
- f0008（important，Round 2）：仍已消除，`text.contains("：就绪（无障碍与外设均在位")` + `assertFalse(text.contains("待处理"))` 未退化。
- f0009（minor，Round 2）：仍已消除，`service host sync starts discovery when enabled and stops it when disabled` 未改且仍驱动生产 `OpenApiServiceHost.sync`。
- f0011 为本轮新增，非前轮残留转化。

### 危险模式扫描（本轮增量）

- 无新增恒真断言、删/反转 expect、注释掉断言、`.skip`/`.only`/`@Ignore`、屏蔽失败注解、mock 关键副作用或阈值放大。
    - `ReadinessCheckupTest.kt:547` 的 `@Suppress("UNCHECKED_CAST")` 为既有反射取值标注，非本轮新增，也未屏蔽断言失败。
- 新增两例均以用户可观察结果（HTTP 响应与回读、最终落盘快照）断言，未出现「存在即通过」或内部状态冒充行为。

### 改测方向复核

- 本轮测试改动只有两处新增用例与一处签名适配（`lan_discovery_test.kt:263`），断言内容未随之放宽；无把预期改成当前实现输出的「迁就实现」改测，无覆盖删除。

### 结论

- 前轮 finding 复核：f0001~f0009 全部维持已消除状态，本轮 delta 未触及这些用例。
- 改测方向复核：无。
- 本轮新发现：1 条（minor 1，f0011）。
- 未进表的提示：
    - AC-0006 判 `TICK-VALID` 依赖 `task.md:39-41` 记录的用户批准豁免，reviewer 无法独立核验批准本身；若该批准不成立，本 AC 应立即回退 `TICK-VOID`，且 `docs/tasks/t0154_board_passwordless_pair_device_verify/task.md:5-11` 承接的剩余真机链路必须执行，不得 drop。
    - `evidence/device_computer_control_sheet.png` 是设置面板形态截图（地址 `172.19.0.1:8765`、显示「待处理 · 外设未连接」），与 `evidence/device_verification.md` 的 `192.168.31.78` 联调不是同一次抓取；它只证明面板结构，AC-0006 的行为证据仍仅来自文档 §2/§3/§7-§9 的探针与 curl 输出。
    - `PATCH /v1/device` 对非字符串 JSON 值（`null`/对象/数字）无类型校验，测试侧也无该负例（code Round 4 已记 `t0145_code_f0017`，minor，不重复计）；若补，最小用例是 `{"device_name": null}` → `400` 且快照不变。
    - Round 3 遗留提示仍成立：`lan_discovery_test.kt:272` 的 `sync` 用例依赖真实绑定默认端口 8765，本机端口占用时会抖动；`atomic_guard_wiring_test.kt:44` 的 `assertNotEquals(RISK_BLOCKED, error?.code)` 在 error 为 null 时同样通过。
- 总体判断：f0016 的两条新证据一为确定性（控制器 transform），一为概率性（store 并发，记 f0011 minor）；复跑全绿、无覆盖丢失、无新的弱化或恒真断言，AC-0006 在用户批准豁免与 `t0154` 承接下打勾成立，本轮 PASS。
- 系统性 follow-up：已有 `t0154`（`board_passwordless_pair_device_verify`）承接 AC-0006 剩余真机链路；f0011 属本 task 范围内的测试增强，无需另立 tid。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`OpenApiServerTest.zero auth request matrix serves headerless and arbitrary authorization headers` 覆盖无头/Bearer/垃圾/空 `Authorization` × health/observation/settings/动作均 200 且显式排除 401；`disabled manager never listens and enabling binds then frees the port` 断言关闭后端口拒绝连接、再开启恢复；34 例全绿。
- AC-0002：TICK-VALID，re_verified。`LanDiscoveryTest` 11 例覆盖 `_aiou._tcp`、实例名= `device_name`、TXT 五字段与三态 link/peripheral、改名/链路重注册去重、stop 注销、生产 `saveDeviceIdentity`→重注册→stop 注销、`sync` 开启注册/关闭注销、NSD 失败上报+单次重试、注销失败保留+迟到注册撤销；`OpenApiServerTest.device patch writes only supplied fields and cannot roll back a concurrent group write` 断言单字段 PATCH 不回滚并发分组写入，`GET /v1/device` 与 `GET /v1/health` 回读一致；并发 store 侧另见 f0011（minor）。
- AC-0003：TICK-VALID，re_verified。`OpenApiServerTest.risk guard setting reads back and audits old to new values` 断言 false→GET false、改回 true→GET true、非布尔 400 且原值不变、审计含两组 old/new 与 `api:127.0.0.1`；`AtomicGuardPolicyTest` 的 `suspiciousText="确认支付"` 用例断言 risk off 时支付类放行、risk on 时密码框/受保护帧/来电仍拦。
- AC-0004：TICK-VALID，re_verified。`AtomicGuardPolicyTest` 覆盖 risk off + 锁屏 Tap/Type 硬拒绝、null 快照 8 个效应动作 fail-closed（含 TapElement）、非效应动作放行、动作全集对账；`AtomicGuardWiringTest` 经生产入口 `StandaloneAgentHost.executeAtomicAction` 断言 `RISK_BLOCKED`；`OpenApiServerTest.emergency stop bypasses exhausted inbound rate limit` 在 health 429 下断言 `/v1/tasks/stop` 200 + `stopped=true`，GET stop 与非法 id 仍 429。
- AC-0005：TICK-VALID，re_verified。`ReadinessCheckupTest.computer control readiness needs only accessibility and connected peripheral` 直接断言 `ComputerControlReadiness.isReady/blocker`；`OpenApiSettingsUiTest` 正例断言真实设置页显示「：就绪（无障碍与外设均在位…」且排除「待处理」，负例精确断言「待处理 · 外设未连接」；`BoardPairingTest` 7 例覆盖 MAC 大小写/分隔符/无分隔、`aiou://` 参数、非法串拒绝、RSSI 降序 + 同 MAC 取最强 + 仅 `AI Fei` 前缀、已绑定直连与 `createBond` 后自动建连；`OtaSettingsUiTest` 空口令会话端到端发起升级。
- AC-0006：TICK-VALID，trust_prior。`task.md:39-41` 已勾选并就地记录豁免；`evidence/device_verification.md` §2/§3/§7-§9 记录 mDNS `_aiou._tcp` 发现（实例名=设备名、TXT 五字段）、零鉴权 `/v1/health`、`PATCH /v1/device` 改名后探针即时出现新实例，§6 明确写扫码/选板免口令绑板未真机完成、不臆造；该支线经用户批准豁免并由 `docs/tasks/t0154_board_passwordless_pair_device_verify/task.md:5-11` 逐条承接，reviewer 无法独立复验真机行为。

coverage = 5 / 6

verdict: PASS

## Round 5 (2026-12-10T08:49:20+08:00)

- round：5
- reviewed_at：2026-12-10T08:49:20+08:00

reviewed_scope: efa5ee7af12b8247

### 复跑结果

- `pytest tests/unit -q`：459 passed，0 failed（172.71s）。
- 指定 8 个 JVM 测试类：113 tests / 0 failures / 0 errors / 0 skipped。
    - `OpenApiServerTest` 34，`ReadinessCheckupTest` 25，`OpenApiSettingsUiTest` 13，`OtaSettingsUiTest` 13，`LanDiscoveryTest` 11，`BoardPairingTest` 7，`AtomicGuardPolicyTest` 7，`LocalAgentStoreTest` 3。
- 与 Round 4 逐类计数完全一致（113），本轮 delta 只改既有用例断言/钩子，未新增或删除用例。
- `LocalAgentStoreTest` 追加 3 次 `--rerun-tasks` 连续复跑：3/3 BUILD SUCCESSFUL，并发用例无抖动（PASS 方向确定性）。
- `git status --short`：51 条全部为 staged 的 M/A/D，0 `??` 未跟踪交付文件；`review_code.md` / `review_test.md` / `progress.md` 属流程文件，不计入指纹。
- 指纹复核：按 `repo_task.monitoring.review_scope_fingerprint` 对相对 `464c3e63692008c32086777e5e9c2c21f22e73e1` 的完整 worktree 重算得 `efa5ee7af12b8247`，与本节 `reviewed_scope` 一致。

### Findings

本轮无新 finding（0 条）。

### 前轮 finding 复核

- f0011（minor，Round 4，本轮 delta 修复）：**已消除**。`LocalAgentStoreTest.kt:45-108` 改为 `CyclicBarrier(2)` `windowGate` + 每轮 `roundSync` 双屏障：`LocalAgentStore` 新增 `beforePersist: (() -> Unit)?` 观察点（`local_agent_store.kt:14`），在 `updateConfig` 锁内、transform 之后、落盘之前调用（`:44`）。
    - **确定性（PASS 方向）**：锁生效时同刻仅一方能进 `updateConfig`，其 `windowGate.await(500ms)` 单方等待必然超时（`TimeoutException` 被吞、屏障破损），另一方进锁后立即 `BrokenBarrierException` 放行；每轮 `roundSync` 保证两次写入完成后再由双线程各自 `verify(round)`，逐轮断言 `deviceName=#N号机` 与 `deviceGroup=GN` 同时成立。3 次复跑全绿印证无抖动。
    - **确定性（变异方向，代码推理）**：去掉 `synchronized` 后两线程在 round 0 均先 `load()` 旧快照再同时到达 `windowGate`（屏障需 2 方才放行，故双方落盘前必然都已读到旧快照），随后各自整份 `persist` 覆盖，必有一方字段丢失；`verify(0)` 立即记录失败，或 `persist` 的读回校验（`local_agent_store.kt:127-129`）抛错使 `rename.get()`/`regroup.get()` 抛出，round 1 必红。与实现方「删 `synchronized` 首轮必红」自述一致，非采信自述而是按屏障语义独立推出。
    - **触达生产**：`store.updateConfig` 即生产 `local_agent_store.kt:40` 的端点级读-改-写，非平行实现；`beforePersist` 默认 `null`（`:14`），全部生产构造点为 2 参调用（`grep` 确认无第 3 参），仅本用例传入，生产行为不变。
- f0001~f0009（Round 1/2 已消除项）：**维持已消除**。本轮 delta 未触及 `open_api_risk_config_test.kt`、`open_api_settings_ui_test.kt`、`atomic_guard_policy_test.kt`、`atomic_guard_wiring_test.kt`、`lan_discovery_test.kt`（`find -newermt` 确认 Round 4 后仅 4 个代码/测试文件变动），全对象相等、精确文案、空快照矩阵、`sync` 接线等断言原样在库且复跑绿。

### 本轮新增测试复核（f0017 修复的验证）

- `open_api_server_test.kt:390-434`（`device patch updates name and group and rejects invalid input`）：在原有空名/超长/`{}` 三个 400 用例之后追加 10 条非字符串 JSON 值负例（`device_name` / `device_group` 各 `null`/数字/对象/数组/布尔），逐条经真实回环 HTTP `PATCH /v1/device` 断言 `400`；循环后追加「请求不得改写设备名/分组」四条断言（`runtime.deviceName`、`runtime.deviceGroup`、`runtime.saved`、`GET /v1/device` 回读均仍为 `#01号机`/`A`）。
- 被测逻辑是生产 `open_api_controller.kt:214-218` 的 `if (body.has(key) && body.opt(key) !is String) throw ApiBadRequest`：`JSONObject.opt` 对 JSON `null` 返回 `JSONObject.NULL`、对数字/对象/数组/布尔返回对应类型，均 `!is String` → 400；删除该类型门后 `optString` 会把 `null`→`"null"`、`1`→`"1"`、`{"a":1}`→`"{...}"` 落盘并返回 200，10 条负例必红。属真实回归测试，非存在即通过。
- 该用例原有用例名/断言未删除，仅新增负例，无覆盖替换。

### 危险模式扫描（本轮增量）

- 无新增恒真断言、删/反转 expect、注释掉断言、`.skip`/`.only`/`@Ignore`、屏蔽失败注解、mock 关键副作用或阈值放大。
    - `ReadinessCheckupTest.kt:547` 的 `@Suppress("UNCHECKED_CAST")` 为既有反射取值标注，非本轮新增，也未屏蔽断言失败。
- 新增/改动的两处均以用户可观察结果断言：HTTP 状态码与设备身份回读（f0017 用例）、最终落盘快照逐轮字段值（f0011 用例）；`beforePersist` 只是生产代码内的观察点 seam，未 mock 被测逻辑本身，默认 `null` 不改变生产行为。

### 改测方向复核

- 本轮改测只有两处：`LocalAgentStoreTest` 并发用例由「末轮断言」改为「每轮双屏障 + 逐轮断言」（加强，非迁就实现）；`open_api_server_test` 追加类型负例（加强）。均未把断言预期改成当前实现输出，无覆盖删除。

### 结论

- 前轮 finding 复核：f0011 已消除（屏障强制逐轮交错 + 逐轮断言 + 变异推理成立 + 3 次复跑稳定）；f0001~f0009 维持已消除，本轮 delta 未触及。
- 改测方向复核：无。
- 本轮新发现：0 条。
- 未进表的提示：
    - `LocalAgentStoreTest.kt:54` 的 `windowGate.await(500ms)` 在 round 0 依赖「另一线程在 500ms 内到达屏障」才能把「删锁变异」暴露为首轮红；极端调度饥饿（线程被抢占 >500ms）下屏障先行破损、后续轮不再强制交错，变异可能漏检。实际两线程经 `start` 闩已就绪，500ms 远超到达时延，风险可忽略，不单列 finding。
    - 跨轴观察（不改变本测试轴判定）：code Round 5 `t0145_code_f0018`（important）指出 `open_api_controller.kt:520` 的 `PATCH /v1/settings` 误读 `max_history_age_days`，而 GET（`:691`）、路由表（`:811`）与 SKILL 均用 `history_max_age_days`，文档参数静默失效。测试侧 `grep src/app/src/test` 对该两键零命中，正是「无断言覆盖 → 全量 459 用例仍全绿」的原因。此为本 task 之外的既有参数覆盖缺口（非本轮测试 delta 删除/弱化），按「不重复计」不在本表另立 finding；建议随 f0018 修复补 `PATCH {"history_max_age_days":7}` → `GET` 回读 7 的断言。
    - Round 4 遗留提示仍成立：`lan_discovery_test.kt` 的 `sync` 用例依赖真实绑定默认端口 8765，本机端口占用时会抖动；`atomic_guard_wiring_test.kt:44` 的 `assertNotEquals(RISK_BLOCKED, error?.code)` 在 error 为 null 时同样通过；动作全集对账用 `declaredClasses` 只能看见嵌套子类。
- 总体判断（测试轴）：f0011 与 f0017 的测试侧证据均按可证伪方式真修（前者确定性屏障 + 逐轮断言，后者 10 条类型负例命中生产类型门），复跑全绿、逐类计数无覆盖丢失、无新的弱化或恒真断言，AC-0001~AC-0005 证据未退化，AC-0006 在用户批准豁免与 `t0154` 承接下打勾成立，测试轴本轮 PASS。注意：并行的 code Round 5 记 `t0145_code_f0018`（important）判 FAIL，整体门禁当前为 FAIL，需实施方修复该 settings 键并补处置后另行派审，不由本测试报告代判。
- 系统性 follow-up：已有 `t0154`（`board_passwordless_pair_device_verify`）承接 AC-0006 剩余真机链路；f0011 残余时序窗口属本 task 测试健壮性微调，无需另立 tid。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`OpenApiServerTest.zero auth request matrix serves headerless and arbitrary authorization headers` 覆盖无头/Bearer/垃圾/空 `Authorization` × health/observation/settings/动作均 200 且显式排除 401；`disabled manager never listens and enabling binds then frees the port` 断言关闭后端口拒绝连接、再开启恢复；34 例全绿。
- AC-0002：TICK-VALID，re_verified。`LanDiscoveryTest` 11 例覆盖 `_aiou._tcp`、实例名= `device_name`、TXT 五字段与三态 link/peripheral、改名/链路重注册去重、stop 注销、生产 `saveDeviceIdentity`→重注册→stop 注销、`sync` 开启注册/关闭注销、NSD 失败上报+单次重试、注销失败保留+迟到注册撤销；`OpenApiServerTest.device patch writes only supplied fields and cannot roll back a concurrent group write` 断言单字段 PATCH 不回滚并发分组写入；`LocalAgentStoreTest.concurrent device field updates cannot roll each other back` 现以双屏障强制逐轮交错并逐轮断言两字段共存（3 次复跑稳定）。
- AC-0003：TICK-VALID，re_verified。`OpenApiServerTest.risk guard setting reads back and audits old to new values` 断言 false→GET false、改回 true→GET true、非布尔 400 且原值不变、审计含两组 old/new 与 `api:127.0.0.1`；`AtomicGuardPolicyTest` 的 `suspiciousText="确认支付"` 用例断言 risk off 时支付类放行、risk on 时密码框/受保护帧/来电仍拦。
- AC-0004：TICK-VALID，re_verified。`AtomicGuardPolicyTest` 覆盖 risk off + 锁屏 Tap/Type 硬拒绝、null 快照 8 个效应动作 fail-closed（含 TapElement）、非效应动作放行、动作全集对账；`AtomicGuardWiringTest` 经生产入口 `StandaloneAgentHost.executeAtomicAction` 断言 `RISK_BLOCKED`；`OpenApiServerTest.emergency stop bypasses exhausted inbound rate limit` 在 health 429 下断言 `/v1/tasks/stop` 200 + `stopped=true`，GET stop 与非法 id 仍 429。
- AC-0005：TICK-VALID，re_verified。`ReadinessCheckupTest.computer control readiness needs only accessibility and connected peripheral` 直接断言 `ComputerControlReadiness.isReady/blocker`；`OpenApiSettingsUiTest` 正例断言真实设置页显示「：就绪（无障碍与外设均在位…」且排除「待处理」，负例精确断言「待处理 · 外设未连接」；`BoardPairingTest` 7 例覆盖 MAC 大小写/分隔符/无分隔、`aiou://` 参数、非法串拒绝、RSSI 降序 + 同 MAC 取最强 + 仅 `AI Fei` 前缀、已绑定直连与 `createBond` 后自动建连；`OtaSettingsUiTest` 空口令会话端到端发起升级。
- AC-0006：TICK-VALID，trust_prior。`task.md:39-41` 已勾选并就地记录豁免；`evidence/device_verification.md` §2/§3/§7-§9 记录 mDNS `_aiou._tcp` 发现（实例名=设备名、TXT 五字段）、零鉴权 `/v1/health`、`PATCH /v1/device` 改名后探针即时出现新实例，§6 明确写扫码/选板免口令绑板未真机完成、不臆造；该支线经用户批准豁免并由 `docs/tasks/t0154_board_passwordless_pair_device_verify/task.md:5-11` 逐条承接，reviewer 无法独立复验真机行为。

coverage = 5 / 6

verdict: PASS

## Round 6 (2026-12-10T09:12:47+08:00)

- round：6
- reviewed_at：2026-12-10T09:12:47+08:00

reviewed_scope: 01286674236b9855

### 复跑结果

- `pytest tests/unit -q`：459 passed，0 failed（169.77s）。
- 指定 8 个 JVM 测试类：114 tests / 0 failures / 0 errors / 0 skipped。
    - `OpenApiServerTest` 35，`ReadinessCheckupTest` 25，`OpenApiSettingsUiTest` 13，`OtaSettingsUiTest` 13，`LanDiscoveryTest` 11，`BoardPairingTest` 7，`AtomicGuardPolicyTest` 7，`LocalAgentStoreTest` 3。
- 补充复跑 `AtomicGuardWiringTest`：3 / 0 / 0 / 0（AC-0004 生产入口证据，不在指定 8 类内）。
- 与 Round 5 相比：`OpenApiServerTest` 34→35（+1，新增 f0018 回归用例），其余 7 类计数不变；测试文件无删除。
- `git status --short`：51 条全部为 staged 的 M/A/D，0 `??` 未跟踪交付文件。
- 指纹复核：按 `repo_task.monitoring.review_scope_fingerprint` 对相对 `464c3e63692008c32086777e5e9c2c21f22e73e1` 的完整 worktree 重算得 `01286674236b9855`，与本轮 `reviewed_scope` 一致。

### Findings

本轮无新 finding（0 条）。

### 前轮 finding 复核

- 测试轴 f0001~f0011：维持已消除 / 已闭合。本轮测试 delta 只改 `src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt`（mtime 08:57:59）；其余 7 个受审测试文件自 Round 5 未变。全对象相等、精确文案、空快照 8 动作矩阵、`sync` 启停接线、双屏障并发用例等断言原样在库，本轮复跑全绿。
- 跨轴 `t0145_code_f0018`（important，Round 5）：其测试侧缺口本轮已补齐，见下节。

### 本轮新增测试复核（f0018 修复的验证）

用例 `OpenApiServerTest.every documented settings parameter is writable and reads back`（`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:513-567`）：

- **参数集来源**：`documented = OpenApiController.ROUTE_SPECS.first { it.template == "/v1/settings" }.params`（`:519-521`），并以 `assertEquals(documented.sorted(), targets.keys.sorted())`（`:535`）强制路由表参数与断言表一一对应。`ROUTE_SPECS`（`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:808-813`）与 SKILL 文档（`.repo_template/skills/omni-bot-api/SKILL.md:207`）均为同 11 项。新增或改名参数未同步 `targets` 时该断言即红，因此不是与实现脱钩的硬编码副本。
- **真实 HTTP 回读**：`startServer` 起真实 `OpenApiHttpServer`（`:231-255`，`freePort()` 取空闲端口），`rawRequest` 裸 socket 发 `PATCH`，`request` 发真实 `GET`；每项断言 PATCH `200`、PATCH 响应 `settings.<key>` 回读、GET `/v1/settings` 再次回读（`:542-555`）。
- **恒真防护**：循环前断言每项初始值与目标值不同（`:537-540`）。`testAgentConfig()` 默认 `maxSteps=256 / maxDurationSec=300 / stuckThreshold=3 / capture=720 / maxHistory=50 / historyAge=30 / quota=100 / riskGuard=true / scope=DAILY / announce=false / limit=STEPS`，与 `targets`（128/600/5/900/20/7/250/false/DEV_TEST/true/TIME）逐项不同；任一键读错都会回读默认值而失败。
- **变异推理**：把 `open_api_controller.kt:520` 恢复为 `max_history_age_days`，`:543` 的 PATCH `{"history_max_age_days":7}` 响应仍为 30，`:545-549` 首轮即红；`:558-566` 的别名探针（PATCH `{"max_history_age_days":3}` 后 GET `history_max_age_days` 必须仍为 7）另拦截「文档键 + 未登记别名」双读回退。与实现方「恢复错误键必红」自述一致，但结论由代码与断言语义独立推出。
- **未 mock 被测逻辑**：仅替换 `OpenApiRuntime`（存储边界），控制器的键解析、类型/取值校验与 `configJson` 均为生产实现，测试可触达真实逻辑。

### 危险模式扫描（本轮增量）

- 无新增恒真断言、删/反转 expect、注释掉断言、`.skip`/`.only`/`@Ignore`、屏蔽失败注解、mock 关键副作用或阈值放大。
- 新增 `assertNotEquals`（`:539`）是「初始值不得等于目标值」的加强防护，不是弱化断言；`ReadinessCheckupTest.kt:547` 的 `@Suppress("UNCHECKED_CAST")` 为既有反射取值标注，非本轮新增。
- 新用例以用户可观察结果（HTTP 状态码与两次设置回读）断言，未出现「存在即通过」。

### 改测方向复核

- 本轮测试改动只有新增一个用例（及 `assertNotEquals` import），未修改任何既有断言；无把预期改成当前实现输出的「迁就实现」改测，无覆盖删除。

### 结论

- 前轮 finding 复核：测试轴 f0001~f0011 维持已消除；跨轴 `t0145_code_f0018` 的测试侧缺口已由新用例以可证伪方式补齐。
- 改测方向复核：无。
- 本轮新发现：0 条。
- 未进表的提示：
    - `targets` 仍是逐键值表（值必须由测试提供），其与 `ROUTE_SPECS` 的一致性由 `:535` 相等断言强制；这是刻意守卫而非静默副本——新增参数必须同时登记才会进入断言。理论盲点是「某键读成另一个值恰好等于 target 的字段」，但 11 个目标值两两不同且均异于默认值，实际不可达，不单列 finding。
    - 沿用前轮提示：`lan_discovery_test.kt` 的 `sync` 用例依赖真实绑定默认端口 8765，本机端口占用时会抖动；`atomic_guard_wiring_test.kt:44` 的 `assertNotEquals(RISK_BLOCKED, error?.code)` 在 error 为 null 时同样通过；动作全集对账用 `declaredClasses` 只能看见嵌套子类。均非本轮 delta。
- 总体判断（测试轴）：f0018 修复有真实 HTTP PATCH→GET 逐键回读证据，参数集由路由表派生并强制一致，删除正确键或恢复旧别名都会变红；复跑 459 + 114 全绿，逐类计数无覆盖丢失，无新的弱化或恒真断言，AC-0001~AC-0005 证据未退化，AC-0006 在用户批准豁免与 `t0154` 承接下打勾成立，测试轴本轮 PASS。
- 系统性 follow-up：已有 `t0154`（`board_passwordless_pair_device_verify`）承接 AC-0006 剩余真机链路；本轮无新增跨 task 缺口。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`OpenApiServerTest.zero auth request matrix serves headerless and arbitrary authorization headers` 覆盖无头/Bearer/垃圾/空 `Authorization` × health/observation/settings/动作均 200 且显式排除 401；`disabled manager never listens and enabling binds then frees the port` 断言关闭后端口拒绝连接、再开启恢复；35 例全绿。
- AC-0002：TICK-VALID，re_verified。`LanDiscoveryTest` 11 例覆盖 `_aiou._tcp`、实例名= `device_name`、TXT 五字段与三态 link/peripheral、改名/链路重注册去重、stop 注销、生产 `saveDeviceIdentity`→重注册→stop 注销、`sync` 开启注册/关闭注销、NSD 失败上报+单次重试、注销失败保留+迟到注册撤销；`OpenApiServerTest.device patch writes only supplied fields and cannot roll back a concurrent group write` 断言单字段 PATCH 不回滚并发分组写入；`LocalAgentStoreTest.concurrent device field updates cannot roll each other back` 以双屏障逐轮交错并逐轮断言两字段共存（本轮复跑稳定）。
- AC-0003：TICK-VALID，re_verified。`OpenApiServerTest.risk guard setting reads back and audits old to new values` 断言 false→GET false、改回 true→GET true、非布尔 400 且原值不变、审计含两组 old/new 与 `api:127.0.0.1`；新增 `every documented settings parameter is writable and reads back` 另以真实 PATCH→GET 覆盖 `risk_guard_enabled` 作为普通参数的回读；`AtomicGuardPolicyTest` 的 `suspiciousText="确认支付"` 用例断言 risk off 时支付类放行、risk on 时密码框/受保护帧/来电仍拦。
- AC-0004：TICK-VALID，re_verified。`AtomicGuardPolicyTest` 覆盖 risk off + 锁屏 Tap/Type 硬拒绝、null 快照 8 个效应动作 fail-closed（含 TapElement）、非效应动作放行、动作全集对账（7 例全绿）；`AtomicGuardWiringTest` 经生产入口 `StandaloneAgentHost.executeAtomicAction` 断言 `RISK_BLOCKED`（3 例全绿）；`OpenApiServerTest.emergency stop bypasses exhausted inbound rate limit` 在 health 429 下断言 `/v1/tasks/stop` 200 + `stopped=true`，GET stop 与非法 id 仍 429。
- AC-0005：TICK-VALID，re_verified。`ReadinessCheckupTest.computer control readiness needs only accessibility and connected peripheral` 直接断言 `ComputerControlReadiness.isReady/blocker`；`OpenApiSettingsUiTest` 正例断言真实设置页显示「：就绪（无障碍与外设均在位…」且排除「待处理」，负例精确断言「待处理 · 外设未连接」；`BoardPairingTest` 7 例覆盖 MAC 大小写/分隔符/无分隔、`aiou://` 参数、非法串拒绝、RSSI 降序 + 同 MAC 取最强 + 仅 `AI Fei` 前缀、已绑定直连与 `createBond` 后自动建连；`OtaSettingsUiTest` 空口令会话端到端发起升级。
- AC-0006：TICK-VALID，trust_prior。`task.md:39-41` 已勾选并就地记录豁免；`evidence/device_verification.md` §2/§3/§7-§9 记录 mDNS `_aiou._tcp` 发现（实例名=设备名、TXT 五字段）、零鉴权 `/v1/health`、`PATCH /v1/device` 改名后探针即时出现新实例；§6 明确写扫码/选板免口令绑板未真机完成、不臆造；该支线经用户批准豁免并由 `docs/tasks/t0154_board_passwordless_pair_device_verify/task.md:5-11` 逐条承接，reviewer 无法独立复验真机行为。

coverage = 5 / 6

verdict: PASS

### Round 6 收尾复核

reviewed_scope: 4145cbc55ed30159

收尾 delta 仅格式化：`progress.md` 只删 1 处冗余空行（流程文件，不入指纹），`evidence/device_verification.md` 只把 `_aiou._tcp` 转义为 `\_aiou.\_tcp`，无 AC 文本、处置状态、证据结论或测试计数变化，src/tests 未改；指纹变化来自 in-scope 的 evidence 文件，回填旧内容重算即复现 `01286674236b9855`。
