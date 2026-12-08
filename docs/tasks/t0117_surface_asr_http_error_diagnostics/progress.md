---
tid: "t0117"
slug: "surface_asr_http_error_diagnostics"
title: "透出语音识别 HTTP_ERROR 状态码与诊断日志"
kind: "bug"
created_at: "2026-12-08T16:21:09+08:00"
status: "done"
delivery_mode: "direct"
resolution: ""
branch: ""
worktree: ""
review_level: ""
review_limit: "5"
verify_limit: "5"
diff_anchor: ""
spec_source_sha: ""
depends_on: ""
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 更新 `AsrClient.transcribe`：非 2xx 响应按 JSON `error.message` / `message` / `error` 或文本片段提取非敏感摘要（脱敏 Bearer/`sk-`/`rk-`/`pk-`/`gsk_` 口令样式，空/纯 `{}` 保持仅返回状态码兼容已有单测），并通过 `runCatching { Log.w(...) }` 记录状态码、host、WAV 字节数与脱敏摘要；`SocketTimeoutException`/`IOException`/`JSONException` 同口径打日志并附带脱敏片段。
- 更新 `VoiceDialogCoordinator.handleCapturedSpeech`：不再丢弃 `asr.detail`，状态回调统一输出 `"语音识别失败（$reason）"`，并通过 `runCatching { Log.w(...) }` 记录 `AiOuVoiceDialog` 失败明细（兼容非 Robolectric 纯 JVM 单测环境）。
- 按先红后绿在 `AsrClientTest` 与 `VoiceDialogCoordinatorTest` 补全状态码提取、脱敏及状态透出断言并全量通过。
- 2026-12-08T16:37:44+08:00 | finished: draft -> done (delivery_mode=direct; base=bef69100313f)

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round N (YYYY-MM-DDThh:mm:ss+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0000_code_f0000|critical/important/minor|已修/遗留/撤回|一句话|文件:行 / tNNNN|

无 finding 时写“Round N 零 finding”。

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：`./src/gradlew -p src :app:testDebugUnitTest :testapp:testDebugUnitTest :testapp:processReleaseMainManifest assembleDebug lintDebug --console=plain`（BUILD SUCCESSFUL）；`python3 -m py_compile scripts/*.py tests/e2e/*.py`、`pytest tests/unit -q`（542 passed）与 `pytest .repo_template/tests -q -m contract`（408 passed, 1 skipped）均通过
- 黑盒：待随同 `t0116` 统一装包魅族 20 后触发真机 ASR 诊断复测；离线单元测试已完整覆盖非 2xx、非 JSON 响应与 `VoiceDialogCoordinator` 状态透出
- review：无（delivery_mode=direct，跳过独立审阅）
- AC 判定：草稿直修不适用

### 结果摘要

- 在 `AsrClient` 与 `VoiceDialogCoordinator` 中透出脱敏 HTTP 状态码、服务端错误摘要与 `AiOuAsrClient`/`AiOuVoiceDialog` 告警日志，解决真机只见笼统 `"HTTP_ERROR"` 无从定位根因的问题。

### 长期文档闭环

- specs_index: not_applicable: 仅完善 ASR 异常详情透出与离线诊断日志，未修改长期产品规格或 OpenAI 兼容 ASR 接口契约。
