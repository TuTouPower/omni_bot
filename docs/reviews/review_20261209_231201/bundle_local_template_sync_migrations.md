# bundle_local_template_sync_migrations

## responsibilities

- apply 子命令在控制面锁与公共 ID 锁内执行单 FileTransaction：迁移顺序执行、硬同步写盘、Markdown 格式化、收敛校验、契约测试、state 与 manifest 推进，任一异常自动回滚
- 硬同步 .repo_template 整树与 .md_kx.toml（含 src 无则删 dst、软链目标边界校验），共享文件机械合并：AGENTS.md 两区、.gitignore/.prettierignore 托管块、MCP 按 server 键合并并占位化凭据
- entity-storage 一次性统一迁移：将 pending/旧总账并入 docs/tasks、存量 task/finding/spike/spec 与 common 状态升四位 v3、d/p/s 同号按首次提交消重、精确路径引用更新并报告裸编号
- 其余一次性迁移：legacy-state、state-root、specs-layout、retired-docs、workflow-schema、entity-created-at、goal-snapshot、conventions、agents-zones、reviews 裁剪、adr 拆分、retired-hooks
- 宿主 skills 软链修复、已删 skill 残留清理、.opencode/commands 薄层生成，及 status/plan/healthcheck/install-hooks/transaction 子命令

## interfaces

- CLI：repo_sync.py 的 init/status/plan/apply/prompt/link-skills/install-hooks/transaction/healthcheck，apply 支持 --decision/--skip-tests/--allow-dirty-source/--expected-commit
- Migration(kind, ROOTS, STATE_ROOTS) 声明式目录：findings/blockers/execute 三段，ROOTS 决定事务备份根，STATE_ROOTS 决定 common 状态备份名
- SyncContext 不可变身份：consumer/state_path/skills/commands/conventions 派生路径，source_override/checkout_override/entity_plan 仅入口注入
- FileTransaction 依赖：begin(paths,state_paths)/applied/accept/no_op/rollback，备份位于 git common dir 的 sync_transaction 目录
- 状态三件：sync_state.json（本机 common 状态）、sync_manifest.json（可移植基线，随 .repo_template 入库）、sync_policy.json（共享 user_prompts）

## dependencies

- repo_task.file_transaction/locks/documents/context/entity_schema/store/specs/goal/handoff/git_ops/validation（事务、原子写、front matter 解析、实体扫描、策略校验）
- \_id_scan（编号扫描/占用统计/分支冲突校验）、export_template（clean 源快照导出与不可分发过滤）、md_format（Markdown 格式化与收集）、skill_registry（skill frontmatter 解析）
- git 子进程（状态/历史/分支/worktree 查询，默认 30s 超时）、md_kx、pytest -m contract 契约门禁（60s 超时）

## flows

- apply：consumer_locked + id_lock → read_state/resolve_src/assert_not_self → dirty 与 expected-commit 校验 → \_preflight（工作区干净、无未结束事务、md_kx、sync_preflight 统一建实体计划）→ transaction.begin(roots+state_paths) → 按 MIGRATIONS 顺序在快照上 execute 全部迁移 → \_apply_sync_write（硬同步、软链、命令、ignore/MCP/共享）→ format → \_validate_result（再预检、实体/策略/格式豁免/提交稳定性）→ 契约测试 → 写 manifest 与 state → applied，无交付改动时 accept 或 no_op 收尾
- status/plan：只读 resolve_src 后输出硬同步、skill、共享、软链、format 豁免差异与 sync_preflight 迁移待办/阻断，URL 源首次建 .scratch 缓存
- 失败路径：apply 捕获 BaseException → transaction.rollback(automatic=True) → 展开错误链查找 leftover 并标记 restore_failed → 打印已回滚或残留混合状态警告；transaction 子命令供提交后 accept（校验单 commit、父提交、范围与指纹）
- entity-storage：build_migration_plan 一次算出全部目标/内容/引用映射 → 无管非实体删除 → findings 原子写 → spikes/tasks 先 staging 再 os.replace 落位 → pending 转双文件 task → 删旧源/总账 → specs 现读现改、引用与 common 状态升级 → 严格清理空旧目录 → \_assert_converged 后写 schema

## constraints

