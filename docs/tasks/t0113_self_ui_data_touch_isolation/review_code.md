# Task review t0113（reviewer_focus: 代码）

- task：`t0113_self_ui_data_touch_isolation`
- spec：`docs/tasks/t0113_self_ui_data_touch_isolation/task.md`
- diff_anchor：`95a14eeb4f6e204e03f2f3505fd7ddc1934b5e06`
- target：`git diff 95a14eeb4f6e204e03f2f3505fd7ddc1934b5e06`
- round：1
- reviewed_at：2026-12-10T18:47:55+08:00

reviewed_scope: db7f67cb9fe3a1ca

## Findings

### t0113_code_f0001 - 写入后异常出口跳过剪贴板残留清空

- 严重度：important
- 锚点：AC-0003（粘贴尝试结束/失败后残留须清空，清空失败须告警）
- 位置：`src/app/src/main/java/com/aiou/agent/input/text_input_router.kt:109-140`（`MouseMenuClipboardPaster.paste`）
- 问题：剪贴板已写入后，`attempt = run { ... }`（116-131 行）在 `sleeper`、`pointer.tap/longPress`、`inputAnchorProvider`、`pollAndTapPasteMenu`（含 `fieldClearer` 与菜单定位器）任一处抛异常时直接向外传播，133 行 `clearSensitiveResidual()` 永不执行。外设指针路径可确定抛出该类异常：`PointerExecutor.withMode/tap/longPress` 在急停、断连或状态读取失败时抛 `ExecutorAborted`，`src/app/src/main/java/com/aiou/agent/agent/peripheral_actuator.kt:336-344` 正是专门捕获该异常生成中止回执。失败场景：写入敏感文本后、长按唤出粘贴菜单期间用户急停，异常穿过 paster 与 router，敏感标记剪贴板文本残留且回执仅报外设中止、无清空告警。该出口与 132 行注释「写入已发生即清残留：粘贴成功或未命中菜单都不得把敏感文本留在系统剪贴板」自相矛盾，成功与菜单未命中两个正常出口已覆盖、异常出口未覆盖，置信度高。
- 建议：`attempt` 块外包 `try/catch`：捕获异常后先 `runCatching { clipboardWriter.clearSensitiveResidual() }`，再原样重新抛出（保留 `ExecutorAborted` 的中止语义，不转为 `NotPasted`，避免中止后级联继续输入）。

### t0113_code_f0002 - 清空失败告警在多条回执终态被丢弃

- 严重度：important
- 锚点：AC-0003（清空失败时回执告警）
- 位置：`src/app/src/main/java/com/aiou/agent/input/text_input_router.kt:369-445`（`executeRouteCascade` / `settle`）；`src/app/src/main/java/com/aiou/agent/input/ime_commit_and_readback.kt:200-223`（`TextInputReceipt.formatHonestSummary`）
- 问题：告警透传仅在粘贴分支的 `Matched` 终态成立，其余终态逐条丢失：其一，`Pasted` 且清空失败时置 `pasteResidualNote`，但 `settle` 的 `Unobservable` 分支（385 行 `note = outcome.note`）与 `MaskedNonEmpty` 分支（393 行固定文案）均不拼接该告警，无可读节点（WebView/自绘框）正是既有设计的停机终态，失败场景为粘贴到无可读节点输入框且清空失败时回执只有「未核验上屏」；其二，`NotPasted` 且清空失败时 paster 已把「剪贴板残留清空失败」拼进 `reason`（138 行），router 仅记入 `failures`（444 行）、从不设 `pasteResidualNote`，后续数字盘/软键盘通道 `Matched` 后 `note` 为空而继续；其三，最后可读路由分支（468-476 行）`note` 优先取 `lastMismatchNote`，`failures` 中的残留告警被丢弃。其四，即使走 `Matched` 带出告警，`formatHonestSummary` 在有 `readbackPreview` 时只渲染预览、诊断说明仅在 `else if` 分支（209-214 行），而匹配回执的预览通常非空；步骤摘要与开放 API 诊断均取 `formatHonestSummary`（`src/app/src/main/java/com/aiou/agent/agent/action_chaining.kt:104`、`src/app/src/main/java/com/aiou/agent/agent/peripheral_actuator.kt:456` 与 `src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:452`），故最常见成功路径上告警同样不可见。仅全通道失败抛 `TextInputException` 时告警才必然出现。
- 建议：统一在所有 `CascadeResult` 终态拼接清空失败告警（`Matched`/`Unobservable`/`MaskedNonEmpty`/最后可读路由分支），`NotPasted` 清空失败时同步设置 `pasteResidualNote`；`formatHonestSummary` 在预览分支后追加非空 `diagnosticNote`，避免与「未触发提交」说明重复拼接。

