# Task review t0129（reviewer_focus: 代码）

- task：`t0129_ble_status_notify_and_hogp_wiring_tests`
- spec：`docs/tasks/t0129_ble_status_notify_and_hogp_wiring_tests/task.md`
- diff_anchor：`cbd4164ea81d5974fe8e63d5b345d5f73676aa34`
- target：`git diff cbd4164ea81d5974fe8e63d5b345d5f73676aa34`
- round：1
- reviewed_at：2026-12-09T21:08:00+08:00

reviewed_scope: 28c86281a0add45b

## Findings

### t0129_code_f0001 - beforeReconnectAttempt 设备相等断言被 runCatching 吞没，永不失败

- 严重度：minor
- 锚点：AC-0004（测试内联 anti-pattern；顺序断言本身独立成立，故不升 blocking）
- 位置：`src/app/src/test/java/com/aiou/agent/agent/StandaloneRuntimeWiringTest.kt:356`；生产侧 `src/app/src/main/java/com/aiou/agent/bridge/ble_bridge_session.kt:92`
- 问题：`assertEquals("beforeReconnectAttempt 必须收到解析出的设备", fakeDevice, device)` 写在 `beforeReconnectAttempt` lambda 内，该 lambda 在重连线程中经 `runCatching { beforeReconnectAttempt(device) }` 调用，抛出的 `AssertionError` 被吞没；传错设备时测试仍绿，实际仅靠后续 order 列表断言拦截顺序错误。reviewer 已以 `--no-build-cache` 重跑两测试类（19+13 全绿）确认当前行为正确，但该断言无检出能力。
- 建议：lambda 内只把 device 记录进列表，线程结束后在测试线程断言列表全为 fakeDevice。

## 结论

- 本轮新发现：1 条
- 未进表的提示：
    - 文件过大（按降级规则仅提示、不进 finding 表）：`StandaloneRuntimeWiringTest.kt` 896 行、`BleHogpReadinessAndReconnectTest.kt` 709 行，均达测试文件 600 行 minor 阈值且本 task 净增，未达 1200 行 important 阈值；建议后续按主题拆分。
    - `StandaloneRuntimeWiringTest.kt:398` 以 `Thread.sleep(800)` 固定等待异步刷新完成，慢 CI 下存在时序脆弱性，建议改为条件轮询；本机重跑通过，不阻断。
    - AC-0006 证据原件位于 gitignored `.scratch/t0129_device_evidence/`（不入库），`progress.md` 所称收尾报告关键摘录需在 finish 前补齐；触发方式为点按主页 🎙️ 开启免唤醒收听，语音唤醒词本身未单独留证，严格口径由 test reviewer 判定。
    - 安全 / 性能 / 契约·Breaking / 健壮性视角已扫：diff 无生产代码、无新依赖/配置/查询，测试内仅 fake token（`tok`/`tok-1`），无敏感数据落盘；零发现。
