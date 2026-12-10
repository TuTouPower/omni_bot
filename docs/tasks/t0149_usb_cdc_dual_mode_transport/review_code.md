# Task review t0149（reviewer_focus: 代码）

- task：`t0149_usb_cdc_dual_mode_transport`
- spec：`docs/tasks/t0149_usb_cdc_dual_mode_transport/task.md`
- diff_anchor：`671ead5abbf4bc17ac4cee50bec452a90cf639d7`
- target：`git diff 671ead5abbf4bc17ac4cee50bec452a90cf639d7`
- round：1
- reviewed_at：2026-12-10T03:47:12+08:00

reviewed_scope: 06b02e2c432de9c4

> 本轮审查期间工作区仍在被修改（派审指纹与当前内容已不一致），详见「结论 → 审查期间工作区变动」。本轮结论只对本节声明的相对 anchor 内容成立，须在工作区冻结后重派。

## Findings

### t0149_code_f0001 - USB CDC 未编号 `err auth`/`err ...` 回复无法与请求配对，会话失活后每条指令退化为 8s 超时且不可自愈

- 严重度：important
- 锚点：行为缺陷。Android 侧以「请求号 → 等待槽」分派回复（`dispatch()` 只认数字 id，其余一律投给 `HANDSHAKE_SLOT`），而固件对鉴权失败与语法拒绝的回复不带请求号；一旦 USB 会话被固件重置（总线挂起后 `detach()`），后续每条编号指令都拿不到任何回复，只能等 8s 超时，且客户端从不重新 `hello`，直到物理重插。
- 位置：
    - `src/app/src/main/java/com/aiou/agent/bridge/usb_cdc_transport.kt:146-157`（`dispatch()`：`frame.substringBefore(' ').toIntOrNull()` 为 null 时只尝试 `pending[HANDSHAKE_SLOT]`）
    - `src/app/src/main/java/com/aiou/agent/bridge/usb_cdc_transport.kt:77-85`（等待槽按请求号注册，`replyTimeoutMs` 默认 8000ms）
    - `src/firmware/hid_bridge/hid_bridge.ino:583-588`（`handleUsbLine()`：`out.kind != kCommand` 时原样打印 `out.reply`，不带 `<id> `）
    - `src/firmware/hid_bridge/hid_bridge.ino:636-647`（`serviceUsbControl()`：`tud_suspended()` 也算 `!wired` → `usbControl.detach()`）
    - `src/firmware/hid_bridge/usb_cdc.h:35-40`（`detach()` → `resetSession()`，鉴权清空）
- 问题：可复现路径（不需要真机 USB 挂起也能验证协议层）——手机熄屏进入 USB 总线挂起后固件执行 `detach()`，恢复时 `attach()` 重建未鉴权会话；Android 侧 `BleHidClient` 仍认为 `authenticated=true`，下一条 `in_mode usb_abs tap ...` 发出后被固件以无编号 `err auth` 拒绝；`UsbCdcTransport.dispatch()` 把该行投给 `HANDSHAKE_SLOT`（此时为 null），等待者收不到任何东西 → 8s 后抛 `HidLinkException("USB 回复超时")`。`BleHidClient` 的 `SessionAuthExpiredException` 分支（`src/app/src/main/java/com/aiou/agent/bridge/ble_hid_client.kt:186`）只在回复真的回到本次 `write` 时才触发，因此重新鉴权永远不会发生：此后每条指令都 8s 超时，指针链路事实上不可用，唯一恢复手段是拔插数据线触发 `DETACHED/ATTACHED`。同一路由缺口也让固件的语法拒绝类回复（`err missing request id`、`err line too long`、`err <参数错误>`，均来自 `control_session.h:45-96` 的 `kRejected`）表现为超时而非真实错误，与 `hid_bridge.ino:563-565` 注释宣称的「`<id> ok|err ...` lines, exactly like the Wi-Fi TCP channel」不一致（TCP 通道在 `processLine()` 里始终拼 `request_id + " " + reply`）。
- 建议：最小修复二选一或并用：(1) 固件侧把请求号带进拒绝回复（`GattFrameResult` 增加 `request_id`，或在 `handleUsbLine()` 里先 `splitRequest` 再 `feed` 并在非 command 分支补 `<id> `）；(2) 传输层把唯一无编号 `err ...` 路由给在线等待者，并在识别到 `err auth` 时让 `BleHidClient` 走重新 `hello`（`handleUsbLine`/`dispatch` 需保留「本行是错误回复」的类型信息）。

### t0149_code_f0002 - 进程冷启动或无障碍服务重绑时已插好的 USB 外设不会被接管，而固件此时仍静默 BLE 广播，形成无控制通道状态

- 严重度：important
- 锚点：范围条目「检测到已授权 USB CDC 外设时…即优先建立有线控制会话」在冷启动场景缺失；AC-0004 的自动接管只覆盖「运行期收到插入广播」这一条路径。坏结果：既没有有线会话，也没有 BLE 广播可连，只能物理重插。
- 位置：
    - `src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:312-325`（`ensureUsbWatcher()` 只注册广播、启动 watcher，从不做一次已插入设备的 reconcile）
    - `src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt:165`、`src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:89`（两个唯一调用点）
    - `src/app/src/main/java/com/aiou/agent/service/wake_intent.kt:15`、`src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt:328-365`（`USB_DEVICE_ATTACHED` 拉起 Activity 只当作唤醒触发器，不建立会话）
    - `src/firmware/hid_bridge/hid_bridge.ino:1014-1018`（`wiredAdvertisingSuppressed()`：只要 `tud_mounted() && !tud_suspended()` 且 `activePath()==usb_abs` 就静默广播，与是否鉴权无关；`routing.h:choosePath()` 在 USB 挂载时恒返回 `kUsbAbs`）
- 问题：`UsbPeripheralWatcher` 的接收器是在 `onServiceConnected` / `onCreate` 之后才注册的，晚于系统派发当次 `ATTACHED`。因此下列任一场景都没有任何接管动作：数据线已插着时进程被回收后重启、无障碍服务重绑、manifest 的 `USB_DEVICE_ATTACHED` 把 Activity 从冷启动拉起（此时设备早已插入，广播已派发完毕）。同时固件因 USB 挂载关闭了 BLE 广播（即使尚未鉴权），手机侧的 BLE 自动重连（`triggerAutoReconnectIfEligible` → GATT 扫描/连接）也必然失败，最终表现为「外设明明插着但完全不可控」，用户必须拔掉重插才能恢复。同一根因还让未配对场景退化：出厂未绑定主人时把板子先插上电，180s 配对窗在广播被静默期间流逝，拔线后也无法再配对。
- 建议：`ensureUsbWatcher()` 首次注册成功后执行一次 reconcile（`wiredEndpointSource ?: AndroidWiredEndpointSource()` 以 `requestPermission=false` 探测 `UsbCdcDeviceFilter.candidate()`，命中则走 `attachWiredControl`），并让 `MainActivity.handleWakeIntent()` 在 `WakeTrigger.USB` 时把 `EXTRA_DEVICE` 转交 `handleUsbAttached()`；同时补一条「已插入+无广播 → 冷启动接管」的单测。

### t0149_code_f0003 - `writeEmergency` 的 KDoc 与实现不符（并不"绕过等待"，仍阻塞至回复超时）

- 严重度：minor
- 锚点：文档与实现不一致（不影响行为正确性）
- 位置：`src/app/src/main/java/com/aiou/agent/bridge/usb_cdc_transport.kt:32-37`（KDoc）与 `:94`（`override fun writeEmergency(line: String): String = writeCurrent(line) { true }`）
- 问题：KDoc 写「`writeEmergency` bypasses the command wait entirely: only the raw bulk transfer is serialized」，实现与 `write` 完全同构：注册等待槽 → `writeFrame` → `slot.poll(replyTimeoutMs)`，急停最多阻塞 8s 等待 `reset` 回复（与 BLE `writeEmergency` 语义一致，但描述不符）。`docs/blueprint/architecture.md` 的「只串行化裸 bulk 写」描述反而是准确的。
- 建议：把 KDoc 改成「与普通写共用回复等待，仅绕过 `isCurrent` 取消闸门，实际字节写仍由 `writeLock` 串行化，因此可在手势回复在途时插入 `reset`」。

### t0149_code_f0004 - BLE 断链快照保留旧 `transport`，`/v1/peripheral` 会在未连接时继续上报 `ble_gatt`/`usb_cdc`

