# Task review t0115（reviewer_focus: 代码）

- task：`t0115_split_local_agent_runtime_and_chain_finish_readback`
- spec：`docs/tasks/t0115_split_local_agent_runtime_and_chain_finish_readback/task.md`
- diff_anchor：`01d3370d5ca3c11264387b4f5c19e75c659c7b62`
- target：`git diff 01d3370d5ca3c11264387b4f5c19e75c659c7b62`
- round：1
- reviewed_at：2026-12-09T04:11:39+08:00

reviewed_scope: ba2969b492212d21

## Findings

### t0115_code_f0001 - 停滞判定截断连发末尾终态拒绝反馈

- 严重度：important
- 锚点：AC-0001
- 位置：`src/app/src/main/java/com/aiou/agent/agent/agent_action_chain.kt:156`、`src/app/src/main/java/com/aiou/agent/agent/agent_observation_runtime.kt:124`、`src/app/src/main/java/com/aiou/agent/agent/agent_observation_runtime.kt:185`
- 问题：页面已有表单校验错误，模型首轮连发一个执行成功但未推进页面的 `Tap` 和 `Finish(success)`。设置合法的无变化阈值 1，仍有剩余步数，回读返回序号更高但画面内容及控件相同的新帧。终态复核先记录拒绝原因，回读也成功结算，随后停滞检查立即返回 `stopped_stuck`。下一轮模型请求没有发生，回读与拒绝原因无法传入。配置阈值更高时，已积累的无变化计数或轨迹停滞也会触发同类结果。
- 建议：将链尾终态拒绝分支的回读结算与立即停滞终止区分开，在成功取得新帧且仍可运行时交回任务循环，保留常规动作的停滞、缺帧与硬急停门禁。用稳定错误页和阈值 1 复验下一轮实际收到新帧、无变化回执与拒绝提示。

## 结论

- 本轮新发现：1 条。
- 未进表的提示：执行链的 `runChainStep` 和观察组装的 `buildObservation` 近似圈复杂度达 10，主要为迁移前已有的分支。新增源码均小于 400 行。
- 总体判断：链尾拒绝后的常规回读、分类、记账和缓存衔接成立。成功回读后的停滞门禁可能截断纠正请求。已核对安全、公开契约、资源管理、架构及文档与实现对应关系，未发现其它阻断项。
- 系统性 follow-up：无。

### AC 复验方式

- AC-0001：TICK-VOID，re_verified。独立追踪链尾拒绝经 `AgentActionChain.executeActionChain`、`AgentObservationRuntime.waitAndCheckStuck` 到停滞终止，确认有剩余步数时仍能提前结束，未注入下一轮。
- AC-0002：TICK-VALID，re_verified。`local_agent_runtime.kt:101` 直接处理本轮首个 `Finish`，拒绝后不走动作链回读，`local_agent_runtime.kt:210` 保留达到步数上限后的部分完成或受阻处理。
- AC-0003：TICK-VALID，re_verified。`observation_indexer.kt:81` 在计数前利用可见交集校验过滤无效节点，拆分前后对照确认普通动作、切包、护栏、急停与单步终态的控制分支保持原有行为。

coverage = 3 / 3

verdict: FAIL

## Round 2 (2026-12-09T04:21:09+08:00)

reviewed_scope: 41910ef10703af68

### 结论

- 前轮 finding 复核：`t0115_code_f0001` 已消除。`agent_observation_runtime.kt:115` 至 `agent_observation_runtime.kt:124` 先取帧、缓存并记录真实差量，`agent_observation_runtime.kt:175` 更新停滞计数后为待反馈的终态拒绝返回继续。每次后续动作执行成功都在 `agent_action_chain.kt:243` 清掉旧拒绝原因，常规动作仍进入原有停滞门禁。缺帧仍从 `agent_observation_runtime.kt:116` 直接终止，急停按 `agent_observation_runtime.kt:108` 和任务循环门禁处理。
- 本轮新发现：0 条。
- 未进表的提示：无新增。
- 总体判断：验证全部 3 条 AC，未发现新增的正确性、契约、安全、资源或文档问题。
- 系统性 follow-up：无。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。对照新帧回读与停滞分支，并核对 `HarnessAntiRepeatAndFinishTest.kt:88` 阈值 1 用例确认下一轮收到新帧、拒绝提示、无变化回执、四档分类结果、轨迹和 `Avoid` 规则。
- AC-0002：TICK-VALID，re_verified。`local_agent_runtime.kt:101` 直接处理本轮首个终态动作，拒绝后跳过链路回读，`local_agent_runtime.kt:210` 保留耗尽步数后的部分完成或受阻处理。
- AC-0003：TICK-VALID，re_verified。`observation_indexer.kt:81` 在计数前过滤屏幕外及空边界，对照移出代码及本轮 diff 确认常规单步、连发、切包、护栏和急停门禁行为保持一致。

coverage = 3 / 3

verdict: PASS
