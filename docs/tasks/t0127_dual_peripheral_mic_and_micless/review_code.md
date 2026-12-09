# Task review t0127（reviewer_focus: 代码）

- task：`t0127_dual_peripheral_mic_and_micless`
- spec：`docs/tasks/t0127_dual_peripheral_mic_and_micless/task.md`
- diff_anchor：`98be847b5e0281ecf946608d8421119ac59fd546`
- target：`git diff 98be847b5e0281ecf946608d8421119ac59fd546`
- round：1
- reviewed_at：2026-12-09T15:35:00+08:00

reviewed_scope: adbb45928fde0472

## Findings

### t0127_code_f0001 - 无麦单板任务运行中短按 BOOT 同时推送急停与手机开麦请求

- 严重度：important
- 锚点：AC-0001（短按仅"在空闲态按有无外接麦分别启动板载收音或推送手机开麦请求事件"）。失败场景：无麦裸板任务执行中短按 `BOOT` → App 先急停，随后立刻开启手机麦收音/弹录音权限。
- 位置：`src/firmware/hid_bridge/voice_service.h:302-316`、`src/firmware/hid_bridge/hid_bridge.ino:906-913`
- 问题：`justPressed()` 在 `taskRunning_ || gestureActive_` 时置 `emergencyStop_` 后 `return`，但松手时 `PairingResetButton` 仍会置 `shortPressPending_`；同一物理短按的下一个 release 轮次走进 `consumeShortPress()` 分支，`micState()==kAbsent` 时又置 `micRequest_`。主循环用 `else if` 先消费急停，下一轮再消费开麦请求，故一次按键产生两个事件。用仓库 `tests/unit/hid_session` harness 副本复现（micReady=absent、`taskRunning=1`、一次按下 120ms 后松开）输出 `EVENT {"event":"button_stop"}` 与 `EVENT {"event":"button_mic"}`。App 侧 `VoiceDialogCoordinator.onPeripheralEvent` 先 `cancelAll()` 回 IDLE、再收到开麦请求时 `state != RUNNING_TASK`，走 `startPhoneCapture(force=true)`，因此急停后手机立刻开始录音。
- 建议：短按动作在 press 时一次性决策并记录"已处理"标记，release 只在"未触发急停/未触发板载收音"时产生开麦请求；或在 `micRequest_` 分支追加 `!taskRunning_.load() && !gestureActive_.load() && !emergencyStop` 判定。

### t0127_code_f0002 - 待命态手机麦采集缺少 microphone 前台服务类型与权限，后台录音被系统限制

- 严重度：important
- 锚点：AC-0002（无麦单板在收到板载 `BOOT` 短按通知/胶囊/NFC 时按需短时开启手机麦克风采集）。失败场景：App 处于独立待命（`MainActivity` 已 finish，仅无障碍服务以前台服务保活）时按 `BOOT`，`AudioRecord` 拿不到有效声音，最终报"未检测到手机麦克风有效声音"。
- 位置：`src/app/src/main/AndroidManifest.xml:9-18`、`src/app/src/main/AndroidManifest.xml:70-78`、`src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:284-296`、`src/app/src/main/java/com/aiou/agent/voice/phone_mic_capture.kt:146-168`
- 问题：清单只声明 `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE`，无障碍服务 `foregroundServiceType="specialUse"`，全仓无 `FOREGROUND_SERVICE_MICROPHONE` 与 `microphone` 类型。按 Android 11+ while-in-use 规则，后台无可见 Activity 的进程只有在以 `microphone` 类型前台服务（含对应权限）运行时才可采集；当前实现由 BLE 回调在待命态直接构造 `AudioRecord`，会被系统静音或拒绝（`startRecording()` 失败），VAD 只会得到零数据。AC-0002 的核心形态（无麦裸板 + 待命态按键开麦）因此不成立。该结论为平台规则判断，AC-0004 真机验收已豁免，尚无真机反证。
- 建议：采集前以 `FOREGROUND_SERVICE_TYPE_MICROPHONE` 启动（或在无障碍服务上补充并切换 `microphone` 类型）前台服务，采集结束立即降级/停止；补齐 `FOREGROUND_SERVICE_MICROPHONE` 声明，并补一次待命态真机留证。

### t0127_code_f0003 - 无可见 Activity 时无法发起懒权限申请，且失败引导不可见

