# t0145 真机验证记录（2026-12-10，魅族 20 / 192.168.31.78:38643）

执行机：同一局域网 Mac（来源 192.168.31.76）。App：`:app:assembleDebug` 安装（`install -r`，未卸载）。

## 1. 零鉴权 HTTP + 开关监听边界（AC-0001）

- 设置页开启「电脑控制」后：
    - `curl http://192.168.31.78:8765/v1/health`（无 `Authorization`）→ `200`
        `{"ok":true,"service":"aiou-open-api","version":"v1","busy":false,"device_id":"1b538e483da5da4a3cbdc1b23c1b96e3","device_name":"MEIZU20-96E3","device_group":"","edition":"standalone","peripheral_link":"none","peripheral_connected":false,"peripheral_summary":"外设未连接"}`
- 设置页关闭「电脑控制」后：
    - `nc -z 192.168.31.78 8765` → 退出码 1（拒绝连接）
    - `curl` → `(7) Failed to connect ... port 8765`
- 再次开启：`nc -z` 成功，health 恢复 `200`。

## 2. mDNS 发现（AC-0002 / AC-0006）

手工 Python mDNS 探针（`.scratch/mdns_probe.py`，查询 `_aiou._tcp.local`）：

```
instance=MEIZU20-96E3._aiou._tcp.local
  port=8765 host=Android_TZLD4JF9.local
  txt.device_group=
  txt.device_id=1b538e483da5da4a3cbdc1b23c1b96e3
  txt.device_name=MEIZU20-96E3
  txt.edition=standalone
  txt.link=none
  txt.peripheral=none
  txt.port=8765
```

关闭电脑控制期间探针返回 `NO_SERVICE`（未注销/未注册时不可见）。

## 3. PATCH /v1/device 改名与广播刷新（AC-0002 / AC-0006）

```
PATCH /v1/device {"device_name":"#01号机","device_group":"A组"}
→ {"ok":true,"device":{"device_id":"1b538e...","device_name":"#01号机","device_group":"A组","edition":"standalone","peripheral_link":"none"}}
GET /v1/health → device_name=#01号机 device_group=A组
mDNS 探针 → instance=#01号机._aiou._tcp.local，txt.device_group=A组
```

旧实例因 mDNS 缓存 TTL 在切换瞬间仍可见，新实例已即时生效。

## 4. 风险开关读写与审计（AC-0003）

```
GET  /v1/settings → risk_guard_enabled=true
PATCH {"risk_guard_enabled":false} → false
PATCH {"risk_guard_enabled":true}  → true
PATCH {"risk_guard_enabled":"no"}  → 400（原值不变）
```

审计 `filesDir/api_audit/audit.jsonl`（`adb shell run-as com.aiou.agent tail`）：

```
{"remote":"api:192.168.31.76","method":"PATCH","path":"/v1/settings","status":200,
 "extra":{"change":"risk_guard_enabled","old":"true","new":"false","source":"api:192.168.31.76"}}
{"remote":"api:192.168.31.76","method":"PATCH","path":"/v1/settings","status":200,
 "extra":{"change":"risk_guard_enabled","old":"false","new":"true","source":"api:192.168.31.76"}}
```

## 5. 急停豁免入站限流（AC-0004 第 3 条真机佐证）

连续 130 次 `GET /v1/health` 后：

```
last_health_status 429
stop_status 200 {"stopped":true,"elapsed_ms":0}
post_stop_health 429
```

## 6. 未完成项（不臆造）

- 扫码/尾号选板免口令绑定：控制板插在同一台 Mac 的 `/dev/cu.usbmodem84C7BB5B12482`，USB 挂载期间 BLE 广播被固件抑制；同时无法把板面二维码摆到手机相机前。AC-0006 的「扫码（或列表选尾号）免口令连上预刷板」环节**未在真机完成**，仅有 JVM 单测覆盖解析、RSSI 排序与 `createBond()` 接线。
- 外设链路 TXT 的 `usb_cdc`/`ble_gatt` 取值：真机此次 `peripheral_link=none`（未连板），三态映射由 JVM 单测覆盖。

## 7. Round-1 修复后复验（2026-12-10 07:24-07:28，同机重装 `install -r`）

