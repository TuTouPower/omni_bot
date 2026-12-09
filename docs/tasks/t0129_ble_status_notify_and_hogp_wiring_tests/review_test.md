# Task review t0129（reviewer_focus: 测试）

- task：`t0129_ble_status_notify_and_hogp_wiring_tests`
- spec：`docs/tasks/t0129_ble_status_notify_and_hogp_wiring_tests/task.md`
- diff_anchor：`cbd4164ea81d5974fe8e63d5b345d5f73676aa34`
- target：`git diff cbd4164ea81d5974fe8e63d5b345d5f73676aa34`
- round：1
- reviewed_at：2026-12-09T21:08:02+08:00

reviewed_scope: 28c86281a0add45b

## Findings

### t0129_test_f0001 - AC-0001 状态通知测试自绑 onStatusJson，未验证生产装配胶水

- 严重度：important
- 锚点：AC-0001；`BleGattTransport` 的 `NOTIFY_UUID` 通知经 `onCharacteristicChanged` 到达 `StandaloneAgentHost.applyLiveStatusJson` 分发
- 位置：`src/app/src/test/java/com/aiou/agent/bridge/BleHogpReadinessAndReconnectTest.kt:506`
- 问题：测试在 506-509 行自行赋值 `transport.onStatusJson = { dispatched += raw; StandaloneAgentHost.applyLiveStatusJson(raw) }`，复制了生产装配 `src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:339` 的 lambda（且省略其 `transport === newTransport` 身份守卫）。删除或改坏 339-341 行的生产赋值/守卫时，本测试仍经自绑 lambda 通过。外来 GATT 忽略断言（534-535 行）只覆盖 transport 内 `gatt !== this.gatt` 检查，未覆盖 host 侧新旧 transport 守卫。测到的是 transport 回调与 `applyLiveStatusJson` 两端，中间生产接线段是测试内复制实现，非生产逻辑可达。
- 建议：经生产装配入口（`openSingleGattSession`/`connectPeripheral` 创建的会话）触发通知并断言 host 状态；或抽取可测装配 seam 后从生产入口断言，并补旧 transport 通知不污染 host 的用例。

### t0129_test_f0002 - CCCD 测试直调私有方法且只断言返回值，未验证订阅触发与描述符值

- 严重度：important
- 锚点：AC-0001（状态通知订阅）；危险模式：弱断言/绕过生产触发路径
- 位置：`src/app/src/test/java/com/aiou/agent/bridge/BleHogpReadinessAndReconnectTest.kt:580`
- 问题：549-585 行测试用反射直调私有 `subscribeStatusIfPresent`，未走生产触发点 `src/app/src/main/java/com/aiou/agent/bridge/ble_gatt_transport.kt:231`（`onDescriptorWrite` 的 WRITE_UUID 分支调用订阅）。唯一断言是 585 行 `assertTrue(subscribed)`，未断言 CCCD 描述符值等于 `ENABLE_NOTIFICATION_VALUE`、亦未断言 `setCharacteristicNotification(NOTIFY_UUID, true)` 已生效。把写入值改错、删除 `setCharacteristicNotification` 调用（271 行）或删除 231 行调用点，均可保持返回 true 而本测试通过，与测试标题「writes CCCD」不符。
- 建议：经 `onDescriptorWrite` 生产触发路径驱动订阅，断言 shadow 中 NOTIFY_UUID 通知已启停且 CCCD `value` 为 `ENABLE_NOTIFICATION_VALUE`。

### t0129_test_f0003 - AC-0004 测试注入自有 beforeReconnectAttempt，未验证 host 生产钩子

