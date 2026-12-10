# Task review t0112（reviewer_focus: 代码）

- task：`t0112_irreversible_action_precheck_gate`
- spec：`docs/tasks/t0112_irreversible_action_precheck_gate/task.md`
- diff_anchor：`75f2da9d4d497fce658e70a8724ab9e02032432d`
- target：`git diff 75f2da9d4d497fce658e70a8724ab9e02032432d`
- round：1
- reviewed_at：2026-12-10T20:12:37+08:00

reviewed_scope: 6b00851056021d9f

## Findings

### t0112_code_f0001 - 否定表述「不删除/不能删除」被计为类别授权

- 严重度：critical
- 锚点：AC-0003、AC-0001
- 位置：`irreversible_action_gate.kt:30` `NEGATION_PREFIXES`；`irreversible_action_gate.kt:74-82` `containsNonNegated`
- 问题：否定前缀只有「不要/别/勿/禁止/不准/无需」，缺最常见的「不/不能/不得/不会」。`containsNonNegated("不删除旧文件", "删除")` 取关键词前 4 字窗口「不」，无一前缀命中 → 返回已授权。初始指令「不删除任何文件」下模型点中「删除」短标签，`ActionGuardrailState.evaluateBeforeExecute`（`action_guardrails.kt:156-173`）直接放行执行，与 spec「否定表述不计授权」及本 task blueprint 口径冲突；续跑回答「不删除」同样被 `authorizationState`（`irreversible_action_gate.kt:66-68`）判 AUTHORIZED。现有用例只覆盖「不要删除」（`irreversible_action_gate_test.kt` `negated goal does not authorize delete`）。
- 建议：否定判定改为子句级：关键词前至上一标点/连接词短语内含「不/不能/不得/不会/不要/别/勿/禁止/不准/无需/没」任一否定成分即不计授权，并补「不删除/不能删除/不要把…删除」正反例。

### t0112_code_f0002 - 多轮续跑按首个标记截取回答，问题段文本计入回答致免确认授权

- 严重度：important
- 锚点：AC-0001
- 位置：`irreversible_action_gate.kt:63-67`；累积组合目标见 `voice_dialog_coordinator.kt:520-521,553`、`standalone_agent_host.kt:1007-1009`
- 问题：`authorizationState` 用 `substringAfter(ANSWER_MARKER)` 取首个「用户补充回答：」之后全文。宿主/语音续跑把上一轮组合目标整体作为新一轮 base，目标含两段标记时「回答」字符串包含第二段问题原文（含「确认删除」「发送」等类别词），`keywordHit` 在问题文本上命中。第二轮不可逆确认问题发出后，用户回答「等下我看看」一类含糊语，仍因问题段中的「确认对外发送消息」被判 AUTHORIZED 直接放行，未经用户确认。单轮场景无此问题，多轮 ask_user 累积（既有通道形态）下必现。
- 建议：按最后一个 `ANSWER_MARKER`/`QUESTION_MARKER` 分段，只用最后一轮问答判定；补两轮累积目标 + 含糊回答不得授权的用例。

### t0112_code_f0003 - 语义目标删除被既有 RiskGuard 短标签硬停前置拦截，确认/授权放行不可达

- 严重度：important
- 锚点：AC-0001、AC-0003
- 位置：`agent_action_chain.kt:210-214`（`checkRiskPause(stepRisk)`、`ActionChaining.textOf(action)`）先于 `agent_action_chain.kt:235` `evaluateGuardrails`；`risk_guard.kt:152-156` 短标签含「删除」即 SAFETY 硬停
- 问题：坐标 `Tap` 的 `textOf` 为空，门禁链可达；但 `TapElement("删除")` / `LongPress(target="删除")` 的目标文本短且含「删除」，链步前 `checkRiskPause` 先以 `STATUS_BLOCKED_RISK` 终止，根本到不了 t0112 门禁。后果：初始指令「删除旧文件」已授权（AC-0003 应直放）或续跑回答「确认删除」时，语义目标路径仍被硬停，AC-0001「确认后同一步放行」在该路径不可达。链级测试夹具只用坐标 `Tap(100,200)`（`irreversible_action_gate_test.kt` `runtimeFixture`），未覆盖语义目标。
- 建议：删除类文本风险改由 t0112 门禁统一裁决（如链步前风险检查对删除类目标文本 defer 到 `evaluateGuardrails` 结果，授权/确认放行、未授权走 ask_user、拒绝终止），支付/密码/来电硬停保持不变；补 `TapElement("删除")` 授权与确认续跑用例。

