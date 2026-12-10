# Task review t0149（reviewer_focus: 测试）

- task：`t0149_usb_cdc_dual_mode_transport`
- spec：`docs/tasks/t0149_usb_cdc_dual_mode_transport/task.md`
- diff_anchor：`671ead5abbf4bc17ac4cee50bec452a90cf639d7`
- target：`git diff 671ead5abbf4bc17ac4cee50bec452a90cf639d7`
- round：1
- reviewed_at：2026-12-10T03:34:21+08:00

reviewed_scope: 06b02e2c432de9c4

## 复跑结果（只读）

- `pytest tests/unit/test_firmware_sketch.py tests/unit/test_hid_session_firmware.py tests/unit/test_firmware_ble_touch.py -q` → 132 passed，0 failed，0 skipped，197.99s。
- `:app:testDebugUnitTest --tests *.UsbCdcTransportTest --tests *.UsbCdcDualModeHostTest --tests *.HidProtocolTest --tests *.BleHidClientTest` → BUILD SUCCESSFUL；XML 汇总 37 tests / 0 failures / 0 errors / 0 skipped（UsbCdcTransportTest 7、UsbCdcDualModeHostTest 4、HidProtocolTest 9、BleHidClientTest 17）。
- `git status --short` 全部为已暂存改动，无 reviewer 看不到的未跟踪交付文件；`git diff --diff-filter=D` 无删除文件。

## Findings

### t0149_test_f0001 - USB 插拔事件源零覆盖，AC-0004「自动切至」无有效测试，且 DETACHED 未按设备过滤

- 严重度：important
- 锚点：AC-0004「已连 BLE 会话期间插入已授权 USB 外设自动切至 `usb_cdc` 控制与 `USB_ABS`；拔掉 USB 后清理有线传输并自动回退」
- 位置：`src/app/src/main/java/com/aiou/agent/service/usb_peripheral_watcher.kt:24`、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:332`、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:342`；测试 `src/app/src/test/java/com/aiou/agent/agent/UsbCdcDualModeHostTest.kt:91`、`:119`
- 问题：`UsbCdcDualModeHostTest` 四个用例全部直接调用 `attachWiredControl` / `detachWiredControl`，从未产生一次 `USB_DEVICE_ATTACHED` / `USB_DEVICE_DETACHED`。事件链路 `UsbPeripheralWatcher` → `scheduleWiredReconcile`（`standalone_agent_host.kt:323`）→ `handleUsbAttached`（`:332`，含 `AndroidWiredEndpointSource.acquire` 与一次 `requestPermission`）/ `handleUsbDetached`（`:342`）在测试中完全不可达：`wiredEndpointSource` 从未注入，全仓测试对 `UsbPeripheralWatcher|handleUsbAttached|handleUsbDetached|ensureUsbWatcher` 0 命中。失败场景：接收器 action 字符串写错、`start()` 未注册、`handleUsbAttached` 直接返回，全部 37 个 JVM 用例仍绿——AC-0004 的「自动」这一半只有直接调用的等价替代，没有对触发源的有效验证。
- 问题（伴生可观测缺陷）：`usb_peripheral_watcher.kt:26` 只按 action 匹配、忽略 `EXTRA_DEVICE`，`handleUsbDetached` 无条件 `detachWiredControl`。有线会话进行中拔掉任一无关 USB 设备（U 盘、集线器、另一台 CDC 设备）会关掉有线链路并触发 BLE 回退，随后还要等重新 ATTACHED 才能恢复。该行为无任何用例覆盖，正是本条覆盖缺口的直接后果。
- 建议：用 Robolectric 注册并发送 `UsbManager.ACTION_USB_DEVICE_ATTACHED` / `DETACHED`（或注入 `WiredEndpointSource` 走 `handleUsbAttached`）覆盖一次完整自动接管与自动回退；补「无关 USB 设备拔出不得关闭有线会话」用例（当前会红，需先按 `EXTRA_DEVICE` 过滤）。

### t0149_test_f0002 - 固件探针未覆盖 CDC 通道 `in_mode` 执行与路径拒绝，blueprint 却声称已覆盖

- 严重度：minor
- 锚点：AC-0001「`in_mode usb_abs` 执行」
- 位置：`tests/unit/firmware_sketch_probe.cpp:531`（`usb_cdc_session_and_framing`）、`tests/unit/test_firmware_sketch.py:255`；文档声明 `docs/blueprint/testing.md:17`
- 问题：新增探针只发裸 `4 tap 100 200`，未在 CDC 通道上发 `in_mode usb_abs ...`，也没有路径不匹配的 `err pointer path changed` 用例；而本轮改写的 `docs/blueprint/testing.md:17` 写「`tests/unit/test_firmware_sketch.py` 增补 USB CDC 会话生命周期（…、`in_mode usb_abs` 点击、…）」。测试内容与文档声明不一致。判定为 minor 而非 blocking：`UsbCdcControl` 复用同一 `GattControlSession` + `runCommand`，`in_mode` 机制已由既有 `tcp_in_mode_guard` 场景（`firmware_sketch_probe.cpp:193`）覆盖，属跨通道继承覆盖，不是假绿。
- 建议：在 `usb_cdc_session_and_framing` 补 `5 in_mode usb_abs tap …` 与 `6 in_mode ble_rel click`（期望 `err pointer path changed`）两行断言；或把 blueprint 该句收窄为实际覆盖范围。

### t0149_test_f0003 - BLE 回退被测试接缝整体替换，回退决策分支与「无残留按压」断言缺位

- 严重度：minor
- 锚点：AC-0004「拔掉 USB 后…自动回退重连既有 BLE 外设，期间无残留按压」
- 位置：`src/app/src/test/java/com/aiou/agent/agent/UsbCdcDualModeHostTest.kt:114`、`:149`；被替换的实现 `src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:146`、`:446`
- 问题：两个用例都设置 `bleRestoreOverride`，`restoreBleAfterWired` 在 `:449` 命中 override 后直接 `return`，`checkHasBondedPeripheral` → `connectPeripheral` 与「USB 已断开，未发现已绑定的蓝牙外设」分支永不执行；断言只有「override 被调用 1 次 + token 正确」。用例名 `… restores bluetooth without a stale press` 与 `failed wired handshake restores the previous bluetooth session` 超出实际断言：没有任何一处断言按压被释放（例如回退前先发 `reset`），也没有验证 BLE 会话真的重建。已调查并排除按危险模式定级：替换点是 BluetoothManager 系统边界，且「拔线立即 releaseAll」已由固件探针 `held_unplug=0` 真实验证，非 mock 被测逻辑；但名称与断言不一致、回退决策分支零覆盖成立。
- 建议：把用例名收窄到实际断言；补一条不设 override 的用例，断言无绑定记录时 `activeControlTransport()==NONE` 且 `lastError` 为「未发现已绑定的蓝牙外设」，以覆盖决策分支。

### t0149_test_f0004 - 假端点违反 `UsbSerialEndpoint.read` 的阻塞契约，读线程忙等

- 严重度：minor
- 锚点：行为缺陷（测试基础设施保真度）
- 位置：`src/app/src/test/java/com/aiou/agent/bridge/fake_usb_firmware_endpoint.kt:60`；契约 `src/app/src/main/java/com/aiou/agent/bridge/usb_cdc_transport.kt:24`
- 问题：契约写「Blocks up to [timeoutMs]; returns bytes read, or -1 on timeout」，假端点在无数据时立即 `return -1`，而 `UsbCdcTransport.readLoop` 对 `count <= 0` 直接 `continue`，于是读线程在整段用例期间 100% 空转。后果：假端点掩盖真实端点「读满超时才返回 -1」的时序，任何把轮询写成忙等、或漏掉 `readPollTimeoutMs` 传递的回归都不会被测出。同一假端点的 `write` 恒返回 `bytes.size`，`USB 写入不完整` 分支（`usb_cdc_transport.kt:108`）也无覆盖。
- 建议：假端点在无数据时按 `timeoutMs` 阻塞（`wait/notify` 或带睡眠的轮询到超时）后返回 -1；补一个 `write` 返回短计数触发 `HidLinkException` 的用例。

## 结论

