# bundle_local_agent_decision_loop

## responsibilities

- 智能体决策循环核心：观察构建、单轮多步动作链执行与逐歩复检、执行后结构回读与停滞判定（src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt:130, src/app/src/main/java/com/aiou/agent/agent/agent_observation_runtime.kt:27）
- 端侧护栏：来电横幅/自身界面硬门禁、发送前上屏校验、重复发送拦截、风险文本停手、防重复黑名单（src/app/src/main/java/com/aiou/agent/agent/action_guardrails.kt:106, src/app/src/main/java/com/aiou/agent/agent/risk_guard.kt:58, src/app/src/main/java/com/aiou/agent/agent/anti_repeat_guard.kt:58）
- 观察与回执：分区索引元素模型、目标解析、结构/视觉差量、四档_Tier结果、三级观察分流（src/app/src/main/java/com/aiou/agent/agent/observation_models.kt:23, src/app/src/main/java/com/aiou/agent/agent/honest_receipt_diff.kt:65, src/app/src/main/java/com/aiou/agent/agent/observation_triage.kt:9）
- 终态与记忆：Finish 一致性复核、小账本、步骤轨迹账本与早期胶囊、系统提示词按启用工具动态组装（src/app/src/main/java/com/aiou/agent/agent/finish_verifier.kt:21, src/app/src/main/java/com/aiou/agent/agent/task_notebook.kt:30, src/app/src/main/java/com/aiou/agent/agent/step_memory_ledger.kt:131, src/app/src/main/java/com/aiou/agent/agent/prompt_assembler.kt:30）
- 持久化状态编解码、系统意图快路径、急停控制器与全局停止枢纽（src/app/src/main/java/com/aiou/agent/agent/agent_state.kt:6, src/app/src/main/java/com/aiou/agent/agent/system_intent.kt:48, src/app/src/main/java/com/aiou/agent/agent/hard_stop.kt:4）

## interfaces

- 内部契约接口 FrameSource/UiObserver/Decider/Actuator/AgentFeedback/HarnessToolbox 与 AgentRunConfig/RunResult/ExecutionResult（src/app/src/main/java/com/aiou/agent/agent/agent_contracts.kt:38, src/app/src/main/java/com/aiou/agent/agent/agent_contracts.kt:100），循环状态集中在 AgentLoopSession（src/app/src/main/java/com/aiou/agent/agent/agent_loop_session.kt:3）
- 语义动作解析输出 SemanticResolution、类型化 ActionError/ActionErrorCode、FinishStatus 三态、滑动方向/幅度枚举（src/app/src/main/java/com/aiou/agent/agent/semantic_actions.kt:8, src/app/src/main/java/com/aiou/agent/agent/semantic_actions.kt:56, src/app/src/main/java/com/aiou/agent/agent/semantic_actions.kt:221）
- 护栏Outcome GuardOutcome.Allow/BlockRiskImmediate/BlockRecoverable、RiskHandoffKind 三档交接、ObservationTier 三级分流（src/app/src/main/java/com/aiou/agent/agent/action_guardrails.kt:66, src/app/src/main/java/com/aiou/agent/agent/risk_guard.kt:21, src/app/src/main/java/com/aiou/agent/agent/observation_triage.kt:3）
- 上游 LocalAgentRuntime 负责主循环/步数与时长上限/决策有效性/纯查询工具，单元类被其组合调用（跨包上下文已读以核对调用顺序）

## dependencies

- org.json（状态编解码）与 TextInputReceipt 类型（src/app/src/main/java/com/aiou/agent/agent/agent_state.kt:3, src/app/src/main/java/com/aiou/agent/agent/agent_contracts.kt:3）
- 下游 LocalAgentStore 以 SecretStore 加密落盘 AgentState.encode 结果、AgentBackup.seal 密封导出备份，单元内 encode 明文仅为内存中间表示（跨包核对 local_agent_store.kt:38,92 与 secret_store.kt:95）
- HarnessToolbox 实现（下游宿主）提供元素解析、应用列表、读屏、记忆与前台标签；UiObserver 实现提供快照/索引观察/内容签名
- LocalAgentRuntime 状态常量与 ACTION 解析上限 MAX_CHAIN_ACTIONS 由单元外 vlm_protocol 提供，链内再做运行时截断兜底（src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt:138）

