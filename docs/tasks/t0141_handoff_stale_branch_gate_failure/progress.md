---
tid: "t0141"
slug: "handoff_stale_branch_gate_failure"
title: "修复 docs/handoff.md 失效分支引用致全量单测门禁失败"
kind: "bug"
created_at: "2026-12-09T20:47:41+08:00"
status: "dropped"
delivery_mode: ""
resolution: "obsolete"
branch: ""
worktree: ""
review_level: ""
review_limit: "5"
verify_limit: "5"
diff_anchor: ""
spec_source_sha: ""
depends_on: ""
conflicts_with: ""
note: "task-auto-run Phase1(t0137) 发现：pytest tests/unit 全量 430 passed/1 failed，test_handoff_records_traceable_branch_and_fixed_commit 因 handoff 指向已合并删除的 t0128 分支无法解析；与 t0137 无关。修法：更新 handoff 的 branch/head_commit 至当前主干状态，或调整测试容忍已合并分支——需在实施时按 handoff 约定核对。; dropped(obsolete): handoff 分支失效已于 Phase2 立项提交内刷新 branch/head_commit 至 main/ceb1a3f 修复，登记即收口"
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-09T20:49:05+08:00 | dropped (obsolete): handoff 分支失效已于 Phase2 立项提交内刷新 branch/head_commit 至 main/ceb1a3f 修复，登记即收口

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round N (YYYY-MM-DDThh:mm:ss+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0000_code_f0000|critical/important/minor|已修/遗留/撤回|一句话|文件:行 / tNNNN|

无 finding 时写“Round N 零 finding”。

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足 / 未满足
- 测试：待执行时填写
- 黑盒：待执行时填写
- review：待执行时填写
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 待执行时填写；遗留只写引用，不复制正文

### 长期文档闭环

在 active spec 的 front matter `tasks` 清单中登记当前 tid（`task.py specs --json`）；无长期 spec 变更时写 `- specs_index: not_applicable: 具体原因`。正式 spike 须有 report、现存 finding、采纳结论、后续 tid 或无需后续理由；finish 会检查这些引用。
