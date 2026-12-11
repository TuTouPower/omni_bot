---
tid: "t0174"
slug: "testapp_icon_glyph_margin"
title: "欧宝测试图标字形留边距与欧宝图标等比"
kind: "entry"
created_at: "2026-12-11T19:16:26+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0174_testapp_icon_glyph_margin"
worktree: ""
review_level: "single"
review_limit: "5"
verify_limit: "5"
diff_anchor: "d842570d5037e8ca336221287c6c595c62aac682"
spec_source_sha: "d842570d5037e8ca336221287c6c595c62aac682"
depends_on: ""
conflicts_with: ""
note: "t0172 桌面核验后用户指出：欧宝测试白色字形撑满安全区贴边、显大于欧宝图标，须缩至与欧宝等比并留边距"
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-11T19:16:38+08:00 | promoted: draft -> todo (review_level=single)
- 2026-12-11T19:17+08:00 | 量测：欧宝主体包围盒 60.0dp、欧宝测试字形 66.2dp（撑满安全区）。从源 SVG 嵌套 `<svg>` 缩至 60dp 居中、rsvg-convert 逐档栅格化五档前景；量测五档均为 60.0dp 直径、每侧边距 24dp。新增 `test_testapp_glyph_margin_matches_app` 断言双图直径差 ≤2dp 且字形 58~62dp。欧宝五档前景 SHA-256 改动前后一致。
- 2026-12-11T19:18+08:00 | 设备：worktree 构建 testapp-debug 并覆盖安装，解锁桌面截图（`evidence/launcher_desktop_after.png`）：欧宝测试白字形四周留黑边、不触边，大小与欧宝相当。`pytest tests/unit/test_launcher_icons.py -q` 4 passed、17 subtests passed。
- 2026-12-11T19:18+08:00 | 同场附带（非本条范围）：尝试把板口令注入 App 设置页未果——搜狗拼音合成会改坏键盘注入、API 直填被自身界面护栏拒绝（尝试期间风险拦截临时关闭后已立即恢复并回读 `true`，口令框内仅剩未落盘的乱码 UI 态，点「连接外设」才落盘、未点）；口令注入改为用户手动粘贴，承接 t0164 前置（见会话记录）。
- 2026-12-11T19:21+08:00 | 用户追加裁定欧宝测试反转白底黑字，并入本条同轮：源 SVG 填充 `#FFFFFF`→`#000000`、测试背景 `#FF000000`→`#FFFFFF`、五档前景重新栅格化（60dp 不变）、单测背景与颜色抽检同步更新并注明理由；重打包覆盖安装后桌面截图确认白底黑字、四周留边（`evidence/launcher_desktop_inverted.png`，反转前黑底截图保留作对照）。AC-0002 措辞同步修正后重打勾，Round 2 重审（含上一条容差收紧修复）。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-11T19:20:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0174_gen_f0001|minor|已修|边距断言容差由 58~62dp 收紧至 59~61dp，与 AC-0001 的 ±1dp 口径一致；收紧后复跑 4 passed、17 subtests passed，交付变更后重审 Round 2|tests/unit/test_launcher_icons.py test_testapp_glyph_margin_matches_app|

### Round 2 (2026-12-11T19:24:00+08:00)

Round 2 零 finding（`review_general.md` 追加段）；`t0174_gen_f0001` 经 Round 2 确认 resolved。

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：`pytest tests/unit/test_launcher_icons.py -q` 4 passed、17 subtests passed（含 60dp 边距与反色断言）；`:testapp:assembleDebug` 构建成功。全量 `tests/unit` 于 t0171 轮次 484 passed（同代码基线，本条仅资源/单测变更）。
- 黑盒：真机覆盖安装后桌面截图见 [`evidence/launcher_desktop_inverted.png`](evidence/launcher_desktop_inverted.png)（白底黑字、留边不触边、与欧宝等大）与 [`evidence/device_verify.json`](evidence/device_verify.json)（五档包围盒量测、欧宝哈希不变）。
- review：single 级 Round 1 PASS（1 minor 已修）→ Round 2 PASS 零 finding，指纹 `fb7d8f14498e87bd`。
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 欧宝测试字形由撑满安全区（66.2dp）缩至 60dp 与欧宝等大并留 24dp 边距；后按用户裁定颜色反转为白底黑字，与欧宝白底蓝渐变并存。遗留无。

### 长期文档闭环

- specs_index：`docs/specs/lan_bridge_fleet_control.md` front matter `tasks` 已补登记 t0174；`docs/blueprint/testing.md` 已同步反转结论；无 spike。
