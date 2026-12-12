# Task review t0184（reviewer_focus: 代码）

- task：`t0184_optional_camera_location_dialer_notification_capabilities`
- spec：`docs/tasks/t0184_optional_camera_location_dialer_notification_capabilities/task.md`
- diff_anchor：`e2d36f515111589be3c233b2ac135e93e8d186a2`
- target：`git diff e2d36f515111589be3c233b2ac135e93e8d186a2`
- round：1
- reviewed_at：2026-12-12T07:12:24+08:00

reviewed_scope: 37020f40d02d7e8c

## Findings

### t0184_code_f0001 - 相机哑纹理 Surface 与捕获会话未释放，超时迟到回调可漏关相机

- 严重度：important
- 锚点：AC-0002 拍照失败路径；行为缺陷——重复拍照后原生 Surface/相机资源滞留，后续拍照可因相机占用失败
- 位置：`src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt:2594`、`src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt:2609`、`src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt:2645`
- 问题：`previewSurface` 在 2594 行创建后从未 `release()`；捕获会话仅在回调内创建、无引用持有且从未 `close()`；`finally` 只关 device/reader/texture 并退出线程。`device` 由 Handler 线程回调写入、主线程在 `finally` 读取，既非 `@Volatile` 也非原子引用：10 秒超时后迟到的 `onOpened` 可在 `finally` 读到 null 之后才赋值，随后线程退出，无人再关该相机。每次拍照的哑纹理 Surface 也只能靠不可达后 GC 回收。
- 建议：持有 session 与 previewSurface 引用；teardown 在相机 Handler 线程按 session close、surface release、reader close、device close 顺序执行并等待完成；device/session 用原子引用发布，迟到回调发现已取消时立即自关。

### t0184_code_f0002 - 定位超时只关执行器、不取消系统定位请求

- 严重度：important
- 锚点：AC-0003 定位失败路径；行为缺陷——接口已回 503 后系统定位仍继续运行至系统上限，反复超时调用叠加孤儿请求
- 位置：`src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt:2694`、`src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt:2698`、`src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt:2706`
- 问题：`getCurrentLocation(provider, null, executor)` 传 null `CancellationSignal`；10 秒等待超时即回 `Unavailable`，`finally` 的 `executor.shutdownNow()` 只停本地回调线程，不取消已注册的系统定位请求。传感器持续取位直至系统内部上限，回调落到已关闭执行器被丢弃；调用方连续重试会叠加多个仍在后台取位的孤儿请求。
- 建议：创建 `CancellationSignal` 传入， latch 超时与异常路径均 `cancel()` 后再回错误；成功回调后无需取消。

### t0184_code_f0003 - 拨号号码校验放行 `#` 与暂停/等待控制符，tel URI 在 `#` 处截断

- 严重度：important
- 锚点：AC-0004 已授权时触发真实拨号意图；行为缺陷——输入 `13800000000#99` 等被判合法并回 `Launched` 且回显原号码，实际意图 scheme-specific part 在 `#` 的 fragment 界定处截断
- 位置：`src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt:2739`、`src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt:2751`
- 问题：合法字符集含 `#`、`*`、`,`、`;` 与内部空格。`android.net.Uri.parse("tel:$cleaned")` 按 URI 语法把 `#` 之后划为 fragment，拨号端取到的号码与校验通过、响应回显的号码不一致；`,`/`;` 是暂停/等待 DTMF 控制符而非号码构成字符。当前校验保证的是字符黑白名单，不是「tel URI 拼出同一号码」。
- 建议：收紧为纯号码形态（可选首位 `+`、数字与 `-`/`.`/空格分隔符），拒绝 `# * , ;`；若确需这些字符必须逐符编码并以编码后 URI 构造，禁用裸字符串拼接。

### t0184_code_f0004 - 通知监听服务注释仍描述旧契约

- 严重度：minor
- 锚点：文档与实现一致性；旧契约变更连带面
- 位置：`src/app/src/main/java/com/obot/app/service/obot_notification_listener_service.kt:50`
- 问题：注释称未授权时 `GET /v1/notifications` 回 `permission_granted=false`，现实现已改为统一缺权结构（`src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt:350` 回 `Missing`，控制器映射 403）。注释与新契约相反。
- 建议：改注释为「未开启时该端点回统一缺权结构」一行。

## 结论

