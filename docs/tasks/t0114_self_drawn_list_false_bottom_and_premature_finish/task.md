# Task spec

## 背景

- 现象：魅族 20 真机执行「找蜜雪冰城最便宜的商品」时，App 进入美团搜索结果页（`com.sankuai.meituan/.search.result.SearchResultActivity`）并切换到「团购」Tab 后，仅在 `13:28:41.127` 下发过 1 次短滑 `swipe(up, short)`（归一化 `500,720 -> 500,360`），未继续向下滑动浏览后续商品，紧接着就在 `13:28:52.019` 触发 TTS 播报结束，仅从首屏可见商品中汇报最低价（而页面下方仍有大量其他商品）。

- 影响：所有含“顶部原生栏/吸顶筛选栏 + 主体自绘/无标签卡片列表”的混合页面（如美团搜索/团购/外卖卡片、瀑布流、定制画布列表等）在任意方向（`up/down/left/right`）滑动浏览与点按展开时均受波及——不仅导致翻页在首次滑动后立即被误判到底并拉黑同向滑动，还让极值检索/跨屏比价任务（找最便宜/最低价/全部列表项）在首屏直接 `finish(success)` 早停；同理亦影响同页面上针对自绘区域 `Tap`/`LongPress` 后的变化判定与终态复核。

