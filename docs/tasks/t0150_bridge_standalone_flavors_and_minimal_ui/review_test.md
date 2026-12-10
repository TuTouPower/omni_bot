# Task review t0150（reviewer_focus: 测试）

- task：`t0150_bridge_standalone_flavors_and_minimal_ui`
- spec：`docs/tasks/t0150_bridge_standalone_flavors_and_minimal_ui/task.md`
- diff_anchor：`3ff87048381f5d1b5be315cdc37ae9222bd5f7b2`
- target：`git diff 3ff87048381f5d1b5be315cdc37ae9222bd5f7b2`
- round：1
- reviewed_at：2026-12-10T10:15:31+08:00

reviewed_scope: 60c859b47731fad7

## Findings

### t0150_test_f0001 - 首屏设备名/分组的初始回填没有断言，改名用例从空输入框开始编辑

- 严重度：minor
- 锚点：AC-0003「首屏展示设备名」；若 `render()` 停止回填身份字段，用例仍绿
- 位置：`src/app/src/testBridge/java/com/aiou/agent/ui/bridge_home_ui_test.kt:107`、`src/app/src/testBridge/java/com/aiou/agent/ui/bridge_home_ui_test.kt:136-160`
- 问题：首屏用例只断言 `tvBridgeDeviceId` 含 `device_id:`，没有断言 `etBridgeDeviceName` / `etBridgeDeviceGroup` 展示持久化的 `device_name` / `device_group`。改名用例虽然 seed 了 `deviceName = "旧名字"`、`deviceGroup = "旧分组"`，但启动后从未断言输入框初值，直接 `setText("桥-02")` 保存；若 `BridgeHomeActivity.render()` 不再把配置回填到两个 EditText，该用例仍会通过，AC-0003 的「展示设备名」只剩输入框存在性证据。
- 建议：改名用例在 `launch()` 后先断言 `etBridgeDeviceName.text == "旧名字"`、`etBridgeDeviceGroup.text == "旧分组"`，再执行编辑与保存。

### t0150_test_f0002 - 三项就绪与风险拦截状态只做非空/泛化子串断言，未锁定注入状态的取值

- 严重度：minor
- 锚点：AC-0003「无障碍/后台保活/外设三项状态」与「当前 `risk_guard_enabled` 状态提示」
- 位置：`src/app/src/testBridge/java/com/aiou/agent/ui/bridge_home_ui_test.kt:110-112`、`src/app/src/testBridge/java/com/aiou/agent/ui/bridge_home_ui_test.kt:120`
- 问题：`tvBridgeAccessibilityStatus` 与 `tvBridgePeripheralStatus` 仅 `isNotBlank()`；`tvBridgeKeepAliveStatus` 只断言含「电池优化」；`tvBridgeRiskGuardStatus` 只断言含「风险拦截」。生产文案的开启/关闭两个分支都含「风险拦截」，断言对两种状态都成立。用例已注入确定的 `AccessibilitySnapshot(serviceBound = true)`，完全有条件断言精确文案（「已开启并绑定，取屏待命可用」）。当前写法无法区分「状态正确渲染」与「任意非空文案」。
- 建议：对注入快照断言精确文案；分别 seed `riskGuardEnabled = false` / `true` 并断言「风险拦截已关闭」/「风险拦截已开启」；电池与通知两段分别断言。

### t0150_test_f0003 - bridge 501 路由矩阵硬编码，错误码期望取自生产常量而非 AC 字面量

- 严重度：minor
- 锚点：AC-0004「`/v1/tasks*`、`/v1/vlm-profiles*`、`/v1/voice/listen`、`/v1/voice/transcript`、`/v1/wake-words*` 均返回 501 与 `error_code="UNSUPPORTED_IN_BRIDGE"`」
- 位置：`src/app/src/testBridge/java/com/aiou/agent/api/bridge_api_edition_routing_test.kt:43-54`、`src/app/src/testBridge/java/com/aiou/agent/api/bridge_api_edition_routing_test.kt:60`；路由单一事实来源见 `src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:786`
- 问题：路由列表在测试里手工列举，没有从 `OpenApiController.ROUTE_SPECS` 派生。当前覆盖了每个门禁族的代表路径，但 `ROUTE_SPECS` 中的 `/v1/tasks/{task_id}/reply`、`/v1/tasks/{task_id}/stop`、`/v1/vlm-profiles/{id}/activate`、`/v1/vlm-profiles/{id}/probe` 等模板变体未被显式执行；当前 gate 按首段匹配，风险低，但新增同族路由不会自动进入矩阵。另 `error_code` 的期望值用 `BridgeUnsupportedRoutes.ERROR_CODE`，与实现同源：常量若被改成错误拼写，测试仍绿，而 AC 明确要求字面量 `UNSUPPORTED_IN_BRIDGE`。
- 建议：从 `ROUTE_SPECS` 过滤 `BridgeUnsupportedRoutes.matches` 的分段生成 501 矩阵；至少一处用字面量 `"UNSUPPORTED_IN_BRIDGE"` 断言，锁定外部契约。

### t0150_test_f0004 - standalone 变体的默认 edition 没有任何断言，所有共享用例都显式注入 STANDALONE

- 严重度：minor
- 锚点：AC-0004「`standalone` 变体下上述端点保持既有行为不变」；若 standalone flavor 的 `BuildConfig.EDITION` 误配为 `bridge`，`testStandaloneDebugUnitTest` 仍绿
- 位置：`src/app/src/test/java/com/aiou/agent/api/api_edition_standalone_routing_test.kt:24-27`；`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:243`、`:642`、`:662`、`:1100`、`:1126`
- 问题：共享单测统一显式传 `edition = ApiEdition.STANDALONE`（这是为让 `src/test` 在 bridge 变体下继续验证 standalone 语义的合理改动），但 `ApiEdition.current()` 的默认解析只有 bridge 变体的 `bridge build config resolves to bridge edition` 一处断言。若 standalone flavor 的 `BuildConfig.EDITION` 被误设为 `"bridge"`，standalone 变体实际会把 VLM/ASR 路由全部返回 501，而现有 `testStandaloneDebugUnitTest` 全部通过，形成 AC-0004 standalone 半边的假绿。
- 建议：增加共享断言 `ApiEdition.current().wireName == BuildConfig.FLAVOR`（两个变体下都成立），或补一个 `src/testStandalone` 用例断言 `ApiEdition.current() == ApiEdition.STANDALONE`。

### t0150_test_f0005 - 501 只经 `OpenApiController.handle` 断言，未经过真实 HTTP socket 状态行

- 严重度：minor
- 锚点：AC-0004「调用 ... 均返回 HTTP `501`」；若 `OpenApiHttpServer` 对 501 的状态行写出异常，controller 用例仍绿
- 位置：`src/app/src/testBridge/java/com/aiou/agent/api/bridge_api_edition_routing_test.kt:35-90`；HTTP 状态行写出见 `src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:342`，501 reason 映射见 `src/app/src/main/java/com/aiou/agent/api/open_api_models.kt:38`
- 问题：bridge 路由矩阵直接调用 `controller.handle(request)`，验证的是 `ApiHttpResponse.status`，不是真实 HTTP 响应。`ApiHttpResponse.reason()` 新增的 `501 -> "Not Implemented"` 没有任何用例锁定；共享 `OpenApiServerTest` 虽以真实 socket 验证 429/409/403 等状态，但那些控制器都显式注入 `STANDALONE`，不会走到 501 分支。
- 建议：在 bridge 变体（或显式 `edition = BRIDGE` 的 server 测试）起真实 socket，断言状态行 `HTTP/1.1 501 Not Implemented` 与 JSON body 的 `error_code`。

### t0150_test_f0006 - APK 结构门禁单测只用合成 entries，真实 APK 路径解析（find_apk / 合并 Manifest / zip 读取）未覆盖

