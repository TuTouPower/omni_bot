---
tid: "t0060"
slug: "harness_parameterized_flow_benchmark"
title: "测试靶场升级为参数化状态验证图与五项操控硬指标评测"
kind: "entry"
created_at: "2026-12-07T20:24:51+08:00"
created_at_source: "git-backfill"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0060_harness_parameterized_flow_benchmark"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "e100bc61900b29a377ee0ec41a13168238a05edf"
spec_source_sha: "a9a2e48fe316db0fbf1324d8f692e5352c2cf687"
depends_on: "t0059"
conflicts_with: ""
note: "来源 docs/research/ai_phone_agent_harness.md：MobiFlow式状态节点验证图、随机参数任务与五项操控质量硬指标量化"
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 按 TDD 先建立失败测试 `tests/unit/test_flow_benchmark.py`（首跑 `ModuleNotFoundError: No module named 'flow_benchmark'` 红灯），覆盖整数/随机种子复现性与异种子变化、YAML/JSON 声明式状态验证图 `deps`（AND）与 `next`（OR）流转判定、模型背固定题或虚假 `finish` 被拦截及缺失节点诊断、五项操控质量指标精确值与零分母安全边界、CLI 退出码（0/1/3）及开发测试模式 `com.aiou.testapp` 白名单围栏。
- 新增 `tests/e2e/flow_benchmark.py`（395 行）与 `tests/e2e/flow_kpis.py`（143 行），在 `scripts/agent_runtime.py` `StepRecord` 增加单步端到端耗时 `duration_ms` 采集，并以完全向后兼容方式升级 `tests/e2e/run_regression.py`（既有 `test_e2e_regression.py` 30 项用例零改动全过）。
- 更新 `docs/blueprint/testing.md` 与 `docs/specs/standalone_voice_assistant.md`（登记 `t060`），离线单测、文档一致性测试与模板契约测试全部通过。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 `pNNN` 或 follow-up tid；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。

### Round 1 (2026-12-08T03:20:00+08:00)

Round 1 零 finding。

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：`python3.15 -m py_compile scripts/*.py tests/e2e/*.py` 退出 0；`pytest tests/unit/test_flow_benchmark.py tests/unit/test_e2e_regression.py tests/unit/test_agent_runtime.py tests/unit/test_e2e_agent.py tests/unit/test_docs_consistency.py -q` 全绿（141 passed）；`pytest .repo_template/tests -q -m contract` 通过。
- 黑盒：当前真机未连接 ADB，按 `docs/blueprint/testing.md` 设备不可用策略以 `pytest tests/unit/test_e2e_regression.py tests/unit/test_flow_benchmark.py -q` 离线仿真设备控件树、截图帧与模型编排回归替代验证。
- review：Round 1 代码与测试独立 review 均 PASS（0 finding，coverage 2/2）
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 支持按显式整数或 `random` 种子动态生成人名、备注、列表目标项、筛选词与勾选参数，并在结果与汇总中完整记录种子及展开参数以保证失败精确复现。
- 实现 MobiFlow 式声明式状态验证图（支持 JSON/YAML 加载、`deps` AND 前置与 `next` OR 分支），独立裁决任务成败并在模型虚报完成时输出 `oracle_failed` 与缺失节点诊断。
- 统一计算并在 JSON 报告及控制台摘要中输出一次点准率、文字一次上屏率、平均完成步数、单步平均耗时与无变化卡死自救率五项硬指标（含零分母安全保护），同时严格保持 `com.aiou.testapp` 与许可系统界面的防封号围栏。

### 长期文档闭环

- specs_index：`docs/specs/standalone_voice_assistant.md` front matter `tasks` 已登记 `t060` 并补充参数化状态验证图与五项操控质量指标条款；同步更新 `docs/blueprint/testing.md`。
