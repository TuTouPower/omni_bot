package com.aiou.agent.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RuntimeLogCaptureTest {
    private class RecordingSink : RuntimeLogSink {
        val started = mutableListOf<Pair<String, String>>()
        val steps = mutableListOf<RecordedStep>()
        val blocked = mutableListOf<RecordedBlocked>()
        val finished = mutableListOf<Pair<String, RunResult>>()

        override fun start(goal: String, startedAtMs: Long): String =
            "capture-task".also { started += goal to startedAtMs.toString() }

        override fun step(
            taskId: String,
            step: Int,
            frame: AgentFrame,
            observation: ObservationView,
            decision: Decision,
            previous: RuntimeStepSnapshot?,
            tools: Set<HarnessTool>,
        ) {
            steps += RecordedStep(taskId, step, frame, observation, decision)
        }

        override fun blocked(
            taskId: String,
            step: Int,
            kind: String,
            reason: String,
            snapshot: UiSnapshot?,
            frame: AgentFrame?,
        ) {
            blocked += RecordedBlocked(taskId, step, kind, reason, snapshot, frame)
        }

        override fun finish(taskId: String, result: RunResult, finalSnapshot: RuntimeStepSnapshot, endedAtMs: Long) {
            finished += taskId to result
        }

        override fun fail(taskId: String, error: Throwable, finalSnapshot: RuntimeStepSnapshot, endedAtMs: Long) = Unit
    }

    private data class RecordedStep(
        val taskId: String,
        val step: Int,
        val frame: AgentFrame,
        val observation: ObservationView,
        val decision: Decision,
    )

    private data class RecordedBlocked(
        val taskId: String,
        val step: Int,
        val kind: String,
        val reason: String,
        val snapshot: UiSnapshot?,
        val frame: AgentFrame?,
    )

    private class FixedFrames(private val frame: AgentFrame) : FrameSource {
        var latestCalls = 0
        override fun latest(): AgentFrame {
            latestCalls++
            return frame
        }

        override fun waitNewerThan(seq: Long, timeoutMs: Long): AgentFrame =
            AgentFrame(seq + 1, frame.jpegBase64, "next", frame.capturedAtMs)
    }

    private class FixedObserver(var snapshot: UiSnapshot) : UiObserver {
        override fun snapshot(): UiSnapshot = snapshot
        override fun elements(): List<String> = listOf("@1 按钮:提交(10,20)")
    }

    @Test
    fun `each decision keeps the raw response layered observation and unchanged screenshot`() {
        val sink = RecordingSink()
        val frames = FixedFrames(AgentFrame(1, "AAECAw==", "d1", 1))
        val runtime = LocalAgentRuntime(
            config = AgentRunConfig(maxSteps = 3, stuckThreshold = 3, frameTimeoutMs = 10),
            frames = frames,
            observer = FixedObserver(UiSnapshot(AgentPackages.TEST_APP)),
            decider = object : Decider {
                override fun decide(
                    goal: String,
                    frame: AgentFrame,
                    observation: ObservationView,
                    memory: List<String>,
                    step: Int,
                ): Decision = if (step == 1) {
                    Decision(
                        action = AgentAction.Tap(100, 200),
                        thought = "点击",
                        frameSeq = frame.seq,
                        rawResponse = "{\"action\":{\"type\":\"tap\"}}",
                    )
                } else {
                    Decision(action = AgentAction.Finish, reply = "完成", frameSeq = frame.seq)
                }
            },
            actuator = object : Actuator {
                override fun execute(action: AgentAction): ExecutionResult = ExecutionResult(true)
                override fun releaseAll() = Unit
            },
            feedback = object : AgentFeedback {
                override fun notify(message: String) = Unit
            },
            stop = HardStopController(),
            runtimeLog = sink,
        )

        val result = runtime.run("填写表单")

        assertEquals(LocalAgentRuntime.STATUS_FINISHED, result.status)
        assertEquals(2, sink.steps.size)
        val step = sink.steps.first()
        assertEquals("capture-task", step.taskId)
        assertEquals(1, step.step)
        assertEquals("AAECAw==", step.frame.jpegBase64)
        assertTrue(step.observation.elements.toString().contains("提交"))
        assertEquals("{\"action\":{\"type\":\"tap\"}}", step.decision.rawResponse)
        assertEquals("capture-task", sink.finished.single().first)
        assertEquals(LocalAgentRuntime.STATUS_FINISHED, sink.finished.single().second.status)
    }

    @Test
    fun `password risk pause keeps the original frame and protected snapshot in the log`() {
        val sink = RecordingSink()
        val frames = FixedFrames(AgentFrame(1, "AAECAw==", "secure", 1))
        val runtime = LocalAgentRuntime(
            config = AgentRunConfig(maxSteps = 2, stuckThreshold = 2, frameTimeoutMs = 10),
            frames = frames,
            observer = FixedObserver(UiSnapshot(AgentPackages.TEST_APP, passwordField = true)),
            decider = object : Decider {
                override fun decide(
                    goal: String,
                    frame: AgentFrame,
                    observation: ObservationView,
                    memory: List<String>,
                    step: Int,
                ): Decision = Decision(action = AgentAction.Tap(1, 1), frameSeq = frame.seq)
            },
            actuator = object : Actuator {
                override fun execute(action: AgentAction): ExecutionResult = ExecutionResult(true)
                override fun releaseAll() = Unit
            },
            feedback = object : AgentFeedback {
                override fun notify(message: String) = Unit
            },
            stop = HardStopController(),
            runtimeLog = sink,
        )

        val result = runtime.run("输入密码")

        assertEquals(LocalAgentRuntime.STATUS_BLOCKED_RISK, result.status)
        val blocked = sink.blocked.single()
        assertEquals("risk_pause", blocked.kind)
        assertTrue(blocked.snapshot?.passwordField == true)
        assertEquals("AAECAw==", blocked.frame?.jpegBase64)
        assertEquals(LocalAgentRuntime.STATUS_BLOCKED_RISK, sink.finished.single().second.status)
    }
}
