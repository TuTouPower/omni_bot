# Task review t0113（reviewer_focus: 测试）

- task：`t0113_self_ui_data_touch_isolation`
- spec：`docs/tasks/t0113_self_ui_data_touch_isolation/task.md`
- diff_anchor：`95a14eeb4f6e204e03f2f3505fd7ddc1934b5e06`
- target：`git diff 95a14eeb4f6e204e03f2f3505fd7ddc1934b5e06`
- round：1
- reviewed_at：2026-12-10T18:45:43+08:00

reviewed_scope: db7f67cb9fe3a1ca

## Findings

### t0113_test_f0001 - AC-0003 清空失败「回执告警」在接收层零测试：仅断言内部标志，未验路由回执与未粘贴原因后缀

- 严重度：important
- 锚点：AC-0003（清空失败时回执告警）
- 位置：`src/app/src/main/java/com/aiou/agent/input/text_input_router.kt:438-441`、`src/app/src/main/java/com/aiou/agent/input/text_input_router.kt:378`、`src/app/src/main/java/com/aiou/agent/input/text_input_router.kt:136-138`；现有断言仅 `src/app/src/test/java/com/aiou/agent/service/SelfUiIsolationTest.kt:163-178`
- 问题：`SelfUiIsolationTest` 只断言粘贴器层内部信号（`Pasted.residualCleared=false` + `clearCalls==1`，第 168-169 行；菜单未命中时仅断言 `clearCalls==1`，第 176-177 行）。AC-0003 与实施笔记所称「路由回执透传未清空告警」的用户可观察层——`TextInputRouter` 将标志转成 `TextInputReceipt.diagnosticNote`「剪贴板残留清空失败，请本人检查剪贴板」（text_input_router.kt:439，经 settle:378 透传），以及未粘贴路径的原因后缀「；剪贴板残留清空失败」（text_input_router.kt:138）——全仓测试零断言（grep 测试树 `剪贴板残留清空失败` 与 `residualCleared=false` 路由替身均无命中；既有级联替身恒返回 `Pasted()` 默认 `residualCleared=true`，见 `src/app/src/test/java/com/aiou/agent/input/text_input_cascade_test.kt:54,124,153`，两处新增替身亦恒 true）。失败场景：删去 438-441 行回执转换或 378 行 note 透传或 138 行后缀，全量套件仍绿，用户侧告警静默丢失，AC-0003 告警分句无任何测试可检出回归。
- 建议：补一例路由级测试：替身 `ClipboardPaster` 返回 `Pasted(residualCleared=false)` 且回读命中，断言 `diagnosticNote` 含「剪贴板残留清空失败」；补一例粘贴器菜单未命中且 `clearSensitiveResidual()=false` 时断言 `NotPasted.reason` 含「剪贴板残留清空失败」。标志层既有三例保留不动。

### t0113_test_f0002 - 写入后「锚点消失」出口未测：统一清空靠菜单未命中一例旁证

- 严重度：minor
- 锚点：AC-0003（写入后残留清理覆盖完整性）
- 位置：`src/app/src/main/java/com/aiou/agent/input/text_input_router.kt:124-126`；测试夹具 `src/app/src/test/java/com/aiou/agent/service/SelfUiIsolationTest.kt:140-152`
- 问题：粘贴写入完成后的「freshAnchor 为空」未粘贴出口（text_input_router.kt:124-126）在现有夹具下不可达：`inputAnchorProvider` 恒返回 `(500,500)` 且 `target.point` 恒非空（该出口还需提供器两次调用间由有值变空）。当前统一清空（text_input_router.kt:133-138）靠菜单未命中一例（SelfUiIsolationTest:172-178）旁证 `NotPasted` 分支；若未来把清空挪进 `else` 分支或 `pollAndTapPasteMenu` 内，该出口泄漏残留而套件不红。写前两出口（无锚点 text_input_router.kt:110-111、写入失败:113-115）未发生写入、不清残留，现有覆盖足够。
- 建议：补一例有状态提供器（首调返坐标、次调返 null）且 `target.point=null`，断言 `clearCalls==1`。可选扩展，不阻断。

