package com.aiou.agent.input

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo

/** 文字输入增强选项：支持清空重填与确认上屏后顺手提交。 */
data class TextInputOptions(
    val clearFirst: Boolean = false,
    val submit: Boolean = false,
)

/** 目标可编辑输入框状态快照；密码框强制 `text = null` 以杜绝任何明文回读。 */
data class InputFieldSnapshot(
    val exists: Boolean,
    val text: String?,
    val isPassword: Boolean,
    val focused: Boolean = true,
    val hintText: String? = null,
)

/** 输入框前检、清空与写后即时刷新回读接口。 */
interface NodeFieldInspector {
    fun inspectTargetField(targetPoint: NormalizedPoint? = null): InputFieldSnapshot?
    fun refreshAndReadback(targetPoint: NormalizedPoint? = null): InputFieldSnapshot?
    fun clearFocusedField(): Boolean
}

/** Android 13+ (API 33) 无障碍输入法会话连接最小适配接缝，便于离线单测完整验证回退链。 */
interface ImeInputConnectionAdapter {
    fun finishComposingText(): Boolean
    fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean
    fun commitText(text: CharSequence, newCursorPosition: Int): Boolean
}

/** 第 1.5 级中间通道：在 `ACTION_SET_TEXT` 不可用且进入剪贴板长按粘贴前，通过系统输入法整段直交文本。 */
interface ImeTextCommitter {
    fun isSupported(): Boolean
    fun commitWholeText(text: String, clearFirst: Boolean = false): Boolean
}

/**
 * 基于 API 33+ `AccessibilityService.InputMethod` 的整段直交实现：
 * - 不注册任何实体键盘、不切换系统默认输入法；
 * - 在 API < 33、ROM 未暴露 `InputMethod` 或目标无活跃输入连接时平滑返回 `false`，交由剪贴板粘贴菜单降级。
 */
class AccessibilityImeTextCommitter(
    private val serviceProvider: () -> AccessibilityService? = { null },
    private val sdkIntProvider: () -> Int = { Build.VERSION.SDK_INT },
    private val connectionProvider: (() -> ImeInputConnectionAdapter?)? = null,
) : ImeTextCommitter {

    override fun isSupported(): Boolean {
        if (sdkIntProvider() < Build.VERSION_CODES.TIRAMISU) return false
        return resolveConnection() != null
    }

    override fun commitWholeText(text: String, clearFirst: Boolean): Boolean {
        if (sdkIntProvider() < Build.VERSION_CODES.TIRAMISU) return false
        val conn = resolveConnection() ?: return false
        return runCatching {
            conn.finishComposingText()
            if (clearFirst) {
                conn.deleteSurroundingText(MAX_CLEAR_CHARS, MAX_CLEAR_CHARS)
            }
            conn.commitText(text, 1)
        }.getOrDefault(false)
    }

    private fun resolveConnection(): ImeInputConnectionAdapter? {
        connectionProvider?.let { return it.invoke() }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        val service = serviceProvider() ?: return null
        return Api33ImeBridge.wrap(service)
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private object Api33ImeBridge {
        fun wrap(service: AccessibilityService): ImeInputConnectionAdapter? {
            val ic = runCatching { service.inputMethod?.currentInputConnection }.getOrNull() ?: return null
            return object : ImeInputConnectionAdapter {
                override fun finishComposingText(): Boolean = runCatching {
                    ic.commitText("", 1, null)
                    true
                }.getOrDefault(false)

                override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean = runCatching {
                    ic.deleteSurroundingText(beforeLength, afterLength)
                    true
                }.getOrDefault(false)

                override fun commitText(text: CharSequence, newCursorPosition: Int): Boolean = runCatching {
                    ic.commitText(text, newCursorPosition, null)
                    true
                }.getOrDefault(false)
            }
        }
    }

    companion object {
        private const val MAX_CLEAR_CHARS = 4_096
    }
}

/** 基于 `AccessibilityService` 实时刷新目标输入框并执行回读（密码框严格拒绝明文回读）。 */
class AccessibilityNodeFieldInspector(
    private val serviceProvider: () -> AccessibilityService?,
) : NodeFieldInspector {

    override fun inspectTargetField(targetPoint: NormalizedPoint?): InputFieldSnapshot? =
        readFocusedEditable(refreshFirst = false)

    override fun refreshAndReadback(targetPoint: NormalizedPoint?): InputFieldSnapshot? =
        readFocusedEditable(refreshFirst = true)

    override fun clearFocusedField(): Boolean {
        val node = findFocusedEditableNode() ?: return false
        return try {
            if (node.isPassword) return false
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
            }
            node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        } finally {
            node.safeRecycle()
        }
    }

    private fun readFocusedEditable(refreshFirst: Boolean): InputFieldSnapshot? {
        val node = findFocusedEditableNode() ?: return null
        return try {
            if (refreshFirst) {
                runCatching { node.refresh() }
            }
            val isPwd = node.isPassword
            val hint = node.hintText?.toString()?.takeIf { it.isNotEmpty() }
            val actualText = if (isPwd) {
                null
            } else {
                extractCommittedEditableText(node, hint)
            }
            InputFieldSnapshot(
                exists = true,
                text = actualText,
                isPassword = isPwd,
                focused = node.isFocused,
                hintText = hint,
            )
        } finally {
            node.safeRecycle()
        }
    }

    private fun extractCommittedEditableText(node: AccessibilityNodeInfo, hint: String?): String {
        if (node.isShowingHintText) return ""
        val raw = node.text?.toString().orEmpty()
        if (raw.isEmpty()) return ""
        if (hint != null && raw == hint) return ""
        return raw
    }

    private fun findFocusedEditableNode(): AccessibilityNodeInfo? {
        val service = serviceProvider() ?: return null
        val direct = service.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (direct != null) {
            if (direct.isEditable || direct.className?.toString()?.endsWith("EditText") == true || direct.isPassword) {
                return direct
            }
            direct.safeRecycle()
        }
        val windows = service.windows.orEmpty()
        for (window in windows) {
            if (!window.isActive) continue
            val root = window.root ?: continue
            val queue = ArrayDeque<AccessibilityNodeInfo>()
            queue.add(root)
            while (queue.isNotEmpty()) {
                val n = queue.removeFirst()
                val editable = n.isEditable || n.className?.toString()?.endsWith("EditText") == true
                if (editable && n.isFocused) {
                    queue.forEach { it.safeRecycle() }
                    return n
                }
                for (i in 0 until n.childCount) {
                    n.getChild(i)?.let(queue::add)
                }
                n.safeRecycle()
            }
        }
        return null
    }
}

