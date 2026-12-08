# Task review t0118（reviewer_focus: 测试）

- task：`t0118_ble_hogp_reconnect_and_hid_readiness_split`
- spec：`docs/tasks/t0118_ble_hogp_reconnect_and_hid_readiness_split/task.md`
- diff_anchor：`380efc138c5b9fdbef9f31b5385638178e9b3293`
- target：`git diff 380efc138c5b9fdbef9f31b5385638178e9b3293`
- round：1
- reviewed_at：2026-12-08T23:28:41+08:00

reviewed_scope: defd81cec1f26fa1

## Findings

### t0118_test_f0001 - HidProtocolTest 重写净删既有负向断言与字段断言，且删除与本 task 契约无关

- 严重度：important
- 锚点：危险模式「删除/反转 expect」；失败场景：`parseWakeList` 对非 JSON、`words` 非数组、条目非字符串的拒绝逻辑，或 `status` 的 `ble_abs`/`path_guard`/`keyboard` 解析若退化，当前全量单测（本地重跑 317 项全绿）仍会通过，协议错误契约静默失守。
- 位置：`src/app/src/test/java/com/aiou/agent/bridge/HidProtocolTest.kt:49`（`parseStatus requires usb and ble states and computes hidReady and bleHidReady`）、`:95`（`parseStatus validates optional ble pairing window fields under full usb and ble contract`）、`:117`（`parseWakeList uses structured JSON and supports empty catalog or escaped strings`）
- 问题：diff 将两处 `parseStatus` 测试重写为只校验 `usb`/`ble`/`hidReady`/`bleHidReady`，同时删除了与本 task 无关的既有断言：
    1. 三种模式下 `bleAbsCapable` / `pathGuard` / `keyboardEnabled` 的取值断言（9 条，含 `keyboardEnabled=true` 的 `ble_rel` 分支）；`BleHidClientTest` 只断言 `bleAbsCapable`/`pathGuard` 为 true，`keyboardEnabled` 目前无任何断言。
    2. 省略可选配对字段时 `blePaired` / `pairingWindowOpen` / `pairingWindowRemainingSec` 应为 null 的 3 条断言。
    3. `pairing_window_remaining_sec: true` 非整数拒绝用例。
    4. `parseWakeList` 的 `not json`、`words` 非数组、条目非数字字符串三个非法载荷拒绝用例整段删除。
        t0118 只需要在旧 payload 上补 `"usb"`/`"ble"` 必填字段；上述 4 类删除既非 spec 要求（AC-0001 只要求新增两字段的严格解析），也无等价或更高层测试替代（`grep` 全仓仅此一处调用 `parseWakeList`，无其他负向覆盖）。测试注释只解释了 `usb`/`ble` 必填，未对净删部分给出归因。
- 建议：在新测试中恢复三模式能力字段断言与可选字段 null 断言；保留 `pairing_window_remaining_sec: true` 拒绝用例；恢复 `parseWakeList` 非法载荷循环（payload 无需改动）。若确要退役某条，需在注释与 `progress.md` 写明理由与替代覆盖。

### t0118_test_f0002 - 固件 `status.usb` 精准上报无直接断言，blueprint 声明与测试不符

- 严重度：minor
- 锚点：AC-0001（固件状态 JSON 持续精准反映 `"usb"`（`"ok"`/`"asleep"`）缺测试证据）
- 位置：`tests/unit/hid_session/session_cases.cpp:63`；`docs/blueprint/testing.md:15`
- 问题：新增会话用例只断言 `"ble":"unavailable"` / `"ble":"ok"` 与 `"mode"`，`tests/unit` 全目录没有任何 `"usb":"ok"` / `"usb":"asleep"` 断言。固件 `statusJson()` 的 `usb` 表达式（`hid_bridge.ino:266`）若写反或退化为常量，全部固件测试仍绿。`docs/blueprint/testing.md:15` 却声称已「增补 `status` 的 `usb`/`ble` 字段…断言」，与实际交付不符。
- 建议：在新增场景中断言 BLE 路径 `"usb":"asleep"`，并在已有 USB 挂载场景（如 `unified_usb_*` / USB hotplug 用例）断言 `"usb":"ok"`；同步修正 `testing.md` 表述。

### t0118_test_f0003 - 端侧状态通知分发与「非绿色 / 就绪后隐藏」视觉态只验证了文本，未验证接线与颜色

- 严重度：minor
- 锚点：AC-0001（端侧获取通道）、AC-0002（非绿色异常态、就绪时隐藏异常条并放行）
- 位置：`src/app/src/test/java/com/aiou/agent/bridge/BleHogpReadinessAndReconnectTest.kt:126`、`:184-205`；`src/app/src/main/java/com/aiou/agent/bridge/ble_gatt_transport.kt:341`；`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:798`
- 问题：AC-0001 的「更新并可供端侧获取」由测试直接调用 `StandaloneAgentHost.applyLiveStatusJson` 覆盖，绕过了 `BleGattTransport` 的 `NOTIFY_UUID` 订阅（`ble_gatt_transport.kt:227`）与 `onCharacteristicChanged`/`onStatusJson` 分发（`:341`）；该分发若未接上或 UUID 判断写错，测试仍绿且手机端只会停留在旧快照。AC-0002 只断言徽章文案、`peripheral_link` 的 `WARNING` 与告警行/修复入口存在，未断言顶栏背景/圆点、设置页绿点的非绿色取值，也未在 BLE 路径就绪时断言告警条隐藏（`ReadinessCheckupTest` 仅有 `usb_abs` 就绪的隐藏断言）。设置页「后台待命与四项体检」行也未断言转为「N 项待处理」。
- 建议：为 transport 增加一个可注入 fake `BluetoothGatt`/特征值的分发测试，或把状态通知解码抽成可测纯函数并在 transport 侧只做转发；补充 BLE 就绪时的徽章绿色与 `llAlertStack.visibility == GONE` 断言，以及分裂态下顶栏/设置页圆点颜色断言（可通过 `GradientDrawable`/`getColor` 读取）。

