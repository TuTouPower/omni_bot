# Task review t0122（reviewer_focus: 代码）

- task：`t0122_app_runtime_log_and_screenshot_retention`
- spec：`docs/tasks/t0122_app_runtime_log_and_screenshot_retention/task.md`
- diff_anchor：`315d208cd7d3f881e259c4294ef4eb97f4618524`
- target：`git diff 315d208cd7d3f881e259c4294ef4eb97f4618524`
- round：1
- reviewed_at：2026-12-09T08:31:46+08:00

reviewed_scope: 3dcf06e32ae6c495

## Findings

### t0122_code_f0001 - 收尾与收紧配额路径整目录删除任务日志，单任务超限未按最早步骤裁剪

- 严重度：important
- 锚点：AC-0002（超限滚动淘汰语义）与 spec 范围「若单次超长任务自身超限则按最早步骤滚动裁剪」
- 位置：`src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:283`、`:309`（`finishInternal`）、`:323`（`enforceQuota`）、`:527`-`:551`（`RuntimeLogRetention.enforce`）
- 问题：`finishInternal` 先把 `activeTaskId` 置空（:283），再由入队任务执行 `enforceLocked(null)`（:309）。`enforce` 的淘汰循环只要总量超限且 `dir.name != activeTaskId` 就 `deleteRecursively()`（:527-:534），只有受保护的 active 目录才走 :541-:555 的「先删最早步骤截图、再按行裁 steps.jsonl」路径。因此只要收尾写入后总量略超上限（单任务跑满配额时 `task_end` 行即可触发），刚写完的任务整目录被删；设置页把上限调低到单个留存任务体积以下时（无运行任务，`enforceQuota()` 传入 `activeTaskId=null`），该任务同样被整目录删除，而不是保留能容纳的最早步骤。可复现场景：100 MB 下跑完一个接近上限的长任务，或把上限从 100 MB 调到 10 MB 后保存；坏结果：设置页已用归零，`steps.jsonl` 与全部 `step_NNNN.jpg` 一并丢失，与「单任务自身超限按最早步骤滚动裁剪」相反。
- 建议：`finishInternal` 以本次 `taskId` 作为受保护任务传给 `enforce`；`enforce` 在只剩单个目录时优先按步骤/日志行裁剪而不是整目录删除（整目录删除只用于非本次写入目标且删除后能降到上限以下的任务）。

### t0122_code_f0002 - 正常结束的任务也被写成 blocked/terminal 记录

- 严重度：minor
- 锚点：行为缺陷：日志事件语义错误，排障与 t0125 统计把每个成功任务计为一次「风险停手」
- 位置：`src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt:69`-`:81`、`:259`-`:267`
- 问题：`runLoop` 对任何 `AgentStepResolution.Terminate` 都调用 `recordBlocked(actionStep, "terminal", ...)`，而 `finish_task`（成功完成）、`finishWith(STATUS_STOPPED)`、`ASK_USER` 等也走该分支。结果每个正常任务都会多出一条 `{"kind":"blocked","blocked_kind":"terminal","reason":"finished"}`，`blocked` 记录数失真；该分支同时把 `loggedBlockedStep` 设为当前步，后续若同一任务实例再遇真实停手会被静默跳过。
- 建议：仅对真实阻塞状态（`STATUS_BLOCKED_*` / `STOPPED_STUCK`）写 blocked，正常终态用独立 `kind=terminated` 或只保留 `task_end`。

### t0122_code_f0003 - 同一步重试覆盖截图文件并重复步号行

- 严重度：minor
- 锚点：行为缺陷：重试步的第一帧截图被覆盖，前一条日志的 `screenshot` 指向后一帧
- 位置：`src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt:81`（`RetryTransientTransition -> continue`，不递增 `actionStep`）、`src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:163`、`:459`-`:467`
- 问题：前台切换等触发的重试会用同一 `step` 再走一次 `decideAndExecuteOnFrame`，`appendStep` 以固定名 `step_%04d.jpg` 写入并 `REPLACE_EXISTING`（:459-:467），第一帧被第二帧覆盖；`steps.jsonl` 出现两条同 step 行且都引用同一文件，`countStepLines` 还把重试算成额外步骤。
- 建议：在文件名或日志行里加入尝试序号（如 `step_0002_2.jpg` + `attempt` 字段），或重试时显式标记并保留两帧。

