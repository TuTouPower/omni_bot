# bundle_local_ui_settings_readiness

## responsibilities

- AgentSettingsActivity 分组设置主页（运行守护/ESP32 外设/模型与执行/外观与数据）与 12 张底部面板：连接配对、指针策略、收音源、OTA、模型密钥、执行上限、运行模式、待命体检、运行日志、开放API与风险拦截、备份、硬急停
- VLM 多配置增删改、模板预设回填、连接与多模态探测通过后才落盘、激活切换与删除回退
- HID Token 填写与外设连接/解绑、工作唤醒词子页面渲染与切换、蓝牙指针策略绑定
- 四灯就绪体检：ReadinessCollector 采集->ReadinessDiagnostics.evaluate 纯诊断（异常置顶排序、首次阻断项）->四灯/清单渲染与一键修复分发
- 加密存储读写：LocalAgentStore 整表快照经 AndroidKeystoreSecretStore AES-GCM 落盘，口令备份导出回读验证与恢复替换，运行日志配额/清除/导出 ZIP
- 主题三段切换、硬急停入口、后台待命开关与电池无限制引导

## interfaces

- 入口契约 EXTRA_FOCUS_SECTION（vlm/peripheral/standby/backup）经 routeInitialFocusSection 开面板并聚焦控件，SettingsSheetKind 枚举与 include_settings_sheets 面板一一对应
- 内部可测面：secretStoreFactory/vlmTesterFactory 静态工厂、bindBlePointerPolicy、applyOpenApiToggle/applyRiskGuardToggle、importOtaFirmware、open/closeSheet、open/closeWakeWordsSubpage
- 诊断契约：ReadinessInput 纯输入->CheckupReport（lights/items/allReady/firstBlockerForLaunch），QuickFixAction 枚举由主页与设置页两处分发器消费
- SettingsUiBuilder 行构建契约（chevron/switch/wake页/VLM列表，TAG 常量为测试定位锚）与 WakeWordLabels 协议ID->展示名映射

## dependencies

- AgentConfig/VlmProfile/VlmTemplate 与 LocalAgentStore（agent_config.kt/local_agent_store.kt）、SecretStore/AndroidKeystoreSecretStore 与 AgentBackup PBKDF2+AES-GCM（agent_backup.kt，上游单元）
- StandaloneAgentHost：外设连接/解绑/唤醒词/收音源同步/OTA 状态机/硬急停/记录与运行日志门面
- OpenApiServiceHost/OpenApiEndpoints、RuntimeLogStore、BlePointerPreferenceStore、ThemePreferences（上游）
- ReadinessCollector 依赖 AccessibilitySelfHeal 快照、SharingState、BluetoothAdapter bondedDevices、ApkAsrAssetProvider 状态、OfflineTtsEngine（经 TtsHealthProbe 包装）；fix 分发依赖 MainActivity 的 ttsProbeFactory 与多套系统设置 Intent 构造器
- SeamlessRecoveryCoordinator 电池豁免 Intent、VoiceRoutingPolicy 收音路由单一事实来源

## flows

- onCreate：ThemePreferences.applySaved->loadSnapshot 快照（失败置 storeReadable=false 并禁用 btnSaveConfig）->回填各输入->collect 三路状态流重绘分组与OTA/外设
- 显式保存（设置/执行上限/日志配额）走校验->Dispatchers.IO saveConfig->成功渲染/关面板；快捷偏好（模式/播报/HID Token/收音源/风险拦截）即时改内存异步落盘，各路径回滚策略不一致
- VLM：编辑器读字段（Key 不 trim）->IO 探测（Call 登记取消+generation 防迟到）->通过才 upsert 落盘并关编辑器
- 开放API：开关变更->saveOpenApiConfig 同步落盘->OpenApiServiceHost.sync/stop->重绘端点与Token（字段明文回填）；关闭风险拦截经两步确认对话框
- 体检：collect+evaluate 在分组摘要与待命面板双处计算，修复按钮经设置页 when 分发到系统设置/权限页/子面板
- 备份：SAF Create/OpenDocument->口令对话框（CharArray 拷贝+用后清零）->IO seal/open 并回读验证->恢复替换后 hardStop+disconnect 再 recreate

## constraints

