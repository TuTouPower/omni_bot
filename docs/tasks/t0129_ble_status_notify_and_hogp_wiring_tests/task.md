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

## 契约区

### 范围

- 补齐 BLE 状态通知分发与 HOGP 重连接线的接线测试及真机留证，不改变产品行为；若核查发现接线本身缺失，先修根因再补测试。
- 核实 `PointerExecutor.systemBleHidReadyProvider` 注入面：主代码已核实为无默认必填（`pointer_executor.kt` 构造参数无默认值，生产装配传 `::isSystemBleHidMounted`，测试构造点全量显式注入），实施时复核仍满足该形态。

### 非范围

- 不改变 HID 就绪契约、重连策略或 UI 文案（接线缺失时的根因修复除外）。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [ ] AC-0001：`BleGattTransport` 的 `NOTIFY_UUID` 状态通知经 `onCharacteristicChanged` 到达 `StandaloneAgentHost.applyLiveStatusJson` 分发，通知载荷引起实时状态更新（接线测试断言）。
- [ ] AC-0002：分裂态下顶栏徽章与设置页连接状态取非绿色值；BLE 路径恢复就绪后告警条隐藏（UI 状态测试断言三处一致）。
- [ ] AC-0003：`BleHogpCoordinator.smpSettleDelayMs()` 在输入已挂载与未挂载两种状态下的返回值及 `nudgeHidHost` 调用次数符合既有契约（测试断言）。
- [ ] AC-0004：`BleBridgeSession.beforeReconnectAttempt` 在重连前完成状态刷新，重连后经 `buildConnectedPeripheralSnapshot` 刷新并再次 `connectPeripheral`（接线测试断言）。
- [ ] AC-0005：`handleLinkTransition` 的 `disconnected`/`reconnected` 接线与 `InputManager.InputDeviceListener` 注册及回调有测试断言；`PointerExecutor` 无 fail-open 的系统挂载默认值（构造必须显式注入，未挂载状态下指针动作被拒绝）。
- [ ] [deploy] AC-0006：真机以语音触发「🎙️ 嗨小欧」并在分裂态关闭/重开「输入设备」后，留存可复核的 `dumpsys` 输出与截图 artifact。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

- AC-0006：需真实设备与人工操作，全量离线测试无法覆盖，替代验证为归档 `dumpsys` 与截图证据并核对其与状态断言一致。

## 上下文区

- 关联 spec：docs/specs/standalone_voice_assistant.md
- 来源：t0118 测试 review `t0118_test_f0003`/`t0118_test_f0004`，t0118 代码 review 第 2 轮 minor（provider 默认值），`t0118_test_f0008`/`t0118_test_f0009`

### 有意不测

- 无：全部行为均有自动化测试或真机留证覆盖。

### 测试策略

- JVM/Robolectric 单测：以伪造广播/状态载荷驱动接线两端，参数化覆盖已挂载/未挂载与断开/重连分支。
- 真机 `[deploy]` AC-0006 按测试策略执行并归档脱敏证据。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

无

### 风险与回退

- 风险：补测暴露真实接线缺失，范围由测试扩展为修复；fail-open 默认若仍存在于测试替身，结论需区分生产与测试注入面。
- 回退：仅测试与留证变更为主，回滚提交即恢复；根因修复则按既有契约最小修正。

### 依赖与约束

- provider 现状已核实（见范围），实施时以当前主干复核为准，不沿用过时描述。
- 真机证据需解锁设备与 ADB 授权，密钥类输入不写入证据。

### Finalization 时更新的 blueprint

- `docs/blueprint/testing.md`：补充本 task 覆盖的 BLE 接线测试条目。