- 严重度：minor
- 锚点：行为缺陷（状态可观测性），`transport` 语义为「当前活跃控制传输」
- 位置：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:2431-2439`（`disconnectedPeripheralSnapshot()` 只改 `connected/hidReady/bleHidReady/linkSummary`，`transport` 由 `current.copy` 继承）；使用点 `:2134-2138`（BLE `disconnected`/`reconnect_failed`）
- 问题：BLE 意外断链后 `PeripheralStatusSnapshot.connected=false` 但 `transport` 仍是断链前的 `BLE_GATT`，`StandaloneOpenApiRuntime` 原样输出到 `/v1/peripheral.transport`（`src/app/src/main/java/com/aiou/agent/api/standalone_open_api_runtime.kt:82`），与固件侧 `activeControlTransport()` 在同类状态下返回 `none` 的语义相反。新增的有线断开路径已经显式 `.copy(transport = ControlTransport.NONE)`（`:402`、`:438`），BLE 路径遗漏，属同形逻辑分叉。
- 建议：在 `disconnectedPeripheralSnapshot()` 里统一加 `transport = ControlTransport.NONE`，删掉两处有线路径的重复 `.copy(transport = ...)`。

### t0149_code_f0005 - 读线程对 `read() == -1` 无退避也无连续失败阈值，链路不会自检断连

- 严重度：minor
- 锚点：健壮性/资源（新增路径）
- 位置：`src/app/src/main/java/com/aiou/agent/bridge/usb_cdc_transport.kt:115-128`（`if (count <= 0) continue`；`finish()` 只在 `read()` 抛异常或写失败时调用）
- 问题：`UsbDeviceConnection.bulkTransfer` 在设备已消失时通常返回 `-1` 而不是抛异常；此时代码立即进入下一次 `read()`，形成无退避的紧循环（正常空闲时由 200ms 读超时兜底，设备消失时不兜底），且 `state()` 仍返回 `CONNECTED`，只能依赖 `DETACHED` 广播调用 `close()` 收尾。一旦广播未被处理（例如设备 key 不匹配、会话 key 为 null，见结论段末条），该线程会持续自旋且上层始终认为链路健康。
- 建议：累计连续 `-1`（如 5 次 ≈ 1s）后调用 `finish()` 并把链路标记为断开，进入等待 `close()` 的阻塞态；顺带消除自旋。

## 结论

- 前轮 finding 复核：本轮为 Round 1，无前轮。
- 本轮新发现：5 条（2 important / 3 minor）。
- 未进表的提示：
    - 文件过大：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 2431 行（本 task 净增约 220 行，实现源码阈值 800 行）；`src/firmware/hid_bridge/hid_bridge.ino` 1156 行；`tests/unit/firmware_sketch_probe.cpp` 620 行（测试阈值 600 行）。三者均属既有庞大单体文件，本 task 继续堆大，建议后续按「USB 有线会话」与「BLE 会话」拆分宿主装配逻辑，但不阻断本 task。
    - 圈复杂度：`handleUsbControlDuringGesture()`（`hid_bridge.ino:598-634`）近似 CC 12，`attachWiredControl()` 近似 CC 8，均在提示阈值 10 附近，未因复杂度产出缺陷，不出 finding。
    - 已确认守住的不变量（正向证据）：`usb_cdc.h` 的 `LineAccumulator` 语义正确（部分行跨轮保留、`\r` 忽略、恰好 512 字节可解析、第 513 字节置 overflow 并丢弃至换行；`attach()/detach()` 都清空缓冲，不跨主机继承半行与鉴权）；拔线/挂起 `releaseAll()` 覆盖指针与功能键；`reset` 在手势等待循环内被消费并回复 `ok`；`runCommand()` 的 `err ota requires ble`（`hid_bridge.ino:555-558`）保证 OTA 仍只走 BLE；`setAdvertisingSuppressed()` 只截断 `advAllowed`，不触碰 `pairing_` 准入与握手看门狗，探针 `adv_unplug=1` 证明拔线后能恢复；无 HID 描述符改动（`abs_mouse.h` 未改）、无 `canPerformGestures`、无用户个人设置改动；`AndroidUsbSerialEndpoint.open()` 正确发 `SET_LINE_CODING` + `SET_CONTROL_LINE_STATE(DTR|RTS)` 并二次校验 `hasPermission`（伪造 `USB_PERMISSION` 广播无法越过）。
    - 协议/安全观察（已获上下文区批准，仅提示）：空口令出厂固件把裸 `hello` 完全交给「线缆=物理信任边界」，意味着任何能枚举到板子原生 USB 口的主机（例如把板子插到自己的电脑）都能直接驱动已配对手机的触控；`unpair` 也可经 USB 触发并清空主人绑定。README 已声明该边界，但建议在配对/安全指南里显式写「不要把板子 USB 接到不受信主机」。
    - 交互细节（不阻断）：`handleUsbControlDuringGesture()` 回复 `err gesture busy` 时没有 `keepReply()`（BLE 同名分支有，`hid_bridge.ino:269-273`），因此 USB 上 `result <id>` 无法回放被拒的手势指令；`handleUsbDetached()` 在 `wiredSession.deviceKey == null`（`ATTACHED` 缺 `EXTRA_DEVICE` 时）会忽略真实拔出，配合 f0005 会把会话搁死。
    - 交叉提示（属测试轴）：`UsbCdcDualModeHostTest` 用 `bleRestoreOverride` 短路了 AC-0004 的「回退重连既有 BLE 外设」，真实 `checkHasBondedPeripheral → connectPeripheral` 分支只在新加的 detach 用例里以「发现失败」形式触达；另 `pytest tests/unit/test_firmware_sketch.py` 的 16 条用例与 `:app:testDebugUnitTest` 的三套 USB 用例当前均通过。
- 审查期间工作区变动（判本轮不作数）：派审后工作区被继续修改——`git status --short` 从 31 条 staged、无 unstaged/untracked 变为 8 个文件出现 unstaged 改动（`task.md`、`standalone_agent_host.kt`、`usb_peripheral_watcher.kt`、两个 USB 测试、`fake_usb_firmware_endpoint.kt`、`firmware_sketch_probe.cpp`、`test_firmware_sketch.py`），并新增未跟踪交付文件 `src/app/src/test/java/com/aiou/agent/service/UsbPeripheralWatcherTest.kt`（未 `git add -N`，不在 `git diff` 内）；`task.md` 的 AC-0001..0004 于 03:42:30 被撤回打勾。因此本报告声明的工作区指纹不再等于当前内容（overall 应为 INCOMPLETE），须在工作区冻结后重派一轮；本轮 findings 仍以当前可见内容复核过（f0001/f0003/f0005 所在 `usb_cdc_transport.kt` 未被本轮改动触及；f0002 所在的 `ensureUsbWatcher()` 被改过但仍无初始 reconcile；f0004 所在区域未改）。
- 总体判断：无未解决 critical；2 条 important（f0001 会话失活后不可自愈、f0002 冷启动/重绑不接管）使本 task 当前不可信，叠加 AC 打勾已被实施侧撤回与审查期间工作区仍在变动，本轮判 FAIL。
- 系统性 follow-up：建议新立项「USB CDC 控制通道错误回复编号与链路自检」（slug `usb_cdc_reply_pairing`，阻断性：是，随本 task 修复）；冷启动 reconcile 与 f0002 同属本 task 返工范围，不必另立 task。`task.py list` 中未见等价既有 follow-up。

### AC 复验方式

- AC-0001：TICK-VOID，re_verified。`task.md` 当前为 `- [ ]`（03:42 实施侧撤回打勾），门禁按未勾处理；实现层复验成立：`usb_cdc.h` 行缓冲/512 上限、`hid_bridge.ino:576-654` 会话与 `reset` 手势中断、拔线 `releaseAll()` 均在 `pytest tests/unit/test_firmware_sketch.py`（16 passed）里由 `usb_cdc_session_and_framing` / `usb_cdc_overlong_rejected` / `usb_cdc_reset_interrupts_gesture` / `usb_cdc_detach_releases_and_deauths` 断言，代码路径逐条读过。
- AC-0002：TICK-VOID，re_verified。未打勾（同上）；`ble_hid.h:264-301` 只截断 `advAllowed`、不触碰 `PairingWindow` 与握手看门狗，`usb_cdc_adv_silence_and_restore` 断言 `adv_ble_only=1 / adv_wired=0 / adv_unplug=1` 且通过。
- AC-0003：TICK-VOID，re_verified。未打勾（同上）；`UsbCdcTransportTest` 9 条（握手、status、无蓝牙下 `USB_ABS` 点击/滑动、超长、超时、拔线、短写、急停越手势）与 `UsbCdcDualModeHostTest` 9 条当前全绿，`DEFAULT_REPLY_TIMEOUT_MS`/`HidLinkException`/`finish()` 清理路径读过并被覆盖（f0001 指出的是错误回复配对缺口，不影响已覆盖的三类异常）。
- AC-0004：TICK-VOID，re_verified。未打勾（同上）；`attachWiredControl()` 先 `closeSessionLocked()` 再建 CDC 会话、`connectPeripheral()` 在有线态直接返回当前快照（单测 `ble connect requests are ignored...` 断言无新增蓝牙写），拔线清理指针栈的用例全绿；「回退重连既有 BLE 外设」由 `restoreBleAfterWired()` 实现，真实分支在新 detach 用例中以发现失败形式触达。
- AC-0005：TICK-VOID，trust_prior。`[deploy]` 未打勾，且手机 OTG 场景尚无证据；只能依赖实施侧 Mac 直连 CDC 的 `hello`/`status`/`tap`/`reset` 实测与 `task.md` 就绪态说明。

coverage = 4 / 5

verdict: FAIL

## Round 2 (2026-12-10T04:31:20+08:00)

reviewed_scope: f875d9a4d9075bfc

本轮工作区已冻结（`git status --short` 全部为已暂存条目，无 unstaged / untracked 交付文件）；指纹经 `repo_task.monitoring.review_scope_fingerprint('671ead5…','docs/tasks/t0149_usb_cdc_dual_mode_transport')` 重算确认为 `f875d9a4d9075bfc`。独立复验命令与结果：

- `~/.local/bin/pytest tests/unit/test_firmware_sketch.py -q` → 16 passed（含 5 条 USB CDC 用例）
- `~/.local/bin/pytest tests/unit/test_firmware_dual_mode.py tests/unit/test_hid_session_firmware.py tests/unit/test_firmware_ble_touch.py -q` → 155 passed
- `:app:testDebugUnitTest --tests UsbCdcTransportTest --tests UsbCdcDualModeHostTest --tests UsbPeripheralWatcherTest --tests HidProtocolTest --tests BleHidClientTest` → BUILD SUCCESSFUL
- `git diff --check` 无告警

### 前轮 finding 复核（以当前 diff 为准，不采信处置表自述）

- **f0001（important）已消除。** `control_session.h:44-52` 在 `feed()` 入口用 `splitRequest()` 提取数字请求号，`kRejected`（未鉴权 `err auth`、超长、语法拒绝）与 `kTimedOut` 的 `err auth` 都回填 `request_id`；`hid_bridge.ino:571-605` 的 `usbReplyFrame()` 统一输出 `<id> reply`，超长行在 `replyUsbOverflow()` 里补号。请求号唯一性成立：`BleHidClient.nextId` 只在 `stateLock` 下自增，`UsbCdcTransport.pending[id]` 因此不会撞槽；唯一的无号槽 `HANDSHAKE_SLOT` 只在 `authenticateSession`（`authLock` 内）使用，不存在两个等待者共享。失活自愈链路完整：`ble_hid_client.kt:185-194` 把带号 `err auth` 与裸 `err auth` 都归为会话失效，`send()` 在 `allowReauth` 且非 in-gesture 时重跑一次 `hello` 后重试，重试带 `allowReauth=false`，第二次失败即 `markDisconnected()` + `HidLinkException`，无无限重试。探针期望正确：`test_firmware_dual_mode.py` 断言 `id=1`/`id=2` 的 `err auth`，`test_firmware_sketch.py` 断言 `1 err auth`（未握手）与 `2 err auth`（拔插后会话不继承鉴权），均实测通过。
- **f0002（important）已消除。** `standalone_agent_host.kt:329` 在注册 watcher 之后无条件 `scheduleWiredReconcile(attached=true, deviceKey=null)`，`handleUsbAttached()`（`:341-358`）在 `deviceKey == null` 时走 `AndroidWiredEndpointSource.acquire()` 重新枚举已插入设备，因此冷启动 / 无障碍重绑 / `USB_DEVICE_ATTACHED` 拉起 Activity 都能接管；单测 `watcher start reconciles a device that was already attached` 实测通过。重复会话竞态不存在：`reconnectExecutor` 是 `newSingleThreadScheduledExecutor`（`:135`），两条对账串行执行，且 `:345` 在 `wiredSession.transport.state() == CONNECTED` 时直接返回；`attachWiredControl()` 全程在 `lock` 内先 `closeWiredLocked()` 再建新会话，不会并存两个 CDC 连接。无设备插入时 `acquire()` 在 `candidate()` 返回 null 时立刻返回，不弹权限、不重试，无对账风暴（每个 `ensureUsbWatcher` 调用最多一次调度）。
- **f0003（minor）已消除。** `usb_cdc_transport.kt:101-104` 只做 `writeFrame()` 后返回 `""`，不注册等待槽；`ble_hid_client.kt:244-266` 的 `emergencyStop` 直接 `transport.writeEmergency()`，不进 `exchange`。因此急停不受 8s 回复超时阻塞（`UsbCdcTransportTest.emergency write reaches the board while a gesture reply is pending` 实测 \<1s），也不可能与在途帧交错：所有字节写都在 `writeLock` 内以单次 `endpoint.write(payload)` 完成，`written != payload.size` 立即 `finish()`。短写/断链下不影响急停语义（`catch` 仍置 `resetOnReconnect`）。KDoc（`:35-43`）与实现现已一致。
- **f0004（minor）修不彻底。** `disconnectedPeripheralSnapshot()`（`standalone_agent_host.kt:2438-2449`）已统一 `transport = NONE`，两条有线路径（`:409`、`:444`）与 BLE `disconnected/reconnect_failed`（`:2145`）都走它，`BleHogpReadinessAndReconnectTest` 也断言了 `NONE`。但 BLE **连接失败**分支仍是手写 `it.copy(connected=false…)`（`standalone_agent_host.kt:590-599`），不碰 `transport`，同形逻辑分叉未清 → 见本轮 f0006。
- **f0005（minor）已消除。** `UsbSerialEndpoint.isAttached()`（`usb_cdc_transport.kt:26-31`）区分「空闲读超时」与「设备消失」：`readLoop()`（`:128-163`）仅在 `elapsedMs * 2 < readPollTimeoutMs` 的瞬时空读上累计（5 次 + 递增 50ms 退避，合计约 650ms），慢返回的 `-1` 复位计数，因此正常空闲（200ms 超时）不会误断；`JavaUsbSerialEndpoint.isAttached()`（`usb_serial_endpoint.kt:155-160`）以 `UsbManager.deviceList` 成员判定，设备移除即 `finish()`，无需 DETACHED 广播（`removed usb device trips the link without a detach broadcast` 实测通过），并把 `state()` 降为 `DISCONNECTED`、唤醒全部等待者、只回调一次。这也补齐了「DETACHED 缺 `EXTRA_DEVICE` 时保持会话」的安全兜底：该选择是安全的，因为设备真消失必然由读线程探活在数百毫秒内结束会话，不会把会话搁死。

### Findings（本轮新增）

### t0149_code_f0006 - BLE 连接失败分支仍用 `it.copy` 保留旧 `transport`，`/v1/peripheral` 可在未连接时上报 `ble_gatt`

- 严重度：minor
- 锚点：行为缺陷（状态可观测性）；`transport` 语义为「当前活跃控制传输」，与 f0004 同一条不变量
- 位置：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:590-599`（`openSingleGattSession` 的 `connectOutcome != null` 分支），对照 `:2438-2449`（统一快照）、`:409-415`（有线失败已用统一快照）
- 问题：该分支只写 `connected/hidReady/bleHidReady/linkSummary/lastError`，`transport` 由 `it.copy` 继承。可复现路径：BLE 已连（快照 `transport=BLE_GATT`）→ `openSingleGattSession()` 开头 `closeSessionLocked()`（不更新快照）→ 重连失败（设备走远、权限撤销、拆脑恢复 `recoverSplitBrainIfNeeded` 的 `reconnectGattSession` 都走这条）→ 快照 `connected=false` 而 `transport` 仍是 `BLE_GATT`，`StandaloneOpenApiRuntime`（`standalone_open_api_runtime.kt:82`）原样输出。这正是 f0004 要消除的「未连接却上报活跃链路」。
- 建议：把该分支改为 `disconnectedPeripheralSnapshot(it, "connect_failed").copy(linkSummary = "未连接到外设", lastError = connectOutcome)`，并在 `BleHogpReadinessAndReconnectTest` 补一条连接失败断言 `transport == NONE`。

