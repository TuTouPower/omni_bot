# Task review t0152（reviewer_focus: 测试）

- task：`t0152_factory_board_device_verify`
- spec：`docs/tasks/t0152_factory_board_device_verify/task.md`
- diff_anchor：`9a941b7f8807e437ea1b19e89c0e359355d34ac1`
- target：`git diff 9a941b7f8807e437ea1b19e89c0e359355d34ac1`
- round：1
- reviewed_at：2026-12-10T22:06:45+08:00

## Round 1 (2026-12-10T22:06:45+08:00)

reviewed_scope: 9470a382fdf9d49d

### 复核记录

- AC-0001 核对：`docs/tasks/t0152_factory_board_device_verify/evidence/flash_and_backup.json:8-9` 记录 16MiB 板与 4M 布局差异，`:13-15` 记录备份 16777216B、完整 SHA-256 与 `verify-backup --flash-size 16M PASS（nvs_compatible=true）`，`:29-32` 四段均为 `hash_verified: true`（`0x0`/`0x8000`/`0x10000`/`0x200000`），与 `scripts/firmware_flash.py:19-20` 通用双槽偏移（`0x10000`/`0x200000`）一致，`:24` 单槽上限 2031616 即 `0x1F0000`。分段直写理由属实：`scripts/firmware_flash.py:247` 的 preserve-nvs 先以目标 `flash_size` 调 `verify_backup`，`:146-147` 尺寸不等即抛错，故 4M 期望下 16MiB 备份被拒，与证据/记录所述门槛一致；`scripts/firmware_flash.py:262-267` 通用 preserve-nvs 本只写单槽，证据的双槽同写为脚本外等价直写且已明示（`flash_and_backup.json:27`）。真板刷写与备份事件本身未重跑，依赖上述校验输出留证。
- AC-0002 核对：`ota_info state=valid` 见 `docs/tasks/t0152_factory_board_device_verify/evidence/cdc_verify.txt:4`。尾缀派生链经代码核实成立但证据内表述有省略（见 t0152_test_f0002）：固件在 `src/firmware/hid_bridge/ble_hid.h:32-33` 读 `ESP_MAC_BT` 后调 `deriveBleName`，`src/firmware/hid_bridge/board_identity.h:63-66` 取 MAC 后 3 字节拼 `AI Fei-` 前缀；同板 t0144 扫描记录 `docs/tasks/t0144_factory_board_identity/evidence/ble_scan_after_reset.txt:4` 为 `name=AI Fei-5B1249`，全 BT MAC 另见 `docs/findings/d0008_meizu_ble_hogp_gatt_smp_stagger.md:11` 的 `84:C7:BB:5B:12:49`。手机扫描偏差登记与三轮记录一致：任务 AC-0002（`task.md:31`）、`evidence/ble_scan_deviation.txt:10-14`（165s 启动后、150s IOKit suspend、全量 60s，均 TARGET NOT SEEN）与抑制机理 `src/firmware/hid_bridge/hid_bridge.ino:1079-1082`（`tud_mounted() && !tud_suspended()`）互证；未把未观察项写成已观察，脱离 USB 补验已登记。
- AC-0003 核对：`evidence/cdc_verify.txt:3` 为裸 `hello` 回执 `<< ok hello`，`:4` 为 `ota_info` 的 `state=valid`，`:5` 的 `status` 明示 `transport=usb_cdc`、`ble=unavailable`。CDC 同语义经代码核实：`src/firmware/hid_bridge/usb_cdc.h:4-10` 明示同一 `GattControlSession` 状态机、线缆为信任边界，`:26` 以授权链路构造会话，`src/firmware/hid_bridge/control_session.h:67` 空口令仅授权链路接受裸 `hello`。替代标注诚实：`evidence/ble_scan_deviation.txt:18-21` 与 `task.md:32` 均明示 BLE 加密主人链路因广播抑制不可达、待脱离 USB 补验，未冒充 BLE 实测。
- AC-0004 核对：静态审查执行者本人对 `evidence/` 三文件全文检索，命中仅为 `tokenless`、`secrets.h absent` 等词面（`evidence/flash_and_backup.json:19`、`evidence/cdc_verify.txt:1,7`），无口令/令牌值、无 `hello <value>` 明文。`git status --short` 与暂存区清单中仅三份证据文件加任务/指南改动；备份本体 `local/board_pre_t0152.bin` 经 `check-ignore` 命 `.gitignore:24` 的 `/local/*` 且带 `!!` 忽略标记，`git ls-files local/` 仅余 `.gitkeep`，未入暂存。
- 危险模式扫描：diff 无任何测试文件（增/改/删均为零），无恒真断言、删/反转 expect、`.skip`/`.only`、mock 被测逻辑、阈值掩盖等形态；本轮为静态审查，未跑 gradle/pytest，不采信 progress 的宿主单测自述（`progress.md` 称 `test_firmware_flash.py` 9 passed，属未复验项）。

