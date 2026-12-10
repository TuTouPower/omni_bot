package com.aiou.agent.agent

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class OpenApiRiskConfigTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Test
    fun `computer control defaults off with safe risk guard and stable port`() {
        val config = AgentConfig()
        assertFalse(config.apiEnabled)
        assertEquals(AgentConfig.DEFAULT_API_PORT, config.apiPort)
        assertEquals("", config.apiToken)
        assertTrue(config.riskGuardEnabled)
        assertEquals("", config.deviceId)
        assertEquals("", config.deviceGroup)
    }

    @Test
    fun `enabled computer control no longer requires a bearer token`() {
        val base = testAgentConfig()
        assertEquals(null, base.copy(apiEnabled = true, apiToken = "").validationError())
        assertTrue(base.copy(apiPort = 80).validationError()!!.contains("端口"))
    }

    @Test
    fun `computer control and risk guard persist through encrypted snapshot and passphrase backup`() {
        val secrets = InMemorySecretStore()
        val store = LocalAgentStore(context, secrets)
        val config = testAgentConfig(vlmModel = "private-model").copy(
            apiEnabled = true,
            apiPort = 18765,
            apiToken = "legacy-token-kept-for-old-snapshot-compat",
            riskGuardEnabled = false,
            deviceId = "1b538e483da5da4a3cbdc1b23c1b96e3",
            deviceName = "MEIZU20-96E3",
            deviceGroup = "B-02",
        )
        store.saveConfig(config)
        // 全对象快照往返：任何字段（含新增身份字段）丢失都会被这条断言拦住。
        val saved = LocalAgentStore(context, secrets).loadConfig()
        assertEquals(config, saved)
        assertTrue(saved.deviceId.isNotBlank())
        assertEquals("MEIZU20-96E3", saved.deviceName)

        val passphrase = "fixture backup passphrase".toCharArray()
        val backup = store.exportBackup(passphrase)
        assertFalse(backup.contains(config.apiToken))
        // 恢复到独立存储实例再读回，确保断言真的覆盖 export→restore 链路。
        val restoredStore = LocalAgentStore(context, InMemorySecretStore())
        restoredStore.restoreBackup(backup, passphrase)
        val restored = restoredStore.loadConfig()
        assertEquals(18765, restored.apiPort)
        assertEquals(config.apiToken, restored.apiToken)
        assertTrue(restored.apiEnabled)
        assertFalse(restored.riskGuardEnabled)
        assertEquals(saved.deviceId, restored.deviceId)
        assertEquals(saved.deviceName, restored.deviceName)
        assertEquals("B-02", restored.deviceGroup)
    }

    @Test
    fun `legacy snapshot lazily fills device id and default name`() {
        val legacy = """
            {"version":2,"config":{"vlm_profiles":[],"active_vlm_profile_id":null,"hid_token":"","scope_mode":"DAILY",
            "announce_steps":false,"max_steps":40,"stuck_threshold":3,"capture_short_side":720,
            "max_history":30,"history_days":7},"task_records":[],"user_memory":{},"pairing":null}
        """.trimIndent()
        val state = AgentState.decode(legacy)
        assertFalse(state.config.apiEnabled)
        assertEquals(AgentConfig.DEFAULT_API_PORT, state.config.apiPort)
        assertEquals("", state.config.apiToken)
        assertTrue(state.config.riskGuardEnabled)
        assertEquals("", state.config.deviceId)

        val secrets = InMemorySecretStore()
        val store = LocalAgentStore(context, secrets)
        secrets.write(LocalAgentStore.STATE, legacy)
        val loaded = store.deviceConfig()
        assertTrue(loaded.deviceId.isNotBlank())
        assertTrue(loaded.deviceName.isNotBlank())
        assertEquals("", loaded.deviceGroup)
        // 惰性补齐后立即落盘固定，多次读取稳定一致。
        assertEquals(loaded.deviceId, LocalAgentStore(context, secrets).deviceConfig().deviceId)
        assertEquals(loaded.deviceName, LocalAgentStore(context, secrets).deviceConfig().deviceName)
    }

    @Test
    fun `default device name derives from model and id suffix`() {
        val id = "0123456789abcdef0123456789abcdef"
        val name = DeviceIdentity.defaultName("My Phone (X)", id)
        assertTrue(name.startsWith("MyPhoneX-"))
        assertTrue(name.endsWith("CDEF"))
        assertEquals("CDEF", DeviceIdentity.shortSuffix(id))
        assertEquals(name, DeviceIdentity.defaultName("My Phone (X)", id))
        assertNotEquals(name, DeviceIdentity.defaultName("My Phone (X)", "fedcba98765432100123456789abc000"))
    }

    @Test
    fun `device name and group mutation rejects empty names and overlong fields`() {
        assertEquals("device_name 不能为空", DeviceIdentity.mutationError("  ", ""))
        assertTrue(DeviceIdentity.mutationError("x".repeat(33), "").orEmpty().contains("device_name"))
        assertTrue(DeviceIdentity.mutationError("ok", "g".repeat(33)).orEmpty().contains("device_group"))
        assertEquals(null, DeviceIdentity.mutationError("#01号机", "A"))
        assertEquals(null, DeviceIdentity.mutationError("ok", ""))
    }

    @Test
    fun `ensure keeps existing identity and fills only missing fields`() {
        val existing = AgentConfig(deviceId = "abc", deviceName = "#01号机", deviceGroup = "G")
        assertEquals(existing, DeviceIdentity.ensure(existing, "model") { "generated" })
        val filled = DeviceIdentity.ensure(AgentConfig(deviceGroup = "G"), "Model") { "0123456789abcdef" }
        assertEquals("0123456789abcdef", filled.deviceId)
        assertTrue(filled.deviceName.startsWith("Model-"))
        assertEquals("G", filled.deviceGroup)
    }
}
