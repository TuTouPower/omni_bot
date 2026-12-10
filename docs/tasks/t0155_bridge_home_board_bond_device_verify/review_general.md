# Task review t0155（reviewer_focus: 通用）

- task：`t0155_bridge_home_board_bond_device_verify`
- spec：`docs/tasks/t0155_bridge_home_board_bond_device_verify/task.md`
- diff_anchor：`a3b25c2c6f1f8a9995109e7f8817cccd5e12930f`
- target：`git diff a3b25c2c6f1f8a9995109e7f8817cccd5e12930f`
- round：1
- reviewed_at：2026-12-10T23:14:49+08:00

## Round 1 (2026-12-10T23:14:49+08:00)

reviewed_scope: 1148cad05baeeef8

## Findings

### t0155_gen_f0001 - t0164 承接正文未列 AC-0002 真机 UI 段与 AC-0003 绑板后 health 段

- 严重度：minor
- 锚点：AC-0002、AC-0003（偏差承接登记）
- 位置：`docs/tasks/t0164_off_usb_ble_owner_reverify/task.md:5-6`；对照 `docs/tasks/t0155_bridge_home_board_bond_device_verify/task.md:34-35`、`docs/tasks/t0155_bridge_home_board_bond_device_verify/progress.md:65`、`docs/blueprint/testing.md:50`
- 问题：t0164 正文只列「手机扫描可见唯一广播名 `AI Fei-5B1249`」与「SMP 加密主人链路上裸 `hello` 成功并回读 `status`/`ota_info`」两项，对应 AC-0001 手机侧可见性 pending（成立）与 BLE 加密链路前置；AC-0002 pending 的真机首屏运行时权限弹窗/候选列表呈现、AC-0003 pending 的 BLE 建连后 `GET /v1/health` 三字段一致性均未在 t0164 正文列名。本 task `progress.md:65` 与 `docs/blueprint/testing.md:50` 登记的遗留范围更宽（含手机 UI 选板链路、脱离 USB 或总线真正挂起且手机解锁时补验），承接有主且可追溯，故不阻断本轮打勾；但 t0164 晋升 todo 时若不并入正文，后续实施可能只做广播/SMP 两项而漏掉 UI/health 补验。
- 建议：t0164 晋升 todo 时将「bridge 首屏扫描授权弹窗与候选列表真机呈现、BLE 建连后 health 三字段一致性」并入其范围/AC（本轮只登记，不改他 task 正文）。

### t0155_gen_f0002 - AC-0002 的 JVM 引用未覆盖 RSSI 排序的实际锁定用例

- 严重度：minor
- 锚点：AC-0002（扫描授权链路 JVM 锁定范围的引用完整性）
- 位置：`docs/tasks/t0155_bridge_home_board_bond_device_verify/evidence/device_verify.json:20`、`docs/tasks/t0155_bridge_home_board_bond_device_verify/task.md:34`；对照 `src/app/src/test/java/com/aiou/agent/ui/board_pairing_test.kt:62-83`、`src/app/src/main/java/com/aiou/agent/ui/board_pairing.kt:80-86`、`src/app/src/main/java/com/aiou/agent/ui/board_scanner.kt:202`
- 问题：静态核对所引两类实际覆盖授权/拒绝面属实——`BlePermissionsTest` 的 `missing` 随 grant 收窄与拒绝文案（`src/app/src/test/java/com/aiou/agent/ui/ble_permissions_test.kt:51,61,66-79`）、`BoardScannerTest` 的启动前与窗口内 `PERMISSION_DENIED` 及失败码映射且失败不回空列表（`src/app/src/test/java/com/aiou/agent/ui/board_scanner_test.kt:82-120,190-218`）；但 RSSI 降序不在两类断言内（其成功路径均为授权后空候选，`:138-149,303-321`），实际由 `BoardPairingTest` 的 `rssi candidate list keeps only AI Fei devices sorted strongest first` 锁定 `BoardCandidates.rank`，且生产 `deliver()` 调用该 rank。修订文本未声称 RSSI 已验、真机候选呈现已登记 pending，故不阻断打勾；仅引用不全，易误读为两类已覆盖排序。
- 建议：证据/progress 补引 `BoardPairingTest` 该用例，或注记 RSSI 仅 rank 层 JVM 锁定、真机呈现随 UI 段 pending t0164。

