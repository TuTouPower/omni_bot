# Task review t0136（reviewer_focus: 测试）

- task：`t0136_risk_handoff_classification_edges`
- spec：`docs/tasks/t0136_risk_handoff_classification_edges/task.md`
- diff_anchor：`fda63f7ca786b63287ce6f486b2de145132992d2`
- target：`git diff fda63f7ca786b63287ce6f486b2de145132992d2`
- round：1
- reviewed_at：2026-12-09T20:00:59+08:00

reviewed_scope: 607cd03d952ba178

## Findings

### t0136_test_f0001 - 宽度用例 EXACTLY 约束下 measuredWidth 子断言恒真，判别力仅靠内在宽度和

- 严重度：minor
- 锚点：AC-0009（核心证据仍成立，故不阻断）
- 位置：`src/app/src/test/java/com/aiou/agent/ui/RiskHandoffChatCardUiTest.kt:239-271`
- 问题：`screen.measure(EXACTLY 330dp)` 后断言 `stream.measuredWidth <= limitPx` 及各子行 `measuredWidth <= limitPx`，在 AT_MOST 约束下量测宽度恒不超过上限，改大按钮文案/内边距不会使这两组断言变红；`resume.right` 只查首按钮右缘，三按钮总宽溢出时仍可通过。真正判别溢出的是 `UNSPECIFIED` 重量测的内在总宽加 16dp 间距断言（16dp 与生产 `marginEnd` 8dp×2 一致，`chat_stream_renderer.kt:911,935`）。即用例真实渲染 HANDOFF 操作条且有有效判别断言，但前两组子断言是冗余恒真行，给出虚假安全感。
- 建议：将 stream/子行量测改 `UNSPECIFIED` 取内在宽度再与 330dp 上限比较（或删除恒真行，仅保留内在总宽断言并注明其为判别点）。

### t0136_test_f0002 - SELF_APP 胶囊侧未断言标题前缀互斥，contains 可由 reason 文本本身满足

- 严重度：minor
- 锚点：AC-0003（卡片侧互斥与无技术指令断言已覆盖核心风险，故不阻断）
- 位置：`src/app/src/test/java/com/aiou/agent/ui/RiskHandoffChatCardUiTest.kt:179-182`
- 问题：胶囊断言仅 `contains("自身界面")`，而 `handoffReason` 本身即用户文案「检测到当前停留在欧宝自身界面…」，标题前缀误用其它 kind 文案（如「待本人确认 · …」）时该断言与无 home/launch 断言仍可通过。卡片侧已有 `安全风险已停手`/`待本人确认` 互斥断言（161-162 行），胶囊侧缺同等互斥。
- 建议：胶囊侧补 `assertFalse(contains("待本人确认"))`、`assertFalse(contains("安全风险"))`，或断言主标题以「自身界面 ·」开头。

## 结论

