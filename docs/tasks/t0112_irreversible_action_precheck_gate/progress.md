---
tid: "t0112"
slug: "irreversible_action_precheck_gate"
title: "不可逆动作执行前统一二次把关确认"
kind: "entry"
created_at: "2026-12-07T20:24:49+08:00"
created_at_source: "git-backfill"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0112_irreversible_action_precheck_gate"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "75f2da9d4d497fce658e70a8724ab9e02032432d"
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
- 暂搁：用户明确暂搁：当前未上线无外部用户，不可逆动作安全把关扩展暂搁，优先推进核心 Phone-Use Harness 升级
- 迁移来源：原 p051
- 2026-12-10T18:11:10+08:00 | revived: parked -> draft
- 2026-12-10T18:12:40+08:00 | promoted: draft -> todo (review_level=full)
- 设计：新增 `IrreversibleActionGate`（删除/解绑/授予敏感权限/对外发送/发布五类确定性信号分类 + 原始指令按类授权判定，否定表述不计、续跑组合目标以「用户补充回答」段为准）；`ActionGuardrailState` 新增 `RequestConfirmation`/`DeclinedIrreversible` 终态，会话持有 `originalGoal`；链执行层把确认请求转为既有 ask_user 终止通道（宿主续跑携带回答），拒绝直接 blocked 终止。开放 API 原子动作为调用方逐动作指令，不走本门禁（仅任务循环模型自主动作面）。
- 测试：新增 `IrreversibleActionGateTest`（分类/授权/否定/跨类/旁路/组合目标解析 + 运行时假模型链上零下发停手、确认续跑放行、拒绝终止）；既有发送门禁与链级用例补授权目标入参后双变体回归。全量门禁与黑盒见收尾报告。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-10T19:35:00+08:00)

code 轴 FAIL（1 critical + 5 important + 1 minor）、test 轴 PASS（2 minor），均已修复待 Round 2 复核。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0112_code_f0001|critical|已修|否定判定改子句管辖：标记表扩没有/不用/尚未/不曾/不予/严禁，桥接间隔按把字结构放宽，补复合否定与长桥接正反例|`irreversible_action_gate.kt`、`IrreversibleActionGateTest.kt`|
|t0112_code_f0002|important|已修|回答段按收尾括号截断且多轮只认最后一轮问答，恢复后缀不入回答判定，补多轮含糊回答用例|`irreversible_action_gate.kt`、`IrreversibleActionGateTest.kt`|
|t0112_code_f0003|important|已修|链步删除类短标签风险延迟到不可逆门禁统一裁决，补语义删除目标授权/确认双链级用例|`agent_action_chain.kt`、`agent_observation_runtime.kt`|
|t0112_code_f0004|important|已修|发送授权词删裸告诉/回复，加方向约束（发给了我/提交给我类阅读汇报不授权），补正反例|`irreversible_action_gate.kt`、`IrreversibleActionGateTest.kt`|
|t0112_code_f0005|important|已修|Type 后无标签点击复用既有同源判定纳入发送分类，补链级旁证|`action_guardrails.kt`|
|t0112_code_f0006|important|已修|确认过期闭环：时间戳 + TTL 双入口守卫 + 过期墓碑拒绝迟到续跑 + API 任务终态化（后经 f0012 收窄）|`standalone_agent_host.kt`、`live_session_state.kt`、`open_api_controller.kt`|
|t0112_code_f0007|minor|已修|取消词改否定感知子串判定，「不要取消，确认删除」正确放行|`irreversible_action_gate.kt`|
|t0112_test_f0001|minor|已修|超时纯函数边界直达用例（TTL-1/TTL/原点零值）覆盖，宿主接线残余见 f0005|`IrreversibleActionGateTest.kt`|
|t0112_test_f0002|minor|已修|Type(submit=true) 发送分类与清空标签变体直达用例|`IrreversibleActionGateTest.kt`|

### Round 2 (2026-12-10T20:10:00+08:00)

