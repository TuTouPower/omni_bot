---
tid: "t0150"
slug: "bridge_standalone_flavors_and_minimal_ui"
title: "Gradle bridge/standalone 双变体隔离、轻量打包与极简受控首屏"
kind: "entry"
created_at: "2026-12-10T00:46:37+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0150_bridge_standalone_flavors_and_minimal_ui"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "3ff87048381f5d1b5be315cdc37ae9222bd5f7b2"
spec_source_sha: "7f4aad826040f00fa6d517f6314f3ca6425731cf"
depends_on: "t0145"
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

### 变体与资产边界

- `src/app/build.gradle.kts` 新增单一 `edition` flavor 维度：`bridge` / `standalone`。`BuildConfig.EDITION` 作为运行期版本身份；两变体共享 `applicationId=com.aiou.agent`、`versionCode=3`、`versionName=0.3.0`。
- 资产物理隔离改为源集归属：离线 ASR 模型与 sherpa-onnx/onnxruntime JNI 移入 `src/standalone/assets/asr` 与 `src/standalone/jniLibs/arm64-v8a`；16MB 带麦固件在 `src/standalone/assets/firmware`，bridge 的 t0144 无麦 4MB 固件在 `src/bridge/assets/firmware`。`scripts/fetch_asr_models.py` 与根 `.gitignore` 同步新路径，生成资产仍不入库。
- `verifyAsrAssets` 只挂在 `packageStandaloneDebug/Release`；`verifyStandaloneBundledFirmware`（`--flash-size 16M`）与 `verifyBridgeBundledFirmware`（`--flash-size 4M`）分别校验各自资产。bridge 打包后由 `scripts/verify_apk_flavors.py` 复核真实 APK zip、合并 Manifest、体积与固件清单；standalone Debug 也反向复核 ASR/JNI/麦克风权限仍在。
- 4MB 固件实测：`./src/firmware/build.sh --generic-4m` 产出 `build/unified_4m/hid_bridge.ino.bin` 785648 字节，`sync_firmware_asset.py --flash-size 4M` 生成 bridge 资产；`0x1F0000` 单槽上限校验通过。
- Release 签名只从 `OMNI_RELEASE_STORE_* / OMNI_RELEASE_KEY_*` 环境变量或 `local.properties` 的 `omni.release.*` 注入；缺项时打印明确诊断并产出 unsigned APK，未硬编码任何密钥。

### bridge 一屏首屏

- 新增 `src/bridge/java/com/aiou/agent/ui/BridgeHomeActivity.kt` 与 `activity_bridge_home.xml`，作为 bridge 唯一 launcher。bridge Manifest 用 `tools:node="remove"` 移除 `MainActivity`、`AgentSettingsActivity`、`RecordPermissionActivity` 以及 `RECORD_AUDIO` / `FOREGROUND_SERVICE_MICROPHONE`，无障碍服务类型 `tools:replace` 为仅 `specialUse`。
- 首屏三段：① 设备名/分组可编辑并 `updateConfig` 字段增量落盘、展示 `device_id` 与 `OpenApiEndpoints` 推荐 `http://<IP>:<port>`；② 无障碍（开启/一键自愈）、后台保活（电池优化 + 通知）、外设（USB 有线直连 / 蓝牙广播名尾号 / 未连扫码绑板 + RSSI 选板 + 内置固件升级）；③ 电脑控制开关、`risk_guard_enabled` 只读提示、全局红色硬急停。无聊天输入框、VLM 配置与唤醒词入口。
- 同 `applicationId` 快照往返：bridge 保存只经 `LocalAgentStore.updateConfig` 增量写设备身份、`apiEnabled` 等目标字段；Robolectric 测试证明改名字与切换开关后 `vlmProfiles` / `activeVlmProfileId` / `hidToken` / `apiPort` 原样保留。
- 真机验证中发现 `OpenApiEndpoints` 会把 VPN `tun0` 的 `172.19.0.1` 当成推荐地址，导致首屏显示不可达地址；已在接口过滤中补充 `tun` / `tap` / `ppp` 并扩展单测。修复后首屏显示 `http://192.168.31.78:8765`。

### 变体 API 门禁

