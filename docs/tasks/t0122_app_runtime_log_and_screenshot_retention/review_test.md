# Task review t0122（reviewer_focus: 测试）

- task：`t0122_app_runtime_log_and_screenshot_retention`
- spec：`docs/tasks/t0122_app_runtime_log_and_screenshot_retention/task.md`
- diff_anchor：`315d208cd7d3f881e259c4294ef4eb97f4618524`
- target：`git diff 315d208cd7d3f881e259c4294ef4eb97f4618524`
- round：1
- reviewed_at：2026-12-09T08:26:32+08:00

reviewed_scope: 3dcf06e32ae6c495

## 复验执行记录

- `./gradlew :app:testDebugUnitTest` 全量重跑：73 个测试类、375 用例、0 skipped / 0 failures / 0 errors（BUILD SUCCESSFUL）。
- 新增 4 个测试类 15 用例全部执行：`RuntimeLogStoreTest` 6、`RuntimeLogQuotaConfigTest` 4、`RuntimeLogCaptureTest` 2、`RuntimeLogSettingsUiTest` 3。
- `git status --porcelain` 无 reviewer 不可见的未跟踪交付文件（新增文件均为 intent-to-add）。

## Findings

### t0122_test_f0001 - 已用容量展示断言可被布局默认文本满足，实际占用从未验证

- 严重度：important
- 锚点：AC-0003（设置页准确展示当前运行日志与截图已用空间及配额上限）
- 位置：`src/app/src/test/java/com/aiou/agent/ui/runtime_log_settings_ui_test.kt:117-118`（测试 `settings shows usage and clears all retained logs after confirmation`）
- 问题：`tvRuntimeLogUsage` 布局默认文本即 `0 B / 100 MB`，`await { usage.text.contains("MB") }` 永远立即成立，`assertTrue(usage.text.contains("100 MB"))` 在 `refreshRuntimeLogUsage()` 完全未执行时同样成立。用例 :111 已断言 store 实际占用 `> 0`，但 UI 断言无法区分真实已用容量与硬编码 `0 B`；删除刷新逻辑或统计恒为 0 仍绿。:125 的 `usage.text.contains("0 B") || usage.text.contains("0.0")` 同样宽松（`10.0 KB` 也包含 `0.0`），展示层准确性无证据。
- 建议：断言 `usage.text == "${RuntimeLogStore.formatBytes(logs.usage().usedBytes)} / 100 MB"`（清空后断言精确 `0 B / 100 MB`），并去掉 `|| contains("0.0")` 兜底。

### t0122_test_f0002 - 写盘路径自动淘汰的唯一断言在活跃任务被整目录删空时仍通过

- 严重度：important
- 锚点：AC-0002（超出上限自动淘汰且保护当前活跃任务不被中途删空、单任务按最早步骤裁剪）
- 位置：`src/app/src/test/java/com/aiou/agent/agent/runtime_log_store_test.kt:188-196`（测试 `writes over quota are trimmed automatically and usage stays bounded`）
- 问题：该用例是 `appendStep` 写盘后自动 `enforce` 的唯一证据，但只断言 `store.usage().usedBytes <= 8000`。若 `enforce` 因活跃任务 ID 传错把整个 `auto` 目录删掉，`usedBytes == 0`，断言依然通过；也无法证明最新步骤被保留、只裁最早步骤。与 `:168` 直接调用 `RuntimeLogRetention.enforce` 的保护测试不同，这条覆盖的是 store 写路径本身。
- 建议：追加 `assertTrue(store.usage().usedBytes > 0)`、`assertFalse(File(root, "auto/step_0001.jpg").exists())`、`assertTrue(File(root, "auto/step_0002.jpg").exists())`、`requireNotNull(store.readTask("auto"))` 且 `steps.jsonl` 仍含第 2 步。

### t0122_test_f0003 - 备份用例用恒真断言冒充“仅备份容量配置”

