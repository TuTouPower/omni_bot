# Task spec

## 背景

- 来源：用户提出（评估外接硅麦接线复杂度与单块 ESP32-S3 裸板便携性后，明确手机 App 与合一固件须同时支持「带麦克风外接装置」与「不带麦克风纯单板外接装置」两种硬件形态；同时归并 `t0095` 外设语音实测与 `t0118` 旁支草稿 `t0129` 的 BLE 状态通知/HOGP 接线测试收口）。
- 内容：在保持蓝牙/USB 硬件级防风控物理触控能力完全一致的前提下，使欧宝手机 App 与合一固件同时原生兼容「带外接 I2S 麦克风装置」与「不带麦克风纯单块 ESP32 开发板」两种形态，自动识别或按需切换收音与唤醒链路：
    1. **外设麦克风能力自探测与实体键协同**：固件自动识别外接 I2S 硅麦是否有效接入（区分有效音频信号抖动与未接麦全零/恒定浮空电平）并在 `status` 与实时状态通知中上报麦克风状态；板载 `BOOT` 键保留长按 8 秒重配解绑，短按在空闲态上报「一键触发收音」事件、在任务或手势运行态优先触发硬件急停释放全部输入。
    2. **双形态语音链路与零常驻手机录音红线**：带麦外设继续走板载离线唤醒词与 BLE 音频流（零手机录音占用、零顶栏绿点、零 `RECORD_AUDIO` 权限索取）；无麦单板严禁在手机后台常驻开麦跑唤醒，统一通过「短按开发板 `BOOT` 键 / 点击悬浮胶囊或主页 `🎙️` / NFC 碰一碰唤起」及 `ask_user` 追问播报后按需短时开启手机麦克风采集 16 kHz 单声道 PCM，静音断句、超时或急停即刻释放录音通道与音频焦点，共用同一本地离线 Paraformer 语音识别引擎（亦支持在设置中手动指定收音源）。
    3. **权限按需懒授权、界面体检自适应与 BLE 状态通知/HOGP 接线收口（含 `t0129`）**：仅在无麦模式首次触发手机收音（或手动切换为手机麦）时懒申请 `RECORD_AUDIO`；设置页、状态徽章与体检项诚实展示当前装置形态（「板载麦离线唤醒」vs「无外接麦 · 按键/胶囊开麦」），连接无麦单板时不误报唤醒词异常并隐藏/说明板载唤醒词配置；同时将 `PointerExecutor.systemBleHidReadyProvider` 收紧为显式必填（消除 `{ true }` fail-open 默认值）并补齐 BLE `NOTIFY_UUID` 状态分发与 HOGP 重连接线单测。

## 契约区

### 范围

- **ESP32-S3 合一固件麦克风自探测与 `BOOT` 键双态交互**：
    - 固件在 I2S 采样启动与运行窗口内执行轻量信号有效性检测（区分真实环境声学底噪方差/跳变与未接麦时的全 `0` / 全 `0xFFFF` / 恒定直流死值），在 `status` JSON 及状态变更主动通知中新增结构化麦克风状态字段（如 `"mic":"ready" | "absent"`）；当判定 `absent` 时自动挂起无意义的 WakeNet9 持续推理以节省算力与功耗，支持热恢复重检。
    - 板载 `BOOT` 键（GPIO 0，兼顾既有 GPIO 7 外部按键）统一采用消抖状态机：长按 `>= 8s`（非语音采集中）继续执行受控解绑重开 180 秒配对窗；短按在有在途手势或端侧标记任务运行态时立即释放全部 HID 输入并主动推送硬件急停通知，在空闲待命态时：若 `mic == "ready"` 直接启动板载按键收音回传，若 `mic == "absent"` 主动通过控制通知向手机发送「外设按键请求手机开麦收音」事件。
