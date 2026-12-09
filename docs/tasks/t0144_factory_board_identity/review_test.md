# Task review t0144（reviewer_focus: 测试）

- task：`t0144_factory_board_identity`
- spec：`docs/tasks/t0144_factory_board_identity/task.md`
- diff_anchor：`90998e5c9db81ec2d76274263b303ef04c5973eb`
- target：`git diff 90998e5c9db81ec2d76274263b303ef04c5973eb`
- round：1
- reviewed_at：2026-12-10T01:27:45+08:00

reviewed_scope: 30444796251a8e55

## Findings

### t0144_test_f0001 - AC-0004 [deploy] 打勾无真板证据，替代验证缺失

- 严重度：important
- 锚点：AC-0004
- 位置：`docs/tasks/t0144_factory_board_identity/task.md:34`；`docs/tasks/t0144_factory_board_identity/progress.md:39`；`docs/tasks/t0152_factory_board_device_verify/progress.md:32`
- 问题：`task.md:34` 将 AC-0004（真板烧录后验证启动自检 `valid`、广播名 `AI Fei-<6 位尾缀>`、手机扫描可见、免口令握手与 `ota_info` 返回）标为 `- [x]`，但 `progress.md:39` 自述「本环境无 ESP32 板（无 `/dev/cu.*`），真板烧录/扫描/OTA 未执行」并以离线编译+宿主单测替代打勾、待 t0152 销账；可测试性声明要求的替代证据（烧录校验日志、扫描截图、`status`/`ota_info` 回执）在交付 diff 中不存在，t0152 仅空模板草稿（实施笔记「无」、收尾「待执行时填写」），无法回填本 AC 已完成证据。离线编译与宿主单测不观测真板启动/空中广播/手机扫描/`ota_info` 任一项，故打勾不成立（`[deploy]` 豁免自动测试，不豁免替代验证）。
- 建议：二选一后重审——在真板执行 AC-0004 并留烧录日志/扫描/`status`/`ota_info` 回执（t0152 晋升 todo 后完成），或由用户明确豁免实物验收并同步修订 AC-0004 与可测试性声明；此前撤回 AC-0004 打勾。

### t0144_test_f0002 - ble_hid/ino 接线层无宿主断言（记录字段零消费者）

- 严重度：minor
- 锚点：AC-0002/AC-0003 接线层（纯函数/会话层已覆盖）；失败场景：删 `BLE.setPower(0)`、`advertising.setName` 或 ino 置位行后宿主测试仍全绿
- 位置：`tests/unit/hid_session/BLE.h:50-52,219-220,250-251`；`src/firmware/hid_bridge/ble_hid.h:35,38,237-238`；`src/firmware/hid_bridge/hid_bridge.ino:244,854`；`tests/unit/hid_session/session_cases.cpp:1153-1156`；`tests/unit/test_hid_session_firmware.py:72-73`
- 问题：本 diff 新增的 hid_session stub 记录了 `advertised_name`/`tx_power_dbm`/`advertised_tx_power`（生产写入点 `ble_hid.h:35,38,237-238`），但全仓无任何测试消费/断言这些字段；固定 MAC stub（`tests/unit/firmware_stubs/esp_mac.h:14-16`，24:6F:28:A1:B2:C3）本可断言 `AI Fei-A1B2C3` 与 `tx_power_dbm==0`。`session_cases.cpp:1153-1156` 仅在推进 600ms 后正向断言 `advertising`，不断言退避窗内抑制，usb_touch 相对时钟改动同理只容纳新时序。空口令全链路亦无宿主用例：session 探针靠手动注入授权标志（`tests/unit/dual_mode_probe.cpp:129,136`），全栈 hid_session 仅非空随机口令构建（`test_hid_session_firmware.py:72-73`），该分支忽略授权标志（`control_session.h:59-60`）。即广播名/TX 功率/`setLinkAuthorized` 接线回归在宿主层不可见，现仅能由真板层（见 f0001 未执行）覆盖，其中 TX 功率值真板层亦无法精确断言。
- 建议：在 hid_session 全栈探针 setup/广播后断言记录字段（stub MAC 派生名、`tx_power_dbm==0`、`advertised_tx_power`），并补空口令构建变体的全栈裸 `hello`→`status` 用例。

### t0144_test_f0003 - session 探针逐帧重置授权掩盖断连清标志，空口令带杂质 hello 分支无用例

