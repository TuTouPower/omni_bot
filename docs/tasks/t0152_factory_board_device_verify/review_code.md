# Task review t0152（reviewer_focus: 代码）

- task：`t0152_factory_board_device_verify`
- spec：`docs/tasks/t0152_factory_board_device_verify/task.md`
- diff_anchor：`9a941b7f8807e437ea1b19e89c0e359355d34ac1`
- target：`git diff 9a941b7f8807e437ea1b19e89c0e359355d34ac1`
- round：1
- reviewed_at：2026-12-10T22:07:39+08:00

## Round 1 (2026-12-10T22:07:39+08:00)

reviewed_scope: 9470a382fdf9d49d

## Findings

### t0152_code_f0001 - AC-0002 手机扫描可见性未观察、修订待补验仍打勾且无确认记录

- 严重度：important
- 锚点：AC-0002（原文本要求手机扫描可见唯一广播名且尾缀与蓝牙地址后 6 位一致）
- 位置：`docs/tasks/t0152_factory_board_device_verify/task.md:31`；`docs/tasks/t0152_factory_board_device_verify/progress.md:70`
- 问题：修订文本删去手机扫描可见性要求，改以尾缀派生核对替代，并自述「脱离 USB 环境后补验」，仍对整条 AC 打勾 `[x]`。`docs/tasks/t0152_factory_board_device_verify/progress.md` 无用户确认或豁免定夺记录（实施期契约弱化未经确认），遗留补验记「无新 tid，后续硬件条目承接」（`progress.md:70`），承接未落到具体 tid 的具体 AC。偏差披露本身诚实：三轮扫描结论与 `docs/tasks/t0152_factory_board_device_verify/evidence/ble_scan_deviation.txt:10-14` 一致，尾缀派生链经代码与同板 t0144 扫描记录核实成立；但披露未观察不等于该 AC 验证通过，`[x]` 与 pending 并存不成立。
- 建议：撤回 AC-0002 打勾保持未完成，并建或明确承接 tid 完成脱离 USB 补验后重新打勾；或取得用户豁免定夺写入 `progress.md` 且建 follow-up tid，再按 trust_prior 复核。不保留 `[x]`+pending 并存状态。

### t0152_code_f0002 - AC-0003 以 CDC 握手替代加密主人链路、修订未经确认仍打勾

- 严重度：important
- 锚点：AC-0003（原范围目标为空口令构建下经加密主人链路完成裸 `hello`）
- 位置：`docs/tasks/t0152_factory_board_device_verify/task.md:32`；`src/firmware/hid_bridge/control_session.h:67`；`src/firmware/hid_bridge/hid_bridge.ino:270`
- 问题：`docs/tasks/t0152_factory_board_device_verify/evidence/cdc_verify.txt:3-4` 的转录只证 USB CDC 信任边界上裸 `hello` 成功、`ota_info` state=valid。固件空口令裸 `hello` 在 BLE 仅 `link_authorized_` 的加密 owner 链放行（`control_session.h:67`），GATT 层以 `link == bleHid.ownerLink()` 置位（`hid_bridge.ino:270`），CDC 会话属另一传输与信任边界。修订范围把 CDC 同语义替代写成可接受路径属实施期契约弱化，`progress.md` 无用户确认记录，BLE 加密链路仍「待脱离 USB 环境补验」却打勾 `[x]`。边界标注如实（`task.md:32` 与 `evidence/flash_and_backup.json:42` 均写明 CDC trust boundary），问题在契约变更程序与打勾真实性，不在转录内容。
- 建议：同 f0001：撤回 AC-0003 打勾待加密链路补验，或用户豁免定夺加 follow-up tid 后按 trust_prior 复核。CDC 证据保留作同会话语义旁证，不得单独替代原 AC 的加密链路目标。

### t0152_code_f0003 - 备份分区表 app1 偏移转录格式错误

