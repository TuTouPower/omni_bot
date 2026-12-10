---
tid: "t0145"
slug: "lan_discovery_noauth_risk_api"
title: "局域网零鉴权电脑控制、mDNS 发现、设备身份编组与护栏底线收口"
kind: "entry"
created_at: "2026-12-09T23:40:45+08:00"
status: "done"
delivery_mode: "standard"
resolution: ""
branch: "t0145_lan_discovery_noauth_risk_api"
worktree: ""
review_level: "full"
review_limit: "6"
verify_limit: "6"
diff_anchor: "464c3e63692008c32086777e5e9c2c21f22e73e1"
spec_source_sha: "7f4aad826040f00fa6d517f6314f3ca6425731cf"
depends_on: "t0149"
conflicts_with: ""
note: "budget: review_limit: 5->6, verify_limit: 5->6; Round 5 审出 f0018（PATCH /v1/settings 历史留存参数键名不一致）需修复后第 6 轮复核，用户批准"
---

# Task 进展

front matter 只经 `task.py` 修改；reviewer 只写对应 `review_*.md`。

## 实施笔记

执行期记录关键步骤、决策、验证、阻塞和用户批准的新轮次上限。

创建期不预测实施步骤。只记有追溯价值的内容；无事项时写“无”。

### 关键决策

- **零鉴权落在传输层，不在路由层**：`OpenApiHttpServer` 删除 `tokenProvider` 与 `Authorization` 校验，只保留请求体上限、按来源限流与审计；急停路由由 `ApiRateLimiter.isEmergencyStopPath` 在限流前短路。`agent_config.apiToken` 字段保留但只作旧快照兼容，`ApiTokenGenerator` 与设置页 Token 入口一并删除。
- **设置变更审计**：`ApiAuditLog.appendSettingChange` 写入 `extra.change/old/new/source`，API 侧 source 为 `api:<来源IP>`，本机 UI 为 `local-ui`；审计仍不含请求体正文。
- **mDNS 组装与注册解耦**：`LanDiscoveryTxt` 纯函数 + `LanDiscoveryPublisher` 签名去重（改名/链路/分组变化才注销重注册），`NsdManagerRegistry` 投递到主线程；`OpenApiServiceHost` 收集 `StandaloneAgentHost.peripheralState` 驱动刷新。TXT 额外携带 `device_group`（批量编组需要），`device_id/name/port/edition/link/peripheral` 齐全。
- **设备身份惰性物化**：`AgentConfig` 新增 `device_id/device_name/device_group`；`LocalAgentStore.deviceConfig()` 只在身份消费点（电脑控制、mDNS、设置页保存、/v1/device）补齐并落盘，`loadConfig()` 保持纯读取，避免设置页打开即写盘与既有备份往返断言失效。默认名称「机型-短尾」由 `DeviceIdentity.defaultName` 生成，`device_id` 用 `SecureRandom` 16 字节十六进制。
- **护栏底线与开关解耦**：新增 `RiskGuard.isEffectfulAction` 与 `AtomicGuardPolicy`，`executeAtomicAction` 统一走该策略：快照为空时效应动作 fail-closed，`riskGuardEnabled=false` 时仅保留锁屏禁触控；`Wait/Home/读屏/记忆/终态` 不被误伤。
- **QR 依赖与体积**：选 `com.google.zxing:core:3.5.3`（纯 Java，无 GMS、无网络）。实测 jar `607,650 B`；`d8 --min-api 30 --release` 产出的 `classes.dex` `540,344 B`（≈0.53 MiB），无 R8 收缩时 APK 增量同量级，远低于 `t0150` 的 15 MiB 预算。相机采集复用系统 `android.hardware.Camera` 预览回调（NV21）→ `PlanarYUVLuminanceSource` → `QRCodeReader`，不引入 CameraX/ML Kit 依赖。
- **扫码与选板回退**：`QrScanActivity` 无相机权限/取消返回 `RESULT_CANCELED` + 原因；设置页 `BoardBleScanner` 短扫 6 秒、只收 `AI Fei` 前缀后紧跟非字母数字字符的广播名、按 RSSI 降序去重；`BoardPairingController` 已绑定直接建连，未绑定 `createBond()` 拉起系统弹窗并在 `BOND_BONDED` 后自动 `connectPeripheral`。空口令路径在固件 SMP 主人链路上以裸 `hello` 建连，`connectPeripheral` 不再拒绝空口令。

