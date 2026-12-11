# Task spec

## 背景

- 现象：新用户全流程走查（魅族 App 清数据后默认态）发现四项不一致：(1) 系统无障碍列表显示「欧宝画面采集」而应用名为「欧宝」，并多出一行「欧宝画面采集快捷方式」；(2) 无障碍实际已启用并绑定后，电脑控制端按钮仍显示绿色可点的「一键自愈」；(3) 点击该按钮弹出系统设置，且落点是 Flyme 的「辅助功能」页而非 App 文案所称「无障碍」页；(4) 板子已上电且系统层已配对时，点「选板连接」6 秒短扫仍报「未发现 AI Fei 设备」。
- 影响：首次设置用户无法判断无障碍真实开关状态，易被带离 App 反复进系统页；「快捷方式」行易被误开（开启后双音量键快捷开关可能误关服务）；已配对过的板在清数据/重装后经选板入口不可达，只能靠长按 BOOT 8 秒解绑绕行。范围含共用主源（standalone 与 bridge 两变体均受影响），不含测试 App。
- 根因：已确认同类位点清单：命名——`res/values/strings.xml` 中 `app_name=欧宝` 与 `accessibility_service_label=欧宝画面采集` 分离定义，`AndroidManifest.xml:106` 服务 label 引用后者，系统列表行与快捷方式行（=label+「快捷方式」，系统生成，非 App 功能；本机 dumpsys shortcut target=null、快捷键表为空，即当前未分配已关闭，App 无法删除 Flyme 系统行）均由该 label 派生；硬编码同名文案五处：`AgentSettingsActivity.kt:808,1896`、`bridge_home_activity.kt:213`、`readiness_checkup.kt:257`、`accessibility_self_heal.kt:48`。已绑定按钮——`bridge_home_activity.kt:200-202` bound 分支状态文案正确但按钮仍标「一键自愈」且未 disabled（对照 :228-229 电池/通知完成分支置灰），点击经 `fixAccessibility():307-319` 在 decide=NONE（`accessibility_self_heal.kt:30-32`）时不返回、落入打开系统设置；魅族对标准 `ACTION_ACCESSIBILITY_SETTINGS` 的解析为 `FlymeAccessibilitySettingsActivity`（页面名「辅助功能」，设备 resolve-activity 实证），标准 Intent 无误、系统页名不可被 App 改，只能改 App 文案泛化。选板发现——`BoardBleScanner` 6 秒短扫仅收广播名 `AI Fei-*`（`board_scanner.kt:124-181`），`BridgeHomeActivity.offerBoardCandidates():360-369` 无已配对候选 fallback；固件 `pairing_window.h:51-53` 有 owner 时应广播，但 `ble_hid.h:320,329` 仅 idle（无 peer）时广播，系统 HOGP 先连走已配对板（dumpsys HOGP state=2）后停播，扫描窗内无广播名；本机权限/蓝牙/定位实测正常（BLUETOOTH_SCAN/CONNECT 已授予、bluetooth_on=1、location_mode=3），排除前置拦截。
- 测试缺口：现有 `bridge_home_ui_test` bound 用例仅断言状态文本与按钮非空（该文件 :122,130），未断言 bound 时按钮禁用/文案/点击不跳转；无资源一致性断言钉住 app_name 与 accessibility_service_label 及全仓硬编码同名字符串；无 Flyme 落点文案断言；无「扫描为空但存在已配对 AI Fei 板」的选板候选测试。应补：Robolectric UI 测试覆盖 bound 分支按钮状态与点击行为；资源/源码一致性检查（单测读 resources 或门禁 grep）；选板候选合并纯函数测试（扫描空+已配对 AI Fei 应列出、非 AI Fei 已配对不列）。
- 线索：`.scratch/accessibility_label_repro.sh`（已执行：app_name 与 label 分离定义、Manifest 引用、五处硬编码清单）；魅族设备证据：`dumpsys accessibility` Bound/Enabled 含「欧宝画面采集」且 shortcut target=null；`cmd package resolve-activity -a android.settings.ACCESSIBILITY_SETTINGS` 落点 FlymeAccessibilitySettingsActivity；`dumpsys bluetooth_manager` HOGP state=2。

## 拟定交互方案（2026-12-12 走查确认，非契约区）

- 命名统一：无障碍服务在系统列表显示为「欧宝」，与应用名一致；服务详情描述保留用途说明（仅执行任务时按需读取屏幕画面，绝不申请手势点击权限）。App 内全部指路文案引用同一名称，不再硬编码「欧宝画面采集」。改名后系统派生出的快捷方式行自然显示「欧宝快捷方式」。
- 状态驱动单按钮：未开启显示「去开启」主按钮；已登记未绑定显示「去系统设置重开一次」；已绑定显示完成态「已开启」并置灰禁用、不可点、不跳转，与电池/通知两项完成态一致。普通用户路径不承诺「一键自愈」；自愈重绑仅在已授予系统安全设置权限时可用，不作为首次设置主路径。
- 跳设置前指引卡：点「去开启」先在 App 内展示三步定位（系统设置 → 辅助功能/无障碍 → 已安装服务 → 认准「欧宝」行开启开关），页面名双写适配厂商差异（Flyme 为「辅助功能」，AOSP 为「无障碍」）；同页「快捷方式」行明示保持关闭、无需操作。标准 Intent 只能落到厂商辅助功能页，不伪造直达服务页的假象。
- 返回闭环：从系统设置返回后自动重算状态并刷新文案与按钮，用户无需猜测是否生效。
- 快捷方式处置：该行为系统生成，App 无法删除；当前本机未分配（target=null）即已关闭，保持关闭即可，引导文案防误开（开启后双音量键快捷开关可能误关服务）。
- 选板入口：候选取广播扫描与已配对名单的并集并按设备地址去重；已配对板被系统先连走、不广播时仍可选直连；未配对新板仍走扫描发现。
