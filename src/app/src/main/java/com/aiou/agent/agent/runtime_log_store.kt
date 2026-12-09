package com.aiou.agent.agent

import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Base64
import java.util.UUID
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONObject

/** 单任务运行日志摘要，供只读查询与设置页容量展示复用。 */
internal data class RuntimeLogTaskSummary(
    val taskId: String,
    val goal: String,
    val status: String,
    val model: String,
    val startedAtMs: Long,
    val endedAtMs: Long?,
    val stepCount: Int,
    val bytes: Long,
)

/** 单任务完整留存内容：结构化步骤日志原文与逐步截图字节。 */
internal data class RuntimeLogTask(
    val summary: RuntimeLogTaskSummary,
    val stepsJsonl: String,
    val screenshots: Map<Int, ByteArray>,
)

/**
 * 单任务轻量元数据：只含摘要、步骤日志原文与可下载截图步骤号，
 * 绝不读取 JPEG 字节；供 HTTP 列表接口在长任务上避免整任务截图入堆。
 */
internal data class RuntimeLogTaskMeta(
    val summary: RuntimeLogTaskSummary,
    val stepsJsonl: String,
    val screenshotSteps: List<Int>,
)

internal data class RuntimeLogUsage(
    val usedBytes: Long,
    val quotaBytes: Long,
) {
    fun summary(): String = "${RuntimeLogStore.formatBytes(usedBytes)} / ${RuntimeLogStore.formatBytes(quotaBytes)}"
}

/** 供后续开放 API（t0125）直接复用的只读查询面。 */
internal interface RuntimeLogReader {
    fun listTasks(): List<RuntimeLogTaskSummary>
    fun readTask(taskId: String): RuntimeLogTask?

    /** 只读元数据：列步骤号与日志原文，不读取任何截图字节。 */
    fun readTaskMeta(taskId: String): RuntimeLogTaskMeta?
    fun readScreenshot(taskId: String, step: Int): ByteArray?
    fun usage(): RuntimeLogUsage
}

/** 运行期逐步日志落盘钩子；实现方不得阻塞动作执行路径。 */
internal interface RuntimeLogSink {
    fun start(goal: String, startedAtMs: Long): String

    fun step(
        taskId: String,
        step: Int,
        frame: AgentFrame,
        observation: ObservationView,
        decision: Decision,
        previous: RuntimeStepSnapshot?,
        tools: Set<HarnessTool>,
    )

    fun blocked(
        taskId: String,
        step: Int,
        kind: String,
        reason: String,
        snapshot: UiSnapshot?,
        frame: AgentFrame?,
    )

    fun finish(taskId: String, result: RunResult, finalSnapshot: RuntimeStepSnapshot, endedAtMs: Long)

    fun fail(taskId: String, error: Throwable, finalSnapshot: RuntimeStepSnapshot, endedAtMs: Long)
}

/** 单步上下文快照：上一步动作、诚实回执、护栏与停滞计数，随下一步落盘补齐完整轨迹。 */
internal data class RuntimeStepSnapshot(
    val actionSummary: String? = null,
    val receiptSummary: String? = null,
    val outcomeTier: String? = null,
    val screenChanged: Boolean? = null,
    val guardReason: String? = null,
    val stuckCount: Int = 0,
)

internal data class RuntimeLogEnforcement(
    val bytesAfter: Long,
    val removedTaskIds: List<String>,
    val trimmedFiles: List<String>,
)

/**
 * 端侧运行日志与逐步截图留存：按任务目录落盘到应用私有目录，
 * 日志与截图字节合并计入同一容量上限，写入后按最旧任务优先滚动淘汰。
 * 所有写盘与裁剪经单线程后台队列串行完成，绝不阻塞动作执行与 UI 主线程。
 */
