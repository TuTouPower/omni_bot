# bundle_local_host_scripts_e2e

## responsibilities

- scripts/firmware_flash.py：ESP32-S3 16MiB 全盘备份（大小/SHA-256/分区表 MD5 校验）、fresh（合一镜像）与 preserve-nvs（分段、保 NVS）刷写、rollback 全盘回写
- scripts/fetch_asr_models.py 与 scripts/pack_wake_models.py：固定版本+SHA-256 拉取 sherpa-onnx 模型/JNI 库与 WakeNet9 唤醒模型，落盘 APK assets/jniLibs 与 ESP-SR model 分区镜像
- scripts/sync_firmware_asset.py：校验合一固件镜像头/语义版本/HID_TOKEN 已烘焙，镜像与 manifest.json 原子同步为 APK 内置 OTA 资产并供 Gradle 门禁 --check 复核
- scripts/hid_client.py：Mac 侧 ESP32 HID TCP 客户端，hello 鉴权、统一 status 契约解析、in_mode 路径保护手势分派、相对鼠标有界步长与校准
- scripts/dev_meizu.sh：构建产物存在性检查后 adb install -r 并启动 MainActivity 的开发安装脚本
- tests/e2e/\*：ADB 公共层（adb_common/device_adb）、端侧开放 API 客户端（harness_api）、参数化种子与状态验证图（flow_benchmark）、五项操控 KPI（flow_kpis）、DEV_TEST 围栏模型回归（run_regression）、TestApp uiautomator 能力回归（test_testapp）
- pytest.ini + tests/conftest.py：默认只跑 tests/unit；conftest 将 scripts 与 tests/e2e 注入 sys.path 供单测/脚本以顶层模块名导入

## interfaces

- firmware_flash CLI：backup/verify-backup/flash(--mode fresh|preserve-nvs,--backup/--blank-board)/rollback，库函数 run_backup/run_flash/run_rollback/verify_backup，esptool 以 argv 列表执行
- fetch_asr_models CLI：--check/--force/--cache-dir，固定 MODEL_URL/ANDROID_URL 与三级 SHA-256（tar 与解出文件）
- pack_wake_models CLI：--cache/--build/--download，按钉死 revision 与逐文件 SHA-256 打包 srmodels.bin 并回填 merged 镜像 model 分区
- sync_firmware_asset CLI：默认同步与 --check，manifest schema=1（version/chip/chipId/fileName/sizeBytes/sha256）
- HidBridge：hello <token> 后按行协议收发，status 解析 mode/path_guard/keyboard/ble_abs 等严格布尔契约；CLI 覆盖 tap/swipe/hold/type/key/raw 等命令
- OpenApiClient：Bearer 头访问 /v1/health|observation|settings|tasks|runtime-logs，timeout 默认 15s；run_regression 经 adb forward 或 --api-url 连接
- AdbBase.run/shell：宿主侧 argv 列表执行 adb（非 shell=True），shell 字符串发往设备 shell；DeviceAdb 提供设备状态/无障碍重绑/TestApp 文本广播

## dependencies

- 外部工具：esptool（firmware_flash）、adb（dev_meizu 与全部 e2e）、设备端测试 App com.aiou.testapp 与端侧开放 API
- 网络上游：GitHub sherpa-onnx releases 与 esp-sr 固定 revision 原始文件，全部以 HTTPS+SHA-256 钉死校验
- 本地秘密来源（仅引用不入库）：src/local.properties（hid.host/port/token）、环境变量 HID_TOKEN/OMNI_BOT_API_TOKEN/ANDROID_SERIAL、src/firmware/hid_bridge/secrets.h（gitignore）
- 跨模块：ESP32 固件协议（in_mode/path_guard/status 字段）、Android 端 AgentScopeMode.DEV_TEST 设置接口、Gradle 打包对 sync_firmware_asset --check 的门禁依赖
- 单元外既有单测覆盖（仅作背景，未纳入本单元文件）：tests/unit 下 test_firmware_flash/test_asr_model_fetch/test_hid_client/test_sync_firmware_asset/test_wake_model_package/test_e2e_regression/test_harness_api/test_adb_common/test_flow_benchmark 等

## flows

