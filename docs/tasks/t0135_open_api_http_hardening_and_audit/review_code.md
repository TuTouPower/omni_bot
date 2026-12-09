# Task review t0135（reviewer_focus: 代码）

- task：`t0135_open_api_http_hardening_and_audit`
- spec：`docs/tasks/t0135_open_api_http_hardening_and_audit/task.md`
- diff_anchor：`e75b908635d37fab3b80b2f77d318f3600715eca`
- target：`git diff e75b908635d37fab3b80b2f77d318f3600715eca`
- round：1
- reviewed_at：2026-12-09T21:30:24+08:00

reviewed_scope: 589a35cdae2e0256

## Findings

### t0135_code_f0001 - `secure_frame` 状态跨窗口陈旧，且 `observeIndexed` 路径不消费 `secureFrameProvider`

- 严重度：minor
- 锚点：行为缺陷 / AC-0001 残余（同窗先捕获后回读的两组合成立，跨窗沿用与从未捕获场景不成立）
- 位置：`src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:146`、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:624`、`src/app/src/main/java/com/aiou/agent/service/accessibility_ui_observer.kt:169`
- 问题：`lastCaptureSecure` 是服务级全局布尔，仅在服务捕获返回 Success/SecureBlocked 时更新（`AiOuAccessibilityService.kt:183-190`），不绑定捕获时的前台窗口，也不失效。受保护窗口捕获被拦截置真后用户返回普通窗口，`include_screenshot=false` 的观测仍在 `standalone_agent_host.kt:624,645` 沿用真值返回 `secure_frame=true`；反之从未捕获过的受保护窗口恒报 `false`。另 `captureObservation` 传入的 `secureFrameProvider`（`standalone_agent_host.kt:612-617`）在实际走的 `observeIndexed()` 路径上从不被调用（`accessibility_ui_observer.kt:169-180` 不填充 secure 字段，该字段只在 `snapshotOnce:161` 使用），当前回读靠宿主层重复调用同一服务状态才成立，接线具误导性。
- 建议：把 secure 状态与捕获时的前台包名/窗口签名（或捕获时刻）绑定，窗口变化时失效；同时让 `IndexedObservation` 携带 provider 结果或删除该路径上的无效接线，二选一保持单一来源。

### t0135_code_f0002 - 推荐地址过滤是黑名单，漏 `ccmni*` 等蜂窝接口名

- 严重度：minor
- 锚点：行为缺陷 / AC-0007 残余（目标设备 `rmnet*` 过滤成立，其它 OEM 蜂窝命名不成立）
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_endpoints.kt:32-39`
- 问题：`isNonWifiInterface` 只排除 `rmnet*`/`usb*`/`bt-*`/`bt-pan`/`bluetooth`。联发科机型蜂窝数据面常用 `ccmni0` 命名，传入 `urlsFrom(listOf("ccmni0" to listOf("10.0.0.2"), "wlan0" to listOf("192.168.1.5")), 8765)` 时 `ccmni0` 不被排除且排序后 `http://10.0.0.2:8765` 在 Wi-Fi 地址之前，`display()` 仍把蜂窝地址当推荐端点，与决策文档「推荐地址只选 Wi-Fi 类接口」的表述不一致。仅展示面问题，监听绑定面不变。
- 建议：补 `ccmni*` 等常见蜂窝命名，或改为 Wi-Fi 类接口名白名单优先、黑名单兜底，并补一条 `ccmni0` 用例。

### t0135_code_f0003 - 真机证据 README 对 `observation.json` 的图注与文件内容矛盾

- 严重度：minor
- 锚点：AC-0011 文档与证据不一致（底层 JSON 链仍自洽，故不作废打勾）
- 位置：`docs/tasks/t0135_open_api_http_hardening_and_audit/evidence/README.md:10`、`docs/tasks/t0135_open_api_http_hardening_and_audit/evidence/observation.json:4`
- 问题：README 称 `observation.json` 的观测对象为「测试 App 首页」，但文件 `foreground_package` 为 `com.aiou.agent`，元素文本是本 App 设置页（开放 API 与风险拦截、ESP32 外设、监听中端点）。测试 App 首页实际是另一份 `testapp_home.jpg`（README 第 15 行描述正确）。图注错位影响按 README 复核证据链的顺序理解。
- 建议：改图注为「本 App 设置页（开放 API 监听中）观测，任务执行前采集」，与文件字段一致。

## 结论

