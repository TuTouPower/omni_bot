package com.obot.app.agent

import android.Manifest
import android.app.KeyguardManager
import android.bluetooth.BluetoothDevice
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.MediaStore
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.location.Location
import android.location.LocationManager
import android.media.ImageReader
import android.os.HandlerThread
import android.view.Surface
import android.os.Environment
import android.provider.ContactsContract
import android.provider.Telephony
import android.webkit.MimeTypeMap
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.obot.app.bridge.AssetBundledFirmwareSource
import com.obot.app.bridge.BleBridgeSession
import com.obot.app.bridge.BleDeviceDiscovery
import com.obot.app.bridge.BleGattTransport
import com.obot.app.bridge.BleHidClient
import com.obot.app.bridge.BleHogpCoordinator
import com.obot.app.bridge.BleHogpPolicy
import com.obot.app.bridge.BundledFirmwareImage
import com.obot.app.bridge.BundledFirmwareLoader
import com.obot.app.bridge.BundledFirmwareManifest
import com.obot.app.bridge.BundledFirmwareManifestParser
import com.obot.app.bridge.BundledFirmwareSource
import com.obot.app.bridge.HidProtocol
import com.obot.app.bridge.BleOtaClient
import com.obot.app.bridge.BleOtaGatt
import com.obot.app.bridge.ControlTransport
import com.obot.app.bridge.AndroidWiredEndpointSource
import com.obot.app.bridge.HidLinkException
import com.obot.app.bridge.HidMode
import com.obot.app.bridge.OtaImageValidator
import com.obot.app.bridge.OtaPhase
import com.obot.app.bridge.OtaProtocolParser
import com.obot.app.bridge.OtaTransport
import com.obot.app.bridge.OtaUpgradeOutcome
import com.obot.app.bridge.UsbCdcDeviceFilter
import com.obot.app.bridge.UsbCdcTransport
import com.obot.app.bridge.UsbPeripheralKey
import com.obot.app.bridge.UsbSerialEndpoint
import com.obot.app.bridge.ValidatedOtaImage
import com.obot.app.bridge.WiredEndpointSource
import com.obot.app.executor.AndroidBleAbsProbe
import com.obot.app.executor.PointerExecutor
import com.obot.app.executor.SharedPrefsBlePointerPreferenceStore
import com.obot.app.input.TextInputRouter
import com.obot.app.service.AccessibilityUiObserver
import com.obot.app.service.ObotAccessibilityService
import com.obot.app.service.AutoRecoveryPreferences
import com.obot.app.service.CaptureShotResult
import com.obot.app.service.OnDemandFrameSource
import com.obot.app.service.UsbPeripheralWatcher
import com.obot.app.ui.MainActivity
import com.obot.app.voice.AudioRecordPhoneMicCapture
import com.obot.app.voice.FilteredVoiceFeedback
import com.obot.app.voice.PhoneMicCapture
import com.obot.app.voice.PhoneMicPermission
import com.obot.app.voice.RecordPermissionActivity
import com.obot.app.voice.StandaloneVoiceRuntime
import com.obot.app.voice.VoiceDialogState
import com.obot.app.voice.VoiceRoutingPolicy
import com.obot.app.voice.VoiceNotice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

internal object BleAutoReconnectBackoff {
    private val DELAYS_MS = longArrayOf(2_000L, 4_000L, 8_000L, 15_000L, 30_000L, 60_000L)
    const val MAX_BACKGROUND_ATTEMPTS = 12

    fun delayForAttempt(attempt: Int): Long =
        DELAYS_MS[attempt.coerceAtLeast(0).coerceAtMost(DELAYS_MS.lastIndex)]
}

internal data class OtaUiState(
    val active: Boolean = false,
    val selectedImage: ValidatedOtaImage? = null,
    val selectedSummary: String = "未选择固件包",
    val phase: OtaPhase? = null,
    val progressPercent: Int = 0,
    val statusMessage: String = "",
    val errorMessage: String? = null,
    val bundledManifest: BundledFirmwareManifest? = null,
    val bundledError: String? = null,
)

/** 生产入口总装：管理蓝牙执行桥、按需取屏画面源、语音交互、无线固件升级、跨应用胶囊状态与全局急停。 */
internal object StandaloneAgentHost {
    /** Wired control link: native USB CDC transport plus its numbered-command client. */
    private class WiredSession(
        val transport: UsbCdcTransport,
        val client: BleHidClient,
        /** Device that backs this session; null when the link was opened outside the watcher. */
        val deviceKey: UsbPeripheralKey? = null,
    )

