# Task review t0144（reviewer_focus: 代码）

- task：`t0144_factory_board_identity`
- spec：`docs/tasks/t0144_factory_board_identity/task.md`
- diff_anchor：`90998e5c9db81ec2d76274263b303ef04c5973eb`
- target：`git diff 90998e5c9db81ec2d76274263b303ef04c5973eb`
- round：1
- reviewed_at：2026-12-10T01:25:39+08:00

reviewed_scope: 30444796251a8e55

## Findings

### t0144_code_f0001 - AC-0004 [deploy] 打勾无真板证据支撑，离线替代不构成验收

- 严重度：important
- 锚点：AC-0004（`docs/tasks/t0144_factory_board_identity/task.md:34` 要求将 4MB 镜像烧录至真板并验证启动自检 `valid`、BLE 广播名、手机扫描可见、免口令握手与 `ota_info`）
- 位置：`docs/tasks/t0144_factory_board_identity/task.md:34`；`docs/tasks/t0144_factory_board_identity/progress.md:39`
- 问题：实施侧自述明确「本环境无 ESP32 板，真板烧录/扫描/OTA 未执行、不伪造证据……AC-0004 按主 agent 决定以离线编译+宿主单测替代打勾，真板项待 t0152 销账」（`progress.md:39`，收尾报告 `progress.md:61,68` 同义）。离线编译与宿主单测只能支撑 AC-0001~0003，对 AC-0004 的四项部署断言（真板启动、空中广播名、手机扫描、`ota_info` 回执）零观测；且 spec 上下文区（`task.md:60`）仍要求真板核验、本 task 无用户豁免记录——不同于 t0127「用户明确豁免实物验收」先例可判 `TICK-VALID, trust_prior` 的情形。旁支草稿 `docs/tasks/t0152_factory_board_device_verify/task.md` 仅承接未来验证，不能回填本 AC 的已完成证据。打勾不成立，恒阻断 PASS。
- 建议：二选一后重审——(a) 在真板执行 AC-0004 并留烧录校验日志/扫描/`status`/`ota_info` 回执（承接方即 t0152，晋升 todo 后完成）；或 (b) 由用户明确批准离线替代并同步修订 spec AC-0004/可测试性声明。在此之前撤回 AC-0004 打勾。

### t0144_code_f0002 - ble_hid 广播包字节算术注释与相邻接线及 spec 结论不一致

- 严重度：minor
- 锚点：行为缺陷（文档不一致，无可观测运行影响）：注释称主广播 11 B，紧邻的 `setTxPower(true)` 与 spec 未知契约结论按 14 B 计
- 位置：`src/firmware/hid_bridge/ble_hid.h:234-238`
- 问题：注释写「primary AD then carries only flags+appearance+0x1812 (11 B)」，但下一行即 `advertising.setTxPower(true)` 增加 TX Power 字段，spec 结论（`task.md:70`）亦按 Flags+Appearance+UUID+TX Power=14 B 计。两处算术在同一交付内互相矛盾（结论方向不变，均远低于 31 B，但注释误导后续载荷预算核对）。
- 建议：统一注释口径（主广播 14 B 或注明 TX Power 所在包），与 `task.md:70` 一致。

## 结论

