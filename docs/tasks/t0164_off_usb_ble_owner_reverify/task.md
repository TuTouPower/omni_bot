# Task spec

## 背景

- 来源：t0152 偏差登记承接（AC-0002 手机扫描可见性、AC-0003 BLE 加密主人链路裸 hello 在板 USB 挂 Mac 布线下不可观察，见 t0152 evidence/ble_scan_deviation.txt）
- 内容：板脱离 USB（或总线真正 suspend）环境下补验：手机扫描可见唯一广播名 `AI Fei-5B1249` 且尾缀与 BT 地址一致；SMP 加密主人链路上裸 `hello` 成功并回读 `status`/`ota_info`。补验时板须先经 CDC 解绑开配对窗或由手机认领主人。
