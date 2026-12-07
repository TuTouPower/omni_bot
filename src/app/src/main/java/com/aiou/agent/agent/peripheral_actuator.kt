package com.aiou.agent.agent

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.aiou.agent.bridge.BleHidClient
import com.aiou.agent.bridge.HidLinkException
import com.aiou.agent.bridge.HidMode
import com.aiou.agent.executor.ExecutorAborted
import com.aiou.agent.executor.PointerExecutor
import com.aiou.agent.input.AccessibilityKeypadLocator
import com.aiou.agent.input.AccessibilityNodeTextWriter
import com.aiou.agent.input.AccessibilityPasteMenuLocator
import com.aiou.agent.input.AccessibilitySubmitActionLocator
import com.aiou.agent.input.AndroidClipboardWriter
import com.aiou.agent.input.MouseMenuClipboardPaster
import com.aiou.agent.input.PointerExecutorTapper
import com.aiou.agent.input.TextInputException
import com.aiou.agent.input.TextInputRouter
import com.aiou.agent.service.AiOuAccessibilityService

private val VALID_PACKAGE_NAME = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+$")

/** 校验应用拉起目标：仅允许安全深链（aiou://）或受当前模式围栏放行的包名。 */
internal fun isLaunchTargetAllowed(
    target: String,
    scopeMode: AgentScopeMode = AgentScopeMode.DEV_TEST,
    packageAllowed: (String) -> Boolean = { pkg -> AgentPackages.isPackageAllowed(pkg, scopeMode) },
): Boolean {
    val trimmed = target.trim()
    if (trimmed.isEmpty()) return false
    if (trimmed.contains("://")) {
        return trimmed.startsWith("aiou://", ignoreCase = true)
    }
    if (trimmed.contains(':')) return false
    if (scopeMode == AgentScopeMode.DAILY) return true
    return packageAllowed(trimmed)
}

internal object InstalledAppResolver {
    private val ALIASES: Map<String, List<String>> = mapOf(
        "美团" to listOf("com.sankuai.meituan", "com.sankuai.meituan.takeoutnew"),
        "美团外卖" to listOf("com.sankuai.meituan.takeoutnew", "com.sankuai.meituan"),
        "com.meituan.android" to listOf("com.sankuai.meituan", "com.sankuai.meituan.takeoutnew"),
        "com.meituan" to listOf("com.sankuai.meituan"),
        "大众点评" to listOf("com.dianping.v1"),
        "点评" to listOf("com.dianping.v1"),
        "com.dianping" to listOf("com.dianping.v1"),
        "饿了么" to listOf("me.ele"),
        "com.eleme" to listOf("me.ele"),
        "me.ele.android" to listOf("me.ele"),
        "微信" to listOf("com.tencent.mm"),
        "wechat" to listOf("com.tencent.mm"),
        "企业微信" to listOf("com.tencent.wework"),
        "qq" to listOf("com.tencent.mobileqq"),
        "淘宝" to listOf("com.taobao.taobao"),
        "手机淘宝" to listOf("com.taobao.taobao"),
        "闲鱼" to listOf("com.taobao.idlefish"),
        "com.xianyu.app" to listOf("com.taobao.idlefish"),
        "飞猪" to listOf("com.taobao.trip"),
        "飞猪旅行" to listOf("com.taobao.trip"),
        "支付宝" to listOf("com.eg.android.AlipayGphone"),
        "com.alipay.android" to listOf("com.eg.android.AlipayGphone"),
        "京东" to listOf("com.jingdong.app.mall"),
        "com.jd.app" to listOf("com.jingdong.app.mall"),
        "拼多多" to listOf("com.xunmeng.pinduoduo"),
        "com.pinduoduo" to listOf("com.xunmeng.pinduoduo"),
        "小红书" to listOf("com.xingin.xhs"),
        "com.xiaohongshu.app" to listOf("com.xingin.xhs"),
        "com.xiaohongshu" to listOf("com.xingin.xhs"),
        "抖音" to listOf("com.ss.android.ugc.aweme"),
        "com.douyin.app" to listOf("com.ss.android.ugc.aweme"),
        "com.bytedance.douyin" to listOf("com.ss.android.ugc.aweme"),
        "哔哩哔哩" to listOf("tv.danmaku.bili", "com.bilibili.app.in"),
        "b站" to listOf("tv.danmaku.bili", "com.bilibili.app.in"),
        "bilibili" to listOf("tv.danmaku.bili", "com.bilibili.app.in"),
        "com.bilibili.app" to listOf("tv.danmaku.bili"),
        "高德地图" to listOf("com.autonavi.minimap"),
        "高德" to listOf("com.autonavi.minimap"),
        "com.amap.android" to listOf("com.autonavi.minimap"),
        "百度地图" to listOf("com.baidu.BaiduMap"),
        "滴滴" to listOf("com.sdu.didi.psnger"),
        "滴滴出行" to listOf("com.sdu.didi.psnger"),
        "设置" to listOf("com.android.settings"),
        "系统设置" to listOf("com.android.settings"),
    )

