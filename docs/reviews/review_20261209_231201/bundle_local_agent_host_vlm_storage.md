# bundle_local_agent_host_vlm_storage

## responsibilities

- StandaloneAgentHost生产总装：BLE外设连接/后台重连、OTA升级、语音运行时、执行槽互斥、会话状态与运行日志单例（standalone_agent_host.kt:93）
- LocalAgentRuntime观察-决策-风险复检-执行-回读循环，并经RuntimeLogSink落盘（local_agent_runtime.kt:26-43）
- VlmClient/VlmMultimodalProbe/VlmRequestBuilder/ActionParser多模态请求、动态真值探测与动作解析（vlm_client.kt:17-69; vlm_probe.kt:217-284; vlm_protocol.kt:162-384）
- LocalAgentStore单快照加密存储、旧布局迁移与口令便携备份（local_agent_store.kt:38-97; agent_backup.kt:12-57）
- RuntimeLogStore按任务留存步骤JSONL与截图、容量滚动淘汰与ZIP导出（runtime_log_store.kt:112-378）
- PeripheralActuator纯鼠标外设执行、免键盘文本路由与应用启动解析（peripheral_actuator.kt:294-513）
- AgentConfig/VlmProfile多模型配置、执行上限、历史保留与日志配额校验（agent_config.kt:22-97; vlm_profile.kt:17-61）

## interfaces

- SecretStore.read/write/ensureDurable/retireLegacy；LocalAgentStore.loadSnapshot/saveConfig/append/putMemory/exportBackup/restoreBackup（secret_store.kt:22-27; local_agent_store.kt:14-56）
- RuntimeLogSink.start/step/blocked/finish/fail与RuntimeLogReader.listTasks/readTask/readTaskMeta/readScreenshot/usage（runtime_log_store.kt:53-89）
- VlmClient.decide、VlmMultimodalTester.probe三重载、ActionParser.parse、VlmRequestBuilder.build（vlm_client.kt:17-25; vlm_probe.kt:196-211; vlm_protocol.kt:169-303）
- StandaloneAgentHost.startGoal/startGoalForApi/executeAtomicAction/captureObservation/runtimeLogReader（standalone_agent_host.kt:459-518,547-674）
- 全部为internal接口，下游com.aiou.agent.api开放API适配层消费宿主与日志读取面

## dependencies

- AndroidKeystore AES-256-GCM设备密钥（secret_store.kt:124-135），备份用PBKDF2WithHmacSHA256 600000次派生且与设备密钥解耦（agent_backup.kt:17,45-57）
- OkHttp同步execute：VLM默认连接15s/写30s/读90s/整调用95s（vlm_client.kt:100-105），探测10s/15s/20s/25s（vlm_probe.kt:355-360）
- org.json构建与解析快照及协议消息，上游AgentState编解码在单元外agent_state.kt:11-135
- BleHidClient、PointerExecutor、TextInputRouter、AiOuAccessibilityService构成外设与无障碍执行边界（peripheral_actuator.kt:1-27）
- 单线程守护执行器串行运行日志写盘（runtime_log_store.kt:653-656），硬停经HardStopController注册表取消在途Call（vlm_client.kt:46-68）

## flows

- startGoal/startGoalForApi→runManagedGoal配置校验与执行槽声明→executeConfiguredGoal→LocalAgentController.runGoalBlocking→LocalAgentRuntime.run→VlmClient.decide→ActionParser→PeripheralActuator→store.append历史（standalone_agent_host.kt:1526-1657,1777-1915; local_agent_controller.kt:23-47）
- 每步decider返回后先runtimeLog.step落盘再做帧序/风险有效性检查，终态finish/fail收尾（local_agent_runtime.kt:120-126,26-42）
- saveConfig/append/putMemory→LocalAgentStore.persist：encode→decode等值自检→加密原子写→读回比对（local_agent_store.kt:92-97; secret_store.kt:69-83）
- exportBackup整快照seal；restoreBackup先open解码、整快照替换并清理旧明文布局（local_agent_store.kt:38-56,99-110）
- 运行日志写任务入单线程队列串行appendStep/blocked/finish，enforceLocked按配额删最旧整任务、活跃任务按截图与日志行成对裁剪（runtime_log_store.kt:429-450,658-686）

