# Task review t0188（reviewer_focus: 代码）

- task：`t0188_unify_notification_grant_source`
- spec：`docs/tasks/t0188_unify_notification_grant_source/task.md`
- diff_anchor：`e4728731ee68c9165d081e6dfeda47e0d2689fd0`
- target：`git diff e4728731ee68c9165d081e6dfeda47e0d2689fd0`
- round：1
- reviewed_at：2026-12-12T18:00:03+08:00

reviewed_scope: 96c0dd45e53bbebd

## Findings

### t0188_code_f0001 - 探针 MANAGE 分支吞异常与同源直读路径失败模式不一致

- 严重度：minor
- 锚点：行为缺陷：宿主 checker 抛异常时，状态视图按未授予兜底，同源文件门禁却裸抛异常
- 位置：`src/app/src/main/java/com/obot/app/api/permission_grant_probe.kt:32`
- 问题：探针以 `runCatching { externalStorageManagerChecker() }.getOrDefault(false)` 兜底（旧 API 运行时为裸调用，旧 UI 探针为兜底，本次统一取 UI 语义），而同一事实源的直读路径 `isAllFilesAccessGranted()`（`src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt:344`）与宿主文件门禁仍裸调用 checker。checker 抛异常（注入缝替换或平台异常）时 `/v1/permissions` 的 `files_all` 报未授予、公共目录写入门禁却以异常失败，两端对同一事实给出不一致的失败形态。默认 checker（`Environment.isExternalStorageManager`）实际不抛，故无现行可观测故障，仅失败模式分叉。
- 建议：二选一对齐：去掉探针 `runCatching` 回到改造前 API 侧裸调用语义，或令 `isAllFilesAccessGranted()` 同走探针兜底；并在探针注释登记所选异常语义。

### t0188_code_f0002 - 运行时残留无用 Manifest 导入

- 严重度：minor
- 锚点：死代码：本 task diff 删除 `permissionGranted` 内最后的 `Manifest.permission` 引用后导入成为孤儿
- 位置：`src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt:3`
- 问题：`import android.Manifest` 在该文件中已无任何引用（仅剩 `bundledManifest` 属性名巧合命中），编译以警告放行，属 diff 引入的死导入。
- 建议：删除该导入行。

## 结论

- 本轮新发现：2 条（均为 minor，无 blocking）
- 未进表的提示：`standalone_open_api_runtime.kt` 存量 870 行已超实现源码阈值，但本 task 对该文件净减行数，按文件过大降级规则仅提示不立项；探针 `when` 与 UI/运行时委托函数圈复杂度均远低于阈值，无命中。安全（无新增输入面/日志/权限）、性能（探针为常量级调用，无 IO）、契约面（删除的 `EnvironmentProbe` 与 `ID_NOTIFICATION_LISTENER` 均为 internal 且全仓零残留引用）七视角已扫，未见其他问题。通知列表门禁（`standalone_open_api_runtime.kt:358`）与 `isAllFilesAccessGranted()` 对同一事实源的直读按 spec 非范围明确保留，不构成第二份分派，失败模式一致性见 f0001。
- 总体判断：单源探针落地与 spec 范围一致，API 侧三种授予事实语义不变，UI 与注册表同源；仅两条 minor，不阻断本轮结论。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。全仓检索特殊分派仅见 `permission_grant_probe.kt:29` 一处 `when`，运行时 `permissionGranted` 已删自备分派改为委托探针（`standalone_open_api_runtime.kt:288`），UI 全部条目走注册表谓词加同一探针（`permission_center_ui.kt:36`），`getEnabledListenerPackages` 与旧 `EnvironmentProbe` 零残留。
- AC-0002：TICK-VALID，re_verified。探针三分支与改造前 API 侧逐项同源（宿主 checker、`isConnected()`、`checkSelfPermission`），通知列表门禁本体未改；定向重跑 `StandaloneRuntimePermissionTest` 通过（含连接态为真时状态与门禁同判授予、未连接判未授予、`files_all` 随 checker 翻转）。
- AC-0003：TICK-VALID，re_verified。UI `isGranted` 直通 `PermissionRegistry.isGranted`（`permission_center_ui.kt:40`），新增 `uiStatuses_matchRegistryStatusesPerProbe` 与负例用例（服务未连接判未授予）在定向重跑中通过，证明双端同探针逐项一致。
- AC-0004：TICK-VALID，re_verified。定向重跑 `PermissionCenterUiTest`、`PermissionGrantProbeTest`、`StandaloneRuntimePermissionTest`、`PermissionFrameworkTest` 与 `ApiFullSurfaceTest`（45 tests，0 failures）全部通过，checker 注入缝动态调用由 `manageExternalStorage_delegatesToHostCheckerDynamically` 锁定。

