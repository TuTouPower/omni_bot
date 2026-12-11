# Task review t0164（reviewer_focus: 通用）

- task：`t0164_off_usb_ble_owner_reverify`
- spec：`docs/tasks/t0164_off_usb_ble_owner_reverify/task.md`
- diff_anchor：`8ae448b8b86cccaa43a2fad47d139b0264cdc8cb`
- target：`git diff 8ae448b8b86cccaa43a2fad47d139b0264cdc8cb`
- round：1
- reviewed_at：2026-12-11T20:15:35+08:00

## Round 1 (2026-12-11T20:15:35+08:00)

reviewed_scope: cebaf60c823d4d02

## Findings

### t0164_gen_f0001 - bonded 地址引文仅落盘末两字节，evidence 散文断言的第三字节不可从引文独立复核

- 严重度：minor
- 锚点：AC-0001（尾缀与 BT 地址末三字节一致）
- 位置：`docs/tasks/t0164_off_usb_ble_owner_reverify/evidence/device_verify.json:7`；对照 `src/firmware/hid_bridge/board_identity.h:54-67`
- 问题：固件广播名尾缀由 MAC 第 3..5 字节派生（`board_identity.h:63-66`），AC-0001 要求核对末三字节。evidence 引文为 `XX:XX:XX:XX:12:49`，仅末两字节 `12:49` 落盘；散文断言 `5B:12:49` 的第三字节 `5B` 在引文中被遮蔽，评审无法仅凭落盘引文独立复核该字节。缓解事实：同一引文含 bonded 名 `AI Fei-5B1249` 且 `12:49` 与名尾 `1249` 一致、扫描名同为 `AI Fei-5B1249`（`evidence/device_verify.json:6-7`），派生规则与之一致，故不推翻打勾，仅证据完整性不足。
- 建议：evidence 补落盘末三字节读回原文（如未遮蔽的 dumpsys 片段或扫描结果地址字段），或注明遮蔽规则下第三字节的来源；保留地址隐私时至少落盘可核对的末三字节尾缀串。

### t0164_gen_f0002 - transport 注记与修正理由与代码不符：transport 在快照中存在且 BLE 会话应为 ble_gatt，注记未被摘录字段支撑

- 严重度：minor
- 锚点：AC-0002（契约区 drift 修正记录真实性）
- 位置：`docs/tasks/t0164_off_usb_ble_owner_reverify/evidence/device_verify.json:24`、`docs/tasks/t0164_off_usb_ble_owner_reverify/progress.md:33`；对照 `src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt:117`、`src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt:2938,3040`、`src/firmware/hid_bridge/hid_bridge.ino:189-192`
- 问题：progress 称修正去掉「transport/ble_abs 等快照不存在字段」、evidence 注称快照 transport=none 系有线通道状态。但代码核对：`/v1/peripheral` 快照确实暴露 `transport`（`standalone_open_api_runtime.kt:117`），BLE 快照 transport 取 `status.transport ?: BLE_GATT(kind)`（`standalone_agent_host.kt:2938,3040`），固件在 GATT 已鉴权且为主人链路时报 `ble_gatt`（`hid_bridge.ino:191`）；evidence 摘录（`:11-23`）根本不含 transport 字段，注记断言的 none 值无落盘摘录支撑、语义归因与代码不符。修正的客观依据部分成立：`ble_abs`/`path_guard`/`keyboard` 确在固件 status JSON（`hid_bridge.ino:304-306`）但不在 `/v1/peripheral` 快照字段集（`standalone_open_api_runtime.kt:107-135`），且测试策略已声明以 `/v1/peripheral` 回读为证据渠道（`task.md:52`）、anchor 版背景已记鉴权 hello 口径修正（`task.md:7`），故修正非全为事后迁就；但 transport 一项理由不成立，且 progress 时间戳（20:12）与 evidence verified_at（20:12:00，`evidence/device_verify.json:3`）同分钟，「实施前修正」仅有实施侧自述、无独立时间锚点。已打勾的修正后 AC 字段（`connected`/`hid_ready`/`mode`/`ble_paired`/`firmware_version`/`ota_state`）全部在摘录中且与快照实现同名（`standalone_open_api_runtime.kt:112-125`），transport 不在修正后 AC 内，故不推翻打勾。
- 建议：将 evidence 注记与 progress 理由更正为「ble_abs/path_guard/keyboard 不在 /v1/peripheral 快照字段集」，并补落盘实际读回的 transport 值与来源端点；后续同型修正应在 AC 变更同条记录中写明变更时点与依据端点。