### Round-1 review 修复（2026-12-10）

- **免口令链路彻底去门禁**：`triggerAutoReconnectIfEligible`/`runBackgroundReconnectAttempt`/`startGoalForApi`/`restoreBleAfterWired`/`ensureLivePeripheralControl` 均不再以 `hidToken` 非空为前提；`AutoRecoveryPreferences.shouldAutoReconnectPeripheral` 删掉 token 参数。
- **目标板定向建连**：`connectPeripheral(context, token, targetAddress)` 透传到 `BleBridgeSession.connect(device)`；`BleDeviceDiscovery.resolveDevice` 只返回已绑定目标 MAC；配对广播接收器比对 `pendingBondAddress` 与 `AI Fei` 前缀，避免多板环境连错板。
- **mDNS 生命周期状态机**：`DiscoveryController` 单锁串行化 start/refresh/stop，`stopped` 标志阻断停止后的迟到刷新，重开新建 publisher；`NsdManagerRegistry` 上报 `DiscoveryState`、固定 tag 日志与单次延迟重试，设置页展示注册异常原因。
- **身份写入并发安全**：`deviceConfig()` 在同一把锁内读-改-写，仅补 identity 字段；审计改为单实例 + 按文件共享锁。
- **边界收口**：实例名按 UTF-8 字节截断；急停豁免仅 `POST` 且合法任务 id；`POST /v1/device` 死分支删除，SKILL/路由表统一 `PATCH`；删除 `API_TOKEN_MIN_LENGTH`；设置页展示身份取自已落盘快照。
- **测试加固**：身份往返改为非空真实值 + 全对象相等；候选回退精确断言；空快照矩阵补 `TapElement` 并新增动作全集对账；`isEffectfulAction` 改 fail-safe 白名单；新增 mDNS 接线与 NSD 失败用例、支付类放行与 GET 回读、就绪「就绪」分支用例。

### Round-2 review 修复（2026-12-10）

- **OTA 入口去口令前置（f0012）**：`bindOtaControls` 删除两处 `token.isEmpty()` 早退，空口令直接透传（下游 `launchReservedOtaUpgrade` 回退会话口令/裸 `hello`）；可点性只由 `renderOta` 的「外设已连接 + OTA 未在途」决定。设置页 OTA 面板内不再存在 token 提示路径。
- **MainActivity 按绑定状态判定（f0013）**：新增 `hasPairedPeripheral()`（已连接/已绑定优先，否则枚举系统 `AI Fei` 已配对设备），`reconnectPeripheralAsync` 在无已配对外设时才引导设置页，`handleSendMessageClick` 的蓝牙权限前置改按该判定；口令仅作透传参数。
- **端点级字段读-改-写（f0014）**：`LocalAgentStore.updateConfig(transform)` 在存储锁内对最新快照取 identity 后只落盘 transform 结果；`OpenApiRuntime.updateConfig` 经运行时暴露；`PATCH /v1/device` 与 `PATCH /v1/settings` 只提交字段增量（settings 的 400 校验与审计 old/new 仍在锁内候选值上完成），并发两个 PATCH 不再互相回滚。
- **mDNS 注销不再丢引用（f0015）**：`unregisterListener` 成功才清 `listener`，注册未入待注销表时 `unregisterService` 抛异常会保留引用并对同一 listener 延迟重试一次；`onServiceRegistered` 发现 `attempt != generation` 时立即撤销这条迟到注册。新增 `NsdRegistrationHost` 最小接口 + 生产适配器，使 JVM 可注入会抛异常的替身验证该窗口。
- **测试去恒真（f0008）**：就绪用例改断言 `：就绪（无障碍与外设均在位` 并显式排除 `待处理`，新增「外设未连接 → 电脑控制就绪判定：待处理 · 外设未连接」负例；旧断言 `contains("就绪")` 会被前缀「就绪判定」恒真命中。
- **sync 接线可证伪（f0009）**：`OpenApiServiceHost` 增加 `accessibilityBoundProbe` 测试 seam，新增用例经真实 `sync` 断言开启→注册、关闭→注销；变异验证（删除 `startDiscovery` 调用）该用例立即失败。
- **改测说明**：删除 `OtaSettingsUiTest.startOta button shows token error on tvOtaProgress when no token is provided`。该用例固化的是本 task 明确移除的「OTA 需先填写口令」语义（规格要求免口令链路与移除 Token 入口），属实现变更导致语义失效；由新增 `one click upgrade proceeds without hid token in passwordless session`（空口令端到端升级成功、透传空串）覆盖新语义，未就地改旧断言为新实现输出。
- **变异验证**：把 `sync` 的 `startDiscovery` 去掉、把就绪分支文案改成待处理，两条新用例均按预期变红；随后还原源码并复跑全绿。