- 严重度：important
- 锚点：AC-0003（口令备份仅备份容量上限配置值而不混入运行日志大文件）
- 位置：`src/app/src/test/java/com/aiou/agent/agent/runtime_log_quota_config_test.kt:50`（测试 `passphrase backup round trips only the quota configuration`）
- 问题：`assertNotNull(AgentConfig.DEFAULT_RUNTIME_LOG_QUOTA_MB)` 对 `Int` 常量恒真，任何实现都通过，不构成任何行为证据。用例名声称 “only the quota configuration”，但没有任何断言证明备份内容不含运行日志/截图（例如先向日志目录写带标记的内容再断言 `AgentBackup.seal` 结果不含该标记）。恒真断言出现在已打勾 AC-0003 的证据链中。
- 建议：删除恒真断言；保留 quota 往返断言，并新增“日志目录含标记内容时，备份字节不含该标记/路径”的断言，或明确缩小测试名与断言范围（AC 条款仍需另有取证）。

### t0122_test_f0004 - 风险停手与异常分支只有 sink 边界证据，持久层无测试

- 严重度：minor
- 锚点：AC-0001（支付/高风险拦截步截图原样落盘；异常详情留存）
- 位置：`src/app/src/test/java/com/aiou/agent/agent/runtime_log_capture_test.kt:162-166`；`src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:217`、`:261`
- 问题：风险停手用例只断言 `RecordingSink` 收到 `risk_pause` 与原始 `jpegBase64`，`appendBlocked` 写截图到磁盘、`failTask` 写异常详情两条生产路径无任何测试；`RecordingSink.fail` 是空实现，runtime 的异常 catch 分支也未被覆盖。密码框步骤的“原样落盘”由 store 用例覆盖，但风险拦截步与异常详情在持久层无等价证据。回归时 `appendBlocked` 漏写 `screenshot` 或 `failTask` 丢 `error` 字段不会被发现。
- 建议：增加 store 级 `appendBlocked` / `failTask` 用例，断言 `step_XXXX.jpg` 字节与 `error`、`error_type`、`blocked_kind` 字段落盘；runtime 侧补一个 decider/actuator 抛异常的用例，断言 `fail` 回执到达且终态为失效状态。

### t0122_test_f0005 - 总字节统计精确性与“仅日志超限按行裁剪”路径未验证

- 严重度：minor
- 锚点：AC-0002（日志与截图字节合并计入总占用，直至总体积不超过上限）
- 位置：`src/app/src/test/java/com/aiou/agent/agent/runtime_log_store_test.kt:139`；`src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:559`
- 问题：测试策略要求“总字节统计准确”，实际只在 :139 断言 `usedBytes > 0`，未断言返回值等于目录内文件长度之和；`trimOldestLogLines`（活跃任务仅剩日志仍超限时按最早行裁剪）无任何测试，现有裁剪断言只覆盖截图文件。
- 建议：断言 `store.usage().usedBytes == root.walkTopDown().filter { it.isFile }.sumOf { it.length() }`；构造只含大 `steps.jsonl` 的活跃任务，验证按最早行裁剪、最新行保留且总量回到上限内。

### t0122_test_f0006 - 1001 MB 拦截提示断言可能被 9 MB 的旧提示蒙混

- 严重度：minor
- 锚点：AC-0002（高于 `1000 MB` 的输入被显式校验拦截提示）
- 位置：`src/app/src/test/java/com/aiou/agent/ui/runtime_log_settings_ui_test.kt:96`
- 问题：保存 `9` 时 status 已写入含 `10..1000` 的提示；随后保存 `1001` 的 `await { status.text.contains("10..1000") }` 对旧文本立即为真。若 `1001` 点击无任何效果，断言仍通过；用例只实际证明了配置未被改成 1001，未独立证明超上限分支触发了提示。
- 建议：每次保存前清空/改写 status（如先置空文本），或断言提示文本随本次输入重新设置（记录并比较文本变化）。

### t0122_test_f0007 - 调低上限后自动淘汰的设置页接线未被测试

- 严重度：minor
- 锚点：AC-0002（用户将上限调低至当前占用以下时自动淘汰）
- 位置：`src/app/src/test/java/com/aiou/agent/ui/runtime_log_settings_ui_test.kt:99-101`（测试 `settings saves quota boundaries and rejects out of range values`）
- 问题：“调低上限触发淘汰”只在直接调用 `RuntimeLogRetention.enforce` 的用例中验证；设置页保存后调用 `enforceQuota()` 的接线没有测试。删除该调用或传错配额时，现有用例仍全绿，AC-0002 该子句在 UI 路径上无证据。
- 建议：预置超过目标上限的留存日志，在设置页保存更小上限，断言旧任务被清理、`usage().usedBytes` 回落且 UI 展示同步更新。