- 本轮新发现：2 条（important 1、minor 1）
- 未进表的提示：文件过大——`src/firmware/hid_bridge/ble_hid.h` 543 行、`scripts/firmware_flash.py` 431 行，均超 400 行提示线且本 task 净增，但未见由膨胀直接引发的行为缺陷，仅提示后续拆分；圈复杂度无 ≥15 新增函数（`run_flash`、派生纯函数均在阈值下）。探针改动复核（三处均为合法新语义适配，非预期弱化）：`tests/unit/dual_mode_probe.cpp:126-136` 新增可选 argv[4] 并在每帧前置位授权标志，与生产接线逐帧以 `ownerLink()` 置位（`src/firmware/hid_bridge/hid_bridge.ino:244,854`）同构，既有 session 用例默认未授权行为不变，未删任何断言；`tests/unit/firmware_usb_touch_probe.cpp:176,184` 关闭时刻由绝对值改为 `clock_ms +120/+250`，因 `testConnect` 的 `close_at_ms` 与桩时钟绝对比较（`tests/unit/firmware_stubs/WiFi.h:41`）且 `setup()` 现先消耗广播退避延时，相对偏移与改动前一致，Python 侧相对时长断言（\<200/\<500 ms）未改且重跑通过；`tests/unit/hid_session/session_cases.cpp:1153-1156` 在断言重广播前推进 600 ms，恰为 spec 退避上限（`board_identity.h` 的 `kAdvBackoffMaxMs=600`），门控若超过上限或永不广播仍会失败，通过窗关闭的否定断言（1158-1170）未动。安全面已扫：空 token 裸 `hello` 仅在两处喂帧前以 `ownerLink()`（SMP 加密+NVS 主人，`ble_hid.h:359-365`）置位时成立，GATT 入队仍有 `ownerLink` 门禁（`gatt_control.h:45-47`），TCP 通道独立口令路径未受影响（`hid_bridge.ino:603`）；diff 无硬编码密钥。范围面已扫：未见范围外功能，`finishUnpair` 的同步退避延时（`ble_hid.h:321`）属断连重广播错峰口径，未偏离 spec。
- 总体判断：实现层 AC-0001/0002/0003/0005 成立，但 AC-0004 [deploy] 打勾作废（t0144_code_f0001，important），故 FAIL。
- 系统性 follow-up：`t0152`（已登记 draft，建议晋升 todo 并按其内容补齐 AC 契约后承接真板销账），无新增建议。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。独立解析 `build/unified_4m` 产物：应用镜像 759472 B < 单槽 2031616 B、merged 恰 4194304 B、分区表 generic 布局无 model（`src/firmware/hid_bridge/partitions_4m.csv:2-6` 恰填 4 MiB）；`sync_firmware_asset.py`/`firmware_flash.py` 4M 容量针对性单测与 `bash -n src/firmware/build.sh` 重跑通过，16M 产物在盘。
- AC-0002：TICK-VALID，re_verified。`tests/unit/test_firmware_board_identity.py` 重跑通过，覆盖尾缀大写、空/异常 MAC 确定性回退与不同 MAC 不同有界退避（`src/firmware/hid_bridge/board_identity.h:60-88`）。
- AC-0003：TICK-VALID，re_verified。`control_session.h:59-60` 空 token 仅授权链路收裸 `hello`、非空仍严格校验，两处喂帧前以 `ownerLink()` 置位（`hid_bridge.ino:244,854`）；新增三例（授权通过/未授权拒绝/非空严格）重跑通过。
- AC-0004：TICK-VOID，trust_prior。`progress.md:39` 明示无真板未执行烧录/扫描/OTA 并按主 agent 决定离线替代打勾、待 t0152 销账；离线证据不支撑部署断言且无用户豁免，见 t0144_code_f0001。
- AC-0005：TICK-VALID，re_verified。`docs/guides/factory_board.md` 完整含 4M 烧录回读、QR 标准 MAC、尾号、`unpair` 与 `ble_paired=false` 检查，与 `--flash-size` CLI（`scripts/firmware_flash.py:369-390`）及 sync 非空口令门槛（`scripts/sync_firmware_asset.py:67-69`）一致。

coverage = 4 / 5

verdict: FAIL

## Round 2 (2026-12-10T02:38:31+08:00)

reviewed_scope: 8f74520b4f98d505

### Round 1 finding 复核

