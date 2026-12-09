# Task review t0123（reviewer_focus: 测试）

- task：`t0123_intra_app_station_picker_triage_and_input`
- spec：`docs/tasks/t0123_intra_app_station_picker_triage_and_input/task.md`
- diff_anchor：`42305eee7135ed9c01e46f3bfa61866195fe8f22`
- target：`git diff 42305eee7135ed9c01e46f3bfa61866195fe8f22`
- round：1
- reviewed_at：2026-12-09T05:12:00+08:00

reviewed_scope: ba80f8c5fdb97b0a

## Findings

以下 finding 针对派审快照（prompt 渲染时刻 04:54:44 起、只读核对到约 05:02 的工作区内容）。核对结束后工作区被继续改写，见「结论」中的审查期间工作区变动；下一轮须逐条复核这些项在新代码上的状态。

### t0123_test_f0001 - 聚焦短轮询用例上界断言过宽，未锁定「检出节点即提前返回」

- 严重度：minor
- 锚点：AC-0003「点击后延迟挂载短轮询」；spec「风险与回退」要求短轮询有界且「一旦检出可编辑节点或急停立即提前返回」
- 位置：`src/app/src/test/java/com/aiou/agent/input/text_input_cascade_test.kt:97`（快照版本用例 `a tapped search field can attach on a later focus poll`，`readyAt = 150L`、`focusSettleMs = 50`、`sleeper = { elapsed += it }`）
- 问题：循环等待由注入时钟驱动，节点在 150ms 就绪，实际应在 150ms 精确返回；但断言写成 `assertTrue(elapsed in readyAt..600)`，上界等于全局上限 `MAX_FOCUS_POLL_MS`。把实现改成「先固定睡满 600ms 再检查一次」或「就绪后仍继续轮询到上限」时断言照样通过，因此低延迟提前返回没有任何测试锁定（快照实现本身是对的：`src/app/src/main/java/com/aiou/agent/input/text_input_router.kt:290-292` 命中即返回）。不判 blocking：这是断言强度/覆盖缺口，不是当前行为缺陷，也不构成 AC 假绿。
- 建议：改为精确断言 `assertEquals(readyAt, elapsed)`（时钟已注入，无不确定性），并补「节点始终不就绪 → `elapsed` 恰好等于 600」用例同时锁定上限；若担心更换轮询粒度，可断言 `elapsed <= readyAt + focusSettleMs` 这类与注入间隔挂钩的紧上界，而不是直接放到全局 600ms。

### t0123_test_f0002 - `AccessibilityNodeFieldInspector` 的 WebView/EditText 回读路径无测试

- 严重度：minor
- 锚点：AC-0003「对齐 `AccessibilityNodeTextWriter.editableNode()` 与 `AccessibilityNodeFieldInspector`（补齐 `EditText` 类名判定及 `findFocus(FOCUS_INPUT)` 返回外层 `WebView` 容器时的活动窗口可编辑子节点回退扫描）」
- 位置：`src/app/src/test/java/com/aiou/agent/input/AndroidTextSinksTest.kt:213-246`（快照版本新用例只构造 `AccessibilityNodeTextWriter`）；`src/app/src/main/java/com/aiou/agent/input/ime_commit_and_readback.kt:163-166`（inspector 改为委托共享 helper）
- 问题：新 Robolectric 用例验证 writer 的 `available()`/`focusedInputCenter()` 在「`findFocus` 命中不可编辑外层容器 → 活跃窗口子树回退」时能定位内部 `EditText`，但没有任何测试实例化 `AccessibilityNodeFieldInspector`（全测试目录 grep 无引用）。级联的「三态回读」正是靠 inspector 的 `refreshAndReadback` 读文本：若 inspector 侧接线失效，真实 WebView 场景会永远落在「无节点不可观测」，虽不会盲交，但会把「已上屏」误判为未核验并阻止提交。共享 helper 已被 writer 用例覆盖，剩余是单行委托，故按覆盖扩展记 minor。
- 建议：复用同一 Robolectric 控件树 fixture，直接构造 `AccessibilityNodeFieldInspector { service }`，断言 `inspectTargetField`/`refreshAndReadback` 能读到内部 `EditText` 文本、`clearFocusedField()` 作用于该子节点而非外层容器。

### t0123_test_f0003 - `clearFirst` 只覆盖 IME 回退通道，粘贴/按键通道的清空时机无测试

- 严重度：minor
- 锚点：AC-0003「`clear_first` 在上级通道静默失效时不提前破坏原内容且回退通道正确替换旧值」
- 位置：`src/app/src/test/java/com/aiou/agent/input/text_input_cascade_test.kt:9-37`（快照版本只构造 `NodeTextWriter` + `ImeTextCommitter`，无 `ClipboardPaster`/`KeypadLocator` 的 `clearFirst` 用例）；生产侧 `src/app/src/main/java/com/aiou/agent/input/text_input_router.kt:124-132`（粘贴仅在确认菜单后清空）、`:430-438`、`:440-456`
- 问题：`clearFirst` 语义改动涉及三条通道：IME（有覆盖）、鼠标粘贴菜单（新增「菜单出现后才清空」，`MouseMenuClipboardPaster` 现有 10 处用例均未传 `clearFirst`/`fieldClearer`）、页面数字盘与软键盘（`tryPageKeypad`/`trySoftKeyboard` 内的 `clearFocusedField`）。这三条新路径没有断言，尤其粘贴通道「菜单未命中不得提前清空」正是 AC 要防的原内容破坏。快照实现按读码正确，按覆盖扩展记 minor。
- 建议：在 `KeyboardlessTextRouterTest` 或 `text_input_cascade_test` 增加粘贴通道两例：菜单未出现时 `fieldClearer` 不被调用、旧文本保留；菜单出现且清空后按新坐标重定位并粘贴。再补 `clearFirst` 降级到按键通道时先清空旧值。