- 严重度：minor
- 锚点：AC-0001 构建产物结构门禁；若 `find_apk` / `find_merged_manifest` / `read_entries` 选错变体或读错文件，pytest 门禁仍绿
- 位置：`tests/unit/test_verify_apk_flavors.py:56-99`；真实产物入口见 `scripts/verify_apk_flavors.py:173-245`
- 问题：4 个 pytest 用例直接向 `evaluate_bridge` / `evaluate_standalone` 注入合成 `entries` 与 `manifest_xml`，从不调用 `main()`、`find_apk()`、`find_merged_manifest()`、`read_entries()`。判定分支本身是可信的（ASR/JNI/体积/权限/固件 SHA 均覆盖），真实 zip 与合并 Manifest 检查由 Gradle `finalizedBy` 门禁承担；本轮已独立执行 `:app:verifyBridgeDebugArtifacts`、`:app:verifyBridgeReleaseArtifacts`、`:app:verifyStandaloneDebugArtifacts` 均 PASS，因此当前不阻断。缺口在于变体 APK 选择与 Manifest 选择逻辑没有离线用例兜底。
- 建议：补一个用临时目录 + 真实 zip 文件构造最小 APK 的集成用例，覆盖 `find_apk` 的变体/构建类型过滤与 `find_merged_manifest` 的选择。

## 结论

- 改测方向复核：无「迁就实现」的改测。`open_api_server_test.kt` 的 5 处仅新增 `edition = ApiEdition.STANDALONE` 以保留既有 standalone 语义，断言未改；`open_api_endpoints_test.kt` 仅扩充 VPN 接口样本；`MicrophoneForegroundServiceTypeTest.kt` 仅新增服务连接广播用例；无删断言、反转断言、注释断言、删测试或 `.skip`/`@Ignore`。上述 edition 注入确实收窄了 standalone 默认档位覆盖，已在 f0004 记录。
- 测试执行（独立复验）：`pytest tests/unit -q` → 463 passed；`pytest tests/unit/test_verify_apk_flavors.py -q` → 4 passed；`--rerun-tasks` 重跑 `:app:testBridgeDebugUnitTest`（632 tests / 87 classes）与 `:app:testStandaloneDebugUnitTest`（624 tests / 85 classes）均 0 fail / 0 error / 0 skipped；另执行 `:app:verifyBridgeDebugArtifacts`（bridge Debug 8,328,986 B / 7.94 MiB）、`:app:verifyBridgeReleaseArtifacts`（6,769,413 B）、`:app:verifyStandaloneDebugArtifacts`（117.89 MiB）及两个 `verify*BundledFirmware` 任务，全部 PASS。
- 本轮新发现：6 条（均为 minor）。
- 未进表的提示：bridge 合并 Manifest 的 launcher 切换为 `BridgeHomeActivity` 未纳入自动门禁（仅真机/人工证据）；`bridge keeps observation ...` 只抽样 `/v1/actions/back`，其余原子动作未逐条断言，但 gate 不按动作细分，风险低；`VerifyApkFlavors` 的 4MB 固件校验只能证明体积/hash/单槽，无法从二进制区分「无麦」构建变体，依赖 `build.sh --generic-4m` 与 sync 流程。
- 总体判断：AC-0001～AC-0004 的打勾由可复现的真实 APK 门禁、Robolectric UI 用例与双变体单测支撑，测试层仅余 minor；但 AC-0005 在 `task.md` 仍为 `- [ ]`，按规则记 `TICK-VOID`，故本轮 FAIL。
- 系统性 follow-up：`t0154`（扫码/选板免口令绑板真机验证）覆盖绑板子场景；AC-0005 剩余「bridge 首屏无障碍绑定稳定性 + 绑板后 `/v1/health` 外设信息」建议新立项，标题「bridge 变体真机首屏就绪与 AC-0005 闭环验证」，slug `bridge_device_readiness_real_device_verify`。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。独立运行 `:app:verifyBridgeDebugArtifacts` 与 `:app:verifyBridgeReleaseArtifacts`：8,328,986 B / 7.94 MiB 与 6,769,413 B 均 `< 15 MiB`，bridge APK 无 `assets/asr/`、0 个 `.so`、固件 `manifest.json`+`firmware.bin` 存在且字节数/SHA-256/4M 单槽均一致，合并 Manifest 无 `RECORD_AUDIO`/`FOREGROUND_SERVICE_MICROPHONE` 且无障碍服务仅 `specialUse`；`test_verify_apk_flavors.py` 4 个判定分支用例通过。
- AC-0002：TICK-VALID，re_verified。`--rerun-tasks` 重跑两变体单测：bridge 632 tests / 87 classes、standalone 624 tests / 85 classes，0 fail/error/skip；bridge APK 零 `.so`、零 `assets/asr/`，ASR/JNI 仅在 `src/standalone` 源集，`packageBridge*` 不依赖 `verifyAsrAssets`，故 bridge 打包不依赖离线模型；无模型条件下打包成功的实施侧记录作为补充证据。
- AC-0003：TICK-VALID，re_verified。`BridgeHomeUiTest` 3 个用例在 `testBridgeDebugUnitTest` 中通过，启动生产 `BridgeHomeActivity`，断言设备身份/局域网地址/三项就绪/电脑控制开关/风险提示/硬急停、全界面 EditText 仅两个身份字段、无聊天/VLM/唤醒词文案；改名与开关切换后经 `LocalAgentStore` 落盘，并保留 `vlmProfiles`、`activeVlmProfileId`、`hidToken`、`apiPort`。初始身份回填与状态取值断言不足见 f0001/f0002。
- AC-0004：TICK-VALID，re_verified。`BridgeApiEditionRoutingTest` 5 个用例与 `ApiEditionStandaloneRoutingTest` 3 个用例通过：`/v1/health` 返回 `edition=bridge`；tasks/vlm-profiles/voice listen+transcript/wake-words 共 10 个路由组合返回 501 + `UNSUPPORTED_IN_BRIDGE` + `edition=bridge`；standalone 显式版本下 tasks POST 202、vlm-profiles/wake-words/voice listen 200、voice transcript 维持 404；bridge 下 observation/actions/peripheral/speech/settings/log 均 2xx。standalone 变体默认档位未断言见 f0004，真实 socket 的 501 未断言见 f0005。
- AC-0005：TICK-VOID，trust_prior。`task.md` 中仍为 `- [ ]`；`progress.md` 仅留真机安装、权限无麦克风、launcher、`/v1/health` 返回 `edition=bridge` 的部分证据，绑板未完成且该机无障碍服务约 8～10 秒反复重连，AC-0005 全链路未闭环，只能依赖实施侧真机记录。

coverage = 4 / 5

verdict: FAIL

## Round 2 (2026-12-10T11:14:20+08:00)

reviewed_scope: a555f4e9de82285e

### 前轮 finding 复核