### t0122_test_f0008 - 运行日志生产胶水与 VlmClient 原始响应填充未被覆盖

- 严重度：minor
- 锚点：AC-0001（每步模型请求关键信息与原始响应/解析动作留存）
- 位置：`src/app/src/main/java/com/aiou/agent/agent/runtime_log_store.kt:604`（`RuntimeLogSinkAdapter`）；`src/app/src/main/java/com/aiou/agent/agent/vlm_client.kt:57-60`
- 问题：现有用例由测试直接构造 `Decision(rawResponse = ...)`，`VlmClient` 成功/失败时填充 `rawResponse` 的生产路径无断言；`RuntimeLogSinkAdapter`（模型/baseUrl 采集与 sink 转发）也无测试。若生产链路不填原始响应或 adapter 丢失字段，测试仍全绿，AC-0001 的“原始响应”只在测试桩内部成立。
- 建议：用 fake HTTP 响应断言 `VlmClient` 成功与 `http_*` 失败两条路径的 `Decision.rawResponse` 等于响应体；补一个 runtime + adapter + store 的端到端用例，断言 `steps.jsonl` 含真实原始响应与模型字段。

## 结论

- 前轮 finding 复核：本轮为首轮，不适用。
- 改测方向复核：无。既有测试仅 `src/app/src/test/java/com/aiou/agent/agent/test_vlm_fixture.kt:18` 增加 `runtimeLogQuotaMb` 默认参数（新增配置的测试基础设施），未改任何既有断言，未删除测试，未出现 `.skip` / `.only` / `@Ignore` / 断言注释化。
- 本轮新发现：8 条（3 important / 5 minor）。
- 未进表的提示：
    - `RuntimeLogReader.readScreenshot` 无测试（scope 明示供 `t0125` 复用）。
    - 设置页入口行“运行日志与逐步截图”及 `valueText` 未测（UI 用例直接 `openSheet`，绕过行点击）。
    - `RuntimeLogStore.formatBytes` 的 B/KB 边界、`AgentState` 非法 quota 的 `require` 分支未测。
    - `AgentSettingsActivity.kt` 中 `findViewById<Button>(R.id.btnSheetToggleStandby).setOnClickListener {            val service`、`internal fun openWakeWordsSubpage() {        closeSheet()` 出现压缩格式，属实现/风格问题，交 code reviewer。
- 总体判断：核心留存、配额 FIFO 淘汰、活跃任务保护、ZIP 解包与清空均有真实断言且全量单测通过，但 AC-0003 的“已用容量准确展示”与“备份不含日志”证据不成立（f0001、f0003），AC-0002 写路径淘汰断言偏弱（f0002），打勾不能全部采信。
- 系统性 follow-up：无。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`RuntimeLogStoreTest` 断言密码框步骤的截图原始字节与结构化字段落盘，`RuntimeLogCaptureTest` 断言 `risk_pause` 保留原始帧；仅风险/异常持久层分支存在 minor 缺口（f0004/f0008）。
- AC-0002：TICK-VALID，re_verified。默认 100 MB、9/1001 拦截、10/1000 保存经配置与 UI 用例验证，整任务 FIFO 与活跃任务保护经 `RuntimeLogRetention` 用例验证；写路径裁剪断言偏弱属 minor 级证据不足（f0002/f0005/f0006/f0007），非整体无覆盖。
- AC-0003：TICK-VOID，re_verified。清空与 ZIP 解压断言成立，但“已用空间准确展示”可被默认 `0 B / 100 MB` 文本满足（f0001），备份“仅容量配置”依赖恒真断言且无排除日志的断言（f0003），打勾证据不足。

coverage = 2 / 3

verdict: FAIL

## Round 2 (2026-12-09T08:42:26+08:00)

reviewed_scope: 54222df719356af9

### 复验执行记录

- `./src/gradlew -p src :app:testDebugUnitTest` 全量重跑：73 个测试类、376 用例、0 skipped / 0 failures / 0 errors（BUILD SUCCESSFUL）。
- 4 个运行日志测试类共 16 用例执行：`RuntimeLogStoreTest` 7、`RuntimeLogQuotaConfigTest` 4、`RuntimeLogCaptureTest` 2、`RuntimeLogSettingsUiTest` 3（较 Round 1 新增 1 个 store 用例）。
- `git status --short` 中除两份 review 报告外无 reviewer 不可见的新交付文件；当前 worktree 指纹与 `54222df719356af9` 一致。

