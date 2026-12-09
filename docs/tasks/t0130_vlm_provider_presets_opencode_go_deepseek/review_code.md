# Task review t0130（reviewer_focus: 代码）

- task：`t0130_vlm_provider_presets_opencode_go_deepseek`
- spec：`docs/tasks/t0130_vlm_provider_presets_opencode_go_deepseek/task.md`
- diff_anchor：`cb9a8ffa40830ff48a7608413786bb412f6947f5`
- target：`git diff cb9a8ffa40830ff48a7608413786bb412f6947f5`
- round：1
- reviewed_at：2026-12-09T21:52:58+08:00

reviewed_scope: 5cc2bc185dc5f2ec

## Findings

### t0130_code_f0001 - 切换预设仅空字段填充，默认态直接切 Go 不填 Go 默认值

- 严重度：important
- 锚点：AC-0001
- 位置：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:296-302`；默认态填充见同文件 `:1300-1306`
- 问题：新建配置打开编辑器即被填入 DeepSeek 默认 base URL 与模型（`:1302-1306`），此时 Spinner 切到 OpenCode Go，`onItemSelected` 的 `isNullOrBlank()` 守卫为假，两字段保持 DeepSeek 值，与 AC-0001「选择预设后 base URL 与默认模型被自动填入」的主流场景不符。用户不清空字段直接保存，会落盘 template=OPENCODE_GO 但 baseUrl/model 仍为 DeepSeek 的错配配置（且经模板识别仍发 Go 会话头）。新增 UI 测试在切换前先 `setText("")` 清空（`MultiVlmSettingsUiTest.kt:406-407`），只证明空字段填充，绕过该守卫。
- 建议：新建配置时切换预设应覆盖填充——字段为空或仍等于上一预设默认值时写入新预设默认值（保留用户已改值），并补默认态直接切换的 UI 断言；若产品语义确定仅填空字段，须先修订 AC-0001 措辞。

### t0130_code_f0002 - Go 识别用 URL 子串匹配，非官方主机路径含子串即误判 Go

- 严重度：minor
- 锚点：AC-0003（边缘）/ 行为缺陷
- 位置：`src/app/src/main/java/com/aiou/agent/agent/vlm_profile.kt:38-40`
- 问题：`isOpenCodeGo()` 以 `baseUrl.contains("opencode.ai/inference/go")` 判 Go，范围宽于其注释承诺的「官方 Go 网关地址」。自定义网关路径或查询串含该子串（如 `https://gateway.example.com/opencode.ai/inference/go`、template=CUSTOM）即被误判：多发 `x-opencode-session`、readiness 标签显示为 Go。影响限于请求头与标签（API Key 本就发往用户配置的 URL），故 minor。
- 建议：以解析后的 HttpUrl 判 host == `opencode.ai` 且路径前缀为 `/inference/go`，替代全串子串匹配。

### t0130_code_f0003 - reasoning_effort 以模型名前缀匹配，任意后缀变体均发参

- 严重度：minor
- 锚点：AC-0002 / 行为缺陷
- 位置：`src/app/src/main/java/com/aiou/agent/agent/vlm_profile.kt:46-48`
- 问题：`reasoningEffort()` 以 `startsWith("hy4-flash")` 命中，除精确 `hy4-flash` 外，`hy4-flash2`、`hy4-flash-unknown` 等任意后缀模型在 Go 网关下都会被附带 `reasoning_effort: "no_think"`；AC-0002 只承诺 `hy4-flash` 时发送，上游对未验证变体是否接受该参数无证据，可能以参数错误拒绝整请求。
- 建议：改精确匹配（trim 后 equalsIgnoreCase），如确需版本变体，限定分隔符与白名单后缀。

### t0130_code_f0004 - 会话头默认发送（includeSession 默认 true），未来调用点漏传即向非 Go 发头

- 严重度：minor
- 锚点：行为缺陷（AC-0003 的潜在回归面）
- 位置：`src/app/src/main/java/com/aiou/agent/agent/vlm_profile.kt:66-73`；现有调用点 `vlm_client.kt:39`、`vlm_probe.kt:243` 均显式传入
- 问题：本轮新增参数默认 `true`，与本 task「仅 Go 发送会话头」的方向相反。当前两处调用都显式传参、无现行错误，但任何新调用点漏传第三参会静默恢复向 DeepSeek/自定义端点发送 `x-opencode-session`，与 AC-0003 冲突且无编译提示。
- 建议：去掉默认值强制显式传参，或默认值改 `false`。

