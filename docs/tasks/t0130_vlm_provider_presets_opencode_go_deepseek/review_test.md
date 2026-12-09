# Task review t0130（reviewer_focus: 测试）

- task：`t0130_vlm_provider_presets_opencode_go_deepseek`
- spec：`docs/tasks/t0130_vlm_provider_presets_opencode_go_deepseek/task.md`
- diff_anchor：`cb9a8ffa40830ff48a7608413786bb412f6947f5`
- target：`git diff cb9a8ffa40830ff48a7608413786bb412f6947f5`
- round：1
- reviewed_at：2026-12-09T21:52:11+08:00

reviewed_scope: 5cc2bc185dc5f2ec

## Findings

### t0130_test_f0001 - UI 预设填充测试以清空字段为前置，绕过默认态直接切换，AC-0001 主流未被验证

- 严重度：important
- 锚点：AC-0001
- 位置：`src/app/src/test/java/com/aiou/agent/ui/MultiVlmSettingsUiTest.kt:406-418`；守卫见 `src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:296-302`
- 问题：新建配置打开编辑器时生产代码已把 DeepSeek 默认 base URL 与模型填入字段（`AgentSettingsActivity.kt:1302-1306`），此时 Spinner 切到 OpenCode Go，`onItemSelected` 的 `isNullOrBlank()` 守卫为假，两个字段保持 DeepSeek 值、不被 Go 预设覆盖，与 AC-0001「选择预设后 base URL 与默认模型被自动填入」的主流场景不符。新测试在切换前先 `setText("")` 清空两字段（406-407 行），只证明「空字段时选择预设会填充」，恰好绕过该守卫，是按实现守卫倒推测试前置，而不是按 AC 的用户流验证；实跑五类定向测试全绿也不能证明默认态直接切换能填充。
- 建议：补一条不清空字段、从编辑器默认态直接切换 provider 的 UI 断言并使之通过；若产品语义确定为「仅空字段填充」，先修订 AC-0001 措辞再保留现测试，二者必须一致。

### t0130_test_f0002 - 旧形态迁移测试未断言 base URL 与密钥保留

- 严重度：minor
- 锚点：AC-0004
- 位置：`src/app/src/test/java/com/aiou/agent/agent/MultiVlmProfileTest.kt:63-67`
- 问题：AC-0004 明示旧配置升级后「原 base URL、模型与密钥保留」，且上下文区把「迁移丢失密钥或模型」列为主要风险；但 legacy 解码分支只断言了 template 回落 CUSTOM 与 model 保留（64-65 行），未断言 `baseUrl`、`apiKey` 保留，67 行的 `copy(baseUrl = ...)` 还覆盖了原 base URL。apiKey 解码若在缺 template 时丢失，该测试仍绿。Go 新形态全量等值往返（58 行）覆盖的是 template 存在时的保留，不替代 legacy 分支断言。
- 建议：在同一 legacy 分支补 `assertEquals(go.baseUrl, legacyDecoded.baseUrl)` 与 `assertEquals("go-key", legacyDecoded.apiKey)` 两条断言。

### t0130_test_f0003 - DeepSeek 官方非 Go 分支与 URL 识别的 Go 分支未经请求路径验证

- 严重度：minor
- 锚点：AC-0003
- 位置：`src/app/src/test/java/com/aiou/agent/agent/VlmClientTest.kt:124-138`、`src/app/src/test/java/com/aiou/agent/agent/VlmProbeTest.kt:160-174`、`src/app/src/test/java/com/aiou/agent/agent/MultiVlmProfileTest.kt:67`
- 问题：AC-0003 覆盖 DeepSeek 官方与自定义两类非 Go provider，请求层断言（无 session 头、无 `reasoning_effort`、保留 User-Agent）只用了 CUSTOM 配置，DeepSeek 官方 template+URL 组合没有请求层用例；同时生产 `isOpenCodeGo()` 还按 base URL 识别 Go（自定义填 Go 地址也按 Go 发请求），该分支只在第 67 行断言谓词本身，没有经 `VlmClient`/探测的真实请求断言头与推理参数。两处与已测 CUSTOM/模板-Go 走同一谓词，风险有限，故定 minor。
- 建议：各补一条 DeepSeek official 配置的 client 请求断言，以及一条自定义模板 + Go 官方 URL 的 client 请求断言。