## flows

- 每轮：riskPause 预检→取帧/缓存复用→buildObservation（含三级分流、账本/胶囊/avoid 清单注入）→Decider 决策→有效性与模型自报风险检查→Finish 复核或动作链
- 动作链每步：急停检查→快照风险文本检查→包名/聚焦中途跳变检查→Finish 特殊处理→语义解析→执行前护栏→AvoidGuard→Actuator 执行→记录执行状态（src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt:188）
- 链后：等待新帧→ObservationDiffer 结构差量→StepOutcomeClassifier 四档→ledger/AvoidGuard 记录→停滞双阈值判定（src/app/src/main/java/com/aiou/agent/agent/agent_observation_runtime.kt:143, src/app/src/main/java/com/aiou/agent/agent/agent_observation_runtime.kt:205）
- 系统意图快路径（单元外 runtime 调用 IntentFastPath.resolve）只处理短确定命令：测试应用/设置/桌面/返回/深链接，复合句回落视觉循环（src/app/src/main/java/com/aiou/agent/agent/system_intent.kt:57）

## constraints

- 坐标归一化 0..1000；语义滑动避开顶栏160/底栏840/左右120..880安全区（src/app/src/main/java/com/aiou/agent/agent/semantic_actions.kt:92）
- 风险拦截关闭时仍保留锁屏硬底线，DEV_TEST 应用围栏不随开关放开（src/app/src/main/java/com/aiou/agent/agent/agent_observation_runtime.kt:123, src/app/src/main/java/com/aiou/agent/agent/risk_guard.kt:69）
- 密码字段默认禁止解析/点击，元素文本密码以 \*\*\* 掩码（src/app/src/main/java/com/aiou/agent/agent/observation_models.kt:54, src/app/src/main/java/com/aiou/agent/agent/observation_models.kt:169）
- 小账本上限 30 条/160 字/进度80字并去重；步骤账本保留最近5步与早期胶囊；连发由运行时截断到 MAX_CHAIN_ACTIONS（src/app/src/main/java/com/aiou/agent/agent/task_notebook.kt:80, src/app/src/main/java/com/aiou/agent/agent/step_memory_ledger.kt:250）
- 自身界面默认仅允许离开类动作（home/非自身launch/finish及只读工具），提示词文案较护栏实现更严（src/app/src/main/java/com/aiou/agent/agent/action_guardrails.kt:302, src/app/src/main/java/com/aiou/agent/agent/prompt_assembler.kt:171）

## decisions

- 诚实回执：结构无变化、页面切换、新弹窗、自绘视觉变化、空树视觉回退分开判定，滑动到底显式标注（src/app/src/main/java/com/aiou/agent/agent/honest_receipt_diff.kt:57）
- 结果四档 PROGRESSED/WRONG_PAGE/NO_CHANGE/UNCERTAIN 与 AvoidGuard 作用域/全局规则、连续 Wait 上限2（src/app/src/main/java/com/aiou/agent/agent/anti_repeat_guard.kt:3, src/app/src/main/java/com/aiou/agent/agent/anti_repeat_guard.kt:253）
- Finish 复核对零操作聊天、只读目标、草稿-only 目标、重复发送拦截后结案等情形放行，对未上屏/未提交/NO_CHANGE 拦截/表单错误/极值未触底拒绝（src/app/src/main/java/com/aiou/agent/agent/finish_verifier.kt:79）
- 风险提交词以词边界+场景后缀+否定前缀+短标签长度区分品牌子串/中间页/长描述与真提交（src/app/src/main/java/com/aiou/agent/agent/risk_guard.kt:131, src/app/src/main/java/com/aiou/agent/agent/risk_guard.kt:196）
- AgentState 当前 VERSION=3，decode 接受 2..3 且对后加字段缺失给默认值；硬停 trigger 快照后锁外回调、注册于停止后立即取消（src/app/src/main/java/com/aiou/agent/agent/agent_state.kt:68, src/app/src/main/java/com/aiou/agent/agent/hard_stop.kt:12）

