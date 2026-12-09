# Task spec

## 背景

开放动作面当前只有单点类手势（tap/long_press/swipe）与返回/回桌面及提交类键位（`peripheral_actuator.kt` handleKey 仅 back/home/enter 类）。电脑 Agent 原子操控地图、图片等双指场景时无捏合可用；多任务切换、音量、锁屏也无键位。用户定版要求全部开放。本 task 补捏合手势（跨固件双触点协议）与新键位（最近任务/通知、音量增减、电源键语义），沿用既有三路径（usb_abs/ble_abs/ble_rel）保护与急停可中断约束；ble_rel 相对鼠标无双触点，捏合在该路径显式拒绝并回类型化错误。

## 契约区

### 范围

- 固件：双模 HID 在既有双触点报告基础上增加捏合序列—两触点以中心对称方式同帧移动（放大：间距增大；缩小：间距减小），全程受 `in_mode` 路径保护与 reset/断连/热切换中断释放约束；私有控制协议新增编号 pinch 指令，参数为归一化中心、方向与幅度档。
- App：新增 `AgentAction.Pinch` 并经 PointerExecutor 三路径分派（相对鼠标路径拒绝）；API 新增 `POST /v1/actions/pinch`（中心 x/y、direction=in|out、magnitude=short|long）。
- 键位：`POST /v1/actions/key` 新增 combo：`recents`（最近任务）、`notifications`（通知栏）、`volume_up`、`volume_down`、`power`；实现通路按平台能力选定并在契约中写明语义（见验收，power 为锁屏语义，非真实电源键时序）。
- 兼容：旧固件板收到 pinch 返回明确错误（非静默失败）；既有 tap/swipe/home 归零与回退逻辑单测不回归。

### 非范围

- 三指手势、悬停 hover、压感模拟；真实电源键长按时序（关机菜单）不在范围。
- 固件 OTA 协议本身不变（新固件经既有 bundled OTA 分发，版本清单由 t0139 链路维护）。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [ ] AC-0001：固件 pinch 指令在 usb_abs 与 ble_abs 路径产生两触点同步对称移动报告；捏合期间 reset、断连或路径热切换立即释放双触点（固件宿主单测覆盖中断语义）。
- [ ] AC-0002：`POST /v1/actions/pinch` 在 ble_rel 路径返回类型化拒绝（相对鼠标双触点不支持）且不产生任何指针报告；在 abs 路径按 direction/magnitude 下发且回执诚实。
- [ ] [deploy] AC-0003：真机地图页中心点 pinch out/in 各一次，地图缩放等级变化且中心不漂移（留证：捏合前后截图与手势日志）。
- [ ] AC-0004：`key` 新增 `recents`、`notifications` 打开对应系统面，`volume_up/down` 实际增减媒体音量，`power` 锁屏；五者回执与真实结果一致，不支持的机型/路径返回类型化错误。
- [ ] AC-0005：旧固件（无 pinch 能力位）板执行 pinch 返回明确错误而非成功；既有 tap/long_press/swipe 与 home 归零行为单测全绿。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

- AC-0003：需真板+真机+地图类应用，不可自动测试；以真机捏合前后截图与固件日志留证替代。
- AC-0004：系统面打开与音量增减可用 JVM 替身测分派逻辑；真实系统行为以真机抽验留证替代（实施时登记）。

## 上下文区

- 关联 spec：docs/specs/standalone_voice_assistant.md
- 来源：无

### 有意不测

- iOS 目标设备：无（产品仅 Android）。

### 测试策略

- 固件宿主单测：pinch 指令解析、双触点坐标对称计算、中断释放、旧版本能力位拒绝。
- App JVM 单测：AgentAction.Pinch 分派与 ble_rel 拒绝、key 新 combo 路由、API 参数校验（沿用既有原子动作测试组织）。
- 真机 [deploy]：魅族 20 + N16R8 地图缩放与五键位逐项留证。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

- BLE 绝对触控双报告同帧双触点在目标 ROM 的缩放识别（EventHub 是否归类为双指）：`UNVERIFIED-SPIKE`，以 AC-0003 真机为准；若 ROM 不识别则收缩契约为 usb_abs 路径可用、ble_abs 显式回报不可用。

### 风险与回退

- 风险：双触点报告时序缺陷可能被目标 App 误读为双击或长按；缓解为固件同帧更新与真机地图实证、幅度档有界。
- 回退：revert App 与固件两侧 commit 并重烧旧固件；API 旧客户端不受新增端点/键位影响。

### 依赖与约束

- depends_on：t0147（原子端点面先行补齐，避免同文件并发冲突；本 task 契约与鉴权基线依赖 t0145 经 t0147 传递）。
- 约束：捏合必须经既有 `in_mode` 路径保护下发；`power` 语义为锁屏（经系统能力实现），不得伪称真实电源键时序，Skill（t0146）在其后引用此语义。

### Finalization 时更新的 blueprint

- `docs/blueprint/architecture.md`：动作面补捏合与新键位、三路径可用性矩阵。
- `src/firmware/hid_bridge/README.md`：pinch 指令与双触点时序说明。
- `docs/specs/standalone_voice_assistant.md`：§2 动作面补双指与系统键位。
