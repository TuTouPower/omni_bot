---
tid: "t0057"
slug: "harness_observation_triage_and_indexed_view"
title: "端侧观察体系重构：一步一截复用、分区编号视图与三级按需看图"
kind: "entry"
created_at: "2026-12-07T20:24:51+08:00"
created_at_source: "git-backfill"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0057_harness_observation_triage_and_indexed_view"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "a9a2e48fe316db0fbf1324d8f692e5352c2cf687"
spec_source_sha: "a9a2e48fe316db0fbf1324d8f692e5352c2cf687"
depends_on: ""
conflicts_with: ""
note: "来源 docs/research/ai_phone_agent_harness.md：一步一截、分区@编号、跨浮窗去噪、部分视图声明与观察三级分诊"
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 按 TDD 先新增 `HarnessObservationTriageTest.kt` 覆盖 `AC-001`（多步一步一截回读复用与两步间前台切换失效重取）、`AC-002`（主窗口+非活跃弹窗/抽屉聚合、跳过输入法与系统栏、密码框永不输出明文、顶栏/内容区/底栏分段 `@编号`、预算截断部分视图声明、同名按钮按 `@编号` 精准消歧及大小写/空白/全角折叠容错与未命中相近候选提示）与 `AC-003`（`STATUS_ONLY`/`STRUCTURE_ONLY`/`STRUCTURE_AND_IMAGE` 三级按需附图分诊、日常模式移除每步全量应用注入、按启用工具集动态裁剪系统提示词）；按 `AGENTS.md` 规范整体退役 `OnDemandCaptureTest.kt` 中依赖旧双倍取帧计数（`3L`）的用例并替换为新一步一截（`2L`）及 `FLAG_SECURE`/急停回归测试。
- 新增 `observation_models.kt`、`observation_indexer.kt`、`observation_triage.kt`、`prompt_assembler.kt` 四个职责独立模块，并接入 `LocalAgentRuntime`、`AccessibilityUiObserver`、`VlmRequestBuilder`、`VlmClient`、`LocalAgentController` 与 `StandaloneAgentHost`。
- 全量门禁验证通过：`./src/gradlew -p src :app:testDebugUnitTest :testapp:testDebugUnitTest :testapp:processReleaseMainManifest assembleDebug lintDebug` 构建成功（55 个 `:app` 测试类与 `:testapp` 全部通过，0 lint 错误），`python3.15 -m py_compile` 退出 0，`pytest .repo_template/tests -q -m contract` 400 passed, 1 skipped。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 `pNNN` 或 follow-up tid；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。

### Round 1 (2026-12-08T00:52:00+08:00)

Round 1 零 finding

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：`./src/gradlew -p src :app:testDebugUnitTest :testapp:testDebugUnitTest :testapp:processReleaseMainManifest assembleDebug lintDebug --console=plain` 全绿（含新增 `HarnessObservationTriageTest` 3 大场景及 `OnDemandCaptureTest`）；`python3.15 -m py_compile scripts/*.py tests/e2e/*.py` 退出 0；`pytest .repo_template/tests -q -m contract` 400 passed, 1 skipped。
- 黑盒：当前真机未连接 ADB，按 `docs/blueprint/testing.md` 设备不可用策略以 Robolectric 真实 `AiOuAccessibilityService` / `AccessibilityUiObserver` 多窗口树、`OnDemandFrameSource` 与 `VlmRequestBuilder` 全链路载荷验证替代。
- review：Round 1（`full` 独立 `code` + `test` review）均 PASS，零 finding，AC-001..AC-003 全部 `TICK-VALID（re_verified）`
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 完成端侧观察层一步一截回读帧复用与切台自动失效重取，稳态单步仅触发 1 次按需截图。
- 完成多窗口（主窗口+顶层非活跃弹窗/抽屉）聚合与输入法/系统栏去噪、密码框严格脱敏、顶栏/内容区/底栏 `@编号` 分区预算视图与部分视图声明，以及 `@编号` 优先消歧、折叠匹配与相近候选纠偏。
- 完成三级观察分诊按需附图、移除日常模式每步全量已安装应用注入，以及按实际启用工具集合动态裁剪系统提示词。

### 长期文档闭环

- specs_index：`docs/specs/standalone_voice_assistant.md` front matter `tasks` 已登记 `t057` 并补充一步一截复用、分区 `@编号` 观察与三级按需看图条款；同步更新 `docs/blueprint/architecture.md` 与 `docs/blueprint/domain.md`。