- 同步前工作区与暂存区完全干净（含未跟踪文件）、无未结束事务、无登记 task worktree、无未合入 task 分支；clean 源须 expected-commit 与 plan SHA 一致，dirty 源须显式 --allow-dirty-source 且不推进 last_synced_commit
- AGENTS.md 两区标记各恰一次且 end 之后无内容，apply 不支持软链 AGENTS.md；项目区原样保留、模板区整块替换
- v3 编号四位 0001~9999：t 同号多处直接阻断，d/p/s 同号按首次提交时间消重改号至占用最大值之后，pending 分配不得越过 t9999；实体 front matter 身份须与文件名一致，未知字段拒绝丢弃迁移
- .repo_template 整目录归模板所有、硬同步整树覆盖；sync_manifest.json/sync_policy.json 不随硬同步覆盖（PROTECT_NAMES），消费仓资产仅在 apply 事务内修改
- 写入 manifest 前对 remote URL 脱敏：拒绝带凭据/query/fragment 的 https URL 落盘，仅保留可移植来源

## decisions

- 单 FileTransaction 覆盖全部迁移、模板同步路径与 common 状态文件（roots 去重、state 最大备份），applied 后须单 commit 且父提交为同步前 HEAD、变更路径落在事务声明范围内才可 accept
- 实体计划在预检构建一次并注入 apply 执行，workflow 写盘以 workflow_writes 模拟前序结果，specs 在 entity-storage 第 9 步现读现改以吸收 specs-layout 已生成的新 front matter
- Strategy 1：pending 按原编号升序分配至全仓最大已占 tid 之后；已有 handoff 严格按 blob OID 与唯一父提交解析 legacy_impl_sha 无证据即阻断，仅无原始回执的 done/pending-resolved 合成 direct 回执并绑定迁移前 HEAD（sync.md 明示）
- 破坏性删除以报告+事务回滚为守卫：旧归档非实体项、陈旧索引、旧总账、retired-docs 纯旧文档、reviews 超 5 目录按计划删除，含消费定制的 retired-docs 与未管理 skill 目录则阻断
- MCP 合并已有键保留消费值、新增键先占位化 env/args/url/headers 凭据；实体引用只改精确路径与可解析相对链接，裸编号和受保护 task 历史资产只报告不改写

## evidence

- apply.py:199-205 控制面锁在前、id_lock 在后覆盖全轮 apply；apply.py:232-261 transaction.begin(roots,state_paths) 后迁移在快照上 execute 再 \_apply_sync_write
- migrations.py:117-146 声明 13 个迁移的 ROOTS/STATE_ROOTS 及固定顺序，sync.md:19-23 声明一次同步只开一个 FileTransaction 且任一步失败整体回滚
- entity_storage_migration.py:2554-2744 migrate_entity_storage 十一步落盘，第 11 步 \_assert_converged 后写 schema；2747-2756 残留总账/pending/旧布局目录即判未收敛
- shared_files.py:44-85 .gitignore 托管块替换且块外规则保留；agents_merge.py:35-43 项目区原样、模板区整块替换；assets.py:28-61 软链/目录目标与越界链接写前拒绝
- transaction.py:51-71 accept 前核对单 commit 父提交、事务范围外文件与指纹；apply.py:282-313 clean 时写 manifest 并推进 state，无交付时 applied+accept 或 no_op 收尾

## uncertainties

- 静态审阅未运行 apply 与测试：FileTransaction 的 begin/no_op/rollback 语义、atomic_write_text 拒软链行为取自同仓 repo_task 上游文件静态阅读，未实测回滚、并发与掉电场景
- --source 在 apply 终态 write_state 时会落盘覆盖 template_source，与 prompt 路径显式恢复原来源不一致；sync.md 仅给出 canonical 调用未声明持久化意图，无法静态判定为缺陷
- no_op 分支回滚 sync_state：manifest 已跟踪的常规情形会产生交付差异故走 applied，仅手动同步后树一致的旁路情形可能不推进本地 state commit，证据不足以报 finding
- export_template 与 md_format 属相邻单元未完整审阅：clean 快照相对源树的过滤/变换、格式化是否跟随嵌套软链可能使 plan 直比源树与实际写盘存在偏差
- 工厂仓可能另有 template_sync 集成测试：测试覆盖结论仅限本仓随附 contract 套件，无法确认工厂侧覆盖情况
- 未逐文件 git blame 归因：finding 基于现行代码静态证据，不区分引入版本与既存问题

## Findings

