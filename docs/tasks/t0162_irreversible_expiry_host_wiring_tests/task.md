# Task spec

## 背景

- 现象：t0112 Round 3 测试审查指出宿主过期接线无直达用例（minor）：纯函数过期边界已测，宿主两续跑入口墓碑守卫与时间戳写入仅静态核实。
- 影响：仅测试覆盖完整性。过期不产生未授权下发（方向保守）；纯函数边界与门禁授权逻辑已有直达锁定。
- 根因：`StandaloneAgentHost` 为进程级单例宿主，既有测试树无其续跑入口直达范式（需 Robolectric 宿主夹具 + sessionFlow 状态注入）。已扫同类位点：本仓宿主入口测试均经开放 API 与运行时替身间接覆盖，无 ASKING 过期场景先例。
- 测试缺口：应补宿主层用例：ASKING 置不可逆问题并回拨时钟越 TTL → 打字续跑被拒且墓碑置位、迟到回答不再续跑、API 任务记录终态化（blocked_decision + blockedReason）；并补控制器分流两半边（过期终态化 vs 忙碌拒绝保留 ask_user 可重试）直达用例。须覆盖 `standalone_agent_host.kt` 过期守卫与 `open_api_controller.kt` 终态化分支。
- 线索：t0112_test_f0005（t0112 Round 3 测试审查 minor）。

## 契约区

### 范围

- 补宿主层过期接线直达用例：ASKING 置不可逆问题并回拨时钟越 TTL 后打字续跑被拒且墓碑置位、迟到回答不再续跑、API 任务记录终态化（`blocked_decision` + blockedReason）；补控制器分流两半边直达（过期终态化 vs 忙碌拒绝保留 `ask_user` 可重试）。覆盖 `standalone_agent_host.kt` 过期守卫与 `open_api_controller.kt` 终态化分支。

### 非范围

- 不改生产逻辑、TTL 数值与纯函数过期边界语义（暴露缺陷另立 bug 草稿）。
- 不跑真机。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [ ] AC-0001：宿主用例断言 ASKING 不可逆问题过期后打字续跑被拒、墓碑置位、迟到回答不续跑。
- [ ] AC-0002：过期任务记录终态化为 `blocked_decision` 且 blockedReason 明示过期；忙碌拒绝分支任务仍 `ask_user` 可重试，两半边均有直达断言。
- [ ] AC-0003：既有纯函数过期边界与门禁授权用例不回归。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

全部 AC 可自动测试（Robolectric 宿主夹具 + 可控时钟）。

## 上下文区

- 关联 spec：docs/specs/lan_bridge_fleet_control.md
- 来源：t0112 Round 3 测试审查 t0112_test_f0005

### 有意不测

- 真机时钟回拨：以可控时钟注入替代。

### 测试策略

- 新增宿主直达 Robolectric 用例 + 控制器分流用例；`:app:testStandaloneDebugUnitTest` 定向与全量回归。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

无

### 风险与回退

- 风险：进程级单例宿主状态注入污染其他用例（用例隔离重置）。
- 回退：删除新增用例。

### 依赖与约束

无

### Finalization 时更新的 blueprint

- 无
