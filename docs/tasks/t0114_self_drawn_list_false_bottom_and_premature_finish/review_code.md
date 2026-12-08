# Task review t0114（reviewer_focus: 代码）

- task：`t0114_self_drawn_list_false_bottom_and_premature_finish`
- spec：`docs/tasks/t0114_self_drawn_list_false_bottom_and_premature_finish/task.md`
- diff_anchor：`31047e2400ff1c13b9aef9fc1d88d232e36029df`
- target：`git diff 31047e2400ff1c13b9aef9fc1d88d232e36029df`
- round：1
- reviewed_at：2026-12-08T14:30:00+08:00
    reviewed_scope: 88ecc6c1e38c5cb6

## Findings

### t0114_code_f0001 - `FinishConsistencyVerifier` 在混合自绘页将纯边缘微变误判为视觉推进放行，未拦截 `NO_CHANGE` 抢答

- 严重度：important
- 锚点：行为缺陷（在 `imageOrCanvasHeavy = true` 且 `elements.size > 2` 的混合页上，非滑动动作如 `Tap`/`LongPress` 未推进主区内容、仅触发顶栏时钟或边缘微变时，`FinishConsistencyVerifier` 错误放行 `finish(success)`，破坏终态复核对 `NO_CHANGE` 抢答的拦截）
- 位置：`src/app/src/main/java/com/aiou/agent/agent/finish_verifier.kt:89-96`、`src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt:593-594`
- 问题：`local_agent_runtime.kt:593-594` 将 `lastStepVisualProgressed` 设为 `diff.kind == StructuralChangeKind.VISUAL_CONTENT_CHANGED`，同时仍将 `lastStepDigestChanged` 设为 `diff.kind == VISUAL_CONTENT_CHANGED || newer.digest != frame.digest`。而在 `finish_verifier.kt:89-90` 中，`sparseVisualProgressed` 写为 `(lastStepDigestChanged || lastStepVisualProgressed) && (currentIndexed == null || currentIndexed.elements.size <= 2 || currentIndexed.imageOrCanvasHeavy)`。当 `imageOrCanvasHeavy = true` 的混合页执行 `Tap`/`LongPress` 未命中任何有效控件（`ObservationDiffer` 通过 `VisualContentDelta` 判定主区未推进、输出 `NO_STRUCTURAL_CHANGE` 且 `swipeBoundarySuspected = false`，`StepOutcomeClassifier` 判定 `NO_CHANGE`），但同时发生顶栏时钟跳动或角落动画微变导致 `newer.digest != frame.digest` 时，`lastStepDigestChanged` 为 `true` 而 `lastStepVisualProgressed` 为 `false`。随后模型若立即输出 `finish(success)`，`sparseVisualProgressed` 会因 `lastStepDigestChanged && currentIndexed.imageOrCanvasHeavy` 变为 `true`，直接抵消 `actionableNoChange` 检查（`!sparseVisualProgressed` 为 `false`）并放行 `FinishVerification.Allow`，使本次任务在动作无效的情况下谎报 `STATUS_FINISHED`。
- 建议：对于 `currentIndexed.imageOrCanvasHeavy && currentIndexed.elements.size > 2` 的混合自绘页，仅应依据经过内容主区差量确认的 `lastStepVisualProgressed` 触发放行，不能将原始 JPEG `lastStepDigestChanged` 混入放行条件（`val sparseVisualProgressed = lastStepVisualProgressed || (lastStepDigestChanged && (currentIndexed == null || currentIndexed.elements.size <= 2))`）。

### t0114_code_f0002 - `AvoidGuard` 对坐标滑动或带坐标的语义滑动一律按 `short` 归桶，破坏滑动幅度隔离

