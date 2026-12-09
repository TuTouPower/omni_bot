# Task review t0136（reviewer_focus: 代码）

- task：`t0136_risk_handoff_classification_edges`
- spec：`docs/tasks/t0136_risk_handoff_classification_edges/task.md`
- diff_anchor：`fda63f7ca786b63287ce6f486b2de145132992d2`
- target：`git diff fda63f7ca786b63287ce6f486b2de145132992d2`
- round：1
- reviewed_at：2026-12-09T20:02:12+08:00

reviewed_scope: 607cd03d952ba178

## Findings

### t0136_code_f0001 - 支付/转账词边界漏放行真实收款场景（付款码、转账至、支付方式/金额等）

- 严重度：important
- 锚点：行为缺陷 — TapElement("付款码") 等标签旧版 PAUSE、新版放行执行，付款码页二维码将进入观察帧；口径锚 AC-0001「判定按词边界/场景化结果执行」与 spec「仅收敛子串误命中、不得漏判真实支付确认页」
- 位置：`src/app/src/main/java/com/aiou/agent/agent/risk_guard.kt:165`、`src/app/src/main/java/com/aiou/agent/agent/risk_guard.kt:173-195`
- 问题：`containsCommitKeyword` 仅认串尾、后缀首字集 `页/面/确/成/完/订/环/界/流/台/给/到/向/购`、数字或非字母续接，其余汉字续接一律放行。按下标记数复刻现行判定（与源码逐字对照）核验：`付款码`（码）、`支付码`、`转账至银行卡`（至）、`转账汇款`（汇）、`支付方式`（方）、`支付金额¥100`（金）、`付款金额`、`支付详情`（详）、`付款单`（单）、`支付账户`（账）均为 `isTransferCommit=false ∧ isPaymentCommit=false`，而旧 `HIGH_RISK_KEYWORDS` 子串判定（支付/转账/付款）全部 PAUSE。失败场景：模型发出 `TapElement("付款码")`，经 `src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt:191` 以 textOf 挂 suspiciousText 过 checkRiskPause 放行后直接执行，打开付款码界面、码图进入 observer 帧/VLM；`转账至银行卡`/`转账汇款` 同样放行进入转账流程（后续「确认转账」串尾tap仍拦，故未达 critical）。对照组无破坏：`支付宝`、`付款后联系我` 放行（合 AC-0001 具名例），`确认支付`、`转账100元`、`支付密码确认`（密码分支 SAFETY）仍拦；独立重跑 SuperappGuardrailsTest 9/9、LocalAgentRuntimeTest 25/25、ActionChainingTest 3/3、SystemIntentTest 4/4、RiskGuardToggleTest 全绿，旧拦截用例未破。漏放行是新增类，非旧用例回归。
- 建议：扩充场景后缀首字（至少 方/金/码/至/汇/单/详/结/账/中），或改为「场景短语白名单 + 续接黑名单（宝/后/记录…）」；补 `付款码`、`转账至银行卡`、`支付方式`、`支付金额` 场景标签断言用例锁住。

### t0136_code_f0002 - Type 描述文本与删除/密码子串残留过拦（安全方向）

- 严重度：minor
- 锚点：AC-0001 残留口径（过拦均为安全方向，不构成偏航阻断）
- 位置：`src/app/src/main/java/com/aiou/agent/agent/risk_guard.kt:125-134`、`src/app/src/main/java/com/aiou/agent/agent/risk_guard.kt:177`、`src/app/src/main/java/com/aiou/agent/agent/risk_guard.kt:189-195`、`src/app/src/main/java/com/aiou/agent/agent/action_chaining.kt:58-65`
- 问题：（1）`textOf(Type)` 只取文本不区分动作类型，Type 恰输「付款」一词时串尾命中 CONFIRM，与按钮标签「付款」不可区分，搜索/备忘类输入被误停；（2）`删除`/`密码` 仍为 noticeForText 子串判定，Type 含「删除说明」「密码提示」类描述文本被 SAFETY 误停；（3）`收银台`/`提交订单`/`确认订单` 全文子串命中，描述性输入文本被 CONFIRM 误停（旧门禁下 订单/收银台 不在 HIGH_RISK 清单、gate 放行，现收紧）；（4）判定只看后随字符不看前置否定，`取消支付`/`放弃付款` 串尾仍拦。按 AC 口径：AC-0001 具名例（`TapElement("支付宝")`、输入「付款后联系我」）已满足，残留全为安全方向过拦，旧拦截用例（`支付密码确认`→SAFETY、`确认转账100元`→CONFIRM）经独立重跑保持绿，不判偏航；删除/密码保留子串合既有 SAFETY 硬门禁语义（非范围不改变分级语义），建议在注释记明豁免理由。
- 建议：textOf 按动作类型分流——Type 文本仅在提交短语/密码删除场景拦截、纯输入内容豁免单关键词支付边界；或至少对 Type 且文本恰等于单个支付关键词时豁免。删除/密码子串保留须留注释说明安全优先理由。

