package com.aiou.agent.agent

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.Base64
import java.util.concurrent.Executor
import java.util.zip.ZipInputStream
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class RuntimeLogStoreTest {
    private val direct = Executor { it.run() }

    private fun newRoot(): File = Files.createTempDirectory("runtime-log-test").toFile()

    private fun store(root: File, quotaBytes: () -> Long = { 100L * 1024 * 1024 }): RuntimeLogStore =
        RuntimeLogStore(root = root, quotaBytes = quotaBytes, ioExecutor = direct)

    private fun jpeg(bytes: ByteArray = byteArrayOf(1, 2, 3, 4, 5)): String =
        Base64.getEncoder().encodeToString(bytes)

    private fun frame(seq: Long = 7, bytes: ByteArray = byteArrayOf(1, 2, 3, 4, 5)): AgentFrame =
        AgentFrame(seq = seq, jpegBase64 = jpeg(bytes), digest = "digest-$seq", capturedAtMs = 1100L)

    private fun observation(password: Boolean = true): ObservationView = ObservationView(
        foregroundPackage = "com.MobileTicket",
        foregroundLabel = "铁路12306",
        elements = listOf("@1 输入框:***(540,300)", "@2 按钮:登录(540,1200)"),
        locked = false,
        secureFrame = false,
        passwordField = password,
        lastActionSummary = "上一步点击了登录",
        screenChangedSinceLastAction = true,
        tier = ObservationTier.STRUCTURE_AND_IMAGE,
        omittedElementCount = 2,
        windowSummary = "主窗口",
    )

    private fun stepPayload(
        decision: Decision = Decision(
            actions = listOf(AgentAction.Tap(100, 200)),
            thought = "点击登录",
            frameSeq = 7,
            rawResponse = "{\"choices\":[{\"action\":{\"type\":\"tap\"}}]}",
            notes = listOf("已进入登录页"),
        ),
    ) = decision

    @Test
    fun `records structured step log and original screenshot`() {
        val root = newRoot()
        val store = store(root)
        val taskId = store.beginTask(
            goal = "买一张回家的车票",
            model = "vlm-a",
            baseUrl = "https://api.example.com/v1",
            startedAtMs = 1_000L,
            taskId = "task-1",
        )
        assertEquals("task-1", taskId)

        store.appendStep(
            taskId = taskId,
            step = 1,
            frame = frame(),
            observation = observation(),
            decision = stepPayload(),
            previous = RuntimeStepSnapshot(
                actionSummary = "已点击登录",
                receiptSummary = "页面切换到登录表单",
                outcomeTier = StepOutcomeTier.PROGRESSED.name,
                screenChanged = true,
            ),
            tools = setOf(HarnessTool.TAP, HarnessTool.TYPE),
            atMs = 1_200L,
        )
        store.finishTask(
            taskId = taskId,
            result = RunResult(LocalAgentRuntime.STATUS_FINISHED, 1, reply = "已登录"),
            finalSnapshot = RuntimeStepSnapshot(actionSummary = "已登录", stuckCount = 0),
            endedAtMs = 1_500L,
        )

        val dir = File(root, taskId)
        val meta = JSONObject(File(dir, "task.json").readText())
        assertEquals(taskId, meta.getString("task_id"))
        assertEquals("买一张回家的车票", meta.getString("goal"))
        assertEquals("vlm-a", meta.getString("model"))
        assertEquals("https://api.example.com/v1", meta.getString("base_url"))
        assertEquals(1_000L, meta.getLong("started_at_ms"))
        assertEquals(1_500L, meta.getLong("ended_at_ms"))
        assertEquals(LocalAgentRuntime.STATUS_FINISHED, meta.getString("status"))
        assertEquals("已登录", meta.getString("reply"))

        val lines = File(dir, "steps.jsonl").readLines().map { JSONObject(it) }
        assertTrue(lines.any { it.getString("kind") == "task_start" })
        val step = lines.first { it.getString("kind") == "step" }
        assertEquals(1, step.getInt("step"))
        assertEquals(7L, step.getLong("frame_seq"))
        assertEquals("digest-7", step.getString("digest"))
        assertEquals("com.MobileTicket", step.getString("foreground_package"))
        assertEquals(ObservationTier.STRUCTURE_AND_IMAGE.name, step.getString("tier"))
        assertTrue(step.getBoolean("password_field"))
        assertEquals(2, step.getInt("omitted_element_count"))
        assertTrue(step.getJSONArray("elements").toString().contains("***"))
        assertEquals("{\"choices\":[{\"action\":{\"type\":\"tap\"}}]}", step.getString("raw_response"))
        assertTrue(step.getJSONArray("parsed_actions").toString().contains("tap"))
        assertEquals("vlm-a", step.getString("model"))
        assertEquals("https://api.example.com/v1", step.getString("base_url"))
        assertEquals("已点击登录", step.getString("previous_action_summary"))
        assertEquals("页面切换到登录表单", step.getString("previous_receipt_summary"))
        assertEquals(StepOutcomeTier.PROGRESSED.name, step.getString("previous_outcome_tier"))
        assertTrue(step.getJSONArray("tools").toString().contains("tap"))
        assertEquals("step_0001.jpg", step.getString("screenshot"))

        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5), File(dir, "step_0001.jpg").readBytes())
        val end = lines.first { it.getString("kind") == "task_end" }
        assertEquals(LocalAgentRuntime.STATUS_FINISHED, end.getString("status"))

        val summary = store.listTasks().single()
        assertEquals(taskId, summary.taskId)
        assertEquals(1, summary.stepCount)
        assertEquals(LocalAgentRuntime.STATUS_FINISHED, summary.status)

        val read = requireNotNull(store.readTask(taskId))
        assertEquals("买一张回家的车票", read.summary.goal)
        assertTrue(read.stepsJsonl.contains("\"kind\":\"step\""))
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5), read.screenshots.getValue(1))
        assertTrue(store.usage().usedBytes > 0)

        // 列表接口只拿元数据与步骤号，绝不读取截图字节。
        val light = requireNotNull(store.readTaskMeta(taskId))
        assertEquals(taskId, light.summary.taskId)
        assertEquals(1, light.summary.stepCount)
        assertEquals(listOf(1), light.screenshotSteps)
        assertTrue(light.stepsJsonl.contains("\"kind\":\"step\""))
        assertNull(store.readTaskMeta("missing"))
    }

    @Test
    fun `enforces quota by evicting the oldest whole task first`() {
        val root = newRoot()
        listOf("task-a" to 1_000L, "task-b" to 2_000L, "task-c" to 3_000L).forEach { (id, started) ->
            val dir = File(root, id).apply { mkdirs() }
            File(dir, "task.json").writeText(
                JSONObject()
                    .put("task_id", id)
                    .put("goal", "g")
                    .put("started_at_ms", started)
                    .put("status", "finished")
                    .toString(),
            )
            File(dir, "step_0001.jpg").writeBytes(ByteArray(1_000))
        }

        val enforcement = RuntimeLogRetention.enforce(root, quotaBytes = 2_500L, activeTaskId = null)

        assertFalse(File(root, "task-a").exists())
        assertTrue(File(root, "task-b").exists())
        assertTrue(File(root, "task-c").exists())
        assertEquals(listOf("task-a"), enforcement.removedTaskIds)
        assertTrue(enforcement.bytesAfter <= 2_500L)
    }

    @Test
    fun `protects the active task and trims its oldest steps when it alone overflows`() {
        val root = newRoot()
        val dir = File(root, "active-task").apply { mkdirs() }
        File(dir, "task.json").writeText(
            JSONObject().put("task_id", "active-task").put("started_at_ms", 1_000L).put("status", "running").toString(),
        )
        File(dir, "step_0001.jpg").writeBytes(ByteArray(1_000))
        File(dir, "step_0002.jpg").writeBytes(ByteArray(1_000))
        File(dir, "steps.jsonl").writeText("{\"kind\":\"step\",\"step\":1}\n{\"kind\":\"step\",\"step\":2}\n")

        val enforcement = RuntimeLogRetention.enforce(root, quotaBytes = 1_500L, activeTaskId = "active-task")

        assertTrue("活跃任务目录不得被删空", dir.exists())
        assertTrue(File(dir, "task.json").exists())
        assertFalse(File(dir, "step_0001.jpg").exists())
        assertTrue(File(dir, "step_0002.jpg").exists())
        assertTrue(enforcement.bytesAfter <= 1_500L)
    }

    @Test
    fun `writes over quota are trimmed automatically and usage stays bounded`() {
        val root = newRoot()
        val limit = 8_000L
        val store = store(root) { limit }
        val taskId = store.beginTask("任务", "m", "u", 1_000L, taskId = "auto")
        store.appendStep(taskId, 1, frame(bytes = ByteArray(4_000) { 1 }), observation(), stepPayload(), null, emptySet(), 1_100L)
        store.appendStep(taskId, 2, frame(seq = 8, bytes = ByteArray(4_000) { 2 }), observation(), stepPayload(frameDecision(8)), null, emptySet(), 1_200L)

        assertTrue(store.usage().usedBytes <= limit)
        assertTrue("活跃任务目录不得被整体删空", File(root, "auto/task.json").exists())
        assertTrue(store.listTasks().any { it.taskId == "auto" })
        assertEquals(RuntimeLogRetention.totalBytes(root), store.usage().usedBytes)
    }

    @Test
    fun `finishing a task over quota trims steps instead of deleting the task`() {
        val root = newRoot()
        val limit = 8_000L
        val store = store(root) { limit }
        val taskId = store.beginTask("收尾裁剪", "m", "u", 1_000L, taskId = "finish-trim")
        store.appendStep(taskId, 1, frame(bytes = ByteArray(4_000) { 1 }), observation(), stepPayload(), null, emptySet(), 1_100L)
        store.appendStep(taskId, 2, frame(seq = 8, bytes = ByteArray(4_000) { 2 }), observation(), stepPayload(frameDecision(8)), null, emptySet(), 1_200L)
        store.finishTask(taskId, RunResult(LocalAgentRuntime.STATUS_FINISHED, 2), RuntimeStepSnapshot(), 1_300L)

        assertTrue("收尾后任务目录仍须保留", File(root, "finish-trim/task.json").exists())
        assertTrue(store.listTasks().any { it.taskId == "finish-trim" })
        assertTrue(store.usage().usedBytes <= limit)
    }

    private fun frameDecision(seq: Long) = Decision(action = AgentAction.Tap(1, 1), frameSeq = seq)

    @Test
    fun `exports a standard zip with logs and screenshots`() {
        val root = newRoot()
        val store = store(root)
        val taskId = store.beginTask("导出", "m", "u", 1_000L, taskId = "zip-task")
        store.appendStep(taskId, 1, frame(), observation(), stepPayload(), null, emptySet(), 1_200L)
        store.finishTask(taskId, RunResult(LocalAgentRuntime.STATUS_FINISHED, 1), RuntimeStepSnapshot(), 1_300L)

        val output = ByteArrayOutputStream()
        store.exportZip(output)

        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(output.toByteArray().inputStream()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                entries[entry.name] = zip.readBytes()
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        assertTrue(entries.containsKey("zip-task/task.json"))
        assertTrue(entries.containsKey("zip-task/steps.jsonl"))
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5), entries.getValue("zip-task/step_0001.jpg"))
        assertTrue(entries.getValue("zip-task/steps.jsonl").toString(Charsets.UTF_8).contains("\"kind\":\"step\""))
    }

    @Test
    fun `clear all removes every retained log and resets usage`() {
        val root = newRoot()
        val store = store(root)
        val taskId = store.beginTask("清除", "m", "u", 1_000L, taskId = "clear-task")
        store.appendStep(taskId, 1, frame(), observation(), stepPayload(), null, emptySet(), 1_200L)
        assertTrue(store.usage().usedBytes > 0)

        store.clearAll()

        assertEquals(0L, store.usage().usedBytes)
        assertTrue(store.listTasks().isEmpty())
    }
}