- 严重度：important
- 锚点：AC-0004；`BleBridgeSession.beforeReconnectAttempt` 在重连前完成状态刷新
- 位置：`src/app/src/test/java/com/aiou/agent/agent/StandaloneRuntimeWiringTest.kt:336`
- 问题：344-358 行测试向 `BleBridgeSession` 内部构造注入自有记录 lambda（`order.add("before")`）并断言 371 行顺序。它证明的是「钩子被注入时在每次建连前调用」，未触达生产钩子 `standalone_agent_host.kt:354`（`bestEffortNudgeHidHost` + `coordinator.yieldForSystemHogpBeforeGatt()`）。删除 host 侧钩子赋值（回落 `BleBridgeSession` 默认空 lambda）时本测试仍通过；钩子是否完成 nudge/退让也无断言，lambda 内仅断言 device 相等。
- 建议：保留内部顺序单测作为补充，另补经 `connectPeripheral` 生产装配的会话断连重连用例，断言生产钩子的 nudge/退让效果可观察。

### t0129_test_f0004 - AC-0004 重连后再次 connectPeripheral 分支未进入且无断言

- 严重度：important
- 锚点：AC-0004；重连后经 `buildConnectedPeripheralSnapshot` 刷新并再次 `connectPeripheral`
- 位置：`src/app/src/test/java/com/aiou/agent/agent/StandaloneRuntimeWiringTest.kt:423`
- 问题：`handleLinkTransition` 测试第二阶段只断言 424-427 行 `lastError` 含「读取外设状态失败」（即异步刷新快照已回写）。生产分支 `standalone_agent_host.kt:1874` 在刷新未就绪时再次 `connectPeripheral(ctx, tok)`，要求 `connectedHidToken` 非空；本测试经 `installTestPeripheral`（不设 token）进入，`resetForTest` 后 token 为空，该分支根本不进入，更无调用断言。删除 1878 行重试调用时全部新测试仍通过，AC-0004 后半句无证据。
- 建议：设置有效 token 上下文后覆盖刷新未就绪触发重试、刷新就绪不重试两种分支，以可观察状态/会话变化或可测 seam 断言重试发生。

### t0129_test_f0005 - AC-0005 disconnected 当前会话接线无断言（仅过期会话负例）

- 严重度：important
- 锚点：AC-0005；`handleLinkTransition` 的 `disconnected`/`reconnected` 接线
- 位置：`src/app/src/test/java/com/aiou/agent/agent/StandaloneRuntimeWiringTest.kt:435`
- 问题：新测试对 `disconnected` 只有 435-436 行过期会话负例（断言状态未被污染）。当前会话 `disconnected`/`reconnect_failed` 分支（`standalone_agent_host.kt:1834` 发布断连快照、取消语音、安排退避）无当前会话用例；既有纯函数测试只覆盖 `disconnectedPeripheralSnapshot` 快照构造，不覆盖接线。删除当前会话断连分支时新测试与快照函数测试仍通过。
- 建议：补当前会话 `handleLinkTransition(session, "disconnected")` 用例，断言发布状态 `connected=false` 且就绪位清除，与过期会话负例成对。

### t0129_test_f0006 - InputDeviceListener 未在 InputManager 层面断言注册/注销，生产绑定路径被绕过

- 严重度：important
- 锚点：AC-0005；`InputManager.InputDeviceListener` 注册及回调
- 位置：`src/app/src/test/java/com/aiou/agent/agent/StandaloneRuntimeWiringTest.kt:455`
- 问题：测试用反射直调私有 `registerInputDeviceMonitorLocked`（455-459 行）而非生产绑定路径 `standalone_agent_host.kt:1907`，随后直调 listener 回调并断言刷新。注册证据仅 460-461 行「字段非空且为 listener 类型」；生产 2077 行若删去 `im.registerInputDeviceListener(l, ...)` 只留字段赋值，本测试仍通过。注销证据仅 477-481 行字段为 null；生产 `unregisterInputDeviceMonitorLocked` 在 2082 行先清字段、2083 行才真正注销，删去实际注销调用本测试仍通过。InputManager 的已注册监听集合从未被断言。
- 建议：经生产绑定路径注册，并以 Robolectric InputManager shadow 的已注册监听列表断言注册存在、关闭后该列表为空；回调驱动断言可保留。

