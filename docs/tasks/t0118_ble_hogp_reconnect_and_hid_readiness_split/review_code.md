# Task review t0118（reviewer_focus: 代码）

- task：`t0118_ble_hogp_reconnect_and_hid_readiness_split`
- spec：`docs/tasks/t0118_ble_hogp_reconnect_and_hid_readiness_split/task.md`
- diff_anchor：`380efc138c5b9fdbef9f31b5385638178e9b3293`
- target：`git diff 380efc138c5b9fdbef9f31b5385638178e9b3293`
- round：1
- reviewed_at：2026-12-08T23:40:35+08:00

reviewed_scope: d98da07104e604c1

## Findings

### t0118_code_f0001 - 存量被污染的 BLE_ABS 探测缓存无失效/迁移，升级后仍锁死 ble_rel

- 严重度：important
- 锚点：AC-0003（「此前即使发生过链路断连或 HID 未就绪，在系统蓝牙 HID 输入真正恢复并检测到直驱触控节点后仍可执行正常探测并启用 `ble_abs`」）；失败场景：旧版本在 `ble=unavailable` 且 AUTO 策略下已写过 `probe_* = unsupported` 的手机，升级到本实现后首次点击直接走 `UNSUPPORTED` 分支回退 `ble_rel`，永不再探测，HID 恢复后也无法回到 `ble_abs`。
- 位置：`src/app/src/main/java/com/aiou/agent/executor/pointer_executor.kt:163-166`、`src/app/src/main/java/com/aiou/agent/executor/ble_pointer_preference.kt:52-69`
- 问题：旧实现的可达路径是「`loadDeviceProbe=UNKNOWN` → `verifyBleAbs` 在 HID 未就绪时返回 false → `switchToBleRel(reported)` 因固件此时 `mode=ble_rel` 原样返回 → `saveDeviceProbe(UNSUPPORTED)`」，任务背景已把该永久锁死列为本次要修的缺陷。本 diff 只做了「未就绪时不写」的前置/事后校验（`pointer_executor.kt:105-109`、`171-176`），没有任何针对已落盘错误缓存的版本化失效或一次性清理：`UNSUPPORTED -> switchToBleRel(reported)` 无重探分支，全仓仅 `AgentSettingsActivity.kt:79-81` 在用户手动把策略切回 AUTO 时才清缓存（策略本来就是 AUTO 时该监听直接 return）。因此对这批存量用户，AC-0003 后半句不成立，且与「不被错误锁死在蓝牙鼠标模式」的产品意图冲突。
- 建议：为探测缓存引入 schema 版本（或一次性 `clearAllDeviceProbes()`）：读取到旧版本条目时按 `UNKNOWN` 处理，让下一次 AUTO 动作重探一次；在 `progress.md` 记录迁移动作。

### t0118_code_f0002 - 自动重连成功即发布 connected=true 并清空告警，hidReady 沿用断链前旧值

- 严重度：important
- 锚点：AC-0004（「自动重连与会话维护逻辑不再因自定义 GATT 认证通过就误判连接已彻底恢复」；同时短暂违反 AC-0002「仅当…HID 输入均就绪时才亮绿灯、隐藏异常条并允许任务启动」）；失败场景：断链期间系统 HID 未恢复，私有 GATT 重连/鉴权成功 → 快照先发布 `connected=true / hidReady=true（旧值）/ lastError=null`，顶栏转绿、`ReadinessCollector` 判就绪、`runManagedGoal` 放行，直到异步快照刷新完成才纠正。
- 位置：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1415-1431`（`handleLinkTransition` 的 `disconnected` / `reconnected` 分支）；消费点 `src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt:616-617`、`src/app/src/main/java/com/aiou/agent/ui/readiness_actions.kt:134`、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1098`
- 问题：`disconnected` 分支只置 `connected=false`，保留 `hidReady/bleHidReady`；`reconnected` 分支用 `copy(connected=true, linkSummary=..., lastError=null)` 发布状态，未重置就绪位，唯一的真值重算在 `scope.launch` 里的 `buildConnectedPeripheralSnapshot`（`standalone_agent_host.kt:1433-1445`），它要串行完成 `status`、`wake_list`、`ota_info` 三次 BLE 往返后才 `updatePeripheral { refreshed }`。在该窗口内（正常几十毫秒，链路慢时可达数秒），`connected=true && hidReady=true` 是断链前的陈旧值，异常条被隐藏、任务门禁放行；若用户此时发起任务，会走到第一次指针动作才由 `PointerExecutor` 抛「外设输入通道未就绪」，正是本 AC 要消除的「认证通过即误判恢复」。现有 `BleHogpReadinessAndReconnectTest` 未覆盖该状态迁移；t0129 只补重连接线测试，也未要求校验重连瞬间就绪位必须复位。
- 建议：`disconnected`/`reconnected` 时显式置 `hidReady=false`、`bleHidReady=false`（或引入「校验中」态），仅在 `refreshed` 落盘后再发布就绪与清空 `lastError`；不要在刷新前发布 `connected=true` 的绿色快照。

### t0118_code_f0003 - 新增就绪字段默认值全部 fail-open（缺省即就绪）

- 严重度：minor
- 锚点：AC-0001 范围「未带合法 HID 就绪字段时按契约显式拒绝或不可静默当成已就绪」；失败场景：任何省略就绪字段的构造点（现有仅测试，未来易扩散）会直接得到绿色快照，掩盖真实的 `ble=unavailable`。
- 位置：`src/app/src/main/java/com/aiou/agent/bridge/ble_hid_client.kt:15-18`、`src/app/src/main/java/com/aiou/agent/agent/peripheral_actuator.kt:249-250`、`src/app/src/main/java/com/aiou/agent/ui/readiness_checkup.kt:41`
- 问题：`HidStatus` 以 `usbState="ok"/bleState="ok"` 派生 `hidReady=true`；`PeripheralStatusSnapshot` 用 `hidReady = connected`、`bleHidReady = connected && mode != USB_ABS` 兜底，等价于「connected 即就绪」——正是本 task 要拆开的旧假设；`ReadinessInput.peripheralHidReady` 默认 `true`。目前生产路径均显式赋值（`HidProtocol.parseStatus`、`buildConnectedPeripheralSnapshot`），未构成现行行为缺陷，但默认值方向与不变量相反，测试（如 `PeripheralStatusSnapshot(connected = true, ...)`）会静默通过。
- 建议：默认值改为 `false`/不可用，令调用方必须显式提供就绪位；至少为 `PeripheralStatusSnapshot` 移除 `hidReady = connected` 兜底。