- 严重度：important
- 锚点：行为缺陷（模型输出带起止坐标的长滑或依据提示词模板同时输出 `x1,y1,x2,y2` 与 `direction/magnitude` 时，`AvoidGuard` 将其全部归入 `swipe:<dir>:short`，导致短滑被拉黑后长滑被误拦截、或长滑失败反向封死短滑）
- 位置：`src/app/src/main/java/com/aiou/agent/agent/anti_repeat_guard.kt:204-209`（联动 `src/app/src/main/java/com/aiou/agent/agent/vlm_protocol.kt:708-716`）
- 问题：`anti_repeat_guard.kt:205-207` 对 `AgentAction.Swipe` 提取桶键时，方向会在 `semanticDirection == null` 时通过 `inferDirection(resolved)` 从物理坐标推算，但幅度却写死为 `(raw as? AgentAction.Swipe)?.semanticMagnitude?.wireValue ?: "short"`，容器作用域直接拼接未做空白修剪或 `"full"`/`"content"` 归一化的 `containerTarget`。而 `ActionParser.parseSwipeOrScroll`（`vlm_protocol.kt:708-716`）在输入同时存在 `x1,y1,x2,y2`（例如模型沿用 `PromptAssembler` 模板字段并填入长滑坐标 `(500,810->500,190)` 和 `"magnitude":"long"`）或纯坐标滑动时，会先命中坐标分支返回 `semanticDirection = null`、`semanticMagnitude = null`、`containerTarget = null` 的 `AgentAction.Swipe`。结果导致：当 `swipe(up, short)` 连续 2 次无变化被 `AvoidGuard` 拦截后，模型切换为坐标长滑 `(500,810->500,190)` 仍会命中 `"swipe:up:short"` 被直接硬拦截；反之两次坐标长滑失败也会错误封死 `"swipe:up:short"`。
- 建议：在 `AvoidGuard` 中补充与 `inferDirection` 对称的 `inferMagnitude(resolved)`（按位移主轴跨度 `maxOf(abs(x2 - x1), abs(y2 - y1)) >= 500` 判 `"long"`，否则 `"short"`）作为 `semanticMagnitude == null` 时的兜底；并对 `containerTarget` 做 `trim()` 且将 `"full"`/`"content"` 归一化为空作用域（与 `SemanticActionResolver.resolveSwipeContainer` 对齐）。

### t0114_code_f0003 - 极值任务滑动后插入 `Wait` 会覆盖 `lastExecutedAction`，且 `AvoidGuard` 滑动指引缺少幅度切换提示

- 严重度：minor
- 锚点：AC-0002 / AC-0003 边界与指引完善
- 位置：`src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt:481`、`src/app/src/main/java/com/aiou/agent/agent/finish_verifier.kt:114`、`src/app/src/main/java/com/aiou/agent/agent/anti_repeat_guard.kt:234`
- 问题：1）在开放式极值检索任务中，模型在首屏外滑出新列表页（`lastExecutedAction = Swipe`、`lastStepOutcome = PROGRESSED`、`lastStepSwipeBoundary = false`）后，若先执行一次 `Wait(...)` 等待异步图片加载，再立刻输出 `finish(success)`，`local_agent_runtime.kt:481` 会把 `lastExecutedAction` 覆盖为 `Wait`、`lastOutcomeTier` 变为 `UNCERTAIN`，从而绕过 `finish_verifier.kt:114` 的「刚滑出新内容尚未确认到底」拦截；2）`anti_repeat_guard.kt:234` 的滑动切换指引文本为「改用反向滑动、指定可滚动容器 @编号 或直接点击可见条目」，未提示模型可切换滑动幅度（`short` ↔ `long`）。
- 建议：1）`local_agent_runtime.kt:481` 在更新 `lastExecutedAction` 时可参考 `updateTextVerificationState` 策略对 `AgentAction.Wait` 保留前序可判定动作（或由 `LoopSession` 独立追踪待确认触底的滑动状态直至出现 `lastStepSwipeBoundary` 或页面切换）；2）在 `anti_repeat_guard.kt:234` 补充「切换滑动幅度（short/long）」提示。

### t0114_code_f0004 - `ObservationDiffer.compute` 圈复杂度过高且本 task 继续增加分支嵌套

