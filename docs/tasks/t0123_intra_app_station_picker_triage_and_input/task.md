# Task spec

## 背景

- 现象：魅族 20 实测铁路 12306（`com.MobileTicket`）购买「南京到北京」车票时，Agent 经过近 30 步反复试错才成功。前期总是点错出发/到达车站（第 27~28 步首页出发站与到达站均显示「南京」），随后未能通过选站页（`H5Activity`）顶部搜索框直接打字输入「北京」，第 30 步甚至在 12306 首页继续下滑到「铁路商城 / 温馨服务」并进入 `ASKING`/`SPEAKING` 态；在另一轮「两天后上午最便宜二等座」实测中，第 26 步因 `NODE_SET_TEXT` 返回 `true` 但未实际写入（回读框内为空 `「」`）且提前清空原内容、未继续向后续通道降级、门禁残留 `lastTypeAttempt(committed=false)` 而以「决策无效中止」（`STATUS_BLOCKED_DECISION`）死锁失败（合并自 `t0124`）。
- 影响：所有存在同包多页跳转（含 WebView/H5 选站/选城页）、同屏多处同名可交互控件（出发/到达、多行同名按钮）、密集长列表截断或自定义/WebView 输入框的第三方日常应用（如 12306、飞猪、高德、美团、淘宝等）均受影响，表现为失明盲操、点错同名入口、文本输入假绿或静默丢弃后无法降级并触发门禁死锁。
- 根因：属于端侧观察分层、同名目标消歧、提示词引导、WebView 输入三态回读级联与发送前防呆门禁的复合产品缺陷（合并 `t0123` 与 `t0124`）：
    1. **同包跨页与截断强制降级为无截图 `STRUCTURE_ONLY`**：包名首次访问后，同包内 `MainActivity` ↔ `H5Activity` 切换或弹窗出现时 `enteredNewPackage == false`，即便 `ObservationDiffer` 已检出 `APP_OR_PAGE_SWITCH` / `NEW_OVERLAY_OR_DIALOG` 或 `ObservationIndexer` 发生 `omittedCount > 0` 截断，仍未传给 `ObservationTriage.selectTier` 升级带图观察。
    2. **同名可交互控件纯文本解析歧义与缺少横向方位语义**：同屏左右并列两个「南京」时，纯文本查询 `"南京"` 经 `firstOrNull` 恒定命中左侧首个控件；且 `PromptAssembler` 缺少「车站/城市/地址等长选项页优先搜索框 `type` 直输」与「同屏同名控件强制传 `@编号`」的显式约束。
    3. **WebView/伪输入框聚焦不足及多级输入路由缺少三态写后回读驱动降级**：`AccessibilityNodeTextWriter.editableNode()` 缺少 `EditText` 类名判定与外层 `WebView` 子树回退扫描；`ensureTargetFocused` 点击触发框后未短轮询等待延迟挂载的真实可编辑节点；`TextInputRouter.executeRouteCascade` 仅看通道布尔返回值即提前返回，未按每级写后回读驱动降级（而若简单把 `postField == null` 当成 `verified = false` 继续降级又会对不暴露节点的自绘框重复灌入多遍文本）；且 `clearFirst` 在不可靠通道前提前调用 `ACTION_SET_TEXT("")` 破坏原文本。
    4. **发送前门禁残留陈旧 `lastTypeAttempt` 触发死锁**：`ActionGuardrailState` 在失败 `Type` 之后即便输入框已通过其他交互获得有效文本、或模型已放弃打字改点列表选项等非提交控件时，仍不核销陈旧 `lastTypeAttempt(committed=false)`，最终累计拦截触发 `STATUS_BLOCKED_DECISION`。
- 测试缺口：`HarnessObservationTriageTest`、`AndroidTextSinksTest`、`HarnessTextInputReceiptTest`、`KeyboardlessTextRouterTest`、`ActionGuardrailStateTest` 与 `VlmProtocolTest` 尚未覆盖同包跨页/截断带图升级、纯文本同名控件拒盲点消歧、WebView 子树聚焦回退、三态回读驱动多级降级（区分可读不匹配继续降级 vs 无节点不可观测防重输禁盲交）以及失败打字后改点列表项解锁门禁。
- 线索：最小复现 `.scratch/Repro12306StationBug.java`、`.scratch/ReproTextCascadeAndGuardrailBug.java` 及魅族 20 抓屏 `.scratch/meizu_now.png`~`meizu_now5.png`；已合并 `t0124`。

