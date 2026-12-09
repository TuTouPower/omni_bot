# Task review t0128（reviewer_focus: 代码）

- task：`t0128_remove_mac_screen_sharing_debug_entry`
- spec：`docs/tasks/t0128_remove_mac_screen_sharing_debug_entry/task.md`
- diff_anchor：`823737c69223341759bfba51d5548c6a57b22253`
- target：`git diff 823737c69223341759bfba51d5548c6a57b22253`
- round：1
- reviewed_at：2026-12-09T13:33:05+08:00

reviewed_scope: 4907d05ea45ffc9f

## Findings

### t0128_code_f0001 - AC-0004 文档收口越界删除无关章节，并残留已删除能力的虚假覆盖描述

- 严重度：important
- 锚点：AC-0004「`README.md`…已同步移除电脑画面共享配对与旧 Mac 编排操作说明，准确反映端侧全自承载架构…」；同时违反「不偏航：不得改动与本 task 无关的内容」
- 位置：`README.md:37`（原「配件拉起与确认共享」整节已在 diff 中删除）、`docs/blueprint/testing.md:19`
- 问题：
    1. README 相对 anchor 删除了一整节与电脑画面共享无关的产品说明：NFC `aiou://wake` 碰一碰拉起、USB 设备过滤 `usb_device_filter` 拉起、权限齐备自动进入后台待命、执行期贴边迷你胶囊、纯 HID 设备 USB 拉起待实机验证。这些能力与配置仍然存在且是最终产品主通道（`src/app/src/main/res/xml/usb_device_filter.xml`、`docs/blueprint/architecture.md:27`、`docs/specs/standalone_voice_assistant.md:35`、`:38`），spec 也没有要求删除。当前 README 全文已无任何 `NFC` / `胶囊` / `配件` 字样（`grep -n "NFC\|胶囊\|配件" README.md` 零命中），读者无法再从 README 得知如何用 NFC/USB 拉起与急停胶囊。
    2. `docs/blueprint/testing.md:19` 仍声称 JVM 单测覆盖「按需短边缩图及内容区亮度采样与 **Mac 长边编码**」，但 `ScreenshotScalePolicy.scaleByLongSide` / `encodeByLongSide` 与 `encodeBitmapForMacShare` 已在本 diff 全部删除，`CompactScreenshotTest` 对应用例也一并删除。该句是对已退役能力的虚假覆盖描述，与 AC-0004「已同步移除」相反。
- 建议：恢复 README 的 NFC/USB/胶囊章节，仅把「共享/确认共享」措辞改为「待命」；`testing.md:19` 删除「及 Mac 长边编码」。两处修完后重新评估 AC-0004 打勾。

### t0128_code_f0002 - `architecture.md` 缩图条目引入标点错误

- 严重度：minor
- 锚点：行为无影响，AC-0004 文档质量
- 位置：`docs/blueprint/architecture.md:59`
- 问题：重写 `t052` 条目时留下「…归一化坐标零偏移映射；。`AgentAction.Wait` 经…」，出现「；。」连续标点，属编辑残留。
- 建议：改为「…零偏移映射。`AgentAction.Wait` 经…」。

### t0128_code_f0003 - 前台待命通知保留不可达的「画面共享」分支与未使用的 `show()`

- 严重度：minor
- 锚点：AC-0001「手机 App 中已无电脑画面共享…相关设置入口与配置字段」的语义残留（当前不可达，故不阻断）
- 位置：`src/app/src/main/java/com/aiou/agent/service/sharing_notification.kt:26-32`、`:46`
- 问题：`showForeground(standalone: Boolean)`（`AiOuAccessibilityService.kt:157,286-287`）唯一调用点固定传 `true`，因此 `build()` 中 `standalone = false` 的标题「欧宝画面共享已开启」正文「点按「暂停/停止待命」可结束传输」整段是死分支；`SharingNotification.show()` 也无任何调用点（全仓仅 Activity/Dialog 的 `.show()`）。退役推流链路后这两处仍以「画面共享」为用户文案载体，后续若有人误用默认参数会把已删除能力的文案重新暴露。
- 建议：`build()` 去掉 `standalone` 参数与 false 分支（或至少删除共享文案），删除未使用的 `show()`；通道名「待命与画面控制」与 id `screen_sharing` 可顺带更名为待命语义。

