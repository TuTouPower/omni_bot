# Task review t0134（reviewer_focus: 测试）

- task：`t0134_runtime_log_terminal_retry_and_zip_refinements`
- spec：`docs/tasks/t0134_runtime_log_terminal_retry_and_zip_refinements/task.md`
- diff_anchor：`cbd4164ea81d5974fe8e63d5b345d5f73676aa34`
- target：`git diff cbd4164ea81d5974fe8e63d5b345d5f73676aa34`
- round：1
- reviewed_at：2026-12-09T21:02:06+08:00

reviewed_scope: b74316a13a2baa18

## Findings

### t0134_test_f0001 - AC-0001 未覆盖 max_time 子情形，max_steps 子断言在旧行为下亦为绿

- 严重度：minor
- 锚点：AC-0001
- 位置：`src/app/src/test/java/com/aiou/agent/agent/runtime_log_capture_test.kt:193-236`
- 问题：`normal terminals` 仅断言 finished/finished_partial/ask_user/max_steps 四态（:204-235），未含 AC-0001 明列的 max_time；max_time 生产路径在 `src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt:65-67` 直达返回、永不经 Terminate 分支，max_steps 经 `local_agent_runtime.kt:325-326` finishLoopExhausted 直达返回，两者在旧代码下同样不写 blocked 行，属非判别断言。finished/partial/ask_user 经 Terminate（`agent_action_chain.kt:65`、`local_agent_runtime.kt:141`）的断言对旧行为判别有效，故仅子情形缺口。
- 建议：补 TIME 限额模式的 max_time 用例断言 blocked 为空（表征断言），或在测试名/注释中注明 max\_\* 两态不经 Terminate 分支。

### t0134_test_f0002 - 重启后尝试序号播种分支无测试，删除播种逻辑全绿

- 严重度：minor
- 锚点：AC-0002
- 位置：`src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:480-501`；`src/app/src/test/java/com/aiou/agent/agent/runtime_log_store_test.kt:254-278`
- 问题：`ensureAttemptsSeededLocked`（新 Store 实例/任务目录已存在 `step_0001_2.jpg` 时续排 `_3`）无任何用例触达；现有重试用例均为同一 Store 实例内连续 appendStep。删除播种逻辑（`runtime_log_store.kt:488-501`）现有测试仍全绿。同理 >2 次尝试编号未断言。
- 建议：新增用例：预置 `step_0001.jpg`+`step_0001_2.jpg` 后新建 Store 对同任务 appendStep，断言新行引用 `step_0001_3.jpg` 且前两帧字节不变。

### t0134_test_f0003 - 配额「每任务解析一次」仅单任务断言，第二任务刷新未钉

- 严重度：minor
- 锚点：AC-0005
- 位置：`src/app/src/test/java/com/aiou/agent/agent/runtime_log_store_test.kt:366-384`
- 问题：用例标题称 once per task，但仅构造单个任务并断言 `quotaCalls == 1`（:383）。删除 `beginTask` 的 `refreshQuotaLocked()`（`runtime_log_store.kt:140`）后，同一 Store 第二个任务仍复用首任务缓存配额，该用例与 1001 字节用例均仍为绿；给出配额值在任务间变化的场景即失配。调低上限 UI 用例（`runtime_log_settings_ui_test.kt:171-199`）走 `enforceQuota()` 入口刷新，不覆盖 beginTask 刷新。
- 建议：同一 Store 先后 beginTask 两个任务、配额 lambda 返回不同值，断言 `quotaCalls == 2` 且第二任务 `usage().quotaBytes` 为新值。

### t0134_test_f0004 - adapter 模型盖章断言不可与 meta 回退区分，盖章接线未被钉住