### t0112_code_f0004 - 发送类授权关键词「告诉/回复」偶然出现即放行对外发送

- 严重度：important
- 锚点：AC-0003
- 位置：`irreversible_action_gate.kt:8` `SEND_MESSAGE` 目标词表
- 问题：`SEND_MESSAGE.goalKeywords` 含无宾语约束的「告诉」「回复」「发给」。指令「打开聊天看看他发了什么，告诉我」中「告诉我」指向助手汇报，非对外发送授权，但 `goalAuthorized` 全文子串命中后，模型误点「发送」短标签（`isSendLikeAttempt` 命中）即直放执行，无确认停手。与 AC-0003「明确授权」语义不符；「回复我看看」同理。
- 建议：发送类授权改为发送动词 + 对方宾语（或排除「告诉我/回复我」形宾语），「告诉」裸词移出词表；补汇报类指令不授权发送的反例。

### t0112_code_f0005 - 输入后无标签发送图标点击绕过五类分类

- 严重度：important
- 锚点：AC-0001
- 位置：`irreversible_action_gate.kt:47-48`；`action_guardrails.kt:309-321` `isSendLikeAttempt`；对照同文件既有已知形态 `action_guardrails.kt:281-284` `isPostTypeUnlabeledTap`
- 问题：分类的发送类只认 `sendLike`（显式发送标签/确认类标签/Enter 提交）与 `Type(submit)`。模型 `Type` 后点击无文案、viewId 无 send/submit/publish 的发送图标时，`matchedTarget` 为空或标签为空，`classify` 返回 null，门禁整段跳过、动作直接下发——而既有防重复发送逻辑（`recordTapExecuted`/`isPostTypeUnlabeledTap`）已认定该形态就是发送动作。未授权发送（含用户仅要求阅读时模型误发）在此形态零停手。
- 建议：复用 `isPostTypeUnlabeledTap` 同源判定（上一动作 Type、非编辑框命中、目标无标签）纳入发送类分类；补 Type 后无标签图标点击未授权停手的链级用例。

### t0112_code_f0006 - 确认超时无类型化终止分支，ASKING 阶段永不过期

- 严重度：important
- 锚点：AC-0002
- 位置：`agent_action_chain.kt:91-96`（仅 RequestConfirmation→`STATUS_ASK_USER`，无 blockedReason）；`voice_dialog_coordinator.kt:561-586` 超时仅复位监听状态；`standalone_agent_host.kt:2000-2021` ASKING 相位无过期清理
- 问题：AC-0002 要求「拒绝或确认超时时终止该步并返回类型化原因」。拒绝分支已实现（DeclinedIrreversible→`STATUS_BLOCKED_DECISION` 带 reason），超时分支无任何实现：语音追问 8 秒超时只静默回 IDLE，不产生类型化终态回执；打字/API 通道 ASKING 相位永不失效，用户数小时后回答「确认删除」仍拼组合目标续跑执行，与「超时未确认则终止」相反。当前测试无超时用例。
- 建议：为不可逆确认设过期点（如语音超时/相位存活上限），过期以类型化 blocked 原因收尾并使后续迟到回答不再授权；或在本 task 内明确接已有通道超时回执并覆盖用例。

### t0112_code_f0007 - 取消词子串误判拒绝：「不要取消，确认删除」被判 DECLINED

- 严重度：minor
- 锚点：行为缺陷
- 位置：`irreversible_action_gate.kt:29` `CANCEL_WORDS`；`irreversible_action_gate.kt:64`
- 问题：取消判定为回答全文子串命中且优先于授权判定，不识否定。用户回答「不要取消，确认删除」含「取消」→ 直接 `DECLINED` 终止，与用户真实确认相反（fail-safe 方向，不致误执行）。
- 建议：取消词做否定感知（如「不要取消」不计取消），或非否定确认命中时优先于取消子串。

## 结论

