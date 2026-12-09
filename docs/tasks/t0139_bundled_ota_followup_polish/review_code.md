# Task review t0139（reviewer_focus: 代码）

- task：`t0139_bundled_ota_followup_polish`
- spec：`docs/tasks/t0139_bundled_ota_followup_polish/task.md`
- diff_anchor：`cbd4164ea81d5974fe8e63d5b345d5f73676aa34`
- target：`git diff cbd4164ea81d5974fe8e63d5b345d5f73676aa34`
- round：1
- reviewed_at：2026-12-09T22:06:00+08:00

reviewed_scope: aa190c9917d07fb0

## Findings

### t0139_code_f0001 - 加载中取消后 otaCancelled 未复位，下一次内置升级被误判取消

- 严重度：important
- 锚点：AC-0007（取消分支实现不完整）；行为缺陷：加载中点中止后再次一键升级，升级恒定被取消且不建传输
- 位置：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:838-862`、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:774-777`、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:859-864`
- 问题：`abortOtaUpgrade`（:774-777）与 `hardStop`（:713-715）将 `otaCancelled` 置 true。内置异步加载在 :859 检查该标志并走取消分支（:860-862 只释放 `otaRunning` 并发布 `Cancelled`），但该分支与 `applyOtaOutcome` 的取消分支（:1066-1074）都不复位 `otaCancelled`；复位点在 `launchReservedOtaUpgrade`（:943），取消路径恰好到不了。失败场景：慢源加载中中止（本轮新增测试的同一时序）→ 状态 `CANCELLED` 后标志仍为 true → 再次点一键内置升级：预留成功、加载成功，但在 :859 读到残留 true 被再次判取消，传输永不创建，内置升级在进程内永久失效，直到走一次手动升级（其路径经 :943 复位）或重启进程；未发生任何中止、仅先按过急停时首次一键升级同样被误取消。加载失败分支（:841-856）在中止后失败时同样残留 true，后续成功加载仍会被误判。附带同源时序问题：失败/取消分支先释放 `otaRunning`（:842/:860）再发布结果（:846/:861），与 `runOtaUpgradeBlocking` 先发布后由 finally 释放（:1008-1020）的次序相反，窗口内新预留的升级可能被旧结果覆盖回 `FAILED`/`CANCELLED` 界面态。
- 建议：最小修复方向：`startBundledOtaUpgrade` 预留成功后同步复位 `otaCancelled`（在发起异步加载前），加载失败/取消退出时发布结果后再在同一清理点复位标志并释放名额（对齐 :1016-1020 的次序）；补一条「加载中中止后再次内置升级可正常进入传输」回归断言。

## 结论

- 本轮新发现：1 条（important，无 critical / minor 进表项）；其余六轴（安全、契约·Breaking、性能与资源、架构与可维护性、健壮性与可观测、文档与规格一致性）已扫，无其他可观测缺陷：令牌门禁错误仅含长度不回显令牌、内置加载仍在建传输前完成清单/头/SHA-256/内嵌版本全量核验、diff 仅含本 task 范围文件（实现 4 文件 + 测试 3 文件 + task 文档与蓝图测试说明）。
- 未进表的提示：文件过大（`wc -l`）——`standalone_agent_host.kt` 2160 行、`AgentSettingsActivity.kt` 1865 行均超 800 行阈值、`OtaSettingsUiTest.kt` 639 行超测试 600 行阈值且本 task 净增，按降级规则仅提示；圈复杂度手算新增 `startBundledOtaUpgrade` 约 8、`tryReserveOtaUpgrade` 3、`FirmwareVersion.hashCode` 2、`read_hid_token` 5，均未达 10（`renderGroupedSummary` 为既有大函数，本轮仅增一个 when 的 2 个分支）；范围外观察：合法语义版本 `0.5.0-rc.1+build7` 在 Python 提取侧被拒（`sync_firmware_asset.py:33-34` 单后缀口径，已用只读探针确认）、Kotlin 元数据提取侧捕获整串而清单正则（`bundled_firmware.kt:47`）与 Python 同口径拒绝，内置链路双端行为一致，不阻断 AC-0004 的 `+build` 输入，仅作完整性提示。
- 独立重跑：`pytest tests/unit/test_firmware_asset_sync.py tests/unit/test_sync_firmware_asset.py -q` → 12 passed；`./src/gradlew -p src :app:cleanTestDebugUnitTest :app:testDebugUnitTest --tests "*.BundledFirmwareTest" --tests "*.OtaSettingsUiTest" --no-build-cache` → BUILD SUCCESSFUL，`BundledFirmwareTest` 6 项、`OtaSettingsUiTest` 12 项，failures/errors 均为 0（用例真实执行，非缓存）。
- 总体判断：f0001 为未解决 important，取消分支状态清理不完整导致内置升级路径在一次中止后不可达，故 FAIL；AC-0001~AC-0006 打勾成立，AC-0007 因该缺陷打勾作废。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`AgentSettingsActivity.kt:1114-1118` 仅 `UP_TO_DATE` 显示「已最新」，`UNKNOWN` 且已连接非空版本显示「版本未知」、空版本显示「已连接 · 版本未知」；比较器 `bundled_firmware.kt:197-222` 三条 UNKNOWN 路径齐备，重跑 `OtaSettingsUiTest` 12 项通过含未知版本行断言。
- AC-0002：TICK-VALID，re_verified。`sync_firmware_asset.py:69-76` 拒绝占位集合、`YOUR_` 前缀与长度小于 16 的令牌，同步（:146）与 `--check`（:190）共用该校验点，缺失/空/未内嵌拒绝保留；重跑 pytest 12 项通过含 `--check` 三态集成断言与占位/短令牌用例。
- AC-0003：TICK-VALID，re_verified。`bundledFirmwareSourceFactory` 在 `src/` 零引用，`scripts/sync_firmware_asset.py` 的 `sha256_file` 已删除且无调用残留，`refreshBundledFirmware` 统一走 `resolveBundledFirmwareSource`（`standalone_agent_host.kt:780-793`）；重跑 Gradle 两类 18 项通过，升级路径既有行为不变。
- AC-0004：TICK-VALID，re_verified。Kotlin 元数据正则含 `+`（`ble_ota_image.kt:31`）、清单正则保留 `+build`（`bundled_firmware.kt:47`）、`FirmwareVersion` 解析丢弃 build 段（`bundled_firmware.kt:165`），与 Python 模式（`sync_firmware_asset.py:33-34`）对 `0.5.0+build7` 同为保留整串、比较时等价；重跑 `BundledFirmwareTest` 6 项通过含 loader `+build` 用例。
- AC-0005：TICK-VALID，re_verified。加载协程在 `scope = Dispatchers.IO`（`standalone_agent_host.kt:94`）内执行（:838），发起端同步返回前先写入 `PREPARING` 进度态（:829-837），版本行与 OTA 呈现经 `repeatOnLifecycle` 的 Main 侧收集回 UI 线程呈现（`AgentSettingsActivity.kt:728-736`）；重跑 `OtaSettingsUiTest` 含慢源线程断言（加载线程非调用线程）通过。
- AC-0006：TICK-VALID，re_verified。`bundled_firmware.kt:159-162` 将预发布数值段规范化后算哈希，与 :156 基于 `compareTo` 的 equals 一致（`alpha.01`/`alpha.1`、`0.5.0+build7`/`0.5.0` 同值同哈希、集合语义成立）；重跑 `BundledFirmwareTest` 6 项通过含该契约断言。
- AC-0007：TICK-VOID，re_verified。互斥预留（`standalone_agent_host.kt:897-906` 与手动路径同锁）、加载中取消不建传输、缺资产 `FAILED` 不建传输的代码与用例均在且重跑通过，但取消分支未复位 `otaCancelled`（:859-862），下一次内置升级必被误判取消，取消分支实现不完整，打勾作废，见 t0139_code_f0001。

coverage = 7 / 7

verdict: FAIL

## Round 2 (2026-12-09T22:09:21+08:00)

reviewed_scope: 3f5c9c7800d7d9a0

### t0139_code_f0002 - 预留前残留的中止标志使首次内置升级仍被误取消一次

- 严重度：minor
- 锚点：AC-0007；行为缺陷：空闲中止或急停后首次点一键内置升级被旧标志误判取消，第二次点击才可正常升级
- 位置：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:862`、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:822`、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:713-715`
- 问题：本轮修复将中止标志的消费点放在加载成功之后（:862 `getAndSet`），预留时（:822）不复位。`hardStop`（:715）或空闲时点中止按钮（:774-777）把 `otaCancelled` 置 true 后，首次一键升级预留与加载均成功，却在 :862 读到旧 true 被取消（消费后复位，第二次点击正常）。此前的同步路径在启动时经 `launchReservedOtaUpgrade` 无条件复位（现 :946），首次即放行，故为异步化引入的行为差异；影响仅为多一次点击且误取消不误刷写，无数据与安全风险。
- 建议：预留成功后立即复位 `otaCancelled`（在发起异步加载前），加载后检查保持 `getAndSet` 消费加载期间的中止；可补「预置中止标志后首次启动内置升级直接进入传输」断言。

