# Task review t0123（reviewer_focus: 代码）

- task：`t0123_intra_app_station_picker_triage_and_input`
- spec：`docs/tasks/t0123_intra_app_station_picker_triage_and_input/task.md`
- diff_anchor：`42305eee7135ed9c01e46f3bfa61866195fe8f22`
- target：`git diff 42305eee7135ed9c01e46f3bfa61866195fe8f22`
- round：1
- reviewed_at：2026-12-09T05:02:16+08:00

reviewed_scope: ba80f8c5fdb97b0a

## Findings

### t0123_code_f0001 - 无节点不可观测从「诚实回执」外溢成门禁与终局死锁，画布输入页无法再宣告成功

- 严重度：important
- 锚点：AC-0003（只要求 `verified = false` 且跳过自动盲提交）＋行为缺陷：纯自绘/未暴露无障碍节点输入框在成功写入后，后续提交点击被误判「上一轮文本输入未上屏」拦截，`finish(success)` 随后被永久拒绝。
- 位置：`src/app/src/main/java/com/aiou/agent/input/text_input_router.kt:401`（`evaluateReadback` 把 `postField == null` 判为 `Unobservable` → `verified=false`）、`src/app/src/main/java/com/aiou/agent/agent/peripheral_actuator.kt:407`（`committed = receipt.verified && …`）、`src/app/src/main/java/com/aiou/agent/agent/action_guardrails.kt:338`（`verifyTextBeforeSend` 的 `landedLater` 依赖 `snapshot.editableFields`）、`src/app/src/main/java/com/aiou/agent/agent/finish_verifier.kt:86`（`hasUnverifiedTextInput` 无条件拒绝成功终态）、`docs/blueprint/architecture.md:59`（现行文字仍写「无可读编辑节点画布仅凭成功回执放行」）
- 问题：本 task 把「无可读节点」从 `verified = true`（`42305eee` 版本 `evaluateReadback` 首行 `if (postField == null) return Triple(true, null, "")`）改为 `verified = false`，只为实现 AC-0003 的「禁盲交」。该布尔值是整条链路的唯一真值源，改动后外溢到两处未在 AC 内的判定：
    1. `peripheral_actuator.handleType` 因此得到 `textCommitted = false`；`ActionGuardrailState.recordTypeExecuted` 记 `committed=false`。随后模型点「搜索/提交」（如 12306 H5 画布搜索框）时，`verifyTextBeforeSend` 的 `landedLater = snapshot.editableFields.any{…}` 在无节点场景恒为 `false`，于是返回「发送前检查失败：上一轮文本输入未上屏」并阻为 `STATUS_BLOCKED_DECISION`——文本可能已成功上屏，反馈内容与事实相反，也正是本 task 要消灭的死锁类。
    2. 同一 `textCommitted = false` 使 `session.hasUnverifiedTextInput = true`（`src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt:257`），而该标志只在「下一次 `Type` 且 `textCommitted=true`」时复位（同文件 `:262`）。画布框永远不可读 → 永远无法复位 → `FinishConsistencyVerifier` 永久 `RejectPremature`（`finish_verifier.kt:86`），拒绝理由「请先重新聚焦输入框确认文字上屏」在该场景不可达。最终只能 `blocked/partial`，并伴随反复重输（AC-0003 明确要避免的重复灌入）。
    - 复现路径（等价替身，无需 12306）：`NodeTextWriter.write()` 返回 true 且 `NodeFieldInspector.inspectTargetField/refreshAndReadback` 返回 null → `dispatchWithReceipt("北京", TextInputOptions(submit = true))` 得 `verified=false, submitted=false`；再把该回执喂给 `handleType` + `FinishConsistencyVerifier.verify(finishStatus=SUCCESS, hasUnverifiedTextInput=true)` → 恒拒绝。
- 建议：把「不可观测」与「可读但不匹配」在回执层区分开（例如 `TextInputReceipt` 增 `unobservable` 或把 `verified` 保持三态），让 `textCommitted` 与 guardrail/终局复核对不可观测场景沿用蓝图既有语义（凭通道成功回执放行，仅禁止自动盲提交），或至少给 `FinishConsistencyVerifier` 与 `verifyTextBeforeSend` 加「当前页无任何可读可编辑节点」白名单；同时同步 `docs/blueprint/architecture.md:59`。

### t0123_code_f0002 - 粘贴通道路由：先清空再复用清空前定位的「粘贴」按钮坐标

- 严重度：minor
- 锚点：行为缺陷（`clear_first` 粘贴通道可能原地失效并产生一次脱靶点击）
- 位置：`src/app/src/main/java/com/aiou/agent/input/text_input_router.kt:130`（`findPasteButton()`）→ `:133`（`fieldClearer?.invoke()`）→ `:134`（`pointer.tap(button.x, button.y)`）
- 问题：长按唤出的「粘贴」气泡是锚定选区/焦点编辑框的浮层。这里先在 `:130` 取到按钮坐标，随后 `:133` 用 `ACTION_SET_TEXT("")` 清空输入框（`AccessibilityNodeFieldInspector.clearFocusedField`），多数 ROM 会在文本被替换后收起该浮层；`:134` 仍按清空前的坐标盲点，可能点到浮层下方页面正文（列表项/入口），造成误跳转，同时粘贴本身失败并降级到按键通道。`AccessibilityPasteMenuLocator.findPasteButton()` 自带重新快照能力（`captureWindowSnapshots`），清空后重定位成本很低。
- 建议：清空后重新轮询 `findPasteButton()` 再点；或在清空前后各取一次并仅使用清空后仍存在的按钮；按钮消失则按 `NotPasted` 处理，不做脱靶点击。

### t0123_code_f0003 - `focusSettleMs == 0` 时聚焦短轮询退化为无界忙等

- 严重度：minor
- 锚点：行为缺陷（构造参数取 0 时线程可能永久空转）
- 位置：`src/app/src/main/java/com/aiou/agent/input/text_input_router.kt:283`
- 问题：`while (true)` 内 `waited` 只在 `interval > 0` 分支递增（`:285-289`）；当调用方传 `focusSettleMs = 0` 时 `interval == 0`，`waited` 恒为 0，`:292` 的 `waited >= MAX_FOCUS_POLL_MS` 永不成立，`writer.focusedInputCenter()` 返回 null 即形成无限忙等（无 sleep、无退出条件），单步输入直接卡死。默认值 200ms 与现有生产调用不触发，属潜在缺陷；`TextInputRouter` 为 public 构造面，测试/未来配置改写即可命中。
- 建议：未驶入 sleep 分支时也应推进等待预算或直接 `break`（如 `if (interval <= 0) break`，或改用固定 `FOCUS_POLL_STEP_MS` 累加 `waited`）。

