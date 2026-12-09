# Task review t0126（reviewer_focus: 测试）

- task：`t0126_bundled_firmware_one_click_ble_ota`
- spec：`docs/tasks/t0126_bundled_firmware_one_click_ble_ota/task.md`
- diff_anchor：`aea05bf94f308f07888aa446d8a1315107a7f8d1`
- target：`git diff aea05bf94f308f07888aa446d8a1315107a7f8d1`
- round：1
- reviewed_at：2026-12-09T19:40:12+08:00

reviewed_scope: 9b26ef7f121a0b46

## Findings

### t0126_test_f0001 - `--check` 阶段令牌门禁无集成断言，三态只在 helper/同步层锁定

- 严重度：minor
- 锚点：AC-0001（打包门禁阻断）
- 位置：`scripts/sync_firmware_asset.py:180`；`tests/unit/test_sync_firmware_asset.py:11-37`
- 问题：`check_asset` 在第 180 行调用 `read_hid_token()` + `ensure_token_baked()`，是 Gradle `verifyBundledFirmware`（`src/app/build.gradle.kts:106-124`）实际执行的 `--check` 路径。现有四项回归只分别测 `read_hid_token` 缺失/空（11-20 行直调用 helper）、`ensure_token_baked` 未内嵌（23-27 行直调用）、`sync_asset` 拒绝无令牌镜像（30-37 行），无一调用 `check_asset`：若第 180 行回归被删，全部测试仍绿，无令牌镜像可绕过打包门禁。生产代码当前正确（180 行存在），缺口仅在防回归锁定，与空令牌真机事故复盘目标直接相关。
- 建议：在 `tests/unit/test_firmware_asset_sync.py` 补 `check_asset` 三态断言——未内嵌令牌镜像、缺失 `secrets.h`、空令牌各一例，复用既有 `install_test_secrets` 夹具反向构造。

### t0126_test_f0002 - 内置一键路径的任务互斥与中途取消无直接断言，靠手动路径共享核心组合覆盖

- 严重度：minor
- 锚点：AC-0003（升级与操控任务互斥、中途可取消）
- 位置：`src/app/src/test/java/com/aiou/agent/ui/OtaSettingsUiTest.kt:208`（互斥）、`:269`（取消）、`:488`（内置成功）
- 问题：互斥用例走 `selectOtaFirmware` + `startOtaUpgrade` 手动路径，取消用例点 `btnStartOta` 手动路径；内置入口 `startBundledOtaUpgrade`（`standalone_agent_host.kt:827`）与手动入口汇合到同一 `launchOtaUpgrade`（`:881`，互斥拒绝在 `:891`），故核心逻辑被真实覆盖，但内置按钮在任务占用时被拒、内置升级中点中止按钮这两条 AC 行为本身无断言钉住。内置成功用例（`:548` 点击 `btnOneClickOta`）只验完成态。
- 建议：复用现有 latch 夹具补两例——任务运行中点内置升级断言拒绝文案且未发送 `ota_begin`；内置传输中点中止断言 `ota_abort` 已发送、UI 显示已取消。

### t0126_test_f0003 - App 运行时内置资产缺失分支无测试，AC-0003「缺失」只在构建层覆盖