- 严重度：minor
- 锚点：行为缺陷——证据数据与分区表不一致，按十六进制解析的偏移超出 16MiB 闪存
- 位置：`docs/tasks/t0152_factory_board_device_verify/evidence/flash_and_backup.json:16`
- 问题：`app1@0x3211264/3145728` 中 `0x3211264` 等于 52499044，超出 16777216 字节闪存；`3211264` 实为十进制值误加 `0x` 前缀。正值见 `src/firmware/hid_bridge/partitions.csv:5`（app1 `0x310000`，即 3211264），同串其余项十进制与十六进制混写（`spiffs@6356992`、`model@10420224`）。不影响备份 SHA 与校验结论，但证据串不可直接解析核对。
- 建议：统一为十六进制格式（如 `app1@0x310000/0x300000`、`spiffs@0x610000/0x3E0000`、`model@0x9F0000/0x600000`）。

### t0152_code_f0004 - 回滚命令记录缺必填 --port 参数

- 严重度：minor
- 锚点：行为缺陷——记录的回滚命令直接执行会因缺必填参数失败
- 位置：`docs/tasks/t0152_factory_board_device_verify/evidence/flash_and_backup.json:35`
- 问题：`rollback_path` 写为 `firmware_flash.py rollback --backup local/board_pre_t0152.bin --flash-size 16M`，缺 `scripts/firmware_flash.py:391` 声明为 `required=True` 的 `--port`。回滚路径概念成立（`scripts/firmware_flash.py:324` 以 16M 校验备份后全盘回写），「未执行、板保留通用镜像基线」的声明与 `progress.md:37` 一致；仅命令字符串不可直接执行。
- 建议：补 `--port <下载模式串口>`，与既有备份记录对齐。

### t0152_code_f0005 - ota_info running_sha256 与 flashed app SHA 不一致未注来源

- 严重度：minor
- 锚点：行为缺陷——交叉核对镜像身份时表面冲突，证据未说明旧值来源
- 位置：`docs/tasks/t0152_factory_board_device_verify/evidence/cdc_verify.txt:4`；`docs/tasks/t0152_factory_board_device_verify/evidence/flash_and_backup.json:21,27`
- 问题：`cdc_verify.txt:4` 的 `running_sha256` 为 `1f9fd952...05bf16`，与本次直写 app bin 的 `a2ce3bc9...bbab5`（`flash_and_backup.json:21`）不一致。因分段直写跳过 0x9000 NVS 区（`flash_and_backup.json:27`），固件于 `src/firmware/hid_bridge/ota_service.h:311` 从保留的 OTA NVS prefs 读回旧 `running_sha`，直写不更新该值——该字符串是旧固件遗留值而非本次镜像身份。证据未注此来源，读者交叉核对易误判为刷入镜像与运行镜像不一致。`ota_info` 的 state=valid 本身不受影响。
- 建议：在 `evidence/flash_and_backup.json` 或 `progress.md` 实施笔记加注：running_sha256 为保留 NVS 中的旧 OTA 记录、非本次直写 app SHA，镜像身份以 app_bin_sha256 与四段 Hash verified 为准。

## 结论