### Round-3 review 修复（f0016）与 AC-0006 豁免（2026-12-10T08:23:28+08:00）

- **`PATCH /v1/device` 字段判定移入存储锁（f0016）**：`OpenApiRuntime.saveDeviceIdentity` 由「显式传 name/group」改为「传 transform」，端点只表达「body 里出现了哪个字段」，缺省字段取锁内最新快照；`LocalAgentStore.updateConfig` 在锁内合并后再落盘并刷新 mDNS。设备名非空/长度上界/分组控制字符校验改为对锁内候选值执行，400 分支不落盘。并发两个单字段 PATCH（改名 + 编组）不再互相回滚。
- **并发回归测试**：`OpenApiServerTest.device patch writes only supplied fields and cannot roll back a concurrent group write` 用提交窗口 hook 模拟另一请求先写分组，断言只改名的请求保留新分组（变异验证：把缺省字段改回锁外 `deviceJson()` 旧值，该用例立即变红）；`LocalAgentStoreTest.concurrent device field updates cannot roll each other back` 双线程各写单字段 50 轮，最终两者均为各自最后写入值。
- **AC-0006 豁免（用户批准 2026-12-10）**：同网 mDNS 发现、零鉴权 `/v1/health` 与 `PATCH /v1/device` 改名后重新发现均真机验证通过；扫码/选板免口令绑板支线因控制板无法独立供电恢复 BLE 广播（USB 挂载抑制广播）豁免，剩余链路（QR → `createBond` → 空口令自动建连、RSSI 列表回退、多板目标 MAC）转入 `t0154`（`board_passwordless_pair_device_verify`，draft）。

### Round-4 review 修复（f0017、f0011）（2026-12-10T08:44:10+08:00）

- **`PATCH /v1/device` 值类型门（f0017）**：`device_name`/`device_group` 出现时必须是 JSON 字符串，否则 `400 ... 必须是字符串`，transform 不执行、不落盘；与 `/v1/settings` 的 `risk_guard_enabled !is Boolean` 同强度。非空/长度上界/控制字符语义校验原样保留。新增 null/数字/对象/数组/布尔 共 10 条负例，断言 400 且 `deviceName`/`deviceGroup`、落盘快照与 `GET /v1/device` 回读均不变（变异验证：删掉类型门，`{"device_name":null}` 立即回到 200 而变红）。
- **并发回滚用例确定化（f0011）**：`LocalAgentStore` 增加 `beforePersist` 观察点（锁内、transform 之后、落盘之前；生产构造默认 `null`）。用例改用 `CyclicBarrier(2)` 在窗口内强制两线程汇合：锁生效时后到线程进不了窗口，先到者 500ms 超时后由 `BrokenBarrierException` 立即放行；锁失效时两方同时持旧快照提交。每轮写后经第二道屏障同步并断言两字段都是本轮值，4 轮逐轮断言，不再依赖「最后一轮恰好交错」。变异验证：去掉 `updateConfig` 的 `synchronized(lock)`，第 1 轮即报「编组被回滚：G0」变红；还原后复跑全绿。

