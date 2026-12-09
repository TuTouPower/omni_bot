# Task spec

## 背景

- 来源：t0127 首轮 review 遗留（`t0127_code_f0007` 与测试轴未进表提示）。
- 内容：收敛双外设收音路由与徽章文案的重复实现，并补齐少量协议/交互细节测试：
    - 抽出单一 `VoiceRoutingPolicy`（`usePhoneMic(mode, connected, micState)` 与 `micBadgeLabel`）供 `StandaloneAgentHost`、`MainActivity`、`VoiceDialogCoordinator`、体检与设置页复用，消除 `PHONE || (AUTO && (!connected || micState==ABSENT))` 多处分叉。
    - 统一主页顶栏徽章与设置页「ESP32 外设」分组的「无麦 / 板载麦」后缀，避免任意一处调整导致 UI 与路由不一致。
    - 补 `BOOT`（GPIO0）8 秒长按解绑端到端用例（短按 GPIO0 与会话级 8 秒状态机组合路径）。
    - 补设置页外设分组「无麦 / 无外接麦 · 手机麦」文案断言。
    - 补 `PhoneMicCaptureTest` 急停用例对 `stop()` 的断言。
    - 上述均为可独立验证的收敛工作；不入行为 AC 的版本号/目录结构。
    - `t0127_code_f0015`：配置不可写时收音源单选不得改写内存并渲染未保存值，需失败回滚与提示。
    - `t0127_test_f0006`：NFC 开麦分支无测试；`t0127_test_f0007`：BOOT 急停后停止播报无断言。
    - 固件前台服务类型切换/采集钩子异常、会话代际等已修项的回归余量可一并补强。
    - `t0127_code_f0017`：前台非待命手机麦采集结束后服务仍停在前台，`setOngoing(true)` 的「欧宝画面共享已开启」通知不消失；采集结束且 `standbyMode == NONE` 时应 `stopForeground(STOP_FOREGROUND_REMOVE)` + `hide()`，并按纯手机麦采集语义调整通知文案。
    - `t0127_code_f0018`：无障碍服务实例缺失时点击 🎙️ 仍以「待命前台服务不可用」失败，需中性且准确的错误文案。
    - `t0127_code_f0019`：本条用于修正 `t0138` 转派记录中 f0017/f0018 内容对调与 f0017 退出前台/移除通知范围遗漏；本条随 `t0138` 实施自然关闭。
    - `t0127_test_f0008`：`p`/`a` 模式在连接、重连、设置切换三个真实调用点无测试。
    - `t0127_test_f0009`：强制模式板载唤醒抑制与断链复位无断言。
