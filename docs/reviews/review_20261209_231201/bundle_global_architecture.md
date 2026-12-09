# bundle_global_architecture

## Summary

宏观判断：分层意图成立、物理执行底线成立，但信任边界未统一成立，根因是缺少两类全局收口层——来源证明层（provenance）与强制策略层（fail-closed policy enforcement）——导致每条边界由各调用方自行拼装、强度不一。正面基础（有源码证据）：无障碍禁手势+HID纯指针执行闭环真实成立，固件侧 path_guard/单owner/hello会话自成权威且与App仅经512B行协议耦合，为全仓边界最完整的一层；手机端 AES-GCM单快照原子写+回读自检、ROUTE_SPECS单一路由来源、OpenApiRuntime/Bridge的端口-适配器分层均为已落地的单源范例。问题不在分层方向而在收口缺位：(1)风险护栏应收敛到 PeripheralActuator 这一物理效应点（抽查确认三条执行链共用 actuator.execute：agent_action_chain.kt:224 VLM链、local_agent_runtime.kt:338 系统意图快路径、standalone_agent_host.kt:621 API原子操作），而非只收敛在ActionChain或Host准入层；现ActionChain的GuardOutcome仅为建议性拦截（且坐标Tap/语义Swipe绕过风险文本门禁 f_agent_decision_loop_01），Host原子路径在无障碍服务为空时整段跳过护栏（standalone_agent_host.kt:564-594 已亲验，服务为null无else拒绝分支），快路径仅入口checkRiskPause一次；精查confirmed（限main/release）：穷举调用点三分类确认三链全部汇聚PeripheralActuator.execute单点、无main直调绕行，但单点收敛须两层保留语义且满足三条件——上层GuardOutcome的BlockRiskImmediate/BlockRecoverable、handoffKind与状态防呆属session层，ExecutionResult无相应字段，naive下沉必塌缩为BLOCKED_EXECUTION，上层预检须保留、效应点仅保底线拦截并保留原子路径RISK_BLOCKED错误码；Host构造时注入自有实时snapshotProvider+scopeMode+riskGuardEnabled、禁止调用方传快照或布尔自证（无服务时snapshot的fg空/locked=false须判不可得而拒），风险文本由Actuator自快照按坐标匹配标签自推、不得信调用方copy的suspiciousText；豁免清单只拦效应动作，Wait/纯回执分支/Home逃生动作及不经execute的急停release/reset不得一刀切误拒、护栏不得下沉至sendPointer层。残余绕行：debug变体BleHidDebugReceiver经Host暴露的activePointer()/activeTextRouter()直调PointerExecutor完全绕过单点，Type级联在入口检查后数秒逐次点击且submit无复核构成TOCTOU（精查新增f_followup_arch01_01，须同步收窄暴露面/改走execute/级联每tap前复核才算收口）；且围栏自解除（f_api_01，远程PATCH scope_mode DEV_TEST→DAILY，open_api_controller.kt:438已亲验）不是护栏问题而是配置面与执行面共用同一Bearer能力——须另立能力分级（配置权≠执行权），收敛到执行点不能替代它。(2)唤醒入口需要统一来源证明层——精查confirmed其定性为迁移残留而非既定远程唤醒形态（554147a有意引入matching deep link与ADB模拟兜底，t0035抽WakeIntentRouter时固化VIEW->NFC映射，t0127新增NFC开麦耦合时直接继承抹平；t0035/spec/blueprint只写NFC贴碰/USB插入物理拉起、architecture.md:28明说只识别物理唤醒Intent，全仓无网页远程唤醒产品表述）：WakeIntentRouter把ACTION_VIEW与NFC同等映射为NFC（wake_intent.kt:19-23已亲验），WakeTrigger仅{NFC,USB,NONE}在下游MainActivity.handleWakeIntent处（MainActivity.kt:327-363）已把VIEW/NFC/USB证明强度抹平为一枚举，后续即使想按来源分级（VIEW仅待命不开麦、物理触发才拉起手机麦）也无信息可依；叠加BootRecoveryReceiver exported无权限门、USB仅Espressif VID过滤（f_appbuild_01/07），物理存在证明在软件层不成立。落地为WakeTrigger拆PHYSICAL_NFC/PHYSICAL_USB/VIEW三态、VIEW仅autoStandby不开手机麦（或加确认门）；注意targetSdk35下无法密码学证明物理性——导出Activity对显式伪造ACTION_NDEF_DISCOVERED/USB_DEVICE_ATTACHED一律接收、callingPackage对非forResult启动恒null不可作门禁，按动作分级只能关闭浏览器VIEW向量，物理态须以NFC extras核对/USB EXTRA_DEVICE与deviceList交叉核对压低App伪造残余（USB内存核最强），证明层目标应为按意图来源类型分级授权而非绝对证明；移除VIEW支路前须真机核验NTAG215碰卡主路径在各系统分发下是否恒走NDEF_DISCOVERED（部分路径可能回落VIEW）。(3)敏感数据缺统一收口层——精查confirmed必须收口：逐跳核查9个敏感目的地跳中8跳不一致、0跳完全干净（VLM跳仅riskGuardEnabled=true子模式一致、开关关闭即不一致，其余落盘/API/日志下载/剪贴板三跳无条件或假清除不一致；源头capture本身无passwordField入参为共因不另计），其中locked最稳、secureFrame仅靠系统错误码6被动保证、passwordField最差（文本脱敏而图直通、落盘仅留布尔、剪贴板无标记，四目的地四待遇）。脱敏只在文本面（密码节点\*\*\*），不覆盖图像面——截图同一jpegBase64流向远端VLM（允许http端点 f_agent_host_vlm_06）、RuntimeLogStore明文filesDir留存（runtime_log_store.kt:587写盘）、API observation（captureObservation仅以passwordField置标志、截图本体不随密码字段门禁，standalone_agent_host.kt:627-674已亲验；allowProtectedFields=!riskGuardEnabled把文本保护与风险开关耦合，standalone_open_api_runtime.kt:47）；备份提取跳精查单列insufficient降格（allowBackup=false在targetSdk35下对cloud-backup与device-transfer的确切生效范围仓内无官方/真机证据、两bundle表述相悖不可确认不可否证，仅配置层面确认两路data_extraction_rules均未排除file域runtime_logs、与secret_store选noBackupFilesDir不一致，须真机adb backup/换机转移核对后定案，f_appbuild_04按此降格）；剪贴板三写入点（android_text_sinks.kt:489粘贴文本、AgentSettingsActivity.kt:975 Token复制、MainActivity.kt:781摘要复制）均无EXTRA_IS_SENSITIVE标记且无真清除（精查纠正：Main的1.5s clearCopyRunnable仅清copiedRecordId/渲染状态不碰剪贴板本体属假清除，粘贴写入后仅删暂存表、Token复制无清除定时），Token另有设置页明文回填（f_ui_settings_02）与HID_TOKEN烘焙进APK内置固件（f_hoste2e_09）；缺的是capture/Frame层一次分类后按信号×目的地矩阵不可升级传播的类型化帧统一出口、与riskGuard开关解耦（其语义是动作拦截，不应被图出口/落盘/API/剪贴板继承成放行语义）、以及单一Clipboard/Secret出口辅助件（API33+敏感标记、粘贴回读后条件清除、Token定时自清）——各消费者现自行决定必然漂移；各目的地若需放行须显式字段、不再借riskGuard开关顺带放行；但严重度条件未定：规格明示日志含风险画面原样留存、0.0.0.0明文API为已记录决策（20261209_open_api_listen_surface）、备份范围insufficient、分发形态与远端可见性未知，收口应区分目的地（VLM/日志/API/备份/剪贴板）许可而非一律禁captures。(4)巨型类与双套桩是同一'单源声明未在全调用点强制'模式的症状而非孤立坏味道：standalone_agent_host 2222行（亲验wc）集BLE重连/OTA/语音运行时/执行槽互斥（task/atomic/ota三标志）/会话/日志单例/全局测试接缝于一身，策略以方法内分支形式嵌在其中（原子路径595行DEV_TEST仅在风险开关关闭时判定的分支级联即此产物），精查confirmed切口共21个（Host7：ExecutionGate前置抽取task/atomic/ota共享原语后拆PeripheralSessionManager/BackgroundReconnectScheduler/OtaController/VoiceRuntimeManager/SessionStateStore/GoalExecutionRunner，保留约40个main面向成员+4 StateFlow门面委托；Settings10以SettingsRepository前置加12面板切分；integration.py4个纯模块行段），三巨类均按职责拆、否决按调用方拆，任何收口改造都先撞ExecutionGate/SettingsRepository这两个前置切口；AgentSettingsActivity 1955行直接持有配置写语义，与设置API PATCH、Main快捷偏好三处写入口语义分叉（回滚不一致 f_ui_settings_05、就绪修复分发与主页双实现 f_ui_settings_04），数据存储权威单一（加密快照）但写入权威不单一；integration.py 1532行属开发机模板工具链（非交付运行面），危害在工具链变更放大与锁域不一致（f_taskops_09/f_tasklifecycle_05），修复通道须走模板仓而非消费仓。双套固件桩无单一现成权威（firmware_stubs与hid_session/arduino_stubs.h并存，String.substring重载集亲验不同），精查逐API核查后假绿咬合收窄至2项——Preferences.phone静态后门（session_cases.cpp 42处直读直写以静态播种代替store往返模拟重启，绿依赖双桩共有的miss回退）与BLE reportMap只捕获零断言/firmware桩直接丢弃（手工核对当前字节一致、无实害属结构性假绿）；其余漂移（substring/键码/WiFi可用字节/esp_ota桩放行越界写/onWrite路由差异）未被探针断言路径触及而未咬合，其中esp_ota拒绝断言全在生产OtaSession层且该头已单源——原'OTA桩放行'表述在此收窄，其余主机绿保证问题限于上述2项结构性假绿。统一建议以firmware_stubs为基底（真实键码/WL_CONNECTED/精确UUID加密门/USB原始报告记录/wake走ns store），移植hid故障钩子与Touch/Voice解码并补reportMap断言，删phone后门，Preferences.clear双桩现均错须一并改ns作用域、esp_ota_ops.h保留单源并补handle/分区/顺序校验；与git受控环境单源失效（f_taskops_01 High）、guardrail调用方拼装、就绪分发双实现同构：全仓反复出现'声明单源、调用点漂移'，架构治理的杠杆是把已成功的单源范例（ROUTE_SPECS、加密快照写协议）推广为新收口层的强制点，其余按此模式收敛。不新增global findings（保持0条）：精查四问根因均已由单元/followup findings以具体位点filed（f_agent_decision_loop_01、f_agent_host_vlm_02、f_api_01、f_followup_arch01_01 debug直调绕行+Type级联TOCTOU、f_service_14/f_appbuild_01/02、f_service_05、f_bridge_03、f_ui_settings_02/03、f_hostunit_03/04/05/08、f_agent_host_vlm_14、f_ui_settings_13、f_taskops_09），备份子问insufficient亦不新定级；全局层新定severity须待分发形态/远端可见性/备份真机核对等条件裁决（repository_summary §1/§5未决项），现定级即重复计分且可能误判。

