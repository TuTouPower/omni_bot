# Task spec

## 背景

- 现象：新用户全流程走查与综合梳理发现，核心必选前置检查在极简面板与全功能体检两套界面均存在缺失与不一致：
    1. 极简面板（`BridgeHomeActivity`）外设行只显示「未连接：可扫码绑板或按信号强弱选择」，不前置区分手机蓝牙总开关关闭、附近设备权限未授予、Android 11 定位开关未开、板子不在广播四种状态，点「选板连接」后才报错且无直达系统蓝牙设置入口。
    2. 全功能模式体检（`ReadinessDiagnostics` / `ReadinessCollector`）同样只检查 `BLUETOOTH_CONNECT` 权限，未检查手机蓝牙总开关 `BluetoothAdapter.isEnabled`、扫描权限 `BLUETOOTH_SCAN`（Android 11 精确定位与定位服务开关），且完全未将「忽略电池优化 / 防止电量优化」纳入体检必选项（仅藏在 `AgentSettingsActivity` 深处）。
    3. 发送通知权限（`POST_NOTIFICATIONS` / 系统通知开关）在 `ObotAccessibilityService.startStandaloneStandby()` 中以 `if (!canShowControls()) return` 硬阻断进入待命；关闭通知后服务不进待命，而不是「持续提醒开启但不卡死基础操控」。
- 影响：首次配置用户无法在一屏看清全部必选运行前置（无障碍、防电量优化、发送通知、手机蓝牙与蓝牙权限）到底缺哪项；蓝牙关闭时极易误判板子故障；全功能用户容易漏开防电量优化导致后台被杀；用户若暂关或误拒通知会被硬阻断进入待命。
- 根因：
    1. `BridgeHomeActivity.renderReadiness`（`bridge_home_activity.kt:236-258`）外设行只看 `PeripheralStatusSnapshot.connected`，未读取 `BluetoothAdapter.isEnabled`、`BlePermissions.missing(context, BlePermissions.bonding())` 与 `BlePermissions.locationServicesEnabled(context)`；`BoardBleScanner.blockedReason`（`board_scanner.kt:206-211`）虽在扫描启停复查并给出真实原因，但仅在点击选板后触发；`ReadinessNavigator.buildBluetoothSettingsIntents`（`readiness_actions.kt:193-197`）已存在，极简面板未接入。
    2. 全功能同类位点：`ReadinessInput` / `ReadinessCollector.collect`（`readiness_checkup.kt:36-70,328-439`、`readiness_actions.kt:89-165`）未采集 `bluetoothEnabled`、完整蓝牙扫描/连接/定位前置状态与 `PowerManager.isIgnoringBatteryOptimizations(packageName)`，导致全功能首页体检四灯遗漏蓝牙开关关闭与防电量优化未开。
    3. 通知硬阻断位点：`ObotAccessibilityService.startStandaloneStandby()`（`ObotAccessibilityService.kt:182-186`）在 `!canShowControls()` 时直接 `return`，未解耦“必选提醒开启”与“不硬卡死基础运行”。
- 测试缺口：
    1. `bridge_home_ui_test` 缺少蓝牙开关关闭、蓝牙权限缺失、Android 11 定位服务关闭的外设前置状态与直达设置/授权按钮断言。
    2. `ReadinessCheckupTest` 缺少蓝牙开关关闭、扫描/连接/定位前置缺失以及未忽略电池优化时的体检异常条目与修复动作断言。
    3. `ObotAccessibilityService` 缺少通知权限关闭时 `startStandaloneStandby()` 不被硬阻断（仍进入待命、同时状态保留未授权提示依据）的回归单测。
- 线索：`ble_permissions.kt:18-64`（扫描/连接两组运行时权限与 Android 11 定位服务判定）；`board_scanner.kt:28,206-211`（蓝牙关闭/权限/定位真实原因文案）；`bridge_home_activity.kt:193-258`；`readiness_checkup.kt:249-439`；`readiness_actions.kt:89-203`；`ObotAccessibilityService.kt:146,182-194`。

## 拟定必选前置策略（2026-12-12 讨论确认，非契约区）

- 明确必选前置四项（其余权限全部归入可选能力按需授权，见 `t0180`）：
    1. **无障碍权限（必选）**：未开启/未绑定时持续提醒并引导开启（命名与引导承接 `t0178`）。
    2. **忽略电池优化 / 防止电量优化（必选）**：未加入白名单时，极简面板与全功能体检均持续提醒并提供一键跳转入口。
    3. **发送通知权限（必选提醒项，但不硬卡死服务）**：为保障国产机后台保活与通知栏「急停释放」快捷入口，未允许时双模式均作为必选前置持续提醒并一键弹窗授予；但底层移除 `startStandaloneStandby()` 的硬拦截，即使用户拒绝或后续关闭通知，仍允许基础操控继续运行并在界面持续提示风险。
    4. **手机蓝牙状态与蓝牙权限（前置提示）**：未连外设时，极简面板与全功能体检均先按「手机蓝牙开关未开启（提供直达系统蓝牙设置入口）→ 附近设备/定位权限缺失（提供一键授权入口）→ Android 11 系统定位开关未开（提供直达定位设置入口）→ 均就绪再展示扫码绑板/选板连接/重连」的优先级呈现，不再把蓝牙关或无权限伪装成普通未连接。
