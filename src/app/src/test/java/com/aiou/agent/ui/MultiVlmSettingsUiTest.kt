package com.aiou.agent.ui

import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import com.aiou.agent.R
import com.aiou.agent.agent.LocalAgentStore
import com.aiou.agent.agent.SecretStore
import com.aiou.agent.agent.StandaloneAgentHost
import com.aiou.agent.agent.VlmMultimodalTester
import com.aiou.agent.agent.VlmProbeOutcome
import com.aiou.agent.agent.VlmProbeStatus
import com.aiou.agent.agent.VlmProfile
import com.aiou.agent.agent.VlmTemplate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class MultiVlmSettingsUiTest {
    private class MemorySecrets : SecretStore {
        val data = mutableMapOf<String, String>()
        override fun read(key: String): String? = data[key]
        override fun write(key: String, value: String) {
            data[key] = value
        }
    }

    private class FakeTester : VlmMultimodalTester {
        var outcome = VlmProbeOutcome(VlmProbeStatus.PASSED, "连接成功，已确认真实看图能力")
        val tested = mutableListOf<VlmProfile>()

        override fun probe(profile: VlmProfile): VlmProbeOutcome {
            tested += profile
            return outcome
        }
    }

    private lateinit var secrets: MemorySecrets
    private lateinit var tester: FakeTester

    @Before
    fun setUp() {
        secrets = MemorySecrets()
        tester = FakeTester()
        AgentSettingsActivity.secretStoreFactory = { secrets }
        AgentSettingsActivity.vlmTesterFactory = { tester }
    }

    @After
    fun tearDown() {
        AgentSettingsActivity.secretStoreFactory = null
        AgentSettingsActivity.vlmTesterFactory = null
        StandaloneAgentHost.resetForTest()
    }

    private fun idleUntil(condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!condition() && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        assertTrue("等待界面异步操作超时", condition())
    }

    private fun AgentSettingsActivity.fillEditor(
        name: String,
        baseUrl: String,
        key: String,
        model: String,
    ) {
        findViewById<EditText>(R.id.etVlmDisplayName).setText(name)
        findViewById<EditText>(R.id.etVlmBase).setText(baseUrl)
        findViewById<EditText>(R.id.etVlmKey).setText(key)
        findViewById<EditText>(R.id.etVlmModel).setText(model)
    }

    private fun AgentSettingsActivity.openModelSheet() {
        openSheet(SettingsSheetKind.MODEL_KEYS)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun AgentSettingsActivity.pressSaveProfile() {
        val save = findViewById<Button>(R.id.btnSaveVlmProfile)
        save.performClick()
        idleUntil { save.isEnabled }
    }

    @Test
    fun `save is blocked when the probe reports a text only model`() {
        val controller = Robolectric.buildActivity(AgentSettingsActivity::class.java).setup()
        val activity = controller.get()
        activity.openModelSheet()
        activity.findViewById<Button>(R.id.btnAddVlmProfile).performClick()
        activity.fillEditor("纯文本", "https://api.deepseek.com/v1", "k", "text-only")
        tester.outcome = VlmProbeOutcome(
            VlmProbeStatus.NON_MULTIMODAL,
            "该模型不支持图片输入（非多模态模型），欧宝强制要求使用多模态视觉大模型",
        )
        activity.pressSaveProfile()

        val store = LocalAgentStore(RuntimeEnvironment.getApplication(), secrets)
        assertTrue(store.loadConfig().vlmProfiles.isEmpty())
        val status = activity.findViewById<TextView>(R.id.tvVlmProbeStatus).text.toString()
        assertTrue(status, status.contains("不支持图片输入"))
        controller.pause().stop().destroy()
    }

    @Test
    fun `independent test button reports success without saving and lists profiles after save`() {
        val controller = Robolectric.buildActivity(AgentSettingsActivity::class.java).setup()
        val activity = controller.get()
        activity.openModelSheet()
        activity.findViewById<Button>(R.id.btnAddVlmProfile).performClick()
        activity.fillEditor("DeepSeek Flash", "https://api.deepseek.com/v1", "key-1", "deepseek-flash")

        val test = activity.findViewById<Button>(R.id.btnTestVlm)
        test.performClick()
        idleUntil { test.isEnabled }
        val store = LocalAgentStore(RuntimeEnvironment.getApplication(), secrets)
        assertTrue("测试按钮不得写入配置", store.loadConfig().vlmProfiles.isEmpty())
        assertTrue(activity.findViewById<TextView>(R.id.tvVlmProbeStatus).text.contains("成功"))
        assertEquals("deepseek-flash", tester.tested.single().model)
        controller.pause().stop().destroy()
    }

    @Test
    fun `profiles can be added switched and deleting the active one falls back to the first`() {
        val controller = Robolectric.buildActivity(AgentSettingsActivity::class.java).setup()
        val activity = controller.get()
        activity.openModelSheet()
        val store = LocalAgentStore(RuntimeEnvironment.getApplication(), secrets)

        activity.findViewById<Button>(R.id.btnAddVlmProfile).performClick()
        activity.fillEditor("一号", "https://api.deepseek.com/v1", "k1", "deepseek-flash")
        activity.pressSaveProfile()
        idleUntil { store.loadConfig().vlmProfiles.size == 1 }
        assertEquals("一号", store.loadConfig().activeVlmProfile()!!.displayName)

        activity.findViewById<Button>(R.id.btnAddVlmProfile).performClick()
        activity.findViewById<Spinner>(R.id.spinnerVlmTemplate).setSelection(1)
        activity.fillEditor("二号", "https://gateway.example.com/v1", "k2", "vision-flash")
        activity.pressSaveProfile()
        idleUntil { store.loadConfig().vlmProfiles.size == 2 }
        assertEquals("一号", store.loadConfig().activeVlmProfile()!!.displayName)

        val second = store.loadConfig().vlmProfiles[1]
        assertTrue(activity.findViewById<View>(R.id.llVlmProfileList).findViewWithTag<View>("vlm_profile_${second.id}") != null)
        activity.findViewById<View>(R.id.llVlmProfileList)
            .findViewWithTag<View>("vlm_profile_${second.id}")
            .performClick()
        idleUntil { store.loadConfig().activeVlmProfileId == second.id }
        assertEquals("二号", store.loadConfig().activeVlmProfile()!!.displayName)

        val edit = activity.findViewById<View>(R.id.llVlmProfileList)
            .findViewWithTag<View>("vlm_edit_${second.id}")
        edit.performClick()
        activity.pressDeleteProfile()
        idleUntil { store.loadConfig().vlmProfiles.size == 1 }
        assertEquals("一号", store.loadConfig().activeVlmProfile()!!.displayName)
        assertEquals(VlmTemplate.DEEPSEEK_OFFICIAL, store.loadConfig().activeVlmProfile()!!.template)
        controller.pause().stop().destroy()
    }

    private fun AgentSettingsActivity.pressDeleteProfile() {
        val delete = findViewById<Button>(R.id.btnDeleteVlmProfile)
        delete.performClick()
        idleUntil { delete.isEnabled }
    }
}
