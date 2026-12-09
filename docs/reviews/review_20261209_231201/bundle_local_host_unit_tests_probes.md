# bundle_local_host_unit_tests_probes

## responsibilities

- 固件主机契约测试：Python 测试以 g++ 编译并运行 C++ 探针，探针直接 include 生产头文件（protocol/routing/control_session/audio/ota_service/pairing_window/abs_mouse）或完整 hid_bridge.ino 翻译单元，覆盖 HID 协议解析、OTA 状态机/启动确认/回滚、音频 ADPCM/VAD/ring/framer、USB 触摸描述符与分离 wheel、双模式路由与 GATT 会话、配对窗与 8s 复位、wake 选择与 VoiceSession
- hid_session harness：session_cases.cpp 以 #include hid_bridge.ino 编译真实 sketch，驱动 BLE 会话释放、热插拔/断连中断、配对绑定与 unpair、语音捕获路由、TCP 调试路径（ENABLE_WIFI_DEBUG）与语音构建（ENABLE_VOICE）三种变体
- firmware_stubs：第二套 Arduino/BLE/WiFi/USB HID/Preferences/esp_ota_ops 桩与 stubs.cpp 全局状态，供 sketch/usb_touch/relative_move/scroll 探针编译运行
- 非固件 Python 测试：hid_client 线协议与 RelativePointer（FakeFirmwareServer 真 socket）、harness_api/flow_benchmark/e2e 回归运行器（FakeApi/FakeSampler 边界替身）、adb_common 与设备回归假设备、ASR 模型下载/安装校验、wake 模型打包分区、固件资产同步与烧录脚本（假 esptool runner）、testapp 广播清单与 CLI、文档一致性

## interfaces

- 探针 CLI：argv 选 mode/scenario，stdout 输出 key=value/hex 行由 Python 解析断言；dual_mode session 模式读 stdin 'ms|frame' 帧序列，firmware_ota session 模式读 stdin begin/chunk/end/abort 操作行，audio vad 模式读 stdin feed/trigger/mute 命令
- 编译契约：各 fixture 以 g++ -std=c++17/20 -Wall -Wextra -Werror 与 -I src/firmware/hid_bridge（及桩目录 -I）编译探针或 sketch.cpp 副本，二进制置于 tmp_path_factory 临时目录
- 跨端常量契约：probe limits 输出 kMaxLineBytes 与 hid_client.MAX_REQUEST_BYTES 双侧断言 512；test_ble_gatt_uuid_contract 以正则抽取 App Kotlin 与固件头文件的 UUID/帧标志/语音控制字节比对
- Python 被测脚本经 importlib 或直接 import 加载 scripts/ 与 tests/e2e 模块，替身仅置于系统边界（socket/subprocess/esptool runner/HTTP 服务器/FakeApi）

## dependencies

- 本机 g++/c++ 编译器（fixture 以 check=True 编译或 assert shutil.which 非空），无编译器时固件主机测试整体不可运行
- 生产固件源码 src/firmware/hid_bridge（头文件被探针 -I 或整目录拷贝至 tmp 后叠加桩头与随机生成 secrets.h）
- tests/e2e 模块（adb_common/device_adb/test_testapp/flow_benchmark/flow_kpis/harness_api/run_regression）供多个单元测试 import
- 可选本地 ASR 模型缓存 local/sherpa/...tar.bz2（test_asr_model_fetch 真实缓存用例 skipif 门控）
- hid_session 三变体构建在 fixture 中生成随机 HID_TOKEN（secrets.token_hex），避免硬编码令牌跨构建污染

## flows

- 探针流：pytest fixture 编译探针（session/module scope）→ 每场景一次子进程调用 → Python 解析 stdout 的 reply/report/move/clock 等字段断言（多处断言精确回包序列与报告字节）
- hid_session 流：拷贝固件文件至 tmp 目录，生成 Arduino.h/WiFi.h 等转发桩头与 secrets.h，按 prod/voice_prod/wifi_debug 参数编译 session_cases → 每场景子进程运行，C++ 内 CHECK 失败 exit(1)，Python 仅断言 returncode==0
- sketch 探针流：hid_bridge.ino 拷为 sketch.cpp 与 stubs.cpp+probe 一同编译；testConnect 把 TCP 输入排入桩队列，pump 循环调用 loop() 直至 pending 排空，打印 hex 回包与 HID 报告供 Python 解码断言
- 脚本流：假 runner 记录 esptool 命令并在回调中写假镜像；资产同步测试构造假 ESP32-S3 镜像字节并注入假 secrets.h 走 sync/check 三态

