# bundle_local_service_capture_observer

## responsibilities

- AiOuAccessibilityService：无障碍绑定入口、独立待命前台服务、单次按需 takeScreenshot、麦克风前台类型切换、屏幕唤醒重连触发
- OnDemandFrameSource：任务步内按需取帧，360ms 最小节拍、限频码有界退避、急停/锁屏短路，空闲零轮询
- AccessibilityUiObserver + ObservationIndexer：遍历无障碍窗口树、密码脱敏、分区编号索引、目标解析、来电全屏/横幅检测
- EdgeCapsuleOverlayController：TYPE_ACCESSIBILITY_OVERLAY 悬浮胶囊（急停/播报停止/接管）、截图瞬间隐身
- 自愈与恢复：WRITE_SECURE_SETTINGS 静默重绑、退避计数、BootRecoveryReceiver 开机/升级恢复、分享通知与停待命/硬停接收器
- WakeIntentRouter：NFC/USB/VIEW aiou://wake 路由；ScreenshotScalePolicy：短边缩放/JPEG/内容采样指纹

## interfaces

- AiOuAccessibilityService.captureOnDemandShot(timeoutMs,maxShortSidePx)->CaptureShotResult(Success/RateLimited/SecureBlocked/Failed)
- OnDemandFrameSource.latest()/waitNewerThan(seq,timeoutMs)->AgentFrame?，依赖 captureOneShot/canCapture/HardStopController 回调
- UiObserver.snapshot()/observeIndexed()/elements()/contentSignature()，AccessibilityUiObserver.resolveTarget/readFullScreenText
- SharingNotification.build/isEnabled/hide；StopSharingReceiver/HardStopReceiver；BootRecoveryReceiver
- AccessibilitySelfHeal.decide/applyRebind/snapshot；SeamlessRecoveryCoordinator.trySilentAccessibilityHeal/resetSelfHealCounter
- EdgeCapsuleOverlayController.withTemporarilyHiddenForCapture(block)；CapsuleActions 回调至 StandaloneAgentHost

## dependencies

- 硬件证据：单元内无 dispatchGesture/performAction 手势调用（grep 仅 setTextColor 误命中），触控走 ESP32 HID，符合无手势约束；上下文 accessibility_service_config.xml 无 canPerformGestures，仅 canRetrieveWindowContent/canTakeScreenshot
- AndroidManifest（上下文）：service foregroundServiceType=specialUse|microphone 与 foregroundServiceType() 一致；Stop/HardStopReceiver exported=false，BootRecoveryReceiver exported=true 仅系统广播
- 上游（上下文核对）：StandaloneAgentHost 两处 captureOnDemandShot 调用（observation 与 OnDemandFrameSource.captureOneShot），RuntimeLogStore.writeScreenshot 落盘截图（保留策略在单元外）
- AgentPackages/CaptureGate/HardStopController/StandaloneAgentHost.sessionState 为主要跨模块依赖

## flows