- 新增 `ApiEdition` 与 `BridgeUnsupportedRoutes`：`bridge` 在路由表解析前拦截 `/v1/tasks*`、`/v1/vlm-profiles*`、`/v1/voice/listen`、`/v1/voice/transcript`、`/v1/wake-words*`，返回 `501`、`error_code=UNSUPPORTED_IN_BRIDGE` 与 `edition=bridge`；`GET /v1/health` 显式使用当前版本 `edition`。其余观测、原子动作、外设、`/v1/speech`、设置与运行日志路由保持可用。生产 `OpenApiServiceHost` 与 `StandaloneOpenApiRuntime.deviceJson` / mDNS TXT 均改用当前变体身份。
- 共享 `OpenApiServerTest` 显式使用 `ApiEdition.STANDALONE` 以继续验证 standalone 既有语义；bridge 路由矩阵与 standalone 回归分别由 `src/testBridge` 与共享单测锁定。

### 其他必要修正

- `SharingNotification` 不再直接引用 `MainActivity`（bridge 未注册该类），改用当前变体 launcher Intent。
- `AiOuAccessibilityService.onServiceConnected` 的绑定态只由两个既有分支（`startStandaloneStandby()` 与 `SharingState(connected = true)`）权威写入；早期新增的重复 `status.update { connected = true }` 已删除。单测改为先 `stopSharing()` 落到未绑定，再断言连接后 `connected=true`，缺失分支赋值即失败。

### Round 1 返工（2026-12-10）

- code f0001（important）：新增 `src/app/src/main/java/com/aiou/agent/ui/ble_permissions.kt`，把「扫描」与「连接」拆成两组运行时权限（SDK≥31：`BLUETOOTH_SCAN` + `BLUETOOTH_CONNECT`；SDK 30：`ACCESS_FINE_LOCATION`）。`BridgeHomeActivity` 由 `RequestPermission` 改为 `RequestMultiplePermissions`，扫码绑板只要连接权限，选板扫描申请扫描+连接。`BoardBleScanner.scan` 增加 `onFailure(BoardScanFailure)`，`SecurityException`、蓝牙关闭、扫描启动失败均回显真实原因，不再被 `runCatching{}.isSuccess` 吞成空列表。主清单补 API 30 的 `ACCESS_FINE_LOCATION` + `ACCESS_COARSE_LOCATION`（`maxSdkVersion=30`）；bridge 清单注明继承。standalone `AgentSettingsActivity` 的同源缺陷（历史遗留，同样只申请 `BLUETOOTH_CONNECT`）一并修复。
- code f0002（minor）：删除 `onServiceConnected` 里重复的 `status.update { connected = true }` 与失实注释，绑定态回归两个权威分支；`MicrophoneForegroundServiceTypeTest` 改为先 `stopSharing()` 断言未绑定、连接后断言已绑定，删除分支赋值即转红。
- code f0003（minor）：`scripts/dev_meizu.sh` 按变体解析 APK 路径与 launcher（默认 `standalone`，`bridge` 参数启动 `BridgeHomeActivity`），README 增加 `bash scripts/dev_meizu.sh bridge`。
- code f0004（minor）：README 的 bridge 501 范围改为 `/v1/voice/listen`、`/v1/voice/transcript` 两条具体路径，与实现一致。
- code f0005（minor）：`dex.useLegacyPackaging` 从模块级移到 `androidComponents.onVariants`，仅 `bridge` 变体开启；实测 bridge dex 仍 `Defl:N`，standalone dex 回到 `Stored`（AGP 默认）。
- code f0006（minor）：删除无调用的 `ApiEdition.fromWireName`，未知值不再静默落到 standalone。
- test f0001～f0006：首屏补设备名/分组回填断言；三项就绪与风险拦截锁定精确文案并覆盖 `risk_guard_enabled` 双分支；501 矩阵改从 `ROUTE_SPECS` 派生并断言字面量 `UNSUPPORTED_IN_BRIDGE`；共享用例新增 `BuildConfig.FLAVOR == ApiEdition.current().wireName`；bridge 变体起真实 socket 断言 `HTTP/1.1 501 Not Implemented`；pytest 新增真实 zip/合并 Manifest 选路用例与真实产物联动用例。旧用例 `candidate fallback reports no device when bluetooth is unavailable` 的语义（把扫描失败当空列表）已被本次真因回显取代，整体替换为 `candidate fallback surfaces a real scan failure when bluetooth is unavailable`，并在本段记录删除理由。

### Round 2 返工（2026-12-10）