    private const val TAG = "ObotStandalone"
    private val lock = Any()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val emergencyExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "obot-hard-stop").apply { isDaemon = true }
    }
    private val taskRunning = AtomicBoolean(false)
    private val atomicRunning = AtomicBoolean(false)
    private val otaRunning = AtomicBoolean(false)
    private val executionLock = Any()
    private val otaCancelled = AtomicBoolean(false)
    private val peripheralFlow = MutableStateFlow(PeripheralStatusSnapshot())
    private val otaFlow = MutableStateFlow(OtaUiState())
    private val sessionFlow = MutableStateFlow(LiveSessionState())
    private val recordVersionFlow = MutableStateFlow(0L)
    private val vlmHttpClient: OkHttpClient = VlmClient.defaultHttpClient()

    val peripheralState: StateFlow<PeripheralStatusSnapshot> = peripheralFlow.asStateFlow()
    val otaState: StateFlow<OtaUiState> = otaFlow.asStateFlow()
    val sessionState: StateFlow<LiveSessionState> = sessionFlow.asStateFlow()
    val recordVersion: StateFlow<Long> = recordVersionFlow.asStateFlow()

    @Volatile private var otaTransportFactory: ((Context, String) -> OtaTransport)? = null
    @Volatile private var testBundledFirmwareSource: BundledFirmwareSource? = null

    private val reconnectExecutor = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "obot-ble-autoreconnect").apply { isDaemon = true }
    }
    private val autoReconnectInFlight = AtomicBoolean(false)
    private var pendingReconnectCancel: (() -> Unit)? = null
    private var reconnectGeneration: Long = 0L

    @Volatile internal var lastAppContext: Context? = null
    @Volatile private var runtimeLogs: RuntimeLogStore? = null
    @Volatile private var session: BleBridgeSession? = null
    @Volatile private var transport: BleGattTransport? = null
    @Volatile private var wiredSession: WiredSession? = null
    @Volatile private var usbWatcher: UsbPeripheralWatcher? = null
    @Volatile private var wiredEndpointSource: WiredEndpointSource? = null
    /** 测试接缝：覆盖 USB 拔线后的蓝牙回退动作，避免单测触达真实 BluetoothManager。 */
    @Volatile internal var bleRestoreOverride: ((Context, String) -> Unit)? = null
    @Volatile private var clientOverride: BleHidClient? = null
    @Volatile private var pointerExecutor: PointerExecutor? = null
    @Volatile private var textRouter: TextInputRouter? = null
    @Volatile private var voiceRuntime: StandaloneVoiceRuntime? = null
    private val voiceTranscriptTracker = VoiceTranscriptTracker()
    @Volatile private var uiVoiceStatusObserver: ((String) -> Unit)? = null
    @Volatile internal var testVlmHttpClient: OkHttpClient? = null
    @Volatile internal var autoReconnectConnector: ((Context, String) -> PeripheralStatusSnapshot)? = null
    @Volatile internal var autoReconnectScheduler: ((Long, () -> Unit) -> () -> Unit)? = null
    @Volatile internal var bondedPeripheralChecker: ((Context) -> Boolean)? = null
    @Volatile internal var savedTokenResolver: ((Context) -> String)? = null
    @Volatile internal var hogpPolicy: BleHogpPolicy = BleHogpPolicy.DEFAULT
    @Volatile internal var hidInputMountedChecker: (() -> Boolean)? = null
    @Volatile internal var phoneMicCaptureProvider: (Context) -> PhoneMicCapture = { defaultPhoneMicCapture() }
    /** 测试接缝：覆盖连接/重连时的收音模式解析；为 null 时读已保存配置。 */
    @Volatile internal var voiceSourceModeResolver: (() -> VoiceSourceMode)? = null
    /** 测试接缝：覆盖原子动作围栏的作用域解析；为 null 时读已保存配置（回落 DAILY）。 */
    @Volatile internal var scopeModeProvider: (() -> AgentScopeMode)? = null
    @Volatile internal var recordPermissionChecker: (Context) -> Boolean = { ctx ->
        ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
    @Volatile internal var recordPermissionRequester: () -> Boolean = defaultRecordPermissionRequester()
    @Volatile internal var externalStorageManagerChecker: () -> Boolean = { Environment.isExternalStorageManager() }
    @Volatile internal var cameraPhotoCapture: (Context) -> ByteArray? = { context -> Camera2Capture.capture(context) }
    @Volatile internal var currentLocationFetcher: (Context, Boolean) -> com.obot.app.api.ApiLocationResult =
        { context, fine -> fetchCurrentLocationOnce(context, fine) }
    @Volatile private var lastFirmwareHidReady: Boolean = false
    @Volatile private var lastFirmwareBleHidReady: Boolean = false
    @Volatile private var registeredInputManager: InputManager? = null
    @Volatile private var registeredInputListener: InputManager.InputDeviceListener? = null
    @Volatile private var connectedHidToken: String = ""

    internal fun activeHidToken(): String = connectedHidToken

    internal fun isRecordPermissionGranted(): Boolean =
        lastAppContext?.let { recordPermissionChecker(it) } ?: false

    private fun defaultPhoneMicCapture(): PhoneMicCapture =
        AudioRecordPhoneMicCapture(
            onCaptureActive = { active ->
                ObotAccessibilityService.instance?.setMicrophoneForeground(active) ?: false
            },
        )

    /**
     * 待命态录音权限入口：主界面可能已 finish，改由透明 Activity 承载系统请求，
     * 并同时投递带 PendingIntent 的通知，避免后台拉起 Activity 被系统拦截时静默失败。
     */
    private fun defaultRecordPermissionRequester(): () -> Boolean = {
        val context = lastAppContext
        if (context == null) {
            false
        } else {
            VoiceNotice.showPermissionRequest(context)
            RecordPermissionActivity.request(context)
        }
    }

    /** 系统录音权限结果：允许后补开被拦下的收音，拒绝时给出通知+文案引导。 */
    internal fun onRecordPermissionResult(granted: Boolean) {
        val context = lastAppContext ?: return
        if (granted) VoiceNotice.clearPermission(context) else VoiceNotice.showPermissionDenied(context)
        voiceRuntime?.onPhonePermissionResult(granted)
    }

    /** 主界面销毁后释放其状态观察者，待命态语音状态改走通知兜底。 */
    internal fun clearUiVoiceStatusObserver() {
        uiVoiceStatusObserver = null
    }

    fun isTaskRunning(): Boolean = taskRunning.get()

    fun isExecutionBusy(): Boolean = taskRunning.get() || atomicRunning.get() || otaRunning.get()

    fun ensureInitialized() {
        synchronized(lock) {
            if (AgentStopHub.isDefaultHid()) {
                AgentStopHub.installHid(object : HidControl {
                    override fun releaseAll() {
                        releasePeripheral()
                    }
                })
            }
            AgentStopHub.installStopListener {
                voiceRuntime?.cancelAll()
                sessionFlow.update { current ->
                    when (current.phase) {
                        CapsulePhase.RUNNING, CapsulePhase.ASKING -> current.copy(
                            phase = CapsulePhase.STOPPED,
                            stepText = "已急停",
                            voiceListening = false,
                            speaking = false,
                            speakingText = "",
                        )
                        CapsulePhase.SPEAKING -> LiveSessionState()
                        else -> current.copy(speaking = false, speakingText = "")
                    }
                }
            }
        }
    }

    /** 随时打断并终止当前 TTS 语音播报（解除外设静音并收起纯播报胶囊，不影响已完成记录或待回答追问）。 */
    fun stopSpeaking() {
        voiceRuntime?.speech?.cancel()
        applySpeakingState(speaking = false, text = "")
    }

    private fun onVoiceSpeakingChanged(speaking: Boolean, text: String) {
        val effective = speaking && (voiceRuntime?.speech?.isSpeaking() != false)
        applySpeakingState(effective, text)
    }

    private fun applySpeakingState(speaking: Boolean, text: String) {
        sessionFlow.update { cur ->
            if (speaking) {
                val clean = text.trim()
                when (cur.phase) {
                    CapsulePhase.HIDDEN -> cur.copy(
                        phase = CapsulePhase.SPEAKING,
                        stepText = clean,
                        speaking = true,
                        speakingText = clean,
                    )
                    CapsulePhase.SPEAKING -> cur.copy(
                        stepText = clean.ifBlank { cur.stepText },
                        speaking = true,
                        speakingText = clean.ifBlank { cur.speakingText },
                    )
                    else -> cur.copy(
                        speaking = true,
                        speakingText = clean,
                    )
                }
            } else {
                when (cur.phase) {
                    CapsulePhase.SPEAKING -> LiveSessionState()
                    else -> if (cur.speaking || cur.speakingText.isNotEmpty()) {
                        cur.copy(speaking = false, speakingText = "")
                    } else {
                        cur
                    }
                }
            }
        }
    }

    fun dismissSessionOverlay() {
        val currentPhase = sessionFlow.value.phase
        if (currentPhase != CapsulePhase.RUNNING) {
            voiceRuntime?.cancelAll()
        }
        sessionFlow.update { current ->
            if (current.phase == CapsulePhase.RUNNING) current else LiveSessionState()
        }
    }

    internal fun updateSessionForPreviewOrTest(state: LiveSessionState) {
        sessionFlow.value = state
    }

    /**
     * 监听原生 USB 插拔：授权 CDC 复合设备即接管为有线控制链路，拔线清理并回退 BLE。
     *
     * 有线链路不需要蓝牙权限或配对；USB 权限仅在未授权时申请一次。
     * 注册接收器后立即做一次已插入设备对账：进程冷启动、无障碍服务重绑或
     * Activity 由 `USB_DEVICE_ATTACHED` 拉起时，广播早已派发完毕，只能靠这次对账接管，
     * 否则固件静默 BLE 广播期间会没有任何可用控制通道。
     */
    fun ensureUsbWatcher(context: Context) {
        val appContext = context.applicationContext
        lastAppContext = appContext
        applyKeepAwakeFromConfig(appContext)
        synchronized(lock) {
            if (usbWatcher == null) {
                val watcher = UsbPeripheralWatcher(
                    context = appContext,
                    onDeviceAttached = { key -> scheduleWiredReconcile(attached = true, deviceKey = key) },
                    onDeviceDetached = { key -> scheduleWiredReconcile(attached = false, deviceKey = key) },
                )
                usbWatcher = watcher
                watcher.start()
            }
        }
        scheduleWiredReconcile(attached = true, deviceKey = null)
    }

    private fun scheduleWiredReconcile(attached: Boolean, deviceKey: UsbPeripheralKey?) {
        val appContext = lastAppContext ?: return
        reconnectExecutor.execute {
            runCatching {
                if (attached) handleUsbAttached(appContext, deviceKey) else handleUsbDetached(appContext, deviceKey)
            }.onFailure { Log.w(TAG, "USB 热切处理失败: ${it.message}") }
        }
    }

    internal fun handleUsbAttached(context: Context, deviceKey: UsbPeripheralKey?) {
        // Attach filtering stays in the discovery layer; an unknown vendor is
        // refused here so unrelated plugs never prompt for USB permission.
        if (deviceKey != null && deviceKey.vendorId != UsbCdcDeviceFilter.ESPRESSIF_VENDOR_ID) return
        val active = synchronized(lock) { wiredSession }
        if (active != null && active.client.connected) return
        // A wired session whose auth layer died cannot recover in place: drop it
        // so a fresh CDC handshake can be opened on the endpoint below.
        val hadDeadWired = active != null
        if (hadDeadWired) synchronized(lock) { closeWiredLocked() }
        val source = wiredEndpointSource
            ?: AndroidWiredEndpointSource().also { wiredEndpointSource = it }
        val endpoint = runCatching {
            source.acquire(context.applicationContext, requestPermission = true)
        }.getOrNull()
        if (endpoint == null) {
            if (hadDeadWired) restoreBleAfterWired(context, connectedHidToken)
            return
        }
        attachWiredControl(
            context = context,
            endpoint = endpoint.endpoint,
            deviceKey = deviceKey ?: endpoint.deviceKey,
        )
    }

    /**
     * 拔线：只有当前有线会话所依赖的设备真正离开时才断开。
     *
     * 系统未提供 `EXTRA_DEVICE`（null）或拔出的是鼠标/存储盘等其他设备时保持
     * 会话不动——真实广播总是携带设备，未知来源不足以否定一条健康链路。
     */
    internal fun handleUsbDetached(context: Context, deviceKey: UsbPeripheralKey?): PeripheralStatusSnapshot {
        if (deviceKey == null) return peripheralFlow.value
        val active = synchronized(lock) { wiredSession } ?: return peripheralFlow.value
        val activeKey = active.deviceKey ?: return peripheralFlow.value
        if (activeKey.deviceId != deviceKey.deviceId) return peripheralFlow.value
        return detachWiredControl(context)
    }

    /**
     * 有线接管：先关闭 BLE 会话释放其输入，再建立 CDC 会话并优先走 `usb_abs`。
     * 握手失败时恢复原 BLE 连接，绝不并发双写。
     */
    internal fun attachWiredControl(
        context: Context,
        endpoint: UsbSerialEndpoint,
        token: String? = null,
        deviceKey: UsbPeripheralKey? = null,
    ): PeripheralStatusSnapshot {
        val appContext = context.applicationContext
        lastAppContext = appContext
        ensureInitialized()
        refreshBundledFirmware(appContext)
        val trimmed = (token ?: resolveSavedHidToken(appContext)).trim()
        var restoreBle = false
        synchronized(lock) {
            closeWiredLocked()
            val hadBle = session != null || clientOverride != null
            cancelBackgroundReconnectLocked()
            closeSessionLocked()
            val newTransport = UsbCdcTransport(endpoint)
            val client = BleHidClient(newTransport, trimmed) { handleWiredSessionLost(newTransport) }
            val connected = try {
                if (!newTransport.connect()) {
                    false
                } else {
                    client.connect()
                    true
                }
            } catch (error: Exception) {
                Log.w(TAG, "有线控制握手失败: ${error.message}")
                false
            }
            if (!connected) {
                runCatching { client.close() }
                restoreBle = hadBle
                updatePeripheral {
                    disconnectedPeripheralSnapshot(it, "usb").copy(
                        linkSummary = "USB 控制通道未建立",
                        lastError = "USB 有线鉴权失败：请确认外设已刷新版固件",
                    )
                }
            } else {
                wiredSession = WiredSession(newTransport, client, deviceKey)
                newTransport.onDisconnected = { handleWiredLinkLost(newTransport) }
                connectedHidToken = trimmed
                AutoRecoveryPreferences.markPeripheralConnected(appContext)
                installControlStackLocked(
                    appContext = appContext,
                    client = client,
                    identity = newTransport.peripheralIdentity(),
                    kind = ControlTransport.USB_CDC,
                )
            }
        }
        if (restoreBle) restoreBleAfterWired(appContext, trimmed)
        return peripheralFlow.value
    }

    /** 拔线：立即清理有线传输与指针栈，随后按主人绑定记录回退 BLE。 */
    internal fun detachWiredControl(context: Context): PeripheralStatusSnapshot {
        val appContext = context.applicationContext
        var wasWired: Boolean
        synchronized(lock) {
            wasWired = wiredSession != null
            if (wasWired) {
                closeWiredLocked()
                pointerExecutor = null
                textRouter = null
                lastFirmwareHidReady = false
                lastFirmwareBleHidReady = false
                updatePeripheral {
                    disconnectedPeripheralSnapshot(it, "usb_unplugged").copy(
                        linkSummary = "USB 已断开",
                        lastError = "USB 控制通道已断开",
                    )
                }
            }
        }
        if (wasWired) restoreBleAfterWired(appContext)
        return peripheralFlow.value
    }

    private fun closeWiredLocked() {
        val active = wiredSession ?: return
        wiredSession = null
        active.transport.onDisconnected = null
        // client.close() closes the transport; markDisconnected keeps
        // resetOnReconnect so a BLE fallback first sends `reset`.
        runCatching { active.client.close() }
    }

    private fun handleWiredLinkLost(source: UsbCdcTransport) {
        if (wiredSession?.transport !== source) return
        val appContext = lastAppContext ?: return
        reconnectExecutor.execute { runCatching { detachWiredControl(appContext) } }
    }

    /**
     * The wired client lost its authenticated session (a tagged `err auth` that
     * could not be retried mid-gesture, for example). The transport is still open,
     * so no `onDisconnected` fires and the old code kept reporting `usb_cdc`
     * forever. Publish the honest disconnected state, then reattach when the
     * device is still present or fall back to Bluetooth when it is gone.
     */
    private fun handleWiredSessionLost(source: UsbCdcTransport) {
        if (wiredSession?.transport !== source) return
        val appContext = lastAppContext ?: return
        updatePeripheral { disconnectedPeripheralSnapshot(it, "usb_session_lost") }
        reconnectExecutor.execute {
            runCatching {
                if (synchronized(lock) { wiredSession?.transport !== source }) return@runCatching
                if (source.isAttached()) {
                    handleUsbAttached(appContext, null)
                    // A device that stays plugged but refuses a fresh handshake
                    // must not leave the phone with no control link at all.
                    val recovered = synchronized(lock) {
                        wiredSession != null || session != null || clientOverride != null
                    }
                    if (!recovered) restoreBleAfterWired(appContext, connectedHidToken)
                } else {
                    detachWiredControl(appContext)
                }
            }.onFailure { Log.w(TAG, "USB 有线会话恢复失败: ${it.message}") }
        }
    }

    private fun restoreBleAfterWired(context: Context, preferredToken: String? = null) {
        val token = preferredToken?.takeIf { it.isNotBlank() }
            ?: connectedHidToken.ifBlank { resolveSavedHidToken(context) }
        val override = bleRestoreOverride
        if (override != null) {
            override(context, token)
            return
        }
        if (runCatching { checkHasBondedPeripheral(context) }.getOrDefault(false)) {
            connectPeripheral(context, token)
            return
        }
        updatePeripheral { it.copy(lastError = "USB 已断开，未发现已绑定的蓝牙外设") }
    }

    /**
     * 连接外设控制通道。`targetAddress` 非空时只连该 MAC（扫码/选板场景），
     * 不会退回「上次设备/首个已绑板」，避免多板环境下连错板。
     */
    fun connectPeripheral(
        context: Context,
        token: String,
        targetAddress: String? = null,
    ): PeripheralStatusSnapshot {
        val appContext = context.applicationContext
        lastAppContext = appContext
        ensureInitialized()
        refreshBundledFirmware(appContext)
        // 有线控制已就绪时禁止并行打开 GATT 会话，避免双写。
        if (wiredSession != null) return peripheralFlow.value
        val trimmed = token.trim()
        val target = targetAddress?.trim()?.takeIf { it.isNotEmpty() }
        // 免口令：空口令时 BleHidClient 发裸 `hello`，固件只在 SMP 加密的主人链路上接受。
        val coordinator = BleHogpCoordinator(
            policy = hogpPolicy,
            isHidInputMounted = { hidInputMountedChecker?.invoke() ?: BleHogpCoordinator.isPeripheralInputDeviceMounted() },
            nudgeHidHost = {
                val dev = runCatching {
                    val disc = BleDeviceDiscovery(appContext)
                    target?.let { disc.resolveDevice(it) }
                        ?: disc.resolveLastDevice()
                        ?: disc.bondedCandidates().firstOrNull()
                }.getOrNull()
                BleHogpCoordinator.bestEffortNudgeHidHost(appContext, dev)
            },
        )
        if (checkHasBondedPeripheral(appContext)) coordinator.yieldForSystemHogpBeforeGatt()
        val initial = openSingleGattSession(appContext, trimmed, coordinator, target)
        if (!initial.connected || initial.hidReady || initial.mode == HidMode.USB_ABS) {
            return initial
        }
        val recovered = coordinator.recoverSplitBrainIfNeeded(
            initial = initial,
            pollCurrentSnapshot = {
                val liveClient = synchronized(lock) { activeClient() }
                if (liveClient?.connected == true) {
                    updatePeripheral { cur -> mergeRefreshedSnapshot(cur, buildConnectedPeripheralSnapshot(liveClient)) }
                } else {
                    peripheralFlow.value
                }
            },
            releaseGattSession = { synchronized(lock) { closeSessionLocked() } },
            reconnectGattSession = { openSingleGattSession(appContext, trimmed, coordinator, target) },
        )
        return updatePeripheral { recovered }
    }

    internal fun statusJsonHandler(source: BleGattTransport): (String) -> Unit = { rawJson ->
        if (transport === source) applyLiveStatusJson(rawJson)
    }

    internal fun beforeReconnectHook(
        appContext: Context,
        coordinator: BleHogpCoordinator,
    ): (BluetoothDevice) -> Unit = { dev ->
        BleHogpCoordinator.bestEffortNudgeHidHost(appContext, dev)
        coordinator.yieldForSystemHogpBeforeGatt()
    }

    internal fun shouldRetryConnectAfterRefresh(
        refreshed: PeripheralStatusSnapshot,
        otaInProgress: Boolean,
    ): Boolean = !refreshed.hidReady && refreshed.mode != HidMode.USB_ABS && !otaInProgress

    private fun openSingleGattSession(
        appContext: Context,
        trimmed: String,
        coordinator: BleHogpCoordinator,
        targetAddress: String? = null,
    ): PeripheralStatusSnapshot = synchronized(lock) {
        closeSessionLocked()
        val newTransport = BleGattTransport(appContext)
        newTransport.smpSettleDelayProvider = { coordinator.smpSettleDelayMs() }
        newTransport.onAudioPacket = { packet -> voiceRuntime?.onBleAudioPacket(packet) }
        newTransport.onStatusJson = statusJsonHandler(newTransport)
        newTransport.onControlEvent = { event ->
            if (transport === newTransport) handlePeripheralControlEvent(event)
        }
        val discovery = BleDeviceDiscovery(appContext)
        val targetDevice = targetAddress?.let { discovery.resolveDevice(it) }
        var created: BleBridgeSession? = null
        val newSession = BleBridgeSession(
            transport = newTransport,
            discovery = discovery,
            token = trimmed,
            reconnectDelayMs = com.obot.app.bridge.BleControlGatt.RECONNECT_DELAY_MS,
            resolveReconnectDevice = {
                targetAddress?.let { discovery.resolveDevice(it) } ?: discovery.resolveLastDevice()
            },
            connectTransport = { newTransport.connect(it) },
            beforeReconnectAttempt = beforeReconnectHook(appContext, coordinator),
            onStateChanged = { state -> created?.let { handleLinkTransition(it, state) } },
        )
        created = newSession
        val connectOutcome = try {
            val connected = if (targetDevice != null) {
                newSession.connect(targetDevice)
            } else if (targetAddress != null) {
                false
            } else {
                newSession.connect()
            }
            when {
                connected -> null
                targetAddress != null -> "未找到已配对的目标板 $targetAddress，请重新扫码或先完成系统蓝牙配对"
                else -> "请先在系统蓝牙中配对 AI Fei Bluetooth HID 并确保外设上电"
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "connectPeripheral missing bluetooth permission: ${e.message}")
            "缺少蓝牙连接权限，请在系统设置授予附近设备权限"
        } catch (e: HidLinkException) {
            Log.w(TAG, "connectPeripheral link error: ${e.message}")
            "外设鉴权或通信失败：${e.message}"
        } catch (e: Exception) {
            Log.w(TAG, "connectPeripheral failed: ${e.message}")
            "外设连接失败：${e.message}"
        }
        if (connectOutcome != null) {
            newSession.close()
            return@synchronized updatePeripheral {
                connectFailedPeripheralSnapshot(it, connectOutcome)
            }
        }
        cancelBackgroundReconnectLocked()
        connectedHidToken = trimmed
        AutoRecoveryPreferences.markPeripheralConnected(appContext)
        bindConnectedSessionLocked(appContext, newSession, newTransport)
    }

    fun selectWakeWord(wordId: String): Boolean {
        val client = activeClient() ?: return false
        val ok = runCatching { client.wakeSet(wordId) }.getOrDefault(false)
        if (ok) {
            updatePeripheral { it.copy(activeWakeWord = wordId, lastError = null) }
        } else {
            updatePeripheral { it.copy(lastError = "切换唤醒词失败：$wordId") }
        }
        return ok
    }

    /** 把当前收音源策略同步给固件（强制手机麦 `p` / 自动跟随 `a`）。 */
    fun syncVoiceSourceMode(mode: VoiceSourceMode) {
        voiceRuntime?.syncVoiceSourceMode(mode)
    }

    private fun resolveVoiceSourceMode(store: LocalAgentStore): VoiceSourceMode =
        voiceSourceModeResolver?.invoke() ?: store.loadConfig().voiceSourceMode

    /** 通过聊天框底部麦克风或悬浮胶囊主动通知外置 ESP32 开启免唤醒收音窗（追问态保留上下文，绝不接管手机内置麦克风）。 */
    fun triggerManualVoiceListen(
        context: Context,
        store: LocalAgentStore,
        onCaptureStarted: ((Long) -> Unit)? = null,
        onStatus: ((String) -> Unit)? = null,
    ): Boolean {
        val peripheral = peripheralFlow.value
        val mode = runCatching { store.loadConfig().voiceSourceMode }.getOrDefault(VoiceSourceMode.AUTO)
        val phoneAvailable = VoiceRoutingPolicy.usePhoneMic(mode, peripheral.connected, peripheral.micState)
        if (!peripheral.connected && !phoneAvailable) return false
        if (sessionFlow.value.speaking || sessionFlow.value.phase == CapsulePhase.SPEAKING) {
            stopSpeaking()
        }
        val runtime = ensureVoiceRuntime(context.applicationContext, store, uiObserver = onStatus)
        val snap = sessionFlow.value
        val question = snap.pendingQuestion
        // 语音重开同样受不可逆确认 TTL 约束（t0112 f0011）：过期不重开收音。
        if (irreversibleConfirmationExpired(snap)) {
            expireIrreversibleConfirmation()
            return false
        }
        return if (snap.phase == CapsulePhase.ASKING && !question.isNullOrBlank()) {
            val baseGoal = snap.activeGoal.ifBlank { snap.displayGoal }
            runCatching { runtime.reopenFollowUpListen(baseGoal, question, onCaptureStarted) }.getOrDefault(false)
        } else {
            runCatching { runtime.openManualVoiceListen(onCaptureStarted) }.getOrDefault(false)
        }
    }

    /** 清空全部任务对话记录并同步刷新界面流，保留配置、密钥与用户记忆。 */
    fun clearTaskHistory(store: LocalAgentStore) {
        store.clearRecords()
        sessionFlow.update { current ->
            if (current.phase == CapsulePhase.RUNNING) current else LiveSessionState()
        }
        recordVersionFlow.value = recordVersionFlow.value + 1
    }

    /** 应用私有目录中的运行日志与逐步截图留存，按用户配置的容量上限滚动裁剪。 */
    internal fun runtimeLogStore(context: Context, agentStore: LocalAgentStore): RuntimeLogStore {
        val root = File(context.applicationContext.filesDir, RuntimeLogStore.DIRECTORY)
        synchronized(lock) {
            runtimeLogs?.let { existing -> if (existing.root == root) return existing }
            return RuntimeLogStore(
                root = root,
                quotaBytes = { agentStore.loadConfig().runtimeLogQuotaMb.toLong() * RuntimeLogStore.MB },
            ).also { runtimeLogs = it }
        }
    }

    fun clearRuntimeLogs(context: Context, store: LocalAgentStore) {
        runtimeLogStore(context, store).clearAll()
    }

    internal fun clearRuntimeLogsForApi(context: Context, store: LocalAgentStore): Boolean? {
        synchronized(executionLock) {
            if (isExecutionBusy()) return null
            atomicRunning.set(true)
        }
        return try {
            clearRuntimeLogs(context, store)
            true
        } catch (error: Exception) {
            false
        } finally {
            releaseExecutionClaim(task = false)
        }
    }

    /** 后续开放 API（t0125）只读查询入口。 */
    internal fun runtimeLogReader(context: Context, store: LocalAgentStore): RuntimeLogReader =
        runtimeLogStore(context, store)

    /** 开放 API 异步任务：同步抢占全机执行槽，终态回调一次。 */
    internal fun startGoalForApi(
        context: Context,
        goal: String,
        store: LocalAgentStore,
        displayGoal: String = goal,
        onFinished: (RunResult) -> Unit,
    ): Boolean {
        ensureInitialized()
        val appContext = context.applicationContext
        val config = store.loadConfig()
        if (config.validationError() != null) return false
        synchronized(executionLock) {
            if (otaRunning.get() || taskRunning.get() || atomicRunning.get()) return false
            taskRunning.set(true)
        }
        scope.launch {
            val result = try {
                runManagedGoal(
                    appContext = appContext,
                    goal = goal,
                    store = store,
                    onStatus = {},
                    notifyVoiceFollowUp = false,
                    reportTerminalOnStatus = false,
                    source = TaskRecord.SOURCE_TYPED,
                    displayGoal = displayGoal,
                    presetExecutionClaim = true,
                )
            } catch (error: Exception) {
                Log.w(TAG, "open api task failed: ${error.message}")
                RunResult(
                    LocalAgentRuntime.STATUS_BLOCKED_EXECUTION,
                    0,
                    blockedReason = error.message ?: error.javaClass.simpleName,
                )
            }
            runCatching { onFinished(result) }
        }
        return true
    }

    /** 开放 API 追问续跑：与聊天框、语音续答共享同一上下文合并语义。 */
    /** 不可逆确认过期（t0112 f0006/f0011）：ASKING 且问题为不可逆确认、已逾 TTL。 */
    private fun irreversibleConfirmationExpired(snap: LiveSessionState): Boolean =
        snap.phase == CapsulePhase.ASKING &&
            IrreversibleActionGate.isIrreversibleConfirmationQuestion(snap.pendingQuestion) &&
            IrreversibleActionGate.isConfirmationExpired(snap.pendingQuestionAtMs, System.currentTimeMillis())

    /** 供控制器区分过期终态化与忙碌拒绝（t0112 f0012）：墓碑已置或当前 ASKING 已过期即真。 */
    internal fun wasIrreversibleConfirmationExpired(): Boolean {
        val snap = sessionFlow.value
        return snap.irreversibleExpired || irreversibleConfirmationExpired(snap)
    }

    private fun expireIrreversibleConfirmation() {
        sessionFlow.value = LiveSessionState(
            phase = CapsulePhase.HANDOFF,
            stepText = "不可逆操作确认已过期，任务已终止",
            irreversibleExpired = true,
        )
    }

    internal fun submitFollowUpForApi(
        context: Context,
        answer: String,
        store: LocalAgentStore,
        onFinished: (RunResult) -> Unit,
    ): Boolean {
        val snap = sessionFlow.value
        val cleanAnswer = answer.trim()
        if (cleanAnswer.isEmpty()) return false
        if (snap.irreversibleExpired) return false
        // 不可逆确认过期（t0112 f0006/f0011）：迟到回答不再授权，置过期墓碑并拒绝续跑。
        if (irreversibleConfirmationExpired(snap)) {
            expireIrreversibleConfirmation()
            return false
        }
        voiceRuntime?.cancelAll()
        val combinedGoal = if (snap.phase == CapsulePhase.ASKING && !snap.pendingQuestion.isNullOrBlank()) {
            val base = snap.activeGoal.ifBlank { snap.displayGoal }
            "$base\n（上一步向用户确认：${snap.pendingQuestion}；用户补充回答：$cleanAnswer）"
        } else {
            cleanAnswer
        }
        return startGoalForApi(
            context = context,
            goal = combinedGoal,
            store = store,
            displayGoal = cleanAnswer,
            onFinished = onFinished,
        )
    }

    /** 开放 API 原子操作：与本地任务共用全机执行槽，动作统一走 PeripheralActuator 外设边界。 */
    internal fun executeAtomicAction(
        action: AgentAction,
        riskGuardEnabled: Boolean,
        observedSignature: String? = null,
        launch: ((String) -> Boolean)? = null,
        resetStop: Boolean = true,
    ): ExecutionResult {
        ensureInitialized()
        synchronized(executionLock) {
            if (otaRunning.get() || taskRunning.get() || atomicRunning.get()) {
                return ExecutionResult(
                    ok = false,
                    reason = "已有任务或原子操作在执行，请先等待或急停",
                    error = ActionError(ActionErrorCode.BUSY, "已有任务或原子操作在执行，请先等待或急停", retryable = true),
                )
            }
            atomicRunning.set(true)
        }
        // batch 步间不得逐项 reset 急停态：仅整批首步 reset，后续步透传既有停态（t0151 f0001）。
        val stop = AgentStopHub.controller().apply { if (resetStop) reset() }
        val appContext = lastAppContext
        val scopeMode = scopeModeProvider?.invoke() ?: appContext?.let {
            runCatching { LocalAgentStore(it, AndroidKeystoreSecretStore(it)).loadConfig().scopeMode }.getOrDefault(AgentScopeMode.DAILY)
        } ?: AgentScopeMode.DAILY
        val service = ObotAccessibilityService.instance
        val snapshot = service?.let {
            AccessibilityUiObserver(
                serviceProvider = { it },
                packageAllowed = { pkg -> AgentPackages.isPackageAllowed(pkg, scopeMode) },
            ).snapshot()
        }
        val guardReason = AtomicGuardPolicy.evaluate(action, riskGuardEnabled, snapshot)
        if (guardReason != null) {
            releaseExecutionClaim(task = false)
            return ExecutionResult(
                ok = false,
                reason = "风险拦截：$guardReason",
                error = ActionError(ActionErrorCode.RISK_BLOCKED, "风险拦截：$guardReason", retryable = false),
            )
        }
        if (snapshot != null) {
            if (AgentPackages.isSelfPackage(snapshot.foregroundPackage) &&
                !ActionGuardrailState.isAllowedOnSelfApp(action)
            ) {
                releaseExecutionClaim(task = false)
                return ExecutionResult(
                    ok = false,
                    reason = "风险拦截：禁止对助手自身界面执行原子操作",
                    error = ActionError(
                        ActionErrorCode.RISK_BLOCKED,
                        "风险拦截：禁止对助手自身界面执行原子操作",
                        retryable = false,
                    ),
                )
            }
            // 开发测试模式的包名围栏独立于风险开关继续生效（仅能判定前台包名时校验）。
            if (!riskGuardEnabled && scopeMode == AgentScopeMode.DEV_TEST && !snapshot.locked &&
                !AgentPackages.isPackageAllowed(snapshot.foregroundPackage, scopeMode)
            ) {
                releaseExecutionClaim(task = false)
                return ExecutionResult(
                    ok = false,
                    reason = "开发测试模式仅允许测试靶场与系统界面：${snapshot.foregroundPackage}",
                    error = ActionError(
                        ActionErrorCode.RISK_BLOCKED,
                        "开发测试模式仅允许测试靶场与系统界面：${snapshot.foregroundPackage}",
                        retryable = false,
                    ),
                )
            }
        }
        val actuator = PeripheralActuator(
            clientProvider = { activeClient() },
            pointerProvider = { pointerExecutor },
            textRouterProvider = { textRouter },
            launcher = launch ?: { target -> appContext != null && launchAllowedTarget(appContext, target, scopeMode) },
            stop = stop,
            volumeStepper = { up -> stepMediaVolume(appContext, up) },
            // 原子 wait 复用同一自适应语义：应用窗内容变化即提前结束，急停立即中断。
            uiSignatureProvider = service?.let { svc ->
                {
                    AccessibilityUiObserver(
                        serviceProvider = { svc },
                        packageAllowed = { pkg -> AgentPackages.isPackageAllowed(pkg, scopeMode) },
                    ).contentSignature()
                }
            },
        )
        return try {
            if (observedSignature != null) {
                val live = AccessibilityUiObserver(
                    serviceProvider = { service },
                    protectedFieldsAllowed = { !riskGuardEnabled },
                ).observeIndexed()?.referenceSignature()
                if (live != observedSignature) {
                    val reason = "页面内容已变化，请重新观测后再点击"
                    return ExecutionResult(false, reason, error = ActionError(ActionErrorCode.STALE_TARGET, reason))
                }
            }
            actuator.execute(action)
        } finally {
            releaseExecutionClaim(task = false)
        }
    }

    internal fun captureObservation(includeScreenshot: Boolean, allowProtectedFields: Boolean): HostObservation {
        val service = ObotAccessibilityService.instance
            ?: return HostObservation(error = "无障碍服务未就绪")
        val metrics = service.resources.displayMetrics
        val observer = AccessibilityUiObserver(
            serviceProvider = { service },
            secureFrameProvider = { service.isLastCaptureSecure() },
            protectedFieldsAllowed = { allowProtectedFields },
        )
        val indexed = observer.observeIndexed()
            ?: return HostObservation(error = "当前无可读应用窗口")
        var screenshotBase64: String? = null
        var screenshotError: String? = null
        var width = 0
        var height = 0
        // 独立布尔状态：经 observer.snapshot() 消费 secureFrameProvider（包名作用域由服务侧判定），
        // 不请求截图时取该值，本次截图命中受保护窗口时置真，成功捕获清零。
        var secureFrame = observer.snapshot().secureFrame
        if (includeScreenshot) {
            when (val shot = service.captureOnDemandShot()) {
                is CaptureShotResult.Success -> {
                    screenshotBase64 = shot.jpegBase64
                    width = shot.width
                    height = shot.height
                    secureFrame = false
                }
                CaptureShotResult.RateLimited -> screenshotError = "截图被系统限频，请稍后重试"
                CaptureShotResult.SecureBlocked -> {
                    screenshotError = "受保护窗口禁止截图"
                    secureFrame = true
                }
                is CaptureShotResult.Failed -> screenshotError = shot.reason
            }
        }
        return HostObservation(
            ok = true,
            foregroundPackage = indexed.foregroundPackage,
            locked = service.isDeviceLocked(),
            secureFrame = secureFrame,
            passwordField = indexed.elements.any { it.password },
            elementsText = indexed.formattedText,
            elementCount = indexed.elements.size,
            screenshotBase64 = screenshotBase64,
            screenshotError = screenshotError,
            width = width.takeIf { it > 0 } ?: metrics.widthPixels,
            height = height.takeIf { it > 0 } ?: metrics.heightPixels,
            contentSignature = indexed.referenceSignature(),
        )
    }

    internal fun speakText(context: Context, text: String, store: LocalAgentStore): Boolean =
        ensureVoiceRuntime(context.applicationContext, store).speech.speak(text)

    fun startGoal(
        context: Context,
        goal: String,
        store: LocalAgentStore,
        source: String = TaskRecord.SOURCE_TYPED,
        wakeWord: String = "",
        displayGoal: String = goal,
        onStatus: (String) -> Unit = {},
    ) {
        val appContext = context.applicationContext
        scope.launch {
            runManagedGoal(
                appContext = appContext,
                goal = goal,
                store = store,
                onStatus = onStatus,
                notifyVoiceFollowUp = true,
                reportTerminalOnStatus = true,
                source = source,
                wakeWord = wakeWord,
                displayGoal = displayGoal,
            )
        }
    }

    /** 在聊天框打字回复 AI 的模糊追问（与外设语音续答共享上下文合并逻辑）。 */
    fun submitTypedFollowUp(
        context: Context,
        answer: String,
        store: LocalAgentStore,
        onStatus: (String) -> Unit = {},
    ) {
        val snap = sessionFlow.value
        val cleanAnswer = answer.trim()
        if (cleanAnswer.isEmpty()) return
        if (snap.irreversibleExpired) {
            onStatus("不可逆操作确认已过期，任务已终止")
            return
        }
        // 不可逆确认过期（t0112 f0006/f0011）：迟到回答不再授权，置墓碑终止。
        if (irreversibleConfirmationExpired(snap)) {
            expireIrreversibleConfirmation()
            onStatus("不可逆操作确认已过期，任务已终止")
            return
        }
        voiceRuntime?.cancelAll()
        val combinedGoal = if (snap.phase == CapsulePhase.ASKING && !snap.pendingQuestion.isNullOrBlank()) {
            val base = snap.activeGoal.ifBlank { snap.displayGoal }
            "$base\n（上一步向用户确认：${snap.pendingQuestion}；用户补充回答：$cleanAnswer）"
        } else {
            cleanAnswer
        }
        startGoal(
            context = context,
            goal = combinedGoal,
            store = store,
            source = TaskRecord.SOURCE_TYPED,
            displayGoal = cleanAnswer,
            onStatus = onStatus,
        )
    }

    /** 从边缘悬浮胶囊或聊天卡片恢复急停/高风险人工处理后的后续执行。 */
    fun resumeAfterStopOrHandoff(
        context: Context,
        store: LocalAgentStore,
        afterManualHandoff: Boolean,
        onStatus: (String) -> Unit = {},
    ) {
        val snap = sessionFlow.value
        val baseGoal = snap.activeGoal.ifBlank { snap.displayGoal }.trim()
        if (baseGoal.isEmpty()) {
            dismissSessionOverlay()
            return
        }
        val resumedGoal = if (afterManualHandoff) {
            "$baseGoal\n（本人已在当前页面完成验证或确认操作，请核对当前画面并完成剩余收尾）"
        } else {
            baseGoal
        }
        val display = if (afterManualHandoff) "已完成人工操作，继续收尾" else "继续：${snap.displayGoal.ifBlank { baseGoal }}"
        startGoal(
            context = context,
            goal = resumedGoal,
            store = store,
            source = TaskRecord.SOURCE_TYPED,
            displayGoal = display,
            onStatus = onStatus,
        )
    }

    fun hardStop(): Long {
        ensureInitialized()
        otaCancelled.set(true)
        voiceRuntime?.notifyTaskRunning(false)
        return AgentStopHub.hardStop()
    }

    /** 外设主动事件：BOOT 短按开麦请求在端侧按需短时开启手机麦，急停事件立即中止任务与播报。 */
    internal fun handlePeripheralControlEvent(event: com.obot.app.bridge.PeripheralControlEvent) {
        val ctx = lastAppContext ?: return
        val store = LocalAgentStore(ctx, AndroidKeystoreSecretStore(ctx))
        runCatching { ensureVoiceRuntime(ctx, store).onPeripheralEvent(event) }
            .onFailure { err ->
                Log.w(TAG, "peripheral event ${event.name} failed: ${err.message}")
                if (event == com.obot.app.bridge.PeripheralControlEvent.BUTTON_STOP) hardStop()
            }
    }

    fun selectOtaFirmware(fileName: String, input: java.io.InputStream): Result<ValidatedOtaImage> {
        if (otaRunning.get()) {
            return Result.failure(IllegalStateException("无线升级正在进行中，无法更换固件包"))
        }
        return runCatching {
            OtaImageValidator.validate(fileName, input)
        }.onSuccess { image ->
            val verLabel = image.embeddedVersion?.let { "版本 $it ｜ " } ?: ""
            val shaShort = image.sha256Hex.take(12)
            otaFlow.value = OtaUiState(
                active = false,
                selectedImage = image,
                selectedSummary = "已校验：${image.fileName} ｜ ${verLabel}${image.sizeBytes / 1024} KB ｜ SHA-256: $shaShort…",
                statusMessage = "固件镜像校验通过，可开始无线升级。",
                errorMessage = null,
            )
        }.onFailure { err ->
            val msg = err.message ?: "固件校验失败"
            otaFlow.update {
                it.copy(
                    active = false,
                    selectedImage = null,
                    selectedSummary = "校验未通过：$msg",
                    statusMessage = "",
                    errorMessage = msg,
                )
            }
        }
    }

    fun reportOtaSelectionError(reason: String) {
        if (otaRunning.get()) return
        otaFlow.update {
            it.copy(
                active = false,
                selectedImage = null,
                selectedSummary = "校验未通过：$reason",
                statusMessage = "",
                errorMessage = reason,
            )
        }
    }

    fun abortOtaUpgrade() {
        otaCancelled.set(true)
        otaFlow.update { it.copy(statusMessage = "正在中止无线升级…") }
    }

    /** 读取 APK 内置配套固件清单；缺失或损坏时不阻断现有手动升级入口。 */
    fun refreshBundledFirmware(context: Context) {
        val loaded = runCatching { resolveBundledFirmwareSource(context).loadManifest() }
        otaFlow.update {
            it.copy(
                bundledManifest = loaded.getOrNull(),
                bundledError = loaded.exceptionOrNull()?.let { error ->
                    "内置固件资产不可用：${error.message ?: error.javaClass.simpleName}"
                },
            )
        }
    }

    private fun resolveBundledFirmwareSource(context: Context): BundledFirmwareSource =
        testBundledFirmwareSource ?: AssetBundledFirmwareSource(context.applicationContext)

    internal fun installTestBundledFirmwareSource(source: BundledFirmwareSource) {
        testBundledFirmwareSource = source
        otaFlow.update { it.copy(bundledManifest = null, bundledError = null) }
    }

    internal fun installTestBundledFirmware(manifestJson: String, imageBytes: ByteArray) {
        installTestBundledFirmware(BundledFirmwareManifestParser.parse(manifestJson), imageBytes)
    }

    internal fun installTestBundledFirmware(manifest: BundledFirmwareManifest, imageBytes: ByteArray) {
        testBundledFirmwareSource = object : BundledFirmwareSource {
            override fun loadManifest(): BundledFirmwareManifest = manifest
            override fun openImage(fileName: String): java.io.InputStream = ByteArrayInputStream(imageBytes)
        }
        otaFlow.update { it.copy(bundledManifest = manifest, bundledError = null) }
    }

    /** 免选文件的一键内置固件升级；资产校验全部通过后才进入 OTA 状态机。 */
    fun startBundledOtaUpgrade(
        context: Context,
        token: String,
        windowBytes: Int = BleOtaGatt.DEFAULT_WINDOW_BYTES,
        useWriteWithoutResponse: Boolean = true,
    ): Boolean {
        val appContext = context.applicationContext
        // 先预留升级名额（与手动路径互斥），再在 IO 线程异步读取并校验内置镜像，
        // 调用方（主线程点击）不会被读包与 SHA-256 计算同步阻塞。
        val rejection = tryReserveOtaUpgrade()
        if (rejection != null) {
            if (rejection.isNotEmpty()) {
                otaFlow.update { it.copy(errorMessage = rejection) }
            }
            return false
        }
        // 预留成功即复位中止标志：空闲期误触中止不应污染本次升级（加载中中止会重新置位）。
        otaCancelled.set(false)
        otaFlow.update {
            it.copy(
                active = true,
                phase = OtaPhase.PREPARING,
                progressPercent = 0,
                statusMessage = "正在校验内置配套固件…",
                errorMessage = null,
            )
        }
        scope.launch {
            val loaded = runCatching { BundledFirmwareLoader.load(resolveBundledFirmwareSource(appContext)) }
            val bundle: BundledFirmwareImage? = loaded.getOrNull()
            if (bundle == null) {
                // 消费加载期间的中止标志，避免残留到下一次升级误判取消。
                otaCancelled.set(false)
                synchronized(executionLock) { otaRunning.set(false) }
                val error = loaded.exceptionOrNull()
                val reason = error?.message ?: error?.javaClass?.simpleName ?: "未知错误"
                val message = if (reason.startsWith("内置")) reason else "内置固件不可用：$reason"
                otaFlow.update {
                    it.copy(
                        active = false,
                        phase = OtaPhase.FAILED,
                        progressPercent = 0,
                        statusMessage = "",
                        errorMessage = message,
                        bundledError = message,
                    )
                }
                return@launch
            }
            otaFlow.update { it.copy(bundledManifest = bundle.manifest, bundledError = null) }
            // getAndSet 消费中止标志：取消收口后复位，避免下一次内置升级被残留标志误取消。
            if (otaCancelled.getAndSet(false)) {
                synchronized(executionLock) { otaRunning.set(false) }
                applyOtaOutcome(OtaUpgradeOutcome.Cancelled)
                return@launch
            }
            launchReservedOtaUpgrade(
                context = appContext,
                token = token,
                image = bundle.image,
                startMessage = "准备内置配套固件 v${bundle.manifest.version} 无线升级…",
                windowBytes = windowBytes,
                useWriteWithoutResponse = useWriteWithoutResponse,
            )
        }
        return true
    }

    fun startOtaUpgrade(
        context: Context,
        token: String,
        windowBytes: Int = BleOtaGatt.DEFAULT_WINDOW_BYTES,
        useWriteWithoutResponse: Boolean = true,
    ): Boolean {
        val image = otaFlow.value.selectedImage ?: run {
            otaFlow.update { it.copy(errorMessage = "请先选择并校验有效的 ESP32-S3 固件包") }
            return false
        }
        return launchOtaUpgrade(
            context = context,
            token = token,
            image = image,
            startMessage = "准备无线升级所选固件…",
            windowBytes = windowBytes,
            useWriteWithoutResponse = useWriteWithoutResponse,
        )
    }

    /** 预留升级名额：null=已预留，空串=已有升级在途，其他非空=拒绝原因。 */
    private fun tryReserveOtaUpgrade(): String? = synchronized(executionLock) {
        when {
            taskRunning.get() || atomicRunning.get() -> "当前有任务或原子操作正在执行，请先停止后再升级固件"
            otaRunning.get() -> ""
            else -> {
                otaRunning.set(true)
                null
            }
        }
    }

    private fun launchOtaUpgrade(
        context: Context,
        token: String,
        image: ValidatedOtaImage,
        startMessage: String,
        windowBytes: Int,
        useWriteWithoutResponse: Boolean,
    ): Boolean {
        val rejection = tryReserveOtaUpgrade()
        if (rejection != null) {
            if (rejection.isNotEmpty()) {
                otaFlow.update { it.copy(errorMessage = rejection) }
            }
            return false
        }
        return launchReservedOtaUpgrade(
            context = context,
            token = token,
            image = image,
            startMessage = startMessage,
            windowBytes = windowBytes,
            useWriteWithoutResponse = useWriteWithoutResponse,
        )
    }

    private fun launchReservedOtaUpgrade(
        context: Context,
        token: String,
        image: ValidatedOtaImage,
        startMessage: String,
        windowBytes: Int,
        useWriteWithoutResponse: Boolean,
    ): Boolean {
        val appContext = context.applicationContext
        val trimmedToken = token.trim().ifEmpty { connectedHidToken }
        otaCancelled.set(false)
        otaFlow.update {
            it.copy(
                active = true,
                phase = OtaPhase.PREPARING,
                progressPercent = 0,
                statusMessage = startMessage,
                errorMessage = null,
            )
        }
        scope.launch {
            runOtaUpgradeBlocking(
                appContext = appContext,
                token = trimmedToken,
                image = image,
                windowBytes = windowBytes,
                useWriteWithoutResponse = useWriteWithoutResponse,
            )
        }
        return true
    }

    internal fun runOtaUpgradeBlocking(
        appContext: Context,
        token: String,
        image: ValidatedOtaImage,
        windowBytes: Int = BleOtaGatt.DEFAULT_WINDOW_BYTES,
        useWriteWithoutResponse: Boolean = true,
    ): OtaUpgradeOutcome {
        return try {
            val startedAtMs = android.os.SystemClock.elapsedRealtime()
            var transferLogged = false
            Log.i(
                TAG,
                "OTA start ver=${image.embeddedVersion ?: "?"} size=${image.sizeBytes} window=$windowBytes writeNoResp=$useWriteWithoutResponse",
            )
            val otaTransport = otaTransportFactory?.invoke(appContext, token)
                ?: createLiveOtaTransport(appContext, token)
            val outcome = BleOtaClient(otaTransport).upgrade(
                image = image,
                windowBytes = windowBytes,
                useWriteWithoutResponse = useWriteWithoutResponse,
                onProgress = { progress ->
                    if (!transferLogged && progress.phase == OtaPhase.REBOOTING) {
                        transferLogged = true
                        val transferMs = android.os.SystemClock.elapsedRealtime() - startedAtMs
                        Log.i(TAG, "OTA transfer+flash complete in ${transferMs}ms")
                    }
                    val pct = if (progress.totalBytes > 0) {
                        (progress.sentBytes * 100L / progress.totalBytes).toInt().coerceIn(0, 100)
                    } else 0
                    otaFlow.update {
                        it.copy(
                            active = true,
                            phase = progress.phase,
                            progressPercent = pct,
                            statusMessage = progress.message,
                            errorMessage = null,
                        )
                    }
                },
                isCancelled = { otaCancelled.get() },
            )
            val elapsedMs = android.os.SystemClock.elapsedRealtime() - startedAtMs
            Log.i(TAG, "OTA finished in ${elapsedMs}ms: $outcome")
            applyOtaOutcome(outcome)
            outcome
        } catch (err: Exception) {
            val reason = err.message ?: err.javaClass.simpleName
            Log.w(TAG, "OTA failed: $reason")
            val outcome = OtaUpgradeOutcome.Failed(reason)
            applyOtaOutcome(outcome)
            outcome
        } finally {
            otaCancelled.set(false)
            synchronized(executionLock) {
                otaRunning.set(false)
            }
        }
    }

    private fun applyOtaOutcome(outcome: OtaUpgradeOutcome) {
        when (outcome) {
            is OtaUpgradeOutcome.Succeeded -> {
                updatePeripheral {
                    it.copy(
                        fwVersion = outcome.after.version,
                        otaSlot = outcome.after.slot,
                        otaState = outcome.after.state,
                        otaRollbackDetected = outcome.after.rollbackDetected,
                        otaLastInvalidSlot = outcome.after.lastInvalidSlot,
                    )
                }
                otaFlow.update {
                    it.copy(
                        active = false,
                        phase = OtaPhase.COMPLETED,
                        progressPercent = 100,
                        statusMessage = "升级成功：已切换至 ${outcome.after.slot}（版本 ${outcome.after.version}）并完成自检。",
                        errorMessage = null,
                    )
                }
            }
            is OtaUpgradeOutcome.RolledBack -> {
                updatePeripheral {
                    it.copy(
                        fwVersion = outcome.after.version,
                        otaSlot = outcome.after.slot,
                        otaState = outcome.after.state,
                        otaRollbackDetected = outcome.after.rollbackDetected,
                        otaLastInvalidSlot = outcome.after.lastInvalidSlot,
                    )
                }
                otaFlow.update {
                    it.copy(
                        active = false,
                        phase = OtaPhase.ROLLED_BACK,
                        progressPercent = 0,
                        statusMessage = outcome.reason,
                        errorMessage = outcome.reason,
                    )
                }
            }
            is OtaUpgradeOutcome.Cancelled -> otaFlow.update {
                it.copy(
                    active = false,
                    phase = OtaPhase.CANCELLED,
                    progressPercent = 0,
                    statusMessage = "已取消无线升级，原分区保持不变。",
                    errorMessage = null,
                )
            }
            is OtaUpgradeOutcome.Failed -> otaFlow.update {
                it.copy(
                    active = false,
                    phase = OtaPhase.FAILED,
                    statusMessage = "升级失败：${outcome.reason}",
                    errorMessage = outcome.reason,
                )
            }
        }
    }

    private fun ensureLivePeripheralControl(appContext: Context, token: String) {
        val current = activeClient()
        if (current != null && current.connected) {
            if (runCatching { current.connect() }.isSuccess) {
                return
            }
        }
        if (runCatching { checkHasBondedPeripheral(appContext) }.getOrDefault(false)) {
            connectPeripheral(appContext, token)
        }
    }

    private fun createLiveOtaTransport(appContext: Context, token: String): OtaTransport {
        ensureLivePeripheralControl(appContext, token)
        return object : OtaTransport {
            override fun isConnected(): Boolean = activeClient()?.connected == true

            override fun maxChunkPayloadBytes(): Int =
                transport?.otaMaxPayloadBytes() ?: BleOtaGatt.MAX_CHUNK_PAYLOAD

            override fun sendControl(command: String): String {
                val client = activeClient() ?: throw HidLinkException("外设未连接")
                if (command.startsWith("ota_begin ")) {
                    transport?.drainOtaNotifications()
                }
                if (command == "ota_end") {
                    val currentSession = session
                    val prevAutoReconnect = currentSession?.autoReconnectEnabled ?: true
                    currentSession?.autoReconnectEnabled = false
                    return try {
                        client.send(command)
                    } catch (error: Exception) {
                        currentSession?.autoReconnectEnabled = prevAutoReconnect
                        throw error
                    }
                }
                return client.send(command)
            }

            override fun writeDataChunk(packet: ByteArray, withResponse: Boolean) {
                val tx = transport ?: throw HidLinkException("GATT 链路未连接")
                tx.writeOtaChunk(packet, withResponse)
            }

            override fun flushAck(
                expectedTotal: Int,
                windowAckExpected: Boolean,
                timeoutMs: Long,
            ): String {
                val tx = transport ?: throw HidLinkException("GATT 链路未连接")
                return tx.pollOtaNotify(timeoutMs)
            }

            override fun waitRebootAndReconnect(timeoutMs: Long): Boolean {
                val deadline = android.os.SystemClock.elapsedRealtime() + timeoutMs
                Thread.sleep(350L)
                synchronized(lock) { closeSessionLocked() }
                Thread.sleep(1500L)
                while (android.os.SystemClock.elapsedRealtime() < deadline) {
                    if (otaCancelled.get()) return false
                    val snap = connectPeripheral(appContext, token)
                    if (snap.connected && activeClient()?.connected == true) {
                        return true
                    }
                    Thread.sleep(1000L)
                }
                return false
            }
        }
    }

    internal fun installTestOtaTransport(factory: ((Context, String) -> OtaTransport)?) {
        otaTransportFactory = factory
    }

    /** 测试接缝：注入 USB 端点来源，避免单测触达真实 UsbManager。 */
    internal fun installTestWiredEndpointSource(source: WiredEndpointSource?) {
        wiredEndpointSource = source
    }

    fun disconnectPeripheral() {
        voiceRuntime?.cancelAll()
        synchronized(lock) {
            cancelBackgroundReconnectLocked()
            lastAppContext?.let { AutoRecoveryPreferences.markPeripheralManuallyDisconnected(it) }
            connectedHidToken = ""
            closeWiredLocked()
            closeSessionLocked()
            updatePeripheral {
                PeripheralStatusSnapshot(
                    connected = false,
                    linkSummary = "外设已断开",
                )
            }
        }
    }

    fun unpairPeripheral(): Boolean {
        val client = activeClient() ?: return false
        val ok = try {
            client.unpair()
        } catch (e: Exception) {
            Log.w(TAG, "unpairPeripheral failed: ${e.message}")
            updatePeripheral {
                it.copy(lastError = "解除绑定失败：${e.message ?: e.javaClass.simpleName}")
            }
            return false
        }
        if (!ok) {
            updatePeripheral { it.copy(lastError = "外设拒绝解除绑定") }
            return false
        }
        voiceRuntime?.cancelAll()
        synchronized(lock) {
            cancelBackgroundReconnectLocked()
            lastAppContext?.let { AutoRecoveryPreferences.markPeripheralManuallyDisconnected(it) }
            connectedHidToken = ""
            closeWiredLocked()
            closeSessionLocked()
            updatePeripheral {
                PeripheralStatusSnapshot(
                    connected = false,
                    linkSummary = "已解除绑定，外设已重开 3 分钟配对窗",
                    blePaired = false,
                    pairingWindowOpen = true,
                    pairingWindowRemainingSec = 180,
                )
            }
        }
        return true
    }

    /**
     * 在应用回到前台、无障碍服务绑定或亮屏/开机时，若用户此前配对并启用过自动重连，
     * 立即在后台触发一次低功耗无感重连（并在失败后进入有界指数退避）。
     */
    fun triggerAutoReconnectIfEligible(
        context: Context,
        explicitToken: String? = null,
        reason: String = "resume",
    ) {
        val appContext = context.applicationContext
        lastAppContext = appContext
        if (otaRunning.get()) return
        if (!hasBluetoothConnectPerm(appContext)) return
        synchronized(lock) {
            if (clientOverride != null) return
            if (peripheralFlow.value.connected && peripheralFlow.value.hidReady && activeClient()?.connected == true) return
        }
        val token = explicitToken?.trim()?.takeIf { it.isNotEmpty() }
            ?: connectedHidToken.takeIf { it.isNotEmpty() }
            ?: resolveSavedHidToken(appContext)
        val hasBonded = checkHasBondedPeripheral(appContext)
        if (!AutoRecoveryPreferences.shouldAutoReconnectPeripheral(appContext, hasBonded)) {
            return
        }
        Log.i(TAG, "Triggering background peripheral auto-reconnect ($reason)")
        scheduleBackgroundReconnect(appContext, token, attempt = 0, delayMs = 0L)
    }

    private fun scheduleBackgroundReconnect(
        appContext: Context,
        token: String,
        attempt: Int,
        delayMs: Long,
    ) {
        if (attempt >= BleAutoReconnectBackoff.MAX_BACKGROUND_ATTEMPTS) return
        val expectedGen: Long
        synchronized(lock) {
            if (otaRunning.get() || clientOverride != null) return
            if (peripheralFlow.value.connected && peripheralFlow.value.hidReady && activeClient()?.connected == true) return
            pendingReconnectCancel?.invoke()
            reconnectGeneration += 1
            expectedGen = reconnectGeneration
            val scheduler = autoReconnectScheduler ?: ::defaultScheduleReconnect
            pendingReconnectCancel = scheduler(delayMs) {
                runBackgroundReconnectAttempt(appContext, token, attempt, expectedGen)
            }
        }
    }

    private fun runBackgroundReconnectAttempt(
        appContext: Context,
        token: String,
        attempt: Int,
        expectedGen: Long,
    ) {
        val stillValid = synchronized(lock) {
            reconnectGeneration == expectedGen &&
                !otaRunning.get() &&
                clientOverride == null &&
                !(peripheralFlow.value.connected && peripheralFlow.value.hidReady && activeClient()?.connected == true)
        }
        if (!stillValid) return
        if (!hasBluetoothConnectPerm(appContext)) return
        val hasBonded = checkHasBondedPeripheral(appContext)
        if (!AutoRecoveryPreferences.shouldAutoReconnectPeripheral(appContext, hasBonded)) return
        if (!autoReconnectInFlight.compareAndSet(false, true)) return
        try {
            val connector = autoReconnectConnector ?: { ctx, tok -> connectPeripheral(ctx, tok) }
            val snap = runCatching { connector(appContext, token) }.getOrNull()
            if (snap?.connected == true) {
                AutoRecoveryPreferences.markPeripheralConnected(appContext)
                synchronized(lock) { cancelBackgroundReconnectLocked() }
                return
            }
        } finally {
            autoReconnectInFlight.set(false)
        }
        val shouldRetry = synchronized(lock) {
            reconnectGeneration == expectedGen &&
                !otaRunning.get() &&
                clientOverride == null &&
                !peripheralFlow.value.connected
        }
        if (shouldRetry) {
            val nextAttempt = attempt + 1
            if (nextAttempt < BleAutoReconnectBackoff.MAX_BACKGROUND_ATTEMPTS) {
                scheduleBackgroundReconnect(
                    appContext = appContext,
                    token = token,
                    attempt = nextAttempt,
                    delayMs = BleAutoReconnectBackoff.delayForAttempt(nextAttempt),
                )
            }
        }
    }

    private fun defaultScheduleReconnect(delayMs: Long, task: () -> Unit): () -> Unit {
        val future = reconnectExecutor.schedule(task, delayMs.coerceAtLeast(0L), TimeUnit.MILLISECONDS)
        return { future.cancel(false) }
    }

    private fun cancelBackgroundReconnectLocked() {
        reconnectGeneration += 1
        pendingReconnectCancel?.invoke()
        pendingReconnectCancel = null
    }

    private fun hasBluetoothConnectPerm(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    private fun checkHasBondedPeripheral(context: Context): Boolean =
        (bondedPeripheralChecker ?: { ctx ->
            runCatching { BleDeviceDiscovery(ctx).bondedCandidates().isNotEmpty() }.getOrDefault(false)
        })(context)

    private fun resolveSavedHidToken(context: Context): String =
        (savedTokenResolver ?: { ctx ->
            runCatching {
                val secrets = MainActivity.secretStoreFactory?.invoke(ctx) ?: AndroidKeystoreSecretStore(ctx)
                LocalAgentStore(ctx, secrets).loadConfig().hidToken.trim()
            }.getOrDefault("")
        })(context)

    internal fun activeTransport(): BleGattTransport? = transport
    internal fun activeClient(): BleHidClient? = clientOverride ?: wiredSession?.client ?: session?.client
    internal fun activeControlTransport(): ControlTransport =
        clientOverride?.let { ControlTransport.NONE }
            ?: wiredSession?.let { if (it.client.connected) ControlTransport.USB_CDC else ControlTransport.NONE }
            ?: session?.let { ControlTransport.BLE_GATT } ?: ControlTransport.NONE
    internal fun activePointer(): PointerExecutor? = pointerExecutor
    internal fun activeTextRouter(): TextInputRouter? = textRouter

    // ---- t0151 相册媒体推拉（MediaStore 受控面） ----

    private const val MEDIA_MAX_BYTES = 50L * 1024 * 1024
    private val mediaUploadSlot = AtomicBoolean(false)
    private val keepAwakeLockState = Any()

    @Volatile
    private var keepAwakeWakeLock: PowerManager.WakeLock? = null

    private data class MediaKind(
        val mime: String,
        val collection: android.net.Uri,
        val relativePath: String,
        val extension: String,
        val isVideo: Boolean,
    )

    private fun mediaKindFor(mime: String): MediaKind? = when (mime) {
        "image/jpeg" -> MediaKind(mime, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "Pictures/Obot", "jpg", false)
        "image/png" -> MediaKind(mime, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "Pictures/Obot", "png", false)
        "image/webp" -> MediaKind(mime, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "Pictures/Obot", "webp", false)
        "video/mp4" -> MediaKind(mime, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "Movies/Obot", "mp4", true)
        else -> null
    }

    private fun sanitizeMediaDisplayName(raw: String?, extension: String): String {
        val base = raw?.substringAfterLast('/')?.substringAfterLast('\\')?.trim().orEmpty()
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trim('.', '_')
        return if (base.isNotEmpty()) base else "obot_${System.currentTimeMillis()}.$extension"
    }

    /** 流式拷贝并计数；超出上限抛 IllegalStateException("TOO_LARGE")，供上传完整性校验与单测复用。 */
    internal fun copyMediaBounded(input: InputStream, out: java.io.OutputStream, maxBytes: Long): Long {
        val buffer = ByteArray(8 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) throw IllegalStateException("TOO_LARGE")
            out.write(buffer, 0, read)
        }
        return total
    }

    internal fun uploadMedia(
        context: Context,
        input: InputStream,
        declaredBytes: Long,
        contentType: String?,
        fileName: String?,
    ): com.obot.app.api.ApiMediaUploadResult {
        val mime = contentType?.trim()?.lowercase().orEmpty()
        val kind = mediaKindFor(mime) ?: return com.obot.app.api.ApiMediaUploadResult(
            ok = false, errorCode = "UNSUPPORTED_MEDIA_TYPE", error = "不支持的媒体类型：${mime.ifBlank { "（缺失）" }}",
        )
        if (declaredBytes > MEDIA_MAX_BYTES) {
            return com.obot.app.api.ApiMediaUploadResult(
                ok = false, errorCode = "TOO_LARGE", error = "媒体超过 50 MiB 上限",
            )
        }
        if (!mediaUploadSlot.compareAndSet(false, true)) {
            return com.obot.app.api.ApiMediaUploadResult(
                ok = false, errorCode = "BUSY", error = "已有媒体上传在执行",
            )
        }
        val resolver = context.contentResolver
        var uri: android.net.Uri? = null
        try {
            val displayName = sanitizeMediaDisplayName(fileName, kind.extension)
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, kind.mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, kind.relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            uri = resolver.insert(kind.collection, values) ?: return com.obot.app.api.ApiMediaUploadResult(
                ok = false, errorCode = "MEDIA_WRITE_FAILED", error = "相册写入创建失败",
            )
            val targetUri = uri
            val output = resolver.openOutputStream(targetUri, "w") ?: throw IllegalStateException("openOutputStream null")
            val written = output.use { out -> copyMediaBounded(input, out, MEDIA_MAX_BYTES) }
            if (written == 0L) {
                runCatching { resolver.delete(targetUri, null, null) }
                return com.obot.app.api.ApiMediaUploadResult(
                    ok = false, errorCode = "EMPTY_MEDIA", error = "上传内容为空",
                )
            }
            if (declaredBytes > 0 && written != declaredBytes) {
                runCatching { resolver.delete(targetUri, null, null) }
                return com.obot.app.api.ApiMediaUploadResult(
                    ok = false, errorCode = "MEDIA_WRITE_FAILED",
                    error = "上传不完整：声明 $declaredBytes 字节，实际 $written 字节",
                )
            }
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            if (resolver.update(targetUri, done, null, null) != 1) {
                runCatching { resolver.delete(targetUri, null, null) }
                return com.obot.app.api.ApiMediaUploadResult(
                    ok = false, errorCode = "MEDIA_WRITE_FAILED", error = "相册写入确认失败",
                )
            }
            return com.obot.app.api.ApiMediaUploadResult(
                ok = true,
                mediaId = ContentUris.parseId(targetUri),
                mimeType = kind.mime,
                sizeBytes = written,
                displayName = displayName,
                contentUri = targetUri.toString(),
            )
        } catch (error: IllegalStateException) {
            uri?.let { runCatching { resolver.delete(it, null, null) } }
            val code = if (error.message == "TOO_LARGE") "TOO_LARGE" else "MEDIA_WRITE_FAILED"
            val msg = if (code == "TOO_LARGE") "媒体超过 50 MiB 上限" else "媒体写入失败：${error.message}"
            return com.obot.app.api.ApiMediaUploadResult(ok = false, errorCode = code, error = msg)
        } catch (error: Exception) {
            uri?.let { runCatching { resolver.delete(it, null, null) } }
            return com.obot.app.api.ApiMediaUploadResult(
                ok = false, errorCode = "MEDIA_WRITE_FAILED", error = "媒体写入失败：${error.message ?: error.javaClass.simpleName}",
            )
        } finally {
            mediaUploadSlot.set(false)
        }
    }

    private fun mediaPermissionGranted(context: Context): (String) -> Boolean = { permission ->
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    }

    private data class MediaRow(val id: Long, val name: String, val mime: String, val size: Long, val addedSec: Long, val kind: String)

    private fun queryMediaRows(
        resolver: android.content.ContentResolver,
        collection: android.net.Uri,
        kind: String,
        selection: String?,
        selectionArgs: Array<String>?,
        limit: Int,
    ): List<MediaRow> {
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_ADDED,
        )
        val rows = mutableListOf<MediaRow>()
        val sortOrder = "${MediaStore.MediaColumns.DATE_ADDED} DESC LIMIT $limit"
        resolver.query(collection, projection, selection, selectionArgs, sortOrder)?.use { cursor ->
            while (cursor.moveToNext()) {
                rows += MediaRow(
                    id = cursor.getLong(0),
                    name = cursor.getString(1).orEmpty(),
                    mime = cursor.getString(2).orEmpty(),
                    size = cursor.getLong(3),
                    addedSec = cursor.getLong(4),
                    kind = kind,
                )
            }
        }
        return rows
    }

    internal fun listMedia(context: Context, limit: Int): com.obot.app.api.ApiMediaListResult {
        val capped = limit.coerceIn(1, 100)
        val granted = mediaPermissionGranted(context)
        // 无任何媒体权限时回 Missing，由控制层转统一缺权结构，禁止静默降级伪装（t0180）。
        val scope = com.obot.app.api.MediaPermissions.scope(granted, Build.VERSION.SDK_INT)
            ?: return com.obot.app.api.ApiMediaListResult.Missing("media_images")
        val resolver = context.contentResolver
        val rows = mutableListOf<MediaRow>()
        val degradedKinds = mutableSetOf<String>()
        val collections = listOf(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI to "image",
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI to "video",
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI to "audio",
        )
        for ((collection, kind) in collections) {
            try {
                rows += queryMediaRows(resolver, collection, kind, null, null, capped)
            } catch (_: SecurityException) {
                // 单集合无权只回退该集合为自有项，不清空其余已授权集合的条目；
                // 回退再失败则向上抛出，由控制层回 500，禁止吞错伪装空列表。
                degradedKinds += kind
                rows += queryMediaRows(
                    resolver, collection, kind,
                    "${MediaStore.MediaColumns.OWNER_PACKAGE_NAME} = ?",
                    arrayOf(context.packageName), capped,
                )
            }
        }
        // scope 据实标注：仅部分集合降级为 partial_visible，全集合降级才为 app_written_only。
        val effectiveScope = when {
            degradedKinds.size == collections.size -> "app_written_only"
            degradedKinds.isNotEmpty() && scope == "all_visible" -> "partial_visible"
            else -> scope
        }
        val items = org.json.JSONArray()
        rows.sortedByDescending { it.addedSec }.take(capped).forEach { row ->
            items.put(
                JSONObject()
                    .put("media_id", row.id)
                    .put("display_name", row.name)
                    .put("mime_type", row.mime)
                    .put("size_bytes", row.size)
                    .put("date_added_ms", row.addedSec * 1000L)
                    .put("kind", row.kind),
            )
        }
        return com.obot.app.api.ApiMediaListResult.Ready(
            JSONObject().put("ok", true).put("scope", effectiveScope).put("items", items)
        )
    }

    private fun mediaRow(
        context: Context,
        mediaId: Long,
    ): Triple<android.net.Uri, String, String>? {
        val resolver = context.contentResolver
        val projection = arrayOf(
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.OWNER_PACKAGE_NAME,
            MediaStore.MediaColumns.SIZE,
        )
        for (collection in listOf(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI)) {
            val uri = ContentUris.withAppendedId(collection, mediaId)
            try {
                resolver.query(uri, projection, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val size = cursor.getLong(3)
                        return Triple(
                            uri,
                            cursor.getString(0).orEmpty(),
                            (cursor.getString(2).orEmpty()) + "|" + cursor.getString(1).orEmpty() + "|" + size,
                        )
                    }
                }
            } catch (_: SecurityException) {
                return null
            }
        }
        return null
    }

    internal fun downloadMedia(
        context: Context,
        mediaId: Long,
    ): com.obot.app.api.ApiMediaDownloadResult {
        val granted = mediaPermissionGranted(context)
        val sdk = Build.VERSION.SDK_INT
        val resolver = context.contentResolver
        val projection = arrayOf(
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.OWNER_PACKAGE_NAME,
            MediaStore.MediaColumns.SIZE,
        )
        // 每集合结局：可见空游标（该类型权限齐备且无行）才可证明不存在；
        // 无权/部分授权/抛 SE 的集合记为不可见候选，全部无行时不得伪装 404。
        val invisibleCandidates = mutableListOf<String>()
        val collections = listOf(
            Triple(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                "media_images",
                "image/*",
            ),
            Triple(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                "media_video",
                "video/*",
            ),
            Triple(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                "media_audio",
                "audio/*",
            ),
        )
        for ((collection, permissionId, fallbackMime) in collections) {
            val fullyVisible = granted(
                when (permissionId) {
                    "media_video" -> com.obot.app.api.MediaPermissions.videoPermission(sdk)
                    "media_audio" -> com.obot.app.api.MediaPermissions.audioPermission(sdk)
                    else -> com.obot.app.api.MediaPermissions.imagesPermission(sdk)
                }
            )
            val uri = ContentUris.withAppendedId(collection, mediaId)
            val row = try {
                resolver.query(uri, projection, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        listOf(
                            cursor.getString(0).orEmpty(),
                            cursor.getString(1).orEmpty(),
                            cursor.getString(2).orEmpty(),
                            cursor.getLong(3).toString(),
                        )
                    } else {
                        null
                    }
                }
            } catch (_: SecurityException) {
                null
            }
            if (row == null) {
                if (!fullyVisible) invisibleCandidates += permissionId
                continue
            }
            val mime = row[0].ifBlank { fallbackMime }
            val selfWritten = row[2] == context.packageName
            if (!com.obot.app.api.MediaPermissions.canRead(granted, sdk, selfWritten, mime)) {
                return com.obot.app.api.ApiMediaDownloadResult.Missing(
                    com.obot.app.api.MediaPermissions.permissionIdForMime(mime)
                )
            }
            return try {
                val stream = resolver.openInputStream(uri)
                    ?: return com.obot.app.api.ApiMediaDownloadResult.NotFound
                com.obot.app.api.ApiMediaDownloadResult.Found(
                    com.obot.app.api.ApiMediaDownload(
                        stream = stream,
                        contentType = mime.ifBlank { "application/octet-stream" },
                        displayName = row[1],
                        sizeBytes = row[3].toLongOrNull() ?: -1L,
                    )
                )
            } catch (_: SecurityException) {
                com.obot.app.api.ApiMediaDownloadResult.Missing(
                    com.obot.app.api.MediaPermissions.permissionIdForMime(mime)
                )
            } catch (_: Exception) {
                com.obot.app.api.ApiMediaDownloadResult.NotFound
            }
        }
        val missing = invisibleCandidates.firstOrNull()
        return if (missing != null) {
            com.obot.app.api.ApiMediaDownloadResult.Missing(missing)
        } else {
            com.obot.app.api.ApiMediaDownloadResult.NotFound
        }
    }

    internal fun deleteMedia(context: Context, mediaId: Long): Boolean {
        val (uri, _, ownerAndRest) = mediaRow(context, mediaId) ?: return false
        if (ownerAndRest.substringBefore('|') != context.packageName) return false
        return runCatching { context.contentResolver.delete(uri, null, null) > 0 }.getOrDefault(false)
    }

    // ---- t0156 局域网文件上传（公共 Download 目录） ----

    const val FILE_MAX_BYTES: Long = 256L * 1024 * 1024
    private const val FILE_TOO_LARGE_MESSAGE = "文件超过 256 MiB 上限"
    const val FILE_IDLE_TIMEOUT_MS: Long = 15_000L
    const val FILE_TOTAL_TIMEOUT_MS: Long = 600_000L
    private val fileUploadSlot = AtomicBoolean(false)

    /**
     * 文件流拷贝：固定缓冲分块直写，执法单文件上限、空闲读超时与传输总时限；
     * 超限/超时以 IllegalStateException 携带稳定码（TOO_LARGE / IDLE_TIMEOUT / TOTAL_TIMEOUT）。
     */
    internal fun copyFileBounded(
        input: InputStream,
        out: java.io.OutputStream,
        maxBytes: Long,
        idleTimeoutMs: Long,
        totalTimeoutMs: Long,
        nanoTime: () -> Long = System::nanoTime,
    ): Long {
        val buffer = ByteArray(8 * 1024)
        var total = 0L
        val startedNs = nanoTime()
        var lastReadNs = startedNs
        while (true) {
            val read = try {
                input.read(buffer)
            } catch (timeout: java.net.SocketTimeoutException) {
                // 纯停顿先被 socket 读超时打断：按已流逝时间归类为总时限或空闲超时，而非笼统写失败。
                val nowNs = nanoTime()
                throw IllegalStateException(
                    if (nowNs - startedNs > totalTimeoutMs * 1_000_000L) "TOTAL_TIMEOUT" else "IDLE_TIMEOUT",
                )
            }
            val nowNs = nanoTime()
            if (nowNs - lastReadNs > idleTimeoutMs * 1_000_000L) throw IllegalStateException("IDLE_TIMEOUT")
            if (nowNs - startedNs > totalTimeoutMs * 1_000_000L) throw IllegalStateException("TOTAL_TIMEOUT")
            if (read < 0) break
            lastReadNs = nowNs
            total += read
            if (total > maxBytes) throw IllegalStateException("TOO_LARGE")
            out.write(buffer, 0, read)
        }
        return total
    }

    private fun fileUploadFailed(code: String, message: String) =
        com.obot.app.api.ApiFileUploadResult(ok = false, errorCode = code, error = message)

    private fun isValidUploadFileName(name: String): Boolean =
        name.isNotEmpty() && name != "." && name != ".." && !name.contains('/') &&
            !name.contains('\\') && name.none { it.code < 0x20 || it.code in 0x7F..0x9F }

    /** 两条上传路径共用的前置校验：长度与文件名，返失败结果或 null（通过）。 */
    private fun validateUploadRequest(
        declaredBytes: Long,
        fileName: String?,
    ): com.obot.app.api.ApiFileUploadResult? {
        if (declaredBytes <= 0L) {
            return fileUploadFailed("INVALID_CONTENT_LENGTH", "缺少或无效的 Content-Length")
        }
        if (declaredBytes > FILE_MAX_BYTES) {
            return fileUploadFailed("TOO_LARGE", FILE_TOO_LARGE_MESSAGE)
        }
        if (!isValidUploadFileName(fileName?.trim().orEmpty())) {
            return fileUploadFailed("INVALID_FILE_NAME", "无效文件名或文件名包含路径")
        }
        return null
    }

    /** 单槽位守卫：两条上传路径共用同一互斥与 BUSY 回执。 */
    private fun withFileUploadSlot(block: () -> com.obot.app.api.ApiFileUploadResult): com.obot.app.api.ApiFileUploadResult {
        if (!fileUploadSlot.compareAndSet(false, true)) {
            return fileUploadFailed("BUSY", "已有文件上传在执行")
        }
        try {
            return block()
        } finally {
            fileUploadSlot.set(false)
        }
    }

    /** 有界拷贝异常的统一错误映射（两条路径共用）。 */
    private fun mapFileCopyFailure(error: Exception): com.obot.app.api.ApiFileUploadResult =
        if (error is IllegalStateException) {
            when (error.message) {
                "TOO_LARGE" -> fileUploadFailed("TOO_LARGE", FILE_TOO_LARGE_MESSAGE)
                "IDLE_TIMEOUT" -> fileUploadFailed("FILE_IDLE_TIMEOUT", "文件传输空闲超时，已中止")
                "TOTAL_TIMEOUT" -> fileUploadFailed("FILE_TOTAL_TIMEOUT", "文件传输总时限已到，已中止")
                else -> fileUploadFailed("FILE_WRITE_FAILED", "文件写入失败：${error.message}")
            }
        } else {
            fileUploadFailed(
                "FILE_WRITE_FAILED",
                "文件写入失败：${error.message ?: error.javaClass.simpleName}",
            )
        }

    internal fun sanitizeFileMime(contentType: String?): String {
        val mime = contentType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        return if (Regex("^[a-z0-9!#$&^_.+-]+/[a-z0-9!#$&^_.+-]+$").matches(mime)) mime else "application/octet-stream"
    }

    internal fun uploadFile(
        context: Context,
        input: InputStream,
        declaredBytes: Long,
        contentType: String?,
        fileName: String?,
        idleTimeoutMs: Long = FILE_IDLE_TIMEOUT_MS,
        totalTimeoutMs: Long = FILE_TOTAL_TIMEOUT_MS,
    ): com.obot.app.api.ApiFileUploadResult {
        validateUploadRequest(declaredBytes, fileName)?.let { return it }
        val name = fileName?.trim().orEmpty()
        return withFileUploadSlot {
            val mime = sanitizeFileMime(contentType)
            val resolver = context.contentResolver
            var uri: android.net.Uri? = null
            try {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                    put(MediaStore.MediaColumns.MIME_TYPE, mime)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/")
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return@withFileUploadSlot fileUploadFailed("FILE_WRITE_FAILED", "下载目录写入创建失败")
                val targetUri = uri
                val output = resolver.openOutputStream(targetUri, "w") ?: throw IllegalStateException("openOutputStream null")
                val written = output.use { out ->
                    copyFileBounded(input, out, FILE_MAX_BYTES, idleTimeoutMs, totalTimeoutMs)
                }
                if (written == 0L) {
                    runCatching { resolver.delete(targetUri, null, null) }
                    return@withFileUploadSlot fileUploadFailed("EMPTY_FILE", "上传内容为空")
                }
                if (written != declaredBytes) {
                    runCatching { resolver.delete(targetUri, null, null) }
                    return@withFileUploadSlot fileUploadFailed("FILE_WRITE_FAILED", "上传不完整：声明 $declaredBytes 字节，实际 $written 字节")
                }
                val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                if (resolver.update(targetUri, done, null, null) != 1) {
                    runCatching { resolver.delete(targetUri, null, null) }
                    return@withFileUploadSlot fileUploadFailed("FILE_WRITE_FAILED", "下载目录写入确认失败")
                }
                // 同名文件由 MediaProvider 独立命名；回读行内实际显示名作为回执。
                var actualName = name
                runCatching {
                    resolver.query(
                        targetUri,
                        arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
                        null, null, null,
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) actualName = cursor.getString(0).orEmpty().ifBlank { name }
                    }
                }
                com.obot.app.api.ApiFileUploadResult(
                    ok = true,
                    displayName = actualName,
                    mimeType = mime,
                    sizeBytes = written,
                    contentUri = targetUri.toString(),
                )
            } catch (error: Exception) {
                uri?.let { runCatching { resolver.delete(it, null, null) } }
                mapFileCopyFailure(error)
            }
        }
    }

    // ---- t0183 受控文件根目录（app 专属免权 / public 须所有文件访问） ----

    private fun appFilesDownloadDir(context: Context): File {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: File(context.filesDir, "Download")
        dir.mkdirs()
        return dir
    }

    private fun publicFilesDownloadDir(): File {
        @Suppress("DEPRECATION")
        val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        dir.mkdirs()
        return dir
    }

    private sealed interface ManagedPathResolution {
        data class Resolved(val root: String, val file: File) : ManagedPathResolution
        data class Invalid(val message: String) : ManagedPathResolution
    }

    /** 路径须以 app/ 或 public/ 开头；规范化后必须仍在根目录内，禁止穿越。 */
    private fun resolveManagedPath(context: Context, path: String): ManagedPathResolution {
        val trimmed = path.trim().trimStart('/')
        val root: String
        val rest: String
        when {
            trimmed == "app" || trimmed.startsWith("app/") -> {
                root = "app"
                rest = trimmed.removePrefix("app").trimStart('/')
            }
            trimmed == "public" || trimmed.startsWith("public/") -> {
                root = "public"
                rest = trimmed.removePrefix("public").trimStart('/')
            }
            else -> return ManagedPathResolution.Invalid("路径必须以 app/ 或 public/ 开头")
        }
        val rootDir = if (root == "app") appFilesDownloadDir(context) else publicFilesDownloadDir()
        val rootCanon = rootDir.canonicalPath
        val targetCanon = File(rootDir, rest).canonicalPath
        if (targetCanon != rootCanon && !targetCanon.startsWith(rootCanon + File.separator)) {
            return ManagedPathResolution.Invalid("路径超出允许根目录")
        }
        return ManagedPathResolution.Resolved(root, File(targetCanon))
    }

    private fun relativeManagedPath(root: String, rootDir: File, file: File): String {
        val rel = file.canonicalPath.removePrefix(rootDir.canonicalPath).trimStart(File.separatorChar)
        return if (rel.isEmpty()) root else "$root/$rel"
    }

    internal fun listManagedFiles(
        context: Context,
        path: String,
        limit: Int,
    ): com.obot.app.api.ApiFilesListResult {
        val resolved = when (val r = resolveManagedPath(context, path)) {
            is ManagedPathResolution.Resolved -> r
            is ManagedPathResolution.Invalid -> return com.obot.app.api.ApiFilesListResult.InvalidPath(r.message)
        }
        if (resolved.root == "public" && !externalStorageManagerChecker()) {
            return com.obot.app.api.ApiFilesListResult.Missing("files_all")
        }
        val dir = resolved.file
        if (!dir.exists()) {
            return com.obot.app.api.ApiFilesListResult.InvalidPath("路径不存在")
        }
        if (!dir.isDirectory) {
            return com.obot.app.api.ApiFilesListResult.InvalidPath("路径不是目录")
        }
        val rootDir = if (resolved.root == "app") appFilesDownloadDir(context) else publicFilesDownloadDir()
        val rootCanon = rootDir.canonicalPath
        val children = dir.listFiles()
            ?: return com.obot.app.api.ApiFilesListResult.Failed("目录不可读")
        // 符号链接条目规范化后在根外者整条省略，不回显根外路径与元数据。
        val eligible = children.filter { child ->
            val canon = child.canonicalPath
            canon == rootCanon || canon.startsWith(rootCanon + File.separator)
        }.sortedBy { it.name }
        val capped = limit.coerceIn(1, 500)
        val baseRel = relativeManagedPath(resolved.root, rootDir, dir)
        val entries = JSONArray()
        eligible.take(capped).forEach { child ->
            val entryPath = if (baseRel == resolved.root) {
                "${resolved.root}/${child.name}"
            } else {
                "$baseRel/${child.name}"
            }
            entries.put(
                JSONObject()
                    .put("name", child.name)
                    .put("path", entryPath)
                    .put("is_dir", child.isDirectory)
                    .put("size_bytes", if (child.isFile) child.length() else 0L)
                    .put("modified_ms", child.lastModified()),
            )
        }
        return com.obot.app.api.ApiFilesListResult.Ready(
            JSONObject()
                .put("ok", true)
                .put("root", resolved.root)
                .put("path", baseRel)
                .put("total", eligible.size)
                .put("truncated", eligible.size > capped)
                .put("entries", entries),
        )
    }

    internal fun readManagedFile(
        context: Context,
        path: String,
    ): com.obot.app.api.ApiFileReadResult {
        val resolved = when (val r = resolveManagedPath(context, path)) {
            is ManagedPathResolution.Resolved -> r
            is ManagedPathResolution.Invalid ->
                return com.obot.app.api.ApiFileReadResult.InvalidPath(r.message)
        }
        if (resolved.root == "public" && !externalStorageManagerChecker()) {
            return com.obot.app.api.ApiFileReadResult.Missing("files_all")
        }
        val file = resolved.file
        if (!file.exists()) return com.obot.app.api.ApiFileReadResult.NotFound
        if (!file.isFile) {
            return com.obot.app.api.ApiFileReadResult.InvalidPath("路径不是文件")
        }
        val ext = file.extension.lowercase()
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        val stream = try {
            java.io.FileInputStream(file)
        } catch (_: SecurityException) {
            // 免权 app 根不可读不回 files_all 误导授权流；仅公共根映射缺权。
            return if (resolved.root == "public") {
                com.obot.app.api.ApiFileReadResult.Missing("files_all")
            } else {
                com.obot.app.api.ApiFileReadResult.InvalidPath("文件不可读")
            }
        } catch (_: java.io.FileNotFoundException) {
            return com.obot.app.api.ApiFileReadResult.NotFound
        } catch (_: Exception) {
            return com.obot.app.api.ApiFileReadResult.NotFound
        }
        return com.obot.app.api.ApiFileReadResult.Found(stream, mime, file.length())
    }

    /** 写 App 专属下载目录；同目录临时文件落盘校验后原子替换，失败不伤上一版好文件。 */
    internal fun writeAppFile(
        context: Context,
        input: java.io.InputStream,
        declaredBytes: Long,
        contentType: String?,
        fileName: String?,
    ): com.obot.app.api.ApiFileUploadResult {
        validateUploadRequest(declaredBytes, fileName)?.let { return it }
        val name = fileName?.trim().orEmpty()
        return withFileUploadSlot {
            val mime = sanitizeFileMime(contentType)
            val dir = appFilesDownloadDir(context)
            val target = File(dir, name)
            var temp: File? = null
            var replaced = false
            try {
                temp = File.createTempFile(".upload-", ".tmp", dir)
                val written = temp.outputStream().use { out ->
                    copyFileBounded(input, out, FILE_MAX_BYTES, FILE_IDLE_TIMEOUT_MS, FILE_TOTAL_TIMEOUT_MS)
                }
                if (written == 0L) {
                    return@withFileUploadSlot fileUploadFailed("EMPTY_FILE", "上传内容为空")
                }
                if (written != declaredBytes) {
                    return@withFileUploadSlot fileUploadFailed(
                        "FILE_WRITE_FAILED",
                        "上传不完整：声明 $declaredBytes 字节，实际 $written 字节",
                    )
                }
                try {
                    java.nio.file.Files.move(
                        temp.toPath(), target.toPath(),
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    )
                } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                    java.nio.file.Files.move(
                        temp.toPath(), target.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    )
                }
                replaced = true
                com.obot.app.api.ApiFileUploadResult(
                    ok = true,
                    displayName = name,
                    mimeType = mime,
                    sizeBytes = written,
                    contentUri = "",
                )
            } catch (error: Exception) {
                mapFileCopyFailure(error)
            } finally {
                if (!replaced) temp?.delete()
            }
        }
    }

    internal fun queryContacts(
        context: Context,
        query: String?,
        limit: Int,
        offset: Int,
    ): com.obot.app.api.ApiContactsResult {
        if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return com.obot.app.api.ApiContactsResult.Missing("contacts_read")
        }
        val cappedLimit = limit.coerceIn(1, 200)
        val safeOffset = offset.coerceAtLeast(0)
        val term = query?.trim().orEmpty()
        val selection = if (term.isEmpty()) {
            null
        } else {
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ? OR " +
                "${ContactsContract.CommonDataKinds.Phone.NUMBER} LIKE ?"
        }
        val args = if (term.isEmpty()) null else arrayOf("%$term%", "%$term%")
        val cursor = context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
            ),
            selection, args,
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC",
        ) ?: return com.obot.app.api.ApiContactsResult.Failed("通讯录查询失败")
        val items = JSONArray()
        cursor.use {
            // 空号码行不计入 total 也不占分页名额；只保留窗口行，不全量驻留。
            var total = 0
            var taken = 0
            while (it.moveToNext()) {
                val name = it.getString(0).orEmpty()
                val number = it.getString(1).orEmpty()
                if (number.isBlank()) continue
                val index = total++
                if (index < safeOffset) continue
                if (taken++ >= cappedLimit) continue
                items.put(JSONObject().put("name", name).put("number", number))
            }
            return com.obot.app.api.ApiContactsResult.Ready(
                JSONObject()
                    .put("ok", true)
                    .put("total", total)
                    .put("limit", cappedLimit)
                    .put("offset", safeOffset)
                    .put("contacts", items),
            )
        }
    }

    internal fun querySms(
        context: Context,
        limit: Int,
        offset: Int,
    ): com.obot.app.api.ApiSmsResult {
        if (context.checkSelfPermission(Manifest.permission.READ_SMS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return com.obot.app.api.ApiSmsResult.Missing("sms_read")
        }
        val cappedLimit = limit.coerceIn(1, 200)
        val safeOffset = offset.coerceAtLeast(0)
        val cursor = context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.DATE, Telephony.Sms.BODY),
            null, null,
            "${Telephony.Sms.DATE} DESC",
        ) ?: return com.obot.app.api.ApiSmsResult.Failed("短信查询失败")
        val items = JSONArray()
        cursor.use {
            val total = it.count
            var index = 0
            var taken = 0
            while (it.moveToNext()) {
                if (index++ < safeOffset) continue
                if (taken++ >= cappedLimit) break
                items.put(
                    JSONObject()
                        .put("address", it.getString(0).orEmpty())
                        .put("date_ms", it.getLong(1))
                        .put("body", it.getString(2).orEmpty()),
                )
            }
            return com.obot.app.api.ApiSmsResult.Ready(
                JSONObject()
                    .put("ok", true)
                    .put("total", total)
                    .put("limit", cappedLimit)
                    .put("offset", safeOffset)
                    .put("messages", items),
            )
        }
    }

    // ---- t0184 相机拍照 / 单次定位 / 直接拨号 ----

    /** 无预览静默拍照：Camera2 哑纹理会话 + ImageReader 单帧 JPEG，超时即失败。 */
    private object Camera2Capture {
        fun capture(context: Context): ByteArray? {
            val manager = context.getSystemService(CameraManager::class.java) ?: return null
            val cameraId = manager.cameraIdList.firstOrNull { id ->
                manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) ==
                    CameraCharacteristics.LENS_FACING_BACK
            } ?: manager.cameraIdList.firstOrNull() ?: return null
            val thread = HandlerThread("obot-camera-capture").apply { start() }
            val handler = Handler(thread.looper)
            val latch = java.util.concurrent.CountDownLatch(1)
            val bytesRef = java.util.concurrent.atomic.AtomicReference<ByteArray?>()
            val deviceRef = java.util.concurrent.atomic.AtomicReference<CameraDevice?>()
            val sessionRef = java.util.concurrent.atomic.AtomicReference<CameraCaptureSession?>()
            val surfaceRef = java.util.concurrent.atomic.AtomicReference<Surface?>()
            val readerRef = java.util.concurrent.atomic.AtomicReference<ImageReader?>()
            val textureRef = java.util.concurrent.atomic.AtomicReference<SurfaceTexture?>()
            val closed = java.util.concurrent.atomic.AtomicBoolean(false)
            try {
                val charact = manager.getCameraCharacteristics(cameraId)
                val map = charact.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return null
                val sizes = map.getOutputSizes(android.graphics.ImageFormat.JPEG)
                val size = sizes?.filter { it.width <= 1920 && it.height <= 1920 }
                    ?.maxByOrNull { it.width * it.height } ?: sizes?.firstOrNull() ?: return null
                val imageReader = ImageReader.newInstance(size.width, size.height, android.graphics.ImageFormat.JPEG, 1)
                readerRef.set(imageReader)
                val surfaceTexture = SurfaceTexture(0).apply { setDefaultBufferSize(size.width, size.height) }
                textureRef.set(surfaceTexture)
                val previewSurface = Surface(surfaceTexture)
                surfaceRef.set(previewSurface)
                imageReader.setOnImageAvailableListener({ reader ->
                    val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                    try {
                        val buffer = image.planes[0].buffer
                        val bytes = ByteArray(buffer.remaining())
                        buffer.get(bytes)
                        bytesRef.set(bytes)
                    } finally {
                        image.close()
                        latch.countDown()
                    }
                }, handler)
                manager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        deviceRef.set(camera)
                        if (closed.get()) {
                            // 超时已收尾后迟到的打开回调：立即关闭迟到设备，不泄漏相机。
                            runCatching { camera.close() }
                            latch.countDown()
                            return
                        }
                        runCatching {
                            camera.createCaptureSession(
                                listOf(previewSurface, imageReader.surface),
                                object : CameraCaptureSession.StateCallback() {
                                    override fun onConfigured(session: CameraCaptureSession) {
                                        sessionRef.set(session)
                                        if (closed.get()) {
                                            runCatching { session.close() }
                                            latch.countDown()
                                            return
                                        }
                                        runCatching {
                                            val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                                                addTarget(imageReader.surface)
                                                set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                                                set(CaptureRequest.JPEG_ORIENTATION, 0)
                                            }.build()
                                            session.capture(request, null, handler)
                                        }.onFailure { latch.countDown() }
                                    }
                                    override fun onConfigureFailed(session: CameraCaptureSession) {
                                        latch.countDown()
                                    }
                                },
                                handler,
                            )
                        }.onFailure { latch.countDown() }
                    }
                    override fun onDisconnected(camera: CameraDevice) {
                        runCatching { camera.close() }
                        latch.countDown()
                    }
                    override fun onError(camera: CameraDevice, error: Int) {
                        runCatching { camera.close() }
                        latch.countDown()
                    }
                }, handler)
                latch.await(10, java.util.concurrent.TimeUnit.SECONDS)
                return bytesRef.get()
            } catch (_: Exception) {
                return null
            } finally {
                closed.set(true)
                runCatching { sessionRef.get()?.close() }
                runCatching { deviceRef.get()?.close() }
                runCatching { surfaceRef.get()?.release() }
                runCatching { readerRef.get()?.close() }
                runCatching { textureRef.get()?.release() }
                thread.quitSafely()
            }
        }
    }

    internal fun capturePhoto(context: Context): com.obot.app.api.ApiCameraCaptureResult {
        if (context.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            return com.obot.app.api.ApiCameraCaptureResult.Missing("camera_capture")
        }
        val bytes = runCatching { cameraPhotoCapture(context) }.getOrNull()
            ?: return com.obot.app.api.ApiCameraCaptureResult.Failed("拍照失败：未取得图像帧")
        if (bytes.isEmpty()) {
            return com.obot.app.api.ApiCameraCaptureResult.Failed("拍照失败：图像为空")
        }
        val name = "capture-" + System.currentTimeMillis() + ".jpg"
        val target = File(appFilesDownloadDir(context), name)
        return try {
            target.writeBytes(bytes)
            com.obot.app.api.ApiCameraCaptureResult.Captured("app/$name", bytes.size.toLong())
        } catch (error: Exception) {
            target.delete()
            com.obot.app.api.ApiCameraCaptureResult.Failed(
                "拍照落盘失败：${error.message ?: error.javaClass.simpleName}"
            )
        }
    }

    /** 单次定位取数：融合优先（精确定位），超时无修复即 Unavailable。 */
    private fun fetchCurrentLocationOnce(
        context: Context,
        fine: Boolean,
    ): com.obot.app.api.ApiLocationResult {
        val manager = context.getSystemService(LocationManager::class.java)
            ?: return com.obot.app.api.ApiLocationResult.Unavailable("定位服务不可用")
        val provider = when {
            fine && manager.allProviders.contains(LocationManager.FUSED_PROVIDER) ->
                LocationManager.FUSED_PROVIDER
            fine && manager.allProviders.contains(LocationManager.GPS_PROVIDER) ->
                LocationManager.GPS_PROVIDER
            else -> LocationManager.NETWORK_PROVIDER
        }
        val latch = java.util.concurrent.CountDownLatch(1)
        val resultRef = java.util.concurrent.atomic.AtomicReference<Location?>()
        val executor = java.util.concurrent.Executors.newSingleThreadExecutor()
        val cancellation = android.os.CancellationSignal()
        try {
            manager.getCurrentLocation(provider, cancellation, executor) { location ->
                resultRef.set(location)
                latch.countDown()
            }
            if (!latch.await(10, java.util.concurrent.TimeUnit.SECONDS)) {
                cancellation.cancel()
                return com.obot.app.api.ApiLocationResult.Unavailable("定位超时：未取得位置修复")
            }
        } catch (error: Exception) {
            cancellation.cancel()
            return com.obot.app.api.ApiLocationResult.Unavailable(
                "定位失败：${error.message ?: error.javaClass.simpleName}"
            )
        } finally {
            executor.shutdownNow()
        }
        val location = resultRef.get()
            ?: return com.obot.app.api.ApiLocationResult.Unavailable("定位超时：未取得位置修复")
        return com.obot.app.api.ApiLocationResult.Located(
            latitude = location.latitude,
            longitude = location.longitude,
            accuracyMeters = location.accuracy,
            timeMs = location.time,
        )
    }

    internal fun currentLocation(context: Context): com.obot.app.api.ApiLocationResult {
        val fine = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarse = context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) {
            return com.obot.app.api.ApiLocationResult.Missing("location_fine")
        }
        val manager = context.getSystemService(LocationManager::class.java)
            ?: return com.obot.app.api.ApiLocationResult.Unavailable("定位服务不可用")
        if (!manager.isLocationEnabled) {
            return com.obot.app.api.ApiLocationResult.Unavailable("系统定位服务未开启")
        }
        return currentLocationFetcher(context, fine)
    }

    internal fun dialPhone(
        context: Context,
        number: String,
    ): com.obot.app.api.ApiDialResult {
        val cleaned = number.trim()
        val valid = cleaned.isNotEmpty() && cleaned.length <= 32 &&
            cleaned.any { it.isDigit() } &&
            cleaned.all { it.isDigit() || it in "+*#;,.- " }
        if (!valid) return com.obot.app.api.ApiDialResult.InvalidNumber
        if (context.checkSelfPermission(Manifest.permission.CALL_PHONE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return com.obot.app.api.ApiDialResult.Missing("call_phone")
        }
        val launched = runCatching {
            context.startActivity(
                android.content.Intent(android.content.Intent.ACTION_CALL)
                    // fromParts 编码 # 等字符，避免 Uri.parse 在 fragment 处截断号码。
                    .setData(android.net.Uri.fromParts("tel", cleaned, null))
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            true
        }.getOrDefault(false)
        return if (launched) {
            com.obot.app.api.ApiDialResult.Launched
        } else {
            com.obot.app.api.ApiDialResult.LaunchFailed
        }
    }

    // ---- t0151 屏幕常亮与亮屏 ----

    internal fun screenJson(context: Context, keepAwakeEnabled: Boolean): JSONObject {
        val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        return JSONObject()
            .put("ok", true)
            .put("interactive", power?.isInteractive ?: false)
            .put("keyguard_locked", keyguard?.isKeyguardLocked ?: false)
            .put("keyguard_secure", keyguard?.isKeyguardSecure ?: false)
            .put("keep_awake_enabled", keepAwakeEnabled)
    }

    internal fun setKeepAwake(context: Context, enabled: Boolean): Boolean {
        val store = LocalAgentStore(context, AndroidKeystoreSecretStore(context))
        val saved = store.updateConfig { it.copy(keepAwakeEnabled = enabled) }
        if (saved == null) return false
        applyKeepAwake(context, enabled)
        return true
    }

    private fun applyKeepAwake(context: Context, enabled: Boolean) {
        synchronized(keepAwakeLockState) {
            val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            if (enabled) {
                if (keepAwakeWakeLock == null) {
                    @Suppress("DEPRECATION")
                    keepAwakeWakeLock = power.newWakeLock(
                        PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                        "obot:keep_screen_on",
                    ).apply { setReferenceCounted(false) }
                }
                runCatching { if (keepAwakeWakeLock?.isHeld != true) keepAwakeWakeLock?.acquire() }
            } else {
                runCatching { if (keepAwakeWakeLock?.isHeld == true) keepAwakeWakeLock?.release() }
                keepAwakeWakeLock = null
            }
        }
    }

    /** 服务销毁/停用时释放保活唤醒锁（t0151 f0004）。 */
    internal fun releaseKeepAwakeLock() {
        synchronized(keepAwakeLockState) {
            runCatching { if (keepAwakeWakeLock?.isHeld == true) keepAwakeWakeLock?.release() }
            keepAwakeWakeLock = null
        }
    }

    internal fun applyKeepAwakeFromConfig(context: Context) {
        val enabled = runCatching {
            LocalAgentStore(context, AndroidKeystoreSecretStore(context)).loadConfig().keepAwakeEnabled
        }.getOrDefault(false)
        if (enabled) applyKeepAwake(context, true)
    }

    /**
     * 亮屏决策纯函数（宿主可测）：安全锁恒优先拒绝；无安全锁且滑动锁+要求 dismiss 时才上滑；
     * 已亮屏且未锁为 AWAKE；其余（已亮屏但锁定未要求划除）在唤醒后为 WOKE_LOCKED。
     */
    internal fun wakeDecision(
        interactive: Boolean,
        locked: Boolean,
        secure: Boolean,
        dismissSwipe: Boolean,
    ): String = when {
        secure -> "LOCKED_SECURITY_REQUIRED"
        locked && dismissSwipe -> "ATTEMPT_SWIPE"
        interactive && !locked -> "AWAKE"
        else -> "WOKE_LOCKED"
    }

    internal fun wakeScreen(
        context: Context,
        dismissSwipe: Boolean,
    ): com.obot.app.api.ApiScreenWakeResult {
        val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            ?: return com.obot.app.api.ApiScreenWakeResult("WAKE_FAILED", false, false, false)
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        @Suppress("DEPRECATION")
        val tempLock = power.newWakeLock(
            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
            "obot:wake_once",
        ).apply { setReferenceCounted(false) }
        var acquired = false
        try {
            if (!power.isInteractive) {
                tempLock.acquire(15_000L)
                acquired = true
            }
            val locked = keyguard?.isKeyguardLocked ?: false
            val secure = keyguard?.isKeyguardSecure ?: false
            if (wakeDecision(power.isInteractive, locked, secure, dismissSwipe) == "LOCKED_SECURITY_REQUIRED") {
                return com.obot.app.api.ApiScreenWakeResult(
                    "LOCKED_SECURITY_REQUIRED", power.isInteractive, locked, secure,
                )
            }
            if (locked && dismissSwipe) {
                val pointer = activePointer() ?: return com.obot.app.api.ApiScreenWakeResult(
                    "WAKE_FAILED", power.isInteractive, locked, secure,
                )
                // 上滑解锁与原子动作共用执行槽与急停态，杜绝并发交错/急停后仍下发（t0151 f0003）。
                val claimed = synchronized(executionLock) {
                    if (otaRunning.get() || taskRunning.get() || atomicRunning.get()) {
                        false
                    } else {
                        atomicRunning.set(true)
                        true
                    }
                }
                if (!claimed || AgentStopHub.controller().isStopped()) {
                    if (claimed) releaseExecutionClaim(task = false)
                    return com.obot.app.api.ApiScreenWakeResult(
                        "WAKE_FAILED", power.isInteractive, keyguard?.isKeyguardLocked ?: locked, secure,
                    )
                }
                try {
                    pointer.swipe(500, 950, 500, 150, 300)
                } catch (_: Exception) {
                    return com.obot.app.api.ApiScreenWakeResult(
                        "WAKE_FAILED", power.isInteractive, keyguard?.isKeyguardLocked ?: locked, secure,
                    )
                } finally {
                    releaseExecutionClaim(task = false)
                }
                val stillLocked = keyguard?.isKeyguardLocked ?: false
                return com.obot.app.api.ApiScreenWakeResult(
                    if (stillLocked) "WOKE_LOCKED" else "UNLOCKED",
                    power.isInteractive, stillLocked, secure,
                )
            }
            val nowLocked = keyguard?.isKeyguardLocked ?: locked
            return com.obot.app.api.ApiScreenWakeResult(
                if (!power.isInteractive) "WAKE_FAILED" else if (nowLocked) "WOKE_LOCKED" else "AWAKE",
                power.isInteractive, nowLocked, secure,
            )
        } catch (_: Exception) {
            return com.obot.app.api.ApiScreenWakeResult(
                "WAKE_FAILED", power.isInteractive,
                keyguard?.isKeyguardLocked ?: false, keyguard?.isKeyguardSecure ?: false,
            )
        } finally {
            if (acquired) runCatching { if (tempLock.isHeld) tempLock.release() }
        }
    }

    internal fun installTestPeripheral(
        client: BleHidClient,
        pointer: PointerExecutor? = null,
        router: TextInputRouter? = null,
        snapshot: PeripheralStatusSnapshot? = null,
    ) {
        synchronized(lock) {
            cancelBackgroundReconnectLocked()
            closeWiredLocked()
            closeSessionLocked()
            clientOverride = client
            pointerExecutor = pointer
            textRouter = router
            if (snapshot != null) {
                lastFirmwareHidReady = snapshot.hidReady
                lastFirmwareBleHidReady = snapshot.bleHidReady
                peripheralFlow.value = snapshot
            }
        }
    }

    /** 首屏 UI 单测只需发布外设快照，无需伪造控制客户端。 */
    internal fun installTestPeripheralSnapshot(snapshot: PeripheralStatusSnapshot) {
        synchronized(lock) { peripheralFlow.value = snapshot }
    }

    internal fun installTestVoiceRuntime(runtime: StandaloneVoiceRuntime) {
        synchronized(lock) {
            voiceRuntime?.speech?.hostSpeakingObserver = null
            voiceRuntime?.shutdown()
            runtime.speech.hostSpeakingObserver = ::onVoiceSpeakingChanged
            voiceRuntime = runtime
        }
    }

    internal fun resetForTest() {
        synchronized(lock) {
            cancelBackgroundReconnectLocked()
            autoReconnectInFlight.set(false)
            lastAppContext?.let { AutoRecoveryPreferences.clearForTest(it) }
            lastAppContext = null
            autoReconnectConnector = null
            autoReconnectScheduler = null
            bondedPeripheralChecker = null
            savedTokenResolver = null
            hogpPolicy = BleHogpPolicy.DEFAULT
            hidInputMountedChecker = null
            lastFirmwareHidReady = false
            lastFirmwareBleHidReady = false
            voiceRuntime?.speech?.hostSpeakingObserver = null
            voiceRuntime?.shutdown()
            voiceRuntime = null
            uiVoiceStatusObserver = null
            connectedHidToken = ""
            runtimeLogs = null
            closeWiredLocked()
            usbWatcher?.stop()
            usbWatcher = null
            wiredEndpointSource = null
            bleRestoreOverride = null
            closeSessionLocked()
            taskRunning.set(false)
            otaRunning.set(false)
            otaCancelled.set(false)
            otaTransportFactory = null
            testBundledFirmwareSource = null
            phoneMicCaptureProvider = { defaultPhoneMicCapture() }
            voiceSourceModeResolver = null
            scopeModeProvider = null
            recordPermissionChecker = { ctx ->
                ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            }
            recordPermissionRequester = defaultRecordPermissionRequester()
            externalStorageManagerChecker = { Environment.isExternalStorageManager() }
            cameraPhotoCapture = { context -> Camera2Capture.capture(context) }
            currentLocationFetcher = { context, fine -> fetchCurrentLocationOnce(context, fine) }
            otaFlow.value = OtaUiState()
            sessionFlow.value = LiveSessionState()
            peripheralFlow.value = PeripheralStatusSnapshot()
            recordVersionFlow.value = 0L
            AgentStopHub.installStopListener(null)
            AgentStopHub.installHid(NoOpHidControl)
            AgentStopHub.controller().reset()
            testVlmHttpClient = null
        }
    }

    internal fun ensureVoiceRuntime(
        appContext: Context,
        store: LocalAgentStore,
        uiObserver: ((String) -> Unit)? = null,
    ): StandaloneVoiceRuntime = synchronized(lock) {        if (uiObserver != null) uiVoiceStatusObserver = uiObserver
        voiceRuntime ?: StandaloneVoiceRuntime(
            context = appContext,
            transportProvider = { transport },
            runGoal = { spokenGoal -> runSpokenGoal(appContext, spokenGoal, store) },
            onHardStop = { hardStop() },
            onStatus = { msg ->
                if (msg.startsWith("请直接回答：")) {
                    sessionFlow.update { cur ->
                        if (cur.phase == CapsulePhase.ASKING) cur.copy(voiceListening = true) else cur
                    }
                }
                val observer = uiVoiceStatusObserver
                if (observer != null) observer.invoke(msg) else VoiceNotice.showStatus(appContext, msg)
            },
            onFollowUpListeningChanged = { listening ->
                sessionFlow.update { cur ->
                    when {
                        // 追问窗口关闭且不可逆确认已过期：置过期墓碑，不让迟到回答续跑（t0112 f0011）。
                        !listening && irreversibleConfirmationExpired(cur) -> LiveSessionState(
                            phase = CapsulePhase.HANDOFF,
                            stepText = "不可逆操作确认已过期，任务已终止",
                            irreversibleExpired = true,
                        )
                        cur.phase == CapsulePhase.ASKING -> cur.copy(voiceListening = listening)
                        else -> cur
                    }
                }
            },
            onSpeakingChanged = ::onVoiceSpeakingChanged,
            phoneMic = phoneMicCaptureProvider(appContext),
            phoneMicPermission = object : PhoneMicPermission {
                override fun isGranted(): Boolean = recordPermissionChecker(appContext)
                override fun request(): Boolean = recordPermissionRequester()
            },
            sourceMode = { store.loadConfig().voiceSourceMode },
            peripheralMicState = { peripheralFlow.value.micState },
            peripheralConnected = { peripheralFlow.value.connected },
            onTranscript = voiceTranscriptTracker::record,
        ).also { voiceRuntime = it }
    }

    /** 最近一次语音识别终态（standalone 语音回读）。 */
    internal fun latestVoiceTranscript(): VoiceTranscriptRecord? = voiceTranscriptTracker.latest()

    /** 等待下一次语音识别终态；超时返回 null。 */
    internal fun captureVoiceTranscript(context: Context, store: LocalAgentStore, timeoutMs: Long): VoiceTranscriptRecord? =
        voiceTranscriptTracker.awaitNext(timeoutMs) { onCaptureStarted ->
            triggerManualVoiceListen(context, store, onCaptureStarted = onCaptureStarted)
        }

    internal fun runSpokenGoal(appContext: Context, spokenGoal: String, store: LocalAgentStore): RunResult {
        val observerSnapshot = uiVoiceStatusObserver
        val statusCb: (String) -> Unit = { msg -> observerSnapshot?.invoke(msg) }
        val activeWake = peripheralFlow.value.activeWakeWord
        val cleanDisplay = extractLatestSpokenDisplay(spokenGoal)
        return runManagedGoal(
            appContext = appContext,
            goal = spokenGoal,
            store = store,
            onStatus = statusCb,
            notifyVoiceFollowUp = false,
            source = TaskRecord.SOURCE_VOICE,
            wakeWord = activeWake,
            displayGoal = cleanDisplay,
        )
    }

    private fun extractLatestSpokenDisplay(rawGoal: String): String {
        val marker = "用户补充回答："
        val idx = rawGoal.lastIndexOf(marker)
        if (idx < 0) return rawGoal
        return rawGoal.substring(idx + marker.length).trim().removeSuffix("）").ifBlank { rawGoal }
    }

    internal fun runManagedGoal(
        appContext: Context,
        goal: String,
        store: LocalAgentStore,
        onStatus: (String) -> Unit,
        notifyVoiceFollowUp: Boolean,
        reportTerminalOnStatus: Boolean = false,
        source: String = TaskRecord.SOURCE_TYPED,
        wakeWord: String = "",
        displayGoal: String = goal,
        connectIfNeeded: (Context, String) -> PeripheralStatusSnapshot = { ctx, tok -> connectPeripheral(ctx, tok) },
        runner: ((Context, String, LocalAgentStore, AgentConfig, HardStopController, (String) -> Unit, Boolean) -> RunResult)? = null,
        presetExecutionClaim: Boolean = false,
    ): RunResult {
        ensureInitialized()
        val config = store.loadConfig()
        config.validationError()?.let { err ->
            if (presetExecutionClaim) releaseExecutionClaim(task = true)
            onStatus(err)
            return RunResult(LocalAgentRuntime.STATUS_BLOCKED_EXECUTION, 0, blockedReason = err)
        }
        val blockedReason = if (presetExecutionClaim) {
            null
        } else {
            synchronized(executionLock) {
                when {
                    otaRunning.get() -> "外设正在无线升级固件，请等待完成或中止后再启动任务"
                    taskRunning.get() -> "已有本地任务在执行，请先急停或等待结束"
                    atomicRunning.get() -> "已有原子操作在执行，请先急停或等待结束"
                    else -> {
                        taskRunning.set(true)
                        null
                    }
                }
            }
        }
        if (blockedReason != null) {
            onStatus(blockedReason)
            return RunResult(LocalAgentRuntime.STATUS_BLOCKED_EXECUTION, 0, blockedReason = blockedReason)
        }
        voiceRuntime?.speech?.cancel()
        voiceRuntime?.notifyTaskRunning(true)
        val stop = AgentStopHub.controller().apply { reset() }
        val shownGoal = displayGoal.ifBlank { goal }
        sessionFlow.value = LiveSessionState(
            activeGoal = goal,
            displayGoal = shownGoal,
            source = source,
            wakeWord = wakeWord,
            phase = CapsulePhase.RUNNING,
            stepText = "正在执行：$shownGoal",
        )
        val terminalPublished = AtomicBoolean(false)
        return try {
            if (activeClient()?.connected != true) {
                connectIfNeeded(appContext, config.hidToken)
            }
            if (stop.isStopped()) {
                sessionFlow.update {
                    it.copy(phase = CapsulePhase.STOPPED, stepText = "已急停", voiceListening = false)
                }
                if (reportTerminalOnStatus) onStatus("任务已急停中止")
                return RunResult(LocalAgentRuntime.STATUS_STOPPED, 0)
            }
            val liveSnap = peripheralFlow.value
            if (liveSnap.connected && !liveSnap.hidReady) {
                val reason = "外设控制通道已连接，但系统蓝牙输入通道未就绪；请恢复输入或在系统蓝牙中开启「输入设备」"
                sessionFlow.value = LiveSessionState()
                onStatus(reason)
                return RunResult(LocalAgentRuntime.STATUS_BLOCKED_EXECUTION, 0, blockedReason = reason)
            }
            val result = if (runner != null) {
                runner(appContext, goal, store, config, stop, onStatus, notifyVoiceFollowUp)
            } else {
                executeConfiguredGoal(
                    appContext = appContext,
                    goal = goal,
                    displayGoal = shownGoal,
                    source = source,
                    wakeWord = wakeWord,
                    store = store,
                    config = config,
                    stop = stop,
                    onStatus = onStatus,
                    notifyVoiceFollowUp = notifyVoiceFollowUp,
                    onRecordPersistedBeforeSpeech = { persistedResult, upcomingSpeech ->
                        if (terminalPublished.compareAndSet(false, true)) {
                            applyTerminalSessionState(
                                fullGoal = goal,
                                shownGoal = shownGoal,
                                source = source,
                                wakeWord = wakeWord,
                                result = persistedResult,
                                notifyVoiceFollowUp = notifyVoiceFollowUp,
                                upcomingSpeech = upcomingSpeech,
                            )
                            recordVersionFlow.value = recordVersionFlow.value + 1
                        }
                    },
                )
            }
            if (terminalPublished.compareAndSet(false, true)) {
                applyTerminalSessionState(
                    fullGoal = goal,
                    shownGoal = shownGoal,
                    source = source,
                    wakeWord = wakeWord,
                    result = result,
                    notifyVoiceFollowUp = notifyVoiceFollowUp,
                )
                recordVersionFlow.value = recordVersionFlow.value + 1
            }
            if (reportTerminalOnStatus) {
                when {
                    result.status == LocalAgentRuntime.STATUS_FINISHED || result.status == LocalAgentRuntime.STATUS_FINISHED_PARTIAL || result.status == LocalAgentRuntime.STATUS_ASK_USER -> Unit
                    result.status == LocalAgentRuntime.STATUS_STOPPED -> onStatus("任务已急停中止")
                    result.blockedReason.isNotBlank() -> onStatus("任务中止（${result.status}）：${result.blockedReason}")
                    else -> onStatus("任务中止（${result.status}）")
                }
            }
            result
        } catch (e: Exception) {
            Log.w(TAG, "runManagedGoal failed: ${e.message}")
            val reason = e.message ?: e.javaClass.simpleName
            sessionFlow.value = LiveSessionState()
            onStatus("任务异常：$reason")
            RunResult(LocalAgentRuntime.STATUS_BLOCKED_EXECUTION, 0, blockedReason = reason)
        } finally {
            voiceRuntime?.notifyTaskRunning(false)
            releaseExecutionClaim(task = true)
        }
    }

    private fun releaseExecutionClaim(task: Boolean) {
        synchronized(executionLock) {
            if (task) taskRunning.set(false) else atomicRunning.set(false)
        }
    }

    internal fun applyTerminalSessionState(
        fullGoal: String,
        shownGoal: String,
        source: String,
        wakeWord: String,
        result: RunResult,
        notifyVoiceFollowUp: Boolean,
        upcomingSpeech: String? = null,
    ) {
        val cleanSpeech = upcomingSpeech?.trim().orEmpty()
        val willSpeak = cleanSpeech.isNotEmpty()
        when (result.status) {
            LocalAgentRuntime.STATUS_ASK_USER -> {
                val question = result.reply.ifBlank { "请确认下一步操作" }
                val activeVoice = voiceRuntime?.coordinator?.state.let {
                    it == VoiceDialogState.SPEAKING_QUESTION || it == VoiceDialogState.AWAITING_FOLLOW_UP
                }
                val listening = peripheralFlow.value.connected && !willSpeak && (!notifyVoiceFollowUp || activeVoice)
                sessionFlow.value = LiveSessionState(
                    activeGoal = fullGoal,
                    displayGoal = shownGoal,
                    source = source,
                    wakeWord = wakeWord,
                    phase = CapsulePhase.ASKING,
                    stepText = question,
                    stepsCompleted = result.stepsExecuted,
                    liveNotes = result.notes,
                    liveProgress = result.noteProgress,
                    pendingQuestion = question,
                    pendingQuestionAtMs = System.currentTimeMillis(),
                    voiceListening = listening,
                    speaking = willSpeak,
                    speakingText = if (willSpeak) cleanSpeech else "",
                )
            }
            LocalAgentRuntime.STATUS_STOPPED -> {
                sessionFlow.value = LiveSessionState(
                    activeGoal = fullGoal,
                    displayGoal = shownGoal,
                    source = source,
                    wakeWord = wakeWord,
                    phase = CapsulePhase.STOPPED,
                    stepText = "已急停",
                    stepsCompleted = result.stepsExecuted,
                    liveNotes = result.notes,
                    liveProgress = result.noteProgress,
                )
            }
            LocalAgentRuntime.STATUS_BLOCKED_RISK -> {
                val kind = result.handoffKind
                    ?: RiskHandoffKind.inferFromText(result.reply.ifBlank { result.blockedReason })
                val reason = result.reply.ifBlank { result.blockedReason }
                    .ifBlank { "请本人核对当前页面后继续" }
                sessionFlow.value = LiveSessionState(
                    activeGoal = fullGoal,
                    displayGoal = shownGoal,
                    source = source,
                    wakeWord = wakeWord,
                    phase = CapsulePhase.HANDOFF,
                    stepText = when (kind) {
                        RiskHandoffKind.SAFETY -> "安全风险已停手"
                        RiskHandoffKind.SELF_APP -> "自身界面已停手"
                        RiskHandoffKind.CONFIRM -> "待本人确认"
                    },
                    stepsCompleted = result.stepsExecuted,
                    liveNotes = result.notes,
                    liveProgress = result.noteProgress,
                    handoffReason = reason,
                    handoffKind = kind,
                    speaking = willSpeak,
                    speakingText = if (willSpeak) cleanSpeech else "",
                )
            }
            else -> {
                sessionFlow.value = if (willSpeak) {
                    LiveSessionState(
                        activeGoal = fullGoal,
                        displayGoal = shownGoal,
                        source = source,
                        wakeWord = wakeWord,
                        phase = CapsulePhase.SPEAKING,
                        stepText = cleanSpeech,
                        stepsCompleted = result.stepsExecuted,
                        liveNotes = result.notes,
                        liveProgress = result.noteProgress,
                        speaking = true,
                        speakingText = cleanSpeech,
                    )
                } else {
                    LiveSessionState()
                }
            }
        }
    }

    internal fun buildExtraContext(
        store: LocalAgentStore,
        scopeMode: AgentScopeMode,
    ): List<String> {
        if (scopeMode != AgentScopeMode.DAILY) return emptyList()
        return buildList {
            store.loadRecords().take(5).asReversed().forEach { r ->
                add(
                    buildString {
                        append("近期对话：用户「").append(r.goal.take(40)).append("」→ 状态=").append(r.status)
                        if (r.reply.isNotBlank()) append("，回复=").append(r.reply.take(60))
                        if (r.blockedReason.isNotBlank()) append("，原因=").append(r.blockedReason.take(60))
                    }
                )
            }
        }
    }

    private fun executeConfiguredGoal(
        appContext: Context,
        goal: String,
        displayGoal: String,
        source: String,
        wakeWord: String,
        store: LocalAgentStore,
        config: AgentConfig,
        stop: HardStopController,
        onStatus: (String) -> Unit,
        notifyVoiceFollowUp: Boolean,
        onRecordPersistedBeforeSpeech: (RunResult, String?) -> Unit = { _, _ -> },
    ): RunResult {
        // 绝不把内部任务状态闭包覆写进全局 UI 语音观察者，杜绝 runSpokenGoal 状态回调自递归崩溃
        val voice = ensureVoiceRuntime(appContext, store)
        val frameSource = OnDemandFrameSource(
            captureOneShot = {
                ObotAccessibilityService.instance?.captureOnDemandShot(
                    maxShortSidePx = config.captureMaxShortSide,
                ) ?: CaptureShotResult.Failed("无障碍服务未就绪")
            },
            canCapture = { ObotAccessibilityService.instance?.canCaptureNow() == true },
            stop = stop,
        )
        val observer = AccessibilityUiObserver(
            serviceProvider = { ObotAccessibilityService.instance },
            secureFrameProvider = { frameSource.lastFrameSecure },
            packageAllowed = { pkg -> AgentPackages.isPackageAllowed(pkg, config.scopeMode) },
            protectedFieldsAllowed = { !config.riskGuardEnabled },
        )
        val actuator = PeripheralActuator(
            clientProvider = { activeClient() },
            pointerProvider = { pointerExecutor },
            textRouterProvider = { textRouter },
            launcher = { target -> launchAllowedTarget(appContext, target, config.scopeMode) },
            stop = stop,
            volumeStepper = { up -> stepMediaVolume(appContext, up) },
            uiSignatureProvider = { observer.contentSignature() },
        )
        val wrappedUiStatus: (String) -> Unit = { msg ->
            sessionFlow.update { cur ->
                if (cur.phase == CapsulePhase.RUNNING && msg.isNotBlank()) {
                    cur.copy(stepText = msg)
                } else {
                    cur
                }
            }
            onStatus(msg)
        }
        val feedback = FilteredVoiceFeedback(
            announceSteps = { store.loadConfig().announceSteps },
            speech = voice.speech,
            onUiMessage = wrappedUiStatus,
            speakAskUser = false,
            deferTerminalSpeech = true,
        )
        wrappedUiStatus("执行中：$displayGoal")
        val controller = LocalAgentController(
            store = store,
            config = config,
            frames = frameSource,
            observer = observer,
            actuator = actuator,
            feedback = feedback,
            httpClient = testVlmHttpClient ?: vlmHttpClient,
            stop = stop,
            onStepSnapshot = { steps, notebook ->
                sessionFlow.update { cur ->
                    if (cur.phase == CapsulePhase.RUNNING) {
                        cur.copy(
                            stepsCompleted = steps,
                            liveNotes = notebook.notes,
                            liveProgress = notebook.progress,
                        )
                    } else {
                        cur
                    }
                }
            },
            extraContext = { buildExtraContext(store, config.scopeMode) },
            runtimeLog = RuntimeLogSinkAdapter(runtimeLogStore(appContext, store)) { store.loadConfig() },
            toolbox = object : HarnessToolbox {
                override fun listApps(query: String): String =
                    if (config.scopeMode == AgentScopeMode.DAILY) {
                        InstalledAppResolver.listInstalledAppsFormatted(appContext, query)
                    } else {
                        "- 欧宝测试：${AgentPackages.TEST_APP}\n- 设置：${AgentPackages.SETTINGS}"
                    }

                override fun readScreen(): String = observer.readFullScreenText()

                override fun resolveElementCenter(target: String): Pair<Int, Int>? =
                    observer.findElementNormalizedCenter(target)

                override fun resolveTarget(target: String): TargetResolution =
                    observer.resolveTarget(target)

                override fun remember(key: String, value: String): String {
                    store.putMemory(key, value)
                    return "已记住用户偏好：$key=$value"
                }

                override fun resolveForegroundAppLabel(packageName: String): String =
                    InstalledAppResolver.resolveAppLabel(appContext, packageName)

                override fun currentTimeSummary(): String =
                    SimpleDateFormat("yyyy-MM-dd EEEE HH:mm", Locale.CHINA).format(Date())
            },
        )
        val result = controller.runGoalBlocking(
            goal = goal,
            displayGoal = displayGoal,
            source = source,
            wakeWord = wakeWord,
        )
        val deferredSpeech = feedback.takeDeferredTerminalSpeech()?.takeIf {
            it.isNotBlank() && !stop.isStopped()
        }
        val upcomingSpeech = when {
            result.status == LocalAgentRuntime.STATUS_ASK_USER && notifyVoiceFollowUp && !stop.isStopped() ->
                result.reply.ifBlank { "请确认下一步操作" }
            result.status != LocalAgentRuntime.STATUS_ASK_USER -> deferredSpeech
            else -> null
        }
        // 先完成聊天记录落盘通知与会话状态切换，再启动 TTS 语音播报
        onRecordPersistedBeforeSpeech(result, upcomingSpeech)
        if (deferredSpeech != null && !stop.isStopped()) {
            val spoken = voice.speech.speak(deferredSpeech)
            if (!spoken) {
                applySpeakingState(speaking = false, text = "")
            }
        }
        if (notifyVoiceFollowUp) {
            voice.onGoalFinished(goal, result)
            if (result.status == LocalAgentRuntime.STATUS_ASK_USER && !voice.speech.isSpeaking()) {
                applySpeakingState(speaking = false, text = "")
            }
        }
        return result
    }

    internal fun handleLinkTransition(origin: BleBridgeSession, state: String) {
        var shouldCancelVoice = false
        var scheduleFollowUpBackoff: Pair<Context, String>? = null
        synchronized(lock) {
            if (session !== origin) return
            when (state) {
                "disconnected", "reconnect_failed" -> {
                    shouldCancelVoice = true
                    lastFirmwareHidReady = false
                    lastFirmwareBleHidReady = false
                    updatePeripheral { disconnectedPeripheralSnapshot(it, state) }
                    if (state == "reconnect_failed" && !otaRunning.get()) {
                        val ctx = lastAppContext
                        val tok = connectedHidToken
                        if (ctx != null && tok.isNotBlank()) {
                            scheduleFollowUpBackoff = ctx to tok
                        }
                    }
                }
                "reconnected" -> {
                    cancelBackgroundReconnectLocked()
                    // 鉴权成功不等于 HID 报告面恢复：先发布显式“校验中”态，待 status/wake_list/ota_info
                    // 串行刷新落盘后再发布真实就绪位与清除告警，避免形成绿色假就绪窗口。
                    lastFirmwareHidReady = false
                    lastFirmwareBleHidReady = false
                    updatePeripheral { reconnectedPendingSnapshot(it) }
                    lastAppContext?.let { ctx ->
                        runCatching {
                            voiceRuntime?.syncVoiceSourceMode(
                                resolveVoiceSourceMode(LocalAgentStore(ctx, AndroidKeystoreSecretStore(ctx))),
                            )
                        }.onFailure { Log.w(TAG, "resync voice source mode failed: ${it.message}") }
                    }
                    scope.launch {
                        val refreshed = runCatching { buildConnectedPeripheralSnapshot(origin.client) }.getOrNull()
                        if (refreshed == null) return@launch
                        val applied = synchronized(lock) {
                            // 复核窗口内可能再次断链；只有会话仍是当前会话且链路仍在线时才允许回写，
                            // 否则旧连接的 status 会把 pending 态覆盖成 connected=true 的假绿。
                            if (!canApplyReconnectedRefresh(session === origin, origin.client.connected)) {
                                false
                            } else {
                                updatePeripheral { cur -> mergeRefreshedSnapshot(cur, refreshed) }
                                true
                            }
                        }
                        if (applied && shouldRetryConnectAfterRefresh(refreshed, otaRunning.get())) {
                            val ctx = lastAppContext
                            val tok = connectedHidToken
                            if (ctx != null && tok.isNotBlank()) {
                                connectPeripheral(ctx, tok)
                            }
                        }
                    }
                }
                else -> Unit
            }
            Unit
        }
        if (shouldCancelVoice) {
            voiceRuntime?.cancelAll()
        }
        scheduleFollowUpBackoff?.let { (ctx, tok) ->
            scheduleBackgroundReconnect(
                appContext = ctx,
                token = tok,
                attempt = 0,
                delayMs = BleAutoReconnectBackoff.delayForAttempt(0),
            )
        }
    }

    private fun bindConnectedSessionLocked(
        appContext: Context,
        newSession: BleBridgeSession,
        newTransport: BleGattTransport,
    ): PeripheralStatusSnapshot {
        session = newSession
        transport = newTransport
        return installControlStackLocked(
            appContext = appContext,
            client = newSession.client,
            identity = newTransport.peripheralIdentity(),
            kind = ControlTransport.BLE_GATT,
        )
    }

    /** 指针执行器、文字路由与状态快照共用一套装配，BLE 与有线仅传输不同。 */
    private fun installControlStackLocked(
        appContext: Context,
        client: BleHidClient,
        identity: com.obot.app.bridge.PeripheralIdentity?,
        kind: ControlTransport,
    ): PeripheralStatusSnapshot {
        // A real link replaces any test-injected client so `activeClient()` and
        // pointer traffic can never diverge from the installed transport.
        clientOverride = null
        registerInputDeviceMonitorLocked(appContext)
        val agentStore = LocalAgentStore(appContext, AndroidKeystoreSecretStore(appContext))
        ensureVoiceRuntime(appContext, agentStore)
        voiceRuntime?.syncVoiceSourceMode(resolveVoiceSourceMode(agentStore))
        val prefs = SharedPrefsBlePointerPreferenceStore(appContext)
        val deviceKey = SharedPrefsBlePointerPreferenceStore.currentDeviceKey(identity?.address)
        val executor = PointerExecutor(
            client = client,
            preferenceStore = prefs,
            deviceKey = deviceKey,
            bleAbsProbe = AndroidBleAbsProbe(),
            systemBleHidReadyProvider = ::isSystemBleHidMounted,
            screenSizeProvider = {
                val metrics = appContext.resources.displayMetrics
                metrics.widthPixels to metrics.heightPixels
            },
        )
        pointerExecutor = executor
        textRouter = buildStandaloneTextRouter(appContext, executor) {
            agentStore.loadConfig().riskGuardEnabled
        }

        val snapshot = buildConnectedPeripheralSnapshot(client, kind)
        return updatePeripheral {
            snapshot.copy(
                deviceAddress = identity?.address.orEmpty(),
                deviceName = identity?.name.orEmpty(),
                boardId = snapshot.boardId.ifBlank {
                    identity?.name?.takeIf { it.startsWith("AI Fei-") }.orEmpty()
                },
            )
        }
    }

    /** 刷新快照合并：新快照缺失的板号/设备名/地址保留当前会话已知值（同会话不倒退）。 */
    private fun mergeRefreshedSnapshot(
        cur: PeripheralStatusSnapshot,
        refreshed: PeripheralStatusSnapshot,
    ): PeripheralStatusSnapshot = refreshed.copy(
        boardId = refreshed.boardId.ifBlank {
            cur.boardId.ifBlank { cur.deviceName.takeIf { it.startsWith("AI Fei-") }.orEmpty() }
        },
        deviceName = refreshed.deviceName.ifBlank { cur.deviceName },
        deviceAddress = refreshed.deviceAddress.ifBlank { cur.deviceAddress },
    )

    internal fun buildConnectedPeripheralSnapshot(
        client: BleHidClient,
        kind: ControlTransport = ControlTransport.BLE_GATT,
    ): PeripheralStatusSnapshot {
        val statusResult = runCatching { client.statusInfo() }
        val status = statusResult.getOrNull()
        val catalogResult = runCatching { client.wakeList() }
        val (words, active, wakeError) = catalogResult.fold(
            onSuccess = { catalog ->
                if (catalog.words.isEmpty()) {
                    Triple(emptyList<String>(), "", "外设未烧录唤醒词模型（空词表）")
                } else {
                    val activeWord = catalog.active?.takeIf { it in catalog.words }.orEmpty()
                    Triple(catalog.words, activeWord, null)
                }
            },
            onFailure = { err ->
                Triple(emptyList(), "", "读取板载唤醒词失败：${err.message ?: err.javaClass.simpleName}")
            },
        )
        val statusError = statusResult.exceptionOrNull()?.let {
            "读取外设状态失败：${it.message ?: it.javaClass.simpleName}"
        }
        val otaInfo = runCatching { OtaProtocolParser.parseInfo(client.send("ota_info")) }.getOrNull()
        val rollbackWarning = if (otaInfo?.rollbackDetected == true) {
            "检测到最近一次升级已回滚（无效槽位：${otaInfo.lastInvalidSlot ?: "未知"}）"
        } else null
        lastFirmwareHidReady = status?.hidReady == true
        lastFirmwareBleHidReady = status?.bleHidReady == true
        val sysOk = status?.mode == HidMode.USB_ABS || isSystemBleHidMounted()
        val hidOk = lastFirmwareHidReady && sysOk
        val bleHidOk = lastFirmwareBleHidReady && sysOk
        val hidWarning = if (status != null && !hidOk) {
            "系统蓝牙输入通道未就绪，请在蓝牙设置中确认已开启「输入设备」"
        } else null
        return PeripheralStatusSnapshot(
            connected = true,
            hidReady = hidOk,
            bleHidReady = bleHidOk,
            linkSummary = if (hidOk) {
                "外设已连接（模式：${status?.mode?.name?.lowercase() ?: "unknown"}）"
            } else {
                "控制已连接 · 蓝牙输入未就绪"
            },
            mode = status?.mode ?: HidMode.UNKNOWN,
            wakeWords = words,
            activeWakeWord = active,
            wakeCatalogError = wakeError,
            micState = status?.micState ?: com.obot.app.bridge.HidMicState.UNKNOWN,
            lastError = statusError ?: hidWarning ?: wakeError ?: rollbackWarning,
            blePaired = status?.blePaired,
            pairingWindowOpen = status?.pairingWindowOpen,
            pairingWindowRemainingSec = status?.pairingWindowRemainingSec,
            fwVersion = otaInfo?.version.orEmpty(),
            otaSlot = otaInfo?.slot.orEmpty(),
            otaState = otaInfo?.state.orEmpty(),
            otaRollbackDetected = otaInfo?.rollbackDetected ?: false,
            otaLastInvalidSlot = otaInfo?.lastInvalidSlot,
            transport = status?.transport ?: kind,
            boardId = status?.boardId.orEmpty(),
        )
    }

    private fun releasePeripheral() {
        val activeClient = activeClient() ?: return
        val onMain = runCatching { Looper.myLooper() == Looper.getMainLooper() }.getOrDefault(false)
        val releaseAction = {
            runCatching { activeClient.emergencyStop() }
                .onFailure { Log.w(TAG, "emergencyStop failed: ${it.message}") }
        }
        if (onMain) {
            emergencyExecutor.execute { releaseAction() }
        } else {
            releaseAction()
        }
    }

    internal fun applyLiveStatusJson(rawJson: String) {
        val parsed = runCatching { HidProtocol.parseStatus(rawJson) }
            .onFailure { Log.w(TAG, "applyLiveStatusJson parse failed: ${it.message}; raw=${rawJson.take(160)}") }
            .getOrNull() ?: return
        updatePeripheral { cur ->
            if (!cur.connected) cur else {
                lastFirmwareHidReady = parsed.hidReady
                lastFirmwareBleHidReady = parsed.bleHidReady
                val sysOk = parsed.mode == HidMode.USB_ABS || isSystemBleHidMounted()
                val hidOk = parsed.hidReady && sysOk
                val bleHidOk = parsed.bleHidReady && sysOk
                val clearedErr = if (hidOk && cur.lastError?.contains("输入通道未就绪") == true) {
                    null
                } else if (!hidOk && cur.lastError == null) {
                    "系统蓝牙输入通道未就绪，请在蓝牙设置中确认已开启「输入设备」"
                } else {
                    cur.lastError
                }
                cur.copy(
                    hidReady = hidOk,
                    bleHidReady = bleHidOk,
                    mode = parsed.mode,
                    micState = parsed.micState,
                    linkSummary = if (hidOk) {
                        "外设已连接（模式：${parsed.mode.name.lowercase()}）"
                    } else {
                        "控制已连接 · 蓝牙输入未就绪"
                    },
                    blePaired = parsed.blePaired ?: cur.blePaired,
                    pairingWindowOpen = parsed.pairingWindowOpen ?: cur.pairingWindowOpen,
                    pairingWindowRemainingSec = parsed.pairingWindowRemainingSec ?: cur.pairingWindowRemainingSec,
                    transport = parsed.transport ?: cur.transport,
                    boardId = parsed.boardId.ifBlank { cur.boardId },
                    lastError = clearedErr,
                )
            }
        }
    }

    private fun isSystemBleHidMounted(): Boolean {
        hidInputMountedChecker?.let { return it() }
        return if (transport != null) BleHogpCoordinator.isPeripheralInputDeviceMounted() else true
    }

    internal fun refreshSystemHidReadiness() {
        updatePeripheral { cur ->
            if (!cur.connected || cur.mode == HidMode.USB_ABS) cur else {
                val sysOk = isSystemBleHidMounted()
                val hidOk = lastFirmwareHidReady && sysOk
                val bleOk = lastFirmwareBleHidReady && sysOk
                val err = if (hidOk && cur.lastError?.contains("输入通道未就绪") == true) null
                else if (!hidOk && cur.lastError == null) "系统蓝牙输入通道未就绪，请在蓝牙设置中确认已开启「输入设备」"
                else cur.lastError
                cur.copy(
                    hidReady = hidOk,
                    bleHidReady = bleOk,
                    linkSummary = if (hidOk) "外设已连接（模式：${cur.mode.name.lowercase()}）" else "控制已连接 · 蓝牙输入未就绪",
                    lastError = err,
                )
            }
        }
    }

    internal fun registerInputDeviceMonitorLocked(appContext: Context) {
        unregisterInputDeviceMonitorLocked()
        val im = runCatching { appContext.getSystemService(Context.INPUT_SERVICE) as? InputManager }.getOrNull() ?: return
        val l = object : InputManager.InputDeviceListener {
            override fun onInputDeviceAdded(id: Int) = refreshSystemHidReadiness()
            override fun onInputDeviceRemoved(id: Int) = refreshSystemHidReadiness()
            override fun onInputDeviceChanged(id: Int) = refreshSystemHidReadiness()
        }
        runCatching { im.registerInputDeviceListener(l, Handler(Looper.getMainLooper())); registeredInputManager = im; registeredInputListener = l }
    }

    private fun unregisterInputDeviceMonitorLocked() {
        val im = registeredInputManager; val l = registeredInputListener
        registeredInputManager = null; registeredInputListener = null
        if (im != null && l != null) runCatching { im.unregisterInputDeviceListener(l) }
    }

    private fun closeSessionLocked() {
        unregisterInputDeviceMonitorLocked()
        lastFirmwareHidReady = false
        lastFirmwareBleHidReady = false
        transport?.onAudioPacket = null
        transport?.onStatusJson = null
        transport?.onControlEvent = null
        session?.close()
        session = null
        transport = null
        clientOverride = null
        pointerExecutor = null
        textRouter = null
    }

    private fun updatePeripheral(
        transform: (PeripheralStatusSnapshot) -> PeripheralStatusSnapshot,
    ): PeripheralStatusSnapshot {
        peripheralFlow.update(transform)
        return peripheralFlow.value
    }
}

/** 断链/重连失败时立即撤销就绪位，避免旧 hidReady 在离线快照上继续生效。 */
internal fun disconnectedPeripheralSnapshot(
    current: PeripheralStatusSnapshot,
    state: String,
): PeripheralStatusSnapshot = current.copy(
    connected = false,
    hidReady = false,
    bleHidReady = false,
    // `transport` means "active control link": a dropped link must report none,
    // otherwise `/v1/peripheral` keeps advertising the stale wired/Bluetooth link.
    transport = ControlTransport.NONE,
    linkSummary = "外设已断开（$state）",
)

/** GATT 连接失败同样必须撤销旧 `transport`，否则未连接时仍会报 `ble_gatt`。 */
internal fun connectFailedPeripheralSnapshot(
    current: PeripheralStatusSnapshot,
    error: String,
): PeripheralStatusSnapshot = disconnectedPeripheralSnapshot(current, "connect_failed").copy(
    linkSummary = "未连接到外设",
    lastError = error,
)

/** 重连鉴权成功但 HID 报告面尚未复核前发布显式校验中态，禁止沿用断链前的绿色就绪。 */
internal fun reconnectedPendingSnapshot(
    current: PeripheralStatusSnapshot,
): PeripheralStatusSnapshot = current.copy(
    connected = true,
    hidReady = false,
    bleHidReady = false,
    linkSummary = "外设已自动重连，正在校验输入通道",
    lastError = "正在校验外设输入通道…",
)

/** 重连异步刷新只有在会话仍是当前会话且链路仍在线时才允许回写。 */
internal fun canApplyReconnectedRefresh(sessionMatches: Boolean, linkConnected: Boolean): Boolean =
    sessionMatches && linkConnected