## constraints

- 纯主机静态范围：无 ESP32 硬件、无真实 BLE/USB 总线，时序由假时钟（millis/delay 直接推进 clock_ms）模型化，桩保真度即结论上限
- 双套桩并存：firmware_stubs 与 hid_session/arduino_stubs.h 对同一 sketch 提供不完全一致的 Arduino/BLE/Preferences 语义（见 f_hostunit_04）
- ENABLE_VOICE/ENABLE_WIFI_DEBUG 编译期变体决定 session_cases 中整段场景是否存在，Python 参数矩阵须与 C++ 条件编译分支同步维护（静态比对 56 个 C++ 场景名均被 Python 列表引用）
- 桩内 secrets.h 使用字面 test-token；hid_session/sketch 构建用随机令牌生成的 secrets.h 覆盖之

## decisions

- 多探针采用「C++ 只打印可解析输出、Python 持期望」的分工（audio/ota/sketch/usb_touch/dual_mode），期望与实现输出分离；pairing_window 与 wake 探针例外，断言内嵌 C++ assert（见 f_hostunit_06）
- 已退役的单模式/物理键盘旧测试以注释说明 t047/t055 替代关系后整体移除，未就地改旧预期迁就新实现
- host 侧以同一生产头文件/同一 sketch 翻译单元驱动断言（探针注释与 fixture 拷贝路径可证），非复制逻辑复刻

## evidence

- session_cases.cpp 第2行 #include hid_bridge.ino、CHECK 宏 exit(1)（4-9行）；test_hid_session_firmware.py:27-46 拷贝生产头文件并以三种宏变体编译，scene 列表 102-155 行
- 静态全量比对：session_cases 56 个 scenario 字符串在 test_hid_session_firmware.py/test_firmware_ble_touch.py 中均有引用；firmware_sketch_probe 仅 unauthenticated_overflow 无引用（f_hostunit_07）
- grep tests/unit/\*.py 中 report_map/reportMap 无命中，桩捕获 report_map_bytes 从未断言（f_hostunit_05）
- 两套桩键码常量、substring、WiFi available、BLE notify 解码范围逐行不一致（f_hostunit_04 证据）
- Preferences 两套桩均对 phone/wake 特判静态变量（f_hostunit_03 证据）

## uncertainties

- 未执行任何测试（任务要求静态审阅）：各探针实际编译是否通过、场景是否全绿未经运行证实，含 firmware_wake_probe.cpp 的 assert 链与缺失的常规 main 收尾形式（尾部核查见大括号配平 9/9）
- 生产固件头文件与 sketch 全文不在本单元内，仅为核对探针 include 与 reportMap 调用点而抽查 ble_hid.h:103,200；生产逻辑本身正确性不在本单元结论范围
- BLE report map 内容是否在单元外真机证据（docs/tasks 设备证据）中另有断言，本单元文件内无从确认
- tests/unit/__pycache__ 下存在 .pyc 产物（不在 review_plan 文件内），已忽略不计入审阅文件
- 假 esptool runner/假时钟下的断言无法覆盖真机烧录时序、USB 枚举与 BLE 射频行为，属主机测试固有边界

## Findings

- [Medium][85] tests/unit/test_ble_gatt_uuid_contract.py:59 — 语音控制字节固件侧仅查单字符存在，删改固件分发仍可通过

    - ID: f_hostunit_01; verification: static
    - Evidence: tests/unit/test_ble_gatt_uuid_contract.py:59 对 'm'/'u'/'l'/'s'/'i'/'p'/'a' 逐一 assert fw_char in firmware（整文件子串存在性）; 同文件 60-62 行 App 侧用精确正则核对 CMD\_\* 常量，双侧强度不对称；单字符在任意 C++ 头文件中几乎恒存在，固件删除或改写某一语音命令分发条件时该断言仍绿; 同文件 36-41 行语音 UUID 以 BLEUUID findall 顺序下标映射 App 常量，语义靠定义顺序而非名称绑定
    - Impact: 该用例自述目的是防止任一端单独改动导致真机链路静默失效；固件侧语音控制字节映射被删改后主机契约测试仍通过，手机端发出的 mute/listen/taskstart 等字节在真机无人响应。
    - Fix: 按名称/结构抽取固件语音命令分发（如 case 字面量与处理函数对应关系）逐条比对 App 常量；语音 UUID 改为按固件常量名抽取而非 findall 下标。

