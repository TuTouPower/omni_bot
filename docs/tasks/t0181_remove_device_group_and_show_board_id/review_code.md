# Task review t0181（reviewer_focus: 代码）

- task：`t0181_remove_device_group_and_show_board_id`
- spec：`docs/tasks/t0181_remove_device_group_and_show_board_id/task.md`
- diff_anchor：`5a0b33c6b5129da88ecf59aac54f93cfa76fc2b3`
- target：`git diff 5a0b33c6b5129da88ecf59aac54f93cfa76fc2b3`
- round：1
- reviewed_at：2026-12-12T07:52:32+08:00

reviewed_scope: 173706d50307f116

## Findings

### t0181_code_f0001 - 用户侧 Skill 与指南仍指示分组入口，与已删除行为冲突

- 严重度：important
- 锚点：AC-0001（用户侧 Skill 中不再出现分组入口）
- 位置：`assets/user_skill/obot/SKILL.md:3`、`assets/user_skill/obot/SKILL.md:257`、`.repo_template/skills/obot-api/SKILL.md:3`、`.repo_template/skills/obot-api/SKILL.md:258`、`docs/guides/open_api.md:5`、`docs/guides/open_api.md:13`
- 问题：两份用户 Skill 的 front-matter 描述仍含「设备改名编组」，群控规范第 1 步仍指示用 `PATCH /v1/device` 给每台机「改名/分组（机号 + 分组标签与 device_id 一并写入缓存核对）」；该请求现按 AC-0002 回 400，照此执行批量编组首步必失败。`docs/guides/open_api.md` 第 5 行称极简面板「设备名/分组可直接编辑」、第 13 行仍要求「按需修改设备名称与分组编号」「远程改名编组」，均为已删除入口。字面 `device_group` 字段已清除，但语义分组入口在生产用户文档中残留。
- 建议：两份 Skill 的描述与群控第 1 步改为仅远程改名并以 `device_id`/`device_name` 核对缓存；指南第 5、13 行删分组编辑与改名编组表述，与同文件已更新的第 45 行口径一致。

### t0181_code_f0002 - 已绑未连时 board_id 在端点、mDNS 与面板之间不一致

- 严重度：important
- 锚点：AC-0005（蓝牙已绑未连形态下各面回读同一硬件 ID）
- 位置：`src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt:136`、`src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt:218`、`src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt:832`、`src/app/src/main/java/com/obot/app/ui/bridge_home_activity.kt:333`、`src/app/src/main/java/com/obot/app/ui/AgentSettingsActivity.kt:495`
- 问题：`GET /v1/peripheral` 与 `GET /v1/device` 的 `board_id` 仅取 `snapshot.boardId`，而已绑板回退（`bondedPeripheralLabel()` 同文件 837-842 行）只供 mDNS `peripheral` 使用。进程冷启未连或手动断开后快照重置（`standalone_agent_host.kt:1591` 新建空快照）时，端点回 `board_id:""` 而 mDNS 回已绑板名或 MAC，同一块板两面文本不同。反之链路掉线走 `disconnectedPeripheralSnapshot` 保留旧 `boardId` 时，极简面板第 333 行直接回「未连接」泛文案、设置页第 495 行以 `connected` 为门禁，均不回读该板号。三种形态并未统一到同一解析源。
- 建议：端点与面板共用同一板号解析：快照无板号但存在已绑板时，以已绑候选的 `AI Fei-*` 名（无名时由其 MAC 派生）填充 `board_id`，面板在已绑未连时一并展示；mDNS、`/v1/peripheral`、`/v1/device` 三面取同一值。

### t0181_code_f0003 - BLE 重连刷新与恢复轮询整表覆盖快照，丢弃广播名回退板号

