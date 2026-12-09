# Task review t0127（reviewer_focus: 测试）

- task：`t0127_dual_peripheral_mic_and_micless`
- spec：`docs/tasks/t0127_dual_peripheral_mic_and_micless/task.md`
- diff_anchor：`98be847b5e0281ecf946608d8421119ac59fd546`
- target：`git diff 98be847b5e0281ecf946608d8421119ac59fd546`
- round：1
- reviewed_at：2026-12-09T15:30:00+08:00

reviewed_scope: adbb45928fde0472

## Findings

### t0127_test_f0001 - VAD 预卷断言恒真，预卷裁剪路径无有效覆盖

- 严重度：important
- 锚点：测试可信（恒真断言 / 弱化断言）；AC-0002 手机麦短时采集与 VAD 断句链路。失败场景：`leadingSilenceSamples` 返回恒 0、`trimLeadingSilence` 被删掉或前后缀裁错时，套件仍全绿，首字丢失或整段静音送入离线 ASR 无法被测试发现。
- 位置：`src/app/src/test/java/com/aiou/agent/voice/PhoneMicCaptureTest.kt:59`（测试 `vad starts on speech, ends on silence and keeps pre-roll`）
- 问题：断言为 `assertTrue(vad.leadingSilenceSamples(16_000) >= 0)`。实现 `src/app/src/main/java/com/aiou/agent/voice/phone_mic_capture.kt:89-93` 中 `keepFromMs = (speechStartedAtMs - preRollMs).coerceAtLeast(startedAtMs)`，返回值为 `(keepFromMs - startedAtMs) * sampleRate / 1000`，对任意输入恒非负，该断言不可能失败。该用例 speech 起点 200ms、默认 preRoll 200ms，实际返回 0；`capture returns pcm...`（同文件 76-105 行）speech 起点 60ms 同样返回 0。即 `leadingSilenceSamples` 的非零裁剪与 `trimLeadingSilence`（`phone_mic_capture.kt:228-233`）从未被任何用例执行，测试名宣称的 "keeps pre-roll" 没有证据。
- 建议：构造 speech 晚于 preRoll 的场景（如 reset(0)、静音到 `initialWaitMs` 前 1000ms 才起音），断言 `leadingSilenceSamples(16_000)` 精确等于 `(1000 - 200) * 16`，并在采集用例中断言返回 PCM 长度与首字节（字节级）按该值裁剪。

### t0127_test_f0002 - `mic` 只验 `status` 回复，主动状态通知无断言

- 严重度：minor
- 锚点：AC-0001（`status` 及主动状态通知都要上报 `mic`）。
- 位置：`tests/unit/hid_session/session_cases.cpp:1377-1434`（`mic_probe_reports_present_absent_and_suspends_wake`）
- 问题：用例只通过 `runGattCommand(status)` 校验 `"mic":"absent"` / `"mic":"ready"`，从未检查 `ble_sdk::status_notifications`。生产逻辑 `src/firmware/hid_bridge/hid_bridge.ino:959-968` 把 `currentMic` 变化纳入 `statusChanged` 并更新 `lastNotifiedMic`，该路径（漏更新导致每秒重复推送、或推送 JSON 漏 `mic` 字段）没有测试锁定。
- 建议：在 absent→ready 翻转后追加 `loop()`，断言最新一条 `status_notifications` 含 `"mic":"ready"`；状态稳定后再跑若干次 `loop()` 断言不产生新的 mic 变更推送。

### t0127_test_f0003 - 板载任务运行标记（`s` / `i`）的 App 发送路径无测试

- 严重度：minor
- 锚点：AC-0001 / AC-0002 的外设短按急停判定依赖端侧任务运行态。
- 位置：`src/app/src/main/java/com/aiou/agent/voice/standalone_voice_runtime.kt:117-128`（`notifyTaskRunning`）、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1324,1411`
- 问题：固件用例手工写 `ble_sdk::control_value = "s"`（`tests/unit/hid_session/session_cases.cpp:1493`）验证急停分支；App 侧只有 `tests/unit/test_ble_gatt_uuid_contract.py` 校验 `'s'` / `'i'` 常量与固件源码一致，`notifyTaskRunning` 的写入从未被任何用例执行。若任务开始时漏发 `s`，任务中短按 BOOT 会走开麦请求而不是急停，现有全部用例仍然通过。
- 建议：在 `StandaloneRuntimeWiringTest` 用 `RecordingTransport` 驱动一次任务执行与结束（或 `hardStop`），断言写入了 `CMD_TASK_START` / `CMD_TASK_IDLE` 对应字节。

### t0127_test_f0004 - 录音权限被拒分支与“启动/待命不弹窗”无自动化断言

- 严重度：minor
- 锚点：AC-0003（仅实际触发手机麦且未授权时懒申请；被拒时给出可诊断引导且不阻塞打字与外设）。
- 位置：`src/app/src/test/java/com/aiou/agent/voice/VoiceDialogCoordinatorTest.kt:1014`（`phone mic permission is requested lazily and denied permission never blocks manual failure feedback`）、`src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:308-315`
- 问题：用例名写 "denied"，但 `FakePhonePermission.request()` 恒返回 true，实际只覆盖“未授权 → 发起请求”；`request()` 返回 false 的“未授予麦克风录音权限…打字与外设点按不受影响”分支（`voice_dialog_coordinator.kt:311-313`）无测试，也没有断言被拒后外设点按/打字路径不阻塞。启动期、无障碍待命期不弹录音权限只有清单声明断言（`src/app/src/test/java/com/aiou/agent/agent/StandaloneRuntimeWiringTest.kt:229`）与真机观察，`MainActivity` 的 requester 未被断言为 0 次。
- 建议：增加 `request()` 返回 false 的用例，断言引导文案、`openManualVoiceListen()` 返回 false 且 `phoneMic.calls == 0`；再在 Robolectric 启动 `MainActivity` 的用例里注入计数 requester，断言待命期与带麦连接态调用次数为 0。

### t0127_test_f0005 - 手机麦 PCM 载荷只断言长度，字节序与样本对应关系未验证

- 严重度：minor
- 锚点：AC-0002（16kHz PCM 直接送入内置离线语音识别）。
- 位置：`src/app/src/test/java/com/aiou/agent/voice/PhoneMicCaptureTest.kt:90`、`src/app/src/main/java/com/aiou/agent/voice/phone_mic_capture.kt:235-241`
- 问题：唯一载荷断言是 `assertTrue(result.pcm16le.size >= 3_200)`。`appendPcm` 的 16-bit 小端打包（低字节在前）、符号与帧对齐没有断言；把字节序写反或写入高位在前，ASR 必然识别失败，但套件仍全绿。`VoiceDialogCoordinatorTest` 的 `FakePhoneMic` 也只返回任意字节，`transcribePcm` 不校验输入。
- 建议：用可预期输入（如交替 `1000` / `-1000`）断言返回 PCM 前几字节精确为 `E8 03 18 FC …`，并断言长度等于有效样本数 × 2。

## 结论

- 前轮 finding 复核（Round N≥2 才写）：不适用（Round 1）。
- 改测方向复核：无。既有测试改动只有三类：`PointerExecutor` 新增必填参数 `systemBleHidReadyProvider` 后逐处注入 `{ true }`、probe fixture 补 `audio.h` / `mic_probe.h` 头文件与场景登记、测试用状态 JSON 增补 `mic` 字段；断言预期未改，也无就地改期望迁就实现。既有 fail-closed 用例 `src/app/src/test/java/com/aiou/agent/bridge/BleHogpReadinessAndReconnectTest.kt:388`（`systemBleHidReadyProvider = { mounted }`）原样保留，未被 `{ true }` 覆盖。
- 本轮新发现：5 条（1 important + 4 minor）。
- 未进表的提示：
    - `BOOT`（GPIO0）8 秒长按解绑没有端到端用例：短按 GPIO0 读 OR（会话用例）与 PTT 8 秒状态机（`pairing_voice_service_button_unpair_respects_speech_and_resets_after_abort`）分别有覆盖，组合路径缺一条。
    - 设置页外设分组文案「· 无麦」/「无外接麦 · 手机麦」（`AgentSettingsActivity.kt` 渲染）无断言，已有测试只覆盖主页徽章与唤醒词子页。
    - `PhoneMicCaptureTest` 急停用例（同文件 128-141 行）只断言 `released`，未断言 `stop()`（其余用例有断言）。
    - 供 code reviewer 参考的实现风险（合成信号用例天然暴露不了）：`MicSignalMonitor` 以峰峰值 ≥24 LSB 判有麦，安静房间真实 INMP441 底噪可能低于该阈值被判 `absent`；录音过程中静音 100ms 即触发 absent 分支 `stream.abort()`。这两点会直接影响 AC-0001/0002 的真机表现，建议并入 code 轴复核。
    - 复验证据：`pytest tests/unit/test_firmware_audio.py tests/unit/test_firmware_pairing_window.py tests/unit/test_hid_session_firmware.py tests/unit/test_firmware_ble_touch.py tests/unit/test_ble_gatt_uuid_contract.py` 136 passed；`pytest tests/unit` 全量 415 passed；Gradle 选中 `voice.*`、`ReadinessCheckupTest`、`BleHogpReadinessAndReconnectTest`、`HidProtocolTest`、`LocalAgentConfigTest` 共 82 tests 全绿，其余改动测试类（`StandaloneRuntimeWiringTest`、`executor.*`、`CompactScreenshotTest`、`SuperappObserverTest`）BUILD SUCCESSFUL；固件产物 `src/firmware/hid_bridge/build/unified/hid_bridge.ino.elf` 时间 15:11 晚于源码 14:49，且含 `"mic":"`、`{"event":"button_stop"}`、`{"event":"button_mic"}` 字面量，确认构建包含本次改动。
