package com.aiou.agent.input

import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Rect
import android.os.Looper
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.aiou.agent.service.AiOuAccessibilityService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration
import java.util.concurrent.Callable
import java.util.concurrent.Executors

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class AndroidTextSinksTest {

    @Test
    fun `boundsToNormalizedCenter converts screen rect and rejects empty or offscreen rects`() {
        val center = boundsToNormalizedCenter(Rect(71, 582, 226, 706), 1080, 2400)
        assertEquals(NormalizedPoint(138, 268), center)

        assertNull(boundsToNormalizedCenter(Rect(0, 0, 0, 0), 1080, 2400))
        assertNull(boundsToNormalizedCenter(Rect(1200, 100, 1300, 200), 1080, 2400))
        assertNull(boundsToNormalizedCenter(Rect(10, 10, 100, 100), 0, 2400))
    }

    @Test
    fun `paste menu node matcher locates clickable popup paste button and rejects active or non-clickable nodes`() {
        val snapshots = listOf(
            WindowSnapshot(
                type = AccessibilityWindowInfo.TYPE_APPLICATION,
                isActive = true,
                bounds = Rect(0, 0, 1080, 2400),
                nodes = listOf(
                    NodeSnapshot(label = "粘贴", bounds = Rect(300, 500, 450, 600), clickable = true),
                    NodeSnapshot(label = "剪贴板", bounds = Rect(600, 500, 760, 600), clickable = true),
                ),
            ),
            WindowSnapshot(
                type = AccessibilityWindowInfo.TYPE_APPLICATION,
                isActive = false,
                bounds = Rect(26, 423, 403, 729),
                nodes = listOf(
                    NodeSnapshot(label = "粘贴", bounds = Rect(71, 582, 226, 706), clickable = true),
                ),
            ),
        )
        assertEquals(NormalizedPoint(138, 268), findPasteMenuPoint(snapshots, 1080, 2400))

        // 活跃页面内普通「粘贴/剪贴板」按钮、不可点击文本或可编辑框绝不得误判为浮窗粘贴菜单
        val falsePositives = listOf(
            WindowSnapshot(
                type = AccessibilityWindowInfo.TYPE_APPLICATION,
                isActive = true,
                bounds = Rect(0, 0, 1080, 2400),
                nodes = listOf(
                    NodeSnapshot(label = "粘贴", bounds = Rect(100, 500, 220, 600), clickable = true),
                    NodeSnapshot(label = "剪贴板", bounds = Rect(250, 500, 370, 600), clickable = true),
                ),
            ),
            WindowSnapshot(
                type = AccessibilityWindowInfo.TYPE_APPLICATION,
                isActive = false,
                bounds = Rect(26, 423, 403, 729),
                nodes = listOf(
                    NodeSnapshot(label = "粘贴", bounds = Rect(71, 582, 226, 706), clickable = false),
                    NodeSnapshot(label = "粘贴", bounds = Rect(71, 582, 226, 706), clickable = true, editable = true),
                ),
            ),
        )
        assertNull(findPasteMenuPoint(falsePositives, 1080, 2400))
    }

    @Test
    fun `page keypad detector requires numeric keypad signature and maps ordered coordinates`() {
        val digitNodes = (0..9).map { digit ->
            val col = digit % 3
            val row = digit / 3
            NodeSnapshot(
                label = digit.toString(),
                bounds = Rect(100 + col * 300, 1400 + row * 200, 300 + col * 300, 1560 + row * 200),
                clickable = true,
            )
        }
        val activeWindow = WindowSnapshot(
            type = AccessibilityWindowInfo.TYPE_APPLICATION,
            isActive = true,
            bounds = Rect(0, 0, 1080, 2400),
            nodes = digitNodes,
        )

        val coords = findPageKeypadPoints(listOf(activeWindow), "109", 1080, 2400)
        assertNotNull(coords)
        assertEquals(3, coords!!.size)
        assertEquals(boundsToNormalizedCenter(digitNodes[1].bounds, 1080, 2400), coords[0])
        assertEquals(boundsToNormalizedCenter(digitNodes[0].bounds, 1080, 2400), coords[1])
        assertEquals(boundsToNormalizedCenter(digitNodes[9].bounds, 1080, 2400), coords[2])

        assertNull(findPageKeypadPoints(listOf(activeWindow), "1a9", 1080, 2400))

        val sparseWindow = activeWindow.copy(nodes = digitNodes.take(3))
        assertNull(findPageKeypadPoints(listOf(sparseWindow), "12", 1080, 2400))
    }

    @Test
    fun `soft keyboard key matcher supports exact case and spacebar without silent uppercase folding`() {
        val imeWindow = WindowSnapshot(
            type = AccessibilityWindowInfo.TYPE_INPUT_METHOD,
            isActive = false,
            bounds = Rect(0, 1562, 1080, 2330),
            nodes = listOf(
                NodeSnapshot(label = "a", bounds = Rect(40, 1800, 140, 1920), clickable = true),
                NodeSnapshot(label = "1", bounds = Rect(40, 1620, 140, 1740), clickable = true),
                NodeSnapshot(label = "空格", bounds = Rect(300, 2140, 780, 2280), clickable = true),
            ),
        )

        val matched = findSoftKeyboardKeyPoints(listOf(imeWindow), "a 1", 1080, 2400)
        assertNotNull(matched)
        assertEquals(3, matched!!.size)
        assertEquals(boundsToNormalizedCenter(Rect(40, 1800, 140, 1920), 1080, 2400), matched[0])
        assertEquals(boundsToNormalizedCenter(Rect(300, 2140, 780, 2280), 1080, 2400), matched[1])
        assertEquals(boundsToNormalizedCenter(Rect(40, 1620, 140, 1740), 1080, 2400), matched[2])

        // 未暴露大写键时不得静默折叠为小写键
        assertNull(findSoftKeyboardKeyPoints(listOf(imeWindow), "A1", 1080, 2400))
    }

    @Test
    fun `submit locator finds page button, explicit ime action node, or visible ime geometry fallback`() {
        val pageWindow = WindowSnapshot(
            type = AccessibilityWindowInfo.TYPE_APPLICATION,
            isActive = true,
            bounds = Rect(0, 0, 1080, 2400),
            nodes = listOf(
                NodeSnapshot(label = "提交网页表单", bounds = Rect(177, 845, 900, 980), clickable = true),
            ),
        )
        assertEquals(
            boundsToNormalizedCenter(Rect(177, 845, 900, 980), 1080, 2400),
            findPageSubmitButtonPoint(listOf(pageWindow), 1080, 2400),
        )

        val imeExplicitNode = WindowSnapshot(
            type = AccessibilityWindowInfo.TYPE_INPUT_METHOD,
            isActive = false,
            bounds = Rect(0, 1562, 1080, 2330),
            nodes = listOf(
                NodeSnapshot(label = "搜索", bounds = Rect(860, 2100, 1040, 2260), clickable = true),
            ),
        )
        assertEquals(
            boundsToNormalizedCenter(Rect(860, 2100, 1040, 2260), 1080, 2400),
            findSoftKeyboardActionKeyPoint(listOf(imeExplicitNode), 1080, 2400),
        )

        val imeSelfDrawn = imeExplicitNode.copy(nodes = emptyList())
        val imeAction = findSoftKeyboardActionKeyPoint(listOf(imeSelfDrawn), 1080, 2400)
        assertNotNull(imeAction)
        assertTrue("动作键应在右下角区域 x>=800", imeAction!!.x >= 800)
        assertTrue("动作键应在软键盘底部区域 y>=850", imeAction.y >= 850)

        assertNull(findSoftKeyboardActionKeyPoint(listOf(pageWindow), 1080, 2400))
    }

    @Test
    fun `node writer scans focused edit text inside a webview container fallback`() {
        val controller = Robolectric.buildService(AiOuAccessibilityService::class.java).create()
        val service = controller.get()
        try {
            val container = AccessibilityNodeInfo.obtain().apply {
                packageName = "com.aiou.testapp"
                isFocused = true
                setBoundsInScreen(Rect(40, 120, 1040, 1500))
            }
            val input = AccessibilityNodeInfo.obtain().apply {
                packageName = "com.aiou.testapp"
                className = "android.widget.EditText"
                isEditable = true
                isFocused = true
                isEnabled = true
                setBoundsInScreen(Rect(100, 600, 900, 720))
            }
            shadowOf(container).addChild(input)
            val window = AccessibilityWindowInfo.obtain()
            shadowOf(window).apply {
                setType(AccessibilityWindowInfo.TYPE_APPLICATION)
                setActive(true)
                setRoot(container)
            }
            shadowOf(service).setWindows(listOf(window))

            val writer = AccessibilityNodeTextWriter(
                serviceProvider = { service },
                screenSizeProvider = { 1000 to 1000 },
            )
            assertTrue("外层 WebView 容器不可编辑时应回退扫描到聚焦 EditText", writer.available())
            assertEquals(NormalizedPoint(500, 660), writer.focusedInputCenter())

            // 负例：仅有不可编辑聚焦容器时不得把容器当成输入框
            val bareContainer = AccessibilityNodeInfo.obtain().apply {
                packageName = "com.aiou.testapp"
                isFocused = true
                setBoundsInScreen(Rect(40, 120, 1040, 1500))
            }
            val containerOnlyWindow = AccessibilityWindowInfo.obtain()
            shadowOf(containerOnlyWindow).apply {
                setType(AccessibilityWindowInfo.TYPE_APPLICATION)
                setActive(true)
                setRoot(bareContainer)
            }
            shadowOf(service).setWindows(listOf(containerOnlyWindow))
            val containerOnlyWriter = AccessibilityNodeTextWriter(
                serviceProvider = { service },
                screenSizeProvider = { 1000 to 1000 },
            )
            assertFalse("仅有不可编辑聚焦容器时 writer 必须不可用", containerOnlyWriter.available())
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `field inspector reads edit text inside a webview container fallback`() {
        val controller = Robolectric.buildService(AiOuAccessibilityService::class.java).create()
        val service = controller.get()
        try {
            val container = AccessibilityNodeInfo.obtain().apply {
                packageName = "com.aiou.testapp"
                isFocused = true
                setBoundsInScreen(Rect(40, 120, 1040, 1500))
            }
            val input = AccessibilityNodeInfo.obtain().apply {
                packageName = "com.aiou.testapp"
                className = "android.widget.EditText"
                text = "北京"
                isEditable = true
                isFocused = true
                isEnabled = true
                setBoundsInScreen(Rect(100, 600, 900, 720))
            }
            shadowOf(container).addChild(input)
            val window = AccessibilityWindowInfo.obtain()
            shadowOf(window).apply {
                setType(AccessibilityWindowInfo.TYPE_APPLICATION)
                setActive(true)
                setRoot(container)
            }
            shadowOf(service).setWindows(listOf(window))

            val inspector = AccessibilityNodeFieldInspector(serviceProvider = { service })
            val snapshot = inspector.inspectTargetField()
            assertEquals("北京", snapshot?.text)
            assertTrue(snapshot?.focused == true)
            assertEquals("北京", inspector.refreshAndReadback()?.text)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `field inspector gates password readback and clearing on the runtime policy`() {
        val controller = Robolectric.buildService(AiOuAccessibilityService::class.java).create()
        val service = controller.get()
        try {
            val container = AccessibilityNodeInfo.obtain().apply {
                packageName = "com.aiou.testapp"
                isFocused = true
                setBoundsInScreen(Rect(40, 120, 1040, 1500))
            }
            val input = AccessibilityNodeInfo.obtain().apply {
                packageName = "com.aiou.testapp"
                className = "android.widget.EditText"
                text = "••••••"
                isEditable = true
                isFocused = true
                isEnabled = true
                setBoundsInScreen(Rect(100, 600, 900, 720))
            }
            markAsPasswordNode(input)
            shadowOf(container).addChild(input)
            val window = AccessibilityWindowInfo.obtain()
            shadowOf(window).apply {
                setType(AccessibilityWindowInfo.TYPE_APPLICATION)
                setActive(true)
                setRoot(container)
            }
            shadowOf(service).setWindows(listOf(window))

            var clearedText: CharSequence? = "未派发"
            shadowOf(input).setOnPerformActionListener { action, arguments ->
                if (action == AccessibilityNodeInfo.ACTION_SET_TEXT) {
                    clearedText = arguments.getCharSequence(
                        AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                    )
                    true
                } else {
                    false
                }
            }

            // 风险拦截开启（默认 false 策略）：禁止明文回读，也禁止清空密码框。
            val guarded = AccessibilityNodeFieldInspector(serviceProvider = { service })
            val guardedSnapshot = requireNotNull(guarded.inspectTargetField())
            assertTrue(guardedSnapshot.isPassword)
            assertNull("风险拦截开启时密码框不得明文回读", guardedSnapshot.text)
            assertFalse("风险拦截开启时密码框不得被清空", guarded.clearFocusedField())
            assertEquals("未派发", clearedText)

            // 风险拦截关闭：允许回读掩码原文，允许派发 ACTION_SET_TEXT 清空。
            val opened = AccessibilityNodeFieldInspector(
                serviceProvider = { service },
                passwordFieldsAllowed = { true },
            )
            assertEquals("••••••", opened.refreshAndReadback()?.text)
            assertTrue(opened.clearFocusedField())
            assertEquals("", clearedText?.toString())
        } finally {
            controller.destroy()
        }
    }

    /** 真实 `AccessibilityNodeInfo.isPassword` 由 framework 位属性驱动，Robolectric 无 setter。 */
    private fun markAsPasswordNode(node: AccessibilityNodeInfo) {
        val field = AccessibilityNodeInfo::class.java.getDeclaredField("mBooleanProperties")
        field.isAccessible = true
        field.setInt(node, field.getInt(node) or 0x00000100)
    }

    @Test
    fun `transient clipboard activity writes clip on focus and writer cleans up on timeout`() {
        val app = RuntimeEnvironment.getApplication()
        var callbackFired = false
        val requestId = PasteCallbackRegistry.register { callbackFired = true }
        TransientClipboardActivity.stageText(requestId, "剪贴板测试123")

        val intent = Intent(app, TransientClipboardActivity::class.java)
            .putExtra(TransientClipboardActivity.EXTRA_REQUEST_ID, requestId)
        val controller = Robolectric.buildActivity(TransientClipboardActivity::class.java, intent)
            .create()
            .resume()
        controller.get().onWindowFocusChanged(true)
        assertTrue(controller.get().isFinishing)
        controller.destroy()

        assertTrue(callbackFired)
        assertTrue(TransientClipboardActivity.consumeResult(requestId))
        val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertEquals("剪贴板测试123", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
        assertEquals(0, TransientClipboardActivity.pendingStagedCount())
        assertEquals(0, TransientClipboardActivity.pendingResultCount())

        // 超时路径应清理回调与暂存表，不留泄漏
        val executor = Executors.newSingleThreadExecutor()
        try {
            val writer = AndroidClipboardWriter(app, timeoutMs = 20L)
            val result = executor.submit(Callable { writer.writeAndReturnFocus("timeout-test") }).get()
            assertFalse(result)
            assertEquals(0, PasteCallbackRegistry.pendingCount())
            assertEquals(0, TransientClipboardActivity.pendingStagedCount())
            assertEquals(0, TransientClipboardActivity.pendingResultCount())
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun `transient clipboard activity commits via unfocused fallback after delay`() {
        // t0160：仅 create/resume 不触发窗口焦点，推进 looper 时钟越过 150ms fallback 后提交落盘
        val app = RuntimeEnvironment.getApplication()
        var callbackFired = false
        val requestId = PasteCallbackRegistry.register { callbackFired = true }
        TransientClipboardActivity.stageText(requestId, "fallback落盘文本")

        val intent = Intent(app, TransientClipboardActivity::class.java)
            .putExtra(TransientClipboardActivity.EXTRA_REQUEST_ID, requestId)
        val controller = Robolectric.buildActivity(TransientClipboardActivity::class.java, intent)
            .create()
            .start()
            .visible()
            .resume()
        assertFalse("未聚焦前不应已提交（区分焦点路径与 fallback 路径）", controller.get().isFinishing)
        // 钉住 150ms 时窗：未达延迟不提交，越过后 fallback 提交（防焦点路径假绿）
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(149))
        assertFalse("fallback 延迟未达不应提交", controller.get().isFinishing)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(2))
        assertTrue(controller.get().isFinishing)
        controller.destroy()

        assertTrue(callbackFired)
        assertTrue(TransientClipboardActivity.consumeResult(requestId))
        val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertEquals("fallback落盘文本", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
        assertEquals(0, TransientClipboardActivity.pendingStagedCount())
        assertEquals(0, TransientClipboardActivity.pendingResultCount())
    }

    @Test
    fun `accessibility config enables interactive windows while strictly forbidding gestures`() {
        val configFile = File("src/main/res/xml/accessibility_service_config.xml")
        assertTrue("应存在无障碍配置文件", configFile.exists())
        val xml = configFile.readText()
        assertTrue("需启用窗口内容读取以定位粘贴浮窗", xml.contains("android:canRetrieveWindowContent=\"true\""))
        assertTrue("需启用跨交互窗口读取标志", xml.contains("flagRetrieveInteractiveWindows"))
        assertFalse("严禁声明无障碍手势权限", xml.contains("canPerformGestures"))
    }

    @Test
    fun `transient clipboard activity isolates task stack and disables window animation`() {
        val app = RuntimeEnvironment.getApplication()
        val info = app.packageManager.getActivityInfo(
            ComponentName(app, TransientClipboardActivity::class.java),
            0,
        )
        assertEquals("瞬态剪贴板页不得复用主任务栈", "", info.taskAffinity.orEmpty())
        assertEquals(
            "瞬态剪贴板页须以 singleInstance 独占任务栈，避免拉起 MainActivity/AgentSettingsActivity",
            ActivityInfo.LAUNCH_SINGLE_INSTANCE,
            info.launchMode,
        )
        assertTrue(
            "瞬态剪贴板页须声明 excludeFromRecents",
            (info.flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS) != 0,
        )
        assertTrue(
            "瞬态剪贴板页须声明 noHistory",
            (info.flags and ActivityInfo.FLAG_NO_HISTORY) != 0,
        )

        val executor = Executors.newSingleThreadExecutor()
        try {
            val writer = AndroidClipboardWriter(app, timeoutMs = 20L)
            executor.submit(Callable { writer.writeAndReturnFocus("isolate-check") }).get()
            val started = Shadows.shadowOf(app).nextStartedActivity
            assertNotNull("应发起 TransientClipboardActivity 启动 Intent", started)
            assertTrue(
                "应携带 FLAG_ACTIVITY_NEW_TASK",
                (started.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0,
            )
            assertTrue(
                "应携带 FLAG_ACTIVITY_NO_ANIMATION 避免闪烁切换",
                (started.flags and Intent.FLAG_ACTIVITY_NO_ANIMATION) != 0,
            )
        } finally {
            executor.shutdownNow()
        }
    }
}
