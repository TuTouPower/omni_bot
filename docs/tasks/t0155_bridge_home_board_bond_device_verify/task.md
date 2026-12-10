# Task spec

## 背景

- 来源：t0150 遗留（AC-0005 经用户 2026-12-10 豁免绑板支路后仍缺真机闭环）。
- 内容：在独立供电的控制板上真机走通 bridge 首屏「选板连接」与「扫码绑板」，核验扫描授权、RSSI 排序、绑板后控制通道建立，以及局域网 `GET /v1/health` 返回 `edition=bridge` 与正确 `peripheral_connected` / `peripheral_link` / `peripheral_summary`。
- 为什么值得做：t0150 已修 bridge 首屏缺 `BLUETOOTH_SCAN` 运行时授权导致扫描恒空的问题（`BlePermissions` + `BoardScanFailure`），但该修复只在 JVM/Robolectric 层锁定；真机只有在控制板独立供电、BLE 可广播时才能验证「授权弹窗 → 候选列表 → `createBond()` → 连接 → health 外设字段」整条链路。
- 当前背景与阻塞：验收板仍以 USB 挂在 Mac（`/dev/cu.usbmodem...`），USB 挂载会抑制 BLE 广播，无法被手机扫描；本机也因此无法独立上电。t0150 真机仅验证了安装无麦克风权限、一屏首屏内容、电脑控制开关、零鉴权 `edition=bridge`，绑板支路按用户批准豁免。
- 完成条件提示：控制板独立供电后重跑 t0150 的扫描授权与选板/绑板流程，留证据于本 task `progress.md`，并在 `t0150/task.md` AC-0005 备注补记闭环结果；不改动用户输入法、账号与蓝牙既有配对状态。