- 严重度：minor
- 锚点：圈复杂度标准（函数 CC ≥ 15 且本 task 新增分支/嵌套）
- 位置：`src/app/src/main/java/com/aiou/agent/agent/honest_receipt_diff.kt:67-221`
- 问题：`ObservationDiffer.compute` 原本已包含空参回退、双空树、包名切换、弹窗出现、页签切换、结构未变/变化与底部检测等多层分支，手算 McCabe 控制分支数约 16（含 `&&`/`||` 短路分支约 35），已超过 ≥ 15 阈值；本 task 在 `honest_receipt_diff.kt:164-186` 继续在其中新增 `visualHeavyHybrid && (structureUnchanged || swipeStuckStructurally)` 与内嵌 `if (visualContentChanged)` 分支，可读性与回归排查成本上升。
- 建议：将 `visualHeavyHybrid` 分支及结构变化文本拼装抽取为独立私有辅助函数（如 `computeVisualHeavyDiff` / `computeStructuralElementsDiff`），降低 `compute` 单函数圈复杂度。

## 结论

- 本轮新发现：4 条（important 2 条，minor 2 条）
- 未进表的提示：
    - **文件过大提示（按降级规则不进 finding 表）**：`src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt` 物理行数由 752 行净增至 **801 行**（+49 行，达到实现源码 ≥ 800 行 important 阈值且 diff 未说明不可拆硬约束）；`src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt` 由 462 行增至 **463 行**（+1 行，超过 400 行 minor 阈值）。
    - **圈复杂度 ≥ 10 提示（不进 finding 表）**：`FinishConsistencyVerifier.verify`（`src/app/src/main/java/com/aiou/agent/agent/finish_verifier.kt:37-124`，10 个 `if`/分支及若干复合布尔判断，本 task 新增极值判断分支）与 `ObservationIndexer.buildIndexedObservation`（`src/app/src/main/java/com/aiou/agent/service/observation_indexer.kt:45-166`，多层循环与条件判断，本 task 在过滤与角色映射各加 1 枝），建议后续拆小函数。
    - **范围外观察**：`LocalAgentRuntime.runChainStep`（`src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt:442-444`，属 `t059` 原有连发逻辑，本 task 未改动）在连发序列 `[Swipe, Finish]` 于第 2 步遭 `FinishConsistencyVerifier` 拒绝时会直接返回 `ResolveStep(StepResolution.Continue)`，导致 `executeActionChain` 提前退出而跳过 `waitAndCheckStuck(frame, session)`，使刚在同链物理执行过的 `Swipe` 既未刷新 `cachedFrame` 也未计算 `ObservationDiffer`。
    - **7 视角正交扫描确认**：安全（无新增危险权限、无 `canPerformGestures`、密码框仍掩码 `***` 且不入 `contentSample`/日志）、性能与资源（8×12 采样仅 96 像素读取且缩放临时 `Bitmap` 已在 `finally` 回收）、契约/Breaking（新增字段与函数参数均带默认参数兼容现有调用，含 `ByteArray?` 的数据类均重写 `equals`/`hashCode`）、健壮性（宽高\<=0/已回收校验与坐标 `coerceIn`、无符号字节 `& 0xFF`）、文档与规格（`docs/specs/standalone_voice_assistant.md`、`docs/blueprint/architecture.md`、`docs/blueprint/testing.md` 已同步且无美团专属硬编码）均已逐项扫过；`LocalAgentRuntime.acquireStepFrame` 经核对与 `waitAndCheckStuck` 的 `waitNewerThan` + `session.cacheFrame` 闭环正常，执行 `Swipe`/`Wait` 后已用新帧覆盖缓存帧。