- 本轮新发现：7 条（critical 1、important 5、minor 1）
- 未进表的提示：`IntentFastPath`（`system_intent.kt:48-67`）仅 Launch/Home/Back/DeepLink 且 COMPOUND 排除删除/支付/转账/密码，`runFastPath` 有 `checkRiskPause`，无不可逆绕过；开放 API 原子动作按设计不走本门禁，仍经 `AtomicGuardPolicy`（`standalone_agent_host.kt:845`、`risk_guard.kt:265-280`）与自界面拦截，无新增绕过。既有硬停手顺序保持：来电横幅/自界面在门禁前（`action_guardrails.kt:131-145`）、链步风险检查在 guardrails 前（`agent_action_chain.kt:214`），支付/密码/来电语义未被新门禁改写。分类固有限制（长于 12 的删除标签、确认钮仅「确定」文案）属 spec 风险节已声明的扩表面，不出 finding。`PERMISSION_GRANT` 授权词表窄于分类标签（分类认任意「允许」，授权要「允许定位/允许相机」等组合，`irreversible_action_gate.kt:7,25`），「允许使用相机」类指令会反复追问，fail-safe 体验问题。文件规模：`action_guardrails.kt` 428 行 ≥400 阈值且本 task 净增，建议后续拆分分类器出文件；`evaluateBeforeExecute` 手算圈复杂度约 12（≥10 提示级，未达 15）。双发送重复门禁在不可逆门禁之后（`action_guardrails.kt:156-181`）：拒绝直达终止不受影响，授权后重复点击仍由后置重复检查拦截，顺序无新增缺陷。
- 总体判断：FAIL。否定授权（f0001）可使明确拒绝的删除直放执行，语义目标删除闭环不可达（f0003），授权解析另有两处绕过（f0002、f0004），发送分类有已知形态漏判（f0005），AC-0002 超时半边未实现（f0006）。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VOID，re_verified。坐标 Tap 路径停手/确认续跑/拒绝终止成立（`action_guardrails.kt:156-173`、`agent_action_chain.kt:91-107`），但语义目标删除被前置硬停（f0003）、无标签发送漏判（f0005）、多轮回答误授权（f0002）使打勾不成立。
- AC-0002：TICK-VOID，re_verified。拒绝分支类型化终止成立（`agent_action_chain.kt:97-107`），超时分支无实现、ASKING 永不过期（f0006），打勾不成立。
- AC-0003：TICK-VOID，re_verified。按类授权与跨类隔离主体成立（`irreversible_action_gate.kt:59-72`、解绑跨类用例），但否定漏检（f0001）与发送关键词偶然命中（f0004）使「明确授权」不成立。
- AC-0004：TICK-VALID，trust_prior。静态核对旁路与硬停手未触面成立（`action_guardrails.kt:156` 整门受 `enforceRiskZones` 控制、`local_agent_runtime.kt:29` 由 `riskGuardEnabled` 注入、`risk_guard.kt` 本 diff 零改动）；既有用例零回归依赖实施侧全量 test_cmd exit 0 记录，遵派单未跑 gradle/pytest，不谎称复跑。

coverage = 3 / 4

verdict: FAIL

## Round 2 (2026-12-10T20:24:42+08:00)

reviewed_scope: 04ad84caac701094

### 前轮 finding 复核

- t0112_code_f0001：修不彻底。「不删除/不能删除/不得删除/不会删除/没删除」直连否定成立，「不要把旧文件删除」桥接间隔 4 字成立，「不要香菜并提交」因间隔「香菜并」非桥接动词起始正确计授权（`irreversible_action_gate.kt:91-111`）；但「没有删除/不用删除」及长桥接仍漏检，见 f0008。
- t0112_code_f0002：主体已消除，修不彻底。`lastIndexOf(ANSWER_MARKER)`配合问题段回溯（`irreversible_action_gate.kt:60-75`）使两轮累积中末轮「等下我看看」不再被首轮问题文本授权；但回答仍取到文末，尾部后缀泄漏见 f0009。
- t0112_code_f0003：已消除。链步 `deferDeleteLabel=true`（`agent_action_chain.kt:214`）仅当通知 reason 精确为删除时延迟（`agent_observation_runtime.kt:131`），再经语义解析（`agent_action_chain.kt:230-238`）到门禁，授权/未授权确认/拒绝三路分别落 Allow 下发、`STATUS_ASK_USER` 停手、`STATUS_BLOCKED_DECISION` 终止（`agent_action_chain.kt:91-107`）；来电/密码在 `RiskGuard.notice` 中先于动作文本判定（`risk_guard.kt:87-113`）、支付通知 reason 不等删除，均不 defer，硬停手未误放。
- t0112_code_f0004：修不彻底。裸「告诉/回复」已删词表（`irreversible_action_gate.kt:8`），「告诉我/回复我看看」不授权、「发送消息给对方/发给小明」仍授权；但「发给了我」类阅读指令仍命中「发给」，见 f0010。
- t0112_code_f0005：已消除。`evaluateBeforeExecute` 复用 `isPostTypeUnlabeledTap` 同源判定构造 `sendLike`（`action_guardrails.kt:158-163,286-289`），Type 后无标签/无匹配目标且非编辑框命中的点击在 `classify` 归发送类（`irreversible_action_gate.kt:47`），未授权返回确认请求。
- t0112_code_f0006：修不彻底。ASKING 提出时落时间戳（`standalone_agent_host.kt:2034`），打字/API 首次过期清相位拒绝续跑成立（`standalone_agent_host.kt:800-806,1015-1022`）；语音重开分支无 TTL 校验、语音 8 秒超时无类型化收尾，见 f0011。
- t0112_code_f0007：已消除（指定例）。取消词改走 `containsNonNegated`（`irreversible_action_gate.kt:66`），「不要取消，确认删除」中「取消」被否定管辖、「删除」在新分句授权（`irreversible_action_gate_test.kt:70-79`）；「不用取消」同函数安全方向误判归 f0008 同根因，不重复计数。

