# Task spec

## 背景

- 来源：t0145（`lan_discovery_noauth_risk_api`）AC-0006 真机项经用户批准豁免（2026-12-10）。当轮控制板通过 USB 挂在 Mac 上，USB 挂载抑制 BLE 广播，无法独立供电恢复 `AI Fei-*` 广播，因此 AC-0006 的免口令绑板链路未能真机验证并在 t0145 就地记录豁免。
- 内容：补齐 AC-0006 剩余的真机链路验证，只做验证与证据归档，不新增产品行为。范围：
    - 二维码扫码解析板面 MAC → `BluetoothDevice.createBond()` 拉起系统配对弹窗 → `BOND_BONDED` 后自动建连控制通道，且全程使用空 `hidToken`（裸 `hello` 免口令握手）；扫码载荷同时覆盖明文 MAC 与 `aiou://` 参数格式。
    - 相机不可用、无权限或用户取消扫码时，回退按 RSSI 降序的 `AI Fei-*` 尾号列表选板，选中后同样完成配对与免口令建连。
    - 多板目标 MAC 正确性：手机已绑两块以上 `AI Fei` 板时，扫码/选板必须连到目标板（`connectPeripheral` 显式 target + `BleDeviceDiscovery.remember` 钉住首选），不得回退到上次或首块板；配对广播接收器只接受本次请求的 MAC 且校验 `AI Fei` 前缀。
    - 前置条件：控制板脱离 Mac 独立供电并恢复广播；手机侧保留扫码、蓝牙权限与绑定状态快照，验证后清理测试绑定并还原设备身份与用户设置。
- 关联：t0145 `task.md` AC-0006 与 `progress.md` 豁免记录；JVM 侧解析/排序/定向建连接线已由 t0145 覆盖（`board_pairing_test.kt`、`open_api_settings_ui_test.kt`、`ReadinessCheckupTest.kt`），本 task 只补真机段落。
