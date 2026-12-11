# Task review t0177（reviewer_focus: 代码）

- task：`t0177_standalone_minimal_mode_toggle`
- spec：`docs/tasks/t0177_standalone_minimal_mode_toggle/task.md`
- diff_anchor：`07bf1f03d4ccd182fb28e9d7e64efb4fc4a9adb0`
- target：`git diff 07bf1f03d4ccd182fb28e9d7e64efb4fc4a9adb0`
- round：1
- reviewed_at：2026-12-11T23:52:03+08:00

reviewed_scope: 5b91dcf44f16732d

## Findings

### t0177_code_f0001 - standalone 下 BridgeHomeActivity 缺 singleTask，重复入口堆叠面板实例

- 严重度：minor
- 锚点：AC-0003 重定向行为可观察缺陷（导航栈）
- 位置：`src/app/src/main/AndroidManifest.xml:91`；`src/app/src/main/java/com/obot/app/ui/MainActivity.kt:172`、`src/app/src/main/java/com/obot/app/ui/MainActivity.kt:273`、`src/app/src/main/java/com/obot/app/ui/MainActivity.kt:320`
- 问题：主清单声明的 `BridgeHomeActivity` 无 `launchMode`（默认 standard）。bridge 变体靠 `src/app/src/bridge/AndroidManifest.xml:29` 叠加 `singleTask` 免除堆叠，standalone 合并结果无此属性。极简稳态下每次经 launcher/NFC/USB 进入，`MainActivity` 新建实例重定向再 `startActivity` 一次即新增一个面板实例并 `finish` 自身，旧面板不清除；返回键需逐个退出重复面板。切回全功能后经 launcher 新建的 `MainActivity` 压在旧面板之上，按返回又复活底层极简面板，再按一次才退出。
- 建议：主清单声明补 `android:launchMode="singleTask"`（bridge 清单同名声明可保留、合并无冲突），或三处重定向意图加 `FLAG_ACTIVITY_CLEAR_TOP | FLAG_ACTIVITY_SINGLE_TOP`。

### t0177_code_f0002 - standalone 下 BridgeHomeActivity 无必要 exported=true

- 严重度：minor
- 锚点：行为缺陷（多余外部入口）
- 位置：`src/app/src/main/AndroidManifest.xml:93`
- 问题：standalone 合并清单中该面板 `exported="true"` 且无 intent-filter，任意外部应用可显式启动面板（保存身份、电脑控制开关、固件升级、硬急停等操作面）。同应用显式启动不要求 exported；bridge 变体的 exported 由其自身清单 LAUNCHER 声明满足。
- 建议：主清单声明改为 `exported="false"`，bridge 清单保持 `exported="true"` 不变。

### t0177_code_f0003 - 设置 UI 备份恢复覆盖 minimalMode，与 API 导入保留语义不一致

- 严重度：minor
- 锚点：契约区范围「备份导入保留当前设备侧选择（不被备份覆盖）」
- 位置：`src/app/src/main/java/com/obot/app/ui/AgentSettingsActivity.kt:2060`；对照 `src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt:516`、`src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt:536`
- 问题：API 导入经 merge 回填当前侧 `minimalMode`，保留语义成立；设置页 UI 恢复走 `restoreBackup` 无 merge，整份替换含备份内 `minimalMode`。且 API 导出把该字段剥为 `false`，用设置 UI 恢复 API 备份会把极简设备翻转为全功能。当前 UI 恢复对话框已明示全量替换，未违反编号 AC，但与契约区无限定表述不一致。
- 建议：二选一：UI 恢复同样以 merge 保留当前侧 `minimalMode`；或修订契约区措辞明确仅 API 导入保留、UI 恢复为全量替换迁移语义。

### t0177_code_f0004 - 极简开关以陈旧整份快照直存，可回滚设置打开期间外部变更

- 严重度：minor
- 锚点：行为缺陷（并发状态一致性，窗口可复现）
- 位置：`src/app/src/main/java/com/obot/app/ui/AgentSettingsActivity.kt:1165`、`src/app/src/main/java/com/obot/app/ui/AgentSettingsActivity.kt:1214`
- 问题：`persistMinimalModeToggle` 用 `currentConfig.copy(minimalMode=...)` 经 `saveConfig` 整份写回。设置页打开后若外部 API PATCH 改了端口等字段，再拨该开关会以旧快照覆写。同文件较新的电脑控制/身份路径（`AgentSettingsActivity.kt:1013`）先读新鲜基线再叠加增量。
- 建议：改走存储锁内增量更新（`LocalAgentStore.updateConfig { it.copy(minimalMode = enabled) }`），以返回值为准刷新 `currentConfig`。直存本身正确：绕过含 VLM 校验的 `validationError` 门禁才使未配模型的极简新装可切换，风险开关同路径在先，不要求改校验语义。

