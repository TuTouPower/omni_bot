# 测试

本项目是 Android + Python 工具链项目，门禁覆盖 Gradle 构建与 lint、取屏 App JVM 单测、Python 脚本语法、模板契约测试，以及真机能力回归。章节名 `verification_policy` / `verification_notes` / `doctor_cmd` / `test_cmd` / `blackbox_verify` 是机械锚点，不得改名；每个门禁章节只允许一个 bash 代码块。

## verification_policy

project_configured

## verification_notes

固件协议改动还需用 `./src/firmware/build.sh` 构建 ESP32-S3 合一镜像（需 `arduino-cli`），该步在日常 `test_cmd` 外执行。验证范围包括 Android 模块（`:app` 与 `:testapp`）的 Debug 构建、lint 与 JVM 单测、Python 语法和离线单测、HID 固件协议头的 host 端 native 测试（`g++`）以及模板 contract 测试。真机黑盒需要设备解锁和 ADB 授权。设备不可用时执行 `test_cmd`，其中离线设备回归测试用控件树替身检查网页弹窗、媒体播放完成和画廊换页断言。测试 App 的调试广播（`SET_TEXT`、`DUMP_UI`）只在 debug 变体声明并校验进程可调试。`tests/unit/test_testapp_broadcast_access.py` 断言 `main` 与 `release` 源集清单不含任何 receiver、`debug` 源集声明这两个入口；`:testapp:processReleaseMainManifest` 生成合并清单供核对。debug APK 是测试专用产物，同机应用也可向其发广播，不随发布分发。

手机端内置离线语音识别模型需先运行 `python3 scripts/fetch_asr_models.py`（固定 URL + SHA-256，缓存于 `local/sherpa`，产物写入 `src/app/src/standalone/assets/asr/` 与 `src/app/src/standalone/jniLibs/arm64-v8a/`；未拉取模型时 JVM 单测仍可运行，`:app:assembleStandaloneDebug` 会显式报缺包。合一固件默认禁用 Wi-Fi 且不编译实体键盘。首次运行 `./src/firmware/build.sh --download-models` 获取固定版本模型，之后运行 `./src/firmware/build.sh` 验证离线构建及镜像分区。实机 BLE 控制需在本地提供 `HID_TOKEN`。Wi-Fi TCP 调试通道在同一合一镜像上通过显式 `ENABLE_WIFI_DEBUG=1` 启用。刷写已有数据的控制板前须先用 `scripts/firmware_flash.py backup` 与 `verify-backup` 完成全盘备份校验。

手机端另内置当前配套 ESP32-S3 合一固件应用镜像：先运行 `./src/firmware/build.sh`，再运行 `python3 scripts/sync_firmware_asset.py` 生成被 `.gitignore` 忽略的 `src/app/src/standalone/assets/firmware/firmware.bin` 与 `manifest.json`（语义版本、芯片 ID、字节数、SHA-256，按 16M 带麦单槽上限校验）。Gradle `verifyStandaloneBundledFirmware` 在 `packageStandalone*` 阶段执行 `--check`，缺失、篡改或清单不符即阻断 APK；JVM 单测不依赖固件资产，可离线运行。设置页连接读取 `ota_info` 后自动比较外设与内置版本，低于内置版本时置顶提供「一键蓝牙无线升级」，一致或更高时显示已最新并允许重刷；手动选择本地 `.bin` 保留为高级调试入口。

