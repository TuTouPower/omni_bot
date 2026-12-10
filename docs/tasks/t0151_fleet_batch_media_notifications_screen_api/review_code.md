# Task review t0151（reviewer_focus: 代码）

- task：`t0151_fleet_batch_media_notifications_screen_api`
- spec：`docs/tasks/t0151_fleet_batch_media_notifications_screen_api/task.md`
- diff_anchor：`27d07d7acab9a6e404e0ca58f2ec87f1f7c638ce`
- target：`git diff 27d07d7acab9a6e404e0ca58f2ec87f1f7c638ce`
- round：1
- reviewed_at：2026-12-11T00:11:30+08:00

reviewed_scope: 1952f9a80f5fbec8

## Round 1 (2026-12-11T00:11:30+08:00)

reviewed_scope: 1952f9a80f5fbec8

### Findings

#### t0151_code_f0001 - batch 步间硬急停被单步 reset 清除，后续步骤仍下发外设

- 严重度：critical
- 置信度：高
- 锚点：AC-0001（中途硬急停立即在当步短路停止，后续步骤绝不下发外设）；契约区范围「步间逐项复核硬急停」
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:1003-1019`（batch 循环仅在步失败/expect 失配时 break，无 stop 复核）；`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:872`（`executeAtomicAction` 每步入口 `reset()`）；`src/app/src/main/java/com/aiou/agent/agent/hard_stop.kt:51-56`（`reset()` 清 `stopped`）
- 问题：急停落在两步之间的窗口时丢失。窗口包括 expect_package 回读 `runtime.observation(false)`（`open_api_controller.kt:1010`）、tap_element 解析（`:1089`，`executeElement` 才进入执行链）、open_url 的解析与回读等待（`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:421,427-441`，最长 1.2s 轮询）、Launch 落定等待内停（`src/app/src/main/java/com/aiou/agent/agent/peripheral_actuator.kt:433-435,600-606` 返回 ok 不查 stop）。窗口内触发硬急停后，hub `stopped=true`，但下一步 `runtime.execute` → `executeAtomicAction` 先 `reset()` 清除急停，`PeripheralActuator:350` 入口停检永假，后续 tap/type 等步骤照常下发外设。Wait 步内停可短路（`peripheral_actuator.kt:451` 回 ok=false）掩盖该缺口。
- 建议：batch 循环每步分发前、以及 expect/resolve/open_url 返回后逐项复核 hub 停态（运行时暴露 `isStopped`）并以类型化 STOPPED 短路；或给 `executeAtomicAction` 增加「不 reset」参数供批内第 2..n 步使用。补步间停注入用例（resolve/observation 钩子内置停，断言次步未 execute）。

#### t0151_code_f0002 - AC-0005 在本次交付内自行降口径，无用户确认记录

- 严重度：important
- 置信度：高
- 锚点：AC-0005；契约区 drift 规则（未经确认的 AC 变更按 blocking finding 处理）
- 位置：`docs/tasks/t0151_fleet_batch_media_notifications_screen_api/task.md:42`（现行 AC-0005(3)）vs 锚点原文 task.md:42；`docs/tasks/t0151_fleet_batch_media_notifications_screen_api/progress.md:52-54`
- 问题：锚点原文 (3) 为「含 launch -> wait -> tap_element -> type 在单次请求内走通并回传终态观测」；本次交付改写为「顺序执行至 tap 步，tap 因板接 Mac 回 PERIPHERAL_DISCONNECTED 短路、type 未下发」即算实证，指针执行改引 JVM 与 t0148 证据。progress 仅记「偏差登记」，无用户确认降口径、确认人或确认时间的记录。证据文件只证明改写后口径成立，不证明改写获批。
- 建议：补可追溯的用户确认记录（确认人、时间、同意的降口径范围与 tap/type 真机补验去向）；无确认则恢复原文，待板链至手机后补验走通再打勾。

#### t0151_code_f0003 - wake 上滑绕过执行槽与急停，直调共享 PointerExecutor 存在并发交错

- 严重度：important
- 置信度：高
- 锚点：行为缺陷；全局单执行不变式（`docs/blueprint/architecture.md:74` ApiExecutionGate 与 taskRunning/atomicRunning 保证仅 1 个任务或原子操作）
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:1195-1210`（wake 无门闩）；`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:2072-2077`（locked 非安全锁时直调 `activePointer().swipe`）；`src/app/src/main/java/com/aiou/agent/executor/pointer_executor.kt:43-49,208-209`（`gestureEpoch/cursorCounts/steps` 无同步共享可变状态）
- 问题：batch/本地任务执行中并发打入 `dismiss_swipe=true` 的 wake，两个 HTTP worker 线程共用同一 PointerExecutor：`gestureEpoch` 在手势中途被覆盖可使在行手势误中止，ble_rel 路径 press/move/release 命令可交错。且 wake 上滑不查 hub 停态：硬急停已触发后，直调路径以当前 `client.stopEpoch` 起步仍会下发上滑。secure 分支在上滑之前返回（`standalone_agent_host.kt:2067-2071`），故安全锁不下发手势一项不受此条影响。
- 建议：上滑分支纳入同一执行槽（控制器门闩或宿主 atomicRunning 认领 + 分发前停态复核，忙时回 409 BUSY），禁止裸调 `activePointer()`；点亮本身可保留无门闩路径。