- 改测方向复核：无。既有测试文件只有新增（`HidProtocolTest` +1 例、`BleHidClientTest` +1 例），`git diff` 中测试侧唯一删除行是 `tests/unit/firmware_stubs/Arduino.h` 里 `SerialStub::print/println` 改为经 `writeText` 同时写 `output_` 与 `firmware_test::serial_output`，行为等价且新增了接收侧建模；全仓无测试读取 `serial_output`，无断言删改、无 `.skip`/`@Ignore`/`# type: ignore` 新增、无注释掉断言。
- 本轮新发现：4 条（1 important + 3 minor）。
- 未进表的提示：`UsbCdcDeviceFilter.layout`（VID 12346、COMM/DATA 配对、批量端点选择）是纯逻辑，可用 Robolectric 构造 `UsbDevice` 覆盖，现为零测试；`usb_cdc_detach_releases_and_deauths` 打印了 `adv=` 但 Python 侧未断言（`test_firmware_sketch.py:305`）；拔线释放只验证指针按压，consumer/滚轮释放未断言；AC-0002 只验证「主人已绑定」时恢复广播，配对窗未开/窗口计时分支未覆盖；`pending[slotKey]` 同号并发会覆盖前一个等待者（`usb_cdc_transport.kt:79`），无并发同号用例。以上均为可扩展覆盖，不阻断。
- 总体判断：测试可信度高——固件探针驱动真实 `hid_bridge.ino` 的 `serviceUsbControl`/`handleUsbLine`，假端点只替换 `UsbSerialEndpoint` 系统边界，断言落在实写字节、回复行、HID 报告与异常上，无恒真断言、无假绿；但 AC-0004 的插拔事件源零覆盖并伴生可复现的误断链风险，打勾不成立；AC-0005 仍为未勾选。
- 系统性 follow-up：无（建议在本 task 内补测，不另立 task）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`test_usb_cdc_*` 五用例复跑通过：分包/粘包重组、600 字节超长回 `7 err line too long` 且后续 `8 ok`、`reset` 在滑动等待循环内应答且末帧 tip-up（`held=0`）、拔线 `held_unplug=0` 且重新 attach 后 `err auth`。
- AC-0002：TICK-VALID，re_verified。`adv_ble_only=1 / adv_wired=0 / adv_unplug=1`，经 `ble_hid.h` 的 `advertisingSuppressed_` 与 BLE stub 真实 `startAdvertising/stopAdvertising` 状态迁移，非断言 stub 常量。
- AC-0003：TICK-VALID，re_verified。`UsbCdcTransportTest` 7 例覆盖握手、`status`、`PointerExecutor` tap/swipe（含「不得下发 ble_mode」）、超长零写入、超时清空等待者、拔线单次回调、`writeEmergency` 越过在途手势；`UsbCdcDualModeHostTest` 覆盖无蓝牙下的有线接管与 `USB_ABS` 点击。
- AC-0004：TICK-VOID，re_verified。切换状态机与「无并发双写」有测试，但「插入/拔掉自动触发」的事件源（`UsbPeripheralWatcher`/`handleUsbAttached`/`handleUsbDetached`）零覆盖，且 DETACHED 未按设备过滤（见 f0001）。
- AC-0005：TICK-VOID，trust_prior。`[deploy]` 仍为 `- [ ]`，只能依赖 `progress.md` 记录的真板 CDC 实测与待办的 OTG 换线动作。

coverage = 3 / 5

verdict: FAIL

## Round 2 (2026-12-10T04:26:19+08:00)

- round：2
- reviewed_at：2026-12-10T04:26:19+08:00
- diff_anchor：`671ead5abbf4bc17ac4cee50bec452a90cf639d7`

reviewed_scope: f875d9a4d9075bfc

## 复跑结果（只读）

- `pytest tests/unit -q` → 454 passed，0 failed，0 skipped，0 error，270.66s。
- `:app:testDebugUnitTest --tests *.UsbCdcTransportTest --tests *.UsbCdcDualModeHostTest --tests *.UsbPeripheralWatcherTest --tests *.HidProtocolTest --tests *.BleHidClientTest` → BUILD SUCCESSFUL；XML 汇总 51 tests / 0 failures / 0 errors / 0 skipped（UsbCdcTransportTest 13、UsbCdcDualModeHostTest 10、UsbPeripheralWatcherTest 2、HidProtocolTest 9、BleHidClientTest 17）。
- 追加 `*.BleHogpReadinessAndReconnectTest`（本轮改过断言）→ 14 tests / 0 failures / 0 errors / 0 skipped。
- `git status --short` 全为已暂存改动，无 unstaged / untracked；`git diff --diff-filter=D` 无删除文件；指纹 `f875d9a4d9075bfc` 与 `task.py` 重算一致，工作区已冻结。

## 前轮 finding 复核（以 diff 与代码为准）

- t0149_test_f0001：**修不彻底，仍存在（important）**。真实缺陷侧已修：`src/app/src/main/java/com/aiou/agent/service/usb_peripheral_watcher.kt:31-36` 读 `EXTRA_DEVICE` 并映射 key；`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:341-356` 按 Espressif VID 过滤；`:364-370` 只在 `deviceKey.deviceId` 匹配时断链，null 保持会话。新增覆盖：`src/app/src/test/java/com/aiou/agent/service/UsbPeripheralWatcherTest.kt:53-87`（注册、两 action 分流、无关 action 忽略、`stop()` 注销）与主测的无关/空 key/匹配断链三例。但「广播 → 自动接管/自动回退」仍无有效断言：`UsbCdcDualModeHostTest.kt:125-144` 在 `:133` 先调 `ensureUsbWatcher`（内部 `:329` 已用同一假端点源排队一次冷启动对账），`sendUsbBroadcast` 在 `:135` 才发生；单线程 `reconnectExecutor`（`standalone_agent_host.kt:135-137`）保证冷启动任务先跑完并已置 `wiredSession`，随后 `handleUsbAttached` 在 `:345` 直接 return。因此该用例的 `waitUntilWired()` 由冷启动对账满足，即使 `onDeviceAttached` 回调写成空、action 串写错也全绿。同类问题在 `:172-184`：DETACHED 广播缺 `EXTRA_DEVICE` 时断言「会话保留」，该断言同样在「回调根本没接上」时成立。全仓没有任何一次由真实 DETACHED 广播驱动的断链与 BLE 回退。详见本轮 f0005。
- t0149_test_f0002：**已消除**。`tests/unit/firmware_sketch_probe.cpp:551-565` 现发 `5 in_mode usb_abs tap 300 400` 与 `6 in_mode ble_rel click`；`tests/unit/test_firmware_sketch.py:260-274` 断言 `replies[4:] == ["4 ok","5 ok","6 err pointer path changed"]`，且 HID 报告 id 序列 `[10,10,10,10]` 与 tip-down/up 首字节 `0x01/0x00` 逐帧对齐。拒绝串由生产 `src/firmware/hid_bridge/hid_bridge.ino:523` 产生，非测试常量。
- t0149_test_f0003：**已消除**。`UsbCdcDualModeHostTest.kt:199-212` 不设 override、`bondedPeripheralChecker = { false }`，断言 `closed`、`transport == NONE`、`lastError == "USB 已断开，未发现已绑定的蓝牙外设"`、`activeClient/activePointer` 为 null；`:214-232` 设 `{ true }`，断言落到 `connectPeripheral` 内失败分支的 `"请先在系统蓝牙中配对 AI Fei Bluetooth HID 并确保外设上电"`（该串只在 `standalone_agent_host.kt:579` 产生），证明确实进入绑定分支而非空跑。两个用例名与断言一致。残余：回退时 `closeWiredLocked`（`:456-463`）声称靠 `resetOnReconnect` 让 BLE 回退先发 `reset`，主机侧仍无断言，见「未进表的提示」。
- t0149_test_f0004：**已消除（附残余观察，记 f0007）**。`src/app/src/test/java/com/aiou/agent/bridge/fake_usb_firmware_endpoint.kt:85-106` 在无数据时按 `timeoutMs` `wait/notify` 到超时或 `close()` 才返回 -1，符合 `usb_cdc_transport.kt:24` 契约；`UsbCdcTransportTest.kt:100-112` 实测 `elapsedMs >= 100`（超时 120ms）并能捕获假端点退化；`:114-132` 用 `writeBytesLimit = 3` 触发生产 `usb_cdc_transport.kt:121-124` 的 `USB 写入不完整` 分支，同时断言 `DISCONNECTED` 与 `onDisconnected` 单次回调。但该超时用例只验证假端点自身，没有任何用例断言生产 `readLoop` 真的把 `readPollTimeoutMs` 传给端点，残余见 f0007。

## Findings

### t0149_test_f0005 - 广播驱动的自动接管/回退仍不可验证：接管用例被冷启动对账先行满足，DETACHED 从未真正驱动断链

- 严重度：important
- 锚点：AC-0004「已连 BLE 会话期间插入已授权 USB 外设自动切至 `usb_cdc`…拔掉 USB 后清理有线传输并自动回退重连既有 BLE 外设」
- 位置：`src/app/src/test/java/com/aiou/agent/agent/UsbCdcDualModeHostTest.kt:125-144`（`:133` 的 `ensureUsbWatcher` 与 `:135` 的广播、`:137` 的 `waitUntilWired`）、`:172-184`；生产 `src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:315-330`、`:341-356`（`:345` 早退）、`:364-370`
- 问题：`ensureUsbWatcher()` 在 `:329` 无条件排队一次 `scheduleWiredReconcile(attached=true, deviceKey=null)`，而测试在 `:131-133` 已先装好 `FakeEndpointSource`，该任务在 `reconnectExecutor`（单线程，`:135-137`）里排在 ATTACHED 广播之前；`handleUsbAttached` 在 `:345` 见到已连会话直接 return。于是 `:137` 的断言由冷启动对账满足，ATTACHED 广播至多是一次空转。失败场景：把 `ensureUsbWatcher` 里 `onDeviceAttached = { key -> scheduleWiredReconcile(...) }` 改成 `{}`、或把注册的 action 串写错，`:125-144` 仍全绿。`:172-184` 的 null-DETACHED 用例同理：回调没接上时「会话保留」这一断言也成立，因此该用例不能区分「按 key 过滤正确」与「事件根本没送达」。全仓不存在一条由真实 `ACTION_USB_DEVICE_DETACHED` 广播触发、断言 `usb.closed` + 回退到 BLE 的用例；`matching usb detach …` 两例（`:199-232`）是直接调 `handleUsbDetached`，绕开接收器与回调接线。
- 建议：拆开冷启动与广播两条路径——先 `ensureUsbWatcher`（不装端点源，冷启动 acquire 落空），再 `installTestWiredEndpointSource` 并发送 ATTACHED，断言 `acquireCalls == 1` 与 `hello tok`；或让假源首次 acquire 返回 null、第二次返回端点，以区分两次 reconcile。DETACHED 侧用同样的手法（先经广播接管、再发 DETACHED 并携带按设备构造的 key）断言 `usb.closed`、`transport == NONE`、回退钩子被调；若 `UsbDevice` 无法构造，可注入 `UsbPeripheralWatcher` 的 callback 后再走 host，或给 host 加一个 `internal` 的可注入 watcher 工厂，使「回调 → reconcile」这段接线可观测。