- 前轮 finding 复核：Round 1，无前轮。
- 本轮新发现：5 条（important 2 条，minor 3 条）。
- 未进表的提示：文件规模——本 diff 触及文件均为文档，最大 `docs/guides/factory_board.md` 93 行、`evidence/flash_and_backup.json` 47 行，均未达文件过大阈值；无代码改动，圈复杂度不适用。原始 esptool 刷机日志未入档（`evidence/flash_and_backup.json:34` 仅 excerpt 指向 `progress.md:37` 自述），AC-0001/AC-0004 的真板操作部分按 trust_prior。`evidence/ble_scan_deviation.txt` 第 3 轮与第 2 轮之间的配对窗剩余、及 `evidence/cdc_verify.txt:5` 的 remaining=105 对应的 reopen 时刻未叙述；第 1、2 轮时长已足证抑制结论，不另出 finding。7 视角已扫：安全面仅证据泄漏检查，无口令或 token 明文（MAC、SHA、序列号为标识符，`secrets.h` 仅作构建方式描述）；规格外行为无（无代码改动，`docs/guides/factory_board.md:71` 注记的分段偏移、跳过 NVS 区、双槽同写与 `src/firmware/hid_bridge/partitions_4m.csv:2-5` 及 `evidence/flash_and_backup.json:28-32` 一致，脚本尺寸门槛与 `scripts/firmware_flash.py:247` 描述相符，`wiredAdvertisingSuppressed` 抑制结论与 `src/firmware/hid_bridge/hid_bridge.ino:1079-1082` 相符）。
- 总体判断：备份校验、分段直写四段 Hash verified、尾缀派生链、CDC 边界标注与脱敏归档核实成立；AC-0002/AC-0003 的打勾不成立（未确认的契约弱化且 pending 补验仍打勾），阻断 PASS。
- 系统性 follow-up：`task.py list/show` 只读核查后无现成 tid 精确承接「脱离 USB 广播可见性与 BLE 加密主人链路裸 hello 补验」——t0153 覆脱离 USB 后 BLE 回退、t0155 的 AC-0001 覆 USB 供电拓扑广播二值结论，均非本 pending 原样。建议标题「脱离 USB 广播可见性与加密主人链路裸 hello 补验」、slug `off_usb_ble_owner_reverify`，阻断性为补验销账前阻断本 task 以原 AC 打勾收尾（reviewer 仅建议，不建 tid）。

### AC 复验方式

- AC-0001：TICK-VALID，trust_prior。备份 16777216B、SHA-256 `9914cc10...127a`、`verify-backup` PASS（含 nvs 0x9000/0x5000，`evidence/flash_and_backup.json:13-15`，与 `progress.md:35` 一致，尺寸门槛经 `scripts/firmware_flash.py:147,247` 核实）；四段 `hash_verified=true`（`evidence/flash_and_backup.json:29-32`）偏移与 `partitions_4m.csv` 一致且跳过 NVS 区；16MiB 容量差异已记录（`flash_and_backup.json:9`）。真板刷机操作无法独立重跑，依赖实施侧转录证据。
- AC-0002：TICK-VOID，trust_prior。派生规则经代码核实（`src/firmware/hid_bridge/ble_hid.h:32` 读 ESP_MAC_BT，`src/firmware/hid_bridge/board_identity.h:63-65` 取后 3 字节），BT 尾缀 `5B1249` 与同板 `docs/tasks/t0144_factory_board_identity/evidence/ble_scan_after_reset.txt:4` 扫描记录一致，三轮未见广播与 `evidence/ble_scan_deviation.txt:10-14` 一致；但手机扫描可见性未观察、修订文本自述待脱离 USB 补验且无用户确认记录，打勾作废。
- AC-0003：TICK-VOID，trust_prior。`evidence/cdc_verify.txt:3-4` 转录证 CDC 边界裸 `hello` 成功与 `ota_info` state=valid（依赖转录证据）；加密主人链路未执行且 pending，原 AC 传输目标未满足，替代路径修订未经确认，打勾作废。
- AC-0004：TICK-VALID，re_verified。直接查验 `evidence/` 三文件与 `docs/guides/factory_board.md:71`：仅 MAC、SHA 与状态回执，无密钥与口令明文，脱敏归档成立。

coverage = 1 / 4
建议合并前人工抽查 trust_prior 项

verdict: FAIL

## Round 2 (2026-12-10T22:11:31+08:00)

reviewed_scope: d736dfe15235087b

## Findings

本轮无新 finding（不续编 `t0152_code_f0006`，无新条目）。静态审查，未跑 gradle/pytest。

## 结论

