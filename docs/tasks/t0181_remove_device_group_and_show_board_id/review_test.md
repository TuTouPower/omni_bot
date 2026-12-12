# Task review t0181（reviewer_focus: 测试）

- task：`t0181_remove_device_group_and_show_board_id`
- spec：`docs/tasks/t0181_remove_device_group_and_show_board_id/task.md`
- diff_anchor：`5a0b33c6b5129da88ecf59aac54f93cfa76fc2b3`
- target：`git diff 5a0b33c6b5129da88ecf59aac54f93cfa76fc2b3`
- round：1
- reviewed_at：2026-12-12T07:53:44+08:00

reviewed_scope: 173706d50307f116

## Findings

### t0181_test_f0001 - GET /v1/peripheral 与 GET /v1/device 的 board_id 无测试锁定

- 严重度：important
- 锚点：AC-0005（两端点须回读同一硬件 ID，三形态）
- 位置：`src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt:136`、`:218`；`src/app/src/test/java/com/obot/app/api/open_api_server_test.kt:131`、`:173`
- 问题：生产实现分别以 `.put("board_id", snap.boardId)` 与 `.put("board_id", peripheral.boardId)` 填充两端点，但全仓测试对 `board_id` 的断言仅有解析、实时保持与 mDNS 优先三处（`HidProtocolTest`、`BleHogpReadinessAndReconnectTest`、`LanDiscoveryTest`）。端点测试使用自带 `peripheralJson()`/`deviceJson()` 覆写的 FakeRuntime（从不输出 `board_id`），生产 `deviceJson()` 用例（`api_full_surface_test.kt:1744` 起）只断言 model/屏幕/电量等字段。删除两处 `.put("board_id", …)` 后现有测试仍全绿；已绑未连形态在端点侧更无用例（mDNS 侧只有纯函数层泛型 fallback 字符串，`lan_discovery_test.kt:148` 起）。
- 建议：用 `installTestPeripheralSnapshot` 装入含 `boardId` 的快照，经真实 `StandaloneOpenApiRuntime` 断言两端点 `board_id` 等于该值，并覆盖已绑未连形态的期望值。

### t0181_test_f0002 - 极简面板 USB 分支与全功能界面板号展示无测试锁定

- 严重度：important
- 锚点：AC-0005（极简面板、全功能界面回读同一硬件 ID，USB 直连不再缺失板号）
- 位置：`src/app/src/main/java/com/obot/app/ui/bridge_home_activity.kt:334`；`src/app/src/main/java/com/obot/app/ui/AgentSettingsActivity.kt:495`；`src/app/src/test/java/com/obot/app/ui/bridge_home_ui_test.kt:416`
- 问题：极简面板 USB 分支为 `boardId.ifBlank { linkSummary }`，但既有 USB 用例快照未设 `boardId`（默认空串），只断言回退文案 `USB 有线直连 · USB CDC /dev/tty.usbmodem1101`——USB 分支完全不读 `boardId` 时该用例仍绿。BLE 用例只设 `deviceName` 未设 `boardId`，且 BLE 分支本就只读广播名（`:336` 起），板号传播断裂不可见。全功能界面 `append(" ｜ 板号 ${snap.boardId}")` 在测试侧零命中（grep 测试源码无「板号」断言，设置页相关快照 `boardId` 均为空串），删该追加行测试仍绿。
- 建议：极简面板补 USB 快照（`transport=USB_CDC`、`boardId="AI Fei-XXXXXX"`、`linkSummary` 为异值）断言状态文本含板号非链路摘要；全功能界面补已连快照断言 `tvPeripheralStatus` 含板号。

### t0181_test_f0003 - 板号三态断言承重不足：解析缺 USB 形态与非字符串拒绝、建连传播缺失、优先断言真空