### t0129_test_f0007 - AC-0006 真机证据缺失，deploy 打勾无 artifact 支撑

- 严重度：critical
- 锚点：AC-0006（`[deploy]`）；需留存可复核 `dumpsys` 输出与截图 artifact
- 位置：`docs/tasks/t0129_ble_status_notify_and_hogp_wiring_tests/task.md:46`
- 问题：对 anchor 差异、worktree 状态、task 目录穷尽核查：交付仅两处测试文件与 `docs/blueprint/testing.md` 修订，task 目录仅 `task.md`、`progress.md`，无任何 `dumpsys` 文本、无截图文件、无引用证据路径。`docs/blueprint/testing.md` 既有真机验收章节是通用步骤，不是本轮语音触发「🎙️ 嗨小欧」与分裂态关闭/重开「输入设备」的执行证据。打勾与实际交付不符，属假绿声明。
- 建议：撤回打勾，或归档脱敏 `dumpsys input`/`bluetooth_manager` 输出与截图至仓库内可复核路径并在 `task.md`/`progress.md` 引用，证据须能对应语音触发后与开关切换后的状态。

### t0129_test_f0008 - handleLinkTransition 测试以固定 sleep(800) 同步异步阶段，时序竞态可掩盖阶段断言

- 严重度：minor
- 锚点：行为缺陷；慢 CI 下第一阶段异步刷新未完成即翻转链路状态
- 位置：`src/app/src/test/java/com/aiou/agent/agent/StandaloneRuntimeWiringTest.kt:398`
- 问题：398 行 `Thread.sleep(800)` 后假定第一阶段异步刷新已被拒绝，随后 405-415 行反射置位在线状态并二次调用。负载高时第一阶段异步可能在翻转后才完成并回写，与第二阶段产生相同的「读取外设状态失败」断言结果（424-427 行），第二阶段若未真正应用也可能借第一阶段完成而通过。属时序掩盖风险，非恒真断言。
- 建议：以确定性信号等待第一阶段完成/被拒（可区分阶段的完成标记或轮询专用状态），再翻转在线状态进入第二阶段。

### t0129_test_f0009 - yieldForSystemHogpBeforeGatt 的 nudge 调用次数无计数断言

- 严重度：minor
- 锚点：AC-0003 附带；`nudgeHidHost` 调用次数符合既有契约
- 位置：`src/app/src/test/java/com/aiou/agent/bridge/BleHogpReadinessAndReconnectTest.kt:589`
- 问题：新测试计数的是 `recoverSplitBrainIfNeeded` 路径（622 行，2 次）。`yieldForSystemHogpBeforeGatt`（`src/app/src/main/java/com/aiou/agent/bridge/ble_hogp_coordinator.kt:37`）的 nudge 无计数断言；既有用例 322 行传 `nudgeHidHost = {}` 空实现。删除退让路径 nudge 时全部测试仍通过。
- 建议：在未挂载退让用例中计数 nudge，断言等待前恰一次、已挂载时零次。

### t0129_test_f0010 - onCharacteristicChanged 新签名（API 33+）分发路径未覆盖

- 严重度：minor
- 锚点：AC-0001 覆盖扩展；两条重载共用分发但入口独立
- 位置：`src/app/src/test/java/com/aiou/agent/bridge/BleHogpReadinessAndReconnectTest.kt:524`
- 问题：测试类 `@Config(sdk = [32])`（67 行）只调用已弃用重载。生产新重载 `src/app/src/main/java/com/aiou/agent/bridge/ble_gatt_transport.kt:351`（含 value 参数）无测试触达；仅改坏该重载的 NOTIFY 分支时本测试仍通过。
- 建议：增 sdk 33 配置用例调用新重载断言同一 host 状态更新，或注明按 SDK 分流的覆盖安排。