### Round-5 review 修复（f0018）（2026-12-10T09:03:51+08:00）

- **键名失配修复（f0018）**：`settings()` 的 `historyMaxAgeDays` 读键由 `max_history_age_days` 改回文档键 `history_max_age_days`。此前 `PATCH /v1/settings {"history_max_age_days":7}` 返回 200 却静默无效（`configJson`/`ROUTE_SPECS`/SKILL 均为 `history_max_age_days`，且 PATCH 响应里同键仍是旧值），只有未登记的 `max_history_age_days` 生效。快照持久化键 `history_days`（`agent_state.kt:35/109`）属存储层命名，与 API 契约无关，不改。
- **全键审计**：`PATCH /v1/settings` 逐一比对 11 个文档参数（`ROUTE_SPECS` / handler 读键 / `configJson` 回读键 / SKILL 列表），修复后 1:1 一致，无其他失配；`configJson` 另有 5 个只读键 `computer_control_enabled`/`api_port`/`device_id`/`device_name`/`device_group` 按设计不可经本端点写入（前者只在本机设置页改，后者走 `PATCH /v1/device`）。
- **回归防护**：新增 `OpenApiServerTest.every documented settings parameter is writable and reads back`，参数集合直接取自 `ROUTE_SPECS`（登记与断言表必须逐一对应），逐键 PATCH 后断言 PATCH 响应与 `GET` 回读均已生效，并追加「未登记的 `max_history_age_days` 不得再生效」探针。变异验证：还原为错误键时该用例在 `history_max_age_days` 处立即变红。

### 真机证据

- 详见 `evidence/device_verification.md` 与 `evidence/device_computer_control_sheet.png`：零鉴权 health、关→端口关闭、mDNS 注册/注销、`PATCH /v1/device` 改名与广播刷新、`risk_guard_enabled` 审计、429 下 stop 仍 200。
- Round-1 复验（2026-12-10 07:24-07:28）：任意 `Authorization` 仍 200、`POST /v1/device` 405、改名后 mDNS 即时重注册（含分组）、关闭开关端口关闭且 `_aiou._tcp` 消失、重开重新广播、风险开关 GET 回读与审计、429 下仅 `POST /v1/tasks/stop` 豁免（`GET`/非法 id 仍 429）；复验后设备名/分组已还原为 `MEIZU20-96E3` / 空串，电脑控制保持原开启状态。
- 豁免（2026-12-10 用户批准）：扫码/选板免口令绑定板支线（板插在 Mac 上，USB 挂载抑制 BLE 广播，无法独立供电恢复广播）未真机验证；AC-0006 已按「mDNS 发现 + 零鉴权 health + 远程改名实测」打勾并记录该豁免，剩余链路转入 `t0154`。
- Round-2 复验（2026-12-10 07:54-07:58，同机 `install -r`）：无头/垃圾 Bearer/空 Authorization 均 200；`PATCH /v1/device` 改名为 `#01号机`/`A组` 后 health 与 mDNS 探针即时更新，6 秒后旧实例消失；mDNS 开关往返（关→`nc` 退出 1 且探针 `NO_SERVICE`，开→端口恢复 + `_aiou._tcp` 重现）；风险开关 `true→false→400→true` 回读一致且审计含两条 old/new；140 次 health 后 `health=429`、`POST /v1/tasks/stop` 200、`GET /v1/tasks/api-1/stop` 429、`POST /v1/tasks/-bad/stop` 429、合法未知 id 404。验证后设备名/分组已还原 `MEIZU20-96E3`/空串，电脑控制保持原开启。OTA 口令前置：安装包 dex 内已无「请先填写外设鉴权口令」字符串，OTA 面板按钮仅按「外设未连接」禁用（`enabled=false`），连接板可点；因无已绑板无法在真机点进升级，空口令端到端升级由 JVM 用例证明。
- Round-3 复验（2026-12-10 08:22-08:24，同机 `install -r`）：Q1 连续两次单字段 PATCH —— `{"device_name":"#01号机"}` → 200、`{"device_group":"A组"}` → 200，`/v1/health` 回读 `#01号机` + `A组` 同时保留；空名称 → 400「device_name 不能为空」、超长分组 → 400「device_group 不得超过 32 个字符」且回读不变；mDNS 探针即时 `instance=#01号机._aiou._tcp.local`、`txt.device_group=A组`。无头与 `Bearer garbage` health 均 200。复验后 PATCH 还原 `MEIZU20-96E3`/空串，探针新实例恢复、旧实例仅剩 TTL 缓存项；未改动蓝牙、输入法、账号与用户设置。
- Round-4 复验（2026-12-10 08:39-08:41，同机 `install -r`）：旧包 `{"device_name":null}` → 200 且 `device_name` 落成字符串 `"null"`（缺陷复现，随后立即 PATCH 还原）；新包 `null`/对象/数字/布尔/`device_group:null` 全部 `400 ... 必须是字符串`，health 回读仍为 `MEIZU20-96E3`/空串；`{"device_name":"#01号机"}` 与 `{"device_group":"A组"}` 均 200，`dns-sd` 探针实例名即时变为 `#01号机`、TXT 含 `device_group=A组`。验证后 PATCH 还原 `MEIZU20-96E3`/空串，探针新实例恢复；未改动蓝牙、输入法、账号与用户设置。
- 2026-12-10T08:56:25+08:00 | budget: review_limit: 5->6, verify_limit: 5->6; Round 5 审出 f0018（PATCH /v1/settings 历史留存参数键名不一致）需修复后第 6 轮复核，用户批准