### t0177_code_f0005 - MainActivity 极简重定向谓词三处复制且 onCreate 在 setContentView 后才判定

- 严重度：minor
- 锚点：行为缺陷 + DRY（重复）
- 位置：`src/app/src/main/java/com/obot/app/ui/MainActivity.kt:168`、`src/app/src/main/java/com/obot/app/ui/MainActivity.kt:169`、`src/app/src/main/java/com/obot/app/ui/MainActivity.kt:270`、`src/app/src/main/java/com/obot/app/ui/MainActivity.kt:317`
- 问题：Edition 判定 + 配置读取 + 转发 extras 的 7 行块在 onCreate/onResume/onNewIntent 原样三份，谓词变更需同步三处，易分叉。onCreate 先 inflate 并 `setContentView` 聊天布局再判定重定向，转场期间可能闪现聊天主页且每次极简启动白付一次布局 inflate。
- 建议：抽 `redirectToMinimalPanelIfEnabled(): Boolean` 单一实现，三处调用；onCreate 判定点前移到 `setContentView` 之前（store 不依赖视图层）。

## 结论

- 本轮新发现：5 条，均为 minor，无 critical / important。
- 逃生通道核查（无 finding）：极简稳态下用户总能回到设置关闭极简——standalone 面板设置按钮可见并跳转设置页（`src/app/src/main/java/com/obot/app/ui/bridge_home_activity.kt:115`，bridge 版 `BuildConfig.EDITION == "bridge"` 时 GONE）；设置页本身不受极简门禁，开关位于「电脑控制与风险拦截」面板（`src/app/src/main/res/layout/include_settings_sheets.xml:1219`）且直存落盘、失败回滚重绘（`AgentSettingsActivity.kt:1163`）。从 Main 打开设置后开极简，按返回触发 onResume 重定向进面板；从面板进设置关极简后按返回停在面板（需再按返回或点 launcher 才见聊天主页，属 f0001 同族导航不洁，非陷阱）。无重定向回环：面板不启动 Main，Main 每次重定向后自 finish。NFC/USB 唤醒意图在极简下随重定向落面板，extras 已转发但 action/data 未拷贝、面板不消费 `WakeIntentRouter`，即 NFC/USB 的自动待命在极简失效；硬件唤醒词走服务侧路径不受影响，与契约「仅收口 UI 入口与上述 API 路由」及 bridge 既有面板先例一致，记范围观察不计 finding。
- 配置语义核查（无 finding）：新鲜默认 `true`（`src/app/src/main/java/com/obot/app/agent/agent_config.kt:48`）；编码写入 `minimal_mode`（`src/app/src/main/java/com/obot/app/agent/agent_state.kt:43`），缺字段解码 `false`（`agent_state.kt:144`），存量升级不变全功能；API PATCH 设置的候选拷贝未列该字段、不会重置（`src/app/src/main/java/com/obot/app/api/open_api_controller.kt:658`）；设置页其余保存路径均 `currentConfig.copy` 保留该字段。
- 控制器门禁核查（无 finding）：极简门在路由规格匹配之前（`open_api_controller.kt:104` 在 `:122` 之前），与既有 bridge 门同placement，前缀族内未登记子路径亦回 501；`health`/空路径不被 `BridgeUnsupportedRoutes.matches` 命中（`src/app/src/main/java/com/obot/app/api/api_edition.kt:28`），受控端路由不变；bridge 版先行返回 `UNSUPPORTED_IN_BRIDGE`，优先级正确。
- 清单合并核查：standalone 合并结果 = 主清单（Main LAUNCHER+singleTask、BridgeHome 无 filter）；bridge 合并结果 = 主清单减 MainActivity/AgentSettingsActivity、BridgeHome 叠加 LAUNCHER+USB filter 与 singleTask。合并本身无冲突，问题仅 f0001/f0002 两项属性层。
- 未进表的提示：文件过大（`src/app/src/main/java/com/obot/app/ui/MainActivity.kt` 1015 行、增 21；`src/app/src/main/java/com/obot/app/ui/AgentSettingsActivity.kt` 2174 行、增 23；`src/app/src/main/java/com/obot/app/api/open_api_controller.kt` 1609 行、增 10；下沉后 `src/app/src/main/java/com/obot/app/ui/bridge_home_activity.kt` 471 行、净增 9），均为既有大文件小增量；性能：`minimalModeEnabled()` 每请求全量解码配置（`src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt:506`），含 health 探活，本地低频 API 下可接受，后续可缓存。
- 总体判断：AC 实现层成立，无 blocking finding，PASS；5 条 minor 待实施方按处置表处理。
- 系统性 follow-up：无。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`agent_config.kt:48` 新鲜默认 true，`agent_state.kt:144` 缺字段 false，`:43` 编码往返字段齐备。
- AC-0002：TICK-VALID，re_verified。`open_api_controller.kt:104` 极简门回 501 `UNSUPPORTED_IN_MINIMAL_MODE`，`api_edition.kt:25` 覆盖 tasks/vlm-profiles/wake-words 与 voice 两段，health 不命中。
- AC-0003：TICK-VALID，re_verified。开关直存落盘并回读一致（`AgentSettingsActivity.kt:1165`、`AgentSettingsActivity.kt:1214`），Main 三入口 edition 门控重定向（`MainActivity.kt:169`、`:270`、`:317`），面板设置入口按 edition 显隐（`bridge_home_activity.kt:115`）。
- AC-0004：TICK-VALID，trust_prior。依赖 `docs/tasks/t0177_standalone_minimal_mode_toggle/evidence/device_verify.json` 的升级默认全功能、开极简面板+501、关极简恢复三段记录与代码路径一致，本轮未做真机命令。
- AC-0005：TICK-VALID，trust_prior。依赖实施方记录的双变体与 testapp 全绿结论，本轮只读核查了 diff 内测试断言存在，未重跑构建。

