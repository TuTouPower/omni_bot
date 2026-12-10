# Task review t0145（reviewer_focus: 代码）

- task：`t0145_lan_discovery_noauth_risk_api`
- spec：`docs/tasks/t0145_lan_discovery_noauth_risk_api/task.md`
- diff_anchor：`464c3e63692008c32086777e5e9c2c21f22e73e1`
- target：`git diff 464c3e63692008c32086777e5e9c2c21f22e73e1`
- round：1
- reviewed_at：2026-12-10T07:09:47+08:00

reviewed_scope: 94b88f44c4dd6589

## Findings

### t0145_code_f0001 - 免口令链路仍被 `hidToken` 非空门禁封锁（自动回连与任务启动自动连接两条分支）

- 严重度：important
- 锚点：范围「彻底移除 `ReadinessDiagnostics` 与**连接链路**中的 `hidTokenConfigured` 拦截项」；失败场景：空口令（免口令）用户重启 App 或板断连后不再自动回连，且下发任务时不再自动连外设，免口令只在手动 connect 时成立。
- 位置：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1514`、`:1516`、`:1559`、`:1821`；`src/app/src/main/java/com/aiou/agent/service/seamless_recovery.kt:59`
- 问题：本 task 只删掉了 `ReadinessInput.hidTokenConfigured` 与 `startBleSession` 的空口令早退（`standalone_agent_host.kt:531-533` 已改为放行空口令），但连接链路上的三处 Token 门禁仍是原样：
    - `resumePeripheralOnDemand`：`if (token.isBlank()) return`（1514）与 `shouldAutoReconnectPeripheral(appContext, token, hasBonded)`（1516）；
    - `runBackgroundReconnectAttempt`：同样依赖 `shouldAutoReconnectPeripheral`（1559）；
    - `startGoalForApi`：`if (activeClient()?.connected != true && config.hidToken.isNotBlank()) connectIfNeeded(...)`（1821）；
    - `AutoRecoveryPreferences.shouldAutoReconnectPeripheral`：`if (hidToken.isBlank()) return false`（`seamless_recovery.kt:59`）。
        `connectPeripheral` 本身已支持空口令（`standalone_agent_host.kt:524-563`），说明这些门禁是遗漏而非有意保留；免口令用户在板断连/进程重启后无法自愈，`/v1/actions/*` 直接落到「外设未连接」。
- 建议：把「口令非空」从启发式降级为可选参数（`token` 允许空串），自动回连与任务启动前自动连接只按 `hasBondedPeripheral` + 开关/待命偏好判定；`shouldAutoReconnectPeripheral` 删除 `hidToken.isBlank()` 早退。

### t0145_code_f0002 - 扫码/选板后建连不使用目标 MAC，配对广播接收器也不校验设备

- 严重度：important
- 锚点：范围「扫码解析板面蓝牙 MAC … 配对成功后自动建连控制通道」；失败场景：手机已绑两块 `AI Fei` 板（列表选板和多板命名编组正是本 task 的目标场景），用户扫码/选中 A 板，控制通道却连到 `resolveLastDevice()` 记住的 B 板，后续点击输入打到错的板。
- 位置：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1035-1041`、`:196-207`；选择逻辑 `src/app/src/main/java/com/aiou/agent/bridge/ble_bridge_session.kt:53`
- 问题：`connectBoard(address)` 只在状态文案里使用 `address`，实际调用 `StandaloneAgentHost.connectPeripheral(this, token)` 不带目标设备；`connectPeripheral → openSingleGattSession → BleBridgeSession.connect()` 的选择是 `discovery.resolveLastDevice() ?: discovery.bondedCandidates().firstOrNull()`（`ble_bridge_session.kt:53`），与扫码/选板得到的 MAC 无关。`BleDeviceDiscovery.remember()` 只在 `connect(device)` 成功后写入（`ble_bridge_session.kt:64`），因此「用户选 A、连上 B」会持续把 B 记成首选。另 `bondStateReceiver` 对任意 `ACTION_BOND_STATE_CHANGED` 且 `BOND_BONDED` 的设备都触发 `connectBoard`，不校验 `AI Fei` 前缀也不比对本次请求的 MAC。
- 建议：最小修复在 `startBoardBonding` 成功后、建连前调用 `BleDeviceDiscovery(context).remember(address)`（现有选择逻辑即会命中目标板）；更彻底的方式是给 `connectPeripheral` 增加显式 target（`BluetoothDevice`/地址）并透传到 `BleBridgeSession.connect(device)`。广播接收器至少校验 `BoardCandidates.isCandidate(device.name)` 与本次请求的 MAC。

### t0145_code_f0003 - mDNS 停止/刷新无互斥，关闭电脑控制后可能重新注册并残留广播

- 严重度：important
- 锚点：AC-0002「关闭监听后注销广播」的语义会被打破；失败场景：关闭开关的瞬间 `peripheralState` 恰好有新发射（外设心跳/状态推送），广播在 `stop()` 之后被重新注册，手机继续在局域网广播 `device_id`/`device_name`。
- 位置：`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:225`、`:260-263`、`:310-335`；`src/app/src/main/java/com/aiou/agent/api/lan_discovery.kt:82-99`
- 问题：`publisher`、`discoveryJob`、`discoveryScope` 都是普通字段（无 `@Volatile`/锁），`refreshDiscovery` 由 `Dispatchers.Default` 上的 `peripheralState.collect` 调用，写入方是主线程的 `@Synchronized sync()/stop()`：
    - 竞态 1：`stopDiscovery` 里 `discoveryJob?.cancel()` 不等待协程结束，`publisher.stop()` 后置 `publisher = null`；此时已读到非空 `publisher` 的刷新协程继续执行 `current.sync(identity)`，而 `LanDiscoveryPublisher.sync` 在 `published == null` 时会重新 `registry.register(...)` → 关闭后再注册。
    - 竞态 2：JMM 上非 volatile 字段的可见性无保证，后台线程可能长期读到旧 `publisher`；重新开启时 `startDiscovery` 会新建 `LanDiscoveryPublisher`（各自持有独立 `NsdManagerRegistry` 与 listener），旧实例的注册无法被新实例的 `unregisterNow` 清掉 → 重复广播。
- 建议：`publisher`/`discoveryJob` 改 `@Volatile` 或纳入同一把锁；`refreshDiscovery` 与 `stopDiscovery` 共用锁（或 `stopDiscovery` 先置一个 `stopped` 标志再 stop，`refreshDiscovery` 在锁内检查该标志）；用 `runBlocking { job.cancelAndJoin() }`（或 `Scope.cancel()` + join）确保停止时序。

### t0145_code_f0004 - `NsdManager` 注册结果与失败被全部吞掉：无日志、无重试、无诊断

- 严重度：important
- 锚点：行为缺陷（错误处理/可观测）：注册失败时电脑控制仍显示「监听中 · mDNS 广播」，但局域网发现彻底不可用，且无任何日志或 UI 反馈，直到下一次身份变化才重试。
- 位置：`src/app/src/main/java/com/aiou/agent/api/lan_discovery.kt:135-157`
- 问题：`RegistrationListener` 四个回调全部 `= Unit`（`onServiceRegistered` / `onRegistrationFailed` / `onServiceUnregistered` / `onUnregistrationFailed`），`registerService` 与 `unregisterService` 均用 `runCatching { ... }` 丢弃结果与异常。任何失败（服务名非法、NSD 服务未就绪、`unregisterService` 在注册完成前抛 `IllegalArgumentException`）都静默消失：`listener` 已在 141 行先赋值，失败后既没有状态回写也没有重试。
- 建议：至少记录 `onRegistrationFailed/onUnregistrationFailed` 的 `errorCode`（`Log.w`）并置失败状态供 `OpenApiServiceHost`/设置页展示；`onRegistrationFailed` 后允许一次延迟重注册；捕获注册异常时写日志再清理 listener。

### t0145_code_f0005 - `deviceConfig()` 在锁外用旧快照计算再整份写回 `config`，并发保存被静默回滚

- 严重度：important
- 锚点：范围「旧快照升级惰性补齐、不覆盖其他字段」的并发语义；失败场景：首次身份补齐窗口内，另一线程刚保存的 `apiEnabled=true`（或 `risk_guard_enabled`/`apiPort`）被 `deviceConfig()` 用旧快照整份覆盖回旧值。
- 位置：`src/app/src/main/java/com/aiou/agent/agent/local_agent_store.kt:22-27`
- 问题：`val state = loadSnapshot()` 在锁内读后释放锁，`DeviceIdentity.ensure(state.config, ...)` 在锁外计算，随后 `update { it.copy(config = ensured) }` 用**旧快照派生的整个 `AgentConfig`** 覆盖当前 `config`（`update` 内部虽串行，但 transform 忽略传入的最新 state.config）。`deviceConfig()` 被 `StandaloneOpenApiRuntime.currentConfig()/deviceJson()` 在每次 HTTP 请求上调用，与前台的设置保存天然并发（首次补齐 device_id 的那次写盘正是窗口）。
- 建议：把补齐放进 transform：`val ensured = update { s -> val c = DeviceIdentity.ensure(s.config, deviceModel()); if (c == s.config) s else s.copy(config = c) }.config`（或返回补齐后的 config），不要在锁外先算再整份写回。

### t0145_code_f0006 - 实例名/TXT 按字符而非 UTF-8 字节截断，超 63 字节的合法设备名会让注册失败

- 严重度：minor
- 锚点：AC-0002「实例名等于 `device_name`」在长中文名下不可达；失败场景：`PATCH /v1/device {"device_name":"<30 个汉字>"}`（API 允许 ≤32 字符，合法输入）→ 实例名 90 字节 > DNS-SD 单标签 63 字节上限 → `registerService` 失败（并被 f0004 静默吞掉）。
- 位置：`src/app/src/main/java/com/aiou/agent/api/lan_discovery.kt:41-56`；`src/app/src/main/java/com/aiou/agent/agent/device_identity.kt:50-56`
- 问题：`instanceName`/`clamp` 用 `String.take(200)` 按字符计，中文 1 字符最多 3 字节；`MAX_TXT_VALUE_BYTES` 名字即误导（不是字节）。同一处 `mutationError` 只对 `device_name` 做 `isISOControl` 校验，`device_group` 未校验就把任意控制字符写进 TXT（`lan_discovery.kt:49`）。
- 建议：按 UTF-8 字节截断实例名（≤63）与 TXT 值（≤255），截断处按码点回退避免半个字符；`mutationError` 对 group 同样拒绝 `isISOControl`。

### t0145_code_f0007 - 急停豁免只按路径匹配，忽略方法与 task id：零鉴权面留下不限流入口

- 严重度：minor
- 锚点：行为缺陷（限流绕过面）：`GET /v1/tasks/x/stop`（405）、`POST /v1/tasks/<不存在>/stop`（404）同样免限流，可无限次打满连接池。
- 位置：`src/app/src/main/java/com/aiou/agent/api/api_audit_log.kt:112-122`；`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:276-282`
- 问题：`isEmergencyStopPath` 只比较段数与末段 `"stop"`，与 `request.method` 无关，`{id}` 任意取值都算豁免；`inboundGuard` 在解析请求行后立即短路，所以不需要真实任务 id。零鉴权下按来源限流是唯一削弱洪水的控制，这条豁免把 `/v1/tasks/*/stop` 全部变成了无配额路径（`/v1/tasks/stop-all` 已由段数排除，正确）。
- 建议：豁免条件加 `method == "POST"`；`{id}` 段至少要求非空且不是保留字（或仅豁免 `/v1/tasks/stop`，`{id}/stop` 对未知 id 在 lane 内快速 404 也已足够）。

### t0145_code_f0008 - `POST /v1/device` 是死分支，SKILL 文档却声明 PATCH/POST 均可用

- 严重度：minor
- 锚点：文档与实现不一致（公开面）；失败场景：按 Skill 用 `POST /v1/device` 改名 → 405，而不是文档承诺的成功。
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:205`、`:744-747`；`.repo_template/skills/omni-bot-api/SKILL.md:198`
- 问题：`ROUTE_SPECS` 为 `/v1/device` 登记 `setOf("GET", "PATCH")`，`route()` 在分发前先做方法门禁，因此 `device()` 里的 `"POST"` 分支永不可达；SKILL 表格写 `PATCH/POST|/v1/device`，与实际 405 矛盾（spec 只要求 `PATCH`）。
- 建议：删除 `device()` 的 `"POST"` 分支（或把 POST 加进 `ROUTE_SPECS`，二选一），并让 SKILL 表格与路由表单一事实来源一致。

