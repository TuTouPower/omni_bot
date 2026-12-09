# 全仓汇总（repository_summary）— omni_bot intensive review

范围：全仓 `main@dc722c478b5054cd2e1f12d379531c6c87c6e893`，1069 个文本目标、160004 行。证据入口为各单元 `bundle_local_<unit>.md` 与 `_meta/local_<unit>.json`；本汇总只做全仓认识，不替代单元证据。矛盾事实保留原样，不擅自统一。

基线变化披露：初盘基线为 `252750f`（1067 文件）；审阅期间外部提交 `dc722c4` 新增 t0143 任务的 2 个文档文件，聚合校验拦截后已重新盘点至 `dc722c4`（1069 文件），受影响的 `docs_tasks_late` 单元由原审阅者补审增量文件，其余 19 单元文件集与内容未变。此变化已在 synthesis.json limitations 中记录，不静默更换基线。

## 1. 目标、范围、约束与未知前提

已核对的产品目标（声明与实现大体一致）：

- Android 11+ 随身语音 AI 手机助手：ESP32-S3 合一固件（带麦板载唤醒/蓝牙语音回传，或无麦单板经手机短时开麦）以纯指针 HID 执行触控，手机 App 独立完成看屏决策、加密本地记忆、离线 ASR/TTS；Mac 仅开发调试与回归（`README.md:3`、`docs/blueprint/architecture.md` 分层表）。
- 硬约束经多单元核对成立：不声明无障碍手势能力（配置无 `canPerformGestures`、service 单元 grep 无手势注入，`bundle_local_service_capture_observer.md` dependencies）、固件不注册实体键盘（`status.keyboard=false`、type/key 恒拒绝，firmware 单元）、不顶掉软键盘、风险拦截锁屏底线不可关、DEV_TEST 围栏与风险开关独立。

未知前提（影响评级，未虚构结论）：

- 分发形态未知：个人侧载单机还是对外发布。release 签名/minify（f_appbuild_05）、HID_TOKEN 烘焙进 APK 内置固件（f_hoste2e_09）、明文 API 暴露面（f_api_02）等严重度随分发形态变化；决策文档 `docs/blueprint/decisions/20261209_open_api_listen_surface.md` 已记录 0.0.0.0 明文残余风险，属已接受取舍与缺陷的边界需用户裁决。
- 远端可见性未联网确认：仓含 MIT LICENSE 与 GitHub 远端，文档与历史存档按公开仓口径评估隐私（f_docscurrent_05、f_docstasks_l_01），若为私有仓严重度下降但不消失。
- ASR 接麦状态双口径：README 称 INMP441 声学验收待补（f_docstasks_l_08），handoff 称外设麦克风离线识别已真机完成（`docs/handoff.md:12`）；docs_current 单元指出两者可能分别指声学唤醒触发率与按键/控制触发录音转写，本汇总不判定，列为全局待精查问题。
- 本轮纯静态审阅：未构建、未跑测试、未连真机；全部 finding 的 verification 为 static/suspected，运行事实未验证。

## 2. 组件职责、依赖、信任边界

```text
物理触发(NFC/USB/BOOT键/网页深链) ──→ 手机 App (take-screen)
                                        ├─ 无障碍观察: 窗口树/按需截图 → 结构化索引(@编号) + 截图
                                        ├─ 决策: LocalAgentRuntime → VLM(远端多模态 HTTP) → ActionParser
                                        ├─ 护栏: RiskGuard/ActionGuardrailState/AvoidGuard/FinishVerifier
                                        ├─ 执行: PeripheralActuator → PointerExecutor → BLE/USB HID → ESP32 → 触控
                                        ├─ 文字: TextInputRouter 四级免键盘路由(节点直填/IME直交/剪贴板粘贴/软键盘点击)
                                        ├─ 语音: BLE ADPCM/手机麦 PCM → 离线 Paraformer ASR；离线 TTS + 半双工静音
                                        ├─ 存储: AES-GCM 加密快照(Keystore) / 口令备份(PBKDF2) / 运行日志+截图(明文私有目录)
                                        └─ 开放 API: 本机 HTTP + Bearer(默认关) → 任务/原子/设置/日志面
ESP32-S3 固件: 三路径 HID(usb_abs/ble_abs/ble_rel) + 配对窗口单 owner + hello token + WakeNet/音频 + 双槽 OTA
Mac 主机侧: 构建/烧录/模型拉取脚本 + e2e 回归(经开放 API) + tests/unit 主机探针
testapp: 确定性回归靶场(com.aiou.testapp, debug 广播通道)
模板工具链 .repo_template: task 六态机/同步迁移/hooks/看板(开发机侧, 非交付运行面)
```