### t0122_code_f0004 - 导出后回读整个 ZIP 仅为计数，可能报错/误报为空

- 严重度：minor
- 锚点：行为缺陷：ZIP 已成功写出但界面可能提示「导出运行日志失败」或「当前暂无可导出的运行日志与截图」
- 位置：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1254`-`:1275`
- 问题：`exportZip` 写完后重新 `contentResolver.openInputStream(uri)` 全量解压一遍，只为得到条目数；百兆归档 IO 翻倍，且部分 provider 不允许同一 URI 立刻重开或返回空流，导致异常分支或 `entryCount == 0`，与真实结果不符。
- 建议：让 `exportZip` 返回写入条目数，删除导出后回读。

### t0122_code_f0005 - 与任务无关的行被合并，破坏原有换行

- 严重度：minor
- 锚点：行为缺陷：编辑事故把两条语句压到一行，可读性与后续格式化受影响
- 位置：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:633`、`:1284`
- 问题：`findViewById<Button>(R.id.btnSheetToggleStandby).setOnClickListener {            val service = ...` 与 `internal fun openWakeWordsSubpage() {        closeSheet()` 把语句并进上一行，属本次 diff 引入的无关格式破坏（功能可编译，但后续 ktlint/格式化会报差异）。
- 建议：恢复换行，保持与相邻代码一致。

### t0122_code_f0006 - RuntimeLogUsage.summary() 为死代码

- 严重度：minor
- 锚点：代码质量：未使用函数
- 位置：`src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:37`-`:42`
- 问题：`summary()` 全仓零引用（设置页自行拼 `formatBytes`），新增即死代码。
- 建议：删除，或让设置页展示复用该方法。

### t0122_code_f0007 - 每步写盘后全量扫描留存树并解密配置快照，未用体积索引

- 严重度：minor
- 锚点：性能：可避免的重复计算，单任务内累计 O(步数 × 文件数)
- 位置：`src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:213`、`:248`、`:309`、`:385`、`:104`-`:105`；`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:373`
- 问题：每次 `appendStep`/`appendBlocked`/`finishTask` 都调用 `RuntimeLogRetention.enforce` → `totalBytes(root)` 递归遍历整个留存树（上限 1000 MB、可达数千文件），并通过 `quotaBytes` 调 `store.loadConfig()` 解密并解析整个加密快照取上限；`usage()` 与 `listTasks()` 也每次全量递归。spec「风险与回退」已声明改用「内存维护已落盘任务目录体积索引（启动时一次异步对账）」，实现未采用。因全部执行在后台单线程队列内，不阻塞主线程与动作执行，故不阻断。
- 建议：内存缓存根目录/各任务体积与配额值，写盘按增量累加，启动时异步对账一次；保存配额时刷新缓存。

## 结论

