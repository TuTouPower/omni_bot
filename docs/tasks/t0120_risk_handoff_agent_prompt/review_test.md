# Task review t0120（reviewer_focus: 测试）

- task：`t0120_risk_handoff_agent_prompt`
- spec：`docs/tasks/t0120_risk_handoff_agent_prompt/task.md`
- diff_anchor：`58f056e585fb3b936c5117cfcdfcb962a871d355`
- target：`git diff 58f056e585fb3b936c5117cfcdfcb962a871d355`
- round：1
- reviewed_at：2026-12-09T12:04:00+08:00

reviewed_scope: 84bc919a2582dd03

## Findings

### t0120_test_f0001 - 「卡片不溢出」用例恒真，宽度断言永远成立

- 严重度：important
- 锚点：行为缺陷：任务卡片或新加三按钮操作条横向溢出时该用例仍绿，宽度回归无任何保护
- 位置：`src/app/src/test/java/com/aiou/agent/ui/RiskHandoffChatCardUiTest.kt:143`、`:149`
- 问题：`render()` 返回的 `stream` 以单参 `addView(stream)` 挂进 `FrameLayout`，`FrameLayout.generateDefaultLayoutParams()` 给出 `MATCH_PARENT` 宽高；父容器用 `EXACTLY 1080` 测量时子 View 得到 `EXACTLY 1080` 的测量规格，`stream.measuredWidth` 恒为 1080。因此 `assertTrue("任务卡片不能横向溢出聊天区", stream.measuredWidth <= 1080)` 不可能失败：即便卡片内容、新增的「我已处理，继续 / 返回欧宝 / 收起」三按钮把宽度顶出容器，也被判通过。断言还与全屏宽 1080 比较，与用例名「compact chat width」不符。对照 `TtsReplyVisibilityAndStopUiTest.measureCapsuleOnScreen`（显式 `WRAP_CONTENT` 才能测出真实宽度）可见此处漏了布局参数。
- 建议：给 `stream` 显式 `WRAP_CONTENT` 布局参数，或直接测量任务卡片行并断言其宽度小于聊天区可用宽度（如 `< 1080 - padding`）；断言必须在内容溢出时失败。

### t0120_test_f0002 - CONFIRM 胶囊未断言模型交接文案，host→胶囊链路无测试

- 严重度：minor
- 锚点：AC-0001（贴边胶囊需「直接呈现模型生成的自然中文交接文案」）
- 位置：`src/app/src/test/java/com/aiou/agent/ui/TtsReplyVisibilityAndStopUiTest.kt:312-326`
- 问题：CONFIRM 胶囊只断言可见文本含「待本人确认」且不含「安全风险」，没有断言标题里出现传入的 `handoffReason`（「已选好热奶茶，请确认付款」）。若生产把 CONFIRM 分支改成固定文案（丢掉 reason），该用例仍通过；SAFETY 用例（`:337-342`）只证明另一分支拼接了 reason。另外没有任何用例覆盖 `StandaloneAgentHost` 在 `STATUS_BLOCKED_RISK` 时把 `RunResult.reply` 写入 `LiveSessionState.handoffReason/speakingText` 这一步。
- 建议：补 `assertTrue(collectVisibleText(confirmHandoffCapsule).contains("已选好热奶茶"))`；有条件时补一条 host 层断言，验证模型 `reply` 直接成为胶囊标题与播报文本。

### t0120_test_f0003 - 80 字裁剪断言引用生产常量，缺边界用例

- 严重度：minor
- 锚点：AC-0001 与「风险与回退」的超长 `reply` 裁剪约定（docs/blueprint 与提示词均写 80 字）
- 位置：`src/app/src/test/java/com/aiou/agent/agent/LocalAgentRuntimeTest.kt:182`、`src/app/src/main/java/com/aiou/agent/agent/risk_guard.kt:163-169`
- 问题：断言写成 `result.reply.length <= RiskGuard.MAX_HANDOFF_MESSAGE_CHARS`，与被测实现共用同一常量；把常量从 80 改成 200，或用例外策略放宽裁剪，测试照旧通过。样本只有 208 字超长一种，未覆盖恰好 80 字不裁剪、81 字裁剪、空白 `reply` 回退，也没有断言 `PromptAssembler` 提示词里的「80 字以内」约束仍存在。
- 建议：断言固定上限 80；补 80/81 两个边界值与空白 `reply`；在提示词用例中断言「80 字」指引存在。