## Findings

No findings.

## questions

```json
[
  {
    "id": "q_architecture_01",
    "question": "风险护栏收敛到PeripheralActuator执行点是否完整可达：枚举全部物理效应调用链（VLM动作链、系统意图快路径、API原子操作、Host内直接PointerExecutor/home/reset调用）后，Actuator级fail-closed策略（快照不可得即拒绝、锁屏/自身界面/DEV_TEST作用域/调用方来源不可由调用方自证）能否覆盖全部效应动作且不破坏急停release/reset安全动作？",
    "units": [
      "agent_decision_loop",
      "agent_host_vlm_storage",
      "api_openapi",
      "bridge_executor_input"
    ],
    "evidence_needed": "actuator.execute与PointerExecutor全部调用图（区分效应动作vs急停释放动作）；每个调用方当前自备的上下文（snapshot来源、scopeModeProvider、riskGuardEnabled传入方式，含standalone_agent_host.kt:564起原子分支）；注入不可变ExecutionContext时各链路现有GuardOutcome的BlockRecoverable（继续轮询）vs BlockRiskImmediate（终止交接）语义如何保留——效应点deny只能终止、不能表达可恢复拦截，须确认该能力损失是否可接受或需两层（链内预检保语义+效应点保底线）。",
    "counterevidence": "若存在合法路径必须在无障碍快照不可得时执行效应动作（例如服务未就绪时的外设复位/重连home归零），或Host层集中准入（runManagedGoal+executeAtomicAction双入口）经调用图普查证明已覆盖快路径且Actuator注入破坏纯查询工具/急停时序，则收敛点应上移至Host准入+运行时入口双闸而非Actuator单点。"
  },
  {
    "id": "q_architecture_02",
    "question": "aiou://wake的VIEW深链是预留的合法远程唤醒能力还是NFC/USB迁移残留：若为残留，来源证明分级应如何落地（WakeTrigger拆VIEW与PHYSICAL、VIEW仅autoStandby不开手机麦、显式Intent伪造ACTION_NDEF/USB_DEVICE_ATTACHED由ComponentName/callingPackage类信号能否在targetSdk35辨识）？",
    "units": [
      "service_capture_observer",
      "ui_main_chat",
      "app_build_manifest_debug"
    ],
    "evidence_needed": "docs/tasks与git历史中aiou://wake与WakeIntentRouter的引入任务与规格表述（蓝图称物理拉起的依据条文）；Android平台证据：隐式系统分发与同机应用显式Intent在本App exported入口的可区分信号及误伤范围；分级后NFC标签（NDEF_DISCOVERED）与USB attach是否仍达原体验（已连接外设/强制手机麦时拉起收音，MainActivity.kt:357-362）。",
    "counterevidence": "若任务记录证明网页/自有页面深链唤醒为既定产品形态（如浏览器快捷入口），或平台信号无法可靠区分来源，则应保留VIEW唤醒但降权为仅待命态并以录音权限确认兜底，而非取消该入口。"
  },
  {
    "id": "q_architecture_03",
    "question": "截图/剪贴板/Token三类敏感通道是否应建立统一出口收口（capture时一次敏感分类并以不可升级的类型化Frame传播至VLM/日志/API/备份四目的地；单一Clipboard出口带敏感标记与清除策略）：现各目的地对passwordField/secureFrame/locked信号的实际消费是否已不一致到必须收口，且备份域（allowBackup=false与dataExtractionRules在targetSdk35）在device-transfer下的确切生效范围如何？",
    "units": [
      "service_capture_observer",
      "agent_host_vlm_storage",
      "api_openapi",
      "app_build_manifest_debug",
      "bridge_executor_input"
    ],
    "evidence_needed": "jpegBase64从captureOnDemandShot到VLM请求、RuntimeLogStore.writeScreenshot、API observation响应与备份提取的完整数据流，逐跳核对passwordField/secureFrame是否被消费或仅置标志；三处setPrimaryClip调用_CONTEXT_与清除行为（Main摘要1.5s clearCopyRunnable是否清剪贴板本体）；targetSdk35下allowBackup+提取规则的实测/官方语义证据；规格对日志含风险画面留存的明示条文与目的地差异化许可的决策依据。",
    "counterevidence": "若规格/决策明示日志留存与局域网API明文为已接受取舍且分发形态为个人侧载、或capture点分类在复杂页面误杀率不可接受，则统一禁captures不成立，应改为目的地分级（日志加密/导出脱敏、API随风险开关脱敏、备份域排除file域）而非capture层统一拒绝。"
  },
  {
    "id": "q_architecture_04",
    "question": "巨型类拆分与双套桩统一的架构切口：StandaloneAgentHost（2222行）、AgentSettingsActivity（1955行）、integration.py（1532行）各自已有哪些可拆接缝（scopeModeProvider/执行槽标志/secretStoreFactory等现有注入点），拆分应按职责（执行准入/配置写服务/外设生命周期）还是按调用方分；双套固件桩（firmware_stubs vs hid_session/arduino_stubs.h）语义差异清单中哪些已造成探针假绿，以哪一套为权威统一？",
    "units": [
      "agent_host_vlm_storage",
      "ui_settings_readiness",
      "host_unit_tests_probes",
      "repo_task_ops_view",
      "firmware_hid_bridge"
    ],
    "evidence_needed": "三文件职责-调用图（谁依赖Host单例/谁写配置三入口的写语义差异表）；现有测试接缝（全局工厂/单例替换）对拆分的约束——拆分是否破坏HardStopTest类进程级污染与Robolectric装配；双桩逐API语义差异表（Arduino String/Preferences/BLE notify/esp_ota越界写/report map断言缺失）及各探针引用套件归属；integration.py的start/integrate依赖面与模板仓修复通道约束。",
    "counterevidence": "若调用图证明三巨类职责实际内聚（共享同一组进程级状态、拆分仅产生透传层）或双桩差异对现有探针断言强度无实际影响（被断言路径不经漂移API），则优先做收口层（q01-q03）而非拆类，巨型类可接受为组合根并以内部模块化+行数冻结线治理。"
  }
]
```

