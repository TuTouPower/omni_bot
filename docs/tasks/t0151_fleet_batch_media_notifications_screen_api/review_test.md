# Task review t0151（reviewer_focus: 测试）

- task：`t0151_fleet_batch_media_notifications_screen_api`
- spec：`docs/tasks/t0151_fleet_batch_media_notifications_screen_api/task.md`
- diff_anchor：`27d07d7acab9a6e404e0ca58f2ec87f1f7c638ce`
- target：`git diff 27d07d7acab9a6e404e0ca58f2ec87f1f7c638ce`
- round：1
- reviewed_at：2026-12-11T00:08:40+08:00

reviewed_scope: 1952f9a80f5fbec8

## Round 1 (2026-12-11T00:08:40+08:00)

### Findings

#### t0151_test_f0001 - 媒体超限、孤儿清理与 PNG/MP4 分支无任何执行证据，仅 JPEG 127B 级小文件闭环

- 严重度：important
- 锚点：AC-0002
- 位置：`src/app/src/test/java/com/aiou/agent/api/api_full_surface_test.kt:660`（`media upload list download and delete flow through controller`）；`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1788`、`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:246`
- 问题：控制器测试只走 JPEG 成功路径（假运行时 `uploadMedia` 仅认 `image/jpeg` 且用 `readBytes()` 整读，`api_full_surface_test.kt:97-106`），断言了 bodyStream 透传、列表、字节回读相等、删除与 404。以下 AC 子句无测试、无真机证据：(1) 超过 50 MiB 返回 413——宿主声明长度分支（`standalone_agent_host.kt:1788-1791`）、实际写入超限分支（`:1819-1823`）、HTTP 层声明长度门禁（`open_api_http.kt:246-247`）、控制器 TOO_LARGE→413 映射（`open_api_controller.kt:1142`）四处均无用例，真机证据只有 211B JPEG（`docs/tasks/t0151_fleet_batch_media_notifications_screen_api/evidence/device_verify.json:4`），211B 成功路径证明不了大流分块、限额拒绝与内存安全；(2) IS_PENDING 孤儿清理——删除残留分支在宿主 `:1820` 与异常捕获 `:1844`，无中途失败注入用例，真机坏 MIME 在插入前返回（`evidence/device_verify.json:8`）根本不产生待清理行；(3) PNG/WebP/MP4 成功上传——仅 JPEG 在控制器与真机各验一次，`mediaKindFor` 的 png/webp/mp4（视频集合）映射无执行证据。(4) 假运行时 `downloadMedia/deleteMedia` 无状态（`api_full_surface_test.kt:114-124`：删除后仍可下载、删除恒真），JVM 层「删除后 404」未验，靠真机一段补（`evidence/device_verify.json:7`）。测试策略承诺的「OpenApiHttpServer 针对 /v1/media 的流式上限与异常清理」测试（`task.md:65`）在 diff 中不存在（现有 socket 测试只有截图与备份导入）。坏 MIME→400 仅真机 text/plain 一例（`evidence/device_verify.json:8`），控制器 400/413/409 类型化映射本身无 JVM 用例。
- 建议：补 socket 级测试——声明长度 >50 MiB 只发头部断言 413 且假运行时未被调用（可复用备份导入测试的 omitBody 手法）；控制器级补假运行时返回 TOO_LARGE/BUSY/UNSUPPORTED 的映射断言；宿主或真机补 PNG 与 MP4 各一例、超限实际流与中途抛错流后列表断言无 IS_PENDING 残留行。

#### t0151_test_f0002 - 屏幕宿主分支矩阵无 JVM 覆盖，无安全锁上滑未观察却被宣称由 JVM 覆盖，keep_awake 持久化未测