## constraints

- 执行上限：步数1..1024、时长30..10800秒、无变化阈值不超过maxSteps、截图短边480..1080（agent_config.kt:79-93,99-109）
- 运行日志默认100MB、范围10..1000MB，日志与截图合并计数，活跃任务受保护不整删（agent_config.kt:35,88-89,110-112; runtime_log_store.kt:439-450）
- VLM坐标0..1000钳制、连发动作至多4且finish必须居末（vlm_protocol.kt:295,449-482,776-790）
- 备份口令至少12字符、文件上限16MB、盐16字节且每备份随机（agent_backup.kt:13-21,32-38）
- 运行时日志明文留存含密码/支付画面为规格声明的设计（docs/specs/standalone_voice_assistant.md:41），本次仅报告其备份域不一致与无限流问题
- VLM端点允许http且应用级usesCleartextTraffic开启（vlm_profile.kt:57-60; 上游AndroidManifest.xml:38）

## decisions

- 单AES-GCM快照替代明文SharedPreferences，legacy仅迁移hid_token与有限字段，旧单模型扁平字段不再迁移（local_agent_store.kt:62-90; encrypted_agent_state_test.kt:23-40）
- 加密快照写入经临时文件校验、fsync与原子替换，目录同步后才清理旧布局（secret_store.kt:69-83,117-122）
- 单次运行复用一个OkHttpClient与稳定会话标识，硬停即取消在途调用并注销回调（local_agent_controller.kt:14,21; vlm_client.kt:46-68）
- 非多模态双闸：探测随机双色真值图拦截静默吞图，运行期上游图片拒绝即刻中止（vlm_probe.kt:213-216; local_agent_runtime.kt:212-218）
- 日志配额在任务开始时刷新一次并以增量索引记账，避免每步递归统计（runtime_log_store.kt:123-129,140,452-482）

## evidence

- src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:460
- src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:547
- src/app/src/main/java/com/aiou/agent/agent/vlm_client.kt:51
- src/app/src/main/java/com/aiou/agent/agent/vlm_probe.kt:255
- src/app/src/main/java/com/aiou/agent/agent/local_agent_store.kt:36
- src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:439
- src/app/src/main/java/com/aiou/agent/agent/agent_config.kt:86
- src/app/src/main/java/com/aiou/agent/agent/agent_config.kt:140
- src/app/src/main/java/com/aiou/agent/agent/vlm_protocol.kt:640
- src/app/src/main/java/com/aiou/agent/agent/secret_store.kt:97

## uncertainties

- 未运行构建、测试与真机，全部结论为static；AndroidKeystore与OkHttp平台语义仅按源码推断
- allowBackup=false与dataExtractionRules在targetSdk35并存时的云备份及设备转移确切生效范围未实测，f_agent_host_vlm_01按提取规则文本仅排除sharedpref的条件影响报告
- http端点是否需支持局域网自托管推理服务未在规格中明示，f_agent_host_vlm_06仅按密钥与截图机密性评级
- 单元外AgentState.decode对noteEntries与部分数值字段的校验已查（agent_state.kt:70-135），不计入files_reviewed
- LongPress语义目标默认坐标在运行链由上游SemanticActionResolver以fallbackX/Y解析（semantic_actions.kt:244-256），未发现直达执行器路径，不单列finding
- RuntimeLogSinkAdapter以实例字段保存任务模型与baseUrl（runtime_log_store.kt:836-849），宿主每运行新建适配器（standalone_agent_host.kt:1856），同适配器并发复用不在本次证据范围

## Findings

