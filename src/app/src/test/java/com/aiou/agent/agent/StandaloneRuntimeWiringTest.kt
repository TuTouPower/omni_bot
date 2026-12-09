package com.aiou.agent.agent

import android.bluetooth.BluetoothManager
import android.content.Intent
import com.aiou.agent.bridge.BleControlGatt
import com.aiou.agent.bridge.BleHidClient
import com.aiou.agent.bridge.BleBridgeSession
import com.aiou.agent.bridge.BleDeviceDiscovery
import com.aiou.agent.bridge.BleGattTransport
import com.aiou.agent.bridge.BleVoiceGatt
import com.aiou.agent.bridge.HidMode
import com.aiou.agent.bridge.HidTransport
import com.aiou.agent.bridge.LinkState
import com.aiou.agent.bridge.WakeWordCatalog
import com.aiou.agent.executor.PointerExecutor
import com.aiou.agent.input.NodeTextWriter
import com.aiou.agent.input.NormalizedPoint
import com.aiou.agent.input.PointerExecutorTapper
import com.aiou.agent.input.SubmitActionLocator
import com.aiou.agent.input.TextInputRouter
import com.aiou.agent.service.HardStopReceiver
import com.aiou.agent.voice.AsrAssetProvider
import com.aiou.agent.voice.AsrAssetStatus
import com.aiou.agent.voice.AsrModelAssets
import com.aiou.agent.voice.OfflineAsrEngine
import com.aiou.agent.voice.OfflineRecognizerFactory
import com.aiou.agent.voice.OfflineRecognizerHandle
import com.aiou.agent.voice.StandaloneVoiceRuntime
import com.aiou.agent.voice.TtsEngine
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.util.ReflectionHelpers
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class StandaloneRuntimeWiringTest {

    private class RecordingTransport : HidTransport {
        var linkState = LinkState.CONNECTED
        val writes = CopyOnWriteArrayList<String>()
        val replies = mutableMapOf<String, String>()

        override fun write(line: String): String {
            writes.add(line)
            if (line.startsWith("hello ")) return "ok hello"
            val id = line.substringBefore(' ')
            val cmd = line.substringAfter(' ')
            val payload = replies[cmd] ?: when {
                cmd == "status" -> "ok {\"mode\":\"ble_abs\",\"usb\":\"asleep\",\"ble\":\"ok\",\"ble_abs\":true,\"keyboard\":false,\"path_guard\":true}"
                cmd == "wake_list" -> "ok {\"active\":\"nihaoxiaozhi\",\"words\":[\"nihaoxiaozhi\",\"sophia\",\"xiaoyutongxue\"]}"
                cmd.startsWith("wake_set ") -> "ok"
                else -> "ok"
            }
            return "$id $payload"
        }

        override fun writeEmergency(line: String): String = write(line)
        override fun state(): LinkState = linkState
        override fun close() { linkState = LinkState.DISCONNECTED }
    }

    private class FakeSecrets : SecretStore {
        val map = mutableMapOf<String, String>()
        override fun read(key: String): String? = map[key]
        override fun write(key: String, value: String) { map[key] = value }
    }

    @Before
    fun setUp() {
        StandaloneAgentHost.resetForTest()
    }

    @After
    fun tearDown() {
        StandaloneAgentHost.resetForTest()
    }

    @Test
    fun `ble hid client parses wake_list and dispatches wake_set cleanly`() {
        val transport = RecordingTransport()
        val client = BleHidClient(transport, "tok").apply { connect() }

        val catalog: WakeWordCatalog = client.wakeList()
        assertEquals("nihaoxiaozhi", catalog.active)
        assertEquals(listOf("nihaoxiaozhi", "sophia", "xiaoyutongxue"), catalog.words)

        assertTrue(client.wakeSet("sophia"))
        assertTrue(transport.writes.any { it.endsWith(" wake_set sophia") })
    }

    @Test
    fun `peripheral actuator routes gestures, keyboardless text, submit and emergency reset with zero hid keyboard commands`() {
        val transport = RecordingTransport()
        val client = BleHidClient(transport, "tok").apply { connect() }
        val executor = PointerExecutor(client = client, sleeper = { }, systemBleHidReadyProvider = { true })
        val writtenNodes = mutableListOf<String>()
        val nodeWriter = object : NodeTextWriter {
            override fun available(): Boolean = true
            override fun write(text: String): Boolean {
                writtenNodes.add(text)
                return true
            }
        }
        val submitLocator = object : SubmitActionLocator {
            override fun findPageSubmitButton(): NormalizedPoint = NormalizedPoint(500, 420)
            override fun findSoftKeyboardActionKey(): NormalizedPoint? = null
        }
        val textRouter = TextInputRouter(
            pointer = PointerExecutorTapper(executor),
            nodeWriter = nodeWriter,
            submitLocator = submitLocator,
            sleeper = { },
        )
        val launched = mutableListOf<String>()
        val actuator = PeripheralActuator(
            clientProvider = { client },
            pointerProvider = { executor },
            textRouterProvider = { textRouter },
            launcher = { pkg -> launched.add(pkg); true },
            stop = HardStopController(),
            sleeper = { },
        )

        assertTrue(actuator.execute(AgentAction.Tap(500, 300)).ok)
        assertTrue(actuator.execute(AgentAction.Swipe(200, 500, 800, 500, 300)).ok)
        assertTrue(actuator.execute(AgentAction.Type("你好，独立助手")).ok)
        assertTrue(actuator.execute(AgentAction.Key("enter")).ok)
        assertTrue(actuator.execute(AgentAction.Back).ok)
        assertTrue(actuator.execute(AgentAction.Home).ok)
        assertTrue(actuator.execute(AgentAction.Launch(AgentPackages.TEST_APP)).ok)
        assertFalse(actuator.execute(AgentAction.Key("ctrl+v")).ok)

        actuator.releaseAll()

        assertEquals(listOf("你好，独立助手"), writtenNodes)
        assertEquals(listOf(AgentPackages.TEST_APP), launched)
        assertTrue("不得发送外设 type 指令", transport.writes.none { it.contains(" type ") })
        assertTrue("不得发送外设 key 指令", transport.writes.none { it.contains(" key ") })
        assertTrue("应包含点击指令", transport.writes.any { it.contains("tap ") })
        assertTrue("应包含滑动指令", transport.writes.any { it.contains("swipe ") })
        assertTrue("急停应下发 reset", transport.writes.last().endsWith(" reset"))
    }

    @Test
    fun `board selection updates its snapshot without changing encrypted app settings`() {
        val app = RuntimeEnvironment.getApplication()
        val secrets = InMemorySecretStore()
        val store = LocalAgentStore(app, secrets)
        val config = testAgentConfig(vlmModel = "model", hidToken = "tok")
        store.saveConfig(config)
        val stateBefore = secrets.values.toMap()
        val transport = RecordingTransport()
        val client = BleHidClient(transport, "tok").apply { connect() }
        StandaloneAgentHost.installTestPeripheral(
            client = client,
            snapshot = PeripheralStatusSnapshot(
                connected = true,
                mode = HidMode.BLE_ABS,
                wakeWords = listOf("nihaoxiaozhi", "sophia"),
                activeWakeWord = "nihaoxiaozhi",
            ),
        )

        assertTrue(StandaloneAgentHost.selectWakeWord("sophia"))
        assertTrue(transport.writes.any { it.endsWith(" wake_set sophia") })
        assertEquals("sophia", StandaloneAgentHost.peripheralState.value.activeWakeWord)
        assertEquals(stateBefore, secrets.values)
        assertEquals(config, store.loadConfig())
    }

    @Test
    fun `starting a goal without capture reports the stopped result`() {
        val app = RuntimeEnvironment.getApplication()
        val store = LocalAgentStore(app, InMemorySecretStore())
        store.saveConfig(testAgentConfig(
            vlmBaseUrl = "https://vlm.example.com",
            vlmApiKey = "vlm-secret",
            vlmModel = "vlm-1",
            hidToken = "tok",
        ))
        val transport = RecordingTransport()
        StandaloneAgentHost.installTestPeripheral(BleHidClient(transport, "tok").apply { connect() })
        val statusReceived = CountDownLatch(1)
        val statuses = CopyOnWriteArrayList<String>()

        StandaloneAgentHost.startGoal(app, "填写测试表单", store) { status ->
            statuses.add(status)
            if (status.contains("暂停") || status.contains("中止")) statusReceived.countDown()
        }

        assertTrue(statusReceived.await(3, TimeUnit.SECONDS))
        assertTrue(statuses.any { it.contains("暂停") || it.contains("中止") })
    }

    @Test
    fun `launch target allowlist accepts allowed packages and aiou deeplinks while rejecting third-party apps and schemes`() {
        assertTrue(isLaunchTargetAllowed(AgentPackages.TEST_APP))
        assertTrue(isLaunchTargetAllowed(AgentPackages.SETTINGS))
        assertTrue(isLaunchTargetAllowed("aiou://wake"))
        assertFalse(isLaunchTargetAllowed("com.tencent.mm"))
        assertFalse(isLaunchTargetAllowed("tel:10086"))
        assertFalse(isLaunchTargetAllowed("https://evil.example.com"))
        assertFalse(isLaunchTargetAllowed(""))
    }

    @Test
    fun `manifest declares launcher queries for Android 11+ app launch and registers hard stop receiver`() {
        val manifest = java.io.File("src/main/AndroidManifest.xml").readText()
        assertTrue("Android 11+ 需要 queries 才能解析目标应用启动 Intent", manifest.contains("<queries>"))
        assertTrue(manifest.contains("android.intent.action.MAIN"))
        assertTrue(manifest.contains("android.intent.category.LAUNCHER"))
        assertTrue("通知栏急停广播接收器必须在清单注册", manifest.contains(".service.HardStopReceiver"))
        assertTrue("手机麦按需收音必须在清单声明 RECORD_AUDIO", manifest.contains("android.permission.RECORD_AUDIO"))
        assertTrue(
            "待命态后台采集必须声明 FOREGROUND_SERVICE_MICROPHONE",
            manifest.contains("android.permission.FOREGROUND_SERVICE_MICROPHONE"),
        )
        assertTrue(
            "无障碍前台服务必须允许 microphone 类型",
            manifest.contains("android:foregroundServiceType=\"specialUse|microphone\""),
        )
        assertTrue(
            "待命态懒权限必须有不依赖 MainActivity 的承载 Activity",
            manifest.contains(".voice.RecordPermissionActivity"),
        )
    }

    @Test
    fun `BleBridgeSession close stops autoReconnect cleanly without uncaught exceptions or stale callbacks`() {
        val app = RuntimeEnvironment.getApplication()
        val transport = com.aiou.agent.bridge.BleGattTransport(app)
        val discovery = com.aiou.agent.bridge.BleDeviceDiscovery(app)
        val states = CopyOnWriteArrayList<String>()
        val session = com.aiou.agent.bridge.BleBridgeSession(transport, discovery, "tok") { states.add(it) }
        val uncaught = CopyOnWriteArrayList<Throwable>()
        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> uncaught.add(e) }
        try {
            // 触发断连进入后台重连线程，随后立即 close() 应安全中止并不发脏回调
            transport.onDisconnected?.invoke()
            assertEquals(listOf("disconnected"), states)
            session.close()
            Thread.sleep(150)
            assertEquals("关闭后不应再推送重连状态回调", listOf("disconnected"), states)
            assertTrue("close() 中断重连线程不得抛未捕获异常: $uncaught", uncaught.isEmpty())
            assertFalse("已关闭会话不得再发起连接", session.connect())
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(prevHandler)
        }
    }

    @Test
    fun `BleBridgeSession close interrupts blocked reconnect attempt and suppresses post-delay stale callbacks`() {
        val app = RuntimeEnvironment.getApplication()
        val adapter = app.getSystemService(BluetoothManager::class.java).adapter
        val fakeDevice = adapter.getRemoteDevice("AA:BB:CC:DD:EE:FF")
        val transport = com.aiou.agent.bridge.BleGattTransport(app)
        val discovery = com.aiou.agent.bridge.BleDeviceDiscovery(app)
        val states = CopyOnWriteArrayList<String>()
        val connectEntered = CountDownLatch(1)
        val connectInterrupted = CountDownLatch(1)
        val shortDelayMs = 25L
        val session = com.aiou.agent.bridge.BleBridgeSession(
            transport = transport,
            discovery = discovery,
            token = "tok",
            onStateChanged = { states.add(it) },
            reconnectDelayMs = shortDelayMs,
            resolveReconnectDevice = { fakeDevice },
            connectTransport = {
                connectEntered.countDown()
                try {
                    CountDownLatch(1).await(5, TimeUnit.SECONDS)
                    true
                } catch (e: InterruptedException) {
                    connectInterrupted.countDown()
                    throw e
                }
            },
        )
        val uncaught = CopyOnWriteArrayList<Throwable>()
        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> uncaught.add(e) }
        try {
            transport.onDisconnected?.invoke()
            assertEquals(listOf("disconnected"), states)
            assertTrue("应越过重连延迟并进入阻塞 connectTransport 阶段", connectEntered.await(2, TimeUnit.SECONDS))

            session.close()
            assertTrue("close() 必须中断正在阻塞的 reconnect 建连线程", connectInterrupted.await(2, TimeUnit.SECONDS))

            // 完整等待超过全部重连退避窗口，确认绝不发射 reconnected / reconnect_failed 脏回调
            Thread.sleep(shortDelayMs * (BleControlGatt.MAX_RECONNECT_ATTEMPTS + 3))
            assertEquals("关闭并等待完整重连周期后不得出现过期重连回调", listOf("disconnected"), states)
            assertTrue("中断阻塞重连不得抛未捕获异常: $uncaught", uncaught.isEmpty())

            // 同时验证 StandaloneAgentHost 拒绝已替换/过期会话的状态回流
            val activeClient = BleHidClient(RecordingTransport(), "tok").apply { connect() }
            StandaloneAgentHost.installTestPeripheral(
                client = activeClient,
                snapshot = PeripheralStatusSnapshot(
                    connected = true,
                    linkSummary = "外设已连接（模式：ble_abs）",
                    mode = HidMode.BLE_ABS,
                ),
            )
            StandaloneAgentHost.handleLinkTransition(session, "disconnected")
            assertTrue("过期会话的断连回调不得污染当前已连接状态", StandaloneAgentHost.peripheralState.value.connected)
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(prevHandler)
        }
    }

    @Test
    fun `manual and spoken goals share one session gate and peripheral connect precondition`() {
        val app = RuntimeEnvironment.getApplication()
        val store = LocalAgentStore(app, InMemorySecretStore())
        store.saveConfig(
            testAgentConfig(
                vlmBaseUrl = "https://vlm.example.com",
                vlmApiKey = "vlm-secret",
                vlmModel = "vlm-1",
                hidToken = "tok-1",
            )
        )
        val connectTokens = CopyOnWriteArrayList<String>()
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val firstDone = CountDownLatch(1)
        val busyStatus = CopyOnWriteArrayList<String>()

        Thread {
            StandaloneAgentHost.runManagedGoal(
                appContext = app,
                goal = "手动目标",
                store = store,
                onStatus = {},
                notifyVoiceFollowUp = true,
                connectIfNeeded = { _, token ->
                    connectTokens.add(token)
                    PeripheralStatusSnapshot(connected = true)
                },
                runner = { _, _, _, _, _, _, _ ->
                    started.countDown()
                    release.await(2, TimeUnit.SECONDS)
                    RunResult(LocalAgentRuntime.STATUS_FINISHED, 1)
                },
            )
            firstDone.countDown()
        }.start()

        assertTrue(started.await(2, TimeUnit.SECONDS))
        val secondResult = StandaloneAgentHost.runManagedGoal(
            appContext = app,
            goal = "语音目标",
            store = store,
            onStatus = { busyStatus.add(it) },
            notifyVoiceFollowUp = false,
            connectIfNeeded = { _, token ->
                connectTokens.add(token)
                PeripheralStatusSnapshot(connected = true)
            },
            runner = { _, _, _, _, _, _, _ -> RunResult(LocalAgentRuntime.STATUS_FINISHED, 1) },
        )
        assertEquals(LocalAgentRuntime.STATUS_BLOCKED_EXECUTION, secondResult.status)
        assertTrue(busyStatus.any { it.contains("已有本地任务在执行") })
        assertEquals(listOf("tok-1"), connectTokens.toList())

        release.countDown()
        assertTrue(firstDone.await(2, TimeUnit.SECONDS))

        // 结束后语音路径同样走自动建连前置条件
        val voiceResult = StandaloneAgentHost.runManagedGoal(
            appContext = app,
            goal = "语音目标",
            store = store,
            onStatus = {},
            notifyVoiceFollowUp = false,
            connectIfNeeded = { _, token ->
                connectTokens.add(token)
                PeripheralStatusSnapshot(connected = true)
            },
            runner = { _, _, _, _, _, _, _ -> RunResult(LocalAgentRuntime.STATUS_FINISHED, 1) },
        )
        assertEquals(LocalAgentRuntime.STATUS_FINISHED, voiceResult.status)
        assertEquals(listOf("tok-1", "tok-1"), connectTokens.toList())
    }

    @Test
    fun `LocalAgentController reuses a single OkHttpClient across multiple model steps`() {
        val app = RuntimeEnvironment.getApplication()
        val store = LocalAgentStore(app, InMemorySecretStore())
        val config = testAgentConfig(
            vlmBaseUrl = "https://vlm.example.com",
            vlmApiKey = "key",
            vlmModel = "vlm-1",
            maxSteps = 4,
            stuckThreshold = 3,
        )
        var stepCalls = 0
        val sharedHttp = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            stepCalls++
            val content = if (stepCalls == 1) {
                JSONObject().put("frame_seq", 1).put(
                    "action", JSONObject().put("type", "tap").put("x", 100).put("y", 200)
                )
            } else {
                JSONObject().put("frame_seq", 2).put(
                    "action", JSONObject().put("type", "finish")
                ).put("reply", "ok")
            }
            val body = JSONObject().put(
                "choices", JSONArray().put(
                    JSONObject().put(
                        "message", JSONObject().put("role", "assistant").put("content", content.toString())
                    )
                )
            ).toString()
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        }).build()

        var currentSeq = 1L
        val frames = object : FrameSource {
            override fun latest(): AgentFrame = AgentFrame(currentSeq, "QUJD", "d$currentSeq", currentSeq, 1080, 2400)
            override fun waitNewerThan(seq: Long, timeoutMs: Long): AgentFrame {
                currentSeq = seq + 1
                return AgentFrame(currentSeq, "QUJD", "d$currentSeq", currentSeq, 1080, 2400)
            }
        }
        val controller = LocalAgentController(
            store = store,
            config = config,
            frames = frames,
            observer = object : UiObserver {
                override fun snapshot(): UiSnapshot = UiSnapshot(AgentPackages.TEST_APP)
                override fun elements(): List<String> = emptyList()
            },
            actuator = object : Actuator {
                override fun execute(action: AgentAction): ExecutionResult = ExecutionResult(true)
                override fun releaseAll() = Unit
            },
            feedback = object : AgentFeedback {
                override fun notify(message: String) = Unit
            },
            httpClient = sharedHttp,
            stop = HardStopController(),
        )

        val result = controller.runGoalBlocking("测试两步复用")
        assertEquals(LocalAgentRuntime.STATUS_FINISHED, result.status)
        assertEquals(2, stepCalls)
    }

    @Test
    fun `HardStopReceiver does not block on slow voice unmute and runManagedGoal aborts cleanly when stopped during connect`() {
        val app = RuntimeEnvironment.getApplication()
        val store = LocalAgentStore(app, InMemorySecretStore())
        store.saveConfig(
            testAgentConfig(
                vlmBaseUrl = "https://vlm.example.com",
                vlmApiKey = "vlm-secret",
                vlmModel = "vlm-1",
                hidToken = "tok-1",
            )
        )

        // 1) 慢 BLE 解除静音不得阻塞 HardStopReceiver.onReceive 与 HID reset
        val unmuteGate = CountDownLatch(1)
        val fakeTts = object : TtsEngine {
            override fun speak(text: String, onDone: () -> Unit, onError: (String) -> Unit) = Unit
            override fun stop() = Unit
            override fun chineseOfflineAvailable(): Boolean = true
        }
        val runtime = StandaloneVoiceRuntime(
            context = app,
            transportProvider = { null },
            runGoal = { RunResult(LocalAgentRuntime.STATUS_FINISHED, 1) },
            onHardStop = {},
            ttsEngine = fakeTts,
            writeVoiceControl = { cmd ->
                if (cmd == BleVoiceGatt.CMD_UNMUTE) {
                    unmuteGate.await(2, TimeUnit.SECONDS)
                }
                true
            },
        )
        try {
            StandaloneAgentHost.ensureInitialized()
            StandaloneAgentHost.installTestVoiceRuntime(runtime)
            assertTrue(runtime.speech.speak("正在播报"))
            val t0 = System.nanoTime()
            HardStopReceiver().onReceive(app, Intent())
            val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0)
            assertTrue("HardStopReceiver 不得被慢速 BLE 解除静音阻塞，耗时=${elapsedMs}ms", elapsedMs < 300L)
        } finally {
            unmuteGate.countDown()
            runtime.shutdown()
            StandaloneAgentHost.resetForTest()
        }

        // 2) 连接阶段触发急停时，runManagedGoal 直接返回 STATUS_STOPPED 且不进入 runner
        var runnerCalls = 0
        val statuses = CopyOnWriteArrayList<String>()
        val result = StandaloneAgentHost.runManagedGoal(
            appContext = app,
            goal = "连接中急停",
            store = store,
            onStatus = { statuses.add(it) },
            notifyVoiceFollowUp = true,
            reportTerminalOnStatus = true,
            connectIfNeeded = { _, _ ->
                StandaloneAgentHost.hardStop()
                PeripheralStatusSnapshot(connected = false)
            },
            runner = { _, _, _, _, _, _, _ ->
                runnerCalls++
                RunResult(LocalAgentRuntime.STATUS_FINISHED, 1)
            },
        )
        assertEquals(LocalAgentRuntime.STATUS_STOPPED, result.status)
        assertEquals(0, runnerCalls)
        assertEquals(listOf("任务已急停中止"), statuses.toList())

        // 3) startGoal 遇到配置缺失只发送一次状态，不覆写为通用中止文案
        val emptyStore = LocalAgentStore(app, InMemorySecretStore())
        val configErrors = CopyOnWriteArrayList<String>()
        val errLatch = CountDownLatch(1)
        StandaloneAgentHost.startGoal(app, "无配置任务", emptyStore) { msg ->
            configErrors.add(msg)
            errLatch.countDown()
        }
        assertTrue(errLatch.await(2, TimeUnit.SECONDS))
        Thread.sleep(50)
        assertEquals(listOf("尚未添加多模态大模型配置"), configErrors.toList())
    }

    @Test
    fun `buildConnectedPeripheralSnapshot reports empty wake catalog and wake_list failure without fallback defaults`() {
        val emptyTransport = RecordingTransport().apply {
            replies["wake_list"] = "ok {\"active\":\"\",\"words\":[]}"
        }
        val emptyClient = BleHidClient(emptyTransport, "tok").apply { connect() }
        val emptySnap = StandaloneAgentHost.buildConnectedPeripheralSnapshot(emptyClient)
        assertTrue(emptySnap.connected)
        assertEquals(HidMode.BLE_ABS, emptySnap.mode)
        assertTrue("空词表不得伪造默认唤醒词", emptySnap.wakeWords.isEmpty())
        assertEquals("", emptySnap.activeWakeWord)
        assertTrue(emptySnap.wakeCatalogError?.contains("空词表") == true)

        val errTransport = RecordingTransport().apply {
            replies["wake_list"] = "err wake disabled"
        }
        val errClient = BleHidClient(errTransport, "tok").apply { connect() }
        val errSnap = StandaloneAgentHost.buildConnectedPeripheralSnapshot(errClient)
        assertTrue(errSnap.connected)
        assertTrue("读取失败不得伪造默认唤醒词", errSnap.wakeWords.isEmpty())
        assertEquals("", errSnap.activeWakeWord)
        assertTrue(errSnap.wakeCatalogError?.contains("读取板载唤醒词失败") == true)
    }

    @Test
    fun `runSpokenGoal after triggerManualVoiceListen never causes recursive status callback StackOverflowError`() {
        val app = RuntimeEnvironment.getApplication()
        val store = LocalAgentStore(app, InMemorySecretStore())
        store.saveConfig(
            testAgentConfig(
                vlmBaseUrl = "https://vlm.example.com",
                vlmApiKey = "vlm-secret",
                vlmModel = "vlm-1",
                hidToken = "tok",
            )
        )
        val transport = RecordingTransport()
        val client = BleHidClient(transport, "tok").apply { connect() }
        StandaloneAgentHost.installTestPeripheral(
            client = client,
            snapshot = PeripheralStatusSnapshot(
                connected = true,
                linkSummary = "外设已连接（模式：ble_abs）",
                mode = HidMode.BLE_ABS,
                hidReady = true,
                bleHidReady = true,
                activeWakeWord = "嗨小欧",
            ),
        )
        val uiStatuses = CopyOnWriteArrayList<String>()
        // 先注册外部 UI 语音监听（复现原魅族 20 点击语音按钮后的监听挂载现场）
        StandaloneAgentHost.ensureVoiceRuntime(app, store, uiObserver = { msg -> uiStatuses += msg })

        // 再经 runSpokenGoal 执行语音任务并触发内部 executeConfiguredGoal 状态回调，绝不可发生自递归 StackOverflowError
        val result = StandaloneAgentHost.runSpokenGoal(app, "打开设置", store)
        assertTrue("语音任务在无屏幕帧时应安全返回阻断结果而非崩溃: ${result.status}", result.status.isNotBlank())
        assertTrue("外部 UI 监听应正常收到状态通知: $uiStatuses", uiStatuses.any { it.contains("执行中：打开设置") })
    }
    @Test
    fun `voice runtime preheats offline asr on flag start`() {
        val app = RuntimeEnvironment.getApplication()
        val engine = OfflineAsrEngine(
            assetProvider = object : AsrAssetProvider {
                override fun ensureReady() = AsrModelAssets(
                    File("/tmp/model.int8.onnx"),
                    File("/tmp/tokens.txt"),
                )
                override fun status() = AsrAssetStatus(true)
            },
            factory = OfflineRecognizerFactory {
                object : OfflineRecognizerHandle {
                    override fun recognize(samples: FloatArray): String = "打开设置"
                    override fun release() = Unit
                }
            },
            idleReleaseMs = 0L,
            clock = { 0L },
        )
        val runtime = StandaloneVoiceRuntime(
            context = app,
            transportProvider = { null },
            runGoal = { RunResult(LocalAgentRuntime.STATUS_FINISHED, 1) },
            onHardStop = {},
            ttsEngine = object : TtsEngine {
                override fun speak(text: String, onDone: () -> Unit, onError: (String) -> Unit) = onDone()
                override fun stop() = Unit
                override fun chineseOfflineAvailable(): Boolean = true
            },
            writeVoiceControl = { true },
            asrEngine = engine,
            tailGuardMs = 0L,
        )
        try {
            runtime.onBleAudioPacket(audioPacket(BleVoiceGatt.FLAG_START, 0))
            val deadline = System.currentTimeMillis() + 2_000L
            while (!engine.isLoaded() && System.currentTimeMillis() < deadline) {
                Thread.sleep(10)
            }
            assertTrue("FLAG_START 必须触发离线 ASR 预热", engine.isLoaded())
        } finally {
            runtime.shutdown()
        }
    }

    @Test
    fun `voice runtime marks endpoint task running with s and i bytes`() {
        val app = RuntimeEnvironment.getApplication()
        val writes = CopyOnWriteArrayList<Byte>()
        val done = CountDownLatch(2)
        val runtime = StandaloneVoiceRuntime(
            context = app,
            transportProvider = { null },
            runGoal = { RunResult(LocalAgentRuntime.STATUS_FINISHED, 1) },
            onHardStop = {},
            ttsEngine = object : TtsEngine {
                override fun speak(text: String, onDone: () -> Unit, onError: (String) -> Unit) = onDone()
                override fun stop() = Unit
                override fun chineseOfflineAvailable(): Boolean = true
            },
            writeVoiceControl = { cmd ->
                writes += cmd
                done.countDown()
                true
            },
        )
        try {
            runtime.notifyTaskRunning(true)
            runtime.notifyTaskRunning(false)
            assertTrue("任务运行标记必须通过语音控制通道下发", done.await(2, TimeUnit.SECONDS))
            assertEquals(listOf(BleVoiceGatt.CMD_TASK_START, BleVoiceGatt.CMD_TASK_IDLE), writes)
        } finally {
            runtime.shutdown()
        }
    }

    @Test
    fun `voice runtime syncs forced phone mic mode with p and auto with a`() {
        val app = RuntimeEnvironment.getApplication()
        val writes = CopyOnWriteArrayList<Byte>()
        val done = CountDownLatch(2)
        val runtime = StandaloneVoiceRuntime(
            context = app,
            transportProvider = { null },
            runGoal = { RunResult(LocalAgentRuntime.STATUS_FINISHED, 1) },
            onHardStop = {},
            ttsEngine = object : TtsEngine {
                override fun speak(text: String, onDone: () -> Unit, onError: (String) -> Unit) = onDone()
                override fun stop() = Unit
                override fun chineseOfflineAvailable(): Boolean = true
            },
            writeVoiceControl = { cmd ->
                writes += cmd
                done.countDown()
                true
            },
        )
        try {
            runtime.syncVoiceSourceMode(VoiceSourceMode.PHONE)
            runtime.syncVoiceSourceMode(VoiceSourceMode.AUTO)
            assertTrue("收音源模式必须经语音控制通道下发", done.await(2, TimeUnit.SECONDS))
            assertEquals(
                listOf(BleVoiceGatt.CMD_PHONE_MIC_FORCED, BleVoiceGatt.CMD_PHONE_MIC_AUTO),
                writes,
            )
        } finally {
            runtime.shutdown()
        }
    }

    private fun recordingVoiceRuntime(
        writes: CopyOnWriteArrayList<Byte>,
        latch: CountDownLatch,
    ): StandaloneVoiceRuntime = StandaloneVoiceRuntime(
        context = RuntimeEnvironment.getApplication(),
        transportProvider = { null },
        runGoal = { RunResult(LocalAgentRuntime.STATUS_FINISHED, 1) },
        onHardStop = {},
        ttsEngine = object : TtsEngine {
            override fun speak(text: String, onDone: () -> Unit, onError: (String) -> Unit) = onDone()
            override fun stop() = Unit
            override fun chineseOfflineAvailable(): Boolean = true
        },
        writeVoiceControl = { cmd ->
            writes += cmd
            latch.countDown()
            true
        },
    )

    @Test
    fun `reconnect transition resyncs forced phone mic byte from saved config`() {
        val app = RuntimeEnvironment.getApplication()
        StandaloneAgentHost.voiceSourceModeResolver = { VoiceSourceMode.PHONE }
        val writes = CopyOnWriteArrayList<Byte>()
        val done = CountDownLatch(1)
        val runtime = recordingVoiceRuntime(writes, done)
        val transport = BleGattTransport(app)
        val session = BleBridgeSession(transport, BleDeviceDiscovery(app), "tok") {}
        try {
            StandaloneAgentHost.installTestVoiceRuntime(runtime)
            ReflectionHelpers.setField(StandaloneAgentHost, "session", session)
            StandaloneAgentHost.lastAppContext = app
            StandaloneAgentHost.handleLinkTransition(session, "reconnected")
            assertTrue("重连必须按已保存配置下发收音源模式", done.await(3, TimeUnit.SECONDS))
            assertEquals(listOf(BleVoiceGatt.CMD_PHONE_MIC_FORCED), writes.toList())

            StandaloneAgentHost.voiceSourceModeResolver = { VoiceSourceMode.AUTO }
            StandaloneAgentHost.handleLinkTransition(session, "reconnected")
            val autoDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3)
            while (writes.size < 2 && System.nanoTime() < autoDeadline) {
                Thread.sleep(10)
            }
            assertEquals(
                listOf(BleVoiceGatt.CMD_PHONE_MIC_FORCED, BleVoiceGatt.CMD_PHONE_MIC_AUTO),
                writes.toList(),
            )
        } finally {
            session.close()
            runtime.shutdown()
            StandaloneAgentHost.resetForTest()
        }
    }

    @Test
    fun `connection bind syncs forced phone mic byte from saved config`() {
        val app = RuntimeEnvironment.getApplication()
        StandaloneAgentHost.voiceSourceModeResolver = { VoiceSourceMode.PHONE }
        val writes = CopyOnWriteArrayList<Byte>()
        val done = CountDownLatch(1)
        val runtime = recordingVoiceRuntime(writes, done)
        val transport = BleGattTransport(app)
        val session = BleBridgeSession(transport, BleDeviceDiscovery(app), "tok") {}
        try {
            StandaloneAgentHost.installTestVoiceRuntime(runtime)
            ReflectionHelpers.callInstanceMethod<Any>(
                StandaloneAgentHost,
                "bindConnectedSessionLocked",
                ReflectionHelpers.ClassParameter.from(android.content.Context::class.java, app),
                ReflectionHelpers.ClassParameter.from(BleBridgeSession::class.java, session),
                ReflectionHelpers.ClassParameter.from(BleGattTransport::class.java, transport),
            )
            assertTrue("连接建立必须按已保存配置下发收音源模式", done.await(3, TimeUnit.SECONDS))
            assertEquals(listOf(BleVoiceGatt.CMD_PHONE_MIC_FORCED), writes.toList())

            StandaloneAgentHost.voiceSourceModeResolver = { VoiceSourceMode.AUTO }
            ReflectionHelpers.callInstanceMethod<Any>(
                StandaloneAgentHost,
                "bindConnectedSessionLocked",
                ReflectionHelpers.ClassParameter.from(android.content.Context::class.java, app),
                ReflectionHelpers.ClassParameter.from(BleBridgeSession::class.java, session),
                ReflectionHelpers.ClassParameter.from(BleGattTransport::class.java, transport),
            )
            val autoDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3)
            while (writes.size < 2 && System.nanoTime() < autoDeadline) {
                Thread.sleep(10)
            }
            assertEquals(
                listOf(BleVoiceGatt.CMD_PHONE_MIC_FORCED, BleVoiceGatt.CMD_PHONE_MIC_AUTO),
                writes.toList(),
            )
        } finally {
            session.close()
            runtime.shutdown()
            StandaloneAgentHost.resetForTest()
        }
    }

    private fun audioPacket(flags: Int, seq: Int, payload: ByteArray = ByteArray(0)): ByteArray {
        val out = ByteArray(8 + payload.size)
        out[0] = 'A'.code.toByte()
        out[1] = 'F'.code.toByte()
        out[2] = 1
        out[3] = flags.toByte()
        out[4] = (seq and 0xFF).toByte()
        out[5] = ((seq shr 8) and 0xFF).toByte()
        out[6] = (payload.size and 0xFF).toByte()
        out[7] = ((payload.size shr 8) and 0xFF).toByte()
        payload.copyInto(out, 8)
        return out
    }

}
