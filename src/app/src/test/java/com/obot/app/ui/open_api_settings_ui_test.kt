package com.obot.app.ui

import android.os.Looper
import android.widget.Button
import android.widget.EditText
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.obot.app.R
import com.obot.app.agent.AgentConfig
import com.obot.app.agent.InMemorySecretStore
import com.obot.app.agent.LocalAgentStore
import com.obot.app.agent.SecretStore
import com.obot.app.api.ApiAuditLog
import com.obot.app.api.OpenApiEndpoints
import com.obot.app.api.OpenApiServiceHost
import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class OpenApiSettingsUiTest {
    @After
    fun reset() {
        AgentSettingsActivity.secretStoreFactory = null
        OpenApiServiceHost.resetForTest()
    }

    private fun app() = RuntimeEnvironment.getApplication()

    @Test
    fun `computer control defaults off and risk guard defaults on in the sheet`() {
        val secrets = InMemorySecretStore()
        AgentSettingsActivity.secretStoreFactory = { secrets }
        Robolectric.buildActivity(AgentSettingsActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val store = LocalAgentStore(app(), secrets)
            val defaults = store.loadConfig()
            assertFalse(defaults.apiEnabled)
            assertTrue(defaults.riskGuardEnabled)
            activity.openSheet(SettingsSheetKind.OPEN_API_SECURITY)
            assertFalse(activity.findViewById<Switch>(R.id.swComputerControl).isChecked)
            assertTrue(activity.findViewById<Switch>(R.id.swRiskGuard).isChecked)
            assertTrue(activity.findViewById<TextView>(R.id.tvComputerControlEndpoint).text.contains("未开启"))
            // Token 生成/复制/轮换入口已从主设置流移除（界面不再出现 Token 文案输入或按钮）。
            assertFalse(viewTexts(activity.findViewById(R.id.panelComputerControl)).any { it.contains("Token") })
            assertTrue(activity.findViewById<TextView>(R.id.tvComputerControlReadiness).text.contains("未开启"))
        }
    }

    @Test
    fun `enabling computer control persists without generating a token and keeps the port editable`() {
        val secrets = InMemorySecretStore()
        AgentSettingsActivity.secretStoreFactory = { secrets }
        Robolectric.buildActivity(AgentSettingsActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val store = LocalAgentStore(app(), secrets)
            activity.openSheet(SettingsSheetKind.OPEN_API_SECURITY)
            activity.findViewById<Switch>(R.id.swComputerControl).performClick()
            await { store.loadConfig().apiEnabled }
            val saved = store.loadConfig()
            assertEquals("", saved.apiToken)
            assertTrue(
                activity.findViewById<TextView>(R.id.tvComputerControlEndpoint).text.contains("已开启") ||
                    activity.findViewById<TextView>(R.id.tvComputerControlEndpoint).text.contains("监听"),
            )

            val port = activity.findViewById<EditText>(R.id.etApiPort)
            port.setText("18765")
            activity.findViewById<Button>(R.id.btnSaveApiPort).performClick()
            await { store.loadConfig().apiPort == 18765 }
            assertEquals("", store.loadConfig().apiToken)
        }
    }

    @Test
    fun `device name saves immediately and persists with small device id`() {
        val secrets = InMemorySecretStore()
        AgentSettingsActivity.secretStoreFactory = { secrets }
        Robolectric.buildActivity(AgentSettingsActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val store = LocalAgentStore(app(), secrets)
            activity.openSheet(SettingsSheetKind.OPEN_API_SECURITY)
            activity.findViewById<EditText>(R.id.etDeviceName).setText("#01号机")
            activity.findViewById<Button>(R.id.btnSaveDeviceIdentity).performClick()
            await { store.loadConfig().deviceName == "#01号机" }
            assertEquals(
                "device_id: ${store.loadConfig().deviceId}",
                activity.findViewById<TextView>(R.id.tvDeviceIdSmall).text.toString(),
            )
            assertTrue(
                activity.findViewById<TextView>(R.id.tvComputerControlStatus).text.contains("广播已刷新") ||
                    activity.findViewById<TextView>(R.id.tvComputerControlStatus).text.contains("已保存"),
            )

            activity.findViewById<EditText>(R.id.etDeviceName).setText("   ")
            activity.findViewById<Button>(R.id.btnSaveDeviceIdentity).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals("#01号机", store.loadConfig().deviceName)
            assertTrue(
                activity.findViewById<TextView>(R.id.tvComputerControlStatus).text.contains("不能为空"),
            )
        }
    }

    @Test
    fun `candidate fallback surfaces a real scan failure when bluetooth is unavailable`() {
        val secrets = InMemorySecretStore()
        AgentSettingsActivity.secretStoreFactory = { secrets }
        shadowOf(app()).grantPermissions(
            android.Manifest.permission.BLUETOOTH_CONNECT,
            android.Manifest.permission.BLUETOOTH_SCAN,
        )
        Robolectric.buildActivity(AgentSettingsActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            activity.openSheet(SettingsSheetKind.OPEN_API_SECURITY)
            activity.offerBoardCandidates()
            shadowOf(Looper.getMainLooper()).idle()
            val status = activity.findViewById<TextView>(R.id.tvComputerControlStatus).text.toString()
            // 扫描失败时必须如实回显真实原因，不能伪装成「未发现设备」的空列表。
            assertTrue(
                "扫描失败应精确提示蓝牙不可用，实际为：$status",
                status.startsWith("手机蓝牙未开启："),
            )
            assertFalse(
                "不得停留在扫描中的初始提示（回调丢失时这里会命中）：$status",
                status.contains("正在扫描"),
            )
        }
    }

    @Test
    fun `minimal mode switch persists even without vlm config`() {
        val secrets = InMemorySecretStore()
        AgentSettingsActivity.secretStoreFactory = { secrets }
        Robolectric.buildActivity(AgentSettingsActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val store = LocalAgentStore(app(), secrets)
            activity.openSheet(SettingsSheetKind.OPEN_API_SECURITY)
            val minimalSwitch = activity.findViewById<Switch>(R.id.swMinimalMode)
            assertTrue(minimalSwitch.isChecked)
            minimalSwitch.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(store.loadConfig().minimalMode)
            minimalSwitch.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(store.loadConfig().minimalMode)
        }
    }

    @Test
    fun `risk guard requires explicit confirmation before disabling and can be re-enabled`() {
        val secrets = InMemorySecretStore()
        AgentSettingsActivity.secretStoreFactory = { secrets }
        Robolectric.buildActivity(AgentSettingsActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val store = LocalAgentStore(app(), secrets)
            activity.openSheet(SettingsSheetKind.OPEN_API_SECURITY)
            val riskSwitch = activity.findViewById<Switch>(R.id.swRiskGuard)
            riskSwitch.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            val cancelDialog = ShadowDialog.getLatestDialog() as AlertDialog
            cancelDialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(store.loadConfig().riskGuardEnabled)
            assertTrue(riskSwitch.isChecked)

            riskSwitch.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            val confirmDialog = ShadowDialog.getLatestDialog() as AlertDialog
            confirmDialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            await { !store.loadConfig().riskGuardEnabled }
            assertFalse(riskSwitch.isChecked)
            assertTrue(activity.findViewById<TextView>(R.id.tvRiskGuardHint).text.contains("最小安全底线"))

            riskSwitch.performClick()
            await { store.loadConfig().riskGuardEnabled }
            assertTrue(riskSwitch.isChecked)
        }
    }

    @Test
    fun `local risk guard change is written to the audit log with old and new values`() {
        val secrets = InMemorySecretStore()
        AgentSettingsActivity.secretStoreFactory = { secrets }
        Robolectric.buildActivity(AgentSettingsActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            activity.openSheet(SettingsSheetKind.OPEN_API_SECURITY)
            activity.applyRiskGuardToggle(false)
            shadowOf(Looper.getMainLooper()).idle()
            val dialog = ShadowDialog.getLatestDialog() as AlertDialog
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            val audit = File(app().filesDir, ApiAuditLog.DIRECTORY + "/" + ApiAuditLog.FILE_NAME)
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3)
            while (System.nanoTime() < deadline &&
                (!audit.isFile || !audit.readText(Charsets.UTF_8).contains("local-ui"))
            ) {
                Thread.sleep(10)
            }
            assertTrue(audit.isFile)
            val text = audit.readText(Charsets.UTF_8)
            assertTrue(text.contains("risk_guard_enabled"))
            assertTrue(text.contains("\"old\":\"true\""))
            assertTrue(text.contains("\"new\":\"false\""))
            assertTrue(text.contains("local-ui"))
        }
    }

    @Test
    fun `invalid port is rejected without changing persisted configuration`() {
        val secrets = InMemorySecretStore()
        AgentSettingsActivity.secretStoreFactory = { secrets }
        Robolectric.buildActivity(AgentSettingsActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val store = LocalAgentStore(app(), secrets)
            activity.openSheet(SettingsSheetKind.OPEN_API_SECURITY)
            val port = activity.findViewById<EditText>(R.id.etApiPort)
            port.setText("80")
            activity.findViewById<Button>(R.id.btnSaveApiPort).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(AgentConfig.DEFAULT_API_PORT, store.loadConfig().apiPort)
            assertTrue(activity.findViewById<TextView>(R.id.tvComputerControlStatus).text.contains("1024..65535"))
        }
    }

    @Test
    fun `saving the port keeps its operation feedback while the sheet re-renders`() {
        val secrets = InMemorySecretStore()
        AgentSettingsActivity.secretStoreFactory = { secrets }
        Robolectric.buildActivity(AgentSettingsActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val store = LocalAgentStore(app(), secrets)
            activity.openSheet(SettingsSheetKind.OPEN_API_SECURITY)
            activity.findViewById<TextView>(R.id.tvRiskGuardState).text.let { state ->
                assertTrue("风险拦截状态应在独立提示栏展示", state.contains("风险拦截"))
            }

            activity.findViewById<EditText>(R.id.etApiPort).setText("18765")
            activity.findViewById<Button>(R.id.btnSaveApiPort).performClick()
            await { store.loadConfig().apiPort == 18765 }

            val status = activity.findViewById<TextView>(R.id.tvComputerControlStatus).text.toString()
            assertTrue("端口保存反馈不得被重绘覆盖，实际为：$status", status.contains("端口已保存"))
            assertTrue(activity.findViewById<TextView>(R.id.tvRiskGuardState).text.contains("风险拦截"))
        }
    }

    @Test
    fun `computer control and risk flags round trip through encrypted snapshot and backup`() {
        val secrets = InMemorySecretStore()
        val store = LocalAgentStore(app(), secrets)
        // 先物化身份，确保往返断言比较的是非空 device_id/device_name。
        val base = store.deviceConfig()
        assertTrue(base.deviceId.isNotBlank())
        assertTrue(base.deviceName.isNotBlank())
        val config = base.copy(
            apiEnabled = true,
            apiPort = 19000,
            apiToken = "legacy-compat-token",
            riskGuardEnabled = false,
        )
        store.saveConfig(config)
        val passphrase = "open api backup passphrase".toCharArray()
        val backup = store.exportBackup(passphrase)
        val restoredStore = LocalAgentStore(app(), InMemorySecretStore())
        restoredStore.restoreBackup(backup, passphrase)
        val restored = restoredStore.loadConfig()
        assertEquals(19000, restored.apiPort)
        assertEquals(config.apiToken, restored.apiToken)
        assertFalse(restored.riskGuardEnabled)
        assertEquals(base.deviceId, restored.deviceId)
        assertEquals(base.deviceName, restored.deviceName)
    }

    @Test
    fun `computer control readiness shows ready with empty token zero vlm and connected peripheral`() {
        val secrets = InMemorySecretStore()
        AgentSettingsActivity.secretStoreFactory = { secrets }
        val store = LocalAgentStore(app(), secrets)
        store.saveConfig(
            store.deviceConfig().copy(apiEnabled = true, hidToken = "", vlmProfiles = emptyList()),
        )
        val client = com.obot.app.bridge.BleHidClient(object : com.obot.app.bridge.HidTransport {
            override fun write(line: String): String =
                if (line.startsWith("hello")) "ok hello" else "${line.substringBefore(' ')} ok"
            override fun state(): com.obot.app.bridge.LinkState = com.obot.app.bridge.LinkState.CONNECTED
            override fun close() = Unit
        }, "").apply { connect() }
        com.obot.app.agent.StandaloneAgentHost.installTestPeripheral(
            client = client,
            snapshot = com.obot.app.agent.PeripheralStatusSnapshot(
                connected = true,
                hidReady = true,
                mode = com.obot.app.bridge.HidMode.USB_ABS,
                linkSummary = "外设已连接",
            ),
        )
        try {
            Robolectric.buildActivity(AgentSettingsActivity::class.java).setup().use { controller ->
                val activity = controller.get()
                activity.accessibilityBoundProvider = { true }
                activity.openSheet(SettingsSheetKind.OPEN_API_SECURITY)
                val text = activity.findViewById<TextView>(R.id.tvComputerControlReadiness).text.toString()
                // 前缀「电脑控制就绪判定：」三个分支都有，必须断言就绪分支自身的文案段。
                assertTrue(
                    "空口令/零 VLM 且无障碍+外设就位时应显示就绪分支，实际为：$text",
                    text.contains("：就绪（无障碍与外设均在位"),
                )
                assertFalse("就绪分支不得同时给出待处理原因，实际为：$text", text.contains("待处理"))
            }
        } finally {
            com.obot.app.agent.StandaloneAgentHost.resetForTest()
        }
    }

    @Test
    fun `computer control readiness shows pending when peripheral is disconnected`() {
        val secrets = InMemorySecretStore()
        AgentSettingsActivity.secretStoreFactory = { secrets }
        val store = LocalAgentStore(app(), secrets)
        store.saveConfig(
            store.deviceConfig().copy(apiEnabled = true, hidToken = "", vlmProfiles = emptyList()),
        )
        com.obot.app.agent.StandaloneAgentHost.resetForTest()
        try {
            Robolectric.buildActivity(AgentSettingsActivity::class.java).setup().use { controller ->
                val activity = controller.get()
                activity.accessibilityBoundProvider = { true }
                activity.openSheet(SettingsSheetKind.OPEN_API_SECURITY)
                val text = activity.findViewById<TextView>(R.id.tvComputerControlReadiness).text.toString()
                assertEquals("外设未连接时必须落到待处理分支，实际为：$text", "电脑控制就绪判定：待处理 · 外设未连接", text)
            }
        } finally {
            com.obot.app.agent.StandaloneAgentHost.resetForTest()
        }
    }

    private class FailingWriteSecretStore : SecretStore {
        private val delegate = InMemorySecretStore()
        var failWrites = false
        override fun read(key: String): String? = delegate.read(key)
        override fun write(key: String, value: String) {
            if (failWrites) throw IllegalStateException("simulated write failure")
            delegate.write(key, value)
        }
    }

    @Test
    fun `risk guard save failure surfaces an error and rolls the switch back`() {
        val secrets = FailingWriteSecretStore()
        AgentSettingsActivity.secretStoreFactory = { secrets }
        val store = LocalAgentStore(app(), secrets)
        store.saveConfig(store.loadConfig().copy(riskGuardEnabled = false))

        Robolectric.buildActivity(AgentSettingsActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val storeInActivity = LocalAgentStore(app(), secrets)
            activity.openSheet(SettingsSheetKind.OPEN_API_SECURITY)
            val riskSwitch = activity.findViewById<Switch>(R.id.swRiskGuard)
            val status = activity.findViewById<TextView>(R.id.tvComputerControlStatus)
            assertFalse(riskSwitch.isChecked)

            // 开启分支保存失败：提示错误、开关回滚到已保存值、持久化不变。
            secrets.failWrites = true
            riskSwitch.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals("保存风险拦截开关失败，请重试。", status.text.toString())
            assertFalse(riskSwitch.isChecked)
            assertFalse(storeInActivity.loadConfig().riskGuardEnabled)

            // 先成功开启，再走关闭确认分支的保存失败：同样提示并回滚为开启。
            secrets.failWrites = false
            riskSwitch.performClick()
            await { storeInActivity.loadConfig().riskGuardEnabled }
            assertTrue(riskSwitch.isChecked)

            secrets.failWrites = true
            riskSwitch.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            val dialog = ShadowDialog.getLatestDialog() as AlertDialog
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals("保存风险拦截开关失败，请重试。", status.text.toString())
            assertTrue(riskSwitch.isChecked)
            assertTrue(storeInActivity.loadConfig().riskGuardEnabled)
        }
    }

    @Test
    fun `endpoint sheet shows the real address and switches stay independent`() {
        val secrets = InMemorySecretStore()
        AgentSettingsActivity.secretStoreFactory = { secrets }
        Robolectric.buildActivity(AgentSettingsActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val store = LocalAgentStore(app(), secrets)
            activity.openSheet(SettingsSheetKind.OPEN_API_SECURITY)

            activity.findViewById<Switch>(R.id.swComputerControl).performClick()
            await { store.loadConfig().apiEnabled }
            val port = store.loadConfig().apiPort
            val endpoint = activity.findViewById<TextView>(R.id.tvComputerControlEndpoint)
            assertTrue(
                "端点展示应含按当前端口派生的实际地址 ${OpenApiEndpoints.display(port)}，实际为：${endpoint.text}",
                endpoint.text.contains(OpenApiEndpoints.display(port)),
            )
            assertTrue(endpoint.text.contains(":$port"))

            // 关闭风险拦截不联动关闭电脑控制。
            val riskSwitch = activity.findViewById<Switch>(R.id.swRiskGuard)
            riskSwitch.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            val dialog = ShadowDialog.getLatestDialog() as AlertDialog
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            await { !store.loadConfig().riskGuardEnabled }
            assertTrue(store.loadConfig().apiEnabled)
            assertTrue(endpoint.text.contains(OpenApiEndpoints.display(port)))

            // 关闭电脑控制不联动改动风险开关状态。
            activity.findViewById<Switch>(R.id.swComputerControl).performClick()
            await { !store.loadConfig().apiEnabled }
            assertFalse(store.loadConfig().riskGuardEnabled)
            assertFalse(riskSwitch.isChecked)
        }
    }

    private fun viewTexts(view: android.view.View): List<String> {
        val texts = mutableListOf<String>()
        if (view is TextView) texts += view.text.toString()
        if (view is android.widget.EditText) texts += view.hint?.toString().orEmpty()
        if (view is android.view.ViewGroup) {
            for (index in 0 until view.childCount) texts += viewTexts(view.getChildAt(index))
        }
        return texts
    }

    private fun await(predicate: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!predicate() && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        assertTrue(predicate())
    }
}
