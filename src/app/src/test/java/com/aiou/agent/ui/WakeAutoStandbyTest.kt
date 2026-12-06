package com.aiou.agent.ui

import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbManager
import android.net.Uri
import android.nfc.NfcAdapter
import android.os.Looper
import android.widget.Button
import android.widget.TextView
import com.aiou.agent.R
import com.aiou.agent.agent.InMemorySecretStore
import com.aiou.agent.net.ReceiverPairing
import com.aiou.agent.service.AiOuAccessibilityService
import com.aiou.agent.service.StopSharingReceiver
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertFalse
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
import java.io.ByteArrayInputStream
import java.security.SecureRandom
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class WakeAutoStandbyTest {
    private val prefs
        get() = RuntimeEnvironment.getApplication()
            .getSharedPreferences("screen_receiver", Context.MODE_PRIVATE)
    private var service: ServiceController<AiOuAccessibilityService>? = null

    @Before
    fun pairTestReceiver() {
        val secrets = InMemorySecretStore()
        MainActivity.secretStoreFactory = { secrets }
        val cert = checkNotNull(javaClass.getResourceAsStream("/share_test_cert.pem"))
            .bufferedReader().use { it.readText() }
        val token = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val json = JSONObject()
            .put("url", "https://192.168.0.1:8443/frame")
            .put("token", Base64.getUrlEncoder().withoutPadding().encodeToString(token))
            .put("certificate", cert)
            .toString()
        ReceiverPairing.fromJson(json)
        prefs.edit().putString("pairing", json).commit()
    }

    @After
    fun destroyService() {
        MainActivity.secretStoreFactory = null
        service?.destroy()
        idle()
    }

    @Test
    fun `wake intents auto-enter standby and hand the screen back`() {
        connectCaptureService()
        for (intent in wakeIntents()) {
            AiOuAccessibilityService.instance?.stopSharing()
            idle()
            val activity = Robolectric.buildActivity(MainActivity::class.java, intent).setup()
            idle()
            assertTrue("Wake must start standby for ${intent.action}", AiOuAccessibilityService.state.value.sharing)
            assertTrue("Wake must return to background for ${intent.action}", activity.get().isFinishing)
            activity.pause().stop().destroy()
        }
    }

    @Test
    fun `missing pairing keeps guidance on screen instead of returning to background`() {
        prefs.edit().remove("pairing").commit()
        connectCaptureService()
        val activity = Robolectric.buildActivity(MainActivity::class.java, wakeIntents().first()).setup()
        idle()
        assertFalse(AiOuAccessibilityService.state.value.sharing)
        assertFalse("Missing prerequisites must keep the guidance screen", activity.get().isFinishing)
        val status = activity.get().findViewById<TextView>(R.id.tvStatus).text.toString()
        assertTrue("Guidance must name the missing prerequisite: $status", status.contains("配对"))
        activity.pause().stop().destroy()
    }

    @Test
    fun `wake before service binds shows recovery guidance`() {
        val activity = Robolectric.buildActivity(MainActivity::class.java, wakeIntents().first()).setup()
        idle()
        assertFalse(AiOuAccessibilityService.state.value.sharing)
        assertFalse(activity.get().isFinishing)
        val status = activity.get().findViewById<TextView>(R.id.tvStatus).text.toString()
        assertTrue("Guidance must name the service recovery: $status", status.contains("服务"))
        activity.pause().stop().destroy()
    }

    @Test
    fun `manual stop followed by a physical wake re-enters standby`() {
        connectCaptureService()
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup()
        val shareButton = activity.get().findViewById<Button>(R.id.btnShare)
        shareButton.performClick()
        idle()
        assertTrue(AiOuAccessibilityService.state.value.sharing)
        shareButton.performClick()
        idle()
        assertFalse(AiOuAccessibilityService.state.value.sharing)

        activity.newIntent(wakeIntents().last())
        idle()
        assertTrue("A new physical wake must re-enter standby", AiOuAccessibilityService.state.value.sharing)
        assertTrue(activity.get().isFinishing)
        activity.pause().stop().destroy()
    }

    @Test
    fun `wake before service binds enters standby once binding completes`() {
        shadowOf(RuntimeEnvironment.getApplication())
            .grantPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS)
        val activity = Robolectric.buildActivity(MainActivity::class.java, wakeIntents().first()).setup()
        idle()
        assertFalse(AiOuAccessibilityService.state.value.sharing)
        assertFalse(activity.get().isFinishing)

        connectCaptureService()
        idle()
        assertTrue("Standby must resume after the service binds", AiOuAccessibilityService.state.value.sharing)
        assertTrue(activity.get().isFinishing)
        activity.pause().stop().destroy()
    }

    @Test
    fun `notification stop action tears down standby`() {
        connectCaptureService()
        val activity = Robolectric.buildActivity(MainActivity::class.java, wakeIntents().first()).setup()
        idle()
        assertTrue(AiOuAccessibilityService.state.value.sharing)
        StopSharingReceiver().onReceive(RuntimeEnvironment.getApplication(), Intent())
        idle()
        assertFalse("Notification stop must end standby", AiOuAccessibilityService.state.value.sharing)
        activity.pause().stop().destroy()
    }

    private fun connectCaptureService() {
        val controller = Robolectric.buildService(AiOuAccessibilityService::class.java).create()
        service = controller
        ReflectionHelpers.callInstanceMethod<Void>(controller.get(), "onServiceConnected")
        idle()
        assertTrue("Capture service is connected", AiOuAccessibilityService.state.value.connected)
    }

    private fun wakeIntents() = listOf(
        Intent(Intent.ACTION_VIEW, Uri.parse("aiou://wake")),
        Intent(NfcAdapter.ACTION_NDEF_DISCOVERED, Uri.parse("aiou://wake")),
        Intent(UsbManager.ACTION_USB_DEVICE_ATTACHED)
    )

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
}