- 严重度：important
- 锚点：AC-0003（`RECORD_AUDIO` 仅在实际触发手机麦克风收音且未授权时按需发起系统运行时权限请求，被拒时给出可诊断引导）。失败场景：无麦用户首次在待命态短按 `BOOT`（或点胶囊 🎙️ / NFC）→ 无权限弹窗、无任何用户提示，手机麦永不开启。
- 位置：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:128-136`、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:670-676`、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1236-1241`、`src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt:174-183`、`src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt:322-326`、`src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:307-315`
- 问题：`recordPermissionRequester` 是全局桩，只有 `MainActivity.onCreate` 会替换为真实 `ActivityResultLauncher` 调用，`onDestroy` 又复位为 `{ false }`；待命态主界面已 finish，`request()` 恒 false。于是 `startPhoneCapture` 返回 false 并 `onStatus("首次使用手机麦克风收音，请允许录音权限")`，但该消息只经 `uiVoiceStatusObserver` 外发，而外设事件路径 `ensureVoiceRuntime(ctx, store)` 未设置观察者，消息被丢弃。结果是主触发路径（BOOT 短按）在未授权时彻底静默，用户必须先手动打开 App 点一次 🎙️ 才能授权。同类问题也存在于 NFC 分支：`MainActivity.kt:341-379` 在 `autoStandby()`（内部 `finish()`）之后用 `lifecycleScope` 发起收音，Activity 销毁会取消协程/吞掉结果，存在竞态。
- 建议：用独立透明权限引导 Activity 或通知 action 承接待命态权限申请，并保证任何失败都有可见反馈（通知/无障碍胶囊/toast 兜底）；NFC 分支在 `autoStandby()` 之前启动收音，或改用与 Activity 生命周期无关的 scope。

### t0127_code_f0004 - 重复触发手机麦会覆盖急停控制器，旧采集无法被急停立即释放

- 严重度：important
- 锚点：AC-0002（静音断句、超时或急停时立即释放 `AudioRecord`）。失败场景：点主页/胶囊 🎙️ 开始手机麦收音后 1 秒内再按 `BOOT`（或再点一次 🎙️）→ 第一次采集的停止控制器丢失，急停只停第二次，第一次继续录音到 VAD 自然结束（最长 10 秒），录音绿点残留。
- 位置：`src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:300-362`、`src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:366-380`
- 问题：`startPhoneCapture` 入口不检查在途采集，直接 `activePhoneCaptureStop = controller` 覆盖旧控制器，并把第二次采集排进单线程 `phoneCaptureExecutor`；第一次采集的 `stop` 不再被任何路径引用，`cancelAll()`/`onPeripheralEvent(BUTTON_STOP)` 只能 trigger 最新控制器，第一次会持续到 `PhoneMicVad` 的静音断句或 10 秒最大时长才 `release()`。第一次结束还会发 `onFollowUpListeningChanged(false)`，排队的第二次随后自行开录，出现"停了一次又自动录第二次"。
- 建议：入口以 `activePhoneCaptureStop != null`（或独立 `captureInFlight` 标记）拒绝重复触发，或先 trigger 旧控制器并等待其释放后再开新会话；每次会话用独立 token 管理并在 `finally` 清理。

### t0127_code_f0005 - `gestureActive_` 与真实手势不一致：press_for 后粘滞、press 未覆盖

- 严重度：minor
- 锚点：AC-0001（短按在"有在途手势"时触发急停）。失败场景：执行过 `press_for`（`scripts/hid_client.py` 调试/raw 通道可用）后，`gestureActive_` 一直为 true，后续空闲态 `BOOT` 短按永远被当作急停，无法触发手机麦请求/板载收音，直到下一条指针指令结束。
- 位置：`src/firmware/hid_bridge/hid_bridge.ino:368-372`、`src/firmware/hid_bridge/hid_bridge.ino:449-463`、`src/firmware/hid_bridge/hid_bridge.ino:948-951`（`holdUntil` 到期只释放鼠标键）
- 问题：`VoiceGestureScope` 析构只写 `setGestureActive(holdUntil != 0)`；`press_for` 把 `holdUntil` 设为未来时刻，析构写入 true，而主循环到时只 `mouse.release()` + `holdUntil = 0`，不再清 `gestureActive_`。反向地，`kPress` 把 `holdUntil` 置 0，命令结束时 `gestureActive_` 被清成 false，此时鼠标键仍处于按下状态，语义同样不符。
- 建议：在 `holdUntil` 到期释放处同步 `voice.setGestureActive(false)`；`kPress` 视为在途手势（按下未释放）直到 `kRelease`/`releaseAll`，或改用一个显式的 `pressed` 状态推导。

### t0127_code_f0006 - `SPEAKING_QUESTION` 期间收到开麦请求会边播报边录音并丢弃追问上下文

- 严重度：minor
- 锚点：AC-0002（`ask_user` 播报结束、经尾音保护窗后才续听）。失败场景：`ask_user` 提问 TTS 正在播报时短按 `BOOT`，手机麦立即开录（录到 TTS 自身），且 `pendingFollowUp` 被清空，用户之后的回答被当成独立新任务。
- 位置：`src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:264-280`、`src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:316-331`
- 问题：`onPeripheralEvent(BUTTON_MIC_REQUEST)` 只排除 `RUNNING_TASK`，`SPEAKING_QUESTION`/ASR 处理中也直接 `startPhoneCapture(force=true)`；`startPhoneCapture` 在非 `AWAITING_FOLLOW_UP` 时清空 `pendingFollowUp` 并置 `manualListenRequested`，同时不取消 `speech`，导致自录 TTS 与上下文丢失。
- 建议：仅允许 `IDLE` / `AWAITING_FOLLOW_UP` 接受按键开麦；`SPEAKING_QUESTION` 时先 `speech.cancel()` 并保留 `pendingFollowUp`，或直接忽略并提示。

### t0127_code_f0007 - 双形态收音路由判定与徽章文案在 4~5 处重复实现

- 严重度：minor
- 锚点：架构/可维护性（重复逻辑易分叉）
- 位置：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:361-366`、`src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt:443-447`、`src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:284-288`、`src/app/src/main/java/com/aiou/agent/ui/readiness_checkup.kt:477-481`、`src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt:642-656` 与 `src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1004-1035`
- 问题：`PHONE || (AUTO && (!connected || micState==ABSENT))` 这一规则在 host、MainActivity、coordinator、体检各写一份；徽章"无麦/板载麦"后缀在主页与设置页各写一份，且 `MainActivity.handleWakeIntent` 用的是 `connected || phoneMicForced` 的变体。任意一处调整（例如把 UNKNOWN 也归为手机麦）都会出现 UI 与路由分叉。
- 建议：抽出单一 `VoiceRoutingPolicy`（含 `usePhoneMic(mode, connected, micState)` 与 `micBadgeLabel`）供四处复用。

### t0127_code_f0008 - 固件 README 未同步新增协议（`mic` 字段、`button_*` 事件、`s`/`i` 控制字节）

- 严重度：minor
- 锚点：文档与实现一致性。位置：`src/firmware/hid_bridge/README.md:69-75`、`src/firmware/hid_bridge/README.md:101-106`
- 问题：README 的 voice 控制说明仍只列 `m`/`u`/`l`，`status` 字段表也未列 `mic`，事件通知 `{"event":"button_stop"}` / `{"event":"button_mic"}` 无任何文档；维护者按 README 对接会漏实现开麦/急停与麦克风能力判定。
- 建议：在 BLE control/voice 小节补 `s`/`i`、`mic` 三态与两类事件的结构和触发时机，并注明事件与状态 JSON 共用 NOTIFY 特征。

### t0127_code_f0009 - 强制手机麦时体检/提示文案与真实形态不符

- 严重度：minor
- 锚点：AC-0003（准确区分展示带麦/无麦外设形态）
- 位置：`src/app/src/main/java/com/aiou/agent/ui/readiness_checkup.kt:502-517`、`src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:396-406`
- 问题：`phoneMicMode` 对 `VoiceSourceMode.PHONE` 无条件为真，即使外设已连接且 `mic=ready`，体检也输出"无外接麦：短按开发板按键或点击胶囊用手机麦短时收音"，并把"已指定手机麦"放在只有 `activeWakeWord` 非空时才追加；手机麦采集的静音/失败提示固定写"未检测到外设麦克风有效声音""手机麦克风…请改用…外接按键"，与当前收音源矛盾。
- 建议：按 `micState` 与实际收音源生成文案（带麦+强制手机麦显示"已连接板载麦，当前强制手机麦"），失败提示改为"手机麦克风"。

## 结论

