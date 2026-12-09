---
tid: "t0125"
slug: "open_api_and_risk_guard_toggle"
title: "新增开放 API 与可关闭风险拦截开关及外部 Agent Skill"
kind: "entry"
created_at: "2026-12-08T20:03:15+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0125_open_api_and_risk_guard_toggle"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "372739cbb4e5707527e6217b3d8057270693c4ac"
spec_source_sha: "01d3370d5ca3c11264387b4f5c19e75c659c7b62"
depends_on: "t0122"
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-09：按 TDD 先补配置/风险双态/环回 HTTP/Skill 契约/设置页测试，再实现 `AgentConfig` 两个开关、API 服务与路由、提示词与密码框放行链路。
- 配置：`AgentState` 升到版本 3，兼容读取版本 2 旧快照；旧快照默认「开放 API 关闭、风险拦截开启」。Token 为 32 字节 `SecureRandom` Base64URL，开启时自动生成；设置页支持查看、复制、改端口与重新生成/吊销。
- API：内置 `ServerSocket` HTTP/1.1 服务随无障碍前台保活服务启停；全部 `/v1` 请求强制 Bearer 鉴权、64 KiB 请求体上限、每来源固定窗口限流，审计只记方法/路径/状态/来源/体积/耗时。`OpenApiController` 与 `ApiExecutionGate`/宿主 `taskRunning`/`atomicRunning` 双层保证全机单任务或单原子操作，只读与 stop 豁免。原子动作复用 `PeripheralActuator`，风险开启时先做快照复核。
- 风险拦截：关闭仅需设置页二次确认；保留锁屏与硬急停底线；开发测试模式包名围栏独立于风险开关继续生效。密码框在关闭后允许 `ElementTargetResolver` 按 `@编号` 定位、`TextInputRouter` 清空/写入/掩码回读后提交；密码回读被系统掩码时按“非空即已写入”放行提交，避免系统掩码导致永久拒交。
- 真机：使用 `adb-381QYFF4223B3-0zCFN2._adb-tls-connect._tcp`（魅族 20，ESP32-S3 蓝牙直触）。局域网 `192.168.31.78:8765` 实测缺/错 Token `401`、任务下发与状态/日志/截图、并发 `409`、急停转 `stopped`；关闭风险拦截后在 `com.aiou.testapp` WebView 新增密码框经 API 输入并提交成功，测试后已恢复「开放 API 关闭、风险拦截开启」。
- 2026-12-09 Review 修复轮：`RuntimeLogReader` 新增 `readTaskMeta`（只列步骤号与日志原文，不读 JPEG），日志详情接口改用轻量路径；HTTP worker 改有界 `ThreadPoolExecutor`（队列满回 `503` 并计数）、accept 前即设读超时、accept 持续失败或 `SocketException` 会置 `running=false` 并关闭监听；`atomic()` 仅在自持门闩时释放；追问回复补宿主占用检查；`GET /v1/vlm-profiles` 改回 `api_key_configured`；风险拦截开启时密码框写入不再被 `clear_first` 豁免；设置页风险状态迁到独立 `tvRiskGuardState`，操作结果提示不再被重绘覆盖。新增请求级测试覆盖 `observation`、模型激活、外设解绑、历史查询、全局急停、任务/原子双向互斥、真实并发 `409`、过载 `503` 与 accept 异常；真实 `AccessibilityNodeFieldInspector` 与 `ObservationIndexer` 密码双态补齐。剩余 minor 记入 `t0135` 草稿。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-09T10:30:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0125_code_f0001|important|已修|日志详情改用 `readTaskMeta`，不再把整任务截图读进堆；请求级测试断言 `readTask` 零调用|src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:60 / src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:520|
|t0125_code_f0002|important|已修|worker 池改有界 `ThreadPoolExecutor`，队列满回 503 并计数；accept 后立即设读超时；accept 失败置 `running=false` 并关监听|src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:98|
|t0125_code_f0003|minor|已修|`atomic()` 仅在 `tryAcquire` 成功后才释放门闩，失败分支直接拒绝|src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:328|
|t0125_code_f0004|minor|遗留|`secure_frame` 推导与真实窗口 flag 来源|t0135|
|t0125_code_f0005|minor|已修|风险状态迁到独立 `tvRiskGuardState`，`renderOpenApiSheet()` 不再覆盖操作结果提示|src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:813|
|t0125_code_f0006|minor|已修|模型列表/回执只回 `api_key_configured`，不再明文回显 `api_key`|src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:589|
|t0125_code_f0007|minor|已修|风险拦截开启时密码框写入不再被 `clear_first` 豁免，统一 `PASSWORD_FIELD_RESTRICTED`|src/app/src/main/java/com/aiou/agent/input/text_input_router.kt:204|
|t0125_code_f0008|minor|遗留|掩码回读「非空即一致」的诚实回执语义|t0135|
|t0125_code_f0009|minor|遗留|来电横幅提示词按风险开关分态|t0135|
|t0125_code_f0010|minor|遗留|409 依赖中文 reason 前缀，需类型化错误码|t0135|
|t0125_code_f0011|minor|遗留|未使用 import/函数/`target` 死参数清理|t0135|
|t0125_code_f0012|minor|遗留|运行日志清空端点超出只读范围|t0135|
|t0125_code_f0013|minor|遗留|监听 `0.0.0.0` 暴露面与端点排序|t0135|
|t0125_test_f0001|important|已修|补 `observation`（含截图开关）、模型激活、外设解绑、`GET /v1/history`、`POST /v1/tasks/stop` 请求级断言|src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:446|
|t0125_test_f0002|important|已修|补真实 `AccessibilityNodeFieldInspector` 密码清空/回读双态、`ObservationIndexer` 密码标签双态、路由拒绝分支|src/app/src/test/java/com/aiou/agent/input/AndroidTextSinksTest.kt:278|
|t0125_test_f0003|important|已修|补任务占用下发/回复 409、原子占用任务/原子 409、真实并发恰一 200 一 409、只读端点豁免|src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:536|
|t0125_test_f0004|minor|遗留|Token 重置后旧 Token 失效的请求级重放|t0135|
|t0125_test_f0005|minor|遗留|设置页端点文本与关闭停监听的 UI 断言|t0135|
|t0125_test_f0006|minor|遗留|Skill 契约从路由表派生|t0135|
|t0125_test_f0007|minor|遗留|HTTP 层 429 与审计断言|t0135|
|t0125_test_f0008|minor|遗留|真机 AC-0006 可复核证据链|t0135|