### t0149_code_f0007 - `close()` 先关 USB 连接再 join 读线程，热切/拔线时与在途 `bulkTransfer` 必然重叠

- 严重度：minor
- 锚点：健壮性/资源（新增路径）
- 位置：`src/app/src/main/java/com/aiou/agent/bridge/usb_cdc_transport.kt:206-213`（`open=false` → `endpoint.close()` → `join(CLOSE_JOIN_MS)`），实现在 `usb_serial_endpoint.kt:162-172`
- 问题：读线程几乎全部时间阻塞在 `bulkTransfer(inputEndpoint, …, 200ms)` 内，因此每次 `close()`（`detachWiredControl`、`attachWiredControl` 的 hot switch、`client.close()`）调用 `UsbDeviceConnection.close()` 时都有一笔在途批量传输，属于「关闭连接与在途 URB 竞态」；AOSP USB host 在部分 ROM 上对这条竞态并不安全（返回 -1 尚可，native 崩溃则整个 App 随拔线重启），且此处的 join 只是事后等待，无法避免重叠。当前无任何测试覆盖该顺序（`FakeUsbFirmwareEndpoint.close()` 只用锁唤醒等待者，不模拟真实连接关闭）。
- 建议：改为「先置 `open=false` → `join(短超时)` → 再 `endpoint.close()`」，并在 join 超时后才强制关闭（`close()` 仍需幂等，`finish()` 不清连接由宿主 `close()` 收尾这一点可保留）。

### t0149_code_f0008 - 有线客户端进入 `markDisconnected()` 后无任何恢复路径：传输仍报 `CONNECTED`，对账/重连全部被跳过

- 严重度：minor
- 锚点：健壮性（新增路径自愈缺口），与 f0001「会话失活可自愈」的边界相关
- 位置：`src/app/src/main/java/com/aiou/agent/bridge/ble_hid_client.kt:158-176`（`canRetry` 要求 `expectedStopEpoch == null`，否则 `markDisconnected()`）；`:273-281`（`markDisconnected` 只清 `authenticated`，不关传输）；`src/app/src/main/java/com/aiou/agent/bridge/usb_cdc_transport.kt:71`（`state()` 只看 `open`）；`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:345`、`:487`、`:2701`
- 问题：有线会话没有 `BleBridgeSession` 那种会话级自动重连（`ble_bridge_session.kt:79-125` 会在断链后重跑 `client.connect()`）。一旦有线客户端走到 `markDisconnected()`，`transport.state()` 仍是 `CONNECTED`，于是 `handleUsbAttached()` 的 `state() == CONNECTED` 提前返回、`connectPeripheral()` 因 `wiredSession != null` 提前返回、`triggerAutoReconnectIfEligible` 同样不触达，而 `activeControlTransport()` 继续报 `USB_CDC`。具体失败场景：总线挂起恰好落在手势命令上（`withMode` 先发 `status`、随后 `sendInGesture("in_mode usb_abs …")`，`pointer_executor.kt:274`），该命令收到带号 `err auth` → 因 `expectedStopEpoch != null` 不重鉴权 → `markDisconnected()` → 此后每条指令只抛 `链路不可用，拒绝指令`，UI 仍显示有线就绪，唯一恢复是拔插（或进程重启）。触发窗口很窄（毫秒级，且 `status` 读通常会先完成重鉴权），故记 minor。
- 建议：二选一：in-gesture 的鉴权失效只抛异常不 `markDisconnected()`（把重鉴权留给下一次普通 `send`），或让宿主在有线态监测 `wiredSession.client.connected == false` 时主动重跑 `attachWiredControl()`/`client.connect()`（并在 `activeControlTransport()` 里以 `client.connected` 而非仅 `wiredSession != null` 判定）。

### 结论

- 前轮 finding 复核：f0001、f0002、f0003、f0005 已消除（证据见上，含代码逐行核对与三条独立复跑门禁）；f0004 修不彻底，残留的 BLE 连接失败分支另记 f0006。
- 本轮新发现：3 条（0 critical / 0 important / 3 minor）。id-回带改动的爆炸半径已扫：BLE GATT 非命令回复仍发不带号原文（`hid_bridge.ino:985-990`）、命令回复仍 `id + " " + reply`；OTA 仍 `err ota requires ble`（`hid_bridge.ino:554-557`）；`HidProtocol.replyBody/payloadFrom` 与原 `replyPayload` 语义一致（`err` 仍抛 `HidProtocolException` → `HidLinkException`），`replyPayload` 仅测试引用。watcher 的 `EXTRA_DEVICE` 缺失「保持会话」判定安全（详见 f0005 复核）。未发现范围外实现（改动集中在 firmware USB CDC / Android 有线传输与热切 / 对应测试与 blueprint 收尾）。
- 未进表的提示：
    - 文件过大：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 2464 行（本 task 净增约 256 行，实现源码阈值 800）；`src/firmware/hid_bridge/hid_bridge.ino` 1165 行；`tests/unit/firmware_sketch_probe.cpp` 625 行（测试阈值 600）。均为既有单体文件，本 task 继续堆大，建议后续按「USB 有线会话」拆出宿主装配，但不阻断。
    - 冗余/死代码（不单独出 finding）：`hid_bridge.ino:1023-1027` 的 `wiredAdvertisingSuppressed()` 中 `usbControl.authenticated() ||` 恒为可省——`activePath()` 在 `tud_mounted() && !tud_suspended()` 时恒为 `kUsbAbs`，该析取是死分支，且与 README/architecture 描述的「会话已鉴权或 usb_abs 就绪」不一致；同一函数在 `loop()` 里被调用两次（`:1031`、`:1090`）值相同，属重复求值。`HidProtocol.replyPayload()` 现无生产调用方，仅测试引用。
    - Round 1 遗留提示仍在：`handleUsbControlDuringGesture()` 的 USB `err gesture busy` 分支没有 `keepReply()`（`hid_bridge.ino:637-640`），USB 上 `result <id>` 无法回放被拒手势；BLE 同名分支有。
    - 观察（不阻断）：`handleUsbAttached()` 的 `acquire(requestPermission = true)` 在单线程 `reconnectExecutor` 上最多阻塞 20s 等权限广播（`usb_serial_endpoint.kt:243`），期间排队的 detach/重连对账被推迟；`acquire()` 用 `deviceId` 在广播设备与枚举到的设备之间桥接（`standalone_agent_host.kt:351`），同时插两个 Espressif CDC 设备时可能把会话键挂到另一台。两者均未产出可观测缺陷。
- 总体判断：Round 1 的两条 important 均已真实消除，本轮无新的 critical / important，只剩 3 条 minor；但 AC-0005（`[deploy]`）在 `task.md` 中仍为 `- [ ]`，按门禁记 `TICK-VOID`，故本轮 verdict 仍为 FAIL——失败原因仅是 AC 未打勾，不是代码缺陷。补齐 OTG 真机证据并打勾后，本轴可转 PASS。
- 系统性 follow-up：无。f0006/f0007/f0008 均属本 task 返工范围，不必另立 task；`task.py list` 中未见等价既有 follow-up。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`pytest tests/unit/test_firmware_sketch.py -q` 16 passed，其中 `usb_cdc_session_and_framing`（分包/粘包、`in_mode usb_abs` 点击、`in_mode ble_rel` 路径拒绝）、`usb_cdc_overlong_rejected`（512 上限）、`usb_cdc_reset_interrupts_gesture`（急停中断在途滑动且 `held=0`）、`usb_cdc_detach_releases_and_deauths`（拔线 `held_unplug=0` 且 `2 err auth`）逐条复跑通过；`usb_cdc.h:50-62`、`hid_bridge.ino:583-666` 代码路径逐行核对。
- AC-0002：TICK-VALID，re_verified。`usb_cdc_adv_silence_and_restore` 断言 `adv_ble_only=1 / adv_wired=0 / adv_unplug=1` 且复跑通过；`ble_hid.h:257-301` 只截断 `advAllowed`，`pairing_.shouldAdvertise` 与握手看门狗不受影响。
- AC-0003：TICK-VALID，re_verified。Gradle 五个测试类 BUILD SUCCESSFUL；`UsbCdcTransportTest` 覆盖握手/`status`/无蓝牙 `USB_ABS` 点击滑动、超长、超时、短写（`finish()` 清理 + 单次通知）、设备消失自检、带号拒绝分派、失活静默重鉴权重试；有线装配路径（`installControlStackLocked`，`standalone_agent_host.kt:2230-2256`）不触达 `BluetoothAdapter`，与「无需蓝牙权限」一致。
- AC-0004：TICK-VALID，re_verified。`UsbCdcDualModeHostTest` 10 条复跑通过：ATTACHED 广播自动接管且接管后零 BLE 写、冷启动对账、非 Espressif 不取端点、缺失/无关 `EXTRA_DEVICE` 不断链、两条回退分支、握手失败恢复 BLE、有线期拒绝并行 GATT；`attachWiredControl()`（`:376-431`）先 `closeSessionLocked()` 再建 CDC，拔线 `detachWiredControl()` 清空指针/文字栈。
- AC-0005：TICK-VOID，trust_prior。`task.md` 仍为 `- [ ]`（`[deploy]`），手机 OTG 换线场景无任何证据；只能依赖实施侧 Mac 直连 `/dev/cu.usbmodem84C7BB5B12482` 的 `hello`/`status`/`tap`/`reset` 实测与 `task.md` 就绪态说明，且该就绪态自述板子仍是返工前固件（未含带号拒绝回复）。

coverage = 4 / 5

verdict: FAIL

## Round 3 (2026-12-10T05:29:50+08:00)

reviewed_scope: 76fb287d97790260

本轮工作区已冻结：`git status --porcelain` 无 unstaged / untracked 交付文件（全部为 staged 条目，`^ M` / `^??` 计数为 0）；指纹经 `repo_task.monitoring.review_scope_fingerprint('671ead5abbf4bc17ac4cee50bec452a90cf639d7','docs/tasks/t0149_usb_cdc_dual_mode_transport')` 重算为 `76fb287d97790260`，与派审指纹一致。独立复验命令与结果：

- `~/.local/bin/pytest tests/unit -q` → 458 passed（含 `test_firmware_sketch.py` 的 USB CDC 会话/超长/急停/拔线/wake/广播 6 条、`test_firmware_usb_touch.py` 的 5000 接受与 5001 拒绝、`test_firmware_protocol.py` 的 5000 边界）
- `JAVA_HOME=… ./src/gradlew -p src :app:testDebugUnitTest --tests '*UsbCdcTransportTest' --tests '*UsbCdcDualModeHostTest' --tests '*UsbPeripheralWatcherTest' --tests '*BleHidClientTest' --tests '*HidProtocolTest' --tests '*BleHogpReadinessAndReconnectTest' --tests '*OpenApiServerTest'` → BUILD SUCCESSFUL
- `git diff --check` 无告警

