package com.aiou.agent.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardPairingTest {
    @Test
    fun `qr payload accepts plain mac in case and separator variants`() {
        listOf(
            "AA:BB:CC:DD:EE:FF",
            "aa:bb:cc:dd:ee:ff",
            "AA-BB-CC-DD-EE-FF",
            "aa-bb-cc-dd-ee-ff",
            "AABBCCDDEEFF",
            "aabbccddeeff",
            "AA BB CC DD EE FF",
            "  aa:bb:cc:dd:ee:ff  ",
        ).forEach { raw ->
            assertEquals("应解析 $raw", "AA:BB:CC:DD:EE:FF", PairingQrPayload.parse(raw)?.address)
        }
    }

    @Test
    fun `qr payload accepts aiou uri parameter formats`() {
        listOf(
            "aiou://pair?mac=AA:BB:CC:DD:EE:FF",
            "aiou://pair?mac=aa-bb-cc-dd-ee-ff",
            "aiou://device?addr=AA%3ABB%3ACC%3ADD%3AEE%3AFF",
            "aiou://pair?address=AABBCCDDEEFF",
            "aiou://AA:BB:CC:DD:EE:FF",
            "aiou://pair/AA-BB-CC-DD-EE-FF",
            "AIOU://pair?mac=aabbccddeeff",
        ).forEach { raw ->
            assertEquals("应解析 $raw", "AA:BB:CC:DD:EE:FF", PairingQrPayload.parse(raw)?.address)
        }
    }

    @Test
    fun `qr payload rejects invalid strings`() {
        listOf(
            "",
            "   ",
            "hello",
            "AA:BB:CC:DD:EE",
            "AA:BB:CC:DD:EE:FF:00",
            "GG:BB:CC:DD:EE:FF",
            "AABBCCDDEEFG",
            "00:00:00:00:00:00",
            "FF:FF:FF:FF:FF:FF",
            "aiou://pair?mac=not-a-mac",
            "aiou://pair?foo=AA:BB:CC:DD:EE:FF",
            "https://example.com/?mac=AA:BB:CC:DD:EE:FF",
        ).forEach { raw ->
            assertNull("应拒绝 $raw", PairingQrPayload.parse(raw))
        }
    }

    @Test
    fun `rssi candidate list keeps only AI Fei devices sorted strongest first`() {
        val ranked = BoardCandidates.rank(
            listOf(
                BoardCandidate("AI Fei-AAAAAA", "AA:00:00:00:00:01", -80),
                BoardCandidate("AI Fei-BBBBBB", "AA:00:00:00:00:02", -42),
                BoardCandidate("Mi Band", "AA:00:00:00:00:03", -20),
                BoardCandidate("AI Fei-CCCCCC", "AA:00:00:00:00:04", -66),
                // 同一 MAC 多次广播取最强信号。
                BoardCandidate("AI Fei-BBBBBB", "aa:00:00:00:00:02", -38),
                BoardCandidate("", "AA:00:00:00:00:05", -10),
            ),
        )
        assertEquals(listOf("AA:00:00:00:00:02", "AA:00:00:00:00:04", "AA:00:00:00:00:01"), ranked.map { it.address })
        assertEquals(listOf(-38, -66, -80), ranked.map { it.rssi })
        assertTrue(ranked.all { BoardCandidates.isCandidate(it.name) })
        assertTrue(BoardCandidates.isCandidate("AI Fei-112233"))
        assertTrue(BoardCandidates.isCandidate("AI Fei Bluetooth HID"))
        assertFalse(BoardCandidates.isCandidate("AI Fei"))
        assertFalse(BoardCandidates.isCandidate(null))
        assertFalse(BoardCandidates.isCandidate("AI FeiX"))
        assertTrue(BoardCandidates.isCandidate("AI Fei-"))
    }

    private class FakeBonder(
        private val bondable: Boolean,
        private val alreadyBonded: Boolean = false,
    ) : BluetoothBonder {
        val created = mutableListOf<String>()
        var bondStateCalls = 0

        override fun createBond(address: String): Boolean {
            created += address
            return bondable
        }

        override fun isBonded(address: String): Boolean {
            bondStateCalls++
            return alreadyBonded
        }
    }

    @Test
    fun `already bonded board connects directly without a new bond dialog`() {
        val bonder = FakeBonder(bondable = false, alreadyBonded = true)
        val connected = mutableListOf<String>()
        val controller = BoardPairingController(bonder) { connected += it }
        assertEquals(PairingStart.CONNECTING, controller.onScanned("aiou://pair?mac=aa:bb:cc:dd:ee:ff"))
        assertEquals(listOf("AA:BB:CC:DD:EE:FF"), connected)
        assertTrue(bonder.created.isEmpty())
    }

    @Test
    fun `unbonded board raises the system bond dialog then connects on bond success`() {
        val bonder = FakeBonder(bondable = true)
        val connected = mutableListOf<String>()
        val controller = BoardPairingController(bonder) { connected += it }
        assertEquals(PairingStart.BONDING, controller.onScanned("aa-bb-cc-dd-ee-ff"))
        assertEquals(listOf("AA:BB:CC:DD:EE:FF"), bonder.created)
        assertTrue(connected.isEmpty())

        assertTrue(controller.onBondStateChanged("AA:BB:CC:DD:EE:FF", bonded = true))
        assertEquals(listOf("AA:BB:CC:DD:EE:FF"), connected)
        assertFalse(controller.onBondStateChanged("AA:BB:CC:DD:EE:FF", bonded = false))
    }

    @Test
    fun `invalid payload never calls the bluetooth stack`() {
        val bonder = FakeBonder(bondable = true)
        val connected = mutableListOf<String>()
        val controller = BoardPairingController(bonder) { connected += it }
        assertEquals(PairingStart.INVALID, controller.onScanned("not-a-mac"))
        assertEquals(PairingStart.INVALID, controller.pair("ZZ"))
        assertTrue(bonder.created.isEmpty())
        assertTrue(connected.isEmpty())
    }
}
