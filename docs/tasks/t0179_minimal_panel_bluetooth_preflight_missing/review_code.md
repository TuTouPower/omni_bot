# Task review t0179（reviewer_focus: 代码）

- task：`t0179_minimal_panel_bluetooth_preflight_missing`
- spec：`docs/tasks/t0179_minimal_panel_bluetooth_preflight_missing/task.md`
- diff_anchor：`fc5e0c8da7d27ed0ba716ec8fa6c3cd7f83bb753`
- target：`git diff fc5e0c8da7d27ed0ba716ec8fa6c3cd7f83bb753`
- round：1
- reviewed_at：2026-12-12T04:41:54+08:00

reviewed_scope: 781dc07bee08f879

## Findings

### t0179_code_f0001 - 已进入待命后授权通知，状态文案不恢复正常

- 严重度：important
- 锚点：AC-0005（「用户授予通知后状态恢复为正常待命文案」）
- 位置：`src/app/src/main/java/com/obot/app/service/ObotAccessibilityService.kt:191-195`；`src/app/src/main/java/com/obot/app/ui/MainActivity.kt:170-173,444-451,654`
- 问题：待命文案仅在 `startStandaloneStandby()` 入口按当时的 `canShowControls()` 计算一次。复现路径：通知未授权时调用 `startStandaloneStandby()` 进入待命，状态为「独立待命中（闭眼休眠）· 未允许通知：急停通知不可见，请在设置中允许通知」；此后用户通过体检通知修复在弹窗中授予通知，回调走 `onlyCheck` 分支调用 `ensureSilentStandbyIfReady()`，但该函数被 `standbyMode == StandbyMode.NONE` 守卫（MainActivity.kt:446-447），已在 STANDALONE 时直接 no-op，不重算文案。经系统设置授予通知返回 App 时同样无刷新路径。结果：服务状态持续保留已失效的未授权警告，主界面状态行（MainActivity.kt:654 `binding.tvStatus.text = serviceState.message`）继续显示错误状态，与 AC-0005 及代码注释「用户授权后恢复正常待命文案」（ObotAccessibilityService.kt:182-183）的承诺不符；只有停待命重进才恢复。
- 建议：通知授予回调（onlyCheck 分支及经系统设置返回后的渲染）检测到已 STANDALONE 时，重新调用 `startStandaloneStandby()` 或抽出仅刷新 message 的方法，使授权后文案当场恢复；补一条「无通知进入待命 → 授予 → 文案恢复正常且不重启待命」的服务单测。

### t0179_code_f0002 - AC-0007 [deploy] 真机三形态走查未执行即打勾

- 严重度：important
- 锚点：AC-0007（[deploy] 真机走查蓝牙关闭、权限缺失、定位服务关闭三种形态）
- 位置：`docs/tasks/t0179_minimal_panel_bluetooth_preflight_missing/task.md:57`；`docs/tasks/t0179_minimal_panel_bluetooth_preflight_missing/progress.md:35,56`
- 问题：AC-0007 原文要求真机人工走查三种前置形态，实施记录自述真机仅验证蓝牙开启且权限齐备的就绪路径，三种前置形态「由 Robolectric UI 与纯评估用例覆盖，未切换真机系统开关」（progress.md:35,56）。即被打勾的 [deploy] AC 在真机维度实际未验证，Robolectric 模拟不能替代其字面要求。实现代码本身三形态分支齐全，但打勾的证据基础不足，AC-0007 判定 TICK-VOID。
- 建议：撤回 AC-0007 打勾；待经用户同意切换真机系统蓝牙/权限/定位开关补做三形态走查（或由用户裁定变更 AC 口径）后再重新打勾。

### t0179_code_f0003 - 发送任务路径仍只请求 BLUETOOTH_CONNECT，与新蓝牙权限项语义分叉

