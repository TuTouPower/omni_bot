package com.aiou.agent.ui

import android.content.ClipboardManager
import android.os.Looper
import android.widget.Button
import android.widget.EditText
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.aiou.agent.R
import com.aiou.agent.agent.AgentConfig
import com.aiou.agent.agent.InMemorySecretStore
import com.aiou.agent.agent.LocalAgentStore
import com.aiou.agent.agent.SecretStore
import com.aiou.agent.api.OpenApiEndpoints
import com.aiou.agent.api.OpenApiServiceHost
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
        OpenApiServiceHost.stop()
    }

    private fun app() = RuntimeEnvironment.getApplication()

    @Test
    fun `open api defaults off and risk guard defaults on in the sheet`() {
        val secrets = InMemorySecretStore()
        AgentSettingsActivity.secretStoreFactory = { secrets }
        Robolectric.buildActivity(AgentSettingsActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val store = LocalAgentStore(app(), secrets)
            val defaults = store.loadConfig()
            assertFalse(defaults.apiEnabled)
            assertTrue(defaults.riskGuardEnabled)
            activity.openSheet(SettingsSheetKind.OPEN_API_SECURITY)
            assertFalse(activity.findViewById<Switch>(R.id.swOpenApi).isChecked)
            assertTrue(activity.findViewById<Switch>(R.id.swRiskGuard).isChecked)
            assertTrue(activity.findViewById<TextView>(R.id.tvOpenApiEndpoint).text.contains("未开启"))
            assertEquals("", activity.findViewById<EditText>(R.id.etApiToken).text.toString())
        }
    }

    @Test
    fun `enabling open api generates a token and persists port and token`() {
        val secrets = InMemorySecretStore()
        AgentSettingsActivity.secretStoreFactory = { secrets }
        Robolectric.buildActivity(AgentSettingsActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val store = LocalAgentStore(app(), secrets)
            activity.openSheet(SettingsSheetKind.OPEN_API_SECURITY)
            activity.findViewById<Switch>(R.id.swOpenApi).performClick()
            await { store.loadConfig().apiEnabled }
            val saved = store.loadConfig()
            assertEquals(43, saved.apiToken.length)
            assertEquals(saved.apiToken, activity.findViewById<EditText>(R.id.etApiToken).text.toString())
            assertTrue(
                activity.findViewById<TextView>(R.id.tvOpenApiEndpoint).text.contains("已开启") ||
                    activity.findViewById<TextView>(R.id.tvOpenApiEndpoint).text.contains("监听"),
            )

            val port = activity.findViewById<EditText>(R.id.etApiPort)
            port.setText("18765")
            activity.findViewById<Button>(R.id.btnSaveApiPort).performClick()
            await { store.loadConfig().apiPort == 18765 }

            val oldToken = saved.apiToken
            activity.findViewById<Button>(R.id.btnRegenerateApiToken).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            val dialog = ShadowDialog.getLatestDialog() as AlertDialog
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            await { store.loadConfig().apiToken != oldToken }
            assertEquals(43, store.loadConfig().apiToken.length)

            activity.findViewById<Button>(R.id.btnCopyApiToken).performClick()
            val clipboard = app().getSystemService(ClipboardManager::class.java)
            assertEquals(store.loadConfig().apiToken, clipboard.primaryClip?.getItemAt(0)?.text.toString())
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
            assertTrue(activity.findViewById<TextView>(R.id.tvOpenApiStatus).text.contains("1024..65535"))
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

            val status = activity.findViewById<TextView>(R.id.tvOpenApiStatus).text.toString()
            assertTrue("端口保存反馈不得被重绘覆盖，实际为：$status", status.contains("端口已保存"))
            assertTrue(activity.findViewById<TextView>(R.id.tvRiskGuardState).text.contains("风险拦截"))
        }
    }

    @Test
    fun `api and risk flags round trip through encrypted snapshot and backup`() {
        val secrets = InMemorySecretStore()
        val store = LocalAgentStore(app(), secrets)
        val config = store.loadConfig().copy(
            apiEnabled = true,
            apiPort = 19000,
            apiToken = AgentConfig().withGeneratedApiToken().apiToken,
            riskGuardEnabled = false,
        )
        store.saveConfig(config)
        val passphrase = "open api backup passphrase".toCharArray()
        val backup = store.exportBackup(passphrase)
        LocalAgentStore(app(), InMemorySecretStore()).restoreBackup(backup, passphrase)
        val restored = store.loadConfig()
        assertEquals(19000, restored.apiPort)
        assertEquals(config.apiToken, restored.apiToken)
        assertFalse(restored.riskGuardEnabled)
        assertNotEquals("", restored.apiToken)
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
            val status = activity.findViewById<TextView>(R.id.tvOpenApiStatus)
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
    fun `endpoint sheet shows the real address and api switches stay independent`() {
        val secrets = InMemorySecretStore()
        AgentSettingsActivity.secretStoreFactory = { secrets }
        Robolectric.buildActivity(AgentSettingsActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val store = LocalAgentStore(app(), secrets)
            activity.openSheet(SettingsSheetKind.OPEN_API_SECURITY)

            activity.findViewById<Switch>(R.id.swOpenApi).performClick()
            await { store.loadConfig().apiEnabled }
            val port = store.loadConfig().apiPort
            val endpoint = activity.findViewById<TextView>(R.id.tvOpenApiEndpoint)
            assertTrue(
                "端点展示应含按当前端口派生的实际地址 ${OpenApiEndpoints.display(port)}，实际为：${endpoint.text}",
                endpoint.text.contains(OpenApiEndpoints.display(port)),
            )
            assertTrue(endpoint.text.contains(":$port"))

            // 关闭风险拦截不联动关闭开放 API。
            val riskSwitch = activity.findViewById<Switch>(R.id.swRiskGuard)
            riskSwitch.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            val dialog = ShadowDialog.getLatestDialog() as AlertDialog
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            await { !store.loadConfig().riskGuardEnabled }
            assertTrue(store.loadConfig().apiEnabled)
            assertTrue(endpoint.text.contains(OpenApiEndpoints.display(port)))

            // 关闭开放 API 不联动改动风险开关状态。
            activity.findViewById<Switch>(R.id.swOpenApi).performClick()
            await { !store.loadConfig().apiEnabled }
            assertFalse(store.loadConfig().riskGuardEnabled)
            assertFalse(riskSwitch.isChecked)
        }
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