- 信任边界 1（物理→软件）：设计意图为物理配件（NFC/USB 实物、实体键）拉起；实现把 `aiou://wake` 的 VIEW+BROWSABLE 深链与 NFC/USB 同等对待（unit service/ui_main/app_build 三源同报），任意网页/应用均可无交互触发自动待命、条件满足时拉起手机麦收音。BootRecoveryReceiver exported=true 无权限门可被显式广播伪造触发。物理证据边界实际不存在，见跨包冲突 3.1。
- 信任边界 2（本机→局域网）：开放 API 明文 HTTP 绑 0.0.0.0（决策已记录）、全局 `usesCleartextTraffic=true`（f_appbuild_03）与允许 http:// VLM 端点（f_agent_host_vlm_06）使 Bearer、API Key、截图与任务内容在多条通道上可明文出网；急停尚受限流/慢速滴灌挤占（f_api_03、f_api_05），安全动作的可达性弱于普通请求。
- 信任边界 3（已配对端→固件）：BLE 层单 owner + 180s 配对窗口（首个 Just-Works bonded 设备即永久 owner，无带外确认，f_firmware_02），控制层 hello 共享口令；Wi-Fi debug 可用空/占位口令（f_firmware_01），而该口令明文烘焙进随 APK 分发的固件镜像（f_hoste2e_09），口令的保密性依赖分发形态。
- 信任边界 4（模型输出→执行）：VLM 输出经 ActionParser 与护栏后执行，但多条路径绕过或弱化护栏（见 3.2），模型误判/提示注入的后果不止于单个动作。
- 信任边界 5（同机应用→testapp/debug）：testapp 调试广播仅校验 FLAG_DEBUGGABLE、无调用方鉴权（f_testapp_01），任意同机应用可注入文本/转储 UI；debug BleHidDebugReceiver 命令面含任意 GATT 透传与改配置（f_appbuild_06，仅 debug 变体）。

已核对的正面事实（与缺陷并存，保留）：无障碍禁手势约束真实成立；固件 path_guard/in_mode、512B 帧限、断连释放输入齐全；加密快照原子写+回读自检、备份回读验证；API 审计不写 Token/请求体、常量时间比对 Token；ROUTE_SPECS 单一路由来源；task 引擎损坏 fail-closed、提交事务三态判定 unknown 不自动回滚。这些为蓝图声明与源码的一致部分。

## 3. 数据权威、重要契约、关键取舍与跨包冲突

数据与状态权威：

- 手机端：设置/密钥/历史/偏好以单个 AES-GCM 快照为权威（Keystore 设备密钥；口令备份与之解耦），任务历史按条数/天数裁剪；运行日志与逐步截图为明文私有目录留存、合并配额滚动（规格明示含风险画面原样，见冲突 3.4）。
- 固件端：NVS 保存 owner 与唤醒词选择为权威；运行态以 hello 会话 + 单 peer/单 client 为准。
- 开发侧：task 状态权威在 `progress.md` front matter，执行身份权威在 ledger exact attempt；模板同步以单 FileTransaction + manifest/state 为准。

跨包冲突（保留双方事实）：