- 前轮 finding 复核（Round N≥2 才写）：不适用（Round 1）。
- 本轮新发现：9 条（4 important + 5 minor）。
- 未进表的提示：
    - 文件过大（已超阈值且本 task 仍净增，仅提示）：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 1967 行（+50）、`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1795 行（+58）、`src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt` 966 行（+66）、`src/firmware/hid_bridge/hid_bridge.ino` 1011 行（+48）。`VoiceDialogCoordinatorTest.kt` 1179 行（+265）未达测试阈值 1200。
    - 圈复杂度（仅提示）：`VoiceDialogCoordinator.startPhoneCapture` 手算 CC≈15（含权限、状态机、executor、when 分支），建议下轮拆分。
    - 范围外观察：`isSystemBleHidMounted()` 在 `transport == null` 时仍返回 `true`（`standalone_agent_host.kt:1879-1882`），是本次 fail-closed 收口之外残留的 fail-open 兜底；`ENABLE_VOICE=0` 构建虽上报 `mic:"absent"`，但短按不会产生 `button_mic`（`build.sh` 固定 `ENABLE_VOICE=1`，当前不可达）。
    - 设计核对：`mic_probe` 判定/热恢复/挂起、`status.mic` 与 `'s'/'i'`/事件名两端一致、`PointerExecutor` 必填 provider、`voiceSourceMode` 随 `AgentState` 加密快照与口令备份往返、`AudioRecord` finally 释放均成立；`micState()` 在 `initMic` 前恒 `absent`，若手机在开机瞬间连上会出现极短"无麦"回退（毫秒级，未出 finding）。
    - 系统性缺口去重：未在 `task.py list` 找到等价 follow-up；建议新 follow-up 标题「无麦待命态手机麦采集补齐 microphone 前台服务与懒权限可达性，并补双形态真机留证」，slug `micless_standby_mic_fgs_and_device_acceptance`，阻断性：是（关联 AC-0002/AC-0003/AC-0004）。
- 总体判断：固件探测与 App 双形态链路主体成立，但短按事件互斥、后台录音平台前提、待命态懒权限、重复采集释放四处为可观测缺陷，critical/important 未清零。
- 系统性 follow-up：见上（`micless_standby_mic_fgs_and_device_acceptance`；`t0129` 已由本 task 归并，BLE 状态通知/HOGP 接线测试随本 task 收口）。

### AC 复验方式

- AC-0001：TICK-VOID，re_verified。`mic_probe` 判定、`status.mic`、无麦挂起/热恢复、长按 8 秒解绑均实现，但任务/手势运行态短按同一次按键同时产出 `button_stop` 与 `button_mic`（host harness 副本复现），不满足"空闲态才推送手机开麦请求"的语义。
- AC-0002：TICK-VOID，re_verified。三档路由、16kHz 手机麦采集、VAD 断句/超时、finally 释放、急停中止均实现，但待命态采集缺 `microphone` 前台服务类型与 `FOREGROUND_SERVICE_MICROPHONE` 权限（后台录音受限），且重复触发会覆盖急停控制器使旧采集无法立即释放。
- AC-0003：TICK-VOID，re_verified。清单声明、`PointerExecutor` 必填 provider、徽章/设置页/体检区分实现成立，但无可见 Activity 的待命态无法发起懒权限申请且失败引导不可见，首次 `BOOT` 开麦在未授权时静默失败。
- AC-0004：TICK-VALID，trust_prior。用户已明确豁免实物双形态验收（`docs/tasks/t0127_dual_peripheral_mic_and_micless/progress.md` 2026-12-09T15:15 记录），依赖证据为固件 host 单测、`build.sh` 产物、App 离线用例与魅族 20 启动记录，未由我独立在实物上复验。

coverage = 3 / 4

verdict: FAIL

## Round 2 (2026-12-09T16:20:00+08:00)

- round：2
- reviewed_at：2026-12-09T16:20:00+08:00

reviewed_scope: 5869c1ffa5f6e5b6

## Findings

### t0127_code_f0010 - 强制手机麦 + 带麦板时 BOOT 短按仍走板载收音，手机麦路由被绕过

- 严重度：important
- 锚点：AC-0002（「无麦单板（或强制手机麦）在收到板载 `BOOT` 短按通知……按需短时开启手机麦克风采集」）。失败场景：插着 INMP441 的板已配对，用户在设置把收音源设为「强制手机麦」，待命态短按 `BOOT` → 板载麦开始收音并经 BLE 回传、手机不申请也不占用麦克风；同一时刻设置页与体检显示「已连接板载麦，当前强制使用手机麦克风」。
- 位置：`src/firmware/hid_bridge/voice_service.h:304-324`、`src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:303-307`、`src/app/src/main/java/com/aiou/agent/ui/readiness_checkup.kt:507-517`、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1279-1290`
- 问题：固件短按唯一决策依据是 `micState()`：只要 `micState() != kAbsent`，`justPressed` 分支直接 `stream.trigger()` 走板载收音（`voice_service.h:310-315`），只有 `kAbsent` 才在 release 分支 `micRequest_.store(true)`（`:318-324`）。固件没有任何接收 `VoiceSourceMode` 的通道（控制字节仅 `m`/`u`/`l`/`s`/`i`），手机侧 `shouldUsePhoneMic()` 的 `PHONE` 分支只约束 App 内触发（胶囊/主页/NFC/`ask_user` 续听），`onBleAudioPacket` 也不按 `sourceMode` 丢弃板载音频（`voice_dialog_coordinator.kt:118-148`）。主机用例只覆盖「无麦 + 短按 → `button_mic`」（`tests/unit/hid_session/session_cases.cpp:1482-1513`）与「带麦 + 短按 → 板载收音」（`:1622` 起），没有也不可能覆盖强制手机麦与带麦板的组合。结果是 AC-0002 明列的 BOOT 触发路径在一种可达配置下忽略用户显式选择，且与体检文案承诺矛盾。
- 建议：二选一并留证：(a) 手机把 `VoiceSourceMode` 经语音控制特征下发（新增控制字节），固件在 `PHONE` 时短按只置 `micRequest_`、不 `stream.trigger()`；(b) 若确定「板载按钮由板载麦负责」，改写 AC-0002 与 `docs/blueprint/architecture.md:38` 的范围为「无麦/UNKNOWN 板」，同步体检与设置页文案，不再宣称带麦板强制手机麦时 BOOT 走手机麦。

### t0127_code_f0011 - `microphone` 前台服务类型切换与采集钩子异常被静默吞掉

- 严重度：minor
- 锚点：健壮性与可观测（吞咽异常导致失败不可诊断）。失败场景：系统拒绝把无障碍前台服务升级为 `microphone` 类型（类型上限、通知通道不可用、厂商限制）→ `startForeground` 抛异常被 `runCatching` 吞掉，`AudioRecord` 在后台拿不到音源，用户只看到「未检测到手机麦克风有效声音」，无法区分是权限、前台服务还是硬件问题。
- 位置：`src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:292-299`、`src/app/src/main/java/com/aiou/agent/voice/phone_mic_capture.kt:198`、`src/app/src/main/java/com/aiou/agent/voice/phone_mic_capture.kt:219-222`
- 问题：`setMicrophoneForeground` 对 `showForeground` 整体 `runCatching {}` 且不记录；采集侧对 `onCaptureActive(true/false)` 同样 `runCatching`。`onCaptureActive` 是 AC-0002「待命态后台可录」的唯一平台前提，失败既无日志也无状态回传，采集仍继续到 VAD 超时。
- 建议：切换失败至少 `Log.w` 带异常类型；把 `onCaptureActive` 改为返回是否成功，失败时直接 `Failure("待命录音前台服务不可用……")` 并提示去系统设置，避免用「未检测到声音」掩盖平台失败。

### t0127_code_f0012 - 急停后立即重开手机麦时，旧会话把「收音中」状态复位

- 严重度：minor
- 锚点：行为缺陷（UI 状态与真实采集不一致）。失败场景：手机麦采集中按 `BOOT` 急停，随后 1 秒内再点胶囊 🎙️ → 新采集已开始，但胶囊/会话的 `voiceListening` 停在 false，直到本次采集结束。
- 位置：`src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:384-405`
- 问题：`cancelAll()` 清空 `activePhoneCaptureStop` 后允许新采集入队；旧采集返回时先执行 `onFollowUpListeningChanged(false)`（`:394`），再判断 `stillActive`（`:395`）。新采集入队前已在调用线程发出 `true`（`:376`），随后被旧会话的 `false` 覆盖，新任务开始后不再补发 `true`。单线程 `phoneCaptureExecutor` 只保证录音句柄不重叠，不保证监听态事件有序。
- 建议：只在 `stillActive` 时发 `false`（把 `:394` 移到 `if (!stillActive) return@execute` 之后），或按 `token` 维护监听态，`false` 仅由仍持有当前 token 的会话发出。

## 结论

