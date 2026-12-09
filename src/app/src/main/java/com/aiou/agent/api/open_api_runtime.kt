package com.aiou.agent.api

import com.aiou.agent.agent.AgentAction
import com.aiou.agent.agent.AgentConfig
import com.aiou.agent.agent.ExecutionResult
import com.aiou.agent.agent.RuntimeLogReader
import com.aiou.agent.agent.VlmProbeOutcome
import com.aiou.agent.agent.VlmProfile
import org.json.JSONArray
import org.json.JSONObject

/** 端侧任务终态；id 由开放 API 层维护，与端侧运行日志任务 ID 分开。 */
internal data class ApiTaskResult(
    val status: String,
    val steps: Int = 0,
    val reply: String = "",
    val blockedReason: String = "",
    val notes: List<String> = emptyList(),
    val noteProgress: String? = null,
    val runtimeLogId: String? = null,
)

/**
 * 开放 API 与端侧能力的唯一接缝。生产实现由 StandaloneAgentHost 提供，
 * JVM 单测用内存替身验证鉴权、互斥与路由语义。
 */
internal interface OpenApiRuntime {
    fun isExecutionBusy(): Boolean

    /** 同步抢占任务槽；返回 false 表示端侧已有本地任务或原子操作。 */
    fun startTask(goal: String, onFinished: (ApiTaskResult) -> Unit): Boolean

    /** 在 ask_user 追问态续跑；返回 false 表示端侧拒绝或不处于追问态。 */
    fun submitFollowUp(answer: String, onFinished: (ApiTaskResult) -> Unit): Boolean

    fun stopAll(): Long

    fun observation(includeScreenshot: Boolean): JSONObject

    fun execute(action: AgentAction): ExecutionResult

    fun peripheralJson(): JSONObject
    fun connectPeripheral(token: String?): Boolean
    fun disconnectPeripheral(): Boolean
    fun unpairPeripheral(): Boolean
    fun upgradePeripheralFirmware(token: String?): Boolean

    fun wakeWordsJson(): JSONObject
    fun selectWakeWord(wordId: String): Boolean
    fun speak(text: String): Boolean
    fun triggerListen(): Boolean

    fun historyJson(): JSONArray
    fun clearHistory()

    fun currentConfig(): AgentConfig
    fun saveConfig(config: AgentConfig): Boolean

    fun probeVlm(profile: VlmProfile): VlmProbeOutcome

    fun runtimeLogReader(): RuntimeLogReader
    fun clearRuntimeLogs()
}
