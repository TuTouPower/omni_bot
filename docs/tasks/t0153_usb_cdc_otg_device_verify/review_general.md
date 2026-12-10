# Task review t0153（reviewer_focus: 通用）

- task：`t0153_usb_cdc_otg_device_verify`
- spec：`docs/tasks/t0153_usb_cdc_otg_device_verify/task.md`
- diff_anchor：`bfd6ecd4bf79c65a620632bde486e4a936d7768c`
- target：`git diff bfd6ecd4bf79c65a620632bde486e4a936d7768c`
- round：1
- reviewed_at：2026-12-10T23:42:41+08:00

## Round 1 (2026-12-10T23:42:41+08:00)

reviewed_scope: ca24796bd1fb08db

## Findings

### t0153_gen_f0001 - t0164 正文未列手机直连、BLE 控制动作与拔线整链三段承接

- 严重度：minor
- 锚点：AC-0001、AC-0002、AC-0003（偏差承接登记）
- 位置：`docs/tasks/t0164_off_usb_ble_owner_reverify/task.md:5-6`；对照 `docs/tasks/t0153_usb_cdc_otg_device_verify/task.md:31-33`、`docs/tasks/t0153_usb_cdc_otg_device_verify/progress.md:63-65`、`docs/blueprint/testing.md:50`
- 问题：t0164 正文只列脱离 USB 后「手机扫描可见唯一广播名」与「SMP 加密主人链路裸 hello 回读 status/ota_info」两项；本 task 登记承接的手机 OTG 直连 `transport=usb_cdc` 与 testapp 界面变化（`task.md:31`）、BLE 控制动作 `ble_gatt` 可用性（`task.md:32`）、拔线触发与手机自动重连整链（`task.md:33`）未在 t0164 正文列名。本 task `progress.md:63-65` 与 blueprint 登记范围完整、承接有主可追溯，未观察项未冒充已观察，故不阻断打勾；但 t0164 晋升 todo 时若不并入正文，后续实施只做广播/SMP 两项将漏掉直连与整链补验（与 t0154_gen_f0003 同型）。
- 建议：t0164 晋升 todo 时将「脱离 USB/OTG 手机直连回读与 testapp 变化、BLE tap/swipe 控制可用性、拔线→广播恢复→自动重连整链」并入其范围/AC（本轮只登记，不改他 task 正文）。

### t0153_gen_f0002 - AC-0003「自动重连段由 JVM 用例锁定」范围过宽，双 flavor 口径不一致

- 严重度：minor
- 锚点：AC-0003（自动重连段判定口径）
- 位置：`docs/tasks/t0153_usb_cdc_otg_device_verify/task.md:33`、`docs/tasks/t0153_usb_cdc_otg_device_verify/evidence/device_verify.json:18,20`；对照 `src/app/src/test/java/com/aiou/agent/agent/UsbCdcDualModeHostTest.kt:214-238,347-364,367-389`、`src/app/src/test/java/com/aiou/agent/service/UsbPeripheralWatcherTest.kt:99-156`、`docs/tasks/t0153_usb_cdc_otg_device_verify/progress.md:33`
- 问题：静态计数与证据一致（`UsbCdcTransportTest` 16、`UsbCdcDualModeHostTest` 14、`UsbPeripheralWatcherTest` 3 个 `@Test`，对 `evidence/device_verify.json:20`），但断言本体不支持「手机自动重连段已锁定」全称：detach 用例只断言有线端点关闭且 restore 钩子被调用一次（钩子为测试覆盖的 mock，`:226-229,375-378`），bonded 分支用例在无蓝牙设备环境下断言进入 `connectPeripheral` 后以发现失败收尾、快照 `transport=NONE`（`:347-364`），Watcher 用例只断言插拔广播转发至回调（`:99-156`）；三者均无 `BleBridgeSession` 成功重连至 `ble_gatt` 的断言。证据已注「not claimed as device-verified」、AC 明示「不以单测冒充真机闭环」，故不构成冒充闭环、不阻断打勾，仅锁定范围表述过宽。另证据称「both flavors targeted green」（`evidence:18`），本 task 进展仅记 standalone 变体结果 XML 核对计数（`progress.md:33`），flavor 口径不一致。
- 建议：AC-0003 与证据收窄为「DETACHED 清理有线会话与 BLE 恢复分支 attempt 由 JVM 用例锁定，成功重连至 `ble_gatt` 未经 JVM 成功断言、整链承接 t0164」；flavor 表述以实际复跑范围为准统一（本轮静态审查未跑 gradle，复跑绿为实施侧转录）。