- 前轮 finding 复核（以 diff 与代码为准）：
    - `t0127_code_f0001` 已消除。短按在 press 边沿一次性决策并写 `pressHandled_`，任务/手势态只置 `emergencyStop_`；release 仅在 `!pressHandled_ && !taskRunning_ && !gestureActive_ && micState()==kAbsent` 时置 `micRequest_`（`src/firmware/hid_bridge/voice_service.h:304-324`）。`tests/unit/hid_session/session_cases.cpp:1482-1594` 断言「任务态无麦短按只发 `button_stop`、不发 `button_mic`」；本地重跑 `test_hid_session_firmware.py`/`test_firmware_audio.py`/`test_firmware_pairing_window.py` 106 passed。
    - `t0127_code_f0002` 已消除。清单声明 `FOREGROUND_SERVICE_MICROPHONE`，前台服务类型 `specialUse|microphone`，采集前 `onCaptureActive(true)` → `setMicrophoneForeground(true)` 升级类型、`finally` 降级（`AndroidManifest.xml:16,74`、`AiOuAccessibilityService.kt:292-307`、`phone_mic_capture.kt:198,222`、`standalone_agent_host.kt:146-151`）。残余平台风险见「未进表提示」。
    - `t0127_code_f0003` 已消除。待命态权限改由透明 `RecordPermissionActivity` 承载并同时投递带 `PendingIntent` 的通知，`recordPermissionRequester` 不再依赖 `MainActivity` 生命周期；观察者缺失时 `onStatus` 回落通知（`src/app/src/main/java/com/aiou/agent/voice/record_permission.kt:24-166`、`standalone_agent_host.kt:154-176,1268-1276`、`MainActivity.kt:303,345-369`）。`StandaloneStandbyUiTest` 断言启动/待命期零主动索取、拒绝时通知可见。
    - `t0127_code_f0004` 已消除。`startPhoneCapture` 在 `activePhoneCaptureStop != null` 时拒绝重复触发，不覆盖控制器；`VoiceDialogCoordinatorTest` 的 `duplicate phone mic triggers keep the first stop controller actionable` 断言第二次被拒且 `cancelAll()` 命中原控制器。
    - `t0127_code_f0005` 已消除。`gestureActive_` 由 `DualMouse.pressed()` 真实按下态推导，`press_for` 到期与 `press` 按住均有断言（`hid_bridge.ino:370-381,957`、`dual_hid.h:48`、`session_cases.cpp:1595-1621`）。
    - `t0127_code_f0006` 已消除。`SPEAKING_QUESTION` 收到开麦请求只提示并忽略（`voice_dialog_coordinator.kt:278-281`），单测保留追问上下文。
    - `t0127_code_f0007` 同意遗留。路由与徽章文案重复仍在；`t0138`（`status: draft`）已登记同一收敛项，属跨 task 收敛，不阻断本 task。
    - `t0127_code_f0008` 已消除。`src/firmware/hid_bridge/README.md:71` 起补 `mic` 三态、`s`/`i`、`button_stop`/`button_mic` 与状态通知特征。
    - `t0127_code_f0009` 已消除。体检按真实 `micState` 与 `phoneMicMode` 生成文案，手机麦失败提示改称「手机麦克风」（`readiness_checkup.kt:490-540`、`voice_dialog_coordinator.kt:399-402,449-466`）。
- 本轮新发现：3 条（1 important + 2 minor）。
- 未进表的提示：
    - 文件过大（仅提示，不改 finding）：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 2002 行、`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1795 行、`src/firmware/hid_bridge/hid_bridge.ino` 1019 行、`src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt` 959 行均超实现源码 800 行阈值且本 task 继续净增；`src/app/src/test/java/com/aiou/agent/voice/VoiceDialogCoordinatorTest.kt` 1318 行已过测试源码 1200 行阈值（本 task +404），建议后续拆分。
    - 圈复杂度（仅提示）：`VoiceDialogCoordinator.startPhoneCapture` 手算 CC≈16（权限、单飞、状态机、executor、when），较 Round 1 仍有上升，建议按「权限/单飞/派发」拆分。
    - 交付可见性：`src/app/src/main/java/com/aiou/agent/voice/record_permission.kt` 为未跟踪新文件且未 `git add -N`，不出现在 `git diff` 中；本轮已按 worktree 直读复核，review scope 指纹亦覆盖其内容，但派下一轮前须补 `git add -N`，否则交付可见性不完整（overall 记 INCOMPLETE 的依据）。
    - 平台残余风险（未证实、未出 finding）：待命态升级 `microphone` 前台服务类型依赖系统对无障碍服务的 while-in-use 豁免；`ENABLE_VOICE=0` 时无 `button_mic`（构建固定 `ENABLE_VOICE=1`，不可达）；`isSystemBleHidMounted()` 在 `transport == null` 时仍返回 true（`standalone_agent_host.kt:1914-1917`，本 task 之外的 fail-open 兜底）。
    - 系统性缺口去重：`task.py list` 未见「收音源模式未下发固件」的等价 follow-up；`t0138` 已覆盖 route/copy 收敛。
    - 流程收尾：`t0129` 仍为 `draft`，未按 spec 上下文约定的 `combined` 归并淘汰；其内容（`NOTIFY_UUID` 分发、HOGP 接线、`PointerExecutor` fail-closed 测试）已在本 task 交付，属任务簿记遗留，不影响 AC 判定。
- 总体判断：前轮 4 个 important 与 5 个 minor 均已按代码消除，但「强制手机麦 + 带麦板 + BOOT」仍未走手机麦，AC-0002 打勾不成立，critical/important 未清零。
- 系统性 follow-up：无新增（`f0010` 建议在本 task 内修复或改 spec 范围；`t0138` 继续承接 `f0007`）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`mic_probe` 判定/无麦挂起/热恢复、`status.mic` 与变更通知（`hid_bridge.ino:277,963-982`）、`BOOT`/GPIO7 长按 8 秒解绑、短按 press 期单次决策（`voice_service.h:304-324`）均在代码与 host 用例中成立，本地重跑三套固件单测 106 passed。
- AC-0002：TICK-VOID，re_verified。`microphone` 前台服务类型（f0002）与单飞急停释放（f0004）已修，但「强制手机麦」在带麦板上短按 `BOOT` 仍启动板载收音、不下发 `button_mic`（`voice_service.h:304-324`），AC 明列的 BOOT 触发路径与用户选择不一致。
- AC-0003：TICK-VALID，re_verified。清单声明、透明 `RecordPermissionActivity` + `PendingIntent` 通知、观察者缺失回落、拒绝引导均实现；徽章/设置页/体检按 `micState` 区分，`PointerExecutor.systemBleHidReadyProvider` 已改为必填，`NOTIFY_UUID` 事件分发与 HOGP 接线有单测（`StandaloneStandbyUiTest`、`ReadinessCheckupTest`、`VoiceDialogCoordinatorTest`、`StandaloneRuntimeWiringTest`、`BleHogpReadinessAndReconnectTest` 本地重跑全绿）。
- AC-0004：TICK-VALID，trust_prior。用户已豁免实物双形态验收（`docs/tasks/t0127_dual_peripheral_mic_and_micless/progress.md` 2026-12-09T15:15 记录），依赖固件 host 单测、`build.sh` 产物、App 离线用例与魅族 20 启动记录，未由我独立在实物上复验。

coverage = 3 / 4

verdict: FAIL

## Round 3 (2026-12-09T16:52:04+08:00)

- round：3
- reviewed_at：2026-12-09T16:52:04+08:00

reviewed_scope: 51b663e5b75f5ff5

## Findings

### t0127_code_f0013 - 非待命态的手机麦采集被前台服务门禁直接拒绝

- 严重度：important
- 锚点：AC-0002（「点击主页/胶囊 `🎙️`……按需短时开启手机麦克风采集」）。失败场景：全新安装（`isAutoStandbyPreferred` 默认 false）或无障碍服务重连后 `sharing=false` 时，在 App 主界面点击 `🎙️`（无外设或已连无麦板），已授予录音权限 → 采集立刻返回失败，提示「手机麦克风待命录音前台服务不可用，无法切换 microphone 类型；请在系统设置允许后台使用麦克风」，但前台可见应用录音本不需要该前台服务。
- 位置：`src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:293-307`（`:295` `if (active && !status.value.sharing) return false`）、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:146-152`、`src/app/src/main/java/com/aiou/agent/voice/phone_mic_capture.kt:197-207`
- 问题：`sharing` 只在 `startStandaloneStandby()` 内置 true（`AiOuAccessibilityService.kt:154-166`），`onServiceConnected` 未开自动待命时写入 `SharingState(connected = true)`（`:83-89`），`stopSharing()` 又复位 false。`MainActivity.handleManualVoiceWakeClick`（`ui/MainActivity.kt:427-458`）不检查待命态即调用 `triggerManualVoiceListen` → `startPhoneCapture`，采集线程回调 `defaultPhoneMicCapture` 的 `onCaptureActive(true)`；无障碍服务实例缺失（`AiOuAccessibilityService.instance == null`）同样被 `?: false` 直接判失败。`AutoRecoveryPreferences.isAutoStandbyPreferred` 默认 false（`service/seamless_recovery.kt:27-34`），`MainActivity.onResume` 只在偏好为真时补起待命（`ui/MainActivity.kt:254-266`），因此「应用可见、服务已连接、未进待命」是常态可达状态。附带同因缺陷：`NFC` 触发的 `triggerDetachedVoiceCapture`（`ui/MainActivity.kt:349-366`）与随后 `autoStandby()` 的 `startStandaloneStandby()` 存在竞态，采集线程若先跑就命中同一门禁。既有 `StandaloneStandbyUiTest` 只在 `startStandaloneStandby()` 之后调用 `setMicrophoneForeground`，覆盖不到该状态。
- 建议：把 `microphone` 前台服务升级改为「仅后台需要」——进程/Activity 在前台（或无障碍服务实例缺失但应用可见）时视为成功、不改前台服务类型；只在无可见 UI 时要求 `sharing` 并给出真实平台失败文案。补一条「前台未待命点击 `🎙️` 能开麦」的 Robolectric/JVM 用例，并让 NFC 分支先确保待命或直接复用已激活的前台服务。