### 前轮 finding 复核

- t0122_test_f0001：已消除。`runtime_log_settings_ui_test.kt:118-119` 改为 `assertEquals("${RuntimeLogStore.formatBytes(logs.usage().usedBytes)} / 100 MB", usage.text.toString())`，:126 清空后精确断言 `0 B / 100 MB`。布局默认文本已无法满足该断言，删除刷新逻辑或统计恒为 0 会失败。
- t0122_test_f0002：已消除（核心失效场景）。`runtime_log_store_test.kt:196-199` 新增活跃任务目录 `auto/task.json` 保留、`listTasks()` 仍含任务、`usage()` 与 `totalBytes` 相等；新增 `finishing a task over quota trims steps instead of deleting the task`（:203-215）覆盖收尾路径不整目录删除。原「活跃任务被整目录删空仍通过」的假绿路径已被堵住。最新步骤保留与只裁最早步骤仍由 :180-183 的直接 `enforce` 用例覆盖，写路径未重复断言，属可接受的分层覆盖。
- t0122_test_f0003：**仍存在（修不彻底，换形式弱化）**。`runtime_log_quota_config_test.kt:62` 对 `AgentBackup.seal(state.encode(), passphrase)` 的返回值 `sealed` 做 `assertFalse(sealed.contains("SENSITIVE-LOG-MARKER"))`。`AgentBackup.seal` 返回 AES-GCM 密文的 Base64 字符串（`agent_backup.kt:19-29`），无论传入什么内容，明文标记都不可能出现在 `sealed` 中，该断言对任意实现恒真。且 `RuntimeLogStore(root=临时目录)`（:47-59）与 `state.encode()` 无任何数据通道，标记日志不可能进入备份输入。`opened.records.isEmpty()`（:65）也不覆盖运行日志文件；生产备份入口是 `LocalAgentStore.exportBackup`（`local_agent_store.kt:47-50`），用例未经过它。恒真断言仍位于已打勾 AC-0003 的证据链，按危险模式最低 important。
- t0122_test_f0004~f0008：同意转 `t0134` 处置。`docs/tasks/t0134_runtime_log_terminal_retry_and_zip_refinements/task.md` 条目 6 已逐项登记：风险/异常分支持久层（f0004）、总字节精确性与仅日志裁剪（f0005）、1001 越界提示（f0006）、调低上限 UI 接线（f0007）、adapter/VlmClient 原始响应填充（f0008）。均为 minor，非阻断，延后成立。

### 本轮新发现

无新 finding ID。上列 f0003 沿用原 ID 继续阻断，本轮阻断 finding 数为 1。

## 结论

- 前轮 finding 复核：f0001、f0002 已真修并补强；f0003 修不彻底，恒真断言从「常量非空」换成「密文不含明文」，仍无行为证据；f0004~f0008 已按 minor 转入 `t0134`。
- 改测方向复核：无。本轮只有新增断言与新用例，未改动既有预期以迁就实现，未删除测试，未出现 `.skip` / `.only` / `@Ignore` / 注释化断言。
- 本轮新发现：0 条。
- 未进表的提示：
    - `runtime_log_store_test.kt:199` 的 `assertEquals(RuntimeLogRetention.totalBytes(root), store.usage().usedBytes)` 两侧指向同一函数，不能独立证明字节统计准确；该缺口已在 `t0134` 条目 6 跟踪。
    - `runtime_log_settings_ui_test.kt:117` 的 `await { usage.text.contains("MB") }` 仍可被布局默认文本满足；当前由 :119 精确断言兜底，不会假绿，但异步刷新未完成时可能偶发失败，建议 await 精确值。
    - `RuntimeLogReader.readScreenshot` 与设置页入口行仍未直接覆盖（范围外提示）。
