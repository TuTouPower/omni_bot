# Task review t0143（reviewer_focus: 测试）

- task：`t0143_vlm_coordinate_clamp_page_cycle`
- spec：`docs/tasks/t0143_vlm_coordinate_clamp_page_cycle/task.md`
- diff_anchor：`6fa3bb4064464d61352843b295e5127e4f37fe8e`
- target：`git diff 6fa3bb4064464d61352843b295e5127e4f37fe8e`
- round：1
- reviewed_at：2026-12-10T21:03:17+08:00

reviewed_scope: aaf4fab204b1a985

## Findings

### t0143_test_f0001 - semantic_actions 兜底坐标越界分支零测试

- 严重度：important
- 锚点：AC-0001
- 位置：`src/app/src/main/java/com/aiou/agent/agent/semantic_actions.kt:284-292`；`src/app/src/test/java/com/aiou/agent/agent/VlmProtocolTest.kt:170-203`
- 问题：契约区范围明列 `semantic_actions` 兜底坐标为坐标入口之一，生产代码在 `resolvePointTarget` 新增越界返回 `COORDINATE_OUT_OF_RANGE` 的独立分支；全仓测试中该错误码仅 `VlmProtocolTest` 经 `ActionParser` 断言，无一例构造未命中目标 + 越界兜底坐标直达 `SemanticActionResolver.resolve`（如 `TapElement("@9",1200,100)` 配未命中 toolbox）断言 `SemanticResolution.Failed` 及错误码。该分支删除或改回截断后现有套件仍绿。`ActionParser` 的 `tap_element` 用例只覆盖解析层同名入口，未触达解析器兜底分支。
- 建议：补 resolver 直构用例：目标未命中、兜底坐标越界（正溢出与负值各一）断言 `Failed` + `COORDINATE_OUT_OF_RANGE`；并补合法兜底对照（既有 `HarnessSemanticActionsTest` 合法兜底用例可复用作夹具）。

### t0143_test_f0002 - 循环熔断仅账本单测，未验证运行时终止与回执证据

- 严重度：important
- 锚点：AC-0002
- 位置：`src/app/src/test/java/com/aiou/agent/agent/coordinate_cycle_thin_gate_test.kt:11-43`；`src/app/src/main/java/com/aiou/agent/agent/agent_observation_runtime.kt:235-252`
- 问题：账本三例均直调 `recordPageSignature("sig-home"/"sig-list")`（默认 `madeProgress=false`），未驱动 `LocalAgentRuntime.run` → `recordReadback` → `checkStagnation` 生产链。AC-0002 要求的「任务被熔断终止且回执含复现证据」无任何断言：无 `STATUS_STOPPED_STUCK`、无 `blockedReason` 含签名序列/次数、无步数断言。真实签名源为 `postIndexed?.contentSignature() ?: "$postPackage:${newer.digest}"`（`agent_observation_runtime.kt:235-238`，签名内容见 `observation_models.kt:110-111` 的包名+格式化元素行），其跨页稳定性/差异性与 `pendingStepAddedNotes` 驱动的 `madeProgress` 门均未被合成 `IndexedObservation` 交替序列透传验证；字面签名单测掩盖该衔接。另生产回执文案仅泛述窗口步数（`agent_observation_runtime.kt:249`），无签名序列与次数可断言，缺测同时掩盖该差距。
- 建议：新增运行时级用例：\_fake observer 按步返回首页/列表交替的 `IndexedObservation`、decider 持续给可执行动作，断言达阈值后 `STATUS_STOPPED_STUCK` 且 `blockedReason` 含两签名及复现次数（若回执契约保留该要求），且熔断后 actuator 不再下发；滚动序列同走运行时断言不触发。

### t0143_test_f0003 - 薄帧层级断言被新包规则混淆，删薄帧升级仍绿

- 严重度：important
- 锚点：AC-0003
- 位置：`src/app/src/test/java/com/aiou/agent/agent/coordinate_cycle_thin_gate_test.kt:143-180`；`src/app/src/main/java/com/aiou/agent/agent/agent_observation_runtime.kt:62,77-81`；`src/app/src/main/java/com/aiou/agent/agent/observation_triage.kt:31`
- 问题：两例首步 `buildObservation` 时 `visitedPackages` 为空，`enteredNewPkg=true`，`ObservationTriage.selectTier` 已因 `enteredNewPackage` 返回 `STRUCTURE_AND_IMAGE`；薄帧升级条件要求 `selectedTier == STRUCTURE_ONLY`，在该夹具下恒不成立。删除薄帧升级逻辑（`agent_observation_runtime.kt:77-81`）后两例的层级断言仍通过，仅 `thinTextFrame` 标志断言仍绿——测试实际只验证标志位，未隔离验证「薄帧强制升层」这一被测行为的因果。
- 建议：预热已访问包（如先跑一步正常帧或在夹具中令包已访问）使基线层级为 `STRUCTURE_ONLY`，再喂薄帧断言升至 `STRUCTURE_AND_IMAGE`；同夹具加非薄帧对照组断言保持 `STRUCTURE_ONLY`，确保删升级逻辑即红。

### t0143_test_f0004 - 薄帧「复帧稳定/持续收尾」由假 decider 脚本驱动，非生产语义

- 严重度：important
- 锚点：AC-0003
- 位置：`src/app/src/test/java/com/aiou/agent/agent/coordinate_cycle_thin_gate_test.kt:68-82,143-180`；`src/app/src/main/java/com/aiou/agent/agent/local_agent_runtime.kt:119-122`
- 问题：生产实现明确不等待复帧、薄帧首步即交付 decider（`local_agent_runtime.kt:119-122` 注释自述），测试亦然：首例仅断言首 obs 的 `thinTextFrame`/层级与 `calls=2`，未断言第二 obs 已非薄帧、未断言 decider 在稳定前未被调用猜点；「复帧稳定后正常决策」无证据。持续薄帧例的收尾来自脚本第二步的 `Finish(BLOCKED)`（假 decider 自行结束），非运行时停滞语义在持续薄帧下收尾——decider 若持续给 Tap，测试脚本耗尽即抛错而非验证生产收尾。两例确经 `LocalAgentRuntime.run` → `buildObservation` 触达生产层级计算（此点可信），但未验证 AC-0003 后两分句。
- 建议：持续薄帧例改由 decider 无限给动作、断言运行时按停滞阈值以 `STATUS_STOPPED_STUCK` 收尾且步数有界；复帧例逐 obs 断言序列（薄帧未交付猜点或已升层、复帧后 `thinTextFrame=false` 再决策），与最终契约口径一致后锁定。

