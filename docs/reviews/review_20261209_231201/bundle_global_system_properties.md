# bundle_global_system_properties

## Summary

系统性质判断（精查回判后；原静态判断+四问精查证据）：急停1秒预算不成立为端到端性质——HardStopController仅内部计时无强制(hard_stop.kt:3,37-48)，AgentStopHub.hardStop须等全部串行回调后才松HID(:89-92)；API入站可被固定窗口限流(f_api_05)与慢速滴灌占满worker饿死(f_api_03)，在途截图不复检急停(f_service_11)、手机麦阻塞read无打断注册(f_voice_04)，最坏停机延迟为多无界项之和且无一层拥有端到端deadline。安全承诺逐路径不一致：主任务循环在风险拦截关闭时仍保锁屏底线(agent_observation_runtime.kt:124-125)、RiskGuard锁屏分支优先于riskGuardEnabled(risk_guard.kt:75-80)，但原子API路径在风险拦截关闭时锁屏与DEV_TEST围栏同时放行、PeripheralActuator无锁屏检查(见f_global_system_01，与f_agent_host_vlm_02服务为空场景不同)；DEV_TEST远程自解除(f_api_01,High)、坐标Tap绕过风险门禁(f_agent_decision_loop_01,High)为局部已报不重复计数，组合结论是锁屏/围栏/风险拦截无系统级硬门禁。设置一致性不成立：整表替换无版本/CAS，三方写入后写者胜且均回成功(见f_global_system_03)。离线边界已精查确认(q01)：VLM代理停/断网时决策链fail-closed、无迟到/重放动作，离线承诺仅覆盖唤醒/ASR/TTS语音面（规格docs/specs/standalone_voice_assistant.md:45明示外部仅连用户配置多模态模型）；唯一缺口TIME上限非硬顶，步首检查与单步调用超时组合超预算静态上界+95~123s。性能退化已精查确认(q02)：每步全量解密快照×无界记忆/档案×超配额全扫日志×索引O(n²)构成supralinear结构且中度触顶可达，HistoryPruner/配额封顶只限制量级不改变增长阶。可靠性已精查确认组合窗口不成立(q03)：断连重发非幂等动作+固件排队8s看门狗panic+播报孤儿静音三链窗口可达，epoch/releaseAll/双槽回滚单点机制未闭合组合。诚实回执端到端已精查确认不成立(q04)：污染链12放行/1拦、最短假成功链已构造，TextRouter假verified可达同链Finish终态，原'FinishVerifier多项拦截/flow图独立裁决'反证基本失效。精查未直接复核f01锁屏/DEV_TEST原子分叉，四问均未提供f01/f02/f03升格High依据，三条维持Medium，理由见question_decisions。

## Findings

- [Medium][90] src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:595 — 锁屏硬底线在原子API路径不成立：风险拦截关闭时锁屏放行HID动作（与主任务路径口径分叉）

    - ID: f_global_system_01; verification: static
    - Evidence: 主任务路径：src/app/src/main/java/com/aiou/agent/agent/agent_observation_runtime.kt:124-125 riskNotice以snapshot.locked优先、风险关闭仍走RiskGuard锁屏底线；src/app/src/main/java/com/aiou/agent/agent/risk_guard.kt:75-80 locked分支在!riskGuardEnabled之前; 原子路径：src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:564-594 riskGuardEnabled=true且service!=null才查RiskGuard；:595-612 else-if DEV_TEST分支条件为!snapshot.locked且不在允许清单，即locked=true时整段不拦截；riskGuardEnabled=false且DAILY时两分支均不进、直接:613-624构造Actuator并execute; 执行器无锁屏复检：src/app/src/main/java/com/aiou/agent/agent/peripheral_actuator.kt:304-311 execute仅查stop.isStopped()后dispatchAction，Tap/LongPress/Swipe直达指针; 开放API入口直传风险开关：src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:69-70 execute→executeAtomicAction(action, store.loadConfig().riskGuardEnabled)，无locked前置校验; 快照locked可达：src/app/src/main/java/com/aiou/agent/service/accessibility_ui_observer.kt:156-160 snapshotOnce恒以service.isDeviceLocked()填locked，非空树fallback不影响; 与已报不重复：f_agent_host_vlm_02覆盖service==null时整段跳过（风险开时亦然）；本条覆盖service!=null、风险关（本机两步确认可关）时锁屏放行，主任务/原子两路径底线语义分叉
    - Impact: 触发条件：风险拦截本机关闭（默认开、关闭须两步确认）且持API Token的调用方在设备锁屏期间发原子Tap/Launch/Type等动作。锁屏底线在主任务路径成立、在原子路径失效，DEV_TEST围栏在locked时亦被豁免（:599 !snapshot.locked条件），锁屏界面上的通知/相机/紧急拨号等控件可被HID误触；系统级'锁屏不可操作'承诺不成立。
    - Fix: executeAtomicAction入口提取与主循环riskNotice同源的底线判定：snapshot.locked→RISK_BLOCKED（不论riskGuardEnabled/scopeMode，service==null且无法确认锁屏状态按fail-closed）；或将底线下沉PeripheralActuator并补风险关+锁屏+DEV_TEST三组合用例。