- LocalAgentStore.update 以整份 AgentConfig 替换持久化配置（记录/记忆按当前盘面保留），任何入口用过期 currentConfig 保存都会冲回其余字段
- validationError 以 VLM 合法性为前置：无模型时主保存与快捷落盘均被卡；另有步数/时长/短边/配额/端口/Token 长度等范围常量，备份口令>=12 且备份\<=16MB
- 风险拦截默认开、关闭须显式确认，开放API默认关、开启自动生成 Token；锁屏与硬急停为不可关底线（文案与对话框一致）
- 状态流在 STARTED 生命周期收集，分组摘要对每次发射全量重建；就绪采集字段须在 Collector 内逐项显式填充的前提下 ReadinessInput 默认值才安全
- 运行日志与逐步截图按配置配额留在私有目录且明文保留（含风险画面原样留存，界面文本 903 行已如实披露），导出 ZIP 不加密

## decisions

- 关闭风险拦截经 AlertDialog 二次确认且取消/取消对话框均回滚开关（913-925 行），落盘失败回滚已保存值（933-943 行），为本单元危险操作确认的样板实现
- VLM 配置未通过多模态探测禁止保存（probeEditorProfile saveOnPass 语义），探测取消经 probeCall 登记+AtomicBoolean 竞态窗与 generation 双重防护
- 收音源切换以 lastSavedMode 为回滚目标且失败后补同步固件字节（1746-1784 行），为主页同类设置的标杆处理
- 备份导出写盘后立即 readBackup 回读 verifyBackup 才提示成功（1829-1832 行）；恢复先解密解码后 persist 整体替换，未通过口令不改盘面
- 风险拦截状态文案与 tvOpenApiStatus 分栏显示、重绘不覆盖操作反馈（842-871 行），并有专用测试守住该不变量

## evidence

- 设置读写以 LocalAgentStore 整表加密快照为唯一盘面，persist 做编码往返+写后读回双校验（local_agent_store.kt:92-97），口令字段 hidToken/vlmKey/backup口令均 textPassword+saveEnabled=false+禁自动填充（include_settings_sheets.xml:67-71,488-492; AgentSettingsActivity.kt:1794-1797）
- 危险确认已覆盖关风险拦截（907 行）、清记录/清日志（1480/1524 行）、轮换 Token（980 行）；解绑外设（546 行）与删模型（1442 行）无确认形成同类不一致
- readiness 纯诊断与测试中 evaluate 的排序/配对窗/无麦分支经 ReadinessCheckupTest 大量覆盖，但设置页分发器与主页 executeQuickFix 语义分叉（1656-1700 对 MainActivity.kt:822-882）
- VLM/备份/运行日志/OTA 的 UI 测试以 Robolectric 真实 Activity+真实 LocalAgentStore+边界替身（tester/transport/SAF流）验证持久化结果（如 MultiVlmSettingsUiTest:147-208、agent_backup_ui_test:60-73、runtime_log_settings_ui_test:86-105），可信度高

## uncertainties

- 静态审阅未构建/未运行测试、未真机复现：VLM 探测与删除并发、恢复断开失败等竞态结论基于代码时序推断，触发窗口需设备验证
- 剪贴板敏感标记与 Token 字段在无障碍树/系统预览中的实际暴露程度依赖 Android 版本与 OEM 实现，未在 API 33+ 真机核对
- 跨单元测试 StandaloneStandbyUiTest（不在本单元清单）覆盖设置页待命/解绑/硬急停，已抽读其片段但未执行，合成时注意与本单元 WakeAutoStandbyTest 的覆盖归属区分
- Token 展示字段是刻意易用性设计还是遗漏，无单元内规格明文（spec 未纳入本单元 files），按凭据最小暴露原则报出
- Collector 每渲染 assets.list/bondedDevices 的实际开销与 fsync 卡顿量级依赖设备存储状态，静态仅确认调用频次与主线程位置
- 未做 git blame/历史归因，各 finding 为现行代码状态问题，不区分引入提交

## Findings

- [High][90] src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:546 — 解除外设绑定无确认弹窗，成功后重开 3 分钟配对窗

    - ID: f_ui_settings_01; verification: static
    - Evidence: btnUnpairPeripheral 点击处理 546-565 行直接 lifecycleScope.launch 调用 StandaloneAgentHost.unpairPeripheral()，全程无 AlertDialog 确认; 对照同页危险操作均有确认：关闭风险拦截 907-926 行、清空记录 1480-1494 行、重新生成 Token 979-995 行; 上游 standalone_agent_host.kt:1250-1257 unpair 成功后写入 pairingWindowOpen=true、pairingWindowRemainingSec=180
    - Impact: 误触即断开已绑定外设并向 BLE 范围内设备开放 3 分钟配对窗，恢复需重新配对；配对窗期间存在被近场设备抢绑的风险
    - Fix: 增加确认对话框说明后果（解绑+重开配对窗、需重新配对），确认后才调用 unpairPeripheral；删除模型配置（1442 行）与固件升级启动建议同等确认