internal class RuntimeLogStore(
    val root: File,
    private val quotaBytes: () -> Long,
    private val ioExecutor: Executor = defaultRuntimeLogExecutor(),
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) : RuntimeLogReader {
    private val lock = Any()

    @Volatile
    private var activeTaskId: String? = null

    fun beginTask(
        goal: String,
        model: String,
        baseUrl: String,
        startedAtMs: Long,
        taskId: String = UUID.randomUUID().toString(),
    ): String {
        activeTaskId = taskId
        execute {
            val dir = taskDir(taskId).apply { mkdirs() }
            writeMeta(
                dir,
                JSONObject()
                    .put("task_id", taskId)
                    .put("goal", goal)
                    .put("model", model)
                    .put("base_url", baseUrl)
                    .put("started_at_ms", startedAtMs)
                    .put("ended_at_ms", JSONObject.NULL)
                    .put("status", STATUS_RUNNING)
                    .put("reply", "")
                    .put("blocked_reason", ""),
            )
            appendLine(
                dir,
                JSONObject()
                    .put("kind", KIND_TASK_START)
                    .put("at_ms", startedAtMs)
                    .put("goal", goal)
                    .put("model", model)
                    .put("base_url", baseUrl),
            )
            enforceLocked(activeTaskId)
        }
        return taskId
    }

    fun appendStep(
        taskId: String,
        step: Int,
        frame: AgentFrame,
        observation: ObservationView,
        decision: Decision,
        previous: RuntimeStepSnapshot?,
        tools: Set<HarnessTool>,
        atMs: Long = clockMs(),
        model: String = "",
        baseUrl: String = "",
    ) {
        execute {
            val dir = taskDir(taskId).apply { mkdirs() }
            val screenshotName = stepFileName(step)
            val journalModel = model.ifBlank { metaString(dir, "model") }
            val journalBaseUrl = baseUrl.ifBlank { metaString(dir, "base_url") }
            val screenshotLine = writeScreenshot(dir, screenshotName, frame.jpegBase64)
            val line = JSONObject()
                .put("kind", KIND_STEP)
                .put("step", step)
                .put("at_ms", atMs)
                .put("task_id", taskId)
                .put("model", journalModel)
                .put("base_url", journalBaseUrl)
                .put("frame_seq", frame.seq)
                .put("digest", frame.digest)
                .put("width", frame.width)
                .put("height", frame.height)
                .put("captured_at_ms", frame.capturedAtMs)
                .put("foreground_package", observation.foregroundPackage)
                .put("foreground_label", observation.foregroundLabel)
                .put("tier", observation.tier.name)
                .put("locked", observation.locked)
                .put("secure_frame", observation.secureFrame)
                .put("password_field", observation.passwordField)
                .put("elements", JSONArray(observation.elements))
                .put("omitted_element_count", observation.omittedElementCount)
                .put("window_summary", observation.windowSummary)
                .put("last_action_summary", observation.lastActionSummary.orEmpty())
                .put("screen_changed_since_last_action", observation.screenChangedSinceLastAction ?: JSONObject.NULL)
                .put("receipt_summary", observation.lastReceiptSummary.orEmpty())
                .put("outcome_tier", observation.lastOutcomeTier?.name ?: JSONObject.NULL)
                .put("thought", decision.thought)
                .put("raw_response", decision.rawResponse ?: JSONObject.NULL)
                .put("parsed_actions", JSONArray(decision.resolvedActions().map(ActionChaining::formatAction)))
                .put("risk", decision.risk)
                .put("error", decision.error ?: JSONObject.NULL)
                .put("action_error", decision.actionError?.message ?: JSONObject.NULL)
                .put("ask_user", decision.askUser ?: JSONObject.NULL)
                .put("reply", decision.reply ?: JSONObject.NULL)
                .put("notes", JSONArray(decision.notes))
                .put("progress", decision.progress ?: JSONObject.NULL)
                .put("tools", JSONArray(tools.map { it.actionType }.sorted()))
                .put("screenshot", screenshotLine)
            previous?.let { snapshot ->
                line.put("previous_action_summary", snapshot.actionSummary.orEmpty())
                    .put("previous_receipt_summary", snapshot.receiptSummary.orEmpty())
                    .put("previous_outcome_tier", snapshot.outcomeTier ?: JSONObject.NULL)
                    .put("previous_screen_changed", snapshot.screenChanged ?: JSONObject.NULL)
                    .put("guard_reason", snapshot.guardReason ?: JSONObject.NULL)
                    .put("stuck_count", snapshot.stuckCount)
            }
            appendLine(dir, line)
            enforceLocked(taskId)
        }
    }

    fun appendBlocked(
        taskId: String,
        step: Int,
        kind: String,
        reason: String,
        snapshot: UiSnapshot?,
        frame: AgentFrame?,
        atMs: Long = clockMs(),
    ) {
        execute {
            val dir = taskDir(taskId).apply { mkdirs() }
            val line = JSONObject()
                .put("kind", KIND_BLOCKED)
                .put("blocked_kind", kind)
                .put("step", step)
                .put("at_ms", atMs)
                .put("reason", reason)
            snapshot?.let { snap ->
                line.put("foreground_package", snap.foregroundPackage)
                    .put("locked", snap.locked)
                    .put("secure_frame", snap.secureFrame)
                    .put("password_field", snap.passwordField)
                    .put("suspicious_text_present", snap.suspiciousText.isNotBlank())
            }
            frame?.let { shot ->
                val name = stepFileName(step)
                line.put("screenshot", writeScreenshot(dir, name, shot.jpegBase64))
                    .put("digest", shot.digest)
                    .put("frame_seq", shot.seq)
            }
            appendLine(dir, line)
            enforceLocked(taskId)
        }
    }

    fun finishTask(
        taskId: String,
        result: RunResult,
        finalSnapshot: RuntimeStepSnapshot,
        endedAtMs: Long = clockMs(),
    ) {
        finishInternal(taskId, result, finalSnapshot, endedAtMs, error = null)
    }

    fun failTask(
        taskId: String,
        error: Throwable,
        finalSnapshot: RuntimeStepSnapshot,
        endedAtMs: Long = clockMs(),
    ) {
        finishInternal(
            taskId,
            RunResult(STATUS_FAILED, blockedReason = error.message ?: error.javaClass.simpleName),
            finalSnapshot,
            endedAtMs,
            error = error,
        )
    }

    private fun finishInternal(
        taskId: String,
        result: RunResult,
        finalSnapshot: RuntimeStepSnapshot,
        endedAtMs: Long,
        error: Throwable?,
    ) {
        execute {
            val dir = taskDir(taskId).apply { mkdirs() }
            val meta = readMeta(dir)
            meta.put("ended_at_ms", endedAtMs)
                .put("status", result.status)
                .put("reply", result.reply)
                .put("blocked_reason", result.blockedReason)
                .put("steps_completed", result.stepsExecuted)
            writeMeta(dir, meta)
            val line = JSONObject()
                .put("kind", KIND_TASK_END)
                .put("at_ms", endedAtMs)
                .put("status", result.status)
                .put("reply", result.reply)
                .put("blocked_reason", result.blockedReason)
                .put("steps_executed", result.stepsExecuted)
                .put("notes", JSONArray(result.notes))
                .put("progress", result.noteProgress ?: JSONObject.NULL)
                .put("final_action_summary", finalSnapshot.actionSummary.orEmpty())
                .put("final_receipt_summary", finalSnapshot.receiptSummary.orEmpty())
                .put("final_outcome_tier", finalSnapshot.outcomeTier ?: JSONObject.NULL)
                .put("guard_reason", finalSnapshot.guardReason ?: JSONObject.NULL)
                .put("stuck_count", finalSnapshot.stuckCount)
            error?.let { line.put("error", it.message ?: it.javaClass.simpleName).put("error_type", it.javaClass.name) }
            appendLine(dir, line)
            // 收尾写入仍以本任务为活跃目录执行滚动裁剪，避免整目录被当作最旧任务删除。
            enforceLocked(taskId)
            if (activeTaskId == taskId) activeTaskId = null
        }
    }

    fun clearAll() {
        val latch = java.util.concurrent.CountDownLatch(1)
        execute {
            root.deleteRecursively()
            root.mkdirs()
            latch.countDown()
        }
        latch.await(10, java.util.concurrent.TimeUnit.SECONDS)
    }

    fun enforceQuota(): RuntimeLogEnforcement = synchronized(lock) { enforceLocked(activeTaskId) }

    fun exportZip(output: OutputStream) {
        awaitIdle()
        synchronized(lock) {
            ZipOutputStream(output.buffered()).use { zip ->
                zip.setLevel(java.util.zip.Deflater.DEFAULT_COMPRESSION)
                listTaskDirs().forEach { dir ->
                    taskFiles(dir).forEach { file ->
                        val entryName = "${dir.name}/${file.name}"
                        zip.putNextEntry(ZipEntry(entryName))
                        BufferedInputStream(FileInputStream(file)).use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
                zip.finish()
            }
        }
    }

    override fun listTasks(): List<RuntimeLogTaskSummary> = synchronized(lock) {
        listTaskDirs()
            .mapNotNull(::readSummary)
            .sortedByDescending { it.startedAtMs }
    }

    override fun readTask(taskId: String): RuntimeLogTask? = synchronized(lock) {
        val dir = taskDir(taskId)
        if (!dir.isDirectory) return@synchronized null
        val summary = readSummary(dir) ?: return@synchronized null
        val steps = File(dir, STEPS_FILE).takeIf { it.isFile }?.readText(Charsets.UTF_8).orEmpty()
        val screenshots = stepFiles(dir).associate { file ->
            stepNumberOf(file.name) to file.readBytes()
        }
        RuntimeLogTask(summary, steps, screenshots)
    }

    override fun readTaskMeta(taskId: String): RuntimeLogTaskMeta? = synchronized(lock) {
        val dir = taskDir(taskId)
        if (!dir.isDirectory) return@synchronized null
        val summary = readSummary(dir) ?: return@synchronized null
        val steps = File(dir, STEPS_FILE).takeIf { it.isFile }?.readText(Charsets.UTF_8).orEmpty()
        RuntimeLogTaskMeta(
            summary = summary,
            stepsJsonl = steps,
            screenshotSteps = stepFiles(dir).map { stepNumberOf(it.name) }.filter { it >= 0 }.sorted(),
        )
    }

    override fun readScreenshot(taskId: String, step: Int): ByteArray? = synchronized(lock) {
        File(taskDir(taskId), stepFileName(step)).takeIf { it.isFile }?.readBytes()
    }

    override fun usage(): RuntimeLogUsage = synchronized(lock) {
        RuntimeLogUsage(RuntimeLogRetention.totalBytes(root), quotaBytes())
    }

    internal fun awaitIdle() {
        val latch = java.util.concurrent.CountDownLatch(1)
        execute { latch.countDown() }
        latch.await(10, java.util.concurrent.TimeUnit.SECONDS)
    }

    private fun execute(task: () -> Unit) {
        ioExecutor.execute {
            synchronized(lock) {
                runCatching(task).onFailure { error ->
                    android.util.Log.w(TAG, "运行日志落盘失败", error)
                }
            }
        }
    }

    private fun enforceLocked(active: String?): RuntimeLogEnforcement {
        val enforcement = RuntimeLogRetention.enforce(root, quotaBytes(), active)
        return enforcement
    }

    private fun taskDir(taskId: String): File = File(root, taskId)

    private fun listTaskDirs(): List<File> =
        root.listFiles { file -> file.isDirectory }?.toList().orEmpty()

    private fun taskFiles(dir: File): List<File> =
        dir.listFiles { file -> file.isFile }?.sortedBy { it.name }.orEmpty()

    private fun stepFiles(dir: File): List<File> =
        taskFiles(dir).filter { it.name.startsWith(STEP_PREFIX) && it.name.endsWith(STEP_SUFFIX) }

    private fun readSummary(dir: File): RuntimeLogTaskSummary? {
        val meta = readMeta(dir)
        val taskId = meta.optString("task_id", dir.name).ifBlank { dir.name }
        val startedAtMs = meta.optLong("started_at_ms", dir.lastModified())
        val endedAt = if (meta.isNull("ended_at_ms")) null else meta.optLong("ended_at_ms")
        return RuntimeLogTaskSummary(
            taskId = taskId,
            goal = meta.optString("goal", ""),
            status = meta.optString("status", STATUS_UNKNOWN),
            model = meta.optString("model", ""),
            startedAtMs = startedAtMs,
            endedAtMs = endedAt,
            stepCount = countStepLines(dir),
            bytes = RuntimeLogRetention.dirSize(dir),
        )
    }

    private fun countStepLines(dir: File): Int {
        val log = File(dir, STEPS_FILE).takeIf { it.isFile } ?: return 0
        return log.useLines { lines ->
            lines.count { line ->
                runCatching { JSONObject(line).optString("kind") == KIND_STEP }.getOrDefault(false)
            }
        }
    }

    private fun readMeta(dir: File): JSONObject {
        val file = File(dir, META_FILE)
        return if (file.isFile) {
            runCatching { JSONObject(file.readText(Charsets.UTF_8)) }.getOrElse { JSONObject() }
        } else {
            JSONObject()
        }
    }

    private fun metaString(dir: File, key: String): String = readMeta(dir).optString(key, "")

    private fun writeMeta(dir: File, meta: JSONObject) {
        val target = File(dir, META_FILE)
        val temp = File.createTempFile(META_FILE, ".tmp", dir)
        try {
            temp.writeText(meta.toString(), Charsets.UTF_8)
            Files.move(
                temp.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } finally {
            temp.delete()
        }
    }

    private fun appendLine(dir: File, line: JSONObject) {
        File(dir, STEPS_FILE).appendText(line.toString() + "\n", Charsets.UTF_8)
    }

    private fun writeScreenshot(dir: File, name: String, jpegBase64: String): String {
        val bytes = decodeBase64(jpegBase64) ?: return ""
        val target = File(dir, name)
        val temp = File.createTempFile(STEP_PREFIX, ".tmp", dir)
        try {
            temp.writeBytes(bytes)
            Files.move(
                temp.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } finally {
            temp.delete()
        }
        return name
    }

    private fun decodeBase64(value: String): ByteArray? = try {
        Base64.getDecoder().decode(value)
    } catch (_: IllegalArgumentException) {
        null
    }

    companion object {
        const val DIRECTORY = "runtime_logs"
        const val META_FILE = "task.json"
        const val STEPS_FILE = "steps.jsonl"
        const val STEP_PREFIX = "step_"
        const val STEP_SUFFIX = ".jpg"
        const val KIND_TASK_START = "task_start"
        const val KIND_STEP = "step"
        const val KIND_BLOCKED = "blocked"
        const val KIND_TASK_END = "task_end"
        const val STATUS_RUNNING = "running"
        const val STATUS_UNKNOWN = "unknown"
        private const val STATUS_FAILED = "failed"
        const val MB = 1024L * 1024L
        private const val TAG = "AiOuRuntimeLog"

        fun stepFileName(step: Int): String = "%s%04d%s".format(STEP_PREFIX, step, STEP_SUFFIX)

        fun stepNumberOf(name: String): Int =
            name.removePrefix(STEP_PREFIX).removeSuffix(STEP_SUFFIX).toIntOrNull() ?: -1

        fun formatBytes(bytes: Long): String = when {
            bytes >= MB -> String.format(java.util.Locale.US, "%.1f MB", bytes.toDouble() / MB)
            bytes >= 1024L -> String.format(java.util.Locale.US, "%.1f KB", bytes.toDouble() / 1024L)
            else -> "$bytes B"
        }
    }
}

private fun defaultRuntimeLogExecutor(): Executor =
    Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "aiou-runtime-log").apply { isDaemon = true }
    }

/** 纯文件系统配额与滚动淘汰，供 JVM 单测精确验证。 */
internal object RuntimeLogRetention {
    fun enforce(root: File, quotaBytes: Long, activeTaskId: String?): RuntimeLogEnforcement {
        var total = totalBytes(root)
        if (total <= quotaBytes) return RuntimeLogEnforcement(total, emptyList(), emptyList())

        val removed = mutableListOf<String>()
        val trimmed = mutableListOf<String>()
        root.listFiles { file -> file.isDirectory }
            ?.map { it to startedAt(it) }
            ?.sortedBy { it.second }
            ?.forEach { (dir, _) ->
                if (total > quotaBytes && dir.name != activeTaskId) {
                    val size = dirSize(dir)
                    if (dir.deleteRecursively()) {
                        total -= size
                        removed += dir.name
                    }
                }
            }

        if (total <= quotaBytes) return RuntimeLogEnforcement(total, removed, trimmed)

        val activeDir = activeTaskId?.let { File(root, it) }?.takeIf { it.isDirectory }
            ?: return RuntimeLogEnforcement(total, removed, trimmed)

        val stepFiles = activeDir.listFiles { file ->
            file.isFile && file.name.startsWith(RuntimeLogStore.STEP_PREFIX)
        }?.sortedBy { it.name }.orEmpty()
        for (file in stepFiles) {
            if (total <= quotaBytes) break
            val size = file.length()
            if (file.delete()) {
                total -= size
                trimmed += file.name
            }
        }

        if (total > quotaBytes) {
            total = trimOldestLogLines(activeDir, total, quotaBytes, trimmed)
        }
        return RuntimeLogEnforcement(total, removed, trimmed)
    }

    private fun trimOldestLogLines(dir: File, total: Long, quotaBytes: Long, trimmed: MutableList<String>): Long {
        val log = File(dir, RuntimeLogStore.STEPS_FILE).takeIf { it.isFile } ?: return total
        val lines = runCatching { log.readLines() }.getOrElse { return total }
        if (lines.isEmpty()) return total
        val sizes = lines.map { (it + "\n").toByteArray(Charsets.UTF_8).size }
        var remaining = total
        var drop = 0
        while (drop < lines.size && remaining > quotaBytes) {
            remaining -= sizes[drop]
            drop++
        }
        if (drop > 0) {
            val kept = lines.drop(drop)
            log.writeText(if (kept.isEmpty()) "" else kept.joinToString("\n", postfix = "\n"), Charsets.UTF_8)
            trimmed += "${RuntimeLogStore.STEPS_FILE}#$drop"
        }
        return remaining
    }

    fun totalBytes(root: File): Long {
        if (!root.exists()) return 0L
        if (root.isFile) return root.length()
        var sum = 0L
        val stack = ArrayDeque<File>()
        stack.addLast(root)
        while (stack.isNotEmpty()) {
            val dir = stack.removeLast()
            val children = dir.listFiles() ?: continue
            children.forEach { child ->
                if (child.isDirectory) stack.addLast(child) else sum += child.length()
            }
        }
        return sum
    }

    fun dirSize(dir: File): Long = totalBytes(dir)

    private fun startedAt(dir: File): Long {
        val meta = File(dir, RuntimeLogStore.META_FILE).takeIf { it.isFile } ?: return dir.lastModified()
        return runCatching { JSONObject(meta.readText(Charsets.UTF_8)).optLong("started_at_ms", dir.lastModified()) }
            .getOrDefault(dir.lastModified())
    }
}

/** 把运行期观察/决策/回执接入端侧文件留存。 */
internal class RuntimeLogSinkAdapter(
    private val store: RuntimeLogStore,
    private val config: () -> AgentConfig,
) : RuntimeLogSink {
    private var taskModel: String = ""
    private var taskBaseUrl: String = ""

    override fun start(goal: String, startedAtMs: Long): String {
        val profile = config().activeVlmProfile()
        taskModel = profile?.model.orEmpty()
        taskBaseUrl = profile?.baseUrl.orEmpty()
        return store.beginTask(
            goal = goal,
            model = taskModel,
            baseUrl = taskBaseUrl,
            startedAtMs = startedAtMs,
        )
    }

    override fun step(
        taskId: String,
        step: Int,
        frame: AgentFrame,
        observation: ObservationView,
        decision: Decision,
        previous: RuntimeStepSnapshot?,
        tools: Set<HarnessTool>,
    ) {
        store.appendStep(
            taskId = taskId,
            step = step,
            frame = frame,
            observation = observation,
            decision = decision,
            previous = previous,
            tools = tools,
            model = taskModel,
            baseUrl = taskBaseUrl,
        )
    }

    override fun blocked(
        taskId: String,
        step: Int,
        kind: String,
        reason: String,
        snapshot: UiSnapshot?,
        frame: AgentFrame?,
    ) {
        store.appendBlocked(taskId, step, kind, reason, snapshot, frame)
    }

    override fun finish(taskId: String, result: RunResult, finalSnapshot: RuntimeStepSnapshot, endedAtMs: Long) {
        store.finishTask(taskId, result, finalSnapshot, endedAtMs)
    }

    override fun fail(taskId: String, error: Throwable, finalSnapshot: RuntimeStepSnapshot, endedAtMs: Long) {
        store.failTask(taskId, error, finalSnapshot, endedAtMs)
    }
}
