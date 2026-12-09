# bundle_local_repo_task_ops_view

## responsibilities

- attempts.py：账本事件投影为 exact attempt 记录，重叠 attempt 检测，reserve/claim/terminal/report/integrated 精确身份命令，worktree execution_context 与主仓账本交叉核对
- commit_txn.py：finish 持久提交事务（journal+快照+私有 index tree），三判定 committed/rollback_safe/unknown，精确回滚与 finalize；file_transaction.py：同步资产文件集 before-image 事务（begin/applied/rollback/accept/no_op/cancel_post_commit）
- git_ops.py：Git 子进程封装、默认分支解析、cat-file 批量读取、porcelain 解析、主工作区/自身 worktree 守卫；worktrees.py：.worktreeinclude 本地文件软链、exclude 托管块、worktree 创建/补偿回滚/归属校验删除
- integration.py：start（base 解析、依赖与核心资产校验、task 目录物化、软链、front matter 激活）、integrate 单体/线性链（merge-tree 重算、原生 merge 准备、已合并认领复验、integrated 批量落账、分支删除）
- monitoring.py：review scope 指纹、task 核心资产所有权守卫、handoff 生成、verify_integrate_ready 单一集成门禁（血缘/回执/核心资产/review 四查并返回机器可判 kind）；review.py/review_status.py：review 报告解析（verdict/reviewed_scope/AC 复验/处置表）与状态门禁 CLI
- control.py：view/run-begin/run-close/ledger-tail 命令与宿主会话解析、状态行绑定副作用隔离；goal.py：冻结队列快照与只读终态判定（COMPLETE/STOPPED/INCOMPLETE 退出码契约）；statusline.py：会话到 worktree 的 JSONL 绑定与账本终态门禁解析
- recovery.py：只读 recovery_state 分类（finish 事务、runtime 缺失/不匹配、review_mismatch/repair、unwind、ledger-import、txn-clear 出口），resume 仅放行三类 phase；view_server.py+view_static/\*：loopback 门禁的只读看板服务、500ms 请求级缓存、任务文档路径校验、浏览器打开与静态看板（DAG/链面板/归档/详情侧栏）

## interfaces

- CLI（args.repo 注入 RepoContext）：cmd_view/cmd_run_begin/cmd_run_close/cmd_start/cmd_integrate/cmd_goal/cmd_recovery\*/cmd_review_status，经 task.py 入口分发
- Python API：commit_txn.begin/write_file/stage/mark_staged/judge/verify_committed_tree/rollback/finalize；FileTransaction.begin/applied/rollback/accept/no_op/cancel_post_commit；attempts.reserve_attempt/claim_execution/terminal_attempt/report_attempt/append_integrated_batch
- 门禁契约：monitoring.verify_integrate_ready 返回 (verdict,kind,detail)，kind ∈ ready/incomplete/identity/branch/handoff/spec/provenance/review_scope_mismatch/review_gate/finish_tree_mismatch（monitoring.py:708-732,749-803）；review.evaluate_review 返回 overall/review_scope/ac_review/next_action 字典（review.py:443-513）
- HTTP（view_server.\_Handler.\_route_get）：GET / 与 /index.html（须 ?token=）、GET /static/{board.css,board.js,chain_plan.js} 白名单、GET /task-doc?tid=&doc=task|progress&token=；页面经 board.html:8 的 window.__BOARD__ 注入模型 {project,nodes,edges,summary,plan,token}
- 状态行：statusline.bind/unbind/resolve_worktree/current_worktree + track_worktree.py CLI（bind/resolve/render 子命令，statusline.py:361-389）

## dependencies

- 纯 stdlib（http.server ThreadingHTTPServer、subprocess git、hashlib、json、pathlib），无第三方依赖、无 CDN（view_server.py:1-7）
- 单元外上游：context.RepoContext、store.discover_effective\_\*、documents 原子写/front matter、plan.build_board_model/compute_batch_plan、scheduling.compute_schedule、ledger 账本、locks 控制锁、handoff.validate_handoff
- 外部工具：git CLI（merge-tree --write-tree 需 Git≥2.38，integration.py:657-670）、浏览器打开走 webbrowser/PowerShell Start-Process/cmd start 三路（view_server.py:221-284）