- 根因：属于产品逻辑与提示/校验机制缺陷（非硬件或系统配置问题），由以下 4 项已确认机制叠加导致：

    1. **自绘混合列表在无障碍树中仅剩顶部静态控件，导致 `ObservationDiffer` 误判“未变化/疑似到底”（主位点）**：真机抓包当前美团 `SearchResultActivity` UI 树共 130 个节点，`RecyclerView(id=h85)` 内的商品卡片全部为无 `text`、无 `content-desc`、无 `resource-id` 的自绘 `ViewGroup`（`unlabeledInteractiveCount=51`）。[`AccessibilityUiObserver.extractObservedNode`](src/app/src/main/java/com/aiou/agent/service/accessibility_ui_observer.kt#L286-L296) 过滤全部无标识节点，[`ObservationIndexer.buildIndexedObservation`](src/app/src/main/java/com/aiou/agent/service/observation_indexer.kt#L45-L161) 最终仅保留顶栏与吸顶筛选栏（`姜家园`、`综合排序` 等，因 `cy=162..166 >= TOP_ZONE_MAX_Y(140)` 被划入 `ScreenZone.CONTENT`），同时虽已算出 `imageOrCanvasHeavy=true`，却未保留 `scrollable` 容器标识或未标注区域占比。而 [`ObservationDiffer.compute`](src/app/src/main/java/com/aiou/agent/agent/honest_receipt_diff.kt#L60-L185) 仅在 `before.elements.isEmpty() && after.elements.isEmpty()` 时才启用视觉摘要分支 `EMPTY_TREE_VISUAL_FALLBACK`，完全忽略 `imageOrCanvasHeavy`；只要吸顶栏存在静态节点，`didContentZoneAdvance` 恒返回 `false`，于是即便滑后截图哈希 `digestChanged == true`，仍误报 `NO_STRUCTURAL_CHANGE` 与 `swipeBoundarySuspected=true`（「列表内容未变化，疑似已到底部或未命中可滚动区域」）。
    2. **`AvoidGuard` 对 `swipe` 单次 `NO_CHANGE` 即全局拉黑该方向，彻底阻断继续滑动**：[`StepOutcomeClassifier.classify`](src/app/src/main/java/com/aiou/agent/agent/anti_repeat_guard.kt#L33-L35) 因 `swipeBoundarySuspected=true` 判为 `StepOutcomeTier.NO_CHANGE`；[`AvoidGuard.recordStepOutcome`](src/app/src/main/java/com/aiou/agent/agent/anti_repeat_guard.kt#L154-L166) 对非 `type` 动作只要出现 1 次 `NO_CHANGE` 就将 `"swipe:up"`（键仅含方向与容器，不含幅度或坐标）立即写入同包黑名单并在 [`evaluateBeforeExecute`](src/app/src/main/java/com/aiou/agent/agent/anti_repeat_guard.kt#L96-L122) 硬拦截后续同向滑动，同时 [`VlmRequestBuilder.build`](src/app/src/main/java/com/aiou/agent/agent/vlm_protocol.kt#L194-L216) 向下一轮注入「画面未变化」「疑似已到底部」和「禁止重复 swipe(up)」，配合系统提示词「收到『疑似已到底部』回执时停止同向继续盲滑」，直接把模型逼停在首次 36% 屏高的短滑之后。
    3. **同类对称位点——`FinishConsistencyVerifier` 的视觉稀疏阈值硬编码及对极值检索/疑似到底直接放行**：[`FinishConsistencyVerifier.verify`](src/app/src/main/java/com/aiou/agent/agent/finish_verifier.kt#L31,L80-L94) 中 `sparseVisualProgressed` 硬编码为 `currentIndexed.elements.size <= 2`，同样未检查 `imageOrCanvasHeavy`（美团吸顶混合页 `elements` 有 16–24 项，导致失效）；且第 86–87 行 `!lastStepSwipeBoundary && !isReadOnlyGoal(goal)` 对疑似到底与「比价/对比/查询」类目标直接豁免不拦，且完全没有校验“找最便宜/最低价/全部”任务是否尝试价格排序或翻页到真实底部，直接放行 `finish(success)`。
    4. **同类对称位点——非 `swipe` 交互与无障碍辅助路径受同一结构盲区影响，及提示词缺少极值遍历约束**：在同款自绘混合页上执行 `Tap`/`LongPress` 展开自绘卡片或切换视图时，[`ObservationDiffer.compute`](src/app/src/main/java/com/aiou/agent/agent/honest_receipt_diff.kt#L126-L144) 同样把 `digestChanged=true` 误判为 `NO_STRUCTURAL_CHANGE` 并触发 `AvoidGuard` 拉黑该坐标区域；[`AccessibilityUiObserver.readFullScreenText`](src/app/src/main/java/com/aiou/agent/service/accessibility_ui_observer.kt#L190-L212)（`read_screen`）在自绘页只返回顶栏文本且不提示“主体自绘无文本”，还会令下轮 `ObservationTriage` 退化为 `STATUS_ONLY` 丢图。另 [`PromptAssembler.assembleSystemPrompt`](src/app/src/main/java/com/aiou/agent/agent/prompt_assembler.kt#L43,L82,L181) 未约束极值/汇总任务优先筛选价格排序或确认真实到底后再 `finish`。待确认的次级协同点（需修时顺带核查）：[`LocalAgentRuntime.acquireStepFrame`](src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt#L112-L120) 依赖仅基于 `elements` 的 [`AccessibilityUiObserver.contentSignature`](src/app/src/main/java/com/aiou/agent/service/accessibility_ui_observer.kt#L183-L187) 判断帧缓存复用，在自绘列表异步加载或 `Wait`/惯性滚动后可能复用旧帧。

- 测试缺口：既有测试均漏过“顶栏/吸顶栏有原生控件 + 主体为自绘无标签卡片（`imageOrCanvasHeavy=true`）”的混合页场景。[`HarnessSemanticActionsTest`](src/app/src/test/java/com/aiou/agent/agent/HarnessSemanticActionsTest.kt#L277-L456) 仅测试了全标签原生列表与零节点纯画布页（`elements=emptyList()`）；[`HarnessAntiRepeatAndFinishTest`](src/app/src/test/java/com/aiou/agent/agent/HarnessAntiRepeatAndFinishTest.kt#L110-L328) 仅测试了 `PROGRESSED` 滑动豁免与表单输入/校验报错抢答，未覆盖 `swipe` 触发误判 `NO_CHANGE` 后被单次封杀，也未覆盖极值检索未触底抢答 `finish(success)`。后续需在以下两层补测：

    1. **单元/组件层（`HarnessSemanticActionsTest`、`HarnessAntiRepeatAndFinishTest`、`HarnessObservationTriageTest`）**：构造带顶栏/吸顶筛选栏与多张无标签自绘卡片的混合页（`imageOrCanvasHeavy=true`），断言（a）`swipe(up/down/left/right)` 或 `Tap` 引起真实视觉变化时 `ObservationDiffer` 不误判 `NO_STRUCTURAL_CHANGE` / `swipeBoundarySuspected=true`；（b）仅真到底且无实质画面推进时才报到底，且 `AvoidGuard` 不应因单次疑似无变化封死全部同向/换幅滑动；（c）`FinishConsistencyVerifier` 对 `imageOrCanvasHeavy` 页面正确识别 `sparseVisualProgressed`，且极值/列表穷举目标未排序或未确认为真实底部时拦截首屏 `finish(success)`，提示词包含价格排序与到底遍历指引。
    2. **端到端 `LocalAgentRuntime` 循环层**：模拟 3 页以上自绘商品列表（固定吸顶筛选栏 + 逐页递增截屏摘要直至第 4 步到达真实底部帧摘要不变），驱动 `LocalAgentRuntime.run("找蜜雪冰城最便宜的商品")`，断言允许连续多轮下翻遍历而非第 1 次滑动后即 `stopped_stuck` 或首屏 `finished`。

- 线索：`.scratch/ReproMeituanScrollBug.java`（依赖 `.scratch/repro_stubs/`）已直接驱动生产编译类 `ObservationIndexer`、`ObservationDiffer`、`LocalAgentRuntime`、`AvoidGuard`、`FinishConsistencyVerifier` 复现两类失败结果：连续尝试下翻在第 2–4 步被 `AvoidGuard` 拦截并以 `status=stopped_stuck, stepsExecuted=1, blockedReason=swipe(up)` 退出；模型若顺从回执停滑则 `status=finished, stepsExecuted=1` 直接以首屏商品早停结案。实机现场来自 2026-12-08 13:27–13:29 魅族 20 `logcat` 与美团 `SearchResultActivity` UI dump。

## 契约区

### 范围

- **自绘/图像重绘混合页的观察索引与视觉区域差量判定**：
    - 在 `ObservationIndexer` / `IndexedObservation` 中保留有效的 `scrollable` 容器标识（包括无文本的可滚动容器如 `RecyclerView`/`ListView`/`ScrollView`），并在 `AccessibilityUiObserver.readFullScreenText`（`read_screen`）命中 `imageOrCanvasHeavy` 时显式附带自绘区未覆盖提示；当 `read_screen` 在自绘重绘页执行后，下一步观察分诊（`ObservationTriage` / `LocalAgentRuntime`）保留截图，不降级为无图 `STATUS_ONLY`；
    - 在 `ScreenshotScalePolicy` / `CaptureShotResult` / `AgentFrame` 中为端侧截屏生成轻量的内容主区（避开顶部状态栏/标题栏与底部导航栏）灰度网格采样 `contentSample`，并由 `ObservationDiffer.compute` 在 `imageOrCanvasHeavy` 或双侧结构为空的页面上结合内容区视觉差量区分「顶栏/滚动条微变」与「实质视觉内容推进（`VISUAL_CONTENT_CHANGED`）」，仅当结构与视觉内容均未推进时才判定 `NO_STRUCTURAL_CHANGE` / `swipeBoundarySuspected = true`。
- **防重复黑名单对 `swipe` 与自绘页点击的精准控流**：
    - `StepOutcomeClassifier` 将 `VISUAL_CONTENT_CHANGED` 归类为 `StepOutcomeTier.PROGRESSED`（排除误跳广告/加载中页面），避免自绘列表连续滑动触发 `StepMemoryLedger` 空转告警或 `AvoidGuard` 误封；
    - `AvoidGuard` 将滑动签名键细化为 `direction + magnitude + scope`，且对 `swipe` 不再因单次 `NO_CHANGE` 即全局拉黑整个同向滑动，需达到连续/窗口多次无推进阈值后才实施硬拦截并引导切换幅度或容器。
- **极值/全量检索任务提示词与终态复核闭环**：
    - `PromptAssembler` 补充极值与全量列表检索规范（如「最便宜 / 最低价 / 全部」）：优先查找并切换价格排序筛选控件，或通过 `notes` 逐屏摘录并持续滑动直至确认到达真实底部后再汇总 `finish(success)`；
    - `FinishConsistencyVerifier` 将 `sparseVisualProgressed` 扩展至 `imageOrCanvasHeavy` 页面，并对开放式极值/全量列表检索（未切换价格排序且未滑动探测可滚动列表，或刚在上一轮滑动中滑出新内容尚未确认到底时）拦截过早 `finish(success)`，反馈明确补滑或排序指引；同时核对 `LocalAgentRuntime.acquireStepFrame` 在 `imageOrCanvasHeavy` 页面执行 `Wait` / `Swipe` 后的帧缓存失效逻辑。

### 非范围

- 不申请无障碍 `canPerformGestures` 手势权限，不改变 ESP32 外设硬件滑屏与纯鼠标协议。
- 不针对美团或特定第三方 App 编写硬编码包名规则卡或私有适配补丁（遵循 `t0105` 暂搁原则，全部基于通用自绘/混合页机制解决）。
- 不修改 Mac 画面推流（`screen_receiver.py`）与 `testapp` 调试广播协议。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [x] AC-0001：在包含顶栏/吸顶筛选栏等静态原生控件且主体为无标签自绘卡片（`imageOrCanvasHeavy = true`）的混合页面上，当 `swipe`（覆盖 `up/down/left/right`）或自绘区点按导致内容主区画面发生实质变化时，`ObservationDiffer` 判定为有效视觉推进（`effectiveChanged = true`、`swipeBoundarySuspected = false`），`StepOutcomeClassifier` 判定为 `PROGRESSED` 且不报「疑似已到底部」；当仅顶栏/滚动条微变或滑至真实底部且内容主区未实质推进时，准确判定 `NO_STRUCTURAL_CHANGE`（`swipe` 标记 `swipeBoundarySuspected = true`）。
- [x] AC-0002：在 `ObservationIndexer` / `AccessibilityUiObserver` 中保留有效 `scrollable` 容器标识并在自绘重绘页执行 `read_screen` 时显式提示主体无文本且下一轮不丢失截图；`AvoidGuard` 区分滑动方向、幅度与容器作用域，单次滑动无变化不直接封死后续同向或换幅滑动，仅在连续无推进达到滑动阈值后才触发硬拦截并给出切换指引。
- [x] AC-0003：`PromptAssembler` 包含极值/全量检索优先排序或滑至真底再结案的操作规范；`FinishConsistencyVerifier` 对 `imageOrCanvasHeavy` 混合页正确适用视觉推进放行，并在开放式极值/全量检索任务尚未排序且未对可滚动列表滑动探测或刚滑出新内容尚未确认到底时拦截首屏/中途 `finish(success)`，真实滑至底部、切换排序或零操作纯问答正常放行。
- [x] AC-0004：端侧 `LocalAgentRuntime` 驱动多页自绘商品列表（固定顶栏/吸顶筛选栏 + 多页连续变化的自绘内容摘要直至真实底部）执行「找蜜雪冰城最便宜的商品」时，可连续下翻遍历多页直至真实触底后汇总结案，不再在第 1 次滑动后误停为 `stopped_stuck` 或首屏早停。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

全部 AC 可自动测试。

## 上下文区

- 关联 spec：docs/specs/standalone_voice_assistant.md
- 来源：docs/tasks/t0114_self_drawn_list_false_bottom_and_premature_finish/task.md（2026-12-08 魅族 20 美团实测与 `.scratch/ReproMeituanScrollBug.java` 复现）

### 有意不测

- 不在自动化单测/回归中直连美团等真实第三方线上应用执行点击或滑动（遵循 `AGENTS.md` 与 `docs/blueprint/testing.md` 自动化围栏边界，统一在离线 JVM/Robolectric 构造混合自绘 `ObservedWindow` 与多帧图像样本测试，以及 `com.aiou.testapp` 真机基线验证）。

### 测试策略

- `ScreenshotScalePolicy` 与 `VisualDelta` 单测：构造真实缩图/灰度网格样本，验证仅顶部状态栏/滚动条微变时内容区变化率低于阈值不误判推进，主体内容发生位移/换页时准确判定内容区实质推进。
- `HarnessObservationTriageTest`、`HarnessSemanticActionsTest` 与 `HarnessAntiRepeatAndFinishTest`：覆盖保留 `scrollable` 容器节点、自绘页 `read_screen` 不丢图提示、混合自绘页四方向 `swipe` 与 `Tap` 的 `ObservationDiffer` 判定、`AvoidGuard` 单次滑动 `NO_CHANGE` 豁免与连败拦截、`PromptAssembler` 极值指引及 `FinishConsistencyVerifier` 对开放式极值任务的未滑动/未到底拦截与真到底/排序/纯问答放行。
- `LocalAgentRuntime` 多页端到端闭环单测：模拟固定吸顶筛选栏 + 3 页递进画面 + 第 4 步到达真实底部（像素与结构均静止），验证持续翻页采集 `notes` 并在到达底部后以完整最低价 `STATUS_FINISHED` 正常结束。
- 全量门禁：按 `docs/blueprint/testing.md` 运行 `test_cmd` 与真机连通时的 `blackbox_verify`。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

无

### 风险与回退

- 风险：内容区灰度差量阈值若设置过低，列表页内部动态轮播广告/视频缩略图自动播放可能导致真到底后仍被误判为「画面有推进」从而多滑一两次；极值关键词拦截若范围过宽，可能误拦固定对比几家（如「比价三家店」）或已完成点击筛选的 `finish(success)`。
- 回退：视觉内容网格采样严格裁剪在内容中部（排除顶栏与滚动条边缘）并采用变化格点比例（需多块区域同步变化才算滚动推进），即使遇局部动画也不误判；`AvoidGuard` 仍保留滑动连败硬拦截阈值与 `StepMemoryLedger` 独立停滞保护防止无限空滑；`FinishConsistencyVerifier` 仅对开放式极值/全量检索词生效且放行已切排序、已确认到达底部、无滚动容器或显式 `partial`/`blocked`。

### 依赖与约束

- 无前置未合入 `todo`/`active` 依赖（`depends_on` 与 `conflicts_with` 均为空）。
- 严格遵守 `AGENTS.md` 红线：不申请无障碍 `canPerformGestures`，不启用实体键盘描述符，不引入特定第三方 App 专属硬编码逻辑。

### Finalization 时更新的 blueprint

- `docs/blueprint/architecture.md`：同步端侧自绘混合页内容区视觉差量判定、滑动防误封与极值列表遍历终态复核行为。
- `docs/blueprint/testing.md`：在端侧 Agent JVM 单测说明中补充自绘混合列表滑动差量与极值任务未触底防早停覆盖说明。