- [Medium][85] src/app/src/main/java/com/aiou/agent/agent/hard_stop.kt:37 — 急停无端到端时限合同：1秒预算仅HardStop内部计时，入站/在途/阻塞读三段叠加无界

    - ID: f_global_system_02; verification: static
    - Evidence: src/app/src/main/java/com/aiou/agent/agent/hard_stop.kt:3声称within one second释放HID，:37-48 trigger串行forEach全部回调仅返回elapsed、无超时无断言强制，:89-92 hardStop先triggerStopOnly(含listener)后releaseHidOnly，松HID必等全部回调结束; API入站段(局部已报、组合引用不重复计数)：f_api_05急停过固定窗口限流回429(≤60s窗口)、f_api_03慢速滴灌无总时限占满4worker+8队列无认证饿死stop，急停请求可达不到控制器; 在途段：f_service_11取帧deadline不约束在途截图、Success后不复检stop，服务层单次截图可达约4s；f_voice_04手机麦阻塞read无stop.register、协调器无看门狗，急停后AudioRecord与麦克风前台类型可无限持有; 宿主段：f_hoste2e_14回归finally急停被二次get_task成功门控，API抖动时端侧任务继续跑、脚本已返回; 全仓无端到端deadline拥有者：各层elapsed/超时口径互不一致（latest默认3000ms\<截图服务4000ms，见f_service_11），HardStopTest全局污染(f_agent_decision_loop_09)亦无组合计时断言; 精查补强(q01/q03回判)：任务时长预算非硬顶（步首TIME检查+单步调用组合超预算静态上界+95~123s，q01 confirmed，但该段VLM Call已注册HardStop取消、与停机时限正交）；断连重发+固件看门狗+孤儿静音三链窗口可达（q03 confirmed），削弱'急停触发即无在途动作'组合假设
    - Impact: 任一入口（胶囊/通知/BOOT键/API/宿主回归）触发急停，最坏停机延迟=入站排队(可达无限/60s窗口)+回调串行(无单项上限)+在途截图/阻塞读(无打断)之和，与'1秒内释放HID'声明无关；攻击或故障组合下设备在无人看守时继续执行动作。单层问题各局部单元已报，本条性质是无组合上界且声明未被任何端到端测试锁定。
    - Fix: 建立端到端stop deadline合同：API stop走Token校验后独立桶豁免限流并优先队列、HardStop并行/分片执行回调并对elapsed超预算告警与测试断言、松HID前置于慢回调、截图/手机麦注册可打断回调；补未认证慢滴+限流耗尽+手机麦阻塞三注入组合计时用例。