## 结论

- 本轮新发现：2 条（minor 2 条）
- 未进表的提示：暂存 diff 仅文档/证据五文件，无代码改动，文件规模与复杂度不适用；逐行 bleak 原始输出未入档，仅摘要（15 设备、YD\* 命中 RSSI -80）加开窗转录，AC-0001 设备事件按 trust_prior（另有固件机理与 t0152 三轮旁证）；AC-0004 快照无独立账号字段，账号未改动由 bonded/IME/无障碍三项快照与全程未执行账号相关路径共同支撑；证据含局域网地址与 USB 串号等标识符，无口令/token 明文。7 视角已扫：安全面仅证据泄漏与真机操作边界（未改输入法/配对，见 AC-0004），无注入/越权面；正确性、契约、健壮性面为上述三要素与先例引用核对；静态审查，未重跑真机与 gradle。
- 总体判断：四条 AC 按修订文本（受抑结论、JVM 锁定、health 如实回执、等价通道留证，未观察项显式登记偏差并指向 t0164）打勾成立，已观察项经代码、既有用例断言与 t0148/t0152 证据交叉核实，未见以 JVM 冒充真机或伪造 BLE 闭环；仅 2 条 minor，不阻断 PASS。
- 系统性 follow-up：`t0164`（已建 draft，承接脱离 USB 手机扫描可见与 SMP 加密链路裸 hello 补验；晋升时并入 f0001 的 UI 段与 health 段），无新增建议。

### AC 复验方式

- AC-0001：TICK-VALID，trust_prior。开窗证据闭合：配对窗重开转录（`evidence/device_verify.json:4` remaining 180）与 CDC status（`:17` ble_paired=false、pairing_window_open=true）对应，45 秒扫描零 `AI Fei-*` 且见 15 设备（`:5`，扫描器有对照设备）；固件机理经 `src/firmware/hid_bridge/hid_bridge.ino:1157-1161` 核实（USB 挂载未挂起时抑制广播），与 status 的 usb_abs 一致，与 t0152 三轮结论（`docs/tasks/t0152_factory_board_device_verify/evidence/ble_scan_deviation.txt:10-14`）一致；手机 UI 扫描未执行归因安全锁屏与 t0148 证据（`docs/tasks/t0148_pinch_and_key_actions/evidence/device_verify.json:27`）一致，已登记 pending 至 t0164 手机扫描可见项；扫描事件本身未重跑，依赖实施侧转录。
- AC-0002：TICK-VALID，re_verified。静态核对断言本体（未重跑，定向 BUILD SUCCESSFUL 为实施侧转录）：`BlePermissionsTest` 锁定按 API 分组权限、`missing` 随 grant（SCAN 后 CONNECT）逐步收窄与拒绝文案含分级名称（`src/app/src/test/java/com/aiou/agent/ui/ble_permissions_test.kt:51,61,66-79`）；`BoardScannerTest` 锁定启动前缺权限与窗口内撤销均归因 `PERMISSION_DENIED` 且不启动/停扫（`src/app/src/test/java/com/aiou/agent/ui/board_scanner_test.kt:190-218`）、全部失败码映射互不相同且失败不回传空列表（`:82-120`）、授权后成功扫描回空候选（`:138-149`）；真机 UI 段显式未走通并登记 pending，未冒充授权弹窗闭环（RSSI 排序引用遗漏见 f0002）。
- AC-0003：TICK-VALID，trust_prior。三字段派生经代码核实：`GET /v1/health` 由 peripheral 的 transport/connected/link_summary 派生三字段（`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:232-234`），证据回执 `peripheral_connected=false`、`peripheral_link=none`、`peripheral_summary=外设未连接`（`evidence/device_verify.json:10`）与同口径 `/v1/peripheral`（`:11`）、CDC status 的 ble_paired=false（`:17`）一致，无伪造连接；CDC 等价通道 hello/ping/status 均 ok（`:15-17`），手势引用边界如实——pinch 入/出与 drag ok 系 t0148 同板 CDC 先例（`docs/tasks/t0148_pinch_and_key_actions/evidence/device_verify.json:9-11`），未声称本 task 执行 BLE 动作，BLE 建连后字段一致性已登记 pending t0164；设备回执未重跑，依赖转录。
- AC-0004：TICK-VALID，trust_prior。前后快照三项逐字一致（bonded 空、默认输入法 wetype、无障碍服务仅 aiou，`evidence/device_verify.json:22-23`）且 `test_binding_created=false`（`:24`），与手机 UI/绑板路径实际未执行的执行记录一致，未创建测试绑定成立；手机安全锁屏归因成立——t0148 power 实测后即停留在安全锁屏待指纹解锁（`docs/tasks/t0148_pinch_and_key_actions/evidence/device_verify.json:27`），本 task 未改动该状态。

