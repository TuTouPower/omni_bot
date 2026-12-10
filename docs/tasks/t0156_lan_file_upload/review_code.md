# Task review t0156（reviewer_focus: 代码）

- task：`t0156_lan_file_upload`
- spec：`docs/tasks/t0156_lan_file_upload/task.md`
- diff_anchor：`dfcf7d0b3af04bbc5e1273ad67f6e6e85daafb74`
- target：`git diff dfcf7d0b3af04bbc5e1273ad67f6e6e85daafb74`（以暂存 diff 为准，工作区与暂存一致）
- round：1
- reviewed_at：2026-12-11T00:47:22+08:00

reviewed_scope: fe2553718dbf0abe

## Round 1 (2026-12-11T00:47:22+08:00)

### Findings

#### t0156_code_f0001 - 纯停顿空闲超时被 30 秒 socket 超时抢先并误报 500，非文档承诺的 15 秒/408

- 严重度：important
- 锚点：AC-0003（触发空闲时限结束传输）；diff 内文档契约 `.repo_template/skills/omni-bot-api/SKILL.md:228-230` 与 `docs/guides/open_api.md:129` 均载明空闲 15 秒、超时 408
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:241-244,429-430`；`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:2021,2042-2045,2138-2140`；`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:1179-1181`
- 问题：`copyFileBounded` 的空闲/总时限检查全部在阻塞 `input.read(buffer)` 返回之后（`:2042-2045`），而socket 单次读超时被放宽到 30 秒（`STREAMING_UPLOAD_SOCKET_TIMEOUT_MS`，大于宿主 15 秒空闲时限）。失败场景：客户端声明长度后发部分字节即静默停顿不再发送——读阻塞满 30 秒抛 `SocketTimeoutException`，检查根本没有机会执行，异常落宿主泛 `Exception` 分支收敛 `FILE_WRITE_FAILED`，控制器映射为 500（`:2138-2140` → `:1181`）。对照「停顿 20 秒后继续发一个字节」时读能返回、检查能抛 `IDLE_TIMEOUT` 并得 408——即仅「停顿后恢复」形态达标，规范的纯停顿形态有时长（30 秒≠15 秒）与状态码（500≠408）双错位；单次读阻塞跨越 10 分钟总时限截止点时同理误报为写入失败而非 `FILE_TOTAL_TIMEOUT`。残缺行确被删除，仅时限语义与文档不符。宿主单测 `SlowStream` 是「sleep 后返回数据」的假流、永不抛 socket 超时异常（`file_upload_host_test.kt:20-31,62-81`），绿灯无法暴露该生产路径。
- 建议：文件路由的 socket 超时与 15 秒空闲时限对齐（或不大于空闲时限），并在宿主捕获 `SocketTimeoutException` 映射为 `IDLE_TIMEOUT`→408，两层择一不可只做前者（仅缩短超时仍落泛分支得 500）；总时限跨越停顿的情形由同一映射覆盖。
- 置信度：高

#### t0156_code_f0002 - 关闭监听不终止在途上传，停服后仍可完成发布并占用槽位/工作线程

- 严重度：important
- 锚点：AC-0002「关闭监听时，释放传输资源并清理未完成条目，不发布残缺文件」（发布完整文件同样违反停服即停收的语义）
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:83-91`（`stop()` 仅关监听 socket 并 `shutdownNow()`）；`:119-147,208-306`（已接受 client socket 无登记表、无处可关）；`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:2040-2051,2099-2111`（拷贝循环不查运行标志/中断，拷贝结束无条件发布）
- 问题：`stop()` 关闭的是监听 socket，已建立连接不受影响；`shutdownNow()` 的中断无法打断阻塞中的socket 读；拷贝循环在每读后也不检查监听状态或中断标志。失败场景：客户端以 10 秒间隔滴灌上传中途关闭「电脑控制」，客户端对已建立连接无感而继续发送，拷贝照常完成并走 `IS_PENDING=0` 发布（`:2107-2111`）——监听关闭后文件仍落盘发布，单槽与工作线程被占用至自然结束（最坏至总时限/socket 超时），与 AC-0002 的停服清理条款不符；新监听重启后旧上传仍持全局 `fileUploadSlot` 使新上传持续 409。该模式与既有媒体面同型，但 AC-0002 在本 task 明文纳入此条款，不能以继承为由豁免。
- 建议：服务端登记在途已接受 socket 并在 `stop()` 时统一关闭（读抛异常→宿主泛分支删行），或给拷贝循环注入监听运行检查并在每次读返回后中止删行；修复应同时覆盖 `/v1/media` 在途上传。
- 置信度：高

#### t0156_code_f0003 - AC-0004 未打勾，与 progress「全部满足」矛盾，按规则记 TICK-VOID

- 严重度：important
- 锚点：AC-0004 打勾真实性（`docs/tasks/t0156_lan_file_upload/task.md:31` 为 `- [ ]`）
- 位置：`docs/tasks/t0156_lan_file_upload/task.md:31`；`docs/tasks/t0156_lan_file_upload/progress.md:52`；`docs/tasks/t0156_lan_file_upload/evidence/device_verify.json:1-14`
- 问题：暂存版 task.md 仅 AC-0001~0003 打勾，AC-0004（`[deploy]` 真机条）仍为未勾选，与派审说明「四条 AC 已打勾」及 progress 自述「结果：全部满足」不一致；按共享规则未打勾 AC 一律 TICK-VOID、任一 TICK-VOID 即 FAIL。证据文件已覆盖 PDF/ZIP/无扩展名/60 MiB 大文件回读 SHA、同名独立保存、中断无残行、并发 409 与 health 200 等场景，故此项本质是状态不一致而非实现缺失，但其「可见性」记录为 Downloads 的 content 查询列举（`device_verify.json:10`），与 AC 字面「系统文件管理器的『下载』中可见且可打开」尚有口径差，实施侧须先确认等价性再勾选。
- 建议：实施方复核证据与 AC 字面口径（必要时补文件管理器可见/可打开留证）后就地打勾 AC-0004，并使 task.md、progress.md、evidence 三方一致，再派下一轮 review（打勾改变指纹，须重审）。
- 置信度：高（未勾选事实由暂存文件直接可见）

#### t0156_code_f0004 - Content-Length 以 Int 解析，负值误报 413、超 2 GiB 声明误走 400 而非 413

