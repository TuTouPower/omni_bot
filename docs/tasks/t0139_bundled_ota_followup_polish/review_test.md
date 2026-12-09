# Task review t0139（reviewer_focus: 测试）

- task：`t0139_bundled_ota_followup_polish`
- spec：`docs/tasks/t0139_bundled_ota_followup_polish/task.md`
- diff_anchor：`cbd4164ea81d5974fe8e63d5b345d5f73676aa34`
- target：`git diff cbd4164ea81d5974fe8e63d5b345d5f73676aa34`
- round：1
- reviewed_at：2026-12-09T22:04:01+08:00

reviewed_scope: aa190c9917d07fb0

## Findings

### t0139_test_f0001 - AC-0004 Python 侧 `+build` 保留行为无用例，双端一致未被锁定

- 严重度：important
- 锚点：AC-0004（版本 `+build` 后缀 Python 与 Kotlin 双端同输入同结果，含截断/保留行为）
- 位置：`src/app/src/test/java/com/aiou/agent/bridge/BundledFirmwareTest.kt:89-97`（仅 Kotlin 侧）；`tests/unit/test_firmware_asset_sync.py:111-129`（Python 侧同期新增区域无 `+build` 输入）
- 问题：Kotlin 侧有真实用例——`loader accepts build suffix...` 断言清单与内嵌版本均为 `0.5.0+build7`（保留而非截断），且 `BundledFirmwareTest.kt:69` 既有解析等值断言在列。Python 侧对同一输入 `0.5.0+build7` 的保留行为（`scripts/sync_firmware_asset.py:33` 的 `VERSION_PATTERN` 与 `:110-118` 的 `extract_version`）全仓无任何测试输入：`tests/unit/` 下 grep `+build` 零命中，`test_firmware_asset_sync.py` 只喂 `0.5.0` 与 `latest`。若 Python 侧回归为截断 `+build`（如正则收窄至仅 `-`），清单版本将与 Kotlin 侧内嵌版本不一致而打包/加载互认失败，现有测试仍全绿。AC-0004 明文要求「双端用例断言同一输入同一结果」，当前只有单端证据锁定，`docs/blueprint/testing.md:21`「`+build` 后缀双端一致由 `BundledFirmwareTest` 锁定」亦与事实不符（该类为 Kotlin 单测，不触达 Python）。
- 建议：在 `tests/unit/test_firmware_asset_sync.py` 以同一输入 `0.5.0+build7` 补 Python 侧断言：`extract_version` 返回 `0.5.0+build7` 且 `build_manifest` 清单版本保留该后缀，与 Kotlin 用例期望逐字对齐。

### t0139_test_f0002 - 加载中取消用例未验取消后可再次启动，残留取消标志使二次内置升级必被误取消

- 严重度：important
- 锚点：AC-0007 取消分支；可观察行为缺陷——内置固件加载中点中止后，再次点击一键升级会被误判为已取消且永不进入传输
- 位置：`src/app/src/test/java/com/aiou/agent/ui/OtaSettingsUiTest.kt:764-801`（`abort during bundled load prevents upgrade and releases reservation`）；`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:858-862`
- 问题：该用例断言了首次取消结果（`CANCELLED`、未建传输、`active=false`），但标题声称的「releases reservation」只验到状态位，未在同一用例内再次调用 `startBundledOtaUpgrade` 证明可重新启动；而生产代码在加载完成后的取消分支（`standalone_agent_host.kt:859-862`）只清 `otaRunning` 并置取消态，从不复位 `otaCancelled`——全仓复位点仅 `:943`（`launchReservedOtaUpgrade` 入口，位于取消检查之后）、`:1017`（传输流程 finally，本分支不经过）与 `:1393`（`resetForTest`）。复现路径：慢源加载中调用 `abortOtaUpgrade()` 置取消标志 → 释放后命中 `:859` 分支返回，该标志保持 `true` → 第二次点击内置升级预留成功、加载成功后再次命中 `:859` 直接取消，传输永不创建。用例 `@Before/@After` 的 `resetForTest()`（`OtaSettingsUiTest.kt:78,85`）在用例间清零该标志，恰好掩盖此残留，第二次启动从未被测，故现有绿灯对「取消后可再升级」给出假信心。
- 建议：生产侧在加载后取消分支（及加载失败且已中止时）复位 `otaCancelled`，或在 `startBundledOtaUpgrade` 预留时复位；测试侧在同一用例内补取消后的第二次 `startBundledOtaUpgrade` 断言（进入传输或至少非 `CANCELLED`），禁止依赖用例间夹具复位。