- 固件维护流：run_backup 读全盘 flash→解析分区表→写镜像与 .meta.json→verify_backup 复核；run_flash 先验备份与目标分区表（preserve-nvs 需原板及目标板 nvs/model 布局）后分段或合一刷写；run_rollback 验备份→全盘回写→verify-flash
- 资产准备流：fetch 下载 tar 到 .part、验 tar SHA 后原子 replace，再逐文件解出并验文件 SHA；pack_wake 逐文件验缓存/下载 SHA 后组包写入 srmodels.bin 与 merged 镜像；sync_firmware_asset 验镜像与令牌后双文件原子写入 APK 资产
- HID 手势流：CLI 先 status 解析并拒绝 path_guard=false，绝对模式走 in_mode 直达手势，相对模式走 home+move+click/press/release 有界序列，异常时相对指针清零内部光标状态
- E2E 回归流：解析 token 与 adb forward→健康检查→快照原设置→切 DEV_TEST 并回读 scope_mode→sampler.prepare 就绪→create_task 轮询至终态并采样→按状态验证图独立裁决→finally 停任务并恢复原设置
- TestApp 回归流：Suite 逐项 start（force-stop 后启动并等待首页）→uiautomator dump XML 解析→按文本/类名定位点击输入，单项失败收集后继续，finally 重绑无障碍并强停测试 App

## constraints

- 宿主侧 Python 一律 argv 列表调用 subprocess，未发现 shell=True/os.system；设备侧命令以字符串经 adb shell 下发，靠 int 强转与 shlex.quote 分散防护
- 固件刷写破坏性前置：fresh 必须有已验备份或显式 --blank-board，preserve-nvs 必须有含 0x9000/0x5000 nvs 分区且目标分区表含 nvs/model 分区的备份
- 下载完整性：fetch 与 pack_wake 均钉死上游版本与 SHA-256，fetch 用 .part 原子 replace，pack_wake 用 .tmp 原子 replace；tar 解包经 extractfile 写固定目标而非 extractall，无路径穿越面
- token 纪律：hid_client 与 harness_api 不打印 token；sync_firmware_asset 仅输出令牌长度/占位校验结论；但 token 可经 CLI 参数传入、HID hello 以明文行发送、固件资产要求令牌字节明文烘焙进镜像
- DEV_TEST 围栏：回归始终先切 DEV_TEST 且回读 scope_mode 才启动任务，设备侧 DeviceAdb.input_text 亦只允许向 TestApp 广播
- HID 协议约束：请求行限 512 字节且命令禁换行，type 仅 ASCII；pytest 默认不跑真机 e2e（testpaths=tests/unit，e2e 标记只作声明）

## decisions

- fetch_asr_models 以 tar SHA-256 为信任根并对解出模型文件双验，但 Android .so 目标文件只验存在性不验哈希（check 与 install 同）
- firmware_flash 的 rollback 做 verify-flash 而 run_flash 刷写后仅返回命令列表并直接报告 flashed 成功
- AdbBase 以可选 serial/ANDROID_SERIAL 寻址设备；test_testapp 与 dev_meizu.sh 无 serial 参数，靠 adb 唯一设备默认选择
- run_regression 的 DEV_TEST 恢复只回写原快照中出现的键且失败仅告警；任务急停依赖 finally 中二次 get_task 成功
- 状态验证图独立于端侧汇报裁决（evaluate_flow_graph），但图的解析层（from_dict/简易 YAML）缺少类型与完整性校验

## evidence

- 静态通读 15 个单元文件；grep 确认无 shell=True/os.system/extractall，宿主命令均为 argv 列表，固件/HID 错误路径均有具名异常或非零退出
- firmware_flash verify_backup 以文件大小+清单 SHA-256+分区表 MD5 三重校验且 preserve-nvs 双向核对 nvs/model 布局（:84-143,:212-247），但 run_flash 无刷后核验而 run_rollback 有 verify-flash（:268 vs :304-317）
- fetch_asr_models 下载链全程钉哈希且 .part 原子落盘（:62-77），tar 成员经 extractfile 写固定路径（:80-91）；其 .so 目标仅存在性检查（:118-129）
- sync_firmware_asset 对占位/过短/未烘焙 HID_TOKEN 均拒绝同步且校验清单 schema/版本/芯片/大小/SHA 全字段（:54-82,:156-208），日志只输出长度结论不输出令牌
- hid_client 的 status 解析严格拒绝非布尔字段与旧单模（:47-80），请求行长度与换行在发送层统一拦截（:163-171）
- run_regression 在 finally 中停任务并按原快照恢复设置（:278-295）、超时先急停再报错（:259-264），但恢复键集与失败传播均不完整（见 f_hoste2e_13）
- 单元内未见硬编码明文 token/私钥；DIGESTS/模型 SHA 均为公开上游校验值，真实令牌只经 env/local.properties/secrets.h 引用

