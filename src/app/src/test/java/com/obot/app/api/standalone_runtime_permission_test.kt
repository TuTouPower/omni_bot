package com.obot.app.api

import android.Manifest
import com.obot.app.agent.InMemorySecretStore
import com.obot.app.agent.LocalAgentStore
import com.obot.app.ui.PermissionRequestActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** t0180 生产运行时拉起分发：未知/已授/未授三态经真实 StandaloneOpenApiRuntime 执行。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class StandaloneRuntimePermissionTest {
    private fun runtime(): StandaloneOpenApiRuntime {
        val app = RuntimeEnvironment.getApplication()
        return StandaloneOpenApiRuntime(app, LocalAgentStore(app, InMemorySecretStore()))
    }

    @Test
    fun `unknown permission id is rejected without launching`() {
        val app = RuntimeEnvironment.getApplication()
        val outcome = runtime().requestOptionalPermission("nope")
        assertEquals(ApiPermissionRequestOutcome.UnknownPermission, outcome)
        assertNull(shadowOf(app).nextStartedActivity)
    }

    @Test
    fun `already granted permission returns without launching`() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_IMAGES)
        val outcome = runtime().requestOptionalPermission("media_images")
        assertEquals(ApiPermissionRequestOutcome.AlreadyGranted, outcome)
        assertNull(shadowOf(app).nextStartedActivity)
    }

    @Test
    fun `files_all status follows external storage manager state not runtime permission`() {
        try {
            com.obot.app.agent.StandaloneAgentHost.externalStorageManagerChecker = { true }
            val grantedJson = runtime().permissionStatusJson()
            val grantedEntry = (0 until grantedJson.getJSONArray("permissions").length())
                .map { grantedJson.getJSONArray("permissions").getJSONObject(it) }
                .first { it.getString("id") == "files_all" }
            assertEquals(true, grantedEntry.getBoolean("granted"))

            val grantedOutcome = runtime().requestOptionalPermission("files_all")
            assertEquals(ApiPermissionRequestOutcome.AlreadyGranted, grantedOutcome)
        } finally {
            com.obot.app.agent.StandaloneAgentHost.externalStorageManagerChecker =
                { runCatching { android.os.Environment.isExternalStorageManager() }.getOrDefault(false) }
        }
    }

    @Test
    fun `contacts and sms status reflect runtime grants and permission lists`() {
        val app = RuntimeEnvironment.getApplication()
        com.obot.app.agent.StandaloneAgentHost.externalStorageManagerChecker = { false }

        fun entry(id: String): org.json.JSONObject {
            val json = runtime().permissionStatusJson()
            val arr = json.getJSONArray("permissions")
            return (0 until arr.length()).map { arr.getJSONObject(it) }.first { it.getString("id") == id }
        }

        val deniedContacts = entry("contacts_read")
        assertEquals(false, deniedContacts.getBoolean("granted"))
        assertEquals(
            Manifest.permission.READ_CONTACTS,
            deniedContacts.getJSONArray("permissions").getString(0),
        )
        assertEquals(false, entry("sms_read").getBoolean("granted"))

        shadowOf(app).grantPermissions(
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.READ_SMS,
        )
        val grantedContacts = entry("contacts_read")
        assertEquals(true, grantedContacts.getBoolean("granted"))
        assertEquals(
            Manifest.permission.READ_CONTACTS,
            grantedContacts.getJSONArray("permissions").getString(0),
        )
        val grantedSms = entry("sms_read")
        assertEquals(true, grantedSms.getBoolean("granted"))
        assertEquals(
            Manifest.permission.READ_SMS,
            grantedSms.getJSONArray("permissions").getString(0),
        )
    }

    @Test
    fun `ungranted runtime permission launches transparent request activity`() {
        val app = RuntimeEnvironment.getApplication()
        val outcome = runtime().requestOptionalPermission("media_images")
        assertEquals(ApiPermissionRequestOutcome.Launched, outcome)
        val intent = shadowOf(app).nextStartedActivity
        assertEquals(PermissionRequestActivity::class.java.name, intent?.component?.className)
    }
}