- code f0007（important）：`ScanCallback` 补 `onScanFailed`，按 `SCAN_FAILED_*` 映射 `ALREADY_STARTED` / `REGISTRATION_FAILED` / `INTERNAL_ERROR` / `FEATURE_UNSUPPORTED`，失败立即停扫并取消 6 秒超时；`BoardBleScanner` 抽出 `BoardScanDriver` 接缝（生产 `BluetoothLeScanner`，测试注入以触发异步失败），`scan` 的 `onFailure` 改为必填参数；扫描窗口结束时复查 `adapter.isEnabled`，区分「扫描成功但无设备」与「扫描期间蓝牙关闭」。
- code f0008（important）：main 清单补 `BLUETOOTH` / `BLUETOOTH_ADMIN`（`maxSdkVersion=30`）；`BlePermissions` 增加 `scanPermissionLabel` / `deniedMessage`（API 30 指「精确定位」、31+ 指「附近设备」）与 `locationServicesEnabled`，扫描前在 API 30 检查系统定位服务，关闭时回 `LOCATION_SERVICES_OFF` 并给出开启指引；`verify_apk_flavors.py` 对两变体合并清单断言两条 legacy 蓝牙权限 `maxSdkVersion=30` 且声明 `BLUETOOTH_SCAN` / `BLUETOOTH_CONNECT`。
- code f0009（minor）：bridge 首屏与设置页的权限拒绝回调判定 `permanentlyDenied`，永久拒绝时经 `ReadinessNavigator.buildBluetoothPermissionSettingsIntents` 深链应用权限设置（与 `MainActivity` 一致）；非永久拒绝保留 API 分级提示。
- code f0010（minor）：新增 `BLUETOOTH_UNAVAILABLE`（无适配器）与 `PERMISSION_DENIED`（`bluetoothLeScanner`/`startScan` 抛 `SecurityException`）归因，`START_FAILED` 只留给其它启动异常，文案按原因区分。
- test f0002 残留：保活断言从两态正则改为双向精确文案，用 `ShadowPowerManager` / `ShadowNotificationManager` 注入「已加入白名单 ｜ 已允许」与「未加入白名单 ｜ 未允许」。
- test f0007：新增 `BoardScannerTest` 8 例（异步失败、错误码映射、扫描中蓝牙关闭、真实空结果、无适配器、蓝牙关闭、权限撤销、Android 11 定位服务关闭）；`BridgeHomeUiTest` 新增 USB/BLE 已连分支（`USB 有线直连 · …`、`蓝牙已连接 · 3F2A · 板广播名 AI Fei-3F2A`、尾号超长回退完整名）与固件升级按钮可见 / 配对行动区 `GONE`。
- 工具链：按复核提示统一用 `--no-build-cache --no-parallel` 重跑 Gradle 门禁，未再复现 `--rerun-tasks` 下的 `ClassNotFoundException`。

### Round 3 返工（2026-12-10）

- code f0011（minor）：`BoardBleScanner` 构造函数改为必需 `Context`，`locationEnabledProvider` 默认值从 `{ true }` 改为生产实现 `BlePermissions.locationServicesEnabled(context)`，扫描权限默认取 `BlePermissions.missing(context, BlePermissions.scan())`；启动与 6 秒窗口结束共用 `blockedReason()`，`deliver()` 在回传空结果前复查适配器/蓝牙开关/扫描权限/定位服务，窗口内关闭定位或撤销 `BLUETOOTH_SCAN` 分别归因 `LOCATION_SERVICES_OFF` / `PERMISSION_DENIED`。bridge 首屏与设置页删除手工注入的定位 provider，不再依赖调用方记得传参。
- test f0008（minor）：未连接用例改为断言配对行动区 `VISIBLE` 且 `btnBridgeFirmwareUpgrade` `GONE`，互斥锁成双向。变异验证：生产改为无条件 `VISIBLE` 后该用例转红（其余 6 例仍绿）。
- test f0009（minor）：`BoardScannerTest` 补 `START_FAILED` 归因（`driverFactory` 返回 null、抛非 `SecurityException` 异常），并新增启动前缺扫描权限、扫描窗口内撤销权限、Android 11 窗口内关闭定位服务三条用例，9 个枚举值全部有用例触达。变异验证：把 `deliver()` 的权限/定位复查删回只查适配器后，两条窗口内用例转红。

### Round 4 返工（2026-12-10）

- test f0010（minor）：`BoardScannerTest` 新增两条 `@Config(sdk = [30])` 用例，只注入 `adapterProvider` / `driverFactory`，省略 `locationEnabledProvider`，用 `ShadowLocationManager` 两态驱动生产默认接线 `BlePermissions.locationServicesEnabled(context)`：`production default location provider reports guidance when system location services are off` 断言 `LOCATION_SERVICES_OFF` 且 `delivered == null`、`driver.callback == null || driver.stopped`；`production default location provider allows scanning when system location services are on` 断言无 `failure` 且回传空候选列表。既有 13 例保留，仍走显式注入 provider。变异验证：把生产默认值改回 `{ true }` 后只有 off 用例转红（`15 tests completed, 1 failed`，其余 14 例仍绿），恢复后双变体各 15 例全绿。

