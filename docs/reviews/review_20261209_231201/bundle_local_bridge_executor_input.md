# bundle_local_bridge_executor_input

## responsibilities

- BLE GATT 私有控制通道与系统 HOGP 输入通道的建连、鉴权、断连复位、自动重连与脑裂恢复（ble_gatt_transport/ble_bridge_session/ble_hid_client/ble_hogp_coordinator）
- HID 编号协议与固件契约解析：status 三路径模式、wake_list/wake_set、事件分发、请求行与回复校验（hid_protocol）
- 三路径指针执行与回退：usb_abs 直点、ble_abs 绝对触控探测缓存、ble_rel 相对步进与固件 home 归零（pointer_executor/ble_pointer_preference）
- BLE OTA 客户端与镜像校验：分区查询、窗口分块、SHA-256、重启后自检与回滚判定；内置固件清单与语义版本比较（ble_ota_gatt/ble_ota_image/bundled_firmware）
- 语音 GATT 帧解包与控制字节兼容层（ble_voice_gatt）
- 无实体键盘文本注入级联：无障碍直填、输入法整段直交、剪贴板粘贴菜单、页面数字盘、软键盘点击，写后回读诚实回执（text_input_router/android_text_sinks/ime_commit_and_readback/paste_callback_registry）

## interfaces

- 编号控制协议：hello <token> 后 <id> <command>，回复 <id> ok/err；命令含 status/wake_list/wake_set/ble_mode abs|rel/in_mode PATH POINTER/reset/release/home/tap/hold/swipe/move/press/click/unpair/ota_info/ota_begin/ota_end/ota_abort
- GATT 服务：控制 a1fe0000/0001/0002、语音 e6e2f001/0002/0003、OTA b2fe0000/0001/0002，与固件头文件 UUID 逐一一致
- HidTransport 接缝（write/writeCurrent/writeEmergency/state）与 OtaTransport 接缝（sendControl/writeDataChunk/flushAck/waitRebootAndReconnect），生产实现/适配在单元外
- TextInputRouter 路由枚举 EMPTY/NODE_SET_TEXT/IME_COMMIT_TEXT/MOUSE_PASTE_MENU/PAGE_KEYPAD_TAP/SOFT_KEYBOARD_TAP 与提交路由 PAGE_SUBMIT_BUTTON/SOFT_KEYBOARD_ACTION_KEY

## dependencies

- Android BluetoothGatt/Scan、InputDevice 枚举、AccessibilityService 节点与窗口、系统剪贴板、API33 Accessibility InputMethod
- 固件 src/firmware/hid_bridge 的 protocol.h/gatt_control.h/control_session.h/ota_service.h/ota_session.h/audio.h/ble_hid.h/hid_bridge.ino（只读对照）
- SharedPreferences（last_address、ble_pointer_prefs）、org.json、MessageDigest SHA-256

## flows

- 连接流：发现已配对设备→HOGP 让步与 SMP 落定→GATT 发现/MTU→依次订阅 WRITE/NOTIFY/STATUS/VOICE/OTA CCCD→hello 鉴权→断连后 resetOnReconnect 时先发 reset
- 急停流：emergencyStop 递增 stopEpoch 并清 pending，经 writeEmergency 旁路普通队列发 reset；断连/急停使在途手势的 isCurrent 与 epoch 校验失败，执行器 safeRelease 兜底
- 指针流：每动作先读 status 并强制 path_guard 与 HID 就绪→AUTO/FORCE_ABS/FORCE_REL 解析有效模式（ble_abs 探测走系统触屏枚举、同名多 descriptor 保守拒绝）→in_mode 守卫下发，相对路径步数上限与屏幕几何变化触发重新 home
- 文本流：聚焦目标→密码前检→NODE_SET_TEXT→IME_COMMIT_TEXT→剪贴板长按粘贴→页面数字盘→短文本软键盘；每级写后回读三态（匹配/不匹配降级/无节点停止），仅已核验或掩码非空时允许提交
- OTA 流：本地镜像头校验→ota_info→ota_begin(size,sha,window)→4 字节小端偏移分块窗口传输→ack 逐窗确认→ota_end 固件常数时间 SHA 与 esp_ota_end→重启回连→pending_verify 轮询→槽位切换/运行 SHA/回滚标记判定

## constraints