`tests/unit/test_firmware_dual_mode.py`、`tests/unit/test_firmware_ble_touch.py` 与 `tests/unit/test_hid_session_firmware.py` 覆盖三路径模式路由（`usb_abs` / `ble_abs` / `ble_rel`）、`ble_mode` 动态切换、BLE 绝对触控报告构造、GATT 越界拒绝、未订阅触控时相对鼠标就绪、按住断连、手势中急停、跨路径点击拒绝及 BLE 配对安全窗超时/主人锁/受控解绑恢复边界；`tests/unit/test_firmware_pairing_window.py` 用可控时钟验证 `PairingWindow`（180s 边界、32 位 `millis()` 回绕、主人回连豁免）与 `PairingResetButton`（20ms 消抖、8s 阈值、录音/人声互斥与释放误触发防护）；`tests/unit/test_firmware_audio.py`、`tests/unit/test_firmware_wake.py` 和 `tests/unit/test_wake_model_package.py` 覆盖音频压缩、分包、VAD、静音、断链清理、模型选择和分区写入。`t0118` 在 `tests/unit/test_hid_session_firmware.py` 增补 `status` 的 `usb`/`ble` 字段、未订阅 HID 时 `ble=unavailable` 与订阅状态变化即时推送断言。`t0127` 在该套件与 `tests/unit/test_firmware_audio.py` 增补 I2S 有效抖动/全零/恒定 DC 的 `mic` 判定、无麦挂起与热恢复、`status.mic` 推送、BOOT 短按无麦请求手机麦、任务态急停释放与带麦启动板载收音；`test_firmware_pairing_window.py` 增补短按释放边沿与 8 秒长按互斥断言；`:app:testStandaloneDebugUnitTest` 的 `VoiceDialogCoordinatorTest`、`PhoneMicCaptureTest`、`ReadinessCheckupTest`、`BleHogpReadinessAndReconnectTest` 覆盖双形态路由、手机麦 VAD/释放与预卷字节级裁剪、权限懒申请与待命态透明 Activity/通知引导、手机麦单飞与播报态守卫、无麦体检与徽章、状态通知事件分发；`StandaloneStandbyUiTest` 覆盖待命态 `microphone` 前台服务类型切换与启动期零录音权限索取。`t0145` 在 `:app:testStandaloneDebugUnitTest` 增补 `LanDiscoveryTest`（TXT 键值/实例名/注册生命周期/RSSI 之外的外设标识三态、`OpenApiServiceHost.sync` 开关注册/注销接线、注销失败保留引用与迟到注册自撤销）、`BoardPairingTest`（QR 载荷大小写与分隔符变体、`obot://` 参数、非法串拒绝、RSSI 降序与 `AI Fei` 前缀过滤、已绑定直连与 `createBond` 后自动建连）、`AtomicGuardPolicyTest` 与 `AtomicGuardWiringTest`（空快照 fail-closed、锁屏底线与风险开关解耦、`Wait`/`Home` 放行、生产原子入口接线）、`OpenApiServerTest`（零鉴权请求矩阵、`PATCH /v1/device` 改名与校验、`risk_guard_enabled` 读写与审计、限流耗尽下急停仍 200）、`OtaSettingsUiTest`（免口令会话空 Token 直接发起一键升级）与 `LocalAgentStoreTest`（端点级字段读-改-写不回滚并发字段）、`OpenApiRiskConfigTest`/`OpenApiSettingsUiTest`（设备身份往返、老快照惰性补齐、Token 入口移除、本机风险变更审计，电脑控制就绪文案精确到就绪/待处理分支）；`t0149` 在 `tests/unit/test_firmware_sketch.py` 增补 USB CDC 会话生命周期（分包/粘包行重组、512 字节超长拒绝、`in_mode usb_abs` 点击、`in_mode` 路径不匹配拒绝、`reset` 中断在途滑动、拔线 `releaseAll`、鉴权失败与超时拒绝回复带请求号、`wake_list`/`wake_set` 经 CDC 通道回答而非落到指针指令表）与有线期停广播/拔线恢复广播断言，`tests/unit/firmware_wake_probe.cpp` 与 `tests/unit/test_firmware_protocol.py` 覆盖 `wake_commands.h` 的目录应答与 `wake_set` 校验顺序及 `swipe` 100..5000ms 边界（5001 仍拒绝，探针含 5000ms 满时长轨迹），`test_firmware_sketch.py` 另有 `usb_cdc_hello_during_gesture` 断言手势在途补发 `hello` 仍回 `ok hello` 且手势被中断释放；`:app:testStandaloneDebugUnitTest` 的 `UsbCdcTransportTest` 以 `UsbSerialEndpoint` 假端点（`read` 按契约阻塞至超时）覆盖握手、`status`、无蓝牙下的 `USB_ABS` 点击滑动、超长/超时/短写/拔线异常、拒绝回复按请求号分派、会话失活后静默重鉴权重试、设备消失时链路自检断链与 `writeEmergency` 只做串行裸写不等待回复，`UsbCdcDualModeHostTest` 覆盖 `USB_DEVICE_ATTACHED` 广播经接收器自动接管、watcher 启动对账已插入设备、按 `EXTRA_DEVICE` 过滤的拔出热切（无关设备或缺失设备信息不断链）、无绑定引导与有绑定重连两条回退分支、握手失败恢复及有线期拒绝并行 GATT，`UsbPeripheralWatcherTest` 覆盖动态接收器注册、两个插拔 action 的交接与 `stop()` 注销，`HidProtocolTest` 覆盖 `status.transport` 可选严格解析。`t0119` 由 `tests/unit/test_asr_model_fetch.py` 覆盖模型 SHA 校验/缓存命中/缺包退出码，`:app:testStandaloneDebugUnitTest` 覆盖 `OfflineAsrEngine` 的 PCM 转换、懒加载/预热、取消、空闲释放与重载及资产缺失诊断；真机离线语音链路见「语音交互闭环与日常/测试双模式验收」。

唤醒自愈真机验收前置：一次性通过 `adb shell pm grant com.obot.app android.permission.WRITE_SECURE_SETTINGS` 授权（重装机需重授）。该权限只用于刷新 `Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES` 重绑 `ObotAccessibilityService`，不授予手势能力。真机用例见「唤醒自愈真机验收」。

端侧 Agent 的 JVM 单测位于 `src/app/src/test/java/com/obot/app/agent/`、`src/app/src/test/java/com/obot/app/service/` 与 `src/app/src/test/java/com/obot/app/ui/`，覆盖本地加密配置与历史清理、第 0 层意图直达、OpenAI 多模态请求与单/多动作解析、按需短边缩图与内容区亮度采样、混合自绘列表视觉滚动差量与 `scrollable` 容器保留、滑动双次无变化防重与极值首屏早停拦截、有界确定性动作连发与逐步门禁、自适应快等、风险护栏、来电与自身界面防自噬护栏、发送前未上屏/防重发门禁、画面变化上下文回传、硬急停与闭环状态机；全部离线运行。`t0118` 增补 `ble`/`usb` 状态解析、`BleHogpCoordinator` 的 HOGP 优先窗与有界释放/回连、分裂态 `peripheral_link`/顶栏/告警条/设置页一致告警、`runManagedGoal` 门禁与 `BleAbsProbeOutcome.UNSUPPORTED` 缓存防污染测试。`t0129` 补状态通知 CCCD 订阅与回调分发、SMP 退让与中心 nudge 计数、重连尝试前置钩子、链路转换与输入设备监听接线、顶栏与设置页圆点颜色及 BLE 就绪后告警隐藏测试。`t0133` 补探测在途取消、模型编辑回填/保存反馈、generation 防重入与零模型折叠文案测试。`t0130` 补三预设默认填充、Go 会话头稳定与 reasoning_effort 分型、自定义接口无 Go 头、旧模板兼容解码与就绪摘要 provider/model 测试。脱离 Mac 的真机全链路验收需要设备空闲与 `t036` 合入，当前登记在 `docs/tasks/t0098_t038_offline_mac_free_agent_verify/task.md`，不进 `test_cmd`。`run_regression.py` 单元测试通过本地回环 HTTP 模拟端侧开放 API 与步骤日志，离线覆盖 `DEV_TEST` 围栏、任务提交/轮询、超时急停、种子复现、状态验证图裁决与五项指标计算。`t0134` 增补运行日志收尾语义覆盖：正常终态（`finished`/`finished_partial`/`ask_user`/`max_*`）不写 `blocked/terminal` 行而异常终态仍写、重试步按尝试序号命名截图且引用一致、单任务裁剪截图与日志行成对淘汰、内存体积索引总字节精确与配额单次解析、ZIP 流式计数不回读整包、风险/异常持久层与仅日志行裁剪、`VlmClient` 原始响应填充、调低上限 UI 淘汰接线与 1001 越界提示精确断言。

## doctor_cmd

环境前置检查：JDK 17、Android SDK、Python 3.14.7、pytest 与 C++20 编译器（`g++`/`c++`）可用。

