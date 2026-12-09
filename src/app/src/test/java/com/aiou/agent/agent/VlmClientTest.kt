package com.aiou.agent.agent

import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class VlmClientTest {
    private fun config() = AgentConfig(
        vlmProfiles = listOf(
            VlmProfile(
                id = "p1",
                displayName = "测试视觉模型",
                template = VlmTemplate.CUSTOM_OPENAI_COMPATIBLE,
                baseUrl = "https://api.example.com",
                apiKey = "key",
                model = "vlm-1",
            ),
        ),
        activeVlmProfileId = "p1",
    )

    private fun response(request: okhttp3.Request, content: String, code: Int = 200): Response = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message(if (code == 200) "OK" else "ERR")
        .body(content.toResponseBody("application/json".toMediaType()))
        .build()

    private val tapResponse = org.json.JSONObject().put(
        "choices", org.json.JSONArray().put(
            org.json.JSONObject().put(
                "message", org.json.JSONObject()
                    .put("role", "assistant")
                    .put(
                        "content", org.json.JSONObject().put(
                            "action", org.json.JSONObject().put("type", "tap").put("x", 100).put("y", 200)
                        ).toString()
                    )
            )
        )
    ).toString()

    @Test
    fun `sends bearer token and parses the action while registering cancellation`() {
        val stop = HardStopController()
        var seenCount = -1
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            seenCount = stop.registeredCount()
            val body = Buffer().also { chain.request().body!!.writeTo(it) }.readUtf8()
            assertTrue(body, body.contains("base64,QUJD"))
            assertEquals("Bearer key", chain.request().header("Authorization"))
            response(chain.request(), tapResponse)
        }).build()
        val decision = VlmClient(config(), client, stop).decide(
            goal = "点击", frame = AgentFrame(1, "QUJD", "d1", 1),
            observation = ObservationView("com.aiou.testapp"), memory = emptyList(), step = 1, frameSeq = 1L,
        )
        assertEquals("decision=$decision", AgentAction.Tap(100, 200), decision.action)
        assertEquals(1, seenCount)
        assertEquals(0, stop.registeredCount())
    }

    @Test
    fun `http failures are reported as explicit errors`() {
        val client = OkHttpClient.Builder().addInterceptor { chain -> response(chain.request(), "{}", 503) }.build()
        val decision = VlmClient(config(), client).decide(
            "x", AgentFrame(1, "b", "d", 1), ObservationView("com.aiou.testapp"), emptyList(), 1, 1L
        )
        assertEquals("http_503", decision.error)
    }

    @Test
    fun `raw response body is retained on success and http failure paths`() {
        val okClient = OkHttpClient.Builder().addInterceptor { chain ->
            response(chain.request(), tapResponse)
        }.build()
        val ok = VlmClient(config(), okClient).decide(
            "点击", AgentFrame(1, "QUJD", "d1", 1), ObservationView("com.aiou.testapp"), emptyList(), 1, 1L,
        )
        assertEquals(tapResponse, ok.rawResponse)

        val failBody = """{"error":"upstream boom"}"""
        val failClient = OkHttpClient.Builder().addInterceptor { chain ->
            response(chain.request(), failBody, 503)
        }.build()
        val failed = VlmClient(config(), failClient).decide(
            "点击", AgentFrame(1, "QUJD", "d1", 1), ObservationView("com.aiou.testapp"), emptyList(), 1, 1L,
        )
        assertEquals("http_503", failed.error)
        assertEquals(failBody, failed.rawResponse)
    }

    @Test
    fun `requests carry the app user agent and a stable session header`() {
        val seen = mutableListOf<Pair<String?, String?>>()
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            seen += chain.request().header("User-Agent") to chain.request().header("x-opencode-session")
            response(chain.request(), tapResponse)
        }).build()
        val vlm = VlmClient(config(), client, sessionId = "session-stable-1")
        repeat(2) {
            vlm.decide(
                "点击", AgentFrame(1, "QUJD", "d", 1), ObservationView("com.aiou.testapp"), emptyList(), 1, 1L,
            )
        }
        assertTrue(seen.first().first!!.startsWith("AiOuAgent/"))
        assertEquals(listOf("session-stable-1", "session-stable-1"), seen.map { it.second })
    }

    @Test
    fun `upstream rejection of image input is typed as non multimodal`() {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            response(chain.request(), """{"error":{"message":"image_url is not supported by this model"}}""", 400)
        }.build()
        val decision = VlmClient(config(), client).decide(
            "x", AgentFrame(1, "b", "d", 1), ObservationView("com.aiou.testapp"), emptyList(), 1, 1L
        )
        assertEquals(VlmClient.ERROR_NON_MULTIMODAL, decision.error)
    }

    @Test
    fun `sends real frame dimensions and rejects zero geometry`() {
        var sentBody = ""
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            sentBody = Buffer().also { chain.request().body!!.writeTo(it) }.readUtf8()
            response(chain.request(), tapResponse)
        }).build()
        val okDecision = VlmClient(config(), client).decide(
            goal = "点击",
            frame = AgentFrame(1, "QUJD", "d1", 1, width = 1440, height = 3120),
            observation = ObservationView("com.aiou.testapp"),
            memory = emptyList(),
            step = 1,
            frameSeq = 1L,
        )
        assertEquals(AgentAction.Tap(100, 200), okDecision.action)
        assertTrue(sentBody, sentBody.contains("尺寸：1440x3120"))

        val badDecision = VlmClient(config(), client).decide(
            goal = "点击",
            frame = AgentFrame(1, "QUJD", "d1", 1, width = 0, height = 0),
            observation = ObservationView("com.aiou.testapp"),
            memory = emptyList(),
            step = 1,
            frameSeq = 1L,
        )
        assertEquals("invalid_frame_geometry", badDecision.error)
    }

    @Test
    fun `hard stop cancels in-flight vlm request immediately and unregisters callback`() {
        val stop = HardStopController()
        val entered = CountDownLatch(1)
        val released = CountDownLatch(1)
        var wasCancelled = false
        val httpClient = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            entered.countDown()
            val call = chain.call()
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2)
            while (!call.isCanceled() && System.nanoTime() < deadline) {
                Thread.sleep(10)
            }
            wasCancelled = call.isCanceled()
            released.countDown()
            throw IOException("canceled")
        }).build()
        val pool = Executors.newSingleThreadExecutor()
        try {
            val future = pool.submit<Decision> {
                VlmClient(config(), httpClient, stop).decide(
                    goal = "点击",
                    frame = AgentFrame(1, "QUJD", "d1", 1, width = 1080, height = 2400),
                    observation = ObservationView("com.aiou.testapp"),
                    memory = emptyList(),
                    step = 1,
                    frameSeq = 1L,
                )
            }
            assertTrue(entered.await(2, TimeUnit.SECONDS))
            stop.trigger()
            assertTrue(released.await(2, TimeUnit.SECONDS))
            val decision = future.get(2, TimeUnit.SECONDS)
            assertEquals("transport", decision.error)
            assertTrue(wasCancelled)
            assertEquals(0, stop.registeredCount())
        } finally {
            pool.shutdownNow()
        }
    }
}