### t0136_code_f0003 - SELF_APP 配色与 CONFIRM 同色、仅文案区分

- 严重度：minor
- 锚点：AC-0003 独立分级呈现完整性（配色维度）
- 位置：`src/app/src/main/java/com/aiou/agent/service/edge_capsule_overlay.kt:91-95`、`src/app/src/main/java/com/aiou/agent/service/edge_capsule_overlay.kt:129-133`、`src/app/src/main/java/com/aiou/agent/service/edge_capsule_overlay.kt:152-156`、`src/app/src/main/java/com/aiou/agent/ui/chat_stream_renderer.kt:240-247`、`src/app/src/main/java/com/aiou/agent/ui/chat_stream_renderer.kt:984`
- 问题：胶囊边框/圆点/标题色三处、实时会话条主按钮、卡片变体均以「SAFETY 红、其余 amber」二分，SELF_APP 与 CONFIRM 同色，仅靠「自身界面」文案区分。按 AC-0003 口径核查：独立 kind 已全链路落地（枚举与 wire `self_app` 往返 `src/app/src/main/java/com/aiou/agent/agent/agent_state.kt:61`、`risk_guard.kt:29`；门禁携带 kind/userMessage `action_guardrails.kt:122-131`；两终态路径 reply=userMessage `agent_action_chain.kt:117`、`local_agent_runtime.kt:320`；host stepText `standalone_agent_host.kt:1634-1637`；胶囊标题 `edge_capsule_overlay.kt:433-434`；卡片状态/注脚 `chat_stream_renderer.kt:607-609,993-1012`），且无 home/launch 泄漏到卡片/胶囊/终态 reply（home/launch 仅存于模型观察提示 `vlm_protocol.kt:223-224` 与系统提示词）——AC-0003 本身满足、不判偏航，配色同色属一致性 minor。
- 建议：SELF_APP 给独立色（或在蓝图/说明明记同色靠文案），并补胶囊配色断言；若维持同色，结论段记明为有意降级。

### t0136_code_f0004 - 死子句与冗余字段（isDigit 子句、userMessage 同值重复、重复 Regex 编译）

- 严重度：minor
- 锚点：行为缺陷（代码质量，无行为影响）
- 位置：`src/app/src/main/java/com/aiou/agent/agent/risk_guard.kt:167`、`src/app/src/main/java/com/aiou/agent/agent/risk_guard.kt:180`、`src/app/src/main/java/com/aiou/agent/agent/action_guardrails.kt:81-82`、`src/app/src/main/java/com/aiou/agent/agent/action_guardrails.kt:127-129`
- 问题：（1）`next.isDigit() || !next.isLetter()` 前者被后者完全包含（数字非字母），死子句；（2）`BlockRecoverable.userMessage` 唯一赋值处与 `feedbackMessage` 同值，用户/模型文案本轮未分叉，两终态站点的 `userMessage ?: feedbackMessage` 兜底永假冗余；（3）`cleanForCommitCheck` 每次调用编译 Regex，且同一 noticeForText 路径 isTransferCommit + isPaymentCommit 重复 clean 两次（低频动作路径，仅浪费）。
- 建议：删 isDigit 子句；userMessage 与 feedbackMessage 二选一或注释分工待分叉点；Regex 提为常量、clean 结果在 transfer/payment 间复用。

