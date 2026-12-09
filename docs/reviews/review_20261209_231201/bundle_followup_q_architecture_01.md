# bundle_followup_q_architecture_01

## Summary

结论 confirmed（限 main/release 构建，静态）：穷举 src/app/src/main/java + src/app/src/debug/java（测试目录除外）全部 execute/PointerExecutor/home/reset/release 调用点并三分类——【效应动作】actuator.execute 入口 3 处、main 内 PeripheralActuator 构造 2 处、Actuator 效应分发 9 分支行、TextInputRouter 内部 pointer 点击 8 行（+tapper 转发 2 行）、PointerExecutor tap/longPress/swipe 定义 3 处及其内部 click/press/release/home 子步、client.send(back/homescreen) 4 行、launcher startActivity 1 行；【急停释放】emergencyStop 调用 2 处（main）、safeRelease 调用 6 行、reconnect reset 1 行、releaseAll 安装/调用链 2 行；【只读/非屏幕查询】statusInfo 调用 5 行、wakeList/ota_info/wakeSet 3 行、OTA sendControl 2 行、AndroidBleAbsProbe.verifyBleAbs 纯读 1 处。main 内三链（VLM 动作链、系统意图快路径、API 原子操作）全部汇聚 PeripheralActuator.execute 单点，无 main 直调 PointerExecutor.tap/client.send 的效应绕行；Host 内直接调用仅构造（2004）、activePointer 暴露（1390，main 无调用方）、releasePeripheral 急停释放（2087）与 OTA/状态查询。单点 fail-closed 可达须三条件：(1) Host 构造时注入自有实时 snapshotProvider+scopeMode+riskGuardEnabled（读 store），禁止调用方传快照或布尔自证——现状 actuator 本体（294-303）无此三参，仅 launcher 闭包捕 scopeMode（617,1811）、textRouter 闭包捕 riskGuardEnabled（2016-2018），且 snapshot() 无服务时返回 fg=''、locked=false、allowedPackage=false（accessibility_ui_observer.kt:145）须判不可得而拒，白名单/锁屏不可自证；(2) 豁免清单内只拦效应动作——反例存在：无快照时 atomic Home/Back（open_api_controller.kt:139-140）现可合法执行、chain 内 Wait（peripheral_actuator.kt:383-386）与 Finish/ListApps/ReadScreen/RequestImage/Remember 纯回执分支（389-390）、isAllowedOnSelfApp 放行的 Home 逃生动作（action_guardrails.kt:302-307）一刀切必误拒；急停 release/reset（releaseAll 355、safeRelease 280、emergencyStop reset 244、reconnect reset 112）均不经 execute，结构上不破坏，但护栏若下沉到 sendPointer/client.send 层必反噬 safeRelease/emergencyStop；(3) 上层两层语义保留——BlockRiskImmediate 立即终止 BLOCKED_RISK+handoff SAFETY（agent_action_chain.kt:89-99）与 BlockRecoverable 计数 Continue/阈值终止（100-126）、有状态防呆 lastTypeAttempt/lastSubmittedTarget/AvoidGuard（action_guardrails.kt:109-111、agent_action_chain.kt:220,271）属 session 层，ExecutionResult/ActionError 无 handoffKind/terminalStatus/feedbackMessage 字段（agent_contracts.kt:60-66、semantic_actions.kt:84-90），naive 下沉到无状态 actuator（原子路径每调用新建 613）必塌缩为 BLOCKED_EXECUTION（agent_action_chain.kt:243-244,348-353；快路径 local_agent_runtime.kt:339-340），须保留上层 GuardOutcome 映射或给 ExecutionResult 加 guard 通道，原子路径须保留 RISK_BLOCKED 错误码（standalone_agent_host.kt:577 模式）。风险文本须由 actuator 自快照按坐标匹配 clickableTargets 标签自推，不得信调用方 copy 的 suspiciousText（链 191-194 仅 textOf 原始动作、快路径 330 为 goal），否则 f_agent_decision_loop_01 与自证洞保留。Type 级联内 router 点击（116-542）在入口检查后数秒发生且 submit（271,275）无复核、密码预检仅入口（202-209），属入口单点 TOCTOU 残余。各链上下文来源：VLM 链 config 由 Host 1804 observer lambda 与 controller AgentRunConfig（local_agent_controller.kt:55-56）注入，快照逐 step 新鲜取（local_agent_runtime.kt:90,98,128、agent_action_chain.kt:190）；快路径同 observer/config，snap=observer.snapshot()+goal 文本（330）；原子路径 scopeMode 每调用由 scopeModeProvider（main 从未赋值）回落 store.loadConfig（561-563）、riskGuardEnabled 由 standalone_open_api_runtime.kt:70 读 store 后以参数传入 Host（547），外部 API 调用方只控 action 不控 scope/risk，此两参须在 actuator 层改 Host 自取关闭自证。debug 变体绕行见 findings。

