# Task review t0138（reviewer_focus: 测试）

- task：`t0138_dual_peripheral_route_copy_and_protocol_cleanup`
- spec：`docs/tasks/t0138_dual_peripheral_route_copy_and_protocol_cleanup/task.md`
- diff_anchor：`cbd4164ea81d5974fe8e63d5b345d5f73676aa34`
- target：`git diff cbd4164ea81d5974fe8e63d5b345d5f73676aa34`
- round：1
- reviewed_at：2026-12-09T21:43:01+08:00

reviewed_scope: f3618f8b1ebf5e72

## Findings

### t0138_test_f0001 - `a` 模式未在连接/重连/设置切换三个真实调用点驱动，仅测 `p` 下发

- 严重度：minor
- 锚点：AC-0006「p/a 模式三调用点全覆盖」
- 位置：`src/app/src/test/java/com/aiou/agent/agent/StandaloneRuntimeWiringTest.kt:755`、`src/app/src/test/java/com/aiou/agent/agent/StandaloneRuntimeWiringTest.kt:778`、`src/app/src/test/java/com/aiou/agent/ui/ReadinessCheckupTest.kt:691`
- 问题：三个真实调用点用例均只断言 `p`（`CMD_PHONE_MIC_FORCED`）：重连与连接绑定经 `voiceSourceModeResolver = { VoiceSourceMode.PHONE }` 接缝注入模式后断言下发 `p`，设置页用例点选「强制手机麦」后断言下发 `p`。`a`（`CMD_PHONE_MIC_AUTO`）仅在既有直接调用用例中锁定映射（`StandaloneRuntimeWiringTest.kt:720`），三个真实调用点无一以 AUTO 模式驱动。失败场景：任一真实调用点把模式写死为 PHONE 或在 AUTO 时漏调 `syncVoiceSourceMode`，固件收不到 `a`、残留上次会话的强制态，现有套件仍全绿。另注：连接/重连用例以接缝替代 `LocalAgentStore.loadConfig()`，测试名称「from saved config」大于实际驱动范围。定为 minor：`p` 下发与 `a` 映射两半均有判别性测试，组合风险低；源头 t0127_test_f0008 亦为 minor，其建议即为预置 PHONE 断言 `p`。
- 建议：连接/重连/设置切换各补一例 AUTO 模式断言下发 `a`（设置页可从已保存 PHONE 切回 AUTO 后断言第二字节）。

### t0138_test_f0002 - NFC 分支未驱动「已连接外设」臂，仅覆盖强制手机麦臂与自动断连负例

- 严重度：minor
- 锚点：AC-0006「NFC 开麦分支」
- 位置：`src/app/src/test/java/com/aiou/agent/ui/WakeAutoStandbyTest.kt:184`、`src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt:359`
- 问题：新增 NFC 用例覆盖强制手机麦未连接外设时触发 detached 手机麦采集（正例）、自动模式未连接外设时不采集（负例）。生产门禁为 `peripheralState.connected || phoneMicForced`（`MainActivity.kt:360`），已连接臂无用例驱动（未以连接态快照启动 NFC Intent）。失败场景：已连接臂条件被误删或写反、无麦连接板 NFC 后永不触发手机麦，现有套件仍绿。定为 minor：两臂共用同一条件行且下游 `triggerManualVoiceListen` 路径已被正例穿过。
- 建议：补一例安装连接态无麦快照后以 NFC Intent 启动，断言计数型手机麦被调用一次。

### t0138_test_f0003 - BOOT 急停停播报断言为 `>= 1`，弱于可得的精确计数

- 严重度：minor
- 锚点：AC-0006「BOOT 急停后停止播报」
- 位置：`src/app/src/test/java/com/aiou/agent/voice/VoiceDialogCoordinatorTest.kt:1091`
- 问题：播报中急停断言 `tts.stoppedCount >= 1`。前置已锁定 `stoppedCount == 0`（`:1088`）且先断言 `speech.speak(...)` 返回 true，故该断言仍能判别「停播/未停播」（AC 核心失败场景），不构假绿；但 `FakeTts.speak` 不回调完成、播报持续在途，`cancelAll()` 经 `speech.cancel()` 的停播路径确定性单次，重复停播回归也会放行。源头 t0127_test_f0007 建议即 `stoppedCount == 1`。
- 建议：收紧为 `assertEquals(1, tts.stoppedCount)`，或在注释中写明允许多次停播的理由。

