package com.obot.app.api

/**
 * 极简运行时模式下不可用的端点族：依赖端侧自主任务循环、模型配置与唤醒词的
 * 路由在极简模式回 501 `UNSUPPORTED_IN_MINIMAL_MODE`。语音收音/转录自 t0180
 * 起在极简模式可用（设备原语不按模式删减），不再列入本集合。
 */
internal object MinimalUnsupportedRoutes {
    private val topLevelSegments = setOf("tasks", "vlm-profiles", "wake-words")

    fun matches(v1: List<String>): Boolean {
        if (v1.isEmpty()) return false
        return v1.first() in topLevelSegments
    }
}
