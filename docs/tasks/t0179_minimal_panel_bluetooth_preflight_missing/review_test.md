# Task review t0179（reviewer_focus: 测试）

- task：`t0179_minimal_panel_bluetooth_preflight_missing`
- spec：`docs/tasks/t0179_minimal_panel_bluetooth_preflight_missing/task.md`
- diff_anchor：`fc5e0c8da7d27ed0ba716ec8fa6c3cd7f83bb753`
- target：`git diff fc5e0c8da7d27ed0ba716ec8fa6c3cd7f83bb753`
- round：1
- reviewed_at：2026-12-12T04:41:23+08:00

reviewed_scope: 781dc07bee08f879

## Findings

### t0179_test_f0001 - AC-0002 定位服务未开时极简面板入口无界面级测试证据

- 严重度：important
- 锚点：AC-0002（Android 11 定位服务未开时显示直达定位设置入口）
- 位置：`src/app/src/main/java/com/obot/app/ui/bridge_home_activity.kt:300-313`；`src/app/src/test/java/com/obot/app/ui/bridge_home_ui_test.kt:222-270`
- 问题：面板定位分支（状态文案「系统定位服务未开启…」、按钮「去开启定位」、点击后 `buildLocationSettingsIntents` 跳转、配对行隐藏）无任何界面级用例驱动。既有证据仅纯函数优先级用例 `bluetooth preflight state prioritizes switch permission then location services` 断言内部枚举，且测试类 `@Config(sdk = [33])`（`bridge_home_ui_test.kt:42`）下 `BlePermissions.locationServicesEnabled` 在 SDK≥31 恒真（`src/app/src/main/java/com/obot/app/ui/ble_permissions.kt:40-43`），该分支在现有类内不可达。蓝牙关与缺权限两形态均有界面用例（状态/按钮/点击意图三段断言），唯定位形态缺失，AC-0002 该子句的打勾无可观察行为证据支撑。
- 建议：补 sdk=30 的独立界面用例（或等价手段使定位服务未开状态可达），断言状态文案含定位未开启、按钮可见且文案为「去开启定位」、配对行 GONE、点击后启动意图为定位设置；纯函数用例保留作优先级锁定。

### t0179_test_f0002 - AC-0005 授予后正常待命文案无断言

- 严重度：minor
- 锚点：AC-0005（用户授予通知后状态恢复为正常待命文案）
- 位置：`src/app/src/test/java/com/obot/app/ui/StandaloneStandbyUiTest.kt:541-559`
- 问题：新增用例只覆盖通知禁用侧（进入待命 + 文案含未允许通知）；授予侧正常文案在全测试集中无断言（既有待命用例如 `StandaloneStandbyUiTest.kt:504` 进入待命后仅断言 sharing）。正常文案分支有被执行但无证据锁定，文案回归（如误带未允许通知后缀）不会变红。
- 建议：新用例禁用分支后恢复通知启用并重新进入待命，断言文案为正常待命文案且不含未允许通知。

### t0179_test_f0003 - AC-0003/AC-0004 新修复动作只验枚举未验意图启动

