---
tid: "t0188"
slug: "unify_notification_grant_source"
title: "统一通知使用权授予判定源（UI 与 API 同源）"
kind: "bug"
created_at: "2026-12-12T17:11:55+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0188_unify_notification_grant_source"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "e4728731ee68c9165d081e6dfeda47e0d2689fd0"
spec_source_sha: "e4728731ee68c9165d081e6dfeda47e0d2689fd0"
depends_on: ""
conflicts_with: ""
note: "来源 t0187_code_f0001：UI 以已启用通知监听包集合判定 notification_listener，API 以 ObotNotificationListenerService.isConnected() 判定；服务绑定完成窗口内两端状态可不一致。需在 registry 层收敛单一探针并双端测试锁定。"
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-12T17:45:22+08:00 | promoted: draft -> todo (review_level=full)
- 2026-12-12 | 单源探针落地：新增 `api/permission_grant_probe.kt`（`AndroidPermissionGrantProbe`，特殊分派只此一份，MANAGE 动态调宿主 checker 并 runCatching 兜底、通知走服务连接态）；API 运行时删自备 when 改委托；UI 删 EnvironmentProbe 与监听包集合判定，全部条目统一走注册表谓词。
- 2026-12-12 | 测试更新：假探针改为新接口（含特殊分派复刻），负例改为「服务未连接」窗口；新增双端一致性用例（同一探针下 UI 与注册表逐项相等）与探针平台分派用例（连接态委托、checker 动态切换）。
- 2026-12-12 | 真机一致性：魅族重装后一键自愈重绑无障碍，`/v1/permissions` 的 notification_listener=true 与权限中心行「已授予」一致；红米同批安装成功。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-12T17:52:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0188_code_f0001|minor|已修|运行时 isAllFilesAccessGranted 改走同一探针，checker 异常失败模式与状态视图一致（按未授予兜底）|src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt|
|t0188_code_f0002|minor|已修|同上修复使 Manifest 导入恢复实际引用，死导入消除|src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt|
|t0188_test_f0001|minor|已修|探针连接态用例补 buildService 连接/断开双向断言，杀常量与捷径变异|src/app/src/test/java/com/obot/app/ui/permission_center_ui_test.kt|

### Round 2 (2026-12-12T17:59:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0188_test_f0002|minor|已修|断开复位移入 finally（runCatching 兜底），断言失败不残留静态连接态|src/app/src/test/java/com/obot/app/ui/permission_center_ui_test.kt|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：`test_cmd` 全量通过（`pytest tests/unit` 486 passed/1 skipped、App 与 testapp 单测 + assemble/package/lint 成功、模板契约 416 passed）；定向重跑 PermissionCenter\* 与权限框架/运行时/API 全表面相关类全绿
- 黑盒：双机 release 安装（魅族 speed、红米 speed-profile）；魅族经转发查 `/v1/permissions` notification_listener=true 与权限中心行「已授予」一致，contacts/sms/files 两端同源判未授予
- review：full 三轮双路 PASS（Round 1/2 共 3 条 minor 全部修复并复核消除，Round 3 零新发现）
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 授予判定收敛单一探针，API 与 UI 同读连接态；已启用未绑定的瞬态窗口两端一致判未授予。闭环 t0187_code_f0001 遗留。

### 长期文档闭环

在 active spec 的 front matter `tasks` 清单中登记当前 tid（`task.py specs --json`）；无长期 spec 变更时写 `- specs_index: not_applicable: 具体原因`。正式 spike 须有 report、现存 finding、采纳结论、后续 tid 或无需后续理由；finish 会检查这些引用。