### t0112_code_f0008 - 否定管辖对复合否定与长桥接宾语仍漏检，显式拒绝删除被判授权

- 严重度：critical
- 锚点：AC-0003、AC-0001
- 位置：`src/app/src/main/java/com/aiou/agent/agent/irreversible_action_gate.kt:30` `NEGATION_PREFIXES`；`src/app/src/main/java/com/aiou/agent/agent/irreversible_action_gate.kt:97-105` `containsNonNegated`
- 问题：复合否定「没有/不用/尚未/不曾/不予」不在标记表内，单字标记命中后又要求标记后间隔为空或桥接动词起始且长度 ≤6。「没有删除旧文件/看看页面有没有删除选项」中「没」后间隔「有」非桥接词；「不用删除/尚未删除/不曾删除/不予删除」无完整标记或标记后间隔「用/曾/予」非桥接；「不要把里面的旧文件删除」间隔「把里面的旧文件」7 字超上限，均返回非否定，`goalAuthorized` 判 AUTHORIZED 后删除直放执行，与显式拒绝相反。同函数亦使「不用取消，确认删除」误判 DECLINED（安全方向）。
- 建议：扩复合否定标记（没有/不用/尚未/不曾/不予等），桥接间隔按「把+宾语短语」分句结构判定而非固定 6 字上限；补正反例（含「不要香菜并提交」仍授权、长宾语「不要把…删除」不授权）。

### t0112_code_f0009 - 回答段取到文末，恢复后缀「确认操作」泄漏为用户确认

- 严重度：important
- 锚点：AC-0001
- 位置：`src/app/src/main/java/com/aiou/agent/agent/irreversible_action_gate.kt:60-65,73-75`；`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1053-1054`
- 问题：`answer` 为最后一个 `ANSWER_MARKER` 至全文末尾，仅 `trimEnd('）')` 去尾括号（`irreversible_action_gate.kt:65`），未按本段收尾括号截断。组合目标末轮为含糊回答「等下我看看」时，后续运行以 `activeGoal=fullGoal` 落 STOPPED/HANDOFF（`standalone_agent_host.kt:2040-2073`），人工恢复在目标后追加系统后缀「本人已在当前页面完成验证或确认操作…」（`standalone_agent_host.kt:1053-1054`）；续跑 `authorizationState` 把后缀并入 answer，其「确认」命中且问题段含删除类目标（`irreversible_action_gate.kt:74`），含糊回答被判 AUTHORIZED 直接放行，未经用户对删除的确认。
- 建议：answer 按其所属段的收尾括号/段界截断后再判定，后缀文本不入回答；补「含糊末轮回答+恢复后缀」不得授权的用例。

### t0112_code_f0010 - 发送授权词「发给/提交」无方向约束，阅读汇报指令仍授权对外发送

- 严重度：important
- 锚点：AC-0003
- 位置：`src/app/src/main/java/com/aiou/agent/agent/irreversible_action_gate.kt:8` `SEND_MESSAGE` 目标词表
- 问题：`goalKeywords` 保留裸「发给」「提交」。指令「看看他发给了我什么消息」「把他发给我的记录打开看看」是阅读接收内容，但全文子串命中「发给」；「提交给我核对」命中「提交」。`authorizationState` 无回答段时走 `goalAuthorized`（`irreversible_action_gate.kt:61-62,78-79`）判 AUTHORIZED，模型误点「发送」短标签经 `action_guardrails.kt:165-166` 直放，无确认停手，与「明确授权」语义不符。
- 建议：发送类授权改为发送动词加对方宾语结构，排除「发给了我/发给我/提交给我」类汇报方向，并区分「提交表单/订单」与「提交给我」；补阅读回执类指令不授权、「发给小明一句话」仍授权的正反例。