- [Medium][90] tests/unit/test_testapp_broadcast_access.py:32 — release/main 清单缺失时广播安全门禁空过（零断言通过）

    - ID: f_hostunit_02; verification: static
    - Evidence: tests/unit/test_testapp_broadcast_access.py:29-34：path 不存在时 continue，main/release 两套源集均被跳过且无任何断言失败; 仅 debug 清单在 38 行被无条件解析，发布变体（release）的无广播接收器约束恰好是最可能被缺失文件绕过的部分
    - Impact: 删除、重命名或移动 release/main AndroidManifest.xml 后该安全门禁照样变绿；日后若清单以错误内容恢复（如 exported=true 接收器）而测试未重新核对发布变体，门禁已名存实亡。
    - Fix: 循环内先 assert path.is_file() 再解析；缺失即失败，使门禁对文件缺失敏感而非豁免。

- [Medium][85] tests/unit/hid_session/arduino_stubs.h:226 — Preferences 桩 phone/wake 特判绕过命名空间存储，掩盖 NVS 隔离错误

    - ID: f_hostunit_03; verification: static
    - Evidence: tests/unit/hid_session/arduino_stubs.h:228 wake、231 phone 的 getString 无视 ns 与 store 直接返回静态变量；236-242 putString 对 wake/phone 同样旁路 ns:key 存储; tests/unit/hid_session/arduino_stubs.h:220-223 remove(phone) 恒返回 true 并清静态量；210-215 clear() 清空全局 store 而非当前命名空间; tests/unit/firmware_stubs/Preferences.h:26,32,38-41 同样 phone 静态旁路且 clear() 清全 store
    - Impact: 生产代码若对 owner(phone) 或 wake 使用错误命名空间/键名，主机测试仍会从静态后门读到正确值而通过，真机 NVS 读写落空导致重启丢绑定或唤醒词不持久；unpair 的命名空间清理范围错误也无法被该桩检出。
    - Fix: 桩内所有键统一按 ns:key 入 store，删除 phone/wake 特判与静态后门，需要默认值时由场景显式播种 store；clear() 只删当前 ns 前缀键。

- [Medium][80] tests/unit/hid_session/BLE.h:104 — 两套固件桩常量与语义漂移（键码/substring/WiFi 可用字节/BLE notify）

    - ID: f_hostunit_04; verification: static
    - Evidence: 键码不一致：KEY_ESC 0xB1（firmware_stubs/Arduino.h:66）vs 2（hid_session/arduino_stubs.h:185）；KEY_TAB 0xB3 vs 3、KEY_BACKSPACE 0xB2 vs 4、HID_USAGE_CONSUMER_EJECT 0x00B8 vs 1 同理; String::substring 语义不一致：一边越界返回空串（firmware_stubs/Arduino.h:95-103），一边 value\_.substr 越界抛异常（hid_session/arduino_stubs.h:31-33）; WiFiClient::available 在对端关闭后均返回 0，与 firmware_stubs/WiFi.h:31 注释「缓冲字节在关闭后仍可读（同真实客户端）」自相矛盾（30-38 行实现）; BLE notify 解码范围不一致：firmware_stubs/BLE.h:109-137 仅处理 report 2/3 其余静默 return true；hid_session/BLE.h:152-168 解码 report 1-5；onWrite 路由 hid_session 按 uuid 前缀硬编码「b2fe」（104-112 行）vs firmware_stubs 按注册回调表（82-84,267-279 行）
    - Impact: 同一生产 sketch 在两套不兼容假件下验证：在其一 harness 下为绿的路径可能在另一套下行为不同（键值漂移、越界异常、关闭后字节丢失、触摸报告被静默吞）；修复结论不可在两套测试间互证，桩自身的漂移又无一致性测试看守。
    - Fix: 收敛为单一桩实现供 sketch 探针与 session_cases 共用；若保留双套，至少增加常量/语义一致性契约测试，并修正 WiFi available 与注释一致。

- [Medium][75] tests/unit/hid_session/BLE.h:226 — BLE HID report map 被桩捕获但从未断言

    - ID: f_hostunit_05; verification: static
    - Evidence: tests/unit/hid_session/BLE.h:226-228 reportMap() 把描述符字节存入 ble_sdk::report_map_bytes; grep tests/unit/\*.py 与 session_cases.cpp 全文无 report_map 断言；生产侧 src/firmware/hid_bridge/ble_hid.h:103 定义 reportMap、200 行传入 hid.reportMap（上下文核对）; 桩的 notify 解码按硬编码 id+长度（hid_session/BLE.h:152-168 的 8/5/2/7 字节）进行，与描述符声明的 report 尺寸无交叉校验
    - Impact: 描述符声明的 report ID/尺寸与实际 notify 帧不一致时主机测试仍绿（桩按自身硬编码解码），真机手机 HID 驱动可能拒绝或误解该设备，主机侧无法发现。
    - Fix: 在任一 session 场景中断言 report_map_bytes 可解析出 mouse/touch/consumer 的报告 ID 与位宽，并与桩解码期望逐项对齐。

