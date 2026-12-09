---
tid: "t0142"
slug: "host_dev_test_risk_blocked_coverage"
title: "补宿主 DEV_TEST 围栏分支 RISK_BLOCKED 类型化错误断言"
kind: "bug"
created_at: "2026-12-09T21:40:59+08:00"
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
note: "t0135 test f0008 遗留：StandaloneAgentHost.executeAtomicAction 的 DEV_TEST 分支构造 RISK_BLOCKED 无宿主级断言（作用域经真实_keystore 配置加载，JVM 测试需 seam）；BUSY 与其余两处 RISK_BLOCKED 已有宿主级断言，映射层双向文案测试已覆盖状态码"
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- DEV_TEST 围栏分支无宿主级错误码断言：`executeAtomicAction` 作用域经真实 Keystore 配置加载，JVM 测试无法置 DEV_TEST。新增内部接缝 `scopeModeProvider`（默认 null 时行为不变，仅测试注入，`resetForTest` 清除），`OnDemandCaptureTest` 新增用例断言 `RISK_BLOCKED` + `retryable=false` + 原因含开发测试模式与前台包名；先红（接缝不存在编译失败）后绿。
- 2026-12-09T22:48:24+08:00 | finished: draft -> done (delivery_mode=direct; base=daf4e0734857)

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
- 测试：`OnDemandCaptureTest`（含新增 DEV_TEST 围栏用例与既有 BUSY/两处 RISK_BLOCKED 用例）与 `OpenApiServerTest` 定向单测 + `:app:lintDebug` BUILD SUCCESSFUL；`md_format --changed` 与 `git diff --check` 通过
- 黑盒：无（仅新增测试接缝且默认行为不变，未触及用户可观察行为）
- review：无（delivery_mode=direct，跳过独立审阅）
- AC 判定：草稿直修不适用

### 结果摘要

- 新增 `scopeModeProvider` 测试接缝（默认读已保存配置），宿主 DEV_TEST 围栏分支补类型化 `RISK_BLOCKED` 错误码断言。

### 长期文档闭环

- specs_index: not_applicable: 仅测试接缝与覆盖补强，未变更长期规格