- 总体判断：存在 2 个未解决的 `important` 行为缺陷（混合自绘页非滑动 `NO_CHANGE` 边缘微变被 `FinishConsistencyVerifier` 误放行、`AvoidGuard` 将坐标滑动一律按 `short` 归桶破坏幅度隔离），本轮判 FAIL。
- 系统性 follow-up：建议拆分子任务重构 `src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt`（801 行）并修复多动作连发 `[..., Finish]` 被拒后跳过 `waitAndCheckStuck` 帧回读的历史缺口（建议 slug：`split_local_agent_runtime_and_chain_finish_readback`）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。已核对 `capture_scale.kt:64-97`、`honest_receipt_diff.kt:15-44,164-186`、`local_agent_runtime.kt:579-594` 及四向滑动/点按与边缘微变处理逻辑，并复跑全量 `:app:testDebugUnitTest`（307 tests, 0 failures）验证通过。
- AC-0002：TICK-VALID，re_verified。已核对 `observation_indexer.kt:78-165`、`accessibility_ui_observer.kt:211-216,295-300`、`local_agent_runtime.kt:264-266` 与 `anti_repeat_guard.kt:93-100,204-209`，可滚动容器保留、`read_screen` 自绘提示与不丢图及语义滑动双次阈值分桶均已落实并通过单测；坐标形式滑动的幅度归桶回退问题另记 `t0114_code_f0002`。
- AC-0003：TICK-VALID，re_verified。已核对 `prompt_assembler.kt:83-85`、`finish_verifier.kt:89-122` 及 `local_agent_runtime.kt:480,756-776`，极值排序/真底提示词及未滑动/未到底拦截与真实触底/排序/纯问答放行逻辑已落实并通过单测；非滑动 `NO_CHANGE` 边缘微变在混合自绘页过放行缺陷另记 `t0114_code_f0001`。
- AC-0004：TICK-VALID，re_verified。已核对 `local_agent_runtime.kt:116-124,200-229,479-481,571-600` 多页帧采样传递与触底闭环，并复跑 `HarnessSelfDrawnListAndExtremumTest` 及全量 `:app:testDebugUnitTest`（307 tests, 0 failures）验证通过。

coverage = 4/4

verdict: FAIL

## Round 2 (2026-12-08T15:03:34+08:00)

- task：`t0114_self_drawn_list_false_bottom_and_premature_finish`
- spec：`docs/tasks/t0114_self_drawn_list_false_bottom_and_premature_finish/task.md`
- diff_anchor：`31047e2400ff1c13b9aef9fc1d88d232e36029df`
- target：`git diff 31047e2400ff1c13b9aef9fc1d88d232e36029df`
- round：2
- reviewed_at：2026-12-08T15:03:34+08:00
    reviewed_scope: 1071cc14b8c603ae

## Findings

### t0114_code_f0005 - `FinishConsistencyVerifier` 对 `elements.size <= 2` 的自绘页仍允许 `lastStepDigestChanged` 绕过视觉差量结论

- 严重度：minor
- 锚点：边界条件（`imageOrCanvasHeavy = true` 且 `elements.size in 1..2` 极简混合页的非滑动 `NO_CHANGE` 场景）
- 位置：`src/app/src/main/java/com/aiou/agent/agent/finish_verifier.kt:113-114`
- 问题：`sparseVisualProgressed` 当前实现为 `lastStepVisualProgressed || (lastStepDigestChanged && (currentIndexed == null || currentIndexed.elements.size <= 2))`。当一个自绘页恰好仅有 1–2 个原生节点（例如仅剩 `@1 返回` 与 `@2 列表`，此时 `ObservationIndexer` 同样会标 `imageOrCanvasHeavy = true`），若 `Tap` 未命中且仅顶栏时钟跳变导致 `VisualContentDelta` 判定主区未推进（`lastStepVisualProgressed = false`、`NO_CHANGE`）但 `lastStepDigestChanged = true`，`currentIndexed.elements.size <= 2` 仍会使 `sparseVisualProgressed = true` 并跳过 `actionableNoChange` 拦截（对 `elements.size > 2` 的混合自绘页已彻底消除；未滑动极值任务仍由 `checkExtremumPrematureFinish` 拦截）。
- 建议：在 `ObservationDiffer` 已对所有 `imageOrCanvasHeavy` 页面计算 `lastStepVisualProgressed`（缺采样时亦会自动回退 `digestChanged`）的前提下，将回退分支收紧为 `(lastStepDigestChanged && (currentIndexed == null || (!currentIndexed.imageOrCanvasHeavy && currentIndexed.elements.size <= 2)))`。

