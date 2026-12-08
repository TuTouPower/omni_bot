# Task review t057（reviewer_focus: 测试）

- task：`t057_harness_observation_triage_and_indexed_view`
- spec：`docs/tasks/t057_harness_observation_triage_and_indexed_view/task.md`
- diff_anchor：`a9a2e48fe316db0fbf1324d8f692e5352c2cf687`
- target：`git diff a9a2e48fe316db0fbf1324d8f692e5352c2cf687`
- round：1
- reviewed_at：2026-12-08T00:52:00+08:00

reviewed_scope: 69186ccce5c7570f

## Findings

无（0 条新发现）。

## 结论

- 改测方向复核：合规。`src/app/src/test/java/com/aiou/agent/service/OnDemandCaptureTest.kt` 中绑定旧双倍取帧预期（`captureCount == 3L`）的旧测试已按 `AGENTS.md` 规范整体退役并在 `OnDemandCaptureTest.kt:174-177` 注明原因，由新测试 `runtime with on-demand source reuses readback frame, blocks on FLAG_SECURE, and stops cleanly`（`OnDemandCaptureTest.kt:179-325`）在真实 `LocalAgentRuntime` + `OnDemandFrameSource` 下验证一步一截 `captureCount == 2L` 并完整保留 `FLAG_SECURE` 风险阻断与急停断言。两个测试文件行数分别为 408 行与 496 行（均 `< 600` 行），无真实睡眠等待、无 mock 自证。
- 本轮新发现：0 条
- 未进表的提示：`HarnessObservationTriageTest.kt:318-340` 通过 `maxNodes = 4` 验证了预算截断计数与部分视图声明；`maxBytes` 与 `maxNodes` 共用同一截断出口，后续若扩展长文本网页场景可顺带补充字节预算子例。
- 总体判断：测试套件基于 Robolectric SDK 32 与真实生产组件全面覆盖 `t057` 全部 3 条 AC，正反例完备，Gradle 单测/构建/Lint 与模板契约测试（`400 passed`）全绿，准予通过。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`src/app/src/test/java/com/aiou/agent/agent/HarnessObservationTriageTest.kt:32-185` 驱动真实 `LocalAgentRuntime` + `OnDemandFrameSource` 执行 3 次 `Tap` + `Finish` 验证 `captureCount == 4L`（`N + 1`）与 `seenFrameSeqs == listOf(1L, 2L, 3L, 4L)`，并在两步间切换前台至 `com.dianping.v1` 时验证缓存帧 `seq = 2` 作废并重取 `seq = 3`。
- AC-0002：TICK-VALID，re_verified。`src/app/src/test/java/com/aiou/agent/agent/HarnessObservationTriageTest.kt:187-340` 构造四窗口树调用真实 `ObservationIndexer.buildIndexedObservation` 与 `ElementTargetResolver.resolve`，验证主窗口+非活跃抽屉聚合、剔除输入法与系统栏、密码脱敏 `***`、三区分段、两个同名 `"加入购物车"` 按各自 `@编号` 精确落点、全角/空白折叠匹配与未命中候选提示，以及 `maxNodes = 4` 下保留完整 `elements.size == 8` 并输出 `"已省略 4 项"` / `"部分视图"` 声明。
- AC-0003：TICK-VALID，re_verified。`src/app/src/test/java/com/aiou/agent/agent/HarnessObservationTriageTest.kt:342-496` 验证 `STATUS_ONLY`/`STRUCTURE_ONLY` 免附 `image_url`、空树/前序无变化/显式看图附带 `image_url`、`StandaloneAgentHost.buildExtraContext` 移除全量应用清单，以及子集 `enabledTools` 下禁用工具从系统提示词枚举与说明段中完全裁剪。

coverage = 3 / 3

verdict: PASS
