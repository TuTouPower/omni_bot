# Task review t0114（reviewer_focus: 测试）

- task：`t0114_self_drawn_list_false_bottom_and_premature_finish`
- spec：`docs/tasks/t0114_self_drawn_list_false_bottom_and_premature_finish/task.md`
- diff_anchor：`31047e2400ff1c13b9aef9fc1d88d232e36029df`
- target：`git diff 31047e2400ff1c13b9aef9fc1d88d232e36029df`
- round：1
- reviewed_at：2026-12-08T14:28:15+08:00
    reviewed_scope: 88ecc6c1e38c5cb6

## Findings

### t0114_test_f0001 - AC-0001 四向滑动测试绕过 `contentSample` 采样路径，且 `computeContentSample` 仅做非空与长度断言

- 严重度：important
- 锚点：AC-0001；若 `ScreenshotScalePolicy.computeContentSample` 返回全零或采样坐标偏移出内容主区，现有全套测试仍全部通过，无法发现端侧实际采样失真。
- 位置：`src/app/src/test/java/com/aiou/agent/agent/HarnessSelfDrawnListAndExtremumTest.kt:67-147`、`src/app/src/test/java/com/aiou/agent/service/CompactScreenshotTest.kt:201-203`
- 问题：
    1. `CompactScreenshotTest.kt:202-203` 对 `encodeBitmapForOnDemand(...).contentSample` 仅断言 `assertNotNull` 与 `size == 96`（纯存在性与长度断言），未校验采样灰度值及内容变更敏感度。
    2. `HarnessSelfDrawnListAndExtremumTest.kt:72-93` 遍历 `UP/DOWN/LEFT/RIGHT` 调用 `ObservationDiffer.compute` 时未传 `beforeSample`/`afterSample`（保持默认 `null`），仅命中 `beforeDigest != afterDigest` 回退分支，完全绕过了生产链路 `ScreenshotScalePolicy.computeContentSample` -> `VisualContentDelta.hasSubstantiveChange`。
    3. 全测试中唯一调用 `ScreenshotScalePolicy.computeContentSample` 的位置（`HarnessSelfDrawnListAndExtremumTest.kt:115-146`）仅验证了主区相同的两张抖动图返回 `NO_STRUCTURAL_CHANGE`（全零数组同样会通过）；`tapVisualDiff`（`96-112`）与 `AC-0004`（`367-373`）均使用手写 `ByteArray(96)`，且 `tapVisualDiff` 未调用 `StepOutcomeClassifier.classify` 断言返回 `StepOutcomeTier.PROGRESSED`。
- 建议：在 `CompactScreenshotTest` 与 `HarnessSelfDrawnListAndExtremumTest` 中构造内容主区发生实际位图变化的对比样本，通过 `ScreenshotScalePolicy.encodeByShortSide` / `computeContentSample` 产出 `beforeSample` 与 `afterSample` 并传入 `ObservationDiffer.compute` 覆盖四向 `swipe` 与 `Tap` 的 `VISUAL_CONTENT_CHANGED` + `StepOutcomeTier.PROGRESSED` 路径，同时补齐底栏变化豁免。

### t0114_test_f0002 - AC-0002 `AvoidGuard` 未测试容器作用域与方向隔离，且仅用 `assertNotNull` 验证硬拦截切换指引

- 严重度：important
- 锚点：AC-0002；若 `AvoidGuard` 忽略 `containerTarget` 容器作用域、误封反方向滑动，或硬拦截时未产出有效切换指引，当前测试无法检出。
- 位置：`src/app/src/test/java/com/aiou/agent/agent/HarnessSelfDrawnListAndExtremumTest.kt:243-255`
- 问题：
    1. 第 245-246 行构造的 `shortUp` 与 `longUp` 的 `containerTarget` 均为 `null`，整套测试中从未传入不同容器目标（如 `@7` vs `@8` 或全局 `null`）验证 AC-0002 要求的「区分容器作用域」，也未验证通过 `LocalAgentRuntime` / `SemanticActionResolver` 将容器目标解析为纯坐标后仍由 `rawAction` 保留容器签名键（`anti_repeat_guard.kt:207-208`）。
    2. 连续两次 `shortUp` 无推进触发拦截后，测试仅验证了 `longUp`（同向换幅）未受阻，未验证其他方向（`DOWN`/`LEFT`/`RIGHT`）仍放行。
    3. 第 253 行对 `guard.evaluateBeforeExecute(shortUp, shortUp, "com.sankuai.meituan")` 仅做 `assertNotNull(...)` 存在性断言（命中危险模式），未校验返回 `AvoidIntercept.switchGuidance` 与 `guard.activeAvoidPrompts("com.sankuai.meituan")` 是否确实包含可用切换指引。