### t0123_code_f0004 - `focusedInputCenter()` 未与新共享的 WebView 回退扫描对齐，短轮询可能空等满 600ms

- 严重度：minor
- 锚点：AC-0003 的「`findFocus(FOCUS_INPUT)` 返回外层 `WebView` 容器时回退扫描可编辑子节点」只在写入与回读两处生效，聚焦探测仍走旧快照实现
- 位置：`src/app/src/main/java/com/aiou/agent/input/android_text_sinks.kt:352`（`focusedInputCenter`）、`:368`（`findFocusedEditablePoint(captureWindowSnapshots(service), …)`）与新增 `:290`（`findFocusedEditableInputNode`）
- 问题：同一文件里现在并存两套「WebView 回退」实现：新的 `findFocusedEditableInputNode` 判定 `isEditable || className.endsWith("EditText")`，而 `findFocusedEditablePoint`（`android_text_sinks.kt:214`）仍只认 `node.editable`。当内层真实输入节点 `isEditable=false` 但类名为 `EditText` 时，`editableNode()` 能写成功，`ensureTargetFocused` 的轮询（`text_input_router.kt:290`）却恒取不到点，白等满 `MAX_FOCUS_POLL_MS` 后保留点击前的旧锚点；该旧锚点随后被 `MouseMenuClipboardPaster` 用于长按定位（`text_input_router.kt:120`），粘贴通道会按伪搜索框坐标长按。
- 建议：`focusedInputCenter()` 复用 `findFocusedEditableInputNode`（或让 `findFocusedEditablePoint` 复用同一 `isEditableInputNode` 判定），保持单一回退语义。

### t0123_code_f0005 - 回执 `clearedFirst` 改为直接回显请求参数，未清空时仍宣称「已先清空原内容」

- 严重度：minor
- 锚点：行为缺陷（诚实回执失真）
- 位置：`src/app/src/main/java/com/aiou/agent/input/text_input_router.kt:242`
- 问题：`clearedFirst = options.clearFirst` 取代了原来的 `clearedByInspector`。清除动作现在由各通道内部完成且返回值被丢弃（IME 的 `deleteSurroundingText`、`tryPageKeypad`/`trySoftKeyboard` 里的 `fieldInspector?.clearFocusedField()` 结果均未回传）；当目标框不可清空（画布/节点无 `ACTION_SET_TEXT`）而通道又返回成功时，`TextInputReceipt.formatHonestSummary` 仍输出「已先清空原内容」，与真实状态相反，削弱本产品「诚实回执」的核心约束。
- 建议：让各通道把「是否确已清空」回传进 `CascadeResult`，`clearedFirst` 用实际值而非请求值。

### t0123_code_f0006 - 「输入框已出现目标文本」判断在两处复制

- 严重度：minor
- 锚点：DRY（当前语义一致，已埋分叉点）
- 位置：`src/app/src/main/java/com/aiou/agent/agent/action_guardrails.kt:180`（`reconcileUncommittedTypeAttempt`）与 `:339`（`verifyTextBeforeSend`）
- 问题：`snapshot.editableFields.any { it.text.isNotBlank() && textMatches(it.text, attempt.text) }` 逐字出现两次；其中之一改动（例如引入 hint 过滤或大小写策略）就会让「核销」与「放行校验」判定不一致，出现核销了却仍被拦或反之。
- 建议：抽 `private fun typeTextLanded(snapshot, attempt): Boolean` 共用。

## 结论

- 前轮 finding 复核：Round 1，无前轮。
- 本轮新发现：6 条（1 important、5 minor）。
- 未进表的提示：
    - 文件过大（实现源码阈值 400 行、本 task 仍在净增）：`src/app/src/main/java/com/aiou/agent/input/text_input_router.kt` 473 行、`src/app/src/main/java/com/aiou/agent/input/android_text_sinks.kt` 546 行（本 task 为 +36）。测试文件均低于 600 行，不提示。按降级规则只在此列出，未进 finding 表。
    - 圈复杂度：`TextInputRouter.executeRouteCascade` 近似 McCabe ≥ 13（5 通道 × 三态分支 + 失败汇总），建议后续拆成「单通道尝试 + 结果归一」两个函数；未产出可观测缺陷，仅提示。
    - 性能：`ObservationIndexer.horizontalPositionOf` 对每个元素全量 `count` 一次，观察构建为 O(n²)（n 为预算截断前的候选节点数，密列表页可达数百）；每步观察执行一次，当前规模可接受，建议后续按 `centerY` 分桶。
    - `ObservationTriage.selectTier` 把 `incompleteOrTransitionedView` 置于 `justRanPureQueryTool` 之前，纯查询工具后若页面处于截断态仍会带图；这是 AC-0001「截断必升级带图」的直接结果，记录不改判。
    - `PromptAssembler.buildScopeSection` 新增两行未编号文本插在「3.」与「4.」之间，编号连续性受影响，纯文案问题。
    - 测试策略里点名的 `HarnessTextInputReceiptTest`/`ObservationIndexerTest`/`KeyboardlessTextRouterTest`/`SuperappGuardrailsTest` 实际由新增 `src/app/src/test/java/com/aiou/agent/input/text_input_cascade_test.kt`、`src/app/src/test/java/com/aiou/agent/agent/station_picker_observation_test.kt` 承担，是否等价由 test reviewer 判定，本报告不重复记账。
- 总体判断：AC-0001/0002/0003/0004 的实现层落点齐备且可复核，但 f0001 把「不可观测」语义外溢到发送门禁与终局复核，使纯自绘/无节点输入页反而落入新的 `STATUS_BLOCKED_DECISION` 与永久无法 `finish(success)` 的状态，属未解决的 important，判定 FAIL。
- 系统性 follow-up：未见等价既有 task（`task.py list` 无匹配）。建议标题「自绘/无节点输入框的回执三态与终态复核放行语义」、slug `unobservable_input_receipt_and_finish_verification`，阻断性：非阻断（本 task 内修正更合适）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`agent_observation_runtime.kt:65,154` 汇入 `APP_OR_PAGE_SWITCH`/`NEW_OVERLAY_OR_DIALOG`/`omittedCount>0`，`observation_triage.kt:24` 升级 `STRUCTURE_AND_IMAGE`，`observation_indexer.kt:183-196` 先保留可编辑节点；`./src/gradlew -p src :app:testDebugUnitTest` 全绿（含 `station_picker_observation_test`）。
- AC-0002：TICK-VALID，re_verified。`observation_models.kt:199-202` 同名可交互控件返回 `Ambiguous`、`:133-139` 输出 `@编号`+区域+左/中/右、`:41` 把方位并入紧凑行；`semantic_actions.kt:269,316,350` 全路径转 `TARGET_AMBIGUOUS`；`prompt_assembler.kt:183-185` 补两条硬约束，`VlmProtocolTest` 断言命中。
- AC-0003：TICK-VALID，re_verified。`android_text_sinks.kt:290` 共享 `findFocusedEditableInputNode`（`EditText` 类名 + 活跃窗口子树回退），`text_input_router.kt:281-293` 600ms 有界短轮询，`:301-393` 三态级联（匹配即止/不匹配降级/不可观测停并 `verified=false`），清空改为随通道处理；`text_input_cascade_test` 三例通过（f0001 属该改动的外溢缺陷，另行记账）。
- AC-0004：TICK-VALID，re_verified。`action_guardrails.kt:171-186` 在门禁入口按「已落地 / 改点非提交路径」核销陈旧 `lastTypeAttempt`，`:338-346` 再兜底一次；`ActionGuardrailStateTest` 新增用例覆盖两条放行路径并全绿。

