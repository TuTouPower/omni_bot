# Task review t0120（reviewer_focus: 代码）

- task：`t0120_risk_handoff_agent_prompt`
- spec：`docs/tasks/t0120_risk_handoff_agent_prompt/task.md`
- diff_anchor：`58f056e585fb3b936c5117cfcdfcb962a871d355`
- target：`git diff 58f056e585fb3b936c5117cfcdfcb962a871d355`
- round：1
- reviewed_at：2026-12-09T12:05:30+08:00

reviewed_scope: 84bc919a2582dd03

## Findings

### t0120_code_f0001 - 关键词子串命中被套用「收银台确认」文案，分级与文案均与真实页面不符

- 严重度：minor
- 锚点：AC-0002「按具体命中原因输出清晰自然的中文接管提示，并区分常规待确认交接样式与真实安全风险告警样式」
- 位置：`src/app/src/main/java/com/aiou/agent/agent/risk_guard.kt:87-93`、`src/app/src/main/java/com/aiou/agent/agent/risk_guard.kt:151-156`、`src/app/src/main/java/com/aiou/agent/agent/action_chaining.kt:58-65`
- 问题：`HIGH_RISK_KEYWORDS` 用 `contains` 命中任意动作文本后，统一交给 `noticeForText`；而 `noticeForText` 对「支付/付款/收银台/结算/订单/下单」固定返回 `CONFIRM` 与 `已到支付确认环节，请本人操作核对金额并完成支付后我再继续`。失败场景：日常模式在桌面/搜索页点击文案为「支付宝」的入口（`ActionChaining.textOf(TapElement("支付宝"))` → `"支付宝"`），或让助手在某聊天框输入含「我付款」的文字（`Type` 的 `textOf` 即输入文本），都会被判成 `CONFIRM`，界面显示琥珀色「待本人确认」并播报「已到支付确认环节…核对金额并完成支付」，而实际并未到达任何收银台。拦截本身是 t0125 既有关键词规则（不属于本次新增），本次改动只把原本中性的「动作含高风险关键词」换成了会误导用户阶段判断的支付确认文案，并把它归入常规交接分级。
- 建议：命中原因与文案解耦——`suspiciousText` 只做关键词拦截时保留「该步骤涉及支付/付款相关操作，已暂停，请本人确认后我再继续」这类不指认具体页面阶段的措辞；仅当模型显式 `risk_kind=confirm` 或当屏确实存在收银台/待支付语义时，才使用 `CONFIRM` 分级与收银台文案。

### t0120_code_f0002 - 模型未给 `risk_kind` 时，裸「确认」会把安全场景推断成常规交接

- 严重度：minor
- 锚点：AC-0002「区分常规待确认交接样式与真实安全风险告警样式」
- 位置：`src/app/src/main/java/com/aiou/agent/agent/risk_guard.kt:31-42`、`src/app/src/main/java/com/aiou/agent/agent/risk_guard.kt:110-113`、`src/app/src/main/java/com/aiou/agent/agent/vlm_protocol.kt:345`
- 问题：`inferFromText` 的安全词表用固定串匹配（`受保护`/`黑屏`/`防截屏` 等），确认词表含裸「确认」，且安全词优先但仅限精确子串。失败场景：模型输出 `risk=true` 但漏掉 `risk_kind`，`reply="当前页面受系统保护，请确认后继续操作"`——`受系统保护` 不含 `受保护`，随后命中「确认」→ 判为 `CONFIRM`，胶囊/卡片走琥珀色「待本人确认」，与真实 `FLAG_SECURE` 安全拦截的告警样式相反。提示词已要求模型显式给 `risk_kind`，故触发概率有限，但该回退正是 AC-0002 要求「区分」的路径。同类问题：模型回复只描述「需要验证身份后继续」等不含任何词表 token 的文本时按默认 `SAFETY`；默认保守方向正确，不是缺陷。
- 建议：安全词表补 `保护`/`系统保护`/`验证身份` 等宽口径（安全优先），确认词表去掉裸「确认」，改为「确认支付/确认付款/确认下单/核对金额」等带宾语组合；`noticeForModelRisk` 可在 `noticeForText(cleanReply)` 返回的安全型 notice 与显式 `CONFIRM` 冲突时以安全型为准并记一条日志，便于后续回归。

### t0120_code_f0003 - 自身界面防自噬门禁被包装成安全停手，卡片主标题变成面向模型的技术指令

