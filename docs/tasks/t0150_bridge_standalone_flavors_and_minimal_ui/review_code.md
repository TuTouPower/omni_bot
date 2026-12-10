# Task review t0150（reviewer_focus: 代码）

- task：`t0150_bridge_standalone_flavors_and_minimal_ui`
- spec：`docs/tasks/t0150_bridge_standalone_flavors_and_minimal_ui/task.md`
- diff_anchor：`3ff87048381f5d1b5be315cdc37ae9222bd5f7b2`
- target：`git diff 3ff87048381f5d1b5be315cdc37ae9222bd5f7b2`
- round：1
- reviewed_at：2026-12-10T10:26:30+08:00

reviewed_scope: 60c859b47731fad7

## Findings

### t0150_code_f0001 - bridge 首屏「选板连接」缺 `BLUETOOTH_SCAN` 运行时授权，扫描恒为空

- 严重度：important
- 锚点：行为缺陷。范围②「未连时提供『扫码绑板』与按 RSSI 信号排序的『选板连接』入口」交付了不可用入口；AC-0003 只校验入口存在与文案，未覆盖可用性，故打勾本身不判 VOID。
- 位置：`src/app/src/bridge/java/com/aiou/agent/ui/bridge_home_activity.kt:350-358`（`withBluetoothPermission`）、`src/app/src/main/java/com/aiou/agent/ui/board_scanner.kt:58`
- 问题：bridge 的「选板连接」(`bridge_home_activity.kt:331-348`) 与扫码取消回退都经 `withBluetoothPermission`，该函数只申请 `BLUETOOTH_CONNECT`（:358），manifest 虽声明 `BLUETOOTH_SCAN`（`src/app/src/main/AndroidManifest.xml`，`neverForLocation`）但全仓无任何代码申请它（`grep -rn BLUETOOTH_SCAN src/app/src/main/java` 零命中）。BLE 扫描在 Android 12+ 必须 `BLUETOOTH_SCAN`，minSdk 30 还需 `ACCESS_FINE_LOCATION`（清单无任何 location 权限）。`BoardBleScanner.scan` 的 `le.startScan` 抛 `SecurityException` 后被 `runCatching{}.isSuccess` 吞掉（board_scanner.kt:58-63），直接 `deliver()` 空列表，用户看到「未发现 AI Fei 设备：请让设备通电并保持配对窗开启后重试。」（bridge_home_activity.kt:337）。真机证据：`adb shell dumpsys package com.aiou.agent` → `android.permission.BLUETOOTH_SCAN: granted=false`（本会话 2026-12-10T10:09 读取，从未被请求）。同缺陷在 standalone `AgentSettingsActivity.kt:224/583` 已存在（历史遗留），但 bridge 首屏是本 task 新增的一步直达入口，等于交付了必然失败的动作。
- 建议：`withBluetoothPermission` 在 SDK≥31 同时申请 `BLUETOOTH_SCAN`（SDK 30 回退 `ACCESS_FINE_LOCATION` 并补清单声明），或抽出共享的「扫描+连接」权限门面供两屏复用；补一条扫描前置授权的判别性用例。

### t0150_code_f0002 - `onServiceConnected` 新增的 `connected=true` 广播与既有分支重复，注释失实

- 严重度：minor
- 锚点：代码质量（冗余状态更新 + 注释与实现不符）
- 位置：`src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:80-82`
- 问题：`stopSharing()` 之后新增 `status.update { it.copy(connected = true) }` 与紧随其后的 :87-91 分支完全重复——`startStandaloneStandby()` 内部写 `connected=true`（:189），else 分支写 `SharingState(connected = true)`（:90），两个分支都覆盖该字段，新增行不改变任何终态，只多一次 `StateFlow` 发射。注释声称修复「stopSharing 在实例登记前执行把 connected 置为 false 导致首屏停留未绑定」，但该时序在改动前已由 :90 覆盖。配套单测 `MicrophoneForegroundServiceTypeTest.service connection publishes bound state for bridge readiness` 在删除该行后仍会通过（非判别性）。
- 建议：删除该行与失实注释；若要锁住「绑定即可见」，断言 `connected` 由 false→true 的发射序列，而不是终态值。

### t0150_code_f0003 - `scripts/dev_meizu.sh` 仍指向旧 APK 路径与 `MainActivity`，README 开发步骤必然失败

- 严重度：minor
- 锚点：文档与实现不一致（本 diff 自己改写的 README 步骤 1 失效）
- 位置：`scripts/dev_meizu.sh:5`、`:12-13`、`:26`；`README.md:59-61`
- 问题：flavor 拆分后 APK 路径为 `src/app/build/outputs/apk/{standalone,bridge}/debug/app-{variant}-debug.apk`，脚本仍取 `src/app/build/outputs/apk/debug/app-debug.apk`，于是 `README.md` 步骤 1（先 `:app:assembleStandaloneDebug`，再 `bash scripts/dev_meizu.sh`）会在构建成功后仍以「请先运行 cd src && ./gradlew assembleDebug 构建 Debug APK」退出；末尾 `am start -n com.aiou.agent/.ui.MainActivity` 在 bridge 包上不存在。
- 建议：脚本按变体解析路径（默认 standalone）并启动对应 launcher（standalone `.ui.MainActivity` / bridge `.ui.BridgeHomeActivity`）。

### t0150_code_f0004 - README 把 bridge 501 范围写成 `/v1/voice/*`，与实现/spec 不一致

- 严重度：minor
- 锚点：文档与实现不一致
- 位置：`README.md:36`
- 问题：表格写「`/v1/voice/*` 返回 501」，实现只拦 `/v1/voice/listen` 与 `/v1/voice/transcript`（`src/app/src/main/java/com/aiou/agent/api/api_edition.kt:29-35`），`docs/guides/open_api.md` 与 skill 文档写法正确。后续若新增其他 `/v1/voice/...` 路由，README 的表述会误导调用方以为被门禁。
- 建议：改为与 spec 相同的两条具体路径。

### t0150_code_f0005 - `dex.useLegacyPackaging` 全局生效，standalone 也被迫换压缩打包

- 严重度：minor
- 锚点：范围外的打包行为变更（bridge 专用理由作用于全部变体）
- 位置：`src/app/build.gradle.kts:46-49`
- 问题：注释写明「bridge 走压缩打包以守住 < 15 MiB」，但 `packaging { dex { useLegacyPackaging = true } }` 是模块级配置，同样作用于 `standalone`（117.89 MiB 的既有包也改成分块压缩 dex），带来与本 task 无关的安装/启动特性变化；而 bridge 结构门禁实测 7.94 MiB（Debug）/6.46 MiB（Release unsigned），不依赖该开关也远低于 15 MiB。
- 建议：改用 `androidComponents.onVariants { if (flavor == "bridge") variant.packaging.dex.useLegacyPackaging = true }` 限定作用域；若确认全局无影响，则在 blueprint 写明这是有意的全变体变更。

### t0150_code_f0006 - `ApiEdition.fromWireName` 新增即死代码且语义可疑

- 严重度：minor
- 锚点：死代码
- 位置：`src/app/src/main/java/com/aiou/agent/api/api_edition.kt:18-19`
- 问题：`grep -rn fromWireName` 仅命中定义自身，全仓无调用；其实现把任何非 `"bridge"` 值（含 `null`/拼写错误）都当 `STANDALONE`，一旦被用于解析外部输入会静默误判。
- 建议：删除；确需解析时改 `when` + 未知值显式失败。

## 结论

