# Task spec

## 背景

现行开放 API 采用「手动抄写手机 IP + Bearer Token 唯一凭据 + 风险拦截仅限手机设置页修改 + 就绪体检强校验端侧 VLM 模型与手工 `hidToken`」设计（`docs/blueprint/decisions/20261209_open_api_listen_surface.md`），不满足局域网多设备即开即控架构：外部电脑 Agent 需要在局域网零配置自动发现 10～20 台手机、远程批量设置设备名称与分组编号、按需读写 `risk_guard_enabled` 开关；手机端也需要免口令 App 内扫码一键触发系统蓝牙配对。同时，去鉴权后必须收口评审识别的三项安全底线（无障碍快照为空时原子动作 fail-closed、系统锁屏底线与风险开关解耦、急停豁免入站限流）。

## 契约区

### 范围

- 「电脑控制」开关与局域网零鉴权 HTTP：开放 API 开关升级为「电脑控制」（默认关闭，关闭即不监听端口）；开启后局域网 HTTP 请求不再校验 `Authorization` 头（无头或任意头均放行），保留单机执行互斥（`409 BUSY`）、请求体上限、按来源限流与不含请求体正文的 `audit.jsonl` 审计日志；从主设置流移除 Token 生成/复制/轮换入口（配置字段仅作旧快照兼容读取）。
- 局域网 mDNS 服务广播：电脑控制开启期间经 `NsdManager` 注册 `_aiou._tcp` 服务，实例名跟随 `device_name`；TXT 记录包含 `device_id`、`port`、`edition`、`link`（`usb_cdc` / `ble_gatt` / `none`）及外设标识（已连/已绑板广播名或 MAC，未绑为 `none`）；设备改名、外设链路状态变化或关闭监听时同步刷新或注销服务。
- 持久设备身份与远程批量命名编组：`AgentConfig` 新增持久 `device_id`（首次生成后随加密快照与备份往返，旧快照升级惰性补齐）、`device_name`（默认机型+短尾）与 `device_group`（默认空字符串）；`GET /v1/health` 返回 `device_id`、`device_name`、`device_group`、`edition`、`busy` 与外设链路概要；新增 `PATCH /v1/device` 允许远程修改 `device_name` 与 `device_group`（校验非空名称与长度上界），立即落盘并更新 mDNS 广播。
- 风险拦截 API 读写与护栏/急停底线收口：
    - `PATCH /v1/settings` 新增布尔字段 `risk_guard_enabled` 写入并记录审计日志（来源、旧值→新值），`GET /v1/settings` 回读一致；
    - 护栏 fail-closed 收口（`review_20261209_231201` A1）：无障碍观察快照为空时拒绝执行除 `Wait`/`Home`/释放外的效应动作；系统锁屏禁触控底线与 `riskGuardEnabled` 解耦（关闭风险拦截后锁屏态依然硬拒绝触控/输入）；
    - 急停豁免限流（`review_20261209_231201` A5）：`/v1/tasks/stop` 与 `/v1/tasks/{id}/stop` 豁免入站 `429` 限流，确保高频调用下急停永远可达。
- 免口令 App 内扫码一键配对与尾号列表选板：彻底移除 `ReadinessDiagnostics` 与连接链路中的 `hidTokenConfigured` 拦截项，电脑控制就绪判定不再因未配置端侧 VLM 阻断；新增内置相机扫码解析板面蓝牙 MAC（兼容明文 MAC 或 `aiou://` 参数格式）并直接调用 `BluetoothDevice.createBond()` 在当前界面拉起系统配对弹窗、配对成功后自动建连控制通道；扫码取消或无相机权限时提供按 RSSI 信号强度降序排列的 `AI Fei-*` 候选列表选板配对。

### 非范围

- TLS、公网穿透、云端中继或连接配对码机制。
- Gradle `bridge` / `standalone` 双变体资产剥离与专属受控首屏重构（归 `t0150`）。
- 外部电脑端 Skill 文档与跨平台发现脚本（归 `t0146`）。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [x] AC-0001：电脑控制开启时，无 `Authorization` 头调用 `/v1/health`、`/v1/observation`、原子动作与 `/v1/settings` 均正常响应且不返回 `401`；关闭开关后监听立即停止。
- [x] AC-0002：mDNS 广播组装与生命周期单测覆盖：开启期间注册 `_aiou._tcp`，实例名等于 `device_name`，TXT 含 `device_id`、`port`、`edition`、`link` 与外设标识；经 `PATCH /v1/device` 修改 `device_name` / `device_group` 后快照往返一致且触发 mDNS 重注册；关闭监听后注销广播。
- [x] AC-0003：`PATCH /v1/settings {"risk_guard_enabled": false}` 后 GET 回读为 `false` 且密码框/支付类原子动作放行，改回 `true` 后恢复拦截，两次变更均写入审计日志（含新旧值）；非布尔输入返回 `400` 且原值不变。
- [x] AC-0004：底线回归单测覆盖：(1) `risk_guard_enabled=false` 时锁屏快照下原子点击/输入仍被硬拒绝；(2) 无障碍服务或快照为 `null` 时原子点击/输入被 fail-closed 拒绝（不再跳过护栏直发外设）；(3) 同一来源触发 `429` 限流期间调用 `POST /v1/tasks/stop` 仍返回 `200` 并触发外设释放。
- [x] AC-0005：免口令与绑板单测覆盖：空 `hidToken` 与零 VLM 配置下外设已连且无障碍就绪时电脑控制判定为就绪；QR 载荷解析支持标准大小写分隔 MAC 并拒绝非法字符串；RSSI 候选列表按信号由强到弱排序且仅收录 `AI Fei` 前缀设备。
- [x] [deploy] AC-0006：真机开启电脑控制并经扫码（或列表选尾号）免口令连上预刷板后，同局域网电脑可发现 `_aiou._tcp` 服务、无鉴权读取 `/v1/health` 并经 `PATCH /v1/device` 将手机改名为 `#01号机` 后重新发现生效。
    - 真机验证（2026-12-10，魅族 20）：mDNS `_aiou._tcp` 发现、零鉴权 `/v1/health` 与 `PATCH /v1/device` 改名后重新发现均实测通过（`evidence/device_verification.md`）。
    - 豁免：扫码/选板免口令绑板支线（QR → `createBond` → 空口令自动建连、RSSI 列表回退、多板目标 MAC）经用户批准豁免——控制板无法独立供电以恢复 BLE 广播（板 USB 挂在 Mac 上，挂载即抑制广播），该链路未实机验证，转入 `t0154`（`board_passwordless_pair_device_verify`）。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

