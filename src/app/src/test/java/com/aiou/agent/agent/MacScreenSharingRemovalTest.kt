package com.aiou.agent.agent

import com.aiou.agent.ui.MainActivity
import com.aiou.agent.ui.SettingsSheetKind
import com.aiou.agent.service.AiOuAccessibilityService
import com.aiou.agent.service.StandbyMode
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class MacScreenSharingRemovalTest {

    @Test
    fun `standby mode no longer exposes mac share`() {
        assertFalse(StandbyMode.values().any { it.name == "MAC_SHARE" })
    }

    @Test
    fun `accessibility service no longer exposes mac frame push api`() {
        val methods = AiOuAccessibilityService::class.java.declaredMethods.map { it.name }
        assertFalse("内部方法可能被 Kotlin 改名，需按名称片段检查: $methods", methods.any { it.contains("startSharing") })
        assertFalse("内部方法可能被 Kotlin 改名，需按名称片段检查: $methods", methods.any { it.contains("encodeBitmapForMacShare") })
    }

    @Test
    fun `settings keeps hard stop but removes the debug sharing sheet`() {
        assertFalse(SettingsSheetKind.entries.any { it.name == "DEBUG" })
        assertTrue(SettingsSheetKind.entries.any { it.name == "HARD_STOP" })
    }

    @Test
    fun `main activity no longer accepts the open debug share deep link extra`() {
        val fields = MainActivity::class.java.fields.map { it.name } +
            (MainActivity.Companion::class.java.declaredFields.map { it.name })
        assertFalse(fields.contains("EXTRA_OPEN_DEBUG_SHARE"))
    }

    @Test
    fun `agent state drops pairing while still reading legacy snapshots`() {
        val encoded = AgentState().encode()
        assertFalse(encoded.contains("pairing"))

        val legacy = encoded.replace("\"user_memory\":{}", "\"user_memory\":{},\"pairing\":\"legacy-pairing\"")
        val decoded = AgentState.decode(legacy)
        assertFalse(decoded.encode().contains("pairing"))

        val storeMethods = LocalAgentStore::class.java.declaredMethods.map { it.name }
        assertFalse("内部方法可能被 Kotlin 改名，需按名称片段检查: $storeMethods", storeMethods.any { it.contains("savePairing") })
        assertFalse("内部方法可能被 Kotlin 改名，需按名称片段检查: $storeMethods", storeMethods.any { it.contains("loadPairing") })
    }

    @Test
    fun `receiver pairing class is retired`() {
        try {
            Class.forName("com.aiou.agent.net.ReceiverPairing")
            throw AssertionError("ReceiverPairing 必须已删除")
        } catch (_: ClassNotFoundException) {
            // expected
        }
    }

    @Test
    fun `api audit and runtime log json do not embed retired receiver fields`() {
        val encoded = JSONObject(AgentState().encode())
        assertFalse(encoded.has("pairing"))
    }
}
