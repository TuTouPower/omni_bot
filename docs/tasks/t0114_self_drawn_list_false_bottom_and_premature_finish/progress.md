---
tid: "t0114"
slug: "self_drawn_list_false_bottom_and_premature_finish"
title: "自绘列表滑动误判到底并拉黑导致极值检索首屏早停"
kind: "bug"
created_at: "2026-12-08T13:39:36+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0114_self_drawn_list_false_bottom_and_premature_finish"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "31047e2400ff1c13b9aef9fc1d88d232e36029df"
spec_source_sha: "31047e2400ff1c13b9aef9fc1d88d232e36029df"
depends_on: ""
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-08T13:47:17+08:00 | promoted: draft -> todo (review_level=full)
- 2026-12-08T13:55:00+08:00 | tdd-red-green: 新增 `HarnessSelfDrawnListAndExtremumTest` 与 `CompactScreenshotTest` 断言并完成 4 处根因及对称位点修复：
    1. `ScreenshotScalePolicy.computeContentSample` 提取内容主区 8×12 亮度网格经 `CaptureShotResult.Success` / `AgentFrame` 传入 `ObservationDiffer.compute`，在 `imageOrCanvasHeavy` 与空树页合并判定 `VISUAL_CONTENT_CHANGED` 过滤顶栏/滚动条微变。
    2. `AccessibilityUiObserver.extractObservedNode` 与 `ObservationIndexer` 保留无文本 `scrollable` 容器（`role = "列表"`、`[可滚]`）及 `unlabeledInteractiveCount` / `hasScrollableContainer`；`readFullScreenText` 对自绘重绘页附带无文本提示，且 `LocalAgentRuntime` 保持 `explicitImageRequested = true` 防止下轮丢图。
    3. `AvoidGuard` 将滑动键细化为 `swipe:<dir>:<mag><scope>` 并要求连续/窗口 `2` 次 `NO_CHANGE` 才拉黑滑动。
    4. `PromptAssembler` 增加极值/全量列表优先排序或滑至真底指引；`FinishConsistencyVerifier` 扩展 `sparseVisualProgressed` 至 `imageOrCanvasHeavy` 并拦截开放式极值/全量检索未排序未滑动或刚滑出新内容时的过早 `finish(success)`；核查 `LocalAgentRuntime.acquireStepFrame` 与 `waitAndCheckStuck`（`Swipe`/`Wait` 后已在回读阶段 `waitNewerThan` 刷新 `cachedFrame`，保留单步一截复用不双倍重截），并向 `ObservationDiffer.compute` 传递前后 `contentSample`。
- 2026-12-08T14:52:00+08:00 | review-round1-fixes: 撤回 AC 打勾后完成 Round 1 代码与测试全量修复（`sparseVisualProgressed` 混合页隔离、`AvoidGuard` 坐标滑动幅度与容器归一化、`Wait` 不覆盖未触底追踪、`ObservationDiffer.compute` 拆小、`CompactScreenshotTest` 与 `HarnessSelfDrawnListAndExtremumTest` 启用 `@GraphicsMode(NATIVE)` 补齐真实位图采样/容器与方向隔离/混合视觉放行与微变拦截/运行时点击排序与插 `Wait` 验证，并将 `local_agent_runtime.kt` 降至 790 行、`HarnessSelfDrawnListAndExtremumTest.kt` 降至 598 行；另就范围外连发末尾 Finish 被拒跳过回读及长文件拆分登记旁支草稿 `t0115`），重跑全量 `test_cmd` 与离线黑盒全绿后重新打勾 `AC-0001..AC-0004`。
- 2026-12-08T15:25:00+08:00 | review-round2-fixes: Round 2 代码评审 `verdict: PASS`（遗留 `t0114_code_f0005`/`f0006` minor 记入 `t0115`），测试评审提出 `t0114_test_f0003`（`hybridVisualProgressedAllow` 只读目标绕过）与 `t0114_test_f0005`（`finish(success)` 子串恒真断言）及未进表真机线索；撤回 AC 打勾后，同步修复 `AccessibilityUiObserver.extractObservedNode` 保留无标签 `node.isClickable` 节点使 `unlabeledInteractiveCount` 在多按钮吸顶栏真机页准确统计、修正 `HarnessSelfDrawnListAndExtremumTest`（非只读目标、`finish(success)` 裁剪校验、Robolectric 4 顶栏 + 5 无标签卡统计及压缩至 556 行）；并重跑全量 `test_cmd`（`py_compile` 0、`pytest tests/unit` 542 passed、`gradlew` `:app` 307/307 + `:testapp` 19/19 + `assembleDebug` + `lintDebug` PASS、`.repo_template/tests` 408 passed / 1 skipped）与离线黑盒回归（`36 passed`）后重新打勾 `AC-0001..AC-0004`。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-08T14:30:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0114_code_f0001|important|已修|`sparseVisualProgressed` 在 `imageOrCanvasHeavy` 混合页不再采信原始 `lastStepDigestChanged`，仅认确认后的 `lastStepVisualProgressed`|`finish_verifier.kt:111-112`、`local_agent_runtime.kt:593-595`|
|t0114_code_f0002|important|已修|`AvoidGuard` 对无语义幅度滑动按主轴跨度 `>=500` 推断 `long/short`，并归一化空白与 `full/content` 容器作用域|`anti_repeat_guard.kt:206-247`|
|t0114_code_f0003|minor|已修|`LoopSession` 新增 `hasUnconfirmedScroll` 且 `Wait` 不覆盖 `lastExecutedAction`；滑动指引补充幅度切换|`local_agent_runtime.kt:47,481,599-605`、`finish_verifier.kt:138-159`、`anti_repeat_guard.kt:252`|
|t0114_code_f0004|minor|已修|将 `ObservationDiffer.compute` 拆分为多个私有辅助函数降低单函数圈复杂度|`honest_receipt_diff.kt:67-239`|
|t0114_test_f0001|important|已修|启用 `@GraphicsMode(NATIVE)` 以真实位图采样覆盖 `CompactScreenshotTest` 与 `AC-001` 四向滑动/`Tap`/顶底栏微变豁免|`CompactScreenshotTest.kt:50,206-229`、`HarnessSelfDrawnListAndExtremumTest.kt:30,68-159`|
|t0114_test_f0002|important|已修|补充 `@7`/`@8`/`" full "` 容器作用域与 `raw/resolved` 分离、四向隔离、坐标长滑及指引与 `activeAvoidPrompts` 断言|`HarnessSelfDrawnListAndExtremumTest.kt:286-331`|
|t0114_test_f0003|important|已修|补充 `imageOrCanvasHeavy` `lastStepVisualProgressed` 真/假分支及真实运行时点击排序与滑后插 `Wait` 端到端测试|`HarnessSelfDrawnListAndExtremumTest.kt:389-424,493-552`|
|t0114_test_f0004|minor|已修|补充底栏微变与局部微动画边界、禁用 `FINISH` 裁剪、`stepSummaries` 与 `result.notes` 断言并缩减至 598 行|`HarnessSelfDrawnListAndExtremumTest.kt:132-169,340-347,604-608`|