## 结论

- **审查期间工作区变动（决定本轮结论）**：prompt 于 04:54:44 渲染，对应指纹 `ba80f8c5fdb97b0a`。只读核对期间（05:04:44–05:06:58）实施侧继续改写 `src/app/src/main/java/com/aiou/agent/input/ime_commit_and_readback.kt`、`text_input_router.kt`、`peripheral_actuator.kt`、`action_guardrails.kt` 以及 `src/app/src/test/java/com/aiou/agent/input/text_input_cascade_test.kt`、`AndroidTextSinksTest.kt`、`KeyboardlessTextRouterTest.kt`、`HarnessTextInputReceiptTest.kt`，并撤回 `task.md` 的全部 AC 打勾（现为 `- [ ]`）。当前重算指纹为 `440569abbbbab5e3`，与派审指纹不一致；本轮核对过的测试与代码已不是当前交付内容，因此本轮不能给出可绑定的 PASS/FAIL，须在实施方重新打勾并稳定后重审。
- 快照实质结论：被核对的那一版（AC 已打勾、全量 `:app:testDebugUnitTest` 330 例 0 失败 0 跳过）四条 AC 都有真实、可判别（改动即红）的测试支撑，未发现危险模式、mock 误用或假绿；只有上述 3 条覆盖/断言强度 minor。抽查反证：页面切换/弹窗/截断三例在移除 `incompleteOrTransitionedView` 或输入框优先渲染后会落到 `STRUCTURE_ONLY`/丢失搜索框；歧义用例在恢复 `firstOrNull` 后会命中左侧；级联用例在恢复「通道返回真即结束」后会失败。
- 改写后工作区抽查（仅供下一轮参考，不构成本轮结论）：05:12 对当前工作区复跑 `:app:testDebugUnitTest`（`--no-build-cache --rerun-tasks`）为 335 例 0 失败 0 跳过；新版 `text_input_cascade_test.kt` 已把轮询断言改为 `assertEquals(readyAt, elapsed)` 并新增「始终不就绪 → 恰好 600ms」与按键通道清空用例，`AndroidTextSinksTest` 已新增 `AccessibilityNodeFieldInspector` 的 WebView 回读用例，`KeyboardlessTextRouterTest` 已新增粘贴通道「菜单未出现不清空 / 清空后按新坐标点击」两例，`HarnessTextInputReceiptTest` 已补「最后可读通道」注释。上述三项 minor 看起来已被处理，但当前工作区 AC 仍未打勾，须实施方重新验证打勾后由下一轮以 diff 确认（本轮不得据此改判）。
- 改测方向复核：派审快照中无既有断言被删除/反转/放松。`ActionGuardrailStateTest`、`VlmProtocolTest`、`AndroidTextSinksTest` 的改动均为新增 `@Test`/新增断言，两份新测试文件为纯新增。无迁就实现的改测。（核对结束后 `HarnessTextInputReceiptTest` 等被继续改写，属下一轮复核范围。）
- 本轮新发现：3 条（均 minor，非阻断）。
- 未进表的提示：
    - 快照中 `HarnessTextInputReceiptTest.kt:211` 的 `assertEquals(InputRoute.NODE_SET_TEXT, unlandedReceipt.route)` 是 spec 依赖与约束要求「显式移除」的旧假设，实施未改。按当时新级联语义它仍成立（IME 不支持、粘贴不可用、中文不满足软键盘资格），且同用例已断言 `verified=false`、`submitted=false`，不构成假绿；建议注释说明它表达的是「最后可读通道」。
    - `VlmProtocolTest.kt:88-95` 的提示词断言是对整段 prompt 的关键词合取。当前 `车站`/`搜索框`/`同名` 只出现在新增行，判据实际足够；若后续 prompt 其他段落也出现这些词，建议收紧为整句匹配。
    - `submit=true` 在「上级失配 → 降级通道核验匹配」后放行的组合未单独覆盖（提交断言集中在直填通道与不可观测禁止提交两端），属可选扩展。
    - 观察分诊用例对 `NEW_OVERLAY_OR_DIALOG` 与 `APP_OR_PAGE_SWITCH` 都断言到同一档 `STRUCTURE_AND_IMAGE`，无法区分两条分支各自命中；AC 只要求任一条件升级，不构成缺口。
- 总体判断：本轮因交付在审查期间被改写且 AC 打勾被撤回，属于未完成的审查轮次；就地证据不具备门禁效力，须重审。
- 系统性 follow-up：无。

### AC 复验方式

- AC-0001：TICK-VOID，re_verified。审查结束时 `task.md` 已撤回打勾（现为 `- [ ]`），当前工作区无可绑定的打勾证据；快照中 `station_picker_observation_test.kt` 的三例只能证明旧快照。
- AC-0002：TICK-VOID，re_verified。同上，`task.md` 现为 `- [ ]`；快照中 `station_picker_observation_test.kt` 与 `VlmProtocolTest` 的断言只能证明旧快照。
- AC-0003：TICK-VOID，re_verified。同上，`task.md` 现为 `- [ ]`；且 `text_input_router.kt`、`ime_commit_and_readback.kt`、`text_input_cascade_test.kt` 在核对后仍被改写，旧断言（含 f0001/f0003）不可直接沿用到新交付。
- AC-0004：TICK-VOID，re_verified。同上，`task.md` 现为 `- [ ]`；`action_guardrails.kt` 在核对后仍被改写。

coverage = 0 / 4

verdict: FAIL

## Round 2 (2026-12-09T05:27:08+08:00)

reviewed_scope: ca8da6f7d17d7860

