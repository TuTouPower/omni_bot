# bundle_local_ui_main_chat

## responsibilities

- MainActivity：主聊天页状态汇聚（无障碍服务态、外设态、会话态、OTA 态、记录版本）、就绪告警、权限申请回调、发送/语音唤醒/急停入口、悬浮待命拉起与后台交还屏幕
- ChatStreamRenderer：告警栈与聊天流的程序化 View 构建（用户气泡、机器人任务卡、小账本、实时运行卡、HANDOFF/STOPPED 操作条、停止播报条、欢迎空态与快捷建议）
- edge_to_edge/theme_preferences：API35+ 系统栏/刘海/输入法边到边内边距，浅/深/跟随系统主题持久化并经 AppCompatDelegate 切换
- res/drawable、layout/activity_main、values 与 values-night：主界面配色、主题、图标与输入栏资源，与设置页共享多项 drawable/color/token

## interfaces

- ChatStreamRenderer.renderAlertStack(context, container, report, highlightedItemId, onFixClick, onRowTap)，以 TAG_ALERT_ROW_PREFIX/TAG_ALERT_FIX_PREFIX 暴露可测标签
- ChatStreamRenderer.renderChatStream(context, container, records, liveSession, activeWakeWord, copiedRecordId, scopeMode, 回调集合)，标签含 TAG_COPY_BTN_PREFIX、TAG_STOP_SPEAKING_BTN、TAG_RESUME_HANDOFF_BTN、TAG_RETURN_APP_BTN、TAG_RESUME_STOP_BTN、TAG_DISMISS_SESSION_BTN、TAG_SUGGESTION_PREFIX
- MainActivity 对外/内部入口：onCreate/onResume 生命周期、handleWakeIntent、evaluateCurrentReport、executeQuickFix、highlightedCheckupItemId；测试钩子为 companion 内 secretStoreFactory/ttsProbeFactory/accessibilityRebindRunner/peripheralReconnectRunner
- 外部进站：WakeIntentRouter.from(intent) 判定 NFC/USB 唤醒，MainActivity 在 onCreate/onNewIntent 处理；ThemePreferences.load/applySaved/saveAndApply 为主题契约

## dependencies

- StandaloneAgentHost.sessionState/peripheralState/otaState/recordVersion StateFlow 与 startGoal/submitTypedFollowUp/triggerManualVoiceListen/connectPeripheral/stopSpeaking/hardStop/resumeAfterStopOrHandoff
- AiOuAccessibilityService.state/instance、StandbyMode、EdgeCapsuleOverlayController.setMainActivityVisible、SeamlessRecoveryCoordinator、AccessibilitySelfHeal
- LocalAgentStore.loadSnapshot、ReadinessCollector/ReadinessDiagnostics/ReadinessNavigator、TaskSummaryFormatter、VoiceRoutingPolicy、BundledFirmwareComparator
- Android 资源与框架：ActivityMainBinding、MaterialButton、AppCompatDelegate、ClipboardManager、系统权限与设置 Intent

## flows

- 启动：applySaved→ensureInitialized→inflate→边到边内边距→TTS 探针回调→reloadLocalSettings→绑定点击→repeatOnLifecycle(STARTED) 汇聚五路流反复 render→handleWakeIntent
- 发送：输入校验→evaluateCurrentReport 选首个 blocker→蓝牙权限可再申请则暂存 pendingGoal 申请，授权后 dispatchUserInput；ASKING 态走 submitTypedFollowUp，其余走 startGoal
- 待命：btnStandbyBadge 分 STANDALONE 跳设置/NONE 走 startStandaloneStandby；handleWakeIntent 经自愈决策后 autoStandby，成功即 startStandaloneStandby 并 finish 交还屏幕；通知权限缺失时暂存 pendingAutoStandby/pendingStandaloneStart
- 渲染：render() 固定重绘徽章与告警栈，按 isRunning/isSpeaking 切输入栏/运行栏/播报栏；聊天流经 digest 校验后 renderChatStream 并强制滚到底部，复制成功后 1.5s 清除已复制态

## constraints

- 聊天文本一律经 TextView.text 赋值（单元内无 Html.fromHtml/WebView/loadData/Log），HTML/模板注入面不存在，外部屏幕与模型文本只作纯文本显示
- 历史条数上游有界（LocalAgentStore 经 HistoryPruner 按 maxHistory/时效裁剪，默认 50 条），但单元内对单条 reply/notes/goal/stepText 长度无截断与分页
- minSdk 30、target/compileSdk 35（build.gradle 上下文）；边到边代码仅在 API35+ 生效，通知权限逻辑以 API33 分界
- themes/colors 日夜两套同名 token；values/themes 定义的 BottomSheet/Transient 样式在 night 未重复定义，靠默认资源回退

