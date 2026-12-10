# Task review t0147（reviewer_focus: 测试）

- task：`t0147_api_full_surface`
- spec：`docs/tasks/t0147_api_full_surface/task.md`
- diff_anchor：`95f50b56dc3386e92919892787290da21c88281b`
- target：`git diff 95f50b56dc3386e92919892787290da21c88281b`
- round：1
- reviewed_at：2026-12-10T16:57:00+08:00

reviewed_scope: fa85d6b12402c1ce

## Findings

### t0147_test_f0001 - 截图测试预置拒绝结果，普通密码页未被拦截

- 严重度：critical
- 锚点：AC-0001
- 位置：`src/app/src/test/java/com/aiou/agent/api/api_full_surface_test.kt:244`，`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:250`
- 问题：测试直接向控制器注入 `ApiScreenshot.Locked` 和 `ApiScreenshot.SecureFrame`。生产路径仅检查系统锁屏及捕获结果是否为 `SecureBlocked`，可捕获且含密码字段的普通窗口仍可得到 `200 image/jpeg`。现有测试无法检出这一分支。
- 建议：使用无障碍窗口测试夹具构造普通密码页，在真实 API runtime 上注入成功捕获能力，断言风险拦截开启时只返回 `403` JSON 且无图像。保留合法页面的 JPEG 解码、短边和越界断言。

### t0147_test_f0002 - 深链用例绕过作用域判断与前台包名回读

- 严重度：important
- 锚点：AC-0003
- 位置：`src/app/src/test/java/com/aiou/agent/api/api_full_surface_test.kt:393`，`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:343`
- 问题：`SurfaceRuntime.openUrl` 直接返回预设结果。用例可在生产围栏被删除或读回上一个前台应用时全部通过。当前前台读取遇到任意非空包名便结束，启动后切换尚未发生时会返回启动前的包名。
- 建议：保留真实作用域判断和回读逻辑，仅模拟 Android 应用解析、启动和观察边界，验证禁止的目标未启动，以及允许的目标经旧包到新包变化后返回可核实结果。

### t0147_test_f0003 - 停服测试未验证状态切换且遗漏跨请求竞争

- 严重度：important
- 锚点：AC-0005
- 位置：`src/app/src/test/java/com/aiou/agent/api/api_full_surface_test.kt:782`，`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:87`，`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:259`
- 问题：socket 用例只验证假 runtime 的回调计数，端口始终保持监听。延迟动作存在控制器共享槽，所有 HTTP worker 响应后均可取走。并发请求可在设置请求写出 `200` 之前触发停服，打断该连接。
- 建议：将停服动作与发起变更的响应绑定，并对真实监听器验证 `PATCH` 完整返回后旧监听关闭、换端口可达。用可控同步点交错另一请求，验证其响应不会提前触发停服。

### t0147_test_f0004 - 日志清空测试在操作成功后仍要求旧日志可读

- 严重度：important
- 锚点：AC-0006
- 位置：`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:734`，`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:753`
- 问题：测试替身清空动作只累加计数，之后仍断言原日志详情为 `200`。现有 `RuntimeLogStoreTest` 独立证明 `clearAll` 可归零，但当前 HTTP 测试可在 API 成功回执后日志和截图仍存留时通过。
- 建议：将真实日志仓接到 API runtime，先写入日志和截图，验证成功清空后旧详情和截图返回 `404`、列表为空且已用容量归零。忙碌分支验证保留已有数据。

### t0147_test_f0005 - 转录测试将识别结果注入接口且依赖线程睡眠

- 严重度：important
- 锚点：AC-0007
- 位置：`src/app/src/test/java/com/aiou/agent/api/api_full_surface_test.kt:566`，`src/app/src/test/java/com/aiou/agent/agent/VoiceTranscriptTrackerTest.kt:10`，`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:419`
- 问题：接口用例把最终转录和超时直接赋给 runtime 替身。追踪器另一个测试靠 `Thread.sleep(50)` 推定等待已注册，调度迟滞时可随机超时。生产代码先触发收音再取基线，快速完成的本次转录可能被当作已知旧记录，导致客户端收到超时。
- 建议：在触发前建立本次识别的等待基线，通过真实等待路径和受控识别边界覆盖触发时立即完成、正常异步完成、超时和回读，并用确定性同步取代线程睡眠。

### t0147_test_f0006 - 旧测试在原位置改写为相反预期

