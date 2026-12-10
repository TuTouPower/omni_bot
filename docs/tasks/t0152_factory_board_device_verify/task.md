# Task spec

## 背景

- 来源：t0144（无麦通用 4MB 双槽固件、唯一 BLE 广播名、免口令与多板射频错峰）实施时环境无 ESP32-S3 真板（无 `/dev/cu.*` 串口），AC-0004 以离线编译与宿主单测替代并在 t0144 progress 中明确标注真板待验；本草稿承接该真板验证。
- 内容：在 ESP32-S3 4MB 真板上按 `docs/guides/factory_board.md` 全盘备份校验后刷入无麦通用 4MB 镜像（`src/firmware/build.sh --generic-4m` 产物），验证正常启动自检 `valid`、BLE 广播名为 `AI Fei-<6 位尾缀>` 且与板面 QR 的完整蓝牙 MAC 后 6 位一致、手机扫描可见唯一名、空口令构建下加密主人链路裸 `hello` 握手可用、BLE OTA `ota_info` 正常返回，并留存烧录校验日志与扫描证据后正式立项收尾。