- 严重度：important
- 锚点：AC-0004
- 位置：`src/app/src/test/java/com/aiou/agent/api/api_full_surface_test.kt:697`（`notifications and screen routes map runtime states`）；`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:2047`；`docs/tasks/t0151_fleet_batch_media_notifications_screen_api/task.md:77`
- 问题：控制器测试对屏幕只验透传：`wakeResult` 由测试预置为 `LOCKED_SECURITY_REQUIRED`/`UNLOCKED` 再断言响应同值（`api_full_surface_test.kt:718-731`），假运行时 `screenJson/wakeScreen` 是自设常量（`:136-151`）。宿主 `StandaloneAgentHost.wakeScreen` 的全部分支——安全锁短路（`standalone_agent_host.kt:2067-2070`）、无安全锁且锁定+`dismiss_swipe` 的 `pointer.swipe` 上滑与回读（`:2072-2087`）、`AWAKE/WOKE_LOCKED/WAKE_FAILED`（`:2089-2098`）——在测试树中零调用（grep 仅命中假运行时）。真机只覆盖安全锁分支：dismiss_true/false 均为 409（`evidence/device_verify.json:27-28`）。无安全锁上滑路径因此未在任何一层被执行，但 `task.md:77` 称「其判定由 JVM 分支矩阵覆盖」，与代码事实不符，属于未观察冒充已观察。keep_awake 持久化同理：假运行时只存内存变量（`api_full_surface_test.kt:143-146`），宿主的配置写入（`standalone_agent_host.kt:2013-2018`）与重启恢复（`:2040-2044`）无测试；真机只证明会话内唤醒锁被持有与释放（`evidence/device_verify.json:25`、`:29`），未证明重启后恢复。GET /v1/screen 的 interactive/keyguard 字段映射亦仅真机单组合状态覆盖（`evidence/device_verify.json:24`）。
- 建议：把宿主唤醒判定抽为纯函数或经 Robolectric ShadowPowerManager/KeyguardManager + 假指针直测 `wakeScreen` 分支矩阵（含无安全锁上滑、无指针 WAKE_FAILED）；补 keep_awake 配置落盘与重启恢复的真运行时测试（本文件已有真运行时测试范式，如 `:992` 起）。

#### t0151_test_f0003 - batch「风险门禁」「硬急停」步间分支承诺未测：无 RISK_BLOCKED 用例、无中途 stop 用例

- 严重度：important
- 锚点：AC-0001
- 位置：`docs/tasks/t0151_fleet_batch_media_notifications_screen_api/task.md:65`（测试策略）；`src/app/src/test/java/com/aiou/agent/api/api_full_surface_test.kt:590`（`batch short circuits on step failure expect mismatch and busy`）
- 问题：测试策略承诺 batch 六分支（正常完结、中途动作报错、中途风险门禁、中途 stop 急停、expect 失配、步数越界）。已兑现：正常完结回执+终态观测（`:543-565`，含执行顺序断言）、空/11 步/缺 steps→400 与 GET→405（`:568-576`）、未知动作短路（`:578-586`）、tap 步 PERIPHERAL_DISCONNECTED 失败短路且 `executed.size==2` 证明后续 home 未下发（`:614-619`）、expect 失配 stopped_at/error_code（`:629-631`）、BUSY 时 409（`:633-638`，生产门闩入口检查见 `open_api_controller.kt:444-453`）、tap_element NotFound 类型化 TARGET_NOT_FOUND（`:642-657`）。未兑现：(1) 风险门禁——全文件无一步返回 `RISK_BLOCKED` 的 batch 用例，风险分支只有触控原子路由的既有测试，非 batch 步间语义；(2) 硬急停——假运行时 `stopAll()` 无状态（`api_full_surface_test.kt:80`），且控制器 batch 循环（`open_api_controller.kt:987-1018`）步间不复核任何停止标志，用例在现有运行时接口下无法书写；宿主执行器每步还重置停止控制器（`standalone_agent_host.kt:872`）。AC-0001 与范围（`task.md:11`）明文要求「步间逐项复核硬急停、锁屏/风险门禁」，两条子句目前无测试支撑。
- 建议：补 batch 步返回 RISK_BLOCKED 类型化短路用例（含后续步未下发断言）；为运行时接口增加可观测的停止/门禁状态供步间复核，并补中途 stop 后不再下发下一步的用例。

#### t0151_test_f0004 - expect 失配、tap_element 解析失败、BUSY 子case 的「后续步未下发」只有间接断言，无执行计数断言

- 严重度：minor
- 锚点：AC-0001
- 位置：`src/app/src/test/java/com/aiou/agent/api/api_full_surface_test.kt:621`（expect 失配段 `:629-631`）；`:642`（tap_element 段 `:654-656`）；`:633`（BUSY 段 `:637-638`）
- 问题：主失败子case有明确的执行计数断言（`:619`），但 expect 失配只断言 `stopped_at_index/error_code`、tap_element 只断言 `stopped_at_index/error_code/completed_steps`、BUSY 只断言状态码/错误码，均未断言 `runtime.executed` 长度在该子case前后未增长（共享运行时使绝对长度需相对记录）。当前靠 stopped_at/completed 间接约束，回归时若后续步被下发但计数改动，断言仍可能放行弱化形式。
- 建议：每个子case记录调用前 executed 大小，调用后断言相等（或断言不再出现 Home 等后续动作类型）。

