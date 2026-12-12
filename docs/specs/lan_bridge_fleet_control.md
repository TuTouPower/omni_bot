---
slug: lan_bridge_fleet_control
status: active
tasks: [t0144, t0149, t0145, t0150, t0147, t0148, t0151, t0146, t0158, t0152, t0155, t0154, t0153, t0156, t0157, t0159, t0160, t0161, t0162, t0163, t0165, t0166, t0171, t0172, t0174, t0164, t0167, t0168, t0182, t0183, t0184, t0181, t0187, t0188, t0189]
---
# 局域网多设备受控端与双模外设桥技术规格

## 系统定位与架构边界

本规格定义 `obot` 的「局域网外部 Agent 受控桥」技术架构：外部桌面 Agent（运行于 macOS 或 Windows，具备本机命令行调用与本地图像文件读取能力）作为多模态决策大脑，通过同局域网明文 HTTP API 并发驱动 1～20+ 台 Android 11+ 手机；每台手机运行 standalone App 并以极简面板为受控首屏（bridge 构建变体已于 t0182 删除），通过单块 ESP32-S3 外设以 USB 有线或 BLE 无线方式执行全部物理指针触控动作。

全局不变量保持不变：手机端严禁声明或申请 `canPerformGestures` 无障碍手势权限，外设严禁注册实体键盘 HID 描述符（`keyboard=false`），确保屏幕软键盘常驻正常弹出。

## 核心技术设计

### 1. 无麦通用 4MB 双槽固件与双模传输层

- **通用 4MB 双槽 OTA 分区布局（`t0144`）**：无麦控机固件以 `ENABLE_VOICE=0`、`FlashSize=4M`、`PSRAM=disabled` 编译，移除 `esp-sr` 音频推理与 `srmodels` 分区依赖，配置双应用槽（`app0` / `app1` 各约 `1.85 MiB`）与 `nvs` / `otadata` 分区。单一应用镜像同时兼容 4MB 单口板（如 `ESP32-S3FH4R2`）与 16MB 双口板（如 `ESP32-S3-WROOM-1-N16R8`），完整保留 BLE OTA 双槽校验与启动失败硬件自动回滚机制。既有 16MB 带麦编译模式（`ENABLE_VOICE=1`）继续保留供 `standalone` 变体使用。
- **唯一设备广播名与免口令链路握手（`t0144`）**：BLE 广播设备名由芯片蓝牙 MAC 后 3 字节派生为 `AI Fei-<6 位大写十六进制>`，保持 `AI Fei` 前缀兼容扫描过滤。量产无麦固件关闭 `ENABLE_WIFI_DEBUG`，控制会话在已通过 BLE SMP 链路加密且命中 NVS 主人记录（180 秒配对窗认主，长按 `BOOT` 8 秒或 `unpair` 指令重开）或物理 USB CDC 直连链路上免除手工 `HID_TOKEN` 口令阻塞。
- **多板近场 2.4GHz 射频抗干扰（`t0144`）**：固件将 BLE 发射功率收敛至近场防饱和档位以抑制多板并排时的邻道接收机阻塞，并在上电首次广播及断连重广播前按蓝牙 MAC 派生确定性毫秒级抖动退避，消除集体通电时的广播信道碰撞。
- **USB CDC 有线控制与 BLE 双模自动热切换（`t0149`）**：固件在原生 USB 口同时暴露 `USBHID`（多点绝对触控 Digitizer + 分离滚轮 + Consumer 功能键）与 `USBCDC` 虚拟串口控制通道，共用 `protocol.h` 编号指令、`in_mode usb_abs` 路径保护、512 字节行长上限与 `reset` 急停中断；检测到有线 USB 挂载就绪时自动停止 BLE 广播并优先走 `usb_abs`，拔线时立即释放全部在途输入并恢复 BLE 主人重连/配对广播。Android 端实现 `UsbCdcTransport : HidTransport`，在 `USB_DEVICE_ATTACHED` 授权后免扫码、免蓝牙配对自动接管控制链路，拔线无缝回退 `BleBridgeSession`。

### 2. Gradle 单构建变体（`standalone`）与极简受控端

