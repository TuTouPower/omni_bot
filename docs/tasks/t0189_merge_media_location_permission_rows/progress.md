---
tid: "t0189"
slug: "merge_media_location_permission_rows"
title: "权限中心合并相册与定位行并展示标准权限名"
kind: "entry"
created_at: "2026-12-12T18:29:39+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0189_merge_media_location_permission_rows"
worktree: ""
review_level: "single"
review_limit: "5"
verify_limit: "5"
diff_anchor: "9e9c0b0e0dc0133ebf1e4840c84ac0e7323b2339"
spec_source_sha: "9e9c0b0e0dc0133ebf1e4840c84ac0e7323b2339"
depends_on: ""
conflicts_with: ""
note: "用户 2026-12-12：相册四项与定位两项在权限中心合并为各一行一次申请；同时要求给出各权限标准名字与标准状态。注册表条目与 API 缺权标识不变，仅 UI 分组层合并。"
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-12 | UI 分组层落地：媒体四条目合成「相册」一行（完整/部分/未授予三态，未授予一次请求图视音、SDK≥34 含部分照片配对，部分授予只补缺项）、定位两条目合成「定位」一行（精确/粗略/未授予，只请求精细权限），其余六项各一行；行内展示标准权限常量名全名；汇总按可见行计（x/8）。注册表与 API 不变。
- 2026-12-12 | 用户复核后条目标题去括号：合并行定名「相册」「定位」，单项行界面标题剥除注册表尾部括号注记（所有文件访问、通知内容读取），API 标题不变。
- 2026-12-12 | SDK\<33 单测适配：图/视/音同映射 `READ_EXTERNAL_STORAGE`，部分态与补申请用例置于 SDK34 类验证；SDK32 类只验全/无两态。
- 2026-12-12 | 真机走查：魅族（Android 16）相册行一次拉起依次呈现音频窗→照片视频窗（选择照片和视频 = 部分授权、全部允许），定位弹窗精确位置/大致位置二选一，均拒绝退出无授权变更；红米（Android 13）设置页 8 行齐全、相册标准名不含部分照片。截图入仓 `evidence/`。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-12T18:44:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0189_gen_f0001|important|已修|补红米设置页 8 行截图入仓 evidence/redmi_permission_rows.png（回滚顶部重拍，8 行齐全）|docs/tasks/t0189_merge_media_location_permission_rows/evidence/redmi_permission_rows.png|
|t0189_gen_f0002|minor|已修|依次双窗与实测一致且 AC-0006 已按实测改写；用户在收到该实测报告后以「继续」确认该口径，留痕于本条|docs/tasks/t0189_merge_media_location_permission_rows/task.md|
|t0189_gen_f0003|minor|已修|去括号为用户 2026-12-12 显式指令，已补入契约范围（展示层剥除、API 标题不变）|docs/tasks/t0189_merge_media_location_permission_rows/task.md|
|t0189_gen_f0004|minor|已修|AC-0005 明文部分组计数口径，并新增 SDK34 按组计数用例（相册部分、定位粗略各计 1/8）|src/app/src/test/java/com/obot/app/ui/permission_center_ui_test.kt|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：权限中心四类定向全绿（分组行、三态、合并拉起权限集、接线刷新、探针）；完整门禁见最终执行记录（test_cmd）
- 黑盒：双机 release 安装（魅族 speed、红米 speed-profile）；魅族相册合并拉起依次双弹窗与定位精确/大致弹窗实测，红米设置页 8 行一致，截图入仓 `evidence/`
- review：single Round 1 FAIL（1 important + 3 minor）修复后 Round 2 PASS、零新发现
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 权限中心 12→8 行：相册、定位各一行一次申请，行内展示标准权限名，状态三态如实；注册表与 API 契约不变。

### 长期文档闭环

在 active spec 的 front matter `tasks` 清单中登记当前 tid（`task.py specs --json`）；无长期 spec 变更时写 `- specs_index: not_applicable: 具体原因`。正式 spike 须有 report、现存 finding、采纳结论、后续 tid 或无需后续理由；finish 会检查这些引用。