- 建议：在 `HarnessSelfDrawnListAndExtremumTest.kt:243-255` 补充不同 `containerTarget` 作用域与不同滑动方向的隔离断言（含 `LocalAgentRuntime` 或 `rawAction`/`resolvedAction` 不一致输入），并对 `AvoidIntercept.switchGuidance` 与 `activeAvoidPrompts` 的指引内容做显式断言。

### t0114_test_f0003 - AC-0003 遗漏 `FinishConsistencyVerifier` 对 `imageOrCanvasHeavy` 混合页的视觉推进放行分支测试，且 `hasSortedOrFiltered` 由测试硬编码绕过运行时识别

- 严重度：important
- 锚点：AC-0003；若删除 `finish_verifier.kt:89-90` 中的 `|| currentIndexed.imageOrCanvasHeavy` 与 `|| lastStepVisualProgressed`，或破坏 `LocalAgentRuntime.isSortOrFilterAction`，现有全部测试仍可通过。
- 位置：`src/app/src/test/java/com/aiou/agent/agent/HarnessSelfDrawnListAndExtremumTest.kt:265-357`
- 问题：
    1. AC-0003 明确要求「`FinishConsistencyVerifier` 对 `imageOrCanvasHeavy` 混合页正确适用视觉推进放行」。但在该测试的 5 次 `FinishConsistencyVerifier.verify` 调用中：`unswipedCheck`（`269-285`）与 `midListCheck`（`289-306`）均传入 `lastStepOutcome = PROGRESSED`；`bottomCheck`（`309-325`）传入 `lastStepSwipeBoundary = true` 且 `lastStepDigestChanged = false`、`lastStepVisualProgressed = false`（此时 `sparseVisualProgressed` 实际为 `false`，仅靠 `lastStepSwipeBoundary` 放行）；`sortedCheck`（`328-343`）传入 `PROGRESSED` 与 `hasSortedOrFiltered = true`；`chatCheck`（`345-356`）为 `executedScreenActions = 0`（在 `finish_verifier.kt:58` 提前返回）。`AC-0004` 终局也是 `lastStepSwipeBoundary = true`。全仓没有任何测试在 `currentIndexed.imageOrCanvasHeavy == true`（且 `elements.size > 2`）、`lastStepOutcome == StepOutcomeTier.NO_CHANGE`、`lastStepSwipeBoundary == false` 下验证 `sparseVisualProgressed` 视觉推进放行（以及 `lastStepVisualProgressed = false` 纯微变拦截）。
    2. 第 328-343 行直接向 `FinishConsistencyVerifier.verify` 硬编码传入 `hasSortedOrFiltered = true`，未验证 `LocalAgentRuntime.isSortOrFilterAction`（`local_agent_runtime.kt:480,756-776`）在点击排序控件后实际设置该状态并放行极值任务的端到端行为。
- 建议：在 `AC-0003` 测试中补充 `imageOrCanvasHeavy = true`（`elements.size > 2`）且 `lastStepOutcome = StepOutcomeTier.NO_CHANGE`、`lastStepSwipeBoundary = false` 时 `lastStepVisualProgressed = true` 放行的正例（及 `lastStepVisualProgressed = false` 拦截反例），并补充通过 `LocalAgentRuntime` 点击「价格从低到高」后允许 `finish(success)` 结案的验证。

### t0114_test_f0004 - 边缘阈值、底栏裁剪及 `AC-0004` 死变量/摘录断言缺失