### t0113_code_f0003 - 后台读回恒为空使「清空并复核」成假阳性

- 严重度：important
- 锚点：AC-0003（残留被清空并复核为空）
- 位置：`src/app/src/main/java/com/aiou/agent/input/android_text_sinks.kt:458-463`（`AndroidClipboardWriter.clearSensitiveResidual`）
- 问题：复核以 `manager.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().isNullOrEmpty()` 判定清空，而 Android 10 起（本仓为 Android 11+ 随身助手）后台应用读剪贴板受窗口焦点门控：调用方 UID 未聚焦且非默认输入法时 `getPrimaryClip()` 返回 null。粘贴清残留的时刻瞬态页已结束并交还焦点、目标应用在前台，本应用 UID 未聚焦，读回必然走 null 链恒得 `true`，无法区分「真空剪贴」与「读被拒」。AOSP `ClipboardService` 中写操作允许无焦点但 AppOp 拒绝时静默返回、读操作未聚焦直接返回 null：失败场景为 `OP_WRITE_CLIPBOARD` 被系统/AppOp 或 ROM 策略拒绝时 `setPrimaryClip("")` 无声失效、读仍为 null，于是误报已清空且无告警，敏感文本仍留在系统剪贴板供前台应用与输入法粘贴读取。正常 AOSP 路径下写本身可成功，故残留多半实际被清，但「复核为空」在真机粘贴路径上并未真实发生；`SelfUiIsolationTest` 中 Robolectric 影子不建模焦点门控，该绿灯不能证明真机复核，置信度中高。
- 建议：在 `TransientClipboardActivity` 聚焦窗口内完成清空写入与读回复核并经既有请求/结果通道回传，或把读回 null 视为未验证返回 `false` 走告警路径；不得以 null 当空剪贴判已清空。

## 结论

- 本轮新发现：3 条，均为 important，全部锚定 AC-0003；AC-0001 观察掩码与 AC-0002 触控隔离在本轮复核成立。
- 未进表的提示：文件过大（`src/app/src/main/java/com/aiou/agent/input/android_text_sinks.kt` 548 行、本轮净增 21 行；`src/app/src/main/java/com/aiou/agent/input/text_input_router.kt` 572 行、本轮净增 21 行，均达 400 行提示阈值未达 800 行阻断阈值，按降级规则只在此列示）；圈复杂度（`executeRouteCascade` 手算约 18、本轮仍新增残留分支，建议后续拆分 `settle` 与告警拼装；`MouseMenuClipboardPaster.paste` 手算约 10，均不单独定级）；范围外观察（`ObservationTriage` 在显式请求图片或画面未变时优先返回 `STRUCTURE_AND_IMAGE`，自身窗口截图仍可能进入模型上下文——此为本 diff 未触及的既有通道且不在本轮 spec「无障碍观察摘要」范围内，见下方 follow-up；`PasteAttemptResult.Pasted` 默认 `residualCleared = true` 对自定义 `ClipboardPaster` 为 fail-open，当前生产唯一实现最终以拷贝覆写，无可观测路径，仅提示评估收紧默认）。
- 总体判断：AC-0003 存在异常出口漏清、复核假阳性与失败告警多终态丢失三处可观测缺陷，本轮判定 FAIL。
- 系统性 follow-up：经只读 `task.py list` 核对无等价现存 task；建议新立「自身窗口截图观察隔离核查」（slug `self_app_screenshot_isolation`，非阻断，先确认纳入 spec 范围），本轮三条 finding 须在本 task 内修复。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`observation_indexer.kt:82-84,101,133` 对自包可编辑节点在候选拷贝层清空 label/actualText 且与 `allowPasswordTargets` 无关，`accessibility_ui_observer.kt:84-96` 快照层 `actualText` 统一掩码，读屏/元素摘要/开放 API 观察文本均经索引层输出。
- AC-0002：TICK-VALID，re_verified。diff 未改护栏，`action_guardrails.kt:121-128,302-307` 与原子执行入口双层拦截自身窗口效应动作，仅放行 home/非自身 launch/finish/读等待，既有单测 `atomic_guard_policy_test.kt:105-108` 断言自应用 Tap 被禁，手动界面无改动。
- AC-0003：TICK-VOID，re_verified。f0001 异常出口漏清、f0003 后台读回恒空假阳性、f0002 多条终态回执丢失失败告警，打勾不成立。
- AC-0004：TICK-VALID，trust_prior。静态复核 diff 未改变节点直填/IME 直交/数字盘/软键盘的级联顺序与三态回读逻辑，自窗口掩码不影响其他应用回读；全量零回归结论依赖实施侧门禁回执（全量 test_cmd exit 0、双变体单测与 lint/组装全绿），本轮按静态审查未重跑。

