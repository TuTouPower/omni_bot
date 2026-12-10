package com.aiou.agent.api

import com.aiou.agent.agent.AgentAction
import com.aiou.agent.agent.AgentConfig
import com.aiou.agent.agent.AgentPackages
import com.aiou.agent.agent.AgentScopeMode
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
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** t0147 基础能力面：逐路由参数/方法/互斥/围栏与二进制截图、设置热更、备份往返。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class ApiFullSurfaceTest {
    private class SurfaceRuntime : OpenApiRuntime {
        var busy = false
        var config = testAgentConfig().copy(apiEnabled = true, apiPort = 8765)
        var screenshot: ApiScreenshot = ApiScreenshot.Jpeg(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1), 1080, 2400)
        var lastShotShortSide = -1
        var lastShotQuality = -1
        var element: ApiElementResolution =
            ApiElementResolution.Resolved(AgentAction.Tap(120, 340), "@3", "搜索", "suffix")
        var lastSignature: String? = null
        var openUrl = ApiOpenUrlResult(ok = true, foregroundPackage = "com.aiou.testapp")
        var clipboard: String? = "旧内容"
        val clipboardWrites = mutableListOf<String>()
        val memory = linkedMapOf<String, String>()
        var backupExport: String? = "{\"format\":\"aiou-agent-backup-v1\"}"
        var importResult = ApiBackupImportResult.OK
        val imported = mutableListOf<String>()
        var clearLogs = 0
        var transcript = ApiVoiceTranscript()
        var listen = ApiVoiceTranscript(text = "打开设置", final = true, atMs = 7L)
        var lastListenTimeout = 0L
        var pointer = "auto"
        var theme = "system"
        var voiceApplied = 0
        var listenerSyncs = 0
        val executed = mutableListOf<AgentAction>()
        var throwOnExecute = false
        var executeResult: ExecutionResult? = null

        override fun isExecutionBusy(): Boolean = busy
        override fun startTask(goal: String, onFinished: (ApiTaskResult) -> Unit): Boolean = true
        override fun submitFollowUp(answer: String, onFinished: (ApiTaskResult) -> Unit): Boolean = true
        override fun stopAll(): Long = 0L
        override fun observation(includeScreenshot: Boolean): JSONObject = JSONObject().put("ok", true)

        override fun execute(action: AgentAction): ExecutionResult {
            if (throwOnExecute) throw IllegalStateException("boom")
            executed += action
            return executeResult ?: ExecutionResult(true, "")
        }

        override fun peripheralJson(): JSONObject = JSONObject().put("connected", false)
        override fun connectPeripheral(token: String?): Boolean = true
        override fun disconnectPeripheral(): Boolean = true
        override fun unpairPeripheral(): Boolean = true
        override fun upgradePeripheralFirmware(token: String?): Boolean = true
        override fun wakeWordsJson(): JSONObject = JSONObject()
        override fun selectWakeWord(wordId: String): Boolean = true
        override fun speak(text: String): Boolean = true
        override fun triggerListen(): Boolean = true
        override fun historyJson(): JSONArray = JSONArray()
        override fun clearHistory() = Unit
        override fun currentConfig(): AgentConfig = config
        override fun saveConfig(config: AgentConfig): Boolean {
            this.config = config
            return true
        }

        override fun updateConfig(transform: (AgentConfig) -> AgentConfig?): AgentConfig? {
            val updated = transform(config) ?: return null
            config = updated
            return updated
        }

        override fun deviceJson(): JSONObject = JSONObject()
            .put(OpenApiController.DEVICE_ID, "dev-1")
            .put(OpenApiController.DEVICE_NAME, "手机A")
            .put(OpenApiController.DEVICE_GROUP, "A")
            .put(OpenApiController.DEVICE_EDITION, "standalone")
            .put("model", "Meizu 20")
            .put("android_version", "13")
            .put("screen_width", 1080)
            .put("screen_height", 2400)
            .put("battery_percent", 77)
            .put("charging", false)

        override fun saveDeviceIdentity(transform: (AgentConfig) -> AgentConfig?): AgentConfig? =
            transform(config)
        override fun probeVlm(profile: VlmProfile): VlmProbeOutcome =
            VlmProbeOutcome(VlmProbeStatus.PASSED, "")
        override fun runtimeLogReader(): RuntimeLogReader = EmptyReader

        override fun captureScreenshot(maxShortSide: Int, quality: Int): ApiScreenshot {
            lastShotShortSide = maxShortSide
            lastShotQuality = quality
            return screenshot
        }

        override fun installedApps(query: String): List<Pair<String, String>> = ApiApps.byScope(
            listOf(
                "com.aiou.testapp" to "测试应用",
                "com.android.settings" to "设置",
                "com.tencent.mm" to "微信",
            ).filter { query.isEmpty() || it.first.contains(query) || it.second.contains(query) },
        ) { pkg -> AgentPackages.isPackageAllowed(pkg, config.scopeMode) }

        override fun readinessJson(): JSONObject = JSONObject()
            .put("ok", true)
            .put("edition", "standalone")
            .put("vlm_applicable", true)
            .put("all_ready", true)

        override fun auditEntries(limit: Int): JSONArray = JSONArray().apply {
            put(JSONObject().put("path", "/v1/health").put("status", 200))
        }

        override fun resolveElement(target: String, signature: String?): ApiElementResolution {
            lastSignature = signature
            return element
        }

        override fun openUrl(uri: String): ApiOpenUrlResult = openUrl
        override fun clipboardRead(): String? = clipboard
        override fun clipboardWrite(text: String): Boolean {
            clipboardWrites += text
            clipboard = text
            return true
        }

        override fun memoryJson(): JSONObject = JSONObject().apply {
            memory.forEach { (k, v) -> put(k, v) }
        }

        override fun putMemory(key: String, value: String): Boolean {
            if (key !in memory && memory.size >= ApiMemoryPolicy.MAX_ENTRIES) return false
            memory[key] = value
            return true
        }

        override fun deleteMemory(key: String): Boolean = memory.remove(key) != null
        override fun exportBackup(passphrase: String): String? = backupExport

        override fun importBackup(backup: String, passphrase: String): ApiBackupImportResult {
            imported += backup
            return importResult
        }

        override fun clearRuntimeLogs(): Boolean {
            clearLogs++
            return true
        }

        override fun voiceTranscript(): ApiVoiceTranscript = transcript
        override fun listenForTranscript(timeoutMs: Long): ApiVoiceTranscript {
            lastListenTimeout = timeoutMs
            return listen
        }

        override fun pointerPolicy(): String = pointer
        override fun replacePointerPolicy(value: String): String? {
            val previous = pointer
            pointer = value
            return previous
        }

        override fun themeMode(): String = theme
        override fun replaceThemeMode(value: String): String? {
            val previous = theme
            theme = value
            return previous
        }

        override fun applyVoiceSourceMode() {
            voiceApplied++
        }

        override fun syncApiListener(expected: AgentConfig, reservedSocket: ServerSocket?) {
            reservedSocket?.close()
            listenerSyncs++
        }
    }

    private object EmptyReader : RuntimeLogReader {
        override fun listTasks(): List<RuntimeLogTaskSummary> = emptyList()
        override fun readTask(taskId: String): RuntimeLogTask? = null
        override fun readTaskMeta(taskId: String): RuntimeLogTaskMeta? = null
        override fun readScreenshot(taskId: String, step: Int): ByteArray? = null
        override fun usage(): RuntimeLogUsage = RuntimeLogUsage(0, 100)
    }

    private var server: OpenApiHttpServer? = null
    private var auditRoot: File? = null

    @After
    fun tearDown() {
        server?.stop()
        auditRoot?.deleteRecursively()
    }

    private fun request(method: String, path: String, body: String = "", query: Map<String, String> = emptyMap()) =
        ApiHttpRequest(
            method = method,
            path = path,
            query = query,
            headers = emptyMap(),
            body = body.toByteArray(),
            remoteAddress = "192.168.1.30",
        )

    private fun controller(
        runtime: SurfaceRuntime,
        edition: ApiEdition = ApiEdition.STANDALONE,
        audit: ApiAuditLog? = null,
    ) = OpenApiController(runtime, auditLog = audit, edition = edition)

    private fun json(response: ApiHttpResponse): JSONObject = response.json!!

    // ---- screenshot ----

    @Test
    fun `screenshot query bounds default and typed errors never carry image bytes`() {
        val runtime = SurfaceRuntime()
        val api = controller(runtime)

        val ok = api.handle(request("GET", "/v1/screenshot", query = mapOf("max_short_side" to "600", "quality" to "55")))
        assertEquals(200, ok.status)
        assertEquals("image/jpeg", ok.contentType)
        assertTrue(ok.bytes!!.isNotEmpty())
        assertEquals(600, runtime.lastShotShortSide)
        assertEquals(55, runtime.lastShotQuality)

        val defaults = api.handle(request("GET", "/v1/screenshot"))
        assertEquals(200, defaults.status)
        assertEquals(runtime.config.captureMaxShortSide, runtime.lastShotShortSide)
        assertEquals(ApiLimits.DEFAULT_JPEG_QUALITY, runtime.lastShotQuality)

        listOf(
            mapOf("quality" to "39"),
            mapOf("quality" to "96"),
            mapOf("max_short_side" to "479"),
            mapOf("max_short_side" to "1081"),
            mapOf("max_short_side" to "abc"),
        ).forEach { query ->
            val bad = api.handle(request("GET", "/v1/screenshot", query = query))
            assertEquals("$query", 400, bad.status)
            assertNull(bad.bytes)
        }

        runtime.screenshot = ApiScreenshot.Locked
        val locked = api.handle(request("GET", "/v1/screenshot"))
        assertEquals(403, locked.status)
        assertEquals("SCREENSHOT_LOCKED", json(locked).getString("error_code"))
        assertNull(locked.bytes)

        runtime.config = runtime.config.copy(riskGuardEnabled = true)
        runtime.screenshot = ApiScreenshot.SecureFrame
        val secure = api.handle(request("GET", "/v1/screenshot"))
        assertEquals(403, secure.status)
        assertEquals("SCREENSHOT_SECURE_BLOCKED", json(secure).getString("error_code"))
        assertNull(secure.bytes)

        runtime.config = runtime.config.copy(riskGuardEnabled = false)
        val secureOff = api.handle(request("GET", "/v1/screenshot"))
        assertEquals(503, secureOff.status)
        assertNull(secureOff.bytes)

        runtime.screenshot = ApiScreenshot.Failed("限频")
        val failed = api.handle(request("GET", "/v1/screenshot"))
        assertEquals(503, failed.status)
        assertEquals("SCREENSHOT_FAILED", json(failed).getString("error_code"))
        assertNull(failed.bytes)

        assertEquals(405, api.handle(request("POST", "/v1/screenshot")).status)
    }

    // ---- queries ----

    @Test
    fun `apps readiness audit and device queries validate parameters and expose real structure`() {
        val runtime = SurfaceRuntime()
        val api = controller(runtime)

        val apps = api.handle(request("GET", "/v1/apps", query = mapOf("query" to "微信")))
        assertEquals(200, apps.status)
        assertEquals(1, json(apps).getInt("count"))

        val tooLong = api.handle(request("GET", "/v1/apps", query = mapOf("query" to "x".repeat(ApiLimits.MAX_QUERY_CHARS + 1))))
        assertEquals(400, tooLong.status)
        assertEquals(405, api.handle(request("POST", "/v1/apps")).status)

        // DEV_TEST 围栏：第三方应用必须被过滤掉。
        runtime.config = runtime.config.copy(scopeMode = AgentScopeMode.DEV_TEST)
        val fenced = json(api.handle(request("GET", "/v1/apps"))).getJSONArray("apps")
        val packages = (0 until fenced.length()).map { fenced.getJSONObject(it).getString("package") }
        assertTrue(packages.contains("com.aiou.testapp"))
        assertFalse(packages.contains("com.tencent.mm"))

        val readiness = api.handle(request("GET", "/v1/readiness"))
        assertEquals(200, readiness.status)
        assertTrue(json(readiness).getBoolean("all_ready"))
        assertEquals(405, api.handle(request("POST", "/v1/readiness")).status)

        assertEquals(200, api.handle(request("GET", "/v1/audit", query = mapOf("limit" to "10"))).status)
        assertEquals(400, api.handle(request("GET", "/v1/audit", query = mapOf("limit" to "0"))).status)
        assertEquals(400, api.handle(request("GET", "/v1/audit", query = mapOf("limit" to "501"))).status)

        val device = json(api.handle(request("GET", "/v1/device"))).getJSONObject("device")
        assertEquals("Meizu 20", device.getString("model"))
        assertEquals("13", device.getString("android_version"))
        assertEquals(1080, device.getInt("screen_width"))
        assertEquals(77, device.getInt("battery_percent"))
        assertFalse(device.getBoolean("charging"))
    }

    // ---- tap_element / wait / open_url ----

    @Test
    fun `tap element maps resolved ambiguous stale and missing outcomes to typed responses`() {
        val runtime = SurfaceRuntime()
        val api = controller(runtime)

        val resolved = api.handle(request("POST", "/v1/actions/tap_element", """{"target":"搜索","signature":"sig"}"""))
        assertEquals(200, resolved.status)
        assertEquals("tap", json(resolved).getString("action"))
        assertEquals("@3", json(resolved).getString("ref"))
        assertEquals("suffix", json(resolved).getString("matched_by"))
        assertEquals("sig", runtime.lastSignature)
        assertEquals(1, runtime.executed.size)
        assertTrue(runtime.executed.first() is AgentAction.Tap)

        runtime.element = ApiElementResolution.Ambiguous("搜索", listOf("@2 内容区中", "@3 内容区右"))
        val ambiguous = api.handle(request("POST", "/v1/actions/tap_element", """{"target":"搜索"}"""))
        assertEquals(400, ambiguous.status)
        assertEquals("TARGET_AMBIGUOUS", json(ambiguous).getString("error_code"))
        assertTrue(json(ambiguous).getJSONArray("candidates").length() == 2)

        runtime.element = ApiElementResolution.Stale("@9")
        val stale = api.handle(request("POST", "/v1/actions/tap_element", """{"target":"@9"}"""))
        assertEquals(409, stale.status)
        assertEquals("STALE_TARGET", json(stale).getString("error_code"))

        runtime.element = ApiElementResolution.NotFound("不存在", "未找到")
        val missing = api.handle(request("POST", "/v1/actions/tap_element", """{"target":"不存在"}"""))
        assertEquals(400, missing.status)
        assertEquals("TARGET_NOT_FOUND", json(missing).getString("error_code"))

        assertEquals(400, api.handle(request("POST", "/v1/actions/tap_element", "{}")).status)
        assertEquals(405, api.handle(request("GET", "/v1/actions/tap_element")).status)
    }

    @Test
    fun `wait is bounded and forwarded as an adaptive wait action`() {
        val runtime = SurfaceRuntime()
        val api = controller(runtime)

        val ok = api.handle(request("POST", "/v1/actions/wait", """{"ms":800}"""))
        assertEquals(200, ok.status)
        assertEquals("wait", json(ok).getString("action"))
        assertEquals(800, (runtime.executed.last() as AgentAction.Wait).ms)

        assertEquals(400, api.handle(request("POST", "/v1/actions/wait", """{"ms":99}""")).status)
        assertEquals(400, api.handle(request("POST", "/v1/actions/wait", """{"ms":15001}""")).status)
        assertEquals(400, api.handle(request("POST", "/v1/actions/wait", "{}")).status)

        runtime.busy = true
        assertEquals(409, api.handle(request("POST", "/v1/actions/wait", """{"ms":800}""")).status)
    }

    @Test
    fun `pinch double tap drag routes validate bounds and map typed outcomes`() {
        val runtime = SurfaceRuntime()
        val api = controller(runtime)

        val pinch = api.handle(
            request("POST", "/v1/actions/pinch", """{"x":500,"y":400,"direction":"in","magnitude":"long"}"""),
        )
        assertEquals(200, pinch.status)
        assertEquals("pinch", json(pinch).getString("action"))
        val pinchAction = runtime.executed.last() as AgentAction.Pinch
        assertEquals(500, pinchAction.x)
        assertEquals(400, pinchAction.y)
        assertTrue(pinchAction.directionIn)
        assertEquals("long", pinchAction.magnitude)

        assertEquals(400, api.handle(request("POST", "/v1/actions/pinch", """{"x":500,"y":400,"direction":"sideways"}""")).status)
        assertEquals(400, api.handle(request("POST", "/v1/actions/pinch", """{"x":500,"y":400,"direction":"in","magnitude":"huge"}""")).status)
        assertEquals(400, api.handle(request("POST", "/v1/actions/pinch", """{"x":1001,"y":400,"direction":"in"}""")).status)
        assertEquals(400, api.handle(request("POST", "/v1/actions/pinch", """{"y":400,"direction":"in"}""")).status)
        assertEquals(405, api.handle(request("GET", "/v1/actions/pinch")).status)

        val tap = api.handle(request("POST", "/v1/actions/double_tap", """{"x":100,"y":200}"""))
        assertEquals(200, tap.status)
        assertEquals("double_tap", json(tap).getString("action"))
        assertEquals(110, (runtime.executed.last() as AgentAction.DoubleTap).intervalMs)
        assertEquals(400, api.handle(request("POST", "/v1/actions/double_tap", """{"x":100,"y":200,"interval_ms":10}""")).status)
        assertEquals(400, api.handle(request("POST", "/v1/actions/double_tap", """{"x":100,"y":200,"interval_ms":1001}""")).status)

        val drag = api.handle(
            request("POST", "/v1/actions/drag", """{"x1":100,"y1":200,"x2":300,"y2":400}"""),
        )
        assertEquals(200, drag.status)
        assertEquals("drag", json(drag).getString("action"))
        val dragAction = runtime.executed.last() as AgentAction.Drag
        assertEquals(450, dragAction.holdMs)
        assertEquals(600, dragAction.durationMs)
        assertEquals(400, api.handle(request("POST", "/v1/actions/drag", """{"x1":100,"y1":200,"x2":300,"y2":400,"hold_ms":5001}""")).status)
        assertEquals(400, api.handle(request("POST", "/v1/actions/drag", """{"x1":100,"y1":200,"x2":300,"y2":400,"duration_ms":99}""")).status)
        assertEquals(400, api.handle(request("POST", "/v1/actions/drag", """{"x1":100,"y1":200,"x2":300}""")).status)

        runtime.executeResult = ExecutionResult(
            ok = false,
            reason = "pinch 在相对鼠标路径不支持",
            error = com.aiou.agent.agent.ActionError(
                code = com.aiou.agent.agent.ActionErrorCode.ACTION_UNSUPPORTED,
                message = "pinch 在相对鼠标路径不支持",
                retryable = false,
            ),
        )
        val unsupported = api.handle(
            request("POST", "/v1/actions/pinch", """{"x":500,"y":500,"direction":"out"}"""),
        )
        assertEquals(409, unsupported.status)
        assertEquals("ACTION_UNSUPPORTED", json(unsupported).getString("error_code"))
        runtime.executeResult = null
    }

    @Test
    fun `key route forwards new system combos to the actuator`() {
        val runtime = SurfaceRuntime()
        val api = controller(runtime)

        for (combo in listOf("recents", "notifications", "power", "volume_up", "volume_down")) {
            val response = api.handle(request("POST", "/v1/actions/key", """{"combo":"$combo"}"""))
            assertEquals(200, response.status)
            assertEquals("key", json(response).getString("action"))
            assertEquals(combo, (runtime.executed.last() as AgentAction.Key).combo)
        }
        assertEquals(400, api.handle(request("POST", "/v1/actions/key", "{}")).status)
    }

    @Test
    fun `open url reports scope rejection and read back foreground package`() {
        val runtime = SurfaceRuntime()
        val api = controller(runtime)

        val ok = api.handle(request("POST", "/v1/actions/open_url", """{"uri":"aiou://pair?mac=aa"}"""))
        assertEquals(200, ok.status)
        assertEquals("com.aiou.testapp", json(ok).getString("foreground_package"))

        runtime.openUrl = ApiOpenUrlResult(ok = false, allowed = false, reason = "深链不在当前作用域允许范围")
        val rejected = api.handle(request("POST", "/v1/actions/open_url", """{"uri":"https://example.com"}"""))
        assertEquals(403, rejected.status)
        assertEquals("URL_NOT_ALLOWED", json(rejected).getString("error_code"))

        runtime.openUrl = ApiOpenUrlResult(ok = false, reason = "无法打开")
        assertEquals(400, api.handle(request("POST", "/v1/actions/open_url", """{"uri":"aiou://x"}""")).status)
        assertEquals(400, api.handle(request("POST", "/v1/actions/open_url", "{}")).status)
    }

    // ---- clipboard / memory ----

    @Test
    fun `clipboard round trip keeps text out of the audit log`() {
        val runtime = SurfaceRuntime()
        auditRoot = File.createTempFile("aiou-clip-audit", "").let { file ->
            file.delete()
            File(file.parentFile, file.name + "-dir")
        }
        val audit = ApiAuditLog(auditRoot)
        val api = controller(runtime, audit = audit)

        val text = "机密剪贴板内容-t0147"
        assertEquals(200, api.handle(request("POST", "/v1/clipboard", JSONObject().put("text", text).toString())).status)
        assertEquals(listOf(text), runtime.clipboardWrites)

        val read = api.handle(request("GET", "/v1/clipboard"))
        assertEquals(200, read.status)
        assertEquals(text, json(read).getString("text"))

        val auditText = File(auditRoot, ApiAuditLog.FILE_NAME).readText(Charsets.UTF_8)
        assertFalse("审计不得记录剪贴板正文", auditText.contains(text))
        assertTrue(auditText.contains("clipboard_write"))

        assertEquals(400, api.handle(request("POST", "/v1/clipboard", "{}")).status)
        assertEquals(400, api.handle(request("POST", "/v1/clipboard", """{"text":1}""")).status)
        assertEquals(405, api.handle(request("DELETE", "/v1/clipboard")).status)
    }

    @Test
    fun `memory put get delete round trips and rejects empty or oversized input`() {
        val runtime = SurfaceRuntime()
        val api = controller(runtime)

        assertEquals(200, api.handle(request("PUT", "/v1/memory", """{"key":"城市","value":"杭州"}""")).status)
        assertEquals("杭州", json(api.handle(request("GET", "/v1/memory"))).getJSONObject("memory").getString("城市"))
        assertEquals(
            true,
            json(api.handle(request("DELETE", "/v1/memory", query = mapOf("key" to "城市")))).getBoolean("deleted"),
        )
        assertFalse(json(api.handle(request("GET", "/v1/memory"))).getJSONObject("memory").has("城市"))

        assertEquals(400, api.handle(request("PUT", "/v1/memory", """{"key":"","value":"v"}""")).status)
        assertEquals(400, api.handle(request("DELETE", "/v1/memory")).status)
        assertEquals(
            400,
            api.handle(
                request("PUT", "/v1/memory", JSONObject().put("key", "k").put("value", "x".repeat(ApiMemoryPolicy.MAX_VALUE_CHARS + 1)).toString()),
            ).status,
        )
        assertEquals(405, api.handle(request("POST", "/v1/memory", "{}")).status)
    }

    @Test
    fun `memory entry cap is enforced before the store is touched`() {
        val runtime = SurfaceRuntime()
        repeat(ApiMemoryPolicy.MAX_ENTRIES) { runtime.memory["k$it"] = "v" }
        val api = controller(runtime)
        val overflow = api.handle(request("PUT", "/v1/memory", """{"key":"新键","value":"v"}"""))
        assertEquals(400, overflow.status)
        // 覆盖已有键不受条目上限影响。
        assertEquals(200, api.handle(request("PUT", "/v1/memory", """{"key":"k0","value":"新值"}""")).status)
    }

    // ---- settings ----

    @Test
    fun `settings validates new fields and refuses bridge voice source mode`() {
        val runtime = SurfaceRuntime()
        val api = controller(runtime)

        val bad = api.handle(request("PATCH", "/v1/settings", """{"pointer_policy":"magic"}"""))
        assertEquals(400, bad.status)
        assertEquals("auto", runtime.pointer)
        assertEquals("auto", json(api.handle(request("GET", "/v1/settings"))).getJSONObject("settings").getString("pointer_policy"))

        assertEquals(400, api.handle(request("PATCH", "/v1/settings", """{"theme_mode":"sepia"}""")).status)
        assertEquals(400, api.handle(request("PATCH", "/v1/settings", """{"api_enabled":"yes"}""")).status)
        assertEquals(400, api.handle(request("PATCH", "/v1/settings", """{"voice_source_mode":"LOUD"}""")).status)
        assertEquals(400, api.handle(request("PATCH", "/v1/settings", """{"api_port":80}""")).status)

        val ok = api.handle(
            request(
                "PATCH", "/v1/settings",
                """{"pointer_policy":"ble_abs","theme_mode":"dark","voice_source_mode":"PHONE"}""",
            ),
        )
        assertEquals(200, ok.status)
        val settings = json(ok).getJSONObject("settings")
        assertEquals("ble_abs", settings.getString("pointer_policy"))
        assertEquals("dark", settings.getString("theme_mode"))
        assertEquals("PHONE", settings.getString("voice_source_mode"))
        assertEquals(1, runtime.voiceApplied)

        val bridge = controller(runtime, edition = ApiEdition.BRIDGE)
            .handle(request("PATCH", "/v1/settings", """{"voice_source_mode":"PHONE"}"""))
        assertEquals(400, bridge.status)
    }

    @Test
    fun `settings api port and disable defer listener sync until after the response`() {
        val runtime = SurfaceRuntime()
        val api = controller(runtime)

        val newPort = freePort()
        val portChange = api.handle(request("PATCH", "/v1/settings", """{"api_port":$newPort}"""))
        assertEquals(200, portChange.status)
        assertEquals(newPort, runtime.config.apiPort)
        assertEquals("listener sync must wait for response flush", 0, runtime.listenerSyncs)
        assertNull(api.handle(request("GET", "/v1/health")).afterSend)
        requireNotNull(portChange.afterSend).invoke()
        assertEquals(1, runtime.listenerSyncs)

        val disabled = api.handle(request("PATCH", "/v1/settings", """{"api_enabled":false}"""))
        assertEquals(200, disabled.status)
        assertFalse(runtime.config.apiEnabled)
        requireNotNull(disabled.afterSend).invoke()
        assertEquals(2, runtime.listenerSyncs)
    }

    // ---- backup ----

    @Test
    fun `backup export requires a passphrase and import rejects wrong passphrase without mutating state`() {
        val runtime = SurfaceRuntime()
        val api = controller(runtime)

        assertEquals(400, api.handle(request("POST", "/v1/backup/export", """{"passphrase":"short"}""")).status)
        val exported = api.handle(request("POST", "/v1/backup/export", """{"passphrase":"correct-horse-battery"}"""))
        assertEquals(200, exported.status)
        assertEquals(runtime.backupExport, json(exported).getString("backup"))

        val imported = api.handle(
            request(
                "POST", "/v1/backup/import",
                JSONObject().put("backup", runtime.backupExport).put("passphrase", "correct-horse-battery").toString(),
            ),
        )
        assertEquals(200, imported.status)
        assertTrue(json(imported).getBoolean("imported"))

        runtime.importResult = ApiBackupImportResult.REJECTED
        val wrong = api.handle(
            request(
                "POST", "/v1/backup/import",
                JSONObject().put("backup", runtime.backupExport).put("passphrase", "wrong-passphrase-1").toString(),
            ),
        )
        assertEquals(400, wrong.status)
        assertEquals("BACKUP_REJECTED", json(wrong).getString("error_code"))
        assertFalse(json(api.handle(request("GET", "/v1/memory"))).getJSONObject("memory").has("导入"))
    }

    // ---- voice ----

    @Test
    fun `voice listen and transcript work in standalone and are typed 501 in bridge`() {
        val runtime = SurfaceRuntime()
        runtime.transcript = ApiVoiceTranscript(text = "上一轮", final = true, atMs = 5L)
        val standalone = controller(runtime)

        val transcript = standalone.handle(request("GET", "/v1/voice/transcript"))
        assertEquals(200, transcript.status)
        assertEquals("上一轮", json(transcript).getString("transcript"))
        assertTrue(json(transcript).getBoolean("final"))

        val listen = standalone.handle(request("POST", "/v1/voice/listen", """{"timeout_ms":2500}"""))
        assertEquals(200, listen.status)
        assertEquals("打开设置", json(listen).getString("transcript"))
        assertTrue(json(listen).getBoolean("final"))
        assertEquals(2500L, runtime.lastListenTimeout)

        runtime.listen = ApiVoiceTranscript(timedOut = true)
        val timeout = standalone.handle(request("POST", "/v1/voice/listen"))
        assertEquals(200, timeout.status)
        assertTrue(json(timeout).getBoolean("timed_out"))
        assertEquals(ApiLimits.DEFAULT_VOICE_LISTEN_TIMEOUT_MS.toLong(), runtime.lastListenTimeout)

        val bridge = controller(runtime, edition = ApiEdition.BRIDGE)
        listOf("POST" to "/v1/voice/listen", "GET" to "/v1/voice/transcript").forEach { (method, path) ->
            val blocked = bridge.handle(request(method, path))
            assertEquals("$method $path", 501, blocked.status)
            assertEquals("UNSUPPORTED_IN_BRIDGE", json(blocked).getString("error_code"))
        }
    }

    @Test
    fun `bridge keeps every new non vlm route available`() {
        val runtime = SurfaceRuntime()
        val bridge = controller(runtime, edition = ApiEdition.BRIDGE)
        listOf(
            request("GET", "/v1/screenshot"),
            request("GET", "/v1/apps"),
            request("GET", "/v1/readiness"),
            request("GET", "/v1/audit"),
            request("GET", "/v1/device"),
            request("GET", "/v1/clipboard"),
            request("GET", "/v1/memory"),
            request("POST", "/v1/actions/wait", """{"ms":100}"""),
        ).forEach { route ->
            assertTrue("${route.method} ${route.path} -> ${bridge.handle(route).status}", bridge.handle(route).status in 200..299)
        }
    }

    @Test
    fun `runtime log delete returns 409 while an atomic action holds the gate`() {
        val runtime = SurfaceRuntime()
        val api = controller(runtime)
        runtime.busy = true
        val blocked = api.handle(request("DELETE", "/v1/runtime-logs"))
        assertEquals(409, blocked.status)
        assertEquals("BUSY", json(blocked).getString("error_code"))
        assertEquals(0, runtime.clearLogs)
    }

    @Test
    fun `API clear removes persisted runtime logs and screenshots and resets usage`() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        val store = com.aiou.agent.agent.LocalAgentStore(app, com.aiou.agent.agent.InMemorySecretStore())
        val runtime = StandaloneOpenApiRuntime(app, store)
        val logs = com.aiou.agent.agent.StandaloneAgentHost.runtimeLogStore(app, store)
        val id = logs.beginTask("example", "fixture", "", 123)
        logs.finishTask(id, com.aiou.agent.agent.RunResult("finished", 1), com.aiou.agent.agent.RuntimeStepSnapshot(), 124)
        logs.awaitIdle()
        File(logs.root.resolve(id), com.aiou.agent.agent.RuntimeLogStore.stepFileName(1)).writeBytes(byteArrayOf(1, 2, 3))
        val api = OpenApiController(runtime, edition = ApiEdition.STANDALONE)
        val detail = "/v1/runtime-logs/$id"
        val screenshot = "$detail/screenshots/1"
        assertEquals(200, api.handle(request("GET", detail)).status)
        assertEquals(200, api.handle(request("GET", screenshot)).status)

        assertEquals(200, api.handle(request("DELETE", "/v1/runtime-logs")).status)
        assertEquals(404, api.handle(request("GET", detail)).status)
        assertEquals(404, api.handle(request("GET", screenshot)).status)
        val summary = json(api.handle(request("GET", "/v1/runtime-logs")))
        assertEquals(0, summary.getJSONArray("tasks").length())
        assertEquals(0L, summary.getLong("used_bytes"))
    }

    @Test
    fun `production runtime exposes device snapshot and rejects screenshot without accessibility`() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        val store = com.aiou.agent.agent.LocalAgentStore(
            app,
            com.aiou.agent.agent.InMemorySecretStore(),
        )
        val runtime = StandaloneOpenApiRuntime(app, store)
        val device = runtime.deviceJson()
        assertTrue(device.getString("model").isNotBlank())
        assertTrue(device.getString("android_version").isNotBlank())
        assertTrue(device.getInt("screen_width") > 0)
        assertTrue(device.getInt("screen_height") > 0)
        assertTrue(
            device.isNull("battery_percent") ||
                device.getInt("battery_percent") in 0..100,
        )
        assertTrue(device.isNull("charging") || device.get("charging") is Boolean)

        // 无无障碍实例时生产实现必须返回类型化失败，而不是伪造图像。
        assertTrue(runtime.captureScreenshot(480, 78) is ApiScreenshot.Failed)
    }

    @Test
    fun `concurrent LAN memory writes share the last entry slot`() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        val store = com.aiou.agent.agent.LocalAgentStore(app, com.aiou.agent.agent.InMemorySecretStore())
        repeat(ApiMemoryPolicy.MAX_ENTRIES - 1) { store.putMemory("fixture-$it", "value") }
        val api = OpenApiController(StandaloneOpenApiRuntime(app, store))
        val workers = java.util.concurrent.Executors.newFixedThreadPool(2)
        val ready = java.util.concurrent.CyclicBarrier(2)
        try {
            val writes = listOf("left", "right").map { key ->
                workers.submit<Int> {
                    ready.await(3, java.util.concurrent.TimeUnit.SECONDS)
                    api.handle(request("PUT", "/v1/memory", """{"key":"$key","value":"value"}""")).status
                }
            }
            assertEquals(listOf(200, 400), writes.map { it.get(3, java.util.concurrent.TimeUnit.SECONDS) }.sorted())
            assertEquals(ApiMemoryPolicy.MAX_ENTRIES, store.loadMemory().size)
            assertEquals(200, api.handle(request("PUT", "/v1/memory", """{"key":"fixture-0","value":"updated"}""")).status)
        } finally {
            workers.shutdownNow()
        }
    }

    @Test
    fun `bridge without a model profile can update ordinary settings`() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        val store = com.aiou.agent.agent.LocalAgentStore(app, com.aiou.agent.agent.InMemorySecretStore())
        val runtime = StandaloneOpenApiRuntime(app, store)
        val api = OpenApiController(runtime, edition = ApiEdition.BRIDGE)
        val response = api.handle(request("PATCH", "/v1/settings", """{"max_steps":88}"""))
        assertEquals(200, response.status)
        assertEquals(88, store.loadConfig().maxSteps)
        assertTrue(store.loadConfig().vlmProfiles.isEmpty())
    }

    @Test
    fun `LAN backup excludes credentials and preserves destination listener on import`() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        val source = com.aiou.agent.agent.LocalAgentStore(app, com.aiou.agent.agent.InMemorySecretStore())
        source.saveConfig(com.aiou.agent.agent.AgentConfig(hidToken = "fixture-source", apiPort = 8877))
        val destination = com.aiou.agent.agent.LocalAgentStore(app, com.aiou.agent.agent.InMemorySecretStore())
        destination.saveConfig(com.aiou.agent.agent.AgentConfig(hidToken = "fixture-destination", apiEnabled = true))
        val passphrase = "test-only-passphrase"
        val backup = requireNotNull(StandaloneOpenApiRuntime(app, source).exportBackup(passphrase))
        val decoded = com.aiou.agent.agent.AgentBackup.open(backup, passphrase.toCharArray())
        assertFalse(decoded.contains("fixture-source"))
        assertEquals(ApiBackupImportResult.OK, StandaloneOpenApiRuntime(app, destination).importBackup(backup, passphrase))
        assertEquals("fixture-destination", destination.loadConfig().hidToken)
        assertEquals(8765, destination.loadConfig().apiPort)
        assertTrue(destination.loadConfig().apiEnabled)
    }

    @Test
    fun `production backup export and import round trips through the encrypted store`() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        val store = com.aiou.agent.agent.LocalAgentStore(
            app,
            com.aiou.agent.agent.InMemorySecretStore(),
        )
        store.putMemory("城市", "杭州")
        val runtime = StandaloneOpenApiRuntime(app, store)
        val passphrase = "correct-horse-battery"
        val backup = runtime.exportBackup(passphrase)
        assertNotNull(backup)

        store.putMemory("城市", "北京")
        assertEquals("北京", store.loadMemory()["城市"])

        assertEquals(ApiBackupImportResult.OK, runtime.importBackup(backup!!, passphrase))
        assertEquals("杭州", runtime.memoryJson().getString("城市"))

        // 错误口令必须零损坏：现值保持不变。
        assertEquals(ApiBackupImportResult.REJECTED, runtime.importBackup(backup, "wrong-passphrase-1"))
        assertEquals("杭州", store.loadMemory()["城市"])
    }

    // ---- real socket boundaries ----

    private fun freePort(): Int = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { it.localPort }

    private fun startServer(runtime: SurfaceRuntime, importMaxBodyBytes: Int = OpenApiHttpServer.DEFAULT_MAX_IMPORT_BODY_BYTES): Pair<Int, OpenApiController> {
        auditRoot = File.createTempFile("aiou-surface-audit", "").let { file ->
            file.delete()
            File(file.parentFile, file.name + "-dir")
        }
        val audit = ApiAuditLog(auditRoot)
        val controller = OpenApiController(runtime, auditLog = audit, edition = ApiEdition.STANDALONE)
        val created = OpenApiHttpServer(
            controller = controller,
            auditLog = audit,
            rateLimiter = ApiRateLimiter(maxRequests = 10_000),
            importMaxBodyBytes = importMaxBodyBytes,
        )
        val port = freePort()
        assertTrue(created.start(port, "127.0.0.1"))
        server = created
        return port to controller
    }

    private fun raw(
        port: Int,
        method: String,
        path: String,
        body: String? = null,
        omitBody: Boolean = false,
    ): Triple<Int, ByteArray, String> {
        Socket().use { socket ->
            socket.connect(java.net.InetSocketAddress("127.0.0.1", port), 2_000)
            socket.soTimeout = 3_000
            val payload = body?.toByteArray(Charsets.UTF_8) ?: ByteArray(0)
            val head = buildString {
                append(method).append(' ').append(path).append(" HTTP/1.1\r\n")
                append("Host: 127.0.0.1\r\n")
                if (body != null) {
                    append("Content-Type: application/json\r\n")
                    append("Content-Length: ").append(payload.size).append("\r\n")
                }
                append("Connection: close\r\n\r\n")
            }
            socket.getOutputStream().apply {
                write(head.toByteArray(Charsets.UTF_8))
                if (payload.isNotEmpty() && !omitBody) write(payload)
                flush()
            }
            val rawBytes = socket.getInputStream().readBytes()
            val split = rawBytes.indexOfSequence("\r\n\r\n".toByteArray())
            val header = rawBytes.copyOfRange(0, split).toString(Charsets.UTF_8)
            val status = header.substringBefore("\r\n").split(' ').getOrNull(1)?.toIntOrNull() ?: 0
            val contentType = header.lineSequence().firstOrNull { it.startsWith("Content-Type:", ignoreCase = true) }
                ?.substringAfter(':')?.trim().orEmpty()
            return Triple(status, rawBytes.copyOfRange(split + 4, rawBytes.size), contentType)
        }
    }

    private fun ByteArray.indexOfSequence(needle: ByteArray): Int {
        if (needle.isEmpty()) return 0
        outer@ for (i in 0..size - needle.size) {
            for (j in needle.indices) {
                if (this[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }

    @Test
    fun `screenshot over a real socket returns raw jpeg bytes and errors stay json`() {
        val runtime = SurfaceRuntime()
        val (port, _) = startServer(runtime)

        val (status, bytes, contentType) = raw(port, "GET", "/v1/screenshot?max_short_side=500&quality=41")
        assertEquals(200, status)
        assertEquals("image/jpeg", contentType)
        assertTrue(bytes.isNotEmpty())
        assertEquals(500, runtime.lastShotShortSide)
        assertEquals(41, runtime.lastShotQuality)

        runtime.screenshot = ApiScreenshot.Locked
        val (errorStatus, errorBytes, errorType) = raw(port, "GET", "/v1/screenshot")
        assertEquals(403, errorStatus)
        assertTrue(errorType.startsWith("application/json"))
        assertEquals("SCREENSHOT_LOCKED", JSONObject(errorBytes.toString(Charsets.UTF_8)).getString("error_code"))
    }

    @Test
    fun `backup import accepts a body above the default cap but still rejects oversize`() {
        val runtime = SurfaceRuntime()
        val (port, _) = startServer(runtime, importMaxBodyBytes = 128 * 1024)

        val bigBackup = "x".repeat(OpenApiHttpServer.DEFAULT_MAX_BODY_BYTES + 1024)
        val body = JSONObject().put("backup", bigBackup).put("passphrase", "correct-horse-battery").toString()
        val (status, _, _) = raw(port, "POST", "/v1/backup/import", body)
        assertEquals(200, status)
        assertEquals(1, runtime.imported.size)

        val tooBig = JSONObject()
            .put("backup", "x".repeat(128 * 1024))
            .put("passphrase", "correct-horse-battery")
            .toString()
        // 超限时服务端读完头部即返回 413 并关闭连接；只发头部避免客户端因未读正文收 RST。
        val (rejected, _, _) = raw(port, "POST", "/v1/backup/import", tooBig, omitBody = true)
        assertEquals(413, rejected)
        assertEquals(1, runtime.imported.size)
    }

    @Test
    fun `production listener moves after PATCH and keeps serving after an occupied port is rejected`() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        val store = com.aiou.agent.agent.LocalAgentStore(app, com.aiou.agent.agent.InMemorySecretStore())
        val port = freePort()
        val nextPort = freePort()
        store.saveConfig(AgentConfig(apiEnabled = true, apiPort = port))
        OpenApiServiceHost.resetForTest()
        OpenApiServiceHost.accessibilityBoundProbe = { true }
        try {
            assertTrue(OpenApiServiceHost.sync(app, store))
            ServerSocket(0).use { occupied ->
                val rejection = raw(port, "PATCH", "/v1/settings", """{"api_port":${occupied.localPort}}""")
                assertEquals(409, rejection.first)
                assertEquals(port, store.loadConfig().apiPort)
                assertEquals(200, raw(port, "GET", "/v1/health").first)
            }
            assertEquals(200, raw(port, "PATCH", "/v1/settings", """{"api_port":$nextPort}""").first)
            awaitListenerPort(nextPort)
            assertEquals(200, raw(nextPort, "GET", "/v1/health").first)
            assertTrue(runCatching { raw(port, "GET", "/v1/health") }.isFailure)

            val (status, bytes, _) = raw(nextPort, "PATCH", "/v1/settings", """{"api_enabled":false}""")
            assertEquals(200, status)
            assertFalse(JSONObject(bytes.toString(Charsets.UTF_8)).getJSONObject("settings").getBoolean("api_enabled"))
            awaitListenerPort(0)
            assertTrue(runCatching { raw(nextPort, "GET", "/v1/health") }.isFailure)
        } finally {
            OpenApiServiceHost.resetForTest()
        }
    }

    private fun awaitListenerPort(expected: Int) {
        val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(2)
        while (OpenApiServiceHost.boundPort() != expected && System.nanoTime() < deadline) Thread.sleep(10)
        assertEquals(expected, OpenApiServiceHost.boundPort())
    }
}
