# Task review t0171（reviewer_focus: 代码）

- task：`t0171_obot_device_migration_verify`
- spec：`docs/tasks/t0171_obot_device_migration_verify/task.md`
- diff_anchor：`fbadbea39b3488069111bef7f94b2f694960b7f2`
- target：`git diff fbadbea39b3488069111bef7f94b2f694960b7f2`
- round：1
- reviewed_at：2026-12-11T18:51:41+08:00

reviewed_scope: ce61c797fb1064e4

## Findings

无。

## 结论

- 本轮新发现：0 条。
- 未进表的提示：diff 仅文档与 evidence（`evidence/device_verify.json` 91 行、`task.md`/`progress.md`、`docs/blueprint/testing.md` 与 spec tasks 清单各一行结论登记，及旁支 draft `t0173` 两文件），无生产代码/测试源码触及，文件过大与圈复杂度标准无命中项、不适用；安全面已扫——evidence 未记口令/固件 token，所记 `device_id` 为 mDNS 广播标识、备份与固件 sha256 为校验值，无凭证落盘；范围面已扫——无卸载/清数据记录，Flyme 按应用 USB 安装授权经用户授权置位与旧包一次 force-stop（仅停进程、evidence 已披露）均未记录为数据写入，留 trust_prior 抽查。git status 无 reviewer 不可见的未跟踪交付文件（新文件已 intent-to-add 并出现在 diff 中）。
- 总体判断：无生产代码变更符合非范围约束；五条 deploy AC 的 evidence 记录与代码面事实（备份格式严格校验、版本常量、健康/发现端点、OTA NVS 账本语义）逐项一致，AC-0002 导入被拒后走契约回退重建三字段并登记偏差，全部打勾成立。
- 系统性 follow-up：备份 legacy format 已有 `t0173` 承接根因追溯（本 diff 旁支 draft；主会话裁定兼容方向撤回、`t0173` 收尾时 drop），无新增建议。

### AC 复验方式

- AC-0001：TICK-VALID，trust_prior。安装成功、pm_path 与版本回读见 `docs/tasks/t0171_obot_device_migration_verify/evidence/device_verify.json:15`，versionName 0.3.0/versionCode 3 与 `src/app/build.gradle.kts:21` 一致，旧包数据未触碰依赖 evidence 记录。
- AC-0002：TICK-VALID，trust_prior。原口令不可恢复已登记、由旧包同源重导出（826 字符）后导入被拒，根因经 `src/app/src/main/java/com/obot/app/agent/agent_backup.kt:35` 格式严格相等校验核实，回退重建三字段与 t0163 `settings_before` 一致见 evidence `:40` 起，偏差与原因已登记、记忆等其余字段迁移待 `t0173` 已披露。
- AC-0003：TICK-VALID，trust_prior。health 200、`_obot._tcp` 发现与 `find_devices.sh` 探活同见设备 `MEIZU20-23B8`（与旧包身份可区分）见 evidence `:52` 起，端点与服务类型和 `src/app/src/main/java/com/obot/app/api/lan_discovery.kt:33` 一致。
- AC-0004：TICK-VALID，trust_prior。全盘备份校验 PASS 见 evidence `:70`，preserve-nvs 刷 unified 后 ota_info 版本 0.5.0 非空且与所刷固件一致、app0 回读 sha256 等于目标镜像见 evidence `:82`，`running_sha256` 为 NVS 账本旧值（直刷不更新）的说明与 `src/firmware/hid_bridge/ota_service.h:92` 语义一致。
- AC-0005：TICK-VALID，trust_prior。`pm list packages` 回读含 `com.aiou.agent` 见 evidence `:88`，无卸载/清数据记录，force-stop 仅停进程的披露见 evidence `:89`。

coverage = 0 / 5

建议合并前人工抽查 trust_prior 项。

verdict: PASS