coverage = 3 / 5

建议合并前人工抽查 trust_prior 项。

verdict: PASS

## Round 2 (2026-12-12T00:01:52+08:00)

reviewed_scope: 61c6f9ed0f365da7

### 前轮 finding 复核

- t0177_code_f0001：已消除。主清单 `src/app/src/main/AndroidManifest.xml:91` 的 `BridgeHomeActivity` 已补 `android:launchMode="singleTask"`（`:94`），standalone 合并结果同样 singleTask；bridge 清单 `src/app/src/bridge/AndroidManifest.xml:31` 同值声明。极简稳态重复进入经 `MainActivity.kt:263` helper 启动已有面板时走 singleTask 复用（`onNewIntent`），不再每次新建叠栈。
- t0177_code_f0002：已消除。主清单 `:93` 已改为 `android:exported="false"`；bridge 清单 `:30` 保持 `exported="true"` 并以 `:32` 的 `tools:replace="android:exported"` 覆盖主清单的 `false`。同应用显式 `Intent(this, BridgeHomeActivity::class.java)`（`MainActivity.kt:266`）不受 non-exported 限制，standalone 面板不再对任意外部应用可达。
- t0177_code_f0003：已消除。设置 UI 恢复路径在同一 IO 块内先记录恢复前选择（`AgentSettingsActivity.kt:2061` `minimalBefore`）、执行 `restoreBackup`（`:2062`）后回读（`:2063`），不一致时以 `restored.copy(minimalMode = minimalBefore)` 复写（`:2064` 至 `:2065`），与 API 导入 merge 保留当前侧 `minimalMode`（`src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt:524`、`:536`）语义一致。
- t0177_code_f0004：已消除（Round 1 复现场景）。`persistMinimalModeToggle` 在 copy 前先从 store 重读新鲜配置（`AgentSettingsActivity.kt:1165`），再以 `fresh.copy(minimalMode = enabled)` 直存（`:1166`）；设置页打开期间的外部 PATCH 不再被页内旧快照回滚。`saveOpenApiConfig`（`:1215`）落盘后同步 `currentConfig`，后续渲染与之一致。
- t0177_code_f0005：已消除。重定向谓词已单点抽为 `redirectToMinimalHomeIfNeeded()`（`MainActivity.kt:263` 至 `:269`，edition 门 `:264`、读配置 `:265`、转发 extras 并 `finish()` `:266` 至 `:267`），三处入口共用：`onCreate`（`:169`）、`onResume`（`:273`）、`onNewIntent`（`:314`，且在 `setIntent` `:313` 之后调用、转发的是新意图）。diff 内不再有三份复制的判定块。

### 清单合并核查（双变体静态合并，未跑真机）

