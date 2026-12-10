# Task review t0162（reviewer_focus: 代码）

- task：`t0162_irreversible_expiry_host_wiring_tests`
- spec：`docs/tasks/t0162_irreversible_expiry_host_wiring_tests/task.md`
- diff_anchor：`b96323fba4ea33cb1542dbe5a61d768dcd93c7c9`
- target：`git diff b96323fba4ea33cb1542dbe5a61d768dcd93c7c9`
- round：1
- reviewed_at：2026-12-11T03:32:18+08:00

## Round 1 (2026-12-11T03:32:18+08:00)

reviewed_scope: 63733d43fa523bea

## Findings

无（0 条）。

## 结论

- 前轮 finding 复核：Round 1，无前轮。
- 本轮新发现：0 条。
- 宿主用例非空壳：`irreversible_expiry_host_test.kt:50-54` 生成含过期标记的问题且时间戳回拨 `CONFIRMATION_TTL_MS + 1_000`，`:59` 先断言 `wasIrreversibleConfirmationExpired()=true`；生产守卫 `standalone_agent_host.kt:834-836` 与 `:1053-1056` 在 `startGoalForApi`（`:845`）/`startGoal`（`:1065`）之前直接返回，过期路径确定性不续跑；墓碑状态仅由 `expireIrreversibleConfirmation()`（`:815-821`）产生，二次迟到回答命中墓碑早返回（`:832`）。打字入口断言精确过期状态串与墓碑（`irreversible_expiry_host_test.kt:94-96`）。
- 单例隔离：`irreversible_expiry_host_test.kt:30-39` setUp/tearDown 均 `resetForTest()`；生产重置清 `taskRunning` 并将 `sessionFlow` 复位为默认状态（`standalone_agent_host.kt:2360,2373`，默认 `irreversibleExpired=false`，`live_session_state.kt:26`），无跨用例墓碑残留。
- 控制器分流直达：`FakeRuntime` 默认值保持既有用例语义（`followUpAccepted=true`、`expiredFlag=false`，与接口默认无过期语义一致，`open_api_runtime.kt:37`）；`finish()` 置 `busy=false`（`open_api_server_test.kt:319-322`）使两用例绕过前置忙碌检查、真实进入 `submitFollowUp=false` 分支（`open_api_controller.kt:361-378`）：过期侧终态化 `blocked_decision` + `blockedReason` + `finished_at_ms`（`open_api_server_test.kt:892-894`），非过期侧保留 `ask_user`/`pending_question` 且重试 202（`:912-917`）。
- 生产零改动：diff 仅 `task.md`/`progress.md` 与两测试文件，无 `src/main` 改动，TTL 与纯函数语义未动（`irreversible_action_gate.kt:159-165`）。
- 未进表的提示：`open_api_server_test.kt` 1534 行为既有大文件（≥1200 测试阈值），本 task 净增约 49 行，未直接造成可观测缺陷，不出 finding；新增函数圈复杂度均 \<10。安全、正确性、契约·Breaking、性能·资源、架构·可维护性、健壮性·可观测、文档·规格一致性七视角已扫，无命中。
- 总体判断：宿主接线与控制器分流两半边均真实触达生产守卫，AC 打勾成立。
- 系统性 follow-up：无。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`irreversible_expiry_host_test.kt:57-97` API 与打字两入口过期拒绝、墓碑置位、二次迟到回答不续跑，守卫位于 `standalone_agent_host.kt:834-836,1053-1056`。
- AC-0002：TICK-VALID，re_verified。`open_api_server_test.kt:877-918` 过期终态化 `blocked_decision` 与忙碌拒绝保留 `ask_user` 可重试两半边直达，分支位于 `open_api_controller.kt:361-378`。
- AC-0003：TICK-VALID，re_verified。静态复验：diff 无生产文件改动，既有纯函数边界用例 `irreversible_action_gate_test.kt:174-193` 原样保留，新增新鲜/普通问题负向断言在 `irreversible_expiry_host_test.kt:99-108`。

coverage = 3 / 3

verdict: PASS