- 请求行上限 512 字节且不得换行；绝对坐标 0..32767；move/flick ±656 且 step 1..40；hold 100..5000ms；swipe 100..2000ms（固件 protocol.h，App 侧仅部分前置校验）
- 固件永不注册键盘描述符，type/key 恒 err keyboard disabled；status 必含 mode/usb/ble/ble_abs/path_guard/keyboard，模式仅 usb_abs/ble_abs/ble_rel，未知即拒
- OTA 单块载荷上限 496 字节、窗口 ack、镜像须 ESP32-S3 头（magic 0xE9、chip 0x0009、appDesc 魔数 0xABCD5432）、最小 288 字节
- 密码框在风险拦截开启时禁止写入/清空/明文回读（inspector 门禁），IME 直交与节点直填本身无独立密码门禁、仅靠路由器前检
- 手势必须以 in_mode 当前路径下发，路径变化时固件拒绝且不产生报告；断连与 10 秒空闲会话超时由固件释放全部按住输入

## decisions

- ble_abs 能力探测只查系统外接直驱触屏枚举与同名 descriptor 唯一性，不实际发送触控验证，结果按手机型号@外设 MAC 持久化；HID 未就绪时不写 UNSUPPORTED，FORCE_REL/FORCE_ABS 可覆盖缓存
- HOGP 协调：建连前让步系统 HID 服务、MTU 前 SMP 落定、脑裂时有界释放 GATT ACL 后回连，重试上限后保留控制连接并暴露未就绪
- OTA 成功判定为槽位切换或运行 SHA 匹配（固件端已校验全包 SHA 与 esp_ota_end 镜像完整性）；回滚标记优先于成功判定
- 文本级联中 clear_first 不再盲发清空，各通道以自身覆盖/清空语义协同，粘贴通道在菜单出现后才清空并重定位按钮

## evidence

- UUID 与帧格式核对一致：BleControlGatt/BleOtaGatt/BleVoiceGatt 分别对 gatt_control.h:24-27、ota_service.h:23-25、voice_service.h；音频 AF 版本1/flags/小端 seq 与长度对 audio.h AudioFramer.build
- status 契约一致：HidProtocol.parseStatus 强校验 usb/ble/ble_abs/path_guard/keyboard，与 hid_bridge.ino statusJson()；bleHidReady 由 ble=ok 派生、usb_abs 时 hidReady 取 usb=ok
- 指针范围一致：axis 映射 0..1000→0..32767，默认 maxAxisChunk 600/maxDiagChunk 300 在固件 ±656 内，axisStep 4/diagStep 2 在 1..40 内；模式名小写与固件 pathName 一致
- 急停与断连语义有专测覆盖：BleHidClientTest 的手势中急停、入队前急停失效、重鉴权单次、并发 err auth 单次 hello；BleAbsFallbackExecutorTest 覆盖热插拔路径拒绝与相对步中急停中止
- OTA 双端校验闭环：App OtaImageValidator 头/芯片/大小/SHA 与固件 ota_session validateEsp32S3Header/verifyEnd 常数时间比对，BleOtaTest 覆盖窗口流、取消、回滚与二次重启

## uncertainties

- WRITE_TYPE_NO_RESPONSE 时 Android 是否回调 onCharacteristicWrite 因 OEM 栈而异：BleGattTransport.writeOtaChunk 对无响应写仍等待 writeAck（最长 8 秒/块），静态审阅无法确认目标机型栈行为，需真机日志
- AndroidBleAbsProbe 仅凭 InputDevice 枚举与 descriptor 唯一性判定，不验证触控报告被系统实际接受；固件描述符变更或 Android HID 缓存陈旧时 SUPPORTED 缓存无运行时反馈失效路径，真机行为待验
- HOGP 就绪定义不一致：协调器以鼠标或触屏任一挂载即视为已挂载（含 SMP 落定跳过），探针只认直驱触屏；相对鼠标已挂载而触屏子节点未挂载的时序窗口在真机上的出现概率无法静态判定
- 无 id 裸回复（固件 err auth 等）在普通指令与急停并发时的路由优先级（普通槽优先于急停槽）仅在会话过期与混合在途极窄时序可达，静态无法确认频率与影响
- OtaTransport 生产适配（flushAck/waitRebootAndReconnect）与 BleBridgeSession 调用方补偿在单元外，OTA 重启回连的 12 秒自检截止与底层回复超时叠加总时长未在单元内闭环验证
- WebView/自绘密码框是否置 isPassword 或经 EditText 类名被识别依应用实现而定，inspectTargetField 忽略 targetPoint 只读当前聚焦节点，静态无法确认各类编辑器上的密码前检命中率