## 结论

- 本轮新发现：4 条（important 1、minor 3）
- 未进表的提示：文件过大（结论段提示，不进 finding 表）：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 2133 行（本 task 净增仅可见性与 when 分支）、`src/app/src/main/java/com/aiou/agent/ui/chat_stream_renderer.kt` 1148 行、`src/app/src/main/java/com/aiou/agent/service/edge_capsule_overlay.kt` 712 行均超阈值且本 task 有净增，无单文件硬约束说明，建议后续拆分；圈复杂度手算 `noticeForText` ≈10（新增系统保护分支后达提示线），平直 when 无观测缺陷，仅建议拆安全分支；`clampMessage` 代理对拆分与 take 后 trimEnd 使长度 \<80 的边角为既存逻辑（diff 未触裁剪逻辑，80/81 BMP 字面断言成立）；`inferFromText` 永不返回 SELF_APP，kind 缺失时 SELF_APP 文案回退 SAFETY（fail-safe，生产路径 kind 恒显式携带）；7 视角已扫：安全（外部文本仅作关键词判定、无注入/落盘面，f0001 为门禁漏放行非注入面）、正确性（空值/空白 reply 回退链完整）、契约（无公开签名/配置键破坏性变更，wire 新增 `self_app` 向后兼容 null 回退）、性能（无嵌 N+1，f0004 仅重复编译）、架构（无越界文件，14 文件全在 spec 范围内）、健壮性（无空 catch/吞错）、文档一致性（无范围外顺手改动）
- 总体判断：FAIL（t0136_code_f0001 漏放行真实收款场景未解决）；除 f0001 外，缺 risk_kind 安全优先、SELF_APP 独立分级全链路无 home/launch 泄漏、历史卡注脚语义、80 字边界实现均经独立重跑定向套件（SuperappGuardrails/LocalAgentRuntime/VlmProtocol/ActionChaining/SystemIntent/RiskGuardToggle/RiskHandoffChatCardUi/TtsReplyVisibility 全绿）核实成立
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。具名例 TapElement("支付宝")、Type「付款后联系我」放行且「确认支付」正向对照拦截，独立重跑 SuperappGuardrailsTest 9/9 全绿（f0001 为具名例之外场景漏放行，另行 blocking）
- AC-0002：TICK-VALID，re_verified。「受系统保护，请确认后继续」无 risk_kind 推断 SAFETY，inferFromText 安全令牌优先（risk_guard.kt:33-44），VlmProtocol 与 LocalAgentRuntime 用例绿
- AC-0003：TICK-VALID，re_verified。SELF_APP 独立 kind 全链路落地、卡片/胶囊/终态 reply 均无 home/launch（门禁→终态→host→卡片/胶囊逐点核查，home/launch 仅模型观察提示）
- AC-0004：TICK-VALID，re_verified。历史 CONFIRM/SELF_APP 卡注脚改为「重新发起任务」可执行口径、不再指向实时会话条按钮（chat_stream_renderer.kt:1004-1012），单卡用例绿
- AC-0005：TICK-VALID，re_verified。真实 LocalAgentRuntime 产出 CONFIRM reply → host 落 LiveSessionState.handoffReason → 胶囊标题含 reply 链路用例绿（standalone_agent_host.kt:1626,1642）
- AC-0006：TICK-VALID，re_verified。clampMessage 80 字原样/81 字裁 79+省略号字面断言绿，提示词含「80 字」（prompt_assembler.kt:77），空白 reply 回退用例绿
- AC-0007：TICK-VALID，re_verified。「转账」硬门禁运行时+直判双用例绿；无 reply 时当屏快照门禁优先于 thought、快照干净回退 thought 双分支绿（risk_guard.kt:114-115）
- AC-0008：TICK-VALID，re_verified。CONFIRM/SAFETY 单卡独立渲染互不含对方状态文案，状态色 amber/danger 断言绿
- AC-0009：TICK-VALID，re_verified。HANDOFF 三按钮同屏渲染、330dp 列宽下子行不溢出且三钮总宽不超限用例绿，renderer 布局本 task 无回归改动