### t0128_code_f0004 - 退役清理遗留死代码与孤儿测试资源

- 严重度：minor
- 锚点：行为无影响；删除不彻底
- 位置：`src/app/src/test/resources/share_test_cert.pem`、`tests/e2e/adb_common.py:15-17`、`tests/e2e/device_adb.py:66-69,99-102`、`tests/e2e/harness_api.py:179-180`
- 问题：
    1. `share_test_cert.pem` 原供 `ReceiverPairing` 证书校验使用，`ReceiverPairing` 与相关测试已删除，该 fixture 现已零引用（`grep -rn share_test_cert` 仅命中历史构建产物）。
    2. `adb_common.py:15-17` 仍把 `scripts/` 注入 `sys.path`，原本只为 `from agent_runtime_common import TEST_APP`；该 import 已删除，注入不再有任何消费者。
    3. `DeviceAdb.installed_version` 与 `DeviceAdb.is_unlocked` 在新文件中零调用（`DeviceWindowSampler` 只用 `screen_state()`）。
    4. `OpenApiClient.stop_task` 零调用（脚本统一走 `/v1/tasks/stop`）。
- 建议：删除孤儿 fixture、无用路径注入与未使用方法；若要保留 `stop_task`，在脚本里用它替代 `stop_all` 之外的场景或补测试。

## 结论

- 前轮 finding 复核：Round 1，无前轮。
- 本轮新发现：4 条（important 1、minor 3）。
- 未进表的提示：
    - 文件过大：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1737 行、`MainActivity.kt` 910 行，但本 task 对两者均为净减行，未因本 task 继续堆大；`tests/e2e/run_regression.py` 477 行低于脚本/测试阈值 600，不构成 finding。
    - 圈复杂度：`tests/e2e/run_regression.py` 内 `build_api_runner.run` 约 8-9、`run_scenarios` 约 8-10，均 < 15；无新增高复杂度函数。
    - 范围外观察（交 test reviewer / 后续）：`src/app/src/test/java/com/aiou/agent/agent/MacScreenSharingRemovalTest.kt:25-29` 用 `declaredMethods` 断言不存在 `startSharing` / `encodeBitmapForMacShare`，但 Kotlin `internal` 成员字节码名为 `startSharing$app_debug`（已用 javap 核实），该两条断言恒真，不能作为删除证据；同一测试类的 `SettingsSheetKind` / `StandbyMode` / 常量断言是有效的。保留逻辑 `captureFromScreenshot`（`src/app/src/main/java/com/aiou/agent/service/capture_handoff.kt:9-20`）在旧 `CaptureBitmapHandoffTest` 删除后已无直接单测，只经真机链路覆盖。`run_regression.py` 同时移除了旧 `vision_only` 场景与 `--mode vision_only`（端侧 runtime 无纯视觉开关，属合理收敛），但这是一次未在 diff 说明的 CLI 破坏性变更，建议在 progress 处置表记录。`resolve_api_client` 建立的 `adb forward` 未在退出时移除（重复执行会复用同一转发，未观察到失败）。
    - DRY 提示：`TEST_APP = "com.aiou.testapp"` 在 `tests/e2e/adb_common.py:25` 与 `tests/e2e/flow_benchmark.py:11` 各存一份，目前取值一致，未造成行为分叉。