### Round 2 (2026-12-08T15:03:34+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0114_code_f0005|minor|遗留|极简 1–2 节点自绘页仍保留 `lastStepDigestChanged` 以兼容既有 `CompactScreenshotTest` 顶栏变色用例，转入后续统一梳理|t0115|
|t0114_code_f0006|minor|遗留|`computeStructuralOrVisualDiff`、`verify`、`waitAndCheckStuck` 等高分支函数拆小并入架构拆分草稿|t0115|
|t0114_test_f0003|important|已修|将 `hybridVisualProgressedAllow` 的 `goal` 改为非只读目标 `"打开冰鲜柠檬水详情页"`，消除 `!isReadOnlyGoal` 短路并触达 `lastStepVisualProgressed`|`HarnessSelfDrawnListAndExtremumTest.kt:372-377`|
|t0114_test_f0005|important|已修|改为双向校验 `promptWithFinish.contains("finish(success)")` 与 `!promptWithoutFinish.contains("finish(success)")` / `!contains("最便宜")`|`HarnessSelfDrawnListAndExtremumTest.kt:320-335`|

### Round 3 (2026-12-08T15:26:43+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0114_code_f0007|minor|遗留|Round 3 测试评审为 0 finding；代码评审新增本条 minor：对 `!hasIdentity` 自身可点无标签节点在计数 `unlabeledInteractiveCount` 前可补做可见边界校验，随 `t0115` 收口|t0115|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：`test_cmd` 全部通过（`py_compile` 0；`pytest tests/unit -q` 542 passed；`./src/gradlew -p src :app:testDebugUnitTest :testapp:testDebugUnitTest :testapp:processReleaseMainManifest assembleDebug lintDebug --console=plain` PASS，其中 `:app:testDebugUnitTest` 307 passed / 0 failed、`:testapp:testDebugUnitTest` 19 passed / 0 failed；`pytest .repo_template/tests -q -m contract` 408 passed, 1 skipped）
- 黑盒：设备处于锁屏状态（`adb get-state=device`，`mDreamingLockscreen=true`），按 `docs/blueprint/testing.md` 执行离线回归门禁 `pytest tests/unit/test_e2e_regression.py tests/unit/test_flow_benchmark.py -q`（36 passed）
- review：Round 3 双路评审全部 PASS（`review_code.md` `verdict: PASS`，`reviewed_scope: 57fdfb52266b97e5`；`review_test.md` `verdict: PASS`，`reviewed_scope: 57fdfb52266b97e5`；`coverage = 4/4` 全部 `TICK-VALID`；Round 1..2 全部 blocking finding 已修，遗留 3 条非阻断 minor `t0114_code_f0005/f0006/f0007` 统一挂账 `t0115`）
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 修复自绘混合列表页在固定吸顶筛选栏存在时 `ObservationDiffer` 误判 `NO_STRUCTURAL_CHANGE` / 疑似到底、`AvoidGuard` 单次拉黑同向滑动、`read_screen` 下一步丢图以及极值/全量检索首屏早停问题，覆盖 `AC-0001..AC-0004`。

### 长期文档闭环

- specs_index: standalone_voice_assistant（已在 `docs/specs/standalone_voice_assistant.md` front matter `tasks` 注册 `t0114`，并同步更新 `docs/blueprint/architecture.md` 与 `docs/blueprint/testing.md`）