## uncertainties

- hid_client 的 TCP 7203 通道究竟经本机回环转发还是局域网直连 ESP32、固件侧 debug TCP 是否有 TLS，单元内无法判定，明文 hello 的实际暴露面待上游确认
- 内置固件资产随 APK 的分发渠道（仅自用侧载还是对外发布）未知，令牌可提取的影响等级随之变化
- Python shlex.quote 与 Android mksh 的引号语义、am broadcast 对前导连字符文本的解析，未经真机验证
- device_adb.rebind_accessibility 对 settings get 返回字面量 null 的处理依赖具体 Android 版本行为
- flow_benchmark.evaluate_flow_graph 的 valid_path 记忆化在含环图的注释语义、简易 YAML 解析器对引号内逗号/冒号的边界，未经执行验证
- dev_meizu.sh 只查 APK 存在不查新鲜度，是否为预期开发流（靠开发者先构建）无法从脚本判定
- run_regression 未配置 logging，恢复失败告警依赖标准库 lastResort 输出，实际可见性随embed方式变化
- fetch/pack_wake 的上游文件权威大小未在代码中声明，下载大小上限需由上游发布信息确定

## Findings

- [High][90] scripts/firmware_flash.py:268 — flash 刷写后无任何回读校验即报告成功

    - ID: f_hoste2e_01; verification: static
    - Evidence: run_flash 执行 write-flash 后直接 return cmd（:266-269），main 随即输出 {"flashed": true}（:368）; 同一文件 run_rollback 在回写后执行 verify-flash 并失败即报错（:304-317），两条破坏性路径校验强度不对称; fresh 合并镜像与 preserve-nvs 分段镜像均无刷后分区表复读或 SHA 核对
    - Impact: esptool 返回 0 但镜像部分扇区损坏/错位时脚本仍报成功，后续按新固件状态运行或 preserve 备份语义被误判，故障延迟到真机表现为随机 HID 异常
    - Fix: run_flash 成功执行 write-flash 后对各 segment 执行 verify-flash（或读回相关分区比对 SHA-256），全部通过才返回成功；fresh 合并镜像至少回读 0x0 段校验

- [Medium][85] scripts/firmware_flash.py:163 — 备份直写目标文件且清单非原子落盘，失败即摧毁既有好备份

    - ID: f_hoste2e_02; verification: static
    - Evidence: run_backup 把 esptool read-flash 直接指向调用方 output（:163-177），已有完好备份会被原地截断覆盖; 大小/分区表校验在文件落盘之后才做（:178-182），读失败时留下残缺镜像与旧 .meta.json 组成的假组合; 清单以 write_text 直写非原子方式（:190-193），与本单元 fetch/sync 的 .part+.tmp 原子写纪律不一致
    - Impact: 一次中断的备份会同时毁掉唯一可回滚备份；操作者若在失败后直接 rollback，verify_backup 固然会拒（大小/SHA 不符），但原备份不可恢复
    - Fix: 先读到同目录临时文件并完成大小/分区表/SHA 校验，生成临时清单后一次性原子 replace 镜像与清单；或拒绝覆盖已存在且通过 verify_backup 的备份

- [Medium][88] scripts/firmware_flash.py:147 — esptool 子进程无超时且启动级错误以裸 traceback 逃逸

    - ID: f_hoste2e_03; verification: static
    - Evidence: \_default_runner 用 subprocess.run(cmd, check=False) 无 timeout 参数（:146-149），read-flash/write-flash 可无限挂起; main 只捕获 FlashError（:373-374），esptool 不存在时的 FileNotFoundError、校验中途的 OSError 均成 traceback; 同单元 adb/run_regression/fetch 均有 timeout（30s/120s），唯独固件破坏性操作这条路径没有
    - Impact: 串口设备假死时脚本无限占用终端且设备停留在半刷写中间态；环境缺 esptool 时报错不可诊断
    - Fix: 为 runner 增加按操作时长预算的 timeout（如读全盘 16MiB 按波特率折算数倍余量）并把 TimeoutExpired 转 FlashError；main 增捕 OSError 统一非零退出加可读信息

