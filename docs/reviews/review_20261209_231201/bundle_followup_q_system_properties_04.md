# bundle_followup_q_system_properties_04

## Summary

放大成立(UI/API终态被污染)，但默认回归主裁决未被污染。最短链：单Decision actions=[Type(text="",clear_first=true,submit=false),Finish(success)]，前置postClear==null(无可读节点)。段计数：主链放行12段、被拦1段，旁路/条件放行3段。逐段：(1)解析放行-empty+clear_first可解析为Type(vlm_protocol.kt:603-612)；(2)假回执源放行-postClear==null即emptyVerified=true(text_input_router.kt:211-220)；同族f_bridge_02=Api33桥丢弃Boolean恒true(ime_commit_and_readback.kt:96-109)、f_bridge_04=掩码非空即MaskedNonEmpty并允许submit(text_input_router.kt:473-482,234-237)；(3)布尔塌缩放行-countsAsCommitted=verified||unobservable||maskedUnverified(ime_commit_and_readback.kt:198)经handleType变ExecutionResult(ok=true,textCommitted=true)(peripheral_actuator.kt:429-435)，空文本因route==EMPTY但clearFirst为真亦放行；(4)会话状态放行-textCommitted为真清hasUnverifiedTextInput、置hasUnsubmittedTypedDraft=!submit且ok步骤入priorChain(agent_action_chain.kt:224-228,277-290)，诚实文案仅存reason不入布尔；(5)FinishVerifier逐项：gate1 hasUnverifiedTextInput(finish_verifier.kt:86-92)不被inChain覆盖(agent_action_chain.kt:40)但输入已被(3)(4)污染为false故放行，诚实可读mismatch时此门仍拦；gate2表单错误词(:94-102)不被覆盖、独立读当前页，但空框无错误词时放行，可见校验错误时拦；gate3未提交草稿(:104-110)被inChain强制false绕过(agent_action_chain.kt:41)；gate4 blocked/NO_CHANGE(:112-127)被强制PROGRESSED/false绕过(:42-53)，且ok步骤已清lastStepWasBlocked(:264)；gate5极值/全量(:129-138)仅部分保留——零滑动+可滚动列表仍拦(:152-157)、链尾Swipe时PROGRESSED+非边界反触发midScroll仍拦(:159-167)，但链尾Type且此前滑过时hasUnconfirmedScroll被强制false而放行，非极值goal不触发；(6)终态生成放行-Verify Allow后finishTask直接STATUS_FINISHED/SUCCESS无二次核对(agent_action_chain.kt:55-65,70-73)；(7)UI放行-LocalAgentController将result.status逐字落盘TaskRecord(local_agent_controller.kt:29-45)，渲染器STATUS_FINISHED->READY卡/已完成(chat_stream_renderer.kt:988-1007,task_notebook.kt:91)，且recordVersion/语音FINAL_RESULT同步播报完成；(8)API账本放行-toApiResult逐字copy status/reply/steps(standalone_open_api_runtime.kt:174-182)，OpenApiController.finishTask写入ApiTaskView并经GET /v1/tasks/{id}返回(open_api_controller.kt:229-248,54-67)，historyJson同源逐字记录(standalone_open_api_runtime.kt:137-156)，两汇均无复核；(9)回归主裁决被拦(唯一主链拦截段)-轮询见finished后run_scenarios以状态图复核，默认图filled_form要求终采前样本元素含form_text且final_home终采命中(run_regression.py:325-336;flow_benchmark.py:378-388,292,309)，从未上屏时oracle_failed/passed=false，前置force-stop清空靶场旧表单(device_adb.py:71-74)，图缺失时finished亦oracle_failed(run_regression.py:326-328)；(10)旁路条件放行3段：KPI文字一次上屏率源自端侧steps_jsonl的previous_screen_changed/changed==是(flow_kpis.py:112-122;harness_api.py:51-71;agent_observation_runtime.kt:197-201)，不经图裁决，多轮任务中结构变化即可记上屏(同链终结时该步可能无后继step行而不计数)，completed_scenarios用oracle后passed故被拦；flash仅放大到操作者终端结论{flashed:true}(firmware_flash.py:266-269,359-368，写前备份/布局校验:212-247拦、rollback有verify-flash:304-317对照)，全仓无自动消费者进入UI/API/回归，属并行假成功终端；DEV_TEST恢复仅warning静默(device残留DEV_TEST/步数上限)且只恢复快照已有键(run_regression.py:286-295，切入只验scope_mode:224-229)，污染设备状态而非ScenarioResult，主裁决不受影响。图拦不住的类别：reply_only/空条件自定义节点(仅凭finish_reply或真空匹配，flow_benchmark.py:193-218)、图未建模效果(提交落库、样本后清空/覆盖、设置与固件旁路状态)、采样源为端侧observation元素(device_adb.py:174-186)非任务汇报但亦非第二物理通道。