- 本轮新发现：6 条（1 important / 5 minor）。
- 未进表的提示：
    - 文件过大（不进 finding 表）：`src/app/src/bridge/java/com/aiou/agent/ui/bridge_home_activity.kt` 438 行（新建即超 400 阈值）；`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt` 848 行（超 800，本 task 净增约 18 行）。均未造成可观测缺陷，建议后续拆分而不是本轮返工。
    - 圈复杂度：`OpenApiController.route` 为表驱动大 `when`，按规则排除；`BridgeHomeActivity.renderReadiness` CC≈6、`saveIdentity`/`applyComputerControl` 分支少，未达阈值。
    - 范围外观察（不阻断）：
        - bridge「后台保活」只有电池白名单 + 通知两项动作。唯一 `startForeground` 入口是 `startStandaloneStandby()`，其触发条件是 `AutoRecoveryPreferences.isAutoStandbyPreferred()`，该 pref 只由 standalone 设置/待命流程写入（`AgentSettingsActivity.kt:762` 写 false、`AiOuAccessibilityService.kt:185` 写 true），`BridgeHomeActivity` 从不设置。全新安装 bridge 后无障碍服务不会进入 `specialUse` 前台，退到后台后 HTTP 控制面无 FGS 保护。AC-0003 文字只要求「请求忽略电池优化白名单与通知权限」，故不判 AC 违规，但与 `docs/blueprint/architecture.md` 新增的「bridge 靠 specialUse 前台服务取屏待命保活」描述有落差。
        - bridge Manifest 移除 `ui.MainActivity`，而 main 源集仍直接 `startActivity(MainActivity)`：`src/app/src/main/java/com/aiou/agent/service/edge_capsule_overlay.kt:508`、`src/app/src/main/java/com/aiou/agent/voice/record_permission.kt:102`，以及 debug-only `src/app/src/debug/java/com/aiou/agent/bridge/BleHidDebugReceiver.kt:448`。bridge 下这三条路径当前不可达（胶囊只在会话期渲染、录音承载页只在语音链路、debug 分支需 ADB 触发且整段在 `runCatching` 内），属潜在 `ActivityNotFoundException`，非本 diff 可观测缺陷。
        - `docs/handoff.md` 仍写旧资产路径（`src/app/src/main/assets/asr/`）、`assembleDebug` 与 `app-debug.apk`；该文件在 diff 之前已落后（head_commit 停在 2026-12-09 的 t0128），非本 task 引入，但本 diff 让其中的路径彻底失效。
        - bridge 前台通知标题沿用「欧宝独立助手待命中（闭眼休眠）」（`src/app/src/main/java/com/aiou/agent/service/sharing_notification.kt:27-28`），与 bridge 产品身份不符，纯文案问题。
        - `verifyStandaloneReleaseArtifacts` 未注册：standalone Release 不做结构复核（bridge Debug/Release 均有门禁，满足 spec）。
        - bridge 门禁（`BridgeUnsupportedRoutes`）在 `ROUTE_SPECS` 之前短路，路由族知识有两处来源；t0147/t0148/t0151 新增的 VLM/ASR 依赖端点不会自动纳入 501，需各自登记。
- 总体判断：资产/权限的源集级隔离、Manifest 拆分、签名注入、501 门禁与 7.94/6.46 MiB 体积门禁均已在本会话独立复验通过；但 bridge 首屏「选板连接」因缺 `BLUETOOTH_SCAN` 运行时授权而恒失败（f0001，important），须修复后重审。

### 无障碍服务反复重连与首屏抖动：现象定性（不作为 finding）

结论：该现象**不是本 diff 引入**，也不是新增的 `status.update { connected = true }` 引起，而是测量手段/环境导致。

证据（本会话 2026-12-10 实测，设备 192.168.31.78:38643，`ro.build.version.sdk=36`）：

1. 空闲稳态无重连：10:02:12 最后一次 `adb install -r` 之后到 10:09 之间，`logcat -s AiOuScreen` 无任何 `Screen capture service connected`；`dumpsys accessibility` 连续 24 秒采样 `bound=1`、`pid=2097` 不变。
2. 单次 `uiautomator dump` 精确复现一次断开-重绑：10:09:29.237 `UiAutomationManager: Registering UiTestAutomationService` → 同毫秒 `ForegroundServiceTypeLoggerModule: FGS stop call for: 10290` → 10:09:30.293 `AiOuScreen: Screen capture service connected` → 10:09:30.305 `Background started FGS ... cmp=com.aiou.agent/.service.AiOuAccessibilityService; isBindService:false`。即 `UiAutomation` 注册会拆掉无障碍绑定，`onDestroy`（`stopSharing`+`OpenApiServiceHost.stop`）与 `onServiceConnected`（重新登记实例 + `startForeground`）各跑一次。
3. 实施方观察到的「每 8～10 秒重连」与 09:54–09:55 的 2.3 秒周期重连，全部落在 `uiautomator` 轮询与三次 `installPackageLI` 强制停止（09:56:27、09:56:39、10:02:12）窗口内；同一时段 `UiAutomationManager` 注册与 `FGS stop` 逐条对齐。
4. 代码层面新增行（`AiOuAccessibilityService.kt:82`）只写 `MutableStateFlow`，不触碰绑定/前台服务生命周期，无法造成系统重绑；首屏 `renderReadiness` 读的是 `AccessibilitySelfHeal.snapshot().serviceBound = instance != null`（`accessibility_self_heal.kt:70`），所以界面在「已绑定/未绑定」之间切换反映的是真实的 `instance` 置空（`onDestroy`），不是渲染假象。

由此产生两个非阻断的系统性提示：其一，仓库自有 e2e/真机脚本用 `uiautomator dump`，每次轮询都会中断无障碍绑定与 HTTP 控制面（`onDestroy` 里 `OpenApiServiceHost.stop()`），长任务联调时表现为控制面瞬断；其二，bridge 的保活依赖上述 standalone 才写入的 standby 偏好（见上「范围外观察」）。两者均早于本 diff 存在。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。本会话重跑 `:app:assembleBridgeDebug` 与 `:app:packageBridgeRelease`（BUILD SUCCESSFUL，`verifyBridgeDebugArtifacts`/`verifyBridgeReleaseArtifacts` 执行 PASS），产物 8,328,986 B（7.94 MiB）/6,769,413 B（6.46 MiB，unsigned）；自写脚本复核 APK zip 917 条目录无 `assets/asr/` 与任何 `.so`，`merged_manifest/bridgeDebug/.../AndroidManifest.xml` 无 `RECORD_AUDIO`/`FOREGROUND_SERVICE_MICROPHONE`、无障碍 `foregroundServiceType="specialUse"`，内置 `assets/firmware/firmware.bin` 785,648 B ≤ `0x1F0000` 且 SHA-256/字节数与清单一致。
- AC-0002：TICK-VALID，re_verified。`--rerun-tasks --no-build-cache` 全量重跑 `:app:testBridgeDebugUnitTest`（632 tests / 0 fail）与 `:app:testStandaloneDebugUnitTest`（624 tests / 0 fail），`pytest tests/unit -q` 463 passed、`pytest .repo_template/tests -m contract` 416 passed/1 skipped；`assembleStandaloneDebug` 成功并跑通 standalone 反向门禁；ASR 门禁只挂在 `packageStandalone*`，bridge 源集无 `assets/asr`/JNI，`assembleBridgeDebug` 不依赖模型（bridge 全量单测即在无该资产下通过）。
- AC-0003：TICK-VALID，re_verified。`src/testBridge/java/com/aiou/agent/ui/bridge_home_ui_test.kt` 三条用例实跑通过：渲染设备名/`http://` 地址/三项状态/电脑控制开关/风险拦截/硬急停，全树 EditText 仅 `etBridgeDeviceName`+`etBridgeDeviceGroup` 且无「大模型/VLM/唤醒词/对话流」文案；改名后 `deviceName/deviceGroup` 落盘、开关切换后 `apiEnabled` 落盘且 `vlmProfiles`/`activeVlmProfileId`/`hidToken`/`apiPort` 原样保留。
- AC-0004：TICK-VALID，re_verified。真机 `curl` 实测：`GET /v1/health` → `"edition":"bridge"` 且零鉴权 200；`POST /v1/tasks`、`/v1/voice/listen`、`/v1/voice/transcript`、`/v1/vlm-profiles`、`GET /v1/wake-words` → 501 + `error_code=UNSUPPORTED_IN_BRIDGE` + `edition=bridge`；`/v1/observation`、`/v1/peripheral`、`/v1/settings`、`/v1/runtime-logs`、`/v1/history`、`/v1/device` → 200。standalone 侧由 `ApiEditionStandaloneRoutingTest`（显式 STANDALONE）与 `OpenApiServerTest` 全绿证明既有行为不变。
- AC-0005：TICK-VOID，trust_prior。`task.md` 未打勾（当前设备无外设、真机权限与局域网绑板链路未闭环），仅依赖 `progress.md` 中的真机摘录，不做独立复验。

coverage = 4/5

verdict: FAIL

## Round 2 (2026-12-10T11:17:55+08:00)

reviewed_scope: a555f4e9de82285e

### t0150_code_f0007 - `BoardBleScanner` 未接 `ScanCallback.onScanFailed`，异步扫描失败仍伪装成「未发现设备」

