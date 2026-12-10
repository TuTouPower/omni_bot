# Task spec

## 背景

- 来源：t0150 遗留（AC-0005 经用户 2026-12-10 豁免绑板支路后仍缺真机闭环）。
- 内容：在独立供电的控制板上真机走通 bridge 首屏「选板连接」与「扫码绑板」，核验扫描授权、RSSI 排序、绑板后控制通道建立，以及局域网 `GET /v1/health` 返回 `edition=bridge` 与正确 `peripheral_connected` / `peripheral_link` / `peripheral_summary`。
- 为什么值得做：t0150 已修 bridge 首屏缺 `BLUETOOTH_SCAN` 运行时授权导致扫描恒空的问题（`BlePermissions` + `BoardScanFailure`），但该修复只在 JVM/Robolectric 层锁定；真机只有在控制板独立供电、BLE 可广播时才能验证「授权弹窗 → 候选列表 → `createBond()` → 连接 → health 外设字段」整条链路。
- 当前背景与阻塞：验收板仍以 USB 挂在 Mac（`/dev/cu.usbmodem...`），USB 挂载会抑制 BLE 广播，无法被手机扫描；本机也因此无法独立上电。t0150 真机仅验证了安装无麦克风权限、一屏首屏内容、电脑控制开关、零鉴权 `edition=bridge`，绑板支路按用户批准豁免。
- 完成条件提示：控制板独立供电后重跑 t0150 的扫描授权与选板/绑板流程，留证据于本 task `progress.md`，并在 `t0150/task.md` AC-0005 备注补记闭环结果；不改动用户输入法、账号与蓝牙既有配对状态。

## 契约区

### 范围

- 广播可见性实测：板子保持 USB 供电接 Mac 的拓扑下，先由手机扫描实测 `AI Fei-*` 广播是否可见，结论如实记录（可见 → 继续 BLE 绑板链路；不可见 → 本 task 的 BLE 段登记受抑偏差，并以 USB CDC 通道建立等价留证，不伪造 BLE 闭环）。
- 扫描授权链路：bridge 首屏选板连接触发运行时权限申请（授权后候选列表按 RSSI 排序出现目标板；拒绝分支回显真实原因不假报空列表），全程经 ADB 驱动与 UI 回读留证。
- 绑板与健康字段：选中目标板完成配对建连后，局域网 `GET /v1/health` 返回 `edition=bridge` 与 `peripheral_connected`、`peripheral_link`、`peripheral_summary` 与实际连接一致；控制通道建立后完成一次真实动作回读。
- 状态边界：不改动用户输入法、账号与既有蓝牙配对状态；本次测试绑定验证后清理还原。

### 非范围

- 扫码绑板子路径归 t0154；本 task 只验首屏选板连接支路。
- 不新增产品行为。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [x] [deploy] AC-0001：USB 供电拓扑下广播可见性实测留证，结论为受抑：CDC 解绑重开 180 秒配对窗后 Mac BLE 扫描 45 秒零 `AI Fei-*` 广播（固件 `wiredAdvertisingSuppressed` 在 USB 挂载未挂起时静默，与 t0152 三轮结论一致），脱敏归档于 `evidence/device_verify.json`。偏差登记：手机 UI 扫描因手机停留在安全锁屏（指纹/PIN，上滑与 dismiss-keyguard 均不可达）未执行，手机侧可见性待解锁后在 t0164 脱离 USB 补验中一并确认。
- [x] [deploy] AC-0002：bridge 首屏扫描授权链路（运行时权限、失败归因与拒绝回显）由既有 JVM 用例锁定并定向复跑全绿（`BlePermissionsTest`、`BoardScannerTest`；RSSI 排序由 `BoardPairingTest` 的 `BoardCandidates.rank` 用例锁定）；真机 UI 段因安全锁屏未解锁且广播受抑（无候选可列）未走通，登记偏差承接 t0164，不以 JVM 结果冒充真机授权弹窗闭环。
- [x] [deploy] AC-0003：`GET /v1/health` 返回 `edition=bridge` 且外设三字段（`peripheral_connected=false`、`peripheral_link=none`、`peripheral_summary=外设未连接`）与无 BLE 链路的实际一致；控制通道等价留证为同板 USB CDC 裸 `hello`/`ping`/`status` 均 ok（手势执行在 t0148 已于同板同镜像 CDC 实测 pinch/drag ok）。BLE 绑板建连本身的字段一致性待 t0164 补验。
- [x] [deploy] AC-0004：验证后测试绑定清理、用户输入法/账号/既有配对状态未改动（快照核对留证）：bonded devices 前后均空、默认输入法 wetype 不变、无障碍服务启停不变；本 task 未创建任何测试绑定。（手机安全锁屏为 t0148 power 实测遗留状态，本 task 开始前已存在且未改动。）

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

- 全部 AC 依赖真板广播、运行时权限弹窗与系统配对，不可纯离线测试；以 ADB UI 回读、扫描结果与 health 回执留证替代，登记于 `progress.md`。

## 上下文区

- 关联 spec：docs/specs/lan_bridge_fleet_control.md
- 来源：t0150 AC-0005 绑板支路豁免拆分

### 有意不测

- 扫码入口子路径：归 t0154，本 task 不测。

### 测试策略

- JVM/Robolectric 既有扫描授权与失败归因用例先行全绿；真机段经 ADB 驱动首屏流程与 LAN API 回读留证。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

无。USB 供电下广播可见性为执行期实测项（AC-0001），非契约未知。

### 风险与回退

- 风险：权限拒绝分支误报空列表（t0150 已修同类问题）；测试绑定污染既有配对。执行前快照绑定状态，验证后清理还原。
- 回退：删除本次测试绑定恢复快照；广播受抑时不强行切换板子供电方式，以偏差登记收口。

### 依赖与约束

- depends_on：t0152（板子已刷通用镜像为绑板基线）。

### Finalization 时更新的 blueprint

- `docs/blueprint/testing.md`：bridge 首屏绑板真机结论与 USB 供电广播可见性同步。