## 结论

- 前轮 finding 复核：Round 1，无前轮 finding。
- 改测方向复核：唯一既有断言预期变更在 `src/app/src/test/java/com/aiou/agent/voice/PhoneMicCaptureTest.kt:219`（旧文案「前台服务不可用」改为新文案「麦克风收音服务未就绪」并新增不含「待命」断言）——AC-0008 明文要求文案变更，方向成立且断言更严，非迁就实现。其余既有测试改动均为加强：急停新增 `input.stopped` 断言（`PhoneMicCaptureTest.kt:190`）、BOOT 急停新增在途播报与 `stoppedCount` 断言（`VoiceDialogCoordinatorTest.kt:1087`）、固件唤醒桩默认不触发保持既有场景契约（`tests/unit/hid_session/arduino_stubs.h:313`）。无删断言、无反转、无 `.skip`/`.only`、无注释断言、无静默错误抑制；误判 `.fill()` 类编程赋值替代交互不适用本 diff。
- 本轮新发现：3 条，均为 minor（f0001/f0002/f0003），不阻断。
- 复验证据（reviewer 独立重跑）：Gradle 定向 `:app:testDebugUnitTest` —— `VoiceRoutingPolicyTest` 2 例、`PhoneMicCaptureTest` 9 例、`MicrophoneForegroundServiceTypeTest` 3 例、`WakeAutoStandbyTest` 8 例全绿；`ReadinessCheckupTest` 单类重跑 20 例全绿；`StandaloneRuntimeWiringTest` 重连/连接绑定/直接 `p`+`a` 三例与 `VoiceDialogCoordinatorTest` BOOT 急停一例 BUILD SUCCESSFUL。`pytest tests/unit/test_hid_session_firmware.py -k "boot_gpio0_long_press_unpairs_at_8s_before_release or button_short_press_forced_phone_mic_routes_to_phone_even_with_board_mic"` 2 passed；`-k pairing_voice_service_button_unpair_respects_speech_and_resets_after_abort` 1 passed。多类合并跑时 Gradle 曾两次在 `ReadinessCheckupTest` 结果 XML 写入处失败（其余类结果文件 0 failure），单类重跑同类全绿，属基础设施写文件抖动，未见断言失败。
- 未进表的提示：AC-0008 无直达点击 🎙️ 且无障碍实例缺失的 UI 用例，现证据为采集层失败文案断言加 `VoiceDialogCoordinator` 对失败原因的拼接转发（`src/app/src/main/java/com/aiou/agent/voice/voice_dialog_coordinator.kt:400`），与 AC 括注「UI/服务测试」相容，属可选补强。`WakeAutoStandbyTest.kt:217` 负例以固定 `Thread.sleep(600)` 等待执行器，门禁不通过时无提交可等，风险低，可选改排水断言。
- 总体判断：八条 AC 打勾均有可信测试支撑且经独立重跑，危险模式扫描无命中阻断项；仅剩 3 条 minor 覆盖收紧项，PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`VoiceRoutingPolicyTest` 2 例重跑通过锁定 `usePhoneMic` 三态×连接×麦状态全组合与 `micBadgeLabel`；宿主、主页、语音对话框、体检、设置页五处调用点均已改调单一 `VoiceRoutingPolicy`（grep 核对无分叉残留）。
- AC-0002：TICK-VALID，re_verified。主页徽章用例（`ReadinessCheckupTest.kt:589` 起）与新增设置页用例（`ReadinessCheckupTest.kt:743`）同在重跑 20 例中通过，ABSENT/READY 两态后缀文本逐字一致。
- AC-0003：TICK-VALID，re_verified。pytest 重跑通过：新增 GPIO0 场景锁定短按不解绑、满 8 秒未释放即解绑并重开配对窗，GPIO7 会话级场景锁定在途人声抑制与释放复位。
- AC-0004：TICK-VALID，re_verified。设置页无麦唤醒词行「无外接麦 · 手机麦」在 `ReadinessCheckupTest` 重跑中通过；`PhoneMicCaptureTest` 9 例重跑通过含急停后 `stop()` 被调用断言（`:190`）。
- AC-0005：TICK-VALID，re_verified。`ReadinessCheckupTest` 重跑通过含保存失败与配置不可读两条回滚用例（`:772`、`:803`），均断言单选回滚、已保存值渲染与提示文案，后者另以反射断言内存配置未改写。
- AC-0006：TICK-VALID，re_verified。重跑通过覆盖 NFC 强制开麦、BOOT 急停停播报、连接/重连/设置切换三处 `p` 下发、固件强制唤醒抑制（含自动对照臂）与断链复位；a 模式真实调用点、NFC 已连接臂与停播精确计数见 minor f0001~f0003。
- AC-0007：TICK-VALID，re_verified。`MicrophoneForegroundServiceTypeTest` 3 例重跑通过：非待命采集结束断言退出前台且移除通知、采集期标题为手机麦文案，待命态采集结束保持前台为对照臂。
- AC-0008：TICK-VALID，re_verified。`PhoneMicCaptureTest` 前台切换失败用例重跑通过，新文案含「麦克风收音服务未就绪」且不含「待命」，与 AC 括注的服务层断言相符。

