# Task spec

## 背景

- 来源：t0152 偏差登记承接（AC-0002 手机扫描可见性、AC-0003 BLE 加密主人链路裸 hello 在板 USB 挂 Mac 布线下不可观察，见 t0152 evidence/ble_scan_deviation.txt）
- 内容：板脱离 USB（或总线真正 suspend）环境下补验：手机扫描可见唯一广播名 `AI Fei-5B1249` 且尾缀与 BT 地址一致；SMP 加密主人链路上裸 `hello` 成功并回读 `status`/`ota_info`。补验时板须先经 CDC 解绑开配对窗或由手机认领主人。
- 2026-12-11 进展：板已脱离 Mac USB 独立供电；手机 App 已扫到 `AI Fei-5B1249` 并完成 SMP 绑定（bonded 列表含该设备），App 口令已填并点连接验证过鉴权连通（`ble_abs`、固件 0.5.0）。本条正式补验在既有链路基础上采集扫描唯一性、地址尾缀一致与会话状态回读证据；unified 带口令构建的 hello 为鉴权 hello（非空口令构建不接受裸 hello），AC 口径相应修正。

## 契约区

### 范围

- 板保持脱离 Mac USB 独立供电，手机端扫描列出唯一目标广播并核对板标识尾缀与 BT 地址一致。
- SMP 加密主人链路建立（bonded + `ble_paired=true`），鉴权会话下回读 `status` 关键字段与 `ota_info` 版本并留证。

### 非范围

- 不刷固件、不解绑、不改生产代码；不验证物理点击与语音分段（t0169）。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [ ] [deploy] AC-0001：板脱离 Mac USB 独立供电时，手机 App 按信号扫描仅列出一台目标板 `AI Fei-5B1249`，其尾缀与系统 bonded 记录的 BT 地址末三字节一致；扫描与地址回读落盘 evidence。
- [ ] [deploy] AC-0002：SMP 加密主人链路已建立（bonded 且 `ble_paired=true`），鉴权 hello 成功（外设已连接），`status` 回读 `mode`/`transport`/`ble_abs`/`path_guard`/`keyboard=false` 与现行统一契约一致，`ota_info` 版本非空（0.5.0）。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

- AC-0001、AC-0002：均为真机部署 AC，不可自动单测；以 App 扫描界面回读、系统 bonded 记录与开放 API 外设状态回读落盘 `evidence/` 替代验证。

## 上下文区

- 关联 spec：docs/specs/lan_bridge_fleet_control.md
- 来源：t0152 AC-0002/AC-0003 偏差登记

### 有意不测

- 无线裸 hello（空口令）：现行 unified 为带口令构建，按鉴权 hello 验收，与空口令构建的裸 hello 语义等价于「SMP 主人链路 + 凭据通过」。

### 测试策略

- 真机黑盒：App 按信号扫板界面回读、系统 bonded 设备记录、`/v1/peripheral` 状态回读，证据落盘 `evidence/`。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

- 无

### 风险与回退

- 风险：配对窗 180 秒超时（扫描不可见或绑定被拒）、板独立供电中断、扫描列出同名残留设备混淆。
- 回退：长按 BOOT 键 8 秒重开配对窗后重试；无状态破坏性变更。

### 依赖与约束

- 前置：板已脱离 Mac USB 独立供电（2026-12-11 用户操作）；手机解锁、App 口令已填、BLE 权限已放行；SMP 绑定已于本轮前置建立，正式补验复核绑定与会话状态。

### Finalization 时更新的 blueprint

- `docs/specs/lan_bridge_fleet_control.md`：tasks 清单登记 t0164；`docs/blueprint/testing.md` 同步脱离 USB 补验结论（承接 t0153/t0155 注记）。
