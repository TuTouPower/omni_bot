# Task review t0187（reviewer_focus: 测试）

- task：`t0187_full_ui_visual_redesign_permission_center`
- spec：`docs/tasks/t0187_full_ui_visual_redesign_permission_center/task.md`（关联 spec：`docs/specs/lan_bridge_fleet_control.md`）
- diff_anchor：`d3ed449d30d55eb51688bb68fde05d37a4ef82a6`
- target：`git diff d3ed449d30d55eb51688bb68fde05d37a4ef82a6`
- round：1
- reviewed_at：2026-12-12T17:09:07+08:00

reviewed_scope: ed85cb5d17ba1e5f

## Findings

### t0187_test_f0001 - 两界面接线、onResume 刷新与行点击无测试触达

- 严重度：minor
- 锚点：AC-0002（页面 onResume 后状态按系统最新授权刷新）、AC-0003（极简面板权限卡与设置页同源共用）
- 位置：`src/app/src/main/java/com/obot/app/ui/AgentSettingsActivity.kt:1252`、`src/app/src/main/java/com/obot/app/ui/AgentSettingsActivity.kt:892`、`src/app/src/main/java/com/obot/app/ui/bridge_home_activity.kt:267`、`src/app/src/main/java/com/obot/app/ui/permission_center_ui.kt:158`、`src/app/src/test/java/com/obot/app/ui/permission_center_ui_test.kt:62`
- 问题：新测只以裸 `LinearLayout`/`Activity` 直调 `buildRows` 与 `launchAuth`（含行内 `setOnClickListener` 的点击路径从未被点）。设置页 `llGroupPermissions` 的填充只挂在 `renderGroupedSummary`（`AgentSettingsActivity.kt:1260`），极简面板卡与计数文本只挂在 `renderReadiness`（`bridge_home_activity.kt:267`），全测试树无一例 inflate 后断言这两个分组或 `tvBridgePermissionSummary`；删除任一接线行或行点击监听，现行新测与既有测试仍全绿（`BridgeHomeUiTest`/`ObotVisualAndEndToEndTest` 只断言既有分组与功能）。onResume 刷新同理只有代码链路（`onResume → renderGroupedSummary → buildRows` 以新 `AndroidProbe` 重建），无回读断言。现行接线经查证正确且双机截图可见两界面行表，缺口为回归守卫而非行为缺陷。
- 建议：`BridgeHomeUiTest` 补权限卡存在性与汇总文本（`已授予 x/y 项可选权限`）断言；设置页用例补 `llGroupPermissions` 子行数与注册表一致断言及行内「去授权」点击后 intent 断言；onResume 刷新以授权前后两次状态对比断言。

### t0187_test_f0002 - AC-0001 可测试性声明的视觉资源断言未落地

- 严重度：minor
- 锚点：AC-0001（深色顶栏、品牌绿强调、≥16dp 圆角、View ID 不变）；`task.md:46` 可测试性声明
- 位置：`src/app/src/test/java/com/obot/app/ui/permission_center_ui_test.kt:1`、`src/app/src/main/res/values/colors.xml:7`、`src/app/src/main/res/drawable/bg_inset_group.xml:5`
- 问题：声明称以单测断言顶栏色、圆角下限、View ID 存在性覆盖可测部分，但新测文件零资源断言，既有 UI 测试也只 inflate 并按 ID 找视图验证功能（间接守住 ID 存在）。把 `app_header` 改回浅色或 `bg_inset_group` 圆角降回 13dp、卡片圆角降回 12dp，无测试变红。资源实物查证正确：浅/深 `app_header=#0D2233` 同值、分组 18dp、sheet 24dp、极简卡片 18dp、主页徽章换深底专用色，删除的 bridge 布局 ID 只是移入新头带容器（diff 中为删行+加行成对出现），双机截图呈深色顶栏与品牌绿按钮。
- 建议：补一条资源断言用例（颜色值相等、分组 drawable 圆角 ≥16dp、三界面关键 View ID 可 find）或修正声明口径为“仅截图人工确认”。

### t0187_test_f0003 - 特殊判定只有正例，负例与真实 AndroidProbe 无断言