#### t0151_test_f0005 - 通知控制器级断言未捕获查询参数，生产 JSON 映射与并发读写无 JVM 证据

- 严重度：minor
- 锚点：AC-0003
- 位置：`src/app/src/test/java/com/aiou/agent/api/api_full_surface_test.kt:701`；`src/app/src/test/java/com/aiou/agent/service/aiou_notification_cache_test.kt:20`
- 问题：`AiOuNotificationCacheTest` 真实性合格——直接操作生产缓存对象（与监听服务写入、生产运行时查询同一单例，见 `aiou_notification_listener_service.kt:21` 起与 `standalone_open_api_runtime.kt:265-284`），过滤、倒序、since 边界（200 含）、limit、容量淘汰、清空均精确断言。缺口在外层：(1) 控制器测试传了 `package/limit` 查询（`:702`）但假运行时忽略参数恒回 `permission_granted=false`（`:126-130`），解析（trim、toLongOrNull 容错、limit 钳制）与参数透传无断言；(2) 生产 `notificationsJson` 的字段映射（id/package/title/text/posted_at_ms）无 JVM 用例，只靠真机摘要一句「appears at head」（`evidence/device_verify.json:14`）；(3) 测试策略承诺的「并发读写过滤」（`task.md:65`）无并发用例，仅靠缓存内 synchronized 代码检视。permission_granted 的生产语义为监听连接标志（`standalone_open_api_runtime.kt:279`），未授权回显在 JVM 层是假值透传，真机前后对照（`evidence/device_verify.json:11`、`:13`、`:16`）才构成真证据。
- 建议：假运行时捕获三参数并断言；补一条以生产运行时 + 预置缓存的 Robolectric 用例验 JSON 字段与 permission 映射；可选补并发 add/query 冒烟。

### 结论

- 改测方向复核：无。既有测试仅扩展假运行时（`observation` 改为可覆盖、默认回值不变，`:81-82`；`execute` 增加 hook 默认路径不变，`:84-88`），新用例全为新增，未见删断言、反转预期或把旧预期改成现实现输出。
- 危险模式扫描：已扫 diff 内测试文件，无 `.skip`/`.only`/`@Ignore`、恒真断言、注释掉断言、静默抑制注解；删除行仅上述两处假运行时实现行且语义保留。屏幕 UNLOCKED 预置断言的透传性质已在 f0002 按 mock 误用定级，不另重复计数。
- 本轮新发现：5 条（important 3、minor 2；f0001–f0003 阻断，f0004–f0005 非阻断）。
- 未进表的提示：batch 其余步类型（type/key/back/open_url 等）在 batch 包装层未逐个覆盖，但与 tap 共用同一 `fromResult` 短路路径且原子路由有既有用例，仅作可选扩展；`evidence/device_verify.json` 为实施方摘要文本而非原始命令输出/截图，AC-0005 按 trust_prior 采信（其中媒体 SHA 只有回读哈希单值、「matches uploaded bytes」属断言本身，无法独立复算闭环）；AC-0005 修订文本把原「全程走通」收窄为「执行至 tap 步短路」，本轮按修订文本核对证据一致性，其变更确认记录不在 diff 内。
- 总体判断：AC-0001 正常/边界/失败/expect/BUSY/解析失败与 AC-0003 缓存核心、AC-0005 修订范围内的媒体 SHA 与删除、设置页 UI 授予及还原、batch tap 步短路回执、唤醒锁持有与安全锁拒绝均有真证据；但 AC-0002 超限/孤儿/PNG-MP4、AC-0004 无安全锁上滑与持久化、AC-0001 风险/急停步间语义缺执行证据且一处覆盖宣称失实，存在未解决 important，判 FAIL。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VOID，re_verified。正常完结、空/超限 400、BUSY 409、tap 失败短路、expect 失配、tap_element 类型化均经生产控制器断言成立，但风险门禁与硬急停步间分支无用例（f0003），打勾不成立。
- AC-0002：TICK-VOID，re_verified。JPEG 流式透传/列表/字节相等/删除真机不足以支撑 PNG/MP4、50 MiB 超限 413 与 IS_PENDING 孤儿清理子句（f0001）。
- AC-0003：TICK-VALID，re_verified。缓存测试直达生产环形缓存对象断言过滤/淘汰/清空，控制器删除计数与真机授予前后 permission 回显一致（f0005 为非阻断补强）。
- AC-0004：TICK-VOID，re_verified。安全锁 409 仅控制器透传+真机成立，无安全锁上滑分支无任何执行证据且「JVM 分支矩阵覆盖」宣称失实（f0002）。
- AC-0005：TICK-VALID，trust_prior。修订文本与 evidence 逐项一致：媒体列表/SHA/删除 404/坏 MIME 400、通知经设置页 UI 授予并还原快照、batch 至 tap 步 PERIPHERAL_DISCONNECTED 短路且 type 未下发、唤醒锁被持有与安全锁拒绝手势；未发现 tap/type 执行段与无安全锁上滑段冒充已观察。