- [Medium][62] src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:460 — 运行日志位于filesDir而备份提取规则未排除file域，敏感截图可能随备份迁移

    - ID: f_agent_host_vlm_01; verification: static
    - Evidence: src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:460 运行日志根为filesDir/runtime_logs; src/app/src/main/java/com/aiou/agent/agent/secret_store.kt:97 加密状态特意使用noBackupFilesDir，与日志目录选择不一致; src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:149-165,215 meta与步骤行明文保存goal/model/base_url/raw_response，:188保存截图字节; src/app/src/main/res/xml/data_extraction_rules.xml:3-8 cloud-backup与device-transfer仅exclude sharedpref，无file域排除（上游）; src/app/src/main/AndroidManifest.xml:33-34 allowBackup=false与dataExtractionRules并存（上游），targetSdk35见src/app/build.gradle.kts
    - Impact: 当平台按提取规则执行云备份或设备迁移时，runtime_logs文件域默认纳入范围，明文goal、模型原始响应与含密码/支付画面的逐步截图（规格声明照常留存）可离开设备进入备份域，与allowBackup=false的表面意图冲突
    - Fix: 将运行日志改放noBackupFilesDir，或在data_extraction_rules.xml的cloud-backup与device-transfer两节均增加file域runtime_logs排除，并以真机备份规则核对验证

- [Medium][82] src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:564 — 原子动作在无障碍服务为空时跳过全部风险护栏（fail-open）

    - ID: f_agent_host_vlm_02; verification: static
    - Evidence: src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:564-594 riskGuardEnabled时仅当service!=null才做RiskGuard与自身界面检查，无else分支; src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:595-612 DEV_TEST分支同样在service==null时整段跳过; src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:613-624 两分支落空后直接构造PeripheralActuator并execute; src/app/src/test/java/com/aiou/agent/service/OnDemandCaptureTest.kt:319,367 既有原子护栏用例均建有无障碍服务，未覆盖空服务路径（上游）
    - Impact: 无障碍服务未绑定或运行中解绑时，riskGuardEnabled=true的原子Tap/Launch/Type不再检查锁屏、密码框与DEV_TEST包围栏；开放API在服务启动时有入口门禁但运行中解绑无再同步，Launch路径仅剩启动器自身作用域检查
    - Fix: standalone_agent_host.kt:564起改为fail-closed：风险护栏启用或DEV_TEST模式且service==null时立即返回RISK_BLOCKED类型化错误并释放执行槽；补空服务用例

- [Medium][88] src/app/src/main/java/com/aiou/agent/agent/vlm_client.kt:51 — VLM与探测响应体无大小上限整包读入内存

    - ID: f_agent_host_vlm_03; verification: static
    - Evidence: src/app/src/main/java/com/aiou/agent/agent/vlm_client.kt:51 response.body?.string()全量读取; src/app/src/main/java/com/aiou/agent/agent/vlm_probe.kt:255 探测同样body?.string()全量读取; src/app/src/main/java/com/aiou/agent/agent/vlm_protocol.kt:303-312 ActionParser.parse以整响应字符串解析，无长度门槛; src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:215 raw_response整串写入运行日志放大留存
    - Impact: 用户配置的（或被劫持的）上游端点返回超大响应体时String全量入堆可触发OOM杀死助手进程，且正文还被原样写入运行日志；端点允许http时网络中间人也可触发
    - Fix: vlm_client.kt:50与vlm_probe.kt:254改为限量读取（如边读边计数上限2-4MB，超限按transport/invalid_response归类），解析前先校验长度

- [Medium][82] src/app/src/main/java/com/aiou/agent/agent/local_agent_store.kt:36 — 持久记忆无条数与长度上限，可被模型反复remember撑大

    - ID: f_agent_host_vlm_04; verification: static
    - Evidence: src/app/src/main/java/com/aiou/agent/agent/vlm_protocol.kt:640-650 remember仅校验key/value非空，无长度限制; src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1873-1875 工具箱remember直通store.putMemory; src/app/src/main/java/com/aiou/agent/agent/local_agent_store.kt:36 putMemory无限累加Map，无淘汰与上限; src/app/src/main/java/com/aiou/agent/agent/local_agent_controller.kt:72 每步把全部记忆拼入决策上下文；vlm_protocol.kt:239-241全量记忆写入提示词
    - Impact: 屏幕内容提示注入或模型失控可反复remember大段值：快照无限增长、每次写入全量encode/decode/加密/读回校验，且每步提示词携带全部记忆推高时延与模型费用；跨任务不清零
    - Fix: 在vlm_protocol.kt解析层与local_agent_store.kt:36存储层双重设上限（条目数、key/value字符数），存储层超限拒绝或淘汰最旧条目并补注入重复调用用例

