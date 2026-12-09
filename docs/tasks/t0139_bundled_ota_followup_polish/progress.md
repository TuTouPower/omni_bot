---
tid: "t0139"
slug: "bundled_ota_followup_polish"
title: "收敛内置固件升级提示与版本契约细节"
kind: "entry"
created_at: "2026-12-09T19:41:52+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0139_bundled_ota_followup_polish"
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
- 版本契约：Kotlin 内嵌版本正则补 `+` 与 Python 同口径保留 `+build`；`FirmwareVersion.hashCode` 数值段归一，与 `equals`（compareTo）一致。
- 令牌门禁：同步脚本拒绝示例占位与少于 16 字符的短令牌，`--check` 三态（合法/占位/缺失）集成断言。
- 死代码：删除同步脚本未用 `sha256_file`、未赋值工厂接缝 `bundledFirmwareSourceFactory` 及刷新重复分支。
- 异步升级：内置镜像读取移至 IO 线程，预留名额与手动路径互斥；加载失败/加载中取消/空闲中止三路均复位 `otaCancelled`，取消后与空闲中止后均可再次启动。
- 验证：Python 单测 434 passed、Gradle 全量 BUILD SUCCESSFUL；模板 contract 415 passed、1 failed 为主仓既存失败（`omni-bot-api` 未登记 registry）。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-09T22:04:01+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0139_code_f0001|important|已修|加载失败与加载后取消分支均复位 otaCancelled，取消后可再次升级|src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:843,862|
|t0139_test_f0001|important|已修|Python 侧补 +build 同输入保留断言（extract/build_manifest/sync/check）|tests/unit/test_firmware_asset_sync.py:111-124|
|t0139_test_f0002|important|已修|取消用例补第二次启动进入传输断言并修复残留标志|src/app/src/test/java/com/aiou/agent/ui/OtaSettingsUiTest.kt:802-813|

### Round 2 (2026-12-09T22:10:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0139_code_f0002|minor|已修|预留成功即复位中止标志，空闲期中止不污染下次升级|src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:829-830|

### Round 3 (2026-12-09T22:14:07+08:00)

Round 3 零 finding（双轴 PASS）。

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：Python 单测 434 passed；Gradle 全量 `:app:testDebugUnitTest :testapp:testDebugUnitTest :testapp:processReleaseMainManifest assembleDebug lintDebug` BUILD SUCCESSFUL；模板 contract 415 passed、1 failed（既存 `omni-bot-api` 未登记 registry，主仓基线同现）
- 黑盒：未执行真机升级；7 条 AC 全部由 Kotlin 单测与 Python 脚本集成测试自动覆盖（`task.md` 可测试性声明：全部 AC 可自动测试）
- review：Round 1 双轴 FAIL（2 important 同根已修、1 important 已修）；Round 2 双轴 PASS（code 新增 1 minor 已修）；Round 3 双轴 PASS，阻断 0
- AC 判定：见 `task.md` 行内打勾（AC-0001~AC-0007 全勾）

### 结果摘要

- 分组行 UNKNOWN 不再误报已最新；令牌门禁拒绝占位/短令牌且 `--check` 三态锁定；死代码清理。
- `+build` 后缀双端一致（Kotlin 提取保留、Python 清单保留），`FirmwareVersion` equals/hashCode 契约归一。
- 内置镜像异步读取与双路径互斥，中止标志三路复位（含空闲中止与取消后重启）。
- 遗留：无。

### 长期文档闭环

- specs_index: standalone_voice_assistant front matter `tasks` 已登记 `t0139`