- 严重度：important
- 锚点：AC-0006、AC-0007，改测方向与既有覆盖
- 位置：`src/app/src/test/java/com/aiou/agent/api/api_edition_standalone_routing_test.kt:53`，`src/app/src/test/java/com/aiou/agent/api/open_api_skill_contract_test.kt:78`，`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:734`
- 问题：原 `POST /v1/voice/transcript` 的 `404` 断言原位替换成另一方法的 `200`。原日志清除路由 `404` 与「文档不含 DELETE」断言改成成功或存在。规格已变化，但仓库要求原样保留仍成立的测试，或整体删除失效用例并记明理由，再新增独立覆盖。当前转录用例还丢失旧 `POST` 方法拒绝这一观测点。
- 建议：明确移除失效的旧语义测试，保留或新增旧方法、旧清空别名拒绝的独立覆盖。转录回读、实际日志删除与文档新增路由分别用新断言表达。

## 结论

- 改测方向复核：转录和日志清空既有预期原位改写见 f0006。方法门禁探针按路由选择未登记 HTTP 方法，仍保留原 `405` 断言。
- 本轮新发现：6 条。
- 未进表的提示：真机物理点击、真人语音、现场停服恢复和受保护画面补测已获队列指令授权拆分至 `t0157`。AC-0001 至 AC-0007 的原有自动化约束仍适用。
- 总体判断：测试存在预置结果及可观测缺陷，需修复后复验并重新派审。
- 系统性 follow-up：无。

### AC 复验方式

- AC-0001：TICK-VOID，re_verified。生产编码用例和真机 JPEG 证明解码与短边，截图测试未覆盖普通密码页，见 f0001。
- AC-0002：TICK-VALID，re_verified。核对 `ApiFullSurfaceTest` 参数与包范围断言、`ApiReadinessTest` 真实检查报告映射，以及 `evidence/` 中应用、设备、诊断与审计响应。
- AC-0003：TICK-VOID，re_verified。目标解析与等待分别由 `ElementTargetResolverTest` 和 `AdaptiveWaitTest` 触达生产逻辑，深链作用域与前台回读被替身跳过，见 f0002。
- AC-0004：TICK-VALID，re_verified。`ApiFullSurfaceTest` 覆盖剪贴板审计脱敏、记忆读写删除和边界，`EncryptedAgentStateTest` 覆盖偏好统一加密快照，真机回读证据包含剪贴板与审计。
- AC-0005：TICK-VOID，re_verified。参数校验和端口回读有证据，停服测试未覆盖监听与并发响应边界，见 f0003。
- AC-0006：TICK-VOID，re_verified。备份真实加密存储往返及错误口令有证据，日志清除断言声明成功后旧记录仍可读，见 f0004。
- AC-0007：TICK-VOID，re_verified。Bridge 的两个 `501` 路由有证据，Standalone 本次转录等待链路可漏结果，见 f0005。
- AC-0008：TICK-VALID，trust_prior。核对留档的截图响应、720×1600 可解析 JPEG、应用与设备 JSON、备份导入和陈旧签名拒绝回执，未重新操作真机。

coverage = 7 / 8

verdict: FAIL

## Round 2 (2026-12-10T17:36:03+08:00)

reviewed_scope: 7bf4c97eb17eb05c

## Findings

本轮无新增 finding（0 条，t0147_test_f0007 未使用）。

## 结论