- 严重度：minor
- 锚点：AC-0008
- 位置：`src/app/src/test/java/com/aiou/agent/agent/runtime_log_store_test.kt:398-421`；`src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:820-830`
- 问题：用例断言行内 model/base_url 等于激活配置（:418-419），但 adapter.start 同值写入 task.json（`runtime_log_store.kt:799-809`），store.appendStep 在 model 为空时回退读 meta。删除 adapter.step 的 `model = taskModel, baseUrl = taskBaseUrl` 传参（:828-829）后断言仍绿，用户可见结果不变，故该用例未钉住盖章接线本身；其中 raw_response 转发断言（:420）对删除转发判别有效，不在此列。
- 建议：改配置或改 meta 后再 step 以隔离盖章来源，或删去该名中盖章宣称、仅保留原始响应断言。

### t0134_test_f0005 - ZIP Store 层未断言返回计数与实际条目数相等

- 严重度：minor
- 锚点：AC-0004
- 位置：`src/app/src/test/java/com/aiou/agent/agent/runtime_log_store_test.kt:236-252`
- 问题：用例断言 `exportZip` 返回 3（:237）且解析出三个键存在（:248-251），但未断言 `entries.size == 3`。若实现多写一条条目而返回值仍为 3，Store 层用例仍绿；UI 层状态文案精确断言（`runtime_log_settings_ui_test.kt:153-154`）可兜住计数显示侧，故仅 Store 层相等性未直钉。
- 建议：补 `assertEquals(3, entries.size)` 与返回计数互等断言。

## 结论

- 改测方向复核：无迁就实现的改测。既有三处修改均为加强：`runtime_log_store_test.kt:237` 由调用改为 `assertEquals(3, exportZip)`（新 API 语义）；`runtime_log_settings_ui_test.kt:95-100` 先清空状态文本再精确断言 1001 提示原文，消除陈旧状态使 await 假绿的路；`runtime_log_settings_ui_test.kt:153-154` 增加导出计数状态精确断言。无删断言、无反转、无弱化、无删测试。危险模式扫描（恒真断言、skip/only、注释断言、静默错误、阈值掩盖、条件跳过、程序赋值替代交互）对全部新增行零命中；`quota.setText + performClick`（`runtime_log_settings_ui_test.kt:191-194`）为真实 UI 交互。
- 变异推理摘记：AC-0002 旧命名覆盖写使文件名表与字节断言必红；AC-0003 旧裁剪仅删截图行保留失效引用，`lines.none` 与 stepCount 断言必红；AC-0001 旧 Terminate 无条件写 terminal 行使 finished/partial/ask_user 三断言必红；AC-0005 旧每步调用 quotaBytes 使 `quotaCalls == 1` 必红；AC-0007 仅日志裁剪与 AC-0008 调低上限淘汰、VlmClient 原始响应为既有行为的表征钉桩（AC 原文即要求补托底断言），旧行为下亦绿但非假绿，断言均触达真实生产路径。mock 边界：RecordingSink 为 RuntimeLogSink 生产接缝替身、VlmClient 经 OkHttp 拦截器、Store/UI 用例驱动真实临时目录与真实视图，未 mock 被测逻辑。
- 本轮新发现：5 条（全 minor）
- 未进表的提示：全量 `:app:testDebugUnitTest` 两次运行均在写 XML 结果阶段失败（12 个类结果文件为空、BUILD FAILED），但已解析 400 个测试 0 failures/0 errors，且失败类含本 diff 未触及的类、子集单独重跑（RuntimeLogSettingsUiTest + StandaloneStandbyUiTest）BUILD SUCCESSFUL，判定为与本 diff 无关的执行环境问题，不计入 finding；定向四类重跑证据见 AC 复验行。
- 总体判断：无 critical/important，八条 AC 打勾均有判别有效或表征有效的真实断言支撑，PASS（5 条 minor 待实施侧处置）。
- 系统性 follow-up：建议「修复全量 JVM 单测 XML 结果写入失败」slug `fix_full_unit_test_xml_write_failure`（非阻断本 task）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`runtime_log_capture_test.kt:193-257` 四正常终态断言 blocked 为空、两异常终态断言 single terminal 行，旧 Terminate 无条件写行时三条 Terminate 路径必红；重跑 RuntimeLogCaptureTest 4/4 通过。max_time 子情形缺口见 t0134_test_f0001（minor）。
- AC-0002：TICK-VALID，re_verified。`runtime_log_store_test.kt:254-278` 精确断言文件名表、两帧字节、行引用实存、readTask/readScreenshot 取最新尝试、readTaskMeta 去重步号；旧覆盖写命名下文件名与首帧字节断言必红；重跑 RuntimeLogStoreTest 通过。
- AC-0003：TICK-VALID，re_verified。`runtime_log_store_test.kt:280-309` 以精确配额触发单任务成对淘汰，断言截图删除、对应行删除、无失效引用、stepCount==1 且与实存字节一致；重跑通过。
- AC-0004：TICK-VALID，re_verified。`runtime_log_store_test.kt:236-252` 断言 exportZip 返回值 3 与条目内容；`runtime_log_settings_ui_test.kt:153-154` 精确断言「（3 个文件）」状态文案；diff 已移除整包回读计数代码。条目数互等缺口见 t0134_test_f0005（minor）。
- AC-0005：TICK-VALID，re_verified。`runtime_log_store_test.kt:366-384`以计数配额 lambda 钉住每任务单次解析且总字节与实存精确相等，`:386-396` 断言 1001 字节级阈值裁剪后仍精确；1001 越界提示原文见 `runtime_log_settings_ui_test.kt:95-100`；重跑通过。第二任务刷新缺口见 t0134_test_f0003（minor）。
- AC-0006：TICK-VALID，re_verified。`RuntimeLogUsage.summary()` 删除后全仓无调用点（grep 零命中），两处合并行已拆分（`AgentSettingsActivity.kt:680`、`AgentSettingsActivity.kt:1495` 附近）；目标类 4 个测试类 29 个测试重跑全过、编译通过，全量已解析 400 测试零失败（XML 写入环境问题见未进表提示）。
- AC-0007：TICK-VALID，re_verified。`runtime_log_store_test.kt:311-329` 断言仅日志行裁剪保留最新行与裁剪范围；`:331-364` 断言 blocked 行字段、截图落盘、failTask 的 error/error_type 与 task.json 状态持久化；重跑通过。
- AC-0008：TICK-VALID，re_verified。`runtime_log_settings_ui_test.kt:171-199` 经真实 UI 点击保存 10MB 后断言最旧任务被淘汰且用量入限；`runtime_log_store_test.kt:398-421` 与 `VlmClientTest.kt:89-108` 分别精确断言 adapter 转发与 VlmClient 成功/HTTP 失败两路 rawResponse 字段；重跑通过。adapter 盖章隔离缺口见 t0134_test_f0004（minor）。