### t0127_code_f0014 - 待命态先打开 `AudioRecord` 再升级 `microphone` 前台服务

- 严重度：minor
- 锚点：行为缺陷（AC-0002「待命态按需短时开麦」的平台前提顺序）。失败场景：待命态（无可见 Activity）厂商/系统在缺少 `microphone` 类型前台服务时拒绝创建录音流 → `inputFactory.open()` 先失败，返回「手机麦克风不可用（初始化失败或缺少权限）」，把平台前提缺失误报成权限/硬件问题。
- 位置：`src/app/src/main/java/com/aiou/agent/voice/phone_mic_capture.kt:189-207`
- 问题：`record = inputFactory.open()`（`:190-196`）先于 `onCaptureActive(true)`（`:197-202`），而该钩子的注释与实现都声明「采集前切换 microphone 类型」是后台可录前提。录制静音判定通常发生在 `startRecording()`，故在多数机型上不致命，但顺序与声明的契约相反，且失败时无法区分病因。低置信度（未在任何真机复现）。
- 建议：先 `onCaptureActive(true)`，成功后再 `open()`；`open()` 失败时在 `finally` 里降级 `onCaptureActive(false)`，失败文案区分「无法建立后台录音会话」与「缺少权限」。

### t0127_code_f0015 - 配置不可写时收音源单选仍改写内存配置并渲染未保存值