- [Medium][90] scripts/fetch_asr_models.py:127 — --check 与 install 对 jniLibs 的 .so 仅查存在性不验哈希

    - ID: f_hoste2e_04; verification: static
    - Evidence: 模型与 tokens 在 install（:106-107）与 check_destination（:125-126）均做 SHA-256 复核; ANDROID_SO_FILES 的 install_android_libs 只判 is_file（:118-120），check_destination 同样只判存在（:127-129），脚本 docstring 却宣称 --check 只校验目标文件（:5）; 下载 tar 本身验 SHA（:157）只能保证下载时刻，落盘后被截断/替换/错版的 .so 在打包门禁下静默通过
    - Impact: 损坏或过期的原生库进入 APK，打包门禁放行，真机加载 sherpa-onnx 时才崩溃并误判为运行时问题
    - Fix: 按已验 tar 内容计算并钉死四个 .so 的 SHA-256，在 install_android_libs 解出后与 check_destination 中逐个验哈希，与模型文件同等强度

- [Low][82] scripts/pack_wake_models.py:104 — 下载在哈希校验前无大小上限地整量读入内存/磁盘

    - ID: f_hoste2e_05; verification: static
    - Evidence: pack_wake model_file 用 response.read() 全量入内存后才验 SHA（:104-112），无长度上限; fetch_asr_models download 以 copyfileobj 把响应无界写入 .part，验 SHA 在整文件下载之后（:73-76）; 两处 timeout 只约束单次 socket 操作，不约束总量与总时长，慢速滴灌可无限延长
    - Impact: 被劫持的 CDN/镜像返回超大响应时，先耗尽内存（pack_wake）或磁盘（fetch）才在哈希处拒绝，拒绝理由与真实故障脱节
    - Fix: 为每个钉死文件声明权威大小上限（或按哈希已知长度上界），流式读取计数超限立即中止；大文件分块更新哈希避免整量入内存

- [Medium][90] scripts/hid_client.py:119 — HID_TOKEN 未净化即嵌入 hello 行协议，含空白即可注入额外命令

    - ID: f_hoste2e_06; verification: static
    - Evidence: connect 直接 f"hello {self.token}\\n" 发送（:119），token 非空即放行（:88-90）; 命令路径对换行有专门拦截（:164-165），鉴权路径没有任何空白/换行/长度校验; token 来源含 local.properties 手工编辑行（:16-26），尾随空格或换行字符都会改变 hello 语义，换行可注入第二行协议命令
    - Impact: 本地配置笔误可使鉴权恒失败难以诊断；含换行的恶意/误拷贝 token 可借 hello 通道在固件侧注入任意一行命令
    - Fix: bridge_config 对 token 做无空白且长度合规的校验（如 ^\\S{16,}$），非法直接拒绝启动；发送前再次断言不含 CR/LF/空格

- [Medium][80] scripts/hid_client.py:407 — 令牌可经命令行参数传入，暴露于 ps 与 shell 历史

    - ID: f_hoste2e_07; verification: static
    - Evidence: hid_client 暴露 --token（:407）且 bridge_config 优先取参数（:83-90）; run_regression 同样暴露 --api-token（:431），resolve_api_client 以参数优先于环境变量（:392）; 两脚本均已有不进 argv 的通道（env HID_TOKEN/local.properties、OMNI_BOT_API_TOKEN），参数通道纯属多余暴露面
    - Impact: 同机其他用户可经进程表读取、shell 历史与 CI 命令回显泄漏长期有效的设备/API 令牌
    - Fix: 删除两个 --token/--api-token 参数，仅保留环境变量与本地属性文件；确需临时覆盖时用环境变量一次性注入