### t0130_test_f0004 - 探测路径 Go 的 reasoning_effort 正例未被断言

- 严重度：minor
- 锚点：AC-0002
- 位置：`src/app/src/test/java/com/aiou/agent/agent/VlmProbeTest.kt:134-157`
- 问题：本轮给探测请求体新增了按 `reasoningEffort()` 写入 `reasoning_effort` 的分支，但被改为 Go 的既有用例 fixture 模型是 `probe-model`（`VlmProbeTest.kt:41`），命中的是无 reasoning 分支，断言里也没有该字段；client 路径的正例在 `VlmClientTest.kt:120` 已覆盖，故 AC-0002 主证据成立，探测正例只是新增分支的覆盖缺口。
- 建议：把该用例 fixture 模型改为 `hy4-flash` 并断言探测请求体含 `"reasoning_effort":"no_think"`；或新增独立探测用例。

### t0130_test_f0005 - 无内置密钥断言只查默认 URL 子串，无证据价值

- 严重度：minor
- 锚点：AC-0001（预设不内置密钥）
- 位置：`src/app/src/test/java/com/aiou/agent/agent/MultiVlmProfileTest.kt:42`
- 问题：`entries.none { it.defaultBaseUrl.contains("sk-") }` 只查三个默认 URL 是否含 `sk-`，而枚举精确等值断言（36-41 行）已把每个默认 URL 与模型钉死，且枚举根本没有密钥字段，该行删掉不损失任何证据；它不能替代 UI 层密钥框为空断言（`MultiVlmSettingsUiTest.kt:404` 已覆盖）。属存在性凑数断言，定 minor。
- 建议：删除该行，或改为对预设默认值的完整结构断言。

## 结论

- 改测方向复核：三处既有测试修改均为规格变更驱动、非迁就实现——`MultiVlmProfileTest` 模板清单由两模板改三模板并精确钉死新预设默认值（旧「不含 opencode」断言与新预设直接冲突，27 行注释已归因）；`VlmClientTest` 会话头用例改用 Go 配置并新增 CUSTOM 反例，保留并加强了 User-Agent、无 session、无 reasoning 断言；`VlmProbeTest` 会话用例改用 Go fixture 并新增 custom 探测反例。危险模式扫描（恒真断言、删/反转 expect、注释断言、`.skip`/`.only`、类型抑制、mock 自有类、timeout/容差放大）无命中，请求断言走 OkHttp 拦截器与本地回环服务端、UI 断言走真实 Activity，mock 边界合规；迁就实现的前置安排在新增 UI 测试（t0130_test_f0001），非改测。
- 本轮新发现：5 条（important 1、minor 4）
- 未进表的提示：readiness 摘要只断言了 CUSTOM 标签（`src/app/src/test/java/com/aiou/agent/ui/ReadinessCheckupTest.kt:396-397`），Go 标签呈现可作可选扩展；AC-0001 的 CUSTOM 切换靠既有用例 `setSelection(1)` 覆盖，其默认填充为空属语义本身。
- 总体判断：AC-0001 的 UI 填充测试绕过默认态切换主流，打勾证据不足且存在未解决 important，判 FAIL。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VOID，re_verified。`MultiVlmSettingsUiTest.kt:406-409` 先清空字段再切换 provider，只证明空字段填充；生产守卫 `AgentSettingsActivity.kt:296-302` 仅空时填充，编辑器默认态（DeepSeek 已填）直接切 Go 不被任何用例覆盖；定向实跑五类测试全绿不能证明该主流。
- AC-0002：TICK-VALID，re_verified。`VlmClientTest.kt:104-121` 双请求断言同 session 稳定、User-Agent 与 `reasoning_effort:"no_think"` 请求体，140-154 行断言 Go 非 flash 模型无 reasoning；探测正例缺口见 t0130_test_f0004。
- AC-0003：TICK-VALID，re_verified。`VlmClientTest.kt:124-138` 与 `VlmProbeTest.kt:160-174` 经真实请求断言 CUSTOM 无 session 头与 reasoning 且保留 User-Agent；DeepSeek 与 URL 识别分支缺口见 t0130_test_f0003。
- AC-0004：TICK-VALID，re_verified。`MultiVlmProfileTest.kt:46-76` 断言 Go 配置全量等值往返、缺失/未知 template 回落 CUSTOM 且 model 保留；legacy 的 base URL/密钥断言缺失见 t0130_test_f0002。
- AC-0005：TICK-VALID，re_verified。`ReadinessCheckupTest.kt:382-398` 经 Collector→Diagnostics 真实路径断言摘要含 provider 标签与模型名；`MultiVlmProfileTest.kt:57-58` 断言序列化含 `OPENCODE_GO`/`hy4-flash` 并全量往返，加密备份既有往返在 137-167 行经同一 encode 层。