- 前轮 finding 复核：Round 1，无前轮。
- 本轮新发现：7 条（important 1、minor 6）。
- 未进表的提示：
    - 文件过大：`src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt` 663 行（新建实现源码，超 400 行 minor 阈值，未拆分为 store/retention/adapter 三块）；`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1626 行（本 task 净增 158 行，本身已超 800 行）。
    - 圈复杂度：`RuntimeLogRetention.enforce` 近似 CC≈12（建议拆为「淘汰整任务」与「裁剪活跃任务」两段）；`RuntimeLogStore.appendStep` ≈8。
    - 安全边界：`task.json`/`steps.jsonl` 仅记录 goal、model、base_url、观察结构、原始响应与截图，未写入 API Key；日志目录在 `filesDir`，`AndroidManifest` 为 `allowBackup="false"`，不会进云备份。若用户把凭证拼进 base_url，会以明文进入任务元信息（建议文档提示或截断查询串）。
    - 设置页校验与导出结果写入 `tvConfigStatus`，与既有 Sheet 一致位于全屏背板之后，用户可见性未验证（既有设计模式，非本 task 独有）。
    - 平台限制：`FLAG_SECURE` 帧在 `OnDemandFrameSource` 返回 `SecureBlocked`，无图可存；实现未做跳过或脱敏，属系统截图能力边界。
- 总体判断：主链路（逐任务落盘、原样留存、配额参数、清空、ZIP 导出、只读查询面）实现完整且目标测试复跑通过，但收尾与手动收紧配额路径会整目录删除本应步骤裁剪的任务日志，造成排障数据整体丢失，阻断 PASS。
- 系统性 follow-up：无。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`LocalAgentRuntime.run` / `decideAndExecuteOnFrame` 在开始、每步决策、终态调用 sink，`RuntimeLogStore.appendStep`/`appendBlocked` 写 `steps.jsonl` 与 `step_NNNN.jpg`，密码框与风险停手步不做任何过滤；重跑 `RuntimeLogCaptureTest`(2)、`RuntimeLogStoreTest`(6) 全绿。
- AC-0002：TICK-VOID，re_verified。合并字节统计、默认 100 MB、`10..1000` 校验、最旧任务优先淘汰均有实现与测试，但收尾写入与静默期 `enforceQuota()` 在单任务自身超限时整目录删除而非按最早步骤裁剪（见 f0001），未满足 AC 的滚动裁剪语义。
- AC-0003：TICK-VALID，re_verified。设置页展示已用/上限、`10..1000` 保存校验、确认后清空、`CreateDocument` + 流式 `ZipOutputStream` 导出，`AgentState.encode` 只新增 `runtime_log_quota_mb`、不含日志与截图；重跑 `RuntimeLogSettingsUiTest`(3) 与 `RuntimeLogQuotaConfigTest`(4) 全绿。

coverage = 2/3

verdict: FAIL

## Round 2 (2026-12-09T08:44:06+08:00)

reviewed_scope: 6d3de9f15468fe3e

### 前轮 finding 复核

- t0122_code_f0001：已消除。`finishInternal` 现在先把本次 `taskId` 作为受保护目录执行 `enforceLocked(taskId)`，再清空 `activeTaskId`（`src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:307`-`:310`）；`RuntimeLogRetention.enforce` 的整目录淘汰只作用于 `dir.name != activeTaskId` 的旧任务（`:524`-`:535`），收尾任务超限时走先删最早 `step_*.jpg`、再裁 `steps.jsonl` 最早行的路径（`:539`-`:557`），收尾后整目录不再被删。复跑 `:app:testDebugUnitTest` 的 `RuntimeLogStoreTest`（7 条，含 `finishing a task over quota trims steps instead of deleting the task`）、`RuntimeLogQuotaConfigTest`（4 条）、`RuntimeLogCaptureTest`（2 条）、`RuntimeLogSettingsUiTest`（3 条）全绿。
- f0001 的「设置页调低上限、无活跃任务时单个任务被整目录删除」子场景：本轮复核判定符合契约，撤回该子场景。依据 task.md 测试策略「超出配额或调小配额后最旧任务优先被完整清理」：无活跃任务时该单任务即最旧任务，整体清理满足 AC-0002「按最旧记录优先滚动淘汰直至总体积不超过上限」；「单次超长任务自身超限则按最早步骤滚动裁剪」约束的是被保护的当前任务，收尾路径已按此实现。若后续产品要求空闲态也保留最近步骤，应作为新需求另立条目不属本 finding 缺陷。
- t0122_code_f0002~f0007：代码仍按原状存在，`progress.md` 标 `遗留` 指向 `t0134` 有效。核对：终态 `blocked/terminal`（`local_agent_runtime.kt:69`-`:81`）、重试步同名覆盖（`runtime_log_store.kt:163`、`:459`）、导出后回读整包（`AgentSettingsActivity.kt:1254`-`:1275`）、两处合并行（`:633`、`:1284`）、`RuntimeLogUsage.summary()` 零引用（`runtime_log_store.kt:41`）、每步全量递归与解密取配额（`:213`、`:248`、`:309`、`:385`-`:388`、`:104`-`:105`）。`docs/tasks/t0134_runtime_log_terminal_retry_and_zip_refinements/task.md` 背景条目 1~5 与测试条目 6 逐项覆盖 f0002~f0007 及 test f0004~f0008；该目录为合法纯新增 `draft`（仅 `# Task spec` + `## 背景`，符合 usage.md 草稿形态），处置有效。

### Findings

#### t0122_code_f0008 - 配额裁剪只删截图文件，保留指向已删截图的日志行

