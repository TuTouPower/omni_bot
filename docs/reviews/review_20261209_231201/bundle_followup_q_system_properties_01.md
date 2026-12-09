# bundle_followup_q_system_properties_01

## Summary

fail-closed 成立（仅超预算量级问题，静态上界）：spec:45 外部仅连用户配置多模态模型、离线仅 ASR/TTS，断网时决策链停摆但无迟到/重放执行。VlmClient 为同步单次 call.execute()，无异步回调、无内部重试，迟到响应在超时/取消后随 IOException 被丢弃，永不解析执行；一切 IOException（连接/读/整调用超时、DNS、中断、取消）统一归 transport，http\_\* 与解析失败同走 error 分支，执行前零动作。LocalAgentRuntime 对 error 仅 stuck++，达阈值（默认3）以 stopped_stuck 终态停机，未达阈值的 Continue 是全新一轮请求（同签名复用缓存帧则同 frameSeq、签名变化则取新帧新 seq），失败尝试本身从不执行；响应 frameSeq 必须等于该次请求帧（缺失/错配即 blocked_stale 终态），decide 返回后先查急停、再查帧序、再复核锁屏/风险/前台包名，跨应用切换直接丢弃该决策重取帧，每条连发动作执行前再查 stop/风险/护栏、PeripheralActuator 入口再查 stop。HardStop 在 execute 前注册取消回调（已停机时注册即取消）、finally 注销，在途 Call 可被即时取消且取消后 runtime 在 validity 前以 stopped 终态退出。残余边界（非重放）：一次在 95s 内返回的慢速成功响应，若同包未锁屏且风险复核通过仍会被执行——post-decide 复核不比对同包内容签名，其陈旧窗口即本次推理时延，与超预算同源。最坏超预算（静态上界）：TIME 只在步首查、decide 不接收剩余预算，跨越截止时刻的那一步独占 decide≤95s，故 transport 路径墙钟≤预算+95s；成功路径再叠帧获取≤3s+连发计时动作≤20s（4×Wait≤5s 解析上界）+回读等新帧≤5s，约预算+120s 量级（10^2s）。

## Findings

- [Low][90] src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt:65 — TIME 上限仅步首检查且 decide 不接收剩余预算，单步可使总时长超预算约 95 至 123 秒
    - ID: f_followup_sys01_01; verification: static
    - Evidence: src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt:61-68 TIME/BOTH 仅在 while 步首查 maxDurationMs，:120 decide 同步阻塞调用且无截止时刻传递（维持 f_agent_host_vlm_11）; src/app/src/main/java/com/aiou/agent/agent/vlm_client.kt:100-105 生产默认 connectTimeout=15s、writeTimeout=30s、readTimeout=90s、callTimeout=95s，单次 decide 静态上界 95s; 成功路径叠加常量：on_demand_capture.kt:74,149 取帧超时 3000ms；vlm_protocol.kt:652 Wait 解析上界 5000ms、:568-572 长按≤3000ms、:713 滑动≤2000ms，连发至多 4 步另计≤20s；agent_contracts.kt:103 frameTimeoutMs=5000ms 回读等新帧
    - Impact: 静态上界（无真机证据）：跨越截止时刻的单步独占 decide 95s，墙钟上界约预算+95s（transport 至预算+123s 成功连发路径），即 10^2s 量级；最小预算 30s（agent_config.kt:101）时总墙钟达 125~153s、约 4~5 倍用户设定上限，默认 300s 预算超约 32%~41%。断网停摆本身 fail-closed（无迟到/重放执行），问题限于用户时间上限被单步调用与步首检查间隔突破。
    - Fix: 为 decider 注入任务截止时刻，VlmClient 按 min(callTimeout 95s, 剩余预算) 设置单调用 callTimeout，并在 decide 返回后、执行连发前增一次剩余预算复查，超支即以 max_time 终态停机。

## evidence

