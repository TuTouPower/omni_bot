# bundle_local_firmware_hid_bridge

## responsibilities

- ESP32-S3 单一统一固件：usb_abs/ble_abs/ble_rel 三路径 pointer-only HID（触摸+相对鼠标+滚轮+Consumer Home/Back），无键盘描述符（hid_bridge.ino:1-5）
- BLE HID 配对窗口与单 owner 锁定、GATT 编号控制会话（hello+HID_TOKEN、10s 空闲超时）、状态通知
- 板载语音：INMP441 I2S 采集、WakeNet9 唤醒检测（13 模型可选）、IMA ADPCM 音频帧、GPIO7/BOOT0 按键（短按开麦/急停、8s 长按 unpair）
- BLE OTA 双槽升级（app0/app1）与开机延时自检确认/回滚；可选 Wi-Fi TCP 调试通道（ENABLE_WIFI_DEBUG=1 时）

## interfaces

- USB HID：AbsMouse 触摸 Report 10（0..32767）+ Feature 11（Contact Count Maximum=2）+ Consumer 包裹 Mouse 物理集 Report 12（abs_mouse.h）；USBHIDConsumerControl 负责 AC_HOME=0x0223/AC_BACK=0x0224（hid_bridge.ino:83-84）
- BLE HID：Report Map 含 Mouse=2/Consumer=3/Touch=4/TouchMax=5（ble_hid.h:103-196），广播外观 BLE_APPEARANCE_HID_MOUSE（ble_hid.h:216），全单元无 Keyboard usage page，type/key 恒回 err keyboard disabled（hid_bridge.ino:478-480,513）
- GATT 控制 a1fe0000-.../控制 a1fe0001/状态 a1fe0002（WriteEncrypted/ReadEncrypted，gatt_control.h:29-56）；voice e6e2f001/音频 e6e2f002/控制 e6e2f003（字节 m/u/l/s/i/p/a，voice_service.h:25-67）；OTA b2fe…/数据 b2fe0001（4B 小端偏移+≤496B）/通知 b2fe0002（ota_service.h:58-77）
- 文本协议（protocol.h）：<id> <command>，id 纯数字，行/帧 ≤512B；命令 ping/status/result/wake_list/wake_set/ble_mode/unpair/reset/home/abs/tap/hold/swipe/move/flick/press/release/click/press_for/scroll/type/key/homescreen/back/ota\_*；in_mode PATH 前缀路径守卫；status JSON 含 mode/usb/ble/ble_abs/path_guard/keyboard/mic/ble_paired/pairing_window\_*/fw_version/ota_slot/ota_active（hid_bridge.ino:262-289）

## dependencies

- Arduino-ESP32（声明 esp32:esp32@4.0.0）+ TinyUSB（tusb/USBHID/USBHIDConsumerControl）、BLE/NimBLE、Preferences(NVS)、esp_ota_ops、ESP_I2S、ESP-SR WakeNet 与 model 分区 srmodels
- 构建链：src/firmware/build.sh → arduino-cli compile（custom 分区、16M、PSRAM=opi）→ scripts/pack_wake_models.py 打包唤醒模型；保密配置走 gitignore 的 secrets.h（WIFI_SSID/WIFI_PASS/HID_TOKEN/HID_PORT），仓内仅 secrets.example.h 占位
- App 端上下文（只读对照）：hid_protocol.kt 的 parseStatus/HidProtocol 与 PointerExecutor/BleOtaGatt/BleHidClient 是固件 status、命令语法、OTA 分块的消费方

## flows