- 严重度：minor
- 锚点：AC-0002（无效 Content-Length 返回明确客户端错误；超出上限返回 413）
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:235,251-254`
- 问题：`contentLength` 以 `toIntOrNull()` 解析后所有路由共用。`Content-Length: -5` 得 -5 命中 `contentLength < 0` 分支回 413「请求体超出上限」，语义错位（无效声明应为 400）；声明 `3000000000`（>2 GiB，必然超 256 MiB 上限）解析溢出为 null→0，走流式分支后被宿主以 `INVALID_CONTENT_LENGTH` 回 400，而非 AC-0002 要求的 413。256 MiB 边界本身（含恰等放行）正确，且两条路径都不读体、无资源风险，故仅状态语义问题；解析为既有共享代码，媒体路由有同型表现。
- 建议：声明长度改以 Long 解析并分流：非数字/负值走 400（可复用宿主 `INVALID_CONTENT_LENGTH`），大于路由上限走 413。
- 置信度：高

#### t0156_code_f0005 - 文件名控制字符校验漏 DEL 与 C1 控制字符

- 严重度：minor
- 锚点：AC-0002（无效文件名返回客户端错误）；范围「仅接受文件显示名」
- 位置：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:2073-2078`
- 问题：校验仅拒 `it.code < 0x20`，U+007F（DEL）与 U+0080–U+009F（C1 控制）可通过校验并写入 `DISPLAY_NAME` 返回成功，而非 400 `INVALID_FILE_NAME`。路径分隔符、`"."`/`"..."` 及 C0 控制（含 CR/LF/Tab）覆盖完整，此项仅DEL/C1 漏网；无路径遍历或注入面，属校验完备性问题。
- 建议：改为 `name.any { it.isISOControl() }`（覆盖 0x00–0x1F 与 0x7F–0x9F）。
- 置信度：高

#### t0156_code_f0006 - socket 超时放宽经共享流式分支连带作用于 /v1/media，但媒体拷贝无时限执法