## flows

- run-begin：require_primary_worktree → cmd_start 建分支/worktree、物化 task 目录、写 active front matter、软链本地文件 → reserve_attempt（账本分配并发 execution_context）→ claim_execution → 状态行绑定仅诊断（control.py:334-372）
- finish 提交事务：begin 先 O_EXCL 落 journal 占位并快照目录与 index → write_file 先落 pending after-image 再原子写 → stage 在私有 index 算 tree 并落 journal 后才改真实 index → mark_staged 复验 tree → commit → judge 以唯一父提交+回执身份认领 → verify_committed_tree 复验落盘 tree 后 finalize（commit_txn.py:227-344,400-488）
- integrate：\_preflight_chain 逐成员 exact terminal+report=done+handoff 核验与 worktree 未登记检查 → \_prepare_native_merge（merge-tree 重算期望、原生 merge --no-ff --no-commit、不动 todo→done 伪冲突、主干独立改写须人工取 tip）→ 用户验证后 --continue 经 \_validate_merge_staged_scope/\_validate_core_assets → commit 后落盘 tree 复验 → append_integrated(\_batch) → \_delete_branches（先全员祖先检查再逐个 -d 删除）（integration.py:579-593,987-1028,1117-1220）
- recovery：recovery_state 只读依次判 finish 事务（worktree 与主仓 direct 两路，含 committed 后落入 reported_uncleaned/review_mismatch 等细分类）、corrupt、执行身份、handoff 与实现血缘，最后给出 phase/action 文本命令；resume/unwind/txn-clear/ledger-import 为显式写出口并各有单独门（recovery.py:15-253,296-487）
- 看板：serve 经 loopback/端口校验后 ThreadingHTTPServer 绑定 → snapshot 缓存（同 repo+token、500ms TTL）内 discover_effective_bundle+compute_schedule+build_board_model+compute_batch_plan 只算一次 → \_render_html 转义注入 → board.js 渲染 DAG/链/归档，点节点经 /task-doc 按有效状态来源读文档（view_server.py:53-198,331-366；board.js:953-989）

## constraints

- 破坏性守卫密集：主工作区+默认分支（git_ops.py:405-428）、tid 派生路径与登记分支前缀的归属校验（worktrees.py:330-356）、非 force 的 remove_worktree 与需调用方先行确认的 discard_worktree --force（worktrees.py:447-521）、分支删除用 -d 且先全员祖先检查（integration.py:579-593）
- 提交事务 fail-closed：judge 的 unknown 禁止自动回滚（commit_txn.py:400-478,534-544），快照副本逐文件摘要校验后才允许回滚，rolling_back 阶段允许幂等重做整回滚
- 看板只读边界：默认绑 127.0.0.1，非 loopback 须显式 allow_non_loopback 且打印 WARNING（view_server.py:378-396）；首页与 /task-doc 须会话 token，静态资源三文件白名单（:343-354）；错误响应通用文案、细节只进服务端日志（:307-329）
- 核心资产所有权：非 owner 的 task 目录 progress/task/handoff/review\_\*.md 变更或非法模式引入一律拒绝，纯新增合法 draft 目录白名单放行（monitoring.py:123-187）
- 文件事务备份拷贝使用不消耗备份、失败保持 restore_failed 可见（file_transaction.py:1-5,228-256）；回滚前 HEAD 与 base_head 不一致即拒绝文件回滚（:213-217）

## decisions

