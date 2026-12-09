# Task review t0126（reviewer_focus: 代码）

- task：`t0126_bundled_firmware_one_click_ble_ota`
- spec：`docs/tasks/t0126_bundled_firmware_one_click_ble_ota/task.md`
- diff_anchor：`aea05bf94f308f07888aa446d8a1315107a7f8d1`
- target：`git diff aea05bf94f308f07888aa446d8a1315107a7f8d1`
- round：1
- reviewed_at：2026-12-09T19:41:24+08:00

reviewed_scope: 9b26ef7f121a0b46

## Findings

### t0126_code_f0001 - 设置页外设分组行在版本未知时误报「已最新」

- 严重度：minor
- 锚点：AC-0002（「已是最新时准确显示已最新状态」）；行为缺陷：内置清单不可用且外设版本非空时，分组行断言已最新，与 OTA 页 banner 显示的不可用状态矛盾
- 位置：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1110-1114`
- 问题：`otaVal` 的「已最新」分支仅判断 `peripheral.connected && peripheral.fwVersion.isNotBlank()`，未要求 `firmwareComparison.availability == UP_TO_DATE`。比较器在清单缺失（`bundled_firmware.kt:192-198`）或任一版本号无法解析（`bundled_firmware.kt:211-217`）时返回 UNKNOWN 且消息刻意不含「已是最新」；分组行却绕过该结果。失败场景：内置清单加载失败（`bundledError` 已置位、OTA 页 banner 显示不可用）且已连接外设 `fwVersion=0.4.0` 时，分组行显示「v0.4.0 · 已最新」，实际无法确认与内置版本关系，用户可能据此跳过升级。OTA 页 banner 与开放 API 状态字段走比较器消息，结论正确，仅此汇总行错误。
- 建议：「已最新」分支增加 `availability == UP_TO_DATE` 条件；UNKNOWN 时显示版本号加「内置版本未知/无法比较」，不作最新断言。

### t0126_code_f0002 - 令牌门禁接受仓库示例占位令牌及任意短令牌

- 严重度：minor
- 锚点：行为缺陷（门禁自述目标为拒绝非真实令牌镜像，`scripts/sync_firmware_asset.py:50-51`）；失败场景：`secrets.h` 原样抄自 `secrets.example.h` 时门禁放行，内置镜像烧入公开占位令牌，后续一键 OTA 后手机真实令牌鉴权失败，需串口恢复
- 位置：`scripts/sync_firmware_asset.py:44-64`
- 问题：`read_hid_token` 仅拒绝缺失文件与空字符串（`:48-58`），无占位值与最小长度校验；`ensure_token_baked` 仅做子串包含（`:62-64`）。独立探针：`secrets.example.h:5` 的 `GENERATE_A_RANDOM_TOKEN` 被 `read_hid_token` 接受且 `ensure_token_baked` 放行；单字符令牌 `"a"` 对任意含该字节的镜像亦放行。缺失、空、未内嵌三类已由同步（`:136`）与 `--check`（`:180`）双路径拒绝，当前本机真实 `secrets.h` 构建的资产 `--check` 通过；缺口仅在占位/弱令牌一类误配置。门禁无绕过路径发现：CLI 的 `--source/--output` 自定义、Gradle 固定脚本调用均仍走同一 `read_hid_token` 校验点。
- 建议：在 `read_hid_token` 单一校验点拒绝已知占位字面量（如 `GENERATE_A_RANDOM_TOKEN` 与 `YOUR_*` 模式）并设定最小令牌长度；同步与 `--check` 自动同享该门禁。

### t0126_code_f0003 - 死代码与冗余接缝：未使用的固件源工厂、重复刷新分支与未调用的哈希函数

- 严重度：minor
- 锚点：代码质量（死代码）；失败场景：双接缝并存使刷新逻辑分叉维护，后续新增源类型易漏改一处分支
- 位置：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:115`、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:781-812`、`scripts/sync_firmware_asset.py:75-80`
- 问题：全仓 grep 显示 `bundledFirmwareSourceFactory` 只有定义（:115）、两处读取（:796、:812）与复位清零（:1359），无任何赋值点，测试全部走 `installTestBundledFirmware`（:814-824）；`refreshBundledFirmware` 的 test 分支（:782-793）与 factory 分支（:795-807）更新逻辑逐字重复，且未复用同一文件已有的 `resolveBundledFirmwareSource`（:810-812）。`sync_firmware_asset.sha256_file`（scripts/sync_firmware_asset.py:75-80）在本模块与全仓均无调用（他脚本的同名函数为独立定义）。
- 建议：删除 `bundledFirmwareSourceFactory` 接缝，刷新统一走 `resolveBundledFirmwareSource`；删除或实际调用 `sha256_file`。

### t0126_code_f0004 - 版本构建元数据「+」在 Python 侧放行、Kotlin 提取侧截断

- 严重度：minor
- 锚点：AC-0003（发送前版本一致性核验）；行为缺陷：未来版本带 `+build` 后打包门禁通过但运行时加载恒定拒绝
- 位置：`scripts/sync_firmware_asset.py:33-34`、`src/app/src/main/java/com/aiou/agent/bridge/bundled_firmware.kt:47`、`src/app/src/main/java/com/aiou/agent/bridge/ble_ota_image.kt:31`、`src/app/src/main/java/com/aiou/agent/bridge/bundled_firmware.kt:115-118`
- 问题：Python 版本正则与 Kotlin 清单解析均允许 `+build` 后缀，但既有 `OtaImageValidator.META_REGEX` 字符类不含 `+`，内嵌版本被截断（如 `0.5.0+build1` 截为 `0.5.0`）；加载器将截断结果与清单全量版本比较恒不相等。失败方向安全（发送前拦截、不发 `ota_begin`），但一键 OTA 对该版本形态整体不可用。当前内置版本 `0.5.0` 无后缀，不受影响。
- 建议：`META_REGEX` 字符类补 `+`，或三处版本模式统一去掉 `+` 支持，二选一并补带构建元数据的版本用例。

### t0126_code_f0005 - 一键升级点击路径在主线程同步读取并哈希内置镜像

- 严重度：minor
- 锚点：AC-0003（一键触发路径）；性能缺陷：每次点击在 UI 线程同步完成约 1.2 MiB 资产读取与 SHA-256 计算
- 位置：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1787-1795`、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:834`、`src/app/src/main/java/com/aiou/agent/bridge/bundled_firmware.kt:100-104`
- 问题：按钮点击直接调用 `startBundledOtaUpgrade`，其在调用线程同步执行 `BundledFirmwareLoader.load`（assets 读取整包 + `OtaImageValidator` 流式读入与哈希）。既有手动选包链路在 IO 分发器读文件（`AgentSettingsActivity.kt:1820-1832`），一键链路未做同样隔离；冷缓存或低端设备上点击将卡顿主线程。开放 API 路径在服务端线程调用，不受此问题影响；校验仍发生在创建传输与 `ota_begin` 之前，正确性不受影响。
- 建议：资产加载移至 IO 分发器执行，保留「校验全过后才进入 OTA 状态机」语义与失败时同步可达的错误回写（加载中状态防重复点击）。

### t0126_code_f0006 - FirmwareVersion 等值与哈希契约不一致

- 严重度：minor
- 锚点：行为缺陷；失败场景：`0.5.0-rc.01` 与 `0.5.0-rc.1` 比较相等但哈希不同，未来入哈希集合时行为不可预期
- 位置：`src/app/src/main/java/com/aiou/agent/bridge/bundled_firmware.kt:143-157`
- 问题：`compareTo` 对预发布数字标识按整数值比较（`01` 与 `1` 相等），`equals` 以 `compareTo==0` 定义；但 `hashCode` 直接使用原始字符串列表，带前导零的数字标识产生不同哈希，违反相等对象哈希必相等契约。当前该类型仅用于 `<`、`==` 比较，无哈希集合使用，故为潜伏缺陷。
- 建议：解析时规范化预发布数字标识（去前导零）或按规范化形式计算哈希。

## 结论

- 本轮新发现：6 条，均为 minor，无 critical / important；核心链路复核结论：资产同步与打包门禁（仅挂 `packageDebug`/`packageRelease`、令牌校验在同步与 `--check` 双路径、清单与镜像头/大小/SHA-256/内嵌版本交叉核验）、一键 OTA（加载校验全部通过后才创建传输并复用 `BleOtaClient`，互斥在 `executionLock` 内检查任务/原子/升级三标志并置位，损坏资产发前拦截且不创建传输）、开放 API（`POST /v1/peripheral/firmware-upgrade` 先忙碌检查返回 409、走同一宿主入口，`GET /v1/peripheral` 同步暴露内置版本与可升级状态）均成立。
- 未进表的提示：文件过大（物理行数，生成资产 `firmware.bin`/`manifest.json` 除外）——`standalone_agent_host.kt` 2129 行、`AgentSettingsActivity.kt` 1864 行、`MainActivity.kt` 977 行、`open_api_controller.kt` 656 行、`OtaSettingsUiTest.kt` 639 行均达阈值且本 task 净增，按规则仅提示不进 finding 表，未见规模直接引发的行为缺陷（f0005 为调用点线程问题单列）；圈复杂度手算 `FirmwareVersion.compareTo` 约 14、`BundledFirmwareManifestParser.parse` 与脚本清单校验函数约 8-10，未见漏分支缺陷（f0006 为哈希契约问题单列）；工作区 4 个未跟踪新交付文件（同步脚本、内置固件加载器及两份测试）已直接读取审查，结论覆盖其内容。
- 总体判断：无未解决 critical / important，核心验收行为真实落地，仅有 6 条 minor，可 PASS（minor 须由实施方在处置表逐条登记已修/遗留/撤回）。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。实跑 `pytest tests/unit/test_sync_firmware_asset.py tests/unit/test_firmware_asset_sync.py -q` 9 项通过且 `python3 scripts/sync_firmware_asset.py --check` 输出 v0.5.0 与清单 SHA-256 一致；`verifyBundledFirmware` 仅挂打包任务、未挂单测任务的接线经 `src/app/build.gradle.kts:106-125` 核实。
- AC-0002：TICK-VALID，re_verified。比较器三态（低于/等于/高于）与 OTA 页 banner、置顶一键按钮、手动选包高级入口保留均经生产代码与 `BundledFirmwareTest`、`OtaSettingsUiTest` 断言核实（分组行 UNKNOWN 边角问题见 f0001，不推翻本条主要实现）。
- AC-0003：TICK-VALID，re_verified。发前双重核验在 `standalone_agent_host.kt:834` 先于升级启动（:851）、传输仅在 `runOtaUpgradeBlocking` 内创建（:943-945），互斥检查含任务与原子标志（:889-897）；损坏资产用例断言传输未创建且无 `ota_begin`，经 `OtaSettingsUiTest` 源码核实。
- AC-0004：TICK-VALID，trust_prior。依赖实施侧真机记录（低版本自动提示、串口保留 NVS 恢复修正镜像后一键 OTA 切 app1 并自检 valid、配对与唤醒词保留）与派审背景事实，reviewer 未上真机独立复跑。

coverage = 3 / 4

verdict: PASS