- 总体判断：实现与 AC-0001~0003 的测试整体可信、可复现，但存在 1 条 important（恒真断言使预卷裁剪无有效覆盖），按规则阻断 PASS。
- 系统性 follow-up：无（5 条均为本 task 测试文件内可直接补齐，不涉及跨 task 测试基础设施）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`tests/unit/test_firmware_audio.py` 的 5 个 mic scenario 与 `tests/unit/hid_session_firmware.py` 的 `mic_probe_reports_present_absent_and_suspends_wake` / `button_short_press_*` 场景实跑通过，断言 `status.mic`、absent 时 `detect_calls` 不增长、热恢复、短按三态与 `mouse_buttons` 释放。
- AC-0002：TICK-VALID，re_verified。`VoiceDialogCoordinatorTest` 覆盖 AUTO/PERIPHERAL/PHONE 路由与 BOOT 事件、`PhoneMicCaptureTest` 覆盖 VAD 断句/超时/异常/急停的 stop+release，选中 82 个 JVM 用例实跑全绿。
- AC-0003：TICK-VALID，re_verified。`HidProtocolTest`、`BleHogpReadinessAndReconnectTest`、`ReadinessCheckupTest`（Robolectric 徽章/设置页/收音源持久化）实跑通过；清单 `RECORD_AUDIO` 断言与 `PointerExecutor` 必填 provider 的 fail-closed 既有用例（`systemBleHidReadyProvider = { mounted }`）成立。
- AC-0004：TICK-VALID，trust_prior。用户明确豁免实物双形态验收（`docs/tasks/t0127_dual_peripheral_mic_and_micless/progress.md` 2026-12-09T15:15 记录），依赖证据为固件 host 单测、`build.sh` 产物（elf 含本次新增字面量）、App 离线用例与魅族 20 启动无崩溃/旧固件按 UNKNOWN 回落板载麦的真机记录。

coverage = 3/4

verdict: FAIL

## Round 2 (2026-12-09T16:23:47+08:00)

reviewed_scope: 5869c1ffa5f6e5b6

### Findings

#### t0127_test_f0006 - NFC 唤醒触发按需手机麦的分支无测试

- 严重度：minor
- 锚点：AC-0002（NFC 收音触发时按需短时开启手机麦）。失败场景：`MainActivity` 把 NFC 唤醒后开麦的条件写错或整段删掉（例如连接态判断反了、`triggerDetachedVoiceCapture()` 未调用），全部现有用例仍绿；用户碰 NFC 标签后只能进待命、永不开麦。
- 位置：`src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt:352-356`（`triggerDetachedVoiceCapture`）
- 问题：现有 NFC 相关用例只覆盖「无外设时 NFC 唤醒进入待命且 `onDemandCaptures == 0`」（`src/app/src/test/java/com/aiou/agent/ui/StandaloneStandbyUiTest.kt:147`）与 `WakeIntentRouter` 的 trigger 归类（`src/app/src/test/java/com/aiou/agent/service/WakeIntentRouterTest.kt:19`），没有一条让 `peripheralState.connected == true`（或强制手机麦）再走 NFC Intent，断言 `triggerManualVoiceListen` 被调用、`onDemandCaptures` 增加。`WakeAutoStandbyTest.kt:141` 的 `wakeIntents()` 也只断言待命，不涉及开麦。
- 建议：在 `StandaloneStandbyUiTest` 里先 `installTestPeripheral` 一个连接态快照，再用 NFC Intent 启动 `MainActivity`，用计数 seam 断言触发一次手机麦采集；另加强制手机麦但未连接外设的同类用例。

#### t0127_test_f0007 - BOOT 急停只断言任务中止，未断言播报中止

- 严重度：minor
- 锚点：AC-0002（收到板载短按急停事件时立即中止当前任务与播报）。失败场景：`BUTTON_STOP` 分支保留 `onHardStop()` 却漏掉 `speech.cancel()`（例如后续重构把 `cancelAll()` 换成就地释放 HID），任务被取消但 TTS 继续播报，用例仍绿。
- 位置：`src/app/src/test/java/com/aiou/agent/voice/VoiceDialogCoordinatorTest.kt:1055`（`board button mic request starts phone capture and board stop event hard stops immediately`）；实现在 `src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:267-270`、`424`
- 问题：该用例只断言 `hardStops == 1` 与 `state == IDLE`，没有对 `FakeTts.stoppedCount`（同文件 44、53 行已提供计数器）做断言；`VoiceDialogCoordinatorTest` 全文没有任何 `stoppedCount` 断言，说明「急停同时停播」这一 AC 子句目前无证据。
- 建议：在该用例先用 `onGoalFinished(..., STATUS_ASK_USER)` 或现有 `FakeTts.speak` 制造在途播报，触发 `BUTTON_STOP` 后断言 `tts.stoppedCount == 1`（或对 `SpeechCoordinator.cancel()` 的可观察效果断言）。