## decisions

- ThemePreferences.applySaved 在 super.onCreate 前执行，确保 AppCompat 夜模式在 Activity 创建前生效
- 聊天渲染用 digest 缓存避免每路状态流排放都全量重建（但告警栈与徽章仍在每次 render 时全量重绘）
- 复制、停止播报、继续执行等回执用短时 Toast/已复制态，1.5s/2.8s 后经 Handler runnable 自动清除
- HANDOFF 历史卡与实时会话条严格分工：历史卡只给说明与复制，恢复动作只存在实时态操作条（renderer 注释与 RiskHandoffChatCardUiTest 一致）

## evidence

- MainActivity.kt:223-250 五路 StateFlow collect 均直调 render/reloadLocalSettings；:556-638 render 每次更新徽章、告警栈与横幅
- MainActivity.kt:706-725 renderChatIfChanged 以 nightBit/scope/copied/wake/liveSession.hashCode 与 rec.id:status:notes.size 拼 digest；:770-774 每次聊天重绘后 post fullScroll(FOCUS_DOWN)
- chat_stream_renderer.kt:158-159 removeAllViews 后 sortedBy 全量重建；:433/:497/:622 气泡与标题 TextView 无 maxLines/ellipsize；:776-854 buildNotebookBox 对全部 notes 逐条建 View
- 上下文核查：service/wake_intent.kt:19-23 将 ACTION_VIEW 的 aiou://wake 映射为 NFC 触发；AndroidManifest MainActivity exported=true 且含 BROWSABLE VIEW 过滤器；agent/local_agent_store.kt:62-66 load() 同步 secrets.read+整包 decode；agent_config.kt:107 DEFAULT_MAX_HISTORY=50
- 五份 UI 测试全部 @Config(sdk=[32])：OmniVisualAndEndToEndTest.kt:78、RiskHandoffChatCardUiTest.kt:30、StandaloneStandbyUiTest.kt:55、TaskNotebookUiTest.kt:36、TtsReplyVisibilityAndStopUiTest.kt:76；edge_to_edge.kt:8 仅 API35+ 执行，MainActivity.kt:386/:401-408 通知权限分支以 API33 分界
- 静态对比度核算（WCAG 相对亮度公式）：#FFFFFF on #07C160=2.38、#FFFFFF on #059669=3.77、#8E8E93 on #F2F2F7=2.92、#8E8E93 on #111113=5.78
- 单元内 grep 无 Log./fromHtml/WebView/loadData/EXTRA_IS_SENSITIVE/onSaveInstanceState 命中；values/colors.xml 与 values-night/colors.xml 中 brand_surface/app_surface_active/avatar_user_bg 及 strings.xml 的 hard_stop_action 在 src/app/src 全域仅定义处命中

## uncertainties

- ACTION_VIEW 唤醒链已确认（路由器+Manifest 上下文），但 triggerManualVoiceListen 内部在手机麦模式下是否必弹权限确认、是否会真实开录，未在本单元内静态追踪到底层
- 单条记录 reply/notes 的长度上限、HistoryPruner 对用户可配 maxHistory 的设置页上限不在本单元，50 条默认上限之外的最坏构建规模无法静态确定
- ReadinessCollector.collect 是否做文件/Binder 查询及其在主线程的耗时不在本单元，无运行测量数据
- API30-34 真机边到边与导航栏图标明暗（themes 未设 windowLightNavigationBar）静态不可验；五份测试 sdk32 下该路径为空操作
- 项目无成文 WCAG 等级目标，TalkBack 对 TextView 按钮与 24dp 徽章的实际播报/可达性需真机无障碍复核
- RUNNING 态聊天流无条件追加用户气泡（chat_stream_renderer.kt:212-221）：运行起始记录是否已先落盘、是否会出现重复气泡，取决于上游 startGoal 的记录时序，不在本单元

## Findings

