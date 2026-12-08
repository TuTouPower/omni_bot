package com.aiou.agent.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.InputType
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioGroup
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.aiou.agent.R
import com.aiou.agent.agent.AgentBackup
import com.aiou.agent.agent.AgentConfig
import com.aiou.agent.agent.AgentScopeMode
import com.aiou.agent.agent.AndroidKeystoreSecretStore
import com.aiou.agent.agent.ExecutionLimitMode
import com.aiou.agent.agent.LocalAgentStore
import com.aiou.agent.agent.PeripheralStatusSnapshot
import com.aiou.agent.agent.SecretStore
import com.aiou.agent.agent.StandaloneAgentHost
import com.aiou.agent.bridge.HidMode
import com.aiou.agent.executor.BlePointerPolicy
import com.aiou.agent.executor.BlePointerPreferenceStore
import com.aiou.agent.executor.SharedPrefsBlePointerPreferenceStore
import com.aiou.agent.net.ReceiverPairing
import com.aiou.agent.service.AiOuAccessibilityService
import com.aiou.agent.service.AutoRecoveryPreferences
import com.aiou.agent.service.SeamlessRecoveryCoordinator
import com.aiou.agent.service.StandbyMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.buffer
import okio.source

internal fun bindBlePointerPolicy(
    pointerGroup: RadioGroup,
    prefs: BlePointerPreferenceStore,
    deviceKey: String,
    onChanged: (BlePointerPolicy) -> Unit = {},
) {
    var current = prefs.loadPolicy()
    pointerGroup.check(
        when (current) {
            BlePointerPolicy.AUTO -> R.id.rbBlePointerAuto
            BlePointerPolicy.FORCE_ABS -> R.id.rbBlePointerAbs
            BlePointerPolicy.FORCE_REL -> R.id.rbBlePointerRel
        }
    )
    pointerGroup.setOnCheckedChangeListener { _, checkedId ->
        val selected = when (checkedId) {
            R.id.rbBlePointerAbs -> BlePointerPolicy.FORCE_ABS
            R.id.rbBlePointerRel -> BlePointerPolicy.FORCE_REL
            else -> BlePointerPolicy.AUTO
        }
        if (selected == current) return@setOnCheckedChangeListener
        current = selected
        prefs.savePolicy(selected)
        if (selected == BlePointerPolicy.AUTO) {
            prefs.clearDeviceProbe(deviceKey)
            prefs.clearAllDeviceProbes()
        }
        onChanged(selected)
    }
}

internal enum class SettingsSheetKind(val title: String) {
    ESP_CONN("ESP32 连接与配对"),
    POINTER_MODE("指针与触控策略"),
    OTA("固件无线升级（BLE OTA）"),
    MODEL_KEYS("模型与语音密钥"),
    EXECUTION_LIMIT("执行上限"),
    RUN_SCOPE("运行模式"),
    STANDBY_CHECKUP("后台待命与四项体检"),
    BACKUP("本机口令加密备份"),
    DEBUG("电脑画面共享与硬急停"),
}

class AgentSettingsActivity : AppCompatActivity() {
    private val store by lazy {
        val secrets = secretStoreFactory?.invoke(this) ?: AndroidKeystoreSecretStore(this)
        LocalAgentStore(this, secrets)
    }
    private val blePointerPrefs by lazy { SharedPrefsBlePointerPreferenceStore(this) }

    private var currentConfig: AgentConfig = AgentConfig()
    private var storeReadable = true
    private var historyCount: Int = 0
    private var pairing: ReceiverPairing? = null
    private var activeSheet: SettingsSheetKind? = null
    private var inWakeWordsSubpage = false
    private var ttsProbe: TtsHealthProbe? = null
    private var pendingConnectAction: (() -> Unit)? = null