coverage = 4/5

verdict: FAIL

## Round 2 (2026-12-11T00:21:56+08:00)

reviewed_scope: 960f3d1f16234a0b

### 前轮 finding 复核

- `t0151_test_f0001`：阻断面已消除，残留降为新 minor `t0151_test_f0008`。新用例真触达生产逻辑：控制器映射在 `src/app/src/test/java/com/aiou/agent/api/api_full_surface_test.kt:771-778` 以假运行时回执走生产 `src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:1147-1149`，`UNSUPPORTED_MEDIA_TYPE` 映射 400、`TOO_LARGE` 映射 413；PNG/MP4 透传在同文件 `:764-769` 断言 200 与回显 mime，触达控制器 `:1134-1142` 的 content-type 提取与成功响应组装；宿主限额在 `src/app/src/test/java/com/aiou/agent/agent/screen_media_host_test.kt:59-75` 直调生产 `src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1780-1791` 的 `copyMediaBounded`，上限内等值写入 5 字节、超限抛 `TOO_LARGE`，该助手即 `standalone_agent_host.kt:1829` 上传实际流所用函数。宿主不支持类型分支另有真机 `docs/tasks/t0151_fleet_batch_media_notifications_screen_api/evidence/device_verify.json:8` 覆盖，JPEG 宿主全 loop 由同文件 `:4-7` 覆盖。
- `t0151_test_f0002`：阻断面已消除，残留降为新 minor `t0151_test_f0009`。纯决策矩阵在 `src/app/src/test/java/com/aiou/agent/agent/screen_media_host_test.kt:27-56` 覆盖生产 `standalone_agent_host.kt:2077-2087` 的全部四个返回值：安全锁恒拒两组合（`:29-36`）、滑动锁要求 dismiss 上滑（`:38-41`）、已亮屏未锁 `AWAKE`（`:52-55`）、锁定未要求划除的亮屏/熄屏两组合 `WOKE_LOCKED`（`:43-50`）。keep_awake 持久化在同文件 `:78-91` 真过 `LocalAgentStore`：以测试替身 `InMemorySecretStore`（加密存储系统边界，Robolectric 无 AndroidKeyStore）经生产 `src/app/src/main/java/com/aiou/agent/agent/local_agent_store.kt:40-47` 的 `updateConfig` 写入、新建实例 `loadConfig` 回读 true 与 false 各一次，编解码含 `keep_awake_enabled`（`src/app/src/main/java/com/aiou/agent/agent/agent_state.kt:41`、`:130-131`）；宿主落盘路径同为该 `updateConfig`（`standalone_agent_host.kt:2031-2033`）。控制器 wake 段仍为预置回执透传（`api_full_surface_test.kt:843-856`），但判定层已由矩阵实测。
- `t0151_test_f0003`：阻断面已消除，残留降为新 minor `t0151_test_f0007`。风险拦截在 `api_full_surface_test.kt:691-716`：Tap 步回 `RISK_BLOCKED`，断言 `stopped_at_index=1`、错误码、`executed.size==2`（后续 home 未下发）、reset 标志 `[true, false]`。硬急停短路在 `:720-744`：首步回 `EXECUTION_ABORTED`，断言 stopped_at 0、错误码、`stopRuntime.executed.size==1`（home 未下发）。正常批在 `:586` 断言 resetStop 序列 `[true, false, false]`，触达生产控制器 `open_api_controller.kt:999` 的 `resetStop = index == 0`；转发接线见 `src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:100-105` 与宿主条件 reset `standalone_agent_host.kt:874`。
- `t0151_test_f0004`：已消除。expect 失配在 `api_full_surface_test.kt:644` 记录调用前计数、`:655-656` 断言仅 +1 且末步为 Wait；BUSY 在 `:658`、`:665` 断言计数前后相等；tap_element 失败在 `:684` 于全新运行时断言 `executed.size==0`。
- `t0151_test_f0005`：主体已消除，残留降为新 minor `t0151_test_f0006`。控制器参数捕获在 `api_full_surface_test.kt:824-830` 断言 `package=com.tencent.mm`、`limit=10` 透传至假运行时；并发一致性在 `src/app/src/test/java/com/aiou/agent/service/aiou_notification_cache_test.kt:43-60`：4 线程各 250 次 add/query 交错，join 后断言 size 与 query 均有界为 `CAPACITY` 且时间戳倒序，触达生产同步缓存 `src/app/src/main/java/com/aiou/agent/service/aiou_notification_listener_service.kt:20-36`。原过滤/淘汰/清空断言（`aiou_notification_cache_test.kt:20-40`、`:62-68`）全部保留。
- Round 1 已 VALID 项复核：AC-0003 缓存核心断言与生产缓存对象未被本轮修复改动，仍成立；AC-0005 证据文件未变（`evidence/device_verify.json:4-8`、`:19-21`、`:25-29`），本轮生产修复对其语义静态一致——原子路径 `executeAtomicAction` 的 `resetStop` 默认 true（`standalone_agent_host.kt:860`）且 `StandaloneOpenApiRuntime.execute` 未传参（`standalone_open_api_runtime.kt:97-98`），batch 真机序列 launch/wait/tap 的结果不变；`wakeDecision` 安全锁首分支（`standalone_agent_host.kt:2083`）与既有短路一致；`copyMediaBounded` 对 211B 远低于上限的录制流行为不变。

