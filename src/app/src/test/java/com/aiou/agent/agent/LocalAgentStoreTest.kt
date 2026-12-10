package com.aiou.agent.agent

import java.util.Collections
import java.util.concurrent.BrokenBarrierException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class LocalAgentStoreTest {
    private class FakeSecrets : SecretStore {
        val values = mutableMapOf<String, String>()
        override fun read(key: String): String? = values[key]
        override fun write(key: String, value: String) { values[key] = value }
    }

    @Test
    fun `task history persists and is bounded by count and age`() {
        val context = RuntimeEnvironment.getApplication()
        val store = LocalAgentStore(context, FakeSecrets())
        val now = 100_000L
        val old = TaskRecord("old", "旧任务", "finished", createdAtMs = now - 31L * 24 * 60 * 60 * 1000)
        val fresh = TaskRecord("new", "新任务", "ask_user", createdAtMs = now)
        store.append(old, now)
        store.append(fresh, now)

        val records = store.loadRecords()
        assertEquals(listOf("new"), records.map { it.id })
        assertEquals("ask_user", records.first().status)
    }

    @Test
    fun `concurrent device field updates cannot roll each other back`() {
        val context = RuntimeEnvironment.getApplication()
        // 每轮都在窗口观察点强制两线程同时进入读-改-写窗口（`beforePersist` 位于锁内、落盘前）：
        // 锁生效时另一方进不来，屏障超时后由 BrokenBarrierException 立即放行；锁失效时两方都拿旧快照
        // 提交，逐轮断言随即变红，不再依赖「最后一轮恰好交错」的调度巧合。
        val windowGate = CyclicBarrier(2)
        val store = LocalAgentStore(context, FakeSecrets()) {
            try {
                windowGate.await(500, TimeUnit.MILLISECONDS)
            } catch (_: TimeoutException) {
                // 锁内单线程无法汇合：说明互斥生效，按串行继续。
            } catch (_: BrokenBarrierException) {
                // 上一轮已判定为串行，屏障处于破损状态，直接放行。
            }
        }
        store.saveConfig(store.deviceConfig().copy(deviceName = "N0", deviceGroup = "G0"))

        val rounds = 4
        val start = CountDownLatch(1)
        val roundSync = CyclicBarrier(2)
        val failures = Collections.synchronizedList(mutableListOf<String>())
        fun verify(round: Int) {
            val snapshot = store.loadConfig()
            if (snapshot.deviceName != "#${round + 1}号机") {
                failures += "第 ${round + 1} 轮改名被回滚：${snapshot.deviceName}"
            }
            if (snapshot.deviceGroup != "G${round + 1}") {
                failures += "第 ${round + 1} 轮编组被回滚：${snapshot.deviceGroup}"
            }
        }

        val pool = Executors.newFixedThreadPool(2)
        try {
            val rename = pool.submit {
                start.await()
                repeat(rounds) { round ->
                    store.updateConfig { it.copy(deviceName = "#${round + 1}号机") }
                    roundSync.await()
                    verify(round)
                    roundSync.await()
                }
            }
            val regroup = pool.submit {
                start.await()
                repeat(rounds) { round ->
                    store.updateConfig { it.copy(deviceGroup = "G${round + 1}") }
                    roundSync.await()
                    verify(round)
                    roundSync.await()
                }
            }
            start.countDown()
            rename.get()
            regroup.get()
        } finally {
            pool.shutdownNow()
        }
        // 两个线程都各自更新单字段：每一轮结束时两个字段都必须是本轮写入值，任何一方都不得把对方回滚成旧值。
        assertTrue(failures.joinToString(), failures.isEmpty())
        val final = store.loadConfig()
        assertEquals("#${rounds}号机", final.deviceName)
        assertEquals("G$rounds", final.deviceGroup)
    }

    @Test
    fun `config update applies only touched fields on the latest snapshot`() {
        val context = RuntimeEnvironment.getApplication()
        val store = LocalAgentStore(context, FakeSecrets())
        store.saveConfig(store.deviceConfig().copy(deviceName = "A", riskGuardEnabled = true, apiPort = 19000))
        // 模拟并发端点先写入的风险开关，随后另一端点只改分组：不得把开关回滚成旧值。
        store.saveConfig(store.loadConfig().copy(riskGuardEnabled = false))

        val updated = store.updateConfig { it.copy(deviceGroup = "G") }
        assertNotNull(updated)
        assertEquals("G", updated!!.deviceGroup)
        assertEquals("A", updated.deviceName)
        assertEquals(19000, updated.apiPort)
        assertFalse("只改分组的更新不得回滚已写入的风险开关", store.loadConfig().riskGuardEnabled)
        assertEquals("G", store.loadConfig().deviceGroup)

        // transform 返回 null：参数不合法，必须放弃写入。
        val before = store.loadConfig()
        assertNull(store.updateConfig { null })
        assertEquals(before, store.loadConfig())
    }

}
