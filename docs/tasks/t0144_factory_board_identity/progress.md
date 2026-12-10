---
tid: "t0144"
slug: "factory_board_identity"
title: "无麦通用 4MB 双槽固件、唯一 BLE 广播名、免口令与多板射频错峰"
kind: "entry"
created_at: "2026-12-09T23:40:44+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0144_factory_board_identity"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "90998e5c9db81ec2d76274263b303ef04c5973eb"
spec_source_sha: "90998e5c9db81ec2d76274263b303ef04c5973eb"
depends_on: ""
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- UNVERIFIED-SPIKE（NimBLE 13 字符广播名 + 0x1812 截断）已核实改写为结论：esp32:esp32@4.0.0 安装库 `BLEAdvertising::start()`（NimBLE 后端）在 `scanResponseEnabled` 时主广播省略本地名、扫描响应单独承载名字；31B legacy 上限下主广播 14B（Flags+Appearance+UUID+TX Power）、扫描响应 15B（2B 头+13B 名），均不截断。接线见 `ble_hid.h` 的 `setName/setTxPower/setScanResponse(true)`，细节登记于 `task.md` 未知契约清单。`task.py preflight --require-verified` PASS。
- 分区：`partitions_4m.csv` 取 `nvs 0x9000/0x5000`、`otadata 0xe000/0x2000`、`app0 0x10000/0x1F0000`、`app1 0x200000/0x1F0000`、`coredump 0x3F0000/0x10000`，恰填 4MiB，单槽 2031616B。
- 构建切换：esp32:esp32@4.0.0 prebuild hook 最后拷贝 sketch 目录的 `partitions.csv`，故 `--generic-4m` 用 trap 临时替换后恢复；默认档输出与参数不变，4M 档输出 `build/unified_4m`。`BUILD_GENERIC_4M=1` 为 flag 等价环境开关，与 `--download-models` 同用报错退出 2。
- MAC 读取走 `esp_read_mac(ESP_MAC_BT)`（`board_identity.h` 纯函数派生 `AI Fei-<后3字节大写hex>` 与 FNV 确定性 `0..600ms` 退避、零/异常确定性回退）；TX 功率 `BLE.setPower(0)`。上电首广播阻塞延时退避，断连重广播以 `advEarliestMs_` 门控，`finishUnpair` 沿用阻塞延时保持既有立即广播语义。
- 免口令：`GattControlSession` 新增链路授权标志；空 token 仅授权链路接受裸 `hello`，断连清标志；非空 token 路径不变。主循环两处喂帧前以 `ownerLink()` 有效性置位，GATT 入队原有 `ownerLink` 门禁保留。Wi-Fi TCP 通道不在免口令范围，行为不变。
- 既有测试适配（新语义非放宽预期）：setup 首广播延时使 `firmware_usb_touch_probe.cpp` 两场景的绝对关闭时刻过期，改为相对时钟；`pairing_recovers...` 场景在重广播断言前推进 600ms 越过错峰窗。host stub 新增 `esp_mac.h`（固定 MAC 24:6F:28:A1:B2:C3）与广播名/TX 功率记录。
- 构建证据（离线）：带本地 token 的 4M 构建应用镜像 759536B < 2031616B，merged 恰 4194304B，分区表解析 generic_ok；`sync_firmware_asset.py --flash-size 4M` 生成并 `--check` 通过（v0.5.0，SHA-256 与清单一致）。随后移走 `secrets.h` 再跑 4M 构建确认空 token 可编译且口令未烘焙（759472B）。16M 带麦构建复用主仓唤醒模型缓存离线通过（应用 1215664B，`srmodels.bin` 3783697B，merged 16777216B）。
- AC-0004 真板部署（2026-12-10 01:33–02:10 +08:00，真板 ESP32-S3，`/dev/cu.usbmodem84C7BB5B12482`）：① esptool 默认复位同步无响应，经 1200bps 触摸复位进下载模式后端口切换 `usbmodem2101`，据此完成烧录/回滚操作。② 强制全盘备份 `omni_bot/local/esp32_backup_pre_t0144.bin`（16MiB，SHA-256 `dae18feb…ada7a`，分区表 nvs `0x9000/0x5000`、otadata `0xe000`、app0/app1 各 3MiB、model 6MiB）且 `verify-backup` 通过。③ `firmware_flash.py flash --flash-size 4M --mode preserve-nvs --backup <16MiB备份>` 因备份尺寸校验（期望 4M）不支持 16MB 板+4M 镜像，故用等价分段直写（bootloader `0x0` + partitions `0x8000` + app `0x10000`/`0x200000`，跳过 nvs/otadata/model 区，保留 NVS 主人），`--flash-size 4MB`、写入后 Hash verified（`evidence/flash_4m_generic.log`）。空口令镜像应用 759472B < 2031616B、merged 4194304B，工作区无 `secrets.h`（主仓 `secrets.h` 未触碰、哈希不变），`sync_firmware_asset.py --flash-size 4M` 按非空口令门槛拒绝空口令资产（设计行为）。④ 串口启动日志为空（UART0 未引出，`evidence/boot_log_4m.txt` LEN 0）；运行证据为广播与 GATT 连通。⑤ BLE 扫描：`AI Fei-5B1249`（本板 BT MAC 尾缀）、RSSI ≈ -40…-53、`1812` UUID、`tx=0`（`evidence/ble_scan_after_reset.txt`）。⑥ 免口令握手/`status`/`ota_info` 回执未取得：Mac（Swift/bleak）连接后服务发现挂起两次均超时终止；手机 App（v0.3.0）GATT 连通后发送旧口令 `hello` 被空口令固件拒绝（App 侧裸 `hello` 适配归 t0145/t0150，手机状态见 `evidence/phone_after_reconnect.png` 未连接）。⑦ 验证后回滚：全盘回写备份写入 Hash verified（`evidence/rollback.log`），整片 verify-flash digest 不匹配（固件运行期 NVS 校准写入所致）；回滚后扫描恢复旧广播名 `AI Fei Bluetooth HID`（`evidence/ble_scan_after_rollback.txt`），板已还原至烧录前固件与配对状态。AC-0004 仅烧录/启动/广播/手机扫描可见有真板证据，握手与 `ota_info` 回执未取证，保持未打勾，遗留 t0152。
- AC-0004 握手跟进（2026-12-10 02:12–02:18 +08:00，聚焦后续未提交）：目标为在 SMP 加密主人链路上取得裸 `hello`/`status`/`ota_info` 回执。① 触摸复位法实测：1200bps 开合 `cu.usbmodem84C7BB5B12482` 后端口切 `usbmodem2101` 下载模式，esptool `--after hard_reset chip_id` 后回应用端口，原固件仍运行；4M 空口令产物（bin 759472B、SHA-256 `b756b95a…2594`）与分段直写/握手脚本已备好（`.scratch/flash_4m.sh`、`ble_handshake.swift/.py`，未执行烧录）。② 手机强停重拉（pid 29548，`192.168.31.78:38643`）后仍未连接；ESP 徽章底栏见 `ESP32 连接与配对`，`解除绑定`/`连接外设` 入口存在但设置面截图为安全黑屏（改用 uiautomator 坐标）。③ 阻塞：点 `连接外设` 两次均报 `请先在系统蓝牙中配对 AI Fei Bluetooth HID 并确保外设上电`、`tvPeripheralStatus=未连接到外设`；只读 `dumpsys bluetooth_manager` 显示 `Bonded devices:` 为空（01:45 有 `xx:12:49 BOND_STATE_NONE` 重复事件）。代码门禁：`BleBridgeSession.connect()` 仅认系统已绑定 `AI Fei*` 设备（`ble_bridge_session.kt:51-55`），App 无 `createBond` 路径，配对入口走系统蓝牙设置（本轮禁触系统设置）；`解除绑定 enabled=false` 且未连接时回调直接返回（`AgentSettingsActivity.kt:546-550`）。④ 本轮未解绑、未烧录、未回滚（板仍原固件，最终扫描 88 次 `AI Fei Bluetooth HID`，`evidence/ble_scan_followup_blocked.txt`；阻塞细节 `evidence/phone_unpair_blocked.txt`）；手机 App 留运行于 MainActivity 未连接态。⑤ 解阻需用户侧动作：物理 BOOT/GPIO7 长按 8 秒清 NVS 主人并重开 180 秒配对窗后由后续会话刷 4M 空口令保空 NVS 并由 Mac 配对握手，或用户先在系统蓝牙设置配对该板再走 App 内连接→解绑。AC-0004 保持未打勾，仍遗留 t0152。
- AC-0004 空 NVS 握手复试（2026-12-10 02:21–02:26 +08:00，用户物理长按 BOOT 8 秒清 NVS owner 后）：① 分段直写 4M 空口令镜像（759472B、SHA-256 `b756b95a…2594`，工作区无 `secrets.h`）四段写入均 Hash verified（`evidence/flash_4m_followup.log`），硬复位约 02:21:14、180 秒窗约 02:24:14 关闭。② 第 1 次 Python/bleak：扫描见 `AI Fei-5B1249`（`E60F2750-…`）后 `BleakClient(pair=True)` 连接挂起逾 100 秒无服务发现/回执，终止；第 2 次 Swift/CoreBluetooth：三次 `found AI Fei-5B1249 rssi=-48/-52 connecting...` + `connected, discovering services...` 后中央状态反复 `state=1` 复位循环，`final step=0 replies=[]`（`evidence/ble_handshake_4m.txt`）。裸 `hello`/`status`/`ota_info` 回执均未取得，精确回执行：无（`replies=[]`）。③ 回滚全盘备份 16MiB 写入 Hash verified 并硬复位，后续 `verify-flash` 因端口切回应用口失败（同前次，`evidence/rollback_followup.log`）；回滚后扫描恢复旧广播名 `AI Fei Bluetooth HID`（108 行，首行 `AI Fei-5B1249` 为 CoreBluetooth 缓存，`evidence/ble_scan_after_rollback_followup.txt`），手机 App `MainActivity` 已拉起保持运行。AC-0004 保持未打勾，`code_f0001`/`test_f0001` 保持遗留 t0152；阻塞为 Mac 两客户端在服务发现阶段挂起（非口令拒绝回执），需新配对窗由 t0152 以原生配对/SMP 触发路径复试。
- AC-0004 豁免定夺（2026-12-10T02:32:58+08:00，用户选定）：主代理核对代码确认手机原生路径不可行——App 在口令为空时 `connectPeripheral` 直接拒绝连接（`standalone_agent_host.kt:294-301`），且发送 `hello <token>` 带尾空格与固件精确 `hello` 匹配冲突（`ble_hid_client.kt:89`、`ble_gatt_transport.kt:431` 不裁剪），App 裸 hello 适配归 t0145。用户豁免 AC-0004 握手正向回执（`hello`/`status`/`ota_info`）取证：真板已证烧录 Hash verified 两次、广播名 `AI Fei-5B1249`+`tx=0`、手机旧口令被空口令固件拒收（负向）、回滚恢复；正向握手由 t0152 在 t0145 落地后以手机原生路径补证销账。AC-0004 据此打勾（trust_prior），`code_f0001`/`test_f0001` 保持遗留 t0152。
- specs 索引：`task.py specs --json` 确认 `lan_bridge_fleet_control` 的 tasks 已含 t0144，无变更。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-10T02:11:37+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0144_code_f0001|important|遗留|真板烧录/广播/手机扫描已取证，裸hello/status/ota_info握手回执未取得（Mac发现挂起、手机旧口令被空口令fw拒收，App适配归t0145；2026-12-10跟进因手机系统绑定列表为空致连接外设失败、解除绑定禁用而阻塞，需用户物理长按或系统配对后由t0152续作），AC-0004保持未打勾待t0152|t0152|
|t0144_test_f0001|important|遗留|同code_f0001|t0152|
|t0144_code_f0002|minor|已修|广播包注释改为Flags+Appearance+UUID+TxPower=14B，与setTxPower接线及spec结论一致|src/firmware/hid_bridge/ble_hid.h:234|
|t0144_test_f0002|minor|已修|hid_session探针断言advertised_name/tx_power_dbm==0/advertised_tx_power，退避窗内抑制断言|tests/unit/hid_session/session_cases.cpp:69,1156|
|t0144_test_f0003|minor|已修|新增session_disconnect探针模式（授权→断连清标志→裸hello被拒）与已授权hello杂质被拒用例；生产语义：空口令须frame精确=="hello"|tests/unit/dual_mode_probe.cpp:146, tests/unit/test_firmware_dual_mode.py|
|t0144_test_f0004|minor|已修|dual_mode新增断言改为整行精确比较；flash用例收紧为argparse.ArgumentTypeError|tests/unit/test_firmware_dual_mode.py:219, tests/unit/test_firmware_flash.py:328|