- 严重度：minor
- 锚点：AC-0003 关联；行为缺陷：`bluetooth_permission` 条目现含 SCAN 缺失，发送门仍按旧 CONNECT-only 语义处理
- 位置：`src/app/src/main/java/com/obot/app/ui/MainActivity.kt:98-107,499-505`
- 问题：体检 `bluetooth_permission` 条目已扩展为 CONNECT 或 SCAN 任一缺失即未就绪（readiness_checkup.kt:387-407），`firstBlockerForLaunch(requireBluetoothForGoal=true)` 据此返回该条目。但发送任务分支（MainActivity.kt:501-504）仍启动旧的单权限 `bluetoothConnectPermission` 只请求 `BLUETOOTH_CONNECT`；当 CONNECT 已授予而 SCAN 缺失时，该请求同步返回 granted，回调直接 `dispatchUserInput(goal)`（MainActivity.kt:107）放行任务，SCAN 缺失被静默绕过，与条目「未授予蓝牙扫描权限，无法扫描选板」的修复语义分叉。体检修复路径已改为 bonding 双权限 launcher（MainActivity.kt:127-148,873-880），发送路径未同步。实际危害有限（已绑定设备重连不依赖扫描），故定 minor。
- 建议：发送路径复用 `bluetoothBondingPermissions` 请求 bonding 缺失集，并在回调放行前重新核对 `firstBlockerForLaunch` 已清除再派发。

### t0179_code_f0004 - pendingAutoStandby/pendingStandaloneStart 两条回调分支已成死代码

- 严重度：minor
- 锚点：行为缺陷（死代码，无用户可见影响）
- 位置：`src/app/src/main/java/com/obot/app/ui/MainActivity.kt:74-75,174-180`
- 问题：diff 移除了 autoStandby 与手动 `startStandaloneStandby()` 中设置 `pendingAutoStandby`、`pendingStandaloneStart` 的两处分支后，全文件已无将二者置 `true` 的位点（仅剩声明 74-75 行、拒绝回调中的置 false 156-157 行与回调分支 174-180 行）。两条分支不可达，保留只误导后续维护者误以为授权后仍有自动续走逻辑。
- 建议：删除两个字段及其回调分支（`pendingNotificationCheck` 仍在用，保留）。

### t0179_code_f0005 - renderReadiness 圈复杂度手算约 15 且本轮新增外设前置分支

- 严重度：minor
- 锚点：行为缺陷（可维护性；每态须同时设置状态文案与动作按钮可见性，继续加分支易漏改一态导致按钮残留）
- 位置：`src/app/src/main/java/com/obot/app/ui/bridge_home_activity.kt:214,270-318`
- 问题：`renderReadiness` 手算 CC≈15（基数 1 + 无障碍 when 3 + 电池/通知三元 2 + 外设前置 when 4 + SDK 三元 1 + 可见性三元与 `&&` 2 + 固件/风险三元 2），已达 minor 阈值，且本轮在其内新增 5 臂外设前置 `when`。各臂重复「设文案 + 设按钮 visibility/text/listener」模式，新增状态时易漏设某一项。
- 建议：把外设前置渲染抽为独立 helper（输入 preflight 输出状态文案与动作），renderReadiness 只做调用。

## 结论