## 契约区

### 范围

- **同包跨页/弹窗/截断升级带图观察与输入框优先保留**：
    - 将 `ObservationDiffer` 检出的页面切换（`APP_OR_PAGE_SWITCH`）、新弹窗/抽屉（`NEW_OVERLAY_OR_DIALOG`）及 `ObservationIndexer` 截断标志（`omittedCount > 0`）接入 `ObservationTriage.selectTier`，满足任一条件即升级为 `STRUCTURE_AND_IMAGE` 附带截图；仅同页微调且控件树完整未截断时走 `STRUCTURE_ONLY`。
    - `ObservationIndexer` 在节点/字节预算截断时优先保留可编辑输入框与搜索框节点，避免顶部搜索框被长列表项挤出索引。
- **同名控件防盲点消歧、横向方位标记与长列表搜输提示词约束**：
    - 在紧凑观察行中为同行多列并列控件补充横向方位语义（左/中/右）。
    - `ElementTargetResolver` 在纯文本/折叠文本匹配命中 2 个及以上同名可交互控件时，拒绝静默点击首个，返回列出全部同名候选 `@编号`、区域与方位坐标的类型化消歧错误。
    - `PromptAssembler` 日常模式系统提示词补充硬约束：遇到车站/城市/机场/地址等长选项选择页优先点击搜索框并用 `type` 直接输入筛选，同屏出现多个同名控件时必须传 `@编号` 严禁传纯文本。
- **WebView 聚焦对齐与三态写后回读驱动的多级输入级联（合并 `t0124`）**：
    - 对齐 `AccessibilityNodeTextWriter.editableNode()` 与 `AccessibilityNodeFieldInspector`（补齐 `EditText` 类名判定及 `findFocus(FOCUS_INPUT)` 返回外层 `WebView` 容器时的活动窗口可编辑子节点回退扫描）；`ensureTargetFocused` 点击目标后做有界短轮询，等待跳转新页或延迟挂载的真实可编辑节点就绪。
    - 将写后回读设计为**三态**（`核验匹配` / `可读但不匹配` / `无节点不可观测`）并内聚到多级输入路由级联循环中：
        1. **核验匹配**：当前通道确认上屏并立即结束级联，允许执行 `submit=true`；
        2. **可读但不匹配**（如上级 API 返回 `true` 但节点回读仍为空或未包含目标文本）：自动继续向下一级通道（`NODE_SET_TEXT → IME_COMMIT_TEXT → MOUSE_PASTE_MENU → PAGE_KEYPAD_TAP → SOFT_KEYBOARD_TAP`）降级重试，直至某级核验匹配或全部耗尽；
        3. **无节点不可观测**（`postField == null`，如纯自绘/未暴露无障碍编辑节点的画布框）：在首个无错执行完毕的通道立即停止继续降级（防止同一文本被后续粘贴/软键盘重复输入多次），但回执显式置为 `verified = false`、写明无节点未核验诊断，并阻止 `submit=true` 自动盲提交。
    - 调整 `clearFirst` 清空策略：不在级联前盲发 `ACTION_SET_TEXT("")` 提前破坏原框内容，而是随各通道自身覆盖/清空能力协同处理，确保上级静默失败时不丢失替换语义且不致锁死空框。
- **发送前防呆门禁解锁（合并 `t0124`）**：
    - `ActionGuardrailState` 在核验提交/搜索动作前，若最新窗口观察显示目标可编辑框内已具有有效非空文本，或模型在失败 `Type` 后已执行点选列表选项等非提交路径切换动作，自动核销陈旧的未上屏 `lastTypeAttempt`，不再误拦死锁为 `STATUS_BLOCKED_DECISION`。

### 非范围

