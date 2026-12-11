---
tid: "t0179"
slug: "minimal_panel_bluetooth_preflight_missing"
title: "双模式必选前置提示补齐（蓝牙、防电量优化与通知）"
kind: "bug"
created_at: "2026-12-12T02:40:14+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0179_minimal_panel_bluetooth_preflight_missing"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "fc5e0c8da7d27ed0ba716ec8fa6c3cd7f83bb753"
spec_source_sha: "ff5d30e269b1d79c59452d060c96a467d8df2132"
depends_on: "t0182"
conflicts_with: "t0180,t0181"
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-12T03:07:01+08:00 | promoted: draft -> todo (review_level=full)
- 2026-12-12 | 实现：极简面板新增蓝牙前置分级状态（纯函数 `bluetoothPreflightState` 与前置动作按钮），按蓝牙开关→权限→定位服务优先级呈现并直达对应设置/授权，就绪后才展示扫码/选板；全功能体检新增蓝牙开关、扫描权限并入蓝牙权限条目、系统定位服务条目与忽略电池优化条目，`ReadinessCollector` 同步采集四项新输入；`QuickFixAction` 新增定位/电池优化两动作并在主页、设置页与聊天告警条三处分发。
- 2026-12-12 | 待命解耦：`startStandaloneStandby()` 移除通知硬拦截，未授权时仍进入待命且状态文案保留未授权提示；同步移除服务连接、屏幕唤醒、开机恢复、主页静默/自动待命与手动待命、设置页待命按钮五处通知门；通知条目保留报错持续提醒，但退出 `firstBlockerForLaunch` 阻断候选。
- 2026-12-12 | 测试与环境：新增体检纯评估、极简面板三态 UI 与待命不授权服务用例；全量单测曾因新增方法级 SDK30 沙箱致测试堆 OOM，改为输入字段 `bluetoothLocationRelevant` 后整套通过。
- 2026-12-12 | Round 1 双路 review FAIL 后修复：已待命时授权通知经 `refreshStandbyMessage()` 当场恢复正常文案（主页通知回调与静默恢复路径调用，服务单测覆盖禁用→授权→文案恢复）；发送任务路径改走 bonding 双权限并在放行前复核阻断；删除两条死回调字段与单权限旧回调；极简外设前置渲染抽为独立 helper；新增定位服务提供者测试接缝补面板定位形态 UI 用例，修复动作补意图级断言；AC 打勾全部撤回后重验再打勾。
- 2026-12-12 | AC-0007 真机走查：MEIZU 20 上以 pm revoke/grant 双向验证缺蓝牙权限形态（面板显示缺权文案与授权按钮、配对行隐藏，授予后恢复就绪），svc bluetooth disable/enable 双向验证蓝牙关闭形态（面板显示未开启文案与去开启蓝牙入口，恢复后 bluetooth_on=1 且就绪路径回归）；定位形态在该机 Android 16 属豁免分支（API 31+ 不依赖定位服务），由提供者驱动的 API30 等价 UI 用例覆盖。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-12T04:41:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0179_code_f0001|important|已修|新增 refreshStandbyMessage，已待命授权后文案当场恢复，服务单测覆盖禁用→授权→恢复|src/app/src/main/java/com/obot/app/service/ObotAccessibilityService.kt|
|t0179_code_f0002|important|已修|真机补走查三形态并当场还原（权限 revoke/grant、蓝牙 disable/enable），定位形态在 Android 16 豁免由提供者 UI 用例覆盖|progress.md 黑盒行；src/app/src/test/java/com/obot/app/ui/bridge_home_ui_test.kt|
|t0179_code_f0003|minor|已修|发送任务路径改走 bonding 双权限，回调放行前复核 firstBlocker 已清除|src/app/src/main/java/com/obot/app/ui/MainActivity.kt|
|t0179_code_f0004|minor|已修|删除 pendingAutoStandby/pendingStandaloneStart 字段与回调分支，及无调用单权限旧回调|src/app/src/main/java/com/obot/app/ui/MainActivity.kt|
|t0179_code_f0005|minor|已修|外设前置渲染抽为 renderBluetoothPreflight 独立 helper|src/app/src/main/java/com/obot/app/ui/bridge_home_activity.kt|
|t0179_test_f0001|important|已修|定位提供者接缝驱动面板定位形态 UI 用例（文案/按钮/配对隐藏/意图）|src/app/src/test/java/com/obot/app/ui/bridge_home_ui_test.kt|
|t0179_test_f0002|minor|已修|待命用例补授权后正常文案精确断言|src/app/src/test/java/com/obot/app/ui/StandaloneStandbyUiTest.kt|
|t0179_test_f0003|minor|已修|电池优化与定位修复动作补意图级断言|src/app/src/test/java/com/obot/app/ui/ReadinessCheckupTest.kt|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：`test_cmd` 全量通过（`pytest tests/unit` 483 passed、Gradle standalone assemble/packageStandaloneRelease/testStandaloneDebugUnitTest 全套 867 项/lint 通过且 APK 结构门禁通过、模板契约测试 416 passed）
- 黑盒：MEIZU 20 安装新 Debug APK 后极简面板真机走查三形态：就绪路径展示扫码/选板，pm revoke 蓝牙权限显示缺权文案与授权按钮、grant 后恢复，svc bluetooth disable 显示未开启文案与去开启蓝牙入口、enable 后恢复（bluetooth_on 回 1）；定位形态在该机 Android 16 豁免，由提供者 UI 用例覆盖；确定性设备回归 `test_testapp.py` 11/11 通过
- review：full 双路 Round 2 均 PASS（Round 1 八条 finding 已修并由复审逐条核实消除；整套单测单 worker 累积堆溢出卡死，改分片 8 包全量复验通过）
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 双模式必选前置补齐：极简面板蓝牙前置分级提示与直达入口、全功能体检新增四项采集与条目、通知由硬阻断改为持续提醒且待命不再被通知门卡住。

### 长期文档闭环

- 在 active spec 的 front matter `tasks` 清单中登记当前 tid（`task.py specs --json`）：`docs/specs/standalone_voice_assistant.md` 已登记 t0179 并新增必选前置四项条目；`docs/blueprint/testing.md` 日常门禁结论段已补 t0179 结论。
