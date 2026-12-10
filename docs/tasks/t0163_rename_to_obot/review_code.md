# Task review t0163（reviewer_focus: 代码）

- task：`t0163_rename_to_obot`
- spec：`docs/tasks/t0163_rename_to_obot/task.md`
- diff_anchor：`7816ec62e501e80249082aac06e9b14137f82c1a`
- target：`git diff 7816ec62e501e80249082aac06e9b14137f82c1a`
- round：1
- reviewed_at：2026-12-11T03:56:22+08:00

## Round 1

reviewed_scope: 40cd0d0433f474be

## Findings

### t0163_code_f0001 - AC-0003 打勾超出已证实现面：安装/导入/发现段未达仍标完成

- 严重度：important
- 锚点：AC-0003
- 位置：`docs/tasks/t0163_rename_to_obot/task.md:37`、`docs/tasks/t0163_rename_to_obot/progress.md:53`
- 问题：AC-0003 已打勾，但条文内自认核心从句未达——新包安装因安全锁 `INSTALL_FAILED_USER_RESTRICTED` 失败，导入恢复、开启电脑控制、新 mDNS 发现与 `health` 可达均未执行，承接 draft `t0171`；板固件物理设备仍为旧 meta 构建。登记偏差加承接任务不等于 AC 满足，打勾状态使未达段看似已覆盖。另条文称备份「sha256 见 progress」，但 `docs/tasks/t0163_rename_to_obot/progress.md` 全文无 sha256 值、无 826 字符留证，仅收尾报告一行「导出成功留证」自述。代码面（新包名、mDNS 名、meta 双侧字符串）确已改名一致，但 AC-0003 是部署结果 AC，本轮无交付内容支撑其已完成。
- 建议：撤回 AC-0003 打勾（或拆为已证备份段与设备迁移段）；`t0171` 完成后凭安装回执、导入回读、新 mDNS 发现与 `health` 证据及备份 sha256 原值重新打勾。

### t0163_code_f0002 - 环境变量名机械替换叠字 `OBOT_BOT_API_TOKEN`

- 严重度：minor
- 锚点：行为缺陷（命名误导，无功能分叉）
- 位置：`tests/e2e/run_regression.py:392`、`tests/unit/test_e2e_regression.py:410`、`docs/blueprint/testing.md:65`
- 问题：原名 `OMNI_BOT_API_TOKEN` 按 `OMNI→OBOT` 机械替换得 `OBOT_BOT_API_TOKEN`，与本仓品牌（Skill `obot-api`、`obot-open-api`）不一致的叠字拼写。仓内脚本、单测与文档三处一致引用，当前功能无分叉，但名称误导且是本轮机械替换残留，与「obot-bot 类错误已清除」口径不完全一致。
- 建议：改名 `OBOT_API_TOKEN` 并同步三处引用（本轮未发布，改名成本为零）。

### t0163_code_f0003 - `.opencode` 命令描述仍称 Bearer Token 鉴权，与零鉴权现行契约矛盾

- 严重度：minor
- 锚点：文档与实现不一致
- 位置：`.opencode/commands/obot-api.md:2`
- 问题：本轮改名再生该命令文件头（skill 名已更新），但 description 仍称「Bearer Token 鉴权、任务级异步下发」，与现行 Skill `局域网零鉴权`（`.repo_template/skills/obot-api/SKILL.md:3`）及零鉴权决策矛盾，误导经 `/` 入口调用者。属触及文件内的过期描述。
- 建议：同步描述为零鉴权口径，或改为与 Skill frontmatter 同源生成。

## 结论

- 本轮新发现：3 条（important 1、minor 2）
- 未进表的提示：文件过大/圈复杂度无命中——本轮为纯改名 diff（328 文件，插入≈删除），触及文件无净增堆大；`docs/handoff.md:7` 与 `:20` 两处 `omni` 为本地路径字面量，属 AC-0001 豁免项，已核；vendored `com/k2fsa/**` 零改动且 `omnilingual` 仅存于该豁免区，App 侧无调用方，已核。
- 总体判断：改名实现面一致干净——包树/namespace/applicationId、Manifest 相对组件名与全限定名校验脚本、广播 action 与 `obot://`/`obot-test://` 深链、mDNS `_obot._tcp`（App、两份 Skill、三平台发现脚本）、固件 `OBOT_FW_META` 与 `obot::` 命名空间（固件源码、App 正则、同步脚本、宿主测试四侧一致）、签名环境变量与 `obot.release.*`、symlink 模式 120000 且指向正确、`.repo_template` 改动限于 Skill 改名四项，均无残留与分叉；但 AC-0003 打勾超出已证范围，含 TICK-VOID，故 FAIL。
- 系统性 follow-up：设备迁移后段承接已有 t0171，无新增建议。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。现行面 `omni|aiou` 二进制含模式零命中（豁免区外仅 `docs/handoff.md` 两处本地路径字面量）；`com.obot.app`/`com.obot.testapp`、mDNS、深链、Skill 与分发包路径逐项一致核过。
- AC-0002：TICK-VALID，trust_prior。静态核对命名空间/宏 `OBOT_HOST_TEST`/meta 四侧一致且测试文件纯改名保结构；双变体构建与全量单测未重跑（本轮静态审查约束），依赖实施侧门禁与 aapt2 输出。
- AC-0003：TICK-VOID，trust_prior。安装/导入/发现/health 段 AC 自认未达且备份 sha256 在 progress 无原值，打勾超出交付证据本身。
- AC-0004：TICK-VALID，trust_prior。本仓 `.repo_template` 副本与 registry/usage/软链/命令引用一致已核；模板仓 issue 编号外部不可独立复验，依赖实施侧记录。

