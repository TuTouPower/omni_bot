# Task review t0188（reviewer_focus: 测试）

- task：`t0188_unify_notification_grant_source`
- spec：`docs/tasks/t0188_unify_notification_grant_source/task.md`
- diff_anchor：`e4728731ee68c9165d081e6dfeda47e0d2689fd0`
- target：`git diff e4728731ee68c9165d081e6dfeda47e0d2689fd0`
- round：1
- reviewed_at：2026-12-12T18:00:29+08:00

reviewed_scope: 96c0dd45e53bbebd

## Findings

### t0188_test_f0001 - 通知探针委托用例只覆盖未连接态，单独看无鉴别力

- 严重度：minor
- 锚点：AC-0002（探针特殊分派的测试证据强度）；非阻断，连接态由既有运行时用例覆盖（见问题）
- 位置：`src/app/src/test/java/com/obot/app/ui/permission_center_ui_test.kt:371-377`（`PermissionGrantProbeTest.notificationPermission_delegatesToServiceConnectionState`）
- 问题：用例仅断言 Robolectric 默认未连接态下 `probe(BIND_NOTIFICATION_LISTENER_SERVICE) == isConnected()`（两边恒 false）。该用例单独运行无法区分真实委托与常量 false、`checkSelfPermission` 捷径或已启用集合判定——三类错误实现在此环境均返回 false 并假绿，与用例名宣称的「委托连接态」证明范围不符。连接态鉴别实际由既有未改动用例承担：`src/app/src/test/java/com/obot/app/api/standalone_runtime_permission_test.kt:231-261` 经 `onListenerConnected()` 置连接态后断言 `/v1/permissions` 的 `notification_listener` 为 true（路径 `standalone_open_api_runtime.kt:294` → 探针），错误分派会在该处红灯，故 AC 无覆盖缺口，仅本新增用例自身过弱。
- 建议：探针用例内镜像运行时用例的建服务方式（`buildService` + `onListenerConnected()`），断言连接态 true、断开后 false，使该用例本身携带委托证明。

## 结论