- 启动：setup() 先 ota.initBootState()，bleHid.begin() 回调内在 server.start() 前注册 GATT/OTA/voice 服务（ble_hid.h:211-213），再 USB.begin()、配置 8s 看门狗（trigger_panic）并启动 voice 采集任务（Core0），subsystemsReady 后可选连 Wi-Fi 开 TCP
- 配对与连接：Preferences 读 owner → 无 owner 时开 180s 窗口；onConnect 单 peer 占位 → onIdentity 要求 bonded+encrypted 后 claim/match owner 并置 authorized；未授权 peer 由 service() 在窗口关闭时立即或 10s 后断开并剪除未授权 bond；GATT 侧再 hello token 鉴权、10s 未活动断会话并 releaseAll
- 命令执行：GATT 写回调仅入队（ring+portMUX），主循环 session.feed 鉴权/解析后 runGattCommand → runCommonCommand（路径守卫、OTA 互斥、status/result/ble_mode）→ runInputCommand → DualMouse/DualConsumer 按当前路径分发；路径切换/断链/超时/急停统一 releaseAll 发 neutral 报告
- 手势-paced 回放：move/swipe/hold 的等待轮询 waitWhileControlling 每 10ms 检查连接与路径变化并处理排队中的 reset/hello 中断；相对 move/flick/home 共享 8ms 步进与 1500ms 预算，超预算在发任何报告前拒绝
- 语音：Core0 capture 循环读 I2S 帧 → MicSignalMonitor 判 live/absent → WakeNet 分块 detect（dirty 后经 ensureClean 重建实例）→ 触发 VoiceSession 以 AF 帧（Start/Data/End，ADPCM）通知；wake_set 经 candidate 模型 load→NVS 保存→activate 后异步回复（校验 link+session epoch）
- OTA：ota_begin 释放输入并置 voice otaBusy → esp_ota_begin 非活动槽 → 数据包按顺序偏移入 ring、feedChunk 校验偏移/长度/首块头并流式 SHA → ota_end 验总长与 SHA、esp_ota_end、set_boot_partition、NVS pending、250ms 后重启；新固件 verifyRollbackLater 推迟确认，pollBootConfirm 在子系统就绪 1s 后 mark_valid，失败或 5s 超时 mark_invalid 回滚
- Wi-Fi 调试：candidate 3s 内以 hello TOKEN 鉴权替换为唯一 client（行累加器 512B、overflow 整行拒绝），与 GATT 共用 runCommand/keepReply 的 result 重放

## constraints

- 永不注册键盘：status 恒 keyboard=false，Android 软键盘保持可用；Consumer 仅 Home/Back 两键
- 路径守卫真实存在：parseGuardedCommand 只允许指针类命令带 in_mode，expectedPath 与当前路径不符回 err pointer path changed 不分发（protocol.h:414-449、hid_bridge.ino:500-502）；ble_rel 下 abs/tap/hold/swipe 被 commandAllowed 拒绝
- 单连接语义：BLE 单 peer、单 GATT 会话、Wi-Fi 单 client；帧/行上限 512B、request id 须纯数字；相对坐标 ±656、step 1..40、scroll ±127、hold 100..5000ms、swipe 100..2000ms、press_for 1..60000ms 在解析层校验
- BLE ready 门槛：Mouse+Consumer 已订阅且已发 neutral 报告 armed 后 hidReady 才为真（ble_hid.h:442-446,361-378）；语音还需 owner 链路、音频订阅与 MTU≥143（voice_service.h:374-376）；OTA 接收期 blocksCommand 阻断输入类命令
- 分区与引脚：16MiB，nvs 0x9000/0x5000、app0/app1 各 0x300000、model 0x9F0000/0x600000；I2S 用 GPIO4/5/6、PTT=7、BOOT=0，26-32 保留给 Flash/PSRAM 并有 static_assert
- USB 已挂载且未挂起时 usb_abs 恒优先于 BLE 路径（routing.h:27-31）；ble_abs 是否启用由电话订阅触摸报告与 ble_mode abs|rel 共同决定

## decisions

- pointer-only 设计（无键盘描述符 + HID_MOUSE 外观）以保住 Android 软键盘，文本注入不走 HID（README:3、hid_bridge.ino:3-5）
- Linux/Android 共存：相对鼠标包裹在 Consumer Control 应用集内，避免 hid-multitouch 压制相对回退设备（ble_hid.h:104-107、abs_mouse.h:143-144）
- 安全根分两层：BLE 层用 NVS 单 owner+180s 窗口+剪 bond 防陌生人占用 HID；控制层另用 HID_TOKEN hello 鉴权防已配对端冒充（未鉴权不产生 Command，control_session.h:54-60）
- 唤醒模型不直调有崩溃缺陷的 wakenet reset，改为 dirty 后在下次 detect 前整体重建实例（voice_service.h:153-180，注释引 ESP-SR 2.6.2）
- OTA 确认延后：verifyRollbackLater()=true 使 Arduino 不自动确认，1s 健康检查/5s 超时/任一子系统未就绪三路决定回滚或确认（hid_bridge.ino:771、ota_service.h:79-103）
- 模型包可离线构建：build.sh --download-models 仅首次下载校验，后续用 build/wake_models 缓存打包（README:19-26）

