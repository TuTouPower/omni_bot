package com.aiou.agent.service

import com.aiou.agent.agent.testAgentConfig
import android.Manifest
import android.content.Intent
import android.os.Looper
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import com.aiou.agent.R
import com.aiou.agent.agent.AgentConfig
import com.aiou.agent.agent.InMemorySecretStore
import com.aiou.agent.agent.LocalAgentStore
import com.aiou.agent.agent.PeripheralStatusSnapshot
import com.aiou.agent.agent.StandaloneAgentHost
import com.aiou.agent.bridge.HidMode
import com.aiou.agent.ui.AgentSettingsActivity
import com.aiou.agent.ui.MainActivity
import com.aiou.agent.ui.SettingsSheetKind
import com.aiou.agent.ui.TtsHealthProbe
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class SeamlessAutoRecoverAndReconnectTest {
    private var service: ServiceController<AiOuAccessibilityService>? = null

    private class ReadyTtsProbe : TtsHealthProbe {
        override fun isEngineReady(): Boolean = true
        override fun isChineseOfflineAvailable(): Boolean = true
        override fun speakTestPhrase(text: String, onDone: () -> Unit, onError: (String) -> Unit) = onDone()
        override fun shutdown() = Unit
    }

    @Before
    fun setUp() {
        val app = RuntimeEnvironment.getApplication()
        AutoRecoveryPreferences.clearForTest(app)
        StandaloneAgentHost.resetForTest()
    }

    @After
    fun tearDown() {
        val app = RuntimeEnvironment.getApplication()
        MainActivity.secretStoreFactory = null
        MainActivity.ttsProbeFactory = null
        MainActivity.accessibilityRebindRunner = null
        AgentSettingsActivity.secretStoreFactory = null
        AiOuAccessibilityService.instance?.stopSharing()
        service?.destroy()
        AutoRecoveryPreferences.clearForTest(app)
        StandaloneAgentHost.resetForTest()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun bindAccessibilityService(): ServiceController<AiOuAccessibilityService> {
        val ctrl = Robolectric.buildService(AiOuAccessibilityService::class.java).create()
        service = ctrl
        ReflectionHelpers.callInstanceMethod<Void>(ctrl.get(), "onServiceConnected")
        shadowOf(Looper.getMainLooper()).idle()
        return ctrl
    }

    @Test
    fun `auto reconnect eligibility ignores hid token so passwordless boards recover`() {
        val app = RuntimeEnvironment.getApplication()
        AutoRecoveryPreferences.clearForTest(app)
        AutoRecoveryPreferences.markPeripheralConnected(app)
        // 免口令链路（token 为空）只要已绑定并启用过自动重连就必须可恢复。
        assertTrue(AutoRecoveryPreferences.shouldAutoReconnectPeripheral(app, hasBondedPeripheral = true))
        assertFalse(AutoRecoveryPreferences.shouldAutoReconnectPeripheral(app, hasBondedPeripheral = false))
        AutoRecoveryPreferences.markPeripheralManuallyDisconnected(app)
        assertFalse(AutoRecoveryPreferences.shouldAutoReconnectPeripheral(app, hasBondedPeripheral = true))
    }

    @Test
    fun `persists standby intent across service kill, silently self-heals accessibility, and auto-restores standby until user explicitly stops`() {
        val app = RuntimeEnvironment.getApplication()
        val secrets = InMemorySecretStore()
        MainActivity.secretStoreFactory = { secrets }
        MainActivity.ttsProbeFactory = { _, _ -> ReadyTtsProbe() }
        LocalAgentStore(app, secrets).saveConfig(
            testAgentConfig(
                vlmBaseUrl = "https://vlm.example.com",
                vlmApiKey = "vlm-key",
                vlmModel = "gpt-4o",
            )
        )
        shadowOf(app).grantPermissions(Manifest.permission.WRITE_SECURE_SETTINGS)

        // 1) 用户首次开启独立待命，记录随身待命偏好
        val firstSvc = bindAccessibilityService()
        firstSvc.get().startStandaloneStandby()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(AutoRecoveryPreferences.isAutoStandbyPreferred(app))
        assertEquals(StandbyMode.STANDALONE, AiOuAccessibilityService.state.value.standbyMode)

        // 2) 模拟系统杀后台解绑无障碍服务（非用户主动停止）：偏好必须保留
        Settings.Secure.putString(
            app.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            "com.other/.OtherService",
        )
        firstSvc.destroy()
        service = null
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(AiOuAccessibilityService.instance)
        assertTrue("系统解绑服务不得清除用户的随身待命偏好", AutoRecoveryPreferences.isAutoStandbyPreferred(app))

        // 3) App 回到前台时静默自愈无障碍（写回 ENABLED_ACCESSIBILITY_SERVICES 且不弹系统设置页）
        Robolectric.buildActivity(MainActivity::class.java).setup().use { mainCtrl ->
            shadowOf(Looper.getMainLooper()).idle()
            assertNull("静默自愈期间不得强跳系统设置打断用户", shadowOf(mainCtrl.get()).nextStartedActivity)
            val enabledAfterHeal = Settings.Secure.getString(
                app.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            )
            assertTrue(
                "应自动将欧宝无障碍组件写回启用列表: $enabledAfterHeal",
                AccessibilitySelfHeal.isRegistered(enabledAfterHeal, AccessibilitySelfHeal.componentName(app)),
            )

            // 4) 系统完成无障碍重绑后，onServiceConnected 自动挂载独立待命，无需手动点击恢复
            bindAccessibilityService()
            assertTrue(AiOuAccessibilityService.state.value.sharing)
            assertEquals(StandbyMode.STANDALONE, AiOuAccessibilityService.state.value.standbyMode)
        }

        // 5) 用户主动点击通知栏「暂停/停止待命」后，清除自动待命偏好，下次服务重绑不再擅自恢复
        StopSharingReceiver().onReceive(app, Intent())
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(AutoRecoveryPreferences.isAutoStandbyPreferred(app))
        assertEquals(StandbyMode.NONE, AiOuAccessibilityService.state.value.standbyMode)

        service?.destroy()
        service = null
        bindAccessibilityService()
        assertFalse(AiOuAccessibilityService.state.value.sharing)
        assertEquals(StandbyMode.NONE, AiOuAccessibilityService.state.value.standbyMode)
    }

    @Test
    fun `background peripheral auto-reconnect backs off exponentially, recovers on wake or power-on, and respects manual disconnect`() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        AutoRecoveryPreferences.markPeripheralConnected(app)

        data class ScheduledTask(val delayMs: Long, var cancelled: Boolean = false, val task: () -> Unit)
        val queue = mutableListOf<ScheduledTask>()
        val attemptedTokens = mutableListOf<String>()
        var peripheralPoweredOn = false

        StandaloneAgentHost.bondedPeripheralChecker = { true }
        StandaloneAgentHost.savedTokenResolver = { "hid-auto-tok" }
        StandaloneAgentHost.autoReconnectScheduler = { delayMs, task ->
            val entry = ScheduledTask(delayMs = delayMs, task = task)
            queue += entry
            ({ entry.cancelled = true })
        }
        StandaloneAgentHost.autoReconnectConnector = { _, tok ->
            attemptedTokens += tok
            if (peripheralPoweredOn) {
                PeripheralStatusSnapshot(
                    connected = true,
                    linkSummary = "外设已自动重连（ble_abs）",
                    mode = HidMode.BLE_ABS,
                )
            } else {
                PeripheralStatusSnapshot(connected = false, linkSummary = "未搜到外设")
            }
        }

        // 1) 开机广播或回到前台触发 0ms 立即重连；此时 ESP32 尚未上电，自动进入指数退避队列
        BootRecoveryReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertEquals(1, queue.size)
        assertEquals(0L, queue[0].delayMs)

        queue[0].task()
        assertEquals(listOf("hid-auto-tok"), attemptedTokens)
        assertEquals(2, queue.size)
        assertEquals(4_000L, queue[1].delayMs)

        queue[1].task()
        assertEquals(3, queue.size)
        assertEquals(8_000L, queue[2].delayMs)

        // 2) ESP32 重新上电后，下一轮退避尝试无感重连成功并停止后续调度
        peripheralPoweredOn = true
        queue[2].task()
        assertEquals(3, attemptedTokens.size)
        assertEquals(3, queue.size)

        // 3) 用户主动断开外设后，取消在途重连且不再自动重连
        peripheralPoweredOn = false
        StandaloneAgentHost.triggerAutoReconnectIfEligible(app, reason = "screen_on")
        val pendingBeforeManualDisconnect = queue.last()
        assertFalse(pendingBeforeManualDisconnect.cancelled)

        StandaloneAgentHost.disconnectPeripheral()
        assertTrue("主动断开必须取消待执行的后台重连任务", pendingBeforeManualDisconnect.cancelled)
        assertTrue(AutoRecoveryPreferences.isPeripheralManuallyDisconnected(app))

        val countAfterDisconnect = queue.size
        StandaloneAgentHost.triggerAutoReconnectIfEligible(app, reason = "resume_after_manual_disconnect")
        assertEquals("主动断开后未经重新连接不得擅自后台重连", countAfterDisconnect, queue.size)
    }

    @Test
    fun `settings standby sheet exposes battery keep-alive guidance and explicit stop clears auto-standby preference`() {
        val app = RuntimeEnvironment.getApplication()
        val secrets = InMemorySecretStore()
        AgentSettingsActivity.secretStoreFactory = { secrets }
        MainActivity.ttsProbeFactory = { _, _ -> ReadyTtsProbe() }
        bindAccessibilityService()

        Robolectric.buildActivity(AgentSettingsActivity::class.java).setup().use { ctrl ->
            val act = ctrl.get()
            act.openSheet(SettingsSheetKind.STANDBY_CHECKUP)
            shadowOf(Looper.getMainLooper()).idle()

            val guide = act.findViewById<TextView>(R.id.tvKeepAliveGuide)
            val batteryBtn = act.findViewById<Button>(R.id.btnBatteryUnrestricted)
            val toggleBtn = act.findViewById<Button>(R.id.btnSheetToggleStandby)

            assertTrue(guide.text.toString().contains("多任务"))
            assertTrue(batteryBtn.text.toString().contains("无限制"))

            // 在设置页开启待命 -> 记住偏好；再次点击停止 -> 清除偏好
            toggleBtn.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(AutoRecoveryPreferences.isAutoStandbyPreferred(app))

            toggleBtn.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(AutoRecoveryPreferences.isAutoStandbyPreferred(app))
        }
    }
}
