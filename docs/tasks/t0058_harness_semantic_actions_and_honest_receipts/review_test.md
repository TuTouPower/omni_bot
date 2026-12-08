# Task review t058（reviewer_focus: 测试）

- task：`t058_harness_semantic_actions_and_honest_receipts`
- spec：`docs/tasks/t058_harness_semantic_actions_and_honest_receipts/task.md`
- diff_anchor：`e72884d9f3e8e5e41636f89ebcd4d0043ddb3931`
- target：`git diff e72884d9f3e8e5e41636f89ebcd4d0043ddb3931`
- round：1
- reviewed_at：2026-12-08T01:55:00+08:00

reviewed_scope: 04ad9b4ad36ec928

## Findings

无（0 条新发现）。

## 结论

- 改测方向复核：本轮对既有测试文件零修改（未篡改、放宽或删除任何既有断言），既有 55 个 `:app` 测试套件（含 `VlmProtocolTest`、`KeyboardlessTextRouterTest`、`AndroidTextSinksTest`、`HarnessObservationTriageTest`）与 `:testapp` 全部原样兼容通过；仅新增 2 个 `< 600` 行的独立测试文件（457 行与 231 行）覆盖 `t058` 新增语义动作与诚实回执契约，改测方向完全合规。
- 本轮新发现：0 条
- 未进表的提示：`src/app/src/test/java/com/aiou/agent/agent/HarnessTextInputReceiptTest.kt`（Lines 174-200）已完整串联 `NODE_SET_TEXT -> IME_COMMIT_TEXT -> MOUSE_PASTE_MENU -> SOFT_KEYBOARD_TAP` 降级链，页面数字盘分支由既有原样通过的 `KeyboardlessTextRouterTest` 覆盖；后续若扩展数字输入场景可在同一回执测试中顺带纳入 `PAGE_KEYPAD` 回执断言（不构成阻塞）。
- 总体判断：新增测试真实驱动生产链路、断言严密、无危险测试模式，完整覆盖全部 3 条 AC 且既有测试零破坏，满足 `review_level: full` 测试准出标准。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。由 `src/app/src/test/java/com/aiou/agent/agent/HarnessSemanticActionsTest.kt` Lines 101-274 自动测试验证：Lines 112-139 断言 `click` 按 `fruitTea.ref`（附带兜底坐标时仍满足 `usedCoordinateFallback == false`）与 `long_press` 按 `"芝 士 果 茶"` + `duration_ms = 1100` 优先精确命中控件中心并保留 `durationMs == 1100`；Lines 141-168 断言找不到目标且有坐标时兜底为 `AgentAction.Tap(610, 520)`（`usedCoordinateFallback == true`），无兜底时返回 `ActionErrorCode.TARGET_NOT_FOUND`（`retryable == true`，`hint` 与 `candidates` 均含 `"芝士果茶"`）；Lines 170-215 断言 `swipe` 的 `short`（`shortSpan in 160..499`）与 `long`（`longSpan > shortSpan && longSpan >= 500`）幅度、顶底左右安全区（`y in 160..840`、`x in 120..880`）及指定容器 `specContainer.ref` 交集轨迹约束；Lines 217-274 断言非法状态拒绝（`ActionErrorCode.INVALID_FINISH_STATUS`）及 `LocalAgentRuntime.run` 对 `FinishStatus.SUCCESS` / `PARTIAL` / `BLOCKED` 三态与 `STATUS_FINISHED*` 结果的精确映射。
- AC-0002：TICK-VALID，re_verified。由 `src/app/src/test/java/com/aiou/agent/agent/HarnessTextInputReceiptTest.kt` Lines 29-230 自动测试验证：Lines 161-172 断言 `clearFirst = true, submit = true` 清空 `"旧备注"`、写入 `"少冰三分糖"`、即时回读核验（`verified == true`, `readbackPreview == "少冰三分糖"`）并触发 `SubmitRoute.PAGE_SUBMIT_BUTTON`；Lines 174-200 断言 `setTextAllowed = false` 时在 `sdkInt = 33` 优先经 `InputRoute.IME_COMMIT_TEXT` 整段提交（`pointerEvents.isEmpty()`），在 `sdkInt = 32` 按序降级至 `InputRoute.MOUSE_PASTE_MENU` 与 `InputRoute.SOFT_KEYBOARD_TAP` 且全程零实体键盘指令；Lines 202-215 断言静默丢弃写入时诚实回报 `verified == false`、`submitted == false` 与 `"回读不一致"` 且不盲点提交；Lines 217-229 断言密码框拒绝追加写入（抛出 `ActionErrorCode.PASSWORD_FIELD_RESTRICTED`）且 `refreshAndReadback()` 返回 `isPassword == true` 与 `text == null`。
- AC-0003：TICK-VALID，re_verified。由 `src/app/src/test/java/com/aiou/agent/agent/HarnessSemanticActionsTest.kt` Lines 276-456 自动测试验证：Lines 284-296 断言仅帧摘要变化（`digest-1 -> digest-2`）而窗口与树未变时输出 `StructuralChangeKind.NO_STRUCTURAL_CHANGE`、`effectiveChanged == false` 且 `summaryText` 含 `"结构无变化"`；Lines 298-354 分别断言新浮窗 `NEW_OVERLAY_OR_DIALOG`、跨包切换 `APP_OR_PAGE_SWITCH` 与同页节点变化 `ELEMENTS_CHANGED`；Lines 356-389 区分正常滑动推进（`swipeBoundarySuspected == false`）与滑到底部内容首尾未更新（`swipeBoundarySuspected == true`、`effectiveChanged == false`、`summaryText` 含 `"疑似已到底部或未命中可滚动区域"`）；Lines 391-456 验证空树回退 `EMPTY_TREE_VISUAL_FALLBACK` 及 `LocalAgentRuntime` 第 2 步 `ObservationView` 中 `screenChangedSinceLastAction == false` 且 `lastReceiptSummary` 含 `"疑似已到底部或未命中可滚动区域"`。

coverage = 3 / 3

verdict: PASS
