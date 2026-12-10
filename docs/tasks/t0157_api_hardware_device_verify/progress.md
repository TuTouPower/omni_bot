---
tid: "t0157"
slug: "api_hardware_device_verify"
title: "开放 API 外设物理点击、真机语音与停服恢复补验"
kind: "entry"
created_at: "2026-12-10T16:53:14+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0157_api_hardware_device_verify"
worktree: ""
review_level: "single"
review_limit: "5"
verify_limit: "5"
diff_anchor: "970b9dff766209bf23e18a46e96ed65785d8581f"
spec_source_sha: "aec93e2e1d8f6996eacfeafac56cc6e9f8573f75"
depends_on: "t0153"
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-10T18:12:43+08:00 | promoted: draft -> todo (review_level=single)
- AC-0003 停服恢复全链通过：bridge 下 `PATCH /v1/settings {api_enabled:false}` 完整 200（`computer_control_enabled=false` 回读），LAN `GET /v1/health` 超时不可达；ADB UI 拉起 `BridgeHomeActivity`、滚动后点「局域网电脑控制」开关（[850,1897]），UI 回「电脑控制已开启」，同端口 8765 `health` 200、`device_id` 不变。
- AC-0004 锁屏段通过：电源键息屏（Dozing）后 `GET /v1/screenshot` 回 `403 SCREENSHOT_LOCKED` JSON 92 字节零图像（Content-Type application/json）；`FLAG_SECURE` 自有页仓内不存在（app/testapp grep 零命中），同处理器路径以既有 JVM 用例替代、真机安全页承接 t0169。
- AC-0005 覆盖安装通过：本 worktree 构建 standalone debug APK（132297354 B），`adb install -r` Success，数据保留（`device_id`/地址/风险开关不变，edition bridge→standalone，8765 自动恢复监听）；备份导出 200→错口令导入 `400 BACKUP_REJECTED`→正确导入 200→设置回读保留。安装后截图 200 段因安全锁回 403，承接 t0169。
- AC-0002 语音部分通过：standalone 下静默 `listen` 回 `timed_out=true`、随后 `transcript` 回 `timed_out=false`（收音释放）；Mac `say -v Tingting` 代发锁屏下仅 `timed_out` 空转录（锁与声学耦合不可区分）。安全锁（指纹/PIN）经 swipe/`wm dismiss-keyguard`/MENU 键均不可解，用户 2026-12-11T02:04:21+08:00 确认无法解锁并授权偏差登记；解锁后 TTS 转录补验承接 t0169。
- AC-0001 执行段不可达：板在 Mac USB，手机侧 `peripheral_link=none`（USB 挂载抑 BLE 广播，t0152/t0153/t0155 已证），无人重布线；`tap_element` 解析层锁屏树回 `400 TARGET_NOT_FOUND`+`@编号` 候选、`launch` 回 `403 RISK_BLOCKED` 留证。双定位物理点击、旧签名重放与安全页/截图200/语音转录补验立旁支草稿 t0169（同提交纯 task.md+progress.md 合法 draft 骨架，外设链路前置承接 t0164）。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round N (YYYY-MM-DDThh:mm:ss+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0000_code_f0000|critical/important/minor|已修/遗留/撤回|一句话|文件:行 / tNNNN|

### Round 1 (2026-12-11T02:09:04+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0157_gen_f0001|minor|已修|evidence 与 t0169 文件暂存后重渲染指纹派发 Round 2 复核|docs/tasks/t0157_api_hardware_device_verify/evidence/device_verify.json|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足（含登记偏差：AC-0001/0002/0004/0005 未达段承接 t0169；AC-0003 全链通过）
- 测试：本 task 不改生产行为；全量 `test_cmd` 门禁收尾复跑（`pytest tests/unit` + Gradle 双变体 + 模板 contract）；`FLAG_SECURE` 同处理器 403 以既有 JVM 用例为替代证据
- 黑盒：停服恢复、锁屏截图护栏、覆盖安装保留数据、备份往返、静默语音超时与释放、tap_element 解析层与 launch 锁屏拦截回执见 [`evidence/device_verify.json`](evidence/device_verify.json)
- review：single 级审查中（Round 1 实质 PASS、零实质 finding，仅证据文件落盘时序致指纹 stale，暂存后重渲染 Round 2 刷新）
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 真机补验：停服/重开全链、锁屏 `403 SCREENSHOT_LOCKED`、standalone 覆盖安装保留数据与备份往返、静默语音超时释放均通过；解锁后截图 200、TTS 转录、双定位物理点击与旧签名重放、安全页截图因安全锁与板在 Mac USB 未达，遗留只引 t0169（前置 t0164）。

### 长期文档闭环

- specs_index：`docs/specs/lan_bridge_fleet_control.md` front matter `tasks` 已补登记 t0157；`docs/blueprint/testing.md` 已同步 t0157 真机结论；无 spike。