- 总体判断：f0001、f0002 已真修，AC-0001/0002 证据成立；AC-0003 的「备份仅容量配置、不混入运行日志」仍依赖恒真断言，打勾无效，故 FAIL。
- 系统性 follow-up：`t0134`（已登记 f0004~f0008 及代码侧 minor）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`RuntimeLogStoreTest` 断言密码框步骤截图原始字节与结构化字段落盘，`RuntimeLogCaptureTest` 保留风险停手原始帧；风险/异常持久层细节缺口转入 `t0134`。
- AC-0002：TICK-VALID，re_verified。默认 100 MB、9/1001 校验、10/1000 保存、整任务 FIFO、活跃任务保护与写/收尾路径不整目录删除均有真实断言支撑。
- AC-0003：TICK-VOID，re_verified。容量展示与清空断言已精确化，但「口令备份仅容量配置、不混入运行日志」用加密后字符串不含明文标记的恒真断言冒充证据，且未经过生产 `exportBackup` 路径。

coverage = 2 / 3

verdict: FAIL

## Round 3 (2026-12-09T08:54:10+08:00)

reviewed_scope: 6d3de9f15468fe3e

### 复验执行记录

- `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./src/gradlew -p src :app:testDebugUnitTest --tests '*RuntimeLog*'`：BUILD SUCCESSFUL，4 个测试类 16 用例，0 skipped / 0 failures / 0 errors（`RuntimeLogStoreTest` 7、`RuntimeLogQuotaConfigTest` 4、`RuntimeLogCaptureTest` 2、`RuntimeLogSettingsUiTest` 3）。
- 相对 Round 2 指纹（`54222df719356af9`）的唯一交付变化是 `runtime_log_quota_config_test.kt`（mtime 08:43:55）；其余测试文件 mtime 均早于 Round 2 报告（08:42:26），本轮未再改动。
- `git status --short`：仅 task 文档、实现/测试文件与两份 review 报告，无 reviewer 不可见的未跟踪交付文件。

### 前轮 finding 复核

- t0122_test_f0003：**仍存在（第二次换形式弱化）**。`runtime_log_quota_config_test.kt:66` 已改走生产 `LocalAgentStore.exportBackup(passphrase)`，但标记数据仍写入 `Files.createTempDirectory("runtime-log-backup")` 的独立 `RuntimeLogStore`（:51-53），与 `LocalAgentStore` / `AgentState` 之间无任何数据通道。生产日志根是 `filesDir/runtime_logs`（`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:367-368`），`exportBackup` 只做 `AgentBackup.seal(state.encode(), passphrase)`（`src/app/src/main/java/com/aiou/agent/agent/local_agent_store.kt:47-49`），不触碰任何日志目录。因此 `:71` 的 `assertFalse(opened.encode().contains("SENSITIVE-LOG-MARKER"))` 对任意实现恒真：即使后续实现改为把生产日志目录打进备份，用例内该目录仍为空，断言照样通过。恒真证据仍挂在已打勾 AC-0003 上，按危险模式维持 important。
- t0122_test_f0001 / t0122_test_f0002：本轮未再改动，沿用 Round 2 结论（已消除）。
- t0122_test_f0004~f0008：维持转 `t0134`。`docs/tasks/t0134_runtime_log_terminal_retry_and_zip_refinements/task.md:12` 条目 6 逐项覆盖风险/异常分支持久层、总字节精确性、仅日志裁剪、1001 提示、调低上限 UI 接线、adapter/VlmClient 原始响应填充；`progress.md` 处置表均记「遗留」指向 `t0134`。均为 minor，非阻断，延后成立。

### 本轮新发现

无新 finding ID。f0003 沿用原 ID 继续阻断，本轮阻断 finding 数为 1。

## 结论

- 前轮 finding 复核：如上一节，f0003 未真修；f0001/f0002 已消除；f0004~f0008 已按 minor 转入 `t0134`。
- 改测方向复核：无。本轮唯一改测是把备份用例从「密文不含明文」换成「走 `exportBackup` 再断言解码状态不含标记」，方向正确但替代的仍是恒真断言（数据源未接入生产路径）；未把既有预期改成当前实现输出，未删除测试，`runtime_log_*.kt` 与 `runtime_log_settings_ui_test.kt` 无 `.skip` / `.only` / `@Ignore` / `eslint-disable` / 注释化断言。
- 本轮新发现：0 条。
- 未进表的提示：
    - 最小真修方向：用 `StandaloneAgentHost.runtimeLogStore(app(), store)` 把带标记任务写进生产根 `filesDir/runtime_logs`，再 `exportBackup`，断言解码状态与备份内容都不含标记，并断言写入日志前后备份长度不变。
    - `assertTrue(opened.records.isEmpty())` 与配额往返只证明 `AgentState` 本身不含日志，属结构性事实，不能替代排除性断言。
    - Round 2 提示（`runtime_log_store_test.kt:199` 两侧同函数、`RuntimeLogReader.readScreenshot` 未覆盖）不变，均在 `t0134` 跟踪。