- [Medium][92] src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt:84 — Toast 自动清除只隐藏视图不清除 message 字段，下次 render 复活横幅且遮蔽本地数据错误

    - ID: f_ui_main_01; verification: static
    - Evidence: MainActivity.kt:84-88 clearToastRunnable 仅设置 tvStatus.visibility=GONE，未将 message 置 null; MainActivity.kt:546-554 showMessage 把文本存入 message 并延时 2800ms 调该 runnable; MainActivity.kt:628-635 render 以 message ?: localDataError ?: firmwareHint 为 bannerText，非空即重新 VISIBLE——状态流再次排放（223-250）便复活已过期 toast，且非空 message 还优先于 localDataError 显示
    - Impact: 2.8 秒后应消失的提示随任意状态变化反复重现，长期遮挡顶栏下方内容，且使「无法读取本机配置」等本地错误横幅无法上屏，误导用户判断故障来源
    - Fix: clearToastRunnable 同步 message=null 再 render（或为 message 记录到期时间、render 时过期即丢弃），并补一条「toast 到期后状态流排放不再复显」的测试

- [Medium][85] src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt:713 — 聊天渲染 digest 只含 id/status/notes.size，同记录内容更新时界面陈旧不刷新

    - ID: f_ui_main_02; verification: static
    - Evidence: MainActivity.kt:713-722 digest 仅含 nightBit、scopeMode、copiedRecordId、activeWakeWord、liveSession.hashCode 与每条 rec.id:status:notes.size，未含 goal/reply/notes 内容/blockedReason/handoffKind/source/wakeWord/steps; chat_stream_renderer.kt:180-208 渲染分支依赖 reply 文本（ask_user 空 notes 时显示 reply）、blockedReason 与 handoffKind 分类，与 digest 键集不一致; MainActivity.kt:244-247 recordVersion 排放后 reloadLocalSettings 换入新 records 列表，但内容变化未改 id/status/notes 数量时 digest 相等直接 return
    - Impact: 已落盘记录的回复被修正、风险原因/类型被改写、条目数不变仅内容变动时，聊天流保持旧文案与旧卡片颜色，与存储真相不一致
    - Fix: digest 改为对全量记录做内容哈希（goal/reply/notes/blockedReason/handoffKind/source/wakeWord/steps/noteProgress），或直接用 records==lastRenderedRecords 等完整相等比较

- [Medium][88] src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt:74 — pending 权限/待命状态仅存实例字段，重建或进程死亡后授权回调丢失待办

    - ID: f_ui_main_03; verification: static
    - Evidence: MainActivity.kt:74-80 pendingAutoStandby/pendingStandaloneStart/pendingNotificationCheck/pendingBluetoothReconnect/pendingGoal/awaitingStandby/highlightedCheckupId 均为普通实例 var; 全文件无 onSaveInstanceState（onCreate 仅在 :160 接收 savedInstanceState 且未读取），旋转/系统主题切换重建或进程被回收后均为默认值; MainActivity.kt:98-158 权限回调依赖上述字段分发 pendingGoal/自动待命；新实例回调时 pendingGoal=null 只提示已授权，awaitingStandby 也使唤醒自动待命链断裂（:228-231）
    - Impact: 权限系统弹窗期间发生重建/进程死亡时，已输入的目标丢失、已触发的自动待命/外设重连不再继续，用户以为授权完成即自动执行而实际无事发生
    - Fix: 将 pending\* 与 awaitingStandby/highlightedCheckupId/message 纳入 onSaveInstanceState 或 SavedStateHandle/ViewModel，回调读取恢复后的值并在消费后清除

- [Medium][85] src/app/src/main/java/com/aiou/agent/ui/chat_stream_renderer.kt:158 — 聊天流每次变更全量销毁重建并强制滚到底部，单条长文本无截断

    - ID: f_ui_main_04; verification: static
    - Evidence: chat_stream_renderer.kt:158-167 renderChatStream 先 removeAllViews 再 sortedBy 全量复制排序并逐条 buildUserMessageRow/buildBotTaskCardRow，无 RecyclerView/增量更新; MainActivity.kt:718 digest 含 liveSession.hashCode，RUNNING 期间 stepText/步数每变一次即全量重建至多 50 条历史卡（每卡含自定义 Drawable/Paint，多见 :1106-1122）; chat_stream_renderer.kt:433-450/:497-524/:622-634 气泡与标题均无 maxLines/ellipsize/长度上限，notes 在 :792-853 无上限逐条建 View；activity_main.xml:118-135 为 ScrollView+LinearLayout 全量测量; MainActivity.kt:770-774 每次聊天重绘后无条件 fullScroll(FOCUS_DOWN)，用户上翻阅读历史时任意新状态都会把视图拽回底部
    - Impact: 长会话/长小账本下滚动与运行期刷新掉帧、内存随历史线性膨胀；长 reply 是否截断取决于上游，用户无法停留在历史位置阅读
    - Fix: 改 RecyclerView+DiffUtil 或追加式增量渲染，长文本在气泡内截断并提供展开，自动滚底仅当用户已在底部或刚发出新消息时

