# bundle_local_repo_task_lifecycle

## responsibilities

- task 六态机（draft/parked/todo/active/done/dropped）状态权威：progress.md front matter 解析、交叉字段校验、目录扫描与有效状态发现（worktree→未合并分支→main）
- 生命周期命令：add/promote/park/revive/edit/drop/rewind/preflight/finish（standard worktree 事务与 --direct 主仓直修）/list/show，及 plan 的调度图计算
- front matter 文档层：严格围栏解析、双引号转义写回、tmp+fsync+os.replace 原子写、批量两阶段写、tid 列表解析、契约/草稿文档校验、AC 提取
- 并发与账本原语：control 锁（git 公共目录）、同线程可重入 file_lock、ledger JSONL 锁内读写（损坏 fail-closed、追加 fsync）、ID 取号在 id_lock 内全球扫描取号
- spec/spike/finalization/handoff/entity_schema/validation 辅助契约校验

## interfaces

- CLI 入口 .repo_template/scripts/task.py → repo_task.cli.main（argparse 子命令，RepoContext 由代码位置构造，TaskDataError/OSError/(ValueError,TypeError,AttributeError) 统一出口）
- 库内接口：store.scan_tasks/load_task/load_task_at_ref/task_effective_state/discover_effective\_\*、documents.parse_front_matter/write_front_matter(\_many)/atomic_write_text/validate_task_documents、locks.control_locked/file_lock、ledger.ledger_read/append/locked_append(\_many)/allocate_attempt、scheduling.compute_schedule、plan.build_execution_plan

## dependencies

- 单元内：context（常量/RepoContext/错误类型）被几乎所有模块依赖；documents→context；store→documents/git_ops(单元外)/ledger；lifecycle→context/documents/store/locks/scheduling 及单元外 git_ops/worktrees/commit_txn/monitoring/review/attempts 的延迟导入
- 单元外上下文（仅阅读核对，未独立审阅）：\_id_scan.py（取号扫描/id_lock）、git_ops.py、worktrees.py（\_check_worktree_ownership 破坏性守卫）、commit_txn.py、monitoring.py
- 外部：git 子进程（timeout 30s）、flock/msvcrt 文件锁

## flows

- add：control 锁内再取 id_lock → require_current_schema → scan_tasks 查 slug 重复 → scan_max_id 全球取号 → copytree 模板 → 写 progress.md front matter（draft 时 task.md 换轻量草稿）
- promote/park/revive/edit/drop：control 锁 → load_task（全量扫描+目标二次解析）→ 状态/工作区守卫 → 文档校验 → write_front_matter(\_many) 原位改状态，终态目录留在 docs/tasks 不迁移
- finish：txn 锁内 settle 遗留事务 → \_finish_prechecks（preflight 等价检查/AC/finalization/md_format/暂存区/review 门禁/ledger 身份/handoff 生成）→ commit_txn begin/write/stage/commit → judge committed → scope 重算+verify_committed_tree → finalize；失败按 judge 回滚或保留现场交 recovery
- list/plan：discover_effective（worktree→未合并分支→main 投影，corrupt 可观察）→ compute_schedule 校验依赖/冲突图 → plan 分链；写路径遇损坏默认 fail-closed

## constraints

- 六态交叉字段：done 须 delivery_mode∈{standard,direct}、dropped 须 resolution 合法且 note 非空、draft/parked 须调度边与执行字段为空、todo 须 branch/worktree 为空（store.task_record）；done 不可 rewind，rewind 只走 active→todo、dropped→draft|todo
- 原子写保证：进程中断/并发下读者不见半写（唯一 tmp+fsync+os.replace、拒绝目标软链）；docstring 明示未 fsync 父目录，掉电持久性不在保证内（documents.py:151-153）；多文件写仅把部分更新窗口缩到 replace 循环
- 并发：多数写命令由 @control_locked 串行化主仓控制面；账本与 ID 分配各有独立锁且锁内校验完整性；finish 全程 txn 锁；unwind 的锁顺序为 control→txn
- 删除守卫：worktrees.\_check_worktree_ownership 要求 rel 恰等于派生路径且登记分支 tid 前缀一致；drop 前 task_schedule_references 拒绝被 todo/active 引用；finish 的 --message-file 拒绝软链与 task 目录内路径

