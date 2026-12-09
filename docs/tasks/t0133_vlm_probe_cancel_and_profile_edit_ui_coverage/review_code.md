# Task review t0133（reviewer_focus: 代码）

- task：`t0133_vlm_probe_cancel_and_profile_edit_ui_coverage`
- spec：`docs/tasks/t0133_vlm_probe_cancel_and_profile_edit_ui_coverage/task.md`
- diff_anchor：`cbd4164ea81d5974fe8e63d5b345d5f73676aa34`
- target：`git diff cbd4164ea81d5974fe8e63d5b345d5f73676aa34`
- round：1
- reviewed_at：2026-12-09T21:31:59+08:00

reviewed_scope: d6bc0077fc99f91f

## Findings

### t0133_code_f0001 - 旧探测完成处理会误取消新一轮在途探测的 Call

- 严重度：important
- 锚点：AC-0003（兼 AC-0001 取消机制）
- 位置：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1356`（共享引用 `:137`、注册点 `:1342`、`openVlmEditor` 不取消旧探测 `:1290-1302`）
- 问题：探测1在途时重开编辑器并启动探测2，探测2的 Call 经注册回调写入同一个 `activeProbeCall`。探测1迟到返回后其 Job 完成处理执行 `activeProbeCall.get()?.cancel()`，读到的是当前值（探测2的 Call）并将其取消；探测2随即返回 `CANCELLED`，状态文本与按钮恢复由该误取消结果触发，而非当前 generation 的探测结论，违反 AC-0003「按钮状态仅由当前 generation 恢复」。竞态用例中的 FakeTester 未实现带注册回调的探测重载，Robolectric 路径走不到该真实接线，用例通过不能证明真实探测路径。
- 建议：每轮探测使用独立的 Call 持有者，`invokeOnCompletion` 只取消本轮 Call，并以 CAS 清理共享引用（仅当仍指向本轮时）；`closeVlmEditor` 取消当前持有者。另在注册回调中发现本轮已取消时立即取消刚注册的 Call，覆盖注册前取消窗口。

### t0133_code_f0002 - 两处 catch 重复实现取消映射

- 严重度：minor
- 锚点：代码质量（DRY），无行为缺陷
- 位置：`src/app/src/main/java/com/aiou/agent/agent/vlm_probe.kt:253-265`
- 问题：`SocketTimeoutException` 与 `IOException` 两个 catch 重复 `call.isCanceled()` 到 `CANCELLED` 的映射，仅超时/网络文案不同；后续新增异常路径时两处易分叉漏改。
- 建议：合并为一个 `IOException` catch，内部按 `SocketTimeoutException` 分文案。

## 结论

- 本轮新发现：2 条（important 1、minor 1）
- 未进表的提示：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1864 行 ≥ 800 行阈值且本 task 仍净增，仅按文件过大降级规则提示存量大文件；`VlmMultimodalProbe.probe` 手算圈复杂度约 11（既有 when 分支为主），建议后续拆分，无可观测缺陷。真机证据 XML 中 API Key 字段为掩码、`probe_server.txt` 仅含 model/session 布尔/reply，未见密钥明文。
- 总体判断：AC-0003 在真实探测路径存在旧 Job 完成误取消新一轮 Call 的缺陷，阻断 PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。真实 OkHttp 在途 Call 取消用例（服务端延迟 5s、取消后 2s 内收敛为 `CANCELLED`）通过；关闭编辑器经 Job+Call 双取消、销毁经完成处理取消在途 Call，迟到结果由 generation 守卫丢弃（`AgentSettingsActivity.kt:1310-1311,1344-1347,1356`），定向测试已重跑通过。
- AC-0002：TICK-VALID，re_verified。用例断言四字段与模板回填、同 id 修改 model 后列表与持久配置更新（`src/app/src/test/java/com/aiou/agent/ui/MultiVlmSettingsUiTest.kt:186-217`），定向测试已重跑通过。
- AC-0003：TICK-VOID，re_verified。generation 守卫本身存在，但旧探测完成处理取消共享引用中的当前 Call，真实路径下新一轮探测会被误取消，见 `t0133_code_f0001`。
- AC-0004：TICK-VALID，re_verified。`persistVlmProfile` 在 `closeVlmEditor` 后写 `tvConfigStatus` 存续反馈（`AgentSettingsActivity.kt:1373-1375`），用例断言反馈文本存续且编辑器关闭（`MultiVlmSettingsUiTest.kt:220-235`），定向测试已重跑通过。
- AC-0005：TICK-VALID，re_verified。竞态用例断言迟到结果不覆盖状态（`MultiVlmSettingsUiTest.kt:265-275`）、零模型用例断言折叠文案（`MultiVlmSettingsUiTest.kt:279-295`，生产文案 `src/app/src/main/java/com/aiou/agent/ui/settings_ui_builder.kt:52`），定向测试已重跑通过。
- AC-0006：TICK-VALID，trust_prior。依赖入仓真机证据链：编辑器已填 XML（DeployProbe、内网 Base URL、probe-model）→ `probe_server.txt` 的 reply 与 session 标记 → 保存后截图与编辑回填 XML 显示共 3 个模型 → 删除后截图与 XML 恢复 2 个模型，文件时间戳 21:29:07–21:29:53 连贯；reviewer 无法在真机复跑。

coverage = 5 / 6

verdict: FAIL

## Round 2 (2026-12-09T21:38:14+08:00)

reviewed_scope: 740fdc80bd28f395

### Findings

### t0133_code_f0003 - 注册前取消窗口仍可漏取消在途 Call

- 严重度：minor
- 锚点：AC-0001（残留竞态，主路径已验）
- 位置：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1344-1347`、`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1351-1354`、`src/app/src/main/java/com/aiou/agent/agent/vlm_probe.kt:233-236`
- 问题：注册回调只无条件写入本轮/共享持有者，不检查本轮已被取消；await 的 `CancellationException` catch 只读当时已注册的 `probeCall`。探测线程尚在 `buildBody`/图片生成阶段（未到 `vlm_probe.kt:234` 注册与 `:236 execute()`）时 Activity 销毁或关闭编辑器，catch 读到 null、关闭路径的共享引用亦未登记，随后该线程仍登记并执行请求，要等服务端响应或 25 秒 `callTimeout`（`vlm_probe.kt:341`）才收敛，结果虽被取消态/generation 丢弃，但请求未被主动取消。窗口仅在注册前数毫秒、后果限于一次废弃探测请求，故 minor。
- 建议：本轮增加已取消标志，await catch 置位后再取消已注册 Call，注册回调发现标志已置位时立即 `call.cancel()`（覆盖注册前取消窗口）。