### t0153_gen_f0003 - AC-0002 无残留按压子句无关闭后留证，宿主锁定引用不精确

- 严重度：minor
- 锚点：AC-0002（无残留按压子句）
- 位置：`docs/tasks/t0153_usb_cdc_otg_device_verify/task.md:32`、`docs/tasks/t0153_usb_cdc_otg_device_verify/evidence/device_verify.json:1-22`；对照 `src/app/src/test/java/com/aiou/agent/agent/UsbCdcDualModeHostTest.kt:367-389`、`src/firmware/hid_bridge/hid_bridge.ino:233-258,1183,1207`
- 问题：AC-0002 称「无残留按压由 CDC 会话关闭后 status 与既有释放语义核对（宿主用例锁定）」，但证据全文无会话关闭后 status 或释放核对记录（`status` 仅会话内回读一条，`evidence:7`）；引用的宿主用例实际只锁 detach 后有线端点关闭、指针/客户端置空且不再写入（`UsbCdcDualModeHostTest.kt:380-388`，用例内无 `releaseAll` 断言），不锁固件触点释放报告。固件释放路径本身存在（`releaseAll`、`refreshActivePath` 与链路变更/消费释放触发，`hid_bridge.ino:233-258,1183,1207`），但 AC 与证据未引为据，真机关闭后残留状态未直接观察。AC-0002 主体（手机 `transport=none` 无伪造状态、Mac CDC 单一在控会话，`evidence:11,21`）属实，故不推翻打勾，仅子句证据表述不精确。
- 建议：补记关闭后回读证据，或改引固件 `releaseAll` 路径与 DualMode detach 断言并注明真机残留按压未直接观察、随整链承接 t0164。

## 结论

- 本轮新发现：3 条（minor 3 条）
- 未进表的提示：契约区相对锚点原文三条 AC 已修订为本轮打勾文本；修订口径与非范围「不做 OTG 手机直连、板子固定接 Mac 拓扑」（`task.md:21`）、上下文区「拔线瞬间有意不测」（`task.md:52`）及预登记无人适配口径一致，三条 AC 均显式登记未观察项、未冒充已观察，故按修订文本判 TICK、不另立 drift blocking。范围区字面（`task.md:14-15` 手机侧 `usb_cdc`/`ble_gatt`）与可测试性声明仍提 testapp 状态变化（`task.md:43`），与修订 AC 存字面张力，建议 finalization 同步范围措辞。暂存 diff 仅文档与证据五文件、无代码改动，文件规模与复杂度不适用；证据仅含设备串号等标识符，无口令/token 明文；7 视角已扫，重点落在正确性、契约一致性与测试可信面。静态审查，未跑 gradle/pytest 与真机，定向全绿与全部真机事件均为实施侧转录，JVM 计数与断言本体、固件抑制/释放机理经静态核对。
- 总体判断：三条 AC 按修订文本打勾成立（CDC 会话与手机无链路回执、广播受抑证据链、逐段判定均属实，未观察项显式登记承接 t0164）；仅 3 条 minor（t0164 正文范围、自动重连锁定范围、残留子句证据），不阻断 PASS。
- 系统性 follow-up：`t0164`（已建 draft，承接脱离 USB 广播可见性、选板/扫码配对建连、扫码相机段、多板定向与 SMP 加密链路裸 hello；晋升时并入 f0001 三段），无新增建议。

### AC 复验方式