- 严重度：important
- 锚点：AC-0005（三形态）、AC-0007（严格解析兼容）
- 位置：`src/app/src/test/java/com/obot/app/bridge/HidProtocolTest.kt:50`、`:62`；`src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt:3680`、`:3614`；`src/app/src/test/java/com/obot/app/api/lan_discovery_test.kt:142`
- 问题：解析——带 `board_id` 的 JSON 只有 BLE 形态一例（`:63`），USB 形态变量（`:50` 的 `usb`）输入根本无 `board_id` 字段、只断言空串，USB 直连解析路径未验；非字符串 `board_id` 的严格拒绝（`hid_protocol.kt:69` 起抛 `HidProtocolException`）无用例，与同文件 mic/transport/pairing 字段均有坏值循环形成不一致，`null` 分支亦未验。保持——`applyLiveStatusJson` 保持逻辑有强断言（`BleHogpReadinessAndReconnectTest.kt:145` 起）成立，但建连快照传播 `boardId = status?.boardId.orEmpty()`（`standalone_agent_host.kt:3680`）与身份名回退（`:3614`）无断言：其假传输 `MutableBleTransport` canned status（`BleHogpReadinessAndReconnectTest.kt:87`）不含 `board_id`，全部 `buildConnectedPeripheralSnapshot` 用例不断言 `boardId`。优先——`usbBoard` 拷贝把 `deviceName` 清空（`lan_discovery_test.kt:143`），注释声称「优先于广播名」但该设置下与广播名顺序无关，只证明优先于 MAC；`transport` 仍为 BLE_GATT 而非 USB_CDC，命名与场景不符。实现顺序若改成deviceName 优先，该用例仍绿。
- 建议：解析补 `usb_abs`+`board_id` 用例与非字符串/null 坏值用例；`MutableBleTransport` canned status 增加可控 `board_id` 并在建连快照断言；优先用例保留非空异值 `deviceName` 同时设 `boardId`，断言取板号。

### t0181_test_f0004 - 固件 statusJson 的 board_id 输出无 host harness 断言

- 严重度：important
- 锚点：AC-0004（status 回执含板号且与蓝牙广播名一致）
- 位置：`src/firmware/hid_bridge/hid_bridge.ino:315`；`tests/unit/hid_session/session_cases.cpp:69`、`:1148`
- 问题：statusJson 新增 `esp_read_mac(ESP_MAC_BT)` + `deriveBleName` 拼 `board_id` 字段，host harness 已编译真实 sketch 并在同文件断言 `advertised_name/begin_name == "AI Fei-A1B2C3"`（`:71`、`:73`，stub MAC 由 `tests/unit/firmware_stubs/esp_mac.h:14` 固定），且在 pairing 场景对同一 `statusJson()` 字符串断言了相邻字段（`:1148` 起 `ble_paired` 等），唯独无 `board_id` 子串断言。删除 ino 的 board_id 代码块后 87 个 hid_session 用例仍可全绿（本次重跑 87 passed 仅证明编译与既有行为）；现有 `test_firmware_board_identity.py` 只验头文件派生函数，不触 sketch 的字段名/MAC 类型接线，`esp_read_mac` stub 忽略类型参数故错用 WIFI MAC 也测不出。
- 建议：在 session_cases 已取 `statusOpen/statusClosed` 处各加一条 `CHECK(find "\"board_id\":\"AI Fei-A1B2C3\"")`，并断言其值等于 `ble_sdk::advertised_name`，锁住「与广播名一致」。

### t0181_test_f0005 - AC-0003 极简首屏不显示 device_id 被删断言后无负向锁定，设置页小字断言只验前缀