### t0112_code_f0011 - 不可逆确认过期收尾未闭环，语音重开与 API 二次提交仍可迟到续跑

- 严重度：important
- 锚点：AC-0002
- 位置：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:695-697`、`src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:243-275,520-521,561-586`、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:800-821`、`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:344-356`
- 问题：打字/API 首次过期在宿主先行拦截，但语音路径 `triggerManualVoiceListen` 在 ASKING 时无 TTL 校验直接 `reopenFollowUpListen`（`standalone_agent_host.kt:695-697`），协调器重开接口不带提出时刻、拼组合目标下发（`voice_dialog_coordinator.kt:243-275,520-521`），过期数小时后在新收音窗回答「确认删除」仍续跑授权；协调器 8 秒超时仅清自身 pending 并回 IDLE、无类型化原因、宿主 ASKING 相位不变（`voice_dialog_coordinator.kt:561-586`），与打字 10 分钟口径不一致。API 侧首次过期宿主清相位并返回 false（`standalone_agent_host.kt:800-806`），控制器仅回 409 不把任务置终态（`open_api_controller.kt:350-353`），任务记录仍为 ask_user，二次 reply 时宿主非 ASKING 把答案当新 goal 续跑（`standalone_agent_host.kt:808-813`）。
- 建议：手动重开语音与协调器超时共用同一 TTL 判定，过期清 ASKING 并发类型化过期回执、拒绝后续回答；API 过期时任务记录同步置终态，二次 reply 返回已失效错误，不以答案创建续跑。

## 结论

- 本轮新发现：4 条（critical 1、important 3）
- 未进表的提示：文件规模 `src/app/src/main/java/com/aiou/agent/agent/action_guardrails.kt` 433 行、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 2599 行均达阈值且本 task 净增，建议后续按门禁/宿主职责拆分；语义解析的 `matchedLabel` 未传入链门禁、门禁重查点击目标标签（`agent_action_chain.kt:230-238`），两源暂未证可达分叉，后续可把 matchedLabel 纳入 classify 输入；TTL 过期判定在打字/API 两入口重复（`standalone_agent_host.kt:800-806,1015-1022`），改口径须同步两处。
- 总体判断：FAIL。前轮 f0003、f0005、f0007 已真修，f0001/f0002/f0004/f0006 主体修复但仍有可达绕过（f0008–f0011），未授权停手、明确授权与超时终止三条 AC 打勾不成立。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VOID，re_verified。坐标与语义删除停手/确认主路径成立，但否定残留（f0008）、回答尾部后缀泄漏（f0009）与发送汇报授权（f0010）使未授权场景零下发不全成立。
- AC-0002：TICK-VOID，re_verified。拒绝类型化终止成立，打字/API 首次过期清相位成立；语音重开无 TTL 校验且语音超时无类型化收尾（f0011），超时半边不全成立。
- AC-0003：TICK-VOID，re_verified。按类授权与跨类隔离成立，但「没有删除/不用删除/长桥接」仍判授权（f0008）、「发给了我」类阅读指令仍授权发送（f0010）。
- AC-0004：TICK-VALID，trust_prior。静态核对风险关闭整门旁路、删除 defer 精确 reason 匹配且来电/密码/支付判定先行不 defer；既有用例零回归依赖实施侧 test_cmd exit 0 记录与 `evidence/blackbox_scope.json` standalone 存活记录，本轮未跑 gradle/pytest。

coverage = 3 / 4

verdict: FAIL

## Round 3 (2026-12-10T20:36:19+08:00)

reviewed_scope: a795535ae752b1f4

### 前轮 finding 复核