```bash
test -n "$JAVA_HOME" && test -x "$JAVA_HOME/bin/javac"
test -n "$ANDROID_HOME" && test -d "$ANDROID_HOME/platforms"
python3 -c 'import sys; sys.exit(0 if sys.version_info >= (3, 14, 7) else "需要 Python 3.14.7+")'
pytest .repo_template/tests --collect-only -q -m contract
command -v md_kx
command -v g++
command -v c++
```

## test_cmd

日常门禁：Python 语法、Python 单测、Android 单测与构建/lint、release 清单合并、模板契约测试。

JVM 单测失败令 Gradle 返回非零并中断后续命令，门禁失败；构建、lint 与其余门禁仍保留在同一入口。

```bash
python3 -m py_compile scripts/*.py tests/e2e/*.py &&
pytest tests/unit -q &&
JAVA_HOME="/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home" ANDROID_HOME="/opt/homebrew/share/android-commandlinetools" ./src/gradlew -p src :app:assembleStandaloneDebug :app:packageStandaloneRelease :app:testStandaloneDebugUnitTest :testapp:testDebugUnitTest :testapp:processReleaseMainManifest lintStandaloneDebug --console=plain &&
pytest .repo_template/tests -q -m contract
```

`t0153` 双模真机结论：板接 Mac USB 时手机侧两条通道均不可达（USB CDC 的 HID 落点在 Mac 主机、BLE 广播被有线抑制），`/v1/peripheral` 如实回 `transport=none`；真板 CDC 会话下 tap/swipe 执行回 `ok` 且 status 为 `usb_abs/usb_cdc`。通道切换整链（拔线→广播恢复→手机自动重连）须在板脱离 USB 独立供电且手机在场时补验，承接 t0164。`t0155` 绑板真机结论：板 USB 挂载期间固件抑制 BLE 广播（配对窗内 Mac 扫描零 `AI Fei-*`，与 t0152 三轮结论一致），bridge 首屏选板/绑板真机闭环须在板脱离 USB 或总线真正挂起且手机解锁时补验（承接 t0164）；USB CDC 通道可先行验证会话与手势执行。`t0182` 结论：bridge 变体已删除，仅保留 standalone 单变体；`assembleStandaloneDebug` 与 `packageStandaloneRelease` 由 `scripts/verify_apk_flavors.py` 在打包后复核 APK zip 条目、合并 Manifest 权限与体积（保留离线 ASR tokens 与 JNI、内置 16M 带麦固件、保留 `RECORD_AUDIO`/`FOREGROUND_SERVICE_MICROPHONE` 权限且无障碍服务叠加 `microphone` 类型，并要求 `BLUETOOTH`/`BLUETOOTH_ADMIN` 带 `maxSdkVersion=30` 且声明 `BLUETOOTH_SCAN`/`BLUETOOTH_CONNECT`）。`tests/unit/test_verify_apk_flavors.py` 离线覆盖该脚本判定分支（含 API 30 legacy 蓝牙权限缺失/未限版本会失败）与真实 zip/合并 Manifest 选路；`BridgeHomeUiTest`（主测试源集）覆盖极简面板首屏（身份回填、三项就绪双向精确取值、风险双分支、USB/BLE 已连分支与固件升级入口互斥）与改名/开关落盘，`BoardScannerTest` 锁定异步 `onScanFailed`、扫描窗口结束复查（蓝牙开关/扫描权限/定位服务）、启动侧 `START_FAILED`/`PERMISSION_DENIED` 归因与无硬件/无定位服务的真实失败原因，`BlePermissionsTest` 锁定 BLE 扫描/连接按 API 分组的运行时权限与 API 分级文案，`ApiStandaloneRoutingTest` 锁定唯一变体下端点族可用且不存在已删除的变体 501 错误码。Release 签名只从环境变量或 `local.properties` 注入，缺失时输出明确诊断并产出未签名 APK。`t0157` 真机补验结论：停服/重开全链已证（`PATCH api_enabled=false` 完整 200 后 LAN 不可达，ADB UI 重开同端口恢复）；锁屏截图回类型化 `403 SCREENSHOT_LOCKED` 零图像字节、静默语音 `timed_out` 与收音释放、standalone `install -r` 保留数据与备份往返保留地址/凭据/风险开关均已证（证据归档 t0157 `evidence/`）；解锁后截图 200、TTS 转录、双定位物理点击与旧签名重放、安全页截图段因安全锁与板在 Mac USB（手机侧 `transport=none`）未达，承接 t0169（外设链路前置 t0164）；`t0164` 结论：板脱离 USB 独立供电后手机扫到唯一 `AI Fei-5B1249`、SMP 绑定主人链路鉴权连通（`ble_abs`、0.5.0 valid），脱离 USB 广播可见性与主人链路补验闭环；`t0169` 结论：解锁截图 200、双定位物理点击与旧签名 409 均实证，自有 FLAG_SECURE 页截图在捕获分类修复后回类型化 403（此前魅族黑帧成功被误报 200 黑图），手动收音转录为空未达标登记遗留（t0175）；`t0176` 结论：standalone 包体 132MB→50.5MB（ASR 模型运行时经本仓 Release 固定 URL+SHA 下载到私有目录，JNI 仍内置），真机设置页下载至就绪并通过 SHA/重启复核，转录为空仍归 t0175；`t0168` 结论：Windows 原生 PS5.1 与 7.7.1 双版本对 `find_devices.ps1` 的 simulate/显式子网 mock/默认网段真实发现三段全绿（5.1 靠一行 `System.Net.Http` 加载守卫修复全空缺陷），桥接同网段默认模式双机列齐；`t0177` 结论：standalone 新增极简模式运行时开关（新鲜默认极简、存量升级默认全功能），极简开时主页进极简面板且任务/语音路由回 501 `UNSUPPORTED_IN_MINIMAL_MODE`，真机开关闭环实证。`t0179` 结论：双模式必选前置补齐——极简面板按蓝牙开关/权限/定位服务分级呈现前置状态与直达入口，全功能体检新增蓝牙开关、扫描权限、定位服务与忽略电池优化条目，通知未授权不再硬阻断待命进入而保留状态警告；`BridgeHomeUiTest`、`ReadinessCheckupTest` 与待命服务单测覆盖三组位点。`t0180` 结论：统一按需授权框架（权限状态视图、403 统一缺权结构、按需拉起接口）与媒体组清单声明落地，相册图/视/音列表与下载按授予态返回真实范围或缺权结构，极简模式下录音/转录解封而任务/模型/唤醒词仍回 501。`t0183` 结论：文件受控根目录（App 专属免权/公共目录须所有文件访问）、通讯录与短信程序化查询落地并接入统一缺权结构，公共目录写入须所有文件访问已授予，审计不记录短信正文。`t0184` 结论：相机拍照（落盘凭路径取回）、单次定位与直接拨号接入统一按需框架，通知读取未开使用权改回统一缺权结构；清单补 CALL_PHONE 且定位权限解开版本上限。`t0181` 结论：设备分组全链路移除（配置/界面/OpenAPI/mDNS/用户脚本零残留），手机随机 ID 只在设置页小字展示；固件 status 上报板号 `board_id`，Android 经解析与快照统一在面板、设置页与设备/外设端点展示，蓝牙与 USB 同源。`t0186` 结论：单 worker 整套单测堆上限由默认 512 MiB 调至 2048 MiB 后连续两次完整跑通（925 项零失败），此前累积堆溢出/执行器卡死不再复现；分片口径仍可用但不再是整套跑的必要条件。`t0187` 结论：全界面视觉重设计（深色顶栏、品牌绿强调、≥18dp 卡片圆角、深色状态栏图标）与权限中心前端落地——设置页「权限与能力」分区与极简面板权限卡共用 `PermissionCenterUi` 构建器，按注册表逐项展示授予状态并同源拉起授权（运行时弹窗/特殊设置分流），所有文件访问与通知使用权走平台专用判定；`PermissionCenterUiTest` 覆盖行构建、特殊判定与拉起 intent。`t0188` 结论：授予判定收敛单一探针 `AndroidPermissionGrantProbe`（api 层），API 运行时与权限中心 UI 共同委托——通知使用权统一以监听服务连接态为准（已启用未绑定判未授予，与通知列表门禁一致），所有文件访问统一走宿主 checker 动态调用；`PermissionGrantProbeTest` 与双端一致性用例锁定同源。`t0189` 结论：权限中心展示层合并为 8 行——媒体四条目合成为「相册」一行（一次申请图/视/音，SDK≥34 含部分照片配对；状态完整/部分/未授予）、定位两条目合成为「定位」一行（精确/粗略/未授予，一次请求精细权限弹窗可改选粗略），其余六项各一行；每行展示标准权限常量名，汇总按可见行计；注册表条目与 API 缺权标识不变。`t0171` 真机结论：解锁+Flyme 按应用 USB 安装授权（`usb_install_item_<pkg>` 为 0 时 `adb install` 报 `INSTALL_FAILED_USER_RESTRICTED` 且无弹窗，须用户授权）后新包安装成功，`_obot._tcp` 发现与探活均达；旧包备份导入新包被拒——备份 format 串 `aiou-agent-backup-v1` 与新包要求 `obot-agent-backup-v1` 不兼容（t0163 改名遗留；用户裁定零兼容不做旧格式兼容修复，旧备份不支持），AC 三字段（电脑控制/8765/风险拦截）按回退等价重建一致、设备身份按包独立；板 USB 全盘备份校验后 preserve-nvs 刷 unified，CDC `ota_info` 版本与内置固件一致、app0 读回哈希等于内置镜像（其 `running_sha256` 为 NVS OTA 账本旧值，USB 直刷不更新，不作判据）；`t0172` 结论：欧宝 adaptive 背景由 t0165 打包自选蓝（`#0F60E8`）改为白色（`#FFFFFF`，源 SVG 透明外围+白色圆底，用户裁定零兼容并入该条），重打包覆盖安装后桌面核验白底呈现、两图标主体完整无裁切，欧宝测试黑底不变；`t0174` 后续按用户裁定欧宝测试字形缩至 60dp 留边距并反转为白底黑字，桌面核验一致。