- 零鉴权 + 任意头：`GET /v1/health` 无头 `200`，`Authorization: Bearer garbage` 仍 `200`。
- `POST /v1/device` → `405`（路由表与 SKILL 只声明 PATCH，死分支已删）。
- 改名 + mDNS 刷新：`PATCH /v1/device {"device_name":"#01号机","device_group":"A组"}` → `200`；探针即时出现 `instance=#01号机._aiou._tcp.local`、`txt.device_group=A组`。复验结束已 PATCH 回原名 `MEIZU20-96E3` / 分组空串，探针重新出现新实例。
- 关闭监听 → 注销：设置页关闭「电脑控制」后 `nc -z 192.168.31.78 8765` 退出码 `1`，`_aiou._tcp` 探针无结果；重新开启后端口恢复监听、`_aiou._tcp` 重新出现（实例名 `#01号机`）。`logcat -s AiOuLanDiscovery` 记录成对的 `已注册/已注销`（打开设置面板时 `uiautomator dump` 会短暂接管 UiAutomation 触发服务重绑，属取证工具副作用）。
- 风险开关：`GET true` → `PATCH false` → `GET false` → `PATCH true` → `GET true`，非布尔 `"no"` → `400`；审计含 `{"change":"risk_guard_enabled","old":"false","new":"true","source":"api:192.168.31.76"}`。
- 429 急停豁免（修复后语义）：130 次 health 后 `health=429`；`POST /v1/tasks/stop` → `200`；`GET /v1/tasks/api-1/stop` → `429`；`POST /v1/tasks/-bad/stop` → `429`（非 POST 与非法任务 id 不再豁免，审计可查）。
- 电脑控制就绪文案：设置面板显示「监听中 · … mDNS 广播 \_aiou.\_tcp」，mDNS 注册失败时改为「mDNS 广播异常（原因）」。

## 8. Round-2 修复后复验（2026-12-10 07:54-07:58，同机重装 `install -r`）

- 零鉴权：`GET /v1/health` 无头 / `Authorization: Bearer garbage` / `Authorization: ""` 均 `200`。
- 改名 + mDNS 刷新：`PATCH /v1/device {"device_name":"#01号机","device_group":"A组"}` → `200`；health 回读一致，探针即时出现 `instance=#01号机._aiou._tcp.local` 与 `txt.device_group=A组`；约 6 秒后旧实例消失。
- 风险开关：`GET true` → `PATCH false` → `GET false` → `PATCH "no"` → `400`（回读仍 false）→ `PATCH true` → `GET true`；`audit.jsonl` 两条变更行分别含 `{"change":"risk_guard_enabled","old":"true","new":"false","source":"api:192.168.31.76"}` 与 `old false → new true`。
- mDNS 开关往返：设置面板关闭「电脑控制」→ `nc -z 192.168.31.78 8765` 退出码 `1`、探针 `NO_SERVICE`；重新开启 → 端口恢复监听、探针重新出现 `_aiou._tcp`。
- 429 急停豁免：140 次 `GET /v1/health` 后 `health=429`；`POST /v1/tasks/stop` → `200 {"stopped":true,...}`；`GET /v1/tasks/api-1/stop` → `429`；`POST /v1/tasks/-bad/stop` → `429`；`POST /v1/tasks/unknown-id-123/stop` → `404`（合法 id 放行到 lane 内 404）。
- 电脑控制就绪文案：面板显示 `电脑控制就绪判定：待处理 · 外设未连接`（f0008 的负例分支在真机可见，前缀之外文案与单测一致）。
- OTA 口令前置（f0012）：OTA 面板 `当前固件：未连接外设`，`btnOneClickOta` `enabled=false`，禁用原因只有「外设未连接」，页面不再有口令提示；安装包全部 `classes*.dex` 内「请先填写外设鉴权口令」出现次数为 `0`（`strings | grep -c`）。空口令端到端升级无法在真机点进（本机无已绑定/已连接板，板插在 Mac 上 BLE 广播被抑制），由 JVM 用例 `one click upgrade proceeds without hid token in passwordless session` 证明。
- 复验后已 `PATCH /v1/device` 还原设备名 `MEIZU20-96E3` / 分组空串，电脑控制保持原开启状态；未改动蓝牙、输入法与账号设置。