## evidence

- 全量读完单元 20 文件（hid_bridge.ino 1022 行、9 个纯逻辑头 protocol/pairing_window/control_session/routing/ota_session/audio/mic_probe/voice_session/wake_selection、ble_hid/abs_mouse/dual_hid/gatt_control/ota_service/voice_service、README、build.sh、partitions.csv、secrets.example.h）
- 契约对照（上下文只读）：App hid_protocol.kt parseStatus 要求 mode∈{usb_abs,ble_abs,ble_rel}、usb∈{ok,asleep}、ble∈{ok,unavailable}、ble_abs/path_guard/keyboard 必填布尔、mic∈{ready,absent,unknown}、可选 pairing 字段非负整数，与 statusJson 输出逐项吻合；HidProtocol.MAX_REQUEST_BYTES=512 与固件 LineAccumulator/kGattMaxFrameBytes 一致；isReplyFor/replyPayload 期望的 <id> ok|err 前缀与固件三处回帧（Wi-Fi/GATT/wake_reply）一致
- App 侧使用核对：PointerExecutor 所有指针动作经 sendPointer 发 in_mode <mode> <cmd>（tap/hold/swipe/home/move/press/release/click 均在固件 guarded 允许表内）且 pathGuard=false 时拒绝执行；BleOtaGatt 的 MAX_CHUNK_PAYLOAD=496、DEFAULT_WINDOW_BYTES=4096、chunk\<24 拒绝与固件 kMaxChunkPayload/默认窗口/首块头校验对齐
- 编译期契约：static_assert 保证 kAxisMax==AbsMouse::FULL、kRelativeMax==AbsMouse::MAX_MOVE、tap hold 80..100ms、引脚避开 26-32（hid_bridge.ino:750-752、protocol.h:23-24、audio.h:32-35）
- 模型数据结构（上下文核对）：build/wake_models 共 13 个目录且每个恰含 _MODEL_INFO_/wn9_data/wn9_index，目录名与 wake_selection.h 的 13 个 wn9\_\* name 一一对应；生成 srmodels.bin 3,783,697B < 6MiB model 分区，app bin 1,214,656B < 3MiB 槽位（仅核对结构与大小，未运行构建）
- 凭据核对（脱敏）：src/firmware/hid_bridge/secrets.h 未被 git 跟踪且被 .gitignore 命中，宏名齐全且非占位字样（仅查宏名/占位/长度特征，未读出或引用其值）；代码与日志中未见 token/IP 之外的凭据输出（Serial 仅打印 client authenticated、Wi-Fi IP、模型名与堆信息）
- 测试存在性（单元外，未执行）：tests/unit 下 firmware_protocol_probe/firmware_ota_probe/pairing_window_probe/firmware_audio_probe/firmware_wake_probe/firmware_sketch_probe 与 test_firmware\_\*.py 覆盖纯逻辑头与契约字符串，静态审阅未运行以遵守不构建约束

## uncertainties

- 未烧录/未构建/未跑 host probe：HID 描述符在 Android/Linux 上的实际枚举分类、NimBLE 回调相对 USB 挂起恢复的时序、ESP-SR 模型 create/destroy 的真实堆占用仅静态核对字节与调用点，真机行为待验
- 生成 sdkconfig（单元外构建产物）仅 grep 旁证 CONFIG_SECURE_BOOT 未设置；scripts/pack_wake_models.py 与 firmware_flash.py 不在单元 files 内未深审，模型包计数头格式只按 voice_service.h 的读取方式与现存目录结构推断
- voice 启动时若全部模型 load 失败，selection 无自动重试入口、wake_set 为唯一恢复路径一节系静态推断，未以真机注入 heap 故障验证
- BLE 回调线程与主循环/Core0 语音任务的 Preferences 内部线程安全、TinyUSB 跨核同步依赖 esp32:esp32@4.0.0 框架实现，未在该版本框架源码内复核（单元内仅核 atomics/portMUX/mutex 使用点）
- OTA 槽位验证的 esp_ota_end 内部对签名/校验段的完整性检查范围随 sdkconfig 而变，单元文件内未见显式签名验证调用，真机以篡改镜像验证拒绝路径待验

