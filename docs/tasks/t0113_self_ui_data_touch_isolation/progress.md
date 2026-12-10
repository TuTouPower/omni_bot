---
tid: "t0113"
slug: "self_ui_data_touch_isolation"
title: "欧宝自身敏感界面数据脱敏、触控隔离与剪贴板隐私清理"
kind: "entry"
created_at: "2026-12-07T20:24:49+08:00"
created_at_source: "git-backfill"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0113_self_ui_data_touch_isolation"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "95a14eeb4f6e204e03f2f3505fd7ddc1934b5e06"
spec_source_sha: "443fff93d373bef0d6ee75f52921582b28255143"
depends_on: ""
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 处理：不办
- 暂搁：用户明确暂搁：当前未上线无外部用户，自身界面脱敏隔离与剪贴板隐私清理暂搁，优先推进核心 Phone-Use Harness 升级
- 迁移来源：原 p052
- 2026-12-10 task-auto-run Phase 2 复活并晋升：parked → draft → todo(full)，契约按无人执行口径补齐（自身窗口脱敏不受理风险开关放行，剪贴板残留清理失败回执告警）。
- 设计：观察索引与 UiSnapshot 快照对自身包可编辑字段统一掩码（与密码掩码同源、强制不放行）；触控隔离复用既有 `ActionGuardrailState` 自身包拦截（既有单测锁定，仅做回归核验）；第 2 级粘贴写入经 `sensitivePlainClip` 带敏感标记，`MouseMenuClipboardPaster` 在写入后所有出口统一清空残留并复核，路由回执透传未清空告警。
- 测试：新增 `SelfUiIsolationTest`（观察/快照掩码、粘贴残留清理、真实剪贴清空与瞬态页敏感标记、路由回执告警共 14 例）；定向套件 SelfUiIsolation/KeyboardlessTextRouter/AndroidTextSinks/HarnessTextInputReceipt/ActionGuardrailState 全绿。全量门禁与黑盒见收尾报告。
- 2026-12-10T18:11:11+08:00 | revived: parked -> draft
- 2026-12-10T18:12:40+08:00 | promoted: draft -> todo (review_level=full)

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-10T18:40:00+08:00)

code/test 双审均 FAIL，finding 集中于 AC-0003 告警传播与清空复核，已修复并补测，待 Round 2 复核。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0113_code_f0001|important|已修|粘贴写入后异常出口先清残留再上抛异常，急停中止不留敏感文本|`text_input_router.kt`|
|t0113_code_f0002|important|已修|残留告警透传全部终态（成功/不可观测/掩码/未粘贴/可读兜底）且 `formatHonestSummary` 不再以预览遮蔽诊断|`text_input_router.kt`、`ime_commit_and_readback.kt`|
|t0113_code_f0003|important|已修|清空复核改经瞬态页聚焦写入空剪贴并读回比对，后台直读恒空假阳性消除；瞬态页普通写入同步改为读回比对|`android_text_sinks.kt`|
|t0113_test_f0001|important|已修|补路由级回执告警断言与未粘贴原因后缀断言，清空成功路径无告警对照|`SelfUiIsolationTest.kt`|
|t0113_test_f0002|minor|已修|补锚点消失出口夹具（写入后坐标消失仍清残留）|`SelfUiIsolationTest.kt`|
|t0113_test_f0003|minor|已修|补快照层 `allowProtectedFields=true` 下自身掩码断言|`SelfUiIsolationTest.kt`|

### Round 2 (2026-12-10T19:05:00+08:00)

test 轴 PASS（前轮三条全消除、零新 finding）；code 轴 FAIL（f0004/f0005），已修复待 Round 3 复核。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0113_code_f0004|important|已修|瞬态页提交分聚焦（读回比对）/未聚焦 fallback（只落盘不冒称复核）语义；粘贴写入返回 false 同样尝试清残留并拼告警|`android_text_sinks.kt`、`text_input_router.kt`|
|t0113_code_f0005|minor|已修|主线程直查分支读回 null 按未验证 fail-closed，要求显式空文本才判已清空|`android_text_sinks.kt`|

### Round 3 (2026-12-10T19:10:00+08:00)

code/test 双审均 PASS。code 前轮两条已消除、零新 finding；test 新增两条 minor 测试缺口遗留登记。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0113_test_f0004|minor|遗留|瞬态页未聚焦 fallback 分语义无测试触发（Robolectric 影子无焦点门控），聚焦路径已有双锁定、fallback 代码已 code 审查逐行核验|t0160|
|t0113_test_f0005|minor|遗留|主线程清空 fail-closed 的 null 读回分支无测试（生产恒后台线程走聚焦路径，该分支仅测试/直调可达）|t0160|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：全量门禁通过（exit 0，两轮：首轮完整 + Round 2 修复后复跑）：Python 467 passed；双变体 JVM 单测 bridge 704 / standalone 691（含新增 SelfUiIsolationTest 14 例）/ testapp 19 零失败；lint、双变体 assemble 与 packageBridgeRelease、模板 contract 416 passed/1 skipped 通过。
- 黑盒：魅族 20 无线 ADB 安装 worktree bridge APK，打开自身 bridge 首屏后经 `/v1/observation` 回读：前台 `com.aiou.agent`，可编辑元素 `@5/@6 输入框:***` 掩码呈现、无明文值；脱敏证据见 `evidence/self_settings_observation.json`。AC-0002 触控隔离以既有护栏单测锁定（bridge 变体无任务循环入口，真机任务级复验受变体限制）；AC-0003 以 JVM/Robolectric 生产路径测试锁定。验后已返回桌面。
- review：Round 3 双审 PASS（code 前轮 f0004/f0005 已消除、零新 finding；test 零新阻断，两条 minor 测试缺口遗留 t0160）。
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 自身窗口可编辑字段在观察索引与快照层强制掩码；第 2 级粘贴剪贴带敏感标记、写入后全部出口（含异常与写入失败）统一清空残留并复核，路由回执全终态透传清空失败告警；瞬态页提交分聚焦读回比对与未聚焦只落盘语义。
- 遗留：t0160（fallback 与主线程清空分支测试夹具，minor）。

### 长期文档闭环

在 active spec 的 front matter `tasks` 清单中登记当前 tid（`task.py specs --json`）；无长期 spec 变更时写 `- specs_index: not_applicable: 具体原因`。