- 严重度：important
- 锚点：AC-0005（蓝牙已连回读同一硬件 ID，BLE 经 status 或广播名回退）
- 位置：`src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt:3524`、`src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt:3532`、`src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt:594`
- 问题：自动重连鉴权成功后以 `buildConnectedPeripheralSnapshot()` 的整表快照覆盖 pending 态（3532 行），该构建在 status 缺 `board_id`（旧固件或 `statusInfo()` 失败）时于 3680 行写空 `boardId`，且无 `deviceName`/`deviceAddress`；恢复轮询（594 行）直接 `updatePeripheral { buildConnectedPeripheralSnapshot(liveClient) }` 同理。两处均低于安装期回退（3613-3615 行由 `identity.name` 的 `AI Fei-` 前缀填充）与实时状态路径（3730 行缺字段保留 `cur.boardId`）的既有不变量：同会话已知的板号会被一次缺字段的刷新抹掉，端点与面板随即缺板号，而 mDNS 已连分支亦失去首选值。
- 建议：两处回写改为对刷新快照做同会话合并：`boardId` 取刷新值，空时保留当前快照板号或当前 `AI Fei-*` 设备名；`deviceName`/`deviceAddress` 同理保留至会话切换。

### t0181_code_f0004 - 极简面板 BLE 分支只认广播名，忽略快照板号

- 严重度：important
- 锚点：AC-0005（极简面板 BLE 已连回读板子硬件 ID）
- 位置：`src/app/src/main/java/com/obot/app/ui/bridge_home_activity.kt:336`、`src/app/src/main/java/com/obot/app/ui/bridge_home_activity.kt:339`
- 问题：BLE_GATT 分支以 `deviceName.ifBlank { linkSummary }` 取名并拆尾号（337-338 行），从不读 `snapshot.boardId`。设备名为空（`PeripheralIdentity.name` 可空，安装时于 `standalone_agent_host.kt:3613` 落为空串）而 status 已回板号时，面板显示链接摘要文本，板号不见于极简首屏，与设置页、端点、mDNS 回读值不一致；现有 UI 用例仅覆盖设备名非空形态。
- 建议：BLE 分支优先 `boardId`（空时回退设备名），尾号与完整板号均由该值拆分，与 USB 分支（335 行）的取值口径对齐。

### t0181_code_f0005 - 设置页标题按钮与多处注释仍沿用分组表述

- 严重度：minor
- 锚点：AC-0001 / AC-0003（界面只保留名称编辑与保存）
- 位置：`src/app/src/main/res/layout/include_settings_sheets.xml:1103`、`src/app/src/main/res/layout/include_settings_sheets.xml:1139`、`src/app/src/main/java/com/obot/app/api/open_api_controller.kt:282`、`src/app/src/main/java/com/obot/app/api/open_api_runtime.kt:148`、`src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt:770`、`src/app/src/main/java/com/obot/app/api/lan_discovery.kt:29`
- 问题：设置页分区标题仍为「设备名称与分组」、按钮仍为「保存名称与分组」，但其下只剩名称输入与小字 `device_id`，文案承诺的分组无从填写；PATCH 失败回退文案仍称「保存设备名称与分组失败」；运行时契约、广播刷新与 TXT 构造三处注释仍写「改名与编组」。无功能入口残留，属文案与注释陈旧。
- 建议：标题与按钮改为「设备名称」/「保存名称」，清理上述注释与错误回退文案中的分组表述。

### t0181_code_f0006 - 固件 status 重读 MAC 派生板号，与广播名双源可分叉

- 严重度：minor
- 锚点：AC-0004（status 板号与蓝牙广播名一致）
- 位置：`src/firmware/hid_bridge/hid_bridge.ino:315`、`src/firmware/hid_bridge/hid_bridge.ino:318`、`src/firmware/hid_bridge/ble_hid.h:38`
- 问题：广播名在 `BleHid::begin()` 内由一次 `esp_read_mac` 结果派生（`ble_hid.h:38-39`），`statusJson()` 改为每次调用重读 MAC 再派生（`hid_bridge.ino:316-318`），两个来源。正常时确定性一致，但任一次读取失败即回退 `AI Fei-000000`，两次读取成败不同时 status 板号与广播名分叉。属单源性缺口，概率低。
- 建议：为 `BleHid` 暴露已派生的设备名，`statusJson()` 直接复用同一字符串，消除重读与双源。

## 结论