- 严重度：minor
- 锚点：AC-0003（空口令边界）
- 位置：`tests/unit/dual_mode_probe.cpp:116,136`；`src/firmware/hid_bridge/control_session.h:59-60,109-110`；`tests/unit/test_firmware_dual_mode.py:208-252`
- 问题：探针在每帧前 `setLinkAuthorized(linkAuthorized)` 重置标志，覆盖 `onDisconnect()` 对 `link_authorized_` 的清零（`control_session.h:110`），而 disconnect 场景走无授权标志构造（`dual_mode_probe.cpp:116`），故删该清零行 host 测试仍绿（生产 ino 逐帧以 `ownerLink()` 重设且 GATT 门禁兜底，影响有限）。另空口令已授权时 `hello <杂质>`/`hello ` 的拒绝分支（`frame == "hello"` 精确比较，`control_session.h:59`）无用例，仅覆盖裸 `hello` 通过与未授权裸拒绝。
- 建议：探针改为帧级授权输入或新增断连后裸 `hello` 用例，并补已授权空口令带杂质 `hello` 被拒用例。

### t0144_test_f0004 - 新增断言精度弱于同文件既有风格

- 严重度：minor
- 锚点：AC-0003/AC-0001（断言精度）
- 位置：`tests/unit/test_firmware_dual_mode.py:219-221,249-252`；`tests/unit/test_firmware_flash.py:328`
- 问题：新增空口令/非空口令用例对 `status`/`tap`/非空分支仅用 `startswith("kind=...")`，不断言探针已输出的 `cmd=`/`id=` 与回复，同文件既有用例均为整行精确比较（如 `test_firmware_dual_mode.py:224-238` 未授权分支、disconnect 用例），命令解析回归（如 status/tap 误解析）可能漏检。`test_firmware_flash.py:328` 以 `pytest.raises(Exception)` 断言 `parse_flash_size("8M")` 被拒，生产抛 `argparse.ArgumentTypeError`，错误异常类型亦可假绿。
- 建议：整行精确断言探针输出；flash 用例收紧为 `pytest.raises(argparse.ArgumentTypeError)`。

## 结论

- 改测方向复核：无「迁就实现」改测。diff 删除行仅三类且均为新语义合法适配、无删断言/反转预期：① `tests/unit/dual_mode_probe.cpp:129,136` 新增可选 argv[4] 授权参数并逐帧注入，与生产 ino 两处喂帧前以 `ownerLink()` 置位（`hid_bridge.ino:244,854`）同构，既有无 argv[4] 调用默认未授权、非空口令语义不变；② `tests/unit/firmware_usb_touch_probe.cpp:176,184` 关闭时刻由绝对值改 `clock_ms +120/+250`，因 setup 现先消耗 MAC 退避延时，相对语义与改前一致，Python 侧时长断言未改；③ `tests/unit/hid_session/session_cases.cpp:1153-1156` 重广播断言前推进 600ms（退避上限），原断言保留。`test_hid_session_firmware.py`/`test_firmware_ble_touch.py` 仅新增 `board_identity.h`+`esp_mac.h` 拷贝/桩为编译适配，无预期变更。危险模式扫描：test diff 无 `.skip`/`.only`/`assert True`/注释掉断言/`type: ignore` 等命中，无删测试文件或用例块。
- 本轮新发现：4 条（important 1、minor 3）
- 未进表的提示：生产逻辑触达复核通过——`tests/unit/board_identity_probe.cpp:7` 以 `-I src/firmware/hid_bridge`（`tests/unit/test_firmware_board_identity.py:13,29-30`）直接编译生产 `board_identity.h`，非复制实现；`tests/unit/dual_mode_probe.cpp:10` 同理编译生产 `control_session.h`，新增三例真实触达空口令双分支与非空严格校验（`test_firmware_dual_mode.py:208,224,240`）；flash/asset 用例调用生产脚本函数且 4M 槽位精确/超限一字节边界（`test_firmware_asset_sync.py:181`）、generic 无 model 布局与 preserve-nvs 命令（`test_firmware_flash.py:325,350`）均有断言。独立重跑（pytest 二进制；`python3 -m pytest` 环境无模块）：`test_firmware_board_identity.py + test_firmware_dual_mode.py + test_hid_session_firmware.py + test_firmware_flash.py + test_firmware_asset_sync.py = 146 passed`，`test_firmware_usb_touch.py + test_firmware_ble_touch.py = 48 passed`。AC-0002 退避仅以一对 MAC 断言不同值属代表性取样（601 桶哈希全域两两不同不可达），与 spec 有意不测碰撞口径不冲突，不另立项。
- 总体判断：AC-0001/0002/0003/0005 测试层成立，但 AC-0004 打勾无替代验证证据（t0144_test_f0001，important），故 FAIL。
- 系统性 follow-up：`t0152`（已登记 draft，承接 AC-0004 真板销账），无新增建议标题。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。重跑 4M 槽位/sync/flash 用例通过（精确槽位放行、超一字节拒绝、无 model 布局）；独立核盘上构建产物 `build/unified_4m/hid_bridge.ino.bin` 759472B < 单槽 2031616B、merged 恰 4194304B，16M 产物 merged 16777216B 且含 `srmodels.bin`。
- AC-0002：TICK-VALID，re_verified。重跑 `test_firmware_board_identity.py` 通过：大写六位尾缀/小写与无冒号归一、空/零/截断/多段/非法十六进制 MAC 确定性回退 `AI Fei-000000`、不同 MAC 不同名与不同有界（0..600）可复现退避（探针直编生产 `board_identity.h`）。
- AC-0003：TICK-VALID，re_verified。重跑 dual_mode 新增三例通过：已授权链路裸 `hello` 精确回 `ok hello` 且 `status`/`tap` 返回 command 且已认证、未授权裸 `hello` 与后续命令精确拒绝、非空口令裸/错口令拒绝且正确口令通过（会话层）。
- AC-0004：TICK-VOID，trust_prior。`progress.md:39` 自述无真板未执行烧录/扫描/OTA 并离线替代打勾、待 t0152 销账，diff 内无烧录日志/扫描/`status`/`ota_info` 替代证据，见 t0144_test_f0001。
- AC-0005：TICK-VALID，re_verified。独立核 `docs/guides/factory_board.md:14-18,39-60,71-75,86-89` 完整含 4M 单槽上限、备份/verify-backup/verify-flash/rollback 回读校验、QR 标准 MAC 格式与尾号标签、产测后 `unpair` 解绑与 `ble_paired=false` 出厂检查，与 `partitions_4m.csv` 及 `--flash-size` CLI 一致。