本轮以当前稳定工作区为准：`git diff 42305eee7135ed9c01e46f3bfa61866195fe8f22` 完整交付内容与 `task.md` 已重新打勾的四条 AC 一致；指纹 `ca8da6f7d17d7860` 经 `.repo_template/scripts/repo_task/monitoring.py` 重算，与派审 prompt 注入值相同，`git status --short` 无 reviewer 不可见的未跟踪交付文件（仅两份 review 报告未跟踪）。

### 前轮 finding 复核

- t0123_test_f0001：已消除。`text_input_cascade_test.kt:99` 改为精确断言 `assertEquals(readyAt, elapsed)`，锁定「检出节点立即返回」；新增 `text_input_cascade_test.kt:128` 用「始终不就绪」用例断言总预算恰好 600ms，上界与提前返回两端都有判别力。若实现改成就绪后继续轮询或固定睡满 600ms，两例分别失败。
- t0123_test_f0002：已消除。`AndroidTextSinksTest.kt:253` 新增真实 `AccessibilityNodeFieldInspector(serviceProvider)` 用例，构造「外层不可编辑 WebView 容器 + 内部聚焦 EditText」窗口树，断言 `inspectTargetField()`/`refreshAndReadback()` 均读到内部「北京」且 `focused=true`；同一 helper 的 writer 侧另有 `:215` 用例。若 inspector 回退扫描失效会落到 null 断言失败。
- t0123_test_f0003：已消除。`KeyboardlessTextRouterTest.kt:353` 断言粘贴菜单出现后才清空，并在清空后按重新定位坐标 `(150,270)` 点击；`:384` 断言菜单缺失时 `fieldClearer` 零调用且旧文本不被破坏；`text_input_cascade_test.kt:133` 补按键通道「先 clear 再 tap 序列」顺序断言。三条正是前轮要求的缺口。

### Findings

#### t0123_test_f0004 - IME/粘贴通道「返回成功但回读不匹配后继续降级」缺直接用例

- 严重度：minor
- 锚点：AC-0003「节点可读但不匹配时自动继续向下级通道降级直至上屏确认」；spec 测试策略明确列出 `NODE_SET_TEXT`/`IME_COMMIT_TEXT`/`MOUSE_PASTE_MENU` 三条通道都要验证该行为
- 位置：`src/app/src/test/java/com/aiou/agent/input/text_input_cascade_test.kt:9-38`（仅覆盖 `NODE_SET_TEXT` 假成功后降级到 IME）；`src/app/src/test/java/com/aiou/agent/agent/HarnessTextInputReceiptTest.kt:174-198`（IME/粘贴通道只在回读匹配的成功路径）
- 问题：生产侧 `text_input_router.kt:387-397` 对 IME 与粘贴通道各自调用 `settle(...)`，但没有任何用例让这两个通道返回成功却回读不匹配。若把 IME 或粘贴分支改成「通道返回 true 即结束」而不调用 `settle`，现有测试仍全绿，AC-0003 的「可读但不匹配继续降级」在这两条通道上无判别力。当前实现读码正确，不构成行为缺陷，按覆盖扩展记 minor。
- 建议：复用 `text_input_cascade_test` 的 inspector 替身，补两例：IME `commitWholeText` 返回 true 但 inspector 仍读旧值 → 断言降级到粘贴并最终 `verified=true`；粘贴 `Pasted` 后 inspector 先返回旧值 → 断言继续降级到按键通道。

#### t0123_test_f0005 - 歧义错误未断言候选方位坐标

- 严重度：minor
- 锚点：AC-0002「返回包含全部同名候选 `@编号` 与方位坐标的类型化错误供消歧」
- 位置：`src/app/src/test/java/com/aiou/agent/agent/station_picker_observation_test.kt:53`（只断言 hint 含 `@1`/`左`/`@2`/`右`）；生产模板 `src/app/src/main/java/com/aiou/agent/agent/observation_models.kt:136`
- 问题：`candidateDescriptions()` 输出格式为 `@n 区域方位 (x,y)`，但测试未断言坐标片段（如 `(265,285)`/`(790,285)`）。若后续把坐标从 hint 中删除，测试仍通过，AC-0002 的「方位坐标」这一半无证据。
- 建议：追加 `hint.contains("(265,285)") && hint.contains("(790,285)")`（或按 `candidateDescriptions()` 实际输出断言），一行即可锁定。

### 结论

- 前轮 finding 复核：f0001 / f0002 / f0003 均按 diff 与当前代码核实已真修，非换形式弱化；f0001 的精确上界与 600ms 上限双断言、f0003 的「菜单未出现不清空」均直接对应前轮要求。
- 改测方向复核：无。本轮 diff 对既有测试只有新增 `@Test` 与一条解释性注释（`HarnessTextInputReceiptTest.kt:211`），无删除/反转/放松断言；新注释说明旧断言在新三态语义下仍成立（「最后可读通道」），属显式说明而非迁就实现。
- 本轮新发现：2 条（均 minor，非阻断）。
- 未进表的提示：
    - `AccessibilityNodeFieldInspector.clearFocusedField()` 的真实子树清空动作仍无 Robolectric 用例；但它与已覆盖的 `findFocusedEditableInputNode` 共用同一节点定位 helper，剩余风险低，属可选扩展。
    - 索引器只对 `editable` 节点做截断优先保留（`observation_indexer.kt:112-118`）；若某些 App 的「搜索入口」是不可编辑的整行可点控件，该行仍可能被截断挤出。AC 语境中的 12306 选站页搜索框是可编辑输入，故未判缺陷，仅提示。
    - 独立复跑证据：`./src/gradlew -p src :app:testDebugUnitTest --no-build-cache --max-workers=1` 得 335 例 0 失败 0 跳过（65 个 suite）。并行 Gradle（`org.gradle.parallel=true`）下本轮两次遇到 build cache 打包/XML 写盘导致的 `ClassNotFoundException` 假失败，串行重跑即全绿，判定为本地构建环境问题、非本 task 交付缺陷。
