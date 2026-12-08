package com.aiou.agent.agent

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** 面向普通用户公开的接口模板；不内置任何私有网关或模型预设。 */
internal enum class VlmTemplate(val label: String, val defaultBaseUrl: String) {
    DEEPSEEK_OFFICIAL("DeepSeek 官方接口", "https://api.deepseek.com/v1"),
    CUSTOM_OPENAI_COMPATIBLE("自定义 OpenAI 兼容接口", ""),
}

/** 一条已保存的多模态视觉大模型配置。 */
internal data class VlmProfile(
    val id: String,
    val displayName: String,
    val template: VlmTemplate,
    val baseUrl: String,
    val apiKey: String,
    val model: String,
) {
    fun validationError(): String? = when {
        displayName.isBlank() -> "请填写模型显示名称"
        baseUrl.isBlank() -> "请填写接口地址"
        !isHttpUrl(baseUrl) -> "接口地址须以 http:// 或 https:// 开头"
        baseUrl.trim().toHttpUrlOrNull() == null -> "接口地址格式无效：请检查空格、端口或主机名"
        apiKey.isBlank() -> "请填写 API Key"
        model.isBlank() -> "请填写模型名"
        else -> null
    }

    fun endpoint(): String = AgentConfig.endpoint(baseUrl, "/v1/chat/completions")

    private fun isHttpUrl(raw: String): Boolean {
        val trimmed = raw.trim().lowercase()
        return trimmed.startsWith("http://") || trimmed.startsWith("https://")
    }
}

/** 统一的请求头契约：规范应用标识 + 对同一会话稳定的会话号。 */
internal object VlmRequestHeaders {
    const val USER_AGENT = "AiOuAgent/0.3.0 (Android; AiOu-Multimodal-Agent)"
    const val SESSION_HEADER = "x-opencode-session"

    fun newSessionId(): String = java.util.UUID.randomUUID().toString()

    fun apply(builder: okhttp3.Request.Builder, sessionId: String): okhttp3.Request.Builder = builder
        .header("User-Agent", USER_AGENT)
        .header(SESSION_HEADER, sessionId)
}