- 严重度：important
- 锚点：AC-0003（device_id 极简首屏不出现、仅设置页小字保留）
- 位置：`src/app/src/test/java/com/obot/app/ui/bridge_home_ui_test.kt:177`、`:214`；`src/app/src/test/java/com/obot/app/ui/open_api_settings_ui_test.kt:99`
- 问题：原 `tvBridgeDeviceId` 文本断言随视图删除而删，但新语义「极简首屏不出现 device_id」无等价负向断言：界面文本扫描（`:214` 起）只排除大模型/VLM/唤醒词/发送等词，不查 `device_id:`。若日后往极简面板加回一个显示 device_id 的视图并赋值，测试仍绿（现有 EditText 精确集合断言只锁输入框）。设置页侧 `tvDeviceIdSmall` 只断言 `contains("device_id:")`，deviceId 为空串或错值时仍绿，未验实际持久 ID。
- 建议：极简用例文本扫描追加 `assertFalse(texts.any { it.contains("device_id:") })`；设置页改为精确断言文本等于 `device_id: ${store.deviceConfig().deviceId}`。

### t0181_test_f0006 - find_devices.ps1 在无 pwsh 环境无负向静态断言

- 严重度：minor
- 锚点：AC-0006（三脚本输出不含分组键）
- 位置：`tests/unit/test_user_skill_contract.py:48`
- 问题：py/sh 由精确字段集 `EXPECTED_FIELDS`（`:16`）锁定了无分组键；ps1 的精确字段集断言只在 `shutil.which("pwsh")` 存在时执行（`:60` 起），本机无 pwsh 时只剩静态 token 正向检查（`:51`），无 `device_group` 负向断言。Windows 口径虽有真机结论（蓝图 t0168 记录），但非 pwsh 环境下 ps1 回退加回分组字段不可见。
- 建议：静态检查追加 `assert "device_group" not in ps1`。

### t0181_test_f0007 - mutationError 控制字符分支无测试

- 严重度：minor
- 锚点：AC-0002（设备名称控制字符校验语义保持不变）
- 位置：`src/app/src/main/java/com/obot/app/agent/device_identity.kt:56`；`src/app/src/test/java/com/obot/app/agent/open_api_risk_config_test.kt:108`
- 问题：本次改签内保留的控制字符拒绝分支无用例（现有用例只覆盖空名、超长、合法名）。预存缺口，非本次回归，但该函数正在本 task 修改面内、AC-0002 明文含此语义，删此分支测试仍绿。
- 建议：补内部含控制字符的入参（例如 a + U+0001 + b，避开 trim 对两端字符的吞噬）断言返回含「控制字符」的信息。

## 结论