## 结论

- 前轮 finding 复核：不适用（Round 1）
- 改测方向复核：无。本轮对测试文件为纯新增（`StandaloneRuntimeWiringTest.kt` +154、`BleHogpReadinessAndReconnectTest.kt` +227，`git diff --numstat` 显示删除 0 行），未修改既有断言，无「迁就实现」改测；危险模式扫描未见 `.skip`/`.only`、删测试、注释断言、静默抑制新增。问题集中在新增接线测试复制生产胶水、绕过生产触发点（f0001-f0006）。
- 本轮新发现：10 条（critical 1、important 6、minor 3）
- 未进表的提示：无
- 总体判断：定向运行两类测试（`:app:testDebugUnitTest` 的 `BleHogpReadinessAndReconnectTest` 与 `StandaloneRuntimeWiringTest`）构建通过，但 AC-0001/AC-0004/AC-0005 的生产接线段被测试内复制或绕过、AC-0006 无任何 artifact，打勾不成立，FAIL。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VOID，re_verified。transport 回调与 host 更新两端真实，但 onStatusJson 装配由测试自绑复制、CCCD 直调私有方法只断言返回值，生产接线未被验证（f0001、f0002）。
- AC-0002：TICK-VALID，re_verified。626-708 行断言分裂态顶栏精确琥珀色、设置页含琥珀且无绿色、BLE 就绪后圆点变绿且告警栈 GONE，定向测试通过。
- AC-0003：TICK-VALID，re_verified。605-622 行精确断言未挂载 350L、已挂载 0L 及有界恢复 nudge 恰 2 次，定向测试通过（退让路径 nudge 计数缺口仅 minor，见 f0009）。
- AC-0004：TICK-VOID，re_verified。顺序测试注入自有钩子未触达 host 生产钩子，刷新后再次 `connectPeripheral` 分支在 token 为空时不进入且无断言（f0003、f0004）。
- AC-0005：TICK-VOID，re_verified。`reconnected` 与回调刷新断言真实，PointerExecutor 无默认值经构造签名核实且未挂载拒绝有既有测试支撑，但 `disconnected` 当前会话接线缺失、监听注册/注销未在 InputManager 层面验证（f0005、f0006）。
- AC-0006：TICK-VOID，re_verified。穷尽差异与 task 目录核查无 `dumpsys` 输出、无截图 artifact，deploy 打勾无证据（f0007）。

coverage = 2/6

verdict: FAIL

## Round 2 (2026-12-09T21:16:31+08:00)

reviewed_scope: b8344692777d4e6d

## Findings

本轮新发现 0 条。前轮 10 条复核结论见结论段；残余变异缺口仅入未进表提示，不阻断。

## 结论

