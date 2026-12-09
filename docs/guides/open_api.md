# 开放 API 使用指南

欧宝可在手机端开启受控 HTTP API，供同一局域网、VPN 或用户自备穿透网络中的其他 Agent 驱动手机。API 默认关闭；开启后所有触控仍由 ESP32-S3 外设硬件执行，App 不申请无障碍手势权限。

## 开启

1. 确认欧宝无障碍服务已启用且外设已连接。
2. 打开「欧宝 → 设置 → 模型与执行 → 开放 API」。
3. 开启「开放 API」。App 会自动生成 32 字节随机 Bearer Token，并展示 `http://<手机IP>:<端口>`。
4. 按需修改端口（`1024..65535`，默认 `8765`）。端口变更后在弹窗内点「保存端口」。
5. 点「复制 Token」，仅在受控设备间传递。不要写入仓库、聊天记录或日志。

关闭开关立即停止监听。重新生成 Token 会立即吊销旧 Token。

## 风险拦截

设置同一弹窗内的「风险拦截」默认开启，会拦截密码框、支付/转账/付款/删除、来电界面、`FLAG_SECURE` 与自身界面操作。开启时，收银台、待付款与待最终本人确认提交等常规交接点由模型生成自然中文提示并以「待本人确认」停手；密码框、防截屏、来电、删除等真实风险以「安全风险已停手」展示具体原因。两类停手都保留「我已处理，继续 / 返回欧宝 / 收起」原位操作，不强制跳离当前页面。

关闭时必须二次确认。关闭后软件层不再停手，允许向密码框定位、点击、输入、清空与提交；锁屏与硬急停仍是最小安全底线，开发测试模式仍只允许测试靶场与系统界面。

## 客户端挂载

外部 Agent 直接读取仓库根 `.agents/skills/omni-bot-api/SKILL.md`。该文档含全部端点、请求/返回格式、`401/409/413/429` 处理与任务级/原子级选择指南。

最小检查：

```bash
BASE="http://192.168.1.20:8765"
TOKEN="${OMNI_BOT_API_TOKEN:?从手机设置页复制}"

curl -s -H "Authorization: Bearer $TOKEN" "$BASE/v1/health"
curl -s -H "Authorization: Bearer $TOKEN" "$BASE/v1/observation?include_screenshot=true"
```

任务级异步驱动：

```bash
TASK=$(curl -s -X POST -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"goal":"打开测试 App，在表单输入 Alice 并提交"}' "$BASE/v1/tasks" | jq -r .task_id)
curl -s -H "Authorization: Bearer $TOKEN" "$BASE/v1/tasks/$TASK"
```

并发限制：同一时间仅允许 1 个任务或 1 个原子操作，冲突返回 `409`；只读查询与急停不受限。

## 审计与排障

- 审计日志：App 私有目录 `filesDir/api_audit/audit.jsonl`，只记录方法、路径、状态、来源、体积与耗时。
- 开启后若无法连接：先确认无障碍服务在运行、手机与客户端同网段、端口未被其他应用占用。
- 返回 `401`：检查 Token 是否被重置；`409`：等待当前任务结束或调用 `POST /v1/tasks/stop`；`429`：降低请求频率。
- 运行日志与步骤截图可通过 `/v1/runtime-logs` 系列接口读取，属于敏感数据。