- 严重度：minor
- 锚点：AC-0004（`files_all`/`notification_listener` 专用判定、其余走系统授权结果）
- 位置：`src/app/src/main/java/com/obot/app/ui/permission_center_ui.kt:40`、`src/app/src/main/java/com/obot/app/ui/permission_center_ui.kt:55`、`src/app/src/test/java/com/obot/app/ui/permission_center_ui_test.kt:29`、`src/app/src/test/java/com/obot/app/ui/permission_center_ui_test.kt:75`
- 问题：`FakeProbe` 正例确实真驱动 `isGranted` 的 `when` 分支、非绕过：授予集仅含 `READ_CONTACTS`、监听集合仅含本机包名，若 `files_all`/`notification_listener` 落入 `else` 走注册表权限谓词（`MANAGE_EXTERNAL_STORAGE`/`BIND_NOTIFICATION_LISTENER_SERVICE` 均不在授予集）断言必红，`grantedCount=3` 交叉锁定求和。但只有正例：监听集合放他机包名、文件探针为假等负例缺失，写成「集合非空即授予」的错误实现现行测试仍绿。真实 `AndroidProbe`（`Environment.isExternalStorageManager()`、`NotificationManagerCompat.getEnabledListenerPackages`、`checkSelfPermission`）仅在既有测试 inflate 两界面时被冒烟执行，无任何状态断言；其真机正值证据只有魅族截图中通知项「已授予」一行。已授予行也只断言含「已授予」文案，未断言无「去授权」入口。
- 建议：补负例（他机包入集、本机包不在集、`allFilesGranted=false`）与正反对照；以 Robolectric 影子置位 `AndroidProbe` 三通道各补一例。

### t0187_test_f0004 - SDK\<34 隐藏只测注册表、通知特殊拉起与 APP_SETTINGS 分支未测

- 严重度：minor
- 锚点：AC-0002（按 `auth_type` 正确拉起）、AC-0004（`media_partial` 仅 SDK≥34 展示）
- 位置：`src/app/src/test/java/com/obot/app/ui/permission_center_ui_test.kt:128`、`src/app/src/main/java/com/obot/app/ui/permission_center_ui.kt:172`、`src/app/src/test/java/com/obot/app/api/permission_framework_test.kt:115`
- 问题：sdk32 用例只断言 `PermissionRegistry.specs()` 不含 `media_partial`，未走 `buildRows` 断言行缺席（言称 hides 但测的是注册表层；因构建器直连注册表，推论成立）。两类 `@Config(sdk=[32]/[34])` 经本轮同批复跑互证真实生效：同批 6 例全绿而两类结论互斥，若配置失效同跑一个 SDK 必有一例红。拉起分流直接测了 runtime（通讯录→`PermissionRequestActivity`+权限集精确断言）与 `files_all`（动作+package URI 精确断言），但 `notification_listener` 的 SPECIAL_SETTINGS 拉起、`APP_SETTINGS` 分支（当前注册表无条目使用，风险低）无用例，后者是死代码式守卫缺口。`media_partial` 拉起配对与 33/34 注册边界由既有 `permission_framework_test` 覆盖（查证在案，本轮未复跑该类）。
- 建议：sdk32 用例补 `buildRows` 后按 tag 断言行缺席；补 `notification_listener` 拉起的动作精确断言。

### t0187_test_f0005 - AC-0006 证据链可信但留证不完整

- 严重度：minor
- 锚点：AC-0006 [deploy]（双机呈现新视觉、权限入口可达、状态与系统设置一致、截图留证）
- 位置：`docs/tasks/t0187_full_ui_visual_redesign_permission_center/progress.md:36`
- 问题：笔记所指截图实际存于会话临时目录（`/private/var/folders/gy/lhhdcfps1r9426vydlnn1gnc0000gn/T/opencode/t0187/`，1080×2400 共 7 张），本轮逐张目检属实：魅族极简面板深色头带与品牌绿按钮、通讯录系统弹窗压在权限行表上（表内含 `media_partial` 行，与魅族 SDK≥34 一致）、通知项真实「已授予」；红米主页深色顶栏与徽章、设置页权限分区 11 项无 `media_partial`（与 SDK\<34 注册表 11 条一致）。但路径只记相对名、文件不在仓内，过期即失；三处子句无截图闭环：汇总计数行（`tvBridgePermissionSummary`）未入镜（魅族 dump 无「项可选权限」文本）、弹窗返回未授予前后的 onResume 刷新无前后对照、逐项状态与系统设置页一致无并排截图（只能由行表本身与真机通知正值旁证）。笔记表述与实物相符、无虚报，缺口在留证完备性。
- 建议：关键截图（双机主页、设置权限分区、通讯录弹窗）转存任务证据目录并在笔记记绝对路径；后续真机验收补汇总行与授权后返回刷新各一镜。

