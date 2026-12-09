# bundle_followup_q_evolution_04

## Summary

归属与覆盖层可裁定：新增链接存在性与 handoff 新鲜度门禁归消费仓 tests/unit/test_docs_consistency.py（经 docs/blueprint/testing.md test_cmd 的 pytest tests/unit -q 运行），不归 .repo_template 的 pre-commit/md_format/contract 套件（后者仅模板仓维护、且现只管格式与工具链契约）；覆盖仅现行层（README/AGENTS 非模板区/handoff/blueprint/specs/guides/findings 的相对链接），历史层 docs/tasks/\*\* 与 docs/reviews/review\_\*/\*\* 只加 superseded/迁移注记不回写正文。现行层失效抽样：20 个现行入口文件 9 条相对链接 0 失效，另有 1 处正文手写路径失效（blueprint/architecture.md:50 src/app/agent）；历史层合计 125+108+211（单位不一，见 evidence）。handoff 新鲜度须在现行四测的祖先校验上加与 HEAD 的距离上限，不得用严格相等（自引用悖论）。

## Findings

No findings.

## evidence

```json
[
  "归属-消费仓侧：docs/blueprint/testing.md:7 verification_policy=project_configured、:43-47 test_cmd 为 pytest tests/unit -q && gradle ... && pytest .repo_template/tests -q -m contract，故扩 tests/unit/test_docs_consistency.py 自动进入 test_cmd，无需改模板；.repo_template/tests/test_contract_suite.py:94-107 在 project_configured 时跳过模板默认命令检查，证实消费仓可自定 test_cmd",
  "归属-模板侧不可在此裁：.repo_template/docs/usage.md:25 .repo_template/scripts 仅模板演进时修改（AGENTS 写权表 .repo_template 仅模板演进时修改）；contract 套件为冻结白名单 .repo_template/tests/test_contract_suite.py:23-41 CONTRACT_MODULES 17 模块、:76-91 assert 收集结果与白名单全等，往 .repo_template/tests 加测须上游模板仓改并同步白名单，非本仓可单方裁定；pre-commit/md_format 同属模板资产（hooks 由 repo_sync install-hooks，usage.md:71）",
  "现行门禁覆盖-pre-commit：.repo_template/hooks/pre-commit:144-176 仅三件——validate_snapshot_ids/merge_sources 编号形状、review 保留上限(≤5)、managed_markdown_check（:60-86 查暂存的 docs/handoff.md 非空与 docs/tasks/*/task.md 标题序列，见 scripts/repo_task/documents.py:405-416，handoff 仅 strip 非空）与 staged_md 格式漂移（md_format.format_paths check=True:168）；不解析相对链接、不验任何路径存在性、不验 handoff branch/head_commit",
  "现行门禁覆盖-md_format：.repo_template/scripts/md_format.py:145-213 format_paths 只跑 md_kx --check 判格式漂移，缺二进制硬失败；黑名单 :30-39 仅 docs/archive/、.scratch/、factory_docs/{archive,reviews,reflections,audits} 历史证据目录豁免格式，docs/tasks 与 docs/reviews 不在黑名单但格式 ≠ 链接存在性；doctor_cmd(testing.md:27-35) 仅 pytest --collect-only -m contract + command -v md_kx/g++/c++",
  "现行门禁覆盖-contract 套件：test_contract_suite.py 五测只验 marker 注册、收集与白名单一致、testing.md 默认命令形态、sync apply 调用命令、skill registry 与 Python 版本（:69-162）；其余 16 模块为 task 文档/validation/spikes/findings/entity_schema/tooling 契约，无一扫描消费仓 README/blueprint/handoff 的链接或 handoff 时效",
  "现行门禁覆盖-test_docs_consistency 四测断言（tests/unit/test_docs_consistency.py 全文 95 行）：①:43-54 只断言 README 中恰一条 src/testapp 链接且含 build.gradle.kts（单点硬编码，非全量链接扫描）；②:57-67 handoff 断言 branch 正则、40 位 head_commit、ref 可解析、cat-file 存在、merge-base --is-ancestor——只验祖先不验距离/时效；③:70-79 README 固件节字符串包含/排除；④:82-95 handoff 已完成/未完成节字符串断言（含未烧录/3.3 等瞬时措辞，f_hostunit_09 已记其脆弱性）。四测均不以当前 HEAD 距离或任一其他相对链接存在性为断言",
  "handoff 时效实证复核：git rev-list --count ceb1a3f..HEAD=19（HEAD=dc722c4，handoff.md:9 ceb1a3fa...），is-ancestor 返回 0 仍过测，f_docscurrent_01 同口径（结论后又多 t0143 一提交）——证伪当前门禁能检出陈旧快照",
  "失效链接分层计数（用本轮 findings，不重扫全部）：现行层——docs_current 单元静态扫 241 条相对链接中 125 条死链全部位于 docs/reviews/review_20261203_development_rules/review_development_rules.md，其余现行文件死链 0（local_docs_current_root.json evidence 与 f_docscurrent_02）；本轮定向抽样复核（README/AGENTS/handoff/spec/blueprint 4+decisions/guides/findings 共 20 文件）9 条相对链接 0 失效，与 findings 一致；现行层唯一路径级失效是正文手写路径 1 处：blueprint/architecture.md:50 src/app/agent 工作区不存在（f_docscurrent_08，本轮 exists 复核=False），属反引号/正文路径而非 Markdown 链接，纯链接校验会漏检",
  "失效链接分层计数-历史层（单位不可直接相加，任务口径 125+108+211）：125=旧 review 台账一条文件的相对链接数；108=早期 task 中 108/112 个 review 文件页头三位目录名死链文件数（175 处出现，f_docstasks_e_01，另含 t0030 两条真相对链接失效）；211=早期 task 反引号路径 211 个不同路径（1879 处出现，主因 com.aifei→com.aiou 更名 101 路径与已删 Mac 脚本 e2e_agent.py/agent_runtime.py/screen_receiver.py，f_docstasks_e_06）；晚期 task 另计 ~1477 处引用中 41 个不同路径不存在（local_docs_tasks_late evidence，归因已删脚本/.scratch/gitignore 资产）。按任务聚合口径 444 计，现行层 Markdown 死链占比 0/444，正文手写路径 1/444≈0.2%，历史存档 >99.7%",
  "政策面（不回写历史-无统一明文）：在 .repo_template/docs/usage.md、sync.md 与 AGENTS.md 中检索不回写/不改写/superseded 注记/横幅，无统一条款明文；最接近的明文是 usage.md:11 task.md/progress.md/handoff.json/review_*.md 属受保护核心资产禁止跨 task 篡改（worktree 仅纯新增旁支 draft）、usage.md:15 handoff 固定单文件快照历史由 Git 保存、sync.md:36 历史 done handoff.json 血缘保真、md_format.py:30 黑名单注释把 archive 定性为已跟踪历史证据；spike 以 superseded 状态原位流转（usage.md:13）仅限 spike",
  "政策面-操作口径由本轮 findings 给出且互相一致：f_docstasks_e_02 对 t0001/t0007/t0043 加 superseded 横幅保留原文不改写 AC，f_docstasks_e_06 只加一页路径迁移注记不改写历史证据原文，f_docstasks_l_02 对 t0131 背景加 superseded 注记指向 t0130，early 单元 constraints 明示正文不应回写改史宜加迁移/取代注记；故新门禁实施时须把排除清单与只加注记不回写一句写进 testing.md verification_notes 与测试 docstring 落为明文，否则 444 项历史失效会被后续审阅反复重报",
  "裁定：覆盖层=现行入口层（根 README.md、AGENTS.md 非 repo-template 段、docs/handoff.md、docs/blueprint/**/*.md、docs/specs/*.md、docs/guides/*.md、docs/findings/*.md 的相对链接，剥 # 片段、跳 http/mailto/纯锚点；正文手写代码路径可作第二阶段同层扩展，先解 architecture.md:50 一处）；明确排除 docs/tasks/tNNNN_*/**、docs/reviews/review_*/**、docs/archive/**、docs/spikes/**、docs/research/**、.repo_template/**；归属=消费仓 tests/unit/test_docs_consistency.py 新增两测并在 testing.md verification_notes 写明分层政策，handoff 新鲜度断言改为祖先成立且 head_commit→当前 ref 的提交距离 ≤ 小阈值（不得 =0 严格相等，handoff 与代码同提交含自引用不可能；ref 缺失时按 f_hostunit_09 跳过距离项只验格式），不进 pre-commit（暂存集漏检 HEAD 漂移且会拦截无关提交）、不进模板 contract 套件（须上游同步，收益不抵全消费仓成本）；历史 444 项只按 findings 既定方案加 superseded 横幅/迁移注记页，不批量回写 task 正文"
]
```

## result

```json
"confirmed"
```