- [Medium][78] tests/e2e/run_regression.py:398 — --api-url 允许任意明文 http 远程地址并携带 Bearer 令牌

    - ID: f_hoste2e_08; verification: static
    - Evidence: resolve_api_client 对 --api-url 原样采用（:398-399），无 scheme/host 校验; OpenApiClient 在每个请求放 Authorization: Bearer 头（harness_api.py:119）; 默认路径经 adb forward 到 127.0.0.1（:400-407）本身安全，但一旦用户按提示填局域网 http 地址，令牌全程明文
    - Impact: 误填设备局域网 IP 的 http 地址即可让长期 API 令牌在局域网中可嗅探重放
    - Fix: api_url 只允许 https 或 loopback host（127.0.0.1/localhost），其余拒绝并提示经 adb forward 或 TLS 反代访问

- [Medium][72] scripts/sync_firmware_asset.py:148 — 共享 HID_TOKEN 明文烘焙进随 APK 分发的固件镜像，可被提取复用

    - ID: f_hoste2e_09; verification: static
    - Evidence: ensure_token_baked 明确要求镜像含 token 明文子串否则拒绝同步（:80-82）; sync_asset 把该镜像写为 assets/firmware/firmware.bin 随 APK 发布（:148-152）; read_hid_token 只要求长度≥16 与非占位（:69-76），同一 secrets.h 构建的批次共享同一令牌
    - Impact: 任何拿到 APK 者字符串提取即可得到该批次全部设备的 HID 桥鉴权令牌；APK 一旦外传，固件鉴权边界失效（分发渠道未知，等级待确认）
    - Fix: 改为每设备唯一令牌在产测/配对时注入设备端，APK 内置镜像不含共享明文秘密；若短期不能改，至少把内置资产构建定义与分发范围按秘密文件管理并在文档声明

- [Low][85] tests/e2e/harness_api.py:171 — task_id 与 log_id 未做 URL 编码即拼入请求路径

    - ID: f_hoste2e_10; verification: static
    - Evidence: get_task 以 f"/v1/tasks/{task_id}" 直拼（:170-171），get_runtime_log 同样直拼 log_id（:176-177）; task_id 来自服务端响应由 run_regression 直接采信（run_regression.py:248-249），无格式校验; 含 /、..、? 的标识可改变请求路径与查询串，携带同一 Bearer 访问非预期端点
    - Impact: 被污染的服务端响应或伪造标识可让回归脚本以有效令牌请求错误端点，错误归因困难；本地回环场景风险受限但契约不严
    - Fix: 拼接前用 urllib.parse.quote(..., safe='') 编码，并对服务端返回标识做非空与字符集校验

- [Low][80] tests/e2e/adb_common.py:86 — 设备 shell 字符串构建靠局部引用，keyevent 与文本参数存在未净化拼接

    - ID: f_hoste2e_11; verification: static
    - Evidence: keyevent(code) 直接 f"input keyevent {code}" 不做校验（:85-86），当前仅两个常量调用点（device_adb.py:147,150）; build_testapp_set_text_command 以 shlex.quote 包裹文本（:27-32），但 shlex 对前导连字符的 -n 类文本不加引号，am 参数解析仍可能误判; tap/swipe 有 int 强转（:79-83）为正例，说明本文件防护策略不一致
    - Impact: 后续调用方传入含空格/连字符的值即形成设备 shell 注入或参数误parse；现风险为潜伏面而非现行可达利用
    - Fix: keyevent 用 ^KEYCODE\_[A-Z0-9\_]+$ 或纯数字白名单校验；文本参数强制引用（不依赖 shlex 安全字符集的省略引号行为）

- [Low][82] tests/e2e/adb_common.py:45 — ADB 目标未钉死且二进制兜底为硬编码 Homebrew 路径，缺失时裸抛错

    - ID: f_hoste2e_12; verification: static
    - Evidence: binary 以 shutil.which 或 /opt/homebrew/bin/adb 兜底（:45），serial 取参数或 ANDROID_SERIAL 环境变量且无格式校验（:46），随后拼 -s（:50-53）; run 只捕 TimeoutExpired（:54-57），adb 不存在时 FileNotFoundError 原样上抛; test_testapp 的 main 直接 Adb() 无 serial 参数（test_testapp.py:436），dev_meizu.sh 全程无 -s（scripts/dev_meizu.sh:7,17,26），多设备时靠 adb 报错而非显式选定，单他机设备时默认作用于错误设备
    - Impact: 在非预期设备上安装 APK、重绑无障碍或注入输入；无 adb 环境以 traceback 结束而非可诊断的设备错误
    - Fix: 统一要求显式 serial（或先 adb devices 枚举并在多设备时拒绝执行），校验 serial 字符集；binary 解析失败与子进程启动失败转具名错误类给出安装提示

