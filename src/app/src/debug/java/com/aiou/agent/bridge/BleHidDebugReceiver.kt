package com.aiou.agent.bridge

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import com.aiou.agent.agent.AgentAction
import com.aiou.agent.agent.AgentFeedback
import com.aiou.agent.agent.AgentFrame
import com.aiou.agent.agent.AgentPackages
import com.aiou.agent.agent.AgentRunConfig
import com.aiou.agent.agent.AgentScopeMode
import com.aiou.agent.agent.AgentStopHub
import com.aiou.agent.agent.AndroidKeystoreSecretStore
import com.aiou.agent.agent.Decider
import com.aiou.agent.agent.Decision
import com.aiou.agent.agent.LocalAgentRuntime
import com.aiou.agent.agent.LocalAgentStore
import com.aiou.agent.agent.ObservationView
import com.aiou.agent.agent.PeripheralActuator
import com.aiou.agent.agent.StandaloneAgentHost
import com.aiou.agent.agent.launchAllowedTarget
import com.aiou.agent.bridge.BleHogpCoordinator
import com.aiou.agent.voice.OfflineTtsEngine
import com.aiou.agent.voice.SpeechCoordinator
import com.aiou.agent.voice.VoiceFeedback
import com.aiou.agent.executor.AndroidBleAbsProbe
import com.aiou.agent.executor.PointerExecutor
import com.aiou.agent.executor.SharedPrefsBlePointerPreferenceStore
import com.aiou.agent.input.AccessibilityKeypadLocator
import com.aiou.agent.input.AccessibilityNodeTextWriter
import com.aiou.agent.input.AccessibilityPasteMenuLocator
import com.aiou.agent.input.AccessibilitySubmitActionLocator
import com.aiou.agent.input.AndroidClipboardWriter
import com.aiou.agent.input.MouseMenuClipboardPaster
import com.aiou.agent.input.NormalizedPoint
import com.aiou.agent.input.PointerExecutorTapper
import com.aiou.agent.input.TextInputRouter
import com.aiou.agent.input.TextInputTarget
import com.aiou.agent.service.AccessibilityUiObserver
import com.aiou.agent.service.AiOuAccessibilityService
import com.aiou.agent.service.CaptureShotResult
import com.aiou.agent.service.HardStopReceiver
import com.aiou.agent.service.OnDemandFrameSource
import com.aiou.agent.ui.MainActivity
import java.io.File
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import org.json.JSONObject

/**
 * 只存在于 debug 变体：把 GATT 控制通道暴露给 ADB 广播，便于真机验收。
 * release 构建不包含本类和对应 receiver。
 */
class BleHidDebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val commands = intent.getStringArrayExtra(EXTRA_COMMANDS) ?: return
        if (commands.size == 1 && handleStandaloneCommand(context.applicationContext, commands[0])) {
            return
        }
        Thread {
            val transport = BleGattTransport(context.applicationContext)
            runCatching {
                val tokenFile = File(context.filesDir, TOKEN_FILE)
                val token = try {
                    tokenFile.readText().trim()
                } finally {
                    tokenFile.delete()
                }
                check(token.isNotBlank()) { "缺少真机验收 token" }
                val discovery = BleDeviceDiscovery(context.applicationContext)
                val bonded = discovery.bondedCandidates()
                val session = BleBridgeSession(transport, discovery, token)
                if (bonded.isEmpty()) {
                    Log.i(TAG, "scanning")
                    val found = java.util.concurrent.CountDownLatch(1)
                    var device: android.bluetooth.BluetoothDevice? = null
                    discovery.startScan { candidate ->
                        device = candidate
                        found.countDown()
                    }
                    if (!found.await(BleControlGatt.SCAN_TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                        Log.w(TAG, "scan_timeout")
                        return@runCatching
                    }
                    device?.let { candidate ->
                        if (candidate.bondState != android.bluetooth.BluetoothDevice.BOND_BONDED) {
                            candidate.createBond()
                            val deadline = System.currentTimeMillis() + 45_000L
                            while (candidate.bondState != android.bluetooth.BluetoothDevice.BOND_BONDED &&
                                System.currentTimeMillis() < deadline
                            ) Thread.sleep(200)
                            Log.i(TAG, "bondState=${candidate.bondState}")
                            Thread.sleep(1_500)
                        }
                    }
                    if (!session.connect(device!!)) {
                        Log.w(TAG, "connect_failed")
                        return@runCatching
                    }
                } else if (!session.connect()) {
                    Log.w(TAG, "connect_failed")
                    return@runCatching
                }
                Log.i(TAG, "connected")
                val prefs = SharedPrefsBlePointerPreferenceStore(context.applicationContext)
                val deviceKey = SharedPrefsBlePointerPreferenceStore.currentDeviceKey(
                    transport.peripheralIdentity()?.address
                )
                val probe = AndroidBleAbsProbe()
                val executor = PointerExecutor(
                    client = session.client,
                    preferenceStore = prefs,
                    deviceKey = deviceKey,
                    bleAbsProbe = probe,
                    screenSizeProvider = {
                        val metrics = context.applicationContext.resources.displayMetrics
                        metrics.widthPixels to metrics.heightPixels
                    },
                    systemBleHidReadyProvider = {
                        BleHogpCoordinator.isPeripheralInputDeviceMounted()
                    },
                )
                val pointerTapper = PointerExecutorTapper(executor)
                val nodeWriter = AccessibilityNodeTextWriter(serviceProvider = { AiOuAccessibilityService.instance })
                val pasteLocator = AccessibilityPasteMenuLocator(serviceProvider = { AiOuAccessibilityService.instance })
                val keypadLocator = AccessibilityKeypadLocator(serviceProvider = { AiOuAccessibilityService.instance })
                val submitLocator = AccessibilitySubmitActionLocator(serviceProvider = { AiOuAccessibilityService.instance })
                val clipboardPaster = MouseMenuClipboardPaster(
                    clipboardWriter = AndroidClipboardWriter(context.applicationContext),
                    pointer = pointerTapper,
                    pasteMenuLocator = pasteLocator,
                    inputAnchorProvider = { nodeWriter.focusedInputCenter() },
                )
                val textRouter = TextInputRouter(
                    pointer = pointerTapper,
                    nodeWriter = nodeWriter,
                    clipboardPaster = clipboardPaster,
                    keypadLocator = keypadLocator,
                    submitLocator = submitLocator,
                )
                val pasteOnlyRouter = TextInputRouter(
                    pointer = pointerTapper,
                    nodeWriter = null,
                    clipboardPaster = clipboardPaster,
                    keypadLocator = keypadLocator,
                    submitLocator = submitLocator,
                )
                commands.forEach { command ->
                    runCatching {
                        when {
                            command == "exec:probe" -> {
                                val ok = probe.verifyBleAbs(session.client)
                                "probe=$ok policy=${prefs.loadPolicy().storageValue} stored=${prefs.loadDeviceProbe(deviceKey).storageValue}"
                            }
                            command.startsWith("exec:tap ") -> {
                                val parts = command.removePrefix("exec:tap ").trim().split(Regex("\\s+"))
                                executor.tap(parts[0].toInt(), parts[1].toInt())
                                "ok (policy=${prefs.loadPolicy().storageValue}, probe=${prefs.loadDeviceProbe(deviceKey).storageValue})"
                            }
                            command == "exec:hold_reset" -> {
                                val gesture = FutureTask {
                                    runCatching { executor.longPress(500, 313, 5_000) }
                                }
                                Thread(gesture).start()
                                Thread.sleep(250)
                                val started = System.nanoTime()
                                session.client.emergencyStop()
                                val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
                                val error = gesture.get(2, TimeUnit.SECONDS).exceptionOrNull()
                                check(error?.message?.contains("err gesture interrupted") == true) {
                                    "急停未中断长按"
                                }
                                "interrupted after ${elapsedMs}ms"
                            }
                            command.startsWith("exec:hold ") -> {
                                val parts = command.removePrefix("exec:hold ").trim().split(Regex("\\s+"))
                                executor.longPress(parts[0].toInt(), parts[1].toInt(), parts[2].toInt())
                                "ok"
                            }
                            command.startsWith("exec:swipe ") -> {
                                val parts = command.removePrefix("exec:swipe ").trim().split(Regex("\\s+"))
                                executor.swipe(
                                    parts[0].toInt(),
                                    parts[1].toInt(),
                                    parts[2].toInt(),
                                    parts[3].toInt(),
                                    parts[4].toInt(),
                                )
                                "ok"
                            }
                            command.startsWith("exec:text ") -> {
                                val (target, text) = parseDebugTextCommand(command.removePrefix("exec:text "))
                                val route = textRouter.dispatch(text, target)
                                "route=${route.name}"
                            }
                            command.startsWith("exec:paste ") -> {
                                val (target, text) = parseDebugTextCommand(command.removePrefix("exec:paste "))
                                val route = pasteOnlyRouter.dispatch(text, target)
                                "route=${route.name}"
                            }
                            command == "exec:submit" -> {
                                val route = textRouter.submit()
                                "submit=${route.name}"
                            }
                            else -> session.client.send(command)
                        }
                    }
                        .onSuccess { Log.i(TAG, "reply $command => $it") }
                        .onFailure { Log.w(TAG, "reply $command => ERR ${it.message}") }
                }
            }.onFailure { Log.w(TAG, "failed: ${it.message}") }
            transport.close()
        }.apply { isDaemon = true }.start()
    }

    private fun handleStandaloneCommand(appContext: Context, command: String): Boolean {
        when (command) {
            "exec:standalone_status" -> {
                val st = AiOuAccessibilityService.state.value
                val periph = StandaloneAgentHost.peripheralState.value
                Log.i(
                    TAG,
                    "standalone-status connected=${st.connected} sharing=${st.sharing} mode=${st.standbyMode} " +
                        "captures=${st.onDemandCaptures} periph=${periph.connected} wake=${periph.activeWakeWord} words=${periph.wakeWords.size}"
                )
                return true
            }
            "exec:standalone_standby" -> {
                AiOuAccessibilityService.instance?.startStandaloneStandby()
                val st = AiOuAccessibilityService.state.value
                Log.i(TAG, "standalone-standby mode=${st.standbyMode} captures=${st.onDemandCaptures}")
                return true
            }
            "exec:standalone_demo" -> {
                Thread {
                    runCatching {
                        val tokenFile = File(appContext.filesDir, TOKEN_FILE)
                        val token = try {
                            tokenFile.readText().trim()
                        } finally {
                            tokenFile.delete()
                        }
                        val snap = StandaloneAgentHost.connectPeripheral(appContext, token)
                        Log.i(TAG, "standalone-connect connected=${snap.connected} summary=${snap.linkSummary} wake=${snap.activeWakeWord} words=${snap.wakeWords.size}")
                        check(snap.connected) { "外设连接失败: ${snap.lastError}" }

                        val stop = AgentStopHub.controller()
                        stop.reset()
                        val frames = OnDemandFrameSource(
                            captureOneShot = {
                                AiOuAccessibilityService.instance?.captureOnDemandShot()
                                    ?: CaptureShotResult.Failed("service_null")
                            },
                            canCapture = { AiOuAccessibilityService.instance?.canCaptureNow() == true },
                            stop = stop,
                        )
                        val observer = AccessibilityUiObserver(
                            serviceProvider = { AiOuAccessibilityService.instance },
                            secureFrameProvider = { frames.lastFrameSecure },
                            packageAllowed = { pkg -> AgentPackages.isPackageAllowed(pkg, AgentScopeMode.DEV_TEST) },
                        )
                        val actuator = PeripheralActuator(
                            clientProvider = { StandaloneAgentHost.activeClient() },
                            pointerProvider = { StandaloneAgentHost.activePointer() },
                            textRouterProvider = { StandaloneAgentHost.activeTextRouter() },
                            launcher = { pkg -> launchAllowedTarget(appContext, pkg, AgentScopeMode.DEV_TEST) },
                            stop = stop,
                        )
                        val steps = ArrayDeque(
                            listOf(
                                AgentAction.Launch(AgentPackages.TEST_APP),
                                AgentAction.Wait(600),
                                AgentAction.Tap(500, 273),
                                AgentAction.Wait(500),
                                AgentAction.Tap(500, 115),
                                AgentAction.Type("你好，独立助手"),
                                AgentAction.Swipe(500, 620, 500, 420, 280),
                                AgentAction.Finish,
                            )
                        )
                        val decider = object : Decider {
                            override fun decide(
                                goal: String,
                                frame: AgentFrame,
                                observation: ObservationView,
                                memory: List<String>,
                                step: Int,
                            ): Decision {
                                val action = steps.removeFirstOrNull() ?: AgentAction.Finish
                                return Decision(action = action, reply = "多步中文任务完成", frameSeq = frame.seq)
                            }
                        }
                        val runtime = LocalAgentRuntime(
                            config = AgentRunConfig(maxSteps = 10, stuckThreshold = 5, frameTimeoutMs = 4_000L),
                            frames = frames,
                            observer = observer,
                            decider = decider,
                            actuator = actuator,
                            feedback = object : AgentFeedback {
                                override fun notify(message: String) {
                                    Log.i(TAG, "standalone-feedback $message")
                                }
                            },
                            stop = stop,
                        )
                        val result = runtime.run("在表单中输入中文并滑动")
                        Log.i(
                            TAG,
                            "standalone-demo status=${result.status} steps=${result.stepsExecuted} " +
                                "frames=${frames.captureCount} svcCaptures=${AiOuAccessibilityService.state.value.onDemandCaptures} reason=${result.blockedReason}"
                        )
                        // 验证通知栏急停可立即中止长按并释放按键
                        stop.reset()
                        val holdExecutor = checkNotNull(StandaloneAgentHost.activePointer())
                        val holdFuture = FutureTask {
                            runCatching { holdExecutor.longPress(500, 500, 5_000) }
                        }
                        Thread(holdFuture).start()
                        Thread.sleep(250)
                        val t0 = System.nanoTime()
                        HardStopReceiver().onReceive(appContext, Intent())
                        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0)
                        val holdErr = holdFuture.get(2, TimeUnit.SECONDS).exceptionOrNull()
                        Log.i(
                            TAG,
                            "standalone-hardstop elapsedMs=$elapsedMs stopped=${stop.isStopped()} err=${holdErr?.message}"
                        )
                    }.onFailure { Log.w(TAG, "standalone-demo failed: ${it.message}") }
                    StandaloneAgentHost.disconnectPeripheral()
                }.apply { isDaemon = true }.start()
                return true
            }
            "exec:voice_scope_probe" -> {
                Thread {
                    runCatching {
                        val tokenFile = File(appContext.filesDir, TOKEN_FILE)
                        val token = try { tokenFile.readText().trim() } finally { tokenFile.delete() }
                        val snap = StandaloneAgentHost.connectPeripheral(appContext, token)
                        val transport = checkNotNull(StandaloneAgentHost.activeTransport()) { "transport_null" }
                        val tts = OfflineTtsEngine(appContext)
                        try {
                            Thread.sleep(600)
                            val events = mutableListOf<String>()
                            val done = java.util.concurrent.CountDownLatch(1)
                            val speech = SpeechCoordinator(
                                engine = tts,
                                mute = object : com.aiou.agent.voice.MuteControl {
                                    override fun setMuted(muted: Boolean): Boolean {
                                        val ok = transport.writeVoiceControl(if (muted) BleVoiceGatt.CMD_MUTE else BleVoiceGatt.CMD_UNMUTE)
                                        events += "${if (muted) "m" else "u"}=$ok"
                                        return ok
                                    }
                                },
                                feedback = object : VoiceFeedback { override fun notify(message: String) = Unit },
                                tailGuardMs = SpeechCoordinator.DEFAULT_TAIL_GUARD_MS,
                            )
                            val started = speech.speak("请问您要继续哪一步？") { ok ->
                                val listenOk = if (ok) transport.writeVoiceControl(BleVoiceGatt.CMD_LISTEN) else false
                                events += "l=$listenOk"
                                done.countDown()
                            }
                            done.await(8, TimeUnit.SECONDS)
                            val dailyThird = AgentPackages.isPackageAllowed("com.tencent.mm", AgentScopeMode.DAILY)
                            val devThird = AgentPackages.isPackageAllowed("com.tencent.mm", AgentScopeMode.DEV_TEST)
                            Log.i(TAG, "voice-scope-probe conn=${snap.connected} hasVoice=${transport.hasVoiceControl()} ttsAvail=${tts.chineseOfflineAvailable()} started=$started events=$events dailyThird=$dailyThird devThird=$devThird")
                        } finally {
                            tts.shutdown()
                        }
                    }.onFailure { Log.w(TAG, "voice-scope-probe failed: ${it.message}") }
                    StandaloneAgentHost.disconnectPeripheral()
                }.apply { isDaemon = true }.start()
                return true
            }
            "exec:apply_config" -> {
                val cfgFile = File(appContext.filesDir, "debug_agent_config.json")
                runCatching {
                    val raw = try { cfgFile.readText() } finally { cfgFile.delete() }
                    val json = JSONObject(raw)
                    val store = LocalAgentStore(appContext, AndroidKeystoreSecretStore(appContext))
                    val base = store.loadConfig()
                    val scope = json.optString("scopeMode", base.scopeMode.name)
                        .let { runCatching { AgentScopeMode.valueOf(it) }.getOrDefault(AgentScopeMode.DAILY) }
                    val limitMode = json.optString("executionLimitMode", base.executionLimitMode.name)
                        .let { runCatching { com.aiou.agent.agent.ExecutionLimitMode.valueOf(it) }.getOrDefault(base.executionLimitMode) }
                    val updated = base.copy(
                        vlmProfiles = json.optJSONArray("vlmProfiles")?.let { array ->
                            (0 until array.length()).map { index ->
                                val item = array.getJSONObject(index)
                                com.aiou.agent.agent.VlmProfile(
                                    id = item.optString("id"),
                                    displayName = item.optString("displayName"),
                                    template = runCatching {
                                        com.aiou.agent.agent.VlmTemplate.valueOf(item.optString("template"))
                                    }.getOrDefault(com.aiou.agent.agent.VlmTemplate.CUSTOM_OPENAI_COMPATIBLE),
                                    baseUrl = item.optString("baseUrl"),
                                    apiKey = item.optString("apiKey"),
                                    model = item.optString("model"),
                                )
                            }
                        } ?: base.vlmProfiles,
                        activeVlmProfileId = json.optString("activeVlmProfileId", base.activeVlmProfileId.orEmpty())
                            .takeIf { it.isNotBlank() } ?: base.activeVlmProfileId,
                        hidToken = json.optString("hidToken", base.hidToken),
                        scopeMode = scope,
                        executionLimitMode = limitMode,
                        maxSteps = json.optInt("maxSteps", base.maxSteps),
                        maxDurationSec = json.optInt("maxDurationSec", base.maxDurationSec),
                    )
                    val err = updated.validationError()
                    check(err == null) { "validation_failed:$err" }
                    store.saveConfig(updated)
                    val verify = store.loadConfig()
                    Log.i(
                        TAG,
                        "config-applied ok=true vlmReady=${verify.isStandaloneReady()} " +
                            "hidReady=${verify.hidToken.isNotBlank()} scope=${verify.scopeMode}"
                    )
                }.onFailure { Log.e(TAG, "config-applied ok=false err=${it.message}") }
                return true
            }
            "exec:connect_peripheral" -> {
                Thread {
                    runCatching {
                        val store = LocalAgentStore(appContext, AndroidKeystoreSecretStore(appContext))
                        val token = store.loadConfig().hidToken.trim()
                        check(token.isNotBlank()) { "missing_hid_token" }
                        val snap = StandaloneAgentHost.connectPeripheral(appContext, token)
                        Log.i(
                            TAG,
                            "peripheral-connect connected=${snap.connected} mode=${snap.mode} " +
                                "wake=${snap.activeWakeWord} words=${snap.wakeWords.size} err=${snap.lastError}"
                        )
                    }.onFailure { Log.e(TAG, "peripheral-connect ok=false err=${it.message}") }
                }.apply { isDaemon = true }.start()
                return true
            }
            "exec:ui_send_goal" -> {
                val goalFile = File(appContext.filesDir, "debug_goal.txt")
                Thread {
                    runCatching {
                        val goal = try { goalFile.readText().trim() } finally { goalFile.delete() }
                        check(goal.isNotBlank()) { "empty_goal" }
                        appContext.startActivity(
                            Intent(appContext, MainActivity::class.java).apply {
                                addFlags(
                                    Intent.FLAG_ACTIVITY_NEW_TASK or
                                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                                )
                            }
                        )
                        var inputNode: AccessibilityNodeInfo? = null
                        var sendNode: AccessibilityNodeInfo? = null
                        repeat(10) {
                            Thread.sleep(250)
                            val svc = AiOuAccessibilityService.instance
                            val candidateRoots = buildList {
                                svc?.rootInActiveWindow?.let(::add)
                                svc?.windows.orEmpty().mapNotNull { it.root }.forEach(::add)
                            }
                            for (root in candidateRoots) {
                                if (inputNode == null) {
                                    inputNode = root.findAccessibilityNodeInfosByViewId("com.aiou.agent:id/etChatInput").firstOrNull()
                                }
                                if (sendNode == null) {
                                    sendNode = root.findAccessibilityNodeInfosByViewId("com.aiou.agent:id/btnSendTask").firstOrNull()
                                }
                            }
                            if (inputNode != null && sendNode != null) return@repeat
                        }
                        val targetInput = checkNotNull(inputNode) { "missing_etChatInput" }
                        val targetSend = checkNotNull(sendNode) { "missing_btnSendTask" }
                        val args = Bundle().apply {
                            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, goal)
                        }
                        val setOk = targetInput.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                        Thread.sleep(350)
                        val clickOk = targetSend.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        Log.i(TAG, "ui-send-goal Dispatched textLen=${goal.length} setOk=$setOk clickOk=$clickOk")
                    }.onFailure { Log.e(TAG, "ui-send-goal ok=false err=${it.message}") }
                }.apply { isDaemon = true }.start()
                return true
            }
            "exec:latest_record" -> {
                runCatching {
                    val store = LocalAgentStore(appContext, AndroidKeystoreSecretStore(appContext))
                    val rec = store.loadRecords().firstOrNull()
                    val sess = StandaloneAgentHost.sessionState.value
                    val periph = StandaloneAgentHost.peripheralState.value
                    Log.i(
                        TAG,
                        "latest-record phase=${sess.phase} running=${StandaloneAgentHost.isTaskRunning()} " +
                            "periph=${periph.connected} mode=${periph.mode} id=${rec?.id} " +
                            "status=${rec?.status} steps=${rec?.steps} reason=${rec?.blockedReason} " +
                            "reply=${rec?.reply?.replace('\n', ' ')}"
                    )
                }.onFailure { Log.e(TAG, "latest-record ok=false err=${it.message}") }
                return true
            }
            else -> return false
        }
    }

    private fun parseDebugTextCommand(payload: String): Pair<TextInputTarget, String> {
        val parts = payload.split(" ", limit = 3)
        val nx = parts.getOrNull(0)?.toIntOrNull()
        val ny = parts.getOrNull(1)?.toIntOrNull()
        return if (parts.size == 3 && nx != null && ny != null && nx in 0..1000 && ny in 0..1000) {
            TextInputTarget(NormalizedPoint(nx, ny)) to parts[2]
        } else {
            TextInputTarget() to payload
        }
    }

    private companion object {
        const val TAG = "BleHidDebug"
        const val ACTION = "com.aiou.agent.action.BLE_HID_COMMAND"
        const val TOKEN_FILE = "ble_hid_debug_token"
        const val EXTRA_COMMANDS = "commands"
    }
}
