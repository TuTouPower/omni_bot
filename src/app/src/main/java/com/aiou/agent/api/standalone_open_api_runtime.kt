package com.aiou.agent.api

import android.content.Context
import com.aiou.agent.agent.AgentAction
import com.aiou.agent.agent.AgentConfig
import com.aiou.agent.agent.ExecutionResult
import com.aiou.agent.agent.LocalAgentStore
import com.aiou.agent.agent.RuntimeLogReader
import com.aiou.agent.agent.StandaloneAgentHost
import com.aiou.agent.agent.VlmMultimodalProbe
import com.aiou.agent.agent.VlmProbeOutcome
import com.aiou.agent.agent.VlmProfile
import com.aiou.agent.bridge.BundledFirmwareComparator
import com.aiou.agent.bridge.FirmwareUpdateAvailability
import com.aiou.agent.service.AiOuAccessibilityService
import org.json.JSONArray
import org.json.JSONObject

/** 生产实现：把开放 API 路由接到端侧宿主、加密存储与外设执行边界。 */
internal class StandaloneOpenApiRuntime(
    private val context: Context,
    private val store: LocalAgentStore,
) : OpenApiRuntime {
    override fun isExecutionBusy(): Boolean = StandaloneAgentHost.isExecutionBusy()

    override fun startTask(goal: String, onFinished: (ApiTaskResult) -> Unit): Boolean =
        StandaloneAgentHost.startGoalForApi(
            context = context,
            goal = goal,
            store = store,
            onFinished = { onFinished(it.toApiResult()) },
        )

    override fun submitFollowUp(answer: String, onFinished: (ApiTaskResult) -> Unit): Boolean =
        StandaloneAgentHost.submitFollowUpForApi(
            context = context,
            answer = answer,
            store = store,
            onFinished = { onFinished(it.toApiResult()) },
        )

    override fun stopAll(): Long = StandaloneAgentHost.hardStop()

    override fun observation(includeScreenshot: Boolean): JSONObject {
        val observation = StandaloneAgentHost.captureObservation(
            includeScreenshot = includeScreenshot,
            allowProtectedFields = !store.loadConfig().riskGuardEnabled,
        )
        if (!observation.ok) {
            return JSONObject()
                .put("ok", false)
                .put("status", 503)
                .put("error", observation.error)
        }
        return JSONObject()
            .put("ok", true)
            .put("foreground_package", observation.foregroundPackage)
            .put("locked", observation.locked)
            .put("secure_frame", observation.secureFrame)
            .put("password_field", observation.passwordField)
            .put("elements", observation.elementsText)
            .put("element_count", observation.elementCount)
            .put("screenshot_base64", observation.screenshotBase64 ?: JSONObject.NULL)
            .put("screenshot_error", observation.screenshotError ?: JSONObject.NULL)
            .put("width", observation.width)
            .put("height", observation.height)
    }

    override fun execute(action: AgentAction): ExecutionResult =
        StandaloneAgentHost.executeAtomicAction(action, store.loadConfig().riskGuardEnabled)

    override fun peripheralJson(): JSONObject {
        val snap = StandaloneAgentHost.peripheralState.value
        val ota = StandaloneAgentHost.otaState.value
        val comparison = BundledFirmwareComparator.compare(snap.fwVersion, ota.bundledManifest)
        return JSONObject()
            .put("connected", snap.connected)
            .put("link_summary", snap.linkSummary)
            .put("mode", snap.mode.name.lowercase())
            .put("hid_ready", snap.hidReady)
            .put("ble_hid_ready", snap.bleHidReady)
            .put("active_wake_word", snap.activeWakeWord)
            .put("wake_words", JSONArray(snap.wakeWords))
            .put("ble_paired", snap.blePaired ?: JSONObject.NULL)
            .put("pairing_window_open", snap.pairingWindowOpen ?: JSONObject.NULL)
            .put("pairing_window_remaining_sec", snap.pairingWindowRemainingSec ?: JSONObject.NULL)
            .put("firmware_version", snap.fwVersion)
            .put("ota_slot", snap.otaSlot)
            .put("ota_state", snap.otaState)
            .put("bundled_firmware_version", ota.bundledManifest?.version ?: JSONObject.NULL)
            .put("bundled_firmware_sha256", ota.bundledManifest?.sha256 ?: JSONObject.NULL)
            .put("bundled_firmware_error", ota.bundledError ?: JSONObject.NULL)
            .put("firmware_update_available", comparison.availability == FirmwareUpdateAvailability.UPDATE_AVAILABLE)
            .put("firmware_update_status", comparison.availability.name.lowercase())
            .put("ota_active", ota.active)
            .put("ota_progress_percent", ota.progressPercent)
            .put("last_error", snap.lastError ?: JSONObject.NULL)
            .put("wake_catalog_error", snap.wakeCatalogError ?: JSONObject.NULL)
    }

    override fun upgradePeripheralFirmware(token: String?): Boolean {
        val resolved = token?.trim()?.takeIf { it.isNotEmpty() }
            ?: store.loadConfig().hidToken
        if (resolved.isBlank()) return false
        return StandaloneAgentHost.startBundledOtaUpgrade(context, resolved)
    }

    override fun connectPeripheral(token: String?): Boolean {
        val resolved = token?.trim()?.takeIf { it.isNotEmpty() } ?: store.loadConfig().hidToken
        if (resolved.isBlank()) return false
        val snapshot = StandaloneAgentHost.connectPeripheral(context, resolved)
        return snapshot.connected
    }

    override fun disconnectPeripheral(): Boolean {
        StandaloneAgentHost.disconnectPeripheral()
        return true
    }

    override fun unpairPeripheral(): Boolean = StandaloneAgentHost.unpairPeripheral()

    override fun wakeWordsJson(): JSONObject {
        val snap = StandaloneAgentHost.peripheralState.value
        return JSONObject()
            .put("active_wake_word", snap.activeWakeWord)
            .put("wake_words", JSONArray(snap.wakeWords))
            .put("error", snap.wakeCatalogError ?: JSONObject.NULL)
    }

    override fun selectWakeWord(wordId: String): Boolean = StandaloneAgentHost.selectWakeWord(wordId)

    override fun speak(text: String): Boolean = StandaloneAgentHost.speakText(context, text, store)

    override fun triggerListen(): Boolean =
        StandaloneAgentHost.triggerManualVoiceListen(context, store)

    override fun historyJson(): JSONArray {
        val records = runCatching { store.loadRecords() }.getOrDefault(emptyList())
        return JSONArray().apply {
            records.take(MAX_HISTORY).forEach { record ->
                put(
                    JSONObject()
                        .put("id", record.id)
                        .put("goal", record.goal)
                        .put("status", record.status)
                        .put("reply", record.reply)
                        .put("steps", record.steps)
                        .put("created_at_ms", record.createdAtMs)
                        .put("notes", JSONArray(record.notes))
                        .put("note_progress", record.noteProgress ?: JSONObject.NULL)
                        .put("source", record.source)
                        .put("wake_word", record.wakeWord)
                        .put("blocked_reason", record.blockedReason),
                )
            }
        }
    }

    override fun clearHistory() = StandaloneAgentHost.clearTaskHistory(store)

    override fun currentConfig(): AgentConfig = store.loadConfig()

    override fun saveConfig(config: AgentConfig): Boolean = runCatching {
        store.saveConfig(config)
        true
    }.getOrDefault(false)

    override fun probeVlm(profile: VlmProfile): VlmProbeOutcome =
        VlmMultimodalProbe().probe(profile)

    override fun runtimeLogReader(): RuntimeLogReader =
        StandaloneAgentHost.runtimeLogReader(context, store)

    override fun clearRuntimeLogs() = StandaloneAgentHost.clearRuntimeLogs(context, store)

    private fun com.aiou.agent.agent.RunResult.toApiResult(): ApiTaskResult = ApiTaskResult(
        status = status,
        steps = stepsExecuted,
        reply = reply,
        blockedReason = blockedReason,
        notes = notes,
        noteProgress = noteProgress,
        runtimeLogId = runtimeLogId,
    )

    private companion object {
        const val MAX_HISTORY = 200
    }
}

