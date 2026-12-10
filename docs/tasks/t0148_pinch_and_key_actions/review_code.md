# Task review t0148（reviewer_focus: 代码）

- task：`t0148_pinch_and_key_actions`
- spec：`docs/tasks/t0148_pinch_and_key_actions/task.md`
- diff_anchor：`86dd9cfa094e7f98517325a9fddd7076ef1ab3cb`
- target：`git diff 86dd9cfa094e7f98517325a9fddd7076ef1ab3cb`
- round：1
- reviewed_at：2026-12-10T22:45:28+08:00

## Round 1 (2026-12-10T22:45:28+08:00)

reviewed_scope: 9e8a11f34da5d4a6

## Findings

### t0148_code_f0001 - 第二 Finger 描述符 Usage Page 未重置，slot 1 在真实主机不可识别为 Digitizers 触点

- 严重度：critical
- 锚点：AC-0001（`usb_abs` 与 `ble_abs` 产生 Contact 0/1 双触点报告须在真实主机按 MT Protocol B 生效）
- 位置：`src/firmware/hid_bridge/abs_mouse.h:163`、`src/firmware/hid_bridge/ble_hid.h:203`
- 问题：13 字节报告逐字段位宽对齐（slot0/slot1 各 Tip+ID+X+Y=6B + Contact Count=1B，`abs_mouse.h:29-39`、`ble_hid.h` TouchReport 与 `tests/unit/hid_session/arduino_stubs.h`/`BLE.h` 偏移一致），但 slot 1 集合前的全局 Usage Page 仍为 slot 0 的 X/Y 段所设 Generic Desktop（`abs_mouse.h:152`、`ble_hid.h:192`），新增 slot 1 片段（`abs_mouse.h:163-190` / `ble_hid.h:203-230`）未先写 `0x05, 0x0D` 重置为 Digitizers。HID 全局项不随 Collection 自动恢复，故 slot 1 的 Finger（0x22）、Tip Switch（0x42）、Contact Identifier（0x51）三项均在 Generic Desktop 页下声明，Linux `hid-multitouch`/Android EventHub 只识别 Digitizers 页的 Finger 集合，第二触点不入 MT slot，双指缩放退化为单指滑动。宿主探针 stub 只按字节偏移断言（`tests/unit/hid_session/session_cases.cpp` dual_pinch 系列），不解析描述符语义，故现有测试全绿也无法发现；AC-0004 偏差登记的 testapp 不可达布线恰好掩盖了真实主机识别失败。
- 建议：在两份描述符 slot 1 的 `0x09, 0x22` 前各插入 `0x05, 0x0D`（Usage Page Digitizers），并补描述符级断言（解析两份描述符的全局状态，断言第二 Finger/Tip/ID 三项 usage page=0x0D）防回归。

### t0148_code_f0002 - 未知契约清单残留 UNVERIFIED-SPIKE 且可测试性声明与 AC-0004 修订文本矛盾

- 严重度：important
- 锚点：AC-0004 偏差登记后的上下文区门禁（「未知契约清单」仍含标记即最低 important；可测试性声明须与修订后 AC 一致）
- 位置：`docs/tasks/t0148_pinch_and_key_actions/task.md:46`、`docs/tasks/t0148_pinch_and_key_actions/task.md:71`
- 问题：AC-0004 已就地修订为「testapp 画板观察不可达、承接 t0164」，但可测试性声明（task.md:46）仍写「以真机 testapp 手势检测回读/前后截图与日志留证替代」，未知契约清单（task.md:71）仍保留 `UNVERIFIED-SPIKE` 原文（含「实施时实测、宿主探针与真机一次性对齐」）。三处口径互相矛盾：按修订文本该 spike 已移交 t0164，按声明区仍在本 task 待测。`docs/tasks/t0164_off_usb_ble_owner_reverify/task.md` 的承接扩展本身成立（内容已含 testapp pinch/double_tap/drag 补验），缺的是 t0148 侧把 spike 状态改写为已登记承接。
- 建议：task.md 未知契约该条改为已核实结论（testapp 观察因 USB-Mac 布线不可达、移交 t0164 补验，附证据文件），可测试性声明同步改为与 AC-0004 修订文本及 `evidence/device_verify.json` 的 deviation 字段一致。

