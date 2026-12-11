---
tid: "t0168"
slug: "windows_ps1_verify"
title: "PowerShell 5.1/7+ 双版本原生发现脚本实跑补验"
kind: "entry"
created_at: "2026-12-11T01:40:44+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0168_windows_ps1_verify"
worktree: ""
review_level: "single"
review_limit: "5"
verify_limit: "5"
diff_anchor: "0515e94a1c47cb76f130ac6992287f336d826362"
spec_source_sha: "0515e94a1c47cb76f130ac6992287f336d826362"
depends_on: ""
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-11T22:43:42+08:00 | promoted: draft -> todo (review_level=single)
- 2026-12-11T22:46+08:00 | 首跑发现 PS5.1 探活段全灭（[] + 97KB 错误流）：`System.Net.Http.HttpClient` 类型未加载（脚本缺 Add-Type 守卫），simulate 段正常。根因一行修复（`-as [type]` 探针 + Add-Type，注释行曾与 if 粘连致解析错误、复测后去掉注释行）后全量重跑六段全绿、stderr 全空；范围行同步订正（仅此兼容守卫入改动，探活逻辑不变）。
- 2026-12-11T22:50+08:00 | 门禁：`pytest tests/unit/test_user_skill_contract.py -q` 5 passed。双版本三段输出原文落盘 `evidence/`（simulate/mock/default × ps51/ps7）。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-11T23:00:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0168_gen_f0001|minor|已修|风险与回退行订正为与实测修复一致的表述（兼容守卫已在本条修复、回退为还原该行）|task.md 风险与回退|
|t0168_gen_f0002|minor|已修|六段 stderr 空文件（0 字节）一并入 evidence 留证，stderr 空声明有持久证据|evidence/\*.err.txt|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：`pytest tests/unit/test_user_skill_contract.py -q` 5 passed；生产变更仅 `find_devices.ps1` 的 PS5.1 加载守卫三行（探活逻辑不变），双版本六段实跑即黑盒证据。
- 黑盒：Windows 原生双版本见 [`evidence/device_verify.json`](evidence/device_verify.json) 与六段原始输出及空错误文件（simulate/mock/default × ps51/ps7 全 exit 0、stderr 空、默认段双机列齐）。
- review：single 级 Round 1 PASS（2 minor 已修）→ Round 2 PASS 零新发现。
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- Windows 原生双版本补验闭环：修掉 5.1 缺 System.Net.Http 加载导致探活全灭的真缺陷后，双版本三段全绿、桥接同网默认模式双机列齐；脚本零网络依赖承诺在真正的 5.1 上成立。

### 长期文档闭环

- specs_index：`docs/specs/lan_bridge_fleet_control.md` front matter `tasks` 已补登记 t0168；`docs/blueprint/testing.md` 已同步结论；无 spike。