- 3.1 唤醒入口强度：蓝图/README 表述为 NFC/USB 物理拉起才自动待命；清单与路由实现使任意 VIEW 深链同权（f_appbuild_02、f_service_14、f_ui_main_06 三源一致）。物理触发前提在实现层被网页链接替代。
- 3.2 风险拦截“硬门禁”定位 vs 多路径 fail-open：蓝图称端侧硬护栏；但原子动作在无障碍服务为空时跳过全部护栏（f_agent_host_vlm_02）、坐标 Tap/语义 Swipe 绕过风险文本门禁（f_agent_decision_loop_01, High）、远程设置可把 DEV_TEST 切回 DAILY 自行解除围栏（f_api_01, High）、管理类写接口不入执行闸门（f_api_06）、IME 直交恒报成功（f_bridge_02）、密码掩码非空即判提交成功（f_bridge_04）。即风险面在多处是建议性而非硬性，与锁屏底线“不可关”的定位不一致。
- 3.3 诚实回执 vs 假成功：设计以回读三态与 verified 为核心卖点；但空文本清空可谎报 verified（f_bridge_05）、禁用工具仅靠提示词裁剪执行端无校验（f_agent_decision_loop_07）、同链 Finish 可放行终态核对（f_agent_decision_loop_03）。回执可信度在边缘路径上低于主路径。
- 3.4 脱敏口径不一：文本观察面密码节点脱敏（\*\*\*），但同场景截图仍整屏捕获送远端模型（f_service_05）、运行日志含风险画面明文留存（规格声明）且其 `filesDir` 未被备份提取规则排除（f_agent_host_vlm_01 与 f_appbuild_04 同根因两源）。脱敏只覆盖文本面，不覆盖图像面与备份域。
- 3.5 VLM 模板口径漂移：现行 blueprint/spec 引用 t0131 的 DeepSeek+自定义两类口径（f_docstasks_l_02），代码已新增 OpenCodeGo 预设（f_agent_host_vlm_16）。模板数量以何为准，文档与代码不一致。
- 3.6 受控 Git 环境单源声明 vs 实现：模板单元称 `_id_scan/md_format/repo_cleanup/repo_state` 统一复用 `controlled_git_env`；但中央封装 `git_ops._git/_git_bytes` 未使用它（f_taskops_01, High），export_template 亦未纳入（f_templatemisc_09）。单源目标未达成，宿主 `GIT_*` 可直达全部 git 操作。
- 3.7 回归收口承诺 vs 实现：README 称回归结束/超时/中断必急停并恢复原模式与上限；实现中急停被二次 get_task 成功门控（f_hoste2e_14）、DEV_TEST 恢复只覆盖快照键且失败静默（f_hoste2e_13）、adb forward 建后不回收（f_hoste2e_15）。设备可能残留运行任务或错误作用域。
- 3.8 文档时效：handoff 自称当前快照但 head_commit 落后主干（f_docscurrent_01）；规格唤醒词示例与单板形态过时（f_docscurrent_04）；既往 review 125 条链接失效（f_docscurrent_02）、review 页头三位数死链 108 文件（f_docstasks_e_01）、历史路径引用 211 个已不存在（f_docstasks_e_06）。现行架构文档对 HID/无手势等核心契约的描述经核对基本准确，漂移集中于入口、状态与历史引用层。

取舍（设计意图与成本并存）：

- 全量重建式实现贯穿多层（每步多解全量加密快照 f_agent_host_vlm_10、onResume 同步解密 f_ui_main_05、聊天全量重建 f_ui_main_04、超配额每步全扫日志 f_agent_host_vlm_05、load_task 全量扫描 f_tasklifecycle_06、索引 O(n²) f_service_12）：正确性优先、状态简单，成本随历史/任务数线性膨胀。
- 单任务互斥在任务/原子层有闸门，但管理面与设置面未统一入闸（f_api_06、f_ui_settings_06 恢复后旧配置残留可覆盖），全局单写者假设只在执行面成立。
- 主机探针双套桩并存且语义漂移（f_hostunit_03、f_hostunit_04）、OTA 桩放行越界写（f_hostunit_08）、多处测试假绿/空过（f_hostunit_02、f_hostunit_06、f_testapp_06、f_ui_main_10）：主机侧“绿”对真机固件语义的保证弱于其表面强度。

## 4. 局部 findings 的系统影响

总量：210 条（Critical 0、High 5、Medium 89、Low 115、Info 1）。High 分布：f_agent_decision_loop_01（护栏绕过）、f_api_01（围栏自解除）、f_ui_settings_01（解绑无确认重开配对窗）、f_taskops_01（GIT\_\* 注入面）、f_hoste2e_01（刷写无回读）。注：High 计数含主会话规范化后的大小写；各条最终严重度以证伪阶段对 Critical/High 的独立复核为准。

系统性主题（跨单元同根因，语义合并，来源保留）：

1. 入口无来源证明：VIEW 深链（3 源）、BootReceiver 伪造广播、USB 仅 VID 过滤（f_appbuild_07）、testapp 深链只按 host 分发（f_testapp_02）。物理配件的存在证明在软件层被 URL/广播替代。
2. 密钥与敏感内容多通道外泄/残留：明文 HTTP×3 通道（API/VLM/全局 cleartext）、剪贴板残留×3（粘贴文本 f_bridge_03、Token 复制 f_ui_settings_03、摘要明文 f_ui_main_07）、Token 明文可见（f_ui_settings_02）、备份域含截图（2 源）、HID_TOKEN CLI 参数与行注入与烘焙（f_hoste2e_06/07/09）、handoff 与历史存档含内网/设备标识（f_docscurrent_05、f_docstasks_l_01、f_docstasks_e_04）。
3. 安全动作可达性差于普通动作：急停受限流（f_api_05）、被慢速滴灌饿死（f_api_03）、硬停串行等待回调才释放 HID（f_agent_decision_loop_08）、取帧截止不约束在途截图（f_service_11）。急停语义在多个子系统未闭环。
4. 并发/生命周期单例假设不一致：胶囊 destroy 泄漏（f_service_01）、截图无串行化（f_service_03）、原子 gate 共用 owner（f_api_10）、finish 锁域与 drop/edit 不一致（f_tasklifecycle_05）、设置探测与编辑/删除并发写表（f_ui_settings_10）、语音代际竞态（f_voice_06）、GATT 超时重发非幂等动作（f_bridge_01）。任务级单写者约束未贯穿到管理面与生命周期面。
5. 测试可信度缺口集中于边界替身：双桩漂移、清单缺失空过、NDEBUG 恒真、截图无像素断言、HardStopTest 全局污染（f_agent_decision_loop_09）、cap 胶囊零覆盖（f_service_13）。核心路径（协议/OTA/烧录）有主机探针，但部分断言强度不足以支撑“绿即对”。
6. 开发机模板工具链风险独立成域：GIT\_\* 直达（High）、journal 驱动回滚（f_taskops_02）、manifest 软链覆盖仓外（f_templatesync_01）、cleanup 免凭证删除（f_templatemisc_01）。影响面为开发者工作站与仓完整性，非交付 App；且 `.repo_template` 按约定仅模板演进时修改，修复通道与消费仓本地修复不同。

