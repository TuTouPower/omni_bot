---
tid: "t0137"
slug: "firmware_removal_dead_code_and_test_gaps"
title: "清理共享移除残留死代码并补齐硬急停/API 测试缺口"
kind: "entry"
created_at: "2026-12-09T13:39:33+08:00"
status: "done"
delivery_mode: "direct"
resolution: ""
branch: ""
worktree: ""
review_level: ""
review_limit: "5"
verify_limit: "5"
diff_anchor: ""
spec_source_sha: ""
depends_on: ""
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 基线复现（`.scratch/t0137_repro.py`，不入库）：12 项死代码/测试缺口全部在位；修复后全部转 absent。
- 范围删减：待命通知「欧宝画面共享已开启」分支前提失效——当前经 `AiOuAccessibilityService.setMicrophoneForeground`（非待命收音，`standbyMode != STANDALONE` 时传 `false`）真实可达，与 t0138 的 `t0127_code_f0017` 同一行为面，本 task 不触碰该分支与文案，留 t0138 处理；`SharingNotification.show()` 零调用部分仍按本 task 删除。
- 死代码删除：`share_test_cert.pem` 孤儿 fixture、`adb_common.py` 的 scripts 路径注入（`tests/conftest.py` 已统一注入，运行脚本自带路径）、`DeviceAdb.installed_version/is_unlocked`、`OpenApiClient.stop_task`（均经 `git grep` 核实零调用；本地忽略的 `.scratch/task_run_device_gate.py` 已改用 `screen_state().unlocked`）。
- 测试修复：`MacScreenSharingRemovalTest` 虚假用例改为真实断言——`ApiAuditLog` 落盘一行断言 method/path/status 且无 `pairing`，`RuntimeLogStore.beginTask` 的 `steps.jsonl` 首行断言 kind 且无 `pairing`；`StandaloneStandbyUiTest` 新增主页 `btnMainHardStop` 入口用例（hub 取消回调 + `isStopped` + 外设 reset）；`test_harness_api.py` 补空 Token 拒绝；`test_e2e_regression.py` 补 `resolve_api_client` 缺 Token/健康检查未通过/默认 `adb forward` 三分支；`test_adb_common.py` 删除重复断言行。
- 注释清理：`standalone_agent_host.kt` 清空任务记录注释删除「调试配对」。
- 2026-12-09T20:47:35+08:00 | finished: draft -> done (delivery_mode=direct; base=bc2a4992df37)

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round N (YYYY-MM-DDThh:mm:ss+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0000_code_f0000|critical/important/minor|已修/遗留/撤回|一句话|文件:行 / tNNNN|

无 finding 时写“Round N 零 finding”。

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足（待命通知分支子项前提失效，范围删减留 t0138，见实施笔记）
- 测试：`pytest tests/unit/test_adb_common.py tests/unit/test_harness_api.py tests/unit/test_e2e_regression.py -q` → 27 passed；新增 4 用例单独复跑 → 4 passed；`./src/gradlew -p src :app:testDebugUnitTest --tests 'com.aiou.agent.agent.MacScreenSharingRemovalTest' --tests 'com.aiou.agent.ui.StandaloneStandbyUiTest'` → BUILD SUCCESSFUL；`py_compile` 相关 Python 文件通过；基线复现脚本修复后 12 项全 absent
- 黑盒：无（死代码删除与离线测试补缺，未触及用户可观察行为）
- review：无（delivery_mode=direct，跳过独立审阅）
- AC 判定：草稿直修不适用

### 结果摘要

- 删除零调用死代码：`SharingNotification.show()`、`share_test_cert.pem`、E2E 靶场未用方法与路径注入、退役注释
- 测试补缺落位：API 审计/运行日志无 pairing 真实断言、主页急停入口用例、空 Token 与 `resolve_api_client` 三分支用例、重复断言行清理
- 「画面共享已开启」通知行为面留 t0138（`t0127_code_f0017`）

### 长期文档闭环

- specs_index: not_applicable: 仅删除死代码、补测试与清理注释，未改变长期规格行为，`standalone_voice_assistant` spec 无需更新