### t0118_code_f0004 - 固件主循环重复调用 refreshActivePath()

- 严重度：minor
- 锚点：行为层死代码（本 task 新增的重复语句）
- 位置：`src/firmware/hid_bridge/hid_bridge.ino:904-906`
- 问题：`refreshActivePath(); flushSessionRelease(); refreshActivePath();`——同一轮循环内第二次调用时 `lastActivePath` 已由第一次同步，除非 `flushSessionRelease()` 同步改变 USB 挂载/挂起态（它只做 release 与 `tud_remote_wakeup()`，状态异步生效），否则第二次是空操作。若是为覆盖 `flushSessionRelease` 引起的路径翻转，需要条件或注释；否则应删除。
- 建议：删除重复调用，或在确有语义时补注释说明依赖的同步状态变化。

### t0118_code_f0005 - status 实时推送链路失败无任何可观测信号

- 严重度：minor
- 锚点：健壮性 / 可观测；AC-0001 的端侧获取通道
- 位置：`src/app/src/main/java/com/aiou/agent/bridge/ble_gatt_transport.kt:239-243`、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1568`
- 问题：新增的 `BleControlGatt.NOTIFY_UUID` 描述符回调分支不像 `WRITE_UUID` 分支（`:226-229`）那样检查 `status != GATT_SUCCESS`，订阅失败仍继续订阅语音/OTA 并置 `connected=true`；`applyLiveStatusJson` 对解析失败的推送直接 `runCatching { ... }.getOrNull() ?: return`，无日志。若状态特征订阅或载荷不合法，手机端会静默退回旧快照，直到重启连接或输入设备事件才纠正，现场无诊断线索。
- 建议：检查 CCCD 写状态并在失败时记录固定 tag 警告；对状态推送解析失败做限频日志（含长度/首段），便于定位固件协议漂移。

### t0118_code_f0006 - 生产代码残留未引用常量 BleHogpPolicy.INSTANT

- 严重度：minor
- 锚点：死代码
- 位置：`src/app/src/main/java/com/aiou/agent/bridge/ble_hogp_coordinator.kt:21`
- 问题：`BleHogpPolicy.INSTANT` 在 `src/app/src` 与 `tests` 中零引用（`grep INSTANT` 仅命中定义行），属新增未使用代码；测试侧直接用构造器自定义策略。
- 建议：删除，或移入测试文件作为测试夹具。

## 结论

- 前轮 finding 复核：无（Round 1 首轮）。
- 本轮新发现：6 条（important 2、minor 4）。
- 未进表的提示：
    - 文件过大（物理行数，均含本 task 净增）：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 1662 行（净增 181，超 800 阈值）、`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1325 行（净增 18）、`src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt` 927 行（净增 14）、`src/firmware/hid_bridge/hid_bridge.ino` 968 行（净增 16）。按降级规则仅提示，未进 finding；`standalone_agent_host.kt` 已明显过大，建议后续 task 按「连接编排 / 就绪快照 / 任务门禁」拆分。测试侧 `tests/unit/hid_session/session_cases.cpp` 1618 行（净增 41）属测试轴，一并提示。
    - 圈复杂度（手算近似 McCabe）：`standalone_agent_host.applyLiveStatusJson`、`refreshSystemHidReadiness`、`buildConnectedPeripheralSnapshot` 约 10-13，未达 15；三者重复同一组 `hidOk/bleHidOk` 与「系统蓝牙输入通道未就绪…」文案，当前行为一致，但后续改动易分叉，拆出单一 `deriveReadiness(status, sysOk)` 更稳。
    - 性能提示：`standalone_agent_host.kt:254` 在 `updatePeripheral` 的 StateFlow CAS 变换内执行 `buildConnectedPeripheralSnapshot`（3 次 BLE 往返），竞争重试会重放命令；当前只在连接/恢复路径触发，未观察到缺陷，可后续抽到变换外计算。
    - 范围外观察：`docs/findings/d0009_meizu_adb_text_injection_ime.md` 与 t0118 的 HOGP/就绪 AC 无关（真机补验副产品，内容本身有效）；`t0126`、`t0129` 为旁支草稿（指纹已排除）；`HidProtocolTest.kt` / `session_cases.cpp` 在派审后按测试 review 恢复了被删断言，属测试轴且实现代码未随之变化。
    - scope 漂移：派审注入指纹 `defd81cec1f26fa1` 对应无障碍微调尚未回退的旧树；该微调已于 23:10-23:18 回退（`progress.md` 23:15 记录），测试文件又在 23:29-23:30 由 test review 驱动更新。本报告按写入时 worktree 复算指纹 `d98da07104e604c1`，代码轴实现文件自 21:09 起未变；若判定要求与派审注入值严格一致，需下一轮重新派审。
    - 流程数据缺陷（非代码 finding）：`progress.md` 处置表 `t0118_test_f0003`/`f0004` 的 `fix_ref` 写成带反引号的 `` `t0129` ``，`task.py review-status --task-dir ...` 报 `fix_ref 非法：'`t0129`'（须为四位 follow-up tid，如 t0001)`；实施侧去掉反引号即可，属进度表格式问题。