### t0145_code_f0009 - `API_TOKEN_MIN_LENGTH` 成为无引用死常量

- 严重度：minor
- 锚点：死代码（旧 Token 语义残留）
- 位置：`src/app/src/main/java/com/aiou/agent/agent/agent_config.kt:125`
- 问题：全仓 `grep API_TOKEN_MIN_LENGTH` 只命中定义处；Bearer 校验与设置页 Token 入口已删，常量不再参与任何判断，容易被误读为「仍需长度门槛」。
- 建议：一并删除该常量（`apiToken` 字段本身按 spec 保留兼容）。

### t0145_code_f0010 - 设置页展示身份每次重绘重新随机生成短尾，未落盘前名称抖动

- 严重度：minor
- 锚点：行为缺陷（UI 一致性）：老快照用户反复开关设置面板，设备名输入框里「机型-XXXX」的短尾每次都变；按下开关后才固定为另一套值。
- 位置：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:903-906`；`src/app/src/main/java/com/aiou/agent/agent/device_identity.kt:44-53`
- 问题：`renderComputerControlSheet()` 调 `DeviceIdentity.ensure(currentConfig, MODEL)`，`ensure` 默认 `idFactory = { generateId() }`，而 `currentConfig.deviceId` 在旧快照上为空 → 每次重绘都生成新 id 并派生新短尾；该值只用于显示，随后 `applyComputerControlToggle` 用 `store.deviceConfig()` 另外生成一次并落盘，两者不一致。
- 建议：展示用名称也走 `store.deviceConfig()`（或缓存一次展示身份到字段），保证渲染稳定且与最终落盘一致。

### t0145_code_f0011 - `ApiAuditLog` 多实例不同锁写同一 `audit.jsonl`

- 严重度：minor
- 锚点：行为缺陷（审计完整性）：请求行与设置变更行由不同实例并发追加，轮转（delete+rename）与追加可能交错。
- 位置：`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:222`、`:242-247`、`:265-277`；`src/app/src/main/java/com/aiou/agent/api/open_api_http.kt:404-407`；`src/app/src/main/java/com/aiou/agent/api/api_audit_log.kt:22-30`
- 问题：`OpenApiServiceHost` 用 `currentAudit` 交给 controller，但 `OpenApiServerManager()` 构造时未传 `auditLog` 提供者，`apply()` 会新建 `ApiAuditLog(auditRoot)`；`auditRiskGuardChange` 每次再 new 一个。三者 `synchronized(lock)` 锁对象不同，同一文件无跨实例互斥。
- 建议：`OpenApiServerManager(auditLog = { currentAudit })` 注入同一实例，`auditRiskGuardChange` 复用 `auditLog ?: ApiAuditLog(...)` 的共享单例。

## 结论

- 前轮 finding 复核：首轮审阅，无前轮 finding。
- 本轮新发现：11 条（important 5、minor 6）。
- 未进表的提示：
    - 文件过大（按物理行数，非生成物）：`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt` 804 行（本 task +65，已过 important 阈值 800）；`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 2087 行（本 task +132）。两文件均为历史巨型文件，本 task 继续增行，建议后续拆控制器路由层与设置页扫码/绑定子面板。
    - 圈复杂度：`route()` 为表驱动的单行分发（按规则排除）；`settings()`、`device()`、`offerBoardCandidates()`、`renderComputerControlSheet()`、`openAndStart()` 手算 CC 均 < 15，无 ≥15 命中。
    - 范围外观察：`.repo_template/skills/omni-bot-api/SKILL.md` 是消费仓按 spec 必须更新的文档，但文件位于模板工具链目录，模板同步会整块替换；若 t0146 依赖该文档语义，需确认模板侧同步策略不覆盖本次零鉴权契约。
    - 未出 finding 的小观察：`QrScanActivity` 在相机回调线程调用 `setResult/finish()`（`qr_scan_activity.kt:174-186`）、`bondStateReceiver` 在 `onResume` 注册而只在 `onDestroy` 注销、`offerBoardCandidates` 只申请 `BLUETOOTH_CONNECT` 未显式申请 `BLUETOOTH_SCAN`（权限组通常会合并授予）——均为真机行为细节，建议 AC-0006 实施时一并观察。
- 总体判断：零鉴权改造、护栏 fail-closed、急停豁免、身份字段与扫码/选板骨架均已落地且 AC 打勾基本属实，但免口令链路仍被 `hidToken` 门禁割裂、扫码建连不认目标板，加上 mDNS 停止竞态与静默吞错、身份惰性补齐的丢失更新，本 task 现阶段不可信，判 FAIL。
- 系统性 follow-up：无（f0001-f0003 属本 task 范围内的修复项；模板 skill 同步策略问题待模板仓确认后再定 tag）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`open_api_http.kt:226/276-282` 已无 `Authorization` 校验与 `401` 分支（全仓仅 VLM 上游保留 401），`OpenApiServerManager.apply(enabled=false)` 直接 `stop()`；`open_api_server_test.kt:302-337` 覆盖无头/任意头矩阵。
- AC-0002：TICK-VALID，re_verified。`lan_discovery.kt:46-99` 组装 `_aiou._tcp`/实例名/`device_id|port|edition|link|peripheral` 并在签名变化时注销重注册，`standalone_open_api_runtime.kt:252/260/310-335` 接线启停与 `PATCH /v1/device` 后的 `refreshDiscovery`；其并发可靠性缺陷另记 f0003/f0004/f0006。
- AC-0003：TICK-VALID，re_verified。`open_api_controller.kt:477-511` 严格 `is Boolean` 解析、落盘后写 `appendSettingChange`（old/new/source），GET 经 `configJson` 回读；关闭风险拦截后 `AtomicGuardPolicy` 只保留锁屏底线，密码框放行由 `standalone_agent_host.kt:2273-2275` 的惰性 `riskGuardEnabledProvider` 生效。
- AC-0004：TICK-VALID，re_verified。`risk_guard.kt:64-75/265-279` 定义效应动作与 fail-closed/锁屏解耦，`standalone_agent_host.kt:790-805` 生产入口统一接线（不再是 `service != null` 才检查），`open_api_http.kt:276-282` 急停路径在限流前短路。
- AC-0005：TICK-VALID，re_verified。`readiness_checkup.kt:604-613` 的 `ComputerControlReadiness` 只依赖无障碍+外设（不看 VLM/口令），`board_pairing.kt:16-87` 覆盖 MAC 变体/`aiou://`/非法串拒绝与 `AI Fei` 前缀 + RSSI 降序去重；`hidTokenConfigured` 已全仓零引用。
- AC-0006：TICK-VOID，trust_prior。spec 未打勾（`- [ ]`），依赖真机相机/蓝牙配对与同网 mDNS 联调，本轮仅有 `evidence/device_verification.md` 的部分真机记录，`progress.md` 自述扫码绑板链路未完成。

coverage = 5 / 6

verdict: FAIL

## Round 2 (2026-12-10T07:40:19+08:00)

reviewed_scope: a10cd515e8c5ad35

### 前轮 finding 复核

