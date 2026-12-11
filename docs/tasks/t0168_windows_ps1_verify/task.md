# Task spec

## 背景

- 来源：t0146 Round1 审查 t0146_gen_f0003 遗留
- 内容：在原生 Windows 10/11 环境以 Windows PowerShell 5.1 与 PowerShell 7+ 双版本实跑 `assets/user_skill/obot/scripts/find_devices.ps1`：`--simulate` 输出、指定子网单设备 mock `/v1/health` 探活输出 JSON 数组（字段九项同构）、默认网段推导（`Get-NetRoute` 默认路由接口取址）真实发现留证。t0146 已在 macOS 以 pwsh 7.5.3 portable 完成 Parser 语法解析、simulate 与单设备探活实跑（`Get-Net*` 子网分支在 macOS 不可达、显式子网路径已验）；本草稿只补 Windows 原生双版本证据。
- 2026-12-11 更新：执行环境为 VMware Fusion Windows 11 ARM 虚拟机（桥接网络 `192.168.31.130`，与双手机同网段）；系统自带 PowerShell 5.1，便携版 PowerShell 7.7.1 已装入 guest 供实跑。

## 契约区

### 范围

- Windows PowerShell 5.1 与 7.7.1 各跑三段：`--simulate`、显式子网单设备 mock `/v1/health` 探活、默认网段（`Get-NetRoute` 推导）真实发现；每段输出落盘证据回传。
- mock 服务由 guest 内临时 Python HTTP 服务提供（`/v1/health` 形状对齐真机），跑完即停。

### 非范围

- 不改 `find_devices.ps1` 探活逻辑（实测发现 PS5.1 缺 `System.Net.Http` 加载的一行兼容缺陷，在本条根因修复并注明，其余逻辑不变）；不验 macOS/Linux 脚本（已证）。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [x] AC-0001：PowerShell 5.1 与 7.7.1 各跑 `--simulate` 均退出 0 且输出九字段同构样例数组。
- [x] AC-0002：双版本各跑显式子网（`127.0.0.0/24` 回环段，mock 绑 guest 本机 8765）对 mock `/v1/health` 探活，均输出仅含 mock 设备的单元素 JSON 数组且九字段齐全。
- [x] [deploy] AC-0003：双版本各跑默认模式（`Get-NetRoute` 推导网段）真实发现均列齐同网段两台真机（device_name/device_id/base_url 逐台可区分）。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

- AC-0001 至 AC-0003：均为 Windows 原生环境实跑行为，不可自动单测；以双版本原始输出落盘 `evidence/` 并回读核验替代验证。

## 上下文区

- 关联 spec：docs/specs/lan_bridge_fleet_control.md
- 来源：t0146 Round1 审查 `t0146_gen_f0003`

### 有意不测

- 无。

### 测试策略

- Windows 原生黑盒三段双版本实跑（输出原文落盘）+ 仓内 `test_user_skill_contract.py` 静态契约回归。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

- 无

### 风险与回退

- 风险：PS5.1 语法/编码兼容差异、guest 网络模式变化致默认段扫空、mock 端口占用。
- 回退：默认段扫空时复核桥接网络与双机在线后重试对应段；脚本兼容缺陷已在本条根因修复（见范围），回退为还原该守卫行。

### 依赖与约束

- 前置：VMware Windows 11 ARM 虚拟机桥接在 `192.168.31.0/24`（2026-12-11 已切换并实测双机 8765 可达）；PowerShell 5.1 系统自带、7.7.1 便携版在 guest 用户目录；双手机电脑控制开启在线。

### Finalization 时更新的 blueprint

- `docs/specs/lan_bridge_fleet_control.md`：tasks 清单登记 t0168；`docs/blueprint/testing.md` 同步 Windows 双版本结论。