- [Medium][80] src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt:526 — 每次 onResume/recordVersion 都在主线程同步解密解码整包本地存储

    - ID: f_ui_main_05; verification: static
    - Evidence: MainActivity.kt:524-536 reloadLocalSettings 在调用线程直接 agentStore.loadSnapshot()，失败才降级; 调用点全在主线程路径：onCreate :183、onResume :263、onNewIntent :302、recordVersion collect :244-247、发送/连接前 :475/:935; 上下文 agent/local_agent_store.kt:62-66 load() 同步 secrets.read(STATE) 后 AgentState.decode 整串，含记忆与全部历史记录解析
    - Impact: 返回前台与每条记录落盘后，UI 线程承担解密、整包 JSON 解码与列表重建，结果不可见的字面卡顿直接落在交互路径，数据量越大越明显
    - Fix: loadSnapshot 移至 IO 调度器异步加载并经 StateFlow 驱动渲染，主线程只消费已加载快照；记录增量更新优先用增量通知替代整包重解码

- [Medium][80] src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt:358 — 任意 ACTION_VIEW aiou://wake 链接/app 显式 Intent 即可触发自动待命并可能在无应用内手势时拉起收音

    - ID: f_ui_main_06; verification: static
    - Evidence: MainActivity.kt:327-363 handleWakeIntent 对 WakeTrigger 直接 autoStandby；:357-362 当 localConfigReady 且为 NFC 触发、且外设已连或 voiceSourceMode=PHONE 时 triggerDetachedVoiceCapture(); 上下文 service/wake_intent.kt:19-23 将 Intent.ACTION_VIEW+aiou://wake 与真实 NFC 动作同等映射为 NFC 触发，无调用方校验; 上下文 AndroidManifest.xml:40-58 MainActivity exported=true 且声明 BROWSABLE+VIEW 的 aiou://wake 过滤器，浏览器链接或任意 app 的显式 Intent 均可达
    - Impact: 第三方 app 或网页深链在用户无应用内操作时即可把欧宝拉入自动待命、finish 交还屏幕，并在已配手机麦/已连外设时直接开启一段收音窗口，唤醒入口不可归因、不可审计
    - Fix: 仅信任系统分发的 NDEF_DISCOVERED/TAG_DISCOVERED 与 USB_ATTACHED（移除 ACTION_VIEW 的 NFC 映射或降级为需用户确认的入口），VIEW 深链触发收音前加显式确认，理想用签名级权限限定拉起方

- [Low][75] src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt:782 — 任务摘要以普通明文写入系统剪贴板且未标记敏感

    - ID: f_ui_main_07; verification: static
    - Evidence: MainActivity.kt:777-783 copyTaskRecordToClipboard 以 ClipData.newPlainText 直接写入 TaskSummaryFormatter.formatForCopy(record)，内容含 goal/reply/notes 小账本; 单元内 grep 无 EXTRA_IS_SENSITIVE/ClipDescription 敏感标记命中，Android 13+ 剪贴板预览与后台读取保护未被主动启用
    - Impact: 点击复制后摘要在系统剪贴板明文留存，可被当前前台 app/输入法读取并出现在剪贴板预览中，含金额与屏幕摘要的记录离开应用边界
    - Fix: API33+ 在 ClipDescription extras 中加 EXTRA_IS_SENSITIVE=true（或按记录内容升级），并在复制前提示内容将进入系统剪贴板

- [Low][85] src/app/src/main/java/com/aiou/agent/ui/chat_stream_renderer.kt:793 — 小账本高亮靠子串包含命中，否定语义（并非最低/不免运）同样被绿色加粗

    - ID: f_ui_main_08; verification: static
    - Evidence: chat_stream_renderer.kt:792-793 highlight = entry.contains(最低)||contains(免运)||contains(最优)，无否定词与数值比较; chat_stream_renderer.kt:806-829 命中即整行 brand_emerald 配色加粗，key/value 与纯文本两种行形同一规则
    - Impact: 如「并非最低价」「此店不免运费」会被渲染成最优价样式，正是比价场景下最容易误读的关键行，绿色加粗与价格结论相互矛盾
    - Fix: 结构化记录最低价/免运元数据后按数值判定高亮；纯文本时至少排除并非/不/无/未等否定前缀，或解析金额取最小值