- 提交结果三态而非二态：HEAD 前进但身份/形状不符、存在 Git 锁、现场偏离期望一律 unknown，由人工核查而非自动重试（commit_txn.py:6-16）
- A06 todo→done 伪冲突仅当定义字段全等、note 为精确值或分号前缀、正文无主干独立改写等九条保护规则全满足才自动取分支内容，解析失败返回 False 走人工（integration.py:796-914）
- 认领既有 merge 以 merge-tree 重算自动合并结果为准（非冲突路径偏离即拒），冲突解决与主干独立改写路径显式放行，避免干净合并被误拒造成恢复死锁（integration.py:686-754）
- 看板计划算法权威在后端 plan.compute_batch_plan，chain_plan.js 只保留纯展示函数，避免 Python/JS 双实现漂移（chain_plan.js:2-5；board.js:82-91）
- 状态行与宿主会话发现为展示层副作用：失败只输出含 session/tid/identity 的 WARNING，不回滚已完成的 claim/收尾写入（control.py:159-249,262-287）
- 旧版 review_scope 指纹不兼容、直接要求重新 review（monitoring.py:430-484 的 v2 序列化），与零兼容负担约定一致

## evidence

- git_ops.py:12-49 声称统一剥离 GIT\_\* 重定向并给出 controlled_git_env，但 :73-106 的 \_git/\_git_bytes 均未传 env（源码直读确认），grep 显示模块内 controlled_git_env 零调用、仅 \_id_scan/md_format/repo_cleanup/repo_state 外部使用
- 破坏性守卫证据：worktrees.py:330-356 归属校验、:509-514 remove 非 force 且失败返回人工处理指引、integration.py:579-593 先全员 is_ancestor 再 branch -d
- 事务证据：commit_txn.py:100-129 journal 全字段类型与路径校验、:162-175 O_EXCL 占位、:446-478 快照与现场双查；file_transaction.py:209-256 回滚的 HEAD 门与 restore_failed 可见性
- 看板证据：view_server.py:337,357 token 比较、:61-71 JSON 注入转义（\</、\<!--、U+2028/U+2029）、:153-167 文档路径越界校验、:287-300 安全响应头；board.js 全文以 textContent/createTextNode/createElement 渲染（唯一 innerHTML 为 :360 清空赋值），标题等任务数据未进 innerHTML
- 错误映射证据：view_server.py:307-329 异常统一转通用文案并记日志；commit_txn.py:613-619 run_git_commit 吞 TaskDataError 并伪造 stderr；control.py:244-249 会话发现失败转 WARNING 返回空串
- 规模证据（wc -l）：integration.py 1532 行、board.js 1193 行、monitoring.py 932 行、board.css 704 行，单元合计 9946 行/412313 字节（review_plan.json:7130-7153）
- 恢复只读证据：recovery.py:1 明示 Never reserve/commit/finish/remove，recovery_state 全程无写调用；写出口 resume:296-341、txn-clear:405-487 均有 phase/identity 复验

## uncertainties

- 上游 build_board_model/compute_batch_plan（plan.py，未在单元内完整通读）对 category 集合与 title 类型的保证强度未闭合：链颜色经 grep 见 CHAIN_COLORS 固定表（plan.py:22,421,594），但类别是否恒在前端 CAT 键集内只能由后端契约推得，前端无兜底（见 f_taskops_05）
- documents.atomic_write_text、ledger 锁定追加、locks.control_locked/file_lock 的实现均在单元外，其原子性/持久化语义按调用方用法推定，未通读验证
- cmd_start 在 worktree 创建后才以 \_ledger_append_safely 写 start 事件（integration.py:437-440），该函数失败语义在 ledger.py（单元外），append 失败时是否留无 start 事件现场只能由调用点推断
- file_transaction 的 paths/base_head 由模板同步侧（单元外）传入，调用方是否已做路径净化未核；f_taskops_02 按 journal 自身无校验作结构性结论
- 单元外测试文件存在（test_view_server.py、test_tooling_guards.py 经 grep 见 token/静态/loopback/环境剥离用例），本次为静态审阅未执行，测试是否仍约束当前实现未实测
- view_server 的 Host 头校验缺失与 token 时序比较在 loopback 默认绑定下可利用性取决于本机浏览器与同网段环境，静态无法判定实际暴露面
- Git 版本差异（merge-tree --write-tree 需 ≥2.38，integration.py:665-666）仅在调用时报错，启动期无版本预检，本机实际 Git 版本未核

## Findings

