# Task spec

## 背景

现行固件虽然在原生 USB 挂载时将触控报告切换至 `usb_abs`（`routing.h`），但命令接收通道仅实现了 BLE GATT（`gatt_control.h`）与开发期可选的 Wi-Fi TCP；Android 端也仅实现了 `BleGattTransport`（`ble_gatt_transport.kt`）。在 10～20+ 台手机同场运行或使用 PD+OTG 一分二有线连接场景下，仍需依赖蓝牙配对并占用 2.4GHz 空口。固件编译已启用 `CDCOnBoot=cdc`，Android 端 `HidTransport` 已抽象为独立传输接口。本 task 补齐固件 `USBCDC` 虚拟串口控制通道与 Android `UsbCdcTransport`，实现插上原生 USB 即免蓝牙配对直通控制与 `usb_abs` 触控、有线就绪期自动停发 BLE 广播、拔线即时释放输入并无缝回退至蓝牙链路。

## 契约区

### 范围

- 固件 `USBCDC` 控制通道：在原生 USB CDC 串口上复用既有行缓冲与 `protocol.h` 编号指令分发（含 `hello` 免口令/口令兼容握手、`status`、`in_mode usb_abs ...`、512 字节单行上限与 `reset` 急停中断）；USB 挂载且控制会话活动或 HID 就绪期间停止 BLE 对外广播，USB 断开或挂起时立即调用 `releaseAll()` 释放全部触控与功能键输入，并按既有 `PairingWindow` 规则恢复 BLE 广播。
- Android `UsbCdcTransport`：基于 `UsbManager` 发现匹配 `usb_device_filter.xml` 的外设 CDC 接口（`USB_CLASS_CDC_DATA` / `USB_CLASS_COMM`），完成端点读写、行帧切分、超时控制与 `writeEmergency` 急停直写，完整实现 `HidTransport` 接口。
- 双模自动接管与热切换：`StandaloneAgentHost` 监听 `USB_DEVICE_ATTACHED` / `USB_DEVICE_DETACHED` 与运行期连接请求；检测到已授权 USB CDC 外设时无需蓝牙权限、无需蓝牙配对即优先建立有线控制会话（未获 USB 权限时发起一次 `UsbManager.requestPermission`）；拔线断连后自动切换回已绑定的 `BleBridgeSession`（若有）。
- 状态可观测性：固件 `status` 与 Android `HidStatus` / 开放 API `/v1/peripheral` 暴露当前活跃控制传输类型（`usb_cdc` / `ble_gatt` / `none`），与指针模式 `usb_abs` / `ble_abs` / `ble_rel` 一致。

### 非范围

- 外接 USB 转 UART 芯片口（如双口开发板的独立 `UART/CH343` 口）触控支持：该口无原生 USB HID Digitizer 能力，仅原生 `USB` OTG 口承担复合设备通信。
- 双指捏合等新增手势协议本身（归 `t0148`）。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [x] AC-0001：固件宿主单测覆盖 USB CDC 会话生命周期：行帧解析、512 字节超长拒绝、`in_mode usb_abs` 执行、`reset` 中断在途手势、USB 断开时立即释放全部按住状态。
- [x] AC-0002：固件在 USB 有线挂载就绪期间关闭 BLE 广播；拔除 USB 后自动按配对窗与主人记录恢复 BLE 广播（宿主单测与探针覆盖状态迁移）。
- [x] AC-0003：Android `UsbCdcTransport` 与宿主调度 JVM 单测覆盖：USB 设备就绪且手机关闭蓝牙/未授蓝牙权限时，仍可完成握手、`status` 读取与 `PointerExecutor` `USB_ABS` 点击/滑动下发；超长/超时/拔线异常正确抛出 `HidLinkException` 并触发清理。
- [x] AC-0004：双模切换单测覆盖：已连 BLE 会话期间插入已授权 USB 外设自动切至 `usb_cdc` 控制与 `USB_ABS`；拔掉 USB 后清理有线传输并自动回退重连既有 BLE 外设，期间无残留按压或并发双写。
- [x] [deploy] AC-0005：真机关闭系统蓝牙后通过 OTG（或 PD+OTG 一分二线）插入预刷 ESP32-S3 原生 USB 口，授权后免蓝牙配对完成 `status` 读取（`mode=usb_abs`、传输为 `usb_cdc`）及一次真实点击与滑动；拔线并打开蓝牙后可回退至 BLE 控制。
    - AC-0005 真机取证（2026-12-10T04:56–05:20 +08:00，魅族 20 + ESP32-S3 原生 USB 口，双头 Type-C 直连即可，无需转接头）：手机 `dumpsys usb` 枚举 `TinyUSB Device`（`data_role=host`），`dumpsys input` 归类 `TOUCH | TOUCH_MT | EXTERNAL`。`/v1/peripheral` 返回 `connected=true`、`mode=usb_abs`、`transport=usb_cdc`、`hid_ready=true`、`ble_hid_ready=false`。系统蓝牙关闭（`svc bluetooth disable`，`bluetooth_on` 1→0）后仍保持 `transport=usb_cdc`，真实点击（测试 App 首页→列表页）与顶部下拉滑动（焦点 launcher→`NotificationShade`）均生效。另有一笔独立的上滑用例（`swipe(500,700)->(500,300)`，2026-12-10T04:55:43+08:00），其 `getevent` 记录 201 条 `ABS_MT_POSITION_Y`、raw y 22937→9830、历时 400ms、正常 `BTN_TOUCH UP`（`evidence/round3_c2c_getevent.txt`）；该转录不属于上述下拉滑动。取证后已恢复蓝牙。证据 `evidence/round3_c2c_otg.txt`、`evidence/round3_c2c_otg_bt_off.txt`、`evidence/round3_c2c_getevent.txt`。
    - AC-0005 回退项豁免（2026-12-10T05:26:00+08:00，用户选定）：拔线后回退 BLE 需板子脱离 USB 但保持通电（充电头/充电宝），用户无此条件选择豁免；该分支以 `UsbCdcDualModeHostTest` 的拔线拆链+BLE 回退单测覆盖（含设备键过滤、无残留按压、无并发双写），真机 BLE 回退留 t0153 补证。另本轮真机暴露并已修复 CDC `wake_list` 缺失与 swipe 时长契约不一致两处缺陷（见 `progress.md` Round 3 表）。
    - AC-0005 就绪态（2026-12-10 Round 2）：默认 16MB 合固件已重新 `preserve-nvs` 刷入目标板（备份 `/Users/karson/kar/code/omni_bot/local/esp32_backup_pre_t0144.bin` 已 `verify-backup` 通过），`/dev/cu.usbmodem84C7BB5B12482` 上真板 CDC 实测 `hello <token> -> ok hello`、`status(transport=usb_cdc,mode=usb_abs)`、`2 frobnicate -> 2 err unknown command`（拒绝带请求号）、`reset -> ok`，转录见 `evidence/round2_mac_serial_cdc.txt`；APK 已 `adb -s 192.168.31.78:38643 install -r` 覆盖安装并保留数据。固件令牌非空，裸 `hello` 回 `err auth` 属预期。剩余动作：主 agent 协调用户把板子 USB 从 Mac 拔下，经 OTG（或 PD+OTG 一分二）接手机，手机保持蓝牙关闭，授权 USB 后读取 `/v1/peripheral` 并完成一次点击与滑动。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

