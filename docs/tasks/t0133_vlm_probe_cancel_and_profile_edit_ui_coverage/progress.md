---
tid: "t0133"
slug: "vlm_probe_cancel_and_profile_edit_ui_coverage"
title: "补齐多模态探测取消与模型编辑 UI/真机留证"
kind: "entry"
created_at: "2026-12-09T07:26:45+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0133_vlm_probe_cancel_and_profile_edit_ui_coverage"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "cbd4164ea81d5974fe8e63d5b345d5f73676aa34"
spec_source_sha: "cbd4164ea81d5974fe8e63d5b345d5f73676aa34"
depends_on: ""
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-09T20:48:52+08:00 | promoted: draft -> todo (review_level=full)
- 探测取消：`VlmMultimodalTester` 新增带在途 Call 注册的重载（默认实现兼容既有 fake），`VlmMultimodalProbe` 注册 OkHttp Call 并在被取消时映射 `VlmProbeStatus.CANCELLED`；`AgentSettingsActivity` 记录在途 Job/Call，Job 完成时（销毁/关闭触发取消）联动 `call.cancel()`，关闭编辑器同时取消 Job 与 Call，不再依赖 25 秒总超时空等。
- generation 防重入：旧探测迟到返回时直接退出、不触碰按钮状态；`openVlmEditor` 重开时统一复位测试/保存按钮为可用，迟到结果不覆盖当前状态文案。
- 保存反馈死写：移除 `persistVlmProfile` 写入后即被 `closeVlmEditor` 清空的 `tvVlmProbeStatus` 死写，探测结论改为随 `tvConfigStatus`「已保存模型…。{outcome.message}」在关闭后存续。
- 新增测试：`VlmProbeTest` 在途 Call 取消收敛（服务端延迟 5s，取消后立即返回 CANCELLED）；`MultiVlmSettingsUiTest` 新增编辑已有模型字段回填+同 id 保存更新、保存成功反馈存续、两轮探测竞态下旧结果不解除防重入且不覆盖状态、零模型折叠引导文案四例。
- 真机 deploy（魅族 20）：本分支 assembleDebug 安装后纯 UI 手输新增「DeployProbe」（Base URL 指向本机回放服务器 192.168.31.76:8765，仅回显判定无外网调用）：点按测试/保存后探测通过并新增配置（回放日志 reply 与随机挑战左右色一致、带 x-opencode-session），编辑打开该配置字段完整回填，删除后恢复 2 个原有模型。中文输入法污染 adb 英文注入（AGENTS.md 既有警告），临时切换至搜狗英文模式逐字段输入并回读校验，完成后已还原微信输入法（`settings get secure default_input_method` 核实）。证据入仓 `device_evidence/`（ui_vlm_editor_filled2/ui_editor_existing/ui_after_delete.xml、after_save/after_delete.png、probe_server.log），原件留存 `.scratch/`。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-09T21:30:06+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0133_code_f0001|important|已修|逐轮 probeCall 持有者 + async await 取消点联动，旧轮完成不误取消新 Call|AgentSettingsActivity.kt:1318|
|t0133_code_f0002|minor|已修|合并两处 IOException 取消/超时/网络映射|vlm_probe.kt:247|
|t0133_test_f0001|minor|已修|新增销毁活动取消在途 Call 与旧轮不误取消新 Call 两例（FakeTester 注册回调捕获）|MultiVlmSettingsUiTest.kt:236|
|t0133_test_f0002|minor|已修|编辑保存用例补列表渲染新模型名断言|MultiVlmSettingsUiTest.kt:190|
|t0133_test_f0003|minor|已修|入仓 device_evidence/README.md 串联时间戳证据链|device_evidence/README.md|
|t0133_test_f0004|minor|已修|竞态断言改 20 次主线程空转轮询，消除单次 idle 假绿窗口|MultiVlmSettingsUiTest.kt:215|

### Round 2 (2026-12-09T21:30:06+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0133_code_f0003|minor|已修|逐轮已取消标志 + 登记瞬间即时取消，闭合登记前取消窗口；取消分类改显式用户取消信号，与 OkHttp 超时内部取消严格区分|AgentSettingsActivity.kt:1318; vlm_probe.kt:195|
|t0133_test_f0005|minor|已修|README 时间戳按因果重排并注明导出时刻，纠正删除回执表述|device_evidence/README.md|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：`:app:testDebugUnitTest` 定向 VlmProbeTest + MultiVlmSettingsUiTest 全部通过（含新增取消/回填/竞态/零模型用例）
- 黑盒：真机手输新增模型全流程（探测通过、保存、回填、删除恢复）见 device_evidence/
- review：Round1 代码 FAIL/测试 PASS → Round2 双轴 PASS（新增 2 minor 已修）→ Round3 双轴 PASS，overall PASS
- AC 判定：见 task.md 行内打勾

### 结果摘要

- 探测在途请求可随时取消（Activity 销毁/关闭编辑器联动 OkHttp Call.cancel）
- generation 精确恢复按钮状态、保存成功反馈改走 tvConfigStatus 存续、编辑回填与零模型文案测试补齐
- 真机纯 UI 手输留证并已删除临时配置恢复原状

### 长期文档闭环

- 已在 `docs/specs/standalone_voice_assistant.md` front matter `tasks` 登记 t0133；`docs/blueprint/testing.md` 补充本 task 测试覆盖条目。