### t0143_test_f0005 - 坐标参数化残余：swipe 仅测 x2、链数组与多数入口缺 action 为空断言

- 严重度：minor
- 锚点：AC-0001
- 位置：`src/app/src/test/java/com/aiou/agent/agent/VlmProtocolTest.kt:170-203`
- 问题：参数化经真实 `ActionParser.parse` 路径且逐入口断言typed错误码、含像素口径 `y=1638` 与贴边 `Tap(0,1000)` 对照，此主干可信；残余缺口：swipe 仅 `x2=1200` 一坐标，`x1/y1/y2` 越界与负值、别名键（`start_x` 等）、`actions` 链数组中段越界未测；`long_press/type/swipe/tap_element/negative` 多数只断言错误码未断言 `action==null`（`pixelTap` 与替换用例已断言）；贴边合法仅 tap 一例。共享 `parseCoord` 循环与既有合法用例使风险有限，属覆盖扩展。
- 建议：swipe 参数化补四坐标各一越界、链数组中段越界断言整链拒绝；各入口补 `assertNull(action)`；贴边合法至少 tap 外再抽一入口。

### t0143_test_f0006 - 账本同页/淘汰子断言未达判定长度，不证明其命名语义

- 严重度：minor
- 锚点：AC-0002
- 位置：`src/app/src/test/java/com/aiou/agent/agent/coordinate_cycle_thin_gate_test.kt:23-43`
- 问题：同页例仅重复 4 次，未达交替模式长度 6，`tail.size==6` 不满足即假，测不到 `tail[0]!=tail[1]` 守卫；淘汰例在 8 个相异签名后重复 `sig-1` 两次拼尾部亦不可能成 ABABAB，窗口无限大时同样通过，证不了「旧签名已淘汰」。相异滚动不触发循环本身已由前 8 步断言覆盖，此为子语义证据虚标。
- 建议：同页重复满 6+ 步断言不触发；淘汰例构造跨窗口 ABABAB 交替（间隔填充步使首 AB 落窗外）断言不触发，并与窗内密度对照。

## 结论

- 改测方向复核：无迁就实现。唯一既有测试改动为 `VlmProtocolTest` 旧截断用例整体替换，`VlmProtocolTest.kt:156-157` 记明新语义理由，保留 `frameSeq/thought` 断言，预期由截断值改为 `assertNull(action)` + typed 错误码（加强非弱化）；其余既有测试文件零改删，与 AC-0004 声明的改动面相符。危险模式扫描（恒真/删断言/注释断言/skip/only/阈值放宽/mock 被测逻辑）无命中；薄帧与坐标用例的 fake 均为系统边界（decider/observer/actuator/frames），未 mock 被测类内部函数——问题在断言隔离与覆盖面而非 mock 边界本身。
- 已独立静态核实（未跑 gradle）：坐标解析层 `tap/tap_element/long_press/type/swipe(x2)` 经生产 `ActionParser` 断言 `COORDINATE_OUT_OF_RANGE`、像素口径与负值、贴边合法 `Tap(0,1000)`；账本 ABABAB 交替判定与相异滚动不触发；薄帧两例经 `LocalAgentRuntime.run` 真触达 `buildObservation` 且 `thinTextFrame` 与执行链可达。
- 本轮新发现：6 条（important 4、minor 2）
- 未进表的提示：无
- 总体判断：AC-0002 运行时熔断/回执与 AC-0003 薄帧升层因果、复帧稳定与持续收尾均无可信测试支撑，AC-0001 的 semantic_actions 兜底入口零测试，FAIL。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VOID，re_verified。解析层 typed 拒绝与贴边合法已静态查证，但契约所列 semantic_actions 兜底分支零测试（f0001）
- AC-0002：TICK-VOID，re_verified。仅账本字面签名单测，无运行时熔断终止与回执证据断言，recordReadback 衔接未验证（f0002）
- AC-0003：TICK-VOID，re_verified。薄帧层级断言被 enteredNewPackage 混淆且稳定复帧/持续收尾由假脚本驱动（f0003、f0004）
- AC-0004：TICK-VALID，trust_prior。静态 diff 确认仅一例整体替换、其余套件未改删；通过与否依赖实施侧全量门禁结论，审查未自跑 gradle

coverage = 3 / 4

verdict: FAIL

## Round 2 (2026-12-10T21:15:15+08:00)

reviewed_scope: a09341eb20780686

### 前轮复核

