# 欧宝（omni_bot）

Android 11+ 随身语音 AI 手机助手：由「带麦克风或纯 ESP32 裸板的单块外接小装置」负责离线唤醒收音（无麦时改用手机短时开麦）与模拟鼠标点按（不抢手机麦克风、不申请无障碍手势权限、不顶掉手机屏幕输入法），由手机 App 独立完成看屏决策、本地记忆与系统离线语音播报，开箱脱离电脑即可使用；Mac 仅用于开发调试与自动化回归测试。

同一代码库产出两个构建变体：`standalone` 是上述独立语音助手全功能版；`bridge` 是面向局域网电脑 Agent 的极简受控执行端，不含离线 ASR/JNI 与 VLM 任务流，一屏完成设备身份、三项就绪与电脑控制开关。

完整产品目标与交互设计见 [`standalone_voice_assistant.md`](docs/specs/standalone_voice_assistant.md)，当前开发进度见 [`handoff.md`](docs/handoff.md)。

## 目录结构

源码按模板约定收在 `src/`，仓库根只放文档、配置与模板资产。

|路径|内容|
|---|---|
|`src/app`|取屏 App|
|`src/testapp`|能力回归测试 App|
|`src/firmware/hid_bridge`|ESP32-S3 合一固件，双模 HID 与蓝牙语音|
|`scripts/`|固件烧录与构建、ASR 模型拉取、HID 协议调试客户端|
|`docs/blueprint`|架构、领域、约定、测试门禁|
|`docs/handoff.md`|当前交接快照|
|`.repo_template/`|模板工具链|

Gradle 工程在 `src/`，根目录用 `./src/gradlew -p src <task>` 调用；本地配置在 `src/local.properties`。

## 端侧备份与恢复

在手机端「欧宝 → 设置 → 外观与数据 → 加密备份与恢复」选择「导出加密备份」，指定目标文件并输入独立备份口令。页面提示回读验证成功后，保存备份文件和口令。备份包含设置、密钥、任务历史与偏好记忆；也可在同分组下单独执行「清空对话记录」（保留密钥与外设配置）。板载唤醒词由外设自身保存。

换机或恢复本机数据前先导出当前数据并确认回读成功。在目标手机选择「从加密备份恢复」，选定文件并确认替换范围。文件格式、完整性和口令验证通过后，App 一次替换本机快照。恢复后核对设置页，并按需重新连接外设。口令错误或文件损坏时，保留现有数据和备份文件。

## 构建变体：`standalone` 与 `bridge`

|变体|用途|关键差异|
|---|---|---|
|`standalone`|独立语音助手全功能版|保留 78MB 离线 ASR 模型与 sherpa-onnx/onnxruntime JNI、`RECORD_AUDIO` 与 `FOREGROUND_SERVICE_MICROPHONE`、单聊 `MainActivity`、多 VLM 配置与全部端侧任务端点|
|`bridge`|局域网电脑控制的轻量执行端|物理不含 ASR/JNI，Manifest 无麦克风权限，内置 4MB 无麦通用固件，一屏三步受控首屏（设备身份/LAN 地址、无障碍/后台保活/外设就绪、电脑控制开关与硬急停），`/v1/tasks*`、`/v1/vlm-profiles*`、`/v1/voice/listen`、`/v1/voice/transcript`、`/v1/wake-words*` 返回 `501 UNSUPPORTED_IN_BRIDGE`|

两变体共享 `applicationId=com.aiou.agent`，交替覆盖安装保留同一份加密快照；保存配置只做字段增量，不会清空另一变体写入的 `vlmProfiles`。Release 签名通过环境变量 `OMNI_RELEASE_STORE_FILE` / `OMNI_RELEASE_STORE_PASSWORD` / `OMNI_RELEASE_KEY_ALIAS` / `OMNI_RELEASE_KEY_PASSWORD` 或 `local.properties` 的 `omni.release.*` 注入，缺失时产出未签名 APK 并打印诊断。

```bash
./src/gradlew -p src :app:assembleStandaloneDebug   # 独立助手（需先拉取 ASR 模型与同步 16MB 固件）
./src/gradlew -p src :app:assembleBridgeDebug       # 电脑控制端，无需 ASR 模型
./src/gradlew -p src :app:packageBridgeRelease      # 未配置签名时产出 unsigned APK
bash scripts/dev_meizu.sh bridge                    # 安装并启动 bridge 首屏（默认 standalone）
```

## 开放 API 与风险拦截（可选）

