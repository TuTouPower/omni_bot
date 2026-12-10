package com.aiou.agent.agent

import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeoutException
import java.util.concurrent.TimeUnit

/** 一次离线语音识别终态：识别文本与完成时刻（毫秒时间戳）。 */
internal data class VoiceTranscriptRecord(val text: String, val atMs: Long)

/**
 * 语音转录终态记录与有界等待：开放 API 语音回读共享同一来源。
 * 等待者在触发收音前注册，只有同一收音轮次的首条转录可以完成该请求。
 */
internal class VoiceTranscriptTracker(
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private val lock = Any()
    private var latest: VoiceTranscriptRecord? = null
    private data class Waiter(
        val result: CompletableFuture<VoiceTranscriptRecord> = CompletableFuture(),
        var token: Long? = null,
    )
    private var waiter: Waiter? = null

    fun record(text: String, captureToken: Long) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        synchronized(lock) {
            val record = VoiceTranscriptRecord(clean, clockMs())
            latest = record
            waiter?.takeIf { it.token == captureToken }?.result?.complete(record)
        }
    }

    fun latest(): VoiceTranscriptRecord? = synchronized(lock) { latest }

    fun awaitNext(timeoutMs: Long, start: (onCaptureStarted: (Long) -> Unit) -> Boolean): VoiceTranscriptRecord? {
        if (timeoutMs <= 0L) return null
        val active = synchronized(lock) {
            if (waiter != null) return null
            Waiter().also { waiter = it }
        }
        return try {
            if (!start { token -> synchronized(lock) { active.token = token } }) return null
            active.result.get(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            null
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            null
        } finally {
            synchronized(lock) { if (waiter === active) waiter = null }
        }
    }
}
