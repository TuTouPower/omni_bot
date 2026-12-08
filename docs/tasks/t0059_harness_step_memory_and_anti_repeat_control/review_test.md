# Task review t059（reviewer_focus: 测试）

- task：`t059_harness_step_memory_and_anti_repeat_control`
- spec：`docs/tasks/t059_harness_step_memory_and_anti_repeat_control/task.md`
- diff_anchor：`fdd0345aa87e4ae8e3446fe5ea1e96df221efb00`
- target：`git diff fdd0345aa87e4ae8e3446fe5ea1e96df221efb00`
- round：1
- reviewed_at：2026-12-08T02:35:00+08:00

reviewed_scope: 3013b2c6d6e4cef0

## Findings

无（0 条新发现）。

## 结论

- 改测方向复核：符合只增不减与严格回归原则。本轮对全部 57 个既有 `:app` 测试文件（含 `TaskNotebookTest`、`SuperappObserverTest`、`CompactScreenshotTest`、`HarnessSemanticActionsTest`、`HarnessObservationTriageTest`）零修改、零放宽断言、零删除用例；仅新增 `src/app/src/test/java/com/aiou/agent/agent/HarnessStepMemoryTest.kt`（280 行）与 `src/app/src/test/java/com/aiou/agent/agent/HarnessAntiRepeatAndFinishTest.kt`（328 行）2 个均 `< 400` 行的独立测试文件。测试全部基于 Robolectric SDK 32（`w1080dp-h2400dp-mdpi`）串联真实生产组件（`LocalAgentRuntime`、`ObservationIndexer`、`ElementTargetResolver`、`VlmRequestBuilder`、`StepCapsuleValidator`、`ObservationDiffer`、`StepOutcomeClassifier`、`AvoidGuard`、`LocalAgentStore`、`AesGcmCodec`、`AgentBackup`）执行闭环验证，未见 Mock 掉被测核心逻辑、恒真弱断言、睡眠竞态或宿主机绝对路径硬编码等危险测试模式；Spec「有意不测」声明（外部多模型视觉裁决委员会模式）与端侧单循环确定性架构边界一致，未削弱契约要求。全量门禁 `:app:testDebugUnitTest`（59 个套件）、`:testapp:testDebugUnitTest`、`:testapp:processReleaseMainManifest`、`assembleDebug`、`lintDebug` 均零失败、零 Lint 错误通过。
- 本轮新发现：0 条
- 未进表的提示：`src/app/src/test/java/com/aiou/agent/agent/HarnessAntiRepeatAndFinishTest.kt` 已覆盖 `NO_CHANGE` 触发禁令与执行前硬拦截、连续 3 次 `PROGRESSED` 同向 `Swipe` 豁免及连续 `Wait` 超 2 次硬拦截；后续演进若扩展 `AvoidGuard` 策略，可顺带补充非 `NO_CHANGE`（如 `UNCERTAIN` 或 `WRONG_PAGE`）在 4 步滑窗内重复达阈值的独立边界单测以进一步细化回归颗粒度（不影响当前 AC-0002 契约判定）。
- 总体判断：新增测试真实可信、正负例与物理执行边界断言严密，3 项 AC 均具备端到端代码级自动测试实证支撑，准予通过。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。由 `src/app/src/test/java/com/aiou/agent/agent/HarnessStepMemoryTest.kt` 第 60-279 行完整覆盖：第 62-86 行直接调用 `StepCapsuleValidator.validate` 验证含主观判定词（`"成功"`/`"已完成"`/`"失败"`）、残留旧坐标（`tap(420, 680)`）及步号区间缺失（`1..3` 缺 `步2`）三类非法摘要均返回 `valid == false` 及对应违规原因；第 88-216 行驱动真实 `LocalAgentRuntime` 与 `VlmRequestBuilder.build` 执行 10 步跨页列表记账并在第 11 步结案，断言第 7..10 步稳定携带最近 5 步纯文本轨迹（`obs.recentSteps.size == 5`，步号 `(s-5)..(s-1)`）、`earlyHistoryCapsule` 逐轮通过 `StepCapsuleValidator.validate(..., expectedStartStep = 1, expectedEndStep = s - 6)`，且解析请求 JSON `content` 数组确认 `imageCountsByStep[s] <= 1`、图像严格仅含当步最新帧 `frame.jpegBase64`（零历史旧截图）；第 218-241 行断言 `result.noteEntries` 保留 5 条记录步号（首条 `step == 2`）与来源标签（`"美团"`、`"店铺详情"`），并通过 `LocalAgentStore` + `AesGcmCodec` 与 `AgentBackup.seal` / `AgentBackup.open` 校验密文不含 `"茶百道"` / `"店铺详情"` 明文且解密还原一致；第 243-278 行在 `maxSteps = 15, stuckThreshold = 5` 下模拟换坐标无推进且账本零新增，断言注入含 `"小账本无新增"` 的 `stagnationWarning` 并在 `stepsExecuted < 15` 提前触发停滞中止。
- AC-0002：TICK-VALID，re_verified。由 `src/app/src/test/java/com/aiou/agent/agent/HarnessAntiRepeatAndFinishTest.kt` 第 77-190 行完整覆盖：第 84-108 行串联真实 `ObservationDiffer.compute` 与 `StepOutcomeClassifier.classify` 精确断言 `NO_CHANGE`、`WRONG_PAGE`、`UNCERTAIN`、`PROGRESSED` 四档状态判定；第 110-126 行验证 `AvoidGuard` 对连续 3 次 `PROGRESSED` 同向 `Swipe` 豁免（`evaluateBeforeExecute == null`）、对 `NO_CHANGE` 的系统 `Back` 硬拦截并提示改点 `"左上角"` 返回/关闭控件、以及对连续第 3 次 `Wait` 硬拦截（上限 2 次）；第 128-190 行驱动真实 `LocalAgentRuntime` 验证第 1 步点击 `"提交领券"` 无变化后，第 2 步 `observation.avoidActions` 注入禁令且原样重试 `TapElement("提交领券")` 在调用 `actuator.execute` 前被代码硬拦截（物理点击计数不增加）并反馈改点 `"外层卡片"` 或 `"滑动"` 切换动作族建议，第 3 步改点 `"外层卡片容器"` 放行完成，全程 `physicalExecutions == 2`。
- AC-0003：TICK-VALID，re_verified。由 `src/app/src/test/java/com/aiou/agent/agent/HarnessAntiRepeatAndFinishTest.kt` 第 192-327 行完整覆盖：第 194-222 行验证零屏幕操作纯聊天问答（`"你好，今天天气怎么样"`）第 1 步 `Finish(SUCCESS)` 正常放行（`STATUS_FINISHED`，`stepsExecuted == 0`）；第 224-286 行验证第 1 步 `Type("不要香菜")` 未确认上屏（`textCommitted = false`）时第 2 步抢答 `Finish(SUCCESS)` 被拦截并向第 3 步反馈 `"终态复核未通过"`，第 3 步以 `clearFirst = true, submit = true` 补齐上屏后第 4 步 `Finish(SUCCESS)` 正常放行结案；第 288-327 行验证页面存在表单错误提示（`"手机号格式不正确，请重新输入"`）且第 1 步点击无变化时，模型持续抢答 `Finish(SUCCESS)` 直至达步数上限，终态转为 `STATUS_FINISHED_BLOCKED` 或 `STATUS_FINISHED_PARTIAL`，绝不误报 `STATUS_FINISHED`。

coverage = 3 / 3

verdict: PASS
