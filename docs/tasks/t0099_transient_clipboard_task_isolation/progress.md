---
tid: "t0099"
slug: "transient_clipboard_task_isolation"
title: "TransientClipboardActivity 未隔离任务栈导致粘贴拉起主界面"
kind: "bug"
created_at: "2026-12-03T18:20:43+08:00"
created_at_source: "git-backfill"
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
note: "在 AndroidManifest.xml 为 TransientClipboardActivity 声明独立空 taskAffinity、singleInstance 与 noHistory，并在 AndroidClipboardWriter 与关闭路径禁用切换动画（原 fix_ref: main）"
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 处理：main；resolution=resolved；reason=在 AndroidManifest.xml 为 TransientClipboardActivity 声明独立空 taskAffinity、singleInstance 与 noHistory，并在 AndroidClipboardWriter 与关闭路径禁用切换动画；Android 全量单测/构建/Lint 门禁全绿，魅族 20 真机保留 AgentSettingsActivity 后台栈并开启微信输入法时实测 exec:paste 500 181 Alice 你好 保持前台不漂移且精准粘贴 Alice 你好
- 迁移来源：原 p038

## Review 处置

无

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：在 AndroidManifest.xml 为 TransientClipboardActivity 声明独立空 taskAffinity、singleInstance 与 noHistory，并在 AndroidClipboardWriter 与关闭路径禁用切换动画（历史 pending resolved 迁移）
- 黑盒：历史直修迁移，无独立黑盒重跑
- review：无（delivery_mode=direct，历史 pending resolved 迁移）
- AC 判定：草稿直修不适用

### 结果摘要

- 原 pending `p038` 已闭环（resolved）：在 AndroidManifest.xml 为 TransientClipboardActivity 声明独立空 taskAffinity、singleInstance 与 noHistory，并在 AndroidClipboardWriter 与关闭路径禁用切换动画（原 fix_ref: main）

### 长期文档闭环

- specs_index: not_applicable: 历史 pending p038 迁移