- AC-0001：TICK-VALID，trust_prior。修订文本与证据一致：真板 CDC `hello`/`tap`/`swipe` 均回 `ok`、`status` 为 `mode=usb_abs transport=usb_cdc`（`evidence/device_verify.json:4-7`）；手机侧不可观察归因成立（板 USB 接 Mac 时 HID 落点 Mac 主机、布线为非范围明示拓扑，`:2,8`、`task.md:21`），手机 API 如实回 `transport=none` 与 tap 的 `PERIPHERAL_DISCONNECTED`（`evidence:11-13`），testapp 变化未冒充已观察、偏差承接 t0164（正文范围见 f0001）。真机事件未重跑，依赖实施侧转录。
- AC-0002：TICK-VALID，trust_prior。BLE 未实测登记恰当：解绑开窗（`ble_paired=false, window=true`）后 Mac 扫描 45 秒零 `AI Fei` 广播、17 设备中无命中（`evidence/device_verify.json:16`），与固件 `wiredAdvertisingSuppressed` 在 USB 挂载未挂起时静默机理一致（`src/firmware/hid_bridge/hid_bridge.ino:1157-1165,1224`），与 t0152/t0155 同法结论互证；单一在控通道表述如实（Mac CDC 单会话、手机 `transport=none`、无并发双写条件，`evidence:11,21`）；残留按压子句证据不足见 f0003，不推翻主体。真机扫描事件未重跑，依赖实施侧转录。
- AC-0003：TICK-VALID，trust_prior。逐段判定属实：广播恢复段实测受抑（解绑开窗后 45 秒零广播，`evidence/device_verify.json:16`，机理见 `hid_bridge.ino:1157-1161`）、物理拔线触发段明示无人不可达未实测（`evidence:17`，与有意不测一致）、自动重连段引用计数属实（16/14/3，`evidence:20` 经 `@Test` 静态计数核对）但锁定范围过宽见 f0002，且明示不以单测冒充真机闭环、整链承接 t0164（正文范围见 f0001）。JVM 复跑绿与真机扫描未重跑，依赖实施侧转录。

coverage = 0 / 3
建议合并前人工抽查 trust_prior 项

verdict: PASS

## Round 2 (2026-12-10T23:47:56+08:00)

reviewed_scope: 0d28c31830e9b5a1

## Findings

### t0153_gen_f0004 - evidence/device_verify.json 尾随逗号致 JSON 非法

- 严重度：minor
- 锚点：AC-0002、AC-0003（evidence 证据文件格式；AC 正文与内容表述不受影响）
- 位置：`docs/tasks/t0153_usb_cdc_otg_device_verify/evidence/device_verify.json:18-19`
- 问题：`ble_fallback_segments.auto_reconnect`（`:18`）后多一尾随逗号，`ble_fallback_segments` 对象在 `:19` 直接收尾。静态 `json.load` 复核报 `Illegal trailing comma before end of object: line 18`，任何 JSON 解析消费方读取该证据文件均失败。字段内容本身即 f0002/f0003 收窄后文本、可人工读懂，三条 AC 打勾不因此作废；仅证据文件格式缺陷。
- 建议：删除 `:18` 末尾逗号后重新以 JSON 解析器校验通过（本轮静态审查，未跑 gradle/pytest）。

## 结论