- `t0150_test_f0001`：**已消除**。`src/app/src/testBridge/java/com/aiou/agent/ui/bridge_home_ui_test.kt:169-177` 在 `launch()` 后先断言 `etBridgeDeviceName.text == "旧名字"`、`etBridgeDeviceGroup.text == "旧分组"`，再执行编辑保存；`BridgeHomeActivity` 不再回填身份字段时该用例转红。
- `t0150_test_f0002`：**修不彻底（残留 minor）**。无障碍 `:110-113`、未连外设 `:119-122` 已改为精确文案；新增 `risk guard status reflects both persisted branches`（`:206-222`）分别 seed `riskGuardEnabled=false/true` 并断言两条完整文案，双分支覆盖成立。残留：后台保活仍是 `电池优化：(已加入白名单|未加入白名单) ｜ 通知：(已允许|未允许)` 正则（`:114-118`），只锁定两段结构与分隔符，取值允许两态；若生产把 `isIgnoringBatteryOptimizations` 反转渲染，用例仍绿。Robolectric 下该两值确定，可直接断言精确文案。相对 Round 1 的 `contains("电池优化")` 属加强，不构成「换形式弱化」，故维持 minor。
- `t0150_test_f0003`：**已消除**。`bridge_api_edition_routing_test.kt:64-72` 从 `OpenApiController.ROUTE_SPECS` 过滤 `BridgeUnsupportedRoutes.matches` 派生矩阵，占位段经 `concretePath` 具体化，`/v1/tasks/{task_id}`、`/v1/tasks/{task_id}/reply`、`/v1/tasks/{task_id}/stop`、`/v1/vlm-profiles/{id}/*` 等模板变体均被逐条执行；`:76` 断言字面量 `"UNSUPPORTED_IN_BRIDGE"`；`:80-88` 反向断言 AC 点名的四条路由与 `voice/transcript` 必须落在矩阵内，派生逻辑被筛空即红。`/v1/voice/transcript` 未登记 `ROUTE_SPECS` 已显式补入并注释。
- `t0150_test_f0004`：**已消除**。`src/app/src/test/java/com/aiou/agent/api/api_edition_standalone_routing_test.kt:29-34` 断言 `BuildConfig.FLAVOR == ApiEdition.current().wireName`；该文件在共享 `src/test` 源集，两变体都执行。`ApiEdition.current()` 仅在 `EDITION == "bridge"` 时取 bridge，故 flavor 与 `EDITION` 任何错配（含拼写错误）都会转红。
- `t0150_test_f0005`：**已消除**。`bridge 501 over a real socket keeps the status line and typed body`（`bridge_api_edition_routing_test.kt:117-156`）启动真实 `OpenApiHttpServer` 与 loopback socket，断言状态行 `HTTP/1.1 501 Not Implemented` 及 body 的 `error_code`/`edition`；bridge 变体 638 tests 0 fail 实测通过，`ApiHttpResponse.reason()` 的 501 映射已被锁定。
- `t0150_test_f0006`：**已消除**。`tests/unit/test_verify_apk_flavors.py:147-186` 用临时目录构造真实 zip APK 与合并 Manifest，并放置 bridge Release、standalone Debug 干扰产物，断言 `find_apk` / `find_merged_manifest` / `read_entries` 选路正确且 `main()` 返回 0；`:189-208` 覆盖真实 APK 含 `assets/asr/` 返回 1 与变体目录缺失返回 2；`:214-221` 为真实产物联动。本轮 `pytest tests/unit/test_verify_apk_flavors.py -q` 为 `7 passed` 且无 skip，说明真实产物联动用例实际执行。
- 替换用例复核：`progress.md:65` 记录旧用例 `candidate fallback reports no device when bluetooth is unavailable` 的语义（把扫描失败当空列表）已被「回显真实失败原因」取代，整体替换为 `candidate fallback surfaces a real scan failure when bluetooth is unavailable` 并写明删除理由，符合「整体删除并说明理由」；新用例（`src/app/src/test/java/com/aiou/agent/ui/open_api_settings_ui_test.kt:116-140`）同时断言精确失败文案 `手机蓝牙未开启：` 与负向断言「不得停留在正在扫描」，比旧用例（仅断言空结果文案）更强。生产侧 `BoardScanFailure` 三态与「扫描成功但空候选」分支并存，未发生覆盖净损失。

### t0150_test_f0007 - bridge 已连接外设分支（USB/BLE 文案、广播名尾号、固件升级入口）无自动化覆盖

- 严重度：minor
- 锚点：契约区范围「外设连接（已连时区分显示 `USB 有线直连` 或蓝牙板广播名尾号及内置固件一键蓝牙升级入口；未连时提供「扫码绑板」与按 RSSI 信号排序的「选板连接」入口）」
- 位置：`src/app/src/bridge/java/com/aiou/agent/ui/bridge_home_activity.kt:218-228`、`:205-207`；用例 `src/app/src/testBridge/java/com/aiou/agent/ui/bridge_home_ui_test.kt:119-127`
- 问题：`BridgeHomeUiTest` 只注入未连接快照，断言 `未连接：可扫码绑板或按信号强弱选择 AI Fei 设备`。`peripheralSummary` 的 `USB_CDC` / `BLE_GATT` 两个已连接分支、`name.split('-').lastOrNull()` 的广播名尾号截取（长度 2..12 才采用）、以及已连接时 `btnBridgeFirmwareUpgrade` 显示 / `rowBridgePairingActions` 隐藏的互斥逻辑均无用例。尾号截取写错或升级入口永不显示时，现有 638 个用例仍全绿。
- 建议：在 `BridgeHomeUiTest` 追加两例，分别注入 `PeripheralStatusSnapshot(connected=true, transport=USB_CDC)` 与 `transport=BLE_GATT, deviceName="AI Fei-3F2A"`，断言 `USB 有线直连 · …` / `蓝牙已连接 · 3F2A · 板广播名 AI Fei-3F2A`，并断言固件升级按钮 `isShown`、配对行动区 `GONE`。

## 结论

- 前轮 finding 复核：`t0150_test_f0001` 已消除；`t0150_test_f0002` 修不彻底（保活取值仍为两态正则，残留 minor）；`t0150_test_f0003` / `f0004` / `f0005` / `f0006` 已消除。6 条中无 critical/important 残留。
- 改测方向复核：无「迁就实现」的改测。本轮测试改动全部为补强（`isNotBlank`/泛化子串 → 精确文案、硬编码路由表 → `ROUTE_SPECS` 派生、controller 直调 → 真实 socket、合成 entries → 真实 zip）。唯一行为断言改写是 `open_api_settings_ui_test` 由「未发现设备」改为「手机蓝牙未开启」，随生产 `BoardScanFailure` 语义同步且 `progress.md` 有归因，同时新增「不得停在扫描中」负向断言，属合法重定向。
- 本轮新发现：1 条（minor）。
- 未进表的提示：
    - `:app` 两个单测任务在 `--rerun-tasks` 下 4 次均失败（`java.lang.ClassNotFoundException`，失败用例数在 38/57/67/72 间波动，含 `BridgeHomeUiTest`、`OpenApiServerTest` 等），同参数 `:testapp:testDebugUnitTest` 正常；`--rerun-tasks` 跳过 `compileBridgeDebugUnitTestKotlin` 时 `processBridgeDebugUnitTestJavaRes` 直接失败。标准门禁命令（`docs/blueprint/testing.md` `test_cmd` 不含 `--rerun-tasks`）与「删除 test-results + `--no-build-cache`」的真实重跑均为 0 失败，故不影响 AC-0002 结论；但强制重编译后的任务顺序需单独排查，建议标题「:app 单测在 --rerun-tasks 下类加载失败排查」，slug `app_unit_test_rerun_classpath`。
    - 首屏「局域网地址」只断言 `startsWith("http://")`，IP 正确性依赖改名用例的端口断言与真机证据；`btnBridgeScanBoard.isShown || rowBridgePairingActions.visibility == VISIBLE` 为析取断言，信息量低。
    - 「一键自愈 / 电池优化 / 通知」三个按钮仅 `text.isNotBlank()`，未锁定动作语义与启用态。
    - bridge launcher 切换（`BridgeHomeActivity` 为唯一入口）仍只有真机 `dumpsys` 证据，无自动化门禁。