- [Low][70] tests/unit/pairing_window_probe.cpp:17 — pairing/wake 探针纯 assert + Python 仅查返回码，NDEBUG 下恒真

    - ID: f_hostunit_06; verification: static
    - Evidence: tests/unit/pairing_window_probe.cpp:17-167 全部校验为 assert()；test_firmware_pairing_window.py:45-49 仅断言子进程 returncode==0; tests/unit/firmware_wake_probe.cpp 同样全程 assert()，test_firmware_wake.py:10-18 仅编译后运行并 check=True; 对照组 session_cases.cpp:4-9 使用自定义 CHECK 宏 exit(1)，不受 NDEBUG 影响；当前 fixture 编译参数未加 -DNDEBUG，故现状断言有效，风险在未来给 fixture 加 NDEBUG 或换构建方式时静默失效
    - Impact: 一旦编译参数变化（-DNDEBUG），两个探针的全部场景退化为无操作并返回 0，配对窗与唤醒选择回归保护整体失效且无任何红灯提示。
    - Fix: 两探针改用与 session_cases 相同的 CHECK 宏（失败 exit(1) 并打印条件），或在 fixture 显式拒绝 NDEBUG 并加编译参数断言。

- [Low][85] tests/unit/firmware_sketch_probe.cpp:157 — 探针场景 unauthenticated_overflow 无 Python 引用（死场景）

    - ID: f_hostunit_07; verification: static
    - Evidence: tests/unit/firmware_sketch_probe.cpp:157-158 定义 scenario unauthenticated_overflow，对 tests/unit/\*.py 全量 grep 无引用; 等价行为已在另一探针覆盖：firmware_usb_touch_probe.cpp:167 unauth_overflow_release（test_firmware_usb_touch.py:315-325 同一 sketch 的未鉴权超长行路径）
    - Impact: 死场景增加维护面并造成「已覆盖」错觉；其与 usb_touch 探针场景的差异（仅回 err auth 无释放报告断言）无人看守，日后 sketch 路径变化时该分支腐烂不报警。
    - Fix: 将该场景接入 test_firmware_sketch.py 断言，或删除分支并保留 usb_touch 侧覆盖为唯一入口。

- [Low][70] tests/unit/firmware_stubs/esp_ota_ops.h:105 — esp_ota 桩放行超分区、乱序写与未验证镜像结束

    - ID: f_hostunit_08; verification: static
    - Evidence: tests/unit/firmware_stubs/esp_ota_ops.h:42-45 定义 app0/app1 分区尺寸（0x300000），但 105-113 行 esp_ota_begin 从不校验目标分区与 image 大小，115-120 行 esp_ota_write 仅判 ota_open 即无条件追加（无 handle/偏移校验），122-126 行 esp_ota_end 除 force_end_fail 标志外不做任何镜像校验
    - Impact: 若服务层将来绕过 OtaSession 的偏移/SHA 检查直调 ESP API，桩不会像真 ESP-IDF 那样拒绝超界或无效镜像，主机绿灯掩盖真机升级失败；当前 OtaSession 上层检查在测，故列为低 severity 的桩保真缺口。
    - Fix: 桩内维护当前 handle 与累计字节，begin 校验目标为 next-update 分区且声明大小不超分区，write 校验 handle 与顺序，end 可选校验魔数/校验位。

- [Low][75] tests/unit/test_docs_consistency.py:64 — handoff 契约测试依赖本地 git ref 且硬编码瞬时措辞

    - ID: f_hostunit_09; verification: static
    - Evidence: tests/unit/test_docs_consistency.py:36-40 \_resolve_branch 依次查本地与 origin ref，64-67 行 assert ref 存在且 head_commit 为其祖先：全新浅克隆/无远端 ref 的工作区会因此与文档内容无关地失败; 82-95 行断言 handoff 待办区含「未烧录」且已完成/待办区不含「3.3」等瞬时措辞；设备验证完成后合法更新 handoff 即触发红灯，迫使改测迁就措辞而非结构
    - Impact: 该用例把「当前交接快照的措辞与本地 ref 状态」当契约，环境与文案双重脆弱：CI/新克隆假红、真机进度推进假红，长期倾向于弱化断言而非保留结构约束。
    - Fix: ref 缺失时跳过祖先性断言（或仅在 ref 存在时校验）；措辞类断言改为结构断言（如两节存在、branch/commit 字段格式），去掉瞬时状态词的包含/排除硬编码。