## 结论

- 前轮 finding 复核：无（Round 1）
- 改测方向复核：无迁就实现的改测。唯一既有测试修改在 `one click refuses corrupted bundled asset...`（`OtaSettingsUiTest.kt:608-617`）：删单次 `idle()` 改为 5 秒轮询等待 `SHA-256` 文案，归因 AC-0005 异步化既有预期（`内置固件`/`SHA-256`/未建传输/无 `ota_begin`）逐字保留，轮询后强制断言、超时即红，非条件跳过。Reviewer 实跑：`pytest tests/unit/test_firmware_asset_sync.py tests/unit/test_sync_firmware_asset.py -q` → 12 passed；Gradle `:app:testDebugUnitTest`（`--tests "*.BundledFirmwareTest" --tests "*.OtaSettingsUiTest"`）→ BundledFirmwareTest 6 项 + OtaSettingsUiTest 12 项，failures/errors/skipped 均为 0，BUILD SUCCESSFUL。危险模式扫描无命中：无 `.skip`/`.only`/恒真断言/删 expect/注释断言/静默抑制；替身仅在 `BundledFirmwareSource`/`OtaTransport` 系统边界 seam，loader、host 状态机与真实 UI 渲染均被执行。
- 本轮新发现：2 条，均为 important
- 未进表的提示：反向互斥（外部升级先占名额时内置入口被拒）与 `--check` 短令牌直达 `check_asset` 两项为可选扩展——前者已由双路径共用 `tryReserveOtaUpgrade` 对称覆盖，后者与占位分支共用同一 `read_hid_token` 且已由直调用例锁定，均不阻断
- 总体判断：AC-0004 Python 侧证据缺失、AC-0007 取消后可再启动无断言且掩盖残留取消标志，两条 important 未解决，打勾不成立
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`OtaSettingsUiTest.kt:667-688` 以真实 Activity 分组行断言 UNKNOWN 与空版本均含「版本未知」且不含「已最新」，独立重跑 Gradle 定向 12 项 UI 用例全过
- AC-0002：TICK-VALID，re_verified。`test_firmware_asset_sync.py:85-108` 经 `check_asset` 锁定合法/占位/缺失三态，`test_sync_firmware_asset.py:23-41` 锁定占位与短令牌拒绝、16 字符合法令牌通过，独立重跑 pytest 两文件 12 passed
- AC-0003：TICK-VALID，re_verified。全仓 grep 无 `bundledFirmwareSourceFactory` 残留、`scripts/sync_firmware_asset.py` 无 `sha256_file` 定义（他脚本同名定义不计），`refreshBundledFirmware` 已统一走 `resolveBundledFirmwareSource`（`standalone_agent_host.kt:780-793`），既有 Kotlin/Python 用例重跑全过、升级路径行为不变
- AC-0004：TICK-VOID，re_verified。Kotlin 侧 `BundledFirmwareTest.kt:89-97` 锁定 `0.5.0+build7` 保留，但 Python 侧 `tests/unit/` 无任何 `+build` 输入用例，双端同一输入同一结果未被双端测试锁定（见 t0139_test_f0001）
- AC-0005：TICK-VALID，re_verified。`OtaSettingsUiTest.kt:747-750` 以闩锁慢源断言读镜像线程异于调用方线程，`:553-567` 与 `:603-617` 经真实按钮点击断言进度/成功文案回到 UI 文本，独立重跑全过
- AC-0006：TICK-VALID，re_verified。`BundledFirmwareTest.kt:74-87` 断言 `0.5.0+build7` 与 `0.5.0`、`alpha.01` 与 `alpha.1` 等值且哈希相等、集合语义成立，独立重跑 6 项全过
- AC-0007：TICK-VOID，re_verified。互斥（`OtaSettingsUiTest.kt:752-760`）与资产缺失（`:823-832`）分支成立，但取消用例（`:789-800`）未验取消后再次启动，残留 `otaCancelled` 致二次内置升级误取消（`standalone_agent_host.kt:859-862` 未复位），打勾证据不足（见 t0139_test_f0002）