- 本轮新发现：3 条，均为 minor（无 critical / important）。
- 未进表的提示：文件过大（按规则仅提示）——`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt` 737 行、`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt` 429 行、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 2159 行、`src/app/src/main/java/com/aiou/agent/input/text_input_router.kt` 551 行、`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1865 行、`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt` 913 行，均已超阈值且本 task 净增；圈复杂度提示——`OpenApiController.route` 为大分发函数（已按纯分发排除口径看待）、`TextInputRouter.executeRouteCascade` 约 12，均无已观测分支漏处理缺陷；范围外观察：AC-0011 证据脱敏经扫描成立（见下方该行），`markListenerStopped` 先清端口后置 running 的方向不变量成立，仅 transient 窗口注释表述偏强，不另出条。
- 测试重跑：定向 `:app:testDebugUnitTest`（OpenApiServerTest、OpenApiSkillContractTest、OpenApiEndpointsTest、RiskGuardToggleTest、OnDemandCaptureTest、OpenApiSettingsUiTest）BUILD SUCCESSFUL；全量 `:app:testDebugUnitTest :testapp:testDebugUnitTest` BUILD SUCCESSFUL（completed_FROM-CACHE）。
- 总体判断：实现层逐条对齐 AC-0001~AC-0010，AC-0011 证据链脱敏且交叉自洽，仅 3 条 minor 残余不阻断本轮。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`OnDemandCaptureTest` 双组合（先 SecureBlocked 捕获后无截图回读为真、成功捕获后回读为假）与宿主层 `captureObservation` 独立布尔字段经定向重跑通过；跨窗陈旧见 t0135_code_f0001（minor）。
- AC-0002：TICK-VALID，re_verified。`RiskGuardToggleTest` 三态断言回读通过：`verified=false`、`maskedUnverified=true`、摘要含「仅确认非空」且不含「回读一致」，空掩码为不一致且不提交。
- AC-0003：TICK-VALID，re_verified。提示词测试断言风险开启含「严禁点击」、关闭含「风险拦截已关闭」且不含「严禁」通过。
- AC-0004：TICK-VALID，re_verified。`open_api_controller.kt:367-373` 按 `ActionErrorCode.BUSY/RISK_BLOCKED/PASSWORD_FIELD_RESTRICTED` 映射 409/403，服务测试以无前缀 BUSY 文案与带旧前缀 RISK_BLOCKED 文案断言状态与文案无关，通过。
- AC-0005：TICK-VALID，re_verified。`ApiHttpResponse.base64()`、`StandaloneAgentHost.isAtomicRunning()`、HTTP `typeAction` 的 `target` 读取与无用 import 已清除（diff 与 grep 核对），全量 JVM 单测重跑通过。
- AC-0006：TICK-VALID，re_verified。`DELETE /v1/runtime-logs` 与含 `/clear` 路径显式 404、保留日志仍可读（服务测试），Skill 契约断言两端点字符串不存在。
- AC-0007：TICK-VALID，re_verified。默认绑定仍为 `0.0.0.0`（`open_api_http.kt:54`，未改绑定面），决策记录 `docs/blueprint/decisions/20261209_open_api_listen_surface.md` 入库，端点测试断言 `rmnet`/`usb`/`bt-pan` 被过滤且无 Wi-Fi 时回退回环；`ccmni*` 残余见 t0135_code_f0002（minor）。
- AC-0008：TICK-VALID，re_verified。`OpenApiSettingsUiTest` 以可失败写入的 SecretStore 断言开启/关闭两分支保存失败均提示「保存风险拦截开关失败，请重试。」且开关与持久化回滚到已保存值，通过。
- AC-0009：TICK-VALID，re_verified。`open_api_http.kt:120-124` 空闲超时清零计数，脚本化 socket 服务测试断言失败-心跳交替不累计停监听，原子在途时全局急停后门闩释放并可再执行断言通过。
- AC-0010：TICK-VALID，re_verified。请求级 Token 轮换旧令牌 401、HTTP 429 与审计 `status=429`、设置页真实端点地址与端口、双开关独立启停均有断言并通过；Skill 契约从 `ROUTE_SPECS` 派生（含 `/v1/tasks/current`，逐路由 405 探针运行）通过。
- AC-0011：TICK-VALID，trust_prior。独立核对 `evidence/` 全部 JSON 与图片：无 Token 值、无 dotted-quad IP（仅 `<device-ip>` 占位）、无设备序列号；health 200/401、`task.json` 的 `runtime_log_id` 与列表/详情三处一致、时间戳同为 21:22、`deleted_endpoint_check` 的 404 与计数 21 一致、截图为测试 App 首页且 EXIF 仅尺寸标签。真机执行本身无法复跑，依赖已归档文件；图注错位见 t0135_code_f0003（minor）。

coverage = 10 / 11

verdict: PASS

## Round 2 (2026-12-09T21:39:10+08:00)

reviewed_scope: c8736e0e4e6a5a3d

### 前轮 finding 复核

- t0135_code_f0001：已消除。`AiOuAccessibilityService.kt:157-162` 的 `isLastCaptureSecure()` 按捕获时包名与当前前台包名比对，捕获时在 `AiOuAccessibilityService.kt:208-211` 记录包名、成功捕获在 `:204-207` 清零；宿主层 `standalone_agent_host.kt:614,625` 经 `observer.snapshot()` 消费 `secureFrameProvider`（不再绕过 provider 自行读服务状态）。`OnDemandCaptureTest` 新增跨包切换断言（切换到其它包后服务与宿主观测均为假）及「请求截图命中 SecureBlocked」组合，本轮重跑通过。
- t0135_code_f0002：已消除。`open_api_endpoints.kt` 的 `isNonWifiInterface` 新增 `ccmni*` 与 `wwan*` 前缀排除，`OpenApiEndpointsTest` 用例已纳入 `ccmni0`/`wwan0` 并断言推荐地址只剩 `wlan0`，本轮重跑通过。
- t0135_code_f0003：已消除。`evidence/README.md:10` 已改为「采集时刻前台是欧宝设置页，`foreground_package=com.aiou.agent`」，与 `evidence/observation.json` 内容一致。

### 本轮新发现

无（0 条）。

## 结论

- 前轮 finding 复核：t0135_code_f0001、t0135_code_f0002、t0135_code_f0003 均已消除（依据见上，以当前 diff 与代码为准，未采信处置表自述）。
- 本轮新发现：0 条。
- 未进表的提示：文件过大（按规则仅提示）——`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt` 737 行、`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt` 429 行、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 2160 行、`src/app/src/main/java/com/aiou/agent/input/text_input_router.kt` 551 行、`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1865 行、`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt` 940 行，均已超阈值且本 task 净增；圈复杂度提示——`OpenApiController.route` 为大分发函数（已按纯分发排除口径看待）、`TextInputRouter.executeRouteCascade` 约 12，均无已观测分支漏处理缺陷；残余观察（已接受粒度下，不另出条）——secure 状态为包名作用域，同包不同 Activity 切换仍沿用到下次成功捕获，且捕获/回读时包名不可判定时沿用状态（`AiOuAccessibilityService.kt:161`），`captureObservation` 新增一次 `snapshot()` 窗口遍历（`standalone_agent_host.kt:625`）。
- 测试重跑：定向 `:app:testDebugUnitTest`（OpenApiServerTest、OpenApiSkillContractTest、OpenApiEndpointsTest、RiskGuardToggleTest、OnDemandCaptureTest、OpenApiSettingsUiTest）BUILD SUCCESSFUL；全量 `:app:testDebugUnitTest :testapp:testDebugUnitTest` BUILD SUCCESSFUL（实际执行，约 66 秒）。
- 总体判断：前轮 3 条 minor 已真修，test 轴同轮修复（manager 轮换、门闩探针、宿主类型化错误、Skill 切片绑定、截图+SecureBlocked 组合）对应的生产代码路径经核对无误，AC 打勾全部成立。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。包名作用域 secure 状态（`AiOuAccessibilityService.kt:157-162,208-211`）经 `observer.snapshot()` 消费（`standalone_agent_host.kt:614,625`），`OnDemandCaptureTest` 双组合、截图命中 SecureBlocked 与跨包切换失效断言本轮重跑通过。
- AC-0002：TICK-VALID，re_verified。`RiskGuardToggleTest` 三态断言通过：`verified=false`、`maskedUnverified=true`、摘要含「仅确认非空」且不含「回读一致」，空掩码为不一致且不提交。
- AC-0003：TICK-VALID，re_verified。提示词测试断言风险开启含「严禁点击」、关闭含「风险拦截已关闭」且不含「严禁」，本轮重跑通过。
- AC-0004：TICK-VALID，re_verified。控制器按类型化错误码映射 409/403（`open_api_controller.kt:367-373`）且与 reason 文案无关的服务测试通过；新增宿主级测试直接断言 `executeAtomicAction` 的 BUSY/RISK_BLOCKED（密码框与自身界面两分支）类型化错误码。
- AC-0005：TICK-VALID，re_verified。`ApiHttpResponse.base64()`、`StandaloneAgentHost.isAtomicRunning()`、HTTP `typeAction` 的 `target` 读取与无用 import 已清除（diff 与 grep 核对），全量 JVM 单测本轮实际执行通过。
- AC-0006：TICK-VALID，re_verified。`DELETE /v1/runtime-logs` 与含 `/clear` 路径显式 404、保留日志仍可读（服务测试），Skill 契约断言两端点字符串不存在。
- AC-0007：TICK-VALID，re_verified。默认绑定仍为 `0.0.0.0`（`open_api_http.kt:54`，未改绑定面），决策记录 `docs/blueprint/decisions/20261209_open_api_listen_surface.md` 入库，端点测试断言 `rmnet`/`ccmni`/`wwan`/`usb`/`bt-pan` 被过滤且无 Wi-Fi 时回退回环。
- AC-0008：TICK-VALID，re_verified。`OpenApiSettingsUiTest` 以可失败写入的 SecretStore 断言开启/关闭两分支保存失败均提示「保存风险拦截开关失败，请重试。」且开关与持久化回滚到已保存值，本轮重跑通过。
- AC-0009：TICK-VALID，re_verified。`open_api_http.kt:120-124` 空闲超时清零计数（脚本化 socket 测试通过）；全局急停门闩探针在原子在途时验证 `forceRelease`（`open_api_controller.kt:296-298`）后新任务可受理，释放后在途原子完成并可再执行。
- AC-0010：TICK-VALID，re_verified。Token 轮换经生产 `OpenApiServerManager.apply` 重建后旧令牌 401（新增 manager 级测试）与请求级轮换断言通过；HTTP 429 与审计 `status=429`、设置页真实端点与双开关独立性断言通过；Skill 契约按路由切片绑定（方法须在模板行、参数与状态须在路由窗口内，含 `/v1/tasks/current`）本轮重跑通过。
- AC-0011：TICK-VALID，trust_prior。独立核对 `evidence/` 全部 JSON 与图片：无 Token 值、无 dotted-quad IP（仅 `<device-ip>` 占位）、无设备序列号；health 200/401、`task.json` 的 `runtime_log_id` 与列表/详情三处一致、时间戳同为 21:22、`deleted_endpoint_check` 的 404 与计数 21 一致、截图为测试 App 首页且 EXIF 仅尺寸标签；README 图注已与 `observation.json` 的前台包名一致。真机执行本身无法复跑，依赖已归档文件。