### 前轮 finding 复核（以当前 diff 为准，不采信处置表自述）

- **f0006（minor）已消除。** `standalone_agent_host.kt:631` 改用 `connectFailedPeripheralSnapshot(it, connectOutcome)`，该 helper（`:2485-2493`）由 `disconnectedPeripheralSnapshot` 派生，固定 `connected=false`、`hidReady=false`、`bleHidReady=false`、`transport=NONE` 并保留 `linkSummary/lastError`；`BleHogpReadinessAndReconnectTest` 的 `gatt connect failure clears the previous transport instead of keeping ble_gatt` 用 stale `BLE_GATT` 快照断言结果为 `NONE`，实测通过。同形分叉已无残留：全仓 `it.copy(connected = false` 只剩统一 helper。
- **f0007（minor）已消除。** `usb_cdc_transport.kt:215-239`：先 `open=false` → `join(CLOSE_JOIN_MS=600)` → 仍存活才 `endpoint.close()` 并 `join(CLOSE_FORCE_JOIN_MS=200)` → 末尾幂等 `endpoint.close()`。正常 200ms 轮询下读线程在 join 内退出，不再与在途 `bulkTransfer` 重叠；`UsbCdcTransportTest` 的 `close joins the reader before closing the endpoint`（`:320`）与 `close force closes the endpoint when a read never honours the timeout`（`:358`）分别覆盖两条路径，实测通过。重复 `endpoint.close()` 由端点幂等契约承担（`AndroidUsbSerialEndpoint.close()` 先取空 `connection` 再释放）。
- **f0008（minor）已消除。** `ble_hid_client.kt:53` 新增 `onSessionLost`，`:281-292` 的 `markDisconnected()` 只在 `authenticated && !closing` 时回调，且回调在 `stateLock` 外执行；`standalone_agent_host.kt:487-508` 的 `handleWiredSessionLost()` 先发布 `disconnectedPeripheralSnapshot(…,"usb_session_lost")`，再按 `source.isAttached()` 选择重建有线会话或 `detachWiredControl()` 回退，重建失败还会补一次 `restoreBleAfterWired`；`activeControlTransport()`（`:1631`）改以 `client.connected` 判定。`UsbCdcDualModeHostTest` 的 `dead wired session is re-established without replug`（`:422`）断言失活后拿到新 client 且出现第二次 `hello`，实测通过。
- **f0009（Round 3 真机缺陷，critical）已修，且不是表面补丁。** 单一真源成立：全仓 `kWakeList` 只在 `hid_bridge.ino:550-552` 应答，`wake_set` 校验只在 `requestWakeChange()`（`:884-895`）经 `wake_commands.h:28-36` 的 `planWakeSwitch()` 完成，USB（`:627-644`）与 GATT（`:1045-1052`）都汇入同一函数，`ota.blocksCommand` 在两侧各自前置（`:629`、`:1046`），因此两通道无法分叉。`ENABLE_VOICE=0`：`wakeCatalog()`（`:530-536`）恒返回 `nullptr` → `wakeCatalogReply()` 给 `err voice unavailable`，`wake_set` 走 `:556` 同串；宿主探针 `usb_cdc_wake_commands` 以 `-DENABLE_VOICE=0` 编译并断言 `["ok hello","1 err voice unavailable","2 err voice unavailable","3 ok"]`，实测通过。延迟回复：`PendingWakeReply.channel` 标记归属通道，`replyToWakeChange()`（`:897-921`）对 USB 只写「仍挂载且已鉴权」的会话，`serviceUsbControl()`（`:687-702`）在拔出/挂起时若 `channel==kUsbCdc` 立即清空槽位，故不存在悬空回包；槽位只存 `String`+整数+枚举，无指针，无 use-after-free。BLE 语义逐字节不变：`runGattCommand` 里旧的 `wake_list` 分支被删除后由 `runCommonCommand` 给出同串（`"ok " + selection->list()`），`wake_set` 的校验顺序（不可用 > 未知词 > 在途）与 `session=epoch`、`link` 门禁、回复文案全部与 Round 2 前一致，唯一差异正是要求的 `ENABLE_VOICE=0` 镜像从 `err unknown command` 改为 `err voice unavailable`。
- **f0010（Round 3 真机缺陷，important）已修。** `protocol.h:26-32` 将 `kSwipeMsMax` 抬到 5000 并 `static_assert(kSwipeMsMax == kHoldMsMax)`；滑动实现（`hid_bridge.ino:452-476`）报告数仍为 `min(moveReports(…,64), AbsMouse::MAX_REPORTS=250)` 再 `min(reports, max(1, duration/floorMs))`，5000ms 下 usb 档 `duration/2=2500`、ble 档 `duration/12=416` 都被 250 截断，报告数量上限未变；`duration * i / reports` 最大 5000×250=1.25e6、`(x2-a) * i / reports` 最大 32767×250≈8.19e6，均远低于 int32 上限，无溢出；每次 `waitWhileControlling(remaining)` 最多 10ms 一次检查 `controlConnected()/activePath()/hidReady()/handleControlDuringGesture()`，`reset` 与拔线都能在毫秒级中断并 `releaseAtPosition()`，按下总时长被 `duration` 硬性封顶，不存在无界长按。真机证据 `evidence/round3_mac_serial_wake_swipe.txt`：2500 → `3 ok`、5000 → `4 ok`、5001 → `5 err usage`；探针 `swipe_max_duration` 断言首末报告间隔与 5000ms 相差 ≤2ms。

### Findings（本轮新增）

### t0149_code_f0011 - AC-0005 叙述引用的 `getevent` 轨迹未收录于所引证据，且方向与记录的滑动相反

- 严重度：minor
- 锚点：文档与证据不一致（`[deploy]` AC 的可信度细节；不影响 AC 主体成立）
- 位置：`docs/tasks/t0149_usb_cdc_dual_mode_transport/task.md:34`；`docs/tasks/t0149_usb_cdc_dual_mode_transport/progress.md:74`；对照 `docs/tasks/t0149_usb_cdc_dual_mode_transport/evidence/round3_c2c_otg.txt`、`evidence/round3_c2c_otg_bt_off.txt`
- 问题：两处正文都写「`getevent` 记录 22937→9830（700→300 归一化）、历时 400ms、约 200 个平滑报告、正常 `BTN_TOUCH UP`」，并把它挂到上述两份证据文件上；但两份证据只含 `dumpsys input` 归类、`/v1/peripheral` JSON、点击前后文本与滑动前后焦点，没有任何 `getevent` 转录。且数值方向自相矛盾：证据记录的滑动是 `swipe(500,30)->(500,700)`（向下拉通知栏），归一化应为 y 约 0.03→0.70（raw 约 983→22937），而正文写的 22937→9830 是向上滑。核对路径：直接读两份证据文件即可确认缺项与方向不一致。
- 建议：把产生该轨迹的 `getevent` 原始输出补进 `evidence/round3_c2c_otg_bt_off.txt`（或新增 `round3_c2c_otg_getevent.txt`），或删掉该句只保留「焦点 launcher→NotificationShade」这条已入库的旁证；AC-0005 的主体结论（蓝牙关闭下 `transport=usb_cdc` + 真实点击/滑动生效）不依赖该句。

### t0149_code_f0012 - 手势期间收到「已鉴权会话的 hello」时只中断不回包，客户端将等到 8s 超时

- 严重度：minor
- 锚点：行为缺陷（新增 USB 手势内控制路径的回复缺口）；与 `handleUsbLine()` 及 BLE 同名分支不一致
- 位置：`src/firmware/hid_bridge/hid_bridge.ino:663-666`（`handleUsbControlDuringGesture()` 中 `if (out.releaseRequired) { releaseAll(); interrupted = true; continue; }`），对照 `:612-622`（`handleUsbLine()` 对 `releaseRequired` 只做 `releaseAll()` 后继续输出回复）与 `:263-285`（BLE 手势路径对非命令帧仍 `notifyReply(out.reply, handle)`）
- 问题：`GattControlSession::feed()` 在「已鉴权 + 收到 `hello`」时置 `releaseRequired=true` 并给 `ok hello`（`control_session.h:65-74`）。USB 手势路径把 `releaseRequired` 判断放在回包之前并 `continue`，于是这一帧的 `ok hello` 永远不发出；Android `UsbCdcTransport.writeCurrent()` 的 `HANDSHAKE_SLOT` 只能等 `replyTimeoutMs=8000` 后抛 `HidLinkException("USB 回复超时")`，并把链路记为失败。触发条件很窄（客户端本地鉴权状态与固件不一致且恰在手势在途时补发 `hello`），故记 minor；非手势路径与 BLE 路径都不丢这一帧，属同形逻辑的通道间分叉。
- 建议：把 `releaseRequired` 分支改成「先 `releaseAll()` 并置 `interrupted=true`，再落到下面的非命令分支输出 `usbReplyFrame(out)`」（即去掉 `continue`，只保留 `if (out.kind != kCommand)` 的打印），与 `handleUsbLine()` 对齐。

### 结论

- 前轮 finding 复核：f0006、f0007、f0008 已消除（证据见上，含代码逐行核对与两条独立复跑门禁）；Round 3 真机缺陷 f0009、f0010 已修且修在真源（共享决策函数 + 常量对齐），不是就地打补丁。
- 本轮新发现：2 条（0 critical / 0 important / 2 minor）。
- 未进表的提示：
    - 文件过大：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 2506 行（本 task 净增约 298 行，实现源码阈值 800）；`src/firmware/hid_bridge/hid_bridge.ino` 1219 行（本轮再 +54）；`tests/unit/firmware_sketch_probe.cpp` 634 行（测试阈值 600）。均为既有单体文件，本 task 继续堆大，建议后续按「USB 有线会话」拆出宿主装配与 CDC 分发，不阻断。
    - 圈复杂度：`handleUsbControlDuringGesture()`（`hid_bridge.ino:649-685`）近似 CC 11（1 + for + 4×if + 2×continue 分支 + reset/else），`handleUsbLine()` 近似 CC 9，均在提示阈值 10 附近；未因复杂度产出缺陷，不出 finding。
    - `wiredAdvertisingSuppressed()`（`:1077-1082`）的 `usbControl.authenticated() ||` 仍是死分支（`activePath()` 在 `tud_mounted() && !tud_suspended()` 时恒为 `kUsbAbs`），且该函数在 `loop()` 里被调用两次（`:1084`、`:1143`）值相同；与 README/architecture 的「会话已鉴权或 usb_abs 就绪」表述不一致，属 Round 2 遗留提示，未产出可观测缺陷。
    - `wakeReply` 的 USB 分支只校验 `attached() && authenticated()`，没有会话世代标识（BLE 分支有 `link + session epoch`）：理论上若「拔出未被 `serviceUsbControl()` 观测到」且新主机在同一音频切词窗口内完成 `hello`，延迟回复会写到新会话。实际拔出/挂起每轮 `loop()` 都会轮询 `tud_mounted()/tud_suspended()` 并清空槽位，窗口不可达，仅记录设计不对称，不出 finding。
    - USB 手势路径的 `err gesture busy` 分支仍无 `keepReply()`（`:680-682`，BLE 同名分支有），USB 上 `result <id>` 无法回放被拒手势；Round 1/2 已两次提示，本轮仍未处理，仍为 minor 级一致性缺口。
    - Wi-Fi TCP 通道：`wake_list` 已随 `runCommonCommand` 生效，但 `wake_set` 在语音可用时仍落到 `runInputCommand` 的 `default` 回 `err unknown command`（无传输可承载延迟回复）。TCP 是调试通道且本 task 范围只含 USB CDC + BLE，记为范围外观察。
    - 范围纪律（正向证据）：diff 未触碰 `abs_mouse.h` / `dual_hid.h`（无 HID 描述符改动）、无 `canPerformGestures` / `dispatchGesture` 注入、无 `Settings.Secure` 与输入法/账号等用户设置写入；`AiOuAccessibilityService.kt` / `MainActivity.kt` 各只加一行 `ensureUsbWatcher(applicationContext)`；诊断输出全部改走 `Serial0`，CDC 端口只剩 `<id> ok|err` 协议行（`hid_bridge.ino:593-705` 全部为回复，无日志）。