- t0143_test_f0001：已消除。`src/app/src/test/java/com/aiou/agent/agent/coordinate_cycle_thin_gate_test.kt:304-333` 直构 `TapElement("@9",1200,100)` 与负值 `(-5,100)` 配未命中 toolbox，断言 `Failed` + `COORDINATE_OUT_OF_RANGE`；合法兜底对照 `(100,200)` 解析为 `Tap(100,200)`；命中目标加越界兜底断言前置拒绝（拒绝在 `resolveTarget` 前，见 `src/app/src/main/java/com/aiou/agent/agent/semantic_actions.kt:273-283`）。用例经生产 `SemanticActionResolver.resolve` 真实触达，伪 toolbox 仅在系统边界提供目标解析返回值，未 mock 被测逻辑。
- t0143_test_f0002：主干已消除，滚动对照残余见 f0007。`runtime terminates on alternating page cycle with evidence`（`coordinate_cycle_thin_gate_test.kt:247-273`）经 `FlipObserver`/`FlipActuator` 真驱动 `LocalAgentRuntime.run` → `recordReadback` 记录 `postIndexed.contentSignature()`（`src/app/src/main/java/com/aiou/agent/agent/agent_observation_runtime.kt:237-240`）→ `checkStagnation` 前置熔断（同文件 `:250-254`）；断言 `STATUS_STOPPED_STUCK`、回执含两页签名标题与 `×3` 计数（证据生成见 `src/app/src/main/java/com/aiou/agent/agent/step_memory_ledger.kt:169-170`）、actuator 恰 6 步下发，签名经 `contentSignature()`（`src/app/src/main/java/com/aiou/agent/agent/observation_models.kt:110-111`）而非字面账本直调。
- t0143_test_f0003：已消除。`thin tier upgrade is isolated from entered-new-package`（`coordinate_cycle_thin_gate_test.kt:275-301`）在 `buildWith` 中预置 `visitedPackages`（`:279`）使 `enteredNewPackage=false`，薄帧 4 元素断言升 `STRUCTURE_AND_IMAGE`，同夹具非薄帧 6 元素对照断言 `thinTextFrame=false` 且保持 `STRUCTURE_ONLY`；删除薄帧升级（`agent_observation_runtime.kt:79-83`）薄帧层级断言必红，混淆已隔离。
- t0143_test_f0004：主干已消除，复帧第二观察残余见 f0008。持续薄帧例改由无限 `AlwaysTapDecider` 驱动（`coordinate_cycle_thin_gate_test.kt:176-221`），断言 `STATUS_STOPPED_STUCK` 且下发有界 `1..3`，终止只能来自生产停滞路径（`stuckThreshold=3`）而非脚本 `Finish`；删停滞收尾将以步数上限终态红。复帧用例 `calls=2` 加 `STATUS_FINISHED` 证第二步正常帧决策已执行，但未逐观察断言。
- t0143_test_f0005：主干已消除，残余见 f0009。swipe 四坐标越界齐备（`x2` 见 `VlmProtocolTest.kt:187-191`，`x1/y1/y2` 见 `:231-248`）、别名 `start_x` 越界（`:249-251`）、链数组越界整单拒绝且 `actions` 为空（`:254-266`）、各主入口 `action==null`（`:203-208`）、贴边合法第二入口 `long_press(0,1000)`（`:268-279`）。
- t0143_test_f0006：同页已消除，淘汰命名残余见 f0010。同页重复满 8 次（`coordinate_cycle_thin_gate_test.kt:23-30`）已超模式长 6，删 `tail[0]!=tail[1]` 守卫必红；跨窗重组构造（`:46-60`）断言填充间隔后 stale 部分交替不触发、窗内重组满 `ABABAB` 触发且证据含 `×3`。

### 本轮新发现

#### t0143_test_f0007 - 正常滚动不触发熔断仍仅账本层对照

- 严重度：minor
- 锚点：AC-0002
- 位置：`src/app/src/test/java/com/aiou/agent/agent/coordinate_cycle_thin_gate_test.kt:32-43`
- 问题：持续变化签名不触发仅对字面签名做账本断言，无运行时级滚动序列对照。运行时交替用例已证签名生成、记录与判定衔接，账本例已证相异签名逻辑，组合覆盖成立，故为覆盖扩展而非阻断项。
- 建议：可选补 observer 逐页返回新签名的运行时用例，断言跑满步数仍不熔断。

#### t0143_test_f0008 - 复帧稳定的第二观察未逐项断言

- 严重度：minor
- 锚点：AC-0003
- 位置：`src/app/src/test/java/com/aiou/agent/agent/coordinate_cycle_thin_gate_test.kt:160-174`
- 问题：薄帧用例仅断言首观察 `thinTextFrame`/升层与 `calls=2`、`STATUS_FINISHED`，未断言第二观察已非薄帧。若薄帧标志粘滞，第二观察误标仍可绿（终态不受影响），该子句内部证据不完整。
- 建议：补断言第二观察 `thinTextFrame=false`（及层级回落口径）。

#### t0143_test_f0009 - swipe 子坐标断言与别名/链位置残余缺口

- 严重度：minor
- 锚点：AC-0001
- 位置：`src/app/src/test/java/com/aiou/agent/agent/VlmProtocolTest.kt:231-252`；`src/app/src/test/java/com/aiou/agent/agent/VlmProtocolTest.kt:254-266`
- 问题：`x1/y1/y2` 与别名用例仅断言错误码，未逐项断言 `action==null`（主用例 `x2` 已断言）；别名仅 `start_x` 越界一例，其余别名键未逐一以越界值证；链用例为 2 步数组第二步越界，非 3 步中段越界。解析包装在 `wireError` 时动作恒为空（`src/app/src/main/java/com/aiou/agent/agent/vlm_protocol.kt:394-398,499-503`）且共用同一判界循环，主干可信，属覆盖扩展。
- 建议：子例补 `assertNull(action)`，别名再抽一例，链用例改 3 步中段越界。

#### t0143_test_f0010 - 窗口淘汰命名未隔离窗口裁剪机制本身

- 严重度：minor
- 锚点：AC-0002
- 位置：`src/app/src/test/java/com/aiou/agent/agent/coordinate_cycle_thin_gate_test.kt:32-60`；`src/app/src/main/java/com/aiou/agent/agent/step_memory_ledger.kt:160-161`
- 问题：判定仅取尾 6 签名，窗口上限 8 的裁剪对尾 6 无可观察影响，两例在无限队列下同样通过，未隔离证明裁剪机制；已证可观察语义为填充间隔后 stale 部分交替不与新交替累计触发、须尾部重组满六步，命名 `expire` 超出证据范围。
- 建议：测试命名/注释与尾部模式语义对齐即可，无需为不可观察机制强行构造判别例。

### 结论