- 总体判断：端侧去推流与双轨编排删除干净、硬急停四条入口与开放 API 保留、`run_regression.py` 确已改走带 Bearer 鉴权与 `DEV_TEST` 校验的端侧开放 API，但 AC-0004 文档收口存在越界删除与残留虚假描述，需修后重审。
- 系统性 follow-up：无（`t0129` 等既有 task 与本轮缺口不重叠）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`grep -rn "MAC_SHARE\|startSharing\|encodeBitmapForMacShare\|ReceiverPairing\|open_debug_share"` 在 `src/ tests/` 仅命中新回归测试的否定断言（`MacScreenSharingRemovalTest.kt:21-28,61-62`），生产代码零残留；`StandbyMode` 仅 `NONE|STANDALONE`；通知栏 `HardStopReceiver`（`sharing_notification.kt:105-110`）、主页 `btnMainHardStop`（`activity_main.xml:284`、`MainActivity.kt:209-212`）、胶囊与设置页「硬急停与紧急释放」分组行（`AgentSettingsActivity.kt:984-993,683-686`）、开放 API `POST /v1/tasks/stop → hardStop`（`open_api_controller.kt:104,292-305`）均在位。
- AC-0002：TICK-VALID，re_verified。`scripts/screen_receiver.py`、`agent_runtime*.py`、`chinese_input.py`、`tests/e2e/e2e_agent.py`、`tests/e2e/mock_hid_bridge.py` 及对应单测已删除；生产与测试代码零引用（残留提及仅历史 task 文档、`docs/findings/d0009` 的退役说明与 `test_docs_consistency.py` 的否定断言）；实跑 `pytest tests/unit -q`（403 passed）、`:app:testDebugUnitTest`（404 tests、0 failures，含新 `MacScreenSharingRemovalTest` 7 例）、`pytest .repo_template/tests -q -m contract`（408 passed, 1 skipped）、doctor_cmd 六条前置检查全部通过、`python3 -m py_compile scripts/*.py tests/e2e/*.py` 通过。
- AC-0003：TICK-VALID，re_verified。`tests/e2e/run_regression.py:218-296` 读原设置后强制 `DEV_TEST` 并回读校验、经 `POST /v1/tasks` 提交、轮询 `GET /v1/tasks/{id}`、超时 `POST /v1/tasks/stop` 急停、`finally` 恢复 `scope_mode/execution_limit_mode/max_steps`；`harness_api.py:107-180` 全请求带 `Authorization: Bearer`，`/v1/observation` 采集窗口、`/v1/runtime-logs/{id}` 解析五项指标；`--seed`、`deps` AND / `next` OR 验证图与缺失节点诊断由 `flow_benchmark.py` 保留；对应离线用例（`tests/unit/test_e2e_regression.py` 12 例、`test_harness_api.py` 4 例、`test_flow_benchmark.py`）在 403 passed 中覆盖。
- AC-0004：TICK-VOID，re_verified。四份文档确已移除配对/旧编排主叙述，但 `README.md` 整节删除 NFC/USB/胶囊等无关说明、`docs/blueprint/testing.md:19` 仍称覆盖已删除的「Mac 长边编码」，打勾不成立（见 `t0128_code_f0001`）。

coverage = 4 / 4

verdict: FAIL

## Round 2 (2026-12-09T13:52:14+08:00)

reviewed_scope: f659ba6ff750c1c9

### t0128_code_f0005 - AC-0004 仍残留已删除的加密快照「调试配对」字段描述

- 严重度：important
- 锚点：AC-0004「`docs/blueprint/architecture.md`…已同步移除电脑画面共享配对…准确反映端侧全自承载架构」；同时违反「文档与实现不一致」
- 位置：`docs/blueprint/architecture.md:50`
- 问题：该行仍称「`LocalAgentStore` 将端侧设置、密钥、任务历史、偏好记忆和**调试配对**保存为单个带版本的 AES-GCM 快照」。本 diff 已从 `AgentState`/`LocalAgentStore` 彻底删除 `pairing` 字段与 `ReceiverPairing` 导入（`agent_state.kt` 现无 `pairing`，anchor 版第 10/65/130 行有；`local_agent_store.kt` 删 `loadPairing`/`savePairing`/`receiverPrefs`），README「端侧备份与恢复」也同步去掉了「Mac 调试配对」。该句是对已退役电脑画面配对持久化能力的残留描述，与实现和 README 直接矛盾，AC-0004 的「已同步移除」不成立。`domain.md` 对应条目已改，说明这是漏改而非有意保留。
- 建议：删去该句中的「和调试配对」（或改为「端侧设置、密钥、任务历史与偏好记忆」），与 `domain.md:41` 的边界描述保持一致，然后重新评估 AC-0004 打勾。

