# Task review t0128（reviewer_focus: 测试）

- task：`t0128_remove_mac_screen_sharing_debug_entry`
- spec：`docs/tasks/t0128_remove_mac_screen_sharing_debug_entry/task.md`
- diff_anchor：`823737c69223341759bfba51d5548c6a57b22253`
- target：`git diff 823737c69223341759bfba51d5548c6a57b22253`
- round：1
- reviewed_at：2026-12-09T13:36:49+08:00

reviewed_scope: 4907d05ea45ffc9f

## Findings

### t0128_test_f0001 - 移除推流 API 的断言对 Kotlin internal 成员字节码名恒真，属假绿

- 严重度：critical
- 锚点：AC-0001「手机 App 中已无电脑画面共享…后台持续推流发帧」
- 位置：`src/app/src/test/java/com/aiou/agent/agent/MacScreenSharingRemovalTest.kt:25-30`
- 问题：用例对 `AiOuAccessibilityService::class.java.declaredMethods` 断言不含 `startSharing` / `encodeBitmapForMacShare`。生产侧两方法原为 Kotlin `internal fun`，编译后 JVM 名为 `startSharing$app_debug` / `encodeBitmapForMacShare$app_debug`（同类现存 internal 成员实测为 `canShowControls$app_debug`、`startStandaloneStandby$app_debug`），`contains("startSharing")` 恒为 false。即便把推流 API 原样加回，该用例仍然通过，AC-0001 的「推流发帧入口已移除」等于没有测试证据。
- 建议：按字节码名短路 `$` 后缀比较（如 `it.name.substringBefore('$')`）或断言不存在该前缀的方法；补一条「临时恢复方法名应判红」的反向自检，避免再次写成恒真。

### t0128_test_f0002 - 删除 `test_adb_input_text_rejected_on_system_ui_before_sending` 后，新 `DeviceAdb.input_text` 的测试 App 守卫无测试

- 严重度：important
- 锚点：AC-0003 范围「强制切入 `DEV_TEST`…严禁触碰第三方真实应用」；同时是 `tests/e2e` 侧沿用的文字注入安全不变量
- 位置：`tests/e2e/device_adb.py:148-154`（实现），原用例在删除的 `tests/unit/test_e2e_agent.py`
- 问题：旧 `Adb.input_text` 有一条专门用例：前台为 `com.android.systemui` 时抛错且 `shell.call_count == 0`。新 `DeviceAdb.input_text` 重写了同一守卫（`package != TEST_APP` 抛 `DeviceError`），但删除旧文件时未迁移该用例，`tests/unit/test_adb_common.py` 只覆盖了前台为 `com.aiou.testapp` 的成功路径。守卫一旦被误删或改弱，离线门禁不会发现，ADB 文本注入可能落到第三方/系统界面。
- 建议：在 `tests/unit/test_adb_common.py` 补一条用例，mock `current_package` 返回非测试 App，断言 `DeviceError` 且无 `shell` 调用。

### t0128_test_f0003 - `captureFromScreenshot` 仍属端侧按需截图路径，删除 `ScreenshotCallbackTest` 后无资源释放断言

- 严重度：important
- 锚点：AC-0001「触发后立即取消在途请求」（取消/超时取帧必须释放截图资源）；测试策略「保留并验证…按需截图」
- 位置：`src/app/src/main/java/com/aiou/agent/service/capture_handoff.kt:10-22`、`src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:205-214`
- 问题：`captureFromScreenshot` 仍是生产路径（按需截图把 `HardwareBuffer` 转软件 Bitmap），升级前唯一断言「inactive 时仍关闭 hardware buffer 且不交付」的 `ScreenshotCallbackTest` 随推流测试一起删除。现存 `OnDemandCaptureTest` 通过 `onDemandShotHook` 注入结果，绕开真实截图回调，`CompactScreenshotTest` 只测编码；当前无任何测试约束 `result.hardwareBuffer.use{}` 与 `hardware.recycle()`。该不变量退化会直接造成 buffer 泄漏，且离线门禁无感。
- 建议：恢复一个针对 `captureFromScreenshot(active=false/true)` 的 Robolectric 用例（可用反射构造 `ScreenshotResult`，旧 `ScreenshotCallbackTest` 已有可用样板）。