- [Medium][75] src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:439 — 超配额后每步全量扫描并整文件重写活跃任务日志

    - ID: f_agent_host_vlm_05; verification: static
    - Evidence: src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:235 每步appendStep后调用enforceLocked; src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:439-450 超配额走Retention.enforce并rebuildIndexLocked全树重扫; src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:688-710 trimActiveTask整读steps.jsonl行并writeText整文件覆写; src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:734 evictPairedSteps逐文件indexOfFirst线性扫描全日志行; src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:653-656 单线程无界队列执行写盘，裁剪慢于步进时任务积压并持有帧引用
    - Impact: 低配额（如10MB）或长任务中活跃任务单独超配额后，每步产生O(文件数+日志行数)扫描与整文件重写，闪存写入与队列积压随步数二次增长，慢IO下运行日志线程追赶不上任务节奏
    - Fix: runtime_log_store.kt:439改为节流执行（超限余量阈值/每N步/收尾时触发）、维护内存行索引增量淘汰截图与行对，避免整文件重写

- [Low][72] src/app/src/main/java/com/aiou/agent/agent/vlm_profile.kt:57 — 允许明文HTTP端点发送Bearer密钥与屏幕截图

    - ID: f_agent_host_vlm_06; verification: static
    - Evidence: src/app/src/main/java/com/aiou/agent/agent/vlm_profile.kt:25-33 校验认定http://为合法端点; src/app/src/main/java/com/aiou/agent/agent/vlm_client.kt:37 Authorization Bearer明文头随请求发出; src/app/src/main/java/com/aiou/agent/agent/vlm_protocol.kt:246-253 屏幕JPEG以data URI随同一请求发出; src/app/src/main/java/com/aiou/agent/agent/vlm_probe.kt:241 探测同理发送密钥
    - Impact: 用户填写http自定义端点时，API Key与每步屏幕截图在局域网明文传输，可被同网嗅探；模板默认均为https而校验与保存路径无明文风险提示
    - Fix: vlm_profile.kt:25-33对非loopback的http端点在保存/探测前给出明文风险确认，默认仍推荐https预设；若需支持局域网自托管至少显式提示

- [Low][85] src/app/src/main/java/com/aiou/agent/agent/agent_config.kt:86 — 历史保留数值无上界且备份恢复不做完整配置校验

    - ID: f_agent_host_vlm_07; verification: static
    - Evidence: src/app/src/main/java/com/aiou/agent/agent/agent_config.kt:86-87 maxHistory与historyMaxAgeDays仅校验>=1，无上界; src/app/src/main/java/com/aiou/agent/agent/local_agent_store.kt:24-32 append以maxHistory与historyMaxAgeDays直接剪枝，无上界即无界增长; src/app/src/main/java/com/aiou/agent/agent/local_agent_store.kt:47-56 restoreBackup解码后直接persist，未调用validationError; src/app/src/main/java/com/aiou/agent/agent/agent_state.kt:98-119 上游decode仅对部分字段做范围require，maxSteps/时长/停滞阈值/token长度未校验
    - Impact: 经开放API或备份恢复写入极大maxHistory后历史记录长期无界累积并放大每次全快照编解码；恢复出越界maxSteps等字段的备份会落盘成功却在下次任务被validationError拦下，呈现能恢复不能运行的砖化状态
    - Fix: agent_config.kt增加MAX_HISTORY与MAX_HISTORY_AGE_DAYS上界并在validationError与decode两侧统一强制；restoreBackup在persist前调用validationError拒绝整体

- [Low][85] src/app/src/main/java/com/aiou/agent/agent/agent_config.kt:140 — TaskRecord.noteEntries不在equals内，快照自检无法发现条目丢失

    - ID: f_agent_host_vlm_08; verification: static
    - Evidence: src/app/src/main/java/com/aiou/agent/agent/agent_config.kt:140-145 noteEntries是主构造之外的var，data class equals/hashCode不含该字段; src/app/src/main/java/com/aiou/agent/agent/local_agent_store.kt:92-96 persist以decode(encoded)==state自检，等值比较忽略noteEntries; src/app/src/main/java/com/aiou/agent/agent/agent_state.kt:52-56,170-179 上游encode写入条目而decode以mapNotNull丢弃空文本条目
    - Impact: 空文本NotebookEntry在往返时被静默丢弃而自检仍通过，任务小账本条目在历史与口令备份中可无声缺损，后续按条目step/source渲染的历史上下文与落盘内容不一致
    - Fix: 将noteEntries纳入主构造val并生成一致equals，或在local_agent_store.kt:94自检中显式逐条比较noteEntries；decode丢弃空条目改为保留或记录

