package com.aiou.agent.bridge

import com.aiou.agent.agent.testAgentConfig
import android.content.Intent
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.aiou.agent.R
import com.aiou.agent.agent.AgentConfig
import com.aiou.agent.agent.InMemorySecretStore
import com.aiou.agent.agent.LocalAgentRuntime
import com.aiou.agent.agent.LocalAgentStore
import com.aiou.agent.agent.PeripheralStatusSnapshot
import com.aiou.agent.agent.canApplyReconnectedRefresh
import com.aiou.agent.agent.disconnectedPeripheralSnapshot
import com.aiou.agent.agent.reconnectedPendingSnapshot
import com.aiou.agent.agent.RunResult
import com.aiou.agent.agent.StandaloneAgentHost
import com.aiou.agent.executor.BleAbsProbe
import com.aiou.agent.executor.BleAbsProbeOutcome
import com.aiou.agent.executor.BlePointerPolicy
import com.aiou.agent.executor.BlePointerPreferenceStore
import com.aiou.agent.executor.ExecutorAborted
import com.aiou.agent.executor.PointerExecutor
import com.aiou.agent.service.SharingState
import com.aiou.agent.service.StandbyMode
import com.aiou.agent.ui.AgentSettingsActivity
import com.aiou.agent.ui.ChatStreamRenderer
import com.aiou.agent.ui.DisabledTtsHealthProbe
import com.aiou.agent.ui.MainActivity
import com.aiou.agent.ui.QuickFixAction
import com.aiou.agent.ui.ReadinessCollector
import com.aiou.agent.ui.ReadinessDiagnostics
import com.aiou.agent.ui.ReadinessSeverity
import com.aiou.agent.ui.SettingsUiBuilder
import com.aiou.agent.ui.TtsHealthProbe
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class BleHogpReadinessAndReconnectTest {

    private class MutableBleTransport(
        var mode: String = "ble_rel",
        var usb: String = "asleep",
        var ble: String = "unavailable",
        var mic: String? = null,
    ) : HidTransport {
        var linkState = LinkState.CONNECTED
        val sent = mutableListOf<String>()

        override fun write(line: String): String {
            if (line.startsWith("hello ")) return "ok hello"
            val id = line.substringBefore(' ')
            val cmd = line.substringAfter(' ')
            sent += cmd
            return when {
                cmd == "status" ->
                    """$id ok {"mode":"$mode","usb":"$usb","ble":"$ble","ble_abs":true,"path_guard":true,"keyboard":false,"ble_paired":true,"pairing_window_open":false,"pairing_window_remaining_sec":0${mic?.let { ",\"mic\":\"$it\"" } ?: ""}}"""
                cmd == "wake_list" -> """$id ok {"active":"nihaoxiaozhi","words":["nihaoxiaozhi"]}"""
                cmd == "ota_info" -> """$id ok {"version":"0.4.2","slot":"app0","state":"valid","rollback":false}"""
                else -> "$id ok"
            }
        }

        override fun state(): LinkState = linkState
        override fun close() { linkState = LinkState.DISCONNECTED }
    }

    private class MemoryPointerPrefStore : BlePointerPreferenceStore {
        var policy: BlePointerPolicy = BlePointerPolicy.AUTO
        val probes = mutableMapOf<String, BleAbsProbeOutcome>()
        override fun loadPolicy(): BlePointerPolicy = policy
        override fun savePolicy(policy: BlePointerPolicy) { this.policy = policy }
        override fun loadDeviceProbe(deviceKey: String): BleAbsProbeOutcome =
            probes[deviceKey] ?: BleAbsProbeOutcome.UNKNOWN
        override fun saveDeviceProbe(deviceKey: String, outcome: BleAbsProbeOutcome) {
            probes[deviceKey] = outcome
        }
        override fun clearDeviceProbe(deviceKey: String) { probes.remove(deviceKey) }
        override fun clearAllDeviceProbes() { probes.clear() }
    }

    private val readyTts = object : TtsHealthProbe {
        override fun isEngineReady(): Boolean = true
        override fun isChineseOfflineAvailable(): Boolean = true
        override fun speakTestPhrase(text: String, onDone: () -> Unit, onError: (String) -> Unit) = onDone()
        override fun shutdown() = Unit
    }

    @Before
    fun setUp() {
        StandaloneAgentHost.resetForTest()
        MainActivity.secretStoreFactory = null
        MainActivity.ttsProbeFactory = { _, _ -> readyTts }
        AgentSettingsActivity.secretStoreFactory = null
    }

    @After
    fun tearDown() {
        StandaloneAgentHost.resetForTest()
        MainActivity.secretStoreFactory = null
        MainActivity.ttsProbeFactory = null
        AgentSettingsActivity.secretStoreFactory = null
    }

    @Test
    fun `AC-0001 live status json push transitions peripheral snapshot between split-brain and ble_abs ready`() {
        val tx = MutableBleTransport(mode = "ble_rel", usb = "asleep", ble = "unavailable")
        val client = BleHidClient(tx, "tok").apply { connect() }
        val initial = StandaloneAgentHost.buildConnectedPeripheralSnapshot(client)
        StandaloneAgentHost.installTestPeripheral(client, snapshot = initial)
        assertTrue(initial.connected)
        assertFalse(initial.hidReady)
        assertFalse(initial.bleHidReady)

        StandaloneAgentHost.applyLiveStatusJson(
            """{"mode":"ble_abs","usb":"asleep","ble":"ok","ble_abs":true,"path_guard":true,"keyboard":false,"ble_paired":true,"pairing_window_open":false,"pairing_window_remaining_sec":0}"""
        )
        val afterReady = StandaloneAgentHost.peripheralState.value
        assertTrue(afterReady.connected)
        assertTrue(afterReady.hidReady)
        assertTrue(afterReady.bleHidReady)
        assertEquals(HidMode.BLE_ABS, afterReady.mode)

        StandaloneAgentHost.applyLiveStatusJson(
            """{"mode":"ble_rel","usb":"asleep","ble":"unavailable","ble_abs":true,"path_guard":true,"keyboard":false,"ble_paired":true}"""
        )
        val afterDrop = StandaloneAgentHost.peripheralState.value
        assertTrue(afterDrop.connected)
        assertFalse(afterDrop.hidReady)
        assertFalse(afterDrop.bleHidReady)
    }

    @Test
    fun `AC-0002 split-brain peripheral shows honest amber warning across main settings checkup and blocks goal launch`() {
        val app = RuntimeEnvironment.getApplication()
        Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.BLUETOOTH_CONNECT)
        val secrets = InMemorySecretStore()
        val store = LocalAgentStore(app, secrets)
        store.saveConfig(
            testAgentConfig(
                vlmBaseUrl = "https://vlm.example.com",
                vlmApiKey = "vlm-k",
                vlmModel = "vlm-1",
                hidToken = "tok-1",
            )
        )
        MainActivity.secretStoreFactory = { secrets }
        AgentSettingsActivity.secretStoreFactory = { secrets }

        val tx = MutableBleTransport(mode = "ble_rel", usb = "asleep", ble = "unavailable")
        val client = BleHidClient(tx, "tok-1").apply { connect() }
        val splitSnap = StandaloneAgentHost.buildConnectedPeripheralSnapshot(client)
        StandaloneAgentHost.installTestPeripheral(client, snapshot = splitSnap)

        val input = ReadinessCollector.collect(
            context = app,
            serviceState = SharingState(connected = true, sharing = true, standbyMode = StandbyMode.STANDALONE),
            peripheral = splitSnap,
            config = store.loadConfig(),
            localDataError = null,
            ttsProbe = readyTts,
        )
        val report = ReadinessDiagnostics.evaluate(input)
        val linkItem = report.item("peripheral_link")!!
        assertFalse("控制已连但 HID 未就绪绝不可判为绿灯", linkItem.ready)
        assertEquals(ReadinessSeverity.WARNING, linkItem.severity)
        assertEquals(QuickFixAction.RECONNECT_PERIPHERAL, linkItem.fixAction)

        val main = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        assertEquals("输入未就绪", main.findViewById<TextView>(R.id.tvEspBadgeText).text.toString())
        val alertStack = main.findViewById<LinearLayout>(R.id.llAlertStack)
        val alertRow = alertStack.findViewWithTag<LinearLayout>(ChatStreamRenderer.TAG_ALERT_ROW_PREFIX + "peripheral_link")
        assertTrue("主页告警栏必须显式提示输入通道未就绪", alertRow != null)
        val fixBtn = alertStack.findViewWithTag<TextView>(ChatStreamRenderer.TAG_ALERT_FIX_PREFIX + "peripheral_link")
        assertEquals("恢复输入", fixBtn?.text?.toString())

        val settings = Robolectric.buildActivity(AgentSettingsActivity::class.java).setup().get()
        val espRow = settings.findViewById<LinearLayout>(R.id.llGroupPeripheral)
            .findViewWithTag<LinearLayout>(SettingsUiBuilder.TAG_ROW_ESP_CONN)
        fun collectTexts(v: android.view.View): List<String> = when (v) {
            is TextView -> listOf(v.text.toString())
            is android.view.ViewGroup -> (0 until v.childCount).flatMap { collectTexts(v.getChildAt(it)) }
            else -> emptyList()
        }
        val espSummaryText = collectTexts(espRow).joinToString(" | ")
        assertTrue("设置页连接状态必须提示输入未就绪，实际=$espSummaryText", espSummaryText.contains("输入未就绪"))
        assertTrue(settings.findViewById<TextView>(R.id.tvPeripheralStatus).text.toString().contains("输入未就绪"))

        settings.findViewById<Button>(R.id.btnOpenSystemBluetooth).performClick()
        val nextIntent: Intent? = Shadows.shadowOf(settings).nextStartedActivity
        assertEquals(Settings.ACTION_BLUETOOTH_SETTINGS, nextIntent?.action)

        var runnerCalled = false
        val statuses = mutableListOf<String>()
        val result = StandaloneAgentHost.runManagedGoal(
            appContext = app,
            goal = "打开设置",
            store = store,
            onStatus = { statuses += it },
            notifyVoiceFollowUp = false,
            runner = { _, _, _, _, _, _, _ ->
                runnerCalled = true
                RunResult(LocalAgentRuntime.STATUS_FINISHED, 1)
            },
        )
        assertEquals(LocalAgentRuntime.STATUS_BLOCKED_EXECUTION, result.status)
        assertFalse("HID 未就绪时绝不可进入多模态推理循环", runnerCalled)
        assertTrue(result.blockedReason.contains("输入通道未就绪"))
    }

    @Test
    fun `AC-0003 PointerExecutor aborts without poisoning BleAbsProbeOutcome UNSUPPORTED when ble hid is unavailable`() {
        val tx = MutableBleTransport(mode = "ble_rel", usb = "asleep", ble = "unavailable")
        val client = BleHidClient(tx, "tok").apply { connect() }
        val prefs = MemoryPointerPrefStore()
        var probeCalls = 0
        val probe = BleAbsProbe {
            probeCalls += 1
            false
        }
        val executor = PointerExecutor(
            client = client,
            sleeper = {},
            preferenceStore = prefs,
            deviceKey = "meizu:84:c7:bb:5b:12:49",
            bleAbsProbe = probe,
            systemBleHidReadyProvider = { true },
        )

        try {
            executor.tap(500, 500)
            fail("ble=unavailable 时 PointerExecutor 必须拒绝执行")
        } catch (e: ExecutorAborted) {
            assertTrue(e.message?.contains("未就绪") == true)
        }
        assertEquals("HID 未就绪时不得运行 BLE_ABS 探测", 0, probeCalls)
        assertEquals(BleAbsProbeOutcome.UNKNOWN, prefs.loadDeviceProbe("meizu:84:c7:bb:5b:12:49"))

        // 模拟探测中途 HOGP 掉线：同样绝不可误写入 UNSUPPORTED
        tx.ble = "ok"
        tx.mode = "ble_abs"
        val midDropProbe = BleAbsProbe {
            tx.ble = "unavailable"
            tx.mode = "ble_rel"
            false
        }
        val midDropExec = PointerExecutor(
            client = client,
            sleeper = {},
            preferenceStore = prefs,
            deviceKey = "meizu:84:c7:bb:5b:12:49",
            bleAbsProbe = midDropProbe,
            systemBleHidReadyProvider = { true },
        )
        try {
            midDropExec.tap(500, 500)
            fail("探测中途蓝牙输入掉线应中止，不可落盘 UNSUPPORTED")
        } catch (_: ExecutorAborted) {
        }
        assertNotEquals(BleAbsProbeOutcome.UNSUPPORTED, prefs.loadDeviceProbe("meizu:84:c7:bb:5b:12:49"))

        // HOGP 恢复后，直接恢复 BLE_ABS 并缓存 SUPPORTED
        tx.ble = "ok"
        tx.mode = "ble_abs"
        val healthyExec = PointerExecutor(
            client = client,
            sleeper = {},
            preferenceStore = prefs,
            deviceKey = "meizu:84:c7:bb:5b:12:49",
            bleAbsProbe = BleAbsProbe { true },
            systemBleHidReadyProvider = { true },
        )
        tx.sent.clear()
        healthyExec.tap(500, 250)
        assertTrue(tx.sent.any { it == "in_mode ble_abs tap 16384 8192" })
        assertEquals(BleAbsProbeOutcome.SUPPORTED, prefs.loadDeviceProbe("meizu:84:c7:bb:5b:12:49"))
    }

    @Test
    fun `AC-0004 BleHogpCoordinator yields for HOGP, recovers split-brain via ACL release, and stops after bounded retries`() {
        var sleptTotal = 0L
        var inputMounted = false
        val coordinator = BleHogpCoordinator(
            policy = BleHogpPolicy(
                hogpPriorityYieldMs = 400L,
                pollIntervalMs = 100L,
                smpSettleBeforeMtuMs = 300L,
                splitBrainSettleWaitMs = 200L,
                aclReleaseWindowMs = 500L,
                maxSplitBrainRecoveries = 2,
            ),
            isHidInputMounted = { inputMounted },
            nudgeHidHost = {},
            sleeper = { ms -> sleptTotal += ms },
        )

        // 1) 外接输入未挂载时先让出 HOGP 优先建连窗口
        coordinator.yieldForSystemHogpBeforeGatt()
        assertEquals(400L, sleptTotal)

        // 2) 脑裂自愈：首次建连 hidReady=false，释放 ACL 期间系统挂载 HOGP，重连后恢复 hidReady=true & BLE_ABS
        var releaseCount = 0
        val recovered = coordinator.recoverSplitBrainIfNeeded(
            initial = PeripheralStatusSnapshot(connected = true, hidReady = false, bleHidReady = false, mode = HidMode.BLE_REL),
            pollCurrentSnapshot = {
                PeripheralStatusSnapshot(
                    connected = true,
                    hidReady = inputMounted,
                    bleHidReady = inputMounted,
                    mode = if (inputMounted) HidMode.BLE_ABS else HidMode.BLE_REL,
                )
            },
            releaseGattSession = {
                releaseCount += 1
                inputMounted = true
            },
            reconnectGattSession = {
                PeripheralStatusSnapshot(
                    connected = true,
                    hidReady = inputMounted,
                    bleHidReady = inputMounted,
                    mode = if (inputMounted) HidMode.BLE_ABS else HidMode.BLE_REL,
                )
            },
        )
        assertEquals(1, releaseCount)
        assertTrue(recovered.connected && recovered.hidReady)
        assertEquals(HidMode.BLE_ABS, recovered.mode)

        // 3) 若用户在系统蓝牙中关闭了「输入设备」，达到有界重试上限后停止释放并保留明确告警态
        inputMounted = false
        var failReleases = 0
        val bounded = coordinator.recoverSplitBrainIfNeeded(
            initial = PeripheralStatusSnapshot(connected = true, hidReady = false, bleHidReady = false, mode = HidMode.BLE_REL),
            pollCurrentSnapshot = {
                PeripheralStatusSnapshot(connected = true, hidReady = false, bleHidReady = false, mode = HidMode.BLE_REL)
            },
            releaseGattSession = { failReleases += 1 },
            reconnectGattSession = {
                PeripheralStatusSnapshot(connected = true, hidReady = false, bleHidReady = false, mode = HidMode.BLE_REL)
            },
        )
        assertEquals(2, failReleases)
        assertTrue("达到有界恢复上限后应保留控制连接并诚实暴露 hidReady=false", bounded.connected && !bounded.hidReady)
    }

    @Test
    fun `system InputDevice unmount while firmware still reports ble ok flips host to warning and auto-recovers`() {
        var mounted = true
        StandaloneAgentHost.hidInputMountedChecker = { mounted }
        val tx = MutableBleTransport(mode = "ble_abs", usb = "asleep", ble = "ok")
        val client = BleHidClient(tx, "tok").apply { connect() }
        val prefs = MemoryPointerPrefStore()
        val initial = StandaloneAgentHost.buildConnectedPeripheralSnapshot(client)
        StandaloneAgentHost.installTestPeripheral(client, snapshot = initial)
        assertTrue(initial.hidReady && initial.bleHidReady)

        mounted = false
        StandaloneAgentHost.refreshSystemHidReadiness()
        val split = StandaloneAgentHost.peripheralState.value
        assertTrue(split.connected)
        assertFalse(split.hidReady)
        assertFalse(split.bleHidReady)

        val exec = PointerExecutor(
            client = client,
            sleeper = {},
            preferenceStore = prefs,
            deviceKey = "meizu:84:c7:bb:5b:12:49",
            bleAbsProbe = BleAbsProbe { false },
            systemBleHidReadyProvider = { mounted },
        )
        try {
            exec.tap(500, 500)
            fail("系统 InputDevice 未挂载时必须中止，不得误落盘 UNSUPPORTED")
        } catch (_: ExecutorAborted) {
        }
        assertEquals(BleAbsProbeOutcome.UNKNOWN, prefs.loadDeviceProbe("meizu:84:c7:bb:5b:12:49"))

        mounted = true
        StandaloneAgentHost.refreshSystemHidReadiness()
        val recovered = StandaloneAgentHost.peripheralState.value
        assertTrue(recovered.connected && recovered.hidReady && recovered.bleHidReady)
        assertEquals(HidMode.BLE_ABS, recovered.mode)
    }

    @Test
    fun `reconnect transition resets readiness until asynchronous refresh`() {
        val stale = PeripheralStatusSnapshot(
            connected = true,
            mode = HidMode.BLE_ABS,
            hidReady = true,
            bleHidReady = true,
            lastError = null,
        )
        val pending = reconnectedPendingSnapshot(stale)
        assertTrue(pending.connected)
        assertFalse(pending.hidReady)
        assertFalse(pending.bleHidReady)
        assertNotNull(pending.lastError)

        val dropped = disconnectedPeripheralSnapshot(stale, "disconnected")
        assertFalse(dropped.connected)
        assertFalse(dropped.hidReady)
        assertFalse(dropped.bleHidReady)
    }

    @Test
    fun `reconnected refresh requires current session and live link`() {
        assertFalse(canApplyReconnectedRefresh(sessionMatches = true, linkConnected = false))
        assertFalse(canApplyReconnectedRefresh(sessionMatches = false, linkConnected = true))
        assertTrue(canApplyReconnectedRefresh(sessionMatches = true, linkConnected = true))
    }


    @Test
    fun `mic capability is reported in snapshot and only trusted firmware status updates it`() {
        val tx = MutableBleTransport(mode = "ble_abs", usb = "asleep", ble = "ok", mic = "absent")
        val client = BleHidClient(tx, "tok").apply { connect() }
        val snap = StandaloneAgentHost.buildConnectedPeripheralSnapshot(client)
        assertEquals(HidMicState.ABSENT, snap.micState)
        StandaloneAgentHost.installTestPeripheral(client, snapshot = snap)

        StandaloneAgentHost.applyLiveStatusJson(
            """{"mode":"ble_abs","usb":"asleep","ble":"ok","ble_abs":true,"path_guard":true,"keyboard":false,"mic":"ready"}"""
        )
        assertEquals(HidMicState.READY, StandaloneAgentHost.peripheralState.value.micState)
        StandaloneAgentHost.applyLiveStatusJson(
            """{"mode":"ble_abs","usb":"asleep","ble":"ok","ble_abs":true,"path_guard":true,"keyboard":false,"mic":"absent"}"""
        )
        assertEquals(HidMicState.ABSENT, StandaloneAgentHost.peripheralState.value.micState)

        // 旧固件不上报 mic 时必须回落 UNKNOWN 而不是伪造无麦故障
        StandaloneAgentHost.applyLiveStatusJson(
            """{"mode":"ble_abs","usb":"asleep","ble":"ok","ble_abs":true,"path_guard":true,"keyboard":false}"""
        )
        assertEquals(HidMicState.UNKNOWN, StandaloneAgentHost.peripheralState.value.micState)
    }

    @Test
    fun `status characteristic dispatches board events separately from status json`() {
        val statuses = mutableListOf<String>()
        val events = mutableListOf<PeripheralControlEvent>()
        BleGattTransport.dispatchPayload(
            raw = """{"event":"button_mic"}""",
            onStatus = { statuses += it },
            onEvent = { events += it },
        )
        BleGattTransport.dispatchPayload(
            raw = """{"event":"button_stop"}""",
            onStatus = { statuses += it },
            onEvent = { events += it },
        )
        BleGattTransport.dispatchPayload(
            raw = """{"mode":"ble_abs","mic":"absent"}""",
            onStatus = { statuses += it },
            onEvent = { events += it },
        )
        assertEquals(
            listOf(PeripheralControlEvent.BUTTON_MIC_REQUEST, PeripheralControlEvent.BUTTON_STOP),
            events,
        )
        assertEquals(listOf("""{"mode":"ble_abs","mic":"absent"}"""), statuses)
    }
}
