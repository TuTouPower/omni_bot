# Task review t0138（reviewer_focus: 代码）

- task：`t0138_dual_peripheral_route_copy_and_protocol_cleanup`
- spec：`docs/tasks/t0138_dual_peripheral_route_copy_and_protocol_cleanup/task.md`
- diff_anchor：`cbd4164ea81d5974fe8e63d5b345d5f73676aa34`
- target：`git diff cbd4164ea81d5974fe8e63d5b345d5f73676aa34`
- round：1
- reviewed_at：2026-12-09T21:43:10+08:00

reviewed_scope: f3618f8b1ebf5e72

## Findings

### t0138_code_f0001 - 收音源异步保存读取可变 currentConfig，快速二次切换时回滚可覆盖后一次选择

- 严重度：minor
- 锚点：行为缺陷：保存进行中快速切换收音源单选，失败回滚可落到首击的已保存模式，后一次选择被覆盖
- 位置：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1683-1701`
- 问题：首击即把 `currentConfig` 改为新模式（1691 行），IO 协程在执行时读取该可变值保存（1693 行），而回滚目标是首击捕获的 `previousMode`（1699 行）；保存窗口内再点另一单选时，首协程可能保存后一次的值却按首击模式提示，或失败时把内存与单选回滚到首击模式，覆盖后一次选择并与已落盘值不一致，重开设置页前不自愈。窗口窄且影响限于设置页展示，故定 minor。
- 建议：协程启动前快照不可变配置供 IO 保存；回滚与提示加代际守卫，或保存期间禁用该 RadioGroup，以后到协程结果为准。

### t0138_code_f0002 - 策略迁移后残留未用 import

- 严重度：minor
- 锚点：行为缺陷：路由与徽章已改走 VoiceRoutingPolicy 后 import 无任何引用
- 位置：`src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt:39`
- 问题：全文件 `HidMicState` 仅出现在该 import 行；实际调用已改为 `VoiceRoutingPolicy.usePhoneMic`（438 行）与 `micBadgeLabel`（654 行）。仅为死代码与编译警告级问题。
- 建议：删除该 import。

## 结论

- 本轮新发现：2 条（均为 minor）
- 独立重跑：Gradle 定向 7 类共 82 项测试全部通过（BUILD SUCCESSFUL，0 failure/error）；`pytest tests/unit/test_hid_session_firmware.py -k "boot_gpio0_long_press or button_short_press_forced_phone_mic"` 2 项通过。
- 未进表的提示：文件过大（`docs/blueprint/conventions.md` 无阈值覆盖，按评审口径仅提示）——实现源码 `src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 2139 行、`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1877 行、`src/app/src/main/java/com/aiou/agent/ui/readiness_checkup.kt` 601 行；测试源码 `src/app/src/test/java/com/aiou/agent/agent/StandaloneRuntimeWiringTest.kt` 816 行、`src/app/src/test/java/com/aiou/agent/ui/ReadinessCheckupTest.kt` 828 行、`src/app/src/test/java/com/aiou/agent/voice/VoiceDialogCoordinatorTest.kt` 1384 行、`tests/unit/hid_session/session_cases.cpp` 2064 行（单文件固件场景 harness）；均为既有大文件且本 task 仅少量净增，不阻断。复杂度：`bindVoiceSourceGroup` 手算 CC≈11（≥10 仅提示、未达 15），其余触及函数均低于 10。范围外观察：`src/app/src/main/java/com/aiou/agent/service/sharing_notification.kt:40-41` 非待命通知的操作按钮仍为「暂停/停止待命/急停释放」，而标题与正文已按纯手机麦短时采集语义，按钮文案与该场景略不合，非阻断。
- 总体判断：无未解决 critical/important，八条 AC 实现层均成立，仅 2 条 minor 可 PASS（由实施侧处置）。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`VoiceRoutingPolicy`（`src/app/src/main/java/com/aiou/agent/voice/voice_routing_policy.kt:12-24`）为路由与徽章后缀单一来源，宿主（`standalone_agent_host.kt:421`）、主页（`MainActivity.kt:438,654`）、语音对话框（`voice_dialog_coordinator.kt:304`）、体检（`readiness_checkup.kt:480-484`）、设置页（`AgentSettingsActivity.kt:1049`）均委托该策略，grep 无分叉残留（NFC 开麦门为主动触发条件而非路由判定）；`VoiceRoutingPolicyTest` 全组合参数化两项在独立重跑中通过。
- AC-0002：TICK-VALID，re_verified。主页顶栏徽章（`MainActivity.kt:654-655`）与设置页外设分组连接行（`AgentSettingsActivity.kt:1049`）共用 `micBadgeLabel`，`ReadinessCheckupTest` 的主页徽章断言与新增设置页双形态后缀断言在独立重跑中通过。
- AC-0003：TICK-VALID，re_verified。`tests/unit/hid_session/session_cases.cpp:1772-1820` 断言短按 GPIO0 不解绑、按住跨过 8 秒且未释放时解绑并重开配对窗，定向 pytest 2 项通过。
- AC-0004：TICK-VALID，re_verified。设置页无麦唤醒行文案断言（`ReadinessCheckupTest` 中「无外接麦 · 手机麦」）与 `PhoneMicCaptureTest` 急停后 `stop()` 被调用断言均在独立重跑中通过（对应实现见 `AgentSettingsActivity.kt:1066`、`phone_mic_capture.kt:239`）。
- AC-0005：TICK-VALID，re_verified。单选失败两条路径均回滚：配置不可写时不改内存并同步回滚单选加提示（`AgentSettingsActivity.kt:1685-1689`），异步保存失败时恢复内存值、回滚单选并渲染已保存值加提示（1697-1703 行）；`ReadinessCheckupTest` 保存失败与不可读两用例在独立重跑中通过（快速二次切换的竞态边缘见 t0138_code_f0001，不推翻单次失败主路径）。
- AC-0006：TICK-VALID，re_verified。NFC 强制手机麦开麦、BOOT 急停停播报、收音源字节在连接绑定/重连/设置切换三处真实调用点（`standalone_agent_host.kt:1863,1916`、`AgentSettingsActivity.kt:1696`，p/a 映射本身由既有同步用例覆盖）以及固件强制模式唤醒抑制与断链复位（`session_cases.cpp:1735-1769` 同帧对照：强制期不录、切自动后录、断链复位）均有断言且在独立重跑中通过；对应生产路径为 `MainActivity.kt:358-362`、`voice_dialog_coordinator.kt:267-270`、`standalone_voice_runtime.kt:139-152`。
- AC-0007：TICK-VALID，re_verified。非待命采集结束且 `standbyMode == NONE` 时走 `stopForeground(STOP_FOREGROUND_REMOVE)` 并 `hide()`（`AiOuAccessibilityService.kt:300-303`），通知标题与正文改为纯手机麦语义（`sharing_notification.kt:28,32`）；`MicrophoneForegroundServiceTypeTest` 非待命退出前台与待命保持前台两用例在独立重跑中通过。
- AC-0008：TICK-VALID，re_verified。无障碍实例缺失走 `onCaptureActive` 失败分支时返回中性文案「麦克风收音服务未就绪」（`phone_mic_capture.kt:198`），不再含「待命」误报；`PhoneMicCaptureTest` 对应断言在独立重跑中通过。

coverage = 8 / 8

verdict: PASS

## Round 2 (2026-12-09T21:48:10+08:00)

reviewed_scope: cc07992846b44624

### 前轮 finding 复核

- t0138_code_f0001：已消除。保存改快照（`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1693-1696`，IO 只写 `configToSave` 不再读可变 `currentConfig`）；成功提示/下发与失败回滚加当前值守卫（1699、1703 行）；回滚目标改 `lastSavedMode`（1678、1689、1706-1707 行），在途中间值不再污染。新增快速切换回滚用例（`ReadinessCheckupTest`，两存皆失败回滚到自动模式）在独立重跑中通过。守卫引入的同步角落见本轮 t0138_code_f0003。
- t0138_code_f0002：已消除。`MainActivity.kt` 中 `HidMicState` 已无任何匹配，diff 删除该 import（文件现 970 行），编译重跑无警告阻断。

### t0138_code_f0003 - 首存成功未下发时次存失败回滚不补同步，固件字节与回滚后模式不一致

- 严重度：minor
- 锚点：行为缺陷：快速切换时首个保存成功但因用户已切走未下发，次个保存失败回滚到首个模式后仍不下发，固件停留在切换前模式至下次连接/重连同步
- 位置：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1697-1709`
- 问题：成功分支无条件更新 `lastSavedMode = mode`（1698 行），但提示与 `syncVoiceSourceMode(mode)` 被当前值守卫（1699-1702 行）；随后保存失败回滚到 `lastSavedMode` 时（1706-1708 行）只回滚内存、单选与文案，不补下发该模式。序列「点强制手机麦存成功（用户已切至强制板载故未下发）→ 强制板载保存失败回滚到强制手机麦」下，内存/单选/落盘均为强制手机麦，固件仍停留在切换前模式。连接建立/重连会按落盘值重新同步（`standalone_agent_host.kt:1863,1916`），故仅窗口期不一致，定 minor。
- 建议：回滚到 `lastSavedMode` 时补 `syncVoiceSourceMode(lastSavedMode)`（或维护已下发模式并在回滚后对齐），再调用 `renderGroupedSummary()`。