### 测试与构建

- `pytest tests/unit -q`：467 passed（`test_verify_apk_flavors.py` 8 个用例：5 个判定分支（含 legacy 蓝牙权限缺失/未限版本/缺 `BLUETOOTH_SCAN` 三个失败方向）+ 2 个真实 zip/合并 Manifest 选路 + 1 个真实产物联动）。
- `:app:testBridgeDebugUnitTest`：658 tests / 89 classes，0 fail；`:app:testStandaloneDebugUnitTest`：645 tests / 87 classes，0 fail。Round 2 新增 `BoardScannerTest`（8，两变体共享）与 `BridgeHomeUiTest`（4→7：保活双向精确文案、USB/BLE 已连分支）、`BlePermissionsTest`（3→5：API 分级文案与定位服务）；Round 3 追加 `BoardScannerTest` 5 例（`START_FAILED` 两条、启动前缺权限、窗口内撤销权限、窗口内关闭定位），Round 4 再追加 2 例（sdk 30 生产默认定位 provider 两态），共 15 例。
- `:testapp:testDebugUnitTest` 19 tests 通过；`pytest .repo_template/tests -q -m contract`：416 passed, 1 skipped。
- `:app:lintBridgeDebug` 与 `:app:lintStandaloneDebug` 通过（无 error）。
- 产物：bridge Debug `8692221` 字节（8.29 MiB）、bridge Release unsigned `6772341` 字节（6.46 MiB）、standalone Debug `133316718` 字节（127.14 MiB）。`verifyBridgeDebugArtifacts` / `verifyBridgeReleaseArtifacts` / `verifyStandaloneDebugArtifacts` 与两个 `verify*BundledFirmware` 全 PASS，包含 legacy/modern 蓝牙权限断言。
- Gradle 重跑组合（单次 `--no-build-cache --no-parallel`）：两个单测任务 + 两个 lint + 两个 assemble + `packageBridgeRelease` + 三个 artifacts 校验 + 两个固件校验，BUILD SUCCESSFUL（3m16s）。
- 将 standalone ASR/JNI 目录临时移出后执行 `:app:assembleBridgeDebug --rerun-tasks` 仍成功（结构门禁全 PASS），证明 bridge 打包不依赖离线 ASR 模型。
- Round 3 门禁复跑（2026-12-10T12:09）：删除 `build/test-results/test*UnitTest` 后重跑完整 `test_cmd` 任务图，BUILD SUCCESSFUL（3m09s），双变体单测 656/643 条从零执行，lint 与三个 APK 结构门禁全 PASS。

### 真机证据（魅族 20，192.168.31.78:38643）

- 同 `applicationId` `adb install -r app-bridge-debug.apk` 成功；首次覆盖安装前后 `no_backup/agent_state.enc` SHA-256 均为 `64ffd247e566047eaf78af75ffcca5468d190bd6b6b24ed65dbcc6997ed045cd`；多次真机交互（开关开关、设备身份读取）后最终再覆盖安装，安装前后均为 `2eae2d28b5682af1b3f772e200ee17048953ae05e456f7137897e291e829bc0e`，证明安装本身不清空加密快照。

- `dumpsys package` requested permissions 无 `RECORD_AUDIO`、无 `FOREGROUND_SERVICE_MICROPHONE`；launcher 解析为 `com.aiou.agent/.ui.BridgeHomeActivity`。合并 Manifest 权限差异见 blueprint/testing 与架构表。

- 首屏实测展示设备名 `MEIZU20-96E3`、`device_id`、`http://192.168.31.78:8765`、三项前置、风险拦截已开启文案与硬急停；`uiautomator` 树中无聊天输入框、无 VLM/唤醒词入口。

- 首屏开关关闭后 `curl /v1/health` 连接失败，重新开启后返回：
    `{"ok":true,"edition":"bridge","device_id":"1b538e483da5da4a3cbdc1b23c1b96e3","device_name":"MEIZU20-96E3","peripheral_link":"none","peripheral_connected":false}`。

- 无障碍：`dumpsys accessibility` 能出现 `Bound services:{Service[label=欧宝画面采集...]}` 且前台服务类型为 `0x40000000`（`specialUse`）；该机无障碍服务在 `uiautomator` 轮询窗口内会被拆绑，首屏状态随之在「已绑定/未绑定」间切换（review 已定性为测量手段导致，非本 diff 缺陷）。