- 总体判断：前轮 3 条 minor 全部真修，四条 AC 打勾均有可判别测试支撑；本轮仅新增 2 条非阻断 minor，无 critical/important，PASS。
- 系统性 follow-up：无。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`station_picker_observation_test.kt:20-39` 经真实 `LocalAgentRuntime`+`ObservationIndexer` 断言同包页面切换、新弹窗均升 `STRUCTURE_AND_IMAGE`、同页新增节点仍 `STRUCTURE_ONLY`，且 56 行列表在 `maxNodes=4` 截断时搜索框仍在 `formattedText`、`omittedCount=53`；`agent_observation_runtime.kt:65`/`observation_triage.kt:23` 为被验证路径。
- AC-0002：TICK-VALID，re_verified。`station_picker_observation_test.kt:41-57` 断言双「南京」纯文本解析返回 `Failed`、hint 含 `@1`/`左`/`@2`/`右`，`@2` 精确命中右侧 `(790,285)`，紧凑视图含左/右标记；`VlmProtocolTest.kt:88-95` 断言日常提示词含 车站/搜索框/type 与 同名/@编号。
- AC-0003：TICK-VALID，re_verified。`text_input_cascade_test.kt:9-38` 覆盖直填假成功→IME 替换且旧文本保留到替换前，`:41-68` 覆盖无节点执行一次即停且 `verified=false`/禁提交，`:99`/`:128` 覆盖 150ms 检出即返回与 600ms 上限，`:133-159` 覆盖数字盘清空后按键；`AndroidTextSinksTest.kt:215-291` 覆盖 WebView 容器回退读；`KeyboardlessTextRouterTest.kt:353-409` 覆盖粘贴清空时序。
- AC-0004：TICK-VALID，re_verified。`ActionGuardrailStateTest.kt:7-33` 断言陈旧未上屏仍 `BlockRecoverable`，框内出现目标文本后 `Allow`，失败 Type 后改点列表选项再点提交也 `Allow`；生产路径见 `action_guardrails.kt:171-183`。

coverage = 4 / 4

verdict: PASS

## Round 3 (2026-12-09T05:51:47+08:00)

reviewed_scope: 4c84d128c0569026

本轮以当前稳定工作区为准：`git diff 42305eee7135ed9c01e46f3bfa61866195fe8f22` 的完整交付内容、`task.md` 已重新打勾的四条 AC，以及 Git 状态一致。指纹 `4c84d128c0569026` 经 `.repo_template/scripts/repo_task/monitoring.py` 重算，与派审 prompt 注入值相同；`git status --short` 仅两份 review 报告未跟踪（流程文件），无 reviewer 不可见的未跟踪交付物。

### 前轮 finding 复核

- t0123_test_f0004：已消除。`src/app/src/test/java/com/aiou/agent/input/text_input_cascade_test.kt:105` 新增「IME 返回 `COMMITTED` 但字段仍为旧值 → 降级粘贴并 `verified=true`」，`:139` 新增「粘贴返回 `Pasted` 但字段未变 → 降级页面数字盘」，两例都用 `visits` 断言通道调用顺序（`["ime","paste"]` / `["paste","clear","tap:100","tap:200"]`）。若把 IME/粘贴分支改回「通道返回成功即结束」，两例的路由与通道序列断言会失败，具备判别力。
- t0123_test_f0005：已消除。`src/app/src/test/java/com/aiou/agent/agent/station_picker_observation_test.kt:54` 追加 `hint.contains("(265,285)") && hint.contains("(790,285)")`，与生产 `src/app/src/main/java/com/aiou/agent/agent/observation_models.kt:136` 的 `@n 区域方位 (x,y)` 输出一致；删掉坐标片段该断言即红。

### Findings

#### t0123_test_f0006 - 纯文本精确同名歧义路径未被测试锁定

- 严重度：minor
- 锚点：AC-0002「纯文本目标解析在同屏命中 2 个及以上同名可交互控件时拒绝静默命中首个」
- 位置：`src/app/src/test/java/com/aiou/agent/agent/station_picker_observation_test.kt:50`（用例 `duplicate station labels require reference and expose both horizontal positions` 用 `"南 京"`）；生产 `src/app/src/main/java/com/aiou/agent/agent/observation_models.kt:200-211`
- 问题：用例传入的是带内部空格的 `"南 京"`，`foldText` 去空白后只走折叠等值分支，未覆盖无空格的纯文本 `"南京"` 精确命中分支。生产当前先算折叠候选并判歧义（`:200-202`）再走精确匹配（`:205-210`），行为正确；但若后续把歧义判定挪到精确匹配之后（「优先精确」类重构），纯文本 `"南京"` 会静默返回首个，而本用例因精确匹配失败、折叠歧义仍会 `Failed` 继续通过，AC-0002 的「纯文本」字面要求失去判别力。
- 建议：在同一 fixture 上追加 `SemanticActionResolver.resolve(AgentAction.TapElement("南京"), toolbox)` 断言 `Failed` 且候选含双 `@编号`；或直接把现有用例的查询改成精确的 `"南京"`，另留一例覆盖折叠路径。

#### t0123_test_f0007 - 删除的「仅外层容器无可编辑节点」负例未在更高层补回