### 结论

- 前轮 finding 复核：
    - f0001（important）已消除。`src/app/src/test/java/com/aiou/agent/voice/PhoneMicCaptureTest.kt:110` 新增 `capture trims speech-deferred leading silence precisely and keeps little-endian samples`：100 帧静音后起音，断言 `leadingSilenceSamples(16_000) == 12_960`、返回 PCM 长度 `12_480`、整段字节与期望逐字节相等，并单独断言 `E8 03 18 FC`；同文件首个用例对 `preRollMs = 0` 断言 `3_200`，非零裁剪路径已被真实执行，不再是恒真断言。
    - f0002（minor）已消除。`tests/unit/hid_session/session_cases.cpp:1427-1437` 在 absent→ready 翻转后断言 `lastNotifiedMic == "ready"`、最新 `status_notifications` 含 `"mic":"ready"`、稳定期不重复推送、1s 周期通知仍携带 `mic`。
    - f0003（minor）已消除原范围。`src/app/src/test/java/com/aiou/agent/agent/StandaloneRuntimeWiringTest.kt:664` 执行 `notifyTaskRunning(true/false)` 并断言下发 `CMD_TASK_START`/`CMD_TASK_IDLE`；残余：host 侧调用点（`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1359`、`1446`）仍无测试，若调用被删该用例不会失败，属轻微，不阻断。
    - f0004（minor）修不彻底。拒绝分支已补：`VoiceDialogCoordinatorTest.kt:1225` 令 `request()` 返回 false，断言 `openManualVoiceListen()` 返回 false、`phoneMic.calls` 不增、状态含「未授予麦克风录音权限…打字与外设点按不受影响」；启动/待命 0 次请求由 `StandaloneStandbyUiTest.kt:498` 覆盖。残余：「打字与外设点按不受影响」仍只有文案断言，没有真实外设点按/打字路径的行为断言，属轻微。
    - f0005（minor）已消除。`PhoneMicCaptureTest.kt:135` 起对整段 PCM 逐字节比对并锁定小端 `E8 03`/`18 FC`，字节序与样本对应关系已被锁死。
- 改测方向复核：唯一改既有测试预期处为 `tests/unit/hid_session/session_cases.cpp:1091-1096`（`pairing_button_long_press_unpairs_and_reopens_window`）：在途手势下 5s 短按由 `CHECK(mouse_buttons == MOUSE_LEFT)` 改为 `ENABLE_VOICE` 下 `checkReleased()`。这是新 AC-0001「短按在手势运行态立即释放全部 HID」直接要求的预期变更，不是迁就实现；非语音构建保留原断言，pytest 对 `prod`/`voice_prod` 两种编译各跑一遍（138 passed），长按 8s 解绑断言仍在。除此之外的既有测试改动均为 `PointerExecutor` 新增必填参数后逐处注入 `{ true }`、status 夹具补 `mic` 字段，未改断言预期，`BleHogpReadinessAndReconnectTest` 的 fail-closed 用例（`systemBleHidReadyProvider = { mounted }`）原样保留。
- 本轮新发现：2 条 minor。
- 未进表的提示：
    - AC-0002「带麦外设全程不申请手机 `RECORD_AUDIO`」只断言了不占用（`phoneMic.calls == 0`），未断言 `FakePhonePermission.requested == 0`；`VoiceDialogCoordinatorTest.kt:961` 的 `permission` 变量可直接补一行断言。
    - `StandaloneStandbyUiTest` 以 `@Config(sdk = [32])` 运行，`setMicrophoneForeground` 在 API 34 分支才调用带类型的 `startForeground`，当前只验证了 `foregroundServiceType()` 纯函数与内部布尔字段，API 34 实际调用链未被执行；可加一个 `sdk = [34]` 的 Robolectric 变体。
    - 本 PASS 仅代表测试轴；`review-status` 显示 code 轴仍停在 Round 1（AC-0001~0003 TICK-VOID），合并前仍需 code 轴完整复审。
    - 复验证据：`pytest tests/unit/test_firmware_audio.py tests/unit/test_firmware_pairing_window.py tests/unit/test_hid_session_firmware.py tests/unit/test_firmware_ble_touch.py tests/unit/test_ble_gatt_uuid_contract.py -q` 138 passed；Gradle 选中 `PhoneMicCaptureTest`(8)、`VoiceDialogCoordinatorTest`(21)、`StandaloneRuntimeWiringTest`(15)、`ReadinessCheckupTest`(16)、`BleHogpReadinessAndReconnectTest`(9)、`HidProtocolTest`(8)、`StandaloneStandbyUiTest`(10) 共 87 tests 全绿，测试结果文件时间戳为本轮运行。
- 总体判断：前轮 1 条 important 与新补覆盖均已核实，四条 AC 打勾有真实测试支撑，仅剩 2 条 minor 覆盖缺口，不阻断。
- 系统性 follow-up：无新增；`t0138` 已承接路由/文案重复收敛，与本轮 minor 无关。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`pytest` 三份固件用例（`prod`/`voice_prod` 双构建）实跑通过：`mic` 探测 ready/absent/unknown/hot-recovery、`status` 与主动通知均含 `mic`、absent 时 `detect_calls` 不增、GPIO0/GPIO7 短按三态与 8s 解除绑定、急停释放全部 HID。
- AC-0002：TICK-VALID，re_verified。`VoiceDialogCoordinatorTest` 21 例与 `PhoneMicCaptureTest` 8 例实跑通过：AUTO/PERIPHERAL/PHONE 三档路由、BOOT 短按开麦与急停、VAD 静音断句/首句超时/异常/急停必 release、预卷精确裁剪与小端 PCM、ask_user 尾音后续听；NFC 触发分支缺口见 f0006。
- AC-0003：TICK-VALID，re_verified。`ReadinessCheckupTest` 16 例、`StandaloneStandbyUiTest` 10 例、`BleHogpReadinessAndReconnectTest` 9 例、`HidProtocolTest` 8 例实跑通过：懒权限被拒与恢复、启动/待命 0 次请求、徽章/设置页/唤醒词页/体检按带麦与无麦区分、`PointerExecutor` 必填 provider 的 fail-closed、事件与状态 JSON 分流。
- AC-0004：TICK-VALID，trust_prior。无实物双形态实测，依赖 `progress.md` 2026-12-09T15:15 记录的用户豁免与本轮复验的固件 host 单测/构建成功、魅族 20 安装启动记录；`[deploy]` 项本身仍未实测。

coverage = 3/4

verdict: PASS

## Round 3 (2026-12-09T16:56:53+08:00)

reviewed_scope: 51b663e5b75f5ff5

