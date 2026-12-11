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

## 契约区

### 范围

- 极简面板（`BridgeHomeActivity`）：外设行在未连外设时按优先级呈现前置状态——手机蓝牙总开关未开启（直达系统蓝牙设置入口）→ 附近设备/定位权限缺失（一键授权入口）→ Android 11 系统定位服务未开（直达定位设置入口）→ 均就绪再展示扫码绑板/选板连接/重连；已连外设时保持现网已连摘要。复用 `BlePermissions` 判定与 `ReadinessNavigator.buildBluetoothSettingsIntents`。极简面板已有电池优化/通知状态行保留并与新口径一致。
- 全功能体检（`ReadinessInput` / `ReadinessCollector`）：新增蓝牙总开关、蓝牙扫描前置（权限与 Android 11 定位服务）与忽略电池优化三类采集与条目，蓝牙开关关闭与未忽略电池优化均出现在体检四灯对应条目中并给出修复动作；无障碍命名与引导承接 t0178/direct 现状。
- 通知解耦：移除 `ObotAccessibilityService.startStandaloneStandby()` 的 `!canShowControls()` 硬拦截并同步解耦 `MainActivity` 两处待命前置门（自动待命与手动待命入口）；通知未授权时仍进入待命，同时状态保留未授权提示依据，用户授权后状态恢复正常待命文案，通知栏急停入口行为不变。
- 必选策略以本 task 背景「拟定必选前置策略」为准：无障碍、忽略电池优化、发送通知提醒、蓝牙状态与权限四项；其余可选权限归 t0180 系列。

### 非范围

- 不实现可选权限按需授权框架与能力预埋（t0180 第一批、t0183、t0184）。
- 不移除设备分组与板号变更（t0181），不改蓝牙扫描/配对协议本身。
- 不新增权限状态查询 API。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [ ] AC-0001：极简面板未连外设且手机蓝牙总开关关闭时，外设行显示蓝牙未开启状态并提供直达系统蓝牙设置的入口，扫码绑板/选板不作为首要动作呈现。
- [ ] AC-0002：极简面板蓝牙已开但附近设备权限缺失时显示一键授权入口；Android 11 定位服务未开时显示直达定位设置入口；蓝牙与权限与定位均就绪时显示扫码绑板/按信号选板入口；已连外设时显示已连摘要且不展示前置拦截。
- [ ] AC-0003：全功能体检在蓝牙总开关关闭时出现未就绪条目并提供直达系统蓝牙设置的修复动作；蓝牙开启且权限齐备时该条目就绪。
- [ ] AC-0004：全功能体检在未忽略电池优化时出现未就绪条目并提供跳转电池优化设置的修复动作；已加入白名单时该条目就绪。
- [ ] AC-0005：发送通知未授权时 `startStandaloneStandby()` 仍把服务置为独立待命状态且状态保留未授权提示依据，不再因通知缺失拒绝进入待命；用户授予通知后状态恢复为正常待命文案。
- [ ] AC-0006：通知已授权的待命进入路径、通知栏急停/停待命入口与极简面板电池/通知行的双态取值保持现网正确语义。
- [ ] [deploy] AC-0007：真机走查中蓝牙关闭、权限缺失、定位服务关闭三种前置形态下，极简面板与全功能体检均能一键直达对应系统设置，且未连板时不再把前置缺失误报为普通未连接。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

- AC-0007 需真机人工环境验证；其余 AC 可自动测试（`BridgeHomeUiTest`、`ReadinessCheckupTest` 与 `ObotAccessibilityService` 待命单测）。

## 上下文区

- 关联 spec：docs/specs/standalone_voice_assistant.md
- 来源：无

### 有意不测

- 系统蓝牙设置页、定位设置页的页面内部内容：Android 系统页面不在 App 模型下，只断言跳转意图可达。

### 测试策略

- `:app:testStandaloneDebugUnitTest` 中 `BridgeHomeUiTest`、`ReadinessCheckupTest`、`StandaloneStandbyUiTest` 或新增服务单测覆盖三组位点；日常 `test_cmd` 全量门禁。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

- 无：根因位点已核实（极简外设行、`ReadinessInput` 采集面、`startStandaloneStandby` 硬拦截与 `MainActivity` 双门）。

### 风险与回退

- 风险：待命解耦后无通知保活的前台约束变化误伤自动待命/急停入口；体检新增条目误伤 `firstBlockerForLaunch` 既有语义。
- 回退：本 task 实现 commit 不合入主干即回退，分支与 worktree 保留现场，无数据迁移。

### 依赖与约束

- 前置依赖 t0182（bridge 变体删除后的 standalone 单变体基线）；与 t0180 第一批的必选/可选分层边界在本 task 落定后由其消费。

### Finalization 时更新的 blueprint

- `docs/specs/standalone_voice_assistant.md`：登记 t0179 与四项必选前置条目
- `docs/blueprint/testing.md`：日常门禁结论段补 t0179 覆盖说明