- 严重度：minor
- 锚点：AC-0003「外层 `WebView` 容器内的聚焦可编辑子节点扫描」；refactor 型改动删除覆盖须在更高层补回
- 位置：`src/app/src/test/java/com/aiou/agent/input/AndroidTextSinksTest.kt:183-217`（仅正例）；被删旧用例原含 `containerOnly` → `assertNull` 的负例；生产 `src/app/src/main/java/com/aiou/agent/input/android_text_sinks.kt:276-300`、`:354`
- 问题：旧用例 `focused editable point ignores non-editable containers...` 有两条断言：容器+内部聚焦 `EditText` → 命中内部控件；仅容器（无可编辑子节点）→ `null`。新 Robolectric 用例分别验证 writer 与 inspector 的正例，但没有任何用例构造「只存在不可编辑的聚焦外层容器」，断言 `writer.available() == false` / `focusedInputCenter() == null`。若 `findFocusedEditableInputNode` 回退扫描退化为返回不可编辑容器，`editableNode()` 中 `actionList.isEmpty()` 会令 `supportsSetText` 为真，writer 可能误报可用并对 WebView 容器尝试 `ACTION_SET_TEXT`，现有测试不会红。正例已能锁住多数回退回归，故只记覆盖扩展 minor。
- 建议：复用现有 Robolectric 服务树 fixture，只挂不可编辑聚焦容器，断言 `assertFalse(writer.available())`、`assertNull(writer.focusedInputCenter())`、`assertNull(inspector.inspectTargetField())`。

### 结论

- 前轮 finding 复核：f0004、f0005 均按当前 diff 与代码核实真修，非换形式弱化；f0004 两例直接锁定 IME/粘贴「返回成功但回读不匹配继续降级」，f0005 坐标断言命中生产 `candidateDescriptions()` 输出。
- 改测方向复核：无。既有测试仅有 `AndroidTextSinksTest` 一处删除+替换（旧 `findFocusedEditablePoint` 纯快照 helper 已随实现删除，改用真实 service 树的 writer/inspector 用例），属合法重构且有说明；其余改动均为新增 `@Test`／新增断言与解释性注释（`HarnessTextInputReceiptTest.kt:227`），无删除/反转/放松断言，无「迁就实现」改测。
- 本轮新发现：2 条（均 minor，非阻断）。
- 未进表的提示：
    - `HorizontalPosition.CENTER`（「中」）标记无测试；双列场景只产生左/右，AC 只要求并列控件带方位，补三列用例属可选扩展。
    - 「无节点不可观测即停」只在首通道 `NODE_SET_TEXT` 验证（`text_input_cascade_test.kt:41`）；IME/粘贴通道返回成功但 `postField == null` 时不再继续降级的组合未单独覆盖，属可选扩展。
    - 测试策略点名的 `HarnessObservationTriageTest`/`ObservationIndexerTest` 实际覆盖落在新增 `StationPickerObservationTest`（`HarnessObservationTriageTest` 未改）；等价行为已覆盖，仅类名与策略文字不一致，不构成缺口。
    - 独立复跑：`./src/gradlew -p src :app:testDebugUnitTest --no-build-cache --rerun-tasks --max-workers=1` 得 337 例 0 失败 0 跳过（65 个 suite）；首跑曾报 `Could not write XML test results`，对受影响类单跑及串行重跑均全绿，判定本地 Gradle 结果写盘环境问题、非交付缺陷。
- 总体判断：前轮 2 条 minor 全部真修，四条 AC 打勾均有可判别测试支撑；本轮仅 2 条非阻断 minor，无 critical/important，PASS。
- 系统性 follow-up：无。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`src/app/src/test/java/com/aiou/agent/agent/station_picker_observation_test.kt:20-39` 经真实 `LocalAgentRuntime`+`ObservationDiffer`+`ObservationIndexer` 断言同包页面切换、新弹窗均升 `STRUCTURE_AND_IMAGE`、同页新增节点仍 `STRUCTURE_ONLY`，且 56 行列表 `maxNodes=4` 截断时搜索框仍在 `formattedText`、`omittedCount=53`；被验证路径为 `agent_observation_runtime.kt:56-70`、`observation_triage.kt:24`、`observation_indexer.kt:184-205`。移除 `incompleteOrTransitionedView` 或输入框优先渲染后该用例会落回 `STRUCTURE_ONLY`/丢失搜索框。
- AC-0002：TICK-VALID，re_verified。`station_picker_observation_test.kt:41-57` 断言双「南京」纯文本解析 `Failed`、hint 含 `@1`/`左`/`@2`/`右` 与双候选坐标，`@2` 精确命中右侧 `(790,285)`，紧凑视图含左/右标记；`VlmProtocolTest.kt:88-95` 断言日常提示词含 车站/搜索框/type 与 同名/@编号；生产见 `observation_models.kt:200-222`、`prompt_assembler.kt:183-187`。精确字面路径覆盖缺口见 f0006（minor，不影响本次打勾成立）。
- AC-0003：TICK-VALID，re_verified。`text_input_cascade_test.kt:10-38` 覆盖直填假成功→IME 替换且旧文本保留到替换前，`:41-68` 覆盖无节点执行一次即停且 `verified=false`/禁提交/`countsAsCommitted`，`:71-103` 覆盖 150ms 检出即返回，`:105-137` 覆盖 IME 假成功→粘贴，`:139-173` 覆盖粘贴假成功→数字盘，`:175-199` 覆盖 600ms 有界上限，`:201-225` 覆盖数字盘先清空后按键；`AndroidTextSinksTest.kt:183-249` 覆盖 WebView 容器回退读写；`KeyboardlessTextRouterTest.kt:352-406` 覆盖粘贴清空时序两例。生产见 `text_input_router.kt:199-260`、`:281-337`、`:400-516`。
- AC-0004：TICK-VALID，re_verified。`ActionGuardrailStateTest.kt:7-40` 断言陈旧未上屏仍 `BlockRecoverable`，框内出现目标文本后 `Allow`，失败 Type 后改点列表选项再点提交也 `Allow`，焦点切到空白字段时目标文本仍在任意框内亦 `Allow`；生产见 `action_guardrails.kt:124`、`:176-184`、`:334-369`。