## decisions

- 任务终生原位存 docs/tasks/ 不归档迁移；状态以 progress.md 为权威、ledger exact attempt identity 为执行权威
- 取号走全球扫描（可达历史+分支 tip+远端已保存 ref+worktree 磁盘与 index）防重号，非当前 schema 条目 fail-closed
- 损坏数据 fail-closed 优先：front matter 围栏/重复键/缺冒号、ledger 坏行、未核实契约均硬报错；仅只读观察入口展示 corrupt 记录
- main 副本为 draft/parked/todo 被 worktree/未合并分支覆盖时，edit/promote/drop/finish 在主仓拒绝操作过期副本（task_effective_state）

## evidence

- 静态通读单元 17 文件（lifecycle 1924 行、store 1103 行分段读完），并阅读上下文 \_id_scan.py/worktrees.py/git_ops.py 相关段；只读运行 task.py --help 与 list --help 核对入口
- 内存探针（不写文件）：task_record 接受 slug=9Bad-Slug、created_at_source=manual，未知键 depend_on/bogus_key 被静默丢弃；active 的 branch/worktree/diff_anchor/spec_source_sha 全空可接受；dropped 的 review_level=garbage 与任意 branch/worktree 可接受
- 内存探针：\_unquote 对单引号双写转义不解码且宽松接受引号尾随垃圾；\_quote 对 TAB/控制字符原样写入；cmd_finish_unwind.__doc__ 实测为 None
- 测试上下文：test_task_save.py 覆盖原子写/权限保持/软链拒绝/fsync 失败/并发写/many 清理，test_task_archive_dir.py 覆盖六态扫描与 drop/rewind；但 fixture 以 created_at_source=manual 建 task 且无 slug/未知键拒绝用例，未运行测试套件

## uncertainties

- 未运行 .repo_template/tests（仅静态阅读），测试通过状态未验证；Windows file_lock 分支（msvcrt/哨兵字节）未实测
- \_id_scan.py、git_ops.py、worktrees.py、commit_txn.py、monitoring.py、attempts/control 不在本单元 files 内，仅作上下文核对，其内部正确性未独立审阅；cmd_add 的 slug 重复检查只查当前工作区扫描，跨分支同 slug 不同 tid 是否允许需结合模板仓契约确认
- finish 与 drop/rewind/edit 的并发交错未做运行复现（静态锁域分析）；多会话共用同一 tid 时各入口是否强制 ledger claim 需结合 control/attempts 单元确认
- drop 后 worktree 未移除时，discover 有效状态可能被未合并分支/worktree 的 active 投影覆盖而复现（store.py:838-845 只保护 main 为 draft/parked/todo 的情形）——静态推断，未运行复现，需确认设计意图
- atomic_write_text 无父目录 fsync 系 docstring 明示取舍，掉电持久性未实测评估
- load_task 的全量 scan 与目标二次 parse 之间存在并发改写窗口，control 锁覆盖的写命令风险低，但 list/show/preflight 等无锁只读路径的一致性未验证

## Findings

