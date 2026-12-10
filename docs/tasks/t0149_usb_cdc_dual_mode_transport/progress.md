---
tid: "t0149"
slug: "usb_cdc_dual_mode_transport"
title: "USB CDC 有线控制通道与蓝牙双模自动接管热切换"
kind: "entry"
created_at: "2026-12-10T00:46:37+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0149_usb_cdc_dual_mode_transport"
worktree: ""
review_level: "full"
review_limit: "6"
verify_limit: "6"
diff_anchor: "671ead5abbf4bc17ac4cee50bec452a90cf639d7"
spec_source_sha: "7f4aad826040f00fa6d517f6314f3ca6425731cf"
depends_on: "t0144"
conflicts_with: ""
note: "budget: review_limit: 5->6, verify_limit: 5->6; md_format 规范化 task.md 嵌套列表缩进（2→4 空格，Markdown 规范与 finish 门禁要求）导致 review 指纹失效，语义未变，用户批准追加第 6 轮复核"
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

### 2026-12-10 设计与决策

- 固件：新增纯头 `usb_cdc.h`（`UsbCdcControl`）承载附着状态、`LineAccumulator` 与复用 `GattControlSession`（`timeout_ms=0`、`link_authorized=true`，线缆即信任边界），因此 `hello` 免口令/口令兼容、512 字节行上限、编号解析与 `in_mode` 路径保护与 GATT/TCP 完全同源。`hid_bridge.ino` 新增 `serviceUsbControl()`（每轮最多 96 字节，避免拖慢 HID）、`handleUsbLine()`（复用 `runCommand`，OTA 指令仍只允许 BLE）与 `handleUsbControlDuringGesture()`（`reset`/重鉴权立即 `releaseAll()` 并回 `ok`，其余命令回 `err gesture busy` 不执行），并接入既有 `handleControlDuringGesture()`，所以 USB 点击/滑动/长按可被急停打断。
- 固件广播闸门：`BleHid::setAdvertisingSuppressed()` 只停广播射频，`wantAdv`（配对窗/主人准入与握手看门狗）保持原语义，避免有线态误踢陌生连接；USB 挂载且（CDC 会话已鉴权或活动路径 `usb_abs`）即静默，拔出/挂起立即 `detach()`+`releaseAll()`，下一轮按 `PairingWindow` 与主人记录恢复广播。
- 固件诊断输出改走 UART0（`Serial0`），CDC 端口只承载 `<id> ok|err` 协议回复，避免日志插行污染；`status` 新增 `transport`（`usb_cdc`/`ble_gatt`/`none`）并纳入 BLE 状态推送变更条件。
- Android：新增 `UsbSerialEndpoint` bulk 接缝、`UsbCdcTransport`（单读线程按 `\n` 重组分包/粘包、按请求号分派、8s 有界回复超时、`writeEmergency` 只串行化裸 bulk 写以在等待手势回复时插入 `reset`、`finish()` 唤醒全部等待者并只回调一次）与 `AndroidUsbSerialEndpoint`（claim CDC Comm/Data 后发 `SET_LINE_CODING` 115200 8N1 + `SET_CONTROL_LINE_STATE(DTR|RTS)`）。
- Android 热切：`StandaloneAgentHost.ensureUsbWatcher` 动态注册 `USB_DEVICE_ATTACHED/DETACHED`（`UsbPeripheralWatcher`），已授权 CDC 设备免蓝牙权限/配对直接接管：先关 BLE 会话再建有線会话，握手失败恢复原 BLE；拔线关闭有线传输、清空指针/文字栈并按主人绑定回退 `BleBridgeSession`。`connectPeripheral` 在有线态直接返回当前快照，杜绝并行 GATT 双写。
- Android 状态：`HidStatus.transport` / `PeripheralStatusSnapshot.transport` / `/v1/peripheral.transport` 贯通；`transport` 按可选严格字段解析（旧固件缺省为 null，由宿主按实际链路补齐），非法取值拒绝。
- 空口令固件：`BleHidClient` 在 token 为空时发送裸 `hello`（与 t0144 空令牌语义一致，USB/BLE 通用）。

### 2026-12-10 验证证据