设置页「模型与执行 → 电脑控制」可开启本机 HTTP API，供同一局域网、VPN 或自备穿透网络中的其他 Agent 驱动手机；默认关闭。开启后局域网内零鉴权（不校验 `Authorization`），立即监听 `0.0.0.0:<端口>` 并注册 `_aiou._tcp` mDNS 广播；边界由单机执行互斥、请求体上限、按来源限流与不含请求体的审计日志承担。`bridge` 变体把同一开关放在一屏首屏，关闭即停止监听。全部接口、契约与任务级/原子级选择指南见 [`.agents/skills/omni-bot-api/SKILL.md`](.agents/skills/omni-bot-api/SKILL.md)，人类操作步骤见 [`docs/guides/open_api.md`](docs/guides/open_api.md)。给终端用户的外部桌面 Agent 只需拷贝 [`assets/user_skill/omni-bot/`](assets/user_skill/omni-bot/SKILL.md) 一个文件夹（已启用模型自动触发、无 `disable-model-invocation`），电脑零额外安装即可运行随附 `scripts/find_devices.sh|py|ps1` 做 mDNS + 同网段探活双通道发现并按多机群控规范操控。

同一时间仅允许 1 个任务或 1 个原子操作，冲突返回 `409`；只读查询与急停豁免。所有触控仍经 ESP32 外设硬件执行，不申请无障碍手势。

「风险拦截」默认开启。开启时，下单待支付等常规交接点会由模型生成贴合任务进度的自然提示并以「待本人确认」停手；密码框、防截屏、来电、删除等真实风险以「安全风险已停手」展示并播报具体原因。关闭需二次确认；关闭后密码框、支付/转账/付款/删除、来电界面、受保护界面与自身界面不再由软件停手，允许向密码框完整输入与提交，锁屏与硬急停仍保留为安全底线。开发测试模式的应用围栏不受该开关影响。

## 开发构建与真机联调

1. 用 JDK 17 和 Android SDK 35 构建 APK，再通过 ADB 安装取屏 App 与测试靶场 App。

    ```bash
    ./src/gradlew -p src :app:assembleStandaloneDebug :testapp:assembleDebug
    bash scripts/dev_meizu.sh
    adb install -r src/testapp/build/outputs/apk/debug/testapp-debug.apk
    ```

2. 在手机「欧宝 → 设置 → 模型与执行 → 电脑控制」开启本机 HTTP API。开发机与手机可用 USB/无线 ADB 端口转发，免去局域网 IP 漂移：

    ```bash
    adb -s <serial> forward tcp:8765 tcp:8765
    python3 tests/e2e/run_regression.py --serial <serial> --mode all
    ```

3. 多步模型回归直接通过端侧开放 API 驱动手机真实 `LocalAgentRuntime`。脚本强制切入并校验 `DEV_TEST` 开发测试围栏，只操作 `com.aiou.testapp` 与许可系统界面；结束、超时或中断时调用 `/v1/tasks/stop` 急停并恢复回归前的运行模式与执行上限。支持 `--seed <int|random>` 参数化人名、备注、列表项与筛选词，`--graph-file` 加载自定义 YAML/JSON 状态验证图，`--output` 写出含种子、实例化参数、缺失节点诊断与五项操控质量指标的结构化 JSON。也可用 `--api-url` 直连手机地址。

## 配件拉起与自动待命

- **NFC**：用 NFC Tools 往 NTAG215 写入 URI `aiou://wake`，碰一碰即可拉起 App。
- **USB**：插入 ESP32-S3 后由系统按 USB 设备过滤拉起 App。当前过滤 Espressif 厂商 ID `0x303A`；固件改用其他 VID 时同步修改 [`usb_device_filter.xml`](src/app/src/main/res/xml/usb_device_filter.xml)。首次连接可能需要在系统弹窗中确认。
- 配件和唤醒链接打开取屏 App。前置权限齐备时自动进入后台闭眼待命并交还屏幕；权限缺失时停在主页顶置异常引导条并支持一步直达修复，或在设置页「运行守护 → 后台待命与四项体检」逐项排查。锁屏或熄屏时暂停取帧，解锁后继续。
- 任务切往其它 App 执行期间，屏幕边缘会浮现可拖拽贴边的「欧宝迷你胶囊」供随时急停、追问重听或停手后继续/收起。
- 纯 HID 设备能否触发 USB 拉起取决于固件枚举和系统策略，需实物验证。

## 测试靶场与确定性回归

仓库内的独立测试 App [`testapp`](src/testapp) 提供以下页面与交互。