- [Medium][82] .repo_template/scripts/template_sync/apply.py:298 — sync_manifest.json 用 write_text 直写，嵌套软链目标在仓外被覆盖且回滚不可恢复

    - ID: f_templatesync_01; verification: static
    - Evidence: apply.py:298-300 (sync.consumer/'.repo_template/sync_manifest.json').write_text(...) 直接写，未做 is_symlink 检查，也未用拒软链的 atomic_write_text; context.py:25 PROTECT_NAMES 含 sync_manifest.json，assets.py:9-10 硬同步跳过该名，故已存在的本地 manifest（可为软链）不被硬同步删除或替换，一直存活到此处直写; 同文件 assets.py:28-35 的 \_reject_unsafe_target 明确拒绝对软链目标写入以防仓外覆盖，本处绕过该守卫; 事务根只校验 .repo_template 目录本身非软链，备份按 copytree(symlinks=True) 保存嵌套链接，仓库外目标内容在回滚时不会被恢复
    - Impact: 若 .repo_template/sync_manifest.json 是指向仓外文件（例如跨 worktree 共享）的软链，apply 会把 manifest 内容写进仓外目标，随后即使整轮回滚也只恢复链接本身，仓外文件已被覆写内容丢失
    - Fix: 写 manifest 前拒绝软链目标，或改用 atomic_write_text 同款语义（检测到软链即 SyncError 终止并回滚），先 unlink 再原子写亦可，但须保证不跟随链接

- [Medium][85] .repo_template/scripts/template_sync/skills_links.py:50 — 宿主 skill 占位为普通文件时修复永久跳过，与 status/healthcheck 的 convert 判定形成死结

    - ID: f_templatesync_02; verification: static
    - Evidence: skills_links.py:50-52 链接位置是普通文件时仅 reports 提示非本机制管理跳过，不写、不报错、不加入 changed; skills_links.py:327-328 symlink_status 把任何已存在的非软链目标分类为 convert，status_plan.py:198 将 convert 标注为需转软链（原内容入回滚栈）; healthcheck.py:53-59 任意非 ok 状态均报链接无效并提示运行 link-skills; apply 预检与 \_validate_result 均不校验 symlink_status，link-skills 跳过普通文件后仍以成功退出，healthcheck 永远失败且无收敛路径
    - Impact: 用户按 healthcheck/plan 指引反复运行 link-skills 或 apply 都无法修复该状态，只能靠 repair 报告的一行提示猜到需人工删文件；同名未管理真实目录则在 \_ensure_symlink 直接抛 SyncError 使整轮同步回滚，plan 却同样标注 convert 可转
    - Fix: symlink_status 区分普通文件为 unmanaged/blocker 状态并在 plan 与 preflight 中显式列为阻断项（指引人工移除或备份），healthcheck 不再指向必然跳过的 link-skills

- [Low][85] .repo_template/scripts/template_sync/shared_files.py:361 — MCP 配置解析失败仅警告跳过且合并结果被丢弃，apply 仍报成功

    - ID: f_templatesync_03; verification: static
    - Evidence: shared_files.py:361-391 模板侧或消费侧 .mcp.json 解析/结构不符时 print WARNING 后 continue，merge_mcp 返回值在 apply.py:150 被直接丢弃（不打印 merged 列表）; shared_files.py:375 占位化凭据的需审阅提示只拼进 merged 返回值，合并路径（393-401）亦只返回相对路径，均被调用方丢弃; apply.py:103-115 \_validate_result 只验迁移收敛、实体、策略、格式豁免与提交稳定性，不校验 MCP 文件可解析; status/plan 的共享单元只含 AGENTS.md 与 .gitignore（context.py:28），MCP 解析状态无任何展示面
    - Impact: 固定模板源的 MCP 文件损坏或消费仓 MCP 文件损坏时，本轮同步静默不合并 MCP 仍整体成功；模板新增 server 的凭据占位符提示也丢失，用户只能从最终改动清单猜测 MCP 文件已变更
    - Fix: 模板侧解析失败改为 SyncError fail-closed 触发事务回滚，消费侧解析失败至少列为预检阻断；打印 merge_mcp 返回的 merged 列表与占位化提示