- 严重度：important
- 锚点：行为缺陷。`BoardScanFailure` 引入的不变量是「扫描无法给出候选时回显真实原因，不能伪装成未发现设备」（`src/app/src/main/java/com/aiou/agent/ui/board_scanner.kt:11`），该路径仍在违反。
- 位置：`src/app/src/main/java/com/aiou/agent/ui/board_scanner.kt:57-65`（`ScanCallback` 只覆写 `onScanResult` / `onBatchScanResults`）、`:81-83`（6 秒超时 `deliver()`）、`:113-118`（`deliver()` 无条件按空列表回调）
- 问题：`startScan` 抛 `SecurityException` 已被捕获并映射到 `PERMISSION_DENIED`，但蓝牙栈无法启动扫描时走的是异步回调 `ScanCallback.onScanFailed(errorCode)`，全仓无任何覆写（`grep -rn onScanFailed src/app/src` 零命中）。例如 `SCAN_FAILED_APPLICATION_REGISTRATION_FAILED`、`SCAN_FAILED_ALREADY_STARTED`、扫描中途蓝牙关闭，`startScan` 正常返回后 6 秒超时触发 `deliver()`，`candidates` 为空，bridge/设置页都会显示「未发现 AI Fei 设备：请让设备通电并保持配对窗开启后重试。」（`bridge_home_activity.kt:342-344`、`AgentSettingsActivity.kt:1017-1019`）。用户被引导去检查一块其实已通电的板，而真实原因是扫描注册失败或蓝牙已关闭——与 f0001 修复前的错误形态同类。
- 建议：在 `ScanCallback` 覆写 `onScanFailed` 映射到 `BoardScanFailure.START_FAILED`（必要时细分 `SCAN_FAILED_*`），并在 `deliver()` 前复查 `adapter.isEnabled` 以区分「扫描成功但无设备」与「扫描期间蓝牙关闭」；同时把 `scan` 的 `onFailure` 默认值从 `{}` 改为必填参数，避免后续调用方再次静默吞掉失败。

### t0150_code_f0008 - Android 11（minSdk=30）清单仍缺 `BLUETOOTH` / `BLUETOOTH_ADMIN`，新增的 API 30 扫描/绑板回退是死路

- 严重度：important
- 锚点：行为缺陷 + `BlePermissions` 新增的 API 30 分支无法落地。Android 11 上「选板连接 / 扫码绑板」必然失败（扫描报权限错误、`createBond` 返回 false），而该平台是本仓 `minSdk=30` 与 README「Android 11+」承诺支持的平台。
- 位置：`src/app/src/main/AndroidManifest.xml:7-17`（只声明 `BLUETOOTH_CONNECT` / `BLUETOOTH_SCAN` / API 30 的 `ACCESS_*_LOCATION`，无 legacy Bluetooth）、`src/app/src/main/java/com/aiou/agent/ui/ble_permissions.kt:16-31`
- 问题：Android 11 设备不认识 API 31 的 `BLUETOOTH_SCAN` / `BLUETOOTH_CONNECT`；BLE 扫描依赖 `BLUETOOTH_ADMIN` + 精确定位，任何 BLE 通信依赖 `BLUETOOTH`。这两个都是普通权限，未声明即 `checkCallingOrSelfPermission` 返回 DENIED。当前合并清单（`build/intermediates/merged_manifest/bridgeDebug/.../AndroidManifest.xml` 与 standalone 同）权限集只有 `BLUETOOTH_CONNECT`、`BLUETOOTH_SCAN`、`ACCESS_COARSE_LOCATION`、`ACCESS_FINE_LOCATION`；Android 12+ 官方清单要求把 legacy `BLUETOOTH` / `BLUETOOTH_ADMIN` 以 `maxSdkVersion="30"` 保留，正是为这种 target 31+ 但需运行在 11 的应用。后果：`BlePermissions.scan()` 在 API 30 返回 `ACCESS_FINE_LOCATION` 并申请成功，随后 `startScan`/`getBondedDevices`/`createBond` 仍抛 `SecurityException`，扫描被 f0007 之前的捕获逻辑映射成 `PERMISSION_DENIED`，界面提示「请允许附近设备权限」而该权限在 Android 11 不存在，重试永远不成功；扫码绑板得到的 MAC 也因 `createBond` 失败落到连接失败。另：Android 11 还需系统定位服务开启才会返回 BLE 结果，当前无检测，关闭定位服务时同样只能得到「未发现」。
- 建议：在 main 清单补
    `<uses-permission android:name="android.permission.BLUETOOTH" android:maxSdkVersion="30" />` 与
    `<uses-permission android:name="android.permission.BLUETOOTH_ADMIN" android:maxSdkVersion="30" />`；`BoardScanFailure.PERMISSION_DENIED` 文案按 API 分级（30 说定位权限）；Android 11 无法取到结果时检查 `LocationManager.isLocationEnabled()` 并给出「请开启定位服务」的独立状态。补一条 `BlePermissions`/清单联动断言（merged manifest 含两条 legacy 权限且 `maxSdkVersion=30`）。

### t0150_code_f0009 - 权限永久拒绝后无设置深链，选板/绑板入口在 App 内无恢复路径

- 严重度：minor
- 锚点：行为缺陷（权限流程死端，可用性）
- 位置：`src/app/src/bridge/java/com/aiou/agent/ui/bridge_home_activity.kt:61-71`（拒绝分支只写固定文案）、`:356-367`（重复 `launch(missing)`）；`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:168-179`、`:218-230` 同构
- 问题：用户第二次拒绝「附近设备」后，系统不再弹窗，`RequestMultiplePermissions` 回调立刻返回全 false，只把状态栏改成「请允许『附近设备』蓝牙扫描与连接权限后再绑板或选板。」；再次点击仍然瞬间回到同一文案，App 内没有「去应用权限设置」的入口。`MainActivity` 的同类回调已实现永久拒绝判定并调用 `ReadinessNavigator.buildBluetoothPermissionSettingsIntents`（`src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt:108-121`），两个新入口反而退回到不可操作状态。
- 建议：复用 `shouldShowRequestPermissionRationale` + `ReadinessNavigator.buildBluetoothPermissionSettingsIntents`，永久拒绝时提供「打开权限设置」动作；把该分支抽成与 `BlePermissions` 同层的共享门面，避免 bridge 与设置页各自复制一份回调逻辑。

### t0150_code_f0010 - 扫描失败原因把「无蓝牙硬件 / 权限被撤销」误报为「蓝牙未开启 / 启动失败」

- 严重度：minor
- 锚点：行为缺陷（错误信息不诚实，用户按提示操作也无法恢复）
- 位置：`src/app/src/main/java/com/aiou/agent/ui/board_scanner.kt:12-16`（枚举文案）、`:44-53`（`adapter == null` 与 `bluetoothLeScanner` 为空都归为两类既有原因）
- 问题：`adapterProvider() == null` 表示设备没有蓝牙适配器，却返回 `BLUETOOTH_OFF`「手机蓝牙未开启：请先打开蓝牙后重试。」；`adapter.bluetoothLeScanner` 在权限被运行期撤销时会抛 `SecurityException`，被 `runCatching{}.getOrNull()` 吞成 `START_FAILED`「请重试。」。Robolectric 用例本身已暴露这一语义错配：`src/app/src/test/java/com/aiou/agent/ui/open_api_settings_ui_test.kt:132-135` 注释写「无蓝牙适配器」，断言却要求「手机蓝牙未开启」。这两种状态用户都无法通过「打开蓝牙 / 重试」修复。
- 建议：补 `BLUETOOTH_UNAVAILABLE`（无适配器）与 `PERMISSION_DENIED`（`bluetoothLeScanner` 取用抛 `SecurityException` 时）两个分支；`board_scanner.kt:49-52` 区分 `SecurityException` 与其它异常；同步修正用例注释与期望。

## 结论