|页面|测试 App 提供的能力|
|---|---|
|首页|所有页面入口、信息展示|
|列表页 / 高级列表|滚动、搜索过滤、多选、全选、长按菜单、拖动排序、滑动删除、下拉刷新、滚动加载更多|
|表单页|输入框、开关、提交与结果反馈|
|上传页|系统文件选择器、内置文件、分段进度|
|相机页|权限、预览、拍照、图片回显|
|输入检测|`MotionEvent` source/toolType/压力/设备信息|
|标签页|Tab 切换、ViewPager 左右滑动|
|控件与弹窗|Spinner、RadioGroup、SeekBar、Switch、对话框、BottomSheet、PopupMenu、日期/时间选择器、Snackbar、Toast、通知、剪贴板、系统分享|
|网页页|WebView 加载、网页输入框/按钮、JS 弹窗、文件输入|
|媒体页|视频播放/暂停/重播、音频播放/暂停/停止、相册选图、横向画廊|
|画板与手势|画线、单击/双击/长按、缩放、撤销、清空|

不依赖模型的确定性回归直接读取控件树并执行动作：

```bash
python3 tests/e2e/test_testapp.py
python3 tests/e2e/test_testapp.py --only 标签页
```

网页用例确认 JS 弹窗显示预期消息，点击确认后返回网页。媒体用例等待视频和音频实际播放完成，并在横滑后确认画廊从第 1 页切换到第 2 页。高级列表用例验证搜索、多选、长按和滑动删除。相机和普通列表仅检查首页入口可见。脚本还通过 `aiou-test://<页面>` 深链检查标签页和画板入口。多步模型回归走上面的开放 API 入口，不再启动 Mac 侧接收端或 Python 决策编排。

确定性回归只允许操作 `com.aiou.testapp` 和明确列出的系统界面包（桌面、状态栏、文件选择器、权限弹窗、系统设置），前缀相似的包会被拒绝；文字输入只对测试 App 放行，其它界面在点击前即拒绝。测试 App 的文本通过专用广播写入当前输入框，避免中文输入法把 ADB 按键重排；实体 ESP32 仍需自行处理输入法。系统文件选择器没有测试 App 的控件树，上传回归当前使用「使用内置示例文件」；真实文件选择器还需要更强的系统 UI 识别。回归截图与运行日志由手机端 `t0122` 留存，可在设置页或开放 API 导出，不写入仓库。

## ESP32 HID 固件与语音

同一合一镜像同时支持两种硬件形态：接 INMP441 与实体按键时承担板载离线唤醒、蓝牙语音回传与三路径纯指针硬件执行；不接麦克风的纯 ESP32-S3 裸板自动识别无麦形态，改用手机麦按需短时收音并由实体键/胶囊/NFC 触发。镜像始终不注册实体键盘，常连时不压制搜狗等屏幕软键盘；板载 `BOOT` 键短按可触发收音或硬件急停。默认关停 Wi-Fi；有线接入优先 `usb_abs` 绝对直点，拔线独立供电后默认优先 `ble_abs` 蓝牙直驱绝对触控，不兼容机型自动切换 `ble_rel` 蓝牙相对鼠标回退。板载模型支持 13 套无品牌名唤醒词（默认「嗨小欧」，以及 你好小智、Sophia、Hi Andy、Hi Jason、Hi Joy、Hi Telly、Hi Jolly、小宇同学、嗨小象、Hi 小巫、Hi 小星、Hi 喵喵），通过蓝牙控制指令切换并掉电保留。

```bash
brew install arduino-cli
arduino-cli core install esp32:esp32@4.0.0
./src/firmware/build.sh --download-models
./src/firmware/build.sh
```

首次下载模型后可离线构建。Mac 局域网调试可通过 `ENABLE_WIFI_DEBUG=1` 在同一合一镜像上开启 TCP 通道，所有客户端统一校验 `status.mode`（`usb_abs` / `ble_abs` / `ble_rel`）、`path_guard=true` 与 `keyboard=false`，并在每次手势前按当前模式以 `in_mode` 保护下发；切至 `ble_rel` 时使用固件 `home` 归零与有界相对移动。N16R8 已验证 13 词合一镜像烧录、魅族 20 蓝牙直驱触控与相对回退、唤醒词切换与重启保留及同连接输入控制，接麦后的声学唤醒、收音清晰度和录音并发待 INMP441 到货后补验（见 `docs/tasks/t0095_t034_device_audio_verify/task.md`）。未烧录或需升级的控制板须先按 [固件说明](src/firmware/hid_bridge/README.md) 通过 `scripts/firmware_flash.py` 完成全盘备份与校验。