### t0120_test_f0004 - 「转账」硬门禁与 model 无 reply 的当屏回退分支无覆盖

- 严重度：minor
- 锚点：AC-0002（支付/转账/删除拦截）、AC-0001 空 `reply` 回退
- 位置：`src/app/src/test/java/com/aiou/agent/agent/SuperappGuardrailsTest.kt:126-180`、`src/app/src/main/java/com/aiou/agent/agent/risk_guard.kt:146-149`、`:115`
- 问题：AC-0002 列举的「转账」在 `noticeForText` 有独立分支（CONFIRM +「涉及转账操作」），新用例只覆盖密码、防截屏、来电、删除、支付，转账回归无保护。`RiskGuard.noticeForModelRisk` 的「`reply` 缺失 → `notice(snapshot)` 当屏原因」回退分支也无用例：现有无 reply 用例走的是 `thought` 语义回退。
- 建议：补 `TapElement("转账")` 用例断言 kind/reason；补 `risk=true` 无 `reply` + `passwordField=true`（或 `secureFrame=true`）快照的运行时用例。

### t0120_test_f0005 - 卡片分级用合成文本断言，无法证明单卡不串级且不校验样式

- 严重度：minor
- 锚点：AC-0002「区分常规待确认交接样式与真实安全风险告警样式」
- 位置：`src/app/src/test/java/com/aiou/agent/ui/RiskHandoffChatCardUiTest.kt:68-97`
- 问题：CONFIRM 与 SAFETY 两张卡片渲染进同一容器后，对拼接文本一次性断言「待本人确认」「安全风险」「具体原因」同时存在；只要两卡中任一贡献对应字样即通过。若 CONFIRM 卡被误加上「安全风险」字样，该用例仍然绿，`assertFalse(contains("已停手接管"))` 也拦不住。另未断言卡片变体/配色（SAFETY 走 RED、CONFIRM 走 AMBER），胶囊的红/琥珀分级同样只有文案断言。
- 建议：对每张卡片单独收集文本后分别断言（CONFIRM 不含「安全风险」，SAFETY 不含「待本人确认」）；对可观察的样式分级（`CardVariant`/标题色）补断言，或明确在测试策略中声明样式仅以文案为准。

## 结论

- 改测方向复核：无「迁就实现」的改测。`LocalAgentRuntimeTest` 旧用例 `model risk flag stops the loop and speaks a prompt` 里对「模型标记高风险」「请本人操作」的断言已被 AC-0002 明确废止，整体替换为「reply 直通播报」与「无 reply 回退具体安全提示」两条，替换后的断言更具体（`assertEquals(reply, result.reply)`、`messages.contains(reply)`、`assertFalse(blockedReason.contains("模型标记高风险"))`），未弱化；其余旧断言未改动。
- 本轮新发现：5 条（1 important，4 minor）
- 未进表的提示：本轮重跑 `:app:testDebugUnitTest` 为 BUILD SUCCESSFUL（Gradle 缓存命中），定向 5 个测试类亦通过，未发现红测；真实设备 TTS 播报链路未复验，依赖既有 `FilteredVoiceFeedback` 对 `RISK_PAUSE` 常播逻辑。旧版本无 `handoff_kind` 的记录靠 `RiskHandoffKind.inferFromText` 兜底展示，`EncryptedAgentStateTest` 只覆盖「旧快照可加载不崩溃」，未覆盖「旧记录分级展示」，可作为可选补充、不阻断。
- 总体判断：三条 AC 都有真实测试支撑，但 `RiskHandoffChatCardUiTest` 的宽度用例是恒真断言，卡片/操作条溢出风险完全无保护，需修复后复验。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`VlmProtocolTest:192-207` 断言 `reply`/`risk_kind` 解析保真，`LocalAgentRuntimeTest:165-174` 断言 `reply` 直通 `RunResult` 与播报回调，`RiskHandoffChatCardUiTest:68-97` 断言卡片展示模型文案，CONFIRM 胶囊分级标题由 `TtsReplyVisibilityAndStopUiTest:312-326` 覆盖（胶囊 reply 文案未直接断言，见 f0002，minor）。
- AC-0002：TICK-VALID，re_verified。`SuperappGuardrailsTest:126-180` 覆盖密码/防截屏/来电/删除/支付各自的具体自然原因与 kind，`RiskHandoffChatCardUiTest:100-126` 与 `OmniVisualAndEndToEndTest:376-396` 实际点击验证「我已处理，继续 / 返回欧宝 / 收起」恢复闭环，卡片与胶囊的分级标题由 `RiskHandoffChatCardUiTest:68-97`、`TtsReplyVisibilityAndStopUiTest:311-342` 覆盖。
- AC-0003：TICK-VALID，re_verified。`VlmProtocolTest:224-233` 断言开启态提示词含「待付款/risk_kind/confirm/reply」、关闭态不含；`RiskGuardToggleTest` 既有用例断言关闭后密码页与模型 `risk=true` 照常执行、锁屏仍兜底，未被本轮改动破坏。

