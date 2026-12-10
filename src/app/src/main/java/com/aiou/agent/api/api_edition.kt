package com.aiou.agent.api

import com.aiou.agent.BuildConfig

/**
 * 构建变体身份。`bridge` 是面向局域网电脑 Agent 的极简受控执行端，
 * 不携带手机端 VLM / 离线语音能力；`standalone` 保留独立助手全量能力。
 */
internal enum class ApiEdition(val wireName: String) {
    BRIDGE("bridge"),
    STANDALONE("standalone"),
    ;

    companion object {
        fun current(): ApiEdition =
            if (BuildConfig.EDITION == BRIDGE.wireName) BRIDGE else STANDALONE
    }
}

/** `bridge` 下依赖手机端 VLM 或离线语音识别的端点族。 */
internal object BridgeUnsupportedRoutes {
    const val ERROR_CODE = "UNSUPPORTED_IN_BRIDGE"
    const val MESSAGE = "该接口依赖手机端 VLM 或离线语音识别，bridge 变体不提供；请改用 standalone 变体。"

    private val topLevelSegments = setOf("tasks", "vlm-profiles", "wake-words")
    private val voiceSegments = setOf("listen", "transcript")

    fun matches(v1: List<String>): Boolean {
        if (v1.isEmpty()) return false
        if (v1.first() in topLevelSegments) return true
        return v1.first() == "voice" && v1.getOrNull(1) in voiceSegments
    }
}
