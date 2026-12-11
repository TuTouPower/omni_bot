# Task review t0177（reviewer_focus: 测试）

- task：`t0177_standalone_minimal_mode_toggle`
- spec：`docs/tasks/t0177_standalone_minimal_mode_toggle/task.md`
- diff_anchor：`07bf1f03d4ccd182fb28e9d7e64efb4fc4a9adb0`
- target：`git diff 07bf1f03d4ccd182fb28e9d7e64efb4fc4a9adb0`
- round：1
- reviewed_at：2026-12-11T23:57:00+08:00

reviewed_scope: 5b91dcf44f16732d

## Findings

### t0177_test_f0001 - AC-0005 全绿打勾不成立：standalone 全量复跑红灯，漏一处同类种子夹具

- 严重度：important
- 锚点：AC-0005
- 位置：`src/app/src/test/java/com/obot/app/ui/ObotVisualAndEndToEndTest.kt:195-198`
- 问题：reviewer 独立复跑 `:app:testStandaloneDebugUnitTest` 全量得 846 tests、1 failed：`renders full app screenshots...` 于 `ObotVisualAndEndToEndTest.kt:198` 断言 `llAlertStack.visibility == VISIBLE(0)`，实际 `GONE(8)`；单独复跑该类同样失败（2 tests、1 failed），非偶发。根因链可验证：该用例首次 `buildActivity(MainActivity)`（:195）前未种子配置，`connectReadyEnvironment` 的全功能种子在 :203 才调用；而新鲜默认已变 `minimalMode=true`（`src/app/src/main/java/com/obot/app/agent/agent_config.kt:48`），`MainActivity` 在 `onCreate` 重定向并 `finish`（`src/app/src/main/java/com/obot/app/ui/MainActivity.kt:170-174`），在渲染警示栈之前返回，布局默认即 `gone`（`src/app/src/main/res/layout/activity_main.xml:112-116`）。实施方在 ReadinessCheckup/TaskNotebook/WakeAutoStandby 补了同类种子却漏此一处，`progress.md` 的 standalone 全绿声明在交付内容上不成立（bridge 全量 reviewer 复跑通过、testapp 本次为 FROM-CACHE 通过，仍不能满足 AC-0005 三套全绿）。
- 建议：在该用例首次启动 MainActivity 前按同类合法模式种子全功能配置（如 `LocalAgentStore(app, secrets).saveConfig(testAgentConfig(...))`），随后单独复跑该类并复跑 standalone 全量确认转绿；顺手扫一遍其余「首次启动 MainActivity 前无种子」位点防隔离运行靠顺序泄漏假绿。

### t0177_test_f0002 - AC-0003 重定向开启分支与设置入口可见性无自动测试，bridge 隐藏分支零证据

- 严重度：minor
- 锚点：AC-0003
- 位置：`src/app/src/main/java/com/obot/app/ui/MainActivity.kt:170,271,318`；`src/app/src/main/java/com/obot/app/ui/bridge_home_activity.kt:115-121`；`src/app/src/testBridge/java/com/obot/app/ui/bridge_home_ui_test.kt:109`
- 问题：diff 新增测试只覆盖开关落盘（`open_api_settings_ui_test.kt:143`），无测试断言极简开时 MainActivity 跳转极简面板（三个重定向点）、standalone 面板设置按钮可见、bridge 变体该按钮 `GONE`；既有 `BridgeHomeUiTest` 在 bridge 变体真实启动面板却未断言 `btnBridgeSettings` 可见性。standalone 开/关重定向目前仅靠 `evidence/device_verify.json` 的文字证据（:6、:12），bridge 隐藏分支既无测试也无真机证据（证据为 standalone 包）。关分支有间接覆盖：多处种子全功能配置的 MainActivity 用例断言聊天主页，证明 `minimalMode=false` 不重定向。
- 建议：在既有 BridgeHomeUiTest 启动用例加 `btnBridgeSettings` 可见性断言（bridge 为 GONE）；在共享测试源集加一条种子 `minimalMode=true` 启动 MainActivity 断言跳转/结束、种子 false 断言不跳转的 Robolectric 用例。

### t0177_test_f0003 - AC-0002 门禁测试清单不全：缺 vlm-profiles 与受控端仍正常断言

- 严重度：minor
- 锚点：AC-0002
- 位置：`src/app/src/test/java/com/obot/app/api/api_full_surface_test.kt:1252`
- 问题：新增门禁测试覆盖 POST tasks、POST voice/listen、GET voice/transcript、GET wake-words 回 501 且 `error_code` 精确、health 200、关时 transcript 恢复 200，均为真实控制器交互断言；但 AC 列出的 `vlm-profiles` 未入阻断清单，「仍正常」仅以 health 一条代表，未断言 observation/peripheral 等受控端路由在极简开时可用。缓解事实：阻断走同一 `BridgeUnsupportedRoutes.matches`（`src/app/src/main/java/com/obot/app/api/api_edition.kt:25-31`），tasks/wake-words 已走顶层段分支、voice 已走 voice 段分支，故属覆盖扩展而非假行为。
- 建议：将 `GET /v1/vlm-profiles` 加入阻断清单，并加一条极简开时 observation（或 peripheral）路由非 501 的断言。

