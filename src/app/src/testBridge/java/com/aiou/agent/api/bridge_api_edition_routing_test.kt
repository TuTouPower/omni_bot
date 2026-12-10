package com.aiou.agent.api

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * 在 bridge 变体单测任务中运行：生产默认版本必须解析为 bridge，
 * 且依赖端侧 VLM/离线语音的端点族统一返回 501 + 类型化错误码。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class BridgeApiEditionRoutingTest {
    private fun request(method: String, path: String, body: String = "") = ApiHttpRequest(
        method = method,
        path = path,
        query = emptyMap(),
        headers = emptyMap(),
        body = body.toByteArray(),
        remoteAddress = "192.168.1.20",
    )

    /** 把路由模板里的占位段换成本地可解析的值，保证请求真正命中该模板。 */
    private fun concretePath(template: String): String =
        "/" + template.trim('/').split('/').joinToString("/") { segment ->
            if (!segment.startsWith("{") || !segment.endsWith("}")) return@joinToString segment
            when (segment) {
                "{task_id}" -> "task-1"
                "{id}" -> "p1"
                "{step}" -> "1"
                else -> "x"
            }
        }

    private fun unsupportedV1(template: String): List<String> =
        concretePath(template).trim('/').split('/').drop(1)

    @Test
    fun `bridge build config resolves to bridge edition`() {
        assertEquals(ApiEdition.BRIDGE, ApiEdition.current())
    }

    @Test
    fun `health reports bridge edition from the production default`() {
        val response = OpenApiController(EditionTestRuntime()).handle(request("GET", "/v1/health"))
        assertEquals(200, response.status)
        assertEquals("bridge", response.json!!.getString("edition"))
    }

    @Test
    fun `bridge returns typed 501 for every vlm and asr dependent route family`() {
        val controller = OpenApiController(EditionTestRuntime())
        // 矩阵从路由表单一事实来源派生，新增同族路由自动进入门禁。
        val specs = OpenApiController.ROUTE_SPECS.filter { spec ->
            BridgeUnsupportedRoutes.matches(unsupportedV1(spec.template))
        }
        assertTrue("ROUTE_SPECS 必须能派生出 bridge 501 路由", specs.isNotEmpty())
        val routes = specs
            .flatMap { spec -> spec.methods.map { method -> method to concretePath(spec.template) } }
            // AC 字面量要求 /v1/voice/transcript 也返回 501；该路由尚未登记进 ROUTE_SPECS。
            .plus("POST" to "/v1/voice/transcript")
            .distinct()
        routes.forEach { (method, path) ->
            val response = controller.handle(request(method, path))
            assertEquals("$method $path", 501, response.status)
            assertEquals("$method $path", "UNSUPPORTED_IN_BRIDGE", response.json!!.getString("error_code"))
            assertEquals("$method $path", "bridge", response.json!!.getString("edition"))
        }
        // AC-0004 点名的代表路由必须在该矩阵内，防止派生逻辑被筛空。
        listOf(
            "/v1/tasks",
            "/v1/vlm-profiles",
            "/v1/voice/listen",
            "/v1/wake-words",
        ).forEach { path ->
            assertTrue(path, routes.any { it.second == path })
        }
        assertTrue(routes.any { it.second == "/v1/voice/transcript" })
    }

    @Test
    fun `bridge keeps observation atomic peripheral tts settings and log routes`() {
        val controller = OpenApiController(EditionTestRuntime())
        listOf(
            request("GET", "/v1/device"),
            request("GET", "/v1/observation"),
            request("POST", "/v1/actions/back"),
            request("GET", "/v1/peripheral"),
            request("POST", "/v1/speech", """{"text":"完成"}"""),
            request("GET", "/v1/settings"),
            request("GET", "/v1/history"),
            request("GET", "/v1/runtime-logs"),
        ).forEach { route ->
            assertTrue("${route.method} ${route.path}", controller.handle(route).status in 200..299)
        }
    }

    @Test
    fun `bridge 501 body is json without leaking runtime state`() {
        val response = OpenApiController(EditionTestRuntime()).handle(request("GET", "/v1/tasks"))
        val json = response.json!!
        assertFalse(json.optBoolean("ok", true))
        assertEquals("Not Implemented", response.reason())
        assertTrue(JSONObject(json.toString()).has("error"))
    }

    @Test
    fun `bridge 501 over a real socket keeps the status line and typed body`() {
        val auditRoot = File.createTempFile("aiou-bridge-501", "").let { file ->
            file.delete()
            File(file.parentFile, file.name + "-dir")
        }
        val audit = ApiAuditLog(auditRoot)
        val controller = OpenApiController(
            runtime = EditionTestRuntime(),
            auditLog = audit,
            edition = ApiEdition.current(),
        )
        val server = OpenApiHttpServer(controller = controller, auditLog = audit)
        val port = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { it.localPort }
        try {
            assertTrue(server.start(port, "127.0.0.1"))
            val raw = Socket().use { socket ->
                socket.connect(InetSocketAddress("127.0.0.1", port), 2_000)
                socket.soTimeout = 3_000
                val head = buildString {
                    append("POST /v1/tasks HTTP/1.1\r\n")
                    append("Host: 127.0.0.1\r\n")
                    append("Content-Length: 0\r\n")
                    append("Connection: close\r\n\r\n")
                }
                socket.getOutputStream().apply {
                    write(head.toByteArray(Charsets.UTF_8))
                    flush()
                }
                socket.getInputStream().readBytes().toString(Charsets.UTF_8)
            }
            assertEquals("HTTP/1.1 501 Not Implemented", raw.substringBefore("\r\n"))
            val body = JSONObject(raw.substringAfter("\r\n\r\n"))
            assertEquals("UNSUPPORTED_IN_BRIDGE", body.getString("error_code"))
            assertEquals("bridge", body.getString("edition"))
        } finally {
            server.stop()
            auditRoot.deleteRecursively()
        }
    }
}
