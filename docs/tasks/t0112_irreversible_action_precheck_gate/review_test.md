# Task review t0112（reviewer_focus: 测试）

- task：`t0112_irreversible_action_precheck_gate`
- spec：`docs/tasks/t0112_irreversible_action_precheck_gate/task.md`
- diff_anchor：`75f2da9d4d497fce658e70a8724ab9e02032432d`
- target：`git diff 75f2da9d4d497fce658e70a8724ab9e02032432d`
- round：1
- reviewed_at：2026-12-10T20:12:20+08:00

reviewed_scope: 6b00851056021d9f

## Findings

### t0112_test_f0001 - AC-0002 确认超时半边无不可逆门禁直达用例

- 严重度：minor
- 锚点：AC-0002「确认超时」半边（拒绝半边已有链级覆盖，见下）
- 位置：`src/app/src/test/java/com/aiou/agent/agent/irreversible_action_gate_test.kt:216-243`
- 问题：链级三例覆盖未授权停手（216-223）、组合目标确认后放行（225-233）、用户取消拒绝终止（235-243，`STATUS_BLOCKED_DECISION` + 零下发），但没有一条用例直达「超时未确认」：未授权运行返回 `STATUS_ASK_USER` 后，无应答不下发只能由既有 ask_user 通道与语音追问超时清理兜底，无门禁专属用例断言超时后的类型化收尾与不断续。当次任务的安全下限不依赖此例（停手即终止运行、零下发已由 216-223 锁定），故不阻断；但 AC-0002 的超时字面行为没有直接证据。
- 建议：补一条超时/无应答组合用例，断言零下发、不续跑模型新决策与类型化状态；或在 evidence 中写明超时由既有 ask_user 通道承载的证据链。

### t0112_test_f0002 - 分类分支只测 Tap 路径，Type 提交分支与部分标签变体无直达用例

- 严重度：minor
- 锚点：AC-0001 分类面（删除/解绑/发送类别）
- 位置：`src/app/src/main/java/com/aiou/agent/agent/irreversible_action_gate.kt:48`、`src/app/src/test/java/com/aiou/agent/agent/irreversible_action_gate_test.kt:27-121`
- 问题：护栏级用例全部以 `AgentAction.Tap` + 标签「删除/解绑/发布/发送/允许」驱动，生产分类中 `Type && submit → SEND_MESSAGE` 分支（`irreversible_action_gate.kt:48`）与「清空/发表/发帖」等标签变体没有直达用例；既有 `Key("enter")` 授权用例只覆盖已授权放行侧。五类类别均已有 Tap 正例、授权/否定/跨类逻辑共用同一分类函数，故为覆盖扩展而非行为造假，不阻断。
- 建议：各补一例：未授权 `Type(submit=true)` 应返回 `SEND_MESSAGE` 确认请求、「清空」短标签归入删除类。

## 结论