- 严重度：minor
- 锚点：AC-0001 / AC-0004 覆盖精细度与测试代码卫生
- 位置：`src/app/src/test/java/com/aiou/agent/agent/HarnessSelfDrawnListAndExtremumTest.kt:115-146, 365-454`
- 问题：
    1. `jitterBitmap2`（`120-127`）仅覆盖顶栏与右侧滚动条区域，未覆盖底栏区域（`y > 0.86 * h`）裁剪，也未测试 `VisualContentDelta` 在局部小动画（变化格点率 < 0.20 且平均亮度差 < 10.0）下的不误判阈值边界。
    2. `AC-0004` 测试第 365、399 行声明并填充了 `stepSummaries` 但从未断言其内容；第 421 行在每步滑动中传入 `notes`，但末尾未断言 `result.notes` 保留逐屏摘录；`AC-0003` 未测试 `PromptAssembler` 在禁用 `HarnessTool.FINISH` 时的裁剪边界。
- 建议：补充底栏微变与局部小面积动画的阈值边界 case，清理 `stepSummaries` 死变量或补上对应断言与 `result.notes` 校验。

## 结论

- 改测方向复核：无（已有测试 `CompactScreenshotTest.kt` 仅在原断言旁新增 2 条对 `contentSample` 的非空与长度断言，未修改或弱化既有测试预期；其余测试均位于新增文件 `HarnessSelfDrawnListAndExtremumTest.kt`）。
- 本轮新发现：4 条（important 3 条，minor 1 条）。
- 未进表的提示：复验期间观察到两处生产实现行为值得 code reviewer / 实施侧同步确认（不计入本 test review finding 表）：（1）`local_agent_runtime.kt:594` 将 `session.lastStepDigestChanged` 设为 `diff.kind == StructuralChangeKind.VISUAL_CONTENT_CHANGED || newer.digest != frame.digest`，在 `imageOrCanvasHeavy` 混合页仅顶栏/滚动条微变导致 `ObservationDiffer` 判 `NO_STRUCTURAL_CHANGE` 后，仍会使 `lastStepDigestChanged = true`，进而令 `finish_verifier.kt:89` 的 `sparseVisualProgressed` 误放行非滑动的 `NO_CHANGE` 早停；（2）`anti_repeat_guard.kt:234` 的滑动切换指引未提及切换 `short/long` 幅度。
- 总体判断：存在 3 条未解决的 important 阻塞项且 AC-0001/AC-0002/AC-0003 存在明显测试缺口与存在性断言假绿风险，判定 FAIL。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VOID，re_verified。运行 `:app:testDebugUnitTest` 目标用例全部通过，但 `HarnessSelfDrawnListAndExtremumTest` 四向滑动未传 `contentSample` 仅走 `digestChanged` 回退、`CompactScreenshotTest` 仅验 `contentSample` 非空和长度 96、`Tap` 未验 `StepOutcomeClassifier.classify`，`computeContentSample` 返回全零也能全绿。
- AC-0002：TICK-VOID，re_verified。复验确认 `ObservationIndexer`/`AccessibilityUiObserver` 保留 `scrollable` 及 `read_screen` 不丢图测试有效，但 `AvoidGuard` 用例完全未测容器作用域与多方向隔离，且硬拦截仅做 `assertNotNull` 存在性断言未校验切换指引内容。
- AC-0003：TICK-VOID，re_verified。复验确认 `PromptAssembler` 与未滑/滑中拦截、触底/排序/问答放行有单测，但 AC 要求的 `FinishConsistencyVerifier` 对 `imageOrCanvasHeavy` 混合页视觉推进放行（`sparseVisualProgressed`）在全仓无任何测试触达，且排序放行仅用硬编码 `hasSortedOrFiltered = true` 绕过 `LocalAgentRuntime.isSortOrFilterAction`。
- AC-0004：TICK-VALID，re_verified。运行 `HarnessSelfDrawnListAndExtremumTest` 第 4 项单测通过，真实驱动 `LocalAgentRuntime` 经吸顶静态栏自绘商品页完成首屏抢答拦截、4 次连续下滑翻页至底部画面静止后以 `STATUS_FINISHED` 完整结案。

coverage = 4 / 4

verdict: FAIL

## Round 2 (2026-12-08T15:01:16+08:00)

- target：`git diff 31047e2400ff1c13b9aef9fc1d88d232e36029df`
- round：2
- reviewed_at：2026-12-08T15:01:16+08:00
    reviewed_scope: 1071cc14b8c603ae

## Findings

