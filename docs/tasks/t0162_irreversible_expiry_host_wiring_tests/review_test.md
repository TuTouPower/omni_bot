# Task review t0162（reviewer_focus: 测试）

- task：`t0162_irreversible_expiry_host_wiring_tests`
- spec：`docs/tasks/t0162_irreversible_expiry_host_wiring_tests/task.md`
- diff_anchor：`b96323fba4ea33cb1542dbe5a61d768dcd93c7c9`
- target：`git diff b96323fba4ea33cb1542dbe5a61d768dcd93c7c9`
- round：1
- reviewed_at：2026-12-11T03:31:43+08:00

## Round 1 (2026-12-11T03:31:43+08:00)

reviewed_scope: 63733d43fa523bea

## Findings

无（0 条）。危险模式扫描（恒真断言、删/反转 expect、注释断言、弱化断言、删测试、`.skip`/`.only`/`@Ignore`、静默错误抑制、阈值掩盖、条件跳过、程序赋值冒充交互）对两测试文件 diff 逐项核对：零删除行，全部为新增断言，无命中。

## 结论

- 改测方向复核：无迁就实现的改测。`open_api_server_test.kt` 既有断言零改动；`FakeRuntime` 仅增量加 `followUpAccepted = true` 与 `expiredFlag = false` 默认值（`open_api_server_test.kt:47-48`），使 `submitFollowUp` 默认行为与改造前恒接受一致（76-81 行），`expiredFlag = false` 与接口默认实现同义（`open_api_runtime.kt:37`），既有以 `submitFollowUp` 恒真为前提的用例语义不变。
- 宿主侧生产路径核对：夹具问题经生产生成器 `confirmationQuestion(DELETE)` 产生（`irreversible_expiry_host_test.kt:50-51`），过期时刻由真实常量计算 `now - CONFIRMATION_TTL_MS - 1000`（53-54 行，常量与 `>=` 边界在 `irreversible_action_gate.kt:159,165`）；注入后先以生产谓词 `wasIrreversibleConfirmationExpired()` 前置断言过期成立（59 行），再驱动真实入口 `submitFollowUpForApi`/`submitTypedFollowUp`，断言落在可观察状态：拒绝返回值、回调未触发、墓碑 `irreversibleExpired`、HANDOFF 相位、打字入口精确状态串（64-69、76-84、92-96 行）。单例经 `resetForTest` 于 setUp/tearDown 隔离（30-39 行），不污染同类用例。新鲜确认与普通问题过期均为假的负例（100-108 行）锁定谓词不误判。
- 控制器侧生产路径核对：两例均经真实 loopback HTTP 服务发 POST/GET 请求（`open_api_server_test.kt:880-894,901-917`），断言落在 HTTP 响应与任务记录：过期半边 409 后 GET 得 `blocked_decision`、精确 `blocked_reason`、「finished_at_ms 非空」；忙碌半边 409 后 GET 仍 `ask_user` 且保留 `pending_question`，置接受后补答得 202。`FakeRuntime` 仅替换 `OpenApiRuntime` 既定边界（控制器与 HTTP 服务为真实生产实现，收窄分支在 `open_api_controller.kt:361-378`），`expiredFlag` 注入的是该边界输入而非断言本身；宿主侧同名谓词已由宿主直达用例锁定，分工覆盖完整链。删除 364 行过期守卫时忙碌半边必红，删除终态化写入时过期半边必红，变异敏感成立。
- 本轮为静态审查：未复跑 gradle，AC 行均以代码与断言静态核对为据（含上条对 diff、生产守卫与接口默认值的逐行查证）。
- 本轮新发现：0 条
- 未进表的提示：无
- 总体判断：新增用例真实触达宿主过期守卫与控制器分流两半边，断言均为行为级，既有测试语义无弱化，PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。API 入口过期拒绝且墓碑置位、HANDOFF、回调零触发（`irreversible_expiry_host_test.kt:57-70`），迟到回答二次调用仍拒绝（72-85 行），打字入口精确状态串拒绝并置墓碑（87-97 行），过期经真实 TTL 常量注入且前置谓词断言成立（53-59 行）。
- AC-0002：TICK-VALID，re_verified。过期拒绝经真实 HTTP 终态化 `blocked_decision` + 精确 `blocked_reason`（`open_api_server_test.kt:876-895`），非过期忙碌拒绝保留 `ask_user` 与待答问题且重试 202（897-918 行），两半边均有直达断言且对控制器守卫变异敏感。
- AC-0003：TICK-VALID，re_verified。diff 零生产代码改动、测试文件零删除行，`FakeRuntime` 默认值保持既有续跑语义（`open_api_server_test.kt:47-48,76-83`），既有纯函数过期边界与门禁授权用例文件不在 diff 内、断言未动。

coverage = 3 / 3

verdict: PASS
