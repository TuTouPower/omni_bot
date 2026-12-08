# 项目交接记录（最新）

本文件只维护当前有效上下文，历史由 Git 保存。

## 2026-12-09T03:15:00+08:00 agent → 接手人 / 接手 agent

- 当前焦点：t0118（BLE HOGP 自动重连与 HID 假就绪修复）与 t0119（App 内置离线 Paraformer 替换云端 ASR）均已完成代码、真机验证、独立双审、`finish` 与 `run-close`；两个分支尚未合入 `main`，后续合并与任务安排由用户决定。
- branch：`main`
- head_commit：`4e861d847e633a3ee2337dd04d7bc69d28895ae4`
- 已完成：
    - **`t0118`（分支 `t0118_ble_hogp_reconnect_and_hid_readiness_split`，实现 commit `52b1f05a0650be51c9dfa469e2b38926a6e10817`）**：固件广播 `0x1812` 并即时推送 `usb`/`ble` 状态；Android 拆分控制连接与 HID 就绪、统一异常态 UI/任务门禁、错峰建链与有界 ACL 释放自愈、`BLE_ABS` 探测缓存迁移。魅族 20 + 独立供电 ESP32-S3 上 3 轮蓝牙开关 `HOGP=2`、关闭/重开系统「输入设备」告警与恢复、打开/点击/滑动任务通过；code/test 双审 PASS。旁支新增 `t0129` 接线补测草稿（在该分支内）。
    - **`t0119`（分支 `t0119_embedded_offline_paraformer_asr`，基于 t0118，实现 commit `223c1af5da8d599e9faf7e9519770cab398bb027`）**：内置 `sherpa-onnx v2.0.3` arm64-v8a JNI 与 `Paraformer-zh-small` int8 模型，`OfflineAsrEngine` 直接消费 16kHz PCM，支持 `FLAG_START` 预热、空闲 60 秒释放、硬急停取消与再次加载；彻底删除云端 `AsrClient`/`WavEncoder`/ASR 配置、设置项、体检字段与旧测试；新增 `scripts/fetch_asr_models.py` 与 APK 资产/JNI 打包门禁。最终 124 MB APK 在断移动数据的魅族 20 上经外设麦克风说「打开设置」离线识别并完成任务，日志确认 `offline paraformer model loaded` 与 60 秒 `released after idle`；用户明确豁免取消口令/中英混合/释放后重载的剩余真机子项。code/test 双审 PASS。
    - **既有基线**：开发期 ESP32 固件仍以 `esp32:esp32@4.0.0` 离线构建，Mac 编排 `scripts/agent_runtime.py` 仅作研发回归；魅族 20 与 ESP32-S3-N16R8 已实测 HID 与语音基线。
    - **旁支草稿**：`t0126`（内置固件一键蓝牙升级）、`t0127`（带/不带麦克风双外设）已登记在 `main`；`t0128`（移除电脑画面共享调试入口、保留硬急停）在 `main`；`t0129` 在 t0118 分支；`t0130`（VLM provider 预设：OpenCode Go / DeepSeek 官方 / 自定义 OpenAI）在 t0119 分支。
- 未完成：
    - `t0118` 与 `t0119` 分支均未合入 `main`，合并需用户明确授权后按 `task.py integrate` 执行。
    - 应用 VLM 配置当前仍指向 t0118 验证期间的本机代理 `http://192.168.31.76:17864/v1`（密钥为占位 `proxy`），原 `7864` 网关密钥已被覆盖；代理停止后模型任务不可用。正式方案见 `t0130`，需用户重新提供/填写真实 key。
    - `t0125`（todo）及 `t0120`–`t0124`、`t0126`–`t0130` 草稿均未执行。
    - 后续若接入新的未烧录控制板，须先用 `scripts/firmware_flash.py backup` 与 `verify-backup` 校验，再刷入合一固件。
- 陷阱：
    - 严禁运行 `adb uninstall com.aiou.agent`（手机 `no_backup/agent_state.enc` 存有真实加密密钥与历史）；真机安装包须用 `/Users/karson/kar/code/omni_bot/.gradle/android_home/debug.keystore` 签名后 `adb install -r`。
    - 内置离线模型与 JNI 二进制不入 Git；构建前运行 `python3 scripts/fetch_asr_models.py`（缓存 `local/sherpa`，产物在 `src/app/src/main/assets/asr/` 与 `src/app/src/main/jniLibs/arm64-v8a/`）。未拉取模型时 JVM 单测可通过，`assembleDebug` 会显式报缺包。
    - 魅族 20 手动关闭系统蓝牙「输入设备」后，ESP32 私有控制 GATT 可能卡在未连接；板子断电重上电可恢复。无线 ADB 与手机 Wi-Fi 绑定，断网测试需用 USB ADB。
    - 主页「无障碍看屏未开启」在部分 Flyme 重绑时序下仍可能显示，为与本轮任务无关的既有展示问题；不影响外设 HID 与离线语音链路。
    - 严格遵守 `AGENTS.md` 新增「真机操作与用户设置边界」：禁止擅自修改默认输入法/键盘布局/中英模式；ADB 文本注入按词输入 + `KEYCODE_SPACE` 提交并回读。
- 下一步：用户决定是否合入 t0118/t0119；随后按优先级推进 `t0130`（provider 预设与原 VLM 配置恢复）、`t0128`、`t0125` 等。完成 t0119 后本会话停止，不再自主执行后续任务。
