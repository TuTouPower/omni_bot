# bundle_local_template_tests_docs_skills_misc

## responsibilities

- 模板自有测试（.repo_template/tests 17 个 contract 模块 + git_env_support/review_support 夹具）：直接 import repo_task/template_sync 与顶层脚本模块，以真实 git 子进程与临时目录树验证状态机、编号、清理、review 门禁与看板逻辑
- 模板 docs：architecture/recovery/sync/usage 为工作流与同步规程权威，review_prompts 四模板为渲染器输入，task_template/spike_report_template 为条目骨架
- skills：registry.json 声明 13 个 skill 的角色/模型可调性与 8 条父子调用边，SKILL.md 正文 + agents/openai.yaml 构成双宿主触发门禁；omni-bot-api 为本项目专属技能契约
- hooks：pre-commit（pre-merge-commit 为其软链副本）做编号/review 保留/受管 Markdown/格式只读校验，commit-msg 做 merge 来源与编号校验
- 顶层脚本：\_id_scan 统一编号分配与快照校验，md_format 为 md_kx 包装（黑名单规范化+回滚快照），render_review_prompts 从锁定 SHA 渲染 reviewer prompt，repo_cleanup 为机械化清理执行器，findings/spikes/repo_state/repo_sync/skill_registry/export_template/track_worktree 为各域入口

## interfaces

- CLI 入口统一经 \_runtime.require_python（Python >=3.15.2）与 run() 收口退出码：task.py/findings.py/spikes.py/repo_sync.py/repo_cleanup.py/md_format.py/render_review_prompts.py/repo_state.py/skill_registry.py/export_template.py/track_worktree.py
- repo_cleanup scan 输出计划凭证（类别+keep+全部候选路径/内容摘要的 SHA-256），apply 以 --plan-token 复核后删除；默认类别 pycache/pytest/logs/os/editor/scratch，node/artifacts/data 须点名
- skill_registry.py 以 registry.json 为唯一角色/调用图来源，校验 frontmatter 门禁字段与 Codex agents/openai.yaml 策略，并把生成表写回 usage.md 的 skill_registry 标记区
- render_review_prompts.py 以 --tid 为唯一入口，从 spec_source_sha 锁定模板与基线，注入契约区/上下文区并校验 ## 输出格式 不含本机绝对路径占位符
- hooks 经 install-hooks 设置 core.hooksPath 指向 .repo_template/hooks（本仓 git config 已如此配置）；pre-merge-commit 在工作区为指向 pre-commit 的软链

## dependencies

- 全部脚本依赖同目录 repo_task/ 与 template_sync/ 共享层（context/documents/git_ops/locks/store 等，属其他审阅单元，本单元仅作上下游核对）
- md_format 强依赖 PATH 上的 md_kx 二进制，缺失硬失败；格式风格读 .md_kx.toml
- repo_cleanup 的 scratch 归属判定依赖 repo_task 的任务发现（主仓/worktree/未合入分支）与 git_common_lock 控制面锁
- \_id_scan 编号分配依赖 git 公共目录排他锁与 entity_schema v3 声明，扫描本地分支/远端跟踪 ref/tag/可达历史/全部登记 worktree 磁盘与 index

## flows

- 清理流：scan（分类匹配→保护名单→scratch 三天归属→计划凭证）→ 用户/agent 核对 → apply（同参数重扫核验凭证→apply_delete 二次查 keep 与软链真实位置→删除）
- 格式化流：collect_all/collect_changed 选文件并扣黑名单→\_canonical_rel 规范化与越界拒绝→逐文件 md_kx→失败时快照回滚
- 渲染流：resolve_task_location→load_review_templates(锁定 SHA)→校验 diff_anchor/契约区→drift 基线比对→指纹计算→占位符替换→stdout 或 --out-dir 写盘
- 提交流：pre-commit 校验编号快照/review 保留 5 目录/受管 task.md 与 handoff→暂存 .md 与工作区一致性→md_format --check；commit-msg 校验 merge 来源协议与编号
- 技能流：registry 声明→validate_skill_entry 校验每技能 frontmatter 与 openai.yaml→render_registry 校验调用边在父正文有依据→生成 usage 表

## constraints

