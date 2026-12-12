---
tid: "t0187"
slug: "full_ui_visual_redesign_permission_center"
title: "全界面视觉重设计与权限中心前端落地"
kind: "entry"
created_at: "2026-12-12T16:51:10+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0187_full_ui_visual_redesign_permission_center"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "d3ed449d30d55eb51688bb68fde05d37a4ef82a6"
spec_source_sha: "d3ed449d30d55eb51688bb68fde05d37a4ef82a6"
depends_on: ""
conflicts_with: ""
note: "用户 2026-12-12 指出 t0180-t0184 九项可选权限无前端入口、界面未随权限框架重新设计，要求全界面视觉重设计并双机验收"
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-12 | 直建 todo（review_level=full）：用户决策全界面视觉重设计、双机验收。
- 视觉体系：浅色与深色调色板同步切换——深色墨蓝顶栏（`app_header=#0D2233`）与底部输入栏、品牌绿强调条、分组圆角 18dp、输入框圆角 12dp、sheet 圆角 24dp；状态栏图标改白色（`windowLightStatusBar=false`）；主页徽章换深底专用配色（`header_badge_*`）；极简面板改深色头带 + 18dp 描边卡片，顶栏单独吃系统栏 inset（根布局吃 inset 会在状态栏透出浅底）。
- 权限中心：`PermissionCenterUi` 共用构建器（条目源 `PermissionRegistry`、授予判定、授权分流全同源）；设置页新增「权限与能力」分区（`llGroupPermissions`，`renderGroupedSummary` 重建，onResume 自动刷新），极简面板新增「③ 权限与能力（可选）」卡（汇总计数 + 逐项行），原「③ 控制与急停」顺延为 ④。
- 特殊判定：`files_all` 走 `Environment.isExternalStorageManager()`，`notification_listener` 走已启用监听包集合，其余走注册表谓词；媒体部分照片条目 SDK\<34 不展示（单测双 SDK 覆盖）。
- 真机走查：魅族极简面板新顶栏/卡片、权限卡逐项状态、通讯录「去授权」正确拉起系统弹窗（返回未授予）；红米全功能主页深色顶栏与徽章、设置页权限分区 11 项（SDK\<34 无 media_partial）。截图入仓 `evidence/`（`meizu_minimal_panel.png`、`meizu_permission_dialog.png`、`redmi_full_home.png`、`redmi_permission_center.png`）。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-12T17:10:30+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0187_code_f0001|minor|遗留|UI 按已启用监听包集合、API 按服务连接态，绑定窗口内结论可不一致；AC-0004 字面（UI 侧）成立，收敛判定源超出本 task 界面范围，登记旁支草稿|t0188|
|t0187_code_f0002|minor|已修|极简面板顶栏 inset 收窄为仅状态栏高度，不含 IME，键盘弹起不再长出深色空带|src/app/src/main/java/com/obot/app/ui/bridge_home_activity.kt|
|t0187_code_f0003|minor|已修|补页面级接线、notification 拉起、已授予行不可点断言|src/app/src/test/java/com/obot/app/ui/permission_center_ui_test.kt|
|t0187_code_f0004|minor|已修|buildRows 同一次探针结果返回汇总计数，极简面板不再二次全量探测、计数与逐行必然一致|src/app/src/main/java/com/obot/app/ui/permission_center_ui.kt|
|t0187_test_f0001|minor|已修|补 BridgeHome 与设置页页面级装配 + shadow 授权后 onResume 刷新用例|src/app/src/test/java/com/obot/app/ui/permission_center_ui_test.kt|
|t0187_test_f0002|minor|已修|新增资源断言：顶栏/输入栏深墨色值与分组圆角 ≥16dp|src/app/src/test/java/com/obot/app/ui/permission_center_ui_test.kt|
|t0187_test_f0003|minor|已修|补特殊判定负例：他应用监听包、权限串误读场景均判未授予|src/app/src/test/java/com/obot/app/ui/permission_center_ui_test.kt|
|t0187_test_f0004|minor|已修|补 SDK\<34 行级缺席、notification 拉起、APP_SETTINGS 分支断言|src/app/src/test/java/com/obot/app/ui/permission_center_ui_test.kt|
|t0187_test_f0005|minor|已修|四张真机截图入仓 evidence/（含魅族权限卡弹窗、红米权限分区）|docs/tasks/t0187_full_ui_visual_redesign_permission_center/evidence/|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：`test_cmd` 分片全量通过（`pytest tests/unit` 486 passed/1 skipped、App 与 testapp 单测 + assemble/package/lint 成功、模板契约 416 passed）；Round 1 修复后定向重跑权限中心四类 14 例与 BridgeHome/Standby 既有界面类全绿
- 黑盒：`scripts/build_install_devices.sh` 双机 release 安装（魅族 speed、红米 speed-profile）；魅族极简面板新顶栏/卡片、权限卡逐项状态、通讯录系统弹窗拉起与返回刷新，红米全功能主页与设置页权限分区 11 项均实测，截图入仓 `evidence/`；inset 修复后魅族重装复拍顶栏无遮挡
- review：full Round 1 双路 PASS（9 条 minor：1 遗留 t0188，其余 8 已修）；Round 2 双路复审 PASS、零新发现
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 全界面视觉切换为深色顶栏 + 品牌绿体系；权限中心双端同源落地（设置页分区 + 极简面板权限卡），九项可选权限前端可达可授。遗留见 t0188。

### 长期文档闭环

在 active spec 的 front matter `tasks` 清单中登记当前 tid（`task.py specs --json`）；无长期 spec 变更时写 `- specs_index: not_applicable: 具体原因`。正式 spike 须有 report、现存 finding、采纳结论、后续 tid 或无需后续理由；finish 会检查这些引用。
