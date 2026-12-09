# bundle_followup_q_strategy_01

## Summary

穷尽核对两模块 Gradle 配置、scripts 全部脚本、sync_firmware_asset 同步逻辑、.gitignore 对 keystore/secrets.h/固件与模型资产的处理、README、spec、blueprint/decisions、LICENSE、t0121/t0126 及 .github/fastlane/config 与发布类 grep：现行可操作证据偏个人侧载（无 release 签名与渠道、debug.keystore 签名后 adb install -r、test_cmd 只 assembleDebug、决策文档以个人单设备为前提、t0121 自述当前处于对外发售前阶段），但 MIT 许可、packageRelease 打包门禁与固件 README 的自构建配对流程并存，且 t0121 仅把硬件量产售卖后的网页刷机站设想为 parked 的未来事项；仓内无书面决策或渠道配置裁定当前预构建 APK 与内置 firmware.bin 的接收者范围（仅所有者、beta/他人试用或未来客户）、release 签名密钥保管方式与面向他人的逐设备 HID_TOKEN 供给方式，故既不能 confirmed 也不能 refuted，必须由用户明示现行分发形态；裁决前将对外发布按未决阻塞处理，不以缺签名反推仅侧载意图。

## Findings

No findings.

## evidence

```json
[
  "src/app/build.gradle.kts:26-33 release 仅 isMinifyEnabled=false 加 proguardFiles，全文 grep signingConfigs/signingConfig 无生产命中；src/testapp/build.gradle.kts:18-22 release 同样仅 isMinifyEnabled=false 且无签名配置",
  "src/app/build.gradle.kts:99-125 packageDebug 与 packageRelease 同挂 verifyAsrAssets 与 verifyBundledFirmware 门禁，仅证明 release 打包技术路径预留，不证明 release 产物分发决定；无签名配置时 assembleRelease 产物不可直接安装",
  "docs/handoff.md:20 真机安装包须用本机 .gradle 下 debug.keystore 签名后 adb install -r；scripts/dev_meizu.sh:5,13,17 仅取 app-debug.apk 且提示 assembleDebug 后 adb install -r；README.md:42-44 开发构建指引为 assembleDebug 加 adb install -r，现行真机路径为开发者机 debug 侧载",
  "docs/blueprint/testing.md:46 test_cmd 仅含 assembleDebug 与 testapp 的 processReleaseMainManifest，无 assembleRelease/bundleRelease 或上传发布步骤；docs/blueprint/testing.md:11“debug APK 不随发布分发”仅指测试 App 调试产物，非主 App release 接收者裁定",
  "scripts/sync_firmware_asset.py:58-62 缺 secrets.h 时要求从主仓复制该文件重新构建（已 gitignore 禁止入库）；scripts/sync_firmware_asset.py:69-76 拒绝占位值、YOUR_ 前缀与长度小于 16 的 HID_TOKEN；scripts/sync_firmware_asset.py:80-82 要求镜像含 HID_TOKEN 明文子串；scripts/sync_firmware_asset.py:146-152 同一 secrets.h 构建的批次共享同一明文令牌并写入 assets/firmware/firmware.bin 随 APK 打包",
  ".gitignore:8-9,17,42-44 忽略 *.jks、*.keystore、src/firmware/hid_bridge/secrets.h 与 jniLibs/asr/firmware 资产目录；git ls-files 核对无被跟踪的 .apk/.aab、生产 firmware.bin 或生产 secrets.h，构建资产不经仓库分发，但不排除仓外手工传递预构建 APK",
  "docs/blueprint/decisions/20261209_open_api_listen_surface.md:9,15,17,23 以持有人自备受控网络的个人单设备场景为前提并据此拒绝内置 TLS，但该决策作用域为开放 API 监听暴露面，未裁定 APK 与内置固件镜像的接收者",
  "LICENSE:6-10 MIT 授予任何获得者使用、复制、分发、转授权与销售软件副本的许可，仅证明源码层面的分发许可，与作者仅自用部署预构建 APK 的形态可共存，不是现行 APK 发布计划或渠道证据",
  "docs/tasks/t0121_web_firmware_updater_and_app_update_prompt/task.md:5 将网页刷机站定位为面向未来硬件量产售卖后的用户侧更新渠道并明确要求暂搁；docs/tasks/t0121_web_firmware_updater_and_app_update_prompt/progress.md:7,19,32 记 status=parked、用户明确暂搁且当前处于硬件量产与对外发售前阶段待后续产品化，对外发售是未来设想而非现行已裁定分发，且未言当前预构建 APK/firmware.bin 可否交 beta 或其他他人使用",
  "docs/tasks/t0126_bundled_firmware_one_click_ble_ota/task.md:24 明确不建设外部云端固件下载服务器或网页刷机站（远期量产站 parked 于 t0121）；docs/tasks/t0126_bundled_firmware_one_click_ble_ota/task.md:80 沿用本地构建注入被 gitignore 的 assets/firmware 的范式，无外部固件分发渠道",
  "src/firmware/hid_bridge/README.md:19 仅说明构建者自填 user-supplied HID_TOKEN 于被忽略的 secrets.h 并在手机端使用同一令牌，证明自构建配对流程可行，未说明预构建 APK 与固件是否整包交付他人及逐设备令牌如何供给",
  "docs/specs/standalone_voice_assistant.md:10 产品目标述为用户连接外设、在手机 App 内填模型配置并开启一次权限即用、电脑仅作开发工具，接收者未限定为所有者本人亦未开放为分发对象；README.md 全文无下载 APK、应用商店或接收者范围表述",
  "仓内否定性核对：glob .github/** 与 **/fastlane/** 无文件，config/ 仅 .gitkeep，scripts/ 仅 dev_meizu.sh 与 6 个 Python 脚本且无 release/upload/publish 脚本，全仓 grep google-services/firebase/play-publisher/publishSingleVariant 无生产命中，不存在可推翻怀疑的渠道配置"
]
```

## result

```json
"needs_user"
```