- [Medium][90] .repo_template/scripts/repo_task/store.py:181 — task_record 六态交叉校验存在缺口：slug 格式、未知键、created_at_source 与 active/dropped 字段均可非法通过

    - ID: f_tasklifecycle_01; verification: static
    - Evidence: store.py:123-125 仅校验目录名等于 {tid}\_{slug}，不按 context.SLUG_RE(TASK_BRANCH_RE) 校验 slug 格式; store.py:181-183 记录只取 FRONT_MATTER_KEYS，未知键被静默丢弃且不报错；内存探针：slug=9Bad-Slug、created_at_source=manual、depend_on/bogus_key 均被接受（depend_on 不在记录中）; store.py:154-180 的交叉校验只覆盖 draft/parked、done-direct、todo，active 的 branch/worktree/diff_anchor/spec_source_sha 为空、dropped 的 review_level=garbage/branch/worktree 任意值在探针中均被接受; 对比 spikes.py:95-100 对 created_at_source 严格限定 CREATED_AT_SOURCES，task 侧无对应校验；tests/test_task_archive_dir.py:67 fixture 以 manual 建 task 未被发现
    - Impact: 手改或 agent 直接编辑 progress.md 时，拼写错误的调度边键（如 depend_on 代替 depends_on）被扫描静默吞掉，plan/list 按无依赖呈现，可能并行运行本应串行/冲突的 task；非法 slug 与终态垃圾字段进入状态权威记录后在各命令间行为不一致
    - Fix: 在 task_record 增加：slug 全匹配 SLUG_RE；未知 front matter 键 fail-closed（或至少在记录层报错）；created_at_source 须为空或属于 CREATED_AT_SOURCES；active 与 done[standard] 要求 branch/worktree/diff_anchor/spec_source_sha 非空且 branch 合 TASK_BRANCH_RE、worktree 合派生路径；dropped 的 review_level 须为空或合法枚举

- [Medium][88] .repo_template/scripts/repo_task/lifecycle.py:1625 — rewind 删除分支前未校验 branch 归属（tid 前缀），与 worktree 删除守卫不一致

    - ID: f_tasklifecycle_02; verification: static
    - Evidence: lifecycle.py:1586 branch 取自 fm（可来自登记 worktree 的 front matter），1598-1600 own_commits 仅在 branch 与 anchor 都非空时计算，1624-1625 在 own_commits 为假时直接 git branch -D {branch}; 对照 worktrees.py:330-356 \_check_worktree_ownership 明确要求登记分支满足 TASK_BRANCH_RE 且 tid 前缀一致，注释目的即防同源篡改 front matter 删除他人 worktree 与分支（lifecycle 侧无等价校验）; anchor 为空时 own_commits 恒假：任意被填入 fm.branch 的分支名（哪怕与本 tid 无关）都会进入删除路径；git 对被检出分支的拒绝是唯一兜底
    - Impact: 损坏或被篡改的 progress.md（branch 指向他 task 的未检出分支、anchor 指向其 tip 或为空）执行 rewind 时删除他人分支引用，其未合并提交只能靠 reflog 恢复；与本仓自述的破坏性守卫模型不一致
    - Fix: 在 git branch -D 前要求 branch 全匹配 TASK_BRANCH_RE 且 group(1)==args.tid，不符合时走已有的保留+WARNING 路径并写 retained_note；anchor 为空时不得推定无自有提交

- [Medium][82] .repo_template/scripts/repo_task/documents.py:159 — atomic_write_text 只拒绝目标文件软链、不拒绝父路径软链，task 目录为软链时读写可逸出仓库边界

    - ID: f_tasklifecycle_03; verification: static
    - Evidence: documents.py:159-165 仅检查 path.is_symlink()（目标本身），随即在 path.parent 下建 tmp 并 os.replace，父目录为软链时全部跟随; store.py:231-244 \_scan_tasks_in_directory 对 tasks_dir 条目只做 is_dir()/read_text，目录软链指向仓外同样被当作 task 读取; 对比 spikes.py:41-55 \_assert_no_symlink 逐组件检查 repo 内路径的软链边界，task/store/documents 路径无等价守卫；specs.py:106-112 load_spec 同样直接跟随
    - Impact: 克隆来的恶意/损坏仓库若在 docs/tasks 下放置指向仓外的软链目录，后续 edit/drop/finish 写 progress.md 会写到仓库外路径并以仓外文件为状态输入；跨仓软链还可造成两个仓库互相覆写同一 task 文档
    - Fix: 在 atomic_write_text/write_front_matter_many 与 scan 入口增加基于 spikes.\_assert_no_symlink 的组件级检查（以 repo.root 为界、逐个检查其下组件是否为软链），发现即 TaskDataError fail-closed

