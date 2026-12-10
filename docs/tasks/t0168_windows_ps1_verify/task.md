# Task spec

## 背景

- 来源：t0146 Round1 审查 t0146_gen_f0003 遗留
- 内容：在原生 Windows 10/11 环境以 Windows PowerShell 5.1 与 PowerShell 7+ 双版本实跑 `assets/user_skill/omni-bot/scripts/find_devices.ps1`：`--simulate` 输出、指定子网单设备 mock `/v1/health` 探活输出 JSON 数组（字段九项同构）、默认网段推导（`Get-NetRoute` 默认路由接口取址）真实发现留证。t0146 已在 macOS 以 pwsh 7.5.3 portable 完成 Parser 语法解析、simulate 与单设备探活实跑（`Get-Net*` 子网分支在 macOS 不可达、显式子网路径已验）；本草稿只补 Windows 原生双版本证据。