coverage = 9/9

verdict: FAIL

## Round 2 (2026-12-09T20:09:28+08:00)

reviewed_scope: 57d579e9eaf408fc

### 前轮 finding 复核

- t0136_code_f0001：已消除（阻断项）。`COMMIT_SUFFIX_FIRST_CHARS` 补 `码/至/汇/方/金/人/户`（`risk_guard.kt:165-169`，含注释枚举付款码/转账至银行卡/转账汇款/支付方式/支付金额/付款人场景）；`SuperappGuardrailsTest` 五标签直判用例锁定 `付款码`、`转账至银行卡`、`转账汇款`、`支付方式`、`支付金额` 均触发停手（`SuperappGuardrailsTest.kt` 品牌子串用例内新增循环断言）。独立复算现行词边界判定：五标签及 `支付码`、`付款金额¥100`、`付款人` 均为触发，与旧子串门禁一致；对照组 `支付宝`、`付款后联系我` 仍放行（AC-0001 具名例不回归），`确认支付`、`转账100元` 仍拦。Round 1 的高敏感驱动（付款码码图进观察帧、转账至/汇款进入转账流程）已关闭，后续「确认转账/确认支付」串尾拦截不变。残留长尾见本轮 f0005（minor，不阻断）。
- t0136_code_f0002：同意遗留转 `t0140`。过拦残留（Type 恰输「付款」、删除/密码子串、收银台/提交订单全文子串）均为安全方向、Round 1 已判 minor 非偏航；`t0140` 背景第 1 条明确承接「需按短标签语境收敛」，处置表记遗留+t0140 与现行代码一致（`risk_guard.kt:125-134,196-197` 子串判定未变）。非阻断，终审不因未修 minor 判 FAIL。
- t0136_code_f0003：同意遗留转 `t0140`。SELF_APP 与 CONFIRM 同色仅文案区分属一致性 minor，AC-0003 独立 kind 与无 home/launch 泄漏Round 1 已核实成立；`t0140` 背景第 2 条承接三色同步（胶囊三处+会话条+卡片变体）。非阻断。
- t0136_code_f0004：部分修复+残留同意转 `t0140`。`isDigit()` 死子句已删，现 `risk_guard.kt:184` 仅 `next in COMMIT_SUFFIX_FIRST_CHARS || !next.isLetter()`，死子句消除（`t0140` 背景第 3 条亦记明「已在 t0136 修复」）。残留两项经核仍在：`BlockRecoverable.userMessage` 唯一赋值处与 `feedbackMessage` 同值（`action_guardrails.kt:81-82,127-129`），`cleanForCommitCheck` 每次调用编译 `Regex("\\s+")` 且 transfer/payment 两路重复 clean（`risk_guard.kt:171,190-198`）。均为 minor 代码质量、无行为影响，`t0140` 第 3 条明确承接，同意遗留。

### t0136_code_f0005 - 提交场景后缀长尾残留（支付详情/付款单/支付账户/结算中续接仍放行）

- 严重度：minor
- 锚点：行为缺陷（AC-0001 长尾覆盖，非具名例；Round 1 f0001 建议清单中未补部分）
- 位置：`src/app/src/main/java/com/aiou/agent/agent/risk_guard.kt:165-169,177-188`
- 问题：独立按现行 `containsCommitKeyword` 复算（与源码逐字对照）：`支付详情`（详）、`付款单`（单）、`支付账户`/`付款账户`（账）、`结算中`（中）均为 `isTransferCommit=false ∧ isPaymentCommit=false` 放行，而旧子串门禁（支付/付款/结算）全部停手。Round 1 f0001 建议清单含单/详/账/中，本轮修复补 码/至/汇/方/金/人/户 未含此四字；`progress.md` 处置注记「付款人/账户」中「账户」续接首字为账而非户，`付款账户`/`支付账户` 实际仍漏（`户` 仅在关键词后直接接户时生效）。定级 minor 而非阻断的依据：残留四标签均为非提交中间页（详情/单据/账户/加载中），不执行付款且下游「确认支付/立即支付」串尾/场景后缀拦截不变，无码图进帧或进入转账流程的高敏感驱动（高敏感项已由本轮修复关闭）；AC-0001 具名例（`TapElement("支付宝")`、输入「付款后联系我」）放行与正向拦截对照成立。属词边界白名单固有长尾/覆盖扩展，按阻断硬阈值判 minor。
- 建议：补 `详/单/账/中` 并加四标签直判用例，或转 `t0140` 与 f0002 短标签语境收敛一并处理（天平：补四字成本低，建议在本 task 后续或 t0140 落地时锁定）；同时修正处置注记「账户」口径为「账续接未覆盖」。