- [Low][85] src/app/src/main/java/com/aiou/agent/agent/vlm_probe.kt:261 — 探测把任意HTTP400与空内容一律判为非多模态

    - ID: f_agent_host_vlm_09; verification: static
    - Evidence: src/app/src/main/java/com/aiou/agent/agent/vlm_probe.kt:261-263 400/415/422仅凭状态码判NON_MULTIMODAL，不看响应体; src/app/src/main/java/com/aiou/agent/agent/vlm_client.kt:94-98 运行期同类判定要求状态码且响应体含图片拒绝提示词; src/app/src/main/java/com/aiou/agent/agent/vlm_probe.kt:326-328 空内容直接判非多模态，推理耗尽与真实吞图不可区分
    - Impact: 模型名错误、参数错误等通用400被误报为不支持图片输入，用户被误导更换多模态模型；空回复（含推理模型额度耗尽token预算）同样误报，排障方向错误
    - Fix: vlm_probe.kt:261复用VlmClient.isMultimodalRejection的提示词判定，其余400归HTTP_FAILED并展示脱敏响应；空内容区分INVALID_RESPONSE或提示token预算不足

- [Low][90] src/app/src/main/java/com/aiou/agent/agent/local_agent_controller.kt:72 — 每步多次解密解码全量加密快照

    - ID: f_agent_host_vlm_10; verification: static
    - Evidence: src/app/src/main/java/com/aiou/agent/agent/local_agent_controller.kt:72 memory回调每步调用store.loadMemory; src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt:120 memory()在每个decide调用点求值; src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1855,1765 extraContext每步经buildExtraContext调用loadRecords; src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1826 announceSteps回调每次反馈通知调用loadConfig; src/app/src/main/java/com/aiou/agent/agent/local_agent_store.kt:34,62-68 loadMemory/load均走synchronized+secrets.read解密+AgentState.decode全量解析
    - Impact: 默认256步任务每步至少两次全快照解密与JSON解析，反馈回调再叠加配置读；历史与记忆越大（见无界问题）单步本地开销越高，纯属重复IO与CPU可由快照缓存消除
    - Fix: LocalAgentStore在同步锁内缓存解码快照并于persist/外部替换时失效，或由controller在运行开始时捕获config/memory/records视图、仅remember写入后刷新该实例缓存

- [Low][82] src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt:65 — TIME上限只在步首检查，单步调用可远超时间预算

    - ID: f_agent_host_vlm_11; verification: static
    - Evidence: src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt:60-68 时间上限仅在while循环顶部检查; src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt:120 decide同步阻塞调用，无剩余预算传递; src/app/src/main/java/com/aiou/agent/agent/vlm_client.kt:100-105 整调用超时95秒，与agent_config.kt:101允许的最小30秒时长上限叠加即单步可超预算约3倍; src/app/src/test/java/com/aiou/agent/agent/LocalAgentRuntimeTest.kt:639-641 TIME用例预期5秒预算下执行3步（每步推进2秒），超限行为被写成预期
    - Impact: 用户设30秒TIME上限时，首步VLM请求最慢可阻塞95秒，超限在下一轮顶部才生效；网络慢时任务时长显著超出用户设定上限
    - Fix: local_agent_runtime.kt:124停等后增加剩余预算检查，并为decider提供截止时间使VlmClient按min(callTimeout,剩余预算)设置单调用超时

- [Low][88] src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:350 — clearAll与awaitIdle忽略Latch超时结果

    - ID: f_agent_host_vlm_12; verification: static
    - Evidence: src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:338-351 clearAll以latch.await(10s)后无条件返回，未检查布尔结果; src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:423-427 awaitIdle同样丢弃await返回值; src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:358-360 exportZip依赖awaitIdle保证一致性，超时后仍在锁内流式打包; src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:470-472 clearRuntimeLogs把clearAll当同步完成对外
    - Impact: 慢盘或大日志时10秒等待超时被静默吞没：界面报告已清空而删除仍在队列后执行，或导出与未完成写盘交错产生不完整ZIP且无错误回显
    - Fix: runtime_log_store.kt:350,426检查await返回值，超时循环等待或抛出/返回失败状态；clearRuntimeLogs与exportZip调用方据此提示重试

