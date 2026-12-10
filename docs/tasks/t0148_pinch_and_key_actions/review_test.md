# Task review t0148（reviewer_focus: 测试）

- task：`t0148_pinch_and_key_actions`
- spec：`docs/tasks/t0148_pinch_and_key_actions/task.md`
- diff_anchor：`86dd9cfa094e7f98517325a9fddd7076ef1ab3cb`
- target：`git diff 86dd9cfa094e7f98517325a9fddd7076ef1ab3cb`（暂存 diff）
- round：1
- reviewed_at：2026-12-10T22:45:01+08:00

## Round 1 (2026-12-10T22:45:01+08:00)

reviewed_scope: 9e8a11f34da5d4a6

### Findings

#### t0148_test_f0001 - 13 字节报告格式全量迁移未完成，USB 触控旧套件仍按 7 字节/56 位旧语义断言

- 严重度：important
- 锚点：AC-0001（固件宿主单测覆盖面与既有套件零回归证据面）
- 位置：`tests/unit/test_firmware_usb_touch.py:78-79`、`tests/unit/test_firmware_usb_touch.py:211`；对照生产 `src/firmware/hid_bridge/abs_mouse.h:29-38`
- 问题：本轮生产触控报告已由单槽 7 字节扩为双槽 MT-B 13 字节（slot0/slot1 各 Tip/Id/X/Y，Contact Count 移至 byte 12，count=活跃触点数，单触抬起为 0），`tests/unit/hid_session/BLE.h:72,165` 与 `tests/unit/hid_session/arduino_stubs.h:368` 的桩长度已更新，但 `test_firmware_usb_touch.py` 未在 diff 内迁移：`parse_touch_report` 仍断言 `len(data)==7` 并按 `<BBHHB` 解包（count 取 byte 6，新布局 byte 6 为 slot1 flags），描述符测试仍断言 Report 10 输入位宽合计 `==56`（新双槽应为 104）。该文件由日常门禁全量 `pytest tests/unit` 纳入，静态按字节布局推导其触控解码与描述符用例必失败，与 AC-0001 打勾所称宿主覆盖面完整、全绿不符；新 pinch 用例本身有效不能抵消旧套件未迁移。
- 建议：按新 MT-B 双槽规格就地迁移该文件（非迁就实现输出，期望值由双槽布局独立推导）：解码改 13 字节双槽字段、count 取 byte 12、Report 10 位宽期望 104、单触 down/up count 期望 1/0 与既有帧期望对齐，并保留原 tap/swipe/hold/bounds 场景断言强度；改测归因须在 progress 处置表写明「报告格式规格变更」。

#### t0148_test_f0002 - 未知契约清单仍挂 UNVERIFIED-SPIKE，BLE 双触点 ROM 识别率未关闭即打勾 AC-0004

- 严重度：important
- 锚点：AC-0004（[deploy] 真机手势识别外部契约）
- 位置：`docs/tasks/t0148_pinch_and_key_actions/task.md:71`（未知契约清单仍为 UNVERIFIED-SPIKE）；对照 `docs/tasks/t0148_pinch_and_key_actions/task.md:36` AC-0004 修订文本、`evidence/device_verify.json:28` 偏差登记与 `docs/tasks/t0164_off_usb_ble_owner_reverify/task.md` 承接内容
- 问题：AC-0004 修订文本与证据转录本身一致（板端 CDC pinch 入/出、drag 回 ok 与 ota_info valid，手机五键回读/前台/通知栏/锁屏均有据，testapp 画板观察未冒充已观察、已承接 t0164），但未知契约清单中「BLE HOGP 双触点分帧/同帧上报在目标 ROM ScaleGestureDetector 识别率」仍以 UNVERIFIED-SPIKE 原样保留，未改写为结论+验证方式或明确转承接关闭。按本轮评审规则，清单仍含该标记即为门禁未完成、当前实现无法证明相关外部契约，最低 important；该标记不关闭则 AC-0004 打勾在本轮不成立（其余证据口径问题见结论段，未据此另出 finding）。
- 建议：实施侧将该条改写为结论形态：本 wiring 下不可达的原因、已观察替代证据（真板 CDC 回执+宿主探针报告序列）、未观察项承接 t0164 的脱离 USB 补验范围，删除 UNVERIFIED-SPIKE 标记本身，与 AC-0004 修订文本保持单一口径。