### t0148_code_f0003 - 音量已处上限/下限时 volume_up/volume_down 仍回 ok=true

- 严重度：minor
- 锚点：AC-0003（失败回执须诚实）；范围「回读真实音量变化，诚实回报回执」
- 位置：`src/app/src/main/java/com/aiou/agent/agent/peripheral_actuator.kt:554`
- 问题：`adjustVolume` 无条件返回 `ExecutionResult(true, ...)`，当媒体流已达上限时 volume_up 得 before==after 仍 ok=true（detail 含 `15->15` 数值故未完全失真，但类型化成功信号与「已变化」语义不符，外部自动化按 ok 分支会误判步进已生效）。真机证据（30->34->30）未触此边界。
- 建议：before==after 时回 ok=false 类型化失败（或在 ExecutionResult 增加未变化语义码），detail 保留回读数值。

## 结论

- 本轮新发现：3 条（critical 1、important 1、minor 1）
- 已核验无问题项（不进表）：单触帧 Contact Count 语义正确（down 时 pressed 置位后 send 计 1、up 计 0，`abs_mouse.h:242-245`/`ble_hid.h:596-599`，pinch 计 2、lift 计 0）；pinch 对称插值、边缘双侧钳制、duration/reports 双帽（`hid_bridge.ino:392-419`）与整数范围无溢出；固件 drag 单会话全程 Tip=1（`hid_bridge.ino:424-456`）；reset/断连/热切换走 `waitWhileControlling`→`releaseTwo`/`releaseAll`（USB clear 双清、BLE neutralize 计数 0 已更新为 13 字节全零帧），双指释放闭环；`ble_rel` 在 protocol 解析后 routing 两层拒绝 pinch/drag 且零报告（`protocol.h:491-492`、`routing.h:44-45`，探针与 sketch 双路测试覆盖）；App pinch 的 ble_rel 拒绝经 `withMode` 的 ActionUnsupported 分支真实穿透至 `PeripheralActuator` 类型化回执（`pointer_executor.kt:244-246`→`peripheral_actuator.kt:359-370`），旧固件 `err unknown command` 经 HidProtocolException→HidLinkException→ExecutorAborted 文本匹配真实映射为 ACTION_UNSUPPORTED（`pointer_executor.kt:107-112`，非仅测试 fake 自证）；double_tap 间隔内 20ms 轮询急停（`pointer_executor.kt:194-203`）；drag rel 本地 press→驻留→分段 move→release 不抬指、中途失败由 `safeRelease` 兜底抬指；handleKey 五键分派与两类失败回执齐备（`peripheral_actuator.kt:509-555`）；volumeStepper 在两处宿主构造（`standalone_agent_host.kt:922`、`:2188`）注入一致，globalActionPerformer 两处同走默认无障碍服务位；护栏分类对新动作归属正确（recordExecuted: DoubleTap 按 tap、Pinch/Drag 按 swipe 清状态；tapCoordinatesOf 仅 DoubleTap；targetsAnyRegion 三动作齐备；isAllowedOnSelfApp 对三新动作默认拒绝）；diff 未触碰 `canPerformGestures`（仅注释中否定声明）；AC-0004 修订文本与 `evidence/device_verify.json` 一致——CDC pinch 入/出与 drag 回 ok、ota_info valid、五键（音量回读变化、recents 前台切换、通知栏展开、power 锁屏后 WAKEUP 恢复 Awake）均有实测记录，未把 testapp 手势观察写成已观察，testapp 补验承接 t0164 成立。
- 未进表的提示：文件过大——`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt` 1303 行（本 task 净增 51）、`src/firmware/hid_bridge/hid_bridge.ino` 1299 行（净增 78，Arduino sketch 单文件一体属硬约束），仅提示不阻塞；圈复杂度——`PointerExecutor.withMode` 手算约 11，建议拆分路径状态读取。本 task 未引入可观测缺陷前不升级。另有潜在不对称观察：`AbsMouse::release()` 只清 `pressed_` 未清 `pressed2_`（`abs_mouse.h:98-102`），而 `BleTouch::release()` 双清（`ble_hid.h:562-567`）；现行全部调用路径（pinch 用 releaseTwo、急停走 releaseAll 双清、gesture busy 拒并发 release）不可达该状态，仅作一致性提示。
- 总体判断：第二 Finger 描述符 Usage Page 缺陷使双触点在真实主机不可识别（f0001），叠加未知契约残留标记（f0002），本轮 FAIL。
- 系统性 follow-up：无（描述符级解析断言缺口属本 task f0001 修复范围，未在存量 task 中查到等价项）