coverage = 10 / 11

verdict: PASS

## Round 3 (2026-12-09T21:45:51+08:00)

reviewed_scope: 4998500b1efa851a

### 前轮 finding 复核

- t0135_code_f0001：仍已消除。自 Round 2 后生产代码未再编辑——全部生产文件相对锚点的增删行数与 Round 2 时一致（`AiOuAccessibilityService.kt` +44/-0、`standalone_agent_host.kt` +34/-7、`open_api_endpoints.kt` +38/-8，且其 mtime 均早于 Round 2 派审时刻），包名作用域 secure 状态（`AiOuAccessibilityService.kt:157-162,208-211`）与 `observer.snapshot()` 消费（`standalone_agent_host.kt:614,625`）原样保留。
- t0135_code_f0002：仍已消除。`ccmni*`/`wwan*` 过滤（`open_api_endpoints.kt` 的 `isNonWifiInterface`）与对应测试未变动，本轮重跑通过。
- t0135_code_f0003：仍已消除。`evidence/README.md:10` 图注与 `evidence/observation.json` 前台包名一致，未变动。
- 唯一内容变更为 `open_api_skill_contract_test.kt` 的片段绑定强化（参数改按独立词形匹配相邻文档片段、方法仍须出现在模板行）；其对应的生产面 `ROUTE_SPECS` 与 Skill 文档（`open_api_controller.kt`、`SKILL.md`）均未编辑，强化后的契约测试在本轮重跑通过，未发现生产侧不一致。旁支 `docs/tasks/t0142_host_dev_test_risk_blocked_coverage/` 为纯新增 draft，按规则排除于指纹外，不在本次审查面内。

