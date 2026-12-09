# bundle_local_voice_asr_tts

## responsibilities

- 离线 Paraformer ASR：APK 资产 SHA-256 校验解压、按需懒加载与预热、60 秒空闲释放原生句柄、硬急停取消（offline_asr_engine.kt）
- 离线中文 TTS：Android TextToSpeech 仅选离线中文 Voice、QUEUE_FLUSH 播报与回调表管理（offline_tts_engine.kt、tts_controller.kt）
- 外设半双工：播报前静音确认、220ms 尾音保护后解静音并开续听（tts_controller.kt、standalone_voice_runtime.kt）
- 收音编解码：BLE ADPCM 帧组装与手机麦 16kHz 单声道短时采集、能量 VAD 静音断句与预卷裁剪（voice_codec.kt、phone_mic_capture.kt）
- 对话协调状态机：IDLE/RUNNING_TASK/SPEAKING_QUESTION/AWAITING_FOLLOW_UP、ask_user 追问续听、手动开麦、BOOT 事件、语音取消词（voice_dialog_coordinator.kt）
- 双形态收音路由：AUTO/PHONE/PERIPHERAL 三态下手机麦与板载麦的选择（voice_routing_policy.kt）
- 录音权限懒申请：透明 Activity 承载系统权限请求、通知兜底引导（record_permission.kt）

## interfaces

- PhoneMicCapture.capture(stop) / PhoneMicPermission.isGranted+request（phone_mic_capture.kt）
- TtsEngine.speak/stop/chineseOfflineAvailable、MuteControl.setMuted/releaseMuteAsync、PeripheralVoiceControl.openFollowUpListen、VoiceFeedback.notify（tts_controller.kt、voice_dialog_coordinator.kt）
- OfflineRecognizerFactory/Handle 与 AsrAssetProvider.ensureReady/status（offline_asr_engine.kt）
- VoiceDialogCoordinator 对外入口：onBleAudioPacket、onGoalFinished、openManualVoiceListen、reopenFollowUpListen、onPeripheralEvent、onPhonePermissionResult、cancelAll
- StandaloneVoiceRuntime 装配 speech/coordinator 并转发 BleAudioPacket 与外设控制命令
- vendor 绑定：OfflineRecognizer.createStream/decode/getResult/release 与 OfflineStream.acceptWaveform/release（仅本地 Paraformer 文件路径用法）

## dependencies

- sherpa-onnx v2.0.3 vendor Kotlin 绑定与 JNI 库（README.md 与 scripts/fetch_asr_models.py 的 v2.0.3 版本已核对一致）
- Android TextToSpeech、AudioRecord、Notification 与 RECORD_AUDIO 运行时权限
- BleVoiceGatt 帧格式与 HidMicState/VoiceSourceMode（单元外上下文，已只读核对序号为 uint16）
- HardStopController.register/trigger 急停契约（单元外上下文）
- LocalAgentRuntime 的 STATUS_ASK_USER 与 RunResult 回调（单元外上下文）

## flows

- BLE 收音：FLAG_START 触发 ASR preload 与组装器启动，DATA 帧 ADPCM 解码入列，FLAG_END 后在 ASR 执行器转写；命中取消词则硬急停，否则在任务执行器运行，再由 onGoalFinished 接 ask_user 播报与续听
- ask_user 追问：问题播报完成加 220ms 尾音窗后开外设续听或无麦形态手机麦，8 秒续听超时、20 秒 BLE 采音看门狗、最大 3 轮追问
- 手机麦：协调器按路由选手机麦，未授权时懒拉系统权限，授权后 AudioRecord 采集并按 VAD 静音断句、裁剪首部静音后送同一 ASR，finally 中 stop/release 并降级 microphone 前台类型
- 播报：SpeechCoordinator 先确认外设静音再调引擎 speak，onDone 走尾音窗，错误/取消/异常路径均由代际校验驱动解静音

## constraints