## Review 处置

每个结构化 finding 一行。`已修` 表示本 task 已修复；`遗留` 必须指向 follow-up tid（`tNNNN`）；`撤回` 必须写清理由。critical/important 未解决时不得 PASS。每轮写一张独立表；同一 finding 可在后续轮的表里再次记账（以最后一轮状态为准），但同一张表内同一 finding 只写一行。

### Round 1 (2026-12-10T07:09:47+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0145_code_f0001|important|已修|自动回连、后台重试、任务启动前连接与 USB→BLE 回退全部去掉「口令非空」前置；`shouldAutoReconnectPeripheral` 删掉 token 参数，只按已绑定与用户偏好判定，空口令链路同样可自愈。|standalone_agent_host.kt:1524/1584/1847/528; seamless_recovery.kt:57|
|t0145_code_f0002|important|已修|`connectPeripheral` 增加显式 `targetAddress` 并透传到 `BleBridgeSession.connect(device)`，目标板未解析到即失败而非退回「上次/首个」；配对广播接收器只接受本次请求 MAC 且校验 `AI Fei` 前缀。|standalone_agent_host.kt:528/593; ble_gatt_transport.kt:102; AgentSettingsActivity.kt:204-214/1042|
|t0145_code_f0003|important|已修|新增 `DiscoveryController`：start/refresh/stop 共用一把锁，停止先置 `stopped` 再注销，迟到刷新/状态发射直接返回，scope 一并取消；重开总新建 publisher，旧实例已注销丢弃。|lan_discovery.kt:304; standalone_open_api_runtime.kt:226|
|t0145_code_f0004|important|已修|`NsdManagerRegistry` 四个回调全部落地：注册成功/失败/注销失败写固定 tag `AiOuLanDiscovery` 日志，失败回写 `DiscoveryState` 并延迟重试一次；设置页在监听中展示「mDNS 广播异常（原因）」。|lan_discovery.kt:144/152; AgentSettingsActivity.kt:951|
|t0145_code_f0005|important|已修|`deviceConfig()` 改为同一把锁内读-改-写，仅替换 identity 字段，不再用锁外旧快照整份覆盖 `config`，并发 `saveConfig` 不会被回滚。|local_agent_store.kt:22|
|t0145_code_f0006|minor|已修|实例名按 UTF-8 字节截断到 63 字节、TXT 值 255 字节，截断按码点回退；`device_group` 与名称同样拒绝控制字符。|lan_discovery.kt:55/73; device_identity.kt:56|
|t0145_code_f0007|minor|已修|急停豁免要求 `POST` 且 `{id}` 匹配 `[A-Za-z0-9][A-Za-z0-9._-]{0,127}`；`GET` 与非法 id 仍受限流（真机 429 复验）。|api_audit_log.kt:121; open_api_http.kt:276|
|t0145_code_f0008|minor|已修|删除 `device()` 的 `POST` 死分支，路由表与 SKILL 表格统一为仅 `PATCH`；新增 `POST /v1/device → 405` 断言。|open_api_controller.kt:205; SKILL.md:198|
|t0145_code_f0009|minor|已修|删除无引用常量 `API_TOKEN_MIN_LENGTH`。|agent_config.kt|
|t0145_code_f0010|minor|已修|设置页展示身份改走 `store.deviceConfig()`（首见物化并固定），重绘不再生成新的随机短尾，且与最终落盘一致。|AgentSettingsActivity.kt:903|
|t0145_code_f0011|minor|已修|`OpenApiServerManager` 注入同一 `auditLog` 实例，`auditRiskGuardChange` 复用该实例；`ApiAuditLog` 另按文件绝对路径共享锁，跨实例写入与轮转互斥。|standalone_open_api_runtime.kt:289; api_audit_log.kt:17|
|t0145_test_f0001|important|已修|快照/备份用例先物化非空 `device_id`/`device_name` 再断言真实值往返；删除空串相等断言，删除字段会直接失败。|open_api_risk_config_test.kt:38; open_api_settings_ui_test.kt:238|
|t0145_test_f0002|important|已修|回退用例改为精确断言空结果文案 `未发现 AI Fei 设备：`，并显式断言不得停留在「正在扫描」初始提示；用例名与行为一致。|open_api_settings_ui_test.kt:117|
|t0145_test_f0003|minor|已修|恢复 `assertEquals(config, loadConfig())` 全对象快照相等，另保留 `apiToken`/身份字段细项断言。|open_api_risk_config_test.kt:49|
|t0145_test_f0004|minor|已修|空快照矩阵补 `TapElement`；生产 `isEffectfulAction` 改为 fail-safe 白名单（未列出即按效应动作）；新增动作全集对账用例，新增 sealed 子类未归类即失败。|atomic_guard_policy_test.kt:14/125; risk_guard.kt:65|
|t0145_test_f0005|minor|已修|新增 `DiscoveryController` 生命周期用例（开启注册、改名重注册、关闭注销、停止后迟到刷新不重注册）与生产接线用例（runtime `saveDeviceIdentity` → 广播重注册 → `stop` 注销），并补 NSD 失败上报/单次重试用例。|lan_discovery_test.kt:190/209/245|
|t0145_test_f0006|minor|已修|risk off 放行用例补支付类标签 `确认支付`；HTTP 用例改回 true 后追加 `GET /v1/settings` 回读 `true`。|atomic_guard_policy_test.kt:67; open_api_server_test.kt:411|
|t0145_test_f0007|minor|已修|就绪用例去掉恒真配置断言，直接断言 `ComputerControlReadiness`；新增设置页真实 store（空口令/零 VLM/外设已连/无障碍就绪）显示「就绪」分支用例。|ReadinessCheckupTest.kt:967; open_api_settings_ui_test.kt:264|