### t0114_code_f0006 - 本 task 新增或拆出后仍高分支复杂度的函数圈复杂度超过 15

- 严重度：minor
- 锚点：圈复杂度标准（函数 CC ≥ 15 且本 task 新建或继续增加分支/嵌套）
- 位置：`src/app/src/main/java/com/aiou/agent/agent/honest_receipt_diff.kt:168-236`、`src/app/src/main/java/com/aiou/agent/agent/finish_verifier.kt:60-141`、`src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt:573-636`、`src/app/src/main/java/com/aiou/agent/agent/anti_repeat_guard.kt:124-174`、`src/app/src/main/java/com/aiou/agent/service/observation_indexer.kt:45-166`
- 问题：按 `if` / 循环 / `when` 分支 / `?.let` 及短路 `&&` `||` 估算，本轮新建的 `ObservationDiffer.computeStructuralOrVisualDiff` 约 18（8 处 `if` 与 10 处 `&&`/`||`），且本 task 新增分支的 `FinishConsistencyVerifier.verify`（约 19–28）、`LocalAgentRuntime.waitAndCheckStuck`（约 20）、`AvoidGuard.recordStepOutcome`（约 18）与 `ObservationIndexer.buildIndexedObservation`（>20）均达 CC ≥ 15 阈值；上述函数控制流当前逻辑正确、未产生状态分叉，但后续演进维护成本较高。
- 建议：可结合已有重构草稿 `t0115` 进一步将 `computeStructuralOrVisualDiff`、`verify` 的 `actionableNoChange` 条件块及 `waitAndCheckStuck` 的状态迁移抽取为独立小函数。

## 结论

- 前轮 finding 复核：
    - `t0114_code_f0001`（important）：**已消除**。`local_agent_runtime.kt:595-598` 将 `lastStepVisualProgressed` 严格限定为 `VISUAL_CONTENT_CHANGED` 或有效的 `EMPTY_TREE_VISUAL_FALLBACK`，`finish_verifier.kt:113-114` 已移除 `currentIndexed.imageOrCanvasHeavy` 对原始 `lastStepDigestChanged` 的放行入口，混合自绘页（`elements.size > 2`）非滑动 `NO_CHANGE` 仅边缘微变可被正确拦截（1–2 节点极简边界另记 `t0114_code_f0005`）。
    - `t0114_code_f0002`（important）：**已消除**。`anti_repeat_guard.kt:204-210, 232-243, 259` 已补充 `inferMagnitude(resolved)`（主轴跨度 `>= 500` 判 `long`，否则 `short`）与 `normalizeSwipeContainer`（`trim()`、将 `full`/`content` 归一化为空作用域、其余经 `foldText` 折叠），使纯坐标或带坐标滑动与语义滑动按相同幅度/作用域分桶隔离。
    - `t0114_code_f0003`（minor）：**已消除**。`local_agent_runtime.kt:46, 218, 483, 600-608` 与 `finish_verifier.kt:159-160` 引入 `hasUnconfirmedScroll` 且不再让 `Wait` 覆盖 `lastExecutedAction`，滑动推进后插入 `Wait` 仍会被未到底复核拦截直至确认到底或排序/切页；`anti_repeat_guard.kt:248` 已补充「切换滑动幅度（short/long）」指引。
    - `t0114_code_f0004`（minor）：**已消除**。`honest_receipt_diff.kt:67-280` 已将原 `ObservationDiffer.compute` 拆分为 `computeMissingIndexDiff`、`computeEmptyTreeDiff`、`detectOverlayDiff`、`computeStructuralOrVisualDiff`、`computeVisualHeavyDiff` 与 `buildNoChangeDiff`，`compute` 本身圈复杂度已降至约 11。
