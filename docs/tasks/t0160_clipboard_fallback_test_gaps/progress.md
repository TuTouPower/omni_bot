---
tid: "t0160"
slug: "clipboard_fallback_test_gaps"
title: "补剪贴板瞬态页 fallback 与主线程清空分支测试夹具"
kind: "bug"
created_at: "2026-12-10T19:06:23+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0160_clipboard_fallback_test_gaps"
worktree: ""
review_level: "single"
review_limit: "5"
verify_limit: "5"
diff_anchor: "317417c5b74256ac06fb7e5d0bbc7f5ddba44b6d"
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

- 2026-12-11T02:27:15+08:00 | promoted: draft -> todo (review_level=single)
- 新增未聚焦 fallback 用例（`AndroidTextSinksTest`）：stage 文本后 `create().start().visible().resume()`（visible 先于 resume 以保证 Robolectric 下 decorView 就绪、onResume 投递 fallback），断言 idle 前未 finishing（区分焦点路径），`idleFor(200ms)` 越过 150ms fallback 后断言 finishing、回调触发、`consumeResult` 成功、剪贴落盘可读回、暂存/结果表清零。首版 fixture 因 resume 时 decorView 未就绪失败，调整 visible 顺序后通过。
- 新增主线程读回 null 用例（`SelfUiIsolationTest`）：`NullReadbackClipboardShadow` 影子使 `getPrimaryClip()` 恒 null，断言主线程 `clearSensitiveResidual()` 返回 false（fail-closed，不冒称已清空）。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round N (YYYY-MM-DDThh:mm:ss+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0000_code_f0000|critical/important/minor|已修/遗留/撤回|一句话|文件:行 / tNNNN|

### Round 1 (2026-12-11T02:54:18+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0160_gen_f0001|minor|已修|fallback 时窗两段断言（149ms 未提交、越 150ms 提交）|src/app/src/test/java/com/aiou/agent/input/AndroidTextSinksTest.kt|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：新增两用例定向通过（`AndroidTextSinksTest` + `SelfUiIsolationTest`，含区分断言）；全量 `test_cmd` 收尾复跑
- 黑盒：不适用（Robolectric 夹具补测，离线可测）
- review：single 级 Round 1 PASS（1 minor 已修：fallback 149ms/越界两段断言），Round 2 指纹刷新后 finish
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 补齐瞬态页未聚焦 fallback 提交与主线程读回 null fail-closed 两分支直达夹具，生产代码零改动。

### 长期文档闭环

- specs_index：`docs/specs/lan_bridge_fleet_control.md` front matter `tasks` 已含 t0160。无 spike。