- AC-0005：依赖真实 Android USB Host 控制器、OTG 线材与 ESP32-S3 TinyUSB 复合枚举，不可在纯 JVM 自动测试；以真机实插日志、`/v1/peripheral` 输出与屏幕操作证据替代验证，路径登记于 `progress.md`。其余 AC 均可自动测试。

## 上下文区

- 关联 spec：docs/specs/lan_bridge_fleet_control.md
- 来源：无

### 有意不测

- 不支持 USB Host（`android.hardware.usb.host` 缺失）的特殊定制系统：此类设备自动保持纯 BLE 路径，不单列测试。

### 测试策略

- 固件宿主探针测试：在既有 `firmware_sketch_probe` / 协议单测中补 `USBCDC` 帧输入、模式抢占、BLE 广播静默与恢复、拔线 `releaseAll()` 用例。
- Android JVM 单测：对 `UsbManager` / 端点批量传输抽象最小 `UsbSerialEndpoint` seam，覆盖分包粘包拼接、超时、急停通道与 `StandaloneAgentHost` 有线/蓝牙热切状态机。
- 真机验证：魅族 20 + ESP32-S3 原生 USB 口实测关闭蓝牙下的有线即插即控与拔线回退。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

- 复合设备接口独立性与 CDC 发送前置条件（`t0149` 实施首步结论，`d0011`）：Android `UsbDeviceConnection.claimInterface` 按 `bInterfaceNumber` 独占声明，USB core 只解绑该接口上的内核驱动，`hid-multitouch` 绑定的 HID 接口（class 3）与 CDC `cdc_acm` 绑定的 Comm/Data 接口（`0x02`/`0x0A`）互不干扰，应用独占 CDC 接口不会让 HID 节点重新枚举，`EventHub` 的 `SOURCE_TOUCHSCREEN` 归类不受影响。CDC 发送方向有真实前置条件：核对 `esp32:esp32@4.0.0` 的 `USBCDC::write()` 与 TinyUSB `tud_cdc_n_connected()` 后确认 TX 仅在主机置位 DTR 后可用，因此 `AndroidUsbSerialEndpoint.open()` 必须在 Comm 接口发出 `SET_LINE_CODING`（115200 8N1）与 `SET_CONTROL_LINE_STATE(DTR|RTS)`，否则固件回复会被静默丢弃。验证方式：`UsbCdcTransportTest` 以 `UsbSerialEndpoint` 假端点覆盖分包/粘包、超时、急停与拔线；真实 OTG 复合枚举、HID 触控节点归类与 DTR 唤醒效果由 AC-0005 真机实插日志核实，不在 JVM 侧伪造。

### 风险与回退

- 风险：USB 拔线瞬间阻塞 `bulkTransfer` 读线程若未及时唤醒可能拖慢 BLE 回退；缓解为短读超时轮询 + `DETACHED` 广播主动 `close()` 连接句柄。
- 回退：revert 本 task 提交即可退回纯 BLE GATT 控制通道（有线 `usb_abs` 仍按旧混合模式运行）。

### 依赖与约束

- depends_on：t0144（依赖无麦 4MB 通用构建档与免手工 `HID_TOKEN` 控制握手语义）。
- 约束：严禁影响 USB HID Digitizer 描述符在 Android `EventHub` 中的 `SOURCE_TOUCHSCREEN` 归类。

### Finalization 时更新的 blueprint

- `docs/blueprint/architecture.md`：外设执行桥章节补充 `UsbCdcTransport` 与有线/蓝牙控制自动切换及有线态关停 BLE 广播契约。
- `src/firmware/hid_bridge/README.md`：补充原生 USB 口复合 `USBHID + USBCDC` 控制协议说明。