- 总体判断：本轮仅一处改测，f0003 依旧以恒真断言冒充 AC-0003 证据，打勾无效，故 FAIL。
- 系统性 follow-up：`t0134`（已登记 f0004~f0008 与代码侧 minor）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`RuntimeLogStoreTest` 断言密码框步骤截图原始字节与结构化字段（raw_response/parsed_actions/model/base_url）落盘，`RuntimeLogCaptureTest` 风险停手保留原始帧与受保护快照；持久层细节缺口转入 `t0134`。
- AC-0002：TICK-VALID，re_verified。默认 100 MB、9/1001 显式拦截、10/1000 保存、整任务 FIFO、活跃任务目录保留与收尾不整目录删除均有真实断言，本轮重跑全绿。
- AC-0003：TICK-VOID，re_verified。容量展示与清空、ZIP 解包断言成立，但「口令备份仅容量配置、不混入运行日志」的标记日志写在临时目录，与 `exportBackup` 输入无数据通道，`:71` 断言恒真，打勾无有效证据。

coverage = 2 / 3

verdict: FAIL

## Round 4 (2026-12-09T09:09:42+08:00)

reviewed_scope: 6589b7c10348b564

### 复验执行记录

- 当前 worktree 指纹重算为 `6589b7c10348b564`，与 `task.py review-status` 判定的 Round 3 指纹 `6d3de9f15468fe3e` 不同；相对 Round 3 的唯一交付变化是 `src/app/src/test/java/com/aiou/agent/agent/runtime_log_quota_config_test.kt`（mtime 08:55:33，Round 3 报告写于 08:54:30）。实现文件 `runtime_log_store.kt`（08:33:27）与其余测试文件均未再改动。
- `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./src/gradlew -p src :app:testDebugUnitTest --tests '*RuntimeLog*'`：BUILD SUCCESSFUL，4 个类 16 用例实际执行（结果时间 09:07:49），0 skipped / 0 failures / 0 errors（`RuntimeLogStoreTest` 7、`RuntimeLogQuotaConfigTest` 4、`RuntimeLogCaptureTest` 2、`RuntimeLogSettingsUiTest` 3）。
- `./src/gradlew -p src :app:testDebugUnitTest` 全量门禁命中构建缓存（`FROM-CACHE`，输入与已执行全量一致），缓存结果 73 个测试类、376 用例、0 skipped / 0 failures / 0 errors；本轮改动类的 16 用例由上面的显式过滤运行真实执行。
- `git status --short`：除两份 review 报告外无未跟踪交付文件；新增源码/测试均为 intent-to-add，reviewer 视野完整。

### 前轮 finding 复核

- t0122_test_f0003：**已消除**。`runtime_log_quota_config_test.kt:50-54` 改为用 `StandaloneAgentHost.runtimeLogStore(app, store)`（生产根 `filesDir/runtime_logs`，`standalone_agent_host.kt:367-368`）写入 `goal="SENSITIVE-LOG-MARKER"` 的任务；`:55-64` 追加步骤后 `:65 awaitIdle()` 经单线程队列（`runtime_log_store.kt:511-514`）保证落盘完成；`:74` 先断言该任务确实存在于磁盘清单，再 `:68` 走生产 `LocalAgentStore.exportBackup`、`:70-73` 解密并断言配额 320 往返且解码状态不含标记。标记数据源与备份入口现已共享 `filesDir`，`assertFalse(opened.encode().contains(...))` 不再是常量恒真：若备份把日志内容并入 `AgentState` 载荷即会失败，若改成不可解容器也会在 `verifyBackup`/`decode` 阶段失败。前一批评的「标记写在无数据通道的临时目录」已修复。
- t0122_test_f0001：仍已消除。`runtime_log_settings_ui_test.kt:118-119` 精确断言 `formatBytes(usage().usedBytes) / 100 MB`，`:126` 清空后精确 `0 B / 100 MB`，布局默认文本无法满足。
- t0122_test_f0002：仍已消除。`runtime_log_store_test.kt:196-199` 断言写路径超额后活跃任务 `task.json` 仍存在、`listTasks()` 仍含任务；`:203-215` 收尾路径同样保留任务目录。
- t0122_test_f0004~f0008：维持转 `t0134`。`docs/tasks/t0134_runtime_log_terminal_retry_and_zip_refinements/task.md:12` 条目 6 逐项登记风险/异常分支持久层、总字节精确性与仅日志裁剪、1001 提示、调低上限 UI 接线、adapter/VlmClient 原始响应填充；均为 minor，非阻断。