- [Low][60] src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:505 — taskId未做路径包含校验即拼任务目录

    - ID: f_agent_host_vlm_13; verification: static
    - Evidence: src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:505 taskDir=File(root,taskId)，无格式与canonical包含检查; src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:131-143,386-416 beginTask接受任意taskId，读取面readTask/readTaskMeta/readScreenshot直接使用; src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:136 生产生成为UUID，但读取面可接受外部传入ID
    - Impact: 已授权调用方传入..等路径段可使固定文件名（task.json/steps.jsonl/step_NNNN.jpg）探查到日志根之外的伪任务目录；当前上游路由按斜杠分段且未做URL解码，实际可达性受限，故评Low
    - Fix: runtime_log_store.kt:505对taskId强制UUID/允许字符集校验并断言canonical路径位于root内，读取与写入共用同一校验

- [Low][92] src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:93 — 2223行宿主对象聚合五类职责并维护大量全局测试接缝

    - ID: f_agent_host_vlm_14; verification: static
    - Evidence: src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:93-2196 单object跨度逾2100行; src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:286-404 BLE连接、778-1206 OTA升级、1466-1517语音运行时、1665-1915会话终态与任务执行同处一类; src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:116-155 二十余个@Volatile internal测试覆盖点; src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1422-1464 resetForTest需逐项手动复位数十字段，新字段易漏复位
    - Impact: 连接、升级、语音、会话与执行门禁在同一全局对象内交叉改动，任一全局字段或接缝遗漏复位即造成跨测试污染；后续功能继续往该文件堆叠时回归面持续扩大
    - Fix: 按OTA控制器、后台重连调度、会话状态存储拆内部类并由宿主组合注入，测试接缝收敛为构造参数；保留现有StandaloneRuntimeWiringTest行为断言作回归网

- [Low][80] src/app/src/main/java/com/aiou/agent/agent/agent_backup.kt:19 — 备份边界分支与探测默认超时缺少测试覆盖

    - ID: f_agent_host_vlm_15; verification: static
    - Evidence: src/app/src/main/java/com/aiou/agent/agent/agent_backup.kt:19-29,32-38 短口令、seal后超限、open格式/盐长度分支无对应用例; src/app/src/test/java/com/aiou/agent/agent/encrypted_agent_state_test.kt:137-165 既有备份用例仅覆盖错误口令与payload篡改; src/app/src/main/java/com/aiou/agent/agent/vlm_probe.kt:355-360 defaultProbeClient超时无断言；全测试树grep defaultProbeClient为0命中; src/app/src/test/java/com/aiou/agent/agent/VlmProbeTest.kt:63-67 网络用例全部注入自定义超时客户端
    - Impact: MIN_PASSPHRASE_LENGTH、MAX_BYTES与探测超时这类安全/可用性边界后续重构时无测试拦截，错误可能静默合入（如超时被改回10秒或口令长度下调）
    - Fix: 在AesGcmCodec/备份测试类补短口令与超限/坏格式/坏盐用例，在VlmProbeTest补defaultProbeClient四项超时精确断言

- [Low][90] src/app/src/main/java/com/aiou/agent/agent/vlm_profile.kt:11 — 规格仍称内置模板仅DeepSeek与自定义两类，与新增OpenCodeGo预设不符

    - ID: f_agent_host_vlm_16; verification: static
    - Evidence: src/app/src/main/java/com/aiou/agent/agent/vlm_profile.kt:11-14 VlmTemplate已有DEEPSEEK_OFFICIAL、CUSTOM_OPENAI_COMPATIBLE、OPENCODE_GO三项; docs/specs/standalone_voice_assistant.md:46 仍写内置模板仅DeepSeek官方接口地址与自定义OpenAI兼容接口; src/app/src/test/java/com/aiou/agent/agent/MultiVlmProfileTest.kt:26-27 注明t0130规格变更新增OpenCodeGo公开预设
    - Impact: 以规格为权威的后续开发与评审会误判模板范围，Go会话头与reasoning_effort等契约在规格中无依据，文档与实现漂移
    - Fix: 更新docs/specs/standalone_voice_assistant.md:46模板清单为三类并注明OpenCodeGo预设的识别与请求头契约，替换仅两模板表述