- 前轮 finding 复核：
    - `t0129_test_f0001` 已消除：生产装配逻辑抽为 `statusJsonHandler`（`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:331`）并由生产赋值点实际使用（`:357`）；测试经真实 transport 回调调用该工厂处理函数并断言 host 就绪（`src/app/src/test/java/com/aiou/agent/bridge/BleHogpReadinessAndReconnectTest.kt:515`），过期 transport 守卫另有断言（`:559`）。
    - `t0129_test_f0002` 已消除：经 `onDescriptorWrite` 生产触发点驱动（`BleHogpReadinessAndReconnectTest.kt:644`），断言 CCCD 值等于启用通知值（`:650`）且 transport 进入已连接态（`:653`）；删调用点或改错写入值均可检出。
    - `t0129_test_f0003` 已消除：生产钩子抽为 `beforeReconnectHook`（`standalone_agent_host.kt:335`）并由生产装配实际使用（`:370`）；测试直接调用该生产钩子并断言未挂载退让等待、已挂载不再等待（`src/app/src/test/java/com/aiou/agent/agent/StandaloneRuntimeWiringTest.kt:529`），叠加既有顺序测试。
    - `t0129_test_f0004` 已消除：重试谓词抽为 `shouldRetryConnectAfterRefresh`（`standalone_agent_host.kt:343`）并在重连分支实际使用（`:1887`）；谓词四组合断言（`StandaloneRuntimeWiringTest.kt:420`）加集成阶段以配对提示终态证明再次 `connectPeripheral` 已触发（`:473`），删除重试调用将超时并触发终态断言失败。
    - `t0129_test_f0005` 已消除：补当前会话 `disconnected` 接线断言（`StandaloneRuntimeWiringTest.kt:493`，断连快照与就绪位清除）并保持过期会话不污染对照（`:502`）。
    - `t0129_test_f0006` 已消除：注册函数改为 `internal`（`standalone_agent_host.kt:2082`）；测试断言监听存在于 InputManagerGlobal 对象图（`StandaloneRuntimeWiringTest.kt:601`）、回调驱动就绪翻转（`:606`）、会话关闭后对象图不再含该监听（`:624`）。
    - `t0129_test_f0007` 已消除：脱敏证据入仓 `docs/tasks/t0129_ble_status_notify_and_hogp_wiring_tests/device_evidence/`；三份 dumpsys 中 AI Fei 节点计数 5→0→5，徽章分裂/就绪、输入设备开关两态及语音执行态截图齐备且彼此一致（reviewer 已逐份核查文件与截图内容）。
    - `t0129_test_f0008` 已消除：固定 `sleep(800)` 删除；拒绝阶段改为先替换会话再标记旧会话链路在线，任意时序下均被会话不匹配拒绝（`StandaloneRuntimeWiringTest.kt:458`），其余等待均为带截止的轮询。
    - `t0129_test_f0009` 已消除：退让路径计数断言未挂载恰 nudge 一次、已挂载零新增（`BleHogpReadinessAndReconnectTest.kt:327`）。
    - `t0129_test_f0010` 已消除：新增 SDK 33 用例调用三参 `onCharacteristicChanged` 新签名并断言 host 就绪（`BleHogpReadinessAndReconnectTest.kt:567`）。
- 改测方向复核：无迁就实现改测。两测试文件相对锚点删除仅 2 行（空 nudge 改计数、注释），无删/反转/弱化既有断言；新增钩子、谓词与分发工厂均抽至生产代码并在原生产调用点实际使用，断言对象由测试内复制逻辑改为生产逻辑。危险模式扫描未见新增 `.skip`/`.only`、注释断言、静默抑制或恒真断言；独立重跑两测试类 34 项全过、0 跳过。
- 本轮新发现：0 条
- 未进表的提示：生产赋值行（`standalone_agent_host.kt:357`、`:370` 及绑定调用 `:1920`）本身仍无变异覆盖，测试分别直调工厂/注册函数；CCCD 用例未直接断言 shadow 通知启用位；生产钩子的系统 nudge 效果未直接可观察；真机语音截图仅证明语音执行态，未单独留证唤醒词原文；SDK 33 用例 `BleHogpReadinessAndReconnectTest.kt:582` 有一行重复赋值。以上均不改变 AC 判定，后续可按需收紧。
- 总体判断：前轮 10 条均已真修且独立重跑 34 项全绿，AC-0001 至 AC-0005 由测试真实支撑、AC-0006 有可核查真机 artifact，PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。真实回调经生产 `statusJsonHandler` 到达 host 更新且过期 transport 被守卫拦截，定向重跑通过（f0001、f0002 复核）。
- AC-0002：TICK-VALID，re_verified。分裂态两处圆点琥珀且无绿色、BLE 就绪后转绿并隐藏告警行，定向重跑通过。
- AC-0003：TICK-VALID，re_verified。未挂载 350L/已挂载 0L、退让 nudge 恰一次、恢复有界恰两次，定向重跑通过（f0009 复核）。
- AC-0004：TICK-VALID，re_verified。顺序测试、生产钩子退让、谓词四组合与重试终态三段证据齐备，定向重跑通过（f0003、f0004 复核）。
- AC-0005：TICK-VALID，re_verified。当前会话断连与过期对照、InputManager 对象图注册/注销断言成立；`PointerExecutor` 构造参数无默认值（`pointer_executor.kt:38`）且未挂载拒绝有既有用例，定向重跑通过（f0005、f0006 复核）。
- AC-0006：TICK-VALID，trust_prior。依赖入仓脱敏 dumpsys（节点计数 5→0→5）与五张截图，其内容与分裂/恢复状态断言一致；真机操作本身无法独立重演（f0007 复核）。

