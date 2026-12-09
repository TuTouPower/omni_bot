# bundle_followup_q_strategy_04

## Summary

仓内设计证据否定“仅所有者本机 adb forward”：run_regression 默认经 adb forward 至 127.0.0.1，但 --api-url 可直连，且 README/指南/skill/规格/架构均将外部 Agent 定位为同一局域网/VPN/自备穿透内的调用方。设计信任级别是“所有者显式开启后、由所有者提供给受控网络内其他 Agent 的完整持有者凭据”，不是半可信身份，也明确以受控网络假设而非不可信 LAN 为前提；Token 与开关持久化、服务端无有效期/时长门禁，故长期持有在技术上成立，但仓内无实际持有者、持有时长或无人值守开启的部署记录，必须由用户明示实际拓扑。实际拓扑决定 f_api_02/f_api_03 是已接受残余还是上调项。

## Findings

No findings.

## evidence

```json
[
  "tests/e2e/run_regression.py:390-407,430 默认无 --api-url 时执行 adb forward 并访问 http://127.0.0.1:<port>；:398-399 给出 --api-url 时原样直连，无 scheme/host 校验（与 f_hoste2e_08 一致）",
  "README.md:31 开放 API 供局域网或 VPN 内其他 Agent 驱动手机；README.md:47-55 开发回归示例同时给出 adb forward 与 --api-url 直连两种路径",
  ".repo_template/skills/omni-bot-api/SKILL.md:3,9-19 定位电脑或局域网内其他 Agent 挂载，API 默认关闭并须手机持有人显式开启，调用方须与手机同 LAN/VPN 或用户自备穿透网络，Token 为唯一凭据且不得写入仓库/示例/日志；:237 允许 Token 来自调用方自己的密钥管理系统",
  "docs/guides/open_api.md:3,11 供同一局域网/VPN/自备穿透网络中的其他 Agent 驱动，Token 仅在受控设备间传递；docs/specs/standalone_voice_assistant.md:60,63 与 docs/blueprint/architecture.md:20,54 同义：LAN/VPN 内外部 Agent 直接挂载 skill",
  "docs/blueprint/decisions/20261209_open_api_listen_surface.md:5,9,15,17 明文 HTTP + 单 Token，Token 泄露可驱动整机；目标场景是持有人自备的受控网络（同一局域网/VPN/穿透），不做 TLS、靠该受控网络假设与轮换纪律，公网主动攻击不在场景内",
  "docs/blueprint/decisions/20261209_open_api_listen_surface.md:21-23 明确拒绝对接口绑定收窄、来源子网白名单与内置 TLS；服务默认 0.0.0.0 实际可达面仍包括蜂窝/热点/共享网络（:5,16），网络信任靠部署假设而非代码门禁",
  "src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:189-217 服务随持久化 apiEnabled 开关启停、由前台保活服务托管，仅关闭开关或服务销毁才停监听；仓内未见 Token 有效期、API 最长开启时长、按 Agent 分发凭据或无人值守门禁",
  "docs/tasks/t0125_open_api_and_risk_guard_toggle/task.md:36,52 与 progress.md:36 记录验收从同一局域网客户端调用、测试后恢复 API 关闭——证明既有验收按受控 LAN 与用后关闭操作，不证明实际长期部署拓扑",
  "docs/tasks/t0128_remove_mac_screen_sharing_debug_entry/progress.md:35-37 回归经 adb forward 或 --api-url、测试后关闭开放 API 并移除 adb forward——仅证明回归操作惯例，不构成长期持有门禁"
]
```

## result

```json
"needs_user"
```