- [Medium][90] src/app/src/main/res/layout/include_settings_sheets.xml:1099 — 开放 API Token 明文可见且字段不可回写

    - ID: f_ui_settings_02; verification: static
    - Evidence: etApiToken inputType=textVisiblePassword（1099 行），而 HID Token（68 行）与 VLM Key（489 行）均为 textPassword; AgentSettingsActivity.kt:854 renderOpenApiSheet 每次重绘 token.setText(currentConfig.apiToken) 明文回填；全仓生产代码中 etApiToken 仅此处 setText、无任何读取回写点，复制/轮换均使用 currentConfig.apiToken（967-995 行）
    - Impact: Bearer Token 常驻明文于肩窥、录屏/截图与无障碍树可见范围，该 Token 本身即外部 Agent 控制面凭据；可编辑却不生效还会误导用户以为已改 Token
    - Fix: 改 textPassword 掩码，只读展示，点击显示/复制时才明文呈现，移除不可回写的 Token 输入框或明确只读

- [Medium][85] src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:975 — API Token 复制到剪贴板无敏感标记且不自动清除

    - ID: f_ui_settings_03; verification: static
    - Evidence: copyApiToken 967-977 行 ClipData.newPlainText("欧宝开放 API Token", token) 后仅改状态文本，未设置 ClipDescription.EXTRA_IS_SENSITIVE、无清除定时器; 上游 MainActivity.kt:788-789 复制任务摘要后 postDelayed(clearCopyRunnable, 1500L) 自动清剪贴板，设置页无同类收口
    - Impact: Android 13+ 剪贴板预览可直接显示 Token，且 Token 在剪贴板长期留存，可被当前前台输入法/应用读取
    - Fix: API 33+ 设置 EXTRA_IS_SENSITIVE=true 并复制后定时清除剪贴板（仅当剪贴板仍为本 Token 时清除），状态文本提示敏感性

- [Medium][95] src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1659 — 设置页体检修复分发与主页契约分叉：自愈/权限请求被合并为打开设置、且忽略 focusSection

    - ID: f_ui_settings_04; verification: static
    - Evidence: 1658-1663 行 SELF_HEAL_ACCESSIBILITY 与 OPEN_ACCESSIBILITY_SETTINGS 合并为打开无障碍设置，从不调用 AccessibilitySelfHeal::applyRebind/重试策略；1664-1680 行 REQUEST_NOTIFICATION_PERMISSION/REQUEST_BLUETOOTH_PERMISSION/REQUEST_RECORD_PERMISSION 同样合并为打开系统设置页; 1696 行 OPEN_AGENT_SETTINGS 硬编码 openSheet(MODEL_KEYS)，忽略 item.focusSection；而 readiness_checkup.kt:355-364 外设口令项 focusSection=SECTION_PERIPHERAL、542-554 收音源/唤醒词项同为 PERIPHERAL; 上游 MainActivity.kt:822-882 executeQuickFix 对每个动作分别实现自愈重绑、真实权限请求、重连，并以 openSettingsSection(item.focusSection) 路由（877-880 行）；蓝牙设置页本身无法授予 BLUETOOTH_CONNECT 运行时权限
    - Impact: 设置页「一键恢复看屏/授予蓝牙权限/去填外设口令」分别落到错误页面或死循环：蓝牙权限项点开蓝牙设置永远授不了权，去填口令落到模型页
    - Fix: 复用主页分发语义：设置页实现自愈重绑与 ActivityResult 权限请求，OPEN_AGENT_SETTINGS 按 item.focusSection 经 routeInitialFocusSection 同款映射开页