### t0113_test_f0003 - 快照层放行参数下自身掩码未测（索引层已测、快照层未测）

- 严重度：minor
- 锚点：AC-0001（自身敏感字段掩码，含风险开关放行时）
- 位置：`src/app/src/test/java/com/aiou/agent/service/SelfUiIsolationTest.kt:100-113`；生产 `src/app/src/main/java/com/aiou/agent/service/accessibility_ui_observer.kt:87-91`
- 问题：快照用例只走默认 `allowProtectedFields=false`；索引层放行参数 `allowPasswordTargets=true` 下仍掩码已由 SelfUiIsolationTest:76-87 真实锁定（生产索引 `observation_indexer.kt:82-84,101,133` 经 candidate 复制 label 后成立，非恒真）。快照层生产逻辑为无条件掩码（accessibility_ui_observer.kt:91），但放行档下密码型自身字段入快照时仍应掩码这一格无对应用例，后续若把掩码条件挂到 `allowProtectedFields` 上无测试拦截。
- 建议：补一例 `buildUiSnapshot(allowProtectedFields=true)` 自身密码字段恒 `***`。可选扩展，不阻断。

## 结论

- 改测方向复核：无迁就实现的改测。两处既有替身补 `clearSensitiveResidual()=true`（`src/app/src/test/java/com/aiou/agent/input/KeyboardlessTextRouterTest.kt:42`、`src/app/src/test/java/com/aiou/agent/agent/HarnessTextInputReceiptTest.kt:125`），diff 每文件仅 +1 行、无断言删改反转；新接口默认 false 会使既有粘贴成功路径虚增告警 note，显式 true 恢复原回执语义，属适配新契约而非弱化原断言。危险模式扫描（恒真断言/删 expect/.skip/.only/@Ignore/静默抑制/mock 被测逻辑）：新增测试无命中；粘贴三例断言可失败（标志、调用次数、真实剪贴板空文本、Robolectric 剪贴 extras），替身只在剪贴板/指针/菜单系统边界，粘贴器与索引/快照生产逻辑直达。
- 本轮新发现：3 条（important 1、minor 2）
- 未进表的提示：SDK 33 敏感标记断言已调查：类级 `@Config(sdk=[33])`（SelfUiIsolationTest:33）下 `Build.VERSION.SDK_INT>=33` 守卫（第 207 行）恒真而实际执行，`assertEquals(true, sensitive)` 在 extras 缺失时得 null 而失败，非条件跳过弱化；仅第 208 行字面量 key 可改用 `ClipDescription.EXTRA_IS_SENSITIVE` 常量防漂移。另：写入后 pointer 抛异常出口当前跳过清空（text_input_router.kt:116-133 的 run 块外无 finally 清理），属实现层问题留 code 轴核，本轴仅提示无测试覆盖该出口。SelfUiIsolationTest 类注释（第 31 行）称含触控锁定，实际无触控用例，AC-0002 靠既有套件锁定（见下）。
- 总体判断：FAIL。f0001 未解决且 AC-0003 告警分句打勾无有效测试支撑；f0002/f0003 为 minor 可选扩展。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。SelfUiIsolationTest:60-113 直调生产 ObservationIndexer/buildUiSnapshot，断言明文不入 formattedText、元素与快照标签恒 `***`、放行参数开启仍掩码、他应用不误掩码，非恒真断言。
- AC-0002：TICK-VALID，re_verified。既有 ActionGuardrailStateTest:98-107（自身窗 LongPress/Swipe/Key/自启动被拒、Home 放行）与 atomic_guard_policy_test:105-109（Tap 被拒、Wait/ReadScreen 放行）真实锁定生产 evaluateBeforeExecute（action_guardrails.kt:121），手动操作不经模型护栏、零下发成立。
- AC-0003：TICK-VOID，trust_prior。粘贴标志/清空/敏感标记三层断言真实（SelfUiIsolationTest:154-211），但回执告警在路由回执层与未粘贴原因后缀零测试（见 f0001），告警分句打勾无有效支撑，仅依赖实施侧门禁全绿自述。
- AC-0004：TICK-VALID，re_verified。既有测试 diff 仅两处替身各 +1 行适配新方法、无断言删改，级联四级语义与护栏套件原样保留，`Pasted()` 默认值保既有替身语义不变。