coverage = 8/8

verdict: PASS

## Round 2 (2026-12-09T21:47:28+08:00)

reviewed_scope: cc07992846b44624

### 前轮 finding 复核

- t0138_test_f0001：已消除。重连与连接绑定用例在断言 `p` 后切换接缝为 AUTO 重新驱动同一真实调用点，并以精确列表断言 `[CMD_PHONE_MIC_FORCED, CMD_PHONE_MIC_AUTO]`（`StandaloneRuntimeWiringTest.kt:769`、`StandaloneRuntimeWiringTest.kt:807`）；设置页用例在断言 `p` 后点选 AUTO 并断言同一精确两字节列表（`ReadinessCheckupTest.kt:701`）。本轮重跑两例与设置页类均通过，任一调用点漏调同步或写死模式将使精确列表断言失败。残余观察（不另立 finding）：连接/重连仍经 `voiceSourceModeResolver` 接缝注入模式，未驱动其默认分支 `store.loadConfig()`，该行由设置页真实存储路径与配置持久化用例组合覆盖。
- t0138_test_f0002：已消除。新增 NFC 已连接外设用例以连接态 READY 快照启动 NFC Intent，断言板载续听字节出现且手机麦调用为 0（`WakeAutoStandbyTest.kt:236`），删除「已连接」臂将使该断言在期限内不满足而失败；本轮 `WakeAutoStandbyTest` 9 例重跑通过。连接+无麦走手机麦的组合由策略全组合用例与既有协调器路由用例组合覆盖。
- t0138_test_f0003：已消除。停播报断言已收紧为精确计数（`VoiceDialogCoordinatorTest.kt:1091`），前置 `stoppedCount == 0` 与播报中前置不变；本轮该用例重跑通过，重复停播回归将被拒绝。

### 本轮新发现

无（0 条）。

## 结论

