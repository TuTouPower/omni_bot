# bundle_local_app_build_manifest_debug

## responsibilities

- App 构建配置：插件版本、SDK/ABI、release/debug 变体边界、ASR 模型与内置固件打包门禁
- AndroidManifest：权限声明、导出组件、无障碍服务、前台服务类型
- 备份与数据抽取排除规则、USB 设备过滤拉起入口
- debug 变体 BleHidDebugReceiver：经 ADB 广播驱动 BLE GATT/HID 与独立模式验收命令

## interfaces

- MainActivity exported=true：LAUNCHER、NDEF_DISCOVERED(aiou://wake)、VIEW+BROWSABLE(aiou://wake)、USB_DEVICE_ATTACHED+usb_device_filter meta-data
- AiOuAccessibilityService exported=true + BIND_ACCESSIBILITY_SERVICE 权限 + accessibility_service_config
- BootRecoveryReceiver exported=true：BOOT_COMPLETED/MY_PACKAGE_REPLACED；StopSharingReceiver/HardStopReceiver exported=false
- debug BleHidDebugReceiver exported=true + DUMP 权限，action=com.aiou.agent.action.BLE_HID_COMMAND，extra=commands
- Gradle verifyAsrAssets/verifyBundledFirmware 挂 packageDebug/packageRelease 打包门禁

## dependencies

- AGP 8.5.2 + Kotlin 1.9.24（根 build）/ Gradle 8.7 wrapper；AndroidX、OkHttp 4.12.0、coroutines；Robolectric 单测
- 下游 secret_store：加密快照存 noBackupFilesDir，旧版密钥存 sharedpref
- 下游 runtime_log_store：filesDir/runtime_logs 存运行日志与截图
- 下游 WakeIntentRouter/handleWakeIntent、SeamlessRecoveryCoordinator、VlmProfileValidation

## flows

- 构建：依赖解析（settings 仓库）→ package 前 verifyAsrAssets + verifyBundledFirmware → 打包
- 唤醒：LAUNCHER/NDEF/VIEW/USB_DEVICE_ATTACHED → MainActivity.handleWakeIntent → autoStandby（已连接外设或强制手机麦时拉起收音）
- 开机：BOOT_COMPLETED/MY_PACKAGE_REPLACED → 无障碍自愈 + 待命恢复 + 外设自动重连
- debug 验收：adb 广播 → BleHidDebugReceiver → 单命令走 standalone 通道，多命令起 Thread 走 GATT 通道；token 文件读后删除（一次性）

## constraints

- minSdk 30 / targetSdk&compileSdk 35 / 仅 arm64-v8a
- 无障碍配置 canRetrieveWindowContent+canTakeScreenshot=true，未声明手势能力，物理输入走外设 HID
- allowBackup=false；dataExtractionRules 仅排除 sharedpref 域；密钥快照在 noBackupFilesDir 且 Keystore 加密
- 前台服务 specialUse|microphone，已声明 PROPERTY_SPECIAL_USE 说明
- WRITE_SECURE_SETTINGS 仅在清单声明（tools:ignore ProtectedPermissions），代码以 checkSelfPermission 门控自愈写入
- BleHidDebugReceiver 与 debug manifest 仅在 src/debug，main 源码无副本，release 不含该入口

## decisions

- debug 入口物理隔离于 src/debug 并以 DUMP 权限收口，避免进 release
- 备份双保险：allowBackup=false + sharedpref 排除；密钥走 Keystore 加密快照且存 noBackupFilesDir
- release 保留 proguardFiles 声明但 isMinifyEnabled=false，proguard-rules.pro 仅 -dontwarn okhttp3
- 仓库解析 Aliyun 镜像优先于 google()/mavenCentral()，FAIL_ON_PROJECT_REPOS 防项目级仓库注入
- USB 拉起按 Espressif VID 0x303A 过滤，未限定 PID

## evidence

- src/app/src/main/AndroidManifest.xml:97-103 BootRecoveryReceiver exported=true 且无 permission 属性；seamless_recovery.kt:144-157 按 action 字符串分发并触发自愈/待命/重连
- src/app/src/main/AndroidManifest.xml:53-58 VIEW+BROWSABLE aiou://wake；wake_intent.kt:19-22 VIEW 映射 NFC 触发；MainActivity.kt:358-363 触发时 autoStandby 且条件满足时拉起手机麦收音
- src/app/src/main/AndroidManifest.xml:38-39 usesCleartextTraffic=true 全局开启并以 tools:ignore 压制 Lint；vlm_profile.kt:28,30,59 允许 http:// 且 apiKey 必填
- src/app/src/main/res/xml/data_extraction_rules.xml:6-8 device-transfer 仅 exclude sharedpref；standalone_agent_host.kt:460 runtime_logs 在 filesDir
- src/app/build.gradle.kts:27-33 release 仅 minify=false+proguardFiles，无 signingConfigs；全文件无 signingConfig 命中
- src/app/src/debug/AndroidManifest.xml:5-12 receiver exported=true+DUMP；BleHidDebugReceiver.kt:209 任意命令透传 GATT send，212-213 原文记录命令，378-415 apply_config 可写 scopeMode/hidToken/apiKey
- src/app/src/debug/java/com/aiou/agent/bridge/BleHidDebugReceiver.kt:54-55 自述仅 debug 变体；main 源码 grep BleHidDebugReceiver/BLE_HID_COMMAND 无命中
- src/app/src/main/res/xml/usb_device_filter.xml:3 仅 vendor-id=12346；README.md:60 与 d0007 记录固件 VID=0x303A/PID=0x1001
- src/settings.gradle.kts:3-8,15-18 Aliyun 列官方仓库之前；src/gradle/wrapper/gradle-wrapper.properties:3-7 无 distributionSha256Sum；glob 无 verification-metadata.xml/lockfile
- src/build.gradle.kts:2-3 AGP 8.5.2/Kotlin 1.9.24；src/gradle.properties:8 suppressUnsupportedCompileSdk=35；src/app/build.gradle.kts:8 compileSdk=35
- src/app/src/main/java/com/aiou/agent/agent/secret_store.kt:96-97 密钥快照在 noBackupFilesDir 且 AES-GCM/Keystore，旧值在 sharedpref（被抽取规则排除）
- src/local.properties.example:7 hid.token=YOUR_HID_TOKEN 为占位符，.gitignore 忽略 local.properties；单元构建文件无 hid.host/port/token 消费者

## uncertainties

- 任务禁止构建：未实测 assembleRelease 产物签名状态，无 signingConfig 结论基于静态缺失推断
- 未真机验证 device-transfer 是否受 allowBackup=false 影响，按 dataExtractionRules domains 默认包含语义推断
- adb shell 持有 DUMP 权限的实际授予范围未真机验证，仅依清单声明与既有 task 真机记录推断 debug 通道可用
- local.properties.example 的 hid.\* 键在单元构建文件中无消费者，是否被固件脚本或外部工具读取不在本单元范围确认
- 发布渠道实际签名方式（debug 签名或外部签名）在本单元文件中无记录

## Findings

- [Medium][85] src/app/src/main/AndroidManifest.xml:98 — BootRecoveryReceiver exported=true 且无权限，其他应用可伪造 BOOT_COMPLETED 显式广播触发自愈/待命/重连

    - ID: f_appbuild_01; verification: static
    - Evidence: src/app/src/main/AndroidManifest.xml:97-103 android:exported="true" 且未声明 android:permission，intent-filter 含 BOOT_COMPLETED/MY_PACKAGE_REPLACED; seamless_recovery.kt:144-146 仅比对 intent.action 字符串，143-157 通过即执行 trySilentAccessibilityHeal、startStandaloneStandby、triggerAutoReconnectIfEligible; 对比同清单 StopSharingReceiver/HardStopReceiver 已设 exported=false（88-94 行），仅本接收器对系统广播保持 exported
    - Impact: 任意已安装应用可发显式广播并伪造 action=BOOT_COMPLETED，在用户预置待命意愿且服务在跑时未经用户交互拉起待命与外设重连；虽受预置偏好与运行态门控，非任意动作执行
    - Fix: 改为 android:exported="false"（系统保护广播对非导出接收器仍可投递），或增加仅系统可持有的签名级权限校验

- [Medium][85] src/app/src/main/AndroidManifest.xml:54 — MainActivity 以 BROWSABLE VIEW 导出 aiou://wake 深链，任意网页/应用可无交互触发唤醒待命（条件满足时含手机麦收音）

    - ID: f_appbuild_02; verification: static
    - Evidence: src/app/src/main/AndroidManifest.xml:53-58 VIEW+BROWSABLE+DEFAULT 的 aiou://wake 过滤器挂在 exported MainActivity 上; wake_intent.kt:19-22 ACTION_VIEW 与 NDEF_DISCOVERED 同等映射为 WakeTrigger.NFC，未区分调用来源; MainActivity.kt:358-363 localConfigReady 且（外设已连或强制手机麦）时 triggerDetachedVoiceCapture()，随后无条件 autoStandby()
    - Impact: 恶意网页或应用构造 aiou://wake 链接即可在无 NFC 物理接触下唤醒待命；外设已连接场景可进一步拉起一轮手机麦收音，绕过用户当场操作
    - Fix: BROWSABLE VIEW 仅保留给确需网页唤醒的场景并加确认门槛，或将 VIEW/NFC 唤醒与自动收音解耦：深链唤醒只展示界面，收音须用户当场确认

- [Medium][80] src/app/src/main/AndroidManifest.xml:38 — 全局 usesCleartextTraffic=true 且校验允许 http://+必填 apiKey，明文接口可携带密钥与任务内容出网

    - ID: f_appbuild_03; verification: static
    - Evidence: src/app/src/main/AndroidManifest.xml:38-39 android:usesCleartextTraffic="true" 并以 tools:ignore=UsesCleartextTraffic 压制告警，全仓无 networkSecurityConfig; vlm_profile.kt:28,59 baseUrl 仅校验以 http:// 或 https:// 开头，30 行 apiKey 必填，http 端点同样携带 Authorization
    - Impact: 用户或调试配置把 baseUrl 填为公网/局域网 http 地址时，API Key 与发送给模型的截屏/任务文本在不可信网络可被旁路读取；全局开关同时放开所有其他明文流量
    - Fix: 默认 usesCleartextTraffic=false，改用 networkSecurityConfig 仅对 localhost/私网地址放行明文；非私网主机的 http://+apiKey 配置直接拒绝并提示

- [Low][70] src/app/src/main/res/xml/data_extraction_rules.xml:6 — device-transfer 仅排除 sharedpref 域，filesDir 下运行日志与截图仍可能随换机迁移

    - ID: f_appbuild_04; verification: static
    - Evidence: src/app/src/main/res/xml/data_extraction_rules.xml:6-8 device-transfer 只有 sharedpref 的 exclude，未排除 file/root/database 域; standalone_agent_host.kt:460 runtime_logs 位于 filesDir（file 域默认包含），含逐步截图（runtime_log_store.kt:34,391-394）; AndroidManifest.xml:33 allowBackup=false 只关云备份语义，device-transfer 域规则独立生效
    - Impact: 换机直连迁移时运行日志与截图（可能含他应用界面与任务内容）被复制到新机，与无备份的密钥策略不一致；密钥快照本身在 noBackupFilesDir 且加密，不受此条影响
    - Fix: 在 device-transfer（及 cloud-backup）增加 file/root/database 域全排除，或把 runtime_logs 改存 noBackupFilesDir/cacheDir 并在规则中对称声明

- [Low][85] src/app/build.gradle.kts:28 — release 未启用 minify 且无签名配置，proguardFiles 形同虚设、release 产物不可直接安装分发

    - ID: f_appbuild_05; verification: static
    - Evidence: src/app/build.gradle.kts:27-33 release 仅 isMinifyEnabled=false + proguardFiles，未见 signingConfigs 或 signingConfig 引用（全文件 grep 无命中）; src/app/proguard-rules.pro:1 注释自述 Keep classes if release shrinking is enabled later，仅一条 -dontwarn
    - Impact: release APK 未混淆体积偏大且内部类名/字符串可读；无签名配置时 assembleRelease 产出未签名包，分发时易误用 debug 签名包，削弱 debug/release 隔离的意义
    - Fix: 补 signingConfigs（凭据走环境变量/本地 properties 且不入库）并在验证 JNI（sherpa-onnx）/OkHttp/无障碍反射面后启用 isMinifyEnabled=true；如坚持不混淆，删除 proguardFiles 误导性声明并在文档写明

- [Low][85] src/app/src/debug/java/com/aiou/agent/bridge/BleHidDebugReceiver.kt:209 — debug 接收器命令面过宽：任意 GATT 透传、exec:apply_config 可改 DEV_TEST 作用域与密钥、exec:text 原文进 logcat

    - ID: f_appbuild_06; verification: static
    - Evidence: BleHidDebugReceiver.kt:209 未知命令直接 session.client.send(command) 透传任意 GATT 文本; BleHidDebugReceiver.kt:212-213 Log.i/w 原文记录每条命令，exec:text 命令含待输入文本（195-203）; BleHidDebugReceiver.kt:389-415 exec:apply_config 从 debug_agent_config.json 写入 vlmProfiles.apiKey、hidToken 与 scopeMode（含 DEV_TEST 枚举直写）; 缓解证据：该类仅 src/debug 变体（54-55 行自述，main 无副本），manifest 以 DUMP 权限收口（debug/AndroidManifest.xml:7-8）
    - Impact: debug APK 若被留存/外传或设备处于未授权 ADB 可用状态，持 DUMP 的调用方（adb shell）可驱动 HID 输入、改作用域与密钥配置，并从 logcat 读到经调试通道输入的文本；正常 release 构建不受影响
    - Fix: 收窄透传命令白名单；apply_config 拒绝直接置 DEV_TEST 或要求额外确认标记；日志只记命令类别与长度，不记 exec:text/paste 原文

- [Low][80] src/app/src/main/res/xml/usb_device_filter.xml:3 — USB 过滤仅限定厂商 VID 12346(0x303A) 无 PID，任意 Espressif 设备插拔均自动拉起 App

    - ID: f_appbuild_07; verification: static
    - Evidence: src/app/src/main/res/xml/usb_device_filter.xml:3 只有 vendor-id="12346"，无 product-id/class 约束; README.md:60 记当前过滤 Espressif 厂商 ID 0x303A；docs/findings/d0007 记配套固件实测 PID=0x1001; AndroidManifest.xml:59-64 USB_DEVICE_ATTACHED 过滤器引用该资源，命中即拉起 MainActivity 并走唤醒逻辑
    - Impact: 插入任何 VID=0x303A 的 Espressif 开发板/设备都会触发 App 唤醒待命，产生非预期拉起与权限确认弹窗；不构成数据风险
    - Fix: 在 usb_device_filter.xml 增加 product-id="4097"（0x1001）收窄匹配；固件改 PID 时同步更新并在 README 注明

- [Low][70] src/settings.gradle.kts:3 — 供应链收口缺失：第三方镜像排官方仓库之前、wrapper 无 checksum 锁定、无 verification-metadata/锁文件

    - ID: f_appbuild_08; verification: static
    - Evidence: src/settings.gradle.kts:3-5,15-16 maven.aliyun.com 镜像列在 google()/mavenCentral() 之前（plugin 与 dependency 两处）; src/gradle/wrapper/gradle-wrapper.properties:3-7 distributionUrl 为 https 但无 distributionSha256Sum 字段; glob src/\*\*/verification-metadata.xml 与 \*\*/\*.lockfile 均无命中；根 build 直接硬编码插件版本
    - Impact: 依赖与 Gradle 发行包完整性仅依赖各仓库自带校验和与 TLS 证书，镜像被篡改或仓库投毒时无独立钉扎可发现；构建可复现性弱
    - Fix: 为 wrapper 加 distributionSha256Sum，引入 verification-metadata.xml 或至少依赖锁文件；评估将官方仓库置于镜像之前，保留镜像仅作不可达时回退并记录理由

- [Low][65] src/build.gradle.kts:2 — 工具链停留在 2024 年版本带且以 suppressUnsupportedCompileSdk 压制兼容告警

    - ID: f_appbuild_09; verification: static
    - Evidence: src/build.gradle.kts:2-3 AGP 8.5.2 / Kotlin 1.9.24，gradle-wrapper.properties:3 Gradle 8.7，均为 2024 年中版本; src/gradle.properties:8 android.suppressUnsupportedCompileSdk=35，src/app/build.gradle.kts:8 compileSdk=35 超出该 AGP 的受测上限
    - Impact: 后续 Android SDK/Gradle 升级路径被旧 AGP 挡住，兼容告警被压制后行为变化（边到边强制、权限语义）可能静默踩坑；新漏洞修复无法随升级获得
    - Fix: 制定一次工具链升级（AGP/Kotlin/Gradle/compileSdk 对齐受测组合），升级后删除 suppressUnsupportedCompileSdk

## views

```json
{
  "security": {
    "status": "completed",
    "reviewer": "subagent_local_app_build"
  },
  "correctness": {
    "status": "completed",
    "reviewer": "subagent_local_app_build"
  },
  "contracts": {
    "status": "completed",
    "reviewer": "subagent_local_app_build"
  },
  "performance": {
    "status": "completed",
    "reviewer": "subagent_local_app_build"
  },
  "design": {
    "status": "completed",
    "reviewer": "subagent_local_app_build"
  },
  "robustness": {
    "status": "completed",
    "reviewer": "subagent_local_app_build"
  },
  "tests": {
    "status": "not_applicable",
    "reviewer": "subagent_local_app_build",
    "reason": "本单元为 Gradle 构建配置与 AndroidManifest/res xml 配置文件，无针对这些文件的直接单元测试；正确性间接由 Gradle 打包任务（verifyAsrAssets/verifyBundledFirmware 挂 packageDebug/packageRelease）、Android manifest merger 及 JVM/Robolectric 测试构建路径覆盖，tests/unit/test_testapp_broadcast_access.py 仅覆盖同模式的 testapp 清单、不覆盖本单元 app 清单"
  },
  "documentation": {
    "status": "completed",
    "reviewer": "subagent_local_app_build"
  }
}
```

## files_reviewed

```json
[
  "src/app/build.gradle.kts",
  "src/app/proguard-rules.pro",
  "src/app/src/debug/AndroidManifest.xml",
  "src/app/src/debug/java/com/aiou/agent/bridge/BleHidDebugReceiver.kt",
  "src/app/src/main/AndroidManifest.xml",
  "src/app/src/main/res/xml/accessibility_service_config.xml",
  "src/app/src/main/res/xml/data_extraction_rules.xml",
  "src/app/src/main/res/xml/usb_device_filter.xml",
  "src/build.gradle.kts",
  "src/gradle.properties",
  "src/gradle/wrapper/gradle-wrapper.properties",
  "src/gradlew",
  "src/gradlew.bat",
  "src/local.properties.example",
  "src/settings.gradle.kts"
]
```