coverage = 3 / 4

verdict: FAIL

## Round 2 (2026-12-10T18:58:39+08:00)

reviewed_scope: 1ce3cedc04c3d78f

### 前轮 finding 复核

- t0113_code_f0001：已消除。`src/app/src/main/java/com/aiou/agent/input/text_input_router.kt:116-137` 以 try/catch 包住写入后 attempt 块（含 sleeper、tap/longPress、锚点重读与 pollAndTapPasteMenu 内的定位器/fieldClearer），捕获后先 `clearSensitiveResidual()` 再 `throw error` 原样上抛；`ExecutorAborted` 为 Exception 子类（`src/app/src/main/java/com/aiou/agent/executor/pointer_executor.kt:10`），上层 `src/app/src/main/java/com/aiou/agent/agent/peripheral_actuator.kt:338` 仍按中止回执处理，不转为级联继续。正常出口 139-145 行清残留并覆写 `residualCleared`/拼告警原因，语义正确。
- t0113_code_f0002：已消除。`text_input_router.kt:378-379` combinedNote 已接入 Matched（387）、Unobservable（394）、MaskedNonEmpty（402）与最后可读路由分支（487-490）；NotPasted 清空失败在 455-457 行同步设置 pasteResidualNote，后续通道任一终态均带出告警，全通道失败抛错时 failures 本身含告警。combinedNote 去重复核：distinct 仅精确相等去重，但可达 primary（Matched 空串、Unobservable outcome.note、Masked 固定文案、lastMismatchNote 均为 evaluateReadback 产生的非空模板文案，515-518/532-535 行）均不含 pasteResidualNote 子串，无可达重复拼接；failures 拼接兜底仅在 lastMismatchNote 为空时触发，当前回读路径不可达。`ime_commit_and_readback.kt:209-219` formatHonestSummary 改为预览与 diagnosticNote 双渲染，预览不再遮蔽告警。
- t0113_code_f0003：后台聚焦路径已真修，边角未完全闭环（见 f0004/f0005）。后台经 `writeAndReturnFocus("")` 走瞬态页（`android_text_sinks.kt:469`），commitAndFinish 在页内 setPrimaryClip 后读回比对（517-519 行），聚焦触发读权限有效；超时/取消回路 fail-closed（441-455 行 cancel+clearText 返回 false，consumeResult 无结果返回 false，546-547 行），onDestroy 回调在 writeResults 写入之后触发（506、521-523 行），无假阳性。粘贴与清空两处写入均经 sensitivePlainClip 附 API 33+ 敏感标记（417-424 行）。

## Findings

### t0113_code_f0004 - 瞬态页未聚焦 fallback 提交使正常粘贴假阴性且已写残留不清空

- 严重度：important
- 锚点：AC-0003、AC-0004
- 位置：`src/app/src/main/java/com/aiou/agent/input/android_text_sinks.kt:488-520`（onResume 150ms fallback 提交与读回比对）；`src/app/src/main/java/com/aiou/agent/input/text_input_router.kt:113-115`（写入返回 false 直接 NotPasted）
- 问题：读回比对（519 行）对聚焦提交与 fallback 提交不加区分。窗口焦点在 onResume 后超过 150ms 未到达时 fallbackCommit 先行（491 行）：按本 task 已确认的前提，无焦点写剪贴板允许落盘而读被拒，setPrimaryClip 成功写入敏感文本后 getPrimaryClip 返回 null，`null == text` 为 false，writeAndReturnFocus 返回 false。paster 在 113-114 行将 false 一律当作未写入直接返回 NotPasted，不进入 try/catch 清空路径；router 侧该 reason 不含清空失败不设告警，后续通道成功时回执亦无残留告警，敏感文本滞留系统剪贴板；后续通道不可用时则第 2 级通道假阴性整单失败，构成既有链路回归。聚焦路径（497-498 行 onWindowFocusChanged 触发）不受影响，置信度中（150ms 内焦点未达的时序条件，低端/负载设备可达）。
- 建议：聚焦与 fallback 两类提交分语义--未聚焦提交只落盘不冒称已复核，或读回判定仅聚焦时计入成功条件；且 paster 对 writeAndReturnFocus 返回 false 时也尝试 clearSensitiveResidual 并将失败拼入告警（false 可能意味着已写入未复核），不得以 false 断言未写入。