- [Medium][88] tests/e2e/run_regression.py:286 — DEV_TEST 围栏的补丁核验不全且恢复只覆盖快照键、失败静默吞掉

    - ID: f_hoste2e_13; verification: static
    - Evidence: 切入后仅回读校验 scope_mode（:224-229），execution_limit_mode/max_steps 是否生效不核对; finally 只恢复 original 快照中出现的三个键（:286-290），get_settings 缺键时 DEV_TEST 与回归步数上限留在设备上; 恢复失败仅 logger.warning 后函数照常返回结果（:291-295），无回读确认、无重试、场景结果仍可判 pass
    - Impact: 回归结束后设备停留在 DEV_TEST+20 步上限，用户日常使用被围栏锁死且无明确报错；或反之原设定恢复不完整，安全设置被悄悄改变
    - Fix: 快照时对缺失键补服务端默认值再参与恢复；补丁后三键全部回读核对；恢复后回读比对原快照，不一致以非零状态上报并重试有限次

- [Medium][85] tests/e2e/run_regression.py:281 — 任务急停被二次 get_task 的成功与否门控，清理失败时任务在设备上继续跑

    - ID: f_hoste2e_14; verification: static
    - Evidence: finally 先 get_task 再按状态决定 stop_all（:279-285），get_task 抛错即跳过 stop_all 只记 warning; 已正确创建任务时（task_id 非空）本可无条件 stop_all 急停，代码却把停机与查询成功耦合; 附带契约不一致：ask_user 同时出现在 TERMINAL_STATUSES（:51-69）与 RUNNING_STATUSES（:70）
    - Impact: 轮询或采样中途 API 抖动后，端侧 Agent 可能在无人看守下继续执行动作（虽受 DEV_TEST 围栏限制），回归脚本却已返回并恢复设置
    - Fix: 只要 task_id 已创建就在 finally 无条件尝试 stop_all（与查询结果解耦），双路错误都记录；统一 ask_user 的终态/运行态语义

- [Low][90] tests/e2e/run_regression.py:402 — adb forward 建立后从不回收，设备 API 端口长期暴露在本机回环

    - ID: f_hoste2e_15; verification: static
    - Evidence: resolve_api_client 执行 adb forward tcp:port→tcp:port（:401-407）; 单元内 grep 无任何 forward --remove 或等价回收调用，main 与 run_scenarios 均无清理点
    - Impact: 回归进程结束后转发仍在，后续本机任意进程（持 token 时）可直达设备开放 API；端口被占使下轮回归 forward 失败而误判设备故障
    - Fix: 在 resolve 后登记 forward 所有权，main/run 结束路径（含异常）以 adb forward --remove 回收，并对既有同端口转发先探测复用或清理

- [Medium][85] tests/e2e/run_regression.py:357 — 单场景异常白名单过窄，非 UTF-8 响应等 ValueError 直接掀翻整轮回归

    - ID: f_hoste2e_16; verification: static
    - Evidence: harness_api 对响应体严格 decode('utf-8')（harness_api.py:131），UnicodeDecodeError 不在 HarnessApiError 的捕获名单（:129-145）内; parse_runtime_log 对 step/stuck_count 做 int() 强转（harness_api.py:64,83）同样可抛 ValueError/TypeError; run_scenarios 只捕 HarnessApiError/DeviceError/OSError/TimeoutExpired（:357），其余异常使剩余场景不跑、结构化汇总丢失；单场景的 finally 恢复虽执行，整轮结果不可见
    - Impact: 设备/API 一次畸形响应即整轮回归崩溃且无汇总文件，与本文件'把故障转成可诊断场景结果'的设计（common_fault_message）相悖
    - Fix: \_request 解码用 errors='replace' 或把 UnicodeDecodeError 转 HarnessApiError；run_scenarios 单场景层捕获 Exception（排除 KeyboardInterrupt）记为 error 结果继续后续场景

