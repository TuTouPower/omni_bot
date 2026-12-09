---
tid: "t0127"
slug: "dual_peripheral_mic_and_micless"
title: "手机 App 同时支持带麦克风与不带麦克风两种外接 ESP32 装置"
kind: "entry"
created_at: "2026-12-08T22:15:46+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0127_dual_peripheral_mic_and_micless"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "98be847b5e0281ecf946608d8421119ac59fd546"
spec_source_sha: "01d3370d5ca3c11264387b4f5c19e75c659c7b62"
depends_on: "t0128"
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-09T03:24:19+08:00 | promoted: draft -> todo (review_level=full)
- 2026-12-09T14:00:00+08:00 | 固件：新增 `mic_probe.h`（峰峰值/过零连续确认、全零/恒定 DC 判无麦、10 帧确认、热恢复），`status`/状态通知新增 `mic`；无麦挂起 WakeNet9；`PairingResetButton` 新增短按释放边沿；短按（GPIO0 BOOT 与 GPIO7 外键 OR）在任务/手势态释放 HID 并推 `button_stop`，空闲无麦推 `button_mic`，带麦启动板载收音；任务态经语音控制 `'s'`/`'i'` 标记。
- 2026-12-09T14:05:00+08:00 | App：`VoiceSourceMode`（AUTO/PERIPHERAL/PHONE）随加密快照往返；新增 `AudioRecordPhoneMicCapture` 与可注入 `PhoneAudioInput`（16k/16bit/mono、VAD 断句、首句等待、最大单句、急停与 finally stop+release）；`VoiceDialogCoordinator` 按外设 `mic` 能力路由手机/板载收音，BOOT 事件分发急停/开麦，`ask_user` 尾音窗按形态续听。
- 2026-12-09T14:10:00+08:00 | 懒权限与 UI：清单声明 `RECORD_AUDIO`，仅手机麦实际触发时经 `MainActivity` 运行时申请；主页徽章/设置页外设分组/四项体检按 `mic` 区分板载麦与无麦，无麦不误报唤醒词异常；新增收音源策略设置弹层。`PointerExecutor.systemBleHidReadyProvider` 改为显式必填，测试全部按系统挂载态注入。
- 2026-12-09T14:30:00+08:00 | 门禁：`pytest tests/unit -q` 415 passed；全量 Gradle（app/testapp JVM、release 清单、assembleDebug、lintDebug）BUILD SUCCESSFUL；`pytest .repo_template/tests -q -m contract` 408 passed/1 skipped；`./src/firmware/build.sh --download-models` 生成应用与 ESP-SR 模型镜像。
- 2026-12-09T14:42:00+08:00 | 真机：魅族 20（serial `adb-381QYFF4223B3-0zCFN2`）安装新 debug APK，启动无崩溃，未预先弹 `RECORD_AUDIO`（清单已声明、运行时未授权）；在线板仍为旧固件，`status` 无 `mic` 字段，App 按 UNKNOWN 回落板载麦，徽章维持「蓝牙直触」。无串口与第二种硬件形态，AC-0004 留待烧录新固件后双形态实测。
- 2026-12-09T15:51:16+08:00 | Round 1 修复：固件短按在 press 时一次性决策并记录 `pressHandled_`，任务/手势态只推 `button_stop`；`gestureActive_` 改由真实指针按下状态推导，`press_for` 到期与 `press` 按住均正确；README 同步 `mic`/`button_*`/`s`/`i`/状态通知特征。App 侧手机麦单飞（重复触发拒绝）、`SPEAKING_QUESTION` 忽略按键开麦、强制手机麦体检文案按真实形态生成；待命态录音权限改由透明 `RecordPermissionActivity` + 带 PendingIntent 通知承载，NFC 收音改用与 Activity 生命周期无关的执行器；无障碍前台服务在采集期间叠加 `microphone` 类型并声明 `FOREGROUND_SERVICE_MICROPHONE`。测试补固件短按互斥/手势状态/状态通知 `mic`、手机麦重复触发/权限恢复/播报态守卫/PCM 裁剪与小端、前台服务类型、待命权限 Activity 与通知、`s`/`i` 下发。
- 2026-12-09T16:03:30+08:00 | Round 1 门禁：`pytest tests/unit -q` 417 passed；`./src/firmware/build.sh` 成功；`./src/gradlew :app:testDebugUnitTest :testapp:testDebugUnitTest :testapp:processReleaseMainManifest assembleDebug lintDebug` BUILD SUCCESSFUL；`pytest .repo_template/tests -q -m contract` 408 passed/1 skipped。
- 2026-12-09T16:36:42+08:00 | Round 2 修复：新增固件语音控制字节 `'p'` 强制手机麦 / `'a'` 自动跟随，固件保存 `phoneMicForced_`；空闲短按在 `mic==absent || phoneMicForced_` 时只推 `button_mic`，强制模式不启动板载收音并在切换时中止在途板载采集，断链复位为自动；App 在连接/重连与设置变更时经 `syncVoiceSourceMode` 下发 `p`/`a`。前台服务类型切换失败改为返回布尔并记录日志，采集侧映射为明确失败文案；手机麦采集会话只在仍持有当前 token 时发 `onFollowUpListeningChanged(false)`，避免急停重开被旧会话复位。补固件强制手机麦 host 用例、`p`/`a` 契约、App 模式同步与旧会话代际测试。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-09T15:51:16+08:00)