- 本轮新发现：5 条（important 2、minor 3）
- 未进表的提示：文件过大（实现源码口径，只评 diff 触及文件）：`src/app/src/main/java/com/obot/app/ui/AgentSettingsActivity.kt` 2204 行、`src/app/src/main/java/com/obot/app/ui/chat_stream_renderer.kt` 1159 行、`src/app/src/main/java/com/obot/app/ui/MainActivity.kt` 1022 行、`src/app/src/main/java/com/obot/app/ui/readiness_checkup.kt` 712 行、`src/app/src/main/java/com/obot/app/ui/bridge_home_activity.kt` 574 行、`src/app/src/main/java/com/obot/app/service/ObotAccessibilityService.kt` 413 行，均超 400 行提示线，其中前三者超 800 行；按降级规则仅提示不进 finding 表。复杂度提示：`evaluatePeripheralItems`（readiness_checkup.kt）手算 CC≈12，仅提示。范围外观察：蓝牙开启状态在极简面板（BluetoothManager）与体检采集（已弃用的 `BluetoothAdapter.getDefaultAdapter()`，readiness_actions.kt）两处实现不同源，当前语义一致，建议后续统一。范围判定：规格外入口门移除（服务连接/屏幕唤醒/开机恢复/设置页待命按钮）与 MainActivity bonding 双权限 launcher 属通知解耦与扫描修复的必要连带，不判偏航。
- 总体判断：FAIL。AC-0007 [deploy] 打勾无真机证据（f0002）且 AC-0005「授权后状态恢复正常文案」只在重新进入待命时成立（f0001），均属未解决 important。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。代码 bridge_home_activity.kt:259-288 蓝牙关闭时显示未开启文案与「去开启蓝牙」入口并隐藏扫码/选板行；重跑 BridgeHomeUiTest 通过（含 `bridge home with bluetooth off shows settings entry instead of pairing actions`）。
- AC-0002：TICK-VALID，re_verified。纯函数 bluetoothPreflightState（bridge_home_activity.kt）与面板 when 各态（289-321 行）覆盖权限/定位/就绪/已连四态；重跑 BridgeHomeUiTest 通过（含优先级纯函数与缺权一键授权 UI 用例）。
- AC-0003：TICK-VALID，re_verified。体检 bluetooth_switch 条目（readiness_checkup.kt 外设组）关闭时未就绪并给 OPEN_BLUETOOTH_SETTINGS；重跑 ReadinessCheckupTest 通过（含新增三形态纯评估用例）。
- AC-0004：TICK-VALID，re_verified。体检 battery_optimization 条目未忽略时未就绪并给 OPEN_BATTERY_OPTIMIZATION_SETTINGS，白名单后就绪；重跑 ReadinessCheckupTest 通过。
- AC-0005：TICK-VOID，re_verified。未授权进入待命与警告文案成立（StandaloneStandbyUiTest 新增用例重跑通过），但已待命后授权通知不刷新状态文案，与「授予后状态恢复正常文案」不符（f0001）。
- AC-0006：TICK-VALID，re_verified。通知栏构建/动作与面板电池/通知双态行未被本轮 diff 改动，已授权待命文案分支保留（ObotAccessibilityService.kt:191-192）；重跑 StandaloneStandbyUiTest 既有用例通过。
- AC-0007：TICK-VOID，trust_prior。[deploy] 真机三形态未走查，仅就绪路径有真机证据，三形态依赖 Robolectric 与纯评估用例（f0002）。

coverage = 6 / 7

verdict: FAIL

## Round 2 (2026-12-12T05:24:17+08:00)

reviewed_scope: 93324f78c2383f0b

### 前轮 finding 复核（以当前 diff 为准）

- t0179_code_f0001：已消除。新增 `standbyMessage()` 与 `refreshStandbyMessage()`（ObotAccessibilityService.kt:196-210，仅 STANDALONE 时按当前授权重算文案）；调用点覆盖通知弹窗授权回调（MainActivity.kt:147）与 `ensureSilentStandbyIfReady()` 的 STANDALONE 分支（MainActivity.kt:421），其调用方含 onResume（MainActivity.kt:275-276），系统设置授权后返回主页即刷新。BridgeHome 与 AgentSettings 不展示 `state.message`，无残留可见窗口。服务单测补禁用→授权后精确文案恢复断言，重跑通过。
- t0179_code_f0002：已消除（trust_prior）。实施记录补真机双向走查与还原：MEIZU 20 上 pm revoke/grant 验证缺权形态（文案、授权按钮、配对隐藏，授予后恢复）、svc bluetooth disable/enable 验证蓝牙关闭形态（enable 后 bluetooth_on 回 1 且就绪回归），见 progress.md 黑盒行与实施笔记行。定位形态豁免判定成立：该机 Android 16（API 31+）下 `BlePermissions.locationServicesEnabled` 恒 true 且 BLE 扫描不依赖定位服务（ble_permissions.kt:40-46），定位前置形态按平台设计不出现；API 30 形态由新增提供者驱动 UI 用例覆盖（文案、按钮、配对隐藏、ACTION_LOCATION_SOURCE_SETTINGS 意图，bridge_home_ui_test.kt:318-342）。
- t0179_code_f0003：已消除。旧单权限回调删除，发送路径与体检修复路径共用 `bluetoothBondingPermissions`（MainActivity.kt:96,480,856）；发送路径按 bonding 缺失集请求（MainActivity.kt:475-485），回调放行前重新核对 `firstBlockerForLaunch(requireBluetoothForGoal=true)`，未清除走 `guideBlockedLaunch` 不再静默派发（MainActivity.kt:104-108）。两处调用点均有 missing 非空守卫，空结果集的 `all{}` 边缘不可达。
- t0179_code_f0004：已消除。`pendingAutoStandby`、`pendingStandaloneStart` 字段与回调分支删除干净，`bluetoothConnectPermission` 旧回调一并删除；main 源码 grep 三者零引用。
- t0179_code_f0005：已消除。外设前置渲染抽为 `renderBluetoothPreflight()` 独立 helper（bridge_home_activity.kt:271-337），`renderReadiness` 只保留调用与行可见性；helper 五臂均显式设置状态文案与按钮可见性。`renderReadiness` 手算 CC 降至约 10（仅提示线），helper CC≈6。