### t0128_test_f0004 - `api audit and runtime log json…` 用例名不符实，未验证 audit 与运行日志 JSON

- 严重度：minor
- 锚点：测试命名/覆盖声明
- 位置：`src/app/src/test/java/com/aiou/agent/agent/MacScreenSharingRemovalTest.kt:69-72`
- 问题：用例只再次断言 `AgentState().encode()` 不含 `pairing`，与 `:45-56` 的 `agent state drops pairing…` 重复，既没有构造开放 API 审计 JSON，也没有读取端侧 runtime log JSON，名称给出的覆盖是虚的。
- 建议：删除该重复用例，或改为对 `open_api_controller` 的任务 JSON/审计请求体与 `RuntimeLogStore` 的一行 `steps.jsonl` 断言 `pairing` 字段缺失。

### t0128_test_f0005 - 主页运行态急停栏 `btnMainHardStop` 无入口级测试

- 严重度：minor
- 锚点：AC-0001 枚举的五个硬急停入口之一
- 位置：`src/app/src/main/res/layout/activity_main.xml:284`、`src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt:209-212`
- 问题：通知栏「急停释放」、胶囊、设置页按钮、开放 API `/v1/tasks/stop` 都有真实用例；主页红色底栏按钮没有任何测试点击它，`llRunningBar` 显隐与点击后的「已触发急停并立即释放外设」文案也未被断言。行为本身复用统一 `StandaloneAgentHost.hardStop()`，所以不阻断，但 AC 枚举的入口未逐项落实证据。
- 建议：在主页 UI 测试中置运行态、点击 `btnMainHardStop`，断言 `AgentStopHub` 取消回调与外设 `reset` 被触发（与 `StandaloneStandbyUiTest` 的通知栏急停用例同构）。

### t0128_test_f0006 - `docs/blueprint/testing.md` 仍宣称覆盖已删除的「Mac 长边编码」

- 严重度：minor
- 锚点：AC-0004「已同步…准确反映…」
- 位置：`docs/blueprint/testing.md:19`
- 问题：该行仍写 JVM 单测覆盖「按需短边缩图及内容区亮度采样与 Mac 长边编码」，而 `scaleByLongSide` / `encodeByLongSide` / `encodeBitmapForMacShare` 及 `CompactScreenshotTest` 相应用例已在本 diff 删除。测试蓝图对已退役能力做了虚假覆盖声明；`docs/blueprint/architecture.md:59` 另有「；。」连续标点残留。
- 建议：删除「及 Mac 长边编码」，修正标点；并在 `tests/unit/test_docs_consistency.py` 增补一条断言，禁止四份文档出现已退役能力关键词。

### t0128_test_f0007 - 开放 API 客户端的缺 Token、健康检查与 `adb forward` 回退无测试

- 严重度：minor
- 锚点：AC-0003「通过端侧开放 HTTP API…」
- 位置：`tests/e2e/run_regression.py:390-414`、`tests/e2e/harness_api.py:110-113`
- 问题：用例统一用 `--api-token token` 直接构造 `build_api_runner`，因此 `resolve_api_client` 的「缺 Token 即拒绝」「`/v1/health` 不 ok 即拒绝」「未给 `--api-url` 时 `adb forward` 走 127.0.0.1」三条分支，以及 `OpenApiClient` 空 token 抛错，均无断言。`test_build_parser_requires_api_token_and_uses_forwarded_default` 实际只断言默认值与枚举，未覆盖上述拒绝路径。
- 建议：补 2-3 条轻量用例（monkeypatch `DeviceAdb.run` 与 `OpenApiClient.health`），覆盖缺 Token/健康检查失败/走 forward 的分支。

### t0128_test_f0008 - `test_adb_common.py` 同一断言行重复两次

