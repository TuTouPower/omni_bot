package com.aiou.agent.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.widget.Button
import com.aiou.agent.R
import com.aiou.agent.agent.InMemorySecretStore
import com.aiou.agent.net.ReceiverPairing
import com.aiou.agent.service.AiOuAccessibilityService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.io.ByteArrayInputStream
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * 原主页底部常驻的电脑调试配对与共享按钮已随微信式单聊重构收纳进设置页「开发调试」弹窗；
 * 本测试覆盖新位置下「导入电脑调试配对文件不会自动触发画面共享，需显式点击才开启/停止共享」的安全契约。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class SharingLaunchTest {
    private var service: ServiceController<AiOuAccessibilityService>? = null
    private lateinit var pairingJson: String

    @Before
    fun setUp() {
        val secrets = InMemorySecretStore()
        AgentSettingsActivity.secretStoreFactory = { secrets }
        val cert = checkNotNull(javaClass.getResourceAsStream("/share_test_cert.pem"))
            .bufferedReader().use { it.readText() }
        val token = ByteArray(32).also { SecureRandom().nextBytes(it) }
        pairingJson = JSONObject()
            .put("url", "https://192.168.0.1:8443/frame")
            .put("token", Base64.getUrlEncoder().withoutPadding().encodeToString(token))
            .put("certificate", cert)
            .toString()
        ReceiverPairing.fromJson(pairingJson)
    }

    @After
    fun tearDown() {
        AgentSettingsActivity.secretStoreFactory = null
        AiOuAccessibilityService.instance?.stopSharing()
        service?.destroy()
        idle()
    }

    @Test
    fun `debug sheet importing a pairing enables share button without auto starting sharing`() {
        connectCaptureService()
        val (states, tracker) = trackSharing()
        Robolectric.buildActivity(AgentSettingsActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            activity.openSheet(SettingsSheetKind.DEBUG)
            idle()

            val shareButton = activity.findViewById<Button>(R.id.btnDebugMacShare)
            assertFalse(shareButton.isEnabled)

            val imported = CountDownLatch(1)
            val uri = Uri.parse("content://test/pairing.json")
            shadowOf(activity.contentResolver).registerInputStreamSupplier(uri) {
                object : ByteArrayInputStream(pairingJson.toByteArray()) {
                    override fun close() {
                        super.close()
                        imported.countDown()
                    }
                }
            }
            activity.findViewById<Button>(R.id.btnDebugImportPairing).performClick()
            val launched = shadowOf(activity).nextStartedActivityForResult
            shadowOf(activity).receiveResult(launched.intent, Activity.RESULT_OK, Intent().setData(uri))

            assertTrue("Pairing file was not read", imported.await(5, TimeUnit.SECONDS))
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (!shareButton.isEnabled && System.nanoTime() < deadline) {
                idle()
                Thread.sleep(5)
            }
            idle()
            assertTrue(shareButton.isEnabled)
            assertEquals("共享画面至电脑", shareButton.text.toString())
            assertFalse(AiOuAccessibilityService.state.value.sharing)
            assertFalse("Importing a pairing must never auto-start sharing", states.any { it })

            shareButton.performClick()
            idle()
            assertTrue(AiOuAccessibilityService.state.value.sharing)
            assertEquals("停止共享画面", shareButton.text.toString())

            shareButton.performClick()
            idle()
            assertFalse(AiOuAccessibilityService.state.value.sharing)
        }
        tracker.cancel()
    }

    @Test
    fun `main activity open_debug_share extra routes into settings debug sheet without auto sharing`() {
        connectCaptureService()
        MainActivity.secretStoreFactory = AgentSettingsActivity.secretStoreFactory
        try {
            val launchIntent = Intent(
                org.robolectric.RuntimeEnvironment.getApplication(),
                MainActivity::class.java,
            ).putExtra(MainActivity.EXTRA_OPEN_DEBUG_SHARE, true)
            Robolectric.buildActivity(MainActivity::class.java, launchIntent).setup().use { mainCtrl ->
                idle()
                val next = shadowOf(mainCtrl.get()).nextStartedActivity
                assertEquals(AgentSettingsActivity::class.java.name, next.component?.className)
                assertEquals(
                    ReadinessDiagnostics.SECTION_DEBUG,
                    next.getStringExtra(AgentSettingsActivity.EXTRA_FOCUS_SECTION),
                )
                assertFalse(AiOuAccessibilityService.state.value.sharing)
            }
        } finally {
            MainActivity.secretStoreFactory = null
        }
    }

    private fun trackSharing(): Pair<MutableList<Boolean>, Job> {
        val states = mutableListOf<Boolean>()
        val job = Job()
        CoroutineScope(Dispatchers.Unconfined + job).launch {
            AiOuAccessibilityService.state.collect { states += it.sharing }
        }
        return states to job
    }

    private fun connectCaptureService() {
        val controller = Robolectric.buildService(AiOuAccessibilityService::class.java).create()
        service = controller
        ReflectionHelpers.callInstanceMethod<Void>(controller.get(), "onServiceConnected")
        idle()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
}