### Findings

#### t0151_test_f0006 - 通知 since_ms 控制器捕获无断言

- 严重度：minor
- 锚点：AC-0003
- 位置：`src/app/src/test/java/com/aiou/agent/api/api_full_surface_test.kt:824-830`；`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:1184`
- 问题：请求只传 `package` 与 `limit` 并断言透传，假运行时 `lastNotifSince`（`api_full_surface_test.kt:79`、`:145`）从未被断言，控制器 `since_ms` 解析与非法值容错（`toLongOrNull` → null、limit 钳制）无控制器层证据。缓存层 since 过滤已证（`aiou_notification_cache_test.kt:27`），但控制器误读查询键名时 package/limit 用例仍绿、since 静默失效。
- 建议：请求加 `since_ms=200` 断言 `lastNotifSince==200L`，再加非法 `since_ms=abc` 断言透传 null。

#### t0151_test_f0007 - 硬急停用例在首步模拟中止，未模拟步间触发

- 严重度：minor
- 锚点：AC-0001
- 位置：`src/app/src/test/java/com/aiou/agent/api/api_full_surface_test.kt:720-744`
- 问题：hook 对首步 Wait 直接返回 `EXECUTION_ABORTED`，断言计数 1 只证明通用失败短路（`open_api_controller.kt:1005-1009`）使 home 未下发；步间触发急停的独特时序未被执行验证，仅由正常批 `[true, false, false]`（`:586`）、风险批 `[true, false]`（`:716`）与宿主条件 reset 代码链（`standalone_agent_host.kt:874`、`src/app/src/main/java/com/aiou/agent/agent/peripheral_actuator.kt:350-356`）构成。失败场景：运行时转发 `resetStop` 若回归恒 true，现有假运行时用例只记录控制器传入参数，仍全绿而中途急停被下一步 reset 清除。
- 建议：假运行时在首步成功后置停态、次步入口返回中止，断言第三步未调用且标志序列为 `[true, false]`；或补宿主层步间触发用例。

#### t0151_test_f0008 - 媒体 HTTP 声明门禁与宿主孤儿/BUSY/种类表无执行用例

