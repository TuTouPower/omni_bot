package com.obot.app.agent

import android.Manifest
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Environment
import com.obot.app.api.ApiContactsResult
import com.obot.app.api.ApiFileReadResult
import com.obot.app.api.ApiFilesListResult
import com.obot.app.api.ApiSmsResult
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.io.File

/** t0183 宿主层：受控根目录与通讯录/短信经系统边界替身驱动生产查询。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class StandaloneAgentHostFilesTest {
    private val app get() = RuntimeEnvironment.getApplication()

    private class FakeContactsProvider(
        var rows: List<Pair<String, String>> = emptyList(),
        var returnNullCursor: Boolean = false,
    ) : ContentProvider() {
        override fun onCreate(): Boolean = true
        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor? {
            if (returnNullCursor) return null
            var result = rows
            if (selection != null && !selectionArgs.isNullOrEmpty()) {
                // 按 selection 声明的列逐条匹配参数，模拟系统选择语义。
                val clauses = selection.split(" OR ").map { it.trim() }
                result = result.filter { (name, number) ->
                    clauses.mapIndexedNotNull { index, clause ->
                        val arg = selectionArgs.getOrNull(index)?.trim('%') ?: return@mapIndexedNotNull null
                        when {
                            clause.contains("display_name") -> arg in name
                            // Phone.NUMBER 列实名 data1。
                            clause.contains("data1") -> arg in number
                            else -> null
                        }
                    }.any { it }
                }
            }
            val cursor = MatrixCursor(projection ?: arrayOf("display_name", "number"))
            result.forEach { (name, number) -> cursor.addRow(arrayOf(name, number)) }
            return cursor
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?,
        ): Int = 0
    }

    private class FakeSmsProvider(
        var rows: List<Triple<String, Long, String>> = emptyList(),
    ) : ContentProvider() {
        override fun onCreate(): Boolean = true
        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            val cursor = MatrixCursor(projection ?: arrayOf("address", "date", "body"))
            rows.forEach { (address, date, body) -> cursor.addRow(arrayOf(address, date, body)) }
            return cursor
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?,
        ): Int = 0
    }

    private val contactsProvider = FakeContactsProvider(
        rows = listOf(
            "张三" to "13800000000",
            "无号码联系人" to "",
            "李四" to "13900000000",
            "张五" to "13700000000",
        ),
    )
    private val smsProvider = FakeSmsProvider(
        rows = listOf(
            Triple("10086", 3000L, "验证码AAAA"),
            Triple("10010", 2000L, "验证码BBBB"),
            Triple("106901", 1000L, "验证码CCCC"),
        ),
    )

    @Before
    fun setUp() {
        ShadowContentResolver.registerProviderInternal(
            android.provider.ContactsContract.AUTHORITY,
            contactsProvider,
        )
        ShadowContentResolver.registerProviderInternal(
            "sms",
            smsProvider,
        )
        StandaloneAgentHost.externalStorageManagerChecker = { true }
    }

    @After
    fun tearDown() {
        StandaloneAgentHost.externalStorageManagerChecker = { Environment.isExternalStorageManager() }
    }

    private fun appDownloadDir(): File {
        val dir = app.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)!!
        dir.mkdirs()
        return dir
    }

    private fun publicDownloadDir(): File {
        @Suppress("DEPRECATION")
        val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        dir.mkdirs()
        return dir
    }

    @Test
    fun `app root list and read expose files and reject traversal`() {
        val dir = appDownloadDir()
        File(dir, "hello.txt").writeText("hello-app")
        File(dir, "sub").mkdirs()
        File(dir, "sub/nested.txt").writeText("nested")

        val list = StandaloneAgentHost.listManagedFiles(app, "app", 100)
        assertTrue(list is ApiFilesListResult.Ready)
        val json = (list as ApiFilesListResult.Ready).json
        assertEquals("app", json.getString("root"))
        val entries = json.getJSONArray("entries")
        val names = (0 until entries.length()).map { entries.getJSONObject(it).getString("name") }
        assertTrue(names.contains("hello.txt"))
        assertTrue(names.contains("sub"))

        val read = StandaloneAgentHost.readManagedFile(app, "app/hello.txt")
        assertTrue(read is ApiFileReadResult.Found)
        val found = (read as ApiFileReadResult.Found)
        assertEquals("hello-app", found.stream.readBytes().decodeToString())

        assertTrue(
            StandaloneAgentHost.listManagedFiles(app, "app/../secret", 100)
                is ApiFilesListResult.InvalidPath,
        )
        assertTrue(
            StandaloneAgentHost.readManagedFile(app, "public/../../etc/passwd")
                is ApiFileReadResult.InvalidPath,
        )
        assertTrue(
            StandaloneAgentHost.listManagedFiles(app, "other/x", 100)
                is ApiFilesListResult.InvalidPath,
        )
    }

    @Test
    fun `public root requires all files access for list and read`() {
        val dir = publicDownloadDir()
        File(dir, "pub.txt").writeText("public-bytes")

        StandaloneAgentHost.externalStorageManagerChecker = { false }
        assertEquals(
            ApiFilesListResult.Missing("files_all"),
            StandaloneAgentHost.listManagedFiles(app, "public", 100),
        )
        assertEquals(
            ApiFileReadResult.Missing("files_all"),
            StandaloneAgentHost.readManagedFile(app, "public/pub.txt"),
        )

        StandaloneAgentHost.externalStorageManagerChecker = { true }
        val list = StandaloneAgentHost.listManagedFiles(app, "public", 100)
        assertTrue(list is ApiFilesListResult.Ready)
        val names = (list as ApiFilesListResult.Ready).json.getJSONArray("entries")
            .let { arr -> (0 until arr.length()).map { arr.getJSONObject(it).getString("name") } }
        assertTrue(names.contains("pub.txt"))
    }

    @Test
    fun `write app file lands in app download dir and rejects bad names`() {
        val ok = StandaloneAgentHost.writeAppFile(
            app,
            java.io.ByteArrayInputStream("written".toByteArray()),
            7L,
            "text/plain",
            "written.txt",
        )
        assertTrue(ok.ok)
        assertEquals("written", File(appDownloadDir(), "written.txt").readText())

        val bad = StandaloneAgentHost.writeAppFile(
            app,
            java.io.ByteArrayInputStream("x".toByteArray()),
            1L,
            "text/plain",
            "../evil.txt",
        )
        assertFalse(bad.ok)
        assertEquals("INVALID_FILE_NAME", bad.errorCode)
    }

    @Test
    fun `contacts query gates search and pagination`() {
        assertEquals(
            ApiContactsResult.Missing("contacts_read"),
            StandaloneAgentHost.queryContacts(app, null, 50, 0),
        )

        shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)
        val all = StandaloneAgentHost.queryContacts(app, null, 50, 0)
        assertTrue(all is ApiContactsResult.Ready)
        val allJson = (all as ApiContactsResult.Ready).json
        // 空号码行不计入 total。
        assertEquals(3, allJson.getInt("total"))
        assertEquals(3, allJson.getJSONArray("contacts").length())

        // 空号码行不占分页名额：limit=2 首页仍返回两条真实条目。
        val firstPage = StandaloneAgentHost.queryContacts(app, null, 2, 0)
        val firstPageJson = (firstPage as ApiContactsResult.Ready).json
        val firstPageItems = firstPageJson.getJSONArray("contacts")
        assertEquals(2, firstPageItems.length())
        assertEquals("李四", firstPageItems.getJSONObject(1).getString("name"))

        val first = allJson.getJSONArray("contacts").getJSONObject(0)
        assertEquals("张三", first.getString("name"))
        assertEquals("13800000000", first.getString("number"))

        val filtered = StandaloneAgentHost.queryContacts(app, "张", 50, 0)
        val filteredJson = (filtered as ApiContactsResult.Ready).json
        assertEquals(2, filteredJson.getInt("total"))

        val byNumber = StandaloneAgentHost.queryContacts(app, "39000", 50, 0)
        val byNumberJson = (byNumber as ApiContactsResult.Ready).json
        assertEquals(1, byNumberJson.getInt("total"))
        assertEquals(
            "李四",
            byNumberJson.getJSONArray("contacts").getJSONObject(0).getString("name"),
        )
        assertEquals(
            "13900000000",
            byNumberJson.getJSONArray("contacts").getJSONObject(0).getString("number"),
        )

        val page = StandaloneAgentHost.queryContacts(app, null, 2, 2)
        val pageJson = (page as ApiContactsResult.Ready).json
        assertEquals(1, pageJson.getJSONArray("contacts").length())
    }

    @Test
    fun `sms query gates and paginates in provider order`() {
        assertEquals(
            ApiSmsResult.Missing("sms_read"),
            StandaloneAgentHost.querySms(app, 50, 0),
        )

        shadowOf(app).grantPermissions(Manifest.permission.READ_SMS)
        val firstPage = StandaloneAgentHost.querySms(app, 2, 0)
        assertTrue(firstPage is ApiSmsResult.Ready)
        val firstJson = (firstPage as ApiSmsResult.Ready).json
        assertEquals(3, firstJson.getInt("total"))
        val firstMessages = firstJson.getJSONArray("messages")
        assertEquals(2, firstMessages.length())
        assertEquals("10086", firstMessages.getJSONObject(0).getString("address"))
        assertEquals("验证码AAAA", firstMessages.getJSONObject(0).getString("body"))
        assertEquals(3000L, firstMessages.getJSONObject(0).getLong("date_ms"))

        val secondPage = StandaloneAgentHost.querySms(app, 2, 2)
        val secondJson = (secondPage as ApiSmsResult.Ready).json
        assertEquals(1, secondJson.getJSONArray("messages").length())
    }

    @Test
    fun `pagination clamps limit and files list reports total and truncation`() {
        shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)
        val clamped = StandaloneAgentHost.queryContacts(app, null, 999, -5)
        val clampedJson = (clamped as ApiContactsResult.Ready).json
        assertEquals(200, clampedJson.getInt("limit"))
        assertEquals(0, clampedJson.getInt("offset"))

        val dir = appDownloadDir()
        File(dir, "hello.txt").writeText("hello-app")
        File(dir, "sub").mkdirs()
        val listed = StandaloneAgentHost.listManagedFiles(app, "app", 1)
        val listedJson = (listed as ApiFilesListResult.Ready).json
        assertEquals(1, listedJson.getJSONArray("entries").length())
        assertEquals(2, listedJson.getInt("total"))
        assertTrue(listedJson.getBoolean("truncated"))
    }

    @Test
    fun `app root is permission free while public root follows checker`() {
        val appDir = appDownloadDir()
        File(appDir, "hello.txt").writeText("hello-app")
        val pubDir = publicDownloadDir()
        File(pubDir, "pub.txt").writeText("public-bytes")

        StandaloneAgentHost.externalStorageManagerChecker = { false }
        val appList = StandaloneAgentHost.listManagedFiles(app, "app", 100)
        assertTrue(appList is ApiFilesListResult.Ready)
        val appRead = StandaloneAgentHost.readManagedFile(app, "app/hello.txt")
        assertTrue(appRead is ApiFileReadResult.Found)
        assertEquals(
            "hello-app",
            (appRead as ApiFileReadResult.Found).stream.readBytes().decodeToString(),
        )

        StandaloneAgentHost.externalStorageManagerChecker = { true }
        val pubRead = StandaloneAgentHost.readManagedFile(app, "public/pub.txt")
        assertTrue(pubRead is ApiFileReadResult.Found)
        assertEquals(
            "public-bytes",
            (pubRead as ApiFileReadResult.Found).stream.readBytes().decodeToString(),
        )
    }

    @Test
    fun `write then read back through managed paths`() {
        val written = StandaloneAgentHost.writeAppFile(
            app,
            java.io.ByteArrayInputStream("combo-bytes".toByteArray()),
            11L,
            "text/plain",
            "combo.txt",
        )
        assertTrue(written.ok)
        val read = StandaloneAgentHost.readManagedFile(app, "app/combo.txt")
        assertTrue(read is ApiFileReadResult.Found)
        assertEquals(
            "combo-bytes",
            (read as ApiFileReadResult.Found).stream.readBytes().decodeToString(),
        )
    }

    @Test
    fun `symlink entries pointing outside root are omitted from listing`() {
        val dir = appDownloadDir()
        val outside = File(dir.parentFile, "outside_secret_t0183.txt")
        outside.writeText("secret-outside")
        val link = File(dir, "link_out")
        if (!link.exists()) {
            java.nio.file.Files.createSymbolicLink(link.toPath(), outside.toPath())
        }
        File(dir, "visible.txt").writeText("visible")

        val listed = StandaloneAgentHost.listManagedFiles(app, "app", 100)
        val json = (listed as ApiFilesListResult.Ready).json
        val entries = json.getJSONArray("entries")
        val names = (0 until entries.length()).map { entries.getJSONObject(it).getString("name") }
        val paths = (0 until entries.length()).map { entries.getJSONObject(it).getString("path") }
        assertFalse(names.contains("link_out"))
        assertTrue(paths.none { it.contains("outside_secret") })
        assertTrue(names.contains("visible.txt"))
    }

    @Test
    fun `write app file replaces symlink itself and preserves previous on failure`() {
        val dir = appDownloadDir()
        val victim = File(dir.parentFile, "victim_t0183.txt")
        victim.writeText("victim-original")
        val link = File(dir, "link.txt")
        if (!link.exists()) {
            java.nio.file.Files.createSymbolicLink(link.toPath(), victim.toPath())
        }

        val written = StandaloneAgentHost.writeAppFile(
            app,
            java.io.ByteArrayInputStream("new-data".toByteArray()),
            8L,
            "text/plain",
            "link.txt",
        )
        assertTrue(written.ok)
        assertEquals("victim-original", victim.readText())
        assertFalse(java.nio.file.Files.isSymbolicLink(link.toPath()))
        assertEquals("new-data", link.readText())

        val good = StandaloneAgentHost.writeAppFile(
            app,
            java.io.ByteArrayInputStream("version1".toByteArray()),
            8L,
            "text/plain",
            "note.txt",
        )
        assertTrue(good.ok)
        val failedWrite = StandaloneAgentHost.writeAppFile(
            app,
            java.io.ByteArrayInputStream("abc".toByteArray()),
            99L,
            "text/plain",
            "note.txt",
        )
        assertFalse(failedWrite.ok)
        assertEquals("version1", File(dir, "note.txt").readText())
    }

    @Test
    fun `null contacts cursor surfaces failed instead of empty ready`() {
        shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)
        contactsProvider.returnNullCursor = true
        try {
            val result = StandaloneAgentHost.queryContacts(app, null, 50, 0)
            assertTrue(result is ApiContactsResult.Failed)
        } finally {
            contactsProvider.returnNullCursor = false
        }
    }

    @Test
    fun `unreadable directory surfaces failed instead of empty ready`() {
        val dir = appDownloadDir()
        val locked = File(dir, "noperm_t0183").apply { mkdirs() }
        val posix = java.nio.file.Files.getPosixFilePermissions(locked.toPath())
        try {
            java.nio.file.Files.setPosixFilePermissions(locked.toPath(), emptySet())
            val result = StandaloneAgentHost.listManagedFiles(app, "app/noperm_t0183", 100)
            assertTrue(result is ApiFilesListResult.Failed)
        } finally {
            runCatching { java.nio.file.Files.setPosixFilePermissions(locked.toPath(), posix) }
        }
    }
}