## 结论

- 前轮 finding 复核：`t0139_code_f0001` 已消除（永久毒化主路径）。以当前 diff 为准：加载失败分支（`standalone_agent_host.kt:843`）与加载后取消分支（:862 `getAndSet` 消费）均复位 `otaCancelled`，新增用例断言加载中中止后再次启动内置升级能进入 OTA 传输（`OtaSettingsUiTest.kt:802-813`），独立重跑通过，不采信处置表自称。附带项「先释放名额再发布结果」的次序未改（:844/:863 先于 :848/:864），窗口内至多瞬时 UI 态回退且会被随后发布覆盖，仅列提示（见下）。
- 本轮新发现：1 条 minor（`t0139_code_f0002`），无 critical / important；修复过程七轴复扫未见其他新可观测缺陷。
- 未进表的提示：文件过大（`wc -l`）——`standalone_agent_host.kt` 2171 行、`AgentSettingsActivity.kt` 1867 行超 800 行阈值、`OtaSettingsUiTest.kt` 847 行超测试 600 行阈值且本 task 净增，按规则仅提示；f0001 附带次序残留：失败/取消分支先释放 `otaRunning`（:844/:863）再发布结果（:848/:864），与 `runOtaUpgradeBlocking` 先发布后释放（:1011-1023）不一致，极窄窗口内新预留可能被旧终态瞬时覆盖，随后由启动/进度发布纠正；Round 1 已记的双后缀（`0.5.0-rc.1+build7`）提取口径观察仍在、内置链路双端同口径拒绝，不阻断本轮结论。
- 独立重跑：`pytest tests/unit/test_firmware_asset_sync.py tests/unit/test_sync_firmware_asset.py -q` → 13 passed；`./src/gradlew -p src :app:cleanTestDebugUnitTest :app:testDebugUnitTest --tests "*.BundledFirmwareTest" --tests "*.OtaSettingsUiTest" --no-build-cache` → BUILD SUCCESSFUL，`BundledFirmwareTest` 6 项、`OtaSettingsUiTest` 12 项，failures/errors 均为 0（用例真实执行，非缓存）。
- 总体判断：f0001 已消除，本轮仅 minor 非阻断项 f0002，AC 复验全部成立，可 PASS（f0002 须由实施方在处置表登记已修/遗留/撤回）。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`AgentSettingsActivity.kt:1114-1118` 仅 `UP_TO_DATE` 显示「已最新」，`UNKNOWN` 已连接呈现「版本未知」；重跑 `OtaSettingsUiTest` 12 项通过含未知版本行断言。
- AC-0002：TICK-VALID，re_verified。`sync_firmware_asset.py:69-76` 拒绝占位/短令牌，同步（:146）与 `--check`（:190）共用校验点；重跑 pytest 13 项通过含 `--check` 三态集成断言。
- AC-0003：TICK-VALID，re_verified。工厂接缝与 `sha256_file` 已删净、`refreshBundledFirmware` 统一走 `resolveBundledFirmwareSource`（`standalone_agent_host.kt:780-793`）；重跑 Gradle 两类 18 项通过（预留前残留标志边角见 f0002，不推翻死代码移除本身）。
- AC-0004：TICK-VALID，re_verified。Kotlin 元数据正则含 `+`（`ble_ota_image.kt:31`）、清单保留 `+build`、`FirmwareVersion` 比较丢弃 build 段，与 Python（`sync_firmware_asset.py:33-34`）对 `0.5.0+build7` 同口径；重跑 `BundledFirmwareTest` 6 项通过含 loader `+build` 用例。
- AC-0005：TICK-VALID，re_verified。加载在 IO 作用域协程内执行（`standalone_agent_host.kt:838`，作用域 :94）、预置 `PREPARING` 进度态（:829-837）并经 Main 侧收集回 UI 呈现（`AgentSettingsActivity.kt:728-736`）；重跑含慢源线程断言通过。
- AC-0006：TICK-VALID，re_verified。`bundled_firmware.kt:159-162` 数值预发布段规范化后算哈希，与 :156 `compareTo` 语义的 equals 一致；重跑 `BundledFirmwareTest` 6 项通过含集合语义断言。
- AC-0007：TICK-VALID，re_verified。互斥预留、加载中取消不建传输且标志被消费、缺资产 `FAILED` 不建传输均有代码与用例，重跑通过且新增断言覆盖中止后再次启动进入传输（`OtaSettingsUiTest.kt:802-813`）；预留前残留标志边角见 f0002，不推翻三分支主实现。