- 前轮 finding 复核（以当前冻结 diff 为准）：
    - `t0150_code_f0001`：**核心已修、Android 11 分支修不彻底**。`ui/ble_permissions.kt` 按 `Build.VERSION_CODES.S` 分组，`>=31` 返回 `BLUETOOTH_SCAN`/`BLUETOOTH_CONNECT`，`30` 返回 `ACCESS_FINE_LOCATION`；bridge 首屏与 standalone `AgentSettingsActivity` 均改用 `RequestMultiplePermissions`；main 清单补 `ACCESS_COARSE_LOCATION`/`ACCESS_FINE_LOCATION` 且 `maxSdkVersion=30`，bridge 合并清单已带 `neverForLocation` 的 `BLUETOOTH_SCAN`；`BoardBleScanner.scan` 把 `SecurityException`、蓝牙关闭、启动失败分流到 `BoardScanFailure`，不再静默空列表。真机（Android 16）复验路径成立（弹窗→授权→真实扫描→真实空结果）。但异步 `onScanFailed` 未接（f0007），且 API 30 缺 legacy 清单权限使新增回退失效（f0008），该 finding 未完全收敛。
    - `t0150_code_f0002`：**已消除**。`AiOuAccessibilityService.onServiceConnected` 中重复的 `status.update { connected = true }` 已删除，绑定态只由 `startStandaloneStandby()`（`AiOuAccessibilityService.kt:185-193`）与 else 分支 `SharingState(connected = true)`（`:84-88`）写入；单测先 `stopSharing()` 断言 false，再触发 `onServiceConnected` 断言 true，删除 else 分支赋值即转红（`stopSharing` 在 `instance = this` 之前执行，会把状态置 false），具备判别性。
    - `t0150_code_f0003`：**已消除**。`scripts/dev_meizu.sh:5-22` 按 `standalone|bridge` 解析 APK 路径、assemble 任务与 launcher（默认 standalone，bridge 启 `BridgeHomeActivity`），未知变体退出码 2；README 构建段落提供 `bash scripts/dev_meizu.sh bridge` 且步骤 1 走 standalone 路径。
    - `t0150_code_f0004`：**已消除**。`README.md` bridge 行现为 `/v1/tasks*`、`/v1/vlm-profiles*`、`/v1/voice/listen`、`/v1/voice/transcript`、`/v1/wake-words*`，与 `BridgeUnsupportedRoutes.matches`（`api_edition.kt:25-31`）及 spec 完全一致。
    - `t0150_code_f0005`：**已消除**。`build.gradle.kts:129-137` 改为 `androidComponents.onVariants { if (variant.productFlavors.any { it.second == "bridge" }) variant.packaging.dex.useLegacyPackaging.set(true) }`，作用域为 bridge 变体；本会话 `--rerun-tasks --no-build-cache` 重新打包后复核 zip：bridge Debug/Release 全部 dex 为 `Defl`，standalone Debug 全部 dex 为 `Stored`，证明不再误伤其它变体，且新变体不会因模块级开关被静默影响。
    - `t0150_code_f0006`：**已消除**。`grep -rn fromWireName src` 零命中，`api_edition.kt` 仅剩 `wireName` 与 `current()`。
- 本轮新发现：4 条（2 important / 2 minor）。
- 未进表的提示：
    - 文件过大（不进 finding 表）：`src/app/src/bridge/java/com/aiou/agent/ui/bridge_home_activity.kt` 446 行（新建即超 400 阈值）；`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt` 848 行（超 800，本 task 净增约 18 行）。均未直接造成可观测缺陷，建议后续拆分。
    - 圈复杂度：`OpenApiController.route` 为表驱动大 `when`（按规则排除）；`BridgeHomeActivity.renderReadiness` CC≈7、`BoardBleScanner.scan` CC≈8，未达 10/15 阈值。
    - 范围外观察：
        - bridge「后台保活」仍取决于 standalone 才写入的 `AutoRecoveryPreferences.isAutoStandbyPreferred`（默认 false），全新安装 bridge 不会自动 `startForeground`；AC-0003 文字只要求请求电池白名单与通知权限，故不判 AC 违规，但 blueprint 的「specialUse 前台保活」描述仍有落差（Round 1 已列，未新增）。
        - `src/app/src/main/java/com/aiou/agent/bridge/ble_gatt_transport.kt:62` 的 `BleDeviceDiscovery.startScan` 全仓无生产调用（grep 零命中），属既有死代码；本 diff 把清单 `BLUETOOTH_SCAN` 补齐后仍是死路径，建议后续清理。
        - `src/app/src/main/java/com/aiou/agent/api/open_api_endpoints.kt:30-34` 新增 `tun/tap/ppp` 过滤，属本 task 真机首屏地址修复的相邻改动（已补 `open_api_endpoints_test.kt`），同时影响 standalone 推荐地址展示；非 spec 偏离，不阻断。
        - 验证工具观察：本会话用 `:app:testBridgeDebugUnitTest :app:testStandaloneDebugUnitTest --rerun-tasks`（默认 `org.gradle.caching=true`）连续复现 `ClassNotFoundException`（仅发现 111/337 个用例，class 文件实际存在）；加 `--no-build-cache --no-parallel` 后两任务 638/628 全绿。属 Gradle 8.7 + Kotlin 增量/构建缓存的双变体测试任务兼容问题，非本 diff 代码缺陷，但会让「强制重跑」型复核误判，建议登记工具链 follow-up。
- 总体判断：Round 1 六条 code finding 的修复方向全部落地且主要路径已消除；但扫描失败处理仍缺 `onScanFailed`（f0007），API 30 权限清单缺 legacy Bluetooth 使新增回退成为死路（f0008），两处均属本 task 声称的「扫描失败诚实回显 / 按 API 分级授权」不变量未闭合，须修复后重审。
- 系统性 follow-up：AC-0005 绑板真机闭环已有 `t0155`（`bridge_home_board_bond_device_verify`，draft），引用成立；Gradle 构建缓存下双变体测试偶发 ClassNotFound 建议 follow-up 标题「Gradle 双变体测试任务在构建缓存下偶发 ClassNotFound」，slug 建议 `gradle_dual_variant_test_cache_flake`，非阻断。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。本会话 `--rerun-tasks --no-build-cache` 重跑 `:app:assembleBridgeDebug` / `:app:packageBridgeRelease` / `:app:assembleStandaloneDebug` 均 BUILD SUCCESSFUL；bridge Debug 8,331,194 B（7.95 MiB）、Release unsigned 6,770,001 B（6.46 MiB），`verify_apk_flavors.py` 对两产物全 PASS（体积 < 15 MiB、无 `assets/asr/`、无 `.so`、4MB 固件字节数/SHA 与清单一致、合并 Manifest 无 `RECORD_AUDIO`/`FOREGROUND_SERVICE_MICROPHONE`、无障碍服务仅 `specialUse`）；zip 直查无任何 `.so` 与 `assets/asr/` 条目。
- AC-0002：TICK-VALID，re_verified。本会话 `--rerun-tasks --no-build-cache --no-parallel` 重跑 `:app:testBridgeDebugUnitTest`（638 tests / 88 classes / 0 fail）与 `:app:testStandaloneDebugUnitTest`（628 tests / 86 classes / 0 fail）；`assembleStandaloneDebug` 与 `assembleBridgeDebug` 均成功；`packageBridgeDebug` 任务图只依赖 `verifyBridgeBundledFirmware`（`build.gradle.kts:268-271`），`verifyAsrAssets` 仅挂在 `packageStandalone*`（`:256-263`），bridge 源集不含 ASR assets/JNI，故打包不依赖离线模型。
- AC-0003：TICK-VALID，re_verified。`src/app/src/testBridge/java/com/aiou/agent/ui/bridge_home_ui_test.kt` 4 个用例在本轮 bridge 全量单测中实跑通过：启动生产 `BridgeHomeActivity`，断言设备身份/`http://` 推荐地址/三项就绪动作/电脑控制开关/风险拦截文案/硬急停，全树 EditText 仅两个身份字段且无「大模型/VLM/唤醒词/对话流」文案；改名与开关操作经 `LocalAgentStore` 落盘并保留 `vlmProfiles`/`activeVlmProfileId`/`hidToken`/`apiPort`。
- AC-0004：TICK-VALID，re_verified。代码复核 `OpenApiController` 在 `ROUTE_SPECS` 之前用 `BridgeUnsupportedRoutes.matches` 短路并返回 `501` + `UNSUPPORTED_IN_BRIDGE` + `edition`，`health()` 使用当前变体 `edition`；`BridgeApiEditionRoutingTest` 从 `ROUTE_SPECS` 派生矩阵并断言 4 条代表路由 + `/v1/voice/transcript` 的 501，`ApiEditionStandaloneRoutingTest` 在两个变体均断言 standalone 既有 200/202/404 行为与 `BuildConfig.FLAVOR` 一致；本轮全量单测通过。真机 `curl` 证据沿用 Round 1（本会话未重复起服务）。
- AC-0005：TICK-VALID，trust_prior。`task.md` 已勾选并附用户 2026-12-10 豁免说明（安装、无麦克风、一屏三步、电脑控制与 `edition=bridge` 已真机验证；绑板支路因控制板 USB 挂 Mac 抑制 BLE 广播豁免），`t0155`（status draft）已在 `spec 背景/完成条件` 明确承接该支路；本会话无法独立复验真机装包与局域网绑板，只能依赖该豁免记录与 `progress.md` 真机摘录。

coverage = 4/5

verdict: FAIL

## Round 3 (2026-12-10T11:46:26+08:00)

reviewed_scope: 038881eaec37b069

### t0150_code_f0011 - 扫描窗口内关闭定位服务或撤销扫描权限仍回显「未发现设备」