## 结论

- 本轮新发现：2 条（均为 minor）
- 未进表的提示：无。已扫视角：规格合规与 AC 打勾复核、实现正确性（零代码变更，diff 仅文档与 evidence）、安全（evidence 无凭据/口令落盘）、契约·类型（快照字段与实现核对见 f0002）、性能与资源（无代码）、架构（无代码）、健壮性与可观测（evidence 注记准确性见 f0001/f0002）、测试可信与覆盖（progress 声称的 44 项离线门禁已独立复跑通过：`pytest tests/unit/test_firmware_dual_mode.py tests/unit/test_firmware_pairing_window.py -q` → 44 passed；真机事件未重跑）。配对窗语义核对一致：`kPairingWindowMs=180000`、`kUnpairHoldMs=8000`（`src/firmware/hid_bridge/pairing_window.h:12-14`），evidence 的 180 秒超时与 BOOT 长按 8 秒重开窗（`evidence/device_verify.json:8`）与回退声明（`task.md:67`）吻合；首次尝试未绑定状态下长按重开窗不构成非范围的解绑已绑主人。
- 总体判断：修正后 AC-0001/AC-0002 的 evidence 字段与代码实现同名同义、派生与配对语义核对一致，仅剩两条 minor 证据注记问题，无未解决 critical/important。
- 系统性 follow-up：已有 t0169 承接解锁后物理点击与语音分段，本轮无新增系统性缺口。

### AC 复验方式

- AC-0001：TICK-VALID，trust_prior。扫描仅一台与 bonded 记录落盘于 `evidence/device_verify.json:6-7`，尾缀派生与 `src/firmware/hid_bridge/board_identity.h:63-66` 一致（第三字节落盘不全见 f0001）；真机扫描与地址回读未重跑，依赖实施侧转录。
- AC-0002：TICK-VALID，trust_prior。摘录 `connected=true`/`hid_ready=true`/`mode=ble_abs`/`ble_paired=true`/`firmware_version=0.5.0`/`ota_state=valid`（`evidence/device_verify.json:11-22`）与 `/v1/peripheral` 快照字段同名（`src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt:112-125`），鉴权 hello 成功由已连接且 hid_ready 的快照间接支撑（会话 connected 要求 authenticated，`src/app/src/main/java/com/obot/app/bridge/ble_hid_client.kt:73`）；真机鉴权会话未重跑，依赖实施侧转录；修正理由的 transport 注记瑕疵见 f0002。

coverage = 0 / 2

建议合并前人工抽查 trust_prior 项

verdict: PASS

## Round 2 (2026-12-11T20:18:58+08:00)

reviewed_scope: 756fb7b9585a5ff3

## Findings

### t0164_gen_f0003 - f0002 在 progress.md 的修正理由残留未订正：transport 在快照字段集内且非仅有线通道