本轮重点：新增 `'p'`（强制手机麦）/ `'a'`（自动跟随）协议与强制手机麦短按用例、前台服务切换失败映射、手机麦会话代际测试的可判别性；四条 AC 打勾与 AC-0004 豁免复核；重算 reviewed_scope。

### Findings

#### t0127_test_f0010 - 主页/胶囊 `🎙️` 开麦只有假采集用例，真实前台服务门禁使该 AC 路径必然失败

- 严重度：important
- 锚点：AC-0002（点击主页/悬浮胶囊 `🎙️` 时按需短时开启手机麦克风采集）。失败场景：全新安装或关闭「自动待命」时 `AiOuAccessibilityService.state.value.sharing == false`，应用在前台点击主页 `🎙️`（无外设或已连无麦板、已授予录音权限），真实采集在 `onCaptureActive(true)` 处被 `if (active && !status.value.sharing) return false` 拒绝，用户得到「待命录音前台服务不可用…」失败提示，手机麦从未启动。
- 位置：实现 `src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:293-307`（`:295` `sharing` 门禁）、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:146-152`（`?: false`）；测试侧 `src/app/src/test/java/com/aiou/agent/voice/VoiceDialogCoordinatorTest.kt:944-1012`（`FakePhoneMic` 只计调用次数）、`src/app/src/test/java/com/aiou/agent/voice/PhoneMicCaptureTest.kt:86-107`（未注入 `onCaptureActive` 时默认返回 true）、`src/app/src/test/java/com/aiou/agent/ui/StandaloneStandbyUiTest.kt:443-470`（先 `startStandaloneStandby()` 再断言切换成功）。
- 问题：AC-0002 明列的手动开麦路径没有任何用例穿过真实接线。`VoiceDialogCoordinatorTest` 用 `FakePhoneMic` 证明 coordinator 调用了 `capture()`，`PhoneMicCaptureTest` 用注入钩子证明采集循环正确，`StandaloneStandbyUiTest` 只在 `sharing=true` 之后验证 `setMicrophoneForeground`；三者叠加仍缺失「服务已连接、未待命、应用前台、真实 `onCaptureActive` 接线」这一默认状态。`AutoRecoveryPreferences.isAutoStandbyPreferred` 默认 false（`src/app/src/main/java/com/aiou/agent/service/seamless_recovery.kt:27-34`），`onServiceConnected` 未待命时写 `SharingState(connected = true)`（`AiOuAccessibilityService.kt:83-89`），故该状态是首启常态，不是边角。结果是 AC-0002 打勾成立但对应行为失败，属 mock 绕过真实门禁造成的假绿。
- 建议：补一条 Robolectric 集成用例——`connectService()` 后不进入待命，授权 `RECORD_AUDIO`，用 `AudioRecordPhoneMicCapture(onCaptureActive = { AiOuAccessibilityService.instance!!.setMicrophoneForeground(it) })` 或等同真实接线驱动 `openManualVoiceListen()`，断言返回 true、`phoneMic.calls == 1` 且失败文案不含「前台服务不可用」；同时补 `setMicrophoneForeground(true)` 在 `sharing=false` 时（应用前台）应返回 true 的断言。

#### t0127_test_f0008 - App 侧 `p`/`a` 下发调用点无测试，强制手机麦只在单测接缝内闭环

- 严重度：minor
- 锚点：AC-0002（强制手机麦）；失败场景：连接建立、重连或设置切换时漏调 `syncVoiceSourceMode`（或传错模式），带麦板收不到 `p`，用户强制手机麦后短按 `BOOT` 仍启动板载收音并走 BLE 音频流，全部现有用例仍绿。
- 位置：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1792`（连接）、`:1738`（重连）、`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1636`（设置切换）；已覆盖部分为 `src/app/src/test/java/com/aiou/agent/agent/StandaloneRuntimeWiringTest.kt:695`（仅 runtime 方法→字节映射）。
- 问题：`StandaloneRuntimeWiringTest.kt:695` 直接调 `runtime.syncVoiceSourceMode(PHONE/AUTO)` 断言写入 `CMD_PHONE_MIC_FORCED`/`CMD_PHONE_MIC_AUTO`，但三个真实调用点无一被驱动：`AgentSettingsActivity` 用例只断言配置落盘（`ReadinessCheckupTest.kt:648` 起），连接/重连用例不检查控制字节。固件侧 `'p'` 行为由 `tests/unit/hid_session/session_cases.cpp:1661` 单独锁定，因此协议两半各自有测试，拼接处没有任何用例。
- 建议：在 `StandaloneRuntimeWiringTest` 的 `onConnected`/重连用例注入记录型 `writeVoiceControl`，预置 `voiceSourceMode = PHONE` 后断言收到 `p`；设置页用例点选「强制手机麦」后断言同一字节被下发。

#### t0127_test_f0009 - 强制手机麦的板载唤醒抑制与断链复位分支无测试

- 严重度：minor
- 锚点：AC-0002（强制手机麦时不走板载唤醒/板载收音）；失败场景：删掉 `processFrame` 中的 `!phoneMicForced_` 守卫，强制手机麦期间板载唤醒词仍触发 `stream.trigger` 并向手机推 BLE 音频，App 同时开手机麦，形成两路音频竞争，现有固件用例仍全绿。
- 位置：`src/firmware/hid_bridge/voice_service.h:361`（唤醒抑制）、`src/firmware/hid_bridge/hid_bridge.ino:917`（断链复位 `setPhoneMicForced(false)`）；现有强制模式用例 `tests/unit/hid_session/session_cases.cpp:1661` 只覆盖短按只发 `button_mic` 不录音与 `'a'` 恢复、`'p'` 中止在途板载采集。
- 问题：`'p'` 引入的三条分支中，短按路由和中止在途采集已断言，唤醒抑制与断链复位无任何断言（`grep` 全仓仅 `session_cases.cpp:1691`/`:1721` 读写 `phoneMicForced`）。这两条恰是「强制手机麦时不与板载音频并存」和「断链后不残留强制态」的兜底，回归不会被发现。
- 建议：在 `button_short_press_forced_phone_mic_routes_to_phone_even_with_board_mic` 后追加：强制模式下灌入唤醒词特征帧，断言 `wake_stub::detect_calls` 不增长且 `vs.stream.recording()` 保持 false；再模拟断链（`disconnect`）后断言 `voice.phoneMicForced()` 为 false。

### 结论

