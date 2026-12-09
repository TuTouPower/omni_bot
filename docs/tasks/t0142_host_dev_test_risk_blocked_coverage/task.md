# Task spec

## 背景

- 现象：`StandaloneAgentHost.executeAtomicAction` 在 DEV_TEST 模式围栏拒绝时会构造 `ActionErrorCode.RISK_BLOCKED`，但该分支没有宿主级 `error.code` 断言；其余三处 BUSY/RISK_BLOCKED 构造已有宿主级断言（t0135 补齐），且控制器层有文案无关的双向映射测试。
- 影响：DEV_TEST 围栏分支（风险拦截关闭时前台包不在允许清单）若误填错误码或漏填，API 状态码会从 403 静默降级为 400，现无测试拦截；行为面仅限该分支的原因文案与错误码，不影响围栏本身的拒绝动作（有独立围栏用例覆盖）。
- 根因：该分支的作用域（scopeMode）经 `LocalAgentStore + AndroidKeystoreSecretStore` 真实配置加载得到，JVM/Robolectric 测试下默认回落 DAILY，缺少可注入的 seam，是测试可达性缺口而非已确认的行为缺陷；同类已确认位点仅此一处。
- 测试缺口：现有测试漏过该分支的错误码构造；应补宿主级断言（错误码 RISK_BLOCKED + 非 ok + 原因文案），须在给作用域来源预留可测试接缝（或等价手段）后覆盖，且不得把生产接缝扩散成业务配置项。
- 线索：无复现脚本；缺口定位见 t0135 test reviewer Round 2 `t0135_test_f0008`。
