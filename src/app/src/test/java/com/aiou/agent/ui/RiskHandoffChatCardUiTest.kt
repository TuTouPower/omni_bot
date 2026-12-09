package com.aiou.agent.ui

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.aiou.agent.R
import com.aiou.agent.agent.AgentScopeMode
import com.aiou.agent.agent.CapsulePhase
import com.aiou.agent.agent.LiveSessionState
import com.aiou.agent.agent.LocalAgentRuntime
import com.aiou.agent.agent.RiskHandoffKind
import com.aiou.agent.agent.TaskRecord
import com.aiou.agent.service.CapsuleActions
import com.aiou.agent.service.EdgeCapsuleViewBuilder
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

    private fun findTextViewByExactText(root: View, exact: String): TextView? {
        var found: TextView? = null
        fun visit(view: View) {
            if (found != null || view.visibility != View.VISIBLE) return
            if (view is TextView && view.text.toString() == exact) {
                found = view
                return
            }
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) visit(view.getChildAt(i))
            }
        }
        visit(root)
        return found
    }

    private fun confirmRecord() = TaskRecord(
        id = "confirm",
        goal = "点一杯热奶茶",
        status = LocalAgentRuntime.STATUS_BLOCKED_RISK,
        reply = "已选好热奶茶并来到支付页，请本人核对金额后完成付款",
        createdAtMs = 1_000L,
        blockedReason = "等待本人确认支付",
        handoffKind = RiskHandoffKind.CONFIRM,
    )

    private fun safetyRecord() = TaskRecord(
        id = "safety",
        goal = "清理账号缓存",
        status = LocalAgentRuntime.STATUS_BLOCKED_RISK,
        reply = "动作涉及删除，为避免数据丢失，请本人核对后我再继续",
        createdAtMs = 2_000L,
        blockedReason = "动作涉及删除操作",
        handoffKind = RiskHandoffKind.SAFETY,
    )

    @Test
    fun `confirm card alone shows confirm status amber accent and no safety wording`() {
        val context = RuntimeEnvironment.getApplication()
        val stream = render(records = listOf(confirmRecord()))
        val text = collectVisibleText(stream)
        assertTrue("常规交接应展示待本人确认: $text", text.contains("待本人确认"))
        assertTrue("常规交接应展示模型上下文文案: $text", text.contains("已选好热奶茶并来到支付页"))
        assertTrue("应展示具体确认原因: $text", text.contains("等待本人确认支付"))
        assertFalse("CONFIRM 单卡不得混入 SAFETY 文案: $text", text.contains("安全风险"))
        assertFalse("历史卡不得要求点击实时会话条按钮: $text", text.contains("我已处理，继续"))
        assertTrue("历史卡须给出可执行下一步: $text", text.contains("重新发起任务"))

        val status = findTextViewByExactText(stream, "待本人确认")
        assertNotNull(status)
        assertEquals(
            ContextCompat.getColor(context, R.color.amber_accent),
            status!!.currentTextColor,
        )
    }

    @Test
    fun `safety card alone shows safety status danger accent and no confirm wording`() {
        val context = RuntimeEnvironment.getApplication()
        val stream = render(records = listOf(safetyRecord()))
        val text = collectVisibleText(stream)
        assertTrue("安全风险应展示明确告警: $text", text.contains("安全风险已停手"))
        assertTrue("应展示具体安全原因: $text", text.contains("动作涉及删除操作"))
        assertFalse("SAFETY 单卡不得混入 CONFIRM 待本人确认状态: $text", text.contains("待本人确认"))

        val status = findTextViewByExactText(stream, "安全风险已停手")
        assertNotNull(status)
        assertEquals(
            ContextCompat.getColor(context, R.color.danger_accent),
            status!!.currentTextColor,
        )
    }

    @Test
    fun `self app card and capsule never show model technical instructions`() {
        val userMessage = "检测到当前停留在欧宝自身界面，已暂停以免误操作，请切换到目标应用后我再继续"
        val record = TaskRecord(
            id = "self-app",
            goal = "打开美团",
            status = LocalAgentRuntime.STATUS_BLOCKED_RISK,
            reply = userMessage,
            createdAtMs = 1_000L,
            blockedReason = "禁止对本助手自身界面执行点击或输入动作，请切换到目标应用",
            handoffKind = RiskHandoffKind.SELF_APP,
        )
        val cardText = collectVisibleText(render(records = listOf(record)))
        assertTrue("自身界面卡须展示独立状态: $cardText", cardText.contains("自身界面已停手"))
        assertTrue("自身界面卡须展示用户化说明: $cardText", cardText.contains("自身界面"))
        assertFalse("卡片不得展示 home 技术指令: $cardText", cardText.lowercase().contains("home"))
        assertFalse("卡片不得展示 launch 技术指令: $cardText", cardText.lowercase().contains("launch"))
        assertFalse("自身界面卡不得套用安全风险标题: $cardText", cardText.contains("安全风险已停手"))
        assertFalse("自身界面卡不得套用待本人确认标题: $cardText", cardText.contains("待本人确认"))

        val context = RuntimeEnvironment.getApplication()
        val capsule = EdgeCapsuleViewBuilder.createAndBind(
            context,
            LiveSessionState(
                phase = CapsulePhase.HANDOFF,
                handoffKind = RiskHandoffKind.SELF_APP,
                handoffReason = userMessage,
            ),
            CapsuleActions(
                onHardStop = {},
                onResumeAfterStop = {},
                onCompleteHandoff = {},
                onReturnToApp = {},
            ),
        )
        val capsuleText = collectVisibleText(capsule)
        assertTrue("胶囊须展示自身界面标题: $capsuleText", capsuleText.contains("自身界面"))
        assertFalse("胶囊不得展示 home 技术指令: $capsuleText", capsuleText.lowercase().contains("home"))
        assertFalse("胶囊不得展示 launch 技术指令: $capsuleText", capsuleText.lowercase().contains("launch"))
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
    fun `handoff card with three button bar fits 330dp column width`() {
        val context = RuntimeEnvironment.getApplication()
        val stream = render(
            records = listOf(confirmRecord()),
            liveSession = LiveSessionState(
                phase = CapsulePhase.HANDOFF,
                handoffKind = RiskHandoffKind.CONFIRM,
                handoffReason = "已选好热奶茶并来到支付页，请本人核对金额后完成付款",
            ),
        )
        val resume = stream.findViewWithTag<TextView>(ChatStreamRenderer.TAG_RESUME_HANDOFF_BTN)
        val returnButton = stream.findViewWithTag<TextView>(ChatStreamRenderer.TAG_RETURN_APP_BTN)
        val dismiss = stream.findViewWithTag<TextView>(ChatStreamRenderer.TAG_DISMISS_SESSION_BTN)
        assertNotNull("须渲染 HANDOFF 三按钮操作条：我已处理，继续", resume)
        assertNotNull("须渲染 HANDOFF 三按钮操作条：返回欧宝", returnButton)
        assertNotNull("须渲染 HANDOFF 三按钮操作条：收起", dismiss)
        assertEquals("我已处理，继续", resume!!.text.toString())
        assertEquals("返回欧宝", returnButton!!.text.toString())
        assertEquals("收起", dismiss.text.toString())

        val density = context.resources.displayMetrics.density
        val limitPx = (330 * density).toInt()
        val screen = FrameLayout(context).apply { addView(stream) }
        screen.measure(
            View.MeasureSpec.makeMeasureSpec(limitPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        screen.layout(0, 0, limitPx, screen.measuredHeight)
        assertTrue("聊天流在 330dp 列宽下不得超宽: measured=${stream.measuredWidth} limit=$limitPx", stream.measuredWidth <= limitPx)
        for (i in 0 until stream.childCount) {
            val child = stream.getChildAt(i)
            assertTrue(
                "330dp 列宽下子行不得溢出: index=$i measured=${child.measuredWidth} limit=$limitPx",
                child.measuredWidth <= limitPx,
            )
        }

        // 三按钮内在宽度之和（含间距）不得超过卡片列宽上限。
        val buttons = listOf(resume, returnButton, dismiss)
        var totalPx = 0
        buttons.forEach { btn ->
            btn.measure(
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            )
            totalPx += btn.measuredWidth
        }
        val marginPx = (16 * density).toInt()
        assertTrue(
            "HANDOFF 三按钮条内在总宽 ${totalPx + marginPx}px 不得超过 330dp 列宽 $limitPx}px",
            totalPx + marginPx <= limitPx,
        )
        assertTrue(
            "「我已处理，继续」按钮右缘不得超出 330dp 列宽: right=${resume.right}",
            resume.right <= limitPx,
        )
    }
}