- 改测方向复核：无迁就实现。本轮新增断言均为加强（运行时恰 6 步与回执证据、隔离对照组、resolver 四态、浮点形态拒绝）；既有截断用例整体替换仍记明理由（`VlmProtocolTest.kt:156-157`）。危险模式扫描无命中（无跳过/独占、恒真断言、注释断言、删断言或阈值掩盖；`coordinate_cycle_thin_gate_test.kt:27` 的 `sig-only` 为签名标签，误报已排除）。
- 本轮新发现：4 条（minor 4，无 critical / important）
- 未进表的提示：持续薄帧下发断言 `1..3` 为有界收尾口径，实际由 `stuckThreshold=3` 停滞路径定格，删该路径必红，不属弱化掩盖。
- 总体判断：前轮 4 条 important 主干均经生产链真实修复，残余为覆盖扩展级 minor，PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。全坐标入口（含 semantic resolver 直构兜底）经生产解析断言类型化拒绝与零动作，贴边合法含 tap 与 long_press 两入口，静态查证断言成立（审查未跑 gradle）
- AC-0002：TICK-VALID，re_verified。运行时交替序列 6 步被熔断且回执含两签名与 ×3 证据；同页 8 次与相异滚动签名不触发均有断言，滚动运行时对照残余见 f0007（minor）
- AC-0003：TICK-VALID，re_verified。隔离用例证薄帧升层因果非新包规则混淆；持续薄帧由无限动作 decider 下停滞终止且步数有界；复帧后正常决策完成，第二观察断言残余见 f0008（minor）
- AC-0004：TICK-VALID，trust_prior。静态 diff 确认测试改动限于明示截断语义替换与新增 t0143 用例，其余套件未改删；全量通过依赖实施侧 test_cmd exit 0 结论，审查未自跑

coverage = 3 / 4

verdict: PASS

## Round 3 (2026-12-10T21:22:12+08:00)

reviewed_scope: c1c293cb5460bcd9

### 前轮复核

- t0143_test_f0007：已消除。新增运行时滚动对照 `runtime scrolling distinct pages does not cycle`（`src/app/src/test/java/com/aiou/agent/agent/coordinate_cycle_thin_gate_test.kt:178-194`）经 `thinRuntime`（`:134-158`）的 `LocalAgentRuntime.run` 生产入口驱动，`SequenceObserver`（`:74-83`）逐次返回相异页面，两步 Tap 回读记录相异签名后第三步正常 `Finish`，断言 `STATUS_FINISHED`、actuator 恰 2 步、decider 调用 3 次（`:191-193`），全程经 `buildObservation`（`src/app/src/main/java/com/aiou/agent/agent/agent_observation_runtime.kt:47`）→ `waitAndCheckStuck` 回读（`:186`）→ `recordReadback` 记录签名（`:237-240`）→ `checkStagnation`（`:250-254`），非账本直调。长度维度由账本八相异签名例（`coordinate_cycle_thin_gate_test.kt:33-36`）互补；运行时仅两步回读对模式长 6 的 discriminating power 限于入口级误杀守卫，此残余属可选扩展，见未进表提示。
- t0143_test_f0008：已消除。薄帧复帧用例补第二观察断言 `assertFalse(decider.observations[1].thinTextFrame)`（`coordinate_cycle_thin_gate_test.kt:169`），与首观察 `thinTextFrame=true`（`:168`）成对；薄帧标志由元素数逐次计算（`src/app/src/main/java/com/aiou/agent/agent/agent_observation_runtime.kt:65`），粘滞标志变异必红。
- t0143_test_f0009：主干已消除。swipe 子坐标 `action==null` 补齐：`x1/y1/y2`（`src/app/src/test/java/com/aiou/agent/agent/VlmProtocolTest.kt:239,242,245`）与既有 `x2`（`:205`）；链数组改三步中段越界，断言错误码、`action==null`、`actions` 为空（`:257-269`，越界位于第二步 `:262`）。别名层面：越界经 `start_x`（断言 null，`:250`）与 `end_y`（`:251-253`）两键验证，四坐标槽共用同一判界循环（`src/app/src/main/java/com/aiou/agent/agent/vlm_protocol.kt:768-774,843-857`）；`start_y/end_x/from_x/from_y/to_x/to_y` 的合法解析逐键由既有例断言精确 `Swipe` 值（`VlmProtocolTest.kt:664-684`）。字面残余：`end_y` 例未补 `assertNull(action)`，且别名越界未逐键全测——前者由 `wireError` 包装保证动作缺省为空（`vlm_protocol.kt:394-401`）且错误码本身只经该拒绝分支产生，后者无独立失败路径，两者均记未进表提示，不另立 finding。
- t0143_test_f0010：修不彻底（命名残余升为 f0011）。尾六可观察构造本身正确：填充间隔后 stale 部分交替不触发、窗内重组满 ABABAB 触发且证据含 `×3`（`coordinate_cycle_thin_gate_test.kt:46-60`）。但命名/注释仍称淘汰机制：`old signatures expire`（`:33`）、「窗口外旧签名已淘汰」（`:37`）、`after expiry window`（`:46`）、「使首轮 AB 落出窗口」（`:50`）；生产判定只取尾 6（`src/app/src/main/java/com/aiou/agent/agent/step_memory_ledger.kt:161-166`），窗口 8 裁剪（`:160`，常量 `:289-290`）对该判定无可观察影响，两例在无限队列下同样通过，命名仍超出证据范围。

### 本轮新发现

#### t0143_test_f0011 - 窗口淘汰命名未与尾六可观察语义对齐

- 严重度：minor
- 锚点：AC-0002
- 位置：`src/app/src/test/java/com/aiou/agent/agent/coordinate_cycle_thin_gate_test.kt:33,37,46,50`；`src/app/src/main/java/com/aiou/agent/agent/step_memory_ledger.kt:160-161`
- 问题：Round 2 f0010 建议命名/注释与尾部模式语义对齐，本轮构造已证明「stale 部分交替不累计、须尾部重组满六步」，但测试名与注释仍把该行为归因于窗口淘汰/过期（`expire`、`落出窗口`）。判定仅消费尾部 6 签名，窗口上限裁剪不可观察，现有断言无法隔离证明淘汰机制，命名虚标与 f0010 原样残留。
- 建议：改名/注释为尾部六步语义（如 `tail alternation needs full six-step tail`、注释「尾部六步之外部分不参与判定」），不需为不可观察机制构造判别例。

### 结论