- 严重度：minor
- 锚点：AC-0003（现有 `/v1/media` 行为回归）；共存无回归要求
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:238-244`（`isStreamingUpload` 含媒体）；`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1780-1791`（`copyMediaBounded` 无任何时间检查）
- 问题：注释称放宽依据「运行时拷贝循环执法（t0156）」，但该执法仅存在于文件拷贝；媒体拷贝只有上限计数。既有媒体停顿中止界由 5 秒客户端读超时收敛至 30 秒：慢滴灌（间隔\<30 秒）可无限期持有媒体单槽与一个工作线程（4 工作池下 health/急停仍有余量，故仅 minor），且该行为变更未写入媒体文档与回归覆盖。JSON 路由不受影响（非流式分支不变）。
- 建议：30 秒放宽仅作用于 `FILES_PATH`，媒体保持 `clientTimeoutMs`；若确要同等放宽媒体，须在 `copyMediaBounded` 补空闲/总时限或在指南/SKILL 明示媒体新时限。
- 置信度：高（行为变更事实）；危害评级为 minor

### 结论

- 前轮 finding 复核：Round 1，无前轮。
- 本轮新发现：6 条（critical 0、important 3：f0001–f0003；minor 3：f0004–f0006）。
- 重点面复核结论（无 finding 项）：
    - HTTP 声明门禁：`POST /v1/files` 于读体前按 256 MiB 先行拒绝（`open_api_http.kt:245-254,429`），等值放行、+1 由既有真实 socket 用例锁定（`open_api_server_test.kt:987-1010`）；`Transfer-Encoding` 存在即 400 且先于长度门禁（`:252`）；流式透传共用 `BoundedLengthInputStream` 按声明截断（`:263,449-468`）。
    - 宿主写入：`IS_PENDING=1` 插入、写毕校验后置 0 两段发布（`standalone_agent_host.kt:2086-2111`）；空体（`:2099-2102`）、声明不符（`:2103-2106`）、置 0 失败（`:2108-2111`）与各类异常均删行不发布（`:2130-2140`）；上限为写前检查、固定 8 KiB 缓冲（`:2037-2050`）；单槽 CAS 获取、`finally` 释放含 try 内早退路径（`:2079-2081,2141-2143`）；同名实际名经发布后回读查询回执（`:2112-2129`），真机证据同名独立保存并回实际名（`device_verify.json:7`）。
    - MIME：控制器先剥参数小写（`open_api_controller.kt:1162`）、宿主再以正则消毒否则回落 `application/octet-stream`（`standalone_agent_host.kt:2055-2058`），与 AC-0001「未知 MIME 可用通用类型」及宿主单测口径一致。
    - 控制器与路由：400/408/409/413/500 映射齐全（`:1174-1181`），408 原因行已补（`open_api_models.kt:45`）；登记入 `ROUTE_SPECS` 单一事实来源（`:1545`）并由既有 Skill 契约测试按模板行+参数词形派生覆盖（`open_api_skill_contract_test.kt:24-72`，SKILL 参数三项齐全）；bridge 不在不支持集内（`api_edition.kt:25-32`），与真机桥接证据一致；指南/架构蓝图/spec 任务清单同步更新。
    - 审计与限流：入站限流先于读体（`open_api_http.kt:231-233,312-318`），急停豁免脚本不变；审计仅方法/路径（去查询串）/状态/声明体积/耗时（`:297-304`，`api_audit_log.kt:39-48`），不记文件名与文件内容。
    - 共存回归：JSON 非流式分支（`open_api_http.kt:269-285`）、备份上限分支顺序、媒体上限 50 MiB 与拷贝逻辑未改；生产唯一运行时已覆写 `uploadFile`（`standalone_open_api_runtime.kt:313-320`），接口默认回 UNSUPPORTED 仅为无生产可达入口的契约兜底。
- 未进表的提示：
    - 文件过大（按标准仅提示、不进 finding 表，均超阈值且本 task 有增量）：`standalone_agent_host.kt` 3188 行、`open_api_controller.kt` 1599 行、`standalone_open_api_runtime.kt` 774 行、`open_api_http.kt` 523 行、`api_full_surface_test.kt` 1537 行、`open_api_server_test.kt` 1427 行，后续继续堆大前建议按媒体/文件上传职责拆分。
    - 圈复杂度手算近似 ≥15 仅提示：新增 `uploadFile` 短路分支密集（约 20，含名称多重条件与 `when` 分支表），本轮相关可观测缺陷已由 f0001/f0002 锚定，不另成复杂度 finding；后续可拆校验与发布两步。
    - 同名回读失败时回退请求名（`standalone_agent_host.kt:2113-2122`）：查询异常即回执可能与实际名不符，属已发布成功后的窄窗，仅低置信观察。
    - 派审渲染产物缺失：`.scratch/review_prompts/code_review_prompt.md` 不存在（目录为空），本轮改读 `.repo_template/docs/review_prompts/code_prompt.txt` 与 `share_prompt.txt` 源模板全量规则，并按 renderer 同源函数 `monitoring.review_scope_fingerprint` 独立计算指纹 `fe2553718dbf0abe` 写入 `reviewed_scope`；契约区直接对照 `task.md` 契约区与上下文区。提请主会话核查渲染落点。
    - 验证方式：静态审查暂存 diff 与现行代码，未运行 gradle/pytest（派审约束要求静态审查、实施侧全量门禁独立运行），本报告不声称门禁已跑。
- 总体判断：存在 3 条未解决 important（空闲超时语义、关停在途清理、AC-0004 状态不一致），FAIL。
- 系统性 follow-up：无独立 tid；f0002/f0006 的修复均落在共享 HTTP 服务面，实施时一并覆盖媒体在途面即可，不另立项。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。无鉴权流式上传任意类型、声明校验后固定缓冲直写、发布后回读实际名与回执字段（`standalone_agent_host.kt:2086-2129`、`open_api_controller.kt:1166-1172`），未知 MIME 回落 octet-stream（`:2055-2058`），限流与不含内容的审计在传输层（`open_api_http.kt:231-233,297-304`）；真机三类文件 SHA 回读证据同口径（`device_verify.json:4-6`）。
- AC-0002：TICK-VOID，re_verified。缺失/无效声明、路径/空文件名、413、同名实际名、断开与写失败删行均成立，但「关闭监听时释放并清理」未实现——停服不关已接受 socket 且拷贝继续发布（f0002，`open_api_http.kt:83-91`），与打勾语义不符。
- AC-0003：TICK-VOID，re_verified。超 50 MiB 流式、固定内存、持续慢传、总时限、单槽 409 与 health 可达均有实现与真机证据（`device_verify.json:8,12`），但纯停顿空闲超时被 30 秒 socket 超时抢先误报 500 而非 15 秒/408（f0001），核心时限语义未真实满足。
- AC-0004：TICK-VOID，trust_prior。暂存 `task.md:31` 该条未打勾，按规则作废；仅能依赖 `evidence/device_verify.json` 真机自述证据（静态审查无法复跑真机），且其可见性口径为 content 查询、非文件管理器字面留证（f0003）。

coverage = 3 / 4

verdict: FAIL

## Round 2 (2026-12-11T01:01:11+08:00)

reviewed_scope: 35a5615247dcc2b1

### 前轮 finding 复核

- t0156_code_f0001：修不彻底。状态码链已修：`copyFileBounded` 捕获 `SocketTimeoutException` 后按已流逝总时间归类 `TOTAL_TIMEOUT`/`IDLE_TIMEOUT`（`standalone_agent_host.kt:2044-2049`），宿主映射 `FILE_TOTAL_TIMEOUT`/`FILE_IDLE_TIMEOUT` 并删行（`:2138-2143`），控制器映射 408（`open_api_controller.kt:1179-1180`），纯停顿不再误报 500。但时序先后未变：文件路由 socket 单次读超时仍为 30 秒（`open_api_http.kt:248-251,440`），大于运行时空闲时限 15 秒（`standalone_agent_host.kt:2021,2052`），纯停顿在 30 秒先被 socket 超时打断而非 15 秒空闲检查触发，文档 15 秒声明仍不成立，详见 t0156_code_f0007。
- t0156_code_f0002：主链路已消除（登记时点残留见 t0156_code_f0008）。服务端以同步集合登记在途 socket（`open_api_http.kt:45-46`），`serve()` 入口登记、`finally` 移除（`:212-213,302-304`），`stop()` 关监听后逐个关闭登记 socket 并 `shutdownNow()`（`:86-91`）；关闭后阻塞读抛 `SocketException`，`copyFileBounded` 不吞非超时异常，宿主泛异常分支删未发布行并释放单槽（`standalone_agent_host.kt:2146-2150`），滴灌在途上传被打断且不发布，链路闭合。
- t0156_code_f0003：已消除。`task.md:31` AC-0004 已打勾，且文本已改为「以 MediaStore Downloads content query + content read 回读为可见性与完整性据；Flyme 文件管理器下载列表滚动多屏未直接定位到测试项，特此注明」，与 `evidence/device_verify.json:10` 的可见性记录（content query 列举、文件管理器多屏滚动未定位、改以 provider query + content readback 为据）口径一致。
- t0156_code_f0004：已消除。声明长度改 `toLongOrNull()` 长解析（`open_api_http.kt:240-243`）：原始值存在但解析失败、或解析值小于 0 返回 400「Content-Length 无效」（`:260-261`）；解析值大于路由上限返回 413（`:262-263`），含 3,000,000,000 超 256 MiB 文件上限的情形先于读体拒绝；等值仍放行至流式/宿主分支。
- t0156_code_f0005：已消除。文件名拒绝条件已扩展为 `it.code < 0x20 || it.code in 0x7F..0x9F`（`standalone_agent_host.kt:2082-2083`），覆盖 DEL 与 C1 控制字符，与路径分隔符、`"."`/`".."` 同分支返回 `INVALID_FILE_NAME`。
- t0156_code_f0006：已消除。30 秒放宽仅在 `isFileUpload` 时执行（`open_api_http.kt:245-251`）；媒体上传不进入该分支，保持 `serve()`/accept 时设置的既有 `clientTimeoutMs`（`:142,221`，默认 5 秒，`:446`），文件路由独立上限分支不变（`:252-257`）。

### Findings

#### t0156_code_f0007 - 空闲 15 秒声明仍被 30 秒 socket 超时抢先，纯停顿实际 30 秒才以 408 结束（f0001 修不彻底）

- 严重度：important
- 锚点：AC-0003「触发空闲或总时限时结束传输」；交付文档契约 `.repo_template/skills/omni-bot-api/SKILL.md:230`、`docs/guides/open_api.md:129`、`docs/blueprint/architecture.md:74` 均载明空闲 15 秒/总时限 10 分钟
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:248-251,440`；`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:2021-2022,2042-2053,2138-2143`；`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:1179-1180`
- 问题：本轮修复只对齐了状态码与错误码（408/`FILE_IDLE_TIMEOUT`），没有对齐触发时序。文件路由仍把 socket 单次读超时设为 `maxOf(clientTimeoutMs, 30_000)`，而拷贝循环的空闲检查是读返回后才执行（`:2051-2053`）、空闲阈值 15 秒（`:2021`），socket 超时恒大于空闲阈值。失败场景分两形态：(1) 纯停顿——发部分字节后静默不再发送，读阻塞至 30 秒被 `SocketTimeoutException` 打断，捕获分支按当时已流逝总时间归 `IDLE_TIMEOUT`（未超总时限时），最终 408 成立但实际停顿容忍 30 秒而非声明的 15 秒，单槽与工作线程多占用约 15 秒；(2) 停顿 16–29 秒后恢复一个字节——读在 socket 超时前返回，空闲检查在恢复时刻触发 408。同一停顿长度仅因是否恢复字节而在 15 秒与 30 秒两个时刻被判，纯停顿形态下 15 秒声明不成立。总时限跨停顿同理：停顿跨越 10 分钟截止点时，异常在最后一次读后 30 秒才抛出（截止可 overshoot 至近 30 秒），且捕获分支只比较抛错时与总时限的已流逝关系（`:2047-2048`），空闲阈值先于总时限跨越、但抛错时总时限也已跨越的停顿会被误归 `TOTAL_TIMEOUT`（状态码同为 408，仅错误码归类偏差）。持续有进度的子路径成立：读间隔小于 30 秒时每次读返回后检查空闲/总时限（`:2052-2053`），慢滴灌在总时限内完成、超限在下一块到达时中止。残缺行在各形态均被删除，仅时限语义与文档不符。
- 建议：文件路由 socket 单次读超时与运行时空闲时限对齐（不大于 15 秒空闲阈值，建议直接取空闲阈值并与宿主参数同源，避免transport层硬编码 30 秒与宿主参数分叉），保留本轮 `SocketTimeoutException` 捕获映射；归类改为按阈值跨越先后（空闲起点=最后一次读时刻、总时限起点=开始时刻，比较两者到期时刻）而非抛错瞬间总已流逝时间。
- 置信度：高