coverage = 4 / 4

verdict: PASS

## Round 4 (2026-12-09T06:08:39+08:00)

reviewed_scope: 9503b475d941468f

本轮以当前稳定工作区为准：`git diff 42305eee7135ed9c01e46f3bfa61866195fe8f22` 的完整交付内容、`task.md` 已重新打勾的四条 AC 与 Git 状态一致。指纹 `9503b475d941468f` 经 `.repo_template/scripts/repo_task/monitoring.py` 重算，与派审 prompt 注入值相同；`git status --short` 仅两份 review 报告未跟踪（流程文件），无 reviewer 不可见的未跟踪交付物。独立复跑 `:app:testDebugUnitTest --no-build-cache --rerun-tasks --max-workers=1` 得 337 例 / 65 suite，0 失败 0 跳过。

### 前轮 finding 复核

- t0123_test_f0006：已消除。`src/app/src/test/java/com/aiou/agent/agent/station_picker_observation_test.kt:52-53` 新增无空格纯文本 `TapElement("南京")` 的解析断言，要求返回 `SemanticResolution.Failed`；生产 `semantic_actions.kt:268-283` 仅在 `TargetResolution.Ambiguous` 时返回 `Failed`（带坐标兜底也先判歧义），若把歧义判定挪到精确匹配之后导致纯文本静默命中首个，该解析会变成 `Resolved`，断言即红。折叠文本双候选 `@编号` 与方位坐标断言仍保留于 `:54-56`，未弱化。
- t0123_test_f0007：已消除核心缺口。`src/app/src/test/java/com/aiou/agent/input/AndroidTextSinksTest.kt:216-233` 在同一 Robolectric 服务树上重建「仅有不可编辑聚焦容器、无可编辑子节点」的窗口树，断言 `containerOnlyWriter.available()` 为 `false`；若 `findFocusedEditableInputNode` 退化为把不可编辑容器当成输入框，`editableNode()` 因容器 `actionList` 为空、`isEnabled` 为真会误报可用，该断言即红。writer 正例（`:209-214`）与 inspector 正例（`:240-275`）继续锁定回退扫描必须命中内部 `EditText`。

### Findings

无新增 finding。本轮改动为上述两处新增断言，未发现恒真断言、删除/反转 expect、`.skip`/`.only`、mock 被测逻辑或条件跳过弱化断言。

### 结论

- 前轮 finding 复核：f0006 / f0007 均按当前 diff 与代码核实真修，非换形式弱化；f0006 的精确字面路径断言与 f0007 的容器负例都具备改动即红的判别力。
- 改测方向复核：无。既有测试无预期改写；本轮仅向 `station_picker_observation_test.kt` 与 `AndroidTextSinksTest.kt` 新增断言，其余测试无删改。
- 本轮新发现：0 条。
- 未进表的提示：
    - `AndroidTextSinksTest.kt:216-233` 的容器负例只断言 writer 侧；`focusedInputCenter()` 返回 `null` 与 `AccessibilityNodeFieldInspector.inspectTargetField()` 返回 `null` 未单独断言。两者与 writer 共用同一 `findFocusedEditableInputNode` helper，且 inspector 正例已要求读到内部文本，残余风险低，属可选扩展。
    - f0006 的精确查询断言只校验 `Failed`，候选 `@编号`/坐标断言仍取自折叠查询路径。若后续为精确查询单独返回 `NotFound` 而非 `Ambiguous`，该断言不会红，属可选加严。
    - 独立复跑证据：`./src/gradlew -p src :app:testDebugUnitTest --no-build-cache --rerun-tasks --max-workers=1`，337 例 0 失败 0 跳过（65 个 suite）。
- 总体判断：前轮 2 条 minor 全部真修，四条 AC 打勾均有可判别测试支撑且全量单测全绿；本轮无新增 finding，无 critical/important，PASS。
- 系统性 follow-up：无。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`src/app/src/test/java/com/aiou/agent/agent/station_picker_observation_test.kt:20-39` 经真实 `LocalAgentRuntime`+`ObservationDiffer`+`ObservationIndexer` 断言同包页面切换、新弹窗均升 `STRUCTURE_AND_IMAGE`、同页新增节点仍 `STRUCTURE_ONLY`，且 56 行列表 `maxNodes=4` 截断时搜索框仍在 `formattedText`、`omittedCount=53`；被验证路径为 `agent_observation_runtime.kt:65`/`:154`、`observation_triage.kt:24`、`observation_indexer.kt:184-203`。移除 `incompleteOrTransitionedView` 或输入框优先渲染后该用例会落回 `STRUCTURE_ONLY`/丢失搜索框。
- AC-0002：TICK-VALID，re_verified。`station_picker_observation_test.kt:42-60` 断言双「南京」折叠文本与无空格纯文本解析均 `Failed`、hint 含 `@1`/`左`/`@2`/`右` 与双候选坐标，`@2` 精确命中右侧 `(790,285)`，紧凑视图含左/右标记；`VlmProtocolTest.kt:88-95` 断言日常提示词含 车站/搜索框/type 与 同名/@编号；生产见 `observation_models.kt:200-222`、`semantic_actions.kt:371`、`prompt_assembler.kt:184-186`。
- AC-0003：TICK-VALID，re_verified。`text_input_cascade_test.kt:10-38` 覆盖直填假成功→IME 替换且旧文本保留到替换前，`:41-68` 覆盖无节点执行一次即停且 `verified=false`/禁提交/`countsAsCommitted`，`:71-103` 覆盖 150ms 检出即返回，`:105-137` 覆盖 IME 假成功→粘贴，`:139-173` 覆盖粘贴假成功→数字盘，`:175-199` 覆盖 600ms 有界上限，`:201-225` 覆盖数字盘先清空后按键；`AndroidTextSinksTest.kt:183-275` 覆盖 WebView 容器回退读写与不可编辑容器负例；`KeyboardlessTextRouterTest.kt:352-406` 覆盖粘贴清空时序两例。生产见 `text_input_router.kt:199-260`、`:281-337`、`:400-516`。
- AC-0004：TICK-VALID，re_verified。`ActionGuardrailStateTest.kt:7-45` 断言陈旧未上屏仍 `BlockRecoverable`，框内出现目标文本后 `Allow`，失败 Type 后改点列表选项再点提交也 `Allow`，焦点切到空白字段时目标文本仍在任意框内亦 `Allow`；生产见 `action_guardrails.kt:124`、`:147-151`、`:181-190`、`:338-375`。