### t0149_test_f0006 - `EXTRA_DEVICE` → key 提取分支零覆盖；`UsbPeripheralKey` 在生产里恒为 null 的路径才是被测的那条

- 严重度：minor
- 锚点：AC-0004（拔线按设备过滤）；本轮 f0001 修复的核心分支缺测试
- 位置：`src/app/src/main/java/com/aiou/agent/service/usb_peripheral_watcher.kt:31-36`；`src/app/src/main/java/com/aiou/agent/bridge/usb_serial_endpoint.kt:35-36`；`src/app/src/test/java/com/aiou/agent/service/UsbPeripheralWatcherTest.kt:48-68`
- 问题：测试发送的 Intent 从不带 `EXTRA_DEVICE`，`UsbPeripheralBroadcast.deviceKey` 永远走 `?: return null` 分支，`toPeripheralKey()` 从未被执行；`UsbCdcDualModeHostTest` 的 key 全是手工构造的 `UsbPeripheralKey`。失败场景：把 `UsbManager.EXTRA_DEVICE` 误写成 `"device"` 或把 `UsbDevice.vendorId` 误接成 `productId`，本轮复跑的 65 条 JVM 用例仍绿，真机上每次拔出都退化为 null（保留会话），只剩 `isAttached()` 自检兜底。严重度 minor：`AndroidUsbSerialEndpoint.isAttached()` 的移除检测有独立覆盖（见 f0007 证据），会话不会永久搁死。
- 建议：把三元组映射抽成可直接单测的纯函数（入参 `deviceId/vendorId/productId`），或对 `toPeripheralKey` 用 Robolectric 反射构造最小 `UsbDevice`；至少断言一次非 null key 经广播进入 `handleUsbDetached` 并触发断链。

### t0149_test_f0007 - 「阻塞读」用例只测假端点自身，生产把读超时传成 0 时全绿且读线程自旋

- 严重度：minor
- 锚点：行为缺陷（测试基础设施保真度），本轮 f0004 的残余
- 位置：`src/app/src/test/java/com/aiou/agent/bridge/UsbCdcTransportTest.kt:100-112`；生产 `src/app/src/main/java/com/aiou/agent/bridge/usb_cdc_transport.kt:128-163`（`:132-134` 传 `readPollTimeoutMs`，`:148` 的 `elapsedMs * 2L < readPollTimeoutMs`）
- 问题：`fake endpoint read blocks until the timeout instead of spinning` 直接调 `endpoint.read`，没有 `UsbCdcTransport` 参与；全仓没有断言 `readLoop` 传入的 `timeoutMs` 等于 `readPollTimeoutMs`。失败场景：把 `UsbCdcTransport` 的 `readPollTimeoutMs` 默认值改成 0（或 `readLoop` 传 0）——假端点因 `remaining <= 0` 立即返回 -1，而 `:148` 的 `0 < 0` 为假，`instantEmptyReads` 不累加、`finish()` 永不触发，读线程 100% 自旋；本轮复跑的 65 条 JVM 用例（51 + 14）仍全绿。属于阈值/时序掩盖的邻近风险，但需改动默认值才会发生，故 minor。
- 建议：加一个记录型 `UsbSerialEndpoint`，断言 `read` 收到的 `timeoutMs == 期望值` 且无回复期间调用次数有界（例如 300ms 内 ≤ 4 次）；或在 `readLoop` 对 `readPollTimeoutMs <= 0` 做显式拒绝并测之。

## 结论

- 前轮 finding 复核：f0001 修不彻底（真实缺陷已修、触发器端到端断言仍无效，见 f0005）；f0002 已消除；f0003 已消除；f0004 已消除（残余记 f0007）。
- 改测方向复核：无迁就实现的改测。`tests/unit/test_firmware_dual_mode.py` 五处 `id=` 由空值改为 `1`/`2`，由本轮固件真实改动支撑（`src/firmware/hid_bridge/control_session.h:52-56/82/91/106` 记录请求号，`hid_bridge.ino:580-583` 仅 USB 通道回拼），且 BLE 通道仍回裸 `err auth`（`hid_bridge.ino:985-986`，`tests/unit/test_firmware_sketch.py:229` 的 `ctrl|err auth == 6` 复跑通过），属契约收紧而非放宽；`BleHogpReadinessAndReconnectTest` 给旧快照补 `transport = BLE_GATT` 并新增 `transport == NONE` 断言，同为加强。除 `tests/unit/firmware_stubs/Arduino.h` 将 `SerialStub::print/println` 改经 `writeText` 同时写 `output_` 与 `serial_output`（行为等价，且新增 `testOutput()` 接收侧建模）外，无删除既有断言、无 `.skip`/`@Ignore`/`# type: ignore`/注释掉断言。
- 本轮新发现：3 条（1 important + 2 minor）。
- 未进表的提示：`UsbCdcDeviceFilter.layout/candidate` 仍零测试（`usb_serial_endpoint.kt:50-72`，多设备时 `deviceList.values.firstOrNull` 取哪台取决于 HashMap 顺序）；AC-0001 只测 600 字节拒绝，恰好 512 字节接受的边界未断言；AC-0002 的「配对窗未开/窗口计时」分支未覆盖（仅主人记录分支有 `adv_unplug=1`）；回退时 `resetOnReconnect` 先发 `reset` 的「无残留按压」主机侧无断言（固件 `held_unplug=0` 仍是主要证据）；`read()` 抛异常 → `finish()` 路径无用例（只测 `isAttached()` 型移除）；`usb_cdc_detach_releases_and_deauths` 只断言指针按压，功能键/滚轮释放未断言；「无并发双写」仅由 `ble.writes.size` 不变间接体现，未构造同时向 BLE 写入的真实竞争场景。
- 总体判断：固件侧与传输层覆盖可信（探针驱动真实 `hid_bridge.ino`，断言落在实发字节、HID 报告与链路状态上）；但 AC-0004 的「自动」事件链仍无可失败断言，前轮 important 未实质消除，判 FAIL。
- 系统性 follow-up：无（同前轮，建议在本 task 内补测）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`python3 -m pytest tests/unit -q` 454 passed；`usb_cdc_session_and_framing` 断言 `1 err auth / ok hello / 2 ok / 3 ok(usb_cdc,usb_abs) / 4 ok / 5 ok / 6 err pointer path changed` 与四帧 tip-down/up 报告，`usb_cdc_overlong_rejected` 断言 `7 err line too long` 后 `8 ok` 且无 HID 报告，`usb_cdc_reset_interrupts_gesture` 在滑动等待循环内回 `2 ok` 且末帧 tip-up，`usb_cdc_detach_releases_and_deauths` 断言 `held_wired=1 / held_unplug=0` 与重新挂载后 `2 err auth`（`held` 取自生产 `testPointerHeld() → mouse.pressed()`）。
- AC-0002：TICK-VALID，re_verified。`usb_cdc_adv_silence_and_restore` 断言 `adv_ble_only=1 / adv_wired=0 / adv_unplug=1`；状态源为生产 `src/firmware/hid_bridge/ble_hid.h:252-301` 的 `advertisingSuppressed_` 只截断 `advAllowed`，不触碰 `PairingWindow` 与握手看门狗。
- AC-0003：TICK-VALID，re_verified。`UsbCdcTransportTest` 13 例复跑通过：握手、`status`（`usb_cdc`/`usb_abs`/`hidReady`）、`PointerExecutor` tap/swipe 且无 `ble_mode`、分包/粘包各归其等待者、超长零写入、超时清空等待者并抛 `HidLinkException`、拔线单次回调、短写抛 `USB 写入不完整`、设备移除自检断链、瞬时空读判定死亡、`writeEmergency` 越过在途手势、id 标记拒绝投递、`resetAuth` 后自动重新 `hello` 并重试。
- AC-0004：TICK-VOID，re_verified。状态机、设备过滤、null/无关 key 保留、匹配 key 断链与两条回退分支均有断言，但「广播驱动的自动接管」被冷启动对账先行满足、「广播驱动的自动回退」完全缺失，回调接线在测试中不可观测（f0005）。
- AC-0005：TICK-VOID，trust_prior。`[deploy]` 仍为 `- [ ]`，只能依赖 `progress.md` 的真板 CDC `hello/status/tap/reset` 记录与待办的 OTG 换线动作；本轮 Round 1 返工镜像尚未重刷，无法独立复验。

coverage = 4 / 5

verdict: FAIL

## Round 3 (2026-12-10T05:28:41+08:00)

- round：3
- reviewed_at：2026-12-10T05:28:41+08:00
- diff_anchor：`671ead5abbf4bc17ac4cee50bec452a90cf639d7`

reviewed_scope: 76fb287d97790260

## 复跑结果（只读）