- 本轮新发现：2 条（critical 0 条，important 0 条，minor 2 条）
- 未进表的提示：
    - **文件过大提示（按降级规则不进 finding 表）**：`src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt` 物理行数由基线 752 行净增至 **790 行**（+38 行，已从 Round 1 的 801 行压回 800 行以下，仍达 ≥ 400 行 minor 阈值，已关联草稿 `t0115`）；`src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt` 由 462 行增至 **463 行**（+1 行，超 400 行 minor 阈值）。
    - **圈复杂度 ≥ 10 提示（不进 finding 表）**：`VisualContentDelta.hasSubstantiveChange`（`honest_receipt_diff.kt:20-44`，含短路约 10）、`ObservationDiffer.compute`（`honest_receipt_diff.kt:67-108`，含短路约 11）、`PromptAssembler.assembleSystemPrompt`（`prompt_assembler.kt:32-88`，约 11）与 `AccessibilityUiObserver.extractObservedNode`（`accessibility_ui_observer.kt:291-320`，约 10）。
    - **范围外/系统性观察（已登记 `t0115`）**：`LocalAgentRuntime.verifyAndFinishOrContinue` 在 `inChainAfterProgress = true`（如历史有未确认滑动 `hasUnconfirmedScroll = true` 后连发 `[Tap("非排序按钮"), Finish(success)]`）时将 `hasUnconfirmedScroll` 置 `false` 且未执行 `waitAndCheckStuck`，属 `t059` 连发链尾 `Finish` 跳过回读的同一结构缺口，后续在 `t0115` 统一补全回读结算。
    - **7 视角正交扫描确认**：安全（无新增危险权限或 `canPerformGestures`，无特定第三方包名硬编码补丁，密码框掩码 `***` 不入 `contentSample` 或日志）、性能与资源（`8×12` 仅 96 像素采样且缩放 `Bitmap` 在 `finally` 回收、`captureFromScreenshot` 确保非 `HARDWARE` 位图）、契约/Breaking（`contentSample` 与新增参数带默认值，`AgentFrame`、`JpegFrame`、`CaptureShotResult.Success` 均重写 `equals`/`hashCode`）、健壮性（宽高 `<=0`/已回收保护、坐标 `coerceIn`、无符号字节 `& 0xFF`）、文档与规格（`docs/specs/standalone_voice_assistant.md`、`docs/blueprint/architecture.md`、`docs/blueprint/testing.md` 已同步）均已复核无阻塞缺陷。
- 总体判断：Round 1 全部 4 条 finding（含 2 条 `important`）均已在当前 diff 中真实消除，本轮仅发现 2 条非阻断 `minor` 问题且 `AC-0001..AC-0004` 实现均成立，本轮判 PASS。
- 系统性 follow-up：已有草稿 `t0115`（`docs/tasks/t0115_split_local_agent_runtime_and_chain_finish_readback/task.md`）跟踪拆分 `local_agent_runtime.kt` 与修复连发末尾 `Finish` 被拒跳过回读（建议合并纳入 `hasUnconfirmedScroll` 连发结算及上述高 CC 拆小）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。已核对 `capture_scale.kt:64-97`、`honest_receipt_diff.kt:15-44,67-280`、`anti_repeat_guard.kt:33-39` 与 `local_agent_runtime.kt:581-598` 四向滑动/点按与顶底栏边缘微变判定，并实跑 `:app:testDebugUnitTest` 与 `:app:lintDebug`（307 tests, 0 failures）通过。
- AC-0002：TICK-VALID，re_verified。已核对 `observation_indexer.kt:78-164`、`accessibility_ui_observer.kt:211-216,298-317`、`local_agent_runtime.kt:266-268` 与 `anti_repeat_guard.kt:154-259` 可滚动容器保留、`read_screen` 不丢图提示及滑动双次无变化阈值与方向/幅度/归一化容器隔离，并通过 `:app:testDebugUnitTest` 验证。
- AC-0003：TICK-VALID，re_verified。已核对 `prompt_assembler.kt:83-85`、`finish_verifier.kt:32-169` 与 `local_agent_runtime.kt:481-483,595-608` 极值排序/真底指引、混合页 `lastStepVisualProgressed` 精确放行与未滑动/插 `Wait` 未到底拦截及排序/真底/纯问答放行逻辑，并通过 `:app:testDebugUnitTest` 验证。
- AC-0004：TICK-VALID，re_verified。已核对 `local_agent_runtime.kt:117-125,200-220,481-483,573-636` 帧缓存复用与多页内容区视觉采样传递触底闭环，并实跑 `HarnessSelfDrawnListAndExtremumTest` 及全量 `:app:testDebugUnitTest`（307 tests, 0 failures）与 `:app:lintDebug` 验证通过。

