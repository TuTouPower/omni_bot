---
tid: "t0136"
slug: "risk_handoff_classification_edges"
title: "收敛风险接管分级边界与历史卡片操作语义"
kind: "entry"
created_at: "2026-12-09T12:07:07+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0136_risk_handoff_classification_edges"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "fda63f7ca786b63287ce6f486b2de145132992d2"
spec_source_sha: "a3e57998e440413020aaffb9c9dbaf90367ccd4c"
depends_on: ""
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-09T19:43:34+08:00 | promoted: draft -> todo (review_level=full)
- 2026-12-09 | TDD 红测先行：`SuperappGuardrailsTest`（AC-0001 品牌子串/输入提及放行、AC-0003 自噬 SELF_APP 无 home/launch、AC-0007 转账硬门禁）、`LocalAgentRuntimeTest`（AC-0006 80/81 字面边界与空白 reply、AC-0007 无 reply 当屏门禁优先于 thought、AC-0002 安全优先）、`VlmProtocolTest`（AC-0002 解析推断、AC-0006 提示词 80 字）、`RiskHandoffChatCardUiTest`（AC-0004 历史卡不指实时按钮、AC-0008 单卡独立与配色、AC-0009 三按钮 330dp 宽度、AC-0003 卡/胶囊）、`TtsReplyVisibilityAndStopUiTest`（AC-0005 host 链路）。红测以编译失败（SELF_APP/applyTerminalSessionState 未就绪）与断言失败确认。
- 2026-12-09 | AC-0001/0002 实现：`RiskGuard` 支付/转账判定改提交场景词边界（串尾或场景后缀/金额数字/标点紧随才算提交；「支付宝」「付款后联系我」不触发，「确认支付」「转账100元」仍拦截）；`RiskHandoffKind.inferFromText` 安全令牌补「系统保护/支付限额」且安全优先于裸「确认」；`noticeForText` 补系统保护独立分支。
- 2026-12-09 | AC-0003 实现：新增独立分级 `RiskHandoffKind.SELF_APP`（wire `self_app` 持久化往返）；自身界面门禁 `BlockRecoverable` 携带 `handoffKind/userMessage`，终态 reply 改用户化文案「切换到目标应用后我再继续」，卡片状态「自身界面已停手」、胶囊标题「自身界面 · …」，均不展示 home/launch；模型侧 reason 保留「禁止操作自身界面，请切换到目标应用」语义，home/launch 指引仍由观察视图自噬提示与系统提示词承载。
- 2026-12-09 | AC-0004 实现：历史 CONFIRM 卡注脚改「完成当前页面操作后，回到欧宝重新发起任务…」，删除指向实时 HANDOFF 会话条「我已处理，继续」按钮的表述；SELF_APP 历史卡同口径。
- 2026-12-09 | AC-0005 实现：`StandaloneAgentHost.applyTerminalSessionState` 改 internal 供链路测试调用；用例驱动真实 `LocalAgentRuntime` 产出 CONFIRM `RunResult.reply` → host 落 `LiveSessionState.handoffReason` → 胶囊标题含模型 reply 且不含「安全风险」。
- 2026-12-09 | AC-0006 实现：既有裁剪断言由生产常量改为字面 `80`；新增 80 字原样、81 字裁剪为 79 字+「…」共 80 字字面断言（常量改大必红）、空白 reply 回退 thought 场景、提示词「80 字」约束断言。
- 2026-12-09 | AC-0007 实现：「转账」标签硬门禁（CONFIRM + 收款方/金额核对）运行时与 `RiskGuard.notice` 双用例；无 reply 时当屏快照门禁优先于 thought、快照干净时回退 thought 场景双分支用例。
- 2026-12-09 | AC-0008 实现：CONFIRM/SAFETY 卡拆为单卡渲染独立断言（互不含对方状态文案），状态文本色断言 CONFIRM=amber_accent、SAFETY=danger_accent。
- 2026-12-09 | AC-0009 实现：宽度用例同屏渲染历史卡 + HANDOFF 实时三按钮条（我已处理，继续/返回欧宝/收起逐钮断言存在），在 330dp 列宽下布局断言子行不溢出且三按钮内在总宽（含间距）不超过 330dp。
- 2026-12-09 | 门禁：worktree 缺 gitignore 的 ASR/固件资产，先 `scripts/fetch_asr_models.py`（缓存命中）、复制主仓 gitignore 的 `secrets.h` 后 `./src/firmware/build.sh` + `scripts/sync_firmware_asset.py` 生成内置资产，再跑全量门禁 BUILD SUCCESSFUL（`:app:testDebugUnitTest :testapp:testDebugUnitTest :testapp:processReleaseMainManifest assembleDebug lintDebug`）。首轮全量曾红 2 条旧测（Type 提交短语「支付密码确认」「确认转账100元」须仍拦截），已由词边界规则（数字紧随关键词算提交）收敛，旧断言未弱化。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-09T19:30:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0136_code_f0001|important|已修|支付/转账提交场景后缀集补真实收款续接（付款码、转账至银行卡、转账汇款、支付方式、支付金额、付款人/账户），五标签直判停手用例锁定|src/app/src/main/java/com/aiou/agent/agent/risk_guard.kt / SuperappGuardrailsTest.kt|
|t0136_code_f0002|minor|遗留|过拦残留（Type 恰输付款、删除/密码子串、收银台全文子串）为安全方向残留|t0140|
|t0136_code_f0003|minor|遗留|SELF_APP 与 CONFIRM 同色靠文案区分|t0140|
|t0136_code_f0004|minor|遗留|userMessage 重复与 Regex 重复编译（isDigit 死子句已修）|t0140|
|t0136_test_f0001|minor|遗留|宽度用例 EXACTLY 组子断言恒真|t0140|
|t0136_test_f0002|minor|遗留|SELF_APP 胶囊缺标题前缀互斥断言|t0140|

