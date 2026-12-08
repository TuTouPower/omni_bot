# Task spec

## 背景

- 现象：当多动作连发 `[..., Finish]` 在前序动作（如 `Swipe`）已物理执行后于链尾遭遇 `FinishConsistencyVerifier` 拒绝时，会直接跳过 `waitAndCheckStuck(frame, session)` 帧回读与差量计算；同时 `src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt` 长期承载过多职责、体积逼近 800 行（当前约 790 行）。
- 影响：多动作连发尾部带 `Finish` 且被拒时，前序动作的 `cachedFrame` 刷新、`ObservationDiffer`、`StepOutcomeClassifier` 与 `StepMemoryLedger` 记录可能丢失；且 `local_agent_runtime.kt` 后续继续演进极易突破 800 行阈值影响可维护性。
- 根因：属于端侧状态机结构与控制流历史缺口（来自 `t059` 原有连发逻辑与渐进增长的函数复杂度，经 `t0114` code review 观察确认）：`LocalAgentRuntime.runChainStep` 在链尾遇到被拒的 `AgentAction.Finish` 时直接返回 `ResolveStep(StepResolution.Continue)`，导致 `executeActionChain` 提前退出而未对同链已执行的非 `Finish` 前序动作完成 `waitAndCheckStuck`；另 `LoopSession`/链步分派与 `ObservationDiffer.computeStructuralOrVisualDiff`、`FinishConsistencyVerifier.verify`、`AvoidGuard.recordStepOutcome`、`ObservationIndexer.buildIndexedObservation` 圈复杂度较高，`observation_indexer.kt:80-83` 对 `!hasIdentity` 无标签节点计数前可对齐第 85 行补做 `boundsToNormalizedCenter` 可见边界校验，且 `elements.size <= 2` 的 `imageOrCanvasHeavy` 极简页仍保留 `lastStepDigestChanged` 兼容（因现有 `CompactScreenshotTest` 在顶栏区域微调 `drawTestBitmap` 依赖该兼容行为）。
- 测试缺口：`HarnessAntiRepeatAndFinishTest` 未覆盖 `[Swipe, Finish(success)]` 连发链尾部 `Finish` 被 `FinishConsistencyVerifier` 拒绝后仍需为前序动作触发新帧回读与 `ObservationDiffer` 结算的场景。
- 线索：无（来源：`docs/tasks/t0114_self_drawn_list_false_bottom_and_premature_finish/review_code.md` Round 1 范围外观察与系统性 follow-up 建议）

## 契约区

### 范围

- **修复连发链尾 `Finish` 被拒时的前序动作回读丢失**：当同一连发序列中已有至少 1 个非 `Finish` 界面动作实际执行完毕，而后续 `AgentAction.Finish` 被 `FinishConsistencyVerifier` 拦截拒绝时，确保先对已执行的前序动作完成新帧等待回读（`waitAndCheckStuck`）、`ObservationDiffer` 结构/视觉差量计算、`StepOutcomeClassifier` 四档归类、`AvoidGuard` 与 `StepMemoryLedger` 记账及 `cachedFrame` 刷新，再携带终态核对拒绝原因进入下一轮决策。
- **按职责拆薄端侧运行时模块**：将 `LocalAgentRuntime` 中过度集中的会话状态、动作链逐步校验与执行分派、观察构建与动作后回读差量结算拆分为职责清晰、低圈复杂度的独立内部组件，保持 `LocalAgentRuntime` 对外入口契约简洁稳定，为后续输入路由、运行日志与开放 API 演进留出干净边界。
- **补齐无标签可交互节点可见边界过滤**：在 `ObservationIndexer` 统计无文本标签可交互节点（`unlabeledInteractiveCount`）前统一执行屏幕可见归一化边界校验，避免屏幕外或零面积无效节点虚增无标签计数。

### 非范围

- 不改变单步/多步连发上限（最多 4 步）与 VLM 协议 JSON 结构。
- 不在本任务中改动文本输入降级策略、风险提示文案或运行日志落盘逻辑（由后续串行任务承接）。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [x] AC-0001：当多动作连发序列（如 `[Swipe, Finish(success)]` 或 `[Tap, Finish(success)]`）中前序非 `Finish` 动作已实际执行，而链尾 `Finish` 被终态一致性核对拒绝时，运行时仍完整触发动作后新帧回读、结构与视觉差量计算、四档结果分类、轨迹账本记录与缓存帧更新，并将真实回读结果与终态拒绝提示一并注入下一轮模型请求。
- [x] AC-0002：当单步 `Finish`（同轮无前序已执行界面动作）被终态一致性核对拒绝时，不触发多余的新帧等待阻塞，直接记录终态核对缺口进入下一轮决策（连续被拒达上限时仍按既有规则转为 `partial` 或 `blocked`）。
- [x] AC-0003：观察索引在统计无标签可交互控件数量时排除屏幕可见范围外及零面积无效节点；职责拆分后的运行时在单步执行、多步连发、切包中断、护栏阻断、硬急停与终态核对全链路保持行为一致。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

全部 AC 可自动测试

## 上下文区

- 关联 spec：docs/specs/standalone_voice_assistant.md
- 来源：`t0114` Round 1 代码评审系统性跟进项（`docs/tasks/t0114_self_drawn_list_false_bottom_and_premature_finish/review_code.md`）

### 有意不测

- 不在本任务新增真机第三方应用黑盒手工用例（纯端侧运行时控制流与观察索引边界重构，由 JVM 单测全量覆盖确定性时序）。

### 测试策略

- **`HarnessAntiRepeatAndFinishTest`**：新增 `[Swipe, Finish(success)]` 与 `[Tap, Finish(success)]` 链尾 `Finish` 被 `FinishConsistencyVerifier` 拒绝的专项测试，断言新帧拉取次数、`ObservationDiffer` 差量回执、`StepMemoryLedger` 历史轨迹与下一轮缓存帧均反映前序已执行动作，同时覆盖单步 `Finish` 被拒不阻塞等新帧。
- **`ObservationIndexerTest`**：新增屏幕外负坐标/越界坐标无标签可点击节点用例，断言 `unlabeledInteractiveCount` 不计入不可见节点。
- **全量回归门禁**：运行 `docs/blueprint/testing.md` 定义的 `test_cmd`，确保拆分后既有全部端侧运行时与护栏单测全绿。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

- 无

### 风险与回退

- 风险：拆分 `LocalAgentRuntime` 会话与链步循环时，若遗漏 `guardBlocks`、`consecutiveStuck`、`cachedFrame` 或 `stop.isStopped()` 的状态同步点，可能改变边界中止码。
- 回退：将会话可变状态显式收敛到类型化会话对象并以单测锁定所有终态退出码（`STATUS_FINISHED`、`STATUS_STOPPED`、`STATUS_BLOCKED_*`、`STATUS_STUCK`），出现状态偏差时按失败断言精确定位修正。

### 依赖与约束

- 作为后续端侧运行时演进任务（`t0123`、`t0131`、`t0122`、`t0125`、`t0120`）的前置底座，消除大文件并发修改冲突。
- 严守 `AGENTS.md` 红线：不声明无障碍手势权限，不引入推测性配置与多余抽象层。

### Finalization 时更新的 blueprint

- `docs/blueprint/architecture.md`：同步端侧 `LocalAgentRuntime` 拆分后的职责组件说明及连发链尾 `Finish` 被拒时的前序动作回读结算规则。
- `docs/specs/standalone_voice_assistant.md`：在 front matter `tasks` 中登记 `t0115`。
