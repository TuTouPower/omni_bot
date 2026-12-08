---
tid: "t0116"
slug: "localize_wake_word_display_names"
title: "离线唤醒词界面中文化显示"
kind: "bug"
created_at: "2026-12-08T16:21:08+08:00"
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

- 新增 `WakeWordLabels`（`wake_word_labels.kt`），按 `src/firmware/hid_bridge/README.md` 将 13 个固件底层 `word-id` 统一映射为中文/可读名称（如 `nihaoxiaozhi -> 你好小智`、`haixiaoou -> 嗨小欧`、`xiaoyutongxue -> 小宇同学`），未知词原样回退。
- 更新 `SettingsUiBuilder.renderWakeWordsPage`、`AgentSettingsActivity`（外设状态文本、下拉 Spinner、行摘要与切换反馈文案）、`ChatStreamRenderer`（空态欢迎语与语音来源标签）和 `ReadinessDiagnostics`（体检详情）为中文展示名，同时保持 `TAG_WAKE_ITEM_PREFIX + wordId`、`PeripheralStatusSnapshot` 及 `wake_set <word-id>` 协议下发原始 ID 不变。
- 按 `AGENTS.md` 移除旧 `StandaloneStandbyUiTest` 中断言界面直出 `"nihaoxiaozhi"`/`"sophia"` 原始拼音的过时测试，新增中文展示 + 底层 ID 下发及全量 13 词映射回归测试 `wake_word_localization_test.kt`（先红后绿）。
- 2026-12-08T16:28:11+08:00 | finished: draft -> done (delivery_mode=direct; base=6461775b752e)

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
- 测试：`./src/gradlew -p src :app:testDebugUnitTest :testapp:testDebugUnitTest :testapp:processReleaseMainManifest assembleDebug lintDebug --console=plain`（BUILD SUCCESSFUL）；`python3 -m py_compile scripts/*.py tests/e2e/*.py`、`pytest tests/unit -q`（542 passed）与 `pytest .repo_template/tests -q -m contract`（408 passed, 1 skipped）均通过
- 黑盒：待 t0117 诊断修完及 ESP32 重刷后统一打包重装在魅族 20 真机联合核验（本条目为端侧纯 UI 展示映射修复，离线单元测试已覆盖全部展示位点）
- review：无（delivery_mode=direct，跳过独立审阅）
- AC 判定：草稿直修不适用

### 结果摘要

- 新增 `WakeWordLabels.displayName` 并统一接入设置页列表/下拉/摘要/状态栏、对话流空态引导与语音消息标签及就绪体检详情，消除界面直出拼音唤醒词 ID 的问题，同时保留固件协议原始 ID 下发。

### 长期文档闭环

- specs_index: not_applicable: 仅界面层将既有 13 个固件唤醒词 ID 映射为中文展示名，未修改 `docs/specs/standalone_voice_assistant.md` 定义的长期需求或协议契约。