### Round 2 (2026-12-10T07:36-07:40+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0145_code_f0012|important|已修|OTA 两处按钮删除 `token.isEmpty()` 早退，空口令直接透传；可点性只由「外设已连接 + OTA 未在途」决定，安装包内已无「请先填写外设鉴权口令」字符串；新增空口令一键升级端到端用例。|AgentSettingsActivity.kt:2016-2043; OtaSettingsUiTest.kt:577|
|t0145_code_f0013|minor|已修|新增 `hasPairedPeripheral()`（已连/已绑定，否则枚举系统 `AI Fei` 已配对设备），重连与蓝牙权限前置改按该判定，口令只作透传参数；新增免口令 + 已绑板重连透传空串用例。|MainActivity.kt:479-480/941/960; ReadinessCheckupTest.kt:307|
|t0145_code_f0014|minor|已修|`LocalAgentStore.updateConfig` 在存储锁内对最新快照读-改-写，只落盘 transform 结果；`/v1/device` 与 `/v1/settings` 只提交字段增量（400 校验与审计 old/new 用锁内候选值），并发 PATCH 不再互相回滚。|local_agent_store.kt:35; open_api_runtime.kt:64; standalone_open_api_runtime.kt:170/188; open_api_controller.kt:474-532|
|t0145_code_f0015|minor|已修|注销成功才清 `listener`，`unregisterService` 抛异常时保留引用并对同一 listener 延迟重试一次；`onServiceRegistered` 对 `attempt != generation` 的迟到注册立即撤销；新增 `NsdRegistrationHost` seam 与对应用例。|lan_discovery.kt:241/296-321; lan_discovery_test.kt:298|
|t0145_test_f0008|important|已修|就绪断言改为 `：就绪（无障碍与外设均在位` 且 `assertFalse(待处理)`，另加「外设未连接 → 待处理 · 外设未连接」负例；旧 `contains("就绪")` 恒真已消除（变异验证：改文案即红）。|open_api_settings_ui_test.kt:284-320|
|t0145_test_f0009|minor|已修|`OpenApiServiceHost` 增加 `accessibilityBoundProbe` seam；新增经真实 `sync` 的用例断言开启→注册一次、关闭→注销；变异验证删除 `startDiscovery` 该用例即红。|lan_discovery_test.kt:272; standalone_open_api_runtime.kt:229-231|