- 总体判断：AC-0001/AC-0002 的控制链路、协议解析与全端假就绪展示已真实落地；但 AC-0003 缺存量污染缓存迁移、AC-0004 的重连状态发布仍会短暂假就绪并放行任务，属未解决 important，判 FAIL。
- 系统性 follow-up：无。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。固件 `statusJson` 保留三路径并持续输出 `usb`/`ble`，`loop()` 在 link、`bleHid.ready()`、活动路径变化时即时 `notifyStatus`（`hid_bridge.ino:915-930`）；`HidProtocol.parseStatus` 强制 `usb`/`ble` 枚举并派生 `hidReady`/`bleHidReady`，缺失/非法值抛 `HidProtocolException`（`hid_protocol.kt:40-58,102-112`）；本轮重跑 `pytest tests/unit/test_hid_session_firmware.py` 78 项通过，含 `ble_hogp_service_uuid_and_immediate_status_push_on_hid_readiness_change`。`HidStatus` 的 fail-open 默认值另见 f0003。
- AC-0002：TICK-VALID，re_verified。`ReadinessDiagnostics` 新增 `peripheral_link` WARNING + `RECONNECT_PERIPHERAL`（`readiness_checkup.kt:339-348`）、`ReadinessCollector` 透传、`MainActivity` 徽章 amber「输入未就绪」、`ChatStreamRenderer` 告警行与「恢复输入」、`AgentSettingsActivity` 连接状态 amber/详情文案/系统蓝牙按钮、`runManagedGoal` 发射前阻断（`standalone_agent_host.kt:1098-1103`）均已接上；瞬时重连窗口见 f0002。
- AC-0003：TICK-VOID，re_verified。新逻辑确已阻止新增污染（未就绪前置中止 + 探测后复核），但旧版本已落盘的 `probe_* = unsupported` 无失效/迁移路径，`UNSUPPORTED` 分支直接回退 `ble_rel` 不再探测（`pointer_executor.kt:165`），AC 的「此前发生过…HID 恢复后仍可探测启用 `ble_abs`」对存量安装不成立，见 f0001。
- AC-0004：TICK-VOID，re_verified。`BleHogpCoordinator` 的 HOGP 优先窗、SMP 退让与有界 ACL 释放/回连已实现，固件也广播 `0x1812` 并即时推送；但 `handleLinkTransition("disconnected"/"reconnected")` 不重置就绪位、且在异步快照刷新前就清空 `lastError` 并发布 `connected=true`，形成「认证通过即绿色/放行」窗口，违反本 AC 首句，见 f0002。
- AC-0005：TICK-VALID，trust_prior。依赖魅族 20 与物理 ESP32-S3 真机；依据 `progress.md` 23:15 记录与 `.scratch/t0118_device_verify/hogp_final.txt`（`HOGP connection state=2`）、`input_final.txt`（枚举 `AI Fei Bluetooth HID` 节点）、任务成功截图，无法离线独立复验。

coverage = 2 / 5

verdict: FAIL

## Round 2 (2026-12-09T00:15:19+08:00)

- task：`t0118_ble_hogp_reconnect_and_hid_readiness_split`
- spec：`docs/tasks/t0118_ble_hogp_reconnect_and_hid_readiness_split/task.md`
- diff_anchor：`380efc138c5b9fdbef9f31b5385638178e9b3293`
- target：`git diff 380efc138c5b9fdbef9f31b5385638178e9b3293`
- round：2
- reviewed_at：2026-12-09T00:15:19+08:00

reviewed_scope: a936faaeea6ee59e

## Findings

### t0118_code_f0007 - 重连后的异步就绪刷新可在二次断链后回写陈旧 `connected=true`，甚至回写绿色 `hidReady`

- 严重度：important
- 锚点：AC-0004「自动重连与会话维护逻辑不再因…误判连接已彻底恢复」；同时违反 AC-0002「仅当控制通道在线且…才亮绿灯」。失败场景：`reconnected` 触发的异步快照刷新在 `statusInfo()` 已成功返回、`wake_list`/`ota_info` 尚未返回时链路再次断开，`disconnected` 分支已发布 `connected=false`；随后刷新协程仍用刷新期间读到的 `status` 构造 `connected=true` 快照（若 `status` 读取早于断链且 InputManager 此刻仍枚举到外设输入节点，则 `hidReady=true`）并无条件覆盖离线快照，顶栏/体检短暂转绿、`runManagedGoal` 门禁不拦截，直到下一轮自动重连失败或再次 `reconnected` 才纠正。
- 位置：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1431-1443`（刷新协程只校验 `session === origin`，未校验 `origin.client.connected`）、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1526-1527`（`buildConnectedPeripheralSnapshot` 硬编码 `connected = true`）
- 问题：`session === origin` 只证明会话对象未被替换，链路在会话内的二次断连仍满足该条件；`updatePeripheral { refreshed }` 完全忽略当前快照，等价于把「断链前读到的旧状态」重新发布。可复现路径：`reconnected` → `buildConnectedPeripheralSnapshot` 的 `statusInfo()` 成功 → 外设断电/掉线 → 自动重连线程发布 `disconnected` → 刷新协程返回 `refreshed` 并覆盖。该窗口正是 d0008 描述的加密/ACL 不稳定重连场景，不是纯理论竞态。
- 建议：在发布前校验 `synchronized(lock) { session === origin && origin.client.connected }`，或在 `updatePeripheral` 变换内用 `cur.connected`/`origin.client.connected` 守卫；更彻底的做法是让 `buildConnectedPeripheralSnapshot` 由 `client.connected` 派生 `connected`（断链时直接返回离线/校验中态），避免硬编码 `connected=true`。

### t0118_code_f0008 - 会话内断链未清 `lastFirmware*`，「校验中」窗口可被 InputManager 事件提前转绿