- `t0144_code_f0001`（important，AC-0004）：**处置接受，判已按用户豁免消除阻断（非代码修复消除），残余证据债遗留 `t0152`。** 独立判断依据：Round 1 时为零真板证据且无豁免，若维持该状态仍判 `TICK-VOID`/FAIL；本轮已满足 Round 1 建议 (a) 的部分真板执行与 (b) 的用户明确批准两项中间态——用户于 2026-12-10 豁免正向握手回执取证并登记 `t0152` 在 `t0145` 落地后补证（`docs/tasks/t0144_factory_board_identity/progress.md:42` 豁免定夺 bullet）。实际查验的证据文件（相对路径）：`docs/tasks/t0144_factory_board_identity/evidence/flash_4m_generic.log` 与 `flash_4m_followup.log` 两次分段直写四段均为 `Hash of data verified`（bootloader/partitions/app0/app1，应用 759472 B）；`evidence/ble_scan_after_reset.txt` 见 `AI Fei-5B1249`、`tx=0`、`1812`；`evidence/ble_handshake_4m.txt`、`evidence/ble_gatt_4m.txt`、`evidence/ble_bleak_4m.txt` 仅 `connected, discovering services` 后复位循环、`final step=0 replies=[]`，证实裸 `hello`/`status`/`ota_info` 正向回执**未取得**（阻塞在 Mac 服务发现阶段，无固件拒收回执）；`evidence/rollback.log`、`evidence/rollback_followup.log` 回写 `Hash verified` 且 `evidence/ble_scan_after_rollback.txt`、`evidence/ble_scan_after_rollback_followup.txt` 恢复旧广播名 `AI Fei Bluetooth HID`（`rollback.log` 末尾整片 `verify-flash` digest mismatch、端口切换失败如实记录，与 progress 对 NVS 运行时写入的说明一致，不影响写入 Hash 结论）；`evidence/boot_log_4m.txt` 为 `LEN 0`，启动自检 `valid` 未经 `ota_info` 直接观测；`evidence/phone_unpair_blocked.txt` 记录跟进时绑定列表为空、连接被拒、`unpair` 禁用；两张手机截图 `evidence/phone_after_reconnect.png`、`evidence/phone_relaunch_after_stop.png` 经实际查看仅显示未连接态，手机旧口令拒收无原始回执日志文件，该负向项只能按豁免 bullet 记录信任。正向裸握手在本 task 非范围外不可达（手机裸 `hello` 适配归 `t0145`/`t0150`，见 `task.md` 非范围），固件逻辑本身由 AC-0003 宿主用例覆盖；残余项由 `docs/tasks/t0152_factory_board_device_verify/task.md` 承接（broadcast/`valid`/裸 `hello`/`ota_info` 全列），故该 important 已由用户接受风险并转跟踪，不再阻断本 task 代码 PASS。`task.md` AC-0004 字面未修订、打勾效力取决于 `progress.md:42` 豁免记录与收尾报告披露，字面闭环待 `t0152`。
- `t0144_code_f0002`（minor，注释算术）：**已消除。** `src/firmware/hid_bridge/ble_hid.h:234-239` 现写主广播 `flags+appearance+0x1812+TX power (14 B, incl. setTxPower below)`，与紧邻 `setTxPower(true)` 及 `task.md:70` 结论（Flags 3B+Appearance 4B+UUID 4B+TX Power 3B=14B）一致，矛盾解除。

### Round 1 测试侧修复（代码层核验）

- 广播记录断言：`tests/unit/hid_session/BLE.h:50-52,219-220,250-251` 新增 `advertised_name`/`tx_power_dbm`（哨兵 127）/`advertised_tx_power` 记录字段，`tests/unit/hid_session/session_cases.cpp:71-73` 精确断言 `AI Fei-A1B2C3`/`0`/`true`，生产写入点 `src/firmware/hid_bridge/ble_hid.h:35,38,237-239` 对齐；退避窗内抑制与窗后恢复断言在 `tests/unit/hid_session/session_cases.cpp:1158-1162`（同钟点 `!advertising` + 推进 600 ms 后正向断言保留），非恒真、非弱化。
- 断连探针：`tests/unit/dual_mode_probe.cpp:146-163` 新增 `session_disconnect` 模式（授权裸 `hello` 通过 → `onDisconnect()` → 不重设标志再喂裸 `hello` 被拒），触达生产语义 `src/firmware/hid_bridge/control_session.h:59-60,109-110`（空口令须 `link_authorized && frame=="hello"` 精确匹配、断连清标志）；`tests/unit/test_firmware_dual_mode.py:286` 精确断言三行输出，另 `:265` 补已授权带杂质 `hello junk`/`hello ` 被拒用例。
- 精确行断言与异常收紧：`tests/unit/test_firmware_dual_mode.py:208,227,243,265` 新增用例全行 `==` 比较（含 `kind/reply/id/cmd/auth/epoch`），替换 Round 1 指出的 `startswith` 弱断言；`tests/unit/test_firmware_flash.py:329-330` 收紧为 `pytest.raises(argparse.ArgumentTypeError)`，与生产抛出点 `scripts/firmware_flash.py:117-127` 的 `parse_flash_size` 一致。独立重跑：`test_firmware_board_identity.py + test_firmware_dual_mode.py + test_firmware_flash.py + test_firmware_asset_sync.py` 61 passed，`test_hid_session_firmware.py + test_firmware_ble_touch.py` 116 passed（pytest 二进制直跑）。

### 本轮新发现