### Findings

### t0152_test_f0001 - 备份分区表 app1 偏移量误加 0x 前缀

- 严重度：minor
- 锚点：AC-0001
- 位置：`docs/tasks/t0152_factory_board_device_verify/evidence/flash_and_backup.json:16`
- 问题：分区串写 `app1@0x3211264/3145728`，字面量 `0x3211264` = 52499044，已超出 16777216B 全片容量；其真实值应为十进制 3211264（= `0x310000`，即 app0 `0x10000` + 3145728）。同串其余偏移亦为十进制（`spiffs@6356992`、`model@10420224`），十六进制/十进制混排使分区表无法照字面核对。不影响 `:13-15` 尺寸/SHA/校验结论，故仅 minor。
- 建议：统一为十进制或十六进制重写 partitions 字段，app1 标注 `3211264 (0x310000)`。

### t0152_test_f0002 - BT 尾缀与公开 MAC 差一位未在证据内说明来源

- 严重度：minor
- 锚点：AC-0002
- 位置：`docs/tasks/t0152_factory_board_device_verify/evidence/flash_and_backup.json:45`
- 问题：对公开 MAC `84:c7:bb:5b:12:48` 直接套 `src/firmware/hid_bridge/board_identity.h:63-66` 的后 3 字节规则得尾缀 `5B1248`，与主张的 `5B1249` 差末一位；证据仅缩写登记 `BT MAC tail 5B1249 (t0144 scan)`，未给出 BT 全址或与公开 MAC 的关系。因固件实际读 `ESP_MAC_BT`（`src/firmware/hid_bridge/ble_hid.h:32`）、t0144 扫描记录与 d0008 全址可互证（见复核记录），派生链结论成立，仅 t0152 证据本身不自含、易致误套公开 MAC。
- 建议：在 identity 字段补 BT 全址 `84:C7:BB:5B:12:49` 及来源（t0144 扫描/d0008），注明固件读 `ESP_MAC_BT` 而非公开 MAC。

## 结论

- 改测方向复核：无（本轮 diff 无测试改动，无迁就实现的改测）
- 本轮新发现：2 条，均为 minor（证据表述类），无 critical/important
- 未进表的提示：`evidence/ble_scan_deviation.txt:13` 第三轮全量扫描未单独记录开始时配对窗剩余秒数，但首两轮（165s 窗内、150s suspend 窗内）各自独立支撑不可见结论，不影响判定；刷写原始 esptool 日志未单独归档，仅 JSON 逐段 `hash_verified` 转录（`evidence/flash_and_backup.json:34`），故 AC-0001 按 trust_prior 披露。
- 总体判断：四条 [deploy] AC 均有可核留证支撑打勾，偏差登记诚实、无未观察冒充已观察，仅两处 minor 证据表述瑕疵待处置，可 PASS。
- 系统性 follow-up：无（脱离 USB 的广播可见性与 BLE 加密主人链路补验已在 progress 结果摘要中登记为遗留）

### AC 复验方式

- AC-0001：TICK-VALID，trust_prior。依赖 `evidence/flash_and_backup.json:13-15,29-32` 的备份尺寸/SHA、verify-backup PASS 与四段 Hash verified 转录；reviewer 静态核实了分段偏移/单槽上限与 `scripts/firmware_flash.py:19-20,247` 的一致性及 preserve-nvs 尺寸门槛，真板事件未重跑。
- AC-0002：TICK-VALID，trust_prior。`evidence/cdc_verify.txt:4` 证 state=valid；尾缀经 `ble_hid.h:32`、`board_identity.h:63-66` 与同板 t0144 扫描记录互证；手机扫描项按三轮未见记录登记偏差（`evidence/ble_scan_deviation.txt:10-14`）、脱离 USB 补验，未冒充已观察。
- AC-0003：TICK-VALID，trust_prior。依赖 `evidence/cdc_verify.txt:3-5` 的裸 hello/ota_info/status 回执；CDC 与 BLE 同会话语义经 `usb_cdc.h:4-10,26` 与 `control_session.h:67` 核实，BLE 加密链路不可达已诚实标注待补验。
- AC-0004：TICK-VALID，re_verified。reviewer 全文检索 `evidence/` 三文件无令牌口令明文，git 状态核对备份 bin 在 gitignore 的 `local/` 且未入暂存。