- [High][95] .repo_template/scripts/repo_task/git_ops.py:81 — git 中央封装 \_git/_git_bytes 未使用 controlled_git_env，宿主 GIT_\* 重定向与动态配置直达全部 git 操作

    - ID: f_taskops_01; verification: static
    - Evidence: git_ops.py:12-13 注释称生产入口统一剥离 GIT_DIR 等重定向，:37-49 定义 controlled_git_env()，但 :73-86 \_git() 与 :92-106 \_git_bytes() 的 subprocess.run 均未传 env 参数，继承宿主环境; grep controlled_git_env 于 .repo_template/scripts：仅 \_id_scan.py:112、md_format.py:88、repo_cleanup.py:99、repo_state.py:56 四处包装层调用，repo_task 包内 \_git 调用面（integration/monitoring/commit_txn 等全部经 \_git）无一剥离; commit_txn.py:317-321 stage() 与 :361-367 _write_tree_with_index() 用 os.environ.copy() 仅覆写 GIT_INDEX_FILE，其余 GIT_CONFIG_PARAMETERS/GIT_CONFIG_KEY_\* 照常透传；file_transaction.py:214,239,281,307,316,325 的 git 子进程同样无 env; controlled_git_env 本身（git_ops.py:37-49）也未中和 GIT_CONFIG_GLOBAL/GIT_CONFIG_SYSTEM 指向任意配置文件
    - Impact: hook/IDE 宿主透传的 GIT_DIR/GIT_WORK_TREE/GIT_INDEX_FILE 可把 merge、commit、worktree remove、branch 删除重定向到错误仓库执行破坏性操作；GIT_CONFIG\_\* 注入 core.hooksPath/core.fsmonitor 等配置可达任意程序执行，与模块自述的安全边界直接矛盾。开发铁律要求 git 操作安全边界成立，此缺口使全部守卫在被污染环境下失效
    - Fix: \_git/\_git_bytes 默认 env=controlled_git_env()（需保留 index 的 hook 场景走 preserve_index=True 变体）；commit_txn 私有 index 路径改为在 controlled_git_env() 基础上覆写 GIT_INDEX_FILE；file_transaction 全部 git 调用改走 \_git/\_git_bytes 或传 controlled_git_env()；同时补 GIT_CONFIG_GLOBAL/GIT_CONFIG_SYSTEM 的中和（置空或 /dev/null），并新增以 \_git 为被测对象的环境剥离测试

- [Medium][85] .repo_template/scripts/repo_task/file_transaction.py:209 — 文件事务回滚由未校验 journal 驱动删除与 git reset，路径穿越与参数注入无防线

    - ID: f_taskops_02; verification: static
    - Evidence: file_transaction.py:149-150 read() 对 transaction.json 只做 json.loads，零结构与路径校验；对比同单元 commit_txn.py:100-129 有全字段类型、TASK_DIR_RE 与 \_is_unsafe_rel 三重校验; rollback() 在 :229-242 以 journal 的 data[paths] 键作为 self.root/name 执行 \_remove()（:65-69 可达 shutil.rmtree）与 \_copy()（:72-79 可覆盖写入），并在 :239 以 data[base_head] 与 paths 做 git reset -q <base> -- <paths>，base_head/路径无任何合法性检查; :234-237 absent_parents 同样直接 root/name 拼接后 rmdir；:247-253 restore_leftovers 直接以 journal 内容判存活; begin() :156-157 取 old[status] 在 journal 缺键时抛裸 KeyError 而非诊断错误；open_transactions() :22-55 本身已预期 journal 缺失/损坏为 corrupt 常态
    - Impact: 损坏或被篡改的 journal（半写、跨版本、人工误改）含 ../ 或绝对路径时，rollback 可删除/覆盖仓库外文件；base_head 以 - 开头可注入 git reset 选项。文件事务是同步工具的最后恢复手段，其回滚必须以 journal 可信为前提，现状与 commit_txn 的严校验形成同仓双标
    - Fix: 仿 commit_txn.\_validate_journal 增加 FileTransaction journal 校验：status 枚举、paths/state_paths 键须为相对路径且解析后在 root/state_base 内（拒绝 ..、绝对路径、软链祖先）、base_head 须为 40/64 位十六进制 SHA；校验失败统一抛 ValueError 诊断并保持事务打开；begin() 对缺 status 的旧 journal 给出明确拒绝文案