- 严重度：minor
- 锚点：行为缺陷（「扫描无法给出候选时必须如实回显原因」的不变量仍有一条残余路径）
- 位置：`src/app/src/main/java/com/aiou/agent/ui/board_scanner.kt:179-197`（`deliver()` 只复查适配器）、`:71`（`locationEnabledProvider` 默认 `{ true }`）
- 问题：`deliver()` 在 6 秒超时后只复查 `adapter == null` 与 `!adapter.isEnabled`，未复查 `locationEnabledProvider()` 与扫描权限。Android 11 用户在扫描窗口内从快捷开关关闭定位服务（或 Android 12+ 在系统设置撤销 `BLUETOOTH_SCAN`）时，扫描结果停止上报，超时后 `deliver()` 以空列表回调，`bridge_home_activity.kt:357-359` 与 `AgentSettingsActivity.kt:1032` 显示「未发现 AI Fei 设备：请让设备通电并保持配对窗开启后重试」，与 `board_scanner.kt:12` 声明的「不能伪装成未发现设备」不变量相悖。该路径需用户在 6 秒窗口内主动改系统状态，触发概率低，故判 minor。
- 建议：`deliver()` 在适配器检查后追加 `locationEnabledProvider()` 复查（false → `LOCATION_SERVICES_OFF`）；如能低成本读取，再复查扫描权限（`SecurityException`/DENIED → `PERMISSION_DENIED`）。或至少把 `BoardBleScanner` 的 `locationEnabledProvider` 默认值改为生产实现，避免未来调用方漏传时静默跳过。

## 结论

- 前轮 finding 复核（以当前冻结 diff 与实跑为准）：
    - `t0150_code_f0007`：**已消除**。`ScanCallback.onScanFailed` 已覆写并按 `SCAN_FAILED_*` 映射 `ALREADY_STARTED`/`REGISTRATION_FAILED`/`FEATURE_UNSUPPORTED`/`INTERNAL_ERROR`（`board_scanner.kt:129-132,207-212`），失败即 `fail()`（置空回调、`stop()` 移除 6 秒超时并停扫）；`failed` 标志保证 `start` 内同步 `onScanFailed` 后不再挂超时（`:119,146`）；`deliver()` 复查适配器状态（`:179-192`）；`BoardScanDriver` 接缝默认实现仍走 `startScan(null, settings, callback)`/`stopScan`（`:44-53`），生产行为不变；`scan(onFailure=…, onResult=…)` 的 `onFailure` 为必填，无 `{}` 默认值。`BoardScannerTest` 8 条用例实跑通过，锁定异步失败、扫描中蓝牙关闭、权限撤销、无硬件、无定位服务与「成功空结果仍回空列表」。
    - `t0150_code_f0008`：**已消除**。main 清单新增 `BLUETOOTH`/`BLUETOOTH_ADMIN` 且 `maxSdkVersion="30"`、`ACCESS_COARSE/FINE_LOCATION` `maxSdkVersion="30"`；`BlePermissions` 按 `Build.VERSION_CODES.S` 分组（API 30 → `ACCESS_FINE_LOCATION`，31+ → `BLUETOOTH_SCAN`/`BLUETOOTH_CONNECT`），`locationServicesEnabled` 仅在 API 30 读取 `LocationManager.isLocationEnabled`，bridge 与设置页均注入该 provider；本会话对真实 bridge Debug/Release 合并清单复核两条 legacy 权限带 `maxSdkVersion=30`、modern 权限齐全，`verify_apk_flavors.py` 对两产物 PASS。API 30 路径可成立：legacy 普通权限 + 精确定位运行时授权 + 定位服务检查齐全；API 31+ 未新增定位权限（`maxSdkVersion=30` 不适用），无权限回退。
    - `t0150_code_f0009`：**已消除**。bridge `bridge_home_activity.kt:72-81` 与设置页 `AgentSettingsActivity.kt:172-185` 在 `BlePermissions.permanentlyDenied` 为真时经 `ReadinessNavigator.launchWithFallback(buildBluetoothPermissionSettingsIntents(packageName))` 直达应用权限页并回填文案；两处复用同一 `BlePermissions` 门面，无复制分叉。
    - `t0150_code_f0010`：**已消除**。`BLUETOOTH_UNAVAILABLE`（无适配器）、`BLUETOOTH_OFF`、`PERMISSION_DENIED`（`bluetoothLeScanner` 取用或 `startScan` 抛 `SecurityException`）、`LOCATION_SERVICES_OFF`、`START_FAILED` 已分流且文案互不相同；`open_api_settings_ui_test.kt` 用例已改为授权 `BLUETOOTH_SCAN` 并断言「手机蓝牙未开启」，与 Robolectric 默认「有适配器但未启用」一致。
- 本轮新发现：1 条（0 critical / 0 important / 1 minor）。
- 未进表的提示：
    - 文件过大（不进 finding 表）：`src/app/src/bridge/java/com/aiou/agent/ui/bridge_home_activity.kt` 461 行（新建即超 400 阈值）；`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt` 约 848 行（超 800，本 task 净增约 15 行）。均未造成可观测缺陷，建议后续拆分。
    - 圈复杂度：`OpenApiController.route` 为表驱动大 `when`（排除）；`BridgeHomeActivity.renderReadiness` CC≈7、`BoardBleScanner.scan` CC≈9，未达 10/15 阈值。
    - 范围外观察（不阻断）：
        - `MainActivity.kt:98,485,544,855,965` 的板卡扫描/连接仍只申请 `BLUETOOTH_CONNECT`，未走 `BlePermissions.bonding()`；该路径早于本 diff 存在，本 task 未触及，但与本 task 修复的「扫描需 `BLUETOOTH_SCAN`」同源，建议后续并入共享门面。
        - `BleDeviceDiscovery.startScan`（`ble_gatt_transport.kt:62-80`）仍无生产调用（既有死代码）；本 task 补齐清单权限后仍是死路径。
        - `open_api_endpoints.kt:37-39` 新增 `tun`/`tap`/`ppp` 过滤属本 task 首屏地址修复的相邻改动，会排除 VPN 隧道地址；spec 只承诺「局域网推荐地址」，不判偏离，但 README 提及 VPN 场景，建议后续确认 VPN-only 访问时是否需保留隧道地址。
        - bridge「后台保活」仍依赖 standalone 才写入的 `AutoRecoveryPreferences.isAutoStandbyPreferred`（默认 false），全新安装 bridge 不会自动 `startForeground`；AC-0003 文字只要求请求电池白名单与通知权限，不判 AC 违规（Round 1/2 已列，未新增）。
- 总体判断：Round 2 两条 important（f0007/f0008）与两条 minor（f0009/f0010）均已在当前冻结 diff 上收敛；本会话独立复跑双变体单测（bridge 651 / standalone 638，0 失败）、重跑 `:app:assembleBridgeDebug` 与 `:app:packageBridgeRelease` 并对真实产物跑结构门禁全 PASS；仅余一条低概率的扫描中途状态变化残余（f0011，minor），不阻断。
- 系统性 follow-up：AC-0005 绑板真机闭环已有 `t0155`（`bridge_home_board_bond_device_verify`，draft），引用成立；Gradle 双变体测试在构建缓存下的偶发 `ClassNotFound` 建议 follow-up 标题「Gradle 双变体测试任务在构建缓存下偶发 ClassNotFound」，slug `gradle_dual_variant_test_cache_flake`，非阻断。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。本会话重跑 `:app:assembleBridgeDebug` 与 `:app:packageBridgeRelease`（BUILD SUCCESSFUL，`verifyBridgeDebugArtifacts`/`verifyBridgeReleaseArtifacts` 执行），对产物跑 `verify_apk_flavors.py`：bridge Debug 8,692,221 B（8.29 MiB）、Release unsigned 6,772,261 B（6.46 MiB），均 < 15 MiB；zip 内 `.so`/`assets/asr/` 计数为 0；合并 Manifest 无 `RECORD_AUDIO`/`FOREGROUND_SERVICE_MICROPHONE`、无障碍仅 `specialUse`、含 legacy 蓝牙双权限 `maxSdkVersion=30`；内置 `assets/firmware/firmware.bin` 785,648 B 与清单字节/SHA 一致。
- AC-0002：TICK-VALID，re_verified。本会话 `--offline --no-build-cache` 重跑 `:app:testBridgeDebugUnitTest`（651 tests / 0 fail）与 `:app:testStandaloneDebugUnitTest`（638 tests / 0 fail）；`assembleBridgeDebug` 与 `packageBridgeRelease` 成功；`--dry-run` 证明 `assembleBridgeDebug`/`packageBridgeRelease` 任务图不含 `verifyAsrAssets`，ASR 门禁仅挂在 `packageStandalone*`，bridge 源集无 ASR/JNI，故 bridge 打包不依赖离线模型。
- AC-0003：TICK-VALID，re_verified。`src/app/src/testBridge/java/com/aiou/agent/ui/bridge_home_ui_test.kt` 7 条用例在本轮 bridge 单测实跑通过：启动生产 `BridgeHomeActivity`，断言设备身份/`http://` 地址/无障碍/保活双分支/外设 USB+BLE 摘要与固件入口互斥/风险双分支/硬急停，全树 EditText 仅两个身份字段且无「大模型/VLM/唤醒词/对话流」文案；改名与开关经 `LocalAgentStore` 落盘并保留 `vlmProfiles`/`activeVlmProfileId`/`hidToken`/`apiPort`。
- AC-0004：TICK-VALID，re_verified。代码复核 `OpenApiController` 在 `ROUTE_SPECS` 前用 `BridgeUnsupportedRoutes.matches` 短路返回 `501` + `UNSUPPORTED_IN_BRIDGE` + `edition`，`health()` 取当前控制器 `edition.wireName`；`BridgeApiEditionRoutingTest` 6 条（含真实 socket 状态行）实跑通过，`ApiEditionStandaloneRoutingTest` 在 standalone 变体断言既有 200/202/404 行为不变；两变体全量单测通过。
- AC-0005：TICK-VALID，trust_prior。`task.md` 已勾选并附用户 2026-12-10 豁免说明（安装、无麦克风、一屏三步、电脑控制与 `edition=bridge` 已真机验证；绑板支路因控制板 USB 挂 Mac 抑制 BLE 广播豁免），由 `t0155`（draft）承接该支路；本会话无法独立复验真机装包与局域网绑板，只能依赖该豁免记录与 `progress.md` 真机摘录。