- 严重度：minor
- 锚点：测试代码质量
- 位置：`tests/unit/test_adb_common.py:89-90`
- 问题：两行完全相同 `assert "input keyevent KEYCODE_BACK" in shell_cmds`；删除 mock 桥的 `input text a%sb` 断言时复制残留，不增加任何覆盖。
- 建议：删除重复行；若仍需覆盖 `input_ascii_text`，另补独立断言。

## 结论

- 前轮 finding 复核：Round 1，无前轮。
- 改测方向复核：无「迁就实现」的改测。逐项核对：`test_docs_consistency.py` 改 handoff 断言、`encrypted_agent_state_test` 两条迁移用例改写、`WakeAutoStandbyTest` 前置条件由配对换为模型配置、`StandaloneStandbyUiTest`/`ReadinessCheckupTest` 跟随 `screen_receiver`→`aiou_recovery` 重命名、`CompactScreenshotTest` 删除长边断言、`test_e2e_regression.py`/`test_flow_benchmark.py` 改走开放 API 假实现，均由本 task 的规格变更或退役对象驱动，断言未反向迁就当前输出。`test_e2e_regression.py` 删除的 `test_agent_runtime` / `test_e2e_agent` / `test_screen_receiver` / `test_sharing_start` 等文件仅覆盖已删模块，属规格要求删除；顺序观察裁决能力在 `test_flow_benchmark.py` 的 AND/OR/虚假 finish 用例与 `test_run_scenarios_uses_graph_verdict…` 中保留。
- 本轮新发现：8 条（critical 1、important 2、minor 5）。
- 未进表的提示：
    - AC-0003 的真机部分依据 `.scratch/t0128_regression.json`、`t0128_regression_seed.json`（seed 2026）、`t0128_regression_final.json` 三份汇总（均 `passed=1`、五项指标非零、缺失节点为空）核对，未独立重跑设备。
    - `test_run_scenarios_*` 用 `FakeApi` 替代网络，属系统边界 mock，未替代被测逻辑；`parse_runtime_log` 的字段名与 `src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:179-225` 一致，本报告已交叉核对。
    - `encrypted_agent_state_test` 删除了「配对损坏则迁移整体中止」用例：`ReceiverPairing` 校验已不存在，该失败分支随之消失，属合法删除，不计 finding。
    - `docs/blueprint/testing.md` 已将离线验收命令更新为 `pytest tests/unit/test_harness_api.py tests/unit/test_e2e_regression.py tests/unit/test_flow_benchmark.py -q`，实跑通过。
- 总体判断：AC-0001 的推流移除证据是恒真断言、AC-0004 文档未收口，存在未解决的 critical 与 important，FAIL。
- 系统性 follow-up：无既有等价 tid；如需单独跟踪「端侧按需截图 HardwareBuffer 释放单测」，建议标题「补 captureFromScreenshot 硬件缓冲释放单测」/ slug `capture_from_screenshot_buffer_release_test`（非阻断，可随本轮修复一并补）。

### AC 复验方式

- AC-0001：TICK-VOID，re_verified。`MacScreenSharingRemovalTest.kt:25-30` 对 Kotlin internal 成员按未 mangle 名断言，恒真假绿；硬急停在通知栏（`StandaloneStandbyUiTest` 取消在途 + 外设 reset）、胶囊（`OmniVisualAndEndToEndTest:317,341`）、设置页（`StandaloneStandbyUiTest:254`）与开放 API（`open_api_server_test` stop 用例）有真实证据，主页 `btnMainHardStop` 无入口级测试。
- AC-0002：TICK-VALID，re_verified。退役脚本与测试在 worktree 中已删除且无引用；实跑 `pytest tests/unit -q`（403 passed）、`:app:testDebugUnitTest`（404 tests、0 failures）、`pytest .repo_template/tests -q -m contract`（408 passed、1 skipped）、`py_compile` 均通过。
- AC-0003：TICK-VALID，trust_prior。离线用例（`test_harness_api` 4 例、`test_e2e_regression`、`test_flow_benchmark`）复跑覆盖 DEV_TEST 写入与回读、任务提交/轮询、超时急停、设置恢复、种子复现、验证图裁决与五项指标；真机执行只能依据 `.scratch/t0128_regression*.json` 三份全通过汇总，未独立复跑设备。
- AC-0004：TICK-VOID，re_verified。`docs/blueprint/testing.md:19` 仍宣称覆盖已删除的「Mac 长边编码」；`tests/unit/test_docs_consistency.py` 只断言 handoff 的 `agent_runtime.py` 缺席，未覆盖 README/architecture/domain/testing 四份文档的清理，且 README 存在越界删节（见 `t0128_code_f0001`）。