- 前轮 finding 复核：
    - `t0153_gen_f0001`（minor）：处置恰当，已消除（以遗留登记方式）。处置表 `progress.md:56` 为 `status=遗留`、`fix_ref` 裸 `t0164`，rationale 明列手机直连回读/testapp、BLE 控制动作、拔线整链三段与「晋升 todo 时并入」；`t0164` 现仍为 draft 且正文仅广播可见性与 SMP 裸 hello 两项（`docs/tasks/t0164_off_usb_ble_owner_reverify/task.md:5-6`，`task.py show t0164` 只读核对 status=draft），未并入正文属预期而非已修虚报，晋升时并入的登记足够追溯。
    - `t0153_gen_f0002`（minor）：已消除。AC-0003 已收窄为「部分锁定：覆盖 detach 清理/restore 钩子/bonded 分支 attempt 与失败收尾，无成功重连至 `ble_gatt` 的断言、不以单测冒充真机闭环，整链承接 t0164」（`docs/tasks/t0153_usb_cdc_otg_device_verify/task.md:33`），evidence 同步同义并注「not claimed as device-verified」（`evidence/device_verify.json:18`）。与断言本体一致：DETACHED 用例断言有线端点关闭、restore 钩子调用一次、transport=NONE（`src/app/src/test/java/com/aiou/agent/agent/UsbCdcDualModeHostTest.kt:214-238`）；bonded 分支在无蓝牙设备环境断言进入 `connectPeripheral` 后以发现失败收尾、`transport=NONE`（`:347-364`）；detach 用例断言 restore 钩子一次、端点关闭且不再写入（`:367-389`）；Watcher 用例只断言插拔广播转发（`src/app/src/test/java/com/aiou/agent/service/UsbPeripheralWatcherTest.kt:98-156`）；无成功重连至 `ble_gatt` 断言（`ble_gatt` 仅 fixture 状态串 `:58`）。双 flavor 表述与收尾报告「双变体 JVM 单测零失败」口径一致（`progress.md:66`），复跑绿本身为实施侧转录、未重跑。
    - `t0153_gen_f0003`（minor）：已消除。AC-0002 残留按压子句已改引固件路径并注明未直接观察：「无残留按压未直接观察（固件 detach 时经 `releaseAll` 释放、宿主端点关闭由既有用例锁定，关闭后报告帧未取证，特此注明）」（`task.md:32`），evidence 同步（`evidence/device_verify.json:21`）。固件依据成立：`serviceUsbControl` 在 `!wired` 时先 `usbControl.detach()` 再 `releaseAll()`（`src/firmware/hid_bridge/hid_bridge.ino:772-777`），`releaseAll` 本体清 BLE 本地状态并排队 USB 中性报告（`:233-249`）；宿主侧仅引端点关闭锁定（`UsbCdcDualModeHostTest.kt:380-388`），不再声称宿主用例锁固件释放报告。
    - 三条 AC 主体未被表述修正波及：AC-0001 文本未变（`task.md:31`）；AC-0002 主体（BLE 未建登记承接 t0164、`transport=none` 无伪造状态、Mac CDC 单一在控会话，`:32` 前半）不变，仅残留子句重写；AC-0003 主体（广播受抑、拔线段未实测、不冒充闭环、整链承接 t0164，`:33`）不变，仅自动重连锁定范围收窄。
- 本轮新发现：1 条（minor 1 条，t0153_gen_f0004）。修复过程扫描暂存 diff（仅文档与证据五文件、无代码改动）未见其他新问题；7 视角已扫，本轮焦点前轮三条复核与证据格式。
- 未进表的提示：`progress.md:36,74` 实施笔记/收尾摘要仍用未限定的「自动重连段/逻辑由 JVM 用例锁定」旧措辞，非 AC/evidence 契约口径，建议 finish 时顺手对齐收窄表述，不单独立 finding。静态审查，未跑 gradle/pytest 与真机；真机事件与 JVM 复跑绿依赖实施侧转录，断言本体、固件释放/抑制机理与证据字段内容经静态核对。
- 总体判断：前轮两条表述类 minor 真修、f0001 遗留处置恰当，三条 AC 主体与打勾成立；仅新增 1 条 minor（evidence JSON 尾逗号），不阻断 PASS。
- 系统性 follow-up：`t0164`（已建 draft，晋升 todo 时并入手机直连回读/testapp、BLE 控制动作、拔线整链三段）；t0153_gen_f0004 由本 task 删尾随逗号即修，无新增 tid 建议。

### AC 复验方式

