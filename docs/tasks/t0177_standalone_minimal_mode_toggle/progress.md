---
tid: "t0177"
slug: "standalone_minimal_mode_toggle"
title: "standalone 内置极简模式运行时开关"
kind: "entry"
created_at: "2026-12-11T21:10:41+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0177_standalone_minimal_mode_toggle"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "07bf1f03d4ccd182fb28e9d7e64efb4fc4a9adb0"
spec_source_sha: "07bf1f03d4ccd182fb28e9d7e64efb4fc4a9adb0"
depends_on: ""
conflicts_with: ""
note: "承接 t0176：全功能包内设置开关切极简（主页极简面板+任务/语音路由极简语义），与 bridge 双变体并存评估"
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-11T23:22:56+08:00 | promoted: draft -> todo (review_level=full)
- 2026-12-11T23:30+08:00 | 实现要点：AgentConfig 新增 minimalMode（新鲜默认 true、缺字段解码 false、备份导入保留当前侧）；ApiEdition 之外在 controller 按 runtime.minimalModeEnabled 对 BridgeUnsupportedRoutes 同族路由回 501 UNSUPPORTED_IN_MINIMAL_MODE；BridgeHomeActivity+布局下沉主源集（bridge 清单叠加 LAUNCHER），standalone 面板显示设置按钮（bridge 隐藏）；MainActivity 在 onCreate（setContentView 后）/onNewIntent/onResume 三处极简重定向（standalone 限定），设置页电脑控制面板内开关直存落盘。
- 2026-12-11T23:40+08:00 | 真机验证揪出并修复两缺陷：①开关初版走 persistQuickPreferenceIfValid，在未配置 VLM 时拒存导致重启失效——改 saveOpenApiConfig 直存并补回归测试；②BridgeHomeActivity 缺主清单声明导致重定向扑空——补声明后极简面板正常进入。闭环复验：升级默认全功能不变 → 开极简进面板且 tasks/voice 501、health 200 → 关极简聊天主页与任务校验恢复。双变体全量单测此前全绿（standalone 845 / bridge 858）。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-11T22:05:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0177_code_f0001|minor|已修|主清单 BridgeHome 声明补 `launchMode=singleTask`，与 bridge 清单同值合并|src/app/src/main/AndroidManifest.xml|
|t0177_code_f0002|minor|已修|主清单 `exported=false`，bridge 清单以 `tools:replace` 赢回 `exported=true`，standalone 面板不再任意应用可达|两清单 BridgeHome 条目|
|t0177_code_f0003|minor|已修|设置 UI 备份恢复在覆盖后重新应用恢复前 minimalMode（与 API 导入保留语义一致）|AgentSettingsActivity.kt restore IO 块|
|t0177_code_f0004|minor|已修|极简开关保存前从 store 重读新鲜配置再 copy（避免陈旧快照回滚外部 PATCH）|AgentSettingsActivity.kt persistMinimalModeToggle|
|t0177_code_f0005|minor|已修|重定向谓词抽 `redirectToMinimalHomeIfNeeded()` 单点，三处入口共用|MainActivity.kt|
|t0177_test_f0001|important|已修|ObotVisual 首启前补全功能种子（两处同型 setup），双变体全量复跑绿|ObotVisualAndEndToEndTest.kt|
|t0177_test_f0002|minor|已修|补极简重定向开分支测试（standalone 限定 Assume）与 bridge 设置入口 GONE 测试；standalone 可见性由真机证据覆盖|ReadinessCheckupTest / bridge_home_ui_test|
|t0177_test_f0003|minor|已修|门禁清单补 `vlm-profiles` 并断言 observation 在极简下仍 200|ApiFullSurfaceTest minimal 用例|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：`:app:testStandaloneDebugUnitTest` 全量 847 tests 全绿（含新增极简配置/门禁/开关落盘用例）；`:app:testBridgeDebugUnitTest` 861 tests 全绿（1 skipped 为重定向用例的变体 Assume 门控）；`:testapp:testDebugUnitTest` 20 全绿；双变体 assemble 与产物结构门禁通过。
- 黑盒：真机见 [`evidence/device_verify.json`](evidence/device_verify.json)（升级保持全功能、开极简进面板且 tasks/voice 501、health 200、关极简聊天与任务校验恢复）。
- review：full 双轴两轮——R1 code PASS（5 minor 已修）/ test FAIL（ObotVisual 漏种子 1 important + 2 minor 已修）→ R2 双 PASS 零新发现，指纹见两轴报告（scope 一致）。
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- standalone 落地运行时极简开关：新鲜默认极简、存量升级默认全功能，极简开时面板与路由双收口、设置可达可切回；bridge 变体行为不变。遗留无（standalone 设置入口可见性由真机证据覆盖）。

### 长期文档闭环

- specs_index：`docs/specs/standalone_voice_assistant.md` front matter `tasks` 已补登记 t0177；`docs/blueprint/testing.md` 已同步结论；无 spike。
