package com.aiou.agent.agent

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun `open api defaults off with safe risk guard and stable port`() {
        val config = AgentConfig()
        assertFalse(config.apiEnabled)
        assertEquals(AgentConfig.DEFAULT_API_PORT, config.apiPort)
        assertEquals("", config.apiToken)
        assertTrue(config.riskGuardEnabled)
    }

    @Test
    fun `api token generator produces high entropy url safe tokens`() {
        val first = ApiTokenGenerator.generate()
        val second = ApiTokenGenerator.generate()
        assertEquals(43, first.length)
        assertTrue(first != second)
        assertTrue(first.all { it.isLetterOrDigit() || it == '_' || it == '-' })
    }

    @Test
    fun `open api and risk guard persist through encrypted snapshot and passphrase backup`() {
        val secrets = InMemorySecretStore()
        val store = LocalAgentStore(context, secrets)
        val config = testAgentConfig(vlmModel = "private-model").copy(
            apiEnabled = true,
            apiPort = 18765,
            apiToken = ApiTokenGenerator.generate(),
            riskGuardEnabled = false,
        )
        store.saveConfig(config)
        assertEquals(config, LocalAgentStore(context, secrets).loadConfig())

        val passphrase = "fixture backup passphrase".toCharArray()
        val backup = store.exportBackup(passphrase)
        assertFalse(backup.contains(config.apiToken))
        LocalAgentStore(context, InMemorySecretStore()).restoreBackup(backup, passphrase)
        val restored = LocalAgentStore(context, secrets).loadConfig()
        assertEquals(18765, restored.apiPort)
        assertEquals(config.apiToken, restored.apiToken)
        assertTrue(restored.apiEnabled)
        assertFalse(restored.riskGuardEnabled)
    }

    @Test
    fun `legacy snapshot defaults to api off and risk guard on`() {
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
    }

    @Test
    fun `enabled api requires strong token and valid port`() {
        val base = testAgentConfig()
        assertTrue(base.copy(apiEnabled = true, apiToken = "").validationError()!!.contains("Token"))
        assertTrue(base.copy(apiEnabled = true, apiToken = "short").validationError()!!.contains("Token"))
        assertTrue(base.copy(apiPort = 80).validationError()!!.contains("端口"))
        assertEquals(null, base.copy(apiEnabled = true, apiToken = ApiTokenGenerator.generate()).validationError())
    }
}
