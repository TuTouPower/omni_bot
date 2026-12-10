package com.aiou.agent.service

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Looper
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.aiou.agent.agent.Actuator
import com.aiou.agent.agent.AgentAction
import com.aiou.agent.agent.AgentFeedback
import com.aiou.agent.agent.AgentFrame
import com.aiou.agent.agent.AgentPackages
import com.aiou.agent.agent.AgentRunConfig
import com.aiou.agent.agent.Decider
import com.aiou.agent.agent.Decision
import com.aiou.agent.agent.ExecutionResult
import com.aiou.agent.agent.HardStopController
import com.aiou.agent.agent.LocalAgentRuntime
import com.aiou.agent.agent.ObservationView
import com.aiou.agent.agent.UiObserver
import com.aiou.agent.agent.UiSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.util.concurrent.atomic.AtomicLong

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class OnDemandCaptureTest {

    @Test
    fun `api screenshot never encodes an ordinary password window with guard enabled`() {
        val controller = Robolectric.buildService(AiOuAccessibilityService::class.java).create()
        val service = controller.get()
        try {
            ReflectionHelpers.callInstanceMethod<Void>(service, "onServiceConnected")
            shadowOf(Looper.getMainLooper()).idle()
            service.observedWindowsHook = {
                listOf(ObservedWindow(
                    type = AccessibilityWindowInfo.TYPE_APPLICATION,
                    isActive = true,
                    packageName = AgentPackages.TEST_APP,
                    nodes = listOf(ObservedNode(
                        label = "密码",
                        bounds = Rect(100, 200, 400, 320),
                        clickable = true,
                        editable = true,
                        password = true,
                    )),
                ))
            }
            var captures = 0
            service.onDemandShotHook = { cb ->
                captures++
                cb(CaptureShotResult.Success("ZmFrZQ==", "hash", 1L, 1080, 2400))
            }
            val app = org.robolectric.RuntimeEnvironment.getApplication()
            val store = com.aiou.agent.agent.LocalAgentStore(app, com.aiou.agent.agent.InMemorySecretStore())
            val api = com.aiou.agent.api.OpenApiController(com.aiou.agent.api.StandaloneOpenApiRuntime(app, store))
            val response = api.handle(com.aiou.agent.api.ApiHttpRequest(
                "GET", "/v1/screenshot", emptyMap(), emptyMap(), byteArrayOf(), "127.0.0.1",
            ))
            assertEquals(403, response.status)
            assertNull(response.bytes)
            assertEquals(0, captures)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `production API checks resolved deep link package and waits for its foreground`() {
        val controller = Robolectric.buildService(AiOuAccessibilityService::class.java).create()
        val service = controller.get()
        try {
            ReflectionHelpers.callInstanceMethod<Void>(service, "onServiceConnected")
            shadowOf(Looper.getMainLooper()).idle()
            val app = org.robolectric.RuntimeEnvironment.getApplication()
            val store = com.aiou.agent.agent.LocalAgentStore(app, com.aiou.agent.agent.InMemorySecretStore())
            store.saveConfig(com.aiou.agent.agent.AgentConfig(scopeMode = com.aiou.agent.agent.AgentScopeMode.DEV_TEST))
            val runtime = com.aiou.agent.api.StandaloneOpenApiRuntime(app, store)
            val manager = shadowOf(app.packageManager)
            fun register(uri: String, target: String) {
                val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(uri))
                val info = android.content.pm.ResolveInfo().apply {
                    activityInfo = android.content.pm.ActivityInfo().apply {
                        packageName = target
                        name = "$target.TestReceiver"
                    }
                    isDefault = true
                }
                manager.addResolveInfoForIntent(intent, info)
            }
            val shadowApp = shadowOf(app)
            while (shadowApp.nextStartedActivity != null) Unit
            var postLaunchReads = 0
            service.observedWindowsHook = {
                val started = shadowApp.peekNextStartedActivity()
                val front = if (started != null && ++postLaunchReads >= 2) AgentPackages.TEST_APP else AgentPackages.SETTINGS
                listOf(ObservedWindow(
                    type = AccessibilityWindowInfo.TYPE_APPLICATION,
                    isActive = true,
                    packageName = front,
                    nodes = emptyList(),
                ))
            }
            register("aiou://outside", "com.example.outside")
            val rejected = runtime.openUrl("aiou://outside")
            assertFalse(rejected.allowed)
            assertNull(shadowApp.peekNextStartedActivity())

            register("aiou://inside", AgentPackages.TEST_APP)
            val accepted = runtime.openUrl("aiou://inside")
            assertTrue(accepted.reason, accepted.ok)
            assertEquals(AgentPackages.TEST_APP, accepted.foregroundPackage)
            assertEquals(AgentPackages.TEST_APP, shadowApp.peekNextStartedActivity().component?.packageName)
            assertTrue(postLaunchReads >= 2)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `on-demand frame source captures zero frames while idle, paces shots, and returns to zero after stop`() {
        var shotCalls = 0
        val clock = AtomicLong(1_000L)
        val stop = HardStopController { clock.get() }
        val source = OnDemandFrameSource(
            captureOneShot = {
                shotCalls++
                CaptureShotResult.Success(
                    jpegBase64 = "ZmFrZQ==",
                    digest = "digest-$shotCalls",
                    capturedAtMs = clock.get(),
                )
            },
            canCapture = { true },
            stop = stop,
            clockMs = { clock.get() },
            sleeper = { ms -> clock.addAndGet(ms) },
            minIntervalMs = 360L,
        )

        clock.addAndGet(60_000L)
        assertEquals(0, shotCalls)
        assertEquals(0L, source.captureCount)

        val f1 = source.latest()
        assertNotNull(f1)
        assertEquals(1L, f1!!.seq)
        assertEquals(1, shotCalls)

        val beforeWait = clock.get()
        val f2 = source.waitNewerThan(f1.seq, 2_000L)
        assertNotNull(f2)
        assertEquals(2L, f2!!.seq)
        assertEquals(2, shotCalls)
        assertTrue("相邻按需取帧应遵守最小间隔 >=360ms", clock.get() - beforeWait >= 360L)

        stop.trigger()
        assertNull(source.latest())
        assertNull(source.waitNewerThan(f2.seq, 2_000L))
        assertEquals(2, shotCalls)
    }

    @Test
    fun `rate limited screenshot retries in interruptible slices and resets secure flag on subsequent success`() {
        val clock = AtomicLong(10_000L)
        val stop = HardStopController { clock.get() }
        val responses = ArrayDeque(
            listOf(
                CaptureShotResult.SecureBlocked,
                CaptureShotResult.RateLimited,
                CaptureShotResult.Success("b2s=", "d-ok", 10_800L),
            )
        )
        val sleepSlices = mutableListOf<Long>()
        val source = OnDemandFrameSource(
            captureOneShot = { responses.removeFirst() },
            canCapture = { true },
            stop = stop,
            clockMs = { clock.get() },
            sleeper = { ms ->
                sleepSlices.add(ms)
                clock.addAndGet(ms)
            },
            minIntervalMs = 360L,
            rateLimitBackoffMs = 400L,
        )

        assertNull(source.latest())
        assertTrue("FLAG_SECURE 应置位 lastFrameSecure", source.lastFrameSecure)

        val frame = source.latest()
        assertNotNull(frame)
        assertFalse("后续成功取帧应清除 lastFrameSecure 标志", source.lastFrameSecure)
        assertTrue("应实际发生退避分片睡眠", sleepSlices.isNotEmpty())
        assertTrue("退避睡眠应分片以便急停快速打断", sleepSlices.all { it <= 50L })
        assertEquals("d-ok", frame!!.digest)
    }

    @Test
    fun `real accessibility service captureOnDemandShot updates counter, classifies errors 3 and 6, and handles timeout`() {
        val controller = Robolectric.buildService(AiOuAccessibilityService::class.java).create()
        val service = controller.get()
        try {
            ReflectionHelpers.callInstanceMethod<Void>(service, "onServiceConnected")
            shadowOf(Looper.getMainLooper()).idle()

            // 空闲独立待命期零截图
            service.startStandaloneStandby()
            assertEquals(StandbyMode.STANDALONE, AiOuAccessibilityService.state.value.standbyMode)
            assertEquals(0L, AiOuAccessibilityService.state.value.onDemandCaptures)

            // 错误码分类：3 -> RateLimited，6 -> SecureBlocked
            assertEquals(CaptureShotResult.RateLimited, service.classifyScreenshotError(3))
            assertEquals(CaptureShotResult.SecureBlocked, service.classifyScreenshotError(6))
            assertTrue(service.classifyScreenshotError(1) is CaptureShotResult.Failed)

            // 单次按需截图成功：计数递增
            service.onDemandShotHook = { cb ->
                cb(CaptureShotResult.Success("ZmFrZQ==", "hash-1", 123L, width = 1440, height = 3120))
            }
            val ok = service.captureOnDemandShot(timeoutMs = 500L)
            assertTrue(ok is CaptureShotResult.Success)
            val okShot = ok as CaptureShotResult.Success
            assertEquals(1440, okShot.width)
            assertEquals(3120, okShot.height)
            assertEquals(1L, service.onDemandCaptureCount())
            assertEquals(1L, AiOuAccessibilityService.state.value.onDemandCaptures)

            // OnDemandFrameSource 将真实截图宽高透传到 AgentFrame
            val source = OnDemandFrameSource(
                captureOneShot = { CaptureShotResult.Success("ZmFrZQ==", "hash-2", 456L, width = 1440, height = 3120) },
                canCapture = { true },
                stop = HardStopController(),
                minIntervalMs = 0L,
            )
            val frame = source.latest()
            assertNotNull(frame)
            assertEquals(1440, frame!!.width)
            assertEquals(3120, frame.height)

            // 超时路径返回 Failed 且不递增计数
            service.onDemandShotHook = { _ -> /* 不回调模拟超时 */ }
            val timedOut = service.captureOnDemandShot(timeoutMs = 30L)
            assertTrue(timedOut is CaptureShotResult.Failed)
            assertEquals(1L, service.onDemandCaptureCount())
        } finally {
            service.onDemandShotHook = null
            service.stopSharing()
            controller.destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun `secure frame state comes from the capture provider for both screenshot modes`() {
        val controller = Robolectric.buildService(AiOuAccessibilityService::class.java).create()
        val service = controller.get()
        try {
            ReflectionHelpers.callInstanceMethod<Void>(service, "onServiceConnected")
            shadowOf(Looper.getMainLooper()).idle()
            service.observedWindowsHook = {
                listOf(
                    ObservedWindow(
                        type = AccessibilityWindowInfo.TYPE_APPLICATION,
                        isActive = true,
                        packageName = AgentPackages.TEST_APP,
                        nodes = listOf(
                            ObservedNode(
                                label = "首页",
                                bounds = Rect(100, 200, 400, 320),
                                clickable = true,
                                editable = false,
                                password = false,
                            ),
                        ),
                    ),
                )
            }
            val app = org.robolectric.RuntimeEnvironment.getApplication()
            val apiRuntime = com.aiou.agent.api.StandaloneOpenApiRuntime(
                app,
                com.aiou.agent.agent.LocalAgentStore(app, com.aiou.agent.agent.InMemorySecretStore()),
            )

            // 上一次捕获命中受保护窗口：即使本次不请求截图，secure_frame 也应如实为 true。
            service.onDemandShotHook = { cb -> cb(CaptureShotResult.SecureBlocked) }
            assertEquals(CaptureShotResult.SecureBlocked, service.captureOnDemandShot(timeoutMs = 500L))
            assertTrue(service.isLastCaptureSecure())
            val withoutShot = apiRuntime.observation(includeScreenshot = false)
            assertTrue(withoutShot.getBoolean("secure_frame"))
            assertTrue(withoutShot.isNull("screenshot_base64"))
            val hostWithoutShot = com.aiou.agent.agent.StandaloneAgentHost.captureObservation(
                includeScreenshot = false,
                allowProtectedFields = true,
            )
            assertTrue(hostWithoutShot.secureFrame)

            // 成功捕获后标志清除；请求截图的组合同样如实。
            service.onDemandShotHook = { cb ->
                cb(CaptureShotResult.Success("ZmFrZQ==", "hash-ok", 1L, width = 1080, height = 2400))
            }
            assertTrue(service.captureOnDemandShot(timeoutMs = 500L) is CaptureShotResult.Success)
            assertFalse(service.isLastCaptureSecure())
            val withShot = apiRuntime.observation(includeScreenshot = true)
            assertFalse(withShot.getBoolean("secure_frame"))
            val hostWithShot = com.aiou.agent.agent.StandaloneAgentHost.captureObservation(
                includeScreenshot = true,
                allowProtectedFields = true,
            )
            assertFalse(hostWithShot.secureFrame)

            // 本次请求截图且命中受保护窗口：独立布尔为 true，错误文案仅作描述不参与推导。
            service.onDemandShotHook = { cb -> cb(CaptureShotResult.SecureBlocked) }
            val blockedWithShot = com.aiou.agent.agent.StandaloneAgentHost.captureObservation(
                includeScreenshot = true,
                allowProtectedFields = true,
            )
            assertTrue(blockedWithShot.secureFrame)
            assertEquals("受保护窗口禁止截图", blockedWithShot.screenshotError)

            // 前台切到其他应用后，陈旧的受保护标志不得继续冒充当前窗口状态。
            service.observedWindowsHook = {
                listOf(
                    ObservedWindow(
                        type = AccessibilityWindowInfo.TYPE_APPLICATION,
                        isActive = true,
                        packageName = "com.example.other",
                        nodes = listOf(
                            ObservedNode(
                                label = "其他页面",
                                bounds = Rect(100, 200, 400, 320),
                                clickable = true,
                                editable = false,
                                password = false,
                            ),
                        ),
                    ),
                )
            }
            assertFalse(service.isLastCaptureSecure())
            val afterSwitch = com.aiou.agent.agent.StandaloneAgentHost.captureObservation(
                includeScreenshot = false,
                allowProtectedFields = true,
            )
            assertFalse(afterSwitch.secureFrame)
        } finally {
            service.onDemandShotHook = null
            service.observedWindowsHook = null
            service.stopSharing()
            controller.destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun `atomic host action reports typed busy and risk blocked error codes`() {
        val controller = Robolectric.buildService(AiOuAccessibilityService::class.java).create()
        val service = controller.get()
        var windowPackage = AgentPackages.TEST_APP
        var passwordNode = false
        try {
            ReflectionHelpers.callInstanceMethod<Void>(service, "onServiceConnected")
            shadowOf(Looper.getMainLooper()).idle()
            service.observedWindowsHook = {
                listOf(
                    ObservedWindow(
                        type = AccessibilityWindowInfo.TYPE_APPLICATION,
                        isActive = true,
                        packageName = windowPackage,
                        nodes = listOf(
                            ObservedNode(
                                label = "页面",
                                bounds = Rect(100, 200, 400, 320),
                                clickable = true,
                                editable = passwordNode,
                                password = passwordNode,
                            ),
                        ),
                    ),
                )
            }
            val host = com.aiou.agent.agent.StandaloneAgentHost

            // BUSY：执行槽被占用时回类型化错误码，不依赖 reason 文案。
            val atomicField = host::class.java.getDeclaredField("atomicRunning").apply { isAccessible = true }
            val atomicRunning = atomicField.get(host) as java.util.concurrent.atomic.AtomicBoolean
            atomicRunning.set(true)
            try {
                val busy = host.executeAtomicAction(AgentAction.Tap(10, 20), riskGuardEnabled = true)
                assertFalse(busy.ok)
                assertEquals(com.aiou.agent.agent.ActionErrorCode.BUSY, busy.error?.code)
            } finally {
                atomicRunning.set(false)
            }

            // RISK_BLOCKED（密码框风险）：宿主风控分支构造的类型化错误码。
            windowPackage = "com.tencent.mm"
            passwordNode = true
            val risk = host.executeAtomicAction(AgentAction.Tap(10, 20), riskGuardEnabled = true)
            assertFalse(risk.ok)
            assertEquals(com.aiou.agent.agent.ActionErrorCode.RISK_BLOCKED, risk.error?.code)
            assertTrue(risk.reason.contains("密码"))

            // RISK_BLOCKED（自身界面）：普通窗口下对助手自身界面的原子动作被类型化拒绝。
            windowPackage = AgentPackages.SELF_APP
            passwordNode = false
            val self = host.executeAtomicAction(AgentAction.Tap(10, 20), riskGuardEnabled = true)
            assertFalse(self.ok)
            assertEquals(com.aiou.agent.agent.ActionErrorCode.RISK_BLOCKED, self.error?.code)
            assertTrue(self.reason.contains("自身界面"))
        } finally {
            service.observedWindowsHook = null
            com.aiou.agent.agent.StandaloneAgentHost.resetForTest()
            service.stopSharing()
            controller.destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun `dev test fence atomic action reports typed risk blocked`() {
        val controller = Robolectric.buildService(AiOuAccessibilityService::class.java).create()
        val service = controller.get()
        try {
            ReflectionHelpers.callInstanceMethod<Void>(service, "onServiceConnected")
            shadowOf(Looper.getMainLooper()).idle()
            service.observedWindowsHook = {
                listOf(
                    ObservedWindow(
                        type = AccessibilityWindowInfo.TYPE_APPLICATION,
                        isActive = true,
                        packageName = "com.tencent.mm",
                        nodes = listOf(
                            ObservedNode(
                                label = "页面",
                                bounds = Rect(100, 200, 400, 320),
                                clickable = true,
                                editable = false,
                                password = false,
                            ),
                        ),
                    ),
                )
            }
            val host = com.aiou.agent.agent.StandaloneAgentHost
            host.scopeModeProvider = { com.aiou.agent.agent.AgentScopeMode.DEV_TEST }
            val result = host.executeAtomicAction(AgentAction.Tap(10, 20), riskGuardEnabled = false)
            assertFalse(result.ok)
            assertEquals(
                com.aiou.agent.agent.ActionErrorCode.RISK_BLOCKED,
                result.error?.code,
            )
            assertFalse(result.error?.retryable ?: true)
            assertTrue(result.reason.contains("开发测试模式"))
            assertTrue(result.reason.contains("com.tencent.mm"))
        } finally {
            com.aiou.agent.agent.StandaloneAgentHost.scopeModeProvider = null
            service.observedWindowsHook = null
            com.aiou.agent.agent.StandaloneAgentHost.resetForTest()
            service.stopSharing()
            controller.destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    // Retired in t057 (AC-001): `runtime with real on-demand source blocks as risk on FLAG_SECURE and stops capturing after finish`
    // asserted the pre-t057 double-capture-per-step count (`3L` captures for 1 Tap + Finish).
    // Replaced below by `runtime with on-demand source reuses readback frame, blocks on FLAG_SECURE, and stops cleanly`
    // and `HarnessObservationTriageTest`.

    @Test
    fun `runtime with on-demand source reuses readback frame, blocks on FLAG_SECURE, and stops cleanly`() {
        val clock = AtomicLong(1_000L)
        val stop = HardStopController { clock.get() }
        val shots = ArrayDeque(
            listOf(
                CaptureShotResult.Success("f1", "d1", 1_000L),
                CaptureShotResult.Success("f2", "d2", 1_500L),
            )
        )
        val source = OnDemandFrameSource(
            captureOneShot = { shots.removeFirst() },
            canCapture = { true },
            stop = stop,
            clockMs = { clock.get() },
            sleeper = { clock.addAndGet(it) },
            minIntervalMs = 360L,
        )
        val observer = object : com.aiou.agent.agent.UiObserver {
            override fun snapshot() = com.aiou.agent.agent.UiSnapshot(
                foregroundPackage = AgentPackages.TEST_APP,
                secureFrame = source.lastFrameSecure,
                allowedPackage = true,
            )

            override fun elements(): List<String> = listOf("提交")
        }
        val actions = ArrayDeque(listOf(AgentAction.Tap(500, 300), AgentAction.Finish))
        val feedback = mutableListOf<String>()
        val runtime = LocalAgentRuntime(
            config = AgentRunConfig(maxSteps = 4, stuckThreshold = 3, frameTimeoutMs = 1_000L),
            frames = source,
            observer = observer,
            decider = object : Decider {
                override fun decide(
                    goal: String,
                    frame: AgentFrame,
                    observation: ObservationView,
                    memory: List<String>,
                    step: Int,
                ): Decision = Decision(action = actions.removeFirst(), reply = "完成", frameSeq = frame.seq)
            },
            actuator = object : Actuator {
                override fun execute(action: AgentAction) = ExecutionResult(true)
                override fun releaseAll() = Unit
            },
            feedback = object : AgentFeedback {
                override fun notify(message: String) { feedback.add(message) }
            },
            stop = stop,
        )

        assertEquals(0L, source.captureCount)
        val result = runtime.run("完成测试任务")
        assertEquals(LocalAgentRuntime.STATUS_FINISHED, result.status)
        assertEquals(2L, source.captureCount)
        // 任务结束后不再发生截图
        clock.addAndGet(60_000L)
        assertEquals(2L, source.captureCount)

        // FLAG_SECURE 场景：必须以 STATUS_BLOCKED_RISK 停止并播报提醒，而非静默 stale
        val secureSource = OnDemandFrameSource(
            captureOneShot = { CaptureShotResult.SecureBlocked },
            canCapture = { true },
            stop = HardStopController { clock.get() },
            clockMs = { clock.get() },
            sleeper = { clock.addAndGet(it) },
        )
        val secureFeedback = mutableListOf<String>()
        val secureRuntime = LocalAgentRuntime(
            config = AgentRunConfig(maxSteps = 2, stuckThreshold = 2, frameTimeoutMs = 500L),
            frames = secureSource,
            observer = object : com.aiou.agent.agent.UiObserver {
                override fun snapshot() = com.aiou.agent.agent.UiSnapshot(
                    foregroundPackage = AgentPackages.TEST_APP,
                    secureFrame = secureSource.lastFrameSecure,
                    allowedPackage = true,
                )

                override fun elements(): List<String> = emptyList()
            },
            decider = object : Decider {
                override fun decide(
                    goal: String,
                    frame: AgentFrame,
                    observation: ObservationView,
                    memory: List<String>,
                    step: Int,
                ) = Decision(action = AgentAction.Finish)
            },
            actuator = object : Actuator {
                override fun execute(action: AgentAction) = ExecutionResult(true)
                override fun releaseAll() = Unit
            },
            feedback = object : AgentFeedback {
                override fun notify(message: String) { secureFeedback.add(message) }
            },
            stop = HardStopController(),
        )
        val blocked = secureRuntime.run("查看受保护页")
        assertEquals(LocalAgentRuntime.STATUS_BLOCKED_RISK, blocked.status)
        assertTrue(blocked.blockedReason.contains("FLAG_SECURE"))
        assertTrue(secureFeedback.any { it.contains("请本人操作") })

        // 取帧期间触发急停返回 null 时，runtime 必须识别为 STATUS_STOPPED 而非 blocked_stale
        val stopForNull = HardStopController()
        val stoppingSource = OnDemandFrameSource(
            captureOneShot = {
                stopForNull.trigger()
                CaptureShotResult.Failed("stopped_during_capture")
            },
            canCapture = { true },
            stop = stopForNull,
        )
        val stoppedRun = LocalAgentRuntime(
            config = AgentRunConfig(maxSteps = 3, stuckThreshold = 2),
            frames = stoppingSource,
            observer = object : UiObserver {
                override fun snapshot(): UiSnapshot = UiSnapshot(AgentPackages.TEST_APP, allowedPackage = true)
                override fun elements(): List<String> = emptyList()
            },
            decider = object : Decider {
                override fun decide(
                    goal: String,
                    frame: AgentFrame,
                    observation: ObservationView,
                    memory: List<String>,
                    step: Int,
                ): Decision = Decision(action = AgentAction.Finish)
            },
            actuator = object : Actuator {
                override fun execute(action: AgentAction): ExecutionResult = ExecutionResult(true)
                override fun releaseAll() = Unit
            },
            feedback = object : AgentFeedback {
                override fun notify(message: String) = Unit
            },
            stop = stopForNull,
        ).run("急停测试")
        assertEquals(LocalAgentRuntime.STATUS_STOPPED, stoppedRun.status)
    }

    @Test
    fun `real AccessibilityUiObserver handles null service, transition retries and window snapshot extraction`() {
        val nullObserver = AccessibilityUiObserver(serviceProvider = { null })
        val nullSnap = nullObserver.snapshot()
        assertEquals("", nullSnap.foregroundPackage)
        assertFalse(nullSnap.allowedPackage)
        assertTrue(nullObserver.elements().isEmpty())

        val controller = Robolectric.buildService(AiOuAccessibilityService::class.java).create()
        val service = controller.get()
        try {
            val sleepCalls = mutableListOf<Long>()
            val observer = AccessibilityUiObserver(
                serviceProvider = { service },
                secureFrameProvider = { true },
                transitionRetries = 2,
                transitionRetryDelayMs = 10L,
                sleeper = { sleepCalls.add(it) },
            )
            val snap = observer.snapshot()
            assertTrue(snap.secureFrame)
            assertEquals("过渡空窗应触发有限次重试", listOf(10L, 10L), sleepCalls)

            // 通过 Robolectric ShadowAccessibilityService 注入真实 AccessibilityNodeInfo 树验证 readWindowFromRoot()/elements()
            fun installTestWindow() {
                val root = AccessibilityNodeInfo.obtain().apply {
                    packageName = AgentPackages.TEST_APP
                    text = "提交表单"
                    isClickable = true
                    setBoundsInScreen(Rect(20, 40, 200, 120))
                }
                val pwdChild = AccessibilityNodeInfo.obtain().apply {
                    packageName = AgentPackages.TEST_APP
                    text = "secret-pwd"
                    isEditable = true
                    isPassword = true
                    setBoundsInScreen(Rect(20, 140, 200, 220))
                }
                shadowOf(root).addChild(pwdChild)
                val win = AccessibilityWindowInfo.obtain()
                shadowOf(win).apply {
                    setType(AccessibilityWindowInfo.TYPE_APPLICATION)
                    setActive(true)
                    setRoot(root)
                }
                shadowOf(service).setWindows(listOf(win))
            }
            installTestWindow()
            val treeObserver = AccessibilityUiObserver(serviceProvider = { service })
            val treeSnap = treeObserver.snapshot()
            assertEquals(AgentPackages.TEST_APP, treeSnap.foregroundPackage)
            assertTrue(treeSnap.allowedPackage)
            assertTrue(treeSnap.passwordField)
            installTestWindow()
            val treeElements = treeObserver.elements()
            assertTrue("elements() 应读取真实节点树标签: $treeElements", treeElements.any { it.contains("提交表单") })
            assertTrue("密码框文本必须脱敏为 ***: $treeElements", treeElements.any { it.contains("密码框:***") } && treeElements.none { it.contains("secret-pwd") })
        } finally {
            controller.destroy()
        }

        val windows = listOf(
            ObservedWindow(
                type = AccessibilityWindowInfo.TYPE_SYSTEM,
                isActive = false,
                packageName = "com.android.systemui",
                nodes = emptyList(),
            ),
            ObservedWindow(
                type = AccessibilityWindowInfo.TYPE_APPLICATION,
                isActive = true,
                packageName = AgentPackages.TEST_APP,
                nodes = listOf(
                    ObservedNode("提交表单", Rect(68, 674, 1012, 809), clickable = true, editable = false, password = false),
                    ObservedNode("密码", Rect(68, 215, 1012, 339), clickable = true, editable = true, password = true),
                ),
            ),
        )
        val snapshot = buildUiSnapshot(windows = windows, locked = false, secureFrame = false)
        assertEquals(AgentPackages.TEST_APP, snapshot.foregroundPackage)
        assertTrue(snapshot.passwordField)
        assertTrue(snapshot.allowedPackage)

        val summary = summarizeWindowElements(windows, 1080, 2400)
        assertTrue(summary.any { it.contains("提交表单") })
        assertTrue(summary.none { it.contains("com.android.systemui") })
    }
}