coverage = 3 / 4

verdict: FAIL

## Round 2 (2026-12-10T18:58:24+08:00)

reviewed_scope: 1ce3cedc04c3d78f

### 前轮 finding 复核

- t0113_test_f0001：已消除。新增路由级用例 `router receipt warns when residual clear fails after paste`（`src/app/src/test/java/com/aiou/agent/service/SelfUiIsolationTest.kt:236-247`）经真实 `TextInputRouter` + 真实 `MouseMenuClipboardPaster`（`routerWith`，同文件:227-234，仅剪贴板/菜单/回读系统边界用替身）触达生产路径：粘贴成功且 `clearSensitiveResidual()=false` 时断言 `verified`、`diagnosticNote` 含「剪贴板残留清空失败」且 `formatHonestSummary` 在回读预览存在时仍含告警（生产 `text_input_router.kt:447-451` 置注、:383-389 Matched 经 `combinedNote` 透传、:278 落 `diagnosticNote`，`ime_commit_and_readback.kt:209-219` 预览与诊断分段追加不遮蔽）；对照用例（同文件:249-257）清空成功时两处均无告警，构成可失败的正反 pair，非恒真。未粘贴后缀另有专例（同文件:184-191）断言菜单未命中且清空失败时 `NotPasted.reason` 含「剪贴板残留清空失败」（生产 `text_input_router.kt:139-145`）。
- t0113_test_f0002：已消除。锚点消失夹具（`SelfUiIsolationTest.kt:193-218`）`target.point=null` 且提供器首调返坐标、次调返 null，真实走生产粘贴器：首调过写前预检（`text_input_router.kt:110`）、写入发生（断言 `written=["paste-me"]`，同文件:216）、次调在写入后与 `target.point` 同空命中未粘贴出口（`text_input_router.kt:125-127`，断言精确 reason 同文件:215）、统一清空段被执行（断言 `clearCalls==1`，同文件:217）。删除或挪动该出口的清空将使断言变红，非旁证。
- t0113_test_f0003：已消除。新增 `snapshot self editable stays masked when protected fields allowed`（`SelfUiIsolationTest.kt:259-270`）以 `allowProtectedFields=true` 调生产 `buildUiSnapshot`，断言自身可编辑字段恒 `***`（精确相等）；生产掩码为无条件自身窗口判断（`src/app/src/main/java/com/aiou/agent/service/accessibility_ui_observer.kt:87-91`），若掩码被挂到放行参数上该断言即失败。

### 本轮新发现

- 无新增 finding（0 条）。

### 结论