- 改测方向复核：无迁就实现。本轮新增/强化断言均为加强（运行时滚动精确计数、复帧第二观察 `assertFalse`、swipe 子坐标与别名 `assertNull`、链三步中段越界整单拒绝）；未见删断言、反转断言或把期望改成实现输出。危险模式扫描无命中：测试目录无 skip/only/恒真断言/注释断言/静默错误指令（`coordinate_cycle_thin_gate_test.kt:27` 的 `sig-only` 为签名标签，非独占运行标记）。
- 本轮新发现：1 条（minor 1，无 critical / important）
- 未进表的提示：`VlmProtocolTest.kt:253` 的 `end_y` 别名例缺 `assertNull(action)` 字面断言（`wireError` 包装保证动作缺省为空，`vlm_protocol.kt:394-401`，同函数其余子例已断言）；别名越界未逐键全测（`start_y/end_x/from_*`/`to_*` 仅合法路径逐键，`VlmProtocolTest.kt:664-684`，与越界两例共用 `parseCoord` 循环 `vlm_protocol.kt:843-857`）。可选补齐，均不阻断。运行时滚动例仅两步回读（`coordinate_cycle_thin_gate_test.kt:178-194`），长序列不触发由账本八相异例（`:33-36`）互补。
- 总体判断：前轮 important 已于 Round 2 经生产链消除；Round 3 四项处置中 f0007、f0008 已消除，f0009 主干消除，f0010 仅命名残余 minor。AC-0001～AC-0004 打勾均有测试支撑，PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。全坐标入口经生产 `ActionParser` 断言类型化拒绝（`VlmProtocolTest.kt:170-209`），swipe 四坐标（`:187-205,237-245`）、别名 `start_x/end_y` 越界与余键合法逐键（`:246-253,664-684`）、链三步中段越界整单拒绝（`:257-269`）、`semantic_actions` 兜底直构（`coordinate_cycle_thin_gate_test.kt:323-353`）、贴边合法含 tap 与 long_press（`VlmProtocolTest.kt:201-202,271-282`），静态查证断言成立（审查未跑 gradle）
- AC-0002：TICK-VALID，re_verified。运行时交替序列六步熔断且回执含两签名与 `×3` 证据、actuator 恰 6 步（`coordinate_cycle_thin_gate_test.kt:267-293`）；运行时相异滚动两步后正常完成不触发（`:178-194`），同页 8 次、八相异与尾六重组均有断言（`:23-60`）；淘汰命名残余为 f0011（minor）
- AC-0003：TICK-VALID，re_verified。隔离用例证薄帧升层因果（`coordinate_cycle_thin_gate_test.kt:295-321`）；复帧第二观察非薄帧断言补齐（`:168-169`）；持续薄帧由无限动作 decider 下停滞终止且下发有界（`:213-241`），静态查证成立（审查未跑 gradle）
- AC-0004：TICK-VALID，trust_prior。静态 diff 确认测试改动限于明示截断语义整体替换（`VlmProtocolTest.kt:156-157` 记明理由）与新增 t0143 用例，其余套件未改删；全量通过依赖实施侧 test_cmd exit 0 结论，审查未自跑

coverage = 3 / 4

verdict: PASS

## Round 4 (2026-12-10T21:26:45+08:00)

reviewed_scope: 594957766ff28915

### 前轮复核

- t0143_test_f0011：修不彻底（命名残余升为 f0012）。已改部分：第二个尾部用例函数名已为尾部语义 `tail alternation does not trigger until reformed in last six`（`src/app/src/test/java/com/aiou/agent/agent/coordinate_cycle_thin_gate_test.kt:46`），注释「尾部六步之外旧签名不计数」（`:37`）、「间隔填充使首轮 AB 不在尾部六步内」（`:50`）已清除淘汰/落出窗口表述。残余：首例函数名仍为 `signatures outside tail six expire`（`:33`），以 `expire` 表述尾六外签名；「窗口内尚未满六步模式」（`:51`）与断言信息「窗内重新形成 ABABAB 应判定」（`:57`）仍用窗口泛称。生产判定只取尾 6（`src/app/src/main/java/com/aiou/agent/agent/step_memory_ledger.kt:161-166`），窗口 8 裁剪（`:160`）对该判定无可观察影响，命名仍超出证据范围。构造本身仍成立：填充间隔后首轮 AB 不在尾六、窗内重组满六步才触发且证据含 `×3`（`:48-59`），八相异加 `sig-1` 复现与空签名不触发（`:35-42`）。
- t0143_test_f0001：未被改名波及，保持消除。`semantic fallback out-of-range rejected before resolution`（`coordinate_cycle_thin_gate_test.kt:323-353`）仍断言未命中正溢出与负值、合法兜底、命中目标越界四态的 `Failed` 与 `COORDINATE_OUT_OF_RANGE`。
- t0143_test_f0002：未被改名波及，保持消除。运行时交替用例（`coordinate_cycle_thin_gate_test.kt:267-293`）仍断言 `STATUS_STOPPED_STUCK`、回执含两页签名与 `×3`、actuator 恰 6 步。
- t0143_test_f0003：未被改名波及，保持消除。`thin tier upgrade is isolated from entered-new-package`（`coordinate_cycle_thin_gate_test.kt:295-321`）仍预置已访问包（`:299`），薄帧升截图层与非薄帧对照 `STRUCTURE_ONLY` 成对断言。
- t0143_test_f0004：未被改名波及，保持消除。持续薄帧由无限动作 decider 驱动断言停滞终止与下发有界（`coordinate_cycle_thin_gate_test.kt:213-241`）；复帧正常决策链仍在（`:160-175`）。
- t0143_test_f0005：未被改名波及，保持消除。全入口坐标参数化（`src/app/src/test/java/com/aiou/agent/agent/VlmProtocolTest.kt:170-209`）与浮点判界（`:213-229`）的类型化拒绝、`action==null`、贴边合法对照仍完整。
- t0143_test_f0006：未被改名波及，保持消除。同页重复满 8 次不触发（`coordinate_cycle_thin_gate_test.kt:23-30`，超模式长 6）；尾部重组构造（`:45-60`）断言未变，命名残余单独归 f0012。
- t0143_test_f0007：未被改名波及，保持消除。运行时相异滚动（`coordinate_cycle_thin_gate_test.kt:177-194`）仍断言正常 `STATUS_FINISHED`、actuator 恰 2 步、decider 调用 3 次。
- t0143_test_f0008：未被改名波及，保持消除。复帧第二观察 `assertFalse(...thinTextFrame)` 仍在（`coordinate_cycle_thin_gate_test.kt:169`），与首观察薄帧断言（`:168`）成对。
- t0143_test_f0009：未被改名波及，保持消除。swipe 子坐标 `action==null`（`VlmProtocolTest.kt:239,242,245`）、别名越界（`:246-253`）、三步链中段越界整单拒绝（`:257-269`）、`long_press` 贴边合法（`:271-282`）仍完整。
- t0143_test_f0010：命名轴已由 f0011、f0012 承接，构造断言未被改名波及（`coordinate_cycle_thin_gate_test.kt:33-60` 序列、触发步与 `×3` 证据断言 `:59` 仍在）。

