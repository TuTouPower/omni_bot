---
tid: "t0132"
slug: "guardrail_labeled_non_submit_release_coverage"
title: "补齐失败 Type 后带标签非提交点选的放行覆盖"
kind: "entry"
created_at: "2026-12-09T06:35:23+08:00"
status: "done"
delivery_mode: "direct"
resolution: ""
branch: ""
worktree: ""
review_level: ""
review_limit: "5"
verify_limit: "5"
diff_anchor: ""
spec_source_sha: ""
depends_on: ""
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-09T20:38:49+08:00 draft 直修：`ActionGuardrailStateTest` 新增一条门禁用例。已落地段：失败 `Type`（`textCommitted=false`）后文本落在非聚焦框、焦点切空框，改点带标签非提交控件「北京站」再提交，断言 `Allow`，固定 `reconcileUncommittedTypeAttempt` 的 `!typeTextLanded` 门槛（文本已落地时不得核销）；未落地段：框内仅无关文本时改点同一带标签项，断言核销陈旧 attempt 后提交 `Allow`。旧焦点切换用例走无标签图标点按（`lastSubmittedTarget` 非空），无法判别该门槛，故新增带标签入口。
- 变异验证：临时删除 `action_guardrails.kt:198` 的 `&& !typeTextLanded(snapshot, attempt)` 后仅新增用例失败（其余 3 例仍绿），已还原生产代码（`git diff` 生产文件零改动）；还原后目标套件重跑全绿。
- 2026-12-09T20:39:03+08:00 | finished: draft -> done (delivery_mode=direct; base=4b58a06f897f)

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
- 结果：全部满足
- 测试：`./src/gradlew -p src :app:testDebugUnitTest --tests "*ActionGuardrailStateTest*"` 通过（4 例）；变异删 `!typeTextLanded` 门槛后仅新增用例失败、还原后重跑通过
- 黑盒：无（纯测试补强，未改可观察行为）
- review：无（delivery_mode=direct，跳过独立审阅）
- AC 判定：草稿直修不适用

### 结果摘要

- `ActionGuardrailStateTest` 新增用例覆盖「失败 Type 已落地 + 改点带标签非提交项后提交放行」与「未落地 + 改点带标签项核销陈旧 attempt」两条路径，锁定 `typeTextLanded` 门槛不被静默删除；无生产代码改动。

### 长期文档闭环

- specs_index: not_applicable: 纯测试补强，未改长期规格与可观察行为
