---
tid: "t0128"
slug: "remove_mac_screen_sharing_debug_entry"
title: "移除电脑画面共享与双轨编排并迁移靶场回归至端侧开放 API"
kind: "entry"
created_at: "2026-12-08T22:53:33+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0128_remove_mac_screen_sharing_debug_entry"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "823737c69223341759bfba51d5548c6a57b22253"
spec_source_sha: "01d3370d5ca3c11264387b4f5c19e75c659c7b62"
depends_on: "t0120"
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-09T03:24:19+08:00 | promoted: draft -> todo (review_level=full)
- 2026-12-09T13:08:33+08:00 | 删除端侧 Mac 推流链路：`ReceiverPairing`、`FrameThrottlePolicy`、`SharingStatusFormatter`、`ReconnectBackoffPolicy`、`MAC_SHARE` 待命态、`encodeBitmapForMacShare`、配对导入与 `--ez open_debug_share` 路由；`LocalAgentStore` 停写 `pairing` 并一次性清理退役 `screen_receiver` 偏好；硬急停改为「运行守护 → 硬急停与紧急释放」保留设置页入口。
- 2026-12-09T13:08:33+08:00 | 删除 `screen_receiver.py`、`agent_runtime*.py`、`chinese_input.py`、`e2e_agent.py`、`mock_hid_bridge.py` 及对应离线测试；`hid_client.py` 自持 `load_properties`，确定性回归改由 `device_adb.py` 提供 ADB 设备访问。
- 2026-12-09T13:08:33+08:00 | `run_regression.py` 迁到端侧开放 API：`adb forward` 或 `--api-url`、Bearer Token、强制 `DEV_TEST`、任务提交/轮询/超时急停、恢复原运行模式与执行上限、任务日志解析五项指标。状态验证图快照改走 `/v1/observation` 可见文本，避免 `uiautomator dump` 的 UiAutomation 抢占导致无障碍窗口瞬时为空；内置图同时兼容资源 ID 与文本判据。
- 2026-12-09T13:08:33+08:00 | 全量门禁通过：`py_compile`、`pytest tests/unit`（403）、Gradle `:app`/`:testapp` 单测、release 清单、`assembleDebug`、`lintDebug`、模板 contract（408+1 skip）。
- 2026-12-09T13:08:33+08:00 | 真机（`adb-381QYFF4223B3-0zCFN2._adb-tls-connect._tcp`）验证：`test_testapp.py` 11/11；默认种子模型回归通过（7 步，验证图全满足，五项指标正常输出）；`--seed 2026` 通过（12 步）。`--seed 20261209` 在第 6 步被端侧「检测到密码输入框」停手，验证图无缺失节点，属模型路径触发风险拦截，未在本次任务改动范围。回归结束均恢复 `DAILY`、`STEPS`、`max_steps=256`；测试后关闭开放 API、保持风险拦截开启并移除 `adb forward`。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-09T12:40:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0128_code_f0001|important|已修|README 恢复「配件拉起与自动待命」整节（NFC/USB/待命/胶囊），`testing.md` 删除已失效的「Mac 长边编码」覆盖描述，architecture 修正「；。」|README.md / docs/blueprint/testing.md / docs/blueprint/architecture.md|
|t0128_code_f0002|minor|遗留|待命通知不可达共享分支与未使用 `show()` 待清理|t0137|
|t0128_code_f0003|minor|遗留|退役残留 fixture/路径注入/零调用函数待清理|t0137|
|t0128_code_f0004|minor|遗留|ADR/文档残留小问题随死代码清理一并处理|t0137|
|t0128_test_f0001|critical|已修|反射断言改按方法名片段匹配 `startSharing`/`encodeBitmapForMacShare`/`savePairing`/`loadPairing`，Kotlin internal 改名不再恒真|src/app/src/test/java/com/aiou/agent/agent/MacScreenSharingRemovalTest.kt|
|t0128_test_f0002|important|已修|恢复并补 `DeviceAdb.input_text` 非测试 App 拒绝与测试 App 放行用例|tests/unit/test_adb_common.py|
|t0128_test_f0003|important|已修|恢复截图回调测试，覆盖 inactive 与转换失败均关闭 HardwareBuffer|src/app/src/test/java/com/aiou/agent/service/ScreenshotCallbackTest.kt|
|t0128_test_f0004|minor|遗留|api audit/runtime log 用例名不副实与重复断言|t0137|
|t0128_test_f0005|minor|遗留|主页硬急停入口级测试缺口|t0137|
|t0128_test_f0006|minor|遗留|Token/健康检查/`adb forward` 覆盖缺口|t0137|
|t0128_test_f0007|minor|遗留|`test_adb_common.py` 重复断言行|t0137|
|t0128_test_f0008|minor|遗留|testing.md 已修正；其余测试命名/覆盖问题随 t0137 收敛|t0137|

### Round 2 (2026-12-09T12:55:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0128_code_f0005|important|已修|architecture 明确删除快照中的「调试配对」，与删除 `AgentState.pairing`/`ReceiverPairing`/配对读写一致|docs/blueprint/architecture.md|
|t0128_code_f0006|minor|遗留|`test_testapp.py` 无消费者的 `scripts/` 路径注入与 host 注释「调试配对」残留随死代码清理|t0137|

无 finding 时写“Round N 零 finding”。

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：`python3 -m py_compile scripts/*.py tests/e2e/*.py`、`pytest tests/unit -q`（403 passed）、Gradle 全量门禁与 `pytest .repo_template/tests -q -m contract`（408 passed, 1 skipped）全绿
- 黑盒：`tests/e2e/test_testapp.py` 11/11；开放 API 模型回归默认种子与 `--seed 2026` 均通过并输出五项指标
- review：Round 1 code FAIL（README/testing 文档）、test FAIL（反射断言恒真等）；Round 2 code FAIL（architecture 快照仍写调试配对，已修）、test PASS；剩余死代码与测试缺口转 `t0137`；Round 3 复核中
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 已移除电脑画面共享、Mac 接收端与双轨 Python 编排，硬急停与端侧独立运行能力保留；模型回归统一经端侧开放 API 驱动真实 `LocalAgentRuntime`。
- 遗留：`--seed 20261209` 在测试靶场触发端侧密码框风险停手，建议后续以独立 task 复核模型路径与风险判定；不影响已验证的默认种子与 `--seed 2026`。

### 长期文档闭环

- specs_index: `docs/specs/standalone_voice_assistant.md` front matter `tasks` 已登记 `t0128`。
- blueprint: `architecture.md` / `domain.md` / `testing.md` 与 `README.md` 已同步端侧开放 API 回归与硬急停入口。
- 无新增正式 spike；无 findings 需要新建。