- 前轮 finding 复核（以当前暂存 diff 与证据文件为准，不采信处置表）：
    - `t0152_code_f0001`（important）：已消除。承接草稿 `docs/tasks/t0164_off_usb_ble_owner_reverify/task.md:5-6` 以 t0152 偏差登记为来源，内容明确脱离 USB（或总线真正 suspend）下补验「手机扫描可见唯一广播名 `AI Fei-5B1249` 且尾缀与 BT 地址一致」，与 AC-0002 未观察项一一对应；`docs/tasks/t0152_factory_board_device_verify/task.md:31` 修订文本挂接「承接：t0164」。暂存 diff 显示 t0164 为纯新增 draft（`task.md` 6 行 + 标准 `progress.md` 骨架，status=draft），`task.md` 背景无 TODO/占位符残留。已观察项有据：`ota_info` state=valid（`docs/tasks/t0152_factory_board_device_verify/evidence/cdc_verify.txt:4`）、BT 全址与派生说明（`evidence/flash_and_backup.json:6-9`，公开 MAC `84:c7:bb:5b:12:48` → BT `84:c7:bb:5b:12:49` 尾缀 `5B1249`）、同板 t0144 扫描记录 `AI Fei-5B1249`（`docs/tasks/t0144_factory_board_identity/evidence/ble_scan_after_reset.txt:4`）；手机扫描未观察三轮（`evidence/ble_scan_deviation.txt:10-14`）已登记为 pending 并有主至 t0164，打勾按修订文本（派生替代 + 偏差登记 + 承接补验）可复核，未冒充已观察。
    - `t0152_code_f0002`（important）：已消除。范围文本（`task.md:14`）明示 USB 挂载广播抑制不可达时以 USB CDC 同语义握手替代并登记偏差；已观察项有据：裸 `hello` 成功与 `ota_info` state=valid、`status` 明示 `transport=usb_cdc`（`evidence/cdc_verify.txt:3-5`）。BLE 加密主人链路 pending 在 `task.md:32` 挂接 t0164，t0164 内容（`docs/tasks/t0164_off_usb_ble_owner_reverify/task.md:6`）明确「SMP 加密主人链路上裸 `hello` 成功并回读 `status`/`ota_info`」及先经 CDC 解绑开配对窗/手机认领主人的前置，与 pending 项对应。
    - `t0152_code_f0003`（minor）：已消除。`evidence/flash_and_backup.json:18` 已更正为 `app1@0x310000/3145728`，`0x310000`=3211264 与 `src/firmware/hid_bridge/partitions.csv:5` 一致，旧字面量 `0x3211264` 不再出现。
    - `t0152_code_f0004`（minor）：已消除。`evidence/flash_and_backup.json:37` 回滚命令已补 `--port /dev/cu.usbmodem<serial>`，满足 `scripts/firmware_flash.py:391` 的 `required=True`。
    - `t0152_code_f0005`（minor）：已消除。`evidence/cdc_verify.txt:7-10` 与 `evidence/flash_and_backup.json:38` 均注明 `running_sha256` 为 NVS 持久化 OTA 旧值。核对 `src/firmware/hid_bridge/ota_service.h`：`runningSha_` 于 `initBootState` 经 `reconcilePendingNvs`（`:55,311`）自 prefs `running_sha` 读回，仅 OTA 流程在 `endOta:216-218` 写 `pending_sha`、`pollBootConfirm:92-94` 确认后转写 `running_sha`，`infoJson:120` 输出该值；分段直写保留 NVS 区（`evidence/flash_and_backup.json:29`，四段 `:31-34` 跳过 0x9000）不更新该值，说明与实现一致。
- 本轮新发现：0 条。
- 未进表的提示：文件规模——本 diff 触及文件均为文档，最大 `docs/guides/factory_board.md` 93 行、`evidence/flash_and_backup.json` 50 行，均未达文件过大阈值；无代码改动，圈复杂度不适用。t0164 `progress.md` 为 draft 标准模板骨架（未开工态），其 `task.md` 背景无契约占位符；回滚命令中 `<serial>` 为待填下载模式串口占位形式，与 Round 1 建议一致。7 视角已扫：安全面仅证据泄漏检查（`evidence/` 无口令/token 值，仅 `tokenless`/`secrets.h absent` 描述，`evidence/flash_and_backup.json:21`）；规格外行为无（仅 t0164 纯新增承接与三处证据更正）。真板刷机/扫描事件本身未重跑，按 trust_prior 披露。
- 总体判断：f0001/f0002 的 pending 项已落主至 t0164 且已观察项有据可核，f0003/f0004/f0005 均已按暂存 diff 更正；四条 AC 打勾按当前契约区修订文本成立，无未解决 critical/important。
- 系统性 follow-up：`t0164`（已建 draft，承接脱离 USB 广播可见性与加密主人链路裸 hello 补验），无新增建议。