- 改测方向复核：无迁就实现改测。逐处核对 diff：`ActionGuardrailStateTest.kt` 14 处调用仅增加 `originalGoal = "发送消息给对方"` 入参，每处同一行断言的期望类型与后续 `reason.contains(...)` 检查未改动（如 23、122-128、159-177、191-193、215-219），授权文本对应夹具内「提交/发送」按钮的既定提交场景，使断言继续验证旧未上屏/重复发送逻辑本身；未补入参的「北京站/选择城市/发送者名」普通控件用例（29、72、138-142、205）行为不变。`ActionChainingTest.kt:377,448` 与 `VlmProtocolTest.kt:405` 仅在 `run(...)` 目标串尾增加「并提交」，对应的提交按钮动作序列与全部 exact 断言（状态、回复、完整动作列表）原样保留。无删测试、删断言、反转断言、`.skip`/`.only`/恒真断言/注释断言命中。
- 生产路径核对：护栏级用例经 `ActionGuardrailState.evaluateBeforeExecute(action, snapshot, originalGoal)` 生产路径（`irreversible_action_gate_test.kt:19-25`），分类/授权/否定/跨类/旁路断言均落在真实 `GuardOutcome` 上，未 mock 门禁本身；链级假模型仅替身系统边界 `Decider`/`FrameSource`/`UiObserver`/`Actuator`（166-188），`LocalAgentRuntime.run` 全链真实执行且在 `agent_action_chain.kt:235` 于 `actuator.execute`（243）之前复核门禁，FakeDecider 无绕过入口；组合目标串的「上一步向用户确认：…；用户补充回答：…」格式与宿主既有合并格式同形（`standalone_agent_host.kt:800-802`）。
- 黑盒口径核对：`docs/tasks/t0112_irreversible_action_precheck_gate/evidence/blackbox_scope.json:2` 只声明 standalone APK 存活与设置回读、不可逆确认闭环由 JVM 链级测试锁定并明说未以伪造回执冒充真机任务循环，与契约区「真机真实删除/发送类应用内端到端确认体验不测」（`task.md:52`）、「全部 AC 可自动测试」（`task.md:43`）相符；本轮 AC 判定不依赖该真机段。
- 本轮为静态审查：未复跑 gradle/pytest；实施侧全量 `test_cmd` 结果仅作背景，不冒充本轮复验，AC 行均以代码/断言静态核对为据。
- 本轮新发现：2 条（均为 minor）
- 未进表的提示：拒绝链级用例未直断 `blockedReason` 字符串，仅断言类型化状态 `STATUS_BLOCKED_DECISION` 与零下发（见 f0001 建议一并补强）；其余范围外观察无。
- 总体判断：新增护栏级与链级测试真实触达生产门禁路径，既有测试只补授权入参且原断言语义未被改写，仅有 minor 覆盖扩展项，PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。未授权删除在护栏级返回 `RequestConfirmation(DELETE)`（`irreversible_action_gate_test.kt:27-36`）、链级返回 `STATUS_ASK_USER` 且执行器零动作（216-223），组合目标确认后同一步恰下发一次 Tap（225-233），停手点在生产链的执行下发之前（`agent_action_chain.kt:235,243`）。
- AC-0002：TICK-VALID，re_verified。用户取消在护栏级返回 `DeclinedIrreversible`（`irreversible_action_gate_test.kt:123-132`）、链级以 `STATUS_BLOCKED_DECISION` 终止且零下发不续跑（235-243）；超时半边由 ask_user 停手终止承载，直接用例缺口记 f0001（minor）。
- AC-0003：TICK-VALID，re_verified。删除、授予权限的明确授权直接 `Allow`（38-46、59-71），否定表述「不要删除」不授权（48-56），删除授权对解绑仍返回确认请求（99-110），跨类不互通成立。
- AC-0004：TICK-VALID，re_verified。`enforceRiskZones=false` 时未授权删除直接 `Allow`（112-121）；支付/密码/来电既有硬停手测试文件不在本轮 diff 内且断言未动，新门禁插入点位于来电横幅与自身界面检查之后（`action_guardrails.kt:131-173`），旧语义不被前置改写。

coverage = 4 / 4

verdict: PASS

## Round 2 (2026-12-10T20:23:09+08:00)

reviewed_scope: 04ad84caac701094

### t0112_test_f0003 - 确认过期纯函数已直达，宿主接线层无直达用例

- 严重度：minor
- 锚点：AC-0002「确认超时」半边（t0112_test_f0001 复核残留）
- 位置：`src/app/src/test/java/com/aiou/agent/agent/irreversible_action_gate_test.kt:133-153`；`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:800-806,1015-1022,2034`
- 问题：过期判定核心已补直达边界：TTL-1 未过期、恰 TTL 过期、askedAt=0 不过期，问题识别正反例同测（133-153，经生产纯函数 `irreversible_action_gate.kt:114-120`）。残留缺口：宿主两入口过期守卫与 ASKING 时间戳写入无测试驱动，测试树仅引用纯函数。守卫失效时迟到打字/API 回答仍走组合目标续跑，但续跑授权仍只认末段回答（`irreversible_action_gate.kt:60-75`），风险限于过期确认被误接受，不产生未授权下发，故 minor，不阻断 AC-0002 打勾。
- 建议：后续以宿主层可测 harness 补一例（ASKING + 不可逆问题 + 超时 → 拒绝续跑、相位清零）。