### Round 2 (2026-12-09T10:55:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0125_code_f0014|critical|已修|监听 `accept()` 的 1s 空闲超时单列 `SocketTimeoutException` 并继续等待，不再计失败/3 秒后停监听；补空闲 3.2s 后仍 running 且可响应 health 的用例|src/app/src/main/java/com/aiou/agent/api/open_api_http.kt / src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt|
|t0125_code_f0015|minor|遗留|风险拦截开关保存失败仍静默回弹，需失败提示与回滚反馈|t0135|

### Round 3 (2026-12-09T11:15:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0125_code_f0016|minor|遗留|accept 连续失败计数未因空闲超时归零，跨时段瞬时故障仍可能累计停监听|t0135|
|t0125_test_f0009|minor|遗留|accept failure 用例在 running/boundPort 两次赋值间断言，存在间歇假红|t0135|
|t0125_test_f0010|minor|遗留|空闲超时用例只睡 3.2s，恰等于旧实现停服时点，回归余量不足|t0135|
|t0125_test_f0011|minor|遗留|原子操作在途时急停分支无 JVM 用例|t0135|

无 finding 时写“Round N 零 finding”。

## 遗留

本 task 首轮 review 剩余 minor 由 `docs/tasks/t0135_open_api_http_hardening_and_audit/`（draft）承接：

- code：`secure_frame` 真实来源（f0004）、掩码回读诚实语义（f0008）、来电横幅提示词分态（f0009）、409 类型化（f0010）、死代码与 `target` 死参数（f0011）、运行日志清空端点范围（f0012）、`0.0.0.0` 暴露面与端点排序（f0013）。
- test：Token 重置旧值失效重放（f0004）、设置页端点/停监听 UI 断言（f0005）、Skill 契约路由派生（f0006）、HTTP 429 与审计（f0007）、真机 AC-0006 证据链（f0008）。

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：`python3 -m py_compile scripts/*.py tests/e2e/*.py && pytest tests/unit -q`（552 passed）；`JAVA_HOME=... ANDROID_HOME=... ./src/gradlew -p src :app:testDebugUnitTest :testapp:testDebugUnitTest :testapp:processReleaseMainManifest assembleDebug lintDebug --console=plain`（BUILD SUCCESSFUL）；`pytest .repo_template/tests -q -m contract`（408 passed, 1 skipped）。
- 黑盒：魅族 20 + ESP32-S3 真机局域网回环：开启开放 API 后缺/错 Token `401`；任务级下发返回 `task_id`，状态查询与 `runtime_log_id`、步骤 JSONL、JPEG 拉取成功；任务运行中原子动作 `409`、状态查询 `200`、急停后任务 `stopped` 且动作恢复；关闭风险拦截后 WebView 密码框经 API 定位、输入、提交成功并显示「密码提交成功：已输入」；关闭开放 API 后端口连接被拒绝。测试后恢复「开放 API 关闭、风险拦截开启」。
- review：Round 1 code FAIL（2 important）、test FAIL（3 important）；Round 2 test PASS、code FAIL（1 critical：空闲 accept 超时停服，已修）；Round 3 双轴 PASS，阻断 0；剩余 minor（HTTP 边界、回执诚实性、证据链、失败计数归零）统一转 `t0135`
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 新增端侧受 Bearer Token 鉴权的 `/v1` 开放 API（任务级、原子级、App 自身、运行日志/截图）、全局单执行互斥与急停豁免、审计/限流/请求大小上限。
- 新增「开放 API」（默认关闭）与「风险拦截」（默认开启）配置、Token 管理、设置页入口与二次确认；关闭风险拦截后全链路放开密码框/高风险词/来电/自身界面/`FLAG_SECURE`，保留锁屏与硬急停底线。
- 新增 `.agents/skills/omni-bot-api/SKILL.md` 及人类指南；补充 blueprint、active spec 与 README。
- 测试靶场 WebView 增加密码框/密码提交按钮，用于真机密码链路验收。

### 长期文档闭环

- specs_index：`docs/specs/standalone_voice_assistant.md` front matter `tasks` 已登记 `t0125`；blueprint `architecture.md` 与 `testing.md` 已补充开放 API、风险拦截双态与真机验收；新增 `docs/guides/open_api.md` 并在 README 链接。