coverage = 5/6

verdict: PASS

## Round 3 (2026-12-09T21:20:22+08:00)

reviewed_scope: 4f02c452fbcd067d

## Findings

本轮新发现 0 条。本轮交付变更仅三份 dumpsys 证据的蓝牙地址脱敏（落实代码轴 `t0129_code_f0002`），无生产代码与测试文件改动；对测试结论的影响核查见结论段。

## 结论

- 前轮 finding 复核：`t0129_test_f0001`~`f0010` 于 Round 2 已逐条消除，本轮保持。生产与测试文件修改时间均早于 Round 2 时点（`standalone_agent_host.kt` 21:09、两测试文件 21:11，Round 2 为 21:16），Round 2 后仅 dumpsys 三份证据（21:18）与 `progress.md` 变更（不入指纹）；本轮独立重跑两测试类真实执行 34 项（20+14）全绿、0 跳过，Round 2 复核结论不变。
- 改测方向复核：无。本轮无任何测试文件改动，无迁就实现改测；危险模式扫描范围（新 scope 相对锚点全部测试增量）与 Round 2 相同，未见新增危险模式命中。
- 本轮新发现：0 条
- 代码轴 f0002 脱敏的测试视角复核：`device_evidence/dumpsys_input_before_off.txt:71,117,166` 与 `device_evidence/dumpsys_input_after_on.txt:25,43,152` 六处 `bluetoothAddress=` 已替换为 `<redacted>`；三份 dumpsys 全文 MAC 六段式全匹配 0 处，其余 `bluetoothAddress=` 均为同一非地址占位值；「AI Fei Bluetooth HID」节点计数仍为 5→0→5，AC-0006 证据有效性不受脱敏影响。
- 未进表的提示：无新增。Round 2 未进表提示（生产赋值行变异覆盖等）在本轮 scope 下全部保持，不阻断。
- 总体判断：本轮仅证据脱敏变更，AC-0001~AC-0005 测试支撑与 AC-0006 证据一致性均经本轮复核保持成立，测试轴 PASS。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。本轮独立重跑真实回调分发用例通过，生产与测试文件自 Round 2 后无变更。
- AC-0002：TICK-VALID，re_verified。本轮独立重跑分裂态双处圆点与就绪后告警隐藏用例通过。
- AC-0003：TICK-VALID，re_verified。本轮独立重跑未挂载 350L/已挂载 0L、退让 nudge 恰一次、恢复有界恰两次用例通过。
- AC-0004：TICK-VALID，re_verified。本轮独立重跑顺序、生产钩子退让、谓词四组合与重试终态用例通过。
- AC-0005：TICK-VALID，re_verified。本轮独立重跑当前会话断连与过期对照、InputManager 对象图注册/注销用例通过；`PointerExecutor` 构造无默认值形态不变。
- AC-0006：TICK-VALID，trust_prior。依赖入仓脱敏 dumpsys（AI Fei 节点计数 5→0→5，六处蓝牙地址已 `<redacted>`、全文无 MAC 残留）与五张截图，内容与状态断言一致；真机操作本身无法独立重演。

coverage = 5/6

verdict: PASS