- 总体判断：Round 1 的两条 important、Round 3 的真机 critical/important 均已真实消除，本轮无新的 critical / important，只剩 2 条 minor 且都不影响 AC 语义；AC-0005 的 `[deploy]` 证据（C-to-C 直连 + 系统蓝牙关闭 + `transport=usb_cdc` + 真实点击/滑动）已入库，回退分支按用户选定豁免并转 t0153，故本轮判 PASS。
- 系统性 follow-up：AC-0005 的 BLE 回退真机补证已由旁支草稿 `t0153_usb_cdc_otg_device_verify` 承接（`task.py list` 可见，status=draft），无需另立；f0011 属本 task 证据文件补录范围，f0012 属本 task 返工范围。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`pytest tests/unit -q` 458 passed；`test_firmware_sketch.py` 的 `usb_cdc_session_and_framing`（分包/粘包、`in_mode usb_abs` 点击、`in_mode ble_rel` 路径拒绝、`status.transport=usb_cdc`）、`usb_cdc_overlong_rejected`（512 上限）、`usb_cdc_reset_interrupts_gesture`（手势内 `reset` 回 `2 ok` 且 `held=0`）、`usb_cdc_detach_releases_and_deauths`（`held_unplug=0`、重插后 `2 err auth`）逐条复跑通过；`usb_cdc.h:37-57`、`hid_bridge.ino:612-702` 代码路径逐行核对。
- AC-0002：TICK-VALID，re_verified。`usb_cdc_adv_silence_and_restore` 断言 `adv_ble_only=1 / adv_wired=0 / adv_unplug=1` 且复跑通过；`ble_hid.h:252-300` 只截断 `advAllowed`，`pairing_.shouldAdvertise` 与握手看门狗不受影响。
- AC-0003：TICK-VALID，re_verified。Gradle 七个测试类 BUILD SUCCESSFUL；`UsbCdcTransportTest` 12 条覆盖握手/`status`/无蓝牙 `USB_ABS` 点击滑动、超长、超时、短写、拔线、带号拒绝分派、失活静默重鉴权、设备消失自检、`writeEmergency` 不等待、先 join 后关闭；有线装配（`installControlStackLocked`，`standalone_agent_host.kt:2255-2290`）不触达 `BluetoothAdapter`。
- AC-0004：TICK-VALID，re_verified。`UsbCdcDualModeHostTest` 15 条复跑通过：ATTACHED 广播自动接管且接管后零 BLE 写、冷启动对账先跑空再断言广播路径、非 Espressif 不取端点、缺失/无关 `EXTRA_DEVICE` 不断链、两条回退分支、握手失败恢复、有线期拒绝并行 GATT、失活会话无拔插自动重建。
- AC-0005：TICK-VALID，trust_prior。依赖真机 OTG 与系统蓝牙开关，无法在 reviewer 环境复现；核实的是实施侧证据本身：`evidence/round3_c2c_otg.txt` 有 `dumpsys usb` 的 `TinyUSB Device`/`data_role=host`、`dumpsys input` 的 `TOUCH | TOUCH_MT | EXTERNAL`、`/v1/peripheral` 的 `connected=true/mode=usb_abs/transport=usb_cdc/hid_ready=true/ble_hid_ready=false`；`evidence/round3_c2c_otg_bt_off.txt` 有 `bluetooth_on 1→0` 后的同一快照、点击导致测试 App 首页→列表页、`swipe(500,30)->(500,700)` 导致焦点 launcher→`NotificationShade`。回退 BLE 分支按 `task.md:35` 记录的用户豁免（2026-12-10T05:26:00+08:00）以 `UsbCdcDualModeHostTest` 拔线拆链+回退单测替代，真机补证转 `t0153`；该句 `getevent` 轨迹无对应转录，另记 f0011（不影响本 AC 主体）。

coverage = 4 / 5

verdict: PASS

## Round 4 (2026-12-10T05:58:36+08:00)

reviewed_scope: 0399f0d3477c538d

本轮派审时工作区已冻结（`git status --porcelain` 全为 staged，`^ M` / `^??` 计数为 0）。审查期间 test 轴 Round 4 的返工于 2026-12-10T05:56:30+08:00 落盘：`evidence/round3_c2c_getevent.txt:3` 抬头由「系统蓝牙关闭期」改为「同一 C-to-C 直连期，系统蓝牙此时仍开启，早于 04:57:22 的 `svc bluetooth disable`」（对应新增处置行 `progress.md:136` `t0149_test_f0010|minor|已修`），事件正文与数值逐字未变。改后复检仍全为 staged、无 unstaged / untracked 交付文件；指纹按改后最终状态重算为 `0399f0d3477c538d`（派审值 `1c6f88a58ed133c9` 对应改前内容，仅差该抬头一行）。本节结论基于改后内容，f0011 的数值核对已在改后文件上重做。仅有 `src/firmware/hid_bridge/.scratch/`、`src/firmware/hid_bridge/build/`、`src/app/src/main/assets/firmware/` 下的本地产物，三者均被 `.gitignore` 覆盖、不进指纹。独立复验命令与结果：

- `~/.local/bin/pytest tests/unit -q` → 459 passed
- `~/.local/bin/pytest tests/unit/test_firmware_sketch.py -q` → 18 passed（12 条既有 + 6 条 USB CDC，含新增 `test_usb_cdc_answers_hello_sent_during_an_in_flight_gesture`）
- `JAVA_HOME=… ANDROID_HOME=… ./src/gradlew -p src :app:testDebugUnitTest --tests '*UsbCdcTransportTest' --tests '*UsbCdcDualModeHostTest' --tests '*UsbPeripheralWatcherTest' --tests '*BleHidClientTest' --tests '*HidProtocolTest' --tests '*BleHogpReadinessAndReconnectTest' --tests '*OpenApiServerTest' --console=plain` → BUILD SUCCESSFUL
- `git diff --check` 无告警
- 红灯复现（不改仓库，`hid_bridge.ino` 复制到临时目录后把 f0012 修复回退为 `releaseAll(); interrupted = true; continue;`，其余参数与 fixture 一致编译探针）：`usb_cdc_hello_during_gesture` 只输出 `ok hello` / `1 err gesture interrupted`（缺第二条 `ok hello`，`held=0`），修复后为 `ok hello` / `ok hello` / `1 err gesture interrupted`。用例确实能区分修复，不是恒真断言。

### 前轮 finding 复核（delta，以当前 diff 为准）

- **f0012（minor）已消除。** `hid_bridge.ino:662-673`：`releaseRequired` 分支只做 `releaseAll()` + `interrupted = true`，随后落到 `:670` 的 `out.kind != kCommand` 回复分支（`usbReplyFrame(out)` → 裸 `ok hello`），与空闲路径 `:619-624` 同序；`reset` 分支（`:675-680`）与「其余命令回 `err gesture busy`」分支未被改动，`usb_cdc_reset_interrupts_gesture` 仍断言 `1 err gesture interrupted` + `2 ok`。无重复释放：`GattControlSession::feed()` 只对 `hello`（`control_session.h:65-81`）与 `timedOut`（`:86-92`）置 `releaseRequired`，两者都不是 `kCommand`，因此不会同时进入 `reset` 分支再做一次 `releaseAll()`（且 `releaseAll()` 幂等）。释放语义保持：探针断言 `held=0` 且末帧 tip-up；真板转录 `evidence/round3_review_mac_serial_hello_gesture.txt` 的 `+5778.1ms <<< ok hello` 后紧跟 `+5778.4ms <<< 2 err gesture interrupted`，与宿主探针顺序一致。
- **f0011（minor）已消除。** `evidence/round3_c2c_getevent.txt` 与正文逐项对得上（我按内容复核，不只看文件存在）：`ABS_MT_POSITION_Y` 实际 201 条（第 202 处匹配是文件头说明行）、首值 `0x5999`=22937（对应 y=700）、末值 `0x2666`=9830（对应 y=300）、事件时钟 `35058.924422` → `35059.324238` = 399.8ms、末尾 `BTN_TOUCH UP` + `TRACKING_ID ffffffff` 齐备，方向与 `swipe(500,700)->(500,300)` 上滑一致；`task.md:34` 与 `progress.md:74` 均改为引用该文件并明示「不属于下拉通知栏那次滑动」，下拉只以 `round3_c2c_otg_bt_off.txt` 的 `focus launcher→NotificationShade` 为证（该文件里 `bluetooth_on 1→0`、`transport=usb_cdc`、`tap(500,450)` 首页→列表页、`swipe(500,30)->(500,700)` 焦点切换均可查）。该文件抬头在审查期间被更正（`:3` 由「系统蓝牙关闭期」改为「系统蓝牙此时仍开启，早于 04:57:22 关蓝牙」，见 `progress.md:136` 的 `t0149_test_f0010` 处置行）；更正后与 `task.md:34`、`progress.md:74` 一致——两处均未声称该上滑发生在关蓝牙之后，BT 关闭侧仍由 04:57:22 之后的 tap 与下拉焦点切换独立支撑。
- **harness 重构（test 轴 `t0149_test_f0009` 的修复物，本轮从实现层复核）：成立。** `tests/unit/firmware_harness.py:25-38` 的闭包实跑得到 18 个本地头（`abs_mouse.h` … `wake_commands.h` + `voice_service.h`/`voice_session.h`/`wake_selection.h`/`mic_probe.h`），严格覆盖两份被删清单的并集（原 `test_firmware_ble_touch.py` 12 头、`test_hid_session_firmware.py` 16 头）并补上本 task 新增的 `usb_cdc.h`、`wake_commands.h`；两份 harness 仍各自写随机 `HID_TOKEN` 的 `secrets.h`（`firmware_harness.py:15` 的 `_GENERATED` 排除确保不会被 firmware 目录那份真令牌覆盖），`git diff` 里不存在第三份硬编码头清单，也没有 harness 改为复制更少的集合（是严格超集，不掩蔽编译错误）。两套 fixture 复跑全绿。
- **`t0149_code_f0009`（wake 通道，Round 3 critical）与 `f0010`（swipe 时长）** 本轮 diff 未再改动，复核结论沿用前轮（共享 `wake_commands.h` 单源、`kSwipeMsMax=5000` + `static_assert` 仍在），不重开。
- **Round 3 处置表与报告一致。** `progress.md:126` `t0149_code_f0009|critical|已修`、`:127` `t0149_code_f0010|important|已修`、`:128` `t0149_test_f0008|minor|撤回`（理由写明：sketch 探针固定 `ENABLE_VOICE=0`、成功分支由 `firmware_wake_probe.cpp` 与真机转录覆盖、AC-0001~0004 未列 wake 指令）、`:129` `t0149_test_f0009|已修`、`:130` `t0149_code_f0011|已修`、`:131` `t0149_code_f0012|已修`；fix_ref 指向的文件/行号均可对到当前工作区，无「已修」却无对应改动的情形。

### Findings（本轮新增）

无（0 条）。

### 结论