- **单一构建变体（`t0182`）**：bridge 变体已删除，`src/app` 只保留 `standalone` 一个 Gradle Product Flavor，完整保留离线 `sherpa-onnx` JNI 与 `Paraformer` 模型资产、`RECORD_AUDIO` / `FOREGROUND_SERVICE_MICROPHONE` 权限、单聊 `MainActivity`、多 VLM 配置探测与 `LocalAgentRuntime` 端侧闭环，共享底层无障碍观察索引、四级免实体键盘文本输入路由、三路径指针执行器、BLE OTA、风险护栏、加密存储与开放 HTTP 服务；构建变体端点门禁随之删除，端点族不再因变体回 501。极简运行时模式（`t0177`）下任务/模型/唤醒词/语音路由仍回 501 `UNSUPPORTED_IN_MINIMAL_MODE`。
- **一屏三步极简面板首屏（`t0150`，`t0182` 后归 standalone 极简模式）**：极简模式启动进入单屏受控面板，不展示聊天输入框、端侧模型配置或唤醒词入口，仅呈现：
    1. **设备身份与网络卡片**：大字号展示可编辑 `device_name`、推荐局域网 `http://<IP>:<port>` 地址与屏幕常亮防息屏开关；
    2. **三项运行前置状态与一步修复**：无障碍看屏服务（开启/一键自愈）、后台保活（电池优化白名单与通知权限）、外设链路（显示 `USB 有线直连` 或已绑板尾号；未连时提供 App 内相机扫码解析板 MAC 并直接调用 `createBond()` 原地弹窗配对、按 RSSI 信号强度排序的尾号选板列表，以及内置固件一键蓝牙升级入口）；
    3. **控制开关与底线急停**：「局域网电脑控制」监听总开关、当前 `risk_guard_enabled` 状态指示与全局红色硬急停按钮。

### 3. 局域网零鉴权发现、设备身份与安全底线

- **零鉴权 HTTP 与 mDNS 广播（`t0145`）**：开启「电脑控制」后，HTTP 服务在局域网接口接受无 `Authorization` 头请求，保留单机互斥闸门（`409 BUSY`）、请求体上限、按来源限流与不含敏感正文的 `audit.jsonl` 审计日志；关闭开关立即停止监听并断开活动套接字。监听期间经 `NsdManager` 注册 `_obot._tcp` 服务（实例名跟随 `device_name`，TXT 记录包含 `device_id`、`port`、`edition`、`link` 与绑定板标识），设备改名、外设切换或关闭监听时同步更新或注销。
- **持久化身份与远程改名（`t0145`，分组于 `t0181` 移除）**：`AgentConfig` 持久化随机生成的 `device_id` 与用户可读 `device_name`；`GET /v1/health` 与 `GET /v1/device` 回报上述身份及外设链路摘要，`PATCH /v1/device` 支持外部 Agent 远程改名（带已移除分组字段的请求回 400）。
- **风险拦截双端可控与不可绕过底线（`t0145`）**：`PATCH /v1/settings` 开放布尔字段 `risk_guard_enabled` 读写并记录新旧值审计日志。无论 `risk_guard_enabled` 开闭：无障碍观察快照缺失时所有效应动作一律 fail-closed 拒绝；系统安全锁屏态下严禁注入触控或文本动作；`/v1/tasks/stop` 急停路由采用高优先通道豁免入站限流，随时释放外设输入。

### 4. 全量开放 API 能力面

除既有健康检查、结构树观测（`/v1/observation`）、基础点按滑动输入（`tap` / `long_press` / `swipe` / `type` / `launch` / `back` / `home`）、外设管理（`/v1/peripheral*`）、系统离线 TTS（`/v1/speech`）与运行日志查询（`/v1/runtime-logs*`）外，向外部 Agent 完整开放以下能力：

- **二进制直出截图与基础查询/配置面（`t0147`）**：

    - `GET /v1/screenshot` 按需截帧并返回 `image/jpeg`（支持 `max_short_side` 与 `quality`），可用 `curl -o` 落盘。锁屏以及受风险拦截保护的密码页与系统防截屏窗口返回类型化 JSON。
    - `GET /v1/apps?query=`（可启动应用包名与名称枚举，遵守 `DEV_TEST` 围栏）、`GET /v1/readiness`（同源就绪诊断）、`GET /v1/device`（机型、系统版本、电量与充电态、身份标签）、`GET /v1/audit?limit=`（审计日志读取）；
    - `POST /v1/actions/tap_element` 按当屏 `@编号` 或文本定位可交互控件，编号须携带同次观察签名，多命中返回 `TARGET_AMBIGUOUS`。`POST /v1/actions/wait` 受急停中断，`POST /v1/actions/open_url` 校验深链接收方并回读前台包名。
    - `GET/POST /v1/clipboard` 读写纯文本剪贴板，`GET/PUT/DELETE /v1/memory` 管理加密偏好，`GET/PATCH /v1/settings` 读取与热更新设置。LAN 口令备份迁移普通配置与偏好，本机完整备份从设置页操作。空闲时可清理运行日志。

- **扩展物理手势与系统按键（`t0148`）**：

    - `POST /v1/actions/pinch`：固件在 `usb_abs` 与 `ble_abs` 路径生成双触点中心对称同步缩放报告（`in` / `out`，`short` / `long`），受 `in_mode` 与急停中断释放保护，`ble_rel` 路径显式返回类型化不支持错误；
    - `POST /v1/actions/double_tap`（有界短间隔双次点击）与 `POST /v1/actions/drag`（起点按住稳态保持后匀速拖拽至终点释放，与惯性 `swipe` 分离）；
    - `POST /v1/actions/key` 扩展支持 `recents`（最近任务）、`notifications`（展开通知栏）、`volume_up`、`volume_down` 与 `power`（系统锁屏语义）。