- **Android 端双形态收音协调与零后台常驻开麦**：
    - 新增按需短时手机麦克风采集器（`16kHz`、`16-bit`、单声道 `AudioRecord`，内置端侧能量/静音 VAD 自动断句、最大单句时长保护与 `HardStopController` 即时中断，采集结束 `finally` 立即 `stop()` + `release()` 归还系统麦克风，绝不在后台待命期常驻持有录音句柄）。
    - 收音源路由策略支持「自动跟随外设（默认）/ 强制外设麦克风 / 强制手机麦克风」（随加密快照与口令备份持久化）：带麦外设就绪时走板载唤醒与 BLE `'l'` 续听；无麦外设（或强制手机麦，乃至纯本机点击 `🎙️`）在收到开发板 `BOOT` 短按通知、点击主页/悬浮胶囊 `🎙️`、NFC 唤醒收音 Intent 或 `ask_user` TTS 播报完毕（经尾音保护窗后）自动启动一次短时手机麦收音，采集到的 16kHz PCM 直接送入内置离线 `OfflineAsrEngine` 转写。
    - 收到开发板 `BOOT` 短按上报的硬件急停事件时，立即调用 `AgentStopHub.hardStop()` 取消在途任务/语音播报。
- **懒授权、自适应 UI/体检与 BLE 状态通知 fail-closed 收口（归并 `t0129`）**：
    - `AndroidManifest.xml` 声明 `RECORD_AUDIO`，但在首次启动、开启无障碍待命或使用带麦外设时**绝不弹窗索取录音权限**；仅当实际触发手机麦克风收音且尚未授权时才按需发起系统运行时权限请求（被拒时给出可诊断中文引导且不阻塞打字与外设点按）。
    - 主页顶栏外设徽章、设置页「ESP32 外设」分组与「运行守护」体检项诚实区分「带麦外设（板载唤醒词可用）」与「无麦单板（按键/胶囊短时手机麦）」；无麦状态下体检不误报唤醒词错误，唤醒词设置区自动切换为无外接麦说明态。
    - 移除 `PointerExecutor.systemBleHidReadyProvider` 的 `{ true }` fail-open 默认参数改为显式注入真实系统挂载状态，并补齐 `BleGattTransport` `NOTIFY_UUID` → `StandaloneAgentHost.applyLiveStatusJson` 分发、分裂态徽章颜色、`BleHogpCoordinator` 与 `InputDeviceListener` 接线单测。

### 非范围

- 不在手机后台常驻运行 `AudioRecord` 监听手机端唤醒词（严守零常驻手机录音与零持久顶栏绿点红线）。
- 不伪装蓝牙耳机（HFP/A2DP），不影响微信语音消息、音视频通话与媒体外放路由。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [ ] AC-0001：合一固件准确探测外接 I2S 硅麦接入状态并在 `status` 及主动状态通知中上报 `mic` 状态（有效声学采样流报就绪，全零/恒定浮空信号报无外接麦并挂起板载唤醒词推理）；板载 `BOOT` 键长按 8 秒保持受控解绑，短按在任务/手势运行态立即释放 HID 并推送急停事件，在空闲态按有无外接麦分别启动板载收音或推送手机开麦请求事件。
- [ ] AC-0002：端侧语音链路支持「自动跟随外设 / 强制外设麦 / 强制手机麦」：带麦外设默认走板载唤醒与 BLE 音频流且全程不申请或占用手机 `RECORD_AUDIO`；无麦单板（或强制手机麦）在后台待命期零手机录音占用，在收到板载 `BOOT` 短按通知、点击主页/胶囊 `🎙️`、NFC 收音触发或 `ask_user` 播报结束续听时按需短时开启手机麦克风采集 16kHz PCM 送入内置离线语音识别引擎，并在静音断句、超时或急停时立即释放 `AudioRecord`；收到板载短按急停事件时立即中止当前任务与播报。
- [ ] AC-0003：`RECORD_AUDIO` 仅在实际触发手机麦克风收音且未授权时按需懒申请（权限缺失或被拒时返回清晰引导且不影响打字任务与带麦外设）；主页徽章、设置页与四项体检准确区分展示带麦/无麦外设形态，无麦单板不误报板载唤醒词异常；`PointerExecutor` 移除 `systemBleHidReadyProvider` 默认放行值，BLE 实时状态通知分发与 HOGP 重连接线全部受单测锁定。
- [ ] [deploy] AC-0004：在魅族 20 真机上分别接入「带 INMP441 硅麦的 ESP32-S3」与「不接硅麦的纯 ESP32-S3 裸板」实测：(1) 带麦单板识别为有麦形态，板载唤醒词唤醒、离线转写、追问续听与 BLE 直触并发正常且无手机录音绿点；(2) 无麦裸板识别为无麦形态且体检全绿，短按板载 `BOOT` 键与点击胶囊 `🎙️` 均能按需短时调用手机麦离线识别并发起操控、说完即刻释放录音绿点，任务运行中短按板载 `BOOT` 键立即急停。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

