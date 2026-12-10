# 开放 API 使用指南（电脑控制）

欧宝可在手机端开启「电脑控制」，供同一局域网、VPN 或用户自备穿透网络中的其他 Agent 驱动手机。默认关闭；开启后所有触控仍由 ESP32-S3 外设硬件执行，App 不申请无障碍手势权限。

`bridge` 构建变体把设备身份、三项就绪、电脑控制开关与硬急停收敛到一屏首屏：设备名/分组可直接编辑，三项就绪分别提供无障碍开启/一键自愈、电池优化白名单/通知权限、扫码绑板/按 RSSI 选板与内置固件蓝牙升级。该变体没有单聊对话流、端侧 VLM 配置与唤醒词入口；`/v1/tasks*`、`/v1/vlm-profiles*`、`/v1/voice/listen`、`/v1/voice/transcript`、`/v1/wake-words*` 统一返回 `501` 与 `error_code=UNSUPPORTED_IN_BRIDGE`，`GET /v1/health` 的 `edition` 为 `bridge`。观测、原子动作、外设、`/v1/speech` 离线 TTS、设置与运行日志接口照常可用。

## 开启

1. 确认欧宝无障碍服务已启用且外设已连接（免口令绑板：外设配对后空口令同样可用）。
2. `standalone` 打开「欧宝 → 设置 → 模型与执行 → 电脑控制」；`bridge` 直接使用首屏「局域网电脑控制」开关。
3. 开启「电脑控制」。App 立即监听 `0.0.0.0:<端口>` 并注册 `_aiou._tcp` mDNS 广播。
4. 按需修改端口（`1024..65535`，默认 `8765`）。端口变更后在弹窗内点「保存端口」。
5. 按需修改「设备名称」与「分组编号」；也可由局域网电脑经 `PATCH /v1/device` 远程改名编组。

关闭开关立即停止监听并注销广播。局域网内**零鉴权**：不校验 `Authorization`，无头或任意头都放行，因此只在受控网络内开启，用完即关。

## 局域网自动发现

电脑控制开启期间手机广播 `_aiou._tcp`：

- 实例名 = 设备名称（默认「机型-短尾」，如 `MyPhoneA1B2`）；
- TXT：`device_id`、`device_name`、`device_group`、`port`、`edition`、`link`（`usb_cdc`/`ble_gatt`/`none`）、`peripheral`（已连/已绑板广播名或 MAC，未绑为 `none`）。

Mac 侧验证：

```bash
dns-sd -B _aiou._tcp
curl -s http://<手机IP>:8765/v1/health
```

改名、外设插拔/链路切换或关闭电脑控制都会刷新或注销广播。跨子网组播可能被路由器拦截，此时用同网段 `/24` 并发 `GET /v1/health` 兜底探活。

## 设备身份

`GET /v1/health` 返回 `device_id`、`device_name`、`device_group`、`edition`、`busy` 与外设链路概要。`device_id` 首次生成后随加密快照与口令备份往返，老快照首次读取时惰性补齐。

批量编组：

```bash
curl -s -X PATCH -H "Content-Type: application/json" \
  -d '{"device_name":"#01号机","device_group":"A组"}' \
  http://<手机IP>:8765/v1/device
```

名称不能为空且不超过 32 字符；分组可为空但不超过 32 字符。保存后立即落盘并刷新 mDNS 实例名。

## 风险拦截

设置同一弹窗内的「风险拦截」默认开启，会拦截密码框、支付/转账/付款/删除、来电界面、`FLAG_SECURE` 与自身界面操作。开启时，收银台、待付款与待最终本人确认提交等常规交接点由模型生成自然中文提示并以「待本人确认」停手；密码框、防截屏、来电、删除等真实风险以「安全风险已停手」展示具体原因。

局域网也可读写该开关（`PATCH /v1/settings {"risk_guard_enabled": false}`），每次变更都写审计日志（来源、旧值→新值）。关闭后软件层不再停手，但两条底线与开关解耦、永不关闭：

- **锁屏禁触控**：设备锁定时原子点击/输入仍被硬拒绝；
- **空快照 fail-closed**：无障碍观察快照不可用时只放行 `Wait`/`Home`/读屏类动作，绝不跳过护栏直发外设。

## 免口令扫码绑板

设置页「免口令绑板」提供两条路径：

1. **扫码绑板**：内置相机扫码解析板面二维码（明文 MAC 或 `aiou://pair?mac=...`），直接调用系统 `createBond()` 拉起配对弹窗，配对成功后自动建立控制通道。
2. **按信号选板**：扫码取消或无相机权限时，短扫 `AI Fei-*` 设备并按 RSSI 由强到弱列出尾号供选择。

扫码解码使用 ZXing core 纯本地实现，不依赖 Google Play Services，国产无 GMS 机型可离线使用。

## 客户端挂载

外部 Agent 直接读取仓库根 `.agents/skills/omni-bot-api/SKILL.md`。该文档含全部端点、请求/返回格式、`403/409/413/429` 处理与任务级/原子级选择指南。

最小检查：

```bash
BASE="http://192.168.1.20:8765"
curl -s "$BASE/v1/health"
curl -s "$BASE/v1/observation?include_screenshot=true"
```

任务级异步驱动：

```bash
TASK=$(curl -s -X POST -H "Content-Type: application/json" \
  -d '{"goal":"打开测试 App，在表单输入 Alice 并提交"}' "$BASE/v1/tasks" | jq -r .task_id)
curl -s "$BASE/v1/tasks/$TASK"
```

并发限制：同一时间仅允许 1 个任务或 1 个原子操作，冲突返回 `409`；只读查询与急停不受限。急停（`POST /v1/tasks/stop`、`POST /v1/tasks/{id}/stop`）豁免入站限流，配额耗尽时仍可立即停止。

## 审计与排障

- 审计日志：App 私有目录 `filesDir/api_audit/audit.jsonl`，记录方法、路径、状态、来源、体积与耗时；设置变更额外记录字段与旧值→新值，均不含请求体正文。
- 开启后若无法连接：先确认无障碍服务在运行、手机与客户端同网段、端口未被其他应用占用。
- 返回 `403`：风险拦截或密码框受限，先让持有人确认；`409`：等待当前任务结束或调用 `POST /v1/tasks/stop`；`413`：请求体过大；`429`：降低请求频率（急停除外）。
- 运行日志与步骤截图可通过 `/v1/runtime-logs` 系列接口读取，属于敏感数据。