- 总体判断：前轮 6 条 test finding 5 条已消除、1 条残留 minor；本轮新增 1 条 minor，无 critical/important，AC 打勾均可独立复验，故 PASS。
- 系统性 follow-up：绑板真机闭环已有 `t0155`（`bridge_home_board_bond_device_verify`）；`--rerun-tasks` 类加载问题建议按上述标题新立项，非本 task 阻断项。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。独立运行 `:app:verifyBridgeDebugArtifacts` / `:app:verifyBridgeReleaseArtifacts` / `:app:verifyStandaloneDebugArtifacts` 全 PASS：bridge Debug 8,414,282 B（8.02 MiB）、Release 6,770,181 B（6.46 MiB）均 `< 15 MiB`，无 `assets/asr/`、无 sherpa-onnx/onnxruntime JNI，内置固件 785,648 B 单槽/字节数/SHA-256 一致，合并 Manifest 无 `RECORD_AUDIO`/`FOREGROUND_SERVICE_MICROPHONE` 且无障碍仅 `specialUse`；`pytest tests/unit/test_verify_apk_flavors.py -q` 7 passed。
- AC-0002：TICK-VALID，re_verified。删除 test-results 并加 `--no-build-cache` 真实重跑：`:app:testBridgeDebugUnitTest` 638 tests / 88 classes、`:app:testStandaloneDebugUnitTest` 628 tests / 86 classes，0 fail / 0 error / 0 skip；bridge APK 零 `.so`、零 `assets/asr/`，`packageBridge*` 不依赖 `verifyAsrAssets`。「未拉取模型仍可离线通过」仅实施侧记录（`progress.md` 移出 ASR 目录后打包成功），reviewer 未复跑。
- AC-0003：TICK-VALID，re_verified。`BridgeHomeUiTest` 4 个用例在 bridge 变体通过：精确断言无障碍「已开启并绑定，取屏待命可用」、未连外设文案、`risk_guard_enabled` 双分支完整文案、身份字段回填（旧名字/旧分组）、局域网地址与 `18765` 端口、电脑控制开关与硬急停、全界面 EditText 仅 `etBridgeDeviceName`/`etBridgeDeviceGroup`、无聊天/VLM/唤醒词文案；改名与开关切换后经 `LocalAgentStore` 落盘并保留 `vlmProfiles`/`activeVlmProfileId`/`hidToken`/`apiPort`。已连接外设分支未覆盖见 f0007。
- AC-0004：TICK-VALID，re_verified。`GET /v1/health` 返回 `edition=bridge`；`ROUTE_SPECS` 派生的 tasks/vlm-profiles/wake-words/voice listen 矩阵逐条返回 501 + 字面量 `UNSUPPORTED_IN_BRIDGE` + `edition=bridge`；真实 socket 断言 `HTTP/1.1 501 Not Implemented` 与 body；共享 `ApiEditionStandaloneRoutingTest`（显式 `STANDALONE`）保持 tasks 202、vlm-profiles/wake-words/voice listen 200、voice transcript 404，`BuildConfig.FLAVOR == ApiEdition.current().wireName` 在两变体都执行。
- AC-0005：TICK-VALID，trust_prior。`task.md` 已打勾并载明用户 2026-12-10 批准的绑板支路豁免；`progress.md` 留真机安装、`dumpsys` 无麦克风权限、launcher、一屏三步、电脑控制开关与 `curl /v1/health` 返回 `edition=bridge` 证据；绑板闭环转 `t0155`。部署态无法由 reviewer 独立复验。

coverage = 4 / 5

verdict: PASS

## Round 3 (2026-12-10T11:50:49+08:00)

reviewed_scope: 038881eaec37b069

### 前轮 finding 复核

- `t0150_test_f0002` 残留：**已消除**。`src/app/src/testBridge/java/com/aiou/agent/ui/bridge_home_ui_test.kt:206-226` 新增 `keep alive status renders exact values in both directions`，用 `shadowOf(PowerManager).setIgnoringBatteryOptimizations(pkg, true/false)` 与 `shadowOf(NotificationManager).setNotificationsEnabled(true/false)` 注入两态，分别 `assertEquals` 完整串 `电池优化：已加入白名单 ｜ 通知：已允许` 与 `电池优化：未加入白名单 ｜ 通知：未允许`；生产取值见 `src/app/src/bridge/java/com/aiou/agent/ui/bridge_home_activity.kt:208-217`（`ignoringBattery` / `notifications` 直接决定两段文案）。任一取值反转或两段互换均转红；主用例 `:118-122` 删去旧正则后由该用例独担保活断言，非净覆盖下降。mocking 只落在系统服务（Robolectric shadow），未 mock 生产类。
- `t0150_test_f0007`：**已消除（连带 1 条新残留 minor，见 f0008）**。`bridge_home_ui_test.kt:229-251` 注入 `ControlTransport.USB_CDC` + `linkSummary`，断言精确 `USB 有线直连 · USB CDC /dev/tty.usbmodem1101`、`btnBridgeFirmwareUpgrade` `VISIBLE`、`rowBridgePairingActions` `GONE`；`:253-286` 注入 `BLE_GATT`/`deviceName="AI Fei-3F2A"`，断言 `蓝牙已连接 · 3F2A · 板广播名 AI Fei-3F2A`，再把尾部改为 14 字符验证 `split('-').lastOrNull()?.takeIf { it.length in 2..12 } ?: name` 回退完整广播名；断言的 `visibility` 是 `activity_bridge_home.xml:203-231` 中两个**同级**视图（升级按钮不在配对行内），断言不是父子 GONE 造成的假可见。快照经 `StandaloneAgentHost.installTestPeripheralSnapshot`（`standalone_agent_host.kt:1674-1677`）写入生产 `peripheralState`，由 `BridgeHomeActivity` 真实 `collect` + `renderReadiness` 消费，不是平行实现。新增 `src/app/src/test/java/com/aiou/agent/ui/board_scanner_test.kt` 8 例直接构造生产 `BoardBleScanner`，异步失败经 `BoardScanDriver` 接缝触发 `ScanCallback.onScanFailed`，走生产 `mapScanFailure`（`board_scanner.kt:207-212`）与 `fail()`（`:199-205`），断言枚举值、`driver.stopped`（生产 `:203` 停扫）与失败后无 `onResult`；`Int.MAX_VALUE -> INTERNAL_ERROR` 锁住 default 分支。
- 新增 `pytest` 权限用例：`tests/unit/test_verify_apk_flavors.py:89-118` 用同一份合成合并 Manifest 覆盖三个负向方向——`bounded={}` 缺 legacy、`maxSdkVersion=31` 未限版本、只给 `BLUETOOTH_CONNECT` 缺 `BLUETOOTH_SCAN`，并额外断言 standalone 侧同样失败；对应生产判定 `scripts/verify_apk_flavors.py:86-102`。任一检查被删或阈值放宽，`any(... in failures)` 即失败。

### t0150_test_f0008 - 未连接分支未断言固件升级入口隐藏，已连/未连互斥只锁单向

- 严重度：minor
- 锚点：契约区范围「外设连接（已连时 … 内置固件一键蓝牙升级入口；未连时提供「扫码绑板」与按 RSSI…「选板连接」）」的互斥语义
- 位置：`src/app/src/testBridge/java/com/aiou/agent/ui/bridge_home_ui_test.kt:126-127`、`:229-251`、`:253-286`；生产互斥 `src/app/src/bridge/java/com/aiou/agent/ui/bridge_home_activity.kt:224-225`
- 问题：新增的 USB/BLE 用例只断言「已连接 → 升级按钮 VISIBLE + 配对区 GONE」；未连接用例仍是析取断言 `btnBridgeScanBoard.isShown || rowBridgePairingActions.visibility == VISIBLE`，从不检查 `btnBridgeFirmwareUpgrade`。把生产 `:225` 改成无条件 `VISIBLE`（或删掉 else 分支）后 7 个用例全绿，而未绑板首屏会多出一个点击只回「请先通过蓝牙连接外设」的无效升级按钮——AC 要求的是「已连才给升级入口」。
- 建议：在未连接用例补一行 `assertEquals(View.GONE, activity.findViewById<View>(R.id.btnBridgeFirmwareUpgrade).visibility)`，把互斥锁成双向。

### t0150_test_f0009 - `START_FAILED` 归因分支无用例

