# Task review t0134（reviewer_focus: 代码）

- task：`t0134_runtime_log_terminal_retry_and_zip_refinements`
- spec：`docs/tasks/t0134_runtime_log_terminal_retry_and_zip_refinements/task.md`
- diff_anchor：`cbd4164ea81d5974fe8e63d5b345d5f73676aa34`
- target：`git diff cbd4164ea81d5974fe8e63d5b345d5f73676aa34`
- round：1
- reviewed_at：2026-12-09T21:01:38+08:00

reviewed_scope: b74316a13a2baa18

## Findings

### t0134_code_f0001 - stepAttempts 与 attemptSeededTasks 在任务收尾后不清理，单例 store 内无界增长

- 严重度：minor
- 锚点：行为缺陷（资源泄漏）。进程级单例 store 每完成一个任务， attempts 缓存净增一份条目且永不释放，长期前台运行的助手进程内存单调增长；不影响当前 AC 行为。
- 位置：`src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:128`（`stepAttempts`/`attemptSeededTasks` 声明）、`:480`（`nextStepFileName` 写入）、`:488`（`ensureAttemptsSeededLocked` 写入）；单例复用见 `src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:444`
- 问题：两处集合只在 `beginTask` 按同一 taskId 清理（`runtime_log_store.kt:141`）与 `clearAll` 全清（`:344`）；`finishInternal`（`:305`）不清理，已完成任务的 `(taskId, step)` 条目与已种子 taskId 在进程生命周期内只增不减。
- 建议：`finishInternal` 末尾（`enforceLocked(taskId)` 后）按 taskId 清除 `stepAttempts` 对应键并移除 `attemptSeededTasks` 成员；误清后若再有写入，`ensureAttemptsSeededLocked` 会从落盘文件重新播种，序号不回退。

### t0134_code_f0002 - RuntimeLogRetention.enforce 圈复杂度约 21，本 task 新增成对裁剪分支

- 严重度：minor
- 锚点：代码质量（圈复杂度标准 ≥15 → minor）。无已观测缺陷；风险在同一函数内 total 记账分支密集，后续改动易在成对淘汰/孤儿清理/仅日志裁剪间引入记账错误。
- 位置：`src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:649`（`RuntimeLogRetention.enforce`，至 `:741`）
- 问题：手算近似 McCabe 约 21（基数 1 + 顶层早返 2 + 整任务淘汰条件含 `&&` 约 2 + Elvis/三元约 2 + 文件循环及删除条件约 4 + 孤儿清理 while 与条件约 3 + 仅日志 drop 循环约 4 + 写回条件约 3）；本 task 在该函数新增成对淘汰、孤儿清理与 drop-in-place 三段分支。环境无 lizard，数值为手算近似。
- 建议：抽 `trimActiveTaskPairs` / `dropOrphanLines` / `trimOldestKeptLines` 私有 helper，各自只维护 total 记账与 `trimmed` 列表，`enforce` 只保留编排顺序。

### t0134_code_f0003 - 写盘失败路径下 appendLine 不补记已落盘部分字节，内存索引漂移至重建前

- 严重度：minor
- 锚点：行为缺陷（健壮性，仅失败路径）。`appendText` 中途抛错（磁盘满/IO 异常）时部分行字节已落盘但索引增量未执行，`usage()` 与配额裁剪基于偏小总数，直到进程重启或超配额触发重建（偏小恰使重建不触发）；正常路径精确性不受影响，AC-0005 已由测试覆盖正常路径。
- 位置：`src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:569`（`appendLine`）；同型先记 before 的 `writeMeta:550`、`writeScreenshot:576` 在 move 失败时目标未变、无漂移，仅 append 模式有部分落盘窗口
- 问题：`appendText` 成功后才按文本字节数 `addIndexedBytesLocked`（`:572`），异常时已写入的字节无人补记，`execute` 仅记日志（`:430`）不修复索引。
- 建议：append 前后取目标文件 `length()` 差值作为增量，在 `finally` 中补记（覆盖抛错时已落盘部分），或 append 失败时标记索引未初始化，下次 `ensureIndexLocked` 触发一次性重建。

## 结论

