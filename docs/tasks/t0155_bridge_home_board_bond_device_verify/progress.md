---
tid: "t0155"
slug: "bridge_home_board_bond_device_verify"
title: "bridge 首屏选板绑板真机验证（AC-0005）"
kind: "entry"
created_at: "2026-12-10T10:31:55+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0155_bridge_home_board_bond_device_verify"
worktree: ""
review_level: "single"
review_limit: "5"
verify_limit: "5"
diff_anchor: "a3b25c2c6f1f8a9995109e7f8817cccd5e12930f"
spec_source_sha: "c1162b674302a96b631e29d1e91d0ceaf6f8c19d"
depends_on: "t0152"
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-10T18:12:42+08:00 | promoted: draft -> todo (review_level=single)
- 2026-12-10T22:50:00+08:00 | 执行前快照：bonded devices 为空、默认输入法 wetype、无障碍服务仅 aiou 至上；既有扫描授权 JVM 用例（BlePermissionsTest/BoardScannerTest）定向复跑全绿。
- 2026-12-10T22:55:00+08:00 | 广播可见性实测：CDC 解绑重开 180 秒配对窗（status ble_paired=false/window=true）后 Mac bleak 扫描 45 秒，零 `AI Fei-*`（15 设备中命中均为无关 YD\* HID）。结论受抑，与 t0152 三轮及固件 `wiredAdvertisingSuppressed` 一致。手机 UI 扫描不可达：手机停留在 t0148 power 实测遗留的安全锁屏（指纹/PIN），上滑/WAKEUP/wm dismiss-keyguard 均未解锁。
- 2026-12-10T23:00:00+08:00 | 等价留证：`GET /v1/health` edition=bridge 且外设三字段如实回报无链路；`GET /v1/peripheral` 同口径；CDC 裸 hello/ping/status ok（同板同镜像 pinch/drag 已于 t0148 CDC 实测）。未创建任何测试绑定，手机安全锁屏状态与本 task 开始前一致（未改动）。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-10T23:15:00+08:00)

通用审查 PASS（2 条 minor）。引用已修正，t0164 正文扩展按 finish 规则不在本提交改他 task 文件、留待其晋升时并入。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0155_gen_f0001|minor|遗留|t0164 正文未列 AC-0002 UI 段与 AC-0003 绑板后 health 段，晋升 todo 时并入正文|t0164|
|t0155_gen_f0002|minor|已修|RSSI 排序引用补 BoardPairingTest 的 BoardCandidates.rank|`task.md`|

### Round 2 (2026-12-10T23:20:00+08:00)

通用审查 PASS（f0003 处置表 fix_ref 格式 minor 已修正；f0001 遗留 t0164 维持）。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0155_gen_f0003|minor|已修|遗留行 fix_ref 改裸 tid 格式|`progress.md`|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足（AC-0001/0002/0003 含偏差登记修订，见下）
- 测试：全量门禁最终代码复跑 exit 0：Python 475 passed/1 skipped；双变体 JVM 单测零失败；lint、双变体 assemble 与 packageBridgeRelease、模板 contract 416 passed/1 skipped 通过（本 task 无代码改动，门禁为回归基线）。
- 黑盒：广播受抑实测（开窗 180 秒内 Mac 扫描零 AI Fei 广播）+ health 外设字段如实回执 + CDC 等价通道 hello/ping/status ok；手机 UI 选板链路因安全锁屏与广播受抑双重不可达，登记偏差。证据见 `evidence/device_verify.json`。
- review：Round 1 通用审查 PASS（2 条 minor 已处置：引用修正、t0164 正文扩展遗留其晋升时并入）。
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 广播可见性结论为受抑（USB 挂载期间固件抑制广播，开窗实测零广播）；扫描授权链路由既有 JVM 用例锁定，真机 UI 段因手机安全锁屏未解锁未走通，登记偏差承接 t0164。
- health 的 `edition=bridge` 与外设三字段如实回报无链路状态，与实际一致；控制通道等价证据为同板 CDC 会话（hello/ping/status，手势在 t0148 同镜像已实测）。
- 状态边界：未创建测试绑定、未改用户输入法/账号/配对状态（前后快照一致）；手机安全锁屏为 t0148 遗留状态，本 task 未改变。
- 遗留：t0164（脱离 USB 广播可见性、加密主人链路与手机 UI 选板链路补验；t0150 AC-0005 的备注补记不在本提交改他 task 文件，留待其后续流程）。

### 长期文档闭环

在 active spec 的 front matter `tasks` 清单中登记当前 tid（`task.py specs --json`）；无长期 spec 变更时写 `- specs_index: not_applicable: 具体原因`。正式 spike 须有 report、现存 finding、采纳结论、后续 tid 或无需后续理由；finish 会检查这些引用。
