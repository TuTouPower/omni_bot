package com.aiou.agent.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceTranscriptTrackerTest {
    @Test
    fun `immediate recognition keeps first result from its own turn`() {
        val tracker = VoiceTranscriptTracker { 1_000L }
        val record = tracker.awaitNext(2_000) { started ->
            started(4)
            tracker.record("其他轮次", 3)
            tracker.record("打开设置", 4)
            tracker.record("下一轮转录", 5)
            true
        }
        assertEquals("打开设置", record?.text)
        assertEquals(1_000L, record?.atMs)
        assertEquals("下一轮转录", tracker.latest()?.text)
    }

    @Test
    fun `await next times out without fabricating a transcript`() {
        val tracker = VoiceTranscriptTracker()
        assertNull(tracker.awaitNext(30) { started ->
            started(2)
            tracker.record("旧轮次", 1)
            true
        })
        assertEquals("旧轮次", tracker.latest()?.text)
        val next = tracker.awaitNext(100) { started ->
            started(3)
            Thread { tracker.record("新轮次", 3) }.start()
            true
        }
        assertEquals("新轮次", next?.text)
    }

    @Test
    fun `blank transcripts are ignored`() {
        val tracker = VoiceTranscriptTracker()
        tracker.record("   ", 1)
        assertNull(tracker.latest())
        tracker.record("有效", 2)
        assertTrue(tracker.latest()?.text == "有效")
    }
}
