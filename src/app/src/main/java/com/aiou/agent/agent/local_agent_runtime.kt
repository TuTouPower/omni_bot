package com.aiou.agent.agent

/**
 * On-device observation → decision → safety/anti-repeat re-check → execution → structural-diff & 4-tier readback loop.
 * Pure Kotlin so JVM tests drive the exact loop the App wires to frames, VLM and HID.
 */
internal class LocalAgentRuntime(
    private val config: AgentRunConfig,
    private val frames: FrameSource,
    private val observer: UiObserver,
    private val decider: Decider,
    private val actuator: Actuator,
    private val feedback: AgentFeedback,
    private val stop: HardStopController,
    private val memory: () -> List<String> = { emptyList() },
    private val onStepSnapshot: ((Int, NotebookSnapshot) -> Unit)? = null,
    private val toolbox: HarnessToolbox = object : HarnessToolbox {},
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private class LoopSession {
        val executed = mutableListOf<AgentAction>()
        val guardrails = ActionGuardrailState()
        val notebook = TaskNotebook()
        val ledger = StepMemoryLedger()
        val avoidGuard = AvoidGuard()
        val visitedPackages = mutableSetOf<String>()
        var cachedFrame: AgentFrame? = null
        var cachedPackage: String? = null
        var cachedSignature: String? = null
        var preActionIndexed: IndexedObservation? = null
        var preActionPackage: String = ""
        var currentSourceLabel: String = ""
        var pendingStepAddedNotes: List<String> = emptyList()
        var lastChainRawTailAction: AgentAction? = null
        var lastChainTailAction: AgentAction? = null
        var lastChainTextUnverified = false
        var hasUnverifiedTextInput = false
        var hasUnsubmittedTypedDraft = false
        var lastOutcomeTier: StepOutcomeTier? = null
        var lastStepWasBlocked = false
        var lastStepSwipeBoundary = false
        var lastStepDigestChanged = false
        var lastStepVisualProgressed = false
        var executedSwipes = 0
        var hasSortedOrFiltered = false
        var hasUnconfirmedScroll = false
        var lastExecutedAction: AgentAction? = null
        var pendingPrematureFinishReason: String? = null
        var forceFreshCapture = false
        var lastStepWasPureQueryTool = false
        var explicitImageRequested = false
        var lastDigest: String? = null
        var stuck = 0
        var guardBlocks = 0
        var staleTransitions = 0
        var consecutiveToolCalls = 0
        var pendingGuardBlock: GuardOutcome.BlockRecoverable? = null
        var lastActionSummary: String? = null
        var lastReceiptSummary: String? = null
        var lastToolOutput: String? = null
        var lastScreenChanged: Boolean? = null

        fun cacheFrame(frame: AgentFrame, foregroundPkg: String, signature: String?) {
            cachedFrame = frame
            cachedPackage = foregroundPkg
            cachedSignature = signature
            forceFreshCapture = false
        }

        fun invalidateCachedFrame() {
            cachedFrame = null
            cachedPackage = null
            cachedSignature = null
            forceFreshCapture = true
        }

        fun finishWith(status: String, reply: String = "", blockedReason: String = "", finishStatus: FinishStatus? = null): RunResult {
            val snap = notebook.snapshot()
            return RunResult(status, executed.size, reply, blockedReason, executed, snap.notes, snap.progress, finishStatus, snap.entries)
        }
    }

    private sealed class StepResolution {
        object Continue : StepResolution()
        object RetryTransientTransition : StepResolution()
        data class Terminate(val result: RunResult) : StepResolution()
    }

    fun run(goal: String): RunResult {
        if (goal.isBlank()) {
            feedback.notify("任务为空", FeedbackCategory.ERROR)
            return RunResult(STATUS_BLOCKED_GOAL, blockedReason = "任务为空")
        }

        val intent = IntentFastPath.resolve(goal)
        if (intent != null) return runFastPath(intent, goal)

        val session = LoopSession()
        val startedAtMs = clockMs()
        val enforceTime = config.limitMode == ExecutionLimitMode.TIME || config.limitMode == ExecutionLimitMode.BOTH
        val stepCap = if (config.limitMode == ExecutionLimitMode.TIME) AgentConfig.MAX_STEPS_LIMIT else config.maxSteps
        var actionStep = 1
        while (actionStep <= stepCap && !stop.isStopped()) {
            if (enforceTime && clockMs() - startedAtMs >= config.maxDurationMs) {
                feedback.notify("已达时间上限，任务停止", FeedbackCategory.ERROR)
                return session.finishWith(STATUS_MAX_TIME, blockedReason = "已达时间上限")
            }
            when (val resolution = runSingleStep(goal, actionStep, session)) {
                is StepResolution.Terminate -> return resolution.result
                StepResolution.RetryTransientTransition -> continue
                StepResolution.Continue -> actionStep++
            }
        }
        return finishLoopExhausted(session)
    }

    private fun acquireStepFrame(preSnap: UiSnapshot, preSig: String?, session: LoopSession): AgentFrame? {
        val cached = session.cachedFrame
        val samePackage = session.cachedPackage == preSnap.foregroundPackage
        val sameSignature = session.cachedSignature == null || preSig == session.cachedSignature
        if (!session.forceFreshCapture && cached != null && samePackage && sameSignature) return cached
        val fresh = frames.latest() ?: return null
        session.cacheFrame(fresh, preSnap.foregroundPackage, preSig)
        return fresh
    }

    private fun runSingleStep(goal: String, step: Int, session: LoopSession): StepResolution {
        val preSnap = observer.snapshot()
        checkRiskPause(preSnap, session)?.let { return StepResolution.Terminate(it) }
        val preSig = observer.contentSignature()
        val frame = acquireStepFrame(preSnap, preSig, session)
            ?: return StepResolution.Terminate(terminateMissingFrame(session, "无可用屏幕帧"))
        val before = observer.snapshot()
        checkRiskPause(before, session)?.let { return StepResolution.Terminate(it) }
        if (before.foregroundPackage != preSnap.foregroundPackage) {
            session.invalidateCachedFrame()
            val refetched = acquireStepFrame(before, observer.contentSignature(), session)
                ?: return StepResolution.Terminate(terminateMissingFrame(session, "无可用屏幕帧"))
            return decideAndExecuteOnFrame(goal, step, refetched, before, session)
        }
        return decideAndExecuteOnFrame(goal, step, frame, before, session)
    }

    private fun decideAndExecuteOnFrame(
        goal: String,
        step: Int,
        frame: AgentFrame,
        before: UiSnapshot,
        session: LoopSession,
    ): StepResolution {
        if (session.lastDigest == null) session.lastDigest = frame.digest

        val observation = buildObservation(before, session)
        val decision = decider.decide(goal, frame, observation, memory(), step)
        if (stop.isStopped()) return StepResolution.Terminate(session.finishWith(STATUS_STOPPED))

        checkDecisionValidity(decision, frame, session)?.let { return it }

        val after = observer.snapshot()
        resolveAfterSnapshot(before, after, session)?.let { return it }

        if (decision.requestImage) session.explicitImageRequested = true
        session.pendingStepAddedNotes = session.notebook.record(
            notes = decision.notes,
            progress = decision.progress,
            step = step,
            source = session.currentSourceLabel,
        )

        decision.askUser?.let { question ->
            feedback.notify(question, FeedbackCategory.ASK_USER)
            return StepResolution.Terminate(session.finishWith(STATUS_ASK_USER, reply = question))
        }
        val resolvedActions = decision.resolvedActions()
        if (resolvedActions.isEmpty()) {
            feedback.notify("任务受阻：模型未给出动作", FeedbackCategory.ERROR)
            return StepResolution.Terminate(session.finishWith(STATUS_BLOCKED_DECISION, blockedReason = "模型未给出动作"))
        }
        val firstAction = resolvedActions.first()
        if (firstAction is AgentAction.Finish) {
            return verifyAndFinishOrContinue(goal, firstAction, decision, session, inChainAfterProgress = false)
        }
        if (firstAction == AgentAction.RequestImage) return executeRequestImageSkill(session)
        if (firstAction is AgentAction.ListApps || firstAction is AgentAction.ReadScreen || firstAction is AgentAction.Remember) {
            return executePureHarnessSkill(firstAction, session)
        }
        session.consecutiveToolCalls = 0
        session.lastStepWasPureQueryTool = false
        session.lastToolOutput = null
        return executeActionChain(goal, resolvedActions, decision, frame, after, session)
    }

    private fun verifyAndFinishOrContinue(
        goal: String,
        finishAction: AgentAction.Finish,
        decision: Decision,
        session: LoopSession,
        inChainAfterProgress: Boolean,
    ): StepResolution {
        val currentIndexed = observer.observeIndexed() ?: session.preActionIndexed
        val check = FinishConsistencyVerifier.verify(
            goal = goal,
            finishAction = finishAction,
            executedScreenActions = session.executed.size,
            hasUnverifiedTextInput = session.hasUnverifiedTextInput,
            hasUnsubmittedTypedDraft = if (inChainAfterProgress) false else session.hasUnsubmittedTypedDraft,
            lastStepOutcome = if (inChainAfterProgress) StepOutcomeTier.PROGRESSED else session.lastOutcomeTier,
            lastStepWasBlocked = if (inChainAfterProgress) false else session.lastStepWasBlocked,
            wasDuplicateSendGuard = session.pendingGuardBlock?.reason?.contains("重复点击同一发送") == true,
            lastStepSwipeBoundary = if (inChainAfterProgress) false else session.lastStepSwipeBoundary,
            lastStepDigestChanged = if (inChainAfterProgress) false else session.lastStepDigestChanged,
            currentIndexed = currentIndexed,
            currentElements = observer.elements(),
            executedSwipes = session.executedSwipes,
            hasSortedOrFiltered = session.hasSortedOrFiltered,
            lastExecutedAction = session.lastExecutedAction,
            lastStepVisualProgressed = if (inChainAfterProgress) false else session.lastStepVisualProgressed,
            hasUnconfirmedScroll = if (inChainAfterProgress) false else session.hasUnconfirmedScroll,
        )
        if (check is FinishVerification.RejectPremature) {
            session.pendingPrematureFinishReason = check.reason
            session.lastActionSummary = check.feedbackHint
            session.lastToolOutput = check.feedbackHint
            session.lastScreenChanged = false
            session.explicitImageRequested = true
            feedback.notify(check.feedbackHint, FeedbackCategory.STEP_PROGRESS)
            return StepResolution.Continue
        }
        session.pendingPrematureFinishReason = null
        return StepResolution.Terminate(finishTask(finishAction, decision, session))
    }

    private fun executeRequestImageSkill(session: LoopSession): StepResolution {
        session.consecutiveToolCalls++
        if (session.consecutiveToolCalls > MAX_CONSECUTIVE_TOOL_CALLS) {
            session.lastToolOutput = "连续请求辅助工具次数过多，请基于当前信息直接执行动作或用 finish 回答用户"
            session.lastActionSummary = "连续辅助请求过多，已提示直接执行下一步"
            session.lastStepWasPureQueryTool = false
            return StepResolution.Continue
        }
        session.stuck = 0
        session.explicitImageRequested = true
        session.lastStepWasPureQueryTool = false
        session.lastToolOutput = "已附带当前屏幕截图，请结合图像与控件编号继续决策"
        session.lastActionSummary = "request_image 已执行并附带当前画面截图"
        feedback.notify(session.lastActionSummary.orEmpty(), FeedbackCategory.STEP_PROGRESS)
        return StepResolution.Continue
    }

    private fun executePureHarnessSkill(action: AgentAction, session: LoopSession): StepResolution {
        session.consecutiveToolCalls++
        if (session.consecutiveToolCalls > MAX_CONSECUTIVE_TOOL_CALLS) {
            session.lastToolOutput = "连续调用查询工具次数过多，请基于已有信息直接执行点击/启动动作或用 finish 回答用户"
            session.lastActionSummary = "连续查询过多，已提示直接执行下一步"
            session.lastStepWasPureQueryTool = false
            return StepResolution.Continue
        }
        val output = when (action) {
            is AgentAction.ListApps -> toolbox.listApps(action.query)
            AgentAction.ReadScreen -> toolbox.readScreen()
            is AgentAction.Remember -> toolbox.remember(action.key, action.value)
            else -> ""
        }
        session.stuck = 0
        session.lastStepWasPureQueryTool = true
        if (action is AgentAction.ReadScreen && session.preActionIndexed?.imageOrCanvasHeavy == true) {
            session.explicitImageRequested = true
        }
        session.lastToolOutput = output.ifBlank { "（无返回内容）" }
        session.lastActionSummary = "${ActionChaining.formatAction(action)} 已执行并回传结果"
        session.lastReceiptSummary = null
        session.lastScreenChanged = null
        feedback.notify(session.lastActionSummary.orEmpty(), FeedbackCategory.STEP_PROGRESS)
        return StepResolution.Continue
    }

    private sealed class ChainStepOutcome {
        object Executed : ChainStepOutcome()
        data class AbortAndReadback(val reason: String) : ChainStepOutcome()
        data class ResolveStep(val resolution: StepResolution) : ChainStepOutcome()
    }

    private fun checkDecisionValidity(decision: Decision, frame: AgentFrame, session: LoopSession): StepResolution? {
        if (decision.error != null) {
            session.stuck++
            decision.actionError?.hint?.takeIf { it.isNotBlank() }?.let { session.lastToolOutput = it }
            if (session.stuck >= config.stuckThreshold) {
                val message = when {
                    decision.error == "transport" -> "模型请求超时或网络连接中断，已停止"
                    decision.error.startsWith("http_") -> "模型服务返回异常（${decision.error}），已停止"
                    else -> "模型连续解析失败，已停止"
                }
                feedback.notify(message, FeedbackCategory.ERROR)
                return StepResolution.Terminate(session.finishWith(STATUS_STOPPED_STUCK, blockedReason = decision.error))
            }
            return StepResolution.Continue
        }
        if (decision.risk) {
            feedback.notify("检测到高风险，已暂停，请本人操作", FeedbackCategory.RISK_PAUSE)
            return StepResolution.Terminate(session.finishWith(STATUS_BLOCKED_RISK, blockedReason = "模型标记高风险"))
        }
        if (decision.frameSeq == null || decision.frameSeq != frame.seq) {
            val reason = if (decision.frameSeq == null) "决策缺少帧序号" else "决策帧已过期"
            feedback.notify("任务受阻：$reason", FeedbackCategory.ERROR)
            return StepResolution.Terminate(session.finishWith(STATUS_BLOCKED_STALE, blockedReason = reason))
        }
        return null
    }

    private fun resolveAfterSnapshot(before: UiSnapshot, after: UiSnapshot, session: LoopSession): StepResolution? {
        checkRiskPause(after, session)?.let { return StepResolution.Terminate(it) }
        if (after.locked) {
            feedback.notify("任务受阻：前台或锁屏状态已变化", FeedbackCategory.ERROR)
            return StepResolution.Terminate(session.finishWith(STATUS_BLOCKED_STALE, blockedReason = "前台或锁屏状态已变化"))
        }
        if (after.foregroundPackage != before.foregroundPackage) {
            session.invalidateCachedFrame()
            session.staleTransitions++
            if (session.staleTransitions >= config.stuckThreshold) {
                feedback.notify("任务受阻：前台或锁屏状态已变化", FeedbackCategory.ERROR)
                return StepResolution.Terminate(session.finishWith(STATUS_BLOCKED_STALE, blockedReason = "前台或锁屏状态已变化"))
            }
            val fromPkg = before.foregroundPackage.ifBlank { "未知" }
            val toPkg = after.foregroundPackage.ifBlank { "未知" }
            session.lastActionSummary = "前台已从 $fromPkg 切换至 $toPkg，已丢弃旧画面决策并重新取帧"
            session.lastReceiptSummary = "已切换应用：$fromPkg -> $toPkg"
            session.lastScreenChanged = true
            return StepResolution.RetryTransientTransition
        }
        session.staleTransitions = 0
        return null
    }

    private fun finishTask(finishAction: AgentAction.Finish, decision: Decision, session: LoopSession): RunResult {
        val summary = finishAction.summary ?: decision.reply.orEmpty()
        return when (finishAction.finishStatus) {
            FinishStatus.SUCCESS -> {
                feedback.notify(summary.ifBlank { "任务完成" }, FeedbackCategory.FINAL_RESULT)
                session.finishWith(STATUS_FINISHED, reply = summary, finishStatus = FinishStatus.SUCCESS)
            }
            FinishStatus.PARTIAL -> {
                feedback.notify(summary.ifBlank { "任务部分完成" }, FeedbackCategory.FINAL_RESULT)
                session.finishWith(STATUS_FINISHED_PARTIAL, reply = summary, finishStatus = FinishStatus.PARTIAL)
            }
            FinishStatus.BLOCKED -> {
                val reason = summary.ifBlank { "任务受阻无法继续" }
                feedback.notify(reason, FeedbackCategory.ERROR)
                session.finishWith(STATUS_FINISHED_BLOCKED, reply = summary, blockedReason = reason, finishStatus = FinishStatus.BLOCKED)
            }
        }
    }

    private fun evaluateGuardrails(action: AgentAction, after: UiSnapshot, session: LoopSession): StepResolution? =
        when (val outcome = session.guardrails.evaluateBeforeExecute(action, after)) {
            is GuardOutcome.BlockRiskImmediate -> {
                feedback.notify(outcome.feedbackMessage, FeedbackCategory.RISK_PAUSE)
                StepResolution.Terminate(session.finishWith(STATUS_BLOCKED_RISK, blockedReason = outcome.reason))
            }
            is GuardOutcome.BlockRecoverable -> {
                session.guardBlocks++
                session.lastStepWasBlocked = true
                session.lastOutcomeTier = StepOutcomeTier.NO_CHANGE
                session.pendingGuardBlock = outcome
                session.lastActionSummary = "已拦截 ${ActionChaining.formatAction(action)}：${outcome.reason}"
                session.lastScreenChanged = false
                if (session.guardBlocks >= config.stuckThreshold) {
                    feedback.notify("任务受阻：${outcome.reason}", FeedbackCategory.ERROR)
                    StepResolution.Terminate(session.finishWith(outcome.terminalStatus, blockedReason = outcome.reason))
                } else {
                    feedback.notify(outcome.feedbackMessage, FeedbackCategory.STEP_PROGRESS)
                    StepResolution.Continue
                }
            }
            GuardOutcome.Allow -> null
        }

    private fun executeActionChain(
        goal: String,
        resolvedActions: List<AgentAction>,
        decision: Decision,
        frame: AgentFrame,
        afterFirst: UiSnapshot,
        session: LoopSession,
    ): StepResolution {
        val chainLimit = ActionParser.MAX_CHAIN_ACTIONS
        val truncatedTo = chainLimit.takeIf { resolvedActions.size > chainLimit }
        val boundedActions = resolvedActions.take(chainLimit)
        val expectedPackage = afterFirst.foregroundPackage
        val priorChain = mutableListOf<AgentAction>()
        val chainSummaries = mutableListOf<String>()
        var abortReason: String? = null
        session.lastChainRawTailAction = null
        session.lastChainTailAction = null
        session.lastChainTextUnverified = false

        for ((index, action) in boundedActions.withIndex()) {
            when (
                val outcome = runChainStep(
                    goal = goal,
                    stepIndex = index,
                    action = action,
                    expectedPackage = expectedPackage,
                    afterFirst = afterFirst,
                    priorChain = priorChain,
                    chainSummaries = chainSummaries,
                    decision = decision,
                    session = session,
                )
            ) {
                ChainStepOutcome.Executed -> Unit
                is ChainStepOutcome.AbortAndReadback -> {
                    abortReason = outcome.reason
                    break
                }
                is ChainStepOutcome.ResolveStep -> return outcome.resolution
            }
        }

        session.lastActionSummary = ActionChaining.buildChainSummary(chainSummaries, abortReason, truncatedTo)
        onStepSnapshot?.invoke(session.executed.size, session.notebook.snapshot())
        feedback.notify(decision.thought.ifBlank { "已完成第${session.executed.size}步" }, FeedbackCategory.STEP_PROGRESS)
        return waitAndCheckStuck(frame, session)
    }

    private fun runChainStep(
        goal: String,
        stepIndex: Int,
        action: AgentAction,
        expectedPackage: String,
        afterFirst: UiSnapshot,
        priorChain: MutableList<AgentAction>,
        chainSummaries: MutableList<String>,
        decision: Decision,
        session: LoopSession,
    ): ChainStepOutcome {
        if (stop.isStopped()) return ChainStepOutcome.ResolveStep(StepResolution.Terminate(session.finishWith(STATUS_STOPPED)))
        val stepSnap = if (stepIndex == 0) afterFirst else observer.snapshot()
        val stepRisk = stepSnap.copy(suspiciousText = ActionChaining.textOf(action))
        checkRiskPause(stepRisk, session)?.let { return ChainStepOutcome.ResolveStep(StepResolution.Terminate(it)) }

        ActionChaining.checkMidChainTransition(stepIndex, action, expectedPackage, stepSnap, priorChain)?.let {
            return ChainStepOutcome.AbortAndReadback(it)
        }
        if (action is AgentAction.Finish) {
            return ChainStepOutcome.ResolveStep(verifyAndFinishOrContinue(goal, action, decision, session, inChainAfterProgress = stepIndex > 0))
        }

        val resolved = SemanticActionResolver.resolve(action, toolbox)
        val effectiveAction = when (resolved) {
            is SemanticResolution.Resolved -> resolved.action
            is SemanticResolution.Failed -> return handleRecoverableActionError(action, resolved.error, stepIndex, session)
        }

        evaluateGuardrails(effectiveAction, stepSnap, session)?.let { guardResolution ->
            return handleGuardResolution(guardResolution, stepIndex, session)
        }

        session.avoidGuard.evaluateBeforeExecute(action, effectiveAction, stepSnap.foregroundPackage)?.let { intercept ->
            return handleAvoidIntercept(action, intercept, stepIndex, session)
        }

        val result = actuator.execute(effectiveAction)
        if (!result.ok) {
            val typedError = result.error
            if (!stop.isStopped() && (typedError?.retryable == true || (typedError == null && effectiveAction is AgentAction.Launch))) {
                val errObj = typedError ?: ActionError(
                    code = ActionErrorCode.LAUNCH_FAILED,
                    message = "启动应用失败：${result.reason}",
                    hint = "请核对本机已安装应用包名，或调用 list_apps 查询，若确实未安装请用 finish 告知用户",
                    retryable = true,
                )
                return handleRecoverableActionError(action, errObj, stepIndex, session)
            }
            return ChainStepOutcome.ResolveStep(StepResolution.Terminate(failureResult(result, session)))
        }

        session.guardBlocks = 0
        session.lastStepWasBlocked = false
        session.pendingGuardBlock = null
        session.pendingPrematureFinishReason = null
        if (effectiveAction is AgentAction.Swipe) session.executedSwipes++
        if (FinishConsistencyVerifier.isSortOrFilterAction(action, resolved, stepSnap)) session.hasSortedOrFiltered = true
        if (effectiveAction !is AgentAction.Wait) session.lastExecutedAction = effectiveAction
        updateTextVerificationState(effectiveAction, result, session)
        session.guardrails.recordExecuted(effectiveAction, result, stepSnap)
        session.executed += effectiveAction
        session.lastChainRawTailAction = action
        session.lastChainTailAction = effectiveAction
        priorChain += effectiveAction
        chainSummaries += ActionChaining.buildExecutedSummary(effectiveAction, result)
        if (stop.isStopped()) return ChainStepOutcome.ResolveStep(StepResolution.Terminate(session.finishWith(STATUS_STOPPED)))
        return ChainStepOutcome.Executed
    }

    private fun updateTextVerificationState(action: AgentAction, result: ExecutionResult, session: LoopSession) {
        if (action is AgentAction.Type) {
            if (!result.textCommitted) {
                session.hasUnverifiedTextInput = true
                session.lastChainTextUnverified = true
                session.hasUnsubmittedTypedDraft = false
            } else {
                session.hasUnverifiedTextInput = false
                session.hasUnsubmittedTypedDraft = !action.submit
            }
        } else if (action !is AgentAction.Wait) {
            session.hasUnsubmittedTypedDraft = false
        }
    }

    private fun handleAvoidIntercept(
        rawAction: AgentAction,
        intercept: AvoidIntercept,
        stepIndex: Int,
        session: LoopSession,
    ): ChainStepOutcome {
        session.guardBlocks++
        session.lastStepWasBlocked = true
        session.lastOutcomeTier = StepOutcomeTier.NO_CHANGE
        session.explicitImageRequested = true
        session.lastToolOutput = intercept.switchGuidance
        session.lastActionSummary = intercept.switchGuidance
        session.lastScreenChanged = false
        session.ledger.recordStep(rawAction, session.currentSourceLabel, ActionChaining.formatAction(rawAction), intercept.switchGuidance, StepOutcomeTier.NO_CHANGE, session.pendingStepAddedNotes)
        session.pendingStepAddedNotes = emptyList()
        val stepRes = if (session.guardBlocks >= config.stuckThreshold) {
            feedback.notify("任务受阻：${intercept.displayRule}", FeedbackCategory.ERROR)
            StepResolution.Terminate(session.finishWith(STATUS_STOPPED_STUCK, blockedReason = intercept.displayRule))
        } else {
            feedback.notify(intercept.switchGuidance, FeedbackCategory.STEP_PROGRESS)
            StepResolution.Continue
        }
        return handleGuardResolution(stepRes, stepIndex, session)
    }

    private fun handleRecoverableActionError(
        rawAction: AgentAction,
        error: ActionError,
        stepIndex: Int,
        session: LoopSession,
    ): ChainStepOutcome {
        session.guardBlocks++
        session.lastStepWasBlocked = true
        session.lastOutcomeTier = StepOutcomeTier.NO_CHANGE
        if (error.code == ActionErrorCode.TARGET_NOT_FOUND) session.explicitImageRequested = true
        if (error.hint.isNotBlank()) session.lastToolOutput = error.hint
        val summary = if (error.hint.isNotBlank()) "${error.message}（${error.hint}）" else error.message
        session.lastActionSummary = summary
        session.lastScreenChanged = false
        session.ledger.recordStep(rawAction, session.currentSourceLabel, ActionChaining.formatAction(rawAction), summary, StepOutcomeTier.NO_CHANGE, session.pendingStepAddedNotes)
        session.pendingStepAddedNotes = emptyList()
        val stepRes = if (session.guardBlocks >= config.stuckThreshold) {
            feedback.notify("任务受阻：${error.message}", FeedbackCategory.ERROR)
            StepResolution.Terminate(session.finishWith(STATUS_BLOCKED_EXECUTION, blockedReason = error.message))
        } else {
            StepResolution.Continue
        }
        return handleGuardResolution(stepRes, stepIndex, session)
    }

    private fun handleGuardResolution(resolution: StepResolution, stepIndex: Int, session: LoopSession): ChainStepOutcome = when {
        resolution is StepResolution.Terminate -> ChainStepOutcome.ResolveStep(resolution)
        stepIndex == 0 -> ChainStepOutcome.ResolveStep(resolution)
        else -> ChainStepOutcome.AbortAndReadback(session.lastActionSummary.orEmpty())
    }

    private fun failureResult(result: ExecutionResult, session: LoopSession): RunResult {
        if (stop.isStopped()) return session.finishWith(STATUS_STOPPED)
        val reason = result.reason.ifBlank { "执行失败" }
        feedback.notify("任务受阻：$reason", FeedbackCategory.ERROR)
        return session.finishWith(STATUS_BLOCKED_EXECUTION, blockedReason = result.reason)
    }

    private fun waitAndCheckStuck(frame: AgentFrame, session: LoopSession): StepResolution {
        val newer = frames.waitNewerThan(frame.seq, config.frameTimeoutMs)
            ?: return StepResolution.Terminate(terminateMissingFrame(session, "执行后无新帧回读"))
        val postSnap = observer.snapshot()
        val postSig = observer.contentSignature()
        val postIndexed = observer.observeIndexed()
        session.cacheFrame(newer, postSnap.foregroundPackage, postSig)

        val diff = ObservationDiffer.compute(
            action = session.lastChainTailAction,
            beforePkg = session.preActionPackage,
            before = session.preActionIndexed,
            beforeDigest = frame.digest,
            afterPkg = postSnap.foregroundPackage,
            after = postIndexed,
            afterDigest = newer.digest,
            beforeSample = frame.contentSample,
            afterSample = newer.contentSample,
        )
        val outcomeTier = StepOutcomeClassifier.classify(session.lastChainTailAction, session.preActionPackage, postSnap.foregroundPackage, postIndexed, diff, session.lastChainTextUnverified)
        session.lastOutcomeTier = outcomeTier
        session.lastStepSwipeBoundary = diff.swipeBoundarySuspected
        val visualProgressed = diff.kind == StructuralChangeKind.VISUAL_CONTENT_CHANGED ||
            (diff.kind == StructuralChangeKind.EMPTY_TREE_VISUAL_FALLBACK && diff.effectiveChanged)
        session.lastStepVisualProgressed = visualProgressed
        session.lastStepDigestChanged = newer.digest != frame.digest

        val tail = session.lastChainTailAction
        when {
            tail is AgentAction.Swipe ->
                session.hasUnconfirmedScroll = outcomeTier == StepOutcomeTier.PROGRESSED && !diff.swipeBoundarySuspected
            session.hasSortedOrFiltered ||
                diff.kind == StructuralChangeKind.APP_OR_PAGE_SWITCH ||
                diff.kind == StructuralChangeKind.NEW_OVERLAY_OR_DIALOG ->
                session.hasUnconfirmedScroll = false
        }
        val rawTail = session.lastChainRawTailAction ?: tail
        if (tail != null && rawTail != null && (postIndexed != null || tail is AgentAction.Wait)) {
            session.avoidGuard.recordStepOutcome(rawTail, tail, postSnap.foregroundPackage, outcomeTier)
        }

        session.ledger.recordStep(rawTail, session.currentSourceLabel, session.lastActionSummary.orEmpty(), diff.summaryText, outcomeTier, session.pendingStepAddedNotes)
        session.pendingStepAddedNotes = emptyList()

        session.lastReceiptSummary = diff.summaryText.takeIf { diff.kind != StructuralChangeKind.LEGACY_DIGEST_ONLY }
        session.lastScreenChanged = diff.effectiveChanged

        if (postIndexed != null && config.stuckThreshold >= 4) {
            val stagCap = (config.stuckThreshold - 1).coerceAtLeast(3)
            if (session.ledger.stagnantWithoutNotebookStreak >= stagCap) {
                val reason = "连续 ${session.ledger.stagnantWithoutNotebookStreak} 步页面结构无推进且小账本无新增"
                feedback.notify("任务停滞：$reason，已停止", FeedbackCategory.ERROR)
                return StepResolution.Terminate(session.finishWith(STATUS_STOPPED_STUCK, blockedReason = reason))
            }
        }

        if (!diff.effectiveChanged) session.stuck++ else session.stuck = 0
        session.lastDigest = newer.digest
        if (session.stuck >= config.stuckThreshold) {
            feedback.notify("连续无变化，已停止", FeedbackCategory.ERROR)
            return StepResolution.Terminate(session.finishWith(STATUS_STOPPED_STUCK))
        }
        return StepResolution.Continue
    }

    private fun finishLoopExhausted(session: LoopSession): RunResult {
        if (stop.isStopped()) return session.finishWith(STATUS_STOPPED)
        session.pendingPrematureFinishReason?.let { gap ->
            val hasNotes = session.notebook.snapshot().notes.isNotEmpty()
            val status = if (hasNotes) STATUS_FINISHED_PARTIAL else STATUS_FINISHED_BLOCKED
            val finishStatus = if (hasNotes) FinishStatus.PARTIAL else FinishStatus.BLOCKED
            feedback.notify("任务未满足完成条件：$gap", FeedbackCategory.ERROR)
            return session.finishWith(status = status, blockedReason = gap, finishStatus = finishStatus)
        }
        session.pendingGuardBlock?.let { block ->
            feedback.notify("任务受阻：${block.reason}", FeedbackCategory.ERROR)
            return session.finishWith(block.terminalStatus, blockedReason = block.reason)
        }
        feedback.notify("已达步数上限，任务停止", FeedbackCategory.ERROR)
        return session.finishWith(STATUS_MAX_STEPS)
    }

    private fun buildObservation(before: UiSnapshot, session: LoopSession): ObservationView {
        val typeWarning = session.guardrails.describeTypeWarningIfUnlanded(before)
        val effectiveSummary = if (typeWarning != null && session.lastActionSummary != null && !session.lastActionSummary!!.contains(typeWarning)) {
            "${session.lastActionSummary}（$typeWarning）"
        } else {
            session.lastActionSummary
        }
        val callBannerHint = if (before.callBannerRegions.isNotEmpty()) {
            "顶栏存在来电悬浮横幅（禁点区域：${before.callBannerRegions.joinToString()}），严禁点击或滑动该区域"
        } else {
            null
        }
        val indexed = observer.observeIndexed()
        session.preActionIndexed = indexed
        session.preActionPackage = before.foregroundPackage

        val appLabel = toolbox.resolveForegroundAppLabel(before.foregroundPackage).ifBlank { before.foregroundPackage }
        val topTitle = indexed?.elements
            ?.firstOrNull { it.zone == ScreenZone.TOP_BAR && !it.password && it.label.isNotBlank() }
            ?.label?.trim()?.take(18).orEmpty()
        session.currentSourceLabel = if (topTitle.isNotBlank()) "$appLabel·$topTitle" else appLabel

        val rawElements = indexed?.elements?.map { it.formatCompactLine() } ?: observer.elements()
        val elemCount = indexed?.elements?.size ?: rawElements.size
        val labeledCount = indexed?.elements?.count { !it.password && it.label.isNotBlank() } ?: rawElements.count { it.isNotBlank() }
        val visualHeavy = indexed?.imageOrCanvasHeavy ?: (elemCount < ObservationTriage.MIN_TEXT_SUFFICIENT_ELEMENTS)
        val selfForeground = AgentPackages.isSelfPackage(before.foregroundPackage)
        val enteredNewPkg = before.foregroundPackage.isNotBlank() && before.foregroundPackage !in session.visitedPackages
        val tier = ObservationTriage.selectTier(
            justRanPureQueryTool = session.lastStepWasPureQueryTool,
            explicitImageRequested = session.explicitImageRequested,
            screenChangedSinceLastAction = session.lastScreenChanged,
            elementCount = elemCount,
            labeledElementCount = labeledCount,
            imageOrCanvasHeavy = visualHeavy,
            enteredNewPackage = enteredNewPkg,
            selfAppForeground = selfForeground,
        )
        if (before.foregroundPackage.isNotBlank()) session.visitedPackages.add(before.foregroundPackage)
        session.explicitImageRequested = false
        session.lastStepWasPureQueryTool = false

        val stagWarn = session.ledger.stagnationWarningIfAny(StepMemoryLedger.DEFAULT_STAGNATION_WARN_STEPS)
        return ObservationView(
            foregroundPackage = before.foregroundPackage,
            foregroundLabel = appLabel,
            elements = rawElements,
            locked = before.locked,
            secureFrame = before.secureFrame,
            passwordField = before.passwordField,
            lastActionSummary = effectiveSummary,
            screenChangedSinceLastAction = session.lastScreenChanged,
            lastReceiptSummary = session.lastReceiptSummary,
            callBannerPresent = before.callBannerRegions.isNotEmpty(),
            callBannerHint = callBannerHint,
            selfAppForeground = selfForeground,
            notebook = session.notebook.snapshot(),
            toolOutput = session.lastToolOutput,
            currentTime = toolbox.currentTimeSummary(),
            tier = tier,
            imeVisible = indexed?.imeVisible ?: false,
            windowSummary = indexed?.windowSummary().orEmpty(),
            indexedViewText = indexed?.formattedText.orEmpty(),
            omittedElementCount = indexed?.omittedCount ?: 0,
            recentSteps = session.ledger.recentSteps(),
            earlyHistoryCapsule = session.ledger.earlyCapsule(),
            avoidActions = session.avoidGuard.activeAvoidPrompts(before.foregroundPackage),
            stagnationWarning = stagWarn,
            lastOutcomeTier = session.lastOutcomeTier,
        )
    }

    private fun checkRiskPause(snapshot: UiSnapshot, session: LoopSession?): RunResult? {
        val reason = RiskGuard.reason(snapshot) ?: return null
        feedback.notify(riskPrompt(snapshot, reason), FeedbackCategory.RISK_PAUSE)
        return session?.finishWith(STATUS_BLOCKED_RISK, blockedReason = reason)
            ?: RunResult(STATUS_BLOCKED_RISK, 0, blockedReason = reason)
    }

    private fun terminateMissingFrame(session: LoopSession, staleReason: String): RunResult {
        if (stop.isStopped()) return session.finishWith(STATUS_STOPPED)
        val latestSnap = observer.snapshot()
        checkRiskPause(latestSnap, session)?.let { return it }
        feedback.notify("任务受阻：$staleReason", FeedbackCategory.ERROR)
        return session.finishWith(STATUS_BLOCKED_STALE, blockedReason = staleReason)
    }

    private fun runFastPath(intent: SystemIntent, goal: String): RunResult {
        val snap = observer.snapshot().copy(suspiciousText = goal)
        checkRiskPause(snap, null)?.let { return it }
        val action = when (intent) {
            is SystemIntent.Launch -> AgentAction.Launch(intent.packageName)
            is SystemIntent.DeepLink -> AgentAction.Launch(intent.uri)
            SystemIntent.Home -> AgentAction.Home
            SystemIntent.Back -> AgentAction.Back
        }
        val result = actuator.execute(action)
        if (!result.ok && stop.isStopped()) return RunResult(STATUS_STOPPED, 0)
        val status = if (result.ok) STATUS_FINISHED else STATUS_BLOCKED_EXECUTION
        feedback.notify(
            if (result.ok) "已直达目标界面" else "直达失败：${result.reason}",
            if (result.ok) FeedbackCategory.FINAL_RESULT else FeedbackCategory.ERROR,
        )
        return RunResult(
            status = status,
            stepsExecuted = 1,
            reply = goal,
            blockedReason = result.reason,
            actions = listOf(action),
            finishStatus = if (result.ok) FinishStatus.SUCCESS else null,
        )
    }

    private fun riskPrompt(snapshot: UiSnapshot, reason: String): String = if (snapshot.incomingCall) {
        "检测到全屏来电界面，已暂停，请本人操作处理来电"
    } else {
        "检测到$reason，已暂停，请本人操作"
    }

    companion object {
        const val STATUS_FINISHED = "finished"
        const val STATUS_FINISHED_PARTIAL = "finished_partial"
        const val STATUS_FINISHED_BLOCKED = "finished_blocked"
        const val STATUS_ASK_USER = "ask_user"
        const val STATUS_BLOCKED_GOAL = "blocked_goal"
        const val STATUS_BLOCKED_RISK = "blocked_risk"
        const val STATUS_BLOCKED_STALE = "blocked_stale"
        const val STATUS_BLOCKED_DECISION = "blocked_decision"
        const val STATUS_BLOCKED_EXECUTION = "blocked_execution"
        const val STATUS_STOPPED_STUCK = "stopped_stuck"
        const val STATUS_STOPPED = "stopped"
        const val STATUS_MAX_STEPS = "max_steps"
        const val STATUS_MAX_TIME = "max_time"
        private const val MAX_CONSECUTIVE_TOOL_CALLS = 4
    }
}