- 真板 CDC 协议实测（Mac 直连 `/dev/cu.usbmodem84C7BB5B12482`，pyserial 置 DTR+RTS）：`hello -> ok hello`；`1 status -> 1 ok {"mode":"usb_abs","transport":"usb_cdc","usb":"ok",...}`；`2 in_mode usb_abs tap 500 500 -> 2 ok`；`3 reset -> 3 ok`。结论与端口前置条件抽为 `d0011`。
- 刷写：`verify-backup` 通过（16 MiB、分区表/`nvs_compatible=true`）后 `1200 bps` 触摸重启切到 `/dev/cu.usbmodem2101`，`firmware_flash.py flash --mode preserve-nvs` 成功；板子重新枚举回 `usbmodem84C7BB5B12482`，CDC 无日志噪声。
- 固件构建：默认 16MB `build/unified`（1,241,312 B app）与 `--generic-4m` `build/unified_4m`（785,104 B app）均通过。
- APK：`:app:assembleDebug` 通过，`adb -s 192.168.31.78:38643 install -r` 覆盖安装成功（未卸载，保留应用数据）。

### 2026-12-10 未竟项

- AC-0005 真机 OTG 证据需要主 agent 协调换线：把板子 USB 从 Mac 拔下，经 OTG（或 PD+OTG 一分二）接手机，手机保持蓝牙关闭，授权 USB 权限后读取 `/v1/peripheral`（`mode=usb_abs`、`transport=usb_cdc`）并完成一次真实点击与滑动；再拔线打开蓝牙验证 BLE 回退。
- 板子已随 Round 2 部署重刷默认 16MB 镜像（`preserve-nvs`），USB 拒绝回复已带请求号；真机 OTG 场景仍需换线后验证。

### 2026-12-10 Round 1 返工决策

- USB 插拔事件源：`UsbPeripheralWatcher` 读取 `EXTRA_DEVICE` 转成 `UsbPeripheralKey` 交给宿主；`WiredEndpointSource` 返回端点与设备键，`attachWiredControl` 记录会话设备键，`handleUsbDetached` 只在与当前会话 `deviceId` 一致时断链，缺失设备信息按未知处理并保持链路（设备真的消失由传输层探活兜底）。
- 冷启动对账：`ensureUsbWatcher` 注册接收器后无条件发起一次 attach 对账；`AndroidWiredEndpointSource` 重新枚举已插入设备，因此 Activity 由 `USB_DEVICE_ATTACHED` 拉起、服务重绑、进程重启都能接管，无需再单独转发唤醒 Intent 的设备 extra。
- 回复编号：固件 `GattControlSession::feed` 在入口提取数字请求号，鉴权/超时/超长/语法拒绝都回带 `request_id`，USB 侧统一按 `<id> reply` 输出（BLE 仍发不带号的原文，保持既有单等待者语义）；客户端 `exchange` 把带号或裸 `err auth` 都识别为会话失效并静默重来 `hello` 后重试一次。
- 急停写入：`UsbCdcTransport.writeEmergency` 只做串行裸 bulk 写、不注册等待者，`BleHidClient.emergencyStop` 不再走 `exchange`；与 KDoc「绕过命令等待」一致。
- 链路自检：`UsbSerialEndpoint` 增 `isAttached()` 探活。读返回 -1 既可能是正常空闲超时，也可能是设备消失，故仅在探活失败或「瞬时返回空读」连续 5 次（每次递增 50ms 退避）时 `finish()` 断链，避免误断空闲链路与无界自旋。
- 状态一致性：`disconnectedPeripheralSnapshot` 统一置 `transport = NONE`，删除有线两处重复 copy，BLE 断链与有线断链同语义。

### 2026-12-10 Round 1 测试同步说明

- `tests/unit/test_firmware_dual_mode.py` 的拒绝快照断言随协议契约变更更新：`id=` 由空改为请求号（`1`/`2`），并非把旧预期改成当前输出——旧断言编码的是「拒绝不带请求号」，本轮修复明确改变了该契约，故同步更新并在探针新增带号拒绝覆盖。

### 2026-12-10 Round 2 返工决策

- 状态可观测性收口：BLE 连接失败分支不再手写 `it.copy`，统一走 `connectFailedPeripheralSnapshot()` → `disconnectedPeripheralSnapshot()`，任何未连接快照都必须 `transport=NONE`。

