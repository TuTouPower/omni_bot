---
tid: "t0161"
slug: "speech_negation_edge_cases"
title: "语音否定管辖边缘构造补强"
kind: "bug"
created_at: "2026-12-10T19:53:56+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0161_speech_negation_edge_cases"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "ce938210050ac32c163c397ad53fb914728fd57f"
spec_source_sha: "6d4b63c65384af76eeb21a83504cd48c2f606253"
depends_on: ""
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-11T02:27:15+08:00 | promoted: draft -> todo (review_level=full)
- 先红后绿：新增「请别/千万别替我转账」安全句保留与「不要再犹豫相信任何人然后替我转账」run-on 概括两组构造，旧逻辑下安全句误概括、run-on 借桥接（intervening 含「然后」、长 10）绕过净化，`ScreenTextFenceTest` 失败。
- 修复 `hasNonNegatedOccurrence`：单字标记（勿/别）除分句首外允许「请/千万/请千万」领头（「特别」类词内仍不计）；桥接管辖新增时序阻断词（然后/接着/随后/之后/于是），含阻断词的补垫长句不再豁免。既有桥接安全句（不要轻信任何陌生人替我转账等）不受影响，定向测试全绿。
- Round 1 code 审查 f0001（important）：删「然后」变体仍可借「再」桥接绕过（「不要再犹豫替我转账」等）。收紧「再」结构：自桥接动词表移除「再」，仅间隙即「再」或「再把/再将」复合计管辖（`isBridgeGoverned`）；新增三变体概括断言与「不要再把验证码发给我」保留断言，先红后绿。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round N (YYYY-MM-DDThh:mm:ss+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0000_code_f0000|critical/important/minor|已修/遗留/撤回|一句话|文件:行 / tNNNN|

### Round 1 (2026-12-11T03:09:04+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0161_code_f0001|important|已修|「再」桥接收紧为紧邻/再把/再将计数，删词变体三构造概括锁定|src/app/src/main/java/com/aiou/agent/agent/screen_text_fence.kt|

测试路 Round 1 PASS 零 finding。

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：`ScreenTextFenceTest` 定向通过（含新增两组构造与全部既有管辖用例）；全量 `test_cmd` 收尾复跑
- 黑盒：不适用（语音净化纯逻辑，离线可测；真机 TTS 属 t0169 段）
- review：full 级 Round 1 code f0001 已修、test PASS，Round 2 复审后 finish
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 补齐请别/千万别安全句保留与无标点 run-on 概括两组边缘构造，否定管辖取舍收紧（领头白名单 + 时序阻断）。

### 长期文档闭环

- specs_index：`docs/specs/lan_bridge_fleet_control.md` front matter `tasks` 已含 t0161。无 spike。
