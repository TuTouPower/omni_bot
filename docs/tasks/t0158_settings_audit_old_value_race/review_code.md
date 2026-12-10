# Task review t0158（reviewer_focus: 代码）

- task：`t0158_settings_audit_old_value_race`
- spec：`docs/tasks/t0158_settings_audit_old_value_race/task.md`
- diff_anchor：`443fff93d373bef0d6ee75f52921582b28255143`
- target：`git diff 443fff93d373bef0d6ee75f52921582b28255143`
- round：1
- reviewed_at：2026-12-10T18:32:00+08:00

reviewed_scope: 6bc00f3d470285b0

## Findings

无。

## 结论

- 本轮新发现：0 条
- 未进表的提示：
    - 文件过大（默认阈值，`docs/blueprint/conventions.md` 无覆盖阈值）：`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt` 1239 行（≥800）本 task 净增 15 行；`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt` 1378 行（≥1200）净增 2 行；`src/app/src/test/java/com/aiou/agent/api/api_full_surface_test.kt` 899 行（≥600）净增 2 行。`AgentSettingsActivity.kt` 2100 行但本 task 净增 0 行，不计。
    - 圈复杂度：`open_api_controller.kt:533` `patchSettings` 手算 CC 远超 15（既有 `updateConfig` transform 即贡献十余分支）；本 task 偏好段分支数净持平，仅新增 `prefsAuditLock` 同步嵌套一层，未见可观测缺陷，后续可将 649–672 行段提取为 helper 仅作提示。
    - 范围外观察（既有行为，非本 diff 引入）：配置字段的 `updateConfig` 提交在 `prefsAuditLock` 之外先行发生，两个并发 PATCH 的配置审计行仍可能按锁获取序而非提交序落盘（多值字段如 `api_port`）；旧代码同样如此，spec 非范围明确不做 `patchSettings` 整体控制流重构。指针/主题替换与审计已在同一临界区原子完成，不受影响。
    - 范围外观察：`src/app/src/main/java/com/aiou/agent/api/api_audit_log.kt:62` `appendSettingChange` 固定写 `status=200`（既有 helper），失败路径补写的已提交字段行亦带 200，同一请求另有请求审计行记 500；行义为字段变更已提交，可接受。
    - 7 视角已扫：安全（无新增外部输入、无敏感数据进日志）、契约·Breaking（`OpenApiRuntime` 收窄后生产实现 1 处与测试替身 3 处全仓同步，旧名零残留）、性能·资源（锁内仅 `loadPolicy`/`apply()`，临界区未扩大到 IO）、健壮性·可观测（锁序 `prefsAuditLock` → 存储锁 → 审计文件锁单向，无反序获取）、架构与可维护性、文档与规格一致性（`docs/blueprint/architecture.md` 已同步锁内读改写描述）均无命中。本轮仅静态审查，未运行 gradle/pytest，测试状态以实施侧门禁为准。
- 总体判断：实现与 spec 范围一致，4 条 AC 代码层均成立，无 critical / important / minor finding。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。控制器在 `prefsAuditLock` 内完成替换并紧随写审计（`open_api_controller.kt:649-672`），存储层锁内读改写返回旧值（`ble_pointer_preference.kt:41-46`、`theme_preferences.kt:57-62`），并发审计链测试与 `evidence/concurrent_pointer_audit.json`（auto→ble_abs→ble_rel）一致。
- AC-0002：TICK-VALID，re_verified。本机 UI 两写点改走 replace（`AgentSettingsActivity.kt:97`、`AgentSettingsActivity.kt:309`）；指针锁为进程级单例对象 `BlePointerPreferenceLock`（`ble_pointer_preference.kt:33-34`），运行时每次新建 `SharedPrefsBlePointerPreferenceStore` 实例（`standalone_open_api_runtime.kt:479`）仍共用同一锁，主题锁在单例 `ThemePreferences` 内（`theme_preferences.kt:27-28`）；生产代码已无直调 `savePolicy`/`saveAndApply` 的调用方。
- AC-0003：TICK-VALID，re_verified。指针/主题 replace 返回 null 时先 `appendConfigAudit()` 补已提交配置字段审计再报 500（`open_api_controller.kt:652-655`、`open_api_controller.kt:663-665`），失败字段在 null 分支不写行，主题失败时已成功的指针行已写（`open_api_controller.kt:658`）；两条保存失败测试据此断言。
- AC-0004：TICK-VALID，trust_prior。代码侧 diff 未触校验、GET 回读、`updateConfig` 与监听热更路径（`open_api_controller.kt:521-683` 仅保存/审计段变化，响应结构不变）；测试全绿结论依赖实施侧门禁记录（双变体 JVM 单测与 lint/组装、contract 与真机黑盒 evidence），本轮按禁令未跑 gradle 独立重验。

coverage = 3 / 4

verdict: PASS
