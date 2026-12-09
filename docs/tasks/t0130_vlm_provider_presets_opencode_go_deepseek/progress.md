---
tid: "t0130"
slug: "vlm_provider_presets_opencode_go_deepseek"
title: "VLM 模型配置新增 OpenCode Go / DeepSeek 官方 / 自定义 OpenAI provider 预设"
kind: "entry"
created_at: "2026-12-09T02:06:46+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0130_vlm_provider_presets_opencode_go_deepseek"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "cb9a8ffa40830ff48a7608413786bb412f6947f5"
spec_source_sha: "cbd4164ea81d5974fe8e63d5b345d5f73676aa34"
depends_on: "t0133"
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-09T20:48:52+08:00 | promoted: draft -> todo (review_level=full)
- 现状盘点：DeepSeek 官方与自定义两模板、统一会话头（无条件）已存在；缺 OpenCode Go 预设、默认模型填充、reasoning_effort 与分型请求头。
- 实现：`VlmTemplate` 新增 OPENCODE_GO（默认 `https://opencode.ai/inference/go/openai/v1` + `hy4-flash`），DeepSeek 默认模型 `deepseek-chat`；`VlmProfile.isOpenCodeGo()` 由模板或 Go 官方地址识别（兼容以自定义模板手填 Go 地址的存量配置），`reasoningEffort()` 仅 hy4-flash 返回 `no_think`；请求头分型——Go 才发 `x-opencode-session`，UA 全量保留；`VlmRequestBuilder` 与探测请求体在 Go+hy4-flash 时追加 `reasoning_effort`。
- 编辑器：新增配置打开即填当前预设默认地址/模型，切换预设时为空字段补默认地址与默认模型，密钥框始终留白由用户输入。
- 兼容：`AgentState.readProfiles` 模板缺失/未知值解码为自定义而非抛错，存量与备份不丢失；就绪摘要增加 provider 标签与模型名（`ReadinessInput.vlmProviderLabel/vlmModelName`，空值时保持旧文案）。
- 测试规格变更说明：`templates expose...` 与会话头两处旧断言按 t0130 新契约更新（预设清单三模板、会话头仅 Go），并新增分型/兼容/填充/摘要用例；全量 `:app:testDebugUnitTest` 通过。
- Round 1 review 修复（双轴 FAIL）：预设切换改为字段为空或仍等于上一预设默认值时覆盖，用户自填不覆盖；`isOpenCodeGo` 改按 HttpUrl host+路径识别；`reasoningEffort` 改精确匹配 hy4-flash；`VlmRequestHeaders.apply` 的 includeSession 改必填；OpenAPI 未知模板错误信息由枚举动态拼接。取消分类另增显式用户取消信号与超时区分（见 VLm 探测链既有修复面，本 task 请求头分型不改变该分类）。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-09T21:30:06+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0130_code_f0001|important|已修|预设切换时上一预设默认填充值随切换覆盖，用户自填保留|AgentSettingsActivity.kt:294|
|t0130_code_f0002|minor|已修|Go 识别改 HttpUrl host+路径精确判定|vlm_profile.kt:38|
|t0130_code_f0003|minor|已修|reasoning_effort 改精确匹配 hy4-flash|vlm_profile.kt:46|
|t0130_code_f0004|minor|已修|includeSession 改必填参数|vlm_profile.kt:66|
|t0130_code_f0005|minor|已修|OpenAPI 模板错误清单由枚举动态拼接|open_api_controller.kt:612|
|t0130_test_f0001|important|已修|UI 用例改主流切换路径（不清空直接切换并回切）|MultiVlmSettingsUiTest.kt:405|
|t0130_test_f0002|minor|已修|legacy 解码补 base/key/id/name 保留断言|MultiVlmProfileTest.kt:60|
|t0130_test_f0003|minor|已修|补 DeepSeek 官方与自定义+Go URL 两条 client 请求层用例|VlmClientTest.kt:130|
|t0130_test_f0004|minor|已修|补 Go hy4-flash 探测 reasoning_effort 正例|VlmProbeTest.kt:160|
|t0130_test_f0005|minor|已修|删存在性凑数断言，改默认 URL 均为 https 公开端点断言|MultiVlmProfileTest.kt:42|

### Round 2 (2026-12-09T21:30:06+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0130_code_f0006|important|已修|填充记账改自动填入值跟踪：CUSTOM 中转与编辑切换时基线值随预设覆盖，用户自填保留|AgentSettingsActivity.kt:294|
|t0130_code_f0007|minor|已修|Go 路径改 HttpUrl 分段精确判定（inference/go）|vlm_profile.kt:38|
|t0130_test_f0006|important|已修|UI 用例补 CUSTOM 中转腿与编辑切换腿及用户自填保留断言|MultiVlmSettingsUiTest.kt:405|
|t0130_test_f0007|minor|已修|删除 https 前缀凑数断言|MultiVlmProfileTest.kt:42|

### Round 3 (2026-12-09T21:30:06+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0130_code_f0008|important|已修|基线只认已知预设默认 + 程序化选中位置守卫，已存自定义值打开不覆写，新增回归用例|AgentSettingsActivity.kt:294; MultiVlmSettingsUiTest.kt:469|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：定向 VlmClientTest/VlmProbeTest/MultiVlmProfileTest/MultiVlmSettingsUiTest/ReadinessCheckupTest 全过；全量 `:app:testDebugUnitTest` BUILD SUCCESSFUL、0 failures
- 黑盒：无独立黑盒（预设切换、请求头与请求体均离线可测，真实网络连通需用户密钥且不入仓）
- review：Round1 双轴 FAIL → Round2 双轴 FAIL → Round3 测试 PASS/代码 f0008 → Round4 双轴 PASS，overall PASS
- AC 判定：见 task.md 行内打勾

### 结果摘要

- 三预设（OpenCode Go/DeepSeek 官方/自定义）的默认填充、Go 专属会话头与 reasoning_effort 分型、旧配置兼容与就绪摘要呈现已落位

### 长期文档闭环

- 已在 `docs/specs/standalone_voice_assistant.md` front matter `tasks` 登记 t0130；`docs/blueprint/testing.md` 补充本 task 测试覆盖条目。