- 严重度：minor
- 锚点：行为缺陷（AC-0004 状态复核）；失败场景：链路断开后 `lastFirmwareHidReady`/`lastFirmwareBleHidReady` 仍保留断链前的 `true`（`disconnectedPeripheralSnapshot` 只改快照字段；`closeSessionLocked` 的复位在会话内自动重连路径不会执行），随后 `reconnectedPendingSnapshot` 处于「正在校验」的 `connected=true / hidReady=false` 窗口，任一 `InputManager` 输入设备增删/变化回调触发 `refreshSystemHidReadiness()`，就会用「旧固件就绪位 × 新系统枚举」直接算出 `hidReady=true` 并转绿，绕过本轮为 f0002 增加的固件状态复核等待。
- 位置：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1606-1623`（`refreshSystemHidReadiness` 复用 `lastFirmware*`）、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1664-1673`（断链快照不复位 volatile）、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1642-1645`（仅 `closeSessionLocked` 复位）
- 问题：f0002 的 pending 态只在「没有其他状态更新源」时有效；InputManager 监听在会话内断链后仍然注册，且新增的「节点恢复」事件恰好与重连窗口重叠。`refreshSystemHidReadiness` 与 `buildConnectedPeripheralSnapshot` 的就绪推导语义不一致（后者要求固件与系统同时为真，前者允许固件侧使用过期值）。
- 建议：在 `disconnected`/`reconnect_failed` 分支显式复位 `lastFirmwareHidReady=false`、`lastFirmwareBleHidReady=false`（或把固件就绪位纳入快照，pending 态不复用旧值），并让 `refreshSystemHidReadiness` 在 pending 校验完成前保持未就绪。

### t0118_code_f0009 - `PointerExecutor.systemBleHidReadyProvider` 默认值 fail-open

- 严重度：minor
- 锚点：AC-0003/AC-0004 的「系统输入通道就绪」前提；失败场景：任何新建 `PointerExecutor` 时漏传 provider 的路径默认 `{ true }`，`sysOk` 恒真，系统蓝牙输入未挂载时仍会进入能力探测/指针动作，AC-0003 的防污染前提在校验层失效。
- 位置：`src/app/src/main/java/com/aiou/agent/executor/pointer_executor.kt:38`
- 问题：生产路径目前只在 `standalone_agent_host.kt:1475-1485` 显式注入 `::isSystemBleHidMounted`，本轮修正了 `HidStatus`/`PeripheralStatusSnapshot`/`ReadinessInput` 的 fail-open 默认值，但这一新增安全前提仍是 fail-open，且大量单测依赖默认值，后续构造点容易静默绕过。
- 建议：把 `systemBleHidReadyProvider` 改为必填参数，或默认 `{ false }` 并要求所有测试显式注入；至少在 KDoc 中声明「默认只用于测试」。

## 结论

- 前轮 finding 复核：
    - `t0118_code_f0001`（important）：已消除。`src/app/src/main/java/com/aiou/agent/executor/ble_pointer_preference.kt:45-55,85-90` 引入 `probe_schema_version=2`，首次加载用一次性版本迁移清空全部 `probe_*`；`BlePointerPreferenceStoreTest.legacy probe cache is invalidated once on upgrade` 本轮重跑通过，存量 `UNSUPPORTED` 不再永久锁死 `ble_rel`。
    - `t0118_code_f0002`（important）：原报告窗口已消除，但同一状态发布链仍留有二次断链竞态，见 f0007。`disconnected/reconnect_failed` 立即撤销就绪位（`standalone_agent_host.kt:1415-1417` 与 `1664-1673`）；`reconnected` 先发布 `lastError=正在校验…` 的 pending 快照（`:1426-1430` 与 `1676-1684`），异步刷新落盘后才发布真值；`runManagedGoal` 在 `connected && !hidReady` 时阻断（`:1097-1103`）。
    - `t0118_code_f0003`（minor）：已消除。`HidStatus.usbState/bleState/bleHidReady/hidReady`（`ble_hid_client.kt:10-20`）、`PeripheralStatusSnapshot.hidReady/bleHidReady`（`peripheral_actuator.kt:246-252`）、`ReadinessInput.peripheralHidReady`（`readiness_checkup.kt:41`）均改为 fail-closed；但 `PointerExecutor` 新增 seam 仍 fail-open，见 f0009。
    - `t0118_code_f0004`（minor）：已消除。`src/firmware/hid_bridge/hid_bridge.ino:904` 主循环只保留一次 `refreshActivePath()`，`:913-929` 的状态推送基于该次刷新后的 `lastActivePath`。
    - `t0118_code_f0005`（minor）：已消除。`src/app/src/main/java/com/aiou/agent/bridge/ble_gatt_transport.kt:235-238` 对 status CCCD 写失败记录固定 tag 告警；`standalone_agent_host.kt:1566-1568` 对实时 status 解析失败记录截断原文日志。
    - `t0118_code_f0006`（minor）：已消除。`src/app/src/main/java/com/aiou/agent/bridge/ble_hogp_coordinator.kt` 已无 `INSTANT` 常量，`grep INSTANT src/app/src` 零命中。
- 本轮新发现：3 条（important 1、minor 2）。
- 未进表的提示：
    - 文件过大（物理行数，均含本 task 净增）：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 1684 行（净增 203，超 800）、`src/app/src/main/java/com/aiou/agent/bridge/ble_gatt_transport.kt` 552 行（净增 38，超 400）、`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1325 行（净增 18）、`src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt` 927 行（净增 14）、`src/firmware/hid_bridge/hid_bridge.ino` 967 行（净增 15）。按降级规则仅提示；`standalone_agent_host.kt` 已明显过大，建议后续按「连接编排 / 就绪快照 / 任务门禁」拆分。测试侧 `tests/unit/hid_session/session_cases.cpp` 1618 行（净增 41）、`src/app/src/test/java/com/aiou/agent/bridge/BleHogpReadinessAndReconnectTest.kt` 421 行（未达 600）仅属测试轴提示。
    - 圈复杂度（手算近似 McCabe）：`connectPeripheral` 约 9、`BleHogpCoordinator.recoverSplitBrainIfNeeded` 约 11-12、`handleLinkTransition` 约 8-9，均未达 15；`applyLiveStatusJson` / `refreshSystemHidReadiness` / `buildConnectedPeripheralSnapshot` 仍重复同一组 `hidOk/bleHidOk` 推导与「系统蓝牙输入通道未就绪…」文案，靠 `lastError.contains("输入通道未就绪")` 字符串耦合清理错误，建议抽单一 `deriveReadiness(firmwareStatus, sysOk)` 并返回显式原因码。
    - AC-0004 自动恢复触发边界（未按 finding 计）：协调器当前只在 `connectPeripheral`（首连、重连、用户「恢复输入」）与生命周期 `triggerAutoReconnectIfEligible` 中调用；`applyLiveStatusJson` / `refreshSystemHidReadiness` 实时观测到 `ble=unavailable` 时只更新诊断，不自动触发 release/reconnect。AC-0005 的「自动或一键」与当前实现自洽，但若产品要求「前台观测即自动有序恢复」，需要补 observation→coordinator 接线。
    - 指纹漂移：派审注入 `0b43cdd4749073d9` 对应 2026-12-08T23:49:51 渲染时的树；之后 `task.md` 在 23:58 将 AC 由 `[ ]` 改为 `[x]`，三个测试夹具在 23:50-23:53 按 fail-closed 默认值更新（`ReadinessCheckupTest.kt`、`StandaloneRuntimeWiringTest.kt`、`OmniVisualAndEndToEndTest.kt`）。实现源文件最后修改时间为 23:43-23:46，早于派审，故代码轴结论不受影响；本报告按 checker 规则写入当前 worktree 复算指纹 `a936faaeea6ee59e`。该时序属派审与收尾并发的流程问题，若要求与会话注入值严格一致，需重新渲染 prompt。
    - 范围外观察：`docs/findings/d0009_meizu_adb_text_injection_ime.md` 与 t0118 的 HOGP/就绪 AC 无关（真机补验副产品，内容本身有效）；`t0126`、`t0129` 为旁支草稿（指纹已排除）。