- Python 3.15.2+ 为工具链最低版本（\_runtime.py 单一定义），测试套件在低版本直接失败而非降级
- 实体编号四位 0001~9999，0000 仅模板占位；entity_schema.json version 3 与代码 schema_document() 一致（test_entity_schema 锁定）
- scratch 有主草稿保留 3 天（OWNED_GRACE_SECONDS），无主直接清理；任务损坏或不在主仓默认分支/登记 task worktree 时整类跳过 scratch
- docs/reviews/review\_\* 保留最近 5 个，超限由 pre-commit 阻断新增并由 sync apply 内置迁移裁剪
- hooks 只读不改写 index/文件；格式漂移须先运行 md_format 修复再提交
- render 的 --out-dir 必须在仓库内且不得落 docs/tasks/（prompt 含本机绝对路径）

## decisions

- 清理凭证设计：绑定类别/keep/候选内容摘要防同数替换（test_repo_cleanup 有同数替换与同长改写回归），但保留免凭证 apply 快捷入口（见 f_templatemisc_01）
- 受控 git 环境单源：\_id_scan/md_format/repo_cleanup/repo_state 统一复用 git_ops.controlled_git_env（test_tooling_guards 锁定），export_template 未纳入（见 f_templatemisc_09）
- 黑名单判定基于 resolve 后的规范相对路径并做大小写折叠，防 ./、../ 与大小写变体绕过；render 的 docs/tasks 落点判定未做同等折叠（见 f_templatemisc_04）
- 模板测试分层：消费仓 contract 套件只收 17 模块白名单（test_contract_suite 强制集合相等），工厂全量测试在产物树外，本单元无法核验其覆盖

## evidence

- registry 与实际技能一致：静态比对 registry.json 的 13 个键与 skills/\*/SKILL.md 目录集合相等，6 个 model_invocable=false 技能与 6 个 agents/openai.yaml 文件集合相等，8 条调用边的子技能名均出现在对应父技能正文中
- omni-bot-api 技能端点与实现路由表抽查一致：ApiRouteSpec 清单（open_api_controller.kt:682-728）与 SKILL.md 的任务/原子/外设/设置/日志端点逐项对应，status 枚举含 blocked_non_multimodal/stopped_stuck
- cleanup 测试为真实文件系统+git 子进程回归（test_repo_cleanup.py 共 37 测试，含软链指向 local/ 与仓外哨兵、凭证同数替换/同长改写、scratch 三天过期、损坏任务整类跳过、FIFO 不打开）
- 契约测试多为直达生产导入（test_plan/test_specs/test_task_save/test_review_status/test_spikes 等直接调用 repo_task 与顶层脚本函数）；边界 mock 集中于 subprocess/指纹/HTTP handler 替身，属系统边界而非被测逻辑本身
- hooks 在工作区经 core.hooksPath=.repo_template/hooks 生效，pre-merge-commit 为 pre-commit 软链，两者内容一致；commit-msg 明确 fail-closed 单行报错，pre-commit 未对等（见 f_templatemisc_10）
- usage.md 生成表（79-108 行）与 registry.json 逐项一致，但表后散文（110 行）的技能计数遗漏 omni-bot-api（见 f_templatemisc_07）

## uncertainties

- hooks、md_format 行为、export_template、render 全流程在 shipped contract 套件中无直接用例（grep 仅见 resolve_out_dir 与一次 format_paths 调用）；工厂测试（产物树外）可能覆盖，本单元静态审阅无法核验，按指令未跑测试
- pre-commit 在 MERGE_HEAD 存在时跳过 review 保留检查（pre-commit:99-100）：合并提交场景下新增 review 目录超限不被阻断，可能是有意豁免，未作 finding
- repo_cleanup 点名 artifacts/data 时仅处理仓库根同名目录，嵌套同名目录被 general walk 按 basename 剪枝（test 只锁定了 node 嵌套点名命中），是否为有意根目录语义需维护者确认
- skill_registry 自研 YAML 子集解析器（skill_registry.py:18-184）对块标量多行与空行的处理有损；现行各 SKILL.md/openai.yaml 均为简单标量，未发现现行失效输入
- omni-bot-api 契约仅按路由表与状态枚举抽查一致，请求/响应字段级全量parity（如 settings 可改字段清单、observation 字段）未逐字段核验（属 app/api 单元深度）
- 被 patch 的 current_scope_fingerprint（test_review_status 多处）与 view_server 的 discover/compute/render 替身测试的是门禁/缓存接线本身，指纹与模型构建的真实计算由其他单元测试覆盖，本单元只确认其为边界替身而非假绿