## Findings

- [Medium][90] src/firmware/build.sh:25 — 构建不校验空/占位 HID_TOKEN，Wi-Fi 调试可用空口令或仓内已知占位口令登录

    - ID: f_firmware_01; verification: static
    - Evidence: secrets.example.h:5 将 HID_TOKEN 定义为仓内已知字面值 GENERATE_A_RANDOM_TOKEN；build.sh:25-28 对 secrets.h 只查文件存在（-f），未校验 HID_TOKEN 非空、非占位或最小长度; hid_bridge.ino:47-49 只保证 HID_TOKEN 宏存在，未定义时默认空串；serviceCandidate 在 hid_bridge.ino:601 以 "hello "+HID_TOKEN 为期望行——token 为空时 LAN 客户端发送 "hello " 即可在 :611-621 被置 authenticated=true 并接管唯一调试通道; GATT 侧 control_session.h:45 对空 token 是 fail-closed，但占位 token 会让 BLE 与 Wi-Fi 两通道共用一个公开已知口令；本地 secrets.h 经脱敏核对确为 gitignore 且非占位，缺陷在于构建防误用缺失而非仓内已泄漏真值
    - Impact: 用户照抄 secrets.example.h 或漏填 HID_TOKEN 编译 ENABLE_WIFI_DEBUG=1 固件后，同一 LAN 内任意主机无需任何秘密即可通过 TCP 鉴权发送任意 HID 命令；BLE 通道在占位口令下同样可被已知口令登录
    - Fix: build.sh 编译前阻止空/占位/过短 HID_TOKEN：从 secrets.h 提取该宏校验非 YOUR\_/GENERATE\_ 占位字样且长度至少 16（建议随机生成），不满足直接退出；空 token 在 ino 侧对 Wi-Fi 通道也应改为编译失败而非默认空串

- [Medium][80] src/firmware/hid_bridge/ble_hid.h:32 — 180 秒窗口内首个 Just-Works bonded 设备即成永久 owner，无带外确认

    - ID: f_firmware_02; verification: static
    - Evidence: ble_hid.h:32-33 使用 NoInputNoOutput 且 authenticationMode(true,false,true)，无用户确认或 MITM 保护通道; pairing_window.h:12 窗口 180000ms；:60-70 canClaimOwner/claimOwner 仅要求 owner 为空且窗口未过期; ble_hid.h:66-71 onIdentity 在 bonded+encrypted+窗口内即把对方 IdAddress 写入 NVS phone 并置 authorized；:75-77 之后仅匹配该地址，其余连接被拒并剪 bond；README:71 明确记载该首绑锁定语义; 窗口于每次无 owner 开机重新打开（pairing_window.h:19-23 begin 以 owner.empty() 开窗），非仅首次配对
    - Impact: 窗口内（首次开机或 unpair 后 180 秒）物理范围内攻击者抢先完成绑定即可占据单 peer 的永久 owner 槽，合法手机被拒直至用户按住物理键 8 秒 unpair；攻击者不知 HID_TOKEN 故不能发 GATT/OTA 命令，影响限于配对劫持、合法设备拒绝服务与 HID 主机占用
    - Fix: claim owner 增加带外确认：要求 claim 时刻物理按键被按住（设备已有 PTT/BOOT 键）或随机码核对，并缩短无 owner 窗口；至少在 App 连接成功时显著提示核对设备身份防止静默抢绑