coverage = 4 / 4

verdict: FAIL

## Round 2 (2026-12-09T05:31:11+08:00)

reviewed_scope: ca8da6f7d17d7860

本轮以当前稳定工作区为准：`git diff 42305eee7135ed9c01e46f3bfa61866195fe8f22` 与 `git status --short` 核对完整交付（无 reviewer 不可见的未跟踪交付文件，仅两份 review 报告未跟踪）；指纹经 `.repo_template/scripts/repo_task/monitoring.py` 重算为 `ca8da6f7d17d7860`，与派审注入值一致。

### 前轮 finding 复核

- t0123_code_f0001：已消除。修复方式是把「不可观测」与「可读但不匹配」在回执层分开：`TextInputReceipt` 新增 `unobservable`，`countsAsCommitted() = verified || unobservable`（`src/app/src/main/java/com/aiou/agent/input/ime_commit_and_readback.kt:179-182`）。`PeripheralActuator.handleType` 改用 `countsAsCommitted()` 生成 `textCommitted`（`peripheral_actuator.kt:403`），`AgentActionChain.updateTextVerificationState` 据此不再置 `hasUnverifiedTextInput`（`agent_action_chain.kt:255-264`），`recordTypeExecuted` 的 `committed` 随之为真（`action_guardrails.kt:186-193`），`FinishConsistencyVerifier` 的 `hasUnverifiedTextInput` 分支不再命中（`finish_verifier.kt:86`）。同时 `verified=false` 与 `submit=true` 时的跳过逻辑仍在（`text_input_router.kt:232-246`），未放开自动盲交；`docs/blueprint/architecture.md` 第 59 行也同步为「按通道成功回执放行」。`text_input_cascade_test.kt:41-68` 断言无节点场景只执行一次、`verified=false`、`submitted=false`、`countsAsCommitted()=true`，与修复语义一致。
- t0123_code_f0002：已消除。`MouseMenuClipboardPaster.pollAndTapPasteMenu` 在确认菜单后清空，清空成功则重新 `findPasteButton()` 取新坐标，取不到按 `NotPasted("清空原内容后「粘贴」菜单已消失")` 返回，不再复用旧坐标（`text_input_router.kt:127-146`）；`KeyboardlessTextRouterTest.kt:353-382` 覆盖「清空后按新坐标 (150,270) 点击」与「菜单缺失时 `fieldClearer` 零调用」。
- t0123_code_f0003：已消除。`focusSettleMs<=0` 走单独分支，仅检查一次当前状态即返回（`text_input_router.kt:296-299`）；有界轮询也改成先推进 `waited` 再检查（`:300-309`），不再存在零间隔永不递增的忙等。
- t0123_code_f0004：主路径已消除。`focusedInputCenter()` 与 `editableNode()` 都改为复用 `findFocusedEditableInputNode`（`android_text_sinks.kt:290-313,352-376`），`AccessibilityNodeFieldInspector` 同步委托同一 helper（`ime_commit_and_readback.kt:163-166`）。残留问题另记 f0008。
- t0123_code_f0005：部分消除。粘贴通道用 `paste.cleared`、页面数字盘/软键盘用 `fieldInspector?.clearFocusedField()` 的真实返回值回执（`text_input_router.kt:396,478,496`），但 IME 通道仍以请求值回填，另记 f0007。
- t0123_code_f0006：已消除。`typeTextLanded(snapshot, attempt)` 单处实现（`action_guardrails.kt:364-367`），`reconcileUncommittedTypeAttempt`（`:183`）与 `verifyTextBeforeSend`（`:335`）共用，不再逐字复制。

### Findings

#### t0123_code_f0007 - IME 通道的 `clearedFirst` 仍直接回显请求值，清空动作结果被丢弃

- 严重度：minor
- 锚点：AC-0003「`clear_first`……回退通道正确替换旧值」＋诚实回执失真（与 Round 1 f0005 同类，仅 IME 分支未修）
- 位置：`src/app/src/main/java/com/aiou/agent/input/text_input_router.kt:387-389`、`src/app/src/main/java/com/aiou/agent/input/ime_commit_and_readback.kt:59-69`
- 问题：`AccessibilityImeTextCommitter.commitWholeText` 里 `deleteSurroundingText(...)` 的布尔结果未参与返回值判定，`runCatching` 只把 `commitText` 的结果带回；路由侧 `if (... commitWholeText(...)) { clearConfirmed = clearFirst }` 直接把请求参数当作「已清空」。可复现状态：IME 可用、`clear_first=true`，`deleteSurroundingText` 返回 false 但 `commitText` 成功（旧文本残留＋新文本追加），随后回读为可读不匹配或不可观测；最终回执仍带 `clearedFirst=true`，`formatHonestSummary` 输出「已先清空原内容」并同时输出「回读不一致（当前框内文本：旧值+新值）」或「无可读节点未核验」，自相矛盾。粘贴/按键通道已按实际返回值回执，仅 IME 残留。
- 建议：让 `commitWholeText` 把 `deleteSurroundingText` 的结果并入返回值（或返回清空确认值），路由用该值填 `clearConfirmed`；清空失败时回执置 `clearedFirst=false` 并在诊断中说明「IME 未确认清空」。

#### t0123_code_f0008 - WebView 聚焦回退的旧实现 `findFocusedEditablePoint` 已成生产死代码，且与共享 helper 语义分叉