- 改测方向复核：无迁就实现的改测。两处既有替身仍仅各 +1 行 `clearSensitiveResidual()=true` 适配新接口（`src/app/src/test/java/com/aiou/agent/input/KeyboardlessTextRouterTest.kt:42`、`src/app/src/test/java/com/aiou/agent/agent/HarnessTextInputReceiptTest.kt:125`），无断言删改反转；新增断言锚定 AC 原文告警词与既有掩码约定，正反对照齐备。
- 危险模式扫描：无命中。新增测试无恒真断言、删/反转 expect、注释断言、`.skip`/`.only`/`@Ignore`、静默错误抑制、阈值掩盖与条件跳过弱化；长回执用例以子串定位告警词属合理（回执含路由与预览的长文本），且配成功对照与精确 `assertEquals` 的掩码/锚点断言；替身仅在剪贴板、指针、菜单定位、字段回读等系统边界，被测生产逻辑直达。
- 未进表的提示：写入后异常出口的 catch 清空分支（`src/app/src/main/java/com/aiou/agent/input/text_input_router.kt:133-136`）无抛异常夹具锁定（现有夹具指针与提供器均不抛），主出口（成功、菜单未命中、锚点消失）已有断言，该分支属可选补强；快照新用例节点经 `editableNode` 构造为 `password=false`（`SelfUiIsolationTest.kt:53`），`password=true` 且放行才入集的组合未单测，但与现用例共用同一掩码语句（`accessibility_ui_observer.kt:91`），属可选补强，不阻断。
- 静态审查披露：本轮仅静态复核 diff 与测试断言本身（生产路径追踪 + 断言可失败性），未跑 gradle/pytest，不采信实施侧门禁自述为证据。
- 总体判断：前轮 important（f0001）与两条 minor（f0002、f0003）均以 diff/代码核实真修，本轮无新 blocking finding，PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`SelfUiIsolationTest.kt:60-113` 索引与快照双层掩码、放行参数下仍掩码（:76-87、:259-270）、他应用不误掩码（:89-98），断言明文不入文本与标签精确 `***`。
- AC-0002：TICK-VALID，re_verified。既有护栏套件未被本 diff 改动，`ActionGuardrailStateTest.kt:102-105` 自身窗长按/滑动/按键/自启动被拒、`atomic_guard_policy_test.kt:106-108` Tap 被拒而 Wait/ReadScreen 放行，真实锁定生产护栏。
- AC-0003：TICK-VALID，re_verified。路由回执告警正反对照（`SelfUiIsolationTest.kt:236-257`）、未粘贴后缀（:184-191）、锚点消失统一清空（:193-218）、真实剪贴板清空复核（:272-281）与 API33 敏感标记（:283-303）齐备且断言可失败。
- AC-0004：TICK-VALID，re_verified。既有测试文件 diff 仅两处替身各 +1 行适配、无断言删改，级联四级与护栏套件原样保留。

coverage = 4 / 4

verdict: PASS

## Round 3 (2026-12-10T19:04:22+08:00)

reviewed_scope: e7f57f3b01c45e30

### 前轮 finding 复核

- t0113_test_f0001：已消除且本轮未被破坏。路由正反对照仍完整：清空失败时 `router receipt warns when residual clear fails after paste`（`src/app/src/test/java/com/aiou/agent/service/SelfUiIsolationTest.kt:258-268`）断言 `verified`、`diagnosticNote` 含「剪贴板残留清空失败」且 `formatHonestSummary` 不遮蔽告警；清空成功对照（同文件:271-278）两处均断言不含告警。未粘贴后缀专例（同文件:188-194）断言 `NotPasted.reason` 含该后缀。生产锚点仍在：`Pasted` 清空失败置注（`src/app/src/main/java/com/aiou/agent/input/text_input_router.kt:452-456`）、`NotPasted` 后缀转注（同文件:458-462）、`combinedNote` 透传（同文件:383-384、392）。Round 2 之后新增的写入失败用例位于同文件:224-239，未删改上述断言行。
- t0113_test_f0002：已消除且本轮未被破坏。锚点消失用例（`SelfUiIsolationTest.kt:197-221`）仍断言精确 `reason`「无法定位目标输入框坐标」（:218）、`written==["paste-me"]`（:219）、`clearCalls==1`（:220），真实命中生产写入后锚点同空出口与统一清空段（`text_input_router.kt:130-132、144-149`）。
- t0113_test_f0003：已消除且本轮未被破坏。放行档快照用例（`SelfUiIsolationTest.kt:281-291`）仍以 `allowProtectedFields=true` 调生产 `buildUiSnapshot` 并精确断言 `***`，与默认档快照用例（同文件:105-117）、索引双档用例（同文件:65-91）并存，无弱化。

### Round 2 后新增写入失败用例复核