coverage = 4 / 4

verdict: PASS

## Round 5 (2026-12-09T06:32:06+08:00)

reviewed_scope: 6d315a53a18ef247

本轮为最终轮（review_limit=5）。以当前稳定工作区为准：`git diff 42305eee7135ed9c01e46f3bfa61866195fe8f22` 的完整交付内容、`task.md` 已重新打勾的四条 AC 与 Git 状态一致。指纹 `6d315a53a18ef247` 用 `review_scope_fingerprint` 重算，与派审注入值相同；`git status --short` 中未跟踪文件仅 `review_code.md` / `review_test.md` 两份过程文件，无 reviewer 不可见的未跟踪交付物。源码与测试文件自 06:09:40 后无改动，06:20:08 仅 `task.md` 恢复打勾。

### 前轮 finding 复核

- t0123_test_f0001：仍已消除。`src/app/src/test/java/com/aiou/agent/input/text_input_cascade_test.kt:99` 为精确断言 `assertEquals(readyAt, elapsed)`，`:198` 断言无节点时总预算恰好 `600L`，两端上界均未被放松。
- t0123_test_f0002：仍已消除。`src/app/src/test/java/com/aiou/agent/input/AndroidTextSinksTest.kt:240-275` 用真实 `AccessibilityNodeFieldInspector(serviceProvider)` 断言从外层容器回退读到内部 `EditText` 文本「北京」且 `focused=true`，`refreshAndReadback` 同样断言。
- t0123_test_f0003：仍已消除。`src/app/src/test/java/com/aiou/agent/input/KeyboardlessTextRouterTest.kt:352-406` 保留「菜单出现后才清空并按新坐标 `(150,270)` 点击」与「菜单缺失时 `fieldClearer` 零调用」两例；`text_input_cascade_test.kt:203-231` 保留数字盘先 `clear` 再 `tap` 的顺序断言。
- t0123_test_f0004：仍已消除。`text_input_cascade_test.kt:105-136` 的 IME 假成功→粘贴、`:139-172` 的粘贴假成功→页面数字盘，两例均以 `visits` 断言通道调用序列，未退化为「返回成功即结束」。
- t0123_test_f0005：仍已消除。`station_picker_observation_test.kt:56` 保留 `hint.contains("(265,285)") && hint.contains("(790,285)")`。
- t0123_test_f0006：仍已消除。`station_picker_observation_test.kt:52-53` 保留无空格纯文本 `TapElement("南京")` 必须 `SemanticResolution.Failed` 的判别断言。
- t0123_test_f0007：仍已消除。`AndroidTextSinksTest.kt:216-233` 保留「仅有不可编辑聚焦容器」时 `containerOnlyWriter.available()` 为 `false` 的负例。

### Findings

#### t0123_test_f0008 - 「已落地文本 + 改点带标签非提交控件」组合未锁定 reconcile 保留分支

- 严重度：minor
- 锚点：AC-0004「模型改点非提交类页面选项切换路径…发送前门禁自动解除陈旧未上屏阻断」
- 位置：`src/app/src/test/java/com/aiou/agent/agent/ActionGuardrailStateTest.kt:33-45`（用例 `unconfirmed input recovers on matching readback or a named list selection` 的 `focusShiftGuard` 段）
- 问题：该段用 `AgentAction.Tap(500,150)` 模拟「改点页面其他位置」。坐标既不落在 `ClickableTarget`（北京站 `100,400,300,500`；提交 `800,750,900,850`），也不落在任何 `EditableFieldState.bounds`（两字段 `bounds` 均为 `null`），于是 `recordTapExecuted` 走 `isPostTypeUnlabeledTap` 分支，把 `lastSubmittedTarget` 置为 `(500,150)`（`src/app/src/main/java/com/aiou/agent/agent/action_guardrails.kt:201-220`、`:235-239`）。下一次 `evaluateBeforeExecute(submit)` 中 `reconcileUncommittedTypeAttempt` 的 `switchedToNonSubmitPath = lastSubmittedTarget == null && …` 为 `false`（`:183-189`），新增的 `!typeTextLanded` 保留分支从未执行；`Allow` 实际来自 `verifyTextBeforeSend` 的 `attempt != null && typeTextLanded(snapshot, attempt)` 早退（`:337-346`）。可复现的判定：把核销条件回退为 `if (switchedToNonSubmitPath) lastTypeAttempt = null`（无条件核销），本用例仍 `Allow`、全套 337 例仍全绿，因此「目标文本已落到非焦点框 + 点选带标签的非提交控件 + 焦点移至空白框」这一入口无判别力。不判 blocking：AC-0004 声明两条放行语义（框内出现目标文本、改点非提交项）各有可判别断言——`:24-25` 的落地放行、`:27-31` 的「点北京站后提交仍 Allow」（移除核销逻辑即红）——本项属断言强度/覆盖扩展。
- 建议：把该段 Tap 改为落在带标签的非提交控件（如 `Tap(200,450)` 命中 `ClickableTarget("北京站", …)`），同时保留 `focusShifted` 的「北京 / 空框」字段组合；此时 `switchedToNonSubmitPath=true` 且 `typeTextLanded=true`，恰好只经 `!typeTextLanded` 保留分支得到 `Allow`，回退即红。

