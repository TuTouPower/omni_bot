# Task review t0140（reviewer_focus: 测试）

- task：`t0140_risk_handoff_overblock_and_selfapp_color`
- spec：`docs/tasks/t0140_risk_handoff_overblock_and_selfapp_color/task.md`
- diff_anchor：`cbd4164ea81d5974fe8e63d5b345d5f73676aa34`
- target：`git diff cbd4164ea81d5974fe8e63d5b345d5f73676aa34`
- round：1
- reviewed_at：2026-12-09T21:02:51+08:00

reviewed_scope: c1483011b9eee4ef

## Findings

### t0140_test_f0001 - SELF_APP 胶囊边框/圆点与会话条前景色无渲染断言，单独回退至 CONFIRM 色不会变红

- 严重度：minor
- 锚点：AC-0003（卡片状态色、胶囊标题色、会话条背景色三处核心断言已成立，故不阻断）
- 位置：`src/app/src/test/java/com/aiou/agent/ui/RiskHandoffChatCardUiTest.kt:197-209`、`src/app/src/test/java/com/aiou/agent/ui/RiskHandoffChatCardUiTest.kt:242-263`
- 问题：胶囊边框、圆点、标题是三个独立 `when` 分支（`src/app/src/main/java/com/aiou/agent/service/edge_capsule_overlay.kt:91-94`、`src/app/src/main/java/com/aiou/agent/service/edge_capsule_overlay.kt:129-132`、`src/app/src/main/java/com/aiou/agent/service/edge_capsule_overlay.kt:152-155`），测试只读标题色 `#C4B5FD` 并断言不等于 CONFIRM 标题的 `#FDE68A`；边框或圆点单独改回 `#F59E0B` 时现有断言仍绿。会话条同理仅断言按钮背景为 `R.color.self_app_accent`（`:256-262`），未断言前景白色分支（`src/app/src/main/java/com/aiou/agent/ui/chat_stream_renderer.kt:251-254`）。当前生产四处现值均已正确同步，本条仅测试判别面少于 AC 字面「胶囊三处」枚举。
- 建议：胶囊侧补读根容器 `GradientDrawable` 描边色与圆点背景色（均为 `#8B5CF6` 且不等于 `#F59E0B`），会话条侧补断言主按钮前景为白色。

## 结论

- 改测方向复核：无迁就实现的改测。删除的两处旧宽度断言（EXACTLY 下 `stream.measuredWidth` 与仅首按钮 `resume.right`）是 AC-0005 要求修复的恒真子断言，被更强的 UNSPECIFIED 内在宽度（stream、逐子行、三按钮总宽）与 EXACTLY 布局后三按钮右缘循环断言替代（`src/app/src/test/java/com/aiou/agent/ui/RiskHandoffChatCardUiTest.kt:289-339`），方向为加强而非迁就；其余测试均为新增语料/颜色/前缀断言，既有拦截预期（确认支付、转账、删除订单等）原样保留。危险模式扫描无命中：无 `.skip`/`.only`/`@Ignore`、无测试文件压制注解、无恒真断言、无注释掉或反转的 expect、无条件跳过断言；`RecordingActuator`/脚本化 Decider 只替系统边界组件，被测 `RiskGuard`/`LocalAgentRuntime`/真实渲染视图未被 mock。
- 本轮新发现：1 条（minor，不阻断）
- 未进表的提示：短标签长度边界（恰 12 字拦截、13 字放行）未钉住，现有长文本用例均明显超过 12 字；Type 恰词豁免仅以「付款」走 notice 与真实 runtime 双路径验证，`TYPED_EXACT_EXEMPT_KEYWORDS` 其余词（支付/结算/下单/转账）无恰词 typed 用例。两项属可选覆盖扩展，不阻断。
- 总体判断：5 条 AC 打勾均有真实测试支撑，无未解决 critical/important；独立重跑 `./src/gradlew -p src :app:testDebugUnitTest --tests "com.aiou.agent.agent.SuperappGuardrailsTest" --tests "com.aiou.agent.ui.RiskHandoffChatCardUiTest"`，10+6 用例全部通过（failures=0、errors=0、skipped=0）。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`src/app/src/test/java/com/aiou/agent/agent/SuperappGuardrailsTest.kt:250-304` 断言 typed 恰输「付款」为 null 且非 typed 仍拦截、删除/密码长描述放行而短标签仍 SAFETY、收银台/提交订单短标签拦截而长描述放行、取消/放弃否定放行，并以真实 runtime 断言 `Type("付款")` 已上屏执行；既有「确认支付」与转账续接拦截用例保留防收紧过头。
- AC-0002：TICK-VALID，re_verified。`src/app/src/test/java/com/aiou/agent/agent/SuperappGuardrailsTest.kt:265-267` 对支付详情/付款单/支付账户/付款账户/结算中逐条断言 notice 为 null；下游「确认支付」仍拦截（`:233-237`）与转账硬门禁（`:307-325`）保留，中间页放行不放宽真实提交点。
- AC-0003：TICK-VALID，re_verified。`src/app/src/test/java/com/aiou/agent/ui/RiskHandoffChatCardUiTest.kt:166-174` 卡片状态色等于 `R.color.self_app_accent` 且不等于琥珀色、`:197-209` 胶囊标题色 `#C4B5FD` 且不等于 `#FDE68A`、`:242-263` 会话条主按钮背景等于 `R.color.self_app_accent` 且不等于琥珀色；胶囊边框/圆点与会话条前景未断言见 f0001（minor）。
- AC-0004：TICK-VALID，re_verified。代码核实 `GuardOutcome.BlockRecoverable.userMessage` 已删除且两个终态路径只用 `feedbackMessage`（`src/app/src/main/java/com/aiou/agent/agent/action_guardrails.kt:121-127`），分类空白正则为单例常量 `WHITESPACE_REGEX` 且文本只清理一次（`src/app/src/main/java/com/aiou/agent/agent/risk_guard.kt:187-189`）；SELF_APP reply 用户化文案断言（`SuperappGuardrailsTest.kt:405-409`）与定向重跑全绿证明结果等价。
- AC-0005：TICK-VALID，re_verified。`src/app/src/test/java/com/aiou/agent/ui/RiskHandoffChatCardUiTest.kt:289-339` 以 UNSPECIFIED 内在宽度（stream、逐子行、三按钮总宽）替代 EXACTLY 恒真量测并保留 EXACTLY 布局后三按钮右缘断言，错误变宽实现会先在内在宽度断言变红；`:194-202` 胶囊主标题 `startsWith("自身界面 ·")` 且不含 CONFIRM/SAFETY 前缀，误套前缀必红。

