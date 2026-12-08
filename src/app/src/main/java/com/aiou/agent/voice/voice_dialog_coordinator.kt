package com.aiou.agent.voice

import android.util.Log
import com.aiou.agent.agent.AgentFeedback
import com.aiou.agent.agent.FeedbackCategory
import com.aiou.agent.agent.HardStopController
import com.aiou.agent.agent.LocalAgentRuntime
import com.aiou.agent.agent.RunResult
import com.aiou.agent.bridge.BleVoiceGatt
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

internal interface PeripheralVoiceControl : MuteControl {
    /** 解除静音后通知外设开启一轮免唤醒续听窗口。 */
    fun openFollowUpListen(): Boolean
}

internal enum class VoiceDialogState {
    IDLE,
    RUNNING_TASK,
    SPEAKING_QUESTION,
    AWAITING_FOLLOW_UP,
}

internal object VoiceCancelKeywords {
    private val KEYWORDS = listOf("取消", "停止", "算了", "别做了", "急停", "停手", "中止", "不用了")

    fun isCancel(text: String): Boolean {
        val clean = text.trim()
        if (clean.isEmpty()) return false
        return KEYWORDS.any { clean.contains(it) }
    }
}

/**
 * 步骤静音策略适配器：
 * - 执行中间步骤（STEP_PROGRESS）默认静音，仅当设置页开启「执行步骤语音提示」时播报；
 * - 完成、高风险暂停、提问与异常阻断始终正常播报（不受步骤静音开关影响）。
 */
internal class FilteredVoiceFeedback(
    private val announceSteps: () -> Boolean,
    private val speech: SpeechCoordinator,
    private val onUiMessage: (String) -> Unit = {},
    private val speakAskUser: Boolean = true,
    private val deferTerminalSpeech: Boolean = false,
) : AgentFeedback {
    @Volatile
    private var deferredTerminalMessage: String? = null

    fun takeDeferredTerminalSpeech(): String? =
        deferredTerminalMessage.also { deferredTerminalMessage = null }

    override fun notify(message: String) = notify(message, FeedbackCategory.FINAL_RESULT)

    override fun notify(message: String, category: FeedbackCategory) {
        onUiMessage(message)
        if (message.isBlank()) return
        if (category == FeedbackCategory.STEP_PROGRESS && !announceSteps()) return
        if (category == FeedbackCategory.ASK_USER && !speakAskUser) return
        if (deferTerminalSpeech && category != FeedbackCategory.STEP_PROGRESS) {
            deferredTerminalMessage = message
            return
        }
        speech.speak(message)
    }
}

/**
 * 生产端到端语音交互协调器：
 * 串接 BLE 音频帧流 -> ASR 转写 -> 语音取消硬急停 -> 任务执行 -> ask_user 播报 + 220ms 尾音保护 + 免唤醒续听。
 */
