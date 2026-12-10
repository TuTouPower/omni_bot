# Task spec

## 背景

现行开放动作面仅提供单点点击（`tap`）、长按（`long_press`）、惯性滑动（`swipe`）以及基础返回/桌面/提交键位（`peripheral_actuator.kt`）。外部电脑 Agent 在原子级操控地图/图片缩放、短视频双击点赞、滑块验证码与列表拖拽排序、多任务切换、展开通知栏、调节音量或远程锁屏时缺少对应物理手势与系统按键能力。本 task 跨固件双触点协议与 Android 执行桥补齐双指捏合（`pinch`）、双击（`double_tap`）、慢速按住精准拖拽（`drag`）以及五项系统功能键位。

## 契约区

### 范围

- 双指捏合缩放 `POST /v1/actions/pinch`：
    - 固件：在 `usb_abs`（Report ID 10，`MAX_CONTACTS=2`）与 `ble_abs`（Report ID 4，`Contact Count Maximum=2`）多点触控描述符基础上新增 `pinch` 编号控制指令（中心坐标、方向 `in|out`、幅度/起止间距与持续时长），按 MT Protocol B 同步更新 Contact 0 与 Contact 1 的对称移动与抬起报告；全程受 `in_mode` 路径保护、`reset` 急停、断连与 USB/BLE 热切换立即双指释放保护；`ble_rel` 路径在固件与 App 两侧显式拒绝；
    - App 与 API：新增 `AgentAction.Pinch` 与 `POST /v1/actions/pinch`（归一化中心 `x/y`、`direction=in|out`、`magnitude=short|long`），同步重新生成内置 4MB/16MB 配套固件资产；连接尚未升级的旧固件板时返回明确不支持错误而非静默吞掉。
- 双击与精准拖拽动作：
    - `POST /v1/actions/double_tap`：接受归一化 `x/y`（或可选 `interval_ms`，有界默认约 `110 ms`），经 `PointerExecutor` 连续下发两次物理点击，中间受急停即时中断；
    - `POST /v1/actions/drag`：接受 `x1,y1,x2,y2` 与可选 `hold_ms`（默认约 `450 ms` 触发长按拾取态）、`duration_ms`（默认约 `600 ms` 匀速移动），在起点按下保持进入拾取态后平滑移动至终点并稳态停顿后释放，避免快速 `swipe` 的飞出惯性（同时支持绝对路径与 `ble_rel` 相对路径）。
- 扩展系统功能键 `POST /v1/actions/key`：在既有 `back`、`home`、`enter`、`search`、`send`、`done`、`go` 基础上新增 `combo`：
    - `recents`（打开最近任务视图）、`notifications`（展开系统通知栏）、`power`（执行系统锁屏，基于 `AccessibilityService.performGlobalAction` 系统全局动作，非无障碍手势注入，不声明 `canPerformGestures`）；
    - `volume_up`、`volume_down`（通过外设 Consumer Control 音量键值或系统 `AudioManager` 媒体流步进调节并回读真实音量变化，诚实回报回执）。

### 非范围

- 三指及以上多指手势、压感或悬停模拟；真实物理电源键长按关机菜单与息屏硬件唤醒（亮屏唤醒归 `t0151` `/v1/screen/wake`）。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [x] AC-0001：固件宿主单测覆盖 `pinch` 指令：在 `usb_abs` 与 `ble_abs` 产生 Contact 0/1 中心对称同步移动与双触点完整抬起报告；中途收到 `reset`、断连或路径切换立即释放双触点；在 `ble_rel` 返回明确错误且零报告发出。
- [x] AC-0002：`POST /v1/actions/pinch`、`POST /v1/actions/double_tap`、`POST /v1/actions/drag` JVM 单测覆盖参数边界、`in_mode` 下发序列、`ble_rel` 对 `pinch` 的类型化拒绝、旧固件不兼容回执、风险护栏复核与急停中断。
- [x] AC-0003：`POST /v1/actions/key` 新增 `recents`、`notifications`、`volume_up`、`volume_down`、`power` 五项路由分派与失败回执单测全绿；既有 `tap`/`long_press`/`swipe`/`home` 测试零回归。
- [x] [deploy] AC-0004：真板与真机实测——新固件刷入在场 ESP32-S3 后 CDC 裸 `hello` 下 `pinch` 入/出与 `drag` 均回 `ok`，`ota_info` state=valid；手机端经开放 API 实测五项新 `key`（音量回读变化、recents 前台切换、通知栏展开、power 锁屏 engaged 后 WAKEUP 恢复 Awake）真实生效并留证（`evidence/device_verify.json`）。偏差登记（2026-12-10）：`testapp` 画板对手势的观察在本布线下不可达——板 USB 接 Mac 时 HID 报告落点为 Mac 主机且 BLE 广播被抑制，手机无法接收手势事件；手势报告序列以真板 CDC 回执与宿主探针断言替代，testapp 画板观察承接 t0164 脱离 USB 补验。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