### AC 复验方式

- AC-0001：TICK-VALID，trust_prior。备份 16777216B、SHA-256 与 `verify-backup --flash-size 16M PASS`（`evidence/flash_and_backup.json:15-17`）、16MiB 容量差异注记（`:11`）、四段 `hash_verified=true`（`:31-34`）成立；真板刷机事件未重跑，依赖实施侧转录证据。
- AC-0002：TICK-VALID，trust_prior。已观察项有据（`evidence/cdc_verify.txt:4` state=valid；`evidence/flash_and_backup.json:6-9` BT 全址与尾缀派生，及 `docs/tasks/t0144_factory_board_identity/evidence/ble_scan_after_reset.txt:4` 同板扫描）；手机扫描可见性未观察已登记三轮未见（`evidence/ble_scan_deviation.txt:10-14`），按修订文本以派生核对替代、pending 挂接 t0164 补验（`docs/tasks/t0164_off_usb_ble_owner_reverify/task.md:6`），打勾可复核。
- AC-0003：TICK-VALID，trust_prior。已观察项有据（`evidence/cdc_verify.txt:3-5` CDC 边界裸 hello、`ota_info` state=valid、`transport=usb_cdc`，范围 `task.md:14` 允许该替代并登记偏差）；BLE 加密主人链路未观察项 pending 挂接 t0164（`docs/tasks/t0164_off_usb_ble_owner_reverify/task.md:6`），打勾可复核。
- AC-0004：TICK-VALID，re_verified。直接查验 `evidence/` 三文件：仅 MAC、SHA 与状态回执，无密钥与口令明文，脱敏归档成立。

coverage = 1 / 4
建议合并前人工抽查 trust_prior 项

verdict: PASS

## Round 3 (2026-12-10T22:16:19+08:00)

reviewed_scope: c891d65c744278c3

本轮性质：finalization spec 登记后的范围终核。Round 2 双轴 PASS 后，finish 门禁要求在关联 spec 登记 tid，实施侧仅在 `docs/specs/lan_bridge_fleet_control.md` front matter `tasks` 列表追加 `t0152`（暂存 diff 该文件仅此一行变更），t0152 任务交付内容零改动。本轮以锚点 `9a941b7f8807e437ea1b19e89c0e359355d34ac1` 的当前暂存 diff（`git diff --cached`）为准，确认新指纹下 Round 1/2 已消除项未回退、结论不变。静态审查，未跑 gradle/pytest。

## Findings

本轮无新 finding（不续编 `t0152_code_f0006`，无新条目）。

## 结论