- `pytest tests/unit -q` → 458 passed，0 failed，0 skipped，0 error，176.55s。
- `:app:testDebugUnitTest --tests *.OpenApiServerTest --tests *.UsbCdcTransportTest --tests *.UsbCdcDualModeHostTest --tests *.UsbPeripheralWatcherTest` → BUILD SUCCESSFUL；XML 汇总 63 tests / 0 failures / 0 errors / 0 skipped（OpenApiServerTest 30、UsbCdcTransportTest 16、UsbCdcDualModeHostTest 14、UsbPeripheralWatcherTest 3）。
- `git status --short` 全为已暂存改动，无 unstaged / untracked；`git diff --diff-filter=D` 无删除文件；指纹 `76fb287d97790260` 与脚本重算一致。

## 前轮 finding 复核（以 diff 与代码为准）

- t0149_test_f0005：**已消除**。`src/app/src/test/java/com/aiou/agent/agent/UsbCdcDualModeHostTest.kt:182-214` 先以 `source.available=false` 让冷启动对账 `acquire` 落空并断言 `ControlTransport.NONE`，再置 `available=true`、清零 `acquireCalls`、发真实 `ACTION_USB_DEVICE_ATTACHED`，断言 `acquireCalls == 1`、`waitUntilWired()` 与 `hello tok`——冷启动不再能满足断言，回调写成空即红。`:216-241` 用真实 `ACTION_USB_DEVICE_DETACHED` + `EXTRA_DEVICE` 驱动断链，断言 `usb.closed`、`restoreCalls == 1`、`transport == NONE`、`activeClient() == null`；`:243-259` 另一设备 key 保留会话、`:261-277` 无关 action 无动作。广播触发链已可失败断言。
- t0149_test_f0006：**已消除**。`src/app/src/test/java/com/aiou/agent/service/UsbPeripheralWatcherTest.kt:110-141` 反射构造真实 `UsbDevice` 填入 `EXTRA_DEVICE`，断言 `attached.single() == UsbPeripheralKey(deviceId=device.deviceId, vendorId=12346, productId=4001)`；`toPeripheralKey()` 非空路径被执行，vendor/product 互换即红。
- t0149_test_f0007：**已消除**。`src/app/src/test/java/com/aiou/agent/bridge/UsbCdcTransportTest.kt:291-318` 记录型端点断言 `timeouts.toSet() == setOf(137)`，直接验证 `readLoop` 把配置的 `readPollTimeoutMs` 传给端点，防回归到 0 自旋。

## Findings

### t0149_test_f0008 - CDC `wake_set` 成功回复走延迟通道，host 侧只覆盖「无语音」分支，kUsbCdc 回写与拔线丢弃仅真机验证

- 严重度：minor
- 锚点：行为覆盖缺口（Round 3 真机缺陷①修复），不锚定契约区 AC——AC-0001~0004 均未列 `wake_list`/`wake_set`
- 位置：`tests/unit/firmware_sketch_probe.cpp:596-603`、`tests/unit/test_firmware_sketch.py:313-324`、`tests/unit/firmware_wake_probe.cpp:79-95`；生产 `src/firmware/hid_bridge/hid_bridge.ino:625-640`（`#if ENABLE_VOICE` 内的 `requestWakeChange(..., WakeReplyChannel::kUsbCdc)`）、`:884-910`（`replyToWakeChange` 按通道回写）
- 问题：`firmware_sketch_probe` 固定以 `ENABLE_VOICE=0` 编译（`test_firmware_sketch.py:47`），`handleUsbLine` 的 `wake_set` 成功分支整段不参与编译，host 上只能断言 `1/2 err voice unavailable`；成功语义由 `firmware_wake_probe.cpp` 直接调用真实 `wake_commands.h`（`wakeCatalogReply`/`planWakeSwitch`，成功 catalog + 未知词/无语音/在途切换全分支）覆盖，而「音频任务异步切词后由 `replyToWakeChange()` 写回同一 CDC 端口」及「拔线/挂起丢弃待回包」在 host 侧无用例，仅由真机转录 `evidence/round3_mac_serial_wake_swipe.txt`（`2 wake_set haixiaoou -> 2 ok`）证明。判定：implementer 在 `progress.md` 明确区分了「探针覆盖无语音分支」「wake_probe 覆盖共享头成功分支」，**未**声称语音版 sketch 探针覆盖，属诚实的覆盖故事，不是假绿。定 minor 而非 blocking：无 AC 锚定，且成功路径有真机证据，不构成「测了假行为」。
- 建议：在 `voice_prod`（`ENABLE_VOICE=1`）变体下加一条经 USB CDC 发 `wake_set` 的用例，断言延迟帧 `2 ok` 落回 CDC 端口；再补「音频任务回复前拔线」用例断言待回包被丢弃、无残留写入。

### t0149_test_f0009 - 两处 host harness 复制头文件清单重复且无一致性守卫，新增 include 会再次以九连报错形式暴露

- 严重度：minor
- 锚点：行为缺陷（测试基础设施可维护性）
- 位置：`tests/unit/test_firmware_ble_touch.py:94-111`、`tests/unit/test_hid_session_firmware.py:28-48`
- 问题：两处 harness 把 `hid_bridge.ino` 复制进临时目录后，需显式 `copyfile` 其全部 `#include` 头；本轮 `usb_cdc.h`/`wake_commands.h`/`wake_selection.h` 正是补齐这两张清单才编译通过。判定为合法修复而非掩盖真实构建问题：真实 Arduino 构建按整目录解析 include，只有这两处 host harness 用固定清单；缺失头会触发 `assert result.returncode == 0, result.stderr` 的编译失败（响亮失败，不会被当成绿），因此不会静默产生假绿。残留风险是两张清单与 `hid_bridge.ino` 的 include 列表没有任何守卫/注释，下一次新增头文件会再次以「9 个未定义符号」形式暴露，排查成本高且易被误当测试 bug。
- 建议：抽一个共享 helper 维护单一清单，或按 `ENABLE_VOICE` 变体复制目录内所需头（排除可选语音/`secrets`），并在清单处加注释说明必须随 `hid_bridge.ino` 的 include 同步。

## 结论

- 前轮 finding 复核：f0005 已消除（广播路径现由真实 action + `EXTRA_DEVICE` 驱动且可失败）；f0006 已消除（非空 key 映射有断言）；f0007 已消除（`readLoop` 超时传递有断言）。Round 1 的 f0001~f0004 已在 Round 2 结清。
- 改测方向复核：无迁就实现的改测。两处既有断言变更均属契约收紧/加强：`tests/unit/test_firmware_protocol.py:177` 拒绝样本 `2001`→`5001` 由 `protocol.h:28` 将 `kSwipeMsMax` 抬到 5000 支撑（并新增 `5000` 接受样本与 `static_assert` 锁定与 `kHoldMsMax` 一致），非放宽；`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:450-462` 由 `assertEquals(8, atomicCalls)` 改为 `9` 是新增「2500 接受 + 原样下发」「5001 回 400」两条请求后的计数推进，属加强。全 diff 无删除测试文件、无删/反转 expect、无 `.skip`/`@Ignore`/`# type: ignore`、无注释掉断言。
- 本轮新发现：2 条（2 minor）。
- 未进表的提示：AC-0005 的 OTG 证据（`evidence/round3_c2c_otg.txt`、`round3_c2c_otg_bt_off.txt`）采集于 Round 3 固件修复之前（转录内仍含 `wake_catalog_error: err unknown command`），修复后的最终镜像只经 Mac serial 复核、未在手机 OTG 上重跑；因修复只触及 CDC wake 与 swipe 上限、不改复合枚举/点击/滑动，增量风险低，建议 t0153 复测最终镜像。AC-0001 「恰好 512 字节接受」边界仍只测 600 字节拒绝。BLE 回退「先发 `reset` 无残留按压」在主机侧仍无断言（固件 `held_unplug=0` 为主要证据）。`UsbCdcDeviceFilter.layout/candidate` 仍零测试。`matching detach broadcast…` 用 `Thread.sleep(300)` 等待，属可接受的时序等待。
- 总体判断：Round 2 的 important 已实质消除，Round 3 真机缺陷修复的 host/真机覆盖故事诚实且足以支撑；剩余仅 2 条 minor，可 PASS。
- 系统性 follow-up：无（f0008/f0009 建议在本 task 内补，不另立 task）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`pytest tests/unit -q` 458 passed；`usb_cdc_session_and_framing` 断言 `1 err auth / ok hello / 2 ok / 3 ok(usb_cdc,usb_abs) / 4 ok / 5 ok / 6 err pointer path changed` 与四帧 tip-down/up 报告，`usb_cdc_overlong_rejected` 断言 `7 err line too long` 后 `8 ok` 且无报告，`usb_cdc_reset_interrupts_gesture` 断言滑动中 `1 err gesture interrupted` 且末帧 tip-up、`held=0`，`usb_cdc_detach_releases_and_deauths` 断言 `held_wired=1/held_unplug=0` 与重挂后 `2 err auth`。
- AC-0002：TICK-VALID，re_verified。`usb_cdc_adv_silence_and_restore` 断言 `adv_ble_only=1 / adv_wired=0 / adv_unplug=1`，状态取自 BLE stub 的生产 `startAdvertising/stopAdvertising` 路径。
- AC-0003：TICK-VALID，re_verified。`UsbCdcTransportTest` 16 例 + `UsbCdcDualModeHostTest` 14 例复跑 0 失败：握手、`status`、`PointerExecutor` tap/swipe 且无 `ble_mode`、分包/粘包、超长零写入、超时抛 `HidLinkException`、拔线单次回调、短写失败、`isAttached` 断链、`readPollTimeoutMs=137` 传递、`writeEmergency` 越过在途手势、id 拒绝、`resetAuth` 重鉴权重试。
- AC-0004：TICK-VALID，re_verified。真实 `ACTION_USB_DEVICE_ATTACHED`（冷启动先落空）→ `acquireCalls==1` 且接管、后续指针写只走 USB；真实 `ACTION_USB_DEVICE_DETACHED` + `EXTRA_DEVICE` → `usb.closed`、回退钩子 1 次、`transport==NONE`；非匹配设备/无关 action 保留会话，均 `pytest`/gradle 复跑通过。
- AC-0005：TICK-VALID，trust_prior。依赖 `evidence/round3_c2c_otg.txt`、`round3_c2c_otg_bt_off.txt`：`bluetooth_on` 1→0 下 `/v1/peripheral` 报 `transport=usb_cdc`、`mode=usb_abs`、`hid_ready=true`，真实点击（首页→列表页）与滑动（launcher→`NotificationShade`）生效；BLE 回退分支由用户在 `task.md` 明确豁免并以 `UsbCdcDualModeHostTest` 拔线拆链+回退单测替代、真机留 t0153，属已批准的部署态替代验证。