coverage = 7/7

verdict: FAIL

## Round 2 (2026-12-09T22:08:41+08:00)

reviewed_scope: 3f5c9c7800d7d9a0

### 前轮 finding 复核

- `t0139_test_f0001`：已消除。`tests/unit/test_firmware_asset_sync.py:111-124` 新增 `test_extract_version_and_manifest_preserve_build_suffix`，以与 Kotlin 侧同一输入 `0.5.0+build7` 逐项断言 `extract_version`、`build_manifest`、`sync_asset` 清单版本与 `check_asset` 均为 `0.5.0+build7`（保留而非截断），与 `src/app/src/test/java/com/aiou/agent/bridge/BundledFirmwareTest.kt:89-97` 对齐，双端锁定成立；独立重跑 pytest 两文件 13 passed。
- `t0139_test_f0002`：已消除。生产侧 `standalone_agent_host.kt:843` 在加载失败分支复位 `otaCancelled`、`:862` 以 `getAndSet(false)` 消费加载后取消标志，残留毒化路径关闭；测试侧在同一取消用例内追加二次启动断言（`OtaSettingsUiTest.kt:802-813`）：不经用例夹具复位、同测试内再次 `startBundledOtaUpgrade` 并断言进入 OTA 传输（`transportCreated`），且所用 `installTestBundledFirmware`（`standalone_agent_host.kt:804-810`）不触碰 `otaCancelled`，故该断言对原残留缺陷有真实红灯效力；独立重跑 Gradle 定向 BundledFirmwareTest 6 项 + OtaSettingsUiTest 12 项全过（真实执行非缓存）。

### 本轮结论

- 改测方向复核：无迁就实现的改测。Round 2 测试改动均为纯追加——Python 新增独立用例、取消用例尾部追加二次启动断言块，既有断言逐字保留，无删/弱化/反转；危险模式扫描无命中（无 `.skip`/`.only`/恒真断言/静默抑制，新增轮询均以循环后强制断言收口，超时即红）
- 本轮新发现：无
- 未进表的提示：无
- 总体判断：前轮两条 important 均以真实生产逻辑测试消除，七条 AC 打勾全部成立
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`OtaSettingsUiTest.kt` 分组行用例断言 UNKNOWN 与空版本含「版本未知」且不含「已最新」，独立重跑 Gradle 定向 12 项 UI 用例全过
- AC-0002：TICK-VALID，re_verified。`test_firmware_asset_sync.py` 经 `check_asset` 锁定合法/占位/缺失三态、`test_sync_firmware_asset.py:23-41` 锁定占位与短令牌拒绝及合法令牌通过，独立重跑 pytest 两文件 13 passed
- AC-0003：TICK-VALID，re_verified。grep 确认无 `bundledFirmwareSourceFactory` 残留、`scripts/sync_firmware_asset.py` 无 `sha256_file` 定义，刷新统一走 `resolveBundledFirmwareSource`，既有 Kotlin/Python 用例重跑全过
- AC-0004：TICK-VALID，re_verified。同一输入 `0.5.0+build7` 双端均保留：Python `test_firmware_asset_sync.py:111-124`（extract/build_manifest/sync/check 四处）与 Kotlin `BundledFirmwareTest.kt:89-97`（清单与内嵌版本），独立重跑 pytest 13 passed、Gradle BundledFirmwareTest 6 项全过
- AC-0005：TICK-VALID，re_verified。`OtaSettingsUiTest.kt:750` 断言读镜像线程异于调用方线程，真实按钮点击后进度/成功文案回到 UI 文本，独立重跑全过
- AC-0006：TICK-VALID，re_verified。`BundledFirmwareTest.kt:74-87` 断言 `+build` 后缀与 `alpha.01`/`alpha.1` 等值同哈希且集合语义成立，独立重跑 6 项全过
- AC-0007：TICK-VALID，re_verified。互斥（`OtaSettingsUiTest.kt:718-762`：预留期间手动路径被拒且未建传输、释放后进入传输）、取消后二次启动进入传输（`:802-813`，同用例内不依赖夹具复位）、资产缺失分支（`:817-845`：FAILED 且文案含「内置固件」、未建传输）三分支齐全，独立重跑全过