- 改测方向复核：无迁就实现的改测。三处既有测试修改均为规格要求的加强：`LocalAgentRuntimeTest.kt:182` 常量引用改字面量 `<= 80`（AC-0006 要求，常量改大必红）；`RiskHandoffChatCardUiTest` 合并用例拆为单卡用例（AC-0008 逐卡独立要求）且删除的旧 `已停手接管` 反断言被更强的精确状态文案与互斥断言替代；宽度用例 1080px 改 330dp 三按钮渲染（AC-0009）。首轮红的旧测处理核对 diff：`ActionChainingTest`/`VoiceDialogCoordinatorTest` 零改动且重跑通过，未弱化——收敛路径为 `ActionChainingTest.kt:331`「支付密码确认」经密码 SAFETY 分支拦截（保留原预期）、`VoiceDialogCoordinatorTest.kt:173`「确认转账100元」经数字尾随的提交场景边界触发（保留原预期），与实施方自述一致。
- 本轮新发现：2 条（均为 minor，不阻断）
- 未进表的提示：SAFETY/SELF_APP 历史卡未显式断言不含「我已处理，继续」（现 detail 文案实现上不含该短语，CONFIRM 卡已断言，`RiskHandoffChatCardUiTest.kt:116`）；提示词 80 字为 `contains("80 字")` 子串断言（`VlmProtocolTest.kt:244`，生产文案唯一出现处 `prompt_assembler.kt:77`，当前有效）；词边界正向覆盖中「付款」尾随场景由旧测与 thought 场景间接覆盖（`支付页面` 后缀路径见 `LocalAgentRuntimeTest.kt:220,241`）。
- 总体判断：9 条 AC 打勾均有真实、可信测试支撑，危险模式扫描无命中阻断项，无未解决 critical/important；独立重跑 SuperappGuardrailsTest、LocalAgentRuntimeTest、VlmProtocolTest、RiskHandoffChatCardUiTest、TtsReplyVisibilityAndStopUiTest、ActionChainingTest、VoiceDialogCoordinatorTest 七类全部通过。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`SuperappGuardrailsTest.kt:184` 支付宝 TapElement 与「付款后联系我」Type 均走真实 runtime 且不触发 CONFIRM（放宽为子串必红）；正向的 `支付页面` 后缀边界（`LocalAgentRuntimeTest.kt:220,241`）、`确认支付` 尾随（`SuperappGuardrailsTest.kt:176` 既有用例）与 `确认转账100元` 数字边界（`VoiceDialogCoordinatorTest.kt:173` 零改动旧测）防收紧过头。
- AC-0002：TICK-VALID，re_verified。无 risk_kind 时「受系统保护，请确认后继续」经 `VlmProtocolTest.kt:223` 解析层与 `LocalAgentRuntimeTest.kt:252` runtime 层均推断 SAFETY、安全词优先于裸「确认」。
- AC-0003：TICK-VALID，re_verified。`SuperappGuardrailsTest.kt:342` 附近断言 SELF_APP kind 与 reply 含「自身界面」且不含 home/launch；`RiskHandoffChatCardUiTest.kt:145` 卡片与胶囊均无 home/launch 技术指令。
- AC-0004：TICK-VALID，re_verified。`RiskHandoffChatCardUiTest.kt:108` CONFIRM 历史卡断言不含「我已处理，继续」且含「重新发起任务」可执行下一步。
- AC-0005：TICK-VALID，re_verified。`TtsReplyVisibilityAndStopUiTest.kt:360` 真实驱动 LocalAgentRuntime（risk CONFIRM reply）→ RunResult → `StandaloneAgentHost.applyTerminalSessionState` → `session.handoffReason` 等于 reply → 真实胶囊主标题 contains reply，未 mock 被测 host 逻辑。
- AC-0006：TICK-VALID，re_verified。`LocalAgentRuntimeTest.kt:201` 80 字原样/81 字裁为 79+「…」字面断言（常量改大或改小均红），`:182` 长文案 `<= 80` 字面断言，`:219` 空白 reply 回退用例，`VlmProtocolTest.kt:244` 提示词「80 字」约束断言。
- AC-0007：TICK-VALID，re_verified。`SuperappGuardrailsTest.kt:241` 转账硬门禁 CONFIRM 用例；`LocalAgentRuntimeTest.kt:230` 无 reply 时当屏密码门禁 SAFETY 优先于 thought 支付场景、thought-only 回退 CONFIRM 两分支。
- AC-0008：TICK-VALID，re_verified。`RiskHandoffChatCardUiTest.kt:108,128` 单卡渲染互斥断言（CONFIRM 卡不含「安全风险」、SAFETY 卡不含「待本人确认」）并按精确状态文本断言 amber/danger 配色。
- AC-0009：TICK-VALID，re_verified。`RiskHandoffChatCardUiTest.kt:216` 真实渲染 HANDOFF 三按钮操作条（tag 与文案断言）并以 UNSPECIFIED 内在总宽（含 16dp 间距）断言不超过 330dp 列宽；EXACTLY 量测子断言冗余问题见 f0001（minor）。

coverage = 9 / 9

verdict: PASS

## Round 2 (2026-12-09T20:11:04+08:00)

reviewed_scope: 57d579e9eaf408fc

## Findings

本轮新发现：0 条。前轮两条 minor 仍存在于测试代码，但已完整登记为遗留并转 `t0140` 跟踪，按非阻断处置复核，不重复立项。

## 结论

