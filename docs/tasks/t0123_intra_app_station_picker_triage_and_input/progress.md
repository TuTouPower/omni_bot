---
tid: "t0123"
slug: "intra_app_station_picker_triage_and_input"
title: "修复同包跨页无截图降级、同名控件歧义与三态回读输入级联死锁"
kind: "bug"
created_at: "2026-12-08T19:44:01+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0123_intra_app_station_picker_triage_and_input"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "42305eee7135ed9c01e46f3bfa61866195fe8f22"
spec_source_sha: "01d3370d5ca3c11264387b4f5c19e75c659c7b62"
depends_on: "t0115"
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-09T03:24:18+08:00 | promoted: draft -> todo (review_level=full)
- 2026-12-09T04:53:44+08:00 | 观察分诊：`AgentObservationRuntime` 将 `APP_OR_PAGE_SWITCH`、`NEW_OVERLAY_OR_DIALOG` 与 `omittedCount > 0` 汇入 `ObservationTriage.selectTier` 升级带图；索引器在预算截断时优先渲染可编辑输入框/搜索框。
- 2026-12-09T04:53:44+08:00 | 同名消歧：索引器为同行并列可交互控件补充左/中/右标记；`ElementTargetResolver` 纯文本命中多个同名控件返回类型化 `TARGET_AMBIGUOUS`，`SemanticActionResolver` 输出全部候选 `@编号` 与方位；系统提示词补充长选项页搜索框直输与同名控件强制 `@编号`。
- 2026-12-09T04:53:44+08:00 | 三态输入级联：`TextInputRouter` 每级写后回读，匹配即止、可读不匹配继续降级、无可读节点立即停止并置 `verified=false` 禁盲交；`clear_first` 改为随通道协同处理（粘贴仅在确认菜单后清空）；`WebView` 外层容器回退扫描聚焦 `EditText`，点击后 600ms 内有界短轮询等待节点挂载。
- 2026-12-09T04:53:44+08:00 | 门禁解锁：失败 `Type` 后目标文本已出现或模型改点非提交路径时自动核销陈旧未上屏状态，避免误拦为 `STATUS_BLOCKED_DECISION`。
- 2026-12-09T04:53:44+08:00 | 旧测试说明：`HarnessTextInputReceiptTest` 静默丢弃场景仍保持「诚实未核验且不盲交」语义，未弱化断言；三态降级新契约由新增 `text_input_cascade_test.kt` 覆盖。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-09T05:02:16+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0123_code_f0001|important|已修|回执新增 `unobservable` 三态标记，无节点画布按通道成功回执计入 `countsAsCommitted()`，门禁与终态复核不再误判未上屏；仍保持 `verified=false` 与禁止自动盲交|src/app/src/main/java/com/aiou/agent/input/ime_commit_and_readback.kt / peripheral_actuator.kt / docs/blueprint/architecture.md|
|t0123_code_f0002|minor|已修|粘菜单出现并清空后重新定位按钮再点击，菜单消失则按 `NotPasted` 处理，避免旧坐标脱靶|src/app/src/main/java/com/aiou/agent/input/text_input_router.kt|
|t0123_code_f0003|minor|已修|`focusSettleMs<=0` 时仅检查一次并返回，不再无界忙等|src/app/src/main/java/com/aiou/agent/input/text_input_router.kt|
|t0123_code_f0004|minor|已修|`focusedInputCenter()` 统一复用 `findFocusedEditableInputNode`，与写入/回读共享 WebView 回退语义|src/app/src/main/java/com/aiou/agent/input/android_text_sinks.kt|
|t0123_code_f0005|minor|已修|级联内记录各通道实际清空结果，`clearedFirst` 按真实执行值回执|src/app/src/main/java/com/aiou/agent/input/text_input_router.kt|
|t0123_code_f0006|minor|已修|抽取 `typeTextLanded` 供核销与发送前校验共用|src/app/src/main/java/com/aiou/agent/agent/action_guardrails.kt|
|t0123_test_f0001|minor|已修|聚焦轮询改为精确断言就绪即返回，并补无节点时 600ms 有界上限用例|src/app/src/test/java/com/aiou/agent/input/text_input_cascade_test.kt|
|t0123_test_f0002|minor|已修|新增 `AccessibilityNodeFieldInspector` 的 WebView 容器回退读取用例|src/app/src/test/java/com/aiou/agent/input/AndroidTextSinksTest.kt|
|t0123_test_f0003|minor|已修|新增粘贴通道清空时序两例与页面数字盘清空顺序用例|src/app/src/test/java/com/aiou/agent/input/KeyboardlessTextRouterTest.kt / text_input_cascade_test.kt|