### 结论

- 前轮 finding 复核：f0001–f0007 逐条按当前 diff 与代码核实，均仍真修，无回退、无换形式弱化；本轮代码与测试自 06:09:40 未再变动。
- 改测方向复核：无。相较 Round 4，本轮交付内容无新增测试改动（仅 `task.md` 恢复打勾）；既有测试无预期改写、无删除/反转/放松断言，无「迁就实现」改测。
- 本轮新发现：1 条（minor，非阻断）。
- 未进表的提示：
    - 门禁状态：`.repo_template/scripts/task.py review-status` 当前仍报 `overall=FAIL / ac_review=void`，来源是 `review_code.md` 最后一轮（Round 4）按当时 `task.md` 未打勾判的四条 `TICK-VOID`。test 轴本轮证据完整、可 PASS；若两轴门禁要求同时有效，code 轴须以当前打勾状态重新确认，与本报告无关。
    - 可选覆盖扩展（均非阻断）：`AccessibilityNodeFieldInspector.clearFocusedField()` 的真实子树清空无单独 Robolectric 用例；「上级通道失配降级后核验匹配即放行 `submit=true`」无单独用例；`HorizontalPosition.CENTER`（中）无三列用例。
    - 测试策略点名的 `HarnessObservationTriageTest` / `ObservationIndexerTest` 实际覆盖落在新增 `StationPickerObservationTest`，等价行为已覆盖，仅类名与策略文字不同。
    - 独立复跑：目标 7 套测试 55 例 0 失败（`ActionGuardrailStateTest` 3、`HarnessTextInputReceiptTest` 2、`StationPickerObservationTest` 3、`VlmProtocolTest` 15、`AndroidTextSinksTest` 10、`KeyboardlessTextRouterTest` 15、`TextInputCascadeTest` 7）；全量 `:app:testDebugUnitTest --no-build-cache --rerun-tasks --max-workers=1` 337 例 / 65 suite、0 失败 0 跳过。首跑出现 10 个 XML 零字节写盘失败（Ble/UI 等与本 task 无关的 suite），清理 `test-results/testDebugUnitTest` 后串行重跑全绿，判定为本地 Gradle 结果写盘问题、非交付缺陷。
- 总体判断：四条 AC 打勾均有真实、可判别（改动即红）的测试支撑，全量单测全绿；仅 1 条非阻断 minor，无 critical / important，PASS。
- 系统性 follow-up：无。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`src/app/src/test/java/com/aiou/agent/agent/station_picker_observation_test.kt:20-39` 经真实 `LocalAgentRuntime` + `ObservationDiffer` + `ObservationIndexer` 断言同包页面切换、新弹窗均升 `STRUCTURE_AND_IMAGE`、同页新增节点仍 `STRUCTURE_ONLY`，且 56 行列表 `maxNodes=4` 截断时搜索框仍在 `formattedText`、`omittedCount=53`；生产见 `agent_observation_runtime.kt:65`、`:154`、`observation_triage.kt:24`、`observation_indexer.kt`。移除 `incompleteOrTransitionedView` 或输入框优先渲染即红。
- AC-0002：TICK-VALID，re_verified。`station_picker_observation_test.kt:42-60` 断言双「南京」折叠文本与无空格纯文本解析均 `Failed`、hint 含 `@1`/`左`/`@2`/`右` 与双候选坐标 `(265,285)`/`(790,285)`，`@2` 精确命中右侧 `(790,285)`，紧凑视图含左/右标记；`VlmProtocolTest.kt:88-96` 断言日常提示词含 车站/搜索框/type 与 同名/@编号；生产见 `observation_models.kt:11-20,129-138,197-211`、`semantic_actions.kt`、`prompt_assembler.kt:183-187`。
- AC-0003：TICK-VALID，re_verified。`text_input_cascade_test.kt:10-38` 直填假成功→IME 替换且旧文本保留到替换前，`:41-68` 无节点执行一次即停且 `verified=false`/禁提交/`countsAsCommitted`，`:71-102` 150ms 检出即返回，`:105-136` IME 假成功→粘贴，`:139-172` 粘贴假成功→数字盘，`:175-200` 600ms 有界上限，`:203-231` 数字盘先清空后按键；`AndroidTextSinksTest.kt:183-275` 覆盖 WebView 容器回退读写与不可编辑容器负例；`KeyboardlessTextRouterTest.kt:352-406` 覆盖粘贴清空时序两例；`HarnessTextInputReceiptTest.kt:30-44` 覆盖清空失败时回执不虚报。生产见 `text_input_router.kt`、`android_text_sinks.kt`、`ime_commit_and_readback.kt`。
- AC-0004：TICK-VALID，re_verified。`ActionGuardrailStateTest.kt:7-46` 断言陈旧未上屏仍 `BlockRecoverable`、框内出现目标文本后 `Allow`、失败 Type 后改点带标签列表项再点提交 `Allow`；生产见 `action_guardrails.kt:147-151`、`:181-190`、`:337-346`。组合入口的断言强度缺口见 f0008（minor，不影响打勾成立）。

coverage = 4 / 4

verdict: PASS
