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
    fun `ungranted runtime permission launches transparent request activity`() {
        val app = RuntimeEnvironment.getApplication()
        val outcome = runtime().requestOptionalPermission("media_images")
        assertEquals(ApiPermissionRequestOutcome.Launched, outcome)
        val intent = shadowOf(app).nextStartedActivity
        assertEquals(PermissionRequestActivity::class.java.name, intent?.component?.className)
    }
}