- 有线关闭顺序：`UsbCdcTransport.close()` 先置 `open=false` 再限时 join 读线程，读线程仍存活才关闭设备连接解锁（再给一次有界 join），最后幂等关闭端点；正常轮询超时下不会与在途 `bulkTransfer` 重叠。

- 有线会话自愈：`BleHidClient` 新增 `onSessionLost` 回调（`close()` 主动关闭时抑制），宿主收到后立即发布断链快照，并按端点探活选择「重建有线会话」或「回退 BLE」；`activeControlTransport()` 改用 `client.connected` 判定，不再只看 `wiredSession != null`。

- 广播链路可验证：接管/拔线用例先让冷启动对账在「无设备」下跑空并断言未接管，再以真实 action + `EXTRA_DEVICE` 经生产接收器驱动；`UsbDevice` 由 Robolectric 反射构造，覆盖非空 key 映射。

- AC-0005 真机 C-to-C 直连实测（2026-12-10T04:56–04:58 +08:00，魅族 20 + ESP32-S3 原生 USB 口，双头 Type-C 直连，无需转接头）：手机 `dumpsys usb` 枚举 `TinyUSB Device`（`data_role=host`），`dumpsys input` 将设备归类为 `TOUCH | TOUCH_MT | EXTERNAL`。`/v1/peripheral` 返回 `connected=true`、`mode=usb_abs`、`transport=usb_cdc`、`hid_ready=true`、`ble_hid_ready=false`。系统蓝牙关闭（`svc bluetooth disable`，`bluetooth_on` 1→0）后仍 `connected=true`/`transport=usb_cdc`，真实点击（`/v1/actions/tap` 500,450 使测试 App 由首页跳列表页）与顶部下拉滑动（`/v1/actions/swipe` 使焦点由 launcher 变为 `NotificationShade`）均生效，触碰轨迹由焦变切换记录证明（`round3_c2c_otg_bt_off.txt`，该次下拉未采集 `getevent`）。`getevent` 转录来自同一 C-to-C 直连期另一笔独立上滑用例（`swipe(500,700)->(500,300)`，2026-12-10T04:55:43+08:00）：201 条 `ABS_MT_POSITION_Y`、raw y 22937→9830、历时 400ms、正常 `BTN_TOUCH UP`（`evidence/round3_c2c_getevent.txt`），方向与下拉相反、不与下拉证据混用。取证后已 `svc bluetooth enable` 恢复（`bluetooth_on=1`）。证据：`evidence/round3_c2c_otg.txt`、`evidence/round3_c2c_otg_bt_off.txt`、`evidence/round3_c2c_getevent.txt`。真机暴露两处缺陷待修：① CDC 通道 `wake_list` 返回 `err unknown command`（`wake_catalog_error` 非空），wake 命令仅在 `runGattCommand` 分支处理；② `/v1/actions/swipe` 允许 `duration_ms` 至 5000，固件 `kSwipeMsMax=2000` 拒绝，契约不一致。

### 2026-12-10 Round 3 真机缺陷修复