### t0112_test_f0004 - Type 提交分支已直达，「清空」标签变体仍无用例

- 严重度：minor
- 锚点：AC-0001 分类面删除类（t0112_test_f0002 复核残留）
- 位置：`src/app/src/test/java/com/aiou/agent/agent/irreversible_action_gate_test.kt:94-105`；`src/app/src/main/java/com/aiou/agent/agent/irreversible_action_gate.kt:22,43,48`
- 问题：Type 分支已补：未授权 `Type(submit=true)` 经生产 `evaluateBeforeExecute` 入口返回 SEND_MESSAGE 确认请求（94-105），该分类分支（生产 48 行）删除即红。残留：「清空/清除/移除/删掉」标签字面量与已测「删除」同处 `any{}` 分支（生产 22、43 行），测试文件与测试树无以该类标签驱动门禁的用例（其余命中为剪贴板等无关场景）。同分支覆盖使风险限于字面量笔误，故 minor。
- 建议：补一例 label=「清空」未授权 → DELETE 确认请求（或参数化删除类标签表）。

### 结论

- 前轮 finding 复核：t0112_test_f0001 部分消除——超时纯函数边界直达（`irreversible_action_gate_test.kt:133-153`），宿主接线未直达，残留收窄为 f0003（minor）；t0112_test_f0002 部分消除——`Type(submit=true)` 发送分类已经生产入口直达（94-105），「清空」标签变体未补，残留收窄为 f0004（minor）。两条均以 diff/代码核实，不采信处置表自述关闭。
- 新增用例生产路径复核（Round 1 code 修复）：否定「不要/不/不能删除」循环三例（49-59）经 `evaluate()` 生产入口（20-26）至分类与授权（`action_guardrails.kt:163`），任一误授权即红；多轮末段（61-68）组合串与宿主构造格式同形（`standalone_agent_host.kt:810,1026`），生产若误用首段而非末段（`irreversible_action_gate.kt:60`）即红；「不要取消，确认删除」（70-79）期望 Allow，取消词未按子句否定（`irreversible_action_gate.kt:66,91-111`）判 DECLINED 即红；语义删除 defer 链级（336-351）真实经 defer（`agent_action_chain.kt:214`、`agent_observation_runtime.kt:131`）与门禁裁决（`agent_action_chain.kt:91`）：未授权 ASKING 且零下发、授权恰下发一 Tap；无标签发送图标（107-131）经护栏生产状态命中同源分支（`action_guardrails.kt:158-163`）；过期边界见上。链级替身仅限系统边界 Decider/FrameSource/UiObserver/Actuator（248-315），`LocalAgentRuntime.run` 全链真实执行。断言均为精确类型/状态/动作列表，无恒真或纯存在性断言。
- 改测方向复核：`ActionGuardrailStateTest.kt` 14 处仅调用行增加 `originalGoal="发送消息给对方"`（23,25,31,44,76,93,122,126,159,170,175,191,215,217），同行期望类型与 `reason.contains` 检查未动；门禁误返回确认请求将使 BlockRecoverable/Allow 断言直接红，旧未上屏/重复逻辑仍受验。`ActionChainingTest.kt:377,448`、`VlmProtocolTest.kt:405`、`SuperappGuardrailsTest.kt:213,293,686` 仅目标串尾增加授权词「并提交/并发送」，状态/回复/动作列表断言未动。Superapp 删除硬停改执行受阻一例（`SuperappGuardrailsTest.kt:160-167`）：旧期望（授权目标「删除订单」→ BLOCKED_RISK/SAFETY 本人接管）与 AC-0003「明确授权直接放行」正面冲突，语义变更由 spec 驱动而非迁就实现；新断言在解析失败路径上仍可区分旧硬停（BLOCKED_RISK）与未授权停手（ASK_USER），支付/密码/来电断言原样保留（146-158,169-178），未授权语义删除零下发与授权单次下发由链级用例更强锁定（336-351）。判定正当。`HarnessAntiRepeatAndFinishTest.kt` 本轮零 diff。cached diff 危险模式扫描（.skip/.only/@Ignore/恒真断言/注释断言）无命中。
- 本轮新发现：2 条（f0003、f0004，均为前轮 minor 残留收窄），无 critical/important。
- 未进表的提示：拒绝链级用例只断状态与零下发、未直断 blockedReason 字符串（`irreversible_action_gate_test.kt:353-361`，Round 1 已提示）；Superapp 删除例执行器走默认实例未捕获，零下发证据在链级用例 336-351；其余无。
- 总体判断：新增与修复用例真实触达生产门禁与链级路径且断言可失败，既有改测均为 spec 语义适配且强度保留，仅剩 minor 残留，PASS。
- 系统性 follow-up：无
- 复核方式：静态审查，未跑 gradle/pytest，不以实施侧门禁结果冒充本轮复验。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。未授权删除链级 ASKING 且零下发（317-324）、确认后同一步恰下发一 Tap（326-334）、语义删除双半边（336-351）、Type 提交发送分类（94-105）；「清空」字面量残留 f0004（minor，同 any{} 分支）。
- AC-0002：TICK-VALID，re_verified。拒绝链级 BLOCKED_DECISION 且零下发不续跑（353-361），超时核心边界直达（133-153），宿主两入口守卫与时间戳写入静态核实（`standalone_agent_host.kt:800-806,1015-1022,2034`）；宿主接线无直达用例残留 f0003（minor）。
- AC-0003：TICK-VALID，re_verified。明确授权直放（39-47）、否定三式不授权（49-59）、多轮只认末段（61-68）、「不要取消」不判拒绝（70-79）、跨类不互通（196-207）。
- AC-0004：TICK-VALID，re_verified。风险开关关旁路（209-218）；支付/密码/来电断言保留（`SuperappGuardrailsTest.kt:146-158,169-178`），HarnessAntiRepeat 套件零 diff。