## evidence

- src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt:178
- src/app/src/main/java/com/aiou/agent/agent/agent_observation_runtime.kt:155
- src/app/src/main/java/com/aiou/agent/agent/action_guardrails.kt:113
- src/app/src/main/java/com/aiou/agent/agent/risk_guard.kt:63
- src/app/src/main/java/com/aiou/agent/agent/finish_verifier.kt:60
- src/app/src/main/java/com/aiou/agent/agent/honest_receipt_diff.kt:14
- src/app/src/main/java/com/aiou/agent/agent/semantic_actions.kt:113
- src/app/src/main/java/com/aiou/agent/agent/agent_state.kt:70
- src/app/src/test/java/com/aiou/agent/agent/ActionChainingTest.kt:105
- src/app/src/test/java/com/aiou/agent/agent/HarnessAntiRepeatAndFinishTest.kt:162
- src/app/src/test/java/com/aiou/agent/agent/SuperappGuardrailsTest.kt:327

## uncertainties

- 本轮全静态审阅未运行构建/测试，所有结论为源码事实或静态推断，运行事实未验证
- AvoidGuard globalRepeat 规则永不失效是否任务内永久黑名单的设计意图，单元内无规格确认（src/app/src/main/java/com/aiou/agent/agent/anti_repeat_guard.kt:136）
- 链内 Finish 将 priorChain 非空视为已推进可能是有意优化，现有测试仅覆盖表单错误拒绝后回读场景，未覆盖 Type(submit=false) 同链 Finish 与滑动未触底同链 Finish（src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt:41）
- AgentState.decode 的强转假设在损坏/旧版快照下的实际触发概率与上层兜底行为未实测；静态可见下游 load 无 catch，但正常写入路径有往返自检（src/app/src/main/java/com/aiou/agent/agent/agent_state.kt:212）
- acquireStepFrame 在 cachedSignature 为 null 时接受任意签名复用缓存帧，无签名观察者下跨内容变化的 stale 风险是否可接受未在单元内说明（src/app/src/main/java/com/aiou/agent/agent/agent_observation_runtime.kt:20）
- HardStopController.reset 清空未执行回调的契约：单元外注册方（VLM/语音等）是否都保证注销、reset 时机是否可能在途未逐一追踪（src/app/src/main/java/com/aiou/agent/agent/hard_stop.kt:51）

## Findings

- [High][80] src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt:192 — 坐标 Tap 与语义 Swipe 绕过风险文本硬门禁

    - ID: f_agent_decision_loop_01; verification: static
    - Evidence: src/app/src/main/java/com/aiou/agent/agent/action_chaining.kt:58 textOf 对 Tap/Swipe 返回空串，LongPress 无目标亦为空; src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt:191 每步风险文本仅取 textOf(原始动作)，且在语义解析前执行 checkRiskPause; src/app/src/main/java/com/aiou/agent/agent/risk_guard.kt:65 actionNotice 仅来自 snapshot.suspiciousText；坐标落点匹配到的按钮 label/viewId 从未进入 RiskGuard; src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt:210 解析为坐标后只过 ActionGuardrailState 与 AvoidGuard，未对匹配目标做支付/删除/密码类文本判定
    - Impact: 触发条件：模型以 risk=false 输出 Tap(x,y)/坐标 LongPress 或带 containerTarget 的 Swipe，目标为确认支付、删除订单等短标签按钮且页面无锁屏/密码框/黑屏/来电等快照硬条件。此时端侧不暂停直接执行不可逆动作，仅剩模型自报 risk 的单层保护，与 RiskGuard 硬门禁定位不符。
    - Fix: 语义解析后、护栏前，用 stepSnap.clickableTargets/IndexedElement 匹配落点 label+viewId 并以 suspiciousText（非输入语境）重跑 RiskGuard.notice；Swipe containerTarget 纳入风险文本。修复位置：agent_action_chain runChainStep 解析后复检段，并复用/提取 action_guardrails 的目标匹配逻辑。