## 结论

- t0136_code_f0001 已消除；f0002/f0003 遗留转 t0140、f0004 部分修复（isDigit 死子句已删）残留转 t0140，均经 diff/代码核实，与 t0140 背景条目 1~3 对应，非阻断。
- 本轮新发现：1 条（minor 1，t0136_code_f0005）；无新增 critical/important。
- 未进表的提示：文件过大（结论段提示，不进 finding 表，沿 Round 1 口径）：`standalone_agent_host.kt`、`chat_stream_renderer.kt`、`edge_capsule_overlay.kt` 超阈值且本轮无新增膨胀；圈复杂度 `noticeForText`/`containsCommitKeyword` 无新增分支致缺陷；7 视角已扫：安全（外部文本仅作关键词判定、无注入/落盘面，后缀扩集仅扩大拦截面）、正确性（空值/空白回退链未变）、契约（无公开签名/配置键破坏性变更，wire `self_app` 向后兼容）、性能（Regex 重复编译属 f0004 残留 minor，低频动作路径）、架构（无越界文件）、健壮性（无空 catch/吞错）、文档一致性（f0005 中处置注记「账户」口径与代码不符，已在 finding 记明）。
- 独立重跑证据：`SuperappGuardrailsTest`+`LocalAgentRuntimeTest` 定向单测 BUILD SUCCESSFUL（0 failures/0 errors），五标签直判、转账硬门禁、品牌子串放行用例全绿；词边界复算（五标签触发、具名例放行、长尾四标签放行）与源码逐字一致。
- 总体判断：PASS（唯一阻断项 f0001 已消除；f0002~f0004 为已转 t0140 的 minor，f0005 为本轮新 minor，均不阻断）。
- 系统性 follow-up：`t0140_risk_handoff_overblock_and_selfapp_color`（承接 f0002/f0003/f0004 残留，建议并入 f0005 长尾四字）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。具名例 `TapElement("支付宝")`、Type「付款后联系我」放行且「确认支付」正向拦截，新增五标签（付款码/转账至银行卡/转账汇款/支付方式/支付金额）直判停手锁定，SuperappGuardrailsTest 重跑绿（risk_guard.kt:165-188）；残留长尾四标签另记 f0005 minor，不影响具名例判定
- AC-0002：TICK-VALID，re_verified。「受系统保护，请确认后继续」无 risk_kind 推断 SAFETY（risk_guard.kt:33-44,135-139），定向套件重跑绿
- AC-0003：TICK-VALID，re_verified。SELF_APP 独立 kind 全链路、无 home/launch 泄漏（Round 1 逐点核查结论本轮无回归改动，action_guardrails.kt:122-131）
- AC-0004：TICK-VALID，re_verified。历史卡注脚「重新发起任务」口径、不再指向实时会话条按钮（chat_stream_renderer.kt:1004-1012，Round 1 核查后无回归）
- AC-0005：TICK-VALID，re_verified。RunResult.reply → LiveSessionState.handoffReason → 胶囊标题含 reply 链路用例绿（LocalAgentRuntimeTest 重跑绿）
- AC-0006：TICK-VALID，re_verified。80/81 字面边界、空白 reply 回退、提示词「80 字」断言绿（Round 1 核查后裁剪逻辑未触）
- AC-0007：TICK-VALID，re_verified。「转账」硬门禁运行时+直判用例绿；无 reply 当屏门禁优先/回退双分支绿（risk_guard.kt:114-115）
- AC-0008：TICK-VALID，re_verified。CONFIRM/SAFETY 单卡独立断言与状态色断言绿（Round 1 核查后无回归）
- AC-0009：TICK-VALID，re_verified。HANDOFF 三按钮+330dp 列宽不溢出用例绿（Round 1 核查后布局无回归）