coverage = 4 / 4

verdict: PASS

## Round 2 (2026-12-12T18:02:31+08:00)

reviewed_scope: c7f8ce9beb883b9b

- 前轮复核 `t0188_code_f0001`：已消除。`isAllFilesAccessGranted()` 改走探针委托（`standalone_open_api_runtime.kt:345`），与状态视图同经探针 MANAGE 分支的异常兜底（`permission_grant_probe.kt:32`），抛出型 checker 下门禁与状态视图同判未授予；所选语义已在 `standalone_open_api_runtime.kt:344` 注释登记。
- 前轮复核 `t0188_code_f0002`：已消除。`import android.Manifest`（`standalone_open_api_runtime.kt:3`）由门禁委托行（`:346`）实际引用，不再孤儿。
- 本轮新发现：0 条。本轮增量经 diff 核对仅运行时文件门禁委托一处（探针与 UI 相对 Round 1 无变化），无新问题引入。
- 实测：定向重跑 `PermissionGrantProbeTest`（2 tests）、`StandaloneRuntimePermissionTest`（10 tests）、`PermissionCenterUiTest`（10 tests）、`ApiFullSurfaceTest`（45 tests）全部通过，failures/errors 均为 0；门禁改走探针后布尔 checker 下结论与裸调用等价，状态/短路/门禁行为不变。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。特殊分派仍仅探针 `when` 一处（`permission_grant_probe.kt:29`），运行时状态、拉起短路与文件门禁均委托同一探针实例（`standalone_open_api_runtime.kt:289`、`:345`），UI 委托不变且旧判定零残留。
- AC-0002：TICK-VALID，re_verified。三分支与改造前 API 侧同源不变，门禁改走探针后布尔事实结论等价，`StandaloneRuntimePermissionTest` 复跑 10/10 通过（含连接态双向与 `files_all` 随 checker 翻转）。
- AC-0003：TICK-VALID，re_verified。UI 仍直通注册表谓词加同一探针，`PermissionCenterUiTest` 复跑 10/10 通过（含双端一致性用例与服务未连接负例）。
- AC-0004：TICK-VALID，re_verified。四类定向用例复跑全绿（`PermissionGrantProbeTest` 2、`StandaloneRuntimePermissionTest` 10、`PermissionCenterUiTest` 10、`ApiFullSurfaceTest` 45，failures 均为 0），checker 动态注入缝经探针委托完整保留。

coverage = 4 / 4

verdict: PASS

## Round 3 (2026-12-12T18:04:21+08:00)

reviewed_scope: 0d28009075a335a0

- 生产代码一致性：`git diff` 统计与内容核对，`src/main` 三文件（探针、运行时、UI）与 Round 2 一致，运行时状态/短路/门禁三入口委托未动（`standalone_open_api_runtime.kt:289`、`:345`）；本轮增量仅 `permission_center_ui_test.kt` 连接态用例的断开复位清理（`finally` 内复位并销毁控制器），无生产逻辑变化。
- 本轮新发现：0 条。测试清理不改生产行为与断言语义，不产生代码轴 finding。
- 实测沿用：生产零变化，Round 2 定向复跑证据（四类用例全绿）保持适用；实施侧本轮已跑 `PermissionGrantProbeTest` 通过。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。生产零变化核对成立，特殊分派仍仅探针 `when` 一处，运行时三入口与 UI 均委托同一探针。
- AC-0002：TICK-VALID，re_verified。生产代码与 Round 2 逐字一致，三种授予事实语义不变，Round 2 复跑证据完整适用。
- AC-0003：TICK-VALID，re_verified。UI 判定与注册表同源路径未动，双端一致性结论保持不变。
- AC-0004：TICK-VALID，re_verified。本轮仅测试复位清理且实施侧 `PermissionGrantProbeTest` 已跑通过，checker 注入缝与既有回归面均未受影响。

coverage = 4 / 4

verdict: PASS