## blackbox_verify

权限中心真机走查（`t0187`）：极简面板权限卡与全功能设置页「权限与能力」分区逐项状态须与系统设置一致，运行时条目「去授权」拉起系统弹窗、特殊条目跳系统设置页，拒绝/返回后状态刷新；双机截图留证。

确定性设备回归需要解锁的魅族 20 和 ADB 连接。网页用例验证 JS 弹窗内容与关闭。媒体用例等待播放器完成回调，并验证画廊从第 1 页滑到第 2 页。高级列表用例验证搜索、多选、长按和滑动删除。相机与普通列表只检查首页入口可见，拍照、图片回显和普通列表滚动未列入确定性回归。

`test_testapp.py --only <名称片段>` 按用例名称筛选。无匹配时在连接 ADB 前报告错误并以退出码 2 结束。有匹配时汇总选中、执行、通过和失败数量。用例启动失败也计入已执行及失败，有失败时退出码为 1，全部通过时为 0。

`run_regression.py` 的退出码：全部场景通过为 0；任一场景未完成、状态验证图判败、安全拦截或 API/设备故障为 1；全部失败场景均为 `ask_user` 时为 3。`--seed` 只接受整数或 `random`，非法值在连接设备前按参数错误退出。

```bash
adb get-state
python3 tests/e2e/test_testapp.py
```

多步模型回归使用 `python3 tests/e2e/run_regression.py --mode all`，经 `adb forward tcp:8765 tcp:8765` 或 `--api-url` 访问端侧开放 API（Token 由 `--api-token` 或 `OBOT_API_TOKEN` 提供）。脚本先读取并强制写入 `DEV_TEST` 开发测试围栏，再提交 `POST /v1/tasks` 驱动手机真实 `LocalAgentRuntime`，轮询任务状态并调用 `/v1/tasks/stop` 兜底急停，结束时恢复原运行模式与执行上限。可选 `--seed <int|random>` 按种子动态生成人名、备注、列表项与筛选词，`--graph-file <path>` 加载自定义 YAML/JSON 状态验证图。模型显式结束后，汇总由声明式状态验证图（MobiFlow 式 DAG，支持节点前置 `deps` AND 依赖与后继 `next` OR 分支）基于测试靶场活动窗口包名、控件 ID 或可见文本独立裁决成败，并基于端侧 `steps.jsonl` 与任务结果计算五项核心操控质量指标（一次点准率、文字一次上屏率、平均完成步数、单步平均耗时、无变化卡死自救率），在 JSON 汇总与控制台摘要中统一输出种子、实例化参数与缺失节点诊断。省略 `--seed` 时保持默认固定基线（多页场景依次核验首页、列表页、返回首页、含精确中文值「你好，测试」的表单页及最终首页）。验收使用的控件证据仅在本地比对；真机模式严格锁定在 `com.obot.testapp` 与许可系统界面围栏内。