- 真实触达生产出口：两例（`SelfUiIsolationTest.kt:224-239`）经 `paster()` 助手（同文件:147-157）构造真实 `MouseMenuClipboardPaster`，仅在系统边界用 `FakeClipboardWriter`（同文件:119-133，新增 `writeSucceeds` 参数默认 `true`，旧用例语义不变）替身；`target.point` 非空过写前预检后，`writeAndReturnFocus` 返回 `false` 必然进入生产写入失败分支（`text_input_router.kt:113-120`）。若该分支被删，定位器返回非空坐标将走至 `Pasted`，`as NotPasted` 转换即失败，故非旁证。
- 断言非恒真且成对可失败：清空成功例断言 `reason` 精确等于「系统剪贴板写入或焦点交还失败」（无后缀，同文件:228）且 `clearCalls==1`（:229）；清空失败例断言 `reason` 含「剪贴板残留清空失败」后缀（:237）且 `clearCalls==1`（:238）。删除清空调用将使 `clearCalls` 变红；反转后缀拼接条件将使精确断言/包含断言变红；删除后缀拼接将使第二例变红。长原因用包含断言与精确基文对照并存，属合理定位非弱化。

## Findings

### t0113_test_f0004 - 瞬态页未聚焦 fallback 提交分语义无测试触发

- 严重度：minor
- 锚点：AC-0003（写入落盘与残留清理）、AC-0004（第 2 级通道不假阴性回归）
- 位置：生产 `src/app/src/main/java/com/aiou/agent/input/android_text_sinks.kt:480、491-495、512-528`（`fallbackCommit` 于 `onResume` 延迟 150ms 提交，`commitAndFinish(fromFocus=false)` 在 :524-528 只落盘返回 `true` 不读回复核）；现有测试仅触发聚焦路径 `src/app/src/test/java/com/aiou/agent/service/SelfUiIsolationTest.kt:314` 与 `src/app/src/test/java/com/aiou/agent/input/AndroidTextSinksTest.kt:358、363`
- 问题：全测试树无用例推进 fallback 延迟或以未聚焦状态触发 `commitAndFinish(false)`（grep 无 `onWindowFocusChanged(false)`、looper 时间推进相关断言命中）；聚焦路径已有两处真实锁定（调用 `onWindowFocusChanged(true)` 后断言 `consumeResult==true` 与剪贴文本，AndroidTextSinksTest:358-365），未聚焦分支则完全无触发。若 fallback 被删或改为恒 `false`，聚焦用例仍绿。另 Robolectric 剪贴板影子不建模无焦点读拒，即使补普通 fallback 用例断言落盘与 `consumeResult==true`，也无法区分新语义「跳过读回」与修复前「读回比对」（影子内两者恒真），真机焦点门控差异属夹具局限。粘贴器层已由本轮写入失败两例覆盖 `false` 后清残留加告警（`SelfUiIsolationTest.kt:224-239`），故 AC 非完全无测试，不阻断。
- 建议：补一例 fallback 驱动用例：`create/resume` 后推进主 looper 超过 150ms 且不触发焦点，断言 `consumeResult(requestId)==true`、剪贴板文本已落盘、暂存与结果表已清理；焦点门控读拒差异如需真验，须另行评估可注入剪贴板替身，不在本轮阻断。

### t0113_test_f0005 - 主线程清空 fail-closed 的 null 读回分支无测试

- 严重度：minor
- 锚点：AC-0003（清空并复核为空，读回未验证不得冒称已清空）
- 位置：生产 `src/app/src/main/java/com/aiou/agent/input/android_text_sinks.kt:458-469`（:466 读回 `null` 返回 `false`，:467-468 仅显式空文本判成功）；现有断言仅 `src/app/src/test/java/com/aiou/agent/service/SelfUiIsolationTest.kt:294-302`
- 问题：现有主线程用例只走快乐路径：种子非空文本写入后调用 `clearSensitiveResidual()`，断言返回 `true` 且剪贴板文本为空（同文件:299-301）；影子内写入空剪贴后 `primaryClip` 非空、`itemCount==1`，:466 的 `null` 拒绝分支与 :467 的 `itemCount==0` 分支均不可达。若 :466 被改回「`null` 当空」旧形状，快乐路径用例仍绿。生产粘贴器走后台线程经瞬态页路径（同文件:471-472），主线程分支仅测试与前台直调可达，与 code 轴对该分支定级一致，仅属可选补强。后台委托本身亦无后台线程直调用例，见结论段提示。
- 建议：补一例可注入或影子可控的读回 `null` 场景，断言 `clearSensitiveResidual()==false`；若当前替身无法令 `primaryClip` 在写入后返回 `null`，可将判定抽为可测谓词或记录为夹具局限后遗留处置，不阻断本轮。

