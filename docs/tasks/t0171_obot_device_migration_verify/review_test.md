# Task review t0171（reviewer_focus: 测试）

- task：`t0171_obot_device_migration_verify`
- spec：`docs/tasks/t0171_obot_device_migration_verify/task.md`
- diff_anchor：`fbadbea39b3488069111bef7f94b2f694960b7f2`
- target：`git diff fbadbea39b3488069111bef7f94b2f694960b7f2`
- round：1
- reviewed_at：2026-12-11T18:51:39+08:00

reviewed_scope: ce61c797fb1064e4

## Findings

### t0171_test_f0001 - AC-0002 打勾仅由回退条款支撑，主导入路径未验证

- 严重度：minor
- 锚点：AC-0002
- 位置：`docs/tasks/t0171_obot_device_migration_verify/evidence/device_verify.json:34-49`；`src/app/src/main/java/com/obot/app/agent/agent_backup.kt:35`
- 问题：独立核验确认备份载荷完整可解密（826 字符、sha256 与 evidence 一致、PBKDF2/AES-GCM 解密成功，仅外层 format=`aiou-agent-backup-v1` 被 `agent_backup.kt:35` 严格相等门拒），即回退条件是产品格式门拒导入而非备份文件或口令本身不可恢复。evidence 已如实登记 400 拒收、根因、等价重建范围与 t0173 后续，未伪报导入成功；AC-0002 枚举三字段（api_enabled/8765/risk_guard_enabled）经原始 settings 回读与 t0163 基线逐项一致。但打勾成立范围限于回退条款「导入不可用时重建同等配置并登记偏差」，主条款「导入加密备份后配置保留」从未实证，含记忆等字段的完整迁移仍待 t0173 修复后人工重放导入验证。
- 建议：t0173 验收时回填主导入路径实证（旧格式备份导入成功 + 三字段及可迁移字段回读）；本轮不阻断，evidence 偏差登记已满足回退条款的登记要求。

### t0171_test_f0002 - 提交证据仅摘要 JSON，原始回读件留 gitignored scratch

- 严重度：minor
- 锚点：AC-0001、AC-0003、AC-0005（可测试性声明以回读落盘 evidence/ 替代自动测试）
- 位置：`docs/tasks/t0171_obot_device_migration_verify/evidence/device_verify.json:10-17,52-56,87-90`
- 问题：入库证据只有单份摘要转录；原始回读件（settings_before/after/final、mdns_browse 输出、find_devices 探活输出、app0 读回、备份校验 meta）仅存 worktree `.scratch/t0171/`（gitignored，不随 diff 交付）。本轮 reviewer 可在 scratch 原地复算哈希与逐项核对，但合并后仓库内无法复审，AC-0001 的 pm path/版本、AC-0003 的 health 200、AC-0005 的 pm list 均为转录值无原始件。
- 建议：后续真机补验将原始回读输出（pm/dumpsys、health 响应、探活输出）以脱敏小文件随 evidence 入库；本轮 AC-0001/0003/0005 按 trust_prior 披露，不阻断。

## 结论

- 改测方向复核：无。diff 无测试文件，零生产代码与测试改动；危险模式扫描（恒真断言、删/反转 expect、`.skip`/`.only`、静默错误、mock 误用、条件跳过、阈值掩盖）无命中。
- 本轮新发现：2 条（均为 minor）
- 未进表的提示：AC-0004 的 ota_info 版本在刷前刷后同为 0.5.0（通用镜像与 unified 版号相同），单凭版本字段区分能力弱，实际判据靠 max_bytes 版式变化与 app0 读回哈希，本轮已独立复算后者；AC-0005「加密状态未被改动」以 AC 自带 pm list 方法验收，旧包设置专项回读可作可选加强。
- 总体判断：5 条 deploy AC 均有真实、非恒真、非 mock 的替代验证支撑；AC-0002 的回退适用与偏差登记透明且三字段回读独立核实，AC-0004 的 running_sha 旧值解释经 `src/firmware/hid_bridge/ota_service.h:92-94,120,311-324` 代码核实成立（NVS running_sha 仅 OTA 会话 pending_sha 或 reconcile 更新，USB preserve-nvs 直刷不更新）。仅 minor 遗留，PASS。
- 系统性 follow-up：`t0173`（已在本 diff 登记为 draft，备份旧格式兼容），无新增建议。

### AC 复验方式

- AC-0001：TICK-VALID，trust_prior。evidence 记录 pm_path 与 0.3.0/versionCode 3（`docs/tasks/t0171_obot_device_migration_verify/evidence/device_verify.json:11,15`），无原始 pm 回读件入库，安装动作本身无法独立复跑。
- AC-0002：TICK-VALID，re_verified。独立核验：scratch 备份内层 826 字符 sha256 与 evidence 一致且 PBKDF2/AES-GCM 解密成功、根因门 `src/app/src/main/java/com/obot/app/agent/agent_backup.kt:35` 成立，导入保留当前身份/三字段的合并语义见 `src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt:531-533`；三字段回退重建值与 t0163 settings_before 及原始 settings 回读逐项一致，打勾范围限回退条款（见 t0171_test_f0001）。
- AC-0003：TICK-VALID，trust_prior。发现与探活经 scratch 原始件核实（dns-sd `_obot._tcp` 实例、find_devices 探活命中同一 device_name），health 200 本身仅 evidence 转录（`docs/tasks/t0171_obot_device_migration_verify/evidence/device_verify.json:53-56`）。
- AC-0004：TICK-VALID，re_verified。独立复算：16MiB 全盘备份 sha256 与 meta/evidence 一致且 nvs_compatible=true；app0 读回件 sha256 等于所刷目标镜像 276886c7…2d24，ota_info 版本 0.5.0 与固件一致；running_sha 旧值根因经 ota_service.h NVS 来源核实，不属 AC 判据字段。
- AC-0005：TICK-VALID，trust_prior。pm list 回读含 com.aiou.agent（`docs/tasks/t0171_obot_device_migration_verify/evidence/device_verify.json:88`），全程无卸载/清数据为过程主张，加密状态未被改动无独立回读件。

coverage = 2 / 5

建议合并前人工抽查 trust_prior 项。

verdict: PASS
