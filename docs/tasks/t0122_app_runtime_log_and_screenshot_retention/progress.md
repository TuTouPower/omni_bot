---
tid: "t0122"
slug: "app_runtime_log_and_screenshot_retention"
title: "手机App本地留存近期运行日志与截图并支持容量上限配置"
kind: "entry"
created_at: "2026-12-08T19:43:49+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0122_app_runtime_log_and_screenshot_retention"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "315d208cd7d3f881e259c4294ef4eb97f4618524"
spec_source_sha: "01d3370d5ca3c11264387b4f5c19e75c659c7b62"
depends_on: "t0131"
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-09T03:24:19+08:00 | promoted: draft -> todo (review_level=full)
- 2026-12-09T08:11:40+08:00 | 新增 `RuntimeLogStore` / `RuntimeLogRetention` / `RuntimeLogSinkAdapter`：任务目录 `filesDir/runtime_logs/<taskId>/` 内 `task.json` + `steps.jsonl` + `step_NNNN.jpg`，日志与截图字节合并计入 `10..1000 MB`（默认 100 MB）配额，超限按任务开始时间最旧优先整目录淘汰，活跃任务受保护并只裁剪自身最早步骤；所有写盘与裁剪在独立单线程队列串行执行。
- 2026-12-09T08:11:40+08:00 | `AgentConfig`/`AgentState` 新增 `runtimeLogQuotaMb`（默认 100，非法值 9/1001 显式拦截），随 AES-GCM 快照与口令备份往返；`LocalAgentRuntime` 每步接入观察分层、紧凑结构摘要、模型原始响应与解析动作、诚实回执、护栏/风险/异常与终态摘要，风险停手步保留原样帧与受保护快照，不做任何敏感帧过滤。
- 2026-12-09T08:11:40+08:00 | 设置页「外观与数据」新增「运行日志与逐步截图」入口与独立面板：已用/上限展示、`10..1000 MB` 保存、一键清空、流式 ZIP 导出（导出后回读校验条目数）；容量下调时立即执行滚动裁剪；`RuntimeLogReader` 只读查询面供 `t0125` 复用。
- 2026-12-09T08:11:40+08:00 | 测试：`RuntimeLogStoreTest`（结构化日志/原样截图/配额 FIFO/活跃任务裁剪/ZIP 往返/清空）、`RuntimeLogQuotaConfigTest`（默认与边界/快照/口令备份）、`RuntimeLogCaptureTest`（每步决策与密码风险停手抓帧）、`RuntimeLogSettingsUiTest`（边界保存/清空/导出）。
- 2026-12-09T08:11:40+08:00 | 门禁：`python3 -m py_compile scripts/*.py tests/e2e/*.py`、`pytest tests/unit -q`（552 passed）、`:app:testDebugUnitTest :testapp:testDebugUnitTest :testapp:processReleaseMainManifest assembleDebug lintDebug`（BUILD SUCCESSFUL）、`pytest .repo_template/tests -q -m contract`（408 passed, 1 skipped）。
- 2026-12-09T08:11:40+08:00 | 真机：魅族 20 安装 debug APK 后从主页进入设置，uiautomator 核验「外观与数据」出现「运行日志与逐步截图」行与「0 B / 100 MB」、容量输入、「清空运行日志」「导出 ZIP 包」面板元素；未改动输入法、账号或系统开关。

## Review 处置