- 前轮 finding 复核：
    - t0147_test_f0001：已消除。`OnDemandCaptureTest.kt:41` 以 observedWindowsHook 构造普通密码窗、onDemandShotHook 提供成功捕获，在真实 `StandaloneOpenApiRuntime` 上断言 403、`bytes` 为 null 且捕获次数为 0（`:72`）；生产门禁在捕获前检查密码字段（`standalone_open_api_runtime.kt:250`）。`ScreenshotQualityTest.kt:37` 另以真实 Bitmap 编码/解码验证短边与 quality。
    - t0147_test_f0002：已消除。`OnDemandCaptureTest.kt:81` 用 Shadow PackageManager 注册解析结果，真实运行时拒绝作用域外接收方且未启动 Activity（`:117`），允许目标经 SETTINGS→TEST_APP 前台变化后才返回（`postLaunchReads >= 2`，`:126`）；生产按预期包名轮询（`standalone_open_api_runtime.kt:377`）。控制器层预置结果测试仅保留映射层覆盖。
    - t0147_test_f0003：已消除。`api_full_surface_test.kt:861` 对真实监听器验证占用端口 409 且原端口存活、PATCH 换端口后新端口可达且旧端口拒连、`api_enabled=false` 完整返回 200 后拒连；`:513` 验证停服回调绑定发起响应（健康请求 `afterSend` 为 null），生产按连接 finally 执行（`open_api_http.kt:269`），无共享槽可被他请求触发。
    - t0147_test_f0004：已消除。`api_full_surface_test.kt:629` 接真实日志仓写入任务与截图，清空后详情与截图均 404、列表为空、用量归零（`:644`）；忙碌分支在 `open_api_server_test.kt:735` 验证 409、未调用清空且原日志保留。成功后仍可读的矛盾断言已移除。
    - t0147_test_f0005：已消除。`VoiceTranscriptTrackerTest.kt:10` 以同步回调验证触发即完成时仅本轮 token 命中、旧/新轮次不串扰，`:25` 验证超时不伪造且异步新轮次可达，全文件无 Thread.sleep 猜注册时序；`VoiceDialogCoordinatorTest.kt:347` 经真实 BLE 包与协调器 token 路径验证本轮转录。接口层预置值仅保留映射覆盖。
    - t0147_test_f0006：已消除。测试 diff 删除行仅三处 spec 变更语义（转录 404、日志清除 404、文档不含 DELETE）与 PUT 探针替换，无其他删断言；旧拒绝观测点独立保留：POST 转录 405（`api_edition_standalone_routing_test.kt:53`）、`/v1/runtime-logs/clear` 别名 404（`open_api_server_test.kt:747`）；新语义另有独立用例：忙碌 DELETE 409、真实清空、GET 转录回读、文档 DELETE 新测试（`open_api_skill_contract_test.kt:85`）。
- 改测方向复核：无迁就实现改测；三处预期变更均对应 spec 新增路由（AC-0006/AC-0007），且旧拒绝点与新语义均有独立断言。PUT 探针改 PATCH 仍断言未登记方法 405（`open_api_server_test.kt:761`）。
- 本轮新发现：0 条。危险模式扫描：测试 diff 无 `.skip`/`.only`/`@Ignore`、无注释断言、无新增恒真断言；唯一新增 Thread.sleep 为 `awaitListenerPort` 的 10ms 条件轮询（`api_full_surface_test.kt:894`，deadline 后仍 assertEquals），非固定睡眠。
- 未进表的提示：本轮仅静态审查，未运行测试套件，测试执行状态由实施侧门禁覆盖；真机外设点击、真人语音、现场停服恢复与受保护画面已拆分至 t0157，不计缺口。
- 总体判断：前轮 6 条 blocker 均由触达生产逻辑的测试消除，全部 AC 有可信证据。
- 系统性 follow-up：无。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。普通密码窗真实 runtime 返回 403 且零捕获（`OnDemandCaptureTest.kt:41`）；真实编码短边/quality（`ScreenshotQualityTest.kt:37`）；越界 400 与类型化错误无字节（`api_full_surface_test.kt:246`）。
- AC-0002：TICK-VALID，re_verified。apps 子串与 DEV_TEST 围栏、readiness 双变体映射（`ApiReadinessTest.kt:65`）、真实 deviceJson 字段（`api_full_surface_test.kt:653`）及 evidence/ 响应核对。
- AC-0003：TICK-VALID，re_verified。词缀/前缀/否定/歧义/签名由 ElementTargetResolverTest 触达生产逻辑；深链真实围栏与前台回读（`OnDemandCaptureTest.kt:81`）；wait 急停由既有 AdaptiveWaitTest 触达生产等待。
- AC-0004：TICK-VALID，re_verified。剪贴板往返与真实审计文件无正文（`api_full_surface_test.kt:416`）；记忆边界、真实存储并发上限（`:676`）与加密快照（EncryptedAgentStateTest）。
- AC-0005：TICK-VALID，re_verified。非法枚举 400 且原配置不变；真实 socket 换端口、占用端口 409、停服返回 200 后拒连（`api_full_surface_test.kt:861`）。
- AC-0006：TICK-VALID，re_verified。真实加密备份往返、错误口令零损坏、凭据与监听保留（`api_full_surface_test.kt:711`）；真实日志仓清空后 404 且归零（`:629`），忙碌 409 保留数据（`open_api_server_test.kt:735`）。
- AC-0007：TICK-VALID，re_verified。bridge 双路由 501；tracker 触发前注册、轮次隔离与超时（`VoiceTranscriptTrackerTest.kt:10`）；coordinator 本轮 BLE 转录（`VoiceDialogCoordinatorTest.kt:347`）。
- AC-0008：TICK-VALID，trust_prior。依赖 evidence/ 真机回执（720×1600 JPEG、device/apps/backup_import/tap_element_stale），未重操作真机。

coverage = 7 / 8

verdict: PASS