### t0118_test_f0004 - AC-0004 只测 coordinator 纯状态机，SMP 退让、nudge 与重连接线未覆盖

- 严重度：minor
- 锚点：AC-0004（错峰建链与加密窗口、并发/断连重连；覆盖扩展）
- 位置：`src/app/src/test/java/com/aiou/agent/bridge/BleHogpReadinessAndReconnectTest.kt:291`；`src/app/src/main/java/com/aiou/agent/bridge/ble_hogp_coordinator.kt:62`；`src/app/src/main/java/com/aiou/agent/bridge/ble_bridge_session.kt:92`
- 问题：现有用例用 fake `releaseGattSession` / `reconnectGattSession` 验证有界释放/回连顺序，属有效状态机测试；但 `smpSettleDelayMs()`（SMP 退让窗，AC-0004 的「错峰加密窗口」核心）与 `nudgeHidHost` 调用从未断言，`BleBridgeSession` 新增的 `beforeReconnectAttempt` 及 `handleLinkTransition` 重连后 `buildConnectedPeripheralSnapshot` 刷新→再次 `connectPeripheral` 的接线完全没有离线测试。若自动重连路径漏掉 coordinator 或 SMP 延迟被删，当前测试仍绿。
- 建议：补 `smpSettleDelayMs` 在输入已挂载/未挂载时的返回值断言与 `nudgeHidHost` 调用计数；用可注入 `connectTransport`/`resolveReconnectDevice` 的 `BleBridgeSession` 测试验证重连前回调触发与断连恢复后的快照刷新。

## 结论

- 改测方向复核：契约新增 `usb`/`ble` 必填字段导致的 fixture 更新（`StandaloneRuntimeWiringTest`、`BleHidClientTest`、`BleAbsFallbackExecutorTest`、`PointerExecutorTest`、`CompactScreenshotTest`、`SuperappObserverTest`、`OtaSettingsUiTest`、`StandaloneStandbyUiTest`）属于规格变更驱动的合法同步，无「迁就实现」的预期改写。`HidProtocolTest` 的重写混入了未归因的断言删除，见 `t0118_test_f0001`。
- 本轮新发现：4 条（important 1、minor 3）。
- 未进表的提示：本地重跑 `:app:testDebugUnitTest` 为 317 项、0 失败 0 跳过（不含 `:testapp`），`pytest tests/unit` 78 项通过，与 `progress.md` 的「337 项」口径不同，不影响结论；`BleHogpPolicy.INSTANT` 未被生产代码或测试使用，交 code reviewer 判断；`docs/findings/d0009` 与本 task 测试轴无关。
- 未进表的提示（scope 漂移）：本报告 `reviewed_scope` 按派审注入值 `defd81cec1f26fa1` 记录；该值对应 `src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt` 无障碍微调尚未回退时的状态。该微调于派审后回退（`progress.md` 23:15 条目已记录，因触发 `WakeAutoStandbyTest` 竞态），当前 worktree 复算指纹为 `0f860e264858b921`。测试相关文件在派审后未再变化，本报告 findings 按当前交付内容复验；按 scope 规则该漂移需在下一轮重新派审。
- 总体判断：AC 打勾均有真实测试支撑，无恒真断言或 mock 被测逻辑；但 `HidProtocolTest` 净删既有负向断言属危险模式且无归因，需恢复后方可 PASS，故本轮 FAIL。
- 系统性 follow-up：无。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`HidProtocolTest` 覆盖 `usb`/`ble` 必填、非法枚举、缺失字段拒绝与 `hidReady`/`bleHidReady` 派生；`BleHogpReadinessAndReconnectTest` 覆盖 `ble` 由 `unavailable`→`ok`→`unavailable` 时快照翻转；固件新场景验证订阅变化即时推送 `ble` 状态。固件 `usb` 字段缺直接断言已单列 minor。
- AC-0002：TICK-VALID，re_verified。新 Robolectric 用例断言 `peripheral_link` 非 ready/WARNING/`RECONNECT_PERIPHERAL`、主页徽章「输入未就绪」、告警行与「恢复输入」入口、设置页连接状态文案、启动系统蓝牙设置 Intent，以及 `runManagedGoal` 阻断且不进入 runner；`ReadinessCheckupTest` 覆盖 USB 就绪时告警条隐藏。
- AC-0003：TICK-VALID，re_verified。新用例断言 HID 未就绪时不调用探测、不写 `UNSUPPORTED`、探测中途掉线不落盘、恢复后正常写 `SUPPORTED` 并下发 `in_mode ble_abs`；`BleAbsFallbackExecutorTest` 仍覆盖真实不支持时回退 `ble_rel` 并缓存 `UNSUPPORTED`。
- AC-0004：TICK-VALID，re_verified。`BleHogpCoordinator` 用例验证 400ms HOGP 优先窗、1 轮 ACL 释放/回连恢复、达上限 2 轮后保留 `connected=true && hidReady=false` 的诚实态；固件会话用例验证订阅状态变化即时推送，支持「不假在线」契约。
- AC-0005：TICK-VALID，trust_prior。依赖魅族 20 真机与物理 ESP32-S3；依据 `progress.md` 记录与 `.scratch/t0118_device_verify/hogp.txt`（`HOGP connection state=2`）、`input.txt`（枚举 `AI Fei Bluetooth HID` 节点）、任务成功截图，无法离线独立复验。