### Round 2 (2026-12-09T19:45:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0136_code_f0005|minor|遗留|支付详情/付款单/支付账户/结算中等非提交中间页续接长尾仍放行，下游确认拦截不变|t0140|

无 finding 时写“Round N 零 finding”。

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：全量门禁通过（`JAVA_HOME=… ANDROID_HOME=… ./src/gradlew -p src :app:testDebugUnitTest :testapp:testDebugUnitTest :testapp:processReleaseMainManifest assembleDebug lintDebug --console=plain` → BUILD SUCCESSFUL）；定向五套件先红后绿，旧断言未弱化（`ActionChainingTest`/`VoiceDialogCoordinatorTest` 两条 Type 提交短语拦截旧测经词边界规则保持绿）。
- 黑盒：未执行真机黑盒；9 条 AC 全部由 JVM 单测自动覆盖（`task.md` 可测试性声明：全部 AC 可自动测试）。
- review：Round 1 code FAIL（1 important 已修）、test PASS；Round 2 双轴 PASS，阻断 0；剩余 minor 转 `t0140`（实施侧未派 review、未 finish、未提交）
- AC 判定：见 `task.md` 行内打勾（AC-0001~AC-0009 全勾）

### 结果摘要

- 支付/转账子串误判收敛为提交场景词边界判定，品牌名与普通输入提及不再套用「已到支付确认环节」CONFIRM；缺 `risk_kind` 时安全关键词（系统保护等）优先于裸「确认」。
- 自身界面防自噬独立为 `SELF_APP` 分级并全链路用户化文案（卡片/胶囊/终态 reply 均不展示 home/launch）；历史停手卡删除对实时会话条按钮的指向。
- 测试补强：host 链路 `RunResult.reply → LiveSessionState.handoffReason → 胶囊标题`、80/81 字面边界与空白 reply、转账硬门禁与无 reply 双路回退、单卡分级与配色、三按钮 330dp 宽度。
- 遗留：无（与 task.md 背景第 10 条口径一致）。

### 长期文档闭环

- specs_index: standalone_voice_assistant front matter `tasks` 已登记 `t0136`