## 结论

- 前轮 finding 复核：
    - `t0128_code_f0001`：修不彻底。README 已恢复「配件拉起与自动待命」整节，与 anchor 逐字一致（仅标题由「确认共享」改为「自动待命」），NFC/USB/待命/胶囊/纯 HID 待验证五项齐全；`docs/blueprint/testing.md:19` 已删除「Mac 长边编码」并补入开放 API 回归覆盖说明；`docs/blueprint/architecture.md:59` 的「；。」已修正（全文件 grep「；。」零命中）。但 AC-0004 同批收口遗漏 `architecture.md:50` 的「调试配对」残留，另立 `t0128_code_f0005`。
    - `t0128_code_f0002`：已消除。typo 已在 `architecture.md:59` 改为「零偏移映射。`AgentAction.Wait` 经…」。提醒：`progress.md` 处置表沿用编号把 f0002 指向通知死分支，与首轮报告编号错位（见下方提示），建议实施方按首轮报告 ID 对齐，避免追溯歧义。
    - `t0128_code_f0003`：仍存在（minor，未修）。`sharing_notification.kt` 中 `standalone=false` 的共享文案分支仍不可达、`SharingNotification.show()` 仍零调用；已按 `progress.md` 遗留转 `t0137`，不阻断本轮。
    - `t0128_code_f0004`：仍存在（minor，未修）。`share_test_cert.pem` 孤儿 fixture、`adb_common.py:15-17` 无用 scripts 路径注入、`DeviceAdb.installed_version/is_unlocked` 与 `OpenApiClient.stop_task` 零调用均在位；已转 `t0137`。`t0137` 为合规 `draft` 草稿（仅 `# Task spec` + `## 背景`，符合 `usage.md` 草稿形态），可作为遗留落点。
- 本轮新发现：1 条（important 1）。
- 未进表的提示：
    - 本轮生产代码与 Round 1 一致（`find src/app/src/main tests/e2e scripts -newermt "2026-12-09 13:33"` 仅命中测试文件与文档），代码层面无新增缺陷；新增改动集中在文档与 `t0137` 草稿。
    - 门禁复跑（本轮）：`python3 -m py_compile scripts/*.py tests/e2e/*.py` 通过；`pytest tests/unit -q` 404 passed；`pytest .repo_template/tests -q -m contract` 408 passed, 1 skipped；`gradlew :app:testDebugUnitTest :testapp:testDebugUnitTest :testapp:processReleaseMainManifest assembleDebug lintDebug` BUILD SUCCESSFUL（test_cmd 内联 `JAVA_HOME`/`ANDROID_HOME`）。`doctor_cmd` 的 Python 版本与 `md_kx`/`g++`/`c++` 检查通过；当前 shell 未导出 `JAVA_HOME`/`ANDROID_HOME`，JDK/SDK 可用性经上条 gradle 步骤实证，不据此出 finding。
    - `t0137` 草稿「来源」写作 `t0128_code_f0002`~`f0004`，但其内容只承载首轮 f0003（通知死分支）与 f0004（死代码/孤儿 fixture）；首轮 f0002（architecture typo）已在本 task 修好。属 ID 错位，非行为缺陷，建议顺手校准引用。
    - 文件过大/圈复杂度：本轮无新增或净增实现文件，沿用 Round 1 结论（`AgentSettingsActivity.kt` 1737 行、`MainActivity.kt` 910 行均净减，不构成 finding）。
    - 范围外：`t0128/review_code.md` 与 `review_test.md` 仍为未跟踪评审产物，不影响交付范围完整性；其余交付文件均已入库或 `-N` 可见。