#### t0156_code_f0008 - 在途 socket 登记晚于 accept，排队未 serve 连接在 stop() 时不被确定性关闭

- 严重度：minor
- 锚点：AC-0002「关闭监听时，释放传输资源并清理未完成条目」之资源释放条款（主链路已由 f0002 修复，本项为登记时点残留边角，不推翻在途 serve 连接的清理结论）
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:141-147`（accept 后立即设超时并提交工作池）、`:86-91`（`stop()` 快照关闭）、`:212-213`（`serve()` 入口才登记）、`:91`（`shutdownNow()` 返回值被弃）
- 问题：登记发生在 worker 取到任务执行 `serve()` 之后，已 accept 但仍在工作池队列等待的连接（4 worker 忙时至多 8 个排队连接）自 accept 至被取走期间不在 `activeSockets` 内。此时调用 `stop()`：快照关不到排队 socket，`shutdownNow()` 丢弃排队任务（丢弃列表未被消费），这些 socket 既不被 serve 也不被确定性关闭，客户端连接保持打开而无响应，只能依赖对象不可达后的回收时机而非停服动作释放。另有窄窗：worker 已开始执行任务但被调度在 `:213` 登记前暂停时，`stop()` 快照同样漏掉该 socket，随后线程恢复登记并继续读，停服后仍可能完成一次已建立连接的请求处理。已进入 `serve()` 并登记的在途上传不受本项影响（见 f0002 复核）。
- 建议：在 accept 提交工作池前登记 socket，拒绝过载与 `serve()` 的 `finally` 中统一移除；或在停服路径同时关闭全部已 accept 未 serve 的连接。登记后 `serve()` 入口可复查运行标志/socket 状态，已关闭连接直接返回不进入控制器。
- 置信度：高（时点与队列丢弃结构事实）；触发概率与影响低，故定 minor

### 结论

- 前轮 finding 复核：f0001 修不彻底（408 已对齐、15 秒时序未对齐，续见 t0156_code_f0007）；f0002 主链路已消除（登记时点边角续见 t0156_code_f0008）；f0003、f0004、f0005、f0006 已消除，均以暂存 diff 与现行代码逐条核实，不采信处置表自述。
- 本轮新发现：2 条（critical 0、important 1：f0007；minor 1：f0008）。七视角扫毕除上述外无新 blocking：安全面无新增凭证/注入面（文件名、MIME、长度校验均在落盘前），契约面错误码映射齐全（400/408/409/413/500），性能面仍为固定缓冲流式拷贝，健壮性面关停主链路与异常删行闭合。
- 未进表的提示：
    - 文件过大（按标准仅提示、不进 finding 表）：`standalone_agent_host.kt` 3196 行、`open_api_controller.kt` 1599 行、`standalone_open_api_runtime.kt` 774 行、`open_api_http.kt` 533 行、`api_full_surface_test.kt` 1547 行、`open_api_server_test.kt` 1427 行，与 Round 1 同口径，本轮修复继续在上述文件内增量，后续建议按职责拆分。
    - 边界注记：`Content-Length` 字面量超出 Long 范围时 `toLongOrNull()` 为 null 按无效归 400 而非 413（`open_api_http.kt:241,260-261`）；Long 范围内超限归 413 已成立，超 Long 字面量不读体、无资源面，不另成 finding。
    - 圈复杂度沿 Round 1 提示：新增 `uploadFile` 短路分支密集，本轮可观测缺陷已由 f0007 锚定，不另成复杂度条目。
    - 派审渲染产物缺失：`.scratch/review_prompts/code_review_prompt.md` 不存在（`.scratch/review_prompts/` 目录为空），本轮改读 `.repo_template/docs/review_prompts/code_prompt.txt` 与 `share_prompt.txt` 源模板全量规则，并按渲染器同源函数 `monitoring.review_scope_fingerprint` 独立计算指纹 `35a5615247dcc2b1` 写入本轮 `reviewed_scope`；渲染文件内指纹值无从读取，提请主会话核查渲染落点。
    - 验证方式：静态审查暂存 diff 与现行代码，未运行 gradle/pytest（派审约束要求静态审查），本报告不声称门禁已跑。
- 总体判断：存在 1 条未解决 important（f0007：纯停顿空闲时序与 15 秒声明不符）且 AC-0003 打勾不成立，FAIL。
- 系统性 follow-up：无独立 tid；f0007 修复落在文件路由 socket 超时设定点，建议实施时与宿主空闲参数同源。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。无鉴权流式上传任意类型、声明门禁后固定缓冲直写、发布后回读实际名与回执（`standalone_agent_host.kt:2086-2137`、`open_api_controller.kt:1159-1181`），未知 MIME 落 octet-stream（`:2063-2066`），真机 PDF/ZIP/无扩展名/60MiB 回读 SHA 证据同口径（`device_verify.json:4-8`）。
- AC-0002：TICK-VALID，re_verified。无效声明/文件名/负值与超限、413、同名实际名、断开/超时/写失败删行均成立（`open_api_http.kt:258-263`、`standalone_agent_host.kt:2079-2086,2138-2148`），关闭监听时在途 serve 连接被关闭的 socket 打断并删行不发布的主链路闭合（`open_api_http.kt:86-91`）；排队未 serve 连接登记边角仅 minor（f0008），不推翻本条主结论。
- AC-0003：TICK-VOID，re_verified。持续慢传、总时限（有进度路径）、单槽 409、health 可达与媒体保持既有读超时均已核实（`open_api_http.kt:248-251` 仅文件路由放宽），但纯停顿空闲超时被 30 秒 socket 超时抢先、实际 30 秒才结束而非声明 15 秒（f0007），本条空闲时限语义未真实满足。
- AC-0004：TICK-VALID，trust_prior。本条已打勾（`task.md:31`），文本以 content query + content read 回读为可见性据并注明文件管理器列表未直接定位测试项，与 `device_verify.json:10` 证据口径一致；静态审查无法复跑真机，依赖实施侧真机证据（`device_verify.json:4-13`）。

coverage = 3 / 4

verdict: FAIL

## Round 3 (2026-12-11T01:09:33+08:00)

reviewed_scope: 2b70ad6039daf162

### 前轮 finding 复核

- t0156_code_f0007：已消除。文件路由 socket 单次读超时已由 30 秒改为与宿主空闲时限同值的 15 秒（`open_api_http.kt:444` 的 `STREAMING_UPLOAD_SOCKET_TIMEOUT_MS = 15_000` 对 `standalone_agent_host.kt:2021` 的 `FILE_IDLE_TIMEOUT_MS = 15_000`），且仅文件路由在读体前设置（`open_api_http.kt:251-253`）；生产构造走默认 `clientTimeoutMs`（`open_api_http.kt:37,450,519-522`，默认 5 秒），`maxOf` 实际取 15 秒。纯停顿终止时点：最后一次成功读返回后下一次底层读至多阻塞约 15 秒，抛 `SocketTimeoutException` 后在捕获分支归类（`standalone_agent_host.kt:2044-2049`），宿主映射 `FILE_IDLE_TIMEOUT`/`FILE_TOTAL_TIMEOUT` 并删行（`:2138-2143`），控制器映射 408（`open_api_controller.kt:1179-1180`），不再是 30 秒后 500。归类时序：抛错时刻约等于最后读时刻加 15 秒（即空闲到期时刻），未越过开始时刻加总时限（600 秒，`:2022`）时归 IDLE、已越过时归 TOTAL（`:2047-2048`），与两者到期先后一致；总时限跨停顿的终止时刻至多落在截止点后不到一个完整 socket 读周期（15 秒量级，另加处理时间），界由原近 30 秒收窄至 15 秒，且读返回路径在写盘前先查空闲/总时限（`:2051-2053` 先于 `:2058`），跨界块不写入。慢速持续进度不受影响：每次读返回时更新 `lastReadNs`（`:2055`）、每一次底层读重新获得 15 秒 socket 超时，间隔小于 15 秒的滴灌在总时限内可继续传输，总时限仍由读返回后的检查执法（`:2053`）。
- t0156_code_f0008：已消除。在途 socket 已于 accept 时登记：`activeSockets.add(client)` 在提交工作池之前执行（`open_api_http.kt:143,146`），排队未 serve 连接与 worker 开始执行但尚未进入 `serve()` 的连接均在登记集合内；过载拒绝与通用提交失败路径随即移除并关闭（`:147-153`，拒绝路径的关闭在 `:203-205`），`serve()` 的 `finally` 统一移除并关闭（`:306-307`）。`stop()` 的快照关闭覆盖上述全部已登记连接（`:86-91`）：排队任务即使随后被 `shutdownNow()` 丢弃，其 socket 已被确定性关闭释放，客户端不再悬挂；已进入拷贝的连接被关 socket 打断阻塞读，宿主泛异常分支删未发布行（`standalone_agent_host.kt:2146-2148`），不发布残缺文件。
- Round 2 已消除项未回退（逐项以暂存 diff 与现行代码核实）：声明门禁保留长解析与分流（`open_api_http.kt:243-245,261-266`，无效/负值 400、超路由上限 413、`Transfer-Encoding` 400、`POST /v1/files` 独立 256 MiB 上限 `:257,442`，缺失声明经宿主 `declaredBytes <= 0` 回 400，见 `standalone_agent_host.kt:2079` 与 `open_api_controller.kt:1174-1176`）；文件名校验保留路径分隔符与 `< 0x20 || 0x7F..0x9F` 控制字符拒绝（`standalone_agent_host.kt:2081-2085`）；流式直写保留声明截断流透传与固定 8 KiB 分块直写（`open_api_http.kt:267-278,464-482`；`standalone_agent_host.kt:2037,2058,2104-2105`）；孤儿清理保留空体/声明不符/发布确认失败的删行与各类异常的统一删行（`standalone_agent_host.kt:2107-2118,2138-2148`）；单槽保留 CAS 获取与 `finally` 释放（`:2087-2089,2149-2151`），并发映射 409（`open_api_controller.kt:1178`）；媒体回归面保留——socket 超时放宽仅文件路由执行（`open_api_http.kt:251-254`），媒体保持 `serve()` 起始的既有 `clientTimeoutMs`（`:224`）与 50 MiB 上限（`:258,441`），JSON 非流式分支不变（`:281-297`）；AC-0004 打勾与可见性口径文本仍在（`docs/tasks/t0156_lan_file_upload/task.md:31`）。

### Findings

无。本轮新发现 0 条。

### 结论

- 前轮 finding 复核：t0156_code_f0007 已消除（15 秒空闲时序对齐、纯停顿约 15 秒以 408 终止、IDLE/TOTAL 按到期先后归类、总时限 overshoot 界收窄至一个 socket 读周期内、持续慢传不受影响）；t0156_code_f0008 已消除（accept 时登记覆盖排队与未 serve 连接，`stop()` 快照可确定性关闭）；f0001–f0006 的 Round 2 修复均未回退，详见上节。
- 本轮新发现：0 条（critical 0、important 0、minor 0）。
- 未进表的提示：
    - 文件过大（按标准仅提示、不进 finding 表，均超阈值且本 task 有增量）：`standalone_agent_host.kt` 3196 行、`open_api_controller.kt` 1599 行、`standalone_open_api_runtime.kt` 774 行、`open_api_http.kt` 537 行、`api_full_surface_test.kt` 1547 行、`open_api_server_test.kt` 1480 行，后续继续堆大前建议按媒体/文件上传职责拆分。
    - 边界注记（沿 Round 2 口径，非新发现）：`Content-Length` 字面量超出 Long 范围时 `toLongOrNull()` 为 null 按无效归 400 而非 413（`open_api_http.kt:243-244,263-264`），不读体、无资源面。
    - 圈复杂度沿 Round 1 提示：新增 `uploadFile` 短路分支密集（约 20），本轮无可观测缺陷锚定，不另成条目；后续可拆校验与发布两步。
    - 验证方式：静态审查暂存 diff 与现行代码，未运行 gradle/pytest（派审约束要求静态审查），本报告不声称门禁已跑。
- 总体判断：f0007、f0008 均已消除，无未解决 critical / important，四条 AC 打勾成立，PASS。
- 系统性 follow-up：无。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。无鉴权流式上传任意类型、声明门禁后固定缓冲直写、完整发布后回读实际名与回执字段齐全（`open_api_http.kt:267-278`；`standalone_agent_host.kt:2094-2137`；`open_api_controller.kt:1159-1172`），未知 MIME 落 octet-stream（`standalone_agent_host.kt:2063-2065`），按来源限流与不含文件内容的审计在传输层（`open_api_http.kt:239,325-331,310-317`）；真机 PDF/ZIP/无扩展名/60 MiB 回读 SHA 证据同口径（`device_verify.json:4-8`）。
- AC-0002：TICK-VALID，re_verified。无效声明/负值 400 与超限 413、无效文件名（含路径与控制字符）、同名实际名回执均成立（`open_api_http.kt:261-266`；`standalone_agent_host.kt:2079-2085,2112-2137`；`open_api_controller.kt:1174-1181`），断开、超时、写入失败与关闭监听均删未发布行不发布残缺文件、释放单槽（`standalone_agent_host.kt:2037-2060,2107-2118,2138-2151`；`open_api_http.kt:86-91,143-153,306-307`）。
- AC-0003：TICK-VALID，re_verified。超过媒体 50 MiB 的 60 MiB 文件以固定 8 KiB 缓冲流式直写（峰值内存不随体积增长，`standalone_agent_host.kt:2037,2058`；真机大文件证据 `device_verify.json:8`），间隔小于 15 秒的持续慢传由每次读返回更新空闲起点在总时限内完成（`standalone_agent_host.kt:2051-2055`），纯停顿由 15 秒 socket 读超时在约 15 秒打断并按到期先后归 IDLE/TOTAL 后以 408 结束（总时限 overshoot 不超过一个读周期，`open_api_http.kt:251-253,444`；`standalone_agent_host.kt:2044-2049,2142-2143`；`open_api_controller.kt:1179-1180`），单槽耗尽回 409 且 health 可达（`standalone_agent_host.kt:2087-2089`；`open_api_controller.kt:1178`；`device_verify.json:12`），媒体保持既有读超时与上限、JSON 分支不变（`open_api_http.kt:224,251-260,281-297`）。
- AC-0004：TICK-VALID，trust_prior。本条已打勾（`task.md:31`），文本以 MediaStore Downloads content query + content read 回读为可见性与完整性据并注明 Flyme 文件管理器列表未直接定位测试项，与 `device_verify.json:10` 口径一致；PDF/ZIP/无扩展名/大文件回读 SHA 一致、中断无部分条目均有真机证据（`device_verify.json:4-11`），静态审查无法复跑真机，依赖实施侧真机证据。

coverage = 3 / 4

verdict: PASS

## Round 4 (2026-12-11T01:14:32+08:00)

reviewed_scope: 0cd48f3182837c54

本轮为停服登记修正与测试补强后的终核：Round 3 code 轴 PASS 后增量仅测试面补强（停服断言强化、宿主短读/发布更新失败用例、未用导入清理）与 socket 登记时点修正（accept 时登记）。复核重点为 f0008 残留闭合性与 Round 1–3 已消除项未回退。

### 前轮 finding 复核

- t0156_code_f0001 / t0156_code_f0007：已消除，未回退。纯停顿由 socket 读超时在约 15 秒打断并归类：文件路由单次读超时现为 15 秒（`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:251-253,444`，与宿主空闲时限 `FILE_IDLE_TIMEOUT_MS = 15_000` 同值，`standalone_agent_host.kt:2021`），`SocketTimeoutException` 按总已流逝时间归 `TOTAL_TIMEOUT`/`IDLE_TIMEOUT`（`:2044-2049`），宿主映射 `FILE_IDLE_TIMEOUT`/`FILE_TOTAL_TIMEOUT` 并删行（`:2142-2143`），控制器映射 408（`open_api_controller.kt:1179-1180`）；总时限 overshoot 仍界于一个读周期，持续慢传由每次读返回更新 `lastReadNs`（`:2051-2055`）不受影响。
- t0156_code_f0002：主链路已消除，未回退。已进入 `serve()` 的在途连接在登记集合内（`open_api_http.kt:46,306`），`stop()` 快照逐个关闭（`:90`），阻塞读被打断后宿主泛异常分支删未发布行并释放单槽（`standalone_agent_host.kt:2146-2150`），停服后不再完成发布。
- t0156_code_f0003：已消除，未回退。`docs/tasks/t0156_lan_file_upload/task.md:31` AC-0004 已打勾且文本载明以 MediaStore Downloads content query + content read 回读为可见性与完整性据、注明 Flyme 文件管理器未直接定位，与 `evidence/device_verify.json:10` 口径一致；四条 AC 在 `task.md:28-31` 均为 `- [x]`。
- t0156_code_f0004：已消除，未回退。声明长度长解析（`open_api_http.kt:243-245`）：无效/负值 400（`:263-264`）、超路由上限 413（`:265-266`）、文件路由独立 256 MiB 上限（`:257,442`）、缺失声明经宿主 `declaredBytes <= 0` 回 400（`standalone_agent_host.kt:2079`）；等值放行，Long 范围内超限先于读体拒绝。
- t0156_code_f0005：已消除，未回退。文件名拒绝含路径分隔符、`"."`/`".."` 与 `< 0x20 || 0x7F..0x9F` 控制字符（`standalone_agent_host.kt:2082-2085`）。
- t0156_code_f0006：已消除，未回退。15 秒超时放宽仅文件路由执行（`open_api_http.kt:251-253`），媒体保持 `serve()` 起始既有 `clientTimeoutMs`（`:224`，默认 5 秒）与 50 MiB 上限（`:258,441`），JSON 非流式分支不变（`:281-297`）。
- t0156_code_f0008：修不彻底（主窗口已消除，残留窄窗续见 t0156_code_f0009）。已闭合子窗：登记在 `pool.execute` 提交之前（`open_api_http.kt:143,146`），排队未 serve 连接在排队期间已在集合内、停服快照可覆盖（`:90`），较 Round 2「`serve()` 入口才登记」的整个排队等待窗已收窄；`stop()` 完全执行后才登记的连接，`execute` 因池已关闭抛 `RejectedExecutionException`，走移除并经 `rejectOverloaded` 的 `finally` 确定性关闭（`:147-150,203-205`），通用提交失败同理移除关闭（`:151-153`）；`serve()` 的 `finally` 统一移除并关闭（`:306-307`），正常与在途路径无登记泄漏。未闭合子窗：快照（`:90`）到 `shutdownNow()`（`:91`）之间 `add`+`execute` 成功提交的连接不在快照内，见 f0009。

### Findings

#### t0156_code_f0009 - stop 快照与 shutdownNow 之间成功提交的连接漏关窄窗（f0008 残留收窄）

- 严重度：minor
- 锚点：AC-0002「关闭监听时，释放传输资源」之边角条款；主链路（在途 serve 连接、排队待取连接、停服后迟到提交连接）均已闭合，不推翻本条主结论
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:86-91`（快照关闭在前、`shutdownNow()` 在后）；`:143-146`（`add`/`execute` 不在 `stop()` 的 `lock` 内）；`:306-307`（任务被 `shutdownNow()` 丢弃时 `serve()` 的 `finally` 不执行）
- 问题：`stop()` 的快照在 `:90` 一次性取定，`shutdownNow()` 在 `:91` 才执行，两者之间（快照复制完成至池关闭，含关闭快照内 socket 的时长）acceptLoop 若恰从 `accept()` 返回并完成 `add(client)` + `pool.execute { serve(client) }`，该连接不在快照内且池仍在运行、提交成功。其后 `shutdownNow()` 二选一：排队任务被丢弃则 `serve()` 的 `finally` 永不执行，socket 不被确定性关闭、登记项滞留集合（本服务端实例停服后即弃、每次启动新建实例，故无跨启停累积，释放依赖不可达回收）；worker 已抢先开始 `serve()` 则 socket 未被关闭，阻塞读不被打断，关停发起后该连接仍可完成一次请求处理与发布。窗口须 accept 返回恰落该间隙，触发概率极低，危害面限于关停瞬间新接受的单条连接；Round 2 对更宽的整个排队等待窗定 minor，本残留窗口严格更窄，沿定 minor，且不阻断 PASS。
- 建议：`shutdownNow()` 后再取一次登记快照逐个关闭（二次快照后 `execute` 必走拒绝关闭路径 `:147-150`），并在关闭时清除登记；或使 accept 的登记+提交与 `stop()` 的快照+关池同临界区。任一即可闭合，无需改动正常请求路径。
- 置信度：高（时序结构由行号直接可见）；触发概率低