- Round 1 扫描授权真机复验（2026-12-10T10:45，`192.168.31.78:38643`，`ro.build.version.sdk=36`）：重装 bridge Debug 后 `dumpsys package` 请求权限含 `BLUETOOTH_SCAN`（`granted=false`），无 `RECORD_AUDIO`/`FOREGROUND_SERVICE_MICROPHONE`。点击「选板连接」弹出系统弹窗「允许“欧宝”扫描附近的设备?」，允许后 `BLUETOOTH_SCAN: granted=true`（`USER_SET`）并实际执行扫描，状态栏回显「未发现 AI Fei 设备：请让设备通电并保持配对窗开启后重试。」——是扫描成功后的真实空结果，不再是吞掉 `SecurityException` 的静默空列表（验收板 USB 挂 Mac，BLE 广播被抑制）。验证后已 `pm revoke BLUETOOTH_SCAN` 还原为用户原状态。

- 同次复验：电脑控制开关关闭后 `curl /v1/health` 无响应（000），再开启后返回 `"edition":"bridge"`、`"peripheral_connected":false`；`POST /v1/tasks` 返回 `501`。一屏内容仍为设备身份/三项就绪/电脑控制与硬急停，无聊天、VLM 或唤醒词入口。

- Round 2 真机复验（2026-12-10T11:36，`192.168.31.78:38643`，`ro.build.version.sdk=36`）：`adb install -r` 新 bridge Debug APK 成功，安装前后 `no_backup/agent_state.enc` SHA-256 均为 `1127fc79…a96d`；`dumpsys package` 请求权限无 `RECORD_AUDIO`/`FOREGROUND_SERVICE_MICROPHONE`，launcher 为 `com.aiou.agent/.ui.BridgeHomeActivity`。首屏一屏内容齐全（身份、`http://192.168.31.78:8765`、三项前置、电脑控制开关、风险拦截、全局硬急停），无聊天输入框/VLM/唤醒词入口。

- 扫描异步失败路径复验：重启 App 后 `BLUETOOTH_SCAN: granted=false`；点击「选板连接」弹出系统弹窗「允许“欧宝”扫描附近的设备?」，允许后权限变 `granted=true`，8 秒后状态栏回显「未发现 AI Fei 设备：请让设备通电并保持配对窗开启后重试。」——是扫描成功后的真实空结果（板 BLE 被 USB 抑制），不是 `onScanFailed` 的失败文案。验证后 `pm revoke BLUETOOTH_SCAN` 还原为 `granted=false`（用户原状态）。

- 电脑控制复验：关闭后 `curl /v1/health` 返回 000，界面显示「电脑控制未开启」；再开启后 `curl` 返回 `"edition":"bridge"`、`"peripheral_link":"none"`，`POST /v1/tasks` 返回 `501`；开关恢复原「开启」状态。开关往返写入使 `agent_state.enc` 变为 `2dbf50b1…`（加密随机化，属预期）。

- 观察：同 `applicationId` 覆盖安装触发 `ACTION_MY_PACKAGE_REPLACED` 静默自愈，既有 `isAutoStandbyPreferred` 偏好下无障碍服务被重新登记（首屏显示「已登记但未绑定」）；未手动改动系统无障碍/输入法/蓝牙开关。

- Round 3 真机复验（2026-12-10T12:04，`192.168.31.78:38643`，`ro.build.version.sdk=36`）：`adb install -r` 新 bridge Debug APK 成功，安装前后 `no_backup/agent_state.enc` SHA-256 均为 `2dbf50b1f124c79a74a0e5f9ec107801691dacab98b15bb317578fc06426ebf2`；`dumpsys package` 请求权限无 `RECORD_AUDIO`/`FOREGROUND_SERVICE_MICROPHONE`，`BLUETOOTH_SCAN: granted=false`（与安装前一致）。

- 一屏内容：`uiautomator` 树依次出现标题「欧宝 · 电脑控制端」、设备身份（`MEIZU20-96E3`）、`device_id`、`http://192.168.31.78:8765`、「电脑控制已开启」、三项前置（无障碍/后台保活/外设）、「扫码绑板」「选板连接」、电脑控制开关、风险拦截已开启文案与「全局硬急停」；树中无 `btnBridgeFirmwareUpgrade`（未连接分支为 `GONE`）、无聊天输入框、无 VLM/唤醒词入口。