coverage = 8 / 8

verdict: PASS

## Round 2 (2026-12-09T21:04:54+08:00)

reviewed_scope: d154bb856f9085d9

## Findings

本轮无新 finding。

## 结论

- 前轮 finding 复核：t0134_test_f0001 已消除——`runtime_log_capture_test.kt:242-250` 新增 TIME 模式 `maxDurationMs = 0` 的 max_time 用例，精确断言状态为 STATUS_MAX_TIME、blocked 为空、finished 状态一致（表征性质，与 Round 1 认定一致）；t0134_test_f0002 已消除——`runtime_log_store_test.kt:282-302` 新建 Store 实例续写同任务，断言 `step_0001_3.jpg` 落盘且前两帧字节与行引用表精确，删除播种逻辑时必红；t0134_test_f0003 已消除——`runtime_log_store_test.kt:409-413` 第二个任务后断言 `quotaCalls == 2` 且用量与实存精确相等，删除 beginTask 刷新时必红；t0134_test_f0004 已消除——`runtime_log_store_test.kt:436-454` 在 start 与 step 之间将 meta.model 篡改为哨兵值，行内 model 仍断言为 adapter-model，删除 adapter 转发传参走 meta 回退时得哨兵必红（base_url 与 model 同一传参/回退机制，已由 model 哨兵钉住）；t0134_test_f0005 已消除——`runtime_log_store_test.kt:237-249` 同时断言返回值 == 3、entries.size == 返回值、条目内容，返回值与实际条目任一不一致必红。
- 改测方向复核：无。Round 2 测试增量全为新增断言/新增用例（max_time 子断言、重启续排用例、第二任务配额计数、meta 篡改、entries.size 互等），既有断言无删除、反转或弱化；ZIP 用例保留 `assertEquals(3, exportedCount)` 并以局部变量承接返回值，属等价强化。危险模式扫描本轮增量零命中（skip/only、恒真断言、静默错误、阈值掩盖、条件跳过均无）。
- 本轮新发现：0 条
- 未进表的提示：adapter 用例可对称地对 meta.base_url 加哨兵篡改（可选扩展，model 哨兵已钉同一机制，不另立 finding）；Round 1 已述全量单测 XML 写入环境问题与本 diff 无关，本轮未复跑全量，定向四类重跑证据见 AC 复验行；无
- 总体判断：Round 1 五条 minor 均真实修复且无换形式弱化，本轮无新 critical/important，各 AC 打勾成立，PASS。
- 系统性 follow-up：建议「修复全量 JVM 单测 XML 结果写入失败」slug `fix_full_unit_test_xml_write_failure`（非阻断本 task，Round 1 同一观察延续）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`runtime_log_capture_test.kt:198-272` 五正常终态（含本轮新增 max_time 子断言 :242-250）断言 blocked 为空、两异常终态断言 single terminal；重跑 RuntimeLogCaptureTest 4/4 通过。
- AC-0002：TICK-VALID，re_verified。`runtime_log_store_test.kt:256-302` 同实例重试与重启续排双场景精确断言尝试文件名、两帧字节、行引用与实存一致，重启场景删除播种必红；重跑 RuntimeLogStoreTest 15/15 通过。
- AC-0003：TICK-VALID，re_verified。`runtime_log_store_test.kt:304-332` 成对淘汰精确配额断言截图与行同删、stepCount 与实存一致、无失效引用；重跑通过。
- AC-0004：TICK-VALID，re_verified。`runtime_log_store_test.kt:236-249` 断言返回值 3、entries.size 与返回值互等、条目内容正确，`runtime_log_settings_ui_test.kt:153-154` 状态文案精确计数；diff 已移除整包回读；重跑通过。
- AC-0005：TICK-VALID，re_verified。`runtime_log_store_test.kt:390-413` 断言首任务 quotaCalls==1、第二任务后 ==2 且索引字节与实存精确一致，`:416-426` 断言 1001 字节阈值裁剪精确，`runtime_log_settings_ui_test.kt:95-100` 断言 1001 提示原文；重跑通过。
- AC-0006：TICK-VALID，re_verified。`RuntimeLogUsage.summary()` 已删且全仓无调用点，两处合并行已拆分；本轮重跑 RuntimeLogSettingsUiTest 4/4 通过且全模块编译通过（全量 XML 写入环境问题见未进表提示，非本 diff）。
- AC-0007：TICK-VALID，re_verified。`runtime_log_store_test.kt:334-352` 仅日志裁剪断言保留最新行与范围，`:354-388` 风险/异常分支断言行持久化、截图与错误字段；重跑通过。
- AC-0008：TICK-VALID，re_verified。`runtime_log_settings_ui_test.kt:171-199` 真实 UI 点击调低上限并断言淘汰落盘，`runtime_log_store_test.kt:428-455` meta 篡改下断言 adapter 盖章与原始响应，`VlmClientTest.kt:89-108` 成功与 HTTP 失败两路 rawResponse 精确断言；重跑通过。

