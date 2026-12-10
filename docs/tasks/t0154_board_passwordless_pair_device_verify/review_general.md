# Task review t0154（reviewer_focus: 通用）

- task：`t0154_board_passwordless_pair_device_verify`
- spec：`docs/tasks/t0154_board_passwordless_pair_device_verify/task.md`
- diff_anchor：`c5679d9950865ce28fb554627f3da683c9faacd8`
- target：`git diff c5679d9950865ce28fb554627f3da683c9faacd8`
- round：1
- reviewed_at：2026-12-10T23:30:16+08:00

## Round 1 (2026-12-10T23:30:16+08:00)

reviewed_scope: 7d9a43dc64881219

## Findings

### t0154_gen_f0001 - AC-0002「接收器只认请求 MAC 由 BoardPairingController 与 JVM 用例锁定」归因不实

- 严重度：minor
- 锚点：AC-0002（定向正确性口径的 JVM 锁定表述）
- 位置：`docs/tasks/t0154_board_passwordless_pair_device_verify/task.md:35`；对照 `src/app/src/main/java/com/aiou/agent/ui/board_pairing.kt:154-160`、`src/app/src/test/java/com/aiou/agent/ui/board_pairing_test.kt:113-125`、`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:206-222`、`src/app/src/bridge/java/com/aiou/agent/ui/bridge_home_activity.kt:138-145`
- 问题：静态核对三处均不支持该归因。`BoardPairingController.onBondStateChanged`（`board_pairing.kt:155-160`）无 pending 请求 MAC 状态、无比对、无 `AI Fei` 前缀校验，任意合法 MAC 且 `bonded=true` 即回调建连，该方法生产代码零调用（仅测试引用）；`BoardPairingTest`（`board_pairing_test.kt:122-124`）只断言同址 `bonded=true` 建连与 `bonded=false` 返回 false，无错址拒绝用例，全仓测试无 `pendingBondAddress`/广播接收器错址场景。实际定向逻辑在设置页接收器（`AgentSettingsActivity.kt:214-216` 比对 pending 并校验前缀）与 bridge 首屏 `onResume` 的 pending `isBonded` 定向建连（`bridge_home_activity.kt:140-145`），属生产代码存在但无 JVM 错址拒绝锁定。chip-id 派生（`84:c7:bb:5b:12:48`→BT `84:c7:bb:5b:12:49`，`evidence/device_verify.json:20`，与 t0164 的 `AI Fei-5B1249` 尾缀预期一致）与多板未实测登记均属实，故不阻断打勾，仅锁定表述不诚实。
- 建议：AC-0002 与 evidence 改引设置页接收器与 bridge pending 路径，并注明接收器错址拒绝无 JVM 覆盖、多板定向随 t0164 真机补验；或为 `onBondStateChanged` 补错址拒绝断言后再保留原表述。

### t0154_gen_f0002 - 证据拒绝分支 UI 节点名与 Bridge 入口不符

- 严重度：minor
- 锚点：AC-0001（拒绝分支真机段留证的内部一致性）
- 位置：`docs/tasks/t0154_board_passwordless_pair_device_verify/evidence/device_verify.json:9-12`；对照 `src/app/src/bridge/java/com/aiou/agent/ui/bridge_home_activity.kt:61-72,427-429`、`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:176-179`
- 问题：evidence 入口记为 `BridgeHomeActivity`（`:9`），允许分支节点 `tvBridgeActionStatus` 与该页一致（`:11`）；但拒绝分支记回显节点为 `tvConfigStatus`（`:12`），该节点属 standalone 设置页（`AgentSettingsActivity.kt:176-179`），bridge 页永久拒绝回显走 `setActionStatus` 写 `tvBridgeActionStatus`（`bridge_home_activity.kt:71-72,427-429`）。两页文案模板逐字相同（永久拒绝文案含 `scanPermissionLabel()`，bridge 页 `附近设备` 与 evidence 原文一致），不影响拒绝回显本身可信度，仅节点归因与入口记录互相矛盾。
- 建议：改 evidence 节点名为 `tvBridgeActionStatus`，或注明拒绝分支实际触发页。

### t0154_gen_f0003 - t0164 正文未列选板/扫码配对建连与多板定向两段

