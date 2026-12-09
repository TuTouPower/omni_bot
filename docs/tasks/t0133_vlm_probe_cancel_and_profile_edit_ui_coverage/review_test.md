# Task review t0133（reviewer_focus: 测试）

- task：`t0133_vlm_probe_cancel_and_profile_edit_ui_coverage`
- spec：`docs/tasks/t0133_vlm_probe_cancel_and_profile_edit_ui_coverage/task.md`
- diff_anchor：`cbd4164ea81d5974fe8e63d5b345d5f73676aa34`
- target：`git diff cbd4164ea81d5974fe8e63d5b345d5f73676aa34`
- round：1
- reviewed_at：2026-12-09T21:32:12+08:00

reviewed_scope: d6bc0077fc99f91f

## Findings

### t0133_test_f0001 - Activity 销毁/关闭编辑器到 Call.cancel 的接线无端到端测试，FakeTester 屏蔽注册回调

- 严重度：minor
- 锚点：AC-0001（取消传播的 Activity 接线层）
- 位置：`src/app/src/test/java/com/aiou/agent/ui/MultiVlmSettingsUiTest.kt:50-56`、`src/app/src/test/java/com/aiou/agent/agent/VlmProbeTest.kt:349`
- 问题：`FakeTester` 只覆盖单参 `probe(profile)`，带注册回调的重载走接口默认实现静默丢弃 `registerCall`，故 UI 测试永远走不到 `AgentSettingsActivity` 记录在途 Call 并在 Job 完成/关闭编辑器时 `cancel()` 的接线（`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1342,1356,1310-1311`）；`VlmProbeTest` 的取消用例由测试直接 `call!!.cancel()`，绕过 Activity。若接线回归（如回调未传入、完成回调未注册），两组测试仍全绿。两层各自真实（探测层真机环回服务器取消收敛已验、迟到结果不回写已验），缺口仅在接缝。
- 建议：补一例 UI 测试，让 FakeTester 在阻塞门内登记一个可观测的 fake Call，销毁 Activity 或关闭编辑器后断言该 Call 被取消且状态文案未被回写。

### t0133_test_f0002 - 编辑保存用例只断言持久配置，未断言列表渲染的新值

- 严重度：minor
- 锚点：AC-0002（「保存列表与持久配置为新值」中的列表一侧）
- 位置：`src/app/src/test/java/com/aiou/agent/ui/MultiVlmSettingsUiTest.kt:210-215`
- 问题：用例断言字段回填（201-208 行精确相等）与同 id 持久更新（212-215 行回读存储），但没有断言 `llVlmProfileList` 渲染出新模型名。列表渲染由基线用例 `profiles can be added switched...`（168 行标签存在性）间接覆盖，`persistVlmProfile` 先更新 `currentConfig` 再渲染经代码核对成立，故不阻断；仅本条 AC 的列表一侧在本用例内无直接证据。
- 建议：在 215 行后补一条列表文本断言（如列表包含「待编辑」且不再含旧模型标识），闭合 AC 字面要求。

### t0133_test_f0003 - AC-0006 证据链缺时间戳与探测通过的屏上反馈，链接靠模型名唯一性

- 严重度：minor
- 锚点：AC-0006（[deploy] 替代验证）
- 位置：`docs/tasks/t0133_vlm_probe_cancel_and_profile_edit_ui_coverage/device_evidence/probe_server.txt:1`
- 问题：证据链主体成立（`ui_vlm_editor_filled2.xml` 编辑器已填 DeployProbe 且为 2 模型 → `probe_server.txt` 一行回放回复 → `after_save.png` 列表出现 DeployProbe、`ui_editor_existing.xml` 回填完整且为 3 模型 → `ui_after_delete.xml` 恢复 2 模型；因保存必过探测门禁 `AgentSettingsActivity.kt:1349`，列表出现即证明探测通过）。但 `probe_server.txt` 无时间戳/路径/期望挑战值，截图未捕获探测通过或保存成功反馈文本（编辑器已关、状态文本在遮罩层下不可见），输入法还原仅见实施侧自述、无证据文件。当前靠 `probe-model` 唯一名把日志与截图串联，强度足够但裕量小。
- 建议：后续 deploy 留证给回放日志加时间戳，并在保存后先截一张含成功反馈文本的屏再关编辑器。