- 严重度：minor
- 锚点：AC-0003、AC-0004（提供直达/跳转修复动作）
- 位置：`src/app/src/test/java/com/obot/app/ui/ReadinessCheckupTest.kt:253`、`src/app/src/test/java/com/obot/app/ui/ReadinessCheckupTest.kt:272`；`src/app/src/main/java/com/obot/app/ui/MainActivity.kt:887-895`；`src/app/src/main/java/com/obot/app/ui/AgentSettingsActivity.kt:1929-1938`
- 问题：`OPEN_LOCATION_SETTINGS` / `OPEN_BATTERY_OPTIMIZATION_SETTINGS` 两新动作仅在纯评估层断言枚举值，`MainActivity` 与 `AgentSettingsActivity` 的实际启动分支及 `ReadinessNavigator.buildLocationSettingsIntents` / `buildBatteryOptimizationIntents` 无意图级断言。与蓝牙设置入口已有界面用例断言意图形成落差，其余链路（条目异常/就绪、采集种子就绪路径）均有覆盖。
- 建议：各补一条点击修复动作后断言启动意图 action 的用例（至少覆盖一处宿主），定位用电池优化用 `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 或定位源设置。

## 结论

- 改测方向复核：无迁就实现的改测。逐处判定均为规格驱动：(1) ready 子集由单项扩为四项（`ReadinessCheckupTest.kt:188-193`）——AC-0003/AC-0004 与定位条目系本 task 新增条目，该输入下本应就绪，断言保持精确列表相等未弱化，`indexOfFirst` 改为 `size - readyIds.size` 系排序不变量的等价表达，且新增三条异常用例独立钉住新条目异常语义；(2) 两处主页 UI 及 BleHogp 两用例、ObotVisual 一用例补蓝牙开启/扫描授予/电池白名单种子——新必选就绪条件下的 setup 迁移，原场景意图（全就绪/已连外设）保留；(3) 极简面板就绪用例补权限授予（`bridge_home_ui_test.kt:171-175`）——AC-0002 就绪路径前置条件。一并扫描危险模式（恒真断言、删/弱化 expect、注释断言、skip/only、mock 被测逻辑、条件跳过、文本框外程序赋值冒充交互）于测试 diff 无命中，新增断言均为行为级（界面文案/可见性/意图/状态）。
- 本轮新发现：3 条（important 1、minor 2）
- 未进表的提示：`ReadinessCollector` 异常方向接线（蓝牙关/未忽略电池时采集值）仅由纯评估层与就绪侧种子间接覆盖，属可选补强。定向重跑 5 个相关测试类（ReadinessCheckupTest、BridgeHomeUiTest、StandaloneStandbyUiTest、BleHogpReadinessAndReconnectTest、ObotVisualAndEndToEndTest）全绿，上述缺口为未覆盖而非失败用例。
- 总体判断：AC-0002 定位面板子句与 AC-0007 异常定位形态缺界面级证据，打勾超出已产出证据，FAIL。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。界面用例断言蓝牙关时状态/按钮/配对行隐藏/点击意图，定向重跑通过。
- AC-0002：TICK-VOID，re_verified。定位服务未开子句仅有纯函数枚举证据，面板入口分支无界面级用例（t0179_test_f0001）。
- AC-0003：TICK-VALID，re_verified。纯评估异常条目与修复动作断言 + 就绪侧种子界面用例，定向重跑通过。
- AC-0004：TICK-VALID，re_verified。纯评估异常条目与修复动作断言 + 就绪侧白名单种子，定向重跑通过。
- AC-0005：TICK-VALID，re_verified。禁用通知时直调待命入口断言进入 STANDALONE 且文案保留提示；授予侧文案无断言记 t0179_test_f0002（minor）。
- AC-0006：TICK-VALID，re_verified。既有待命/通知栏/面板保活双态用例未删改，相关测试类定向重跑通过。
- AC-0007：TICK-VOID，trust_prior。真机仅走查就绪路径，异常定位面板形态无界面级 Robolectric 证据，打勾超出已产出证据。

coverage = 6/7

verdict: FAIL

## Round 2 (2026-12-12T05:23:30+08:00)

reviewed_scope: 93324f78c2383f0b

### 前轮 finding 复核

- t0179_test_f0001：已消除。新增界面用例 `bridge home with location services off shows location settings entry instead of pairing actions`（`src/app/src/test/java/com/obot/app/ui/bridge_home_ui_test.kt:318-342`）经真实 `launch()` 驱动生产 `render()` → `renderBluetoothPreflight`（`src/app/src/main/java/com/obot/app/ui/bridge_home_activity.kt:258,271-280`），断言状态文案含「系统定位服务未开启」、按钮可见且文案精确「去开启定位」、配对行 GONE、点击后意图精确 `ACTION_LOCATION_SOURCE_SETTINGS`。测试接缝 `locationServicesEnabledProvider`（`bridge_home_activity.kt:567`）仅替换系统定位开关这一系统边界读取，默认实现仍为生产 `BlePermissions.locationServicesEnabled` 且 `clearTestOverrides`（`:583`，测试类 tearDown 调用）恢复默认，前置状态判定与分支渲染均为生产逻辑，未掩盖被测路径；与同类既有接缝（`accessibilitySnapshotProvider` 等）同构，此形态与蓝牙关/缺权限两形态的断言口径一致。
- t0179_test_f0002：已消除。同一待命用例在恢复通知启用后调用生产 `refreshStandbyMessage()`（`src/app/src/main/java/com/obot/app/service/ObotAccessibilityService.kt:203-210`，生产调用点在 `MainActivity` 通知授予回调与 `ensureSilentStandbyIfReady` 待命分支），并以 `assertEquals` 精确断言文案「独立待命中（闭眼休眠）」且模式/sharing 保持（`StandaloneStandbyUiTest.kt:557-562`），非弱化断言。
- t0179_test_f0003：已消除。新增用例 `quick fix actions launch battery and location settings intents`（`ReadinessCheckupTest.kt:291-337`）真实启动 `MainActivity` 并调用生产 `executeQuickFix`（即 `onFixClick` 绑定的生产处理入口），分别精确断言电池意图 `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 与定位意图 `ACTION_LOCATION_SOURCE_SETTINGS` 被启动；条目侧异常语义已由纯评估用例钉住，手工构造条目仅替代输入来源、不替代被测执行逻辑。

### 结论

- 改测方向复核：无。本轮测试仅新增三处用例与恢复侧断言，删除行仅 Round 1 已裁定为规格驱动的种子替换与 ready 子集更新；危险模式扫描（恒真/删改弱化 expect/skip/only/mock 被测逻辑/注释断言）于本轮 diff 无命中。
- 本轮新发现：0 条。
- 未进表的提示：`AgentSettingsActivity` 的定位/电池修复分支未单独验意图（`MainActivity` 宿主已覆盖同一动作枚举），属可选补强。定向重跑 BridgeHomeUiTest、ReadinessCheckupTest、StandaloneStandbyUiTest 三类全绿。
- 总体判断：前轮唯一 blocking（f0001）已消除，AC-0002 与 AC-0007 的定位形态证据补齐（真机就绪路径 + Robolectric 三形态界面用例），无未解决 critical/important。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。蓝牙关界面用例断言状态/按钮/配对隐藏/跳转意图，本轮重跑所属类通过。
- AC-0002：TICK-VALID，re_verified。缺权限、定位未开、就绪、已连四子句均有界面级断言，定位分支本轮起真实驱动（见 f0001 复核）。
- AC-0003：TICK-VALID，re_verified。蓝牙开关条目异常/就绪与修复意图均有断言，本轮重跑通过。
- AC-0004：TICK-VALID，re_verified。电池条目异常/就绪与电池优化跳转意图均有断言，本轮重跑通过。
- AC-0005：TICK-VALID，re_verified。未授权进入待命保留提示、授权后精确恢复正常文案双侧断言，本轮重跑通过。
- AC-0006：TICK-VALID，re_verified。既有待命/通知栏/保活双态回归用例保留，三类定向重跑通过。
- AC-0007：TICK-VALID，trust_prior。依赖实施侧真机就绪路径走查证据；异常三形态（含定位面板）现由 Robolectric 界面用例覆盖，证据链完整。

coverage = 6/7

verdict: PASS