- 严重度：minor
- 锚点：行为缺陷（设置页状态与持久化不一致）。失败场景：系统无法解密/读取配置（`storeReadable=false`）时进入「ESP32 外设」分组切收音源 → 单选与分组摘要显示新模式，状态栏写「配置不可写」，但配置未落盘，返回后静默还原。
- 位置：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1620-1639`
- 问题：`currentConfig = currentConfig.copy(...)`（`:1627`）在 `if (!storeReadable)`（`:1628`）之前执行；同文件其他设置组均先 `if (!storeReadable) return` 再改状态（如 `:1209`、`:1314`）。另外保存失败（`ok=false`）时同样保留新值并刷新摘要（`:1633-1637`）。
- 建议：先判 `storeReadable` 再改 `currentConfig`；保存失败时回滚到旧值并重设单选。

## 结论

- 前轮 finding 复核（以 diff 与代码为准）：
    - `t0127_code_f0010` 已消除。固件新增 `'p'`/`'a'` 控制字节维护 `phoneMicForced_`（`src/firmware/hid_bridge/voice_service.h:49-58`），空闲短按在 `mic absent || phoneMicForced_` 时只置 `micRequest_`、否则启动板载收音（`:318-345`），强制模式忽略板载唤醒（`:361`）并中止在途板载采集（`:383-387`），断链复位 `setPhoneMicForced(false)`（`src/firmware/hid_bridge/hid_bridge.ino:913-919`）；App 在连接（`agent/standalone_agent_host.kt:1792`）、重连（`:1736-1742`）与设置变更（`ui/AgentSettingsActivity.kt:1636`）下发模式（`voice/standalone_voice_runtime.kt:139-152`）。两侧用例 `session_cases.cpp:1661-1735`（带麦板强手机麦只发 `button_mic`、切回自动可板载收音、在途采集被中止）与 `StandaloneRuntimeWiringTest.kt:714-724` 均在本地重跑通过。
    - `t0127_code_f0011` 原问题已消除：`setMicrophoneForeground` 返回成功位并记录异常（`service/AiOuAccessibilityService.kt:293-307`），采集钩子失败直接释放并给出明确失败文案（`voice/phone_mic_capture.kt:197-207`）。但同一次修复引入「未待命即拒绝」门禁，派生本轮 `f0013`。
    - `t0127_code_f0012` 已消除。会话结束仅在仍持有当前 token 时发 `onFollowUpListeningChanged(false)`，并在 `!stillActive` 时直接返回（`voice/voice_dialog_coordinator.kt:390-397`），急停后重开的旧会话不再复位新会话「收音中」；`VoiceDialogCoordinatorTest.kt:1225` 起有用例。
    - 更早轮次：`f0001`~`f0006`、`f0008`、`f0009` 维持 Round 2 的「已消除」结论，本轮抽查无回归（短按 press 期单次决策、microphone 类型声明、透明权限 Activity、手机麦单飞、`gestureActive_` 由 `DualMouse.pressed()` 推导、`SPEAKING_QUESTION` 忽略开麦、README 协议、体检文案）；`f0007` 同意继续遗留，由 `t0138`（`status: draft`）承接。
- 本轮新发现：3 条（1 important + 2 minor）。
- 未进表的提示：
    - 文件过大（仅提示）：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 2015 行、`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1796 行、`src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt` 959 行、`src/firmware/hid_bridge/hid_bridge.ino` 1022 行均超实现源码 800 行阈值且本 task 继续净增；`src/app/src/test/java/com/aiou/agent/voice/VoiceDialogCoordinatorTest.kt` 1378 行已过测试源码 1200 行阈值（本 task 净增），建议后续拆分。
    - 圈复杂度（仅提示）：`VoiceDialogCoordinator.startPhoneCapture` 手算 CC≈16，本轮新增门禁后仍无下降，建议按「权限/单飞/派发」拆分。
    - 代码格式：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1264` 被压成 `synchronized(lock) {        if (...)`，建议格式化。
    - 交付可见性：`voice/record_permission.kt` 与 `voice/phone_mic_capture.kt` 已入库（`git status` 为 `A`），Round 2 的可见性告警已解除。
    - 平台残余风险（未证实、未出 finding）：待命态从后台把无障碍服务升级为 `microphone` 类型依赖系统豁免（Android 14+ 前台服务启动限制），真机未复验；`ENABLE_VOICE=0` 无 `button_mic`（构建固定 `ENABLE_VOICE=1`，不可达）；`isSystemBleHidMounted()` 在 `transport == null` 时仍返回 true（`agent/standalone_agent_host.kt:1927-1929`，本 task 之外的 fail-open 兜底）。
    - 低风险观察：口令备份恢复若把 `voiceSourceMode` 改成 `PHONE`，在链路不断开时不会触发模式重下发，需等下一次重连；`backend` 无等价 follow-up。
    - 任务簿记遗留：`t0129` 仍为 `draft`，spec 上下文约定「待 `t0119` 合入主干后按 `combined` 归并淘汰」，`t0119` 已 `done` 但未处置；其内容（`NOTIFY_UUID` 分发、HOGP 接线、`PointerExecutor` fail-closed 测试）已在本 task 交付，不影响 AC 判定。
    - 系统性缺口去重：`task.py list` 未见「前台未待命手机麦采集门禁」的等价 follow-up；`t0138` 仅承接 route/copy 收敛。
- 总体判断：f0010/f0011/f0012 的修复主体成立，但 f0011 的修复把「待命前台服务」误做成所有手机麦采集的硬前置，AC-0002 的首页/纯本机 `🎙️` 触发在常态前台未待命下必然失败，critical/important 未清零。
- 系统性 follow-up：无新增（`f0013`~`f0015` 建议本 task 内修复；`t0138` 继续承接 `f0007`）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`mic_probe` 抖动/全零/恒定 DC 判定、无麦挂起与热恢复、`status.mic` 与变更通知、`BOOT`/GPIO7 长按 8 秒解绑、短按 press 期单次决策（含强制手机麦分支）均在代码与 host 用例成立；本地重跑 `pytest tests/unit` 418 passed。
- AC-0002：TICK-VOID，re_verified。三档路由、`'p'`/`'a'` 下发与固件强制模式、VAD 断句/超时/急停 `finally` 释放均成立，但手机麦采集被 `setMicrophoneForeground` 的 `sharing` 门禁限制（`service/AiOuAccessibilityService.kt:295`、`agent/standalone_agent_host.kt:148`），前台未待命的首页/纯本机 `🎙️` 触发必然失败，AC 明列路径不成立。
- AC-0003：TICK-VALID，re_verified。`RECORD_AUDIO` 懒申请仅在触发采集且未授权时发起，透明 `RecordPermissionActivity` + 通知 PendingIntent 承载待命态请求，拒绝有可见引导；徽章/设置页/体检按 `HidStatus.micState` 区分，`PointerExecutor` 必填 provider，`NOTIFY_UUID` 事件分发与 HOGP 接线有单测；`pytest tests/unit` 与 `:app:testDebugUnitTest` 目标类本地重跑绿。
- AC-0004：TICK-VALID，trust_prior。用户 2026-12-09T15:15 明确豁免实物双形态验收（`docs/tasks/t0127_dual_peripheral_mic_and_micless/progress.md`），依赖固件 host 单测、`build.sh` 产物与魅族 20 启动记录，未由我在实物上复验。

coverage = 3 / 4

verdict: FAIL

## Round 4 (2026-12-09T17:15:12+08:00)

- round：4
- reviewed_at：2026-12-09T17:15:12+08:00

reviewed_scope: d4dfafb0b0e5f27b

## Findings

### t0127_code_f0016 - microphone 前台服务类型在升级时读取旧标志，API 34+ 后台录音实际未获该类型

- 严重度：important
- 锚点：AC-0002（无麦单板或强制手机麦在后台待命期按需短时开启手机麦克风采集）。失败场景：Android 14+（targetSdk 35）待命态无可见 Activity 时按 `BOOT`/胶囊 `🎙️` 触发手机麦 → 采集线程调用 `onCaptureActive(true)` → `setMicrophoneForeground(true)` 先 `showForeground`、后写 `microphoneForeground=true`，`showForeground` 用旧值 false 向 `startForeground` 传 `FOREGROUND_SERVICE_TYPE_SPECIAL_USE`；采集期间服务始终不带 `microphone` 类型，`AudioRecord` 在后台被系统拒绝或静音，最终报「手机麦克风无法开始录音」/「未检测到手机麦克风有效声音」。反向地，采集结束的 `onCaptureActive(false)` 又用旧值 true 把服务切成 `specialUse|microphone` 并保持。
- 位置：`src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:293-306`、`src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:308-315`、`src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:332-337`；测试未覆盖实际类型：`src/app/src/test/java/com/aiou/agent/ui/StandaloneStandbyUiTest.kt:55`（`@Config(sdk = [32])`）、`:447-457`（只断言布尔字段）、`:475-487`（只断言 `foregroundServiceType` 纯函数）。
- 问题：`showForeground` 的类型唯一来源是 `foregroundServiceType(microphoneForeground)`，而赋值发生在调用之后，类型与状态相位相反。API ≤33 走两参 `startForeground` 由清单取类型，掩盖问题；API 34+ 走三参分支，正是本 task 目标机魅族 20（API 33）之外的受支持版本。Round 1 `f0002` 的运行时行为目标（待命后台可录）因此在当前实现上仍未达成；Round 3 `f0013` 的「前台非待命可升级」也只是不再被 `sharing` 拒绝，升级本身没有发生。`PhoneMicCaptureTest` 能覆盖 `onCaptureActive(true) → open()` 顺序，但覆盖不到该钩子内部把旧类型传给系统。
- 建议：先 `microphoneForeground = active` 再 `showForeground`（或直接把 `active` 传入 `foregroundServiceType`）；新增 API 34 Robolectric 断言实际传给 `startForeground` 的类型（升级时含 microphone、降级时不含）。同时在 `!active && status.value.standbyMode == StandbyMode.NONE` 时 `stopForeground(STOP_FOREGROUND_REMOVE)`，与 `f0017` 一并处理。

### t0127_code_f0017 - 前台非待命收音结束后残留「画面共享已开启」常驻通知

- 严重度：minor
- 锚点：行为缺陷（用户可见状态与真实状态不符）。失败场景：关闭自动待命的常态下，在主界面点 `🎙️` 收音（无障碍服务已连接）→ 采集结束 `setMicrophoneForeground(false)` 仍调用 `showForeground(standalone=false)` 并 `startForeground`，无障碍服务保持前台，`setOngoing(true)` 的「欧宝画面共享已开启」通知不消失；清理只发生在用户点通知动作或服务销毁时。
- 位置：`src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:293-306`、`src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:275-279`、`src/app/src/main/java/com/aiou/agent/service/sharing_notification.kt:26-43`
- 问题：本轮去掉 `sharing` 门禁后，任何前台手机麦采集都会把本不需要前台服务的无障碍服务提升为前台服务，降级路径只刷新通知、不退出前台；通知文案还误报画面共享。功能不阻断，但用户每次点 `🎙️` 后都会留下不可滑除的常驻通知，直到手动停止待命。
- 建议：仅待命态（或无可见界面）进入/保留前台服务；前台采集结束且 `standbyMode == NONE` 时 `stopForeground(STOP_FOREGROUND_REMOVE)` 并 `controls.hide()`。

### t0127_code_f0018 - 无障碍服务未连接时手机麦采集仍以「待命前台服务不可用」失败

- 严重度：minor
- 锚点：AC-0002（点击主页/胶囊 `🎙️` 按需开麦）。失败场景：新装未启用无障碍、应用可见、已授予录音权限，点 `🎙️` → `AiOuAccessibilityService.instance == null` → `onCaptureActive(true)` 返回 false → 采集直接失败并提示「待命录音前台服务不可用，无法切换 microphone 类型；请在系统设置允许后台使用麦克风」；病因（服务未连接）与实际状态（应用在前台）均与该文案不符。
- 位置：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:146-151`、`src/app/src/main/java/com/aiou/agent/voice/phone_mic_capture.kt:189-199`、`src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt:427-439`
- 问题：Round 3 `f0013` 的建议包含「无障碍服务实例缺失但应用可见时视为成功」，本轮只移除了 `sharing` 门禁，`?: false` 未动。前台可见应用录音不需要该无障碍前台服务；当前把服务未连接与平台后台限制混为一谈。`MainActivity` 也未在点击前引导开启无障碍。
- 建议：前台可见（或实例缺失）时不要求 `setMicrophoneForeground` 成功，直接采集并仅在后台待命时校验类型；若坚持要求无障碍，先在 `handleManualVoiceWakeClick` 提示「请先开启无障碍」并 spotlight，不落到录音失败文案。

## 结论

- 前轮 finding 复核（以 diff 与代码为准）：
    - `t0127_code_f0001`：维持已消除。短按在 press 边沿一次决策并记录 `pressHandled_`，任务/手势态只推 `button_stop`（`src/firmware/hid_bridge/voice_service.h:305-345`）；`pytest tests/unit -q` 418 passed。
    - `t0127_code_f0002`：行为目标在 API 34+ 未达成。清单权限与 `specialUse|microphone` 声明在位（`src/app/src/main/AndroidManifest.xml:16`、`:74`），但运行时类型切换相位反过来，采集期间实际不是 microphone 类型，由 `f0016` 重新阻断。
    - `t0127_code_f0003`：维持已消除。透明 `RecordPermissionActivity` + 带 `PendingIntent` 通知、观察者缺失回落与拒绝引导均在位；`StandaloneStandbyUiTest` 11 例通过。
    - `t0127_code_f0004`：维持已消除。手机麦单飞拒绝重复触发，不清空/覆盖在途控制器（`src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:344-374`）。
    - `t0127_code_f0005`、`f0006`：维持已消除，本轮抽查无回归（`gestureActive_` 由真实按下态推导；`SPEAKING_QUESTION` 忽略按键开麦）。
    - `t0127_code_f0007`：仍遗留，`t0138`（`status: draft`）承接 `VoiceRoutingPolicy` 与徽章文案收敛。
    - `t0127_code_f0008`、`f0009`：维持已消除（固件 README 协议、体检按真实 `micState` 生成文案）。
    - `t0127_code_f0010`：维持已消除。`'p'`/`'a'` 下发、固件强制模式短按路由与在途板载采集中止均有 host 用例。
    - `t0127_code_f0011`：异常路径本身已消除（返回成功位、记录异常、失败映射为明确文案）；但同一次重写留下 `f0016`/`f0017`。
    - `t0127_code_f0012`：维持已消除。会话结束仅在仍持有当前 token 时发 `onFollowUpListeningChanged(false)`（`src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:390-397`）。
    - `t0127_code_f0013`：修不彻底。`sharing` 门禁已去掉（`src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:293-306`），前台非待命主场景不再被拒；但「升级 microphone 类型」因标志顺序未真正发生（`f0016`），实例缺失分支仍失败并给出错误病因（`f0018`）。
    - `t0127_code_f0014`：已消除。`src/app/src/main/java/com/aiou/agent/voice/phone_mic_capture.kt:189-214` 先 `onCaptureActive(true)` 再 `open()`，`open()` 异常/返回 null 均 `downgrade()`，成功路径 `finally` 再降级；`PhoneMicCaptureTest` 9 例通过。
    - `t0127_code_f0015`：仍存在。`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1626-1637` 仍先 `currentConfig = currentConfig.copy(...)` 再判 `storeReadable`，保存失败也不回滚。处置为遗留 `t0138`（`status: draft`），属 minor 不阻断；`t0138` 需从 draft 提升以免遗漏。
- 本轮新发现：3 条（1 important + 2 minor）。
- 未进表的提示：
    - 文件过大（仅提示）：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 2015 行、`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1796 行、`src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt` 959 行、`src/firmware/hid_bridge/hid_bridge.ino` 1022 行、`src/app/src/test/java/com/aiou/agent/voice/VoiceDialogCoordinatorTest.kt` 1378 行，均超阈值且本 task 继续净增。
    - 圈复杂度（仅提示）：`VoiceDialogCoordinator.startPhoneCapture` 手算 CC≈16，仍建议按「权限/单飞/派发」拆分。
    - 平台残余（未出 finding）：Android 14+ 待命态由系统唤起前台服务的限制未真机复验；`isSystemBleHidMounted()` 在 `transport == null` 时仍返回 true（本 task 之外的 fail-open 兜底）。
    - 流程簿记：`t0138` 仍为 draft；`t0129` 仍为 draft，spec 上下文约定的 `combined` 归并未执行。
- 总体判断：`f0013`/`f0014` 修复方向成立，但 `f0013` 的「前台可升级 microphone 类型」被 `setMicrophoneForeground` 的标志顺序抵消，待命态手机麦采集在 API 34+ 拿不到 microphone 前台服务类型，AC-0002 打勾不成立，critical/important 未清零。
- 系统性 follow-up：无新增（`f0016` 建议本 task 内修复；`f0017`/`f0018` 可在本 task 或并入 `t0138`；`t0138` 继续承接 `f0007`/`f0015` 与测试轴 `f0006`/`f0007`）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`pytest tests/unit -q` 418 passed；`mic_probe` 抖动/全零/恒定 DC 判定、无麦挂起与热恢复、`status.mic` 与主动通知、`BOOT`/GPIO7 长按 8 秒解绑、短按 press 期单次决策（含强制手机麦）均由 host 用例实跑。
- AC-0002：TICK-VOID，re_verified。三档路由、`'p'`/`'a'`、VAD 断句/超时/急停 `finally` 释放、`Button` 急停均成立，但 `setMicrophoneForeground` 在升级时把旧值传给 `startForeground`（`src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:296-297`、`:311`），API 34+ 待命态采集期间服务实际为 `specialUse`，后台录音被系统限制；同时实例缺失时仍以错误病因拒绝（`f0018`），AC 明列的待命/首页开麦路径不成立。
- AC-0003：TICK-VALID，re_verified。`RECORD_AUDIO` 懒申请、透明 `RecordPermissionActivity` + 通知、拒绝引导、徽章/设置页/体检按 `micState` 区分、`PointerExecutor` 必填 provider、`NOTIFY_UUID` 分流与 HOGP 接线均在位；本轮选中 `StandaloneStandbyUiTest` 11、`ReadinessCheckupTest` 16、`StandaloneRuntimeWiringTest` 16、`BleHogpReadinessAndReconnectTest` 9、`HidProtocolTest` 8、`PhoneMicCaptureTest` 9、`VoiceDialogCoordinatorTest` 22，共 91 例全绿。
- AC-0004：TICK-VALID，trust_prior。用户 2026-12-09T15:15 明确豁免实物双形态验收（`docs/tasks/t0127_dual_peripheral_mic_and_micless/progress.md`），依赖固件 host 单测、`build.sh` 产物与魅族 20 启动记录，未由我在实物上复验。

coverage = 3 / 4

verdict: FAIL

## Round 5 (2026-12-09T17:34:58+08:00)

- round：5
- reviewed_at：2026-12-09T17:34:58+08:00

reviewed_scope: a42cbea49155b684

## Findings

### t0127_code_f0019 - `t0138` 转派记录漏掉 `f0017` 的常驻通知收口，且与 `f0018` 内容对调

- 严重度：minor
- 锚点：遗留转派不完整（后续 task 按现文实施后，用户可见的残留常驻通知仍不会消失）
- 位置：`docs/tasks/t0138_dual_peripheral_route_copy_and_protocol_cleanup/task.md:16-17`、`src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:293-309`、`src/app/src/main/java/com/aiou/agent/service/sharing_notification.kt:26-27`
- 问题：Round 4 的 `f0017` 是「前台非待命采集结束后服务仍停在前台、`setOngoing(true)` 的『欧宝画面共享已开启』通知不消失」，修复要求是采集结束且 `standbyMode == NONE` 时 `stopForeground(STOP_FOREGROUND_REMOVE)` 并 `hide()`；`f0018` 才是「无障碍实例缺失时的失败文案」。`t0138` 两条描述正好对调，且 `f0017` 只写成「失败文案中性化」，未包含退出前台/移除通知。当前 `setMicrophoneForeground(false)`（`AiOuAccessibilityService.kt:297-301`）仍无条件 `showForeground`，通知标题仍取非 standalone 文案（`sharing_notification.kt:26`），按现 `t0138` 范围实施只会改文案，常驻通知缺陷会残留。
- 建议：`t0138` 增列「非待命且 `standbyMode == NONE` 时采集结束 `stopForeground(STOP_FOREGROUND_REMOVE)` + `controls.hide()`」，并修正两条 finding 的 id 与描述映射。

## 结论

- 前轮 finding 复核（以 diff 与代码为准）：
    - `t0127_code_f0016` 已消除。`setMicrophoneForeground` 先写 `microphoneForeground = active`（`src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:297`）再 `showForeground`，API 34+ 三参 `startForeground` 用当前值取类型（`:314`），异常回滚旧值（`:301-303`）；新增 `MicrophoneForegroundServiceTypeTest` 在 `@Config(sdk = [34])` 下断言 `ShadowService.getForegroundServiceType()` 精确等于 `SPECIAL_USE or MICROPHONE`（`src/app/src/test/java/com/aiou/agent/service/MicrophoneForegroundServiceTypeTest.kt:15-32`）。旧顺序（先 startForeground 后写标记）该断言必红，属真实类型断言而非布尔字段或纯函数替身；本地 `:app:testDebugUnitTest` 该用例与 `StandaloneStandbyUiTest` 11 例全绿。
    - `t0127_code_f0017`：仍存在，按 minor 转 `t0138`；转派范围不完整，见本轮 `f0019`。
    - `t0127_code_f0018`：仍存在，按 minor 转 `t0138`（`?: false` 未改，未连接无障碍时点 `🎙️` 仍报待命前台服务失败）；不影响待命/前台待命常态路径。
    - `t0127_code_f0001`~`f0006`、`f0008`~`f0015`：维持 Round 4 结论（已消除或按 minor 遗留 `t0138`），本轮只改 `AiOuAccessibilityService.kt` 与新增测试，抽查上述路径无回归；`f0007` 仍由 `t0138` 承接，`f0015` 仍在 `t0138` 清单。
- 本轮新发现：1 条（0 blocking + 1 minor）。
- 未进表的提示：
    - 文件过大（仅提示）：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 2015 行、`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1796 行、`src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt` 959 行、`src/firmware/hid_bridge/hid_bridge.ino` 1022 行，均超实现源码 800 行阈值且本 task 继续净增；`src/app/src/test/java/com/aiou/agent/voice/VoiceDialogCoordinatorTest.kt` 1378 行超测试源码 1200 行阈值。
    - 圈复杂度（仅提示）：`VoiceDialogCoordinator.startPhoneCapture` 手算 CC≈16，仍建议按「权限/单飞/派发」拆分。
    - 新增类型用例只断言升级方向，未断言降级后类型回到 `SPECIAL_USE`（`MicrophoneForegroundServiceTypeTest.kt:18-35`）；属测试轴覆盖面提示，不计 finding。
    - 平台残余（未证实、未出 finding）：Android 14+ 待命态由后台把无障碍前台服务切换为 `microphone` 类型仍依赖系统豁免，未真机复验；`isSystemBleHidMounted()` 在 `transport == null` 时仍返回 true（本 task 之外的 fail-open 兜底）。
    - 任务簿记：`t0138` 仍为 `draft`（`docs/tasks/t0138_dual_peripheral_route_copy_and_protocol_cleanup/progress.md:7`），`t0129` 的 `combined` 归并仍未执行；`task.py review-status` 报 `missing_disposition=t0127_test_f0010`，属测试轴处置表待补录，不影响本报告代码轴判定。
    - 交付可见性：本轮新增测试与 `t0138` spec 均以 `git add -N` 出现在 `git diff 98be847b5e0281ecf946608d8421119ac59fd546` 中，无 reviewer 不可见的未跟踪交付文件。
- 总体判断：`f0016` 修复成立且被 SDK 34 真实服务类型断言锁定，前轮唯一 blocking 已消除；剩余 `f0017`/`f0018` 与本轮 `f0019` 均为 minor，无未解决 critical/important。
- 系统性 follow-up：无新增（`f0017`/`f0018`/`f0019` 归 `t0138`，需将该 task 从 `draft` 提升后实施）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`pytest tests/unit -q` 418 passed；`mic_probe` 有效抖动/全零/恒定 DC 判定、无麦挂起与热恢复、`status.mic` 与主动通知、`BOOT`/GPIO7 长按 8 秒解绑、短按 press 期单次决策（含强制手机麦）均由 host 用例实跑。
- AC-0002：TICK-VALID，re_verified。三档路由、`'p'`/`'a'` 强制模式、16kHz 手机麦采集与 VAD 断句/超时/急停 `finally` 释放成立；`microphone` 前台服务类型在同一 `startForeground` 中生效（`AiOuAccessibilityService.kt:297,314`，SDK 34 用例实跑通过），待命/前台待命与首页触发路径不再被门禁阻断；`f0018` 仅剩未连接无障碍时的错误文案（minor，转 `t0138`）。
- AC-0003：TICK-VALID，re_verified。`RECORD_AUDIO` 懒申请、透明 `RecordPermissionActivity` + `PendingIntent` 通知、拒绝引导、徽章/设置页/体检按 `micState` 区分、`PointerExecutor` 必填 provider、`NOTIFY_UUID` 分发与 HOGP 接线均在位；`StandaloneStandbyUiTest` 11 例与全量 `pytest tests/unit` 绿。
- AC-0004：TICK-VALID，trust_prior。用户 2026-12-09T15:15 明确豁免实物双形态验收（`docs/tasks/t0127_dual_peripheral_mic_and_micless/progress.md`），依赖固件 host 单测、`build.sh` 产物与魅族 20 启动记录，未由我在实物上复验。

coverage = 3 / 4

verdict: PASS