- 严重度：minor
- 锚点：代码质量（死代码/重复实现），f0004 统一后的残留
- 位置：`src/app/src/main/java/com/aiou/agent/input/android_text_sinks.kt:214-226`；测试引用 `src/app/src/test/java/com/aiou/agent/input/AndroidTextSinksTest.kt:207,211`
- 问题：`findFocusedEditablePoint(windows, …)` 当前只有测试调用，生产路径已全部改走 `findFocusedEditableInputNode`。两套判定已分叉：旧实现只认 `node.editable`，新实现认 `isEditable || className.endsWith("EditText") || isPassword`。保留它会让「WebView 容器回退」的旧实现被测试持续断言，而真正上线的语义无人以该 helper 表达；后续若有人改回用 `captureWindowSnapshots` 版本，`EditText` 类名场景会再次失效。
- 建议：删除 `findFocusedEditablePoint` 与对应旧用例，或让它内部委托 `findFocusedEditableInputNode` 的同一判定，保持单一实现；`AndroidTextSinksTest.kt:207-211` 两例改为覆盖共享 helper/snapshot 采集的真实语义。

#### t0123_code_f0009 - 「目标文本已落在其他输入框、当前聚焦框为空」时仍会触发 `STATUS_BLOCKED_DECISION`（AC-0004 严格语义下的放行缺口）

- 严重度：minor
- 锚点：AC-0004「若后续观察到输入框已实际具有非空目标文本……后续点击搜索/确认/提交正常放行」；低置信度边界态
- 位置：`src/app/src/main/java/com/aiou/agent/agent/action_guardrails.kt:335-351`（`verifyTextBeforeSend` → `verifyFocusedField`）
- 问题：`reconcileUncommittedTypeAttempt` 已把陈旧 `lastTypeAttempt` 置空，`verifyTextBeforeSend` 首段也加了 `!typeTextLanded(...)`，但同一函数随后在「存在聚焦编辑框」时调用 `verifyFocusedField`：`if (focused.text.isBlank()) return "发送前检查失败：文本未上屏，当前输入框仍为空"`，与 `attempt`/`typeTextLanded` 无关。可复现状态：失败 `Type("北京")` 后文本实际已写入字段 A（`typeTextLanded=true`），模型改点了一个非提交控件，焦点落在字段 B（空），再点「搜索」→ 门禁仍返回 `BlockRecoverable(STATUS_BLOCKED_DECISION)`。初始 AC 描述的「输入框已具有目标文本」条件成立但后续提交仍被拦，严格按 AC 文本属于放行不完整；若设计意图是「仅当当前聚焦框有文本才放行」，则应在 spec/注释里明确，而非与 AC 并列。
- 建议：在 `verifyTextBeforeSend` 命中 `typeTextLanded` 时直接 `return null`（或让 `verifyFocusedField` 在 `attempt` 为「已核销」时跳过空框判定），只保留「全屏无任何目标文本」的拦截；同时补一条「文本落在非聚焦框、聚焦框为空」的用例固定语义。

### 结论

- 前轮 finding 复核：f0001/f0002/f0003/f0006 按 diff 与代码核实已真修；f0004 主路径已消除、旧 helper 残留（f0008）；f0005 粘贴与按键通道已修，IME 分支残留（f0007）。无「换形式弱化」或「只改注释」的情况；上轮 6 条已修项都能在代码里找到对应真实改动。
- 本轮新发现：3 条（均 minor，非阻断）。
- 未进表的提示：
    - 文件过大（实现源码阈值 400 行、本 task 仍在净增）：`src/app/src/main/java/com/aiou/agent/input/text_input_router.kt` 516 行、`src/app/src/main/java/com/aiou/agent/input/android_text_sinks.kt` 541 行。按降级规则只在此列出。
    - 圈复杂度：`TextInputRouter.executeRouteCascade` 近似 McCabe 14~16（5 通道 × `settle` 三态 × 失败汇总），仍高于建议阈值；当前未产出可观测分支漏处理，仅提示，建议后续拆「单通道尝试 + 结果归一」。
    - 性能：`ObservationIndexer.horizontalPositionOf`（`observation_indexer.kt:229-239`）对每个元素全量 count，且新版 `renderBudgetedView` 的 `elements.any { … in chosen }` 每元素再扫全表，观察构建整体 O(n²)（n 为截断前候选节点数）；当前规模可接受。
    - 截断优先保留会改变编号连续性：`renderBudgetedView` 现在会在字节预算跳过长行后继续收后续短行，模型可能看到 `@1 @3` 这种非连续编号（`@编号` 仍可直接解析；截断声明仍给出省略数量）。属预期设计，仅提示可读性。
    - `PromptAssembler.buildScopeSection` 新增两条未编号文本插在「3.」与「4.」之间，编号连续性仍不理想（纯文案）。
    - `src/app/src/debug/java/com/aiou/agent/bridge/BleHidDebugReceiver.kt:128-147` 的调试路由未注入 `fieldInspector`/`fieldClearer`，因此 `exec:text` 在首通道执行后固定落 `unobservable` 并停止；该路径不发 `clear_first`，仅影响调试工具的回退观察，非生产行为。
    - 独立复跑：`:app:testDebugUnitTest --tests 'com.aiou.agent.input.*'` 33 例 0 失败，`--tests 'com.aiou.agent.agent.*' --tests 'com.aiou.agent.service.*'` 170 例 0 失败；并行 Gradle 全量 `--rerun-tasks` 出现 `ClassNotFoundException`/XML 写盘假失败（与本 task 代码无关，串行重跑即绿，与 test reviewer Round 2 观察一致）。
