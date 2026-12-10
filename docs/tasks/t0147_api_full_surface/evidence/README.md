# t0147 真机抽验证据（魅族 20，bridge 变体）

- 设备：`192.168.31.78:38643`，机型 `meizu MEIZU 20`，Android 16。
- APK：`src/app/build/outputs/apk/bridge/debug/app-bridge-debug.apk`（variant `bridge`，`edition=bridge`）。
- 环境限制：ESP32-S3 开发板当时接在 Mac 串口，未与手机建立控制链路；`GET /v1/health` 显示 `peripheral_connected=false`，因此 `tap_element` 只验证到「解析成功 → 外设未连接」类型化 400，未完成真实物理点击。`POST /v1/voice/listen` / `GET /v1/voice/transcript` 只验证 bridge 的 `501`，standalone 转录未在真机验证（JVM 单测覆盖）。
- 所有改动过的设置已还原：`pointer_policy=auto`、`theme_mode=system`、`api_port=8765`、`api_enabled=true`；剪贴板已写回原内容；真机记忆键、任务历史与运行日志已清理。

|文件|内容|
|---|---|
|`screenshot_headers.txt` + `screen.jpg`|`GET /v1/screenshot?max_short_side=720&quality=78` → `200 image/jpeg`，`file` 识别为 720×1600 JPEG，`sips` 解码成功|
|`device.json`|`GET /v1/device`：机型 `meizu MEIZU 20`、Android 16、1080×2400、电量 100、充电中、`edition=bridge`|
|`apps.json`|`GET /v1/apps?query=设置` 返回 `com.android.settings`|
|`readiness.json`|`GET /v1/readiness`：`vlm_applicable=false`，VLM 条目标记不适用；桥变体无外设/语音导致其余异常|
|`audit.json` / `audit_after_clipboard.json`|`GET /v1/audit?limit=` 返回方法/路径/状态/来源/体积/耗时；剪贴板正文未出现在审计中，仅含 `action=clipboard_write`|
|`clipboard_write.json` / `clipboard_after.json`|剪贴板写后回读一致（测试文本，已写回原内容；原内容文件因隐私未入库）|
|`port_change.json` + `health_new_port.json`|`PATCH /v1/settings {"api_port":8877}` → 200 后新端口 `/v1/health` 可达；随后经 8877 改回 8765 并验证 8765 恢复|
|`backup_import.json` / `backup_import_wrong.json`|口令加密备份导出后删除记忆键再导入完整恢复；错误口令 `400 BACKUP_REJECTED` 且现状保持不变（备份正文含设备配置，未入库）|
|`tap_element_ref.json`|`POST /v1/actions/tap_element {"target":"@1"}` 解析 `matched_by=ref`，随后被自身界面风险门禁 403 `RISK_BLOCKED`|
|`tap_element_text.json`|文本目标未唯一前缀命中时返回 `400 TARGET_NOT_FOUND` 与候选 `@编号`|
|`tap_element_stale.json`|旧内容签名下 `@编号` 返回 `409 STALE_TARGET`|

未验证：真实外设点击/滑动、锁屏与 `FLAG_SECURE` 的 `403` 真机分支、standalone 语音转录真机链路、`api_enabled=false` 自锁停服（JVM 覆盖，真机不做以免失联）。
