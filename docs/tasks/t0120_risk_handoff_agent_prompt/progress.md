---
tid: "t0120"
slug: "risk_handoff_agent_prompt"
title: "优化高风险与待支付停手场景的用户提示交互"
kind: "entry"
created_at: "2026-12-08T19:21:26+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0120_risk_handoff_agent_prompt"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "58f056e585fb3b936c5117cfcdfcb962a871d355"
spec_source_sha: "01d3370d5ca3c11264387b4f5c19e75c659c7b62"
depends_on: "t0125"
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-09T03:24:19+08:00 | promoted: draft -> todo (review_level=full)
- 2026-12-09T11:43:10+08:00 | TDD 先补协议、运行时、硬门禁与胶囊/聊天卡片测试；红态覆盖缺失的 `riskKind` / `handoffKind` 与分级文案，实现后转绿。
- 2026-12-09T11:43:10+08:00 | 设计：`Decision.riskKind` 解析 `risk_kind`（`confirm`/`safety`，兼容 `handoff_kind`/`risk_type`）；`RiskGuard` 输出 `RiskHandoffNotice(kind, reason, message)`；`RunResult.handoffKind` 经 `TaskRecord` 持久化。模型 `risk=true` 带有效 `reply` 时原样透传并裁剪到 80 字，空或超长回退到当屏硬门禁原因/`thought` 语义；支付/转账/待确认归 `CONFIRM`，密码/防截屏/来电/删除/锁屏归 `SAFETY`。
- 2026-12-09T11:43:10+08:00 | 旧断言 `模型标记高风险` 的语义已被 AC-0002 废止；该用例整体替换为「模型上下文 reply 直通 TTS 与 CONFIRM 分级」及「无 reply 回退具体密码安全提示」两条新用例，未就地放宽其他旧断言。`请本人操作` 等既有提示断言保持通过。
- 2026-12-09T11:43:10+08:00 | 胶囊与单聊卡片：常规态「待本人确认」暖色，安全态「安全风险已停手」红色并展示具体原因；胶囊保留「我已处理，继续 / 返回欧宝 / 收起」，单聊停手条同步补齐三项操作，继续时沿用本人已完成确认后的续尾提示。
- 2026-12-09T11:43:10+08:00 | 全量门禁通过：`552 passed`（pytest unit）、Gradle `:app`/`:testapp` 单测 + release manifest + `assembleDebug` + `lintDebug`、模板 contract `408 passed, 1 skipped`。首次构建因 worktree 未拉取 ASR 资产中断，执行 `python3 scripts/fetch_asr_models.py`（缓存命中）后通过，资产均被 gitignore。
- 2026-12-09T11:43:10+08:00 | 真机 `adb-381QYFF4223B3-0zCFN2._adb-tls-connect._tcp` 安装 debug APK 并核验设置页开放 API 弹窗风险提示文案：「密码框与危险操作会立即停手；下单待支付等确认环节会自然提醒本人完成。」未改动风险开关、输入法或系统设置。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-09T11:45:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0120_test_f0001|important|已修|卡片宽度用例改用 UNSPECIFIED 测内在宽度，溢出时 stream 宽度会超 1080，不再被 EXACTLY 父规格钳制成恒真|src/app/src/test/java/com/aiou/agent/ui/RiskHandoffChatCardUiTest.kt|
|t0120_code_f0001|minor|遗留|关键词子串误套支付确认文案与 CONFIRM 分级|t0136|
|t0120_code_f0002|minor|遗留|缺 risk_kind 时裸「确认」推断覆盖安全场景|t0136|
|t0120_code_f0003|minor|遗留|自身界面防自噬套用 SAFETY 技术指令文案|t0136|
|t0120_code_f0004|minor|遗留|历史停手卡片文案要求实时会话条才有的操作|t0136|
|t0120_test_f0002|minor|遗留|CONFIRM 胶囊标题含 reply 与 host 链路无断言|t0136|
|t0120_test_f0003|minor|遗留|80 字裁剪断言引用生产常量，缺 80/81 边界|t0136|
|t0120_test_f0004|minor|遗留|转账硬门禁与无 reply 当屏门禁回退无用例|t0136|
|t0120_test_f0005|minor|遗留|两卡文本拼接断言无法证明单卡不串级|t0136|

### Round 2 (2026-12-09T12:05:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0120_test_f0006|minor|遗留|宽度用例未渲染 HANDOFF 三按钮操作条，且 1080px 上限宽于实际卡片列|t0136|
|t0120_test_f0007|minor|遗留|t0136 未收录测试缺口且收尾摘要写「遗留：无」；已扩 t0136 条目并修正摘要|t0136|

无 finding 时写“Round N 零 finding”。

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：`python3 -m py_compile scripts/*.py tests/e2e/*.py`、`pytest tests/unit -q`（552 passed）、Gradle `:app:testDebugUnitTest`/`:testapp:testDebugUnitTest`/`:testapp:processReleaseMainManifest`/`assembleDebug`/`lintDebug`（BUILD SUCCESSFUL）、`pytest .repo_template/tests -q -m contract`（408 passed, 1 skipped）全部通过。
- 黑盒：真机 `adb-381QYFF4223B3-0zCFN2._adb-tls-connect._tcp` 安装 debug APK，核验设置页开放 API 弹窗风险提示新文案；停手卡片与胶囊的操作路径由 Robolectric UI 用例覆盖（`RiskHandoffChatCardUiTest`、`TtsReplyVisibilityAndStopUiTest`、`OmniVisualAndEndToEndTest`）。
- review：Round 1 code PASS（4 minor）、test FAIL（1 important 宽度断言恒真，已修）；其余分级边界与测试补强转 `t0136`；Round 2 复核中。
- AC 判定：见 `task.md` 行内打勾。

### 结果摘要

- `ActionParser` 保留 `risk=true` 时的 `reply` 与 `risk_kind`；`RunResult.handoffKind` 与 `TaskRecord.handoffKind` 贯通持久化。
- `RiskGuard` 按锁屏、来电、`FLAG_SECURE`、密码框、删除、支付、转账、允许清单外分别生成自然接管文案，并区分 `CONFIRM`/`SAFETY`；模型无有效 `reply` 时按当屏原因或 `thought` 回退，超长裁剪到 80 字。
- `PromptAssembler` 仅在风险拦截开启时注入收银台/待付款/最终确认交接指令。
- 胶囊与单聊卡片分级展示「待本人确认」/「安全风险已停手」，均保留「我已处理，继续 / 返回欧宝 / 收起」，不强制跳离当前页面。
- 遗留：`t0136`（分级边界与测试补强）。

### 长期文档闭环

在 active spec 的 front matter `tasks` 清单中登记当前 tid（`task.py specs --json`）；无长期 spec 变更时写 `- specs_index: not_applicable: 具体原因`。正式 spike 须有 report、现存 finding、采纳结论、后续 tid 或无需后续理由；finish 会检查这些引用。

- specs_index: `docs/specs/standalone_voice_assistant.md` front matter `tasks` 已登记 `t0120`；日常使用与胶囊体验描述同步更新。
- blueprint: `docs/blueprint/architecture.md` 新增风险停手分级交接条目，并更新胶囊与语音播报说明；`docs/blueprint/domain.md` 同步 DAILY 模式与停手语义。
- guides/README: `docs/guides/open_api.md` 与 `README.md` 补充常规交接与安全风险分级提示。
- findings/spike: 无新增正式 spike 或 finding；全部结论已落入 blueprint 与 task 实现。