### 结论

- 改测方向复核：无「迁就实现」的改测。既有测试修改仅两处：`atomic_guard_policy_test.kt:20-22,136` 为新 AgentAction 子类扩效应分类集合，与生产 fail-safe 分类（`risk_guard.kt:65-75` 非效应白名单、其余一律效应）同源，属规格新增子类后的合法同步，非就地改旧期望迁就输出；`api_full_surface_test.kt` 的 SurfaceRuntime 新增 executeResult 字段默认仍回成功，仅为新用例注入类型化失败留位。桩 7→13 属报告格式规格变更，新增 pinch 期望坐标由参数独立推导（如中心 16384±2000 起止），非抄录实现回显。
- 危险模式扫描：新增/修改测试无恒真断言、无删/反转 expect、无注释断言、无 skip/only、无阈值掩盖；mock 仅位于系统边界（HidTransport、globalActionPerformer、volumeStepper、SurfaceRuntime 接口），被测的 PointerExecutor、PeripheralActuator、OpenApiController 与固件生产代码均真实触达（`tests/unit/hid_session/session_cases.cpp:2` 直接 include 生产 hid_bridge.ino，`tests/unit/test_firmware_sketch.py:34-54` 编译生产 ino 后驱动）。
- AC-0001 固件面复核（除 f0001 外）：`session_cases.cpp:388` dual_pinch_ble_abs_and_bounds 断言 BLE pinch-out 首/末帧双 Tip+count=2、X 对称和=32768 与间距 4000→10000、pinch-in 收窄、边缘钳制落 0、lift 双 Tip 归零，及四类非法参数解析拒绝；`session_cases.cpp:441` reset 中途打断双触点并回 gesture interrupted；`session_cases.cpp:471` ble_rel 下 pinch/drag 均回明确错误且 sent 与 touch_reports 零增长；`session_cases.cpp:489` drag 全程 Tip=1 不抬指、单调移动至终点后 lift；`session_cases.cpp:525` USB pinch/drag 终点坐标与释放；`test_firmware_sketch.py:116-129` pinch_usb 对 13 字节帧逐字段解码双触点对称起末与 lift；`test_firmware_sketch.py:132-145` drag_usb 中间帧 Tip 恒 1。以上新用例可信，问题仅在旧 usb_touch 套件未全量迁移（f0001）。
- AC-0002 JVM 面复核：`pinch_drag_executor_test.kt:66` 双 abs 路径 exact 下发串（含 in_mode 前缀与对称间距/时长）、`:77` ble_rel 类型化拒绝零 pinch 下发、`:89/:173` 旧固件 unknown command 映射不支持、`:100` 非法 magnitude 发送前拒绝、`:112` double_tap 双路径两次点击与间隔保真、`:128` 间隔内急停只发一次点击、`:150` abs drag 单条下发、`:160` rel drag press→移动→仅末尾一次 release；`api_full_surface_test.kt:398` 参数边界（direction/magnitude/坐标/interval/hold/duration/缺参/方法）与 ACTION_UNSUPPORTED→409 映射；`peripheral_key_actions_test.kt:127` targetsAnyRegion 中心/线段命中与 isAllowedOnSelfApp 对新动作拒绝（生产分支见 `action_guardrails.kt:345-360`）。执行器、API、护栏三层断言均经生产逻辑，非 mock 被测对象。
- AC-0003 五键面复核：`peripheral_key_actions_test.kt:63` recents/notifications/power 按 AccessibilityService 全局动作常量精确分派、`:82` 全局动作拒绝回 EXECUTION_FAILED、`:91` volume_up/down 按回读三元组精确回执、`:104` 音量服务不可用类型化失败；`api_full_surface_test.kt:456` 五项 combo 路由转发逐项核对。生产装配静态核实：`standalone_agent_host.kt` 两处 PeripheralActuator 均接 stepMediaVolume，globalActionPerformer 缺省走 AiOuAccessibilityService 实例。既有 tap/swipe/home 等 JVM 测试在 diff 内无删除、无弱化（静态面）；全量门禁运行结果本轮未复跑（静态审查禁令），运行绿以实施侧另行门禁回填为准，不在本轴谎称已跑。
- AC-0004 证据面复核（除 f0002 外）：`evidence/device_verify.json:20-24` 五键回执与 AC 修订文本逐项一致（音量 30->34->30、recents 前台切 QuickstepLauncher、通知栏展开、power Awake->Dozing 后 WAKEUP 恢复 Awake），`:8-11` CDC pinch 入/出与 drag 回 ok、ota_info valid，`:28` 偏差登记与 t0164 承接内容双向对应，无未观察冒充已观察。deploy 项无法独立复验，按 trust_prior 披露。
- 本轮新发现：2 条（important：t0148_test_f0001、t0148_test_f0002）
- 未进表的提示：可选覆盖扩展（不阻断）——pinch 中途断连/路径切换专用场景、rel drag 驻留期急停、BLE pinch 的 Y 坐标逐帧断言目前由 reset 中断同分支、通用 hold 断连/热切换用例与 double_tap 急停共用机制间接覆盖，如需直达可后续补直达用例。
- 总体判断：新用例本身可信且触达生产逻辑，但旧 USB 触控套件全量迁移缺失（f0001）与 UNVERIFIED-SPIKE 未关闭（f0002）均为未解决 important，本轮 FAIL；本轮为静态审查，未运行 gradle/pytest。
- 系统性 follow-up：无新建议；testapp 手势观察既有承接为 t0164。

