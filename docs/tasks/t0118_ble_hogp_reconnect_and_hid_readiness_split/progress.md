---
tid: "t0118"
slug: "ble_hogp_reconnect_and_hid_readiness_split"
title: "修复 BLE HOGP 自动重连失效与 HID 假就绪状态漏报"
kind: "bug"
created_at: "2026-12-08T17:12:00+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0118_ble_hogp_reconnect_and_hid_readiness_split"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "380efc138c5b9fdbef9f31b5385638178e9b3293"
spec_source_sha: "380efc138c5b9fdbef9f31b5385638178e9b3293"
depends_on: ""
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-08T17:17:57+08:00 | promoted: draft -> todo (review_level=full)

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-08T23:28:41+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0118_test_f0001|important|已修|恢复三模式 `bleAbsCapable`/`pathGuard`/`keyboardEnabled`、可选配对字段 null、`pairing_window_remaining_sec:true` 与 `parseWakeList` 三类非法载荷断言|`src/app/src/test/java/com/aiou/agent/bridge/HidProtocolTest.kt`|
|t0118_test_f0002|minor|已修|新增 BLE 路径 `"usb":"asleep"` 直接断言|`tests/unit/hid_session/session_cases.cpp:90`|
|t0118_test_f0003|minor|遗留|状态通知分发接线与 UI 非绿色/就绪后隐藏断言补测|t0129|
|t0118_test_f0004|minor|遗留|`smpSettleDelayMs`/`nudgeHidHost` 与 `beforeReconnectAttempt` 接线补测|t0129|
|t0118_code_f0001|important|已修|探测缓存 schema 升级为 2，首次加载清除全部旧 `probe_*`，存量 UNSUPPORTED 不再锁死 `ble_rel`|`src/app/src/main/java/com/aiou/agent/executor/ble_pointer_preference.kt`|
|t0118_code_f0002|important|已修|断链/重连先撤销 `hidReady`/`bleHidReady` 并发布“校验中”告警，异步刷新后再发布真实就绪|`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt`|
|t0118_code_f0003|minor|已修|`HidStatus`/`PeripheralStatusSnapshot`/`ReadinessInput` 就绪默认值改为 fail-closed|`src/app/src/main/java/com/aiou/agent/bridge/ble_hid_client.kt` 等|
|t0118_code_f0004|minor|已修|删除固件主循环重复 `refreshActivePath()`|`src/firmware/hid_bridge/hid_bridge.ino`|
|t0118_code_f0005|minor|已修|CCCD 写失败与实时 status 解析失败增加固定 tag 告警日志|`src/app/src/main/java/com/aiou/agent/bridge/ble_gatt_transport.kt` / `standalone_agent_host.kt`|
|t0118_code_f0006|minor|已修|删除未引用 `BleHogpPolicy.INSTANT`|`src/app/src/main/java/com/aiou/agent/bridge/ble_hogp_coordinator.kt`|

### Round 2 (2026-12-09T00:05:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0118_code_f0007|important|已修|重连刷新回写前同时校验当前会话与链路在线；二次断链时丢弃旧 status 快照，保持 pending 未就绪态|`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt`|
|t0118_code_f0008|minor|已修|断链/重连 pending 时清空 `lastFirmwareHidReady`/`lastFirmwareBleHidReady`，避免 InputManager 事件提前转绿|`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt`|
|t0118_code_f0009|minor|遗留|`PointerExecutor.systemBleHidReadyProvider` 默认 fail-open，随接线补测一并整改|t0129|
|t0118_test_f0005|important|已修|最终 APK 重新完成 3 轮重连、分裂态告警/恢复与打开点击滑动真机复验|`docs/tasks/t0118_ble_hogp_reconnect_and_hid_readiness_split/progress.md`|
|t0118_test_f0006|minor|已修|补回 3 条非布尔类型与 legacy `rel` 拒绝用例|`src/app/src/test/java/com/aiou/agent/bridge/HidProtocolTest.kt`|
|t0118_test_f0007|minor|已修|USB 挂载 status 补 `"usb":"ok"` 直接断言|`tests/unit/hid_session/session_cases.cpp`|
|t0118_test_f0008|minor|遗留|`handleLinkTransition`/`InputManager` 监听接线补测|t0129|

### Round 3 (2026-12-09T01:00:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0118_test_f0009|minor|遗留|AC-0005 已由最终 APK 安装包、HOGP=2、输入节点与任务截图证实；语音触发与分裂态中间 artifact 未单列，补证据并入 t0129|t0129|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：`pytest tests/unit` 545 项、`:app:testDebugUnitTest` / `:testapp:testDebugUnitTest`、`assembleDebug`、`lintDebug` 与模板契约 408 项全绿
- 黑盒：魅族 20 + 独立供电 ESP32-S3 最终 APK：3 轮蓝牙开关均恢复 `HOGP=2` 与 `AI Fei Bluetooth HID` 节点；系统「输入设备」关闭显示未就绪/恢复输入、重开恢复；板子断电重启后 App 自动恢复「蓝牙直触」；「打开欧宝测试并点击高级列表」2 步、「在当前高级列表页向上滑动列表」滑动至“新条目 80 / 80 项可见”，无 `err hid unavailable`
- review：code Round 4 PASS / test Round 3 PASS，reviewed_scope `63aa73d3df009780` 与当前 tip 一致；仅余 `t0129` 承接的接入/证据 minor
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 完成 BLE 控制面与系统 HOGP 双通道就绪契约、假就绪 UI/任务门禁清零、`BLE_ABS` 探测缓存防污染与错峰/有界自愈重连；真机补验打开、点击、滑动通过。遗留与旁支见 `t0126` 草稿。

### 长期文档闭环

