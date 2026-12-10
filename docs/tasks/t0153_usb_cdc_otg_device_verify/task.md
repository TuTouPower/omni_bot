# Task spec

## 背景

- 来源：t0149 遗留（AC-0005 拔线回退 BLE 分支经用户豁免，见 `docs/tasks/t0149_usb_cdc_dual_mode_transport/progress.md`）
- 内容：t0149 已完成固件 USBCDC 控制通道、Android `UsbCdcTransport`、有线/蓝牙双模自动接管，并真机验证了 C-to-C 直连（`transport=usb_cdc`、`mode=usb_abs`、系统蓝牙关闭下真实点击与滑动生效）。唯一未在真机闭环的是「拔掉 USB 后自动回退 BLE 控制」：该分支需要板子脱离 USB 数据但仍保持通电（充电头或充电宝独立供电），验收时无此条件，故以宿主单测覆盖替代。
- 待补验要点：板子独立供电后 BLE 广播按 `PairingWindow`/主人记录恢复、手机自动或手动重连既有 `BleBridgeSession`、`/v1/peripheral` 由 `transport=usb_cdc` 切为 `ble_gatt`、切换期间无残留按压与并发双写、控制动作在回退后继续可用。
- 前置条件：已刷 t0149 及之后固件的 ESP32-S3 板、独立 USB 供电（充电头/充电宝）、已配对手机、已装 APK。

## 契约区

### 范围

- USB CDC 会话建立：板子接通 USB 数据通道后，手机侧 `/v1/peripheral` 回读 `transport=usb_cdc`，经 CDC 通道完成点击/滑动真实生效留证。
- BLE 直连等价验证（无人适配）：板子处于可广播状态时，手机经既有配对重连 `BleBridgeSession`，`/v1/peripheral` 回读 `transport=ble_gatt`，控制动作（点击/滑动）在 BLE 通道继续可用，切换期间无残留按压（`releaseAll` 回读/状态核对）与并发双写。
- 拔线瞬时回退路径判定：区分「瞬时切换链路（拔线→广播恢复→自动重连）」与「BLE 直连可用性」两部分分别判定；前者在无人条件下无法触发物理拔线，仅做 MAC 侧可达的等价检查，其余如实登记为未实测子项，不以宿主单测冒充真机闭环。

### 非范围

- 不改固件双模逻辑；发现缺陷只登记新 bug 草稿。
- 不做 OTG 手机直连板子的物理线缆切换验证（板子固定接 Mac 拓扑）。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [ ] [deploy] AC-0001：USB CDC 会话建立后 `/v1/peripheral` 回读 `transport=usb_cdc` 且点击/滑动真实生效（testapp 界面状态变化留证）。
- [ ] [deploy] AC-0002：BLE 通道建立后 `/v1/peripheral` 回读 `transport=ble_gatt`、控制动作继续可用，状态回读无残留按压，单时刻仅一条在控通道（无并发双写）。
- [ ] [deploy] AC-0003：拔线瞬时回退链路（拔线 → 广播按配对窗口恢复 → 手机自动重连）逐段判定：可达段落留证实测，不可达段落如实登记未实测与原因，不以单测冒充真机闭环。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

- 全部 AC 依赖真板双模通道与手机端状态回读，不可纯离线测试；以 `/v1/peripheral` 回读、testapp 状态变化与日志留证替代，登记于 `progress.md`。

## 上下文区

- 关联 spec：docs/specs/lan_bridge_fleet_control.md
- 来源：t0149 AC-0005 遗留拆分

### 有意不测

- 拔线瞬间的自动化触发：无人条件下无物理拔线手段，仅判定登记，不伪造覆盖。

### 测试策略

- 宿主单测先行：USB CDC 会话/双模切换既有用例全绿后再上真机。
- 真机：经开放 API 与 ADB 驱动状态回读和 testapp 动作验证，证据脱敏归档。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

无。

### 风险与回退

- 风险：通道切换期残留按压或双写。执行前以状态回读核对在控通道唯一，异常停手留证不强行继续。
- 回退：验证失败不改板子模式配置，恢复至验证前通道状态并记录。

### 依赖与约束

- depends_on：t0155（绑板会话先行建立，本 task 只验通道切换面）。

### Finalization 时更新的 blueprint

- `docs/blueprint/testing.md`：USB CDC 与 BLE 双模真机验证结论同步（如与既有描述不一致）。