## Findings

- [Medium][85] src/app/src/main/java/com/aiou/agent/bridge/ble_gatt_transport.kt:434 — GATT 回复超时后自动重发同一指令，非幂等动作可能重复执行

    - ID: f_bridge_01; verification: static
    - Evidence: exchange() 以 repeat(MAX_WRITE_RETRIES+1) 在 writeFrame 成功后 poll 回复 8 秒，超时（reply==null）直接重发同一行同一序号（434-441 行），且该路径覆盖 hello 与全部编号指令、无幂等分类; tap/click/swipe/press/unpair/wake_set/ota_begin 等均经 BleHidClient.send 走此路径；固件 README 明确只有幂等指令可在回复丢失后重试; 固件支持按序号重放结果（protocol.h Kind::kResult、hid_bridge.ino recentReply 保存最近 8 条），App 从不发送 result 查询，直接重发第二遍执行; ota_begin 场景具体化：首发已在固件开启会话但回复丢失超 8 秒时，重发得到 err ota already active（ota_session.h begin 状态非 Idle），客户端按失败收尾且该分支不发 ota_abort，OTA 会话遗留阻塞后续命令
    - Impact: 回复延迟超过 8 秒但首发已被固件执行时，tap/click 可能双击、swipe 可能在已变化界面上重放、unpair/ota_begin 出现二次错误语义；OTA 开始阶段失败后外设停留在 Receiving 态阻断普通 HID 命令直至断连。
    - Fix: 回复超时后不再重发原指令：改用新序号发送 result \<原序号> 取回放回复（注意双层 ok 前缀解包），或仅对 ping/status/reset/release 等幂等集合重试；ota_begin 超时后先查询 ota_info/尝试 result 回放或发 ota_abort 收尾再判定失败。

- [Medium][90] src/app/src/main/java/com/aiou/agent/input/ime_commit_and_readback.kt:106 — API33 输入法桥丢弃 InputConnection 布尔结果，恒报提交与清空成功

    - ID: f_bridge_02; verification: static
    - Evidence: Api33ImeBridge 的 finishComposingText/deleteSurroundingText/commitText 三个适配方法均执行 ic 调用后直接返回 true（95-109 行），丢弃 InputConnection 原生 Boolean 返回值; 外层 commitWholeText 依赖适配器返回值区分 COMMITTED_WITH_CLEAR 与 COMMITTED（69-81 行），桥层恒 true 时 deleteSurroundingText 被编辑器拒绝也不影响结论; 类文档承诺无活跃输入连接时返回 false 交降级（50-54 行），但桥层只要拿到非空 InputConnection 对象即恒真；现有注入式单测以假适配器模拟返回值，绕过了该桥实现
    - Impact: 输入法拒绝 commitText 或 deleteSurroundingText 时回执谎报已上屏/已清空：路由器在无可读节点时据此停止级联并以 unobservable 计为已执行（countsAsCommitted），clearFirst 回执字段错误，可能跳过本应执行的粘贴降级。
    - Fix: Api33ImeBridge 三方法直接返回 ic 调用结果；finishComposingText 直接调 ic.finishComposingText() 取其返回值，不再以空 commitText 模拟。

- [Medium][85] src/app/src/main/java/com/aiou/agent/input/android_text_sinks.kt:489 — 粘贴文本写入系统剪贴板后从不清除，敏感文本长期残留

    - ID: f_bridge_03; verification: static
    - Evidence: TransientClipboardActivity.commitAndFinish 将文本 setPrimaryClip 到系统剪贴板（489 行）后仅移除暂存表，ClipManager 中的内容保留到下一次被覆盖; 全仓 src 主代码无 clearPrimaryClip 调用（grep 零命中）；MouseMenuClipboardPaster 粘贴成功/失败与回读后均不清理剪贴板，AndroidClipboardWriter 只消费结果布尔; 该通道承载 Agent 任意文本（含风险拦截关闭时写入密码框的文本），粘贴菜单点击依赖剪贴板现值，流程上必然先写入后使用
    - Impact: 搜索词、表单内容乃至密码文本会留在系统剪贴板与输入法剪贴板历史中，后续被用户切换的前台应用或输入法剪贴板面板读取，扩大敏感信息暴露面与保存时间。
    - Fix: 粘贴点击窗口关闭且回读完成后、确认剪贴板仍为本请求写入（标签 aiou_input/内容比对）时清空：优先在瞬态页焦点上下文 clearPrimaryClip，不支持时以空文本 ClipData 覆盖，并补成功/失败/无菜单三路清理测试。