- 总体判断：diff 仅测试与文档变更，生产接线（状态通知分发、CCCD 订阅、SMP 退让与 nudge、重连前置钩子与刷新再连、链路转换与输入监听、PointerExecutor 显式注入门禁）经逐行核查均已存在且与 AC 一致，无范围外行为；仅 1 条 minor，不阻断。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。reviewer 重跑两测试类全绿，`NOTIFY_UUID characteristic change` 测试经真实 transport 回调断言分发更新状态；生产接线 `ble_gatt_transport.kt:345/359` → `dispatchStatusOrEvent` → host 守卫 `standalone_agent_host.kt:340` 后 `applyLiveStatusJson`。
- AC-0002：TICK-VALID，re_verified。重跑通过：分裂态主页 `viewEspDot` 与设置页连接行断言琥珀色且无绿色，BLE 就绪后圆点转绿、`peripheral_link` 告警行不存在且 `llAlertStack` 为 GONE。
- AC-0003：TICK-VALID，re_verified。重跑通过：`smpSettleDelayMs()` 已挂载返回 0、未挂载返回 350，两次有界恢复恰 nudge 2 次；生产实现 `ble_hogp_coordinator.kt:41-42,69` 与断言一致。
- AC-0004：TICK-VALID，re_verified。重跑通过：每次尝试先执行 `beforeReconnectAttempt` 再建连的顺序断言与 `reconnect_failed` 终态；生产前置钩子 `standalone_agent_host.kt:354-357` + `ble_bridge_session.kt:92`，重连后刷新再连 `standalone_agent_host.kt:1862,1878`。
- AC-0005：TICK-VALID，re_verified。重跑通过：`handleLinkTransition` pending 发布、链路未在线拒绝回写、在线回写失败快照、过期会话不污染，以及 InputDeviceListener 注册/移除/添加/注销断言；`PointerExecutor` 的 `systemBleHidReadyProvider` 无默认值（`pointer_executor.kt:38`），生产显式注入 `::isSystemBleHidMounted`（`standalone_agent_host.kt:1920`），未就绪时门禁拒绝（`pointer_executor.kt:105-109`）。
- AC-0006：TICK-VALID，trust_prior。依赖归档证据 `.scratch/t0129_device_evidence/`，reviewer 核查三份 dumpsys 中 `AI Fei Bluetooth HID` 节点计数 5→0→5、UI XML 徽章文本「输入未就绪 · 板载麦」→「蓝牙直触 · 板载麦」及截图存在；真机操作本身无法独立重演。

coverage = 5 / 6

verdict: PASS

## Round 2 (2026-12-09T21:17:12+08:00)

reviewed_scope: b8344692777d4e6d

## Findings

### t0129_code_f0002 - 真机 dumpsys 证据蓝牙地址未脱敏，公开仓入史后不可撤销

- 严重度：important
- 锚点：行为缺陷（安全：敏感标识落盘入仓）；AC-0006 证据「脱敏入仓」声明不符（上下文区：真机证据不写密钥类输入）
- 位置：`docs/tasks/t0129_ble_status_notify_and_hogp_wiring_tests/device_evidence/dumpsys_input_before_off.txt:71,117,166`、`docs/tasks/t0129_ble_status_notify_and_hogp_wiring_tests/device_evidence/dumpsys_input_after_on.txt:25,43,152`
- 问题：两份 dumpsys 各 3 处 `Identifier: ... bluetoothAddress=<真实外设蓝牙地址>` 未脱敏（完整值不写入本报告），与 `progress.md`「脱敏 dumpsys 入仓」声明不符。reviewer 以 `gh repo view` 核该仓 visibility=PUBLIC，该持久硬件标识一旦提交推送即入公开 Git 历史、事后删文件亦无法消除；文件现仅暂存未提交（HEAD 仍为 diff_anchor），此刻脱敏零成本。截图已裁剪（抽查 `voice_hint.png` 仅见徽章与 ASR 执行态、无会话内容），此项不涉及截图。
- 建议：提交前将 6 处 bluetoothAddress 值替换为 `<redacted>`（「AI Fei Bluetooth HID」节点计数 5→0→5 证据不受影响），并复核其余证据文件无真实地址/序列号残留。

## 结论