- [Medium][85] .repo_template/scripts/repo_task/store.py:499 — owner/baseline 读取以 errors=replace 静默替换非法 UTF-8，与批量读路径的严格解码不一致

    - ID: f_tasklifecycle_04; verification: static
    - Evidence: store.py:499 load_owner_task_at_ref 用 decode('utf-8', errors='replace')；store.py:1058 与 1071 resolve_baseline_spec_text 对 progress/spec 同样 replace; 对照 store.py:378-381 \_read_task_documents_at_commit 严格 decode，UnicodeDecodeError 转 TaskDataError fail-closed; 同一损坏分支在 scan_tasks_at_ref 被判损坏，而 load_owner_task_at_ref/load_task_document_at_ref 可能以 U+FFFD 替换后的文本通过 status/tid 校验
    - Impact: 非法字节被替换成 U+FFFD 后进入标题/note/spec 基线文本并可能通过校验，损坏被掩盖为看似合法状态；不同入口对同一数据分类不一致，baseline 锁定（spec_source_sha 对应文本）可能基于被篡改文本计算
    - Fix: 三处 decode 改为 strict 并将 UnicodeDecodeError 包装为带 source 的 TaskDataError，与 \_read_task_documents_at_commit 保持同一语义

- [Medium][80] .repo_template/scripts/repo_task/lifecycle.py:1431 — finish（standard 与 --direct）只持 txn 锁未持 control 锁，与 drop/rewind/edit 互斥域不一致

    - ID: f_tasklifecycle_05; verification: static
    - Evidence: lifecycle.py:1431 cmd_finish 与 1297 \_finish_direct_locked 只取 file_lock(txn_lock_path(...))；而 edit/promote/park/revive/drop/rewind 均带 @control_locked（lifecycle.py:291/206/257/275/1481/1507）; cmd_finish_unwind（lifecycle.py:1701,1738）同时持有 control（装饰器）与 txn 锁并固定 control→txn 顺序，证明两锁共存是既定模型，finish 两路径缺 control 锁; standard 路径在提交前于 1447 行重新 parse fm/body 但不再复核 status/owner；direct 路径自 1306 行 load_task 后全程使用该 fm/body 写 txn 文件，长窗口内并发 edit 的修改会被覆盖或与新状态拼成不一致的 fm/body 对
    - Impact: 同一 tid 被另一会话并发 rewind/drop/edit 时，状态可在 finish 预检与提交之间被改变：worktree 被强制丢弃、dropped 被覆盖成 done 或 edit 内容丢失；单会话顺序操作不受影响，多会话编排（本工具核心场景）下可复现
    - Fix: cmd_finish 与 \_finish_direct_locked 外层加 @control_locked（保持 control→txn 锁顺序与 unwind 一致），或要求所有同 tid 写命令同时取得 txn 锁；取得锁后重新校验 status=active/draft 与 owner

- [Low][90] .repo_template/scripts/repo_task/store.py:902 — load_task 全量扫描全部 task 且目标文件二次读取，调度与账本热路径重复全量校验

    - ID: f_tasklifecycle_06; verification: static
    - Evidence: store.py:898-910 load_task 先 scan_tasks（231-252 对每个目录 read_text+parse+task_record）再 parse_front_matter 重读目标文件，单条查询 O(N); scheduling.py:107 compute_schedule 在 discover_effective_tasks 已全量发现后又 scan_tasks(repo) 复查 main 副本，plan/view 每次至少两遍全量解析; ledger.py:79 \_append_many_unlocked 每次追加前 \_read_unlocked 全量校验，ledger_allocate_attempt（157-172）先按 tid 读一遍、追加时再全量读一遍，批量事件呈 O(N^2) 解析量
    - Impact: task 数量增长时每次命令延迟线性膨胀、plan/list 重复扫描翻倍、长生命周期 ledger 上每次 append 都要全量解析+校验；当前仓规模下仅为体验问题，长期看会拖慢多会话编排的每次调度
    - Fix: load_task 复用 \_main_copy_location（store.py:658-682）的按 tid 定向 glob 定位并单条校验（重复 tid 仍 fail-closed）；compute_schedule 接收 discover 返回的 main 任务集避免二次 scan；ledger 锁内已读事件直接传入 append 校验，免重复全量读