- 改测方向复核：无迁就实现的改测。并发改测保强度有据：`LocalAgentStoreTest` 以 apiPort 替换分组作第二字段，仍四轮双向逐轮断言且端口值在合法区间；`open_api_server_test.kt:636` 以 apiPort 作并发先写字段，仍经 FakeRuntime 提交窗口钩子命中真实控制器 transform 对最新快照 apply-only-name，断言端口不被回滚；PATCH/health/mDNS/脚本的删断言均以缺键负断言或精确字段集等价替代（f0005 的极简 device_id 一处缺负向锁定，已单列）。危险模式扫描：diff 内无跳过/独占、恒真断言、注释掉断言、静默错误标注、timeout/重试放大与 mock 被测逻辑本身；FakeRuntime 属既有 SPI 边界替身。同类重跑证据：本地 `pytest tests/unit/test_user_skill_contract.py` 5 passed；`test_hid_session_firmware.py` 87 passed；JVM 定向类 HidProtocolTest、LanDiscoveryTest、LocalAgentStoreTest、OpenApiRiskConfigTest、OpenApiServerTest（40)、BridgeHomeUiTest（15)、OpenApiSettingsUiTest（14)、BleHogpReadinessAndReconnectTest（15）均绿（其中 OpenApiSettingsUiTest 与 BleHogp 首次并跑出现测试 XML 写入失败，单跑复跑通过，属本机运行环境瞬时问题，不计入 finding）。
- 本轮新发现：7 条（important 5、minor 2）
- 未进表的提示：设置页 `configJson` 与配置快照编码含分组键无负向断言，现靠源码 grep 复验（AC-0001 的证据列已注明），建议后续顺手补断言；`LocalAgentStoreTest` 并发用例中协程变量名 `regroup` 为旧分组语义命名残留（`LocalAgentStoreTest.kt:88`），只影响可读性。
- 总体判断：板号新链路在解析/实时保持/mDNS 优先三处有真断言，但端点、双界面与固件输出三侧的板号呈现无测试锁定，AC-0004/0005 打勾缺乏测试支撑，本轮 FAIL。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。worktree 源码 grep 仅剩拒绝判断与文档回 400 说明中的字符串本身，health/device/mDNS 负断言与三脚本精确字段集经重跑通过锁定主要面（设置 JSON 与快照编码面靠 grep，见未进表提示）。
- AC-0002：TICK-VALID，re_verified。OpenApiServerTest 重跑 40 例全绿，覆盖仅分组拒绝、同含分组整体拒绝且名字不变、非字符串、空名与超长；控制字符分支缺口仅 minor（f0007）。
- AC-0003：TICK-VOID，re_verified。设置页改名落盘有链路覆盖，但极简首屏无 device_id 一侧在原断言删除后无负向锁定（f0005），打勾不被测试支撑。
- AC-0004：TICK-VOID，re_verified。派生函数 host 测试 4 例通过且 ino 代码板号来源正确，但真实 sketch 的 statusJson 输出字段无 harness 断言（f0004），字段存在且与广播名一致不被锁住。
- AC-0005：TICK-VOID，re_verified。三态中保持与 mDNS 优先（对 MAC）成立，但端点与双界面板号、USB 解析形态、建连传播均无断言（f0001~f0003），「三形态×五面」远未被测试核实。
- AC-0006：TICK-VALID，re_verified。test_user_skill_contract.py 重跑 5 passed，py/sh 的 simulate 与探活输出经精确字段集断言不含 device_group；ps1 无 pwsh 环境缺口仅 minor（f0006）。
- AC-0007：TICK-VALID，re_verified。LanDiscovery 与 OpenApiServer 定向重跑绿：改名后实例名刷新与 TXT 无分组键、health 身份字段断言、旧固件无 board_id 的 status 仍可解析均有覆盖；非字符串 board_id 拒绝缺口归 f0003（锚 AC-0005）。

coverage = 7 / 7

verdict: FAIL

## Round 2 (2026-12-12T08:16:43+08:00)

reviewed_scope: 8475effa0c973c3a

### Findings

### t0181_test_f0008 - f0005 修不彻底：设置页小字仍只断言 device_id: 前缀，未锁实际 ID 值

- 严重度：important
- 锚点：AC-0003（device_id 仅在设置页以小字保留，展示的应为持久身份值）
- 位置：`src/app/src/test/java/com/obot/app/ui/open_api_settings_ui_test.kt:99`
- 问题：Round 1 f0005 的后半建议为设置页精确断言，但该文件相对 Round 1 交付零改动，仍是 `assertTrue(tvDeviceIdSmall.text.contains("device_id:"))`。极简首屏负向扫描已补（`bridge_home_ui_test.kt:181`，该部分已消除），但设置页文本若被改为空 ID、错误 ID 或设备名，仍可通过。处置表自称「小字精确值断言」与当前 diff 不符，以 diff 为准。
- 建议：改为精确断言：文本等于 `device_id: ` + `store.deviceConfig().deviceId`（保存后重渲染口径与现实现一致）。

### t0181_test_f0009 - 已绑回退的 MAC 派生板号子路径与已绑界面展示无测试