- [Low][65] .repo_template/scripts/template_sync/entity_storage_migration.py:2713 — 外部引用更新会在 specs-layout 删除 docs/specs_index.md 后将其写回

    - ID: f_templatesync_04; verification: static
    - Evidence: specs_migration.py:227-229 specs-layout 执行后 unlink docs/specs_index.md，migrations.py:123 与 126 固定 specs-layout 先于 entity-storage 执行; duplicate_ids_migration.py:377 collect_tracked_project_files 显式追加 docs/specs_index.md 进入引用扫描; entity_storage_migration.py:2303 跳过条件只匹配 docs/specs/ 前缀，docs/specs_index.md 不以该前缀开头，故未被排除也不在 handled_rels 中; entity_storage_migration.py:2713-2715 第 9 步对 reference_updates 无条件 atomic_write_text，不复核目标是否已被前序迁移删除
    - Impact: 若 specs_index.md 正文含命中精确路径映射的旧路径，引用更新会在索引已删除后用原子写把它重建，随后收敛校验再次报告 specs-layout 待办使整轮 apply 回滚，该类仓库永远无法一次同步成功
    - Fix: 引用扫描排除 docs/specs_index.md（与其它已删旧布局文件同处理），或第 9 步写前复核文件仍存在且未被前序迁移声明删除

- [Low][90] .repo_template/scripts/template_sync/shared_files.py:435 — AGENTS.md 处理完成提示沿用旧标题协议说法，与两区合并实现不一致

    - ID: f_templatesync_05; verification: static
    - Evidence: shared_files.py:433-435 注释与 print 声称按标题协议处理：开发原则强制更新，目录规则交 agent 合并，项目介绍保留; agents_merge.py:35-43,76-94 实际实现是两区协议：项目区（begin 前）原样保留，模板区整块替换，不存在按标题强制更新开发原则或交 agent 合并目录规则的逻辑; sync.md:7 权威描述亦为两区规则：begin 前原样保留、begin/end 间整块替换、end 后不得有内容
    - Impact: apply 输出误导操作者对 AGENTS.md 变更归属的判断（以为开发原则来自模板强制更新、目录规则待 agent 处理），审阅同步 commit 时可能错误处置项目区内容
    - Fix: 将提示改述为两区协议结果（项目区保留、模板区已替换），删除标题协议旧注释

- [Low][70] .repo_template/scripts/template_sync/apply.py:278 — apply 门禁只跑 contract 标记测试，本仓随附套件无模板同步迁移的直接覆盖

    - ID: f_templatesync_06; verification: static
    - Evidence: context.py:31 CONSUMER_TEST_COMMAND 固定 pytest -q -m contract，apply.py:277-281 skip-tests 时只打印跳过提示; 本仓 .repo_template/tests 中仅 test_contract_suite.py 导入 gates/context 常量、test_format_exempt.py 导入 shared_files 的 format 助手；全仓 tests 搜索无 entity_storage_migration/apply/skills_links/state_root_migration 的导入或调用; entity_storage_migration.py 单文件 2756 行且含事务内十一步写盘，apply 事务回滚与迁移收敛路径均无对应集成测试模块
    - Impact: 消费仓 apply 的契约门禁无法拦截迁移器、回滚与软链修复的回归，只能依赖同步后收敛校验兜底；工厂侧若另有测试本仓也无法核实覆盖
    - Fix: 随附可分发的 contract 集成测试（临时消费仓跑 status/plan/apply、二次 apply 幂等、注入失败回滚、软链转换守卫），或确认工厂测试清单并记录发布门禁证据

- [Low][78] .repo_template/scripts/template_sync/entity_created_at_migration.py:53 — created_at 迁移反复丢弃已注入实体计划并重建全量计划，预检对每项迁移重复只读计算

    - ID: f_templatesync_07; verification: static
    - Evidence: entity_created_at_migration.py:50-56 \_entity_storage_converged 显式 replace(entity_plan=None) 后调用 entity_storage_migration_status，后者在无计划时走 build_migration_plan 全量构建（entity_storage_migration.py:2481）; preflight.py:40-42 已构建 entity_plan 供 entity-storage 使用，created_at 的 findings/blockers/execute 每次 \_build_plan 都再触发一轮全量实体扫描; migrations.py:74-75 blockers 对多数迁移以 write=False 再跑一遍 \_run，与 findings 阶段刚算出的结果重复（adr 的 git log 逐条取日期、workflow 全量扫描、specs 全量规划、goal 的 scan_tasks）; duplicate_ids_migration.py:193-198 同号候选逐条调用 first_added_timestamp 发起 git log 子进程
    - Impact: status/plan/apply 在实体多或 git 历史长时重复数轮全量扫描与子进程调用，耗时随历史线性放大且每次 git 调用上限 30s，慢机上可能触发超时误报为数据阻断
    - Fix: 按工作区指纹缓存单轮预检内的收敛结论与各迁移 findings，created_at 收敛判断复用预检计划并仅在 entity-storage 执行后的终态重建一次