- 严重度：minor
- 锚点：行为缺陷：`driverFactory` 返回 null 或抛非 `SecurityException` 时归因 `START_FAILED`，该分支无测试
- 位置：`src/app/src/test/java/com/aiou/agent/ui/board_scanner_test.kt`（8 例中无 START_FAILED 场景）；生产 `src/app/src/main/java/com/aiou/agent/ui/board_scanner.kt:108-115`
- 问题：新用例覆盖 `BoardScanFailure` 9 个枚举值中的 7 个（`START_FAILED` 缺；`every scan failure code maps…` 只覆盖 `onScanFailed` 错误码映射，不覆盖启动侧归因）。若 `:112-115` 的 null 驱动回退被误改成 `BLUETOOTH_UNAVAILABLE`、或「无法启动扫描」被吞掉并按时限回空列表，现有 8 例仍全绿，用户会看到错误的「没有蓝牙硬件」或「未发现设备」。
- 建议：补一例 `driverFactory = { null }`（或抛 `IllegalStateException`），断言 `START_FAILED` 且 `onResult` 未被回调。

## 结论

- 前轮 finding 复核：`t0150_test_f0002` 已消除（双向精确文案，取值反转即红）；`t0150_test_f0007` 已消除（USB/BLE/尾号/超长回退/互斥均有断言且直达生产逻辑）。Round 1 的 f0001/f0003/f0004/f0005/f0006 本轮抽检仍成立（身份回填断言在位、`ROUTE_SPECS` 派生矩阵与字面量断言在位、`BuildConfig.FLAVOR` 共享断言两变体均执行、真实 socket 501 状态行在位、真实 zip/合并 Manifest 选路在位）。
- 改测方向复核：无「迁就实现」的改测。相对 Round 2 本轮测试改动全部为新增用例（`keep alive`、USB/BLE 已连、`BoardScannerTest` 8 例、API-30 权限三向、`BlePermissionsTest` 2 例），既有断言无删改；唯一涉及既有期望的 `open_api_settings_ui_test` 重定向沿用 Round 2 版本并已在当时归因，本轮未再变动，仍带「不得停在扫描中」负向断言。
- 本轮新发现：2 条（均 minor，无 critical/important）。
- 测试执行（独立复验）：`pytest tests/unit -q` → 467 passed；`pytest tests/unit/test_verify_apk_flavors.py -q` → 8 passed（0 skipped，真实产物联动用例实际执行）；`:app:testBridgeDebugUnitTest` → 651 tests / 89 classes，`:app:testStandaloneDebugUnitTest` → 638 tests / 87 classes，均 0 failure / 0 error / 0 skipped。说明：`--no-build-cache --no-parallel` 单独使用仍走 UP-TO-DATE 不重跑，删除 `src/app/build/test-results/test*UnitTest` 后复跑才是真实执行（本轮两次运行即为该结果）；Round 2 记录的 `--rerun-tasks` 触发 `ClassNotFoundException`（`compile*DebugUnitTestKotlin` 被跳过）问题未复现于本轮参数，仍建议单独立项排查。
- 未进表的提示：
    - `tests/unit/test_verify_apk_flavors.py:267-274` 的 `pytest.skip` 是「产物未构建」环境守卫：本轮 8 passed / 0 skipped 证明真实产物联动实际执行，且 `src/app/build.gradle.kts:240-276` 用 `finalizedBy(verify*Artifacts)` 在 `package*` 后无条件跑同一脚本（失败抛 `GradleException`），未构成绕过；按危险模式扫描结论为合法，不出 finding。
    - `board_scanner_test.kt:35` 的 `@SuppressLint("MissingPermission")` 只抑制 Robolectric 下 `setEnabled` 的 lint 告警，不掩盖任何断言失败。
    - 首屏「局域网地址」仍只 `startsWith("http://")`，IP 正确性依赖改名用例的 `18765` 端口断言与真机证据；三个就绪按钮仍只 `text.isNotBlank()`，未锁动作语义；均为 Round 2 已登记的提示，非新增。
    - `BridgeHomeUiTest` 全量 7 例只在 bridge 变体执行（`src/testBridge`），standalone 变体内该首屏不存在，符合变体边界。
- 总体判断：前轮 2 条 test finding 均已真修且无换形式弱化，本轮无 critical/important，AC 打勾可由可复现命令与测试断言独立复验，故本轮 PASS。
- 系统性 follow-up：绑板真机闭环已有 `t0155`（`bridge_home_board_bond_device_verify`）；`--rerun-tasks` 类加载失败仍无对应 task，建议标题「:app 单测在 --rerun-tasks 下类加载失败排查」，slug `app_unit_test_rerun_classpath`，非本 task 阻断项。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。对真实产物重跑 `scripts/verify_apk_flavors.py`：bridge Debug 8,692,221 B（8.29 MiB）、bridge Release 6,772,261 B（6.46 MiB）均 `< 15 MiB`，无 `assets/asr/`、无 sherpa-onnx/onnxruntime JNI，内置固件 785,648 B 单槽/字节数/SHA-256 与清单一致；bridge 合并 Manifest 无 `RECORD_AUDIO`/`FOREGROUND_SERVICE_MICROPHONE`、无障碍仅 `specialUse`，两变体 `BLUETOOTH`/`BLUETOOTH_ADMIN` 均 `maxSdkVersion=30` 且声明 `BLUETOOTH_SCAN`/`BLUETOOTH_CONNECT`；`pytest tests/unit/test_verify_apk_flavors.py -q` 8 passed / 0 skipped。
- AC-0002：TICK-VALID，re_verified。删除 test-results 后以 `--no-build-cache --no-parallel` 真实重跑：`:app:testBridgeDebugUnitTest` 651 tests / 89 classes、`:app:testStandaloneDebugUnitTest` 638 tests / 87 classes，全部 0 fail / 0 error / 0 skip；`pytest tests/unit -q` 467 passed；bridge APK 零 `.so`、零 `assets/asr/`，`packageBridge*` 只依赖 `verifyBridgeBundledFirmware`，不经 `verifyAsrAssets`。「未拉取离线模型仍可通过」仅实施侧记录（本机 `src/app/src/standalone/assets/asr` 与 `jniLibs` 已有模型，JVM 单测不读该目录）。
- AC-0003：TICK-VALID，re_verified。bridge 变体 `BridgeHomeUiTest` 7/7 通过：身份回填（旧名字/旧分组）、局域网 `http://` 与 `18765`、无障碍精确文案、未连/已连 USB/已连 BLE 三分支文案（含 `3F2A` 尾号与超长回退完整名）、固件升级按钮与配对行动区互斥（单向，见 f0008）、`risk_guard_enabled` 双分支、电脑控制开关与硬急停；全界面 EditText 仅 `etBridgeDeviceName`/`etBridgeDeviceGroup`，无聊天/VLM/唤醒词文案；改名与开关经 `LocalAgentStore` 落盘并保留 `vlmProfiles`/`activeVlmProfileId`/`hidToken`/`apiPort`。
- AC-0004：TICK-VALID，re_verified。bridge 变体 `BridgeApiEditionRoutingTest` 6/6 与共享 `ApiEditionStandaloneRoutingTest` 4/4（两变体各执行一次）通过：`GET /v1/health` 返回 `edition=bridge`；从 `ROUTE_SPECS` 派生并具体化的 tasks/vlm-profiles/voice listen/transcript/wake-words 矩阵逐条 501 + 字面量 `UNSUPPORTED_IN_BRIDGE`；真实 socket 断言 `HTTP/1.1 501 Not Implemented` 与 body；standalone 侧 tasks 202、vlm-profiles/wake-words/voice listen 200、voice transcript 404，`BuildConfig.FLAVOR == ApiEdition.current().wireName` 两变体均成立。
- AC-0005：TICK-VALID，trust_prior。`task.md` 已打勾并载明用户 2026-12-10 批准的绑板支路豁免；`progress.md` 留真机安装、`dumpsys` 无麦克风权限、launcher、一屏三步、电脑控制开关与 `curl /v1/health` 返回 `edition=bridge` 证据；绑板闭环转 `t0155`。部署态无法由 reviewer 独立复验。

coverage = 4 / 5

verdict: PASS

## Round 4 (2026-12-10T12:35:01+08:00)

reviewed_scope: 8a4706807df37304

### 前轮 finding 复核

