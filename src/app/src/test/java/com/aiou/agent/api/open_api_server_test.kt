package com.aiou.agent.api

import com.aiou.agent.agent.AgentAction
import com.aiou.agent.agent.AgentConfig
import com.aiou.agent.agent.ExecutionResult
import com.aiou.agent.agent.RuntimeLogReader
import com.aiou.agent.agent.RuntimeLogTask
import com.aiou.agent.agent.RuntimeLogTaskMeta
import com.aiou.agent.agent.RuntimeLogTaskSummary
import com.aiou.agent.agent.RuntimeLogUsage
import com.aiou.agent.agent.VlmProbeOutcome
import com.aiou.agent.agent.VlmProbeStatus
import com.aiou.agent.agent.VlmProfile
import com.aiou.agent.agent.testAgentConfig
import java.io.File
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketAddress
import java.net.SocketException
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class OpenApiServerTest {
    private class FakeRuntime : OpenApiRuntime {
        var busy = false
        var onFinished: ((ApiTaskResult) -> Unit)? = null
        var onFollowUp: ((ApiTaskResult) -> Unit)? = null
        var nextStartAccepted = true
        var atomicCalls = 0
        var stops = 0
        var saved: AgentConfig? = null
        var historyCleared = false
        var logsCleared = false
        var observationCalls = 0
        var lastObservationIncludeScreenshot = false
        var unpairCalls = 0
        var disconnectCalls = 0
        var firmwareUpgradeCalls = 0
        var speakCalls = 0
        var executeStarted: CountDownLatch? = null
        var executeGate: CountDownLatch? = null
        val localTasks = mutableListOf<JSONObject>()
        val actions = mutableListOf<AgentAction>()
        val logReader = FakeLogReader()

        override fun isExecutionBusy(): Boolean = busy

        override fun startTask(goal: String, onFinished: (ApiTaskResult) -> Unit): Boolean {
            if (!nextStartAccepted) return false
            this.onFinished = onFinished
            busy = true
            return true
        }

        override fun submitFollowUp(answer: String, onFinished: (ApiTaskResult) -> Unit): Boolean {
            this.onFollowUp = onFinished
            busy = true
            return true
        }

        override fun stopAll(): Long {
            stops++
            busy = false
            return 12L
        }

        override fun observation(includeScreenshot: Boolean): JSONObject {
            observationCalls++
            lastObservationIncludeScreenshot = includeScreenshot
            return JSONObject()
                .put("ok", true)
                .put("foreground_package", "com.aiou.testapp")
                .put("locked", false)
                .put("secure_frame", false)
                .put("password_field", false)
                .put("elements", "@1 可点:提交(500,900)")
                .put("element_count", 1)
                .put("screenshot_base64", if (includeScreenshot) "ZmFrZQ==" else JSONObject.NULL)
                .put("width", 1080)
                .put("height", 2400)
        }

        override fun execute(action: AgentAction): ExecutionResult {
            atomicCalls++
            actions += action
            executeStarted?.countDown()
            executeGate?.await(5, TimeUnit.SECONDS)
            return ExecutionResult(true, "已执行")
        }

        override fun peripheralJson(): JSONObject = JSONObject().put("connected", true).put("mode", "usb_abs")
        override fun connectPeripheral(token: String?): Boolean = true
        override fun disconnectPeripheral(): Boolean = run { disconnectCalls++; true }
        override fun unpairPeripheral(): Boolean = run { unpairCalls++; true }
        override fun upgradePeripheralFirmware(token: String?): Boolean = run { firmwareUpgradeCalls++; true }

        override fun wakeWordsJson(): JSONObject = JSONObject()
            .put("active_wake_word", "hi")
            .put("wake_words", JSONArray(listOf("hi")))

        override fun selectWakeWord(wordId: String): Boolean = true
        override fun speak(text: String): Boolean = run { speakCalls++; true }
        override fun triggerListen(): Boolean = true

        override fun historyJson(): JSONArray = JSONArray().apply {
            localTasks.forEach { put(it) }
        }

        override fun clearHistory() { historyCleared = true }

        override fun currentConfig(): AgentConfig =
            saved ?: testAgentConfig().copy(apiEnabled = true, apiToken = "x".repeat(43))

        override fun saveConfig(config: AgentConfig): Boolean {
            saved = config
            return true
        }

        override fun probeVlm(profile: VlmProfile): VlmProbeOutcome =
            VlmProbeOutcome(VlmProbeStatus.PASSED, "通过")

        override fun runtimeLogReader(): RuntimeLogReader = logReader

        override fun clearRuntimeLogs() { logsCleared = true }

        fun finish(status: String = "finished", reply: String = "完成") {
            busy = false
            onFinished?.invoke(ApiTaskResult(status, 2, reply, runtimeLogId = "log-1"))
        }
    }

    private class FakeLogReader : RuntimeLogReader {
        var readTaskCalls = 0
        var readTaskMetaCalls = 0
        var readScreenshotCalls = 0

        private val summary = RuntimeLogTaskSummary("log-1", "目标", "finished", "m", 1, 2, 1, 10)

        override fun listTasks(): List<RuntimeLogTaskSummary> = listOf(summary)

        override fun readTask(taskId: String): RuntimeLogTask? {
            readTaskCalls++
            return if (taskId == "log-1") {
                RuntimeLogTask(summary, "{\"kind\":\"step\"}\n", mapOf(1 to byteArrayOf(1, 2, 3)))
            } else {
                null
            }
        }

        override fun readTaskMeta(taskId: String): RuntimeLogTaskMeta? {
            readTaskMetaCalls++
            return if (taskId == "log-1") {
                RuntimeLogTaskMeta(summary, "{\"kind\":\"step\"}\n", listOf(1))
            } else {
                null
            }
        }

        override fun readScreenshot(taskId: String, step: Int): ByteArray? {
            readScreenshotCalls++
            return if (taskId == "log-1" && step == 1) byteArrayOf(1, 2, 3) else null
        }

        override fun usage(): RuntimeLogUsage = RuntimeLogUsage(10, 100)
    }

    private var server: OpenApiHttpServer? = null
    private var manager: OpenApiServerManager? = null
    private var auditRoot: File? = null

    @After
    fun tearDown() {
        server?.stop()
        manager?.stop()
        auditRoot?.deleteRecursively()
    }

    private fun freePort(): Int = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { it.localPort }

    private fun startServer(
        runtime: FakeRuntime = FakeRuntime(),
        token: String = "t".repeat(43),
        maxBodyBytes: Int = OpenApiHttpServer.DEFAULT_MAX_BODY_BYTES,
        maxWorkers: Int = OpenApiHttpServer.DEFAULT_MAX_WORKERS,
        maxQueuedConnections: Int = OpenApiHttpServer.DEFAULT_MAX_QUEUED_CONNECTIONS,
    ): Pair<Int, OpenApiHttpServer> {
        auditRoot = File.createTempFile("aiou-api-audit", "").let { file ->
            file.delete()
            File(file.parentFile, file.name + "-dir")
        }
        val controller = OpenApiController(runtime)
        val created = OpenApiHttpServer(
            controller = controller,
            tokenProvider = { token },
            auditLog = ApiAuditLog(auditRoot),
            rateLimiter = ApiRateLimiter(maxRequests = 1_000),
            maxBodyBytes = maxBodyBytes,
            maxWorkers = maxWorkers,
            maxQueuedConnections = maxQueuedConnections,
        )
        val port = freePort()
        assertTrue(created.start(port, "127.0.0.1"))
        server = created
        return port to created
    }

    private fun request(
        port: Int,
        method: String,
        path: String,
        body: String? = null,
        token: String? = "t".repeat(43),
    ): Triple<Int, String, String> {
        val connection = URL("http://127.0.0.1:$port$path").openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 2_000
        connection.readTimeout = 3_000
        if (token != null) connection.setRequestProperty("Authorization", "Bearer $token")
        if (body != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            val bytes = body.toByteArray(Charsets.UTF_8)
            connection.setFixedLengthStreamingMode(bytes.size)
            connection.outputStream.use { it.write(bytes) }
        }
        val status = connection.responseCode
        val stream = if (status >= 400) connection.errorStream else connection.inputStream
        val text = stream?.readBytes()?.toString(Charsets.UTF_8).orEmpty()
        val contentType = connection.getHeaderField("Content-Type").orEmpty()
        connection.disconnect()
        return Triple(status, text, contentType)
    }

    @Test
    fun `missing wrong and reset tokens are rejected while the active token works`() {
        val (port, _) = startServer()
        assertEquals(401, request(port, "GET", "/v1/health", token = null).first)
        assertEquals(401, request(port, "GET", "/v1/health", token = "bad").first)
        val ok = request(port, "GET", "/v1/health")
        assertEquals(200, ok.first)
        assertTrue(ok.second.contains("aiou-open-api"))
    }

    @Test
    fun `disabled manager never listens and enabling binds then frees the port`() {
        val port = freePort()
        val runtime = FakeRuntime()
        val controller = OpenApiController(runtime)
        manager = OpenApiServerManager()
        auditRoot = File.createTempFile("aiou-api-manager", "").also { it.delete(); it.mkdirs() }
        assertTrue(manager!!.apply(false, port, "t".repeat(43), controller, auditRoot))
        assertFalse(manager!!.isRunning())
        val refused = runCatching {
            Socket().use { it.connect(java.net.InetSocketAddress("127.0.0.1", port), 200) }
        }.isFailure
        assertTrue(refused)

        assertTrue(manager!!.apply(true, port, "t".repeat(43), controller, auditRoot))
        assertTrue(manager!!.isRunning())
        assertEquals(200, request(port, "GET", "/v1/health").first)
        manager!!.stop()
        assertFalse(manager!!.isRunning())
        val freed = runCatching {
            Socket().use { it.connect(java.net.InetSocketAddress("127.0.0.1", port), 200) }
        }.isFailure
        assertTrue(freed)
    }

    @Test
    fun `full task lifecycle exposes status notebook reply stop and runtime log linkage`() {
        val runtime = FakeRuntime()
        val (port, _) = startServer(runtime)
        val created = request(port, "POST", "/v1/tasks", """{"goal":"打开表单并提交"}""")
        assertEquals(202, created.first)
        val taskId = JSONObject(created.second).getString("task_id")
        assertTrue(JSONObject(created.second).getString("status") == "running")

        val conflict = request(port, "POST", "/v1/actions/tap", """{"x":10,"y":20}""")
        assertEquals(409, conflict.first)
        assertEquals(200, request(port, "GET", "/v1/tasks/$taskId").first)

        runtime.finish("ask_user", "请确认城市")
        val asking = JSONObject(request(port, "GET", "/v1/tasks/$taskId").second)
        assertEquals("ask_user", asking.getString("status"))
        assertEquals("请确认城市", asking.getString("pending_question"))

        val replied = request(port, "POST", "/v1/tasks/$taskId/reply", """{"answer":"北京"}""")
        assertEquals(202, replied.first)
        runtime.onFollowUp!!.invoke(ApiTaskResult("finished", 3, "已提交", notes = listOf("城市=北京"), runtimeLogId = "log-1"))
        val finished = JSONObject(request(port, "GET", "/v1/tasks/$taskId").second)
        assertEquals("finished", finished.getString("status"))
        assertEquals("已提交", finished.getString("reply"))
        assertEquals("log-1", finished.getString("runtime_log_id"))
        assertEquals("城市=北京", finished.getJSONArray("notes").getString(0))

        val logs = request(port, "GET", "/v1/runtime-logs")
        assertEquals(200, logs.first)
        assertTrue(logs.second.contains("log-1"))
        val steps = request(port, "GET", "/v1/runtime-logs/log-1")
        assertTrue(steps.second.contains("steps.jsonl") || steps.second.contains("kind"))
        val jpeg = request(port, "GET", "/v1/runtime-logs/log-1/screenshots/1")
        assertEquals(200, jpeg.first)
        assertEquals("image/jpeg", jpeg.third)
        assertEquals(3, jpeg.second.length)
    }

    @Test
    fun `stop is exempt from the execution lock and immediately releases it`() {
        val runtime = FakeRuntime()
        val (port, _) = startServer(runtime)
        val taskId = JSONObject(
            request(port, "POST", "/v1/tasks", """{"goal":"长任务"}""").second,
        ).getString("task_id")
        assertEquals(409, request(port, "POST", "/v1/actions/tap", """{"x":1,"y":1}""").first)
        assertEquals(200, request(port, "GET", "/v1/tasks/$taskId").first)
        assertEquals(200, request(port, "POST", "/v1/tasks/$taskId/stop").first)
        assertEquals("stopped", JSONObject(request(port, "GET", "/v1/tasks/$taskId").second).getString("status"))
        assertEquals(200, request(port, "POST", "/v1/actions/back").first)
        assertEquals(1, runtime.stops)
    }

    @Test
    fun `atomic routes cover tap long press swipe type key launch back and home`() {
        val runtime = FakeRuntime()
        val (port, _) = startServer(runtime)
        assertEquals(200, request(port, "POST", "/v1/actions/tap", """{"x":10,"y":20}""").first)
        assertEquals(200, request(port, "POST", "/v1/actions/long_press", """{"x":10,"y":20,"duration_ms":800}""").first)
        assertEquals(200, request(port, "POST", "/v1/actions/swipe", """{"direction":"up","magnitude":"short"}""").first)
        assertEquals(200, request(port, "POST", "/v1/actions/type", """{"text":"hello","clear_first":true,"submit":true,"x":500,"y":600}""").first)
        assertEquals(200, request(port, "POST", "/v1/actions/key", """{"combo":"enter"}""").first)
        assertEquals(200, request(port, "POST", "/v1/actions/launch", """{"package":"com.aiou.testapp"}""").first)
        assertEquals(200, request(port, "POST", "/v1/actions/back").first)
        assertEquals(200, request(port, "POST", "/v1/actions/home").first)
        assertEquals(8, runtime.atomicCalls)
        assertTrue(runtime.actions[3] is AgentAction.Type)
        val typed = runtime.actions[3] as AgentAction.Type
        assertEquals(500, typed.resolvedTargetX)
        assertEquals(true, typed.clearFirst)
        assertEquals(true, typed.submit)
    }

    @Test
    fun `app self management endpoints dispatch settings profiles history speech and connection`() {
        val runtime = FakeRuntime()
        val (port, _) = startServer(runtime)
        assertEquals(200, request(port, "GET", "/v1/peripheral").first)
        assertEquals(200, request(port, "POST", "/v1/peripheral/connect", """{"token":"hid"}""").first)
        assertEquals(202, request(port, "POST", "/v1/peripheral/firmware-upgrade", """{"token":"hid"}""").first)
        assertEquals(1, runtime.firmwareUpgradeCalls)
        runtime.busy = true
        assertEquals(409, request(port, "POST", "/v1/peripheral/firmware-upgrade", """{"token":"hid"}""").first)
        runtime.busy = false
        assertEquals(200, request(port, "GET", "/v1/wake-words").first)
        assertEquals(200, request(port, "POST", "/v1/wake-words/select", """{"word_id":"hi"}""").first)
        assertEquals(200, request(port, "POST", "/v1/speech", """{"text":"你好"}""").first)
        assertEquals(200, request(port, "POST", "/v1/voice/listen").first)
        assertEquals(200, request(port, "DELETE", "/v1/history").first)
        assertTrue(runtime.historyCleared)

        val settings = request(port, "GET", "/v1/settings")
        assertEquals(200, settings.first)
        assertFalse(settings.second.contains("api_token\""))
        val patched = request(
            port,
            "POST",
            "/v1/settings",
            """{"scope_mode":"DEV_TEST","announce_steps":true,"max_steps":12}""",
        )
        assertEquals(200, patched.first)
        assertEquals(12, runtime.saved!!.maxSteps)
        assertEquals(true, runtime.saved!!.announceSteps)

        val profiles = request(port, "GET", "/v1/vlm-profiles")
        assertEquals(200, profiles.first)
        assertTrue(profiles.second.contains("active_profile_id"))
        val created = request(
            port,
            "POST",
            "/v1/vlm-profiles",
            """{"display_name":"p","base_url":"https://vlm.example.com","api_key":"k","model":"m"}""",
        )
        assertEquals(200, created.first)
        assertTrue(created.second.contains("\"id\""))
        assertEquals(200, request(port, "POST", "/v1/vlm-profiles/${runtime.saved!!.vlmProfiles.last().id}/probe").first)
        val profileId = runtime.saved!!.vlmProfiles.last().id
        assertEquals(200, request(port, "DELETE", "/v1/vlm-profiles/$profileId").first)
        assertTrue(runtime.saved!!.vlmProfiles.none { it.id == profileId })
    }

    @Test
    fun `oversized body is rejected and audit log never records the bearer token or body`() {
        val runtime = FakeRuntime()
        val token = "secret-token-" + "x".repeat(44)
        val (port, _) = startServer(runtime, token = token, maxBodyBytes = 64)
        val response = request(port, "POST", "/v1/tasks", """{"goal":"${"a".repeat(200)}"}""", token = token)
        assertEquals(413, response.first)
        val auditFile = File(auditRoot, ApiAuditLog.FILE_NAME)
        val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(3)
        while (!auditFile.isFile && System.nanoTime() < deadline) Thread.sleep(10)
        val audit = auditFile.readText(Charsets.UTF_8)
        assertTrue(audit.contains("\"status\":413"))
        assertFalse(audit.contains(token))
        assertFalse(audit.contains("aaaa"))
        assertTrue(audit.contains("tasks"))
    }

    @Test
    fun `rate limiter rejects excess requests within the window`() {
        var now = 0L
        val limiter = ApiRateLimiter(maxRequests = 2, windowMs = 1_000, clock = { now })
        assertTrue(limiter.allow("a"))
        assertTrue(limiter.allow("a"))
        assertFalse(limiter.allow("a"))
        assertTrue(limiter.allow("b"))
        now = 1_001
        assertTrue(limiter.allow("a"))
    }

    @Test
    fun `runtime log detail lists screenshot steps without reading jpeg bytes`() {
        val runtime = FakeRuntime()
        val (port, _) = startServer(runtime)
        val detail = request(port, "GET", "/v1/runtime-logs/log-1")
        assertEquals(200, detail.first)
        val body = JSONObject(detail.second)
        assertEquals(1, body.getJSONArray("screenshot_steps").length())
        assertEquals(1, body.getJSONArray("screenshot_steps").getInt(0))
        assertEquals("{\"kind\":\"step\"}\n", body.getString("steps_jsonl"))
        assertEquals(0, runtime.logReader.readTaskCalls)
        assertEquals(1, runtime.logReader.readTaskMetaCalls)

        assertEquals(404, request(port, "GET", "/v1/runtime-logs/missing").first)
    }

    @Test
    fun `observation endpoint returns elements and only embeds screenshots when requested`() {
        val runtime = FakeRuntime()
        val (port, _) = startServer(runtime)

        val plain = request(port, "GET", "/v1/observation")
        assertEquals(200, plain.first)
        val plainBody = JSONObject(plain.second)
        assertTrue(plainBody.getString("elements").contains("提交"))
        assertEquals(1080, plainBody.getInt("width"))
        assertTrue(plainBody.isNull("screenshot_base64"))
        assertFalse(runtime.lastObservationIncludeScreenshot)

        val shot = request(port, "GET", "/v1/observation?include_screenshot=true")
        assertEquals(200, shot.first)
        assertEquals("ZmFrZQ==", JSONObject(shot.second).getString("screenshot_base64"))
        assertTrue(runtime.lastObservationIncludeScreenshot)

        val explicitOff = request(port, "GET", "/v1/observation?include_screenshot=false")
        assertTrue(JSONObject(explicitOff.second).isNull("screenshot_base64"))
        assertEquals(3, runtime.observationCalls)
        assertEquals(405, request(port, "POST", "/v1/observation", "{}").first)
    }

    @Test
    fun `activate endpoint switches the persisted active profile and rejects unknown ids`() {
        val runtime = FakeRuntime()
        val (port, _) = startServer(runtime)
        val created = request(
            port,
            "POST",
            "/v1/vlm-profiles",
            """{"display_name":"p","base_url":"https://vlm.example.com","api_key":"k","model":"m"}""",
        )
        assertEquals(200, created.first)
        val profileId = runtime.saved!!.vlmProfiles.last().id

        val activated = request(port, "POST", "/v1/vlm-profiles/$profileId/activate")
        assertEquals(200, activated.first)
        assertEquals(profileId, JSONObject(activated.second).getString("active_profile_id"))
        assertEquals(profileId, runtime.saved!!.activeVlmProfileId)

        assertEquals(404, request(port, "POST", "/v1/vlm-profiles/unknown/activate").first)
    }

    @Test
    fun `peripheral unpair and disconnect dispatch the dedicated runtime calls`() {
        val runtime = FakeRuntime()
        val (port, _) = startServer(runtime)
        val unpair = request(port, "POST", "/v1/peripheral/unpair")
        assertEquals(200, unpair.first)
        assertTrue(JSONObject(unpair.second).getBoolean("ok"))
        assertEquals(1, runtime.unpairCalls)
        assertEquals(200, request(port, "POST", "/v1/peripheral/disconnect").first)
        assertEquals(1, runtime.disconnectCalls)
    }

    @Test
    fun `history query returns retained task entries over http`() {
        val runtime = FakeRuntime()
        runtime.localTasks += JSONObject()
            .put("task_id", "local-1")
            .put("goal", "查看历史")
            .put("status", "finished")
        val (port, _) = startServer(runtime)
        val history = request(port, "GET", "/v1/history")
        assertEquals(200, history.first)
        val tasks = JSONObject(history.second).getJSONArray("tasks")
        assertEquals(1, tasks.length())
        assertEquals("local-1", tasks.getJSONObject(0).getString("task_id"))
        assertEquals("查看历史", tasks.getJSONObject(0).getString("goal"))
    }

    @Test
    fun `global stop endpoint stops every running task and releases the gate`() {
        val runtime = FakeRuntime()
        val (port, _) = startServer(runtime)
        val taskId = JSONObject(
            request(port, "POST", "/v1/tasks", """{"goal":"长任务"}""").second,
        ).getString("task_id")
        val stopped = request(port, "POST", "/v1/tasks/stop")
        assertEquals(200, stopped.first)
        val body = JSONObject(stopped.second)
        assertTrue(body.getBoolean("stopped"))
        assertEquals(12L, body.getLong("elapsed_ms"))
        assertEquals("stopped", JSONObject(request(port, "GET", "/v1/tasks/$taskId").second).getString("status"))
        assertEquals(1, runtime.stops)
        assertEquals(200, request(port, "POST", "/v1/actions/back").first)
    }

    @Test
    fun `busy execution rejects new tasks and follow up replies with conflict`() {
        val runtime = FakeRuntime()
        val (port, _) = startServer(runtime)
        val taskId = JSONObject(
            request(port, "POST", "/v1/tasks", """{"goal":"等待追问"}""").second,
        ).getString("task_id")

        assertEquals(409, request(port, "POST", "/v1/tasks", """{"goal":"第二个任务"}""").first)

        runtime.finish("ask_user", "请确认城市")
        // 端侧仍有原子操作占用：追问回复不得抢占执行锁。
        runtime.busy = true
        assertEquals(409, request(port, "POST", "/v1/tasks/$taskId/reply", """{"answer":"北京"}""").first)

        runtime.busy = false
        assertEquals(202, request(port, "POST", "/v1/tasks/$taskId/reply", """{"answer":"北京"}""").first)
    }

    @Test
    fun `atomic occupancy rejects tasks and other atomics while read only endpoints stay available`() {
        val runtime = FakeRuntime()
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        runtime.executeStarted = started
        runtime.executeGate = release
        val (port, _) = startServer(runtime)
        val executor = Executors.newSingleThreadExecutor()
        try {
            val inFlight = executor.submit<Triple<Int, String, String>> {
                request(port, "POST", "/v1/actions/tap", """{"x":10,"y":20}""")
            }
            assertTrue("原子操作应开始执行", started.await(5, TimeUnit.SECONDS))

            assertEquals(409, request(port, "POST", "/v1/tasks", """{"goal":"并发任务"}""").first)
            assertEquals(409, request(port, "POST", "/v1/actions/back").first)

            assertEquals(200, request(port, "GET", "/v1/settings").first)
            assertEquals(200, request(port, "GET", "/v1/history").first)
            assertEquals(200, request(port, "GET", "/v1/runtime-logs").first)
            assertEquals(200, request(port, "GET", "/v1/runtime-logs/log-1").first)
            assertEquals(200, request(port, "GET", "/v1/runtime-logs/log-1/screenshots/1").first)
            val health = request(port, "GET", "/v1/health")
            assertEquals(200, health.first)
            assertTrue(JSONObject(health.second).getBoolean("busy"))

            release.countDown()
            assertEquals(200, inFlight.get(5, TimeUnit.SECONDS).first)
            assertEquals(1, runtime.atomicCalls)
        } finally {
            release.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun `concurrent atomic requests accept exactly one execution`() {
        val runtime = FakeRuntime()
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        runtime.executeStarted = started
        runtime.executeGate = release
        val (port, _) = startServer(runtime)
        val executor = Executors.newFixedThreadPool(2)
        try {
            val go = CountDownLatch(1)
            val futures = (1..2).map {
                executor.submit<Triple<Int, String, String>> {
                    go.await(5, TimeUnit.SECONDS)
                    request(port, "POST", "/v1/actions/tap", """{"x":10,"y":20}""")
                }
            }
            go.countDown()
            assertTrue("应有一个原子操作进入执行", started.await(5, TimeUnit.SECONDS))
            assertEquals(409, request(port, "POST", "/v1/actions/long_press", """{"x":1,"y":1}""").first)
            release.countDown()
            val statuses = futures.map { it.get(5, TimeUnit.SECONDS).first }.sorted()
            assertEquals(listOf(200, 409), statuses)
            assertEquals(1, runtime.atomicCalls)
        } finally {
            release.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun `failed atomic acquire never releases the in flight atomic latch`() {
        val runtime = FakeRuntime()
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        runtime.executeStarted = started
        runtime.executeGate = release
        val (port, _) = startServer(runtime)
        val executor = Executors.newSingleThreadExecutor()
        try {
            val inFlight = executor.submit<Triple<Int, String, String>> {
                request(port, "POST", "/v1/actions/tap", """{"x":10,"y":20}""")
            }
            assertTrue(started.await(5, TimeUnit.SECONDS))
            // 第二个原子操作 tryAcquire 失败；它绝不能顺手释放第一个持有者的门闩。
            assertEquals(409, request(port, "POST", "/v1/actions/back").first)
            assertEquals(409, request(port, "POST", "/v1/tasks", """{"goal":"抢占"}""").first)
            release.countDown()
            assertEquals(200, inFlight.get(5, TimeUnit.SECONDS).first)
        } finally {
            release.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun `overloaded server rejects excess connections instead of queueing them unbounded`() {
        val runtime = FakeRuntime()
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        runtime.executeStarted = started
        runtime.executeGate = release
        val (port, created) = startServer(runtime, maxWorkers = 1, maxQueuedConnections = 0)
        val executor = Executors.newSingleThreadExecutor()
        try {
            val inFlight = executor.submit<Triple<Int, String, String>> {
                request(port, "POST", "/v1/actions/tap", """{"x":10,"y":20}""")
            }
            assertTrue(started.await(5, TimeUnit.SECONDS))
            val rejected = request(port, "GET", "/v1/health")
            assertEquals(503, rejected.first)
            assertTrue(created.rejectedConnections >= 1)
            release.countDown()
            assertEquals(200, inFlight.get(5, TimeUnit.SECONDS).first)
        } finally {
            release.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun `idle listener survives repeated accept timeouts and keeps serving`() {
        val (port, created) = startServer()
        Thread.sleep(3_200L)
        assertTrue("空闲超过 accept 超时必须继续监听", created.isRunning())
        assertEquals(200, request(port, "GET", "/v1/health").first)
        assertTrue(created.boundPort > 0)
    }

    @Test
    fun `accept failure stops advertising a running listener`() {
        auditRoot = File.createTempFile("aiou-api-accept", "").let { file ->
            file.delete()
            File(file.parentFile, file.name + "-dir")
        }
        val controller = OpenApiController(FakeRuntime())
        val created = OpenApiHttpServer(
            controller = controller,
            tokenProvider = { "t".repeat(43) },
            auditLog = ApiAuditLog(auditRoot),
            rateLimiter = ApiRateLimiter(maxRequests = 1_000),
            serverSocketProvider = { FailingAcceptServerSocket() },
        )
        server = created
        assertTrue(created.start(freePort(), "127.0.0.1"))
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3)
        while (created.isRunning() && System.nanoTime() < deadline) Thread.sleep(10)
        assertFalse("accept 持续失败后不得继续对外宣称监听中", created.isRunning())
        assertEquals(0, created.boundPort)
    }

    @Test
    fun `vlm profile responses never echo the stored api key in clear`() {
        val runtime = FakeRuntime()
        val (port, _) = startServer(runtime)
        val created = request(
            port,
            "POST",
            "/v1/vlm-profiles",
            """{"display_name":"p","base_url":"https://vlm.example.com","api_key":"plain-secret-key","model":"m"}""",
        )
        assertEquals(200, created.first)
        assertFalse(created.second.contains("plain-secret-key"))
        assertTrue(JSONObject(created.second).getJSONObject("profile").getBoolean("api_key_configured"))

        val listed = request(port, "GET", "/v1/vlm-profiles")
        assertEquals(200, listed.first)
        assertFalse(listed.second.contains("plain-secret-key"))
        val profile = JSONObject(listed.second).getJSONArray("profiles").getJSONObject(0)
        assertTrue(profile.getBoolean("api_key_configured"))
        assertFalse(profile.has("api_key"))
    }

    private class FailingAcceptServerSocket : ServerSocket() {
        override fun bind(endpoint: SocketAddress?, backlog: Int) = Unit
        override fun accept(): Socket = throw SocketException("accept failure simulation")
    }
}