### t0133_test_f0004 - 竞态用例迟到断言靠单次主线程 idle 同步，存在极小假绿窗口

- 严重度：minor
- 锚点：AC-0003/AC-0005（时序断言确定性）
- 位置：`src/app/src/test/java/com/aiou/agent/ui/MultiVlmSettingsUiTest.kt:265-268`
- 问题：`idleUntil { completedCount == 1 }` 后只做一次 `shadowOf(Looper.getMainLooper()).idle()` 即断言按钮未恢复；`completedCount` 在探测线程内于结果返回前递增，主线程续作若尚未投递到主 Looper 时单次 idle 可能空转，断言会在旧代码下假绿。本轮复跑两轮（含组合跑）均通过且用例耗时 3.7s 显示轮询给了充足同步裕量，属硬化项非现行失败。
- 建议：把该步改为轮询等待主线程静默（如等待状态文本保持「正在测试」且两次采样一致）或给续作加完成闩锁再断言。

## 结论

- 改测方向复核：无。测试 diff 为纯新增（VlmProbeTest 新增一例、MultiVlmSettingsUiTest 新增四例与 FakeTester 门控扩展）；FakeTester 扩展在门控/队列为空时回落原 `outcome`，既有七例断言零删改、零反转、零弱化，无「迁就实现」改测。
- 危险模式扫描：逐项扫毕，新增测试行无 `.skip`/`.only`/`@Ignore`、无注释断言、无恒真断言、无静默错误抑制、无阈值掩盖（取消用例 5s 服务端延迟对 \<2s 收敛断言是设计裕量，另有线程存活断言）、无条件跳过弱化；断言均为行为级（精确相等、状态枚举、复合文案包含），FakeTester 只在系统边界（探测器注入）替身，未 mock 被测 Activity 自身逻辑。
- 本轮新发现：4 条（均为 minor）
- 未进表的提示：邀请性硬化——`FakeTester` 的 `gates/outcomes` 为非线程安全 `ArrayDeque`，本用例靠 `enteredCount` 门控使两轮访问实际串行；后续若增加真并发轮次需先换并发容器。组合定向跑曾出现一次测试 XML 写入失败（用例结果未落盘、单类复跑即过），属构建产物瞬态问题，与被测代码无关，已在复跑中确认两类全绿。
- 总体判断：六条 AC 均有真实可信的测试或部署证据托底，新增用例对旧缺陷（迟到恢复按钮、保存反馈死写、无在途取消）均可红；仅存接缝与证据裕量类 minor 缺口，不阻断。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。独立复跑 VlmProbeTest 10/10 通过，取消用例 `src/app/src/test/java/com/aiou/agent/agent/VlmProbeTest.kt:330-355` 以 5s 延迟回环服务器验证注册 Call 取消后立即收敛为 CANCELLED；Activity 侧接线经代码核对（`AgentSettingsActivity.kt:1340-1357,1310-1311`），迟到不回写由 AC-0003 用例覆盖，接缝缺口记 f0001。
- AC-0002：TICK-VALID，re_verified。独立复跑 MultiVlmSettingsUiTest 7/7 通过，`MultiVlmSettingsUiTest.kt:186-217` 精确断言四字段与模板回填、同 id 持久新值；列表渲染一侧间接覆盖记 f0002。
- AC-0003：TICK-VALID，re_verified。`MultiVlmSettingsUiTest.kt:238-277` 双门控时序断言旧结果不解除防重入、不覆盖状态且当前轮恢复按钮，复跑通过；旧实现迟到即恢复按钮会使 268 行断言变红。
- AC-0004：TICK-VALID，re_verified。`MultiVlmSettingsUiTest.kt:220-235` 断言编辑器关闭后 tvConfigStatus 同时含「已保存模型」与探测结论且编辑器 GONE，复跑通过；旧死写实现缺探测结论在该文本中会变红。
- AC-0005：TICK-VALID，re_verified。generation 丢弃由竞态用例 268-275 行断言（迟到文本不出现、终态为第二轮结果），零模型文案由 `MultiVlmSettingsUiTest.kt:280-295` 递归收集列表文本断言引导文案，复跑通过。
- AC-0006：TICK-VALID，trust_prior。依赖入仓真机证据链：`device_evidence/ui_vlm_editor_filled2.xml`（纯 UI 已填字段、2 模型）→ `device_evidence/probe_server.txt`（probe-model 回复左白右红）→ `device_evidence/after_save.png` 与 `ui_editor_existing.xml`（DeployProbe 入列且回填完整）→ `ui_after_delete.xml`（恢复 2 模型）；关键字段掩码未见明文密钥。证据裕量记 f0003。