- 改测方向复核：本轮改测均为加强，无迁就实现。重连/连接绑定与设置页用例由仅断言单字节扩展为精确两字节列表；BOOT 停播报由 `>= 1` 收紧为 `== 1`；NFC 计数夹具泛化后既有两例断言原样保留；新增快速二次切换回滚用例以阻塞存储制造在途窗口，断言两次失败后回滚到最后已保存的 AUTO 而非中间模式（`ReadinessCheckupTest.kt:814`），对旧回滚逻辑（按各自点击时刻的前值覆盖）有判别力。危险模式重扫 diff 无 `.skip`/`.only`、恒真断言、删断言、静默抑制；新增 `Thread.sleep` 均为带期限轮询且轮询后有精确断言收口，不掩盖失败。
- 本轮新发现：0 条。
- 复验证据（reviewer 独立重跑）：Gradle 定向 `:app:testDebugUnitTest` —— `StandaloneRuntimeWiringTest` 重连/连接绑定两例（各含 p 后 a 两阶段断言）、`VoiceDialogCoordinatorTest` BOOT 急停一例、`WakeAutoStandbyTest` 9 例、`VoiceRoutingPolicyTest` 2 例、`PhoneMicCaptureTest` 9 例、`MicrophoneForegroundServiceTypeTest` 3 例 BUILD SUCCESSFUL 且结果文件 0 failure；`ReadinessCheckupTest` 单类 21 例全绿（含设置页 p→a 精确列表、单次保存失败回滚、快速二次切换回滚、不可读回滚）。`pytest tests/unit/test_hid_session_firmware.py -k "boot_gpio0_long_press_unpairs_at_8s_before_release or button_short_press_forced_phone_mic_routes_to_phone_even_with_board_mic or pairing_voice_service_button_unpair_respects_speech_and_resets_after_abort"` 3 passed。
- 未进表的提示：设置页快速切换在「首个保存迟到成功」时生产代码新增的跳过过期同步分支（`AgentSettingsActivity.kt` 保存完成回调内当前模式一致性守卫）无直达用例，现仅失败回滚路径被快速切换用例覆盖，属可选补强。AC-0008 仍无直达点击 🎙️ 且无障碍实例缺失的 UI 用例（证据为采集层文案加协调器转发拼接，与 AC 括注相容）；自动模式 NFC 负例仍以固定 `Thread.sleep(600)` 收口（`WakeAutoStandbyTest.kt:225`），门禁不通过时无提交可等，风险低。
- 总体判断：前轮 3 条 minor 已全部真消除且无换形式弱化，八条 AC 均经本轮独立重跑复验，本轮无新发现，PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`VoiceRoutingPolicyTest` 2 例与 `ReadinessCheckupTest` 21 例本轮重跑通过，策略全组合与五调用点委托关系不变。
- AC-0002：TICK-VALID，re_verified。`ReadinessCheckupTest` 21 例通过含主页徽章与设置页外设分组两处后缀逐字一致断言。
- AC-0003：TICK-VALID，re_verified。pytest 本轮 3 例通过，GPIO0 短按不解绑与 8 秒释放前解绑、GPIO7 会话级抑制路径均有断言。
- AC-0004：TICK-VALID，re_verified。`ReadinessCheckupTest` 通过含「无外接麦 · 手机麦」行断言，`PhoneMicCaptureTest` 9 例通过含急停 `stop()` 断言。
- AC-0005：TICK-VALID，re_verified。`ReadinessCheckupTest` 通过含保存失败、配置不可读与快速二次切换三条回滚用例，均断言回滚到最后已保存模式且内存值与渲染一致。
- AC-0006：TICK-VALID，re_verified。本轮通过：`StandaloneRuntimeWiringTest` 两例在重连/连接绑定各断言 p→a 精确序列，设置页断言 p→a 精确序列，`WakeAutoStandbyTest` 含 NFC 强制/已连接/自动负例三臂，BOOT 急停 `stoppedCount == 1`，固件强制唤醒抑制与断链复位由 pytest 用例锁定。
- AC-0007：TICK-VALID，re_verified。`MicrophoneForegroundServiceTypeTest` 3 例通过，非待命采集结束退出前台并移除通知、待命态保持前台对照不变。
- AC-0008：TICK-VALID，re_verified。`PhoneMicCaptureTest` 9 例通过，前台切换失败文案为中性「麦克风收音服务未就绪」且不含「待命」。

coverage = 8/8

verdict: PASS

## Round 3 (2026-12-09T21:51:34+08:00)

reviewed_scope: 867c190e00d74292

### 前轮 finding 复核

- t0138_test_f0001~f0003：维持 Round 2「已消除」结论，本轮未回退。`StandaloneRuntimeWiringTest` 两例 p→a 精确序列、`WakeAutoStandbyTest` 9 例与 BOOT 停播报 `stoppedCount == 1` 本轮重跑均通过。

### 新用例判别力复核