- 严重度：minor
- 锚点：AC-0002
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:241`；`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1764-1769`、`:1804-1812`、`:1858-1862`；`src/app/src/test/java/com/aiou/agent/api/api_full_surface_test.kt:764-769`
- 问题：本轮已证控制器 TOO_LARGE/UNSUPPORTED 映射与助手拷贝上限，但 HTTP 层声明长度 50 MiB 门禁、宿主声明超限早退、实际超限流后 `IS_PENDING` 行删除、并发 BUSY 槽与控制层 409 映射、PNG/MP4 的 `MediaKind` 集合映射均无执行用例；PNG/MP4 成功仅假运行时支持集回显 mime，宿主种类表漏项测试仍绿。真机只执行 JPEG 种类条目（`evidence/device_verify.json:4`）。
- 建议：补媒体 BUSY 桩回执的 409 映射断言与 socket 级声明超限断言；宿主或真机补 PNG、MP4 各一例及超限流后列表无残留行断言。

#### t0151_test_f0009 - wakeScreen 手势执行段与熄屏上滑组合未执行

- 严重度：minor
- 锚点：AC-0004
- 位置：`src/app/src/test/java/com/aiou/agent/agent/screen_media_host_test.kt:38-41`；`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:2114-2146`、`:2066-2071`
- 问题：矩阵覆盖 `wakeDecision` 全部返回值分支，但 `ATTEMPT_SWIPE` 只断言已亮屏组合，真实熄屏加滑动锁加 `dismiss_swipe=true` 组合未断言（同分支，风险低）；`wakeScreen` 的 else 重派、`pointer.swipe` 下发、执行槽与急停拒绝、滑动后回读锁定态均无执行用例，keep_awake 重启取锁（`applyKeepAwakeFromConfig`）亦只证 store 值。失败场景：swipe 参数或槽位释放回归时，决策矩阵保持全绿。
- 建议：矩阵补 `interactive=false` 的上滑组合一行断言；宿主层以假 pointer 补无指针 WAKE_FAILED 与滑动后 UNLOCKED 各一例（可选，非阻断）。

### 结论

- 前轮 finding 复核：f0001、f0002、f0003 阻断面已消除（残留降为 f0007–f0009 minor）；f0004 已消除；f0005 主体已消除（残留 f0006 minor）；Round 1 已 VALID 项 AC-0003、AC-0005 未被本轮生产修复波及。
- 改测方向复核：无。本轮测试全为新增；既有测试删除行仅假运行时 `observation`/`execute` 两行实现并保留默认语义（`api_full_surface_test.kt:87-93`），无删断言、反转预期或把旧预期改成现实现输出。
- 危险模式扫描：已扫测试 diff，无 `.skip`/`.only`/`@Ignore`、恒真断言、注释断言、静默抑制注解与阈值掩盖；计数断言均为前后相对或独立运行时绝对值，无条件跳过。
- 本轮新发现：4 条，均为 minor（f0006–f0009），不阻断。
- 未进表的提示：无。
- 总体判断：五条 AC 的阻断缺口均已补实证（控制器映射与逐项计数、宿主助手与纯决策矩阵、LocalAgentStore 真实往返、风险与中止短路、参数捕获与并发冒烟），残留均为更窄的组合与接线层缺口；本轮为静态审查，未运行 gradle/pytest 与真机命令，AC-0005 按 trust_prior 采信实施侧证据且与修复后代码静态一致。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。正常批回执与终态观测、空/超限 400、BUSY 409、逐步失败短路计数、expect 与 tap_element 计数断言、风险与中止短路均有生产控制器用例，resetStop 序列 `[true, false, false]` 成立。
- AC-0002：TICK-VALID，re_verified。控制器 TOO_LARGE 413 与 UNSUPPORTED 400 映射、PNG/MP4 透传、宿主 `copyMediaBounded` 上限与超限抛错均触达生产代码，JPEG 全 loop 与坏 MIME 由真机证据覆盖。
- AC-0003：TICK-VALID，re_verified。生产环形缓存过滤、since 边界、淘汰与清空为原断言，新增并发有界一致性用例，控制器 package 与 limit 透传已捕获断言。
- AC-0004：TICK-VALID，re_verified。`wakeDecision` 矩阵覆盖安全锁恒拒、上滑、已亮屏未锁与熄屏锁定分支，keep_awake 经 `LocalAgentStore` 真实往返回读，安全锁拒绝手势另有真机一致证据。
- AC-0005：TICK-VALID，trust_prior。修订文本与 `evidence/device_verify.json` 逐项一致，本轮生产修复对已录制 batch、wake 与媒体路径语义静态一致，未发现冒充已观察段落。

coverage = 4/5

verdict: PASS

## Round 3 (2026-12-11T00:28:01+08:00)

reviewed_scope: 2e9f077782340a0c

### 前轮 finding 复核

- `t0151_test_f0006`：已消除。请求新增传 `since_ms=1796910000000` 与 `limit=5`（`src/app/src/test/java/com/aiou/agent/api/api_full_surface_test.kt:891-899`），断言捕获值 `lastNotifSince==1796910000000L`、`lastNotifLimit==5`，连同同用例既有 `package`/`limit` 透传断言（`:884-890`），真实触达生产控制器解析 `src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:1184` 的 `toLongOrNull` 透传；键名误读的静默失效模式已被该断言锁定。
- `t0151_test_f0007`：已消除。新用例 `batch stops when hard stop lands between steps`（`api_full_surface_test.kt:686-709`）按 Round 2 建议模拟步间触发：钩子在首步 Wait 成功后置停态（`:690-695`），替身 `executeBatchStep`（`:98-112`）在次步 `!resetStop` 时返回 `EXECUTION_ABORTED` 且不调用执行体，断言 `stopped_at_index==1`、错误码、`executed.size==1`（次步未下发执行体、第三步未触达）、标志序列 `[true, false]`（`:704-708`）。回归可区分：控制器若恒传 `resetStop=true`，次步将被真正执行且响应为 ok，断言转红；触达生产循环 `open_api_controller.kt:999`（`resetStop = index == 0`）与 `:1005-1009` 短路。
- `t0151_test_f0008`：HTTP 子项已消除，整体修不彻底，残留降为新 minor `t0151_test_f0010`。socket 用例 `media upload declared length over 50MiB is rejected before body read`（`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:963-985`）只发送请求头（`Content-Length: 50MiB+1`、不发任何体）即断言响应状态 413；生产侧 `src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:238-247` 在媒体路由上以声明长度对比 `MEDIA_MAX_BODY_BYTES`（`:421`）先行返回 413，发生在构造流与分发控制器（`:248`）之前。区分性已核：该用例替身未实现 `uploadMedia`，走默认 `UNSUPPORTED`（`src/app/src/main/java/com/aiou/agent/api/open_api_runtime.kt:157-162`），若 HTTP 门禁缺失将经控制器落入其余分支回 400（`open_api_controller.kt:1151`）而非 413，故 413 状态可证明触达的是 HTTP 声明门禁本身。
- `t0151_test_f0009`：点名组合已消除。矩阵新增熄屏组合一行（`src/app/src/test/java/com/aiou/agent/agent/screen_media_host_test.kt:51-55`）：`interactive=false`、`locked=true`、`secure=false`、`dismissSwipe=true` 断言 `ATTEMPT_SWIPE`，直达生产决策 `src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:2084`（安全锁优先拒绝在 `:2083`）。Round 2 已标可选的 `wakeScreen` 手势执行段仍未测，列入未进表提示，不续编。
- 本轮 code `t0151_code_f0011`（batch 内 `open_url` 步 `resetStop` 透传）：对应测试断言成立。新用例 `batch open url step forwards resetStop only on first step`（`api_full_surface_test.kt:711-726`）以批序列 `[wait, open_url, home]` 经生产控制器分发，替身 `openUrlForBatch`（`:259-262`）捕获参数，断言位居次步的 `batchOpenUrlResetFlags==[false]`（`:724`）——若控制器回归直调无参 `openUrl` 或恒传 true，该断言即红。生产转发链静态核对闭合：控制器 `open_api_controller.kt:1111` 传 `openUrlForBatch(uri, resetStop)`，生产实现 `src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:416-417` 透传至 `:440` 的 `executeAtomicAction(resetStop=…)`，宿主 `standalone_agent_host.kt:874` 仅在 `resetStop` 时重置停态。断言层级为控制器到运行时接口层（未在单用例内经真实运行时注入停态后断言深链未发出），与文件内既有接缝测试范式一致。
- Round 2 已 VALID 项复核：AC-0003 的缓存过滤、淘汰、清空与并发有界断言未变；AC-0005 证据文件未变，本轮生产修复对已录制路径（batch 为 launch/wait/tap_element/type 无 open_url 步、211B 远低于媒体上限、wake 走安全锁分支）语义静态一致，仍成立。

### Findings

#### t0151_test_f0010 - f0008 残留：宿主孤儿清理、媒体 BUSY 映射与 PNG/MP4 种类表仍无执行用例

- 严重度：minor
- 锚点：AC-0002
- 位置：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1764-1768`（`mediaKindFor` 种类表）、`:1809-1812`（上传槽 BUSY）、`:1858-1867`（catch 删除待确认行）；`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:1150`（BUSY→409）；`src/app/src/test/java/com/aiou/agent/api/api_full_surface_test.kt:807-877`（媒体控制器用例无 BUSY 桩，PNG/MP4 仅替身支持集回显 `:824-829`）
- 问题：本轮仅补齐 HTTP 声明长度门禁这一个子项。以下 Round 2 子项仍无执行断言：实际超限流或写入抛错后 catch 分支删除 `IS_PENDING` 行（宿主 `:1859`、`:1864`）；并发第二个上传的 BUSY 槽与控制器 409 映射；宿主种类表中 png/webp/mp4 的集合、相对路径与扩展名映射。现有 PNG/MP4 用例只证明替身支持集回显 mime 后控制器组装的成功响应，种类表漏行或写错时测试仍绿。
- 建议：控制器层补 `BUSY` 桩回执断言 409；宿主层以替身内容解析器或真机补 PNG、MP4 各一例与超限流后列表无残留行断言。