coverage = 7/7

verdict: PASS

## Round 3 (2026-12-09T22:13:15+08:00)

reviewed_scope: 4384a14a11b827e9

### 新用例判别力复核

- 空闲中止不污染用例（`OtaSettingsUiTest.kt:816-848`）对预留复位（`standalone_agent_host.kt:829-830`）有真实判别力：用例先以必然失败的完整升级收尾并以 `assertEquals(FAILED)`（`:837`）锁定前置已收尾、复位 `transportCreated` 归因（`:838`），再在无升级在途时调用 `abortOtaUpgrade()`（`:839`）留置残留中止标志，随后断言第二次内置启动成功预留（`:841`）且进入 OTA 传输（`:846`，轮询后强制断言、超时即红）。若移除预留复位，残留标志将使加载后检查误判取消、传输永不创建，该断言必红；与 Round 2「加载中中止」用例（`:802-813`，复位后加载中重新置位仍可取消，两用例互补不重叠）共同锁住中止标志的产生/消费两侧。
- 前轮 finding 复核：`t0139_test_f0001`、`t0139_test_f0002` 均已于 Round 2 消除，本轮无回归（两处修复与用例原样保留，定向重跑全过）。

### 本轮结论

- 改测方向复核：无迁就实现的改测。Round 3 改动为纯追加——生产侧预留成功后复位 `otaCancelled` 两行、新用例一个，既有断言无删/弱化/反转；危险模式扫描无命中（无 `.skip`/`.only`/恒真断言/静默抑制，新增轮询均以循环后强制断言收口）
- 本轮新发现：无
- 未进表的提示：首次定向重跑与并行代码轴构建共用同一 worktree 构建目录，测试结果 XML 写入碰撞致任务失败（非用例失败），待并行构建结束后干净重跑通过；空闲中止用例的判别面另有形式上极端调度窗口——IO 线程若恰在 FAILED 置位后、finally 复位前被长时间抢占，空闲 abort 可能被 finally 复位代偿，常规调度下 10ms 轮询粒度远大于 finally 两条语句、判别成立，仅作提示不阻断
- 总体判断：新用例对预留复位具判别力，前轮两条 important 保持消除，七条 AC 打勾全部成立
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`OtaSettingsUiTest.kt` 分组行用例断言 UNKNOWN 与空版本含「版本未知」且不含「已最新」，独立重跑 Gradle 定向 BundledFirmwareTest 6 项 + OtaSettingsUiTest 13 项全过
- AC-0002：TICK-VALID，re_verified。`test_firmware_asset_sync.py` 经 `check_asset` 锁定合法/占位/缺失三态、`test_sync_firmware_asset.py:23-41` 锁定占位与短令牌拒绝及合法令牌通过，独立重跑 pytest 两文件 13 passed
- AC-0003：TICK-VALID，re_verified。grep 确认无 `bundledFirmwareSourceFactory` 残留、`scripts/sync_firmware_asset.py` 无 `sha256_file` 定义，刷新统一走 `resolveBundledFirmwareSource`，既有 Kotlin/Python 用例重跑全过
- AC-0004：TICK-VALID，re_verified。同一输入 `0.5.0+build7` 双端均保留：Python `test_firmware_asset_sync.py:111-124` 与 Kotlin `BundledFirmwareTest.kt:89-97`，独立重跑 pytest 13 passed、Gradle 6 项全过
- AC-0005：TICK-VALID，re_verified。`OtaSettingsUiTest.kt:750` 断言读镜像线程异于调用方线程，真实按钮点击后进度/成功文案回到 UI 文本，独立重跑全过
- AC-0006：TICK-VALID，re_verified。`BundledFirmwareTest.kt:74-87` 断言 `+build` 后缀与 `alpha.01`/`alpha.1` 等值同哈希且集合语义成立，独立重跑 6 项全过
- AC-0007：TICK-VALID，re_verified。互斥（`OtaSettingsUiTest.kt:718-762`）、加载中取消后二次启动进入传输（`:802-813`）、空闲中止不污染下次升级（`:816-848`，对预留复位具判别力）、资产缺失分支（`:850` 后：FAILED 且未建传输）四分支齐全，独立重跑 13 项 UI 用例全过

coverage = 7/7

verdict: PASS