coverage = 4 / 5

verdict: PASS

## Round 4 (2026-12-10T05:56:00+08:00)

- round：4
- reviewed_at：2026-12-10T05:56:00+08:00
- diff_anchor：`671ead5abbf4bc17ac4cee50bec452a90cf639d7`

reviewed_scope: 1c6f88a58ed133c9

## 复跑结果（只读）

- `pytest tests/unit/test_firmware_ble_touch.py tests/unit/test_hid_session_firmware.py tests/unit/test_firmware_sketch.py -q` → 134 passed，0 failed，0 skipped，161.73s（test_firmware_ble_touch 29、test_hid_session_firmware 87、test_firmware_sketch 18；较 Round 1 同三文件 132 例 +2，即本轮前新增的 `usb_cdc_wake_commands` 与 `usb_cdc_hello_during_gesture` 各 1 例）。
- `pytest tests/unit/test_firmware_sketch.py -q` → 18 passed，2.81s。
- `:app:testDebugUnitTest --tests *.UsbCdcTransportTest --tests *.UsbCdcDualModeHostTest --tests *.UsbPeripheralWatcherTest --tests *.HidProtocolTest --tests *.BleHidClientTest` → BUILD SUCCESSFUL；XML 汇总 59 tests / 0 failures / 0 errors / 0 skipped（UsbCdcTransportTest 16、UsbCdcDualModeHostTest 14、UsbPeripheralWatcherTest 3、HidProtocolTest 9、BleHidClientTest 17）。
- `git status --porcelain` 全部为已暂存改动，0 unstaged / 0 untracked；`git diff --diff-filter=D` 无删除文件；`task.py review-status` 重算指纹 `1c6f88a58ed133c9` 与脚本当前值一致。
- 红绿独立复验（不改工作区，在临时目录复制 `hid_bridge.ino` 后变异）：把 `handleUsbControlDuringGesture()` 的 `releaseRequired` 分支改回修复前的「先 `continue`」，重编译同一探针后 `usb_cdc_hello_during_gesture` 输出 `usbreply=ok hello / usbreply=1 err gesture interrupted`（第二条 `ok hello` 消失），`test_firmware_sketch.py:311` 的整表相等断言必红；未变异副本输出 `ok hello / ok hello / 1 err gesture interrupted`，与断言一致。

## 前轮 finding 复核（以 diff 与代码为准）

- t0149_test_f0009：**已消除**。`tests/unit/firmware_harness.py:25-38` 以 `hid_bridge.ino` 为根，按 `^\s*#\s*include\s+"..."` 递归展开本目录头文件，`found` 集合兼作环终止，`secrets.h` 由 `_GENERATED` 排除（各 harness 仍自写 `#define HID_TOKEN`），`FIRMWARE_DIR` 外的 include 与非文件项被跳过；`:44` 逐个 `copyfile`。实测闭包 19 个头（`abs_mouse.h` … `wake_selection.h`），是 Round 3 两份硬编码清单的严格超集（多出 `usb_cdc.h`、`wake_commands.h`、`mic_probe.h`、`voice_service.h`、`voice_session.h`、`wake_selection.h`）。两处清单已删：`tests/unit/test_firmware_ble_touch.py:98`、`tests/unit/test_hid_session_firmware.py:32` 均改调 `copy_firmware_sketch(directory)`，`assert result.returncode == 0, result.stderr` 保留；`hid_session/session_cases.cpp:2` 仍 `#include "hid_bridge.ino"`，`voice_prod` 变体（`-DENABLE_VOICE=1`）同样编译通过，134 例全绿。缺失头的失败路径实测：在影子固件目录给 `routing.h` 加一行不存在的 `#include "ghost_header.h"` 后，helper 静默跳过该头（不抛错），编译阶段以 `fatal error: ghost_header.h: No such file or directory` 失败并被上面那条 assert 记为红——结论仍「响亮失败、不会假绿」，但失败点在编译而非 helper（见「未进表的提示」）。
- t0149_test_f0012：**已消除**。`tests/unit/firmware_sketch_probe.cpp:577-589` 新增 `usb_cdc_hello_during_gesture`：先 `hello` 鉴权，再同包投递 `1 swipe 100 200 9000 10000 1200` + 重复 `hello <token>`，手势等待循环内消化；`tests/unit/test_firmware_sketch.py:306-313` 断言整表 `["ok hello","ok hello","1 err gesture interrupted"]`、`held == 0`、末帧首字节 `0x00`。驱动的是生产 `src/firmware/hid_bridge/hid_bridge.ino:649-687`（`handleUsbControlDuringGesture`）与 `:1120` 附近的 HID 等待循环，`held` 取自 `testPointerHeld() → DualMouse::pressed()`（`dual_hid.h:48`，聚合三后端真实按压位），非 mock。上述变异复验证明该用例对修复前行为必红，红绿成立。
- t0149_test_f0011：**已消除（数值与措辞一致），但引入新的蓝牙态过claim，记 f0010**。`evidence/round3_c2c_getevent.txt` 存在且自洽：201 条 `EV_ABS ABS_MT_POSITION_Y`（第 7 行抬头文案另计 1 次，单独 grep 事件行恰 201）、`ABS_Y` 同 201 条、首值 `0x5999`=22937、末值 `0x2666`=9830、单调递减、事件时钟 35058.924422→35059.322234s（399.8ms≈400ms）、`BTN_TOUCH DOWN`（:17）/`UP`（:621）夹持、`ABS_MT_TRACKING_ID ffffffff` 收尾；端点换算与生产 `src/app/src/main/java/com/aiou/agent/bridge/hid_protocol.kt:29`（`normalized*32767/1000`）逐位吻合，`dy` 只有 −65/−66 两值、间隔 ~2ms 正是固件 `SWIPE_REPORT_FLOOR_MS=2` 的插值轨迹特征。`task.md:34` 与 `progress.md:74` 已改为 getevent 只引用该新文件、下拉滑动只以焦点 `launcher→NotificationShade` 为证，并明示两者非同一手势，无「用上滑充当BT关闭期滑动」的表述。
- t0149_test_f0008：**同意撤回**。该条为无 AC 锚定的覆盖扩展（AC-0001~0004 均未列 `wake_list`/`wake_set`）：`firmware_sketch_probe` 固定 `ENABLE_VOICE=0`（`test_firmware_sketch.py:46`），`wake_set` 成功分支本就不进该镜像；共享头成功/拒绝分支由 `firmware_wake_probe.cpp` 直接覆盖；延迟回写确有真机转录 `evidence/round3_mac_serial_wake_swipe.txt`（`2 wake_set haixiaoou -> 2 ok`）与 `round3_review_mac_serial_hello_gesture.txt`（`1 wake_list -> 1 ok {...13 套}`）。撤回理由里「需另建一套 `ENABLE_VOICE=1` sketch 探针变体」与实际不符——`tests/unit/test_hid_session_firmware.py:60-66` 已有 `voice_prod` 参数在 `ENABLE_VOICE=1` 下编译 `hid_bridge.ino`（第 89 例复跑通过），补一条 CDC `wake_set` 用例的成本被高估；但撤回本身（minor、无 AC 锚定、有真机替代证据）仍成立，不改判。

## Findings

### t0149_test_f0010 - getevent 证据抬头把「蓝牙已关」前 100 秒的用例标成关闭期采集，与同批转录时间线矛盾

- 严重度：minor
- 锚点：AC-0005 证据链表述准确性（`[deploy]` 项，trust_prior 依赖该组文件）；不构成 AC 证据缺口——BT 关闭侧的点击/下拉由 `round3_c2c_otg_bt_off.txt` 独立支撑
- 位置：`docs/tasks/t0149_usb_cdc_dual_mode_transport/evidence/round3_c2c_getevent.txt:3`（`（同一 C-to-C 直连、系统蓝牙关闭期）`）与 `:2`（`time: 2026-12-10T04:55:43+0800`）；旁证 `evidence/round3_c2c_otg_bt_off.txt:2-3`（`time: 2026-12-10T04:57:22+0800`、`bluetooth_on(before): 1 -> (after svc disable): 0`）、`evidence/round3_c2c_otg.txt:2`（`04:56:23`）；引用处 `task.md:34`、`progress.md:74`
- 问题：该笔上滑发生在 `04:55:43`，比第一份 C-to-C 转录（`04:56:23`）早 40s、比 `svc bluetooth disable` 记录的 `before=1 → 0`（`04:57:22`）早 99s；`progress.md:74` 也只在 `04:56–04:58` 段记 `bluetooth_on 1→0`，取证后才 `svc bluetooth enable`，全程无更早的「关→开」记录。因此该滑动的采集时刻系统蓝牙仍为开启状态，抬头「系统蓝牙关闭期」与同批证据自相矛盾。失败场景：审计者按抬头把它当作「蓝牙关闭下仍有真实滑动」的第二份证据引用时，实际拿到的是蓝牙开启期的轨迹；而 `task.md:34` 把它嵌在「蓝牙关闭……后仍保持 transport=usb_cdc」这一句之后，也读成同一时段。轨迹数值本身无问题（201 帧、端点换算、400ms 已复验）。
- 建议：把 `:3` 改为实际状态（如「同一 C-to-C 直连期、蓝牙关闭前采集，仅作轨迹原始证据」），或在采集脚本里同时落 `dumpsys bluetooth_manager | grep bluetooth_on`；`task.md:34` 把该句移到 BT 关闭叙述之外，避免被读成关闭期证据。