- 本轮新发现：3 条（均为 minor，无 critical / important）
- 未进表的提示：文件过大——`src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt` 689 行（≥400 建议拆分阈值），本 task 净增 162 行，按降级规则仅提示不进表；`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1864 行但本 task 净减 11 行，未满足净增条件。范围外观察——全量 `:app:testDebugUnitTest` 两次运行均出现多个类测试 XML 结果写入失败（0 字节、BUILD FAILED 于写结果阶段），命中含本 task 未触及的类（BLE/备份/OTA 等）；可读 XML 汇总 400 测试 0 failures/0 errors，命中类单独重跑均通过，属环境级 flake 非本 diff 引入。安全/契约扫过：ZIP 条目名、截图名均来自应用私有目录内自生成文件，无新增外部输入拼接或敏感信息落盘路径；`exportZip` 返回值变更与 `step_XXXX_N.jpg` 命名扩展的仓内读取面（`stepNumberOf`/`readScreenshot`/`screenshotSteps`）均已同步，无已知破坏。
- 总体判断：8 条 AC 实现层均真实落地且新断言非恒真/非弱化（逐条证据见下）；仅 3 条 minor 不阻断放行。
- 系统性 follow-up：建议标题「Gradle 全量单测 XML 结果写入失败排查」slug `gradle_test_xml_write_flake`（非阻断，先在干净环境复现确认是否与并行 fork/资源有关）；现存 task 列表无等价项。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。守卫在 `local_agent_runtime.kt:71` 与正常终态集合 `:373`，唯一 `terminal` 行写入点受控，风险停手两处 `risk_pause`（`:92`、`:100`）不受影响，`max_time` 在 `:67` 直接收尾不写 blocked 行；`RuntimeLogCaptureTest` 重跑 4/4 通过，含正常终态四类无行与异常终态两类有行断言。
- AC-0002：TICK-VALID，re_verified。尝试序号命名 `runtime_log_store.kt:621`、播种防覆盖 `:488`、步号解析兼容后缀 `:628`；`RuntimeLogStoreTest` 重跑 14/14 通过，含重试帧双文件、引用列表与 `readScreenshot` 取最新帧断言。
- AC-0003：TICK-VALID，re_verified。成对淘汰与孤儿行清理在 `runtime_log_store.kt:690` 与 `:709`；测试断言裁剪后截图、行引用、`stepCount` 与实存总字节三方一致，随套件重跑通过。
- AC-0004：TICK-VALID，re_verified。`exportZip` 流式计数返回 `runtime_log_store.kt:357`，设置页消费返回值且活动文件内 `ZipInputStream` 已清零（`AgentSettingsActivity.kt:1477`）；存储层断言计数 3 与条目一致、UI 断言导出状态文案精确一致，套件重跑通过。
- AC-0005：TICK-VALID，re_verified。内存索引一次性重建加增量记账 `runtime_log_store.kt:454` 与 `:550`，每步裁剪走缓存配额 `:437`（任务开始刷新一次 `:140`、设置页保存时刷新 `AgentSettingsActivity.kt:657`），不再每步递归统计或解密；测试以独立遍历实存字节断言索引精确相等、配额解析次数为 1、1001 字节级裁剪回落上限，重跑通过（失败路径漂移见 f0003，minor）。
- AC-0006：TICK-VALID，re_verified。`RuntimeLogUsage.summary()` 与全部仓内引用清零，ZIP 回读代码与 `ZipInputStream` 导入移除，两处合并行拆行 `AgentSettingsActivity.kt:680` 与 `:1495`；编译与 `RuntimeLogSettingsUiTest` 4/4 重跑通过，用量摘要字段行为未变。
- AC-0007：TICK-VALID，re_verified。`RuntimeLogStoreTest` 新增风险/异常持久化断言（blocked 行字段、独立截图字节、失败终态错误字段）与仅日志裁剪断言（最旧行淘汰、最新保留、裁剪标记、字节回落），随套件 14/14 通过。
- AC-0008：TICK-VALID，re_verified。UI 测试以两任务落盘后调低上限断言最旧任务淘汰且用量回落上限、1001 越界提示精确文案；adapter 测试断言模型/地址/原始响应落行，`VlmClientTest` 新增原始响应填充断言（成功与 503 两路），三套件重跑全过。

coverage = 8 / 8

verdict: PASS

## Round 2 (2026-12-09T21:05:19+08:00)

reviewed_scope: d154bb856f9085d9

## Findings

### t0134_code_f0004 - 新建 trimActiveTask 手算圈复杂度约 17，仍达 ≥15 阈值（f0002 修不彻底的延续记账）

- 严重度：minor
- 锚点：代码质量（圈复杂度标准 ≥15 → minor；新建函数一上来达阈值）。无已观测行为缺陷；成对淘汰、孤儿清理、仅日志 drop 三段 total 记账仍耦合在一个函数，后续改动任一段都需通读全函数才能确认记账不互相影响。
- 位置：`src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:688`（`trimActiveTask`，至 `:763`）
- 问题：手算近似 McCabe 约 17（基数 1 + 日志存在三元 1 + 文件循环与 break 条件 2 + 配对行字节三元 1 + 删除成功及行内条件 2 + 孤儿 while 与条件项 3 + drop 段条件与 while 项 3 + drop>0 判断 1 + 写回条件项 2 + 空集三元 1）；`enforce` 本体已降至约 7，但复杂度整体搬入该新建函数未再拆分。
- 建议：按三段再拆私有 helper（截图-行成对淘汰、孤儿行清理、最旧行 drop），每段只返回新 total 并追加 `trimmed`，`trimActiveTask` 只做编排；行为不变，现有裁剪测试应全绿。

## 结论

- 前轮 finding 复核：`t0134_code_f0001` 已消除——`finishInternal` 收尾清尝试缓存（`runtime_log_store.kt:333`），超配额重建后按现存任务目录再裁剪（`:447`），正常收尾与整任务淘汰两条路径均不再无界增长；`t0134_code_f0003` 已消除——`appendLine` 改为前后文件长度差并在 `finally` 记账（`:573`），部分写失败时增量为实际落盘字节；`t0134_code_f0002` 修不彻底——`enforce` 已拆出 `trimActiveTask`（`:684`），但新函数手算 CC 约 17 仍达阈值，以本轮 `t0134_code_f0004`（minor）继续记账，不回溯改判前轮结论。
- 本轮新发现：1 条（minor，无 critical / important）；修复过程未引入新行为缺陷：两处缓存清理键域与重建后索引任务集一致，`finally` 长度差对删文件/截断均产生可解释增量，`trimActiveTask` 为等价搬移（total 入参/返回值与 `trimmed` 列表语义未变）。
- 未进表的提示：文件过大——`src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt` 873 行（≥800 阈值），本 task 相对锚点净增 184 行，按降级规则仅在此提示、不进 finding 表，无证据显示已直接致行为分叉；`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1853 行但本轮未触碰且相对锚点净减。本轮仅跑定向套件未重跑全量，Round 1 记录的 XML 结果写入 flake 无新增证据。
- 总体判断：前轮三条 minor 中两条消除、一条以新编号 minor 延续；8 条 AC 仍全量真实支撑，仅有 minor 时可 PASS。
- 系统性 follow-up：沿 Round 1 建议「Gradle 全量单测 XML 结果写入失败排查」slug `gradle_test_xml_write_flake`（非阻断），无新增项。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。守卫与终态集合仍在 `local_agent_runtime.kt:71` 与 `:373`；`RuntimeLogCaptureTest` 重跑 4/4，其中正常终态用例补齐 `max_time`（TIME 模式零时长）断言且回执状态精确匹配。
- AC-0002：TICK-VALID，re_verified。命名/播种/解析代码未变（`runtime_log_store.kt:484`、`:492`、`:628`）；套件重跑通过且新增 store 重启后续排尝试序号至 `_3` 用例，旧帧不被覆盖断言保持。
- AC-0003：TICK-VALID，re_verified。成对淘汰逻辑等价搬入 `trimActiveTask`（`:688`），成对与仅日志两用例随 `RuntimeLogStoreTest` 15/15 重跑通过，`stepCount` 与实存字节一致性断言保持。
- AC-0004：TICK-VALID，re_verified。流式计数 `exportZip` 未变；用例新增返回计数与解压实际条目数互等断言，随套件重跑通过，设置页消费与零回读状态未变。
- AC-0005：TICK-VALID，re_verified。索引重建/增量/配额单次解析未变，`appendLine` 改长度差记账（`:573`）；用例新增第二任务开始后配额解析次数为 2 的断言，精确字节与 1001 字节级用例随套件重跑通过。
- AC-0006：TICK-VALID，re_verified。`summary()` 死代码、ZIP 回读与两处合行处理本轮生产代码未再改动，`RuntimeLogSettingsUiTest` 重跑 4/4 通过。
- AC-0007：TICK-VALID，re_verified。风险/异常持久化与仅日志裁剪用例未变，随 `RuntimeLogStoreTest` 15/15 重跑通过。
- AC-0008：TICK-VALID，re_verified。调低上限 UI 用例、adapter 原始响应（新增 meta 哨兵篡改以区分转发与回退）、`VlmClientTest` 原始响应两路断言均随定向套件重跑通过。