- [Medium][92] src/app/src/main/java/com/aiou/agent/agent/semantic_actions.kt:137 — 长滑小容器时 coerceIn 上下界倒置抛异常中断任务

    - ID: f_agent_decision_loop_02; verification: static
    - Evidence: src/app/src/main/java/com/aiou/agent/agent/semantic_actions.kt:127 availH/availW 仅下限 160，LONG 分支在 :137 与 :153 调用 coerceIn(220, availH/availW); src/app/src/main/java/com/aiou/agent/agent/semantic_actions.kt:194 clampContainerToSafeZone 对高度/宽度 160..219 的容器原样保留（小于160才扩为240）; src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt:210 SemanticActionResolver.resolve 调用无 try/catch，异常穿透 runChainStep 与 executeActionChain
    - Impact: 容器高度或宽度在 160..219（归一化）且 magnitude=long 时，coerceIn(220, avail) 的 min 大于 max 必然抛 IllegalArgumentException，动作链以未捕获异常终止而非返回可恢复的 TARGET_NOT_FOUND 类错误；短滑不受影响。
    - Fix: SPAN 上界改为 max(220, availH/availW) 或按比例先 clamp 上限；并补小容器 long 四方向单测。修复位置：semantic_actions.kt SemanticSwipePlanner.plan 纵/横 LONG 分支。

- [Medium][62] src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt:41 — 同链 Finish 仅凭 priorChain 非空即强制放行多项终态核对

    - ID: f_agent_decision_loop_03; verification: static
    - Evidence: src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt:41 inChainAfterProgress 时强制 hasUnsubmittedTypedDraft=false、lastOutcome=PROGRESSED，blocked/swipeBoundary/digest/visual/hasUnconfirmedScroll 均置假; src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt:202 priorChain.isNotEmpty() 即视为 true，其中可含纯 Wait 或 submit=false 的 Type; src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt:277 Type 未 submit 时同步动作已将 hasUnsubmittedTypedDraft 置 true，随后被强制覆盖; src/app/src/main/java/com/aiou/agent/agent/finish_verifier.kt:104 独立轮次下未提交草稿与极值滑动未确认到底（:159）都会拒绝 success，同链行为不一致
    - Impact: 单轮 actions=[Wait/Type(submit=false)/Swipe, Finish(success)] 可绕过上一轮 NO_CHANGE/blocked、未提交草稿、未确认触底检查直接结案；仅表单校验错误与未确认上屏检查仍保留。属静态推断的疑似绕过，设计意图未在单元内确证。
    - Fix: 仅覆盖尚无链内回读的陈旧读回字段（lastOutcomeTier 等），保留同步更新的 hasUnsubmittedTypedDraft/hasUnconfirmedScroll 语义；纯 Wait 不计作 progress，或对链内 Finish 先 AbortAndReadback 再复核。修复位置：verifyAndFinishOrContinue 的参数构造与 runChainStep 的 inChainAfterProgress 传参。

- [Low][62] src/app/src/main/java/com/aiou/agent/agent/agent_observation_runtime.kt:193 — AvoidGuard 仅按链尾回读记录，链内重复与连续等待当轮不计数

    - ID: f_agent_decision_loop_04; verification: static
    - Evidence: src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt:220 每步先 evaluateBeforeExecute，但 :227 的 recordExecuted 只更新 guardrails/session，不调 avoidGuard.recordStepOutcome; src/app/src/main/java/com/aiou/agent/agent/agent_observation_runtime.kt:193 链后仅以 tail 调用一次 recordStepOutcome；tail 为 Wait 时 anti_repeat_guard.kt:130 只加1; src/app/src/main/java/com/aiou/agent/agent/anti_repeat_guard.kt:96 拦截与计数均依赖 recordStepOutcome 的历史
    - Impact: 同一 Decision 连发（上限4步）内原样 tap/swipe/wait 在当轮不会被计数或拦截，直到下一轮回读按链尾记一笔才可能入黑名单；页面在连发中途跳转时同坐标盲连可能误点新页（发送类重复由 ActionGuardrailState 逐歩记录故不受影响）。
    - Fix: 每步执行后同步 provisional outcome（下一步快照与 stepSnap 做轻量差量）或至少维护链内同签名重复计数，evaluate 前更新 consecutiveWaits/recentAttempts，并与链后 recordReadback 去重。修复位置：agent_action_chain runChainStep/recordExecuted 与 agent_observation_runtime recordReadback。