- [Medium][85] .repo_template/scripts/repo_task/view_server.py:337 — 看板会话令牌全程静态、明文比较、拼入 URL/页面并打印，非 loopback 时明文链路可嗅探接管

    - ID: f_taskops_03; verification: static
    - Evidence: view_server.py:38 \_SESSION_TOKEN = secrets.token_hex(16) 模块级生成、进程内永不轮换；:337 与 :357 以普通 != 比较（非 secrets.compare_digest），且守卫写成 if \_SESSION_TOKEN and token != ...，空令牌时短路放行（fail-open 形状）; :384 token 直接拼入 http:// URL，:415 print(f'task 看板已启动：{url}') 把明文令牌写入 stdout/终端日志；:53-58 \_build_model 又把同一令牌注入页面 JSON 模型，board.js:972 fetch /task-doc 时再以 query 参数回传; :343-353 /static/ 三个资源完全无鉴权（与首页及 /task-doc 的 403 口径不一致），:378-396 允许 --allow-non-loopback 后整链仍为明文 HTTP，WARNING 文案（:393-394）只提正文暴露未提令牌可被同网段嗅探; 全文件未见 Host 头校验，loopback 绑定下任意本机进程与 DNS 重绑定页面均可直达端口试探（静态资源已可达）
    - Impact: 默认 loopback 时风险限于同机其他进程与终端日志留存；一旦 --allow-non-loopback，令牌在明文 URL 中传输并落日志，任一嗅探/日志读者即可读取全部 task 正文（/task-doc），且进程重启前无法吊销单个泄漏令牌
    - Fix: token 比较改 secrets.compare_digest 且令牌为空直接拒绝启动（fail-closed）；令牌改经 Authorization 头或 HttpOnly+SameSite Cookie 传递不再进 URL 与页面模型；启动输出不打印明文 URL（或掩码）；/static/ 纳入同一鉴权口径；非 loopback 时强制提示明文风险或要求代理 TLS，进程提供令牌轮换入口

- [Low][75] .repo_template/scripts/repo_task/view_server.py:297 — 看板 CSP 放行 unsafe-inline，XSS 防线完全押注服务端 JSON 转义与前端当前无 innerHTML 拼数据

    - ID: f_taskops_04; verification: static
    - Evidence: view_server.py:295-298 响应头 Content-Security-Policy 含 script-src 'self' 'unsafe-inline' 与 style-src 'unsafe-inline'; board.html:8 以裸 <script>window.__BOARD__ = __BOARD_JSON__</script> 注入模型，\_render_html（view_server.py:61-71）仅转义 \</、\<!-- 与 U+2028/U+2029 后整段嵌入，内联脚本本身需要 unsafe-inline 才能运行; 当前 board.js 确以 textContent/createTextNode 渲染标题等任务数据（唯一 innerHTML 在 :360 清空赋值），故现状无可利用 XSS；但 CSP 对未来任何任务标题进 innerHTML 的改动不做拦截
    - Impact: 纵深防御缺口而非现行可利用漏洞：task 标题、正文均来自仓库内可写文件（task-todo-create/草稿流程可写入任意标题文本），一旦后续改动引入 innerHTML 拼接，恶意标题即可在看板源内执行脚本并读走已注入的会话令牌（模型 token 字段）
    - Fix: 模型改以 <script type=application/json> 承载并由 JS textContent 解析、或给内联引导脚本加随机 nonce 并在 CSP 仅放 nonce；目标为 script-src 去掉 unsafe-inline，XSS 面从运行期押注收敛为结构性免疫