#### t0151_code_f0004 - keep_awake 唤醒锁在服务停止时不释放，长亮泄漏

- 严重度：important
- 置信度：高
- 锚点：契约区范围 screen 项「关闭或服务停止立即释放」；AC-0004 即时获取/释放
- 位置：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:2032`（`acquire()` 无超时）；`:2021-2038`（仅 enabled=false 分支 release）；`src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:106-120`（`onDestroy` 停服务与 HTTP，未调释放）
- 问题：全仓 `keepAwakeWakeLock` 只有 applyKeepAwake 内写点，无服务停止释放钩子。开启保活后在系统设置停用无障碍服务（进程存活），SCREEN_BRIGHT_WAKE_LOCK 仍 held 且无超时兜底，屏幕永不息屏，可用 dumpsys power 复验，与契约「服务停止立即释放」矛盾。
- 建议：在服务 `onDestroy` 路径调用宿主侧保活释放（只释锁、不清持久化 flag），服务重启时已有 `applyKeepAwakeFromConfig`（`:2040-2045`）按配置重获，闭环成立。

#### t0151_code_f0005 - 媒体上传空体/截断被当成功发布，写入字节数不与声明比对

- 严重度：important
- 置信度：高（路径确定，触发需空体或中途断连客户端）
- 锚点：行为缺陷；AC-0002 上传完整性与契约区「确认 IS_PENDING=0 后第三方可见」语义
- 位置：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1788`（仅拒声明 >50MiB，不拒 0）；`:1816-1827`（读到 -1 即 break）；`:1828-1842`（不比对 `written` 与 `declaredBytes` 直接置 pending=0 回 ok）；`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:235,256`（缺 Content-Length 默认 0，Bounded 流长 0）
- 问题：`Content-Length: 0` + image/jpeg 头 → 回 200 且相册落一行 0 字节坏图。中途断连（对端 FIN）→ read 回 -1，截断字节被置 pending=0 发布成功，回读 SHA「一致」只是截断字节自洽，坏图永久留在相册。
- 建议：拷贝收尾校验 `written == declaredBytes && written > 0`，不符删行并回类型化 400；无 Content-Length 的媒体 POST 同样拒绝。

#### t0151_code_f0006 - 媒体下载整包进堆且超限已存媒体回 404，与列表自相矛盾

