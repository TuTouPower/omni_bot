package com.aiou.agent.agent

import android.content.ContentProvider
import android.content.ContentValues
import android.content.UriMatcher
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

/**
 * t0156：宿主 MediaStore 上传/回读/删除、断流孤儿清理与单槽并发。
 * Robolectric 无 MediaStore 提供者，注册内存版假提供者驱动生产宿主路径。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class FileUploadMediaStoreTest {

    private val context get() = RuntimeEnvironment.getApplication()

    private class FakeMediaProvider : ContentProvider() {
        data class Row(val values: MutableMap<String, Any?>, val file: File)

        private val matcher = UriMatcher(UriMatcher.NO_MATCH).apply {
            addURI("media", "external/downloads", 1)
            addURI("media", "external/downloads/#", 2)
            addURI("media", "external/images/media", 3)
            addURI("media", "external/images/media/#", 4)
            addURI("media", "external/video/media", 5)
            addURI("media", "external/video/media/#", 6)
        }
        private val rows = linkedMapOf<Pair<Uri, Long>, Row>()
        private var nextId = 1L
        var failUpdates: Boolean = false

        private fun collectionOf(uri: Uri): Uri = when (matcher.match(uri)) {
            1, 2 -> Uri.parse("content://media/external/downloads")
            3, 4 -> Uri.parse("content://media/external/images/media")
            5, 6 -> Uri.parse("content://media/external/video/media")
            else -> throw IllegalArgumentException("unknown uri: $uri")
        }

        override fun onCreate(): Boolean = true

        override fun insert(uri: Uri, values: ContentValues?): Uri {
            val collection = collectionOf(uri)
            val id = nextId++
            val stored = mutableMapOf<String, Any?>()
            values?.keySet()?.forEach { key -> stored[key] = values.get(key) }
            // 镜像真实 MediaProvider 同名唯一化：display_name 冲突时追加 (n)。
            val requested = stored["_display_name"] as? String
            if (requested != null) {
                val existing = rows.values.mapNotNull { it.values["_display_name"] as? String }.toSet()
                if (requested in existing) {
                    val dot = requested.lastIndexOf('.')
                    val stem = if (dot > 0) requested.substring(0, dot) else requested
                    val ext = if (dot > 0) requested.substring(dot) else ""
                    var n = 1
                    var candidate = "$stem ($n)$ext"
                    while (candidate in existing) {
                        n++
                        candidate = "$stem ($n)$ext"
                    }
                    stored["_display_name"] = candidate
                }
            }
            stored["_id"] = id
            stored["date_added"] = System.currentTimeMillis() / 1000
            stored["owner_package_name"] = context?.packageName ?: "com.aiou.agent"
            val file = File.createTempFile("fake_media_$id", ".bin")
            rows[collection to id] = Row(stored, file)
            return android.content.ContentUris.withAppendedId(collection, id)
        }

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            val columns = projection?.toList() ?: listOf("_id")
            val cursor = MatrixCursor(columns.toTypedArray())
            val matched = matchedRows(uri, selection, selectionArgs)
            val sorted = if (sortOrder?.contains("DESC") == true) {
                matched.sortedByDescending { (it.second.values["date_added"] as? Number)?.toLong() ?: 0L }
            } else {
                matched
            }
            val limit = Regex("LIMIT\\s+(\\d+)").find(sortOrder.orEmpty())?.groupValues?.get(1)?.toIntOrNull()
            sorted.take(limit ?: sorted.size).forEach { (_, row) ->
                cursor.addRow(columns.map { column ->
                    when (column) {
                        "_size" -> row.file.length()
                        else -> row.values[column]
                    }
                })
            }
            return cursor
        }

        private fun matchedRows(
            uri: Uri,
            selection: String?,
            selectionArgs: Array<out String>?,
        ): List<Pair<Uri, Row>> {
            val collection = collectionOf(uri)
            val itemId = if (matcher.match(uri) % 2 == 0) android.content.ContentUris.parseId(uri) else null
            return rows.entries
                .filter { (key, _) -> key.first == collection && (itemId == null || key.second == itemId) }
                .filter { (_, row) ->
                    if (selection?.contains("owner_package_name") == true) {
                        row.values["owner_package_name"] == selectionArgs?.firstOrNull()
                    } else {
                        true
                    }
                }
                .map { (key, row) -> key.first to row }
        }

        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int {
            if (failUpdates) return 0
            val matched = matchedRows(uri, selection, selectionArgs)
            matched.forEach { (_, row) -> values?.keySet()?.forEach { key -> row.values[key] = values.get(key) } }
            return matched.size
        }

        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
            val matched = matchedRows(uri, selection, selectionArgs)
            matched.forEach { (_, row) -> runCatching { row.file.delete() } }
            val keys = rows.entries.filter { (_, row) -> matched.any { it.second === row } }.map { it.key }
            keys.forEach { rows.remove(it) }
            return keys.size
        }

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            val row = matchedRows(uri, null, null).firstOrNull()?.second
                ?: throw java.io.FileNotFoundException("no row for $uri")
            val flags = if (mode.contains("w")) {
                ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE
            } else {
                ParcelFileDescriptor.MODE_READ_ONLY
            }
            return ParcelFileDescriptor.open(row.file, flags)
        }

        override fun getType(uri: Uri): String = "*/*"
    }

    @Before
    fun setUp() {
        val provider = FakeMediaProvider()
        val info = android.content.pm.ProviderInfo().apply {
            authority = "media"
            packageName = context.packageName
            name = FakeMediaProvider::class.java.name
        }
        provider.attachInfo(context, info)
        ShadowContentResolver.registerProviderInternal("media", provider)
    }

    private fun downloadNames(): List<String> {
        val names = mutableListOf<String>()
        context.contentResolver.query(
            android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            arrayOf(android.provider.MediaStore.MediaColumns.DISPLAY_NAME),
            null, null, null,
        )?.use { cursor ->
            while (cursor.moveToNext()) names += cursor.getString(0).orEmpty()
        }
        return names
    }

    @Test
    fun `upload png lands in downloads and reads back by content uri`() {
        val bytes = byteArrayOf(9, 8, 7, 6, 5)
        val result = StandaloneAgentHost.uploadFile(
            context, ByteArrayInputStream(bytes), bytes.size.toLong(), "image/png", "host_probe.png",
        )
        assertTrue("上传应成功: $result", result.ok)
        assertEquals("host_probe.png", result.displayName)
        assertEquals(bytes.size.toLong(), result.sizeBytes)
        assertTrue(downloadNames().contains("host_probe.png"))

        val roundTripped = context.contentResolver.openInputStream(Uri.parse(result.contentUri))!!.readBytes()
        assertTrue(roundTripped.contentEquals(bytes))

        // 下载文件无删除端点（非范围）：以 content resolver 直删收尾本用例的替身行。
        context.contentResolver.delete(Uri.parse(result.contentUri), null, null)
        assertFalse(downloadNames().contains("host_probe.png"))
    }

    @Test
    fun `same name upload is stored independently with actual display name`() {
        val first = StandaloneAgentHost.uploadFile(
            context, ByteArrayInputStream(byteArrayOf(1)), 1L, "application/pdf", "dup.pdf",
        )
        val second = StandaloneAgentHost.uploadFile(
            context, ByteArrayInputStream(byteArrayOf(2)), 1L, "application/pdf", "dup.pdf",
        )
        assertTrue(first.ok)
        assertTrue(second.ok)
        assertEquals("dup.pdf", first.displayName)
        assertEquals("dup (1).pdf", second.displayName)
        assertTrue(downloadNames().containsAll(listOf("dup.pdf", "dup (1).pdf")))
    }

    @Test
    fun `invalid declared length and file names are rejected before insert`() {
        val noLength = StandaloneAgentHost.uploadFile(
            context, ByteArrayInputStream(byteArrayOf(1)), 0L, "application/pdf", "a.pdf",
        )
        assertEquals("INVALID_CONTENT_LENGTH", noLength.errorCode)

        for (bad in listOf("dir/a.pdf", "..", "bad\u007Fname.pdf", "bad\u0085name.pdf")) {
            val result = StandaloneAgentHost.uploadFile(
                context, ByteArrayInputStream(byteArrayOf(1)), 1L, "application/pdf", bad,
            )
            assertEquals("文件名应拒绝: $bad", "INVALID_FILE_NAME", result.errorCode)
        }
        assertFalse(downloadNames().contains("a.pdf"))
    }

    @Test
    fun `clean short read against declared length deletes the row`() {
        val result = StandaloneAgentHost.uploadFile(
            context, ByteArrayInputStream(byteArrayOf(1, 2, 3)), 100L, "application/zip", "host_short.zip",
        )
        assertFalse(result.ok)
        assertEquals("FILE_WRITE_FAILED", result.errorCode)
        assertFalse("短读残留行应已清理", downloadNames().contains("host_short.zip"))
    }

    @Test
    fun `pending publish acknowledgement failure deletes the row`() {
        val provider = FakeMediaProvider()
        val info = android.content.pm.ProviderInfo().apply {
            authority = "media"
            packageName = context.packageName
            name = FakeMediaProvider::class.java.name
        }
        provider.attachInfo(context, info)
        provider.failUpdates = true
        ShadowContentResolver.registerProviderInternal("media", provider)
        try {
            val result = StandaloneAgentHost.uploadFile(
                context, ByteArrayInputStream(byteArrayOf(1, 2)), 2L, "application/pdf", "host_nopub.pdf",
            )
            assertFalse(result.ok)
            assertEquals("FILE_WRITE_FAILED", result.errorCode)
            assertFalse("发布失败行应已清理", downloadNames().contains("host_nopub.pdf"))
        } finally {
            provider.failUpdates = false
        }
    }

    private class ExplodingStream(private val head: ByteArray) : InputStream() {
        private var offset = 0
        override fun read(buffer: ByteArray, off: Int, len: Int): Int {
            if (offset >= head.size) throw java.io.IOException("simulated disconnect")
            val n = minOf(len, head.size - offset)
            System.arraycopy(head, offset, buffer, off, n)
            offset += n
            return n
        }

        override fun read(): Int {
            val one = ByteArray(1)
            val n = read(one, 0, 1)
            return if (n < 0) -1 else one[0].toInt() and 0xFF
        }
    }

    @Test
    fun `interrupted upload leaves no orphan row`() {
        val result = StandaloneAgentHost.uploadFile(
            context, ExplodingStream(byteArrayOf(1, 2, 3)), 100L, "application/zip", "host_orphan.zip",
        )
        assertFalse(result.ok)
        assertFalse("中断残留行应已清理", downloadNames().contains("host_orphan.zip"))
    }

    private class BlockingStream(private val entered: CountDownLatch, private val release: CountDownLatch) : InputStream() {
        private var first = true
        override fun read(buffer: ByteArray, off: Int, len: Int): Int {
            if (first) {
                first = false
                entered.countDown()
                release.await(10, TimeUnit.SECONDS)
            }
            return -1
        }

        override fun read(): Int {
            val one = ByteArray(1)
            val n = read(one, 0, 1)
            return if (n < 0) -1 else one[0].toInt() and 0xFF
        }
    }

    @Test
    fun `second concurrent upload is rejected busy while first holds the slot`() {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val first = Thread {
            StandaloneAgentHost.uploadFile(
                context, BlockingStream(entered, release), 1024L, "application/zip", "host_slow.zip",
            )
        }
        first.start()
        try {
            assertTrue("首个上传应进入拷贝", entered.await(5, TimeUnit.SECONDS))
            val second = StandaloneAgentHost.uploadFile(
                context, ByteArrayInputStream(byteArrayOf(1)), 1L, "application/zip", "host_second.zip",
            )
            assertFalse(second.ok)
            assertEquals("BUSY", second.errorCode)
        } finally {
            release.countDown()
            first.join(5_000)
        }
        assertFalse(downloadNames().contains("host_slow.zip"))
    }
}