### AC 复验方式

- AC-0001：TICK-VOID，re_verified。第二槽描述符 Usage Page 未重置为 Digitizers，字节级报告虽齐备但真实主机不识别第二触点（f0001）。
- AC-0002：TICK-VALID，re_verified。三路由、参数边界、三路径分派、ble_rel 与旧固件类型化拒绝、急停轮询与护栏分类在交付代码与测试中齐备且调用链真实穿透。
- AC-0003：TICK-VALID，re_verified。五项新 key 的分派、全局动作拒绝与音量服务不可用两类失败回执均有实现与单测，既有动作路径未改语义。
- AC-0004：TICK-VALID，trust_prior。修订文本与 `evidence/device_verify.json` 一致（CDC 回执、五键实测、ota valid），testapp 观察未声称已完成且承接 t0164 成立，设备态依赖实施侧证据。

coverage = 3 / 4

verdict: FAIL

## Round 2 (2026-12-10T22:52:51+08:00)

reviewed_scope: 44302c7d1bec2ea5

## Findings

本轮无新 finding（0 条，`t0148_code_f0004` 未起编）。

## 结论

- 前轮 finding 复核（以暂存 diff 与现行代码为准，未采信处置表）：
    - `t0148_code_f0001`（critical）：已消除。`src/firmware/hid_bridge/abs_mouse.h:162-166` 在 slot 0 Logical Collection 结束（`0xC0`）后、第二 Finger（`0x09, 0x22`）前插入 `0x05, 0x0D`（Digitizers），其后 Tip Switch（`0x42`，:166）与 Contact Identifier（`0x51`，:175）均在 Digitizers 页下、Generic Desktop 仅在 X/Y 段（:181）重新设置；`src/firmware/hid_bridge/ble_hid.h:202-206` 同构（重置 :203、Finger :204、Tip Switch :206、Contact Identifier :215、X/Y Generic Desktop :221）。Contact Count 段亦于其前重置 Digitizers（`abs_mouse.h:192-193`、`ble_hid.h:232-233`）。双槽 13 字节布局逐字段对齐：每槽 Tip 1b＋Const 7b＋Contact Identifier 8b＋X 16b＋Y 16b＝48b＝6B，两槽 12B＋Contact Count 1B（`abs_mouse.h:29-39`、`ble_hid.h:21-31` packed 结构与描述符位宽一致，BLE 初始化 `sizeof(TouchReport)` 于 `ble_hid.h:261`）。
    - `t0148_code_f0002`（important）：已消除。`docs/tasks/t0148_pinch_and_key_actions/task.md:71` 未知契约条目已改写为关闭结论（USB_ABS 宿主探针＋真板 CDC 回执、BLE_ABS 双 Finger＋13 字节帧宿主探针断言为替代证据，残留识别率观察承接 `t0164`、不再阻塞），条目本身无 `UNVERIFIED-SPIKE` 标记（仅规范注释 :67 含该字面）；可测试性声明（:46）与修订后 AC-0004（:36）同口径——五键以手机 API＋dumpsys 留证、testapp 观察在现行布线不可达并承接 t0164，登记于 `progress.md` 与 `evidence/device_verify.json`（其 deviation 与 CDC 回执字段一致）。`docs/tasks/t0164_off_usb_ble_owner_reverify/task.md:5-6` 承接内容含 testapp 画板 pinch/double_tap/drag 补验。
    - `t0148_code_f0003`（minor）：已消除。`src/app/src/main/java/com/aiou/agent/agent/peripheral_actuator.kt:554-566` 在 `after == before` 时返回 `ok=false`＋`EXECUTION_FAILED` 类型化失败，reason 明示「媒体流音量未变化：before->after（上限 max，方向对应已达上限/已达下限）」；步进真实变化时才回 `ok=true` 并保留回读数值（:567）。两方向同走该分支；上限场景单测见 `peripheral_key_actions_test.kt:104-110`。