- [Low][85] src/app/src/main/java/com/aiou/agent/agent/step_memory_ledger.kt:167 — 步骤账本早期胶囊每步全量重渲染且无上限，成本随步数线性膨胀

    - ID: f_agent_decision_loop_05; verification: static
    - Evidence: src/app/src/main/java/com/aiou/agent/agent/step_memory_ledger.kt:134 entries 只追加从不裁剪; src/app/src/main/java/com/aiou/agent/agent/step_memory_ledger.kt:167 earlyCapsule 每次渲染 subList(0,cutoff) 全部早期条目并调用全量 validate; src/app/src/main/java/com/aiou/agent/agent/step_memory_ledger.kt:72 validate 对每个步号新建 Regex 在整个胶囊文本上搜索; src/app/src/main/java/com/aiou/agent/agent/agent_observation_runtime.kt:99 每轮 buildObservation 都注入 earlyCapsule
    - Impact: 步数上限可达数百步时，每步提示词胶囊为 O(n)、累计处理为 O(n²)，端侧字符串/正则开销与发往模型的 token 随任务时长单调增长，recent-5 窗口的上下文控制目标被全历史胶囊抵消。
    - Fix: 增量滚动胶囊：已胶囊化条目只合并新增段并设总长上限，正则提为预编译常量且校验结果缓存；渲染后早期条目可压缩存储。修复位置：StepMemoryLedger.earlyCapsule/renderNeutralCapsule 与 StepCapsuleValidator。

- [Low][90] src/app/src/main/java/com/aiou/agent/agent/task_notebook.kt:11 — NotebookSnapshot.entries 不参与相等性且与 notes 平行列表易错位

    - ID: f_agent_decision_loop_06; verification: static
    - Evidence: src/app/src/main/java/com/aiou/agent/agent/task_notebook.kt:11 data class 主构造仅 notes/progress/truncated，entries 是体内 var，生成 equals/hashCode 不含步号/来源元数据; src/app/src/main/java/com/aiou/agent/agent/task_notebook.kt:67 snapshot 靠 withEntries 事后赋值维持 notes 与 entries 对齐，无长度不变量校验; src/app/src/test/java/com/aiou/agent/agent/TaskNotebookTest.kt:266 测试用未设 entries 的 NotebookSnapshot 做相等断言，元数据差异不可见
    - Impact: 依赖 Snapshot 相等/哈希的去重或断言会忽略 step/source 差异；手工构造或 withEntries 传入异长列表时 notes 与 entries 错位，下游按索引取步号/来源会张冠李戴。
    - Fix: entries 移入主构造并由其派生 notes（或构造时校验两者长度相等），或为 NotebookSnapshot 自定义 equals/hashCode 纳入 entries。修复位置：task_notebook.kt NotebookSnapshot 与 TaskNotebook.snapshot。

- [Low][70] src/app/src/main/java/com/aiou/agent/agent/prompt_assembler.kt:83 — 禁用工具仅靠提示词裁剪，执行端无校验且文案仍泄露 finish/wait

    - ID: f_agent_decision_loop_07; verification: static
    - Evidence: src/app/src/main/java/com/aiou/agent/agent/prompt_assembler.kt:27 声称禁用工具绝不出现在提示词中; src/app/src/main/java/com/aiou/agent/agent/prompt_assembler.kt:83 该行无条件包含 finish(partial/blocked) 与连续等待约束，未按 activeSet 门控 FINISH/WAIT; src/app/src/main/java/com/aiou/agent/agent/agent_contracts.kt:100 AgentRunConfig 无 enabledTools 字段；agent_action_chain.kt:224 actuator.execute 前未按 toolbox.enabledTools 校验动作类型
    - Impact: 若上层配置工具子集，模型幻觉或被屏幕注入诱导输出禁用动作时仍会被解析并执行（当前生产默认全量工具时无实际影响）；提示词中的无条件 finish/wait 文案还会诱导已禁用动作，与文档声明不一致。
    - Fix: 在 parse/chain 边界建立动作到 HarnessTool 的映射并拒绝禁用工具（返回可恢复 typed error），运行配置注入 enabledTools；prompt_assembler 第83行文案按 FINISH/WAIT 启用状态门控。修复位置：agent_contracts AgentRunConfig、agent_action_chain runChainStep、prompt_assembler assembleSystemPrompt。

