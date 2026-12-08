---
tid: "t0092"
slug: "ble_home_notify_overflow"
title: "BLE 模式下固件 home 指令快速连发导致通知溢出"
kind: "bug"
created_at: "2026-12-02T22:26:50+08:00"
created_at_source: "git-backfill"
status: "done"
delivery_mode: "direct"
resolution: ""
branch: ""
worktree: ""
review_level: ""
review_limit: "5"
verify_limit: "5"
diff_anchor: ""
spec_source_sha: ""
depends_on: ""
conflicts_with: ""
note: "c7451c8 为 BLE home 增加 8 ms 发送节流和宿主回归。90bdcad 恢复手机直连，魅族 20 与双模 ESP32 在 ble_rel 下连续 10 次编号 home 返回 ok，前后 ble=ok。（原 fix_ref: 90bdcad）"
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 处理：90bdcad；resolution=resolved；reason=c7451c8 为 BLE home 增加 8 ms 发送节流和宿主回归。90bdcad 恢复手机直连，魅族 20 与双模 ESP32 在 ble_rel 下连续 10 次编号 home 返回 ok，前后 ble=ok。
- 迁移来源：原 p031

## Review 处置

无

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：c7451c8 为 BLE home 增加 8 ms 发送节流和宿主回归。90bdcad 恢复手机直连，魅族 20 与双模 ESP32 在 ble_rel 下连续 10 次编号 home 返回 ok，前后 ble=ok。（历史 pending resolved 迁移）
- 黑盒：历史直修迁移，无独立黑盒重跑
- review：无（delivery_mode=direct，历史 pending resolved 迁移）
- AC 判定：草稿直修不适用

### 结果摘要

- 原 pending `p031` 已闭环（resolved）：c7451c8 为 BLE home 增加 8 ms 发送节流和宿主回归。90bdcad 恢复手机直连，魅族 20 与双模 ESP32 在 ble_rel 下连续 10 次编号 home 返回 ok，前后 ble=ok。（原 fix_ref: 90bdcad）

### 长期文档闭环

- specs_index: not_applicable: 历史 pending p031 迁移