code 轴 FAIL（复合否定与长桥接漏检、回答尾部泄漏、发送方向、过期闭环不全）；test 轴 FAIL（账本断言条件跳过类比问题在发送方向用例），均已修复待 Round 3 复核。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0112_code_f0008|critical|已修|否定标记扩没有/不用/尚未/不曾/不予，进界标记按把字长宾语结构放宽间隔，补复合否定与长桥接正反例|`irreversible_action_gate.kt`、`IrreversibleActionGateTest.kt`|
|t0112_code_f0009|important|已修|回答段按收尾括号截断，恢复后缀不入回答判定，补含糊末轮回答加后缀用例|`irreversible_action_gate.kt`、`IrreversibleActionGateTest.kt`|
|t0112_code_f0010|important|已修|发送授权加方向约束：发给了我/提交给我类汇报方向不授权，补阅读指令不授权与明确发送授权正反例|`irreversible_action_gate.kt`、`IrreversibleActionGateTest.kt`|
|t0112_code_f0011|important|已修|过期闭环统一 TTL：语音重开校验、窗口关闭过期置墓碑、API 过期任务终态化防二次续跑|`standalone_agent_host.kt`、`live_session_state.kt`、`open_api_controller.kt`|

### Round 3 (2026-12-10T20:45:00+08:00)

code 轴 PASS（新增 minor f0012 已修复）；test 轴内容 PASS、仅补勾形式阻断（已补勾待 Round 4），新增 minor f0005 遗留登记。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0112_code_f0012|minor|已修|API 续跑终态化收窄为仅不可逆确认过期时置 blocked_decision 并带 blockedReason，忙碌等拒绝保留 ask_user 可重试|`open_api_controller.kt`、`open_api_runtime.kt`、`standalone_agent_host.kt`|
|t0112_test_f0003|minor|遗留|过期宿主接线（两续入口墓碑守卫与时间戳写入）无直达用例，纯函数边界已测、静态双审核实，宿主层用例另行登记|t0162|
|t0112_test_f0004|minor|已修|「清空」标签变体直达用例已补（与删除同 any 分支锁定）|`IrreversibleActionGateTest.kt`|
|t0112_test_f0005|minor|遗留|过期宿主接线（两续入口墓碑守卫与时间戳写入）无直达用例，纯函数边界已测、静态双审核实，宿主层用例另行登记|t0162|

### Round 4 (2026-12-10T20:45:00+08:00)

code/test 双审均 PASS。code 零新 finding；test 新增 1 条 minor 遗留登记。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0112_test_f0006|minor|遗留|API 续跑收窄过期/忙碌两半边无直达用例（纯函数边界与静态接线已核），控制器分流用例并入宿主接线草稿|t0162|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：全量门禁最终代码复跑 exit 0：Python 467 passed；双变体 JVM 单测零失败（含新增 IrreversibleActionGateTest 链级与护栏级全例）；lint、双变体 assemble 与 packageBridgeRelease、模板 contract 416 passed/1 skipped 通过。
- 黑盒：standalone APK 装机存活确认（health `edition=standalone`，风险开关与 API 设置回读正常）；不可逆停手→确认续跑→拒绝终止闭环由 JVM 链级测试锁定（假模型驱动 LocalAgentRuntime 全链），真机任务循环需模型端点连通，未冒充真机闭环。验后已恢复 bridge 版；口径见 `evidence/blackbox_scope.json`。
- review：Round 4 双审 PASS（code 零新 finding；test 1 条 minor API 分流用例缺口遗留 t0162）。四轮审查中 Round 1/2 的 critical/important 均逐项修复闭环。
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 新增不可逆五类确定性分类与按类授权：删除/解绑/授予敏感权限/对外发送/发布在下发前停手，经 ask_user 通道确认后放行、拒绝或过期类型化终止；授权只认原始指令按类关键词（否定不计、跨类不互通），续跑组合目标只认末轮回答段；风险拦截关闭整门旁路，既有硬停手不变。
- 遗留：t0162（过期宿主接线与 API 分流直达用例，minor）。

### 长期文档闭环

在 active spec 的 front matter `tasks` 清单中登记当前 tid（`task.py specs --json`）；无长期 spec 变更时写 `- specs_index: not_applicable: 具体原因`。