- 前轮 finding 复核：
    - f0001（important）已消除，维持。`PhoneMicCaptureTest.kt:110` 的精确裁剪与小端字节用例本轮实跑通过（该文件 9 例全绿），`leadingSilenceSamples(16_000) == 12_960` 与整段 PCM 逐字节比对仍是真实判别。
    - f0002（minor）已消除，维持。`session_cases.cpp:1427-1437` 的主动通知、稳定期不重复推送与 1s 周期仍带 `mic` 断言本轮随 139 passed 执行。
    - f0003（minor）原范围已消除，残余仍在：`StandaloneRuntimeWiringTest.kt:664` 锁定 `s`/`i` 字节，但 host 调用点 `standalone_agent_host.kt:1364`/`:1451` 仍无用例，删掉调用不会失败，属轻微。
    - f0004（minor）拒绝分支与启动/待命 0 次请求已补（`VoiceDialogCoordinatorTest.kt:1285`、`StandaloneStandbyUiTest.kt:498`），「打字与外设点按不受影响」仍只有文案断言，残余轻微。
    - f0005（minor）已消除，维持整段字节与小端断言。
    - f0006（minor）仍存在。`MainActivity.kt:352-356` 的 NFC→`triggerDetachedVoiceCapture` 分支仍无用例；`WakeAutoStandbyTest.kt:143` 只断言待命，`WakeIntentRouterTest.kt:19` 只断言归类。
    - f0007（minor）仍存在。`VoiceDialogCoordinatorTest.kt:1055` 的 `BUTTON_STOP` 用例仍只断言 `hardStops == 1` 与 `state == IDLE`，全文件无 `tts.stoppedCount` 断言，AC-0002「急停同时中止播报」仍只能由 `cancelAll()` 的其它用例间接推断。
    - f0006 / f0007 尚未进入 `progress.md` 处置表（`task.py review-status` 报 `missing_disposition`），需实施侧补录。
- 改测方向复核：无新增改测。本轮唯一改既有测试预期的位置仍是 `tests/unit/hid_session/session_cases.cpp:1088-1096`（长按解绑用例在手势态改为 `checkReleased()`），属 Round 1 已归因的 AC-0001 预期变更，非迁就实现；其余既有测试改动均为 `PointerExecutor` 必填参数注入与 status 夹具补 `mic` 字段，断言未改。
- 新增测试可判别性复核（本轮必查）：
    - `Capture fails explicitly ... microphone foreground switch fails`（`PhoneMicCaptureTest.kt:206`）本身可判别：`onCaptureActive(true)` 返回 false 时断言失败文案含「前台服务不可用」、`input.started == false`、`input.released == true`，删掉 `foregroundReady` 分支或吞掉异常都会红；但它把 false 当作异常注入，掩盖了该返回在默认「前台未待命」状态即为常态的问题（见 f0010）。
    - 会话代际（`VoiceDialogCoordinatorTest.kt:1225`）可判别：旧会话在新会话启动后才返回，修复前会追加 `onFollowUpListeningChanged(false)` 使 `listeningEvents.last()` 为 false，当前断言为 true；若把守卫改成无条件通知该用例必红。
    - 强制手机麦（`session_cases.cpp:1661`）可判别：`'p'` 后短按断言只发 `button_mic`、不发 `button_stop`、不进入 `recording`；`'a'` 后短按断言进入 `recording`；`'p'` 切换中断言在途板载采集被中止。三条都走 `voice_control_write` 真实写入路径。
    - `'p'`/`'a'` 契约（`tests/unit/test_ble_gatt_uuid_contract.py:50-58`）把固件字节字面量与 Kotlin 常量锁在一起，属合法契约锁，非行为替代。
- 本轮新发现：3 条（1 important + 2 minor）。
- 未进表的提示：
    - `src/firmware/hid_bridge/README.md` 未记录新增 `'p'`/`'a'` 控制字节（Round 1 只补了 `mic`/`s`/`i`/事件），协议文档与固件已不同步。
    - `StandaloneStandbyUiTest` 仍以 `@Config(sdk = [32])` 运行，`setMicrophoneForeground` 的 API 34 带类型 `startForeground` 分支与 `setMicrophoneForeground` 异常返回 false 的路径均未执行；目标机魅族 20 为 API 33，风险有限。
    - `RecordPermissionActivity.onRequestPermissionsResult` → `onRecordPermissionResult` 的回调接线未测试（`StandaloneStandbyUiTest.kt:483` 只验证拉起 Activity 与拒绝通知）。
    - AC-0002「带麦外设全程不申请手机 `RECORD_AUDIO`」在带麦手动开麦路径仍只断言 `phoneMic.calls == 0`，未断言 `FakePhonePermission.requested == 0`（启动/待命路径已由 `StandaloneStandbyUiTest.kt:498` 覆盖）。
    - 复验证据（本轮实跑）：`pytest tests/unit/test_firmware_audio.py tests/unit/test_firmware_pairing_window.py tests/unit/test_hid_session_firmware.py tests/unit/test_firmware_ble_touch.py tests/unit/test_ble_gatt_uuid_contract.py -q` 139 passed；Gradle 选中 `com.aiou.agent.voice.*`、`StandaloneRuntimeWiringTest`(16)、`ReadinessCheckupTest`(16)、`BleHogpReadinessAndReconnectTest`(9)、`HidProtocolTest`(8)、`StandaloneStandbyUiTest`(10)、`LocalAgentConfigTest`(3) 共 115 tests 全绿（`PhoneMicCaptureTest` 9、`VoiceDialogCoordinatorTest` 22）；固件产物 `src/firmware/hid_bridge/build/unified/hid_bridge.ino.elf` 时间 16:40:48 晚于 `voice_service.h` 16:34:23，含 `"event":"button_mic"` 字面量。
    - 本报告只代表测试轴；code 轴 Round 3 亦为 FAIL（`t0127_code_f0013`，与本轮 f0010 同根因：前台未待命时手机麦被前台服务门禁拒绝）。修复后 code/test 两轴都需重新走完整轮次审阅。
    - 本报告绑定 `reviewed_scope: 51b663e5b75f5ff5`。审阅过程中（16:58 起）实施侧已开始修复 f0013，`src/app/src/main/java/com/aiou/agent/voice/phone_mic_capture.kt`、`src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt`、`PhoneMicCaptureTest.kt`、`StandaloneStandbyUiTest.kt` 均在该时间点后被改动，`task.py review-status` 当前已判 `review_scope=stale`；本轮结论只对上述指纹对应状态成立，修复完成后须走下一轮完整评审。
- 总体判断：新增 `p`/`a`、前台服务失败映射、会话代际用例均可判别且实跑通过，但 AC-0002 明列的主页/胶囊 `🎙️` 开麦路径只有假采集用例，真实默认状态下被前台服务门禁拒绝，打勾不成立（f0010），按阻断性判定 FAIL。
- 系统性 follow-up：无新增；既有路由/文案重复收敛仍由 `t0138` 承接。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。本轮复跑 139 passed：`mic` 探测 ready/absent/unknown/hot-recovery、`status` 与主动通知含 `mic`、absent 时 `detect_calls` 不增、GPIO0 与 GPIO7 短按三态（含强制手机麦路由）与 8s 解绑、急停释放全部 HID 均由 `session_cases.cpp` 与 `pairing_window_probe.cpp` 实跑断言。
- AC-0002：TICK-VOID，re_verified。三档路由、`'p'`/`'a'` 下发字节、固件强制手机麦短按与中止在途采集、BOOT 开麦/急停、VAD 断句/超时/异常/急停必 release、会话代际等用例实跑通过，但明列的「点击主页/胶囊 🎙️」路径仅有 `FakePhoneMic` 假采集覆盖；真实接线在默认「服务已连接、未待命」下被 `AiOuAccessibilityService.setMicrophoneForeground` 的 `sharing` 门禁拒绝（`AiOuAccessibilityService.kt:295`、`standalone_agent_host.kt:148`），AC 行为不成立（f0010）。
- AC-0003：TICK-VALID，re_verified。`ReadinessCheckupTest` 16 例、`StandaloneStandbyUiTest` 10 例、`BleHogpReadinessAndReconnectTest` 9 例、`HidProtocolTest` 8 例、`StandaloneRuntimeWiringTest` 16 例实跑通过：懒权限被拒/恢复与启动待命零请求、徽章/设置页/唤醒词页/体检按带麦与无麦区分、清单与前台服务类型声明、`PointerExecutor` 必填 provider 的 fail-closed、事件与状态 JSON 分流。
- AC-0004：TICK-VALID，trust_prior。实物双形态仍未实测，依赖 `progress.md` 2026-12-09T15:15 的用户明确豁免与替代证据（固件 host 单测、16:40 构建产物、魅族 20 安装启动且旧固件按 UNKNOWN 回落）；`[deploy]` 项本身仍未执行。