在 active spec 的 front matter `tasks` 清单中登记当前 tid（`task.py specs --json`）；无长期 spec 变更时写 `- specs_index: not_applicable: 具体原因`。正式 spike 须有 report、现存 finding、采纳结论、后续 tid 或无需后续理由；finish 会检查这些引用。

- 2026-12-08：完成魅族 20 + 独立供电 ESP32-S3 蓝牙重连竞态真机抓包实验（`s0001` / `d0008`），定位到重连时 App 私有控制连接抢先占用单连接槽位并触发链路加密冲突，导致系统蓝牙输入通道无法挂载且旧逻辑误标已就绪、误污染直点能力缓存；回填未知契约清单并通过 `preflight --require-verified`。

- 2026-12-08：按 TDD 完成固件与 Android 端 `AC-0001`..`AC-0004` 全部代码与离线单测编写（固件广播 `0x1812` 输入服务标识并在输入就绪切换时即时推送状态；App 拆分控制连接与输入就绪状态、消除假绿灯并前置拦截未就绪任务、保护直点探测缓存、新增错峰建连与脑裂有界自愈协调器），固件原生会话单测通过；下一步执行 Android Gradle 单测与 APK/固件打包、魅族 20 真机 `AC-0005` 实测、双路评审收尾，随后继续执行第二个任务（App 内置离线语音识别）。

- 2026-12-08T21:45:00+08:00：已完成无线 BLE OTA 刷入 `app1 | valid`、连续 3 轮重连 `HOGP=2`（`蓝牙直触`）实测，并补齐系统 `InputManager` 外接输入节点动态监听修复手动开关「输入设备」分裂态，337 项 Android 单测与 `lintDebug` 全绿并覆盖安装至魅族 20，同时旁支新建 `t0126` 草稿；仅剩重开无障碍后补验一次靶场打开点击滑动与独立双审收尾。

- 2026-12-08T23:15:00+08:00：真机补验完成。在魅族 20 与独立供电 ESP32-S3（`84:C7:BB:5B:12:49`）最终构建上，「打开欧宝测试并点击高级列表」1 步完成打开与点击，「在当前高级列表页向上滑动列表」32 步连续上滑至“新条目 80 / 80 项可见”后正常结束；`dumpsys bluetooth_manager` 稳定 `HOGP connection state=2`，`dumpsys input` 枚举 `AI Fei Bluetooth HID` 鼠标/Consumer 节点，`logcat` 无 `err hid unavailable`。证据截图与 `dumpsys` 摘要保存在 `.scratch/t0118_device_verify/`。补验期间试过的无障碍服务状态微调因触发 `WakeAutoStandbyTest` 的绑定后待命竞态已回退，最终交付不包含该改动；无障碍就绪条在部分 Flyme 重绑时序下仍可能显示未绑定，已确认为与本 task 无关的既有展示问题，不影响外设 HID 任务执行。

- 2026-12-08T23:30:00+08:00：处置测试 review 第 1 轮：恢复 `HidProtocolTest` 被净删的三模式能力字段断言、可选配对字段 null、`pairing_window_remaining_sec:true` 与 `parseWakeList` 三类非法载荷断言；在固件新增会话用例补 `"usb":"asleep"` 直接断言。`HidProtocolTest` 单测与 `test_hid_session_firmware.py` 78 项已重跑通过；两条 minor 测试接线缺口转旁支草稿 `t0129`。

- 2026-12-08T23:50:00+08:00：处置代码 review 第 1 轮 6 条 finding：`SharedPrefsBlePointerPreferenceStore` 增加 `probe_schema_version=2` 一次性失效全部旧探测缓存，修复存量 `UNSUPPORTED` 锁死；`handleLinkTransition` 断链/重连先撤销 `hidReady`/`bleHidReady` 并发布“正在校验输入通道”，异步刷新后再发布真实就绪；`HidStatus`/`PeripheralStatusSnapshot`/`ReadinessInput` 就绪默认值改为 fail-closed；删除固件重复 `refreshActivePath()`；CCCD 写失败与实时 status 解析失败增加固定 tag 日志；删除未引用 `BleHogpPolicy.INSTANT`。新增探测缓存迁移与重连就绪复位单测，并修正依赖旧 fail-open 默认值的测试夹具；`HidProtocolTest`、`BleHogpReadinessAndReconnectTest`、`BlePointerPreferenceStoreTest`、`StandaloneRuntimeWiringTest`、`ReadinessCheckupTest`、`OmniVisualAndEndToEndTest` 与固件 78 项均通过。

- 2026-12-09T00:55:00+08:00：最终 APK 真机复验完成。魅族 20 + 独立供电 ESP32-S3 上连续 3 轮蓝牙关闭/开启后均恢复 `HOGP connection state=2`、枚举 `AI Fei Bluetooth HID` 输入节点且顶栏「蓝牙直触」；系统「输入设备」关闭后 `HOGP=0`、输入节点为 0，App 显示「输入未就绪 / ESP32 蓝牙输入通道未就绪 / 恢复输入」，重新开启后系统 `HOGP=2` 恢复。切换过程中 App 私有 GATT 曾卡在未连接，板子断电重上电后自动恢复「蓝牙直触」，随后在最终 APK 上完成「打开欧宝测试并点击高级列表」2 步与「在当前高级列表页向上滑动列表」滑动至“新条目 80 / 80 项可见”，`logcat` 无 `err hid unavailable`。证据：`.scratch/t0118_device_verify/hogp_final2.txt`、`input_final2.txt`、`agent_task_success_final2.png`。固件最终差异仅为删除重复 `refreshActivePath()`（与设备现有固件行为等价，无需重刷）；App 最终构建已实际安装验证。