### t0130_code_f0005 - OpenAPI 模板错误信息漏列 OPENCODE_GO

- 严重度：minor
- 锚点：文档与实现不一致
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:612-615`
- 问题：新增枚举后 `VlmTemplate.valueOf(it.uppercase())` 已接受 `OPENCODE_GO`（`vlm_profile.kt:13`），但未知模板的报错仍写「template 仅支持 DEEPSEEK_OFFICIAL/CUSTOM_OPENAI_COMPATIBLE」，向 API 调用方误报支持范围。功能路径无误，仅错误信息过期。
- 建议：错误信息改为由 `VlmTemplate.entries` 动态拼出支持清单。

## 结论

- 本轮新发现：5 条（important 1、minor 4）
- 未进表的提示：文件过大（按降级规则仅提示）——`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1900 行（本轮净增）、`src/app/src/main/java/com/aiou/agent/ui/readiness_checkup.kt` 606 行（净增）、`src/app/src/main/java/com/aiou/agent/agent/vlm_protocol.kt` 794 行（净增），均达实现源码阈值，建议后续拆分；`src/app/src/test/java/com/aiou/agent/ui/ReadinessCheckupTest.kt` 656 行（净增）达测试阈值。圈复杂度：手算本轮新增/修改函数（`onItemSelected`、`isOpenCodeGo`、`reasoningEffort`、`VlmRequestHeaders.apply`、readiness buildString）均 \<10，无 ≥10 提示项。安全/性能视角已扫：无硬编码密钥、无新增日志泄漏、会话头较改前收窄至 Go，循环内无 IO/查库新增。
- 总体判断：AC-0001 主流场景（默认态直接切换预设）实现缺失，存在未解决 important，判 FAIL；其余 AC 实现成立。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VOID，re_verified。`AgentSettingsActivity.kt:296-302` 仅空字段填充，默认态（`:1302-1306` 已填 DeepSeek 值）直接切 Go 不覆盖；UI 测试 `MultiVlmSettingsUiTest.kt:406-407` 先清空字段才切换的断言不能证明该主流。
- AC-0002：TICK-VALID，re_verified。`vlm_client.kt:34-40` Go 才带会话头、会话由 `VlmClient` 实例字段稳定（`vlm_client.kt:15`，生产按任务新建见 `standalone_agent_host.kt:1744` 附近的控制器构造）、`vlm_protocol.kt:265` 与 `vlm_probe.kt:305` 按 `reasoningEffort()` 写 `reasoning_effort`；独立复跑定向五类测试（VlmClient/VlmProbe/MultiVlmProfile/MultiVlmSettingsUi/ReadinessCheckup）共 52 个用例 0 失败，含 Go 双请求同 session 与请求体断言。
- AC-0003：TICK-VALID，re_verified。`vlm_client.kt:39`、`vlm_probe.kt:243` 非 Go 不带会话头，`reasoningEffort()`（`vlm_profile.kt:46-48`）非 Go 返回 null；复跑测试含 CUSTOM 无 session/无 reasoning 且保留 User-Agent 的请求层断言。
- AC-0004：TICK-VALID，re_verified。`agent_state.kt:204-205` 模板缺失/未知回落 CUSTOM，`:201-209` 原 id/名称/baseUrl/密钥/模型保留，加密备份经同一 `AgentState.decode`（`local_agent_store.kt:55-56`）；复跑含往返等值与缺失/未知模板用例。
- AC-0005：TICK-VALID，re_verified。`readiness_actions.kt:163-164` 采集 providerLabel/model，`readiness_checkup.kt:234-241` 就绪摘要呈现两者；备份序列化由 `agent_state.kt:19,22` 写 template 与 model；复跑含摘要断言与序列化往返断言。

coverage = 5 / 5

verdict: FAIL

## Round 2 (2026-12-09T21:57:27+08:00)

reviewed_scope: 598083abda94baf5

## Findings

### t0130_code_f0006 - 预设切换填充仍漏 CUSTOM 中转与编辑已有配置路径，AC-0001 未完整实现

