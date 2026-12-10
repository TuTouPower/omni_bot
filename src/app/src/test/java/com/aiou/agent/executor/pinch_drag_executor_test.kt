package com.aiou.agent.executor

import com.aiou.agent.bridge.BleHidClient
import com.aiou.agent.bridge.HidTransport
import com.aiou.agent.bridge.LinkState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** t0148：pinch / double_tap / drag 在 PointerExecutor 三路径上的分派、拒绝与急停语义。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class PinchDragExecutorTest {

    private class FakeTransport(
        var mode: String = "usb_abs",
        var rejectPinch: Boolean = false,
        var rejectDrag: Boolean = false,
    ) : HidTransport {
        var state = LinkState.CONNECTED
        val sent = mutableListOf<String>()

        override fun write(line: String): String {
            if (line.startsWith("hello ")) return "ok hello"
            val id = line.substringBefore(' ')
            val command = line.substringAfter(' ')
            sent.add(command)
            return when {
                command == "status" ->
                    """$id ok {"mode":"$mode","usb":"${if (mode == "usb_abs") "ok" else "asleep"}","ble":"${if (mode == "usb_abs") "unavailable" else "ok"}","ble_abs":true,"path_guard":true,"keyboard":false}"""
                rejectPinch && command.contains(" pinch ") -> "$id err unknown command"
                rejectDrag && command.contains(" drag ") -> "$id err unknown command"
                else -> "$id ok"
            }
        }

        override fun state(): LinkState = state

        override fun close() {
            state = LinkState.DISCONNECTED
        }
    }

    private fun fixture(
        mode: String = "usb_abs",
        rejectPinch: Boolean = false,
        rejectDrag: Boolean = false,
        sleeper: (Long) -> Unit = { },
    ): Triple<FakeTransport, BleHidClient, PointerExecutor> {
        val transport = FakeTransport(mode = mode, rejectPinch = rejectPinch, rejectDrag = rejectDrag)
        val client = BleHidClient(transport, "token", 8)
        client.connect()
        val executor = PointerExecutor(
            client = client,
            sleeper = sleeper,
            systemBleHidReadyProvider = { true },
        )
        return Triple(transport, client, executor)
    }

    @Test
    fun `pinch sends guarded symmetric spacing on absolute paths`() {
        val (usbTransport, _, usbExecutor) = fixture(mode = "usb_abs")
        usbExecutor.pinch(500, 500, directionIn = true, magnitude = "short")
        assertEquals("in_mode usb_abs pinch 16384 16384 3000 1500 300", usbTransport.sent.last())

        val (bleTransport, _, bleExecutor) = fixture(mode = "ble_abs")
        bleExecutor.pinch(500, 250, directionIn = false, magnitude = "long")
        assertEquals("in_mode ble_abs pinch 16384 8192 3000 7500 600", bleTransport.sent.last())
    }

    @Test
    fun `pinch on ble_rel is typed unsupported and sends nothing`() {
        val (transport, _, executor) = fixture(mode = "ble_rel")
        try {
            executor.pinch(500, 500, directionIn = true, magnitude = "short")
            fail("ble_rel pinch 应类型化拒绝")
        } catch (expected: ActionUnsupportedException) {
            assertTrue(expected.message!!.contains("ble_rel"))
        }
        assertTrue(transport.sent.none { it.contains("pinch") })
    }

    @Test
    fun `pinch against old firmware unknown command maps to unsupported`() {
        val (_, _, executor) = fixture(mode = "usb_abs", rejectPinch = true)
        try {
            executor.pinch(500, 500, directionIn = false, magnitude = "short")
            fail("旧固件 pinch 应映射为不支持")
        } catch (expected: ActionUnsupportedException) {
            assertTrue(expected.message!!.contains("不支持"))
        }
    }

    @Test
    fun `pinch invalid magnitude is unsupported before any send`() {
        val (transport, _, executor) = fixture(mode = "usb_abs")
        try {
            executor.pinch(500, 500, directionIn = true, magnitude = "huge")
            fail("非法 magnitude 应拒绝")
        } catch (expected: ActionUnsupportedException) {
            assertTrue(expected.message!!.contains("magnitude"))
        }
        assertTrue(transport.sent.isEmpty())
    }

    @Test
    fun `double tap sends two taps with bounded interval on both paths`() {
        val sleeps = mutableListOf<Long>()
        val (usbTransport, _, usbExecutor) = fixture(mode = "usb_abs", sleeper = { sleeps += it })
        usbExecutor.doubleTap(500, 250, intervalMs = 110)
        assertEquals(
            listOf("in_mode usb_abs tap 16384 8192", "in_mode usb_abs tap 16384 8192"),
            usbTransport.sent.filter { it.contains(" tap ") },
        )
        assertEquals(110L, sleeps.sum())

        val (relTransport, _, relExecutor) = fixture(mode = "ble_rel")
        relExecutor.doubleTap(500, 500, intervalMs = 110)
        assertEquals(2, relTransport.sent.count { it == "in_mode ble_rel click" })
    }

    @Test
    fun `double tap emergency stop during interval aborts second tap`() {
        val sleeps = mutableListOf<Long>()
        lateinit var client: BleHidClient
        var stopped = false
        val (transport, created, executor) = fixture(mode = "usb_abs") { ms ->
            sleeps += ms
            if (!stopped) {
                stopped = true
                client.emergencyStop()
            }
        }
        client = created
        try {
            executor.doubleTap(500, 500, intervalMs = 200)
            fail("间隔内急停应中止第二次点击")
        } catch (expected: ExecutorAborted) {
            assertTrue(expected.message!!.contains("急停"))
        }
        assertEquals(1, transport.sent.count { it.contains(" tap ") })
    }

    @Test
    fun `drag sends single continuous firmware drag on absolute path`() {
        val (transport, _, executor) = fixture(mode = "usb_abs")
        executor.drag(100, 100, 500, 500, holdMs = 450, durationMs = 600)
        assertEquals(
            "in_mode usb_abs drag 3277 3277 16384 16384 450 600",
            transport.sent.last(),
        )
    }

    @Test
    fun `drag on ble_rel presses holds moves and releases exactly once at the end`() {
        val (transport, _, executor) = fixture(mode = "ble_rel")
        executor.drag(100, 100, 500, 500, holdMs = 450, durationMs = 600)
        val pressIndex = transport.sent.indexOf("in_mode ble_rel press")
        val releaseIndex = transport.sent.lastIndexOf("in_mode ble_rel release")
        assertTrue("应先 press 再 release，实际=${transport.sent}", pressIndex >= 0 && releaseIndex > pressIndex)
        assertEquals(1, transport.sent.count { it == "in_mode ble_rel release" })
        val between = transport.sent.subList(pressIndex + 1, releaseIndex)
        assertTrue("press 与 release 之间应为移动帧，实际=$between", between.any { it.startsWith("in_mode ble_rel move ") })
        assertTrue("拖拽中途不得抬指，实际=$between", between.none { it.contains("release") })
    }

    @Test
    fun `drag against old firmware unknown command maps to unsupported`() {
        val (_, _, executor) = fixture(mode = "usb_abs", rejectDrag = true)
        try {
            executor.drag(100, 100, 500, 500, holdMs = 450, durationMs = 600)
            fail("旧固件 drag 应映射为不支持")
        } catch (expected: ActionUnsupportedException) {
            assertTrue(expected.message!!.contains("不支持"))
        }
    }
}