- [Medium][78] scripts/hid_client.py:353 — 相对指针异常清理的 release 绕过 in_mode 路径保护且吞掉失败

    - ID: f_hoste2e_17; verification: static
    - Evidence: 正常 pointer 命令全部经 \_send_pointer 走 in_mode\<guarded_mode>（:268-271，对应 press/move/release 见 :369-394）; \_cleanup_held_on_error 唯一例外用 bridge.send('release') 裸发（:350-355），且失败静默 pass; 路径保护的存在意义就是拒绝在路径切换后于错误通道执行动作，清理路径恰恰最可能遭遇切换
    - Impact: 出错清理时 release 可能被路径守卫按裸命令在错误路径执行或被拒，指针保持按下，后续手势叠加在未释放状态上；失败又被吞掉无从诊断
    - Fix: 清理改走 \_send_pointer('release')；清理失败至少 warning 记录并保留原始异常链，不静默吞掉

- [Medium][85] scripts/hid_client.py:156 — HID 接收侧 readline 无界且状态行跳过可无限循环，协议错误后不重置连接

    - ID: f_hoste2e_18; verification: static
    - Evidence: \_readline 用无长度上限的 readline 并整行解码（:154-161），而发送侧对请求行同时有 512 字节上限（:31,:167-171），收发不对称; send 循环对 status/warn 行无限 continue（:179-190），socket timeout 按单次 recv 计、无总时限与跳过次数上限; 意外回复/err 时抛 BridgeError 但不关连接（:185-190），下一次 send 继续在失步流上读旧行；连接失败路径的 \_close_quietly（:123-134）在协议错误时不用
    - Impact: 有缺陷或被冒充的桥端可用无换行长行与 status 洪流在数秒内耗尽内存或无限占用客户端；失步后后续命令匹配到陈旧回复，误判为可继续执行
    - Fix: 读行改为有上限的 readline（超限即断开），给 status/warn 跳过设总次数/总时长上限；任何协议错误后关闭连接使下次 send 走 connect 重建

- [Low][82] scripts/hid_client.py:274 — NaN 坐标在相对路径被静默钳为满量程、绝对路径抛错，校验不一致

    - ID: f_hoste2e_19; verification: static
    - Evidence: \_clamp_norm 对 NaN 的 max(0.0,min(1000.0,nan)) 实际返回 1000.0（Python 浮点比较语义），NaN 目标被送到右下角而非被拒; 同一文件 axis() 对 NaN 调 round 直接 ValueError（:93-94），tap 入口 type=float 亦允许 CLI 输入 nan/inf 字面量; parse_screen_size 对尺寸做了正数校验（:221-229），坐标路径独缺有限性校验
    - Impact: 上游计算出 NaN（如除零污染）时相对手势会真实点向屏幕边角，绝对手势则崩溃，两条路径故障表现与可诊断性不一致
    - Fix: axis 与 \_clamp_norm 统一先验 math.isfinite，NaN/inf 直接抛 BridgeError

- [Low][85] tests/e2e/flow_benchmark.py:179 — 验证图解析层无模式校验，畸形图或静默误判或裸抛错

    - ID: f_hoste2e_20; verification: static
    - Evidence: ConditionMatch.from_dict 直接对 controls_all 等做 (str(a),str(b)) 解包（:184-185），元素为字符串时会按字符拆分静默生成错误条件; FlowNode.from_dict 强依赖 data['id']（:235），load 失败为 KeyError/TypeError 而非结构化诊断；run_regression 在 main 中加载图文件无捕获（run_regression.py:450-452）; evaluate_flow_graph 用 node_map 字典收节点（:290），重复 id 后者静默覆盖前者；未知 deps 无前置校验
    - Impact: 自定义图文件笔误时可能以错误判据 PASS（假绿）或整轮 traceback；开发者难以区分图错误与模型回归失败
    - Fix: 在 load_verification_graph 一次校验类型、必填字段、重复/未知节点、pairs 元素形状，错误以带路径的 ValueError 抛出，main 捕获后非零退出且不触碰设备