- `settings rapid switch first save success second failure resyncs rolled back mode to firmware`（`ReadinessCheckupTest.kt:861`）：判别力成立。首存写入被测试存储阻塞于 `LocalAgentStore.update` 的同步锁内（`local_agent_store.kt:58`，单次 STATE 写出后返回），期间点选第二模式并置位后续失败开关后释放——第二存必然在锁后以失败收口，不存在「先于置位而成功」的竞态窗口。首存成功时生产逻辑更新 `lastSavedMode` 但因当前模式已切换而跳过下发（`AgentSettingsActivity.kt:1698`）；次存失败回滚到 PHONE 并新增补同步下发回滚模式（`AgentSettingsActivity.kt:1709`）。断言 writes 精确为 `[CMD_PHONE_MIC_FORCED]` 单字节、单选回滚 PHONE、内存配置回滚 PHONE（`ReadinessCheckupTest.kt:920`）。删补同步行则 writes 为空、轮询到期断言红；删成功时的 `lastSavedMode` 更新则回滚目标变 AUTO 且下发 `a`，三路断言均红。该用例同时关闭 Round 2 未进表提示所指「首存迟到成功跳过过期同步」分支无直达用例的缺口。

### 本轮新发现

无（0 条）。

## 结论

- 改测方向复核：本轮仅新增上述用例并新增生产回滚补同步一行，无既有断言预期变更、无删测、无弱化；既有三条回滚用例断言原样保留且在本轮类跑中通过。危险模式重扫 diff 无 `.skip`/`.only`、恒真断言、`>=` 弱化或静默抑制；新增轮询均为带期限等待且以精确列表断言收口。
- 本轮新发现：0 条。
- 复验证据（reviewer 独立重跑）：`ReadinessCheckupTest` 单类 22 例全绿（含新增快速切换首存成功次存失败补同步用例与既有三条回滚用例）；Gradle 定向组合 `StandaloneRuntimeWiringTest` 重连/绑定两例、`VoiceDialogCoordinatorTest` BOOT 急停一例、`WakeAutoStandbyTest` 9 例、`VoiceRoutingPolicyTest` 2 例、`PhoneMicCaptureTest` 9 例、`MicrophoneForegroundServiceTypeTest` 3 例 BUILD SUCCESSFUL 且结果文件 0 failure；`pytest tests/unit/test_hid_session_firmware.py -k "boot_gpio0_long_press_unpairs_at_8s_before_release or button_short_press_forced_phone_mic_routes_to_phone_even_with_board_mic or pairing_voice_service_button_unpair_respects_speech_and_resets_after_abort"` 3 passed。
- 未进表的提示：AC-0008 仍无直达点击 🎙️ 且无障碍实例缺失的 UI 用例（现证据为采集层文案加协调器转发拼接，与 AC 括注相容）；自动模式 NFC 负例仍以固定 `Thread.sleep(600)` 收口，均属可选补强。回滚补同步在一般单次保存失败时亦会重复下发已保存模式字节，幂等无害，无用例专测该冗余下发。
- 总体判断：Round 2 后新增的回滚补同步逻辑有判别力确凿的新用例锁定，前轮结论无回退，八条 AC 均经本轮独立重跑复验，PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`VoiceRoutingPolicyTest` 2 例本轮重跑通过，单一策略类全组合覆盖不变。
- AC-0002：TICK-VALID，re_verified。`ReadinessCheckupTest` 22 例通过，含主页徽章与设置页外设分组两处后缀逐字一致断言。
- AC-0003：TICK-VALID，re_verified。pytest 本轮 3 例通过，GPIO0 8 秒解绑发生点与 GPIO7 会话级路径均有断言。
- AC-0004：TICK-VALID，re_verified。`ReadinessCheckupTest` 通过含「无外接麦 · 手机麦」行断言，`PhoneMicCaptureTest` 9 例通过含急停 `stop()` 断言。
- AC-0005：TICK-VALID，re_verified。`ReadinessCheckupTest` 22 例通过，含单次保存失败、配置不可读、双失败快速切换与首存成功次存失败四条回滚用例，末条另断言回滚补同步精确字节且内存值回滚 PHONE。
- AC-0006：TICK-VALID，re_verified。本轮通过：三真实调用点 p/a 精确序列、NFC 三臂、BOOT 急停精确停播一次、固件唤醒抑制与断链复位。
- AC-0007：TICK-VALID，re_verified。`MicrophoneForegroundServiceTypeTest` 3 例通过，非待命采集结束退出前台并移除通知且文案为手机麦语义。
- AC-0008：TICK-VALID，re_verified。`PhoneMicCaptureTest` 9 例通过，前台切换失败文案为中性「麦克风收音服务未就绪」且不含「待命」。

coverage = 8/8

verdict: PASS