- [Low][90] .repo_template/scripts/repo_task/view_static/board.js:835 — 看板多处 CAT[category].label 无兜底直解，未知类别使归档/详情渲染抛错白屏

    - ID: f_taskops_05; verification: static
    - Evidence: board.js:835、:900、:945 三处直接 CAT[n.category].label / CAT[target.category].label，category 不在 :13-23 的 CAT 九键内即抛 TypeError 中断 init（:1183-1191 渲染链无 try 兜底）; 同文件 catStyle()（:126-129）已对未知类别回退 CAT.todo 样式、:610 徽标用三元回退原始类别串，证明类别集契约本可开集复用，只是这三处遗漏; 前端 CAT 与后端 plan.CATEGORIES（单元外）是两份手维护的类别集合，模型无版本/类别协商字段，后端新增类别即静默触发白屏
    - Impact: 后端扩展或重命名类别后看板整页不可用（归档打开或点开详情时报错），错误只进浏览器控制台，用户无可见诊断；唯一缓解是刷新仍会复现
    - Fix: 抽统一 catLabel(cat) 辅助：CAT[cat] 缺失时回退显示原始 category 串（样式走 catStyle 兜底），三处直解统一改走该辅助；或在 init 对 model.nodes 类别做集合校验并渲染可见错误横幅

- [Low][95] .repo_template/scripts/repo_task/integration.py:548 — \_cleanup_worktree 不检查 git worktree prune 结果即报已清理，与同单元 remove_worktree 口径不一致

    - ID: f_taskops_06; verification: static
    - Evidence: integration.py:545-549 \_git(worktree remove) 检 returncode 后，:548 \_git([worktree, prune]) 返回值被直接丢弃，随即 return 已移除成功文案; 同单元 worktrees.py:515-520 remove_worktree 与 :469-474 discard_worktree 均显式检查 prune 的 returncode，失败明确返回未完成并给出手动 prune 指引
    - Impact: remove 成功但 prune 失败时残留已失效的登记项，\_registered_for_branch 仍判定分支被 worktree 占用，后续 integrate 以仍登记 worktree 为由拒绝（integration.py:1271-1275），现场呈已清理假象而实际被挡，需人工 git worktree prune 收尾
    - Fix: \_cleanup_worktree 检查 prune 结果（失败时 sys.exit 输出含 rel 路径的人工处理指引，或直接复用 worktrees.remove_worktree 单一实现），与删除路径的成功口径统一

- [Low][90] .repo_template/scripts/repo_task/integration.py:1461 — 确定链成员与祖先序时 pairwise 反复 spawn git merge-base，分支多时进程数二次增长

    - ID: f_taskops_07; verification: static
    - Evidence: integration.py:1461-1470 \_collect_chain 先双重循环逐对调用 \_is_ancestor（每对一个 git merge-base 子进程，git_ops.py:449-459），随后 sorted 的 key 又在 :1468-1470 按同样 pairwise 关系重算一遍; 同文件 \_order_by_ancestry（:74-104）同样三重 pairwise \_is_ancestor 构造祖先集合；\_find_merge_commit（:596-622）在 ancestry-path 无候选时回退全历史 rev-list --merges HEAD 并对每个候选再 spawn 两个 git 子进程; 单次 \_git 超时 60s（git_ops.py:75），进程数随本地 task 分支数与历史 merge 数线性放大
    - Impact: 本地 task 分支积累到数十个时，一次链收集即数百个 git 子进程，integrate 预检与 candidates 列举（\_list_integrate_candidates 对每分支调用 \_preflight_chain，:1223-1235）叠加放大，窗口内易出现分钟级卡顿与超时误判
    - Fix: 用一次 rev-list 计算可达集（git rev-list \<tips...> 输出全量可达 SHA 集合后内存判定祖先）或 git merge-base --is-ancestor 的批量结果缓存：先取拓扑序再做 O(n) 链校验，pairwise 比较只留内存集合运算

- [Low][85] .repo_template/scripts/repo_task/commit_txn.py:617 — run_git_commit 吞没 TaskDataError 详情并伪造超时 stderr，真实失败原因被掩盖

    - ID: f_taskops_08; verification: static
    - Evidence: commit_txn.py:613-619 run_git_commit 捕获 \_git 抛出的全部 TaskDataError 后无条件返回 returncode=1、stderr='git commit 超时' 的伪造 CompletedProcess，原始错误串被丢弃; \_git 抛 TaskDataError 并不限于超时：git_ops.py:77-78 缺 repo/root 的配置错误、以及 :89 的超时包装同走此路，真实原因不可见; judge()（commit_txn.py:400-478）虽会依据 HEAD/锁/现场重新判定，但调用层若打印该 stderr（finish 流程）将误导排障方向
    - Impact: 非超时类失败被报成超时，排障者在错误维度（等 600s 超时预算、查子进程滞留）空耗；与同模块处处保留结构化诊断的风格相悖
    - Fix: 捕获后以 str(error) 作为 stderr 回填 CompletedProcess（保持返回失败结果交 judge 的语义），或区分超时与其它 TaskDataError 只对前者写超时文案；judge 的返回文案引用真实错误