- 缺陷 ①：CDC 通道 `wake_list` 回 `err unknown command`。根因确认：`wake_list`/`wake_set` 只在 `runGattCommand` 与 `processGattControlFrames` 内处理，`runCommand → runCommonCommand` 无 wake 分支，指令落到 `runInputCommand` 的 `default`。修法：新增纯头 `wake_commands.h`（`wakeCatalogReply()` / `planWakeSwitch()`）承载放行与拒绝的全部语义，`runCommonCommand` 统一回答 `wake_list` 并对无可语音服务的板子给 `wake_set` 回 `err voice unavailable`；CDC `handleUsbLine` 与 GATT 帧处理共用 `requestWakeChange()` 做异步切词，`PendingWakeReply` 增 `channel` 标记（`kBleGatt`/`kUsbCdc`），`replyToWakeChange()` 按通道写回（USB 只对仍挂载且已鉴权的线缆会话回复，拔线/挂起即丢弃待回包）。语义细节：`err voice unavailable`（ENABLE_VOICE=0 或模型未加载）优先于 `err unknown wake word`，后者优先于 `err wake switch busy`，`wake_set` 仍受 `ota.blocksCommand` 拦截；BLE 通道在语音可用时逐字节保持原行为，唯一变化是 `ENABLE_VOICE=0` 镜像从 `err unknown command` 变为 `err voice unavailable`（正是本次要求的一致语义）。
- 缺陷 ②：`/v1/actions/swipe` 接受 100..5000ms 而固件 `kSwipeMsMax=2000` 拒绝 2500ms。选择抬高固件上限到 5000 而非收窄 API：滑动实现按 `reports = min(moveReports, MAX_REPORTS)` 且 `reports = min(reports, duration / floorMs)` 在请求时长内均匀插值，时长只拉长轨迹时间轴、不改变报告数量上限，`ble_rel` 路径本就在手机侧 `sleeper(durationMs)` 等待到 5000；`kHoldMsMax` 同为 5000，抬限后两条长按/滑动时常量一致（加 `static_assert` 锁死），而收窄 API 会让已发布的开放接口契约回退并破坏慢速滑动用例。
- 固件宿主探针：`tests/unit/firmware_sketch_probe.cpp` 增 `usb_cdc_wake_commands` 场景（CDC 通道上 `wake_list`/`wake_set` 均回 `err voice unavailable` 而非未知指令）；`tests/unit/firmware_wake_probe.cpp` 覆盖 `wake_commands.h` 的成功分支（`ok {active,words}` catalog、合法词下发索引）与全部错误分支（无语音、未知词、在途切换）；`firmware_usb_touch_probe.cpp` 增 `swipe_max_duration`（5000ms 满时长轨迹）与 `swipe_over_max_duration`（5001ms 拒绝）；`test_firmware_protocol.py` 边界改为 5000 接受 / 5001 拒绝。Android：`OpenApiServerTest` 断言 `/v1/actions/swipe` 2500ms 接受并原样下发、5001ms 回 400。
- 复验（2026-12-10T05:18:40+08:00，Mac 直连 `/dev/cu.usbmodem84C7BB5B12482`，DTR+RTS）：`hello <token> -> ok hello`；`1 wake_list -> 1 ok {"active":"haixiaoou","words":[13 套]}`；`2 wake_set haixiaoou -> 2 ok`（延迟回复路径真机闭环，选当前词不写新 NVS 偏好）；`3 swipe ... 2500 -> 3 ok`、`4 swipe ... 5000 -> 4 ok`、`5 swipe ... 5001 -> 5 err usage: swipe X1 Y1 X2 Y2 [duration]`；`6 status -> transport=usb_cdc, mode=usb_abs`。证据：`evidence/round3_mac_serial_wake_swipe.txt`。

### 2026-12-10 Round 3 review 返工