## views

```json
{
  "security": {
    "status": "completed",
    "reviewer": "subagent_local_host_unit"
  },
  "correctness": {
    "status": "completed",
    "reviewer": "subagent_local_host_unit"
  },
  "contracts": {
    "status": "completed",
    "reviewer": "subagent_local_host_unit"
  },
  "performance": {
    "status": "completed",
    "reviewer": "subagent_local_host_unit"
  },
  "design": {
    "status": "completed",
    "reviewer": "subagent_local_host_unit"
  },
  "robustness": {
    "status": "completed",
    "reviewer": "subagent_local_host_unit"
  },
  "tests": {
    "status": "completed",
    "reviewer": "subagent_local_host_unit"
  },
  "documentation": {
    "status": "completed",
    "reviewer": "subagent_local_host_unit"
  }
}
```

## files_reviewed

```json
[
  "tests/unit/dual_mode_probe.cpp",
  "tests/unit/firmware_audio_probe.cpp",
  "tests/unit/firmware_ota_probe.cpp",
  "tests/unit/firmware_protocol_probe.cpp",
  "tests/unit/firmware_sketch_probe.cpp",
  "tests/unit/firmware_stubs/Arduino.h",
  "tests/unit/firmware_stubs/BLE.h",
  "tests/unit/firmware_stubs/ESPmDNS.h",
  "tests/unit/firmware_stubs/Preferences.h",
  "tests/unit/firmware_stubs/USB.h",
  "tests/unit/firmware_stubs/USBHID.h",
  "tests/unit/firmware_stubs/USBHIDConsumerControl.h",
  "tests/unit/firmware_stubs/USBHIDKeyboard.h",
  "tests/unit/firmware_stubs/USBHIDMouse.h",
  "tests/unit/firmware_stubs/WiFi.h",
  "tests/unit/firmware_stubs/esp_ota_ops.h",
  "tests/unit/firmware_stubs/esp_system.h",
  "tests/unit/firmware_stubs/esp_task_wdt.h",
  "tests/unit/firmware_stubs/freertos/FreeRTOS.h",
  "tests/unit/firmware_stubs/freertos/portmacro.h",
  "tests/unit/firmware_stubs/secrets.h",
  "tests/unit/firmware_stubs/stubs.cpp",
  "tests/unit/firmware_stubs/tusb.h",
  "tests/unit/firmware_usb_touch_probe.cpp",
  "tests/unit/firmware_wake_probe.cpp",
  "tests/unit/hid_session/BLE.h",
  "tests/unit/hid_session/arduino_stubs.h",
  "tests/unit/hid_session/session_cases.cpp",
  "tests/unit/pairing_window_probe.cpp",
  "tests/unit/test_adb_common.py",
  "tests/unit/test_asr_model_fetch.py",
  "tests/unit/test_ble_gatt_uuid_contract.py",
  "tests/unit/test_device_regression_assertions.py",
  "tests/unit/test_docs_consistency.py",
  "tests/unit/test_e2e_regression.py",
  "tests/unit/test_firmware_asset_sync.py",
  "tests/unit/test_firmware_audio.py",
  "tests/unit/test_firmware_ble_touch.py",
  "tests/unit/test_firmware_dual_mode.py",
  "tests/unit/test_firmware_flash.py",
  "tests/unit/test_firmware_ota.py",
  "tests/unit/test_firmware_pairing_window.py",
  "tests/unit/test_firmware_protocol.py",
  "tests/unit/test_firmware_relative_move.py",
  "tests/unit/test_firmware_scroll.py",
  "tests/unit/test_firmware_sketch.py",
  "tests/unit/test_firmware_usb_touch.py",
  "tests/unit/test_firmware_wake.py",
  "tests/unit/test_flow_benchmark.py",
  "tests/unit/test_harness_api.py",
  "tests/unit/test_hid_client.py",
  "tests/unit/test_hid_session_firmware.py",
  "tests/unit/test_sync_firmware_asset.py",
  "tests/unit/test_testapp_broadcast_access.py",
  "tests/unit/test_testapp_cli.py",
  "tests/unit/test_wake_model_package.py"
]
```
