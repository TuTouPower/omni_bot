---
tid: "t0178"
slug: "new_user_accessibility_board_setup_mismatch"
title: "新用户走查无障碍与选板入口状态不一致"
kind: "bug"
created_at: "2026-12-12T02:18:02+08:00"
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
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-12 直修：定向测试先红（`BoardPairingTest` 合并 API 未实现编译失败，`BridgeHomeUiTest` 服务名/已绑定按钮/双写文案断言失败），再实现转绿。
- 服务名统一为「欧宝」：`strings.xml` 的 `accessibility_service_label` 改值，五处硬编码文案（`accessibility_self_heal.kt`、`readiness_checkup.kt`、`bridge_home_activity.kt`、`AgentSettingsActivity.kt` 两处）同步统一，系统设置路径文案写「辅助功能/无障碍」双名。
- 电脑控制端已绑定分支：按钮改完成态「已开启」并置灰禁用；`fixAccessibility` 已绑定时直接返回状态说明，不再落入打开系统设置。未登记分支按钮改「去开启」，已登记未绑定改「去系统设置重开一次」。
- 选板候选合并：`BoardCandidates` 新增 `bondedCandidates`/`merge`（扫描 ∪ 已配对、同 MAC 去重、扫描信号优先、已配对标记），电脑控制端与设置页选板入口共用，已配对独有候选以「已配对」标签呈现。
- 2026-12-12T02:38:23+08:00 | finished: draft -> done (delivery_mode=direct; base=92d1c3d0a34a)

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round N (YYYY-MM-DDThh:mm:ss+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0000_code_f0000|critical/important/minor|已修/遗留/撤回|一句话|文件:行 / tNNNN|

无 finding 时写“Round N 零 finding”。

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：定向 `BoardPairingTest`（standalone）与 `BridgeHomeUiTest`（bridge）绿；全量 `test_cmd` 绿（`pytest tests/unit` 486 passed；Gradle 双变体 assemble/packageBridgeRelease/双套 JVM 单测/testapp 单测+release 清单合并/lint `BUILD SUCCESSFUL`；`pytest .repo_template/tests -m contract` 416 passed, 1 skipped）
- 黑盒：未执行（`testing.md` 黑盒范围为 testapp 网页/媒体/画廊确定性回归，与本次 UI 改动无对应病例；执行时魅族正由用户新用户走查占用）
- review：无（delivery_mode=direct，跳过独立审阅）
- AC 判定：草稿直修不适用

### 结果摘要

- 无障碍服务名与应用名统一为「欧宝」，App 内指路文案不再混用「画面采集」旧称；系统设置路径文案双写「辅助功能/无障碍」适配 Flyme 与 AOSP 叫法。
- 电脑控制端已绑定按钮进完成态（置灰禁用、点击不跳转），普通用户路径不再承诺「一键自愈」；选板列表合并已配对设备，已配对但无广播的板子可直接点选连接，无需长按解绑绕行。

### 长期文档闭环

- specs_index: not_applicable: 本次仅统一本机无障碍服务命名与状态文案、已绑定按钮完成态及选板候选合并，未改长期规格行为（`docs/specs/standalone_voice_assistant.md` 无服务名与选板入口条款），spec 无需同步。