coverage = 5 / 5

verdict: PASS

## Round 2 (2026-12-09T21:04:41+08:00)

reviewed_scope: e1bc46f6b146166a

## Findings

本轮新发现：0 条。

## 结论

- 前轮 finding 复核：
    - `t0140_test_f0001`：已消除。胶囊根容器描边经 `Shadows.shadowOf(rootCardBg).strokeColor` 严格断言 `#8B5CF6`（`src/app/src/test/java/com/aiou/agent/ui/RiskHandoffChatCardUiTest.kt:211-216`）；圆点填充经全树遍历收集 `GradientDrawable` 填充色并断言含 `#8B5CF6`（`:217-228`），当前树内仅圆点填充可提供该色（根填充为深色、其余 pill 为半透明/琥珀/红色），圆点单独回退 `#F59E0B` 时该断言必红；会话条主按钮前景严格断言 `Color.WHITE`（`:282-283`），回退至 CONFIRM 深色前景必红。三处均为新增严格断言，非换形式弱化。
- 改测方向复核：无。Round 2 测试增量仅为上述三处新增断言与 `Shadows` 导入，无删/反转 expect、无弱化既有断言；全量 diff 危险模式扫描无新增命中（无 skip/only/压制注解/恒真断言/条件跳过；Robolectric `Shadows` 只读取真实 `GradientDrawable` 描边，未 mock 被测生产逻辑）。
- 本轮新发现：0 条
- 未进表的提示：圆点断言为全树存在性 `contains` 而非定位圆点视图直读，判别力依赖当前紫色填充全局唯一这一事实；未来若新增紫色填充视图，应改直读圆点视图。Round 1 已记可选扩展（短标签 12 字边界、Type 恰词其余关键词）仍未补，不重复立项。
- 总体判断：前轮唯一 minor 已消除，无未解决 critical/important，5 条 AC 打勾经独立复验成立；独立重跑 `SuperappGuardrailsTest` 10/10、`RiskHandoffChatCardUiTest` 6/6 全部通过（failures=0、errors=0、skipped=0）。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`src/app/src/test/java/com/aiou/agent/agent/SuperappGuardrailsTest.kt:250-304` 断言 typed 恰输「付款」为 null 且非 typed 仍拦截、删除/密码长描述放行而短标签仍 SAFETY、收银台/提交订单短标签拦截而长描述放行、取消/放弃否定放行，并以真实 runtime 断言 `Type("付款")` 已上屏执行；既有「确认支付」与转账续接拦截用例保留防收紧过头，本轮重跑全绿。
- AC-0002：TICK-VALID，re_verified。`src/app/src/test/java/com/aiou/agent/agent/SuperappGuardrailsTest.kt:265-267` 对支付详情/付款单/支付账户/付款账户/结算中逐条断言 notice 为 null；下游「确认支付」仍拦截（`:233-237`）与转账硬门禁（`:307-325`）保留，中间页放行不放宽真实提交点。
- AC-0003：TICK-VALID，re_verified。`src/app/src/test/java/com/aiou/agent/ui/RiskHandoffChatCardUiTest.kt:165-175` 卡片状态色等于 `R.color.self_app_accent` 且不等于琥珀色、`:198-228` 胶囊标题 `#C4B5FD`、描边 `#8B5CF6`、圆点填充含 `#8B5CF6` 三处独立分支均断言、`:261-283` 会话条主按钮背景等于 `R.color.self_app_accent` 且不等于琥珀色、前景为白色；f0001 三项缺口本轮补齐。
- AC-0004：TICK-VALID，re_verified。代码核实 `GuardOutcome.BlockRecoverable.userMessage` 已删除且两个终态路径只用 `feedbackMessage`（`src/app/src/main/java/com/aiou/agent/agent/action_guardrails.kt:121-127`），分类空白正则为单例常量 `WHITESPACE_REGEX` 且文本只清理一次（`src/app/src/main/java/com/aiou/agent/agent/risk_guard.kt:187-189`）；SELF_APP reply 用户化文案断言（`SuperappGuardrailsTest.kt:405-409`）与定向重跑全绿证明结果等价。
- AC-0005：TICK-VALID，re_verified。`src/app/src/test/java/com/aiou/agent/ui/RiskHandoffChatCardUiTest.kt:310-360` 以 UNSPECIFIED 内在宽度（stream、逐子行、三按钮总宽）替代 EXACTLY 恒真量测并保留 EXACTLY 布局后三按钮右缘断言，错误变宽实现会先在内在宽度断言变红；`:195-203` 胶囊主标题 `startsWith("自身界面 ·")` 且不含 CONFIRM/SAFETY 前缀，误套前缀必红。

coverage = 5 / 5

verdict: PASS