- [Medium][90] src/app/src/test/java/com/aiou/agent/ui/OmniVisualAndEndToEndTest.kt:78 — UI 测试全锁 sdk32，API33 通知权限与 API35 边到边路径无覆盖

    - ID: f_ui_main_09; verification: static
    - Evidence: OmniVisualAndEndToEndTest.kt:78、RiskHandoffChatCardUiTest.kt:30、StandaloneStandbyUiTest.kt:55、TaskNotebookUiTest.kt:36、TtsReplyVisibilityAndStopUiTest.kt:76 均为 @Config(sdk=[32]); edge_to_edge.kt:8 在 SDK\<VANILLA_ICE_CREAM(35) 直接 return，全部测试下 applyEdgeToEdgeInsets 为空操作; MainActivity.kt:384-387(notificationGranted 假定 \<33 免检)/:136-137/:401-408 的 POST_NOTIFICATIONS 申请与永久拒绝分支在 sdk32 恒走已授权路径，:538-540 notificationGranted 在 \<TIRAMISU 恒真
    - Impact: targetSdk 35 的现役设备上，通知权限拒绝/永久拒绝、边到边上/下内边距与 IME 退避、导航栏避让均为零自动化证据，回归只能靠真机偶遇
    - Fix: 为通知权限路径增加 sdk33 用例、为边到边增加 sdk35 Robolectric（或 instrumentation）用例断言根布局 padding 与 IME 显隐变化

- [Low][88] src/app/src/test/java/com/aiou/agent/ui/OmniVisualAndEndToEndTest.kt:185 — 截图测试仅在外部 property 存在时写盘、无像素断言，主题/布局回归在常规 CI 不可见

    - ID: f_ui_main_10; verification: static
    - Evidence: OmniVisualAndEndToEndTest.kt:184-186 测试名宣称截图验证，但 outDir 仅当 omni.screenshot.dir 非空才生成；:199/:253/:268 等渲染点全用 outDir?.let 守卫; OmniVisualAndEndToEndTest.kt:606-618 renderViewPng 不校验 compress 返回值、不读回文件、不与黄金图比对，Bitmap.createBitmap 尺寸固定 1080x2340 与真实布局无关的裁剪风险亦无人断言
    - Impact: 深色主题、告警栈、三按钮条溢出等视觉缺陷在默认测试运行中全部静默通过，「renders full app screenshots」只验证了页面逻辑未验证任何像素
    - Fix: 改为黄金截图比对（Robolectric 截图或 instrumentation）或至少断言 PNG 落盘且尺寸/非空像素达标，property 缺失时未执行截图断言应显式 fail/skip 标记

- [Medium][90] src/app/src/main/res/values/colors.xml:2 — 日间主题主按钮白字对比度 2.38、弱化文字 2.92，未达 AA

    - ID: f_ui_main_11; verification: static
    - Evidence: values/colors.xml:2 brand_primary=#07C160 配 activity_main.xml:244-248 发送按钮白字（13.5sp）与 chat_stream_renderer.kt:971-982 头像白字 on avatar_bot_bg 同色，静态核算对比度 2.38:1; values/colors.xml:19 text_muted=#8E8E93 配 app_bg=#F2F2F7（:8），用于时间标头/来源小字（chat_stream_renderer.kt:390/:463，11sp/10sp），对比度 2.92:1; values-night/colors.xml 同名色在夜底 #111113 上 text_muted 为 5.78:1 日夜不一致；user_bubble #059669 白字 3.77:1 同低于 4.5:1 常规门槛
    - Impact: 日间模式下发送按钮、机器人头像字与时间/来源弱化文字在强光或低视力场景下可读性不足，主操作按钮最显眼的问题恰在默认主题
    - Fix: 为日间 filled 按钮选经核算 ≥4.5:1 的深色 brandPrimary 或反转为深字浅底，压暗日间 text_muted，并为日/夜各加一组 token 对比度单元测试

