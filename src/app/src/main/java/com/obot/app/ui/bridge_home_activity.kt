package com.obot.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothManager
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.obot.app.R
import com.obot.app.agent.AgentConfig
import com.obot.app.agent.AndroidKeystoreSecretStore
import com.obot.app.agent.LocalAgentStore
import com.obot.app.agent.PeripheralStatusSnapshot
import com.obot.app.agent.SecretStore
import com.obot.app.agent.StandaloneAgentHost
import com.obot.app.api.OpenApiEndpoints
import com.obot.app.api.OpenApiServiceHost
import com.obot.app.bridge.BleDeviceDiscovery
import com.obot.app.bridge.ControlTransport
import com.obot.app.service.AccessibilitySelfHeal
import com.obot.app.service.AccessibilitySnapshot
import com.obot.app.service.ObotAccessibilityService
import com.obot.app.service.SelfHealAction
import com.obot.app.service.SelfHealDecision
import com.obot.app.service.SharingNotification
import com.google.android.material.switchmaterial.SwitchMaterial
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 未连外设时的蓝牙前置状态（t0179）：按「蓝牙开关 → 蓝牙权限 → 系统定位服务」
 * 优先级呈现，就绪后才展示扫码绑板/选板入口；已连外设恒为就绪。
 */
internal enum class BluetoothPreflightState {
    BLUETOOTH_OFF,
    PERMISSION_MISSING,
    LOCATION_SERVICES_OFF,
    READY,
}

internal fun bluetoothPreflightState(
    connected: Boolean,
    bluetoothEnabled: Boolean,
    missingPermissions: List<String>,
    locationServicesEnabled: Boolean,
): BluetoothPreflightState = when {
    connected -> BluetoothPreflightState.READY
    !bluetoothEnabled -> BluetoothPreflightState.BLUETOOTH_OFF
    missingPermissions.isNotEmpty() -> BluetoothPreflightState.PERMISSION_MISSING
    !locationServicesEnabled -> BluetoothPreflightState.LOCATION_SERVICES_OFF
    else -> BluetoothPreflightState.READY
}

/**
 * standalone 极简模式的一屏三步受控首屏：
 * ① 设备身份与局域网地址；② 无障碍/后台保活/外设三项就绪；③ 电脑控制开关、风险拦截提示与硬急停。
 * 不提供单聊对话流、端侧 VLM 配置或唤醒词入口，只做外部电脑 Agent 的执行端。
 */
class BridgeHomeActivity : AppCompatActivity() {
    private val store by lazy {
        val secrets = secretStoreFactory?.invoke(this) ?: AndroidKeystoreSecretStore(this)
        LocalAgentStore(this, secrets)
    }
    private val boardScanner = BoardBleScanner(this)
    private var pendingBondAddress: String? = null
    private var pendingPermissionAction: (() -> Unit)? = null
    /** render 同步开关状态时抑制监听，避免程序化回填再次触发保存。 */
    private var syncingControlSwitch = false

