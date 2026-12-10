---
did: "d0011"
slug: "esp32s3_usb_cdc_tx_dtr_contract"
created_at: "2026-12-10T03:18:37+08:00"
---
# ESP32-S3 Arduino USBCDC 发送方向依赖主机 DTR

- 来源：t0149（USB CDC 有线控制通道）
- 结论：`esp32:esp32@4.0.0` 的 `USBCDC::write()` 以 TinyUSB `tud_cdc_n_connected()` 为前置条件，该状态只由主机经 CDC Comm 接口发出 `SET_CONTROL_LINE_STATE` 置位 DTR 后为真；未置位 DTR 的主机（Android 裸 bulk 传输默认如此）能写入 RX 队列并收到固件解析，但固件所有回复都会被静默丢弃。Android 侧必须自行发 CDC 类请求：`SET_LINE_CODING`（0x20，115200 8N1）与 `SET_CONTROL_LINE_STATE`（0x22，DTR|RTS=0x0003）。
- 证据：`~/Library/Arduino15/packages/esp32/hardware/esp32/4.0.0/cores/esp32/USBCDC.cpp` 中 `begin()` 注册 `devices[itf]`、`write()` 检查 `tud_cdc_n_connected(itf)`、`_onLineState()` 以 DTR 驱动 `connected`；TinyUSB `cdc_device.h` 注释说明 line state bit0=DTR、bit1=RTS。真板验证（t0149，Mac 直连 `/dev/cu.usbmodem84C7BB5B12482`，pyserial 置 DTR+RTS）返回 `ok hello`、`status {"mode":"usb_abs","transport":"usb_cdc",...}` 与点击/`reset` 回执。
- 影响：任何以原生 USB CDC 作为数据通道的 Android 实现都必须在 claim 接口后补 CDC 类请求；仅 claim + bulk write 会表现为「命令能进、回复全丢」。同文件 `_onLineCoding` 在 1200 baud 时触发 `usb_persist_restart(RESTART_BOOTLOADER)`，可作为免按键进入 ROM bootloader 的手段（端口从 `usbmodem<MAC>` 切换为 `usbmodem2101`）。
- 现状：有效
