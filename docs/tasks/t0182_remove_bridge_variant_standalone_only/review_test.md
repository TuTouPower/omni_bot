# Task review t0182（reviewer_focus: 测试）

- task：`t0182_remove_bridge_variant_standalone_only`
- spec：`docs/tasks/t0182_remove_bridge_variant_standalone_only/task.md`
- diff_anchor：`ff5d30e269b1d79c59452d060c96a467d8df2132`
- target：`git diff ff5d30e269b1d79c59452d060c96a467d8df2132`
- round：1
- reviewed_at：2026-12-12T03:33:08+08:00

reviewed_scope: 851b1aa8856c9047

## Findings

### t0182_test_f0001 - 恒真断言 `or True` 使模型不打包检查行永真

- 严重度：important
- 锚点：危险模式（恒真断言）；AC-0005 固件/打包校验测试面（同文件模型不打包真实产物断言）
- 位置：`tests/unit/test_verify_apk_flavors.py:234`，测试 `test_main_fails_real_apk_with_model_and_requires_existing_variant`
- 问题：`assert "ASR_MODEL_FILE" not in output.err or True` 无论 `output.err` 内容如何恒真，该行不提供任何证据。相邻下一行 `assert "模型不打包" in output.err`（`tests/unit/test_verify_apk_flavors.py:235`）真实断言失败文本，故覆盖未全失，但死断言行本身按危险模式最低 important，且与原断言 `"assets/asr" in output.err` 相比是弱化痕迹：脚本失败行实际输出 `FAIL ASR 模型不打包（运行时下载）：assets/asr/model.int8.onnx`（`scripts/verify_apk_flavors.py:138`、`scripts/verify_apk_flavors.py:48`），原路径断言本可直接成立，无需恒真兜底。
- 建议：删除恒真行，或改回真实断言 `assert "assets/asr/model.int8.onnx" in output.err`，保留下一行模型不打包断言。

### t0182_test_f0002 - find_devices simulate 样本仍输出 bridge edition 且契约测试不查 edition 值，AC-0006 打勾无支撑

- 严重度：important
- 锚点：AC-0006（发现脚本不再出现 bridge 变体运行契约描述；`find_devices` 三脚本 `--simulate` 契约自检通过）
- 位置：`assets/user_skill/obot/scripts/find_devices.py:203`、`assets/user_skill/obot/scripts/find_devices.py:214`、`assets/user_skill/obot/scripts/find_devices.sh:172`、`assets/user_skill/obot/scripts/find_devices.sh:173`、`assets/user_skill/obot/scripts/find_devices.ps1:55`、`assets/user_skill/obot/scripts/find_devices.ps1:56`；测试 `tests/unit/test_user_skill_contract.py:31`
- 问题：三脚本 simulate 样本设备仍硬编码 `edition="bridge"`，reviewer 实测 py/sh `--simulate` 输出两台 `edition=bridge` 设备，与 `/v1/health` 恒 `standalone` 契约矛盾，AC-0006「发现脚本不再出现 bridge 变体运行契约描述」不成立。契约测试 `test_simulate_outputs_are_isomorphic`（`tests/unit/test_user_skill_contract.py:31`）仅断言字段集与 `discovery_source`，不查 `edition` 值；本轮 `pytest tests/unit/test_verify_apk_flavors.py tests/unit/test_user_skill_contract.py -q` 11 passed 与残留并存，证明打勾后证据不足以支撑 AC-0006。测试侧已同步 mock 探活 payload 为 standalone（`tests/unit/test_user_skill_contract.py:115`），但 simulate 夹具与产品脚本样本未同步、也无值断言兜底。
- 建议：三脚本 simulate 样本 `edition` 改 `standalone`；`test_simulate_outputs_are_isomorphic` 及 mock 发现测试增加 `edition == "standalone"` 值断言，防回归。

## 结论