- 严重度：minor
- 锚点：行为缺陷：超限裁剪后 `steps.jsonl` 的 `screenshot` 引用失效，单任务摘要步数与实际截图不一致
- 位置：`src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:542`-`:557`（`enforce` 裁剪）、`:203`（写入 `screenshot` 名）、`:355`-`:357`（读取按现存文件聚合）、`:418`-`:425`（`countStepLines`）
- 问题：活跃/收尾任务超限时先按文件名删除最早 `step_NNNN.jpg`（`:545`-`:552`），只有删完截图仍超限才裁 `steps.jsonl`（`:554`-`:556`）。常见情况（截图字节占大头）删几张图即达标，日志行全部保留：对应行仍有 `"screenshot":"step_0001.jpg"`，但 `readTask` 的 `screenshots` 无该步、`readScreenshot` 返回 null，导出 ZIP 只有日志行没有对应图；`stepCount` 仍把这些步计入。排查者会看到失效引用，AC-0002「滚动淘汰旧日志与旧截图」的成对语义也被破坏。
- 建议：按步成对淘汰，删除 `step_NNNN.jpg` 时同步移除对应 `steps.jsonl` 行（或写入 `screenshot_evicted=true` 标记），再按需继续裁剪日志行。

### 结论

- 本轮新发现：1 条（minor）。
- 未进表的提示：
    - 文件过大：`src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt` 664 行（新建实现源码，超 400 行 minor 阈值）；`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1626 行（本 task 净增 158 行，本身已超 800 行）。
    - 圈复杂度：`RuntimeLogRetention.enforce` 近似 CC≈13（建议拆为「淘汰整任务」与「裁剪任务内记录」两段）。
    - 测试层观察（转 test reviewer）：`finishing a task over quota trims steps instead of deleting the task` 的 8 KB 配额在两次 `appendStep` 后已被裁剪到约 6 KB，`finishTask` 写入 `task_end` 仍在上限内，未真正触发「收尾时超限」分支，修复前该用例也会通过；建议测试侧用更小配额或直接构造收尾超额状态。
    - 安全：本 task 未新增密钥落盘路径，日志仅写 goal/model/base_url、观察结构、原始响应与截图；若用户把凭证拼进 base_url 会明文进入 `task.json`（Round 1 已提示，无变化）。
    - 审查期间交付文件变动：`src/app/src/test/java/com/aiou/agent/agent/runtime_log_quota_config_test.kt` 于 2026-12-09T08:43:55+08:00 被再次写入（内容为 Round 1 test f0003 的最终版本）；实现源码未变，本报告按最终内容重算 `reviewed_scope` 为 `6d3de9f15468fe3e`，并对该测试文件复跑通过。若派审后仍有写入，PASS 指纹会再次失效，需重审。
- 总体判断：Round 1 唯一 important（收尾整目录删除）已按「保护本次任务、超限裁最早步骤」修复，f0002~f0007 由 t0134 有效承接，三条 AC 均成立；本轮仅 1 条 minor（裁剪后日志引用与截图不一致），不阻断。
- 系统性 follow-up：t0134（已登记）承接 f0002~f0007 与相关测试补强；无新增。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`RuntimeLogStore.appendStep` 对每步无条件写 `steps.jsonl` 与 `step_NNNN.jpg`（`runtime_log_store.kt:161`-`:214`），密码字段只记录 `password_field=true` 不跳过，`risk_pause` 走 `appendBlocked` 并携带原帧（`local_agent_runtime.kt:90`-`:93`、`runtime_log_store.kt:241`-`:246`）；`RuntimeLogCaptureTest` 2 条（每步原样截图、密码风险停手保留原帧）与 `RuntimeLogStoreTest` 复跑全绿。
- AC-0002：TICK-VALID，re_verified。默认 100 MB 与 `10..1000` 区间在 `agent_config.kt:93`-`:95`、`:76`-`:77`，设置页非法值拦截（`AgentSettingsActivity.kt:597`-`:602`）；日志与截图合并计入 `RuntimeLogRetention.totalBytes(root)`，超限先按 `started_at_ms` 淘汰最旧任务目录，受保护任务只裁最早步骤与日志行（`runtime_log_store.kt:518`-`:557`），收尾写入以本次任务为受保护目录（`:307`-`:310`），调低上限触发 `enforceQuota()`（`AgentSettingsActivity.kt:607`-`:611`）按「最旧任务优先完整清理」执行；`RuntimeLogStoreTest` 7 条、`RuntimeLogQuotaConfigTest` 4 条、`RuntimeLogSettingsUiTest` 3 条复跑全绿。
- AC-0003：TICK-VALID，re_verified。设置页展示 `已用 / 上限`（`AgentSettingsActivity.kt:1202`-`:1217`）、确认后清空（`:1218`-`:1246`）、`CreateDocument` 结果流式写 ZIP（`:1248`-`:1275`、`runtime_log_store.kt:326`-`:342`），口令备份仅含 `runtime_log_quota_mb`（`agent_state.kt:37`、`:102`-`:108`）；`RuntimeLogSettingsUiTest` 3 条（含用量/清空/导出解压）复跑全绿。

coverage = 3/3

verdict: PASS

## Round 3 (2026-12-09T08:56:12+08:00)

reviewed_scope: 6589b7c10348b564

### 复验执行记录

- 交付面复核：`git status --short` 无 reviewer 不可见的新交付文件；派审注入的指纹为 `6d3de9f15468fe3e`，审查期间 `src/app/src/test/java/com/aiou/agent/agent/runtime_log_quota_config_test.kt` 于 2026-12-09T08:55:33+08:00 被重写（对应 `progress.md` Round 3 的 test f0003 修复），`progress.md` 于 08:55:49 更新（指纹排除项）。实现源码未变（`runtime_log_store.kt` 08:33、其余 08:12），本轮按最终内容重算指纹为 `6589b7c10348b564`。
- 测试复跑：以最终内容执行 `./src/gradlew :app:testDebugUnitTest --tests 'com.aiou.agent.agent.RuntimeLog*' --tests 'com.aiou.agent.ui.RuntimeLogSettingsUiTest'`，16 用例（`RuntimeLogStoreTest` 7、`RuntimeLogQuotaConfigTest` 4、`RuntimeLogCaptureTest` 2、`RuntimeLogSettingsUiTest` 3）0 失败 0 跳过；测试类字节码晚于测试源文件时间戳，确认跑的是新版本。

### 前轮 finding 复核

- t0122_code_f0001：仍已消除，未回退。`finishInternal` 先以本次 `taskId` 为受保护目录执行 `enforceLocked(taskId)`，随后才清空 `activeTaskId`（`runtime_log_store.kt:307`-`:310`）；整目录淘汰仅作用于 `dir.name != activeTaskId`（`:528`-`:534`），受保护任务走删最早截图与裁日志行（`:542`-`:556`）。
- t0122_code_f0002~f0007：遗留处置仍有效。`progress.md` Round 1 表全部标 `遗留` 指向 `t0134`；`docs/tasks/t0134_runtime_log_terminal_retry_and_zip_refinements/task.md` 背景条目 1~6 逐项覆盖，目录为合法纯新增 `draft`。代码现状与 Round 2 一致：终态 `blocked/terminal`（`local_agent_runtime.kt:69`-`:81`）、重试步同名覆盖（`runtime_log_store.kt:163`、`:458`-`:474`）、导出后回读整包（`AgentSettingsActivity.kt:1249`-`:1275`）、两处合并行（`:633`、`:1284`）、`RuntimeLogUsage.summary()` 零引用（`runtime_log_store.kt:41`）、每步全量递归与解密取配额（`:213`、`:248`、`:309`、`:385`-`:388`、`:104`-`:105`）。
- t0122_code_f0008：遗留登记成立。`progress.md` Round 2 表记录 `t0122_code_f0008|minor|遗留|...|t0134`；`t0134` task.md 第 7 条明确「单任务裁剪只删截图文件却保留 `steps.jsonl` 对应行……改为按步成对淘汰」。代码仍为 `:542`-`:552` 先删 `step_NNNN.jpg`、`:554`-`:556` 仅在仍超限时裁日志行，`readTask` 只聚合现存截图文件（`:355`-`:356`）、`countStepLines` 仍把已删截图的步计入（`:418`-`:424`），悬空引用缺陷未变，按 minor 非阻断承接，与本轮 AC 判定不冲突。

### 本轮新发现

0 条。实现源码与 Round 2 完全一致（审查期间仅 `runtime_log_quota_config_test.kt` 被重写）；重扫安全、契约·类型、性能·资源、架构·可维护性、健壮性·可观测、文档一致性视角，未发现新的可观测缺陷。

### 结论

- 前轮 finding 复核：f0001 已消除且未回退；f0002~f0008 全部按 minor 遗留 `t0134`，登记内容与代码现状一致，处置仍有效。
- 本轮新发现：0 条（新增 finding 0）。
- 未进表的提示：
    - 文件过大：`src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt` 664 行（新建实现源码，超 400 行 minor 阈值，未拆分为 store/retention/adapter）；`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1628 行（本 task 净增约 158 行，本身已超 800 行）。
    - 圈复杂度：`RuntimeLogRetention.enforce` 近似 CC≈13（建议拆为「淘汰整任务」与「裁剪任务内记录」两段，不进表）。
    - 安全：本 task 未新增密钥落盘路径；日志仅写 goal/model/base_url、观察结构、原始响应与截图，`base_url` 若被用户拼入凭证会明文进入 `task.json`（沿用 Round 1 提示，无变化）。
    - 测试轴独立判定：`review_test.md` 上一轮以 AC-0003 备份断言为恒真为由判 FAIL，属 test 轴。code 轴直接核对实现层：`AgentState.encode` 只序列化 config/records/memory/pairing（`agent_state.kt:26`-`:60`，`:37` 仅新增配额值），`LocalAgentStore.exportBackup` 即 `AgentBackup.seal(state.encode(), ...)`（`local_agent_store.kt:47`-`:50`），运行日志与截图文件不在备份输入内，实现层满足 AC-0003。另 `review_test.md` Round 3 写于 08:54:10、指纹为 `6d3de9f15468fe3e`，而测试文件 08:55:33 才被重写，该测试报告相对当前 `6589b7c1` 已过期，需 test 侧重审；不改变 code 轴结论。
    - 范围外观察：`RuntimeLogReader.readTask` 会把单任务全部截图读入内存（配额上限内可达数十 MB），供 t0125 使用时留意；不构成本轮缺陷。