### 本轮新发现

无（0 条）。

## 结论

- 前轮 finding 复核：t0135_code_f0001~f0003 仍全部已消除，前轮 blocker 为零；Round 2 以来无生产代码变更，无回归引入面。
- 本轮新发现：0 条。
- 未进表的提示：文件过大（按规则仅提示）——`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt` 737 行、`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt` 429 行、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 2160 行、`src/app/src/main/java/com/aiou/agent/input/text_input_router.kt` 551 行、`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1865 行、`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt` 940 行，均已超阈值且本 task 净增；圈复杂度提示——`OpenApiController.route` 为大分发函数（已按纯分发排除口径看待）、`TextInputRouter.executeRouteCascade` 约 12，均无已观测分支漏处理缺陷；残余观察同 Round 2（包名粒度、包名不可判定回退、`snapshot()` 额外遍历），未达新 finding 阈值。
- 测试重跑：定向 `:app:testDebugUnitTest`（OpenApiServerTest、OpenApiSkillContractTest、OpenApiEndpointsTest、RiskGuardToggleTest、OnDemandCaptureTest、OpenApiSettingsUiTest）BUILD SUCCESSFUL；全量 `:app:testDebugUnitTest :testapp:testDebugUnitTest` BUILD SUCCESSFUL（实际执行，约 74 秒）。
- 总体判断：生产代码自 Round 2 未变，仅 Skill 契约测试强化且通过，AC 打勾全部仍然成立。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。包名作用域 secure 状态（`AiOuAccessibilityService.kt:157-162,208-211`）经 `observer.snapshot()` 消费（`standalone_agent_host.kt:614,625`），`OnDemandCaptureTest` 双组合、截图命中 SecureBlocked 与跨包切换失效断言本轮重跑通过；生产代码自 Round 2 未变。
- AC-0002：TICK-VALID，re_verified。`RiskGuardToggleTest` 三态断言通过：`verified=false`、`maskedUnverified=true`、摘要含「仅确认非空」且不含「回读一致」，空掩码为不一致且不提交。
- AC-0003：TICK-VALID，re_verified。提示词测试断言风险开启含「严禁点击」、关闭含「风险拦截已关闭」且不含「严禁」，本轮重跑通过。
- AC-0004：TICK-VALID，re_verified。控制器按类型化错误码映射 409/403（`open_api_controller.kt:367-373`）且与 reason 文案无关的服务测试通过；宿主级测试直接断言 `executeAtomicAction` 的 BUSY/RISK_BLOCKED（密码框与自身界面两分支）类型化错误码。
- AC-0005：TICK-VALID，re_verified。`ApiHttpResponse.base64()`、`StandaloneAgentHost.isAtomicRunning()`、HTTP `typeAction` 的 `target` 读取与无用 import 已清除（diff 与 grep 核对），全量 JVM 单测本轮实际执行通过。
- AC-0006：TICK-VALID，re_verified。`DELETE /v1/runtime-logs` 与含 `/clear` 路径显式 404、保留日志仍可读（服务测试），Skill 契约断言两端点字符串不存在。
- AC-0007：TICK-VALID，re_verified。默认绑定仍为 `0.0.0.0`（`open_api_http.kt:54`，未改绑定面），决策记录 `docs/blueprint/decisions/20261209_open_api_listen_surface.md` 入库，端点测试断言 `rmnet`/`ccmni`/`wwan`/`usb`/`bt-pan` 被过滤且无 Wi-Fi 时回退回环。
- AC-0008：TICK-VALID，re_verified。`OpenApiSettingsUiTest` 以可失败写入的 SecretStore 断言开启/关闭两分支保存失败均提示「保存风险拦截开关失败，请重试。」且开关与持久化回滚到已保存值，本轮重跑通过。
- AC-0009：TICK-VALID，re_verified。`open_api_http.kt:120-124` 空闲超时清零计数（脚本化 socket 测试通过）；全局急停门闩探针在原子在途时验证 `forceRelease`（`open_api_controller.kt:296-298`）后新任务可受理，释放后在途原子完成并可再执行。
- AC-0010：TICK-VALID，re_verified。Token 轮换经生产 `OpenApiServerManager.apply` 重建后旧令牌 401 与请求级轮换断言通过；HTTP 429 与审计 `status=429`、设置页真实端点与双开关独立性断言通过；Skill 契约测试本轮强化为按独立词形匹配路由相邻片段（含 `/v1/tasks/current`），对未改动的 `ROUTE_SPECS`/Skill 文档重跑通过。
- AC-0011：TICK-VALID，trust_prior。独立核对 `evidence/` 全部 JSON 与图片：无 Token 值、无 dotted-quad IP（仅 `<device-ip>` 占位）、无设备序列号；health 200/401、`task.json` 的 `runtime_log_id` 与列表/详情三处一致、时间戳同为 21:22、`deleted_endpoint_check` 的 404 与计数 21 一致、截图为测试 App 首页且 EXIF 仅尺寸标签；README 图注已与 `observation.json` 的前台包名一致。真机执行本身无法复跑，依赖已归档文件。

coverage = 10 / 11

verdict: PASS