- 本轮新发现：4 条（important 3、minor 1）
- 未进表的提示：文件过大（`standalone_agent_host.kt` 3808 行、`open_api_controller.kt` 1785 行、`standalone_open_api_runtime.kt` 853 行、`api_full_surface_test.kt` 1956 行，本 task 均净增，按规则仅提示不进 finding 表）；圈复杂度手算未达 ≥15 阈值。已扫无 finding 面：清单定位去上限与蓝牙扫描相互影响——`BLUETOOTH_SCAN` 的 `neverForLocation` 保留（`AndroidManifest.xml:8`），`BlePermissions.scan()` 在 API 31+ 仍只请求蓝牙扫描权限、定位服务要求仍只限 API 30 以下，去上限不改扫描权限集；通知旧契约变更已在指南与两份 Skill 同步为 403 缺权结构，已授权 Ready 形状不变。
- 总体判断：相机资源释放、定位超时取消、拨号号码语义三处行为缺陷未修，FAIL。
- 系统性 follow-up：无
- 独立重跑证据：定向运行 `StandaloneAgentHostDeviceCapsTest`、`PermissionFrameworkTest`、`StandaloneRuntimePermissionTest`、`ApiFullSurfaceTest` 四类，BUILD SUCCESSFUL；后三处缺陷均在替身未触达的真实后端路径（Camera2 会话与定位系统请求）或未覆盖输入类（`#`）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。清单 `CALL_PHONE` 与 `CAMERA` 在册、两定位权限无 `maxSdkVersion`、`neverForLocation` 保留，脚本校验逻辑同行复核。
- AC-0002：TICK-VALID，re_verified。定向测试复跑通过（授权落盘、缺权不调后端、后端失败回 Failed）；真实 Camera2 路径代码存在非空壳，资源释放缺陷另见 f0001。
- AC-0003：TICK-VALID，re_verified。缺权、粗/精分流与服务未开分支代码与定向测试复核一致；超时不取消系统请求另见 f0002。
- AC-0004：TICK-VOID，trust_prior。含 `#` 输入被校验放行却在 tel URI fragment 处截断，与 AC「触发真实拨号意图」号码语义不符，见 f0003。
- AC-0005：TICK-VALID，re_verified。未开回 Missing 映射 special_settings 与通知使用权页目标、引导文案为「欧宝通知读取」，定向测试复跑通过。
- AC-0006：TICK-VALID，re_verified。五条注册在权限状态视图且通知判定与执行门禁同源（`isConnected`），扫码与蓝牙扫描路径未改动。

coverage = 5 / 6

verdict: FAIL

## Round 2 (2026-12-12T07:19:26+08:00)

reviewed_scope: 1b63610021886bae

## Findings

本轮无新发现。

## 结论

- 前轮 finding 复核：`t0184_code_f0001` 已消除——device/session/surface/reader/texture 已改原子引用持有（`standalone_agent_host.kt:2581`），迟到 `onOpened`/`onConfigured` 在 `closed` 后自关（`:2614`、`:2626`），`finally` 按序关 session/device 并 release surface/texture（`:2662`）。`t0184_code_f0002` 已消除——`CancellationSignal` 已传入 `getCurrentLocation`（`:2712`），超时（`:2719`）与异常（`:2723`）路径均 cancel。`t0184_code_f0003` 已消除——改 `Uri.fromParts("tel", cleaned, null)` 编码 `#` 等字符（`:2774`），`138#123` 不再于 fragment 处截断且定向测试断言编码后 `tel:138%23123`。`t0184_code_f0004` 已消除——监听服务注释已改统一缺权结构口径（`obot_notification_listener_service.kt:50`）。
- 本轮新发现：0 条
- 未进表的提示：文件过大同 Round 1（`standalone_agent_host.kt` 3831 行、`open_api_controller.kt` 1785 行、`standalone_open_api_runtime.kt` 853 行、`api_full_surface_test.kt` 1982 行，按规则仅提示）；修复过程未见新行为缺陷，`verify_apk_flavors.py` 新增 `CAMERA` 与 `neverForLocation` 精确校验与 AC-0001 同向。
- 总体判断：四条前轮 finding 均以当前 diff 真修，无新 blocking，PASS。
- 系统性 follow-up：无
- 独立重跑证据：四类 JVM 定向测试 BUILD SUCCESSFUL；`tests/unit/test_verify_apk_flavors.py` 8 passed。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。清单 CALL_PHONE/CAMERA 在册、定位权限无上限、neverForLocation 保留，脚本新增精确校验且其单测 8 passed。
- AC-0002：TICK-VALID，re_verified。定向测试复跑通过，相机资源改原子持有与迟到自关、finally 按序释放（修复 f0001）。
- AC-0003：TICK-VALID，re_verified。超时与异常路径均 cancel 系统定位请求（修复 f0002），缺权与服务未开分支不变。
- AC-0004：TICK-VALID，re_verified。fromParts 编码后 # 不截断，定向测试覆盖 `138#123` 编码意图（修复 f0003）。
- AC-0005：TICK-VALID，re_verified。未开回统一缺权结构不变，监听服务注释口径已同步（修复 f0004）。
- AC-0006：TICK-VALID，re_verified。五条注册与状态回读不变，定向权限测试复跑通过，扫码与蓝牙扫描路径未改动。

coverage = 6 / 6

verdict: PASS