- [Low][88] scripts/firmware_flash.py:263 — flash_size 参数与命令中硬编码 16MB 不一致

    - ID: f_hoste2e_21; verification: static
    - Evidence: run_flash/run_rollback 接受 flash_size 并用它校验备份（:205,:277,215,282）; 两处 write-flash 命令均硬编码 --flash-size 16MB（:263-264,:298-299），无视参数; CLI 未暴露 --flash-size，库调用传非默认尺寸时校验口径与刷写口径分离
    - Impact: 以库方式对其他容量板型调用时得到错误刷写参数或在校验阶段误拒；现 CLI 路径因默认 16MiB 恰好掩盖
    - Fix: 按 flash_size 折算生成 --flash-size 传参（如 16MB），或收紧函数只认 DEFAULT_FLASH_SIZE 并在不一致时拒绝

- [Low][80] scripts/pack_wake_models.py:148 — srmodels.bin 与 merged 镜像两次落盘无事务一致性，半途中断即双产物分叉

    - ID: f_hoste2e_22; verification: static
    - Evidence: install 先 atomic_write srmodels.bin 再回填 merged（:147-149），两步之间崩溃即留新分段产物+旧合并镜像; 下游 firmware_flash 的 fresh 用 merged、preserve-nvs 用 srmodels.bin 分段（firmware_flash.py:224-235），分叉后两种模式烧入不同唤醒模型且无一致性自检; sync_firmware_asset 的固件+清单双写有 --check 门禁兜底，本路径无同类复核
    - Impact: 中断后构建目录看似成功推进，实际两条刷写路径行为不一致，唤醒模型版本漂移难以追溯
    - Fix: 两文件都先写临时副本再以合并镜像最后原子替换（或提供 verify 模式比对 srmodels 区段与 merged 对应区间），中断后重跑 install 修复为幂等单一真相源

- [Low][85] scripts/hid_client.py:404 — 模块级文档缺失且 CLI 描述沿用过期项目名

    - ID: f_hoste2e_23; verification: static
    - Evidence: 文件首行后直接导入，无模块 docstring（:1-13），token 来源、明文 hello、路径保护的本地约定只能从函数注释拼凑; CLI 描述仍为 'AI Fei ESP32 HID bridge client'（:404），与仓库现名无关的遗留称呼; 同单元 fetch/sync 均有完整模块 docstring 说明校验纪律与退出码（fetch_asr_models.py:2-6、sync_firmware_asset.py:2-8），本文件明显落后
    - Impact: 新接手者无法从脚本入口得知鉴权与网络暴露假设，容易把 --token/明文通道按字面使用而放大 f_hoste2e_06/07 的风险
    - Fix: 补模块 docstring：配置来源、线协议与长度约束、明文通道适用范围；更新 CLI 描述为当前项目名

## views

```json
{
  "security": {
    "status": "completed",
    "reviewer": "subagent_local_host_e2e"
  },
  "correctness": {
    "status": "completed",
    "reviewer": "subagent_local_host_e2e"
  },
  "contracts": {
    "status": "completed",
    "reviewer": "subagent_local_host_e2e"
  },
  "performance": {
    "status": "completed",
    "reviewer": "subagent_local_host_e2e"
  },
  "design": {
    "status": "completed",
    "reviewer": "subagent_local_host_e2e"
  },
  "robustness": {
    "status": "completed",
    "reviewer": "subagent_local_host_e2e"
  },
  "tests": {
    "status": "completed",
    "reviewer": "subagent_local_host_e2e"
  },
  "documentation": {
    "status": "completed",
    "reviewer": "subagent_local_host_e2e"
  }
}
```

## files_reviewed

```json
[
  "pytest.ini",
  "scripts/dev_meizu.sh",
  "scripts/fetch_asr_models.py",
  "scripts/firmware_flash.py",
  "scripts/hid_client.py",
  "scripts/pack_wake_models.py",
  "scripts/sync_firmware_asset.py",
  "tests/conftest.py",
  "tests/e2e/adb_common.py",
  "tests/e2e/device_adb.py",
  "tests/e2e/flow_benchmark.py",
  "tests/e2e/flow_kpis.py",
  "tests/e2e/harness_api.py",
  "tests/e2e/run_regression.py",
  "tests/e2e/test_testapp.py"
]
```