- [Medium][85] src/app/src/main/java/com/aiou/agent/agent/local_agent_store.kt:18 — 设置面无跨入口一致性：整表替换无版本/CAS，UI/API/探测三方后写者胜且均回成功

    - ID: f_global_system_03; verification: static
    - Evidence: src/app/src/main/java/com/aiou/agent/agent/local_agent_store.kt:18 saveConfig(config)=update{copy(config=config)}整体替换，:58-60 synchronized(lock)仅保证load+persist原子，config由调用方事先捕获的整表快照决定；AgentConfig(agent/agent_config.kt:22-41)无version/revision/updatedAt字段，无CAS/合并接口; UI写入源快照陈旧：AgentSettingsActivity内存currentConfig在面板期可与盘面分叉(persistQuickPreferenceIfValid:836、恢复后旧快照:1843-1853见f_ui_settings_06)，探测通过按启动时快照saveOnPass保存(f_ui_settings_10); API写入源快照陈旧：open_api_controller.kt:436-456 PATCH、:474 POST vlm、:486-488 activate、:510-512 delete均先runtime.currentConfig()读整表、内存copy/saveConfig，4-worker并发下两请求读同表后写互相覆盖；settings/vlm写接口不入执行闸门(f_api_06)亦无busy拒绝; 局部已报仅同入口内竞态(f_ui_settings_10探测vs删除、f_ui_settings_06恢复后UI保存)；UI与API、API与API跨入口丢更新无局部覆盖，store锁域不保护捕获点到保存点之间窗口; 精查补强(q02回判)：整表快照随无界VLM档案(f_api_12)/持久记忆膨胀，每步全量解密×整表重写成本supralinear且中度触顶可达，saveConfig写放大与丢更新窗口随快照增大而延长
    - Impact: 触发条件：VLM探测耗时窗口内用户改任意设置、或API与UI同时写、或两API配置写并发。后写者整表覆盖先写者字段（含scopeMode/riskGuardEnabled相关配置/VLM档案/Token/端口）且双方均见成功响应，属静默丢失更新；与f_api_06忙时干扰组合时运行中任务亦可被远程设置切换作用域。设置收敛性不是系统性质，仅单写者顺序调用时成立。
    - Fix: saveConfig改字段级合并或带revision的CAS（load时记录版本、保存时版本不符回409/重载合并），探测回调保存前重读盘面合并profiles字段；API与UI配置写共用同一写路径并补跨入口并发保存用例。

## questions

```json
[
  {
    "id": "q_system_properties_01",
    "question": "离线承诺端到端边界：VLM远端代理停/断网时，离线唤醒+ASR+TTS仍可用而决策链停摆是否fail-closed（无迟到/重放动作），且单步调用超时与步首TIME上限组合的最坏超预算量级多大？",
    "units": [
      "agent_host_vlm_storage",
      "voice_asr_tts",
      "agent_decision_loop"
    ],
    "evidence_needed": "真机断网/代理停/慢响应注入：记录任务终态、是否执行陈旧坐标动作、总耗时相对maxDurationSec(下限30s)的超出量；对照vlm_client callTimeout95s(f_agent_host_vlm_11步首TIME检查)与探测双闸失败路径。",
    "counterevidence": "规格docs/specs/standalone_voice_assistant.md:45已明示外部仅连用户配置多模态模型、离线仅指ASR/TTS，若产品明确'无VLM即无任务'则离线问题仅剩超时量级；主循环每步stop/风险复检可能使断网时无动作执行。"
  },
  {
    "id": "q_system_properties_02",
    "question": "历史增长下性能是否supralinear退化并击穿步进/取帧预算：每步全量解密快照+无界记忆+无界VLM档案+超配额每步全扫日志+索引O(n²)叠加后，1024步任务与主线程onResume的延迟曲线如何？",
    "units": [
      "agent_host_vlm_storage",
      "ui_main_chat",
      "service_capture_observer",
      "agent_decision_loop",
      "ui_settings_readiness"
    ],
    "evidence_needed": "负载剖面：maxHistory上限/单条长文本、持久记忆条数、VLM档案数(f_api_12)、日志逼近100MB配额、大窗口树节点数下，单步decide延迟与UI主线程卡顿/帧超时失败率；对照local_agent_controller.kt:72每步loadMemory全量解密。",
    "counterevidence": "HistoryPruner按条数/天数裁剪、日志默认100MB上限且任务开始增量记账、聊天digest缓存可能使默认负载下退化不可感；需证明触顶配置真实可达且超预算。"
  },
  {
    "id": "q_system_properties_03",
    "question": "断连/重连/看门狗/回滚组合可靠性：BLE断连瞬间在途非幂等动作是否被epoch/isCurrent挡住不重发，固件排队超8s看门狗panic重启与语音孤儿静音是否叠加成重复执行/永久静音/误判回滚？",
    "units": [
      "bridge_executor_input",
      "firmware_hid_bridge",
      "voice_asr_tts",
      "host_scripts_e2e"
    ],
    "evidence_needed": "真机时序注入：GATT回复超时窗口断连、排队多命令长滑、播报中3s控制超时断链、OTA重启回连12s窗口；采集App+固件双端日志判定重复报告/静音状态/槽位回滚；主机侧对照f_hoste2e_01刷写无回读、f_hoste2e_02备份非原子。",
    "counterevidence": "固件断连/10s会话超时releaseAll、急停epoch递增+writeEmergency旁路、OTA双槽SHA+pending_verify回滚标记优先等单点机制存在，可能已闭合组合窗口，仅静态无法证明可达频率。"
  },
  {
    "id": "q_system_properties_04",
    "question": "诚实回执端到端可信度：TextRouter假成功(f_bridge_02/04/05)→同链Finish放行(f_agent_decision_loop_03)→主机flash无回读(f_hoste2e_01)/DEV_TEST恢复静默失败(f_hoste2e_13)的污染链，是否使UI任务状态、API账本与回归裁决把局部假成功放大为端到端错误结论？",
    "units": [
      "bridge_executor_input",
      "agent_decision_loop",
      "host_scripts_e2e",
      "api_openapi"
    ],
    "evidence_needed": "端到端场景：IME直交实际未提交/掩码旧密码残留时任务仍报verified并Finish、API账本状态与真机测试App状态求异；回归中刷写后比对与设备侧flow图独立裁决不一致样本。",
    "counterevidence": "主路径有回读三态、FinishVerifier对未提交/NO_CHANGE多项拦截、flow_benchmark状态验证图独立于端侧汇报，假成功可能仅限边缘通道而未污染终态裁决，需以可达场景证明放大。"
  }
]
```

