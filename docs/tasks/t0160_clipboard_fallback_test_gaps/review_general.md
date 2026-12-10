# Task review t0160（reviewer_focus: 通用）

- task：`t0160_clipboard_fallback_test_gaps`
- spec：`docs/tasks/t0160_clipboard_fallback_test_gaps/task.md`
- diff_anchor：`317417c5b74256ac06fb7e5d0bbc7f5ddba44b6d`
- target：`git diff 317417c5b74256ac06fb7e5d0bbc7f5ddba44b6d`
- round：1
- reviewed_at：2026-12-11T02:54:18+08:00

reviewed_scope: f4fd6855ac28625b

## Round 1 (2026-12-11T02:54:18+08:00)

reviewed_scope: f4fd6855ac28625b

静态审查（未跑 gradle）。diff 仅 `AndroidTextSinksTest.kt`、`SelfUiIsolationTest.kt` 两测试文件及 `task.md` 打勾、`progress.md` 状态行；相对锚点无 `src/app/src/main` 改动，test-only 声称静态成立。

fallback 归因链：生产仅两处提交调用方——`onWindowFocusChanged` 焦点路径（`android_text_sinks.kt:498-503`，`fromFocus=true`）与 `onResume` 投递 150ms 的 `fallbackCommit`（`android_text_sinks.kt:24,480,491-495`，`fromFocus=false`）；新用例全程无 `onWindowFocusChanged` 调用，`visible()` 先于 `resume()` 保证 decorView 已attach 使 `postDelayed` 落入主 looper，并以 idle 前 `assertFalse(isFinishing)`（`AndroidTextSinksTest.kt:400`）排除同步焦点提交。Robolectric 4.14.1（锁定版本，`src/app/build.gradle.kts:150`）字节码静态核实：`ActivityController.visible()` 仅 `runPaused(makeVisible)` 后两次 `idleIfPaused()` 冲刷，`resume()` 仅 `invokeWhilePaused(onResume)`，二者均不调用 `windowFocusChanged`（该投递仅控制器显式方法触发，仓内别处无自动焦点门控，与 spec 上下文区「Robolectric 无焦点门控」一致）。

主线程分支归因链：Robolectric 测试线程即主 looper 线程，`clearSensitiveResidual()`（`android_text_sinks.kt:459`）走主线程分支而非后台瞬态页路径；同文件既有用例（`SelfUiIsolationTest.kt:302`）在同一测试线程断言返回 `true`，仅主线程直查路径可达，锁定该线程前提。`assertNull(manager.primaryClip)`（`SelfUiIsolationTest.kt:314`）证明影子已作用于 writer 经 `getSystemService`（`android_text_sinks.kt:462`）取得的同一 `ClipboardManager` 实例，读回 null 命中 `?: return false`（`android_text_sinks.kt:466`）；用例体 `setPrimaryClip`（`:313`）在 runCatching 之外无异常，与分支内 `setPrimaryClip("")`（`:464`）同形同实例，false 不能归因于写入异常吞噬。

## Findings

### t0160_gen_f0001 - fallback 分支区分仅靠 idle 前断言，排队焦点投递下不可辨

- 严重度：minor
- 锚点：AC-0001（fallback 分支归因残余脆弱性；当前锁定版本已静态排除，不阻断）
- 位置：`src/app/src/test/java/com/aiou/agent/input/AndroidTextSinksTest.kt:400-401`；对照 `src/app/src/main/java/com/aiou/agent/input/android_text_sinks.kt:521-528`
- 问题：两分支在 Robolectric 下可观察输出同形——焦点分支读回等于暂存文本时 `ok=true`（`:523`），fallback 分支写入无异常即 `ok=true`（`:527`），故 `consumeResult`/落盘断言本身不区分分支，区分全靠 idle 前 `assertFalse(isFinishing)`；若后续 Robolectric 版本在 `idleFor(200ms)` 期间排队投递焦点回调，测试仍全绿但实际走焦点路径，AC-0001 静默失守。当前 4.14.1 已核实无自动焦点投递，故仅记 minor。
- 建议：`idleFor` 拆两段——先推进 149ms 断言仍未 finishing 且暂存未消费，再越过 150ms 断言提交，把提交时刻钉进 fallback 时窗；或前置 `hasWindowFocus()==false` 断言登记无焦点前提。

## 结论