手机锁屏或离线时，`pytest tests/unit/test_harness_api.py tests/unit/test_e2e_regression.py tests/unit/test_flow_benchmark.py -q` 可离线验收开放 API 客户端、`DEV_TEST` 围栏写入与恢复、任务轮询/超时急停、运行日志解析、参数化种子复现性、AND/OR 状态验证图分支与五项操控指标计算。

## 合一固件真机验收

0. **烧录前置保护（必检）**：若验收板已有配对或唤醒词 NVS 数据，必须先执行 `python3 scripts/firmware_flash.py backup --port <serial> --output local/esp32_backup.bin` 与 `verify-backup`，核对 16 MiB 大小、SHA-256 及 `0x8000` 分区表无误后方可继续；若原分区表 `nvs` 符合 `0x9000/0x5000`，使用 `flash --mode preserve-nvs --backup ...` 保留 NVS；否则确认已验证备份（或确认为空白板并显式声明 `--blank-board`）后再执行 `flash --mode fresh`。异常或需要回退时，执行 `python3 scripts/firmware_flash.py rollback --port <serial> --backup local/esp32_backup.bin`（含 `verify-flash` 核验）。
1. 按前置保护条件烧录单一合一镜像与多套唤醒词模型（当前 13 套），接好 INMP441 与实体按键。关闭手机 Wi-Fi，板子改用独立电源，手机配对并订阅音频通知。
2. 查询 `wake_list`，确认已烧录的模型清单可用。喊默认词录音，切换另一词后重试，重新上电后再查生效词。测试非法词保持原设置。
3. 分别用声学唤醒与按键录音，核对开始帧、连续音频帧、静音结束帧及 WAV 回放清晰度。测试 `m` 屏蔽、`u` 解除和 15 秒看门狗恢复，确认手机外放和通话正常。
4. 在同一 BLE 连接连续录音并移动指针、按键。验证控制会话有效、录音序号连续；录音及按住期间断开蓝牙，确认录音中止且重连后无卡键。通过日志记录切换耗时、内部堆和 PSRAM 剩余空间。
5. 纯鼠标模式与屏幕软键盘共存验收：在魅族 20 清除旧蓝牙配对缓存后重新配对合一纯指针固件，保持蓝牙「输入设备」开关开启，确认 `status.keyboard=false`、`status.path_guard=true`、`type`/`key` 立即返回 `err keyboard disabled`、指针移动/点击/长按/拖动/滚轮及 `back`/`homescreen` 正常，且系统搜索框聚焦时搜狗完整软键盘正常弹出、无「Shift + 空格」外接实体键盘提示条。
6. 蓝牙无线绝对触控探测与落点验收（`t040`）：断开手机 USB 数据线，仅通过蓝牙连接已烧录合一固件的 ESP32-S3，核验 `dumpsys input` 同时枚举外接直驱 `TOUCH_SCREEN`（`INPUT_PROP_DIRECT`，`ABS_MT_SLOT 0..1`）与 `Cursor Input Mapper` 且 `mGlobalConfiguration` 保持 `-keyb/v/h`；通过调试广播触发 `AndroidBleAbsProbe` 与 `PointerExecutor`，确认首轮探测返回 `supported` 并落盘偏好；依次在 `TestInputProbeActivity`（验证三次直点、长按与纯水平滑动均为 `SOURCE_TOUCHSCREEN/TOOL_TYPE_FINGER` 且落点误差 `<= 1 px`、无鼠标箭头）、`TestCanvasActivity`（斜向画线与清空按钮直点）、`TestFormActivity`（直点打开表单与提交）与 `TestWebActivity`（直点网页按钮与滑动）完成验收；随后下发 `ble_mode rel` 验证 `status.mode=ble_rel`、绝对指令被拒且相对 `move` 正常，再切回 `ble_mode abs` 并通过调试广播在 5 秒长按期间触发 `reset`，核验立即抬起且手势回报中断。若在不兼容 ROM 上探测返回不支持，则验证自动切 `ble_mode rel` 并经相对鼠标路径完成同一组点击滑动。

## BLE HOGP 双通道就绪与重连真机验收

1. 断开 USB，保持手机与 `AI Fei Bluetooth HID` 已配对并开启系统「输入设备」；连续 3 轮关闭/打开手机蓝牙或外设电源，每轮等待系统建立 HOGP。`adb shell dumpsys bluetooth_manager` 应稳定出现 `HOGP connection state=2`，`adb shell dumpsys input` 应枚举 `AI Fei Bluetooth HID` 鼠标/Consumer/直驱触控节点，App 顶栏显示绿色「蓝牙直触」，固件 `status.ble == "ok"`。
2. 在 `com.obot.testapp` 下达一次多步任务（打开测试 App、点击高级列表、滑动列表），核验任务不再出现 `err hid unavailable`，动作由外设 HID 完成。
3. 在系统蓝牙设备详情中关闭「输入设备」制造「控制已连但 HID 未就绪」分裂态：App 应在约 `1.8s` 退避窗内保持非绿色告警并拦截需要外设的任务，`runManagedGoal` 返回明确恢复提示；重新开启「输入设备」后自动或一键恢复绿色，保留 `ble_abs` 直触能力，不把 `BleAbsProbeOutcome.UNSUPPORTED` 写入缓存。
4. 观察 `adb logcat` 无持续 `Unable to start encryption as already in progress` 导致的 `HOGP state=0/1` 死锁；已鉴权链路上的 `status` 应在 HID 订阅变化时即时推送。

## 唤醒自愈与独立待命按需取屏真机验收

设备占用时本用例不跑，登记 pending，待设备空闲后补验；离线侧以 `:app:testStandaloneDebugUnitTest` 覆盖 Intent 路由、自愈判定、免电脑独立待命状态机、空闲零截图门控、按需取帧冷却退避与通知停止/急停状态机。