## 结论

- 改测方向复核：无「迁就实现」的改测。逐处看种子改动——`test_vlm_fixture.kt:19` 中央夹具默认 `minimalMode=false`、ReadinessCheckup（:229,:376,:662）、TaskNotebook（:62）、WakeAutoStandby（:83）启动前种子全功能配置——diff 仅新增种子行，无断言删除/反转/弱化。归因成立：t0177 把新鲜默认改为极简后，这些以「空存档即全功能聊天主页」为前置的存量用例须显式种子全功能配置才能继续测其原 SUT，与既有种子模式（如同文件早已存在的 saveConfig 位点）一致；属夹具前置条件随规格更新，非把预期改成实现输出。种子合法性另有防掩盖证据：新鲜默认 `true` 由 `LocalAgentConfigTest.kt:64` 直断生产 `AgentConfig()` 钉住，夹具默认 false 不冒充该断言。危险模式扫描（恒真断言、删/反转 expect、注释断言、skip/only、静默注解、阈值掩盖）于测试 diff 无命中；`SurfaceRuntime.minimalMode` 是既有测试架构中对 OpenApiRuntime 边界依赖的替身，被测对象 OpenApiController 门禁逻辑真实执行，不构成 mock 被测逻辑；开关测试用 `performClick` 真实交互后回读 store 双向断言。f0001 的问题与种子合法性无关，是同类种子漏改一处导致交付套件实际红灯、打勾失实。
- 本轮新发现：3 条（important 1、minor 2）
- 未进表的提示：范围条「备份导入保留当前设备侧选择」实现于 `src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt:536`（导入时取现存配置），但既有导入用例（`api_full_surface_test.kt:1393` 一带）无 minimalMode 保留断言；该条不在 AC 内，仅作覆盖扩展提示。另 `StandaloneOpenApiRuntime.minimalModeEnabled`（:506）读 store 的真实接线无单测、由真机证据覆盖。
- 总体判断：FAIL。f0001 使 AC-0005 打勾作废；device_verify.json 对 AC-0004 的支撑成立于 standalone 路径——存量升级保持聊天主页的文字对照、极简开时面板形态（标题「电脑控制端」、无聊天输入框、设置按钮可见）与 tasks/voice 501+精确 error_code、health 200、关闭后聊天主页与 tasks 回 400 业务校验，均有结构化回执字段；其 note 所述「无 VLM 时开关拒存」缺陷与新增回归测试 `open_api_settings_ui_test.kt:143` 互证。局限：该 JSON 为实施侧自写摘要，无原始请求/响应转录、截图或包版本锚点，bridge 隐藏分支未覆盖（见 f0002），故 AC-0004 只给 trust_prior。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`LocalAgentConfigTest.kt:63-72` 以真实 encode/decode 钉住新鲜默认 true、双值往返、删字段解码 false，reviewer 双变体过滤复跑通过。
- AC-0002：TICK-VALID，re_verified。`api_full_surface_test.kt:1252` 真实控制器门禁断言四路由 501+精确 error_code、health 200、关时恢复 200，reviewer 双变体过滤复跑通过（vlm-profiles 缺口见 f0003 minor）。
- AC-0003：TICK-VALID，trust_prior。开关即时落盘经 `open_api_settings_ui_test.kt:143-159` 真实点击+回读双向断言并由 reviewer 复跑通过；重定向开启分支与设置入口可见性依赖 device_verify.json 的 standalone 真机证据，bridge 隐藏分支无测试/证据（f0002）。
- AC-0004：TICK-VALID，trust_prior。device_verify.json 给出升级保持全功能、开极简进面板且 tasks/voice 501+health 200、关极简恢复聊天主页与 tasks 400 非门禁校验的完整对照（结构化 error_code 字段），reviewer 不执行真机命令、依赖该已落盘证据。
- AC-0005：TICK-VOID，re_verified。reviewer 全量复跑 standalone 846 tests 1 failed（ObotVisualAndEndToEndTest.kt:198），隔离复跑同红，交付内容上三套全绿不成立（f0001）。

coverage = 3/5

建议合并前人工抽查 trust_prior 项。

verdict: FAIL

## Round 2 (2026-12-12T00:10:36+08:00)

reviewed_scope: 61c6f9ed0f365da7

## Findings

无新 finding。本节只写前轮复核结论。

## 结论