coverage = 4 / 5

verdict: FAIL

## Round 2 (2026-12-10T02:38:48+08:00)

reviewed_scope: 8f74520b4f98d505

## Findings

### t0144_test_f0005 - advertised_name stub 单字段 conflates BLE.begin 与 advertising.setName 两处接线

- 严重度：minor
- 锚点：AC-0002 接线层（派生本身已由 `board_identity` 探针与本断言钉住）；失败场景：单删 `ble_hid.h:238` 的 `advertising.setName(deviceName_)`（或把 `ble_hid.h:35` 的 `BLE.begin(deviceName_)` 改回旧名）后，宿主测试仍全绿，真机扫描响应名回归不可见
- 位置：`tests/unit/hid_session/BLE.h:219,250`；`tests/unit/hid_session/session_cases.cpp:71`；`src/firmware/hid_bridge/ble_hid.h:35,238`
- 问题：stub 的 `BLE.begin(name)`（`BLE.h:250`）与 `BLEAdvertising::setName(name)`（`BLE.h:219`）写入同一 `ble_sdk::advertised_name`，且 `session_cases.cpp:71` 的断言在 `setup()` 完整跑完 `begin()`（含两处写入）之后，故任一处调用单独删除/改名都被另一处同值覆盖掩盖；仅当两处同时错或 `deviceName_` 派生本身错时才变红。对比同组字段 `tx_power_dbm`（`BLE.h:51` 哨兵 127→断言 ==0）与 `advertised_tx_power`（仅 `setTxPower` 写）不可掩盖，此残留仅限广播名的两个写入点，不影响派生正确性判定。
- 建议：stub 拆两字段（如 `ble_device_name` / `advertised_name`）或在 `begin()` 与 advertising 配置间快照/清零后分别断言；范围外可选，不阻断本轮。

## 结论