- 严重度：important
- 置信度：高
- 锚点：契约区范围「流式返回对应媒体的原始二进制字节」；行为缺陷（列表可见但下载称不存在）
- 位置：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1974-1986`（ByteArrayOutputStream + `toByteArray()` 双拷贝整包缓冲，total>50MiB 回 null）；`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:1154-1157`（null 一律 404）；`standalone_agent_host.kt:1924-1935`（列表对 size 无过滤全量列举）
- 问题：相册已存 >50MiB 视频在 `scope=all_visible` 列表中可见，GET/{id} 回「媒体不存在」。50MiB 内下载峰值内存约为 2 倍文件体积（流数组扩容 + toByteArray 再拷贝），4 个 HTTP worker 并发回读可逼近堆上限，与「流式返回」契约不符。本 API 上传文件（≤50MiB）回读路径不受影响。
- 建议：下载改流式直写响应（需响应流接口，与上传 Bounded 流对称）；若保留上限，超限回 413 而非 404，并让列表/下载口径一致。

#### t0151_code_f0007 - 通知未授权响应缺引导字段，撤销授权后旧缓存仍可读

- 严重度：minor
- 置信度：高
- 锚点：契约区范围 notifications 条「返回 permission_granted=false 与引导字段」
- 位置：`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:265-281`（仅 ok/permission_granted/notifications）；`src/app/src/main/java/com/aiou/agent/service/aiou_notification_listener_service.kt:58-61`（断开仅置 connected=false，不清缓存）
- 问题：未授权时调用方只有 false，无设置引导标记（关联 spec 亦要求「设置引导标记」）；授权后在系统设置撤销，环形缓存历史条目仍被 GET 返回，呈现 permission_granted=false 但 notifications 非空。
- 建议：未连接时补引导字段（如通知使用权设置动作标记）且不回历史条目；或在 `onListenerDisconnected` 清空缓存。

#### t0151_code_f0008 - batch 语义 swipe 的 duration_ms 无范围校验

- 严重度：minor
- 置信度：高
- 锚点：行为缺陷（AC-0001 参数边界）；与坐标分支校验不一致
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:496-521`（坐标分支 `:500` 校验 100..5000，语义分支 `:519` optInt 无校验）；`:1054` batch swipe 复用该构建器
- 问题：`{"action":"swipe","direction":"up","duration_ms":999999999}` 可直达执行器：ble_rel 路径按 ms 长睡持 press（swipe 分支不走分片停检），abs 路径把超长时长原样下发固件。单动作端点共用同一构建器，同洞同修。
- 建议：在 swipeAction 两分支统一校验 duration_ms 100..5000。

#### t0151_code_f0009 - 媒体列表无 LIMIT 全集合扫描，内存归并取 limit

- 严重度：minor
- 置信度：高
- 锚点：行为缺陷（性能）
- 位置：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1882-1894`（Images/Video 双集合无上限 query 全部行）；`:1924-1934`（内存 sort 后 take(limit≤100)）
- 问题：`GET /v1/media?limit=20` 仍遍历两集合全部行并建 Row 列表，大相册单次列表为 O(N) 延迟与内存，结果正确但代价与 limit 无关。
- 建议：每集合在查询层限行（如 QUERY_ARG_LIMIT 或 sortOrder 附 LIMIT limit），归并后排序取 limit。

#### t0151_code_f0010 - 媒体权限按 any() 判定，scope 与下载放行口径 overclaim

- 严重度：minor
- 置信度：中（scope 代码确定；下载 500 路径取决于系统对越权开流的错误类型）
- 锚点：契约区范围「scope 字段诚实标明」
- 位置：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1853-1862`（`permissions.any{}`）；`:1876`（任一授予即 all_visible）；`:1967-1968`（canReadMedia 共用同一判定）
- 问题：仅授予 READ_MEDIA_IMAGES 未授视频权限时，列表 scope 仍标 all_visible（视频实际仅自有项）；download 对他人视频可能通过 canRead 后在 openInputStream 抛 SecurityException，经控制器兜底变 500 而非约定 404。
- 建议：按图片/视频分别判定权限并据实标 scope（或任一缺失降为 app_written_only）；download 开流 SecurityException 归 null→404。

### 结论

