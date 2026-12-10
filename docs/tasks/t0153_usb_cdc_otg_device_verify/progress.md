---
tid: "t0153"
slug: "usb_cdc_otg_device_verify"
title: "USB CDC 有线通道真机 OTG 实插与蓝牙关闭端到端验收"
kind: "entry"
created_at: "2026-12-10T04:51:37+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0153_usb_cdc_otg_device_verify"
worktree: ""
review_level: "single"
review_limit: "5"
verify_limit: "5"
diff_anchor: "bfd6ecd4bf79c65a620632bde486e4a936d7768c"
spec_source_sha: "c1162b674302a96b631e29d1e91d0ceaf6f8c19d"
depends_on: "t0154"
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-10T18:12:42+08:00 | promoted: draft -> todo (review_level=single)
- 2026-12-10T23:45:00+08:00 | JVM 先行：UsbCdcTransportTest(16)、UsbCdcDualModeHostTest(14)、UsbPeripheralWatcherTest(3) 定向复跑全绿（standalone 变体结果 XML 核对计数）。
- 2026-12-10T23:50:00+08:00 | 真板 CDC 会话：裸 hello ok；`1 tap 16384 16384`、`2 swipe 8000 16000 24000 16000 400` 均回 ok；status 回读 mode=usb_abs、transport=usb_cdc、ble 不可用系有线路径常态。HID 报告落点为 Mac 主机，testapp 界面变化不可观察。
- 2026-12-10T23:55:00+08:00 | 手机侧回读：/v1/peripheral 如实回 transport=none/外设未连接；testapp 前景下 POST /v1/actions/tap 回 PERIPHERAL_DISCONNECTED 类型化错误（无伪造通道状态）。测试期间单一在控会话为 Mac CDC，无并发双写条件。
- 2026-12-10T23:58:00+08:00 | 回退链路分段判定：CDC 解绑重开配对窗后 Mac 扫描 45s 零 AI Fei 广播（广播恢复段受 wired 抑制，与 t0152/t0155 一致）；物理拔线段无人不可达未实测；自动重连段由上述 JVM 用例锁定。整链承接 t0164。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round N (YYYY-MM-DDThh:mm:ss+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0000_code_f0000|critical/important/minor|已修/遗留/撤回|一句话|文件:行 / tNNNN|

无 finding 时写“Round N 零 finding”。

### Round 1 (2026-12-10T23:55:00+08:00)

通用审查 PASS（3 条 minor）。自动重连表述已收窄至用例实际覆盖面，残留按压改引固件释放路径并注明未直接观察，t0164 正文扩展遗留其晋升时并入。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0153_gen_f0001|minor|遗留|t0164 正文未列手机直连回读/testapp、BLE 控制动作、拔线整链三段，晋升 todo 时并入|t0164|
|t0153_gen_f0002|minor|已修|自动重连「JVM 锁定」收窄为 detach 清理/restore 钩子/bonded 分支 attempt 与失败收尾（无成功 ble_gatt 断言）|`task.md`、`evidence/device_verify.json`|
|t0153_gen_f0003|minor|已修|无残留按压改引固件 detach releaseAll 路径并注明关闭后报告帧未直接观察|`task.md`、`evidence/device_verify.json`|

### Round 2 (2026-12-10T23:59:00+08:00)

通用审查 PASS（f0004 证据 JSON 尾随逗号已删除并以 json.load 校验通过；f0001 遗留 t0164 维持）。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0153_gen_f0004|minor|已修|删除 evidence JSON 尾随逗号并校验合法|`evidence/device_verify.json`|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足（AC-0001/0002 含偏差登记修订，AC-0003 按逐段判定口径登记）
- 测试：全量门禁最终代码复跑 exit 0：Python 475 passed/1 skipped；双变体 JVM 单测零失败；lint、双变体 assemble 与 packageBridgeRelease、模板 contract 416 passed/1 skipped 通过（本 task 无代码改动，门禁为回归基线）。
- 黑盒：真板 CDC 会话 tap/swipe 执行回 ok 且 status 为 usb_abs/usb_cdc；手机 API 如实回 transport=none 与 PERIPHERAL_DISCONNECTED；广播恢复段受抑实测、拔线触发段未实测登记。证据见 `evidence/device_verify.json`。
- review：Round 1 通用审查 PASS（3 条 minor 已处置：两条表述收窄修正、一条遗留 t0164 晋升时并入）。
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- USB CDC 通道在真板建立且 tap/swipe 执行回执 ok（HID 落点 Mac，testapp 变化不可观察，登记偏差）；手机侧两通道均不可达时如实回无链路错误，不伪造 transport 状态。
- BLE 直连与拔线瞬时回退整链承接 t0164（脱离 USB 独立供电补验）；自动重连逻辑由既有 JVM 用例锁定。
- 遗留：t0164。

### 长期文档闭环

在 active spec 的 front matter `tasks` 清单中登记当前 tid（`task.py specs --json`）；无长期 spec 变更时写 `- specs_index: not_applicable: 具体原因`。正式 spike 须有 report、现存 finding、采纳结论、后续 tid 或无需后续理由；finish 会检查这些引用。