coverage = 4/4

verdict: PASS

## Round 3 (2026-12-08T15:26:43+08:00)

- task：`t0114_self_drawn_list_false_bottom_and_premature_finish`
- spec：`docs/tasks/t0114_self_drawn_list_false_bottom_and_premature_finish/task.md`
- diff_anchor：`31047e2400ff1c13b9aef9fc1d88d232e36029df`
- target：`git diff 31047e2400ff1c13b9aef9fc1d88d232e36029df`
- round：3
- reviewed_at：2026-12-08T15:26:43+08:00

reviewed_scope: 57fdfb52266b97e5

## Findings

### t0114_code_f0007 - 保留 `selfClickable` 无标签节点后，未校验可见边界即计入 `unlabeledInteractiveCount`

- 严重度：minor
- 锚点：边界条件（`extractObservedNode` 新增保留 `selfClickable` 无标签节点后的 `ObservationIndexer` 计数一致边界）
- 位置：`src/app/src/main/java/com/aiou/agent/service/observation_indexer.kt:80-86`（联动 `src/app/src/main/java/com/aiou/agent/service/accessibility_ui_observer.kt:297-303`）
- 问题：Round 3 在 `accessibility_ui_observer.kt:297-302` 保留了 `selfClickable`（`node.isClickable`）无标签无 `viewId` 节点，使其正确流向 `ObservationIndexer` 统计 `unlabeledInteractiveCount`；同时 `if (selfClickable) true else isSelfOrParentClickable(node)` 避免了对纯装饰子节点误计数及冗余 `parent` 访问，`buildUiSnapshot` 与 `CallScreenDetector` 亦不受影响。但在 `observation_indexer.kt:80-83` 中，对 `!hasIdentity` 节点直接执行 `if (node.clickable) unlabeledInteractiveCount++` 后 `continue`，未像第 85–87 行那样先经 `boundsToNormalizedCenter(node.bounds, screenWidth, screenHeight)` 过滤 `0×0` 或离屏节点；真机若存在隐藏/离屏 `0×0` 可点占位节点时可能略微偏高估计 `unlabeledInteractiveCount`。
- 建议：在 `observation_indexer.kt:80-83` 的 `unlabeledInteractiveCount++` 前补充 `boundsToNormalizedCenter(node.bounds, screenWidth, screenHeight) != null` 校验，与第 85–87 行保持一致（可随 `t0115` 一并收口）。

## 结论

- 前轮 finding 复核：
    - `t0114_code_f0005`（minor）：**仍存在（非阻断，已转 `t0115`）**。`finish_verifier.kt:113-114` 仍为 `(lastStepDigestChanged && (currentIndexed == null || currentIndexed.elements.size <= 2))`，实施侧已说明为兼容既有 `CompactScreenshotTest` 顶栏变色用例并记录至 `t0115`。
    - `t0114_code_f0006`（minor）：**仍存在（非阻断，已转 `t0115`）**。`computeStructuralOrVisualDiff`、`verify`、`waitAndCheckStuck`、`recordStepOutcome`、`buildIndexedObservation` 尚未拆分，已记录至 `t0115`。