coverage = 3 / 3

verdict: FAIL

## Round 2 (2026-12-09T12:17:43+08:00)

reviewed_scope: b06d3fae13c069c8

### 前轮 finding 复核

- t0120_test_f0001：**已消除（真修）**。`RiskHandoffChatCardUiTest.kt:143-149` 已改为 `screen.measure(UNSPECIFIED, UNSPECIFIED)` 后断言 `stream.measuredWidth <= 1080`。临时 Robolectric 探针（仓库外，已清理）用同一 `render()` 实测：当前 24 字 reply 得 548px，480 字 reply 得 1007px，4000 字 reply 得 4507px，空 reply + 300 字 goal 得 1113px。宽度随内容变化且能突破 1080，原「恒真、溢出仍绿」缺陷不再成立。修复方向正确，未换成另一种弱化形式。
- t0120_test_f0002：仍存在，与上轮描述一致。`TtsReplyVisibilityAndStopUiTest.kt:311-326` 对 CONFIRM 胶囊只断言「待本人确认」与不含「安全风险」，仍未断言传入 `handoffReason`（模型 reply）文本；host 侧 `RunResult.reply → LiveSessionState.handoffReason` 链路仍无用例。同意按 minor 遗留，但追踪见 f0007。
- t0120_test_f0003：仍存在。`LocalAgentRuntimeTest.kt:182` 仍以 `RiskGuard.MAX_HANDOFF_MESSAGE_CHARS` 为期望值，80/81 边界与空白 reply 回退仍无用例。同意遗留，追踪见 f0007。
- t0120_test_f0004：仍存在。`SuperappGuardrailsTest.kt:126-182` 仍无「转账」用例，`RiskGuard.noticeForModelRisk` 的「无 reply → 当屏门禁原因」回退仍无运行时用例。同意遗留，追踪见 f0007。
- t0120_test_f0005：仍存在。`RiskHandoffChatCardUiTest.kt:89-95` 仍对两张卡拼接文本一次性断言。同意遗留，追踪见 f0007。

### Findings

#### t0120_test_f0006 - 宽度用例未覆盖三按钮操作条，且 1080 上限宽于实际卡片列