- 总体判断：代码交付面自 Round 2 未变，未解决 critical / important 为 0，三条 AC 在实现层均成立，code 轴 PASS。
- 系统性 follow-up：`t0134`（已登记，承接 f0002~f0008 及相关测试补强）；无新增。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`LocalAgentRuntime.run` 在开始/每步/终态分别调用 sink（`local_agent_runtime.kt:31`-`:47`）；`appendStep` 无条件写 `steps.jsonl` 与 `step_NNNN.jpg`（`runtime_log_store.kt:161`-`:214`、`:458`-`:474`），密码字段只记 `password_field=true` 不跳过（`:184`），风险停手 `appendBlocked` 携带原帧（`local_agent_runtime.kt:90`-`:93`、`runtime_log_store.kt:241`-`:246`）；本轮复跑 `RuntimeLogCaptureTest` 2 条与 `RuntimeLogStoreTest` 7 条全绿。
- AC-0002：TICK-VALID，re_verified。默认 100 MB 与 `10..1000` 区间在 `agent_config.kt:93`-`:95`，配置校验 `:76`-`:77`，设置页非法输入显式拦截（`AgentSettingsActivity.kt:595`-`:608`）；日志与截图合并计入 `RuntimeLogRetention.totalBytes(root)`（`runtime_log_store.kt:365`-`:367`、`:579`-`:593`），超限按 `started_at_ms` 最旧任务优先整目录清理，受保护任务只裁最早步骤与日志行（`:519`-`:556`），收尾以本次任务为受保护目录（`:307`-`:310`），调低上限触发 `enforceQuota()`（`AgentSettingsActivity.kt:610`）按最旧任务优先清理；复跑 `RuntimeLogStoreTest` 7 条、`RuntimeLogQuotaConfigTest` 4 条、`RuntimeLogSettingsUiTest` 3 条全绿。
- AC-0003：TICK-VALID，re_verified。设置页展示 `已用 / 上限`（`AgentSettingsActivity.kt:1198`-`:1202`、`:1205`-`:1216`）、确认后清空（`:1220`-`:1247`，`runtime_log_store.kt:314`-`:322`）、`CreateDocument` 结果流式写 ZIP（`AgentSettingsActivity.kt:1249`-`:1275`，`runtime_log_store.kt:326`-`:342`）；口令备份仅序列化配置与任务记录、不含 `runtime_logs` 文件（`agent_state.kt:26`-`:60`、`local_agent_store.kt:47`-`:50`）；复跑 `RuntimeLogSettingsUiTest` 3 条（用量/清空/导出解压）全绿。实现层证据独立于 test 轴对备份断言的评价。