0 条（critical/important/minor 均无新增）。全 diff 按规格合规、实现正确性、安全、契约·Breaking、性能·资源、架构·可维护性、健壮性·可观测、文档一致性八视角复扫，无新缺陷：安全面空口令裸 `hello` 仍受三层门禁（GATT 入队 `ownerLink` 门 `src/firmware/hid_bridge/gatt_control.h:45-47`、喂帧前置位 `src/firmware/hid_bridge/hid_bridge.ino:244,854`、会话层精确匹配 `src/firmware/hid_bridge/control_session.h:59-60`），TCP 口令路径未变，无硬编码密钥；边界与契约面 `src/firmware/hid_bridge/board_identity.h:56-92` 纯函数、`scripts/firmware_flash.py:103-127,262-289` generic 布局/无 model 校验、`src/firmware/build.sh` generic 档 trap 恢复（`partitions.csv` 不在 diff，证实已还原）、`--flash-size`/新参数均带默认值保持兼容；`src/firmware/hid_bridge/ble_hid.h:246,281-284,322` 退避延时有界 600 ms、门控以 `int32` 差值回绕安全比较，未见资源泄漏或死代码。未进表提示：文件过大沿 Round 1——`src/firmware/hid_bridge/ble_hid.h` 544 行、`scripts/firmware_flash.py` 431 行超 400 行提示线，`tests/unit/hid_session/session_cases.cpp` 2075 行为存量巨文件（本 diff 净增仅 11 行），均未见膨胀直接引发行为缺陷，仅作结论提示；圈复杂度无 ≥15 新增函数。全栈 hid_session 空口令构建变体未补属 test 轴残余，建议后半（Round 1 `t0144_test_f0002`），本 code 轴只核验上方所列字段/探针修复，留 test reviewer Round 2 判定。`progress.md` Round 1 处置表 `t0144_code_f0001`/`t0144_test_f0001` 的 `fix_ref` 非单 tid 格式（`t0152, evidence/...` 清单），实测 `task.py review-status` 以 `fix_ref 非法` 报错——属流程格式问题不进代码 finding 表，请实施侧收紧为 `t0152`（证据引用移入 rationale）；`progress.md` 不在指纹范围，修正不使本轮 PASS 失效。`t0152` 当前仍为 draft 且无编号 AC，晋升 todo 时须补齐 AC 契约。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。重跑 flash/asset/board 用例 61 passed；`scripts/firmware_flash.py` 4M 容量与 `scripts/sync_firmware_asset.py` 单槽上限、`src/firmware/hid_bridge/partitions_4m.csv:2-6` 布局与 diff 一致（实现层复核，不重跑双档全编译）。
- AC-0002：TICK-VALID，re_verified。重跑 `test_firmware_board_identity.py` 通过，`src/firmware/hid_bridge/board_identity.h:56-92` 派生/退避纯函数与用例一一对应（大写尾缀、异常回退、不同 MAC 不同名与有界退避）。
- AC-0003：TICK-VALID，re_verified。重跑 `test_firmware_dual_mode.py` 通过：已授权裸 `hello`→`status`/`tap`、未授权拒绝、非空严格校验、带杂质拒绝、断连清标志五分支（`src/firmware/hid_bridge/control_session.h:59-60`）。
- AC-0004：TICK-VALID，trust_prior。依赖 `progress.md:42` 用户豁免定夺及本轮实际查验的 `evidence/flash_4m_generic.log`、`evidence/flash_4m_followup.log`（两次 Hash verified）、`evidence/ble_scan_after_reset.txt`（`AI Fei-5B1249`/`tx=0`）、`evidence/rollback.log`/`evidence/rollback_followup.log` 与回滚后扫描恢复记录；正向 `hello`/`status`/`ota_info` 与启动自检 `valid` 回执未取得（`evidence/ble_handshake_4m.txt` 为 `replies=[]`），按豁免遗留 `t0152` 补证，见前轮复核 `t0144_code_f0001`。
- AC-0005：TICK-VALID，re_verified。`docs/guides/factory_board.md:33-69,73,86-89` 完整含 4M 烧录回读校验、QR 标准 MAC、尾号标签、`unpair` 解绑与 `ble_paired=false` 检查，与 `--flash-size` CLI 及分区表一致。

coverage = 4 / 5

verdict: PASS

## Round 3 (2026-12-10T02:45:58+08:00)

reviewed_scope: f029bbd632c01d69

### 前轮 finding 复核