- 总体判断：Round 1 的 README/测试文档/typo 三项已按预期修复，硬急停、去推流、双轨退役与开放 API 回归的实现与门禁均复验通过；但 AC-0004 仍有一处「调试配对」虚假描述残留，打勾不成立，需修后重审。
- 系统性 follow-up：`t0128_code_f0005` 属本 task AC-0004 收口缺口，建议在本 task 就地修复，不另立 task；R1 两条 minor 已挂 `t0137`，无需重复登记。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`grep -rn "startSharing\|encodeBitmapForMacShare\|ReceiverPairing\|open_debug_share\|aiou_pairing\|FrameSender\|FrameThrottlePolicy" src/app/src/main` 零命中；通知栏「急停释放」`sharing_notification.kt:40,61-62,105`、主页 `MainActivity.kt:209-210`、设置页 `AgentSettingsActivity.kt:657,684`、开放 API `POST /v1/tasks/stop → stopAll`（`open_api_controller.kt:104,292-305`）均在位，生产代码本轮未改。
- AC-0002：TICK-VALID，re_verified。`screen_receiver.py`、`agent_runtime*.py`、`chinese_input.py`、`e2e_agent.py`、`mock_hid_bridge.py` 及对应单测已删除且生产/测试代码零引用；本轮实跑 `py_compile`、`pytest tests/unit -q`（404 passed）、contract（408 passed, 1 skipped）与 gradle `:app`/`:testapp` 单测、assemble、lint 全绿。
- AC-0003：TICK-VALID，re_verified。`run_regression.py:220-228` 强制写入并回读 `DEV_TEST`，`:425-438` 提供 `--mode/--seed/--graph-file/--api-url/--api-token/--output`，`:278-283` `finally` 调 `/v1/tasks/stop` 并恢复设置；`harness_api.py:173-180` 经 `/v1/tasks/stop`、`/v1/tasks/{id}/stop` 下发，请求带 Bearer；`run_regression.py:35-50` 退出码 0/1/3 与 `testing.md` 描述一致；对应离线用例包含在 404 passed 中。
- AC-0004：TICK-VOID，re_verified。README 配件节已恢复、`testing.md` 已去虚假「Mac 长边编码」、`architecture.md:59` typo 已修，但 `architecture.md:50` 仍称加密快照包含已删除的「调试配对」，与 `agent_state.kt`/`local_agent_store.kt` 实现及 README 备份说明矛盾，打勾不成立（见 `t0128_code_f0005`）。

coverage = 4 / 4

verdict: FAIL

## Round 3 (2026-12-09T14:06:12+08:00)

reviewed_scope: 19899a6b60e93e25

### t0128_code_f0006 - 退役旧 Python 编排后 `test_testapp.py` 残留无消费者的 `scripts/` 路径注入

- 严重度：minor
- 锚点：AC-0002「旧 Mac Python 编排模块…已彻底移除」的清理彻底性；行为无影响
- 位置：`tests/e2e/test_testapp.py:9-13`
- 问题：该文件把仓库 `scripts/` 目录插入 `sys.path`，唯一目的是支撑旧的 `from agent_runtime_common import TEST_APP` 与 `from e2e_agent import Adb`。本 task 已把导入改为 `from adb_common import TEST_APP`、`from device_adb import DeviceAdb as Adb`（`:14-15`），`test_testapp` 不再从 `scripts/` 导入任何模块（`hid_client` 等均未被引用），该注入与 `adb_common.py:15-17` 的同类残留一样成为死代码；`adb_common.py` 已在 `t0128_code_f0004` 登记，本文件遗漏。
- 建议：删除 `SCRIPTS_DIR` 定义与注入，只保留 `SCRIPT_DIR`；可并入 `t0137` 的死代码清理一起处理。

