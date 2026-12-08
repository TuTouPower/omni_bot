---
tid: "t0131"
slug: "multi_vlm_profiles_and_multimodal_probe"
title: "支持多视觉大模型配置切换与强制多模态连通性探测"
kind: "entry"
created_at: "2026-12-09T03:18:26+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0131_multi_vlm_profiles_and_multimodal_probe"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "0025037a9d6b1e0d9dabf76a0873eac21922ecbf"
spec_source_sha: "01d3370d5ca3c11264387b4f5c19e75c659c7b62"
depends_on: "t0123"
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-09：按破坏性多模型结构实现，不保留旧单模型字段。`AgentConfig` 改为 `vlmProfiles` + `activeVlmProfileId`，快照版本升至 2；旧版本加密快照按既定“零兼容”规格不可读取。真机为此执行过一次 `pm clear com.aiou.agent` 以清除旧版快照（该设备本机数据仅为本任务测试状态，已提前确认无法用新格式读取）。
- 2026-12-09：新增 `vlm_profile.kt`（模板、`VlmProfile`、统一请求头）、`vlm_probe.kt`（手写 PNG 编码、动态左右双色挑战、`max_tokens=1024`、200 静默吞图/400-415-422 图片拒绝/鉴权/网络/超时分类）。设置页新增模型列表、切换、新增/编辑/删除、独立测试按钮与保存前硬门禁；体检、主页异常条、启动门禁与运行期错误中止接入激活模型。
- 2026-12-09：真机“添加”通过 debug `exec:apply_config` 注入两套真实配置以规避中文输入法注入限制，随后在设置页对两套模型逐一点击「测试连接与多模态」并由「保存模型」触发同一探测完成保存门禁；模型切换、看屏任务与本地模拟 HTTP “无图”拒绝保存均在魅族 20 实测。
- 2026-12-09：全量 `test_cmd` 首次因 worktree 缺离线 ASR 资产失败（`verifyAsrAssets`），执行 `python3 scripts/fetch_asr_models.py` 使用已软链的 `local/sherpa` 缓存补齐后通过；资产为 gitignore 运行产物，未入库。

## Review 处置

### Round 1 (2026-12-09T07:40:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0131_code_f0001|important|已修|`VlmProfile.validationError` 增加 `toHttpUrlOrNull` 校验，探测与运行期请求构建捕获 `IllegalArgumentException` 并返回中文诊断，非法 Base URL 不再崩溃|src/app/src/main/java/com/aiou/agent/agent/vlm_profile.kt / vlm_probe.kt / vlm_client.kt|
|t0131_code_f0002|important|已修|颜色真值匹配改为按左右标记分段判定，支持「红色在左，蓝色在右」及英文 left/right，仍拒绝左右错配；补自然语序/英文/错配用例|src/app/src/main/java/com/aiou/agent/agent/vlm_probe.kt / VlmProbeTest.kt|
|t0131_code_f0003|minor|已修|高对比色对由 4 组扩展到 12 组（24 种左右组合），降低单轮瞎猜概率|src/app/src/main/java/com/aiou/agent/agent/vlm_probe.kt|
|t0131_code_f0004|minor|已修|非多模态中止改用独立 `STATUS_BLOCKED_NON_MULTIMODAL`，历史状态显示「多模态不兼容中止」|src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt / task_notebook.kt|
|t0131_code_f0005|minor|已修|删除无调用方的 `AgentConfig.vlmEndpoint()` 死代码|src/app/src/main/java/com/aiou/agent/agent/agent_config.kt|
|t0131_code_f0006|minor|已修|HTTP 400/415/422 明确归类为非多模态图片拒绝，与 blueprint 语义一致；补分类用例|src/app/src/main/java/com/aiou/agent/agent/vlm_probe.kt / VlmProbeTest.kt / docs/blueprint/architecture.md|
|t0131_code_f0007|minor|遗留|探测总超时由 50s 收紧到 25s；Activity 销毁后主动取消在途探测请求需接线，转后续 task|t0133|
|t0131_code_f0008|minor|已修|切换激活模型保存失败时回滚内存配置与界面，并显式重抛 `CancellationException`|src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt|
|t0131_test_f0001|important|已修|新增 PNG 像素级真值用例，直接解码左右像素核对 RGB，不再用 challenge 自证；同时校验自然/英文语序|src/app/src/test/java/com/aiou/agent/agent/VlmProbeTest.kt|
|t0131_test_f0002|minor|遗留|配置层同 id 编辑已补用例；设置页编辑回填/更新 UI 路径转后续 task|t0133|
|t0131_test_f0003|minor|已修|补 HTTP 400/415/422、空 content、缺 choices、非 JSON、非法 URL 分类用例|src/app/src/test/java/com/aiou/agent/agent/VlmProbeTest.kt|
|t0131_test_f0004|minor|已修|补 `ReadinessCollector` 空模型列表绑定到未配置引导用例|src/app/src/test/java/com/aiou/agent/ui/ReadinessCheckupTest.kt|
|t0131_test_f0005|minor|遗留|AC-0005 真机证据为进度叙述；纯 UI 手输全流程与脱敏日志/截图留证转后续 task|t0133|