- 全链路 16kHz 单声道 16-bit PCM：ASR FeatureConfig 16000/80、手机麦 SAMPLE_RATE 16000、VoiceCapture 默认 16kHz
- 手机麦短时约束：初始等待 3 秒无声失败、最大单句 10 秒、静音断句 900ms、MIN_PCM_BYTES 3200
- BLE 组装上限 15 秒（240000 样本），溢出整句丢弃；续听上限 3 轮
- ASR 空闲 60 秒释放、预热等待上限 30 秒；外设控制命令单线程 FIFO、同步确认等待 3 秒
- 无麦形态：AUTO 且断连或 HidMicState.ABSENT 走手机麦，PHONE 强制手机麦，PERIPHERAL 手动路径绝不用手机麦
- 录音留存：单元内未见 PCM 落盘（仅模型资产与 .ready marker 写应用私有目录），PCM 在内存组装后直接送 ASR

## decisions

- 离线优先：ASR 错误类型不含云端 HTTP 语义，资产以 SHA-256 锁定并按版本目录只解压一次
- TTS 只接受离线中文 Voice，网络必需与未安装语音被排除，简体排序优先
- SpeechCoordinator 用 generation 隔离旧播报回调、用 muteLock 串行静音切换、220ms 尾音窗后再开麦
- VoiceRoutingPolicy 为宿主与协调器共用的收音路由单一事实来源
- BLE 每帧 ADPCM 自带 predictor/stepIndex 头，可独立解码（固件上下文已核对）

## evidence

- src/app/src/main/java/com/aiou/agent/voice/offline_asr_engine.kt:60-112 资产校验与原子落盘
- src/app/src/main/java/com/aiou/agent/voice/offline_asr_engine.kt:220-251 转写与急停检查
- src/app/src/main/java/com/aiou/agent/voice/phone_mic_capture.kt:175-253 短时采集与释放路径
- src/app/src/main/java/com/aiou/agent/voice/tts_controller.kt:74-192 播报静音时序与代际隔离
- src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:118-148 BLE 帧入口与看门狗
- src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:426-540 转写后派发与追问上下文
- src/app/src/main/java/com/aiou/agent/voice/voice_codec.kt:80-129 组装器序号与上限
- src/app/src/main/java/com/aiou/agent/voice/voice_routing_policy.kt:12-16 三态路由
- src/app/src/main/java/com/k2fsa/sherpa/onnx/README.md:1-7 vendor 版本与来源声明

## uncertainties

- 真机 AudioRecord READ_BLOCKING 在路由切换或设备停顿时的实际返回行为未静态可证：代码层不注册打断已确证，影响的是滞留时长而非缺陷存在，finding f_voice_04 的严重度需设备证据校准
- 固件对 CMD_LISTEN 在 muted 状态的语义（立即开麦、排队至解静音或忽略）不在本单元内：决定 f_voice_02 外设路径的自录程度，协调器内追问上下文被清已由源码确证
- 宿主侧 UI 在 SPEAKING_QUESTION 时是否禁用手动开麦与重开追问按钮不在本单元内：若宿主有门禁，f_voice_02 的触发面缩小，但协调器公开入口自身的守卫缺失仍存在
- 转写文本经 runGoal 与状态通知后的持久化策略在宿主与 runtime log store，不在本单元：单元内仅确证 PCM 不落盘、ASR 失败 detail 会进状态与日志
- vendor OfflineRecognizer/OfflineStream 的 ptr 非 volatile 且 finalize 与显式 release 无同步，本地引擎以 nativeLock 串行 recognize/release；GC finalize 线程与显式释放的并发双删需原生层证据，按审阅范围不以 vendor 上游质量计入 finding
- BOOT 请求事件由固件按 mic ready/absent 与强制手机麦模式决策后发出（t0127 约定），协调器 force=true 信任该事件；模式切换后延迟到达事件的竞态需固件时序证据

## Findings