## 结论

- 改测方向复核：无「就地改旧预期迁就实现」。`git diff d3ed449 --name-only` 核实既有测试文件零改动（`src/test` 下仅新增 `permission_center_ui_test.kt`），本审查实测范围内 4 个既有类原样全绿。新测断言取向合规：标题以 `PermissionRegistry.specs()` 动态比对（非抄死当前输出）、授予计数 3 由探针场景推导、拉起断言精确到组件类名/权限集/动作/package URI。两处镜像式断言属可接受范畴而非迁就：状态文案字面量「未授予 · 系统弹窗授权」是 AC-0002 的用户可见契约本身；行数公式 `specs.size*2-1` 编码了分隔线交替的实现结构，实现改版时需同步（脆性提示，不立 finding）。
- 注入点真实性：`FakeProbe` 只替换平台探针三通道，被测 `when` 分流、`PermissionRegistry.isGranted` 谓词、行构建与计数均为生产代码执行（见 f0003 鉴别分析）；拉起用例走真实 `PermissionRequestActivity.request` 与系统设置 intent，仅在 Robolectric 影子层断言不真正弹窗（与任务「有意不测」口径一致）。SDK 双配置经同批互斥结论互证生效（见 f0004）。
- 独立复跑证据（未跑全量）：`JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home ANDROID_HOME=/opt/homebrew/share/android-commandlinetools ./src/gradlew -p src :app:testStandaloneDebugUnitTest --tests "com.obot.app.ui.PermissionCenterUiTest" --tests "com.obot.app.ui.PermissionCenterPartialMediaUiTest"` → BUILD SUCCESSFUL，`PermissionCenterUiTest` 5 例 + `PermissionCenterPartialMediaUiTest` 1 例全绿；同命令续跑既有类 `BridgeHomeUiTest`（16）、`StandaloneStandbyUiTest`（13）、`ObotVisualAndEndToEndTest`（2）、`ReadinessCheckupTest`（31）→ BUILD SUCCESSFUL，全绿共 62 例。四类失败/错误/跳过均为 0（读 `testStandaloneDebugUnitTest/*.xml` 核实）。合计复跑 68 例。
- 覆盖总览：AC-0001 只有既有测试间接覆盖（ID/功能）+ 资源实物查证，直接视觉断言缺位（f0002）；AC-0002 构建器与两类拉起直接覆盖，设置接线/onResume/行点击无覆盖（f0001、f0004）；AC-0003 同源性由两界面共调同一构建器代码查证 + 魅族真机点击弹窗留证，桥接线与汇总文本无断言（f0001）；AC-0004 特殊判定正例直接命中两分支，负例与真实探针无覆盖（f0003）；AC-0005 既有 62 例复跑全绿且零改动，覆盖真实；AC-0006 截图目检属实，三处子句留证缺口（f0005）。无 AC 完全无证据、无假绿。
- 未进表的提示：`statuses`/`grantedCount` 以默认参数绑定真实 `AndroidProbe` 的路径在既有 inflate 测试中被执行过（冒烟），构造不崩溃即旁证，若 f0003 补齐探针断言可一并锁定。
- 总体判断：5 条均为 minor 覆盖补强，现行实现经代码查证与双机截图均正确，无未解决 critical/important，六条 AC 的打勾有证据支撑。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。三界面资源实物（`#0D2233`、18dp/24dp 圆角、徽章新色）与 ID 保留经 diff 查证，既有 inflate 类复跑通过，双机截图呈统一新视觉；资源断言缺口见 f0002。
- AC-0002：TICK-VALID，re_verified。新测逐项标题/状态/两类拉起精确断言复跑通过（6 例），设置页分区接线与 onResume 链路代码查证成立、红米设置截图 11 项状态与系统口径一致；接线与刷新断言缺口见 f0001、f0004。
- AC-0003：TICK-VALID，re_verified。两界面共用 `PermissionCenterUi.buildRows/grantedCount` 代码同源，新测以假探针锁定计数逻辑，魅族截图权限卡逐项行且通讯录点击拉起系统弹窗、①②同屏保留；汇总文本断言缺口见 f0001、f0005。
- AC-0004：TICK-VALID，re_verified。假探针鉴别性命中 `files_all`/`notification_listener` 专用分支（见结论），sdk34 行在场、sdk32 注册表缺席同批互证，魅族通知行真机正值与红米 11 项（无 `media_partial`）互证；负例缺口见 f0003、f0004。
- AC-0005：TICK-VALID，re_verified。既有测试文件零改动（diff 核实），定向复跑 4 类 62 例全绿，待命/告警/聊天/急停/设置分组语义未放宽。
- AC-0006：TICK-VALID，re_verified。双机 7 张截图目检属实：魅族深色顶栏+权限行表+通讯录系统弹窗，红米深色主页+设置权限分区 11 项；自动化不可达部分与声明一致，留证完备性见 f0005。

