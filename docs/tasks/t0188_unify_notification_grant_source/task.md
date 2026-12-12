# Task spec

## 背景

- 现象：`notification_listener` 授予状态在手机 UI 与开放 API 间可不一致——UI（`PermissionCenterUi.AndroidProbe`）以「已启用通知监听包集合包含本应用」判定，API（`StandaloneOpenApiRuntime.permissionGranted`）以 `ObotNotificationListenerService.isConnected()`（服务已绑定回调置位）判定；用户刚在系统设置开启通知使用权、服务尚未绑定完成的窗口内，UI 显示已授予而 `/v1/permissions` 与通知列表门禁仍回未授予。
- 影响：权限中心与 API 状态视图对同一条目结论相反（t0187 code review f0001）；窗口短暂（绑定通常在秒级完成）且不影响安全下界（API 侧从严），但违反「状态单源」。
- 根因：授予探针未在 registry 层收敛，各消费端自备判定：UI 用 `NotificationManagerCompat.getEnabledListenerPackages`，API 用服务连接态；`files_all` 两端已同源（均 `isExternalStorageManager()`），仅通知条目双源。
- 测试缺口：现有用例两侧各测自有探针（UI 测假探针集合、API 测连接态），无跨端一致性断言；收敛后须补双端同源用例（同一授予事实下两端结论一致，及未绑定窗口的预期语义）。
- 线索：`src/app/src/main/java/com/obot/app/ui/permission_center_ui.kt`（AndroidProbe）、`src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt:289-297`、`src/app/src/main/java/com/obot/app/service/obot_notification_listener_service.kt:96-101`；来源 t0187_code_f0001。

## 契约区

### 范围

- 新增单一授予探针（`PermissionGrantProbe` 接口 + `AndroidPermissionGrantProbe` 实现，置于 api 权限框架层）：特殊权限分派（`MANAGE_EXTERNAL_STORAGE` 走 `StandaloneAgentHost.externalStorageManagerChecker()` 动态调用、`BIND_NOTIFICATION_LISTENER_SERVICE` 走 `ObotNotificationListenerService.isConnected()`）与普通权限 `checkSelfPermission` 只此一份实现。
- API 运行时 `permissionGranted` 改为委托该探针（删除自备 when 分派），`/v1/permissions` 状态视图与请求拉起的已授予短路经同一探针。
- UI `PermissionCenterUi` 删除自备 `EnvironmentProbe`/已启用监听包集合判定，全部条目（含 `files_all`、`notification_listener`）统一走 `PermissionRegistry.isGranted(spec, probe)` 同一谓词，默认探针为同一 Android 实现；授予状态以「能力实际可用」为准（服务未绑定即未授予，与通知列表门禁一致）。

### 非范围

- 不改通知列表门禁本身（`listNotifications` 的 `isConnected` 检查）、注册表条目与 403 结构、授权拉起分流。
- 不改 `externalStorageManagerChecker` 的测试注入缝（探针须动态调用它以保留既有宿主用例的覆盖方式）。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [x] AC-0001：全仓授予判定单源：特殊权限分派（MANAGE_EXTERNAL_STORAGE、BIND_NOTIFICATION_LISTENER_SERVICE）只在探针实现中出现一次；API 运行时与 UI 均委托该探针，源码内不再存在第二份监听包集合判定或运行时自备分派。
- [x] AC-0002：语义不变：`/v1/permissions` 状态视图、按需拉起的已授予短路、通知列表门禁在三种授予事实（已绑定连接、已启用未绑定、从未启用）下的结论与改造前 API 侧逐项一致（已启用未绑定仍判未授予，能力实际可用为准）。
- [x] AC-0003：UI 与 API 同源一致：同一探针事实下，权限中心逐项状态与 `PermissionRegistry.statuses`（API 状态视图同源计算）逐项相同；服务未连接时 UI 的 `notification_listener` 行显示未授予（含启用未绑定窗口），连接后显示已授予。
- [x] AC-0004：既有回归全绿：权限框架、API 全表面与宿主设备能力相关既有单测不变绿（`externalStorageManagerChecker` 注入缝动态调用保留），权限中心用例更新为新探针接口且覆盖特殊条目正负例与双端一致性。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

- 全部 AC 可自动测试：双端一致性与特殊分派由 Robolectric/JVM 单测以假探针与服务连接态注入覆盖；真实系统设置开启后绑定时序的瞬态窗口由探针语义（连接态同源）保证，不另设真机时序用例。

## 上下文区

- 关联 spec：docs/specs/lan_bridge_fleet_control.md
- 来源：t0187_code_f0001

### 有意不测

- 系统在真实设备上「设置页开启 → 服务绑定完成」的时序延迟：平台行为，单源探针后两端必然同读连接态，无需时序回归。
- 深浅色/布局视觉：本 task 不动界面呈现。

### 测试策略

- 更新 `PermissionCenterUiTest` 假探针为新接口（特殊分派在假实现内按平台语义复刻），保留正负例；新增双端一致性用例：同一假探针下 UI `isGranted` 与注册表 `statuses` 逐项相等。
- API 侧跑既有 `PermissionFrameworkTest`、`ApiFullSurfaceTest` 权限组与宿主设备能力用例确认语义不变；App 单测相关类全绿后跑完整门禁。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

- 无

### 风险与回退

- 风险：探针动态调用 `externalStorageManagerChecker` 若被捕获为构造时快照将击穿既有宿主用例注入；UI 删除特殊分支时若漏改某条目将颠倒 files/notification 结论——以双端一致性用例与既有权限组回归锁定。
- 回退：本 task 实现 commit 不合入主干即回退，无数据迁移。

### 依赖与约束

- 前置：t0187 已合入主干（权限中心 UI 与注册表为当前基线）。无并发冲突 task；与 t0187 的 follow_up 关系由其 handoff 记录，本 task 完成即闭环该遗留。

### Finalization 时更新的 blueprint

- `docs/blueprint/testing.md`：t0187 结论中「通知使用权走平台专用判定」一句的口径不变（语义不变），仅在 t0188 结论登记双端单源；`docs/specs/lan_bridge_fleet_control.md`：front matter tasks 清单登记 t0188。