- 严重度：minor
- 锚点：AC-0001、AC-0002、AC-0003（偏差承接登记）
- 位置：`docs/tasks/t0164_off_usb_ble_owner_reverify/task.md:5-6`；对照 `docs/tasks/t0154_board_passwordless_pair_device_verify/task.md:34-36`、`docs/tasks/t0154_board_passwordless_pair_device_verify/progress.md:67`、`docs/guides/factory_board.md:95`
- 问题：t0164 正文只列「手机扫描可见唯一广播名」与「SMP 加密主人链路裸 hello 回读 status/ota_info」两项；本 task 登记承接的选板/扫码真机 `createBond`→`BOND_BONDED`→自动建连、扫码相机段、多板定向三段未在 t0164 正文列名。本 task `progress.md:67` 与 `factory_board.md:95` 登记范围完整、承接有主可追溯，故不阻断打勾；但 t0164 晋升 todo 时若不并入正文，后续实施可能只做广播/SMP 两项而漏掉配对建连与多板补验。
- 建议：t0164 晋升 todo 时将「脱离 USB 后选板/扫码真机配对建连、扫码相机段、多板定向」并入其范围/AC（本轮只登记，不改他 task 正文）。

## 结论

- 本轮新发现：3 条（minor 3 条）
- 未进表的提示：暂存 diff 仅文档/证据五文件，无代码改动，文件规模与复杂度不适用；范围区「完成系统配对→`BOND_BONDED`→自动建连全链路」字面（`task.md:17`）与修订后 AC-0001 口径存在张力，但修订 AC 已显式登记未执行段、未冒充已观察，建议 finalization 时同步范围措辞；执行中上滑解锁改变瞬时锁屏态，无凭据与设置变更，AC-0004 四项快照不含锁态；证据含 USB 串号与 MAC 等设备标识符，无口令/token 明文；7 视角已扫：安全面仅证据泄漏与真机操作边界，正确性/契约/健壮性面为上述归因核对，测试可信面为 JVM 断言本体核对；静态审查，未跑 gradle 与真机，定向复跑全绿与设备事件均为实施侧转录。
- 总体判断：四条 AC 按修订文本（无人适配口径：真机执行至扫描完成、广播受抑致配对建连未执行、扫码相机段与多板未实测均显式登记并承接 t0164，未观察项未被冒充为已观察）打勾成立；仅 3 条 minor（归因表述、节点名、t0164 正文范围），不阻断 PASS。
- 系统性 follow-up：`t0164`（已建 draft，承接脱离 USB 广播可见性、选板/扫码配对建连、扫码相机段、多板定向与 SMP 加密链路裸 hello；晋升时并入 f0003 三段），无新增建议。

### AC 复验方式

- AC-0001：TICK-VALID，trust_prior。修订文本与 evidence 一致：授权弹窗（`evidence/device_verify.json:10`，同机型同文案见 t0150 先例记录）→允许后 `granted=true`、App 内扫描执行、`tvBridgeActionStatus` 空结果原文与生产字符串逐字一致（`evidence/device_verify.json:11` 对 `src/app/src/bridge/java/com/aiou/agent/ui/bridge_home_activity.kt:356`）；拒绝分支永久拒绝原文与模板一致（节点名见 f0002）；广播受抑（CDC 开窗 45s 零 `AI Fei-*`、见 15 设备，`evidence/device_verify.json:4-6`）致无候选，`createBond`/`BOND_BONDED`/自动建连显式登记未执行（`:13`）未冒充；CDC 裸 `hello` ok 等价留证且 SMP 加密链路缺口显式 deferred（`:16-18`）；配对流程逻辑由 `BoardPairingTest` 同址建连/已绑直连/非法不调栈断言锁定（`board_pairing_test.kt:103-136`）。真机事件未重跑，依赖实施侧转录。
- AC-0002：TICK-VALID，trust_prior。单板 MAC 派生留证内部一致（chip-id `…5B1248`→BT `…5B1249`，`evidence/device_verify.json:20`，与 `t0164` 正文 `AI Fei-5B1249` 预期及 USB 串号尾段互证）；接收器生产逻辑经代码核实存在于设置页接收器（`AgentSettingsActivity.kt:214-216`）与 bridge pending 定向（`bridge_home_activity.kt:140-145`），但「由 `BoardPairingController` 与 JVM 用例锁定」表述不实，见 f0001；多板场景显式登记未实测（`evidence/device_verify.json:20`）承接 t0164，未以单板冒充多板。
- AC-0003：TICK-VALID，re_verified。静态核对断言本体属实（未重跑，双 flavor 复跑绿为实施侧转录）：`BoardPairingTest` 明文 MAC 大小写/分隔符 8 变体（`board_pairing_test.kt:11-24`）、`aiou://` 参数 7 变体（`:27-39`）、非法串 12 例拒绝（`:42-59`）均对 `PairingQrPayload.parse` 结果精确断言，生产解析实现对应（`board_pairing.kt:16-35`）；相机扫码段未实测原因（无 QR 贴纸、无人无法对准）登记于 `evidence/device_verify.json:15`，与上下文区「有意不测」一致，未以选板路径冒充扫码闭环。
- AC-0004：TICK-VALID，trust_prior。前后快照四项逐字一致（bonded 空、IME wetype、无障碍仅 aiou、SCAN `granted=false` 且标志含 USER_FIXED 清除注记，`evidence/device_verify.json:22-23`），`test_binding_created=false`（`:24`）与无候选未执行配对的执行记录自洽，未创建测试绑定成立；设备状态未独立回读，依赖实施侧转录。