- 扫描流复验：`BLUETOOTH_SCAN: granted=false` 时点击「选板连接」弹出系统弹窗「允许“欧宝”扫描附近的设备?」，允许后 `granted=true`（`USER_SET`），8 秒后状态栏回显「未发现 AI Fei 设备：请让设备通电并保持配对窗开启后重试。」——扫描成功后的真实空结果（板 BLE 被 USB 抑制）；验证后 `pm revoke BLUETOOTH_SCAN` 还原 `granted=false`。

- 窗口内复查的观测边界：再次点击「选板连接」后 1 秒 `pm revoke BLUETOOTH_SCAN`，系统撤销运行期权限直接杀掉应用进程（界面退回桌面），无法在真机上观察到 `PERMISSION_DENIED` 文案；该路径由 `BoardScannerTest` 的两条窗口内用例（权限/定位）锁定，并在变异验证中转红。

- 电脑控制复验：开关关闭后 `/v1/health` 不可达（本机带代理环境返回 502，直连 Proxy 关闭），界面显示「电脑控制未开启」；再次开启后 `curl --noproxy '*' /v1/health` 返回 `"edition":"bridge"`、`"peripheral_link":"none"`、`"peripheral_connected":false`，`POST /v1/tasks` 返回 `501`；开关恢复原「开启」状态，`agent_state.enc` 因开关往返写入变为 `0ac15ac7bf68e175517af2eee5bb8703417afdf0bc1af9ff81a0695d20fefa6b`（加密随机化，属预期）。验证后按 HOME 回到桌面，未改动输入法、账号、蓝牙开关。

### 阻塞与遗留

- AC-0005 经用户 2026-12-10 批准豁免绑板支路：安装、无麦克风权限、一屏三步、电脑控制与 `edition=bridge` 已真机验证；控制板 USB 挂 Mac 无法独立供电且抑制 BLE 广播，扫描只能得到真实空结果。绑板与 `/v1/health` 外设信息闭环登记为草稿 `t0155`（`bridge_home_board_bond_device_verify`）。
- `uiautomator` 轮询会拆掉无障碍绑定（系统 `UiAutomation` 注册所致），首屏「已绑定/未绑定」随测量动作切换，非本 diff 缺陷；bridge 保活仍依赖 standalone 才写入的 standby 偏好，已作为范围外观察留给后续。
- `tests/e2e/test_testapp.py` 确定性靶场回归 11 项全部通过（`ANDROID_SERIAL=192.168.31.78:38643`）。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-10T10:50:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0150_code_f0001|important|已修|扫描/连接拆分授权并申请 `BLUETOOTH_SCAN`，SDK 30 回退精确定位；扫描失败回显真因；真机弹窗与授权已复验|`src/app/src/main/java/com/aiou/agent/ui/ble_permissions.kt`、`board_scanner.kt`、`.../bridge_home_activity.kt`、`.../AgentSettingsActivity.kt`、`src/app/src/main/AndroidManifest.xml`|
|t0150_code_f0002|minor|已修|删除重复 `connected=true` 与失实注释，绑定态回归两个权威分支；单测改为先断后连|`src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt`、`src/app/src/test/.../MicrophoneForegroundServiceTypeTest.kt`|
|t0150_code_f0003|minor|已修|脚本按 `standalone/bridge` 变体解析 APK 与 launcher，README 同步|`scripts/dev_meizu.sh`、`README.md`|
|t0150_code_f0004|minor|已修|README 501 范围改为 `/v1/voice/listen` 与 `/v1/voice/transcript`|`README.md`|
|t0150_code_f0005|minor|已修|`dex.useLegacyPackaging` 仅 bridge 生效，standalone 回到 AGP 默认|`src/app/build.gradle.kts`|
|t0150_code_f0006|minor|已修|删除死代码 `ApiEdition.fromWireName`|`src/app/src/main/java/com/aiou/agent/api/api_edition.kt`|
|t0150_test_f0001|minor|已修|改名用例先断言首屏回填的旧设备名/分组|`src/app/src/testBridge/.../bridge_home_ui_test.kt`|
|t0150_test_f0002|minor|已修|三项就绪与风险拦截断言精确文案，并新增 `risk_guard_enabled` 双分支用例|`src/app/src/testBridge/.../bridge_home_ui_test.kt`|
|t0150_test_f0003|minor|已修|501 矩阵从 `ROUTE_SPECS` 派生，断言字面量 `UNSUPPORTED_IN_BRIDGE`|`src/app/src/testBridge/.../bridge_api_edition_routing_test.kt`|
|t0150_test_f0004|minor|已修|新增 `BuildConfig.FLAVOR == ApiEdition.current().wireName` 共享断言，两变体都执行|`src/app/src/test/.../api_edition_standalone_routing_test.kt`|
|t0150_test_f0005|minor|已修|bridge 变体起真实 socket 断言 `HTTP/1.1 501 Not Implemented` 与 body|`src/app/src/testBridge/.../bridge_api_edition_routing_test.kt`|
|t0150_test_f0006|minor|已修|新增真实 zip/合并 Manifest 选路用例与真实产物联动用例|`tests/unit/test_verify_apk_flavors.py`|

