---
tid: "t0185"
slug: "file_upload_validation_dedup"
title: "文件上传校验与拷贝逻辑去重收口（writeAppFile 与 uploadFile）"
kind: "entry"
created_at: "2026-12-12T06:48:08+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0185_file_upload_validation_dedup"
worktree: ""
review_level: "single"
review_limit: "5"
verify_limit: "5"
diff_anchor: "379dee1b472e48f255637e8e258a9cb1bd9a2473"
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

- 2026-12-12T08:55:19+08:00 | promoted: draft -> todo (review_level=single)
- 2026-12-12 | 共用段抽取：文件名合法性谓词 `isValidUploadFileName`、统一失败构造 `fileUploadFailed`、单槽位守卫 `withFileUploadSlot` 与拷贝异常映射 `mapFileCopyFailure` 各一份；`uploadFile` 与 `writeAppFile` 只保留后端差异（MediaStore pending 条目 vs 临时文件原子重命名），错误码、文案、上限与清理语义逐项保持。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-12T09:05:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0185_gen_f0001|minor|已修|前置校验抽 validateUploadRequest 单一入口，TOO_LARGE 文案收敛常量，两入口共用|src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：`test_cmd` 分片全量通过（`pytest tests/unit` 486 passed、App 单测分片 8 包、assemble/packageStandaloneRelease/lint 通过、模板契约 416 passed），双路径既有上传矩阵不变
- 黑盒：MEIZU 20 干净构建绝对路径安装后经转发验证：App 目录写入回 path 并回读字节一致，坏文件名回 400 `INVALID_FILE_NAME`，公共写入未授回 403 `files_all`；确定性回归 `test_testapp.py` 11/11 通过
- review：single Round 2 PASS（Round 1 一条 minor 已修并复核消除）
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 校验、槽位与错误映射收敛为单一实现，双写入路径行为契约不变。

### 长期文档闭环

- specs_index: not_applicable: 纯内部重构，行为契约与长期文档口径不变；spec tasks 清单不登记（无关联 spec 变更）。