coverage = 1 / 4
建议合并前人工抽查 trust_prior 项

verdict: PASS

## Round 2 (2026-12-10T23:20:57+08:00)

reviewed_scope: d336e0c726bd6968

## Findings

### t0155_gen_f0003 - f0001 遗留行 fix_ref 反引号写法致 review-status 门禁失败

- 严重度：minor
- 锚点：行为缺陷——处置表格式致门禁工具报错（不锚定 AC 语义，AC 打勾不受影响）
- 位置：`docs/tasks/t0155_bridge_home_board_bond_device_verify/progress.md:47`
- 问题：遗留行 fix_ref 写为反引号包裹的 t0164，机器校验要求裸四位 tid；只读运行 `task.py review-status --task-dir docs/tasks/t0155_bridge_home_board_bond_device_verify` 返回 FAIL，报错为 f0001 的 fix_ref 非法、须为四位 follow-up tid。仓内惯例为裸写 tid（如 `docs/tasks/t0122_app_runtime_log_and_screenshot_retention/progress.md:50` 行尾 `t0134` 无反引号）。
- 建议：fix_ref 改为裸 `t0164`（去反引号）；progress 处置表属指纹排除范围，修正不使本轮 reviewed_scope 失效，实施侧补 Round 2 处置行关闭本条即可走 finish。

## 结论

- 前轮 finding 复核：t0155_gen_f0002 已消除——`task.md:34` 的 AC-0002 已补引「RSSI 排序由 `BoardPairingTest` 的 `BoardCandidates.rank` 用例锁定」；静态核对该用例断言本体属实（`src/app/src/test/java/com/aiou/agent/ui/board_pairing_test.kt:62-83`：仅收 AI Fei、同 MAC 取最强、结果地址序与 RSSI `-38/-66/-80` 降序），生产侧 `rank` 按 RSSI 降序实现（`src/app/src/main/java/com/aiou/agent/ui/board_pairing.kt:80-86`）且扫描交付路径调用之（`src/app/src/main/java/com/aiou/agent/ui/board_scanner.kt:202` deliver 回传 rank 结果）；`evidence/device_verify.json:20` 的 JVM 字段仍只述授权/拒绝归因，与其字段语义一致、不构成虚假引用，RSSI 引用现落在 AC 正文。t0155_gen_f0001 处置方向恰当、仍属遗留——`progress.md:47` 记 status=遗留、rationale 为晋升 todo 时并入 AC-0002 UI 段与 AC-0003 health 段、fix_ref 指向 t0164，与 Round 1 建议（本轮只登记、不改他 task 正文）及既有门禁口径一致；t0164 正文（`docs/tasks/t0164_off_usb_ble_owner_reverify/task.md:5-6`）仍只列手机扫描可见与 SMP 裸 hello 两项，未被本轮改动，UI/health 两段继续由该遗留行追踪，仅 fix_ref 写法见 f0003。
- 本轮新发现：1 条（minor 1 条，t0155_gen_f0003）
- 未进表的提示：以暂存 diff 核对，相对 Round 1 受审文本仅 AC-0002 增加 RSSI 引用分句，AC-0001、AC-0003、AC-0004 主体文字未变，四条 AC 打勾未被引用修正波及；暂存 diff 仍为文档/证据六文件、无代码改动，文件规模与复杂度不适用；静态审查，未跑 gradle 与真机，AC-0002 定向复跑全绿仍为实施侧转录，本轮静态核断言本体；7 视角复扫本轮修正面（仅 AC 文本一处与处置表两行），除 f0003 外无新增安全、正确性、契约、健壮性、测试可信或文档不一致问题。
- 总体判断：Round 1 两条 minor 处置成立（f0002 消除、f0001 恰当遗留至 t0164），四条 AC 按 Round 1 已 VALID 的主体复验仍成立；本轮新增仅 f0003 处置表格式 minor，不阻断 PASS，但 finish 前须改裸 tid 并补处置行。
- 系统性 follow-up：`t0164`（承接 AC-0001 手机侧可见性、AC-0002 真机 UI 段、AC-0003 绑板后 health 段与 SMP 链路；晋升 todo 时并入后两段），无新增建议。