- 不申请无障碍手势权限，不启用外设实体键盘描述符（全程维持免实体键盘纯指针边界）。
- 不内置特定第三方 App（如 `com.MobileTicket`）包名硬编码特判，所有策略均为跨应用通用机制。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [ ] AC-0001：同包内发生页面切换、弹出新弹窗/抽屉或观察索引发生节点/字节截断时，观察分层自动升级为带图模式（仅同页微调且控件树完整无截断时使用纯结构无图模式）；发生截断时可编辑输入框与搜索框优先保留在索引视图内。
- [ ] AC-0002：同行并列控件在观察视图中附带左/中/右横向方位标记；纯文本目标解析在同屏命中 2 个及以上同名可交互控件时拒绝静默命中首个，返回包含全部同名候选 `@编号` 与方位坐标的类型化错误供消歧；日常模式系统提示词包含长选项页优先搜索框打字筛选及同名控件强制使用 `@编号` 的明确指引。
- [ ] AC-0003：文本输入聚焦与节点写入支持外层 `WebView` 容器内的聚焦可编辑子节点扫描及点击后延迟挂载短轮询；多级输入级联按三态回读驱动——节点可读且不匹配时自动继续向下级通道降级直至上屏确认，无节点不可观测时在当前无错通道停止级联避免重复输入但返回 `verified = false` 并跳过自动提交，`clear_first` 在上级通道静默失效时不提前破坏原内容且回退通道正确替换旧值。
- [ ] AC-0004：当某次 `Type` 未确认上屏后，若后续观察到输入框已实际具有非空目标文本，或模型改点非提交类页面选项切换路径，发送前门禁自动解除陈旧未上屏阻断，后续点击「搜索/确认/提交」正常放行，不再死锁触发 `STATUS_BLOCKED_DECISION`。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

全部 AC 可自动测试

## 上下文区

- 关联 spec：docs/specs/standalone_voice_assistant.md
- 来源：2026-12-08 魅族 20 12306 实测缺陷分析，合并 `t0123` 与 `t0124`

### 有意不测

- 不在自动化测试中直接驱动线上真实 12306 生产客户端下单（遵循防风控围栏，使用等价双同名站点首页 + 56 项截断 WebView 选站页 + 静默丢弃输入框替身在 JVM/Robolectric 层完整闭环复现与验证）。

### 测试策略

- **观察分诊与同名消歧单测（`HarnessObservationTriageTest`、`ObservationIndexerTest`、`VlmProtocolTest`）**：验证同包 `APP_OR_PAGE_SWITCH` / `NEW_OVERLAY_OR_DIALOG` / `omittedCount > 0` 触发 `STRUCTURE_AND_IMAGE`，截断优先保留编辑框，同行并列双「南京」输出左/右标记且纯文本 `"南京"` 返回含双候选 `@编号` 的消歧错误，`@编号` 直点精确命中右侧到达站，日常提示词含长列表搜输与同名 `@编号` 规则。
- **三态回读级联与 WebView 聚焦单测（`AndroidTextSinksTest`、`HarnessTextInputReceiptTest`、`KeyboardlessTextRouterTest`）**：新增（不静默篡改旧测试预期，失效旧测试显式说明并替换）外层 `WebView` 聚焦子节点回退、点击伪搜索框延迟挂载等待、`NODE_SET_TEXT`/`IME_COMMIT_TEXT`/`MOUSE_PASTE_MENU` 返回成功但节点文本未匹配时逐级降级成功上屏、`postField == null` 不可观测时执行一次即停（不重复粘贴/敲键）且 `verified = false` 禁盲交、`clearFirst` 回退一致性测试。
- **门禁防死锁与端侧闭环单测（`ActionGuardrailStateTest`、`SuperappGuardrailsTest`）**：验证失败 `Type` 后改点列表车站项再点「搜索/查询」或框内随后已有文本时正常放行不死锁。
- **全量门禁**：执行 `docs/blueprint/testing.md` 的 `test_cmd`。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

- 无

### 风险与回退

- 风险：同包截断升级带图可能略微增加长列表页带图请求比例；点击触发框后的短轮询若等待过久可能拉长单步输入耗时。
- 回退：短轮询严格限制有界低延迟窗口（例如总上限 `<= 600ms`，一旦检出可编辑节点或急停立即提前返回）；仅在真实发生跨页/弹窗/截断时才升级带图，常规无截断同页操作仍保持纯结构快路径。

### 依赖与约束

- 依赖 `t0115`（在 `LocalAgentRuntime` 职责拆分完成后实施观察分诊与门禁改动，避免核心运行时合并冲突）。
- 遵守 TDD 铁律：`HarnessTextInputReceiptTest` 中原有假设「`NODE_SET_TEXT` 静默丢弃后不降级」的失效旧断言须按规范显式移除并写明理由，新增覆盖三态回读降级新契约的测试。

### Finalization 时更新的 blueprint

- `docs/blueprint/architecture.md`：更新三级观察分诊触发条件、同名控件消歧与横向方位标记、免键盘输入三态回读驱动级联规则及发送前门禁核销语义。
- `docs/specs/standalone_voice_assistant.md`：更新免实体键盘四级输入与语义化动作消歧说明，并在 front matter `tasks` 中登记 `t0123`。