- 严重度：important
- 锚点：AC-0001
- 位置：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:296-314`；编辑回填见同文件 `:1310-1318`；直接切换用例见 `src/app/src/test/java/com/aiou/agent/ui/MultiVlmSettingsUiTest.kt:407-431`
- 问题：直接 DeepSeek↔Go 往返已修，但同根守卫仍有两条可达路径不填充。新建配置默认 DeepSeek 字段先切 CUSTOM（目标默认为空、字段不变，`:314` 把上一预设记为 CUSTOM），再切 Go 时 `previous.defaultBaseUrl/defaultModel` 均为空串，字段既非空也不等于空串，Go 默认 URL/模型不写入，落盘为 template=OPENCODE_GO 配 DeepSeek URL/模型的错配。编辑已有配置时 `:298` 的 `editingVlmProfileId == null` 守卫整段跳过填充，字段仍等于原预设默认值时切到另一预设同样不更新。AC-0001「选择预设后 base URL 与默认模型被自动填入」无新建/直接切换限定；现有 UI 用例只覆盖 DeepSeek↔Go 直接往返，未覆盖上述路径。
- 建议：填充条件改为「字段为空，或等于任一预设的非空默认值」时写入目标预设默认值（CUSTOM 目标默认仍为空、不填），并对编辑切换同规则生效、用户自填非默认值保留；补 CUSTOM 中转与编辑切换的 UI 断言。

### t0130_code_f0007 - isOpenCodeGo 路径判断用 contains，官方主机非 Go 路径含子串仍误判

- 严重度：minor
- 锚点：AC-0003（边缘）/ 行为缺陷
- 位置：`src/app/src/main/java/com/aiou/agent/agent/vlm_profile.kt:41`
- 问题：host 已收窄为 `opencode.ai`，Round 1 的非官方主机子串误判已消除；但 `encodedPath.contains("/inference/go")` 仍匹配段首之外的子串，如 CUSTOM 模板下 `https://opencode.ai/inference/gopher`、`https://opencode.ai/foo/inference/go/bar`，会多发 Go 会话头、`reasoning_effort` 并在 readiness 标为 Go。误判面限于官方主机路径，影响限于请求头与标签，故 minor。
- 建议：路径改为段边界匹配，如 `encodedPath == "/inference/go" || encodedPath.startsWith("/inference/go/")`。

## 结论

