---
tid: "t0129"
slug: "ble_status_notify_and_hogp_wiring_tests"
title: "补充 BLE 状态通知分发与 HOGP 重连接线测试"
kind: "entry"
created_at: "2026-12-08T23:32:57+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0129_ble_status_notify_and_hogp_wiring_tests"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "cbd4164ea81d5974fe8e63d5b345d5f73676aa34"
spec_source_sha: "cbd4164ea81d5974fe8e63d5b345d5f73676aa34"
depends_on: ""
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-09T20:48:52+08:00 | promoted: draft -> todo (review_level=full)
- 现状核实：`PointerExecutor` 的 `systemBleHidReadyProvider` 主代码已为无默认必填（`pointer_executor.kt` 构造参数无默认值，`bindConnectedSessionLocked` 传 `::isSystemBleHidMounted`，测试构造点全量显式注入），该子项无需改生产代码；以既有「系统输入未挂载时 tap 中止」用例佐证 provider 真实参与门禁。
- 新增接线测试（`BleHogpReadinessAndReconnectTest`）：真实 transport 回调经 ShadowBluetoothGatt（`newInstance` + 反射装配 `gatt` 字段）驱动 `NOTIFY_UUID`/`BleOtaGatt.NOTIFY_UUID` 两参回调分发至 host 实时状态，并断言异 GATT 通知被忽略；CCCD 订阅经 `discoverServices`+`allowCharacteristicNotification` 后调用回调内 `subscribeStatusIfPresent` 断言成功；`smpSettleDelayMs` 已挂载/未挂载取值与有界恢复逐次 nudge 计数；分裂态主页 `viewEspDot` 与设置页 ESP 连接行圆点琥珀色、BLE 就绪后圆点转绿且 `llAlertStack` 隐藏（含无障碍服务待命态前置）。
- 新增接线测试（`StandaloneRuntimeWiringTest`）：`BleBridgeSession` 每次重连尝试均先执行 `beforeReconnectAttempt` 再建连且终态 `reconnect_failed`；装配当前会话后 `handleLinkTransition(reconnected)` 先发布校验中 pending、链路未在线时异步刷新被拒、链路在线时校验失败快照回写，过期会话断连不污染；反射注册 `InputDeviceListener` 后模拟移除/添加驱动 `refreshSystemHidReadiness` 翻转就绪位，会话关闭注销监听。
- 真机验证（魅族 20，`<device-serial>`，设备已解锁）：以本 worktree `assembleDebug` 构建安装（需临时软链主仓 ASR 模型/JNI/固件资产与 `secrets.h`，构建后已移除软链）；点按主页 🎙️ 后底部提示「ESP32 麦克风已开启免唤醒收听」；系统蓝牙设置关闭 AI Fei HID「输入设备」后 `dumpsys input` 中 `AI Fei Bluetooth HID` 节点计数 5→0、App 徽章变「输入未就绪 · 板载麦」，重开后计数恢复 5、徽章恢复「蓝牙直触 · 板载麦」；脱敏证据入仓 `device_evidence/`：dumpsys_input\_{before_off,after_off,after_on}.txt（AI Fei 节点计数 5→0→5）、voice_hint.png（点按后 ASR 执行态）、main_badge\_{ready,split}.png（徽章绿/琥珀对照，裁剪不含会话内容）、bt_input\_{off,on}.png（系统蓝牙「输入设备」开关两态）；未裁剪原件留存 `.scratch/t0129_device_evidence/`。
- 黑盒门禁：`ANDROID_SERIAL=<device-serial> python3 .scratch/task_run_device_gate.py`（确定性设备回归 11 项）全部 PASS，通知权限检查后已恢复。
- Round 1 review 修复（测试轴 FAIL 10 条 + 代码轴 minor 1 条，全部打勾已撤回后重验）：抽生产 seam `statusJsonHandler`/`beforeReconnectHook`/`shouldRetryConnectAfterRefresh` 并在 `openSingleGattSession` 与重连分支实际使用，分发/CCCD/钩子/重试改走生产入口断言；CCCD 改经 `onDescriptorWrite` 生产触发并断言描述符值与已连接态；补当前会话 disconnected、SDK33 新签名分发、yield 退让 nudge 计数、监听在 InputManagerGlobal 对象图的注册/注销断言；链路转换测试改三阶段确定性结构去除固定 sleep 竞态；真机证据脱敏入仓 `device_evidence/`（裁剪截图剔除会话内容）。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-09T21:12:07+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0129_code_f0001|minor|已修|回调内设备断言移至测试线程记录后断言|StandaloneRuntimeWiringTest.kt:355|
|t0129_test_f0001|important|已修|改用生产 statusJsonHandler 工厂并补过期 transport 守卫断言|standalone_agent_host.kt:331; BleHogpReadinessAndReconnectTest.kt:506|
|t0129_test_f0002|important|已修|改经 onDescriptorWrite 生产触发并断言 CCCD 值与已连接态|BleHogpReadinessAndReconnectTest.kt:589|
|t0129_test_f0003|important|已修|抽 beforeReconnectHook 生产钩子并断言退让等待|standalone_agent_host.kt:335; StandaloneRuntimeWiringTest.kt:500|
|t0129_test_f0004|important|已修|谓词抽 shouldRetryConnectAfterRefresh 并以配对提示终态断言再次 connectPeripheral|standalone_agent_host.kt:343; StandaloneRuntimeWiringTest.kt:380|
|t0129_test_f0005|important|已修|补当前会话 disconnected 接线断言与过期会话对照|StandaloneRuntimeWiringTest.kt:380|
|t0129_test_f0006|important|已修|注册/注销在 InputManager 对象图层面断言存在性|StandaloneRuntimeWiringTest.kt:560|
|t0129_test_f0007|critical|已修|脱敏 dumpsys 与裁剪截图入仓 device_evidence 并引用|device_evidence/|
|t0129_test_f0008|minor|已修|三阶段确定性结构取代固定 sleep，过期刷新全时序被拒|StandaloneRuntimeWiringTest.kt:380|
|t0129_test_f0009|minor|已修|yield 退让 nudge 恰一次、已挂载零次计数断言|BleHogpReadinessAndReconnectTest.kt:310|
|t0129_test_f0010|minor|已修|新增 SDK33 新签名分发用例|BleHogpReadinessAndReconnectTest.kt:560|