无 finding 时写“Round N 零 finding”。

### Round 2 (2026-12-10T11:20:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0150_code_f0007|important|已修|`ScanCallback.onScanFailed` 按 `SCAN_FAILED_*` 映射四类原因并立即停扫取消超时，扫描窗口结束时复查蓝牙开关区分真实空结果与中途关闭；`BoardScanDriver` 接缝 + `onFailure` 必填|`src/app/src/main/java/com/aiou/agent/ui/board_scanner.kt`、`src/app/src/test/.../board_scanner_test.kt`|
|t0150_code_f0008|important|已修|清单补 `BLUETOOTH`/`BLUETOOTH_ADMIN`（`maxSdkVersion=30`），权限文案按 API 分级，API 30 扫描前检查定位服务并在关闭时回 `LOCATION_SERVICES_OFF`；门禁脚本两变体断言 legacy+modern 蓝牙权限|`src/app/src/main/AndroidManifest.xml`、`.../ui/ble_permissions.kt`、`.../ui/board_scanner.kt`、`scripts/verify_apk_flavors.py`、`tests/unit/test_verify_apk_flavors.py`|
|t0150_code_f0009|minor|已修|bridge 与设置页权限拒绝回调判定永久拒绝并深链 `buildBluetoothPermissionSettingsIntents`，非永久拒绝用 API 分级提示|`src/app/src/bridge/java/com/aiou/agent/ui/bridge_home_activity.kt`、`.../ui/AgentSettingsActivity.kt`|
|t0150_code_f0010|minor|已修|新增 `BLUETOOTH_UNAVAILABLE`/`PERMISSION_DENIED` 归因，`START_FAILED` 只留其它启动异常；用例注释与期望同步|`src/app/src/main/java/com/aiou/agent/ui/board_scanner.kt`、`src/app/src/test/.../open_api_settings_ui_test.kt`|
|t0150_test_f0002|minor|已修|保活断言改为双向精确文案（`ShadowPowerManager`/`ShadowNotificationManager` 注入两态），取值反转即转红|`src/app/src/testBridge/java/com/aiou/agent/ui/bridge_home_ui_test.kt`|
|t0150_test_f0007|minor|已修|`BridgeHomeUiTest` 补 USB/BLE 已连分支、广播名尾号截取/超长回退与固件升级按钮 ↔ 配对行动区互斥|`src/app/src/testBridge/java/com/aiou/agent/ui/bridge_home_ui_test.kt`|

### Round 3 (2026-12-10T12:10:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0150_code_f0011|minor|已修|`deliver()` 与启动共用 `blockedReason()`，窗口结束复查蓝牙开关/扫描权限/定位服务；`locationEnabledProvider` 默认改为生产实现并新增 `scanPermissionGranted` 默认读真实权限，构造需 `Context`；新增 3 条窗口内/启动前用例并变异验证|`src/app/src/main/java/com/aiou/agent/ui/board_scanner.kt`、`src/app/src/test/.../board_scanner_test.kt`、`.../bridge/java/.../bridge_home_activity.kt`、`.../ui/AgentSettingsActivity.kt`|
|t0150_test_f0008|minor|已修|未连接用例断言配对行动区 `VISIBLE` 且固件升级按钮 `GONE`，互斥双向锁死；变异为无条件 `VISIBLE` 后转红|`src/app/src/testBridge/java/com/aiou/agent/ui/bridge_home_ui_test.kt`|
|t0150_test_f0009|minor|已修|新增 `START_FAILED` 两条归因用例（`driverFactory` 返回 null / 抛非 `SecurityException`），9 个枚举值全部触达|`src/app/src/test/java/com/aiou/agent/ui/board_scanner_test.kt`|