### t0113_code_f0005 - 前台直查分支仍将读回 null 当空剪贴判已清空

- 严重度：minor
- 锚点：AC-0003
- 位置：`src/app/src/main/java/com/aiou/agent/input/android_text_sinks.kt:458-466`（`AndroidClipboardWriter.clearSensitiveResidual` 主线程分支，465 行）
- 问题：主线程分支以 `primaryClip?.getItemAt(0)?.coerceToText(...)?.toString().isNullOrEmpty()` 判定清空，读回 null（链路为空）时 isNullOrEmpty 为 true，与 f0003 的假阳性形状相同：主线程不等于窗口聚焦（后台服务主线程未聚焦时读仍被拒），写入被静默拒绝而读回 null 时误报已清空。当前生产粘贴器在后台线程调用本通道（432-435 行 writeAndReturnFocus 禁止主线程），该分支仅测试/直调可达，故定 minor 而非阻断。
- 建议：要求读回显式为空文本才判成功，null 读回按未验证返回 false（fail-closed），或统一转后台走瞬态页路径。

## 结论

- 前轮复核：f0001 已消除，f0002 已消除，f0003 后台聚焦主路径已消除（边角由 f0004/f0005 记录）。
- 本轮新发现：2 条（important 1、minor 1）。
- 未进表的提示：文件过大（`text_input_router.kt` 588 行净增 37、`android_text_sinks.kt` 556 行净增 29，均达 400 行提示阈值未达 800 行阻断阈值）；圈复杂度（`executeRouteCascade` 手算约 20、`MouseMenuClipboardPaster.paste` 约 11，均只提示）；PasteAttemptResult.Pasted 默认 `residualCleared=true`（text_input_router.kt:84）与 ClipboardWriter 默认 false（73-74 行）不一致仍存，生产 MouseMenu 路径以 copy 覆写（141 行）、自定义 ClipboardPaster 当前仅测试替身，沿 Round 1 结论仅提示；超时后迟到提交写入无人消费的 writeResults 条目为既有模式，本轮清空复用同通道后略放大，仅提示。
- 总体判断：AC-0003 核心路径三处缺陷已修复，但 f0004 的未聚焦提交边角使已写残留不清空且无告警，本轮判定 FAIL。
- 系统性 follow-up：无新增；Round 1「自身窗口截图观察隔离核查」建议（slug `self_app_screenshot_isolation`，非阻断）保留不变。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`observation_indexer.kt:82-84` 自包可编辑节点在候选拷贝层置掩码且与 allowPasswordTargets 无关，`accessibility_ui_observer.kt:91` 快照层 actualText 同步掩码，本轮未改动该两处。
- AC-0002：TICK-VALID，re_verified。护栏未改动，`action_guardrails.kt:121` 前台为自包时非放行动作拦截，手动界面无改动。
- AC-0003：TICK-VOID，re_verified。f0001/f0002/f0003 核心路径已修复，但 f0004 显示瞬态页 fallback 未聚焦提交时粘贴文本已落盘却不清空、无告警，打勾不完全成立。
- AC-0004：TICK-VOID，re_verified。级联顺序与三态回读未变，但 f0004 的读回比对收紧使第 2 级通道在焦点迟达时假阴性，实施侧全量门禁 exit 0 不覆盖该时序边角，零回归声明不完全成立。

coverage = 4 / 4

verdict: FAIL

## Round 3 (2026-12-10T19:05:21+08:00)

reviewed_scope: e7f57f3b01c45e30

### 前轮 finding 复核