coverage = 4 / 5

verdict: FAIL

## Round 2 (2026-12-09T00:31:00+08:00)

- round：2
- reviewed_at：2026-12-09T00:31:00+08:00
- 复核基准：`git diff 380efc138c5b9fdbef9f31b5385638178e9b3293`（含未跟踪交付文件，按当前 worktree）
- 复跑：`pytest tests/unit` 545 passed；`pytest tests/unit/test_hid_session_firmware.py` 78 passed；`:app:testDebugUnitTest` 319 tests / 0 failed / 0 skipped；`:testapp:testDebugUnitTest` 19 tests / 0 failed；新增 `BleHogpReadinessAndReconnectTest` 7 项全绿
- 说明：派审注入的指纹 `0b43cdd4749073d9` 与当前 worktree 复算值不一致。派审后实施侧仍在修改（`task.md` 打勾、三个测试夹具、`standalone_agent_host.kt` / `pointer_executor.kt` 的重连复位与在线校验），本报告按当前 worktree 复验并记录当前指纹。

reviewed_scope: 8d611bdc65ddfebe

### t0118_test_f0005 - AC-0005 打勾缺少最终构建的真机证据：部署验证早于派审后的行为改动

- 严重度：important
- 锚点：AC-0005（`[deploy]` 真机验证）；失败场景：最终构建的「多次断连/唤醒自动重连后绿色就绪、不触发 `err hid unavailable`、关闭/重开系统「输入设备」自动恢复」没有在最终代码上验证，AC-0005 的打勾只对应旧构建。
- 位置：`docs/tasks/t0118_ble_hogp_reconnect_and_hid_readiness_split/task.md:58`；`.scratch/t0118_device_verify/`（`hogp.txt`/`input.txt`/`agent_task_success.png` 时间 23:05，`*_final.*` 时间 23:18）；`docs/tasks/t0118_ble_hogp_reconnect_and_hid_readiness_split/progress.md` 的 23:15 与 23:50 条目
- 问题：23:15 条目记录的魅族 20 真机验收对应的产物是 23:05/23:18 的 `dumpsys` 与截图；此后交付又发生了会改变 AC-0005 所测行为的生产代码修改：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt`（断链/重连撤销就绪位、`canApplyReconnectedRefresh` 会话与链路在线校验，23:45—00:22）、`src/app/src/main/java/com/aiou/agent/executor/ble_pointer_preference.kt`（探测缓存 schema 迁移，23:43）、`src/app/src/main/java/com/aiou/agent/bridge/ble_hid_client.kt`（就绪默认值 fail-closed，23:44）、`src/firmware/hid_bridge/hid_bridge.ino`（删除重复 `refreshActivePath()`，23:44）。这些改动直接影响「重连后是否还会短暂假绿」「升级后是否还会被旧 `UNSUPPORTED` 锁死」「最终固件状态推送时序」。`task.md` 在 23:58 之后打勾 `AC-0005`，但工程内没有任何 23:18 之后的新真机 `dumpsys`/`logcat`/截图或进度记录；`progress.md` 也无重新刷机/重新安装后的复验条目。按 AC 规则「review 判 FAIL 且需修改交付内容时，修复并重验后重新打勾」，该打勾没有最终构建的替代验证支撑，应判 `TICK-VOID`。
- 建议：用当前最终 APK 与最终固件重新执行 AC-0005 全流程（至少 3 轮断连/唤醒自动重连、关闭/重开系统「输入设备」分裂态、一次应用打开+点击滑动），把新的 `dumpsys bluetooth_manager`、`dumpsys input`、`logcat` 与截图落到 `.scratch/` 并在 `progress.md` 记录后重新打勾；若确认某项代码改动对已验证路径无行为影响，需给出等价性论证，不能只沿用旧构建证据。

### t0118_test_f0006 - 第 1 轮 f0001 主体已恢复，但 `HidProtocolTest` 仍净删 3 条布尔类型拒绝与 legacy `rel` 拒绝用例

- 严重度：minor
- 锚点：第 1 轮 `t0118_test_f0001` 修复复核；测试可信/覆盖（不锚定 AC-0001 的 `usb`/`ble` 必需字段契约）
- 位置：`src/app/src/test/java/com/aiou/agent/bridge/HidProtocolTest.kt:82-93`、`:119-130`
- 问题：第 1 轮点名的四类删除均已真实恢复：三模式 `bleAbsCapable`/`pathGuard`/`keyboardEnabled` 值断言、可选配对字段 `null`、`pairing_window_remaining_sec: true`、`parseWakeList` 三类非法载荷。与 anchor 的旧测试相比，仍有 4 条负向用例没有恢复：`{"ble_abs":"true",...}`、`{"path_guard":"true",...}`、`{"keyboard":"false",...}` 三条非布尔类型拒绝，以及 `{"mode":"rel",...}` legacy 别名拒绝。`requireBoolean` 的「必须为布尔值」分支现在没有任何测试命中；若未来把 `as? Boolean` 改成 `optBoolean`（会接受字符串 `"true"`），全量单测仍绿。`mode:"abs"` 已覆盖未知模式拒绝，`not json` 已覆盖 JSON 解析失败，因此 `rel`/截断 JSON 属等价覆盖；非布尔类型不属于等价覆盖。当前实现行为正确，故不按 blocking 处理，但该净删没有归因，应补回。
- 建议：在 `rejected` 列表补回 3 条非布尔类型载荷（保留 `usb`/`ble` 字段即可），或明确在测试注释/`progress.md` 说明为何退役并给替代覆盖。

### t0118_test_f0007 - 固件 `status` 的 `"usb":"ok"` 侧仍无直接断言（第 1 轮 f0002 修不彻底）

- 严重度：minor
- 锚点：AC-0001（`usb` 的 `"ok"`/`"asleep"` 精准上报）
- 位置：`tests/unit/hid_session/session_cases.cpp:91`（仅 `"usb":"asleep"`）；`:181-185`（USB 挂载 status 只断言 `mode`/`keyboard`）
- 问题：第 1 轮 f0002 的问题描述是「`statusJson()` 的 `usb` 表达式若写反或退化为常量，全部固件测试仍绿」。本轮新增了 BLE 路径 `"usb":"asleep"` 断言，写反（BLE 报 `ok`）能被捕获；但 USB 挂载路径从未断言 `"usb":"ok"`。若实现退化为常量 `"asleep"`，`session_cases.cpp:91` 仍通过，USB 路径的手机端会一直读到 asleep。`AC-0001` 要求两个值都精准，该分支仍缺直接证据。
- 建议：在 `session_cases.cpp:181-185` 的 USB 挂载 status 场景补 `"usb":"ok"` 断言（可同时补 `"ble"` 对应值），并更新 `docs/blueprint/testing.md` 的表述。

### t0118_test_f0008 - 重连就绪复位、链路在线校验与输入设备监听只测纯 helper/直调函数，未测 `handleLinkTransition` 接线

- 严重度：minor
- 锚点：AC-0004（「不再因 GATT 认证通过就误判恢复」的验证强度）；第 1 轮 f0004 / `t0129`
- 位置：`src/app/src/test/java/com/aiou/agent/bridge/BleHogpReadinessAndReconnectTest.kt:403`（`reconnect transition resets readiness until asynchronous refresh`）、`:424`（`reconnected refresh requires current session and live link`）；`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1416-1462`（`"reconnected"` 分支）、`:1481`/`:1637`（`registerInputDeviceMonitorLocked`）
- 问题：新增的两个测试只断言 `reconnectedPendingSnapshot`/`disconnectedPeripheralSnapshot`/`canApplyReconnectedRefresh` 这三个纯函数的返回值；`handleLinkTransition` 是否真的调用它们、异步刷新是否真的先发 pending 再回写、以及 `session`/`client.connected` 变化时是否拒绝旧快照，均无测试。若把 `"reconnected"` 分支改回旧的「直接 `connected=true` 清除告警」，这两个测试仍全绿。`reconnected refresh requires...` 只是 `sessionMatches && linkConnected` 的真值表，不能替代接线证据。`system InputDevice unmount...` 测试直接调用 `refreshSystemHidReadiness()`，绕过了 `InputManager.InputDeviceListener` 的注册与回调，监听注册若被删除也不会变红。测试名「until asynchronous refresh」也超出实际断言范围。该缺口与第 1 轮 f0004 同类，已在 `t0129` 登记，故本轮仍为 minor；但新增测试没有关闭它。
- 建议：把 `handleLinkTransition` 的重连分支抽成可注入 `session`/`scope` 的可测函数，或新增一个 `BleBridgeSession` fake 驱动的重连用例，断言「pending → 异步刷新 → 真实就绪」及旧会话/断链时拒绝回写；为 `InputManager` 监听增加 fake 注册断言。可在 `t0129` 一并完成。

## 结论

- 前轮 finding 复核：
    - `t0118_test_f0001`：已消除（主体）。三模式能力字段断言、可选字段 `null`、`pairing_window_remaining_sec: true` 与 `parseWakeList` 三类非法载荷均已在 `HidProtocolTest.kt:49-150` 恢复并实际通过；仅残留非 AC 锚定的 4 条负向用例，见本轮 f0006（minor）。
    - `t0118_test_f0002`：修不彻底。BLE 路径 `"usb":"asleep"` 已补（`session_cases.cpp:91`），USB 路径 `"usb":"ok"` 仍无断言，见本轮 f0007（minor）。
    - `t0118_test_f0003`：仍存在（minor，遗留 `t0129`）。`BleHogpReadinessAndReconnectTest` 的 AC-0001 用例仍直接调用 `StandaloneAgentHost.applyLiveStatusJson`，未经过 `BleGattTransport` 的 `NOTIFY_UUID` 订阅与 `onCharacteristicChanged` 分发；顶栏/设置页圆点颜色与 BLE 就绪后告警条隐藏仍未断言。本轮没有关闭。
    - `t0118_test_f0004`：仍存在（minor，遗留 `t0129`）。本轮新增的重连复位与在线校验测试只覆盖纯 helper；`beforeReconnectAttempt`、`handleLinkTransition` 异步刷新/再次 `connectPeripheral` 与 `InputManager` 监听注册仍无接线测试，见本轮 f0008。
- 改测方向复核：无「迁就实现」改测。`StandaloneRuntimeWiringTest`、`ReadinessCheckupTest`、`OmniVisualAndEndToEndTest` 新增 `hidReady=true`/`peripheralHidReady=true` 是对 AC-0001/0002 fail-closed 契约与新任务门禁的合法夹具更新，不是放宽或反转断言；`BleAbsFallbackExecutorTest` 的 `usb`/`ble` 字段更新属规格变更驱动。
- 本轮新发现：4 条（important 1、minor 3）。
- 未进表的提示：
    - 本轮派审快照漂移：注入指纹 `0b43cdd4749073d9` 与当前复算 `8d611bdc65ddfebe` 不一致，原因是派审后 worktree 继续被修改（含 `standalone_agent_host.kt`/`pointer_executor.kt` 的生产行为改动）。本报告已按当前 worktree 复验并记录当前指纹；若后续再改，需按 scope 规则重审。
    - 新增的 `legacy probe cache is invalidated once on upgrade`（`BlePointerPreferenceStoreTest.kt:42`）是可失败的迁移测试：删除 `SharedPrefsBlePointerPreferenceStore` 的 init 清除会立即变红，二次构造也验证了 schema 落盘后不再重复清除；该测试真实有效，无 finding。
    - AC-0005 的「关闭/重开系统输入设备」分裂态真机证据目前只有 `progress.md` 的自述，`.scratch/t0118_device_verify/` 没有对应 `dumpsys`/截图；即使重新真机验证前，也建议一并补留该子场景的产物。
    - `t0129` 已登记 f0003/f0004 对应的接线补测，未重复建 follow-up。
    - 本报告落盘后 worktree 又出现修改（约 00:33：`HidProtocolTest.kt` 补回 `ble_abs`/`path_guard`/`keyboard` 非布尔类型与 `mode:"rel"` 拒绝用例，`session_cases.cpp` USB 场景补 `"usb":"ok"` 断言），正好对应 f0006/f0007；因超出本报告 reviewed_scope，未纳入复验。当前复算指纹为 `63aa73d3df009780`，与本报告记录的 `8d611bdc65ddfebe` 不同，按 scope 规则需在下一轮按新指纹复核。
- 总体判断：AC-0001..AC-0004 的打勾有离线测试支撑且本轮重跑全绿；AC-0005 的 `[deploy]` 证据早于最终行为改动、未在最终构建上复验，打勾作废，故本轮 FAIL。
- 系统性 follow-up：无（`t0129` 已存在，覆盖测试接线缺口）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`HidProtocolTest.kt:49-150` 覆盖 `usb`/`ble` 必填、非法枚举、`hidReady`/`bleHidReady` 派生与可选字段；固件 `session_cases.cpp:63-101` 断言 `0x1812` 广播、订阅前 `"ble":"unavailable"`、订阅后即时推送 `"ble":"ok"` + `"usb":"asleep"` + `"mode":"ble_abs"`、取消 Consumer 后回到 `unavailable`；`BleHogpReadinessAndReconnectTest:121` 覆盖端侧快照在 `unavailable`→`ok`→`unavailable` 间翻转。端侧 notify 分发接线仍缺测试（minor，t0129）。
- AC-0002：TICK-VALID，re_verified。`BleHogpReadinessAndReconnectTest:149` 断言 `peripheral_link` 非 ready/WARNING/`RECONNECT_PERIPHERAL`、主页徽章「输入未就绪」、告警行与「恢复输入」入口、设置页连接状态文案、系统蓝牙设置 Intent，以及 `runManagedGoal` 返回 `STATUS_BLOCKED_EXECUTION` 且不进入 runner；`ReadinessCheckupTest` 的 USB 就绪夹具断言告警条 `GONE`。顶栏/设置页圆点颜色与 BLE 就绪后隐藏仍缺断言（minor，t0129）。
- AC-0003：TICK-VALID，re_verified。`BleHogpReadinessAndReconnectTest:230` 断言 HID 未就绪时不调用探测、不写 `UNSUPPORTED`，探测中途掉线不落盘，恢复后写 `SUPPORTED` 并下发 `in_mode ble_abs tap`；`BlePointerPreferenceStoreTest.kt:42` 验证升级一次性清除旧 `probe_*` 缓存且新结果可持久化；`BleAbsFallbackExecutorTest.kt:125` 仍覆盖真实不支持时回退 `ble_rel` 并缓存 `UNSUPPORTED`。
- AC-0004：TICK-VALID，re_verified。`BleHogpReadinessAndReconnectTest:295` 验证 400ms HOGP 优先窗、首次脑裂 ACL 释放/回连恢复 `hidReady=true` + `BLE_ABS`、达上限 2 次后保留 `connected=true && hidReady=false` 的诚实态；固件订阅变化即时推送验证「不假在线」；`reconnect transition`/`canApplyReconnectedRefresh` 仅覆盖 helper，`handleLinkTransition` 接线仍缺（minor，t0129）。
- AC-0005：TICK-VOID，trust_prior。依赖魅族 20 真机 + 独立供电 ESP32-S3；现有 `.scratch/t0118_device_verify/` 产物为 23:05/23:18，早于 23:43—00:22 的重连复位、在线校验、探测缓存迁移、fail-closed 默认值与固件刷新改动，且无 23:18 后的真机复验记录。旧构建的 `HOGP state=2`、`AI Fei Bluetooth HID` 枚举与任务成功截图不能证明最终交付满足 AC-0005；需在最终构建上重验后重新打勾，详见 f0005。

coverage = 4 / 5

verdict: FAIL

## Round 3 (2026-12-09T01:08:39+08:00)

- round：3
- reviewed_at：2026-12-09T01:08:39+08:00
- 复核基准：`git diff 380efc138c5b9fdbef9f31b5385638178e9b3293`（含未跟踪交付文件，按当前 worktree）
- 复跑：`pytest tests/unit/test_hid_session_firmware.py -q` → 78 passed；`:app:testDebugUnitTest` → 320 tests / 0 failed / 0 skipped（独立复跑；一次与固件 pytest 并行时 `AgentBackupUiTest` 5 秒等待超时，单独重跑与全量重跑均通过，归因为负载下既有 flake）
- 真机证据核对：魅族 20 上 `dumpsys package com.aiou.agent` 显示 `lastUpdateTime=2026-12-09 00:33:49`，晚于最终 App 代码 00:22；从设备拉取 `base.apk` 解包 DEX，`probe_schema_version`（23:43 探测缓存迁移）与 `canApplyReconnectedRefresh`（00:22 在线校验）均存在，确认安装的是最终代码而非 20:06 旧产物。

reviewed_scope: 63aa73d3df009780

### t0118_test_f0009 - AC-0005 最终证据以键盘输入触发任务，语音唤醒与分裂态/多轮中间态仍只有自述

- 严重度：minor
- 锚点：AC-0005（真机「通过 `🎙️ 嗨小欧` 完成应用打开与点击滑动」及关闭/重开系统「输入设备」子场景）
- 位置：`.scratch/t0118_device_verify/agent_task_success_final2.png`（两条指令均标注「键盘输入」）；`docs/tasks/t0118_ble_hogp_reconnect_and_hid_readiness_split/progress.md` 的 00:55 条目
- 问题：最终截图真实证明 2 步完成「打开欧宝测试并点击高级列表」与滑动至「新条目 80 / 80 项可见」，顶栏为绿色「蓝牙直触」，无 `err hid unavailable`；但两条指令都是键盘输入，未展示 `🎙️ 嗨小欧` 语音触发。3 轮蓝牙开关、系统「输入设备」关闭时的 `HOGP=0`/0 输入节点告警、板子断电后恢复，均只有 00:55 进度自述，`.scratch/t0118_device_verify/` 没有对应中间态 `dumpsys` 或截图。核心 HID 就绪与任务执行已由最终 APK + 截图/最终 `dumpsys` 证明，故不阻断；语音链路与中间态证据仍不完整。
- 建议：补一次语音唤醒触发的同任务留证，或说明语音链路已由既有 task 覆盖；分裂态关闭时保存一张告警截图/`dumpsys`（`HOGP=0`、输入节点为 0）再恢复，或至少在 `progress.md` 明确哪些子场景为人工观察、无 artifact。

## 结论

- 前轮 finding 复核：
    - `t0118_test_f0005`：已消除。最终 APK 于 00:33:49 安装（设备 `dumpsys package`），DEX 含 23:43/00:22 的新符号，证明不是 20:06 旧构建；`.scratch/t0118_device_verify/hogp_final2.txt`（`HOGP connection state=2`）、`input_final2.txt`（`AI Fei Bluetooth HID` 输入节点）、`agent_task_success_final2.png`（绿色「蓝牙直触」、2 步任务、80/80 滑动）均为 00:53 产物，晚于最终 App 代码。固件最终源码与设备固件仅差一次幂等 `refreshActivePath()` 重复调用，离线 78 项通过，行为等价论证可接受。残留的语音触发与分裂态/多轮中间态证据见本轮 f0009（minor）。
    - `t0118_test_f0006`：已消除。`HidProtocolTest.kt:82-93` 已补回 `ble_abs`/`path_guard`/`keyboard` 非布尔类型与 `mode:"rel"` 拒绝用例；`:app` 320 项全绿。
    - `t0118_test_f0007`：已消除。`tests/unit/hid_session/session_cases.cpp:185` 的 USB 挂载 status 已断言 `"usb":"ok"`；固件 78 项全绿。
    - `t0118_test_f0008`：仍存在（minor，遗留 `t0129`）。`reconnect transition`/`reconnected refresh requires...` 仍只断言纯 helper，`handleLinkTransition` 异步刷新与 `InputManager` 监听注册无接线测试；处置表已登记 `遗留 t0129`，合法。
    - 第 1 轮 `t0118_test_f0001`/`f0002` 已在第 2 轮复核为已消除；`t0118_test_f0003`/`f0004` 仍为 minor、遗留 `t0129`（状态通知分发/UI 颜色、SMP/nudge/beforeReconnectAttempt 接线）。
- 改测方向复核：无「迁就实现」改测。本轮新增仅是 f0006/f0007 要求的负向用例与 `usb:"ok"` 断言，以及 f0008 对应的 helper 测试；无删除、反转或弱化既有断言。f0006/f0007 的修复是对第 2 轮 finding 的真实回应。
- 本轮新发现：1 条（minor）。
- 未进表的提示：
    - `AgentBackupUiTest` 在 `:app:testDebugUnitTest` 与固件 pytest 并行运行时出现一次 5 秒 `await` 超时；单独重跑与随后全量重跑均通过，与 t0118 diff 无交集，按环境负载 flake 处理，不作为本 task finding。
    - 当前 worktree 的 `src/app/build/outputs/apk/debug/app-debug.apk` 仍是 Dec 8 20:06 的旧产物，与设备安装的 15,184,266 字节 APK 不一致；已通过设备 DEX 符号确认安装版含最终代码。建议归档最终 APK 或记录 build id，避免后续复验拿错包。
    - 设备固件未重刷：最终源码与设备固件仅差一次幂等重复 `refreshActivePath()`，离线固件测试覆盖最终源码；若后续再改固件行为，需重新刷机并重跑 AC-0005。
    - `t0129` 仍为 draft，覆盖 f0003/f0004/f0008 的接线补测；`PointerExecutor.systemBleHidReadyProvider` 默认 fail-open（代码 review f0009）也归入该 follow-up。
- 总体判断：AC-0001..AC-0004 的离线测试在最终 worktree 全绿；AC-0005 的打勾已由最终安装 APK、00:53 的 `dumpsys`/截图与任务成功证据支撑（语音/分裂态中间态证据见 f0009 minor）。仅余 minor，本轮可 PASS。
- 系统性 follow-up：无（`t0129` 已存在，覆盖测试接线缺口）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`HidProtocolTest.kt:49-150` 覆盖 `usb`/`ble` 必填、非法枚举、非布尔类型与 `hidReady`/`bleHidReady` 派生；固件 `session_cases.cpp:63-101` 断言 `0x1812` 广播、订阅前 `"ble":"unavailable"`、订阅后即时推送 `"ble":"ok"` + `"usb":"asleep"` + `"mode":"ble_abs"`、取消 Consumer 后回到 `unavailable`；`:app` 320 项与 `pytest tests/unit/test_hid_session_firmware.py` 78 项全绿。端侧 notify 分发接线仍缺（minor，t0129）。
- AC-0002：TICK-VALID，re_verified。`BleHogpReadinessAndReconnectTest:149` 断言 `peripheral_link` 非 ready/WARNING/`RECONNECT_PERIPHERAL`、主页徽章「输入未就绪」、告警行与「恢复输入」入口、设置页连接状态文案、系统蓝牙设置 Intent，以及 `runManagedGoal` 返回 `STATUS_BLOCKED_EXECUTION` 且不进入 runner；`ReadinessCheckupTest` 的 USB 就绪夹具断言告警条 `GONE`。顶栏/设置页圆点颜色与 BLE 就绪后隐藏仍缺断言（minor，t0129）。
- AC-0003：TICK-VALID，re_verified。`BleHogpReadinessAndReconnectTest:230` 断言 HID 未就绪时不调用探测、不写 `UNSUPPORTED`，探测中途掉线不落盘，恢复后写 `SUPPORTED` 并下发 `in_mode ble_abs tap`；`BlePointerPreferenceStoreTest.kt:42` 验证升级一次性清除旧 `probe_*` 缓存且新结果可持久化；`BleAbsFallbackExecutorTest.kt:125` 仍覆盖真实不支持时回退 `ble_rel` 并缓存 `UNSUPPORTED`。
- AC-0004：TICK-VALID，re_verified。`BleHogpReadinessAndReconnectTest:295` 验证 400ms HOGP 优先窗、首次脑裂 ACL 释放/回连恢复 `hidReady=true` + `BLE_ABS`、达上限 2 次后保留 `connected=true && hidReady=false` 的诚实态；固件订阅变化即时推送验证「不假在线」；`reconnect transition`/`canApplyReconnectedRefresh` 仅覆盖 helper，`handleLinkTransition` 接线仍缺（minor，t0129）。
- AC-0005：TICK-VALID，trust_prior。最终 APK 于 00:33:49 安装且 DEX 含 23:43/00:22 新符号；00:53 的 `hogp_final2.txt` 为 `HOGP connection state=2`、`input_final2.txt` 枚举 `AI Fei Bluetooth HID` 节点、`agent_task_success_final2.png` 显示绿色「蓝牙直触」与 2 步打开点击、80/80 滑动；固件最终差异为幂等重复刷新调用，离线 78 项通过。语音触发与分裂态/3 轮中间态证据仅进度自述，见 f0009（minor），建议合并前人工抽查。

coverage = 4 / 5

verdict: PASS

## Round 4 (2026-12-09T01:15:00+08:00)

- round：4
- reviewed_at：2026-12-09T01:15:00+08:00
- 复核基准：`git diff 380efc138c5b9fdbef9f31b5385638178e9b3293`（当前 worktree）
- 范围核对：当前复算 `ae4fe447fbedde4b` 与派审注入一致。自 Round 3（01:08）后仅过程/旁支草稿文件被 `md_format.py --changed` 重排（`docs/tasks/t0118_ble_hogp_reconnect_and_hid_readiness_split/progress.md`、`review_test.md`、`docs/tasks/t0129_ble_status_notify_and_hogp_wiring_tests/task.md`）；交付代码与测试文件 mtime 未变（`HidProtocolTest.kt` 00:33、`session_cases.cpp` 00:33、`BleHogpReadinessAndReconnectTest.kt` 00:22），Round 3 的复跑结果继续适用。
- 复跑依据：Round 3 已独立复跑 `:app:testDebugUnitTest`（320 tests / 0 failed / 0 skipped）与 `pytest tests/unit/test_hid_session_firmware.py`（78 passed）；本轮无交付测试/代码变化，未重复长跑。

reviewed_scope: ae4fe447fbedde4b

## Findings

本轮无新 finding。最终交付的测试与真机证据已在 Round 3 复核通过；f0009 为 minor，按处置表转 `t0129`。

## 结论

- 前轮 finding 复核：
    - `t0118_test_f0001`/`f0002`：已消除（Round 2）。
    - `t0118_test_f0003`/`f0004`：仍为 minor，遗留 `t0129`（状态通知分发/UI 颜色、SMP/nudge/beforeReconnectAttempt 接线）。
    - `t0118_test_f0005`：已消除（Round 3）。最终 APK 00:33:49 安装、DEX 含 23:43/00:22 新符号；00:53 的 `HOGP=2`、输入节点与任务截图支撑 AC-0005；固件最终差异为幂等重复刷新调用，离线 78 项通过。
    - `t0118_test_f0006`/`f0007`：已消除（Round 3）。`HidProtocolTest` 已补回非布尔类型与 legacy `rel` 拒绝用例；`session_cases.cpp:185` 已补 `"usb":"ok"`；`:app` 320 项与固件 78 项全绿。
    - `t0118_test_f0008`：仍为 minor，遗留 `t0129`（`handleLinkTransition`/`InputManager` 监听接线）。
    - `t0118_test_f0009`：minor，按 Round 3 处置表转 `t0129`，本轮不再作为新 finding。
- 改测方向复核：无「迁就实现」改测。本轮 scope 刷新只涉及过程/草稿文件格式化，交付测试与代码相对 Round 3 未变。
- 本轮新发现：0 条。
- 未进表的提示：`md_format.py --changed` 对 `progress.md`、`review_test.md` 与 `t0129/task.md` 的格式化改变了 review scope 指纹（draft 白名单判定随之变化），但不涉及 t0118 交付内容；`t0129` 仍为 draft，覆盖 f0003/f0004/f0008/f0009 的补测与证据归档。无其他范围外观察。
- 总体判断：全部 AC 打勾有真实测试或最终真机证据支撑，无未解决的 critical/important，仅余 `t0129` 跟踪的 minor；本轮 PASS。
- 系统性 follow-up：`t0129`（已存在）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`HidProtocolTest.kt:49-150` 覆盖 `usb`/`ble` 必填、非法枚举、非布尔类型与 `hidReady`/`bleHidReady` 派生；固件 `session_cases.cpp:63-101` 断言 `0x1812` 广播、订阅前 `"ble":"unavailable"`、订阅后即时推送 `"ble":"ok"` + `"usb":"asleep"` + `"mode":"ble_abs"`、取消 Consumer 后回到 `unavailable`；`:app` 320 项与固件 78 项全绿。
- AC-0002：TICK-VALID，re_verified。`BleHogpReadinessAndReconnectTest:149` 断言 `peripheral_link` 非 ready/WARNING/`RECONNECT_PERIPHERAL`、主页徽章「输入未就绪」、告警行与「恢复输入」入口、设置页连接状态文案、系统蓝牙设置 Intent，以及 `runManagedGoal` 返回 `STATUS_BLOCKED_EXECUTION` 且不进入 runner；`ReadinessCheckupTest` 的 USB 就绪夹具断言告警条 `GONE`。
- AC-0003：TICK-VALID，re_verified。`BleHogpReadinessAndReconnectTest:230` 断言 HID 未就绪时不调用探测、不写 `UNSUPPORTED`，探测中途掉线不落盘，恢复后写 `SUPPORTED` 并下发 `in_mode ble_abs tap`；`BlePointerPreferenceStoreTest.kt:42` 验证升级一次性清除旧 `probe_*` 缓存；`BleAbsFallbackExecutorTest.kt:125` 覆盖真实不支持时回退 `ble_rel` 并缓存 `UNSUPPORTED`。
- AC-0004：TICK-VALID，re_verified。`BleHogpReadinessAndReconnectTest:295` 验证 400ms HOGP 优先窗、首次脑裂 ACL 释放/回连恢复 `hidReady=true` + `BLE_ABS`、达上限 2 次后保留 `connected=true && hidReady=false` 的诚实态；固件订阅变化即时推送验证「不假在线」。
- AC-0005：TICK-VALID，trust_prior。最终 APK 00:33:49 安装、DEX 含 23:43/00:22 新符号；00:53 的 `hogp_final2.txt` 为 `HOGP connection state=2`、`input_final2.txt` 枚举 `AI Fei Bluetooth HID` 节点、`agent_task_success_final2.png` 显示绿色「蓝牙直触」与 2 步打开点击、80/80 滑动；固件最终差异为幂等重复刷新调用，离线 78 项通过。语音/分裂态中间 artifact 由 `t0129` 跟踪（f0009）。

coverage = 4 / 5

verdict: PASS
