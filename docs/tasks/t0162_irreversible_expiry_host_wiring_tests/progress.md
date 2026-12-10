---
tid: "t0162"
slug: "irreversible_expiry_host_wiring_tests"
title: "补不可逆确认过期宿主接线直达测试"
kind: "bug"
created_at: "2026-12-10T20:40:30+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0162_irreversible_expiry_host_wiring_tests"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "b96323fba4ea33cb1542dbe5a61d768dcd93c7c9"
spec_source_sha: "6d4b63c65384af76eeb21a83504cd48c2f606253"
depends_on: ""
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-11T02:27:15+08:00 | promoted: draft -> todo (review_level=full)
- 新增宿主直达用例 `IrreversibleExpiryHostTest`（4 例）：经 `updateSessionForPreviewOrTest` 注入 ASKING 不可逆确认会话并回拨 `pendingQuestionAtMs` 越 TTL，断言 API 与打字两续跑入口均拒绝、墓碑置位（HANDOFF+`irreversibleExpired`）、迟到回答二次调用仍不续跑、`wasIrreversibleConfirmationExpired` 语义（新鲜确认与普通问题过期均为假）。单例宿主经 `resetForTest` 于 setUp/tearDown 隔离。
- 新增控制器分流直达用例（`OpenApiServerTest`，FakeRuntime 扩展 `followUpAccepted`/`expiredFlag`）：过期拒绝 → 409 且任务终态化 `blocked_decision`+blockedReason；非过期忙碌拒绝 → 409 且保留 `ask_user`，随后接受补答 202 可重试。
- 生产代码零改动；定向 `IrreversibleExpiryHostTest`+`OpenApiServerTest` 通过。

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
- 测试：新增宿主直达 4 例 + 控制器分流 2 例定向通过；全量 `test_cmd` 收尾复跑
- 黑盒：不适用（宿主接线纯逻辑测试，离线可测）
- review：full 级 Round 1 双路 PASS 零 finding（code+test）
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 补齐不可逆确认过期宿主接线与控制器分流直达用例，生产逻辑零改动。

### 长期文档闭环

- specs_index：`docs/specs/lan_bridge_fleet_control.md` front matter `tasks` 已含 t0162。无 spike。