- 前轮 finding 复核：f0011、f0012 已消除（证据见上，含红灯复现）；`t0149_test_f0009` 的 harness 重构从实现层复核成立；`t0149_code_f0009`/`f0010` 未被本轮改动，沿用已消除结论。前轮无未解决 critical / important。
- 本轮新发现：0 条。
- 未进表的提示：
    - 文件过大（阈值 800 / 600，仅提示）：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 2506 行、`src/firmware/hid_bridge/hid_bridge.ino` 1221 行、`tests/unit/firmware_sketch_probe.cpp` 647 行（测试阈值 600）；均为既有单体文件，本 task 继续堆大，建议后续按「USB 有线会话」拆出宿主装配与 CDC 分发，不阻断。新增的 `firmware_harness.py` 仅 45 行，`usb_cdc_transport.kt` 256 行，均未超阈值。
    - 圈复杂度：`handleUsbControlDuringGesture()`（`hid_bridge.ino:649-686`）近似 CC 11、`handleUsbLine()` 近似 CC 9，仍在提示阈值 10 附近；本轮修复（去掉 `continue` 改落回复分支）未再加分支，未产出缺陷，不出 finding。
    - `firmware_harness.py:12-16` 的模块 docstring 与实现有偏差：文档称「引用不存在的头会在 harness 这里带名字失败」，但 `:31-35` 对不存在的本地头直接 `continue`（实测：注入 `#include "usb_cdc_missing.h"` 后闭包不报错、不复制）。实际失败点退到编译器（`fatal error: usb_cdc_missing.h: No such file or directory`），仍是红灯、不会静默绿，故只记提示；若要严格对齐文档语义，可在 `_local_include_closure()` 里对 `FIRMWARE_DIR / name` 不存在且不在 `-I` 桩目录的情况显式 `raise`。
    - `progress.md:88` 部署段的两处构建数字已过期：正文写刷机镜像 app `1,242,204 B`、内置镜像 `1,242,352 B`/SHA `872337dd…`，而当前 `build/unified/hid_bridge.ino.bin`、`src/app/src/main/assets/firmware/firmware.bin` 与 `manifest.json` 三者一致为 `1,242,320 B`/SHA `8dcc1b7c…`，`evidence/round3_review_mac_serial_hello_gesture.txt` 也写 `1,242,320 B`。属实施笔记的数字漂移（资产目录本身已被 gitignore、由 `sync_firmware_asset.py` 生成，不影响交付与 AC-0005 证据链），建议收尾时校正正文。
    - Round 1~3 遗留的小一致性问题仍在（均未产出可观测缺陷、不阻断）：USB 手势路径 `err gesture busy` 分支（`hid_bridge.ino:681-684`）无 `keepReply()`（BLE 同名分支有），USB 上 `result <id>` 无法回放被拒手势；`wiredAdvertisingSuppressed()`（`:1079-1083`，死析取在 `:1082`）的 `usbControl.authenticated() ||` 仍是死析取，且 `loop()` 中同值重复求值两次。
    - 范围纪律（正向证据）：本轮 delta 只落在 `src/firmware/hid_bridge/hid_bridge.ino`（手势内回包顺序）、`tests/unit/firmware_harness.py` 及两份 harness 的清单替换、证据文件与 `task.md`/`progress.md`；未触碰 Kotlin 侧、HID 描述符、`canPerformGestures` 与任何用户设置。
- 总体判断：Round 3 的两条 minor 已在真源修复且红灯可复现，harness 重构真实消除重复清单，本轮无新的 critical / important / minor；AC-0005（`[deploy]`）在记录的用户豁免（2026-12-10T05:26:00+08:00，BLE 回退真机补证转 `t0153`）下证据链自洽，故本轮判 PASS。
- 系统性 follow-up：无新增。AC-0005 的 BLE 回退真机补证仍由旁支草稿 `t0153_usb_cdc_otg_device_verify` 承接（`task.py list` 可见，status=draft）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`pytest tests/unit/test_firmware_sketch.py -q` 18 passed，其中 `usb_cdc_session_and_framing`（分包/粘包、`in_mode usb_abs` 点击、`in_mode ble_rel` 路径拒绝、`status.transport=usb_cdc`）、`usb_cdc_overlong_rejected`（512 上限）、`usb_cdc_reset_interrupts_gesture`（手势内 `reset` 回 `2 ok` 且 `held=0`）、`usb_cdc_detach_releases_and_deauths`（`held_unplug=0`、重插后 `2 err auth`）逐条复跑通过；`usb_cdc.h:41-61`（`feed`/`takeLine`）、`hid_bridge.ino:612-687` 代码路径逐行核对。
- AC-0002：TICK-VALID，re_verified。`usb_cdc_adv_silence_and_restore` 断言 `adv_ble_only=1 / adv_wired=0 / adv_unplug=1` 且复跑通过；`hid_bridge.ino:1079-1083` 只把 `advertisingSuppressed` 交给 `bleHid`，`ble_hid.h` 侧不触碰 `PairingWindow` 与握手看门狗。
- AC-0003：TICK-VALID，re_verified。`./src/gradlew :app:testDebugUnitTest`（七个类）本轮重新执行 BUILD SUCCESSFUL；`UsbCdcTransportTest` 覆盖握手/`status`/无蓝牙 `USB_ABS` 点击滑动、超长、超时、短写、拔线、带号拒绝分派、失活静默重鉴权、设备消失自检、`writeEmergency` 不等待、先 join 后关闭；有线装配（`installControlStackLocked`）不触达 `BluetoothAdapter`。
- AC-0004：TICK-VALID，re_verified。`UsbCdcDualModeHostTest` 与本轮同一 Gradle 命令复跑通过：ATTACHED 广播自动接管且接管后零 BLE 写、冷启动对账、非 Espressif 不取端点、缺失/无关 `EXTRA_DEVICE` 不断链、两条回退分支、握手失败恢复 BLE、有线期拒绝并行 GATT、失活会话无拔插自动重建、拔线清理指针栈且无并发双写。
- AC-0005：TICK-VALID，trust_prior。真机 OTG + 系统蓝牙开关无法在 reviewer 环境复现，依赖实施侧证据并做内部一致性核对：`evidence/round3_c2c_otg.txt`（`dumpsys usb` 的 `TinyUSB Device`/`data_role=host`、`dumpsys input` 的 `TOUCH | TOUCH_MT | EXTERNAL`/`INPUT_PROP_DIRECT`）、`evidence/round3_c2c_otg_bt_off.txt`（`bluetooth_on 1→0` 后 `transport=usb_cdc`、`tap(500,450)` 首页→列表页、`swipe(500,30)->(500,700)` 焦点 launcher→`NotificationShade`，即本 AC 要求的点击与滑动都在关蓝牙之后）、`evidence/round3_c2c_getevent.txt`（201 条 `ABS_MT_POSITION_Y`、22937→9830、399.8ms、`BTN_TOUCH UP`；是 04:55:43 独立上滑用例，抬头已改正为「蓝牙此时仍开启」，只证触摸轨迹与 tip-up，不承担 BT 关闭前提）；回退 BLE 分支按 `task.md:35` 的用户豁免（2026-12-10T05:26:00+08:00）以 `UsbCdcDualModeHostTest` 拔线拆链+回退单测替代，真机补证转 `t0153`。

coverage = 4 / 5

verdict: PASS

## Round 5 (2026-12-10T06:05:43+08:00)

reviewed_scope: 04e1cf7a96dd0abc

本轮开始时指纹即派审值 `0399f0d3477c538d`（06:00 重算一致）。审查期间主 agent 于 06:04:35–36 做过一次 docs 排版/数字校正（非本 reviewer 操作），故本节 `reviewed_scope` 取校正后重算值。工作区：`git status --porcelain` 53 条中除本报告（reviewer 追加，指纹排除）外全部 staged，`git diff`（unstaged）无源码/测试改动、无 untracked；指纹经 `repo_task.monitoring.review_scope_fingerprint('671ead5abbf4bc17ac4cee50bec452a90cf639d7','docs/tasks/t0149_usb_cdc_dual_mode_transport')` 重算为 `04e1cf7a96dd0abc`，与本节 `reviewed_scope` 行一致。证据抬头与 `progress.md` 摘要的措辞修正在 Round 4 落盘前已完成并被其审查（Round 4 的 AC-0005 行已引「抬头已改正为『蓝牙此时仍开启』」），Round 4 之后除下述 06:04 docs 校正与本报告自身外无内容变化。

### 交付内容与 Round 4 的差值（确认无源码/测试改动）

- 文件 mtime：`src/` 与 `tests/` 下全部交付文件最新修改时间为 2026-12-10T05:32:54（`hid_bridge.ino`）与 05:40:27（`docs/blueprint/testing.md`）；更晚的只有证据/笔记/报告类文件（`evidence/round3_c2c_getevent.txt` 05:56:30、`review_test.md` 05:55:07、本报告上一轮 05:57:02）与 06:04 的 docs 校正（`progress.md` 06:04:35、`task.md` 06:04:36）。
- 06:04 docs 校正（非本 reviewer 操作，已在判定前逐项核对）：
    - `task.md`：仅 AC-0005 三条子条目的列表缩进 2→4 空格。用 git 不可达对象中上一版 blob（`da4cb852224ae661abbd044dc9fd5b48d1ba58d2`）与当前逐字 diff，除缩进外无差异；AC 文本、`- [x]` 打勾、豁免记录、就绪态说明全部未变 → 不构成 AC 变更，不触发契约区 drift。
    - `progress.md`：段间空行插入 + 部署数字校正（app 1,242,204→1,242,168 B、内置镜像 1,242,352→1,242,320 B、SHA `872337dd…`→`8dcc1b7c…`），即 Round 4 提示项「`progress.md:88` 数字漂移」的处置；另「收尾报告」的 review 摘要行预先写入「Round 5 双轴 PASS」（自述声明，不构成本报告依据）。
    - `progress.md` 属指纹排除的过程文件，`task.md` 属审查范围，故指纹由 `0399f0d3477c538d` 变为 `04e1cf7a96dd0abc`。
- 行数与 Round 4 记录逐项相同：`standalone_agent_host.kt` 2506、`hid_bridge.ino` 1221、`firmware_sketch_probe.cpp` 647、`usb_cdc_transport.kt` 256、`firmware_harness.py` 45。
- Gradle 侧独立证据：先以原命令执行得到 `:app:testDebugUnitTest FROM-CACHE`（输入哈希与 Round 4 一致，等价于 Kotlin/测试源逐字节未变）；删除 `test-results` 并加 `--no-build-cache` 强制真跑后 `BUILD SUCCESSFUL in 22s`，7 个类 104 tests / 0 failures / 0 skipped（`UsbCdcTransportTest` 16、`UsbCdcDualModeHostTest` 14、`BleHogpReadinessAndReconnectTest` 15、`BleHidClientTest` 17、`HidProtocolTest` 9、`OpenApiServerTest` 30、`UsbPeripheralWatcherTest` 3）。
- 固件侧复跑：`~/.local/bin/pytest tests/unit -q` → 459 passed in 376.58s，与 Round 4 同数。
- 前轮修复锚点仍在原位：`hid_bridge.ino:664-670`（`releaseRequired` 先释放后落回复分支，f0012）、`protocol.h:31-32`（`kSwipeMsMax=5000` + `static_assert(kSwipeMsMax == kHoldMsMax)`，f0010）、`wake_commands.h:20`/`:28`（f0009 单源）。
- `git diff --check` 无告警。结论：本轮 delta 不含任何生产代码或测试代码改动。

### 证据抬头纠正（测试轴 `t0149_test_f0010`）事实核对

- `evidence/round3_c2c_getevent.txt:3` 现写「同一 C-to-C 直连期，系统蓝牙此时仍开启，早于 04:57:22 的 `svc bluetooth disable`」。三份证据时间戳自洽：`round3_c2c_otg.txt:2` = 04:56:23（C-to-C 直连期、无蓝牙操作）、`round3_c2c_otg_bt_off.txt:2-3` = 04:57:22 且 `bluetooth_on(before): 1 -> (after svc disable): 0`、getevent 属 04:55:43 那次上滑。因此「04:55:43 早于 04:57:22 关蓝牙时点」成立；「仍开启」由 `bt_off` 的关前读数 `1` 推定（该时点无单独蓝牙状态采样，属保守推断，方向不会把该上滑算进关蓝牙窗口）。
- 抬头其余数值与转录正文逐项对得上（不只看文件存在）：`ABS_MT_POSITION_Y` 事件 201 条（`grep -c` 得 202，多出的 1 处是抬头第 6 行说明），首值 `0x5999`=22937（y=700）、末值 `0x2666`=9830（y=300），事件时钟 `35058.924422` → `35059.324238` = 399.8ms，末尾 `BTN_TOUCH UP` 与 `ABS_MT_TRACKING_ID ffffffff` 齐备；方向向上（raw y 递减），与 `swipe(500,700)->(500,300)` 一致，第 8-9 行明示不属于 `round3_c2c_otg_bt_off.txt` 的下拉。
- `progress.md:146` 结果摘要已无「BLE 回退待验证」pending 说法，改为「拔线回退 BLE 分支经 2026-12-10 用户豁免、以宿主单测替代，真机回退留 t0153」，与 `task.md:35` 的豁免记录（2026-12-10T05:26:00+08:00）及 `progress.md:156` 一致；处置表 Round 4 表含 `t0149_test_f0010|minor|已修`（`progress.md:139`）。