    private val bluetoothPermissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val action = pendingPermissionAction
        pendingPermissionAction = null
        if (results.values.all { it }) {
            action?.invoke()
        } else {
            val denied = results.filterValues { !it }.keys
            if (BlePermissions.permanentlyDenied(this, denied)) {
                setActionStatus(
                    "蓝牙权限已被永久拒绝：请在应用权限设置中授予「${BlePermissions.scanPermissionLabel()}」权限。",
                )
                val hint = ReadinessNavigator.launchWithFallback(
                    this,
                    ReadinessNavigator.buildBluetoothPermissionSettingsIntents(packageName),
                    "请在系统设置 → 应用 → 欧宝 中授予附近设备权限。",
                )
                if (hint != null) setActionStatus(hint)
            } else {
                setActionStatus(BlePermissions.deniedMessage("绑板或选板"))
            }
        }
    }

    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        setActionStatus(if (granted) "已允许通知：后台待命与急停入口可用。" else "通知被拒绝：后台保活提醒不可见。")
        render()
    }

    private val scanPairingQr = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val mac = result.data?.getStringExtra(QrScanActivity.EXTRA_MAC)
        if (result.resultCode == Activity.RESULT_OK && !mac.isNullOrBlank()) {
            startBoardBonding(mac)
        } else {
            val denied = result.data?.getStringExtra(QrScanActivity.EXTRA_REASON) ==
                QrScanActivity.REASON_NO_PERMISSION
            offerBoardCandidates(
                if (denied) "无相机权限，改为按信号强弱选择 AI Fei 设备" else "已取消扫码，改为按信号强弱选择 AI Fei 设备",
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_bridge_home)
        findViewById<View>(R.id.llBridgeHeaderBand).applyTopStatusBarInset()
        StandaloneAgentHost.ensureInitialized()
        StandaloneAgentHost.refreshBundledFirmware(applicationContext)

        // 极简面板设置入口始终可用，进入全量设置面。
        findViewById<Button>(R.id.btnBridgeSettings).apply {
            setOnClickListener { startActivity(Intent(context, AgentSettingsActivity::class.java)) }
        }

        findViewById<Button>(R.id.btnBridgeSaveIdentity).setOnClickListener { saveIdentity() }
        findViewById<Button>(R.id.btnBridgeAccessibilityAction).setOnClickListener { fixAccessibility() }
        findViewById<Button>(R.id.btnBridgeBatteryAction).setOnClickListener { requestBatteryWhitelist() }
        findViewById<Button>(R.id.btnBridgeNotificationAction).setOnClickListener { requestNotificationPermission() }
        findViewById<Button>(R.id.btnBridgeScanBoard).setOnClickListener { launchPairingQrScan() }
        findViewById<Button>(R.id.btnBridgePickBoard).setOnClickListener { offerBoardCandidates() }
        findViewById<Button>(R.id.btnBridgeFirmwareUpgrade).setOnClickListener { upgradeBundledFirmware() }
        findViewById<Button>(R.id.btnBridgeNotificationAccess).setOnClickListener {
            runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        }
        findViewById<SwitchMaterial>(R.id.swBridgeComputerControl).setOnCheckedChangeListener { _, checked ->
            if (!syncingControlSwitch) applyComputerControl(checked)
        }
        findViewById<Button>(R.id.btnBridgeHardStop).setOnClickListener {
            val elapsed = runCatching { StandaloneAgentHost.hardStop() }.getOrDefault(0L)
            setActionStatus("已硬急停：取消在途模型请求并释放外设（${elapsed} ms）。")
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { ObotAccessibilityService.state.collect { render() } }
                launch { StandaloneAgentHost.peripheralState.collect { render() } }
            }
        }
        render()
    }

    /**
     * 深色顶栏只吃状态栏高度 inset（防标题被状态栏遮挡）：不含 IME/底部，
     * 避免键盘弹起时顶栏底部多出深色空带。
     */
    private fun View.applyTopStatusBarInset() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        val initialTop = paddingTop
        setOnApplyWindowInsetsListener { view, insets ->
            val top = insets.getInsets(android.view.WindowInsets.Type.statusBars()).top
            view.setPadding(paddingLeft, initialTop + top, paddingRight, paddingBottom)
            insets
        }
    }

    override fun onResume() {
        super.onResume()
        pendingBondAddress?.let { address ->
            if (runCatching { AndroidBluetoothBonder().isBonded(address) }.getOrDefault(false)) {
                pendingBondAddress = null
                connectBoard(address)
            }
        }
        render()
    }

    override fun onDestroy() {
        boardScanner.stop()
        super.onDestroy()
    }

    private fun readConfig(): AgentConfig = runCatching { store.deviceConfig() }.getOrDefault(AgentConfig())

    private fun render() {
        val config = readConfig()
        val name = findViewById<EditText>(R.id.etBridgeDeviceName)
        if (!name.hasFocus()) name.setText(config.deviceName)
        findViewById<TextView>(R.id.tvBridgeLanUrl).text = OpenApiEndpoints.display(config.apiPort)
        findViewById<TextView>(R.id.tvBridgeLanState).text = if (config.apiEnabled) {
            "电脑控制已开启：局域网内无需口令，可直接访问 /v1/health"
        } else {
            "电脑控制未开启：打开下方开关后开始监听并广播 _obot._tcp"
        }
        val control = findViewById<SwitchMaterial>(R.id.swBridgeComputerControl)
        if (control.isChecked != config.apiEnabled) {
            syncingControlSwitch = true
            control.isChecked = config.apiEnabled
            syncingControlSwitch = false
        }

        renderReadiness(config)
    }

    private fun renderReadiness(config: AgentConfig) {
        val snapshot = accessibilitySnapshotProvider(this)
        val component = AccessibilitySelfHeal.componentName(this)
        val decision = selfHealDecision(snapshot, component)
        val registered = AccessibilitySelfHeal.isRegistered(snapshot.enabledServices, component)
        val accessibility = findViewById<TextView>(R.id.tvBridgeAccessibilityStatus)
        val accessibilityAction = findViewById<Button>(R.id.btnBridgeAccessibilityAction)
        when {
            snapshot.serviceBound -> {
                accessibility.text = "已开启并绑定，取屏待命可用"
                accessibilityAction.text = "已开启"
                accessibilityAction.isEnabled = false
            }
            decision.action == SelfHealAction.REBIND -> {
                accessibility.text = "已登记但未绑定：可一键自愈重绑"
                accessibilityAction.text = "一键自愈"
                accessibilityAction.isEnabled = true
            }
            registered -> {
                accessibility.text = "已登记但未绑定：请在系统设置中关闭再开启一次"
                accessibilityAction.text = "去系统设置重开一次"
                accessibilityAction.isEnabled = true
            }
            else -> {
                accessibility.text = "未开启：系统设置 → 辅助功能/无障碍 → 欧宝"
                accessibilityAction.text = "去开启"
                accessibilityAction.isEnabled = true
            }
        }

        val power = getSystemService(PowerManager::class.java)
        val ignoringBattery = runCatching {
            power?.isIgnoringBatteryOptimizations(packageName) == true
        }.getOrDefault(false)
        val notifications = runCatching { SharingNotification(this).isEnabled() }.getOrDefault(false)
        findViewById<TextView>(R.id.tvBridgeKeepAliveStatus).text = buildString {
            append(if (ignoringBattery) "电池优化：已加入白名单" else "电池优化：未加入白名单")
            append(" ｜ ")
            append(if (notifications) "通知：已允许" else "通知：未允许")
        }
        findViewById<Button>(R.id.btnBridgeBatteryAction).isEnabled = !ignoringBattery
        findViewById<Button>(R.id.btnBridgeNotificationAction).isEnabled = !notifications

        val peripheral = StandaloneAgentHost.peripheralState.value
        val preflight = renderBluetoothPreflight(peripheral)
        findViewById<View>(R.id.rowBridgePairingActions).visibility =
            if (!peripheral.connected && preflight == BluetoothPreflightState.READY) View.VISIBLE else View.GONE
        findViewById<View>(R.id.btnBridgeFirmwareUpgrade).visibility =
            if (peripheral.connected) View.VISIBLE else View.GONE

        findViewById<TextView>(R.id.tvBridgeRiskGuardStatus).text = if (config.riskGuardEnabled) {
            "风险拦截已开启（risk_guard_enabled=true）：密码框、支付与高风险节点会停手交接。"
        } else {
            "风险拦截已关闭（risk_guard_enabled=false）：仅保留锁屏禁触控底线。"
        }

        val (grantedPermissions, totalPermissions) =
            PermissionCenterUi.buildRows(this, findViewById(R.id.llBridgePermissions))
        findViewById<TextView>(R.id.tvBridgePermissionSummary).text =
            "已授予 $grantedPermissions/$totalPermissions 项可选权限；未授予不影响取屏与外设执行。"
    }

    private fun renderBluetoothPreflight(peripheral: PeripheralStatusSnapshot): BluetoothPreflightState {
        val connected = peripheral.connected
        val bluetoothEnabled = runCatching {
            getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true
        }.getOrDefault(false)
        val preflight = bluetoothPreflightState(
            connected = connected,
            bluetoothEnabled = bluetoothEnabled,
            missingPermissions = BlePermissions.missing(this, BlePermissions.bonding()),
            locationServicesEnabled = locationServicesEnabledProvider(this),
        )
        val peripheralStatus = findViewById<TextView>(R.id.tvBridgePeripheralStatus)
        val bluetoothAction = findViewById<Button>(R.id.btnBridgeBluetoothAction)
        when {
            connected -> {
                peripheralStatus.text = peripheralSummary(peripheral)
                bluetoothAction.visibility = View.GONE
            }
            preflight == BluetoothPreflightState.BLUETOOTH_OFF -> {
                peripheralStatus.text = "手机蓝牙未开启：请先开启蓝牙，开启后可扫码绑板或按信号强弱选择 AI Fei 设备"
                bluetoothAction.apply {
                    visibility = View.VISIBLE
                    text = "去开启蓝牙"
                    setOnClickListener {
                        ReadinessNavigator.launchWithFallback(
                            this@BridgeHomeActivity,
                            ReadinessNavigator.buildBluetoothSettingsIntents(packageName),
                            "无法直达蓝牙设置，已打开系统设置，请开启蓝牙后返回选板。",
                        )
                    }
                }
            }
            preflight == BluetoothPreflightState.PERMISSION_MISSING -> {
                peripheralStatus.text =
                    "缺蓝牙权限：请先授权「${BlePermissions.scanPermissionLabel()}」权限，未授权无法扫描选板"
                bluetoothAction.apply {
                    visibility = View.VISIBLE
                    text = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) "授权附近设备" else "授权精确定位"
                    setOnClickListener {
                        withBluetoothPermission(BlePermissions.bonding()) { render() }
                    }
                }
            }
            preflight == BluetoothPreflightState.LOCATION_SERVICES_OFF -> {
                peripheralStatus.text = "系统定位服务未开启：Android 11 蓝牙扫描需要开启定位服务后才能选板"
                bluetoothAction.apply {
                    visibility = View.VISIBLE
                    text = "去开启定位"
                    setOnClickListener {
                        ReadinessNavigator.launchWithFallback(
                            this@BridgeHomeActivity,
                            ReadinessNavigator.buildLocationSettingsIntents(packageName),
                            "无法直达定位设置，已打开应用或系统设置，请开启系统定位服务。",
                        )
                    }
                }
            }
            else -> {
                peripheralStatus.text = peripheralSummary(peripheral)
                bluetoothAction.visibility = View.GONE
            }
        }
        return preflight
    }

    private fun peripheralSummary(snapshot: PeripheralStatusSnapshot): String = when {
        !snapshot.connected -> {
            val bondedBoard = snapshot.boardId.ifBlank {
                runCatching {
                    com.obot.app.agent.resolveBondedBoardId(
                        snapshot,
                        com.obot.app.bridge.BleDeviceDiscovery(this).bondedCandidates(),
                    )
                }.getOrDefault("")
            }
            if (bondedBoard.isNotBlank()) {
                "未连接：已绑板 $bondedBoard，可扫码绑板或按信号强弱选择 AI Fei 设备"
            } else {
                "未连接：可扫码绑板或按信号强弱选择 AI Fei 设备"
            }
        }
        snapshot.transport == ControlTransport.USB_CDC ->
            "USB 有线直连 · ${snapshot.boardId.ifBlank { snapshot.linkSummary }}"
        snapshot.transport == ControlTransport.BLE_GATT -> {
            val name = snapshot.boardId.ifBlank { snapshot.deviceName }.ifBlank { snapshot.linkSummary }
            val tail = name.split('-').lastOrNull()?.takeIf { it.length in 2..12 } ?: name
            "蓝牙已连接 · ${tail} · 板广播名 $name"
        }
        else -> "已连接 · ${snapshot.boardId.ifBlank { snapshot.linkSummary }}"
    }

    private fun saveIdentity() {
        val name = findViewById<EditText>(R.id.etBridgeDeviceName).text.toString().trim()
        if (name.isEmpty()) {
            setActionStatus("设备名称不能为空。")
            return
        }
        if (name.length > AgentConfig.MAX_DEVICE_NAME_CHARS) {
            setActionStatus("设备名称不得超过 ${AgentConfig.MAX_DEVICE_NAME_CHARS} 个字符。")
            return
        }
        val updated = store.updateConfig { latest ->
            latest.withDeviceName(name)
        }
        if (updated == null) {
            setActionStatus("保存设备身份失败，请重试。")
            return
        }
        OpenApiServiceHost.refreshDiscovery(store)
        setActionStatus("已保存设备身份，mDNS 广播已刷新。")
        render()
    }

    private fun applyComputerControl(enabled: Boolean) {
        val updated = store.updateConfig { it.copy(apiEnabled = enabled) }
        if (updated == null) {
            setActionStatus("保存电脑控制开关失败，请重试。")
            render()
            return
        }
        if (enabled) {
            val running = runCatching { OpenApiServiceHost.sync(this, store) }.getOrDefault(false)
            setActionStatus(
                if (running) {
                    "已开启：${OpenApiEndpoints.display(updated.apiPort)} · 局域网内无需口令"
                } else {
                    "已保存开启状态；无障碍服务就绪后开始监听并广播。"
                },
            )
        } else {
            runCatching { OpenApiServiceHost.stop() }
            setActionStatus("已关闭：端口停止监听并注销 mDNS 广播。")
        }
        render()
    }

    private fun fixAccessibility() {
        val snapshot = accessibilitySnapshotProvider(this)
        if (snapshot.serviceBound) {
            setActionStatus("无障碍服务已绑定")
            return
        }
        val component = AccessibilitySelfHeal.componentName(this)
        val decision = selfHealDecision(snapshot, component)
        if (decision.action == SelfHealAction.REBIND) {
            val result = runCatching { AccessibilitySelfHeal.applyRebind(this, component) }
            if (result.isSuccess) {
                setActionStatus("已刷新无障碍启用列表并触发重绑，等待系统重新连接…")
                return
            }
        }
        ReadinessNavigator.launchWithFallback(
            this,
            ReadinessNavigator.buildAccessibilitySettingsIntents(packageName),
            "无法直达无障碍页面，已打开系统设置。",
        )
        setActionStatus(decision.reason)
    }

    private fun requestBatteryWhitelist() {
        val direct = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:$packageName"),
        )
        val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        val launched = runCatching { startActivity(direct) }.isSuccess ||
            runCatching { startActivity(fallback) }.isSuccess
        setActionStatus(
            if (launched) "已打开电池优化设置：请允许欧宝后台待命。" else "无法打开电池优化设置，请手动在系统设置中允许。",
        )
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            ReadinessNavigator.launchWithFallback(
                this,
                ReadinessNavigator.buildNotificationSettingsIntents(packageName),
                "已打开通知设置。",
            )
            return
        }
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            setActionStatus("通知已允许。")
            render()
            return
        }
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun launchPairingQrScan() {
        withBluetoothPermission(BlePermissions.connect()) {
            setActionStatus("打开相机扫码…")
            scanPairingQr.launch(Intent(this, QrScanActivity::class.java))
        }
    }

    @SuppressLint("MissingPermission")
    private fun bondedBoardCandidates(): List<BoardCandidate> = runCatching {
        BoardCandidates.bondedCandidates(
            BleDeviceDiscovery(this).bondedCandidates().map { device -> device.name to device.address },
        )
    }.getOrDefault(emptyList())

    private fun offerBoardCandidates(hint: String = "正在扫描附近的 AI Fei 设备…") {
        withBluetoothPermission(BlePermissions.bonding()) {
            setActionStatus(hint)
            boardScanner.scan(
                onFailure = { failure -> if (!isDestroyed) setActionStatus(failure.userMessage()) },
            ) { candidates ->
                if (isDestroyed) return@scan
                val merged = BoardCandidates.merge(candidates, bondedBoardCandidates())
                if (merged.isEmpty()) {
                    setActionStatus("未发现 AI Fei 设备：请让设备通电并保持配对窗开启后重试。")
                    return@scan
                }
                val labels = merged.map { candidate ->
                    if (candidate.rssi == BoardCandidates.BONDED_RSSI) {
                        "${candidate.name}（已配对）"
                    } else {
                        "${candidate.name}（信号 ${candidate.rssi} dBm）"
                    }
                }.toTypedArray()
                AlertDialog.Builder(this)
                    .setTitle("选择要连接的设备")
                    .setItems(labels) { _, index -> startBoardBonding(merged[index].address) }
                    .setNegativeButton("取消", null)
                    .show()
            }
        }
    }

    private fun withBluetoothPermission(
        permissions: List<String>,
        action: () -> Unit,
    ) {
        val missing = BlePermissions.missing(this, permissions)
        if (missing.isEmpty()) {
            action()
            return
        }
        pendingPermissionAction = action
        bluetoothPermissions.launch(missing.toTypedArray())
    }

    private fun startBoardBonding(address: String) {
        pendingBondAddress = PairingQrPayload.normalize(address)
        val started = runCatching {
            BoardPairingController(
                bonder = AndroidBluetoothBonder(),
                connect = { mac -> connectBoard(mac) },
            ).pair(address)
        }.getOrDefault(PairingStart.INVALID)
        if (started == PairingStart.INVALID) pendingBondAddress = null
        setActionStatus(
            when (started) {
                PairingStart.INVALID -> "无法识别设备地址：请重新扫码或选择列表中的 AI Fei 设备。"
                PairingStart.BONDING -> "已拉起系统蓝牙配对弹窗，完成配对后自动连接。"
                PairingStart.CONNECTING -> "设备已配对，正在建立控制通道…"
            },
        )
    }

    private fun connectBoard(address: String) {
        val config = readConfig()
        setActionStatus("正在连接 $address …")
        lifecycleScope.launch {
            val snapshot = withContext(Dispatchers.IO) {
                StandaloneAgentHost.connectPeripheral(this@BridgeHomeActivity, config.hidToken, address)
            }
            setActionStatus(
                if (snapshot.connected) "已连接：${snapshot.linkSummary}" else "连接失败：${snapshot.lastError ?: "请重试"}",
            )
            render()
        }
    }

    private fun upgradeBundledFirmware() {
        val config = readConfig()
        val started = runCatching { StandaloneAgentHost.startBundledOtaUpgrade(this, config.hidToken) }
            .getOrDefault(false)
        setActionStatus(
            if (started) "已开始内置固件蓝牙升级，请保持外设通电与蓝牙连接。" else "无法开始升级：请先通过蓝牙连接外设。",
        )
    }

    private fun selfHealDecision(snapshot: AccessibilitySnapshot, component: String): SelfHealDecision =
        selfHealDecisionProvider?.invoke(snapshot, component)
            ?: AccessibilitySelfHeal.decide(snapshot, component)

    private fun setActionStatus(text: String) {
        findViewById<TextView>(R.id.tvBridgeActionStatus).text = text
    }

    companion object {
        /** JVM/Robolectric 测试接缝；生产默认读无障碍服务单例与系统安全设置。 */
        internal var secretStoreFactory: ((Context) -> SecretStore)? = null
        internal var accessibilitySnapshotProvider: (Context) -> AccessibilitySnapshot = { context ->
            AccessibilitySelfHeal.snapshot(
                context,
                Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                ),
            )
        }
        internal var selfHealDecisionProvider: ((AccessibilitySnapshot, String) -> SelfHealDecision)? = null

        /** JVM/Robolectric 测试接缝：定位服务开关在 API 31+ 恒真，UI 用例以此驱动未开分支。 */
        internal var locationServicesEnabledProvider: (Context) -> Boolean = { context ->
            BlePermissions.locationServicesEnabled(context)
        }

        internal fun clearTestOverrides() {
            secretStoreFactory = null
            accessibilitySnapshotProvider = { context ->
                AccessibilitySelfHeal.snapshot(
                    context,
                    Settings.Secure.getString(
                        context.contentResolver,
                        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                    ),
                )
            }
            selfHealDecisionProvider = null
            locationServicesEnabledProvider = { context ->
                BlePermissions.locationServicesEnabled(context)
            }
        }
    }
}
