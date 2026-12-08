# Task spec

## 背景

- 现象：手机开启语音待命后，Meizu 20 顶部徽章显示绿色 `● 蓝牙鼠标`、无任何告警提示且可下发语音指令，但执行第 1 步点击即报错 `执行失败: 固件拒绝指令: err hid unavailable`；`adb shell dumpsys bluetooth_manager` 显示自定义控制 GATT（`app_if: 125, com.aiou.agent`）已连接，但系统 `HidHostService` 处于 `HID connection state=0 HOGP connection state=0`；`adb logcat` 同时记录到重连阶段 `E/bta_gattc_main: Ignore unknown conn ID: 47/45/44/126` 与 `E/bt_bta_dm_sec: Unable to start encryption as already in progress`，且配对期间系统设置一度卡在 `正在连接...`（`HOGP connection state=1`）。
- 影响：端侧「连接看似正常（绿色 `● 蓝牙鼠标`）但所有外设指针/按键指令必败」，无法提前预警、阻塞或引导用户恢复；此外当 `HOGP connection state=0` 时，端侧 `PointerExecutor.resolveAutoBleMode` 还会因系统 `InputManager` 未挂载 HID 触摸屏而误判设备不支持绝对直触并将 `BleAbsProbeOutcome.UNSUPPORTED` 永久写入偏好缓存。已确认同类/受影响位点并集：
    - 固件路径路由与状态：`src/firmware/hid_bridge/routing.h`（`choosePath`）、`src/firmware/hid_bridge/hid_bridge.ino`（`activePath` / `statusJson` / `hidReady`）、`src/firmware/hid_bridge/ble_hid.h`（`ready` / `linkReady`）
    - Android 协议与会话管理：`src/app/src/main/java/com/aiou/agent/bridge/hid_protocol.kt`（`HidProtocol.parseStatus`）、`ble_hid_client.kt`（`HidStatus`）、`ble_bridge_session.kt`（`BleBridgeSession.autoReconnect`）、`ble_gatt_transport.kt`（`BleGattTransport.connect`）
    - 宿主重连与执行门禁：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt`（`triggerAutoReconnectIfEligible` / `buildConnectedPeripheralSnapshot` / `handleLinkTransition` / `runManagedGoal`）、`peripheral_actuator.kt`（`PeripheralStatusSnapshot`）、`pointer_executor.kt`（`resolveAutoBleMode`）
    - 就绪检查与全部同类 UI 状态展示：`src/app/src/main/java/com/aiou/agent/ui/readiness_actions.kt`（`ReadinessCollector.collect`）、`readiness_checkup.kt`（`ReadinessDiagnostics.evaluate` 中 `peripheral_link`）、`chat_stream_renderer.kt`（`peripheral_link` 告警文案映射）、`MainActivity.kt`（`renderTopEspBadge`）、`AgentSettingsActivity.kt`（`renderPeripheralAndWake` 及外设 `连接状态` 绿点/文案）
- 根因：属于固件-Android 跨层契约失真、自动重连链路缺失 `HID_HOST` 协调及端侧假就绪展示三层叠加的结构性缺陷：
    1. **状态契约与就绪判定只认 GATT 控制面、丢失 HID 报告面**：固件 `routing.h:27-31` 中 `choosePath(usbReady, bleReady, bleAbsEnabled)` 显式忽略 `bleReady`（`(void)bleReady;`），在 `bleHid.ready() == false` 时仍对外声明 `mode="ble_rel"`，仅在 `statusJson` 中附带 `"ble":"unavailable"`；而 Android `HidProtocol.parseStatus` 与 `HidStatus` 完全丢弃 `"ble"` 与 `"usb"` 字段，`StandaloneAgentHost.buildConnectedPeripheralSnapshot` 只要 GATT `hello/status` 成功便置 `connected = true, lastError = null`，下游 `MainActivity.renderTopEspBadge`、`ReadinessDiagnostics.evaluate`、`AgentSettingsActivity` 与 `runManagedGoal` 均据此显示绿色就绪并放行任务，直至下发动作时被固件 `hidReady()` 拒绝。
    2. **自动重连只重连自定义 GATT，从不检查/拉起系统 `HID_HOST`（HOGP），且重连期存在并发建链/加密竞争**：全仓 `src/app/src/main` 中没有任何 `BluetoothProfile.HID_HOST`、`BluetoothHidHost` 或 `ACTION_CONNECTION_STATE_CHANGED` 使用；`BleGattTransport.connect`（`ble_gatt_transport.kt:335`）仅调用 `device.connectGatt(...)` 建连 `client_if=125` 控制通道，一旦 `hello/status` 通即停止自动重连循环，既不通过 `HidHost` 触发或确认系统 HOGP 连接，也未在 `status.ble == "unavailable"` 时持续退避重检或降级提示。在已配对重连（`17:04:26`）与首次配对（`16:44`）时，`HidHostService`（`client_if 44/45/47`）与 App GATT（`client_if 125`）并发共享同一 LE ACL/SMP 加密状态机，日志出现 `Unable to start encryption as already in progress` 与 `Ignore unknown conn ID`，导致 `HidHostService` 退回 `HOGP connection state=0`（未订阅 `Mouse`/`Consumer` CCCD，`ble_hid.h:441-445` 判定 `!ready()`），而 `com.aiou.agent` 控制面仍维持假在线。
    3. **错误触发 `BLE_ABS` 探测缓存污染**：因 `HOGP` 未就绪时系统无 HID 触摸屏输入节点，`PointerExecutor.resolveAutoBleMode` 触发 `AndroidBleAbsProbe.verifyBleAbs` 失败，进而误写入 `BleAbsProbeOutcome.UNSUPPORTED` 并在后续即便 HOGP 恢复后仍被锁定在 `ble_rel`（已扫全部 `blePaired` / `peripheralConnected` / `peripheral_link` / `hidReady` 位点，均已列入影响清单）。
- 测试缺口：
    - 固件单测 `tests/unit/hid_session/session_cases.cpp` 中的 `unified_ble_unavailable_at_auth` 虽覆盖了 `hello/ping` 成功而 `click` 返回 `err hid unavailable`，但未校验 `status` 在 `bleHid.ready() == false` 时的路径语义约束；
    - Android `HidProtocolTest.kt`（47–63 行）与 `BleHidClientTest.kt` 的状态解析用例缺少 `"ble":"unavailable"`/`"usb"` 字段校验，导致端侧对未订阅 HID 报告的链路静默放行；
    - `ReadinessCheckupTest.kt`、`StandaloneRuntimeWiringTest.kt` 与 `PointerExecutor` 单测未覆盖「GATT `connected=true` + `ble="unavailable"`（或 `HOGP state=0`）」的分裂态，未验证顶栏徽章、告警条、设置页详情、任务发射门禁、自动重连引导以及禁止在 HID 未就绪期落盘 `UNSUPPORTED` 缓存。
- 线索：
    - 固件 C++ 最小复现：`.scratch/repro_ble_hid_unavailable.cpp`（运行 `c++ -std=c++20 -I. .scratch/repro_ble_hid_unavailable.cpp -o .scratch/repro_ble_hid_unavailable && .scratch/repro_ble_hid_unavailable` 实证 `choosePath(false, false, false) => ble_rel`、`choosePath(false, false, true) => ble_abs`）
    - Android 端状态契约与就绪判定最小复现：`.scratch/ReproHidSplitBrain.java`（基于真实编译字节码实证 `HidProtocol.parseStatus` 丢弃 `"ble":"unavailable"`，且 `ReadinessDiagnostics.evaluate` 输出 `allReady=true`、`peripheral_link.ready=true (蓝牙鼠标 (BLE_REL) · 主人已绑定)`）
    - 现场真机截图证据：`.scratch/meizu_fw_err.png`（同时显示绿灯 `● 蓝牙鼠标` 与 `执行失败: 固件拒绝指令: err hid unavailable`）

## 契约区

### 范围

- **跨层 HID 就绪状态契约对齐**：
    - 保持固件三路径 `mode` 枚举（`usb_abs` / `ble_abs` / `ble_rel`）向后兼顾，同时由 Android 协议解析层（`HidProtocol.parseStatus` / `HidStatus`）显式解析固件上报的 `"ble"`（`"ok"` / `"unavailable"`）与 `"usb"`（`"ok"` / `"asleep"`），产出活动路径对应的 `hidReady` 与 `bleHidReady` 真值状态，并透传至 `PeripheralStatusSnapshot`（未带合法 HID 就绪字段时按契约显式拒绝或不可静默当成已就绪）。
    - 固件侧在状态查询与 HID 报告订阅发生变化（例如 `BleHid` 从未订阅转为 `Mouse`/`Consumer` 订阅就绪或断开失活）时主动/及时同步可观测状态，避免手机端长期停留在旧状态快照。
- **全端侧假就绪展示与门禁清零（覆盖全部已扫同类位点）**：
    - 当 `connected == true`（自定义 GATT 控制通道已连）但 `hidReady == false` 时，统一向 `ReadinessCollector`、`ReadinessDiagnostics.evaluate`（`peripheral_link`）、`ChatStreamRenderer` 顶部异常提示条、`MainActivity.renderTopEspBadge`、`AgentSettingsActivity`（「运行守护」、外设状态详情及「连接状态」行）输出「控制已连但系统蓝牙输入未就绪」的非绿色异常态，并提供一键恢复/重连与跳转系统蓝牙输入设备页入口；仅当控制通道在线且对应输入通道就绪时才允许亮绿灯并隐藏异常条。
    - `StandaloneAgentHost.runManagedGoal` 在 `hidReady == false` 时拒绝启动需要外设输入的目标并给出明确中文恢复引导，不再放行任务到第 1 步点击才爆 `err hid unavailable`。
- **防止 `BLE_ABS` 直触探测缓存被假就绪污染**：
    - 在 `PointerExecutor.resolveAutoBleMode` / `AndroidBleAbsProbe` 中增加前提校验：若蓝牙 HID 输入通道未就绪（`!bleHidReady`），禁止将“系统尚未枚举出外接直驱触控设备”认定为硬件不支持，禁止写入 `BleAbsProbeOutcome.UNSUPPORTED` 永久缓存；待 HID 输入实际恢复后再正常执行一次性硬件直触能力探测。
- **控制面与系统 BLE HID（HOGP）双通道协同重连及建连防撞车**：
    - Android 侧在已配对自动重连（`triggerAutoReconnectIfEligible` / `BleBridgeSession.autoReconnect` / `BleGattTransport`）及运行期间，结合系统公开蓝牙/输入设备信号（`InputManager` 外接指针/触控设备枚举、配对绑定态）与固件 `status.ble` 持续确认系统 HID 通道可达性；当控制通道已连但 `ble == "unavailable"` 时，按有界退避与错峰窗口避免继续抢占 ACL 加密流程，在平台合法支持范围内尝试协同唤醒/恢复系统 HID 重连或触发有序重连退避，并在超窗未恢复时持续维持可操作异常态（不静默停止报错）。
    - 固件侧与 Android GATT 客户端（`BleHid` / `BleGattControl` / `BleGattTransport`）排查并消除已配对重连与初次配对期与 Android `HidHostService` 的 LE ACL/SMP 加密及 GATT 并发竞争（错峰建链/MTU/服务发现/加密时序与广播自恢复调度），确保系统 HID（HOGP）与私有 GATT 控制服务在同物理链路上稳定共同完成订阅。

### 非范围

- 不申请无障碍 `canPerformGestures` 手势权限，不启用物理键盘 HID 描述符（持续保持纯鼠标/直驱触控与屏幕软键盘共存约束）。
- 不修改 Mac TCP/HID 客户端（`scripts/hid_client.py`、`tests/e2e/e2e_agent.py`）对 `"mode"` 三路径（`usb_abs`/`ble_abs`/`ble_rel`）的既有枚举契约。
- 不绕过 Android 系统权限、隐藏 API 强制策略或安全沙箱；所有连接协调均走平台许可 API 与设备侧标准 BLE/HID 协议栈。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [x] AC-0001：固件状态 JSON 保持 `"usb_abs"` / `"ble_abs"` / `"ble_rel"` 路径名称的同时持续精准反映 `"ble"`（`"ok"`/`"unavailable"`）与 `"usb"`（`"ok"`/`"asleep"`），且在 `BleHid` 输入订阅状态变化时能更新并可供端侧获取；Android 协议解析显式产出当前路径的 `hidReady` 与 `bleHidReady` 状态（控制已连且 `"ble":"unavailable"` 时 `bleHidReady == false`、`hidReady == false`，缺省/非法 `ble` 或 `usb` 状态按契约报错），不再只依赖 `mode` 与 `ble_paired`。
- [x] AC-0002：当外设处于「控制 GATT 已连（`connected == true`）但 HID 输入未就绪（`hidReady == false`）」分裂态时，`ReadinessDiagnostics` 的 `peripheral_link` 检查项、主页异常提示条、主页顶栏徽章与设置页「运行守护 / ESP32 外设连接状态」全部一致呈非绿色异常态并显示「输入通道未就绪」修复入口；`StandaloneAgentHost.runManagedGoal` 在发射前阻断外设操纵任务并返回明确恢复提示；仅当控制在线且当前路径 HID 输入均就绪时才亮绿灯、隐藏异常条并允许任务启动。
- [x] AC-0003：当 `bleHidReady == false` 时，`PointerExecutor` 自动指针模式解析不得以未检测到外接 HID 触控设备为由将 `BleAbsProbeOutcome.UNSUPPORTED` 写入设备能力缓存；此前即使发生过链路断连或 HID 未就绪，在系统蓝牙 HID 输入真正恢复并检测到直驱触控节点后仍可执行正常探测并启用 `ble_abs`（在真实不支持直驱的设备上才按硬件探测写入 `UNSUPPORTED` 并回退 `ble_rel`）。
- [x] AC-0004：自动重连与会话维护逻辑不再因自定义 GATT 认证通过就误判连接已彻底恢复：当观察到控制通道已连但 `status.ble == "unavailable"` 时，按可测的退避与错峰协调策略触发双通道状态复核/有序重连恢复，若在重试窗内仍未恢复则返回并保持显式 HID 未就绪诊断态；并发/断连重连期间，固件与端侧错峰建链与加密窗口，离线协议与状态机测试验证重连不卡死于 `err hid unavailable` 假在线终态。
- [x] [deploy] AC-0005：在魅族 20 + 独立供电（无 Mac USB）的 ESP32-S3 真机上验证：重新配对与多次断连/唤醒自动重连后，系统 `dumpsys bluetooth_manager` 稳定达到 `HOGP connection state=2` 且固件 `status.ble == "ok"`（无 `Unable to start encryption as already in progress` 导致的永久假在线死锁），主页显示绿色就绪并可通过 `🎙️ 嗨小欧` 完整完成一次应用打开与点击滑动且不触发 `err hid unavailable`；在手机蓝牙详情中临时关闭「输入设备」制造分裂态时，App 立即转为未就绪告警并拦截任务发射，重新开启「输入设备」后自动或一键恢复可用（且仍保留蓝牙直触能力，不被错误锁死在蓝牙鼠标模式）。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

- AC-0001 至 AC-0004：全部可自动测试（通过固件 C++ native probe 与 Android JVM / Robolectric 单测覆盖协议解析、状态同步、`ReadinessDiagnostics`、`MainActivity` / `AgentSettingsActivity`、`runManagedGoal` 门禁、`PointerExecutor` 探测防污染及协调重连状态机）。
- AC-0005：依赖真实 Android 11+ / Flyme 系统蓝牙栈（`HidHostService`）、物理 BLE SMP 加密握手及实体 ESP32-S3 外设，`[deploy]` 项无法在离线 JVM/桌面模拟器完整等价还原，采用连接真机与物理板执行黑盒验收 + `dumpsys bluetooth_manager` / `dumpsys input` / `adb logcat` 留证替代。

## 上下文区

- 关联 spec：docs/specs/standalone_voice_assistant.md
- 来源：2026-12-08 魅族 20 + ESP32-S3 独立供电真机实测（`adb shell dumpsys bluetooth_manager`、`adb logcat`、`.scratch/meizu_fw_err.png`）与 `.scratch/repro_ble_hid_unavailable.cpp` / `.scratch/ReproHidSplitBrain.java` 最小复现

### 有意不测

- 不在离线单测中调用真实 Android Binder / 厂商蓝牙固件驱动执行真实 BLE 空中射频重连，物理蓝牙建链与 `HidHostService` 加密共存纳入 `[deploy]` AC-0005 真机实测。
- 不在自动化回归中操作真实微信、美团等第三方线上软件，真机整机交互验收优先在 `com.aiou.testapp` 或人工受控点验下完成。

### 测试策略

- **固件 native 单测（`tests/unit/test_hid_session_firmware.py` / `tests/unit/test_firmware_dual_mode.py` / `tests/unit/hid_session/session_cases.cpp`）**：补充 GATT 已鉴权但 `Mouse`/`Consumer` 未订阅、随后迟到订阅完成、`status` 主动/被动更新与配对/重连防撞时序边界测试。
- **Android 协议与状态机单测（`HidProtocolTest`、`BleHidClientTest`、`BleBridgeSession` 相关测试、`PointerExecutor` 单测）**：新增 `"ble":"unavailable"` / `"usb":"asleep"` 结构化解析、缺少就绪字段拒绝、HID 未就绪时禁止写入 `BleAbsProbeOutcome.UNSUPPORTED` 缓存，以及控制已连但 HID 未就绪时的协调恢复退避与超时显式降级断言。
- **Android UI 与宿主门禁单测（`ReadinessCheckupTest`、`StandaloneRuntimeWiringTest` 及设置页测试）**：验证分裂态下 `peripheral_link`、`MainActivity` 顶栏徽章与告警条、`AgentSettingsActivity` 详情文案与绿点、`runManagedGoal` 任务拦截及状态恢复后的同步转绿。
- **真机回归与建档**：通过 `docs/blueprint/testing.md` 定义的 `test_cmd` 与 `./src/firmware/build.sh` 构建校验后，烧录（严格先备份 NVS 再刷机）并在魅族 20 + 独立供电 ESP32-S3 上验收 AC-0005，稳定蓝牙并发行为原则记入 `docs/findings/`。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

- Android 11+ / Meizu 20 Flyme 上对系统 `HID_HOST` Profile（Profile `4`）感知触发与并发防撞窗口（已由 `docs/spikes/s0001_ble_hogp_reconnect_coexistence/report.md` 与 `docs/findings/d0008_meizu_ble_hogp_gatt_smp_stagger.md` 验证）：（1）普通应用无 `BLUETOOTH_PRIVILEGED` 权限时对 `BluetoothProfile(4)` 反射查询/连接仅作 `runCatching` 辅助尝试，权威无特权就绪信号采用公开 `InputDevice.getDeviceIds()` 外接 `AI Fei` 输入节点枚举与固件实时 `status.ble`（`"ok"`/`"unavailable"`）组合；（2）魅族 20（Android 16 / Flyme 12.6.0.0A）系统 `HidHostService` 建链加密至 `HOGP state=2` 实测需 `1448–1617 ms`，App 在未见外接输入节点时预留约 `1.8s` 系统优先窗、连接回调短时退让 SMP 并在控制已连而 `status.ble=="unavailable"` 超窗时有界释放 ACL 让固件重广播 `0x1812`，可彻底消除 SMP 并发竞争与持链停广播死锁。

### 风险与回退

- 风险：若不同 Android OEM（如 Flyme 之外的其它 ROM）在无系统权限时不允许 App 直接触发 `HidHost` 重连，仅靠退避错峰仍可能在极端蓝牙异常下无法 100% 全自动拉起系统 HOGP；另外固件重连时序调整若引入过长延迟，可能略微增加冷启动/回连总耗时。
- 回退：通过 `UNVERIFIED-SPIKE` 先验证合法可控的错峰窗口；无论系统侧是否允许 App 直接拉起 `HidHost`，状态契约与 UI 门禁必须保证 100% 诚实告警（绝不再亮假绿灯或误污染 `BLE_ABS` 缓存），并在自动协调超时后提供清晰的一键重连与“去蓝牙开启输入设备 / 长按 8 秒重配”操作引导；刷机验证前严格遵循 NVS 备份与 `rollback` 保护规程。

### 依赖与约束

- 无前置未合入 `todo`/`active` 依赖（`depends_on` 与 `conflicts_with` 均为空）。
- 严格遵守 `AGENTS.md` 边界：不伪造/绕过系统权限检查或隐藏 API 访问控制；保持免实体键盘纯鼠标/直驱触控描述符合同与无障碍禁手势红线。

### Finalization 时更新的 blueprint

- `docs/blueprint/architecture.md`：更新 BLE 控制通道与系统 HID（HOGP）双通道就绪契约、协同重连/错峰时序、假就绪UI/门禁约束与 `BLE_ABS` 探测前提校验。
- `docs/blueprint/testing.md`：补充 HID 未就绪分裂态、协同恢复与真机 `HOGP connection state=2` 回归验证说明。