### t0114_test_f0003（复核未消除 - 换形式假绿） - `hybridVisualProgressedAllow` 因 `goal` 命中只读免检而绕过 `lastStepVisualProgressed` 分支

- 严重度：important
- 锚点：AC-0003；若删除 `src/app/src/main/java/com/aiou/agent/agent/finish_verifier.kt:113` 中的 `lastStepVisualProgressed ||`（使混合自绘页在 `elements.size > 2` 时完全忽略视觉推进），现有全套测试仍全部通过。
- 位置：`src/app/src/test/java/com/aiou/agent/agent/HarnessSelfDrawnListAndExtremumTest.kt:378-392`（对照 `src/app/src/main/java/com/aiou/agent/agent/finish_verifier.kt:31,113-120`）
- 问题：
    1. 本轮新增的 `hybridVisualProgressedAllow` 试图在 `imageOrCanvasHeavy = true`（`elements.size = 7 > 2`）、`lastStepOutcome = StepOutcomeTier.NO_CHANGE`、`lastStepSwipeBoundary = false`、`lastStepDigestChanged = false` 下验证 `lastStepVisualProgressed = true` 放行分支。
    2. 但该用例传入 `goal = "查看当前页面菜单截图"`，包含 `READ_ONLY_GOAL_HINTS`（`finish_verifier.kt:31`）中的关键词 `"查看"`，导致 `isReadOnlyGoal(goal)` 为 `true`、`!isReadOnlyGoal(goal)` 为 `false`。`actionableNoChange`（`finish_verifier.kt:115-120`）在进入 `!sparseVisualProgressed` 判定前即被 `!isReadOnlyGoal(goal)` 短路为 `false`，即使将 `lastStepVisualProgressed` 设为 `false` 或删除生产代码的 `lastStepVisualProgressed ||`，该用例仍恒定返回 `FinishVerification.Allow`（而紧邻的反例 `hybridEdgeJitterReject` 在第 395 行却使用了非只读目标 `"打开冰鲜柠檬水详情页"`）。
    3. 此外，全套测试中其余 `lastStepVisualProgressed = true` 场景（`midListCheck` 及运行时滑动用例）的 `lastStepOutcome` 均为 `PROGRESSED`，同样不触达 `actionableNoChange` 中的 `lastStepVisualProgressed` 放行分支。
    4. `t0114_test_f0003` 第 2 项（`LocalAgentRuntime.isSortOrFilterAction` 与 `hasSortedOrFiltered` 端到端放行及 `Wait` 不清零 `hasUnconfirmedScroll`）已由 `HarnessSelfDrawnListAndExtremumTest.kt:490-543` 真修消除。
- 建议：将 `HarnessSelfDrawnListAndExtremumTest.kt:379` 中 `hybridVisualProgressedAllow` 的 `goal` 改为与 `hybridEdgeJitterReject` 一致的非只读目标（如 `"打开冰鲜柠檬水详情页"` 或 `"下单冰鲜柠檬水"`），并确保同一非只读目标在 `lastStepVisualProgressed = true` 时 `Allow`、在 `lastStepVisualProgressed = false` 时 `RejectPremature`。

### t0114_test_f0005 - `PromptAssembler` 禁用 `FINISH` 工具裁剪边界校验使用不存在子串构成恒真断言

- 严重度：important
- 锚点：AC-0003（危险模式：恒真断言）；若删除 `src/app/src/main/java/com/aiou/agent/agent/prompt_assembler.kt:83` 的 `if (HarnessTool.FINISH in activeSet)` 条件判断，导致禁用 `FINISH` 时泄露极值 `finish(success)` 结案指令，现有全套测试仍全部通过。
- 位置：`src/app/src/test/java/com/aiou/agent/agent/HarnessSelfDrawnListAndExtremumTest.kt:325-332`（对照 `src/app/src/main/java/com/aiou/agent/agent/prompt_assembler.kt:83-85`）
- 问题：第 329-332 行断言 `!promptWithoutFinish.contains("finish(status=\"success\")")`，但 `prompt_assembler.kt:84` 实际输出的文本为 `"finish(success)"`（不含 `status=`），即便在启用 `HarnessTool.FINISH` 的 `promptWithFinish` 中也从不出现 `"finish(status=\"success\")"`。因此该 `assertFalse` 为恒真断言（`assertFalse(false)`），无法验证禁用 `FINISH` 时极值结案段是否真正被裁剪。
- 建议：将 `HarnessSelfDrawnListAndExtremumTest.kt:329-332` 的断言改为校验 `promptWithoutFinish` 不包含 `"finish(success)"` 且不包含 `"最便宜"`（或同时验证 `promptWithFinish.contains("finish(success)")`）。

