---
name: omni-bot-api
description: 通过欧宝端侧开放 API 驱动一台 Android 手机：Bearer Token 鉴权、任务级异步下发与追问/急停、原子级屏幕观测与 ESP32 硬件点击输入、App 外设/模型/设置/运行日志与步骤截图管理。适用于电脑或局域网内的其他 Agent 挂载手机执行任务。
disable-model-invocation: true
metadata:
  opencode/autoinvoke: "false"
---

# 欧宝开放 API（omni-bot-api）

欧宝在手机端提供受控 HTTP API。所有触控仍由同一台手机经 ESP32-S3 外设硬件执行，不使用无障碍手势。API 默认关闭，必须由手机持有人显式开启。

## 前置条件

1. 手机安装欧宝、启用无障碍服务并完成外设配对。
2. 打开「欧宝 → 设置 → 模型与执行 → 开放 API」，开启「开放 API」。
3. 在同一页面复制 Bearer Token，并记录展示的地址（默认端口 `8765`）。
4. 调用方与手机处于同一局域网、VPN 或用户自备的穿透网络。本项目不内置公网穿透。
5. 视需要关闭「风险拦截」。关闭必须由手机持有人二次确认；关闭后密码、支付、删除、来电与受保护界面不再由软件停手，但设备锁定与硬急停仍是安全底线。

Token 是手机上的唯一凭据。不得写入仓库、示例或日志；泄露后立即在设置页「重新生成并吊销旧 Token」。

## 鉴权与传输

- 基地址：`http://<手机地址>:<端口>`，所有接口位于 `/v1`。
- 每个请求必须带：`Authorization: Bearer <token>`。
- 缺失或错误 Token：`401`；同一来源超过每分钟 120 次：`429`；请求体超过 64 KiB：`413`。
- 请求与响应均为 UTF-8 JSON，`Content-Type: application/json`。截图下载为 `image/jpeg`。
- 服务随欧宝无障碍前台保活服务启停；关闭开关立即停止监听。服务端每个请求写一行审计日志（方法、路径、状态、来源、体积、耗时），不记录 Token 与请求体。

## 全局执行互斥

同一时间只允许 **1 个任务** 或 **1 个原子操作**。已有任务或原子操作运行时，新的任务或原子操作返回 `409 Conflict`。

不受互斥阻塞的接口：全部只读查询（任务状态、观测、配置、历史、运行日志、截图）与 `POST /v1/tasks/{task_id}/stop`、`POST /v1/tasks/stop` 急停。急停会中止在途任务/外设动作并释放执行占用。

`409` 处理建议：指数退避重试 `GET /v1/tasks/{task_id}` 或 `GET /v1/health`，不要在忙时反复提交动作。

## 任务级接口

### 创建任务

`POST /v1/tasks`

```json
{"goal": "打开测试 App，在表单输入 Alice 并提交"}
```

`202 Accepted`

```json
{"task_id": "api-…", "status": "running", "poll": "/v1/tasks/api-…"}
```

### 查询任务

`GET /v1/tasks/{task_id}`

```json
{
  "task_id": "api-…",
  "goal": "…",
  "status": "running",
  "steps": 3,
  "reply": "",
  "blocked_reason": "",
  "notes": ["页面标题=表单"],
  "note_progress": "1/1",
  "pending_question": "",
  "runtime_log_id": "3f0c…",
  "created_at_ms": 1760000000000,
  "finished_at_ms": null
}
```

`status` 取值：`running`、`ask_user`、`finished`、`finished_partial`、`finished_blocked`、`blocked_goal`、`blocked_risk`、`blocked_stale`、`blocked_decision`、`blocked_execution`、`stopped_stuck`、`blocked_non_multimodal`、`stopped`、`max_steps`、`max_time`、`rejected`。

`runtime_log_id` 可直接用于 `/v1/runtime-logs/{id}` 读取本任务的逐步日志与截图。

### 回复 ask_user

`POST /v1/tasks/{task_id}/reply`

```json
{"answer": "北京"}
```

仅当任务 `status=ask_user` 时接受；否则 `409`。`202` 表示续跑已启动，继续轮询任务状态。

### 急停

- `POST /v1/tasks/{task_id}/stop`
- `POST /v1/tasks/stop`（停止当前全部 API 任务）

