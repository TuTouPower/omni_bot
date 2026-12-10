# Task spec

## 背景

- 现象：t0112 Round 3 测试审查指出宿主过期接线无直达用例（minor）：纯函数过期边界已测，宿主两续跑入口墓碑守卫与时间戳写入仅静态核实。
- 影响：仅测试覆盖完整性。过期不产生未授权下发（方向保守）；纯函数边界与门禁授权逻辑已有直达锁定。
- 根因：`StandaloneAgentHost` 为进程级单例宿主，既有测试树无其续跑入口直达范式（需 Robolectric 宿主夹具 + sessionFlow 状态注入）。已扫同类位点：本仓宿主入口测试均经开放 API 与运行时替身间接覆盖，无 ASKING 过期场景先例。
- 测试缺口：应补宿主层用例：ASKING 置不可逆问题并回拨时钟越 TTL → 打字续跑被拒且墓碑置位、迟到回答不再续跑、API 任务记录终态化（blocked_decision + blockedReason）；并补控制器分流两半边（过期终态化 vs 忙碌拒绝保留 ask_user 可重试）直达用例。须覆盖 `standalone_agent_host.kt` 过期守卫与 `open_api_controller.kt` 终态化分支。
- 线索：t0112_test_f0005（t0112 Round 3 测试审查 minor）。