## 结论

- 前轮 finding 复核：
    - `t0114_test_f0001`：**已消除**。`CompactScreenshotTest.kt:50,205-231` 与 `HarnessSelfDrawnListAndExtremumTest.kt:31,57-177` 均已启用 `@GraphicsMode(GraphicsMode.Mode.NATIVE)` 真实 Skia 光栅化与 `ScreenshotScalePolicy.computeContentSample` 采样；验证了采样值非恒定（`distinct().size > 1`）、四向 `swipe` 与 `Tap` 在相同摘要下由 `beforeSample`/`afterSample` 触发 `VISUAL_CONTENT_CHANGED` 与 `StepOutcomeTier.PROGRESSED`，以及顶底栏+右侧滚动条微变不改采样值并准确判定 `NO_STRUCTURAL_CHANGE`、`swipeBoundarySuspected = true` 与 `StepOutcomeTier.NO_CHANGE`。
    - `t0114_test_f0002`：**已消除**。`HarnessSelfDrawnListAndExtremumTest.kt:186-271` 通过 Robolectric `AiOuAccessibilityService` / `AccessibilityUiObserver` 与 `LocalAgentRuntime` 验证保留无文本可滚动容器、`read_screen` 提示「自绘」与「截图」及下一步保持 `ObservationTier.STRUCTURE_AND_IMAGE`；第 274-312 行补齐 `AvoidGuard` 方向隔离（`UP` vs `DOWN/LEFT/RIGHT`）、幅度隔离（`short` vs semantic `long` 及纯坐标长滑）、`" full "` 归一化、容器作用域隔离（全局 vs `@7` vs `@8`，含 `@7` 解析为纯坐标后仍保留容器键），并显式校验 `switchGuidance` 与 `activeAvoidPrompts` 内容。
    - `t0114_test_f0003`：**未完全消除（修不彻底/换形式假绿）**。运行时 `isSortOrFilterAction` 与 `Wait` 保留未确认滚动态部分（`490-543`）已修；但 `hybridVisualProgressedAllow`（`378-392`）因 `goal` 含「查看」命中 `READ_ONLY_GOAL_HINTS` 而短路 `actionableNoChange`，未真正验证 `lastStepVisualProgressed` 分支。
    - `t0114_test_f0004`：**已消除**。底栏裁剪（`134-140`）、局部微动画阈值边界（`167-176`）及 `AC-0004` 的 `stepSummaries` 与 `result.notes` 断言（`550,572,593-595`）均已补齐；其附带补充的 `promptWithoutFinish` 裁剪断言因匹配错子串转入本轮 `t0114_test_f0005`。