coverage = 9/9

verdict: PASS

## Round 3 (2026-12-09T20:15:07+08:00)

reviewed_scope: ce86527e16e56ce0

### 前轮 finding 复核

- t0136_code_f0001：已消除，维持 Round 2 结论。本轮源码与 Round 2 一致：`COMMIT_SUFFIX_FIRST_CHARS` 含 `码/至/汇/方/金/人/户`（`src/app/src/main/java/com/aiou/agent/agent/risk_guard.kt:165-169,184`），`SuperappGuardrailsTest` 五标签（付款码/转账至银行卡/转账汇款/支付方式/支付金额）直判用例在 `src/app/src/test/java/com/aiou/agent/agent/SuperappGuardrailsTest.kt:239`，本轮重跑绿；具名例 `支付宝`、`付款后联系我` 放行（`SuperappGuardrailsTest.kt:185-223`）不回归。
- t0136_code_f0002：同意遗留转 `t0140`，非阻断 minor。`progress.md` Round 1 处置表记遗留 `t0140`，`docs/tasks/t0140_risk_handoff_overblock_and_selfapp_color/task.md:7` 第 1 条承接短标签语境收敛，与现行子串过拦残留（`risk_guard.kt:125-134,196-197`）一致；过拦均为安全方向。
- t0136_code_f0003：同意遗留转 `t0140`，非阻断 minor。SELF_APP 与 CONFIRM 同色仅文案区分，AC-0003 独立 kind 与无 home/launch 泄漏已核实成立；t0140 背景第 2 条（`docs/tasks/t0140_risk_handoff_overblock_and_selfapp_color/task.md:8`）承接三色同步。
- t0136_code_f0004：同意遗留转 `t0140`，非阻断 minor。`isDigit()` 死子句已删（`risk_guard.kt:184` 仅场景后缀集与非字母分支）；残留 `userMessage` 同值重复与 `Regex` 重复编译经 t0140 背景第 3 条（`docs/tasks/t0140_risk_handoff_overblock_and_selfapp_color/task.md:9`）承接，无行为影响。
- t0136_code_f0005：同意遗留转 `t0140`，非阻断 minor。本轮复算现行 `containsCommitKeyword`（`risk_guard.kt:165-169,177-188`）仍放行 `支付详情`/`付款单`/`支付账户`/`结算中`（后缀首字详/单/账/中未入场景集），均为非提交中间页、下游确认支付/确认转账拦截不变，无码图进帧或进入转账流程的高敏感驱动；`progress.md` Round 2 处置表记遗留 `t0140`，t0140 背景第 6 条（`docs/tasks/t0140_risk_handoff_overblock_and_selfapp_color/task.md:12`）明确承接长尾四字，处置与代码一致。

### 本轮范围复核

- reviewed_scope 按当前 worktree 重算为 `ce86527e16e56ce0`，与本轮注入指纹一致；相对 Round 2 scope 的变化来源为 `docs/specs/standalone_voice_assistant.md:4` front matter `tasks` 末尾登记 `t0136` 与 `progress.md:87` 长期文档闭环行（specs_index），源码与测试文件无新增改动。
- AC 打勾复核：`task.md:39-47` AC-0001~AC-0009 共 9 条全部为 `- [x]`，逐条以当前代码与本轮重跑测试复验（见下），无空壳打勾。

## 结论

