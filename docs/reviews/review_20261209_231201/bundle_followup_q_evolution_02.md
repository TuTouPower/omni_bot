# bundle_followup_q_evolution_02

## Summary

唯一持久通道成立（限模板缺陷代码修复）：.repo_template 整树硬同步（sync_dir 全量复制+删除dst孤儿，非PROTECT名一律覆盖/删除），AGENTS明文仅模板演进时修改且发现缺陷不自改不绕过、报告用户决定，t0029/t0090回执实证上游修复61b6c11随同步9f56cc1进入、本仓零实现增量且明文不改模板副本；apply单FileTransaction+干净树preflight+expected-commit+contract测试+失败全回滚为唯一写入口。PROTECT_NAMES仅sync_manifest/sync_policy元数据（不承载代码修复，policy本仓当前不存在），omni-bot-api为硬同步树内消费业务skill，d7db4f4同步已将其删除、靠4b58a06/8ba1962同步后手工恢复，非同步持久豁免，不构成代码修复例外。子项一（临时处置边界）：无正面明文——仅禁令（不自改/不绕过、报告用户）+上报停发条款（GitHub不可用停发、两份.scratch本地稿人工交接、未发布稿3天清理/移local/）+同步失败停跑回滚，未定义可临时本地打补丁的准入/标记/期限/回滚义务。子项二（通道时效/回合时长）：insufficient——仓内无SLA、无issue→fix时长台账（报告稿按设计不commit只留.scratch），仅有2026-12-02单日t0029核实+同步 anecdote与12-02至12-09六次同步提交节奏（同作者TuTouPower、manifest源为其GitHub仓），不足以证明可保证时效；工厂侧全量测试本仓无法核验（usage明示消费侧仅contract）。

## Findings

No findings.

## evidence

```json
[
  "AGENTS.md:45 `.repo_template/`「仅模板演进时修改」；AGENTS.md:57「使用 .repo_template 工具链/skills/hooks/模板文件时发现缺陷，不静默处理、不自行绕过或修改，报告用户决定」",
  ".repo_template/docs/usage.md:25 `.repo_template/scripts/`「仅模板演进时修改」；usage.md:145「工厂全量 pytest，消费默认 contract 不运行全部 Git 集成场景」；usage.md:27 `.worktreeinclude` 明文「同步不覆盖」（仓外消费资产，非模板代码修复通道）",
  ".repo_template/docs/sync.md:13「apply 是同步与迁移唯一写入口」先status/plan只读预览；sync.md:19「一次同步只开一个 FileTransaction」；sync.md:23 任一步失败整体回滚；sync.md:25「主仓工作区与暂存区必须完全干净、来源clean且SHA与plan一致」；sync.md:70-71 manifest/policy/state分工与回滚窗口",
  ".repo_template/scripts/template_sync/context.py:19-25 HARD_SYNC_DIRS=(.repo_template)、PROTECT_NAMES={sync_manifest.json, sync_policy.json}——受保护者仅元数据名；context.py:30-31 消费侧仅跑contract标记测试",
  ".repo_template/scripts/template_sync/assets.py:64-65「树对树同步：src全量复制（含覆盖），dst中src没有的非噪声条目删除」；assets.py:92-100 dst孤儿条目删除（_is_noise即NOISE/PROTECT/.pyc，assets.py:9-10）；apply.py:123-129 src缺失时整树rmtree",
  ".repo_template/scripts/template_sync/apply.py:216-221 源dirty拒绝正式同步、expected-commit不符拒绝并要求重新plan；apply.py:277-279 contract测试失败整轮回滚；apply.py:297-300 manifest resolved_commit由apply自身写入（PROTECT的实际用途）",
  ".repo_template/skills/repo-template-sync-core/SKILL.md:21「运行 apply --expected-commit {来源完整SHA}，不得跳过模板契约测试，正式写盘从该commit的Git archive快照读取」；core:19 预览须明确硬同步/共享裁定/保护项/删除候选；core:22 apply失败即停且不commit、异常走transaction rollback",
  ".repo_template/skills/template-issue-report/SKILL.md:16 只读复现或写.scratch/；:21「目标无法确认或GitHub不可用则停止发布，报告两份本地文件供人工交接」、未发布稿3天未改被repo-cleanup清理/长期保留移local/；:55「一个无关问题一对文件，不commit、不push。只写现象和期望，不读模板实现、不提供根因或修复方案」——上报通道止于现象描述，无修复承诺与时限",
  "docs/tasks/t0029_template_cleanup_pyd/task.md:15 非范围「修改消费仓模板副本绕过同步」；task.md:60/:69「模板源61b6c11修复…随同步9f56cc1进入，消费副本仅经获授权的同步事务更新」；progress.md:33,37「本仓无实现增量」「.repo_template/是模板演进资产，消费仓改动会被下次同步覆盖，故不修改模板副本」",
  "docs/tasks/t0090_template_cleanup_pyo_coverage/task.md:7「建议在上游补.pyo断言，随下一次模板同步进入消费仓。消费仓不改.repo_template/tests/」；后续12ce489（2026-12-03）同步提交实证该路径",
  "git log .repo_template/sync_manifest.json：9f56cc1(2026-12-02)、e32c68e(12-02)、12ce489(12-03)、918744f(12-06)、4b3677d(12-08)、d7db4f4(12-09) 六次同步，作者均为tutoupower、manifest源为TuTouPower/repo_template——仅证明近期同步节奏，无issue→修复回合时长/SLA记录（时效子项insufficient）",
  "例外核查：.repo_template/sync_policy.json 本仓不存在（仅sync_manifest.json在册，PROTECT实际只保manifest）；omni-bot-api业务skill位于硬同步树内（usage.md:22明文该目录「不放业务代码」），d7db4f4同步将其SKILL与registry条目一并删除，靠4b58a06/8ba1962同步后手工恢复——证明无豁免、恢复非apply保护通道，不构成模板代码修复的同步持久例外",
  "临时处置检索：AGENTS.md/sync.md/usage.md/template-issue-report/repo-template-sync-core 全文无「通道不可用时可本地临时修复」类正面条款；仅上述禁令、上报与同步失败停跑/回滚条文——临时边界无正面明文"
]
```

## result

```json
"confirmed"
```