- 改测方向复核：无（已有测试 `CompactScreenshotTest.kt` 仅启用 `NATIVE` 图形模式并追加 `contentSample` / `VisualContentDelta` 校验，未修改或弱化既有断言预期；其余修改均在新增文件 `HarnessSelfDrawnListAndExtremumTest.kt`）。
- 本轮新发现：1 条（`t0114_test_f0005`，important）；前轮复留：1 条（`t0114_test_f0003`，important）。
- 未进表的提示：`HarnessSelfDrawnListAndExtremumTest.kt:206-233` 构造的 4 个无文本且无 `viewId` 的可点卡片在 `accessibility_ui_observer.kt:300`（`extractObservedNode`）会被提前过滤（该用例仅因 `labeledCount = 1 < 3` 触发 `imageOrCanvasHeavy`，`readFullScreenText()` 提示中实际打印「含 0 处未标注交互区域」），建议后续关注无障碍树提取与 `unlabeledInteractiveCount` 统计的真实一致性。
- 总体判断：存在 1 条未完全消除的前轮 important（`t0114_test_f0003`）及 1 条新发现的 important 恒真断言（`t0114_test_f0005`），判定 FAIL。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。重跑 `:app:testDebugUnitTest`（`--rerun-tasks`）全部目标用例通过，`CompactScreenshotTest` 与 `HarnessSelfDrawnListAndExtremumTest` 在 `@GraphicsMode(NATIVE)` 下以真实位图采样验证四向 `swipe`、`Tap` 推进与顶底栏/滚动条微变到底判定。
- AC-0002：TICK-VALID，re_verified。重跑目标单测通过，`HarnessSelfDrawnListAndExtremumTest` 经 Robolectric `AiOuAccessibilityService`/`AccessibilityUiObserver`、`LocalAgentRuntime` 与 `AvoidGuard` 验证可滚动容器保留、`read_screen` 不丢图及滑动单次豁免/方向幅度容器隔离与指引内容。
- AC-0003：TICK-VOID，re_verified。虽已补齐 `isSortOrFilterAction` 运行时排序放行与 `Wait` 保序拦截，但 `hybridVisualProgressedAllow` 因 `goal` 含「查看」命中只读免检而绕过 `lastStepVisualProgressed` 放行分支（`t0114_test_f0003` 未消除），且 `promptWithoutFinish` 对不存在的子串 `"finish(status=\"success\")"` 做 `assertFalse` 构成恒真断言（`t0114_test_f0005`）。
- AC-0004：TICK-VALID，re_verified。重跑目标单测通过，`HarnessSelfDrawnListAndExtremumTest` 第 4 项用例真实驱动 `LocalAgentRuntime` 完成首屏抢答拦截、4 次跨页视觉推进（含 `notes` 摘录与回执校验）及底部静止后以 `STATUS_FINISHED` 结案。

coverage = 4 / 4

verdict: FAIL

## Round 3 (2026-12-08T15:27:12+08:00)

- target：`git diff 31047e2400ff1c13b9aef9fc1d88d232e36029df`
- round：3
- reviewed_at：2026-12-08T15:27:12+08:00

reviewed_scope: 57fdfb52266b97e5

## Findings

无（本轮无新增 finding，前轮阻塞项均已消除）。

## 结论

- 前轮 finding 复核：
    - `t0114_test_f0001`（Round 1，**已保持消除**）：`CompactScreenshotTest.kt:50,205-231` 与 `HarnessSelfDrawnListAndExtremumTest.kt:31,57-177` 在 `@GraphicsMode(GraphicsMode.Mode.NATIVE)` 下使用真实 Skia 位图与 `ScreenshotScalePolicy.computeContentSample`，验证内容主区采样非恒定、相同摘要下四向 `swipe` 与 `Tap` 触发 `VISUAL_CONTENT_CHANGED` + `PROGRESSED`，以及顶底栏/滚动条微变不改采样并触发 `NO_STRUCTURAL_CHANGE` + `swipeBoundarySuspected = true` + `NO_CHANGE`。
    - `t0114_test_f0002`（Round 1，**已保持消除**）：`HarnessSelfDrawnListAndExtremumTest.kt:187-315` 验证无文本可滚动容器保留、`read_screen` 提示与下一步维持 `ObservationTier.STRUCTURE_AND_IMAGE`，以及 `AvoidGuard` 方向、幅度（含纯坐标长滑与 `" full "` 归一化）及容器作用域隔离与指引内容。
    - `t0114_test_f0003`（Round 2 复留，**已消除**）：`HarnessSelfDrawnListAndExtremumTest.kt:341-390` 将 `hybridVisualProgressedAllow` 与 `hybridEdgeJitterReject` 统一改为非只读目标 `"打开冰鲜柠檬水详情页"`（不命中 `finish_verifier.kt:31` 的 `READ_ONLY_GOAL_HINTS`），在 `elements.size = 7 > 2`、`lastStepOutcome = StepOutcomeTier.NO_CHANGE`、`lastStepSwipeBoundary = false` 下严格验证 `lastStepVisualProgressed = true` 时放行、`lastStepVisualProgressed = false`（即使 `lastStepDigestChanged = true`）时拦截，消除了此前只读短路造成的假绿；第 448-501 行亦保持对 `LocalAgentRuntime.isSortOrFilterAction` 与 `Wait` 保序拦截的验证。
    - `t0114_test_f0004`（Round 1，**已保持消除**）：底栏裁剪、局部小动画阈值边界（`167-176`）及 `AC-0004` 的 `stepSummaries` 与 `result.notes` 断言（`508,530,551-553`）均保持完整。
    - `t0114_test_f0005`（Round 2 新增，**已消除**）：`HarnessSelfDrawnListAndExtremumTest.kt:320-336` 双向校验 `PromptAssembler.assembleSystemPrompt`：启用 `HarnessTool.FINISH` 时包含 `"最便宜"`、`"排序"`、`"真实底部"` 与 `"finish(success)"`，禁用 `HarnessTool.FINISH` 时不包含 `"finish(success)"` 且不包含 `"最便宜"`，不再使用不存在子串作恒真断言。
    - 补充线索复核：`accessibility_ui_observer.kt:297-302` 新增 `selfClickable` 保留无 `viewId` 自绘可点节点后，`HarnessSelfDrawnListAndExtremumTest.kt:194-237` 构造 4 项有文本顶栏控件（`labeledCount = 4 >= 3`）+ 1 个无文本可滚动容器 + 5 张无标签无 `viewId` 可点卡片，实测验证 `unlabeledInteractiveCount == 5`、`imageOrCanvasHeavy == true`、`read_screen` 提示包含 `"自绘"`、`"5 处"` 与 `"截图"`，且 `LocalAgentRuntime` 下一步保持 `ObservationTier.STRUCTURE_AND_IMAGE`；同步复验 `OnDemandCaptureTest`、`SuperappObserverTest` 与 `AdaptiveWaitTest` 均全部通过。