## question_decisions

```json
{
  "q_system_properties_01": {
    "result": "confirmed",
    "reason": "采纳精查confirmed（fail-closed，超预算静态上界+95~123s）：原判断由'断网停摆待证'修正为断网响应fail-closed成立、无迟到/重放动作，'离线仅覆盖语音面'结论强化；唯一缺口是TIME上限非硬顶。与f_global_system_02关系：超预算针对任务时长预算而非停机预算，VLM在途Call已注册HardStop取消可中断该段，故仅补时长非硬顶旁证（已写入f02 evidence），不升格f02，维持Medium。与f01（锁屏原子分叉）、f03（设置并发）无直接关系，三问均未复核其触发条件，维持原判。",
    "followup_sha256": "03d4c5ea914e670b76046a754534fcc649eee8e5804a4e11c27244533781361a"
  },
  "q_system_properties_02": {
    "result": "confirmed",
    "reason": "采纳精查confirmed（supralinear结构成立，中度触顶可达）：原反证'默认负载不可感'被修正，HistoryPruner/100MB配额封顶只限制量级不改变增长阶，性能退化由待证升为结构确认。与f_global_system_03关系：整表快照随无界档案/记忆膨胀使saveConfig写放大、变慢并延长捕获到保存窗口（已写入f03 evidence），但丢更新触发仍需并发写窗口、精查未新增并发可达证据，故f03维持Medium不升格。与f02关系：主线程同步解密/每步全扫可能推迟stop处理，但精查未给出stop延迟量测，不升格f02。与f01无关。",
    "followup_sha256": "57dfe6c080304c5f06545108ae4034de1308df838cb65fd3b34590ff8af1877c"
  },
  "q_system_properties_03": {
    "result": "confirmed",
    "reason": "采纳精查confirmed（三链组合窗口可达）：原反证'单点机制可能已闭合组合窗口'被修正，epoch/isCurrent/releaseAll/双槽回滚不能作为组合可靠性保证，可靠性性质在组合窗口下不成立。与f_global_system_02关系：断连窗口内非幂等重发与固件看门狗重启削弱'急停触发即无在途动作'假设，强化f02证据链（已写入f02 evidence），但重复窗口仍以在途单动作为限、无证据证明stop后持续执行，故f02维持Medium不升格。与f01（锁屏分叉）、f03（设置并发）无直接关系。",
    "followup_sha256": "48c5951997d61e1c6c699f3fcfa4acb34c1b7008e4cb633fc6149ecb9bd72bf2"
  },
  "q_system_properties_04": {
    "result": "confirmed",
    "reason": "采纳精查confirmed（回执污染链12放行/1拦，最短链已构造）：诚实回执判断由'边缘路径低于主路径'升为端到端不成立，假verified可达同链Finish终态及下游账本/回归裁决，原'FinishVerifier多项拦截、flow图独立裁决'反证基本失效。与f_global_system_01关系：污染链含密码掩码假成功(f_bridge_04)，与f01风险关+锁屏场景组合时误操作后果放大，但f01触发仍需本机风险关前置且精查未量化锁屏命中，故f01维持Medium不升格。与f02（停机时限）、f03（写并发）正交，回执污染不改变其触发/量级，维持Medium。",
    "followup_sha256": "5a06172a278fa1c4606fc56f9b57c98290131e7ca2792ac0031744d47d84994c"
  }
}
```