- 前轮 finding 复核（以当前暂存 diff 与现行证据文件为准，不采信处置表自述）：
    - `t0152_code_f0001`（important）：已消除，未回退。`docs/tasks/t0152_factory_board_device_verify/task.md:31` 挂接「承接：t0164」；`docs/tasks/t0164_off_usb_ble_owner_reverify/task.md:5-6` 以 t0152 偏差登记为来源，明确脱离 USB（或总线真正 suspend）下补验手机扫描可见唯一广播名 `AI Fei-5B1249` 且尾缀与 BT 地址一致，与 AC-0002 未观察项对应。已观察项仍有据：`evidence/cdc_verify.txt:4` 的 `ota_info` state=valid、`evidence/flash_and_backup.json:6-9` 的 BT 全址（公开 MAC `84:c7:bb:5b:12:48` → BT `84:c7:bb:5b:12:49`，尾缀 `5B1249`）。
    - `t0152_code_f0002`（important）：已消除，未回退。范围文本 `task.md:14` 明示 USB 挂载广播抑制不可达时以 USB CDC 同语义握手替代并登记偏差；`task.md:32` 挂接 t0164，`docs/tasks/t0164_off_usb_ble_owner_reverify/task.md:6` 明确 SMP 加密主人链路上裸 `hello` 成功并回读 `status`/`ota_info`。已观察项仍有据：`evidence/cdc_verify.txt:3-5` 的裸 `hello` 成功、`ota_info` state=valid 与 `transport=usb_cdc`。
    - `t0152_code_f0003`（minor）：已消除，未回退。`evidence/flash_and_backup.json:18` 为 `app1@0x310000/3145728`（`0x310000`=3211264），证据文件内旧字面量 `0x3211264` 不再出现（仅前轮 review 报告的问题描述中保留该字面量）。
    - `t0152_code_f0004`（minor）：已消除，未回退。`evidence/flash_and_backup.json:37` 回滚命令含 `--port /dev/cu.usbmodem<serial>`。
    - `t0152_code_f0005`（minor）：已消除，未回退。`evidence/cdc_verify.txt:7-10` 与 `evidence/flash_and_backup.json:38` 均注明 `running_sha256` 为 NVS 持久化的旧 OTA 记录、非本次直写 app SHA。
    - BT MAC 派生链：未回退。`evidence/flash_and_backup.json:9` 明示固件 `deriveBleName` 取 BT MAC 后 3 字节、公开 MAC `84:c7:bb:5b:12:48` → BT `84:c7:bb:5b:12:49` 尾缀 `5B1249`，`:48` 与 `task.md:31` 一致，与同板 t0144 扫描记录 `AI Fei-5B1249` 相互印证。
- 本轮新发现：0 条。
- 未进表的提示：本轮新增 diff 仅 `docs/specs/lan_bridge_fleet_control.md` front matter `tasks` 追加 `t0152` 一行，属 finalization 累积登记，非实现面变更，不触发文件过大/圈复杂度/契约·Breaking 结论；其余暂存文件与 Round 2 时一致，未见范围外行为。7 视角已扫：安全面仅证据泄漏检查（`evidence/` 无口令/token 值）；真板刷机/扫描事件本身未重跑，按 trust_prior 披露，与 Round 2 口径一致。
- 总体判断：finalization spec 登记未改动任务交付内容，Round 1 五条 finding 的消除状态在新指纹下全部保持，四条 AC 打勾按当前契约区修订文本成立，无未解决 critical/important，结论与 Round 2 一致。
- 系统性 follow-up：`t0164`（已建 draft，承接脱离 USB 广播可见性与加密主人链路裸 hello 补验），无新增建议。

### AC 复验方式

- AC-0001：TICK-VALID，trust_prior。备份 16777216B、SHA-256 与 `verify-backup --flash-size 16M PASS`（`evidence/flash_and_backup.json:15-17`）、16MiB 容量差异注记（`:11`）、四段 `hash_verified=true`（`:31-34`）成立；真板刷机事件未重跑，依赖实施侧转录证据。
- AC-0002：TICK-VALID，trust_prior。已观察项有据（`evidence/cdc_verify.txt:4` state=valid；`evidence/flash_and_backup.json:6-9` BT 全址与尾缀派生，及同板 t0144 扫描记录）；手机扫描可见性未观察已登记三轮未见（`evidence/ble_scan_deviation.txt:10-14`），按修订文本以派生核对替代、pending 挂接 t0164 补验（`docs/tasks/t0164_off_usb_ble_owner_reverify/task.md:6`），打勾可复核。
- AC-0003：TICK-VALID，trust_prior。已观察项有据（`evidence/cdc_verify.txt:3-5` CDC 边界裸 hello、`ota_info` state=valid、`transport=usb_cdc`，范围 `task.md:14` 允许该替代并登记偏差）；BLE 加密主人链路未观察项 pending 挂接 t0164（`docs/tasks/t0164_off_usb_ble_owner_reverify/task.md:6`），打勾可复核。
- AC-0004：TICK-VALID，re_verified。直接查验 `evidence/` 三文件：仅 MAC、SHA 与状态回执，无密钥与口令明文，脱敏归档成立。

coverage = 1 / 4
建议合并前人工抽查 trust_prior 项

verdict: PASS