- 前轮 finding 复核：
    - `t0136_test_f0001`：仍存在（未修），同意遗留处置。`src/app/src/test/java/com/aiou/agent/ui/RiskHandoffChatCardUiTest.kt:239-271` 与 Round 1 时一致：EXACTLY 330dp 量测后的 stream/子行 `measuredWidth <= limitPx` 子断言恒真、仅首钮右缘断言，真实判别力仍仅靠 `:253-267` 的 UNSPECIFIED 内在总宽断言；核心行为（AC-0009 三钮渲染且总宽不超 330dp）成立，故维持 minor、不阻断。
    - `t0136_test_f0002`：仍存在（未修），同意遗留处置。`src/app/src/test/java/com/aiou/agent/ui/RiskHandoffChatCardUiTest.kt:179-182` 胶囊侧仍仅断言 `contains("自身界面")` 与无 home/launch，无「待本人确认」「安全风险」互斥或前缀断言；卡片侧 `:161-162` 互斥已覆盖核心风险，故维持 minor、不阻断。
- `t0140` 遗留登记复核：完整。处置表两行齐全且 severity/status/fix_ref 合规：`docs/tasks/t0136_risk_handoff_classification_edges/progress.md:56`（`t0136_test_f0001` minor/遗留/`t0140`）、`:57`（`t0136_test_f0002` minor/遗留/`t0140`）；目标 task 经 `task.py show t0140` 确认存在且为非终态 draft，`docs/tasks/t0140_risk_handoff_overblock_and_selfapp_color/task.md:5` 来源列含两条 finding 编号，`:10` 记宽度恒真子断言、`:11` 记胶囊前缀互斥缺失，与 Round 1 原文逐条对应，无漏登记、无重复。
- AC 打勾复核：`docs/tasks/t0136_risk_handoff_classification_edges/task.md:39-47` 九条全为 `- [x]`，逐条复验见下节；本轮独立重跑 SuperappGuardrailsTest 9/9、LocalAgentRuntimeTest 25/25、VlmProtocolTest 19/19、RiskHandoffChatCardUiTest 5/5、TtsReplyVisibilityAndStopUiTest 3/3、ActionChainingTest 3/3、VoiceDialogCoordinatorTest 22/22 全部绿（0 failure/0 error/0 skipped），无恒真或 mock 被测逻辑造假绿。
- 改测方向复核：无迁就实现的改测。Round 1 后与代码轴修复对应的测试增量为 `SuperappGuardrailsTest.kt:238-246` 五标签（付款码/转账至银行卡/转账汇款/支付方式/支付金额）停手循环断言，属纯新增加强、无删/反转 expect；其余既有测试修改沿用 Round 1 判定（80 字面量、单卡拆分、330dp 三钮渲染均为规格要求的加强）。全量 diff 危险模式扫描（skip/only/恒真/注释断言/静默错误标记）无命中。
- 本轮新发现：0 条
- 未进表的提示：`docs/tasks/t0136_risk_handoff_classification_edges/progress.md:77` 结果摘要「遗留：无」一行与处置表遗留转 `t0140` 并存；以处置表 `:56-57` 与 `t0140` 任务正文登记为准判定完整，该行按「无未跟踪遗留」理解，不立 finding。
- 总体判断：前轮两条 minor 未修但登记完整并转 `t0140`，无未解决 critical/important，九条 AC 打勾均经独立复验成立。
- 系统性 follow-up：`t0140`（已创建登记中，不另建议新 tid）

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`SuperappGuardrailsTest.kt:184-246` 品牌子串与输入提及走真实 runtime 放行、直判对照拦截且新增五收款标签循环停手断言，常量/后缀收紧过头与漏放行双向均红，重跑 9/9 绿。
- AC-0002：TICK-VALID，re_verified。`LocalAgentRuntimeTest.kt:252-261` runtime 层与 `VlmProtocolTest.kt:223-235` 解析层在无 `risk_kind` 时均断言「受系统保护，请确认后继续」推断 SAFETY。
- AC-0003：TICK-VALID，re_verified。`SuperappGuardrailsTest.kt:351-354` 断言 SELF_APP kind 且 reply 无 home/launch，`RiskHandoffChatCardUiTest.kt:145-182` 卡片具独立状态与互斥文案、胶囊无技术指令（胶囊前缀互斥缺失见 f0002 遗留，不推翻核心）。
- AC-0004：TICK-VALID，re_verified。`RiskHandoffChatCardUiTest.kt:116-117` 历史 CONFIRM 卡断言不含「我已处理，继续」且含可执行的「重新发起任务」。
- AC-0005：TICK-VALID，re_verified。`TtsReplyVisibilityAndStopUiTest.kt:421,434` 真实 runtime 产出 CONFIRM reply 经 host 落 `handoffReason` 并断言胶囊标题 contains reply，未 mock 被测链路。
- AC-0006：TICK-VALID，re_verified。`LocalAgentRuntimeTest.kt:182,201-215` 长文案字面 `<= 80` 与 80 原样/81 裁为 79+「…」边界断言，`:219-227` 空白 reply 回退，`VlmProtocolTest.kt:244` 提示词「80 字」约束。
- AC-0007：TICK-VALID，re_verified。`SuperappGuardrailsTest.kt:250-268` 转账硬门禁双路断言，`LocalAgentRuntimeTest.kt:230-249` 无 reply 时当屏密码门禁优先与 thought 回退双分支。
- AC-0008：TICK-VALID，re_verified。`RiskHandoffChatCardUiTest.kt:108-141` 单卡独立渲染互斥断言并按精确状态文本断言 CONFIRM amber、SAFETY danger 配色。
- AC-0009：TICK-VALID，re_verified。`RiskHandoffChatCardUiTest.kt:216-271` 真实渲染 HANDOFF 三钮操作条并以 UNSPECIFIED 内在总宽断言不超 330dp 列宽；EXACTLY 子断言恒真问题见 f0001 遗留登记，不推翻核心判别力。