- 总体判断：AC-0001/0002/0003/0004 的实现层落点与打勾复核均成立，前轮唯一 blocker 已按三态回执收敛；本轮仅 3 条 minor（IME 回执诚实性、旧 helper 死代码、聚焦空框边界态），无未解决 critical/important，PASS。
- 系统性 follow-up：未见等价既有 task；f0007/f0008 属本 task 内可直接收尾的残留，建议不单独立项。若后续要做「多输入框表单门禁语义统一」，可另立 task（建议 slug `guardrail_multifield_text_release`，非阻断）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`agent_observation_runtime.kt:65` 把 `majorViewChange || omittedCount>0` 注入 `ObservationTriage.selectTier`，`observation_triage.kt:24` 升级 `STRUCTURE_AND_IMAGE`，`observation_indexer.kt:181-212` 先保留可编辑节点；`station_picker_observation_test.kt` 3 例覆盖页面切换、新弹窗、截断优先保留搜索框（`maxNodes=4` 时 `omittedCount=53`），该 suite 全绿。
- AC-0002：TICK-VALID，re_verified。`observation_models.kt:11-20,44-45` 输出左/中/右，`:201-202` 多同名可交互控件返回 `Ambiguous`，`:133-138` 候选描述含 `@编号`/方位/坐标；`semantic_actions.kt:269,316,350,371` 全路径转 `TARGET_AMBIGUOUS`；`prompt_assembler.kt:183-185` 补长选项页搜索框直输与同名强制 `@编号`，`VlmProtocolTest` 断言命中，相关 suite 全绿。
- AC-0003：TICK-VALID，re_verified。`android_text_sinks.kt:280-313` 共享 `EditText` 类名 + 活跃窗口回退定位，`text_input_router.kt:278-310` 600ms 有界短轮询（`focusSettleMs<=0` 只查一次），`:338-465` 三态级联（匹配即止/不匹配降级/不可观测停并 `verified=false`+禁盲交），`clearedFirst` 改为按通道实际结果回执；`TextInputCascadeTest` 5 例、`AndroidTextSinksTest` 11 例、`KeyboardlessTextRouterTest` 15 例全绿（IME 回执残留见 f0007）。
- AC-0004：TICK-VALID，re_verified。`action_guardrails.kt:124`、`:176-184`、`:335`、`:364-367` 实现「已落地/改点非提交路径」核销陈旧 `lastTypeAttempt` 并共用 `typeTextLanded`；`ActionGuardrailStateTest` 新增用例覆盖两条放行路径，全绿（多字段聚焦空框边界见 f0009）。

coverage = 4 / 4

verdict: PASS

## Round 3 (2026-12-09T05:52:01+08:00)

reviewed_scope: 4c84d128c0569026

本轮以当前稳定工作区为准：`git diff 42305eee7135ed9c01e46f3bfa61866195fe8f22` 与 `git status --short` 核对完整交付（仅两份 review 报告未跟踪，无 reviewer 不可见的交付文件）；指纹用 `.repo_template/scripts/repo_task/monitoring.py` 重算为 `4c84d128c0569026`，与派审注入值一致。

### 前轮 finding 复核

- t0123_code_f0007：已消除。`AccessibilityImeTextCommitter.commitWholeText` 现返回三值 `ImeCommitOutcome`，`deleteSurroundingText` 的布尔结果并入 `COMMITTED_WITH_CLEAR` / `COMMITTED`（`src/app/src/main/java/com/aiou/agent/input/ime_commit_and_readback.kt:38-42,66-82`）；路由按结果回填 `clearConfirmed`（`src/app/src/main/java/com/aiou/agent/input/text_input_router.kt:386-398`），不再把请求参数当已清空。`HarnessTextInputReceiptTest.kt:31-43` 覆盖「删除失败但 commit 成功 → COMMITTED」。
- t0123_code_f0008：已消除。旧 `findFocusedEditablePoint`（只认 `node.editable`）已从生产与测试中删除，`editableNode()` / `focusedInputCenter()` / `AccessibilityNodeFieldInspector` 统一走 `findFocusedEditableInputNode`（`src/app/src/main/java/com/aiou/agent/input/android_text_sinks.kt:266-300,338-362`、`ime_commit_and_readback.kt:176-179`）；旧快照型用例替换为 `AndroidTextSinksTest.kt:183,221` 两例真实 WebView 容器回退。
- t0123_code_f0009：未真修，残留场景另记 f0010。`verifyTextBeforeSend` 新增的 `typeTextLanded` 早退（`action_guardrails.kt:339-340`）只在 `attempt` 非空时生效；但门禁入口在调用它之前先执行 `reconcileUncommittedTypeAttempt`（`:124`），该函数会把「失败 Type 且目标文本已落地」的 attempt 置空（`:183`），于是 `verifyTextBeforeSend(snapshot, null)` 取不到 attempt，早退永不命中，仍落到 `verifyFocusedField` 的空框判定。新增的焦点切换用例用 `ExecutionResult(ok = true)`（committed=true）而非失败回执，绕开了真实失败入口（`ActionGuardrailStateTest.kt:33-44`）。

### Findings

#### t0123_code_f0010 - 失败 Type 的文本已落到其他输入框、焦点切到空框时，提交仍被误拦为「未上屏」

- 严重度：important
- 锚点：AC-0004「若后续观察到输入框已实际具有非空目标文本……后续点击「搜索/确认/提交」正常放行，不再死锁触发 `STATUS_BLOCKED_DECISION`」；行为缺陷：文本明明已在屏上，门禁却反馈「文本未上屏，当前输入框仍为空」并阻断。
- 位置：`src/app/src/main/java/com/aiou/agent/agent/action_guardrails.kt:124`（先核销）、`:176-184`（置空 attempt）、`:334-346`（`verifyTextBeforeSend`）、`:348-353`（`verifyFocusedField`）；用例 `src/app/src/test/java/com/aiou/agent/agent/ActionGuardrailStateTest.kt:33-44`
- 问题：帧内含字段 A「北京」（未聚焦）与字段 B「」（聚焦），先 `recordExecuted(Type("北京"), ExecutionResult(ok = true, reason = "回读未确认", textCommitted = false))`，随后执行过一次非提交点选（`lastSubmittedTarget == null`），再点击「提交」：`evaluateBeforeExecute` 的 `reconcileUncommittedTypeAttempt` 因 `typeTextLanded == true` 将 `lastTypeAttempt` 清空；`isSendLikeAttempt` 对「提交」仍为真；`verifyTextBeforeSend(snapshot, null)` 跳过 attempt 分支后，在 `verifyFocusedField` 处对空的聚焦框 B 返回「发送前检查失败：文本未上屏，当前输入框仍为空」，最终 `GuardOutcome.BlockRecoverable(STATUS_BLOCKED_DECISION)`。之后每次提交都会重复同一核销→空框拦截，无法自愈，正是本 task 要消灭的误死锁类型。Round 2 的 f0009 只修了「attempt 保持非空」的 committed 情形；未 committed 的真实失败入口仍未放行。新增用例 `ActionGuardrailStateTest.kt:33-44` 记录的是 `ExecutionResult(ok = true)`（`textCommitted` 默认取 `ok`，即 true），因此 `reconcile` 的 `if (attempt.committed) return` 提前返回，没有覆盖上述失败路径。
- 建议：不要在 `reconcileUncommittedTypeAttempt` 里抹掉「文本已落地」这一事实。最小修复是把「已落地」判定前移到 `verifyTextBeforeSend` 并让它独立于 attempt 是否被核销（例如核销时保留一个 `lastTypeTextLanded` 标记，或 `verifyFocusedField`/`verifyUnfocusedFields` 在快照内任意非空字段命中目标文本时直接放行）；同时把 `ActionGuardrailStateTest.kt:33-44` 的用例改为失败 `Type`（`textCommitted = false`）并保留「A 有文本、B 聚焦为空」的帧，固定 AC-0004 的放行语义。

