---
tid: "t0158"
slug: "settings_audit_old_value_race"
title: "修复 pointer/theme 设置审计旧值锁外读取竞态"
kind: "bug"
created_at: "2026-12-10T17:41:47+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0158_settings_audit_old_value_race"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "443fff93d373bef0d6ee75f52921582b28255143"
spec_source_sha: "443fff93d373bef0d6ee75f52921582b28255143"
depends_on: ""
conflicts_with: "t0113"
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-10T18:12:39+08:00 | promoted: draft -> todo (review_level=full)
- 设计：`BlePointerPreferenceStore.replacePolicy` 接口默认实现以进程级锁 `BlePointerPreferenceLock` 串行读-改-写并返回旧值，`ThemePreferences.replaceAndApply` 同锁语义；`OpenApiRuntime` 以 `replacePointerPolicy`/`replaceThemeMode`（成功返回锁内旧值、失败 null）替代成对 load/save；本机 UI 保存点（选板策略、主题段控）改走 replace 入口共用临界区。
- 控制器：删除 `patchSettings` 锁外快照；指针/主题替换与审计在控制器 `prefsAuditLock` 临界区内串行，保存失败先补已提交配置字段审计再报错（`appendConfigAudit`）。
- 测试：新增 `settings_audit_concurrency_test.kt`（并发 PATCH 审计链连续、指针/主题保存失败补审计、真实 SharedPrefs 替换链连续性、主题 replace 返回旧值）；定向套件 SettingsAuditConcurrency/ApiFullSurface/OpenApiServer/BlePointerPreference 双变体全绿。全量门禁与黑盒补验见收尾报告。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-10T19:20:00+08:00)

code/test 双审均 PASS，零 finding。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|

Round 1 零 finding。

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：全量门禁通过（exit 0 一轮完整 + 一次双变体单测强制重跑确认）：Python 466 passed/1 skipped；双变体 JVM 单测 bridge 704 / standalone 691 / testapp 19（含新增并发审计 5 例）零失败；lint、双变体 assemble 与 packageBridgeRelease、模板 contract 416 passed/1 skipped 通过；`ReadinessCheckupTest` 一例快速切换在全量并行负载下出现时序 flaky，隔离连跑 2 次与整组强制重跑均通过。
- 黑盒：魅族 20 无线 ADB 安装 worktree bridge APK 后，双 curl 并发 PATCH `pointer_policy=ble_abs/ble_rel` 均 200，`/v1/audit` 指针行序 `auto→ble_abs→ble_rel` 连续、终值一致，验后恢复 `auto/system` 原值；脱敏证据见 `evidence/concurrent_pointer_audit.json`。
- review：Round 1 双审 PASS，双轴零 finding（test 轴 coverage 3/4、code 轴 3/4，AC-0004 trust_prior）。
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 存储层锁内读改写返回真实旧值（指针/主题），运行时接口收窄为 replace 契约，本机 UI 保存共用同一临界区；控制器删除锁外快照，替换与审计在同一临界区串行，保存失败补审计已提交配置字段。
- 遗留：无。

### 长期文档闭环

在 active spec 的 front matter `tasks` 清单中登记当前 tid（`task.py specs --json`）；无长期 spec 变更时写 `- specs_index: not_applicable: 具体原因`。正式 spike 须有 report、现存 finding、采纳结论、后续 tid 或无需后续理由；finish 会检查这些引用。