coverage = 5 / 5

verdict: FAIL

## Round 2 (2026-12-09T21:56:40+08:00)

reviewed_scope: 598083abda94baf5

## Findings

### t0130_test_f0006 - 三态切换未覆盖 CUSTOM 中转腿，DeepSeek→CUSTOM→Go 后模板与端点错配

- 严重度：important
- 锚点：AC-0001
- 位置：`src/app/src/test/java/com/aiou/agent/ui/MultiVlmSettingsUiTest.kt:406-431`；生产守卫 `src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:296-314`；CUSTOM 默认值见 `src/app/src/main/java/com/aiou/agent/agent/vlm_profile.kt:12`
- 问题：新预设用例只断言 DeepSeek↔Go 直切，从不选择 CUSTOM（索引 1）；既有 CUSTOM 选择在同文件 185 行后立即 `fillEditor` 覆盖字段，不验证切换结果。生产以 `vlmEditorTemplate` 为 previous（297、314 行），而 CUSTOM 的默认 base URL 与默认模型均为空串：从 DeepSeek 默认态切到 CUSTOM 时字段保留 DeepSeek 值，随后切到 OpenCode Go 时字段既非空、也不等于 CUSTOM 默认（空串），301-311 行均不填充，结果 template=OPENCODE_GO 但 base URL 与模型仍为 DeepSeek 默认值，用户直接保存即落盘错配配置。AC-0001 要求「UI 测试断言三态切换与填充结果」，现有用例未覆盖该中转腿（Go→CUSTOM→DeepSeek 同理错配）。
- 建议：生产改为字段等于任一预设默认填充时覆盖（或跟踪上一非空填充默认），保留用户自填值；UI 测试补 DeepSeek→CUSTOM→Go 与 Go→CUSTOM→DeepSeek 两腿的填充断言。

### t0130_test_f0007 - f0005 换形式未修复，https 前缀断言仍被精确钉死值完全包含

- 严重度：minor
- 锚点：AC-0001（预设默认端点证据）
- 位置：`src/app/src/test/java/com/aiou/agent/agent/MultiVlmProfileTest.kt:42`
- 问题：Round 1 的 f0005 指出 `sk-` 子串断言无证据并建议删除或改为完整结构断言；现行代码仅把谓词替换为 `entries.all { isBlank() || startsWith("https://") }`，而 36-41 行已逐条精确钉死三预设的 URL 与模型，该行失败必先被精确断言失败，删掉不损失任何证据，仍不能证明「无内置密钥」（真正的证据是枚举无密钥字段与 UI 密钥框为空，见 `MultiVlmSettingsUiTest.kt:404`）。属换一种形式保留凑数断言，处置表「删存在性凑数断言」与 diff 不符。因 AC 证据主链（精确钉死加 UI 空密钥）成立，定 minor，不单独阻断。
- 建议：删除 42 行，或并入 36-41 行的精确结构断言。

## 结论

