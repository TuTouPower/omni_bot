---
tid: "t0172"
slug: "desktop_icon_visual_verify"
title: "解锁后桌面启动图标视觉核验"
kind: "entry"
created_at: "2026-12-11T04:10:00+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0172_desktop_icon_visual_verify"
worktree: ""
review_level: "single"
review_limit: "5"
verify_limit: "5"
diff_anchor: "b3468cc1ddb70af88ce635e87e5eb361e7abe262"
spec_source_sha: "fbadbea39b3488069111bef7f94b2f694960b7f2"
depends_on: "t0171"
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-11T18:32:23+08:00 | promoted: draft -> todo (review_level=single)
- 2026-12-11T18:53+08:00 | 用户质询图标底色并裁定改白底并入本条：源 SVG 为透明外围+白色圆底，蓝底 `#0F60E8` 系 t0165 打包自选 adaptive 背景层。契约先行修正（范围/AC-0001 改白底、非范围解除图标资源冻结），再改 `ic_launcher_background.xml` 为 `#FFFFFF`；`test_launcher_icons.py::test_background_colors` 断言随新契约更新为 `#FFFFFF` 且不含 `#0F60E8`（理由见测试注释，非事后迁就实现）。
- 2026-12-11T18:57+08:00 | worktree 构建 standaloneDebug（主仓 gitignore 的 ASR/固件资产以软链借用、构建后拆除，secrets.h 同法软链未入库）；`adb install -r` 覆盖新包成功。测试包在主仓构建 testapp-debug 后安装（Flyme `usb_install_item_com.obot.testapp` 未设值，队列授权下以 adb 置 `欧宝测试:1` 回读确认）。解锁桌面截图：欧宝白底蓝渐变猫头鹰、欧宝测试黑底白款，主体完整无裁切（相邻紫色安卓占位图标为旧包默认图标，已在 evidence 区分说明）。
- 2026-12-11T18:58+08:00 | 门禁：`pytest tests/unit/test_launcher_icons.py -q` 3 passed、12 subtests passed；全量 `tests/unit` 已于 t0171 轮次同代码基线跑过 484 passed（本条仅文档/单测断言/一色值变更），Gradle standaloneDebug 构建成功即打包校验。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-11T18:58:00+08:00)

Round 1 零 finding（`review_general.md`）。

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：`pytest tests/unit/test_launcher_icons.py -q` 3 passed、12 subtests passed（背景色断言随用户裁定更新为白底）；`:app:assembleStandaloneDebug` 构建成功（打包校验）；全量 `tests/unit` 于 t0171 轮次同基线 484 passed，本条仅一色值与单测断言变更。
- 黑盒：解锁桌面截图见 [`evidence/launcher_desktop.png`](evidence/launcher_desktop.png) 与 [`evidence/device_verify.json`](evidence/device_verify.json)（欧宝白底蓝渐变猫头鹰、欧宝测试黑底白款，主体完整无裁切；旧包默认图标已区分说明）。
- review：single 级 Round 1 PASS，零 finding，AC-0001/AC-0002 均 TICK-VALID（trust_prior，含人工抽查提示）。
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 欧宝 adaptive 背景由 t0165 自选蓝 `#0F60E8` 改白色 `#FFFFFF`（用户裁定并入本条），重打包安装后桌面目视白底呈现正确；欧宝测试黑底白款不变。遗留无。

### 长期文档闭环

- specs_index：`docs/specs/lan_bridge_fleet_control.md` front matter `tasks` 已补登记 t0172；`docs/blueprint/testing.md` 已同步白底结论；无 spike。