- [Low][90] .repo_template/scripts/repo_task/integration.py:1 — 集成与看板两大文件多职责堆叠（1532/1193 行），改动霰弹与审查成本持续放大

    - ID: f_taskops_09; verification: static
    - Evidence: wc -l 实测：integration.py 1532 行、view_static/board.js 1193 行、monitoring.py 932 行，单元合计 9946 行; integration.py 单文件含 start 校验与物化（:198-440）、merge 血缘与内容验证族（:596-1181 含 \_validate_claimed_merge_commit/\_is_pure_todo_to_done/\_validate_core_assets）、integrate 编排与链预检（:1223-1532）三组职责; board.js 单文件含分层布局算法（:190-274）、DAG 渲染（:359-534）、链面板（:546-738）、归档（:744-846）、详情侧栏（:852-989）与事件绑定（:1058-1191），渲染函数共享全局 model/plan/state 可变状态
    - Impact: 任一行为变更须跨越千行文件定位全部同形分支，review 与回归范围被迫放大；如 f_taskops_05 的类别兜底不一致、f_taskops_06 的 prune 口径不一致，正是同类逻辑散落后局部修正遗漏的实际代价
    - Fix: 按既有边界拆分：integration 拆 start.py / merge_validation.py / integrate.py（\_preflight_chain 与删除收尾单行入口保持兼容导出）；board.js 拆 layout/render/panel/sheet 四模块并以单一 catLabel 等契约辅助收敛散落分支；monitoring 的 tree_entries 家族可独立为 tree_snapshot.py

## views

```json
{
  "security": {
    "status": "completed",
    "reviewer": "subagent_local_task_ops"
  },
  "correctness": {
    "status": "completed",
    "reviewer": "subagent_local_task_ops"
  },
  "contracts": {
    "status": "completed",
    "reviewer": "subagent_local_task_ops"
  },
  "performance": {
    "status": "completed",
    "reviewer": "subagent_local_task_ops"
  },
  "design": {
    "status": "completed",
    "reviewer": "subagent_local_task_ops"
  },
  "robustness": {
    "status": "completed",
    "reviewer": "subagent_local_task_ops"
  },
  "tests": {
    "status": "completed",
    "reviewer": "subagent_local_task_ops"
  },
  "documentation": {
    "status": "completed",
    "reviewer": "subagent_local_task_ops"
  }
}
```

## files_reviewed

```json
[
  ".repo_template/scripts/repo_task/attempts.py",
  ".repo_template/scripts/repo_task/commit_txn.py",
  ".repo_template/scripts/repo_task/control.py",
  ".repo_template/scripts/repo_task/file_transaction.py",
  ".repo_template/scripts/repo_task/git_ops.py",
  ".repo_template/scripts/repo_task/goal.py",
  ".repo_template/scripts/repo_task/integration.py",
  ".repo_template/scripts/repo_task/monitoring.py",
  ".repo_template/scripts/repo_task/recovery.py",
  ".repo_template/scripts/repo_task/review.py",
  ".repo_template/scripts/repo_task/review_status.py",
  ".repo_template/scripts/repo_task/statusline.py",
  ".repo_template/scripts/repo_task/view_server.py",
  ".repo_template/scripts/repo_task/view_static/board.css",
  ".repo_template/scripts/repo_task/view_static/board.html",
  ".repo_template/scripts/repo_task/view_static/board.js",
  ".repo_template/scripts/repo_task/view_static/chain_plan.js",
  ".repo_template/scripts/repo_task/worktrees.py"
]
```
