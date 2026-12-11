---
tid: "t0171"
slug: "obot_device_migration_verify"
title: "obot 新包真机迁移与固件 meta 一致性补验"
kind: "entry"
created_at: "2026-12-11T03:40:00+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0171_obot_device_migration_verify"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "fbadbea39b3488069111bef7f94b2f694960b7f2"
spec_source_sha: "fbadbea39b3488069111bef7f94b2f694960b7f2"
depends_on: ""
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-11T18:32:23+08:00 | promoted: draft -> todo (review_level=full)
- 2026-12-11T18:36+08:00 | 现场复核：手机 Awake、桌面在前台、Wi-Fi adb 已连（魅族 20，192.168.31.78）；旧包 `com.aiou.agent` 进程在跑，`/v1/health` 200，身份与设置（`api_enabled=true`、8765、`risk_guard_enabled=true`、`device_id=1b538e483da5da4a3cbdc1b23c1b96e3`、`device_name=MEIZU20-96E3`）与 t0163 evidence `settings_before` 逐项一致；板在 Mac USB，串口 `cu.usbmodem84C7BB5B12482` 可见。
- 2026-12-11T18:38+08:00 | AC-0002 前置：t0163 原备份口令仅存旧会话 scratch 且当前无留存，改为从仍在运行的旧包重新导出等价备份（同源同数据）：826 字符，sha256=`fcc5bdeafb57ff40e673e481d44d54f5cd98f1844dd03d8f2dd801ffc2c07f26`；备份本体与随机口令只存 worktree `.scratch/t0171/`（0600，不入库），evidence 仅记校验值。
- 2026-12-11T18:39+08:00 | 阻塞：`adb install -r` 新包返回 `INSTALL_FAILED_USER_RESTRICTED`，屏幕无确认弹窗。根因：Flyme 按应用记录 USB 安装授权，`settings get secure usb_install_item_com.obot.app` = `欧宝:0`（未授权），旧包同项 = `欧宝:1`。须用户在开发者选项中授权「欧宝」USB 安装，或明确授权后用 adb 将该项设为 1；恢复入口：主仓 `task.py recovery inspect t0171` 判定 `retry_ready` 后 `recovery resume` 开新 attempt 续跑（备份与口令留存 `.scratch/t0171/`，AC 进度以 evidence/`task.md` 打勾为准）。
- 2026-12-11T18:41+08:00 | 用户授权后 adb 设 `usb_install_item_com.obot.app=欧宝:1` 回读确认，`recovery resume` 开 attempt 2；`adb install -r` 成功（`com.obot.app` 0.3.0/versionCode 3，与旧包共存）。文档化前置 `pm grant WRITE_SECURE_SETTINGS` 后服务自愈绑定（`Bound services: 欧宝画面采集`）；停旧包进程释放 8765（force-stop 不写其配置），新包 UI 开电脑控制后 `/v1/health` 200（`obot-open-api`，新身份 `MEIZU20-23B8`）。
- 2026-12-11T18:42+08:00 | 备份导入被拒 `BACKUP_REJECTED`：根因备份 format=`aiou-agent-backup-v1` 与新包要求 `obot-agent-backup-v1` 不兼容（`agent_backup.kt:15` 改名遗留，载荷加密未变）。按契约不改生产代码，旁支登记 bug 草稿 t0173（legacy format 兼容）；AC-0002 走等价重建回退：新包 `api_enabled=true`/8765/`risk_guard_enabled=true` 与 `settings_before` 一致（设备身份按包独立，导入合并本就保留当前身份）。完整迁移（含记忆等字段）待 t0173 修复后人工重放导入。
- 2026-12-11T18:43+08:00 | AC-0003：`dns-sd` 浏览 `_obot._tcp` 见实例 `MEIZU20-23B8`；`find_devices.sh` 同网段探活发现同一设备。
- 2026-12-11T18:44+08:00 | AC-0004：CDC 摸底当前板 generic-4M（ver 0.5.0，`max_bytes=2031616`，裸 hello）；1200bps 复位进 ROM 后全盘备份 16MiB 校验通过（sha `b3db0cae…993d2`，留 `.scratch/t0171/`）；`firmware_flash.py flash --mode preserve-nvs` 刷 unified（与 APK 内置镜像同 sha `276886c7…2d24`）；刷后鉴权 hello 通过、`ota_info` ver 0.5.0/`max_bytes=3145728`，app0 读回哈希与目标逐字节一致（`running_sha256` 为 NVS OTA 账本旧值、直刷不更新，不作判据）。
- 2026-12-11T18:46+08:00 | 门禁：`pytest tests/unit -q` 484 passed/1 skipped；`verify_apk_flavors.py` standaloneDebug 通过。本任务无生产代码变更，Gradle/Android 单测与构建未重跑（所用 APK 即该次构建产物，结构门禁已独立复核）。
- 2026-12-11T18:51+08:00 | 用户裁定：不需要兼容设计，要最干净的代码，严格按开发铁律。撤回「t0173 修复旧格式兼容」方向：备份保持单一 `obot-agent-backup-v1`、生产代码零改动，旧 `aiou` 格式备份不支持即设计决定（零兼容性负担）；t0173 改为仅留根因追溯并于本任务收尾时 drop（obsolete）。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-11T18:51:41+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0171_test_f0001|minor|撤回|用户 2026-12-11 裁定零兼容、不做旧格式导入，主导入路径不支持旧格式即设计决定；AC-0002 回退条款已覆盖三字段等价重建与偏差登记，不待 t0173 回填|evidence/device_verify.json ac0002_backup|
|t0171_test_f0002|minor|撤回|原始回读件含备份/口令/固件二进制禁止入库；仓内摘要 JSON 含校验值与回读结果，reviewer 已合并前在 scratch 抽查复算（trust_prior 已披露）|evidence/device_verify.json|

code 轴零 finding（`review_code.md`）。

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足（含 AC-0002 回退偏差：旧格式备份导入按零兼容决定不支持，AC 三字段等价重建一致并登记；其余 AC 全量满足）
- 测试：`pytest tests/unit -q` 484 passed、1 skipped；`scripts/verify_apk_flavors.py --variant standaloneDebug --edition standalone` 对在用 APK 产物 PASS。零生产代码变更，Gradle 构建与 Android 单测未重跑（所用 APK 为既有构建产物，结构门禁已独立复核）。
- 黑盒：真机全链见 [`evidence/device_verify.json`](evidence/device_verify.json)（Flyme USB 安装授权置位后安装成功、服务绑定、UI 开电脑控制、health 与 `_obot._tcp` 及探活发现；备份同源重导出后导入因格式串被拒、回退等价重建回读；全盘备份校验后 preserve-nvs 刷 unified、CDC `ota_info` 与 app0 读回哈希核验；旧包保留回读）。
- review：full 双轴 Round 1 PASS（code 零 finding；test 2 条 minor 已处置撤回），指纹 `ce61c797fb1064e4`。
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 改名后真机迁移补验闭环：新包安装与电脑控制可用（health、`_obot._tcp`、探活三通道齐），板固件全盘备份校验后刷至与内置一致的 OBOT unified（app0 读回哈希相等），旧包完整保留。唯一偏差是旧 `aiou` 格式备份不可导入——按用户零兼容裁定定性为设计决定、不做兼容修复；t0173 仅留根因追溯，合并后单独 drop。

### 长期文档闭环

- specs_index：`docs/specs/lan_bridge_fleet_control.md` front matter `tasks` 已补登记 t0171；`docs/blueprint/testing.md` 已同步 t0171 真机结论；无 spike。