### Round 2 (2026-12-09T21:12:07+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0129_code_f0002|important|已修|入仓 dumpsys 中 bluetoothAddress 真实地址替换为 <redacted>，节点计数证据不变|device_evidence/dumpsys_input\_\*.txt|

测试轴 Round 2 零 finding（PASS）；代码轴 Round 1 的 f0001 已在上表记账，本轮仅新增 f0002。

### Round 3 (2026-12-09T21:12:07+08:00)

Round 3 零 finding：代码轴复核 f0002 已消除（overall PASS），测试轴脱敏不影响结论（PASS）。

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：`:app:testDebugUnitTest` 定向 BleHogpReadinessAndReconnectTest + StandaloneRuntimeWiringTest 共 34 项全部通过（含本轮新增接线用例）；Round1 修复后全量重跑通过
- 黑盒：真机 AC-0006（语音点按收听、输入设备关闭/重开分裂态留证）与确定性设备回归 11/11 PASS；证据见 device_evidence/
- review：Round1 代码轴 PASS / 测试轴 FAIL（10 条已修）→ Round2 测试轴 PASS、代码轴新增 f0002（已脱敏修复）→ Round3 双轴 PASS，overall PASS
- AC 判定：见 task.md 行内打勾（Round1 修复后重新打勾）

### 结果摘要

- 补齐 BLE 状态通知订阅/分发、SMP 退让与 nudge 计数、重连前置钩子与刷新再连、链路转换与输入设备监听、UI 圆点颜色与告警隐藏的接线测试，并抽可测生产 seam（statusJsonHandler/beforeReconnectHook/shouldRetryConnectAfterRefresh）
- 真机留证脱敏入仓 device_evidence/；PointerExecutor provider 经核实已无 fail-open 默认
- 无遗留 finding

### 长期文档闭环

- 已在 `docs/specs/standalone_voice_assistant.md` front matter `tasks` 登记 t0129；`docs/blueprint/testing.md` 补充本 task 测试覆盖条目。