## 结论

- 前轮 finding 复核：`t0133_code_f0001` 已消除——现为每轮独立 `probeCall`（`AgentSettingsActivity.kt:1341`），取消只经本轮 await catch 取消本轮 Call（`:1353`），正常完成路径不再有读共享引用取消的完成处理，迟到返回仅走 generation 守卫直接退出（`:1356-1359`）；新增「旧轮完成不取消新 Call」用例（`src/app/src/test/java/com/aiou/agent/ui/MultiVlmSettingsUiTest.kt:348-387`）以真实注册回调接线断言新 Call 未被取消且按钮仍防重入，本轮重跑通过。`t0133_code_f0002` 已消除——两处 catch 合并为单个 `IOException` catch（`src/app/src/main/java/com/aiou/agent/agent/vlm_probe.kt:253-266`），超时优先于 `isCanceled`（含 callTimeout 注释），取消映射只剩一处。
- 本轮新发现：1 条（minor 1），见 `t0133_code_f0003`。
- 未进表的提示：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1886 行 ≥ 800 行阈值且本 task 净增，仅按文件过大降级规则提示存量大文件；`VlmMultimodalProbe.probe` 手算圈复杂度约 11，建议后续拆分，无可观测缺陷。另观察：`persistVlmProfile` 内 `closeVlmEditor` 会取消当前探测 Job，其后存续反馈与按钮恢复靠同步非挂起尾部完成，已由用例覆盖，后续若在该尾部增加挂起调用需留意取消语义。真机证据 XML 未见密钥明文（无 `sk-`/`Bearer`），`probe_server.txt` 仅含 model/session 布尔/reply。
- 总体判断：前轮 important 与 minor 均已真修，AC-0003 与 AC-0001 主路径成立；本轮仅剩注册前窗口的 minor 残留，不阻断 PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。真实 OkHttp 在途 Call 取消用例（服务端延迟 5s、取消后收敛为 `CANCELLED`，`src/app/src/test/java/com/aiou/agent/agent/VlmProbeTest.kt:330-355`）与销毁经生产接线取消在途 Call 用例（`MultiVlmSettingsUiTest.kt:331-346`）通过，关闭编辑器经 Job+本轮 Call 双取消（`AgentSettingsActivity.kt:1311-1312,1353`）；注册前窗口残留记 f0003 minor。
- AC-0002：TICK-VALID，re_verified。用例断言四字段与模板回填、同 id 修改 model 后列表渲染新值与持久配置更新（`MultiVlmSettingsUiTest.kt:209-248`），本轮定向重跑通过。
- AC-0003：TICK-VALID，re_verified。每轮独立持有者与 generation 守卫不触碰按钮（`AgentSettingsActivity.kt:1341-1359`），竞态用例断言旧结果不解除防重入、不覆盖状态（`MultiVlmSettingsUiTest.kt:268-311`），旧完成不取消新 Call 用例（`:348-387`）通过。
- AC-0004：TICK-VALID，re_verified。`persistVlmProfile` 在 `closeVlmEditor` 后写 `tvConfigStatus` 存续反馈（`AgentSettingsActivity.kt:1383-1385`），用例断言反馈文本存续且编辑器关闭（`MultiVlmSettingsUiTest.kt:250-266`），本轮定向重跑通过。
- AC-0005：TICK-VALID，re_verified。迟到丢弃由竞态用例断言（`MultiVlmSettingsUiTest.kt:296-309`）、零模型用例断言折叠文案（`MultiVlmSettingsUiTest.kt:313-329`，生产文案 `src/app/src/main/java/com/aiou/agent/ui/settings_ui_builder.kt:52`），本轮定向重跑通过。
- AC-0006：TICK-VALID，trust_prior。依赖入仓真机证据链：编辑器已填 XML（DeployProbe、内网 Base URL、probe-model）→ `probe_server.txt` 的 reply 与 session 标记 → 保存后截图与编辑回填 XML 显示共 3 个模型 → 删除后截图与 XML 恢复 2 个模型，`device_evidence/README.md` 串联时间戳；reviewer 无法在真机复跑。