### AC 复验方式

- AC-0001：TICK-VOID，re_verified。pinch 新宿主用例（BLE 对称/钳制/reset 中断/ble_rel 拒绝、USB 13 字节帧解码、drag 不抬指）静态核实有效，但 test_firmware_usb_touch.py 未迁移至 13 字节双槽语义（len==7、56 位），完整交付的固件宿主覆盖面不成立。
- AC-0002：TICK-VALID，re_verified。静态核实 PointerExecutor 双路径下发、ble_rel/旧固件/非法幅度拒绝、双击间隔与急停、rel drag 不抬指，API 参数边界与 409 映射，护栏区域/自应用判定，断言均落生产逻辑。
- AC-0003：TICK-VALID，re_verified。静态核实五键经假 performer/stepper 在生产 PeripheralActuator 内精确分派与类型化失败、API 逐项转发；既有 JVM 用例无删改弱化，全量运行绿待实施侧门禁回填，本轴未复跑。
- AC-0004：TICK-VOID，trust_prior。依赖 evidence/device_verify.json 转录与 AC 修订文本一致、testapp 偏差承接 t0164 无冒充，但未知契约清单仍挂 UNVERIFIED-SPIKE 未关闭，打勾本轮不成立。

coverage = 3 / 4

verdict: FAIL

## Round 2 (2026-12-10T22:53:36+08:00)

reviewed_scope: 44302c7d1bec2ea5

### Findings

#### t0148_test_f0003 - BLE 描述符第二 Finger 的 Digitizers 页重置无宿主断言（USB 侧已覆盖）

- 严重度：minor
- 锚点：AC-0001（`ble_abs` 描述符覆盖面；帧级报告断言与真机识别承接 t0164 已在，故不阻断）
- 位置：`src/firmware/hid_bridge/ble_hid.h:203-204`（第二 Finger 前 `Usage Page (Digitizers)` 重置）；`tests/unit/hid_session/BLE.h:236-238` 桩已捕获 `report_map_bytes` 但无 scenario 断言其内容（全仓仅 `BLE.h:68,237` 两处出现）；对照 USB 侧 `tests/unit/test_firmware_usb_touch.py:209-211` 已断言 `(0x0D,0x42)` 与 `(0x0D,0x51)` 各出现 2 次
- 问题：Round 2 描述符修复同时落在 USB 与 BLE 两份描述符，USB 侧有双页计数断言守护，BLE 侧无等价断言；若 BLE 第二 Finger 的页重置被误删，宿主套件仍全绿（`session_cases.cpp:388` 的 BLE pinch 场景只断言 13 字节报告帧，不看描述符字节），错误只能等 t0164 真机观察才暴露。本轮静态核实 BLE 描述符字节本身正确，故仅为覆盖不对称，不构成当前行为缺陷。
- 建议：在任一 BLE session scenario 中对已捕获的 `report_map_bytes` 复用 HID walker 断言，或加一条最小字节级检查：第二 Finger 的 Tip Switch / Contact Identifier 均带 `0x0D` 页且各计 2 次。