### 本轮新发现

#### t0143_test_f0012 - 尾六外 expire 与窗口泛称残留，命名仍超出尾六证据

- 严重度：minor
- 锚点：AC-0002
- 位置：`src/app/src/test/java/com/aiou/agent/agent/coordinate_cycle_thin_gate_test.kt:33,51,57`；`src/app/src/main/java/com/aiou/agent/agent/step_memory_ledger.kt:160-161`
- 问题：Round 3 f0011 要求删除以淘汰/过期机制归因尾六外签名的表述，本轮淘汰/落出窗口字面已清除，但函数名 `signatures outside tail six expire`（`:33`）仍以 `expire` 表述，且 `:51`「窗口内」、`:57`「窗内」仍用窗口泛称。判定仅消费尾部 6 签名（`step_memory_ledger.kt:161`），窗口上限裁剪（`:160`）无可观察影响，现有断言无法隔离证明过期或窗口机制，命名虚标残余。构造本身正确，不影响 AC-0002 行为覆盖。
- 建议：函数名改尾部不计数语义（如 `signatures outside tail six are not counted`），`:51`/`:57` 改「尾部六步内」表述；无需为不可观察机制构造判别例。

### 结论

- 改测方向复核：无迁就实现。静态核对当前断言与 Round 3 记录一致，改名波及范围限函数名、注释与断言信息文字（`coordinate_cycle_thin_gate_test.kt:33,37,46,50-51,57`），序列构造、精确计数与拒绝断言均未删改、反转或弱化。危险模式扫描无命中：无跳过/独占、恒真断言、注释断言、静默错误指令或 mock 被测逻辑（`coordinate_cycle_thin_gate_test.kt:27` 的 `sig-only` 为签名标签）。
- 本轮新发现：1 条（minor 1，f0012 承接 f0011 命名残余；无 critical / important）
- 未进表的提示：`VlmProtocolTest.kt:253` 的 `end_y` 别名例仍缺字面 `assertNull(action)`，由 Round 3 已记的 `wireError` 包装保证覆盖（同函数其余子例已断言），可选补齐，不阻断。
- 总体判断：f0001-f0010 对应断言均未被改名波及且保持成立，尾六构造本身正确；仅 f0011 命名残余未清（升 f0012，minor）。`task.md` 四条 AC 已补勾且均有测试支撑，PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。全坐标入口经生产 `ActionParser` 断言类型化拒绝与零动作（`VlmProtocolTest.kt:156-209`），swipe 四坐标、别名与三步链中段越界（`:231-269`）、浮点越界（`:213-229`）、贴边合法含 tap 与 `long_press`（`:201-202,271-282`）、`semantic_actions` 兜底直构（`coordinate_cycle_thin_gate_test.kt:323-353`），静态查证断言成立（审查未跑 gradle）
- AC-0002：TICK-VALID，re_verified。运行时交替序列六步熔断且回执含两签名与 `×3` 证据、actuator 恰 6 步（`coordinate_cycle_thin_gate_test.kt:267-293`）；运行时相异滚动不触发（`:177-194`），同页 8 次、八相异与尾六重组均有断言（`:23-60`）；命名残余为 f0012（minor），不影响构造与触发断言
- AC-0003：TICK-VALID，re_verified。隔离用例证薄帧升层因果（`coordinate_cycle_thin_gate_test.kt:295-321`）；复帧第二观察非薄帧断言在（`:168-169`）；持续薄帧由无限动作 decider 下停滞终止且下发有界（`:213-241`），静态查证成立（审查未跑 gradle）
- AC-0004：TICK-VALID，trust_prior。静态 diff 确认测试改动限于明示截断语义整体替换（`VlmProtocolTest.kt:156-157` 记明理由）与新增 t0143 用例，其余套件未改删；全量通过依赖实施侧 test_cmd exit 0 结论，审查未自跑

coverage = 3 / 4

verdict: PASS

## Round 5 (2026-12-10T21:31:15+08:00)

reviewed_scope: 6b90427261ee43ab

### 前轮复核