- [Medium][85] src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:458 — 空/静音结束帧在运行任务或播报提问时无条件复位状态机

    - ID: f_voice_01; verification: static
    - Evidence: voice_dialog_coordinator.kt:444-467 capture 为空或 isEffectivelySilent 时两个分支均调用 resetToIdleIfTokenMatches; voice_dialog_coordinator.kt:506-520 非空文本派发对 RUNNING_TASK 有 -2 守卫，静音路径无此守卫; voice_dialog_coordinator.kt:511-512 派发时不递增 token，运行任务 token 仍等于 followUpToken，静音复位可命中; VoiceDialogCoordinatorTest.kt:470-475 证明运行中收到第二句音频是受支持路径
    - Impact: 任务运行中收到空 END 或静音 END 后 state 改 IDLE 且 token 递增，运行任务完成后被 token 检查丢弃结果，ask 上下文丢失，还可再启动手动收音与旧任务并行；播报提问时同样丢失追问上下文
    - Fix: 静音/空音频路径先按 state 分流：RUNNING_TASK 时仅提示不复位不改 token；SPEAKING_QUESTION 时保留 pendingFollowUp 与播报回调 token；仅 AWAITING_FOLLOW_UP 或手动收音场景复位

- [Medium][75] src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:215 — 手动开麦与重开追问缺播报中守卫，与 BOOT 路径不一致

    - ID: f_voice_02; verification: static
    - Evidence: voice_dialog_coordinator.kt:215 与 :238 只拦截 RUNNING_TASK，无 SPEAKING_QUESTION 检查; voice_dialog_coordinator.kt:278-280 BOOT 路径明确在播报中拒绝开麦以避免录入 TTS 且不清空上下文; voice_dialog_coordinator.kt:217 手动外设路径直接清 pendingFollowUp 并开续听；手机路径 :344 与 :353-356 同样清上下文
    - Impact: 播报提问期间点手动开麦或重开追问会开启手机麦或外设续听录入自身 TTS，追问上下文被清，播报完成回调因 token 不匹配不再打开续听
    - Fix: 与 BOOT 路径一致：SPEAKING_QUESTION 时拒绝手动开麦与 reopenFollowUpListen 并给出状态提示，或等播报结束回调后再开麦

- [Medium][80] src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:339 — 权限等待期超时后追问上下文丢失，迟到授权以裸文本执行

    - ID: f_voice_03; verification: static
    - Evidence: voice_dialog_coordinator.kt:191-193 播报回调先设 8 秒续听计时再调用 openFollowUpChannel; voice_dialog_coordinator.kt:328-340 未授权分支在取消计时的代码块（:347）之前返回，retry 闭包（:332）只捕获 trigger/force 未快照 PendingFollowUp; voice_dialog_coordinator.kt:542-557 计时到期清 pendingFollowUp 并递增 token；:436-439 上下文在 ASR 时按当前 pending 读取，:501-505 无上下文时以裸文本为 goal; standalone_agent_host.kt:173-180 权限 request 返回值仅代表拉起 Activity 成功，不是已授权或已开麦
    - Impact: 用户 8 秒后才授权时追问上下文已被清，短回答（如店名）脱离原任务单独执行；手动手机路径无计时时 pending retry 无过期，迟到授权可能在无当下手势时补开收音
    - Fix: retry 闭包快照 pendingFollowUp 与 token 并设过期，权限 pending 期间取消或重装计时器；返回值区分已开麦与待授权，过期快照丢弃并提示重新触发

- [Medium][85] src/app/src/main/java/com/aiou/agent/voice/phone_mic_capture.kt:222 — 手机麦阻塞 read 无打断注册且协调器无看门狗，短时开麦可永久滞留

    - ID: f_voice_04; verification: static
    - Evidence: phone_mic_capture.kt:175-180 注释承诺 HardStop 可即时打断阻塞 read; phone_mic_capture.kt:221-225 仅在 read 间隙检查 stop；全文无 stop.register 调用（单元外 hard_stop.kt:12-24 存在该契约）; voice_dialog_coordinator.kt:347 启动手机采集前取消计时且 :381-403 无看门狗，对比 BLE 路径 :124-131 有 20 秒采音看门狗; phone_mic_capture.kt:238-246 finally 的 stop/release 在 read 阻塞时不可达
    - Impact: read 停顿或路由切换时采集线程、AudioRecord 与 microphone 前台类型被无限持有，单飞逻辑拒绝后续手机采集，收音状态卡住直至手动 cancelAll
    - Fix: 采集内以 stop.register { record.stop() } 注册打断并在结束注销；协调器为手机采集加看门狗定时触发 activePhoneCaptureStop，与 BLE 路径一致