- 前轮 finding 复核：
    - `t0144_test_f0001`（important）：接受遗留处置。Round 1 后真板证据已入 `evidence/` 且本轮独立核盘：烧录四段 `Hash of data verified`（`evidence/flash_4m_generic.log:26,34,71,108`，应用 759472B 写 `0x10000`/`0x200000`；跟进轮 `evidence/flash_4m_followup.log:31,39,76,113` 同样四段 verified）、广播 `AI Fei-5B1249` 配 `tx=0`/`1812`（`evidence/ble_scan_after_reset.txt:4` 起 106 行命中）、回滚 `Hash of data verified`（`evidence/rollback.log:296`）后扫描恢复旧名（`evidence/ble_scan_after_rollback.txt`）。正向裸 `hello`/`status`/`ota_info` 回执仍未取得（`evidence/ble_handshake_4m.txt:27` `replies=[]`），但用户已于 2026-12-10 明确豁免该项取证（`progress.md:42`「AC-0004 豁免定夺」），且豁免理由经本轮代码核实成立：当前 App 空口令在 `connectPeripheral` 直接拒绝（`standalone_agent_host.kt:291-301`），且发送 `hello $token` 带尾空格（`ble_hid_client.kt:89`）与固件精确 `frame == "hello"`（`control_session.h:59`）冲突，正向回执须待 t0145 App 适配后经 t0152 补证销账。负向拒收（手机旧口令被空口令固件拒）仅有实施记录与未连接截图（`evidence/phone_after_reconnect.png` 显示未连接）而无直接回执日志，此部分计入下方 trust_prior 依赖，不冒充独立复验。
    - `t0144_test_f0002`（minor）：核心已修，残留收窄为本轮 `t0144_test_f0005`（minor）。已核：全栈 `session_cases` 直编生产 `hid_bridge.ino`，在 `setup()` 后断言 `advertised_name == "AI Fei-A1B2C3"`（stub MAC `tests/unit/firmware_stubs/esp_mac.h:15` 派生）、`tx_power_dbm == 0`（哨兵 127 排除未调用假绿）、`advertised_tx_power`（`session_cases.cpp:71-73`，三场景构建参数化运行）；退避窗内抑制断言真实：`pairing_recovers...` 场景在断连同钟点断言 `!ble_sdk::advertising`（`session_cases.cpp:1160`），删 `ble_hid.h:113` 的 `advEarliestMs_` 赋值或 `ble_hid.h:281` 门控即会立即重启广播变红，+600ms 后原阳性断言保留（`:1162-1164`）；stub MAC 退避经独立复算为 367ms，与注释一致。残留仅两处写同一 stub 字段的不可区分性，见 f0005。
    - `t0144_test_f0003`（minor）：已消除。新增 `session_disconnect` 探针模式（`tests/unit/dual_mode_probe.cpp:146-162`）以已授权构造会话喂裸 `hello` 成功后调用 `onDisconnect()`，断言 `link=0` 且第二次裸 `hello` 在不重设标志下被拒（`tests/unit/test_firmware_dual_mode.py:286-292` 整行相等）；与 `session` 模式逐帧 `setLinkAuthorized`（`dual_mode_probe.cpp:136`）不同，disconnect 模式两次 `feed` 间无重置，故删除 `control_session.h:110` 的清零行必变红，不存在逐帧重置掩盖。已授权带杂质用例补齐：`hello junk` 与 `hello `（尾空格）均精确拒收、随后裸 `hello` 通过（`test_firmware_dual_mode.py:265-283`），与生产精确比较语义（`control_session.h:59`）一致。
    - `t0144_test_f0004`（minor）：已消除。本轮新增/修改用例全部改为整行相等断言（含 `release=`/回复 hex/`id=`/`cmd=`/`auth=`/`epoch=`，`test_firmware_dual_mode.py:216-262,274-283,288-292`），不再有 `startswith` 弱断言（文件中 `127-195` 行的 `startswith` 为 Round 1 前既有用例，本轮 diff 未触碰，不扩围）；`test_firmware_flash.py:329-330` 已收紧为 `pytest.raises(argparse.ArgumentTypeError)`。