internal class VoiceDialogCoordinator(
    private val speech: SpeechCoordinator,
    private val voiceControl: PeripheralVoiceControl,
    private val transcribeWav: (ByteArray, HardStopController) -> AsrResult,
    private val runGoal: (String) -> RunResult,
    private val onHardStop: () -> Unit,
    private val onStatus: (String) -> Unit = {},
    private val followUpTimeoutMs: Long = DEFAULT_FOLLOW_UP_TIMEOUT_MS,
    private val captureWatchdogMs: Long = DEFAULT_CAPTURE_WATCHDOG_MS,
    private val maxFollowUpTurns: Int = DEFAULT_MAX_FOLLOW_UP_TURNS,
    private val scheduleFollowUpTimeout: (Long, () -> Unit) -> () -> Unit = ::defaultFollowUpTimer,
    private val asrExecutor: Executor = defaultAsrExecutor,
    private val taskExecutor: Executor = defaultTaskExecutor,
    private val onFollowUpListeningChanged: (Boolean) -> Unit = {},
) {
    private data class PendingFollowUp(
        val accumulatedGoal: String,
        val question: String,
        val turnCount: Int,
    )

    private val lock = Any()
    private val assembler = VoiceStreamAssembler()

    @Volatile
    var state: VoiceDialogState = VoiceDialogState.IDLE
        private set

    private var pendingFollowUp: PendingFollowUp? = null
    private var manualListenRequested = false
    private var cancelFollowUpTimer: (() -> Unit)? = null
    private var activeAsrStop: HardStopController? = null
    private var followUpToken = 0L

    /** 接收来自 BleGattTransport 的原始 BLE 语音通知包。 */
    fun onBleAudioPacket(raw: ByteArray) {
        val packet = BleVoiceGatt.parseAudioPacket(raw) ?: return
        when (packet.flags) {
            BleVoiceGatt.FLAG_START -> synchronized(lock) {
                assembler.start()
                // 若当前处于续听或手动收音等待窗，收到 FLAG_START 后重置为有界采音看门狗，防止丢 FLAG_END/断连永久滞留
                if (state == VoiceDialogState.AWAITING_FOLLOW_UP || manualListenRequested) {
                    val token = followUpToken
                    cancelFollowUpTimerLocked()
                    cancelFollowUpTimer = scheduleFollowUpTimeout(captureWatchdogMs) {
                        onFollowUpTimeout(token)
                    }
                }
            }
            BleVoiceGatt.FLAG_DATA -> synchronized(lock) {
                assembler.onFrame(AudioFrame(packet.seq, packet.payload))
            }
            BleVoiceGatt.FLAG_END -> {
                val (capture, captureToken) = synchronized(lock) { assembler.finish() to followUpToken }
                asrExecutor.execute {
                    try {
                        handleCapturedSpeech(capture, captureToken)
                    } catch (err: Throwable) {
                        resetToIdleIfTokenMatches(captureToken)
                        runCatching { onStatus("语音处理异常：${err.message ?: err.javaClass.simpleName}") }
                    }
                }
            }
        }
    }

    /** 外部任务完成或返回 ask_user 时接入提问后自动续听状态机。 */
    fun onGoalFinished(goal: String, result: RunResult) {
        if (result.status != LocalAgentRuntime.STATUS_ASK_USER) {
            synchronized(lock) {
                cancelFollowUpTimerLocked()
                pendingFollowUp = null
                state = VoiceDialogState.IDLE
            }
            onFollowUpListeningChanged(false)
            return
        }
        val question = result.reply.ifBlank { "请确认下一步操作" }
        val currentTurn = synchronized(lock) {
            val prev = pendingFollowUp
            val nextTurn = if (prev != null) prev.turnCount + 1 else 1
            if (nextTurn > maxFollowUpTurns) {
                cancelFollowUpTimerLocked()
                pendingFollowUp = null
                state = VoiceDialogState.IDLE
                return@synchronized null
            }
            cancelFollowUpTimerLocked()
            pendingFollowUp = PendingFollowUp(goal, question, nextTurn)
            followUpToken += 1
            state = VoiceDialogState.SPEAKING_QUESTION
            followUpToken
        } ?: run {
            onFollowUpListeningChanged(false)
            return
        }
        val spoken = speech.speak(question) { completed ->
            if (!completed) {
                clearIfTokenMatches(currentTurn)
                return@speak
            }
            val shouldOpen = synchronized(lock) {
                if (state != VoiceDialogState.SPEAKING_QUESTION || followUpToken != currentTurn) {
                    false
                } else {
                    state = VoiceDialogState.AWAITING_FOLLOW_UP
                    cancelFollowUpTimerLocked()
                    cancelFollowUpTimer = scheduleFollowUpTimeout(followUpTimeoutMs) {
                        onFollowUpTimeout(currentTurn)
                    }
                    true
                }
            }
            if (shouldOpen) {
                val opened = runCatching { voiceControl.openFollowUpListen() }.getOrDefault(false)
                if (!opened) {
                    clearIfTokenMatches(currentTurn)
                } else {
                    onFollowUpListeningChanged(true)
                    onStatus("请直接回答：$question")
                }
            }
        }
        if (!spoken) {
            clearIfTokenMatches(currentTurn)
        }
    }

    /** 用户在 App 内主动点击语音输入按钮开启一轮有超时保护的外设免唤醒收音。 */
    fun openManualVoiceListen(): Boolean {
        val token = synchronized(lock) {
            if (state == VoiceDialogState.RUNNING_TASK) return false
            cancelFollowUpTimerLocked()
            pendingFollowUp = null
            manualListenRequested = true
            followUpToken += 1
            val targetToken = followUpToken
            cancelFollowUpTimer = scheduleFollowUpTimeout(followUpTimeoutMs) {
                onFollowUpTimeout(targetToken)
            }
            targetToken
        }
        val opened = runCatching { voiceControl.openFollowUpListen() }.getOrDefault(false)
        if (!opened) {
            clearIfTokenMatches(token)
            return false
        }
        return true
    }

    /** 追问收音超时后手动原位重开一轮免唤醒续听窗口，保留原有追问上下文。 */
    fun reopenFollowUpListen(accumulatedGoal: String, question: String): Boolean {
        val cleanQuestion = question.trim().ifEmpty { "请确认下一步操作" }
        val token = synchronized(lock) {
            if (state == VoiceDialogState.RUNNING_TASK) return false
            cancelFollowUpTimerLocked()
            val turn = (pendingFollowUp?.turnCount ?: 1).coerceIn(1, maxFollowUpTurns)
            pendingFollowUp = PendingFollowUp(
                accumulatedGoal = accumulatedGoal.ifBlank { cleanQuestion },
                question = cleanQuestion,
                turnCount = turn,
            )
            manualListenRequested = true
            followUpToken += 1
            val targetToken = followUpToken
            state = VoiceDialogState.AWAITING_FOLLOW_UP
            cancelFollowUpTimer = scheduleFollowUpTimeout(followUpTimeoutMs) {
                onFollowUpTimeout(targetToken)
            }
            targetToken
        }
        val opened = runCatching { voiceControl.openFollowUpListen() }.getOrDefault(false)
        if (!opened) {
            clearIfTokenMatches(token)
            return false
        }
        onFollowUpListeningChanged(true)
        onStatus("请直接回答：$cleanQuestion")
        return true
    }

    /** 手动急停或断开时取消所有语音播报、在途 ASR 请求与待续听状态。 */
    fun cancelAll() {
        val asrToCancel = synchronized(lock) {
            followUpToken += 1
            cancelFollowUpTimerLocked()
            pendingFollowUp = null
            manualListenRequested = false
            assembler.discard()
            state = VoiceDialogState.IDLE
            activeAsrStop.also { activeAsrStop = null }
        }
        onFollowUpListeningChanged(false)
        asrToCancel?.trigger()
        speech.cancel()
    }

    private fun handleCapturedSpeech(capture: VoiceCapture?, captureToken: Long) {
        var wasManualListen = false
        val (followUpContext, asrStop) = synchronized(lock) {
            if (followUpToken != captureToken) return
            wasManualListen = manualListenRequested
            manualListenRequested = false
            val ctx = if (state == VoiceDialogState.AWAITING_FOLLOW_UP) pendingFollowUp else null
            if (ctx != null || wasManualListen) cancelFollowUpTimerLocked()
            val stop = HardStopController().also { activeAsrStop = it }
            ctx to stop
        }
        if (followUpContext != null) {
            onFollowUpListeningChanged(false)
        }
        if (capture == null || capture.isEffectivelySilent()) {
            clearActiveAsrStop(asrStop)
            if (followUpContext != null) {
                resetToIdleIfTokenMatches(captureToken)
                if (wasManualListen) {
                    onStatus("未检测到外设麦克风有效声音，请检查麦克风连接或改用打字回复")
                }
            } else {
                resetToIdleIfTokenMatches(captureToken)
                onStatus("未检测到外设麦克风有效声音，请检查麦克风连接或改用打字输入")
            }
            return
        }
        val asr = try {
            runCatching { transcribeWav(WavEncoder.encode(capture), asrStop) }
                .getOrElse { err -> AsrResult.Failure(AsrError.TRANSPORT_ERROR, err.message ?: err.javaClass.simpleName) }
        } finally {
            clearActiveAsrStop(asrStop)
        }
        // 阻塞 ASR 期间若已发生 cancelAll()/硬急停/会话切代，立即丢弃过期转写结果
        if (synchronized(lock) { followUpToken != captureToken }) return
        val text = when (asr) {
            is AsrResult.Success -> asr.text.trim()
            is AsrResult.Failure -> {
                val reason = asr.detail?.trim()?.takeIf { it.isNotEmpty() }?.let { "${asr.error}: $it" } ?: asr.error.name
                runCatching { Log.w(TAG, "ASR failed (followUp=${followUpContext != null}): $reason") }
                if (followUpContext == null) {
                    onStatus("语音识别失败（$reason）")
                    speech.speak("语音识别失败，请重试")
                } else {
                    resetToIdleIfTokenMatches(captureToken)
                }
                return
            }
        }
        if (text.isEmpty()) {
            if (followUpContext != null) resetToIdleIfTokenMatches(captureToken)
            return
        }
        if (VoiceCancelKeywords.isCancel(text)) {
            cancelAll()
            onHardStop()
            onStatus("已按语音口令取消任务")
            return
        }
        val effectiveGoal = if (followUpContext != null) {
            "${followUpContext.accumulatedGoal}\n（上一步向用户确认：${followUpContext.question}；用户补充回答：$text）"
        } else {
            text
        }
        val dispatchResult = synchronized(lock) {
            when {
                followUpToken != captureToken -> -1L
                state == VoiceDialogState.RUNNING_TASK -> -2L
                else -> {
                    state = VoiceDialogState.RUNNING_TASK
                    followUpToken
                }
            }
        }
        if (dispatchResult == -1L) return
        if (dispatchResult == -2L) {
            onStatus("已有任务在执行中，可说「取消」中止")
            return
        }
        val taskToken = dispatchResult
        taskExecutor.execute {
            try {
                if (synchronized(lock) { followUpToken != taskToken }) return@execute
                val result = try {
                    runGoal(effectiveGoal)
                } catch (err: Throwable) {
                    onStatus("语音任务执行异常：${err.message ?: err.javaClass.simpleName}")
                    resetToIdleIfTokenMatches(taskToken)
                    return@execute
                }
                if (synchronized(lock) { followUpToken != taskToken }) return@execute
                // 多轮追问保留完整累计上下文，避免第 2–3 轮丢弃首轮回答
                onGoalFinished(effectiveGoal, result)
            } catch (err: Throwable) {
                resetToIdleIfTokenMatches(taskToken)
                runCatching { onStatus("语音任务执行异常：${err.message ?: err.javaClass.simpleName}") }
            }
        }
    }

    private fun onFollowUpTimeout(expectedToken: Long) {
        var notifyManualTimeout = false
        val expired = synchronized(lock) {
            if (followUpToken != expectedToken || (state != VoiceDialogState.AWAITING_FOLLOW_UP && !manualListenRequested)) {
                false
            } else {
                notifyManualTimeout = manualListenRequested
                manualListenRequested = false
                followUpToken += 1
                cancelFollowUpTimerLocked()
                pendingFollowUp = null
                assembler.discard()
                state = VoiceDialogState.IDLE
                true
            }
        }
        if (expired) {
            onFollowUpListeningChanged(false)
            if (notifyManualTimeout) {
                onStatus("未收到外设麦克风语音，请检查麦克风是否接好或改用打字输入")
            }
        }
    }

    private fun clearIfTokenMatches(expectedToken: Long) {
        val cleared = synchronized(lock) {
            if (followUpToken != expectedToken) {
                false
            } else {
                cancelFollowUpTimerLocked()
                pendingFollowUp = null
                manualListenRequested = false
                state = VoiceDialogState.IDLE
                true
            }
        }
        if (cleared) onFollowUpListeningChanged(false)
    }

    private fun resetToIdleIfTokenMatches(expectedToken: Long) {
        val reset = synchronized(lock) {
            if (followUpToken != expectedToken) {
                false
            } else {
                followUpToken += 1
                cancelFollowUpTimerLocked()
                pendingFollowUp = null
                manualListenRequested = false
                state = VoiceDialogState.IDLE
                true
            }
        }
        if (reset) onFollowUpListeningChanged(false)
    }

    private fun cancelFollowUpTimerLocked() {
        cancelFollowUpTimer?.invoke()
        cancelFollowUpTimer = null
    }

    private fun clearActiveAsrStop(stop: HardStopController) {
        synchronized(lock) {
            if (activeAsrStop === stop) activeAsrStop = null
        }
    }

    companion object {
        private const val TAG = "AiOuVoiceDialog"
        const val DEFAULT_FOLLOW_UP_TIMEOUT_MS = 8_000L
        const val DEFAULT_CAPTURE_WATCHDOG_MS = 20_000L
        const val DEFAULT_MAX_FOLLOW_UP_TURNS = 3

        private val timerExecutor = Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "aiou-followup-timer").apply { isDaemon = true }
        }
        private val defaultAsrExecutor = Executors.newSingleThreadExecutor { r ->
            Thread(r, "aiou-voice-asr").apply { isDaemon = true }
        }
        private val defaultTaskExecutor = Executors.newSingleThreadExecutor { r ->
            Thread(r, "aiou-voice-task").apply { isDaemon = true }
        }

        private fun defaultFollowUpTimer(delayMs: Long, task: () -> Unit): () -> Unit {
            val f = timerExecutor.schedule(task, delayMs, TimeUnit.MILLISECONDS)
            return { f.cancel(false) }
        }
    }
}