- [Medium][85] src/app/src/main/java/com/aiou/agent/voice/voice_codec.kt:95 — 组装器序号严格等值且无回绕/丢包重同步，截断音频静默转写

    - ID: f_voice_05; verification: static
    - Evidence: voice_codec.kt:94-95 序号不等即 DROPPED_OUT_OF_ORDER 且不推进 expectedSeq 也不置整句失效; voice_codec.kt:103 expectedSeq = frame.seq + 1 未做 0xFFFF 回绕处理; voice_codec.kt:107-118 finish 仅 overflow/空时返 null，丢帧后的前缀仍返回 VoiceCapture; 单元外上下文：固件 AudioFramer.sequence\_ 为 uint16_t 全局递增（audio.h:286,300），每块 ADPCM 自带 predictor/stepIndex 头可独立解码（audio.h:96-108）
    - Impact: 单个 BLE DATA 帧丢失或全局序号 65535->0 回绕后整句剩余帧被永久丢弃，转写截断音频且无丢失标记，截断意图可能被当作完整指令执行
    - Fix: expected 取 (seq+1) and 0xFFFF；序号不匹配时以自包含块重同步接收或将整句标记无效，禁止静默返回截断前缀

- [Medium][75] src/app/src/main/java/com/aiou/agent/voice/tts_controller.kt:177 — 播报代际检查与引擎起播之间可插入取消，取消后仍可能起播

    - ID: f_voice_06; verification: static
    - Evidence: tts_controller.kt:161-174 代际复检后同步 dispatchSpeakingChanged(true)，随后 :177-185 无复检直接 engine.speak; tts_controller.kt:194-217 cancel 推进 generation 并 engine.stop 与排队解静音，但无法撤回已排队的后续 engine.speak 调用; offline_tts_engine.kt:65-70 回调注册与 tts.speak 之间无锁，stop（:76-81）可在此间隙清空回调使后续 onDone 无人接收
    - Impact: 用户取消后仍可能播出且不再回调，外设麦已解静音可录入自身 TTS 并进人后续续听
    - Fix: dispatch 与 engine.speak 前在锁内复检 generation/active；引擎端以锁使回调注册与起播对 stop/shutdown 原子并维护已取消标志

- [Medium][75] src/app/src/main/java/com/aiou/agent/voice/standalone_voice_runtime.kt:72 — BLE 控制 3 秒超时后排队任务仍执行，形成无解静音的孤儿静音

    - ID: f_voice_07; verification: static
    - Evidence: standalone_voice_runtime.kt:68-75 submit().get(3s) 超时走 getOrDefault(false)，Future 从未 cancel，排队任务仍按 FIFO 执行; tts_controller.kt:117-122 仅确认成功才 muted=true，:129-138 muteFailed 路径的 releaseMuteIfIdleLocked 因 muted=false 不排解静音（:269-276）
    - Impact: 协调器认为未静音但固件迟到执行 mute 且无 unmute 排队，外设麦保持静音直至下一次成功播报，同时迟到控制字节在预期时点之后才执行
    - Fix: 超时视为结果未知：入队补偿解静音（FIFO 保证排在该 mute 之后）或维护未知静音态并在下次命令前校准，并区分超时与写失败

- [Medium][80] src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:35 — 取消词子串匹配误伤含取消/停止的合法指令

    - ID: f_voice_08; verification: static
    - Evidence: voice_dialog_coordinator.kt:29-36 trim 后 contains 任一关键词即判定取消，关键词含取消/停止/算了/不用了; voice_dialog_coordinator.kt:495-500 命中即 cancelAll 加 onHardStop 且不调用 runGoal
    - Impact: 帮我取消明天的闹钟、停止播放音乐、不要取消订单等合法 goal 被误判急停且任务不执行；空闲无任务时误说同样触发宿主硬急停
    - Fix: 归一化后以精确短语或停止专用模式匹配并排除否定与动宾结构，长句交 runGoal，必要时结合当前状态判定