- standalone（仅主清单合并）：`MainActivity` 为唯一 LAUNCHER 且 singleTask+exported=true（`src/app/src/main/AndroidManifest.xml:59` 至 `:66`）；`BridgeHomeActivity` exported=false、singleTask、无 intent-filter（`:91` 至 `:94`）。重定向的同应用显式启动正常，外部显式启动被拒，无重复 LAUNCHER。
- bridge（flavor overlay 叠加主清单，变体定义见 `src/app/build.gradle.kts:28` 至 `:36`）：`BridgeHomeActivity` 以 `tools:replace="android:exported"`（`src/app/src/bridge/AndroidManifest.xml:32`）使 overlay 的 `exported="true"` 赢回，仅覆盖该属性；`launchMode` 两清单同为 `singleTask`（主清单 `:94`、bridge `:31`），值相同不构成合并冲突、无需 replace；overlay 补 LAUNCHER 与 USB intent-filter（`:33` 至 `:42`）；根元素已声明 `xmlns:tools`（`:3`）。同时 `MainActivity` 被 `tools:node="remove"` 移除（`:17` 至 `:19`），bridge 合并结果仍为恰好一个 LAUNCHER 入口。两变体均无未解决的属性冲突或占位符残留。

### progress.md 处置表核对

- Round 1 处置表五条 code 行（t0177_code_f0001 至 f0005，均标 `已修`）与当前代码逐条相符：f0001 对应主清单 launchMode，f0002 对应主清单 exported=false 与 bridge 的 tools:replace，f0003 对应 restore IO 块的 minimalBefore 复写，f0004 对应 persistMinimalModeToggle 的 fresh 重读，f0005 对应 redirectToMinimalHomeIfNeeded 单点 helper。test 轴三行（t0177_test_f0001 至 f0003）的真实性属 test reviewer 职责，本轮代码轴不复核、不表态。

## 结论

- 本轮新发现：0 条（无新增 critical / important / minor finding）。
- 修复面扫描：清单合并（见上）、helper 三调用点（`onNewIntent` 先 `setIntent` 再转发，无旧意图问题）、恢复 IO 块（异常仍走既有 catch 提示，见 `AgentSettingsActivity.kt:2076` 至 `:2078`；成功后 `recreate()` `:2088` 回读配置）、开关 fresh 重读（仅当 load 抛错时回退 `currentConfig`，`AgentSettingsActivity.kt:1165`），均未引入可观测的新缺陷。
- 未进表的提示：文件过大既有项不变（`MainActivity.kt` 1006 行、`AgentSettingsActivity.kt` 2180 行、`open_api_controller.kt` 1609 行、`bridge_home_activity.kt` 471 行），本轮修复在这些文件上净增小、去重后 MainActivity 反减行数，不新进 finding 表；`onCreate` 中 helper 调用点仍在 `setContentView`（`MainActivity.kt:168`）之后（`:169`），但同一同步 onCreate 路径内即 `finish()` 返回、无可见帧绘制窗口，仅余一次布局 inflate 成本，未达 finding 阈值；极简开关的 fresh 重读与 `saveConfig` 为相邻两调用，Round 1 的页打开期陈旧快照复现路径已消除，页级窗口以外的理论交错未见可复现路径，不另立 finding。
- 总体判断：Round 1 五条 minor 全部已消除，本轮无新发现，PASS。
- 系统性 follow-up：无。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`agent_config.kt:48` 新鲜默认 true，`agent_state.kt:144` 缺字段 false，编码往返字段齐备，本轮修复未触及该路径。
- AC-0002：TICK-VALID，re_verified。`open_api_controller.kt:104` 极简门回 501 `UNSUPPORTED_IN_MINIMAL_MODE`，health 不命中门禁路由集。
- AC-0003：TICK-VALID，re_verified。开关经 fresh 重读后直存落盘（`AgentSettingsActivity.kt:1165` 至 `:1166`），`MainActivity.kt:263` helper 三入口重定向，面板设置入口按 edition 显隐（`bridge_home_activity.kt:115`）。
- AC-0004：TICK-VALID，trust_prior。依赖 `docs/tasks/t0177_standalone_minimal_mode_toggle/evidence/device_verify.json` 的升级默认全功能、开极简面板+501、关极简恢复三段记录与代码路径一致，本轮未做真机命令。
- AC-0005：TICK-VALID，trust_prior。依赖实施方记录的双变体与 testapp 全绿结论（`progress.md` 实施笔记）及 diff 内测试断言存在，本轮只读核查、未重跑构建。

coverage = 3 / 5

建议合并前人工抽查 trust_prior 项。

verdict: PASS
