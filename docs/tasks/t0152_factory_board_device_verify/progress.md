---
tid: "t0152"
slug: "factory_board_device_verify"
title: "4MB 通用无麦真板部署验证（AC-0004）"
kind: "entry"
created_at: "2026-12-10T01:18:03+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0152_factory_board_device_verify"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "9a941b7f8807e437ea1b19e89c0e359355d34ac1"
spec_source_sha: "0bedd6cedb63ec4f40e66c0e9331bf1e03fd4a42"
depends_on: ""
conflicts_with: ""
note: "t0144 离线替代后真板烧录/扫描/OTA 核验旁支草稿"
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-10T18:12:41+08:00 | promoted: draft -> todo (review_level=full)
- 2026-12-10T21:40:00+08:00 | 设备识别：串口 `/dev/cu.usbmodem84C7BB5B12482`；esptool 直连应用端口无响应，经 1200bps 触摸复位切到下载模式 `usbmodem2101`（既有手段，见 d0011/t0144 记录）。chip-id：ESP32-S3，公开 MAC `84:c7:bb:5b:12:48`。在场板闪存 16MiB（非 4MB），与 AC-0001 容量差异注记一致。
- 2026-12-10T21:45:00+08:00 | 空口令镜像构建：`./src/firmware/build.sh --generic-4m`，构建期本工作区 `secrets.h` 移至 `.scratch/` 暂存、构建后恢复（主仓 secrets 未触碰），app bin 785616B（SHA-256 `a2ce3bc9…bbab5`）< 单槽上限 2031616B。
- 2026-12-10T21:49:00+08:00 | 全盘备份：`firmware_flash.py backup --flash-size 16M` 得 16777216B（SHA-256 `9914cc10…127a`），`verify-backup` PASS（`nvs_compatible=true`）。备份留本工作区 `local/`（gitignore，不入库）。
- 2026-12-10T21:52:00+08:00 | 刷机前 CDC 预检与解绑：token hello 后 status 显示原 16M 固件 `ble_paired=true`；发送 `1 unpair` 回 `1 ok`，status 转 `ble_paired=false`、180 秒配对窗重开（NVS 主人清除，刷后以出厂未绑定态启动）。
- 2026-12-10T21:55:00+08:00 | 分段直写通用镜像（保留 NVS 区）：bootloader `0x0` + partitions_4m `0x8000` + app `0x10000` + app `0x200000`（双槽同写），`--flash-size 4MB`，四段均 `Hash of data verified.`。现行 `firmware_flash.py flash --flash-size 4M --mode preserve-nvs` 因备份尺寸门槛（16MiB 备份 ≠ 4M 期望）不支持本板，分段直写与 t0144 同板先例一致；回滚路径为脚本 `rollback --flash-size 16M`（未执行，板按任务基线保留通用镜像）。
- 2026-12-10T22:03:00+08:00 | BLE 扫描偏差实测：板 USB 挂 Mac 期间固件 `wiredAdvertisingSuppressed()` 静默广播。已排除变量：配对窗开启（解绑重开/启动开窗）、扫描时长（165s/150s/60s 三轮，含 IOKit `USBDeviceSuspend` 强制挂起回读成功与 IORegistry 电源态 2→1）、接收端（Mac bleak 全量扫描可见其他设备）。结论：主机 suspend 未使设备 TinyUSB 进入 `tud_suspended` 态，广播/加密主人链路在该布线下不可达；裸 hello/session 语义在 USB CDC 同状态机上验证（见下）。手机扫描可见性与 BLE 握手登记脱离 USB 环境补验，AC-0002/0003 已就地修订注明。详见 `evidence/ble_scan_deviation.txt`。
- 2026-12-10T22:10:00+08:00 | 刷后 CDC 核验（空口令）：裸 `hello` → `ok hello`；`1 ota_info` → state=valid、slot app0、max_bytes 2031616；`2 status` → ble_paired=false、mic=absent、fw 0.5.0。转录见 `evidence/cdc_verify.txt`。板终态：无麦通用 4M 空口令镜像运行、NVS 未绑定（后续硬件条目基线）。
- 2026-12-10T22:15:00+08:00 | 宿主侧：`pytest tests/unit/test_firmware_flash.py` 9 passed 先行；全量 `test_cmd` 见收尾报告。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-10T22:20:00+08:00)