- [Medium][75] src/firmware/hid_bridge/ota_session.h:252 — OTA 只验客户端自带 SHA-256，无镜像签名与版本单调性，SHA 只防传输损坏

    - ID: f_firmware_03; verification: static
    - Evidence: protocol.h:225-261 的 ota_begin 由同一客户端同时提供 size、sha256 与 window，完整性锚点来自待验数据本身; ota_session.h:252-262 verifyEnd 把流式 SHA 与客户端给出的 expectedSha\_ 做常量时间比较，通过仅证明传输无损；ota_service.h:202-214 随后 esp_ota_end+set_boot_partition 走 ESP 镜像完整性/激活路径; 单元内 partitions.csv 各分区 Flags 为空、build.sh 无签名或安全启动步骤，未见固件签名验证调用；begin 路径不比较 AIOU_FW_VERSION（ota_session.h:15 该版本只在 ota_info 上报，ota_service.h:107），无降级拒绝; 上下文旁证：现存生成 sdkconfig 中 CONFIG_SECURE_BOOT 未设置（单元外构建产物，仅作旁证）
    - Impact: BLE 加密+HID_TOKEN 是唯一信任根：手机端或更新包供应链被替换时，攻击者可刷入任意镜像或降级旧固件，设备无独立能力识别；SHA-256 校验无法提供真实性保证
    - Fix: 引入镜像签名验签（如 ESP32 Secure Boot V2 或固件内固化公钥的签名校验）并校验安全版本单调递增；签名私钥不入仓，ota_begin 增加版本/安全版本比较，验签失败拒绝写槽

- [Low][85] src/firmware/hid_bridge/hid_bridge.ino:606 — Wi-Fi 未鉴权失败 hello 触发全局 releaseAll，可跨通道中断正在按住的输入

    - ID: f_firmware_04; verification: static
    - Evidence: serviceCandidate():599-607 鉴权失败（行不符或溢出）发 err auth、discardCandidate 后，只要 Wi-Fi 侧 authenticated 为假即在 :606 调用 releaseAll(); releaseAll():207-222 清除 BLE 本地按压状态并发送 neutral 报告、清 holdUntil、复位 voice gesture 标记；该标志仅代表 Wi-Fi client 是否存在，与 BLE GATT 会话无关; 失败路径无退避/限速：candidate 撞限 3s（AUTH_TIMEOUT_MS:82），失败立即 discard 可重连反复尝试，同时占用唯一 candidate 槽阻塞合法调试连接
    - Impact: 仅 ENABLE_WIFI_DEBUG=1 时，LAN 内未持 token 的主机可在命令间隙反复发送错误 hello，取消合法的 bare press/press_for 长按与相对 press-release 链路（及 voice 手势标记），并阻断调试通道接入
    - Fix: 未鉴权失败时只丢弃 candidate、不调 releaseAll（保持其注释意图并去掉对全局输入的副作用）；增加失败退避（短时拒绝新 candidate）；仅 authenticated 会话断开（含被新鉴权者替换）才 releaseAll

- [Low][85] src/firmware/hid_bridge/voice_service.h:237 — 模型分区计数必须恰等于 13 才注册任何唤醒模型，子集或跨版本模型包使唤醒全量静默失效

    - ID: f_firmware_05; verification: static
    - Evidence: voice_service.h:233-246 读 model 分区首 word count，仅当 count==kWakeModelCount（wake_selection.h:29 为 13）才 esp_srmodel_init 并按名 add 注册；:255 无论 count 是否匹配都置 initialized\_=true; 现状正常路径成立：上下文核对 build/wake_models 的 13 个目录各含 _MODEL_INFO_/wn9_data/wn9_index，srmodels.bin 3,783,697B 小于 partitions.csv:7 的 6MiB model 分区; 但计数不符时 selection 保持空集，wake_list 回空表且 status 无字段区分空分区与计数不符，日志也未记录实际 count，排障只能靠猜
    - Impact: 仅刷 app、保留旧模型包或将来模型数变化的合法组合上，分区里明明有可用模型却全部不可见、唤醒功能静默失效（PTT 与手机麦兜底仍在），且无响亮错误信号
    - Fix: 改为 count>=1 即初始化并注册与 kWakeModels 的名称交集；计数不符时 log_e 输出实际/期望值并可在 wake_list 附近上报诊断，避免把子集包误判为空分区