coverage = 3/3

verdict: PASS

## Round 4 (2026-12-09T09:08:23+08:00)

reviewed_scope: 6589b7c10348b564

### 复验执行记录

- 指纹重算：以 `task.py review-status` 同源函数（`review_scope_fingerprint`，anchor `315d208cd7d3f881e259c4294ef4eb97f4618524`、task_dir 为本 task 目录）重算得 `6589b7c10348b564`，与 Round 3 及派审注入值一致；实现源码与测试自 Round 3 未变（`runtime_log_store.kt` 08:33:27、`local_agent_runtime.kt` 07:59:24、`AgentSettingsActivity.kt` 07:59:09、`runtime_log_quota_config_test.kt` 08:55:33）。
- 交付面复核：`git status --short` 中除 reviewer 自身 `review_code.md` / `review_test.md` 外，无 reviewer 不可见的新交付文件；`t0134` 两文件均为纯新增旁支 `draft`，不计入 t0122 指纹。
- 测试复跑：`./src/gradlew :app:testDebugUnitTest --tests 'com.aiou.agent.agent.RuntimeLog*' --tests 'com.aiou.agent.ui.RuntimeLogSettingsUiTest' --rerun-tasks`（JAVA_HOME 指向本机 openjdk@17），30 task 全量执行，4 个测试类 16 用例 0 失败 0 跳过（`RuntimeLogStoreTest` 7、`RuntimeLogQuotaConfigTest` 4、`RuntimeLogCaptureTest` 2、`RuntimeLogSettingsUiTest` 3）。

