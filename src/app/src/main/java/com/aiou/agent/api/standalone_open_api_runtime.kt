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
import java.io.File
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
            .put("transport", snap.transport.name.lowercase())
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
            ?: store.loadConfig().hidToken.trim()
        // 免口令：空口令走固件 SMP 加密主人链路的裸 `hello`。
        return StandaloneAgentHost.startBundledOtaUpgrade(context, resolved)
    }

    override fun connectPeripheral(token: String?): Boolean {
        val resolved = token?.trim()?.takeIf { it.isNotEmpty() }
            ?: store.loadConfig().hidToken.trim()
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

    override fun currentConfig(): AgentConfig = store.deviceConfig()

    override fun saveConfig(config: AgentConfig): Boolean = runCatching {
        store.saveConfig(config)
        true
    }.getOrDefault(false)

    override fun updateConfig(transform: (AgentConfig) -> AgentConfig?): AgentConfig? =
        runCatching { store.updateConfig(transform) }.getOrNull()

    override fun deviceJson(): JSONObject {
        val config = store.deviceConfig()
        val peripheral = StandaloneAgentHost.peripheralState.value
        return JSONObject()
            .put(OpenApiController.DEVICE_ID, config.deviceId)
            .put(OpenApiController.DEVICE_NAME, config.deviceName)
            .put(OpenApiController.DEVICE_GROUP, config.deviceGroup)
            .put(OpenApiController.DEVICE_EDITION, ApiEdition.current().wireName)
            .put("peripheral_link", peripheralLinkOf(peripheral))
    }

    override fun saveDeviceIdentity(transform: (AgentConfig) -> AgentConfig?): AgentConfig? = runCatching {
        // 字段增量在存储锁内与最新快照合并，避免并发 PATCH 互相回滚。
        store.updateConfig(transform)?.also { OpenApiServiceHost.refreshDiscovery(store) }
    }.getOrNull()

    override fun probeVlm(profile: VlmProfile): VlmProbeOutcome =
        VlmMultimodalProbe().probe(profile)

    override fun runtimeLogReader(): RuntimeLogReader =
        StandaloneAgentHost.runtimeLogReader(context, store)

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
 * 前台保活服务托管的内置 HTTP API：随「电脑控制」开关启停，服务销毁立即停止监听。
 * 单例控制器保留跨配置刷新的 API 任务账本；监听期间同步维护 `_aiou._tcp` 广播。
 */
internal object OpenApiServiceHost {
    private val manager = OpenApiServerManager(auditLog = { auditLog })
    private var controller: OpenApiController? = null
    private var runtime: StandaloneOpenApiRuntime? = null
    private var auditLog: ApiAuditLog? = null
    @Volatile
    private var appContext: android.content.Context? = null

    /**
     * mDNS 生命周期协调器。生产实现走 `NsdManager`；JVM 单测整体替换为内存 publisher/registry，
     * 以覆盖开启注册、改名/链路刷新与关闭注销的真实接线。
     */
    @Volatile
    internal var discovery: DiscoveryController = defaultDiscoveryController()

    /** 无障碍前台服务是否在位；JVM 单测可替换，生产直读服务单例。 */
    internal var accessibilityBoundProbe: () -> Boolean = { AiOuAccessibilityService.instance != null }

    private fun defaultDiscoveryController(): DiscoveryController = DiscoveryController(
        publisherFactory = { ctx ->
            LanDiscoveryPublisher(
                NsdManagerRegistry(
                    ctx,
                    onState = { state, detail -> discovery.onRegistryState(state, detail) },
                ),
            )
        },
        identityProvider = ::discoveryIdentity,
        peripheralStates = StandaloneAgentHost.peripheralState,
    )

    @Synchronized
    fun sync(context: Context, store: LocalAgentStore): Boolean {
        val config = runCatching { store.loadConfig() }.getOrNull() ?: return stop()
        if (!config.apiEnabled) {
            return stop()
        }
        if (!accessibilityBoundProbe()) {
            manager.stop()
            stopDiscovery()
            return false
        }
        val currentRuntime = runtime ?: StandaloneOpenApiRuntime(context.applicationContext, store).also {
            runtime = it
        }
        val auditRoot = File(context.filesDir, ApiAuditLog.DIRECTORY)
        val currentAudit = sharedAuditLog(context)
        val currentController = controller ?: OpenApiController(
            runtime = currentRuntime,
            auditLog = currentAudit,
            edition = ApiEdition.current(),
        ).also { controller = it }
        val running = manager.apply(
            enabled = true,
            port = config.apiPort,
            controller = currentController,
            auditRoot = auditRoot,
        )
        if (running) startDiscovery(context, store) else stopDiscovery()
        return running
    }

    /** 改名、编组、链路或外设状态变化后刷新广播；未开启时不做任何事。 */
    fun refreshDiscovery(store: LocalAgentStore) {
        discovery.refresh(store)
    }

    /** 手机本机改风险开关同样写入审计（来源标记为 local-ui），复用同一审计实例与文件锁。 */
    fun auditRiskGuardChange(context: Context, oldValue: Boolean, newValue: Boolean) {
        if (oldValue == newValue) return
        sharedAuditLog(context).appendSettingChange(
            field = "risk_guard_enabled",
            oldValue = oldValue.toString(),
            newValue = newValue.toString(),
            source = "local-ui",
        )
    }

    /** 单一审计实例：请求行与设置变更行共用同一把按文件共享的锁。 */
    @Synchronized
    private fun sharedAuditLog(context: Context): ApiAuditLog = auditLog ?: ApiAuditLog(
        File(context.filesDir, ApiAuditLog.DIRECTORY),
    ).also { auditLog = it }

    @Synchronized
    fun stop(): Boolean {
        manager.stop()
        stopDiscovery()
        return false
    }

    fun isRunning(): Boolean = manager.isRunning()

    fun boundPort(): Int = manager.boundPort()

    /** 当前 mDNS 注册状态；注册失败时设置页与诊断据此报告「发现不可用」。 */
    fun discoveryState(): DiscoveryState = discovery.state

    /** 最近一次 mDNS 注册/注销失败的诊断文本。 */
    fun discoveryStateDetail(): String? = discovery.stateDetail

    /** 测试隔离：停止监听/广播并清空缓存实例，避免单例状态跨用例串扰。 */
    @Synchronized
    internal fun resetForTest() {
        manager.stop()
        stopDiscovery()
        controller = null
        runtime = null
        auditLog = null
        appContext = null
        accessibilityBoundProbe = { AiOuAccessibilityService.instance != null }
        discovery = defaultDiscoveryController()
    }

    /** 当前广播身份；未开启监听时为 null。测试与诊断可直接读取。 */
    fun discoveryIdentity(store: LocalAgentStore): DiscoveryIdentity? {
        if (!runCatching { store.loadConfig().apiEnabled }.getOrDefault(false)) return null
        val config = runCatching { store.deviceConfig() }.getOrNull() ?: return null
        val snapshot = StandaloneAgentHost.peripheralState.value
        return DiscoveryIdentity(
            deviceId = config.deviceId,
            deviceName = config.deviceName,
            port = config.apiPort,
            deviceGroup = config.deviceGroup,
            edition = ApiEdition.current().wireName,
            peripheral = peripheralIdentityOf(snapshot) { bondedPeripheralLabel() },
            link = peripheralLinkOf(snapshot),
        )
    }

    private fun bondedPeripheralLabel(): String? = runCatching {
        val ctx = appContext ?: return@runCatching null
        val discovery = com.aiou.agent.bridge.BleDeviceDiscovery(ctx)
        val device = discovery.bondedCandidates().firstOrNull()
        device?.name?.takeIf { name -> name.isNotBlank() } ?: device?.address
    }.getOrNull()

    private fun startDiscovery(context: Context, store: LocalAgentStore) {
        appContext = context.applicationContext
        discovery.start(context, store)
    }

    @Synchronized
    private fun stopDiscovery() {
        discovery.stop()
    }
}
