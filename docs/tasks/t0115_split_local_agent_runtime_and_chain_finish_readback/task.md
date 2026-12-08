# Task spec

## 背景

- 现象：当多动作连发 `[..., Finish]` 在前序动作（如 `Swipe`）已物理执行后于链尾遭遇 `FinishConsistencyVerifier` 拒绝时，会直接跳过 `waitAndCheckStuck(frame, session)` 帧回读与差量计算；同时 `src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt` 长期承载过多职责、体积逼近 800 行（当前约 790 行）。
- 影响：多动作连发尾部带 `Finish` 且被拒时，前序动作的 `cachedFrame` 刷新、`ObservationDiffer`、`StepOutcomeClassifier` 与 `StepMemoryLedger` 记录可能丢失；且 `local_agent_runtime.kt` 后续继续演进极易突破 800 行阈值影响可维护性。
- 根因：属于端侧状态机结构与控制流历史缺口（来自 `t059` 原有连发逻辑与渐进增长的函数复杂度，经 `t0114` code review 观察确认）：`LocalAgentRuntime.runChainStep` 在链尾遇到被拒的 `AgentAction.Finish` 时直接返回 `ResolveStep(StepResolution.Continue)`，导致 `executeActionChain` 提前退出而未对同链已执行的非 `Finish` 前序动作完成 `waitAndCheckStuck`；另 `LoopSession`/链步分派与 `ObservationDiffer.computeStructuralOrVisualDiff`、`FinishConsistencyVerifier.verify`、`AvoidGuard.recordStepOutcome`、`ObservationIndexer.buildIndexedObservation` 圈复杂度较高，`observation_indexer.kt:80-83` 对 `!hasIdentity` 无标签节点计数前可对齐第 85 行补做 `boundsToNormalizedCenter` 可见边界校验，且 `elements.size <= 2` 的 `imageOrCanvasHeavy` 极简页仍保留 `lastStepDigestChanged` 兼容（因现有 `CompactScreenshotTest` 在顶栏区域微调 `drawTestBitmap` 依赖该兼容行为）。
- 测试缺口：`HarnessAntiRepeatAndFinishTest` 未覆盖 `[Swipe, Finish(success)]` 连发链尾部 `Finish` 被 `FinishConsistencyVerifier` 拒绝后仍需为前序动作触发新帧回读与 `ObservationDiffer` 结算的场景。
- 线索：无（来源：`docs/tasks/t0114_self_drawn_list_false_bottom_and_premature_finish/review_code.md` Round 1 范围外观察与系统性 follow-up 建议）