## Findings

- [Medium][90] .repo_template/scripts/repo_cleanup.py:766 — repo_cleanup apply 的 --plan-token 可选，免凭证直接删除绕过确认门禁

    - ID: f_templatemisc_01; verification: static
    - Evidence: .repo_template/scripts/repo_cleanup.py:765-770 仅当 expected_token is not None 时才核验凭证，为 None 时直接进入删除; .repo_template/scripts/repo_cleanup.py:786 --plan-token 默认 None，--help 文案将凭证描述为可选核对项而非必需项; .repo_template/skills/repo-cleanup/SKILL.md:12,19 契约要求 apply 删除前取得用户确认并以 scan 输出的 --plan-token 执行，脚本层未强制该契约; .repo_template/tests/test_repo_cleanup.py:380-382 注释明示保留免凭证直接 apply 快捷入口，test_cli_apply_default 与 test_default_scratch_is_default_cleaned 均以无凭证 apply 删除并断言成功
    - Impact: agent 或人工运行 apply 时可跳过 scan 预览与用户确认直接删除全部候选，点名 artifacts/data/node 时为整树内容删除；计划凭证的防同数替换/防参数漂移保护在最常见的直接 apply 路径上完全不生效
    - Fix: 将 --plan-token 改为 apply 必填（argparse required 或 main 内显式拒绝缺失），并同步更新 test_cli_apply_default、test_default_scratch_is_default_cleaned 等免凭证用例先 scan 取凭证；如需保留快捷入口，应在 SKILL.md 与脚本 docstring 中一致声明且仅限默认类别

- [Low][85] .repo_template/scripts/repo_cleanup.py:587 — apply_delete 对越出仓库的路径（resolved_rel 为 None）放行删除，纵深防线失效

    - ID: f_templatemisc_02; verification: static
    - Evidence: .repo_template/scripts/repo_cleanup.py:583-588 target.resolve() 相对仓库根失败（ValueError）时 resolved_rel 置 None，随后仅当 resolved_rel is not None 且受保护才跳过，越界路径直接穿过; .repo_template/scripts/repo_cleanup.py:593-601 随后对该 target 执行 shutil.rmtree 或 unlink，无仓库边界复核; .repo_template/scripts/repo_cleanup.py:589-591 注释声称该检查是防止调用方传入未经 collect 过滤 hits 的二次防线，但含 ../ 或绝对路径的伪造 hits 不受保护（现有伪造用例只覆盖 local/ 路径）; .repo_template/tests/test_repo_cleanup.py:264-269 伪造 hits 防线用例仅覆盖 local/backup 与 local，未覆盖穿越/绝对路径
    - Impact: CLI 路径因重扫生成仓内路径暂不可达，但 apply_delete 作为公开函数被测试与未来调用方直接使用时，伪造或损坏的 hits 可删除仓库外文件/目录，与函数自身声明的二次防线矛盾
    - Fix: 解析失败（越界）应与受保护命中同等对待直接跳过；在 \_is_protected 之外增加显式 inside-repo 校验，或将 resolved_rel 为 None 视为拒绝并记录；补充 ../ 与绝对路径伪造 hits 的回归用例

- [Low][85] .repo_template/scripts/render_review_prompts.py:177 — linked_spec_summary 的关联 spec 路径未经仓库边界校验即读取

    - ID: f_templatemisc_03; verification: static
    - Evidence: .repo_template/scripts/render_review_prompts.py:177-179 从 task.md 正文取关联 spec 行后直接拼 repo.root/linked 并调用 load_spec，无 resolve/相对性/目录校验; 对照同文件 :274-281 fm 的 spec_path 有反斜杠拒绝、绝对路径拒绝与 resolve_repo_path 越界拒绝，两条 spec 路径入口强度不一致; .repo_template/scripts/repo_task/specs.py:106-112 load_spec 直接 path.read_text，不做仓库边界检查，绝对路径或 ../ 路径均可读到仓外 spec 形态文件并将标题/tasks 注入 prompt
    - Impact: task.md 指向仓外路径时渲染器读取仓外文件（或因解析失败整次渲染中止）；路径安全保证在该入口缺位，与 render 其余入口的严格校验不一致
    - Fix: linked 先经 resolve_repo_path 校验为仓库内相对路径，并限制在 docs/specs/ 下；绝对路径、含 .. 逃逸或仓外软链目标时明确报错或按无关联 spec 处理

