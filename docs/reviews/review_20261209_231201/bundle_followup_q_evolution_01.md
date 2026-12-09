# bundle_followup_q_evolution_01

## Summary

机制部分已确认、共享范围与分发形态需用户裁定：HID_TOKEN 无 NVS 存储、无运行时轮换/双口令/epoch，唯一期望值编译期烘焙后经 hello 校验；核心耦合 3 处为设备镜像、APK 内置资产、手机加密配置，计构建源头 secrets.h 为必改第 4 点，启用 host Wi-Fi 调试客户端时 local.properties/env 为条件第 5 点，unpair 仅清 ble_hid NVS owner 与 bonds 不换口令。仓内单值结构同时兼容逐板重编的单对唯一值与同 secrets.h/同 firmware.bin 的批次或全局共享值，且无 per-device provisioning、release 渠道或接收方记录，debug 侧载迹象与 MIT/GitHub 均不构成裁定。缺口 A 分发接收方决定 f_appbuild_05、f_hoste2e_09、f_firmware_03、f_global_evolution_02；缺口 B 共享范围决定 f_hoste2e_09、f_global_evolution_02、f_firmware_01 暴露面；缺口 C 单设备撤销粒度与 Wi-Fi debug 出机面决定 f_global_evolution_02、f_firmware_01、f_firmware_03。用户明示前保留现有评级并按秘密件管理 APK 内置镜像，不以假设侧载降级。

## Findings

No findings.

## evidence

