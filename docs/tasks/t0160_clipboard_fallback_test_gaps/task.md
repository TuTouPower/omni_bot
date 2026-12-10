# Task spec

## 背景

- 现象：t0113 Round 3 测试审查指出两处测试缺口（minor，不阻断交付）：瞬态页未聚焦 fallback 提交分语义无测试触发；主线程清空分支读回 null 的 fail-closed 分支无测试。
- 影响：仅测试覆盖完整性。生产粘贴器恒在后台线程调用（走瞬态页聚焦路径，已有 `SelfUiIsolationTest` 与 `AndroidTextSinksTest` 双锁定）；fallback 语义与主线程分支已由代码审查逐行核验，无可观测泄漏路径。
- 根因：Robolectric 影子无窗口焦点门控，fallback 与聚焦提交在夹具中无法区分；ShadowClipboardManager 恒返回刚写入的剪贴，无法构造读回 null 场景。已扫同类位点：本仓其余剪贴板测试均走同一影子模型，无现成 null 读回夹具。
- 测试缺口：应补两类夹具：(1) 驱动 `TransientClipboardActivity` 仅 create/resume 不触发焦点、推进 looper 时钟越过 150ms fallback，断言剪贴已落盘；(2) 以可控 `ClipboardManager` 替身（或影子重置）构造读回 null，断言主线程分支返回 false。须覆盖 `android_text_sinks.kt` fallback 提交分支与 `clearSensitiveResidual` 主线程分支。
- 线索：t0113_test_f0004、t0113_test_f0005（Round 3 测试审查 minor）。

## 契约区

### 范围

- 补两类 Robolectric 夹具直达 `android_text_sinks.kt`：(1) `TransientClipboardActivity` 仅 create/resume 不聚焦、推进 looper 时钟越过 150ms fallback，断言 fallback 提交已落盘；(2) 以可控 `ClipboardManager` 替身（或影子重置）构造读回 null，断言 `clearSensitiveResidual` 主线程分支返回 false。

### 非范围

- 不改粘贴/清空生产逻辑与时序参数（夹具暴露缺陷另立 bug 草稿）。
- 不扩其他剪贴板面。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [ ] AC-0001：新增用例驱动瞬态页未聚焦并推进时钟越过 fallback 延迟，断言 fallback 提交分支执行且剪贴内容已落盘可读回。
- [ ] AC-0002：新增用例构造主线程读回 null，断言 `clearSensitiveResidual` 返回 false 且不冒称已清空。
- [ ] AC-0003：既有 `SelfUiIsolationTest`/`AndroidTextSinksTest` 与全量 JVM 单测不回归。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

全部 AC 可自动测试。

## 上下文区

- 关联 spec：docs/specs/lan_bridge_fleet_control.md
- 来源：t0113 Round 3 测试审查 t0113_test_f0004、t0113_test_f0005

### 有意不测

- 真机窗口焦点时序：Robolectric 无焦点门控，以时钟推进替代并登记语义等价边界。

### 测试策略

- Robolectric 定向用例（时钟推进 + 可控 ClipboardManager 替身）+ `:app:testStandaloneDebugUnitTest` 全量回归。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

无

### 风险与回退

- 风险：影子/替身与生产 `ClipboardManager` 接口漂移致用例脆弱（以最小替身面收窄）。
- 回退：删除新增用例。

### 依赖与约束

无

### Finalization 时更新的 blueprint

- 无