coverage = 1 / 4

建议合并前人工抽查 trust_prior 项。

verdict: FAIL

## Round 2 (2026-12-11T03:59:43+08:00)

reviewed_scope: 569548475e82d8ba

## Findings

无新 finding。

## 结论

- 前轮 finding 复核：
    - `t0163_code_f0001`（important）：已消除。用户确认偏差打勾时间戳 `2026-12-11T03:56:48+08:00` 三处一致——`docs/tasks/t0163_rename_to_obot/task.md:37` AC-0003 偏差登记、`docs/tasks/t0163_rename_to_obot/progress.md:37` 实施笔记（含 backup sha256 `d4f5d0a0e0c2384a6651ec6e84a64e69b330feb183abdc77daef0e0be0a4530c`、826 字符）、`docs/tasks/t0163_rename_to_obot/evidence/device_verify.json:6` `user_confirmation` 与 `:11` 同值 sha256；未达安装/导入/发现段及固件 meta 一致性由 `docs/tasks/t0171_obot_device_migration_verify/task.md:5` draft 承接（`task.py show t0171` status=draft 已核）。AC-0003 现按用户确认偏差登记后契约复验，设备后段本身仍为 trust_prior 而非已复跑。
    - `t0163_code_f0002`（minor）：已消除。`OBOT_BOT_API_TOKEN` 现行面零命中；`OBOT_API_TOKEN` 三处一致——`tests/e2e/run_regression.py:392`、`tests/unit/test_e2e_regression.py:410`、`docs/blueprint/testing.md:65`（该文件另见 `tests/e2e/run_regression.py:396`、`:431` 文案同名）。
    - `t0163_code_f0003`（minor）：已消除。`.opencode/commands/obot-api.md:2` description 已为「局域网零鉴权」，与源 `.repo_template/skills/obot-api/SKILL.md:3` 逐字一致；头部 `:4` 注明 repo_sync 自动生成。
- 实施笔记复核：`docs/tasks/t0163_rename_to_obot/progress.md:34` 至 `:37` 四条实施子弹真实在册（机械改名、固件重建同步、验证与模板 issue、设备迁移偏差登记），前轮锚点回填失败已修复。
- 本轮新发现：0 条。修复面复扫（token 改名、命令再生、证据登记）无新行为缺陷；现行面 `omni|aiou` 仍仅豁免区 `docs/handoff.md:7`、`:20` 两处本地路径字面量。
- 未进表的提示：无。修复 diff 无新增分支逻辑，文件过大/圈复杂度无新增命中。
- 总体判断：前轮 1 important + 2 minor 全部消除，无未解决 critical / important，AC 复验全 TICK-VALID。
- 系统性 follow-up：设备迁移后段承接已有 t0171（draft），外部改名承接 t0170，无新增建议。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。现行面 `omni|aiou` 贪婪 grep 仅豁免区 `docs/handoff.md:7`、`:20` 两处本地路径字面量；f0002/f0003 修复未引入旧名回潮。
- AC-0002：TICK-VALID，trust_prior。静态核对包名/命名空间/meta 与 token 改名三处一致；双变体构建与全量单测未重跑（静态审查约束），依赖实施侧门禁记录。
- AC-0003：TICK-VALID，trust_prior。偏差打勾经用户 2026-12-11T03:56:48+08:00 确认，三处记录一致且 backup sha256 原值在册（`evidence/device_verify.json:11`）；安装/导入/发现/health 与固件重刷段由 t0171 draft 承接。
- AC-0004：TICK-VALID，trust_prior。本仓 `.repo_template` 副本与 registry/软链/命令引用一致（含再生命令与 Skill 源同源）；模板仓 issue #113 编号见 `evidence/device_verify.json:25`，外部项不可独立复验。

coverage = 1 / 4

建议合并前人工抽查 trust_prior 项。

verdict: PASS
