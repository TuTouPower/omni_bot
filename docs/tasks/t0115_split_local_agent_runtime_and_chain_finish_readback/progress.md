---
tid: "t0115"
slug: "split_local_agent_runtime_and_chain_finish_readback"
title: "拆分 LocalAgentRuntime 职责并修复连发末尾 Finish 被拒跳过回读"
kind: "bug"
created_at: "2026-12-08T14:47:20+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0115_split_local_agent_runtime_and_chain_finish_readback"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "01d3370d5ca3c11264387b4f5c19e75c659c7b62"
spec_source_sha: "01d3370d5ca3c11264387b4f5c19e75c659c7b62"
depends_on: "t0119"
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-09T03:24:18+08:00 | promoted: draft -> todo (review_level=full)
- 2026-12-09T03:58:48+08:00｜旧版本红灯复现。`Swipe` 和 `Tap` 连发末尾终态被拒后都未等待新帧，无标签节点计数将 2 个可见节点报为 6 个。单步终态拒绝没有增加帧等待。
- 2026-12-09T03:58:48+08:00｜拆分会话状态、动作链、观察与回读结算。链尾终态拒绝后复用动作后回读，下一轮同时获得真实差量和拒绝提示。无标签节点统一检查屏幕可见范围与面积。
- 2026-12-09T04:00:18+08:00｜Python 语法检查通过，项目单测 552 项通过。Android JVM 340 项通过，Debug 构建、lint 和测试 App release 清单合并通过。模板契约 408 项通过、1 项跳过。
- 2026-12-09T04:03:51+08:00｜真机靶场 10 项通过。控件、弹窗与系统动作一项需临时授予测试 App 通知权限并覆盖系统剪贴板，等待用户授权。恢复后补跑这一项并核对权限恢复，再进入独立评审。
- 2026-12-09T04:09:21+08:00｜补跑控件、弹窗与系统动作，通过。真机靶场合计 11/11，测试 App 通知权限已核对恢复。
- 2026-12-09T04:15:42+08:00｜复现首轮代码评审问题。无变化阈值为 1 时，链尾终态拒绝虽已回读仍直接停滞。新增用例先红后绿，确认下一轮收到新帧、无变化回执和防重复信息。
- 2026-12-09T04:20:18+08:00｜修复后重新通过 Android JVM 341 项、构建、lint、模板契约及真机靶场 11 项。测试 App 通知权限已核对恢复。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-09T04:11:39+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0115_code_f0001|important|已修|达到停滞阈值时仍将已经结算的动作回读和终态拒绝反馈交给下一轮。普通动作保留原停滞策略。|`src/app/src/main/java/com/aiou/agent/agent/agent_observation_runtime.kt:178`|

Round 2 零 finding。

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：验收标准全部满足。
- 测试：Python 项目单测 552 项、Android JVM 341 项、模板契约 408 项通过，模板契约跳过 1 项。Debug 构建、lint、Python 语法及测试 App release 清单合并通过。
- 黑盒：魅族 20 靶场 11 项通过。
- review：第二轮代码与测试独立评审均通过，首轮停滞阈值问题已复核修复，三条 AC 均有效。
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 连发终态被拒后，已经执行的动作仍回读并记账，拒绝提示与实际差量同时进入下一轮。屏幕外和零面积节点不再计入无标签可点击节点。

### 长期文档闭环

在 active spec 的 front matter `tasks` 清单中登记当前 tid（`task.py specs --json`）；无长期 spec 变更时写 `- specs_index: not_applicable: 具体原因`。正式 spike 须有 report、现存 finding、采纳结论、后续 tid 或无需后续理由；finish 会检查这些引用。