- [Low][88] .repo_template/scripts/repo_task/documents.py:171 — atomic_write_text 与 write_front_matter_many 吞掉 chmod 失败，已有文件权限被静默改变

    - ID: f_tasklifecycle_07; verification: static
    - Evidence: documents.py:171-175 与 217-222 对 os.chmod(temporary, existing_mode) 的 OSError 一律 pass 后继续 os.replace; documents.py:140 临时文件以 0o666&~umask 创建；已有文件为 0600 时若 chmod 失败，新文件以宽松权限替换且无任何告警
    - Impact: 在 chmod 不被支持或失败的文件系统上，原 0600 的 progress.md/状态文件静默变成 0644（或反之执行位丢失），权限收紧意图被无声破坏且无诊断线索；默认 0644 仓库中仅影响被特意收紧权限的文件
    - Fix: chmod 失败时 fail-closed（清理 tmp 并抛 DocumentWriteError 要求人工处理），或至少向 stderr 告警并记录目标路径与失败原因，不允许静默继续替换

- [Low][95] .repo_template/scripts/repo_task/lifecycle.py:1704 — cmd_finish_unwind 文档字符串误置于赋值语句之后，__doc__ 为 None

    - ID: f_tasklifecycle_08; verification: static
    - Evidence: lifecycle.py:1702-1709 def 后第一行是 repo = args.repo，约束说明字符串在第二行，只是普通表达式语句而非 docstring; 内存探针实测 cmd_finish_unwind.__doc__ is None；recovery.py 委托入口（recovery cmd_recovery_unwind）同样无函数级文档可暴露
    - Impact: 该高风险撤销入口的适用条件（review_mismatch、running、单个实现 commit、无后继分支）只存在于不可见的字符串字面量中，help/内省与后续维护者无法从函数元数据得知；误导以为已有文档约束
    - Fix: 把 docstring 上移为函数第一条语句（repo 赋值之前）

## views

```json
{
  "security": {
    "status": "completed",
    "reviewer": "subagent_local_task_lifecycle"
  },
  "correctness": {
    "status": "completed",
    "reviewer": "subagent_local_task_lifecycle"
  },
  "contracts": {
    "status": "completed",
    "reviewer": "subagent_local_task_lifecycle"
  },
  "performance": {
    "status": "completed",
    "reviewer": "subagent_local_task_lifecycle"
  },
  "design": {
    "status": "completed",
    "reviewer": "subagent_local_task_lifecycle"
  },
  "robustness": {
    "status": "completed",
    "reviewer": "subagent_local_task_lifecycle"
  },
  "tests": {
    "status": "completed",
    "reviewer": "subagent_local_task_lifecycle"
  },
  "documentation": {
    "status": "completed",
    "reviewer": "subagent_local_task_lifecycle"
  }
}
```

## files_reviewed

```json
[
  ".repo_template/scripts/repo_task/__init__.py",
  ".repo_template/scripts/repo_task/cli.py",
  ".repo_template/scripts/repo_task/context.py",
  ".repo_template/scripts/repo_task/documents.py",
  ".repo_template/scripts/repo_task/entity_schema.py",
  ".repo_template/scripts/repo_task/finalization.py",
  ".repo_template/scripts/repo_task/handoff.py",
  ".repo_template/scripts/repo_task/ledger.py",
  ".repo_template/scripts/repo_task/lifecycle.py",
  ".repo_template/scripts/repo_task/locks.py",
  ".repo_template/scripts/repo_task/plan.py",
  ".repo_template/scripts/repo_task/scheduling.py",
  ".repo_template/scripts/repo_task/specs.py",
  ".repo_template/scripts/repo_task/spikes.py",
  ".repo_template/scripts/repo_task/store.py",
  ".repo_template/scripts/repo_task/validation.py",
  ".repo_template/scripts/task.py"
]
```
