---
tid: "t0186"
slug: "test_worker_single_run_stability"
title: "单 worker 整套单测堆溢出修复（测试堆配置）"
kind: "entry"
created_at: "2026-12-12T08:55:03+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0186_test_worker_single_run_stability"
worktree: ""
review_level: "single"
review_limit: "5"
verify_limit: "5"
diff_anchor: "fcf4637eaa5690a463c4c6e7a98c48a3ec7906f7"
spec_source_sha: "379dee1b472e48f255637e8e258a9cb1bd9a2473"
depends_on: ""
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-12 | 根因判定：整套约 925 项在默认 512 MiB 单 worker 内累计多 SDK Robolectric 沙箱类加载器，堆需求随套件增长越过默认上限后随机点位 OOM（分片各自新 worker 恒绿）；修复限定 `src/app/build.gradle.kts` 的 unitTests 配置，maxHeapSize 2048m，未加 forkEvery（两次整套连跑均通过，无需分片兜底）。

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
- 测试：单次完整 `:app:testStandaloneDebugUnitTest` 连续两次构建成功（925 项，0 失败/错误/跳过，第二次禁缓存真跑）；assemble/packageStandaloneRelease/lint/testapp 通过
- 黑盒：无（testing.md 未配置黑盒门禁；本 task 为测试基础设施配置，整套连跑本身即验证）
- review：single Round 1 PASS（0 finding；reviewer 独立连跑两次整套复验）
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 测试堆上限 2048m 消除单 worker 整套跑的累积堆溢出，两次整套连跑通过。

### 长期文档闭环

- specs_index: not_applicable: 无关联 spec，长期文档仅在 testing.md 日常门禁结论段记 t0186 稳定性结论。