- [Low][75] .repo_template/scripts/render_review_prompts.py:108 — --out-dir 的 docs/tasks 落点判定大小写敏感，macOS 上可绕过

    - ID: f_templatemisc_04; verification: static
    - Evidence: .repo_template/scripts/render_review_prompts.py:108 以 rel.parts[:2] == (docs, tasks) 精确比较判定禁止落点，未做大小写折叠; .repo_template/scripts/md_format.py:71-74 同类黑名单判定明确做 segment.casefold，注释说明大小写不敏感文件系统上变体不得绕过，render 未采用同等口径; .repo_template/docs/usage.md:143 声明支持 macOS（默认大小写不敏感 APFS），Docs/Tasks 变体 resolve 后仍指向同一目录却不被拦截; .repo_template/tests/test_tooling_guards.py:93-119 仅覆盖 docs/tasks、docs/tasks 本身与仓外绝对路径，无大小写变体用例
    - Impact: 以 Docs/Tasks 等变体传 --out-dir 时 prompt（含 task_dir/repo_root 本机绝对路径）被写入任务目录并可能随任务提交，恰是该检查 docstring（:94-95）要防止的泄漏
    - Fix: 判定改为大小写折叠后比较首两段（与 md_format.\_is_blacklisted 同口径），并补充 Docs/TASKS 变体回归用例

- [Low][85] .repo_template/scripts/md_format.py:137 — md_format 回滚对被删除/替换为非普通文件的情况静默跳过，与不静默跳过契约矛盾

    - ID: f_templatemisc_05; verification: static
    - Evidence: .repo_template/scripts/md_format.py:127-142 \_restore_snapshots 仅在 path.is_file() 且内容不同时恢复，文件被删或被替换为目录时既不恢复也不记入 failures; .repo_template/scripts/md_format.py:128-131 docstring 明示不允许静默跳过单个恢复失败、调用方必须把全部失败列入 MdFormatError; .repo_template/scripts/md_format.py:202-212 调用方按 failures 拼已回滚文案，静默跳过时文案声称的回滚计数与实际未恢复文件不符
    - Impact: 格式化中途失败且某文件已被 md_kx 删除或替换时，错误信息谎报已回滚，丢失文件不被报告，违反本模块自己的回滚保证
    - Fix: is_file 为假或路径类型变化应记入 failures 并在异常信息中列明；恢复计数以实际成功写回为准

- [Low][90] .repo_template/scripts/skill_registry.py:317 — skill_registry --write 以截断写直写 usage.md，违反统一原子写声明

    - ID: f_templatemisc_06; verification: static
    - Evidence: .repo_template/scripts/skill_registry.py:316-317 --write 分支用 Path.write_text 就地截断重写，无临时文件、无 fsync、无失败恢复; .repo_template/docs/architecture.md:114 声明全部权威文件写入统一使用 repo_task.documents.atomic_write_text（tmp+fsync+os.replace）; .repo_template/scripts/findings.py、spikes.py 等同类入口经 \_id_scan 发布原语原子落盘，唯独 registry 生成表回写是裸 write_text
    - Impact: 写入中途崩溃/断电会把消费仓 usage.md 留在截断状态，且生成表与正文不一致难以察觉，与模板声称的原子写不变量不符
    - Fix: 改经 repo_task.documents.atomic_write_text 写回，或复用同一发布原语；保持 --write 与无参校验的字节级一致性不变

- [Low][95] .repo_template/docs/usage.md:110 — 触发分层散文遗漏 omni-bot-api，公开技能计数与 registry 不符

    - ID: f_templatemisc_07; verification: static
    - Evidence: .repo_template/skills/registry.json:4-55 共 11 个 public 技能，其中 model_invocable=false 的公开技能为 omni-bot-api、task-auto-run、task-draft-run、task-todo-run 共 4 个; .repo_template/docs/usage.md:110 称仅 3 个公开执行入口设置 disable-model-invocation 与 openai.yaml 门禁、其余 7 个公开技能可自然语言触发，合计只覆盖 10 个公开技能; .repo_template/skills/omni-bot-api/SKILL.md:4 设置 disable-model-invocation: true 且存在 agents/openai.yaml，usage.md:86 生成表亦正确标注仅显式入口，唯独散文计数遗漏
    - Impact: 读者按散文误判 omni-bot-api 可被模型自动触发，与其显式入口契约及生成表冲突；同一规则双处定义已发生漂移
    - Fix: 散文改为 4 个公开显式入口（含 omni-bot-api）/ 7 个可自动触发，或直接引用生成表不再手写计数