code 轴 FAIL（AC-0002/0003 打勾作废：偏差 pending 无承接）、test 轴 PASS（2 minor）。已立承接草稿 t0164 并挂接 AC 修订文本，全部修复待 Round 2 复核。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0152_code_f0001|important|已修|AC-0002 偏差项立承接草稿 t0164 并在 AC 文本注明，pending 有主|`docs/tasks/t0164_off_usb_ble_owner_reverify/task.md`、`task.md`|
|t0152_code_f0002|important|已修|AC-0003 加密链路项同样挂接 t0164，CDC 替代边界保持明示|`task.md`|
|t0152_code_f0003|minor|已修|app1 偏移改 0x310000（十进制 3211264）|`evidence/flash_and_backup.json`|
|t0152_code_f0004|minor|已修|回滚命令补 `--port` 必填项|`evidence/flash_and_backup.json`|
|t0152_code_f0005|minor|已修|running_sha256 注明 NVS 持久化 OTA 旧值来源（ota_service.h）|`evidence/cdc_verify.txt`、`evidence/flash_and_backup.json`|
|t0152_test_f0001|minor|已修|同 code_f0003（app1 偏移字面量）|`evidence/flash_and_backup.json`|
|t0152_test_f0002|minor|已修|补 mac_bt 全址 84:c7:bb:5b:12:49 与 ESP_MAC_BT 来源及 +1 派生说明|`evidence/flash_and_backup.json`|

### Round 2 (2026-12-10T22:25:00+08:00)

code/test 双审均 PASS，零新 finding。Round 1 全部 finding（code f0001–f0005、test f0001–f0002）已消除闭环。

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足（AC-0002/0003 含偏差登记修订，见下）
- 测试：全量门禁最终代码复跑 exit 0：Python 466 passed/1 skipped；双变体 JVM 单测零失败；lint、双变体 assemble 与 packageBridgeRelease、模板 contract 416 passed/1 skipped 通过（本 task 无代码改动，门禁为回归基线）。
- 黑盒：真板全链实测——16MiB 全盘备份 verify 通过、分段直写四段 Hash verified、刷后 CDC 空口令裸 hello ok、`ota_info` state=valid；BLE 广播/手机扫描在 Mac USB 挂载布线下物理不可达，三轮扫描实证后按偏差修订登记（证据见 `evidence/`）。
- review：Round 2 双审 PASS（code/test 均零新 finding；Round 1 code 轴关于 AC-0002/0003 偏差承接的 2 条 important 已以 t0164 立项挂接修复闭环，test 轴 2 条 minor 同轮修复）。
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 在场 ESP32-S3 为 16MiB 板（公开 MAC `84:c7:bb:5b:12:48`）：全盘备份校验 `nvs_compatible=true` 后分段直写空口令无麦通用 4M 镜像（保留 NVS 区、双槽同写），四段回读 Hash verified；刷机前 CDC 解绑置出厂未绑定态，刷后裸 `hello` ok、`ota_info` state=valid（app0，槽上限 2031616）。
- 偏差：板 USB 挂 Mac 期间固件抑制 BLE 广播（wired 优先），扫描可见性与加密主人链路裸 hello 在此布线不可观察；尾缀一致性以 chip-id MAC 派生核对，握手以 USB CDC 同状态机替代，脱离 USB 环境补验（登记于 AC-0002/0003 与 `evidence/ble_scan_deviation.txt`）。
- 板终态：无麦通用 4M 空口令镜像运行、NVS 未绑定，作为后续硬件条目基线；回滚备份在本工作区 `local/`（gitignore）。
- 遗留：脱离 USB 时的广播可见性与 BLE 加密主人链路补验，承接草稿 t0164（off_usb_ble_owner_reverify）。

### 长期文档闭环

在 active spec 的 front matter `tasks` 清单中登记当前 tid（`task.py specs --json`）；无长期 spec 变更时写 `- specs_index: not_applicable: 具体原因`。正式 spike 须有 report、现存 finding、采纳结论、后续 tid 或无需后续理由；finish 会检查这些引用。
