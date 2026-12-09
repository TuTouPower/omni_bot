package com.aiou.agent.agent

internal enum class CapsulePhase {
    HIDDEN,
    RUNNING,
    SPEAKING,
    ASKING,
    STOPPED,
    HANDOFF,
}

internal data class LiveSessionState(
    val activeGoal: String = "",
    val displayGoal: String = "",
    val source: String = TaskRecord.SOURCE_TYPED,
    val wakeWord: String = "",
    val phase: CapsulePhase = CapsulePhase.HIDDEN,
    val stepText: String = "",
    val stepsCompleted: Int = 0,
    val liveNotes: List<String> = emptyList(),
    val liveProgress: String? = null,
    val pendingQuestion: String? = null,
    val voiceListening: Boolean = false,
    val handoffReason: String? = null,
    val handoffKind: RiskHandoffKind? = null,
    val speaking: Boolean = false,
    val speakingText: String = "",
) {
    fun effectiveHandoffKind(): RiskHandoffKind =
        handoffKind ?: RiskHandoffKind.inferFromText(
            listOfNotNull(handoffReason, stepText).joinToString(" "),
        )
}