coverage = 2/4

verdict: FAIL

## Round 4 (2026-12-09T17:26:00+08:00)

reviewed_scope: a42cbea49155b684

本轮重点：f0010 的共享态门禁修复与新增非待命真实服务用例、f0008/f0009 复核、AC-0002 打勾复核，以及审阅期间到达的 microphone 前台服务类型修复。审阅期间（17:19-17:20）实施侧把 `microphoneForeground` 改为先赋值后 `showForeground`（失败回滚旧值），并新增 `MicrophoneForegroundServiceTypeTest`（sdk34 实测 `getForegroundServiceType`）；本报告绑定该最终状态 `a42cbea49155b684`，此前 `d4dfafb0` 快照下的类型缺失问题按已消除处理。

### Findings

本轮无未解决的 finding（0 条）。

### 结论

- 前轮 finding 复核：
    - f0001（important）已消除，维持。`PhoneMicCaptureTest.kt:110` 的精确裁剪（`12_960` 样本）与整段小端字节断言仍在，本轮该文件 9 例实跑全绿。
    - f0002（minor）已消除，维持。固件源码本轮未变，`tests/unit/hid_session/session_cases.cpp:1427` 起的主动通知、稳定期不重复推送与 1s 周期仍带 `mic` 断言，随 139 passed 复跑。
    - f0003（minor）原范围已消除，残余仍在：`StandaloneRuntimeWiringTest.kt:664` 锁定 `s`/`i` 字节，但 host 调用点 `standalone_agent_host.kt:1364`/`:1451` 仍无用例，删除调用不会失败。
    - f0004（minor）拒绝分支与启动/待命 0 次请求已覆盖（`VoiceDialogCoordinatorTest.kt:1285`、`StandaloneStandbyUiTest.kt:510`）；「打字与外设点按不受影响」仍只有文案断言，残余轻微。
    - f0005（minor）已消除，`PhoneMicCaptureTest.kt:135` 起整段 PCM 与小端 `E8 03`/`18 FC` 断言仍在。
    - f0006（minor）仍存在：`MainActivity.kt:352-356` 的 NFC→`triggerDetachedVoiceCapture` 分支仍无用例，已由 `t0138` 承接。
    - f0007（minor）仍存在：`VoiceDialogCoordinatorTest.kt:1055` 的 `BUTTON_STOP` 用例仍只断言 `hardStops == 1` 与 `state == IDLE`，全文件无 `tts.stoppedCount` 断言，已由 `t0138` 承接。
    - f0008（minor）仍存在。`StandaloneRuntimeWiringTest.kt:716-717` 仍只直接调 `runtime.syncVoiceSourceMode(PHONE/AUTO)`；连接 `standalone_agent_host.kt:1792`、重连 `:1738`、设置切换 `AgentSettingsActivity.kt:1636` 三个真实调用点均未被驱动，删掉任一调用套件仍绿。已按 `t0138` 遗留。
    - f0009（minor）仍存在。`session_cases.cpp:1661-1735` 仍只覆盖强制手机麦短按路由、`'a'` 恢复与中止在途采集；`voice_service.h:361` 的板载唤醒抑制与 `hid_bridge.ino:917` 的断链复位仍无断言。已按 `t0138` 遗留。
    - f0010（important）已消除（本轮重点）。实现 `AiOuAccessibilityService.kt:293-307` 删除 `sharing` 门禁，改以 `showForeground` 成功/失败返回；新用例 `StandaloneStandbyUiTest.kt:448-457` 在 `connectService()` 后 `sharing == false` 的真实服务对象上断言 `setMicrophoneForeground(true)` 返回 true，旧门禁下必红，本机实跑通过。残余：仍缺 `openManualVoiceListen → coordinator → AudioRecordPhoneMicCapture(onCaptureActive = service)` 端到端接线用例，`standalone_agent_host.kt:146-152` 的 `?: false` 若被删除只会退回默认 `{ true }`，属覆盖缺口而非假绿，不阻断。
    - 本轮审阅中新立的 f0011（important，与 code f0016 同根因：`showForeground` 读取旧 `microphoneForeground`）：已消除。17:19 的修复先把 `microphoneForeground = active` 写入再调用 `showForeground`，异常时回滚（`AiOuAccessibilityService.kt:293-307`）；新增 `MicrophoneForegroundServiceTypeTest.kt:19-32` 在 `@Config(sdk = [34])` 下用 `ShadowService.getForegroundServiceType()` 断言采集期实际类型为 `SPECIAL_USE or MICROPHONE`，旧顺序下必红。该用例本机实跑 1 例通过。降级方向未断言，仅在下方提示，不立 finding。