### Round 3 (2026-12-10T08:11:11+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0145_code_f0016|minor|已修|`saveDeviceIdentity` 改为接收 transform，端点只判断 body 出现哪些字段，缺省字段在存储锁内取最新快照；校验对锁内候选值执行，成功后才刷新 mDNS。并发单字段改名/编组不再互相回滚；新增并发回归用例并做变异验证。|open_api_controller.kt:202-222; open_api_runtime.kt:70; standalone_open_api_runtime.kt:184; open_api_server_test.kt; LocalAgentStoreTest.kt|

### Round 4 (2026-12-10T08:44:10+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0145_code_f0017|minor|已修|`PATCH /v1/device` 对 `device_name`/`device_group` 增加 JSON 类型门：字段出现时必须 `is String`，否则 400 且 transform 不执行、不落盘，与 `/v1/settings` 的非布尔 400 同强度；空值/长度/控制字符语义校验保留。新增 null/数字/对象/数组/布尔 10 条负例断言 400 且原值不变（变异验证：删类型门后 `{"device_name":null}` 变 200 即红）。|open_api_controller.kt:210-217; open_api_server_test.kt:409-432|
|t0145_test_f0011|minor|已修|并发回滚用例改用 `beforePersist` 观察点 + `CyclicBarrier(2)`：锁内窗口强制两线程汇合，锁生效时超时/破损屏障立即放行，锁失效时两方同时持旧快照提交；每轮屏障同步后逐轮断言两字段均为本轮值，不再依赖末轮交错。变异验证：去掉 `updateConfig` 的 `synchronized(lock)` 第 1 轮即红，还原后全绿。|local_agent_store.kt:12-17/44; LocalAgentStoreTest.kt:46-108|

### Round 5 (2026-12-10T09:03:51+08:00)

|finding_id|severity|status|rationale|fix_ref|
|---|---|---|---|---|
|t0145_code_f0018|important|已修|`PATCH /v1/settings` 的 `historyMaxAgeDays` 读键恢复为文档键 `history_max_age_days`，与 `configJson`（`:691`）、`ROUTE_SPECS`（`:811`）、SKILL（`:207`）及基准提交一致；未登记的 `max_history_age_days` 不再生效。新增取自 `ROUTE_SPECS` 的全键「PATCH → GET 回读」用例，并附未登记键无效探针（变异验证：还原错误键即红）。|open_api_controller.kt:520; open_api_server_test.kt|