- 本轮新发现：6 条（important 4 条、minor 2 条）
- 未进表的提示：文件过大（实现源码口径，仅结论提示）——`src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt` 3837 行（≥800 且本 task 净增 6 行）、`src/app/src/main/java/com/obot/app/ui/AgentSettingsActivity.kt` 2205 行（≥800 且净增 1 行）、`src/firmware/hid_bridge/hid_bridge.ino` 1304 行（≥800 且净增 5 行；Arduino sketch 单入口一体，仅提示）；本 task 触及函数手算圈复杂度均未达 15，无新增复杂度 finding。已核无问题：旧快照解码兼容成立——`AgentState.decode` 仅读 `device_id`/`device_name`（`agent_state.kt:140`），遗留 `device_group` 键被忽略且再编码不再写出；6 位截断派生与零 MAC 回退 `AI Fei-000000` 为上下文区已批准规则，status 与广播名同规则，碰撞不在本轮追责。`docs/blueprint/decisions/20261210_lan_noauth_discovery.md:18` 仍含旧分组表述，按日期决策档案处理，现行口径以本 task 更新的 architecture 与 spec 条目为准，不另立 finding。定向重跑（未跑全量）：Gradle 定向类 `HidProtocolTest`、`OpenApiServerTest`、`LanDiscoveryTest`、`OpenApiRiskConfigTest`、`BleHogpReadinessAndReconnectTest`、`BridgeHomeUiTest`、`OpenApiSettingsUiTest`、`LocalAgentStoreTest` 全部通过；`pytest tests/unit/test_user_skill_contract.py` 5 passed、`tests/unit/test_firmware_board_identity.py` 4 passed；`find_devices.py --simulate` 与 `find_devices.sh --simulate` 输出无 `device_group` 键。PowerShell 脚本与固件 ino 编译未重跑（脚本侧仅代码核查，固件侧以 host 探针覆盖派生函数）。
- 总体判断：核心删除面（配置模型、快照、OpenAPI、mDNS TXT、脚本输出、极简首屏设备 ID）与 USB/已连 BLE 主链成立，但用户文档分组指令残留与已绑未连、BLE 回退两处板号缺口未满足 AC-0005/0001，存在未解决 important，判 FAIL。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VOID，re_verified。字面字段已清除且旧快照遗留键被忽略，但用户 Skill、指南与设置页文案仍保留分组入口与表述。
- AC-0002：TICK-VALID，re_verified。`open_api_controller.kt:256` 对含 `device_group` 的请求先行 400，后续仅校验并保存名称；定向重跑 `OpenApiServerTest` 通过。
- AC-0003：TICK-VALID，re_verified。极简布局已删分组输入与设备 ID 文本，设置页小字 `tvDeviceIdSmall`（11sp）保留随机 ID，`deviceJson` 与 mDNS TXT 仍携带 `device_id`/`device_name`；定向重跑 `BridgeHomeUiTest` 与 `OpenApiSettingsUiTest` 通过。
- AC-0004：TICK-VALID，re_verified。`hid_bridge.ino:318` 与广播名同用 `deriveBleName` 派生 `AI Fei-` 六位十六进制，diff 无板载别名或 NVS 写入；固件板号派生 host 探针 4 passed。
- AC-0005：TICK-VOID，re_verified。USB 已连与 BLE 已连主链可回读，但已绑未连端点与面板缺板号、BLE 重连重建与极简面板 BLE 分支各有丢板号路径，未达三形态同一硬件 ID。
- AC-0006：TICK-VALID，re_verified。三端脚本输出与 `--simulate` 已无 `device_group` 键，用户侧 Skill 契约测试与新字段集一致且 5 passed。
- AC-0007：TICK-VALID，re_verified。改名落盘与 mDNS 刷新、health 身份字段经定向类复跑无回归；status 缺 `board_id` 回空串、为字符串时严格解析通过，旧固件兼容。

coverage = 7 / 7

verdict: FAIL

## Round 2 (2026-12-12T08:13:51+08:00)

- round：2
- reviewed_at：2026-12-12T08:13:51+08:00

reviewed_scope: 8475effa0c973c3a

## Findings

无新增编号 finding。Round 1 的 `t0181_code_f0002` 修不彻底，仍为未解决 important，详见结论前轮复核；其余五条已消除。

## 结论

