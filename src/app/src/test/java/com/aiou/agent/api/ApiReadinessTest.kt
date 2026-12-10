package com.aiou.agent.api

import com.aiou.agent.ui.CheckupItem
import com.aiou.agent.ui.CheckupReport
import com.aiou.agent.ui.QuickFixAction
import com.aiou.agent.ui.ReadinessLightId
import com.aiou.agent.ui.ReadinessLightState
import com.aiou.agent.ui.ReadinessSeverity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class ApiReadinessTest {
    private fun report(): CheckupReport {
        val vlm = CheckupItem(
            id = ApiReadiness.VLM_ITEM_ID,
            light = ReadinessLightId.MODEL_API,
            title = "多模态大模型接口",
            ready = false,
            severity = ReadinessSeverity.ERROR,
            reason = "尚未添加多模态大模型",
            fixLabel = "去添加模型",
            fixAction = QuickFixAction.OPEN_AGENT_SETTINGS,
        )
        val okay = CheckupItem(
            id = "accessibility",
            light = ReadinessLightId.SCREEN_AND_NOTIFICATION,
            title = "无障碍看屏服务",
            ready = true,
            severity = ReadinessSeverity.READY,
            reason = "已绑定",
            fixLabel = "",
            fixAction = QuickFixAction.NONE,
        )
        val lights = listOf(
            ReadinessLightState(
                id = ReadinessLightId.MODEL_API,
                title = "大模型接口",
                ready = false,
                severity = ReadinessSeverity.ERROR,
                badgeText = "待处理",
                summary = "多模态大模型接口",
                focusItemId = ApiReadiness.VLM_ITEM_ID,
            ),
            ReadinessLightState(
                id = ReadinessLightId.SCREEN_AND_NOTIFICATION,
                title = "看屏与通知",
                ready = true,
                severity = ReadinessSeverity.READY,
                badgeText = "已就绪",
                summary = "已就绪",
                focusItemId = "accessibility",
            ),
        )
        return CheckupReport(lights, listOf(vlm, okay), allReady = false, abnormalCount = 1, overallSummary = "")
    }

    @Test
    fun `standalone keeps vlm item as a real blocker`() {
        val json = ApiReadiness.toJson(report(), ApiEdition.STANDALONE, vlmApplicable = true)
        assertTrue(json.getBoolean("vlm_applicable"))
        assertFalse(json.getBoolean("all_ready"))
        val items = json.getJSONArray("items")
        val vlm = (0 until items.length()).map { items.getJSONObject(it) }
            .first { it.getString("id") == ApiReadiness.VLM_ITEM_ID }
        assertFalse(vlm.getBoolean("ready"))
        assertTrue(vlm.getBoolean("applicable"))
    }

    @Test
    fun `bridge marks vlm as not applicable instead of an error`() {
        val json = ApiReadiness.toJson(report(), ApiEdition.BRIDGE, vlmApplicable = false)
        assertFalse(json.getBoolean("vlm_applicable"))
        val items = json.getJSONArray("items")
        val vlm = (0 until items.length()).map { items.getJSONObject(it) }
            .first { it.getString("id") == ApiReadiness.VLM_ITEM_ID }
        assertTrue(vlm.getBoolean("ready"))
        assertFalse(vlm.getBoolean("applicable"))
        assertEquals(ApiReadiness.VLM_NOT_APPLICABLE_REASON, vlm.getString("reason"))
        // 唯一异常被标记为不适用后整机就绪。
        assertTrue(json.getBoolean("all_ready"))
    }
}
