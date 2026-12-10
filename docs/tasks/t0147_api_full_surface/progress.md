---
tid: "t0147"
slug: "api_full_surface"
title: "开放 API 基础能力全量补齐与二进制直出截图端点"
kind: "entry"
created_at: "2026-12-09T23:44:56+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0147_api_full_surface"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "95f50b56dc3386e92919892787290da21c88281b"
spec_source_sha: "7f4aad826040f00fa6d517f6314f3ca6425731cf"
depends_on: "t0150"
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 路由与实现落点：全部新路由登记在 `OpenApiController.ROUTE_SPECS`；新增能力经 `OpenApiRuntime` 接缝下沉到生产 `StandaloneOpenApiRuntime`。二进制截图复用 `AiOuAccessibilityService.captureOnDemandShot`，并给 `ScreenshotScalePolicy.encodeByShortSide` 增加 `jpegQuality`，避免二次编码；错误分支只返回类型化 JSON。
- 原子 `wait` 与任务级共用 `PeripheralActuator.waitAdaptively`，并在原子入口注入 `uiSignatureProvider`（应用窗内容变化提前结束）；自身界面守卫放行非效应 `Wait`。
- `tap_element` 使用完整结构树摘要绑定编号与调用方同次观察。合并文本各阶段的可交互候选后判定歧义，执行槽内复查实时签名。
- 设置热更以本次 HTTP 回执收尾触发监听变更。换端口时先保留目标 socket，绑定冲突维持原端口和配置。
- LAN 备份导出普通配置与偏好。导入在同一存储事务校验并恢复，保留目标设备凭据、任务历史、身份、安全和监听设置。
- 语音转录请求在触发收音前注册等待者，以手机麦或 BLE 收音轮次确认归属。跨轮结果只进入最新回读。
- 旧测试语义变化保留独立证据。移除日志清除和转录均未登记时的断言，新增实际清除、合法读回和旧方法拒绝用例。
- 验证：`pytest tests/unit -q` 467 passed；`:app:testStandaloneDebugUnitTest` 681 passed；`:app:testBridgeDebugUnitTest` 694 passed；`lintBridgeDebug`/`lintStandaloneDebug`、`assembleBridgeDebug`/`assembleStandaloneDebug`、`verifyBridgeDebugArtifacts`/`verifyStandaloneDebugArtifacts`、模板 contract 416 passed/1 skipped、`git diff --check` 均通过。
- 真机：安装新 bridge APK 后实测 `curl -o` 直出 720×1600 JPEG（`file`/`sips` 解码通过）、`apps`/`device`（机型/Android 16/1080×2400/电量 100 充电中）/`readiness`（`vlm_applicable=false`）/`audit`、剪贴板往返且审计无正文、记忆写入/回读/删除、端口 8765→8877→8765 热重启、备份导出/导入往返与错误口令零损坏、`tap_element` 解析与 `409 STALE_TARGET`、bridge 语音双路由 501、空闲 `DELETE /v1/runtime-logs` 200。设备板未与手机连接，`tap_element` 未完成真实物理点击；standalone 语音真机链路未验证；`api_enabled=false` 真机自锁未演练。证据见 `evidence/`。
- 按队列交付约定将外设点击、真人语音、现场停服恢复及受保护画面拆至 `t0157`。AC-0008 保留已有真机回执足以验收的范围，物理点击路径的自动化要求仍在 AC-0003。
- 自适应等待继续使用既有窗口摘要，完整摘要只用于编号与缓存时效校验。修复后双变体 JVM 回归通过。
- 接管复验（2026-12-10）：新会话接管后全量重跑 `test_cmd`（exit 0），并以 `--no-build-cache` 强制执行三套 JVM 单测（bridge 704、standalone 691、testapp 19，零失败；Python 467、模板 contract 416 passed/1 skipped、lint 与双变体 assemble/package 通过）。Round 2 双审 PASS。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-10T16:58:00+08:00)