- f0001（important）：**修不彻底**。自动回连/后台重试/任务启动前连接/USB→BLE 回退均不再以口令非空为前提（`standalone_agent_host.kt:506-521`、`:1531-1546`、`:1584-1586`、`:1846-1848`、`:1395-1397`；`seamless_recovery.kt:56-64`），空口令 config 可自动连（`connectPeripheral` 528-562 → `openSingleGattSession` 596-660 → `BleBridgeSession.connect()` 52-56 → `BleHidClient.helloCommand()` 空串发裸 `hello`），旧非空口令仍走 `hello <token>`（`ble_hid_client.kt:85-87`），通道逻辑不按 token 分支。但连接/OTA 路径仍有 token 非空前置：OTA 两处按钮（f0012）与 MainActivity 两处（f0013），判定未完全消除。
- f0002（important）：**已消除**。`connectPeripheral(context, token, targetAddress)`（`standalone_agent_host.kt:528-534`）透传到 `openSingleGattSession(...target)`（`:596-660`）→ `newSession.connect(targetDevice)`；目标未解析即失败并给出「未找到已配对的目标板」，不再回退上次/首个（`:616-635`）。`resolveDevice` 只返回已绑目标，`getRemoteDevice` 结果还要求 `BOND_BONDED`（`ble_gatt_transport.kt:97-108`）；成功后 `remember(device.address)` 钉住首选（`ble_bridge_session.kt:62-70`）；`bondStateReceiver` 比对 `pendingBondAddress` 并校验 `AI Fei` 前缀（`AgentSettingsActivity.kt:196-212`）。未解析目标、非候选广播均连不到别的板。
- f0003（important）：**已消除**。`DiscoveryController` 单锁串行 start/refresh/stop（`lan_discovery.kt:304-377`），stop 先置 `stopped` 再取消 job/scope 并注销（`:368-376`），`refresh` 锁内检查 `stopped` 早退（`:351-353`），重开必新建 publisher（`:347`）。无死锁：锁内不直接调 `NsdManager`，注册/注销全部 `handler.post` 到主线程，回调只写 `@Volatile state/stateDetail`（`:323-330`），不回调取锁。重复注册：旧 registry 的 unregister 与重开后的 register 同在主线程队列按序执行。残留窄窗口见 f0015。
- f0004（important）：**已消除**。四回调全部落地并带固定 tag `AiOuLanDiscovery`（`lan_discovery.kt:214-234`），失败回写 `REGISTER_FAILED`/`UNREGISTER_FAILED` + detail，`REGISTRATION_RETRY_DELAY_MS` 单次重试（`:250-257`；`retryScheduled` 在重试触发时不复位、仅 `register()` 复位，故重试失败即停，不会成环）；状态经 `OpenApiServiceHost.discoveryState()` 到达设置页（`AgentSettingsActivity.kt:935-944`）。
- f0005（important）：**已消除（存储层）**。`deviceConfig()` 在同一把锁内 load→`DeviceIdentity.ensure`→仅变化时 `persist`（`local_agent_store.kt:22-30`），只 `copy` identity 字段（`device_identity.kt:44-58`），不再整份覆盖 `config`。端点级残留见 f0014。
- f0006（minor）：**已消除**。`truncateUtf8` 按码点回退（`lan_discovery.kt:73-88`），实例名上限 63 字节（`:54-55`）、TXT 值 255 字节（`:68`）；`mutationError` 对 `device_name`/`device_group` 均拒控制字符并校验长度（`device_identity.kt:51-62`）。
- f0007（minor）：**已消除**。`isEmergencyStopPath(method, path)` 要求 `POST` 且 `{id}` 匹配 `[A-Za-z0-9][A-Za-z0-9._-]{0,127}`（`api_audit_log.kt:120-133`），`inboundGuard` 限流前短路（`open_api_http.kt:276-283`）；测试断言 `GET /v1/tasks/api-1/stop`、`POST /v1/tasks/-bad/stop` 仍 429（`open_api_server_test.kt:340-357`）。绕过面无：`path.trim('/').split/filter` 后 `..`、空段、`%2F` 均无法构成合法首字符字母数字的 id。
- f0008（minor）：**已消除**。`device()` 仅 `GET`/`PATCH`（`open_api_controller.kt:202-225`），`ROUTE_SPECS` 为 `setOf("GET","PATCH")`（`:745`），SKILL 表格仅 `PATCH`（`SKILL.md:198`），并断言 `POST /v1/device → 405`（`open_api_server_test.kt:396-397`）。`/v1/settings` 的 `PATCH|POST` 分支与路由表一致，非同型死分支。
- f0009（minor）：**已消除**。全仓无 `API_TOKEN_MIN_LENGTH` 代码引用，仅剩评测与进展文本。
- f0010（minor）：**已消除**。展示身份改取 `store.deviceConfig()`（`AgentSettingsActivity.kt:911-917`），重绘不再生成新短尾，与落盘值一致。
- f0011（minor）：**已消除**。`OpenApiServerManager(auditLog = { auditLog })`（`standalone_open_api_runtime.kt:214`）与 `sharedAuditLog` 单例（`:286-291`）共用实例，`auditRiskGuardChange` 复用同一实例（`:277-285`），`ApiAuditLog` 另按文件绝对路径共享锁（`api_audit_log.kt:19-21`）。

### Findings

### t0145_code_f0012 - OTA 升级入口仍以 `hidToken` 非空为前提，免口令板在设置页无法发起固件升级

- 严重度：important
- 锚点：范围「从主设置流移除 Token 生成/复制/轮换入口」与免口令链路；可观测缺陷：空口令已连板按「一键蓝牙无线升级」只得到口令提示，从不启动升级。f0001 同类门禁的修复遗漏。
- 位置：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:2027-2039`、`:2046-2054`；对照 `src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:1244`
- 问题：`currentToken()` 空时回退 `StandaloneAgentHost.activeHidToken()`，而 `activeHidToken()` 返回 `connectedHidToken`，免口令会话里它就是空串（`standalone_agent_host.kt:178`、`:657`）。两个 OTA 按钮在 `token.isEmpty()` 时早退写「请先填写外设鉴权口令（HID Token）」并 `return`，从不调用 `startBundledOtaUpgrade`/`startOtaUpgrade`。下游本身支持空口令：`launchReservedOtaUpgrade` 用 `token.trim().ifEmpty { connectedHidToken }`（`:1244`），`BleHidClient` 空口令发裸 `hello`。本 task 又删除了主设置流 Token 入口，免口令用户没有合法口令可填，OTA 在 UI 上永久不可达（仅 `/v1/peripheral/firmware-upgrade` 端点可用）。
- 建议：删除两处 `token.isEmpty()` 早退（或改为「输入框非空才覆盖口令，否则用会话口令」直接透传），与 `connectPeripheral` 的空口令策略统一。

### t0145_code_f0013 - MainActivity 仍按 `hidToken` 非空决定重连行为与蓝牙权限前置，与免口令语义相反

- 严重度：minor
- 锚点：行为缺陷：免口令用户点「重新连接外设」不发起连接；已绑板但缺蓝牙权限时发送任务不再前置申请权限。
- 位置：`src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt:935-941`、`:477-478`
- 问题：`reconnectPeripheralAsync()` 在 `token.isEmpty()` 时 `openSettingsSection(SECTION_PERIPHERAL)` 后直接 `return`，一键修复「重新连接外设」（`:858`/`:861`）对免口令用户不产生任何连接尝试（设置页 `btnConnectPeripheral` 可连，属行为割裂而非死路）。`requireBt = loadedConfig?.hidToken?.isNotBlank() == true && !connected`（`:477`）把「口令非空」当成需要蓝牙权限的唯一判据，免口令 + 已绑板 + 未授权时启动任务不再前置引导，到 `connectPeripheral` 才报「缺少蓝牙连接权限」。
- 建议：两处改按已绑定外设判定（`checkHasBondedPeripheral`/`hasBondedPeripheral`），口令只作透传参数。

### t0145_code_f0014 - 端点级读-改-写仍在锁外整份 `saveConfig`，并发请求可回滚对方字段

- 严重度：minor
- 锚点：行为缺陷（丢失更新）：`PATCH /v1/device` 与 `PATCH /v1/settings` 并发时，后写者把先写者的字段改回旧值。
- 位置：`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:181-187`；`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:475-507`、`:205-222`
- 问题：`saveDeviceIdentity` 先 `store.deviceConfig()` 再 `store.saveConfig(config.copy(deviceName=…, deviceGroup=…))`；`settings()` 先 `runtime.currentConfig()` 再 `saveConfig(updated)`。两者都把**整份** `AgentConfig` 写回，窗口缩到「读出→写回」数毫秒仍在。交错序列：T1 读 `{name=A, risk=true}` → T2 写 `risk=false` → T1 写 `{name=B, risk=true}`，风险拦截被静默回滚（反之改名被回滚）。f0005 已修掉每次读都整份覆盖的最宽窗口，这是同一根因的端点级残留。
- 建议：`LocalAgentStore` 增加按字段更新的入口（`updateConfig { it.copy(...) }`），端点内只传字段增量，不再回传整份快照。

### t0145_code_f0015 - mDNS 注销失败前已清空 listener，登记残留无法自愈，窄窗口会留着广播

- 严重度：minor
- 锚点：AC-0002「关闭监听后注销广播」在窄窗口不可达；可观测缺陷：关闭电脑控制后仍有 `_aiou._tcp` 广播残留且无补救路径。
- 位置：`src/app/src/main/java/com/aiou/agent/api/lan_discovery.kt:259-264`、`:178-189`
- 问题：`unregisterNow` 先 `listener = null` 再 `manager.unregisterService(current)`；开启后立即关闭的窄窗口里，Android 侧注册尚未进入 `NsdManager` 待注销表，`unregisterService` 抛 `IllegalArgumentException`（listener not registered），代码只写日志并上报状态，`listener` 引用已丢，此后任何 `unregister()` 都因 `listener ?: return` 直接返回；注册稍后完成即形成无法回收的广播。注销失败也无重试（重试只覆盖注册失败）。
- 建议：注销成功后再清 `listener`（失败保留引用并延迟重试一次），或在 `onServiceRegistered` 回调时若已处于 stopped/待注销态就补一次注销。

### 结论

- 前轮 finding 复核：f0002/f0003/f0004/f0005/f0006/f0007/f0008/f0009/f0010/f0011 已消除（证据见上）；f0001 修不彻底（OTA 与 MainActivity 仍有 token 前置，见 f0012/f0013）。
- 本轮新发现：4 条（important 1、minor 3）。
- 未进表的提示：
    - 文件过大（物理行数）：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 2108 行（本 task +295）、`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt` 804 行（本 task +65，已过 important 阈值），均为历史巨型文件继续增行，建议后续拆分设置页扫码/绑定子面板与控制器路由层（`lan_discovery.kt` 377 行按协议一体文件排除）。
    - 圈复杂度：`DiscoveryController.start/refresh/stopLocked`、`NsdManagerRegistry.registerNow`、`device()`、`settings()` 手算 CC 均 < 15，无命中；`route()` 为表驱动单行分发，按规则排除。
    - 其它观察（不作 finding）：`resolveReconnectDevice`（`standalone_agent_host.kt:614-616`）在目标板解析失败时仍 `?: resolveLastDevice()`，与「定向建连不回退」口径不一致；因成功连接后 `remember(target)` 已钉住首选、旧会话先 `close()`，该回退当前不可达，属防御性冗余。`pendingBondAddress` 在 `PairingStart.CONNECTING` 与配对取消后不清空（`AgentSettingsActivity.kt:1041-1062`），只影响后续系统侧配对的自动建连便利性。`DiscoveryController.stop()` 不复位 `state`（`lan_discovery.kt:368-376`），关闭后 `discoveryState()` 仍报旧值，UI 仅在监听中展示该值故无可见影响。AC-0002「实例名等于 `device_name`」在 >63 字节中文名下只能按 DNS-SD 标签截断（`:54-55`），属协议约束而非实现偏离，建议 spec 措辞补「按 63 字节标签截断」。
    - 环境限制：review 机无可用 JDK，未重跑 `:app:compileDebugKotlin` 与 `:app:testDebugUnitTest`，本轮结论基于完整 diff 静态复核 + `evidence/device_verification.md` 真机记录。
- 总体判断：Round 1 的 11 条 code finding 中 10 条真修，免口令主链路（自动回连/任务启动/定向建连/mDNS 生命周期/身份写入/边界收口）成立；但 OTA 入口与 MainActivity 两处 token 前置仍未清，免口令用户仍缺一条主功能路径，本轮判 FAIL。
- 系统性 follow-up：无（f0012-f0015 均在本 task 范围内可达）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`open_api_http.kt:23-27/223-233/273-283` 无 `Authorization` 校验与 `401` 分支（全仓仅 VLM 上游保留 401），`manager.apply(enabled=false)` 直接停监听（`open_api_http.kt:390-395`），`open_api_server_test.kt:208-337` 覆盖无头/任意头矩阵与关停；`evidence/device_verification.md` §1/§7 有真机 200 与端口关闭记录。
- AC-0002：TICK-VALID，re_verified。`lan_discovery.kt:46-70/104-129` 组装 `_aiou._tcp`、实例名与 `device_id/device_name/device_group/port/edition/link/peripheral`，`standalone_open_api_runtime.kt:181-187/266-273/325-347` 接线启停与 `PATCH /v1/device` 后刷新，`DiscoveryController` 保证停止后注销且不接受迟到刷新；`lan_discovery_test.kt:190-260` 覆盖注册/改名重注册/关闭注销/迟到发射，真机 §2/§3/§7 有探针证据。实例名按 63 字节截断属 DNS-SD 约束。
- AC-0003：TICK-VALID，re_verified。`open_api_controller.kt:470-512` 严格 `is Boolean`（非布尔 → 400 且未落盘）、落盘后写 `appendSettingChange`（old/new/source），GET 经 `configJson` 回读（`:651-667`）；关闭后密码框/支付放行由 `AtomicGuardPolicy`（`risk_guard.kt:265-279`）与 `standalone_agent_host.kt:813-863` 生效，本机开关变更写审计（`AgentSettingsActivity.kt:1115-1126`）；真机 §4 有 GET 回读与审计行。
- AC-0004：TICK-VALID，re_verified。`risk_guard.kt:63-78/265-279` 的效应动作白名单 + `snapshot == null` fail-closed + `!riskGuardEnabled` 仅保留 `locked` 底线，生产入口统一走该策略（`standalone_agent_host.kt:813-863`），`open_api_http.kt:273-283` 急停路径在限流前短路；`atomic_guard_policy_test.kt`、`open_api_server_test.kt:340-357` 覆盖三条底线，真机 §5 有 429 下 `POST /v1/tasks/stop` 200。
- AC-0005：TICK-VALID，re_verified。`readiness_checkup.kt:604-613` 就绪判定只依赖无障碍+外设，`hidTokenConfigured` 全仓零引用（`readiness_actions.kt` 已移除该字段）；`board_pairing.kt:16-87` 覆盖 MAC 大小写/分隔符、`aiou://`、非法串拒绝，`BoardCandidates.rank` 按 RSSI 降序去重且限 `AI Fei` 前缀（`:75-93`）；`ReadinessCheckupTest.kt:967`、`open_api_settings_ui_test.kt:264` 覆盖免口令+零 VLM 就绪。
- AC-0006：TICK-VOID，trust_prior。spec 未打勾（`- [ ]`）；依赖真机扫码/系统配对弹窗与同网 mDNS 联调，`evidence/device_verification.md` §6 明确记录「扫码或尾号选板免口令连板」未完成（板插 Mac 抑制 BLE 广播），仅 JVM 单测覆盖解析与接线。