coverage = 4/5

verdict: PASS

## Round 4 (2026-12-10T12:29:16+08:00)

reviewed_scope: 8a4706807df37304

### 前轮 finding 复核（以当前冻结 diff 与实跑为准）

- `t0150_code_f0011`：**已消除**。`BoardBleScanner` 构造器新增必填 `context: Context`（`src/app/src/main/java/com/aiou/agent/ui/board_scanner.kt:65-79`）；`locationEnabledProvider` 默认值改为真实 `BlePermissions.locationServicesEnabled(context)`，`scanPermissionGrantedProvider` 默认值改为 `BlePermissions.missing(context, BlePermissions.scan()).isEmpty()`。两处默认 lambda 在每次调用时读取实时系统状态（默认参数只捕获 lambda，不在构造时求值），因此 `deliver()` 的窗口结束复查确实读的是当下状态，不是构造快照。`grep` 复核：bridge 首屏 `BoardBleScanner(this)`（`src/app/src/bridge/java/com/aiou/agent/ui/bridge_home_activity.kt:55`）与设置页 `BoardBleScanner(this)`（`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:230`）均不再手工注入 `locationEnabledProvider`；生产代码中无 `{ true }` / `{ false }` 静默默认。`blockedReason()`（`board_scanner.kt:206-211`）由启动与 6 秒超时两处共用，依次判 `BLUETOOTH_OFF` / `PERMISSION_DENIED` / `LOCATION_SERVICES_OFF`；`onScanFailed` 仍映射到 `ALREADY_STARTED`/`REGISTRATION_FAILED`/`FEATURE_UNSUPPORTED`/`INTERNAL_ERROR`（`:221-226`）。逐路径复核空结果：`scan()` 的无适配器、前置条件、`driverFactory` 异常、`driver==null`、`start` 异常全走 `fail()`；`deliver()` 在回调前复查适配器/蓝牙/权限/定位，任一不满足即 `fail()`；`fail()` 置空回调并 `stop()`。因此空候选列表只可能出现在「扫描真实跑完且确实无 `AI Fei-*` 设备」，不再伪装成「未发现设备」。本会话实跑 `BoardScannerTest`（13 条，含窗口内撤销 `BLUETOOTH_SCAN`、窗口内关闭定位、`onScanFailed` 异步失败、成功空结果仍回空列表）与 `BlePermissionsTest`（5 条）全绿，锁定该不变量。

- Round 1-2 修复复验（本轮重新核对，仍成立）：

    - `f0001`/`f0009`/`f0010`：`BlePermissions` 按 `Build.VERSION_CODES.S` 分组（API 30→`ACCESS_FINE_LOCATION`，31+→`BLUETOOTH_SCAN`/`BLUETOOTH_CONNECT`）；两屏共用同一门面，永久拒绝时经 `ReadinessNavigator.buildBluetoothPermissionSettingsIntents` 直达权限页（`bridge_home_activity.kt:70-79`、`AgentSettingsActivity.kt:178-185`）；失败原因已分流到独立枚举文案。
    - `f0002`：`AiOuAccessibilityService.onServiceConnected` 已无重复 `status.update { connected = true }`（`src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:78-90`），绑定态只由 `startStandaloneStandby()` 与 else 分支写入。
    - `f0003`：`scripts/dev_meizu.sh:6-23` 按 `standalone|bridge` 解析 APK 路径、assemble 任务与 launcher，未知变体退出码 2。
    - `f0004`：`README.md:36` 的 501 路由族与 `BridgeUnsupportedRoutes.matches`（`api_edition.kt:28-32`）一致。
    - `f0005`：`src/app/build.gradle.kts:131-137` 的 `useLegacyPackaging` 只在 `bridge` flavor 上开启。
    - `f0006`：`grep -rn fromWireName src` 零命中。
    - `f0007`/`f0008`：`onScanFailed` 已接；main 清单 `BLUETOOTH`/`BLUETOOTH_ADMIN` 带 `maxSdkVersion=30`，合并 bridge 清单实测含两条 legacy 权限与 `ACCESS_FINE/COARSE_LOCATION`（`maxSdkVersion=30`）、`BLUETOOTH_SCAN`（`neverForLocation`）、`BLUETOOTH_CONNECT`。

### 本轮新发现：0 条

扫描器状态机、权限矩阵、清单合并三面均未发现新的可观测缺陷：

- 状态机：重复 `scan()` 经首行 `stop()` 取消旧超时并停旧驱动；`onScanFailed` 在 `start()` 内同步触发时 `failed` 标志阻止再挂超时（`board_scanner.kt:123,150`）；`fail()` 统一置空回调并停扫，晚到的 `onScanFailed` 在成功交付后为 no-op。
- 权限矩阵：API 30 用精确定位 + legacy 普通蓝牙权限，API 31+ 用 `BLUETOOTH_SCAN`（`neverForLocation`）与 `BLUETOOTH_CONNECT`，两套组合与 `BlePermissions.scan()/connect()/bonding()` 完全对应。
- 清单合并：bridge 合并清单无 `RECORD_AUDIO` / `FOREGROUND_SERVICE_MICROPHONE`，无障碍服务 `foregroundServiceType="specialUse"`，且不再注册 `MainActivity` / `AgentSettingsActivity` / `RecordPermissionActivity`；`QrScanActivity` 仍保留。

### 未进表的提示

- 文件过大（不进 finding 表）：`src/app/src/bridge/java/com/aiou/agent/ui/bridge_home_activity.kt` 459 行（新建即超 400 阈值）；`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt` 848 行（超 800，本 task 净增约 15 行）。均未造成可观测缺陷。
- 圈复杂度：`OpenApiController.route` 为表驱动大 `when`（按规则排除）；`BridgeHomeActivity.renderReadiness` CC≈7、`BoardBleScanner.scan` CC≈9，未达 10/15 阈值。
- 工具链观察（非本 diff 缺陷）：本会话 `:app:testBridgeDebugUnitTest` 先用 `--tests` 过滤跑过一次后，全量重跑触发 Gradle `KryoException: Buffer underflow` / `Could not write XML test results`（`test-results` 二进制缓存损坏）。删除 `src/app/build/test-results` 并以 `--offline --no-build-cache --no-parallel --no-configuration-cache` 重跑后两变体全绿。与 Round 2 登记的「Gradle 双变体测试在构建缓存下偶发 ClassNotFound」同源，建议并入同一工具链 follow-up，非阻断。
- 范围外观察（沿用 Round 1-3，未新增）：bridge「后台保活」仍依赖 standalone 才写入的 `AutoRecoveryPreferences.isAutoStandbyPreferred`（默认 false），全新安装 bridge 不会自动 `startForeground`，与 blueprint 的「specialUse 前台保活」描述仍有落差；`MainActivity` 的板卡扫描仍只申请 `BLUETOOTH_CONNECT`；`BleDeviceDiscovery.startScan` 仍无生产调用。均不构成本轮 AC 违规。

### 结论