coverage = 4 / 4

verdict: PASS

## Round 3 (2026-12-10T20:34:18+08:00)

reviewed_scope: a795535ae752b1f4

### t0112_test_f0005 - 过期纯函数已直达，宿主守卫与墓碑接线仍无直达用例

- 严重度：minor
- 锚点：AC-0002「确认超时」半边（t0112_test_f0003 复核残留）
- 位置：`src/app/src/test/java/com/aiou/agent/agent/irreversible_action_gate_test.kt:173-193`；`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:696-699,796-807,818-823,1031-1040,1837-1841,2061`
- 问题：纯函数边界维持直达（TTL-1 未过期、恰 TTL 过期、askedAt=0 不过期、问题识别正反例，173-193）。宿主接线静态核实成立范围：过期helper 796-799（ASKING+不可逆问题+TTL）、ASK_USER 建会话写 `pendingQuestionAtMs`（2061）、API 入口墓碑检查+过期置碑（818-823）、打字入口同（1031-1040）、语音重开过期不重开（696-699）、追问窗口关闭置碑（1837-1841），墓碑为 HANDOFF+`irreversibleExpired=true` 空目标状态（801-807），打字/API 后续回答被墓碑拒、恢复入口空目标不续跑。但测试树对 `pendingQuestionAtMs`/`irreversibleExpired`/`submitTypedFollowUp`/`submitFollowUpForApi` 零命中，无一例驱动「过期→置碑→迟到回答被拒」链。守卫失效后果限于迟到明示确认被接受（续跑仍须回答段确认该类），不产生未授权下发，故处置维持 minor。
- 建议：以宿主 harness 或抽可测编排分支补一例：ASKING+不可逆问题+超时打字/API 回答 → 拒绝续跑、墓碑置位、再答仍拒。

### 结论