### 结论

- 前轮 finding 复核：f0001/f0007、f0003、f0004、f0005、f0006 已消除且未回退（逐项以暂存 diff 与现行代码核实）；f0002 主链路已消除；f0008 主窗口已消除、快照至关池间隙残留窄窗续见 t0156_code_f0009（minor）。
- 本轮增量核对：测试面补强未触生产语义——停服断言已强化为先以门闩确认上传进入拷贝、再 `stop()` 并断言客户端读终止与监听拒绝新连（`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:1030-1067`）；宿主短读声明不符与发布更新失败用例均断言错误码且残留行已清理（`src/app/src/test/java/com/aiou/agent/agent/file_upload_media_store_test.kt:240,250`）；新增测试引用均为全限定名或已用导入，生产文件无新增 import，未见未用导入残留。生产语义增量仅登记/移除配对（`open_api_http.kt:143,149,152,306`），正常请求路径（声明门禁、流式直写、发布、审计）与 Round 3 一致。
- 本轮新发现：1 条（critical 0、important 0、minor 1：f0009）。七视角扫毕除上述外无新 blocking：安全面文件名/声明/MIME 落盘前校验不变，契约面错误码映射齐全，性能面仍为固定缓冲流式，登记集合为同步集合、单连接一请求下无无界增长路径。
- 未进表的提示：
    - 文件过大（按标准仅提示、不进 finding 表，均超阈值且本 task 有增量）：`standalone_agent_host.kt` 3196 行、`open_api_controller.kt` 1599 行、`standalone_open_api_runtime.kt` 774 行、`open_api_http.kt` 537 行、`api_full_surface_test.kt` 1547 行、`open_api_server_test.kt` 1485 行，后续继续堆大前建议按职责拆分。
    - 边界注记（沿前轮口径，非新发现）：`Content-Length` 字面量超出 Long 范围时按无效归 400 而非 413（`open_api_http.kt:243-244,263-264`），不读体、无资源面。
    - 圈复杂度沿前轮提示：`uploadFile` 短路分支密集，本轮无可观测缺陷锚定，不另成条目。
    - 验证方式：静态审查暂存 diff 与现行代码，未运行 gradle/pytest（派审约束要求静态审查），本报告不声称门禁已跑。