- 改测方向复核：无「迁就实现」改测。本轮修复均为加严：新增断言、新增探针模式、异常类型收紧；`session_cases.cpp:1162-1164` 的 +600ms 推进保留原阳性断言且新增同钟点阴性断言，属新退避语义的合法适配而非放宽预期。危险模式扫描：测试 diff 新增行无 `.skip`/`.only`/`assert True`/注释掉断言/`type: ignore`，无删测试文件或用例块；删除行仅构造器调用扩展、相对时钟适配与 stub 列表扩展三类（Round 1 已判合法）。
- 本轮新发现：1 条（minor 1：f0005）
- 未进表的提示：处置表格式一项范围外观察——`progress.md:53-54` Round 1 表中 `code_f0001`/`test_f0001` 的 `fix_ref` 混入证据路径，`task.py review-status` 要求 `遗留` 时 `fix_ref` 仅四位 tid，本轮实测该命令以此报错；合并前应把证据引用移至 `rationale` 列、`fix_ref` 仅留 `t0152`（`progress.md` 正文在指纹排除内，不使 PASS 失效）。其余：探针直编生产头文件（`dual_mode_probe.cpp:10` 编 `control_session.h`、`board_identity_probe.cpp` 编 `board_identity.h`），无平行实现冒充覆盖；flash/asset 用例调用生产脚本函数且含精确槽位/超一字节边界。
- 总体判断：独立重跑指令集 `test_firmware_board_identity + test_firmware_dual_mode + test_hid_session_firmware + test_firmware_flash + test_firmware_asset_sync + test_firmware_usb_touch + test_firmware_ble_touch = 196 passed`（单文件 4/39/87/9/9/19/29）。前轮 important f0001 经真板证据 + 用户豁免 + t0152 遗留闭环，f0003/f0004 已消除，f0002 核心修复仅残留 minor f0005；无未解决 critical/important，AC 全数判定成立。
- 系统性 follow-up：`t0152`（已登记 draft，承接 AC-0004 正向握手补证；其 `task.md:5-6` 已含启动自检/广播名/扫描/裸 hello/`ota_info` 全项），无新增建议标题。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。重跑 196 例含 flash/asset 9+9 通过（4M 槽位精确放行/超限拒绝、无 model 布局、preserve-nvs）；独立核盘上 `unified_4m` 应用 759472B < 单槽 2031616B、merged 恰 4194304B，16M `unified` merged 16777216B 且含 `srmodels.bin`。
- AC-0002：TICK-VALID，re_verified。重跑 `test_firmware_board_identity.py` 4 例通过（探针直编生产 `board_identity.h`：六位大写尾缀、空/零/截断/非法 MAC 回退 `AI Fei-000000`、不同 MAC 不同名及 0..600ms 内可复现退避）；全栈层 `session_cases.cpp:71-73,1160-1164` 另钉派生名/`tx_power_dbm==0`/`advertised_tx_power`/367ms 退避窗抑制（两写入点不可区分性残留见 f0005 minor）。
- AC-0003：TICK-VALID，re_verified。重跑 `test_firmware_dual_mode.py` 39 例通过：空口令已授权裸 `hello` 精确回 `ok hello` 且 `status`/`tap` 以 `command` 已认证返回、未授权裸 `hello` 与后续命令拒绝、非空口令空/错口令拒绝且正确口令通过、`hello junk`/`hello ` 已授权仍拒、断连清 `link_authorized` 后裸 `hello` 再拒（探针直编生产 `control_session.h`）。
- AC-0004：TICK-VALID，trust_prior。烧录/广播/回滚三项由 `evidence/` 日志独立核盘（四段 Hash verified、`AI Fei-5B1249`+`tx=0` 广播、回滚 Hash verified 后旧名恢复），正向 `hello`/`status`/`ota_info` 回执与手机侧负向拒收依赖 `progress.md:42` 用户豁免定夺及实施记录、该豁免理由经 App 代码核实成立（空口令拒绝连接、`hello ` 尾空格与固件精确匹配冲突），补证义务已转 `t0152`。
- AC-0005：TICK-VALID，re_verified。独立核 `docs/guides/factory_board.md:18,35-60,63-66,73,86-89` 完整含单槽上限、备份/verify-backup/flash/verify-flash/回读/rollback、sync 头部与 SHA-256 校验、QR 标准 MAC 格式与尾号标签、产测后 `unpair` 与 `ble_paired=false` 出厂检查，与分区表及 `--flash-size` CLI 一致。

coverage = 4 / 5

verdict: PASS

## Round 3 (2026-12-10T02:46:34+08:00)

reviewed_scope: f029bbd632c01d69

## Findings

无本轮新发现（`t0144_test_f0006` 起未使用）。

## 结论

