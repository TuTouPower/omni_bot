# Task review t0158（reviewer_focus: 测试）

- task：`t0158_settings_audit_old_value_race`
- spec：`docs/tasks/t0158_settings_audit_old_value_race/task.md`
- diff_anchor：`443fff93d373bef0d6ee75f52921582b28255143`
- target：`git diff 443fff93d373bef0d6ee75f52921582b28255143`
- round：1
- reviewed_at：2026-12-10T18:31:55+08:00

reviewed_scope: 6bc00f3d470285b0

## Findings

无。

## 结论

- 改测方向复核：无迁就实现的改测。既有三处替身仅接口适配：`src/app/src/test/java/com/aiou/agent/api/api_full_surface_test.kt:187-198`、`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:274-285` 改为返回真实旧值，`src/app/src/test/java/com/aiou/agent/api/edition_test_runtime.kt:137-148` 由恒定 `auto`/`system` 改为实例存储值并锁内替换，断言更忠实而非弱化；diff 中无既有断言删除、反转、注释或测试删除。`EditionTestRuntime` 改 `open` 仅供 `LatchRuntime` 继承，无静态或共享状态：锁与偏好值均为实例字段（`edition_test_runtime.kt:21-23`），使用方每测试新建实例（`api_edition_standalone_routing_test.kt:25`）。
- 本轮新发现：0 条
- 未进表的提示：可选覆盖扩展三项，不阻断本轮结论：(1) 主题字段无并发 PATCH/UI 对照用例，`theme replaceAndApply` 仅顺序验证（`settings_audit_concurrency_test.kt:201-212`）；指针原语并发连续性加双路径同锁静态接线已覆盖机制，主题可按同一不变式补一条并发用例。(2) 保存失败用例对 `scope_mode` 仅断言审计行存在（`settings_audit_concurrency_test.kt:135,152`），可收紧为单行 `DAILY→DEV_TEST` 精确断言；失败字段无行与指针行已有精确断言。(3) `LatchRuntime.widenWindow`（`settings_audit_concurrency_test.kt:44-53`）为持锁延时而非双入会合：首入线程在锁内等待 400ms 超时，第二线程被控制器临界区挡在外，但双线程确经同步门同时进入生产 `OpenApiController.handle`，延时窗口可暴露锁外快照旧值，后续对真实审计文件的链连续断言非恒真。
- 总体判断：新增用例真实触达生产控制器、真实审计文件与真实 SharedPrefs 存储，危险模式扫描无命中（无 skip/only/Ignore、恒真断言、删断言、静默抑制或 timeout 掩盖）；本轮按指令未跑 gradle/pytest，测试全绿状态以实施侧门禁为准。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`settings_audit_concurrency_test.kt:100-123` 双线程经生产控制器与真实审计文件断言两行链连续且终值一致；`docs/tasks/t0158_settings_audit_old_value_race/evidence/concurrent_pointer_audit.json` 真机行 `auto→ble_abs→ble_rel`、终值 `ble_rel` 与契约一致。
- AC-0002：TICK-VALID，re_verified。指针原语 6 线程×15 次替换按值计数差满足链连续性不变式（`settings_audit_concurrency_test.kt:158-198`），且 UI（`AgentSettingsActivity.kt:97,309`）与 PATCH 运行时（`standalone_open_api_runtime.kt:480,488`）共用同一原语与全局锁；主题原语顺序返回真实旧值已验（`settings_audit_concurrency_test.kt:201-212`）。
- AC-0003：TICK-VALID，re_verified。两条失败用例经生产控制器注入替身返回 null，断言 500、失败字段状态不变且无审计行、已提交配置与指针字段审计行落盘（`settings_audit_concurrency_test.kt:126-155`）。
- AC-0004：TICK-VALID，trust_prior。静态核 diff 确认 `ApiFullSurfaceTest`/`OpenApiServerTest` 设置断言原样保留、替身仅适配新接口；全绿状态依赖实施侧门禁转述（双变体 JVM 单测与 lint/组装全绿、Python 466 passed/1 skipped、contract 416/1 skipped），reviewer 本轮未重跑。

coverage = 3 / 4

verdict: PASS