### 前轮 finding 复核（delta）

- Round 1~4 的 code finding（f0001~f0012）本轮未被改动，复核结论沿用：f0001/f0002（important）、f0009（critical）、f0010（important）已消除；f0003/f0004/f0005/f0006/f0007/f0008/f0011/f0012 已消除。依据是上节「无源码改动」与三个原位锚点。
- `t0149_test_f0010`（测试轴，证据抬头）本轮从实现层复核：抬头与实际时间线不再冲突，未引入新的数值或方向矛盾，视为已消除。

### Findings（本轮新增）

无（0 条）。

### 结论

- 前轮 finding 复核：见上；无未解决 critical / important。
- 本轮新发现：0 条。
- 未进表的提示：
    - 文件过大（阈值 800 / 600，仅提示，行数与 Round 4 相同）：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 2506、`src/firmware/hid_bridge/hid_bridge.ino` 1221、`tests/unit/firmware_sketch_probe.cpp` 647；建议后续按「USB 有线会话」拆出宿主装配与 CDC 分发，不阻断。
    - 圈复杂度：`handleUsbControlDuringGesture()`（`hid_bridge.ino:649-686`）近似 CC 11、`handleUsbLine()` 近似 CC 9，本轮未新增分支，不出 finding。
    - 证据完整性细节（非本轮 delta，未产出行为缺陷）：`task.md:34` 与 `progress.md:77` 的 AC-0005 叙述都写 `dumpsys input` 归类含 `INPUT_PROP_DIRECT`，但 `evidence/` 下无任何文件含该属性（`grep -rn "INPUT_PROP\|Sources" evidence/` 为空，`round3_c2c_otg.txt:7-12` 只到 `Classes/Path/Enabled/Descriptor`）。触控归类由更强的行为证据支撑（`round3_c2c_getevent.txt` 的 `ABS_MT_POSITION_Y`/`BTN_TOUCH` 转录 + 真机 tap 使 App 首页→列表页），不影响 AC-0005；收尾时可在证据补一行 `INPUT_PROP_DIRECT` 或删掉该括注。
    - Round 4 提示的 `progress.md` 部署数字漂移已在 06:04 校正中修好（app 1,242,168 B、内置镜像 1,242,320 B、SHA `8dcc1b7c…`，与 `evidence/round3_review_mac_serial_hello_gesture.txt` 一致），该提示可销项；`progress.md` 「收尾报告」中预先写入的「Round 5 双轴 PASS」属实施侧自述，本报告按自己的复核结论独立给出 PASS，两者一致但互不作依据。
    - `progress.md:51` 的「2026-12-10 未竟项」仍保留早期计划「再拔线打开蓝牙验证 BLE 回退」，属带日期的历史日志段（早于 05:26 豁免决定），不是当前 pending 陈述，无需改动。
    - Round 1~4 遗留的小一致性问题仍在（未产出可观测缺陷，不阻断）：USB 手势路径 `err gesture busy` 分支（`hid_bridge.ino:681-683`）无 `keepReply()`；`wiredAdvertisingSuppressed()` 的 `usbControl.authenticated() ||` 为死析取且在 `loop()` 中重复求值。
    - 范围纪律（正向证据）：本轮 delta 只有证据抬头、实施笔记/收尾报告文字与 `task.md` 的 AC-0005 子条目缩进；未触碰任何源码、测试、HID 描述符或用户设置。
    - 门禁可见性（跨轴提示，未改他人报告）：`task.py review-status --task-dir docs/tasks/t0149_usb_cdc_dual_mode_transport` 现报 `overall=INCOMPLETE` / `review_scope=stale`，原因是测试轴 `review_test.md` 的 Round 5 行仍为 `reviewed_scope: 0399f0d3477c538d`（06:01 写入，早于 06:04 的 `task.md` 缩进校正）。本报告 Round 5 行 `reviewed_scope: 04e1cf7a96dd0abc` 与当前指纹一致（`repo_task.review.reviewed_scope('review_code.md')` 解析结果即 `04e1cf7a96dd0abc`）；测试轴刷新该行后 stale 自动消除，无需重审代码层。
- 总体判断：本轮 delta 与时间线自洽（证据抬头与 06:04 docs 校正均不改变任何 AC 语义），源码/测试相对 Round 4 零改动且门禁全绿，前轮无遗留 blocker，AC-0001~0005 判定成立，本轮判 PASS。本节 `reviewed_scope: 04e1cf7a96dd0abc` 已按 06:04 校正后的工作区重算并与当前状态一致。
- 系统性 follow-up：无新增。AC-0005 的 BLE 回退真机补证仍由旁支草稿 `t0153_usb_cdc_otg_device_verify` 承接（status=draft）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`pytest tests/unit -q` 本轮复跑 459 passed；`test_firmware_sketch.py` 的 `usb_cdc_session_and_framing`（分包/粘包、`in_mode usb_abs` 点击、`ble_rel` 路径拒绝、`status.transport=usb_cdc`）、`usb_cdc_overlong_rejected`（512 上限）、`usb_cdc_reset_interrupts_gesture`（手势内 `reset` 回 `2 ok` 且 `held=0`）、`usb_cdc_detach_releases_and_deauths`（`held_unplug=0`、重插后 `2 err auth`）、`usb_cdc_hello_during_an_in_flight_gesture` 均通过；`usb_cdc.h:37-57`、`hid_bridge.ino:612-686` 本轮重读未变。
- AC-0002：TICK-VALID，re_verified。`usb_cdc_adv_silence_and_restore` 断言 `adv_ble_only=1 / adv_wired=0 / adv_unplug=1`，随上述 459 passed 复跑通过；`hid_bridge.ino:1076-1081` 仍只把 `advertisingSuppressed` 交给 `bleHid`，不触碰 `PairingWindow` 与握手看门狗。
- AC-0003：TICK-VALID，re_verified。`--no-build-cache` 强制真跑 `:app:testDebugUnitTest`（7 类 104 tests / 0 failures / 0 skipped，BUILD SUCCESSFUL）；`UsbCdcTransportTest` 16 条覆盖握手、`status`、无蓝牙 `USB_ABS` 点击滑动、超长、超时、短写、拔线、带号拒绝分派、失活静默重鉴权、设备消失自检、`writeEmergency` 不等待、先 join 后关闭；有线装配（`installControlStackLocked`）不触达 `BluetoothAdapter`。
- AC-0004：TICK-VALID，re_verified。同一 Gradle 命令下 `UsbCdcDualModeHostTest` 14 条 + `UsbPeripheralWatcherTest` 3 条通过：ATTACHED 广播自动接管且接管后零 BLE 写、冷启动对账、非 Espressif 不取端点、缺失/无关 `EXTRA_DEVICE` 不断链、两条回退分支、握手失败恢复 BLE、有线期拒绝并行 GATT、失活会话无拔插自动重建、拔线清理指针栈且无并发双写。
- AC-0005：TICK-VALID，trust_prior。真机 OTG + 系统蓝牙开关无法在 reviewer 环境复现，依赖实施侧证据并做内部一致性核对：`evidence/round3_c2c_otg.txt`（`TinyUSB Device`/`data_role=host`、`TOUCH | TOUCH_MT | EXTERNAL`）、`evidence/round3_c2c_otg_bt_off.txt`（`bluetooth_on 1→0` 后 `transport=usb_cdc`、`tap(500,450)` 首页→列表页、`swipe(500,30)->(500,700)` 焦点 launcher→`NotificationShade`）、`evidence/round3_c2c_getevent.txt`（独立上滑，201 条 `ABS_MT_POSITION_Y`、22937→9830、399.8ms、`BTN_TOUCH UP`，抬头已与 04:57:22 关蓝牙时点对齐）；回退 BLE 分支按 `task.md:35` 用户豁免以单测替代，真机补证转 `t0153`。

coverage = 4 / 5

verdict: PASS

## Round 6 (2026-12-10T06:18:30+08:00)

reviewed_scope: 438807bcd17bd485

本轮为 `review_limit` 6 追加轮（`task.py show t0149`：`review_limit: 6`，note 记明 md_format 缩进规范化导致指纹失效、用户批准第 6 轮）。工作区冻结成立：`git status --porcelain` 全部为 staged（`M ` / `A `），未暂存改动与未跟踪交付文件均为 0；`git diff`（unstaged）为空。指纹以 `repo_task.monitoring.review_scope_fingerprint('671ead5abbf4bc17ac4cee50bec452a90cf639d7','docs/tasks/t0149_usb_cdc_dual_mode_transport')` 重算为 `438807bcd17bd485`，与派审值、本节 `reviewed_scope` 行三者一致（本报告自身属指纹排除文件）。

### 交付内容与 Round 5 的差值（确认无源码/测试改动）

- 全部跟踪文件中，mtime 晚于 Round 5 完成时刻（06:05:43）的只有 3 个：`task.md`（06:12:57）、`progress.md`（06:12:57）、本报告（06:12:58，指纹排除）。`src/`、`tests/` 下最后修改时间仍为 `tests/unit/test_hid_session_firmware.py` 05:33:38 与 `src/firmware/hid_bridge/hid_bridge.ino` 05:32:54，全部早于 Round 5。
- staged 源码/测试 diff（`git diff --cached -- src tests`，4084 行）SHA-256 为 `7ac89eea…a448b4f5`；Round 5 与本轮之间无 unstaged 行使该集合发生变化。
- Kotlin 侧强制真跑（删 `test-results` 后加 `--no-build-cache`）：`BUILD SUCCESSFUL in 23s`，7 类 104 tests / 0 failures / 0 errors / 0 skipped，逐类计数与 Round 5 完全相同（`UsbCdcTransportTest` 16、`UsbCdcDualModeHostTest` 14、`BleHogpReadinessAndReconnectTest` 15、`BleHidClientTest` 17、`HidProtocolTest` 9、`OpenApiServerTest` 30、`UsbPeripheralWatcherTest` 3）。
- 固件侧：`~/.local/bin/pytest tests/unit -q` → 459 passed in 185.22s，与 Round 5 同数。
- `git diff --check` 无告警。结论：本轮 delta 只落在 `task.md` 与 `progress.md` 的 AC-0005 叙述文字，无任何生产代码或测试代码改动。

### 两处 doc 更正的事实核对

- **(a) 缩进更正成立。** 当前 `task.md:34-36` 三条 AC-0005 子条目行首为 4 空格（`sed -n '33,37p'` 实测）。取 06:04 之前版本的 unreachable blob（`da4cb852224ae661abbd044dc9fd5b48d1ba58d2`，2 空格）与当前全文逐字 diff，差异全部落在该 3 行，且 AC-0001~AC-0005 的编号、正文与 `- [x]` 打勾逐字节未变（`grep` 复核 29-32 行仍为 `- [x] AC-000{1..4}`，33 行为 `- [x] [deploy] AC-0005`）→ 不构成 AC 语义变更，不触发契约区 drift。嵌套列表缩进 4 空格在父项文本起点（2 空格）右侧，符合 Markdown 嵌套列表与 `md_format` 要求；`task.py show t0149` 仍正常解析。
- **(b) `INPUT_PROP_DIRECT` 移除成立，但保留的另一半括注不成立。** `grep -rn "INPUT_PROP"` 在 `task.md` 与 `progress.md` 均无命中，移除确实完成。替换后保留的「（Sources 含 `TOUCHSCREEN`）」与 `evidence/` 内容不符：
    - `grep -rni "sources\|TOUCHSCREEN" docs/tasks/t0149_usb_cdc_dual_mode_transport/evidence/` → 0 命中（退出码 1）。
    - `evidence/round3_c2c_otg.txt:7-12` 的「## dumpsys input 设备归类」只有 `Classes: TOUCH | TOUCH_MT | EXTERNAL`、`Path`、`Enabled`、`Descriptor` 四行，无 `Sources:` 行；`evidence/round3_c2c_otg_bt_off.txt` 全文无 dumpsys input 段，`round3_c2c_getevent.txt` 为纯 `getevent` 转录。
    - 因此派审说明「`Sources 含 TOUCHSCREEN` 这一句 IS in evidence/round3_c2c_otg.txt」与工作区实际内容不一致（不采信 implementer 自述，直接以文件与 grep 为准）。按上「不信任 implementer 自述」复核，记为 minor finding `t0149_code_f0013`。
    - 影响面判定：AC-0005 的实质结论不受影响——触控归类由证据中的 `Classes: TOUCH | TOUCH_MT | EXTERNAL`（`round3_c2c_otg.txt:9`）加真机 `tap(500,450)` 首页→列表页与 `swipe(500,30)->(500,700)` 焦点 launcher→`NotificationShade`（`round3_c2c_otg_bt_off.txt:9-16`）支撑，`INPUT_PROP_DIRECT` / `Sources` 均属附属细节，故不降 AC-0005 判定。