coverage = 8 / 8

verdict: PASS

## Round 3 (2026-12-09T21:06:42+08:00)

reviewed_scope: f79c7bae56c5fd29

## Findings

本轮无新 finding。

## 结论

- 前轮 finding 复核：t0134_test_f0001~f0005 保持已消除——自 Round 2 起测试文件零改动（diff stat 中四个测试文件行数与 Round 2 时一致：capture +105、store +205、settings UI +35、VlmClient +21），Round 2 逐条判定的判别断言原样保留，未出现换形式弱化；唯一增量为生产侧 `trimActiveTask` 拆分（`runtime_log_store.kt:688-781` 拆为 evictPairedSteps / removeOrphanStepLines / dropOldestLogLines 三 helper，调用顺序与回写条件语义与 Round 2 内联版一致）。
- 重构后裁剪行为钉住复核（本轮重点）：成对淘汰由 `runtime_log_store_test.kt:305` 经 `RuntimeLogRetention.enforce` 触达拆分后三 helper，精确配额下断言截图删除、配对行删除、无失效引用、stepCount==1、bytesAfter 与实存一致——helper 丢失配对行删除或回写失效时必红；仅日志裁剪由 `:336` 用例断言最旧行被弃、最新行保留、trimmed 标记在案——dropOldestLogLines 失效时必红；另有 `:177` 活跃任务保护、`:197/:212` 超配额自动裁剪、`:417` 1001 字节裁剪四用例经 Store 入口覆盖同一重构路径。本轮重跑 RuntimeLogStoreTest 15/15 通过，拆分未降低行为覆盖。
- 改测方向复核：无（本轮无测试改动）。危险模式扫描：本轮增量仅生产重构，测试文件无新增行，零命中。
- 本轮新发现：0 条
- 未进表的提示：回写条件由 logChanged 标志改为行数变化比较（`runtime_log_store.kt:700-709`），当前所有行变异均改变行数，语义等价且被上述用例钉住，仅记录观察；无其他。
- 总体判断：重构后裁剪两条策略仍被判别性断言钉住，八条 AC 打勾保持成立，PASS。
- 系统性 follow-up：建议「修复全量 JVM 单测 XML 结果写入失败」slug `fix_full_unit_test_xml_write_failure`（非阻断本 task，Round 1/2 同一观察延续）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`runtime_log_capture_test.kt:198-272` 五正常终态（含 max_time）blocked 为空、两异常终态 single terminal；本轮重跑 RuntimeLogCaptureTest 4/4 通过（测试文件自 Round 2 未变）。
- AC-0002：TICK-VALID，re_verified。`runtime_log_store_test.kt:256-302` 同实例重试与重启续排精确断言文件名、字节、引用一致；重跑 RuntimeLogStoreTest 通过。
- AC-0003：TICK-VALID，re_verified。重构后 `runtime_log_store_test.kt:305` 成对淘汰用例仍经生产 enforce 全路径（evictPairedSteps/removeOrphanStepLines）精确断言截图与行同删、stepCount 与实存一致；重跑通过。
- AC-0004：TICK-VALID，re_verified。`runtime_log_store_test.kt:236-249` 返回值==3 且与 entries.size 互等、内容正确；重跑通过。
- AC-0005：TICK-VALID，re_verified。`runtime_log_store_test.kt:390-413` 两任务配额单次解析计数与索引精确一致，`:417` 1001 字节裁剪精确，`runtime_log_settings_ui_test.kt:95-100` 1001 提示原文；重跑通过。
- AC-0006：TICK-VALID，re_verified。summary() 删除后零调用点、两处合并行已拆分；本轮重跑 RuntimeLogSettingsUiTest 4/4 通过、全模块编译通过。
- AC-0007：TICK-VALID，re_verified。重构后 `:336` 仅日志裁剪用例钉住 dropOldestLogLines（弃最旧、保最新、trimmed 标记），`:356` 风险/异常持久化断言不变；重跑通过。
- AC-0008：TICK-VALID，re_verified。`runtime_log_settings_ui_test.kt:171-199` UI 调低上限淘汰落盘、`runtime_log_store_test.kt:428-455` meta 篡改下 adapter 盖章与原始响应、`VlmClientTest.kt:89-108` 两路 rawResponse 精确断言；重跑通过。

coverage = 8 / 8

verdict: PASS
