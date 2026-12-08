---
tid: "t0096"
slug: "app_voice_device_verification"
title: "t037 AC-004 与离线中文 TTS 真机补验"
kind: "entry"
created_at: "2026-12-02T22:46:45+08:00"
created_at_source: "git-backfill"
status: "dropped"
delivery_mode: ""
resolution: "obsolete"
branch: ""
worktree: ""
review_level: ""
review_limit: "5"
verify_limit: "5"
diff_anchor: ""
spec_source_sha: ""
depends_on: ""
conflicts_with: ""
note: "dropped(obsolete): 离线中文 TTS 与 220ms 尾音保护(d006)及续听代际校验已在 t0042 闭环，原待外部云端 ASR Key 的 10 轮验收因 t0119 彻底移除云端 ASR 改为内置离线 Paraformer 而过时"
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 处理：未开；待物理麦克风与账号配置就绪后补验。
- 迁移来源：原 p035
- 2026-12-09T03:18:10+08:00 | dropped (obsolete): 离线中文 TTS 与 220ms 尾音保护(d006)及续听代际校验已在 t0042 闭环，原待外部云端 ASR Key 的 10 轮验收因 t0119 彻底移除云端 ASR 改为内置离线 Paraformer 而过时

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