### 前轮 finding 复核（delta）

- f0001~f0012：本轮无源码/测试改动（见上节三条独立证据），结论沿用 Round 5：f0001/f0002（important）、f0009（critical）、f0010（important）已消除；f0003~f0008、f0011、f0012 已消除。修复锚点仍在原位：`src/firmware/hid_bridge/hid_bridge.ino:664-670`（`releaseRequired` 先 `releaseAll()` 再落回复分支）、`src/firmware/hid_bridge/protocol.h:31-32`（`kSwipeMsMax=5000` + `static_assert`）、`src/firmware/hid_bridge/wake_commands.h:20`/`:28`（wake 语义单源）。
- `t0149_code_f0013`（本轮新增，minor）为 Round 5 提示项「证据完整性细节」的升级记录：Round 5 只提示 `INPUT_PROP_DIRECT` 无出处；本轮该括注被替换为同样无出处的 `Sources 含 TOUCHSCREEN`，且派审说明断言其在证据中，故从提示改为 finding 跟踪，避免收尾时被当成已核实。

### Findings（本轮新增）

### t0149_code_f0013 - AC-0005 取证叙述保留无出处的 `Sources 含 TOUCHSCREEN`

- 严重度：minor
- 锚点：文档与证据不一致（AC-0005 取证叙述的附属细节），非行为缺陷、不涉及 AC 语义
- 位置：`docs/tasks/t0149_usb_cdc_dual_mode_transport/task.md:34`；`docs/tasks/t0149_usb_cdc_dual_mode_transport/progress.md:77`
- 问题：两处均写 `dumpsys input` 归类 `TOUCH | TOUCH_MT | EXTERNAL`（Sources 含 `TOUCHSCREEN`），但 `evidence/` 下无任何文件含 `Sources` 或 `TOUCHSCREEN`（`grep -rni "sources\|TOUCHSCREEN" …/evidence/` 0 命中）；`evidence/round3_c2c_otg.txt:7-12` 只记录 `Classes/Path/Enabled/Descriptor`。可复现：对 `evidence/` 目录执行上述 grep 即无输出。
- 建议：最小改法二选一——删掉「（Sources 含 `TOUCHSCREEN`）」只保留 `TOUCH | TOUCH_MT | EXTERNAL`（与现有证据逐字一致）；或把 `dumpsys input` 的 `Sources:` 行补进 `evidence/round3_c2c_otg.txt` 后再引用。

### 结论

- 前轮 finding 复核：f0001~f0012 无源码/测试改动，沿用已消除结论；本轮无未解决 critical / important。
- 本轮新发现：1 条（`t0149_code_f0013`，minor，取证叙述与 `evidence/` 不符）。
- 未进表的提示：
    - 文件过大（阈值 800 / 600，仅提示，行数与 Round 4/5 相同）：`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt` 2506、`src/firmware/hid_bridge/hid_bridge.ino` 1221、`tests/unit/firmware_sketch_probe.cpp` 647；建议后续按「USB 有线会话」拆出宿主装配与 CDC 分发，不阻断。
    - 圈复杂度：`handleUsbControlDuringGesture()`（`hid_bridge.ino:649-686`）近似 CC 11、`handleUsbLine()` 近似 CC 9，本轮未改，不出 finding。
    - Round 1~5 遗留小一致性问题仍在（无行为缺陷、不阻断）：USB 手势路径 `err gesture busy` 分支（`hid_bridge.ino:681-683`）无 `keepReply()`；`wiredAdvertisingSuppressed()` 的 `usbControl.authenticated() ||`（`hid_bridge.ino:1082`）为死析取且在 `loop()` 内重复求值。
    - 门禁可见性（跨轴，未改他人报告）：`task.py review-status --task-dir docs/tasks/t0149_usb_cdc_dual_mode_transport` 现报 `round=5` / `code_verdict=PASS` / `test_verdict=PASS` / `overall=INCOMPLETE` / `review_scope=stale`，原因是测试轴 `review_test.md` 的 Round 5 行仍为 `reviewed_scope: 0399f0d3477c538d`，早于 06:12:57 的 docs 更正。本报告 Round 6 行 `reviewed_scope: 438807bcd17bd485` 与当前指纹一致；测试轴按同一指纹补 Round 6 后 `overall` 即转 PASS，代码层无需再审。
    - 范围纪律（正向证据）：本轮 delta 只有 `task.md` / `progress.md` 的 AC-0005 叙述缩进与括注文字；未触碰任何源码、测试、HID 描述符、`canPerformGestures` 或用户设置。
- 总体判断：本轮 delta 不改变任何 AC 语义；两处 doc 更正中的缩进更正成立、`INPUT_PROP_DIRECT` 移除成立，但替换出的 `Sources 含 TOUCHSCREEN` 缺证据支撑，按 minor 记录待收尾处置；源码/测试相对 Round 5 零改动且双轴门禁复跑全绿，前轮无遗留 blocker，故判 PASS。
- 系统性 follow-up：无新增。AC-0005 的 BLE 回退真机补证仍由旁支草稿 `t0153_usb_cdc_otg_device_verify` 承接（status=draft）。

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。`pytest tests/unit -q` 本轮复跑 459 passed；`tests/unit/test_firmware_sketch.py:272-334` 的 `test_usb_cdc_requires_hello_and_reassembles_split_and_coalesced_frames`、`test_usb_cdc_rejects_overlong_line_without_hid_reports`、`test_usb_cdc_reset_interrupts_in_flight_gesture`、`test_usb_cdc_unplug_releases_held_touch_and_drops_authentication`、`test_usb_cdc_answers_hello_sent_during_an_in_flight_gesture` 均通过，覆盖行帧分包/粘包与 512 上限、`in_mode usb_abs` 点击、`reset` 中断在途手势（`held=0`）、拔线立即释放并清认证；实现路径 `src/firmware/hid_bridge/usb_cdc.h:37-57`、`src/firmware/hid_bridge/hid_bridge.ino:612-686` 本轮零改动。
- AC-0002：TICK-VALID，re_verified。`test_usb_cdc_keeps_ble_advertising_silent_while_wired_and_restores_it`（`tests/unit/test_firmware_sketch.py:336`）随 459 passed 复跑通过，断言 `adv_ble_only=1 / adv_wired=0 / adv_unplug=1`；`hid_bridge.ino:1082` 仍只把 `advertisingSuppressed` 交给 `bleHid`，恢复走既有 `PairingWindow` 路径。
- AC-0003：TICK-VALID，re_verified。`--no-build-cache` 强制真跑 `:app:testDebugUnitTest`：`UsbCdcTransportTest` 16 条 / 0 失败 0 跳过，覆盖握手、`status`、无蓝牙下 `USB_ABS` 点击滑动、超长、超时、短写、拔线、带请求号拒绝分派、失活静默重鉴权与 `HidLinkException` 清理路径；有线装配不触达 `BluetoothAdapter`（实现本轮零改动）。
- AC-0004：TICK-VALID，re_verified。同一 Gradle 真跑中 `UsbCdcDualModeHostTest` 14 条 + `UsbPeripheralWatcherTest` 3 条通过：ATTACHED 自动接管后零 BLE 写、冷启动对账、非 Espressif 不取端点、缺失/无关 `EXTRA_DEVICE` 不断链、拔线拆链回退 BLE、握手失败回退、有线期拒绝并行 GATT、拔线清理指针栈且无并发双写。
- AC-0005：TICK-VALID，trust_prior。真机 OTG 与系统蓝牙开关无法在 reviewer 环境复现，只能依赖实施侧证据并做内部一致性核对：`evidence/round3_c2c_otg.txt:3-12`（`TinyUSB Device` / `data_role=host`、`Classes: TOUCH | TOUCH_MT | EXTERNAL`、`/v1/peripheral` 的 `connected=true`/`mode=usb_abs`/`transport=usb_cdc`/`hid_ready=true`/`ble_hid_ready=false`）、`evidence/round3_c2c_otg_bt_off.txt:3-16`（`bluetooth_on` 1→0 后仍 `transport=usb_cdc`，`tap(500,450)` 首页→列表页、`swipe(500,30)->(500,700)` 焦点 launcher→`NotificationShade`）、`evidence/round3_c2c_getevent.txt`（独立上滑 201 条 `ABS_MT_POSITION_Y`、22937→9830、399.8ms、`BTN_TOUCH UP`）。叙述中「Sources 含 TOUCHSCREEN」无证据支撑，已单列 f0013（minor），不影响本 AC 打勾所依赖的 Classes 归类与真机动作证据；回退 BLE 分支按 `task.md:35` 用户豁免以宿单测替代，真机补证转 `t0153`。

coverage = 4 / 5

verdict: PASS

### Round 6 收尾复核（f0013 修复后的指纹刷新，2026-12-10T06:20:30+08:00）

reviewed_scope: 6c1399db87f3d884

- **delta 仅文档。** 已交付 `src/` 与 `tests/` 的 staged diff（`git diff --cached -- src tests`）SHA-256 仍为 `7ac89eea…a448b4f5`，与本轮审阅时逐字节相同；`src/`、`tests/` 下最新 mtime 仍为 `tests/unit/test_hid_session_firmware.py` 05:33:38，早于 Round 6 审阅时刻；未暂存改动与未跟踪交付文件均为 0。本轮唯一内容变化为 `task.md` 与 `progress.md` 的 AC-0005 叙述文字 + 处置表两行。
- **f0013 已消除。** `task.md:34` 与 `progress.md:77` 的 AC-0005 叙述现只写 `dumpsys input` 归类 `TOUCH | TOUCH_MT | EXTERNAL`，`grep -n "Sources 含"` 在两文件叙述行 0 命中；`grep -n "INPUT_PROP"` 在 AC 叙述与证据中 0 命中。`progress.md` 内剩余 2 处 `Sources 含`（`:141`、`:142`）位于 Review 处置表，属对已修描述的引用，非取证叙述。该归类有证据支撑（`evidence/round3_c2c_otg.txt:9` 的 `Classes: TOUCH | TOUCH_MT | EXTERNAL`），叙述与证据一致。
- **处置行齐全。** `progress.md:142` `t0149_code_f0013|minor|已修` 与 `:141` `t0149_test_f0013|minor|已修` 均已登记，fix_ref 指向 `task.md:34`、`progress.md:77`，与实际改动一致。
- **指纹更新。** `task.md` 内容变化使指纹由 Round 6 审阅时刻的 `438807bcd17bd485` 变为 `6c1399db87f3d884`（`repo_task.monitoring.review_scope_fingerprint('671ead5abbf4bc17ac4cee50bec452a90cf639d7','docs/tasks/t0149_usb_cdc_dual_mode_transport', repo_root=<worktree>)` 重算，与主 agent 计算一致）。本次变化只涉及 AC-0005 叙述措辞，AC 编号、正文与 `- [x]` 打勾未变（AC-0001~AC-0005 判定沿用本节上一段），故不重开审阅轮次，仅刷新指纹。
- **结论。** AC-0001~AC-0004 仍 TICK-VALID / re_verified，AC-0005 仍 TICK-VALID / trust_prior；本轮无未解决 critical / important，f0013 已消除，维持 PASS。

coverage = 4 / 5

verdict: PASS