### 本轮新发现

无新 finding ID。前轮阻断项 f0003 已真修，本轮阻断 finding 数为 0。

## 结论

- 前轮 finding 复核：f0003 已消除（生产日志根 + `awaitIdle` + 生产 `exportBackup` 解码断言，标记存在性有独立断言）；f0001、f0002 保持已消除；f0004~f0008 继续由 `t0134` 跟踪。
- 改测方向复核：无「迁就实现」的改测。本轮唯一测试改动是把备份用例的标记数据从独立临时目录迁到生产日志根并补 `awaitIdle`，属于把断言对准真实生产路径，而非改预期迎合实现；未删除测试或断言，`runtime_log_*.kt` 与 `runtime_log_settings_ui_test.kt` 无 `.skip` / `.only` / `@Ignore` / `eslint-disable` / 注释化断言 / 恒真断言。
- 本轮新发现：0 条。
- 未进表的提示：
    - 备份排除性断言检查的是 `opened.encode()`（解码后重新序列化），不是解密后的原始载荷字节；若将来把日志作为备份 JSON 的未知顶层键塞入，`AgentState.decode` 会忽略、`encode()` 会丢弃，断言无法发现。可选的更强证据：断言 `AgentBackup.open(backup, passphrase)` 原始文本不含标记，且写入日志前后备份长度不变。当前实现为「单载荷 = `state.encode()`」，现有断言已能覆盖该结构下的混入路径，故不阻断。
    - `runtime_log_store_test.kt:199` 两侧都调用 `RuntimeLogRetention.totalBytes`，不能独立证明字节统计准确；`RuntimeLogReader.readScreenshot` 与设置页入口行仍未直接覆盖，均继续由 `t0134` 条目 6 跟踪。
    - 设置页「调低上限触发裁剪」的 UI 接线仍无测试（`runtime_log_settings_ui_test.kt:73-102` 只验证保存与拒绝），属 `t0134` 已登记的 f0007。
- 总体判断：三条 AC 的实现与测试证据链均在当前 worktree 上成立，前轮唯一阻断项已真修，全量门禁 376 用例无失败，可 PASS。
- 系统性 follow-up：`t0134`（已登记 f0004~f0008 与代码侧 minor）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`runtime_log_store_test.kt:60-140` 断言密码框步骤的 `password_field`、含 `***` 的结构元素、原始 JPEG 字节（`:126`）与结构化字段落盘；`runtime_log_capture_test.kt:131-167` 断言风险停手保留原始帧与受保护快照；风险/异常持久层细节缺口由 `t0134` 跟踪，不影响整体证据。
- AC-0002：TICK-VALID，re_verified。`runtime_log_quota_config_test.kt:16-34` 覆盖默认 100 MB、10/1000 边界与 9/1001 显式拦截，`runtime_log_settings_ui_test.kt:73-102` 覆盖设置页保存与拒绝，`runtime_log_store_test.kt:143-215` 覆盖最旧任务整目录 FIFO、活跃任务保护及写/收尾路径不整目录删除。
- AC-0003：TICK-VALID，re_verified。`runtime_log_settings_ui_test.kt:106-129` 精确断言已用容量文本与清空归零，`:132-164` 与 `runtime_log_store_test.kt:220-243` 验证 ZIP 条目及截图字节；`runtime_log_quota_config_test.kt:44-79` 在生产日志根写入带标记任务、`awaitIdle` 后走生产 `exportBackup`，断言配额往返与备份解码状态不含日志标记。

coverage = 3 / 3

verdict: PASS