- 前轮 finding 复核：
    - `t0181_code_f0001`：已消除。两份用户 Skill 的描述与群控第 1 步已改为仅改名与设备标识核对（`assets/user_skill/obot/SKILL.md:3,257`、`.repo_template/skills/obot-api/SKILL.md:3,258`），指南极简面板与开启步骤已删分组表述（`docs/guides/open_api.md:5,13`）；生产用户文档中 `device_group` 仅剩说明「带该字段回 400」的合规引用（`docs/guides/open_api.md:45`、两份 Skill 的 PATCH 行）。
    - `t0181_code_f0002`：修不彻底，仍存在（important）。端点新增统一解析 `resolvedBoardId`（`standalone_open_api_runtime.kt:112`，快照板号优先、已绑候选回退，149/231 行两端点共用），设置页同步回退已绑候选（`AgentSettingsActivity.kt:495`），冷启已绑未连时端点、设置页与 mDNS（单候选、候选名在场）已同源；定向类 `StandaloneRuntimePermissionTest` 的已绑未连用例通过。但两处残留：其一，极简面板未连分支（`bridge_home_activity.kt:333`）只读 `snapshot.boardId`，冷启空快照时仍回泛文案、不回读已绑板，与端点及设置页不一致；其二，`resolvedBoardId` 与设置页回退直接取 `bondedCandidates().firstOrNull()`（`standalone_open_api_runtime.kt:116`、`AgentSettingsActivity.kt:498`），未先以快照 `deviceName`/`deviceAddress` 定位当前连接板，多板已绑或 USB 已连但 status 未回板号时可取到异板号，与 mDNS 已连分支取快照身份的口径（`lan_discovery.kt:342`）分叉。AC-0005 三形态下五面同一硬件 ID 仍未完全成立。
    - `t0181_code_f0003`：已消除。新增 `mergeRefreshedSnapshot`（`standalone_agent_host.kt:3622`）并接入重连刷新（3532 行）与恢复轮询（594 行）：刷新缺失时板号回退当前板号或当前 `AI Fei-*` 设备名，`deviceName`/`deviceAddress` 同理保留，不再整表覆盖丢弃回退值。
    - `t0181_code_f0004`：已消除。BLE_GATT 分支改为板号优先（`bridge_home_activity.kt:341`，`boardId` → `deviceName` → `linkSummary`），尾号由该值拆分；设备名为空时由板号回读，定向 `BridgeHomeUiTest` 含该形态用例并通过。
    - `t0181_code_f0005`：已消除。设置页标题/按钮已改「设备名称」/「保存名称」（`include_settings_sheets.xml:1103,1139`），PATCH 回退文案（`open_api_controller.kt:282`）、运行时契约（`open_api_runtime.kt:148`）、广播刷新（`standalone_open_api_runtime.kt:783`）与 TXT 构造（`lan_discovery.kt:29`）注释均已清理分组表述。
    - `t0181_code_f0006`：已消除。`BleHid` 新增已派生广播名单源 getter（`ble_hid.h:34`），`statusJson()` 复用该字符串（`hid_bridge.ino:315`），不再重读 MAC 双源派生；固件板号 host 测试含源检查并通过。
    - 修复未引入其他新 blocker：`resolvedBoardId` 在快照有板号时短路不查已绑候选；设置页回退查询在板号在场时不执行；合并函数仅同会话保留已知身份字段，不跨会话携带旧板号。上述两处残留均落在 f0002 的统一解析口径内，不另编号。