coverage = 1 / 4
建议合并前人工抽查 trust_prior 项

verdict: PASS

## Round 2 (2026-12-10T23:36:24+08:00)

reviewed_scope: 937c51d62969ade8

## Findings

### t0154_gen_f0004 - progress 收尾摘要仍称接收器定向逻辑「JVM 锁定」，与更正后 AC-0002 矛盾

- 严重度：minor
- 锚点：AC-0002（定向正确性口径更正后的内部一致性）
- 位置：`docs/tasks/t0154_board_passwordless_pair_device_verify/progress.md:75`；对照 `docs/tasks/t0154_board_passwordless_pair_device_verify/task.md:35`
- 问题：收尾报告结果摘要写「接收器定向逻辑 JVM 锁定」，而更正后的 AC-0002 已明示「错址拒绝分支无 JVM 断言覆盖、由静态审查核对实现」（`task.md:35`），且复核确认 `BoardPairingTest` 无错址拒绝与接收器用例（见下方 f0001 复核）。该残留表述与已更正的契约文本互相矛盾；AC 主体（MAC 派生与多板未实测登记）不受影响，不阻断打勾。
- 建议：`progress.md:75` 改为与 AC-0002 一致的口径（定向逻辑位于设置页接收器与 bridge pending 判定，错址拒绝无 JVM 覆盖、静态核对），删除「JVM 锁定」字样。

## 结论

- 前轮 finding 复核：
    - t0154_gen_f0001：已消除（AC 文本层面）。`task.md:35` 归因已更正为设置页 `AgentSettingsActivity` 的 bond_state 接收器（pending 比对与 `AI Fei` 前缀校验，`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:206-221`，其中 `:214-216`）与 bridge pending 判定（`src/app/src/bridge/java/com/aiou/agent/ui/bridge_home_activity.kt:140-144`），不再引 `BoardPairingController`；错址拒绝无 JVM 覆盖的注记属实——`onBondStateChanged` 本体无 pending 状态与前缀校验（`src/app/src/main/java/com/aiou/agent/ui/board_pairing.kt:155-160`），`BoardPairingTest` 仅同址 `bonded=true` 建连与 `bonded=false` 返回 false 两断言（`src/app/src/test/java/com/aiou/agent/ui/board_pairing_test.kt:122-124`），test/testBridge 两源集检索 `pendingBondAddress`/`bondStateReceiver`/`onBondStateChanged` 仅命中该两行，无错址拒绝用例。AC-0002 主体（chip-id MAC 派生留证 `evidence/device_verify.json:20`、多板未实测承接 t0164）未变。仅 `progress.md:75` 残留旧表述，另立 f0004。
    - t0154_gen_f0002：已消除。`evidence/device_verify.json:12` 拒绝分支节点已更正为 `tvBridgeActionStatus`（BridgeHomeActivity），与允许分支（`:11`）及生产写入路径一致（`setActionStatus` 写 `tvBridgeActionStatus`，`src/app/src/bridge/java/com/aiou/agent/ui/bridge_home_activity.kt:427-428`）。
    - t0154_gen_f0003：仍存在，处置恰当。处置表记 `status=遗留`、`fix_ref` 裸指 `t0164`（`docs/tasks/t0154_board_passwordless_pair_device_verify/progress.md:59`），符合「遗留须指向 follow-up tid」规则；t0164 正文仍只列广播可见性与 SMP 链路两项（`docs/tasks/t0164_off_usb_ble_owner_reverify/task.md:5-6`），三段尚未并入，须在其晋升 todo 时并入正文。本轮只登记不改他 task 正文，恰当，不阻断。