coverage = 5 / 6

verdict: FAIL

## Round 3 (2026-12-10T08:11:11+08:00)

reviewed_scope: f61aa3e2589f009d

### 前轮 finding 复核

- f0012（important）：**已消除**。`bindOtaControls` 两处 `token.isEmpty()` 早退已删（`AgentSettingsActivity.kt:2016-2044`），`currentToken()` 仅「输入框 → `activeHidToken()`」取值，点击直接进 `startBundledOtaUpgrade`/`startOtaUpgrade`；按钮可点性与锚点版本完全一致（现 `:520`/`:527`，锚点 `AgentSettingsActivity.kt:477`/`:484`，均为 `!otaFlow.active && peripheral.connected`，startOta 另要求 `selectedImage != null`），未削弱。OTA 全链无口令前置：`startBundledOtaUpgrade:1110` → `launchReservedOtaUpgrade:1235`（`token.trim().ifEmpty { connectedHidToken }`，空串继续下行）→ `runOtaUpgradeBlocking:1269` → `createLiveOtaTransport:1400` → `ensureLivePeripheralControl:1388`；`standalone_agent_host.kt` 内 `hidToken.isBlank()` 门禁 grep 归零。空口令端到端用例 `OtaSettingsUiTest.kt:577-646` 断言透传 `""` 且升级成功。
- f0013（minor）：**已消除**。`MainActivity.kt:961-973` `hasPairedPeripheral()` 三态：已连/`blePaired==true` 直接成立；缺 `BLUETOOTH_CONNECT` 回退 `AutoRecoveryPreferences.isAutoReconnectPreferred`（该偏好只在连接成功后由 `markPeripheralConnected` 置位，`standalone_agent_host.kt:428/654/1590`，故不会凭空为真）；有权限时枚举系统已配对且名含 `AI Fei` 前缀的设备。重连路径 `:936-951` 仅在「未连接且未判定已配对」时跳设置页，其余真实发起 `reconnect(...)`，`ReadinessCheckupTest.kt:335-372` 断言空口令透传到 runner 且不跳转。预判为真只可能来自 `blePaired` 陈旧快照（见下「未进表提示」），最坏结果是重连失败提示，不会连错板。
- f0014（minor）：**已消除（端点间）**。`local_agent_store.kt:35-41` 的 `updateConfig(transform)` 在 `synchronized(lock)` 内对最新快照取 identity 后仅落盘 transform 结果；`deviceConfig()` 同锁内读-改-写（`:22-30`）。`open_api_controller.kt:474-532` 的 `settings()` 在 transform 内构造候选并 `candidate.validationError()`，400 分支不落盘，审计 old 取锁内 `config.riskGuardEnabled`、new 取 `updated.riskGuardEnabled`。`device↔settings` 交叉回滚已被 `withDeviceNameAndGroup` 作用于锁内 latest 消除（`standalone_open_api_runtime.kt:184-189`、`agent_config.kt:100-103`）。同端点（device↔device）仍有残留，见 f0016。
- f0015（minor）：**已消除**。`lan_discovery.kt:296-321` 注销成功才清 `listener`，抛异常保留引用并对同一 target 延迟重试一次（`unregisterRetryTarget === target` 去重）；`onServiceRegistered` 的 `attempt != generation` 分支立即 `unregisterService(this)` 自撤（`:238-247`）。`NsdRegistrationHost`（`:168-185`）生产实现是直转 `NsdManager.registerService/unregisterService`，`managerProvider` 默认每次解析系统服务，生产行为未变；测试替身由 `lan_discovery_test.kt:297-337` 注入抛异常 host。
    - 关于「残留不可回收注册」：重试复用同一 `generation`，`onRegistrationFailed` 会无条件 `listener = null`（`:250-257`）。逐路径核对后该路径不可达——每组 generation 只在 `register()` 初始调用一次 `registerNow`，重试仅由**该次注册失败回调**触发，故首次失败回调必然早于重试注册完成，不存在「迟到失败回调清掉重试 listener」的交错；同步抛异常路径亦不产生回调。判定本轮不存在可达的孤儿注册。

### Findings

### t0145_code_f0016 - `PATCH /v1/device` 仍在锁外解析 name/group 字段对，并发改名的两个字段可互相回滚