- f0012：`handleUsbControlDuringGesture()` 的 `releaseRequired` 分支改为「先释放、后回复」——`releaseAll()`+`interrupted=true` 不再 `continue`，落到与空闲 `handleUsbLine()` 相同的非命令帧回复分支，所以手势在途补发的 `hello` 仍得 `ok hello`，客户端 8s 握手槽不再空等；释放/中断语义不变。探针新增 `usb_cdc_hello_during_gesture`（断言 `ok hello`/`ok hello`/`1 err gesture interrupted`、`held=0`、末帧 tip-up）。
- f0009：两份宿主 harness 的固定头文件清单删除，统一由 `tests/unit/firmware_harness.py` 解析 `hid_bridge.ino` 的 `#include "..."` 传递闭包自动复制（`secrets.h` 仍各 harness 生成），新增固件头不再需要同时改两处清单。
- f0011：补录 `evidence/round3_c2c_getevent.txt`（独立上滑用例的真实 `getevent`，201 条 `ABS_MT_POSITION_Y`、raw 22937→9830、400ms、`BTN_TOUCH UP`），并在 `task.md`/`progress.md` 明示该转录不属于下拉通知栏那次滑动；下拉只以焦点切换为证。
- 部署：备份 `local/esp32_backup_pre_t0144.bin` `verify-backup` 仍通过（`nvs_compatible=true`）；1200bps 触摸复位切至 `/dev/cu.usbmodem2101` 后 `preserve-nvs` 刷入重建默认 16MB 镜像（app 1,242,168 B / bin 1,242,320 B）并重新枚举回 `usbmodem84C7BB5B12482`；`sync_firmware_asset.py` 重生成内置镜像（1,242,320 B，SHA-256 `8dcc1b7c…`），`:app:assembleDebug` 与 `adb -s 192.168.31.78:38643 install -r` 覆盖安装成功（未卸载，保留数据）。本轮未触碰手机蓝牙开关与输入法/账号。
- 2026-12-10T06:12:53+08:00 | budget: review_limit: 5->6, verify_limit: 5->6; md_format 规范化 task.md 嵌套列表缩进（2→4 空格，Markdown 规范与 finish 门禁要求）导致 review 指纹失效，语义未变，用户批准追加第 6 轮复核

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-10T04:11:18+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0149_test_f0001|important|已修|watcher 解析 `EXTRA_DEVICE` 并贯穿设备键，拔出仅在设备匹配时断链；补广播接管、冷启动对账、无关/缺失设备不断链用例|`usb_peripheral_watcher.kt:47`、`standalone_agent_host.kt:364`、`UsbCdcDualModeHostTest.kt:125`|
|t0149_test_f0002|minor|已修|CDC 探针补 `in_mode usb_abs` 点击与 `in_mode ble_rel` 路径拒绝断言|`firmware_sketch_probe.cpp:531`、`test_firmware_sketch.py:272`|
|t0149_test_f0003|minor|已修|补无绑定引导与有绑定重连两条真实回退分支，命名收窄到实际断言|`UsbCdcDualModeHostTest.kt:200`|
|t0149_test_f0004|minor|已修|假端点 `read` 按契约阻塞至超时，补短写失败与忙等阈值用例|`fake_usb_firmware_endpoint.kt:85`、`UsbCdcTransportTest.kt:101`|
|t0149_code_f0001|important|已修|拒绝回复回带请求号；客户端对带号或裸 `err auth` 静默重鉴权后重试，会话失活可自愈|`control_session.h:44`、`hid_bridge.ino:580`、`ble_hid_client.kt:182`|
|t0149_code_f0002|important|已修|watcher 注册后立即对账已插入设备，端点来源回带设备键，冷启动/重绑可接管|`standalone_agent_host.kt:315`、`usb_serial_endpoint.kt:187`|
|t0149_code_f0003|minor|已修|`writeEmergency` 改为只做串行裸写、不注册等待者；急停不再走 `exchange`|`usb_cdc_transport.kt:101`、`ble_hid_client.kt:244`|
|t0149_code_f0004|minor|已修|断链快照统一置 `transport=NONE`，删除有线两处重复 copy，补 BLE 断链断言|`standalone_agent_host.kt:2438`、`BleHogpReadinessAndReconnectTest.kt:440`|
|t0149_code_f0005|minor|已修|端点增 `isAttached` 探活 + 瞬时空读退避阈值断链，消除自旋并主动降级链路|`usb_cdc_transport.kt:128`、`usb_serial_endpoint.kt:156`|

### Round 2 (2026-12-10T04:48:27+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0149_code_f0006|minor|已修|BLE 连接失败分支改用统一 `connectFailedPeripheralSnapshot`（`connected=false`、`transport=NONE`），并在快照单测断言 `NONE` 与 `linkSummary/lastError`|`standalone_agent_host.kt:631`、`standalone_agent_host.kt:2485`、`BleHogpReadinessAndReconnectTest.kt:450`|
|t0149_code_f0007|minor|已修|`close()` 改为先置停、限时 join 读线程，join 超时才关连接解锁（再给一次有界 join），最后幂等关端点；补「先 join 后关闭」与「卡死读由关闭解锁」两用例|`usb_cdc_transport.kt:215`、`UsbCdcTransportTest.kt:320`、`UsbCdcTransportTest.kt:358`|
|t0149_code_f0008|minor|已修|`BleHidClient` 增会话失活回调（关闭路径抑制），宿主收到后按端点探活重建有线会话或回退 BLE；`activeControlTransport()` 以 `client.connected` 判定；补「不拔插自动恢复」用例|`ble_hid_client.kt:53`、`standalone_agent_host.kt:341`、`standalone_agent_host.kt:487`、`UsbCdcDualModeHostTest.kt:422`|
|t0149_test_f0005|important|已修|接管/拔线用例改为真实 action + `EXTRA_DEVICE` 经生产接收器驱动：冷启动对账先以「无设备」跑空并断言未接管，再发广播断言仅广播路径取端点；DETACHED 匹配设备触发断链与 BLE 回退；补非匹配设备保留与错误 action 无动作两例。对 `onDeviceAttached/Detached` 置空变异实测两用例转红|`UsbCdcDualModeHostTest.kt:182`、`:214`、`:241`、`:259`|
|t0149_test_f0006|minor|已修|用 Robolectric 反射构造真实 `UsbDevice` 填入 `EXTRA_DEVICE`，断言 `toPeripheralKey()` 非空路径映射到 `UsbPeripheralKey`|`UsbPeripheralWatcherTest.kt:116`|
|t0149_test_f0007|minor|已修|记录型端点断言 `readLoop` 传给端点的超时等于配置的 `readPollTimeoutMs`，防回归到 0 自旋|`UsbCdcTransportTest.kt:291`|

