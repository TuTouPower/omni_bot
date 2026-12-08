# Task review t0115（reviewer_focus: 测试）

- task：`t0115_split_local_agent_runtime_and_chain_finish_readback`
- spec：`docs/tasks/t0115_split_local_agent_runtime_and_chain_finish_readback/task.md`
- diff_anchor：`01d3370d5ca3c11264387b4f5c19e75c659c7b62`
- target：`git diff 01d3370d5ca3c11264387b4f5c19e75c659c7b62`
- round：1
- reviewed_at：2026-12-09T04:11:00+08:00

reviewed_scope: ba2969b492212d21

## Findings

无。

## 结论

- 改测方向复核：无。旧用例只新增回读次数断言，保留既有终态预期；连发回读和无标签节点计数用例在旧实现上触发预期失败。
- 本轮新发现：0 条。
- 未进表的提示：新连发场景直接断言结构差量和下一轮上下文，视觉差量及无变化拦截由既有自绘场景和防重复用例覆盖。
- 总体判断：测试替身限于帧源、观察、模型与执行器边界，运行实际循环和索引逻辑。独立复跑 Android JVM 目标用例 18 项通过，未发现断言弱化、跳过或吞错。
- 系统性 follow-up：无。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。独立复跑 `HarnessAntiRepeatAndFinishTest` 双用例，断言点击和滑动各执行一次、等待并复用新帧，下一次模型决策同时收到结构回执、推进分类、轨迹和拒绝提示。
- AC-0002：TICK-VALID，re_verified。独立复跑 `HarnessAntiRepeatAndFinishTest` 的表单错误场景，连续拒绝单步 `Finish` 后仍只在前序点击等待一次新帧，达到上限转为部分完成或受阻。
- AC-0003：TICK-VALID，re_verified。独立复跑 `ObservationIndexerTest`，验证屏外和零面积节点排除、部分可见节点保留，并复跑 `ActionChainingTest`、`SuperappGuardrailsTest`、`HardStopTest` 复核单轮连发、切包、护栏及急停。

coverage = 3 / 3

verdict: PASS

## Round 2 (2026-12-09T04:21:04+08:00)

reviewed_scope: 41910ef10703af68

- 前轮 finding 复核：测试轴无 finding。代码轴 `t0115_code_f0001` 已复验。无变化点击触发停滞阈值 1 时，新增测试仍要求实际运行下一轮，核对新帧、无变化分类、轨迹、禁止重复点击提示和终态拒绝原因。该用例在修复前触发失败，最终范围独立复跑通过。
- 改测方向复核：无。既有点击与滑动回读的推进断言保留，回读次数和旧终态预期也保留。新增边界场景把停滞阈值收紧至 1。
- 本轮新发现：0 条。
- 未进表的提示：无。
- 总体判断：独立复跑 Android JVM 目标用例 23 项通过，未发现断言弱化、跳过或替换被测逻辑。
- 系统性 follow-up：无。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。独立复跑 `HarnessAntiRepeatAndFinishTest` 的点击、滑动及停滞阈值 1 场景，验证回读帧、分类、轨迹、拒绝原因与无变化时的防重复提示均正确传给下一轮。`HarnessSelfDrawnListAndExtremumTest` 补充验证自绘视觉回执。
- AC-0002：TICK-VALID，re_verified。表单校验失败场景连续拒绝单步 `Finish`，回读计数仍只有前序点击一次，步数上限转为部分完成或受阻。
- AC-0003：TICK-VALID，re_verified。独立复跑 `ObservationIndexerTest`、`ActionChainingTest`、`SuperappGuardrailsTest`、`HardStopTest`，确认可见边界过滤及动作连发、切包、护栏、急停行为。

coverage = 3 / 3

verdict: PASS