coverage = 8 / 8

verdict: PASS

## Round 3 (2026-12-09T21:07:03+08:00)

reviewed_scope: f79c7bae56c5fd29

## Findings

本轮无新发现。

## 结论

- 前轮 finding 复核：`t0134_code_f0004` 已消除——`trimActiveTask` 拆为编排层（`runtime_log_store.kt:688`，手算 CC 约 5）加 `evictPairedSteps`（`:714`，约 6，含文件过滤 lambda 至多 8）、`removeOrphanStepLines`（`:750`，约 4）、`dropOldestLogLines`（`:764`，约 4），全部低于 10，新建函数达阈值条件不再成立；行为等价已逐段核对——三段顺序与 total 传递、截图与配对行同删、孤儿清理、drop 守卫（原 `total>quota` 外层判断与新 while 条件等价）均未变，写回触发由 `logChanged` 标志改为行数变化判断（`:704`），而 `keptLines` 全程只删不增，两者等价；`t0134_code_f0001`、`t0134_code_f0003` 本轮未触碰对应代码（收尾清理 `:333`、`appendLine` 长度差 `:573`），状态保持 Round 2 已消除结论。
- 本轮新发现：0 条。
- 未进表的提示：文件过大——`src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt` 891 行（≥800 阈值），本 task 相对锚点净增 202 行，按降级规则仅在此提示、不进 finding 表，无证据显示已直接致行为缺陷；其余触及文件行数与 Round 2 一致。本轮为纯重构（测试文件相对 Round 2 无改动），既有成对裁剪/仅日志裁剪用例即等价性回归证据，已随套件重跑全绿。
- 总体判断：Round 2 延续的 minor 已消除，无 critical / important，8 条 AC 仍全量真实支撑。
- 系统性 follow-up：沿 Round 1 建议「Gradle 全量单测 XML 结果写入失败排查」slug `gradle_test_xml_write_flake`（非阻断），本轮定向运行无新增证据。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。终态守卫与集合未变（`local_agent_runtime.kt:71`、`:373`），`RuntimeLogCaptureTest` 重跑 4/4（含 `max_time` 用例）。
- AC-0002：TICK-VALID，re_verified。命名/播种/解析未变（`runtime_log_store.kt:484`、`:492`、`:628`），重试双帧与重启续排用例随 `RuntimeLogStoreTest` 15/15 重跑通过。
- AC-0003：TICK-VALID，re_verified。成对淘汰拆分后逻辑逐段等价（`:714`、`:750`、`:764`），成对与仅日志裁剪用例断言的目录、行引用、`stepCount` 与实存字节一致性在重构后全绿。
- AC-0004：TICK-VALID，re_verified。流式计数与设置页消费未变，计数与解压条目互等断言随套件重跑通过。
- AC-0005：TICK-VALID，re_verified。内存索引与配额单次解析未变（`appendLine` 长度差记账 `:573`），精确字节、两次配额解析与 1001 字节级用例随套件重跑通过。
- AC-0006：TICK-VALID，re_verified。死代码移除与合行拆分本轮未再改动，`RuntimeLogSettingsUiTest` 重跑 4/4 通过。
- AC-0007：TICK-VALID，re_verified。风险/异常持久化与仅日志裁剪（经 `dropOldestLogLines` 等价搬移）用例随套件 15/15 重跑通过。
- AC-0008：TICK-VALID，re_verified。调低上限 UI 用例与 adapter/`VlmClient` 原始响应断言随定向套件（SettingsUi 4/4、VlmClient 7/0、OpenApiServer 22/0）重跑通过。

coverage = 8 / 8

verdict: PASS