- 总体判断：无未解决 critical / important，仅 f0009 一条 minor 残留窄窗，四条 AC 打勾成立，PASS。
- 系统性 follow-up：无。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。无鉴权流式上传任意类型、声明门禁后固定缓冲直写、完整发布后回读实际名与回执（`open_api_http.kt:267-278`；`standalone_agent_host.kt:2094-2137`；`open_api_controller.kt:1159-1172`），未知 MIME 落 octet-stream（`:2063-2065`），按来源限流与不含文件内容的审计在传输层（`open_api_http.kt:239,310-317`）；真机 PDF/ZIP/无扩展名/60 MiB 回读 SHA 证据同口径（`device_verify.json:4-8`）。
- AC-0002：TICK-VALID，re_verified。无效声明/负值 400 与超限 413、无效文件名（含路径与控制字符）、同名实际名回执均成立（`open_api_http.kt:261-266`；`standalone_agent_host.kt:2079-2085,2112-2137`；`open_api_controller.kt:1174-1181`），断开、超时、写入失败与关闭监听均删未发布行不发布残缺文件、释放单槽（`standalone_agent_host.kt:2037-2060,2107-2118,2138-2151`；`open_api_http.kt:86-91,143-153,306-307`），排队连接登记残留窄窗仅 minor（f0009），不推翻本条主结论。
- AC-0003：TICK-VALID，re_verified。超过媒体 50 MiB 的 60 MiB 文件以固定 8 KiB 缓冲流式直写（`standalone_agent_host.kt:2037,2058`；真机大文件证据 `device_verify.json:8`），间隔小于 15 秒的持续慢传由每次读返回更新空闲起点在总时限内完成（`:2051-2055`），纯停顿由 15 秒 socket 读超时在约 15 秒打断并归 IDLE/TOTAL 后以 408 结束（`open_api_http.kt:251-253,444`；`standalone_agent_host.kt:2044-2049,2142-2143`；`open_api_controller.kt:1179-1180`），单槽耗尽回 409 且 health 可达（`device_verify.json:12`），媒体保持既有读超时与上限、JSON 分支不变（`open_api_http.kt:224,251-260,281-297`）。
- AC-0004：TICK-VALID，trust_prior。本条已打勾（`task.md:31`），文本以 MediaStore Downloads content query + content read 回读为可见性与完整性据并注明 Flyme 文件管理器列表未直接定位测试项，与 `device_verify.json:10` 口径一致；PDF/ZIP/无扩展名/大文件回读 SHA 一致、中断无部分条目均有真机证据（`device_verify.json:4-11`），静态审查无法复跑真机，依赖实施侧真机证据。

