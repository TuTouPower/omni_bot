---
tid: "t0182"
slug: "remove_bridge_variant_standalone_only"
title: "删除 bridge 变体，仅保留 standalone"
kind: "entry"
created_at: "2026-12-12T03:05:06+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0182_remove_bridge_variant_standalone_only"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "ff5d30e269b1d79c59452d060c96a467d8df2132"
spec_source_sha: "ff5d30e269b1d79c59452d060c96a467d8df2132"
depends_on: ""
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-12 | 实现：删除 bridge flavor 与 `src/bridge` 清单源集，删除 `ApiEdition`/`BridgeUnsupportedRoutes`，极简运行时门禁改名 `MinimalUnsupportedRoutes` 并保持 501 语义；`edition` 线上值恒 `standalone`；`verify_apk_flavors.py` 只剩 standalone 口径，Gradle 删除 bridge 固件/产物校验注册；`testBridge` 测试迁入主测试源集（`BridgeApiEditionRoutingTest` 随矩阵删除，由 `ApiStandaloneRoutingTest` 锁定新口径，`BridgeHomeUiTest` 设置入口断言反转为可见并打开设置）；文档面同步 README/blueprint/spec/指南/用户 Skill 镜像（含模板镜像同步，契约测试要求）。
- 2026-12-12 | 环境：worktree 缺 gitignore 的 ASR/JNI/固件资产与 `secrets.h`，以软链从主仓接入（info/exclude 排除，不入库）；构建与门禁按此口径运行。
- 2026-12-12 | Round 1 双路 review FAIL 后修复：撤回全部 AC 打勾，修复 5 条 finding（文档残留、simulate 样本、死常量、过期注释、恒真断言并补契约断言），定向 JVM/Python 测试与真机健康端点复验通过后重新打勾，派 Round 2 复审。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-12T03:36:00+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0182_code_f0001|important|已修|README/architecture/guide 现行表述改单变体口径，find_devices 三脚本 simulate 样本 edition 改 standalone|README.md:5; docs/blueprint/architecture.md; docs/guides/open_api.md; assets/user_skill/obot/scripts/find_devices.py:203|
|t0182_code_f0002|minor|已修|删除零引用常量 EDITION_BRIDGE|src/app/src/main/java/com/obot/app/api/lan_discovery.kt:42|
|t0182_code_f0003|minor|已修|五处过期注释改写为极简模式与单变体口径|src/app/src/main/java/com/obot/app/api/open_api_runtime.kt:30; src/app/src/main/AndroidManifest.xml:90; src/app/src/main/java/com/obot/app/ui/bridge_home_activity.kt:47|
|t0182_test_f0001|important|已修|删除恒真断言行，模型不打包断言保留真实判定|tests/unit/test_verify_apk_flavors.py|
|t0182_test_f0002|important|已修|三脚本 simulate 样本改 standalone，契约测试补 edition 值断言与 ps1 静态负向断言|tests/unit/test_user_skill_contract.py:41|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足
- 测试：`test_cmd` 全量通过（Python py_compile + `pytest tests/unit` 482 passed 后契约修复复跑通过、Gradle standalone assemble/packageStandaloneRelease/单测/lint 通过且 standalone APK 结构门禁通过、模板契约测试 416 passed）；Round 1 修复后定向复跑 `test_verify_apk_flavors` + `test_user_skill_contract`（11 passed）与 JVM 五类（ApiStandaloneRouting/ApiFullSurface/BridgeHomeUi/ReadinessCheckup/LanDiscovery）通过
- 黑盒：MEIZU 20（192.168.31.78:38643）安装 standalone Debug APK 后启动 MainActivity 并重定向极简面板，面板三项就绪与外设行真机渲染；`GET /v1/health` 与 `/v1/device` 回 `edition=standalone`；确定性设备回归 `test_testapp.py` 11/11 通过；Round 1 修复后重建安装并复验 health 仍回 standalone
- review：full 双路 Round 2 均 PASS（code/test 0 新 finding；Round 1 五条 finding 已修并由复审逐条核实消除）
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- bridge 变体删除：单 flavor 构建、变体端点门禁删除且极简运行时门禁保留、麦克风权限不再被清单移除、极简面板仍为 standalone 主页重定向目标、固件资产只剩 standalone 合一镜像。

### 长期文档闭环

- specs_index：`docs/specs/lan_bridge_fleet_control.md` front matter `tasks` 已登记 t0182，变体章节与系统定位已更新为单变体口径；`docs/blueprint/testing.md`（test_cmd 与结论段）、`docs/blueprint/architecture.md`、`docs/guides/open_api.md`、`README.md` 同步更新。
