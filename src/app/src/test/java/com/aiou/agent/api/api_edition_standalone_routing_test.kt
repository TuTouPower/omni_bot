package com.aiou.agent.api

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 显式指定 standalone 版本时，bridge 能力门禁绝不能误伤既有端侧端点。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class ApiEditionStandaloneRoutingTest {
    private fun request(method: String, path: String, body: String = "") = ApiHttpRequest(
        method = method,
        path = path,
        query = emptyMap(),
        headers = emptyMap(),
        body = body.toByteArray(),
        remoteAddress = "192.168.1.20",
    )

    private fun controller() = OpenApiController(
        runtime = EditionTestRuntime(),
        edition = ApiEdition.STANDALONE,
    )

    @Test
    fun `build config flavor matches the resolved edition`() {
        // standalone / bridge 两个变体都跑：变体档位与 EDITION 字段一旦错配立即失败，
        // 避免 standalone 实际拿到 bridge 501 门禁而共享用例全绿。
        assertEquals(com.aiou.agent.BuildConfig.FLAVOR, ApiEdition.current().wireName)
    }

    @Test
    fun `standalone health reports standalone edition`() {
        val response = controller().handle(request("GET", "/v1/health"))
        assertEquals(200, response.status)
        assertEquals("standalone", response.json!!.getString("edition"))
    }

    @Test
    fun `standalone keeps vlm task voice and wake routes available`() {
        val controller = controller()
        assertEquals(202, controller.handle(request("POST", "/v1/tasks", """{"goal":"打开测试应用"}""")).status)
        assertEquals(200, controller.handle(request("GET", "/v1/vlm-profiles")).status)
        assertEquals(200, controller.handle(request("GET", "/v1/wake-words")).status)
        assertEquals(200, controller.handle(request("POST", "/v1/voice/listen")).status)
    }

    @Test
    fun `standalone voice transcript remains outside the bridge 501 gate`() {
        val response = controller().handle(request("POST", "/v1/voice/transcript"))
        // standalone 未实现该端点时走既有 404 语义，而不是 bridge 的类型化 501。
        assertEquals(404, response.status)
        assertTrue(!JSONObject(response.json.toString()).has("error_code"))
    }
}