coverage = 5 / 6

verdict: PASS

## Round 2 (2026-12-09T21:38:29+08:00)

reviewed_scope: 740fdc80bd28f395

### t0133_test_f0005 - AC-0006 证据 README 时间序号与删除回执表述不准

- 严重度：minor
- 锚点：AC-0006（[deploy] 替代验证的证据可信度）
- 位置：`docs/tasks/t0133_vlm_probe_cancel_and_profile_edit_ui_coverage/device_evidence/README.md:6`、`docs/tasks/t0133_vlm_probe_cancel_and_profile_edit_ui_coverage/device_evidence/README.md:11`
- 问题：证据链主体（编辑器已填 DeployProbe 且为 2 模型 → 回放日志 `model=probe-model ... reply=左白，右红` → 保存列表出现 DeployProbe → 重开回填完整 → 删除后恢复 2 模型）仍可独立核验，且 README 时间戳与各文件落盘时刻逐一相符；但两处表述不准：一是第 2 步 `probe_server.txt` 标注 21:29:53，晚于第 3 步保存截图 21:29:20 与第 5 步删除 21:29:48/49，按「操作序列」序号读会误判探测发生在保存之后，与保存必过探测门禁（`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1361-1362`，仅 `outcome.passed && saveOnPass` 才落盘）的因果相悖——该时刻实为日志事后导出落盘，README 未点明；二是第 11 行称删除回执以 `ui_after_delete.xml` 中「已删除模型」类回执为准，实查该 XML 文本并无此回执，仅有「2 个模型 · 当前 DeepSeek-Flash」计数行与原有两模型条目（生产侧回执文案在 `AgentSettingsActivity.kt:1411`，但未留存于所引文件）。
- 建议：README 补一句 `probe_server.txt` 为全程后导出落盘、实际请求在 21:29:07 与 21:29:20 之间；第 11 行改为以列表计数行（2 个模型 / 当前 DeepSeek-Flash）为准，删去「已删除模型」回执表述或补含该回执的截图。

## 结论