- t0143_test_f0012：已消除。函数名已改为不计数语义 `signatures outside tail six do not count`（`src/app/src/test/java/com/aiou/agent/agent/coordinate_cycle_thin_gate_test.kt:33`），注释「尾部六步之外旧签名不计数」（`:37`）、「尾部六步内尚未满六步模式」（`:51`）、断言信息「尾部六步内重新形成 ABABAB 应判定」（`:57`）统一尾部六步表述；全文静态扫描 `expire`、`窗内`/`窗口内`/`窗外`/`窗口外`/`窗` 关键字零命中，无超出尾六可观察证据的过期/窗口机制表述。生产判定只消费尾部 6 签名（`src/app/src/main/java/com/aiou/agent/agent/step_memory_ledger.kt:161-166`），命名与可观察语义对齐。构造本身仍成立：首轮 `A,B,A` 后填充 `C-H` 使首轮 AB 不在尾部六步（`:48-50`），重组 `A,B,A,B,A` 五步逐项 `assertFalse` 且未检出（`:51-56`），再补 `B` 满尾六 `ABABAB` 才触发并断言证据含 `×3`（`:57-59`）。
- t0143_test_f0001：未被改名波及，保持消除。`semantic fallback out-of-range rejected before resolution`（`coordinate_cycle_thin_gate_test.kt:324-353`）仍断言未命中正溢出与负值、合法兜底、命中目标越界四态的 `Failed` 与 `COORDINATE_OUT_OF_RANGE`。
- t0143_test_f0002：未被改名波及，保持消除。运行时交替用例（`coordinate_cycle_thin_gate_test.kt:268-292`）仍断言 `STATUS_STOPPED_STUCK`、回执含两页签名与 `×3`、actuator 恰 6 步。
- t0143_test_f0003：未被改名波及，保持消除。薄帧隔离用例（`coordinate_cycle_thin_gate_test.kt:296-320`）仍预置已访问包（`:299`），薄帧升截图层与非薄帧对照 `STRUCTURE_ONLY` 成对断言。
- t0143_test_f0004：未被改名波及，保持消除。持续薄帧由无限动作 decider 驱动断言停滞终止与下发有界（`coordinate_cycle_thin_gate_test.kt:214-240`）；复帧正常决策链仍在（`:161-174`）。
- t0143_test_f0005：未被改名波及，保持消除。全入口坐标参数化（`src/app/src/test/java/com/aiou/agent/agent/VlmProtocolTest.kt:171` 起）与浮点判界（`:213`）的类型化拒绝、`action==null`、贴边合法对照仍完整。
- t0143_test_f0006：未被改名波及，保持消除。同页重复满 8 次不触发（`coordinate_cycle_thin_gate_test.kt:24-30`，超模式长 6）；尾部重组构造（`:46-60`）序列、触发步与 `×3` 证据断言未变，命名已由 f0012 修复对齐。
- t0143_test_f0007：未被改名波及，保持消除。运行时相异滚动（`coordinate_cycle_thin_gate_test.kt:178-193`）仍断言正常 `STATUS_FINISHED`、actuator 恰 2 步、decider 调用 3 次。
- t0143_test_f0008：未被改名波及，保持消除。复帧第二观察 `assertFalse(...thinTextFrame)` 仍在（`coordinate_cycle_thin_gate_test.kt:169`），与首观察薄帧断言（`:168`）成对。
- t0143_test_f0009：未被改名波及，保持消除。swipe 四坐标与别名（`src/app/src/test/java/com/aiou/agent/agent/VlmProtocolTest.kt:232`）、三步链中段越界整单拒绝（`:257`）、`long_press` 贴边合法（`:272`）仍完整。
- t0143_test_f0010：未被改名波及，命名轴由 f0011/f0012 承接并已消除。账本用例（`coordinate_cycle_thin_gate_test.kt:12-60`）的交替检出、同页与相异滚动、尾六重组断言均未被本轮改名删改。
- t0143_test_f0011：已随 f0012 消除。首例函数名 `expire` 与「窗口内/窗内」泛称已清除（现 `:33,37,51,57` 均为尾部六步语义），与 f0012 复核结论一致。

### 本轮新发现

无（0 条；下一续编为 t0143_test_f0013，本轮未占用）。

### 结论

- 改测方向复核：无迁就实现。本轮改动限函数名、注释与断言信息文字统一为尾部六步不计数语义（`coordinate_cycle_thin_gate_test.kt:33,37,51,57`），序列构造、精确计数、拒绝与触发断言均未删改、反转或弱化。危险模式扫描无命中：无跳过/独占、恒真断言、注释断言、静默错误指令或 mock 被测逻辑（`coordinate_cycle_thin_gate_test.kt:27` 的 `sig-only` 为签名标签）。
- 本轮新发现：0 条（无 critical / important / minor）
- 未进表的提示：`src/app/src/test/java/com/aiou/agent/agent/VlmProtocolTest.kt:253` 附近 `end_y` 别名例缺字面 `assertNull(action)`，已由前轮记明的 `wireError` 包装保证覆盖（同函数其余子例已断言），可选补齐，不阻断。
- 总体判断：f0012 已消除，f0001–f0011 对应断言未被改名波及；尾六构造与触发证据仍成立，`task.md` 四条 AC 已补勾且均有测试支撑，PASS（静态审查，未跑 gradle）。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。全坐标入口经生产 `ActionParser` 断言类型化拒绝与零动作（`src/app/src/test/java/com/aiou/agent/agent/VlmProtocolTest.kt:159-209`），swipe 四坐标、别名与三步链中段越界（`:232-269`）、浮点越界（`:213-229`）、贴边合法含 tap 与 `long_press`（`:272`）、`semantic_actions` 兜底直构（`src/app/src/test/java/com/aiou/agent/agent/coordinate_cycle_thin_gate_test.kt:324-353`），静态查证断言成立（审查未跑 gradle）
- AC-0002：TICK-VALID，re_verified。运行时交替序列六步熔断且回执含两签名与 `×3` 证据、actuator 恰 6 步（`src/app/src/test/java/com/aiou/agent/agent/coordinate_cycle_thin_gate_test.kt:268-292`）；运行时相异滚动不触发（`:178-193`），同页 8 次、八相异与尾六重组均有断言（`:24-60`），尾六外不计数命名已与判定对齐（`:33,37,51,57`）
- AC-0003：TICK-VALID，re_verified。隔离用例证薄帧升层因果（`src/app/src/test/java/com/aiou/agent/agent/coordinate_cycle_thin_gate_test.kt:296-320`）；复帧第二观察非薄帧断言在（`:168-169`）；持续薄帧由无限动作 decider 下停滞终止且下发有界（`:214-240`），静态查证成立（审查未跑 gradle）
- AC-0004：TICK-VALID，trust_prior。静态 diff 确认测试改动限于明示截断语义整体替换（`src/app/src/test/java/com/aiou/agent/agent/VlmProtocolTest.kt:156-157` 记明理由）与新增 t0143 用例，其余套件未改删；全量通过依赖实施侧 test_cmd exit 0 结论，审查未自跑

coverage = 3 / 4

verdict: PASS

## Round 6 (2026-12-10T21:41:32+08:00)

reviewed_scope: 3437731156cf503f

本轮为证据修复范围终核：Round 5 PASS 后测试零改动，仅新增黑盒证据入范围与本报告 md 格式化改变指纹；以下逐项静态复核当前测试断言仍与 Round 5 记录行号、命名和语义一致，未跑 gradle。

### 前轮复核