### 前轮 finding 复核

- t0122_code_f0001：已消除且未回退。`finishInternal` 先以本次 `taskId` 执行 `enforceLocked(taskId)`，其后才清空 `activeTaskId`（`runtime_log_store.kt:307`-`:310`）；整目录淘汰仅作用于 `dir.name != activeTaskId`（`:528`-`:534`），受保护任务走删最早截图再裁 `steps.jsonl` 最早行（`:542`-`:556`）。Round 2 撤回「空闲态调低上限整目录删除」子场景的判断本轮维持：该场景下无活跃任务，整体清理最旧任务符合 AC-0002 与已批测试策略。
- t0122_code_f0002~f0007：代码现状与 Round 2/3 一致，`progress.md` Round 1 表逐条标 `遗留` 指向 `t0134`，处置有效。核对遗留锚点未漂移：终态 `blocked/terminal`（`local_agent_runtime.kt:69`-`:78`）、重试步同名覆盖（`local_agent_runtime.kt:81` 不递增 `actionStep`；`runtime_log_store.kt:163`、`:458`-`:474`）、导出后回读整包（`AgentSettingsActivity.kt:1249`-`:1275`）、两处合并行（`:633`、`:1284`）、`RuntimeLogUsage.summary()` 零引用（`runtime_log_store.kt:41`）、每步全量递归与解密取配额（`:213`、`:248`、`:309`、`:385`-`:388`、`:104`-`:105`）。
- t0122_code_f0008：遗留登记成立，代码仍为先删 `step_NNNN.jpg`（`:542`-`:552`）后裁日志行（`:554`-`:556`），`readTask` 只聚合现存截图（`:355`-`:357`）、`countStepLines` 仍计入已删截图的步（`:418`-`:425`），悬空引用缺陷未变，按 minor 承接。
- t0134 处置有效性：`docs/tasks/t0134_runtime_log_terminal_retry_and_zip_refinements/task.md` 为合法草稿形态（仅 `# Task spec` + `## 背景`，`- 来源` / `- 内容`），`progress.md` front matter `status: "draft"`，第 1~7 条逐项覆盖 code f0002~f0008（含 f0008 的按步成对淘汰）与 test f0004~f0008；草稿未伪造契约区或 AC，符合 `usage.md` 草稿约束。

### 本轮新发现

0 条。交付内容与 Round 3 完全一致；重扫安全、契约·类型、性能·资源、架构·可维护性、健壮性·可观测、文档一致性视角，未发现新的可观测缺陷。

### 结论

