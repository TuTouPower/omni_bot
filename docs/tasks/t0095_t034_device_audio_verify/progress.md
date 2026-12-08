---
tid: "t0095"
slug: "t034_device_audio_verify"
title: "t034 设备补验：N16R8 + INMP441 语音唤醒与 BLE 音频流"
kind: "entry"
created_at: "2026-12-02T22:55:19+08:00"
created_at_source: "git-backfill"
status: "dropped"
delivery_mode: ""
resolution: "combined"
branch: ""
worktree: ""
review_level: ""
review_limit: "5"
verify_limit: "5"
diff_anchor: ""
spec_source_sha: ""
depends_on: ""
conflicts_with: ""
note: "dropped(combined): 合并入 t0127：重购 INMP441 已随 t0119 真机调通离线识别，带麦/无麦外设自探测、唤醒词/按键收音与 BLE 并发统一在 t0127 验收"
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 处理：未开始；保持 todo，待重购的 `Xnvi旗舰店` INMP441 到货并接好 `VDD→3V3 / GND→GND / L/R→GND / SCK,WS,SD→GPIO 4,5,6` 后逐项测量。
- 迁移来源：原 p034
- 2026-12-09T03:18:10+08:00 | dropped (combined): 合并入 t0127：重购 INMP441 已随 t0119 真机调通离线识别，带麦/无麦外设自探测、唤醒词/按键收音与 BLE 并发统一在 t0127 验收

## Review 处置

无

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足 / 未满足
- 测试：待执行时填写
- 黑盒：待执行时填写
- review：待执行时填写
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 待执行时填写；遗留只写引用，不复制正文

### 长期文档闭环

在 active spec 的 front matter `tasks` 清单中登记当前 tid（`task.py specs --json`）；无长期 spec 变更时写 `- specs_index: not_applicable: 具体原因`。