返回 `{"stopped": true, "elapsed_ms": 12}`。急停接口永远可用。

### 列表

`GET /v1/tasks` 返回 API 层最近任务；`GET /v1/tasks/current` 返回最后创建的任务或 `null`。

## 原子级接口

原子操作适合明确单步动作：先观测，再点按/输入，再观测。所有动作都经外设硬件执行。

### 屏幕观测（只读）

`GET /v1/observation?include_screenshot=true`

```json
{
  "ok": true,
  "foreground_package": "com.aiou.testapp",
  "locked": false,
  "secure_frame": false,
  "password_field": false,
  "elements": "[顶栏]\n@1 文本:首页(120,80)\n[内容区]\n@2 输入框:#name(500,420)",
  "element_count": 2,
  "screenshot_base64": "…",
  "screenshot_error": null,
  "width": 1080,
  "height": 2400
}
```

- `elements` 中每个元素都带归一化坐标（如 `(500,420)`），把目标元素坐标作为动作的 `x`/`y` 传入。
- `include_screenshot` 缺省为 false。截图受系统限频或受保护窗口时 `screenshot_error` 给出原因，其它字段仍返回。

### 点击与长按

`POST /v1/actions/tap` `{"x": 500, "y": 900}`

`POST /v1/actions/long_press` `{"x": 500, "y": 900, "duration_ms": 800}`

坐标是 `0..1000` 归一化值，左上为 `(0,0)`。

### 滑动

`POST /v1/actions/swipe`

语义方式（推荐）：

```json
{"direction": "up", "magnitude": "short", "duration_ms": 350}
```

`direction`：`up|down|left|right`；`magnitude`：`short`（浏览）或 `long`（翻页）。也可显式传 `x1,y1,x2,y2`。

### 输入

`POST /v1/actions/type`

```json
{"text": "Alice", "clear_first": true, "submit": false, "x": 500, "y": 420}
```

- `x/y` 可选，用于先聚焦目标输入框。
- `clear_first` 先清空，`submit` 在回读确认上屏后提交。
- 输入复用免实体键盘四级路由；响应中的 `route`、`verified`、`submitted` 是诚实回执。密码框无法明文回读时 `verified=false`、`masked_unverified=true`（仅确认非空、未核验内容），此时仍可提交但不得当作已核验。

### 按键、启动、返回、回桌面

- `POST /v1/actions/key` `{"combo": "enter"}`（`back`、`home`、`enter`、`search`、`send`、`done`、`go`）
- `POST /v1/actions/launch` `{"package": "com.aiou.testapp"}` 或应用中文名
- `POST /v1/actions/back`
- `POST /v1/actions/home`

成功时 `200`：

```json
{"ok": true, "action": "tap", "detail": "", "text_committed": true}
```

执行器拒绝时 `ok=false`，`detail` 给出原因，`error_code` 给出类型化错误码：占用中为 `BUSY`/`409`，风险拦截与密码框受限为 `RISK_BLOCKED`/`PASSWORD_FIELD_RESTRICTED`/`403`，其余参数或执行失败为 `400`。

## App 自身能力

|方法|路径|请求|说明|
|---|---|---|---|
|GET|`/v1/peripheral`|—|外设连接、HID 就绪、模式、唤醒词、配对窗、固件/OTA 状态|
|POST|`/v1/peripheral/connect`|`{"token":"<HID Token>"}`，可省略用本机已存口令|连接外设|
|POST|`/v1/peripheral/disconnect`|—|断开外设|
|POST|`/v1/peripheral/unpair`|—|解除外设绑定|
|POST|`/v1/peripheral/firmware-upgrade`|`{"token":"<HID Token>"}`，可省略用本机已存口令|校验 APK 内置配套固件并一键蓝牙无线升级（202 已开始）|
|GET|`/v1/wake-words`|—|板载唤醒词与当前词|
|POST|`/v1/wake-words/select`|`{"word_id":"…"}`|切换板载唤醒词|
|POST|`/v1/speech`|`{"text":"…"}`|本机离线中文 TTS 播报|
|POST|`/v1/voice/listen`|—|触发外设免唤醒收音（追问态保留上下文）|
|GET|`/v1/history`|—|任务历史与小账本|
|DELETE|`/v1/history`|—|清空任务历史，保留密钥与外设配置|
|GET|`/v1/settings`|—|查询设置；Token 仅返回 `api_token_configured`|
|PATCH/POST|`/v1/settings`|见下|修改安全设置字段|
|GET|`/v1/vlm-profiles`|—|多视觉大模型列表与激活 ID；密钥只回 `api_key_configured` 布尔值|
|POST|`/v1/vlm-profiles`|`id` 可选；`display_name`、`template`、`base_url`、`api_key`、`model`|新增或更新模型配置，不强制探测；回执不回显密钥|
|POST|`/v1/vlm-profiles/{id}/activate`|—|切换激活模型|
|POST|`/v1/vlm-profiles/{id}/probe`|—|执行多模态真值探测，返回 `passed`/`status`/`message`|
|DELETE|`/v1/vlm-profiles/{id}`|—|删除模型配置；删除激活项自动回退首个|