- 严重度：minor
- 锚点：行为缺陷（新增的三按钮操作条横向溢出仍无回归保护）
- 位置：`src/app/src/test/java/com/aiou/agent/ui/RiskHandoffChatCardUiTest.kt:128-150`
- 问题：f0001 点名的风险之一就是新增「我已处理，继续 / 返回欧宝 / 收起」操作条把宽度顶出容器，但该用例只渲染 `records`，`liveSession` 为默认 `HIDDEN`，`buildSessionActionBar` 根本不参与测量；操作条宽度回归仍无断言。另外 1080px 在 `w390dp-xxhdpi`（1170px 宽）下约 360dp，宽于实际卡片列（390dp 屏宽减去 34dp 头像、8dp/12dp 行边距与聊天容器内边距，可用约 320~330dp），列宽与 1080 之间的溢出会被放过。探针实测操作条自身内在宽度 289px，当前无风险，但断言覆盖不到它。
- 建议：宽度用例补一条 `CapsulePhase.HANDOFF` 渲染并测量操作条；上限改为由 `qualifiers` 屏幕宽与头像/边距/容器 padding 推导的可用列宽（如 `screenWidth - dp(34+8+12+padding*2)`），而不是固定 1080。

#### t0120_test_f0007 - f0002~f0005 指向的 t0136 未收录这 4 条测试 finding

- 严重度：minor
- 锚点：流程缺陷（minor 处置指向的 follow-up 不覆盖被转交项，修复会丢失）
- 位置：`docs/tasks/t0120_risk_handoff_agent_prompt/progress.md:53-56`、`docs/tasks/t0136_risk_handoff_classification_edges/task.md:5-10`
- 问题：处置表把 `t0120_test_f0002`~`f0005` 记为 `遗留 → t0136`，但 t0136 的 `task.md` 背景只列 `t0120_code_f0001`~`f0004` 四条代码项，没有任何一条对应胶囊 reason 断言、80 字边界、转账/无 reply 回退、单卡分级断言。`progress.md:77` 的「遗留：无」还与处置表自相矛盾。按现内容 t0136 完工后这 4 条测试缺口不会被补，等于静默丢弃。
- 建议：把 4 条测试 finding 补进 t0136 的背景与验收标准（或另指一个覆盖它们的 tid），并修正 `progress.md:77` 的「遗留」表述。

### 结论

- 改测方向复核：无。本轮唯一测试改动是把恒真宽度断言改为真实内在宽度测量，属于加强而非迁就实现。
- 本轮新发现：2 条（0 blocking，2 minor）。
- 未进表的提示：探针复测 6 个相关测试类（`RiskHandoffChatCardUiTest`、`TtsReplyVisibilityAndStopUiTest`、`VlmProtocolTest`、`LocalAgentRuntimeTest`、`SuperappGuardrailsTest`、`risk_guard_toggle_test`）均 BUILD SUCCESSFUL；探针临时源与产物已删除，未留在仓库。`task.py review-status` 报 `review_scope=stale` 仅因报告未更新指纹，本轮 `reviewed_scope` 已与当前 worktree 重算一致。
- 总体判断：f0001 真修，无未解决 critical/important，仅新增 2 条 minor；三条 AC 仍有真实测试支撑。
- 系统性 follow-up：已有 `t0136`，但其范围需按 f0007 扩项。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`VlmProtocolTest.kt:192-225` 断言 `risk=true` 的 `reply`/`risk_kind` 解析保真，`LocalAgentRuntimeTest.kt:165-174` 断言 `reply` 直通 `RunResult` 与播报回调，`RiskHandoffChatCardUiTest.kt:68-96` 断言卡片展示模型 reply 与「待本人确认」；胶囊标题拼接 reason 由 `edge_capsule_overlay.kt:425-436` 实现，测试未断言 reason 文本（f0002 遗留）。
- AC-0002：TICK-VALID，re_verified。`SuperappGuardrailsTest.kt:126-182` 覆盖密码/防截屏/来电/删除/支付的具体原因、kind 与播报一致，`RiskHandoffChatCardUiTest.kt:98-126` 实际点击「我已处理，继续 / 返回欧宝 / 收起」验证回调与标签；转账分支仍无用例（f0004 遗留）。
- AC-0003：TICK-VALID，re_verified。`VlmProtocolTest.kt:224-233` 断言开启态提示词含「待付款/risk_kind/confirm/reply」、关闭态不含，`risk_guard_toggle_test.kt:73,127,178` 断言关闭后密码页照常执行、锁屏仍兜底、提示词不再指示停手。

coverage = 3 / 3

verdict: PASS