### Round 2 (2026-12-09T05:20:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0123_code_f0007|minor|已修|`ImeTextCommitter` 返回 `FAILED/COMMITTED/COMMITTED_WITH_CLEAR`，清空失败时回执不再宣称已清空|src/app/src/main/java/com/aiou/agent/input/ime_commit_and_readback.kt / text_input_router.kt|
|t0123_code_f0008|minor|已修|删除被 `findFocusedEditableInputNode` 取代的旧纯快照 helper 及其旧测试；WebView 回退由 writer/inspector Robolectric 用例覆盖|src/app/src/main/java/com/aiou/agent/input/android_text_sinks.kt / AndroidTextSinksTest.kt|
|t0123_code_f0009|minor|已修|目标文本已落在任意输入框时直接放行提交，焦点切到空白字段不再误拦；补门禁用例|src/app/src/main/java/com/aiou/agent/agent/action_guardrails.kt / ActionGuardrailStateTest.kt|
|t0123_test_f0004|minor|已修|新增 IME 假成功降级粘贴、粘贴假成功降级页面数字盘两例|src/app/src/test/java/com/aiou/agent/input/text_input_cascade_test.kt|
|t0123_test_f0005|minor|已修|歧义错误 hint 断言补充双候选方位坐标|src/app/src/test/java/com/aiou/agent/agent/station_picker_observation_test.kt|

### Round 3 (2026-12-09T05:39:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0123_code_f0009|minor|已修|真实失败 Type（missed）下先核销再校验导致空焦点字段误拦；改为仅非提交路径切换时提前核销，落地文本留到发送前放行后再清|src/app/src/main/java/com/aiou/agent/agent/action_guardrails.kt / ActionGuardrailStateTest.kt|
|t0123_code_f0010|important|已修|同上，`focusShiftGuard` 改用 `textCommitted=false` 的真实失败回执验证焦点切换后仍放行|src/app/src/main/java/com/aiou/agent/agent/action_guardrails.kt / ActionGuardrailStateTest.kt|
|t0123_test_f0006|minor|已修|补充无空格纯文本「南京」精确命中多个同名控件的歧义断言|src/app/src/test/java/com/aiou/agent/agent/station_picker_observation_test.kt|
|t0123_test_f0007|minor|已修|补回「仅有不可编辑聚焦容器时 writer 不可用」负例|src/app/src/test/java/com/aiou/agent/input/AndroidTextSinksTest.kt|

### Round 4 (2026-12-09T06:08:08+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0123_code_f0010|important|已修|改点非提交路径仅在屏上确无目标文本时才核销；已落地文本保留到发送前放行后清空。用例补记真实焦点切换 Tap 后再提交|src/app/src/main/java/com/aiou/agent/agent/action_guardrails.kt / ActionGuardrailStateTest.kt|
|t0123_test_f0006|minor|已修|保留无空格纯文本歧义判别断言|src/app/src/test/java/com/aiou/agent/agent/station_picker_observation_test.kt|
|t0123_test_f0007|minor|已修|保留 writer 仅容器负例|src/app/src/test/java/com/aiou/agent/input/AndroidTextSinksTest.kt|

### Round 5 (2026-12-09T06:26:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0123_test_f0008|minor|遗留|焦点切换用例的 `Tap(500,150)` 未命中带标签控件，`switchedToNonSubmitPath` 门槛缺少判别力；本 task 已满足 AC-0004 两条放行语义，判别性覆盖转由后续 task 承接|t0132|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：`test_cmd` 全绿：Python 552 passed；`:app`/`:testapp` JVM 单测、build、lint 通过；模板契约 408 passed / 1 skipped
- 黑盒：魅族 20 真机 `tests/e2e/test_testapp.py` 11/11 通过
- review：Round 1 code FAIL（1 important + 5 minor）、test FAIL（scope stale；3 minor）；Round 2 双轴 PASS（code 3 minor、test 2 minor）；Round 3 code FAIL（1 important）、test PASS（2 minor）；Round 4 code FAIL（同一 important 真实入口未覆盖，已修）、test PASS；Round 5 双轴 PASS，阻断 finding 0，剩余 1 条非阻断 minor 转 `t0132`
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 同一包跨页/弹窗/索引截断升级带图观察，截断优先保留输入框；同行并列控件输出左/中/右方位，同名纯文本点击返回候选消歧错误；免键盘输入按三态回读驱动多通道级联，`WebView` 容器回退与有界聚焦轮询补齐；失败 `Type` 后的陈旧未上屏门禁可自愈解锁。
- 遗留：`t0132`。

### 长期文档闭环

- specs_index: standalone_voice_assistant front matter `tasks` 已登记 `t0123`
- blueprint: `docs/blueprint/architecture.md` 已同步观察分诊、同名消歧、三态输入级联与门禁核销语义