coverage = 6 / 6

verdict: PASS

## Round 2 (2026-12-12T17:18:46+08:00)

reviewed_scope: bb8b24005f5ade47

### 前轮 finding 复核

- `t0187_test_f0001`（两界面接线、onResume 刷新与行点击）：**已消除**。新增 `PermissionCenterWiringUiTest` 两例真装配页面后断言：极简面板 `llBridgePermissions` 子视图非空、汇总计数可解析、通讯录行初始「去授权」；经 `shadowOf(application).grantPermissions(READ_CONTACTS)` 置位后 `controller.resume()`+`idle()`，行翻「已授予」且汇总计数恰 +1。设置页同理以 `READ_SMS` 驱动 `llGroupPermissions` 行翻转。删接线行必红原理成立：删 `bridge_home_activity.kt:282` 的 `buildRows` 调用，子视图数归零且汇总文本为空（正则不匹配）双双变红；删 `AgentSettingsActivity.kt:1260` 同理子视图归零。删 onResume 刷新链（设置页 `:897` 调 `renderGroupedSummary`）亦必红——授权置位不产生新的状态流 emission，`idle()` 无其他重绘触发源，且 `setup()` 后活动已 resumed、复跑通过本身证明 `resume()` 回路真实重走 `render→buildRows`（若为空转，授权后行文案断言必红）。另新测 `grantedRowAction_isNotClickable` 以 `hasOnClickListeners()` 锁已授予行不可点、未授予行可点的不对称。残留子句（不立案，见末尾提示）：页面级子视图只断言非空未断言等于注册表全量（构建器单测已锁全量）、行点击未以 `performClick` 端到端验 intent（监听器本体仅一行 `launchAuth` 直调、且有真机弹窗留证，风险低）。
- `t0187_test_f0002`（视觉资源断言）：**已消除**。新增 `PermissionResourcesUiTest` 两例真读资源：`ContextCompat.getColor(R.color.app_header/app_input_bar)==0xFF0D2233` 精确锁定深墨顶栏与输入栏（改回浅色即红），`bg_inset_group` 经 `getDrawable` 取 `GradientDrawable.cornerRadius` 断言 ≥16dp（降回 13dp 即红），可测试性声明承诺的顶栏色/圆角下限自此有回归守卫。残留（不立案）：只测默认限定资源（深色 `values-night` 同值靠目检，任务本就声明深色不逐色验收）、极简卡片 `cardCornerRadius=18dp` 与 sheet 24dp 未入断言（布局目检在案）。
- `t0187_test_f0003`（特殊判定负例与真实探针）：**基本消除**。`specialSpecs_negativeProbesStayDenied` 补鉴别性负例：授予集含 `MANAGE_EXTERNAL_STORAGE` 但全文件探针为假、监听集只含他应用包名，两条专用分支均断言仍「去授权」——误读权限串实现与「监听集合非空即授予」实现分别在此变红，正例+负例合起来锁死成员判定语义。真实探针的运行时通道升级为真路径验证：接线测试以 shadow 授权置位驱动页面行为，`AndroidProbe.isPermissionGranted`（`checkSelfPermission`）的假→真翻转在页面级被真实执行并断言。残留（不立案）：`files_all` 与通知监听两通道仍只在假探针下验证，真值旁证为魅族截图通知行「已授予」；若后续为这两通道补 Robolectric 影子置位可彻底闭环。
- `t0187_test_f0004`（SDK 行级缺席与拉起分流）：**已消除**。sdk32 用例补构建器层断言：`buildRows` 后按 tag 查 `media_partial` 行确为 null，与 sdk34 行在场用例成对，行级隐藏自此直接锁定。`notificationRow_actionLaunchesListenerSettings` 以动作精确断言补齐 SPECIAL_SETTINGS 第二类拉起；`appSettingsAuthType_launchesAppDetails` 以合成规格条目隔离测 APP_SETTINGS 分支，断言动作与 package URI 精确值——合成条目是按 `authType` 分派的正当单元隔离（生产 `when` 分支真实执行），非假绿。
- `t0187_test_f0005`（AC-0006 留证）：**已消除**。四张截图已入仓 `evidence/`（`meizu_minimal_panel`、`meizu_permission_dialog`、`redmi_full_home`、`redmi_permission_center`，均 1080×2400）；其中弹窗/红米两张与 Round 1 临时原图字节一致（`cmp` 核实弹窗图相同），魅族主页图为 inset 修复后复拍（状态栏时间 17:14、标题完整不遮挡）。汇总计数行与 onResume 刷新两处原截图缺口，现由接线自动化用例从逻辑面锁定，部署面留证与自动化证据互补。