- **多机群控高阶接口（`t0151`）**：

    - `POST /v1/actions/batch`：单次请求顺序执行有界步数（`1..10`）确定性动作序列，步间自动复核急停、风险门禁与可选 `expect_package` 前台断言；任一步失败或受阻立即短路中止并返回已完成步回执与末尾最新 `observation`，显著压缩多机远程操控的 HTTP 往返次数；
    - `POST/GET/DELETE /v1/media`：接收外部上传的图像/视频写入系统 `MediaStore` 公共相册并触发媒体扫描刷新（确保目标应用打开相册首图立即可选），以及列举、按 ID 下载二进制原图/视频与删除已导入媒体；
    - `GET/DELETE /v1/notifications`：经可选 `NotificationListenerService`（未授权时返回明确状态与设置引导标记）在内存有界环形缓冲区缓存近期系统通知（包名、标题、正文摘要、时间戳），支持按包名或起始时间过滤读取验证码与新消息提醒及清空缓存；
    - `GET /v1/screen`、`POST /v1/screen/keep_awake` 与 `POST /v1/screen/wake`：查询屏幕亮灭/锁屏/常亮状态；开关控机期屏幕常亮保活（配合可触控透传或任务前自动退避的超低亮度省电保护态，防止多台闲置手机自动息屏上锁）；在手机息屏且未设置系统安全锁屏凭据时点亮屏幕并可选执行上滑进入桌面，若检测到系统密码/图案安全锁则诚实返回 `LOCKED_SECURITY_REQUIRED`。

- **设备分组移除与板号统一展示（`t0181`）**：

    - `device_group` 全链路移除（配置、界面、OpenAPI、mDNS TXT 与用户侧脚本零残留），`PATCH /v1/device` 只接受 `device_name`，带已移除分组字段回 400，手机身份只保留设备名称（随机 `device_id` 仅设置页小字）；
    - 板子采用芯片出厂唯一板号方案：固件 `status` 上报 `board_id`（`AI Fei-XXXXXX`，与蓝牙广播名一致、不写板载别名），Android 在极简面板、全功能界面、`GET /v1/peripheral`、`GET /v1/device` 与 mDNS `peripheral` 统一解析展示，蓝牙与 USB 直连同源。

- **文件受控目录与通讯录/短信查询（`t0183`）**：

    - `GET /v1/files/list` 与 `GET /v1/files/read`：以 `app/`（App 专属下载目录，免系统权限）与 `public/`（公共下载目录，须所有文件访问授权）双根提供目录列举与文件直读，路径规范化后必须仍在根目录内，越界回 `400 INVALID_PATH`；`POST /v1/files?root=app` 写 App 专属目录，`root=public`（默认）沿既有公共写入，公共写入未授在所有文件访问时回统一缺权结构；
    - `GET /v1/contacts` 通讯录程序化查询（姓名/号码、支持检索与分页）与 `GET /v1/sms` 收件箱短信分页查询（发件人/时间/正文），未授权均回统一缺权结构、不以空列表伪装，审计日志不记录短信正文。

- **相机/定位/拨号与通知读取闭环（`t0184`）**：

    - `POST /v1/camera/capture`：程序化静默拍照落盘 App 专属下载目录并回相对路径，凭路径经文件直读取回字节，未授相机回统一缺权结构；
    - `GET /v1/location`：单次获取当前位置，精确定位优先融合、粗略定位回退网络，未授回缺权、系统定位未开或超时无修复回类型化不可用；
    - `POST /v1/dialer/call`：直接拨号，用户同意后经按需框架拉起授权，未授不触发拨号、号码无效类型化拒绝；
    - `GET /v1/notifications`：通知使用权未开时回统一缺权结构（特殊设置页拉起目标），开启后按既有环形缓存契约读取。

### 5. 双平台零安装外部 Agent Skill（`t0146`）

- **独立可分发用户 Skill 包与仓内契约同源**：提供可直接拷贝至外部桌面 Agent（支持本机 Shell/PowerShell 与看图工具）的零依赖 Skill 目录（开放模型自动触发），同时保持仓内 `.repo_template/skills/obot-api/SKILL.md` 路由契约测试同步。
- **macOS + Windows 原生零依赖混合发现**：同时提供 POSIX Shell（`dns-sd` / 标准工具）与 Windows 原生 PowerShell 发现实现，采用「mDNS `_obot._tcp` 查询 + 同网段 `/24` 并发 HTTP `/v1/health` 极速探活」双通道合并去重并缓存至本地设备表，彻底规避 Windows 裸机无 Python 及路由器组播隔离导致的漏扫。
- **10～20 台多设备高效操控规范**：固定「巡检编组 → 结构树优先观测 → 同构动作采用 `tap_element` / `batch` 跨机并发下发 → 仅空树/自绘/异常机按需 `curl -o` 拉取 `/v1/screenshot` 落盘看图并阅后即删 → `risk_guard_enabled` 改关前强制向用户对话确认并回读核验」的标准闭环。