- 前轮 finding 复核：f0011 已消除；f0001~f0010 修复仍成立（见上）。
- 本轮新发现：0 条。
- 总体判断：f0011 的默认值已全部换成真实系统检查，启动与超时两处共用同一 `blockedReason`，所有无法给出候选的路径都走 `fail()` 回显真实原因；Round 1-3 修复未回退；本会话独立重跑双变体单测（bridge 656 / standalone 643，0 失败）、`:app:assembleBridgeDebug` 与 `:app:packageBridgeRelease` 并对真实产物跑结构门禁全 PASS，未发现新的 critical / important，判 PASS。
- 系统性 follow-up：AC-0005 绑板真机闭环已有 `t0155`（`bridge_home_board_bond_device_verify`，draft），引用成立；Gradle 双变体测试在构建缓存/结果缓存下的偶发 `ClassNotFound` / `Kryo Buffer underflow` 建议 follow-up 标题「Gradle 双变体测试任务在构建缓存下偶发 ClassNotFound」，slug `gradle_dual_variant_test_cache_flake`，非阻断。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。本会话重跑 `:app:assembleBridgeDebug` 与 `:app:packageBridgeRelease`（BUILD SUCCESSFUL，`verifyBridgeDebugArtifacts`/`verifyBridgeReleaseArtifacts` 执行）；对产物跑 `scripts/verify_apk_flavors.py`：bridge Debug 8,692,221 B（8.29 MiB）、Release unsigned 6,772,341 B（6.46 MiB），均 < 15 MiB；zip 内 `assets/asr/` 与 sherpa-onnx/onnxruntime `.so` 计数为 0；合并 Manifest 无 `RECORD_AUDIO`/`FOREGROUND_SERVICE_MICROPHONE`、无障碍服务仅 `specialUse`、含 legacy 蓝牙双权限 `maxSdkVersion=30` 与 `BLUETOOTH_SCAN`/`BLUETOOTH_CONNECT`；内置 `assets/firmware/firmware.bin` 785,648 B ≤ `0x1F0000` 且字节数/SHA-256 与清单一致。
- AC-0002：TICK-VALID，re_verified。本会话 `--offline --no-build-cache --no-parallel --no-configuration-cache` 重跑 `:app:testBridgeDebugUnitTest`（656 tests / 89 classes / 0 fail）与 `:app:testStandaloneDebugUnitTest`（643 tests / 87 classes / 0 fail）；`:app:assembleBridgeDebug` 成功且不依赖离线 ASR 模型（本 worktree 无 `src/standalone/assets/asr` 与 JNI，bridge 源集不含 ASR/JNI，`verifyAsrAssets` 只挂在 `packageStandalone*`）；standalone 构建产物沿用本 worktree 既有 `app-standalone-debug.apk`，standalone 的 ASR 门禁按 spec 仍需先拉取模型。
- AC-0003：TICK-VALID，re_verified。`src/app/src/testBridge/java/com/aiou/agent/ui/bridge_home_ui_test.kt` 7 条用例实跑通过：启动生产 `BridgeHomeActivity`，断言设备身份/`http://` 地址/无障碍/保活双向精确取值/外设 USB+BLE 摘要与固件入口互斥/风险双分支/硬急停；全树 EditText 仅 `etBridgeDeviceName`+`etBridgeDeviceGroup` 且无「大模型/VLM/唤醒词/对话流」文案；改名与开关经 `performClick()` 触发并断言 `LocalAgentStore` 落盘且保留 `vlmProfiles`/`activeVlmProfileId`/`hidToken`/`apiPort`。
- AC-0004：TICK-VALID，re_verified。代码复核 `OpenApiController` 在 `ROUTE_SPECS` 前用 `BridgeUnsupportedRoutes.matches` 短路返回 `501` + `UNSUPPORTED_IN_BRIDGE` + `edition`（`open_api_controller.kt:96-99,184-192`），`health()` 取 `edition.wireName`（`:205`）；`BridgeApiEditionRoutingTest` 6 条实跑通过（含从 `ROUTE_SPECS` 派生的 501 矩阵与真实 socket `HTTP/1.1 501 Not Implemented`），`ApiEditionStandaloneRoutingTest` 4 条与 `OpenApiServerTest` 35 条在 standalone 变体实跑通过，既有 200/202/404 行为不变。
- AC-0005：TICK-VALID，trust_prior。`task.md` 已勾选并附用户 2026-12-10 豁免说明（安装、无麦克风、一屏三步、电脑控制与 `edition=bridge` 已真机验证；绑板支路因控制板 USB 挂 Mac 抑制 BLE 广播豁免），由 `t0155`（draft）承接该支路；本会话无法独立复验真机装包与局域网绑板，只能依赖该豁免记录与 `progress.md` 真机摘录。

coverage = 4/5

verdict: PASS

## Round 5 (2026-12-10T13:05:35+08:00)

reviewed_scope: f5d1e2c94632422c

### 前轮 finding 复核（以当前冻结 diff 与实跑为准）

Round 4 零 finding，本轮抽检 f0001~f0011 未回退：

- `f0011`：`src/app/src/main/java/com/aiou/agent/ui/board_scanner.kt:65-79` 构造器仍必填 `context: Context`，`locationEnabledProvider`（`:74-76`）与 `scanPermissionGrantedProvider`（`:77-79`）默认读 `BlePermissions` 实时状态；`deliver()`（`:187-203`）与启动路径（`:103`）共用 `blockedReason()`（`:206-211`）；`onScanFailed` 四码映射仍在（`:221-226`）。两处生产入口仍只传 `context`（`src/app/src/bridge/java/com/aiou/agent/ui/bridge_home_activity.kt:55`、`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:230`），无手工注入 provider。
- `f0001`/`f0009`/`f0010`：`src/app/src/main/java/com/aiou/agent/ui/ble_permissions.kt:19-50` 的 API 30/31+ 权限分组、定位服务判定与分级文案未变；永久拒绝深链仍在（`bridge_home_activity.kt:70-79`、`AgentSettingsActivity.kt:178-185`）。
- `f0002`~`f0008`：`AiOuAccessibilityService` 重复绑定态广播仍已删除；`scripts/dev_meizu.sh` 变体路径、`README.md:36` 的 501 路由族、`src/app/build.gradle.kts` 的 bridge 限定 `useLegacyPackaging`、`fromWireName` 零命中、`onScanFailed` 接入与 legacy 蓝牙清单权限均无回退（本会话 `scripts/verify_apk_flavors.py` 复核 legacy 双权限 `maxSdkVersion=30` 仍 PASS）。

### 本轮新发现：0 条

### 增量范围确认（Round 4 → Round 5）

- 相对 `3ff87048381f5d1b5be315cdc37ae9222bd5f7b2` 的 41 个改动文件中，只有两个文件在 Round 4 报告之后被写过：`src/app/src/test/java/com/aiou/agent/ui/board_scanner_test.kt` 与 `src/app/src/main/java/com/aiou/agent/ui/board_scanner.kt`（mtime 12:37 / 12:39），其余改动的 mtime 均落在 `progress.md` 与两份 review 报告上。
- 测试侧增量恰为「1 行 import + 2 条用例」：`board_scanner_test.kt:9` 新增 `android.location.LocationManager` 导入，这使 Round 4 报告引用的测试行号整体 +1 且逐条对得上（如 `:219-241`→`:220-242`、`:243-254`→`:244-255`、`:256-267`→`:257-268`）；新增 `production default location provider reports guidance when system location services are off`（`:275-299`）与 `production default location provider allows scanning when system location services are on`（`:301-321`），两条均带 `@Config(sdk = [30])`、省略 `locationEnabledProvider` / `scanPermissionGrantedProvider`，只替换 `adapterProvider` 与 `driverFactory`。既有 13 条用例的断言与文案未改写、未删除。
- 生产侧内容与 Round 4 引证逐处一致：Round 4 测试侧报告写于 12:35，引用 `board_scanner.kt:74-76`、`:103`、`:140-148`、`:187-203`、`:206-211`，当前文件这五处行号与语义完全对齐，`scan`（`:90-154`）/`deliver`（`:187-203`）/`blockedReason`（`:206-211`）/`fail`（`:213-219`）/`mapScanFailure`（`:221-226`）的分支数未增减。mtime 晚于 Round 4 但内容与引证一致，未见新增/删除分支或语义漂移。
- 计数佐证：`BoardScannerTest` 13 → 15 例，`:app:testBridgeDebugUnitTest` 656 → 658 测试，增量恰为这 2 条；其它类计数与 Round 4 相同（`BridgeHomeUiTest` 7、`BridgeApiEditionRoutingTest` 6、`ApiEditionStandaloneRoutingTest` 4、`OpenApiServerTest` 35、`BlePermissionsTest` 5）。

### 新增用例是否触达生产默认