- 待命：onServiceConnected->resetSelfHealCounter->建胶囊->偏好autoStandby且通知可用则 startStandaloneStandby（前台通知保活、零截图），SCREEN_ON/USER_PRESENT 同样恢复并触发外设重连
- 取帧：latest/waitNewerThan->stop/canCapture 检查->节拍等待->captureOnDemandShot->canCapture(CaptureGate:interactive&&!keyguardLocked)->胶囊临时隐藏->takeScreenshot(单线程executor)->hardwareBuffer 转 ARGB_8888->短边缩放 JPEG+SHA256+contentSample->回调计数；错误码3限频/6安全窗口分类，限频退避重试上限3次
- 观察：collectObservedWindows BFS 遍历窗口树(节点 safeRecycle)->extractObservedNode(密码 \*\*\*)->ObservationIndexer 候选排序/分区/预算渲染->UiSnapshot(含来电/横幅/可编辑框/可点目标）
- 自愈：snapshot(绑定/通知/WRITE_SECURE)→decide→有权限 REBIND 写回 ENABLED_ACCESSIBILITY_SERVICES→退避计数持久化；开机广播先 heal 再恢复待命与外设重连

## constraints

- 不申请无障碍手势权限、触控经 ESP32：配置与代码均未见手势注入，胶囊仅自身 UI 点击
- 锁屏/熄屏暂停取帧：CaptureGate.shouldCapture=isInteractive&&!isKeyguardLocked，captureOnDemandShotInternal 与 OnDemandFrameSource 双重检查
- 悬浮窗零额外授权：TYPE_ACCESSIBILITY_OVERLAY+FLAG_NOT_FOCUSABLE，不需 SYSTEM_ALERT_WINDOW 且不压制软键盘；主界面前台自动退隐
- 通知栏急停：暂停/停止待命（清 autoStandby+停待命+异步放 HID）与急停释放（仅放 HID）双动作，PendingIntent 均 FLAG_IMMUTABLE
- 截图数据：单元内仅内存持有 JPEG/Base64 且用后 recycle 位图，硬件缓冲 use{} 必关；落盘保留/清理委托 RuntimeLogStore（单元外）
- 密码脱敏：文本观察面密码节点 label=\*\*\*、actualText 置空，索引器默认掩码

## decisions

- 截图错误码显式分类 3→RateLimited、6→SecureBlocked，安全窗口经 lastCaptureSecure+包名作用域独立回读 secure_frame
- 前台类型同次 startForeground 切换 specialUse↔specialUse|microphone，非待命采麦结束退出前台移除通知
- 胶囊牺牲自身可见换取截图无污染：withTemporarilyHiddenForCapture 同步隐藏后截图、finally 恢复
- 自愈上限 MAX_ATTEMPTS=3/冷却60s 持久化计数；用户主动停待命才清偏好，系统解绑不清除

## evidence

- AiOuAccessibilityService.kt:221,371 CaptureGate 双检；:250-270 takeScreenshot+4s latch；:313-317 错误码3/6 分类；:382-383 常量
- capture_handoff.kt:10-22 hardwareBuffer.use 必闭合，inactive/解码失败均关（ScreenshotCallbackTest 覆盖）
- on_demand_capture.kt:49-50,145-149 360ms 节拍与退避参数有 d005 注释依据；:82-85 急停/锁屏短路
- accessibility_ui_observer.kt:299-300 密码 actualText 置空、label \*\*\*；observation_indexer.kt:99,131 掩码二次处理（observation_indexer_test 覆盖）
- edge_capsule_overlay.kt:596-598 TYPE_ACCESSIBILITY_OVERLAY + NOT_FOCUSABLE；:541 主界面退隐；:190 急停按钮接 StandaloneAgentHost.hardStop
- sharing_notification.kt:40-41 通知双动作；:51,54,58 FLAG_IMMUTABLE；:42 VISIBILITY_PRIVATE
- accessibility_self_heal.kt:53-67 重绑保留其他服务且去重（AccessibilitySelfHealTest 覆盖列表维护）
- 测试覆盖较好：CompactScreenshotTest 真实位图缩放/坐标零漂移、OnDemandCaptureTest 节拍/限频/安全窗/超时、SuperappObserverTest 真实节点树与来电横幅、SeamlessAutoRecoverAndReconnectTest 自愈与手动断开

## uncertainties

- 截图落盘保留周期/清理策略在 RuntimeLogStore（单元外），单元内无法确认过期截图是否按 t0122 策略清理
- WakeIntentRouter 的 VIEW/NFC/USB 三触发在上游 MainActivity/Host 的处理强度（是否需二次确认/直接开听）不在单元内；清单已确认 MainActivity exported=true 且 VIEW 带 BROWSABLE
- captureOnDemandShot 的上游调用线程与串行化未在单元内闭合：Host observation 与任务步 OnDemandFrameSource 可能并发，单元内无互斥证据
- microphoneForeground 为普通 var（AiOuAccessibilityService.kt:53），上游 setMicrophoneForeground 调用线程未在单元内确认，跨线程可见性待上游核对
- observeIndexed() 本身不判 locked（仅 snapshot 带 locked），锁屏时窗口节点是否外泄取决于上游 HostObservation.locked 的消费方式
- 胶囊隐藏后是否等到下一帧合成、takeScreenshot 超时后迟到回调与胶囊恢复时序，Robolectric 影子无法验证，需真机确认

## Findings

- [Medium][85] src/app/src/main/java/com/aiou/agent/service/edge_capsule_overlay.kt:575 — 胶囊控制器 destroy 不取消收集协程，重绑时旧控制器与悬浮窗泄漏叠加

    - ID: f_service_01; verification: static
    - Evidence: init 在共享 scope 上 launch collectLatest 且未保存 Job（edge_capsule_overlay.kt:525-533，仅两处 launch 无 Job 句柄）; destroy() 仅 detachWindow（:575-581），从不取消该收集；AiOuAccessibilityService.onServiceConnected 每次重绑都 destroy 旧控制器后 new 新控制器共用同一 scope（AiOuAccessibilityService.kt:82-83）; 旧控制器收集仍存活时 ensureAttached 会按 sessionState 再次 addView，形成多层 TYPE_ACCESSIBILITY_OVERLAY 与重复渲染
    - Impact: 无障碍频繁重绑/自愈场景下悬浮窗与协程单调累积，胶囊重叠、动作回调多份触发、内存泄漏；服务 onDestroy 的 scope.cancel 只能在最终销毁回收
    - Fix: 控制器持有 Job，destroy 中 cancel 并置空；或由服务为每个控制器使用可取消的子作用域，destroy 时取消后再 detach

- [Medium][80] src/app/src/main/java/com/aiou/agent/service/edge_capsule_overlay.kt:567 — 截图前隐藏胶囊的 60ms 等待结果被忽略，且未等帧合成即截图

    - ID: f_service_02; verification: static
    - Evidence: hideLatch.await(60L) 返回值被丢弃，主线程繁忙超时后仍直接执行 block() 截图（:567-570），与类注释「同步等待隐身后再恢复」（:477,:550）不符; latch 在 visibility=INVISIBLE 赋值后立即 countDown（:563-566），未等待 Choreographer 下一帧绘制完成；takeScreenshot 可能取到上一帧含胶囊画面; 恢复路径无条件 post VISIBLE（:571），未保存隐藏前状态，与主线程分支保存 prev（:554-560）不一致
    - Impact: 主线程卡顿或帧未合成时截图含欧宝胶囊文案，视觉模型误读自身 UI 造成错误决策；60ms 形同虚设使该保护在最需要时失效
    - Fix: 检查 await 结果：超时则取消截图返回失败或等待可见性 applied 的帧回调（Choreographer.postFrameCallback）后再截图；恢复时回置进入前状态

- [Medium][75] src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:198 — 按需截图无串行化，并发调用可双拍并绕过 360ms 节拍与限频约束

    - ID: f_service_03; verification: static
    - Evidence: captureOnDemandShot/captureOnDemandShotInternal 无锁/Atomic 守卫（:198-286），仅靠单线程 screenshotExecutor 排队，无障碍截图本身仍可被系统限频（错误码3）; OnDemandFrameSource 节拍状态 lastShotMs 为非原子读改写（on_demand_capture.kt:65,90,124-132），两线程并发 latest() 可同时通过间隔检查; 上游存在两条捕获路径（Host observation 与任务步 frameSource，单元外核对 standalone_agent_host.kt:646,1794），单元内无互斥约定; 迟到回调竞态：超时后 timedOut 判定与计数 incrementAndGet 非原子（AiOuAccessibilityService.kt:229-237,281-284），计数可与已返回 Failed 不一致
    - Impact: OpenAPI 观测与 Agent 步骤并发时双重截图触发系统限频/安全窗误报、captureCount 与实际送模帧数漂移、节拍退避被绕过导致 d005 实测的魅族冷却问题复现
    - Fix: 服务层用单飞互斥（Mutex/AtomicBoolean 占坑+排队或直接返回 RateLimited）串行 captureOnDemandShot；FrameSource 节拍用 AtomicLong CAS 预占

- [Medium][75] src/app/src/main/java/com/aiou/agent/service/accessibility_ui_observer.kt:240 — @编号目标优先用缓存快照且仅校验包名，同包页面变化后按旧坐标误点

    - ID: f_service_04; verification: static
    - Evidence: resolveTarget 对 @ 查询在 cached.foregroundPackage==live.foregroundPackage 时直接用 cached.elements（:240-249），无内容签名/时效校验，尽管 live 已同步构建被丢弃; latestIndexed 仅在 observeIndexed/readFullScreenText 时刷新（:178,205），定位动作与上次观察之间页面弹窗/键盘/横幅变化不改变包名; ElementTargetResolver 按缓存 @编号映射中心坐标（:250,:254-255），旧坐标直接进入点击链
    - Impact: 对话框弹出、列表滚动后同包内 @N 指向已移动控件，HID 点击落到错误元素（支付/发送类按钮误触风险由上游风控兜底，但观察契约本身失真）
    - Fix: 缓存增加签名（foregroundPackage+contentSignature/时间窗）校验：签名不一致或超时强制用 live；或对 @ 查询始终以 live 校准编号偏移

- [Medium][65] src/app/src/main/java/com/aiou/agent/service/capture_gate.kt:4 — 密码框场景文本已脱敏但截图仍可整屏捕获并送往远端模型，脱敏口径不一致

    - ID: f_service_05; verification: static
    - Evidence: CaptureGate.shouldCapture 仅判 interactive 与 keyguardLocked（capture_gate.kt:4-5），completeOnDemandBitmapShot 无密码字段/敏感页拦截（AiOuAccessibilityService.kt:288-311）; 文本面严格脱敏：密码节点 label=\*\*\* 且 actualText 置空（accessibility_ui_observer.kt:299-300），UiSnapshot.passwordField 仅作布尔; FLAG_SECURE 仅系统级保护（错误码6），普通密码输入页非 FLAG_SECURE 时截图成功并经 AgentFrame.jpegBase64 送模（on_demand_capture.kt:96-104）
    - Impact: 用户在支付/登录页触发观察或任务步时，密码屏幕证据绕过文本脱敏进入远端 VLM 与后续截图落盘，敏感数据暴露面大于文本观察面
    - Fix: 截图前以 UiSnapshot.passwordField/secureFrame 门控：密码页默认不送截图、只回结构化观察，或显式记录用户同意后才捕获并标记 retention

- [Low][75] src/app/src/main/java/com/aiou/agent/service/call_screen_detector.kt:48 — 来电检测多处宽松匹配可误判：任意 .incallui 后缀、非活动窗口、含 phone 子串包名

    - ID: f_service_06; verification: static
    - Evidence: pkg.endsWith(".incallui") 无条件判全屏来电（:48），通话中界面同属此类也返回 incomingCall=true; 横幅候选含一切 !isActive 窗口（:97-99），后台窗口顶部的接听/挂断或历史「邀请你进行通话」文本可生成横幅禁点区; isDialerPackage 以 contains("phone") 匹配（:143-144），含 phone 子串的普通应用单出现「接听」信号即判来电（:51-56）; 上游消费确证：incomingCall 触发 risk handoff、callBannerRegions 触发禁点拦截（单元外 risk_guard/action_guardrails）
    - Impact: 误判方向偏安全（停手交还用户），但会无故中断正常任务、封禁顶部可点区域，需用户人工恢复；通话中/电话类应用内任务被持续误杀
    - Fix: 收紧匹配：incallui 需叠加接听/挂断信号；横幅候选限 TYPE_SYSTEM 或前台叠加层；dialer 包名用精确集合/前缀而非 phone 子串

- [Low][80] src/app/src/main/java/com/aiou/agent/service/seamless_recovery.kt:116 — 自愈重试上限被连接成功即重置，崩服循环可绕过退避上限

    - ID: f_service_07; verification: static
    - Evidence: resetSelfHealCounter 只清 attempts 不清 lastMs（:116-122），SelfHealRetryPolicy.allow(attempts\<3 || elapsed>=60s)（accessibility_self_heal.kt:82-83）在重置后恒放行; 重置点在每次 onServiceConnected 与 startStandaloneStandby（AiOuAccessibilityService.kt:80,182）：服务能绑上但随即崩溃/被杀的循环每次重置计数; attempts 超上限后每 60s 仍放行一次且继续递增（seamless_recovery.kt:102-112），实际无 lifetime 上限，与「退避上限」注释（:72-73）不符
    - Impact: 异常循环下每分钟一次静默重绑写 Secure 设置，耗电与系统设置抖动；上限形同虚设
    - Fix: 重置改为仅在稳定存活一段时间（如绑定后 60s 无解绑）才清零，或计数窗口改为滑动窗口保留 lastMs 并在窗口过期才重置；文档与策略命名对齐

- [Low][85] src/app/src/main/java/com/aiou/agent/service/accessibility_self_heal.kt:62 — 重绑写入忽略 putString 返回值，失败写被上层计作成功并消耗冷却

    - ID: f_service_08; verification: static
    - Evidence: applyRebind 两次 putString 均未检返回值（:62,66），Settings.Secure.putString 失败返回 false 而非抛异常; trySilentAccessibilityHeal 以 runCatching.isSuccess 判定成功（seamless_recovery.kt:105-108），无异常即递增 attempts 并刷新 lastMs（:109-113）; decide 已确认持有 WRITE_SECURE_SETTINGS（accessibility_self_heal.kt:38-41）但运行时写仍可因系统拒绝静默失败
    - Impact: 写失败被误报自愈成功进入 60s 冷却，用户侧无任何诊断，真值（列表未变）与回执（已自愈）不一致
    - Fix: applyRebind 返回 Boolean 并校验两次写入结果，失败不递增计数且记录 reason 供 UI 引导

- [Low][75] src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:249 — 截图主路径异常未捕获：takeScreenshot 抛错/编码异常直穿 FrameSource 直达调用线程

    - ID: f_service_09; verification: static
    - Evidence: takeScreenshot 与 latch.await/captureFromScreenshot/completeOnDemandBitmapShot 全程无 try-catch 转 Failed（:249-278），回调对象中 encodeBitmapForOnDemand 的 createScaledBitmap/compress 异常同样无兜底（capture_scale.kt:79-91 仅 finally）; onDestroy 直接 shutdown screenshotExecutor（AiOuAccessibilityService.kt:117），在途新提交可抛 RejectedExecutionException/服务 detach 抛 IllegalState; OnDemandFrameSource.captureWithPacing 对 captureOneShot() 无保护（on_demand_capture.kt:91），异常穿透 latest()/waitNewerThan，非既有 Failed 返回语义覆盖
    - Impact: 重绑/销毁竞态时截图异常杀死 Agent 运行时线程或 OpenAPI 观测线程，而不是回 Failed(服务未就绪)，与 captureOneShot 的 ?: Failed 兜底口径不一致
    - Fix: 捕获层统一 runCatching 转 CaptureShotResult.Failed 并记诊断；FrameSource 侧再兜底转为 null

- [Low][80] src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt:161 — 安全窗残留标志在包名未知时永久为真，陈旧状态冒充当前页面

    - ID: f_service_10; verification: static
    - Evidence: isLastCaptureSecure 在 capturedPackage 或 currentPackage 为 null 时返回 true（:157-162），注释声称靠包名一致防陈旧（:153-156）在 null 分支失效; SecureBlocked 记录时包名亦可能为 null（:208-211 currentActivePackageName 可空），此后除非成功截图永不清除; 标志经 secureFrameProvider 成为 UiSnapshot/HostObservation 的独立布尔（上下文 standalone_agent_host secureFrameProvider）
    - Impact: 包名识别失败后 secure_frame 恒真，上游按受保护窗口停手/提示，导航离开后仍误报直至下次成功截图
    - Fix: null 时按过期时间（如捕获后数秒）失效，或包名未知直接返回 false 并在成功捕获/明确包名变化时更新

- [Low][85] src/app/src/main/java/com/aiou/agent/service/on_demand_capture.kt:91 — 取帧截止时间不约束在途截图、成功后不复检急停，与「急停立即返回」注释不符

    - ID: f_service_11; verification: static
    - Evidence: deadline 仅用于节拍与限频退避剩余量（:83-84,112-115），首次 captureOneShot() 前不校验、调用本身阻塞可达服务层 4s（AiOuAccessibilityService.kt:381）; Success 分支直接递增计数并返回 AgentFrame，未复检 stop.isStopped()（:92-104）；类注释称「急停或锁屏时立即返回 null」（:50），睡眠分片 50ms 只覆盖等待段（:135-142）; latest() 默认超时 3000ms（:149）小于服务默认 CAPTURE_TIMEOUT_MS 4000ms，超时口径跨层不一致
    - Impact: 急停触发后最长滞后数秒仍产帧并计数，上层若漏查 stop 可能在急停后据旧帧继续决策；等待新帧调用可能超约超时
    - Fix: captureOneShot 返回后复检 stop/canCapture 再交付帧；实际截图超时与调用方 timeoutMs 对齐传入并在捕获前校验剩余预算

- [Low][85] src/app/src/main/java/com/aiou/agent/service/observation_indexer.kt:147 — 索引构建无节点上限且方位判定 O(n²)，大窗口树下每歩全量重复计算

    - ID: f_service_12; verification: static
    - Evidence: candidates 对窗口全部节点无 cap 收集（:78-108），indexedElements=全量 rawElements（:167），maxNodes 仅限制渲染（:151-155）; 每元素调用 horizontalPositionOf 对全表 count 同行 peers（:147-149,:234-238）为 O(n²)；renderBudgetedView.tryShow 内 elements.any 复查 zone（:194）再叠一层 O(n²)，formatCompactLine 与 toByteArray 反复执行（:193-195,210）; AccessibilityUiObserver.snapshot() 过渡重试可重复整树构建最多 6 次（accessibility_ui_observer.kt:148-152），resolveTarget 另建 live 后又可能丢弃（见 f_service_04）
    - Impact: WebView/长列表数千节点页面每步毫秒级膨胀与 GC 压力，且 IndexedObservation 长期持有全量元素超出 48 预算的预期内存面
    - Fix: 收集期设硬上限（如 512）并按行分组一次计算方位；渲染选用已格式化行避免二次 format；全量元素仅在 readFullScreenText 路径保留

- [Low][85] src/app/src/main/java/com/aiou/agent/service/edge_capsule_overlay.kt:479 — 悬浮胶囊控制器（窗口托管/拖拽/截图隐身/销毁）无单元测试覆盖

    - ID: f_service_13; verification: static
    - Evidence: 单元清单内无 EdgeCapsuleOverlayController 测试；全仓核对测试仅覆盖 EdgeCapsuleViewBuilder.createAndBind/build（ui 测试，单元外），grep 无 withTemporarilyHiddenForCapture/控制器 attach/detach/drag 用例; 该控制器含主线程投递、latch 同步、窗口参数与触摸拦截等高状态逻辑（:483-701），且存在 f_service_01/02 的生命周期与时序问题恰在未测区
    - Impact: 急停入口的悬浮层回归（重绑叠窗、隐身失效、拖拽越界）只能靠真机发现，Robolectric 窗口影子亦可覆盖 attach/detach 与 destroy 语义
    - Fix: 补控制器测试：HIDDEN 不 attach、主界面可见退隐、destroy 后不再 attach、hide latch 超时行为、拖拽方向吸附

- [Low][70] src/app/src/main/java/com/aiou/agent/service/wake_intent.kt:19 — 任意网页链接可触发唤醒：VIEW 深链与 NFC 同等对待且无来源校验

    - ID: f_service_14; verification: static
    - Evidence: WakeIntentRouter 将 ACTION_VIEW 与 NDEF/TAG_DISCOVERED 一视同仁映射为 WakeTrigger.NFC（:19-23）; 上下文清单 MainActivity exported=true，aiou://wake 同时注册 NDEF_DISCOVERED 与 VIEW+BROWSABLE intent-filter（AndroidManifest.xml），任何网页/应用均可构造该链接; 路由器仅校验 scheme/host（:17-18），无调用方身份/签名/一次性令牌校验，USB 附件同理仅凭 action（:15）
    - Impact: 恶意页面诱导点击即可唤醒助手（上游若据此直接开听/起任务则可耗电费额度或误启动会话），NFC 与公开深链的信任等级被混同
    - Fix: VIEW 深链单独枚举为不可信触发并要求二次确认或上游鉴权；NFC/USB 可保留直达，文档标注三者信任差异

## views

```json
{
  "security": {
    "status": "completed",
    "reviewer": "subagent_local_service_capture"
  },
  "correctness": {
    "status": "completed",
    "reviewer": "subagent_local_service_capture"
  },
  "contracts": {
    "status": "completed",
    "reviewer": "subagent_local_service_capture"
  },
  "performance": {
    "status": "completed",
    "reviewer": "subagent_local_service_capture"
  },
  "design": {
    "status": "completed",
    "reviewer": "subagent_local_service_capture"
  },
  "robustness": {
    "status": "completed",
    "reviewer": "subagent_local_service_capture"
  },
  "tests": {
    "status": "completed",
    "reviewer": "subagent_local_service_capture"
  },
  "documentation": {
    "status": "completed",
    "reviewer": "subagent_local_service_capture"
  }
}
```

## files_reviewed

```json
[
  "src/app/src/main/java/com/aiou/agent/service/AiOuAccessibilityService.kt",
  "src/app/src/main/java/com/aiou/agent/service/accessibility_self_heal.kt",
  "src/app/src/main/java/com/aiou/agent/service/accessibility_ui_observer.kt",
  "src/app/src/main/java/com/aiou/agent/service/call_screen_detector.kt",
  "src/app/src/main/java/com/aiou/agent/service/capture_gate.kt",
  "src/app/src/main/java/com/aiou/agent/service/capture_handoff.kt",
  "src/app/src/main/java/com/aiou/agent/service/capture_scale.kt",
  "src/app/src/main/java/com/aiou/agent/service/edge_capsule_overlay.kt",
  "src/app/src/main/java/com/aiou/agent/service/observation_indexer.kt",
  "src/app/src/main/java/com/aiou/agent/service/on_demand_capture.kt",
  "src/app/src/main/java/com/aiou/agent/service/seamless_recovery.kt",
  "src/app/src/main/java/com/aiou/agent/service/sharing_notification.kt",
  "src/app/src/main/java/com/aiou/agent/service/wake_intent.kt",
  "src/app/src/test/java/com/aiou/agent/service/AccessibilitySelfHealTest.kt",
  "src/app/src/test/java/com/aiou/agent/service/CaptureGateTest.kt",
  "src/app/src/test/java/com/aiou/agent/service/CompactScreenshotTest.kt",
  "src/app/src/test/java/com/aiou/agent/service/MicrophoneForegroundServiceTypeTest.kt",
  "src/app/src/test/java/com/aiou/agent/service/OnDemandCaptureTest.kt",
  "src/app/src/test/java/com/aiou/agent/service/ScreenshotCallbackTest.kt",
  "src/app/src/test/java/com/aiou/agent/service/SeamlessAutoRecoverAndReconnectTest.kt",
  "src/app/src/test/java/com/aiou/agent/service/SuperappObserverTest.kt",
  "src/app/src/test/java/com/aiou/agent/service/WakeIntentRouterTest.kt",
  "src/app/src/test/java/com/aiou/agent/service/observation_indexer_test.kt"
]
```