- [Low][75] src/firmware/hid_bridge/hid_bridge.ino:802 — 看门狗仅在 loop 顶部复位，排队命令累计执行可超过 8 秒触发 panic 重启

    - ID: f_firmware_06; verification: static
    - Evidence: hid_bridge.ino:802-804 配置 WATCHDOG_MS=8000、trigger_panic=true，主循环例行复位只有 :892 loop 顶一处（setup 的 Wi-Fi 连接等待 :822 是另一处手动复位）; waitWhileControlling():291-300 与 movePacedInternal():183-200 用 delay 轮询等待但不复位看门狗；单命令上限本身低于 8s（hold≤5000ms protocol.h:25-26、swipe≤2000ms、相对预算 1500ms ino:76）; 但 processGattControlFrames():849 的 while(takeFrame) 与 Wi-Fi :1007 的 while(client.available()) 连续处理多条命令，中途不返回 loop 顶，两条 5s hold 串行即可超过 8s
    - Impact: 经 BLE 缓冲排队的帧或 Wi-Fi 一次性灌入的多行命令会让任务看门狗 panic 整机重启、动作中断需重连；App 正常串行请求-回复不易触发，属对抗/异常客户端下的健壮性缺口
    - Fix: 在 waitWhileControlling/movePaced 轮询与每处理一条帧/一行之前调用 esp_task_wdt_reset()（或限制每轮 loop 至多执行一条命令后交还顶部复位），使复位频率与队列深度解耦

- [Low][85] src/firmware/build.sh:30 — build.sh 不固定 ESP32 core 版本，与声明的 4.0.0 及 NimBLE 行为假设存在漂移

    - ID: f_firmware_07; verification: static
    - Evidence: build.sh:5-8 仅 command -v arduino-cli，错误提示提到 esp32:esp32@4.0.0 但不校验实际版本；:30 FQBN=esp32:esp32:esp32s3:... 无 @version 后缀，:34 compile 用环境已装默认 core; hid_bridge.ino:5 声明 Build with esp32:esp32@4.0.0；ble_hid.h:34-35 明确依赖 4.0.0 上 NimBLE securityRequestCb 不触发、需 onIdentity+剪 bond 兜底的版本行为
    - Impact: 开发机升级 core 后构建在无警告下切换 BLE 栈行为，配对/HID 回调结论不可复现、跨机器构建不可移植，旧版本真机回归结论失效
    - Fix: FQBN 固定 esp32:esp32@4.0.0:esp32s3:... 或编译前用 arduino-cli core list 校验版本不一致即退出；构建日志输出实际 core 与 arduino-cli 版本

## views

```json
{
  "security": {
    "status": "completed",
    "reviewer": "subagent_local_firmware"
  },
  "correctness": {
    "status": "completed",
    "reviewer": "subagent_local_firmware"
  },
  "contracts": {
    "status": "completed",
    "reviewer": "subagent_local_firmware"
  },
  "performance": {
    "status": "completed",
    "reviewer": "subagent_local_firmware"
  },
  "design": {
    "status": "completed",
    "reviewer": "subagent_local_firmware"
  },
  "robustness": {
    "status": "completed",
    "reviewer": "subagent_local_firmware"
  },
  "tests": {
    "status": "completed",
    "reviewer": "subagent_local_firmware"
  },
  "documentation": {
    "status": "completed",
    "reviewer": "subagent_local_firmware"
  }
}
```

## files_reviewed

```json
[
  "src/firmware/build.sh",
  "src/firmware/hid_bridge/README.md",
  "src/firmware/hid_bridge/abs_mouse.h",
  "src/firmware/hid_bridge/audio.h",
  "src/firmware/hid_bridge/ble_hid.h",
  "src/firmware/hid_bridge/control_session.h",
  "src/firmware/hid_bridge/dual_hid.h",
  "src/firmware/hid_bridge/gatt_control.h",
  "src/firmware/hid_bridge/hid_bridge.ino",
  "src/firmware/hid_bridge/mic_probe.h",
  "src/firmware/hid_bridge/ota_service.h",
  "src/firmware/hid_bridge/ota_session.h",
  "src/firmware/hid_bridge/pairing_window.h",
  "src/firmware/hid_bridge/partitions.csv",
  "src/firmware/hid_bridge/protocol.h",
  "src/firmware/hid_bridge/routing.h",
  "src/firmware/hid_bridge/secrets.example.h",
  "src/firmware/hid_bridge/voice_service.h",
  "src/firmware/hid_bridge/voice_session.h",
  "src/firmware/hid_bridge/wake_selection.h"
]
```
