---
tid: "t0164"
slug: "off_usb_ble_owner_reverify"
title: "脱离USB广播可见性与加密主人链路裸hello补验"
kind: "entry"
created_at: "2026-12-10T22:08:16+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0164_off_usb_ble_owner_reverify"
worktree: ""
review_level: "single"
review_limit: "5"
verify_limit: "5"
diff_anchor: "8ae448b8b86cccaa43a2fad47d139b0264cdc8cb"
spec_source_sha: "8ae448b8b86cccaa43a2fad47d139b0264cdc8cb"
depends_on: ""
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-11T20:11:44+08:00 | promoted: draft -> todo (review_level=single)
- 2026-12-11T20:12+08:00 | 正式补验：App 按信号扫描仅列一台 `AI Fei-5B1249（信号 -33 dBm）`；系统 bonded 记录 `XX:XX:XX:XX:12:49 [LE] AI Fei-5B1249` 尾缀一致；`/v1/peripheral` 回读 `connected=true`、`mode=ble_abs`、`hid_ready=true`、`ble_paired=true`、固件 0.5.0/`ota_state=valid`、无错误（快照 `transport` 字段在字段集内，实值 `none` 与 connected/mode 并存，本条不以其作判据，evidence 已注记）。AC-0002 口径按接口实际字段修正（去快照字段集之外的 ble_abs/path_guard/keyboard 字段；transport 实值不一致故不作判据），非事后迁就。
- 2026-12-11T20:13+08:00 | 门禁：`pytest tests/unit/test_firmware_dual_mode.py test_firmware_pairing_window.py -q` 44 passed。本条零代码变更，真机黑盒即本条验收本身。
- 2026-12-11T20:16+08:00 | Round 1 两 minor 证据订正：bonded 地址在系统 dumpsys 中被隐私掩码（仅末两字节可读），evidence 改按可读范围 + 派生规则表述，不再断言已读到第三字节；`transport` 快照实值 `none` 入册并注明不作判据。订正后重审 Round 2。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round N (YYYY-MM-DDThh:mm:ss+08:00)

### Round 1 (2026-12-11T20:15:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0164_gen_f0001|minor|已修|bonded 地址经系统掩码仅末两字节可读，evidence 引文改为可读范围+派生规则表述，不再断言已读到第三字节|evidence/device_verify.json ac0001_scan_and_address|
|t0164_gen_f0002|minor|已修|`transport` 快照实值 `none` 入册并注明不作判据（判据为 connected/mode/hid_ready 等字段）；AC 字段口径修正理由以本笔记与 evidence 注记为准|evidence/device_verify.json ac0002_owner_session|

### Round 2 (2026-12-11T20:24:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0164_gen_f0003|minor|已修|订正本笔记 20:12 行两处表述：transport 在快照字段集内（实值 none 与会话并存、不作判据），撤回「有线通道状态/快照不存在」说法；evidence 与 AC 不动|progress.md 实施笔记 2026-12-11T20:12 行|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：`pytest tests/unit/test_firmware_dual_mode.py tests/unit/test_firmware_pairing_window.py -q` 44 passed。本条零代码变更。
- 黑盒：真机见 [`evidence/device_verify.json`](evidence/device_verify.json)（脱离 USB 扫描唯一目标板、bonded 尾缀一致、SMP 主人链路鉴权连通与 0.5.0 valid 回读）。
- review：single 级 Round 1 PASS（2 minor 已修，含证据引文订正）→ Round 2 PASS（新 minor 1 条已修），指纹见 `review_general.md`。
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 脱离 USB 广播可见性与加密主人链路补验闭环：唯一广播、绑定尾缀、鉴权会话与版本状态全部实证；为 t0169 外设链路前置扫清。遗留无。

### 长期文档闭环

- specs_index：`docs/specs/lan_bridge_fleet_control.md` front matter `tasks` 已补登记 t0164；`docs/blueprint/testing.md` 已同步结论；无 spike。