- 本轮新发现：0 条（f0002 残留计入前轮未消除）
- 未进表的提示：文件过大（实现源码口径，仅结论提示）——`standalone_agent_host.kt` 3849 行（≥800 且净增 18 行）、`AgentSettingsActivity.kt` 2214 行（≥800 且净增 10 行）、`standalone_open_api_runtime.kt` 866 行（≥800 且净增 13 行）、`hid_bridge.ino` 1300 行（≥800 且净增 1 行，Arduino sketch 单入口一体）；触及函数手算圈复杂度未达 15，无新增复杂度 finding。定向重跑（未跑全量，逐类单跑避结果写入瞬时失败）：Gradle `StandaloneRuntimePermissionTest`、`BridgeHomeUiTest`、`BleHogpReadinessAndReconnectTest`、`LanDiscoveryTest`、`HidProtocolTest`、`ReadinessCheckupTest`、`OpenApiServerTest`、`OpenApiSettingsUiTest` 全部通过；`pytest tests/unit/test_firmware_board_identity.py tests/unit/test_user_skill_contract.py` 合计 10 passed。
- 总体判断：五条已真修，f0002 的极简面板冷启已绑未连与已绑首候选口径仍不满足 AC-0005，存在未解决 important，判 FAIL。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。生产代码、布局、回执、mDNS 与三端脚本已无 `device_group` 功能标识，用户 Skill 与指南的分组指令和文案残留已清除（仅剩回 400 说明引用）。
- AC-0002：TICK-VALID，re_verified。含 `device_group` 的 PATCH 先行 400 且不落盘，仅 `device_name` 校验语义不变；定向重跑 `OpenApiServerTest` 通过。
- AC-0003：TICK-VALID，re_verified。极简首屏仅名称编辑、随机 `device_id` 仅设置页小字，接口与 mDNS 仍携带双身份；定向重跑 `BridgeHomeUiTest` 与 `OpenApiSettingsUiTest` 通过。
- AC-0004：TICK-VALID，re_verified。status 板号复用广播名单源派生 `AI Fei-XXXXXX`（`hid_bridge.ino:315`、`ble_hid.h:34`），无自定义别名 NVS 写入；固件 host 测试通过。
- AC-0005：TICK-VOID，re_verified。USB 已连与 BLE 已连主链及端点/设置页冷启回退成立，但极简面板冷启已绑未连不回读板号，且统一解析取已绑首候选可与当前连接板分叉，三形态五面未完全同源。
- AC-0006：TICK-VALID，re_verified。三端脚本输出无 `device_group` 键、`--simulate` 与用户 Skill 契约测试一致；定向 `pytest tests/unit/test_user_skill_contract.py` 通过。
- AC-0007：TICK-VALID，re_verified。改名与 mDNS 刷新、health 语义及 status 严格解析兼容经定向类复跑无回归，旧固件缺 `board_id` 回空串、非字符串板号被拒。

coverage = 7 / 7

verdict: FAIL

## Round 3 (2026-12-12T08:30:25+08:00)

- round：3
- reviewed_at：2026-12-12T08:30:25+08:00

reviewed_scope: 0a1fd14356a6b143

## Findings

无新增编号 finding。`t0181_code_f0002` 的端点、极简面板与设置页三处已统一解析，但 mDNS 面仍未接入同一解析，仍为未解决 important，详见结论前轮复核。

## 结论

- 前轮 finding 复核：
    - `t0181_code_f0002`：已修大部分，仍修不彻底（important）。已消除部分：三处共用 `resolveBondedBoardId`（`peripheral_actuator.kt:341`，快照板号优先、无板号时先按快照设备名/地址命中已绑候选、未命中回退首个候选、候选无 `AI Fei-*` 名时由 MAC 派生）——端点 `resolvedBoardId`（`standalone_open_api_runtime.kt:112`）、极简面板未连分支（`bridge_home_activity.kt:334`，冷启空快照亦经同一helper回读已绑板）、设置页（`AgentSettingsActivity.kt:495`）三处同源；已连多板时端点/设置页按身份命中当前板，极简与 mDNS 已连分支按快照板号/设备名取当前板，无分叉。未消除部分：mDNS 广播身份仍走旧路径（`standalone_open_api_runtime.kt:846` 的 `peripheralIdentityOf(snapshot) { bondedPeripheralLabel() }`），`peripheralIdentityOf`（`lan_discovery.kt:342`）在未连时完全忽略快照已保留的板号/设备名/地址，`bondedPeripheralLabel`（`standalone_open_api_runtime.kt:851`）只取已绑候选首个的原文。场景：BLE 断链后 `disconnectedPeripheralSnapshot` 保留当前板 B 的身份（`standalone_agent_host.kt:3814` 的 copy），手机另有已绑板 A 且候选序 A 在前时，端点/极简/设置页回 B、mDNS `peripheral` 回 A，同一已绑未连时刻五面两值，与冷启空快照（各面同取首候选）及已连多板（各面同取当前板）不同。修复方向：广播身份改用同一 `resolveBondedBoardId` 解析（无候选回 `none`，无名候选取 MAC 派生板号而非原文 MAC），删除或改造 `bondedPeripheralLabel` 的首候选原文路径，保证 TXT 与 `board_id` 同源同文本。
    - `t0181_code_f0001`、`t0181_code_f0003`、`t0181_code_f0004`、`t0181_code_f0005`、`t0181_code_f0006`：维持 Round 2 已消除结论，本轮未回退——分组指令与文案无新增残留（生产面 `device_group` 仅剩回 400 说明引用）、重连合并（`standalone_agent_host.kt:3622`）与 BLE 板号优先（`bridge_home_activity.kt:351`）、设置页文案、固件板号单源 getter（`ble_hid.h:34`、`hid_bridge.ino:315`）均未变更。
