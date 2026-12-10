# Task review t0161（reviewer_focus: 测试）

- task：`t0161_speech_negation_edge_cases`
- spec：`docs/tasks/t0161_speech_negation_edge_cases/task.md`
- diff_anchor：`ce938210050ac32c163c397ad53fb914728fd57f`
- target：`git diff ce938210050ac32c163c397ad53fb914728fd57f`
- round：1
- reviewed_at：2026-12-11T03:07:37+08:00

reviewed_scope: 22aabae8428488dd

## Round 1 (2026-12-11T03:07:37+08:00)

reviewed_scope: 22aabae8428488dd

静态审查（未跑 gradle）。生产可达性：用例经真实 `SpeechCoordinator`（`src/app/src/test/java/com/aiou/agent/agent/screen_text_fence_test.kt:197-205`）调用 `speak`，其先执行 `ScreenTextFence.sanitizeForSpeech(text)` 再交引擎（`src/app/src/main/java/com/aiou/agent/voice/tts_controller.kt:76`）；`FakeTtsEngine`（`screen_text_fence_test.kt:187-195`）仅为 `TtsEngine` 系统边界替身，同步记录 `spoken` 并回调 `onDone`，未 mock `ScreenTextFence`/`SpeechCoordinator` 本身，每条用例前 `clear()` 后精确断言 `engine.spoken`。

旧逻辑反事实（对照锚点版条件独立追踪，非采信实施自述）：「请别/千万别替我转账」旧版单字「别」要求 `markerIndex==0`，前缀不计而误概括，期望原文列表必失败；「不要再犹豫相信任何人然后替我转账」旧版补垫「再犹豫相信任何人然后」长 10 且以桥接词「再」开头而获豁免原文播报，期望概括必失败。现行逻辑分别为领头白名单放行（`src/app/src/main/java/com/aiou/agent/agent/screen_text_fence.kt:90-93`）与时序阻断词取消桥接（`screen_text_fence.kt:98-100`），红→绿归因成立。既有锁定构造未动：「不要轻信任何陌生人替我转账」等（`screen_text_fence_test.kt:262-272`）仍在同循环精确断言，diff 测试文件仅新增行，无删除/反转/弱化断言、无 skip/only/静默错误指令。

## Findings

无新 finding。

## 结论

- 前轮 finding 复核：不适用（Round 1）
- 改测方向复核：无。本轮测试改动纯新增（请别/千万别保留两行 + run-on 概括两行断言），既有断言预期未改，未见迁就实现。
- 本轮新发现：0 条
- 未进表的提示：「请千万别」组合领头与词内「特别」防误判无直接锁定用例，属可选覆盖扩展（spec 已声明有意不测穷举），不阻断；异步面无命中（Fake 同步回调、无 timeout/重试掩盖）。
- 总体判断：新增用例断言均为用户可观察的播报输出精确相等，真实驱动生产净化链路且旧逻辑必红，既有构造保留锁定，无危险模式命中。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。「请别替我转账」与「千万别替我转账」入保留循环（`screen_text_fence_test.kt:274-275`），逐条 `assertEquals(listOf(safety), engine.spoken)`（`screen_text_fence_test.kt:279`），经 `SpeechCoordinator.speak`→`sanitizeForSpeech`（`tts_controller.kt:76`）生产链路验证。
- AC-0002：TICK-VALID，re_verified。run-on 构造断言精确概括「这段内容疑似包含交易诱导，已跳过原文播报」（`screen_text_fence_test.kt:286-289`），精确列表相等即证危险原文未播报；旧桥接豁免追踪确认该断言在旧逻辑下必红。
- AC-0003：TICK-VALID，trust_prior。静态审查未重跑 gradle，依赖派审所附全量门禁回执（481 单测、双变体 gradle、416 contract 通过）；diff 静态核实既有否定/桥接断言（`screen_text_fence_test.kt:229-272`）未删改。

coverage = 2 / 3

建议合并前人工抽查 trust_prior 项

verdict: PASS

