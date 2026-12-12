package com.obot.app.api

import android.Manifest
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.BatteryManager
import android.os.Build
import android.os.PersistableBundle
import android.util.Base64
import com.obot.app.agent.AgentAction
import com.obot.app.agent.AgentConfig
import com.obot.app.agent.AgentPackages
import com.obot.app.agent.AgentScopeMode
import com.obot.app.agent.ElementTargetResolver
import com.obot.app.agent.ExecutionResult
import com.obot.app.agent.InstalledAppResolver
import com.obot.app.agent.LocalAgentStore
import com.obot.app.agent.RuntimeLogReader
import com.obot.app.agent.StandaloneAgentHost
import com.obot.app.agent.TargetResolution
import com.obot.app.agent.VlmMultimodalProbe
import com.obot.app.agent.VlmProbeOutcome
import com.obot.app.agent.VlmProfile
import com.obot.app.agent.isLaunchTargetAllowed
import com.obot.app.bridge.BundledFirmwareComparator
import com.obot.app.bridge.FirmwareUpdateAvailability
import com.obot.app.executor.BlePointerPolicy
import com.obot.app.executor.SharedPrefsBlePointerPreferenceStore
import com.obot.app.service.AccessibilityUiObserver
import com.obot.app.service.ObotAccessibilityService
import com.obot.app.service.CaptureShotResult
import com.obot.app.ui.AndroidTtsHealthProbe
import com.obot.app.ui.CheckupReport
import com.obot.app.ui.ReadinessCollector
import com.obot.app.ui.ReadinessDiagnostics
import com.obot.app.ui.ThemeMode
import com.obot.app.ui.ThemePreferences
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

    override fun wasIrreversibleConfirmationExpired(): Boolean =
        StandaloneAgentHost.wasIrreversibleConfirmationExpired()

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
            .put("content_signature", observation.contentSignature)
    }

    override fun execute(action: AgentAction): ExecutionResult =
        StandaloneAgentHost.executeAtomicAction(action, store.loadConfig().riskGuardEnabled)

    override fun executeBatchStep(action: AgentAction, resetStop: Boolean): ExecutionResult =
        StandaloneAgentHost.executeAtomicAction(
            action,
            store.loadConfig().riskGuardEnabled,
            resetStop = resetStop,
        )

    /**
     * 板号统一解析：快照板号优先；冷启/断开无板号时回退已绑板候选
     * （AI Fei-* 名优先，无名时由其 MAC 派生），三端点与 mDNS 同源。
     */
    private fun resolvedBoardId(
        snapshot: com.obot.app.agent.PeripheralStatusSnapshot,
    ): String {
        if (snapshot.boardId.isNotBlank()) return snapshot.boardId
        val candidates = runCatching {
            com.obot.app.bridge.BleDeviceDiscovery(context).bondedCandidates()
        }.getOrDefault(emptyList())
        return com.obot.app.agent.resolveBondedBoardId(snapshot, candidates)
    }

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
            .put("board_id", resolvedBoardId(snap))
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
        val metrics = context.resources.displayMetrics
        val battery = batteryStatus()
        return JSONObject()
            .put(OpenApiController.DEVICE_ID, config.deviceId)
            .put(OpenApiController.DEVICE_NAME, config.deviceName)
            .put(OpenApiController.DEVICE_EDITION, OpenApiController.EDITION_STANDALONE)
            .put("board_id", resolvedBoardId(peripheral))
            .put("peripheral_link", peripheralLinkOf(peripheral))
            .put("model", deviceModel())
            .put("android_version", Build.VERSION.RELEASE ?: JSONObject.NULL)
            .put("screen_width", metrics.widthPixels)
            .put("screen_height", metrics.heightPixels)
            .put("battery_percent", battery.first ?: JSONObject.NULL)
            .put("charging", battery.second ?: JSONObject.NULL)
    }

    private fun deviceModel(): String =
        listOf(Build.MANUFACTURER.orEmpty().trim(), Build.MODEL.orEmpty().trim())
            .filter { it.isNotEmpty() }
            .joinToString(" ")
            .ifBlank { "unknown" }

    /** 电量与充电状态：系统不提供时返回 null，绝不伪造 0。 */
    private fun batteryStatus(): Pair<Int?, Boolean?> {
        val manager = runCatching {
            context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        }.getOrNull() ?: return null to null
        val percent = runCatching { manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) }
            .getOrNull()
            ?.takeIf { it in 0..100 }
        val charging = runCatching { manager.isCharging }.getOrNull()
        return percent to charging
    }

    override fun saveDeviceIdentity(transform: (AgentConfig) -> AgentConfig?): AgentConfig? = runCatching {
        // 字段增量在存储锁内与最新快照合并，避免并发 PATCH 互相回滚。
        store.updateConfig(transform)?.also { OpenApiServiceHost.refreshDiscovery(store) }
    }.getOrNull()

    override fun probeVlm(profile: VlmProfile): VlmProbeOutcome =
        VlmMultimodalProbe().probe(profile)

    override fun runtimeLogReader(): RuntimeLogReader =
        StandaloneAgentHost.runtimeLogReader(context, store)

    override fun uploadMedia(
        input: java.io.InputStream,
        declaredBytes: Long,
        contentType: String?,
        fileName: String?,
    ): ApiMediaUploadResult =
        StandaloneAgentHost.uploadMedia(context, input, declaredBytes, contentType, fileName)

    override fun listMedia(limit: Int): ApiMediaListResult =
        StandaloneAgentHost.listMedia(context, limit)

    override fun downloadMedia(mediaId: Long): ApiMediaDownloadResult =
        StandaloneAgentHost.downloadMedia(context, mediaId)

    /**
     * 授予态判定：MANAGE_EXTERNAL_STORAGE 是特殊设置页授予的 appop，
     * 须与执行门禁同源走 isExternalStorageManager()，不能用 checkSelfPermission。
     */
    private fun permissionGranted(permission: String): Boolean =
        if (permission == Manifest.permission.MANAGE_EXTERNAL_STORAGE) {
            StandaloneAgentHost.externalStorageManagerChecker()
        } else if (permission == Manifest.permission.BIND_NOTIFICATION_LISTENER_SERVICE) {
            com.obot.app.service.ObotNotificationListenerService.isConnected()
        } else {
            context.checkSelfPermission(permission) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        }

    override fun permissionStatusJson(): JSONObject {
        val items = JSONArray()
        PermissionRegistry.statuses(::permissionGranted).forEach { items.put(it.toJson()) }
        return JSONObject().put("ok", true).put("permissions", items)
    }

    override fun requestOptionalPermission(permissionId: String): ApiPermissionRequestOutcome {
        val spec = PermissionRegistry.spec(permissionId) ?: return ApiPermissionRequestOutcome.UnknownPermission
        val granted: (String) -> Boolean = { permission -> permissionGranted(permission) }
        if (PermissionRegistry.isGranted(spec, granted)) return ApiPermissionRequestOutcome.AlreadyGranted
        val launched = when (spec.authType) {
            PermissionAuthType.RUNTIME_DIALOG ->
                com.obot.app.ui.PermissionRequestActivity.request(
                    context,
                    PermissionRegistry.launchPermissions(spec, android.os.Build.VERSION.SDK_INT),
                )
            PermissionAuthType.SPECIAL_SETTINGS -> runCatching {
                context.startActivity(
                    android.content.Intent(spec.authTarget)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                )
                true
            }.getOrDefault(false)
            PermissionAuthType.APP_SETTINGS -> runCatching {
                context.startActivity(
                    android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                        .setData(android.net.Uri.fromParts("package", context.packageName, null))
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                )
                true
            }.getOrDefault(false)
        }
        return if (launched) ApiPermissionRequestOutcome.Launched else ApiPermissionRequestOutcome.LaunchFailed
    }

    override fun deleteMedia(mediaId: Long): Boolean =
        StandaloneAgentHost.deleteMedia(context, mediaId)

    override fun listManagedFiles(path: String, limit: Int): ApiFilesListResult =
        StandaloneAgentHost.listManagedFiles(context, path, limit)

    override fun readManagedFile(path: String): ApiFileReadResult =
        StandaloneAgentHost.readManagedFile(context, path)

    override fun writeAppFile(
        input: java.io.InputStream,
        declaredBytes: Long,
        contentType: String?,
        fileName: String?,
    ): ApiFileUploadResult =
        StandaloneAgentHost.writeAppFile(context, input, declaredBytes, contentType, fileName)

    override fun isAllFilesAccessGranted(): Boolean =
        StandaloneAgentHost.externalStorageManagerChecker()

    override fun queryContacts(query: String?, limit: Int, offset: Int): ApiContactsResult =
        StandaloneAgentHost.queryContacts(context, query, limit, offset)

    override fun querySms(limit: Int, offset: Int): ApiSmsResult =
        StandaloneAgentHost.querySms(context, limit, offset)

    override fun notificationsList(
        packageName: String?,
        sinceMs: Long?,
        limit: Int,
    ): ApiNotificationsResult {
        if (!com.obot.app.service.ObotNotificationListenerService.isConnected()) {
            return ApiNotificationsResult.Missing("notification_listener")
        }
        val items = JSONArray()
        com.obot.app.service.ObotNotificationCache.query(packageName, sinceMs, limit).forEach { record ->
            items.put(
                JSONObject()
                    .put("id", record.id)
                    .put("package", record.packageName)
                    .put("title", record.title)
                    .put("text", record.text)
                    .put("posted_at_ms", record.postedAtMs),
            )
        }
        return ApiNotificationsResult.Ready(
            JSONObject()
                .put("ok", true)
                .put("permission_granted", true)
                .put("notifications", items)
                .put("guidance", JSONObject.NULL),
        )
    }

    override fun capturePhoto(): ApiCameraCaptureResult =
        StandaloneAgentHost.capturePhoto(context)

    override fun currentLocation(): ApiLocationResult =
        StandaloneAgentHost.currentLocation(context)

    override fun dialPhone(number: String): ApiDialResult =
        StandaloneAgentHost.dialPhone(context, number)

    override fun clearNotificationsCache() =
        com.obot.app.service.ObotNotificationCache.clear()

    override fun screenJson(): JSONObject =
        StandaloneAgentHost.screenJson(context, store.loadConfig().keepAwakeEnabled)

    override fun setKeepAwake(enabled: Boolean): Boolean =
        StandaloneAgentHost.setKeepAwake(context, enabled)

    override fun wakeScreen(dismissSwipe: Boolean): ApiScreenWakeResult =
        StandaloneAgentHost.wakeScreen(context, dismissSwipe)

    override fun uploadFile(
        input: java.io.InputStream,
        declaredBytes: Long,
        contentType: String?,
        fileName: String?,
    ): ApiFileUploadResult =
        StandaloneAgentHost.uploadFile(context, input, declaredBytes, contentType, fileName)

    override fun captureScreenshot(maxShortSide: Int, quality: Int): ApiScreenshot {
        val service = ObotAccessibilityService.instance
            ?: return ApiScreenshot.Failed("无障碍服务未就绪")
        if (service.isDeviceLocked()) return ApiScreenshot.Locked
        val observer = AccessibilityUiObserver(serviceProvider = { service })
        val protectedWindow = { store.loadConfig().riskGuardEnabled && observer.snapshot().passwordField }
        if (protectedWindow()) return ApiScreenshot.SecureFrame
        return when (val shot = service.captureOnDemandShot(maxShortSidePx = maxShortSide, jpegQuality = quality)) {
            is CaptureShotResult.Success -> when {
                service.isDeviceLocked() -> ApiScreenshot.Locked
                protectedWindow() -> ApiScreenshot.SecureFrame
                else -> ApiScreenshot.Jpeg(
                    bytes = Base64.decode(shot.jpegBase64, Base64.DEFAULT),
                    width = shot.width,
                    height = shot.height,
                )
            }
            CaptureShotResult.SecureBlocked -> ApiScreenshot.SecureFrame
            CaptureShotResult.RateLimited -> ApiScreenshot.Failed("截图被系统限频，请稍后重试")
            is CaptureShotResult.Failed -> ApiScreenshot.Failed(shot.reason)
        }
    }

    override fun installedApps(query: String): List<Pair<String, String>> {
        val scope = store.loadConfig().scopeMode
        return ApiApps.byScope(InstalledAppResolver.listInstalledApps(context, query)) { pkg ->
            AgentPackages.isPackageAllowed(pkg, scope)
        }
    }

    override fun readinessJson(): JSONObject {
        val service = ObotAccessibilityService.instance
        val config = runCatching { store.loadConfig() }.getOrNull()
        val probe = AndroidTtsHealthProbe(context) {}
        val report: CheckupReport = try {
            ReadinessDiagnostics.evaluate(
                ReadinessCollector.collect(
                    context = context,
                    serviceState = com.obot.app.service.SharingState(connected = service != null),
                    peripheral = StandaloneAgentHost.peripheralState.value,
                    config = config,
                    localDataError = null,
                    ttsProbe = probe,
                ),
            )
        } catch (error: Exception) {
            ReadinessDiagnostics.evaluate(com.obot.app.ui.ReadinessInput())
        } finally {
            probe.shutdown()
        }
        return ApiReadiness.toJson(report = report)
    }

    override fun auditEntries(limit: Int): JSONArray =
        ApiAuditLog(File(context.filesDir, ApiAuditLog.DIRECTORY)).recent(limit)

    override fun resolveElement(target: String, signature: String?): ApiElementResolution {
        val query = target.trim()
        if (query.isEmpty()) return ApiElementResolution.NotFound("", "目标标识为空")
        val service = ObotAccessibilityService.instance
            ?: return ApiElementResolution.NotFound(query, "无障碍服务未就绪")
        val allowProtected = !store.loadConfig().riskGuardEnabled
        val observer = AccessibilityUiObserver(
            serviceProvider = { service },
            protectedFieldsAllowed = { allowProtected },
        )
        val live = observer.observeIndexed()
            ?: return ApiElementResolution.NotFound(query, "当前无可读应用窗口")
        // A20：@编号 只在客户端看到的签名与当屏最新结构树一致时才可信；
        // 页面同包跳变后拒绝执行，要求重新观测，绝不把旧编号落到新控件。
        val liveSignature = live.referenceSignature()
        if (com.obot.app.agent.ElementRefSignature.isStale(query, signature, liveSignature)) {
            return ApiElementResolution.Stale(query)
        }
        return when (val resolution = ElementTargetResolver.resolve(query, live.elements, allowProtected, requireInteractive = true)) {
            is TargetResolution.Matched -> ApiElementResolution.Resolved(
                action = AgentAction.Tap(resolution.centerX, resolution.centerY),
                ref = resolution.element.ref.takeIf { it != "@0" },
                label = resolution.element.label.takeUnless { resolution.element.password },
                matchedBy = resolution.matchedBy,
                observedSignature = liveSignature,
            )
            is TargetResolution.Ambiguous -> ApiElementResolution.Ambiguous(
                target = query,
                candidates = resolution.candidateDescriptions(),
            )
            is TargetResolution.NotFound -> ApiElementResolution.NotFound(
                target = query,
                hint = resolution.diagnosticHint,
                candidates = resolution.candidates.map { "${it.ref} ${it.label}".trim() },
            )
        }
    }

    override fun executeElement(element: ApiElementResolution.Resolved): ExecutionResult =
        StandaloneAgentHost.executeAtomicAction(element.action, store.loadConfig().riskGuardEnabled, element.observedSignature)

    override fun openUrl(uri: String): ApiOpenUrlResult = openUrlInternal(uri, resetStop = true)

    override fun openUrlForBatch(uri: String, resetStop: Boolean): ApiOpenUrlResult =
        openUrlInternal(uri, resetStop)

    private fun openUrlInternal(uri: String, resetStop: Boolean): ApiOpenUrlResult {
        val clean = uri.trim()
        val scope = runCatching { store.loadConfig().scopeMode }.getOrDefault(AgentScopeMode.DEV_TEST)
        if (!clean.startsWith("obot://", ignoreCase = true) || !isLaunchTargetAllowed(clean, scope)) {
            return ApiOpenUrlResult(ok = false, allowed = false, reason = "深链不在当前作用域允许范围")
        }
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(clean))
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        val receiver = context.packageManager.resolveActivity(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo ?: return ApiOpenUrlResult(ok = false, reason = "没有可打开目标深链的应用")
        if (!AgentPackages.isPackageAllowed(receiver.packageName, scope)) {
            return ApiOpenUrlResult(ok = false, allowed = false, reason = "接收应用不在当前作用域允许范围")
        }
        intent.setClassName(receiver.packageName, receiver.name)
        val launched = StandaloneAgentHost.executeAtomicAction(
            AgentAction.Launch(clean),
            store.loadConfig().riskGuardEnabled,
            launch = {
                AgentPackages.isPackageAllowed(receiver.packageName, store.loadConfig().scopeMode) &&
                    runCatching { context.startActivity(intent) }.isSuccess
            },
            resetStop = resetStop,
        )
        if (!launched.ok) {
            return ApiOpenUrlResult(ok = false, reason = launched.reason, errorCode = launched.error?.code)
        }
        if (!awaitForegroundPackage(receiver.packageName)) {
            return ApiOpenUrlResult(ok = false, reason = "深链已发出，未确认接收应用进入前台")
        }
        return ApiOpenUrlResult(ok = true, foregroundPackage = receiver.packageName)
    }

    private fun awaitForegroundPackage(expectedPackage: String, timeoutMs: Long = 1_200L): Boolean {
        val service = ObotAccessibilityService.instance ?: return false
        val observer = AccessibilityUiObserver(serviceProvider = { service }, transitionRetries = 0)
        val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        while (System.nanoTime() < deadline) {
            if (observer.snapshot().foregroundPackage == expectedPackage) return true
            try {
                Thread.sleep(100L)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return false
            }
        }
        return false
    }

    override fun clipboardRead(): String? = runCatching {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return null
        val clip = manager.primaryClip ?: return null
        if (clip.itemCount == 0) return null
        clip.getItemAt(0).coerceToText(context)?.toString()
    }.getOrNull()

    override fun clipboardWrite(text: String): Boolean = runCatching {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return false
        val clip = ClipData.newPlainText(CLIPBOARD_LABEL, text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        manager.setPrimaryClip(clip)
        true
    }.getOrDefault(false)

    override fun memoryJson(): JSONObject = JSONObject().apply {
        runCatching { store.loadMemory() }.getOrDefault(emptyMap()).forEach { (key, value) -> put(key, value) }
    }

    override fun putMemory(key: String, value: String): Boolean =
        store.putMemory(key, value, maxEntries = ApiMemoryPolicy.MAX_ENTRIES)

    override fun deleteMemory(key: String): Boolean =
        runCatching { store.removeMemory(key) }.getOrDefault(false)

    override fun minimalModeEnabled(): Boolean = store.loadConfig().minimalMode

    override fun exportBackup(passphrase: String): String? = runCatching {
        store.exportBackup(passphrase.toCharArray()) { state ->
            val defaults = AgentConfig()
            state.copy(
                config = state.config.copy(
                    vlmProfiles = emptyList(), activeVlmProfileId = null, hidToken = "", apiToken = "",
                    apiEnabled = defaults.apiEnabled, apiPort = defaults.apiPort,
                    riskGuardEnabled = defaults.riskGuardEnabled,
                    deviceId = "", deviceName = "", minimalMode = false,
                ),
                records = emptyList(),
            )
        }
    }.getOrNull()

    override fun importBackup(backup: String, passphrase: String): ApiBackupImportResult = try {
        store.restoreBackup(backup, passphrase.toCharArray()) { current, replacement ->
            val config = current.config
            require(replacement.config.settingsValidationError() == null)
            require(replacement.memory.size <= ApiMemoryPolicy.MAX_ENTRIES)
            require(replacement.memory.all { (key, value) -> ApiMemoryPolicy.putError(key, value) == null })
            replacement.copy(
                config = replacement.config.copy(
                    vlmProfiles = config.vlmProfiles, activeVlmProfileId = config.activeVlmProfileId,
                    hidToken = config.hidToken, apiToken = config.apiToken,
                    apiEnabled = config.apiEnabled, apiPort = config.apiPort,
                    riskGuardEnabled = config.riskGuardEnabled,
                    deviceId = config.deviceId, deviceName = config.deviceName,
                    minimalMode = config.minimalMode,
                ),
                records = current.records,
            )
        }
        ApiBackupImportResult.OK
    } catch (_: Exception) {
        ApiBackupImportResult.REJECTED
    }

    override fun clearRuntimeLogs(): Boolean? = StandaloneAgentHost.clearRuntimeLogsForApi(context, store)

    override fun voiceTranscript(): ApiVoiceTranscript =
        StandaloneAgentHost.latestVoiceTranscript()?.let {
            ApiVoiceTranscript(text = it.text, final = true, atMs = it.atMs)
        } ?: ApiVoiceTranscript()

    override fun listenForTranscript(timeoutMs: Long): ApiVoiceTranscript {
        val record = StandaloneAgentHost.captureVoiceTranscript(context, store, timeoutMs)
            ?: return ApiVoiceTranscript(timedOut = true)
        return ApiVoiceTranscript(text = record.text, final = true, atMs = record.atMs)
    }

    override fun pointerPolicy(): String =
        runCatching { SharedPrefsBlePointerPreferenceStore(context).loadPolicy().storageValue }
            .getOrDefault(BlePointerPolicy.AUTO.storageValue)

    override fun replacePointerPolicy(value: String): String? = runCatching {
        SharedPrefsBlePointerPreferenceStore(context)
            .replacePolicy(BlePointerPolicy.fromStorage(value))
            .storageValue
    }.getOrNull()

    override fun themeMode(): String =
        runCatching { ThemePreferences.load(context).storageValue }.getOrDefault(ThemeMode.SYSTEM.storageValue)

    override fun replaceThemeMode(value: String): String? = runCatching {
        ThemePreferences.replaceAndApply(context, ThemeMode.fromStorage(value)).storageValue
    }.getOrNull()

    override fun applyVoiceSourceMode() {
        runCatching { StandaloneAgentHost.syncVoiceSourceMode(store.loadConfig().voiceSourceMode) }
    }

    /**
     * 监听热切换在响应写出后异步执行：关闭或改端口时不能让当前工作线程在响应 flush 前自杀。
     */
    override fun syncApiListener(expected: AgentConfig, reservedSocket: java.net.ServerSocket?) {
        val appContext = context.applicationContext
        Thread({
            runCatching { OpenApiServiceHost.sync(appContext, store, reservedSocket, expected) }
                .onFailure { runCatching { reservedSocket?.close() } }
        }, "obot-api-listener-sync").apply { isDaemon = true }.start()
    }

    private fun com.obot.app.agent.RunResult.toApiResult(): ApiTaskResult = ApiTaskResult(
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
        const val CLIPBOARD_LABEL = "欧宝剪贴板"
    }
}