coverage = 7 / 7

verdict: PASS

## Round 3 (2026-12-09T22:12:59+08:00)

reviewed_scope: 4384a14a11b827e9

## 结论

- 前轮 finding 复核：`t0139_code_f0002` 已消除。以当前 diff 为准：`startBundledOtaUpgrade` 在预留成功后、异步加载开始前同步复位 `otaCancelled`（`standalone_agent_host.kt:829-830`），空闲期残留中止标志不再污染本次升级，加载期间的中止仍由加载后 `getAndSet` 消费（:864）；新增用例断言空闲中止后再次启动内置升级能进入传输（`OtaSettingsUiTest.kt:817-848`），独立重跑通过，不采信处置表自称。
- 本轮新发现：0 条，无 critical / important / minor 进表项；复扫本轮单行修复未引入新可观测缺陷（预留成功与复位之间被吞没的中止意图需用户在升级进行中再次中止即可达，与既有启动复位语义同源，仅提示）。
- 未进表的提示：文件过大（`wc -l`）——`standalone_agent_host.kt` 2173 行、`AgentSettingsActivity.kt` 1867 行超 800 行阈值、`OtaSettingsUiTest.kt` 881 行超测试 600 行阈值且本 task 净增；f0001 附带次序残留仍在（失败分支先复位并释放名额 `standalone_agent_host.kt:845-846` 再发布结果，极窄窗口至多瞬时 UI 态回退）；双后缀版本提取口径观察同前轮，不阻断结论。
- 独立重跑：`pytest tests/unit/test_firmware_asset_sync.py tests/unit/test_sync_firmware_asset.py -q` → 13 passed；Gradle 定向组合（`cleanTestDebugUnitTest` + `--no-build-cache`）→ `BundledFirmwareTest` 6 项、`OtaSettingsUiTest` 13 项，failures/errors 均为 0。首次组合运行出现一次 `OtaSettingsUiTest` 空结果失败（无断言失败记录），其后单独与组合运行各重跑一次均 BUILD SUCCESSFUL，终以组合运行结果为准，空结果失败仅作稳定性提示。
- 总体判断：f0002 已消除，无未解决 finding，AC 复验全部成立，PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`AgentSettingsActivity.kt:1114-1118` 仅 `UP_TO_DATE` 显示「已最新」，`UNKNOWN` 呈现「版本未知」；重跑 `OtaSettingsUiTest` 13 项通过含未知版本行断言。
- AC-0002：TICK-VALID，re_verified。`sync_firmware_asset.py:69-76` 占位/短令牌拒绝，同步（:146）与 `--check`（:190）共用；重跑 pytest 13 项通过含三态集成断言。
- AC-0003：TICK-VALID，re_verified。工厂接缝与 `sha256_file` 已删净、刷新单路径（`standalone_agent_host.kt:782-795`），本轮仅预留后复位一行为修正；重跑两类 19 项通过。
- AC-0004：TICK-VALID，re_verified。Kotlin 元数据含 `+`（`ble_ota_image.kt:31`）、清单保留 `+build`、`FirmwareVersion` 比较丢弃 build 段，与 Python 同口径；重跑 `BundledFirmwareTest` 6 项通过。
- AC-0005：TICK-VALID，re_verified。IO 协程异步加载（`standalone_agent_host.kt:840`）且预留后先复位中止标志（:829-830），进度经 Main 侧收集回 UI（`AgentSettingsActivity.kt:728-736`）；重跑慢源线程断言通过。
- AC-0006：TICK-VALID，re_verified。`bundled_firmware.kt:159-162` 规范化哈希与 `compareTo` 语义的 equals 一致；重跑 `BundledFirmwareTest` 6 项通过含集合语义断言。
- AC-0007：TICK-VALID，re_verified。互斥、加载中取消、缺资产三分支及中止后重试、空闲中止不污染下次升级均有代码与用例（`OtaSettingsUiTest.kt:765-848`），重跑两类 19 项通过。

coverage = 7 / 7

verdict: PASS