正面系统性质（有证据）：无手势硬件执行闭环成立；端侧加密快照与备份回读验证成立；API 鉴权/审计/限流的基本面成立（缺陷在暴露面与急停可达性）；task 引擎 fail-closed 与事务三态成立（缺陷在锁域与校验缺口）。

## 5. 覆盖限制与待核实线索

- 全程静态：210 条均为源码证据，未运行构建/测试/真机复现；Robolectric/主机探针结论以阅读其代码为准。
- 盘点排除：本轮 OUTDIR 自身；`.agents/skills`、`.claude/skills` 目录符号链接（目标内容经 `.repo_template/skills/` 审阅，链接本身的解析行为未单列）；二进制对象（png/jpg/wav/mp4、`gradle-wrapper.jar`、JNI `.so`、模型资产）按 bundle 规则排除、仅核对存在性与引用。
- 历史 task 两单元（550 文件）为脚本逐文件核对（类型/front matter/状态/AC/敏感模式/引用存在性）加近期任务语义抽样，非逐字通读；图中敏感扫描为正则模式，不能排除编码/拆分形态秘密，亦未做 git 历史全量扫描。
- 主会话机械修正：16 个单元共 167 条 finding 的 severity 大小写由小写改为契约形式（High/Medium/Low），语义与评级未改；`app_build_manifest_debug` 的 tests 视角 reason 由原审阅者补写。
- 待核实线索（建议全局精查）：语音 f_voice_04 滞留时长量级、f_api_04 duration_ms 在固件绝对模式是否钳制、HOGP 就绪双定义在真机时序窗口、INMP441 双口径（见 §1）、allowBackup 与 dataExtractionRules 在 targetSdk35 的确切生效范围（f_agent_host_vlm_01/f_appbuild_04）、HID_TOKEN 分发形态对 f_hoste2e_09 与 f_firmware_01 的评级影响、GitHub 远端可见性对文档隐私类 finding（f_docscurrent_05、f_docstasks_l_01）的评级影响。

## 6. 不确定项处置

各单元 uncertainties 共 120 条，未在本汇总以新证据处置者自动传播为最终限制（coverage.json）。主会话以跨单元证据处置 2 条，见 synthesis.json 的 uncertainty_resolutions：

- `service_capture_observer:1`（WakeIntent 上游处理强度）：清单与 MainActivity 单元证据闭合——VIEW 深链可达自动待命，见 f_appbuild_02/f_ui_main_06/f_service_14。
- `ui_settings_readiness:2`（StandaloneStandbyUiTest 覆盖归属）：review_plan 已将其列入 ui_main_chat 单元，归属明确。

## Local uncertainty resolutions

```json
{
  "service_capture_observer:1": {
    "reason": "跨单元证据闭合：清单单元与 UI 单元均确认 MainActivity 的 VIEW+BROWSABLE aiou://wake 深链与 NFC/USB 同等进入 handleWakeIntent 自动待命路径，处理强度已由上游证据回答",
    "evidence": [
      "src/app/src/main/AndroidManifest.xml:54",
      "bundle_local_app_build_manifest_debug.md:f_appbuild_02",
      "bundle_local_ui_main_chat.md:f_ui_main_06"
    ]
  },
  "ui_settings_readiness:2": {
    "reason": "review_plan.json 已将 StandaloneStandbyUiTest.kt 列入 ui_main_chat 单元 files，覆盖归属明确，无需在本单元重复计数",
    "evidence": [
      "docs/reviews/review_20261209_231201/_meta/review_plan.json:ui_main_chat",
      "src/app/src/test/java/com/aiou/agent/ui/StandaloneStandbyUiTest.kt"
    ]
  }
}
```