- 本轮新发现：0 条
- 未进表的提示：文件过大与圈复杂度同 Round 1（`open_api_controller.kt` 1303 行、`hid_bridge.ino` 1299 行仅提示；`PointerExecutor.withMode` 手算约 11）；Round 1 已记的 `AbsMouse::release()` 只清 `pressed_` 与 `BleTouch::release()` 双清的不对称仍在（`abs_mouse.h:98-102`），现行 pinch 走 `releaseTwo`、急停走双清路径仍不可达该状态，仅一致性提示。本轮为静态审查，未跑 gradle/pytest，不声称测试已执行。
- 总体判断：f0001-f0003 均以 diff/代码核实真修，Round 1 已 VALID 的 AC-0002/0003/0004 主体未被本轮改动破坏，本轮 PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。第二 Finger 前已补 Digitizers Usage Page 重置且双槽 13 字节布局与描述符逐字段对齐（`abs_mouse.h:163`、`ble_hid.h:203`），Round 1 双触点报告、释放与 ble_rel 拒绝主体未变。
- AC-0002：TICK-VALID，re_verified。pinch/double_tap/drag 分派与执行器入口仍齐备（`peripheral_actuator.kt:422-430`、`pointer_executor.kt:94`、`:131`、`:152`），ble_rel 与旧固件类型化拒绝、急停与护栏链路未被本轮改动触及。
- AC-0003：TICK-VALID，re_verified。五项新 key 分派仍在（`peripheral_actuator.kt:509-513`），音量未变化现回类型化失败（:554-566），全局动作拒绝回执未变。
- AC-0004：TICK-VALID，trust_prior。修订文本（`task.md:36`、可测试性声明 :46）与 `evidence/device_verify.json` 的 CDC 回执、五键实测及偏差登记一致，testapp 观察未声称已完成且承接 t0164；设备态依赖实施侧证据，本轮未独立复跑真机。

coverage = 3 / 4

verdict: PASS

## Round 3 (2026-12-10T23:02:18+08:00)

reviewed_scope: 8a1bb80e47b52034

## Findings

本轮无新 finding（0 条，`t0148_code_f0004` 未起编）。

## 结论

- 前轮 finding 复核（以暂存 diff 与现行代码为准，未采信处置表自述）：
    - `t0148_test_f0003`（test 轴 Round 2 minor，本轮终核修复）：已消除（code 轴旁证）。新增场景 `dual_ble_report_map_dual_finger_pages`（`tests/unit/hid_session/session_cases.cpp:388-419`）真实触达生产描述符字节：`session_cases.cpp:2` 直接 include 生产 `hid_bridge.ino`，场景先 `setup()`（:392，经 `hid_bridge.ino:1043` 调 `bleHid.begin`）再 `pairPhone(1)`＋`loop()`（:394-395），生产 `src/firmware/hid_bridge/ble_hid.h:251` 的 `hid.reportMap(reportMap, sizeof(reportMap))` 经桩 `tests/unit/hid_session/BLE.h:236-238` 的 `report_map_bytes.assign(data, data + size)` 捕获，场景于 `:396` 读取该字节向量且 `:397` 先断言非空，无空转。注册在位：`tests/unit/test_firmware_ble_touch.py:153` parametrize 列表含该场景名，`:164-168` 以子进程跑 probe 并断言返回码为 0。双页计数与顺序逻辑正确：`findNth`（`session_cases.cpp:398-407`）为 0 起始顺序扫描，返回第 nth 个字节对的下标、未命中返回 -1；`0x05,0x0D` 的 nth 0/1/2 均 `>=0` 且 nth 3 `==-1`（:410-413）断言 Digitizers 页设置恰 3 处，对应 `ble_hid.h:171`（触控应用集合起点）、`:203`（slot 1 重置）、`:232`（Contact Count）；Tip Switch（`0x09,0x42`）nth 1 `>` Digitizers nth 1（:415）且 nth 2 `==-1`（:416），断言第二 Tip Switch 在 slot 1 页重置之后（`ble_hid.h:206`）且总数恰 2；Contact Identifier nth 1 亦在重置之后（:417，对应 `ble_hid.h:215`）。静态按描述符源字节序复核计数一致（Digitizers 3 处、Tip Switch 2 处、Contact Identifier 2 处，桩宏 `TUD_HID_REPORT_DESC_CONSUMER`/`HID_REPORT_ID` 在 `tests/unit/hid_session/arduino_stubs.h:203,206` 仅展开为单个 Report ID 字节，不引入额外字节对）；若 `:203` 页重置被误删则 Digitizers 仅剩 2 处，:412 立即失败；若第二 Tip Switch 前移至重置之前则 :415 顺序断言失败。
    - `t0148_code_f0001`（critical）：未回退。现行暂存 diff 中 `src/firmware/hid_bridge/abs_mouse.h:163-166` 与 `src/firmware/hid_bridge/ble_hid.h:203-206` 的第二 Finger 前 Digitizers 页重置仍在位，Contact Count 前重置在 `abs_mouse.h:192`、`ble_hid.h:232`，与 Round 2 锚点一致。
    - `t0148_code_f0002`（important）：未回退。`docs/tasks/t0148_pinch_and_key_actions/task.md:71` 未知契约已关闭改写、条目内无 `UNVERIFIED-*` 标记，可测试性声明 :46 与修订后 AC-0004 :36 及 `evidence/device_verify.json` 偏差登记同口径，用户确认变更沿用 Round 2 核实结论，本轮无新增 AC 文本变更。
    - `t0148_code_f0003`（minor）：未回退。`src/app/src/main/java/com/aiou/agent/agent/peripheral_actuator.kt:554-566` 在 `after == before` 时仍回 `ok=false`＋`EXECUTION_FAILED` 类型化失败并明示已达上限/下限；`tests/unit/test_firmware_usb_touch.py` 的 13 字节双槽迁移（:81 `len==13`、:209-211 双页计数各 2、`contact_count` 于抬起帧为 0 的期望）仍在位。
    - 本轮增量范围：新增行集中在 `session_cases.cpp` 新场景（插于既有 BLE pinch 场景之前，`dual_pinch_ble_abs_and_bounds` 顺延至 :420，断言主体未变）与 `test_firmware_ble_touch.py:153` 注册；生产文件关键修复行与 Round 2 结论锚点逐项一致，未见生产语义改动。