- 改测方向复核：未发现迁就实现的改测。删除 `BridgeApiEditionRoutingTest`（`src/app/src/testBridge/java/com/obot/app/api/bridge_api_edition_routing_test.kt`）合法：其断言全部锚定已删除的 bridge 变体语义（bridge edition、501 `UNSUPPORTED_IN_BRIDGE` 健康行/矩阵），规格要求该矩阵整体消失；替代覆盖在套件层成立——`ApiStandaloneRoutingTest` 正向断言 health standalone 与 tasks 202/vlm-profiles 200/wake-words 200/voice-listen 200（`src/app/src/test/java/com/obot/app/api/api_standalone_routing_test.kt:36`、`src/app/src/test/java/com/obot/app/api/api_standalone_routing_test.kt:42`），transcript 正向在 `src/app/src/test/java/com/obot/app/api/api_full_surface_test.kt:1221`，极简 501 在 `src/app/src/test/java/com/obot/app/api/api_full_surface_test.kt:1240`，socket 层通用覆盖在 `OpenApiServerTest`（本轮 40 tests 全绿），子路由由既有 FullSurface 共享用例覆盖。`BridgeHomeUiTest` 设置入口由 GONE 反转为 VISIBLE+点击（`src/app/src/test/java/com/obot/app/ui/bridge_home_ui_test.kt:109`）为规格驱动语义替换：测试源集由 bridge 专属迁入主源集（仅 standalone 构建），旧语义随变体删除失效，新断言对应此前 standalone 配置下既有行为且加强了点击跳转断言，非迁就新实现。其余改测均为删除 `ApiEdition` 参数/分支后适配与规格删除（`ApiReadinessTest` 删 bridge VLM 不适用用例、FullSurface 删 bridge 501 子断言保留 standalone 正向断言、`ReadinessCheckupTest` 删除 standalone Assume 后无条件执行属加强、verify 脚本测试删 bridge 分支并新增 standalone 16M 固件拒绝用例）；仅 `tests/unit/test_verify_apk_flavors.py:234` 恒真行见 f0001。
- 复验执行：reviewer 独立重跑定向 JVM（`ApiStandaloneRoutingTest` 5、`ApiReadinessTest` 1、`ApiFullSurfaceTest` 38、`BridgeHomeUiTest` 11、`ReadinessCheckupTest` 26、`OpenApiServerTest` 40，均为 failures=0）与 `pytest tests/unit/test_verify_apk_flavors.py tests/unit/test_user_skill_contract.py -q`（11 passed，含真实 standalone APK 联动用例执行），并实测 py/sh `--simulate` 输出；未跑全量 `test_cmd`。首次 JVM 组合运行 Gradle 因 binary 结果状态哈希失败，XML 显示五类全绿后拆分重跑均 BUILD SUCCESSFUL。
- 本轮新发现：2 条
- 未进表的提示：`api_standalone_routing_test.kt:59` 仅断言非 `UNSUPPORTED_IN_BRIDGE` 错误码（负向单测），单独看可被其他错误码绕过，但同文件正向状态断言与 FullSurface transcript/极简用例构成套件层证据，可后续强化为状态码断言，不单独阻断；`tests/unit/test_verify_apk_flavors.py:249` 真实产物用例无构建时 `pytest.skip` 为既有条件跳过（非本轮新增），本轮因 standalone APK 已构建而真实执行通过；危险模式扫描其余项（`.skip`/`.only` 新增、注释断言、静默错误抑制、timeout/容差放大、条件跳过弱化、mock 内部类）本轮 diff 无命中，`EditionTestRuntime` 仍只在 `OpenApiRuntime` 边界替身、控制器为真实生产逻辑。
- 总体判断：存在 2 条未解决 important，AC-0006 打勾作废，FAIL。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`ApiStandaloneRoutingTest` 断言 `BuildConfig.FLAVOR == standalone` 并通过，Gradle 任务清单无 bridge 任务，`docs/blueprint/testing.md:46` 的 test_cmd 只剩 standalone 任务。
- AC-0002：TICK-VALID，re_verified。独立重跑通过 health=standalone、tasks/vlm-profiles/wake-words/voice-listen 正向状态断言与极简模式 501 `UNSUPPORTED_IN_MINIMAL_MODE`、关极简后 transcript 恢复 200。
- AC-0003：TICK-VALID，re_verified。合并清单实测含 `RECORD_AUDIO`、`FOREGROUND_SERVICE_MICROPHONE` 与 `specialUse|microphone`，verify 脚本单测真实 APK 用例通过。
- AC-0004：TICK-VALID，re_verified。`ReadinessCheckupTest` 极简跳转 `BridgeHomeActivity` 与迁移后 `BridgeHomeUiTest` 11 tests 独立重跑通过，含设置入口点击打开全量设置。
- AC-0005：TICK-VALID，re_verified。`src/bridge` 已不存在，standalone 固件超 16M 单槽与哈希不一致拒绝用例（`tests/unit/test_verify_apk_flavors.py:143`）及真实 APK 结构门禁本轮通过；f0001 恒真行不在固件断言路径上。
- AC-0006：TICK-VOID，re_verified。三脚本 simulate 样本仍输出 `edition=bridge`（py/sh 实测、ps1 同行号），且 simulate 契约测试仅查字段集不查 edition 值，打勾证据不足。