- 前轮 finding 复核：无前轮（Round 1）。
- 本轮新发现：10 条（critical 1、important 5、minor 4）
- 未进表的提示：
    - 文件过大（按标准仅提示，不进 finding 表）：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 3001 行（本轮 +367）、`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt` 1559 行、`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt` 742 行、`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt` 490 行、`src/app/src/test/java/com/aiou/agent/api/api_full_surface_test.kt` 1237 行（本轮 +267），均超对应阈值且本 task 有增量，后续 task 继续堆大前建议拆分。
    - 圈复杂度手算近似 ≥10 仅提示：batchAction ≈11、uploadMedia ≈11、wakeScreen ≈11、listMedia ≈10；executeBatchStep 表驱动转发为主，归入同类提示。
    - 低置信/范围外观察：batch 循环仅把 ApiBadRequest 转步回执（`open_api_controller.kt:996-1000`），runtime 抛其他异常将经门闩兜底变 500 并丢失回执/终态 observation，但生产 execute 以 ExecutionResult 回报为主、观察层多 null 兜底，置信度低；媒体超限在 `use` 关流前删行（`standalone_agent_host.kt:1819-1824`）与异常路径关流后删行（`:1844`）顺序不一致，pending 行于开流时删除的系统行为未真机验，置信度低；`executeAtomicAction` 在 snapshot 前认领 atomicRunning（`standalone_agent_host.kt:862-871`）且 snapshot 在 try 外（`:941` 起），snapshot 抛异常可泄漏认领，为既有代码（非本 diff 引入），范围外提示。
    - 已核无 finding 项：ROUTE_SPECS（`open_api_controller.kt:1501-1510`）与 handler 分派（`:161-166,204`）一致；bridge 变体未误拦（`src/app/src/main/java/com/aiou/agent/api/api_edition.kt:21-32` 仅拦 tasks/vlm-profiles/wake-words/voice 两端点）；技能/指南/架构文档四组端点均覆盖；AgentConfig 新字段默认 false + AgentState has 兼容读取（`agent_state.kt:130-134`）；通知缓存同步锁内存态无落盘写点；媒体单槽 CAS 与 finally 释放（`standalone_agent_host.kt:1793,1848-1850`）、MIME 白名单（`:1762-1768`）、声明长度先行 413（`open_api_http.kt:246-247` 与宿主 `:1788`）、删除自有判定（`:1996`）；keep_awake 同步启停对称（`:2021-2038`）；secure 分支先于上滑（`:2067` 先于 `:2077`）；batch 终态 observation 按 include 标志返回（`open_api_controller.kt:1027-1029`）、expect 逐项复核（`:1010-1018`）、tap_element/open_url 类型化分支（`:1089-1113`）；expect 失配步计入 completed_steps 为「已执行」语义，可接受。
    - 验证方式：静态审查锚点 diff 与测试断言文本，未运行 gradle/pytest（派审约束禁止跑全量门禁）。
- 总体判断：FAIL。f0001 critical 与 f0002-f0006 important 未解决，AC-0001/AC-0005 打勾不实。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VOID，re_verified。步序/400/409/失败与 expect 短路/终态 observation 代码成立，但硬急停落步间窗口被 `executeAtomicAction:872` 的 reset 清除、后续步仍下发（f0001）。
- AC-0002：TICK-VALID，re_verified。MIME 白名单、声明 413、IS_PENDING 两段式与失败删行、单槽、删除自有与 404、真机 SHA/坏 MIME 证据支撑 AC 字面场景；空体截断与下载流式边缘缺陷见 f0005/f0006。
- AC-0003：TICK-VALID，re_verified。内存环形缓存过滤/倒序/淘汰/清空与 permission=connected 语义代码成立，真机授权前后对照齐备；引导字段与撤销残留见 f0007，不改变 AC 字面三要件。
- AC-0004：TICK-VALID，re_verified。状态直读、keep_awake 持久化即时启停、secure 先行拒绝手势、真机 dumpsys 与 409 证据支撑 AC 字面场景；并发门闩与服务停止释放见 f0003/f0004。
- AC-0005：TICK-VOID，trust_prior。依赖 `evidence/device_verify.json` 与改写后 AC 口径；原文「走通」被本交付改成 tap 短路即实证，无用户确认记录（f0002），reviewer 无法独立复验真机态。