- 本轮新发现：0 条
- 未进表的提示：文件过大与圈复杂度同 Round 2（`open_api_controller.kt` 1303 行、`hid_bridge.ino` 1299 行仅提示；`PointerExecutor.withMode` 手算约 11）；`AbsMouse::release()` 与 `BleTouch::release()` 清理不对称的既有提示仍在（`abs_mouse.h:98-102`），现行 pinch/急停路径仍不可达该状态，仅一致性提示。本轮为静态审查，未跑 gradle/pytest，不声称测试已执行；新场景的实际运行绿以实施侧门禁回填为准。
- 总体判断：test 轴 f0003 的 BLE 描述符断言真实触达生产 `report_map_bytes` 且计数/顺序逻辑正确，Round 1 全部已消除项未回退，本轮 PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。新增 `dual_ble_report_map_dual_finger_pages` 经桩在 `BleHid.begin` 时捕获的生产描述符字节断言双 Finger 页重置（`session_cases.cpp:388-417`、`ble_hid.h:203`），双页生产修复（`abs_mouse.h:163`、`ble_hid.h:203`）与既有双触点/释放/ble_rel 拒绝主体未回退。
- AC-0002：TICK-VALID，re_verified。三路由执行入口仍齐备（`pointer_executor.kt:94` pinch、`:131` doubleTap、`:152` drag），ble_rel 与旧固件类型化拒绝、急停与护栏链路未被本轮测试增量触及。
- AC-0003：TICK-VALID，re_verified。五项新 key 分派仍在（`peripheral_actuator.kt:509-513`），音量上限未变化回类型化失败仍在（:554-566），全局动作拒绝回执未变。
- AC-0004：TICK-VALID，trust_prior。修订文本（`task.md:36`、可测试性声明 :46、未知契约关闭 :71）与 `evidence/device_verify.json` 的 CDC 回执、五键实测及偏差登记一致，testapp 观察未声称已完成且承接 t0164；设备态依赖实施侧证据，本轮未独立复跑真机。

coverage = 3 / 4

verdict: PASS

## Round 4 (2026-12-10T23:06:00+08:00)

reviewed_scope: 5130e61352cb8c6a

## Findings