### 结论

- 前轮 finding 复核：f0007、f0008 已按 diff 与代码核实真修；f0009 未真修（`committed` 情形通过，失败 Type + 焦点切换的实际入口仍拦截），另记 f0010。无「只改注释」或「换形式弱化」。
- 本轮新发现：1 条（important）。
- 未进表的提示：
    - 文件过大（实现源码阈值 400 行、本 task 仍净增）：`src/app/src/main/java/com/aiou/agent/input/text_input_router.kt` 525 行、`src/app/src/main/java/com/aiou/agent/input/android_text_sinks.kt` 527 行。按降级规则只在此列出。
    - 圈复杂度：`TextInputRouter.executeRouteCascade` 近似 McCabe 14~16（5 通道 × `settle` 三态 × 失败汇总），建议后续拆「单通道尝试 + 结果归一」；未单独产出可观测缺陷，仅提示。
    - 性能：`ObservationIndexer.horizontalPositionOf` 对每个元素全量数同行 peer，`renderBudgetedView.tryShow` 的 `elements.any { it.zone == … && it.index in chosen }` 每元素再扫全表，观察构建整体 O(n²)（n 为截断前候选节点数）；当前规模可接受。
    - 截断优先保留使编号可能非连续（如 `@1 @3`）；`@编号` 仍可解析且截断声明给出省略数量，属预期设计。
    - `PromptAssembler.buildScopeSection` 新增两条未编号文本仍插在「3.」与「4.」之间，编号连续性不理想（纯文案）。
    - IME 真实桥接中 `InputConnection.deleteSurroundingText` 无返回值，`Api33ImeBridge` 只能恒报 `true`；设备侧「已清空」仍依赖随后的回读失配来兜底，属平台限制。
    - 独立复跑：`:app:testDebugUnitTest --tests` 六套相关用例 40 例 0 失败，全量 `:app:testDebugUnitTest` 337 例 0 失败。并行 `--rerun-tasks` 仍出现与本 task 代码无关的 XML 写盘假失败（串行重跑即绿，与 Round 2 一致）。
- 总体判断：AC-0001/0002/0003 实现与打勾复核成立；AC-0004 的失败 Type + 焦点切换路径仍会被 `verifyFocusedField` 误拦为「未上屏」，属未解决的 important，判定 FAIL。
- 系统性 follow-up：f0010 属本 task 内可直接收尾的门禁核销语义，建议不单独立项；若后续统一多输入框表单放行语义，可另立 task（建议 slug `guardrail_multifield_text_release`，非阻断）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`agent_observation_runtime.kt:65` 把 `majorViewChange || omittedCount>0` 注入分诊，`observation_triage.kt:24` 升级 `STRUCTURE_AND_IMAGE`，`observation_indexer.kt:181-212` 先保留可编辑节点；`StationPickerObservationTest` 3 例覆盖同包页面切换、新弹窗、截断保留搜索框（`omittedCount=53`），全绿。
- AC-0002：TICK-VALID，re_verified。`observation_indexer.kt:227-239` 同行 peer 输出左/中/右，`observation_models.kt:11-20,44-45` 写入紧凑行，`:200-202` 多同名可交互控件返回 `Ambiguous`、`:133-138` 候选含 `@编号`/方位/坐标；`semantic_actions.kt:269,316,350` 全路径转 `TARGET_AMBIGUOUS`；`prompt_assembler.kt:183-188` 补两条硬约束，`VlmProtocolTest.kt:88-96` 断言命中。
- AC-0003：TICK-VALID，re_verified。`android_text_sinks.kt:266-300` 共享 `EditText` 类名 + 活跃窗口回退定位，`text_input_router.kt:278-310` 600ms 有界短轮询（`focusSettleMs<=0` 只查一次），`:338-446` 三态级联（匹配即止 / 不匹配降级 / 不可观测停并 `verified=false`+禁盲交），`clearedFirst` 按通道实际结果回执（IME 三值 `ImeCommitOutcome`）；`TextInputCascadeTest` 7 例、`AndroidTextSinksTest` 10 例、`KeyboardlessTextRouterTest` 15 例全绿。
- AC-0004：TICK-VOID，re_verified。打勾不成立：失败 Type 的文本已落到非聚焦框、焦点切到空框时，提交仍被 `verifyFocusedField` 以「当前输入框仍为空」阻断（`action_guardrails.kt:334-353` + `:124,183`，见 f0010）；新增用例以 committed 回执绕开该入口（`ActionGuardrailStateTest.kt:33-44`）。

coverage = 3 / 4

verdict: FAIL

## Round 4 (2026-12-09T06:18:03+08:00)

reviewed_scope: 93a85e3bef5f7a22

本轮交付在评审期间被改动，以下按当前工作区复核：派审 prompt 渲染于 fingerprint `9503b475d941468f`（当时 `action_guardrails.kt` 尚无落地判定、`task.md` 四条 AC 已打勾）；评审开始后实施侧继续写入，`action_guardrails.kt`（06:09:36）与 `ActionGuardrailStateTest.kt`（06:09:40）更新，`task.md` 四条打勾在 06:09:56 被撤回为 `- [ ]`，此后 5 分钟以上无变化。本报告以当前 worktree 为准，指纹用 `review_scope_fingerprint` 重算为 `93a85e3bef5f7a22`（与派审注入值不一致，说明派审快照已被后续改动取代）；`git status --short` 仅两份 review 报告未跟踪。

### 前轮 finding 复核

- t0123_code_f0007 / t0123_code_f0008：已消除，无回退（与 Round 3 结论一致，代码未再变化）。
- t0123_code_f0009：残余场景由 f0010 承接；当前代码已覆盖（见下）。
- t0123_code_f0010：当前代码已真修。`reconcileUncommittedTypeAttempt` 的核销门槛加入落地判定：`if (switchedToNonSubmitPath && !typeTextLanded(snapshot, attempt)) lastTypeAttempt = null`（`src/app/src/main/java/com/aiou/agent/agent/action_guardrails.kt:181-190`）。真实路径（失败 `Type("北京")`、`textCommitted=false` → 改点带文字的列表项等非提交控件，`lastSubmittedTarget == null` → 点「提交」）：核销时 `typeTextLanded` 命中字段 A 的「北京」，attempt 保留；`verifyTextBeforeSend` 走 `attempt != null && typeTextLanded` 分支直接返回 null（`:340-346`），得到 `GuardOutcome.Allow`。AC-0004 的两条放行语义在当前实现中成立，本轮不再有未解决的 critical / important。
- 验证缺口（测试轴）：`src/app/src/test/java/com/aiou/agent/agent/ActionGuardrailStateTest.kt:37-44` 新增的 `recordExecuted(AgentAction.Tap(500,150), …)` 坐标不落在任何可编辑框或可点击目标上，`recordTapExecuted` 会将其判为 `isPostTypeUnlabeledTap` 并写入 `lastSubmittedTarget`（`src/app/src/main/java/com/aiou/agent/agent/action_guardrails.kt:201-220`），于是 `switchedToNonSubmitPath=false`，该用例在修复前代码上也会 Allow，并未固定本次新增的 `!typeTextLanded` 核销分支；「带标签非提交控件后 `lastSubmittedTarget == null`」的真实入口仍无自动化覆盖。