- 前轮 finding 复核：
    - `t0177_test_f0001`：已消除。`ObotVisualAndEndToEndTest.kt:193` 与 `:479` 两处 setup 均在首次 `buildActivity(MainActivity)` 前种子全功能配置，原 `llAlertStack` 可见断言（`:200`）未动。种子合法性与 R1 已认可位点同构：`testAgentConfig` 的 `minimalMode` 默认 `false`（`src/app/src/test/java/com/obot/app/agent/test_vlm_fixture.kt:19`）只是恢复该用例「全功能聊天主页」前置，新鲜默认 `true` 仍由生产对象直断钉住（`LocalAgentConfigTest.kt:64`），不冒充默认证据。reviewer 隔离复跑该类 2 tests 全通过（R1 隔离同用例为红），standalone 全量 847 tests 0 failures。
    - `t0177_test_f0002`：已消除。重定向开分支新增 `ReadinessCheckupTest.kt:658-670`：种子 `minimalMode=true`（`:664`）启动 MainActivity，精确断言下一意图组件为极简面板（`:668`）且活动结束中（`:669`）；standalone 变体该用例真实执行非跳过（结果 XML `skipped=false`），复跑通过。bridge 变体由 `:660` 的 `Assume` 跳过（`skipped=1`）属如实披露的变体门控而非弱化：生产谓词在非 standalone 直接返回假（`MainActivity.kt:264`），且无 `testStandalone` 源集可替代，standalone 变体已提供证据；三入口共用同一私有谓词（`MainActivity.kt:262-269`），关分支由既有种子全功能配置的大量 MainActivity 用例间接覆盖（本轮全量绿）。bridge 设置入口隐藏新增 `bridge_home_ui_test.kt:108-112`，真实启动面板后精确断言 `GONE`，复跑通过。残余：standalone 设置入口可见/可点击仍无自动用例，由真机证据与布局/代码静态事实支撑，AC-0003 对应子行为记 `trust_prior`。
    - `t0177_test_f0003`：已消除。`api_full_surface_test.kt:1256-1268` 阻断清单补 `GET /v1/vlm-profiles`（`:1261`），五路由均精确断言 501 与 `error_code`；新增极简开时 `observation` 200（`:1268`）作受控端代表，health 200 与关时 transcript 恢复 200 保留。reviewer 双变体过滤与全量复跑均通过。
- 改测方向复核：无迁就实现的改测。本轮测试 diff 只有新增种子行与新增用例，无断言删除/反转/弱化；`Assume` 已调查如上，不构成条件跳过弱化（standalone 证据真实执行、bridge 跳过计数可审计）。危险模式扫描（恒真断言、删测试、`.skip`/`.only`、阈值掩盖、存在即通过冒充行为证据）无其余命中。
- 本轮新发现：0 条
- 未进表的提示：可选覆盖扩展——standalone 变体下极简面板设置按钮可见且点击进设置的自动断言、`onNewIntent` 入口单独驱动、peripheral 路由在极简开时非 501 的断言（现以 health+observation 为受控端代表）。三者均不影响本轮结论。
- 总体判断：PASS。前轮唯一 blocking（f0001）已消除，两条 minor 已按其建议补齐自动证据；reviewer 全量复跑三套单测指定命令全绿，无未解决 critical/important，AC 复验无 TICK-VOID。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`LocalAgentConfigTest.kt:63-71` 以真实编解码钉住新鲜默认 true、双值往返、缺字段解码 false，reviewer 双变体全量复跑包含该类且全绿。
- AC-0002：TICK-VALID，re_verified。`api_full_surface_test.kt:1252-1270` 五路由（含 vlm-profiles）精确 501+`UNSUPPORTED_IN_MINIMAL_MODE`、health/observation 仍 200、极简关时 transcript 恢复 200，reviewer 过滤与双变体全量复跑通过。
- AC-0003：TICK-VALID，trust_prior。开关即时落盘回读由 `open_api_settings_ui_test.kt` 的 `minimal mode switch persists even without vlm config` 覆盖（本轮全量含该类全绿）、重定向开分支 standalone 真实执行（`ReadinessCheckupTest.kt:659-669`）、bridge 设置入口隐藏（`bridge_home_ui_test.kt:109-112`）均有自动证据；standalone 面板设置入口可见/可进设置仍依赖 `evidence/device_verify.json:6,12` 真机证据。
- AC-0004：TICK-VALID，trust_prior。[deploy] 项，依赖已落盘 `evidence/device_verify.json` 的升级保持全功能、开极简进面板且 tasks/voice 回 501、关极简恢复的完整对照，reviewer 不执行真机命令。
- AC-0005：TICK-VALID，re_verified。reviewer 在 worktree 内全量复跑三套：standalone 847 tests、bridge 861 tests（skipped=1 为上述变体门控 Assume）、testapp 20 tests，failures/errors 均为 0 且构建成功；R1 的 TICK-VOID 已随 f0001 修复消除。

coverage = 3/5

建议合并前人工抽查 trust_prior 项。

verdict: PASS