- 本轮新发现：1 条（critical 0 条，important 0 条，minor 1 条）
- 未进表的提示：
    - **Round 3 改动核对**：`accessibility_ui_observer.kt:297-303` 仅保留 `node.isClickable` 自身可点无标签节点，`ObservationIndexer.buildIndexedObservation`（`observation_indexer.kt:78-82`）对其因 `!hasIdentity` 只计数 `unlabeledInteractiveCount++` 而不写入 `elements`/`formattedText`，既修复了 4+ 个吸顶按钮存在时真机 `unlabeledInteractiveCount` 归零漏判 `imageOrCanvasHeavy` 的盲区，又不污染 `@N` 编号列表，亦未影响 `buildUiSnapshot`（`clickableTargets` 仍要求 `label` 或 `viewId` 非空）与 `CallScreenDetector`。
    - **文件过大提示（按降级规则不进 finding 表）**：`src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt` **790 行**（净增 +38 行，≥ 400 行 minor 阈值，已转 `t0115`）、`src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt` **463 行**（净增 +1 行，≥ 400 行 minor 阈值）；`accessibility_ui_observer.kt` 334 行（< 400 行）。
    - **圈复杂度 ≥ 10 提示（不进 finding 表）**：`AccessibilityUiObserver.extractObservedNode`（`accessibility_ui_observer.kt:291-321`，含本轮新增 `selfClickable` 分支约 13）、`VisualContentDelta.hasSubstantiveChange`（`honest_receipt_diff.kt:20-44`，约 10）、`ObservationDiffer.compute`（`honest_receipt_diff.kt:67-108`，约 11）、`PromptAssembler.assembleSystemPrompt`（`prompt_assembler.kt:32-88`，约 11）。
    - **范围外/系统性观察**：与 Round 2 一致（`LocalAgentRuntime.verifyAndFinishOrContinue` 在 `inChainAfterProgress = true` 连发 `[Tap, Finish]` 场景下对 `hasUnconfirmedScroll` 的结算已由 `t0115` 承接）。
    - **7 视角正交扫描确认**：安全（无新增危险权限或 `canPerformGestures`，无第三方包名硬编码，密码框仍掩码 `***`；`selfClickable` 无标签节点不进 `formattedText` 也不携带文本）、性能与资源（`selfClickable` 短路反而省去了对自身可点节点的 `node.parent` 读取与回收）、契约/Breaking、健壮性、文档与规格均已复核无阻塞缺陷。
- 总体判断：Round 3 新增的 `accessibility_ui_observer.kt` 修复精准闭合了真机多按钮吸顶栏漏统无标签卡片的边界且无回归风险，全量交付仅存非阻断 `minor`（`f0005`、`f0006`、`f0007`），`AC-0001..AC-0004` 均成立，本轮判 PASS。
- 系统性 follow-up：已有草稿 `t0115`（`docs/tasks/t0115_split_local_agent_runtime_and_chain_finish_readback/task.md`）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。已核对 `capture_scale.kt:64-97`、`honest_receipt_diff.kt:15-44,67-280`、`anti_repeat_guard.kt:33-39` 与 `local_agent_runtime.kt:581-598` 四向滑动/点按与顶底栏边缘微变判定，并实跑 `:app:testDebugUnitTest`（307 tests, 0 failures）与 `:app:lintDebug` 验证通过。
- AC-0002：TICK-VALID，re_verified。已核对 `accessibility_ui_observer.kt:211-216,297-318`、`observation_indexer.kt:78-164`、`local_agent_runtime.kt:266-268` 与 `anti_repeat_guard.kt:154-259` 保留 `selfClickable` 无标签卡片与 `scrollable` 容器、`read_screen` 不丢图提示及滑动双次阈值与方向/幅度/归一化容器隔离，并通过 `:app:testDebugUnitTest` 验证。
- AC-0003：TICK-VALID，re_verified。已核对 `prompt_assembler.kt:83-85`、`finish_verifier.kt:32-169` 与 `local_agent_runtime.kt:481-483,595-608` 极值排序/真底指引、混合页 `lastStepVisualProgressed` 放行与未滑动/插 `Wait` 未到底拦截及排序/真底/纯问答放行逻辑，并通过 `:app:testDebugUnitTest` 验证。
- AC-0004：TICK-VALID，re_verified。已核对 `local_agent_runtime.kt:117-125,200-220,481-483,573-636` 帧缓存复用与多页内容区视觉采样传递触底闭环，并实跑 `HarnessSelfDrawnListAndExtremumTest` 及全量 `:app:testDebugUnitTest`（307 tests, 0 failures）与 `:app:lintDebug` 验证通过。

coverage = 4/4

verdict: PASS
