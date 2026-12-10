package com.aiou.agent.api

import org.junit.Assert.assertEquals
import org.junit.Test

class OpenApiEndpointsTest {
    @Test
    fun `recommended urls skip cellular usb and bluetooth interfaces`() {
        val interfaces = listOf(
            "rmnet_data0" to listOf("10.0.0.2"),
            "ccmni0" to listOf("10.0.0.3"),
            "wwan0" to listOf("10.0.0.4"),
            "tun0" to listOf("172.19.0.1"),
            "tap0" to listOf("10.8.0.1"),
            "ppp0" to listOf("10.9.0.1"),
            "usb0" to listOf("192.168.42.129"),
            "bt-pan" to listOf("192.168.44.1"),
            "lo" to listOf("127.0.0.1"),
            "wlan0" to listOf("192.168.31.78"),
        )

        assertEquals(
            listOf("http://192.168.31.78:8765"),
            OpenApiEndpoints.urlsFrom(interfaces, 8765),
        )
        assertEquals(
            "http://192.168.31.78:8765",
            OpenApiEndpoints.displayFrom(interfaces, 8765),
        )
    }

    @Test
    fun `display falls back to loopback when no wifi address exists`() {
        val interfaces = listOf(
            "rmnet_data1" to listOf("10.1.2.3"),
            "wlan0" to listOf("fe80::1", "127.0.0.1", "not-an-ip"),
        )

        assertEquals(emptyList<String>(), OpenApiEndpoints.urlsFrom(interfaces, 8765))
        assertEquals("http://127.0.0.1:8765", OpenApiEndpoints.displayFrom(interfaces, 8765))
    }
}