coverage = 4 / 5

verdict: FAIL

## Round 2 (2026-12-11T00:21:24+08:00)

reviewed_scope: 960f3d1f16234a0b

### Findings

#### t0151_code_f0011 - batch 内 open_url 步绕过 resetStop 透传，步间急停被默认 reset 清除后仍下发深链

- 严重度：critical
- 置信度：高
- 锚点：AC-0001（中途硬急停立即在当步短路停止，后续步骤绝不下发外设）；前轮 t0151_code_f0001 修不彻底
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:1107-1121`（batch 的 `open_url` 步直调 `runtime.openUrl(uri)`，未传 `resetStop`）；`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:414,428-435`（`openUrl` 无 resetStop 参数，调用 `executeAtomicAction` 缺省 `resetStop=true`）；`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:860,874`（缺省即 `reset()` 清停态）
- 问题：步间窗口仍在 open_url 分支重开。批内第 2..n 步为 `open_url` 时，若急停触发于前一步完成之后（如 expect 回读 `open_api_controller.kt:1012` 窗口内），`executeAtomicAction` 先默认 reset 清除 `stopped`，`PeripheralActuator:350` 入口停检失效，Launch 分发经 `standalone_open_api_runtime.kt:431-434` 的 launcher lambda 真实 `startActivity(intent)` 下发深链。其余主路径已闭合：控制器仅首步 `resetStop=true`（`open_api_controller.kt:999`）、后续经 `executeBatchStep(:1046-1053)` 透传至宿主不 reset（`standalone_open_api_runtime.kt:100-105`、`standalone_agent_host.kt:874`），`tap_element` 解析后同样走 `run()` 同路径（`:1096-1098`），停态由执行器入口回 `EXECUTION_ABORTED` 短路（`peripheral_actuator.kt:350-355`）。
- 建议：`OpenApiRuntime.openUrl` 增加 `resetStop` 参数，batch 调用透传 `index == 0`、单动作端点传 `true`，生产实现传至 `executeAtomicAction(resetStop=…)`，并在分发前复核 `isStopped`；补 batch `[wait, open_url]` 步间停注入用例，断言急停后未调用 `startActivity`。

### 结论

- 前轮 finding 复核（以暂存 diff 与现行代码为准）：
    - t0151_code_f0001：修不彻底。tap/type/launch/wait/back/home 等主路径步间急停已闭合（证据见 f0011 位置栏），但 batch `open_url` 步绕过透传仍可下发，残留见 t0151_code_f0011。
    - t0151_code_f0002：已消除。`docs/tasks/t0151_fleet_batch_media_notifications_screen_api/task.md:42` 的 AC-0005(3) 已注明「Gate1 无人适配授权：板接 Mac 拓扑下 tap/type 真机执行段不可达，登记偏差不冒充走通」，`evidence/device_verify.json:21` 同口径登记；现行 AC 字面（执行至 tap 步短路、type 未下发）与证据一致。
    - t0151_code_f0003：已消除。`standalone_agent_host.kt:2119-2141` 上滑分支在 `executionLock` 内认领 `atomicRunning`（占用回未认领），且 `!claimed || AgentStopHub.controller().isStopped()` 时释槽回 `WAKE_FAILED` 不下发 `pointer.swipe`；安全锁分支仍先于上滑返回（`:2109-2113`）。
    - t0151_code_f0004：已消除。`src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:106-108` 的 `onDestroy` 首行调 `StandaloneAgentHost.releaseKeepAwakeLock()`，`standalone_agent_host.kt:2059-2064` 同步释放并置空（只释锁、不清持久化 flag，重启由 `applyKeepAwakeFromConfig:2066-2071` 重获）。
    - t0151_code_f0005：已消除。`standalone_agent_host.kt:1829-1842` 关流后校验：`written == 0` 或声明不符均删行并回类型化错误（`EMPTY_MEDIA`/`MEDIA_WRITE_FAILED`，控制器 `open_api_controller.kt:1151` 映射 400），截断/空体不再发布。
    - t0151_code_f0006：已消除。下载改流式直写：宿主回 `InputStream` 无尺寸上限（`standalone_agent_host.kt:1993-2010`）、控制器组装流响应（`open_api_controller.kt:1161-1169`）、HTTP 层 8KiB 分块拷贝（`open_api_http.kt:381-391`）；已存 >50MiB 媒体不再因整包超限回 null/404。
    - t0151_code_f0007：已消除。`standalone_open_api_runtime.kt:272-298` 未授权（未连接）时条目门控为空并给 `guidance` 引导字段；`aiou_notification_listener_service.kt:63-67` 断开即 `AiOuNotificationCache.clear()`。
    - t0151_code_f0008：已消除。`open_api_controller.kt:499-500,514-515` 坐标与语义两分支均校验 `duration_ms 100..5000`，batch 与单端点共用 `swipeAction`。
    - t0151_code_f0009：已消除。`standalone_agent_host.kt:1899` 查询层 `sortOrder` 拼 `LIMIT $limit`，图片/视频两集合及权限回退查询均传 capped 上限（`:1922-1935`），归并后仅内存排序取 limit。
    - t0151_code_f0010：已消除。`standalone_agent_host.kt:1873-1879` 按图/视频分别判 `READ_MEDIA_IMAGES`/`READ_MEDIA_VIDEO`；列表双权限齐备才标 `all_visible`、否则 `app_written_only`（`:1918-1920`）；`canReadMedia:1984-1991` 按 mime 分集合判定，`downloadMedia:2005-2009` 开流 `SecurityException`/泛异常收敛 null → 控制器 404（`open_api_controller.kt:1162-1163`）。
- 本轮新发现：1 条（critical 1，即 t0151_code_f0011，属 f0001 的 open_url 残留路径）
- 未进表的提示：
    - 文件过大（按标准仅提示，不进 finding 表）：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 3060 行、`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt` 1571 行、`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt` 760 行、`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt` 513 行、`src/app/src/test/java/com/aiou/agent/api/api_full_surface_test.kt` 1362 行，均超对应阈值且本 task 有增量，后续 task 继续堆大前建议拆分。
    - 圈复杂度手算近似 ≥10 仅提示：batchAction、uploadMedia、wakeScreen、listMedia 仍在该量级（Round 1 已列），本轮修复未新增显著分支，沿用提示不进表。
    - 低置信观察：Launch 步在落定等待（`peripheral_actuator.kt:433-436,600-606`）内命中急停仍回 ok=true，后续普通步骤会被停态短路，仅回执诚实性存疑；wake 的 `isStopped` 检查至 `swipe` 间存在固有窄时序窗；下载 `Content-Length` 取 MediaStore `SIZE` 列（`standalone_agent_host.kt:1962,2003`），与实际流不一致时可能截断，均低置信不进表。
    - 验证方式：静态审查暂存 diff 与现行代码，未运行 gradle/pytest（派审约束禁止跑全量门禁）。
- 总体判断：FAIL。t0151_code_f0011 critical 未解决，AC-0001 打勾不实；其余前轮 finding 均已消除。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VOID，re_verified。步序/400/409/失败与 expect 短路、主路径步间急停透传已成立，但 batch `open_url` 步默认 reset 清急停后仍下发深链（t0151_code_f0011）。
- AC-0002：TICK-VALID，re_verified。上传空体/声明不符删行拒绝、下载改流式直写、删除后 404、MIME/体积类型化错误代码成立。
- AC-0003：TICK-VALID，re_verified。未授权门控空条目+guidance、断开清缓存、过滤/倒序/淘汰/清空代码成立。
- AC-0004：TICK-VALID，re_verified。状态直读、keep_awake 即时启停+服务 onDestroy 释放、wake 上滑纳入执行槽与停态检查、安全锁先行拒绝代码成立。
- AC-0005：TICK-VALID，trust_prior。Gate1 无人适配授权依据已在 AC 文本注明（`task.md:42`），`evidence/device_verify.json` 四线记录与修订后 AC 口径一致，静态审查无法独立复跑真机。

coverage = 4 / 5

verdict: FAIL

## Round 3 (2026-12-11T00:28:02+08:00)

reviewed_scope: 2e9f077782340a0c

### Findings

本轮无新 finding（0 条）。

### 结论

- 前轮 finding 复核（以暂存 diff 与现行代码为准，不采信处置表）：
    - t0151_code_f0011：已消除。控制器 batch 循环仅首步 `resetStop=true`（`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:999`），`open_url` 步改经 `runtime.openUrlForBatch(uri, resetStop)`（`:1111`），单动作端点仍走 `runtime.openUrl(uri)`（`:959`，standalone 侧固定 `resetStop=true`，语义不变）；standalone 实现覆写 `openUrlForBatch` 并透传至 `openUrlInternal` → `executeAtomicAction(resetStop=…)`（`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:414-417,433-441`），宿主仅 `resetStop=true` 时 `reset()`（`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:874`），深链 `startActivity` 仅在 launcher lambda 内（`standalone_open_api_runtime.kt:436-439`）、经 `PeripheralActuator:350-355` 入口停检后于 `:433` 才调用。步间窗口全路径核毕：tap/long_press/swipe/pinch/double_tap/drag/type/key/launch/wait/back/home 与 `tap_element` 解析后均经 `runtime.executeBatchStep(action, resetStop)`（`open_api_controller.kt:1053,1096-1098`）进入同一宿主入口，`wait` 另有 `PeripheralActuator:449-451,608-627` 步内停检，`open_url` 的 scope 解析与前台回读（`standalone_open_api_runtime.kt:419-448`）均为只读、实际下发只此一处；急停落 expect 回读（`open_api_controller.kt:1011-1012`）或 resolve 窗口时，次步入口停检回 `EXECUTION_ABORTED` 短路，后续步不下发。测试替身侧亦同步覆写并断言第 2 步 `open_url` 的 `resetStop=false`（`src/app/src/test/java/com/aiou/agent/api/api_full_surface_test.kt:259-262,724`），静态核验未跑测试。
    - t0151_code_f0001：已消除（f0011 残留路径随上条一并闭合，实现层无剩余绕过入口）。
    - t0151_code_f0002：未回退。`docs/tasks/t0151_fleet_batch_media_notifications_screen_api/task.md:42` AC-0005(3) 仍注明 Gate1 无人适配授权与「登记偏差不冒充走通」，`evidence/device_verify.json:21` 同口径。
    - t0151_code_f0003：未回退。wake 上滑仍在执行槽内认领 `atomicRunning` 且停态命中不下发 `pointer.swipe`（`standalone_agent_host.kt:2114-2141`），安全锁分支先行返回（`:2109-2113`）。
    - t0151_code_f0004：未回退。服务 `onDestroy` 仍释保活唤醒锁（`src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:106-108` → `standalone_agent_host.kt:2059-2064`，只释锁不清持久化 flag，重启由 `:2066-2071` 重获）。
    - t0151_code_f0005：未回退。关流后 `written==0` 或与声明不符均删行拒绝（`standalone_agent_host.kt:1829-1842`），HTTP 层声明 50MiB 先行门槛与 Bounded 流不变（`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:244-257`）。
    - t0151_code_f0006：未回退。下载仍为流式直写（`standalone_agent_host.kt:1993-2010` → `open_api_controller.kt:1161-1169` → `open_api_http.kt:381-388` 8KiB 分块），无整包上限回 null 路径。
    - t0151_code_f0007：未回退。未授权门控空条目并给 `guidance`（`standalone_open_api_runtime.kt:272-298`），监听断开即清缓存（`src/app/src/main/java/com/aiou/agent/service/aiou_notification_listener_service.kt:63-67`）。
    - t0151_code_f0008：未回退。坐标与语义 swipe 两分支均校验 `duration_ms 100..5000`（`open_api_controller.kt:499-500,514-515`），batch 复用 `swipeAction`（`:1061`）。
    - t0151_code_f0009：未回退。列表查询层仍拼 `LIMIT $limit`（`standalone_agent_host.kt:1899`），两集合及权限回退查询均传 capped 上限（`:1916-1936`）。
    - t0151_code_f0010：未回退。图/视频权限分别判定（`standalone_agent_host.kt:1873-1879`）、双齐才标 `all_visible`（`:1918-1920`）、`canReadMedia` 按 mime 分集合判定（`:1984-1991`）、开流异常收敛 null → 404（`:2005-2009`、`open_api_controller.kt:1162-1163`）。
- 本轮新发现：0 条。
- 未进表的提示：
    - 接口默认实现仍丢弃 `resetStop`（`src/app/src/main/java/com/aiou/agent/api/open_api_runtime.kt:46,99`：`executeBatchStep`/`openUrlForBatch` 默认直调 `execute`/`openUrl`）；但生产唯一实现为 `StandaloneOpenApiRuntime` 且已覆写两方法，`OpenApiServiceHost` 仅注入该实现（`standalone_open_api_runtime.kt:661-670`），默认路径无生产可达入口，仅为后续新增实现须覆写的契约陷阱，不构成当前 AC 缺陷，不进 finding 表。
    - 文件过大（按标准仅提示，不进 finding 表）：`standalone_agent_host.kt` 3060 行、`open_api_controller.kt` 1571 行、`standalone_open_api_runtime.kt` 766 行、`open_api_http.kt` 513 行、`api_full_surface_test.kt` 1431 行，均超对应阈值且本 task 有增量，后续 task 继续堆大前建议拆分。
    - 圈复杂度手算近似 ≥10 仅提示：batchAction、uploadMedia、wakeScreen、listMedia 仍在该量级（Round 1 已列），本轮修复未新增显著分支，沿用提示不进表。
    - 低置信观察（沿 Round 2，未回退亦非本轮新增）：Launch 落定等待内停仍回 ok=true 但次步停检短路、无后续下发（`peripheral_actuator.kt:433-436,600-606`）；`wait` 步内停回执无类型化 `error_code`、batch 层收敛为 `STEP_FAILED`（`:451`、`open_api_controller.kt:1007`），仅回执诚实性存疑；执行器入口停检至实际下发间的固有窄时序窗与下载 `Content-Length` 取 MediaStore `SIZE` 列的截断风险同前，均低置信不进表。
    - 验证方式：静态审查暂存 diff 与现行代码，未运行 gradle/pytest（派审约束禁止跑全量门禁），不谎称已跑。
- 总体判断：PASS。t0151_code_f0011 已消除，Round 2 其余十项均未回退，本轮无新 blocking finding，五条 AC 打勾成立。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。batch 首步 reset、其余步（含 `open_url` 经 `openUrlForBatch`、`tap_element` 解析后）透传停态至 `executeAtomicAction` 与执行器入口停检的贯穿链静态核毕（`open_api_controller.kt:999,1053,1111`、`standalone_open_api_runtime.kt:100-105,416-441`、`standalone_agent_host.kt:874`、`peripheral_actuator.kt:350-355`），步间急停无剩余绕过入口。
- AC-0002：TICK-VALID，re_verified。空体/声明不符删行拒绝（`standalone_agent_host.kt:1830-1842`）、下载流式直写（`:1998`、`open_api_http.kt:381-388`）、删除后 404 与 MIME/体积类型化错误代码成立。
- AC-0003：TICK-VALID，re_verified。未授权门控空条目+guidance、断开清缓存、过滤/倒序/淘汰/清空代码成立（`standalone_open_api_runtime.kt:272-298`）。
- AC-0004：TICK-VALID，re_verified。状态直读、keep_awake 即时启停+服务停止释放、wake 上滑纳入执行槽与停态检查、安全锁先行拒绝代码成立（`standalone_agent_host.kt:2059-2064,2109-2141`）。
- AC-0005：TICK-VALID，trust_prior。Gate1 无人适配授权依据已在 AC 文本注明（`task.md:42`），`evidence/device_verify.json` 四线记录与修订后 AC 口径一致，静态审查无法独立复跑真机。

coverage = 4 / 5

verdict: PASS