- 本轮新发现：1 条（t0154_gen_f0004，minor）
- 未进表的提示：暂存 diff 仅文档与证据六文件、无代码改动，文件规模与复杂度不适用；四条 AC 主体未被引用修正波及——AC-0002 仅改归因位置并补无 JVM 覆盖注记，AC-0001/AC-0003/AC-0004 文本与 Round 1 复核时一致，evidence 仅节点名更正。请求流程外既有行为（设置页接收器在 pending 为空时跳过 MAC 比对，`AgentSettingsActivity.kt:215`；bridge pending 判定本身只按 pending 地址查 `isBonded`、前缀由扫描候选过滤与设置页接收器补，`board_pairing.kt:72-77`）属未触及的生产代码，AC-0002 括号表述在 pending 已置位的请求流程内成立，多板场景已登记 t0164 补验，不另立 finding。7 视角已扫：正确性与文档一致性面为上述归因核对，安全面仅证据中的设备标识符（无口令/token 明文）；静态审查，未跑 gradle/pytest 与真机，双 flavor 复跑绿与设备事件均为实施侧转录。
- 总体判断：前轮三条 minor 中两条已消除、一条遗留处置恰当，本轮仅新增 1 条 minor（f0004），无 critical/important，四条 AC 打勾主体成立。
- 系统性 follow-up：`t0164`（承接脱离 USB 广播可见性、选板/扫码配对建连、扫码相机段、多板定向与 SMP 加密链路裸 hello；晋升 todo 时并入 f0003 三段），f0004 为本 task 文档内文字修正，无新增 tid。

### AC 复验方式

- AC-0001：TICK-VALID，trust_prior。授权允许/拒绝两分支节点现一致记 `tvBridgeActionStatus`（`evidence/device_verify.json:11-12`，与 `bridge_home_activity.kt:427-428` 一致）；广播受抑致无候选、`createBond`/`BOND_BONDED`/自动建连未真机执行显式登记承接 t0164（`evidence/device_verify.json:13`），CDC 裸 `hello` ok 留证（`:17`），配对流程逻辑由 `BoardPairingTest` 断言本体锁定（`board_pairing_test.kt:103-136`，静态核对未重跑）。真机事件依赖实施侧转录，AC 主体未被本轮修正波及。
- AC-0002：TICK-VALID，trust_prior。归因已更正至设置页接收器与 bridge pending 判定并注明错址拒绝无 JVM 覆盖（`task.md:35`），经代码与测试源集检索核实属实（`AgentSettingsActivity.kt:214-216`、`bridge_home_activity.kt:140-144`、`board_pairing.kt:155-160`、`board_pairing_test.kt:122-124`）；MAC 派生留证（`evidence/device_verify.json:20`）与多板未实测承接 t0164 未变；`progress.md:75` 残留旧表述见 f0004，不推翻主体。
- AC-0003：TICK-VALID，re_verified。静态核对断言本体属实（未重跑，双 flavor 复跑绿为实施侧转录）：载荷解析变体与非法拒绝断言在 `board_pairing_test.kt:11-59`，生产解析对应 `board_pairing.kt:16-35`；相机扫码段未实测原因登记（`evidence/device_verify.json:15`），与上下文区「有意不测」一致，AC 主体未被本轮修正波及。
- AC-0004：TICK-VALID，trust_prior。前后快照四项逐字一致且 `test_binding_created=false`（`evidence/device_verify.json:22-24`），与无候选未执行配对的执行记录自洽；设备状态未独立回读，依赖实施侧转录，AC 主体未被本轮修正波及。

coverage = 1 / 4
建议合并前人工抽查 trust_prior 项

verdict: PASS
