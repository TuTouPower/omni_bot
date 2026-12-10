---
tid: "t0163"
slug: "rename_to_obot"
title: "全量改名 obot：目录、软件、工程与 GitHub 仓库名，清除旧名"
kind: "entry"
created_at: "2026-12-10T21:43:09+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0163_rename_to_obot"
worktree: ""
review_level: "full"
review_limit: "5"
verify_limit: "5"
diff_anchor: "7816ec62e501e80249082aac06e9b14137f82c1a"
spec_source_sha: "6d4b63c65384af76eeb21a83504cd48c2f606253"
depends_on: ""
conflicts_with: ""
note: ""
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

- 2026-12-11T02:27:16+08:00 | promoted: draft -> todo (review_level=full)
- 口径定案（用户 2026-12-11 确认）：现行面零命中、历史冻结；本仓改名并上报模板仓；GitHub 仓库名与本地目录暂缓（承接 t0170）。AC-0001 豁免项：vendored sherpa 绑定 `com/k2fsa/**`（JNI 按字段名绑定不可改名）、`docs/handoff.md` 本地路径字面量、GitHub 名称字面量。
- 机械改名：包树 `com/aiou/agent`→`com/obot/app`、`com/aiou/testapp`→`com/obot/testapp`（含 test/testBridge/debug 源集）git mv；类/文件 `AiOuAccessibilityService`→`ObotAccessibilityService`、`OmniVisualAndEndToEndTest`→`ObotVisualAndEndToEndTest`、`aiou_notification_*`→`obot_notification_*`；Skill 目录 `omni-bot-api`→`obot-api`（.repo_template 源、.agents/.claude 软链、.opencode 命令）与用户分发包 `omni-bot`→`obot` git mv；内容有序替换（长串优先至通配 omni/aiou，本地路径与 GitHub 字面量先保护后恢复）；残留 `obot-bot` 误替换与大写 `AIOU_` 变体二次修正。现行面复扫：`omni` 仅 handoff 受保护字面量 2 处，`aiou` 零命中。
- 固件：`AIOU_FW_META`/`AIOU_FW_VERSION`/`AIOU_HOST_TEST`/`aiou::` 命名空间与固件源码、App 解析、同步脚本、测试全量改 OBOT；以改名源码重建 unified（1244448 B，sha256 69a893c7b5466a23e788ad8efcc1d744787a7880684cce7b94b2232e71195361）与 generic-4m（787776 B，sha256 e18e82bd55038dcbb8f3bc59df2ff88cf937479497ea571b341825fc7e1260b3）并重新同步双资产校验通过。板现运行旧 meta 固件（控制面不受影响，ota 版本走升级提示路径），重刷/OTA 一致性承接 t0171。
- 验证：`aapt2 dump badging` 双变体 `com.obot.app`、testapp `com.obot.testapp`、label「欧宝」保留；全量 `test_cmd` 通过（Python 482、Gradle 双变体 JVM/assemble/lint、模板 contract 416）。模板仓 issue https://github.com/TuTouPower/repo_template/issues/113 已提。
- 设备迁移：改名前旧包 API 导出加密备份成功——826 字符，backup sha256=d4f5d0a0e0c2384a6651ec6e84a64e69b330feb183abdc77daef0e0be0a4530c（口令仅存本机 scratch 不入库）；新包安装两次被安全锁拒 `INSTALL_FAILED_USER_RESTRICTED`（含 dismiss-keyguard+滑动尝试后），导入/开启控制/发现段承接 t0171（本提交纯新增合法 draft）。旧包 `com.aiou.agent` 未动、仍在服务。AC-0003 偏差打勾经用户于 2026-12-11T03:56:48+08:00 在 Round 1 审查门禁明确确认（AC 文本、progress 本条与 `evidence/device_verify.json` 三处一致）。

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round N (YYYY-MM-DDThh:mm:ss+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0000_code_f0000|critical/important/minor|已修/遗留/撤回|一句话|文件:行 / tNNNN|

### Round 1 (2026-12-11T03:55:22+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0163_test_f0001|important|已修|用户确认偏差打勾入册（AC 文本+progress+evidence 三处一致）|docs/tasks/t0163_rename_to_obot/task.md|
|t0163_code_f0001|important|已修|同上；backup sha256 原值已落 evidence 与本节笔记|docs/tasks/t0163_rename_to_obot/evidence/device_verify.json|
|t0163_code_f0002|minor|已修|OBOT_BOT_API_TOKEN 去叠字统一 OBOT_API_TOKEN|tests/e2e/run_regression.py|
|t0163_code_f0003|minor|已修|命令薄层经 repo_sync link-skills 再生为零鉴权描述|.opencode/commands/obot-api.md|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足（含 AC-0003 登记偏差，承接 t0171）
- 测试：全量 `test_cmd` 收尾复跑（Python 单测 + Gradle 双变体 assemble/JVM/lint + 模板 contract）；`aapt2` 包名核验通过
- 黑盒：改名前备份导出成功留证；新包安装/导入/发现段因安全锁未达登记（`INSTALL_FAILED_USER_RESTRICTED`），承接 t0171
- review：full 级 Round 1（code 3 条+test 1 条已修），Round 2 复审后 finish
- AC 判定：见 `task.md` 行内打勾

### 结果摘要

- 现行面英文标识全量改 obot（包名、Skill、分发包、服务名、固件 meta 与命名空间），双变体构建门禁全绿；外部改名与设备迁移后段分别承接 t0170、t0171。遗留只引 t0170、t0171 与模板仓 issue #113。

### 长期文档闭环

- specs_index：`docs/specs/lan_bridge_fleet_control.md` front matter `tasks` 已含 t0163。无 spike。