- 严重度：minor
- 锚点：AC-0005（已绑未连形态回读同一硬件 ID 的 MAC 回退子分支）
- 位置：`src/app/src/main/java/com/obot/app/agent/peripheral_actuator.kt:337`；`src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt:112`
- 问题：端点已绑用例只覆盖已绑设备有广播名（`AI Fei-112233`）一路，未覆盖名字为空时经 MAC 派生板号的回退；Kotlin 侧 `deriveBoardIdFromMac`（后三字节规则的第二实现）全仓零测试，固件 C++ 派生测试不能代证。设置页已绑（未连接）经同一派生函数展示板号的路径（`AgentSettingsActivity.kt:495` 起）亦无用例。主路径（已连快照、已绑广播名、mDNS 已绑回退）均已锁定，故仅 minor。
- 建议：给 `deriveBoardIdFromMac` 补纯函数用例（大小写 MAC、短串回退空串），并可把端点已绑用例的设备名置空、只留 MAC 再断言一次。

## 结论

- 前轮 finding 复核：f0001 已消除 — `standalone_runtime_permission_test.kt:146` 经真实 `StandaloneOpenApiRuntime` 对 peripheral 与 device 两端点以相等断言同时覆盖快照板号与已绑广播名回退（9 例重跑绿）；f0002 已消除 — 极简 USB 用例快照设板号后精确断言 `USB 有线直连 · AI Fei-84C7BB`，BLE 补设备名空时板号回退精确断言，`ReadinessCheckupTest.kt:966` 补设置页已连板号段断言（15/31 例重跑绿），已绑未连界面子路径残余归 f0009；f0003 已消除 — `HidProtocolTest.kt:68` 补 usb_abs 形态解析、`:249` 补非字符串 board_id 拒绝、BleHogp `:168` 补建连传播（假传输 canned status 新增可控 board_id）、`lan_discovery_test.kt:145` 的 both 用例保留非空异值广播名同时设板号，优先断言不再真空（10/16/11 例重跑绿）；f0004 已消除 — 生产改为单源（status 与广播同用 `BleHid::deviceName()`，`ble_hid.h:34`），源码契约测试锁 ino 使用该访问器且 statusJson 区域无 esp_read_mac，派生值本身由 harness 的广播名行为断言与 probe 测试覆盖（hid_session 87 例、board_identity 5 例重跑绿）；f0005 修不彻底 — 首屏负向扫描已补，设置页精确值未改，续列 f0008；f0006 已消除 — ps1 静态检查新增 `device_group` 负向断言，user_skill 5 例在本机无 pwsh 环境重跑绿；f0007 已消除 — `open_api_risk_config_test.kt:108` 新增内部控制字符入参断言（7 例重跑绿）。
- 改测方向复核：无迁就实现。新增断言均为精确相等或含确切片段，未见恒真、条件跳过、删断言换覆盖与 mock 被测逻辑；极简 USB 既有用例期望由链路摘要改板号系新语义（生产分支同步改为板号优先），方向正确。固件源码契约断言为结构性锁，行为侧由既有 harness 广播名断言补链，不计弱化。危险模式扫描：Round 2 diff 内无 skip/only、恒真断言、注释断言、静默错误标注与阈值掩盖。
- 本轮新发现：2 条（important 1、minor 1）
- 未进表的提示：可选覆盖扩展三项 — board_id 显式 null 分支、建连时身份名回退板号（`standalone_agent_host.kt` 连接路径）、重连刷新合并保留板号（mergeRefreshedSnapshot）均无直接用例，现有保持语义由实时推送路径覆盖；固件 harness 可再加 statusJson 子串板号断言作双保险。Round 2 期间同工作区并行 Gradle 进程一度致测试 XML 写入失败，停守护进程后单跑全绿，属环境瞬时问题，不计 finding。
- 总体判断：Round 1 的端点、双界面、解析三态、固件单源与负向锁定均真修，但 f0005 设置页精确值未修且与处置表自述不符，AC-0003 打勾仍无有效测试支撑，本轮 FAIL。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。源码 grep 零残留（拒绝字符串与文档说明除外），health/mDNS/三脚本负向断言及定向重跑（LanDiscovery 11、user_skill 5）全绿。
- AC-0002：TICK-VALID，re_verified。重跑 OpenApiServerTest 40 例与 OpenApiRiskConfigTest 7 例全绿，含仅分组/同含分组拒绝、非字符串、空名、超长与新增控制字符断言。
- AC-0003：TICK-VOID，re_verified。极简首屏负向扫描已补锁定，但设置页小字仍只验 device_id: 前缀、未锁实际 ID 值（f0008）。
- AC-0004：TICK-VALID，re_verified。固件改为板号单源且源码契约锁定 statusJson 复用广播名来源，hid_session 87 例与 board_identity 5 例重跑全绿。
- AC-0005：TICK-VALID，re_verified。端点双路、极简 USB/BLE、设置页已连、mDNS 双名优先与已绑回退均有精确或确切片段断言且定向重跑全绿；MAC 派生子分支残余仅 minor（f0009）。
- AC-0006：TICK-VALID，re_verified。user_skill_contract 5 例重跑绿，含 ps1 无 pwsh 时的 device_group 静态负向断言与三脚本精确字段集。
- AC-0007：TICK-VALID，re_verified。LanDiscovery 11 例、OpenApiServer 40 例、HidProtocol 10 例重跑绿，覆盖改名刷新、health 身份语义与新字段严格解析（含非字符串拒绝）。