coverage = 9 / 9

verdict: PASS

## Round 3 (2026-12-09T20:15:01+08:00)

reviewed_scope: ce86527e16e56ce0

## Findings

本轮新发现：0 条。前轮两条 minor 仍在原位未修，维持遗留转 `t0140`，按非阻断处置复核，不重复立项（finding 编号无新增续编）。

## 结论

- 前轮 finding 复核：
    - `t0136_test_f0001`：仍存在（未修），同意遗留处置。`src/app/src/test/java/com/aiou/agent/ui/RiskHandoffChatCardUiTest.kt:239-271` 与 Round 2 逐行一致：EXACTLY 330dp 量测后的 stream/子行 `measuredWidth <= limitPx` 子断言恒真、仅首钮右缘断言，真实判别力仍靠 `:253-267` 的 UNSPECIFIED 内在总宽断言；核心行为（AC-0009 三钮渲染且总宽不超 330dp）成立，维持 minor、不阻断。
    - `t0136_test_f0002`：仍存在（未修），同意遗留处置。`src/app/src/test/java/com/aiou/agent/ui/RiskHandoffChatCardUiTest.kt:179-182` 胶囊侧仍仅断言 `contains("自身界面")` 与无 home/launch，无「待本人确认」「安全风险」互斥或前缀断言；卡片侧 `:161-162` 互斥覆盖核心风险，维持 minor、不阻断。