## question_decisions

```json
{
  "q_architecture_01": {
    "result": "confirmed",
    "reason": "采用证据：精查穷举main+debug全部execute/PointerExecutor/home/reset/release调用点三分类（25项证据），确认main/release三链汇聚PeripheralActuator.execute单点、无直调绕行，急停释放均不经execute。维持判断并收紧为两层：效应点仅保底线拦截，上层GuardOutcome的BlockRiskImmediate/BlockRecoverable、handoff与状态防呆不可naive下沉（ExecutionResult无对应字段）；新增三条件——Host自有snapshotProvider/scope/risk注入禁止调用方自证、无服务快照判不可得、Wait/纯回执/Home逃生动作与急停豁免、风险文本由Actuator自快照按坐标自推。改变点：单点收敛仅在main/release成立，debug经activePointer()/activeTextRouter()直调与Type级联TOCTOU为残余绕行（精查新增f_followup_arch01_01），须同步收口才算完成。对其它判断影响：q04拆分须先抽ExecutionGate前置切口、且拆后不得保留绕过Actuator的暴露面，否则收敛落空。findings保持0：根因已由f_agent_decision_loop_01、f_agent_host_vlm_02、f_api_01与新f_followup_arch01_01 filed，避免与单元/followup重复计分。",
    "followup_sha256": "166e50e25bc2d337e5f68003a245a80a27f92787a1d430f6221410da570846c5"
  },
  "q_architecture_02": {
    "result": "confirmed",
    "reason": "采用证据：git证据554147a（matching deep link/ADB模拟兜底）、t0035固化映射、t0127开麦耦合继承，及t0035/spec/blueprint只写物理拉起、architecture.md:28只识别物理唤醒Intent的规格核查。改变判断定性：由原'意图未知'改为确认VIEW->NFC等权为规格外迁移残留、无既定远程唤醒产品背书；维持需来源证明层结论，落地拆PHYSICAL_NFC/PHYSICAL_USB/VIEW三态、VIEW仅待命不开麦。附条件：targetSdk35对显式伪造NDEF/USB意图无密码学辨识（callingPackage恒null），分级仅能关闭浏览器向量，物理态以NFC extras（弱）/USB EXTRA_DEVICE+deviceList核对（强）压低残余，移除VIEW前须真机核验NTAG215路径。对其它判断影响：来源类型须作为q01执行上下文的一等字段传入效应点，不可由调用方自证。findings保持0：根因已由f_service_14、f_appbuild_02、f_ui_main_06三源filed，不重复计分。",
    "followup_sha256": "8abe55aaa439b4aa37c970991137b448d1df65fc964f4899dcd72fa102690d05"
  },
  "q_architecture_03": {
    "result": "confirmed",
    "reason": "采用证据：精查9跳目的地逐跳数据流（capture源头无passwordField入参为共因，VLM跳guard开/关分态、落盘/API/日志下载/剪贴板三跳信号消费核查），确认8跳不一致、0跳完全干净。维持并强化须收口判断：收口为信号×目的地矩阵统一出口、与riskGuard动作拦截开关解耦，locked最稳/secure仅被动错误码/passwordField四目的地四待遇。改变两点：(1)备份提取跳降格insufficient——allowBackup=false在targetSdk35对cloud/device-transfer确切范围仓内无证据、两bundle相悖，仅确认两路规则未排file域runtime_logs，须真机核对后定案；(2)纠正原'前二者无自动清除'为三写点均无真清除，Main的clearCopyRunnable仅清UI状态属假清除。对其它判断影响：capture分类须前置于q01/q04的切口设计，敏感信号不得再以布尔伴随字段随图传播。findings保持0：八跳根因已由f_service_05、f_agent_host_vlm_01/06、f_bridge_03、f_ui_settings_02/03、f_ui_main_07、f_appbuild_03/04等filed，备份insufficient子问证据不足不新定级，避免重复计分。",
    "followup_sha256": "0347ce90ee18cb6e59a81eaf6b4e20c8099b7807513390073583670168c5e1f7"
  },
  "q_architecture_04": {
    "result": "confirmed",
    "reason": "采用证据：精查三文件职责簇/行段与调用图盘点（切口21：Host7、Settings10、integration.py4）、双桩逐API与生产/探针引用核查。维持按职责拆、否决按调用方拆判断，明确前置切口ExecutionGate与SettingsRepository；假绿咬合由原宽泛表述收窄至2项——Preferences.phone静态后门（42处直读直写）与BLE reportMap零断言（当前字节手工核对一致、无实害属结构性假绿），其余漂移未触断言路径而未咬合，esp_ota拒绝断言在生产层且该头已单源故原表述收窄。双桩无单一现成权威，采用精查建议以firmware_stubs为统一基底移植hid故障钩子并补断言、删phone后门、Preferences.clear一并改ns作用域。对其它判断影响：ExecutionGate前置是q01效应点收敛与q02来源字段注入的拆分前置，顺序上先抽共享原语再拆其余职责簇。findings保持0：切口与假绿根因已由f_agent_host_vlm_14、f_ui_settings_13、f_taskops_09、f_hostunit_03/04/05/08 filed，精查自身findings为空，不重复计分。",
    "followup_sha256": "649afdd48d2459e9205911bdaa16bcb1ed599eab1cb70208d5aa782176aa5254"
  }
}
```
