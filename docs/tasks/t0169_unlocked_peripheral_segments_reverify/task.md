# Task spec

## 背景

- 来源：t0157 无人值守偏差登记（用户于 2026-12-11 确认无法解锁手机、按偏差登记继续）
- 内容：手机解锁（指纹/PIN）且 ESP32 板脱离 Mac USB 独立供电并与手机配对 HID 就绪后补验：(1) standalone 覆盖安装后截图 200 落盘；(2) `/v1/actions/tap_element` 按当屏 `@编号` 与按钮文本两种定位在 `com.aiou.testapp` 物理点击成功并留靶场状态变化、换页重放旧签名返回 `409 STALE_TARGET`（外设链路前置承接 t0164）；(3) Mac TTS 代发后 `/v1/voice/listen` 转录与 `/v1/voice/transcript` 回读一致；(4) 自有 `FLAG_SECURE` 页截图仅返回类型化 `403` JSON（需 testapp 增加安全页或复用系统安全页）。t0157 已证：停服恢复全链、锁屏截图 403、静默语音超时与释放、备份往返保留。