1. `adb shell pm grant com.obot.app android.permission.WRITE_SECURE_SETTINGS`，确认无障碍服务已开启并在「端侧 Agent 设置」填好本地多模态模型配置与外设口令；无需任何电脑侧接收端或配对文件。
2. 将 App 从最近任务划掉或执行 `adb shell am force-stop com.obot.app`，贴近 `NTAG215` 标签拉起；`adb shell dumpsys accessibility` 应显示 `ObotAccessibilityService` 已绑定，App 自动进入 `StandbyMode.STANDALONE` 并退回后台，通知栏显示「暂停/停止待命」与「急停释放」。
3. 静置独立待命 60 秒，确认 `onDemandCaptures` 保持为 `0`（零周期性截图）；随后发起多步含中文输入的任务，核验外设真实完成应用拉起、点击、免键盘中文上屏与滑动，任务结束或急停后 `onDemandCaptures` 不再增长。
4. 在长按或执行中点按通知栏/设置页「急停释放」，核验在途请求取消且外设 1 秒内收到 `reset` 并中止手势；点按「暂停/停止待命」确认会话释放、前台通知消失。
5. 重复清理后插拔 ESP32 USB 设备（VID `12346`）拉起，核验同样的自愈绑定与后台待命；若 Flyme「强行停止」态屏蔽 USB 广播，按 NFC 主通道回退并记录。

## BLE 桥接与中文输入真机验收

设备占用时本用例不跑，登记 pending（p036），待设备空闲后补验；离线侧以 `:app:testStandaloneDebugUnitTest` 覆盖协议编码、鉴权与队列上限、断连复位、双模分发、相对步进/校准上限和免实体键盘四级文字输入路由（零 `type`/`Ctrl+V`）。

1. 魅族 20 插线连接 N16R8，`status.mode` 应为 `usb_abs`；在测试 App 表单、画板、WebView 上逐项验证点击、长按、拖动落点。
2. 拔线后手机配对 `AI Fei Bluetooth HID`，`status.mode` 默认 `ble_abs`（支持直驱触控）并可切 `ble_rel`；重复相同用例，核对直驱与归零分段移动落点及步数上限中止行为。
3. 在魅族 20 纯鼠标模式下（搜狗屏幕键盘保持可用且无外接物理键盘提示条），分别在测试 App 原生表单框、WebView 输入框与系统搜索框实测中英文输入与提交（`t044`、`d004`）：原生框优先无障碍直填且不污染剪贴板；直填不可用或走第 2 级时，经 `TransientClipboardActivity` 写剪贴板并交还焦点，软键盘稳定后重读输入框最新坐标并驱动外设长按，经 `AccessibilityService.windows` 定位非活跃浮窗「粘贴」入口并由鼠标点击上屏；提交优先点页面按钮或可见软键盘右下角动作键，未出现菜单或入口时绝不盲点。
4. 模拟 BLE 断开与超时，确认队列被清空、重连后先发 `reset` 释放，急停时 `reset` 优先于待发指令。
5. 观察无障碍截图是否含系统鼠标指针并记录默认速度下的指针加速曲线；记录第三方输入框搜狗软键盘弹出与瞬态页焦点恢复表现，回填 p036。

## 带麦与无麦双外设形态验收

1. 构建与烧录：先执行 `./src/firmware/build.sh --download-models` 或复用缓存运行 `./src/firmware/build.sh`，确认 `src/firmware/hid_bridge/build/unified` 生成应用镜像与 ESP-SR 模型镜像；已有数据板先 `python3 scripts/firmware_flash.py backup --port <serial> --output local/esp32_backup.bin` 与 `verify-backup`，再按分区表选择 `flash --mode preserve-nvs --backup local/esp32_backup.bin`。
2. 带麦形态：接好 INMP441 与 `BOOT` 键，App 连接后 `status.mic` 应为 `ready`，顶部徽章显示「板载麦」，体检「离线语音识别与收音」不报唤醒词异常；喊唤醒词或长按实体键完成一轮离线转写，设置页可切换唤醒词，全程手机系统无录音绿点、未申请 `RECORD_AUDIO`。
3. 无麦形态：拔掉 INMP441 供电后重新上电，`status.mic` 应在约 100 ms 内转为 `absent` 且 WakeNet 推理挂起；顶部徽章显示「无麦」，设置页离线唤醒词区显示「无外接麦 · 手机麦」，体检保持全绿（未授权时提示首次触发将申请权限）。短按 `BOOT` 键或点击主页/胶囊 `🎙️`，确认首次触发才弹出录音权限，允许后短时开麦并离线转写、说完立即释放录音绿点；任务执行中短按 `BOOT` 立即急停并释放 HID。
4. 回归：两种形态分别复跑蓝牙直触点击/滑动、追问续听与 BLE 断连重连，确认无麦形态不启用板载唤醒、带麦形态不抢占手机麦克风。

## 语音交互闭环与日常/测试双模式验收

1. 离线单测（`:app:testStandaloneDebugUnitTest` 与 `pytest tests/unit/test_ble_gatt_uuid_contract.py tests/unit/test_firmware_wake.py`）覆盖 `AgentScopeMode`（`DAILY` 开放常规包 + 高风险拦截、`DEV_TEST` 拦第三方包）、`FilteredVoiceFeedback` 步骤默认静音/开启播报与关键反馈常播、`SpeechCoordinator` 220ms 尾音保护及中途取消、`VoiceDialogCoordinator` `ask_user` 播报→尾音保护→`'u'`→`'l'` 续听→合并上下文续跑/超时静默退出/语音取消口令急停，以及固件 `VoiceSession::triggerFollowUp`（6000ms 等待窗）与蓝牙语音服务 UUID 契约；`OfflineAsrEngine` 覆盖 16-bit PCM 归一化、`FLAG_START` 预热、空闲 60 秒释放与再次唤醒重载。
2. 真机联调（魅族 20 + 烧录最新合一固件的 ESP32-S3）：确认设置页默认「日常使用模式」且「执行步骤语音提示」关闭；经 BLE 同连接验证控制服务与语音服务（`e6e2f001`）发现、离线中文 TTS（`com.google.android.tts`）播报问题后等待 220ms 尾音消散并依次写出 `'m'`→`'u'`→`'l'`；接好 INMP441 麦克风后在断电脑独立供电下实测唤醒词发起任务、提问免唤醒直接续答、日常/测试双模式切应用实测及媒体/通话通道并发（与 `p034`/`p035`/`p037` 统一销账）。