- t0112_code_f0008：已消除（指定例）。复合否定「没有/不用/尚未/不曾/不予」已入标记表且直连命中即否定（`src/app/src/main/java/com/aiou/agent/agent/irreversible_action_gate.kt:30-33`），「没有删除/不用删除/尚未删除/不曾删除/不予删除」均不计授权；「不要把里面的旧文件删除」间隔「把里面的旧文件」7 字在「把」结构上限 12 内被管辖（同文件 `:146-149`）；「不要香菜并提交」中「不要」后间隔「香菜并」非桥接动词起始，发送授权仍成立（同文件 `:91-112`）。用例覆盖前三类否定与长桥接（`src/app/src/test/java/com/aiou/agent/agent/irreversible_action_gate_test.kt:50-62`）。残余规则表边界（「把」后间隔超 12 字、「不必/未」类标记、发送接收方非紧邻）见结论段提示，不升 finding。
- t0112_code_f0009：已消除。回答段改为最后一个 `ANSWER_MARKER` 后按首个全角收尾括号截断（`src/app/src/main/java/com/aiou/agent/agent/irreversible_action_gate.kt:69-70`），人工恢复实际追加「（本人已在当前页面完成验证或确认操作…）」在括号外（`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1071-1072`），含糊末轮回答「等下我看看」不再被后缀「确认」授权，用例见 `src/app/src/test/java/com/aiou/agent/agent/irreversible_action_gate_test.kt:64-71`。
- t0112_code_f0010：已消除（指定例）。发送类授权走 `containsSendAuthorized` 方向约束（`src/app/src/main/java/com/aiou/agent/agent/irreversible_action_gate.kt:83-96`）：「发给了我/发给我的/提交给我」接收方为我（含「发给了」去「了」后判我）不计授权；「发给小明一句话」接收方非我仍授权；拒绝后继续扫描后续出现，不因首处汇报方向误判整句。用例见 `src/app/src/test/java/com/aiou/agent/agent/irreversible_action_gate_test.kt:73-86`。
- t0112_code_f0011：已消除（主路径）。语音重开在打开收音窗前校验 TTL 且过期置墓碑（`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:695-699`），过期谓词为 ASKING+不可逆问题+`pendingQuestionAtMs` 逾 10 分钟、提出时刻在 ASKING 落盘时写入（同文件 `:796-806,2060-2061`）；协调器追问窗关闭回调在已过期时同样置墓碑（同文件 `:1833-1845`）；打字与 API 首次过期均清相位、置 `irreversibleExpired` 并拒绝续跑（同文件 `:818-823,1031-1040`，状态字段见 `src/app/src/main/java/com/aiou/agent/agent/live_session_state.kt:24-26`）；API 控制器续跑被拒同步把任务由 `ask_user` 置 `blocked_decision` 终态，二次 reply 因非追问态返回 409 而非以答案新建续跑（`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:340,350-360`）。忙/配置类拒绝的终态化过宽见新 f0012（minor）。
- t0112_code_f0003：未破坏。链步仍 `deferDeleteLabel=true`（`src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt:214`）、仅删除精确 reason 延迟（`src/app/src/main/java/com/aiou/agent/agent/agent_observation_runtime.kt:131`），语义解析后经门禁落停手/确认/拒绝三路（`src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt:90-107,230-238`）。
- t0112_code_f0005：未破坏。`evaluateBeforeExecute` 仍以 `isPostTypeUnlabeledTap` 同源信号构造 `sendLike` 并归发送类（`src/app/src/main/java/com/aiou/agent/agent/action_guardrails.kt:156-163,286-289`）。
- t0112_code_f0007：未破坏且扩围。取消词改走否定感知后，「不要取消，确认删除」不再误判拒绝（`src/app/src/main/java/com/aiou/agent/agent/irreversible_action_gate.kt:71`），「不用取消」同获「不用」标记管辖（同文件 `:30-33`）。

### t0112_code_f0012 - API 续跑被拒一律终态化，忙/配置拒绝与宿主 ASKING 状态分叉