- 前轮 finding 复核：`t0133_test_f0001` 已消除——`FakeTester` 新增带注册回调的重载（`src/app/src/test/java/com/aiou/agent/ui/MultiVlmSettingsUiTest.kt:61-80`）以真实 OkHttp `Call` 经 `registerCall` 登记，新增销毁用例（`:332-346`）全程由测试侧从不调用 `call.cancel()`，断言的取消只能来自生产接线（逐轮 `probeCall` 持有 + await 取消点联动 `AgentSettingsActivity.kt:1341-1353`、关闭编辑器取消 Job 与 Call `:1311-1312`），旧轮不误取消新 Call 另由 `:349-387` 守卫；独立复跑两类共 19 例全绿，销毁用例耗时 0.621s。`t0133_test_f0002` 已消除——编辑保存用例补列表渲染断言（`:240-246` 递归收集 `llVlmProfileList` 文本并断言含新值 `model-2`），与同 id 持久新值断言（`:236-239`）闭合 AC 字面要求。`t0133_test_f0003` 修不彻底（主体已补、残留转 f0005）——新增 `device_evidence/README.md` 串联五步并给出各文件落盘时间戳（逐一核对相符）、明示未单独捕获保存反馈截图并以离线 UI 用例精确断言替代；残留为 f0005 的序号—时刻非单调与删除回执引用不准。`t0133_test_f0004` 已消除——竞态用例迟到断言改为 20 次「idle + 短睡 + 逐次断言」轮询（`:298-302`），单次 idle 假绿窗口消除，复跑通过（该例 4.7s）。
- 改测方向复核：无。本轮改动为纯加强——新增两例取消接线用例、列表断言新增一行、竞态等待由单次 idle 改为逐次断言的轮询；整体 test diff 无删断言、无反转、无弱化（`captureCalls=false` 时新重载回落原单参 `probe(profile)`，既有用例语义不变），无「迁就实现」改测。危险模式扫描：新增测试行无 `.skip`/`.only`/`@Ignore`、无注释断言、无恒真断言、无静默错误抑制、无条件跳过弱化；`idleUntil` 超时以 `assertTrue` 收尾（`:101-108`），无阈值掩盖；替身仍只在探测器注入边界，Activity 接线本身为被测生产逻辑。
- 本轮新发现：1 条（minor，f0005）
- 未进表的提示：Round 1 的邀请性硬化仍适用——`FakeTester` 的 `gates`/`outcomes`/`tested` 仍为非线程安全的 `ArrayDeque`/`ArrayList`（`:44-46,54`），现用例靠 `enteredCount`/`registeredCalls` 门控使两轮访问实际串行；后续若增加真并发轮次需先换并发容器。新竞态取消用例（`:373-379`）的迟到窗口等待为 10 次空转后断言，与同文件竞态用例（`:298-302`）的逐次断言可再对齐，属一致性可选硬化。
- 总体判断：Round 1 四条 minor 中三条已真修、一条主体已补仅余 f0005 文档措辞 minor；六条 AC 打勾均有真实可信的测试或部署证据托底，独立复跑 `VlmProbeTest` 10/10 与 `MultiVlmSettingsUiTest` 9/9 全绿，仅存 minor 不阻断。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。独立复跑 `VlmProbeTest` 10/10 通过，取消用例（`src/app/src/test/java/com/aiou/agent/agent/VlmProbeTest.kt:330-355`）以 5s 延迟回环服务器验证注册 Call 取消后立即收敛为 CANCELLED；Activity 销毁接线由新增 UI 用例 `MultiVlmSettingsUiTest.kt:332-346` 端到端断言（测试从不自行 cancel），迟到不回写由 AC-0003 用例覆盖。
- AC-0002：TICK-VALID，re_verified。复跑 `MultiVlmSettingsUiTest` 9/9 通过；编辑用例（`:210-248`）精确断言四字段与模板回填（`:225-232`）、同 id 持久新值（`:236-239`）与列表渲染新模型名（`:245-246`）。
- AC-0003：TICK-VALID，re_verified。竞态用例（`:269-311`）以双门控时序断言旧结果不解除防重入、不覆盖状态且当前轮恢复按钮（迟到窗口为 20 次逐次断言轮询）；旧轮完成不误取消新 Call 由 `:349-387` 断言，复跑通过。
- AC-0004：TICK-VALID，re_verified。用例（`:251-266`）断言编辑器关闭后 `tvConfigStatus` 同时含「已保存模型」与探测结论且编辑器 GONE，复跑通过。
- AC-0005：TICK-VALID，re_verified。generation 丢弃由竞态用例断言（迟到文本不出现、终态为第二轮结果，`:303-309`），零模型折叠文案由零模型用例（`:314-329`）递归收集列表文本断言「尚未添加视觉大模型」，复跑通过。
- AC-0006：TICK-VALID，trust_prior。依赖入仓真机证据链：编辑器已填（DeployProbe/probe-model、2 模型）→ `device_evidence/probe_server.txt` 回复左白右红 → 保存后列表含 DeployProbe 且重开回填完整（3 模型）→ 删除后恢复 2 模型、当前 DeepSeek-Flash；`device_evidence/README.md` 给出各文件落盘时间戳并串联五步，关键字段掩码未见明文密钥；README 序号—时刻与删除回执表述残留记 f0005。

coverage = 5 / 6

verdict: PASS

## Round 3 (2026-12-09T21:43:05+08:00)

reviewed_scope: b2133e38fd6f09c5

### 前轮 finding 复核

- `t0133_test_f0005`：已消除。逐项以当前交付内容核验（`device_evidence/README.md:3-11`）：一是序号—时刻非单调已纠正——头部明示「按实际操作因果排列」，`probe_server.txt` 移至第 5 步并标注「事后导出件……时间戳为日志文件导出时刻，不代表请求发生时刻」（`:9`），第 2 步保存（21:29:20）已写明服务器应答实时参与判定、日志事后导出（`:6`）；二是删除回执表述已纠正——`:8` 改为「该 XML 仅含计数行回执，不含『已删除模型』文本」，实查 `ui_after_delete.xml` 确无「已删除模型」文本、仅含「2 个模型 · 当前 DeepSeek-Flash」计数行（grep 复核），`:11` 同步改为「删除回执以列表计数变化为准」。各文件落盘时刻与 README 所列逐一相符（`ui_vlm_editor_filled2.xml` 21:29:07、`after_save.png` 21:29:20、`ui_editor_existing.xml` 21:29:38、`ui_after_delete.xml` 21:29:48、`after_delete.png` 21:29:49、`probe_server.txt` 21:29:53），`probe_server.txt` 内容与引用一致（`model=probe-model session_present=True reply=左白，右红`），证据链无明文密钥。Round 1 的 f0001–f0004 维持 Round 2 的已消除结论，本轮复跑两类测试仍全绿（见下）。