### 结论

- 改测方向复核：无迁就、无脆弱新增。既有测试文件仍零改动（`git diff d3ed449` 中 `src/test` 仅 `permission_center_ui_test.kt` 一文扩充，页面级/资源级均为新增类）；总结数断言取相对增量（授权前后差 +1）而非抄死绝对值，对默认授予基线鲁棒；接线用例 `@After` 规范清理测试缝（`clearTestOverrides`、恢复 `secretStoreFactory`、`resetForTest`），无跨例污染。精确十六进制色值断言是设计令牌锁定（`app_header=#0D2233` 为既定视觉契约），可接受。连带生产改动 `buildRows` 单次探针返回计数并由极简面板消费，汇总与逐行同源，接线用例同时锁住这条新路径。
- 复跑证据（未跑全量）：`JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home ANDROID_HOME=/opt/homebrew/share/android-commandlinetools ./src/gradlew -p src :app:testStandaloneDebugUnitTest --tests "com.obot.app.ui.PermissionCenterUiTest" --tests "com.obot.app.ui.PermissionCenterPartialMediaUiTest" --tests "com.obot.app.ui.PermissionCenterWiringUiTest" --tests "com.obot.app.ui.PermissionResourcesUiTest" --tests "com.obot.app.ui.BridgeHomeUiTest"` → BUILD SUCCESSFUL，`PermissionCenterUiTest` 9 例、`PermissionCenterPartialMediaUiTest` 1 例、`PermissionCenterWiringUiTest` 2 例、`PermissionResourcesUiTest` 2 例（权限中心四类共 14 例）+ `BridgeHomeUiTest` 16 例 = 30 例全绿（失败/错误/跳过均为 0，读 XML 核实）。
- 未进表的提示：首跑合并五类时 `PermissionCenterWiringUiTest` 的 XML 结果一度写入失败（0 字节，其余四类已全绿写盘），且耗时异常偏长；单独重跑该类通过后、合并五类复跑亦全绿，现象疑为并发构建共用同一 `build/` 目录冲突而非用例失败，不立案。余下残留子句见各条复核（行 `performClick`、深色资源限定与卡片圆角、特殊两通道真实探针影子），均为低风险补强，现行实现均经查证或真机留证正确。
- 总体判断：五条前轮 finding 主体全部真实消除（f0003 为基本消除，两特殊通道真机旁证），无新发现，Round 1 的 PASS 结论在补强后更坚固。

### AC 复验方式（Round 2 更新）