```json
[
  "构建源头（必改第 4 点）：src/firmware/hid_bridge/hid_bridge.ino:41-49 经 __has_include 包含同目录 secrets.h，宏缺失时默认空串；secrets.example.h:5 为占位 GENERATE_A_RANDOM_TOKEN；.gitignore:17 忽略 secrets.h 且 git ls-files 无跟踪记录；README.md:19 明示在被 ignore 的 secrets.h 设置用户自供 HID_TOKEN 并在手机使用相同值，无口令构建时hello 鉴权不可用、须构建时供应",
  "设备运行时期望（核心耦合第 1 处）：hid_bridge.ino:601 Wi-Fi 通道以 hello 加编译期 HID_TOKEN 为期望行、:784 将同一宏传入 gatt.begin；control_session.h:31-32,45 将其存为会话 token_ 并做相等比较，空口令在 GATT 侧 fail-closed，而 Wi-Fi 侧宏为空时期望行退化为 hello 空格；gatt_control.h:45-47 另要求 ownerLink 非零，口令本身不是 BLE 单因子",
  "NVS 为 0 处：ble_hid.h:26,29,69 的 ble_hid 命名空间仅存 phone owner 地址；ota_service.h:37,216-218 的 ota 命名空间仅存 pending_slot/pending_sha；voice 命名空间仅存唤醒选择；固件内 HID_TOKEN 命中仅 ino 宏定义/两处使用与示例文件，无 Preferences get/put 口令键",
  "无运行时轮换路径：protocol.h:32-62 Kind 枚举无 token 设置/轮换/epoch 命令；control_session.h:31-32,115 仅构造时接收单个不可变 token_、无 setter 或 next 值；hid_bridge.ino:526-527,764-768 的 unpair 只调 bleHid.unpair()，ble_hid.h:265-305 中 clearStoredOwner 仅 clear ble_hid 命名空间并删 bonds，不改变编译期口令，口令泄露或设备转手无法靠 unpair 吊销旧值",
  "手机端（核心耦合第 3 处，单值）：agent_config.kt:25 仅单个 hidToken String 而非每设备列表；agent_state.kt:26,83 编解码 hid_token；local_agent_store.kt:71,92-96 经 legacy hid_token 迁移后以加密快照 persist 并回读校验；secret_store.kt:97 快照落 noBackupFilesDir/agent_state.enc，:30-31,95-110 为 AndroidKeystore AES-GCM；导出加密备份时同一 state.encode 亦含该字段；ble_hid_client.kt:88-94 发送 hello $token；AgentSettingsActivity.kt:514-516 仅单一输入框非空时覆盖该值",
  "APK 资产（核心耦合第 2 处）：scripts/sync_firmware_asset.py:54-82 从单个本地 secrets.h 读值，拒绝空/已知占位/YOUR_ 前缀/小于 16 字符，并以 ensure_token_baked 要求镜像含口令明文子串；:142-152 将该镜像写为 assets/firmware/firmware.bin；:184-190 的 --check 复核同一门；src/app/build.gradle.kts:103-125 以 verifyBundledFirmware 门禁 packageDebug 与 packageRelease，:21-24 将 bin 设 noCompress 原样打包；.gitignore:44 忽略资产目录且 git ls-files 无 firmware.bin，即该镜像由本构建机 secrets.h 生成而非仓内分发",
  "轮换一台的链条与计数：核心存储口径 3 处设备镜像/APK 资产/手机配置，另加源头 secrets.h 共 4 个必改点；完整动作改 secrets.h、重编固件、同步资产、重打包安装 APK、USB 刷写或以旧口令鉴权完成 BLE OTA、再改手机 hidToken，无双口令窗口，任一脱节即 hello 失败，若只对单台 USB 直刷而不重同步则 APK 内置旧镜像残留过期耦合；启用 scripts/hid_client.py 时 :83-90,119 的参数大于 env HID_TOKEN 大于 src/local.properties 的 hid.token 构成条件第 5 点，src/local.properties.example:7 仅占位",
  "构建门不对称（f_firmware_01 机制不随缺口消失）：src/firmware/build.sh:20 默认 ENABLE_WIFI_DEBUG=0，:25-28 仅在 Wi-Fi 调试时查 secrets.h 文件存在，不校验非空/非占位/长度；scripts/firmware_flash.py grep 无 HID_TOKEN/secrets 校验；sync_firmware_asset.py:65-82 的硬门只覆盖同步进 APK 资产的路径，不覆盖直接 build.sh 加 firmware_flash.py 路径",
  "单值结构不能裁定共享范围：固件单编译值、phone 单 hidToken、sync 单本地 secrets.h 仅证明每次构建与每次手机配置各持一值，同时兼容逐板重编的单对唯一值与同一 secrets.h/firmware.bin 跨板跨机复用的批次或全局共享；生产代码与现行 docs grep per-device 唯一令牌/产测注入/按序列号 provisioning 无命中，仅测试 fixture 生成随机测试口令与 review 中的改造建议，固件 README:19 仅以单数表述板与手机用同一值",
  "个人侧载迹象仅间接：README.md:37-44 仅给 assembleDebug 加 dev_meizu.sh/adb install 的开发安装路径且无 release 安装说明；docs/handoff.md:20 要求真机包以 debug.keystore 签名后 adb install -r 以保 no_backup 状态；sync_firmware_asset.py:60-61 提示从主仓复制 secrets.h 的单运营者措辞；docs/blueprint/decisions/20261209_open_api_listen_surface.md:23 个人单设备场景仅是开放 API 不做内置 TLS 的成本理由，均未声明 APK 或固件永不对外、接收方仅所有者或禁止跨设备复用",
  "对外迹象亦不裁定：LICENSE:1-9 为标准 MIT 许可文本，git remote 为无凭据 GitHub HTTPS 地址，两者对公开仓、私有仓、仅所有者自用与计划开源均成立；src/app/build.gradle.kts:27-33 release 仅 isMinifyEnabled=false 且无 signingConfig，assembleRelease 产物不可直接安装，但这只证明当前 release 通道未建制，不能证明已对外或永不对外的分发决定；仓内无 release 渠道、下载页或外部接收者记录",
  "决策缺口 A 分发接收方：请用户明示含内置 firmware.bin 的 APK 是否离开所有者与构建者、接收方为仅本人/家庭测试者/公开下载等何种范围、未来是否计划对外（debug 签名侧载或 release 发布）；此缺口下游为 f_appbuild_05 的签名与 minify 定级、f_hoste2e_09 从 APK 提取口令的暴露面、f_firmware_03 更新包供应链信任与 f_global_evolution_02 是否须口令演进改造",
  "决策缺口 B 共享范围：请用户明示现行及计划中的板与手机数量、同一 secrets.h 或同一 firmware.bin 是否跨板复用、外部接收者是自建随机口令还是领用预构建镜像、secrets.h 是否在机器间复制；此缺口下游为 f_hoste2e_09 的单对/批次/全局爆炸半径、f_global_evolution_02 轮换一台三处还是全体重刷重发、f_firmware_01 在真实或占位口令下的暴露人群",
  "决策缺口 C 撤销粒度与 Wi-Fi 面：请用户明示是否要求单板或单手机被吊销而不影响其他设备、设备转手是否必须换口令、ENABLE_WIFI_DEBUG=1 镜像是否曾离开构建机进入不可信 LAN；此缺口下游为 f_global_evolution_02 是否须双口令窗口/epoch/per-device 注入、f_firmware_01 空或占位口令的局域网接管面、f_firmware_03 在口令为信任根之一时的 OTA 可达性；在三缺口明示前不以假设侧载单机降级，口令轮换改造触发条件为缺口 A 为对外或缺口 B 为共享或缺口 C 要求单体撤销任一成立"
]
```

## result

```json
"needs_user"
```