接管后同一交付候选独立双审给出 FAIL。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0147_code_f0001|critical|已修|识别普通密码页后拒绝输出图像|`OnDemandCaptureTest`|
|t0147_code_f0002|critical|已修|调用方签名绑定完整编号索引并在执行槽复查|`ElementTargetResolverTest`|
|t0147_code_f0003|important|已修|合并各文本匹配阶段的可交互控件后判定歧义|`ElementTargetResolverTest`|
|t0147_code_f0004|important|已修|限定实际深链接收方，经共用执行槽启动并确认前台|`OnDemandCaptureTest`|
|t0147_code_f0005|important|已修|加密存储锁内完成记忆容量判定与写入|`local_agent_store.kt`|
|t0147_code_f0006|important|已修|拆分普通设置校验，端口只接受 JSON 整数|`ApiFullSurfaceTest`|
|t0147_code_f0007|important|已修|监听变更绑定发起请求完成回调，审计旧值从存储事务读取|`ApiFullSurfaceTest`|
|t0147_code_f0008|important|已修|先绑定目标端口，冲突时保留原监听与配置|`ApiFullSurfaceTest`|
|t0147_code_f0009|critical|已修|LAN 备份省略凭据和历史，导入保留本机专用字段|`ApiFullSurfaceTest`|
|t0147_code_f0010|important|已修|备份恢复保持现有监听开关和端口|`ApiFullSurfaceTest`|
|t0147_code_f0011|important|已修|日志删除与任务共用执行槽，实际文件删除失败可回报|`ApiFullSurfaceTest`|
|t0147_code_f0012|important|已修|按录制 token 归属终态，等待资源按结果释放|`VoiceDialogCoordinatorTest`|
|t0147_code_f0013|minor|已修|锁内选取有限尾部行，轮转与读取使用同一锁|`api_audit_log.kt`|
|t0147_test_f0001|critical|已修|真实 API 用例覆盖普通密码窗并核验无图像|`OnDemandCaptureTest`|
|t0147_test_f0002|important|已修|真实运行时测试作用域、显式接收方与目标包进入前台|`OnDemandCaptureTest`|
|t0147_test_f0003|important|已修|用真实监听测试换端口、停服和占用端口拒绝|`ApiFullSurfaceTest`|
|t0147_test_f0004|important|已修|真实日志仓的详情、截图和容量状态随成功删除同步验证|`ApiFullSurfaceTest`|
|t0147_test_f0005|important|已修|同步触发及异步结果以轮次交叉验证，无固定睡眠|`VoiceTranscriptTrackerTest`|
|t0147_test_f0006|important|已修|旧断言仅移除已改变语义，保留方法和旧别名拒绝覆盖|`OpenApiServerTest`|

### Round 2 (2026-12-10T17:38:14+08:00)

接管后同一交付候选独立双审复核：code PASS、test PASS。code 前轮 13 条中 12 条已消除，`t0147_code_f0007` 仅残留 minor 子项（线程/监听归属与配置锁内旧值均已消除）；test 前轮 6 条复核全部消除且零新发现。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0147_code_f0007|minor|遗留|指针/主题审计旧值仍在存储事务外读取，残留项以 f0014 登记，配置字段旧值与监听动作已消除|t0158|
|t0147_code_f0014|minor|遗留|pointer/theme 审计旧值锁外读取且偏好保存失败路径缺变更审计行，配置值本身正确|t0158|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：AC-0001 至 AC-0008 已按当前契约验证，人工与外设补验登记在 `t0157`。
- 测试：接管复验全量 `test_cmd` exit 0：Python 467 passed；`--no-build-cache` 强制执行 JVM 单测 bridge 704 / standalone 691 / testapp 19 全绿；lint、双变体 assemble 与 packageBridgeRelease 通过；模板 contract 416 passed、1 skipped。
- 黑盒：复核已归档真机证据（`evidence/`，AC-0008 trust_prior）：截图直拉解码、查询、备份往返及陈旧签名回执齐备。最终候选 APK 实机复测、外设物理点击、真人语音、现场停服恢复与受保护画面补验登记至 `t0157`，本轮未重操作真机。
- review：Round 2 双审 PASS。code 前轮 13 条 12 条消除、`t0147_code_f0007` 残留 minor 子项与新 minor `t0147_code_f0014` 遗留登记 `t0158`；test 前轮 6 条全消除、零新 finding。
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 新增 13 条路由（截图、apps/readiness/audit、tap_element/wait/open_url、clipboard/memory、backup export/import、runtime-logs DELETE、voice transcript），并扩展 device/settings 字段；全部登记 `ROUTE_SPECS` 并由契约测试覆盖。
- 设备端已证明二进制 JPEG 直出与主要查询、数据和热更链路。
- 遗留：`t0157` 补验外设物理点击、真机语音、停服恢复与受保护画面；`t0158` 登记 `t0147_code_f0014` 设置审计旧值竞态（minor）。

### 长期文档闭环

- specs_index: `docs/specs/lan_bridge_fleet_control.md` front matter 已登记 `t0147`，现行契约同步至 `docs/blueprint/architecture.md`、`docs/blueprint/testing.md` 与 `docs/guides/open_api.md`。
- spike/finding：无新增正式 spike；本次结论直接落 blueprint 与 task 证据，无需 finding 条目。