- 改测方向复核：无迁就实现的改测。仅测试文件 `permission_center_ui_test.kt` 一处改动，负例/正例输入通道随接口删除切换（`listenerPackages` → `listenerConnected`），断言文案（已授予/去授权/计数 3）逐字保留，无删 expect、无弱化、无恒真断言、无 `.skip`/`.only`/`@SuppressWarnings`（危险模式扫描零命中）；API 侧 `PermissionFrameworkTest`、`StandaloneRuntimePermissionTest`、`ApiFullSurfaceTest` 与 diff 相对 `e4728731ee68c9165d081e6dfeda47e0d2689fd0` 零行改动且在本轮定向复跑全绿——语义不变由未改测试证明，非由改后预期证明。
- 鉴别力复核：假探针在 UI 用例内复刻特殊分派（`permission_center_ui_test.kt:43-47`），UI 行级断言只锁 UI 与注册表谓词接线，不冒充测穿生产探针；生产特殊分派另由 `PermissionGrantProbeTest`（MANAGE 动态切换用例 `:380-385` 构造探针后翻转 checker，可杀构造时快照与 `checkSelfPermission` 捷径）与未改动的运行时连接态用例（`standalone_runtime_permission_test.kt:231-261`，可杀 BIND 常量 false/捷径变异）组合覆盖。双端一致性用例（`:166-191`）按 AC-0003 原文「同一探针事实下逐项相同」设计：共享同一假探针实例、UI 侧经 `PermissionRegistry.isGranted` 同一谓词（`permission_center_ui.kt:40`），能锁 UI 包装层规格遗漏/顺序/反转分叉，不验证两端默认探针类同一性——默认类同一性由源码结构承担（UI 四处默认参数与运行时字段均指向 `AndroidPermissionGrantProbe`，全仓 grep 特殊分派字符串仅探针实现一处，见代码轴），不作测试 finding。
- 定向复跑（本机独立执行 `:app:testStandaloneDebugUnitTest`）：`PermissionCenterUiTest` 10 例、`PermissionCenterPartialMediaUiTest` 1 例、`PermissionCenterWiringUiTest` 2 例、`PermissionGrantProbeTest` 2 例、`PermissionFrameworkTest` 5 例、`StandaloneRuntimePermissionTest` 10 例、`ApiFullSurfaceTest` 45 例，合计 75 例零失败零跳过。
- 本轮新发现：1 条（minor）
- 未进表的提示：MANAGE 分派的「checker 与运行时权限取或」型变异无用例可杀（需 Robolectric 授予 MANAGE 运行时权限且 checker 为 false 的对照），属可选覆盖扩展；通知探针用例见 f0001。其余无。
- 总体判断：测试层可信，AC-0001~AC-0004 打勾均有真实测试支撑；仅 1 条 minor，不阻断 PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。全仓 grep 复核特殊分派仅 `permission_grant_probe.kt:31-35` 一处（注册表 `:113,176` 仅权限串、已启用监听集合判定零残留），运行时委托 `standalone_open_api_runtime.kt:289-290`、UI 默认同类 `permission_center_ui.kt:39`，源码层单源成立。
- AC-0002：TICK-VALID，re_verified。未改动的运行时用例在本轮复跑证明三态语义：连接态授予 true（`standalone_runtime_permission_test.kt:261`）、未连接（含已启用未绑定窗口，探针只读连接态）判未授予（`:142,226`）、MANAGE 走 checker 而非运行时权限（`:51,54`），`permissionStatusJson` 与拉起短路同路（`standalone_open_api_runtime.kt:294,301`）。
- AC-0003：TICK-VALID，re_verified。双端一致性用例三探针场景复跑通过（`:166-191`），特殊条目行级正负例（`:83-106,149-162`）与之一致；「同一探针事实」为 AC 原文限定，默认探针同一性见 AC-0001 源码证据。
- AC-0004：TICK-VALID，re_verified。直接相关既有类全部零改动且本轮定向复跑全绿（框架 5、运行时权限 10、全表面 45、权限中心四类 15），`externalStorageManagerChecker` 动态调用由探针用例以构造后翻转 checker 锁定（`:380-385`），特殊条目正负例与双端一致性已更新入册。

coverage = 4 / 4

verdict: PASS

## Round 2 (2026-12-12T18:02:59+08:00)

reviewed_scope: c7f8ce9beb883b9b

### 前轮 finding 复核

- t0188_test_f0001：已消除。`notificationPermission_delegatesToServiceConnectionState`（`src/app/src/test/java/com/obot/app/ui/permission_center_ui_test.kt:371-390`）新增 `buildService` + `onListenerConnected()` 后 `assertTrue`（`:383-384`），常量 false、`checkSelfPermission` 捷径、已启用集合判定三类变异在此翻红；`onListenerDisconnected()` 后 `assertFalse`（`:385-386`）杀常量 true 变异，双向均有鉴别。正常路径清理到位：断开自带清缓存与连接态复位、随后 `destroy()`，类级 `@After resetForTest()` 复位 checker（`:365-368`）。失败路径清理残缺见 f0002，不影响 f0001 鉴别力结论。

### t0188_test_f0002 - 连接态复位不在 finally，断言失败时静态连接态可能残留

- 严重度：minor
- 锚点：行为缺陷——探针用例断言失败时连接态与通知缓存未复位，后续用例可能被污染状态误导（不影响本轮全绿结论）
- 位置：`src/app/src/test/java/com/obot/app/ui/permission_center_ui_test.kt:382-389`
- 问题：`onListenerDisconnected()` 写在 try 内断言之后，`finally` 只 `controller.destroy()`；若 `:384` 的 `assertTrue` 失败，服务不经历断开，`connected` 静态变量保持 true 且缓存未清。既有范式 `src/app/src/test/java/com/obot/app/api/standalone_runtime_permission_test.kt:262-266` 在 finally 内清缓存、断开、销毁。
- 建议：把 `onListenerDisconnected()` 与缓存清理移入 finally（或 finally 内幂等再断开一次）。