coverage = 6/6

verdict: FAIL

## Round 2 (2026-12-12T03:37:46+08:00)

reviewed_scope: 8da1777e294ef4c5

### Findings

本轮新发现：无。

## 结论

- 前轮 finding 复核：`t0182_test_f0001` 已消除——恒真行已删除，现仅剩真实断言 `assert "模型不打包" in output.err`（`tests/unit/test_verify_apk_flavors.py:234`，配合 `assert code == 1` 与 evaluate 层同文本断言 `tests/unit/test_verify_apk_flavors.py:129`），与脚本失败标签 `ASR 模型不打包（运行时下载）`（`scripts/verify_apk_flavors.py:139`）对应，本轮 pytest 通过证明断言承重，非换形式弱化；`t0182_test_f0002` 已消除——三脚本 simulate 样本均改 standalone（`assets/user_skill/obot/scripts/find_devices.py:203`、`assets/user_skill/obot/scripts/find_devices.py:214`、`assets/user_skill/obot/scripts/find_devices.sh:172`、`assets/user_skill/obot/scripts/find_devices.sh:173`、`assets/user_skill/obot/scripts/find_devices.ps1:55`、`assets/user_skill/obot/scripts/find_devices.ps1:56`），reviewer 实测 py/sh `--simulate` 输出全部 `edition=standalone` 且脚本目录无 bridge edition 残留；契约测试 py/sh 逐设备无条件断言 `device["edition"] == "standalone"`（`tests/unit/test_user_skill_contract.py:45`）、ps1 静态断言 standalone 在册且 bridge 不在册（`tests/unit/test_user_skill_contract.py:53`），样本改回 bridge 即红，非恒真。
- 改测方向复核：无迁就实现改测；本轮修复为规格驱动（删恒真行保留真实断言、新增 edition 值断言锚定 health 恒 standalone 契约），无就地改预期迁就输出。
- 本轮新发现：0 条
- 复验执行：独立重跑 `pytest tests/unit/test_verify_apk_flavors.py tests/unit/test_user_skill_contract.py -q`（11 passed，含真实 standalone APK 联动）与定向 JVM 六类共 121 tests 全绿（ApiStandaloneRoutingTest 5、ApiReadinessTest 1、ApiFullSurfaceTest 38、BridgeHomeUiTest 11、ReadinessCheckupTest 26、OpenApiServerTest 40；组合运行一次 Gradle XML 写入失败后拆分重跑 BUILD SUCCESSFUL）；本轮 diff 新增行危险模式扫描无命中（仅既有 `pytest.skip` 改名行，真实产物存在时已执行）。
- 未进表的提示：ps1 的 pwsh 执行分支（`tests/unit/test_user_skill_contract.py:60`）输出仅查字段集不查 edition 值，ps1 edition 靠静态 token 锁定（`tests/unit/test_user_skill_contract.py:53`），可后续补输出值断言，不阻断；Round 1 其余提示（负向路由断言、真实产物 skip）保持不变。
- 总体判断：前轮两条 important 均已真实消除且无新 blocking finding，PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。ApiStandaloneRoutingTest 断言 `BuildConfig.FLAVOR == standalone` 本轮通过，verify 脚本 standalone 主入口用例同轮通过。
- AC-0002：TICK-VALID，re_verified。本轮重跑 routing 与 FullSurface 类通过，health=standalone、正向路由状态与极简 501 `UNSUPPORTED_IN_MINIMAL_MODE` 均有真实断言。
- AC-0003：TICK-VALID，re_verified。真实 standalone APK 联动用例本轮通过（evaluate 对真实合并 Manifest 查麦克风权限与服务类型），另含无麦克风拒绝断言（`tests/unit/test_verify_apk_flavors.py:140`）。
- AC-0004：TICK-VALID，re_verified。ReadinessCheckupTest 26 与 BridgeHomeUiTest 11 本轮重跑通过，极简跳转与面板设置入口行为有真实断言。
- AC-0005：TICK-VALID，re_verified。standalone 固件超槽/哈希拒绝用例（`tests/unit/test_verify_apk_flavors.py:143`）与真实 APK 结构门禁本轮通过，恒真行已删。
- AC-0006：TICK-VALID，re_verified。py/sh `--simulate` 实测 edition 全为 standalone、ps1 样本同值，契约测试新增 edition 值断言（`tests/unit/test_user_skill_contract.py:45`、`tests/unit/test_user_skill_contract.py:53`）并通过。