## 结论

- 前轮 finding 复核：f0008 同意撤回（理由中「需另建 voice 变体」一句与既有 `voice_prod` 不符，但撤回结论成立）；f0009 已消除；f0011 已消除并以 f0010 记录新引入的蓝牙态过claim；f0012 已消除（红绿经变异复验）。
- 改测方向复核：无迁就实现的改测。本轮测试侧改动只有「新增 1 例 + 删除两份重复头文件清单」，无既有断言被改写；全 diff 唯一被删断言仍是 Round 3 已判定的 `open_api_server_test.kt` `atomicCalls` 8→9（伴随两条新请求，属加强）。无删除测试文件、无 `.skip`/`@Ignore`/`# type: ignore`/注释掉断言、无 `if (cond) assert` 条件弱化。
- 本轮新发现：1 条（1 minor）。
- 未进表的提示：① `firmware_harness._local_include_closure` 对不存在的 include 是静默跳过（`firmware_harness.py:34`），与其 docstring「fails here with its name」不符，实际失败点是编译器的 `No such file or directory` 加 `assert result.returncode == 0`；建议把 docstring 改为「缺失头在编译阶段以头名报错」，或让 helper 直接 raise。② 该闭包只从 `hid_bridge.ino` 推导，若某个探针 TU 引入 sketch 未包含的头会退回编译失败；当前 `dual_mode_probe.cpp` 只含 `control_session.h`/`routing.h`，仍可解析。③ `test_firmware_ble_touch.py` 本身不编译 sketch（只编 `dual_mode_probe.cpp`），「仍编译真实 sketch」这一条只对 `test_hid_session_firmware.py`（`session_cases.cpp:2`）成立，属既有设计。④ f0008 若后续要补，`voice_prod` 变体已具备条件，只需在 `session_cases.cpp` 加一条 CDC `wake_set` 用例。⑤ AC-0005 的 BT 关闭侧证据仍采集于 Round 3 固件修复前（`round3_c2c_otg_bt_off.txt` 内含 `wake_catalog_error`），最终镜像的手机 OTG 复测仍归 t0153。
- 总体判断：Round 3 的 2 条 minor 中 f0009/f0011/f0012 已实质修复且红绿可复现，f0008 撤回可接受；本轮仅新增 1 条证据措辞 minor，AC-0001~0005 打勾均有真实支撑，可 PASS。
- 系统性 follow-up：无（真机 BLE 回退与最终镜像复测已由 `t0153_usb_cdc_otg_device_verify` 承接）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`pytest tests/unit/test_firmware_sketch.py -q` 18 passed；`usb_cdc_session_and_framing` 断言 `1 err auth / ok hello / 2 ok / 3 ok(usb_cdc,usb_abs) / 4 ok / 5 ok / 6 err path changed` 与四帧 tip-down/up，`usb_cdc_overlong_rejected` 断言 `7 err line too long` 后 `8 ok` 且零报告，`usb_cdc_reset_interrupts_gesture` 断言滑动中 `1 err gesture interrupted` 且末帧 tip-up、`held=0`，`usb_cdc_detach_releases_and_deauths` 断言 `held_wired=1/held_unplug=0` 与重挂后 `2 err auth`；本轮新增手势内 `hello` 用例复跑通过且经变异证明可红。
- AC-0002：TICK-VALID，re_verified。`usb_cdc_adv_silence_and_restore` 仍在同一 18 例批次内通过，断言 `adv_ble_only=1 / adv_wired=0 / adv_unplug=1`，状态取自生产 `ble_hid.h` 的 `advertisingSuppressed_` 与 BLE stub 的 `startAdvertising/stopAdvertising`。
- AC-0003：TICK-VALID，re_verified。`:app:testDebugUnitTest` 五类复跑 59 tests / 0 失败：`UsbCdcTransportTest` 16 例覆盖握手、`status`、`PointerExecutor` tap/swipe 无 `ble_mode`、分包/粘包、超长零写入、超时抛 `HidLinkException`、拔线单次回调、短写失败、`isAttached` 断链、`readPollTimeoutMs=137` 传递、`writeEmergency` 越在途手势、id 拒绝投递、`resetAuth` 重试。
- AC-0004：TICK-VALID，re_verified。同批次 `UsbCdcDualModeHostTest` 14 例 + `UsbPeripheralWatcherTest` 3 例 0 失败：真实 `ACTION_USB_DEVICE_ATTACHED`（冷启动先落空）→ `acquireCalls==1` 且接管、后续指针只走 USB；真实 `ACTION_USB_DEVICE_DETACHED`+`EXTRA_DEVICE` → `usb.closed`、回退 1 次、`transport==NONE`；非匹配设备/无关 action 保留会话；反射构造 `UsbDevice` 验证 `EXTRA_DEVICE→UsbPeripheralKey` 映射。
- AC-0005：TICK-VALID，trust_prior。`[deploy]` 依赖 `evidence/round3_c2c_otg.txt`、`round3_c2c_otg_bt_off.txt`（`bluetooth_on` 1→0 后 `/v1/peripheral` 仍 `transport=usb_cdc`、`mode=usb_abs`、`hid_ready=true`，点击 首页→列表页、下拉 launcher→`NotificationShade` 生效）与 `round3_c2c_getevent.txt`（本轮独立复算 201 帧/端点/400ms/`BTN_TOUCH UP` 与生产换算一致，蓝牙态归属见 f0010）；BLE 回退分支经 `task.md:35` 用户明确豁免、以拔线拆链+回退单测替代，真机补证留 `t0153`。

coverage = 4 / 5

verdict: PASS

## Round 5 (2026-12-10T06:00:57+08:00)

- round：5
- reviewed_at：2026-12-10T06:00:57+08:00
- diff_anchor：`671ead5abbf4bc17ac4cee50bec452a90cf639d7`

reviewed_scope: 0399f0d3477c538d

## 复跑结果（只读）

- `pytest tests/unit/test_firmware_sketch.py -q` → 18 passed，0 failed，0 skipped，10.17s（AC-0001/AC-0002 探针场景所在批次，用例数与 Round 4 一致）。
- `:app:testDebugUnitTest --rerun --tests *.UsbCdcTransportTest --tests *.UsbCdcDualModeHostTest --tests *.UsbPeripheralWatcherTest --tests *.HidProtocolTest --tests *.BleHidClientTest` → BUILD SUCCESSFUL；XML 汇总 59 tests / 0 failures / 0 errors / 0 skipped（UsbCdcTransportTest 16、UsbCdcDualModeHostTest 14、UsbPeripheralWatcherTest 3、HidProtocolTest 9、BleHidClientTest 17）。`--rerun` 强制与 Round 4 后一致的执行，非 FROM-CACHE 复用。
- `git status --porcelain` 53 条全部为已暂存改动，0 unstaged / 0 untracked；`git diff --diff-filter=D 671ead5abbf4bc17ac4cee50bec452a90cf639d7` 无删除文件。
- 指纹：用 `repo_task.monitoring.review_scope_fingerprint('671ead5abbf4bc17ac4cee50bec452a90cf639d7', 'docs/tasks/t0149_usb_cdc_dual_mode_transport', repo_root=<worktree>)` 对冻结 worktree 重算得 `0399f0d3477c538d`，与实施方派审注入值一致；`task.py review-status` 现报 `review_scope=stale` 只是本报告最后一轮尚未落该值，重算值即上值。
- 测试/源码未变核对：`src/**`、`tests/**` 最新 mtime 为 05:32–05:33（早于 Round 4 复核时点 05:56），本轮唯一晚于 Round 4 的业务文件是 `evidence/round3_c2c_getevent.txt`（05:56:30，即本次抬头修复），另 `progress.md`（05:56:33）与 `review_*.md` 属指纹排除的流程文件。指纹由 `1c6f88a58ed133c9` → `0399f0d3477c538d` 的变化可被这条 in-scope 证据文件内容变更完全解释，与「仅证据/进度文本」的声明相符。

## 前轮 finding 复核（以 diff 与代码为准）