- [Low][65] src/app/src/main/java/com/aiou/agent/agent/hard_stop.kt:89 — 硬停串行等待全部取消回调后才释放 HID，总耗时与异常未隔离

    - ID: f_agent_decision_loop_08; verification: static
    - Evidence: src/app/src/main/java/com/aiou/agent/agent/hard_stop.kt:37 trigger 顺序执行全部 cancel 回调，无超时无并行，慢回调延迟后续取消与返回; src/app/src/main/java/com/aiou/agent/agent/hard_stop.kt:89 hardStop 先 triggerStopOnly 再 releaseHidOnly，返回的 elapsed 仅含 trigger 阶段，类头 :3 声称1秒内释放 HID; src/app/src/main/java/com/aiou/agent/agent/hard_stop.kt:85 listener 已 runCatching 包裹，releaseHidOnly 无保护，releaseAll 抛异常直接穿透
    - Impact: 急停时任一取消回调阻塞会推迟 HID 松键，实际总耗时可超过以 trigger elapsed 断言的1秒预算；HID release 异常会让上层 hardStop 调用以异常退出（停止状态已置位，但后续收尾可能中断）。
    - Fix: HID release 置于取消回调之前或与之并行，对每个 cancel 设小超时/并发执行，release 纳入 runCatching 并计入总耗时。修复位置：hard_stop.kt AgentStopHub.hardStop 与 HardStopController.trigger。

- [Low][80] src/app/src/test/java/com/aiou/agent/agent/HardStopTest.kt:65 — HardStopTest 安装全局单例 HID 后未还原而污染同进程其他测试

    - ID: f_agent_decision_loop_09; verification: static
    - Evidence: src/app/src/test/java/com/aiou/agent/agent/HardStopTest.kt:65 installHid 自定义实现并 hardStop 后无 finally/@After 恢复 NoOpHidControl 与 controller.reset; src/app/src/main/java/com/aiou/agent/agent/hard_stop.kt:60 AgentStopHub 为进程级单例，hid/listener/stopped 均为可变全局状态
    - Impact: 同 JVM 后续依赖 hub controller 未停止或默认 HID 的测试可能假通过/假失败，失败与执行顺序相关且难复现；仓库其他测试类已有 installHid(NoOp)+reset 的清理范式，本类独缺。
    - Fix: 在 HardStopTest 增加 @After 或 finally：installHid(NoOpHidControl)、installStopListener(null)、controller().reset()；或为 AgentStopHub 增加仅测试可见的重置入口。修复位置：HardStopTest hub 用例。

- [Info][92] src/app/src/main/java/com/aiou/agent/agent/semantic_actions.kt:99 — 存在无消费者的死成员：DEFAULT_CONTENT_RECT 与 diff 的 added/removedElements

    - ID: f_agent_decision_loop_10; verification: static
    - Evidence: src/app/src/main/java/com/aiou/agent/agent/semantic_actions.kt:99 private val DEFAULT_CONTENT_RECT 全仓搜索仅声明处一处，无引用; src/app/src/main/java/com/aiou/agent/agent/honest_receipt_diff.kt:52 addedElements/removedElements 在 :161/:191/:232 填充，但全仓无读取方
    - Impact: 无功能影响；死载荷使维护者误以为下游消费结构增量，而实际信息已在 summaryText 中，徒增构造与字段理解成本。
    - Fix: 删除 DEFAULT_CONTENT_RECT；added/removedElements 或接入真实消费者/测试断言，或删除字段并同步所有构造点。修复位置：semantic_actions.kt 与 honest_receipt_diff.kt ObservationDiff。

## views