- 总体判断：Round 1 的两条 important 已按 diff 真实修复（探测缓存迁移、重连 pending 态），但异步刷新落盘缺少链路在线校验，仍可在二次断链后回写假在线/假绿色，属未解决 important；AC-0004 打勾因此作废，判 FAIL。
- 系统性 follow-up：无。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`statusJson()` 保留三路径并输出 `usb`/`ble`（`src/firmware/hid_bridge/hid_bridge.ino:257-279`），`loop()` 在 `link`、`bleHid.ready()` 或活动路径变化时即时推送（`:913-930`）；`HidProtocol.parseStatus` 强制解析两字段并派生 `hidReady`/`bleHidReady`，缺失/非法值抛错（`src/app/src/main/java/com/aiou/agent/bridge/hid_protocol.kt:34-63,102-112`）；本轮重跑 `pytest tests/unit/test_hid_session_firmware.py` 78 项通过，含 `ble_hogp_service_uuid_and_immediate_status_push_on_hid_readiness_change`。
- AC-0002：TICK-VALID，re_verified。`ReadinessDiagnostics.peripheral_link` 分裂态 WARNING + `RECONNECT_PERIPHERAL`（`src/app/src/main/java/com/aiou/agent/ui/readiness_checkup.kt:339-348`），`ReadinessCollector` 透传 `peripheralHidReady`（`readiness_actions.kt:134`），主页徽章 amber「输入未就绪」（`MainActivity.kt:616-646`）、告警条文案与「恢复输入」（`chat_stream_renderer.kt:982-1005`）、设置页连接行/状态文案/系统蓝牙按钮（`AgentSettingsActivity.kt:309-314,796-820,413-420`）、`runManagedGoal` 发射前阻断（`standalone_agent_host.kt:1097-1103`）均已接上；本轮重跑 `ReadinessCheckupTest` 与 `BleHogpReadinessAndReconnectTest` 通过；瞬时假绿色残余见 f0007/f0008。
- AC-0003：TICK-VALID，re_verified。`PointerExecutor` 在 `!status.hidReady || !sysOk` 时拒绝执行（`src/app/src/main/java/com/aiou/agent/executor/pointer_executor.kt:105-109`），探测后再复核 `hidReady`/`bleHidReady`/`sysOk` 才允许写 `UNSUPPORTED`（`:169-181`）；`SharedPrefsBlePointerPreferenceStore` 的 `probe_schema_version=2` 一次性清空存量旧缓存（`ble_pointer_preference.kt:45-55,85-90`），本轮重跑 `BlePointerPreferenceStoreTest` 与 `BleHogpReadinessAndReconnectTest` 通过，HID 恢复后可重新探测并启用 `ble_abs`。
- AC-0004：TICK-VOID，re_verified。`BleHogpCoordinator` 的 HOGP 优先窗、SMP 退让、有界 ACL 释放/回连与 pending 态已实现（`ble_hogp_coordinator.kt:36-90`、`standalone_agent_host.kt:1415-1443,1676-1684`），但重连后的异步刷新在二次断链后仍会覆盖离线状态并可能回写绿色 `hidReady`，违反「不再误判连接已彻底恢复」，见 f0007；另有 pending 窗口被 InputManager 事件提前转绿的问题，见 f0008。
- AC-0005：TICK-VALID，trust_prior。依赖魅族 20 与物理 ESP32-S3 真机；依据 `progress.md` 23:15 记录与 `.scratch/t0118_device_verify/` 的 `HOGP connection state=2`、`AI Fei Bluetooth HID` 输入节点枚举、任务截图，无法离线独立复验。

coverage = 4 / 5

verdict: FAIL

## Round 3 (2026-12-09T00:30:45+08:00)

- task：`t0118_ble_hogp_reconnect_and_hid_readiness_split`
- spec：`docs/tasks/t0118_ble_hogp_reconnect_and_hid_readiness_split/task.md`
- diff_anchor：`380efc138c5b9fdbef9f31b5385638178e9b3293`
- target：`git diff 380efc138c5b9fdbef9f31b5385638178e9b3293`
- round：3
- reviewed_at：2026-12-09T00:30:45+08:00

reviewed_scope: 8d611bdc65ddfebe

## Findings

无（0 条新发现）。

## 结论

- 前轮 finding 复核：
    - `t0118_code_f0007`（important）：已消除。`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1435-1447` 在 `synchronized(lock)` 内以 `canApplyReconnectedRefresh(session === origin, origin.client.connected)` 双条件守卫回写；二次断链时 `origin.client.connected` 已为 false（`BleGattTransport.onConnectionStateChange` 先置 `connected=false`，`client.onDisconnected()` 先置 `authenticated=false`），旧 status 快照被丢弃，pending 未就绪态保留。断链处理与回写共用同一把 host lock，无论先后都收敛到离线快照或 pending，不再出现持久 `connected=true` 假绿。新增 `reconnected refresh requires current session and live link`（`src/app/src/test/java/com/aiou/agent/bridge/BleHogpReadinessAndReconnectTest.kt:424-428`）本轮重跑通过。
    - `t0118_code_f0008`（minor）：已消除。`handleLinkTransition` 的 `disconnected/reconnect_failed` 分支（`:1415-1419`）与 `reconnected` 分支（`:1432-1434`）均在发布快照前复位 `lastFirmwareHidReady=false`、`lastFirmwareBleHidReady=false`；pending 窗口内 InputManager 事件触发 `refreshSystemHidReadiness()` 时不再能用断链前的固件就绪位直接转绿。`closeSessionLocked` 的既有复位保留（`:1656-1657`）。
    - `t0118_code_f0009`（minor）：同意按遗留处理。`src/app/src/main/java/com/aiou/agent/executor/pointer_executor.kt:38` 仍为 `{ true }`，已在 `progress.md` Round 2 表登记 `遗留 -> t0129`，`t0129` 补充范围明确包含移除默认值/显式必填与测试构造点更新，minor 不阻断本 task。
    - Round 1 的 `t0118_code_f0001`–`f0006` 复核结论沿用 Round 2；本轮相对 Round 2 的实现改动仅 `standalone_agent_host.kt` 的复检守卫与 `lastFirmware*` 复位，探测缓存迁移、`PointerExecutor` 防污染、固件状态推送与日志实现均无回归。