## 结论

- 前轮 finding 复核：`t0133_test_f0005` 已消除（证据见上节）；f0001–f0004 维持已消除，无回退。
- 改测方向复核：无。相对 anchor 的测试 diff 中无断言删除（grep 复核无命中），唯一删行为 `FakeTester` 的 `return outcome` 改为带注册回调重载分发；本轮新增改动仅 README 措辞纠正与 `after_delete.png` 入仓，无「迁就实现」改测。危险模式扫描：新增测试行无 `.skip`/`.only`/`@Ignore`、无注释断言、无恒真断言、无静默错误抑制、无条件跳过弱化、无阈值掩盖（取消用例 5s 延迟对 \<2s 收敛与线程存活断言、`idleUntil` 以 `assertTrue` 收尾）。
- 本轮新发现：0 条。
- 未进表的提示：README `:6`「其日志在事后导出时落盘为下条」中「下条」指第 5 步导出件而非紧邻条目，措辞略绕，但第 5 步已自标「事后导出件」不致误读，属可选润色；Round 2 提示的 `FakeTester` 非线程安全容器与竞态用例等待一致性（`:373-379`）仍为可选硬化，不阻断。
- 复跑证据：独立复跑 `VlmProbeTest` 10/10、`MultiVlmSettingsUiTest` 9/9 全绿（`JAVA_HOME=/opt/homebrew/opt/openjdk@17`；首轮组合跑出现 XML 写入瞬态失败、拆开复跑即 BUILD SUCCESSFUL，与被测代码无关）。
- 总体判断：Round 2 唯一遗留 minor（f0005）已真修，无新增 finding，六条 AC 打勾均有真实可信证据托底。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。复跑 `VlmProbeTest` 10/10 通过，取消用例（`src/app/src/test/java/com/aiou/agent/agent/VlmProbeTest.kt:330-355`）以 5s 延迟回环服务器验证注册 Call 取消后立即收敛为 CANCELLED（线程存活与 \<2s 收敛断言）；Activity 销毁接线由 `MultiVlmSettingsUiTest.kt:332-346` 端到端断言（测试从不自行 cancel），旧轮不误取消新 Call 由 `:349-387` 守卫，复跑通过。
- AC-0002：TICK-VALID，re_verified。复跑 `MultiVlmSettingsUiTest` 9/9 通过；编辑用例（`:210-248`）精确断言四字段与模板回填、同 id 持久新值与列表渲染新模型名。
- AC-0003：TICK-VALID，re_verified。竞态用例（`:269-311`）以双门控时序与 20 次逐次断言轮询断言旧结果不解除防重入、不覆盖状态且当前轮恢复按钮，复跑通过。
- AC-0004：TICK-VALID，re_verified。用例（`:251-266`）断言编辑器关闭后 `tvConfigStatus` 同时含「已保存模型」与探测结论且编辑器 GONE，复跑通过。
- AC-0005：TICK-VALID，re_verified。generation 丢弃由竞态用例断言（迟到文本不出现、终态为第二轮结果），零模型折叠文案由零模型用例（`:314-329`）递归收集列表文本断言「尚未添加视觉大模型」，复跑通过。
- AC-0006：TICK-VALID，trust_prior。依赖入仓真机证据链并已逐项复核：`device_evidence/README.md:5-9` 五步因果链与各文件落盘时刻相符，`probe_server.txt` 已明示为事后导出件，删除回执已改以列表计数行（2 个模型 · 当前 DeepSeek-Flash）为准且经 grep 实测无「已删除模型」文本；关键字段掩码未见明文密钥。

coverage = 5 / 6

verdict: PASS