- 前轮 finding 复核：f0001 修不彻底——DeepSeek↔Go 直切腿已消除（生产 `AgentSettingsActivity.kt:296-312` 改为空或等于上一预设默认时覆盖，测试 `MultiVlmSettingsUiTest.kt:406-428` 不清空字段直切并双向断言，定向实跑通过），但 CUSTOM 中转腿仍不填充且无测试覆盖，残留见 t0130_test_f0006；f0002 已消除（`MultiVlmProfileTest.kt:66-69` 补 legacy 分支 baseUrl、apiKey、id、displayName 精确断言）；f0003 已消除（`VlmClientTest.kt:141-167` DeepSeek 官方经真实拦截器断言无 session 头（哨兵初值防止请求未发假绿）与无 reasoning，170-196 行 CUSTOM 模板加 Go 官方 URL 断言 session 与 reasoning）；f0004 已消除（`VlmProbeTest.kt:159-179` 新增独立 Go hy4-flash 探测用例断言 session 头与 reasoning_effort）；f0005 修不彻底（换形式弱化，仍为 minor，见 t0130_test_f0007）。
- 改测方向复核：本轮修复均为加强测试（UI 用例去掉清空前置改主流直切、legacy 补字段断言、补 DeepSeek 与 CUSTOM+Go URL 的 client 用例、补探测正例），无删断言、无反转预期迁就实现；唯 f0005 的谓词替换为空转（见 t0130_test_f0007）。危险模式扫描新增测试行无 skip/only、恒真断言、注释断言、类型抑制与 timeout 放大，mock 边界为 OkHttp 拦截器、本地回环服务端与 Robolectric 真实 Activity，合规。独立复跑定向五类测试（VlmClient/VlmProbe/MultiVlmProfile/MultiVlmSettingsUi/ReadinessCheckup）共 55 用例 0 失败 0 跳过。
- 本轮新发现：2 条（important 1、minor 1）
- 未进表的提示：DeepSeek 官方新 client 用例未断言 User-Agent，但同为非 Go 分支且 CUSTOM 用例（`VlmClientTest.kt:124-138`）已断言 UA 保留；readiness 摘要目前只断言 CUSTOM 标签与模型（`ReadinessCheckupTest.kt:394-397`），Go 标签呈现为可选扩展（Round 1 已提示）。
- 总体判断：CUSTOM 中转腿的错配风险未消除且 AC-0001 三态切换证据不完整，存在未解决 important，判 FAIL；f0007 为 minor 非阻断。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VOID，re_verified。`MultiVlmSettingsUiTest.kt:406-431` 只覆盖 DeepSeek↔Go 直切，从不选 CUSTOM；生产 `AgentSettingsActivity.kt:296-314` 在 DeepSeek→CUSTOM→Go 序列下 previous 为空默认而不填充，模板与端点错配无用例捕获，见 t0130_test_f0006。
- AC-0002：TICK-VALID，re_verified。`VlmClientTest.kt:104-121` 双请求断言同 session 稳定、UA 与 reasoning_effort，198-212 行非 flash 无 reasoning；`VlmProbeTest.kt:159-179` 探测正例断言 session 与 reasoning。
- AC-0003：TICK-VALID，re_verified。`VlmClientTest.kt:124-138` CUSTOM 无 session/reasoning 且保留 UA，141-167 行 DeepSeek 官方同断言，170-196 行 CUSTOM+Go URL 正例；探测侧 `VlmProbeTest.kt:181-196`。
- AC-0004：TICK-VALID，re_verified。`MultiVlmProfileTest.kt:45-80` Go 全量往返加 legacy 的 template/model/baseUrl/apiKey/id/displayName 全字段保留与未知模板回落，140-171 行加密备份往返经同一 encode 层。
- AC-0005：TICK-VALID，re_verified。`MultiVlmProfileTest.kt:57-58` 断言序列化含 OPENCODE_GO 与 hy4-flash 并全量往返；`ReadinessCheckupTest.kt:394-397` 经 Collector→Diagnostics 断言摘要含 provider 标签与模型名。

coverage = 5 / 5

verdict: FAIL

## Round 3 (2026-12-09T22:01:15+08:00)

reviewed_scope: 3e921c75089c26dc

## Findings

无新增 finding。

## 结论