coverage = 1 / 4
建议合并前人工抽查 trust_prior 项

verdict: PASS

## Round 2 (2026-12-10T22:11:08+08:00)

reviewed_scope: d736dfe15235087b

### 前轮 finding 复核

- t0152_test_f0001：已消除。以暂存 diff 与现行证据为准，`docs/tasks/t0152_factory_board_device_verify/evidence/flash_and_backup.json:18` 已更正为 `app1@0x310000/3145728`；`0x310000` = 十进制 3211264（65536 + 3145728），未超出 16777216B（16MiB）全片容量，不再出现旧字面量 `0x3211264`。
- t0152_test_f0002：已消除。`docs/tasks/t0152_factory_board_device_verify/evidence/flash_and_backup.json:7-9` 已补 BT 全址 `84:c7:bb:5b:12:49`、`mac_bt_tail6` 与派生说明（`ble_hid.h begin()` 读 `ESP_MAC_BT`、`deriveBleName` 取后 3 字节、公开 MAC +1 得 BT MAC、尾缀 `5B1249`，同板 t0144 扫描互证）；经 `src/firmware/hid_bridge/ble_hid.h:32-33` 与 `src/firmware/hid_bridge/board_identity.h:63-66` 核实，尾缀 `5B1249` 链闭合，公开 MAC `84:c7:bb:5b:12:48`（`flash_and_backup.json:6`）不再被误套为广播尾缀来源。
- AC-0002/0003 承接复核：`docs/tasks/t0152_factory_board_device_verify/task.md:31-32` 修订文本均注明偏差登记并挂接承接草稿 t0164；`docs/tasks/t0164_off_usb_ble_owner_reverify/task.md:5-6` 背景与内容双项对应脱离 USB 后补验（手机扫描可见 `AI Fei-5B1249`、SMP 加密主人链路裸 `hello`），pending 项有主。test 轴按现行契约区文本与偏差登记口径判：未观察项未冒充已观察，打勾口径可复核（`trust_prior`）；契约变更确认程序属 code 轴程序问题，本轴不据此推翻口径，见结论未进表提示。
- AC-0004 脱敏复核：静态全文检索 `docs/tasks/t0152_factory_board_device_verify/evidence/` 三文件，命中仅 `tokenless`、`secrets.h absent` 等词面，无令牌/口令明文、无 `hello <value>`，脱敏维持。
- 危险模式与改测方向：本轮 diff 无测试文件增改删，无恒真断言、弱化断言、mock 被测逻辑等形态；改测方向复核为无。本轮为静态审查，未跑 gradle/pytest。

### Findings

本轮无新发现（无 t0152_test_f0003）。

## 结论

- 前轮 finding 复核：t0152_test_f0001、t0152_test_f0002 均已消除（见上，以暂存 diff/证据文件为准）。
- 改测方向复核：无（本轮 diff 无测试改动）。
- 本轮新发现：0 条。
- 未进表的提示：`docs/tasks/t0152_factory_board_device_verify/progress.md` 未检得契约区修订的用户确认记录，该程序问题归 code 轴；test 轴建议合并前人工抽查 `trust_prior` 项并确认修订口径。
- 总体判断：两条前轮 minor 证据表述问题已真修，AC-0002/0003 pending 补验已有承接 t0164 有主，四条 [deploy] AC 打勾在 test 轴可复核，可 PASS。
- 系统性 follow-up：无（承接 t0164 已立草稿，不重复建议）。

### AC 复验方式

- AC-0001：TICK-VALID，trust_prior。依赖 `docs/tasks/t0152_factory_board_device_verify/evidence/flash_and_backup.json:13-18,31-34` 的备份尺寸/SHA、verify-backup PASS、四段 Hash verified 与更正后分区偏移 `0x310000`；真板事件未重跑。
- AC-0002：TICK-VALID，trust_prior。`state=valid` 与尾缀派生链经 `ble_hid.h:32`、`board_identity.h:63-66` 及证据 `flash_and_backup.json:6-9` 核实，手机扫描项按偏差登记处理、补验承接 t0164，未冒充已观察。
- AC-0003：TICK-VALID，trust_prior。依赖 `docs/tasks/t0152_factory_board_device_verify/evidence/cdc_verify.txt:3-5` 裸 hello/ota_info/status 回执，BLE 加密链路不可达已诚实标注、补验承接 t0164。
- AC-0004：TICK-VALID，re_verified。reviewer 全文检索 `evidence/` 三文件无令牌口令明文，脱敏归档维持。