来源：`review_code.md` 与 `review_test.md`。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0127_code_f0001|important|已修|短按在 press 边沿一次决策并记录 `pressHandled_`；任务/手势态只推 `button_stop`，release 不再补发 `button_mic`。新增任务态无麦短按只发 stop 的 host 用例并强化原用例断言。|src/firmware/hid_bridge/voice_service.h:302; tests/unit/hid_session/session_cases.cpp:1551|
|t0127_code_f0002|important|已修|清单声明 `FOREGROUND_SERVICE_MICROPHONE`，无障碍前台服务类型改为 \`specialUse|microphone\`；采集前后切换/降级 microphone 类型。补清单、前台服务类型与采集钩子测试。|
|t0127_code_f0003|important|已修|新增透明 `RecordPermissionActivity` 承载待命态运行时权限，权限请求同时投递带 PendingIntent 的通知；允许后自动补开被拦下的收音，拒绝时通知+文案引导。NFC 收音改用与 Activity 生命周期无关的执行器并先于 `finish()` 触发。|src/app/src/main/java/com/aiou/agent/voice/record_permission.kt:24; src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:157; src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt:355|
|t0127_code_f0004|important|已修|手机麦采集改为单飞：在途采集未释放时重复触发直接拒绝，绝不覆盖 `activePhoneCaptureStop`；急停/超时仍命中原控制器。补重复触发与急停释放测试。|src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:345|
|t0127_code_f0005|minor|已修|`gestureActive_` 改由 `DualMouse.pressed()` 真实按下状态推导；`press_for` 到期释放、`press` 按住未释放、`reset`/`releaseAll` 均一致。补固件手势状态用例。|src/firmware/hid_bridge/hid_bridge.ino:369; src/firmware/hid_bridge/dual_hid.h:62|
|t0127_code_f0006|minor|已修|`SPEAKING_QUESTION` 期间收到 `button_mic` 直接提示并忽略，不再开麦自录 TTS 或清空追问上下文。补播报态守卫用例。|src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:280|
|t0127_code_f0007|minor|遗留|路由判定与徽章文案仍多处重复；抽 `VoiceRoutingPolicy` 属独立收敛，转 follow-up 统一处理。|t0138|
|t0127_code_f0008|minor|已修|README 补齐 `status.mic` 三态、`s`/`i` 任务运行标记、`button_stop`/`button_mic` 事件结构与状态通知特征说明。|src/firmware/hid_bridge/README.md:71|
|t0127_code_f0009|minor|已修|强制手机麦时体检按真实 `micState` 生成文案（板载麦就绪显示「已连接板载麦，当前强制使用手机麦克风」）；手机麦静音/失败提示改称「手机麦克风」。|src/app/src/main/java/com/aiou/agent/ui/readiness_checkup.kt:512; src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:452|
|t0127_test_f0001|important|已修|补 speech 晚于预卷的精确裁剪用例（12960 样本）与采集返回 PCM 字节级比对；小端字节序单独断言。|src/app/src/test/java/com/aiou/agent/voice/PhoneMicCaptureTest.kt:110|
|t0127_test_f0002|minor|已修|`mic_probe` 用例追加 absent→ready 翻转后的主动状态通知断言、稳定期不重复推送与 1s 周期通知仍携带 `mic`。|tests/unit/hid_session/session_cases.cpp:1450|
|t0127_test_f0003|minor|已修|新增 `s`/`i` 字节下发用例，锁定 `notifyTaskRunning` 写 `CMD_TASK_START`/`CMD_TASK_IDLE`。|src/app/src/test/java/com/aiou/agent/agent/StandaloneRuntimeWiringTest.kt:664|
|t0127_test_f0004|minor|已修|补权限被拒分支（`request()` 返回 false）与允许后自动补开收音断言；Robolectric 断言启动/待命期 requester 调用为 0。|src/app/src/test/java/com/aiou/agent/voice/VoiceDialogCoordinatorTest.kt:1182; src/app/src/test/java/com/aiou/agent/ui/StandaloneStandbyUiTest.kt:479|
|t0127_test_f0005|minor|已修|PCM 载荷断言升级为完整字节序列比对并锁定 `+1000/-1000` 的 `E8 03/18 FC` 小端。|src/app/src/test/java/com/aiou/agent/voice/PhoneMicCaptureTest.kt:135|

### Round 2 (2026-12-09T16:36:42+08:00)

来源：`review_code.md` Round 2。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0127_code_f0010|important|已修|新增语音控制字节 `p`（强制手机麦）/`a`（自动跟随），固件保存 `phoneMicForced_`；空闲短按在 \`mic absent||
|t0127_code_f0011|minor|已修|前台服务类型切换改为返回成功位并记录诊断；采集钩子异常不再 `runCatching` 静默吞掉，失败直接释放录音并返回「待命录音前台服务不可用」明确文案。补失败映射与不进入采集循环断言。|src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:293; src/app/src/main/java/com/aiou/agent/voice/phone_mic_capture.kt:198; src/app/src/test/java/com/aiou/agent/voice/PhoneMicCaptureTest.kt:206|
|t0127_code_f0012|minor|已修|手机麦会话结束仅在仍持有当前 token 时发 `onFollowUpListeningChanged(false)`，急停后重开的旧会话不再复位新会话「收音中」。补急停后立即重开的会话代际测试。|src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:390; src/app/src/test/java/com/aiou/agent/voice/VoiceDialogCoordinatorTest.kt:1225|
|t0127_code_f0007|minor|遗留|路由判定与徽章文案重复未在本轮收敛；继续由 `t0138` 承接统一 `VoiceRoutingPolicy`。|t0138|

### Round 3 (2026-12-09T17:05:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0127_code_f0013|important|已修|`setMicrophoneForeground` 不再要求待命/共享态；前台 App 直接点主页 🎙️ 也能升级 microphone 类型。补非待命前台升级用例|src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt / src/app/src/test/java/com/aiou/agent/ui/StandaloneStandbyUiTest.kt|
|t0127_code_f0014|minor|已修|先升级 microphone 前台服务类型再创建 AudioRecord；升级失败不占用录音资源，打开失败路径补降级|src/app/src/main/java/com/aiou/agent/voice/phone_mic_capture.kt|
|t0127_code_f0015|minor|遗留|配置不可写时收音源单选仍改写内存配置并渲染未保存值|t0138|
|t0127_test_f0006|minor|遗留|NFC 开麦分支无测试|t0138|
|t0127_test_f0007|minor|遗留|BOOT 急停后停止播报无断言|t0138|

### Round 4 (2026-12-09T17:15:23+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0127_code_f0016|important|已修|先写入 `microphoneForeground` 再 `startForeground`，失败回滚旧值，确保同一调用实际应用 \`specialUse|microphone\` 类型；新增 SDK 34 真实类型断言用例|
|t0127_code_f0017|minor|遗留|待命态失败文案在非待命前台路径不中性|t0138|
|t0127_code_f0018|minor|遗留|非待命前台开麦通知标题仍为画面共享语义|t0138|
|t0127_test_f0008|minor|遗留|`p`/`a` 下发三个真实调用点无测试|t0138|
|t0127_test_f0009|minor|遗留|强制模式板载唤醒抑制与断链复位无断言|t0138|
|t0127_test_f0010|important|已修|非待命前台真实服务用例断言 setMicrophoneForeground(true) 成功，旧 sharing 门禁必红|StandaloneStandbyUiTest|
|t0127_test_f0011|important|已修|新增 API 34 `ShadowService.getForegroundServiceType()` 断言，真实检查采集期类型为 specialUse 加 microphone；旧顺序必红|MicrophoneForegroundServiceTypeTest|

### Round 5 (2026-12-09T17:35:13+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0127_code_f0019|minor|已修|t0138 修正 f0017/f0018 描述对调，并补 f0017 采集结束退出前台/移除通知、测试 f0008/f0009 条目|docs/tasks/t0138_dual_peripheral_route_copy_and_protocol_cleanup/task.md|
|t0127_test_f0012|minor|已修|t0138 已显式登记 `t0127_test_f0008` 与 `f0009`，遗留承接完整|docs/tasks/t0138_dual_peripheral_route_copy_and_protocol_cleanup/task.md|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：AC-0001~0003 满足；AC-0004 经用户豁免，按固件 host 单测/构建与 App 离线用例替代验证打勾，实物双形态留证待后续硬件可用时补测
- 测试：`pytest tests/unit -q` 417 passed；Gradle 全量门禁 BUILD SUCCESSFUL；模板 contract 408 passed/1 skipped；`./src/firmware/build.sh` 成功（Round 1 复验）
- 黑盒：魅族 20 安装启动正常、无启动期录音权限弹窗；无第二形态硬件与串口，未烧录新固件
- review：Round 1 code FAIL（4 important）、test FAIL；Round 2 code FAIL、test PASS；Round 3 code FAIL、test FAIL；Round 4 code FAIL、test PASS；Round 5 双轴 PASS，阻断 0；剩余 minor（通知收尾、失败文案、路由重复、调用点/固件分支覆盖）统一转 `t0138`
- blocked: 2026-12-09T14:45:00+08:00 | AC-0004 需给在线板接串口、按 `backup` + `verify-backup` 后烧录新固件，并分别实测「带 INMP441」与「拔麦纯裸板」两种形态；当前无串口设备与第二种硬件，实现与离线/固件构建门禁均已通过。
- 2026-12-09T15:15:00+08:00 | 用户决定豁免 AC-0004 实物验收，不再等待硬件。替代验证：固件 `mic_probe`/`BOOT`/`status.mic` host 单测、`./src/firmware/build.sh` 构建成功、App 手机麦/路由/懒权限/体检 JVM/Robolectric 用例、魅族 20 安装新 APK 启动无崩溃且旧固件按 UNKNOWN 回落板载麦。AC-0004 按豁免打勾，遗留双形态实物留证转后续硬件可用时补测。
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 固件与 App 双形态实现完成，AC-0001~0003 已由 host 单测/JVM 单测/构建门禁验证。
- 遗留：AC-0004 双实物形态与烧录新固件后的真机复验；无串口与无麦/带麦两种实物时无法离线替代。

### 长期文档闭环

- specs_index: `docs/specs/standalone_voice_assistant.md` front matter `tasks` 已登记 `t0127`。
- spike/finding: 无新增正式 spike；双形态事实已写入 blueprint 架构与测试章节。