### Findings

本轮无新增 finding。

### 结论

- 前轮 finding 复核：f0007、f0008 已消除；f0009 残余并入 f0010；f0010 在当前代码中已真修，未发现新的 critical / important。派审快照（06:05 渲染）中「f0010 未真修」的结论对 06:09 之前的代码成立，对当前代码已失效，此处更正。
- 本轮新发现：0 条。
- 未进表的提示：
    - AC 打勾状态：`docs/tasks/t0123_intra_app_station_picker_triage_and_input/task.md:49-52` 四条均为 `- [ ]`（06:09:56 撤回）。按「AC 复验披露」未打勾一律记 TICK-VOID，故本轮 AC 门禁全 VOID、verdict 只能 FAIL；这是交付状态问题，不是当前实现缺陷。
    - 测试覆盖（转 test 轴）：`ActionGuardrailStateTest.kt:37-44` 的焦点切换 Tap 实际走 `postTypeIconTap` 分类，未模拟「点选带文字的非提交控件后 `lastSubmittedTarget == null`」的真实入口，无法防止落地判定被回退；建议改为点选带标签的非提交控件（如 `ClickableTarget("北京站", …)` 对应坐标）后再提交。
    - 文件过大（实现源码阈值 400 行）：`src/app/src/main/java/com/aiou/agent/input/text_input_router.kt` 525 行、`src/app/src/main/java/com/aiou/agent/input/android_text_sinks.kt` 527 行；按降级规则只在此列出。
    - 圈复杂度：`TextInputRouter.executeRouteCascade` 近似 McCabe 14~16；性能：`ObservationIndexer` 观察构建 O(n²)；`PromptAssembler` 编号连续性；均为既有提示，本轮无变化。
    - 独立复跑：`:app:testDebugUnitTest` 七个相关 suite（`ActionGuardrailStateTest`、`TextInputCascadeTest`、`KeyboardlessTextRouterTest`、`AndroidTextSinksTest`、`StationPickerObservationTest`、`VlmProtocolTest`、`HarnessTextInputReceiptTest`）BUILD SUCCESSFUL，`ActionGuardrailStateTest` 3 例 0 失败。
- 总体判断：代码层 f0010 已真修、无未解决 blocker；但交付的 AC 打勾在评审期间被撤回、工作区相对派审指纹已变化，按门禁 AC 全 VOID，verdict FAIL。实施侧完成重新验证并重打勾、以一致 scope 重新派审后即可 PASS。
- 系统性 follow-up：f0010 已在本 task 内收尾；若后续统一多输入框表单放行语义，可另立 task（建议 slug `guardrail_multifield_text_release`，非阻断）。

### AC 复验方式

- AC-0001：TICK-VOID，re_verified。`task.md:49` 已撤回打勾；实现层证据成立（`agent_observation_runtime.kt:65`、`observation_triage.kt:24`、`observation_indexer.kt:181-212`，`StationPickerObservationTest` 通过），待实施侧重打后确认。
- AC-0002：TICK-VOID，re_verified。`task.md:50` 已撤回打勾；实现层证据成立（`observation_indexer.kt:228-240`、`observation_models.kt:41-45,133-137,200-202`、`semantic_actions.kt:269,316,350,371`、`prompt_assembler.kt:183-188`，`VlmProtocolTest` 通过）。
- AC-0003：TICK-VOID，re_verified。`task.md:51` 已撤回打勾；实现层证据成立（`android_text_sinks.kt:266-300`、`text_input_router.kt:278-310,338-446`，三态级联与无节点 `verified=false` 禁盲交均在），相关 suite 通过。
- AC-0004：TICK-VOID，re_verified。`task.md:52` 已撤回打勾；当前实现已按落地判定放行（`action_guardrails.kt:181-190,340-346`），但用例未覆盖真实非提交点选入口，需实施侧重验后恢复打勾。

coverage = 0 / 4

verdict: FAIL

## Round 5 (2026-12-09T06:33:15+08:00)

reviewed_scope: 6d315a53a18ef247

本轮为最终轮（review_limit=5）。以当前稳定工作区为准：`git diff 42305eee7135ed9c01e46f3bfa61866195fe8f22` 与 `git status --short` 核对完整交付，未跟踪文件仅两份 review 报告；交付代码自 06:09:40 后未再变化（仅 `task.md` 06:20:08 重打勾、`progress.md` 06:09:53 更新）。指纹用 `monitoring.review_scope_fingerprint` 复算为 `6d315a53a18ef247`，与派审注入值一致。独立复跑 `test_cmd` 全链路：Python 552 passed；`:app:testDebugUnitTest` 337 例 0 失败；`:testapp:testDebugUnitTest`、`assembleDebug`、`lintDebug` 均 BUILD SUCCESSFUL；模板契约 408 passed / 1 skipped。

### 前轮 finding 复核

