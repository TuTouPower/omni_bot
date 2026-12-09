---
tid: "t0135"
slug: "open_api_http_hardening_and_audit"
title: "开放 API HTTP 边界加固与审计完善"
kind: "entry"
created_at: "2026-12-09T10:29:37+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0135_open_api_http_hardening_and_audit"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "e75b908635d37fab3b80b2f77d318f3600715eca"
spec_source_sha: "cbd4164ea81d5974fe8e63d5b345d5f73676aa34"
depends_on: ""
conflicts_with: "t0134"
note: "承接 t0125 首轮 review 剩余 minor：secure_frame 推导、掩码回读语义、来电横幅提示词、409 类型化、死代码、日志清空端点范围、监听暴露面与端点排序、Token 重置/429/端点/契约/Skill 契约与真机证据测试缺口"
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-09T20:48:53+08:00 | promoted: draft -> todo (review_level=full)
- 实施：secure_frame 接捕获提供方独立布尔状态（不请求截图也如实）；密码框回执引入 maskedUnverified 三态；callBannerHint 按 riskGuardEnabled 分态；403/409 改类型化 ActionErrorCode（BUSY/RISK_BLOCKED）；删日志清空端点（显式 404）与四处死代码；路由表 ROUTE_SPECS 单一事实来源 + 方法门禁；端点推荐过滤非 Wi-Fi 接口并记威胁模型决策；风险开关保存失败提示回滚；accept 空闲心跳复位失败计数；定向与全量 JVM 单测通过。
- 黑盒/真机证据（AC-0011）：debug 构建覆盖安装到已解锁真机，设置页开启开放 API（Token 复用设备既有值，采集后已删除本地副本），HTTP 采集 health(200/401)、observation、任务创建 202→finished（Tier-0 直达测试 App）、运行日志列表/详情、删除端点 404 对照与前台截图，脱敏归档于 `evidence/`；采集后已在设置页关闭开放 API 恢复原状态，健康端点不可达确认。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-09T21:40:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0135_code_f0001|minor|已修|secure 状态改为捕获包名作用域，切前台后自动失效；captureObservation 经 observer.snapshot() 消费 secureFrameProvider|AiOuAccessibilityService.kt:isLastCaptureSecure|
|t0135_code_f0002|minor|已修|推荐地址过滤补 ccmni\*/wwan\* 蜂窝接口前缀|open_api_endpoints.kt:isNonWifiInterface|
|t0135_code_f0003|minor|已修|evidence README 图注改为与 observation.json 一致的前台设置页表述|evidence/README.md|
|t0135_test_f0001|important|已修|Skill 契约改为逐方法模板行绑定 + 首现 1500 字符窗口内参数/状态绑定，变异删行删字段即红|open_api_skill_contract_test.kt|
|t0135_test_f0002|important|已修|新增经 OpenApiServerManager.apply 轮换 Token 的请求级失效用例，走生产重建链路|open_api_server_test.kt:token rotation through the server manager|
|t0135_test_f0003|minor|已修|在途急停后释放前探测新任务 202，删 forceRelease 即红|open_api_server_test.kt:global stop releases|
|t0135_test_f0004|minor|已修|宿主直测 BUSY 与两处 RISK_BLOCKED 构造的 error.code（反射占用执行槽 + 服务替身窗口）|OnDemandCaptureTest.kt:atomic host action reports typed|
|t0135_test_f0005|minor|已修|补 include_screenshot=true 且 SecureBlocked 时 secureFrame=true 与错误文案组合断言|OnDemandCaptureTest.kt:secure frame state|
|t0135_test_f0006|minor|已修|README 图注与 observation.json 前台包名对齐（与 code_f0003 同一修正）|evidence/README.md|