- 前轮 finding 复核：t0130_test_f0006 已消除——生产 `src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:298-314` 改为基线跟踪（字段为空或等于上次自动填充/打开基线时覆盖，CUSTOM 空默认分支在 304-305、312-313 行把当前值记为新基线，打开编辑器时在 1321-1322 行以回填值初始化基线）；测试 `src/app/src/test/java/com/aiou/agent/ui/MultiVlmSettingsUiTest.kt:407-424` 不清空字段走 DeepSeek→CUSTOM→Go 并断言两字段均覆盖为 Go 默认（Round 2 生产代码在该序列下明确不填充，此断言可区分修复前后，非假绿），425-433 行断言用户自填 base URL 不被直切覆盖，445-464 行断言编辑已有 Go 配置切 DeepSeek 时填充；t0130_test_f0007 已消除——`src/app/src/test/java/com/aiou/agent/agent/MultiVlmProfileTest.kt:36-42` 仅保留三预设 URL/模型精确钉死，https 前缀凑数行已删除（全文件无 `startsWith("https://")` 残留），无内置密钥证据为枚举无密钥字段加 UI 密钥框为空（`MultiVlmSettingsUiTest.kt:404`）；f0001/f0005 的残留即 f0006/f0007，随之关闭。独立复跑定向五类测试（VlmClient/VlmProbe/MultiVlmProfile/MultiVlmSettingsUi/ReadinessCheckup）共 55 用例，0 失败 0 跳过。
- 改测方向复核：本轮改测均为加强——UI 用例新增 CUSTOM 中转腿、用户自填保留与编辑已有配置腿；删除 https 行是去除被精确断言完全包含的冗余断言，AC 证据不减。无迁就实现的改测。危险模式扫描新增行无恒真断言、删/反转 expect、注释断言、skip/only、类型抑制、timeout/重试放大、条件跳过弱化断言；mock 边界仍为 OkHttp 拦截器、本地回环服务端与 Robolectric 真实 Activity，合规。
- 本轮新发现：0 条
- 未进表的提示：Go→CUSTOM→DeepSeek 镜像腿未显式成例（与已测 DeepSeek→CUSTOM→Go 共用同一 CUSTOM 基线捕获与填充路径，另有编辑已有 Go 配置直切 DeepSeek 腿），属可选覆盖扩展；用户先自填字段、再经 CUSTOM 中转切换预设时的保留语义 AC 未定义，如需钉死语义可另补用例。readiness 摘要仍只断言 CUSTOM 标签（`src/app/src/test/java/com/aiou/agent/ui/ReadinessCheckupTest.kt:394-397`），Go 标签呈现为既有可选扩展。
- 总体判断：f0006、f0007 真修，全部 AC 打勾有可信测试支撑，无未解决 critical/important，判 PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`MultiVlmSettingsUiTest.kt:390-466` 经真实 Activity 断言默认 DeepSeek 填充、DeepSeek→CUSTOM→Go 双字段覆盖、用户自填保留、存盘模板与编辑已有配置切换填充，密钥框为空见 404 行。
- AC-0002：TICK-VALID，re_verified。`VlmClientTest.kt:104-121` 双请求断言同 session 稳定、User-Agent 与 `reasoning_effort:"no_think"`，199-212 行非 flash 无 reasoning；`VlmProbeTest.kt:160-179` 探测正例断言 session 与 reasoning。
- AC-0003：TICK-VALID，re_verified。`VlmClientTest.kt:124-138` CUSTOM 无 session/reasoning 且保留 UA，141-167 行 DeepSeek 官方同断言，170-196 行 CUSTOM+Go URL 正例；探测侧 `VlmProbeTest.kt:182-196`。
- AC-0004：TICK-VALID，re_verified。`MultiVlmProfileTest.kt:45-79` Go 全量往返加 legacy 的 template/model/baseUrl/apiKey/id/displayName 全字段保留与未知模板回落，140-171 行加密备份往返经同一 encode 层。
- AC-0005：TICK-VALID，re_verified。`MultiVlmProfileTest.kt:56-57` 断言序列化含 OPENCODE_GO 与 hy4-flash 并全量往返；`ReadinessCheckupTest.kt:394-397` 经 Collector→Diagnostics 断言摘要含 provider 标签与模型名。

coverage = 5 / 5

verdict: PASS

## Round 4 (2026-12-09T22:10:05+08:00)

reviewed_scope: 9592b8da01addf86

## Findings

无新增 finding。

## 结论