coverage = 7 / 7

verdict: FAIL

## Round 3 (2026-12-12T08:29:44+08:00)

reviewed_scope: 0a1fd14356a6b143

### Findings

无新 finding。

## 结论

- 前轮 finding 复核：f0008 已消除 — `open_api_settings_ui_test.kt:99` 改为全文相等断言（文本等于 `device_id: ` + 持久化 deviceId），空值、错值或误显设备名均会失败，OpenApiSettingsUiTest 重跑 14 例全绿；f0009 已消除（主体）— `lan_discovery_test.kt:148` 起以精确相等断言锁定按设备地址命中候选优先于首候选、无快照身份时回退首候选、`deriveBoardIdFromMac` 对完整 MAC 的派生结果及空串/无效串的空回退，极简面板新增冷启已绑未连集成用例（`bridge_home_ui_test.kt` cold start 用例，16 例重跑绿），端点已绑回退用例在生产抽取 `resolveBondedBoardId` 后重跑仍绿（StandaloneRuntimePermissionTest 9 例）。两条均无换形式弱化：新增断言全为精确相等或复合文本中的确切板号片段。
- 改测方向复核：无。生产将已绑板号解析抽为统一函数并由端点、设置页与极简面板三处复用，测试以相等断言锁定匹配、回退与空值语义；未见删断言、反转预期、恒真断言、条件跳过或 mock 被测逻辑，危险模式扫描无命中。
- 本轮新发现：0 条
- 未进表的提示：可选覆盖扩展 — 按设备名命中候选分支、快照板号短路优先、空候选列表、小写 MAC 输入与设置页已绑未连展示集成均无直接用例，现有地址命中/首候选回退/派生函数断言已覆盖主路径；另 Round 1 未进表项（board_id 显式 null、合并刷新保留）仍属可选扩展。
- 总体判断：Round 2 唯一阻断项 f0008 与 minor f0009 主体均真修，无未解决 critical / important，全部 AC 打勾有测试支撑，本轮 PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。源码 grep 零残留（拒绝字符串与文档说明除外），负向断言与三脚本契约在前两轮重跑已锁、本轮相关类（LanDiscovery 11 例）重跑全绿。
- AC-0002：TICK-VALID，re_verified。重跑 OpenApiServerTest 与 OpenApiRiskConfigTest 构建成功，覆盖分组拒绝、非字符串、长度与控制字符校验。
- AC-0003：TICK-VALID，re_verified。极简首屏负向扫描在位，设置页小字改为与持久 deviceId 全文相等断言（OpenApiSettingsUiTest 14 例重跑绿）。
- AC-0004：TICK-VALID，re_verified。固件板号单源与源码契约、hid_session 广播名行为链在 Round 2 重跑已证（87 例），本轮该面无回退改动。
- AC-0005：TICK-VALID，re_verified。端点双路、双界面已连展示、极简冷启已绑展示、mDNS 双名优先与已绑解析均有断言，本轮重跑 BridgeHomeUi 16 例、ReadinessCheckup 31 例、StandaloneRuntimePermission 9 例全绿；MAC 派生子分支残余仅可选扩展（见未进表提示）。
- AC-0006：TICK-VALID，re_verified。脚本契约在 Round 2 重跑 5 例全绿（含 ps1 静态负向断言），本轮脚本与契约文件无回退改动。
- AC-0007：TICK-VALID，re_verified。改名刷新、health 身份语义与严格解析在前轮重跑已证，本轮 LanDiscovery 11 例重跑全绿且解析文件无回退改动。

