---
name: omni-bot-api
description: 通过欧宝端侧电脑控制 API 驱动一台 Android 手机：局域网零鉴权、mDNS 自动发现、任务级异步下发与追问/急停、原子级屏幕观测与 ESP32 硬件点击输入、设备改名编组、风险开关与运行日志管理。适用于电脑或局域网内的其他 Agent 批量挂载 10～20 台手机执行任务。
disable-model-invocation: true
---

# 欧宝开放 API（omni-bot-api）

欧宝在手机端提供受控 HTTP API。所有触控仍由同一台手机经 ESP32-S3 外设硬件执行，不使用无障碍手势。电脑控制默认关闭，必须由手机持有人显式开启；关闭即不监听任何端口。

## 前置条件

1. 手机安装欧宝、启用无障碍服务并完成外设配对（免口令：空口令在 SMP 加密主人链路上同样可用）。
2. 打开「欧宝 → 设置 → 模型与执行 → 电脑控制」，开启「电脑控制」。
3. 调用方与手机处于同一局域网、VPN 或用户自备的穿透网络。本项目不内置公网穿透。
4. 视需要关闭「风险拦截」。关闭必须由手机持有人二次确认；关闭后密码、支付、删除、来电与受保护界面不再由软件停手，但设备锁定禁触控与硬急停仍是安全底线。

局域网内零鉴权：开启电脑控制后，同一网段的任何主机都能调用这些接口。请只在受控网络内开启，用完即关。

`bridge` 变体（轻量电脑控制端）：首屏直接提供设备身份、三项就绪与电脑控制开关。`GET /v1/health` 返回 `"edition": "bridge"`；`/v1/tasks*`、`/v1/vlm-profiles*`、`/v1/voice/listen`、`/v1/voice/transcript`、`/v1/wake-words*` 返回 HTTP `501` 与 `error_code=UNSUPPORTED_IN_BRIDGE`，观测、原子动作、外设、`/v1/speech`、设置与运行日志接口照常可用。调用方应先读 `edition` 再选择任务级或原子级工作流。

## 鉴权与传输

- 基地址：`http://<手机地址>:<端口>`，所有接口位于 `/v1`。
- 无需 Authorization 头：无头或任意 `Authorization` 头都放行，不返回 `401`。
- 同一来源超过每分钟 120 次：`429`（`POST /v1/tasks/stop` 与 `POST /v1/tasks/{id}/stop` 急停豁免限流，永远可达）；请求体超过 64 KiB：`413`。
- 请求与响应均为 UTF-8 JSON，`Content-Type: application/json`。截图下载为 `image/jpeg`。
- 服务随欧宝无障碍前台保活服务启停；关闭开关立即停止监听并注销 mDNS 广播。服务端每个请求写一行审计日志（方法、路径、状态、来源、体积、耗时），设置变更额外记录字段与旧值→新值，均不含请求体正文。

## 局域网发现（mDNS）

电脑控制开启期间，手机以 `NsdManager` 注册 `_aiou._tcp` 服务：

- 实例名等于设备名称（如 `#01号机`）；
- TXT 记录：`device_id`、`device_name`、`device_group`、`port`、`edition`、`link`（`usb_cdc`/`ble_gatt`/`none`）、`peripheral`（已连/已绑板广播名或 MAC，未绑为 `none`）；
- 改名（`PATCH /v1/device`）、链路切换或关闭电脑控制都会刷新或注销广播。

Mac 侧可用 `dns-sd -B _aiou._tcp` 或任意 mDNS 客户端枚举。组播受网段边界限制，跨子网时用 `/24` 内并发 `GET /v1/health` 兜底探活。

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
|GET|`/v1/peripheral`|—|外设连接、HID 就绪、模式、`transport`、唤醒词、配对窗、固件/OTA 状态|
|POST|`/v1/peripheral/connect`|`{"token":"<HID Token>"}` 可省略（免口令）|连接外设|
|POST|`/v1/peripheral/disconnect`|—|断开外设|
|POST|`/v1/peripheral/unpair`|—|解除外设绑定|
|POST|`/v1/peripheral/firmware-upgrade`|`{"token":"<HID Token>"}` 可省略（免口令）|校验 APK 内置配套固件并一键蓝牙无线升级（202 已开始）|
|GET|`/v1/wake-words`|—|板载唤醒词与当前词|
|POST|`/v1/wake-words/select`|`{"word_id":"…"}`|切换板载唤醒词|
|POST|`/v1/speech`|`{"text":"…"}`|本机离线中文 TTS 播报|
|POST|`/v1/voice/listen`|—|触发外设免唤醒收音（追问态保留上下文）|
|GET|`/v1/history`|—|任务历史与小账本|
|DELETE|`/v1/history`|—|清空任务历史，保留密钥与外设配置|
|GET|`/v1/device`|—|读取 `device_id`、`device_name`、`device_group`、`edition` 与外设链路|
|PATCH|`/v1/device`|`{"device_name":"…","device_group":"…"}`|远程改名与编组；名称非空且不超过 32 字符，立即落盘并刷新 mDNS 广播|
|GET|`/v1/settings`|—|查询设置（含 `risk_guard_enabled`、`computer_control_enabled`、`device_name`）|
|PATCH/POST|`/v1/settings`|见下|修改安全设置字段|
|GET|`/v1/vlm-profiles`|—|多视觉大模型列表与激活 ID；密钥只回 `api_key_configured` 布尔值|
|POST|`/v1/vlm-profiles`|`id` 可选；`display_name`、`template`、`base_url`、`api_key`、`model`|新增或更新模型配置，不强制探测；回执不回显密钥|
|POST|`/v1/vlm-profiles/{id}/activate`|—|切换激活模型|
|POST|`/v1/vlm-profiles/{id}/probe`|—|执行多模态真值探测，返回 `passed`/`status`/`message`|
|DELETE|`/v1/vlm-profiles/{id}`|—|删除模型配置；删除激活项自动回退首个|