- [Low][80] .repo_template/scripts/template_sync/reviews_migration.py:90 — review 目录为软链时计划仍列为删除候选，执行 rmtree 抛错使整轮同步靠回滚收场

    - ID: f_templatesync_08; verification: static
    - Evidence: reviews_migration.py:31-33 _dirs 以 path.is_dir() 收集 review_\*，未排除 is_symlink 的条目，与 workflow/entity 收集器拒绝软链目录的守卫不一致; reviews_migration.py:86-90 执行先 move 保留项再对删除候选 shutil.rmtree(path)，对指向目录的软链 rmtree 抛 OSError 而非解除链接; reviews_migration.py:73-78 status 直接以计划的 deletions 作为待删除清单输出，不校验候选可删除性
    - Impact: 只要有一个超量 review\_\* 是软链目录，plan 宣称将删除、apply 却在已搬移保留目录后失败并整体回滚，每次同步重复同一失败点且错误信息不指向软链候选
    - Fix: \_plan_reviews 排除或显式阻断软链 review 目录（软链删除候选改用 unlink 解除链接），status 将其列为人工处理项而非可自动删除

## views

```json
{
  "security": {
    "status": "completed",
    "reviewer": "subagent_local_template_sync"
  },
  "correctness": {
    "status": "completed",
    "reviewer": "subagent_local_template_sync"
  },
  "contracts": {
    "status": "completed",
    "reviewer": "subagent_local_template_sync"
  },
  "performance": {
    "status": "completed",
    "reviewer": "subagent_local_template_sync"
  },
  "design": {
    "status": "completed",
    "reviewer": "subagent_local_template_sync"
  },
  "robustness": {
    "status": "completed",
    "reviewer": "subagent_local_template_sync"
  },
  "tests": {
    "status": "completed",
    "reviewer": "subagent_local_template_sync"
  },
  "documentation": {
    "status": "completed",
    "reviewer": "subagent_local_template_sync"
  }
}
```

## files_reviewed

```json
[
  ".repo_template/scripts/template_sync/__init__.py",
  ".repo_template/scripts/template_sync/adr_migration.py",
  ".repo_template/scripts/template_sync/agents_merge.py",
  ".repo_template/scripts/template_sync/agents_zone_migration.py",
  ".repo_template/scripts/template_sync/apply.py",
  ".repo_template/scripts/template_sync/assets.py",
  ".repo_template/scripts/template_sync/cli.py",
  ".repo_template/scripts/template_sync/common.py",
  ".repo_template/scripts/template_sync/context.py",
  ".repo_template/scripts/template_sync/conventions_migration.py",
  ".repo_template/scripts/template_sync/duplicate_ids_migration.py",
  ".repo_template/scripts/template_sync/entity_created_at_migration.py",
  ".repo_template/scripts/template_sync/entity_storage_migration.py",
  ".repo_template/scripts/template_sync/gates.py",
  ".repo_template/scripts/template_sync/goal_snapshot_migration.py",
  ".repo_template/scripts/template_sync/healthcheck.py",
  ".repo_template/scripts/template_sync/hooks.py",
  ".repo_template/scripts/template_sync/legacy_ledgers.py",
  ".repo_template/scripts/template_sync/migrations.py",
  ".repo_template/scripts/template_sync/preflight.py",
  ".repo_template/scripts/template_sync/retired_docs_migration.py",
  ".repo_template/scripts/template_sync/reviews_migration.py",
  ".repo_template/scripts/template_sync/shared_files.py",
  ".repo_template/scripts/template_sync/skills_links.py",
  ".repo_template/scripts/template_sync/source.py",
  ".repo_template/scripts/template_sync/specs_index_migration.py",
  ".repo_template/scripts/template_sync/specs_migration.py",
  ".repo_template/scripts/template_sync/state.py",
  ".repo_template/scripts/template_sync/state_root_migration.py",
  ".repo_template/scripts/template_sync/status_plan.py",
  ".repo_template/scripts/template_sync/transaction.py",
  ".repo_template/scripts/template_sync/workflow_migration.py"
]
```