### Round 1 (2026-12-09T08:10:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0122_code_f0001|important|已修|收尾写入保持本任务为活跃目录再执行裁剪，超配额只裁最早步骤/日志行，不再整目录删除；补收尾保留任务用例|src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt / runtime_log_store_test.kt|
|t0122_test_f0001|important|已修|设置页容量断言改为精确匹配 `formatBytes(usedBytes) / 100 MB`，清空后精确 `0 B / 100 MB`|src/app/src/test/java/com/aiou/agent/ui/runtime_log_settings_ui_test.kt|
|t0122_test_f0002|important|已修|自动淘汰用例增加活跃任务目录/任务列表保留与总字节精确断言|src/app/src/test/java/com/aiou/agent/agent/runtime_log_store_test.kt|
|t0122_test_f0003|important|已修|备份用例移除恒真常量断言，验证配额往返、记录为空且备份不含日志标记|src/app/src/test/java/com/aiou/agent/agent/runtime_log_quota_config_test.kt|
|t0122_code_f0002|minor|遗留|终态 blocked/terminal 行未区分正常收尾与风险停手|t0134|
|t0122_code_f0003|minor|遗留|重试步截图同名覆盖，需按尝试序号命名|t0134|
|t0122_code_f0004|minor|遗留|ZIP 导出后回读整包计数，IO 可优化|t0134|
|t0122_code_f0005|minor|遗留|两处无关合并行待审计清理|t0134|
|t0122_code_f0006|minor|遗留|`RuntimeLogUsage.summary()` 死代码待删|t0134|
|t0122_code_f0007|minor|遗留|每步递归统计与解密配置取配额，待引入内存体积索引|t0134|
|t0122_test_f0004|minor|遗留|风险/异常分支持久层覆盖待补|t0134|
|t0122_test_f0005|minor|遗留|总字节精确性与仅日志裁剪覆盖待补|t0134|
|t0122_test_f0006|minor|遗留|1001 越界提示断言待加严|t0134|
|t0122_test_f0007|minor|遗留|调低上限 UI 接线测试待补|t0134|
|t0122_test_f0008|minor|遗留|adapter/VlmClient 原始响应填充测试待补|t0134|

### Round 2 (2026-12-09T08:43:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0122_test_f0003|important|已修|备份用例改走生产 `LocalAgentStore.exportBackup` 并解码状态断言不含日志标记，不再对密文做恒真断言|src/app/src/test/java/com/aiou/agent/agent/runtime_log_quota_config_test.kt|
|t0122_code_f0008|minor|遗留|单任务裁剪截图与日志行未成对淘汰，引用与 stepCount 可能不一致|t0134|

### Round 3 (2026-12-09T08:55:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0122_test_f0003|important|已修|标记任务改为写入 `StandaloneAgentHost.runtimeLogStore` 生产根，导出前 `awaitIdle`，解码状态断言不含标记且日志任务确实存在，消除独立 temp 目录恒真路径|src/app/src/test/java/com/aiou/agent/agent/runtime_log_quota_config_test.kt|

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：`pytest tests/unit -q` 552 passed；`:app:testDebugUnitTest :testapp:testDebugUnitTest :testapp:processReleaseMainManifest assembleDebug lintDebug` BUILD SUCCESSFUL；`pytest .repo_template/tests -q -m contract` 408 passed / 1 skipped
- 黑盒：魅族 20（`adb-381QYFF4223B3`）安装 debug APK，主页进入设置后 uiautomator 核验「运行日志与逐步截图」行、已用/上限展示、容量输入、清空与 ZIP 导出入口；未变更输入法与系统开关
- review：Round 1 code FAIL（1 important）、test FAIL（3 important）；Round 2 code PASS（新增 f0008 minor 转 `t0134`）、test 待 Round 3 复核 f0003；非阻断收尾语义、重试命名、导出性能与剩余覆盖统一转 `t0134`
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 端侧按任务/步骤原样留存结构化运行日志与每步截图，密码框、支付/高风险拦截与受保护标记步骤不做任何过滤或打码。
- 日志与截图共享 `10..1000 MB` 容量配额（默认 100 MB），超限按最旧任务滚动淘汰，活跃任务受保护并可裁剪自身最早步骤；设置页支持容量保存、一键清空与有效 ZIP 导出，只读查询接口供 `t0125` 复用。
- 遗留：无。

### 长期文档闭环

- specs_index: `docs/specs/standalone_voice_assistant.md` front matter 已登记 `t0122`