- [Medium][90] src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:832 — 快捷偏好在配置不合法时静默不落盘且失败不回滚，界面与持久化分叉

    - ID: f_ui_settings_05; verification: static
    - Evidence: persistQuickPreferenceIfValid 832-840 行仅当 validationError()==null 才 saveConfig，且无 else 分支、无失败反馈（runCatching 仅 onSuccess 改状态文本）; agent_config.kt:79 validationError 先判 vlmValidationError，新用户无 VLM 配置时恒非空：范围模式监听 354-358 行、步骤播报监听 360-366 行、连接前 HID Token 落盘 514-518 行均先改内存 currentConfig 并重绘、随后静默不保存; 对照同文件收音源 1762-1781 行、风险拦截 933-943 行、切换模型 1316-1320 行均实现保存失败回滚+提示
    - Impact: 新用户先填 HID Token/切模式再加模型时，界面显示已生效、连接却在临时态运行，进程死亡或重开设置后输入丢失且无任何提示
    - Fix: 快捷偏好落盘失败或配置不合法时回滚内存值与控件并明确提示（与收音源同模式）；HID Token 应在 connect 前独立于 VLM 合法性校验单独持久化

- [Medium][80] src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1851 — 备份恢复后断开外设失败残留旧配置，后续保存可覆盖已恢复配置

    - ID: f_ui_settings_06; verification: static
    - Evidence: 恢复成功分支 1843-1853 行：hardStop/disconnectPeripheral 失败时仅禁用 btnSaveConfig 并改状态文本，未从 store 重载 currentConfig、未置 storeReadable=false; 此时 currentConfig 仍为恢复前快照（onCreate 277-288 行加载值），而 saveOpenApiConfig 998-1002 行及执行上限/日志配额/VLM 保存路径均可继续整表保存；LocalAgentStore.update（local_agent_store.kt:18,58-60）以传入 config 整体替换持久化配置
    - Impact: 恢复备份后用户再拨开放API/风险开关或保存执行上限，会把恢复前的旧配置写回，备份恢复成果被静默冲掉（记录与记忆保留、配置字段回滚）
    - Fix: 恢复成功后无论断开成败都应重载 snapshot 或直接 recreate/finish；失败分支至少置 storeReadable=false 并禁用全部保存入口直至重开页面

- [Medium][85] src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1485 — 清空对话记录无异常捕获，清理失败崩溃页面且状态不收口

    - ID: f_ui_settings_07; verification: static
    - Evidence: confirmAndClearHistory 正向按钮 1485-1492 行 lifecycleScope.launch 内直接 clearTaskHistory 并置 historyCount=0，无 try/catch; clearTaskHistory 上游走 store.clearRecords()->persist，其 check（数据验证/读回校验，local_agent_store.kt:92-97）抛错时无捕获；对照 confirmAndClearRuntimeLogs 1530-1542 行与各保存路径均有 catch+CancellationException 透传
    - Impact: 存储写入/校验失败时协程异常未处理导致 Activity 崩溃，用户既不见失败提示、historyCount 与界面行标签也不更新
    - Fix: 按 confirmAndClearRuntimeLogs 模式补 try/catch：成功才清零计数并提示，失败提示重试，CancellationException 向上抛

- [Medium][90] src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:998 — 开放 API 保存路径在主线程同步执行整表加密写入与回读校验

    - ID: f_ui_settings_08; verification: static
    - Evidence: saveOpenApiConfig 998-1002 行直接 store.saveConfig(next)，由开关/端口/轮换点击处理在主线程同步调用（873-996 行），无 Dispatchers.IO; LocalAgentStore.persist（local_agent_store.kt:92-97）含 encode+decode 全量校验+写入后读回校验，底层 EncryptedAgentFile.write 含临时文件落盘、fd.sync、解密校验、原子替换与两次目录 fsync；OpenApiServiceHost.sync（standalone_open_api_runtime.kt:199-200）又在主线程 loadConfig 全量解密
    - Impact: 每次拨开关/改端口/轮换 Token 都在 UI 线程做整表加解密与多次 fsync，低端机可感卡顿甚至 ANR，与其它保存按钮走 IO 调度（611/655/684 行）不一致
    - Fix: 将 saveOpenApiConfig 与 host.sync 移入 Dispatchers.IO 协程，完成后回主线程渲染；失败回滚逻辑保持 CancellationException 透传

- [Low][85] src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1004 — 分组摘要每次状态发射全量重建且主线程重复采集就绪状态

    - ID: f_ui_settings_09; verification: static
    - Evidence: 外设状态收集 757-763 行同一次发射依次调用 renderPeripheralAndWake（451 行尾再调 renderGroupedSummary）与 renderOta（489 行尾再调），单轮至少两次全量重建; renderGroupedSummary 1014-1287 行 removeAllViews 后逐行新建控件，且每次调用 ReadinessCollector.collect（1020-1028 行）：Settings.Secure 读取、权限检查、bondedDevices 遍历（readiness_actions.kt:98-128）、ApkAsrAssetProvider.status 的 assets.list（offline_asr_engine.kt:48）；onResume 790-791 行另在主线程 loadRecords 全量解密
    - Impact: 状态流高频发射时反复主线程 IO/行视图重建，列表焦点与按压态被冲掉，ASR/bondedDevices 采集结果未缓存放大成本
    - Fix: 合并为单次渲染入口并对同一快照复用 report；collector 的 assets/bonded 查询做版本化缓存或移 IO 线程，行diff 只更新变化行