```json
{
  "security": {
    "status": "completed",
    "reviewer": "subagent_local_agent_decision_loop"
  },
  "correctness": {
    "status": "completed",
    "reviewer": "subagent_local_agent_decision_loop"
  },
  "contracts": {
    "status": "completed",
    "reviewer": "subagent_local_agent_decision_loop"
  },
  "performance": {
    "status": "completed",
    "reviewer": "subagent_local_agent_decision_loop"
  },
  "design": {
    "status": "completed",
    "reviewer": "subagent_local_agent_decision_loop"
  },
  "robustness": {
    "status": "completed",
    "reviewer": "subagent_local_agent_decision_loop"
  },
  "tests": {
    "status": "completed",
    "reviewer": "subagent_local_agent_decision_loop"
  },
  "documentation": {
    "status": "completed",
    "reviewer": "subagent_local_agent_decision_loop"
  }
}
```

## files_reviewed

```json
[
  "src/app/src/main/java/com/aiou/agent/agent/action_chaining.kt",
  "src/app/src/main/java/com/aiou/agent/agent/action_guardrails.kt",
  "src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt",
  "src/app/src/main/java/com/aiou/agent/agent/agent_contracts.kt",
  "src/app/src/main/java/com/aiou/agent/agent/agent_loop_session.kt",
  "src/app/src/main/java/com/aiou/agent/agent/agent_observation_runtime.kt",
  "src/app/src/main/java/com/aiou/agent/agent/agent_state.kt",
  "src/app/src/main/java/com/aiou/agent/agent/anti_repeat_guard.kt",
  "src/app/src/main/java/com/aiou/agent/agent/finish_verifier.kt",
  "src/app/src/main/java/com/aiou/agent/agent/hard_stop.kt",
  "src/app/src/main/java/com/aiou/agent/agent/honest_receipt_diff.kt",
  "src/app/src/main/java/com/aiou/agent/agent/live_session_state.kt",
  "src/app/src/main/java/com/aiou/agent/agent/observation_models.kt",
  "src/app/src/main/java/com/aiou/agent/agent/observation_triage.kt",
  "src/app/src/main/java/com/aiou/agent/agent/prompt_assembler.kt",
  "src/app/src/main/java/com/aiou/agent/agent/risk_guard.kt",
  "src/app/src/main/java/com/aiou/agent/agent/semantic_actions.kt",
  "src/app/src/main/java/com/aiou/agent/agent/step_memory_ledger.kt",
  "src/app/src/main/java/com/aiou/agent/agent/system_intent.kt",
  "src/app/src/main/java/com/aiou/agent/agent/task_notebook.kt",
  "src/app/src/test/java/com/aiou/agent/agent/ActionChainingTest.kt",
  "src/app/src/test/java/com/aiou/agent/agent/ActionGuardrailStateTest.kt",
  "src/app/src/test/java/com/aiou/agent/agent/AdaptiveWaitTest.kt",
  "src/app/src/test/java/com/aiou/agent/agent/HardStopTest.kt",
  "src/app/src/test/java/com/aiou/agent/agent/HarnessAntiRepeatAndFinishTest.kt",
  "src/app/src/test/java/com/aiou/agent/agent/HarnessObservationTriageTest.kt",
  "src/app/src/test/java/com/aiou/agent/agent/HarnessSelfDrawnListAndExtremumTest.kt",
  "src/app/src/test/java/com/aiou/agent/agent/HarnessSemanticActionsTest.kt",
  "src/app/src/test/java/com/aiou/agent/agent/HarnessStepMemoryTest.kt",
  "src/app/src/test/java/com/aiou/agent/agent/HarnessTextInputReceiptTest.kt",
  "src/app/src/test/java/com/aiou/agent/agent/SuperappGuardrailsTest.kt",
  "src/app/src/test/java/com/aiou/agent/agent/SystemIntentTest.kt",
  "src/app/src/test/java/com/aiou/agent/agent/TaskNotebookTest.kt",
  "src/app/src/test/java/com/aiou/agent/agent/open_api_risk_config_test.kt",
  "src/app/src/test/java/com/aiou/agent/agent/risk_guard_toggle_test.kt",
  "src/app/src/test/java/com/aiou/agent/agent/station_picker_observation_test.kt"
]
```