- code f0011（测试侧复核）：**已消除**。`deliver()`（`src/app/src/main/java/com/aiou/agent/ui/board_scanner.kt:187-203`）在回传前调用 `blockedReason()`（`:206-211`），与启动路径（`:103`）共用同一判定。`src/app/src/test/java/com/aiou/agent/ui/board_scanner_test.kt:121-135`（扫描中关蓝牙）、`:198-217`（窗口内撤销 `BLUETOOTH_SCAN`）、`:219-241`（Android 11 窗口内关定位）以 `scanTimeoutMs = 0L` 挂 `handler.postDelayed` 的 `deliver()`，`idle()` 真实执行；三例断言失败码与 `delivered == null`，后两例另断言 `driver.stopped`——若失败其实来自启动阶段，`fail()` 里 `active == null` 不会调用驱动 `stop()`，该断言必红，故不是「启动失败被误当窗口失败」。变异可信：把 `deliver()` 退化为只查适配器后，三条窗口用例会走 `onResult(空列表)`，`failure` 保持 null，`assertEquals` 与 `assertNull` 立即失败。实现方自述「两条」实为三条会转红（含 Round 2 的中途关蓝牙），判定方向一致，不影响结论。
- test f0008：**已消除**。`src/app/src/testBridge/java/com/aiou/agent/ui/bridge_home_ui_test.kt:126-135` 把未连接分支的析取断言拆成 `btnBridgeScanBoard.isShown` 与 `rowBridgePairingActions.visibility == VISIBLE` 两条独立断言，并新增 `btnBridgeFirmwareUpgrade.visibility == GONE`（带失败说明）；`:251-258`、`:276-283` 仍断言已连时升级按钮 `VISIBLE`、配对行动区 `GONE`。互斥现已双向锁定：生产 `src/app/src/bridge/java/com/aiou/agent/ui/bridge_home_activity.kt:222-223` 改成无条件 `VISIBLE` 让未连接用例红，改成无条件 `GONE` 让两条已连接用例红。
- test f0009：**已消除**。新增 `unavailable scan driver is attributed to start failed instead of empty list`（`board_scanner_test.kt:243-254`，`driverFactory` 返回 null）与 `non permission exception while starting is attributed to start failed`（`:256-267`，抛 `IllegalStateException`），另加 `:188-196`（启动前缺 `BLUETOOTH_SCAN`）、`:198-217`、`:219-241` 三例。9 个枚举值均有直接触达：无适配器→`BLUETOOTH_UNAVAILABLE`、适配器关闭/中途关闭→`BLUETOOTH_OFF`、缺权限/撤权/`SecurityException`→`PERMISSION_DENIED`、定位未开/中途关闭→`LOCATION_SERVICES_OFF`、null 驱动/非权限异常→`START_FAILED`、`onScanFailed` 四码→`ALREADY_STARTED`/`REGISTRATION_FAILED`/`FEATURE_UNSUPPORTED`/`INTERNAL_ERROR`（含 `Int.MAX_VALUE` 命中 default）；`:115-118` 另断言 9 条文案互不相同。实测该 class 在 bridge 与 standalone 变体各 13 例。

### t0150_test_f0010 - `BoardBleScanner` 默认 `locationEnabledProvider` 无用例，回退成 `{ true }` 仍全绿

- 严重度：minor
- 锚点：行为缺陷：Android 11 关闭系统定位时，扫描窗口结束会回传空列表伪装「未发现 AI Fei 设备」，而不是 `LOCATION_SERVICES_OFF`（code f0011 要消除的正是该行为）
- 位置：`src/app/src/test/java/com/aiou/agent/ui/board_scanner_test.kt:65-76`、`:219-241`；生产默认值 `src/app/src/main/java/com/aiou/agent/ui/board_scanner.kt:74-76`；生产构造入口 `src/app/src/bridge/java/com/aiou/agent/ui/bridge_home_activity.kt:55`、`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:230`
- 问题：13 例全部经 `scanner()`（其 `locationEnabled = true` 默认参数也会显式传 provider）或显式参数注入 `locationEnabledProvider`，`locationEnabledProvider = { BlePermissions.locationServicesEnabled(context) }` 这条生产默认接线没有任何用例触达；`ble_permissions_test.kt:39-52` 只覆盖 `BlePermissions.locationServicesEnabled` 自身，不覆盖 `BoardBleScanner` 是否使用它。把生产默认值改回 `{ true }` 后 13 例全绿，而两个真实入口都走默认构造，Android 11 关闭定位仍会退化成「未发现设备」。
- 建议：补一例 `@Config(sdk = [30])`，只注入 `adapterProvider` / `driverFactory` 而省略 `locationEnabledProvider`，用 `shadowOf(LocationManager).setLocationEnabled(false)` 断言 `LOCATION_SERVICES_OFF` 且 `delivered == null`；或让 `scanner()` 默认不传 provider，由各用例显式改 `LocationManager` 两态。

### 结论

- 前轮 finding 复核：code f0011 的测试证据成立（三条窗口用例直达 `deliver()` 的 `blockedReason()` 复查，变异必红）；test f0008、f0009 均已真修，无换形式弱化。Round 1/2 的 f0001/f0003/f0004/f0005/f0006 与 f0002 本轮抽检仍成立（身份回填断言、`ROUTE_SPECS` 派生矩阵、`BuildConfig.FLAVOR` 共享断言、真实 socket 501 状态行、真实 zip/合并 Manifest 选路、保活双向精确文案均在位）。
- 改测方向复核：无「迁就实现」的改测。相对 Round 3，测试侧改动为 `BoardScannerTest` +5 例、未连接用例拆强并新增 `GONE` 断言，既有断言无删除、无反转、无注释；`open_api_settings_ui_test` 的语义重定向沿用 Round 2 已归因版本，本轮未再变动。
- 本轮新发现：1 条（minor，f0010）。
- 测试执行（独立复验）：
    - `pytest tests/unit -q` → 467 passed。
    - `pytest tests/unit/test_verify_apk_flavors.py -q` → 8 passed / 0 skipped；其中真实产物联动用例实际执行（非 `pytest.skip`）。
    - 删除 `build/test-results/test*UnitTest` 后以 `cleanTest*` + `--no-build-cache --no-daemon` 真实重跑：`:app:testBridgeDebugUnitTest` 656 tests / 89 classes、`:app:testStandaloneDebugUnitTest` 643 tests / 87 classes，0 failure / 0 error / 0 skipped；`BoardScannerTest` 两变体各 13 例、`BridgeHomeUiTest` 7 例（仅 bridge）。
    - 环境 quirk（本轮新观察，非本 task 缺陷）：Gradle 报告阶段偶发读取自身 `TestOutputStore` 触发 `java.io.EOFException` / `KryoException: Buffer underflow`，报「Could not write XML test results for …」并令任务 FAILED（约 16 个类、0 字节 XML），与测试断言失败无关；重跑即恢复，`--no-daemon` 与重试可避开。Round 2 记录的 `--rerun-tasks` → `ClassNotFoundException` 本轮按提示未复跑，仍视作已知 env quirk。
- 未进表的提示：
    - `scanTimeoutMs = 0L` 只是让窗口结束确定性可达；`successful empty scan still reports an empty candidate list`（`board_scanner_test.kt:137-148`）真绿即证明 `deliver()` 时序成立，不构成用 0 超时掩盖问题。
    - 未覆盖 `deliver()` 里 `adapter == null` 的中途分支（适配器引用不可变，现有接缝难构造）与 `scanDriver.start()` 抛异常分支（`board_scanner.kt:140-148`）；两者归因结果与已覆盖用例相同，属可选扩展，不断言缺口。
    - 首屏「局域网地址」仍只 `startsWith("http://")`、三个就绪按钮仍只 `text.isNotBlank()`，为 Round 2 已登记提示，非新增。
    - `tests/unit/test_verify_apk_flavors.py:267-274` 的 `pytest.skip` 仍是「产物未构建」环境守卫，本轮 8 passed / 0 skipped 证明未触发。
