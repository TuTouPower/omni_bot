package com.aiou.agent.api

import com.aiou.agent.agent.AgentAction
import com.aiou.agent.agent.AgentConfig
import com.aiou.agent.agent.ExecutionResult
import com.aiou.agent.agent.RuntimeLogReader
import com.aiou.agent.agent.RuntimeLogTask
import com.aiou.agent.agent.RuntimeLogTaskMeta
import com.aiou.agent.agent.RuntimeLogTaskSummary
import com.aiou.agent.agent.RuntimeLogUsage
import com.aiou.agent.agent.VlmProbeOutcome
import com.aiou.agent.agent.VlmProbeStatus
import com.aiou.agent.agent.VlmProfile
import org.json.JSONArray
import org.json.JSONObject

/** 变体路由测试用最小运行时：不触达 Android 依赖，只回答路由需要的字段。 */
internal class EditionTestRuntime : OpenApiRuntime {
    var busy = false
    var lastGoal: String? = null

    override fun isExecutionBusy(): Boolean = busy

    override fun startTask(goal: String, onFinished: (ApiTaskResult) -> Unit): Boolean {
        lastGoal = goal
        busy = true
        return true
    }

    override fun submitFollowUp(answer: String, onFinished: (ApiTaskResult) -> Unit): Boolean = true

    override fun stopAll(): Long {
        busy = false
        return 5L
    }

    override fun observation(includeScreenshot: Boolean): JSONObject = JSONObject()
        .put("ok", true)
        .put("foreground_package", "com.aiou.testapp")

    override fun execute(action: AgentAction): ExecutionResult = ExecutionResult(true, "已执行")

    override fun peripheralJson(): JSONObject = JSONObject()
        .put("connected", false)
        .put("transport", "none")
        .put("link_summary", "外设未连接")

    override fun connectPeripheral(token: String?): Boolean = true
    override fun disconnectPeripheral(): Boolean = true
    override fun unpairPeripheral(): Boolean = true
    override fun upgradePeripheralFirmware(token: String?): Boolean = true

    override fun wakeWordsJson(): JSONObject = JSONObject().put("wake_words", JSONArray())

    override fun selectWakeWord(wordId: String): Boolean = true
    override fun speak(text: String): Boolean = true
    override fun triggerListen(): Boolean = true

    override fun historyJson(): JSONArray = JSONArray()
    override fun clearHistory() = Unit

    override fun currentConfig(): AgentConfig = AgentConfig(apiEnabled = true)
    override fun saveConfig(config: AgentConfig): Boolean = true
    override fun updateConfig(transform: (AgentConfig) -> AgentConfig?): AgentConfig? =
        transform(currentConfig())

    override fun deviceJson(): JSONObject = JSONObject()
        .put(OpenApiController.DEVICE_ID, "dev-1")
        .put(OpenApiController.DEVICE_NAME, "桥-01")
        .put(OpenApiController.DEVICE_GROUP, "A")
        .put(OpenApiController.DEVICE_EDITION, ApiEdition.STANDALONE.wireName)
        .put("peripheral_link", "none")

    override fun saveDeviceIdentity(transform: (AgentConfig) -> AgentConfig?): AgentConfig? =
        transform(currentConfig())

    override fun probeVlm(profile: VlmProfile): VlmProbeOutcome =
        VlmProbeOutcome(VlmProbeStatus.PASSED, "unused")

    override fun runtimeLogReader(): RuntimeLogReader = EmptyRuntimeLogReader
}

private object EmptyRuntimeLogReader : RuntimeLogReader {
    override fun listTasks(): List<RuntimeLogTaskSummary> = emptyList()
    override fun readTask(taskId: String): RuntimeLogTask? = null
    override fun readTaskMeta(taskId: String): RuntimeLogTaskMeta? = null
    override fun readScreenshot(taskId: String, step: Int): ByteArray? = null
    override fun usage(): RuntimeLogUsage = RuntimeLogUsage(0, 100)
}