/**
 * 前台保活服务托管的内置 HTTP API：随「电脑控制」开关启停，服务销毁立即停止监听。
 * 单例控制器保留跨配置刷新的 API 任务账本；监听期间同步维护 `_obot._tcp` 广播。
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
    internal var accessibilityBoundProbe: () -> Boolean = { ObotAccessibilityService.instance != null }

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
    fun sync(
        context: Context,
        store: LocalAgentStore,
        reservedSocket: java.net.ServerSocket? = null,
        expected: AgentConfig? = null,
    ): Boolean {
        val config = runCatching { store.loadConfig() }.getOrNull()
        if (config == null) {
            reservedSocket?.close()
            return stop()
        }
        if (expected != null && (config.apiEnabled != expected.apiEnabled || config.apiPort != expected.apiPort)) {
            reservedSocket?.close()
            return manager.isRunning()
        }
        if (!config.apiEnabled) {
            reservedSocket?.close()
            return stop()
        }
        if (reservedSocket != null && reservedSocket.localPort != config.apiPort) {
            reservedSocket.close()
            return manager.isRunning()
        }
        if (!accessibilityBoundProbe()) {
            reservedSocket?.close()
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
        ).also { controller = it }
        val running = manager.apply(
            enabled = true,
            port = config.apiPort,
            controller = currentController,
            auditRoot = auditRoot,
            reservedSocket = reservedSocket,
        )
        if (running) startDiscovery(context, store) else stopDiscovery()
        return running
    }

    /** 改名、链路或外设状态变化后刷新广播；未开启时不做任何事。 */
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
        accessibilityBoundProbe = { ObotAccessibilityService.instance != null }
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
            edition = OpenApiController.EDITION_STANDALONE,
            peripheral = peripheralIdentityOf(snapshot) {
                // 广播板号与端点/面板同源：快照板号或已绑候选解析，解析为空才回旧标签。
                val candidates = appContext?.let { ctx ->
                    runCatching {
                        com.obot.app.bridge.BleDeviceDiscovery(ctx).bondedCandidates()
                    }.getOrDefault(emptyList())
                }.orEmpty()
                com.obot.app.agent.resolveBondedBoardId(snapshot, candidates)
                    .ifBlank { bondedPeripheralLabel().orEmpty() }
                    .takeIf { it.isNotBlank() }
            },
            link = peripheralLinkOf(snapshot),
        )
    }

    internal fun bondedPeripheralLabel(): String? = runCatching {
        val ctx = appContext ?: return@runCatching null
        val discovery = com.obot.app.bridge.BleDeviceDiscovery(ctx)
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