    private val GENERIC_PKG_TOKENS = setOf("com", "org", "net", "cn", "app", "android", "mobile", "client", "hd", "lite")

    fun resolvePackage(context: Context, rawTarget: String): String? {
        val clean = rawTarget.trim()
        if (clean.isEmpty()) return null
        val pm = context.packageManager
        if (VALID_PACKAGE_NAME.matches(clean) && pm.getLaunchIntentForPackage(clean) != null) {
            return clean
        }
        val key = clean.lowercase()
        ALIASES[key]?.firstOrNull { candidate -> pm.getLaunchIntentForPackage(candidate) != null }?.let { return it }
        val installed = queryLaunchableApps(context)
        return resolveCandidatePackage(clean, installed)
    }

    internal fun resolveCandidatePackage(
        rawTarget: String,
        installedApps: List<Pair<String, String>>,
    ): String? {
        val clean = rawTarget.trim()
        if (clean.isEmpty()) return null
        val key = clean.lowercase()
        val installedPkgs = installedApps.map { it.first }.toSet()
        ALIASES[key]?.firstOrNull { it in installedPkgs }?.let { return it }
        installedApps.firstOrNull { (pkg, _) -> pkg.equals(clean, ignoreCase = true) }?.let { return it.first }
        installedApps.firstOrNull { (_, label) -> label.equals(clean, ignoreCase = true) }?.let { return it.first }
        if (clean.length >= 2) {
            installedApps.firstOrNull { (_, label) ->
                label.isNotBlank() && (label.contains(clean, ignoreCase = true) || clean.contains(label, ignoreCase = true))
            }?.let { return it.first }
        }
        if (clean.contains('.')) {
            val tokens = clean.split('.')
                .map { it.lowercase() }
                .filter { it.length >= 3 && it !in GENERIC_PKG_TOKENS }
            if (tokens.isNotEmpty()) {
                installedApps.firstOrNull { (pkg, _) ->
                    val pkgLower = pkg.lowercase()
                    tokens.any { token -> pkgLower.contains(token) }
                }?.let { return it.first }
            }
        }
        return null
    }

    fun summarizeInstalledApps(context: Context, maxCount: Int = 200): String {
        val apps = queryLaunchableApps(context)
            .filter { (pkg, _) -> pkg != AgentPackages.SELF_APP }
            .distinctBy { it.first }
            .take(maxCount)
        if (apps.isEmpty()) return ""
        return apps.joinToString("、") { (pkg, label) ->
            if (label.isNotBlank()) "$label($pkg)" else pkg
        }
    }

    fun listInstalledAppsFormatted(context: Context, query: String = ""): String {
        val q = query.trim()
        val apps = queryLaunchableApps(context)
            .filter { (pkg, _) -> pkg != AgentPackages.SELF_APP }
            .distinctBy { it.first }
        val filtered = if (q.isEmpty()) {
            apps
        } else {
            val aliasCandidates = ALIASES[q.lowercase()].orEmpty().toSet()
            apps.filter { (pkg, label) ->
                pkg in aliasCandidates ||
                    label.contains(q, ignoreCase = true) ||
                    pkg.contains(q, ignoreCase = true)
            }
        }
        if (filtered.isEmpty()) {
            return if (q.isEmpty()) "未读取到本机已安装应用" else "本机未找到名称或包名包含「$q」的已安装应用"
        }
        return filtered.joinToString("\n") { (pkg, label) ->
            if (label.isNotBlank()) "- $label：$pkg" else "- $pkg"
        }
    }

    fun resolveAppLabel(context: Context, packageName: String): String {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return ""
        return runCatching {
            val pm = context.packageManager
            val appInfo = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(appInfo).toString().trim().ifBlank { pkg }
        }.getOrDefault(pkg)
    }

