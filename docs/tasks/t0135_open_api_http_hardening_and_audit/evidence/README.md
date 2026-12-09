# t0135 开放 API 真机验收证据（脱敏）

- 时间：2026-12-09（设备本地时间 21:22 前后）
- 设备：一台已解锁的 Android 手机（魅族 20），App 为本 task 分支的 debug 构建覆盖安装
- 采集：Mac 侧用 HTTP 客户端经局域网访问端侧开放 API；Token 与设备地址仅在采集脚本内存中使用，落盘内容已替换为 `<redacted-token>` / `<device-ip>`，列表证据只保留本次任务一条与计数，不含历史任务正文

## 证据清单

- `health.json`：带 Token 的 `GET /v1/health` 返回 200，不带 Token 返回 401。
- `observation.json`：`GET /v1/observation?include_screenshot=false` 返回 200，`secure_frame=false`（采集时刻前台是欧宝设置页，`foreground_package=com.aiou.agent`，非受保护窗口；元素文本已截断）。
- `task.json`：`POST /v1/tasks {"goal":"打开测试App"}` 返回 202，轮询终态 `finished`，`steps=1`（Tier-0 快速路径直达），含 `runtime_log_id`。
- `runtime_logs_list.json`：`GET /v1/runtime-logs` 返回 200（只列计数与本次任务摘要）。
- `runtime_log_detail.json`：按 `runtime_log_id` 拉取任务详情与步骤日志（截断），200。
- `deleted_endpoint_check.json`：`DELETE /v1/runtime-logs` 返回 404（端点已删除），随后列表仍可读、留存任务计数不变。
- `testapp_home.jpg`：任务完成后手机前台为测试 App 首页的截图（`adb screencap`，已缩放）。

## 复核要点

- 鉴权：401/200 对照见 `health.json`。
- 任务链路：创建 202 → 终态 finished → 运行日志可按 id 拉取，见 `task.json` 与 `runtime_log_detail.json`。
- 删除端点已下线：见 `deleted_endpoint_check.json`。