### 结论

- 前轮 finding 复核（以暂存 diff/代码为准）：`t0148_test_f0001` 已消除。`tests/unit/test_firmware_usb_touch.py:78-82` 注释写明迁移归因（双槽 MT Protocol B 13 字节、单触 slot1 Tip=0、Contact Count=活跃触点数 1 下/0 全抬），`len==13` + `<BBHHBBHHB` 解包（count 取 byte 12）并返回 `tip2/contact_id2/x2/y2`（`:91-94`）；描述符 `:206-211` 注释写明第二集合页重置原因且 `(0x0D,0x42)`、`(0x0D,0x51)` 计数断言均 `==2`，`:223` 位宽期望改 `104`（双槽各 48 位 + Contact Count 8 位，独立推导）；下行/抬起 count 期望全量对齐新语义：tap `:264-269`、move `:291-296`、hold `:303-308`、未授权释放 `:335-337`、断连打断 `:345-349`、swipe 末帧 `:362`、suspend `:381`、模式切换 `:393` 均为 down=1/up=0，swipe 参数化轨迹已压帧仍断言 count=1（`:428`）。全文件无 `len==7`/`56` 位残留，原 tap/bounds/clamp/hold/suspend/mode-switch/swipe 场景保留原断言强度。`t0148_test_f0002` 已消除。`task.md:71` 未知契约条已关闭改写（删除 `UNVERIFIED-SPIKE`，仅剩 `:67` 规范模板行泛指标记），含结论（USB_ABS 宿主探针逐帧 + 真板 CDC、Contact Count 2→0；BLE_ABS 双 Finger + 13 字节双槽帧、宿主断言对称/钳制/中断释放）、不可达原因（板 USB 挂 Mac 抑制广播）与承接 t0164；`docs/tasks/t0164_off_usb_ble_owner_reverify/task.md:5-6` 双向对应（testapp 画板 pinch/double_tap/drag 实测）。可测试性声明 `task.md:46` 与 AC-0004 `task.md:36` 单一口径一致（五键 API+dumpsys 留证、手势不可达以 CDC 回执+宿主探针替代、承接 t0164），且 `evidence/device_verify.json:5` 注明描述符修复后 Round 2 重建重刷复验 CDC ok，证据未被描述符改动作废。
- 改测方向复核：无「迁就实现」的改测。usb_touch 的期望变化（104 位、双页计数、抬起 count=0）由双槽布局规格独立推导且文件内注释归因，属规格变更后的合法迁移；音量上限为新增用例覆盖新语义（见下），既有音量成功用例期望未动。
- Round 1 VALID 项保护复核：AC-0001 新 pinch 场景未受波及——`session_cases.cpp:388`（BLE 对称/钳制/非法参数）、`:441`（reset 中断双指）、`:471`（ble_rel 拒绝零报告）、`:489`（drag 不抬指）、`:525`（USB pinch/drag）与 `test_firmware_sketch.py` 的 `test_pinch_usb_emits_symmetric_two_contact_reports`、`test_drag_usb_never_lifts_tip_mid_gesture` 均原样在位，描述符修复由 usb_touch 双页断言新增覆盖。AC-0002 执行器/API 未受波及——`pinch_drag_executor_test.kt:66,77,89,100,112,128,150,160,173`（双路径下发、ble_rel/旧固件/非法幅度拒绝、双击间隔与急停、rel drag 末尾单次释放）与 API 参数边界/409 映射/五键转发断言同 Round 1。AC-0003 五键未受波及且上限语义真触达生产——新用例 `peripheral_key_actions_test.kt:104-110` 经 `execute(Key("volume_up"))` 落 `peripheral_actuator.kt:512` → `adjustVolume:543-566`，注入的 `volumeStepper`（测试 `:59`）是 AudioManager 系统边界假实现，`after==before` 分支、类型化失败码与「上限」文案均由生产逻辑产生并被精确断言；既有 `:63` 全局动作分派、`:82` 拒绝、`:91` 回读成功、`:113` 服务不可用用例不变。危险模式扫描本轮增量无恒真断言、无删/反转 expect、无 skip/only、无阈值掩盖。
- 本轮新发现：1 条（minor：t0148_test_f0003）
- 未进表的提示：可选覆盖扩展（不阻断）——usb_touch 解码已返回 `tip2/contact_id2` 但单触用例未断言 slot1 不活跃（`tip2==0`、`contact_id2==1`；slot1 活跃语义已由 sketch/session pinch 场景断言）；音量下限分支（`volume_down` 在下限返回已达下限，生产 `peripheral_actuator.kt:555`）仅上限侧有用例，两侧共用 `after==before` 分支，后续可补对称用例。
- 总体判断：f0001/f0002 均真修，Round 1 VALID 项未被描述符与音量语义改动波及，本轮仅 1 条 minor，PASS。本轮为静态审查，未运行 gradle/pytest，未谎称已跑；全量运行绿以实施侧门禁回填为准。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。静态核实 usb_touch 全量迁移双槽 13 字节/104 位、双页计数与 down=1/up=0 期望（含归因注释），且 BLE/USB pinch 新场景（对称、钳制、reset 中断、ble_rel 拒绝、drag 不抬指）断言均在位并触达生产固件代码。
- AC-0002：TICK-VALID，re_verified。静态核实执行器双路径下发串、类型化拒绝、急停与 rel drag 时序，API 参数边界与错误映射，断言均落生产逻辑，与 Round 1 VALID 口径一致未被本轮改动波及。
- AC-0003：TICK-VALID，re_verified。静态核实五键分派与失败回执，新增音量上限用例经生产 `adjustVolume` 的 `after==before` 分支精确断言类型化失败，既有用例无删改弱化。
- AC-0004：TICK-VALID，trust_prior。依赖 `evidence/device_verify.json`（Round 2 重建后 CDC pinch/drag 复验 ok、五键回读/前台/通知栏/锁屏观察）与 AC-0004 修订、可测试性声明、未知契约关闭三处单一口径一致，testapp 偏差无冒充并承接 t0164。