- 本轮新发现：0 条；无新增 critical / important，阻断 finding 数为 0。
- 未进表的提示：沿 Round 1/2 口径，文件过大（`standalone_agent_host.kt`、`chat_stream_renderer.kt`、`edge_capsule_overlay.kt` 超阈值且本轮无新增膨胀）与圈复杂度仅作结论段提示；7 视角已扫：安全（外部文本仅作关键词判定，后缀扩集仅扩大拦截面）、正确性（空值/空白回退链未变）、契约（无公开签名/配置键破坏性变更，wire `self_app` 向后兼容）、性能（Regex 重复编译属 f0004 残留 minor，低频动作路径）、架构（无越界文件）、健壮性（无空 catch/吞错）、文档一致性（spec front matter 登记与 progress 闭环行与交付内容一致）。
- 独立重跑证据：本轮运行 `:app:testDebugUnitTest` 定向五套件（SuperappGuardrailsTest、LocalAgentRuntimeTest、VlmProtocolTest、RiskHandoffChatCardUiTest、TtsReplyVisibilityAndStopUiTest）两批均 BUILD SUCCESSFUL（0 failures）；词边界复算与 `risk_guard.kt:165-188` 源码逐字一致。
- 总体判断：PASS（唯一阻断项 f0001 已消除；f0002~f0005 为已转 t0140 的 minor，不阻断；9 条 AC 打勾全部成立）。
- 系统性 follow-up：`t0140_risk_handoff_overblock_and_selfapp_color`（承接 f0002/f0003/f0004 残留与 f0005 长尾四字，以及 test 轴两条 minor）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`支付宝` 与「付款后联系我」放行（`SuperappGuardrailsTest.kt:185-223`）、五收款标签直判停手（`SuperappGuardrailsTest.kt:239`，`risk_guard.kt:165-188`），本轮 SuperappGuardrailsTest 重跑绿；残留长尾四标签另记 f0005 minor 已转 t0140
- AC-0002：TICK-VALID，re_verified。无 risk_kind 时安全令牌（系统保护/支付限额，`risk_guard.kt:34`）优先于裸「确认」并独立成 SAFETY 分支（`risk_guard.kt:135-139`），本轮 VlmProtocolTest 与 LocalAgentRuntimeTest 重跑绿
- AC-0003：TICK-VALID，re_verified。SELF_APP 独立枚举与 wire（`risk_guard.kt:22,29`）全链路、本轮无代码改动且 RiskHandoffChatCardUiTest 重跑绿，卡片/胶囊/终态 reply 无 home/launch
- AC-0004：TICK-VALID，re_verified。历史卡注脚为「重新发起任务」可执行口径、不再指向实时会话条按钮（`src/app/src/main/java/com/aiou/agent/ui/chat_stream_renderer.kt:1004-1012`），本轮 RiskHandoffChatCardUiTest 重跑绿
- AC-0005：TICK-VALID，re_verified。真实 LocalAgentRuntime 产出 CONFIRM reply 经 host 落 `LiveSessionState.handoffReason`（`src/app/src/test/java/com/aiou/agent/ui/TtsReplyVisibilityAndStopUiTest.kt:421`）、胶囊标题含 reply，本轮 TtsReplyVisibilityAndStopUiTest 重跑绿
- AC-0006：TICK-VALID，re_verified。80 字原样/81 字裁剪字面断言（`src/app/src/test/java/com/aiou/agent/agent/LocalAgentRuntimeTest.kt:204-215`）、提示词「80 字」约束（`src/app/src/main/java/com/aiou/agent/agent/prompt_assembler.kt:77`，`VlmProtocolTest.kt:244`）、空白 reply 回退用例本轮重跑绿
- AC-0007：TICK-VALID，re_verified。「转账」硬门禁与无 reply 时当屏门禁优先/干净回退双分支用例本轮 SuperappGuardrailsTest 与 LocalAgentRuntimeTest 重跑绿
- AC-0008：TICK-VALID，re_verified。CONFIRM/SAFETY 单卡独立渲染互不含对方状态文案、状态色分级断言，本轮 RiskHandoffChatCardUiTest 重跑绿
- AC-0009：TICK-VALID，re_verified。HANDOFF 三按钮同屏渲染、330dp 列宽下子行不溢出且三钮总宽不超限用例本轮 RiskHandoffChatCardUiTest 重跑绿

coverage = 9/9

verdict: PASS
