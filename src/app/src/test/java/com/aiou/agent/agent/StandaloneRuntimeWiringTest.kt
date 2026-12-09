package com.aiou.agent.agent

import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.hardware.input.InputManager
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
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter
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
    fun `BleBridgeSession reconnect runs beforeReconnectAttempt before each connect attempt and ends reconnect_failed`() {
        val app = RuntimeEnvironment.getApplication()
        val adapter = app.getSystemService(BluetoothManager::class.java).adapter
        val fakeDevice = adapter.getRemoteDevice("AA:BB:CC:DD:EE:FF")
        val transport = com.aiou.agent.bridge.BleGattTransport(app)
        val discovery = com.aiou.agent.bridge.BleDeviceDiscovery(app)
        val order = CopyOnWriteArrayList<String>()
        val hookDevices = CopyOnWriteArrayList<android.bluetooth.BluetoothDevice>()
        val states = CopyOnWriteArrayList<String>()
        val session = com.aiou.agent.bridge.BleBridgeSession(
            transport = transport,
            discovery = discovery,
            token = "tok",
            onStateChanged = { states.add(it) },
            reconnectDelayMs = 10L,
            resolveReconnectDevice = { fakeDevice },
            connectTransport = {
                order.add("connect")
                false
            },
            beforeReconnectAttempt = { device ->
                hookDevices.add(device)
                order.add("before")
            },
        )
        try {
            transport.onDisconnected?.invoke()
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3)
            while (!states.contains("reconnect_failed") && System.nanoTime() < deadline) {
                Thread.sleep(10)
            }
            assertEquals(listOf("disconnected", "reconnect_failed"), states.toList())
            val expected = mutableListOf<String>()
            repeat(BleControlGatt.MAX_RECONNECT_ATTEMPTS) {
                expected += listOf("before", "connect")
            }
            assertEquals("每次重连尝试必须先执行 beforeReconnectAttempt 再建连", expected, order.toList())
            assertEquals(
                "beforeReconnectAttempt 必须且只能收到解析出的设备（回调内断言会被生产 runCatching 吞没，故在测试线程断言）",
                List(BleControlGatt.MAX_RECONNECT_ATTEMPTS) { fakeDevice },
                hookDevices.toList(),
            )
        } finally {
            session.close()
        }
    }

    @Test
    fun `handleLinkTransition wiring covers pending rejection retry and current-session disconnect`() {
        val app = RuntimeEnvironment.getApplication()
        val discovery = com.aiou.agent.bridge.BleDeviceDiscovery(app)
        val ready = PeripheralStatusSnapshot(
            connected = true,
            mode = HidMode.BLE_ABS,
            hidReady = true,
            bleHidReady = true,
        )

        fun newSession(): Pair<com.aiou.agent.bridge.BleBridgeSession, com.aiou.agent.bridge.BleGattTransport> {
            val transport = com.aiou.agent.bridge.BleGattTransport(app)
            val session = com.aiou.agent.bridge.BleBridgeSession(transport, discovery, "tok") { }
            return session to transport
        }

        fun markClientOnline(
            session: com.aiou.agent.bridge.BleBridgeSession,
            transport: com.aiou.agent.bridge.BleGattTransport,
        ) {
            ReflectionHelpers.getField<java.util.concurrent.atomic.AtomicBoolean>(
                transport,
                "connected",
            ).set(true)
            ReflectionHelpers.setField(
                transport,
                "writeCharacteristic",
                BluetoothGattCharacteristic(
                    BleControlGatt.WRITE_UUID,
                    BluetoothGattCharacteristic.PROPERTY_WRITE,
                    0,
                ),
            )
            ReflectionHelpers.setField(session.client, "authenticated", true)
        }

        assertTrue(
            StandaloneAgentHost.shouldRetryConnectAfterRefresh(
                PeripheralStatusSnapshot(connected = true, hidReady = false, mode = HidMode.BLE_REL),
                otaInProgress = false,
            ),
        )
        assertFalse(
            StandaloneAgentHost.shouldRetryConnectAfterRefresh(
                PeripheralStatusSnapshot(connected = true, hidReady = true, mode = HidMode.BLE_REL),
                otaInProgress = false,
            ),
        )
        assertFalse(
            StandaloneAgentHost.shouldRetryConnectAfterRefresh(
                PeripheralStatusSnapshot(connected = true, hidReady = false, mode = HidMode.USB_ABS),
                otaInProgress = false,
            ),
        )
        assertFalse(
            StandaloneAgentHost.shouldRetryConnectAfterRefresh(
                PeripheralStatusSnapshot(connected = true, hidReady = false, mode = HidMode.BLE_REL),
                otaInProgress = true,
            ),
        )

        val (sessionA, transportA) = newSession()
        val (sessionB, transportB) = newSession()
        try {
            // 阶段 A：当前会话重连先发布校验中 pending；随后会话被替换且 A 链路变在线，
            // A 的异步刷新在任何时序下都必须被拒绝（离线或会话不匹配），pending 保持不变。
            StandaloneAgentHost.installTestPeripheral(sessionA.client, snapshot = ready)
            ReflectionHelpers.setField(StandaloneAgentHost, "session", sessionA)
            StandaloneAgentHost.handleLinkTransition(sessionA, "reconnected")
            val pending = StandaloneAgentHost.peripheralState.value
            assertTrue(pending.connected)
            assertFalse("重连后必须先进入校验中而非沿用绿色就绪", pending.hidReady || pending.bleHidReady)
            assertEquals("正在校验外设输入通道…", pending.lastError)

            ReflectionHelpers.setField(StandaloneAgentHost, "session", sessionB)
            markClientOnline(sessionA, transportA)
            var rejectionViolated = false
            val settleDeadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(1500)
            while (System.nanoTime() < settleDeadline) {
                if (StandaloneAgentHost.peripheralState.value.lastError != "正在校验外设输入通道…") {
                    rejectionViolated = true
                    break
                }
                Thread.sleep(25)
            }
            assertFalse("过期会话的异步刷新必须被拒绝，状态保持 pending", rejectionViolated)

            // 阶段 B：B 为当前会话且链路在线，刷新回写后因未就绪经生产入口再次 connectPeripheral；
            // 无已配对设备时终态为未连接并给出配对提示，与 pending 明确可区分。
            ReflectionHelpers.setField(StandaloneAgentHost, "lastAppContext", app)
            ReflectionHelpers.setField(StandaloneAgentHost, "connectedHidToken", "tok-1")
            markClientOnline(sessionB, transportB)
            StandaloneAgentHost.handleLinkTransition(sessionB, "reconnected")
            assertEquals(
                "正在校验外设输入通道…",
                StandaloneAgentHost.peripheralState.value.lastError,
            )
            var retryDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (System.nanoTime() < retryDeadline) {
                val now = StandaloneAgentHost.peripheralState.value
                if (!now.connected && now.lastError?.contains("配对 AI Fei Bluetooth HID") == true) break
                Thread.sleep(25)
            }
            val afterRetry = StandaloneAgentHost.peripheralState.value
            assertTrue(
                "刷新未就绪必须触发再次 connectPeripheral（终态应为配对提示），实际=${afterRetry.lastError}",
                !afterRetry.connected && afterRetry.lastError?.contains("配对 AI Fei Bluetooth HID") == true,
            )

            // 阶段 C：当前会话 disconnected 接线发布断连快照；过期会话不污染。
            val (sessionC, _) = newSession()
            StandaloneAgentHost.installTestPeripheral(sessionC.client, snapshot = ready)
            ReflectionHelpers.setField(StandaloneAgentHost, "session", sessionC)
            StandaloneAgentHost.handleLinkTransition(sessionC, "disconnected")
            val dropped = StandaloneAgentHost.peripheralState.value
            assertFalse(dropped.connected)
            assertFalse(dropped.hidReady || dropped.bleHidReady)
            assertEquals("外设已断开（disconnected）", dropped.linkSummary)
            StandaloneAgentHost.handleLinkTransition(sessionA, "disconnected")
            assertEquals(
                "外设已断开（disconnected）",
                StandaloneAgentHost.peripheralState.value.linkSummary,
            )
            sessionC.close()
        } finally {
            sessionA.close()
            sessionB.close()
        }
    }

    @Test
    fun `beforeReconnectHook yields for system HOGP only while input unmounted`() {
        val app = RuntimeEnvironment.getApplication()
        val adapter = app.getSystemService(BluetoothManager::class.java).adapter
        val device = adapter.getRemoteDevice("AA:BB:CC:DD:EE:FF")
        var mounted = false
        var slept = 0L
        val coordinator = com.aiou.agent.bridge.BleHogpCoordinator(
            policy = com.aiou.agent.bridge.BleHogpPolicy(
                hogpPriorityYieldMs = 120L,
                pollIntervalMs = 100L,
            ),
            isHidInputMounted = { mounted },
            sleeper = { slept += it },
        )
        val hook = StandaloneAgentHost.beforeReconnectHook(app, coordinator)
        hook(device)
        assertEquals("未挂载时生产钩子必须让出 HOGP 窗口", 120L, slept)
        mounted = true
        hook(device)
        assertEquals("已挂载时生产钩子不得再等待", 120L, slept)
    }

    @Test
    fun `registered InputDeviceListener drives system hid readiness refresh and unregisters on session close`() {
        var mounted = true
        StandaloneAgentHost.hidInputMountedChecker = { mounted }
        val tx = RecordingTransport()
        val client = BleHidClient(tx, "tok").apply { connect() }
        val ready = PeripheralStatusSnapshot(
            connected = true,
            mode = HidMode.BLE_ABS,
            hidReady = true,
            bleHidReady = true,
        )
        StandaloneAgentHost.installTestPeripheral(client, snapshot = ready)

        fun registeredInputListeners(): List<InputManager.InputDeviceListener> {
            // InputManagerGlobal 的监听登记结构随版本变化（列表/稀疏数组/委托包装），
            // 以对象图递归统一查找所有 InputDeviceListener 实例。
            val found = mutableListOf<InputManager.InputDeviceListener>()
            val visited = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Any, Boolean>())
            fun visit(value: Any?, depth: Int) {
                if (value == null || depth > 6 || !visited.add(value)) return
                when (value) {
                    is InputManager.InputDeviceListener -> found += value
                    is Map<*, *> -> {
                        value.keys.forEach { visit(it, depth + 1) }
                        value.values.forEach { visit(it, depth + 1) }
                    }
                    is Iterable<*> -> value.forEach { visit(it, depth + 1) }
                    is Array<*> -> value.forEach { visit(it, depth + 1) }
                    else -> {
                        val pkg = value.javaClass.name
                        if (pkg.startsWith("android.") || pkg.startsWith("com.android.")) {
                            var cls: Class<*>? = value.javaClass
                            while (cls != null && cls != Any::class.java) {
                                for (field in cls.declaredFields) {
                                    try {
                                        field.isAccessible = true
                                        visit(field.get(value), depth + 1)
                                    } catch (_: Exception) {
                                        // 跳过不可读字段
                                    }
                                }
                                cls = cls.superclass
                            }
                        }
                    }
                }
            }
            val app = RuntimeEnvironment.getApplication()
            visit(app.getSystemService(Context.INPUT_SERVICE), 0)
            val globalClass = runCatching {
                Class.forName("android.hardware.input.InputManagerGlobal")
            }.getOrNull()
            val globalInstance = globalClass?.getDeclaredMethod("getInstance")?.apply {
                isAccessible = true
            }?.invoke(null)
            visit(globalInstance, 0)
            return found
        }

        StandaloneAgentHost.registerInputDeviceMonitorLocked(RuntimeEnvironment.getApplication())
        val listener = ReflectionHelpers.getField<Any>(StandaloneAgentHost, "registeredInputListener")
        assertTrue("输入设备监听必须完成注册", listener is InputManager.InputDeviceListener)
        val inputListener = listener as InputManager.InputDeviceListener
        assertTrue(
            "InputManager 层面必须登记该监听，实际=${registeredInputListeners()}",
            registeredInputListeners().contains(inputListener),
        )

        mounted = false
        inputListener.onInputDeviceRemoved(1)
        assertFalse(
            "系统输入设备移除回调必须刷新为未就绪",
            StandaloneAgentHost.peripheralState.value.hidReady,
        )
        mounted = true
        inputListener.onInputDeviceAdded(1)
        assertTrue(
            "系统输入设备添加回调必须恢复就绪",
            StandaloneAgentHost.peripheralState.value.hidReady,
        )

        StandaloneAgentHost.installTestPeripheral(client, snapshot = ready)
        assertTrue(
            "会话关闭必须注销输入设备监听（字段）",
            ReflectionHelpers.getField<Any?>(StandaloneAgentHost, "registeredInputListener") == null,
        )
        assertFalse(
            "会话关闭必须从 InputManager 注销该监听，实际=${registeredInputListeners()}",
            registeredInputListeners().contains(inputListener),
        )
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
