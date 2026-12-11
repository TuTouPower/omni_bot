# Task spec

## 背景

- 现象：t0171 真机补验时，旧包 `com.aiou.agent` 通过 `POST /v1/backup/export` 导出的备份（826 字符）导入新包 `com.obot.app` 的 `POST /v1/backup/import` 返回 400 `BACKUP_REJECTED`。备份外层 JSON 实测 `format=aiou-agent-backup-v1`。
- 影响：改名（t0163）前的备份文件在新包中不可导入。用户 2026-12-11 裁定：不做旧格式兼容设计（AGENTS 开发铁律「零兼容性负担」），代码保持单一 `obot-agent-backup-v1` 格式、零改动；旧格式备份不支持是设计决定而非待修缺陷，迁移走等价重建（t0171 已按 AC-0002 回退验三项配置一致）。
- 根因：`src/app/src/main/java/com/obot/app/agent/agent_backup.kt:15` 的 `FORMAT` 常量在 t0163 改名时由 `aiou-agent-backup-v1` 改为 `obot-agent-backup-v1`，`open()` 严格相等校验、无旧格式接受；底层 PBKDF2+AES-GCM 与载荷结构改名未变，唯一不兼容点就是该格式串。已扫同类：全仓 `agent-backup` 格式串仅此一处对外部持久化数据（其余为测试夹具硬编码与导出文件名），无第二个位点。
- 测试缺口：无。零兼容裁定后无代码变更点，不补旧格式兼容向量；现有新格式往返测试与决定一致。
- 线索：本草稿仅留根因追溯，t0171 收尾时以 `obsolete` drop（旧备份不支持＝设计决定，不立兼容修复）。证据见 t0171 `evidence/device_verify.json` ac0002_backup 与 `agent_backup.kt:15,32-36`。
