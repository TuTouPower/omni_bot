# Task spec

## 背景

- 来源：task-auto-run 整链执行期间实测——单 worker 全量 `:app:testStandaloneDebugUnitTest` 多次堆溢出（OOM）与执行器队列卡死（SDK Main Thread OOM 后主线程阻塞于满队列），分片 8 包独立 worker 每次全绿；t0179/t0180/t0184 门禁阶段均复现，属可自主修复的测试基础设施真问题。
- 内容：全量套件约 880 项在默认 512 MiB 测试堆单 worker 内累计 Robolectric 多 SDK 沙箱后易 OOM。根因是测试堆上限与单 worker 常驻沙箱总量不匹配，而非个例测试泄漏（同一代码分片恒绿、整套随机点位 OOM）。修法限定测试任务配置（堆上限提高至可容纳常驻沙箱的量级，必要时辅以 forkEvery 分片），不改任何测试断言与生产代码。

## 契约区

### 范围

- 仅修改 `src/app/build.gradle.kts` 的 unitTests 配置（堆上限，必要时 forkEvery），使单次完整 `:app:testStandaloneDebugUnitTest` 调用稳定跑完。
- 验证口径：整套单调用连续两次通过（无 OOM/执行器卡死），且分片结果与此前一致（无测试被跳过、过滤或弱化）。

### 非范围

- 不改任何测试源码、断言与生产代码；不拆分/减少用例数。
- 不处理 CI 环境本身（本机 OrbStack/本地 Gradle daemon 内存不在范围）。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [ ] AC-0001：单次完整 `:app:testStandaloneDebugUnitTest` 调用连续两次构建成功，无 OutOfMemoryError、无测试执行器非零退出。
- [ ] AC-0002：完整套件用例数与分片合计一致（无用例被过滤/跳过增加），且全部通过。
- [ ] AC-0003：改动仅限测试任务配置（build.gradle.kts 的 unitTests 段），无生产代码与测试源码变更。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

- 全部 AC 可自动测试：两次整套调用结果与测试报告计数直接验证。

## 上下文区

- 关联 spec：无
- 来源：t0179/t0180/t0184 执行期间实测（单 worker OOM 多次复现）

### 有意不测

- 无单独分支略过项。

### 测试策略

- 两次连续单调用整套 `:app:testStandaloneDebugUnitTest`；与分片历史计数对照。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

- 无

### 风险与回退

- 风险：仅提高堆上限仍可能因沙箱常驻总量更大而复发——以两次连续整套通过为准入，仍失败则加 forkEvery 再验。
- 回退：本 task 实现 commit 不合入主干即回退，分支与 worktree 保留现场，无数据迁移。

### 依赖与约束

- 无前置依赖；与 t0185 无文件交集，可独立串行。

### Finalization 时更新的 blueprint

- `docs/blueprint/testing.md`：在日常门禁结论段记 t0186 稳定性结论与单 worker 复验口径；spec 清单无登记（无关联 spec）。