## 结论

- 前轮 finding 复核（Round 3）：
    - `t0128_code_f0005`：已消除。`docs/blueprint/architecture.md:50` 现为「`LocalAgentStore` 将端侧设置、密钥、任务历史与偏好记忆保存为单个带版本的 AES-GCM 快照」，`grep -n "调试配对" docs/blueprint/architecture.md` 零命中；与 `agent_state.kt`（已无 `pairing` 字段）、`local_agent_store.kt`（已无 `loadPairing`/`savePairing`）、`README.md:25` 的备份说明及 `domain.md` 边界描述一致。
    - `t0128_code_f0001`（Round 1，important）：仍处已消除状态，无回退。`README.md:57-63` 配件节（NFC/USB/自动待命/胶囊/纯 HID 待验证）在位，`docs/blueprint/testing.md:19` 无「Mac 长边编码」，`architecture.md:59` typo 未回退。
    - `t0128_code_f0002`（Round 1，minor）：仍处已消除状态。`architecture.md:59` 为「…归一化坐标零偏移映射。`AgentAction.Wait` 经…」。
    - `t0128_code_f0003`（minor）：仍存在。`sharing_notification.kt:26-32` 的 `standalone=false` 共享文案分支不可达（唯一调用点 `AiOuAccessibilityService.kt:287` 恒传 `true`），`sharing_notification.kt:46-48` 的 `show()` 仍零调用；已按处置表挂 `t0137`，不阻断。
    - `t0128_code_f0004`（minor）：仍存在。`src/app/src/test/resources/share_test_cert.pem` 孤儿 fixture、`tests/e2e/device_adb.py:66-69,99-102` 零调用方法、`tests/e2e/harness_api.py:178-179` `stop_task` 零调用均在位；已挂 `t0137`。
    - 修复过程新问题：本轮自 Round 2 后只有 `docs/blueprint/architecture.md` 与 `progress.md`、评审文件变更（`find src tests scripts docs/blueprint -newermt "2026-12-09 13:52"` 仅命中 `architecture.md`），f0005 仅删去一句文档中的「和调试配对」，未引入新问题。
- 本轮新发现：1 条（minor 1）。
- 未进表的提示：
    - 文件过大：沿用前轮结论，本轮无净增（`AgentSettingsActivity.kt` 1737 行、`MainActivity.kt` 910 行均为净减）；`tests/e2e/run_regression.py` 477 行低于测试源码阈值 600，未构成 finding。
    - 圈复杂度：`build_api_runner.run` 约 9、`run_scenarios` 约 10，均 < 15，本轮无改动。
    - 门禁复跑（本轮独立执行）：`python3 -m py_compile scripts/*.py tests/e2e/*.py` 通过；`pytest tests/unit -q` 404 passed；`pytest .repo_template/tests -q -m contract` 408 passed, 1 skipped；Gradle `:app:testDebugUnitTest :testapp:testDebugUnitTest :testapp:processReleaseMainManifest assembleDebug lintDebug` BUILD SUCCESSFUL。doctor 前置 Python 3.15.2、`md_kx`、`g++`、`c++` 就绪；本 shell 未导出 `JAVA_HOME`/`ANDROID_HOME`，JDK/SDK 可用性由上述 Gradle 步骤实证，不据此出 finding。
    - 范围外/流程：`docs/handoff.md:14` 仍把 `t0128` 写作「在 `main`」，与同文件 `:7`「worktree `../omni_bot_t0128`…尚未提交与评审」及主仓 `task.py list`（`t0128` active、worktree）不一致，属交接措辞残留，未按 finding 计。`progress.md` Round 1 处置表与首轮报告编号存在偏移（首轮 f0002 为 architecture typo、f0003 为通知死分支、f0004 为死代码），`t0137/task.md:7` 沿用同一偏移，建议按报告编号校准以便追溯。
    - DRY：`TEST_APP = "com.aiou.testapp"` 在 `tests/e2e/adb_common.py:19` 与 `tests/e2e/flow_benchmark.py:11` 各存一份，取值一致，未造成行为分叉。