- t0149_test_f0010：**已消除**。`docs/tasks/t0149_usb_cdc_dual_mode_transport/evidence/round3_c2c_getevent.txt:3` 已改为「同一 C-to-C 直连期，系统蓝牙此时仍开启，早于 04:57:22 的 `svc bluetooth disable`」，与同文件 `:2` 的 `04:55:43`、`evidence/round3_c2c_otg.txt:2` 的 `04:56:23`、`evidence/round3_c2c_otg_bt_off.txt:2-3` 的 `04:57:22` + `bluetooth_on(before): 1 -> (after svc disable): 0` 形成单向时间线，不再把开启期笔误写成关闭期。数值逐项复核无新矛盾：`:5` 称 201 条 `ABS_MT_POSITION_Y`，按 `[ts] EV_ABS ABS_MT_POSITION_Y` 行实计 201（`ABS_Y` 亦 201）；`:6` 首 `0x5999`=22937 归一化 700.0、末 `0x2666`=9830 归一化 300.0，全程单调递减；`:7` 的 400ms 以 `BTN_TOUCH DOWN`（35058.924422）起、`BTN_TOUCH UP`（35059.324238）止为 399.8ms，与位置末帧 35059.322234 并存不冲突（末帧位置时刻早于 UP 释放时刻）；`:4` 的设备名、`/dev/input/event9`、`TOUCH | TOUCH_MT | EXTERNAL` 与 `evidence/round3_c2c_otg.txt:9-11` 的 `dumpsys input` 逐项一致；`:8-9` 明示它与 `swipe(500,30)->(500,700)` 顶部下拉方向相反、非同一次手势，与 `evidence/round3_c2c_otg_bt_off.txt:13-15` 完全吻合。引用侧同口径：`task.md:34`、`progress.md:75` 均标其独立用例/04:55:43/不属于下拉，`progress.md:136` 已落 f0010 处置行。

## 结论

- 前轮 finding 复核（Round 5）：f0010 已消除——抬头蓝牙态与三份 round3 证据的时间线自洽，轨迹数值未变且逐项复算一致。
- 改测方向复核：无。本轮 delta 不含测试与源码改动（`src/**`、`tests/**` mtime 均早于 Round 4 复核），不存在「迁就实现」的改测。
- 本轮新发现：0 条。
- 未进表的提示：① `task.md:34` 的取证窗口写作 `04:56–05:20`、`progress.md:75` 写作 `04:56–04:58`，而 getevent 用例在 `04:55:43`；因两处都用「另有一笔独立的上滑用例」把它排除在 OTG 取证窗口之外，且 getevent 的 `/dev/input/event9` 外部触摸节点本身证明当次由 USB HID 注入，不构成新矛盾，仅记录以免后续被读成窗口内证据。② 蓝牙关闭侧（点击 首页→列表页、下拉 launcher→`NotificationShade`）仍采集于 Round 3 固件修复之前，最终镜像的手机 OTG 复测由 `t0153_usb_cdc_otg_device_verify` 承接。
- 总体判断：本轮为证据措辞修复的闭环复核，测试与源码零变化、复跑结果与 Round 4 完全一致，AC-0001~AC-0005 打勾均有真实支撑，无新增 finding，可 PASS。
- 系统性 follow-up：无（真机 BLE 回退与最终镜像复测已由 `t0153_usb_cdc_otg_device_verify` 承接）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`pytest tests/unit/test_firmware_sketch.py -q` 18 passed；`usb_cdc_session_and_framing` 断言 `1 err auth / ok hello / 2 ok / 3 ok(usb_cdc,usb_abs) / 4 ok / 5 ok / 6 err pointer path changed` 与四帧 tip-down/up，`usb_cdc_overlong_rejected` 断言 `7 err line too long` 后 `8 ok` 且零 HID 报告，`usb_cdc_reset_interrupts_gesture` 断言滑动中 `1 err gesture interrupted`、末帧 tip-up、`held=0`，`usb_cdc_detach_releases_and_deauths` 断言 `held_wired=1/held_unplug=0` 与重挂后 `2 err auth`。
- AC-0002：TICK-VALID，re_verified。同批次 `usb_cdc_adv_silence_and_restore` 通过，断言 `adv_ble_only=1 / adv_wired=0 / adv_unplug=1`，状态取自生产 `src/firmware/hid_bridge/ble_hid.h` 的 `advertisingSuppressed_` 与 BLE stub 的 `startAdvertising/stopAdvertising` 真实迁移。
- AC-0003：TICK-VALID，re_verified。`:app:testDebugUnitTest --rerun` 59 tests / 0 失败：`UsbCdcTransportTest` 16 例覆盖握手、`status`（`usb_cdc`/`usb_abs`/`hidReady`）、`PointerExecutor` tap/swipe 且无 `ble_mode`、分包/粘包归属、超长零写入、超时抛 `HidLinkException` 并清空等待者、拔线单次回调、短写失败、`isAttached` 断链、`readPollTimeoutMs` 透传、`writeEmergency` 越过在途手势、id 拒绝投递、`resetAuth` 重鉴权重试。
- AC-0004：TICK-VALID，re_verified。同批次 `UsbCdcDualModeHostTest` 14 例 + `UsbPeripheralWatcherTest` 3 例 0 失败：真实 `ACTION_USB_DEVICE_ATTACHED`（冷启动先落空并断言 `NONE`）→ `acquireCalls==1` 且接管、后续指针只走 USB；真实 `ACTION_USB_DEVICE_DETACHED` + `EXTRA_DEVICE` → `usb.closed`、回退钩子 1 次、`transport==NONE`、`activeClient()==null`；非匹配设备/无关 action 保留会话；反射构造 `UsbDevice` 验证 `EXTRA_DEVICE → UsbPeripheralKey` 映射。
- AC-0005：TICK-VALID，trust_prior。`[deploy]` 项依赖 `evidence/round3_c2c_otg.txt`、`evidence/round3_c2c_otg_bt_off.txt`（`bluetooth_on` 1→0 后 `/v1/peripheral` 仍 `transport=usb_cdc`、`mode=usb_abs`、`hid_ready=true`，点击 首页→列表页与下拉 launcher→`NotificationShade` 生效）及 `evidence/round3_c2c_getevent.txt`（201 帧/22937→9830/400ms/`BTN_TOUCH UP` 本轮独立复算一致，蓝牙态归属已由 f0010 修复声明为开启期）；BLE 回退分支经 `task.md:35` 用户豁免、以拔线拆链+BLE 回退单测替代，真机补证留 `t0153`。

coverage = 4 / 5

verdict: PASS

## Round 6 (2026-12-10T06:16:08+08:00)

- round：6
- reviewed_at：2026-12-10T06:16:08+08:00
- diff_anchor：`671ead5abbf4bc17ac4cee50bec452a90cf639d7`

reviewed_scope: 438807bcd17bd485

## 复跑结果（只读）

- `pytest tests/unit/test_firmware_sketch.py -q` → 18 passed，0 failed，0 skipped，2.71s（AC-0001/AC-0002 探针批次，用例数与 Round 5 一致）。
- `JAVA_HOME=/opt/homebrew/opt/openjdk@17/... ./src/gradlew -p src :app:testDebugUnitTest --rerun --tests '*.UsbCdcTransportTest' --tests '*.UsbCdcDualModeHostTest' --tests '*.UsbPeripheralWatcherTest' --tests '*.HidProtocolTest' --tests '*.BleHidClientTest'` → BUILD SUCCESSFUL；XML 汇总 59 tests / 0 failures / 0 errors / 0 skipped（UsbCdcTransportTest 16、UsbCdcDualModeHostTest 14、UsbPeripheralWatcherTest 3、HidProtocolTest 9、BleHidClientTest 17），与 Round 5 逐类一致。
- `git status --porcelain` 53 条全部为已暂存改动（21 A / 32 M），0 unstaged / 0 untracked；`git diff --cached --diff-filter=D` 相对锚点无删除文件。
- 指纹：以 `repo_task.monitoring.review_scope_fingerprint('671ead5abbf4bc17ac4cee50bec452a90cf639d7', 'docs/tasks/t0149_usb_cdc_dual_mode_transport', repo_root=<worktree>)` 重算得 `438807bcd17bd485`，与本轮报告 `reviewed_scope` 及派审注入值一致；写报告前 `task.py review-status` 报 `review_scope=stale` 仅因最后一轮尚未落该值。

## 测试/源码未变核对

- `find src tests -newermt '2026-12-10 05:40' -not -path '*/build/*' -not -path '*/.gradle/*'` 只命中 `src/app/src/main/assets/firmware/firmware.bin` 与 `manifest.json`（05:43:13，早于 Round 5 复核时点 06:00），`tests/**` 最新源文件为 05:33 的 pytest 缓存；`src/**` 其余源文件全部 ≤ 05:33。Round 5 之后唯一变更的交付文件是 `task.md`（06:12:57）与 `progress.md`（06:12:57），另 `review_code.md` / `.scratch/` 提示词为本轮派审流程文件。
- 结论：本轮 delta 与「纯文档修正」声明相符，`src/**`、`tests/**` 在 Round 5 之后零改动，故 Round 5 的危险模式扫描结论原样沿用（无 `.skip`/`.only`/`@Ignore`/`# type: ignore`/注释掉断言/条件跳过弱化；唯一被删断言仍是 Round 3 已判定的 `open_api_server_test.kt` `atomicCalls` 8→9，属伴随两条新请求的加强）。

## 文档修正核对