本轮无新 finding（0 条，`t0148_code_f0004` 未起编）。本轮为回退他 task 改动后的范围终核：Round 3 双轴 PASS 后，实施侧已撤回对 `docs/tasks/t0164_off_usb_ble_owner_reverify/task.md` 的扩展改动（该文件恢复锚点状态、现不在本 task 交付内），testapp 补验范围改记本 task `progress.md` 称 t0164 晋升 todo 时并入。

## 结论

- 前轮 finding 复核（以当前暂存 diff 与现行代码为准，未采信处置表自述）：
    - `t0148_code_f0001`（critical）：未回退。`src/firmware/hid_bridge/abs_mouse.h:163` 与 `src/firmware/hid_bridge/ble_hid.h:203` 第二 Finger 前 Digitizers 页重置仍在位，Contact Count 前重置在 `abs_mouse.h:192`、`ble_hid.h:232`，与 Round 2/3 锚点一致；Round 3 新增 BLE 描述符断言场景 `dual_ble_report_map_dual_finger_pages` 仍在（`tests/unit/hid_session/session_cases.cpp:388`，注册 `tests/unit/test_firmware_ble_touch.py:153`）。
    - `t0148_code_f0002`（important）：未回退。`docs/tasks/t0148_pinch_and_key_actions/task.md:71` 未知契约仍为关闭改写（条目内无 `UNVERIFIED-*` 标记），可测试性声明 :46 与修订后 AC-0004 :36 及 `evidence/device_verify.json` 偏差登记同口径；承接 t0164 的表述现由本 task `progress.md:36` 记录「t0164 晋升 todo 时并入该实测范围；本 task 不改他 task 核心资产」，不再依赖对 t0164 `task.md` 的改动。
    - `t0148_code_f0003`（minor）：未回退。`src/app/src/main/java/com/aiou/agent/agent/peripheral_actuator.kt:554-566` 音量未变化仍回 `ok=false`＋`EXECUTION_FAILED` 类型化失败并明示已达上限/下限。
    - 范围终核：当前暂存 diff 共 33 文件，无 `docs/tasks/t0164_off_usb_ble_owner_reverify/` 目录下任何文件；对该目录 `task.md` 相对锚点 `86dd9cfa094e7f98517325a9fddd7076ef1ab3cb` 的 diff 为空（已恢复锚点状态）；无未暂存改动。回退仅摘除他 task 扩展，未触碰本 task 生产/测试/证据语义，Round 1–3 结论在新指纹下不变。
- 本轮新发现：0 条
- 未进表的提示：文件过大与圈复杂度同 Round 3（`open_api_controller.kt` 1303 行、`hid_bridge.ino` 1299 行仅提示；`PointerExecutor.withMode` 手算约 11）；`AbsMouse::release()` 与 `BleTouch::release()` 清理不对称的既有提示仍在（`abs_mouse.h:98-102`），现行 pinch/急停路径仍不可达该状态，仅一致性提示。本轮为静态审查，未跑 gradle/pytest，不声称测试已执行。
- 总体判断：范围回退干净（t0164 目录改动已摘除、本 task 交付语义与 Round 1–3 修复锚点未回退），四条 AC 打勾仍成立，本轮 PASS。
- 系统性 follow-up：无（t0164 晋升 todo 时并入 testapp 手势实测范围已记 `progress.md:36`，属既有承接项，非本轮新缺口）

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。第二 Finger 前 Digitizers 页重置仍在位（`abs_mouse.h:163`、`ble_hid.h:203`），BLE 描述符断言场景仍在（`session_cases.cpp:388`），双触点/释放/ble_rel 拒绝主体未被范围回退触及。
- AC-0002：TICK-VALID，re_verified。三路由执行入口与 ble_rel、旧固件类型化拒绝、急停与护栏链路未被本轮回退触及（回退仅涉 t0164 目录，暂存 diff 无该目录文件）。
- AC-0003：TICK-VALID，re_verified。五项新 key 分派仍在，音量上限未变化回类型化失败仍在（`peripheral_actuator.kt:554-566`）。
- AC-0004：TICK-VALID，trust_prior。修订文本（`task.md:36`、可测试性声明 :46、未知契约关闭 :71）与 `evidence/device_verify.json` 一致，testapp 观察未声称已完成，承接改记 `progress.md:36`（t0164 晋升 todo 时并入）；设备态依赖实施侧证据，本轮未独立复跑真机。

coverage = 3 / 4

verdict: PASS