- 本轮新发现：0 条。
- 未进表的提示：
    - 文件过大（物理行数，含本 task 净增）：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 1700 行（净增 219，超 800）、`src/app/src/main/java/com/aiou/agent/bridge/ble_gatt_transport.kt` 552 行（净增 38，超 400）、`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1325 行（净增 18）、`src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt` 927 行（净增 14）、`src/firmware/hid_bridge/hid_bridge.ino` 967 行（净增 15）；测试侧 `BleHogpReadinessAndReconnectTest.kt` 429 行（未达 600 阈值）。按降级规则仅提示，`standalone_agent_host.kt` 仍建议后续按「连接编排 / 就绪快照 / 任务门禁」拆分。
    - 残余极窄竞态（未进表）：`connectPeripheral` 的同步恢复路径 `standalone_agent_host.kt:249-262` 在 `recoverSplitBrainIfNeeded` 返回的 `recovered` 落盘前若恰逢二次断链，`return updatePeripheral { recovered }` 仍可能短暂回写 `connected=true`；窗口在微秒级且随后由 `disconnected` 快照/自动重连收敛。建议后续把该最终落盘也统一走 `client.connected` 守卫，避免与 f0007 同类的路径分叉。
    - 就绪派生仍有三处重复（`buildConnectedPeripheralSnapshot` / `applyLiveStatusJson` / `refreshSystemHidReadiness`）并靠 `lastError.contains("输入通道未就绪")` 字符串耦合清理错误；`buildConnectedPeripheralSnapshot` 通过全局 `lastFirmware*` 的副作用传递状态，跨重连代际存在极短过期窗口（本轮 reset 已覆盖报告场景）。建议后续抽 `deriveReadiness(firmwareStatus, sysOk)` 并把固件就绪位放进快照/结果值，减少隐式全局状态。
    - 测试轴提示：本轮新增测试只覆盖 `canApplyReconnectedRefresh` 的真值表，未覆盖 `handleLinkTransition` 与 pending 窗口的集成接线；属测试 review 范围，不影响代码轴结论。
    - 范围外：`t0126`、`t0129` 为旁支草稿；`docs/findings/d0009_meizu_adb_text_injection_ime.md` 为真机补验副产品，与 HOGP/就绪 AC 无关。
- 总体判断：第 2 轮的两条阻塞/次级 finding 均已按 diff 真实修复，复检与复位链路闭环，无未解决 critical/important；AC 打勾与实现一致，判 PASS。
- 系统性 follow-up：`t0129`（已存在，承接 f0009 与测试接线）；无新增。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。固件 `statusJson()` 持续输出 `usb`/`ble` 并在 `BleHid` 就绪/活动路径变化时即时推送（`src/firmware/hid_bridge/hid_bridge.ino:257-279,913-930`），`HidProtocol.parseStatus` 强制解析并派生 `hidReady`/`bleHidReady`（`src/app/src/main/java/com/aiou/agent/bridge/hid_protocol.kt:34-63,102-112`）；固件本轮无改动，Round 2 重跑 `pytest tests/unit/test_hid_session_firmware.py` 78 项通过。
- AC-0002：TICK-VALID，re_verified。分裂态 `peripheral_link` WARNING（`src/app/src/main/java/com/aiou/agent/ui/readiness_checkup.kt:339-348`）、主页徽章/告警条（`MainActivity.kt:616-646`、`chat_stream_renderer.kt:982-1005`）、设置页连接状态与系统蓝牙入口（`AgentSettingsActivity.kt:309-314,413-420,796-820`）、`runManagedGoal` 发射前阻断（`standalone_agent_host.kt:1097-1103`）均保持；本轮重跑 `ReadinessCheckupTest`、`BleHogpReadinessAndReconnectTest` 通过，pending/离线态不再被旧刷新覆盖为绿色。
- AC-0003：TICK-VALID，re_verified。`PointerExecutor` 在 `!status.hidReady || !sysOk` 时拒绝执行并在探测后复核才允许写 `UNSUPPORTED`（`src/app/src/main/java/com/aiou/agent/executor/pointer_executor.kt:105-109,169-181`）；`SharedPrefsBlePointerPreferenceStore` 的 `probe_schema_version=2` 一次性清空存量旧缓存（`ble_pointer_preference.kt:45-55,85-90`）保持；本轮重跑相关单测通过，HID 恢复后可重新探测并启用 `ble_abs`。
- AC-0004：TICK-VALID，re_verified。Round 2 的 f0007/f0008 已消除：`reconnected` 先复位固件就绪位并发布 pending（`standalone_agent_host.kt:1428-1434`），异步刷新仅在会话未替换且链路在线时回写（`:1435-1447`），`disconnected/reconnect_failed` 立即复位并发离线快照（`:1415-1419,1674-1683`）；`BleHogpCoordinator` 的 HOGP 优先窗、SMP 退让与有界恢复保持（`ble_hogp_coordinator.kt:36-90`），超窗保持显式诊断；本轮重跑 `BleHogpReadinessAndReconnectTest`（含 f0007 守卫真值表）与 `StandaloneRuntimeWiringTest` 通过。
- AC-0005：TICK-VALID，trust_prior。依赖魅族 20 与物理 ESP32-S3 真机；依据 `progress.md` 23:15 记录与 `.scratch/t0118_device_verify/` 的 `HOGP connection state=2`、`AI Fei Bluetooth HID` 输入节点枚举与任务截图，无法离线独立复验。

coverage = 4 / 5

verdict: PASS

## Round 4 (2026-12-09T01:03:42+08:00)

- task：`t0118_ble_hogp_reconnect_and_hid_readiness_split`
- spec：`docs/tasks/t0118_ble_hogp_reconnect_and_hid_readiness_split/task.md`
- diff_anchor：`380efc138c5b9fdbef9f31b5385638178e9b3293`
- target：`git diff 380efc138c5b9fdbef9f31b5385638178e9b3293`
- round：4
- reviewed_at：2026-12-09T01:03:42+08:00

reviewed_scope: 63aa73d3df009780

## Findings

无（0 条新发现）。

## 结论

- 前轮 finding 复核：
    - `t0118_code_f0007`（important）：保持已修。本轮生产代码未改动，`standalone_agent_host.kt` 最后修改时间 00:22:41，早于 Round 3 评审（00:30:45）；`canApplyReconnectedRefresh(session === origin, origin.client.connected)` 守卫与同一 host lock 内的回写顺序仍为 `:1435-1447`；`src/app/src/main` + `src/firmware` 的 diff 仍为 17 files / +574/-56，与 Round 3 一致。
    - `t0118_code_f0008`（minor）：保持已修。`disconnected/reconnect_failed` 与 `reconnected` 分支的 `lastFirmwareHidReady`/`lastFirmwareBleHidReady` 复位仍在 `:1415-1419`、`:1432-1434`，生产代码无回归。
    - `t0118_code_f0009`（minor）：Round 2 处置表 `遗留 -> t0129` 不变；`pointer_executor.kt:38` 的 `{ true }` 默认值属已知 minor，不阻断本 task。
- 本轮变更仅测试轴：`src/app/src/test/java/com/aiou/agent/bridge/HidProtocolTest.kt`（00:33:20）按 test review f0006 补 `ble_abs`/`path_guard`/`keyboard` 非布尔值与 legacy `"mode":"rel"` 拒绝用例；`tests/unit/hid_session/session_cases.cpp:185`（00:33:28）按 f0007 补 USB 路径 `"usb":"ok"` 断言。生产源码与固件最后修改时间均不晚于 00:22:41，本轮未改生产代码；新增用例与 `HidProtocol.parseStatus` 的 `requireBoolean`/`requireEnumString`、固件 `statusJson()` 的 `usb` 取值一致，属测试补强而非行为变化。
- 本轮新发现：0 条。
- 未进表的提示：
    - 文件规模未变化：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 1700 行（净增 219，超 800）、`src/app/src/main/java/com/aiou/agent/bridge/ble_gatt_transport.kt` 552 行（净增 38，超 400）、`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1325 行、`src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt` 927 行、`src/firmware/hid_bridge/hid_bridge.ino` 967 行；测试侧 `BleHogpReadinessAndReconnectTest.kt` 429 行。仍按 Round 3 结论仅提示。
    - Round 3 列出的残余极窄竞态（`connectPeripheral` 同步恢复最终落盘）与三处就绪派生重复本轮无变化，维持提示，不构成 finding。
    - 测试轴：Round 3 新增的 f0007 守卫测试仍只覆盖纯 helper 真值表，`handleLinkTransition`/pending 窗口的集成接线由 `t0129` 跟踪；`review_test.md` 目前仍为 Round 2（scope `8d611bdc65ddfebe`），整体门禁需测试轴按当前 scope 补 Round 3 报告后才可 done。