## 9. Round-3 修复后复验（2026-12-10 08:22-08:24，同机重装 `install -r`）

- 零鉴权：`GET /v1/health` 无头 `200`，加 `Authorization: Bearer garbage` 仍 `200`。
- 连续两次单字段 PATCH（f0016 场景）：`{"device_name":"#01号机"}` → `200`，随后 `{"device_group":"A组"}` → `200`；`/v1/health` 回读 `device_name=#01号机` 且 `device_group=A组` 同时保留（旧实现下第二次请求会把名称写回旧值）。
- 锁内校验：`{"device_name":"   "}` → `400 {"error":"device_name 不能为空"}`；`{"device_group":"<40 个字符>"}` → `400 {"error":"device_group 不得超过 32 个字符"}`；拒绝后 health 回读仍为 `#01号机` / `A组`。
- mDNS 刷新：探针即时返回 `instance=#01号机._aiou._tcp.local`、`txt.device_name=#01号机`、`txt.device_group=A组`、`port=8765`。
- 还原：`PATCH /v1/device {"device_name":"MEIZU20-96E3","device_group":""}` → `200`，health 与探针新实例恢复 `MEIZU20-96E3` / 空分组（旧实例仅剩缓存 TTL 项）。未改动蓝牙、输入法、账号与用户设置。
- 并发回滚本身由 JVM 用例证明（真机难以稳定制造提交窗口交错）：`OpenApiServerTest.device patch writes only supplied fields and cannot roll back a concurrent group write`（变异验证：缺省字段改回锁外旧快照即变红）、`LocalAgentStoreTest.concurrent device field updates cannot roll each other back`。

## 10. Round-4 修复后复验（2026-12-10 08:39-08:41，同机重装 `install -r`）

- 缺陷复现（旧包，Round 3 构建）：`PATCH /v1/device {"device_name":null}` → `200`，响应与 `/v1/health` 的 `device_name` 变成字符串 `"null"`（`optString` 把 JSON null 转成 `"null"` 落盘）。随后立即 `PATCH {"device_name":"MEIZU20-96E3"}` 还原。
- 新包类型门（f0017）：`{"device_name":null}`、`{"device_name":{"a":1}}`、`{"device_name":1}`、`{"device_name":true}` → `400 {"ok":false,"error":"device_name 必须是字符串"}`；`{"device_group":null}` → `400 {"error":"device_group 必须是字符串"}`。全部拒绝后 health 回读仍为 `MEIZU20-96E3` / 空串。
- 有效 PATCH 未回归：`{"device_name":"#01号机"}` → `200`，`{"device_group":"A组"}` → `200`；health 回读 `#01号机` + `A组`。`dns-sd` 探针即时 `instance=#01号机`、TXT `device_name=#01号机 device_group=A组 port=8765`。
- 还原：`PATCH {"device_name":"MEIZU20-96E3","device_group":""}` → `200`，health 与探针新实例恢复 `MEIZU20-96E3` / 空分组。未改动蓝牙、输入法、账号与用户设置。

## 11. Round-5 修复后复验（2026-12-10 09:05-09:07，同机重装 `install -r`）

- 基线：`GET /v1/settings` 的 `history_max_age_days` = `30`。
- 未登记旧键：`PATCH /v1/settings {"max_history_age_days":5}` → `200`，但响应与随后 `GET` 的 `history_max_age_days` 仍为 `30`（修复后该键不再生效）。
- 文档键：`PATCH /v1/settings {"history_max_age_days":7}` → `200`，响应 `settings.history_max_age_days` = `7`，`GET` 回读 `7`（旧包该请求返回 200 但值不变）。
- 还原：`PATCH {"history_max_age_days":30}` → `200`，`GET /v1/settings` 全量回读与基线逐键一致（`scope_mode=DAILY`、`max_steps=256`、`stuck_threshold=3`、`max_history=50`、`runtime_log_quota_mb=100`、`computer_control_enabled=true`、`api_port=8765`、`device_id=1b538e483da5da4a3cbdc1b23c1b96e3`、`device_name=MEIZU20-96E3`、`device_group=""`、`risk_guard_enabled=true`）。
- 未改动蓝牙、输入法、账号与用户设置。