coverage = 3 / 4

verdict: PASS

## Round 5 (2026-12-11T01:18:59+08:00)

reviewed_scope: 6b892a546ab375ee

本轮为终核，只复核 t0156_code_f0009 的修复闭合性，并回归确认 Round 1–4 已消除项未回退。增量仅 `open_api_http.kt` 的 `stop()` 二次快照逻辑（暂存 diff；其余文件与 Round 4 一致）。

### 前轮 finding 复核

- t0156_code_f0009：已消除。`stop()` 顺序现为关监听 socket → 首次快照关闭 → `shutdownNow()` 关池 → 二次快照关闭残余登记并 `clear()`（`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:86-103`）。间隙窗口按到达时点分三种情形均闭合：(1) 首次快照前已登记者（排队未 serve 与在途 serve 连接）由首次快照关闭，阻塞读被打断、宿主泛异常分支删未发布行；(2) 首次快照至关池间隙内 `add` 且 `pool.execute` 成功提交者（登记在提交之前，`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:151,154`），关池后必在二次快照内，不论其后被 `shutdownNow()` 丢弃（`serve()` 的 `finally` 不执行）还是 worker 抢先进入 `serve()`，socket 对象均已由二次快照关闭，读路径必然失败、不发布完整文件；(3) 二次快照复制之后才登记者，池已在先行一步的 `shutdownNow()`（`:91`）关闭，`pool.execute` 必抛 `RejectedExecutionException`，走移除登记并经 `rejectOverloaded` 的 `finally` 确定性关闭（`:155-158,211-213`），不存在「提交成功且无人关闭」的路径。`clear()`（`:102`）只清登记、不改变 socket 对象已关闭的状态，`serve()` 的 `finally` 移除在清集后为 no-op、关闭仍幂等执行（`:314-315`）；停服后旧 accept 线程若在 `add` 前被调度跨越整个 `stop()` 乃至重启，恢复后对已关池旧池的提交同样走拒绝关闭路径（`:151-161`），不进入新一代服务。同步方式正确：集合为 `Collections.synchronizedSet`（`:46`），`add`/`remove` 走集合自带同步，快照复制与 `clear()` 均在 `synchronized(activeSockets)` 内执行（`:100,102`），与自带同步同监视器、相对并发增删原子，无迭代中修改风险；关闭在复制后于监视器外逐个执行（`:101`），`Socket.close()` 幂等无重复关闭危害，且不形成「持 `lock` 取集合监视器」的反向锁序（accept/serve 路径只取集合监视器、不取 `lock`）。
- Round 1–4 已消除项未回退（逐项以当前代码与暂存 diff 核实）：15 秒空闲归类在位——文件路由单次读超时 15_000 与宿主 `FILE_IDLE_TIMEOUT_MS` 同值（`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:261,452`；`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:2021`），`SocketTimeoutException` 按总已流逝归 TOTAL/IDLE 并删行（`:2044-2049,2142-2143`），控制器映射 408（`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:1179-1180`）；声明门禁在位——Long 解析后无效/负值 400、超路由上限 413、`Transfer-Encoding` 400 均在读体前拒绝（`open_api_http.kt:251-253,270-274`），文件路由独立 256 MiB 上限、媒体 50 MiB 上限分列（`:265,449-450`）；流式直写在位——声明截断流透传（`:283-284`）与固定 8 KiB 分块直写（`standalone_agent_host.kt:2037,2058`）；Downloads 流式落盘在位——`IS_PENDING=1` 插入公共 `Download/`、写毕校验后置 0 发布（`standalone_agent_host.kt:2097-2100,2107-2118`）；单槽在位——CAS 获取、`finally` 释放、BUSY 映射 409（`:2087,2150`；`open_api_controller.kt:1178`）；集合与权限分离在位——媒体走 Images/Video 集合并保持既有读超时与 50 MiB 上限（`standalone_agent_host.kt:1764-1768`；`open_api_http.kt:232,259-268`），文件走 Downloads 集合（`standalone_agent_host.kt:2100`），暂存 diff 未触 AndroidManifest、未新增存储权限，真机证据载明无存储授权（`docs/tasks/t0156_lan_file_upload/evidence/device_verify.json:2`）；AC-0004 口径在位——`task.md:31` 已打勾且文本以 content query + content read 为据并注明 Flyme 未直接定位，与 `device_verify.json:10` 一致，四条 AC 在 `task.md:28-31` 均为 `- [x]`。