### Round 2 (2026-12-09T21:40:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0135_test_f0001|important|已修|参数/状态改绑路由相邻片段与独立词形、逐方法模板行绑定，变异验证通过|open_api_skill_contract_test.kt|
|t0135_test_f0002|important|已修|经 OpenApiServerManager.apply 生产重建链路的 Token 轮换请求级用例|open_api_server_test.kt|
|t0135_test_f0003|minor|已修|急停后放行前门闩探针（新任务 202），删 forceRelease 必红|open_api_server_test.kt|
|t0135_test_f0004|minor|已修|宿主级 BUSY 与两处 RISK_BLOCKED 错误码断言；DEV_TEST 分支见 f0008|OnDemandCaptureTest.kt|
|t0135_test_f0005|minor|已修|截图+SecureBlocked 组合与前台切换陈旧清除断言|OnDemandCaptureTest.kt|
|t0135_test_f0006|minor|已修|evidence README 图注与 observation.json 对齐|evidence/README.md|
|t0135_test_f0007|minor|已修|参数改独立词形边界匹配 + 取覆盖最全相邻片段，注释与实际绑定强度一致|open_api_skill_contract_test.kt|
|t0135_test_f0008|minor|遗留|DEV_TEST 围栏分支作用域经真实 keystore 加载无 JVM 可达接缝，错误码构造待补宿主断言|t0142|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：定向六类（OpenApiServer/OpenApiSkillContract/OpenApiEndpoints/RiskGuardToggle/OnDemandCapture/OpenApiSettingsUi）全绿；全量 `:app:testDebugUnitTest :testapp:testDebugUnitTest :testapp:processReleaseMainManifest lintDebug` → BUILD SUCCESSFUL；`:app:assembleDebug` 构建成功供真机安装；`git diff --check` 通过
- 黑盒：真机部署证据（AC-0011）已执行并脱敏归档于 `evidence/`：health 200/401、observation 200、任务 202→finished、运行日志列表/详情、删除端点 404 对照、本机前台截图；采集后已在设置页恢复开放 API 关闭状态。确定性设备回归 `test_testapp.py` 未跑（其用例不触本 task 端点行为，离线侧以回环 HTTP 服务实例与 Robolectric UI 全量覆盖）
- review：full 双路三轮，code/test 均 PASS（Round 3 `reviewed_scope: 4998500b1efa851a`）；遗留 minor `t0135_test_f0008` 已立草稿 t0142 承接，其余 finding 全部修复闭环
- AC 判定：见 `task.md` 行内打勾（AC-0001~AC-0011 全部勾选，reviewer 逐条 TICK-VALID，AC-0011 为 trust_prior）

### 结果摘要

- secure_frame 接捕获提供方独立布尔（包名作用域、前台切换自动失效），不再由错误文案反推
- 密码框回执独立三态：掩码仅确认非空、未核验内容（masked_unverified），允许提交但不再谎报回读一致
- callBannerHint 按风险拦截开关分态，与护栏放行语义一致
- 403/409 改类型化错误码（BUSY→409、RISK_BLOCKED/PASSWORD_FIELD_RESTRICTED→403），与 reason 文案无关；响应新增 error_code/masked_unverified
- 删除 DELETE /v1/runtime-logs 与 POST /v1/runtime-logs/clear（显式 404），清理留存仅走手机设置页
- 路由表 ROUTE_SPECS 为单一事实来源并做方法门禁，Skill 契约测试与 405 探针从表派生；删除四处死代码与未解析 target 参数
- 监听保持 0.0.0.0（威胁模型决策入 blueprint/decisions），推荐地址过滤蜂窝/USB/蓝牙等非 Wi-Fi 接口
- 风险开关保存失败有提示并回滚；accept 空闲心跳复位连续失败计数，停止发布顺序原子一致

### 长期文档闭环

- specs_index: standalone_voice_assistant 已在 front matter tasks 登记 t0135
- docs/blueprint/decisions/20261209_open_api_listen_surface.md 新增监听暴露面威胁模型决策
- docs/blueprint/testing.md 开放 API 章节已补充 t0135 覆盖条目；Skill 文档与实现同步（端点、状态码、回执字段）