## 结论

- 前轮 finding 复核：t0138_code_f0001 已消除、t0138_code_f0002 已消除，均以本轮 diff 与独立重跑为准，不采信处置表自述。
- 本轮新发现：1 条（minor）
- 独立重跑：Gradle 定向 7 类共 84 项全部通过（BUILD SUCCESSFUL，0 failure/error；含新增快速切换回滚、NFC 已连接外设板载续听用例）；`pytest tests/unit/test_hid_session_firmware.py -k "boot_gpio0_long_press or button_short_press_forced_phone_mic"` 2 项通过。
- 未进表的提示：文件过大（阈值口径同前轮，仅提示）——`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 2139 行、`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1884 行、`src/app/src/main/java/com/aiou/agent/ui/readiness_checkup.kt` 601 行；测试 `src/app/src/test/java/com/aiou/agent/agent/StandaloneRuntimeWiringTest.kt` 844 行、`src/app/src/test/java/com/aiou/agent/ui/ReadinessCheckupTest.kt` 886 行、`src/app/src/test/java/com/aiou/agent/voice/VoiceDialogCoordinatorTest.kt` 1384 行、`tests/unit/hid_session/session_cases.cpp` 2064 行。复杂度：`bindVoiceSourceGroup` 修复后手算 CC≈13（≥10 仅提示、未达 15），其余触及函数均低于 10。前轮范围外观察（非待命通知按钮文案）本轮无变化，不再重复。
- 总体判断：前轮两条已真修，本轮仅新增 1 条 minor，无未解决 critical/important，八条 AC 实现层均成立。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`VoiceRoutingPolicy`（`src/app/src/main/java/com/aiou/agent/voice/voice_routing_policy.kt:12-24`）仍为单一来源，宿主（`standalone_agent_host.kt:421`）、主页（`MainActivity.kt:437,653`）、语音对话框（`voice_dialog_coordinator.kt:304`）、体检（`readiness_checkup.kt:480-484`）、设置页（`AgentSettingsActivity.kt:1049`）均委托该策略；`voiceSourceModeResolver` 接缝默认 null 时读已保存配置（`standalone_agent_host.kt:410-411`），不改变策略判定；`VoiceRoutingPolicyTest` 全组合两项在独立重跑中通过。
- AC-0002：TICK-VALID，re_verified。主页顶栏徽章（`MainActivity.kt:653`）与设置页外设分组连接行（`AgentSettingsActivity.kt:1049`）共用 `micBadgeLabel`；`ReadinessCheckupTest` 21 项（含主页徽章与设置页双形态后缀断言）在独立重跑中通过。
- AC-0003：TICK-VALID，re_verified。`tests/unit/hid_session/session_cases.cpp:1772-1820` 断言短按 GPIO0 不解绑、按住跨过 8 秒且未释放时解绑并重开配对窗，定向 pytest 2 项通过。
- AC-0004：TICK-VALID，re_verified。设置页无麦唤醒行文案断言（「无外接麦 · 手机麦」，实现 `AgentSettingsActivity.kt:1066`）与 `PhoneMicCaptureTest` 急停后 `stop()` 被调用断言（实现 `phone_mic_capture.kt:239`）均在独立重跑中通过。
- AC-0005：TICK-VALID，re_verified。配置不可写同步回滚不改内存加提示（`AgentSettingsActivity.kt:1687-1691`），异步失败回滚到 `lastSavedMode` 并渲染已保存值加提示（1703-1710 行），快照保存使在途值不被后一次切换污染（1693-1696 行）；单次失败、不可读与新增快速切换三用例在独立重跑中通过（f0003 为回滚后固件同步窗口，不推翻内存/渲染/提示本身）。
- AC-0006：TICK-VALID，re_verified。NFC 强制手机麦开麦、已连接外设板载续听且不调用手机麦、无外设不抢开均有断言（`WakeAutoStandbyTest` 9 项）；BOOT 急停停播报（`voice_dialog_coordinator.kt:267-270`）、收音源字节连接绑定/重连/设置切换三真实调用点（`standalone_agent_host.kt:410-411,1863,1916` 共用解析、`AgentSettingsActivity.kt:1696-1701` 设置下发，p/a 映射由既有同步用例覆盖）、固件强制期唤醒抑制同帧对照与断链复位（`session_cases.cpp:1735-1769`）均在独立重跑中通过。
- AC-0007：TICK-VALID，re_verified。非待命采集结束且 `standbyMode == NONE` 时 `stopForeground(STOP_FOREGROUND_REMOVE)` 并 `hide()`（`AiOuAccessibilityService.kt:300-303`），通知标题/正文为纯手机麦语义（`sharing_notification.kt:28,32`）；`MicrophoneForegroundServiceTypeTest` 3 项在独立重跑中通过。
- AC-0008：TICK-VALID，re_verified。无障碍缺失时返回中性文案「麦克风收音服务未就绪」（`phone_mic_capture.kt:198`），不含「待命」误报；`PhoneMicCaptureTest` 对应断言在独立重跑中通过。

