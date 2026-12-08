# Task spec

## 背景

- 现象：真机唤醒词/麦克风触发收音后若转写失败，界面与播报仅显示笼统的 `"语音识别失败（HTTP_ERROR）"`，`adb logcat` 中也无具体 HTTP 状态码或非敏感原因记录。
- 影响：覆盖 `AsrClient.transcribe` 与 `VoiceDialogCoordinator.handleCapturedSpeech` 两条链路（已扫无同类隐藏点）：一旦远端返回 `401`/`403`/`404`/`429` 或拦截 HTML 页，真机排障无法分清是无 VPN 被拦截、密钥失效、模型名错误还是路径问题。
- 根因：`AsrClient.transcribe` 遇到非 2xx 时仅保留裸状态码未提取非敏感服务端错误消息，且与 `JSONException` 路径均未写入 `Log.w`；`VoiceDialogCoordinator.handleCapturedSpeech` 拼接状态文案 `"语音识别失败（${asr.error}）"` 时直接丢弃 `asr.detail` 且未记日志。
- 测试缺口：`AsrClientTest` 未覆盖非 2xx 带 JSON `error.message` 时的摘要提取与日志脱敏安全；`VoiceDialogCoordinatorTest` 未验证失败状态输出包含 `asr.detail`（如 `HTTP_ERROR: 403`）。
- 线索：魅族 20 实测 `16:01:09.267` 触发 `语音识别失败（HTTP_ERROR）`，`logcat` 无可用 HTTP 状态码记录