- 改测方向复核：有一处预期变更，方向成立。`PhoneMicCaptureTest.kt:220` 的 `capture fails explicitly ... foreground switch fails` 由 Round 3 的 `input.released == true` 改为 `assertFalse(input.released)`，对应 code f0014「先升级前台服务类型再 open」的实现修复，锁定的是「类型未就绪不得先占用录音资源」这一更严格契约，不是迁就既有实现；本轮其余测试改动均为新增用例（`foreground app ...`、`MicrophoneForegroundServiceTypeTest`），未弱化既有断言。
- 本轮新发现：0 条（f0011 在审阅期间由实施侧修复并由新增 sdk34 用例锁定，未形成未解决 finding）。
- 未进表的提示：
    - `progress.md` Round 4 处置表已登记 f0008/f0009/f0011 与 code f0016~f0018，但仍缺 `t0127_test_f0010` 行，`task.py review-status` 会报 `missing_disposition`，需实施侧补录。
    - `MicrophoneForegroundServiceTypeTest` 只断言升级方向；`setMicrophoneForeground(false)` 后回落为 `SPECIAL_USE` 以及失败回滚后的类型均无断言，建议补一行，避免降级相位反转再次漏检。
    - 旧 `standby microphone capture toggles the microphone foreground service type`（`StandaloneStandbyUiTest.kt:460`）仍固定 `sdk = [32]`，只调纯函数与读内部布尔；API \<34 走两参 `startForeground`（取清单类型）时没有运行时切换，名称与覆盖范围不符，建议改名或标注由 sdk34 用例承担真实断言。
    - 非待命前台开麦现在会走 `showForeground(standalone = false)`，通知标题仍是 `SharingNotification` 的「欧宝画面共享已开启」（`sharing_notification.kt:29`），与手机麦采集语义不符；`phone_mic_capture.kt:198` 的失败文案仍写「待命录音前台服务不可用」。均属用户可见文案残留，未单列 finding。
    - 「带麦外设全程不申请 `RECORD_AUDIO`」在带麦手动开麦路径仍只断言 `phoneMic.calls == 0`，未断言 `FakePhonePermission.requested == 0`（启动/待命路径已有 0 次断言）。
    - 复验证据（本轮实跑）：`pytest tests/unit/test_firmware_audio.py tests/unit/test_firmware_pairing_window.py tests/unit/test_hid_session_firmware.py tests/unit/test_firmware_ble_touch.py tests/unit/test_ble_gatt_uuid_contract.py -q` 139 passed；Gradle 选中 `PhoneMicCaptureTest`(9)、`VoiceDialogCoordinatorTest`(22)、`StandaloneStandbyUiTest`(11)、`StandaloneRuntimeWiringTest`(16)、`ReadinessCheckupTest`(16)、`BleHogpReadinessAndReconnectTest`(9)、`HidProtocolTest`(8)、`MicrophoneForegroundServiceTypeTest`(1) 共 92 tests 全绿（结果文件 17:24:14）；固件产物 `src/firmware/hid_bridge/build/unified/hid_bridge.ino.elf` 16:40:48 晚于源码 16:34:29 且含 `"mic":"` 字面量。
    - 本报告只代表测试轴；code 轴 Round 4（17:15）写在 17:19 类型修复之前，其 f0016 已由本轮修复覆盖但报告本身已过时，需在下一轮按当前 worktree 重新复审。
- 总体判断：f0010 的共享态门禁问题已修并由真实服务用例锁定，审阅中发现的 microphone 类型写入顺序问题也已在同一轮内修复并由 sdk34 实际类型用例锁定；仅剩已转 `t0138` 的 minor 与提示项，测试轴无未解决 critical/important，PASS。
- 系统性 follow-up：无新增；f0006/f0007/f0008/f0009 继续由 `t0138` 承接。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。本轮复跑 139 passed：`mic_probe` 抖动/全零/恒定 DC 判定、`status` 与主动状态通知含 `mic`、absent 时 `detect_calls` 不增、GPIO0/GPIO7 短按三态与 8s 解绑、急停释放全部 HID 均由 `session_cases.cpp` 与 `pairing_window_probe.cpp` 实跑断言。
- AC-0002：TICK-VALID，re_verified。`StandaloneStandbyUiTest.kt:448-457` 在非待命真实服务上锁定 `setMicrophoneForeground(true)` 成功（f0010）；`MicrophoneForegroundServiceTypeTest.kt:19-32` 在 sdk34 锁定采集期实际类型含 `microphone`；`VoiceDialogCoordinatorTest` 22 例与 `PhoneMicCaptureTest` 9 例覆盖 AUTO/PERIPHERAL/PHONE 路由、BOOT 开麦/急停、VAD 断句/超时/异常/急停 `stop()+release()`、预卷裁剪与小端 PCM；本轮共 92 例全绿。残余 f0008（`p`/`a` 真实调用点）与手动开麦端到端接线仍无测试，属非阻断覆盖缺口。
- AC-0003：TICK-VALID，re_verified。`ReadinessCheckupTest` 16 例、`StandaloneStandbyUiTest` 11 例、`BleHogpReadinessAndReconnectTest` 9 例、`HidProtocolTest` 8 例、`StandaloneRuntimeWiringTest` 16 例实跑通过：懒权限被拒/恢复与启动待命零请求、徽章/设置页/唤醒词页/体检按带麦与无麦区分、清单 `RECORD_AUDIO`/前台服务类型声明、`PointerExecutor` 必填 provider 的 fail-closed、事件与状态 JSON 分流。
- AC-0004：TICK-VALID，trust_prior。实物双形态仍未实测，依赖 `progress.md` 2026-12-09T15:15 的用户明确豁免与替代证据（固件 host 单测、16:40 构建产物、魅族 20 安装启动且旧固件按 UNKNOWN 回落）；`[deploy]` 项本身仍未执行。

coverage = 3/4

verdict: PASS

## Round 5 (2026-12-09T17:35:13+08:00)

reviewed_scope: a42cbea49155b684

本轮重点：f0011 新增 sdk34 真实类型断言的可判别性复核、f0008/f0009 的 `t0138` 承接登记核对、AC-0002 打勾复验、reviewed_scope 重算。交付内容自 Round 4 起未变（17:20 之后仅 `progress.md`、`t0138` 文档改动），本轮以实跑既有断言为准。

### Findings

#### t0127_test_f0012 - f0008/f0009 标为遗留 `t0138`，但 `t0138` 未登记这两项

- 严重度：minor
- 锚点：无 AC 冲突；风险是两条测试覆盖缺口在 follow-up 承接后失联。失败场景：t0127 收尾后实施者按 `docs/tasks/t0138_dual_peripheral_route_copy_and_protocol_cleanup/task.md` 施工，看不到 `p`/`a` 真实下发调用点与强制手机麦唤醒抑制/断链复位两项，回归缺口永久留存。
- 位置：`docs/tasks/t0127_dual_peripheral_mic_and_micless/progress.md:95-96`（Round 4 表 f0008/f0009 标遗留 → `t0138`）、`docs/tasks/t0138_dual_peripheral_route_copy_and_protocol_cleanup/task.md:6-17`
- 问题：审阅时（17:34）`t0138` 的 `task.md` 与 `progress.md` 全文无 `f0008` / `f0009` 字样，背景清单只列 `code_f0015`、`test_f0006`、`test_f0007`、`code_f0017`、`code_f0018`（`task.md:13-17`）。两项本身也未修：`standalone_agent_host.kt:1792`（连接）、`:1738`（重连）、`AgentSettingsActivity.kt:1636`（设置切换）仍无用例驱动，`voice_service.h:361` 的板载唤醒抑制与 `hid_bridge.ino:917` 的断链复位仍无断言。
- 建议：在 `t0138/task.md` 背景清单补登 `t0127_test_f0008`（`p`/`a` 三个真实调用点）与 `t0127_test_f0009`（强制模式唤醒抑制、断链复位）；或在 t0127 内补测。
- 处置：实施侧在本轮审阅期（17:37:22）已补登，`docs/tasks/t0138_dual_peripheral_route_copy_and_protocol_cleanup/task.md:19-20` 现含两项原文，`progress.md:105` 记为已修；复核成立，承接完整。

### 结论

