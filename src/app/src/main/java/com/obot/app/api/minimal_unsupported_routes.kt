package com.obot.app.api

/**
 * 极简运行时模式下不可用的端点族：依赖端侧自主任务循环、模型配置、唤醒词与
 * 语音收音转录的路由在极简模式回 501 `UNSUPPORTED_IN_MINIMAL_MODE`。
 * 构建变体门禁已随 bridge 变体删除（t0182），本对象只服务极简运行时门禁。
 */
internal object MinimalUnsupportedRoutes {
    private val topLevelSegments = setOf("tasks", "vlm-profiles", "wake-words")
    private val voiceSegments = setOf("listen", "transcript")

    fun matches(v1: List<String>): Boolean {
        if (v1.isEmpty()) return false
        if (v1.first() in topLevelSegments) return true
        return v1.first() == "voice" && v1.getOrNull(1) in voiceSegments
    }
}