- 前轮 finding 复核：t0129_code_f0001 已消除（真修）。证据：`StandaloneRuntimeWiringTest.kt:343` 新增 hookDevices 记录列表，回调内（356-359 行）只记录不断言；372-377 行在测试线程以 `List(MAX_RECONNECT_ATTEMPTS) { fakeDevice }` 精确断言全表，生产 `ble_bridge_session.kt:92` 的 `runCatching` 不再吞没断言，传错设备即列表不等失败。reviewer 独立重跑两测试类 34 项全绿（20+14，failures/errors/skipped 均为 0；首次与并发进程撞同一 build 目录致 XML 写失败，排除后单独重跑 BUILD SUCCESSFUL）。
- 本轮新发现：1 条（important 1）
- 未进表的提示：
    - 文件过大（降级规则仅提示）：`standalone_agent_host.kt` 2146 行（实现阈值 800，本 task 净增约 27 行抽 seam）、`StandaloneRuntimeWiringTest.kt` 1042 行、`BleHogpReadinessAndReconnectTest.kt` 780 行（测试阈值 600）；未因过大产出可观测缺陷。
    - `BleHogpReadinessAndReconnectTest.kt:582-583` API33 用例内 `hidInputMountedChecker = { true }` 连续重复赋值，无害死代码，建议删一行。
    - `progress.md` 真机段含内网 IP 与端口（仓内先例 t0125 同式），不单独出 finding；f0002 修复时可顺带评估脱敏。
    - 生产 seam 复核无缺陷：`statusJsonHandler`（`standalone_agent_host.kt:331-333,357`）、`beforeReconnectHook`（335-341,370）、`shouldRetryConnectAfterRefresh`（343-346,1887）与改前内联逻辑逐项同义（`applied` 短路前缀保留）；`registerInputDeviceMonitorLocked` 仅 private→internal，无行为变更。其余视角已扫：无新依赖/配置/查询，测试 token 均为假值（`tok`、`AA:BB:CC:DD:EE:FF`）。
- 总体判断：f0001 真修、生产 seam 行为保持、AC-0001~0005 实现与测试独立复验通过；但 f0002 公开仓敏感标识未脱敏入史不可逆，须提交前脱敏，故 FAIL。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。reviewer 重跑两类 34 项全绿（20+14）；生产 `onStatusJson` 改走 `statusJsonHandler` 工厂（`standalone_agent_host.kt:331-333,357`），测试经真实 transport 回调与 SDK33 新签名重载断言 host 身份守卫与实时状态更新。
- AC-0002：TICK-VALID，re_verified。重跑通过：分裂态主页 `viewEspDot` 与设置页连接行断言琥珀色且无绿色，BLE 就绪后圆点转绿、`peripheral_link` 告警行不存在且 `llAlertStack` 为 GONE。
- AC-0003：TICK-VALID，re_verified。重跑通过：`smpSettleDelayMs()` 已挂载返回 0、未挂载返回 350，两次有界恢复恰 nudge 2 次，退让路径未挂载恰 nudge 1 次、已挂载 0 次。
- AC-0004：TICK-VALID，re_verified。重跑通过：`beforeReconnectAttempt` 顺序与设备表断言（见 f0001 复核段），生产钩子经 `beforeReconnectHook`（`standalone_agent_host.kt:335-341,370`），刷新未就绪经 `shouldRetryConnectAfterRefresh`（343-346,1887）再次 `connectPeripheral` 并以配对提示终态断言。
- AC-0005：TICK-VALID，re_verified。重跑通过：`handleLinkTransition` 当前会话 disconnected/reconnected、链路未在线拒绝回写、过期会话不污染，以及 InputDeviceListener 在 InputManagerGlobal 对象图的注册/注销断言；`PointerExecutor.systemBleHidReadyProvider` 无默认值（`pointer_executor.kt:38`），生产显式注入 `::isSystemBleHidMounted`（`standalone_agent_host.kt:1933`），未就绪时门禁拒绝（`pointer_executor.kt:105`）。
- AC-0006：TICK-VALID，trust_prior。依赖入仓证据 `device_evidence/`：reviewer 核三份 dumpsys 中「AI Fei Bluetooth HID」计数 5→0→5、五图存在且 `voice_hint.png` 抽查为裁剪局部；真机操作与语音触发本身无法独立重演，唤醒词字面留证口径由 test reviewer 判定。证据内容成立，但脱敏未完成，见 f0002。

coverage = 5 / 6

verdict: FAIL

## Round 3 (2026-12-09T21:21:02+08:00)

reviewed_scope: 4f02c452fbcd067d

## Findings

本轮无新 finding。

## 结论

