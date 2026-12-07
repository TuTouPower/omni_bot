package com.aiou.agent.agent

/** 终态完成复核结果（t059 AC-003）。 */
internal sealed class FinishVerification {
    object Allow : FinishVerification()
    data class RejectPremature(
        val reason: String,
        val feedbackHint: String,
    ) : FinishVerification()
}

/**
 * 宣告 `finish(success)` 前的轻量终态一致性核对器：
 * - 对 `partial` / `blocked` 诚实非成功结案直接放行；
 * - 对零屏幕操作纯聊天问答与纯只读查询直接放行；
 * - 拦截以下三类盲目报喜：
 *   1. 最近文字输入尚未确认上屏，或输入后未触发提交且当前页仍停在同输入框与提交按钮旁；
 *   2. 紧邻上一步动作实质无变化（`NO_CHANGE`）或被门禁/防重复拦截却直接宣告成功；
 *   3. 屏幕交互后当前活动表单页仍显示明显的输入校验错误提示。
 */
internal object FinishConsistencyVerifier {
    private val FORM_ERROR_KEYWORDS = listOf(
        "格式不正确", "格式错误", "不能为空", "必填项", "请填写", "请输入正确",
        "校验失败", "验证失败", "输入有误", "invalid format", "required field",
    )
    private val SUBMIT_LABELS = setOf(
        "发送", "提交", "确认提交", "搜索", "保存", "保存地址", "确定", "发布",
        "send", "submit", "save",
    )
    private val DRAFT_ONLY_GOAL_HINTS = listOf("不发送", "不要发送", "不提交", "不要提交", "仅输入", "只填")
    private val READ_ONLY_GOAL_HINTS = listOf("浏览", "查看", "看看", "查询", "是什么", "多少", "有没有", "对比", "比价")

    fun verify(
        goal: String,
        finishAction: AgentAction.Finish,
        executedScreenActions: Int,
        hasUnverifiedTextInput: Boolean,
        hasUnsubmittedTypedDraft: Boolean,
        lastStepOutcome: StepOutcomeTier?,
        lastStepWasBlocked: Boolean,
        wasDuplicateSendGuard: Boolean = false,
        lastStepSwipeBoundary: Boolean = false,
        lastStepDigestChanged: Boolean = false,
        currentIndexed: IndexedObservation?,
        currentElements: List<String>,
    ): FinishVerification {
        if (finishAction.finishStatus != FinishStatus.SUCCESS || wasDuplicateSendGuard) {
            return FinishVerification.Allow
        }
        if (executedScreenActions == 0 && !hasUnverifiedTextInput && !lastStepWasBlocked && lastStepOutcome == null) {
            return FinishVerification.Allow
        }

        if (hasUnverifiedTextInput) {
            val msg = "最近一次文字输入回读未确认上屏，不能直接宣告任务成功"
            return FinishVerification.RejectPremature(
                reason = msg,
                feedbackHint = "终态复核未通过：$msg；请先重新聚焦输入框确认文字上屏，或改用 finish(status=\"blocked\"/\"partial\") 如实汇报",
            )
        }

        if (executedScreenActions > 0) {
            detectFormValidationError(currentIndexed, currentElements)?.let { errLabel ->
                val msg = "当前表单页面存在校验错误提示「$errLabel」"
                return FinishVerification.RejectPremature(
                    reason = msg,
                    feedbackHint = "终态复核未通过：$msg；请修正输入后重新提交，或改用 finish(status=\"blocked\"/\"partial\") 如实说明受阻原因",
                )
            }
        }

        if (hasUnsubmittedTypedDraft && !isDraftOnlyGoal(goal) && hasActiveEditableAndSubmitOnScreen(currentIndexed)) {
            val msg = "刚输入的文本尚未点击提交/发送按钮，页面仍停留在待提交表单"
            return FinishVerification.RejectPremature(
                reason = msg,
                feedbackHint = "终态复核未通过：$msg；请先点击提交/发送/搜索完成闭环",
            )
        }

        val actionableBlock = lastStepWasBlocked && !wasDuplicateSendGuard
        val sparseVisualProgressed = lastStepDigestChanged && (currentIndexed == null || currentIndexed.elements.size <= 2)
        val actionableNoChange = lastStepOutcome == StepOutcomeTier.NO_CHANGE &&
            currentIndexed != null &&
            currentIndexed.elements.isNotEmpty() &&
            !sparseVisualProgressed &&
            !lastStepSwipeBoundary &&
            !isReadOnlyGoal(goal)
        if (actionableBlock || actionableNoChange) {
            val msg = "上一步动作未产生页面推进或已被拦截，尚未观察到完成证据"
            return FinishVerification.RejectPremature(
                reason = msg,
                feedbackHint = "终态复核未通过：$msg；请核对当前界面完成剩余操作，若确实无法继续请输出 finish(status=\"partial\"或\"blocked\")",
            )
        }

        return FinishVerification.Allow
    }

    private fun isDraftOnlyGoal(goal: String): Boolean =
        DRAFT_ONLY_GOAL_HINTS.any { hint -> goal.contains(hint) }

    private fun isReadOnlyGoal(goal: String): Boolean =
        READ_ONLY_GOAL_HINTS.any { hint -> goal.contains(hint) }

    private fun hasActiveEditableAndSubmitOnScreen(indexed: IndexedObservation?): Boolean {
        if (indexed == null || indexed.elements.isEmpty()) return false
        val hasEditable = indexed.elements.any { it.editable && it.enabled }
        if (!hasEditable) return false
        return indexed.elements.any { elem ->
            elem.clickable && elem.enabled && !elem.editable &&
                elem.label.trim().lowercase() in SUBMIT_LABELS
        }
    }

    private fun detectFormValidationError(
        indexed: IndexedObservation?,
        rawElements: List<String>,
    ): String? {
        val labels = indexed?.elements?.map { it.label } ?: rawElements
        for (raw in labels) {
            val text = raw.trim()
            if (text.isEmpty()) continue
            if (FORM_ERROR_KEYWORDS.any { kw -> text.contains(kw, ignoreCase = true) }) {
                return text.take(36)
            }
        }
        return null
    }
}