coverage = 3 / 4

verdict: PASS

## Round 3 (2026-12-10T23:02:12+08:00)

reviewed_scope: 8a1bb80e47b52034

### Findings

本轮无新增 finding（0 条）。`t0148_test_f0003` 已消除，见下「前轮 finding 复核」；不新开 `t0148_test_f0004`。

### 结论

- 前轮 finding 复核（以暂存 diff/代码为准）：`t0148_test_f0001` 仍已消除、未被本轮波及——`tests/unit/test_firmware_usb_touch.py:81` 仍为 13 字节解码，`:209,211` 双 `(0x0D,0x42)`/`(0x0D,0x51)` 计数仍 `==2`，`:223` 位宽仍 `104`；`t0148_test_f0002` 仍已消除、未被本轮波及——`task.md:71` 未知契约关闭条仍在，全文 `UNVERIFIED-*` 仅规范模板行 `task.md:67`；`t0148_test_f0003` 已消除——新增场景 `tests/unit/hid_session/session_cases.cpp:388` `dual_ble_report_map_dual_finger_pages` 经 `tests/unit/test_firmware_ble_touch.py:153` 列入 parametrize 并由 `:164-168` 实际子进程运行（非孤儿场景），其余场景行 `:145-162` 无删改。
- f0003 真断言核实（静态字节推理，本轮未跑 gradle/pytest）：生产链真实可达——场景 `setup()`（`session_cases.cpp:392`，即 `hid_bridge.ino:1030` `setup()`）→ `bleHid.begin`（`hid_bridge.ino:1043`）→ `hid.reportMap(reportMap, sizeof(reportMap))`（`src/firmware/hid_bridge/ble_hid.h:251`）→ 桩 `BLEHidDevice::reportMap` 捕获至 `ble_sdk::report_map_bytes`（`tests/unit/hid_session/BLE.h:236-238`），场景取同一向量（`session_cases.cpp:396`）并以 `CHECK(!map.empty())`（`:397`）作前置（非唯一证据，后随 8 条实质检查）。`findNth`（`:398-407`）为相邻字节对的第 n 次出现定位（查无返回 `-1`）。Digitizers 页设置恰 3 处（`:410-413`：nth0/nth1/nth2 均 `>=0` 且 nth3 `==-1`），与生产描述符三处 `0x05,0x0D` 一一对应：触控应用集合起点（`ble_hid.h:171`）、第二槽重置（`ble_hid.h:203`）、Contact Count 前（`ble_hid.h:232`，其后 `0x09,0x54`）；全映射亦无此对的其他出现（nth3 断言封顶，前置鼠标/消费段仅 `0x05,0x0C`/`0x05,0x01`/`0x05,0x09`，桩内消费宏只展开为单字节 id，见 `tests/unit/hid_session/arduino_stubs.h:203,206`）。Tip Switch 恰 2 处且第二处在第二页重置之后（`:414-416`：nth0 `>=0`、nth1 `>` 第二处 `0x05,0x0D`、nth2 `==-1`），对应生产 `ble_hid.h:177`（槽 0）与 `:206`（槽 1，紧随 `:203` 重置及 `:204-205` Finger 集合）；Contact Identifier 同理（`:417`：nth1 `>` 第二处 `0x05,0x0D`），对应生产 `ble_hid.h:186` 与 `:215`。删除必红：删 `ble_hid.h:203` 后字节序列在 `:202` 的 `0xC0` 后直接接 `:204` 的 `0x09,0x22`，衔接对为 `(0xC0,0x09)`、不新造 `(0x05,0x0D)`，且现行 nth3 `==-1` 已证明别处无相邻对可补救；剩余两处使 nth0 落在 `:171`、nth1 落在 `:232`（Contact Count 页）、nth2 为 `-1`，故 `:412` `CHECK(findNth(0x05,0x0D,2) >= 0)` 必失败（`CHECK` 于 `session_cases.cpp:4-9` 失败即退出 1），且 `:415`（槽 1 Tip `ble_hid.h:206` 在 `:232` 之前，不大于 nth1）与 `:417`（槽 1 Contact Identifier `ble_hid.h:215` 同理）亦各自必红，三重冗余。哨兵安全：digitizers 的 `>=0` 检查（`:410-412`）先于序比较，`-1` 不会被误当大位置放行。
- 改测方向复核：无「迁就实现」的改测。本轮仅新增场景（`session_cases.cpp:388-419`）与一行 parametrize 登记（`test_firmware_ble_touch.py:153`），期望值（`0x0D` 页、`0x42` Tip Switch、`0x51` Contact Identifier、3 次页设置）由 HID 触控集合结构独立推导，非抄录实现输出；既有断言文本无删改、反转或弱化。
- Round 1/2 VALID 项保护复核：新场景纯插入于 `dual_pinch_ble_abs_and_bounds`（`session_cases.cpp:420`）之前，后续 pinch 场景原样在位——BLE 对称/钳制（`:420`）、reset 中断（`:473`）、ble_rel 拒绝（`:503`）、drag 不抬指（`:521`）、USB pinch/drag（`:557`）；AC-0002 执行器面在位（`pinch_drag_executor_test.kt:66,77,89,100,112,128,150,160,173`）；AC-0003 五键面在位（`peripheral_key_actions_test.kt:104` 音量上限用例、`api_full_surface_test.kt:460` 五项 combo 转发）。危险模式扫描（新场景）：无恒真断言（空映射检查仅为前置）、无删/反转 expect、无注释断言、无 skip/only、无阈值掩盖、无条件跳过弱化（8 条 `CHECK` 全部无条件执行）；mock 仅在系统边界（`BLEHidDevice` 桩捕获真实生产描述符字节），被测的描述符数组本身未被 mock。
- 本轮新发现：0 条
- 未进表的提示：可选覆盖扩展（不阻断）——当前为相邻字节对顺序断言而非 HID walker 页面状态解析；对「删除第二槽重置行」已三重冗余必红，但重置行若被前移至槽 0 X/Y 改页（`ble_hid.h:192`）之前，顺序断言仍可通过，后续若描述符结构再变可考虑 walker 复核第二槽 Tip/Contact Identifier 解析页 `==0x0D`。
- 总体判断：`t0148_test_f0003` 真修且删除重置行必红，Round 1/2 已消除项与 VALID 项均未被本轮纯新增测试波及，本轮 PASS。本轮为静态审查，未运行 gradle/pytest，未谎称已跑；全量运行绿以实施侧门禁回填为准。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。静态核实新增 `dual_ble_report_map_dual_finger_pages`（`session_cases.cpp:388-419`）对 BLE 描述符 Digitizers 页恰 3 处、Tip Switch 恰 2 处且第二处在第二槽重置之后、Contact Identifier 第二处同理的断言真实触达生产描述符字节，删重置行三重必红；usb_touch 双槽迁移（`test_firmware_usb_touch.py:81,209,211,223`）与 BLE/USB pinch、reset 中断、ble_rel 拒绝、drag 不抬指场景（`session_cases.cpp:420,473,503,521,557`）仍在位未波及。
- AC-0002：TICK-VALID，re_verified。静态核实 `pinch_drag_executor_test.kt:66,77,89,100,112,128,150,160,173`（双路径下发、ble_rel/旧固件/非法幅度拒绝、双击间隔与急停、rel drag 时序）与 API 参数边界/映射断言仍在位，本轮纯新增固件场景未改动 JVM 面。
- AC-0003：TICK-VALID，re_verified。静态核实五键分派与失败回执（`peripheral_key_actions_test.kt:104` 音量上限等）、API 五项转发（`api_full_surface_test.kt:460`）仍在位，本轮改动未触及。
- AC-0004：TICK-VALID，trust_prior。依赖 `evidence/device_verify.json` 与 AC-0004 修订、可测试性声明、未知契约关闭条（`task.md:36,46,71`）单一口径一致，testapp 偏差无冒充并承接 t0164，本轮测试改动未波及证据面。

