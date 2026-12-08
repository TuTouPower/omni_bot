---
tid: "t0108"
slug: "voice_input_crash_without_mic"
title: "语音输入触发后闪退无提示（实测命中回调自递归 StackOverflowError）及外设麦克风故障提示缺失"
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
note: "隔离外部 UI 语音监听与内部任务状态回调根治 runSpokenGoal 自递归闪退，补充外设麦克风静音全零帧检测、手动收音超时提示与线程异常兜底（原 fix_ref: main）"
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 处理：main；resolution=resolved；reason=隔离外部 UI 语音监听与内部任务状态回调根治 runSpokenGoal 自递归闪退，补充外设麦克风静音全零帧检测、手动收音超时提示与线程异常兜底；StandaloneRuntimeWiringTest 与 VoiceDialogCoordinatorTest 全绿
- 迁移来源：原 p047

## Review 处置

无

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：隔离外部 UI 语音监听与内部任务状态回调根治 runSpokenGoal 自递归闪退，补充外设麦克风静音全零帧检测、手动收音超时提示与线程异常兜底（历史 pending resolved 迁移）
- 黑盒：历史直修迁移，无独立黑盒重跑
- review：无（delivery_mode=direct，历史 pending resolved 迁移）
- AC 判定：草稿直修不适用

### 结果摘要

- 原 pending `p047` 已闭环（resolved）：隔离外部 UI 语音监听与内部任务状态回调根治 runSpokenGoal 自递归闪退，补充外设麦克风静音全零帧检测、手动收音超时提示与线程异常兜底（原 fix_ref: main）

### 长期文档闭环

- specs_index: not_applicable: 历史 pending p047 迁移