/** 文字输入诚实回执：记录实际生效通道、回读校验是否匹配、非密码框当前文本摘要及顺手提交结果。 */
data class TextInputReceipt(
    val route: InputRoute,
    val verified: Boolean,
    val readbackPreview: String? = null,
    val submitted: Boolean = false,
    val submitRoute: SubmitRoute? = null,
    val clearedFirst: Boolean = false,
    val diagnosticNote: String = "",
) {
    fun formatHonestSummary(requestedText: String): String = buildString {
        append("通道=").append(routeLabel(route))
        if (clearedFirst) append("，已先清空原内容")
        if (verified) {
            append("，回读一致")
        } else {
            append("，回读不一致")
        }
        if (readbackPreview != null) {
            val preview = readbackPreview.replace('\n', ' ').take(MAX_PREVIEW_CHARS)
            append("（当前框内文本：「").append(preview).append("」）")
        } else if (diagnosticNote.isNotBlank()) {
            append("（").append(diagnosticNote).append("）")
        } else {
            val wanted = requestedText.take(20)
            append("（目标文本：「").append(wanted).append("」）")
        }
        if (submitted && submitRoute != null) {
            append("，已触发提交(").append(submitRoute.name.lowercase()).append(")")
        } else if (diagnosticNote.contains("未触发提交")) {
            append("，因回读未确认已跳过盲提交")
        }
    }

    companion object {
        private const val MAX_PREVIEW_CHARS = 32

        fun routeLabel(route: InputRoute): String = when (route) {
            InputRoute.EMPTY -> "空文本跳过(EMPTY)"
            InputRoute.NODE_SET_TEXT -> "无障碍直填(NODE_SET_TEXT)"
            InputRoute.IME_COMMIT_TEXT -> "输入法整段直交(IME_COMMIT_TEXT)"
            InputRoute.MOUSE_PASTE_MENU -> "剪贴板粘贴菜单(MOUSE_PASTE_MENU)"
            InputRoute.PAGE_KEYPAD_TAP -> "页面数字盘(PAGE_KEYPAD_TAP)"
            InputRoute.SOFT_KEYBOARD_TAP -> "短文本软键盘(SOFT_KEYBOARD_TAP)"
        }
    }
}