## 收尾报告

### 验收与验证

- task：[`task.md`](task.md)
- 结果：全部满足（AC-0001~AC-0006 已勾选；AC-0006 的扫码/选板免口令绑板支线经用户批准豁免，剩余真机链路转入 `t0154`）
- 测试：`pytest tests/unit -q` 459 passed；`:app:testDebugUnitTest` 620 passed / 0 failed / 0 skipped（Round 5 新增 1 条全键 PATCH→GET 回读用例）；`:app:lintDebug` 通过；`pytest .repo_template/tests -q -m contract` 416 passed / 1 skipped；`git diff --check` 通过；`preflight --require-verified --owner-id ses_da44013e3ffeDXBBSwCJef0bpw` PASS（仅 t0154 旁支草稿目录告警）；`:app:assembleDebug` 通过并 `install -r` 成功。
- 黑盒：真机魅族 20（192.168.31.78:38643）+ 同网 Mac 验证零鉴权 health（含任意 Authorization）、关闭即停监听、`_aiou._tcp` 注册/注销、改名后广播刷新、风险开关 GET 回读与审计、429 下仅 `POST` 急停 200（`GET`/非法 id 仍 429）、`POST /v1/device` 405、OTA 面板无口令前置（安装包无该提示串、按钮仅受外设连接门禁）、连续单字段 PATCH（先改名后编组）两者均保留且 mDNS 即时刷新、`PATCH /v1/device` 非字符串值（`null`/对象/数字/布尔）全部 400 且回读不变、`history_max_age_days` PATCH→GET 回读生效而旧键 `max_history_age_days` 不再生效（见 `evidence/`）；扫码/选板绑板真机链路经用户批准豁免（板无法独立供电，USB 挂载抑制广播），转入 `t0154`。
- review：Round 1 FAIL（code 11 条、test 7 条）已修复；Round 2 FAIL（code f0012~f0015、test f0008~f0009 共 6 条）已修复并复验（含变异验证）；Round 3 FAIL（code f0016 1 条 minor）已修复并复验；Round 4 PASS（code f0017、test f0011 两条 minor 已修复，含类型门负例与确定性并发用例及两次变异验证）；Round 5 FAIL（code f0018 1 条 important）已修复并真机复验，待第 6 轮复核。
- AC 判定：AC-0001~AC-0006 已勾选；AC-0006 的扫码/选板免口令绑板支线按用户批准（2026-12-10）豁免，剩余真机链路转入 `t0154`。

### 结果摘要

- 已实现「电脑控制」零鉴权局域网 API、mDNS 发现、设备身份编组、风险开关双端可控与两条安全底线（空快照 fail-closed、锁屏禁触控解耦）、免口令扫码/选板绑板与 S 级限流急停豁免。
- 真机 AC-0006 的 mDNS 发现、零鉴权 health 与远程改名已实测；扫码/选板免口令绑板支线因板无法独立供电（USB 挂载抑制 BLE 广播）经用户批准豁免，剩余链路转入 `t0154`（`board_passwordless_pair_device_verify`，draft）。

### 长期文档闭环

在 active spec 的 front matter `tasks` 清单中登记当前 tid（`task.py specs --json`）；无长期 spec 变更时写 `- specs_index: not_applicable: 具体原因`。正式 spike 须有 report、现存 finding、采纳结论、后续 tid 或无需后续理由；finish 会检查这些引用。

- specs_index: `docs/specs/lan_bridge_fleet_control.md` 的 `tasks` 已含 `t0145`，本轮无需改动 front matter。
- decision：新增 `docs/blueprint/decisions/20261210_lan_noauth_discovery.md`，取代 `20261209_open_api_listen_surface.md` 的 Token 条款。
- blueprint/guides：已更新 `docs/blueprint/architecture.md`、`docs/blueprint/testing.md`、`docs/guides/open_api.md` 与 `.agents/skills/omni-bot-api/SKILL.md`。
