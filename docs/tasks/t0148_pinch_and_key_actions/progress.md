---
tid: "t0148"
slug: "pinch_and_key_actions"
title: "双指捏合、双击、精准拖拽手势与系统功能键补齐"
kind: "entry"
created_at: "2026-12-09T23:44:57+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0148_pinch_and_key_actions"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "86dd9cfa094e7f98517325a9fddd7076ef1ab3cb"
spec_source_sha: "c1162b674302a96b631e29d1e91d0ceaf6f8c19d"
depends_on: "t0147,t0152"
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 固件：`protocol.h` 新增 `pinch CX CY HALF_START HALF_END DUR` 与 `drag X1 Y1 X2 Y2 [PREHOLD] [DUR]`（Command.values 扩至 6）；`routing.h` 两者列绝对路径专用，`ble_rel` 回 `err absolute commands require absolute mode` 零报告。USB AbsMouse 与 BLE BleTouch 描述符各加第二 Finger 集合，触控报告扩为双槽 MT-B 13 字节（单触 Contact Count 1/0）；pinch 双指对称插值、坐标钳制、reset 中断双指释放；drag 单会话驻留→匀速移动→释放全程 Tip=1。
- App：新增 `AgentAction.Pinch/DoubleTap/Drag` 与错误码 `ACTION_UNSUPPORTED`；`PointerExecutor` 实现 pinch（abs 分派、`ble_rel` 与旧固件 `unknown command` 均类型化拒绝）、double_tap（双击+急停轮询）、drag（abs 固件命令 / rel 本地 press→驻留→分段 move→release）；`PeripheralActuator.handleKey` 新增 recents/notifications/power（`AiOuAccessibilityService.performGlobalAction`）、volume_up/down（`stepMediaVolume` 步进+回读）；API 新增三路由并登记 `ROUTE_SPECS`，技能文档同步；护栏分类与区域判定覆盖新动作。
- 固件资产：双档构建（16M 带口令 1244448B / 通用 4M 带口令 787776B）并 sync 入 APK 资产（gitignore 生成物，与既有口径一致；主仓构建产物需在合并后由主仓全量构建刷新，见收尾注记）。
- 真板：空口令 generic-4M 分段直写（保留 NVS）四段 Hash verified；CDC 裸 hello 下 pinch 入/出、drag 均 ok、ota_info valid。手机 API 实测五键：音量 30→34→30、recents 前台切 QuickstepLauncher、通知栏展开（截图本地核验后删除不归档）、power 后 mWakefulness=Awake→Dozing、WAKEUP 恢复 Awake。无障碍服务测试前已启用，未改任何用户设置；power 测试后手机停留在安全锁屏（指纹/PIN），滑解锁与 dismiss-keyguard 均不可达，待用户指纹解锁——wireless ADB/API 不受影响。
- 偏差：testapp 画板手势观察在当前布线不可达（板 HID 落点 Mac、BLE 广播抑制），AC-0004 已就地修订，testapp 实测承接 t0164（t0164 晋升 todo 时并入该实测范围；本 task 不改他 task 核心资产）。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-10T22:50:00+08:00)

code 轴 FAIL（描述符 Usage Page critical、契约清单 important、音量上限 minor），test 轴 FAIL（usb_touch 迁移未完成、契约清单未关闭）。描述符修复后双档固件已重建+资产同步+真板重刷复验 ok；usb_touch 13 字节迁移于审查期间已完成。全部修复待 Round 2 复核。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0148_code_f0001|critical|已修|第二 Finger 前补 Usage Page(Digitizers) 重置，双描述符同步|`abs_mouse.h`、`ble_hid.h`、`test_firmware_usb_touch.py`|
|t0148_code_f0002|important|已修|未知契约清单改写为关闭结论+替代证据+承接 t0164，可测试性声明同步|`task.md`|
|t0148_code_f0003|minor|已修|音量达上限/下限未变化时回类型化失败而非假成功|`peripheral_actuator.kt`、`peripheral_key_actions_test.kt`|
|t0148_test_f0001|important|已修|usb_touch 全量迁移双槽 13 字节/104 位与 Contact Count 新语义（down=1/up=0）|`test_firmware_usb_touch.py`|
|t0148_test_f0002|important|已修|同 code_f0002 契约清单关闭|`task.md`|

### Round 2 (2026-12-10T23:00:00+08:00)

code/test 双审均 PASS（test 新增 minor f0003：BLE 描述符页重置缺宿主断言，已补 session_cases 场景待 Round 3 终核）。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0148_test_f0003|minor|已修|新增 dual_ble_report_map_dual_finger_pages 场景断言双 Finger 页重置与双 Tip Switch|`session_cases.cpp`、`test_firmware_ble_touch.py`|

### Round 3 (2026-12-10T23:05:00+08:00)

code/test 双审均 PASS，零新 finding。Round 1–2 全部 finding（code f0001–f0003、test f0001–f0003）已消除闭环。

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足（AC-0004 含偏差登记修订，见下）
- 测试：全量门禁最终代码复跑 exit 0：Python 476 passed；双变体 JVM 单测零失败（含新增 PinchDragExecutorTest、PeripheralKeyActionsTest 与 API 新路由用例）；lint、双变体 assemble 与 packageBridgeRelease、模板 contract 416 passed/1 skipped 通过。
- 黑盒：真板 CDC 空口令 pinch 入/出 + drag 回 ok 且 ota_info valid；手机 API 五键实测生效（音量回读、recents 前台、通知栏展开、power 锁屏 engaged）；testapp 画板观察因布线不可达登记偏差承接 t0164。证据见 `evidence/device_verify.json`。
- review：Round 3 双审 PASS（code/test 均零新 finding）。Round 1 code 轴 critical 描述符缺陷（第二 Finger Usage Page）已修复并双档重建重刷复验，important 契约关闭与音量上限语义、test 轴 usb_touch 迁移与 BLE 双页断言均闭环。
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 固件双触点 pinch（双槽 MT-B 描述符+对称插值+钳制+中断释放）与连续按压 drag 落地，`ble_rel` 类型化拒绝；App 新增三动作与三 API 路由，旧固件/相对路径 pinch 类型化 `ACTION_UNSUPPORTED`；五项系统键经无障碍全局动作与音量回读分派。
- 偏差：testapp 手势观察承接 t0164；手机 power 实测后停留在安全锁屏待用户指纹解锁（已如实登记，无用户设置被改动）。
- 注：APK 内置固件资产为 gitignore 生成物，本工作区已按新构建 sync；主仓 `build/` 旧产物在合并后需由主仓全量构建刷新。
- 遗留：t0164（脱离 USB 广播/加密链路/testapp 手势补验）。

### 长期文档闭环

在 active spec 的 front matter `tasks` 清单中登记当前 tid（`task.py specs --json`）；无长期 spec 变更时写 `- specs_index: not_applicable: 具体原因`。正式 spike 须有 report、现存 finding、采纳结论、后续 tid 或无需后续理由；finish 会检查这些引用。