- `t0144_code_f0001`（important，AC-0004）：处置不变，仍判已按用户豁免消除阻断、残余证据债遗留 `t0152`。豁免定夺仍在 `docs/tasks/t0144_factory_board_identity/progress.md:42`（用户豁免 `hello`/`status`/`ota_info` 正向回执取证、正向补证归 `t0152` 在 `t0145` 落地后），Round 2 处置表 `progress.md:64` 记 `code_f0001` 遗留 `fix_ref` 为单值 `t0152`，与本轮结论一致；本轮 delta 未触碰真板证据与豁免记录，AC-0004 判定沿用 Round 2（`TICK-VALID, trust_prior`），不重判。
- `t0144_code_f0002`（minor，注释算术）：仍已消除。`src/firmware/hid_bridge/ble_hid.h:234-237` 现写主广播 `flags+appearance+0x1812+TX power (14 B, incl. setTxPower below)`，与紧邻 `setTxPower(true)`（`:239`）及 spec 结论一致，本轮无回退。

### 本轮 delta 核验（Round 2 PASS 后）

- stub 双写分离属实且仅限测试层：`tests/unit/hid_session/BLE.h:50-52` 新增 `advertised_name`/`begin_name`/`begun` 记录字段，`:221` 的 `setName()` 独写 `advertised_name`，`:252` 的 `BLE.begin(name)` 只记 `begin_name`/`begun`、不再写 `advertised_name`（空指针回退 `""` 保留）。Round 2 时 `begin()` 与 `setName()` 双写同一字段可掩盖任一生产接线缺失，现两路可分别证伪。
- 探针双断言触达双接线：`tests/unit/hid_session/session_cases.cpp:64,71-75` 在 `setup()` 后精确断言 `advertised_name == "AI Fei-A1B2C3"`、`begun` 为真、`begin_name == "AI Fei-A1B2C3"`（及既有 `tx_power_dbm == 0`/`advertised_tx_power`）；场景由 argv 选择、每进程独立运行（`:60-64`），`begun` 初始 `false` 无跨场景残留掩盖。独立重跑 `tests/unit/test_hid_session_firmware.py` 87 passed。
- 生产代码无 Round 2 后增量：相对 diff_anchor 的 `src/firmware/hid_bridge/ble_hid.h` 累计 diff 仍为 t0144 原有接线（MAC 派生名、`BLE.begin(deviceName_)`、`setName(deviceName_)`、0 dBm、退避门控）加 `f0002` 的 14 B 注释修正，无新增生产 hunk；stub 分离与断言是唯一代码侧 delta，`progress.md` 处置表（Round 1 表 `fix_ref` 收紧为单值 `t0152`、Round 2 表新增，`progress.md:53-54,60-70`）为流程文件，不参与代码行为。

### 本轮新发现

0 条（critical/important/minor 均无新增）。八视角对 delta 复扫无新缺陷：分离后若删生产 `BLE.begin(name)` 则 `begun`/`begin_name` 必红、删 `advertising.setName(...)` 则 `advertised_name` 必红，不弱化既有断言；空口令三层门禁、退避有界与回绕安全比较均未变（生产文件无增量），无硬编码密钥、无范围外行为。未进表的提示：无（文件过大与圈复杂度提示沿 Round 1/2，本轮未新增膨胀）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。沿 Round 2 复核：`src/firmware/hid_bridge/partitions_4m.csv` generic 双槽布局与 4M 容量门禁、双档构建证据在盘，本轮生产构建文件无增量。
- AC-0002：TICK-VALID，re_verified。`src/firmware/hid_bridge/board_identity.h` 派生/退避纯函数未变；`tests/unit/hid_session/session_cases.cpp:71-75` 新增双断言后全栈探针重跑 87 passed。
- AC-0003：TICK-VALID，re_verified。空口令授权链路、未授权拒绝与非空严格校验的生产语义（`src/firmware/hid_bridge/control_session.h`）本轮无增量，沿 Round 2 重跑结论。
- AC-0004：TICK-VALID，trust_prior。依赖 `docs/tasks/t0144_factory_board_identity/progress.md:42` 用户豁免定夺与 Round 2 已查验真板证据（烧录 Hash、广播名、回滚恢复），正向握手回执遗留 `t0152` 补证，判定与 Round 2 一致。
- AC-0005：TICK-VALID，re_verified。`docs/guides/factory_board.md` 本轮无增量，沿 Round 2 与固件实现一致结论。

coverage = 4 / 5

verdict: PASS