- [Low][95] .repo_template/skills/repo-cleanup/SKILL.md:16 — repo-cleanup 技能引用不存在的 sync.md 章节「同步准备与 apply 事务」

    - ID: f_templatemisc_08; verification: static
    - Evidence: .repo_template/skills/repo-cleanup/SKILL.md:16,19 两次引用 .repo_template/docs/sync.md「同步准备与 apply 事务」作为事务与清理边界依据; .repo_template/docs/sync.md 实际章节为 AGENTS.md 同步分区协议、apply 内置迁移、v3 统一并轨、其它内置迁移、testing.md 单块门禁迁移、同步版本基线与回滚，无该章节（全文 grep 仅技能内两处出现该词）
    - Impact: 执行清理的 agent 按指示查找不存在的章节，事务/清理边界依据落空，只能凭技能内简述操作
    - Fix: 改为引用 sync.md 现行章节（如 apply 内置迁移/同步版本基线与回滚）或将清理边界直接写在技能/usage 内并删除死引用

- [Low][80] .repo_template/scripts/export_template.py:105 — export_template 的 git 子进程缺超时与受控环境，可被宿主 GIT\_\* 重定向

    - ID: f_templatemisc_09; verification: static
    - Evidence: .repo_template/scripts/export_template.py:104-113 git() 与 archive 调用均未传 timeout 与 env，宿主 GIT_DIR/GIT_CONFIG\_\* 会改变实际仓库（如 GIT_DIR 覆盖 -C 的发现结果）; .repo_template/scripts/export_template.py:134-151 bootstrap 的 git init/install-hooks/init 子进程同样无超时; 同仓 \_id_scan/md_format/repo_cleanup/repo_state 已统一使用 git_ops.controlled_git_env 且带 30s 超时（test_tooling_guards.py:132-142 锁定单源），export_template 是该收敛之外的例外
    - Impact: 在污染环境变量的宿主中导出可能从错误仓库打包或因 git 交互挂起无限等待，与工具链其余入口的受控执行口径不一致
    - Fix: git 调用统一走 controlled_git_env（含 GIT_TERMINAL_PROMPT=0）并加显式超时；bootstrap 同理

- [Low][80] .repo_template/hooks/pre-commit:66 — pre-commit 对非 IdScan/MdFormat 异常无单行 fail-closed 收口，与 commit-msg 口径不一

    - ID: f_templatemisc_10; verification: static
    - Evidence: .repo_template/hooks/pre-commit:25 模块级直接 RepoContext.for_root(Path.cwd())，解析失败在 main 之外以 traceback 终止; .repo_template/hooks/pre-commit:66-69 受管 Markdown 校验对 raw 条目做 strict zip 与五元 unpack，形状异常抛 ValueError 无捕获; .repo_template/hooks/pre-commit:144-176 main 仅捕获 IdScanError 与 MdFormatError，其余异常直接 traceback; 对照 .repo_template/hooks/commit-msg:46-51 明确注释 hook 必须单行报错不打印 traceback 并统一兜底，pre-commit 未对等
    - Impact: 异常路径下提交者看到完整 traceback 而非可定位的单行拒绝原因，阻断结论与恢复指引缺失；虽仍非零退出（fail-closed 未破），但与同目录 hook 的可观测性契约不一致
    - Fix: 将上下文解析与 main 入口统一收进与 commit-msg 相同的异常收口（TaskDataError/OSError/兜底 Exception 单行报错返回 1），或抽共享启动层

## views

```json
{
  "security": {
    "status": "completed",
    "reviewer": "subagent_local_template_misc"
  },
  "correctness": {
    "status": "completed",
    "reviewer": "subagent_local_template_misc"
  },
  "contracts": {
    "status": "completed",
    "reviewer": "subagent_local_template_misc"
  },
  "performance": {
    "status": "completed",
    "reviewer": "subagent_local_template_misc"
  },
  "design": {
    "status": "completed",
    "reviewer": "subagent_local_template_misc"
  },
  "robustness": {
    "status": "completed",
    "reviewer": "subagent_local_template_misc"
  },
  "tests": {
    "status": "completed",
    "reviewer": "subagent_local_template_misc"
  },
  "documentation": {
    "status": "completed",
    "reviewer": "subagent_local_template_misc"
  }
}
```