- 总体判断：前轮 finding 全部真修或无残留 blocker，本轮仅 1 条 minor，AC 打勾均可由可复现命令与断言独立复验，故本轮 PASS。
- 系统性 follow-up：绑板真机闭环已有 `t0155`；建议另立环境类 follow-up，标题「:app 单测报告阶段偶发 XML 写入失败（TestOutputStore EOF/Kryo）」，slug `app_unit_test_report_output_store_eof`，非本 task 阻断。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。对重编译后的真实产物直接重跑 `scripts/verify_apk_flavors.py`：bridgeDebug 8,692,221 B（8.29 MiB）、bridgeRelease 6,772,341 B（6.46 MiB）均 `< 15 MiB`；无 `assets/asr/`、无 sherpa-onnx/onnxruntime JNI；内置固件 785,648 B 单槽/字节数/SHA-256 与清单一致；合并 Manifest 无 `RECORD_AUDIO`/`FOREGROUND_SERVICE_MICROPHONE`，无障碍仅 `specialUse`，legacy 蓝牙权限 `maxSdkVersion=30` 且声明 `BLUETOOTH_SCAN`/`BLUETOOTH_CONNECT`；standalone 133,316,718 B 反向复核通过；`pytest tests/unit/test_verify_apk_flavors.py -q` 8 passed / 0 skipped。
- AC-0002：TICK-VALID，re_verified。`cleanTest*` + `--no-build-cache --no-daemon` 真实重跑：`:app:testBridgeDebugUnitTest` 656 tests / 89 classes、`:app:testStandaloneDebugUnitTest` 643 tests / 87 classes，0 fail / 0 error / 0 skip；`pytest tests/unit -q` 467 passed；bridge APK 零 `.so`、零 `assets/asr/`，`packageBridge*` 只依赖 `verifyBridgeBundledFirmware` 不经 `verifyAsrAssets`。「未拉取离线模型仍可通过」仍只有实施侧记录（本机 `src/app/src/standalone/assets/asr` 与 jniLibs 已有模型），JVM 单测不读该目录。
- AC-0003：TICK-VALID，re_verified。bridge 变体 `BridgeHomeUiTest` 7/7 通过：身份回填（旧名字/旧分组）、局域网 `http://` 与 `18765`、无障碍精确文案、未连/已连 USB/已连 BLE 三分支文案（含 `3F2A` 尾号与超长回退完整名）、固件升级按钮与配对行动区**双向**互斥、`risk_guard_enabled` 双分支、电脑控制开关与硬急停；全界面 EditText 仅两个身份字段，无聊天/VLM/唤醒词文案；改名与开关经 `LocalAgentStore` 落盘并保留 `vlmProfiles`/`activeVlmProfileId`/`hidToken`/`apiPort`。
- AC-0004：TICK-VALID，re_verified。`BridgeApiEditionRoutingTest` 6/6 与 `ApiEditionStandaloneRoutingTest` 4/4（两变体各执行一次）通过：`GET /v1/health` 返回 `edition=bridge`；从 `ROUTE_SPECS` 派生并具体化的 tasks/vlm-profiles/voice listen+transcript/wake-words 矩阵逐条 501 + 字面量 `UNSUPPORTED_IN_BRIDGE` + `edition=bridge`；真实 socket 断言 `HTTP/1.1 501 Not Implemented` 与 body；standalone 侧 tasks 202、vlm-profiles/wake-words/voice listen 200、voice transcript 404，`BuildConfig.FLAVOR == ApiEdition.current().wireName` 两变体均成立。
- AC-0005：TICK-VALID，trust_prior。`task.md` 已打勾并载明用户 2026-12-10 批准的绑板支路豁免；`progress.md` 留真机安装、`dumpsys` 无麦克风权限、launcher、一屏三步、电脑控制开关与 `curl /v1/health` 返回 `edition=bridge` 证据；绑板闭环转 `t0155`。部署态无法由 reviewer 独立复验。

coverage = 4 / 5

verdict: PASS

## Round 5 (2026-12-10T13:02:38+08:00)

reviewed_scope: f5d1e2c94632422c

### 前轮 finding 复核

- `t0150_test_f0010`：**已消除**。`src/app/src/test/java/com/aiou/agent/ui/board_scanner_test.kt:275-299`（off）与 `:301-321`（on）都只传 `context` / `adapterProvider` / `driverFactory` / `handler` / `scanTimeoutMs`，完全省略 `locationEnabledProvider` 与 `scanPermissionGrantedProvider`，因此 Kotlin 默认实参 `src/app/src/main/java/com/aiou/agent/ui/board_scanner.kt:74-76`（`BlePermissions.locationServicesEnabled(context)`）与 `:77-79`（真实权限检查）确实执行，不是注入接缝。
    - 归因唯一性可证：sdk 30 下 `BlePermissions.scan()` 返回 `ACCESS_FINE_LOCATION`（`src/app/src/main/java/com/aiou/agent/ui/ble_permissions.kt:19-24`），`@Before` 已授权，故不会提前落到 `PERMISSION_DENIED`；适配器已 `setEnabled(true)`，不会落到 `BLUETOOTH_OFF`；最终命中 `blockedReason()` 的定位分支（`board_scanner.kt:206-211` 第三项），断言 `LOCATION_SERVICES_OFF`。
    - 方法级 `@Config(sdk = [30])` 确实生效：`BlePermissions.locationServicesEnabled` 在 API 31+ 恒返回 `true`（`ble_permissions.kt:42-46`），若 sdk 覆盖未生效，off 用例必红；它实际通过，自证走的是 sdk 30 真实定位判定而非恒真分支。
    - 变异声明可信：把默认值改回 `{ true }` 后，`blockedReason()` 返回 null，`scan()` 继续 `driver.start`（`RecordingDriver` 只记录 callback）并 `postDelayed(deliver, 0)`，而 off 用例不调用 `idle()`，`failure` 保持 null → `assertEquals(LOCATION_SERVICES_OFF, failure)`（`:292-296`）立红，辅助断言 `driver.callback == null || driver.stopped`（`:298`）同时红；`delivered` 为 null 也不掩盖主断言。反向补齐：若默认值改为 `{ false }`，on 用例的 `assertNull(failure)` 与 `assertEquals(emptyList(), delivered)`（`:319-320`）转红。两态互锁，无单向盲区。
    - 无其它测试或生产逻辑变更：两变体测试总数各 +2（bridge 656→658、standalone 643→645），`BoardScannerTest` 两变体各 13→15，无用例被删或改名；`pytest tests/unit -q` 仍 467 passed；其余测试文件 mtime 均早于 Round 4 报告时间（12:35），本轮只动 `board_scanner_test.kt`（12:37）。`board_scanner.kt` mtime 12:39 晚于测试，属变异实验回退写入；Round 4 引用的行号与当前文件逐行一致（默认 provider `:74-76`、启动复查 `:103`、`deliver()` `:187-203`、`blockedReason()` `:206-211`），无行号漂移，默认值仍是生产实现，内容未变。

### 结论

- 前轮 finding 复核：`t0150_test_f0010` 已真修，off/on 两例分别锁定生产默认接线的两态，且不经注入接缝。Round 1/2/3 的 f0001/f0003/f0004/f0005/f0006 与 f0002、f0008、f0009 本轮抽检仍成立（身份回填断言、`ROUTE_SPECS` 派生矩阵、`BuildConfig.FLAVOR` 共享断言、真实 socket 501 状态行、真实 zip/合并 Manifest 选路、保活双向精确文案、升级入口双向互斥、9 个失败枚举全覆盖）。
- 改测方向复核：无「迁就实现」的改测。本轮唯一改动是新增两条用例与注释，既有断言无删除、无反转、无注释、无新增 `.skip`/`@Ignore`/`@SuppressWarnings`；无危险模式命中。
- 本轮新发现：0 条。
- 测试执行（独立复验）：
    - `pytest tests/unit -q` → 467 passed。
    - 删除 `src/app/build/test-results/test*UnitTest` 后以 `--no-build-cache --no-configuration-cache` 重跑：`:app:testBridgeDebugUnitTest` 658 tests / 89 classes，`:app:testStandaloneDebugUnitTest` 645 tests / 87 classes，均 0 failure / 0 error / 0 skipped；`BoardScannerTest` 两变体各 15 例，两个新用例名在两个变体的 XML 中均记录为通过。
    - 首轮 standalone 任务再次命中 Round 4 记录的报告阶段 XML 写入异常（`Could not write XML test results …`，产物 0 字节），删除结果目录后以 `--no-daemon` 单跑 standalone 即 BUILD SUCCESSFUL，XML 完整可解析；bridge 首轮 XML 完整。
    - 独立重跑 `scripts/verify_apk_flavors.py` 三个真实产物：bridgeDebug 8,692,221 B / bridgeRelease 6,772,341 B / standaloneDebug 133,316,718 B 全部 PASS。