`PATCH /v1/settings` 可修改：`scope_mode`（`DAILY|DEV_TEST`）、`announce_steps`、`execution_limit_mode`（`STEPS|TIME|BOTH`）、`max_steps`、`max_duration_sec`、`stuck_threshold`、`capture_short_side`、`max_history`、`history_max_age_days`、`runtime_log_quota_mb`、`risk_guard_enabled`（布尔）。电脑控制开关与端口只能由手机持有人在本机设置页修改；`risk_guard_enabled` 双端可写，每次变更都写审计日志（来源、旧值→新值）。非布尔输入返回 `400` 且原值不变。

## 运行日志与步骤截图（只读）

- `GET /v1/runtime-logs` → `{"used_bytes","quota_bytes","tasks":[{task_id,goal,status,model,started_at_ms,ended_at_ms,step_count,bytes}]}`
- `GET /v1/runtime-logs/{task_id}` → `{"task":{…},"steps_jsonl":"…","screenshot_steps":[1,2,3]}`
- `GET /v1/runtime-logs/{task_id}/screenshots/{step}` → JPEG 字节，`Content-Type: image/jpeg`

运行日志只读拉取，不提供远程清空；清理留存日志只能在手机设置页操作。

日志按任务与步骤原样留存；密码框、支付页与高风险拦截步的截图同样保留，不做打码。请把日志视为敏感数据。

## 健康检查

`GET /v1/health` → `{"ok":true,"service":"aiou-open-api","version":"v1","busy":false,"device_id":"…","device_name":"#01号机","device_group":"A","edition":"standalone","peripheral_link":"usb_cdc","peripheral_connected":true,"peripheral_summary":"…"}`。`busy=true` 表示已有任务或原子操作占用执行槽。发现多台手机后先用本端点核对 `device_id` 再批量派发。

## 任务级 vs 原子级决策指南

- 需要模型自主看屏、多步决策、跨应用操作、需要小账本或步骤留痕：用 **任务级** `POST /v1/tasks`，轮询状态，`ask_user` 时回复，必要时急停。客户端不要自己拆成大量原子动作。
- 已知精确坐标或已从 `/v1/observation` 拿到 `@编号`，只做 1～3 步确定性操作：用 **原子级**。每步后重新观测，不要复用旧坐标。
- 任务运行期间不要并发提交原子操作；先急停或等待任务终态。
- 输密码、支付、删除等高风险动作：风险拦截开启时会被拒绝或停手；需要由手机持有人关闭风险拦截并在任务/动作说明中记录授权来源。
- `403`：风险拦截或密码框受限，也不要绕行重试，先让持有人确认或按授权关闭风险拦截；`404`：路径不存在；`405`：方法不被该路径接受；`409`：退避并查询状态；`400`：按 `detail` 修正坐标、目标或文本；`413`：缩小请求体；`429`：降低频率。

## curl 示例

```bash
BASE="http://192.168.1.20:8765"

curl -s "$BASE/v1/health"
curl -s "$BASE/v1/observation?include_screenshot=true"
curl -s -X PATCH -H "Content-Type: application/json" -d '{"device_name":"#01号机","device_group":"A"}' "$BASE/v1/device"

TASK=$(curl -s -X POST -H "Content-Type: application/json" \
  -d '{"goal":"打开测试 App 并提交表单"}' "$BASE/v1/tasks" | jq -r .task_id)
curl -s "$BASE/v1/tasks/$TASK"

curl -s -X POST -H "Content-Type: application/json" -d '{"x":500,"y":900}' "$BASE/v1/actions/tap"
```

零鉴权不等于零风险：只在受控局域网内开启电脑控制，用完即关；审计日志在手机 `filesDir/api_audit/audit.jsonl`。