- AC-0001：TICK-VALID，trust_prior。主体未变：Mac 侧真板 CDC `hello`/`tap`/`swipe` 回 `ok`、`status` 为 `mode=usb_abs transport=usb_cdc`（`evidence/device_verify.json:4-7`），手机侧不可观察归因与如实回 `transport=none`/`PERIPHERAL_DISCONNECTED`（`:8,11-13`）与修订文本一致（`task.md:31`），偏差承接 t0164。真机事件未重跑，依赖实施侧转录。
- AC-0002：TICK-VALID，trust_prior。主体未变：广播受抑登记（`evidence/device_verify.json:16`）、`transport=none` 无伪造状态与单一在控会话（`:11,21`）；残留子句已按 f0003 改引固件 `releaseAll` 路径并注明关闭后报告帧未直接观察（`task.md:32`、`hid_bridge.ino:772-777`）。真机扫描事件未重跑，依赖实施侧转录。
- AC-0003：TICK-VALID，trust_prior。主体未变：广播恢复段受抑、物理拔线段未实测（`evidence/device_verify.json:16-17`）；自动重连段已按 f0002 收窄至 detach 清理/restore 钩子/bonded attempt 与失败收尾、无成功 `ble_gatt` 断言（`task.md:33`、`evidence:18`，断言本体经 `UsbCdcDualModeHostTest.kt:214-238,347-389` 静态核对）。JVM 复跑绿与真机事件未重跑，依赖实施侧转录。

coverage = 0 / 3
建议合并前人工抽查 trust_prior 项

verdict: PASS

## Round 3 (2026-12-10T23:49:08+08:00)

reviewed_scope: a08ad028a517058e

## Findings

无。本轮新发现 0 条。

## 结论

- 本轮性质：证据 JSON 修复后的范围终核。Round 2 后仅修复 `docs/tasks/t0153_usb_cdc_otg_device_verify/evidence/device_verify.json:18` 尾随逗号一处，任务交付其余内容零改动；本轮以暂存 diff、`git diff bfd6ecd4bf79c65a620632bde486e4a936d7768c` 与现行文件静态核对该修复及前轮消除项是否回退。
- 前轮 finding 复核：
    - `t0153_gen_f0001`（minor）：遗留处置维持，未回退。处置表仍为 `status=遗留`、`fix_ref` 裸 `t0164` 并明列手机直连回读/testapp、BLE 控制动作、拔线整链三段与晋升时并入（`docs/tasks/t0153_usb_cdc_otg_device_verify/progress.md:56`）；`t0164` 正文仍仅广播可见性与 SMP 裸 hello 两项（`docs/tasks/t0164_off_usb_ble_owner_reverify/task.md:5-6`），属预期遗留而非已修虚报，三条 AC 承接`t0164`登记不变（`docs/tasks/t0153_usb_cdc_otg_device_verify/task.md:31-33`）。
    - `t0153_gen_f0002`（minor）：已消除，未回退。AC-0003 仍收窄为「由既有 JVM 用例部分锁定（覆盖 detach 清理/restore 钩子/bonded 分支 attempt 与失败收尾，无成功重连至 `ble_gatt` 的断言），不以单测冒充真机闭环，整链承接 t0164」并带双 flavor 口径（`docs/tasks/t0153_usb_cdc_otg_device_verify/task.md:33`）；evidence 同义且注「not claimed as device-verified」（`docs/tasks/t0153_usb_cdc_otg_device_verify/evidence/device_verify.json:18`），该字段文本除删尾随逗号外不变。
    - `t0153_gen_f0003`（minor）：已消除，未回退。AC-0002 残留按压子句仍改引固件路径并注明未直接观察：「无残留按压未直接观察（固件 detach 时经 `releaseAll` 释放、宿主端点关闭由既有用例锁定，关闭后报告帧未取证，特此注明）」（`docs/tasks/t0153_usb_cdc_otg_device_verify/task.md:32`）；evidence 同步同义（`docs/tasks/t0153_usb_cdc_otg_device_verify/evidence/device_verify.json:21`）。
    - `t0153_gen_f0004`（minor）：已真修。`evidence/device_verify.json:18` 末尾已无逗号，`:19` 直接收尾 `ble_fallback_segments` 对象；本轮独立以标准 JSON 解析器 `json.load` 读取成功（顶层键 `wiring`、`cdc_session_real_board`、`phone_api_readback`、`ble_fallback_segments`、`host_tests_targeted`、`single_control_channel`），`auto_reconnect` 字段内容与修复前表述一致（`:18`）。
    - USB 口径未回退：AC-0001 仍为 Mac 侧真板 CDC 会话与 status 回读 `transport=usb_cdc`/`mode=usb_abs`、手机侧不可观察偏差登记承接 t0164（`docs/tasks/t0153_usb_cdc_otg_device_verify/task.md:31`），与 evidence 会话内回读及手机如实回 `transport=none`/`PERIPHERAL_DISCONNECTED` 一致（`docs/tasks/t0153_usb_cdc_otg_device_verify/evidence/device_verify.json:4-13`）。