### Findings

无。本轮新发现 0 条（t0156_code_f0010 起未使用）。

### 结论

- 前轮 finding 复核：t0156_code_f0009 已消除——`shutdownNow()` 先于二次快照的顺序使间隙内成功提交的连接必被二次快照关闭、快照后登记者必走拒绝关闭，三种到达时点均有确定性关闭路径，`synchronizedSet` 同步（快照与 `clear()` 同监视器内原子、关闭在监视器外幂等执行）无新增竞态；f0001–f0008 修复未回退，15 秒空闲归类、声明门禁、流式直写、Downloads 流式落盘、单槽、集合与权限分离、AC-0004 口径逐项在位。
- 本轮新发现：0 条（critical 0、important 0、minor 0）。七视角扫毕除上述外无新问题：正确性面关停时序闭合，错误处理面 `runCatching { socket.close() }` 对幂等关闭失败的吞没属可接受语境（`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:101`），并发面 `clear()` 不越代、不影响已关闭 socket 对象与各代次拒绝路径。
- 未进表的提示：
    - 文件过大（按标准仅提示、不进 finding 表，均超阈值且本 task 有增量）：`standalone_agent_host.kt` 3196 行、`open_api_controller.kt` 1599 行、`standalone_open_api_runtime.kt` 774 行、`open_api_http.kt` 545 行、`api_full_surface_test.kt` 1547 行、`open_api_server_test.kt` 1485 行，本轮增量为 `open_api_http.kt` 内 `stop()` 二次快照数行，后续建议按职责拆分。
    - 边界注记（沿前轮口径，非新发现）：`Content-Length` 超 Long 范围按无效归 400 而非 413，不读体、无资源面；停服后迟到连接走拒绝路径时 `rejectedConnections` 计数仍递增，仅观测噪声。
    - 验证方式：静态审查暂存 diff 与现行代码，未运行 gradle/pytest（派审约束要求静态审查），本报告不声称门禁已跑。
- 总体判断：f0009 已消除，无未解决 critical / important / minor，四条 AC 打勾成立，PASS。
- 系统性 follow-up：无。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。无鉴权流式上传任意类型、声明门禁后固定缓冲直写、完整发布后回读实际名与回执（`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:275-288`；`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:2094-2137`；`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:1159-1172`），未知 MIME 落 octet-stream（`standalone_agent_host.kt:2063-2066`），按来源限流与不含文件内容的审计在传输层（`open_api_http.kt:247,318-325`）；真机 PDF/ZIP/无扩展名/60 MiB 回读 SHA 证据同口径（`docs/tasks/t0156_lan_file_upload/evidence/device_verify.json:4-8`）。
- AC-0002：TICK-VALID，re_verified。无效声明/负值 400 与超限 413、无效文件名（含路径与控制字符）、同名实际名回执均成立（`open_api_http.kt:270-274`；`standalone_agent_host.kt:2079-2085,2112-2137`；`open_api_controller.kt:1173-1181`），断开、超时、写入失败与关闭监听均删未发布行不发布残缺文件、释放单槽（`standalone_agent_host.kt:2107-2118,2138-2150`；`open_api_http.kt:86-103,151-161,314-315`），关闭监听间隙窗口已由二次快照闭合（f0009 已消除）。
- AC-0003：TICK-VALID，re_verified。超过媒体 50 MiB 的 60 MiB 文件以固定 8 KiB 缓冲流式直写（`standalone_agent_host.kt:2037,2058`；真机大文件证据 `device_verify.json:8`），间隔小于 15 秒的持续慢传由每次读返回更新空闲起点在总时限内完成（`:2051-2055`），纯停顿由 15 秒 socket 读超时在约 15 秒打断并归 IDLE/TOTAL 后以 408 结束（`open_api_http.kt:259-262,452`；`standalone_agent_host.kt:2044-2049,2142-2143`；`open_api_controller.kt:1179-1180`），单槽耗尽回 409 且 health 可达（`device_verify.json:12`），媒体保持既有读超时与上限、JSON 分支不变（`open_api_http.kt:232,259-268,289-305`）。
- AC-0004：TICK-VALID，trust_prior。本条已打勾（`task.md:31`），文本以 MediaStore Downloads content query + content read 回读为可见性与完整性据并注明 Flyme 文件管理器列表未直接定位测试项，与 `device_verify.json:10` 口径一致；PDF/ZIP/无扩展名/大文件回读 SHA 一致、中断无部分条目均有真机证据（`device_verify.json:4-11`），静态审查无法复跑真机，依赖实施侧真机证据。

coverage = 3 / 4

verdict: PASS
