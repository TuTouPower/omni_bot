package com.aiou.agent.api

import java.net.NetworkInterface

/**
 * 面向外部 Agent 的可访问地址展示；只列本机非回环 IPv4，
 * 并排除蜂窝(rmnet)/USB/蓝牙等非 Wi-Fi 接口，避免把不可达或非预期的地址当推荐端点。
 */
internal object OpenApiEndpoints {
    fun urls(port: Int): List<String> {
        val addresses = runCatching { NetworkInterface.getNetworkInterfaces().toList() }.getOrDefault(emptyList())
        val interfaces = addresses
            .filter { it.isUp && !it.isLoopback && !it.isVirtual }
            .map { iface -> iface.name.orEmpty() to iface.inetAddresses.toList().map { it.hostAddress.orEmpty() } }
        return urlsFrom(interfaces, port)
    }

    fun display(port: Int): String = urls(port).firstOrNull() ?: "http://127.0.0.1:$port"

    internal fun urlsFrom(interfaces: List<Pair<String, List<String>>>, port: Int): List<String> =
        interfaces
            .filter { (name, _) -> !isNonWifiInterface(name) }
            .flatMap { (_, addresses) -> addresses }
            .filter { isUsableIpv4(it) }
            .map { "http://$it:$port" }
            .distinct()
            .sorted()

    internal fun displayFrom(interfaces: List<Pair<String, List<String>>>, port: Int): String =
        urlsFrom(interfaces, port).firstOrNull() ?: "http://127.0.0.1:$port"

    private fun isNonWifiInterface(name: String): Boolean {
        val lower = name.lowercase()
        return lower.startsWith("rmnet") ||
            lower.startsWith("ccmni") ||
            lower.startsWith("wwan") ||
            lower.startsWith("tun") ||
            lower.startsWith("tap") ||
            lower.startsWith("ppp") ||
            lower.startsWith("usb") ||
            lower.startsWith("bt-") ||
            lower == "bt-pan" ||
            lower.contains("bluetooth")
    }

    private fun isUsableIpv4(address: String): Boolean {
        if (address.startsWith("127.")) return false
        val parts = address.split('.')
        if (parts.size != 4) return false
        return parts.all { part ->
            part.isNotEmpty() && part.all { it.isDigit() } && part.toIntOrNull() in 0..255
        }
    }
}