- [Low][85] src/app/src/main/java/com/aiou/agent/voice/phone_mic_capture.kt:201 — microphone 前台类型降级失败被忽略

    - ID: f_voice_09; verification: static
    - Evidence: phone_mic_capture.kt:200-202 downgrade 忽略 onCaptureActive 的布尔结果; phone_mic_capture.kt:241-245 finally 同样只捕获异常不检查返回值; 单元外上下文：生产实现 AiOuAccessibilityService.setMicrophoneForeground 失败返回 false 并恢复 microphoneForeground=true（AiOuAccessibilityService.kt:352-359）
    - Impact: AudioRecord 已释放但 microphone 前台类型降级失败时采集层无感知，服务长期保持 mic 类型直至下一次切换成功
    - Fix: 检查布尔返回值，失败记日志并重试一次或向状态层反馈，降级失败计入采集结果诊断

## views

```json
{
  "security": {
    "status": "completed",
    "reviewer": "subagent_local_voice_asr_tts"
  },
  "correctness": {
    "status": "completed",
    "reviewer": "subagent_local_voice_asr_tts"
  },
  "contracts": {
    "status": "completed",
    "reviewer": "subagent_local_voice_asr_tts"
  },
  "performance": {
    "status": "completed",
    "reviewer": "subagent_local_voice_asr_tts"
  },
  "design": {
    "status": "completed",
    "reviewer": "subagent_local_voice_asr_tts"
  },
  "robustness": {
    "status": "completed",
    "reviewer": "subagent_local_voice_asr_tts"
  },
  "tests": {
    "status": "completed",
    "reviewer": "subagent_local_voice_asr_tts"
  },
  "documentation": {
    "status": "completed",
    "reviewer": "subagent_local_voice_asr_tts"
  }
}
```

## files_reviewed

```json
[
  "src/app/src/main/java/com/aiou/agent/voice/asr_result.kt",
  "src/app/src/main/java/com/aiou/agent/voice/offline_asr_engine.kt",
  "src/app/src/main/java/com/aiou/agent/voice/offline_tts_engine.kt",
  "src/app/src/main/java/com/aiou/agent/voice/phone_mic_capture.kt",
  "src/app/src/main/java/com/aiou/agent/voice/record_permission.kt",
  "src/app/src/main/java/com/aiou/agent/voice/standalone_voice_runtime.kt",
  "src/app/src/main/java/com/aiou/agent/voice/tts_controller.kt",
  "src/app/src/main/java/com/aiou/agent/voice/voice_codec.kt",
  "src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt",
  "src/app/src/main/java/com/aiou/agent/voice/voice_routing_policy.kt",
  "src/app/src/main/java/com/k2fsa/sherpa/onnx/FeatureConfig.kt",
  "src/app/src/main/java/com/k2fsa/sherpa/onnx/HomophoneReplacerConfig.kt",
  "src/app/src/main/java/com/k2fsa/sherpa/onnx/OfflineRecognizer.kt",
  "src/app/src/main/java/com/k2fsa/sherpa/onnx/OfflineStream.kt",
  "src/app/src/main/java/com/k2fsa/sherpa/onnx/QnnConfig.kt",
  "src/app/src/main/java/com/k2fsa/sherpa/onnx/README.md",
  "src/app/src/test/java/com/aiou/agent/voice/OfflineAsrEngineTest.kt",
  "src/app/src/test/java/com/aiou/agent/voice/PhoneMicCaptureTest.kt",
  "src/app/src/test/java/com/aiou/agent/voice/SpeechCoordinatorTest.kt",
  "src/app/src/test/java/com/aiou/agent/voice/VoiceCodecTest.kt",
  "src/app/src/test/java/com/aiou/agent/voice/VoiceDialogCoordinatorTest.kt",
  "src/app/src/test/java/com/aiou/agent/voice/VoiceRoutingPolicyTest.kt"
]
```