- 严重度：minor
- 锚点：AC-0002（契约区 drift 修正记录真实性）；前轮 t0164_gen_f0002 修不彻底的残留部分
- 位置：`docs/tasks/t0164_off_usb_ble_owner_reverify/progress.md:33`；对照 `src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt:117`、`src/app/src/main/java/com/obot/app/bridge/hid_protocol.kt:12`、`src/firmware/hid_bridge/hid_bridge.ino:189-192,301`；订正行 `docs/tasks/t0164_off_usb_ble_owner_reverify/progress.md:35`
- 问题：evidence 部分已按 Round 1 建议订正（见复核），但 progress.md:33 原文仍称快照 `transport=none` 为「有线通道状态字段」、称修正去掉「transport/ble_abs 等快照不存在字段」，20:16 订正行（`:35`）仅补记实值入册、未撤回这两处表述。「有线通道」与「快照不存在」与代码不符：`/v1/peripheral` 快照确实暴露 `transport`（`standalone_open_api_runtime.kt:117`），取值域为 NONE/USB_CDC/BLE_GATT（`hid_protocol.kt:12`），固件按活跃控制传输回报（`hid_bridge.ino:189-192,301`）；`ble_abs`/`path_guard`/`keyboard` 不在快照字段集内成立，transport 一项不成立。「实施前修正」的时序仍只有同分钟自述（`progress.md:33` 与 evidence `verified_at` 同为 20:12）。权威 evidence 已订正，不影响打勾，故仅 minor 文档一致性残留。
- 建议：在 progress 追加一句明确撤回 `:33` 两处表述（transport 在快照字段集内，本次快照实值 none 与 connected/mode 并存且不作判据），或在处置表注明 `:33` 已被订正行取代的范围；不需改 evidence 与 AC。

## 结论

- 前轮 finding 复核：
    - t0164_gen_f0001：已消除。`evidence/device_verify.json:7` 现写明系统掩码下可读末两字节 `12:49` 与名尾 `5B1249` 后四位一致、第三字节按 `board_identity.h:63-66` 派生规则即名尾 `5B` 本身，落入 Round 1 建议的「注明遮蔽规则下第三字节来源」替代项，不再断言独立读到第三字节；AC-0001 打勾仍按 trust_prior 成立（第三字节无独立读回原文）。
    - t0164_gen_f0002：修不彻底（evidence 部分已消除，progress 理由残留见 f0003）。`evidence/device_verify.json:24` 现将 `transport_snapshot_value` 记为 `none` 并注明与 `connected=true`、`mode=ble_abs` 并存、transport 不作判据，去掉了有线通道归因；固件 `status.transport=none` 可覆盖宿主默认 BLE_GATT（`standalone_agent_host.kt:3040`、`hid_protocol.kt:91-101`），与 connected/mode 并存的代码路径存在。
- 本轮新发现：1 条 minor（f0003，由 f0002 在 progress.md 的残留衍生，非 evidence/AC 新增缺陷）
- 未进表的提示：无。已扫视角：规格合规与 AC 打勾复核、实现正确性（diff 仅文档与 evidence，零代码变更）、安全（evidence 无凭据/口令落盘）、契约·类型（快照字段与实现核对见复核与 f0003）、性能与资源、架构、健壮性与可观测、测试可信与覆盖（44 项声称与 Round 1 复跑一致，本轮 diff 无 src/tests 变更，未重跑测试、未跑任何真机命令）、文档一致性（`docs/blueprint/testing.md` 新增 t0164 句与 evidence 字段一致，`docs/specs/lan_bridge_fleet_control.md` tasks 登记 t0164 正确）。
- 总体判断：evidence 两处订正成立，AC-0001/AC-0002 打勾仍有 evidence 支撑，仅剩 f0003 minor 文档残留，无未解决 critical/important。
- 系统性 follow-up：无（已有 t0169 承接解锁后物理点击与语音分段）

### AC 复验方式

- AC-0001：TICK-VALID，trust_prior。扫描仅一台与 bonded 记录落盘于 `evidence/device_verify.json:6-7`，末两字节独立一致、第三字节按 `src/firmware/hid_bridge/board_identity.h:63-66` 派生注明来源（f0001 已消除）；真机扫描与地址回读未重跑，依赖实施侧转录。
- AC-0002：TICK-VALID，trust_prior。摘录 `connected=true`/`hid_ready=true`/`mode=ble_abs`/`ble_paired=true`/`firmware_version=0.5.0`/`ota_state=valid`（`evidence/device_verify.json:11-23`）与快照字段同名（`standalone_open_api_runtime.kt:112-125`），`transport=none` 非判据入册（`evidence/device_verify.json:24`）；鉴权 hello 由 connected 要求 authenticated 支撑（`ble_hid_client.kt:72-73,108-121`）；真机鉴权会话未重跑，依赖实施侧转录；progress 理由残留见 f0003。

coverage = 0 / 2

建议合并前人工抽查 trust_prior 项

verdict: PASS