coverage = 5 / 6

verdict: PASS

## Round 3 (2026-12-09T21:43:43+08:00)

reviewed_scope: b2133e38fd6f09c5

### Findings

无（本轮新发现 0 条）。

## 结论

- 前轮 finding 复核：`t0133_code_f0003` 已消除——每轮新增独立已取消标志 `probeCancelled`（`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1342`），await 取消 catch 先置位再取消本轮 Call（`:1360-1361`），登记回调写入持有者后发现标志已置位即立即 `call.cancel()`（`:1348-1351`），两者以原子量的顺序一致性覆盖「取消先于登记」与「登记先于取消」两种交错；生产探测器登记 Call 后才 `execute()`（`src/app/src/main/java/com/aiou/agent/agent/vlm_probe.kt:250-253`），登记前窗口内取消的 Call 在执行前即被取消、不发出请求，失败归类优先读用户取消信号（`:272`）。新增在途取消用例（`src/app/src/test/java/com/aiou/agent/agent/VlmProbeTest.kt:330-355`）断言取消后 2 秒内收敛为 `CANCELLED`，本轮定向重跑通过（VlmProbeTest 10 例、MultiVlmSettingsUiTest 9 例，0 失败）。`t0133_code_f0001`、`t0133_code_f0002` 无回归：每轮独立持有者与单 catch 映射未变，竞态与旧轮不误取消新 Call 用例仍通过。
- 本轮新发现：0 条。
- 未进表的提示：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1894 行 ≥ 800 行阈值且本 task 净增，仅按文件过大降级规则提示存量大文件；`VlmMultimodalProbe.probe` 手算圈复杂度约 11，建议后续拆分，无可观测缺陷。另观察两项不构成 finding：`closeVlmEditor` 直取消共享 Call 与本轮标志置位存在先后竞态，最坏使已丢弃 outcome 误归类为网络失败（Job 已取消、generation 已前进，结果不渲染）；关闭编辑器时早于当前轮的旧轮探测不被主动取消（销毁时 `lifecycleScope` 全量取消不受影响），其迟到结果由 generation 守卫丢弃。真机证据重扫未见 `sk-`/`Bearer` 等密钥明文，`probe_server.txt` 仅含 model/session 布尔/reply。
- 总体判断：f0003 真修，注册前取消窗口闭合，前轮两条 finding 无回归，本轮无新问题。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。登记前窗口经已取消标志+登记瞬间即时取消闭合（`AgentSettingsActivity.kt:1342,1351,1360-1361`、`vlm_probe.kt:250-272`），在途取消收敛与销毁取消用例本轮定向重跑通过（共 19 例 0 失败）。
- AC-0002：TICK-VALID，re_verified。回填与同 id 保存更新用例断言四字段、模板位与持久配置新值（`MultiVlmSettingsUiTest.kt:209-248`），本轮定向重跑通过。
- AC-0003：TICK-VALID，re_verified。每轮独立持有者未变（`AgentSettingsActivity.kt:1341-1367`），竞态防重入与旧轮不误取消新 Call 用例本轮定向重跑通过。
- AC-0004：TICK-VALID，re_verified。`persistVlmProfile` 关闭后写 `tvConfigStatus` 存续反馈（`AgentSettingsActivity.kt:1391-1393`），用例断言反馈存续且编辑器关闭，本轮定向重跑通过。
- AC-0005：TICK-VALID，re_verified。迟到丢弃经竞态用例断言、零模型文案经用例断言（生产文案 `src/app/src/main/java/com/aiou/agent/ui/settings_ui_builder.kt:52`），本轮定向重跑通过。
- AC-0006：TICK-VALID，trust_prior。依赖入仓真机证据链与 Round 2 一致（`device_evidence/README.md` 串联时间戳，XML 无密钥明文）；reviewer 无法在真机复跑。

coverage = 5 / 6

verdict: PASS