## Findings

No findings.

## evidence

```json
[
  "src/app/src/main/java/com/aiou/agent/agent/vlm_protocol.kt:603-612 — text为空且clear_first=true可解析为AgentAction.Type，最短链动作可达",
  "src/app/src/main/java/com/aiou/agent/input/text_input_router.kt:211-220 — 空清空postClear==null时emptyVerified=true，cleared=false仍verified；:364-371,473-482 — Unobservable/MaskedNonEmpty三态回执源",
  "src/app/src/main/java/com/aiou/agent/input/ime_commit_and_readback.kt:96-109,198 — Api33ImeBridge丢弃InputConnection返回值恒true；countsAsCommitted塌缩三态",
  "src/app/src/main/java/com/aiou/agent/agent/peripheral_actuator.kt:424-435 — receipt.countsAsCommitted()变ok=true/textCommitted=true，EMPTY+clearFirst豁免",
  "src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt:224-228,277-290,200-207 — ok步骤入priorChain；textCommitted清hasUnverified；同链Finish以priorChain非空判定inChainAfterProgress",
  "src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt:36-54 — inChain覆盖draft/blocked/outcome/boundary/digest/visual/scroll，但hasUnverifiedTextInput与currentIndexed不覆盖",
  "src/app/src/main/java/com/aiou/agent/agent/finish_verifier.kt:86-138,152-167 — 逐项门：hasUnverified未提交/表单错误保留，draft/blocked/NO_CHANGE被上行覆盖绕过，极值门零滑动与Swipe尾保留、Type尾放行",
  "src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt:55-73 — Allow后finishTask无二次核对直接STATUS_FINISHED+FinishStatus.SUCCESS",
  "src/app/src/main/java/com/aiou/agent/agent/local_agent_controller.kt:29-45 与 src/app/src/main/java/com/aiou/agent/ui/chat_stream_renderer.kt:988-1007 — status逐字落盘TaskRecord，UI渲染READY/已完成卡",
  "src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:174-182 与 src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:229-248,54-67 — API账本逐字copy status/reply/steps并对外返回finished，无复核",
  "tests/e2e/run_regression.py:325-336 与 tests/e2e/flow_benchmark.py:378-388,292 — 默认图要求filled_form在终采前样本含form_text，假finished转oracle_failed，主裁决被拦；无图亦拦:326-328",
  "tests/e2e/device_adb.py:71-74,174-186 — start_test_app先force-stop清旧表单；采样走端侧observation元素而非任务汇报",
  "tests/e2e/flow_benchmark.py:193-218 — reply_only节点仅凭explicit_reply即真、空条件真空匹配，自定义图含此类节点时图拦不住汇报污染",
  "tests/e2e/flow_kpis.py:112-122 与 tests/e2e/harness_api.py:51-71 — KPI文字上屏由端侧log changed标志派生、不经图裁决，多轮场景条件污染；completed用oracle passed:80-82",
  "scripts/firmware_flash.py:266-269,359-368,304-317 — run_flash写后无verify-flash直接flashed:true，rollback有verify-flash对照；写前校验:212-247保留",
  "tests/e2e/run_regression.py:224-229,286-295 — 切入只验scope_mode；恢复只覆快照键且失败仅logger.warning，无回读、不改ScenarioResult"
]
```

## result

```json
"confirmed"
```