### 本轮其他复核

- 改测方向：Round 2 delta 仅新增连接态断言块，无删 expect、无弱化、无跳过，f0001 修复未以另一种弱化形式实现。
- 连带改动（运行时文件门禁走同一探针，`src/app/src/main/java/com/obot/app/api/standalone_open_api_runtime.kt:345`）：测试轴无回归——checker 三态既有用例（`standalone_runtime_permission_test.kt:43-59,61-96`、`StandaloneAgentHostFilesTest` 12 例）全绿，无用例依赖 checker 抛异常传播，新增的探测异常兜底 false 与状态视图失败模式一致。
- 定向复跑：`PermissionGrantProbeTest` 2、`PermissionCenterUiTest` 10、`PermissionCenterPartialMediaUiTest` 1、`PermissionCenterWiringUiTest` 2、`PermissionFrameworkTest` 5、`StandaloneRuntimePermissionTest` 10、`ApiFullSurfaceTest` 45、`StandaloneAgentHostFilesTest` 12，合计 87 例零失败零跳过。
- 本轮新发现：1 条（minor，f0002）；总体判断：f0001 已真实消除，仅余 minor 清理残缺，不阻断 PASS。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。探针分派仍仅 `permission_grant_probe.kt:31-35` 一处，运行时状态/短路/文件门禁（`:289-290,345`）与 UI 默认探针同源，grep 无第二份特殊分派。
- AC-0002：TICK-VALID，re_verified。本轮复跑连接态 granted=true、未连接判未授予、MANAGE 走 checker 三态全绿，且通知探针用例已补连接态正向鉴别（f0001 消除）。
- AC-0003：TICK-VALID，re_verified。双端一致性用例与特殊条目正负行级断言复跑通过，同一探针事实下 UI 与注册表逐项相同。
- AC-0004：TICK-VALID，re_verified。相关八类合计 87 例本轮独立复跑全绿，`externalStorageManagerChecker` 动态注入缝在探针与宿主文件用例中均保持有效。

coverage = 4 / 4

verdict: PASS

## Round 3 (2026-12-12T18:04:32+08:00)

reviewed_scope: 0d28009075a335a0

### 前轮 finding 复核

- t0188_test_f0002：已消除。`finally` 改为 `runCatching { controller.get().onListenerDisconnected() }` 后再 `controller.destroy()`（`src/app/src/test/java/com/obot/app/ui/permission_center_ui_test.kt:387-390`）：任一断言在 `:384`/`:386` 失败时，断开仍在 finally 执行，静态连接态复位 false 且缓存经断开路径清除，`runCatching` 保证断开异常时 `destroy()` 不被跳过；正常路径双向断言保留（`:384` 连接授予、`:386` 断开未授予），重复断开幂等无副作用。Round 2 其余结论（八类 87 例）不变，本轮仅探针类复跑。

### 本轮复跑

- `PermissionGrantProbeTest` 2 例独立实跑全绿（`--no-build-cache` 强制执行，非缓存结果）：`notificationPermission_delegatesToServiceConnectionState`、`manageExternalStorage_delegatesToHostCheckerDynamically`，零失败零跳过。
- 本轮新发现：0 条；f0001、f0002 均已消除，测试轴无遗留 finding。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。探针分派仅 `permission_grant_probe.kt:31-35` 一处，运行时与 UI 默认同源，Round 3 delta 仅测试清理修复无生产分派变化。
- AC-0002：TICK-VALID，re_verified。通知探针双向断言加 finally 复位后连接授予、断开未授予三态语义仍由复跑实证锁定。
- AC-0003：TICK-VALID，re_verified。双端一致性与特殊条目正负例结论不变，Round 3 未改 UI 或注册表判定路径。
- AC-0004：TICK-VALID，re_verified。`PermissionGrantProbeTest` 2 例本轮强制实跑全绿，上一轮相关八类 87 例结论保持。

coverage = 4 / 4

verdict: PASS