- t0113_code_f0004：已消除。`src/app/src/main/java/com/aiou/agent/input/android_text_sinks.kt:480,498-502,512-530` 提交分语义属实：`fallbackCommit` 以 `fromFocus=false`、焦点回调以 `fromFocus=true` 入口，`AtomicBoolean` CAS（513 行）与回调移除（514 行）保证单次提交；聚焦分支在页内 `setPrimaryClip` 后读回比对（521-523 行），未聚焦分支只以写入无异常判落盘（524-528 行），manager 缺失或抛异常仍判 false（518-519、529 行）。聚焦迟达时序下 150ms fallback 先行落盘并经 `consumeResult`（555-556 行）回 `true`，paster 继续长按粘贴（`text_input_router.kt:123-135`），最终由字段三态回读核验上屏（386-418 行），不再以无焦点读回 null 假阴性整单失败；若静默未落盘则回读不匹配继续级联或不可观测停机，不冒称匹配。`write=false` 出口已同态收口：113-120 行先 `clearSensitiveResidual()`、失败才拼「剪贴板残留清空失败」，router 458-462 行据此同步 `pasteResidualNote`，经 `combinedNote`（383-384 行）进入 Matched/Unobservable/MaskedNonEmpty（392、399、407 行）与最后可读分支（492-495 行），全通道失败时亦在异常 `failures` 中（500-502 行）；与正常出口 144-149 行语义一致。
- t0113_code_f0005：已消除。`android_text_sinks.kt:458-469` 主线程分支改后 fail-closed：manager 缺失回 false（463 行）、写入后读回 clip 为 null 回 false（466 行）、`itemCount>0` 无条目回 false（467 行），仅条目文本显式为空才判true，异常经 `runCatching` 回 false（469 行）；后台分支仍经瞬态页路径（472 行）。

## Findings

无（本轮 0 条）。

## 结论

- 前轮复核：t0113_code_f0004、t0113_code_f0005 均以当前 diff/代码核实真修，不采信处置表自述。
- 本轮新发现：0 条。
- 未进表的提示：文件过大（`android_text_sinks.kt` 565 行、`text_input_router.kt` 593 行，均达 400 行提示阈值未达 800 行阻断阈值，相对锚点净增 38/42 行）；圈复杂度（`executeRouteCascade` 手算约 20、`MouseMenuClipboardPaster.paste` 约 11，仅提示，无新增分支漏处理）；复核缝隙两处仅提示不升级——清空写入复用同一 writer 时 fallback 分支以写入无异常为准未读回复核，常态无焦点写入可落盘且粘贴文本由后续字段回读兜底、静态静默拒绝时本次文本亦未落盘，未见可观测泄漏路径，后续可收紧为已验证/仅落盘/失败三态；主线程分支条目存在但 `coerceToText` 为 null 时仍被 `isNullOrEmpty` 吞为已清空（467-468 行），文本条目回读非空故无敏感泄漏路径，建议改显式 `==""` 比对；`PasteAttemptResult.Pasted` 默认 `residualCleared=true`（`text_input_router.kt:84`）仍存，生产路径在 146 行恒以 copy 覆写，仅提示。
- 总体判断：f0004 的 fallback 假阴性与 write=false 漏清、f0005 的主线程 null fail-open 均已消除，修复未引入新的可观测缺陷；本轮静态审查未重跑门禁（实施侧全量 `test_cmd` exit 0 为准），判定 PASS。
- 系统性 follow-up：无新增；Round 1「自身窗口截图观察隔离核查」建议（slug `self_app_screenshot_isolation`，非阻断）保留不变。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`observation_indexer.kt:82-84,101` 自包可编辑节点候选层置掩码且不受 `allowPasswordTargets` 放行影响，`accessibility_ui_observer.kt:91` 快照层 `actualText` 同步掩码，本轮未改动该两处。
- AC-0002：TICK-VALID，re_verified。`action_guardrails.kt:121` 前台为自包时非放行动作拦截未改动，用户手动界面无改动。
- AC-0003：TICK-VALID，re_verified。`sensitivePlainClip`（`android_text_sinks.kt:417-424`）API 33+ 附敏感标记；聚焦提交页内读回比对（521-523 行）、未聚焦只落盘（524-528 行）；paster 正常/异常/write=false 三出口均清残留并拼告警（`text_input_router.kt:113-150`），router 全终态透传告警（383-407、458-495 行），主线程清空 fail-closed（`android_text_sinks.kt:458-469`）。
- AC-0004：TICK-VALID，trust_prior。静态复核级联顺序与三态回读未变、残留 plumbing 不改变通道语义且 f0004 假阴性已消除；全量零回归结论依赖实施侧门禁回执（全量 test_cmd exit 0），本轮按静态审查未重跑。

coverage = 3 / 4

verdict: PASS