- [Medium][80] src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:1374 — VLM 探测期间编辑器仍可改、通过后按快照保存，且删除可与探测并发写表

    - ID: f_ui_settings_10; verification: static
    - Evidence: probeEditorProfile 1381-1384 行仅禁用 btnTestVlm/btnSaveVlmProfile，模板 Spinner（296-325 行监听自动回填字段）与各 EditText、删除按钮保持可用；1415-1416 行通过后 persistVlmProfile 保存启动时读取的 profile 快照（1375 行）并关闭编辑器; deleteEditingProfile 1442-1469 行无确认且不取消 activeProbeJob（取消只发生在 closeVlmEditor 1354-1361 行、即删除保存之后），在途 saveOnPass 探测可与删除并发执行整表 saveConfig（1427/1450 行），后写者胜
    - Impact: 探测期间改的字段被旧快照覆盖且编辑器关闭丢失输入；删除与探测并发时已删模型可被迟到保存复活，结果不确定
    - Fix: 探测期间禁用输入区/模板/删除或在落盘前比对编辑指纹不一致则弃存提示；删除入口先取消在途探测并加确认对话框，落盘串行化

- [Medium][85] src/app/src/test/java/com/aiou/agent/ui/ReadinessCheckupTest.kt:188 — 设置页修复分发与剪贴板敏感性无测试覆盖，现有断言只验枚举与明文复制

    - ID: f_ui_settings_11; verification: static
    - Evidence: ReadinessCheckupTest 188-197 行仅断言 evaluate() 产出的 fixAction 枚举与 reason 文案，单元内测试未点击 AgentSettingsActivity 体检页修复按钮验证 SELF_HEAL/REQUEST\_\*/focusSection 路由（grep 单元测试无 btnSheetToggleStandby 类设置页修复点击断言）; open_api_settings_ui_test.kt:92-94 断言剪贴板明文等于 Token，未断言敏感标记或自动清除；agent_backup_ui_test 未覆盖恢复后断开失败的残留配置路径; WakeAutoStandbyTest 虽在本单元文件清单内，实际只测 MainActivity 唤醒意图（64-147 行），设置页待命开关由单元外 StandaloneStandbyUiTest 覆盖，易造成本单元覆盖率误判
    - Impact: f_ui_settings_04/06/03 三类问题在现有测试下可长期绿灯存在
    - Fix: 补设置页体检修复点击的 Robolectric 用例（分发结果下一 Activity/权限请求/打开面板逐项断言）、Token 剪贴板敏感标记断言、恢复断开失败用例；修正单元说明或将跨页测试归位

- [Low][85] src/app/src/main/java/com/aiou/agent/ui/readiness_checkup.kt:40 — ReadinessInput 能力字段默认 true：部分构造即误报就绪的 fail-open 契约

    - ID: f_ui_settings_12; verification: static
    - Evidence: 40-63 行 notificationPermissionGranted/bluetoothConnectGranted/recordAudioGranted/ttsEngineReady/chineseOfflineTtsAvailable/localStoreHealthy 默认均为 true; evaluate 以 true 直接判就绪（如 172/315/341 行）并参与 firstBlockerForLaunch（105-116 行）放行；生产采集器在 readiness_actions.kt:130-165 逐项显式填充，但单元测试多处部分构造（wake_word_localization_test.kt:108-130）即依赖这些默认值
    - Impact: 任何未来调用方漏填字段都会静默报就绪、绕过启动拦截，安全检查点退化为 opt-out
    - Fix: 能力类字段去掉 true 默认改为必填（或默认 false），仅展示类字段保留默认；补漏填字段的编译/单元约束测试