coverage = 8 / 8

verdict: PASS

## Round 3 (2026-12-09T21:51:04+08:00)

reviewed_scope: 867c190e00d74292

### 前轮 finding 复核

- t0138_code_f0003：已消除。回滚分支补 `StandaloneAgentHost.syncVoiceSourceMode(lastSavedMode)`（`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1708-1709`），在回滚内存/单选后按下发回滚模式对齐固件字节，覆盖「首存成功未下发→次存失败回滚」序列；新增用例 `settings rapid switch first save success second failure resyncs rolled back mode to firmware`（`ReadinessCheckupTest.kt:861-934`）断言回滚后恰下发首存模式字节、单选与内存同步回滚，在独立重跑中通过。前轮 f0001/f0002 本轮无变化，维持 Round 2 已消除结论。

### 本轮新发现

无。唯一生产变更为上述一行补同步：`syncVoiceSourceMode` 走既有执行器异步写，不重复下发亦为幂等同值字节（单次失败回滚时固件本已停在该模式时仅多发一字节，无新增状态分叉）；其余触及面同前轮已审。

## 结论

- 前轮 finding 复核：t0138_code_f0003 已消除（代码、测试与独立重跑三方一致）；f0001、f0002 维持已消除。
- 本轮新发现：0 条。
- 独立重跑：Gradle 定向 7 类共 85 项全部通过（BUILD SUCCESSFUL，0 failure/error；`ReadinessCheckupTest` 22 项含新增补同步用例）；`pytest tests/unit/test_hid_session_firmware.py -k "boot_gpio0_long_press or button_short_press_forced_phone_mic"` 2 项通过。
- 未进表的提示：文件过大同前轮口径——`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 2139 行、`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1886 行、`src/app/src/main/java/com/aiou/agent/ui/readiness_checkup.kt` 601 行；测试 `StandaloneRuntimeWiringTest.kt` 844 行、`ReadinessCheckupTest.kt` 962 行、`VoiceDialogCoordinatorTest.kt` 1384 行、`tests/unit/hid_session/session_cases.cpp` 2064 行。复杂度：`bindVoiceSourceGroup` 手算 CC≈13（≥10 仅提示、未达 15；本轮新增一行同步不增分支）。
- 总体判断：三条前轮 finding 均已消除，本轮零新发现，无 critical/important，八条 AC 实现层均成立。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`VoiceRoutingPolicy`（`src/app/src/main/java/com/aiou/agent/voice/voice_routing_policy.kt:12-24`）为单一来源，宿主（`standalone_agent_host.kt:421`）、主页（`MainActivity.kt:437,653`）、语音对话框（`voice_dialog_coordinator.kt:304`）、体检（`readiness_checkup.kt:480-484`）、设置页（`AgentSettingsActivity.kt:1049`）均委托该策略；`VoiceRoutingPolicyTest` 全组合两项在独立重跑中通过。
- AC-0002：TICK-VALID，re_verified。主页顶栏徽章与设置页外设分组连接行共用 `micBadgeLabel`（`MainActivity.kt:653`、`AgentSettingsActivity.kt:1049`）；`ReadinessCheckupTest` 22 项在独立重跑中通过。
- AC-0003：TICK-VALID，re_verified。`tests/unit/hid_session/session_cases.cpp:1772-1820` 断言短按不解绑、按住跨过 8 秒未释放即解绑并重开配对窗，定向 pytest 2 项通过。
- AC-0004：TICK-VALID，re_verified。设置页无麦唤醒行「无外接麦 · 手机麦」断言（实现 `AgentSettingsActivity.kt:1066`）与 `PhoneMicCaptureTest` 急停 `stop()` 断言（实现 `phone_mic_capture.kt:239`）在独立重跑中通过。
- AC-0005：TICK-VALID，re_verified。不可写同步回滚（`AgentSettingsActivity.kt:1687-1691`）、快照保存（1693-1696 行）、失败回滚到 `lastSavedMode` 并补同步下发与提示（1703-1710 行）；单次失败、不可读、快速双切失败、首成次败补同步四用例在独立重跑中通过。
- AC-0006：TICK-VALID，re_verified。NFC 三态断言（`WakeAutoStandbyTest` 9 项）、BOOT 急停停播报、收音源字节连接/重连/设置切换三真实调用点（`standalone_agent_host.kt:410-411,1863,1916`、`AgentSettingsActivity.kt:1696-1701,1709`）、固件强制唤醒抑制同帧对照与断链复位（`session_cases.cpp:1735-1769`）均在独立重跑中通过。
- AC-0007：TICK-VALID，re_verified。非待命采集结束且 `standbyMode == NONE` 时 `stopForeground(STOP_FOREGROUND_REMOVE)` 并 `hide()`（`AiOuAccessibilityService.kt:300-303`），通知文案为纯手机麦语义（`sharing_notification.kt:28,32`）；`MicrophoneForegroundServiceTypeTest` 3 项在独立重跑中通过。
- AC-0008：TICK-VALID，re_verified。无障碍缺失时返回中性文案「麦克风收音服务未就绪」（`phone_mic_capture.kt:198`），不含「待命」误报；`PhoneMicCaptureTest` 对应断言在独立重跑中通过。

coverage = 8 / 8

verdict: PASS