## files_reviewed

```json
[
  ".repo_template/docs/architecture.md",
  ".repo_template/docs/recovery.md",
  ".repo_template/docs/review_prompts/code_prompt.txt",
  ".repo_template/docs/review_prompts/general_prompt.txt",
  ".repo_template/docs/review_prompts/share_prompt.txt",
  ".repo_template/docs/review_prompts/test_prompt.txt",
  ".repo_template/docs/spike_report_template.md",
  ".repo_template/docs/sync.md",
  ".repo_template/docs/task_template/progress.md",
  ".repo_template/docs/task_template/task.md",
  ".repo_template/docs/usage.md",
  ".repo_template/entity_schema.json",
  ".repo_template/hooks/commit-msg",
  ".repo_template/hooks/pre-commit",
  ".repo_template/hooks/pre-merge-commit",
  ".repo_template/scripts/_id_scan.py",
  ".repo_template/scripts/_runtime.py",
  ".repo_template/scripts/export_template.py",
  ".repo_template/scripts/findings.py",
  ".repo_template/scripts/md_format.py",
  ".repo_template/scripts/package.json",
  ".repo_template/scripts/render_review_prompts.py",
  ".repo_template/scripts/repo_cleanup.py",
  ".repo_template/scripts/repo_state.py",
  ".repo_template/scripts/repo_sync.py",
  ".repo_template/scripts/skill_registry.py",
  ".repo_template/scripts/spikes.py",
  ".repo_template/scripts/track_worktree.py",
  ".repo_template/skills/omni-bot-api/SKILL.md",
  ".repo_template/skills/omni-bot-api/agents/openai.yaml",
  ".repo_template/skills/registry.json",
  ".repo_template/skills/repo-cleanup/SKILL.md",
  ".repo_template/skills/repo-template-sync-core/SKILL.md",
  ".repo_template/skills/repo-template-sync-core/agents/openai.yaml",
  ".repo_template/skills/repo-template-sync/SKILL.md",
  ".repo_template/skills/task-auto-run/SKILL.md",
  ".repo_template/skills/task-auto-run/agents/openai.yaml",
  ".repo_template/skills/task-draft-create/SKILL.md",
  ".repo_template/skills/task-draft-run/SKILL.md",
  ".repo_template/skills/task-draft-run/agents/openai.yaml",
  ".repo_template/skills/task-integrate/SKILL.md",
  ".repo_template/skills/task-preflight/SKILL.md",
  ".repo_template/skills/task-todo-create/SKILL.md",
  ".repo_template/skills/task-todo-run/SKILL.md",
  ".repo_template/skills/task-todo-run/agents/openai.yaml",
  ".repo_template/skills/task-work/SKILL.md",
  ".repo_template/skills/task-work/agents/openai.yaml",
  ".repo_template/skills/template-issue-report/SKILL.md",
  ".repo_template/sync_manifest.json",
  ".repo_template/tests/git_env_support.py",
  ".repo_template/tests/pytest.ini",
  ".repo_template/tests/review_support.py",
  ".repo_template/tests/test_contract_suite.py",
  ".repo_template/tests/test_entity_schema.py",
  ".repo_template/tests/test_findings.py",
  ".repo_template/tests/test_format_exempt.py",
  ".repo_template/tests/test_plan.py",
  ".repo_template/tests/test_repo_cleanup.py",
  ".repo_template/tests/test_review_status.py",
  ".repo_template/tests/test_specs.py",
  ".repo_template/tests/test_spikes.py",
  ".repo_template/tests/test_task_archive_dir.py",
  ".repo_template/tests/test_task_core_asset_guard.py",
  ".repo_template/tests/test_task_document_validation.py",
  ".repo_template/tests/test_task_save.py",
  ".repo_template/tests/test_task_unverified.py",
  ".repo_template/tests/test_tooling_guards.py",
  ".repo_template/tests/test_validation_policy.py",
  ".repo_template/tests/test_view_server.py"
]
```