`PATCH /v1/settings` 可修改：`scope_mode`（`DAILY|DEV_TEST`）、`announce_steps`、`execution_limit_mode`（`STEPS|TIME|BOTH`）、`max_steps`、`max_duration_sec`、`stuck_threshold`、`capture_short_side`、`max_history`、`history_max_age_days`、`runtime_log_quota_mb`。开放 API 开关、端口、Token 与风险拦截开关只能由手机持有人在本机设置页修改。

## 运行日志与步骤截图（只读）

- `GET /v1/runtime-logs` → `{"used_bytes","quota_bytes","tasks":[{task_id,goal,status,model,started_at_ms,ended_at_ms,step_count,bytes}]}`
- `GET /v1/runtime-logs/{task_id}` → `{"task":{…},"steps_jsonl":"…","screenshot_steps":[1,2,3]}`
- `GET /v1/runtime-logs/{task_id}/screenshots/{step}` → JPEG 字节，`Content-Type: image/jpeg`

运行日志只读拉取，不提供远程清空；清理留存日志只能在手机设置页操作。

日志按任务与步骤原样留存；密码框、支付页与高风险拦截步的截图同样保留，不做打码。请把日志视为敏感数据。

## 健康检查

`GET /v1/health` → `{"ok":true,"service":"aiou-open-api","version":"v1","busy":false}`。`busy=true` 表示已有任务或原子操作占用执行槽。

## 任务级 vs 原子级决策指南

- 需要模型自主看屏、多步决策、跨应用操作、需要小账本或步骤留痕：用 **任务级** `POST /v1/tasks`，轮询状态，`ask_user` 时回复，必要时急停。客户端不要自己拆成大量原子动作。
- 已知精确坐标或已从 `/v1/observation` 拿到 `@编号`，只做 1～3 步确定性操作：用 **原子级**。每步后重新观测，不要复用旧坐标。
- 任务运行期间不要并发提交原子操作；先急停或等待任务终态。
- 输密码、支付、删除等高风险动作：风险拦截开启时会被拒绝或停手；需要由手机持有人关闭风险拦截并在任务/动作说明中记录授权来源。
- 遇到 `401`：检查 Token 是否被重置；`403`：风险拦截或密码框受限，不要绕行重试，先让持有人确认；`404`：路径不存在；`405`：方法不被该路径接受；`409`：退避并查询状态；`400`：按 `detail` 修正坐标、目标或文本；`413`：缩小请求体；`429`：降低频率。

## curl 示例

```bash
BASE="http://192.168.1.20:8765"
TOKEN="${OMNI_BOT_API_TOKEN:?请从手机设置页复制 Token 到环境变量}"

curl -s -H "Authorization: Bearer $TOKEN" "$BASE/v1/health"
curl -s -H "Authorization: Bearer $TOKEN" "$BASE/v1/observation?include_screenshot=true"

TASK=$(curl -s -X POST -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"goal":"打开测试 App 并提交表单"}' "$BASE/v1/tasks" | jq -r .task_id)
curl -s -H "Authorization: Bearer $TOKEN" "$BASE/v1/tasks/$TASK"

curl -s -X POST -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"x":500,"y":900}' "$BASE/v1/actions/tap"
```

Token 只能来自手机设置页或调用方自己的密钥管理系统，禁止写入本 Skill、示例仓库或日志。