- t0123_code_f0001：已消除，代码未回退。`TextInputReceipt.unobservable` 与 `countsAsCommitted()`（`src/app/src/main/java/com/aiou/agent/input/ime_commit_and_readback.kt:191-195`）仍贯通 `handleType`（`src/app/src/main/java/com/aiou/agent/agent/peripheral_actuator.kt:400-409`）与终态复核，无节点画布不再被误判未上屏。
- t0123_code_f0002：已消除。清空后重新定位粘贴按钮，菜单消失按 `NotPasted` 返回（`src/app/src/main/java/com/aiou/agent/input/text_input_router.kt:127-146`），`KeyboardlessTextRouterTest.kt:353-411` 两例覆盖。
- t0123_code_f0003：已消除。`focusSettleMs<=0` 单次检查即返回，**有界轮询先推进 `waited` 再探测**（`text_input_router.kt:296-309`），`text_input_cascade_test.kt:174-200` 断言 600ms 上限。
- t0123_code_f0004：已消除。`editableNode()` / `focusedInputCenter()` / `AccessibilityNodeFieldInspector` 统一走 `findFocusedEditableInputNode`（`src/app/src/main/java/com/aiou/agent/input/android_text_sinks.kt:266-300,338-362`、`ime_commit_and_readback.kt:176-179`）；旧 `findFocusedEditablePoint` 已无引用。
- t0123_code_f0005 / f0007：已消除。`ImeCommitOutcome` 三值区分 `COMMITTED_WITH_CLEAR`，路由按实际返回填 `clearConfirmed`（`text_input_router.kt:386-398`、`ime_commit_and_readback.kt:66-82`），粘贴/按键通道也使用真实清空结果。
- t0123_code_f0006：已消除。`typeTextLanded` 单处实现并被核销与发送前校验共用（`src/app/src/main/java/com/aiou/agent/agent/action_guardrails.kt:340-346,372-375`）。
- t0123_code_f0008：已消除。旧快照型 helper 与旧用例删除，`AndroidTextSinksTest.kt:183-273` 改用真实 Robolectric 服务树验证 WebView 容器回退与仅容器负例。
- t0123_code_f0009：已消除（本轮按真实失败回执复核）。失败 `Type` 后目标文本落在非聚焦框、焦点切到空框时，`verifyTextBeforeSend` 在 `typeTextLanded` 命中后直接放行（`action_guardrails.kt:340-346`），与 `ActionGuardrailStateTest.kt:33-45` 的 `ExecutionResult(textCommitted=false)` 入口一致。
- t0123_code_f0010：已消除。核销门槛改为「改点非提交路径**且**屏上确无目标文本」才清空（`action_guardrails.kt:181-190`）；真实路径为带标签列表项点选（`lastSubmittedTarget==null`）时保留已落地 attempt，提交前由 `:346` 放行。当前实现与该 AC 语义一致，无回退。

### Findings

本轮无新增 finding。f0010 真实入口（带标签非提交点选）的用例固定力缺口属测试轴，已由 test 报告 Round 5 `t0123_test_f0008` 记录同一断言缺口，本报告按职责边界不重复立项；实现层本身经代码推演可走通该入口。

### 结论

- 前轮 finding 复核：f0001~f0010 均已按当前 diff/代码核实消除，无「只改注释」或「换形式弱化」；f0009/f0010 的落地文本放行语义在代码层成立。
- 本轮新发现：0 条。
- 未进表的提示：
    - 文件过大（实现源码阈值 400 行、本 task 仍净增）：`src/app/src/main/java/com/aiou/agent/input/text_input_router.kt` 525 行、`src/app/src/main/java/com/aiou/agent/input/android_text_sinks.kt` 527 行。按降级规则只在此列出。
    - 圈复杂度：`TextInputRouter.executeRouteCascade` 近似 McCabe 14~16（5 通道 × `settle` 三态 × 失败汇总），未产出可观测分支漏处理，建议后续拆「单通道尝试 + 结果归一」。
    - 性能：`ObservationIndexer.horizontalPositionOf` 对每个元素全量数同行 peer，`renderBudgetedView.tryShow` 的 `elements.any { it.zone == … && it.index in chosen }` 每元素再扫全表，观察构建整体 O(n²)（n 为截断前候选节点数）；当前规模可接受。
    - 截断优先保留使编号可能非连续（如 `@1 @3`）；`@编号` 仍可解析且截断声明给出省略数量，属预期设计。
    - `PromptAssembler.buildScopeSection` 新增两条未编号文本插在「3.」与「4.」之间，编号连续性不理想（纯文案）。
    - AC-0004 的「改点非提交路径」在「屏上确无目标文本且当前聚焦框为空」时仍会被 `verifyFocusedField` 的空框检查拦下（`action_guardrails.kt:354-359`）。这是独立的「空输入不得提交」既有护栏，不是陈旧 attempt 死锁；如需连空框也放行，应先改 spec 明确语义，本轮不据此判缺陷。
    - 独立复跑：`:app:testDebugUnitTest` 337 例 0 失败（`ActionGuardrailStateTest` 3 例、`TextInputCascadeTest` 7 例、`KeyboardlessTextRouterTest` 15 例、`AndroidTextSinksTest` 10 例、`StationPickerObservationTest` 3 例、`VlmProtocolTest` 15 例、`HarnessTextInputReceiptTest` 2 例均绿）；全量 `test_cmd` 通过。
- 总体判断：四条 AC 的实现落点与打勾均成立，前轮全部 blocker 已消除，本轮 0 条新增 finding，无未解决 critical / important，PASS。
- 系统性 follow-up：无新增。真实入口用例固定力缺口已由 test 轴 `t0123_test_f0008` 跟踪；若后续统一多输入框表单放行语义，可另立 task（建议 slug `guardrail_multifield_text_release`，非阻断）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`agent_observation_runtime.kt:65` 将 `majorViewChange || omittedCount>0` 注入分诊，`observation_triage.kt:24` 升级 `STRUCTURE_AND_IMAGE`，`observation_indexer.kt:184-212` 截断优先保留可编辑输入框；`StationPickerObservationTest` 3 例覆盖同包页面切换、新弹窗、56 项截断保搜索框（`omittedCount=53`），全绿。
- AC-0002：TICK-VALID，re_verified。`observation_indexer.kt:228-240` 同行并列输出左/中/右，`observation_models.kt:41-45` 并入紧凑行，`:200-202` 同名可交互控件返回 `Ambiguous`、`:133-138` 候选含 `@编号`+方位+坐标；`semantic_actions.kt:269,316,350,371-378` 全路径转 `TARGET_AMBIGUOUS`；`prompt_assembler.kt:183-188` 补两条硬约束，`VlmProtocolTest` 断言命中。
- AC-0003：TICK-VALID，re_verified。`android_text_sinks.kt:266-300` 共享 `EditText` 类名 + 活跃窗口回退定位，`text_input_router.kt:296-309` 600ms 有界短轮询（零间隔只查一次），`:338-446` 三态级联（匹配即止 / 不匹配降级 / 不可观测停并 `verified=false`+禁盲交），`clearedFirst` 按通道真实结果回执；`TextInputCascadeTest`、`AndroidTextSinksTest`、`KeyboardlessTextRouterTest`、`HarnessTextInputReceiptTest` 全绿。
- AC-0004：TICK-VALID，re_verified。`action_guardrails.kt:181-190` 按「改点非提交路径且未落地」核销陈旧 attempt，`:340-346` 对已落地文本直接放行，`:148-151` 放行后清空陈旧状态；`ActionGuardrailStateTest.kt:8-46` 覆盖「回读补录」「改点列表项」「焦点切空框」三条放行路径（真实入口固定力缺口见 test 轴 `t0123_test_f0008`，非实现缺陷）。

coverage = 4 / 4

verdict: PASS