- (a) AC-0005 子项缩进 2→4 空格：`task.md:34-36` 现为 4 空格缩进，与派审注入的契约区文本逐字一致；`task.md:29-33` 五条 AC 仍为 `- [x]`，AC 正文与 Round 5 引用逐字相同，未借规范化改动 AC 语义或勾选状态。
- (b) `INPUT_PROP_DIRECT` 括注已从 `task.md:34` 与 `progress.md:77` 删除（两文件 grep `INPUT_PROP_DIRECT` 均 0 命中；残留命中仅在 `review_code.md`、`docs/blueprint/*`、t0055/d0003 等范围外文件）。轨迹数值声明未变。
- (b) 的替代括注未成立：两处现写「`dumpsys input` 归类 `TOUCH | TOUCH_MT | EXTERNAL`（Sources 含 `TOUCHSCREEN`）」，但 `evidence/` 下 6 份转录对 `Sources`（含小写 `source`）0 命中、对 `TOUCHSCREEN` 0 命中；`evidence/round3_c2c_otg.txt:9` 只有 `Classes: TOUCH | TOUCH_MT | EXTERNAL`，`:10-12` 为 `Path`/`Enabled`/`Descriptor`。即被删的证据缺失属性由另一个同样不在证据里的属性顶替，见 f0013。

## 前轮 finding 复核（以 diff 与代码为准）

- t0149_test_f0010（minor，Round 4）：**仍已消除**。`evidence/round3_c2c_getevent.txt:3` 仍为「系统蓝牙此时仍开启，早于 04:57:22 的 `svc bluetooth disable`」，`task.md:34` / `progress.md:77` 均标该笔为「另有一笔独立的上滑用例」且不属于下拉滑动，与 `round3_c2c_otg_bt_off.txt:2-3`（04:57:22、`bluetooth_on 1 -> 0`）单向时间线自洽；本轮修正未回退该结论。
- Round 5 本轮新增 0 条，无遗留未处置 finding。

## Findings

### t0149_test_f0013 - 证据缺属性修复用另一个证据未记录的属性顶替（`INPUT_PROP_DIRECT` → `Sources 含 TOUCHSCREEN`）

- 严重度：minor
- 锚点：AC-0005 证据链表述准确性（`[deploy]` 项，`trust_prior` 依赖 `evidence/` 组文件）；不构成 AC 证据缺口——AC-0005 要求的 `status` 读取与蓝牙关闭后的真实点击/滑动由 `evidence/round3_c2c_otg_bt_off.txt:6-15` 独立支撑，触控归类另有 `round3_c2c_getevent.txt` 的 `ABS_MT_POSITION_Y`/`BTN_TOUCH` 行为转录
- 位置：`docs/tasks/t0149_usb_cdc_dual_mode_transport/task.md:34`、`docs/tasks/t0149_usb_cdc_dual_mode_transport/progress.md:77`
- 问题：两处均写「`dumpsys input` 归类 `TOUCH | TOUCH_MT | EXTERNAL`（Sources 含 `TOUCHSCREEN`）」。实际证据 `evidence/round3_c2c_otg.txt:7-12` 只转录到 `Classes`/`Path`/`Enabled`/`Descriptor` 四项，无 `Sources` 行；对 6 份 evidence 文件做 `grep -rni "source\|touchscreen"` 为 0 命中。本次修正把 code review Round 5「未进表的提示」中点名的 `INPUT_PROP_DIRECT` 删除，却换成同样未采集的 `Sources` 字段，同一处「引用了不存在的 dump 行」问题未真正关闭。失败场景：审计者按括注去 evidence 找 `Sources` 行核对 `TOUCHSCREEN` 时无从落地，只能自行推断；若后续有人据此认为证据已含 source 级归属，会高估证据强度。
- 建议：三选一——① 重采 `dumpsys input` 并落 `Sources: TOUCHSCREEN` 行；② 删掉括注，只保留证据实有的 `Classes: TOUCH | TOUCH_MT | EXTERNAL`；③ 改写成推断标注，如「`Classes` 含 `TOUCH`（Android 由 `SOURCE_TOUCHSCREEN` 推导）」，与转录用词区分。

## 结论

- 前轮 finding 复核（Round 6）：Round 5 无新增 finding，唯一历史 minor f0010 仍为已消除；本轮无 blocker 遗留。
- 改测方向复核：无。本轮 delta 不含测试与源码改动（`src/**`、`tests/**` mtime 均 ≤ 05:43，早于 Round 5 复核），不存在「迁就实现」的改测；doc 侧见 f0013 的「换属性顶替」同类模式。
- 本轮新发现：1 条（1 minor）。
- 未进表的提示：① `task.md:34` 取证窗口 `04:56–05:20` 与 `progress.md:77` 的 `04:56–04:58` 仍不一致（Round 5 已记录，两处均把 04:55:43 的 getevent 用例排除在窗口外，不构成新矛盾）。② `review_code.md:268` 的 AC-0005 行仍写 `INPUT_PROP_DIRECT`，属 Round 5 code review 已出结论的历史文本，不在本轮 test 轴处置范围。③ 蓝牙关闭侧的点击/下拉与「Sources」归属仍采集于 Round 3 固件修复前（`round3_c2c_otg_bt_off.txt` 含 `wake_catalog_error`），最终镜像手机 OTG 复测由 `t0153_usb_cdc_otg_device_verify` 承接。
- 总体判断：测试与源码自 Round 5 起零变化、两套用例复跑结果逐项一致，AC-0001~AC-0004 打勾仍由真实探针/JVM 用例支撑；仅剩 1 条证据措辞 minor（f0013），无 critical/important，可 PASS。
- 系统性 follow-up：无（真机 BLE 回退与最终镜像复测已由 `t0153_usb_cdc_otg_device_verify` 承接）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`pytest tests/unit/test_firmware_sketch.py -q` 本轮 18 passed；`usb_cdc_session_and_framing` 断言 `1 err auth / ok hello / 2 ok / 3 ok(usb_cdc,usb_abs) / 4 ok / 5 ok / 6 err pointer path changed` 与四帧 tip-down/up，`usb_cdc_overlong_rejected` 断言 `7 err line too long` 后 `8 ok` 且零 HID 报告，`usb_cdc_reset_interrupts_gesture` 断言滑动中 `1 err gesture interrupted`、末帧 tip-up、`held=0`，`usb_cdc_detach_releases_and_deauths` 断言 `held_wired=1/held_unplug=0` 与重挂后 `2 err auth`。
- AC-0002：TICK-VALID，re_verified。同批次 `usb_cdc_adv_silence_and_restore` 通过，断言 `adv_ble_only=1 / adv_wired=0 / adv_unplug=1`，状态取自生产 `src/firmware/hid_bridge/ble_hid.h` 的 `advertisingSuppressed_` 与 BLE stub 的 `startAdvertising/stopAdvertising` 真实迁移。
- AC-0003：TICK-VALID，re_verified。`:app:testDebugUnitTest --rerun` 本轮 59 tests / 0 失败：`UsbCdcTransportTest` 16 例覆盖握手、`status`（`usb_cdc`/`usb_abs`/`hidReady`）、`PointerExecutor` tap/swipe 且无 `ble_mode`、分包/粘包归属、超长零写入、超时抛 `HidLinkException` 并清空等待者、拔线单次回调、短写失败、`isAttached` 断链、`readPollTimeoutMs` 透传、`writeEmergency` 越过在途手势、id 拒绝投递、`resetAuth` 重鉴权重试。
- AC-0004：TICK-VALID，re_verified。同批次 `UsbCdcDualModeHostTest` 14 例 + `UsbPeripheralWatcherTest` 3 例 0 失败：真实 `ACTION_USB_DEVICE_ATTACHED`（冷启动先落空并断言 `NONE`）→ `acquireCalls==1` 且接管、后续指针只走 USB；真实 `ACTION_USB_DEVICE_DETACHED` + `EXTRA_DEVICE` → `usb.closed`、回退钩子 1 次、`transport==NONE`、`activeClient()==null`；非匹配设备/无关 action 保留会话；反射构造 `UsbDevice` 验证 `EXTRA_DEVICE → UsbPeripheralKey` 映射。
- AC-0005：TICK-VALID，trust_prior。`[deploy]` 项依赖 `evidence/round3_c2c_otg.txt`、`evidence/round3_c2c_otg_bt_off.txt`（`bluetooth_on` 1→0 后 `/v1/peripheral` 仍 `transport=usb_cdc`、`mode=usb_abs`、`hid_ready=true`，点击 首页→列表页与下拉 launcher→`NotificationShade` 生效）及 `evidence/round3_c2c_getevent.txt`（201 帧/22937→9830/400ms/`BTN_TOUCH UP`，蓝牙态归属为开启期）；证据中无 `Sources`/`INPUT_PROP_DIRECT` 行，相关括注见 f0013；BLE 回退分支经 `task.md:35` 用户豁免、以拔线拆链+BLE 回退单测替代，真机补证留 `t0153`。

coverage = 4 / 5

verdict: PASS

### Round 6 finalization (2026-12-10T06:19:54+0800)

- f0013 处置核对（机械闭环，不重审）：`task.md:34` 与 `progress.md:77` 的「Sources 含 `TOUCHSCREEN`」括注已删除，两处只剩 `dumpsys input` 归类 `TOUCH | TOUCH_MT | EXTERNAL`（`evidence/round3_c2c_otg.txt:9` 实有该行）。`Sources 含` 在 `task.md` 0 命中、`progress.md` 仅 `141-142` 处置表转述；`INPUT_PROP_DIRECT` 在 `task.md` 0 命中、`progress.md` 仅 `141` 处置表转述。`progress.md:141-142` 已落 test/code 两条 f0013 处置行。
- delta 性质：仅 `task.md`（06:17:49）、`progress.md`（06:18:26）与 `review_code.md`（06:18:01）变更，`src/**`、`tests/**` 自 Round 6 复核后零改动，AC 结论与 verdict 沿用 Round 6。

reviewed_scope: 6c1399db87f3d884

verdict: PASS