### Round 3 (2026-12-10T05:20:00+08:00)

真机 C-to-C 实测暴露的两条缺陷（非 review 提出）；review Round 3 复核发现的 4 条于 2026-12-10T05:36:23+08:00 追加处置：

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0149_code_f0009|critical|已修|CDC 通道 `wake_list`/`wake_set` 未被识别：wake 语义只在 GATT 分支，`runCommonCommand` 无分支导致落到 `runInputCommand` 的 `default` 回 `err unknown command`（真机 `/v1/peripheral` 报 `wake_catalog_error`）。新增 `wake_commands.h` 统一放行/拒绝语义并在 `runCommonCommand` 应答 `wake_list`，CDC/GATT 共用 `requestWakeChange()` 异步切词并按通道回写延迟回复；真机 `wake_list -> ok <13 套 catalog>`、`wake_set haixiaoou -> ok`，探针覆盖 CDC 通道与两条分支|`wake_commands.h:1`、`hid_bridge.ino:551`、`hid_bridge.ino:884`、`hid_bridge.ino:625`、`firmware_wake_probe.cpp:75`、`firmware_sketch_probe.cpp:596`|
|t0149_code_f0010|important|已修|契约不一致：`/v1/actions/swipe` 接受 `duration_ms` 100..5000，固件 `kSwipeMsMax=2000` 使 2500ms 请求回 `err usage`。抬高固件上限到 5000（与 `kHoldMsMax` 对齐并加 `static_assert`）：滑动仅在请求时长内均匀插值，`ble_rel` 手机侧本就等待到 5000，收窄 API 反而破坏已发布契约。真机 2500/5000 均 `ok`、5001 仍 `err usage`；协议探针与轨迹探针同步边界|`protocol.h:27`、`firmware_usb_touch_probe.cpp:254`、`test_firmware_protocol.py:143`、`open_api_server_test.kt:452`|
|t0149_test_f0008|minor|撤回|覆盖缺口成立但不构成缺陷：`firmware_sketch_probe` 固定 `ENABLE_VOICE=0` 编译，`wake_set` 成功分支本就不参与该镜像，`wake_commands.h` 的成功/拒绝分支由 `firmware_wake_probe.cpp` 直接覆盖，延迟回写与拔线丢弃有真机转录 `evidence/round3_mac_serial_wake_swipe.txt`（`2 wake_set haixiaoou -> 2 ok`）实证，且 AC-0001~0004 均未列 `wake_list`/`wake_set`。为单条无 AC 锚定的分支再建一套 `ENABLE_VOICE=1` sketch 探针变体会复制既有真机证据而不新增契约保护，本轮不补，覆盖边界已在 `progress.md` 实施笔记中如实区分（探针=无语音分支、wake_probe=共享头、真机=延迟回写）|—|
|t0149_test_f0009|minor|已修|两处 harness 的固定头文件清单删除，改由 `tests/unit/firmware_harness.py` 从 `hid_bridge.ino` 的 `#include "..."` 传递闭包自动推导并复制（`secrets.h` 仍由各 harness 生成），新增固件头不会再以「9 个未定义符号」形式暴露，两份清单不再各自维护|`firmware_harness.py:1`、`test_firmware_ble_touch.py:98`、`test_hid_session_firmware.py:32`|
|t0149_code_f0011|minor|已修|AC-0005 叙述与证据不一致：补录 `evidence/round3_c2c_getevent.txt`（独立上滑 `swipe(500,700)->(500,300)`、2026-12-10T04:55:43+08:00、201 条 `ABS_MT_POSITION_Y`、raw 22937→9830、400ms、`BTN_TOUCH UP`），`task.md` 与 `progress.md` 改为 getevent 引用该新文件、下拉滑动只以焦点 `launcher→NotificationShade` 为证，并明示两者不是同一次手势|`evidence/round3_c2c_getevent.txt:1`、`task.md:34`、`progress.md:74`|
|t0149_code_f0012|minor|已修|手势内 USB 控制路径原先在 `releaseRequired` 分支 `continue`，丢掉已鉴权会话补发 `hello` 的 `ok hello`，客户端握手槽只能等 8s 超时。改为先 `releaseAll()`+`interrupted=true` 再走非命令帧回复分支（与空闲 `handleUsbLine()` 同序），新增探针 `usb_cdc_hello_during_gesture`：手势在途补 `hello` 仍得第二条 `ok hello`、手势被中断且 `held=0` 末帧 tip-up；去掉修复后该用例转红|`hid_bridge.ino:666`、`firmware_sketch_probe.cpp:577`、`test_firmware_sketch.py:305`|