## 结论

- 改测方向复核：无迁就实现的改测。本轮新增仅 `FakeClipboardWriter` 扩展 `writeSucceeds` 参数（默认 `true` 保旧用例语义，同文件:121、125-128）与两条写入失败用例（同文件:224-239），断言锚定生产原因原文与清空调用次数并成正反对照；既有测试文件相对锚点仍仅两处替身各 +1 行适配（`src/app/src/test/java/com/aiou/agent/input/KeyboardlessTextRouterTest.kt:42`、`src/app/src/test/java/com/aiou/agent/agent/HarnessTextInputReceiptTest.kt:125`），无断言删改反转。危险模式扫描无命中：测试树 grep 无 `.skip`/`.only`/`@Ignore`、恒真断言、注释断言与静默抑制；告警类包含断言与精确断言/反向断言成对；替身仅在剪贴板、指针、菜单定位、字段回读系统边界，被测生产逻辑直达。
- 本轮新发现：2 条，均为 minor（f0004 未聚焦 fallback 无触发、f0005 主线程 null 分支无测试），无 critical/important。
- 未进表的提示：写入后异常出口的 `catch` 清残留分支（`src/app/src/main/java/com/aiou/agent/input/text_input_router.kt:138-142`）仍无抛异常夹具锁定，延续 Round 2 提示属可选补强；路由层对 `NotPasted` 后缀转告警的分支（同文件:458-462）无「后续通道成功仍带告警」的路由级用例，粘贴器后缀与 `Pasted` 路由回执已分别锁定主语义，属可选补强；后台线程清空委托瞬态页路径（`android_text_sinks.kt:471-472`）无后台直调用例，聚焦读回比对由既有通用瞬态页用例旁证。聚焦分语义本身已有测试覆盖（见 f0004 位置列两处），缺口仅在未聚焦一侧。
- 静态审查披露：本轮按派审约束仅静态复核 diff、生产路径与断言可失败性，未跑 gradle/pytest，不采信实施侧门禁自述；执行绿灯以实施侧全量 `test_cmd` exit 0 回执为准。
- 总体判断：写入失败两例真实触达生产分支且非恒真，Round 2 已消除的 f0001-f0003 断言未被破坏，新生产分语义与 fail-closed 分支缺口均为 minor 可选扩展，AC 打勾成立，PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。索引层自身可编辑字段双档掩码（`SelfUiIsolationTest.kt:65-91`）、快照层默认与放行档掩码（同文件:105-117、281-291）、他应用不误掩码（同文件:94-102），断言明文不入观察文本且标签精确 `***`。
- AC-0002：TICK-VALID，re_verified。既有护栏套件未被本 diff 改动，`ActionGuardrailStateTest.kt:102-105` 自身窗长按/滑动/自启动被拒、`atomic_guard_policy_test.kt:106-108` 自身窗 Tap 被拒而 Wait/ReadScreen 放行，真实锁定生产护栏，手动操作不经模型执行路径。
- AC-0003：TICK-VALID，re_verified。成功与菜单未命中清空、锚点消失、写入失败正反两例（`SelfUiIsolationTest.kt:162-239`）、路由回执告警正反对照（同文件:258-278）、主线程真实剪贴板清空快乐路径（同文件:294-302）与聚焦 API33 敏感标记（同文件:305-324、`AndroidTextSinksTest.kt:358-365`）齐备；未聚焦与 null 分支缺口为 minor（f0004/f0005），不否定核心路径。
- AC-0004：TICK-VALID，re_verified。既有测试 diff 仅两处替身各 +1 行适配、无断言删改，级联四级、护栏与聚焦瞬态页既有套件原样保留；未聚焦 fallback 缺口为 minor（f0004），不构成既有链路已测语义丢失。

coverage = 4 / 4

verdict: PASS