- 未进表的提示：
    - off 用例第三条断言 `driver.callback == null || driver.stopped`（`board_scanner_test.kt:298`）为析取，弱于窗口用例的 `assertTrue(driver.stopped)`；失败发生在启动前，`callback` 必为 null，当前不改变判定力，后续可收紧为 `assertNull(driver.callback)`。
    - on 用例只断言空候选与无失败，未断言 `driver.stopped` 或扫描确已停止；空结果已证明 `deliver()` 执行过，风险低。
    - 首屏「局域网地址」仍只 `startsWith("http://")`、三个就绪按钮仍只 `text.isNotBlank()`，为 Round 2 已登记提示，非新增。
    - `:app` 单测报告阶段 XML 写入异常本轮再次复现（bridge 1 次、standalone 1 次），与断言失败无关，重跑即恢复。
- 总体判断：前轮唯一 minor 已真修且反向用例互锁，本轮 0 新发现，无 critical/important，AC 打勾可由可复现命令与断言独立复验，故 PASS。
- 系统性 follow-up：绑板真机闭环已有 `t0155`（`bridge_home_board_bond_device_verify`）；`:app` 单测报告阶段偶发 XML 写入失败（TestOutputStore EOF/Kryo）仍无对应 task，建议标题「:app 单测报告阶段偶发 XML 写入失败（TestOutputStore EOF/Kryo）」，slug `app_unit_test_report_output_store_eof`，非本 task 阻断。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。对真实产物重跑 `scripts/verify_apk_flavors.py`：bridgeDebug 8,692,221 B（8.29 MiB）、bridgeRelease 6,772,341 B（6.46 MiB）均 `< 15 MiB`；bridge 无 `assets/asr/`、无 sherpa-onnx/onnxruntime JNI；内置固件 785,648 B 单槽/字节数/SHA-256 与清单一致；bridge 合并 Manifest 无 `RECORD_AUDIO`/`FOREGROUND_SERVICE_MICROPHONE`，无障碍仅 `specialUse`，legacy 蓝牙权限 `maxSdkVersion=30` 且声明 `BLUETOOTH_SCAN`/`BLUETOOTH_CONNECT`；standalone 133,316,718 B 反向复核（保留 ASR/JNI 与麦克风权限）通过；`pytest tests/unit -q` 467 passed 覆盖 `test_verify_apk_flavors.py` 判定与真实选路用例。
- AC-0002：TICK-VALID，re_verified。删除 test-results 后 `--no-build-cache --no-configuration-cache` 真实重跑：`:app:testBridgeDebugUnitTest` 658 tests / 89 classes、`:app:testStandaloneDebugUnitTest` 645 tests / 87 classes，0 fail / 0 error / 0 skip；`pytest tests/unit -q` 467 passed；bridge APK 零 `.so`、零 `assets/asr/`，`packageBridge*` 只依赖 `verifyBridgeBundledFirmware` 不经 `verifyAsrAssets`。「未拉取离线模型仍可通过」仍只有实施侧记录（本机已有 ASR 资产，JVM 单测不读该目录），reviewer 未复跑删模型场景。
- AC-0003：TICK-VALID，re_verified。bridge 变体 `BridgeHomeUiTest` 7/7 通过（XML 记录）：身份回填（旧名字/旧分组）、局域网 `http://` 与 `18765`、无障碍精确文案、未连/已连 USB/已连 BLE 三分支文案（含 `3F2A` 尾号与超长回退完整名）、固件升级按钮与配对行动区**双向**互斥、`risk_guard_enabled` 双分支、电脑控制开关与硬急停；全界面 EditText 仅两个身份字段，无聊天/VLM/唤醒词文案；改名与开关经 `LocalAgentStore` 落盘并保留 `vlmProfiles`/`activeVlmProfileId`/`hidToken`/`apiPort`。
- AC-0004：TICK-VALID，re_verified。`BridgeApiEditionRoutingTest` 6/6 与 `ApiEditionStandaloneRoutingTest` 4/4（两变体各执行一次）通过：`GET /v1/health` 返回 `edition=bridge`；从 `ROUTE_SPECS` 派生并具体化的 tasks/vlm-profiles/voice listen+transcript/wake-words 矩阵逐条 501 + 字面量 `UNSUPPORTED_IN_BRIDGE` + `edition=bridge`；真实 socket 断言 `HTTP/1.1 501 Not Implemented` 与 body；standalone 侧 tasks 202、vlm-profiles/wake-words/voice listen 200、voice transcript 404，`BuildConfig.FLAVOR == ApiEdition.current().wireName` 两变体均成立。
- AC-0005：TICK-VALID，trust_prior。`task.md` 已打勾并载明用户 2026-12-10 批准的绑板支路豁免；`progress.md` 留真机安装、`dumpsys` 无麦克风权限、launcher、一屏三步、电脑控制开关与 `curl /v1/health` 返回 `edition=bridge` 证据；绑板闭环转 `t0155`。部署态无法由 reviewer 独立复验。

coverage = 4 / 5

verdict: PASS

### Round 5 收尾复核

reviewed_scope: dc9843763286b67d

- 格式归一化复核：`task.md` 与 `review_test.md` 相对 Round 5 报告的差异仅列表缩进与空行；AC-0001～AC-0005 正文、`progress.md` 处置状态、证据数值（bridge 658 / standalone 645 tests、`pytest` 467 passed、coverage 4/5）与结论均未变，`src/` `tests/` `scripts/` 无改动。
- 指纹独立重算确认为 `dc9843763286b67d`（anchor `3ff8704`，`repo_task.monitoring.review_scope_fingerprint`）。
- 非格式化改动告警：`docs/blueprint/architecture.md` 工作树版本被格式化器破坏——「源集」「权限」两行丢失原有单元格内容，权限行 `tools:node="remove"` 段整段消失并插入字面反斜杠转义；不属于本轮允许改动，须回退到暂存版本后重新计算指纹。
- verdict 维持 PASS（测试轴结论不受该文档改动影响）。

### Round 5 收尾复核（修正版）

reviewed_scope: 9eb017be9afe6b6a

- `docs/blueprint/architecture.md` 已恢复：与恢复前的暂存版本（blob `60bb66a`）逐行比对，仅两处 `|` → `\|` 转义差异（`src/standalone/assets\|jniLibs`、`specialUse\|microphone`）；源集/权限两行其余内容（含 `tools:node="remove"` 与双栈蓝牙权限说明）、离线 ASR、内置固件、首屏、端点、APK 体积行均完整保留，`md_format --check` 报「格式一致」。
- 指纹独立重算确认为 `9eb017be9afe6b6a`（anchor `3ff8704`，`repo_task.monitoring.review_scope_fingerprint`）。
- AC-0001～AC-0005 正文、`progress.md` 处置状态、证据数值（bridge 658 / standalone 645 tests、`pytest` 467 passed、coverage 4/5）与结论未变，`src/` `tests/` `scripts/` 无改动。
- verdict 维持 PASS；上一条收尾复核记录的 `dc9843763286b67d` 随之失效，以本条为准。