coverage = 7 / 7

verdict: PASS

## Round 4 (2026-12-12T08:32:11+08:00)

reviewed_scope: 1aeb668a56d0a9b7

### Findings

无新 finding。

## 结论

- 前轮 finding 复核：Round 3 无遗留阻断项；本轮复核 Round 3 以来新增的 mDNS 多板保留场景用例（`standalone_runtime_permission_test.kt:188` `discovery identity prefers retained snapshot board over first bonded candidate`）——已消除其要锁定的同源分歧：生产 `discoveryIdentity` 的已绑回退由旧首候选标签改为与端点/面板同源的 `resolveBondedBoardId` 解析，用例在双已绑候选（A/B）下经 `sync` 置上下文后以相等断言锁定广播 peripheral 为保留板 B 而非首候选 A，StandaloneRuntimePermissionTest 重跑 10 例全绿；断言为精确相等，无换形式弱化。须注明一处构造混同：快照同时保留 B 的 boardId 与 MAC 地址，两条保留路径任一均可达 B，故该用例锁定的是结果（广播取保留板）而非 boardId 短路与地址命中中哪一条起作用——后者已有 Round 3 的 resolveBondedBoardId 按址命中单元断言分开覆盖，合并看主路径已锁，此混同仅列提示、不计 finding。
- 改测方向复核：无。新增用例为追加精确断言，未删改既有断言，未见恒真、条件跳过、mock 被测逻辑或阈值掩盖；生产侧同源抽取使端点、设置页、极简面板与 mDNS 广播共用同一解析函数。
- 本轮新发现：0 条
- 未进表的提示：可选拆分多板用例为仅 boardId 保留与仅地址保留两子场景，以分别锁短路优先与地址命中；已绑候选首个的判定依赖 bondedDevices 集合序，纯函数层已用显式有序列表锁住该语义。Round 3 未进表项（按名命中、空候选、小写 MAC 等）仍为可选扩展。
- 总体判断：新增 mDNS 多板用例真实锁定同源解析结果，无未解决 critical / important，全部 AC 保持有效，本轮 PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。本轮改动面（runtime 同源解析与多板用例）无 device_group 残留，LanDiscovery 11 例重跑全绿。
- AC-0002：TICK-VALID，re_verified。Round 3 重跑的 OpenApiServer 与控制字符断言在本轮无回退改动。
- AC-0003：TICK-VALID，re_verified。Round 3 精确值断言在本轮无改动，维持其锁定强度。
- AC-0004：TICK-VALID，re_verified。固件单源与行为链在 Round 2 重跑已证，本轮无回退改动。
- AC-0005：TICK-VALID，re_verified。新增多板场景经生产 discoveryIdentity 以相等断言锁定广播取保留板 B（StandaloneRuntimePermissionTest 10 例重跑全绿），与端点/面板同源解析一致。
- AC-0006：TICK-VALID，re_verified。脚本契约在 Round 2 重跑已证，本轮无回退改动。
- AC-0007：TICK-VALID，re_verified。改名刷新与严格解析在前轮重跑已证，本轮 LanDiscovery 11 例重跑全绿。

coverage = 7 / 7

verdict: PASS