- 本轮新发现：0 条（mDNS 残留计入 f0002 未消除，不另编号）
- 未进表的提示：文件过大（实现源码口径，仅结论提示）——`standalone_agent_host.kt` 3849 行（≥800 且净增 18 行）、`AgentSettingsActivity.kt` 2214 行（≥800 且净增 10 行）、`standalone_open_api_runtime.kt` 867 行（≥800 且净增 20 行）、`peripheral_actuator.kt` 662 行（≥400 且净增 28 行）、`bridge_home_activity.kt` 596 行（≥400 且本 task 净增 8 行）、`hid_bridge.ino` 1300 行（≥800 且净增 1 行）；触及函数手算圈复杂度未达 15。定向重跑（未跑全量）：Gradle `LanDiscoveryTest`、`BridgeHomeUiTest`、`StandaloneRuntimePermissionTest`、`ReadinessCheckupTest`、`OpenApiServerTest`、`OpenApiSettingsUiTest` 全部通过。
- 总体判断：f0002 三处统一解析与冷启缺口已闭环，但 mDNS 在断链保留身份的多已绑板场景仍与四面分叉，AC-0005 未完全满足，判 FAIL。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。生产代码、布局、配置存档、回执、mDNS TXT、用户 Skill 与三端脚本中无 `device_group` 功能标识与分组入口，仅剩回 400 的合规说明引用。
- AC-0002：TICK-VALID，re_verified。PATCH 含 `device_group` 先行 400 且不改名、仅接受 `device_name`；定向重跑 `OpenApiServerTest` 通过。
- AC-0003：TICK-VALID，re_verified。极简首屏仅名称编辑、随机 `device_id` 仅设置页小字，接口与 mDNS 仍携带双身份；定向重跑 `BridgeHomeUiTest` 与 `OpenApiSettingsUiTest` 通过。
- AC-0004：TICK-VALID，re_verified。固件 status 板号复用广播名单源派生 `AI Fei-XXXXXX`，无自定义别名 NVS 写入。
- AC-0005：TICK-VOID，re_verified。已连多板（身份命中）与冷启已绑未连（首候选回退）时五面同值已成立，但断链保留当前板身份且多块已绑板时 mDNS 仍取首候选原文，与端点、极简、设置页的当前板号分叉。
- AC-0006：TICK-VALID，re_verified。三端脚本输出无 `device_group` 键、`--simulate` 与用户 Skill 契约一致（Round 2 已重跑，本轮脚本与契约未变更）。
- AC-0007：TICK-VALID，re_verified。改名落盘与 mDNS 刷新、health 语义、status 严格解析兼容无回归；定向类复跑通过，旧固件缺板号回空、非字符串板号被拒不变。

coverage = 7 / 7

verdict: FAIL

## Round 4 (2026-12-12T08:32:40+08:00)

- round：4
- reviewed_at：2026-12-12T08:32:40+08:00

reviewed_scope: 1aeb668a56d0a9b7

## Findings

无。本轮无新增 finding，Round 1 唯一未闭环的 `t0181_code_f0002` 已消除。

## 结论

