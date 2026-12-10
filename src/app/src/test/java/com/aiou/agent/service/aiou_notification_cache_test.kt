package com.aiou.agent.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** t0151：通知内存环形缓存的有界淘汰与过滤查询（纯内存，不落盘）。 */
class AiOuNotificationCacheTest {

    @Before
    fun setUp() {
        AiOuNotificationCache.clear()
    }

    private fun record(id: Int, pkg: String, atMs: Long, text: String = "t$id") =
        AiOuNotificationRecord(id = id, packageName = pkg, title = "标题$id", text = text, postedAtMs = atMs)

    @Test
    fun `query returns newest first filtered by package and since`() {
        AiOuNotificationCache.add(record(1, "com.tencent.mm", 100L))
        AiOuNotificationCache.add(record(2, "com.other.app", 200L))
        AiOuNotificationCache.add(record(3, "com.tencent.mm", 300L))

        assertEquals(listOf(3, 2, 1), AiOuNotificationCache.query(null, null, 10).map { it.id })
        assertEquals(listOf(3, 1), AiOuNotificationCache.query("com.tencent.mm", null, 10).map { it.id })
        assertEquals(listOf(3, 2), AiOuNotificationCache.query(null, 200L, 10).map { it.id })
        assertEquals(listOf(3), AiOuNotificationCache.query(null, null, 1).map { it.id })
    }

    @Test
    fun `capacity evicts oldest entries`() {
        repeat(AiOuNotificationCache.CAPACITY + 20) { index ->
            AiOuNotificationCache.add(record(index, "com.example.app", index.toLong()))
        }
        assertEquals(AiOuNotificationCache.CAPACITY, AiOuNotificationCache.size())
        val all = AiOuNotificationCache.query(null, null, AiOuNotificationCache.CAPACITY)
        assertEquals(AiOuNotificationCache.CAPACITY - 1 + 20, all.first().id)
        assertTrue(all.none { it.id < 20 })
    }

    @Test
    fun `concurrent adds stay bounded and queries stay consistent`() {
        val threads = (0 until 4).map { threadIndex ->
            Thread {
                repeat(250) { index ->
                    AiOuNotificationCache.add(
                        record(threadIndex * 1000 + index, "com.example.$threadIndex", index.toLong()),
                    )
                    AiOuNotificationCache.query(null, null, 10)
                }
            }
        }
        threads.forEach { it.start() }
        threads.forEach { it.join() }
        assertEquals(AiOuNotificationCache.CAPACITY, AiOuNotificationCache.size())
        val all = AiOuNotificationCache.query(null, null, AiOuNotificationCache.CAPACITY)
        assertEquals(AiOuNotificationCache.CAPACITY, all.size)
        assertTrue(all.zipWithNext().all { (a, b) -> a.postedAtMs >= b.postedAtMs })
    }

    @Test
    fun `clear empties the cache`() {
        AiOuNotificationCache.add(record(1, "com.example.app", 1L))
        AiOuNotificationCache.clear()
        assertEquals(0, AiOuNotificationCache.size())
        assertTrue(AiOuNotificationCache.query(null, null, 10).isEmpty())
    }
}