coverage = 6/6

verdict: PASS

## Round 3 (2026-12-12T03:41:47+08:00)

reviewed_scope: 658a639f5ecf481e

### Findings

本轮新发现：无。

## 结论

- 前轮 finding 复核：`t0182_test_f0001`、`t0182_test_f0002` 保持已消除（Round 2 结论不变）；自 Round 2 指纹 `8da1777e294ef4c5` 以来，交付文件清单与内容除 `src/app/build.gradle.kts` 末尾空行删除外无变化——以当前 diff 为准核查：非流程交付文件清单与 Round 2 一致（diff 中新增的 review 报告为暂存状态变化，不计交付内容），晚于 Round 2 报告写入时刻的交付文件仅 `src/app/build.gradle.kts` 一项，该文件现以单换行结尾且 `git diff --check` 对锚点干净，测试文件内容与断言（如 `tests/unit/test_verify_apk_flavors.py:234`、`tests/unit/test_user_skill_contract.py:45`）与 Round 2 复核时一致。
- 改测方向复核：无（本轮无任何测试改动）。
- 本轮新发现：0 条
- 复验执行：独立重跑 `pytest tests/unit/test_verify_apk_flavors.py tests/unit/test_user_skill_contract.py -q`（11 passed，含真实 standalone APK 联动与 edition 值断言）、`ApiStandaloneRoutingTest` 与 `ApiReadinessTest`（BUILD SUCCESSFUL，证明空行删除后构建脚本可正常解析）、`BridgeHomeUiTest`/`ReadinessCheckupTest`/`OpenApiServerTest`（组合运行全绿）；`ApiFullSurfaceTest` 组合运行出现 1 例失败（`production listener moves after PATCH...` 于 `src/app/src/test/java/com/obot/app/api/api_full_surface_test.kt:1532` 旧端口不可达断言），同代码单独重跑 38/38 通过，且 Round 1、Round 2 同类组合运行均通过、相关代码自 Round 2 未变，判定为既有时序 flaky，非本轮引入回归。
- 未进表的提示：上述 ApiFullSurfaceTest 端口监听时序断言存在偶发 flaky（旧端口关闭传播时序），为本 task 既有测试面，非本轮 diff 引入，建议后续单独跟进，不阻断本轮。
- 总体判断：指纹过期原因已确认仅为末尾空行删除，测试面无变化，前轮结论保持，PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`ApiStandaloneRoutingTest` 本轮重跑通过（FLAVOR=standalone），构建脚本空行删除后 Gradle 运行正常。
- AC-0002：TICK-VALID，re_verified。routing 类本轮通过，`ApiFullSurfaceTest` 单独重跑 38/38 通过（含极简 501 与正向路由断言）。
- AC-0003：TICK-VALID，re_verified。pytest 真实 standalone APK 联动用例本轮通过，覆盖合并 Manifest 麦克风权限与服务类型校验。
- AC-0004：TICK-VALID，re_verified。`BridgeHomeUiTest` 11 与 `ReadinessCheckupTest` 26 本轮重跑通过。
- AC-0005：TICK-VALID，re_verified。standalone 固件超槽/哈希拒绝与真实 APK 结构门禁断言在本轮 pytest 中通过。
- AC-0006：TICK-VALID，re_verified。本轮 pytest 含 edition 值断言通过，simulate 样本 standalone 与脚本目录无 bridge edition 残留的状态自 Round 2 未变。

coverage = 6/6

verdict: PASS