- 前轮 finding 复核：
    - `t0181_code_f0002`：已消除。mDNS 广播身份已改用同一统一解析：`discoveryIdentity`（`standalone_open_api_runtime.kt:846`）的回退改为先以 `resolveBondedBoardId`（`peripheral_actuator.kt:341`）解析快照/已绑候选、为空才回旧标签。逐场景核查四面同源：快照保留已连板 B 身份（板号/设备名/地址）且另有已绑板 A 排首位、当前未连时，端点 `resolvedBoardId`、极简面板、设置页均取快照板 B，广播事务经回退解析取板 B（旧路径取首候选 A 的分叉已消除）；冷启空快照时四面同取已绑首候选；已连多板时四面同取快照身份命中的当前板。`peripheralIdentityOf` 已连分支仍优先快照板号/设备名/地址，与回退解析的快照优先口径一致。定向含保留快照板场景的 `StandaloneRuntimePermissionTest` 已新增并通过。
    - `t0181_code_f0001`、`t0181_code_f0003`、`t0181_code_f0004`、`t0181_code_f0005`、`t0181_code_f0006`：维持 Round 2/3 已消除结论，本轮修复仅改广播回退一处，未触及分组清理、快照合并、BLE 板号优先、设置页文案与固件单源路径，无回归。
- 本轮新发现：0 条
- 未进表的提示：文件过大（实现源码口径，仅结论提示）——`standalone_agent_host.kt` 3849 行（≥800 且净增 18 行）、`AgentSettingsActivity.kt` 2214 行（≥800 且净增 10 行）、`standalone_open_api_runtime.kt` 877 行（≥800 且净增 24 行）、`peripheral_actuator.kt` 662 行（≥400 且净增 28 行）、`bridge_home_activity.kt` 596 行（≥400 且净增 8 行）、`hid_bridge.ino` 1300 行（≥800 且净增 1 行）；触及函数手算圈复杂度未达 15。极窄降级态观察（不阻断）：已连且板号与设备名同时缺失、仅剩地址时，极简面板回退链接摘要、广播回退地址原文，与端点/设置页的派生板号文本不同；该态需旧固件且身份名同时缺失，正常已连/已绑路径（status 板号或身份名在场、已绑候选必有广播名）均同源。定向重跑（未跑全量）：Gradle `LanDiscoveryTest`、`StandaloneRuntimePermissionTest`、`BridgeHomeUiTest`、`ReadinessCheckupTest` 全部通过；`pytest tests/unit/test_user_skill_contract.py` 5 passed，`find_devices.py --simulate` 输出无 `device_group` 键。
- 总体判断：f0002 全部闭环，四面（端点、极简面板、设置页、mDNS）板号同源，无未解决 critical/important，全部 AC 打勾成立，判 PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。生产代码、布局、配置存档、回执、mDNS TXT、用户 Skill 与三端脚本中无 `device_group` 功能标识与分组入口，仅剩回 400 的合规说明引用。
- AC-0002：TICK-VALID，re_verified。PATCH 含 `device_group` 先行 400 且不改名、仅接受 `device_name`，名称长度与控制字符校验语义不变。
- AC-0003：TICK-VALID，re_verified。极简首屏仅名称编辑、随机 `device_id` 仅设置页小字，接口与 mDNS 仍携带双身份；定向重跑 `BridgeHomeUiTest` 通过。
- AC-0004：TICK-VALID，re_verified。固件 status 板号复用广播名单源派生 `AI Fei-XXXXXX`，无自定义别名 NVS 写入。
- AC-0005：TICK-VALID，re_verified。已连 USB/BLE、冷启已绑未连、断链保留身份多板并存三种形态下，端点、极简面板、设置页与 mDNS 均回读当前板同一硬件 ID，USB 直连经 status 不再缺板号；定向类复跑通过。
- AC-0006：TICK-VALID，re_verified。三端脚本输出无 `device_group` 键、`--simulate` 通过，用户 Skill 契约测试与新字段集一致；本轮重跑契约测试 5 passed。
- AC-0007：TICK-VALID，re_verified。改名落盘与 mDNS 刷新、health 身份语义、status 严格解析兼容无回归，旧固件缺板号回空、非字符串板号被拒不变。

coverage = 7 / 7

verdict: PASS