- 改测方向复核：无（已有测试 `CompactScreenshotTest.kt` 仅启用 `NATIVE` 图形模式并追加 `contentSample` / `VisualContentDelta` 校验，未修改或弱化既有断言预期；其余测试改动均在新增文件 `HarnessSelfDrawnListAndExtremumTest.kt`）。
- 本轮新发现：0 条
- 未进表的提示：无
- 总体判断：前轮全部 blocking finding（`t0114_test_f0001..f0005`）均已真实消除，目标单测（`--rerun-tasks`）与相关无障碍观察回归全绿且无危险模式，全部 AC 复验均为 `TICK-VALID`，判定 PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。以 `--rerun-tasks` 重跑 `:app:testDebugUnitTest` 目标用例全部通过，`CompactScreenshotTest` 与 `HarnessSelfDrawnListAndExtremumTest` 在 `@GraphicsMode(NATIVE)` 下以真实 Skia 位图与 `ScreenshotScalePolicy.computeContentSample` 验证四向 `swipe`、`Tap` 推进与顶底栏/滚动条微变到底判定。
- AC-0002：TICK-VALID，re_verified。重跑目标单测及 `OnDemandCaptureTest`/`SuperappObserverTest`/`AdaptiveWaitTest` 通过，`HarnessSelfDrawnListAndExtremumTest` 经 Robolectric `AiOuAccessibilityService`/`AccessibilityUiObserver`（含 4 顶栏控件 + 5 无标签卡统计 `unlabeledInteractiveCount == 5`）与 `LocalAgentRuntime`、`AvoidGuard` 验证可滚动容器保留、`read_screen` 提示与不丢图及滑动多维隔离与指引内容。
- AC-0003：TICK-VALID，re_verified。重跑目标单测通过，`HarnessSelfDrawnListAndExtremumTest` 已双向验证 `PromptAssembler` 禁用 `FINISH` 时裁剪 `"finish(success)"` 与 `"最便宜"` 规范，以非只读目标 `"打开冰鲜柠檬水详情页"` 真实验证混合页 `lastStepVisualProgressed` 放行与微变拦截，并经 `LocalAgentRuntime` 覆盖极值未滑/滑中拦截、排序识别放行、触底与零操作纯问答放行。
- AC-0004：TICK-VALID，re_verified。重跑目标单测通过，`HarnessSelfDrawnListAndExtremumTest` 第 4 项用例真实驱动 `LocalAgentRuntime` 完成首屏抢答拦截、4 次跨页视觉推进（含 `notes` 摘录与回执校验）及底部静止后以 `STATUS_FINISHED` 结案。

coverage = 4 / 4

verdict: PASS
