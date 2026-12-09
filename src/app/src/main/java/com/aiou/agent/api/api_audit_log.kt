package com.aiou.agent.api

import java.io.File
import java.time.Instant
import org.json.JSONObject

/**
 * 开放 API 审计：每个请求追加一行 JSONL，仅记录方法、路径、状态、来源、体积与耗时。
 * 绝不记录 Bearer Token、请求体、密码或模型密钥。超过 2 MiB 时轮转一次保留历史。
 */
internal class ApiAuditLog(
    private val root: File?,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val lock = Any()

    fun append(
        remoteAddress: String,
        method: String,
        path: String,
        status: Int,
        requestBytes: Int,
        elapsedMs: Long,
    ) {
        val dir = root ?: return
        synchronized(lock) {
            runCatching {
                dir.mkdirs()
                val file = File(dir, FILE_NAME)
                if (file.isFile && file.length() > MAX_BYTES) {
                    val rotated = File(dir, "$FILE_NAME.1")
                    if (rotated.exists()) rotated.delete()
                    file.renameTo(rotated)
                }
                file.appendText(
                    JSONObject()
                        .put("at", Instant.ofEpochMilli(clock()).toString())
                        .put("remote", remoteAddress)
                        .put("method", method)
                        .put("path", sanitizePath(path))
                        .put("status", status)
                        .put("bytes", requestBytes)
                        .put("elapsed_ms", elapsedMs)
                        .toString() + "\n",
                    Charsets.UTF_8,
                )
            }
        }
    }

    private fun sanitizePath(path: String): String =
        path.substringBefore('?').takeIf { it.startsWith("/") }?.take(MAX_PATH_CHARS) ?: "/invalid"

    companion object {
        const val DIRECTORY = "api_audit"
        const val FILE_NAME = "audit.jsonl"
        private const val MAX_BYTES = 2L * 1024 * 1024
        private const val MAX_PATH_CHARS = 512
    }
}

/** 固定窗口限流：默认每来源每分钟 120 次，超限返回 429。 */
internal class ApiRateLimiter(
    private val maxRequests: Int = DEFAULT_MAX_REQUESTS,
    private val windowMs: Long = DEFAULT_WINDOW_MS,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private data class Bucket(val windowStart: Long, var count: Int)

    private val lock = Any()
    private val buckets = mutableMapOf<String, Bucket>()

    fun allow(key: String): Boolean = synchronized(lock) {
        val now = clock()
        if (buckets.size > MAX_SOURCES) {
            buckets.entries.removeIf { now - it.value.windowStart > windowMs }
        }
        val bucket = buckets[key]
        if (bucket == null || now - bucket.windowStart >= windowMs) {
            buckets[key] = Bucket(now, 1)
            return true
        }
        if (bucket.count >= maxRequests) return false
        bucket.count += 1
        true
    }

    companion object {
        const val DEFAULT_MAX_REQUESTS = 120
        const val DEFAULT_WINDOW_MS = 60_000L
        private const val MAX_SOURCES = 2_048
    }
}
