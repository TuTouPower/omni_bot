# 无麦通用 4MB 板出厂烧录与核验

适用对象：ESP32-S3 4MB Flash、无麦（无 INMP441）通用外设板。产线只烧一份无麦通用镜像，不再为每块板手工注入口令、不再区分广播名。

## 镜像与分区

- 构建档：`ENABLE_VOICE=0`、`FlashSize=4M`、`PSRAM=disabled`、自定义分区 `partitions_4m.csv`，不打包唤醒词模型。
- 分区表（4 MiB 恰好填满）：

|分区|偏移|大小|
|---|---|---|
|`nvs`|`0x9000`|`0x5000`|
|`otadata`|`0xe000`|`0x2000`|
|`app0`|`0x10000`|`0x1F0000`|
|`app1`|`0x200000`|`0x1F0000`|
|`coredump`|`0x3F0000`|`0x10000`|

无 `model` 分区。单槽上限为 `0x1F0000`（2031616 字节），应用镜像必须小于该值。16MB 双口板继续使用默认 16M 带麦合一构建，不要把 4M 分区表当作 16M 板的默认布局使用。

## 构建

```bash
./src/firmware/build.sh --generic-4m
```

等价环境变量：`BUILD_GENERIC_4M=1 ./src/firmware/build.sh`。产物在 `src/firmware/hid_bridge/build/unified_4m/`（`hid_bridge.ino.bin` 为应用镜像，`hid_bridge.ino.merged.bin` 为整片镜像）。构建期间脚本临时以 `partitions_4m.csv` 替换 `partitions.csv` 并在退出后恢复，无需手工改文件。

口令二选一，按产线策略定版后全批一致：

- 出厂免口令：`secrets.h` 缺失（`HID_TOKEN` 默认 `""`）或显式 `#define HID_TOKEN ""`。此时控制会话只在 SMP 加密且命中 NVS 主人的链路上接受裸 `hello`（无口令）；未授权链路仍被拒绝。Wi-Fi TCP 调试通道不在免口令范围内，仍按非空口令路径使用。
- 带口令：`secrets.h` 写入非空随机 `HID_TOKEN`。此时仍严格要求 `hello <HID_TOKEN>`，与既有合一固件一致。

## 烧录与回读校验

非空白板烧录前必须先全盘备份并校验（4MB 板备份文件应为 4194304 字节）：

```bash
python3 scripts/firmware_flash.py backup --port <serial> --output local/board_4m_backup.bin --flash-size 4M
python3 scripts/firmware_flash.py verify-backup --backup local/board_4m_backup.bin --flash-size 4M
```

空白板在刷写命令中显式声明 `--blank-board`；已有 4MB 数据的板、且原 `nvs` 为 `0x9000/0x5000` 时用 `preserve-nvs` 保留配对数据：

```bash
python3 scripts/firmware_flash.py flash --port <serial> --mode fresh --blank-board --build-dir src/firmware/hid_bridge/build/unified_4m --flash-size 4M
python3 scripts/firmware_flash.py flash --port <serial> --mode preserve-nvs --backup local/board_4m_backup.bin --build-dir src/firmware/hid_bridge/build/unified_4m --flash-size 4M
```

烧录后回读校验：重新备份读出整片并校验分区表，再用 esptool 对应用镜像做字节级核验：

```bash
python3 scripts/firmware_flash.py backup --port <serial> --output local/board_4m_readback.bin --flash-size 4M
python3 scripts/firmware_flash.py verify-backup --backup local/board_4m_readback.bin --flash-size 4M
esptool --chip esp32s3 --port <serial> verify-flash 0x10000 src/firmware/hid_bridge/build/unified_4m/hid_bridge.ino.bin
```

出问题时用烧录前备份回滚（命令含回写后 `verify-flash` 核验）：

```bash
python3 scripts/firmware_flash.py rollback --port <serial> --backup local/board_4m_backup.bin --flash-size 4M
```

带口令镜像入库（同步为手机内置 OTA 资产）前，用 4M 槽位上限复核镜像头与 SHA-256 清单：

```bash
python3 scripts/sync_firmware_asset.py --source src/firmware/hid_bridge/build/unified_4m/hid_bridge.ino.bin --output <asset-dir> --flash-size 4M
```

