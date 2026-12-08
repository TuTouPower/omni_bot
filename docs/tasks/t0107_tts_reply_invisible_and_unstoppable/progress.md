---
tid: "t0107"
slug: "tts_reply_invisible_and_unstoppable"
title: "AI 语音播报回复期间 App 聊天流未及时展示消息且缺少悬浮窗终止播报入口"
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
note: "将终态语音播报延后至 TaskRecord 落盘与 recordVersion 刷新之后执行，新增 SPEAKING 会话阶段并在跨应用边缘悬浮胶囊与欧宝主页提供随时可点击的停止播报入口及自动化回归单测。（原 fix_ref: main）"
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 处理：main；resolution=resolved；reason=将终态语音播报延后至 TaskRecord 落盘与 recordVersion 刷新之后执行，新增 SPEAKING 会话阶段并在跨应用边缘悬浮胶囊与欧宝主页提供随时可点击的停止播报入口及自动化回归单测。
- 迁移来源：原 p046

## Review 处置

无

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：将终态语音播报延后至 TaskRecord 落盘与 recordVersion 刷新之后执行，新增 SPEAKING 会话阶段并在跨应用边缘悬浮胶囊与欧宝主页提供随时可点击的停止播报入口及自动化回归单测。（历史 pending resolved 迁移）
- 黑盒：历史直修迁移，无独立黑盒重跑
- review：无（delivery_mode=direct，历史 pending resolved 迁移）
- AC 判定：草稿直修不适用

### 结果摘要

- 原 pending `p046` 已闭环（resolved）：将终态语音播报延后至 TaskRecord 落盘与 recordVersion 刷新之后执行，新增 SPEAKING 会话阶段并在跨应用边缘悬浮胶囊与欧宝主页提供随时可点击的停止播报入口及自动化回归单测。（原 fix_ref: main）

### 长期文档闭环

- specs_index: not_applicable: 历史 pending p046 迁移
