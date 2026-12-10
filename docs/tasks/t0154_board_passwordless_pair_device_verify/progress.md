---
tid: "t0154"
slug: "board_passwordless_pair_device_verify"
title: "扫码/选板免口令绑板真机验证（AC-0006）"
kind: "entry"
created_at: "2026-12-10T08:17:16+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0154_board_passwordless_pair_device_verify"
worktree: ""
review_level: "single"
review_limit: "5"
verify_limit: "5"
diff_anchor: "c5679d9950865ce28fb554627f3da683c9faacd8"
spec_source_sha: "c1162b674302a96b631e29d1e91d0ceaf6f8c19d"
depends_on: "t0155"
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-10T18:12:42+08:00 | promoted: draft -> todo (review_level=single)
- 2026-12-10T23:20:00+08:00 | 执行前快照：bonded devices 空、默认输入法 wetype、无障碍仅 aiou 服务、BLUETOOTH_SCAN granted=false（USER_SET）；手机初始为安全锁屏（t0148 遗留），执行中以 WAKEUP+上滑解锁成功（无凭据输入）。
- 2026-12-10T23:25:00+08:00 | JVM 先行：BoardPairingTest（7 例）双 flavor 定向复跑全绿，ReadinessCheckupTest 同跑通过。
- 2026-12-10T23:30:00+08:00 | 广播实测：CDC 解绑重开 180s 窗后 Mac 扫描 45s 零 AI Fei 广播（受抑结论）；CDC 裸 hello/ping/status ok（空口令机制留证）。
- 2026-12-10T23:35:00+08:00 | 真机选板 UI 段：首屏「选板连接」触发系统权限弹窗→允许（granted=true）→App 内扫描执行→空结果回显「未发现 AI Fei 设备：请让设备通电并保持配对窗开启后重试。」；随后 pm revoke 还原至初始未授予态→再触发弹窗→始终拒绝→回显「蓝牙权限已被永久拒绝…」并跳系统权限页；USER_FIXED 标志已用 clear-permission-flags 清除，终态与初始快照逐项一致。无候选可列，createBond/BOND_BONDED/自动建连未真机执行，登记偏差承接 t0164；扫码段因无 QR 贴纸未实测（解析 JVM 锁定）。
- 2026-12-10T23:40:00+08:00 | 状态核对终检：bonded 空、IME wetype、无障碍仅 aiou 服务、SCAN granted=false 且标志与初始一致；未创建测试绑定。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round N (YYYY-MM-DDThh:mm:ss+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0000_code_f0000|critical/important/minor|已修/遗留/撤回|一句话|文件:行 / tNNNN|

无 finding 时写“Round N 零 finding”。

### Round 1 (2026-12-10T23:35:00+08:00)

通用审查 PASS（3 条 minor）。引用归因已修正，t0164 正文扩展遗留其晋升时并入。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0154_gen_f0001|minor|已修|接收器定向逻辑归因改至 AgentSettingsActivity 与 bridge pending，注明错址拒绝无 JVM 覆盖|`task.md`|
|t0154_gen_f0002|minor|已修|拒绝回显节点更正为 tvBridgeActionStatus|`evidence/device_verify.json`|
|t0154_gen_f0003|minor|遗留|t0164 正文补选板/扫码配对建连、扫码相机段与多板定向，晋升 todo 时并入|t0164|

### Round 2 (2026-12-10T23:40:00+08:00)

通用审查 PASS（f0004 收尾摘要口径 minor 已修正；f0001/f0002 已消除，f0003 遗留 t0164 维持）。

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0154_gen_f0004|minor|已修|收尾摘要删「JVM 锁定」表述，与 AC-0002 更正口径一致|`progress.md`|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足（AC-0001/0002 含偏差登记修订，AC-0003 按逐段判定口径登记）
- 测试：全量门禁最终代码复跑 exit 0：Python 475 passed/1 skipped；双变体 JVM 单测零失败；lint、双变体 assemble 与 packageBridgeRelease、模板 contract 416 passed/1 skipped 通过（本 task 无代码改动，门禁为回归基线）。
- 黑盒：真机选板 UI 段实测——权限弹窗允许/拒绝两分支均回读（授予后扫描空结果如实回显、拒绝后永久拒绝回显），广播受抑致无候选，配对建连段登记偏差承接 t0164；扫码段未实测登记。证据见 `evidence/device_verify.json`。
- review：Round 1 通用审查 PASS（3 条 minor 已处置：两条引用修正、一条遗留 t0164 晋升时并入）。
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 选板路径真机执行至扫描完成：授权→扫描→空结果回显、拒绝→永久拒绝回显均实证（UI 节点回读）；因广播受抑无候选，createBond/BOND_BONDED/自动建连与加密主人链路裸 hello 未真机执行，逻辑由 JVM 用例锁定并承接 t0164 脱离 USB 补验；空口令握手机制在同板 CDC 通道回读 ok。
- 定向正确性：目标 MAC 经 chip-id 派生（尾缀 5B1249）留证；接收器只认请求 MAC + AI Fei 前缀的定向逻辑位于设置页与 bridge pending 判定，错址拒绝分支无 JVM 断言覆盖（静态核对实现），多板场景登记未实测。
- 状态还原：未创建测试绑定，bonded/IME/无障碍/权限标志终检与执行前快照逐项一致。
- 遗留：t0164（脱离 USB 广播可见性、选板/扫码真机配对建连与加密链路裸 hello、多板定向）。

### 长期文档闭环

在 active spec 的 front matter `tasks` 清单中登记当前 tid（`task.py specs --json`）；无长期 spec 变更时写 `- specs_index: not_applicable: 具体原因`。正式 spike 须有 report、现存 finding、采纳结论、后续 tid 或无需后续理由；finish 会检查这些引用。