- 总体判断：f0005 已按要求修好，AC-0004 文档收口成立；四条 AC 打勾均独立复验通过，仅剩两条已挂 `t0137` 的旧 minor 与一条新 minor，无阻断项。
- 系统性 follow-up：无新增 task；`t0128_code_f0003`、`t0128_code_f0004`、`t0128_code_f0006` 统一由既有 `t0137`（draft）收口。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`grep -rn "startSharing|encodeBitmapForMacShare|ReceiverPairing|open_debug_share|aiou_pairing|FrameSender|FrameThrottlePolicy|MAC_SHARE|loadPairing|savePairing" src/app/src/main tests/e2e scripts` 零命中；硬急停五入口在位：`sharing_notification.kt:105-110`（HardStopReceiver→triggerStopOnly+releaseHidOnly）、`MainActivity.kt:209`（btnMainHardStop）、`AgentSettingsActivity.kt:988`（运行守护「硬急停与紧急释放」）与 `:684`（hardStop）、`edge_capsule_overlay.kt:488`（onHardStop）、`open_api_controller.kt:104,292-305`（POST /v1/tasks/stop→stopAll）；`hard_stop.kt:89-93` 先取消在途请求再释放外设。
- AC-0002：TICK-VALID，re_verified。`scripts/screen_receiver.py`、`agent_runtime*.py`、`chinese_input.py`、`tests/e2e/e2e_agent.py`、`tests/e2e/mock_hid_bridge.py` 及对应单测已删除，生产与测试代码零引用（`scripts/hid_client.py:16` 自持 `load_properties`）；本轮实跑 py_compile、`pytest tests/unit -q`（404 passed）、contract（408 passed, 1 skipped）与 Gradle 单测/构建/lint 全绿。
- AC-0003：TICK-VALID，re_verified。`run_regression.py:218-231` 读原设置后强制写入并回读 `DEV_TEST`、`:248-270` `POST /v1/tasks` 提交 + 轮询 `GET /v1/tasks/{id}` + 超时 `/v1/tasks/stop` 急停、`:285-296` `finally` 恢复 `scope_mode/execution_limit_mode/max_steps`；`harness_api.py:117-119` 全请求带 Bearer、`:173` stop；`:392-397` Token 经 `--api-token`/`OMNI_BOT_API_TOKEN`，缺失时在连接设备前报错；`flow_kpis.py:141-149` 输出五项指标；`--seed`、`deps` AND / `next` OR 验证图与缺失节点诊断由 `flow_benchmark.py:170-214,250-310` 保留；`test_testapp.py:14-15` 改用 `DeviceAdb as Adb`，其调用的 shell/shell_text/tap_pixel/swipe_pixel/input_text/back/start_test_app/require_device/ensure_accessibility 均由 `adb_common.py`/`device_adb.py` 提供；对应离线用例包含在 404 passed 中。
- AC-0004：TICK-VALID，re_verified。`grep -n "调试配对" docs/blueprint/architecture.md` 零命中，`:50` 已改为「端侧设置、密钥、任务历史与偏好记忆」；四份文档 `grep -n "画面共享|推流|screen_receiver|agent_runtime|e2e_agent|mock_hid|chinese_input|aiou_pairing|配对文件|电脑画面"` 仅剩 `testing.md:86` 的否定句「无需任何电脑侧接收端或配对文件」；`README.md:47-55` 改用开放 API + `adb forward`、`:57-63` 配件节完整、`:92` 说明回归日志由端侧留存；`testing.md:19,51-60` 与 `run_regression.py` 实际行为（退出码 0/1/3、seed 参数校验、DEV_TEST 回读、恢复原设置）一致；`domain.md` 角色、执行器、动作与中文输入条目已去 Mac 编排。

coverage = 4 / 4

verdict: PASS