## Findings

- [Low][90] src/app/src/debug/java/com/aiou/agent/bridge/BleHidDebugReceiver.kt:161 — debug 变体直调 PointerExecutor/TextInputRouter 与 Type 级联 TOCTOU 绕过 PeripheralActuator.execute 单点护栏
    - ID: f_followup_arch01_01; verification: static
    - Evidence: src/app/src/debug/java/com/aiou/agent/bridge/BleHidDebugReceiver.kt:114 自建 PointerExecutor，161 tap、166/181 longPress、186 swipe、197/202 textRouter.dispatch、206 submit、209 client.send(任意command)、320 activePointer().longPress 全部不经 PeripheralActuator.execute（266 demo 路径除外）; src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1390 activePointer()、1391 activeTextRouter() 为 Host 暴露接缝，main 内零调用方，debug 268-269,318 为唯一消费者; src/app/src/main/java/com/aiou/agent/input/text_input_router.kt:58-59 PointerExecutorTapper 转发，116,123,141,271,275,291,525,542 pointer.tap/longPress 在 Type/Key 的 execute（peripheral_actuator.kt:424,441）入口检查之后数秒逐次发生；202-209 密码预检仅 dispatch 入口，271,275 submit 无锁屏/密码/自身界面复核
    - Impact: debug 构建中经 ADB 广播（token 文件门）可直发任意指针/文本/客户端命令，完全绕过拟收敛到 PeripheralActuator.execute 的快照/锁屏/自身界面/DEV_TEST 护栏；main/release 三链本身无此绕行。Type 级联在入口检查后数秒内逐次 tap（粘贴菜单轮询、软键盘逐键、submit），窗口内画面若切至锁屏/密码框/自身界面，后续点击无法复核，存在误触残余；因密码预检与级联回读在入口、窗口以用户在级联数秒内改变画面为触发条件，实际可达性低。
    - Fix: 删除或收窄 Host 的 activePointer()/activeTextRouter() 暴露；debug 直调改走 actuator.execute，或对 PointerExecutor/TextInputRouter 构造注入同一 Host 自有 guard provider；Type 级联在每 tap/submit 前复核新鲜快照（锁屏/密码/自身界面/作用域），复核失败走 BlockRecoverable/BlockRiskImmediate 语义终止。

## evidence