- 前轮 finding 复核：t0112_test_f0003 仍存在（收窄为 f0005）——纯函数边界已补且维持，宿主两入口、语音重开、窗口关闭置碑与墓碑均只有静态接线、无直达用例；t0112_test_f0004 已消除——「清空」标签经生产 `evaluateBeforeExecute` 入口直达（`irreversible_action_gate_test.kt:88-99`，清空字面量在 `irreversible_action_gate.kt:22,46`，删字面量即 Allow 红），`Type(submit=true)` 发送分支维持直达（134-145，对应 `irreversible_action_gate.kt:51`）。均以 diff/代码核实，不采信处置表。
- 新增用例生产触达复核：复合否定七式（49-62，含长桥接「不要把里面的旧文件删除」53）经 `evaluate()` 生产入口（20-26）至 `containsNonNegated`（`irreversible_action_gate.kt:134-156`，把+长宾间隔≤12 在 148），任一式误授权即 Allow 红；恢复后缀不授权（64-71）经回答段 `substringBefore('）')`（`irreversible_action_gate.kt:69-70`），后缀含「确认操作」且问题含「删除」，无截断即 AUTHORIZED 红（测试后缀字面与宿主恢复文案 `standalone_agent_host.kt:1072` 不同形，但被验的括号截断机制同源）；发送方向正反例（73-86）负例「发给了我/发给我的/提交给我」命中 `recipientIsMe`（`irreversible_action_gate.kt:95-96`）、正例「发给小明」Allow，双向误判都会红（谓词 `containsSendAuthorized` 91-113）；无标签发送图标（147-171）经真实 guard 状态 `recordExecuted`+`evaluateBeforeExecute` 至 `isPostTypeUnlabeledTap`（`action_guardrails.kt:286-289`），删该分支即 Allow 红。多轮末段（101-108）与「不要取消」（110-119）Round 2 已核、本轮维持。链级替身仅限系统边界，断言均为精确类型/状态/动作列表，无恒真或纯存在性断言。
- Superapp 删除语义变更复核（正当）：旧例（目标「删除订单」→ STATUS_BLOCKED_RISK/SAFETY 本人接管）与 AC-0003「明确授权直接放行」正面冲突；新例断言 STATUS_BLOCKED_EXECUTION（`SuperappGuardrailsTest.kt:160-167`），defer 失效回硬停即红，能区分旧硬停与直放路径。单凭本例（解析先于门禁失败）不能证明门禁直放，但链级语义删除双半边更强锁定（未授权 ASK_USER 零下发、授权恰下发一 Tap，`irreversible_action_gate_test.kt:377-391`）；支付/密码/来电断言原样保留（146-158,169-178）。属 spec 驱动的语义变更+更高层替代，非迁就实现或弱化断言。
- 改测方向复核：`ActionGuardrailStateTest.kt` 14 处仅调用行增 `originalGoal = "发送消息给对方"`，同行期望与 `reason.contains` 检查未动，门禁误停即红；`ActionChainingTest.kt:377,448`、`VlmProtocolTest.kt:405`、`SuperappGuardrailsTest.kt:213,293,686` 仅目标串尾增授权词，状态/回复/动作列表断言未动。cached test diff 危险模式扫描（.skip/.only/@Ignore/恒真/注释断言）无命中。
- 本轮新发现：1 条（f0005，minor，前轮残留收窄）。另：`task.md:30-33` 四条 AC 均未打勾，按规则全部 TICK-VOID，阻断本轮 PASS（见 AC 复验方式），此为打勾形式缺失，非测试证据缺陷。
- 未进表的提示：报告式发送负例（121-132）目标无发送类关键词，鉴别力弱于 73-86 主对，仅作补充；桥接动词仅「把」长宾式直达，其余同谓词分支未逐词驱动；删除类其余字面量（清除/移除/删掉）未逐字面驱动（清空已补、同 `any{}` 分支）；拒绝链级未直断 `blockedReason` 字符串（394-401）；Superapp 例执行器未捕获，零下发证据在链级用例 377-391。
- 总体判断：测试证据实质成立（f0004 消除、f0003 收窄 minor、新用例真实触达且可失败、Superapp 语义变更正当），但四条 AC 在 `task.md` 未打勾须全部作废，verdict 为 FAIL；补勾后内容指纹变化，须重审。
- 系统性 follow-up：无
- 复核方式：静态审查，未跑 gradle/pytest，不以实施侧门禁结果冒充本轮复验。