## 场景失败与退出语义

多场景回归以单个场景为失败边界：开放 API 错误、设备不可用、系统 I/O `OSError`、ADB `subprocess.TimeoutExpired` 与运行时错误都记入该场景的结构化结果，`status=error` 并写可诊断原因；先前场景结果保留，后续独立场景继续执行。

运行被安全门禁或卡死检测终止时，`status` 保留 `blocked_risk` / `blocked_goal` / `blocked_stale` / `stopped_stuck`，并保留 `steps_executed`、`stuck_recoveries` 与 `blocked_reason`。

`run_regression.py` 遇到 API 不可达、Token 缺失、设备未解锁或任务超时时输出中文原因并记录该场景 `status=error`，不打印 traceback；先前场景结果保留，后续独立场景继续执行。多场景汇总中任一场景失败时退出码为 1。

## Schema / codegen 验证

无 schema、migration 或 codegen。

## 门禁类别清单

|类别|本项目覆盖|
|---|---|
|单元测试|`pytest tests/unit -q` 覆盖坐标换算、鉴权、动作解析与测试 App 清单变体；`./src/gradlew -p src :app:testStandaloneDebugUnitTest :testapp:testDebugUnitTest` 覆盖取屏 App 的按需截图编码、端侧 Agent 状态机、开放 API、硬急停等 JVM 用例（含 Robolectric 场景）与测试 App 行为；`pytest .repo_template/tests -q -m contract` 覆盖模板契约|
|静态检查|`./src/gradlew -p src lintDebug` 与 `python3 -m py_compile`|
|构建|`./src/gradlew -p src :app:assembleStandaloneDebug :app:packageStandaloneRelease`|
|合一固件构建|首次 `./src/firmware/build.sh --download-models`，之后 `./src/firmware/build.sh` 离线打包。需要 `arduino-cli` 和 `esp32:esp32@4.0.0`|
|双模逻辑单测|`pytest tests/unit/test_firmware_dual_mode.py tests/unit/test_firmware_pairing_window.py` 与 `tests/unit/test_hid_session_firmware.py` 用 native probe 验证路径选择、绝对指令门控、GATT 会话鉴权/长度/参数校验、断链/超时/接管释放及 180 秒配对安全窗与 8 秒按键重置状态机|
|语音与唤醒单测|`pytest tests/unit/test_firmware_audio.py tests/unit/test_firmware_wake.py tests/unit/test_wake_model_package.py -q`（含 `t0127` 麦克风存在性探测）|
|双形态收音单测|`pytest tests/unit/test_firmware_audio.py tests/unit/test_firmware_pairing_window.py tests/unit/test_hid_session_firmware.py -q` 与 `./src/gradlew -p src :app:testStandaloneDebugUnitTest --tests "*.VoiceDialogCoordinatorTest" --tests "*.PhoneMicCaptureTest" --tests "*.ReadinessCheckupTest"`|
|固件离线构建|`./src/firmware/build.sh`（首次 `--download-models`；构建产物 `src/firmware/hid_bridge/build/unified`）|
|BLE OTA 升级单测|`pytest tests/unit/test_firmware_ota.py tests/unit/test_firmware_asset_sync.py tests/unit/test_ble_gatt_uuid_contract.py -q` 与 `./src/gradlew -p src :app:testStandaloneDebugUnitTest --tests "*.BleOtaTest" --tests "*.BundledFirmwareTest" --tests "*.OtaSettingsUiTest"`|
|真机回归|`python3 tests/e2e/test_testapp.py`（确定性回归，覆盖范围见 `blackbox_verify`）与 `python3 tests/e2e/run_regression.py --mode all`（经端侧开放 API 的多步模型回归，需解锁设备与已开启 API）|

## BLE OTA 无线升级与回滚验收

- 离线单测由 `tests/unit/test_firmware_ota.py` 覆盖镜像头、字节长度/分块越界、乱序偏移、SHA-256 核验、中断取消、命令互斥与双分区/NVS 保护，由 `tests/unit/test_firmware_asset_sync.py` 覆盖内置固件版本/芯片/SHA-256 清单生成与篡改检测，由 `BleOtaTest` / `BundledFirmwareTest` / `OtaSettingsUiTest` 覆盖手机端语义版本比对、`OtaImageValidator` 校验、内置资产双重核验、窗口确认重传、取消与回滚 UI 反馈、升级与本地任务互斥。
- 真机无线升级验收流程（魅族 20 + ESP32-S3 N16R8，仅依赖电源或充电口且无需电脑）：
    1. 先经串口使用 `scripts/firmware_flash.py backup` + `verify-backup` 保留 16 MiB 完整备份并确保板载已有支持 OTA 的较低版本合一固件；APK 需已执行 `./src/firmware/build.sh` 与 `python3 scripts/sync_firmware_asset.py`。
    2. 打开取屏 App「端侧 Agent 设置」并连接已配对的 `AI Fei Bluetooth HID`，核验显示当前固件版本号、活动槽位（`app0`）与 `valid` 状态；设置页应自动提示「发现配套新版固件：外设 v旧版本 → 内置 v新版本」并置顶「一键蓝牙无线升级」。
    3. 点按「一键蓝牙无线升级」：全程不打开系统文件选择器，核验实时百分比进度（约 39.8 KiB/s、1.2 MB 约 30 s 内完成），升级中点按「中止升级」可在数秒内发送 `ota_abort` 安全取消；完整跑完后外设切换 `app1` 重启、手机自动回连并在新镜像自检通过后展示新版本号与 `app1 | valid`，原有蓝牙配对及 13 套 WakeNet9 唤醒词完好保留。
    4. 回到设置页确认提示切换为「当前外设固件已是最新」，高级入口仍可选本地 `.bin`；选中损坏/不合法 `.bin`，确认本地校验拦截（头部非法、芯片 ID 不符、体积超限或完整度错误被固件 `ota_end` 拒收）且不切换启动槽位。
    5. 演练回滚：向非活跃槽位下发自检失败的测试镜像，外设重启后自检触发 `esp_ota_mark_app_invalid_rollback_and_reboot()` 自动切回上一健康分区，手机回连后界面显式提示已自动回滚及失败槽位名称。