coverage = 1 / 4
建议合并前人工抽查 trust_prior 项

verdict: PASS

## Round 3 (2026-12-10T22:16:23+08:00)

reviewed_scope: c891d65c744278c3

### 前轮 finding 复核

- 本轮范围：finalization spec 登记后的范围终核。`git diff --cached`（锚点 `9a941b7f8807e437ea1b19e89c0e359355d34ac1`）核对 `docs/specs/lan_bridge_fleet_control.md:4`：front matter `tasks` 列表仅在末尾追加 `t0152`，该文件相对锚点的 diff 仅此一行，无 AC 或行为文本变化；本 task 交付内容（evidence、`task.md`、t0164 承接草稿）未因本次登记改动。
- t0152_test_f0001：维持消除。`docs/tasks/t0152_factory_board_device_verify/evidence/flash_and_backup.json:18` 为 `app1@0x310000/3145728`（= 十进制 3211264，未超 16777216B 全片容量），全文检索旧字面量 `0x3211264` 无命中。
- t0152_test_f0002：维持消除。`docs/tasks/t0152_factory_board_device_verify/evidence/flash_and_backup.json:6-9` 保留公开 MAC `84:c7:bb:5b:12:48`、BT 全址 `84:c7:bb:5b:12:49`、`mac_bt_tail6` 与派生说明（`ble_hid.h begin()` 读 `ESP_MAC_BT`、`deriveBleName` 取后 3 字节、公开 MAC +1 得 BT MAC、尾缀 `5B1249`、同板 t0144 扫描互证），派生链未回退。
- t0164 承接挂接：维持。`docs/tasks/t0152_factory_board_device_verify/task.md:31-32` 的 AC-0002/AC-0003 偏差登记仍注明承接 t0164；`docs/tasks/t0164_off_usb_ble_owner_reverify/task.md:5-6` 双项对应脱离 USB 后补验（手机扫描可见广播、SMP 加密主人链路裸 `hello`），pending 项有主。
- AC-0004 脱敏维持：reviewer 全文复读 `evidence/` 三文件（`flash_and_backup.json`、`cdc_verify.txt`、`ble_scan_deviation.txt`），命中仅 `tokenless`、`secrets.h absent` 等词面，无令牌/口令明文、无 `hello <value>`。
- 危险模式与改测方向：本轮暂存区无测试源码文件增改删，无恒真断言、弱化断言、mock 被测逻辑、`.skip`/`.only`、阈值掩盖等形态；改测方向复核为无。本轮为静态审查，未跑 gradle/pytest。

### Findings

本轮无新发现（无 t0152_test_f0003）。

## 结论

- 前轮 finding 复核：t0152_test_f0001、t0152_test_f0002 均维持消除（以当前暂存 diff 与现行 evidence 为准），无回退。
- 改测方向复核：无（本轮 diff 无测试改动；spec 登记不涉及测试面）。
- 本轮新发现：0 条。
- 未进表的提示：无新增提示（`trust_prior` 项人工抽查见下）。
- 总体判断：finalization 仅在关联 spec 的 `tasks` 列表登记 t0152，未触及 test 轴交付面，四条 [deploy] AC 打勾在 test 轴仍可复核、结论不变，可 PASS。
- 系统性 follow-up：无（承接 t0164 已立草稿，不重复建议）。

### AC 复验方式

- AC-0001：TICK-VALID，trust_prior。依赖 `docs/tasks/t0152_factory_board_device_verify/evidence/flash_and_backup.json:15-18,31-34` 的备份尺寸/SHA、verify-backup PASS、四段 Hash verified 与分区偏移 `0x310000`；真板事件未重跑。
- AC-0002：TICK-VALID，trust_prior。`state=valid` 与尾缀派生链经 `evidence/flash_and_backup.json:6-9` 及 `evidence/cdc_verify.txt:4` 核实，手机扫描项按偏差登记处理、补验承接 t0164，未冒充已观察。
- AC-0003：TICK-VALID，trust_prior。依赖 `docs/tasks/t0152_factory_board_device_verify/evidence/cdc_verify.txt:3-5` 裸 hello/ota_info/status 回执，BLE 加密链路不可达已诚实标注、补验承接 t0164。
- AC-0004：TICK-VALID，re_verified。reviewer 全文检索 `evidence/` 三文件无令牌口令明文，脱敏归档维持。

coverage = 1 / 4
建议合并前人工抽查 trust_prior 项

verdict: PASS