### AC 复验方式

- AC-0001：TICK-VOID，re_verified。task.md:30 未打勾，按规则作废；证据实质成立：未授权链级 ASKING 零下发（358-364）、确认后恰一下发（367-374）、语义删除双半边（377-391）、清空标签（88-99）、Type 提交（134-145）、无标签发送图标（147-171）。
- AC-0002：TICK-VOID，re_verified。task.md:31 未打勾，按规则作废；证据实质成立：拒绝链级 BLOCKED_DECISION 零下发（394-401），过期纯函数边界（173-193），宿主守卫/墓碑静态核实（host 796-807,818-823,1031-1040,1837-1841,2061），接线直达缺口记 f0005（minor）。
- AC-0003：TICK-VOID，re_verified。task.md:32 未打勾，按规则作废；证据实质成立：明确授权直放（39-47,196-208）、复合否定七式含长桥接（49-62）、恢复后缀不授权（64-71）、发送方向正反例（73-86）、多轮只认末段（101-108）、不要取消不拒绝（110-119）、跨类不互通（236-247）。
- AC-0004：TICK-VOID，re_verified。task.md:33 未打勾，按规则作废；证据实质成立：风险关旁路（249-258），支付/密码/来电断言保留（`SuperappGuardrailsTest.kt:146-158,169-178`）。

coverage = 4 / 4

verdict: FAIL

## Round 4 (2026-12-10T20:43:20+08:00)

reviewed_scope: 37531feca8f7e3f2

### t0112_test_f0006 - API 终态化收窄的过期/忙碌两半边无直达用例