- 前轮 finding 复核：
    - f0001（important）已消除，维持。`src/app/src/test/java/com/aiou/agent/voice/PhoneMicCaptureTest.kt:110` 的 `leadingSilenceSamples(16_000) == 12_960`、返回 PCM 长度与整段小端字节断言仍在，本轮该文件 9 例实跑通过。
    - f0002（minor）已消除，维持。`tests/unit/hid_session/session_cases.cpp:1427` 起的主动通知、稳定期不重复推送与 1s 周期仍带 `mic` 断言，随 139 passed 复跑。
    - f0003（minor）原范围已消除，残余仍在：`StandaloneRuntimeWiringTest.kt:664` 锁定 `s`/`i` 字节，host 调用点 `standalone_agent_host.kt:1364`/`:1451` 仍无用例。
    - f0004（minor）残余轻微：「打字与外设点按不受影响」仍只有文案断言。
    - f0005（minor）已消除，整段 PCM 与小端 `E8 03`/`18 FC` 断言仍在。
    - f0006、f0007（minor）仍存在，但已在 `docs/tasks/t0138_dual_peripheral_route_copy_and_protocol_cleanup/task.md:14` 登记，承接有效。
    - f0008、f0009（minor）仍存在（实现未变）；承接登记原缺，本轮立 f0012，实施侧已于 17:37 在 `docs/tasks/t0138_dual_peripheral_route_copy_and_protocol_cleanup/task.md:19-20` 补登，承接完整。
    - f0010（important）已消除。`src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:293-308` 已删除 `sharing` 门禁；`src/app/src/test/java/com/aiou/agent/ui/StandaloneStandbyUiTest.kt:448-457` 在 `sharing == false` 的真实服务上断言 `setMicrophoneForeground(true)` 成功，本轮 11 例实跑通过。
    - f0011（important）已消除，本轮独立复验。`src/app/src/test/java/com/aiou/agent/service/MicrophoneForegroundServiceTypeTest.kt:19-36` 在 `@Config(sdk = [34])` 下调用 `setMicrophoneForeground(true)` 后读取 `ShadowService.getForegroundServiceType()`。已核对 Robolectric 4.14.1 `ShadowService` 字节码：3 参 `startForeground` 把第 3 个实参写入 `foregroundServiceType` 字段，`getForegroundServiceType()` 直接返回该字段，故断言读的是实际下发的前台服务类型，不是内部布尔。旧顺序（先 `showForeground` 后赋值）会下发 `SPECIAL_USE`（0x40000000）而非 `SPECIAL_USE|MICROPHONE`（0x40000040），断言必红；方法体被清空、不调用 `startForeground` 时读出 0 亦必红。本轮该用例实跑通过。
- 改测方向复核：无。交付内容自 Round 4 起未变，无新增或修改的测试断言。
- 本轮新发现：1 条 minor。
- 未进表的提示：
    - `task.py review-status` 本轮末为 `overall=PASS`（`review_scope=ok`、`ac_review=ok`、`round=5`、`next_action=finalize`）；此前缺行的 `t0127_test_f0010` 已补处置（`progress.md:97`）。
    - code 轴 Round 5（17:34:58）已按当前 `a42cbea49155b684` 复审并判 PASS，两轴 verdict 均 PASS。
    - `MicrophoneForegroundServiceTypeTest` 只断言升级方向；`setMicrophoneForeground(false)` 回落 `SPECIAL_USE` 与失败回滚后的类型仍无断言。
    - `StandaloneStandbyUiTest.kt:459` 的 `standby microphone capture toggles the microphone foreground service type` 仍在 sdk32 只校验纯函数与内部布尔，名称覆盖范围大于实际断言范围。
    - 手动开麦端到端接线（`openManualVoiceListen → coordinator → AudioRecordPhoneMicCapture(onCaptureActive = service)`）仍无集成用例；`standalone_agent_host.kt:146-152` 的 `?: false` 是兜底路径，非假绿。
    - 「带麦外设全程不申请 `RECORD_AUDIO`」在带麦手动开麦路径仍只断言 `phoneMic.calls == 0`，未断言 `FakePhonePermission.requested == 0`。
    - 复验证据（本轮实跑）：`pytest tests/unit/test_firmware_audio.py tests/unit/test_firmware_pairing_window.py tests/unit/test_hid_session_firmware.py tests/unit/test_firmware_ble_touch.py tests/unit/test_ble_gatt_uuid_contract.py -q` 139 passed；Gradle `:app:testDebugUnitTest` 选中 `MicrophoneForegroundServiceTypeTest`(1)、`StandaloneStandbyUiTest`(11)、`voice.*` 全包（PhoneMicCaptureTest 9、VoiceDialogCoordinatorTest 22、OfflineAsrEngineTest 10、SpeechCoordinatorTest 7、VoiceCodecTest 5）、`StandaloneRuntimeWiringTest`(16)、`ReadinessCheckupTest`(16)、`BleHogpReadinessAndReconnectTest`(9)、`HidProtocolTest`(8) 共 114 例全绿、0 skipped、0 failure（结果文件 17:30:30）。
- 总体判断：f0011 的 sdk34 真实类型断言可判别且实跑通过，AC-0001~0004 打勾均有可信测试或已批准豁免支撑；本轮唯一新 finding f0012 已由实施侧在审阅期修复（`t0138/task.md:19-20`），测试轴无未解决 critical/important，PASS。
- 系统性 follow-up：`t0138` 已存在，需补登 `t0127_test_f0008` / `t0127_test_f0009`；不新增 task。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。本轮 139 passed：`mic_probe` 抖动/全零/恒定 DC 判定、`status` 与主动状态通知含 `mic`、absent 时 `detect_calls` 不增、GPIO0/GPIO7 短按三态与 8s 解绑、急停释放全部 HID 均由 `session_cases.cpp` 与 `pairing_window_probe.cpp` 实跑断言。
- AC-0002：TICK-VALID，re_verified。`StandaloneStandbyUiTest.kt:448-457` 在非待命真实服务上锁定前台服务升级；`MicrophoneForegroundServiceTypeTest` 在 sdk34 锁定实际下发类型含 `microphone`；`VoiceDialogCoordinatorTest` 22 例与 `PhoneMicCaptureTest` 9 例覆盖 AUTO/PERIPHERAL/PHONE 路由、BOOT 开麦/急停、VAD 断句/超时/异常/急停 `stop()+release()`、预卷裁剪与小端 PCM；本轮 114 例全绿。NFC 触发与播报中止两个子句仍缺测试，已登记 `t0138`，不构成整条 AC 无覆盖。
- AC-0003：TICK-VALID，re_verified。`ReadinessCheckupTest` 16 例、`StandaloneStandbyUiTest` 11 例、`BleHogpReadinessAndReconnectTest` 9 例、`HidProtocolTest` 8 例、`StandaloneRuntimeWiringTest` 16 例实跑通过：懒权限被拒/恢复与启动待命零请求、徽章/设置页/唤醒词页/体检按双形态区分、清单 `RECORD_AUDIO` 与前台服务类型声明、`PointerExecutor` 必填 provider 的 fail-closed、事件与状态 JSON 分流。
- AC-0004：TICK-VALID，trust_prior。实物双形态仍未实测，依赖 `progress.md` 2026-12-09T15:15 的用户明确豁免与替代证据（固件 host 单测、构建产物、魅族 20 安装启动且旧固件按 UNKNOWN 回落）；`[deploy]` 项本身仍未执行。

coverage = 3/4

verdict: PASS