## 开放 API 与可关闭风险拦截验收

离线侧由 `OpenApiServerTest`/`OpenApiSkillContractTest` 在本机回环真实 `ServerSocket` 上覆盖：开关关闭不监听、开启绑定与关闭释放端口、局域网零鉴权请求矩阵（无头与任意 `Authorization` 均放行且不返回 `401`）、`PATCH /v1/device` 改名编组与非法输入 `400`、`risk_guard_enabled` 读写与审计、限流耗尽后急停仍 `200`、全任务级/原子级/App 自身与运行日志截图路由、任务或原子占用时 `409`、只读与急停豁免、请求体上限、限流与审计日志不含 Token/请求体、有界连接池过载 `503` 与 accept 异常不再假报监听、运行日志详情只读元数据不加载截图字节，并核对 Skill 文档路径与契约片段。`t0135` 增补：`secure_frame` 真实捕获提供方双组合、密码框掩码三态回执、来电横幅提示词按风险开关分态、403/409 类型化错误码与文案无关性、日志清空端点删除后 404、HTTP 层 429 与审计行、Token 轮换请求级失效、路由表派生的 Skill 契约与逐路由 405 探针、accept 空闲心跳复位失败计数与原子在途急停、端点推荐地址过滤非 Wi-Fi 接口、风险开关保存失败提示回滚；真机证据链脱敏归档于 `t0135` task 目录 `evidence/`。`t0147` 增补：`ApiFullSurfaceTest` 覆盖二进制截图查询边界/默认值/403/503 且错误零图像字节、apps 的 `DEV_TEST` 围栏、readiness/audit/device 结构与参数、tap_element 的解析/多候选 400/陈旧 409、wait 有界与 409、open_url 围栏、剪贴板往返与审计无正文、记忆键值上界与条目上限、设置新字段校验与端口/停服延迟到响应之后、备份导出/导入与错误口令零损坏、语音 standalone/bridge 分流、运行日志 DELETE 空闲/忙碌；`ElementTargetResolverTest` 覆盖状态词缀剥离、唯一前缀、否定前缀排除、多候选歧义与内容签名陈旧判定；`ScreenshotQualityTest` 覆盖 JPEG quality 与短边缩放；生产 `StandaloneOpenApiRuntime` 的设备快照与加密备份往返另有用例。真机证据归档于 `t0147` task 目录 `evidence/`。`RiskGuardToggleTest`/`OpenApiRiskConfigTest`/`OpenApiSettingsUiTest`/`AtomicGuardPolicyTest`/`AtomicGuardWiringTest` 覆盖风险拦截双态、锁屏底线与开关解耦、空快照 fail-closed、开发测试模式包名围栏、密码框定位/输入/提交放行、提示词切换、配置与口令备份往返、设备身份往返与老快照惰性补齐、设置页「电脑控制」开关/设备改名/扫码与按信号选板入口及 Token 入口移除。

真机验收（魅族 20 + ESP32-S3，仅在设备空闲时执行，只操作本 App 与 `com.obot.testapp`）：

1. 设置页开启「电脑控制」，记录地址；关闭开关后 `nc -z <手机IP> <端口>` 失败，重新开启后从同一局域网 Mac `curl http://<手机IP>:<端口>/v1/health`（不带 `Authorization`）返回 `ok=true`，且 `dns-sd -B _obot._tcp` 能发现实例名等于设备名称的服务。
2. `POST /v1/tasks` 下发测试靶场多步任务，轮询 `GET /v1/tasks/{id}` 观察 `steps`/`notes` 增长；任务结束后用返回的 `runtime_log_id` 拉取 `/v1/runtime-logs/{id}` 与步骤 JPEG。
3. 关闭「风险拦截」并确认后，用 `/v1/observation?include_screenshot=true` 定位密码框与提交按钮，经 `/v1/actions/tap`、`/v1/actions/type`（`clear_first=true,submit=true`）实测 ESP32 硬件点击与密码框上屏提交。
4. 任务运行期间并发提交原子动作与第二个任务，均返回 `409`；`GET /v1/tasks/{id}` 保持可读；调用急停后任务转 `stopped`，随后原子动作立即恢复可执行。
5. `PATCH /v1/device` 改名为 `#01号机` 后 `GET /v1/health` 回读一致且 mDNS 实例名刷新；`PATCH /v1/settings {"risk_guard_enabled":false}` 回读为 `false` 且审计日志含来源与旧值→新值；检查 `filesDir/api_audit/audit.jsonl` 不含密码或请求体内容。

## 真机安装与 ART 编译口径

- Gradle 构建只产出 DEX 字节码（不是本地机器码）；`adb install` 默认只做安装期校验（`run-from-apk`/`verify`），运行期走解释执行与 JIT。真机验收/交付安装后必须执行设备侧 AOT 编译并以 `dumpsys package dexopt` 复验状态（`speed-profile` 或 `speed`），不能只看 install Success。
- debuggable 包（`assembleStandaloneDebug`）即使执行 `cmd package compile -m speed` 也被 ART 封顶 `verify`，不会生成机器码；需要性能验收的真机安装必须用 release 包。release 包以 debug keystore 签名后可覆盖安装并保留数据（同包名同签名）。
- `speed-profile` 依赖 APK 内 baseline profile（构建产物含 `.dm`）；无 profile 数据时该模式基本空转（状态停留在 `verify`），此时按脚本口径改用 `speed` 全量编译。标准入口是 `scripts/build_install_devices.sh`（干净构建、签名、绝对路径非增量安装、编译、全设备状态回显），不要在 worktree 间混用相对路径安装（曾多次装入主仓旧 APK 造成假验证）。
- 构建残留风险：中断的增量构建可能让设备运行旧 dex（APK 字节已新但路由行为旧）；设备行为与源码不符时先清 `src/app/build` 干净重建，并用新路由响应（如 `/v1/permissions`）或 md5 双验后再下结论。
- `cmd package compile` 返回 Success 不等于已编译：处于 stopped 状态（安装后从未启动或被强停）的应用会被静默跳过（实测滴答清单/12306/滴滴/网易邮箱）；编译前先启动一次该应用，再以 dexopt 状态复验。魅族上 release 包 `speed-profile` 亦可能停留在 `verify`（红米则安装即 `speed-profile`），脚本已按此回退 `speed` 全量编译。
