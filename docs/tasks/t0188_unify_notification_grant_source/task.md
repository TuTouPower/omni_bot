# Task spec

## 背景

- 现象：`notification_listener` 授予状态在手机 UI 与开放 API 间可不一致——UI（`PermissionCenterUi.AndroidProbe`）以「已启用通知监听包集合包含本应用」判定，API（`StandaloneOpenApiRuntime.permissionGranted`）以 `ObotNotificationListenerService.isConnected()`（服务已绑定回调置位）判定；用户刚在系统设置开启通知使用权、服务尚未绑定完成的窗口内，UI 显示已授予而 `/v1/permissions` 与通知列表门禁仍回未授予。
- 影响：权限中心与 API 状态视图对同一条目结论相反（t0187 code review f0001）；窗口短暂（绑定通常在秒级完成）且不影响安全下界（API 侧从严），但违反「状态单源」。
- 根因：授予探针未在 registry 层收敛，各消费端自备判定：UI 用 `NotificationManagerCompat.getEnabledListenerPackages`，API 用服务连接态；`files_all` 两端已同源（均 `isExternalStorageManager()`），仅通知条目双源。
- 测试缺口：现有用例两侧各测自有探针（UI 测假探针集合、API 测连接态），无跨端一致性断言；收敛后须补双端同源用例（同一授予事实下两端结论一致，及未绑定窗口的预期语义）。
- 线索：`src/app/src/main/java/com/obot/app/ui/permission_center_ui.kt`（AndroidProbe）、`src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt:289-297`、`src/app/src/main/java/com/obot/app/service/obot_notification_listener_service.kt:96-101`；来源 t0187_code_f0001。
