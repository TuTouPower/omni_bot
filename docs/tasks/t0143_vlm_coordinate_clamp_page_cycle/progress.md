---
tid: "t0143"
slug: "vlm_coordinate_clamp_page_cycle"
title: "买车票任务坐标越界截断引发首页列表循环且停滞检测不触发"
kind: "bug"
created_at: "2026-12-09T23:18:59+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0143_vlm_coordinate_clamp_page_cycle"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "6fa3bb4064464d61352843b295e5127e4f37fe8e"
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

- 2026-12-10T01:03:42+08:00 | parked: 用户确认方案A：共享底层 resolveTarget 状态词缀剥离与唯一前缀匹配已并入 t0147 先行实施；剩余端侧 VLM 坐标越界拒绝与跨页乒乓循环熔断属 standalone 变体专属，暂搁待第二阶段恢复
- 2026-12-10T18:11:11+08:00 | revived: parked -> draft
- 2026-12-10T18:12:41+08:00 | promoted: draft -> todo (review_level=full)
- 设计：坐标 optCoord 改三态解析（合法/缺失/越界），协议层全部入口越界类型化拒绝（新错误码 COORDINATE_OUT_OF_RANGE），语义兜底坐标同口径；账本页签名窗口严格两页交替（ABABAB）且小账本零新增双条件判循环，`checkStagnation` 前置熔断；薄帧（元素 ≤4 且非重图页）强制截图层级交付，不设循环重试以保稳态帧复用经济性，持续薄帧由停滞收尾兜底。
- 测试：新增坐标拒绝参数化（VlmProtocolTest 替换截断用例并补全入口）、`CoordinateCycleThinGateTest`（账本交替/同页/滚动/淘汰四例 + 薄帧层级两例）；定向双变体全绿。全量门禁与黑盒见收尾报告。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-10T21:00:00+08:00)

code 轴 FAIL（2 important + 2 minor）、test 轴 FAIL（4 important + 2 minor），均已修复待 Round 2 复核。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0143_code_f0001|important|已修|浮点坐标以原始 Double 判界拒绝、浮点字符串越界回评越界错误|`vlm_protocol.kt`、`VlmProtocolTest.kt`|
|t0143_code_f0002|important|已修|熔断回执含签名序列与计数证据，窗口数字与 pattern 长度对齐|`step_memory_ledger.kt`、`agent_observation_runtime.kt`|
|t0143_code_f0003|minor|已修|STATUS_ONLY 薄帧升截图层且提示行消费 thinTextFrame|`agent_observation_runtime.kt`、`vlm_protocol.kt`|
|t0143_code_f0004|minor|已修|语义兜底越界检查前移至目标解析前，命中目标同口径拒绝|`semantic_actions.kt`|
|t0143_test_f0001|important|已修|补语义解析器兜底越界直构用例（正溢出/负值/合法对照/命中前置）|`CoordinateCycleThinGateTest.kt`|
|t0143_test_f0002|important|已修|补运行时循环熔断用例（交替观察序列、终止回执双签名计数、恰六步下发）|`CoordinateCycleThinGateTest.kt`|
|t0143_test_f0003|important|已修|薄帧隔离用例预热已访问包并设非薄帧对照，删升层逻辑必红|`CoordinateCycleThinGateTest.kt`|
|t0143_test_f0004|important|已修|持续薄帧改停滞语义收尾断言（有界下发后 STATUS_STOPPED_STUCK）|`CoordinateCycleThinGateTest.kt`|
|t0143_test_f0005|minor|已修|swipe 四坐标逐一越界、别名键、链数组中段越界与各入口 action 为空补齐|`VlmProtocolTest.kt`|
|t0143_test_f0006|minor|已修|同页满八次不触发、跨窗重组构造证明尾部六步语义|`CoordinateCycleThinGateTest.kt`|

### Round 2 (2026-12-10T21:20:00+08:00)