    private fun queryLaunchableApps(context: Context): List<Pair<String, String>> = runCatching {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        val resolved = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        resolved.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val label = info.loadLabel(pm).toString().trim()
            pkg to label
        }.distinctBy { it.first }
    }.getOrDefault(emptyList())
}

internal fun launchAllowedTarget(
    context: Context,
    target: String,
    scopeMode: AgentScopeMode = AgentScopeMode.DEV_TEST,
): Boolean {
    val clean = target.trim()
    if (!isLaunchTargetAllowed(clean, scopeMode)) return false
    return runCatching {
        val intent = if (clean.contains("://")) {
            Intent(Intent.ACTION_VIEW, Uri.parse(clean))
        } else {
            val resolvedPkg = if (scopeMode == AgentScopeMode.DAILY) {
                InstalledAppResolver.resolvePackage(context, clean) ?: return false
            } else {
                clean
            }
            if (!AgentPackages.isPackageAllowed(resolvedPkg, scopeMode)) return false
            context.packageManager.getLaunchIntentForPackage(resolvedPkg) ?: return false
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}

internal fun buildStandaloneTextRouter(context: Context, executor: PointerExecutor): TextInputRouter {
    val tapper = PointerExecutorTapper(executor)
    val nodeWriter = AccessibilityNodeTextWriter(serviceProvider = { AiOuAccessibilityService.instance })
    val clipboardPaster = MouseMenuClipboardPaster(
        clipboardWriter = AndroidClipboardWriter(context),
        pointer = tapper,
        pasteMenuLocator = AccessibilityPasteMenuLocator(serviceProvider = { AiOuAccessibilityService.instance }),
        inputAnchorProvider = { nodeWriter.focusedInputCenter() },
    )
    return TextInputRouter(
        pointer = tapper,
        nodeWriter = nodeWriter,
        clipboardPaster = clipboardPaster,
        keypadLocator = AccessibilityKeypadLocator(serviceProvider = { AiOuAccessibilityService.instance }),
        submitLocator = AccessibilitySubmitActionLocator(serviceProvider = { AiOuAccessibilityService.instance }),
    )
}

/** 外设连接与板载唤醒词状态快照，供设置页与主界面观察。 */
internal data class PeripheralStatusSnapshot(
    val connected: Boolean = false,
    val linkSummary: String = "外设未连接",
    val mode: HidMode = HidMode.UNKNOWN,
    val wakeWords: List<String> = emptyList(),
    val activeWakeWord: String = "",
    val wakeCatalogError: String? = null,
    val lastError: String? = null,
    val blePaired: Boolean? = null,
    val pairingWindowOpen: Boolean? = null,
    val pairingWindowRemainingSec: Int? = null,
    val fwVersion: String = "",
    val otaSlot: String = "",
    val otaState: String = "",
    val otaRollbackDetected: Boolean = false,
    val otaLastInvalidSlot: String? = null,
)

/** 端侧任务执行器：将 LocalAgentRuntime 动作绑定到纯鼠标 PointerExecutor、免键盘 TextInputRouter 与全局急停。 */
internal class PeripheralActuator(
    private val clientProvider: () -> BleHidClient?,
    private val pointerProvider: () -> PointerExecutor?,
    private val textRouterProvider: () -> TextInputRouter?,
    private val launcher: (String) -> Boolean,
    private val stop: HardStopController,
    private val sleeper: (Long) -> Unit = { Thread.sleep(it) },
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val uiSignatureProvider: (() -> String?)? = null,
) : Actuator {
    override fun execute(action: AgentAction): ExecutionResult {
        if (stop.isStopped()) return ExecutionResult(false, "已急停")
        return try {
            dispatchAction(action)
        } catch (e: ExecutorAborted) {
            ExecutionResult(false, e.message ?: "外设执行中止")
        } catch (e: TextInputException) {
            ExecutionResult(false, e.message ?: "文字输入失败")
        } catch (e: HidLinkException) {
            ExecutionResult(false, e.message ?: "外设通信失败")
        } catch (e: Exception) {
            ExecutionResult(false, e.message ?: "执行异常")
        }
    }

    override fun releaseAll() {
        runCatching { clientProvider()?.emergencyStop() }
    }

    private fun dispatchAction(action: AgentAction): ExecutionResult = when (action) {
        is AgentAction.Tap -> runPointer { it.tap(action.x, action.y) }
        is AgentAction.LongPress -> runPointer { it.longPress(action.x, action.y, DEFAULT_HOLD_MS) }
        is AgentAction.Swipe -> runPointer {
            it.swipe(action.x1, action.y1, action.x2, action.y2, action.durationMs)
        }
        is AgentAction.Type -> handleType(action.text)
        is AgentAction.Key -> handleKey(action.combo)
        is AgentAction.Launch -> if (launcher(action.packageName)) {
            settlePostLaunchWindow()
            ExecutionResult(true)
        } else {
            ExecutionResult(false, "无法打开目标应用：${action.packageName}")
        }
        is AgentAction.Wait -> {
            waitAdaptively(action.ms.toLong())
            ExecutionResult(!stop.isStopped(), if (stop.isStopped()) "已急停" else "")
        }
        AgentAction.Back -> runClient { it.send("back") }
        AgentAction.Home -> runClient { it.send("homescreen") }
        AgentAction.Finish, is AgentAction.ListApps, AgentAction.ReadScreen, AgentAction.RequestImage, is AgentAction.Remember -> ExecutionResult(true)
        is AgentAction.TapElement -> {
            val x = action.fallbackX
            val y = action.fallbackY
            if (x != null && y != null) {
                runPointer { it.tap(x, y) }
            } else {
                ExecutionResult(false, "未找到控件「${action.target}」且无回退坐标")
            }
        }
    }

    private fun handleType(text: String): ExecutionResult {
        val router = textRouterProvider() ?: return ExecutionResult(false, "文字输入路由未就绪")
        val route = router.dispatch(text)
        val committed = route != com.aiou.agent.input.InputRoute.EMPTY
        return ExecutionResult(
            ok = true,
            reason = if (committed) "" else "输入内容为空，未执行上屏",
            textCommitted = committed,
        )
    }

    private fun handleKey(combo: String): ExecutionResult = when (combo.trim().lowercase()) {
        "back" -> runClient { it.send("back") }
        "home", "homescreen" -> runClient { it.send("homescreen") }
        "enter", "return", "search", "send", "done", "go" -> runText { it.submit() }
        else -> ExecutionResult(false, "纯鼠标外设不支持实体按键组合：$combo")
    }

    private inline fun runPointer(block: (PointerExecutor) -> Unit): ExecutionResult {
        val pointer = pointerProvider() ?: return ExecutionResult(false, "外设未连接，无法执行指针操作")
        block(pointer)
        return ExecutionResult(true)
    }

    private inline fun runClient(block: (BleHidClient) -> Unit): ExecutionResult {
        val client = clientProvider() ?: return ExecutionResult(false, "外设未连接，无法发送指令")
        block(client)
        return ExecutionResult(true)
    }

    private inline fun runText(block: (TextInputRouter) -> Any?): ExecutionResult {
        val router = textRouterProvider() ?: return ExecutionResult(false, "文字输入路由未就绪")
        block(router)
        return ExecutionResult(true)
    }

    private fun settlePostLaunchWindow() {
        if (uiSignatureProvider == null || stop.isStopped()) return
        waitAdaptively(LAUNCH_TRANSITION_TIMEOUT_MS)
        if (!stop.isStopped()) {
            sleeper(LAUNCH_ANIMATION_SETTLE_MS)
        }
    }

    private fun waitAdaptively(ms: Long) {
        val budget = ms.coerceAtLeast(0L)
        if (budget == 0L || stop.isStopped()) return
        val initialSignature = uiSignatureProvider?.invoke()
        val startMs = clockMs()
        var slept = 0L
        while (!stop.isStopped()) {
            val elapsed = maxOf(slept, clockMs() - startMs)
            val remaining = budget - elapsed
            if (remaining <= 0L) break
            val chunk = minOf(remaining, WAIT_SLICE_MS)
            sleeper(chunk)
            slept += chunk
            if (stop.isStopped()) break
            val currentSignature = uiSignatureProvider?.invoke()
            if (initialSignature != null && currentSignature != null && currentSignature != initialSignature) {
                break
            }
        }
    }

    private companion object {
        const val DEFAULT_HOLD_MS = 650
        const val WAIT_SLICE_MS = 100L
        const val LAUNCH_TRANSITION_TIMEOUT_MS = 800L
        const val LAUNCH_ANIMATION_SETTLE_MS = 150L
    }
}