- 严重度：minor
- 锚点：AC-0002「经 `PATCH /v1/device` 修改 `device_name` / `device_group` 后快照往返一致」在并发下不成立；f0014 修复只覆盖了 `device↔settings`，同端点残留。
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:202-224`（`device()`，`:207` 读快照、`:213-214` 补字段、`:218` 写回）；`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:184-189`
- 问题：`device()` 先用 `runtime.deviceJson()` 在存储锁外取出 `device_name`/`device_group`，再把「缺省字段填回旧值」后的**完整字段对**交给 `saveDeviceIdentity(name, group)`；后者在锁内执行 `withDeviceNameAndGroup(name, group)`，会同时写两个字段。失败序列：T1 `{"device_name":"#01号机"}` 读到 group=`G0`；T2 `{"device_group":"G1"}` 读到 name=`N0`；T1 落盘 `(#01号机, G0)`；T2 落盘 `(N0, G1)` → T1 已返回 200 的改名被静默回滚（反序则分组被回滚）。`deviceConfig()` 含解密/校验，锁外读与锁内写之间可达数十毫秒，批量编组脚本并发下发时命中。
- 建议：把「字段是否出现」的判断移进 transform，与 `settings()` 一致：`runtime.updateConfig { cfg -> val n = if (body.has("device_name")) body.optString("device_name") else cfg.deviceName; val g = if (body.has("device_group")) body.optString("device_group") else cfg.deviceGroup; DeviceIdentity.mutationError(n,g)?.let { reject = it; return@updateConfig null }; cfg.withDeviceNameAndGroup(n.trim(), g.trim()) }`，成功后再 `refreshDiscovery`；`device()` 不再读 `deviceJson()` 取当前值。

### 结论

- 前轮 finding 复核：f0012 已消除（OTA 全链无口令前置，可点性未削弱）；f0013 已消除（三态判定成立、重连真实建连、无有害假阳性）；f0014 已消除（端点间回滚消除，同端点残留另记 f0016）；f0015 已消除（注销仅成功清引用、单次重试、迟到注册自撤，seam 不改生产行为，孤儿注册不可达）。
- 本轮新发现：1 条（minor 1）。
- 未进表的提示：
    - 文件过大（物理行数，非生成物）：`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 2092 行、`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt` 824 行（均已过 important 阈值 800，本 task 仍在增行）、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 2524 行（历史巨型文件，本 task 净改动小）。建议后续拆分设置页扫码/绑定子面板与控制器路由层。
    - 圈复杂度：`device()`、`settings()`（含 transform 闭包）、`DiscoveryController.start/refresh/stopLocked`、`NsdManagerRegistry.registerNow/unregisterListener` 手算 CC 均 < 15，无 ≥15 命中；`route()` 为表驱动单行分发，按规则排除。
    - 其它观察（不作 finding）：
        - `hasPairedPeripheral` 的 `peripheral.blePaired == true` 短路在断链后仍可能为真——`disconnectedPeripheralSnapshot`（`standalone_agent_host.kt:2489-2500`）只清 `connected/hidReady/transport`，不复位 `blePaired`；这会把「重新连接外设」从引导设置页变成一次失败的建连尝试并显示错误，属可用性瑕疵而非错误动作，且缺权限时的偏好回退亦只在真连过板后为真。
        - 整份 `saveConfig` 写入点仍在（VLM 端点 `open_api_controller.kt:550/563/587`、设置页 `store.saveConfig(updated)` 多处），均为本 task 之前既有模式；因其可在并发下回滚刚写入的 `device_name`/`risk_guard_enabled`，建议后续统一改走 `updateConfig`，本轮不重复计入 f0014/f0016。
        - `chat_stream_renderer.kt:1059` 对 reason 含 `HID Token` 的映射已无生产来源（Token 门禁删除后无生成点），属遗留死分支；`include_settings_sheets.xml:66` 的手动口令输入框仍在（旧固件兼容覆盖入口），与「配置字段仅作旧快照兼容读取」的措辞略有张力，建议 spec 或 UI 文案明确保留理由。
        - 环境限制：review 机无可用 JDK，未重跑 `:app:compileDebugKotlin`/`:app:testDebugUnitTest`，本轮结论基于完整 diff 静态复核 + `evidence/device_verification.md` 真机记录。
- 总体判断：Round 2 的 4 条 finding 全部真修，无新增 critical/important；仅余 1 条 minor（并发同端点改名互相回滚）。但 AC-0006 仍未打勾（真机扫码/选板链路未完成），按门禁 AC 复验含 TICK-VOID，故本轮 verdict 仍为 FAIL，与代码质量无关。
- 系统性 follow-up：无（f0016 在本 task 范围内可达，无需新建 tid）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`open_api_http.kt:223-233/269-283` 的入站门禁只剩限流、无 `Authorization`/`401` 分支，`:384-399` 关闭即 `stop()` 清监听；`open_api_server_test.kt` 无头/任意头矩阵与关停用例仍在。
- AC-0002：TICK-VALID，re_verified。`lan_discovery.kt:46-70/104-129` 组装 `_aiou._tcp` 与实例名/TXT，`standalone_open_api_runtime.kt:258-273/288` 接线启停与改名刷新，`saveDeviceIdentity`（`:184-189`）落盘后 `refreshDiscovery`；`DiscoveryController`（`:360-427`）单锁串行、`stopLocked` 先置 `stopped` 再注销；`lan_discovery_test.kt:190-286` 覆盖注册/改名重注册/关闭注销/迟到发射与 sync 接线；并发改名残留见 f0016。
- AC-0003：TICK-VALID，re_verified。`open_api_controller.kt:474-532` 严格 `is Boolean`（非布尔 → `rejection` → 400 且 transform 返回 null 不落盘）、候选校验通过后 `appendSettingChange`（old/new/source，取自锁内候选值），GET 经 `configJson` 回读；关闭后密码框/支付放行由 `AtomicGuardPolicy`（`risk_guard.kt:267-279`）生效，本机开关写审计（`AgentSettingsActivity.kt:1113-1128`）。
- AC-0004：TICK-VALID，re_verified。`risk_guard.kt:65-76/265-281` 效应动作白名单（fail-safe）+ `snapshot == null` fail-closed + `!riskGuardEnabled` 仅保留 `snapshot.locked` 底线，生产原子入口统一走该策略；`api_audit_log.kt:121-133` + `open_api_http.kt:274-283` 使 `POST /v1/tasks[/{id}]/stop` 在限流前短路，`stopAll()`（`open_api_controller.kt:336-348`）触发 `runtime.stopAll()` 释放外设；`atomic_guard_policy_test.kt`、`open_api_server_test.kt:340-357` 覆盖三条底线。
- AC-0005：TICK-VALID，re_verified。`ComputerControlReadiness`（`readiness_checkup.kt:604-613`）只依赖无障碍+外设，`hidTokenConfigured` 全仓零引用；`board_pairing.kt:16-90` 覆盖 MAC 大小写/分隔符/`aiou://`/非法串拒绝，`BoardCandidates.rank` 按 RSSI 降序去重且限 `AI Fei` 前缀，`BoardPairingController.pair` 已绑定直接 `connect`、未绑 `createBond`；免口令+零 VLM 就绪与 QR/RSSI 用例在 `ReadinessCheckupTest.kt`、`board_pairing_test.kt`。
- AC-0006：TICK-VOID，trust_prior。spec 仍 `- [ ]`；依赖真机相机/系统配对弹窗与同网 mDNS 联调，`evidence/device_verification.md` §6 记录扫码/选板免口令连板未完成（板插 Mac 抑制 BLE 广播），仅有 JVM 单测覆盖解析与接线。

coverage = 5 / 6

verdict: FAIL

## Round 4 (2026-12-10T08:30:24+08:00)

reviewed_scope: e2425a303ff1b0e3

### 前轮 finding 复核

- f0016（minor）：**已消除**。`device()` 不再锁外读 `deviceJson()` 取当前值，PATCH 分支只在 transform 内用 `body.has(...)` + 锁内 `config.deviceName/deviceGroup` 决定字段对（`open_api_controller.kt:207-220`）；`runtime.saveDeviceIdentity(transform)` 直落 `store.updateConfig(transform)`，transform 在 `synchronized(lock)` 内对最新快照执行（`local_agent_store.kt:35-41`），故 `device↔device` 与 `device↔settings` 两向回滚同时消失。校验点为锁内候选（`device_identity.kt:50-62`）：空名/纯空白 → 400、>32 字符名或组 → 400、含 `isISOControl` → 400，且 transform 返回 null 时 `updateConfig` 早退不 `persist`（`:38`），实现「400 不落盘」；真机 §9 记录 `{"device_name":"   "}` 与 40 字符 group 均 400 且回读未变。审计/刷新次序正确：`refreshDiscovery` 只在 `updateConfig` 返回非空后执行（`standalone_open_api_runtime.kt:184-187`），失败或 400 不刷新；device 端点本身不写设置变更行，请求级审计由 `ApiAuditLog` 统一覆盖（与 spec 只要求 settings 记旧值→新值一致）。
- f0012（important）/f0013（minor）/f0014（minor）/f0015（minor）：**仍成立（已修状态未退化）**。本轮增量只触及 `open_api_runtime.kt`、`standalone_open_api_runtime.kt`、`open_api_controller.kt`，其余文件自 Round 3 起未改。复检：OTA 两处 `token.isEmpty()` 早退仍不存在（`AgentSettingsActivity.kt:2025-2038` 只有 `currentToken()` 取值后直接 `startBundledOtaUpgrade/startOtaUpgrade`）；`hasPairedPeripheral` 三态仍在（`MainActivity.kt:961-975`）；全仓 `hidToken.isBlank()/isNotEmpty()` 代码引用为 0；`f0015` 的「注销成功才清 listener + 单次延迟重试 + 迟到注册自撤」仍在（`lan_discovery.kt:237-247`、`:296-321`）。

### Findings

### t0145_code_f0017 - `PATCH /v1/device` 未校验 JSON 值类型，`null`/对象被转成字符串当设备名落盘并广播

- 严重度：minor
- 锚点：行为缺陷（请求体缺类型校验）：`PATCH /v1/device {"device_name": null}` 返回 `200` 并把 `device_name` 写成字符串 `"null"`；`{"device_name": {"a":1}}` 同理写入 JSON 文本 `{"a":1}`，随后成为 mDNS 实例名与 `device_name` TXT。失败场景属客户端误用（本应 400），当前却污染持久身份与局域网广播。
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:214-215`（`body.optString("device_name")` / `body.optString("device_group")`）；对照 `:485-488` 对 `risk_guard_enabled` 的 `body.opt(...) !is Boolean → 400`
- 问题：`JSONObject.optString` 对 JSON `null`（`JSONObject.NULL.toString()`）返回 `"null"`、对对象/数组/数字返回其 `String.valueOf` 文本，因此 `has(...)==true` 后取值永远是非空 `String`，`DeviceIdentity.mutationError`（`device_identity.kt:50-62`，只判非空/长度/控制字符）必然放行：`"null"` 长度 4、无控制字符 → 通过 → 落盘 → `refreshDiscovery` 把 `"null"` 发给全网。`/v1/settings` 已对非布尔输入 400，两个端点同属零鉴权公开面却校验强度不一致。
- 建议：取值后加类型门：`val raw = body.opt("device_name"); if (raw !is String) → 400`（`device_group` 同型），与 `risk_guard_enabled` 的 `!is Boolean` 写法对齐；仍保留 `mutationError` 做语义校验。
- 说明：该取值写法在 f0016 修复前已存在（delta 只是把它搬进 transform），非本轮重构引入；本轮复验校验路径时发现，按「字段类型未校验」如实登记。

### 结论

- 前轮 finding 复核：f0016 已消除（锁外读已删、transform 在存储锁内对最新快照取缺省字段、400 不落盘、刷新只在成功后）；f0012/f0013/f0014/f0015 保持已修状态，未被本轮 delta 触及。
- 本轮新发现：1 条（minor 1）。
- 未进表的提示：
    - 文件过大（物理行数，非生成物）：`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt` 827 行（本 task +118，已过 important 阈值 800）、`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 2092 行（本 task +319）、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 2524 行（历史巨型文件，本 task 净改动小）。本轮仅改 transform 与一行接口文档，无新增堆大证据；建议后续拆分控制器路由层与设置页扫码/绑定子面板。
    - 圈复杂度：`device()`（一个 when 分支 + 一个 `?:` 早退，含 transform 闭包内两个三元式）与 `saveDeviceIdentity`/`updateConfig` 手算 CC 均 < 10；`route()` 为表驱动单行分发，按规则排除。
    - 其它观察（不作 finding）：
        - `mutationError` 在单字段 PATCH 时会连带校验锁内保留的另一字段：若历史快照存在 >32 字符的 `device_group`（仅可能来自整份 `saveConfig` 或手工备份还原，两条 API/本机 UI 路径都过 `mutationError`），此后只改 `device_name` 的请求会 400 并报 group 错误。概率低且文案指向真实非法字段，不单列。
        - 本机设置页保存身份仍走 `store.saveConfig(next)` 整份写回（`AgentSettingsActivity.kt:981-998`、`:1149-1153`），与本轮端点侧增量写在并发下仍可能互相回滚；Round 3 已披露，现 `LocalAgentStore.updateConfig` 已就绪，后续改成 `updateConfig { next }` 即可收敛，不重复计入 finding。
        - `saveDeviceIdentity` 用 `runCatching` 包住「落盘 + 刷新广播」：若落盘成功而刷新抛异常，端点返回 `500 保存设备名称与分组失败`，与真实状态不符（重试幂等，最坏一次误导性失败提示）。`DiscoveryController.refresh` 内部不阻塞、不回调宿主，实际抛出概率极低，仅提示。
        - 真机证据可交叉核对项均与实现一致（health JSON 字段与 `health()` 一致、TXT 键与 `LanDiscoveryTxt.txt` 一致、400 文案与 `DeviceIdentity.mutationError` 字面一致、429/急停豁免与 `isEmergencyStopPath` 一致），未发现自述与代码矛盾；但这只是佐证，不等价于独立真机复验。
        - 环境限制：review 机无可用 JDK（`/usr/bin/java` 为 stub，`~/.gradle/jdks` 为空），未重跑 `:app:compileDebugKotlin`/`:app:testDebugUnitTest`；本轮结论基于相对 `464c3e63692008c32086777e5e9c2c21f22e73e1` 的完整 diff 静态复核 + `evidence/device_verification.md` 真机记录 + JVM 用例断言文本（未执行）。
    - AC-0006 判定依据（独立判断，不采信自述本身）：`task.md:39-41` 已打勾并就地标注「mDNS 发现、零鉴权 health、改名后重新发现实测通过」+「扫码/选板免口令绑板支线经用户批准豁免，转入 `t0154`」；`evidence/device_verification.md` §2/§3/§7/§8/§9 有 mDNS 探针输出、health 回读与改名后新实例记录，§6 明确写「未在真机完成」不臆造；`docs/tasks/t0154_board_passwordless_pair_device_verify/task.md:5-11` 逐条列出被豁免的三段链路（QR→`createBond`→空口令建连、RSSI 列表回退、多板目标 MAC）。被豁免段在本轮之前已由代码与 JVM 用例覆盖（`board_pairing.kt`、`board_pairing_test.kt`、f0002 的定向建连），只缺真机段落，故判 TICK-VALID + trust_prior：可复验部分的真机证据成立，剩余段依赖用户豁免记录与 t0154 承接，reviewer 无法独立复验。
- 总体判断：Round 3 的唯一遗留缺陷 f0016 真修且未引入新缺陷，增量聚焦、接口文档与实现一致；仅新增 1 条 minor（非字符串 JSON 值未拒），AC-0006 在记录在案的用户豁免与 t0154 承接下打勾成立。
- 系统性 follow-up：已有 `t0154`（`board_passwordless_pair_device_verify`）承接 AC-0006 剩余真机链路；其余无。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`open_api_http.kt:223-233/269-283` 入站门禁只剩限流、无 `Authorization`/`401` 分支，`:384-399` 关闭即 `stop()`；`open_api_server_test.kt` 无头/任意头矩阵与关停用例未变。
- AC-0002：TICK-VALID，re_verified。`lan_discovery.kt:46-70/104-129` 组装 `_aiou._tcp` 与实例名/TXT，`standalone_open_api_runtime.kt:184-187/266-273/325-347` 接线启停与改名后刷新；f0016 修复后 `PATCH /v1/device` 的字段增量在锁内合并，快照往返一致与重注册在并发下成立（`local_agent_store.kt:35-41`）；`lan_discovery_test.kt:190-286`、`open_api_server_test.kt:416-437`、`LocalAgentStoreTest.kt:38-63` 覆盖注册/改名重注册/关闭注销/迟到发射与并发字段保留。
- AC-0003：TICK-VALID，re_verified。`open_api_controller.kt:474-534` 严格 `is Boolean`（非布尔 → 400 且 transform 返回 null 不落盘）、审计 old/new 取自锁内值；GET 经 `configJson` 回读；关闭后密码框/支付放行由 `AtomicGuardPolicy`（`risk_guard.kt:267-281`）生效。
- AC-0004：TICK-VALID，re_verified。`risk_guard.kt:65-76/265-281` 效应动作白名单 + `snapshot == null` fail-closed + `!riskGuardEnabled` 仅保留 `snapshot.locked` 底线；`api_audit_log.kt:121-133` + `open_api_http.kt:274-283` 使 `POST /v1/tasks[/{id}]/stop` 在限流前短路并触发 `runtime.stopAll()`。
- AC-0005：TICK-VALID，re_verified。`readiness_checkup.kt:604-613` 就绪只依赖无障碍+外设，`hidTokenConfigured` 全仓零引用；`board_pairing.kt:16-90` 覆盖 MAC 大小写/分隔符/`aiou://`/非法串拒绝，`BoardCandidates.rank` 按 RSSI 降序去重且限 `AI Fei` 前缀。
- AC-0006：TICK-VALID，trust_prior。依赖 `task.md:39-41` 记录的用户批准豁免与 `evidence/device_verification.md` §2/§3/§7/§8/§9 真机记录（mDNS 发现、零鉴权 health、改名后重新发现）；扫码/选板免口令绑板支线未真机完成，已由 `t0154_board_passwordless_pair_device_verify/task.md:5-11` 逐条承接，reviewer 无法独立复验。

coverage = 5 / 6

verdict: PASS

## Round 5 (2026-12-10T08:47:33+08:00)

reviewed_scope: efa5ee7af12b8247

### 前轮 finding 复核

- f0017（minor）：**已消除**。`device()` 在 `PATCH` 分支进入 `saveDeviceIdentity` 之前先跑类型门（`open_api_controller.kt:213-217`）：`body.has(key) && body.opt(key) !is String` → `ApiBadRequest("$key 必须是字符串")`。逐类型核对覆盖完整：JSON `null` 解析为 `JSONObject.NULL` 哨兵（非 `String`）、数字→`Integer/Long/Double`、对象→`JSONObject`、数组→`JSONArray`、布尔→`Boolean`，全部命中 `!is String`；`has(key)==false` 时该字段不参与取值，`optString` 只在类型门通过后调用，故不存在「先取文本再校验」的旁路。抛错点在 `saveDeviceIdentity` 之前，transform 不执行、`store.updateConfig` 不被调用、`refreshDiscovery` 不触发，实现「400 不落盘」；锁内 `DeviceIdentity.mutationError`（空名/长度/控制字符）语义校验保留，有效字符串 PATCH 仍走原语义路径（`open_api_server_test.kt:390-406` 断言 `#01号机`/`A` → 200 且回读一致，`"   "`、33 字符、`{}` → 400）。10 条非字符串负例在 `open_api_server_test.kt:410-429`，逐条可判伪（无类型门时 `"null"`/`"1"`/`"[a]"`/`"true"` 均能过 `mutationError` 落盘），并追加「拒绝后 `runtime.saved` 与 health 回读均未变」断言（`:427-437`）。未发现残缺类型或可绕过类型。
- test f0011 引入的生产 seam（本轮代码侧复核）：**可接受，无生产影响**。`LocalAgentStore.beforePersist`（`local_agent_store.kt:9-14`）默认 `null`，调用点 `:44` 是空安全调用、无其它逻辑，null 时 `updateConfig` 行为与 Round 3 版本逐句一致（`load → ensure → transform → persist`）；全仓仅 `LocalAgentStoreTest.kt:52` 以尾随 lambda 注入，其余 60+ 处构造（`src/main`、`src/debug`、测试）均为两参调用，无 BuildConfig/反射/系统属性开关可让 release 路径注入，故不会泄漏到发布路径。唯一命名细节：`beforePersist` 在 `updated == state.config`（不落盘）时也会被调用，与「落盘前」措辞略有出入，仅测试注入，无生产可观测影响，不进 finding。
- f0012（important）/f0013（minor）/f0014（minor）/f0015（minor）/f0016（minor）：**仍成立（已修状态未退化）**。本轮增量只落在 `open_api_controller.kt`、`local_agent_store.kt`、`open_api_server_test.kt`、`LocalAgentStoreTest.kt`。复检：OTA 两处仍无 `token.isEmpty()` 早退（`AgentSettingsActivity.kt:2016-2037` 仅 `currentToken()` 取值后直接 `startBundledOtaUpgrade/startOtaUpgrade`）；`hasPairedPeripheral` 三态仍在（`MainActivity.kt:961-975`）且重连只在「未连且未判已配对」时跳设置页；`updateConfig` 仍整段在 `synchronized(lock)` 内（`local_agent_store.kt:40-47`）；`unregisterNow` 仍「成功才清 listener + 单次延迟重试 + 迟到注册自撤」（`lan_discovery.kt:243-251`、`:296-321`）；`device()` 仍只在 transform 内用 `body.has(...)` + 锁内 `config.deviceName/deviceGroup` 决定字段对（`open_api_controller.kt:219-231`）。全仓 `hidToken.isBlank()/isNotEmpty()/isNotBlank()` 代码引用仍为 0。

### Findings

### t0145_code_f0018 - `PATCH /v1/settings` 的历史留存键名改为未登记键，文档参数被静默忽略

- 严重度：important
- 锚点：行为缺陷（公开契约键不一致 + 静默无效）：`PATCH /v1/settings {"history_max_age_days":7}` 返回 `200`，但 `config.historyMaxAgeDays` 保持原值；按 `ROUTE_SPECS` 与 SKILL 文档调用该参数的所有客户端都拿不到效果，且无任何错误或告警。属修复过程引入的回归（基准提交的同一行读的是 `history_max_age_days`）。
- 位置：`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:520`；对照 `:691`（GET 回读键 `history_max_age_days`）、`:811`（`ROUTE_SPECS` 参数 `history_max_age_days`）、`.repo_template/skills/omni-bot-api/SKILL.md:207`
- 问题：f0014/f0016 把 `settings()` 改写成锁内 transform 时，该行从 `body.optInt("history_max_age_days", config.historyMaxAgeDays)`（基准 `git show 464c3e6:…/open_api_controller.kt:452`）变成 `body.optInt("max_history_age_days", …)`。全仓只有这一处读 `max_history_age_days`：GET 经 `configJson` 输出的键是 `history_max_age_days`，路由表登记的参数、SKILL 文档、以及快照持久化键（`history_days`，`agent_state.kt:35/109`）都不是它，也没有别名映射。结果是「文档键 100% 无效、未登记键反而生效」，且 PATCH 响应里 `settings.history_max_age_days` 仍是旧值——客户端不做二次比对就完全察觉不到。测试侧无该参数用例（`src/app/src/test` 内无 `history_max_age_days`/`max_history_age_days` 引用），故全量用例可全绿。
- 建议：520 行恢复为 `body.optInt("history_max_age_days", config.historyMaxAgeDays)`；若确要更名，则同步改 `configJson`、`ROUTE_SPECS`、SKILL 与响应键并写迁移说明。补一条 `PATCH {"history_max_age_days":7}` → `GET` 回读 7 的断言即可防回归。

### 结论

- 前轮 finding 复核：f0017 已消除（类型门覆盖 null/数字/对象/数组/布尔，无绕过，400 发生在 transform 之前不落盘，有效字符串路径未回归）；test f0011 的 `beforePersist` seam 生产默认 null、仅测试注入、无发布路径可达；f0012/f0013/f0014/f0015/f0016 均保持已修状态，未被本轮 delta 触及。
- 本轮新发现：1 条（important 1）。
- 未进表的提示：
    - 文件过大（物理行数，非生成物）：`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt` 835 行（本 task +126，已过 important 阈值 800）、`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 2092 行（本 task +319）、`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt` 1187 行（本 task +~305，逼近测试 important 阈值 1200，建议后续按端点拆测试类）、`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 2524 行（历史巨型文件，本 task 净改动小）。建议后续拆分控制器路由层与设置页扫码/绑定子面板。
    - 圈复杂度：`device()`（一个 `when` 分支 + 类型门 forEach + transform 内两个三元式）与 `settings()` 的 transform 闭包手算 CC 均 < 10；`route()` 为表驱动单行分发，按规则排除。
    - 其它观察（不作 finding）：
        - `/v1/settings` 其它字段仍用 `optString`/`optInt` 宽松取值（非字符串会被转文本，再经枚举/范围校验返回 400），行为可接受，但与新增的 `/v1/device` 严格类型门强度不一致；建议后续统一在两端点入口做类型校验（f0018 修复时顺带评估）。
        - `saveDeviceIdentity` 仍用 `runCatching` 包住「落盘 + 刷新广播」：落盘成功而刷新抛异常时端点返回 500 与真实状态不符（重试幂等，无数据损失），Round 4 已披露，不重复计。
        - `LocalAgentStore.beforePersist` 在不落盘分支也会触发，命名略宽于实际语义；仅测试注入，可留待后续若再增产测 seam 时统一命名。
        - 真机证据（`evidence/device_verification.md` §10）与实现交叉核对一致：类型门文案 `device_name 必须是字符串` 与 `open_api_controller.kt:215` 逐字对应，各类型负例的 400 与实际实现路径吻合；但这只是佐证，不等价于独立真机复验。
        - 环境限制：review 机无可用 JDK（`/usr/bin/java` 为 stub，`java_home` 报未安装），未重跑 `:app:compileDebugKotlin`/`:app:testDebugUnitTest`；本轮结论基于相对 `464c3e63692008c32086777e5e9c2c21f22e73e1` 的完整 diff 静态复核 + JVM 用例断言文本（未执行）+ 真机证据记录。
- 总体判断：Round 4 的两项修复真实成立且未退化，本轮 delta 的类型门与并发 seam 均无缺陷；但复核 `settings()` 时发现本次重构改写的键名与公开契约（路由表 / SKILL / GET 回读）不一致，导致文档参数静默无效，属 important 回归，故本轮 FAIL。
- 系统性 follow-up：无（f0018 为一行修复，留在本 task）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`open_api_http.kt:79/273-283` 入站门禁只剩限流、无 `Authorization`/`401` 分支，`:416` 关闭即停监听；`open_api_server_test.kt` 无头/任意头矩阵与关停用例仍在，真机 §8/§9/§10 记录无头与 `Bearer garbage` 均 200。
- AC-0002：TICK-VALID，re_verified。`lan_discovery.kt:46-70/104-129` 组装 `_aiou._tcp` 与实例名/TXT，`standalone_open_api_runtime.kt:184-189/266-273` 接线启停与改名后刷新，`PATCH /v1/device` 的字段增量在锁内合并（`local_agent_store.kt:40-47`），并发下快照往返一致；类型门只拒绝非字符串值，不改合法改名/编组路径（`open_api_server_test.kt:390-437`）；`lan_discovery_test.kt:190-286` 覆盖注册/改名重注册/关闭注销/迟到发射。
- AC-0003：TICK-VALID，re_verified。`open_api_controller.kt:492-500` 严格 `is Boolean`（非布尔 → 400 且 transform 返回 null 不落盘）、审计 old/new 取自锁内值（`:539-549`）、GET 经 `configJson` 回读；关闭后密码框/支付放行由 `AtomicGuardPolicy`（`risk_guard.kt:275-281`）生效。f0018 只影响 `history_max_age_days` 参数，与本 AC 的风险开关读写/审计无关。
- AC-0004：TICK-VALID，re_verified。`risk_guard.kt:65-76/275-281` 效应动作白名单 + `snapshot == null` fail-closed + `!riskGuardEnabled` 仅保留 `snapshot.locked` 底线；`api_audit_log.kt:121-130` + `open_api_http.kt:277` 使 `POST /v1/tasks[/{id}]/stop` 在限流前短路并触发 `runtime.stopAll()`。
- AC-0005：TICK-VALID，re_verified。`ComputerControlReadiness`（`readiness_checkup.kt:604-613`）只依赖无障碍+外设，`hidTokenConfigured` 全仓零引用；`board_pairing.kt:16-57` 覆盖 MAC 大小写/分隔符/`aiou://`/非法串拒绝，`BoardCandidates`（`:61-93`）按 RSSI 降序去重且限 `AI Fei` 前缀。
- AC-0006：TICK-VALID，trust_prior。依赖 `task.md:39-41` 记录的用户批准豁免与 `evidence/device_verification.md` §2/§3/§7/§8/§9/§10 真机记录（mDNS 发现、零鉴权 health、改名后重新发现）；扫码/选板免口令绑板支线未真机完成，已由 `docs/tasks/t0154_board_passwordless_pair_device_verify/task.md:5-11` 逐条承接，reviewer 无法独立复验。

coverage = 5 / 6

verdict: FAIL

## Round 6 (2026-12-10T09:09:01+08:00)

reviewed_scope: 01286674236b9855

### 前轮 finding 复核

- f0018（important）：**已消除**。`settings()` 的 `historyMaxAgeDays` 读键已恢复为文档键（`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt:520`：`body.optInt("history_max_age_days", config.historyMaxAgeDays)`），与 `configJson`（`:691` 同名键）、`ROUTE_SPECS`（`:811` 参数表）、SKILL（`.repo_template/skills/omni-bot-api/SKILL.md:207`，经 `.agents/skills/omni-bot-api` 软链指向同一文件）及基准提交一致；全仓已无 `max_history_age_days` 生产读键（仅新用例探针与进展/证据文本）。

- **11 个文档参数逐键审计（独立复核，未采信自述）**：对 `ROUTE_SPECS` 登记的 `/v1/settings` 参数逐个核对「handler 读键 / `configJson` 输出键 / 路由表登记名 / SKILL 名称」四项，全部相同，**无剩余失配**：

    - `scope_mode` → `body.optString("scope_mode")`（`:500`）→ `scopeMode` → `configJson:683` → SKILL ✓
    - `announce_steps` → `body.optBoolean("announce_steps", …)`（`:507`）→ `announceSteps` → `configJson:684` → SKILL ✓
    - `execution_limit_mode` → `body.optString("execution_limit_mode")`（`:508`）→ `executionLimitMode` → `configJson:685` → SKILL ✓
    - `max_steps` → `body.optInt("max_steps", …)`（`:515`）→ `maxSteps` → `configJson:686` → SKILL ✓
    - `max_duration_sec` → `body.optInt("max_duration_sec", …)`（`:516`）→ `maxDurationSec` → `configJson:687` → SKILL ✓
    - `stuck_threshold` → `body.optInt("stuck_threshold", …)`（`:517`）→ `stuckThreshold` → `configJson:688` → SKILL ✓
    - `capture_short_side` → `body.optInt("capture_short_side", …)`（`:518`）→ `captureMaxShortSide` → `configJson:689` → SKILL ✓
    - `max_history` → `body.optInt("max_history", …)`（`:519`）→ `maxHistory` → `configJson:690` → SKILL ✓
    - `history_max_age_days` → `body.optInt("history_max_age_days", …)`（`:520`，本轮修复点）→ `historyMaxAgeDays` → `configJson:691` → SKILL ✓
    - `runtime_log_quota_mb` → `body.optInt("runtime_log_quota_mb", …)`（`:521`）→ `runtimeLogQuotaMb` → `configJson:692` → SKILL ✓
    - `risk_guard_enabled` → `body.opt("risk_guard_enabled") as Boolean` 严格门（`:491-497`）→ `riskGuardEnabled` → `configJson:695` → SKILL ✓

    另核对：`configJson` 中仅输出、不在 `/v1/settings` 参数表的键为 `computer_control_enabled`/`api_port`/`device_id`/`device_name`/`device_group`；与 SKILL「电脑控制开关与端口只能由手机持有人在本机设置页修改」及 `/v1/device` 承担改名/编组的分工一致，**不构成失配**。除 `history_max_age_days` 外无其它字段↔键交叉错配（逐项核对映射字段，未发现同键写错字段或异键写同字段）。

- **新用例确实从契约派生且对回归敏感**：`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt:513-567`。

    - 派生源：`:519-521` 取 `OpenApiController.ROUTE_SPECS.first { it.template == "/v1/settings" }.params`，非硬编码平行列表；`:535` `assertEquals(documented.sorted(), targets.keys.sorted())` 强制断言表与路由表一一对应（删参数、加参数都会先在此变红）。
    - 覆盖形状：`:542-555` 逐键单字段 PATCH → 校验 200 → 校验 **PATCH 响应**回读 → 校验 **GET 回读**。双向回读可同时捕获「读键错」「读到对键但写错字段」「`configJson` 输出键错」三类回归。
    - 反恒真：`:537-540` 断言派生前的初始值与目标值必须相异。逐项核对 `testAgentConfig()` 默认值：`DAILY/false/STEPS/256/300/3/720/50/30/100/true` 与目标 `DEV_TEST/true/TIME/128/600/5/900/20/7/250/false` 全不相同；目标值也均落在 `AgentConfig.validationError()` 允许区间（`max_steps` 128∈1..1024、`stuck_threshold` 5 ≤ 当前 `max_steps` 128、`capture_short_side` 900∈480..1080、`runtime_log_quota_mb` 250∈10..1000、`max_duration_sec` 600∈30..10800），故 200 断言不靠吞错通过。
    - f0018 回归探针：`:557-566` PATCH 未登记旧键 `{"max_history_age_days":3}` → 200 且 `history_max_age_days` 仍为 7。变异判定成立：把 `:520` 回退为错误键，首条 `history_max_age_days` 的 PATCH 响应回读断言（`:545-549`）即失败，无需依赖末尾探针。
    - 未引入反模式：无 `@Ignore` / 恒真断言 / mock 被测逻辑；用例走真实 `OpenApiHttpServer` + 真实 `OpenApiController`，`FakeRuntime` 只替 `OpenApiRuntime` 边界（`currentConfig`/`updateConfig` 在 `:137-150`），被测读键与 `configJson` 未被替身绕过。

- f0012 / f0013 / f0014 / f0015 / f0016 / f0017（重要或 minor，均已修）：**仍成立（未退化）**。本轮 worktree 相对 Round 5 的 mtime 增量只有 `open_api_controller.kt`（08:58）与 `open_api_server_test.kt`（08:57）+ 证据/进展文档，其余交付文件早于 Round 5 审阅；逐点复检：OTA 两处仍直接透传 `currentToken()`（`AgentSettingsActivity.kt:2030`、`:2038`），全仓 `hidToken.isBlank/isNotEmpty/isNotBlank` 代码引用 0；`MainActivity.kt:479/941/961` 的 `hasPairedPeripheral` 三态未变；`local_agent_store.kt:22-30/40-47` 同锁读-改-写未变；`lan_discovery.kt:296-312/314-321` 注销成功才清引用 + 单次重试 + 迟到注册自撤未变；`device()` 类型门（`:212-217`）与锁内字段对（`:221-231`）未变。

### Findings

本轮无新增 finding。f0018 已真修，delta 代码未见新缺陷。

### 结论

- 前轮 finding 复核：f0018 已消除（读键恢复 + 11 键四项全等 + 取自 `ROUTE_SPECS` 的全键 PATCH→GET 用例锁死 + 未登记旧键探针）；f0012/f0013/f0014/f0015/f0016/f0017 保持已修状态，未被本轮 delta 触及。
- 本轮新发现：0 条。
- 未进表的提示：
    - 文件过大（物理行数，非生成物）：`src/app/src/test/java/com/aiou/agent/api/open_api_server_test.kt` 1245 行（本 task +约 380，已越过测试源 important 阈值 1200，本轮又增 55 行，建议后续按端点拆测试类）；`src/app/src/main/java/com/aiou/agent/api/open_api_controller.kt` 835 行（本 task +126，已过 800）；`src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt` 2092 行（历史巨型文件，本 task +319）；`src/app/src/main/java/com/aiou/agent/api/lan_discovery.kt` 433 行（协议一体文件，按规则排除）；`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 2524 行（历史巨型文件，本 task 净改动小）。
    - 圈复杂度：`settings()` 的 transform 闭包手算 CC < 10（两处 `runCatching` 枚举解析 + 一次 `validationError` 早退，无嵌套分支）；新增用例为参数枚举表驱动，按规则排除；`route()` 表驱动单行分发按规则排除。
    - 其它观察（不作 finding）：
        - 未登记键静默忽略仍是公开面行为，新探针显式断言该请求返回 200。它与 f0018 属同一类可观测性缺口（错拼键、`optInt`/`optBoolean` 类型不符都以 200 静默无效），无 AC 要求且为全端点既有模式，本轮不阻塞；建议后续统一在 `/v1/settings` 入口做未知键/类型校验。
        - `open_api_server_test.kt:522-534` 的目标值表在新增参数时仍需人工补一行；因 `:535` 强校验对应关系，漏补会立刻红灯而非静默漏测，属可接受维护成本。
        - 真机证据（`evidence/device_verification.md` §11）与实现交叉核对一致：旧键 → 200 但值不变、文档键 → 7、还原后全量回读与基线一致，与 `:520`/`:691` 行为吻合；仅为佐证，不等价于独立真机复验。
        - 环境限制：review 机无可用 JDK（`/usr/bin/java` 为 stub，`~/.gradle/jdks` 仅 `CACHEDIR.TAG`），未重跑 `:app:compileDebugKotlin`/`:app:testDebugUnitTest`；本轮结论基于相对 `464c3e63692008c32086777e5e9c2c21f22e73e1` 的完整 diff 静态复核 + 用例断言文本（未执行）+ 真机证据记录。
- reviewed_scope 确认：本轮独立重算指纹为 `01286674236b9855`，与当前 worktree（含全部已暂存交付件）一致，且与上文 `reviewed_scope` 行相同。`review_code.md` 属流程文件，指纹计算经 `REVIEW_PROCESS_FILES` 排除该文件，故追加本小节不改变指纹；报告末行即本轮最新轮次，不存在「审查后又改动」。
- 总体判断：f0018 真修且由取自 `ROUTE_SPECS` 的全键 PATCH→GET 用例锁死，11 个文档参数四项键名全等、无剩余失配，f0012~f0017 已修状态未退化，AC-0006 在用户批准豁免与 `t0154` 承接下打勾成立，本轮无 critical / important，判 PASS。
- 系统性 follow-up：已有 `t0154`（`board_passwordless_pair_device_verify`）承接 AC-0006 剩余真机链路；其余无。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`open_api_http.kt:273-283` 入站门禁只剩限流、无 `Authorization`/`401` 分支，`:384-395` `apply(enabled=false)` 直接 `stop()` 清监听；`open_api_server_test.kt` 无头/任意头矩阵与关停用例未变，真机 §8/§9/§10/§11 记录无头与 `Bearer garbage` 均 200。
- AC-0002：TICK-VALID，re_verified。`lan_discovery.kt:46-70/104-129` 组装 `_aiou._tcp` 与实例名/TXT（`device_id`/`device_name`/`device_group`/`port`/`edition`/`link`/外设标识），`standalone_open_api_runtime.kt:184-189/266-273` 接线启停与改名后刷新，`PATCH /v1/device` 的字段增量在锁内合并（`local_agent_store.kt:40-47`），并发下快照往返一致；`lan_discovery_test.kt:190-286` 覆盖注册/改名重注册/关闭注销/迟到发射。
- AC-0003：TICK-VALID，re_verified。`open_api_controller.kt:491-497` 严格 `is Boolean`（非布尔 → 400 且 transform 返回 null 不落盘）、审计 old/new 取自锁内值（`:534-545`）、GET 经 `configJson`（`:682-698`）回读；关闭后密码框/支付放行由 `AtomicGuardPolicy`（`risk_guard.kt:269-279`）生效；本轮新增用例额外覆盖 `risk_guard_enabled` 的 PATCH 响应与 GET 回读一致。
- AC-0004：TICK-VALID，re_verified。`risk_guard.kt:269-279` 效应动作白名单 + `snapshot == null` fail-closed（`:275`）+ `!riskGuardEnabled` 仅保留 `snapshot.locked` 底线（`:277`）；`api_audit_log.kt:121-130` + `open_api_http.kt:277` 使 `POST /v1/tasks[/{id}]/stop` 在限流前短路（限流点在 `:278`）并触发 `runtime.stopAll()`。
- AC-0005：TICK-VALID，re_verified。`ComputerControlReadiness`（`readiness_checkup.kt:604-613`）只依赖无障碍+外设，`hidTokenConfigured` 全仓零引用（`hidToken.isBlank/isNotEmpty/isNotBlank` 亦零引用）；`board_pairing.kt:16-57` 覆盖 MAC 大小写/分隔符/`aiou://`/非法串拒绝，`BoardCandidates`（`:68-93`）按 RSSI 降序去重且限 `AI Fei` 前缀。
- AC-0006：TICK-VALID，trust_prior。依赖 `task.md:39-41` 记录的用户批准豁免与 `evidence/device_verification.md` §2/§3/§7/§8/§9/§10/§11 真机记录（mDNS 发现、零鉴权 health、改名后重新发现）；扫码/选板免口令绑板支线未真机完成，已由 `docs/tasks/t0154_board_passwordless_pair_device_verify/task.md:5-11` 逐条承接，reviewer 无法独立复验。

coverage = 5 / 6

verdict: PASS

### Round 6 收尾复核

reviewed_scope: 4145cbc55ed30159

格式化复核：本轮 worktree 变化仅为 markdown 规范化，无语义改动——`progress.md` 只删除 1 处多余空行（剥离缩进/空行后逐行比对 0 差异，AC 文本、处置表状态、证据结论均未变）；`evidence/device_verification.md` 只把 `_aiou._tcp` 转义为 `\_aiou.\_tcp`（渲染等价，且是指纹变化的唯一来源：以格式化前 blob `0fa17f2` 代回可复现 `01286674236b9855`）；`review_code.md` / `review_test.md` 只统一嵌套列表缩进 2→4 空格（剥离缩进后 0 差异）。无 src/tests 改动，Round 6 的 PASS 与 AC 复验结论不变。
