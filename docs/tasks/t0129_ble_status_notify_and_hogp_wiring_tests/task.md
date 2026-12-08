# Task spec

## 背景

- 来源：t0118 测试 review 的 `t0118_test_f0003` / `t0118_test_f0004` 两条 minor finding（2026-12-08）
- 内容：补齐以下测试缺口，不改变产品行为：
    - `BleGattTransport` 的 `NOTIFY_UUID` 状态通知订阅与 `onCharacteristicChanged` → `StandaloneAgentHost.applyLiveStatusJson` 分发接线；
    - 分裂态下顶栏徽章/设置页连接状态的非绿色取值，以及 BLE 路径恢复就绪后告警条隐藏；
    - `BleHogpCoordinator.smpSettleDelayMs()` 在输入已挂载/未挂载时的返回值与 `nudgeHidHost` 调用次数；
    - `BleBridgeSession.beforeReconnectAttempt` 与重连后 `buildConnectedPeripheralSnapshot` 刷新/再次 `connectPeripheral` 的接线。
- 非范围：不改变 HID 就绪契约、重连策略或 UI 文案；若接线本身缺失，先修根因再补测试。
- 来源任务：`t0118`（已合入前的测试 review）。

## 补充范围（t0118 代码 review 第 2 轮 minor）

- `PointerExecutor.systemBleHidReadyProvider` 默认值仍为 `{ true }`（fail-open）；移除默认或改为显式必填，并更新全部测试构造点按真实系统挂载状态注入。

- `handleLinkTransition` 的 `disconnected`/`reconnected` 接线与 `InputManager.InputDeviceListener` 注册/回调断言（t0118 test f0008）。

- 补 AC-0005 的语音触发（`🎙️ 嗨小欧`）与分裂态关闭/重开「输入设备」的 `dumpsys`/截图 artifact（t0118 test f0009）。