- 前轮 finding 复核：t0130_code_f0001 直接切换路径已消除、整体修不彻底，残留由 t0130_code_f0006 承接；t0130_code_f0002 主体已消除（非官方主机误判不再命中），残留路径 contains 问题由 t0130_code_f0007 承接；t0130_code_f0003 已消除，`vlm_profile.kt:49` 已改为 trim 后精确 equalsIgnoreCase 匹配 `hy4-flash`，后缀变体不再命中；t0130_code_f0004 已消除，`vlm_profile.kt:68-75` 的 `includeSession` 无默认值，两处调用点 `vlm_client.kt:39`、`vlm_probe.kt:243` 均显式传入且编译通过；t0130_code_f0005 已消除，`open_api_controller.kt:614-616` 错误信息由 `VlmTemplate.entries` 动态拼接。
- 本轮新发现：2 条（important 1、minor 1），其中 f0006 为 f0001 同根残留、f0007 为 f0002 同根残留；无与前轮无关的新增缺陷。独立复跑定向五类测试 VlmClientTest/VlmProbeTest/MultiVlmProfileTest/MultiVlmSettingsUiTest/ReadinessCheckupTest 共 55 个用例 0 失败，上述残留路径未被这些用例覆盖。
- 未进表的提示：文件过大（按降级规则仅提示）——`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1913 行、`src/app/src/main/java/com/aiou/agent/ui/readiness_checkup.kt` 606 行、`src/app/src/main/java/com/aiou/agent/agent/vlm_protocol.kt` 794 行、`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt` 658 行，均达实现源码阈值且本 diff 净增，建议后续拆分；`src/app/src/test/java/com/aiou/agent/ui/ReadinessCheckupTest.kt` 656 行达测试阈值。圈复杂度手算本轮修改函数（`onItemSelected`、`isOpenCodeGo`、`reasoningEffort`、`VlmRequestHeaders.apply`）均未达 10，无提示项。安全/性能视角已扫：修复未引入硬编码密钥、日志泄漏或循环内 IO，`isOpenCodeGo` 的 HttpUrl 解析无新增外部调用。
- 总体判断：AC-0001 在 CUSTOM 中转与编辑切换路径仍不完整实现，存在未解决 important，判 FAIL；其余 AC 成立，f0002 残留为 minor。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VOID，re_verified。直接 DeepSeek↔Go 切换已修且 UI 用例通过，但 `AgentSettingsActivity.kt:298-314` 经 CUSTOM 中转再切 Go、及编辑已有配置切预设两条路径仍不填充默认 URL/模型，与 AC-0001 语义不符，见 t0130_code_f0006。
- AC-0002：TICK-VALID，re_verified。`vlm_profile.kt:48-53` 仅 Go+精确 `hy4-flash` 返回 `no_think`，`vlm_client.kt:34-40` Go 携带稳定会话与自定义 User-Agent，`vlm_protocol.kt:265`、`vlm_probe.kt:305` 按谓词写 `reasoning_effort`；复跑 55 个定向用例全绿含双请求同 session 与请求体断言。
- AC-0003：TICK-VALID，re_verified。`vlm_client.kt:39`、`vlm_probe.kt:243` 非 Go 不发会话头，`reasoningEffort()` 非 Go 返回 null，复跑含 DeepSeek 官方与自定义无会话头/无 reasoning 用例；官方主机非 Go 路径残留见 minor t0130_code_f0007，不推翻主流语义。
- AC-0004：TICK-VALID，re_verified。`agent_state.kt:204-208` 模板缺失/未知回落 CUSTOM 且原 id/名称/baseUrl/密钥/模型保留，`MultiVlmProfileTest.kt:63-69` 逐字段断言保留，加密备份经同一 `AgentState.decode` 路径。
- AC-0005：TICK-VALID，re_verified。`readiness_actions.kt:163-164` 采集 providerLabel/model，`readiness_checkup.kt:234-241` 就绪摘要呈现两者，`agent_state.kt:19,22` 序列化 template 与 model；复跑含摘要与往返断言。

coverage = 5 / 5

verdict: FAIL

## Round 3 (2026-12-09T22:03:09+08:00)

reviewed_scope: 3e921c75089c26dc

## Findings

### t0130_code_f0008 - 基线把已存/自填自定义值记为可填充值，打开编辑器即覆写已存 DS/GO 配置字段

- 严重度：important
- 锚点：AC-0001 / 行为缺陷（已存配置字段静默丢失）
- 位置：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:301-314`、`:1312-1322`
- 问题：打开编辑器时先 `spinner.setSelection`（1312-1314）再回填字段并把已存 baseUrl/model 整体记为基线（1321-1322）。Spinner 位置变化时 `onItemSelected` 在 layout 后分发，此时字段恒等于基线，DS/GO 模板下打开已有自定义配置即把字段刷为预设默认，用户未选预设、未保存时已存端点/模型已被静默改掉；一次性 Robolectric 探针复现：OPENCODE_GO 模板、baseUrl=`https://my-go.example.com/v1`、model=`my-go-model`，从初始 DS 位点编辑打开并 idle 后字段变为 Go 默认 URL 与 `hy4-flash`（探针已删除，不在交付内）。同根另两条路径：切 CUSTOM 时 304-305/312-313 把当前字段（含用户刚自填的非默认 URL/模型）记为新基线，再切 DS/GO 必然覆写，与 298 行「用户自填内容不覆盖」及直切保留行为不一致；编辑已存自定义值配置时基线即已存值，显式切预设时同样覆写。既有用例 `src/app/src/test/java/com/aiou/agent/ui/MultiVlmSettingsUiTest.kt:210-232` 编辑 DS 配置时 Spinner 原位未变位、不触发事件，未覆盖变位打开路径。
- 建议：填充条件改为「字段为空，或等于任一预设的非空默认值」；打开时不把已存值整体记基线、CUSTOM 分支不更新基线（或程序化 `setSelection` 期间屏蔽 listener），并补「变位打开已有 DS/GO 自定义配置字段不变」「自填值经 CUSTOM 中转再切预设仍保留」UI 断言。

## 结论