- AC-0001：TICK-VALID，re_verified。覆盖升级：由「间接覆盖」升为直接资源断言（深墨色值+分组圆角下限）叠加既有 ID inflate 与双机截图。
- AC-0002：TICK-VALID，re_verified。覆盖升级：构建器/拉起直测之上，新增设置页页面级接线与 shadow 授权后 onResume 刷新翻转断言。
- AC-0003：TICK-VALID，re_verified。覆盖升级：极简面板接线、汇总计数随授权 +1 与行文案同批页面级锁定，真机点击留证保持。
- AC-0004：TICK-VALID，re_verified。覆盖升级：特殊判定正负对照、SDK\<34 行级缺席、notification 与 APP_SETTINGS 拉起均有断言，运行时通道经真实探针路径验证（特殊两通道仍以假探针+真机正值为据）。
- AC-0005：TICK-VALID，re_verified。既有测试文件仍零改动，本轮抽查 `BridgeHomeUiTest` 16 例复跑全绿；Round 1 其余三类 46 例结论保持。
- AC-0006：TICK-VALID，re_verified。四张真机截图入仓 `evidence/` 并目检属实，刷新与计数子句由接线自动化补强。

coverage = 6 / 6

verdict: PASS

## Round 3 (2026-12-12T17:20:36+08:00)

- 格式化范围确认：本轮仅对 `progress.md`/`review_code.md`/`review_test.md` 运行 `md_format.py --changed`，属 Markdown 排版漂移修复。测试文件本体未受影响——`permission_center_ui_test.kt` 修改时间仍为格式化之前的 17:12、行数与 Round 2 复核时一致（331 行），`md_format` 只读写 Markdown 文件。
- Round 2 结论确认未变：通读格式化后的 Round 2 节（五条复核、复跑证据与 AC 复验）语义完整，仅排版与转义规范化（如 `SDK\<34`），无字面改写。五条裁定保持不变：`t0187_test_f0001` 已消除、`t0187_test_f0002` 已消除、`t0187_test_f0003` 基本消除、`t0187_test_f0004` 已消除、`t0187_test_f0005` 已消除；`coverage = 6 / 6`、六条 AC 的 `TICK-VALID` 与 Round 2 的 PASS 结论均保持。
- 验证方式：按本轮要求不重跑测试；Round 2 的 30 例定向复跑证据仍为最近的测试证据，格式化不触及代码与测试本体，不影响其有效性。追加本节后已运行 `python3 .repo_template/scripts/md_format.py --changed` 确保报告不再漂移。

coverage = 6 / 6

verdict: PASS

## Round 4 (2026-12-12T17:22:41+08:00)

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。直接资源断言锁定深墨顶栏色与分组圆角下限，叠加既有 ID inflate 与双机截图。
- AC-0002：TICK-VALID，re_verified。设置页页面级接线与 shadow 授权后 onResume 刷新翻转均有页面级断言，拉起分流精确断言在案。
- AC-0003：TICK-VALID，re_verified。极简面板接线、汇总计数随授权增一与行文案同批锁定，真机点击拉起留证保持。
- AC-0004：TICK-VALID，re_verified。特殊判定正负对照、SDK\<34 行级缺席与运行时真探针通道均有断言，特殊两通道以假探针加真机正值为据。
- AC-0005：TICK-VALID，re_verified。既有测试文件零改动，Round 2 抽查界面类复跑全绿，Round 1 其余回归类结论保持。
- AC-0006：TICK-VALID，re_verified。四张真机截图入仓 evidence 并目检属实，刷新与计数子句由接线自动化补强。

coverage = 6 / 6

verdict: PASS

## Round 5 (2026-12-12T17:25:57+08:00)

reviewed_scope: 076617f5df1e27a0

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。直接资源断言锁定深墨顶栏色与分组圆角下限，叠加既有 ID inflate 与双机截图。
- AC-0002：TICK-VALID，re_verified。设置页页面级接线与 shadow 授权后 onResume 刷新翻转均有页面级断言，拉起分流精确断言在案。
- AC-0003：TICK-VALID，re_verified。极简面板接线、汇总计数随授权增一与行文案同批锁定，真机点击拉起留证保持。
- AC-0004：TICK-VALID，re_verified。特殊判定正负对照、SDK\<34 行级缺席与运行时真探针通道均有断言，特殊两通道以假探针加真机正值为据。
- AC-0005：TICK-VALID，re_verified。既有测试文件零改动，Round 2 抽查界面类复跑全绿，Round 1 其余回归类结论保持。
- AC-0006：TICK-VALID，re_verified。四张真机截图入仓 evidence 并目检属实，刷新与计数子句由接线自动化补强。

coverage = 6 / 6

verdict: PASS