```json
[
  "docs/specs/standalone_voice_assistant.md:45：外部仅连接用户配置的多模态大模型接口，ASR/TTS 本机离线；断网停摆面仅限远端决策链",
  "src/app/src/main/java/com/aiou/agent/agent/vlm_client.kt:46-68：client.newCall+同步 execute() 单次调用，stop.register(cancel) 于执行前、finally unregister；catch(IOException)->Decision(error=transport) 无分类细分、无重试循环；HTTP 非成功->http_<code>（多模态拒绝->vlm_non_multimodal），解析错误由 ActionParser 归 error——失败尝试均无 action 落地",
  "src/app/src/main/java/com/aiou/agent/agent/vlm_client.kt:100-105：生产默认 OkHttpClient connectTimeout=15s、writeTimeout=30s、readTimeout=90s、callTimeout=95s；后者为整调用总上限，故单次 decide 静态上界 95s（分段超时只提前触发，不与 95s 相加）；生产注入见 standalone_agent_host.kt:109 vlmHttpClient 与 :1840-1841 LocalAgentController(stop=AgentStopHub.controller())、local_agent_controller.kt:14,21,67",
  "src/app/src/main/java/com/aiou/agent/agent/hard_stop.kt:12-24,37-49：register 时已停机立即执行 cancel（覆盖注册前触发的竞态），trigger 快照全部回调逐一取消 Call；VlmClientTest.kt:276-314 实测在途阻塞时 trigger 后 call.isCanceled()=true、decide 返回 transport、注销计数归零",
  "src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt:212-231：error 非多模态即时终态外，其余 error 一律 stuck++，达 stuckThreshold 以 STATUS_STOPPED_STUCK 停机（transport/http 文案区分），未达阈值才 Continue 进下一轮新步骤——不存在同帧重发旧请求或延迟补执行",
  "src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt:120-129,249-253：decide 同步返回后先判 stop.isStopped()->stopped 终态，再查 frameSeq==null||!=frame.seq->STATUS_BLOCKED_STALE 终态；LocalAgentRuntimeTest.kt:137-149 实测错序号决策在 HID 发出前被拒、零执行",
  "src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt:257-279 与 agent_observation_runtime.kt:17-25,106-133：post-decide 复核风险（含锁屏底线/DEV_TEST 围栏）、locked、前台包名漂移——漂移即 RetryTransientTransition 丢弃整轮决策重取新帧（LocalAgentRuntimeTest.kt:330 推理期切前台丢弃陈旧动作）；同包内容签名在 decide 后未复比对，为已声明残余陈旧窗口",
  "src/app/src/main/java/com/aiou/agent/agent/agent_observation_runtime.kt:17-24：重试步帧来源——缓存帧同包且签名未变才复用（同 seq 新请求、响应仍须回显该 seq），签名变化取新帧新 seq，此时旧响应若迟到回显旧 seq 必被 blocked_stale 拒（且同步 execute 下迟到响应根本无回送通道）",
  "src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt:189-195,220-231 与 peripheral_actuator.kt:304-311：连发每动作执行前查 stop+风险+中段包名跳变+护栏，执行后查 stop，actuator 入口再查 stop——急停后至多一个已派发动作完成，不会重发整链",
  "超预算叠加常量：local_agent_runtime.kt:61-68 TIME/BOTH 仅 while 步首查 maxDurationMs 且 decide 无剩余预算传递（agent_config.kt:99-103 默认300s、最小30s、最大10800s，:31,83,103 stuckThreshold 默认3）；agent_contracts.kt:103 frameTimeoutMs=5000（agent_observation_runtime.kt:144 回读等新帧）；on_demand_capture.kt:74,149 latest 新鲜取帧超时3000ms；vlm_protocol.kt:652 Wait 解析上界5000ms、:568-572 长按≤3000ms、:713 滑动≤2000ms，MAX_CHAIN_ACTIONS=4；LocalAgentRuntimeTest.kt:601-642 TIME 用例以 5s 预算跑满才于步首停机佐证步首检查语义",
  "量化（静态上界，无真机证据）：跨截止步的 transport 路径墙钟≤预算+95s（最小预算30s→125s、超预算95s≈317%；默认300s→395s、超≈32%），断网自起点起连续失败默认 3×95=285s 后 stopped_stuck（TIME 模式下每步首复查将总量截断于预算+95s）；成功响应路径再叠≤3+20+5≈28s，约预算+120s 量级",
  "f_agent_host_vlm_11（bundle_local_agent_host_vlm_storage.md:138-142）原判定与本量化一致：TIME 只在步首查、单步可超预算约 3 倍（30s 预算），修复方向为步首后剩余预算检查+decider 截止时间使 VlmClient 按 min(callTimeout,剩余预算) 设超时——本次未发现与之矛盾的迟到执行路径"
]
```

## result

```json
"confirmed"
```