- t0143_test_f0012：保持消除。尾部六步不计数命名仍在：函数名 `signatures outside tail six do not count`（`src/app/src/test/java/com/aiou/agent/agent/coordinate_cycle_thin_gate_test.kt:33`），注释「尾部六步之外旧签名不计数」（`:37`）、「尾部六步内尚未满六步模式」（`:51`）、断言信息「尾部六步内重新形成 ABABAB 应判定」（`:57`）；构造与 `×3` 证据断言未变（`:46-59`）。
- t0143_test_f0001：未被波及，保持消除。语义兜底直构仍在（`coordinate_cycle_thin_gate_test.kt:324-353`），未命中正溢出、负值、合法兜底及命中目标越界四态均断言 `Failed` 或解析结果与 `COORDINATE_OUT_OF_RANGE`。
- t0143_test_f0002：未被波及，保持消除。运行时交替熔断仍在（`coordinate_cycle_thin_gate_test.kt:268-292`），断言 `STATUS_STOPPED_STUCK`、回执含两页签名与 `×3`、actuator 恰 6 步（`:288-292`）。
- t0143_test_f0003：未被波及，保持消除。薄帧隔离仍在（`coordinate_cycle_thin_gate_test.kt:296-320`），预置已访问包（`:299`），薄帧升 `STRUCTURE_AND_IMAGE` 与非薄帧对照 `STRUCTURE_ONLY` 成对断言（`:314-320`）。
- t0143_test_f0004：未被波及，保持消除。持续薄帧由无限动作 decider 驱动断言停滞终止与下发有界（`coordinate_cycle_thin_gate_test.kt:214-240`）；复帧链仍断言首观察薄帧、第二观察非薄帧（`:168-169`）。
- t0143_test_f0005：未被波及，保持消除。全入口坐标参数化与浮点判界、贴边合法对照仍完整（`src/app/src/test/java/com/aiou/agent/agent/VlmProtocolTest.kt:159-229`）。
- t0143_test_f0006：未被波及，保持消除。同页重复满 8 次不触发、尾部重组构造断言未变（`coordinate_cycle_thin_gate_test.kt:24-60`）。
- t0143_test_f0007：未被波及，保持消除。运行时相异滚动仍断言正常 `STATUS_FINISHED`、actuator 恰 2 步、decider 调用 3 次（`coordinate_cycle_thin_gate_test.kt:178-193`）。
- t0143_test_f0008：未被波及，保持消除。复帧第二观察 `assertFalse(...thinTextFrame)` 仍在（`coordinate_cycle_thin_gate_test.kt:169`）。
- t0143_test_f0009：未被波及，保持消除。swipe 四坐标、别名越界与三步链中段越界整单拒绝仍完整（`src/app/src/test/java/com/aiou/agent/agent/VlmProtocolTest.kt:232-269`），`long_press` 贴边合法在（`:272-281`）。
- t0143_test_f0010：未被波及，命名轴由 f0011/f0012 承接并已消除；账本交替、同页、相异滚动与尾六重组断言未变（`coordinate_cycle_thin_gate_test.kt:12-60`）。
- t0143_test_f0011：保持已随 f0012 消除；`expire` 与窗口泛称未回潮，函数名、注释与断言信息均为尾部六步语义（`coordinate_cycle_thin_gate_test.kt:33,37,51,57`）。
- 黑盒证据：`docs/tasks/t0143_vlm_coordinate_clamp_page_cycle/evidence/blackbox_scope.json:2` 仅声明 standalone APK 装机存活确认（install 成功、MainActivity 前台、进程存活、无致命崩溃），并明示坐标拒绝、循环熔断与薄帧升层由 JVM 协议/运行时链级测试锁定；真机任务循环需模型端点连通、未以伪造回执冒充，与测试证据边界相符，无夸大。

### 本轮新发现

无（0 条；下一续编为 t0143_test_f0013，本轮未占用）。

### 结论

- 改测方向复核：无。自 Round 5 PASS 后测试侧零改动，本轮仅证据文件入范围与报告格式化；当前断言与 Round 5 记录逐项对齐，未见迁就实现、删/反转/弱化断言。危险模式扫描无命中：两测试文件无跳过/独占、恒真断言、注释断言、静默错误指令（`coordinate_cycle_thin_gate_test.kt:27` 的 `sig-only` 为签名标签）。
- 本轮新发现：0 条（无 critical / important / minor）
- 未进表的提示：`src/app/src/test/java/com/aiou/agent/agent/VlmProtocolTest.kt:253` 附近 `end_y` 别名例缺字面 `assertNull(action)`，已由前轮记明的 `wireError` 包装保证覆盖（同函数其余子例已断言），可选补齐，不阻断。
- 总体判断：f0001–f0012 对应断言未被证据入范围或格式化波及，在当前指纹下仍成立；黑盒证据口径与测试边界相符；`task.md` 四条 AC 均有测试支撑，PASS（静态审查，未跑 gradle）。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。全坐标入口经生产 `ActionParser` 断言类型化拒绝与零动作（`src/app/src/test/java/com/aiou/agent/agent/VlmProtocolTest.kt:159-209`），swipe 四坐标、别名与三步链中段越界（`:232-269`）、浮点越界（`:213-229`）、贴边合法含 tap 与 `long_press`（`:201-202,272-281`）、`semantic_actions` 兜底直构（`src/app/src/test/java/com/aiou/agent/agent/coordinate_cycle_thin_gate_test.kt:324-353`），静态查证断言成立（审查未跑 gradle）
- AC-0002：TICK-VALID，re_verified。运行时交替序列六步熔断且回执含两签名与 `×3` 证据、actuator 恰 6 步（`src/app/src/test/java/com/aiou/agent/agent/coordinate_cycle_thin_gate_test.kt:268-292`）；运行时相异滚动不触发（`:178-193`），同页 8 次、八相异与尾六重组均有断言（`:24-60`），尾六外不计数命名在（`:33,37,51,57`）
- AC-0003：TICK-VALID，re_verified。隔离用例证薄帧升层因果（`src/app/src/test/java/com/aiou/agent/agent/coordinate_cycle_thin_gate_test.kt:296-320`）；复帧第二观察非薄帧断言在（`:168-169`）；持续薄帧由无限动作 decider 下停滞终止且下发有界（`:214-240`），静态查证成立（审查未跑 gradle）
- AC-0004：TICK-VALID，trust_prior。静态 diff 确认测试改动限于明示截断语义整体替换（`src/app/src/test/java/com/aiou/agent/agent/VlmProtocolTest.kt:156-157` 记明理由）与新增 t0143 用例，其余套件未改删；全量通过依赖实施侧 test_cmd exit 0 结论，审查未自跑

coverage = 3 / 4

verdict: PASS