- 本轮新发现：0 条（下一编号续为 `t0153_gen_f0005`，本轮未使用）。范围终核扫描暂存 diff（仅文档与证据、无代码改动）与现行三条 AC、evidence 全文，未见修复引入的新问题；7 视角已扫，本轮焦点为 JSON 合法性与前轮消除项未回退。
- 未进表的提示：`docs/tasks/t0153_usb_cdc_otg_device_verify/progress.md:36,82` 实施笔记/收尾摘要仍用未限定的「自动重连段/逻辑由 JVM 用例锁定」旧措辞，非 AC/evidence 契约口径，Round 2 已提示 finish 时对齐，本轮未回退亦未扩大，不单独立 finding。静态审查，未跑 gradle/pytest 与真机；真机事件与 JVM 复跑绿依赖实施侧转录，仅 JSON 解析与文本/file:line 经本轮独立静态核对。
- 总体判断：`t0153_gen_f0004` 真修且内容表述不变，f0001 遗留处置维持、f0002/f0003 与 USB 口径未回退，三条 AC 打勾成立，无未解决 critical/important/minor 新发现。
- 系统性 follow-up：`t0164`（已建 draft，晋升 todo 时并入手机直连回读/testapp、BLE 控制动作、拔线整链三段），无新增建议。

### AC 复验方式

- AC-0001：TICK-VALID，trust_prior。USB 口径未变：真板 CDC `hello`/`tap`/`swipe` 回 `ok`、`status` 为 `mode=usb_abs transport=usb_cdc`（`docs/tasks/t0153_usb_cdc_otg_device_verify/evidence/device_verify.json:4-7`），手机侧如实回 `transport=none` 与 `PERIPHERAL_DISCONNECTED`、偏差承接 t0164（`:11-13`、`docs/tasks/t0153_usb_cdc_otg_device_verify/task.md:31`），evidence 现可被标准 JSON 解析器读取；真机事件未重跑，依赖实施侧转录。
- AC-0002：TICK-VALID，trust_prior。主体未变：广播受抑登记（`docs/tasks/t0153_usb_cdc_otg_device_verify/evidence/device_verify.json:16`）、`transport=none` 无伪造状态与单一在控会话（`:11,21`）；残留按压改引固件 `releaseAll` 并注明未直接观察（`docs/tasks/t0153_usb_cdc_otg_device_verify/task.md:32`）；真机扫描事件未重跑，依赖实施侧转录。
- AC-0003：TICK-VALID，trust_prior。主体未变：广播恢复段受抑、物理拔线段未实测（`docs/tasks/t0153_usb_cdc_otg_device_verify/evidence/device_verify.json:16-17`）；自动重连段仍收窄至 detach 清理/restore 钩子/bonded attempt 与失败收尾、无成功 `ble_gatt` 断言（`docs/tasks/t0153_usb_cdc_otg_device_verify/task.md:33`、`docs/tasks/t0153_usb_cdc_otg_device_verify/evidence/device_verify.json:18`）；JVM 复跑绿与真机事件未重跑，依赖实施侧转录。

coverage = 0 / 3
建议合并前人工抽查 trust_prior 项

verdict: PASS