- 总体判断：生产代码相对 Round 3 无改动，Round 3 的 PASS 维持；本轮仅补测试负向/`usb:"ok"` 断言且全部通过，当前 worktree scope 为 `63aa73d3df009780`，代码轴判 PASS。
- 系统性 follow-up：`t0129`（已存在，承接 f0009 与测试接线）；无新增。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。固件 `statusJson()` 持续输出 `usb`/`ble` 并在 `BleHid` 就绪/活动路径变化时即时推送（`src/firmware/hid_bridge/hid_bridge.ino:257-279,913-930`），`HidProtocol.parseStatus` 强制两字段并派生 `hidReady`/`bleHidReady`（`src/app/src/main/java/com/aiou/agent/bridge/hid_protocol.kt:34-63,102-112`）；本轮 `HidProtocolTest`（含 f0006 非布尔/legacy 拒绝）与 `pytest tests/unit/test_hid_session_firmware.py` 78 项均重跑通过，`session_cases.cpp:185` 补上 USB 路径 `"usb":"ok"` 直接断言。
- AC-0002：TICK-VALID，re_verified。分裂态 `peripheral_link` WARNING（`src/app/src/main/java/com/aiou/agent/ui/readiness_checkup.kt:339-348`）、主页徽章/告警条（`MainActivity.kt:616-646`、`chat_stream_renderer.kt:982-1005`）、设置页连接状态与系统蓝牙入口（`AgentSettingsActivity.kt:309-314,413-420,796-820`）、`runManagedGoal` 发射前阻断（`standalone_agent_host.kt:1097-1103`）保持；生产代码本轮无改动，Round 3 已复验的 pending/离线收敛继续成立。
- AC-0003：TICK-VALID，re_verified。`PointerExecutor` 在 `!status.hidReady || !sysOk` 时拒绝执行并在探测后复核才允许写 `UNSUPPORTED`（`src/app/src/main/java/com/aiou/agent/executor/pointer_executor.kt:105-109,169-181`）；`SharedPrefsBlePointerPreferenceStore` 的 `probe_schema_version=2` 存量清理保持（`ble_pointer_preference.kt:45-55,85-90`）；本轮重跑 `BlePointerPreferenceStoreTest`、`BleHogpReadinessAndReconnectTest` 通过。
- AC-0004：TICK-VALID，re_verified。f0007/f0008 修复保持：`reconnected` 复位固件就绪位并发布 pending（`standalone_agent_host.kt:1428-1434`），异步刷新仅在会话未替换且链路在线时回写（`:1435-1447`），`disconnected/reconnect_failed` 立即复位并发离线快照（`:1415-1419,1674-1683`）；`BleHogpCoordinator` 的 HOGP 优先窗、SMP 退让与有界恢复保持（`ble_hogp_coordinator.kt:36-90`）；本轮生产代码无改动，相关单测重跑通过。
- AC-0005：TICK-VALID，trust_prior。依赖魅族 20 与物理 ESP32-S3 真机；依据 `progress.md` 23:15 记录与 `.scratch/t0118_device_verify/` 的 `HOGP connection state=2`、`AI Fei Bluetooth HID` 输入节点枚举与任务截图，无法离线独立复验。