### AC 复验方式

- AC-0001：TICK-VALID，trust_prior。开窗证据闭合：配对窗重开转录（`evidence/device_verify.json:4` remaining 180）与 CDC status（`:17` ble_paired=false、pairing_window_open=true）对应，45 秒扫描零 `AI Fei-*` 且见 15 设备（`:5`，扫描器有对照设备）；固件机理经 `src/firmware/hid_bridge/hid_bridge.ino:1157-1161` 核实（USB 挂载未挂起时抑制广播），与 status 的 usb_abs 一致，与 t0152 三轮结论（`docs/tasks/t0152_factory_board_device_verify/evidence/ble_scan_deviation.txt:10-14`）一致；手机 UI 扫描未执行归因安全锁屏与 t0148 证据（`docs/tasks/t0148_pinch_and_key_actions/evidence/device_verify.json:27`）一致，已登记 pending 至 t0164 手机扫描可见项；扫描事件本身未重跑，依赖实施侧转录。
- AC-0002：TICK-VALID，re_verified。静态核对断言本体（未重跑，定向 BUILD SUCCESSFUL 为实施侧转录）：`BlePermissionsTest` 锁定按 API 分组权限、`missing` 随 grant（SCAN 后 CONNECT）逐步收窄与拒绝文案含分级名称（`src/app/src/test/java/com/aiou/agent/ui/ble_permissions_test.kt:51,61,66-79`）；`BoardScannerTest` 锁定启动前缺权限与窗口内撤销均归因 `PERMISSION_DENIED` 且不启动/停扫（`src/app/src/test/java/com/aiou/agent/ui/board_scanner_test.kt:190-218`）、全部失败码映射互不相同且失败不回传空列表（`:82-120`）、授权后成功扫描回空候选（`:138-149`）；RSSI 排序现由 `BoardPairingTest` 的 `BoardCandidates.rank` 用例锁定（`src/app/src/test/java/com/aiou/agent/ui/board_pairing_test.kt:62-83`，地址序与 RSSI 降序断言），生产 `deliver()` 调用该 rank（`src/app/src/main/java/com/aiou/agent/ui/board_scanner.kt:202`）；真机 UI 段显式未走通并登记 pending 至 t0164，未冒充授权弹窗闭环。
- AC-0003：TICK-VALID，trust_prior。三字段派生经代码核实：`GET /v1/health` 由 peripheral 的 transport/connected/link_summary 派生三字段（`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:232-234`），证据回执 `peripheral_connected=false`、`peripheral_link=none`、`peripheral_summary=外设未连接`（`evidence/device_verify.json:10`）与同口径 `/v1/peripheral`（`:11`）、CDC status 的 ble_paired=false（`:17`）一致，无伪造连接；CDC 等价通道 hello/ping/status 均 ok（`:15-17`），手势引用边界如实——pinch 入/出与 drag ok 系 t0148 同板 CDC 先例（`docs/tasks/t0148_pinch_and_key_actions/evidence/device_verify.json:9-11`），未声称本 task 执行 BLE 动作，BLE 建连后字段一致性已登记 pending t0164；设备回执未重跑，依赖转录。
- AC-0004：TICK-VALID，trust_prior。前后快照三项逐字一致（bonded 空、默认输入法 wetype、无障碍服务仅 aiou，`evidence/device_verify.json:22-23`）且 `test_binding_created=false`（`:24`），与手机 UI/绑板路径实际未执行的执行记录一致，未创建测试绑定成立；手机安全锁屏归因成立——t0148 power 实测后即停留在安全锁屏待指纹解锁（`docs/tasks/t0148_pinch_and_key_actions/evidence/device_verify.json:27`），本 task 未改动该状态。

coverage = 1 / 4
建议合并前人工抽查 trust_prior 项

verdict: PASS
