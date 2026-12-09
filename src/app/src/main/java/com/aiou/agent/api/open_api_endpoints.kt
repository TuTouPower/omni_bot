package com.aiou.agent.api

import java.net.Inet4Address
import java.net.NetworkInterface

/** 面向外部 Agent 的可访问地址展示；只列本机非回环 IPv4。 */
internal object OpenApiEndpoints {
    fun urls(port: Int): List<String> {
        val addresses = runCatching { NetworkInterface.getNetworkInterfaces().toList() }.getOrDefault(emptyList())
        return addresses
            .filter { it.isUp && !it.isLoopback && !it.isVirtual }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .filter { !it.isLoopbackAddress }
            .map { "http://${it.hostAddress}:$port" }
            .distinct()
            .sorted()
    }

    fun display(port: Int): String = urls(port).firstOrNull() ?: "http://127.0.0.1:$port"
}
