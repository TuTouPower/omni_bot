---
tid: "t0138"
slug: "dual_peripheral_route_copy_and_protocol_cleanup"
title: "收敛双外设收音路由重复文案与协议细节"
kind: "entry"
created_at: "2026-12-09T15:51:01+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0138_dual_peripheral_route_copy_and_protocol_cleanup"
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

- 2026-12-09T20:48:53+08:00 | promoted: draft -> todo (review_level=full)
- 路由收敛：新增单一 `VoiceRoutingPolicy`（`usePhoneMic` 全组合 + `micBadgeLabel`），宿主/主页/语音对话框/体检/设置页五处改走该策略；NFC 唤醒门保持「已连接或强制手机麦」语义并补测。
- 行为修复：收音源保存改快照保存 + `lastSavedMode` 回滚（不可写/保存失败/快速二次切换三路）并回滚补同步固件字节；连接/重连模式解析加 `voiceSourceModeResolver` 测试接缝（默认读已保存配置）。
- 前台与文案：非待命采集结束 `stopForeground(STOP_FOREGROUND_REMOVE)` + `hide()`，非待命通知改手机麦语义；采集失败文案中性化（不再误报待命服务）。
- 测试补强：策略全组合、设置分组后缀与唤醒行文案、p/a 三真实调用点双模式、NFC 三臂、BOOT 停播报精确计数、GPIO0 8 秒解绑发生点、强制唤醒抑制与断链复位、急停 `stop()` 断言。
- 验证：Python 单测 432 passed、固件会话 140 passed、Gradle 全量 BUILD SUCCESSFUL；模板 contract 415 passed、1 failed 为主仓既存失败（`omni-bot-api` 未登记 registry）。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-09T21:30:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0138_code_f0001|minor|已修|异步保存改快照并以最后已保存模式回滚，快速二次切换不覆盖新选择|src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1678-1710|
|t0138_code_f0002|minor|已修|删除策略迁移后残留的未用 HidMicState import|src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt:39|
|t0138_test_f0001|minor|已修|a 模式在连接/重连/设置三个真实调用点补下发断言|src/app/src/test/java/com/aiou/agent/agent/StandaloneRuntimeWiringTest.kt:769,807；src/app/src/test/java/com/aiou/agent/ui/ReadinessCheckupTest.kt:701|
|t0138_test_f0002|minor|已修|补 NFC 已连接外设臂：板载续听字节且手机麦零调用|src/app/src/test/java/com/aiou/agent/ui/WakeAutoStandbyTest.kt:236|
|t0138_test_f0003|minor|已修|BOOT 停播报断言收紧为 stoppedCount 精确等于 1|src/app/src/test/java/com/aiou/agent/voice/VoiceDialogCoordinatorTest.kt:1091|

### Round 2 (2026-12-09T21:45:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0138_code_f0003|minor|已修|回滚后补同步 lastSavedMode 字节，固件与落盘模式对齐|src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1708-1709|

### Round 3 (2026-12-09T21:52:16+08:00)

Round 3 零 finding（双轴 PASS）。

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：Python 单测 432 passed；固件会话/音频/配对相关 140 passed；Gradle 全量 `:app:testDebugUnitTest :testapp:testDebugUnitTest :testapp:processReleaseMainManifest assembleDebug lintDebug` BUILD SUCCESSFUL；模板 contract 415 passed、1 failed（既存 `omni-bot-api` 未登记 registry，主仓基线同现）
- 黑盒：未执行真机黑盒；8 条 AC 全部由 JVM 单测与固件 host 用例自动覆盖（`task.md` 可测试性声明：全部 AC 可自动测试）
- review：Round 1 双轴 PASS（code 2 minor、test 3 minor 已修）；Round 2 双轴 PASS（code 新增 1 minor 已修）；Round 3 双轴 PASS，阻断 0
- AC 判定：见 `task.md` 行内打勾（AC-0001~AC-0008 全勾）

### 结果摘要

- 单一 `VoiceRoutingPolicy` 收敛五处路由与徽章后缀；收音源保存快照化与最后已保存模式回滚（含快速切换与回滚补同步）。
- 非待命采集结束退出前台并移除通知、通知改手机麦语义；无障碍缺失采集失败文案中性化。
- 测试补强：策略全组合、p/a 三调用点双模式、NFC 三臂、BOOT/GPIO0 与强制模式固件路径、前台服务退出。
- 遗留：无。

### 长期文档闭环

- specs_index: standalone_voice_assistant front matter `tasks` 已登记 `t0138`