- [Medium][75] src/app/src/main/java/com/aiou/agent/input/text_input_router.kt:473 — 密码框掩码非空即判已提交并允许顺手提交，旧密码残留同样成立

    - ID: f_bridge_04; verification: static
    - Evidence: evaluateReadback 在密码允许时仅判断掩码文本非空即返回 MaskedNonEmpty（473-482 行），不比较请求长度、不比较写入前掩码长度，代码注释自认旧值残留时同样成立（320 行）; dispatchWithReceipt 在 maskedUnverified 时仍调用 submit()（234-237 行）；TextInputReceipt.countsAsCommitted() 将 maskedUnverified 计为成功（ime_commit_and_readback.kt:198）; clearFirst 时若清空实际失败但旧密码仍在框内，掩码非空同样被接受为本轮写入成功，无从与新文本区分
    - Impact: 风险拦截关闭并启用 submit 时，本轮写入实际失败（直填被忽略/清空未生效）会把框内旧密码当作新密码提交，导致错误凭证登录、账号锁定或向错误表单发送旧凭证。
    - Fix: 写入前记录掩码长度基线；仅当写入后掩码长度与请求文本长度一致（clearFirst 时另要求清空成功或长度相对基线符合预期）才判 MaskedNonEmpty，否则判 Mismatch 继续降级或中止且不提交；长度不可得时保持未核验并不放行 submit。

- [Low][85] src/app/src/main/java/com/aiou/agent/input/text_input_router.kt:214 — 空文本清空路径在无可读节点时谎报 verified

    - ID: f_bridge_05; verification: static
    - Evidence: 空文本+clearFirst 分支：emptyVerified = postClear==null || 非密码且文本为空（214 行），postClear 为 null（无 inspector、无聚焦节点或清空后节点消失）时直接判已核验; 同分支 clearedFirst 取 clearFocusedField() 结果（212 行），可在 cleared=false 时仍返回 verified=true 且 unobservable 默认 false，与其他通道三态回读（469 行 Unobservable）口径不一致; 无节点场景下清空是否生效完全不可知，回执却呈现与真实回读一致相同的 verified 语义
    - Impact: 上层可能把未清空的输入框当作已清空继续追加或宣称任务完成，留下旧文本污染后续输入，且诊断中看不到未核验标记。
    - Fix: postClear==null 时返回 verified=false 且 unobservable=true（或要求 cleared 与可读空框同时成立才 verified）；无 inspector 配置空清空应明确失败而非成功。

- [Low][85] src/app/src/main/java/com/aiou/agent/bridge/ble_bridge_session.kt:65 — 会话直连鉴权失败抛异常且不关闭已建立的 GATT 连接

    - ID: f_bridge_06; verification: static
    - Evidence: connect(device) 在 transport.connect 成功后调用 client.connect() 无 try/catch（58-68 行）：hello/reset 失败直接向上抛 HidLinkException，GATT 连接与断连回调保持活跃; 同一类 autoReconnect 路径对 connectTransport/client.connect 异常统一 catch 并 transport.close()（93-116 行），两条建连路径清理语义不一致；函数签名返回 Boolean 暗示失败以 false 表达而非抛异常; 当前生产调用方捕获异常后关闭会话可缓解，但单元 API 本身泄漏连接占用固件单所有者链路直至调用方自行关闭
    - Impact: 鉴权口令错误或 reset 失败时后台自动重连回调仍可能在已连接未鉴权链路上触发，重复鉴权失败与状态机错位；泄漏连接占用外设唯一所有者连接槽，阻止后续正常连接。
    - Fix: connect(device) 对 client.connect() 包裹 try/catch：失败时 transport.close()、onStateChanged(connect_failed) 并统一以 false 或清理后重抛，与 autoReconnect 路径对齐。