### Round 4 (2026-12-10T05:52:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0149_test_f0010|minor|已修|getevent 转录抬头误写「系统蓝牙关闭期」：该上滑时点 04:55:43 早于 04:57:22 的 `svc bluetooth disable`。抬头改为「系统蓝牙此时仍开启，早于 04:57:22 关蓝牙」，轨迹数值不变；BT 关闭侧证据仍由 tap 与下拉焦点切换独立支撑|`evidence/round3_c2c_getevent.txt:3`|
|t0149_test_f0013|minor|已修|`INPUT_PROP_DIRECT` 删除后误以同样未采集的 `Sources 含 TOUCHSCREEN` 顶替；`evidence/` 对两者均 0 命中。已从 `task.md`/`progress.md` 移除该括注，仅保留 `dumpsys input` 的 `TOUCH \| TOUCH_MT \| EXTERNAL` 归类（`evidence/round3_c2c_otg.txt` 有该行）；AC-0005 的 status 与蓝牙关闭后真实点击/滑动由 `round3_c2c_otg_bt_off.txt` 独立支撑|`task.md:34`、`progress.md:77`|
|t0149_code_f0013|minor|已修|同 test 轴 f0013：AC-0005 叙述误加无出处的 `Sources 含 TOUCHSCREEN`（派审说明亦误断言其在证据中）。已从 `task.md`/`progress.md` 删除该括注，仅保留有证据的 `dumpsys input` 归类 `TOUCH \| TOUCH_MT \| EXTERNAL`；AC-0005 依赖的 status、蓝牙关闭后点击/滑动与 getevent 轨迹不受影响|`task.md:34`、`progress.md:77`|