- AC-0006：依赖真机相机/蓝牙配对弹窗、Android `NsdManager` 组播广播与同网电脑联调，不可在 JVM 自动测试；以真机发现输出、改名回读与配对录屏/截图留证替代，登记于 `progress.md`。mDNS 发现、零鉴权 health 与远程改名已实测；扫码/选板免口令绑板支线经用户批准豁免（板无法独立供电恢复广播），剩余链路转入 `t0154`。其余 AC 均通过 JVM 单测自动验证。

## 上下文区

- 关联 spec：docs/specs/lan_bridge_fleet_control.md
- 来源：review_20261209_231201（吸收 A1 护栏 fail-closed 与锁屏解耦、A5 急停豁免入站限流、D3 局域网无鉴权裁决）

### 有意不测

- 跨子网/企业路由器屏蔽组播时的纯 mDNS 互通：组播受网段边界限制，客户端侧同网段 `/24` HTTP 并发探活兜底归 `t0146` 实现与测试。

### 测试策略

- JVM 单测：无鉴权请求矩阵、`PATCH /v1/device` 与快照升级兼容往返、`risk_guard_enabled` 读写与审计、锁屏/空快照 fail-closed 门禁、限流耗尽下 `stop` 豁免、QR MAC 解析与 RSSI 排序、mDNS TXT 构造与注册回调 seam 测试。
- 真机联调：魅族 20 + 同网电脑实测扫码免口令配对、mDNS 发现与远程改名。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

- Android 原生相机扫码依赖选型：已核实并采纳 `com.google.zxing:core:3.5.3`（纯 Java，零 GMS、零网络、无模型资产）。体积实测：jar `607,650 B`；`d8 --min-api 30 --release` 产出 `classes.dex` `540,344 B`（≈0.53 MiB），已随 `:app:assembleDebug` 打包进 `classes.dex`，远低于 `t0150` 的 15 MiB 预算。相机采集复用系统 `android.hardware.Camera` 预览回调（NV21 → `PlanarYUVLuminanceSource`），不引入 CameraX/ML Kit。扫码延迟需真机相机对准实物二维码实测；本轮控制板插在 Mac 上（USB 挂载抑制 BLE 广播）无法完成该链路，经用户批准豁免并转入 `t0154`，不虚构实测值。

### 风险与回退

- 风险：零鉴权下同局域网任意主机均可调用开放接口并修改 `risk_guard_enabled`；此为明确架构决策，须新建 `docs/blueprint/decisions/<date>_lan_noauth_discovery.md` 取代 `20261209_open_api_listen_surface.md` 的 Token 条款，并以默认关闭监听、锁屏/硬急停底线与全请求审计作为边界控制。
- 回退：revert 本提交即可恢复 Bearer Token 校验与旧设置行为；快照新增字段向后兼容可安全忽略。

### 依赖与约束

- depends_on：t0149（依赖 `t0144` 唯一板名/免口令握手及 `t0149` 的 `usb_cdc`/`ble_gatt` 链路状态字段，使 `/v1/health` 与 mDNS `link` TXT 一次到位）。
- 约束：严禁因新增扫码组件引入 Google Play Services / GMS 强依赖（国产无 GMS 二手真机必须 100% 离线可用）。

### Finalization 时更新的 blueprint

- `docs/blueprint/decisions/<date>_lan_noauth_discovery.md`：记录局域网零鉴权发现、风险开关双端可控及 fail-closed 底线决策，标注取代 `20261209_open_api_listen_surface.md` 中 Token 鉴权条款。
- `docs/blueprint/architecture.md`：更新开放 API 鉴权/发现模型、设备身份与免口令绑板链路。
- `docs/guides/open_api.md`：更新为零鉴权电脑控制开启、发现与风险边界指南。