coverage = 4 / 5

verdict: PASS

## Round 5 (2026-12-09T01:15:03+08:00)

- task：`t0118_ble_hogp_reconnect_and_hid_readiness_split`
- spec：`docs/tasks/t0118_ble_hogp_reconnect_and_hid_readiness_split/task.md`
- diff_anchor：`380efc138c5b9fdbef9f31b5385638178e9b3293`
- target：`git diff 380efc138c5b9fdbef9f31b5385638178e9b3293`
- round：5
- reviewed_at：2026-12-09T01:15:03+08:00

reviewed_scope: ae4fe447fbedde4b

## Findings

无（0 条新发现）。

## 结论

- 前轮 finding 复核：
    - `t0118_code_f0007`（important）：保持已修。生产代码自 Round 4 未改（`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 最后修改 00:22:41；`src/app/src/main` + `src/firmware` diff 仍为 17 files / +574/-56）；`canApplyReconnectedRefresh(session === origin, origin.client.connected)` 守卫与同 lock 内回写仍为 `:1435-1447`。
    - `t0118_code_f0008`（minor）：保持已修。`disconnected/reconnect_failed` 与 `reconnected` 分支的 `lastFirmwareHidReady`/`lastFirmwareBleHidReady` 复位仍在 `:1415-1419`、`:1432-1434`。
    - `t0118_code_f0009`（minor）：`遗留 -> t0129` 不变；`pointer_executor.kt:38` 的 `{ true }` 默认值属已知 minor，不阻断。
- 本轮 scope 变化核对：相对 Round 4，`src/app/src/main`、`src/firmware`、`src/app/src/test`、`tests/unit` 下所有文件均无晚于 00:33 的修改（生产源码最新 00:22:41，测试最新 00:33:28），生产 diff 行数保持 +574/-56；`task.md` 仍为全部 `- [x]`（mtime 00:53:44）。当前 `reviewed_scope` `ae4fe447fbedde4b` 的刷新来自流程/草稿文档与 review 过程文件格式化（t0126 草稿从交付面移除、t0129 task.md 及 review 文件被 `md_format.py --changed` 格式化），不涉及生产代码、测试代码或 AC 契约内容。
- 本轮新发现：0 条。
- 未进表的提示：
    - 文件规模未变化：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 1700 行（净增 219，超 800）、`src/app/src/main/java/com/aiou/agent/bridge/ble_gatt_transport.kt` 552 行（净增 38，超 400）、`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1325 行、`src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt` 927 行、`src/firmware/hid_bridge/hid_bridge.ino` 967 行；按 Round 3/4 结论仅提示。
    - Round 3 的残余极窄竞态（`connectPeripheral` 同步恢复最终落盘）与三处就绪派生重复维持提示，不构成 finding。
    - 测试轴：`review_test.md` Round 3 的 `reviewed_scope` 为 `63aa73d3df009780`，与本轮 `ae4fe447fbedde4b` 不一致；代码轴已按当前 scope 重审，整体门禁需测试轴刷新 scope 后才可 done。
- 总体判断：相对 Round 4 生产与测试代码未变，仅流程文档/草稿格式化触发 scope 刷新；无未解决 critical/important，代码轴维持 PASS。
- 系统性 follow-up：`t0129`（已存在）；无新增。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。固件 `statusJson()` 持续输出 `usb`/`ble` 并在 `BleHid` 就绪/活动路径变化时即时推送（`src/firmware/hid_bridge/hid_bridge.ino:257-279,913-930`），`HidProtocol.parseStatus` 强制两字段并派生 `hidReady`/`bleHidReady`（`src/app/src/main/java/com/aiou/agent/bridge/hid_protocol.kt:34-63,102-112`）；本轮相对 Round 4 生产/测试未变，Round 4 已重跑 `HidProtocolTest` 与 `pytest tests/unit/test_hid_session_firmware.py` 78 项通过，`session_cases.cpp:185` 保留 USB 路径 `"usb":"ok"` 断言。
- AC-0002：TICK-VALID，re_verified。分裂态 `peripheral_link` WARNING（`src/app/src/main/java/com/aiou/agent/ui/readiness_checkup.kt:339-348`）、主页徽章/告警条（`MainActivity.kt:616-646`、`chat_stream_renderer.kt:982-1005`）、设置页连接状态与系统蓝牙入口（`AgentSettingsActivity.kt:309-314,413-420,796-820`）、`runManagedGoal` 发射前阻断（`standalone_agent_host.kt:1097-1103`）未变；Round 4 的 pending/离线收敛复验继续成立。
- AC-0003：TICK-VALID，re_verified。`PointerExecutor` 在 `!status.hidReady || !sysOk` 时拒绝执行并在探测后复核才允许写 `UNSUPPORTED`（`src/app/src/main/java/com/aiou/agent/executor/pointer_executor.kt:105-109,169-181`）；`SharedPrefsBlePointerPreferenceStore` 的 `probe_schema_version=2` 存量清理保持（`ble_pointer_preference.kt:45-55,85-90`）；生产代码未变，Round 4 相关单测通过证据沿用。
- AC-0004：TICK-VALID，re_verified。f0007/f0008 修复保持：`reconnected` 复位固件就绪位并发布 pending（`standalone_agent_host.kt:1428-1434`），异步刷新仅在会话未替换且链路在线时回写（`:1435-1447`），`disconnected/reconnect_failed` 立即复位并发离线快照（`:1415-1419,1674-1683`）；`BleHogpCoordinator` 的 HOGP 优先窗、SMP 退让与有界恢复保持（`ble_hogp_coordinator.kt:36-90`）；生产代码未变，Round 4 复验继续成立。
- AC-0005：TICK-VALID，trust_prior。依赖魅族 20 与物理 ESP32-S3 真机；依据 `progress.md` 23:15 记录与 `.scratch/t0118_device_verify/` 的 `HOGP connection state=2`、`AI Fei Bluetooth HID` 输入节点枚举与任务截图，无法离线独立复验。

coverage = 4 / 5

verdict: PASS