- AC-0001 至 AC-0003：全部可自动测试（通过固件 C++ native probe 模拟 I2S 有效波形/全零浮空信号与 `BOOT` 长短按状态机，以及 Android JVM/Robolectric 单测注入音频源替身覆盖懒授权、短时手机麦 VAD 采集与释放、双形态 UI/体检及 BLE 状态通知/HOGP 接线）。
- AC-0004：依赖物理 ESP32-S3 开发板带麦/拔麦硬件电气状态、真实板载 `BOOT` 按键中断与魅族 20 系统麦克风指示灯行为，离线环境无法完整替代，通过 `./src/firmware/build.sh` 编译烧录（先备份 NVS）并在魅族 20 真机实测两种硬件形态留证验收。

## 上下文区

- 关联 spec：docs/specs/standalone_voice_assistant.md
- 来源：用户提出双外设硬件形态支持需求；归并 `t0095`（INMP441 外设音频并发验收）与 `t0118` 分支旁支草稿 `t0129`（BLE 状态通知与 HOGP 接线补测及 `PointerExecutor` fail-closed 收口；待 `t0119` 合入主干后 `t0129` 按 `combined` 归并淘汰）

### 有意不测

- 不在 JVM 单测中访问宿主机真实物理声卡硬件（通过可注入 PCM 采样源替身精确模拟语音能量包络、静音断句、超时、权限拒绝与并发急停释放）。

### 测试策略

- **固件单测（`tests/unit/test_firmware_audio.py`、`tests/unit/test_firmware_pairing_window.py`、`tests/unit/test_hid_session_firmware.py`）**：覆盖 I2S 有效抖动信号 vs 全零/恒定直流无麦判定、`status` `"mic"` 字段、无麦挂起唤醒推理、`BOOT` 键 8s 解绑 vs 空闲短按开麦事件 vs 运行态短按急停释放。
- **Android 语音与宿主接线单测（`VoiceDialogCoordinatorTest`、`StandaloneRuntimeWiringTest`、`BleHogpReadinessAndReconnectTest`、`ReadinessCheckupTest`）**：覆盖带麦/无麦自动切换与手动覆盖、板载短按开麦/急停通知分发、短时手机麦 VAD 断句与异常/急停必释放句柄、懒权限提示、无麦体检绿灯与唤醒词 UI 自适应，以及 `t0129` 登记的 `NOTIFY_UUID` 状态分发、`PointerExecutor` 必填 `systemBleHidReadyProvider`、`BleHogpCoordinator` 与 `InputDeviceListener` 接线断言。
- **固件离线构建与全量门禁**：执行 `./src/firmware/build.sh` 与 `docs/blueprint/testing.md` 的 `test_cmd`。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

- 无

### 风险与回退

- 风险：未接 INMP441 的裸板 I2S 数据引脚（GPIO 6）若悬空可能拾取微弱电磁毛刺被误判为有麦；或手机麦克风采集若在异常分支未 `release()` 会导致顶栏录音绿点残留。
- 回退：固件端对 I2S `SD` 引脚启用确定性下拉（`INPUT_PULLDOWN`）并结合连续帧幅值/过零特征判定真实硅麦信号，消除悬空毛刺误判；Android 手机麦采集统一封装在单次会话对象中，由 `AtomicBoolean` 幂等 `release()`、最大收音时长看门狗与 `AgentStopHub` 监听器三重兜底释放。

### 依赖与约束

- 依赖 `t0128`（在端侧架构、日志与开放 API 收口后统一升级固件与双形态语音链路，并为紧随其后的 `t0126` 提供最终版内置合一固件镜像）。
- 烧录已有配对板前严格执行 `scripts/firmware_flash.py backup` 与 `verify-backup`。

### Finalization 时更新的 blueprint

- `docs/blueprint/architecture.md`：更新带麦/无麦双外设形态自探测、板载 `BOOT` 短按开麦/急停、端侧按需短时手机麦采集与懒授权架构说明。
- `docs/blueprint/testing.md`：补充双外设形态切换单测与真机验收规程。
- `README.md` 与 `docs/specs/standalone_voice_assistant.md`：更新产品硬件形态（支持带麦单板与纯 ESP32 裸板双形态），并在 `standalone_voice_assistant.md` front matter `tasks` 中登记 `t0127`。