### Round 2 (2026-12-09T07:35:11+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0131_code_f0009|minor|已修|编辑器增加 generation 令牌，探测返回时若编辑/删除/关闭已发生则丢弃结果，不再复活被删模型|src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt|
|t0131_code_f0010|minor|已修|零模型时主页异常条折叠文案改为「多模态大模型未配置」|src/app/src/main/java/com/aiou/agent/ui/chat_stream_renderer.kt|

### Round 3 (2026-12-09T07:47:47+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0131_code_f0011|minor|遗留|generation 失配分支重开按钮会解除新一轮探测防重入；与探测串行化/取消一并处理|t0133|
|t0131_code_f0012|minor|遗留|保存成功后探测状态文本被关闭编辑器清空，属死写；随编辑 UI 流程整理|t0133|
|t0131_test_f0006|minor|遗留|generation 失效丢弃与零模型折叠文案缺测试托底；随 UI/探测用例补|t0133|

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：`python3 -m py_compile scripts/*.py tests/e2e/*.py` 通过；`pytest tests/unit -q` 552 passed；`./src/gradlew -p src :app:testDebugUnitTest :testapp:testDebugUnitTest :testapp:processReleaseMainManifest assembleDebug lintDebug` BUILD SUCCESSFUL（app 单测 355 项含新增多模型/探测/门禁用例）；`pytest .repo_template/tests -q -m contract` 408 passed, 1 skipped
- 黑盒：魅族 20（`adb-381QYFF4223B3-0zCFN2._adb-tls-connect._tcp`）安装 debug APK；两套真实 Flash 模型均通过独立测试按钮与保存探测（状态依次显示“连接成功，已确认真实看图能力（左紫，右橙）”）；模型摘要从 `当前 DeepSeek-Flash` 切换为 `当前 OpenCode-Go-Flash` 再切回；两套模型各执行一次看屏任务并完成：`reply=屏幕顶部标题是：欧宝测试 App / steps=2` 与 `reply=欧宝测试 App / steps=1`；本地回环模拟 HTTP 200 `无图` 端点保存时返回中文非多模态诊断并停留在编辑态。日志仅记录脱敏摘要，未输出 API Key
- review：Round 1 code FAIL（2 important + 6 minor）、test FAIL（1 important + 4 minor）；Round 2 双轴 PASS（code 2 minor 已修）；Round 3 双轴 PASS，阻断 0；剩余非阻断探测取消、编辑 UI、真机留证与 generation 边界统一转 `t0133`
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 多模型配置、动态视觉真值强制准入、激活模型联动体检/门禁/运行期错误中止均已落地；真机双模型切换与看屏验证通过。遗留：`AC-0005` 真机添加流程因中文输入法注入限制改用 debug 配置通道注入（UI 新增/保存流程由 Robolectric 用例覆盖），建议后续在测试设备允许的前提下补一次纯 UI 手输全流程留证。

### 长期文档闭环

在 active spec 的 front matter `tasks` 清单中登记当前 tid（`task.py specs --json`）；无长期 spec 变更时写 `- specs_index: not_applicable: 具体原因`。正式 spike 须有 report、现存 finding、采纳结论、后续 tid 或无需后续理由；finish 会检查这些引用。

- specs_index：已在 `docs/specs/standalone_voice_assistant.md` front matter `tasks` 登记 `t0131`
- blueprint：`docs/blueprint/architecture.md`、`docs/blueprint/domain.md` 已更新多模型配置、强制多模态准入与运行期中止机制