coverage = 3 / 4

verdict: FAIL

## Round 2 (2026-12-09T13:50:25+08:00)

reviewed_scope: f659ba6ff750c1c9

### Findings

本轮 0 条新 finding。前轮 1 条 critical、2 条 important 已核实消除，剩余 minor 已转 `t0137`。

### 前轮 finding 复核

- `t0128_test_f0001`（critical）：**已消除**。`src/app/src/test/java/com/aiou/agent/agent/MacScreenSharingRemovalTest.kt:26-28` 改为先取 `declaredMethods.map { it.name }` 再 `any { it.contains("startSharing") }`；Kotlin `internal` 编译名 `startSharing$app_debug` 包含该子串，方法若恢复即判红，不再是 `List.contains` 精确匹配的恒真断言。同一文件 `:53-55` 的 `savePairing` / `loadPairing` 也是名称片段匹配。定向复跑 7 tests、0 failures。
- `t0128_test_f0002`（important）：**已消除**。`tests/unit/test_adb_common.py:97-110` 新增 `test_device_adb_input_text_only_targets_test_app`：前台为 `com.example.other` 时断言抛 `DeviceError` 且 `sent == []`，前台为测试 App 时断言 `sent == ["hello"]`，覆盖守卫拒绝与放行两侧；`pytest tests/unit/test_adb_common.py` 5 passed。
- `t0128_test_f0003`（important）：**已消除**。`src/app/src/test/java/com/aiou/agent/service/ScreenshotCallbackTest.kt:33-39` 直接调用生产 `captureFromScreenshot(active=false)`，断言返回 `null` 且 `hardware.isClosed`；`:42-47` 覆盖 `active=true` 分支的 `isClosed`。生产唯一调用点为 `src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:210`，资源释放不变量已有直接断言。定向复跑 2 tests、0 failures。
- `t0128_test_f0004`（minor）：**仍存在，已转入 `t0137`**。`MacScreenSharingRemovalTest.kt:68-72` 仍只重复断言 `AgentState().encode()` 不含 `pairing`，未验证开放 API 审计 JSON 与运行日志 JSON；`docs/tasks/t0137_firmware_removal_dead_code_and_test_gaps/task.md` 内容第 2 条已明列该用例，`progress.md` Round 1 表记为 `遗留`→`t0137`。
- `t0128_test_f0005`（minor）：**仍存在，已转入 `t0137`**。`src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt:209` 有 `btnMainHardStop` 实现，全仓测试仍无入口级点击用例；t0137 已登记。
- `t0128_test_f0006`（minor）：**已修**。`docs/blueprint/testing.md:19` 已删除「及 Mac 长边编码」，`docs/blueprint/architecture.md:59` 的「；。」标点已修正；四条文档 grep 无 `推流` / `画面共享配对` / `agent_runtime` 残留。
- `t0128_test_f0007`（minor）：**仍存在，已转入 `t0137`**。`resolve_api_client` 的缺 Token、`/v1/health` 非 ok、`adb forward` 默认地址三条分支，以及 `OpenApiClient` 空 token 仍无用例；t0137 内容第 2 条登记「补 Token/健康检查/`adb forward` 用例」。
- `t0128_test_f0008`（minor）：**仍存在，已转入 `t0137`**。`tests/unit/test_adb_common.py:89-90` 两行仍同为 `assert "input keyevent KEYCODE_BACK" in shell_cmds`；t0137 内容第 2 条登记「清理重复断言行」。