```json
[
  "效应入口3：src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt:224 actuator.execute(effectiveAction)（VLM链）",
  "效应入口3：src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt:338 actuator.execute(action)（系统意图快路径 runFastPath，仅Launch/DeepLink/Home/Back 332-337）",
  "效应入口3：src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:621 actuator.execute(action)（API原子，613新建PeripheralActuator）",
  "构造main2：src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1807 任务链PeripheralActuator（VLM+快路径共用，1811 launcher捕config.scopeMode）与 :613 原子PeripheralActuator（617 launcher捕scopeMode变量）",
  "效应分发9：src/app/src/main/java/com/aiou/agent/agent/peripheral_actuator.kt:360 Tap、361 LongPress、362 Swipe、365 Type、366 Key、367 Launch、387 Back、388 Home、395 TapElement回退Tap，均在 execute:304 之下",
  "效应分发client.send4：src/app/src/main/java/com/aiou/agent/agent/peripheral_actuator.kt:387-388,439-440 send(back/homescreen)；submit经TextInputRouter:441",
  "效应子步router点击8+转发2：src/app/src/main/java/com/aiou/agent/input/text_input_router.kt:58-59 PointerExecutorTapper转发，116,123,141,271,275,291,525,542 pointer.tap/longPress（ModeMenuClipboardPaster/submit/ensureFocus/keypad，在Type/Key的execute:424,441之下）",
  "效应子步PointerExecutor：src/app/src/main/java/com/aiou/agent/executor/pointer_executor.kt:48 tap、57 longPress、68 swipe 定义，222 home()（215 moveTo内BLE_REL归零子步）、64,82 release（手势正常收尾）",
  "效应launcher：src/app/src/main/java/com/aiou/agent/agent/peripheral_actuator.kt:217 context.startActivity（唯一launch效应行，main调用方仅617,1811闭包+debug270）",
  "急停释放：src/app/src/main/java/com/aiou/agent/agent/peripheral_actuator.kt:355-356 releaseAll→emergencyStop（Actuator接口实现，main无调用方）",
  "急停释放：src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:202-205 HidControl.releaseAll安装→2087 releasePeripheral内activeClient.emergencyStop()；hard_stop.kt:89-92 hardStop=triggerStopOnly+releaseHidOnly",
  "急停释放：src/app/src/main/java/com/aiou/agent/bridge/ble_hid_client.kt:231 emergencyStop定义、244 exchange(reset,writeEmergency)越队列释放；112 authenticateSession重连reset",
  "急停释放：src/app/src/main/java/com/aiou/agent/executor/pointer_executor.kt:94,98,102,107,126,129 safeRelease()调用（withMode失败路径）、277-284定义send(release)尽力释放",
  "只读查询：src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:2026 statusInfo、2028 wakeList、2045 send(ota_info)、408 wakeSet（固件唤醒词配置非屏幕效应）",
  "只读查询：src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1168,1174 OTA sendControl内client.send(command)（ota_*通道，非指针效应）",
  "只读查询：src/app/src/main/java/com/aiou/agent/executor/ble_pointer_preference.kt:128 AndroidBleAbsProbe.verifyBleAbs仅statusInfo+InputDevice枚举无tap；pointer_executor.kt:92,172,197 statusInfo调用",
  "上下文来源VLM：src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1801-1806 observer(packageAllowed=config.scopeMode,protectedFieldsAllowed=!riskGuardEnabled)；local_agent_controller.kt:55-56 AgentRunConfig(riskGuardEnabled,scopeMode)；agent_loop_session.kt:3-5 enforceRiskZones=config.riskGuardEnabled（local_agent_runtime.kt:29）",
  "上下文来源快路径：src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt:330 snap=observer.snapshot().copy(suspiciousText=goal)→331 checkRiskPause（agent_observation_runtime.kt:124-133 locked底线/RiskGuard）",
  "上下文来源原子：src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:70 executeAtomicAction(action,store.loadConfig().riskGuardEnabled)；standalone_agent_host.kt:561-563 scopeModeProvider回落store（main无赋值点，仅测试366）；564-612 service==null时RiskGuard/自身界面/DEV_TEST三分支整段跳过（已知f_agent_host_vlm_02）",
  "语义损失点：src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt:89-99 BlockRiskImmediate→Terminate(BLOCKED_RISK,handoffKind) vs 100-126 BlockRecoverable→guardBlocks++ Continue/阈值Terminate(terminalStatus)；234-244,348-353 actuator失败→failureResult BLOCKED_EXECUTION无handoff",
  "语义损失点：src/app/src/main/java/com/aiou/agent/agent/agent_contracts.kt:60-66 ExecutionResult(ok,reason,textCommitted,error)与semantic_actions.kt:84-90 ActionError(code,message,hint,retryable)均无handoffKind/terminalStatus/feedbackMessage字段",
  "反例路径：src/app/src/main/java/com/aiou/agent/agent/peripheral_actuator.kt:383-390 Wait与Finish/ListApps/ReadScreen/RequestImage/Remember纯回执无屏幕效应；action_guardrails.kt:302-307 isAllowedOnSelfApp放行Home/Finish/Launch非自身/ReadScreen/RequestImage/ListApps/Remember",
  "不可得快照形态：src/app/src/main/java/com/aiou/agent/service/accessibility_ui_observer.kt:145 无服务snapshot()返回UiSnapshot(fg='',locked=false,allowedPackage=false)，148-152空fg重试；144-145类fail-open歧义须在actuator判不可得",
  "debug绕行：src/app/src/debug/java/com/aiou/agent/bridge/BleHidDebugReceiver.kt:114自建PointerExecutor，161 tap、166/181 longPress、186 swipe、197/202 textRouter.dispatch、206 submit、209 client.send(任意command)、320 activePointer().longPress，全部不经PeripheralActuator.execute（266 demo路径除外）",
  "Host暴露接缝：src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1390 activePointer()、1391 activeTextRouter()，main内零调用方，debug 268-269,318为唯一消费者"
]
```

## result

```json
"confirmed"
```