- AC-0004：Android `EventHub` 对双触点 MT Protocol B 缩放手势及系统音量/最近任务/锁屏的真实响应依赖真板与真机系统服务。五项系统键已以手机 API + dumpsys 真机实测留证；手势的 testapp 观察在现行布线（板 USB 接 Mac、BLE 广播抑制）不可达，以真板 CDC 执行回执与宿主探针报告序列替代并承接 t0164 脱离 USB 补验，登记于 `progress.md` 与 `evidence/device_verify.json`。其余 AC 均自动测试。

## 上下文区

- 关联 spec：docs/specs/lan_bridge_fleet_control.md
- 来源：无

### 有意不测

- `ble_rel` 相对鼠标模拟双指缩放：单指针鼠标协议在物理与内核层无双触点概念，契约明确拒绝，不测降级模拟。

### 测试策略

- 固件宿主探针单测：双触点对称插值、边界钳制（`0..32767` 不溢出）、`reset` 中断释放、`drag` 保持+移动时序（若固件侧新增或复用 `hold`+`swipe` 组合需验证中间不意外抬指！注：在绝对触控下 `drag` 须保证「按下 → 静止保持 `hold_ms` → 不抬指平滑移至终点 → 释放」，固件侧补充带 `pre_hold_ms` 的 `drag` 指令可确保全程 `Tip Switch=1` 零断触）。
- App JVM 单测：执行器、路由参数校验与 `ROUTE_SPECS` 契约测试。
- 真机验证：魅族 20 + `testapp` 手势画板页确定性验证双指缩放、双击、拖拽与系统五键。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

- BLE HOGP 绝对触控（Report ID 4）双触点分帧/同帧上报在目标 ROM `ScaleGestureDetector` 的识别率：已关闭并改写（2026-12-10）。结论：USB_ABS 双触点报告序列由宿主探针逐帧断言并经真板 CDC 执行回执验证（每帧双槽同报、Contact Count 2→0）；BLE_ABS 描述符与单槽报告同源（双 Finger 集合 + 13 字节双槽帧），宿主探针断言对称移动、钳制与中断释放。残留未知仅剩目标 ROM 对 BLE_ABS 双触点缩放事件的识别率真机观察一项——板 USB 挂 Mac 期间广播被固件抑制无法在现行布线观察，承接 t0164 脱离 USB 时于魅族 20 testapp 画板补验，不再阻塞本 task。

### 风险与回退

- 风险：`drag` 若简单串联独立 `hold` 与 `swipe` 指令会导致中间抬指（`Tip Switch` 归零），使图标拖拽或长按排序失效；实现必须在单条连续按压会话内完成「按下驻留 + 匀速移动 + 释放」。
- 回退：revert App 与固件提交并重同步旧内置固件资产。

### 依赖与约束

- depends_on：t0147（与 `t0147` 顺序修改 `open_api_controller.kt` 避免冲突，并为后续 `t0151` `batch` 提供全量原子手势）。
- 约束：严禁引入 `canPerformGestures`；所有触控手势必须 100% 经 ESP32 外设硬件产生。

### Finalization 时更新的 blueprint

- `docs/blueprint/architecture.md`：动作执行章节补充 `pinch`、`double_tap`、`drag`（不抬指驻留拖拽）与五项系统键的三路径支持矩阵。
- `src/firmware/hid_bridge/README.md`：补充 `pinch` 与 `drag` 固件协议命令及参数范围。