coverage = 3 / 4

verdict: PASS

## Round 4 (2026-12-10T23:06:04+08:00)

reviewed_scope: 5130e61352cb8c6a

### Findings

本轮无新增 finding（0 条）。本轮为回退他 task 改动后的范围终核，不新开 `t0148_test_f0004`；若后轮再有 finding，从 `t0148_test_f0004` 续编。

### 结论

- 范围终核（本轮唯一任务，以暂存 diff 为准）：Round 3 双轴 PASS 后，finish 门禁禁止本 task 修改他 task 核心资产，实施侧已回退对 `docs/tasks/t0164_off_usb_ble_owner_reverify/task.md` 的扩展改动。静态核查锚点 `86dd9cfa094e7f98517325a9fddd7076ef1ab3cb` 的暂存 diff（`git diff --cached`，33 files changed）文件清单中 `t0164` 命中数为 0，`git status --short` 无 `t0164_off_usb_ble_owner_reverify/` 条目、无未暂存或未跟踪交付文件；t0148 侧仅保留自身交付。testapp 补验范围改记 `docs/tasks/t0148_pinch_and_key_actions/progress.md:36`「t0164 晋升 todo 时并入该实测范围；本 task 不改他 task 核心资产」，不再经由改他 task task.md 承接，承接口径仍与 `task.md:36,46,71` 一致。
- 前轮已消除项未回退复核：`t0148_test_f0001` 仍消除——`tests/unit/test_firmware_usb_touch.py:81-82` 仍为 13 字节 `<BBHHBBHHB` 解码（count 取 byte 12）、`:209,211` 双 `(0x0D,0x42)`/`(0x0D,0x51)` 计数仍 `==2`、`:223` 位宽仍 `104`。`t0148_test_f0002` 仍消除——`docs/tasks/t0148_pinch_and_key_actions/task.md:71` 未知契约关闭条仍在，全文 `UNVERIFIED-*` 仅规范模板行 `task.md:67`。`t0148_test_f0003` 仍消除——`tests/unit/hid_session/session_cases.cpp:388` `dual_ble_report_map_dual_finger_pages` 仍在，经 `tests/unit/test_firmware_ble_touch.py:153` 列入 parametrize 并由 `:164-168` 子进程运行；其删除重置行必红推理（Round 3）不因本轮回退他 task 文档改动而受影响。
- Round 1/2/3 VALID 项保护复核：固件 pinch 面仍在位（`session_cases.cpp:388,420,503` 及 usb_touch/sketch 场景）；AC-0002 执行器面仍在位（`pinch_drag_executor_test.kt:66,77,89,100,112,128,150,160,173` 双路径下发、类型化拒绝、双击间隔与急停、rel drag 时序）；AC-0003 五键面仍在位（`peripheral_key_actions_test.kt:63,104-110` 分派与音量上限类型化失败、`api_full_surface_test.kt` 五项 combo 转发）。
- 改测方向复核：无。本轮 t0148 测试文件断言无任何增删改；唯一变化为回退他 task 的文档扩展改动（移出暂存 diff），不涉及迁就实现或弱化断言。
- 危险模式扫描：对暂存测试 diff（`tests/` 与 `src/app/src/test/`，相对锚点）扫描 `.skip`/`.only`/`@Ignore`/恒真断言/`eslint-disable`/`@ts-ignore` 无命中；本轮无新增测试代码，前轮已审的 mock 边界与断言强度口径不变。
- 本轮新发现：0 条
- 未进表的提示：无（Round 3 已记的可选 walker 级描述符解析扩展提示不重复；t0164 testapp 补验并入承接已由 t0148 progress 登记，不属本 task 测试交付）
- 总体判断：回退他 task 改动后 t0148 测试交付在新指纹 `5130e61352cb8c6a` 下不变，Round 1–3 已消除项（f0001/f0002/f0003）均未回退、VALID 项均在位，本轮 PASS。本轮为纯静态审查，未运行 gradle/pytest，未谎称已跑；全量运行绿以实施侧门禁回填为准。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。静态核实 f0001/f0003 锚点仍在位（`tests/unit/test_firmware_usb_touch.py:81-82,209,211,223` 双槽 13 字节/104 位迁移；`tests/unit/hid_session/session_cases.cpp:388` BLE 描述符双 Finger 页断言经 `tests/unit/test_firmware_ble_touch.py:153,164-168` 实际运行），pinch 对称/钳制/reset 中断/ble_rel 拒绝/drag 不抬指场景未受本轮回退波及。
- AC-0002：TICK-VALID，re_verified。静态核实 `pinch_drag_executor_test.kt:66,77,89,100,112,128,150,160,173` 与 API 参数边界/映射断言仍在位，本轮仅移出他 task 文档改动、未触 JVM 测试面。
- AC-0003：TICK-VALID，re_verified。静态核实五键分派与失败回执（`peripheral_key_actions_test.kt:63,104-110`）、API 五项转发仍在位，本轮回退未触及。
- AC-0004：TICK-VALID，trust_prior。依赖 `evidence/device_verify.json` 与 AC-0004 修订、可测试性声明、未知契约关闭条（`docs/tasks/t0148_pinch_and_key_actions/task.md:36,46,71`）单一口径一致；testapp 补验承接改由 `progress.md:36` 登记「t0164 晋升 todo 时并入」，无冒充观察，本轮移出 t0164 task.md 改动不影响证据面。

coverage = 3 / 4

verdict: PASS