- 前轮 finding 复核：不适用（Round 1）
- 本轮新发现：1 条（minor）
- 未进表的提示：失败路径 `destroy()` 无 try/finally 与既有焦点用例同形（`AndroidTextSinksTest.kt:362`），靠 Robolectric sandbox 按用例重置静态表隔离，暂存/回调表泄漏不跨用例；安全、性能、契约破坏视角扫 diff 无命中（test-only 无生产面）。虚拟时钟推进（200ms 越 150ms 时窗）为确定性推进，无墙钟 flakiness；影子 `@Config` 仅作用于单个方法（`SelfUiIsolationTest.kt:308`），邻近用例不受影响。
- 总体判断：两条新用例断言均触达可观察行为（finishing 时序、回调、consumeResult、剪贴落盘、暂存/结果表清零、主线程 false），无假绿与 mock 被测逻辑，生产代码零改动；仅 f0001 一条非阻断 minor。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。用例无焦点调用且 idle 前断言未 finishing，`idleFor(200ms)` 越过 150ms 后 finishing/回调/consumeResult/落盘/双表清零全断言，Robolectric 4.14.1 字节码核实 `visible()`/`resume()` 不投递焦点，提交只能归因 `fallbackCommit`（`fromFocus=false`）。
- AC-0002：TICK-VALID，re_verified。测试线程为主 looper 且邻近 `true` 用例锁定主线程分支，`assertNull` 证明影子作用于同一 `ClipboardManager` 实例，读回 null 命中主线程分支 `return false` 不冒称已清空。
- AC-0003：TICK-VALID，trust_prior。静态审查未重跑 gradle，依赖实施侧全量 `test_cmd` 回执（481 单测双变体 + 416 contract 通过）；diff 仅两测试文件改动、生产代码零改动已静态核实。

coverage = 2 / 3

建议合并前人工抽查 trust_prior 项

verdict: PASS

## Round 2 (2026-12-11T02:56:21+08:00)

reviewed_scope: 1cee8d01b5fde810

静态审查（未跑 gradle）。相对锚点 diff 仍仅两测试文件、`task.md` 打勾、`progress.md` 状态/处置与本报告，无未跟踪交付文件，`src/app/src/main` 零改动（test-only 与 spec 非范围一致）；三条 AC 均已打勾（`task.md` 契约区）。

## Findings

无新 finding。

## 结论

- 前轮 finding 复核：`t0160_gen_f0001` 已消除。修复已落位且未采信处置表自述：保留 idle 前 `assertFalse(isFinishing)`（`src/app/src/test/java/com/aiou/agent/input/AndroidTextSinksTest.kt:400`），新增两段推进——`idleFor(149ms)` 后仍 `assertFalse(isFinishing)`（`:402-403`）、再 `idleFor(2ms)` 后 `assertTrue(isFinishing)`（`:404-405`），此后才断言回调/`consumeResult`/剪贴落盘/双表清零（`:408-413`）。生产时窗静态核对：`FALLBACK_COMMIT_DELAY_MS = 150L`（`src/app/src/main/java/com/aiou/agent/input/android_text_sinks.kt:24`），`onResume` 以该延迟投递 `fallbackCommit`（`:480,494`），焦点路径仅 `onWindowFocusChanged` 触发（`:498-503`）。149ms 未提交 + 累计 151ms 提交把提交时刻钉进 fallback 时窗：期间排队投递的焦点回调若已执行，149ms 处断言即失败，Round 1 指出的静默走焦点路径假绿场景被关闭。`progress.md` Round 1 处置表已记 `t0160_gen_f0001` 为已修（minor），与代码落位一致。
- 本轮新发现：0 条。修复引入面（`Looper`/`Duration` 导入与两段 `idleFor`）无恒真断言、跳过或弱化，断言强度不降；安全、性能、契约破坏视角扫 diff 无命中（test-only）。
- 未进表的提示：无
- 总体判断：Round 1 唯一 minor 已真实修复，无未解决 critical/important，三条 AC 打勾均成立。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。用例无焦点调用，149ms 未 finishing、累计 151ms 越过 150ms 生产时窗后才 assertTrue finishing 并断言回调、`consumeResult`、剪贴落盘可读回与双表清零（`AndroidTextSinksTest.kt:400-413`；`android_text_sinks.kt:24,494`）。
- AC-0002：TICK-VALID，re_verified。影子使 `getPrimaryClip()` 恒 null（`SelfUiIsolationTest.kt:342-347`），`assertNull` 后主线程 `clearSensitiveResidual()` 断言 false（`:307-317`），同文件邻近用例 `:300-304` 在同一测试线程断言 true 锁定主线程分支前提。
- AC-0003：TICK-VALID，trust_prior。静态审查未重跑 gradle，依赖实施侧全量与定向测试回执；diff 仅两测试文件改动、生产代码零改动已静态核实。

coverage = 2 / 3

建议合并前人工抽查 trust_prior 项

verdict: PASS
