---
tid: "t0110"
slug: "swipe_pulls_down_notification_shade"
title: "BLE_ABS 滑动操作触发左上角下拉通知栏而非屏幕中间正常滑动"
kind: "bug"
created_at: "2026-12-07T20:24:49+08:00"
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
note: "对齐 VlmRequestBuilder 与 ActionParser 滑动起手坐标契约、支持多别名与方向滑动、增加状态栏起手保护并拒绝缺失坐标归零（原 fix_ref: main）"
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 处理：main；resolution=resolved；reason=对齐 VlmRequestBuilder 与 ActionParser 滑动起手坐标契约、支持多别名与方向滑动、增加状态栏起手保护并拒绝缺失坐标归零；VlmProtocolTest 全绿
- 迁移来源：原 p049

## Review 处置

无

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：对齐 VlmRequestBuilder 与 ActionParser 滑动起手坐标契约、支持多别名与方向滑动、增加状态栏起手保护并拒绝缺失坐标归零（历史 pending resolved 迁移）
- 黑盒：历史直修迁移，无独立黑盒重跑
- review：无（delivery_mode=direct，历史 pending resolved 迁移）
- AC 判定：草稿直修不适用

### 结果摘要

- 原 pending `p049` 已闭环（resolved）：对齐 VlmRequestBuilder 与 ActionParser 滑动起手坐标契约、支持多别名与方向滑动、增加状态栏起手保护并拒绝缺失坐标归零（原 fix_ref: main）

### 长期文档闭环

- specs_index: not_applicable: 历史 pending p049 迁移