- 前轮 finding 复核：
    - t0129_code_f0002 已消除（真修）。六处原址现均为脱敏值：`docs/tasks/t0129_ble_status_notify_and_hogp_wiring_tests/device_evidence/dumpsys_input_before_off.txt:71,117,166` 与 `docs/tasks/t0129_ble_status_notify_and_hogp_wiring_tests/device_evidence/dumpsys_input_after_on.txt:25,43,152` 的 `bluetoothAddress` 均为 `<redacted>`。三份 dumpsys 全文蓝牙地址正则命中 0，其余 `bluetoothAddress` 值均为未设置态，`serial`/`android_id`/`imei` 命中 0；五张 PNG 字节蓝牙地址命中 0。索引版同路径内容同样零命中，且 `git log --all -- <入仓路径>` 无记录、HEAD 仍为 diff_anchor，真实地址从未入史，公开仓入史风险已在提交前关闭。「AI Fei Bluetooth HID」节点计数 5→0→5 不变，证据链完整。
    - t0129_code_f0001 仍已消除：`src/app/src/test/java/com/aiou/agent/agent/StandaloneRuntimeWiringTest.kt:343` 以 hookDevices 记录，356-359 行回调内只记录不断言，373-377 行在测试线程精确断言全表，本轮重跑仍绿。
- 本轮新发现：0 条
- 未进表的提示：
    - 文件过大（降级规则仅提示，与 Round 2 同）：`standalone_agent_host.kt` 2146 行、`StandaloneRuntimeWiringTest.kt` 1042 行、`BleHogpReadinessAndReconnectTest.kt` 780 行；达 minor 阈值、未达 important 阈值，未产出可观测缺陷。
    - 任务目录蓝牙地址扫描仅命中既有测试假地址占位，非真实外设地址，不单独出 finding。
    - 本轮首次测试运行与并行 reviewer 同 build 目录相撞致 XML 写失败（同 Round 2 已知现象）；排除并发后单独重跑 BUILD SUCCESSFUL，两类 34 项全绿（20+14，failures/errors/skipped 均为 0）。
- 总体判断：f0002 真修且真实地址从未入史，节点计数证据不变；AC-0001~0005 独立重跑复验通过，AC-0006 证据完整且已脱敏；无未解决 critical / important。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。本轮独立重跑两类 34 项全绿（20+14）；生产接线 `statusJsonHandler`（`src/app/src/main/java/com/aiou/agent/agent/standalone_agent_host.kt:331`）经真实 transport 回调断言 host 身份守卫与实时状态更新。
- AC-0002：TICK-VALID，re_verified。本轮重跑通过：分裂态主页圆点与设置页连接行断言非绿色，BLE 就绪后圆点转绿、`peripheral_link` 告警行不存在且 `llAlertStack` 为 GONE。
- AC-0003：TICK-VALID，re_verified。本轮重跑通过：`smpSettleDelayMs()`（`src/app/src/main/java/com/aiou/agent/bridge/ble_hogp_coordinator.kt:41`）已挂载返回 0、未挂载返回 350，两次有界恢复恰 nudge 2 次，退让路径计数一致。
- AC-0004：TICK-VALID，re_verified。本轮重跑通过：`beforeReconnectHook`（`standalone_agent_host.kt:335`）经生产入口驱动，顺序断言与 hookDevices 测试线程全表断言（`StandaloneRuntimeWiringTest.kt:373-377`）成立，刷新谓词 `shouldRetryConnectAfterRefresh`（`standalone_agent_host.kt:343`）再次建连。
- AC-0005：TICK-VALID，re_verified。本轮重跑通过：链路转换与 InputDeviceListener 注册/注销断言成立；`systemBleHidReadyProvider` 无默认值、生产显式注入（`src/app/src/main/java/com/aiou/agent/executor/pointer_executor.kt:38`、`standalone_agent_host.kt:1933`），未就绪门禁拒绝（`pointer_executor.kt:105`）。
- AC-0006：TICK-VALID，trust_prior。reviewer 直接核查入仓证据：三份 dumpsys 节点计数 5→0→5、六处蓝牙地址已脱敏且全文零残留、五图存在；真机关闭/重开「输入设备」与语音触发本身无法独立重演，唤醒词字面留证口径由 test reviewer 判定。

coverage = 5 / 6

verdict: PASS
