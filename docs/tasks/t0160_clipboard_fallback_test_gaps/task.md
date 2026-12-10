# Task spec

## 背景

- 现象：t0113 Round 3 测试审查指出两处测试缺口（minor，不阻断交付）：瞬态页未聚焦 fallback 提交分语义无测试触发；主线程清空分支读回 null 的 fail-closed 分支无测试。
- 影响：仅测试覆盖完整性。生产粘贴器恒在后台线程调用（走瞬态页聚焦路径，已有 `SelfUiIsolationTest` 与 `AndroidTextSinksTest` 双锁定）；fallback 语义与主线程分支已由代码审查逐行核验，无可观测泄漏路径。
- 根因：Robolectric 影子无窗口焦点门控，fallback 与聚焦提交在夹具中无法区分；ShadowClipboardManager 恒返回刚写入的剪贴，无法构造读回 null 场景。已扫同类位点：本仓其余剪贴板测试均走同一影子模型，无现成 null 读回夹具。
- 测试缺口：应补两类夹具：(1) 驱动 `TransientClipboardActivity` 仅 create/resume 不触发焦点、推进 looper 时钟越过 150ms fallback，断言剪贴已落盘；(2) 以可控 `ClipboardManager` 替身（或影子重置）构造读回 null，断言主线程分支返回 false。须覆盖 `android_text_sinks.kt` fallback 提交分支与 `clearSensitiveResidual` 主线程分支。
- 线索：t0113_test_f0004、t0113_test_f0005（Round 3 测试审查 minor）。
