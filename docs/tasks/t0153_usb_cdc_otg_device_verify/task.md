# Task spec

## 背景

- 来源：t0149 遗留（AC-0005 拔线回退 BLE 分支经用户豁免，见 `docs/tasks/t0149_usb_cdc_dual_mode_transport/progress.md`）
- 内容：t0149 已完成固件 USBCDC 控制通道、Android `UsbCdcTransport`、有线/蓝牙双模自动接管，并真机验证了 C-to-C 直连（`transport=usb_cdc`、`mode=usb_abs`、系统蓝牙关闭下真实点击与滑动生效）。唯一未在真机闭环的是「拔掉 USB 后自动回退 BLE 控制」：该分支需要板子脱离 USB 数据但仍保持通电（充电头或充电宝独立供电），验收时无此条件，故以宿主单测覆盖替代。
- 待补验要点：板子独立供电后 BLE 广播按 `PairingWindow`/主人记录恢复、手机自动或手动重连既有 `BleBridgeSession`、`/v1/peripheral` 由 `transport=usb_cdc` 切为 `ble_gatt`、切换期间无残留按压与并发双写、控制动作在回退后继续可用。
- 前置条件：已刷 t0149 及之后固件的 ESP32-S3 板、独立 USB 供电（充电头/充电宝）、已配对手机、已装 APK。