- 前轮 finding 复核：f0001 已消除且未回退；f0002~f0008 全部以 minor 遗留 `t0134`，登记内容与代码现状逐条一致，处置有效。
- 本轮新发现：0 条。
- 未进表的提示：
    - 文件过大：`src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt` 664 行（新建实现源码，超 400 行 minor 阈值，store/retention/adapter 未拆）；`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1628 行（本 task 净增约 158 行，本身已超 800 行）。
    - 圈复杂度：`RuntimeLogRetention.enforce` 近似 CC≈13（建议拆为「淘汰整任务」与「裁剪任务内记录」两段，不进表）。
    - 安全：日志仅写 goal/model/base_url、观察结构、原始响应与截图，未新增密钥落盘路径；`AndroidManifest.xml:31` `allowBackup="false"`，`filesDir` 内容不入云备份。`base_url` 若被用户拼入凭证会明文进入 `task.json`（沿用 Round 1 提示，无变化）。
    - 只读查询面边界：`readTask(taskId)` / `readScreenshot(taskId, step)` 直接以 `File(root, taskId)` 拼接（`runtime_log_store.kt:350`-`:363`），当前仅进程内调用、taskId 为 UUID；`t0125` 对外暴露时须校验 taskId，避免 `..` 越出留存根。属下游复用注意项，不构成当前缺陷。
    - 测试轴提示（属 test reviewer 职责，不改变 code 轴结论）：`review_test.md` 最近一轮写于 08:54:30、指纹 `6d3de9f15468fe3e`，而 `runtime_log_quota_config_test.kt` 08:55:33 才被重写，当前指纹为 `6589b7c10348b564`；`task.py review-status` 因此报 `review_scope=stale`、`test_verdict=FAIL`（AC-0003 TICK-VOID），需 test 轴按最终内容重审。
- 总体判断：代码交付面自 Round 3 未变，未解决 critical / important 为 0，三条 AC 在实现层均成立，code 轴 PASS。
- 系统性 follow-up：`t0134`（已登记，承接 f0002~f0008 及相关测试补强）；无新增。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`LocalAgentRuntime.run` 在开始/每步/终态分别调用 sink（`local_agent_runtime.kt:26`-`:41`、`:120`-`:122`），`appendStep` 对每步无条件写 `steps.jsonl` 与 `step_NNNN.jpg`（`runtime_log_store.kt:161`-`:214`、`:458`-`:474`），密码字段只记 `password_field=true` 不跳过（`:184`），受保护标记记 `secure_frame` 原样（`:183`），风险停手 `appendBlocked` 携带原帧（`local_agent_runtime.kt:90`-`:99`、`runtime_log_store.kt:226`-`:248`）；复跑 `RuntimeLogCaptureTest` 2 条、`RuntimeLogStoreTest` 7 条全绿。
- AC-0002：TICK-VALID，re_verified。默认 100 MB 与 `10..1000` 常量为 `agent_config.kt:93`-`:95`，配置校验 `:76`-`:77`，设置页非法输入显式拦截（`AgentSettingsActivity.kt:595`-`:603`）；日志与截图合并计入 `RuntimeLogRetention.totalBytes`（`runtime_log_store.kt:365`-`:367`、`:579`-`:593`），超限按 `started_at_ms` 最旧任务优先整目录清理，受保护任务只裁最早截图与日志行（`:519`-`:556`），收尾以本任务为受保护目录（`:307`-`:310`），调低上限后立即 `enforceQuota()`（`AgentSettingsActivity.kt:610`）按最旧任务优先清理；复跑 `RuntimeLogStoreTest` 7 条、`RuntimeLogQuotaConfigTest` 4 条、`RuntimeLogSettingsUiTest` 3 条全绿。
- AC-0003：TICK-VALID，re_verified。设置页展示 `已用 / 上限`（`AgentSettingsActivity.kt:1198`-`:1216`）、确认后一键清空（`:1220`-`:1247`，`runtime_log_store.kt:314`-`:322`）、`CreateDocument` 结果流式写 ZIP（`:1249`-`:1275`，`runtime_log_store.kt:326`-`:342`）；`AgentState.encode` 只序列化 config/records/memory/pairing（`agent_state.kt:26`-`:60`、`:37` 仅新增配额值），`LocalAgentStore.exportBackup` 即 `AgentBackup.seal(state.encode(), ...)`（`local_agent_store.kt:47`-`:50`），运行日志与截图不在备份输入内；复跑 `RuntimeLogSettingsUiTest` 3 条（用量/清空/导出解压）全绿。实现层证据独立于 test 轴对备份断言的评价。

coverage = 3/3

verdict: PASS