### Round 4 (2026-12-10T12:46:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0150_test_f0010|minor|已修|新增两条 sdk 30 用例省略 `locationEnabledProvider`，以 `ShadowLocationManager` 开关两态锁定生产默认 `BlePermissions.locationServicesEnabled(context)`（off → `LOCATION_SERVICES_OFF` + `delivered == null`，on → 无失败 + 空候选）；默认回退 `{ true }` 时 off 用例转红|`src/app/src/test/java/com/aiou/agent/ui/board_scanner_test.kt`|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：AC-0001～AC-0004 满足；AC-0005 按用户 2026-12-10 豁免绑板支路后满足
- 测试：`pytest tests/unit -q` 467 passed；`:app:testBridgeDebugUnitTest` 658 tests / 89 classes；`:app:testStandaloneDebugUnitTest` 645 tests / 87 classes；`:testapp:testDebugUnitTest` 19 tests；`pytest .repo_template/tests -q -m contract` 416 passed / 1 skipped；`:app:lintBridgeDebug`、`:app:lintStandaloneDebug` 通过；bridge Debug 8.29 MiB、Release unsigned 6.46 MiB，APK 结构、固件与蓝牙权限门禁全 PASS（删除 test-results 后重跑，双变体 0 fail / 0 skip）。
- 黑盒：实施期 `tests/e2e/test_testapp.py` 11/11 通过；Round 3 真机复验：魅族 20 覆盖安装 bridge APK 成功且加密快照不变（`2dbf50b1…`），请求权限无麦克风、`BLUETOOTH_SCAN` 安装前后均为未授权；首屏身份/地址/三项前置/风险拦截/硬急停齐全且无固件升级按钮（未连接 `GONE`）、无聊天/VLM 入口；「选板连接」弹授权弹窗、允许后回显真实空结果，验证后撤销权限还原；电脑控制关闭不可达、开启后 `/v1/health` 返回 `edition=bridge`、`POST /v1/tasks` 501，开关恢复原状态。
- review：Round 1 FAIL（code 6 条 / test 6 条）→ Round 2 code 4 条（2 important）/ test 2 条（含 1 残留）→ Round 3 code 1 条 / test 2 条（均 minor）→ Round 4 test 1 条（minor）；18 条已全部修复并复验；未运行 `finish` / reviewer。

### 结果摘要

- bridge/standalone 双 flavor、资产与权限物理隔离、4MB/16MB 固件分变体校验、bridge 一屏三步首屏、`UNSUPPORTED_IN_BRIDGE` 501 路由门禁与快照增量保存全部实现；standalone 全量单测保留。
- Round 1 返工：补全 BLE 扫描运行时授权并让扫描失败回显真因（bridge 首屏与 standalone 设置页同修），清理重复绑定态广播，脚本/README/打包作用域对齐实现，删除死代码；测试锁定回填文案、风险双分支、`ROUTE_SPECS` 派生 501 矩阵、真实 socket 状态行与真实 APK 选路。
- Round 2 返工：接 `onScanFailed` 让异步扫描失败立即回显注册/占用/内部错误/不支持四类原因，补 `BoardScanDriver` 接缝与必填 `onFailure`；补 Android 11 legacy 蓝牙权限、定位服务前置检查与 API 分级文案，门禁脚本断言两变体蓝牙权限双栈；永久拒绝权限深链应用设置；区分无蓝牙硬件与权限撤销；测试锁定保活双向精确值与 USB/BLE 已连分支。
- Round 3 返工：扫描窗口结束复查蓝牙开关/扫描权限/定位服务，`BoardBleScanner` 的定位与权限判定默认改生产实现并去掉「默认恒真」；未连接分支断言固件升级入口隐藏，锁死与配对行动区的双向互斥；补 `START_FAILED` 与启动/窗口内状态变化用例，9 个失败枚举全部触达，均经变异验证。
- Round 4 返工：补两条 sdk 30 用例，省略 `locationEnabledProvider` 由 `ShadowLocationManager` 两态驱动生产默认 `BlePermissions.locationServicesEnabled(context)`，默认回退恒真即转红，堵住两个真实入口共用默认构造却无用例的漏洞。
- AC-0005 用户豁免（2026-12-10）：安装/无麦克风/一屏/电脑控制/`edition=bridge` 真机验证，绑板支路因控制板 USB 挂 Mac 抑制 BLE 广播而豁免；绑板闭环登记为草稿 `t0155`（`bridge_home_board_bond_device_verify`），不复制正文。

### 长期文档闭环

- specs_index: `docs/specs/lan_bridge_fleet_control.md` front matter `tasks` 已含 `t0150`，无需新增。
- 无正式 spike。
- 长期文档已更新 `docs/blueprint/architecture.md`（双变体边界与端点差异表）、`docs/blueprint/testing.md`（双变体 test_cmd 与构建门禁）、`README.md` 与 `docs/guides/open_api.md`、`.agents/skills/omni-bot-api/SKILL.md`。