code 轴代码层已消除、仅补勾形式阻断（已补勾）；test 轴 PASS（4 条 minor 覆盖残余），均已修复待 Round 3 复核。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0143_code_f0005|minor|已修|薄帧升层豁免自有前台（与禁操作口径一致），且提示行仅截图层渲染时出现|`agent_observation_runtime.kt`、`vlm_protocol.kt`|
|t0143_code_f0006|minor|已修|来电横幅兜底文案恢复「严禁点击横幅区域」完整口径|`vlm_protocol.kt`|
|t0143_test_f0007|minor|已修|补运行时滚动对照（八页相异签名两步 Tap 后正常完成，不触发熔断）|`coordinate_cycle_thin_gate_test.kt`|
|t0143_test_f0008|minor|已修|补第二观察非薄帧断言，复帧稳定后决策路径锁定|`coordinate_cycle_thin_gate_test.kt`|
|t0143_test_f0009|minor|已修|swipe 子坐标补 action 为空断言、补别名键与三步链中段越界用例|`VlmProtocolTest.kt`|
|t0143_test_f0010|minor|已修|淘汰用例改名为尾部六步语义并保留跨窗重组构造，命名与可观察语义对齐|`coordinate_cycle_thin_gate_test.kt`|

### Round 3 (2026-12-10T21:30:00+08:00)

code/test 双审均 PASS（code 新增 minor f0007、test 新增 minor f0011 文案口径已修复待 Round 4 终核）。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0143_code_f0007|minor|已修|升层注释与 blueprint 口径同步自有前台除外|`agent_observation_runtime.kt`、`docs/blueprint/architecture.md`|
|t0143_test_f0011|minor|已修|测试命名与注释改尾部六步语义（expiry/淘汰表述清除）|`coordinate_cycle_thin_gate_test.kt`|

### Round 4 (2026-12-10T21:40:00+08:00)

code/test 双审均 PASS。test 新增 minor f0012（命名残余）已修复待 Round 5 终核。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0143_test_f0012|minor|已修|函数名 expire 与窗口泛称清除，统一尾部六步不计数语义|`coordinate_cycle_thin_gate_test.kt`|

### Round 5 (2026-12-10T21:45:00+08:00)

code/test 双审均 PASS，零新 finding。Round 1–4 全部 finding（code f0001–f0007、test f0001–f0012）已消除闭环。

### Round 6 (2026-12-10T21:50:00+08:00)

证据修复范围终核：Round 5 PASS 后代码/测试零改动，仅黑盒 evidence 文件入被审范围与 review 报告格式化。code/test 双审 PASS，零新 finding。

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：全量门禁最终代码复跑 exit 0：Python 467 passed；双变体 JVM 单测零失败（含新增 CoordinateCycleThinGateTest 与 VlmProtocolTest 坐标拒绝全例）；lint、双变体 assemble 与 packageBridgeRelease、模板 contract 416 passed/1 skipped 通过。
- 黑盒：standalone APK 装机存活确认（install 成功、MainActivity 前台、进程存活、无致命崩溃）；坐标拒绝、循环熔断与薄帧升层为模型上下文内部语义，由 JVM 链级测试锁定（假模型驱动 LocalAgentRuntime 全链），真机任务循环需模型端点连通，未冒充真机闭环。验后已恢复 bridge 版；口径见 `evidence/blackbox_scope.json`。
- review：Round 6 双审 PASS（code/test 均零新 finding；Round 6 为证据文件入范围后的范围终核，自 Round 5 PASS 后代码/测试零改动）。Round 1 的 important（浮点判界、熔断证据、语义兜底与运行时用例缺口）均逐项修复闭环，Round 2–4 minor（自有前台豁免、横幅文案、滚动对照、命名口径）全部修复。
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 新增坐标归一化坐标系类型化拒绝：全部坐标入口（tap/tap_element 含语义兜底/long_press/type/swipe 四坐标与别名键/链数组）以原始浮点判界，越界整单拒绝、错误类型化回喂，界内（含 0/1000 贴边）行为不变。
- 新增页面交替循环熔断：尾部六步严格 ABABAB 且零笔记时终止回执含双签名计数证据；相异签名正常滚动不触发。
- 薄帧（元素不高于 4 且非重图页、自有前台除外）强制截图层级并附薄帧提示行，持续薄帧由停滞收尾，不再交付模型凭稀疏文本猜点。
- 遗留：无（Round 6 双审零新 finding）。

### 长期文档闭环

在 active spec 的 front matter `tasks` 清单中登记当前 tid（`task.py specs --json`）；无长期 spec 变更时写 `- specs_index: not_applicable: 具体原因`。正式 spike 须有 report、现存 finding、采纳结论、后续 tid 或无需后续理由；finish 会检查这些引用。
