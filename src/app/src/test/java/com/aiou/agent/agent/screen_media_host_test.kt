package com.aiou.agent.agent

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** t0151：亮屏决策矩阵、媒体流拷贝上限与保活开关持久化（宿主层）。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class ScreenMediaHostTest {

    @After
    fun tearDown() {
        StandaloneAgentHost.releaseKeepAwakeLock()
    }

    @Test
    fun `wake decision matrix secure always blocks swipe`() {
        // 安全锁恒拒绝（不下发手势）
        assertEquals(
            "LOCKED_SECURITY_REQUIRED",
            StandaloneAgentHost.wakeDecision(interactive = true, locked = true, secure = true, dismissSwipe = true),
        )
        assertEquals(
            "LOCKED_SECURITY_REQUIRED",
            StandaloneAgentHost.wakeDecision(interactive = false, locked = true, secure = true, dismissSwipe = false),
        )
        // 无安全锁滑动锁 + dismiss -> 尝试上滑
        assertEquals(
            "ATTEMPT_SWIPE",
            StandaloneAgentHost.wakeDecision(interactive = true, locked = true, secure = false, dismissSwipe = true),
        )
        // 无安全锁滑动锁但不要求划除 -> 亮屏即止
        assertEquals(
            "WOKE_LOCKED",
            StandaloneAgentHost.wakeDecision(interactive = true, locked = true, secure = false, dismissSwipe = false),
        )
        assertEquals(
            "WOKE_LOCKED",
            StandaloneAgentHost.wakeDecision(interactive = false, locked = true, secure = false, dismissSwipe = false),
        )
        // 熄屏锁定 + 无安全锁 + 要求上滑：唤醒后同样尝试上滑（组合补格）
        assertEquals(
            "ATTEMPT_SWIPE",
            StandaloneAgentHost.wakeDecision(interactive = false, locked = true, secure = false, dismissSwipe = true),
        )
        // 已亮屏未锁
        assertEquals(
            "AWAKE",
            StandaloneAgentHost.wakeDecision(interactive = true, locked = false, secure = false, dismissSwipe = true),
        )
    }

    @Test
    fun `copyMediaBounded copies within limit and rejects overflow`() {
        val out = ByteArrayOutputStream()
        val written = StandaloneAgentHost.copyMediaBounded(
            ByteArrayInputStream(byteArrayOf(1, 2, 3, 4, 5)), out, maxBytes = 5,
        )
        assertEquals(5L, written)
        assertEquals(5, out.size())

        try {
            StandaloneAgentHost.copyMediaBounded(
                ByteArrayInputStream(byteArrayOf(1, 2, 3, 4, 5, 6)), ByteArrayOutputStream(), maxBytes = 5,
            )
            fail("超限应抛 TOO_LARGE")
        } catch (expected: IllegalStateException) {
            assertEquals("TOO_LARGE", expected.message)
        }
    }

    @Test
    fun `keep awake setting persists across store reload`() {
        // 持久化面经 LocalAgentStore 内存秘密替身验证（AndroidKeyStore 在 Robolectric 不可用）；
        // 宿主 setKeepAwake 的落盘路径即此 updateConfig，唤醒锁持有由真机 dumpsys 实证。
        val context = RuntimeEnvironment.getApplication()
        val secrets = InMemorySecretStore()
        assertTrue(
            LocalAgentStore(context, secrets).updateConfig { it.copy(keepAwakeEnabled = true) } != null,
        )
        assertTrue(LocalAgentStore(context, secrets).loadConfig().keepAwakeEnabled)
        assertTrue(
            LocalAgentStore(context, secrets).updateConfig { it.copy(keepAwakeEnabled = false) } != null,
        )
        assertFalse(LocalAgentStore(context, secrets).loadConfig().keepAwakeEnabled)
    }
}