- `:277-299`：只覆盖 `adapterProvider`（启用态适配器）与 `driverFactory`（`RecordingDriver`），`locationEnabledProvider` 走构造器默认 → `BlePermissions.locationServicesEnabled(context)`；`BlePermissions.requiresLocationServices()` 在 SDK 30 为真，读 `LocationManager.isLocationEnabled`，`shadowOf(...).setLocationEnabled(false)` 使其返回 false，扫描启动即命中 `blockedReason()` 的 `LOCATION_SERVICES_OFF`。默认值若回退为 `{ true }`，该用例必红（`failure` 为 null、`delivered` 为空列表）。
- `:301-321`：同为默认 provider，`setLocationEnabled(true)` 后经 `scanTimeoutMs = 0L` + `idle()` 真实走到 `deliver()`，断言无失败且回空候选；默认值若回退为 `{ false }`，会误报 `LOCATION_SERVICES_OFF` 而转红，与上一条构成两态闭环。
- 本会话实跑 `TEST-com.aiou.agent.ui.BoardScannerTest.xml`：15 tests / 0 fail / 0 skip，两条新用例均在列。

### 未进表的提示

- 文件过大（与 Round 4 相同）：`src/app/src/bridge/java/com/aiou/agent/ui/bridge_home_activity.kt` 459 行（新建即超 400 阈值）；`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt` 848 行（超 800，本 task 净增约 15 行）。本轮无新增行数贡献，均未造成可观测缺陷。
- 圈复杂度：`OpenApiController.route` 为表驱动大 `when`（按规则排除）；`BridgeHomeActivity.renderReadiness` CC≈7、`BoardBleScanner.scan` CC≈9，未达 10/15 阈值，本轮未变。
- 测试层观察（非本轴 finding，留待 test reviewer 判定）：新增 off 用例第三条断言为析取式 `driver.callback == null || driver.stopped`（`board_scanner_test.kt:298`），本路径由启动前置检查拦截、首分支成立；Round 4 曾以同类析取式要求拆分断言，此处仅提示，不重复出 finding。
- 工具链观察（非本 diff 缺陷，本轮复现）：`--rerun-tasks --no-build-cache --no-parallel --no-configuration-cache` 重跑双变体单测先触发既有 `Could not write XML test results for …`；删除 `src/app/build/test-results` + `reports/tests` + `tmp` 后仍报 `FileNotFoundException: …/binary/output.bin.idx`，需 `gradlew --stop` 停守护进程再跑才恢复。与 Round 2/4 登记的同类问题同源，建议并入同一工具链 follow-up，非阻断。
- 范围外观察（沿用 Round 1-4，未新增）：bridge「后台保活」仍依赖 standalone 才写入的 `AutoRecoveryPreferences.isAutoStandbyPreferred`（默认 false）；`MainActivity` 板卡扫描仍只申请 `BLUETOOTH_CONNECT`；`BleDeviceDiscovery.startScan`（`src/app/src/main/java/com/aiou/agent/bridge/ble_gatt_transport.kt:62`）仍无生产调用。均不构成本轮 AC 违规。

### 结论

- 前轮 finding 复核：Round 4 零 finding，f0001~f0011 抽检未回退。
- 本轮新发现：0 条。
- 总体判断：增量仅「+1 import、+2 条 sdk 30 用例」的测试补充，生产代码内容与 Round 4 引证逐处一致；两条新用例省略 provider 注入、由 `ShadowLocationManager` 两态驱动生产默认 `BlePermissions.locationServicesEnabled(context)`，回退恒真/恒假即转红；本会话独立重跑双变体单测（bridge 658 / standalone 645，0 fail / 0 skip）、`:app:assembleBridgeDebug`（含 `verifyBridgeDebugArtifacts`）、`scripts/verify_apk_flavors.py` 对 bridge Debug/Release 全 PASS、`pytest tests/unit -q` 467 passed，AC-0001~AC-0004 均可独立复验，未发现新的 critical / important，判 PASS。
- 系统性 follow-up：AC-0005 绑板真机闭环已有 `t0155`（`bridge_home_board_bond_device_verify`，draft），引用成立；Gradle 双变体测试在构建缓存/结果缓存下的偶发 ClassNotFound / Kryo Buffer underflow / `output.bin.idx` 缺失建议 follow-up 标题「Gradle 双变体测试任务在构建缓存下偶发 ClassNotFound」，slug `gradle_dual_variant_test_cache_flake`，非阻断。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。本会话重跑 `:app:assembleBridgeDebug`（BUILD SUCCESSFUL，`verifyBridgeBundledFirmware` / `verifyBridgeDebugArtifacts` 执行）并以 `--dry-run` 确认任务图不含 `verifyAsrAssets`；对现有 bridge 产物重跑 `scripts/verify_apk_flavors.py`：Debug 8,692,221 B（8.29 MiB）、Release unsigned 6,772,341 B（6.46 MiB）全 PASS（< 15 MiB、无 `assets/asr/`、无 sherpa-onnx/onnxruntime JNI、内置固件 785,648 B ≤ 2,031,616 且字节数/SHA 与清单一致、合并 Manifest 无 `RECORD_AUDIO`/`FOREGROUND_SERVICE_MICROPHONE`、无障碍仅 `specialUse`、legacy 蓝牙双权限 `maxSdkVersion=30` 且声明 `BLUETOOTH_SCAN`/`BLUETOOTH_CONNECT`）。
- AC-0002：TICK-VALID，re_verified。本会话删除损坏的 test-results 后真实重跑 `:app:testBridgeDebugUnitTest`（658 tests / 89 classes / 0 fail / 0 skip）与 `:app:testStandaloneDebugUnitTest`（645 tests / 87 classes / 0 fail / 0 skip），`pytest tests/unit -q` 467 passed；`assembleBridgeDebug` 成功且 bridge APK 零 `.so`/零 `assets/asr/`，打包不依赖离线 ASR 模型；standalone 构建产物沿用本 worktree 既有 `app-standalone-debug.apk`（133,316,718 B），standalone 的 ASR 门禁按 spec 仍需先拉取模型。
- AC-0003：TICK-VALID，re_verified。`src/app/src/testBridge/java/com/aiou/agent/ui/bridge_home_ui_test.kt` 7 条在本轮 bridge 全量单测中实跑通过（7 tests / 0 fail）：启动生产 `BridgeHomeActivity`，断言身份回填、`http://` 推荐地址、无障碍/保活双分支/外设 USB+BLE 摘要与固件入口双向互斥/风险双分支/硬急停；全树 EditText 仅两个身份字段且无「大模型/VLM/唤醒词/对话流」文案；改名与开关经 `performClick()` 触发并断言 `LocalAgentStore` 落盘且保留 `vlmProfiles`/`activeVlmProfileId`/`hidToken`/`apiPort`。
- AC-0004：TICK-VALID，re_verified。代码复核 `OpenApiController` 仍在 `ROUTE_SPECS` 前用 `BridgeUnsupportedRoutes.matches` 短路返回 `501` + `UNSUPPORTED_IN_BRIDGE` + `edition`（`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:96-99,184-192`），`health()` 取 `edition.wireName`（`:205`）；本轮实跑 `BridgeApiEditionRoutingTest` 6 tests / 0 fail（含 `ROUTE_SPECS` 派生 501 矩阵与真实 socket `HTTP/1.1 501 Not Implemented`）、`ApiEditionStandaloneRoutingTest` 4 tests / 0 fail、`OpenApiServerTest` 35 tests / 0 fail，standalone 既有 200/202/404 行为不变。
- AC-0005：TICK-VALID，trust_prior。`task.md` 已勾选并附用户 2026-12-10 豁免说明（安装、无麦克风、一屏三步、电脑控制与 `edition=bridge` 已真机验证；绑板支路因控制板 USB 挂 Mac 抑制 BLE 广播豁免），由 `t0155`（draft）承接该支路；本会话无法独立复验真机装包与局域网绑板，只能依赖该豁免记录与 `progress.md` 真机摘录。

coverage = 4/5

verdict: PASS

### Round 5 收尾复核（修正版）

reviewed_scope: 9eb017be9afe6b6a

- `docs/blueprint/architecture.md` 已从 md_format 破坏态恢复：把当前行内 `\|` 还原为 `|` 后与恢复前的完整暂存内容（blob `60bb66a`）逐字节一致，「源集」「权限」两行、`tools:node="remove"` 段、蓝牙双栈说明、固件与 APK 体积行全部在位，唯一差异即 `\|` 转义；`md_format --check` 报「格式一致」。
- 其余相对 Round 5 报告的差异仅列表缩进与空行：`task.md` 的 AC-0001～AC-0005 正文/勾选/`[deploy]` 标记未变，`progress.md` 22 行处置表仍全为「已修」，证据数值（bridge 658 / standalone 645 tests、`pytest` 467 passed）与 coverage 4/5 未变，`src/` `tests/` `scripts/` 无改动；verdict 维持 PASS。