- [Low][85] src/app/src/main/java/com/aiou/agent/bridge/ble_gatt_transport.kt:136 — 生产 GATT 传输与 API33 IME 桥的关键路径被假实现绕过、无直接单测

    - ID: f_bridge_07; verification: static
    - Evidence: BleHidClientTest 以 FakeTransport/自定义 HidTransport 注入（19-52、133-163 行），BleGattTransport 的 offerReply 路由、exchange 重试与急停并发下发从未被直接调用; text_input_cascade_test 以假 ImeTextCommitter 注入（21-28 行），Api33ImeBridge 的 finish/delete/commit 布尔传播无任何单元用例（单元测试全部 @Config sdk=32）; OTA 与 HOGP 测试同样以 FakeOtaTransport/反射回调覆盖上层状态机，真实 BleGattTransport 的 otaNotifyQueue/pollOtaNotify/writeAck 等待路径未被触达
    - Impact: f_bridge_01、f_bridge_02 类错误恰位于被假实现绕过的接缝后，回归测试全绿也无法发现；今后修改路由/重试/桥返回值时无安全网。
    - Fix: 抽出 offerReply 纯路由逻辑补表驱动单测（编号回复、裸 err auth、并发急停场景）；以 sdk=33 + 假 InputConnection 返回值测 Api33 桥三方法布尔传播；exchange 超时不重发非幂等命令补回归用例。

## views

```json
{
  "security": {
    "status": "completed",
    "reviewer": "subagent_local_bridge_input"
  },
  "correctness": {
    "status": "completed",
    "reviewer": "subagent_local_bridge_input"
  },
  "contracts": {
    "status": "completed",
    "reviewer": "subagent_local_bridge_input"
  },
  "performance": {
    "status": "completed",
    "reviewer": "subagent_local_bridge_input"
  },
  "design": {
    "status": "completed",
    "reviewer": "subagent_local_bridge_input"
  },
  "robustness": {
    "status": "completed",
    "reviewer": "subagent_local_bridge_input"
  },
  "tests": {
    "status": "completed",
    "reviewer": "subagent_local_bridge_input"
  },
  "documentation": {
    "status": "completed",
    "reviewer": "subagent_local_bridge_input"
  }
}
```

## files_reviewed

```json
[
  "src/app/src/main/java/com/aiou/agent/bridge/ble_bridge_session.kt",
  "src/app/src/main/java/com/aiou/agent/bridge/ble_gatt_transport.kt",
  "src/app/src/main/java/com/aiou/agent/bridge/ble_hid_client.kt",
  "src/app/src/main/java/com/aiou/agent/bridge/ble_hogp_coordinator.kt",
  "src/app/src/main/java/com/aiou/agent/bridge/ble_ota_gatt.kt",
  "src/app/src/main/java/com/aiou/agent/bridge/ble_ota_image.kt",
  "src/app/src/main/java/com/aiou/agent/bridge/ble_voice_gatt.kt",
  "src/app/src/main/java/com/aiou/agent/bridge/bundled_firmware.kt",
  "src/app/src/main/java/com/aiou/agent/bridge/hid_protocol.kt",
  "src/app/src/main/java/com/aiou/agent/executor/ble_pointer_preference.kt",
  "src/app/src/main/java/com/aiou/agent/executor/pointer_executor.kt",
  "src/app/src/main/java/com/aiou/agent/input/android_text_sinks.kt",
  "src/app/src/main/java/com/aiou/agent/input/ime_commit_and_readback.kt",
  "src/app/src/main/java/com/aiou/agent/input/paste_callback_registry.kt",
  "src/app/src/main/java/com/aiou/agent/input/text_input_router.kt",
  "src/app/src/test/java/com/aiou/agent/bridge/BleHidClientTest.kt",
  "src/app/src/test/java/com/aiou/agent/bridge/BleHogpReadinessAndReconnectTest.kt",
  "src/app/src/test/java/com/aiou/agent/bridge/BleOtaTest.kt",
  "src/app/src/test/java/com/aiou/agent/bridge/BundledFirmwareTest.kt",
  "src/app/src/test/java/com/aiou/agent/bridge/HidProtocolTest.kt",
  "src/app/src/test/java/com/aiou/agent/executor/BleAbsFallbackExecutorTest.kt",
  "src/app/src/test/java/com/aiou/agent/executor/BlePointerPreferenceStoreTest.kt",
  "src/app/src/test/java/com/aiou/agent/executor/InMemoryBlePointerPreferenceStore.kt",
  "src/app/src/test/java/com/aiou/agent/executor/PointerExecutorTest.kt",
  "src/app/src/test/java/com/aiou/agent/input/AndroidTextSinksTest.kt",
  "src/app/src/test/java/com/aiou/agent/input/KeyboardlessTextRouterTest.kt",
  "src/app/src/test/java/com/aiou/agent/input/PasteCallbackRegistryTest.kt",
  "src/app/src/test/java/com/aiou/agent/input/text_input_cascade_test.kt"
]
```