- [Low][90] src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:184 — 1955 行单 Activity 巨类与隐藏控件状态托管损害可维护性与无障碍语义

    - ID: f_ui_settings_13; verification: static
    - Evidence: onCreate 184-786 行单函数内装配全部面板/监听/保存/探测/OTA/备份逻辑，全文件 1955 行且 findViewById 散布全类；1952-1953 行 secretStoreFactory/vlmTesterFactory 为可变静态工厂（生产与测试共用全局）; 隐藏控件当状态：cbAnnounceSteps visibility=gone（include_settings_sheets.xml:797-803）由分组开关行反向 toggle（1209-1219 行）；spinnerWakeWord/btnApplyWakeWord 以 1dp gone 兼容测试（132-143 行注释「兼容底层测试与脚本」）; SettingsUiBuilder.addSwitchRow（settings_ui_builder.kt:228-291）为普通可点击行自绘开关，无 Switch 语义与 checked 状态节点，TalkBack 无法播报开关状态
    - Impact: 任何设置页改动都在巨类内扇出，隐藏控件使布局与真实交互脱节、测试钩子进入生产视图层级，开关行为对辅助技术不可达
    - Fix: 按面板拆 sheet controller 并抽 repository 保存层；步骤播报改真实 SwitchCompat、唤醒词切换只走子页面控件，测试钩子迁至内部接口而非 gone 视图

- [Low][90] src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt:583 — 步数上限输入不合法时静默重置为 256 并提示保存成功

    - ID: f_ui_settings_14; verification: static
    - Evidence: 583 行 toIntOrNull() ?: AgentConfig.DEFAULT_MAX_STEPS：空、非数字、Int 溢出都归一为 256，随后通过 validationError 并在 614 行提示已保存; 对照截图短边 584-604 行溢出产生 -1 走范围错误、执行上限 634-650 行逐项范围报错，VoiceScopeSettingsUiTest 也只覆盖截图短边溢出（126-144 行）
    - Impact: 用户输错步数上限（如多打一位数字溢出）被静默改成 256 且无提示，任务上限与预期不符却显示成功
    - Fix: 与短边一致：解析失败显示范围错误并阻止保存，仅空输入给默认值的显式回显提示；补步数溢出用例

## views

```json
{
  "security": {
    "status": "completed",
    "reviewer": "subagent_local_ui_settings_readiness"
  },
  "correctness": {
    "status": "completed",
    "reviewer": "subagent_local_ui_settings_readiness"
  },
  "contracts": {
    "status": "completed",
    "reviewer": "subagent_local_ui_settings_readiness"
  },
  "performance": {
    "status": "completed",
    "reviewer": "subagent_local_ui_settings_readiness"
  },
  "design": {
    "status": "completed",
    "reviewer": "subagent_local_ui_settings_readiness"
  },
  "robustness": {
    "status": "completed",
    "reviewer": "subagent_local_ui_settings_readiness"
  },
  "tests": {
    "status": "completed",
    "reviewer": "subagent_local_ui_settings_readiness"
  },
  "documentation": {
    "status": "completed",
    "reviewer": "subagent_local_ui_settings_readiness"
  }
}
```

## files_reviewed

```json
[
  "src/app/src/main/java/com/aiou/agent/ui/AgentSettingsActivity.kt",
  "src/app/src/main/java/com/aiou/agent/ui/readiness_actions.kt",
  "src/app/src/main/java/com/aiou/agent/ui/readiness_checkup.kt",
  "src/app/src/main/java/com/aiou/agent/ui/settings_ui_builder.kt",
  "src/app/src/main/java/com/aiou/agent/ui/wake_word_labels.kt",
  "src/app/src/main/res/layout/activity_agent_settings.xml",
  "src/app/src/main/res/layout/include_settings_sheets.xml",
  "src/app/src/test/java/com/aiou/agent/ui/MultiVlmSettingsUiTest.kt",
  "src/app/src/test/java/com/aiou/agent/ui/OtaSettingsUiTest.kt",
  "src/app/src/test/java/com/aiou/agent/ui/ReadinessCheckupTest.kt",
  "src/app/src/test/java/com/aiou/agent/ui/VoiceScopeSettingsUiTest.kt",
  "src/app/src/test/java/com/aiou/agent/ui/WakeAutoStandbyTest.kt",
  "src/app/src/test/java/com/aiou/agent/ui/agent_backup_ui_test.kt",
  "src/app/src/test/java/com/aiou/agent/ui/open_api_settings_ui_test.kt",
  "src/app/src/test/java/com/aiou/agent/ui/runtime_log_settings_ui_test.kt",
  "src/app/src/test/java/com/aiou/agent/ui/wake_word_localization_test.kt"
]
```