- 严重度：minor
- 锚点：AC-0002（失败状态不一致）
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:350-360`；对比 `src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:763-766,831-837`
- 问题：`submitFollowUpForApi` 返回 false 含过期/墓碑（应终态）、配置无效（`:763`）、执行槽占用竞态（`:764-766` 与控制器预查 `:341` 之间本地任务/OTA 可抢入）三类，控制器无条件把任务置 `blocked_decision` 且不写 `blockedReason`。过期路径正确，但忙/配置类拒绝后任务记录终态不可重试（二次 reply 在 `open_api_controller.kt:340` 返回 409），而宿主会话仍为 ASKING、无墓碑，同一确认经本地打字仍可续跑，跨通道状态不一致。失败方向保守（不误执行），触发需窄竞态或确认期间配置变无效，定 minor。
- 建议：将拒绝原因结构化回传（过期/墓碑→终态并写 `blockedReason`；忙/配置→保留 `ask_user` 供重试），或控制器仅在宿主会话已墓碑时终态化。

## 结论

- 本轮新发现：1 条（minor 1）
- 未进表的提示：文件规模 `src/app/src/main/java/com/aiou/agent/agent/action_guardrails.kt` 433 行、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 2626 行、`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt` 1247 行均达阈值且本 task 净增，按降级规则仅提示，建议后续按门禁/宿主/控制器职责拆分；`containsSendAuthorized`/`containsNonNegated` 手算圈复杂度约 10-12（≥10 提示级，未达 15）。规则表残余边界：「把」宾语间隔超 12 字、「不必删除/未删除」标记缺失、接收方「我」非紧邻发送动词（如「提交了一份报告给我核对」）三类 Round 2 指定例之外表述仍可能误授权，属 spec 风险节「漏判后续扩表」口径，后续扩表时补正反例。语音收音窗在 TTL 前打开、转写跨界返回时协调器派发前无二次 TTL 复核，且打字/API 过期分支置墓碑时未 `cancelAll` 已开收音窗，窗口极窄（重开后 8-20 秒）且多为「窗内已开口」情形，仅提示。过期终态化不写 `blockedReason` 与 f0012 同位。
- 总体判断：PASS。前轮 f0008-f0011 指定路径均真修，f0003/f0005/f0007 未破坏；仅新增 minor f0012（API 忙/配置拒绝终态化过宽），不阻断。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。未授权停手、零下发、确认续跑与拒绝终止主路径成立（`src/app/src/main/java/com/aiou/agent/agent/action_guardrails.kt:156-178`、`src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt:90-107`），否定/后缀/发送方向三绕过指定例均已堵（f0008-f0010 复核行）。
- AC-0002：TICK-VALID，re_verified。拒绝类型化终止成立，打字/API 过期清相位+墓碑、语音重开 TTL 拒绝、API 二次 reply 终态拒绝均有代码落点（见 f0011 复核行位置）。
- AC-0003：TICK-VALID，re_verified。按类授权与跨类隔离成立（`src/app/src/main/java/com/aiou/agent/agent/irreversible_action_gate.kt:62-89`），复合否定与长桥接不授权、「发给小明」授权而「发给了我/提交给我」不授权（f0008/f0010 复核行）。
- AC-0004：TICK-VALID，trust_prior。静态核对风险关闭整门旁路（`src/app/src/main/java/com/aiou/agent/agent/action_guardrails.kt:156`）、删除 defer 精确 reason 匹配且硬停手不 defer；既有用例零回归依赖实施侧 test_cmd exit 0 记录与 `docs/tasks/t0112_irreversible_action_precheck_gate/evidence/blackbox_scope.json`，本轮为静态审查未跑 gradle/pytest。

coverage = 3 / 4

verdict: PASS

## Round 4 (2026-12-10T20:44:11+08:00)

reviewed_scope: 37531feca8f7e3f2

### 前轮 finding 复核

- t0112_code_f0012：已消除。控制器仅当 `runtime.wasIrreversibleConfirmationExpired()` 为真才终态化，且同写 `blocked_decision` + `blockedReason`「不可逆操作确认已过期」+ 清 `pendingQuestion` + `finishedAtMs`（`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:350-367`）；该谓词为宿主墓碑或当前 ASKING 已过期（`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:796-805`、`src/app/src/main/java/com/aiou/agent/agent/live_session_state.kt:24-26`），接口默认无过期语义（`src/app/src/main/java/com/aiou/agent/api/open_api_runtime.kt:37`）、生产实现委托宿主（`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:66-67`）。过期路径：宿主先置墓碑再返回 false（`standalone_agent_host.kt:824-829`），控制器终态化后二次 reply 因状态非 `ask_user` 返回 409、不以答案新建续跑（`open_api_controller.kt:340`）。忙/配置路径：宿主 `startGoalForApi` 配置无效（`:763`）与执行槽占用（`:764-766`）直接返回 false 且不触碰会话状态，此时 ASKING 未过期、墓碑为假（含新 ASKING 呈现时 fresh 状态默认清墓碑，`standalone_agent_host.kt:2056,2066-2067`），控制器保留 `ask_user` 与 `pendingQuestion` 供重试（`open_api_controller.kt:350-367`），重试仍走 ASKING 组合目标（`standalone_agent_host.kt:831-833`）；控制器前置忙碌检查（`open_api_controller.kt:341,343`）同样不改任务状态。TTL 边界微秒竞态下以过期时刻语义终态化，与宿主后续墓碑拒绝一致，不构成跨通道分叉。
- t0112_code_f0008：未破坏。复合否定标记在表（`src/app/src/main/java/com/aiou/agent/agent/irreversible_action_gate.kt:30-33`），「把+宾语」间隔上限 12 管辖（同文件 `:146-149`），桥接外间隔不误判（同文件 `:91-112`）。
- t0112_code_f0009：未破坏。回答段仍按首个全角收尾括号截断（`irreversible_action_gate.kt:69-70`），恢复后缀不入回答。
- t0112_code_f0010：未破坏。发送授权仍走方向约束，「发给了我/提交给我」接收方为我不计授权（`irreversible_action_gate.kt:83-96`）。
- t0112_code_f0011：未破坏。语音重开 TTL 校验（`standalone_agent_host.kt:695-699`）、追问窗关闭置墓碑（同文件 `:1840-1847`）、打字入口墓碑守卫（同文件 `:1037`）、API 入口过期置墓碑（同文件 `:824-829`）均在；API 任务记录终态化一环由 f0012 窄化承接（见上）。
- t0112_code_f0003：未破坏。链步仍 `deferDeleteLabel=true`（`src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt:214`）、仅删除精确 reason 延迟（`src/app/src/main/java/com/aiou/agent/agent/agent_observation_runtime.kt:131`），语义解析后经门禁落停手/确认/拒绝三路（`agent_action_chain.kt:90-107,230-238`）。
- t0112_code_f0005：未破坏。无标签发送仍以 `isPostTypeUnlabeledTap` 同源信号构造 `sendLike` 并归发送类（`src/app/src/main/java/com/aiou/agent/agent/action_guardrails.kt:158-163`）。
- t0112_code_f0007：未破坏。取消词仍走否定感知（`irreversible_action_gate.kt:29,71`），「不用取消」同获「不用」标记管辖（同文件 `:30-33`）。

### 本轮新发现

无（0 条）。

## 结论

- 本轮新发现：0 条
- 未进表的提示：文件规模 `src/app/src/main/java/com/aiou/agent/agent/action_guardrails.kt` 433 行、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 2632 行、`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt` 1254 行均达阈值且本 task 净增，按降级规则仅提示；f0012 窄化分支在测试树无控制器直达用例锚点（`wasIrreversibleConfirmationExpired` 测试零命中），属测试轴缺口，已由 t0162 跟踪（`docs/tasks/t0162_irreversible_expiry_host_wiring_tests/task.md:8`），不重复出 finding；墓碑/过期判定基于单会话全局状态，跨通道归属靠单会话不变量，Round 3 已提示的窄窗残余不升级。
- 总体判断：PASS。f0012 真修（仅过期终态化并写 blockedReason、忙/配置保留 ask_user 可重试、二次 reply 409 不续跑），f0008–f0011、f0003、f0005、f0007 未破坏，无新发现。
- 系统性 follow-up：无新增；宿主过期接线测试缺口已由 t0162 跟踪。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。未授权停手零下发、确认续跑、拒绝终止主路径成立（`action_guardrails.kt:156-178`、`agent_action_chain.kt:91-107`），否定/后缀/发送方向绕过指定例仍堵（f0008–f0010 复核行）。
- AC-0002：TICK-VALID，re_verified。拒绝类型化终止成立（`agent_action_chain.kt:97-107`）；超时清相位+墓碑三入口在位（`standalone_agent_host.kt:824-829,1037,1840-1847`），API 过期终态化写 blockedReason、忙/配置拒绝保留 ask_user、二次 reply 409（`open_api_controller.kt:340,350-367`）。
- AC-0003：TICK-VALID，re_verified。按类授权与跨类隔离成立（`irreversible_action_gate.kt:62-89`），复合否定与长桥接不授权、「发给小明」授权而「发给了我/提交给我」不授权（f0008/f0010 复核行）。
- AC-0004：TICK-VALID，trust_prior。静态核对风险关闭整门旁路（`action_guardrails.kt:156`）、删除 defer 精确 reason 匹配且硬停手不 defer；既有用例零回归依赖实施侧 test_cmd exit 0 记录与 `docs/tasks/t0112_irreversible_action_precheck_gate/evidence/blackbox_scope.json`，本轮为静态审查未跑 gradle/pytest。

coverage = 3 / 4

verdict: PASS