- 前轮 finding 复核：
    - `t0144_test_f0005`（minor）：已消除，完全修复。已独立核当前盘上三处接线：stub 字段已拆分且各有唯一写者——`advertised_name` 仅 `BLEAdvertising::setName` 写（`tests/unit/hid_session/BLE.h:221`，默认空串 `:50`），`begin_name`/`begun` 仅 `BLE.begin` 写（`BLE.h:252`，默认空串/false `:51-52`，且不再写 `advertised_name`）；全仓 hid_session 内无其他写者（grep `advertised_name|begin_name|begun` 仅上述两写点与三断言）。生产侧两调用点亦唯一（grep `src/firmware/hid_bridge`：`BLE.begin(deviceName_.c_str())` 于 `ble_hid.h:35`、`advertising.setName(deviceName_.c_str())` 于 `ble_hid.h:238`）。变异推演：① 删除 `:238` 的 `advertising.setName()` → `advertised_name` 保持空串（`begin()` 只写独立字段无法掩盖）→ `session_cases.cpp:71` 的 `CHECK(advertised_name == "AI Fei-A1B2C3")` 变红；② 删除 `:35` 的 `BLE.begin()` 调用（或把其参数改回旧名）→ `begun=false`/`begin_name=""`（或旧名，`setName` 写独立字段无法掩盖）→ `session_cases.cpp:72-73` 的 `CHECK(begun)`、`CHECK(begin_name == "AI Fei-A1B2C3")` 变红。stub MAC（`tests/unit/firmware_stubs/esp_mac.h` 24:6F:28:A1:B2:C3）派生值与断言一致；`begun=false` 默认值与既有 `tx_power_dbm=127` 哨兵同构，排除未调用假绿。f0005 建议的拆字段方案已原样落地，无换形式弱化。
    - `t0144_test_f0001`（important）：维持 Round 2 处置不变（真板证据 + 用户豁免 + `t0152` 承接正向回执补证），本轮 delta 未触及该 AC 与 `evidence/`，不重复立案。
    - `t0144_test_f0002`：核心已修状态维持；其广播名残留部分即 f0005，本轮已消除。
    - `t0144_test_f0003`/`t0144_test_f0004`（minor）：Round 2 已消除，本轮 delta（仅 `BLE.h` stub 与 `session_cases.cpp` 两断言）未触及探针/flash 相关文件，状态维持。
- 改测方向复核：无「迁就实现」改测。本轮 delta 为纯加严：stub 拆分写入字段 + 新增 `begun`/`begin_name` 两条精确相等断言（`session_cases.cpp:72-73`），无删断言、无预期反转、无弱化（仍为 `==` 全等比较）。危险模式扫描（delta 两文件）：无 `.skip`/`.only`/`assert True`/注释掉断言/`type: ignore`，无删测试文件或用例块。
- 本轮新发现：0 条
- 未进表的提示：独立重跑 `test_hid_session_firmware.py` = 87 passed（139.98s，全栈直编生产 `hid_bridge.ino`，含新增三断言的 `ble_hogp_service_uuid_and_immediate_status_push_on_hid_readiness_change` 场景）+ `test_firmware_board_identity.py` = 4 passed，合计 91 passed，与实施侧自述一致但由本轮独立执行确认，不依赖其结论。未做代码删改变异实跑（reviewer 只读边界），变异结论由上述唯一写者+默认值静态推演得出，链条完整无旁路。除此之外无范围外观察。
- 总体判断：f0005 完全消除，无未解决 critical/important，AC 打勾与 Round 2 一致（AC-0004 维持 `TICK-VALID, trust_prior` 豁免处置），故 PASS。
- 系统性 follow-up：`t0152`（已登记 draft，承接 AC-0004 正向握手补证），无新增建议标题。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。Round 2 重跑 flash/asset 用例通过并独立核盘上镜像尺寸；本轮 delta 未触及构建/分区/flash 路径，结论维持。
- AC-0002：TICK-VALID，re_verified。本轮独立重跑 `test_hid_session_firmware.py` 87 例 + `test_firmware_board_identity.py` 4 例通过；全栈层新增断言（`session_cases.cpp:71-73`）经变异推演确认 `advertising.setName` 与 `BLE.begin` 两处接线删除任一都会变红，f0005 残留已消除。
- AC-0003：TICK-VALID，re_verified。Round 2 重跑 `test_firmware_dual_mode.py` 39 例通过（空口令双分支、带杂质拒绝、断连清标志）；本轮 delta 未触及 `control_session` 与探针，结论维持。
- AC-0004：TICK-VALID，trust_prior。维持 Round 2 判定：烧录/广播/回滚由 `evidence/` 日志核盘，正向 `hello`/`status`/`ota_info` 回执依赖用户豁免定夺（`progress.md`）与 App 代码核实，补证义务转 `t0152`；本轮 delta 未触及真板证据，`task.md:34` 打勾未变。
- AC-0005：TICK-VALID，re_verified。Round 2 独立核 `docs/guides/factory_board.md` 全项完整且与实现一致；本轮 delta 未触及该文档，结论维持。

coverage = 4 / 5

verdict: PASS
