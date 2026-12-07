---
pid: "p048"
slug: "seamless_auto_recover_and_reconnect"
status: "closed"
resolution: "resolved"
reason: "持久化用户独立待命与外设自动重连意图，实现 WRITE_SECURE_SETTINGS 下无障碍静默自愈重绑、onServiceConnected 与亮屏自动恢复独立待命、ESP32 断线后低功耗指数退避自动重连及设置页电池无限制保活引导，并补齐自动化回归单测。"
fix_ref: "main"
---
# p048 无障碍静默自愈、自动恢复待命与 ESP32 外设无感自动重连

- 来源：用户 2026-12-07 真机体验提出（退出/重启 App 后无障碍权限会掉、外设也会断开，每次都需要手动点「恢复」和「重连」，期望无感丝滑连接体验）。
- 内容：
    1. **持久化用户“已启用随身待命/已配对自动重连”意图**：只要用户此前开启过独立待命并配对过 ESP32 外设，后续 App 启动、回到前台、无障碍服务重连或开机/亮屏时，自动按静默恢复流程拉起全链路，无需用户手动点击「恢复」和「重连」。
    2. **无障碍静默自愈**：检测到系统解绑或关闭了 `AiOuAccessibilityService` 且已具备 `WRITE_SECURE_SETTINGS` 权限时，后台自动静默拉回无障碍服务（无需跳转系统设置页）。
    3. **无障碍就绪后自动恢复独立待命**：`AiOuAccessibilityService.onServiceConnected()` 绑定后若用户处于随身待命偏好，自动调用 `startStandaloneStandby()` 挂载前台常驻保活通知。
    4. **ESP32 蓝牙无感自动重连与保活**：在 `StandaloneAgentHost` / `BleGattTransport` 增加断线后低功耗退避自动重连机制（并在启动/亮屏/无障碍恢复时主动触发重连），结合系统防杀后台引导（电池不限制 + 多任务锁卡片）实现日常无感在线。
- 处理：main；resolution=resolved；reason=持久化用户独立待命与外设自动重连意图，实现 WRITE_SECURE_SETTINGS 下无障碍静默自愈重绑、onServiceConnected 与亮屏自动恢复独立待命、ESP32 断线后低功耗指数退避自动重连及设置页电池无限制保活引导，并补齐自动化回归单测。