### 改测方向复核

无「迁就实现」的改测。f0001 由 `List.contains` 精确匹配改为方法名片段匹配，属加强断言而非放宽；f0002、f0003 为恢复/新增用例。`ScreenshotCallbackTest` 删除的成功投递、`takeScreenshotInto`、`screenshotTaker`、`onFailure` 用例，对应生产 helper（`capture_handoff.kt` 由 166 行降至 22 行）已随推流链路整体删除，属规格驱动删除，非改预期迁就实现。

### 本轮新发现

0 条。

- 未进表的提示：
    - `ScreenshotCallbackTest` 的 `conversion failure still closes the hardware buffer` 未断言返回 `null`，无法区分 Robolectric 下 `Bitmap.wrapHardwareBuffer` 是抛异常还是返回 `null`；资源释放不变量本身已由 `isClosed` 覆盖，分支精度可随 `t0137` 顺手收敛，不进 finding。
    - 复跑证据：`pytest tests/unit` 404 passed；`pytest .repo_template/tests -q -m contract` 408 passed、1 skipped；`:app:testDebugUnitTest` 与 `:testapp:testDebugUnitTest` BUILD SUCCESSFUL（app 侧 406 tests、0 failures、0 skipped）；`py_compile scripts/*.py tests/e2e/*.py` 通过。
    - AC-0003 真机部分仍依据 `.scratch/t0128_regression.json`、`t0128_regression_seed.json`、`t0128_regression_final.json` 三份 `passed=1` 汇总，本轮未重跑设备。
    - `git status --porcelain` 仅两份 reviewer 报告为未跟踪文件，无 implementer 侧不可见交付文件。
- 总体判断：前轮 critical/important 均已真实消除，无新增阻断，minor 已按 `t0137` 遗留处置，PASS。
- 系统性 follow-up：`t0137`（draft，已登记）：清理共享移除残留死代码并补齐硬急停/API 测试缺口。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`MacScreenSharingRemovalTest` 7 例（片段匹配的推流 API 断言、`StandbyMode` 无 `MAC_SHARE`、`SettingsSheetKind` 无 `DEBUG`、无 `EXTRA_OPEN_DEBUG_SHARE`、`AgentState` 无 `pairing`、`ReceiverPairing` 类不存在）全过；源码 grep 无 `startSharing` / `encodeBitmapForMacShare` / `aiou_pairing` 导入，`local_agent_store.kt:105-115` 仅一次性清理退役偏好；硬急停由 `StandaloneStandbyUiTest:180`（通知栏 `HardStopReceiver`）、`:254-256`（设置页取消 + 外设释放）、`OmniVisualAndEndToEndTest:341`（胶囊）、`open_api_server_test.kt:323-334,519-527`（单任务/全局 stop）、`HardStopTest:65`（hub 释放 HID）支撑；主页 `btnMainHardStop` 无入口级用例，按 minor 遗留 t0137。
- AC-0002：TICK-VALID，re_verified。退役脚本与测试在 worktree 中已删除且无引用；`pytest tests/unit` 404 passed、`:app`/`:testapp` 单测 0 failures、`pytest .repo_template/tests -q -m contract` 408 passed+1 skipped、`py_compile` 通过。
- AC-0003：TICK-VALID，trust_prior。离线 `test_harness_api` / `test_e2e_regression` / `test_flow_benchmark` 27 passed，覆盖 `DEV_TEST` 围栏、提交/轮询、超时急停、种子复现、验证图 AND/OR 裁决与五项指标；真机执行依赖 `.scratch/t0128_regression*.json` 三份全通过汇总，未独立复跑设备。
- AC-0004：TICK-VALID，re_verified。`README.md:57` 配件拉起与自动待命整节已恢复；`docs/blueprint/architecture.md:3`、`domain.md:43`、`testing.md:19` 均无电脑画面共享/推流/`agent_runtime` 旧编排描述，`testing.md` 已改为端侧开放 API 回归说明。

coverage = 3 / 4

verdict: PASS

## Round 3 (2026-12-09T14:03:15+08:00)