## Findings

- 本轮新发现：0 条。修复轮扫描（7 视角）未发现新缺陷：`refreshStandbyMessage` 的 copy 更新保留其余状态字段；`ensureSilentStandbyIfReady` 的 NONE/STANDALONE 分支与修复前语义一致（其余模式仍 no-op）；定位提供者接缝默认值为生产实现且 `@After` 经 `clearTestOverrides()` 复位；新增意图断言位于测试层，归 test reviewer。

## 结论

- 前轮 finding 复核：f0001 已消除、f0002 已消除（trust_prior，真机双向走查与还原记录 + 定位形态平台豁免）、f0003 已消除、f0004 已消除、f0005 已消除；无仍存在或修不彻底项。
- 本轮新发现：0 条
- 未进表的提示：文件过大（实现源码口径，touch 文件）：`src/app/src/main/java/com/obot/app/ui/AgentSettingsActivity.kt` 2204 行、`src/app/src/main/java/com/obot/app/ui/chat_stream_renderer.kt` 1159 行、`src/app/src/main/java/com/obot/app/ui/MainActivity.kt` 999 行、`src/app/src/main/java/com/obot/app/ui/readiness_checkup.kt` 712 行、`src/app/src/main/java/com/obot/app/ui/bridge_home_activity.kt` 588 行、`src/app/src/main/java/com/obot/app/service/ObotAccessibilityService.kt` 425 行，均超 400 行提示线，前三者超 800 行，按降级规则仅提示。复杂度提示：`renderReadiness` 手算 CC≈10、`evaluatePeripheralItems` 手算 CC≈12，均仅提示。范围外观察（承 Round 1）：蓝牙开启状态两处查询实现不同源（BluetoothManager 与已弃用的 `BluetoothAdapter.getDefaultAdapter()`），语义一致。
- 总体判断：PASS。前轮 2 条 important 已消除，本轮 0 新 finding，AC 复验全部 TICK-VALID（AC-0007 为 trust_prior）。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。helper 各臂与就绪后配对行可见性经代码核对；重跑 BridgeHomeUiTest（15 例）通过，含蓝牙关闭形态 UI 用例。
- AC-0002：TICK-VALID，re_verified。纯函数优先级与面板四态经代码核对；重跑 BridgeHomeUiTest 通过，含新增定位提供者驱动的定位形态 UI 用例（文案、按钮、配对隐藏、定位设置意图）。
- AC-0003：TICK-VALID，re_verified。bluetooth_switch 条目与修复动作经代码核对；重跑 ReadinessCheckupTest 通过，含三形态纯评估与修复意图断言。
- AC-0004：TICK-VALID，re_verified。battery_optimization 条目双态与修复动作经代码核对；重跑 ReadinessCheckupTest 通过，含电池优化意图断言。
- AC-0005：TICK-VALID，re_verified。`refreshStandbyMessage()` 与两处调用点经代码核对（f0001 已消除）；重跑 StandaloneStandbyUiTest 通过，含禁用→授权文案精确恢复断言。
- AC-0006：TICK-VALID，re_verified。通知栏急停与已授权待命路径未被本轮修复改动，面板电池/通知双态行保持；重跑 StandaloneStandbyUiTest 既有用例通过。
- AC-0007：TICK-VALID，trust_prior。依赖实施侧真机证据：MEIZU 20 上 revoke/grant 与 bt disable/enable 双向走查及还原确认记录在 progress.md 黑盒与实施笔记行；定位形态在 Android 16 属 API 31+ 平台豁免（ble_permissions.kt:40-46），其入口形态由重跑通过的提供者 UI 用例复验。

coverage = 6 / 7

verdict: PASS