- 严重度：minor
- 锚点：AC-0003（内置资产缺失或损坏时给出可诊断错误且不发送 `ota_begin`）
- 位置：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:834-849`；`src/app/src/test/java/com/aiou/agent/ui/OtaSettingsUiTest.kt:568-607`
- 问题：损坏分支覆盖充分——UI 用例以全零 SHA 清单断言 transport 未创建且无 `ota_begin`（`:604-605`），loader 单测覆盖 SHA/体积/内嵌版本/芯片四类错配（`BundledFirmwareTest.kt:97-116`）。但运行时资产缺失（`loadManifest`/`openImage` 抛错）走 `startBundledOtaUpgrade` 的 `getOrElse` 分支（`:834-849`，置 FAILED + 可诊断文案）无任何用例：无抛错替身源断言。构建层缺失由 Python `check_asset` 锁定（`test_firmware_asset_sync.py:109-110`），App 运行层缺失行为靠代码阅读成立。
- 建议：补一例替身源在 `loadManifest` 抛异常，点击内置升级后断言错误文案含「内置固件」且 transport 未创建。

## 结论

- 前轮 finding 复核：无（Round 1）
- 改测方向复核：无迁就实现的改测。tracked 测试 diff 无删除行，`OtaSettingsUiTest.kt` 为纯新增。`tests/unit/test_firmware_asset_sync.py:38-47` 假镜像适配（偏移 320 注入测试令牌 + `install_test_secrets` 注入 `secrets.h`）是配合新增令牌门禁的夹具适配，非弱化断言：版本/芯片/字节数/SHA-256 精确断言（60-70 行）、篡改检测（112-117 行）、清单与镜像头不一致拒绝（127-139 行）完整保留；无令牌拒绝另由 `test_sync_firmware_asset.py:30-37` 以精确错误信息 `未包含 HID_TOKEN` 锁定（门禁若被移除，下一步芯片校验错误信息不同，该断言必红）。危险模式扫描无命中：无 `.skip`/`.only`、恒真断言、注释断言、删 expect；轮询等待后均为强制 `assertTrue`（`OtaSettingsUiTest.kt:550-556`），非条件跳过；mock 仅在 `HidTransport`/`OtaTransport`/`BundledFirmwareSource` 系统边界，生产 loader、comparator、host 状态机与真实 UI 渲染均被执行。Reviewer 实跑：`pytest tests/unit/test_firmware_asset_sync.py tests/unit/test_sync_firmware_asset.py -q` → 9 passed；Gradle `:app:testDebugUnitTest`（BundledFirmwareTest + OtaSettingsUiTest + BleOtaTest）→ BUILD SUCCESSFUL；`scripts/sync_firmware_asset.py --check` 对真实资产退出码 0。
- 本轮新发现：3 条，均为 minor（见上表），不阻断
- 未进表的提示：设置页主页/运行守护的「固件可升级」提示（`MainActivity.kt:622`、`AgentSettingsActivity.kt` 守护行）无 UI 断言，靠 `BundledFirmwareComparator` 单测覆盖比较逻辑本身；`BundledFirmwareTest.kt:108` bad-chip 案例因 loader 先 validate 后验 SHA 而可判别，但未断言错误消息类型，芯片校验另由 Python 侧与既有 `BleOtaTest` 锁定；AC-0004 无截图/串口日志留档，仅 `progress.md:57` 文字记录，靠备份 meta/sha 一致性佐证恢复过程。未跟踪交付文件（同步脚本、内置固件生产/测试代码等）已直接读取并纳入复跑范围。
- 总体判断：四条 AC 打勾全部成立，核心行为（资产打包门禁、版本比对、一键免选文件升级、发前拦截）有真实生产逻辑测试支撑，仅三处覆盖加固缺口为 minor。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。Python 两文件 9 passed 复跑通过，`--check` 对真实资产退出码 0，缺失/篡改/清单不符由 test_firmware_asset_sync.py:101-139 锁定，Gradle 打包挂载见 build.gradle.kts:123-125
- AC-0002：TICK-VALID，re_verified。BundledFirmwareTest:118-138 覆盖低/等/高/未知四态比较，OtaSettingsUiTest:458-486 断言设置页横幅、按钮文案与手动入口保留，BleOtaTest 一并复跑通过
- AC-0003：TICK-VALID，re_verified。OtaSettingsUiTest:488-566 断言免选文件直读内置流、`ota_begin size sha 4096` 精确命令与成功完成，:568-607 断言损坏资产 transport 未创建且无 ota_begin，互斥/取消由 :208/:269 共享 launchOtaUpgrade 路径覆盖，BundledFirmwareTest:97-116 覆盖四类错配拒绝
- AC-0004：TICK-VALID，trust_prior。[deploy] 项，依赖 progress.md:57 真机记录（低版本提示、一键 OTA 切 app1 valid、配对与唤醒词保留），备份文件 local/esp32_backup_t0126_recovery.bin 的 SHA-256 与 meta.json 一致且 nvs_compatible=true，APK lastUpdateTime 与修正资产构建时间吻合；BLE 真实传输本身无法离线复验

coverage = 3/4

verdict: PASS