- [Low][75] src/app/src/main/res/layout/activity_main.xml:35 — 顶栏徽章仅 24dp 高且全流按钮以 TextView 实现，无按钮语义与无障碍描述

    - ID: f_ui_main_12; verification: static
    - Evidence: activity_main.xml:35/:64 btnEspBadge/btnStandbyBadge 高度 24dp，远低于 48dp 推荐触控目标，且 LinearLayout 可点击却无 contentDescription（子 TextView 文本靠阅读顺序猜测）; chat_stream_renderer.kt:301-316/:662-689/:903-966 停止播报/复制/继续/收起均为 TextView+isClickable+isFocusable，无 accessibilityDelegate Button 类名、stateDescription 或 contentDescription; activity_main.xml:95-103 仅设置齿轮 ImageButton 有 contentDescription，徽章与聊天流动作与其不一致
    - Impact: 触控误点率高，TalkBack 用户听到底层文本而非「按钮+动作」，且无法通过语义获知徽章当前状态（如连通/待命）与操作后果
    - Fix: 徽章视觉保持但外层触控区扩至 ≥48dp 高并补 contentDescription 状态文本；TextView 动作统一封装为 MaterialButton 或 setAccessibilityDelegate(ClassName=Button)+stateDescription

- [Low][90] src/app/src/main/res/values/colors.xml:5 — values 中四个 token 全仓无引用（brand_surface/app_surface_active/avatar_user_bg/hard_stop_action）

    - ID: f_ui_main_13; verification: static
    - Evidence: values/colors.xml:5 brand_surface、:10 app_surface_active、:24 avatar_user_bg 与 values-night 同名三色，以及 values/strings.xml:9 hard_stop_action，在 src/app/src 全域 grep 仅命中定义处; 其余同批 drawable/color 如 bg_seg_thumb、switch_off 均有设置页或构建器引用（settings_ui_builder.kt:141/:266），排除整批预留的可能
    - Impact: 死 token 持续参与主题维护与评审噪声，后续改色时易误以为生效，实际界面无变化
    - Fix: 删除四个无引用 token（含 night 同名色）；若为跨模块预留契约则加注释说明消费方并在别名测试中锁定

## views

```json
{
  "security": {
    "status": "completed",
    "reviewer": "subagent_local_ui_main_chat"
  },
  "correctness": {
    "status": "completed",
    "reviewer": "subagent_local_ui_main_chat"
  },
  "contracts": {
    "status": "completed",
    "reviewer": "subagent_local_ui_main_chat"
  },
  "performance": {
    "status": "completed",
    "reviewer": "subagent_local_ui_main_chat"
  },
  "design": {
    "status": "completed",
    "reviewer": "subagent_local_ui_main_chat"
  },
  "robustness": {
    "status": "completed",
    "reviewer": "subagent_local_ui_main_chat"
  },
  "tests": {
    "status": "completed",
    "reviewer": "subagent_local_ui_main_chat"
  },
  "documentation": {
    "status": "completed",
    "reviewer": "subagent_local_ui_main_chat"
  }
}
```

## files_reviewed

```json
[
  "src/app/src/main/java/com/aiou/agent/ui/MainActivity.kt",
  "src/app/src/main/java/com/aiou/agent/ui/chat_stream_renderer.kt",
  "src/app/src/main/java/com/aiou/agent/ui/edge_to_edge.kt",
  "src/app/src/main/java/com/aiou/agent/ui/theme_preferences.kt",
  "src/app/src/main/res/drawable/bg_bottom_sheet_panel.xml",
  "src/app/src/main/res/drawable/bg_chat_input.xml",
  "src/app/src/main/res/drawable/bg_inset_group.xml",
  "src/app/src/main/res/drawable/bg_seg_thumb.xml",
  "src/app/src/main/res/drawable/bg_seg_track.xml",
  "src/app/src/main/res/drawable/bg_sheet_input.xml",
  "src/app/src/main/res/drawable/ic_chevron_right.xml",
  "src/app/src/main/res/drawable/ic_mic_outline.xml",
  "src/app/src/main/res/drawable/ic_nav_back.xml",
  "src/app/src/main/res/drawable/ic_settings_gear.xml",
  "src/app/src/main/res/layout/activity_main.xml",
  "src/app/src/main/res/values-night/colors.xml",
  "src/app/src/main/res/values-night/themes.xml",
  "src/app/src/main/res/values/colors.xml",
  "src/app/src/main/res/values/strings.xml",
  "src/app/src/main/res/values/themes.xml",
  "src/app/src/test/java/com/aiou/agent/ui/OmniVisualAndEndToEndTest.kt",
  "src/app/src/test/java/com/aiou/agent/ui/RiskHandoffChatCardUiTest.kt",
  "src/app/src/test/java/com/aiou/agent/ui/StandaloneStandbyUiTest.kt",
  "src/app/src/test/java/com/aiou/agent/ui/TaskNotebookUiTest.kt",
  "src/app/src/test/java/com/aiou/agent/ui/TtsReplyVisibilityAndStopUiTest.kt"
]
```