reviewed_scope: 19899a6b60e93e25

### 前轮 finding 复核

- `t0128_test_f0001`（critical）：**已消除**。`src/app/src/test/java/com/aiou/agent/agent/MacScreenSharingRemovalTest.kt:26-29` 仍按 `declaredMethods.map { it.name }.any { it.contains(...) }` 片段匹配，Kotlin `internal` 编译名 `startSharing$app_debug` 命中即判红，非恒真。`:53-55` 的 `savePairing` / `loadPairing` 同样为片段匹配。本轮 `--rerun-tasks` 复跑该 7 例全过。
- `t0128_test_f0002`（important）：**已消除**。`tests/unit/test_adb_common.py:97-110` 覆盖非测试 App 抛 `DeviceError` 且 `sent == []`、测试 App 放行 `sent == ["hello"]` 两侧；文件实测通过。
- `t0128_test_f0003`（important）：**已消除**。`src/app/src/test/java/com/aiou/agent/service/ScreenshotCallbackTest.kt:33-39` 调生产 `captureFromScreenshot(active=false)` 断言 `null` 且 `hardware.isClosed`，`:42-48` 覆盖 `active=true` 的 `isClosed`；2 例复跑全过。
- `t0128_test_f0004`（minor）：**仍存在，已转入 `t0137`**。`MacScreenSharingRemovalTest.kt:68-72` 仍只断言 `AgentState().encode()` 不含 `pairing`，未验证 API 审计与运行日志 JSON；`t0137` 内容第 2 条已登记。
- `t0128_test_f0005`（minor）：**仍存在，已转入 `t0137`**。`grep -rn btnMainHardStop src/app/src/test` 零命中，主页红色底栏仍无入口级点击用例；`t0137` 内容第 2 条已登记。
- `t0128_test_f0006`（minor）：**已消除**。`docs/blueprint/testing.md:19` 已无「Mac 长边编码」，改为开放 API 回归说明。
- `t0128_test_f0007`（minor）：**仍存在，已转入 `t0137`**。`resolve_api_client` 缺 Token / `/v1/health` 非 ok / `adb forward` 默认地址三条分支与 `OpenApiClient` 空 token 仍无用例；`t0137` 内容第 2 条已登记。
- `t0128_test_f0008`（minor）：**仍存在，已转入 `t0137`**。`tests/unit/test_adb_common.py:89-90` 两行仍同为 `assert "input keyevent KEYCODE_BACK" in shell_cmds`；`t0137` 内容第 2 条已登记。

### 改测方向复核

本轮无测试文件改动（`find src/app/src/test tests/unit tests/e2e -newermt "2026-12-09 13:45"` 仅命中 `__pycache__`），不存在新增「迁就实现」改测。

### 本轮新发现

0 条。

- 未进表的提示：
    - `progress.md` 处置表自 `t0128_test_f0006` 起与评审报告编号错位：表内 f0006 记 Token/健康检查、f0007 记重复断言行、f0008 记已修的 testing.md；报告实际为 f0006=testing.md、f0007=Token/健康检查、f0008=重复断言行。`t0137` 只按 `f0004~f0008` 区间引用，内容无遗漏，属追溯歧义非行为缺陷，建议实施方按报告 ID 校准表格与 `t0137` 来源行（与 `review_code` Round 2 指出的 code 侧错位同源）。
    - `src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:362` 注释仍写「保留配置、密钥、用户记忆与调试配对」，`AgentState.pairing`/`ReceiverPairing` 已删除，属注释残留；不在 AC-0004 指定的四份文档内，建议随 `t0137` 死代码清理一并删除。
    - `docs/blueprint/architecture.md:50` 已改为「端侧设置、密钥、任务历史与偏好记忆」，`review_code` Round 2 的 `t0128_code_f0005` 所指「调试配对」残留在本 worktree 已不存在；code 轴需其 Round 3 独立复核后更新 `review_code.md`。
    - 门禁复跑（本轮）：`py_compile` 通过；`pytest tests/unit -q` 404 passed；`pytest .repo_template/tests -q -m contract` 408 passed、1 skipped；`gradlew :app:testDebugUnitTest --rerun-tasks` BUILD SUCCESSFUL（app 406 tests、0 failures、0 skipped；`MacScreenSharingRemovalTest` 7、`ScreenshotCallbackTest` 2）；`:testapp:testDebugUnitTest` BUILD SUCCESSFUL（上游缓存命中，输入未变）；`doctor_cmd` 六条环境检查全部通过。`tests/unit/test_e2e_regression.py tests/unit/test_flow_benchmark.py tests/unit/test_harness_api.py tests/unit/test_adb_common.py` 32 passed。
    - AC-0003 真机部分仍依据 `.scratch/t0128_regression.json`、`t0128_regression_seed.json`、`t0128_regression_final.json` 三份 `passed=1` 汇总（默认种子 7 步、`--seed 2026` 12 步、五项指标非零），本轮未重跑设备。
    - `git status --porcelain` 除两份 reviewer 报告外无新增未跟踪交付文件；`t0137` 的 `task.md`/`progress.md` 已入库为合规 `draft`。
