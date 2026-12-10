package com.aiou.agent.api

import android.content.Context
import com.aiou.agent.executor.BlePointerPolicy
import com.aiou.agent.executor.SharedPrefsBlePointerPreferenceStore
import com.aiou.agent.ui.ThemeMode
import com.aiou.agent.ui.ThemePreferences
import java.io.File
import java.nio.file.Files
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** t0158：指针/主题审计旧值必须在存储锁内取得，并发 PATCH 与本机 UI 共用同一临界区。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class SettingsAuditConcurrencyTest {

    private class LatchRuntime : EditionTestRuntime() {
        private val lock = Any()
        @Volatile var pointer = "auto"
        @Volatile var theme = "system"
        @Volatile var failPointer = false
        @Volatile var failTheme = false
        @Volatile var widenWindow = false
        private val entered = CountDownLatch(2)

        override fun pointerPolicy(): String = pointer
        override fun themeMode(): String = theme

        override fun replacePointerPolicy(value: String): String? {
            if (failPointer) return null
            return synchronized(lock) {
                if (widenWindow) {
                    entered.countDown()
                    runCatching { entered.await(400, TimeUnit.MILLISECONDS) }
                }
                val previous = pointer
                pointer = value
                previous
            }
        }

        override fun replaceThemeMode(value: String): String? {
            if (failTheme) return null
            return synchronized(lock) {
                val previous = theme
                theme = value
                previous
            }
        }
    }

    private var auditRoot: File? = null

    @After
    fun tearDown() {
        auditRoot?.deleteRecursively()
    }

    private fun newAudit(): Pair<File, ApiAuditLog> {
        val root = Files.createTempDirectory("aiou-settings-audit").toFile()
        auditRoot = root
        return root to ApiAuditLog(root)
    }

    private fun request(body: String) = ApiHttpRequest(
        method = "PATCH",
        path = "/v1/settings",
        query = emptyMap(),
        headers = emptyMap(),
        body = body.toByteArray(),
        remoteAddress = "192.168.1.30",
    )

    private fun changeRows(root: File, field: String): List<Pair<String, String>> {
        val file = File(root, ApiAuditLog.FILE_NAME)
        if (!file.isFile) return emptyList()
        return file.readLines()
            .filter { it.isNotBlank() }
            .map { JSONObject(it) }
            .mapNotNull { entry ->
                val extra = entry.optJSONObject("extra") ?: return@mapNotNull null
                if (extra.optString("change") != field) null else extra.getString("old") to extra.getString("new")
            }
    }

    @Test
    fun `concurrent pointer patches produce a continuous audit chain`() {
        val runtime = LatchRuntime().apply { widenWindow = true }
        val (root, audit) = newAudit()
        val api = OpenApiController(runtime, auditLog = audit, edition = ApiEdition.STANDALONE)
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)
        val futures = listOf("ble_abs", "ble_rel").map { value ->
            pool.submit<Pair<Int, String>> {
                start.await()
                val response = api.handle(request("""{"pointer_policy":"$value"}"""))
                response.status to value
            }
        }
        start.countDown()
        val statuses = futures.map { it.get(10, TimeUnit.SECONDS) }
        pool.shutdown()
        assertTrue(statuses.all { it.first == 200 })

        val rows = changeRows(root, "pointer_policy")
        assertEquals("并发写审计链必须连续：$rows", 2, rows.size)
        assertEquals("auto", rows[0].first)
        assertEquals(rows[0].second, rows[1].first)
        assertEquals(rows[1].second, runtime.pointer)
    }

    @Test
    fun `pointer save failure still audits committed config fields`() {
        val runtime = LatchRuntime().apply { failPointer = true }
        val (root, audit) = newAudit()
        val api = OpenApiController(runtime, auditLog = audit, edition = ApiEdition.STANDALONE)

        val response = api.handle(request("""{"scope_mode":"DEV_TEST","pointer_policy":"ble_abs"}"""))

        assertEquals(500, response.status)
        assertEquals("auto", runtime.pointer)
        assertTrue("已提交配置字段必须补审计行", changeRows(root, "scope_mode").isNotEmpty())
        assertTrue(changeRows(root, "pointer_policy").isEmpty())
    }

    @Test
    fun `theme save failure still audits committed config and pointer fields`() {
        val runtime = LatchRuntime().apply { failTheme = true }
        val (root, audit) = newAudit()
        val api = OpenApiController(runtime, auditLog = audit, edition = ApiEdition.STANDALONE)

        val response = api.handle(
            request("""{"scope_mode":"DEV_TEST","pointer_policy":"ble_abs","theme_mode":"dark"}"""),
        )

        assertEquals(500, response.status)
        assertEquals("ble_abs", runtime.pointer)
        assertEquals("system", runtime.theme)
        assertTrue(changeRows(root, "scope_mode").isNotEmpty())
        assertEquals(listOf("auto" to "ble_abs"), changeRows(root, "pointer_policy"))
        assertTrue(changeRows(root, "theme_mode").isEmpty())
    }

    @Test
    fun `shared prefs replace policy chain stays continuous under concurrency`() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("ble_pointer_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        val store = SharedPrefsBlePointerPreferenceStore(context)
        store.savePolicy(BlePointerPolicy.AUTO)

        assertEquals(BlePointerPolicy.AUTO, store.replacePolicy(BlePointerPolicy.FORCE_ABS))
        store.savePolicy(BlePointerPolicy.AUTO)

        val values = BlePointerPolicy.entries
        val results = Collections.synchronizedList(mutableListOf<Pair<BlePointerPolicy, BlePointerPolicy>>())
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(6)
        val futures = (0 until 6).map { threadIndex ->
            pool.submit {
                start.await()
                repeat(15) { step ->
                    val next = values[(threadIndex + step) % values.size]
                    val previous = store.replacePolicy(next)
                    results += previous to next
                }
            }
        }
        start.countDown()
        futures.forEach { it.get(30, TimeUnit.SECONDS) }
        pool.shutdown()

        val finalValue = store.loadPolicy()
        values.forEach { value ->
            val prevCount = results.count { it.first == value }
            val newCount = results.count { it.second == value }
            val delta = prevCount - newCount
            val expected = when {
                value == BlePointerPolicy.AUTO && finalValue != value -> 1
                value == finalValue && finalValue != BlePointerPolicy.AUTO -> -1
                else -> 0
            }
            assertEquals("链连续性在 $value 不成立", expected, delta)
        }
        assertFalse(results.isEmpty())
    }

    @Test
    fun `theme replaceAndApply returns previous mode`() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("omni_ui_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        try {
            assertEquals(ThemeMode.SYSTEM, ThemePreferences.replaceAndApply(context, ThemeMode.DARK))
            assertEquals(ThemeMode.DARK, ThemePreferences.load(context))
            assertEquals(ThemeMode.DARK, ThemePreferences.replaceAndApply(context, ThemeMode.SYSTEM))
            assertEquals(ThemeMode.SYSTEM, ThemePreferences.load(context))
        } finally {
            ThemePreferences.saveAndApply(context, ThemeMode.SYSTEM)
        }
    }
}
