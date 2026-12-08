---
slug: "ble_hogp_reconnect_coexistence"
created_at: "2026-12-08T17:53:03+08:00"
status: "completed"
sid: "s0001"
---

# Spike report: 魅族 20 BLE HOGP 与私有 GATT 双通道重连共存实验

## 问题

验证魅族 20（Android 16 / Flyme 12.6.0.0A）与独立供电 ESP32-S3 上：（1）公开 `InputDevice` 枚举与 `BluetoothProfile(4)` 反射对系统 `HidHostService` 的可见性及权限边界；（2）错开 App `BleGattTransport` 与系统 `HidHostService` 建链加密窗口、配合固件 `0x1812` 服务广播与实时 `status` 推送，能否消除 `Unable to start encryption as already in progress` 与 `HOGP state=0/1` 死锁。

## 成功判据

- 实机定位并发建链导致 `HOGP state=0/1` 的时序根因，并实证错峰接入后 `HOGP state=2`、外接 `InputDevice` 挂载与私有 GATT 控制/语音/OTA 通道稳定共存。

## 尝试

- 通过 `adb logcat`、`dumpsys bluetooth_manager` 与 `dumpsys input` 对照实测：（A）App 在 `HOGP=0` 时抢先 `connectGatt` + `10 ms` 内 `requestMtu(512)`；（B）释放 App GATT 后测算系统 `HidHostService` 干净建链完整耗时；（C）在 `HOGP=2` 就绪后接入 App 私有 GATT。

## 证据

- 并发组（`17:41:32.919–33.603`）：App 抢先建连并在 `10 ms` 发起 MTU/加密描述符交换，引发 `bta_dm_set_encryption: Unable to start encryption as already in progress` 与 `SMP state machine busy`，`HidHostService` 跌落 `HOGP=0`，且 App 持链导致固件停止广播，系统无法回连。
- 错峰组（`17:48:42.638–44.255`、`17:49:39.157`）：无抢占时系统在 `1448 ms` 抵达 `HOGP=2`、`1617 ms` 挂载 `event9/10/11`（鼠标、Consumer、多点直驱触控）；随后启动 App 接入私有 GATT 零 SMP 冲突，稳定进入 `蓝牙直触`。

## 结论

采用无特权可靠方案：固件广播显式携带 `0x1812` HID 服务 UUID 并在 `bleHid.ready()` / 路径变化时立即推送 `status`；Android 端消费实时 `status` 流，后台重连未见外接 `AI Fei` 输入节点时预留约 `1.8s` 系统 HOGP 优先窗口（对 `BluetoothProfile(4)` 做 `runCatching` 辅助尝试）及连接回调短时 SMP 退让，控制已连而 `status.ble="unavailable"` 超窗时有界释放 ACL 重广播，超限维持诚实告警并禁止污染 `BLE_ABS` 缓存。

## 是否采纳

- 决定：是
- 理由：真机实测定位了 SMP 竞争与持链停广播死锁根因，双端错峰协同与诚实状态契约无需系统特权即可闭环。
- 后续 task：t0118
- 无需后续理由：不适用

## 关联 findings

- d0008