该同步仍要求非空口令已烘焙进镜像；出厂免口令镜像不走此入库路径，只按上文回读校验出厂。

注记（t0152 真板验证，2026-12-10）：验收板为 16MiB 闪存而非 4MB 板；4M 通用镜像经分段直写（bootloader `0x0` + 分区表 `0x8000` + app 双槽 `0x10000`/`0x200000`，跳过 NVS 区保留/置空主人）刷入前 4MiB 并回读 `Hash verified`，布局与单槽上限成立，超出 4MiB 的原模型分区残留不被新分区表引用。另：双模固件在 USB 挂载且未挂起时抑制 BLE 广播（有线优先），Mac 侧 `USBDeviceSuspend` 强制挂起在 VIA Hub 后未使设备进入 suspend 态，三轮扫描均未见广播；扫描可见性与加密主人链路核验须在脱离 USB 或总线真正挂起时进行，USB CDC 同会话语义可先行验证空口令裸 `hello` 与 `ota_info`。

## 板面标识：QR 与尾号标签

- QR 内容：完整蓝牙 MAC，标准格式 `AA:BB:CC:DD:EE:FF`（大写十六进制、冒号分隔），例如 `24:6F:28:A1:B2:C3`。手机/产测机以该完整地址精确锁定单板。
- 尾号标签：MAC 后 3 字节的 6 位大写十六进制，即上例的 `A1B2C3`。仅用于同排插多板时人眼区分。
- 广播名规则：`AI Fei-<6 位尾号>`，上例即 `AI Fei-A1B2C3`（共 13 字符）。保留 `AI Fei` 前缀，手机端既有前缀扫描过滤继续有效；完整名放在扫描响应包中，广播包携带 Flags、外观与 `0x1812` HID 服务 UUID。

## 射频行为（多板同排插）

- 发射功率为近场档 `0 dBm`。
- 上电首次广播前延迟本板 MAC 派生的确定性退避（`0..600 ms`）；断连后重新广播同样错峰。同一 MAC 每次结果一致，不同 MAC 抖动不同，避免整排板同时上电时广播同步碰撞。

## 产测后解绑与出厂未绑定检查

产测机配对并完成测试后，必须解绑再出厂：

1. 在已鉴权加密的控制会话发送 `<id> unpair`，期望回复 `<id> ok`。回 `ok` 表示 NVS 主人已持久清除；物理方式为非录音态持续按住 `BOOT`（GPIO0）或 GPIO7 满 8 秒，效果相同。
2. 断开测试手机蓝牙，并在手机上忽略/忘记该设备，避免测试机自动回连重新认领。
3. 重新扫描，应能看到 `AI Fei-<尾号>` 广播名且尾号与板面 QR 的后 6 位一致。
4. 出厂未绑定判据：解绑后 NVS 无主人记录，固件 `status` 的持久状态为 `ble_paired=false` 并重新打开 180 秒配对窗。用检查机在该窗内配对读取 `status` 时，若 `pairing_window_open=true` 则证明此前无主人锁定；注意检查配对本身会认领主人使 `ble_paired` 转为 `true`，检查完成后再次执行 `unpair` 恢复 `ble_paired=false` 再断电出厂。买家首次上电在 180 秒窗内配对即可认领；若窗已关闭，按住 `BOOT` 满 8 秒重新开窗。

除解绑外，出厂检查还应包含：上电自检通过（`ota_info` 返回活动槽位为 `valid`）、扫描可见唯一广播名、免口令构建下裸 `hello` 能进入已认证态并执行 `status`（带口令构建则用 `hello <HID_TOKEN>`）。

注记（t0154 真机验证，2026-12-10）：验收板 USB 挂 Mac 期间广播被抑制（配对窗内扫描零 `AI Fei-*`，结论与 t0152/t0155 一致），手机首屏选板链路已真机走通授权弹窗（允许→扫描执行→空结果如实回显；始终拒绝→永久拒绝回显并跳系统权限页），但无候选可列时 `createBond` 配对与建连未在真机执行；扫码路径因无板面 QR 贴纸未实测（载荷解析由 JVM 用例锁定）。脱离 USB 后的广播可见性、选板/扫码配对与加密主人链路裸 `hello` 统一在 t0164 补验。