### 结论

- 前轮 finding 复核：f0006、f0007、f0009 已消除；f0008 的 HTTP 声明门禁子项已消除，整体修不彻底，残留为 f0010（minor）；本轮 code f0011 的 open_url `resetStop` 透传有接口层断言且生产链静态闭合。
- 改测方向复核：无。本轮均为新增断言（since 捕获、步间急停、open_url 标志、矩阵组合、socket 门禁），既有 package/limit、正常批与风险批标志、字节回读等断言原样保留，无删断言、反转预期或把旧预期改成现实现输出。新用例中 `api_full_surface_test.kt:725` 的 `filter{true}.take(0) + batchResetFlags` 经求值与直接断言 `batchResetFlags==[true,false]` 等价精确，不构成弱化，仅写法绕回。
- 危险模式扫描：已扫暂存 diff 内测试新增行，无 `.skip`/`.only`/`@Ignore`、恒真断言、注释断言、静默抑制注解与阈值掩盖；新断言均为精确等值、计数与状态码断言，无条件跳过弱化。
- 本轮新发现：1 条 minor（f0010，f0008 残留），不阻断。
- 未进表的提示：非法 `since_ms=abc` 未单独断言透传 null（合法值键名与解析已锁，容错逻辑在 `open_api_controller.kt:1184` 静态可见）；`wakeScreen` 的 `pointer.swipe`、执行槽与滑动后回读段仍无假 pointer 用例（Round 2 已标可选）；`open_url` 居批首步的 `resetStop=true` 未单独断言（次步 false 已锁主回归模式）。
- 总体判断：since 捕获、步间急停短路、HTTP 声明门禁与熄屏上滑组合四项点名子项均真实触达生产路径且断言可区分回归，code f0011 透传修复有对应断言；残留仅 f0010 一条窄 minor。本轮为静态审查，未运行 gradle/pytest 与真机命令，AC-0005 按 trust_prior 采信实施侧证据且与修复后代码静态一致。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。正常批回执与终态观测、空/超限 400、BUSY 409、失败/expect/tap_element/风险短路计数均有生产控制器用例；新增步间急停用例锁定次步中止与标志序列 `[true, false]`，open_url 次步 `batchOpenUrlResetFlags==[false]` 对应 code f0011 透传修复。
- AC-0002：TICK-VALID，re_verified。控制器 TOO_LARGE 413 与 UNSUPPORTED 400 映射、PNG/MP4 透传、`copyMediaBounded` 上限、JPEG 全 loop 与坏 MIME 真机证据成立；新增 socket 用例以仅发头方式证明 HTTP 声明超 50MiB 时读体前 413（宿主孤儿/BUSY/种类表残留为 f0010 minor，不推翻打勾）。
- AC-0003：TICK-VALID，re_verified。生产环形缓存过滤、since 边界、淘汰、清空与并发有界一致性均为真实断言；控制器 package、since_ms、limit 三参数透传已由捕获断言逐项锁定。
- AC-0004：TICK-VALID，re_verified。`wakeDecision` 矩阵覆盖安全锁恒拒、亮屏上滑、熄屏锁定上滑与已亮屏未锁分支，keep_awake 经 `LocalAgentStore` 真实往返回读，安全锁拒绝手势另有真机一致证据。
- AC-0005：TICK-VALID，trust_prior。修订文本与 `evidence/device_verify.json` 逐项一致，本轮生产修复对已录制 batch、wake 与媒体路径语义静态一致，未发现冒充已观察段落。

coverage = 4/5

verdict: PASS