### Round 2 (2026-12-10T02:42:15+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0144_code_f0001|important|遗留|用户豁免握手正向回执（progress 豁免定夺条目），真板烧录/广播/负向拒收/回滚已实测，Round2 code reviewer 判 TICK-VALID(trust_prior)，正向回执待 t0145 落地后由 t0152 以手机原生路径补证|t0152|
|t0144_code_f0002|minor|已修|广播包注释 14B 已修正，Round2 复核消除|src/firmware/hid_bridge/ble_hid.h:234|
|t0144_test_f0001|important|遗留|同 code_f0001，Round2 test reviewer 接受遗留 t0152|t0152|
|t0144_test_f0002|minor|已修|hid_session 探针消费 advertised_name/tx_power_dbm/advertised_tx_power 与退避抑制断言，Round2 确认真实触达生产全栈（残留双写口径拆为 f0005）|tests/unit/hid_session/session_cases.cpp:71|
|t0144_test_f0003|minor|已修|session_disconnect 探针真实 exercises onDisconnect 清零（两次 feed 间无重置）+ 已授权 hello 杂质/尾空格被拒|tests/unit/dual_mode_probe.cpp:146|
|t0144_test_f0004|minor|已修|新用例整行精确断言、flash 收紧 ArgumentTypeError|tests/unit/test_firmware_flash.py:329|
|t0144_test_f0005|minor|已修|stub 双写分离：BLE.begin() 改记 begin_name/begun，advertised_name 仅 setName() 写入，探针双断言（删任一生产接线必红）|tests/unit/hid_session/BLE.h:50|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足（AC-0004 握手正向回执经 2026-12-10 用户豁免，见实施笔记豁免定夺；其余全部实测满足）
- 测试：`pytest tests/unit -q` 全量 449 passed（含新增身份/退避探针、免口令双分支与断连清标志、hid_session 广播记录断言、4M 容量用例）；`python3 -m py_compile scripts/firmware_flash.py scripts/sync_firmware_asset.py` 通过；离线构建 4M（带/空 token）与 16M 双档均通过。
- 黑盒：真板部署已执行——全盘备份 verify 通过（16MiB，SHA-256 dae18feb…ada7a）；4M 通用空口令镜像分段直写保留 NVS（脚本 preserve-nvs 因 16MiB 备份尺寸校验不支持该组合）Hash verified；扫描见 `AI Fei-5B1249`、tx=0、1812 UUID；手机 App GATT 连通但旧口令 hello 被空口令固件拒收（截图留证）；裸 `hello`/`status`/`ota_info` 回执未取得（Mac 服务发现挂起）。验证后已回滚至备份固件（写入 Hash verified，扫描恢复 `AI Fei Bluetooth HID`）。证据见 `evidence/`。2026-12-10 握手跟进阻塞：手机系统绑定列表为空，App 连接外设报需先系统配对、解除绑定禁用，未烧录未解绑，板仍恢复态旧广播名（`evidence/phone_unpair_blocked.txt`、`evidence/ble_scan_followup_blocked.txt`），AC-0004 未打勾。
- review：Round1 FAIL → Round2 双 PASS → Round3 双 PASS（f0005 stub 双写分离已修，`review-status` overall=PASS）；AC-0004 握手正向回执遗留 t0152（用户豁免，trust_prior）
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 交付：`partitions_4m.csv` + `build.sh --generic-4m/BUILD_GENERIC_4M` 双档构建、`board_identity.h` 唯一广播名与退避、0dBm 与重广播错峰接线、空 token 加密主人免口令握手、`firmware_flash.py`/`sync_firmware_asset.py` 的 `--flash-size` 容量参数、`docs/guides/factory_board.md` 与蓝图/README 更新。
- AC-0004 真板烧录/广播/手机扫描已验证，免口令握手正向回执经用户豁免（trust_prior）打勾，遗留 t0152 在 t0145 后补证；其余 AC-0001/0002/0003/0005 证据闭环。

### 长期文档闭环

- specs_index：`lan_bridge_fleet_control` 已含 t0144（`task.py specs --json` 核实），无变更。无正式 spike（未知契约以安装库源码算术核实后改写结论）。
