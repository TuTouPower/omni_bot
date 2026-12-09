package com.aiou.agent.ui

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.aiou.agent.agent.AgentScopeMode
import com.aiou.agent.agent.CapsulePhase
import com.aiou.agent.agent.LiveSessionState
import com.aiou.agent.agent.LocalAgentRuntime
import com.aiou.agent.agent.RiskHandoffKind
import com.aiou.agent.agent.TaskRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], qualifiers = "w390dp-h844dp-xxhdpi")
class RiskHandoffChatCardUiTest {

    private fun render(
        records: List<TaskRecord> = emptyList(),
        liveSession: LiveSessionState = LiveSessionState(),
        onResumeHandoff: () -> Unit = {},
        onReturnToApp: () -> Unit = {},
        onDismiss: () -> Unit = {},
    ): LinearLayout {
        val context = RuntimeEnvironment.getApplication()
        val stream = LinearLayout(context)
        ChatStreamRenderer.renderChatStream(
            context = context,
            container = stream,
            records = records,
            liveSession = liveSession,
            activeWakeWord = "",
            copiedRecordId = null,
            scopeMode = AgentScopeMode.DAILY,
            onCopyRecord = {},
            onQuickSuggestion = {},
            onResumeHandoff = onResumeHandoff,
            onReturnToApp = onReturnToApp,
            onDismissSession = onDismiss,
        )
        return stream
    }

    private fun collectVisibleText(root: View): String {
        val sb = StringBuilder()
        fun visit(view: View) {
            if (view.visibility != View.VISIBLE) return
            if (view is TextView) sb.append(view.text).append('\n')
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) visit(view.getChildAt(i))
            }
        }
        visit(root)
        return sb.toString()
    }

    @Test
    fun `confirm and safety handoff cards use distinct status and natural details`() {
        val records = listOf(
            TaskRecord(
                id = "confirm",
                goal = "点一杯热奶茶",
                status = LocalAgentRuntime.STATUS_BLOCKED_RISK,
                reply = "已选好热奶茶并来到支付页，请本人核对金额后完成付款",
                createdAtMs = 1_000L,
                blockedReason = "等待本人确认支付",
                handoffKind = RiskHandoffKind.CONFIRM,
            ),
            TaskRecord(
                id = "safety",
                goal = "清理账号缓存",
                status = LocalAgentRuntime.STATUS_BLOCKED_RISK,
                reply = "动作涉及删除，为避免数据丢失，请本人核对后我再继续",
                createdAtMs = 2_000L,
                blockedReason = "动作涉及删除操作",
                handoffKind = RiskHandoffKind.SAFETY,
            ),
        )
        val text = collectVisibleText(render(records = records))
        assertTrue("常规交接应展示待本人确认: $text", text.contains("待本人确认"))
        assertTrue("常规交接应展示模型上下文文案: $text", text.contains("已选好热奶茶并来到支付页"))
        assertTrue("应展示具体确认原因: $text", text.contains("等待本人确认支付"))
        assertTrue("安全风险应展示明确告警: $text", text.contains("安全风险"))
        assertTrue("应展示具体安全原因: $text", text.contains("动作涉及删除操作"))
        assertFalse("常规与安全状态不能混用同一文案: $text", text.contains("已停手接管"))
    }

    @Test
    fun `live handoff card keeps resume return and collapse actions`() {
        var resumed = 0
        var returned = 0
        var dismissed = 0
        val stream = render(
            liveSession = LiveSessionState(
                phase = CapsulePhase.HANDOFF,
                handoffKind = RiskHandoffKind.SAFETY,
                handoffReason = "检测到密码输入框",
            ),
            onResumeHandoff = { resumed++ },
            onReturnToApp = { returned++ },
            onDismiss = { dismissed++ },
        )
        val resume = stream.findViewWithTag<View>(ChatStreamRenderer.TAG_RESUME_HANDOFF_BTN)
        val returnButton = stream.findViewWithTag<View>(ChatStreamRenderer.TAG_RETURN_APP_BTN)
        val dismiss = stream.findViewWithTag<View>(ChatStreamRenderer.TAG_DISMISS_SESSION_BTN)
        assertNotNull(resume)
        assertNotNull(returnButton)
        assertNotNull(dismiss)
        assertEquals("我已处理，继续", (resume as TextView).text.toString())
        resume.performClick()
        returnButton.performClick()
        dismiss.performClick()
        assertEquals(1, resumed)
        assertEquals(1, returned)
        assertEquals(1, dismissed)
    }

    @Test
    fun `handoff card fits compact chat width`() {
        val stream = render(
            records = listOf(
                TaskRecord(
                    id = "safety",
                    goal = "删除订单",
                    status = LocalAgentRuntime.STATUS_BLOCKED_RISK,
                    reply = "动作涉及删除，为避免数据丢失，请本人核对后我再继续",
                    createdAtMs = 1_000L,
                    blockedReason = "动作涉及删除操作",
                    handoffKind = RiskHandoffKind.SAFETY,
                ),
            ),
        )
        val screen = FrameLayout(RuntimeEnvironment.getApplication()).apply { addView(stream) }
        // 用 UNSPECIFIED 取卡片与三按钮操作条的内在宽度；若任一行横向溢出，stream 的内在宽度会超过聊天区。
        screen.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        assertTrue("任务卡片不能横向溢出聊天区: ${stream.measuredWidth}", stream.measuredWidth <= 1080)
    }
}