无 finding 时写“Round N 零 finding”。

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足（AC-0001..AC-0004 实测与单测闭环；AC-0005 真机 C-to-C 直连 + 蓝牙关闭取证完成，拔线回退 BLE 分支经 2026-12-10 用户豁免、以宿主单测替代，真机回退留 t0153）
- 测试：`pytest tests/unit -q` 459 passed（新增 `usb_cdc_hello_during_gesture`，去掉 f0012 修复后该用例转红）；`./src/gradlew -p src :app:testDebugUnitTest` BUILD SUCCESSFUL（80 suites / 574 tests，0 失败 0 跳过）；`:app:lintDebug` 与 `:app:assembleDebug` BUILD SUCCESSFUL；默认 16MB 固件重建通过（编译器 app 1,242,168 B / 镜像 bin 1,242,320 B + 13 套唤醒模型）；`git diff --check`（worktree 与 staged）无告警；`preflight t0149 --require-verified --owner-id ses_da44013e3ffeDXBBSwCJef0bpw` PASS（1 条警告为工作区混入旁支 t0153 目录，与本 task 无关）
- 黑盒：备份 `/Users/karson/kar/code/omni_bot/local/esp32_backup_pre_t0144.bin` `verify-backup` 通过（`nvs_compatible=true`）；1200 bps 触摸复位切至 `/dev/cu.usbmodem2101` 后 `preserve-nvs` 刷入重建默认 16MB 镜像（app 1,242,320 B、模型镜像 3,783,700 B，各段 `Hash of data verified`）并重新枚举回 `/dev/cu.usbmodem84C7BB5B12482`；`sync_firmware_asset.py` 重生成内置镜像（1,242,320 B，SHA-256 `8dcc1b7c33adb3cf19fdd2f26f3f6547e6c0b668101a3ee5444f3739ae867ae7`），`:app:assembleDebug` 与 `adb -s 192.168.31.78:38643 install -r` 成功（未卸载，保留数据）。真板 CDC 复核（DTR+RTS，转录 `evidence/round3_review_mac_serial_hello_gesture.txt`）：`hello <token> -> ok hello`、裸 `hello -> err auth`；`1 wake_list -> 1 ok`（13 套，active=haixiaoou）；`2 hold 540 1200 4000` 在途补发 `hello <token>` 于 +2ms 收到第二条 `ok hello` 并立即 `2 err gesture interrupted`（f0012 真板闭环）；中断后 `4 swipe ... 800 -> 4 ok`、`6 ping -> 6 ok`、`status` 报 `mode=usb_abs, transport=usb_cdc, usb=ok, ble=unavailable`。本轮未触碰手机蓝牙开关与输入法/账号
- review：Round 1 双轴 FAIL（测试 4 条、代码 5 条）→ Round 2 测试轴 1 important + 2 minor、代码轴 3 minor → Round 3 真机缺陷 2 条（critical + important）+ 复核 4 条 minor → Round 4 证据时点 minor 1 条 → Round 5 双轴 PASS（`review_scope=ok`、`overall=PASS`、`round=5`）；AC-0005 拔线回退 BLE 分支经用户豁免、留 t0153
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 固件原生 USB 口成为与 BLE 同级的有线控制通道：`UsbCdcControl` 复用 `GattControlSession`，USB 挂载就绪期静默 BLE 广播，拔线/挂起立即 `releaseAll()` 并按配对窗与主人记录恢复广播，`status.transport` 上报活跃控制链路。
- Android `UsbCdcTransport` 以 `UsbSerialEndpoint` 接缝实现行帧重组、有界超时、`writeEmergency` 急停直写（不等待回复）、拒绝回复按请求号分派、会话失活静默重鉴权与端点探活断链，并补 CDC 类请求置 DTR；`StandaloneAgentHost` 动态监听 USB 插拔，注册后对账已插入设备（覆盖冷启动与重绑）、按设备键过滤拔出、有线优先接管、握手失败恢复 BLE、拔线清理并回退，全程无并行双写与残按，断链快照统一上报 `transport=none`。
- 真板 CDC 协议链路与真机 C-to-C 直连均已验证（`evidence/round2_mac_serial_cdc.txt`、`evidence/round3_c2c_otg*.txt`、`evidence/round3_c2c_getevent.txt`）；真机暴露的 CDC wake 通道缺失与 swipe 时长契约不一致已修复并真机复验（`evidence/round3_mac_serial_wake_swipe.txt`），手势在途 `hello` 回包缺口修复后亦经真板复核（`evidence/round3_review_mac_serial_hello_gesture.txt`）。AC-0005 的拔线回退 BLE 分支经 2026-12-10 用户豁免（无独立供电条件），以宿主单测覆盖、真机回退留旁支草稿 t0153 补证。

### 长期文档闭环

- specs_index：`docs/specs/lan_bridge_fleet_control.md` front matter `tasks` 已含 `t0149`，无需新增 spec。
- finding：`docs/findings/d0011_esp32s3_usb_cdc_tx_dtr_contract.md`（USB CDC TX 依赖 DTR、1200 bps 触摸重启进 bootloader）。
- 正式 spike：未建立。未知契约已按 `d0011` 与真板 CDC 实测改写为结论，真机 OTG 复合枚举留给 AC-0005，无需单独 spike 目录。