/**
 * 前台保活服务托管的内置 HTTP API：随「开放 API」开关启停，服务销毁立即停止监听。
 * 单例控制器保留跨配置刷新的 API 任务账本。
 */
internal object OpenApiServiceHost {
    private val manager = OpenApiServerManager()
    private var controller: OpenApiController? = null
    private var runtime: StandaloneOpenApiRuntime? = null

    @Synchronized
    fun sync(context: Context, store: LocalAgentStore): Boolean {
        val config = runCatching { store.loadConfig() }.getOrNull() ?: return stop()
        if (!config.apiEnabled || config.apiToken.length < AgentConfig.API_TOKEN_MIN_LENGTH) {
            return stop()
        }
        if (AiOuAccessibilityService.instance == null) {
            manager.stop()
            return false
        }
        val currentRuntime = runtime ?: StandaloneOpenApiRuntime(context.applicationContext, store).also { runtime = it }
        val currentController = controller ?: OpenApiController(currentRuntime).also { controller = it }
        val auditRoot = java.io.File(context.filesDir, ApiAuditLog.DIRECTORY)
        return manager.apply(
            enabled = true,
            port = config.apiPort,
            token = config.apiToken,
            controller = currentController,
            auditRoot = auditRoot,
        )
    }

    @Synchronized
    fun stop(): Boolean {
        manager.stop()
        return false
    }

    fun isRunning(): Boolean = manager.isRunning()

    fun boundPort(): Int = manager.boundPort()
}