## Round 3 (2026-12-12T07:23:06+08:00)

reviewed_scope: 3e7262f184e8a963

## Findings

本轮无新发现。

## 结论

- 前轮 finding 复核：Round 2 四条保持已消除，无回退——相机原子持有与迟到自关、`CancellationSignal` 超时取消、`Uri.fromParts` 编码三处生产关键行仍在（`standalone_agent_host.kt:2662`、`:2712`、`:2774`），通知监听注释口径仍为统一缺权结构（`obot_notification_listener_service.kt:51`）。
- 交付面变化核对：与 Round 2 的 diff 统计逐项对比，全部生产文件行数不变（清单、宿主、控制器、运行时、注册表、监听服务与校验脚本均同 Round 2），变化仅 `progress.md` 处置记录与三处测试补强（拍照失败前后目录清单断言、通知真实连接生命周期与状态回读用例、`verify_apk_flavors` 门禁负例），无生产行为回归。
- 本轮新发现：0 条
- 未进表的提示：文件过大同 Round 2（`standalone_agent_host.kt` 3831 行、`open_api_controller.kt` 1785 行、`standalone_open_api_runtime.kt` 853 行、`api_full_surface_test.kt` 1982 行，按规则仅提示）。
- 总体判断：交付面变化仅测试与处置记录，生产行为与 Round 2 PASS 结论一致，PASS。
- 系统性 follow-up：无
- 独立重跑证据：四类 JVM 定向测试 BUILD SUCCESSFUL；`tests/unit/test_verify_apk_flavors.py` 8 passed（新增负例 `test_standalone_rejects_missing_camera_and_scan_flags` 已收集并通过）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。清单与校验脚本生产内容未变，新增门禁负例覆盖缺 CAMERA/缺 neverForLocation/定位限版本并随定向运行通过。
- AC-0002：TICK-VALID，re_verified。拍照生产路径未变，新增失败不留文件前后目录断言随定向运行通过。
- AC-0003：TICK-VALID，re_verified。定位生产路径未变，CancellationSignal 取消仍在（`standalone_agent_host.kt:2712`）。
- AC-0004：TICK-VALID，re_verified。拨号生产路径未变，fromParts 编码仍在（`standalone_agent_host.kt:2774`）。
- AC-0005：TICK-VALID，re_verified。通知生产路径未变，新增真实连接生命周期用例随定向运行通过。
- AC-0006：TICK-VALID，re_verified。注册与状态回读生产路径未变，新增授予态回读用例随定向运行通过。

coverage = 6 / 6

verdict: PASS

## Round 4 (2026-12-12T07:25:16+08:00)

reviewed_scope: 6f4583cfe8efba18

## Findings

本轮无新发现。

## 结论

- 前轮 finding 复核：Round 2 四条保持已消除，无回退——相机原子持有与迟到自关、定位 `CancellationSignal` 取消、拨号 `Uri.fromParts` 编码三处生产关键行仍在（`standalone_agent_host.kt:2663`、`:2712`、`:2774`），通知监听注释口径未变。
- 交付面变化核对：与 Round 3 的 diff 统计逐项对比，全部生产文件行数与内容不变，变化仅 `progress.md` 处置记录（+6 行）与 `standalone_runtime_permission_test.kt` 测试补强（+16 行：通知缓存种子记录的 id/package/title/text/posted_at_ms 字段映射断言、连接后在册状态 granted 断言），无生产行为变化、无回归。
- 本轮新发现：0 条
- 未进表的提示：文件过大同 Round 3（`standalone_agent_host.kt` 3831 行、`open_api_controller.kt` 1785 行、`standalone_open_api_runtime.kt` 853 行、`api_full_surface_test.kt` 1982 行，按规则仅提示）。
- 总体判断：交付面变化仅测试补强与处置记录，生产行为经强制重跑确认无回归，PASS。
- 系统性 follow-up：无
- 独立重跑证据：四类 JVM 定向测试以 `--no-build-cache` 强制重跑 BUILD SUCCESSFUL（7+45+5+8 条用例 failures=0，含通知种子字段映射新断言）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。清单与校验脚本生产内容未变，定向运行通过。
- AC-0002：TICK-VALID，re_verified。拍照生产路径未变，定向运行通过。
- AC-0003：TICK-VALID，re_verified。定位生产路径未变，CancellationSignal 取消仍在（`standalone_agent_host.kt:2712`）。
- AC-0004：TICK-VALID，re_verified。拨号生产路径未变，fromParts 编码仍在（`standalone_agent_host.kt:2774`）。
- AC-0005：TICK-VALID，re_verified。通知生产路径未变，新增种子字段映射与连接后状态断言随定向运行通过。
- AC-0006：TICK-VALID，re_verified。注册与状态回读生产路径未变，新增在册状态断言随定向运行通过。

coverage = 6 / 6

verdict: PASS