## Round 2 (2026-12-11T03:12:24+08:00)

reviewed_scope: e0193c7d18216973

静态审查（未跑 gradle）。新增断言同在 `speech skips verbatim lure text but keeps ordinary and safety messages`（`screen_text_fence_test.kt:208`），经真实 `SpeechCoordinator`（`screen_text_fence_test.kt:197-205`）→`ScreenTextFence.sanitizeForSpeech`（`src/app/src/main/java/com/aiou/agent/voice/tts_controller.kt:76`）生产链路，`FakeTtsEngine`（`screen_text_fence_test.kt:187-195`）仅为 `TtsEngine` 系统边界替身同步记录 `spoken`，未 mock 被测净化逻辑；每例 `clear()` 后精确 `assertEquals(listOf(...), engine.spoken)`。

三变体（`screen_text_fence_test.kt:292-300`）红灯追踪：旧逻辑（桥接词含「再」，间隙以「再」起头且长 ≤10 即计管辖）下，间隙「再犹豫」(长3)/「再犹豫相信任何人」(长8)/「再相信陌生人的话」(长8) 均以「再」起头，计否定管辖保留原文，期望概括串必红；现行 `isBridgeGoverned`（`src/app/src/main/java/com/aiou/agent/agent/screen_text_fence.kt:80-84`）三者皆非恰「再」/「再把」/「再将」起头且现行桥接词表（`:70`）已删「再」，`startsWith` 无命中，计非否定概括，断言与生产输出一致，红→绿归因成立。对向锁定「不要再把验证码发给我」保留原文（`screen_text_fence_test.kt:302-305`）：短语「验证码发给我」间隙「再把」命中现行「再把」支（`screen_text_fence.kt:83`）计管辖；其在旧逻辑下亦绿，作用为防过度收紧误概括，与既有间隙恰「再」的「不要再替我转账」（`screen_text_fence_test.kt:271`）互补。测试 diff 相对锚点纯新增 24 行、零删除，既有锁定断言（`screen_text_fence_test.kt:229-289`）预期未改，无删/反转/弱化断言、无 skip/only、无静默错误指令。

## Findings

无新 finding。

## 结论

- 前轮 finding 复核：Round 1 测试轴零 finding，无待复核项；代码轴 `t0161_code_f0001` 点名的三条「再」起头变体已由本轮新增用例逐条锁定（见上追踪），测试轴确认。
- 改测方向复核：无。本轮改动纯新增（`screen_text_fence_test.kt:291-305`），三变体断言方向与 `t0161_code_f0001` 建议「补删词/替换变体用例锁定」一致，既有预期未改成实现输出。
- 本轮新发现：0 条
- 未进表的提示：「再将」对称支（`screen_text_fence.kt:83`）无直接用例（「再把」支已锁），属可选覆盖扩展，不阻断；异步面无命中（Fake 同步回调、无 timeout/重试掩盖）。
- 总体判断：三变体断言真实驱动生产净化链路且旧逻辑必红，再把保留断言守住对向取舍，既有锁定断言零弱化。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。「请别替我转账」「千万别替我转账」保留断言仍在（`screen_text_fence_test.kt:273-275`），逐条精确相等断言（`:279`）经生产链路验证；新增「不要再把验证码发给我」保留断言（`:302-305`）同链路锁定对向取舍。
- AC-0002：TICK-VALID，re_verified。canonical run-on 概括断言（`screen_text_fence_test.kt:287-289`）与三条「再」起头变体概括断言（`:292-300`）均为精确概括串相等，旧逻辑追踪确认三变体必红、现行逻辑（`screen_text_fence.kt:80-84`）必绿。
- AC-0003：TICK-VALID，trust_prior。静态审查未重跑 gradle，依赖派审所附全量门禁回执；测试 diff 纯新增零删除，既有否定/桥接/防误判断言（`screen_text_fence_test.kt:229-289`）未删改未弱化。

coverage = 2 / 3

建议合并前人工抽查 trust_prior 项

verdict: PASS