- 前轮 finding 复核：本轴 Round 3 已 PASS 且无未闭 finding。代码轴 Round 3 的 t0130_code_f0008 已有对应回归用例——新增 `src/app/src/test/java/com/aiou/agent/ui/MultiVlmSettingsUiTest.kt:469-500` 以 OPENCODE_GO 模板加自定义端点 `https://my-go.example.com/v1` 与模型 `my-go-model` 经真实 `LocalAgentStore` 落盘、再从初始 DeepSeek 位点打开编辑器并 idle 后精确断言两字段不变，与代码 Round 3 以同一 fixture 探针复现的打开覆写场景同形；Round 3 生产逻辑（打开时把已存值整体记基线且无程序化选中守卫）在该回调下会把字段刷为 Go 默认值，故该用例可区分修复前后、非假绿。独立复跑定向五类测试（VlmClient/VlmProbe/MultiVlmProfile/MultiVlmSettingsUi/ReadinessCheckup）共 56 用例，0 失败 0 跳过，较 Round 3 的 55 例新增即此回归用例（11 个 UI 用例含之）。当前 scope 与本轮 prompt 指纹一致。
- 改测方向复核：本轮仅新增上述回归用例，未修改既有断言，无「迁就实现」的改测。危险模式扫描新增行：打开后 `487-490` 行 idle 与短睡循环只是多轮冲刷主线程回调，终断言为无条件精确 `assertEquals`（491-498 行），不弱化、不掩盖失败；无恒真断言、删/反转 expect、注释断言、skip/only、类型抑制、timeout/重试放大、条件跳过弱化断言；mock 边界仍为 OkHttp 拦截器、本地回环服务端与 Robolectric 真实 Activity，种子数据走真实存储路径，合规。
- 本轮新发现：0 条
- 未进表的提示：用户自填值经 CUSTOM 中转再切预设的保留、与打开已存自定义配置后显式切换预设的保留两腿未显式成例（既有断言覆盖直切自填保留 `427-434`、经 CUSTOM 中转覆盖默认填充 `407-425`、打开自定义配置不覆写 `469-500`，均为相邻腿；AC-0001 未明文钉死该保留语义），属可选覆盖扩展。readiness 摘要仍只断言 CUSTOM 标签（`src/app/src/test/java/com/aiou/agent/ui/ReadinessCheckupTest.kt:394-397`），Go 标签呈现为既有可选扩展。
- 总体判断：新增回归用例真实可信，全部 AC 打勾有可信测试支撑，无未解决 critical/important，判 PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`MultiVlmSettingsUiTest.kt:390-500` 经真实 Activity 断言默认 DeepSeek 填充与密钥留空、DeepSeek→CUSTOM→Go 双字段覆盖、用户自填直切保留、存盘模板与编辑默认配置切换填充、`469-500` 行打开已存自定义 Go 配置字段不覆写；复跑 11 个 UI 用例全绿含新增回归。
- AC-0002：TICK-VALID，re_verified。`VlmClientTest.kt:104-121` 双请求断言同 session 稳定、User-Agent 与 `reasoning_effort:"no_think"`，199-212 行非 flash 无 reasoning；`VlmProbeTest.kt:160-179` 探测正例断言 session 与 reasoning。
- AC-0003：TICK-VALID，re_verified。`VlmClientTest.kt:124-138` CUSTOM 无 session/reasoning 且保留 UA，141-167 行 DeepSeek 官方同断言，170-196 行 CUSTOM+Go URL 正例；探测侧 `VlmProbeTest.kt:182-196`。
- AC-0004：TICK-VALID，re_verified。`MultiVlmProfileTest.kt:45-79` Go 全量往返加 legacy 的 template/model/baseUrl/apiKey/id/displayName 全字段保留与未知模板回落，140-171 行加密备份往返经同一 encode 层。
- AC-0005：TICK-VALID，re_verified。`MultiVlmProfileTest.kt:56-57` 断言序列化含 OPENCODE_GO 与 hy4-flash 并全量往返；`ReadinessCheckupTest.kt:394-397` 经 Collector→Diagnostics 断言摘要含 provider 标签与模型名。

coverage = 5 / 5

verdict: PASS