- `t0140` 遗留登记复核：完整。处置表两行齐全且 severity/status/fix_ref 合规：`docs/tasks/t0136_risk_handoff_classification_edges/progress.md:56`（`t0136_test_f0001` minor/遗留/`t0140`）、`:57`（`t0136_test_f0002` minor/遗留/`t0140`）；经 `task.py show t0140` 确认目标 task 存在且为非终态 draft，`docs/tasks/t0140_risk_handoff_overblock_and_selfapp_color/task.md:5` 来源列含两条 finding 编号，`:10` 记宽度恒真子断言、`:11` 记胶囊前缀互斥缺失，与 Round 1 原文逐条对应。本轮 progress 闭环行（`:83` 结果摘要、`:87` specs_index 登记行）不改变处置表登记效力。
- 本轮 scope 变化：相对 Round 2 仅 `docs/specs/standalone_voice_assistant.md` front matter `tasks` 增登记 `t0136` 一行与 progress 收尾行；测试代码与 Round 2 一致（上引两处行号未动、七套件计数不变）。独立重算 `review_scope_fingerprint` 得 `ce86527e16e56ce0`，与本轮注入指纹一致。
- AC 打勾复核：`docs/tasks/t0136_risk_handoff_classification_edges/task.md:39-47` 九条全为 `- [x]`，逐条复验见下节；本轮独立重跑 SuperappGuardrailsTest 9/9、LocalAgentRuntimeTest 25/25、VlmProtocolTest 19/19、RiskHandoffChatCardUiTest 5/5、TtsReplyVisibilityAndStopUiTest 3/3、ActionChainingTest 3/3、VoiceDialogCoordinatorTest 22/22（共 86 例，0 failure/0 error/0 skipped），与 Round 2 计数一致，无恒真或 mock 被测逻辑造假绿。
- 改测方向复核：本轮无测试改动，无迁就实现的改测。全量 diff 危险模式复扫无命中（新增行 `waitNewerThan(timeoutMs)` 仅为参数名，非阈值掩盖）；相对锚点删除的旧断言沿用 Round 1 判定，均为规格要求的等价更强替代（字面 80、单卡拆分、330dp 三钮渲染）。
- 本轮新发现：0 条
- 未进表的提示：`docs/tasks/t0136_risk_handoff_classification_edges/progress.md:83`「遗留：无」一行与处置表遗留转 `t0140` 并存，沿 Round 2 口径以处置表 `:56-57` 与 `t0140` 任务正文登记为准，不立 finding。
- 总体判断：前轮两条 minor 未修但登记完整并转 `t0140`，无未解决 critical/important，九条 AC 打勾均经本轮独立复验（含重跑）成立。
- 系统性 follow-up：`t0140`（已创建登记中，不另建议新 tid）

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`SuperappGuardrailsTest.kt:184-246` 品牌子串与输入提及走真实 runtime 放行、直判对照拦截且五收款标签循环停手断言，本轮重跑 9/9 绿。
- AC-0002：TICK-VALID，re_verified。`LocalAgentRuntimeTest.kt:252-261` runtime 层与 `VlmProtocolTest.kt:229-235` 解析层在无 `risk_kind` 时均断言「受系统保护，请确认后继续」推断 SAFETY。
- AC-0003：TICK-VALID，re_verified。`SuperappGuardrailsTest.kt:351-354` 断言 SELF_APP kind 且 reply 无 home/launch，`RiskHandoffChatCardUiTest.kt:145-182` 卡片具独立状态与互斥文案、胶囊无技术指令（胶囊前缀互斥缺失见 f0002 遗留，不推翻核心）。
- AC-0004：TICK-VALID，re_verified。`RiskHandoffChatCardUiTest.kt:116-117` 历史 CONFIRM 卡断言不含「我已处理，继续」且含可执行的「重新发起任务」。
- AC-0005：TICK-VALID，re_verified。`TtsReplyVisibilityAndStopUiTest.kt:410-436` 真实 runtime 产出 CONFIRM reply 经 host 落 `handoffReason` 并断言胶囊标题 contains reply，本轮重跑 3/3 绿，未 mock 被测链路。
- AC-0006：TICK-VALID，re_verified。`LocalAgentRuntimeTest.kt:182,201-215` 长文案字面 `<= 80` 与 80 原样/81 裁为 79+「…」边界断言，`:219-227` 空白 reply 回退，`VlmProtocolTest.kt:244` 提示词「80 字」约束。
- AC-0007：TICK-VALID，re_verified。`SuperappGuardrailsTest.kt:250-268` 转账硬门禁双路断言，`LocalAgentRuntimeTest.kt:230-249` 无 reply 时当屏密码门禁优先与 thought 回退双分支。
- AC-0008：TICK-VALID，re_verified。`RiskHandoffChatCardUiTest.kt:108-141` 单卡独立渲染互斥断言并按精确状态文本断言 CONFIRM amber、SAFETY danger 配色。
- AC-0009：TICK-VALID，re_verified。`RiskHandoffChatCardUiTest.kt:216-271` 真实渲染 HANDOFF 三钮操作条并以 UNSPECIFIED 内在总宽断言不超 330dp 列宽，本轮重跑 5/5 绿；EXACTLY 子断言恒真问题见 f0001 遗留登记，不推翻核心判别力。

coverage = 9 / 9

verdict: PASS