- 严重度：minor
- 锚点：行为缺陷（非 AC-0002 列举的五类硬门禁，属可恢复门禁）
- 位置：`src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt:107-121`、`src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt:311-322`、`src/app/src/main/java/com/aiou/agent/ui/chat_stream_renderer.kt:604-611`、`:998-1003`
- 问题：`BlockRecoverable`（`terminalStatus=STATUS_BLOCKED_RISK`，仅「禁止对助手自身界面执行动作」一处）在达到 `stuckThreshold` 时现在把 `outcome.feedbackMessage` 塞进 `reply`，并按词表推断出 `SAFETY`。该 `feedbackMessage`（`action_guardrails.kt:124`）是写给模型的纠偏指令：「已拦截对本助手自身界面的动作：禁止操作自身按钮或设置项，仅允许 home 回桌面或 launch 切往目标应用」。结果：任务卡片主标题、胶囊 `handoffReason`、以及 `buildCardNoteDetail` 的「安全风险：…为保护你的账户与隐私…」全部改用这条技术文案——含英文 `home`/`launch`，且与「账户与隐私」无关；改动前卡片标题是「${goal} · 已停手待本人操作」，技术原因只出现在备注里。频次低（需连续两次自噬拦截），但用户可见。
- 建议：为可恢复门禁单独提供面向用户的自然文案（如「我停在了欧宝自己的界面，请回到目标应用后点『我已处理，继续』」），`reply` 只放用户向文案，`reason` 保留技术原因供日志/备注；或将自身界面拦截排除在 `RiskHandoffKind` 分级之外（`handoffKind=null`）。

### t0120_code_f0004 - 历史停手卡片的具体提示语要求点击只存在于实时会话条上的按钮

- 严重度：minor
- 锚点：行为缺陷（历史卡片措辞与可操作控件不一致）
- 位置：`src/app/src/main/java/com/aiou/agent/ui/chat_stream_renderer.kt:998-1006`、`:239-256`
- 问题：`buildCardNoteDetail` 对 `CONFIRM` 停手记录固定输出「处理完成后点「我已处理，继续」，我会核对当前页面并完成收尾。」，但该文案挂在**每一条**已落盘的任务卡上；「我已处理，继续」按钮只存在于 `liveSession.phase == HANDOFF` 的操作条，用户收起会话、重启 App 或隔天翻历史后，卡片仍要求点击一个不存在的按钮。
- 建议：按 `record` 是否仍是当前会话区分措辞——历史记录改为陈述式（「已停在该确认页，等你本人在欧宝里继续收尾」），实时态才给按钮指引；或在卡片上直接渲染该恢复按钮。

## 结论