## views

```json
{
  "security": {
    "status": "completed",
    "reviewer": "subagent_local_agent_host_vlm_storage"
  },
  "correctness": {
    "status": "completed",
    "reviewer": "subagent_local_agent_host_vlm_storage"
  },
  "contracts": {
    "status": "completed",
    "reviewer": "subagent_local_agent_host_vlm_storage"
  },
  "performance": {
    "status": "completed",
    "reviewer": "subagent_local_agent_host_vlm_storage"
  },
  "design": {
    "status": "completed",
    "reviewer": "subagent_local_agent_host_vlm_storage"
  },
  "robustness": {
    "status": "completed",
    "reviewer": "subagent_local_agent_host_vlm_storage"
  },
  "tests": {
    "status": "completed",
    "reviewer": "subagent_local_agent_host_vlm_storage"
  },
  "documentation": {
    "status": "completed",
    "reviewer": "subagent_local_agent_host_vlm_storage"
  }
}
```

## files_reviewed

```json
[
  "src/app/src/main/java/com/aiou/agent/agent/agent_backup.kt",
  "src/app/src/main/java/com/aiou/agent/agent/agent_config.kt",
  "src/app/src/main/java/com/aiou/agent/agent/api_token.kt",
  "src/app/src/main/java/com/aiou/agent/agent/local_agent_controller.kt",
  "src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt",
  "src/app/src/main/java/com/aiou/agent/agent/local_agent_store.kt",
  "src/app/src/main/java/com/aiou/agent/agent/peripheral_actuator.kt",
  "src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt",
  "src/app/src/main/java/com/aiou/agent/agent/secret_store.kt",
  "src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt",
  "src/app/src/main/java/com/aiou/agent/agent/vlm_client.kt",
  "src/app/src/main/java/com/aiou/agent/agent/vlm_probe.kt",
  "src/app/src/main/java/com/aiou/agent/agent/vlm_profile.kt",
  "src/app/src/main/java/com/aiou/agent/agent/vlm_protocol.kt",
  "src/app/src/test/java/com/aiou/agent/agent/AesGcmCodecTest.kt",
  "src/app/src/test/java/com/aiou/agent/agent/LocalAgentConfigTest.kt",
  "src/app/src/test/java/com/aiou/agent/agent/LocalAgentRuntimeTest.kt",
  "src/app/src/test/java/com/aiou/agent/agent/LocalAgentStoreTest.kt",
  "src/app/src/test/java/com/aiou/agent/agent/MacScreenSharingRemovalTest.kt",
  "src/app/src/test/java/com/aiou/agent/agent/MultiVlmProfileTest.kt",
  "src/app/src/test/java/com/aiou/agent/agent/StandaloneRuntimeWiringTest.kt",
  "src/app/src/test/java/com/aiou/agent/agent/VlmClientTest.kt",
  "src/app/src/test/java/com/aiou/agent/agent/VlmNonMultimodalAbortTest.kt",
  "src/app/src/test/java/com/aiou/agent/agent/VlmProbeTest.kt",
  "src/app/src/test/java/com/aiou/agent/agent/VlmProtocolTest.kt",
  "src/app/src/test/java/com/aiou/agent/agent/encrypted_agent_file_test.kt",
  "src/app/src/test/java/com/aiou/agent/agent/encrypted_agent_state_test.kt",
  "src/app/src/test/java/com/aiou/agent/agent/in_memory_secret_store.kt",
  "src/app/src/test/java/com/aiou/agent/agent/runtime_log_capture_test.kt",
  "src/app/src/test/java/com/aiou/agent/agent/runtime_log_quota_config_test.kt",
  "src/app/src/test/java/com/aiou/agent/agent/runtime_log_store_test.kt",
  "src/app/src/test/java/com/aiou/agent/agent/test_vlm_fixture.kt"
]
```