    private val exportBackup = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        uri?.let { requestBackupPassphrase(it, restore = false) }
    }
    private val restoreBackup = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { requestBackupPassphrase(it, restore = true) }
    }
    private val pickOtaFirmware = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { importOtaFirmware(it) }
    }
    private val importDebugPairing = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { importMacPairingFile(it) }
    }
    private val bluetoothConnectPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingConnectAction
        pendingConnectAction = null
        if (granted) {
            action?.invoke()
        } else {
            findViewById<TextView>(R.id.tvConfigStatus)?.text = "请允许「附近设备」蓝牙权限以连接外设。"
        }
    }

    private fun hasBluetoothConnectPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    override fun onCreate(savedInstanceState: Bundle?) {
        val activeTheme = ThemePreferences.applySaved(this)
        super.onCreate(savedInstanceState)
        StandaloneAgentHost.ensureInitialized()
        setContentView(R.layout.activity_agent_settings)
        findViewById<View>(android.R.id.content).applyEdgeToEdgeInsets()

        ttsProbe = (MainActivity.ttsProbeFactory ?: { ctx, cb -> AndroidTtsHealthProbe(ctx, cb) })(
            this
        ) { renderGroupedSummary() }

        val focusSection = intent.getStringExtra(EXTRA_FOCUS_SECTION)

        val btnBack = findViewById<ImageButton>(R.id.btnSettingsBack)
        val btnWakeBack = findViewById<ImageButton>(R.id.btnWakeWordsBack)
        val btnThemeSystem = findViewById<TextView>(R.id.btnThemeSystem)
        val btnThemeLight = findViewById<TextView>(R.id.btnThemeLight)
        val btnThemeDark = findViewById<TextView>(R.id.btnThemeDark)
        val backdrop = findViewById<FrameLayout>(R.id.flSheetBackdrop)
        val btnCloseSheet = findViewById<Button>(R.id.btnCloseSheet)

        val asrBase = findViewById<EditText>(R.id.etAsrBase)
        val asrKey = findViewById<EditText>(R.id.etAsrKey)
        val asrModel = findViewById<EditText>(R.id.etAsrModel)
        val vlmBase = findViewById<EditText>(R.id.etVlmBase)
        val vlmKey = findViewById<EditText>(R.id.etVlmKey)
        val vlmModel = findViewById<EditText>(R.id.etVlmModel)
        val maxSteps = findViewById<EditText>(R.id.etMaxSteps)
        val captureShortSide = findViewById<EditText>(R.id.etCaptureShortSide)
        val limitModeGroup = findViewById<RadioGroup>(R.id.rgExecutionLimitMode)
        val limitMaxSteps = findViewById<EditText>(R.id.etLimitMaxSteps)
        val limitMaxMinutes = findViewById<EditText>(R.id.etLimitMaxMinutes)
        val saveLimitButton = findViewById<Button>(R.id.btnSaveExecutionLimit)
        val hidToken = findViewById<EditText>(R.id.etHidToken)
        val peripheralStatus = findViewById<TextView>(R.id.tvPeripheralStatus)
        val wakeSpinner = findViewById<Spinner>(R.id.spinnerWakeWord)
        val applyWakeButton = findViewById<Button>(R.id.btnApplyWakeWord)
        val unpairButton = findViewById<Button>(R.id.btnUnpairPeripheral)
        val otaFirmwareInfo = findViewById<TextView>(R.id.tvOtaFirmwareInfo)
        val otaPackageStatus = findViewById<TextView>(R.id.tvOtaPackageStatus)
        val selectOtaBtn = findViewById<Button>(R.id.btnSelectOtaFirmware)
        val startOtaBtn = findViewById<Button>(R.id.btnStartOta)
        val abortOtaBtn = findViewById<Button>(R.id.btnAbortOta)
        val otaProgressBar = findViewById<ProgressBar>(R.id.pbOtaProgress)
        val otaProgressText = findViewById<TextView>(R.id.tvOtaProgress)
        val pointerGroup = findViewById<RadioGroup>(R.id.rgBlePointerPolicy)
        val scopeGroup = findViewById<RadioGroup>(R.id.rgScopeMode)
        val announceStepsCheck = findViewById<CheckBox>(R.id.cbAnnounceSteps)
        val status = findViewById<TextView>(R.id.tvConfigStatus)
        val saveButton = findViewById<Button>(R.id.btnSaveConfig)

        SettingsUiBuilder.bindThemeSegment(this, activeTheme, btnThemeSystem, btnThemeLight, btnThemeDark)
        val onPickTheme: (ThemeMode) -> Unit = { chosen ->
            SettingsUiBuilder.bindThemeSegment(this, chosen, btnThemeSystem, btnThemeLight, btnThemeDark)
            ThemePreferences.saveAndApply(this, chosen)
        }
        btnThemeSystem.setOnClickListener { onPickTheme(ThemeMode.SYSTEM) }
        btnThemeLight.setOnClickListener { onPickTheme(ThemeMode.LIGHT) }
        btnThemeDark.setOnClickListener { onPickTheme(ThemeMode.DARK) }

        btnBack.setOnClickListener { finish() }
        btnWakeBack.setOnClickListener { closeWakeWordsSubpage() }
        backdrop.setOnClickListener { closeSheet() }
        btnCloseSheet.setOnClickListener { closeSheet() }

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    when {
                        activeSheet != null -> closeSheet()
                        inWakeWordsSubpage -> closeWakeWordsSubpage()
                        else -> {
                            isEnabled = false
                            onBackPressedDispatcher.onBackPressed()
                        }
                    }
                }
            }
        )

        val snapshotResult = runCatching { store.loadSnapshot() }
        if (snapshotResult.isFailure) {
            storeReadable = false
            saveButton.isEnabled = false
            currentConfig = AgentConfig()
            historyCount = 0
            pairing = null
        } else {
            val snap = snapshotResult.getOrThrow()
            storeReadable = true
            currentConfig = snap.config
            historyCount = snap.records.size
            pairing = runCatching { snap.pairing?.let(ReceiverPairing::fromJson) }.getOrNull()
        }

        asrBase.setText(currentConfig.asrBaseUrl)
        asrKey.setText(currentConfig.asrApiKey)
        asrModel.setText(currentConfig.asrModel)
        vlmBase.setText(currentConfig.vlmBaseUrl)
        vlmKey.setText(currentConfig.vlmApiKey)
        vlmModel.setText(currentConfig.vlmModel)
        maxSteps.setText(currentConfig.maxSteps.toString())
        captureShortSide.setText(currentConfig.captureMaxShortSide.toString())
        limitMaxSteps.setText(currentConfig.maxSteps.toString())
        limitMaxMinutes.setText((currentConfig.maxDurationSec / 60).coerceAtLeast(1).toString())
        limitModeGroup.check(
            when (currentConfig.executionLimitMode) {
                ExecutionLimitMode.STEPS -> R.id.rbLimitSteps
                ExecutionLimitMode.TIME -> R.id.rbLimitTime
                ExecutionLimitMode.BOTH -> R.id.rbLimitBoth
            }
        )
        hidToken.setText(currentConfig.hidToken)
        scopeGroup.check(
            when (currentConfig.scopeMode) {
                AgentScopeMode.DAILY -> R.id.rbScopeDaily
                AgentScopeMode.DEV_TEST -> R.id.rbScopeDevTest
            }
        )
        announceStepsCheck.isChecked = currentConfig.announceSteps

        scopeGroup.setOnCheckedChangeListener { _, checkedId ->
            val selectedScope = if (checkedId == R.id.rbScopeDevTest) {
                AgentScopeMode.DEV_TEST
            } else {
                AgentScopeMode.DAILY
            }
            if (selectedScope != currentConfig.scopeMode) {
                currentConfig = currentConfig.copy(scopeMode = selectedScope)
                persistQuickPreferenceIfValid(status)
                renderGroupedSummary()
            }
        }
        announceStepsCheck.setOnCheckedChangeListener { _, checked ->
            if (checked != currentConfig.announceSteps) {
                currentConfig = currentConfig.copy(announceSteps = checked)
                persistQuickPreferenceIfValid(status)
                renderGroupedSummary()
            }
        }

        val wakeWords = mutableListOf<String>()
        val wakeDisplayLabels = mutableListOf<String>()
        val wakeAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, wakeDisplayLabels).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        wakeSpinner.adapter = wakeAdapter

        fun renderPeripheralAndWake() {
            val snap = StandaloneAgentHost.peripheralState.value
            val desired = snap.activeWakeWord.takeIf { snap.connected }.orEmpty()
            peripheralStatus.text = buildString {
                append(snap.linkSummary)
                when {
                    snap.blePaired == true -> append(" ｜ 主人已绑定")
                    snap.blePaired == false && snap.pairingWindowOpen == true ->
                        append(" ｜ 配对窗开放中（剩余 ${snap.pairingWindowRemainingSec ?: 0} 秒）")
                    snap.blePaired == false && snap.pairingWindowOpen == false ->
                        append(" ｜ 未绑定且配对窗已关闭")
                }
                if (snap.connected && !snap.hidReady) {
                    append(" ｜ 系统蓝牙输入未就绪（请开启蓝牙输入设备或重连）")
                }
                when {
                    !snap.connected -> Unit
                    snap.wakeCatalogError != null -> append(" ｜ ").append(snap.wakeCatalogError)
                    desired.isNotBlank() -> append(" ｜ 当前唤醒词：").append(WakeWordLabels.displayName(desired))
                    snap.wakeWords.isEmpty() -> append(" ｜ 板载无可用唤醒词")
                }
            }
            if (wakeWords != snap.wakeWords) {
                wakeWords.clear()
                wakeWords.addAll(snap.wakeWords)
                wakeDisplayLabels.clear()
                wakeDisplayLabels.addAll(snap.wakeWords.map(WakeWordLabels::displayName))
                wakeAdapter.notifyDataSetChanged()
            }
            val selectedIndex = wakeWords.indexOf(desired).takeIf { it >= 0 } ?: 0
            if (wakeWords.isNotEmpty() && wakeSpinner.selectedItemPosition != selectedIndex) {
                wakeSpinner.setSelection(selectedIndex)
            }
            applyWakeButton.isEnabled = snap.connected && wakeWords.isNotEmpty()
            unpairButton.isEnabled = snap.connected
            otaFirmwareInfo.text = when {
                !snap.connected -> "当前固件：未连接外设"
                snap.fwVersion.isBlank() -> "当前固件：未知（外设未回报 OTA 信息）"
                else -> buildString {
                    append("当前固件：v").append(snap.fwVersion)
                    if (snap.otaSlot.isNotBlank()) append(" ｜ 分区 ").append(snap.otaSlot)
                    if (snap.otaState.isNotBlank()) append(" ｜ ").append(snap.otaState)
                    if (snap.otaRollbackDetected) {
                        append(" ｜ 已自动回滚（失败槽位：").append(snap.otaLastInvalidSlot ?: "未知").append("）")
                    }
                }
            }
            findViewById<TextView>(R.id.tvWakeWordsCount).text = "${snap.wakeWords.size} 个"
            SettingsUiBuilder.renderWakeWordsPage(
                context = this,
                listGroup = findViewById(R.id.llWakeWordsListGroup),
                connected = snap.connected,
                words = snap.wakeWords,
                activeWord = desired,
                catalogError = snap.wakeCatalogError,
                onSelectWord = { chosenWord -> applyBoardWakeWord(chosenWord, status, closeSubpageOnSuccess = true) },
                onOpenConnectSheet = {
                    closeWakeWordsSubpage()
                    openSheet(SettingsSheetKind.ESP_CONN)
                },
            )
            renderGroupedSummary()
        }

        fun renderOta() {
            val otaSnap = StandaloneAgentHost.otaState.value
            val peripheral = StandaloneAgentHost.peripheralState.value
            otaPackageStatus.text = otaSnap.selectedSummary
            selectOtaBtn.isEnabled = !otaSnap.active
            startOtaBtn.isEnabled = !otaSnap.active && otaSnap.selectedImage != null && peripheral.connected
            abortOtaBtn.isEnabled = otaSnap.active
            otaProgressBar.visibility = if (otaSnap.active || otaSnap.progressPercent > 0) View.VISIBLE else View.GONE
            otaProgressBar.progress = otaSnap.progressPercent
            otaProgressText.text = otaSnap.errorMessage?.let { "错误：$it" } ?: otaSnap.statusMessage
            renderGroupedSummary()
        }

        val deviceKey = SharedPrefsBlePointerPreferenceStore.currentDeviceKey(
            StandaloneAgentHost.activeTransport()?.peripheralIdentity()?.address
        )
        bindBlePointerPolicy(pointerGroup, blePointerPrefs, deviceKey) { selected ->
            status.text = "已切换鼠标指针模式：${pointerPolicyDisplayLabel(selected)}"
            renderGroupedSummary()
        }

        status.text = if (saveButton.isEnabled) {
            "设置、密钥、任务历史和偏好记忆在本机加密保存。"
        } else {
            "无法读取本机数据。可验证并恢复加密备份。"
        }

        findViewById<Button>(R.id.btnExportAgentBackup).setOnClickListener {
            exportBackup.launch("aiou-agent-backup.aiou")
        }
        findViewById<Button>(R.id.btnRestoreAgentBackup).setOnClickListener {
            restoreBackup.launch(arrayOf("*/*"))
        }

        fun doConnectPeripheral() {
            val token = hidToken.text.toString().trim()
            if (token.isNotEmpty() && token != currentConfig.hidToken) {
                currentConfig = currentConfig.copy(hidToken = token)
                persistQuickPreferenceIfValid(status)
            }
            status.text = "正在连接外设并读取板载唤醒词…"
            lifecycleScope.launch {
                val snap = withContext(Dispatchers.IO) {
                    StandaloneAgentHost.connectPeripheral(applicationContext, token)
                }
                status.text = snap.lastError ?: snap.linkSummary
            }
        }

        findViewById<Button>(R.id.btnOpenSystemBluetooth).setOnClickListener {
            val hint = ReadinessNavigator.launchWithFallback(
                this,
                ReadinessNavigator.buildBluetoothSettingsIntents(packageName),
                "请在系统蓝牙设置中确认已开启 AI Fei Bluetooth HID 的「输入设备」。",
            )
            if (hint != null) status.text = hint
        }

        findViewById<Button>(R.id.btnConnectPeripheral).setOnClickListener {
            if (!hasBluetoothConnectPermission()) {
                pendingConnectAction = ::doConnectPeripheral
                bluetoothConnectPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
            } else {
                doConnectPeripheral()
            }
        }

        unpairButton.setOnClickListener {
            if (!StandaloneAgentHost.peripheralState.value.connected) {
                status.text = "外设未连接"
                return@setOnClickListener
            }
            unpairButton.isEnabled = false
            status.text = "正在解除外设绑定并重开 3 分钟配对窗…"
            lifecycleScope.launch {
                val ok = withContext(Dispatchers.IO) {
                    StandaloneAgentHost.unpairPeripheral()
                }
                val snap = StandaloneAgentHost.peripheralState.value
                status.text = if (ok) {
                    "已解除绑定，请在新手机蓝牙中配对并重新连接外设。"
                } else {
                    unpairButton.isEnabled = snap.connected
                    snap.lastError ?: "解除外设绑定失败"
                }
            }
        }

        applyWakeButton.setOnClickListener {
            val selectedWord = wakeWords.getOrNull(wakeSpinner.selectedItemPosition).orEmpty()
            applyBoardWakeWord(selectedWord, status, closeSubpageOnSuccess = false)
        }

        bindOtaControls(
            hidToken = hidToken,
            otaProgressText = otaProgressText,
            status = status,
            selectOtaBtn = selectOtaBtn,
            startOtaBtn = startOtaBtn,
            abortOtaBtn = abortOtaBtn,
        )

        findViewById<View>(R.id.btnCopyVlmToAsr).setOnClickListener {
            val base = vlmBase.text.toString().trim()
            val key = vlmKey.text.toString()
            asrBase.setText(base)
            asrKey.setText(key)
            if (asrModel.text.isNullOrBlank()) {
                asrModel.requestFocus()
            }
            status.text = if (base.isNotEmpty() || key.isNotEmpty()) {
                "已复用视觉模型接口与密钥，请核对语音模型名后保存。"
            } else {
                "请先在上方填写视觉模型接口地址与 API Key。"
            }
        }

        saveButton.setOnClickListener {
            val steps = maxSteps.text.toString().toIntOrNull() ?: AgentConfig.DEFAULT_MAX_STEPS
            val shortSideText = captureShortSide.text.toString().trim()
            val shortSide = if (shortSideText.isEmpty()) {
                AgentConfig.DEFAULT_CAPTURE_SHORT_SIDE.also {
                    captureShortSide.setText(it.toString())
                }
            } else {
                shortSideText.toIntOrNull() ?: -1
            }
            val selectedScope = if (scopeGroup.checkedRadioButtonId == R.id.rbScopeDevTest) {
                AgentScopeMode.DEV_TEST
            } else {
                AgentScopeMode.DAILY
            }
            val updated = currentConfig.copy(
                asrBaseUrl = asrBase.text.toString(),
                asrApiKey = asrKey.text.toString(),
                asrModel = asrModel.text.toString(),
                vlmBaseUrl = vlmBase.text.toString(),
                vlmApiKey = vlmKey.text.toString(),
                vlmModel = vlmModel.text.toString(),
                hidToken = hidToken.text.toString().trim(),
                scopeMode = selectedScope,
                announceSteps = announceStepsCheck.isChecked,
                maxSteps = steps,
                captureMaxShortSide = shortSide,
            )
            val error = updated.validationError()
            if (error != null) {
                status.text = error
            } else {
                saveButton.isEnabled = false
                lifecycleScope.launch {
                    try {
                        withContext(Dispatchers.IO) { store.saveConfig(updated) }
                        currentConfig = updated
                        limitMaxSteps.setText(updated.maxSteps.toString())
                        status.text = "已保存到本机；重启后保持。"
                        renderGroupedSummary()
                        if (activeSheet == SettingsSheetKind.MODEL_KEYS) closeSheet()
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        status.text = "保存失败；请核对本机存储后重试。"
                    } finally {
                        saveButton.isEnabled = true
                    }
                }
            }
        }

        saveLimitButton.setOnClickListener {
            val chosenMode = when (limitModeGroup.checkedRadioButtonId) {
                R.id.rbLimitTime -> ExecutionLimitMode.TIME
                R.id.rbLimitBoth -> ExecutionLimitMode.BOTH
                else -> ExecutionLimitMode.STEPS
            }
            val parsedSteps = limitMaxSteps.text.toString().trim().toIntOrNull() ?: -1
            val parsedMinutes = limitMaxMinutes.text.toString().trim().toIntOrNull() ?: -1
            val parsedDurationSec = if (parsedMinutes > 0) parsedMinutes * 60 else -1
            val updated = currentConfig.copy(
                executionLimitMode = chosenMode,
                maxSteps = parsedSteps,
                maxDurationSec = parsedDurationSec,
            )
            val err = when {
                parsedSteps !in 1..AgentConfig.MAX_STEPS_LIMIT ->
                    "步数上限需在 1..${AgentConfig.MAX_STEPS_LIMIT}"
                parsedDurationSec !in AgentConfig.MIN_DURATION_SEC..AgentConfig.MAX_DURATION_SEC ->
                    "时间上限需在 1..${AgentConfig.MAX_DURATION_SEC / 60} 分钟"
                else -> null
            }
            if (err != null) {
                status.text = err
            } else {
                saveLimitButton.isEnabled = false
                lifecycleScope.launch {
                    try {
                        withContext(Dispatchers.IO) { store.saveConfig(updated) }
                        currentConfig = updated
                        maxSteps.setText(updated.maxSteps.toString())
                        status.text = "执行上限已保存。"
                        renderGroupedSummary()
                        if (activeSheet == SettingsSheetKind.EXECUTION_LIMIT) closeSheet()
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        status.text = "保存执行上限失败，请重试。"
                    } finally {
                        saveLimitButton.isEnabled = true
                    }
                }
            }
        }

        findViewById<Button>(R.id.btnSheetToggleStandby).setOnClickListener {
            val service = AiOuAccessibilityService.instance
            if (service == null) {
                ReadinessNavigator.launchWithFallback(
                    this,
                    ReadinessNavigator.buildAccessibilitySettingsIntents(packageName),
                    "请先在系统无障碍设置中开启欧宝画面采集。",
                )
                return@setOnClickListener
            }
            if (AiOuAccessibilityService.state.value.standbyMode == StandbyMode.STANDALONE) {
                AutoRecoveryPreferences.setAutoStandbyPreferred(applicationContext, false)
                StandaloneAgentHost.hardStop()
                service.stopSharing("已停止独立待命")
                status.text = "已停止后台独立待命"
            } else if (service.canShowControls()) {
                service.startStandaloneStandby()
                status.text = "已开启后台独立待命（空闲零截图）"
            } else {
                ReadinessNavigator.launchWithFallback(
                    this,
                    ReadinessNavigator.buildNotificationSettingsIntents(packageName),
                    "请先在通知设置中允许欧宝待命通知。",
                )
            }
            renderStandbyCheckupSheet()
            renderGroupedSummary()
        }

        findViewById<Button>(R.id.btnBatteryUnrestricted).setOnClickListener {
            val hint = ReadinessNavigator.launchWithFallback(
                this,
                SeamlessRecoveryCoordinator.buildBatteryExemptionIntents(packageName),
                "请在系统电池设置中将欧宝设为「无限制」，并在多任务界面锁定卡片。",
            )
            if (hint != null) status.text = hint
        }

        findViewById<Button>(R.id.btnDebugImportPairing).setOnClickListener {
            importDebugPairing.launch(arrayOf("*/*"))
        }
        findViewById<Button>(R.id.btnDebugMacShare).setOnClickListener {
            val service = AiOuAccessibilityService.instance
            val currentPairing = pairing
            when {
                AiOuAccessibilityService.state.value.standbyMode == StandbyMode.MAC_SHARE -> {
                    service?.stopSharing()
                    status.text = "已停止电脑调试共享"
                }
                service == null -> status.text = "请先开启系统无障碍画面采集服务"
                currentPairing == null -> status.text = "请先导入 Mac 接收端配对文件"
                !service.canShowControls() -> status.text = "请先允许系统通知权限"
                else -> {
                    service.startSharing(currentPairing)
                    status.text = "已开启电脑调试画面共享"
                }
            }
            renderDebugSheet()
            renderGroupedSummary()
        }

        findViewById<Button>(R.id.btnHardStop).setOnClickListener {
            val elapsed = StandaloneAgentHost.hardStop()
            status.text = "已下发急停并释放外设（${elapsed}ms）。"
            renderDebugSheet()
        }

        renderPeripheralAndWake()
        renderOta()

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    StandaloneAgentHost.peripheralState.collect {
                        renderPeripheralAndWake()
                        renderOta()
                    }
                }
                launch {
                    StandaloneAgentHost.otaState.collect { renderOta() }
                }
                launch {
                    AiOuAccessibilityService.state.collect {
                        renderGroupedSummary()
                        if (activeSheet == SettingsSheetKind.STANDBY_CHECKUP) renderStandbyCheckupSheet()
                        if (activeSheet == SettingsSheetKind.DEBUG) renderDebugSheet()
                    }
                }
                launch {
                    StandaloneAgentHost.recordVersion.collect {
                        if (storeReadable) {
                            historyCount = runCatching { store.loadRecords().size }.getOrDefault(historyCount)
                        }
                        renderGroupedSummary()
                    }
                }
            }
        }

        routeInitialFocusSection(focusSection, vlmBase, asrBase, hidToken)
    }

    override fun onResume() {
        super.onResume()
        if (storeReadable) {
            historyCount = runCatching { store.loadRecords().size }.getOrDefault(historyCount)
        }
        renderGroupedSummary()
        if (activeSheet == SettingsSheetKind.STANDBY_CHECKUP) {
            renderStandbyCheckupSheet()
        }
    }

    override fun onDestroy() {
        ttsProbe?.shutdown()
        ttsProbe = null
        super.onDestroy()
    }

    private fun applyBoardWakeWord(
        selectedWord: String,
        status: TextView,
        closeSubpageOnSuccess: Boolean,
    ) {
        if (!StandaloneAgentHost.peripheralState.value.connected) {
            status.text = "外设未连接"
            return
        }
        if (selectedWord.isBlank()) {
            status.text = "暂无可切换唤醒词"
            return
        }
        val label = WakeWordLabels.displayName(selectedWord)
        status.text = "正在切换板载唤醒词：$label…"
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                StandaloneAgentHost.selectWakeWord(selectedWord)
            }
            status.text = if (ok) "已切换板载唤醒词：$label" else "外设未连接或切换唤醒词失败"
            if (ok && closeSubpageOnSuccess && !isDestroyed) {
                closeWakeWordsSubpage()
            }
        }
    }

    private fun persistQuickPreferenceIfValid(status: TextView) {
        if (!storeReadable) return
        if (currentConfig.validationError() == null) {
            lifecycleScope.launch {
                runCatching { withContext(Dispatchers.IO) { store.saveConfig(currentConfig) } }
                    .onSuccess { status.text = "偏好已自动保存。" }
            }
        }
    }

    private fun renderGroupedSummary() {
        val peripheral = StandaloneAgentHost.peripheralState.value
        val ota = StandaloneAgentHost.otaState.value
        val serviceState = AiOuAccessibilityService.state.value
        val status = findViewById<TextView>(R.id.tvConfigStatus)

        val groupGuard = findViewById<LinearLayout>(R.id.llGroupGuard)
        val groupPeripheral = findViewById<LinearLayout>(R.id.llGroupPeripheral)
        val groupModel = findViewById<LinearLayout>(R.id.llGroupModel)
        val groupDataRows = findViewById<LinearLayout>(R.id.llGroupDataRows)
        val groupDebug = findViewById<LinearLayout>(R.id.llGroupDebug)
        groupGuard.removeAllViews()
        groupPeripheral.removeAllViews()
        groupModel.removeAllViews()
        groupDataRows.removeAllViews()
        groupDebug.removeAllViews()

        // 1. 运行守护分组
        val checkupInput = ReadinessCollector.collect(
            context = this,
            serviceState = serviceState,
            peripheral = peripheral,
            config = if (storeReadable) currentConfig else null,
            localDataError = if (storeReadable) null else "无法读取本机配置",
            ttsProbe = ttsProbe ?: DisabledTtsHealthProbe,
        )
        val report = ReadinessDiagnostics.evaluate(checkupInput)
        val guardValue: String
        val guardValueColorRes: Int
        val guardDotColorRes: Int?
        if (!report.allReady) {
            guardValue = "${report.abnormalCount} 项待处理"
            guardValueColorRes = R.color.amber_accent
            guardDotColorRes = if (serviceState.sharing) R.color.brand_emerald else R.color.amber_accent
        } else {
            val totalLights = report.lights.size
            when (serviceState.standbyMode) {
                StandbyMode.STANDALONE -> {
                    guardValue = "独立待命 · $totalLights/$totalLights 就绪"
                    guardValueColorRes = R.color.esp_online_fg
                    guardDotColorRes = R.color.brand_emerald
                }
                StandbyMode.MAC_SHARE -> {
                    guardValue = "调试共享 · $totalLights/$totalLights 就绪"
                    guardValueColorRes = R.color.standby_mac_fg
                    guardDotColorRes = R.color.cyan_accent
                }
                StandbyMode.NONE -> {
                    guardValue = "未开启 · $totalLights/$totalLights 就绪"
                    guardValueColorRes = R.color.text_muted
                    guardDotColorRes = null
                }
            }
        }
        SettingsUiBuilder.addChevronRow(
            context = this,
            group = groupGuard,
            tagValue = SettingsUiBuilder.TAG_ROW_STANDBY_CHECKUP,
            label = "后台待命与四项体检",
            valueText = guardValue,
            valueColorRes = guardValueColorRes,
            leadingDotColorRes = guardDotColorRes,
            addBottomDivider = false,
            onClick = { openSheet(SettingsSheetKind.STANDBY_CHECKUP) },
        )

        // 2. ESP32 外设分组
        val splitBrain = peripheral.connected && !peripheral.hidReady
        val connLabel = when {
            splitBrain -> "控制已连 · 输入未就绪"
            peripheral.connected && peripheral.mode == HidMode.USB_ABS -> "USB 直连"
            peripheral.connected && peripheral.mode == HidMode.BLE_ABS -> "蓝牙直触"
            peripheral.connected && peripheral.mode == HidMode.BLE_REL -> "蓝牙鼠标"
            peripheral.connected -> "已连接"
            else -> "未连接"
        }
        SettingsUiBuilder.addChevronRow(
            context = this,
            group = groupPeripheral,
            tagValue = SettingsUiBuilder.TAG_ROW_ESP_CONN,
            label = "连接状态",
            valueText = connLabel,
            leadingDotColorRes = when {
                splitBrain -> R.color.amber_accent
                peripheral.connected -> R.color.brand_emerald
                else -> R.color.danger_accent
            },
            onClick = { openSheet(SettingsSheetKind.ESP_CONN) },
        )

        val wakeLabel = when {
            !peripheral.connected -> "未连接"
            !peripheral.wakeCatalogError.isNullOrBlank() -> "读取异常"
            peripheral.activeWakeWord.isNotBlank() -> WakeWordLabels.displayName(peripheral.activeWakeWord)
            else -> "${peripheral.wakeWords.size} 个"
        }
        SettingsUiBuilder.addChevronRow(
            context = this,
            group = groupPeripheral,
            tagValue = SettingsUiBuilder.TAG_ROW_WAKE_WORD,
            label = "离线唤醒词",
            valueText = wakeLabel,
            onClick = { openWakeWordsSubpage() },
        )

        val pointerVal = if (peripheral.connected && peripheral.mode == HidMode.USB_ABS) {
            "USB 直点"
        } else {
            pointerPolicyDisplayLabel(blePointerPrefs.loadPolicy())
        }
        SettingsUiBuilder.addChevronRow(
            context = this,
            group = groupPeripheral,
            tagValue = SettingsUiBuilder.TAG_ROW_POINTER_MODE,
            label = "指针与触控策略",
            valueText = pointerVal,
            onClick = { openSheet(SettingsSheetKind.POINTER_MODE) },
        )

        val otaVal = when {
            ota.active -> "升级中 ${ota.progressPercent}%"
            peripheral.connected && peripheral.fwVersion.isNotBlank() -> "v${peripheral.fwVersion}"
            peripheral.connected -> "已连接"
            else -> "未连接"
        }
        val showOtaDot = peripheral.otaRollbackDetected || ota.selectedImage != null
        SettingsUiBuilder.addChevronRow(
            context = this,
            group = groupPeripheral,
            tagValue = SettingsUiBuilder.TAG_ROW_FIRMWARE_OTA,
            label = "固件更新",
            valueText = otaVal,
            trailingDotColorRes = if (showOtaDot) R.color.danger_accent else null,
            addBottomDivider = false,
            onClick = { openSheet(SettingsSheetKind.OTA) },
        )

        // 3. 模型与执行分组
        val vlmReady = currentConfig.vlmValidationError() == null
        val asrBase = currentConfig.asrBaseUrl.trim().lowercase()
        val asrUrlOk = asrBase.startsWith("http://") || asrBase.startsWith("https://")
        val asrReady = asrUrlOk && currentConfig.asrApiKey.isNotBlank() && currentConfig.asrModel.isNotBlank()
        val (keyLabel, keyColorRes) = when {
            !vlmReady -> "未配置" to R.color.amber_accent
            !asrReady -> "视觉已配 · 语音待配" to R.color.amber_accent
            else -> "已配置 · ${currentConfig.vlmModel}" to R.color.text_muted
        }
        SettingsUiBuilder.addChevronRow(
            context = this,
            group = groupModel,
            tagValue = SettingsUiBuilder.TAG_ROW_MODEL_KEYS,
            label = "模型与语音密钥",
            valueText = keyLabel,
            valueColorRes = keyColorRes,
            onClick = { openSheet(SettingsSheetKind.MODEL_KEYS) },
        )

        val limitMinutes = (currentConfig.maxDurationSec / 60).coerceAtLeast(1)
        val limitSummary = when (currentConfig.executionLimitMode) {
            ExecutionLimitMode.STEPS -> "按步数 · ${currentConfig.maxSteps} 步"
            ExecutionLimitMode.TIME -> "按时间 · $limitMinutes 分钟"
            ExecutionLimitMode.BOTH -> "${currentConfig.maxSteps} 步 / $limitMinutes 分钟"
        }
        SettingsUiBuilder.addChevronRow(
            context = this,
            group = groupModel,
            tagValue = SettingsUiBuilder.TAG_ROW_EXECUTION_LIMIT,
            label = "执行上限",
            valueText = limitSummary,
            onClick = { openSheet(SettingsSheetKind.EXECUTION_LIMIT) },
        )

        SettingsUiBuilder.addSwitchRow(
            context = this,
            group = groupModel,
            tagValue = SettingsUiBuilder.TAG_ROW_STEP_TTS,
            label = "步骤语音播报",
            checked = currentConfig.announceSteps,
            onToggle = {
                val checkBox = findViewById<CheckBox>(R.id.cbAnnounceSteps)
                checkBox.isChecked = !checkBox.isChecked
            },
        )

        val scopeLabel = if (currentConfig.scopeMode == AgentScopeMode.DAILY) {
            "日常全开放"
        } else {
            "仅测试靶场"
        }
        SettingsUiBuilder.addChevronRow(
            context = this,
            group = groupModel,
            tagValue = SettingsUiBuilder.TAG_ROW_RUN_SCOPE,
            label = "运行模式",
            valueText = scopeLabel,
            addBottomDivider = false,
            onClick = { openSheet(SettingsSheetKind.RUN_SCOPE) },
        )

        // 4. 外观与数据分组
        val historyLabel = if (historyCount > 0) "$historyCount 条" else "暂无记录"
        SettingsUiBuilder.addChevronRow(
            context = this,
            group = groupDataRows,
            tagValue = SettingsUiBuilder.TAG_ROW_CLEAR_HISTORY,
            label = "清空对话记录",
            valueText = historyLabel,
            onClick = { confirmAndClearHistory(status) },
        )

        SettingsUiBuilder.addChevronRow(
            context = this,
            group = groupDataRows,
            tagValue = SettingsUiBuilder.TAG_ROW_BACKUP,
            label = "加密备份与恢复",
            addBottomDivider = false,
            onClick = { openSheet(SettingsSheetKind.BACKUP) },
        )

        // 5. 开发调试分组
        val debugLabel = if (serviceState.standbyMode == StandbyMode.MAC_SHARE) "共享中" else ""
        SettingsUiBuilder.addChevronRow(
            context = this,
            group = groupDebug,
            tagValue = SettingsUiBuilder.TAG_ROW_DEBUG,
            label = "电脑画面共享与硬急停",
            valueText = debugLabel,
            leadingDotColorRes = if (serviceState.standbyMode == StandbyMode.MAC_SHARE) R.color.cyan_accent else null,
            addBottomDivider = false,
            onClick = { openSheet(SettingsSheetKind.DEBUG) },
        )
    }

    private fun confirmAndClearHistory(status: TextView) {
        if (!storeReadable) {
            status.text = "本机存储未就绪，请先恢复加密备份。"
            return
        }
        if (historyCount <= 0) {
            status.text = "当前暂无可清空的对话记录。"
            return
        }
        AlertDialog.Builder(this)
            .setTitle("清空对话记录")
            .setMessage("确定清空全部 $historyCount 条对话与任务记录吗？模型密钥、偏好记忆和外设绑定都会完整保留。")
            .setNegativeButton("取消", null)
            .setPositiveButton("清空") { _, _ ->
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) {
                        StandaloneAgentHost.clearTaskHistory(store)
                    }
                    historyCount = 0
                    status.text = "已清空对话记录（密钥与外设配置已保留）"
                    renderGroupedSummary()
                }
            }
            .show()
    }

    internal fun openWakeWordsSubpage() {
        closeSheet()
        inWakeWordsSubpage = true
        findViewById<View>(R.id.llSettingsMainView).visibility = View.GONE
        findViewById<View>(R.id.llWakeWordsView).visibility = View.VISIBLE
    }

    internal fun closeWakeWordsSubpage() {
        inWakeWordsSubpage = false
        findViewById<View>(R.id.llWakeWordsView).visibility = View.GONE
        findViewById<View>(R.id.llSettingsMainView).visibility = View.VISIBLE
    }

    internal fun openSheet(kind: SettingsSheetKind) {
        activeSheet = kind
        findViewById<TextView>(R.id.tvSheetTitle).text = kind.title
        val panels = mapOf(
            SettingsSheetKind.ESP_CONN to findViewById<View>(R.id.panelEspConn),
            SettingsSheetKind.POINTER_MODE to findViewById<View>(R.id.panelPointerMode),
            SettingsSheetKind.OTA to findViewById<View>(R.id.panelOta),
            SettingsSheetKind.MODEL_KEYS to findViewById<View>(R.id.panelModelKeys),
            SettingsSheetKind.EXECUTION_LIMIT to findViewById<View>(R.id.panelExecutionLimit),
            SettingsSheetKind.RUN_SCOPE to findViewById<View>(R.id.panelRunScope),
            SettingsSheetKind.STANDBY_CHECKUP to findViewById<View>(R.id.panelStandbyCheckup),
            SettingsSheetKind.BACKUP to findViewById<View>(R.id.panelBackup),
            SettingsSheetKind.DEBUG to findViewById<View>(R.id.panelDebug),
        )
        panels.forEach { (k, v) -> v.visibility = if (k == kind) View.VISIBLE else View.GONE }
        if (kind == SettingsSheetKind.STANDBY_CHECKUP) renderStandbyCheckupSheet()
        if (kind == SettingsSheetKind.DEBUG) renderDebugSheet()
        findViewById<View>(R.id.flSheetBackdrop).visibility = View.VISIBLE
    }

    internal fun closeSheet() {
        activeSheet = null
        findViewById<View>(R.id.flSheetBackdrop).visibility = View.GONE
    }

    private fun renderStandbyCheckupSheet() {
        val serviceState = AiOuAccessibilityService.state.value
        val toggleBtn = findViewById<Button>(R.id.btnSheetToggleStandby)
        toggleBtn.text = if (serviceState.standbyMode == StandbyMode.STANDALONE) {
            "停止后台独立待命"
        } else {
            "开启后台独立待命（闭眼休眠）"
        }
        val ignoringBattery = SeamlessRecoveryCoordinator.isIgnoringBatteryOptimizations(this)
        val keepAliveText = findViewById<TextView>(R.id.tvKeepAliveGuide)
        val batteryBtn = findViewById<Button>(R.id.btnBatteryUnrestricted)
        if (ignoringBattery) {
            keepAliveText.text = "电池已设为无限制；建议在系统多任务页下拉锁定欧宝卡片防清理"
            batteryBtn.text = "已无限制"
            batteryBtn.isEnabled = false
        } else {
            keepAliveText.text = "建议开启电池无限制，并在多任务页锁定欧宝卡片防杀后台"
            batteryBtn.text = "电池无限制"
            batteryBtn.isEnabled = true
        }
        val input = ReadinessCollector.collect(
            context = this,
            serviceState = serviceState,
            peripheral = StandaloneAgentHost.peripheralState.value,
            config = if (storeReadable) currentConfig else null,
            localDataError = if (storeReadable) null else "无法读取本机配置",
            ttsProbe = ttsProbe ?: DisabledTtsHealthProbe,
        )
        val report = ReadinessDiagnostics.evaluate(input)
        findViewById<TextView>(R.id.tvSheetCheckupSummary).text = report.overallSummary
        ReadinessRenderer.renderCheckupItems(
            context = this,
            container = findViewById(R.id.llSheetCheckupItems),
            items = report.items,
            highlightedItemId = report.items.firstOrNull { !it.ready }?.id,
            onFixClick = { item ->
                when (item.fixAction) {
                    QuickFixAction.OPEN_ACCESSIBILITY_SETTINGS,
                    QuickFixAction.SELF_HEAL_ACCESSIBILITY -> ReadinessNavigator.launchWithFallback(
                        this,
                        ReadinessNavigator.buildAccessibilitySettingsIntents(packageName),
                        "请在系统无障碍设置中开启欧宝画面采集。",
                    )
                    QuickFixAction.REQUEST_NOTIFICATION_PERMISSION,
                    QuickFixAction.OPEN_NOTIFICATION_SETTINGS -> ReadinessNavigator.launchWithFallback(
                        this,
                        ReadinessNavigator.buildNotificationSettingsIntents(packageName),
                        "请在系统设置中允许欧宝通知。",
                    )
                    QuickFixAction.OPEN_BLUETOOTH_SETTINGS,
                    QuickFixAction.REQUEST_BLUETOOTH_PERMISSION -> ReadinessNavigator.launchWithFallback(
                        this,
                        ReadinessNavigator.buildBluetoothSettingsIntents(packageName),
                        "请在系统蓝牙设置中配对 AI Fei 设备。",
                    )
                    QuickFixAction.RECONNECT_PERIPHERAL -> openSheet(SettingsSheetKind.ESP_CONN)
                    QuickFixAction.TEST_OFFLINE_TTS -> {
                        val statusView = findViewById<TextView>(R.id.tvConfigStatus)
                        statusView.text = "正在试播离线中文语音…"
                        ttsProbe?.speakTestPhrase(
                            text = "离线中文语音播报正常",
                            onDone = { statusView.text = "离线中文语音试播完成" },
                            onError = { err -> statusView.text = "离线语音试播失败：$err" },
                        )
                    }
                    QuickFixAction.OPEN_TTS_SETTINGS -> ReadinessNavigator.launchWithFallback(
                        this,
                        ReadinessNavigator.buildTtsSettingsIntents(packageName),
                        "请在系统设置中搜索「文字转语音」。",
                    )
                    QuickFixAction.OPEN_AGENT_SETTINGS -> openSheet(SettingsSheetKind.MODEL_KEYS)
                    QuickFixAction.RESTORE_BACKUP_IN_SETTINGS -> openSheet(SettingsSheetKind.BACKUP)
                    QuickFixAction.NONE -> Unit
                }
            },
        )
    }

    private fun renderDebugSheet() {
        val serviceState = AiOuAccessibilityService.state.value
        val peripheral = StandaloneAgentHost.peripheralState.value
        val receiverInfo = pairing?.url?.let { "${it.host}:${it.port}" } ?: "未导入"
        findViewById<TextView>(R.id.tvDebugRuntimeLog).text = buildString {
            appendLine("[A11Y] bound=${serviceState.connected} mode=${serviceState.standbyMode}")
            appendLine("[SHOT] on_demand_captures=${serviceState.onDemandCaptures}")
            appendLine("[ESP32] connected=${peripheral.connected} mode=${peripheral.mode}")
            append("[MAC_DBG] receiver=$receiverInfo")
        }
        val shareBtn = findViewById<Button>(R.id.btnDebugMacShare)
        shareBtn.isEnabled = serviceState.connected && pairing != null
        shareBtn.text = if (serviceState.standbyMode == StandbyMode.MAC_SHARE) {
            "停止共享画面"
        } else {
            "共享画面至电脑"
        }
    }

    private fun importMacPairingFile(uri: Uri) {
        val status = findViewById<TextView>(R.id.tvConfigStatus)
        lifecycleScope.launch {
            try {
                val parsed = withContext(Dispatchers.IO) {
                    val content = contentResolver.openInputStream(uri)?.source()?.buffer()?.use {
                        require(!it.request(8193))
                        it.readUtf8()
                    } ?: error("无法读取配对文件")
                    store.savePairing(content)
                }
                pairing = parsed
                status.text = "已导入电脑调试配对：${parsed.url.host}:${parsed.url.port}"
                renderDebugSheet()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                status.text = "无法导入，请选择有效的电脑接收端配对文件。"
            }
        }
    }

    private fun routeInitialFocusSection(
        focusSection: String?,
        vlmBase: EditText,
        asrBase: EditText,
        hidToken: EditText,
    ) {
        val (sheet, targetView) = when (focusSection) {
            ReadinessDiagnostics.SECTION_VLM -> SettingsSheetKind.MODEL_KEYS to vlmBase
            ReadinessDiagnostics.SECTION_ASR -> SettingsSheetKind.MODEL_KEYS to asrBase
            ReadinessDiagnostics.SECTION_PERIPHERAL -> SettingsSheetKind.ESP_CONN to hidToken
            ReadinessDiagnostics.SECTION_STANDBY -> SettingsSheetKind.STANDBY_CHECKUP to findViewById<Button>(R.id.btnSheetToggleStandby)
            ReadinessDiagnostics.SECTION_BACKUP -> SettingsSheetKind.BACKUP to findViewById<Button>(R.id.btnRestoreAgentBackup)
            ReadinessDiagnostics.SECTION_DEBUG -> SettingsSheetKind.DEBUG to findViewById<Button>(R.id.btnDebugMacShare)
            else -> return
        }
        openSheet(sheet)
        targetView.post {
            if (!isDestroyed) {
                if (!targetView.requestFocus()) targetView.requestFocusFromTouch()
                targetView.parent?.requestChildFocus(targetView, targetView)
            }
        }
    }

    private fun pointerPolicyDisplayLabel(policy: BlePointerPolicy): String = when (policy) {
        BlePointerPolicy.AUTO -> "自动优先直点"
        BlePointerPolicy.FORCE_ABS -> "蓝牙绝对触控"
        BlePointerPolicy.FORCE_REL -> "蓝牙相对鼠标回退"
    }

    private fun requestBackupPassphrase(uri: Uri, restore: Boolean) {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            isSaveEnabled = false
        }
        val status = findViewById<TextView>(R.id.tvConfigStatus)
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (restore) "验证并恢复备份" else "为备份设置独立口令")
            .setMessage(
                if (restore) {
                    "验证通过后将替换本机设置、密钥、任务历史和偏好记忆。"
                } else {
                    "请输入至少 12 个字符的口令。换机恢复需要此口令。"
                }
            )
            .setView(input)
            .setNegativeButton("取消", null)
            .setPositiveButton(if (restore) "恢复" else "导出", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val value = input.text
                if (value.length < AgentBackup.MIN_PASSPHRASE_LENGTH) {
                    input.error = "请输入至少 12 个字符的备份口令"
                    return@setOnClickListener
                }
                val passphrase = CharArray(value.length) { value[it] }
                value.clear()
                dialog.dismiss()
                lifecycleScope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            if (restore) {
                                store.restoreBackup(readBackup(uri), passphrase)
                            } else {
                                val backup = store.exportBackup(passphrase)
                                val stream = checkNotNull(contentResolver.openOutputStream(uri, "wt"))
                                stream.use { it.write(backup.toByteArray(Charsets.UTF_8)) }
                                store.verifyBackup(readBackup(uri), passphrase)
                            }
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        status.text = if (restore) "恢复失败。请核对文件和备份口令。" else "导出或回读验证失败。"
                        return@launch
                    } finally {
                        passphrase.fill('\u0000')
                    }
                    if (restore) {
                        val disconnected = runCatching {
                            StandaloneAgentHost.hardStop()
                            StandaloneAgentHost.disconnectPeripheral()
                        }
                        if (disconnected.isSuccess) {
                            recreate()
                        } else {
                            findViewById<Button>(R.id.btnSaveConfig).isEnabled = false
                            status.text = "已恢复备份；外设未能断开，请重新打开设置并连接。"
                        }
                    } else {
                        status.text = "加密备份已导出并通过回读验证。"
                        closeSheet()
                    }
                }
            }
        }
        dialog.setOnDismissListener { input.text.clear() }
        dialog.show()
    }

    private fun bindOtaControls(
        hidToken: EditText,
        otaProgressText: TextView,
        status: TextView,
        selectOtaBtn: Button,
        startOtaBtn: Button,
        abortOtaBtn: Button,
    ) {
        selectOtaBtn.setOnClickListener {
            pickOtaFirmware.launch(arrayOf("application/octet-stream", "*/*"))
        }

        startOtaBtn.setOnClickListener {
            val token = hidToken.text.toString().trim().ifEmpty {
                StandaloneAgentHost.activeHidToken()
            }
            if (token.isEmpty()) {
                val msg = "请先填写外设鉴权口令（HID Token）"
                otaProgressText.text = msg
                status.text = msg
                return@setOnClickListener
            }
            StandaloneAgentHost.startOtaUpgrade(applicationContext, token)
        }

        abortOtaBtn.setOnClickListener {
            StandaloneAgentHost.abortOtaUpgrade()
        }
    }

    internal fun importOtaFirmware(uri: Uri) {
        val displayName = resolveFileName(uri)
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                val opened = runCatching { contentResolver.openInputStream(uri) }
                val stream = opened.getOrNull()
                if (opened.isFailure || stream == null) {
                    val detail = opened.exceptionOrNull()?.message ?: "文件流不可用"
                    StandaloneAgentHost.reportOtaSelectionError("无法读取所选固件文件（$displayName：$detail）")
                } else {
                    stream.use { input ->
                        StandaloneAgentHost.selectOtaFirmware(displayName, input)
                    }
                }
            }
        }
    }

    private fun resolveFileName(uri: Uri): String {
        runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        }
        return uri.lastPathSegment ?: "firmware.bin"
    }

    private fun readBackup(uri: Uri): String {
        val stream = checkNotNull(contentResolver.openInputStream(uri))
        return stream.source().buffer().use {
            require(!it.request(AgentBackup.MAX_BYTES + 1)) { "备份文件超限" }
            it.readUtf8()
        }
    }

    companion object {
        internal const val EXTRA_FOCUS_SECTION = "aiou.extra.FOCUS_SECTION"
        internal var secretStoreFactory: ((Context) -> SecretStore)? = null
    }
}