- 本轮新发现：4 条（全部 minor）
- 未进表的提示：
    - 文件过大（本 task 仍净增，按规则仅在结论提示）：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 1919 行（+8，≥800）、`src/app/src/main/java/com/aiou/agent/ui/chat_stream_renderer.kt` 1139 行（+76，≥800）、`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1824 行（+1，≥800）、`src/app/src/main/java/com/aiou/agent/agent/vlm_protocol.kt` 793 行（+7，≥400）、`src/app/src/main/java/com/aiou/agent/service/edge_capsule_overlay.kt` 710 行（+33，≥400）。均为既有超大单文件，本 task 只做局部增量；若继续在这些文件堆逻辑建议后续拆分。
    - 圈复杂度：`risk_guard.kt` 的 `notice()` 近似 CC≈11、`noticeForText()` 近似 CC≈15（含 `||` 短路计入），均属无嵌套的「关键词 → 固定文案」纯分发表，按规则排除，不进 finding 表；若后续继续加词表建议改为数据表驱动。
    - 范围外观察：① 胶囊 SAFETY 态仅边框/圆点/标题转红，主按钮「我已处理，继续」仍是琥珀色，视觉上与「待本人确认」按钮同色，不影响功能；② 单聊卡片新增的「返回欧宝」在 `MainActivity` 内只执行 `fullScroll`，「返回欧宝」语义空转（用户本来就在欧宝），该按钮主要价值在胶囊；③ 旧历史无 `handoff_kind` 且 `blockedReason` 不含任何词表 token（如旧的「动作含高风险关键词」「模型标记高风险」）时，`recordHandoffKind` 默认推断为 `SAFETY`，方向保守、可接受，但旧支付类记录会被展示成「安全风险已停手」而非「待本人确认」。
    - 三项操作与跳转：胶囊与单聊卡片均保留「我已处理，继续 / 返回欧宝 / 收起」，停手动作本身不 `startActivity`、不切页，`resumeAfterStopOrHandoff` 只在用户点击后继续任务，符合「不强制跳页」；t0125 关闭态兜底仍在（`agent_observation_runtime.kt:120-128` 锁屏先于 `riskGuardEnabled` 判定，`risk_guard_toggle_test.kt` 既有用例覆盖）。
- 总体判断：分级交接在模型 `risk`/`reply`/`risk_kind`、端侧硬门禁、TTS、胶囊、单聊卡片与历史持久化（`handoff_kind` 落盘 + 旧记录推断）全链路真实贯通，80 字裁剪边界正确（`take(79)` + `…`，≤81 字截断后长度 80），AC-0003 提示词开/关两态隔离正确；旧断言替换有 AC-0002 明文依据且新断言更具体，无死代码（`reason`/`evaluate`/`clampMessage`/`effectiveHandoffKind` 均有引用），未发现越界改动。剩余问题均为文案/启发式分级与历史卡片措辞层面的 minor，不阻断。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`vlm_protocol.kt:313-352` 解析 `risk_kind`（兼容 `handoff_kind`/`risk_type`）并在 `risk` 分支保留 `reply`；`local_agent_runtime.kt:232-247` 经 `RiskGuard.noticeForModelRisk` 透传并按需裁剪；`standalone_agent_host.kt:1424-1441` 写入 `LiveSessionState.handoffReason/handoffKind`，`local_agent_controller.kt:31-45` 写入 `TaskRecord.reply/handoffKind`；胶囊 `edge_capsule_overlay.kt:400-434` 与卡片 `chat_stream_renderer.kt:604-611` 直接渲染该文案与「待本人确认」。定向 JVM 单测 `VlmProtocolTest`(18)、`LocalAgentRuntimeTest`(21)、`RiskHandoffChatCardUiTest`(3)、`TtsReplyVisibilityAndStopUiTest`(2) 全部通过。
- AC-0002：TICK-VALID，re_verified。`risk_guard.kt:60-122` 对锁屏/来电/`FLAG_SECURE`/密码框/允许清单/删除/支付/转账分别产出具体原因与 `SAFETY`/`CONFIRM` 分级；`chat_stream_renderer.kt:981-1003`（RED vs AMBER、安全/待确认标题）与 `edge_capsule_overlay.kt:87-163,426-432`（红 vs 琥珀）实现样式区分；`ChatStreamRenderer` HANDOFF 操作条（`chat_stream_renderer.kt:239-256`）与胶囊 HANDOFF（`edge_capsule_overlay.kt:212-238,311-336`）均保留「我已处理，继续 / 返回欧宝 / 收起」。`SuperappGuardrailsTest`(7)、`RiskGuardToggleTest`(9)、`RiskHandoffChatCardUiTest`(3)、`TtsReplyVisibilityAndStopUiTest`(2) 全部通过；`noticeForText` 的个别关键词文案问题见 f0001/f0002（不影响五类门禁的 kind/原因主链路）。
- AC-0003：TICK-VALID，re_verified。`prompt_assembler.kt:42-43,74-83` 仅在 `riskGuardEnabled` 时注入 `risk_kind` 字段与收银台/待付款/最终确认交接指令，关闭分支只写「不再主动停手」；运行时 `local_agent_runtime.kt:232` 的 `decision.risk` 检查与 `agent_observation_runtime.kt:127` 均以 `riskGuardEnabled` 为前提，锁屏兜底保留。`VlmProtocolTest` 提示词开/关用例与 `RiskGuardToggleTest` 关闭态放行/锁屏兜底用例均通过。

coverage = 3 / 3

verdict: PASS

## Round 2 (2026-12-09T12:15:13+08:00)

reviewed_scope: b06d3fae13c069c8

### 前轮 finding 复核

以下结论均以相对 `58f056e585fb3b936c5117cfcdfcb962a871d355` 的 worktree diff 与源码为准，不采信处置表自述。当前实现源码相对 Round 1 未变，仅 `RiskHandoffChatCardUiTest.kt` 的宽度断言在 Round 1 test 轴之后修改、`t0136` 新建与处置表更新。

- `t0120_code_f0001`：仍存在。`src/app/src/main/java/com/aiou/agent/agent/risk_guard.kt:87-93` 的关键词子串命中仍交给 `noticeForText`，`:151-156` 对「支付/付款/收银台/结算/订单/下单」仍固定返回 `CONFIRM` 与「已到支付确认环节…」。progress 处置为 minor 遗留，指向 `t0136`；`docs/tasks/t0136_risk_handoff_classification_edges/task.md` 背景条目 1 明确覆盖该场景（`TapElement("支付宝")`、输入含「付款」）。转出成立，非本轮 blocker。
- `t0120_code_f0002`：仍存在。`risk_guard.kt:31-42` 的安全词表仍不含「受系统保护」等宽口径，`CONFIRM_TOKENS` 仍含裸「确认」，`:110-112` 在模型漏 `risk_kind` 时仍先按文案推断。`t0136` 背景条目 2 明确覆盖「裸『确认』覆盖安全场景」的修复目标。minor 遗留成立，非本轮 blocker。
- `t0120_code_f0003`：仍存在。`src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt:100-120` 对 `BlockRecoverable` 且 `terminalStatus=STATUS_BLOCKED_RISK` 仍将 `outcome.feedbackMessage` 写入 `reply` 并经 `inferFromText` 归为 `SAFETY`；`:124` 的自身界面技术指令仍会进入卡片主标题/胶囊原因。`t0136` 背景条目 3 覆盖「自身界面防自噬需独立 kind 或用户化文案」。minor 遗留成立，非本轮 blocker。
- `t0120_code_f0004`：仍存在。`src/app/src/main/java/com/aiou/agent/ui/chat_stream_renderer.kt:997-1004` 的 `buildCardNoteDetail` 对历史 `CONFIRM` 记录仍输出「点『我已处理，继续』」，而该按钮只存在于实时会话条（`:237-256`）。`t0136` 背景条目 4 覆盖「历史卡片操作与文案一致」。minor 遗留成立，非本轮 blocker。

`t0136` 目标核实：`.repo_template/scripts/task.py show t0136` 存在，状态 `draft`，`task.md` 背景条目 1~4 与 `t0120_code_f0001`~`f0004` 一一对应；`progress.md` Round 1 处置表四个 finding 均登记为 `遗留`→`t0136`。目标存在且条目覆盖成立。注意 `t0136` 当前只有背景区、无契约区，promote 时需补齐 AC 与可测试性声明；属后续 task 的创建期工作，不影响本轮 code verdict。

### 本轮新发现

无。源码相对 Round 1 未变，逐条重扫模型 `risk`/`reply`/`risk_kind` 解析、硬门禁提示、TTS 透传、胶囊/卡片分级与持久化链路，未发现新增 critical / important 缺陷。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`src/app/src/main/java/com/aiou/agent/agent/vlm_protocol.kt:342-351` 在 `risk=true` 分支保留 `reply` 并按显式 `risk_kind` 或文案推断分级；`local_agent_runtime.kt:232-247` 经 `RiskGuard.noticeForModelRisk` 透传并裁剪；`standalone_agent_host.kt:1424-1443` 把 `reply` 写入 `handoffReason` 且 CONFIRM 用「待本人确认」；胶囊 `edge_capsule_overlay.kt:428-432` 与卡片 `chat_stream_renderer.kt:603-610` 直接展示该文案；全库已无「检测到高风险，已暂停，请本人操作」「模型标记高风险」硬编码。
- AC-0002：TICK-VALID，re_verified。`risk_guard.kt:60-95` 对来电、锁屏、`FLAG_SECURE`、密码框、允许清单外、关键词命中分别给出具体中文原因与 `SAFETY`/`CONFIRM`；`agent_observation_runtime.kt:102-124` 与 `agent_action_chain.kt:88-120` 将原因/分级写入 `RunResult`；`chat_stream_renderer.kt:978-1009` 与 `edge_capsule_overlay.kt:84-163,311-336` 实现红/琥珀分级样式，卡片与胶囊 HANDOFF 均保留「我已处理，继续 / 返回欧宝 / 收起」。关键词子串与推断边界问题见遗留 `f0001`/`f0002`，不改变五类硬门禁主链路。
- AC-0003：TICK-VALID，re_verified。`prompt_assembler.kt:42-43,74-82` 仅在 `riskGuardEnabled` 时注入 `risk_kind` 字段与收银台/待付款交接指令，关闭分支明确不主动停手；`local_agent_runtime.kt:232` 的模型 `risk` 检查以 `config.riskGuardEnabled` 为前提，`agent_observation_runtime.kt:118-126` 关闭态仅保留锁屏/DEV_TEST 围栏兜底，与 `t0125` 既有安全底线一致。

coverage = 3 / 3

### 未进表的提示

- 本轮源码未变，Round 1 的文件过大与 `RiskGuard` 圈复杂度提示沿用，无新增命中；不在本轮重复列表。
- 本环境缺少 Java 运行时，未能重跑 JVM/Robolectric 单测；本轮以源码静态核对为准，Round 1 的定向单测运行记录作为辅助证据。
- `t0136` 尚为 `draft` 且 `task.md` 仅背景条目，promote 时需补契约区（见上「前轮 finding 复核」）。

verdict: PASS