- 总体判断：前轮 critical/important 均已真实消除，测试侧无新增阻断；剩余 minor 全部有 `t0137` 落点，PASS。
- 系统性 follow-up：`t0137`（draft）：清理共享移除残留死代码并补齐硬急停/API 测试缺口。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。生产代码 grep `startSharing` / `encodeBitmapForMacShare` / `ReceiverPairing` / `open_debug_share` / `aiou_pairing` / `FrameSender` / `FrameThrottlePolicy` / `MAC_SHARE` 零命中；`MacScreenSharingRemovalTest` 7 例复跑全过（片段匹配的推流 API 断言、`StandbyMode` 无 `MAC_SHARE`、`SettingsSheetKind` 无 `DEBUG`、无 `EXTRA_OPEN_DEBUG_SHARE`、`AgentState` 丢弃 `pairing` 且兼容旧快照、`ReceiverPairing` 类不存在）；`ScreenshotCallbackTest` 2 例断言 `captureFromScreenshot` 关闭 `HardwareBuffer`；硬急停由 `HardStopTest` 4 例（含 hub 释放 HID）、`StandaloneStandbyUiTest` 7 例（通知栏 `HardStopReceiver`、设置页取消 + 外设释放）、`OmniVisualAndEndToEndTest` 胶囊、`open_api_server_test` 任务级/全局 stop 支撑；主页 `btnMainHardStop` 仍无入口级用例，按 minor 遗留 `t0137`。
- AC-0002：TICK-VALID，re_verified。`screen_receiver.py`、`agent_runtime*.py`、`chinese_input.py`、`e2e_agent.py`、`mock_hid_bridge.py` 及对应单测在 worktree 已删除且生产/测试代码零引用；本轮 `py_compile`、`pytest tests/unit` 404 passed、`:app` 406 tests + `:testapp` 单测 0 failures、contract 408 passed+1 skipped、`doctor_cmd` 六项环境检查全部通过。
- AC-0003：TICK-VALID，trust_prior。离线 `test_e2e_regression` / `test_flow_benchmark` / `test_harness_api` / `test_adb_common` 32 passed，覆盖 `DEV_TEST` 强制写入与回读、任务提交/轮询、超时急停、设置恢复、种子复现、验证图 `deps` AND / `next` OR 裁决与五项指标；真机执行依赖 `.scratch/t0128_regression*.json` 三份全通过汇总，未独立复跑设备。
- AC-0004：TICK-VALID，re_verified。四份文档 grep `推流` / `画面共享` / `画面共享配对` / `调试配对` / `agent_runtime` / `screen_receiver` / `Mac 长边编码` 均零命中；`README.md:47-55` 已改为 ADB 端口转发 + Bearer + `DEV_TEST` 的开放 API 回归说明，`docs/blueprint/testing.md:19` 同步；`architecture.md:50` 的「调试配对」残留已删除。

coverage = 3 / 4

verdict: PASS
