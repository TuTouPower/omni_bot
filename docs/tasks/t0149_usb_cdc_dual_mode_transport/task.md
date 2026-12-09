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

- [ ] AC-0001：固件宿主单测覆盖 USB CDC 会话生命周期：行帧解析、512 字节超长拒绝、`in_mode usb_abs` 执行、`reset` 中断在途手势、USB 断开时立即释放全部按住状态。
- [ ] AC-0002：固件在 USB 有线挂载就绪期间关闭 BLE 广播；拔除 USB 后自动按配对窗与主人记录恢复 BLE 广播（宿主单测与探针覆盖状态迁移）。
- [ ] AC-0003：Android `UsbCdcTransport` 与宿主调度 JVM 单测覆盖：USB 设备就绪且手机关闭蓝牙/未授蓝牙权限时，仍可完成握手、`status` 读取与 `PointerExecutor` `USB_ABS` 点击/滑动下发；超长/超时/拔线异常正确抛出 `HidLinkException` 并触发清理。
- [ ] AC-0004：双模切换单测覆盖：已连 BLE 会话期间插入已授权 USB 外设自动切至 `usb_cdc` 控制与 `USB_ABS`；拔掉 USB 后清理有线传输并自动回退重连既有 BLE 外设，期间无残留按压或并发双写。
- [ ] [deploy] AC-0005：真机关闭系统蓝牙后通过 OTG（或 PD+OTG 一分二线）插入预刷 ESP32-S3 原生 USB 口，授权后免蓝牙配对完成 `status` 读取（`mode=usb_abs`、传输为 `usb_cdc`）及一次真实点击与滑动；拔线并打开蓝牙后可回退至 BLE 控制。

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

- Android 内核 `hid-multitouch` 占用复合设备 HID 接口的同时，应用层经 `UsbDeviceConnection.claimInterface` 独占声明相邻 CDC Data/Comm 接口是否存在接口抢占冲突：`UNVERIFIED-SPIKE`，实施首步以真机复合枚举实测核实（Linux USB 按 `bInterfaceNumber` 独立绑定驱动，理论互不干扰；若特定 ROM 需设置 DTR/RTS 控制传输唤醒 CDC TX，同步固化到 `UsbCdcTransport` 初始化握手）。

### 风险与回退

- 风险：USB 拔线瞬间阻塞 `bulkTransfer` 读线程若未及时唤醒可能拖慢 BLE 回退；缓解为短读超时轮询 + `DETACHED` 广播主动 `close()` 连接句柄。
- 回退：revert 本 task 提交即可退回纯 BLE GATT 控制通道（有线 `usb_abs` 仍按旧混合模式运行）。

### 依赖与约束

- depends_on：t0144（依赖无麦 4MB 通用构建档与免手工 `HID_TOKEN` 控制握手语义）。
- 约束：严禁影响 USB HID Digitizer 描述符在 Android `EventHub` 中的 `SOURCE_TOUCHSCREEN` 归类。

### Finalization 时更新的 blueprint

- `docs/blueprint/architecture.md`：外设执行桥章节补充 `UsbCdcTransport` 与有线/蓝牙控制自动切换及有线态关停 BLE 广播契约。
- `src/firmware/hid_bridge/README.md`：补充原生 USB 口复合 `USBHID + USBCDC` 控制协议说明。