- 前轮 finding 复核：t0130_code_f0006 陈述场景已消除——默认字段经 CUSTOM 中转再切 Go（`AgentSettingsActivity.kt:304-305,312-313` 更新基线后覆盖）与编辑默认配置切换均有 `src/app/src/test/java/com/aiou/agent/ui/MultiVlmSettingsUiTest.kt:390-465` 断言且复跑通过，但基线条件过宽引入同根残留，记为 t0130_code_f0008，整体修不彻底；t0130_code_f0007 已消除——`src/app/src/main/java/com/aiou/agent/agent/vlm_profile.kt:41-43` 改为 host 等于 `opencode.ai` 且首两路径段为 `inference`/`go`，`/inference/gopher`、段首外出现 `/inference/go`、查询串含子串均不再误判；f0003（`vlm_profile.kt:51` trim 后精确匹配）、f0004（`vlm_profile.kt:73` 无默认参数，调用点 `vlm_client.kt:39`、`vlm_probe.kt:243` 显式传参）、f0005（`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:615` 动态拼接模板清单）复核仍已消除。独立复跑定向五类测试 VlmClientTest/VlmProbeTest/MultiVlmProfileTest/MultiVlmSettingsUiTest/ReadinessCheckupTest 共 55 个用例 0 失败 0 跳过，f0008 路径未被覆盖。
- 本轮新发现：1 条（important 1），为 f0006 修复引入的基线过宽问题，无与前轮无关的新增缺陷。安全/正确性/契约/性能视角已扫：`isOpenCodeGo` 路径段匹配、会话头仅 Go 发送、无硬编码密钥新增、循环内无 IO 新增。
- 未进表的提示：文件过大（按降级规则仅提示）——`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1916 行、`src/app/src/main/java/com/aiou/agent/ui/readiness_checkup.kt` 606 行、`src/app/src/main/java/com/aiou/agent/agent/vlm_protocol.kt` 794 行、`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt` 658 行均达实现源码阈值且本 diff 净增，建议后续拆分；`src/app/src/test/java/com/aiou/agent/ui/ReadinessCheckupTest.kt` 656 行达测试阈值。圈复杂度手算本轮修改函数（`onItemSelected`、`isOpenCodeGo`、`reasoningEffort`、`VlmRequestHeaders.apply`）均未达 10，无提示项。
- 总体判断：f0006/f0007 陈述场景虽修，但基线过宽使打开编辑器即覆写已存自定义配置，AC-0001 编辑路径仍不完整，存在未解决 important，判 FAIL。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VOID，re_verified。默认态直切、CUSTOM 中转与编辑默认配置切换已修且用例通过，但编辑路径仍不完整：`AgentSettingsActivity.kt:1312-1322` 打开变位 DS/GO 自定义配置时基线回填触发覆写已存字段，见 t0130_code_f0008。
- AC-0002：TICK-VALID，re_verified。`vlm_profile.kt:50-55` 仅 Go 加精确 `hy4-flash` 返回 `no_think`，`vlm_client.kt:39` Go 携带稳定会话与自定义 User-Agent，`vlm_protocol.kt:265`、`vlm_probe.kt:305` 按谓词写 `reasoning_effort`；复跑 55 个定向用例全绿含双请求同 session 与请求体断言。
- AC-0003：TICK-VALID，re_verified。`vlm_profile.kt:38-44` 以主机加首两路径段判 Go 且非 Go 路径不再误判，`vlm_client.kt:39`、`vlm_probe.kt:243` 非 Go 不发会话头；复跑含 DeepSeek 官方与自定义无会话头/无 reasoning 及自定义模板加 Go URL 正例。
- AC-0004：TICK-VALID，re_verified。`agent_state.kt:203-205` 模板缺失/未知回落 CUSTOM 且原 id/名称/baseUrl/密钥/模型保留，`MultiVlmProfileTest.kt:63-69` 逐字段断言保留，加密备份经同一 `AgentState.decode` 路径。
- AC-0005：TICK-VALID，re_verified。`readiness_actions.kt:163-164` 采集 providerLabel/model，`readiness_checkup.kt:236-238` 就绪摘要呈现两者，`agent_state.kt:19,22` 序列化 template 与 model；复跑含摘要与往返断言。

coverage = 5 / 5

verdict: FAIL

## Round 4 (2026-12-09T22:09:06+08:00)

reviewed_scope: 9592b8da01addf86

## Findings

无新增 finding。

## 结论

- 前轮 finding 复核：t0130_code_f0008 已消除。打开覆写路径——`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1319-1322` 在程序化 `setSelection` 前把当前模板位置记为已处理位置，`:299-300` 回调对该位置直接返回，同步分发与布局后分发均覆盖；`:1330-1335` 基线只认已知预设默认值，已存自定义端点/模型记为 null。新增回归用例 `src/app/src/test/java/com/aiou/agent/ui/MultiVlmSettingsUiTest.kt:469-500` 以 OPENCODE_GO 模板加自定义端点与模型从初始 DeepSeek 位点打开并 idle 后字段不变，本次复跑通过。CUSTOM 中转覆写自填路径——`:307-310`、`:317-320` 切 CUSTOM 时仅当当前值本身是已知预设默认才记基线，自填非默认置 null，再切 DeepSeek/Go 时 `:304`、`:314` 条件为假，保留自填值。编辑已存自定义值显式切换路径——基线为 null，同条件保留已存值。f0006 场景保持成立（`MultiVlmSettingsUiTest.kt:407-465` 直切、CUSTOM 中转与编辑默认配置切换断言复跑通过）；f0007 已消除（`vlm_profile.kt:38-44` 首两路径段匹配）；f0003（`vlm_profile.kt:50-55` 精确匹配）、f0004（`vlm_profile.kt:70-76` 无默认参数，两调用点 `vlm_client.kt:39`、`vlm_probe.kt:243` 显式传参）、f0005（`open_api_controller.kt:614-616` 动态拼接模板清单）复核仍已消除。独立复跑定向五类测试共 56 用例 0 失败 0 跳过（MultiVlmProfileTest 7、VlmClientTest 10、VlmProbeTest 12、MultiVlmSettingsUiTest 11、ReadinessCheckupTest 16），上轮 55 用例加新增打开不覆写用例。
- 本轮新发现：0 条。修复仅收窄基线来源并新增程序化选中守卫，未引入新行为面；安全/正确性/契约/性能视角已扫，无硬编码密钥新增、无日志泄漏、非 Go 不发会话头不变、循环内无 IO 新增。
- 未进表的提示：文件过大（按降级规则仅提示）——`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 1929 行、`src/app/src/main/java/com/aiou/agent/ui/readiness_checkup.kt` 606 行、`src/app/src/main/java/com/aiou/agent/agent/vlm_protocol.kt` 794 行、`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt` 658 行均达实现源码阈值且本 diff 净增，建议后续拆分；`src/app/src/test/java/com/aiou/agent/ui/ReadinessCheckupTest.kt` 656 行达测试阈值。圈复杂度：`onItemSelected` 手算约 10，达结论提示阈值、未达 15 的 finding 阈值，建议拆文件时一并拆基线与填充逻辑；已知默认判定在打开与切换两处、base 与 model 两字段同形重复（`:308-310`、`:318-320`、`:1330-1335`），本轮核对逻辑对称、无行为分叉，仅记录。
- 总体判断：f0008 真修，AC-0001 的打开编辑器、新建直切、CUSTOM 中转、编辑切换与自填保留路径完整，其余 AC 成立，无未解决 critical / important，判 PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`AgentSettingsActivity.kt:299-321` 填充条件为空或等于基线且 CUSTOM 分支仅已知默认记基线，`:1319-1335` 打开时已处理位置守卫加已知默认基线；`MultiVlmSettingsUiTest.kt:390-500` 覆盖新建默认填充与密钥留空、CUSTOM 中转覆盖、自填保留、编辑默认配置切换、打开自定义 Go 配置不覆写，复跑 11 个 UI 用例全绿。
- AC-0002：TICK-VALID，re_verified。`vlm_client.kt:15` 会话号为实例字段保证同任务稳定，`vlm_profile.kt:75` 自定义 User-Agent，`vlm_profile.kt:50-55` 仅 Go 加精确 `hy4-flash` 返回 `no_think`，`vlm_protocol.kt:265` 与 `vlm_probe.kt:305` 按谓词写入 `reasoning_effort`；复跑含双请求同 session 与请求体断言。
- AC-0003：TICK-VALID，re_verified。`vlm_profile.kt:38-44` 以 host 加首两路径段判 Go，`:70-76` includeSession 必填且 false 时不发会话头，`vlm_client.kt:39`、`vlm_probe.kt:243` 非 Go 传 false，`reasoningEffort()` 非 Go 返回 null；复跑含 DeepSeek 官方与自定义无会话头/无 reasoning 用例。
- AC-0004：TICK-VALID，re_verified。`agent_state.kt:201-209` 模板缺失/未知回落 CUSTOM 且 id/名称/baseUrl/密钥/模型保留，`:19,22` 序列化 template 与 model，加密备份经同一 decode 路径；复跑含往返与 legacy 用例。
- AC-0005：TICK-VALID，re_verified。`readiness_actions.kt:163-164` 采集 providerLabel 与 model，`readiness_checkup.kt:236-238` 就绪摘要呈现两者，`vlm_profile.kt:46-47` providerLabel 按 Go 识别输出；复跑含摘要与往返断言。

coverage = 5 / 5

verdict: PASS
