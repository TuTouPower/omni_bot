package com.obot.app.api

import android.net.nsd.NsdManager
import android.os.Looper
import com.obot.app.agent.AgentConfig
import com.obot.app.agent.InMemorySecretStore
import com.obot.app.agent.LocalAgentStore
import com.obot.app.agent.PeripheralStatusSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class LanDiscoveryTest {
    private val app get() = RuntimeEnvironment.getApplication()

    @After
    fun resetDiscovery() {
        OpenApiServiceHost.resetForTest()
    }
    private class RecordingRegistry : DiscoverableServiceRegistry {
        data class Registration(val instanceName: String, val type: String, val port: Int, val txt: Map<String, String>)

        val registrations = mutableListOf<Registration>()
        val events = mutableListOf<String>()

        override fun register(instanceName: String, serviceType: String, port: Int, txt: Map<String, String>) {
            events += "register:$instanceName"
            registrations += Registration(instanceName, serviceType, port, txt)
        }

        override fun unregister() {
            events += "unregister"
        }
    }

    private fun identity(
        name: String = "#01号机",
        link: String = LanDiscoveryTxt.LINK_USB_CDC,
        peripheral: String = "AI Fei-84C7BB",
    ) = DiscoveryIdentity(
        deviceId = "0123456789abcdef0123456789abcdef",
        deviceName = name,
        port = 8765,
        edition = LanDiscoveryTxt.EDITION_STANDALONE,
        peripheral = peripheral,
        link = link,
    )

    @Test
    fun `txt records carry device identity link and peripheral marker`() {
        val txt = LanDiscoveryTxt.txt(identity())
        assertEquals("0123456789abcdef0123456789abcdef", txt[LanDiscoveryTxt.KEY_DEVICE_ID])
        assertEquals("#01号机", txt[LanDiscoveryTxt.KEY_DEVICE_NAME])
        assertFalse("分组键已随 t0181 移除", txt.containsKey("device_group"))
        assertEquals("8765", txt[LanDiscoveryTxt.KEY_PORT])
        assertEquals(LanDiscoveryTxt.EDITION_STANDALONE, txt[LanDiscoveryTxt.KEY_EDITION])
        assertEquals(LanDiscoveryTxt.LINK_USB_CDC, txt[LanDiscoveryTxt.KEY_LINK])
        assertEquals("AI Fei-84C7BB", txt[LanDiscoveryTxt.KEY_PERIPHERAL])

        val unbound = LanDiscoveryTxt.txt(identity(link = LanDiscoveryTxt.LINK_NONE, peripheral = LanDiscoveryTxt.PERIPHERAL_NONE))
        assertEquals(LanDiscoveryTxt.PERIPHERAL_NONE, unbound[LanDiscoveryTxt.KEY_PERIPHERAL])
        assertEquals(LanDiscoveryTxt.LINK_NONE, unbound[LanDiscoveryTxt.KEY_LINK])
    }

    @Test
    fun `instance name follows device name and falls back for blank`() {
        assertEquals("#01号机", LanDiscoveryTxt.instanceName("#01号机"))
        assertEquals("#01号机", LanDiscoveryTxt.instanceName("  #01号机  "))
        assertEquals("obot", LanDiscoveryTxt.instanceName("   "))
        assertEquals(LanDiscoveryTxt.SERVICE_TYPE, "_obot._tcp")
    }

    @Test
    fun `publisher registers while enabled and unregisters when disabled`() {
        val registry = RecordingRegistry()
        val publisher = LanDiscoveryPublisher(registry)
        publisher.sync(identity())
        assertTrue(publisher.isPublished())
        assertEquals(1, registry.registrations.size)
        assertEquals("#01号机", registry.registrations[0].instanceName)
        assertEquals("_obot._tcp", registry.registrations[0].type)
        assertEquals(8765, registry.registrations[0].port)

        publisher.sync(null)
        assertFalse(publisher.isPublished())
        assertEquals(listOf("register:#01号机", "unregister"), registry.events)

        // 重复关闭不得再次注销。
        publisher.sync(null)
        assertEquals(listOf("register:#01号机", "unregister"), registry.events)
    }

    @Test
    fun `rename and link change re-register while identical identity is deduplicated`() {
        val registry = RecordingRegistry()
        val publisher = LanDiscoveryPublisher(registry)
        publisher.sync(identity())
        publisher.sync(identity())
        assertEquals(1, registry.registrations.size)
        assertEquals(1, publisher.publishedGeneration())

        publisher.sync(identity(name = "#02号机"))
        assertEquals(2, registry.registrations.size)
        assertEquals("#02号机", registry.registrations.last().instanceName)
        assertEquals("unregister", registry.events[1])

        publisher.sync(identity(name = "#02号机", link = LanDiscoveryTxt.LINK_BLE_GATT, peripheral = "AA:BB:CC:DD:EE:FF"))
        assertEquals(3, registry.registrations.size)
        assertEquals(LanDiscoveryTxt.LINK_BLE_GATT, registry.registrations.last().txt[LanDiscoveryTxt.KEY_LINK])
        assertEquals("AA:BB:CC:DD:EE:FF", registry.registrations.last().txt[LanDiscoveryTxt.KEY_PERIPHERAL])

        publisher.stop()
        assertFalse(publisher.isPublished())
        assertEquals("unregister", registry.events.last())
    }

    @Test
    fun `peripheral identity prefers connected device then bonded fallback then none`() {
        val connected = com.obot.app.agent.PeripheralStatusSnapshot(
            connected = true,
            deviceAddress = "AA:BB:CC:DD:EE:FF",
            deviceName = "AI Fei-112233",
            transport = com.obot.app.bridge.ControlTransport.BLE_GATT,
        )
        assertEquals("AI Fei-112233", peripheralIdentityOf(connected) { "fallback" })
        assertEquals(LanDiscoveryTxt.LINK_BLE_GATT, peripheralLinkOf(connected))

        // board_id 优先于广播名与 MAC（USB 直连无广播名时亦可回读板号）。
        val usbBoard = connected.copy(deviceName = "", boardId = "AI Fei-84C7BB")
        assertEquals("AI Fei-84C7BB", peripheralIdentityOf(usbBoard) { "fallback" })
        val both = connected.copy(boardId = "AI Fei-84C7BB")
        assertEquals("AI Fei-84C7BB", peripheralIdentityOf(both) { "fallback" })

        // 已绑板号解析：快照身份命中候选优先于首个候选；无名候选由 MAC 派生。
        val adapter = android.bluetooth.BluetoothAdapter.getDefaultAdapter()
        val devA = adapter.getRemoteDevice("AA:BB:CC:DD:EE:FF")
        shadowOf(devA).setName("AI Fei-112233")
        val devB = adapter.getRemoteDevice("11:22:33:44:55:66")
        shadowOf(devB).setName("AI Fei-445566")
        val byAddress = com.obot.app.agent.PeripheralStatusSnapshot(
            connected = false,
            deviceAddress = "11:22:33:44:55:66",
        )
        assertEquals(
            "AI Fei-445566",
            com.obot.app.agent.resolveBondedBoardId(byAddress, listOf(devA, devB)),
        )
        assertEquals(
            "AI Fei-112233",
            com.obot.app.agent.resolveBondedBoardId(
                com.obot.app.agent.PeripheralStatusSnapshot(connected = false),
                listOf(devA, devB),
            ),
        )
        assertEquals("AI Fei-DDEEFF", com.obot.app.agent.deriveBoardIdFromMac("AA:BB:CC:DD:EE:FF"))
        assertEquals("", com.obot.app.agent.deriveBoardIdFromMac(""))
        assertEquals("", com.obot.app.agent.deriveBoardIdFromMac("not-a-mac"))

        val addressOnly = connected.copy(deviceName = "")
        assertEquals("AA:BB:CC:DD:EE:FF", peripheralIdentityOf(addressOnly))
        assertEquals(
            "AI Fei-BONDED",
            peripheralIdentityOf(com.obot.app.agent.PeripheralStatusSnapshot()) { "AI Fei-BONDED" },
        )
        assertEquals(
            LanDiscoveryTxt.PERIPHERAL_NONE,
            peripheralIdentityOf(com.obot.app.agent.PeripheralStatusSnapshot()) { null },
        )
        assertEquals(
            LanDiscoveryTxt.LINK_USB_CDC,
            peripheralLinkOf(
                com.obot.app.agent.PeripheralStatusSnapshot(
                    connected = true,
                    transport = com.obot.app.bridge.ControlTransport.USB_CDC,
                ),
            ),
        )
        assertEquals(
            LanDiscoveryTxt.PERIPHERAL_NONE,
            peripheralIdentityOf(com.obot.app.agent.PeripheralStatusSnapshot()) { "" },
        )
    }

    @Test
    fun `instance name and txt values truncate by utf8 bytes at code point boundaries`() {
        // 40 个汉字 = 120 字节，必须按 63 字节（21 个汉字）截断且不留半个字符。
        val longName = "机".repeat(40)
        val instance = LanDiscoveryTxt.instanceName(longName)
        assertTrue(instance.toByteArray(Charsets.UTF_8).size <= 63)
        assertEquals("机".repeat(21), instance)

        // 4 字节 emoji 不得被截成半个。
        val mixed = LanDiscoveryTxt.truncateUtf8("a" + "😀".repeat(20), 63)
        assertEquals("a" + "😀".repeat(15), mixed)
        assertTrue(mixed.toByteArray(Charsets.UTF_8).size <= 63)
        assertFalse(mixed.contains("\uFFFD"))

        val longTxt = LanDiscoveryTxt.txt(
            identity(peripheral = "P".repeat(400)),
        )
        assertTrue(longTxt.getValue(LanDiscoveryTxt.KEY_PERIPHERAL).toByteArray(Charsets.UTF_8).size <= 255)
    }

    @Test
    fun `nsd registry surfaces registration failure and retries once`() {
        val states = mutableListOf<Pair<DiscoveryState, String?>>()
        val registry = NsdManagerRegistry(
            app,
            managerProvider = { null },
            onState = { state, detail -> states += state to detail },
            retryDelayMs = 0L,
        )
        registry.register("n", LanDiscoveryTxt.SERVICE_TYPE, 8765, emptyMap())
        org.robolectric.shadows.ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        // 失败必须被上报（不得静默），并恰好重试一次。
        assertEquals(
            listOf(DiscoveryState.REGISTER_FAILED, DiscoveryState.REGISTER_FAILED),
            states.map { it.first },
        )
        assertTrue(states.first().second.orEmpty().contains("NsdManager"))
    }

    @Test
    fun `discovery controller registers refreshes on rename and unregisters on stop`() {
        val registry = RecordingRegistry()
        val store = discoveryStore(name = "A")
        var name = "A"
        val peripheralStates = MutableStateFlow(PeripheralStatusSnapshot())
        val controller = DiscoveryController(
            publisherFactory = { LanDiscoveryPublisher(registry) },
            identityProvider = { DiscoveryIdentity(deviceId = "id-1", deviceName = name, port = 8765) },
            peripheralStates = peripheralStates,
            scopeFactory = { CoroutineScope(SupervisorJob() + Dispatchers.Unconfined) },
        )

        controller.start(app, store)
        assertTrue(controller.isPublished())
        assertEquals("A", registry.registrations.last().instanceName)

        name = "B"
        controller.refresh(store)
        assertEquals("B", registry.registrations.last().instanceName)
        assertEquals(listOf("register:A", "unregister", "register:B"), registry.events)

        controller.stop()
        assertFalse(controller.isPublished())
        assertEquals("unregister", registry.events.last())

        // 停止后迟到的刷新/状态发射不得重新注册。
        val registrations = registry.registrations.size
        name = "C"
        controller.refresh(store)
        peripheralStates.value = PeripheralStatusSnapshot(connected = true)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(registrations, registry.registrations.size)
        assertEquals("unregister", registry.events.last())
    }

    @Test
    fun `service host wiring registers on start refreshes after runtime rename and unregisters on stop`() {
        val registry = RecordingRegistry()
        val store = discoveryStore(name = "A")
        val controller = DiscoveryController(
            publisherFactory = { LanDiscoveryPublisher(registry) },
            identityProvider = { OpenApiServiceHost.discoveryIdentity(it) },
            peripheralStates = MutableStateFlow(PeripheralStatusSnapshot()),
            scopeFactory = { CoroutineScope(SupervisorJob() + Dispatchers.Unconfined) },
        )
        OpenApiServiceHost.discovery = controller

        controller.start(app, store)
        assertEquals("A", registry.registrations.last().instanceName)

        // 生产接线：PATCH /v1/device 落盘后必须触发一次广播重注册。
        val runtime = StandaloneOpenApiRuntime(app, store)
        assertNotNull(runtime.saveDeviceIdentity { it.withDeviceName("B") })
        assertEquals("B", registry.registrations.last().instanceName)
        assertFalse(registry.registrations.last().txt.containsKey("device_group"))

        OpenApiServiceHost.stop()
        assertFalse(controller.isPublished())
        assertEquals("unregister", registry.events.last())
    }

    @Test
    fun `service host sync starts discovery when enabled and stops it when disabled`() {
        val registry = RecordingRegistry()
        val controller = DiscoveryController(
            publisherFactory = { LanDiscoveryPublisher(registry) },
            identityProvider = { OpenApiServiceHost.discoveryIdentity(it) },
            peripheralStates = MutableStateFlow(PeripheralStatusSnapshot()),
            scopeFactory = { CoroutineScope(SupervisorJob() + Dispatchers.Unconfined) },
        )
        OpenApiServiceHost.discovery = controller
        OpenApiServiceHost.accessibilityBoundProbe = { true }
        val store = discoveryStore(name = "A")

        // 生产接线：开启 → sync 必须真正启动 mDNS 注册（删掉 sync 里的 startDiscovery 该用例即红）。
        assertTrue(OpenApiServiceHost.sync(app, store))
        assertTrue(controller.isPublished())
        assertEquals(listOf("register:A"), registry.events)

        // 关闭 → sync 必须停止监听并注销广播。
        store.saveConfig(store.loadConfig().copy(apiEnabled = false))
        assertFalse(OpenApiServiceHost.sync(app, store))
        assertFalse(controller.isPublished())
        assertEquals("unregister", registry.events.last())
        assertEquals(listOf("register:A", "unregister"), registry.events)
    }

    @Test
    fun `nsd unregister keeps listener when unregister throws and late registration is revoked`() {
        val states = mutableListOf<DiscoveryState>()
        val listeners = mutableListOf<NsdManager.RegistrationListener>()
        var unregisterAttempts = 0
        var shouldThrow = true
        val host = object : NsdRegistrationHost {
            override fun registerService(
                serviceInfo: android.net.nsd.NsdServiceInfo,
                protocolType: Int,
                listener: NsdManager.RegistrationListener,
            ) {
                listeners += listener
            }

            override fun unregisterService(listener: NsdManager.RegistrationListener) {
                unregisterAttempts++
                if (shouldThrow) throw IllegalArgumentException("listener not registered")
            }
        }
        val registry = NsdManagerRegistry(
            app,
            managerProvider = { host },
            onState = { state, _ -> states += state },
            retryDelayMs = 0L,
        )

        registry.register("n", LanDiscoveryTxt.SERVICE_TYPE, 8765, emptyMap())
        org.robolectric.shadows.ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertEquals(1, listeners.size)
        // 开启后立即关闭：注册尚未进入待注销表时注销会抛异常，必须保留引用并重试一次。
        registry.unregister()
        org.robolectric.shadows.ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertEquals("注销失败后必须补一次重试", 2, unregisterAttempts)
        assertTrue(states.contains(DiscoveryState.UNREGISTER_FAILED))

        // 迟到的注册成功必须立刻撤销，避免丢弃 listener 后广播无人回收。
        shouldThrow = false
        listeners.single().onServiceRegistered(android.net.nsd.NsdServiceInfo().apply { serviceName = "n" })
        assertEquals("迟到注册成功必须立即注销", 3, unregisterAttempts)
    }

    private fun discoveryStore(name: String): LocalAgentStore {
        val store = LocalAgentStore(app, InMemorySecretStore())
        store.saveConfig(
            AgentConfig(
                apiEnabled = true,
                apiPort = 8765,
                deviceId = "id-1",
                deviceName = name,
            ),
        )
        return store
    }
}
