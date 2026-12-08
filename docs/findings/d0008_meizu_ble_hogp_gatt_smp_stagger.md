---
did: "d0008"
slug: "meizu_ble_hogp_gatt_smp_stagger"
created_at: "2026-12-08T17:53:05+08:00"
---

# d0008 魅族 20 BLE HOGP 建链加密需约 1.5s 独占窗且私有 GATT 抢占 ACL 会阻断回连

- 来源：s0001 spike / t0118 task
- 结论：魅族 20（Android 16 / Flyme 12.6.0.0A）系统 `HidHostService` 从 LE ACL 建立到完成 SMP 加密、读取 `HID_REPORT_MAP`、订阅 `Mouse`/`Consumer`/`Touch` 并挂载 `InputReader` 外接节点耗时约 `1450–1620 ms`；若 App 在 `HOGP` 未就绪时抢先 `connectGatt` 并立即 `requestMtu`/写加密 CCCD，会引发 `Unable to start encryption as already in progress` 导致 `HOGP state=0/1`，且持续占用 ACL 令固件停广播形成假在线死锁；反之预留系统 HOGP 优先窗口或在 `status.ble="unavailable"` 超窗后短暂释放 ACL 重广播 `0x1812`，双通道可零冲突稳定共存并保留 `BLE_ABS`。
- 证据：魅族 20 + 独立供电 ESP32-S3（`84:C7:BB:5B:12:49`）`logcat` 与 `dumpsys` 对照实验（`17:41:32.919` 并发抢占复现 `HOGP=0`；`17:48:42.638` 无抢占实测 `1448 ms` 达 `HOGP=2`、`1617 ms` 挂载 `event9/10/11`；`17:49:39.157` 随后接入私有 GATT 零冲突进入 `蓝牙直触`）。
- 影响：`src/firmware/hid_bridge/ble_hid.h`、`src/firmware/hid_bridge/hid_bridge.ino`、`src/app/src/main/java/com/aiou/agent/bridge/`、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt`、`src/app/src/main/java/com/aiou/agent/executor/pointer_executor.kt`
- 现状：有效