- 严重度：minor
- 锚点：AC-0002「确认超时」API 半边（Round 3 code f0012 修复面）
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:350-367`；`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:73-77,1082-1098`
- 问题：收窄后生产分支为 `submitFollowUp=false` 后仅 `wasIrreversibleConfirmationExpired()=true` 时置 `blocked_decision` 并写 `blockedReason`（控制器 353-361，宿主谓词 `standalone_agent_host.kt:802-805`、接口默认 false `open_api_runtime.kt:37`、standalone 委托 `standalone_open_api_runtime.kt:66-67`）。测试树对 `wasIrreversibleConfirmationExpired` 零命中，所有 FakeRuntime 的 `submitFollowUp` 恒 true（如 73-77），`accepted=false` 分支从未进入。既有忙碌用例（1082-1098）虽经真实 HTTP/控制器生产入口且「409 后二次 reply 202」断言可失败，但忙碌命中前置检查（`open_api_controller.kt:341`）即返回，从未触达 350 行后收窄分支：删 `was` 守卫恢复无条件终态、或误把忙碌竞态拒绝终态化，现有套件不红。过期半边同理无用例锁定 `blocked_decision`+`blockedReason`。错误方向保守（误终态仅挡 API 重试、漏终态仅留 ask_user 记录，均不产生未授权下发；过期面已有 f0005 静态核实与 t0162 登记），故 minor，不阻断 AC-0002 打勾。
- 建议：在 t0162 范围内补控制器层两例（可配置 FakeRuntime：`submitFollowUp=false`）：过期=true → 409 且状态 `blocked_decision`、`blockedReason` 含过期；过期=false → 409 且状态仍 `ask_user`、二次 reply 可受理。

### 结论

- 打勾形式复核：`task.md:30-33` 四条 AC 现全为 `- [x]`，Round 3 唯一阻断（未打勾全作废）消除；以下按当前文件逐条重验实质证据。
- 前轮 finding 复核：t0112_test_f0005 仍存在但处置成立——纯函数边界维持直达（`irreversible_action_gate_test.kt:173-193`），测试树对 `pendingQuestionAtMs`/`irreversibleExpired`/`submitTypedFollowUp`/`submitFollowUpForApi` 仍零命中，宿主守卫/时间戳/墓碑只有静态接线（`standalone_agent_host.kt:695-699,802-812,824-829,1037-1045,1845-1846,2067`）；遗留登记 t0162 真实存在且范围对口（`docs/tasks/t0162_irreversible_expiry_host_wiring_tests/task.md:5,8` 明示宿主两入口、墓碑、时间戳与 API 终态化，含 `open_api_controller.kt` 终态化分支），故不重复编号，维持 minor 遗留。t0112_test_f0004 已消除维持（「清空」88-99、`Type(submit=true)` 134-145 经生产 `evaluateBeforeExecute` 直达），f0001/f0002 维持已消除。
- API 终态化收窄证据复核：收窄代码静态成立（仅过期置终态并带 `blockedReason`、忙碌等拒绝保留 `ask_user`，见 f0006 位置）；测试证据只覆盖前置忙碌拒绝半边（1082-1098，真实 HTTP 入口、断言可失败），`accepted=false` 后按 `was` 分流的两半边无直达用例，记 f0006（minor），范围与 t0162 部分重叠，建议扩 t0162 文案明示忙碌保留半边。
- 改测方向复核：本轮无新增测试改动；既有五测试文件维持 Round 3 判定（`ActionGuardrailStateTest.kt` 仅增授权入参、`ActionChainingTest.kt:377,448`/`VlmProtocolTest.kt:405`/`SuperappGuardrailsTest.kt:213,293,686` 仅目标串尾增授权词、Superapp 删除例 spec 驱动语义变更），断言强度未弱化。危险模式扫描（恒真/注释断言/`.skip`/`.only`/`@Ignore`）在门禁测试文件无命中。
- 本轮新发现：1 条（f0006，minor）。f0005 为前轮遗留复核，不重复编号。
- 未进表的提示：`progress.md` 处置表缺 `t0112_test_f0003`/`t0112_test_f0004` 行（review-status `missing_disposition`），finish 前需补；拒绝链级用例仍未直断 `blockedReason` 字符串（`irreversible_action_gate_test.kt:394-401`，前轮提示维持）；t0162(task.md:8) 未明示 f0006 忙碌保留半边，落地时一并补。
- 总体判断：四条 AC 打勾成立且实质证据维持，仅剩 minor（f0005 遗留 t0162、f0006 新增），PASS。
- 系统性 follow-up：t0162（已有，范围扩至 f0006 忙碌保留半边）
- 复核方式：静态审查，未跑 gradle/pytest，不以实施侧门禁结果冒充本轮复验。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`task.md:30` 已勾；未授权删除链级 ASKING 零下发（`irreversible_action_gate_test.kt:358-364`）、确认后恰一下发（367-374）、语义删除双半边（377-391）、清空标签（88-99）、Type 提交（134-145）、无标签发送图标（147-171）。
- AC-0002：TICK-VALID，re_verified。`task.md:31` 已勾；拒绝链级 `STATUS_BLOCKED_DECISION` 零下发（394-401），过期纯函数边界（173-193），宿主守卫/墓碑/时间戳静态核实（`standalone_agent_host.kt:802-812,824-829,1037-1045,2067`），API 收窄分支静态成立（`open_api_controller.kt:350-367`）；宿主/控制器接线直达缺口为 f0005 遗留 t0162 与 f0006（均 minor）。
- AC-0003：TICK-VALID，re_verified。`task.md:32` 已勾；明确授权直放（39-47,196-208）、复合否定七式含长桥接（49-62）、恢复后缀不授权（64-71）、发送方向正反例（73-86）、多轮只认末段（101-108）、不要取消不拒绝（110-119）、跨类不互通（236-247）。
- AC-0004：TICK-VALID，re_verified。`task.md:33` 已勾；风险关旁路（249-258），支付/来电断言保留（`SuperappGuardrailsTest.kt:146-158,169-178`）。

coverage = 4 / 4

verdict: PASS
