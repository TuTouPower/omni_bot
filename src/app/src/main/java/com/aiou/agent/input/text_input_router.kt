package com.aiou.agent.input

import com.aiou.agent.agent.ActionErrorCode
import com.aiou.agent.executor.PointerExecutor

class TextInputException(
    message: String,
    val errorCode: ActionErrorCode = ActionErrorCode.TEXT_INPUT_FAILED,
) : Exception(message)

/** 0..1000 归一化屏幕坐标。 */
data class NormalizedPoint(val x: Int, val y: Int) {
    init {
        require(x in 0..1000 && y in 0..1000) {
            "归一化坐标超出 0..1000 范围: ($x, $y)"
        }
    }
}

/** 目标输入框定位线索；优先在软键盘稳定后重读无障碍聚焦框坐标，避免坐标上移偏差。 */
data class TextInputTarget(
    val point: NormalizedPoint? = null,
    val ensureFocusTap: Boolean = true,
)

/** 免实体键盘多级输入路由结果（含 API 33+ 输入法整段提交中间通道）。 */
enum class InputRoute {
    EMPTY,
    NODE_SET_TEXT,
    IME_COMMIT_TEXT,
    MOUSE_PASTE_MENU,
    PAGE_KEYPAD_TAP,
    SOFT_KEYBOARD_TAP,
}

/** 无实体回车键时的提交/确认动作路由结果。 */
enum class SubmitRoute {
    PAGE_SUBMIT_BUTTON,
    SOFT_KEYBOARD_ACTION_KEY,
}

/** 纯鼠标/指针执行接缝，不包含任何外设键盘打字或组合键指令。 */
interface PointerTapper {
    fun tap(x: Int, y: Int)
    fun longPress(x: Int, y: Int, durationMs: Int = DEFAULT_LONG_PRESS_MS)

    companion object {
        const val DEFAULT_LONG_PRESS_MS = 650
    }
}

/** 将双模/纯鼠标 PointerExecutor 适配为纯指针点击接口。 */
class PointerExecutorTapper(
    private val executor: PointerExecutor,
) : PointerTapper {
    override fun tap(x: Int, y: Int) = executor.tap(x, y)
    override fun longPress(x: Int, y: Int, durationMs: Int) = executor.longPress(x, y, durationMs)
}

/** 第 1 级：无障碍节点直填。 */
interface NodeTextWriter {
    fun available(): Boolean
    fun write(text: String): Boolean
    fun focusedInputCenter(): NormalizedPoint? = null
}

/** 写入系统剪贴板并交还焦点至原前台应用。 */
interface ClipboardWriter {
    fun writeAndReturnFocus(text: String): Boolean
}

/** 定位长按唤出的系统/网页「粘贴」气泡或输入法剪贴板入口。 */
interface PasteMenuLocator {
    fun findPasteButton(): NormalizedPoint?
}

/** 第 2 级剪贴板 + 鼠标粘贴菜单执行结果。 */
sealed class PasteAttemptResult {
    object Pasted : PasteAttemptResult()
    data class NotPasted(val reason: String) : PasteAttemptResult()
}

interface ClipboardPaster {
    fun paste(text: String, target: TextInputTarget = TextInputTarget()): PasteAttemptResult
}

/**
 * 第 2 级实现：先确认存在有效输入框锚点 → 写剪贴板并交还焦点 → 聚焦等待软键盘稳定后重读输入框最新坐标 →
 * 驱动外设长按唤出上下文菜单 → 轮询定位「粘贴」按钮并点击；未定位到时绝不盲点。
 */
class MouseMenuClipboardPaster(
    private val clipboardWriter: ClipboardWriter,
    private val pointer: PointerTapper,
    private val pasteMenuLocator: PasteMenuLocator,
    private val inputAnchorProvider: () -> NormalizedPoint? = { null },
    private val sleeper: (Long) -> Unit = { Thread.sleep(it) },
    private val postFocusSettleMs: Long = 450L,
    private val imeSettleMs: Long = 400L,
    private val longPressMs: Int = PointerTapper.DEFAULT_LONG_PRESS_MS,
    private val menuPollAttempts: Int = 6,
    private val menuPollIntervalMs: Long = 150L,
) : ClipboardPaster {
    override fun paste(text: String, target: TextInputTarget): PasteAttemptResult {
        val preCheckAnchor = target.point ?: inputAnchorProvider()
            ?: return PasteAttemptResult.NotPasted("无法定位目标输入框坐标")

        if (!clipboardWriter.writeAndReturnFocus(text)) {
            return PasteAttemptResult.NotPasted("系统剪贴板写入或焦点交还失败")
        }
        if (postFocusSettleMs > 0) sleeper(postFocusSettleMs)

        if (target.ensureFocusTap) {
            pointer.tap(preCheckAnchor.x, preCheckAnchor.y)
            if (imeSettleMs > 0) sleeper(imeSettleMs)
        }

        val freshAnchor = inputAnchorProvider() ?: target.point
            ?: return PasteAttemptResult.NotPasted("无法定位目标输入框坐标")

        pointer.longPress(freshAnchor.x, freshAnchor.y, longPressMs)
        return pollAndTapPasteMenu()
    }

    private fun pollAndTapPasteMenu(): PasteAttemptResult {
        repeat(menuPollAttempts.coerceAtLeast(1)) {
            if (menuPollIntervalMs > 0) sleeper(menuPollIntervalMs)
            val button = pasteMenuLocator.findPasteButton()
            if (button != null) {
                pointer.tap(button.x, button.y)
                return PasteAttemptResult.Pasted
            }
        }
        return PasteAttemptResult.NotPasted("长按后未定位到「粘贴」菜单入口")
    }
}

/** 第 3 级页面自带数字盘与第 4 级短文本屏幕软键盘按键定位器。 */
interface KeypadLocator {
    fun findPageKeypad(text: String): List<NormalizedPoint>?
    fun findSoftKeyboardKeys(text: String): List<NormalizedPoint>?
}

/** 提交/确认动作定位器：优先页面按钮，其次屏幕软键盘右下角动作键。 */
interface SubmitActionLocator {
    fun findPageSubmitButton(): NormalizedPoint?
    fun findSoftKeyboardActionKey(): NormalizedPoint?
}

/**
 * 免实体键盘多级文字输入路由器（`t058` 升级版）：
 * 1. 优先无障碍 `ACTION_SET_TEXT` 直填；
 * 1.5. 直填不可用时，在支持的系统（API 33+）上优先经系统输入法整段直交中间通道（`IME_COMMIT_TEXT`）提交；
 * 2. 再次剪贴板写入 + 交还焦点 + 外设长按唤出「粘贴」菜单并点击；
 * 3. 再次识别页面自带数字/自定义按键面板由鼠标依次点击；
 * 4. 最后仅对短英文/数字/常用符号点击屏幕软键盘兜底；
 * 每次输入完成后立刻刷新回读输入框并返回诚实回执（实际通道 + 回读匹配 + 非密码框当前文本摘要）；
 * 密码框严格拒绝明文回读与追加写入；全链路零实体键盘指令。
 */
class TextInputRouter(
    private val pointer: PointerTapper? = null,
    private val nodeWriter: NodeTextWriter? = null,
    private val imeCommitter: ImeTextCommitter? = null,
    private val clipboardPaster: ClipboardPaster? = null,
    private val keypadLocator: KeypadLocator? = null,
    private val submitLocator: SubmitActionLocator? = null,
    private val fieldInspector: NodeFieldInspector? = null,
    private val maxSoftKeyboardLength: Int = DEFAULT_MAX_SOFT_KEYBOARD_LENGTH,
    private val keyTapIntervalMs: Long = 80L,
    private val focusSettleMs: Long = 200L,
    private val softKeyboardSettleMs: Long = 350L,
    private val sleeper: (Long) -> Unit = { Thread.sleep(it) },
) {
    fun dispatch(text: String, target: TextInputTarget = TextInputTarget()): InputRoute =
        dispatchWithReceipt(text, target, TextInputOptions()).route

    fun dispatchWithReceipt(
        text: String,
        target: TextInputTarget = TextInputTarget(),
        options: TextInputOptions = TextInputOptions(),
    ): TextInputReceipt {
        if (text.contains('\n') || text.contains('\r')) {
            throw TextInputException("输入文本不支持换行符")
        }
        if (text.isEmpty() && !options.clearFirst) {
            return TextInputReceipt(route = InputRoute.EMPTY, verified = true)
        }

        val focusedTarget = ensureTargetFocused(target)
        val preField = fieldInspector?.inspectTargetField(focusedTarget.point)
        if (preField?.isPassword == true) {
            if (!options.clearFirst) {
                throw TextInputException(
                    "目标输入框为密码框，拒绝追加写入与明文回读，请交由本人手动输入",
                    errorCode = ActionErrorCode.PASSWORD_FIELD_RESTRICTED,
                )
            }
        }

        val clearedByInspector = if (options.clearFirst && preField?.isPassword != true) {
            fieldInspector?.clearFocusedField() ?: false
        } else {
            false
        }

        if (text.isEmpty()) {
            val postClear = fieldInspector?.refreshAndReadback(focusedTarget.point)
            val emptyVerified = postClear == null || (!postClear.isPassword && postClear.text.isNullOrEmpty())
            return TextInputReceipt(
                route = InputRoute.EMPTY,
                verified = emptyVerified,
                readbackPreview = postClear?.takeIf { !it.isPassword }?.text,
                clearedFirst = clearedByInspector,
            )
        }

        val route = executeRouteCascade(
            text = text,
            focusedTarget = focusedTarget,
            clearViaImeNeeded = options.clearFirst && !clearedByInspector,
        )

        val postField = fieldInspector?.refreshAndReadback(focusedTarget.point)
        val (verified, preview, baseNote) = evaluateReadback(text, options.clearFirst, postField)

        var didSubmit = false
        var submitRoute: SubmitRoute? = null
        var finalNote = baseNote
        if (options.submit) {
            if (verified) {
                submitRoute = submit()
                didSubmit = true
            } else {
                finalNote = if (baseNote.isBlank()) "回读未匹配目标文本，未触发提交" else "$baseNote；回读未匹配目标文本，未触发提交"
            }
        }

        return TextInputReceipt(
            route = route,
            verified = verified,
            readbackPreview = preview,
            submitted = didSubmit,
            submitRoute = submitRoute,
            clearedFirst = options.clearFirst,
            diagnosticNote = finalNote,
        )
    }

    /** 无实体回车键时的提交/确认：优先点击页面按钮，其次点击屏幕软键盘右下角动作键，绝不盲点。 */
    fun submit(): SubmitRoute {
        val activePointer = pointer
            ?: throw TextInputException("未配置纯鼠标指针执行器，无法执行提交点击")
        val locator = submitLocator
            ?: throw TextInputException("未配置提交动作定位器，拒绝盲点")

        locator.findPageSubmitButton()?.let { button ->
            activePointer.tap(button.x, button.y)
            return SubmitRoute.PAGE_SUBMIT_BUTTON
        }
        locator.findSoftKeyboardActionKey()?.let { actionKey ->
            activePointer.tap(actionKey.x, actionKey.y)
            return SubmitRoute.SOFT_KEYBOARD_ACTION_KEY
        }
        throw TextInputException("未定位到页面提交按钮或屏幕软键盘右下角动作键，拒绝盲点")
    }

    private fun ensureTargetFocused(target: TextInputTarget): TextInputTarget {
        if (nodeWriter == null && imeCommitter == null && fieldInspector == null) return target
        val targetPoint = target.point ?: return target
        val writer = nodeWriter
        if (target.ensureFocusTap && pointer != null && (writer == null || !isAlreadyFocusedAt(writer, targetPoint))) {
            pointer.tap(targetPoint.x, targetPoint.y)
            if (focusSettleMs > 0) sleeper(focusSettleMs)
            val refreshedPoint = writer?.focusedInputCenter() ?: targetPoint
            return target.copy(point = refreshedPoint, ensureFocusTap = false)
        }
        return target
    }

    private fun executeRouteCascade(
        text: String,
        focusedTarget: TextInputTarget,
        clearViaImeNeeded: Boolean,
    ): InputRoute {
        val writer = nodeWriter
        if (writer != null && writer.available() && writer.write(text)) {
            return InputRoute.NODE_SET_TEXT
        }

        val ime = imeCommitter
        if (ime != null && ime.isSupported() && ime.commitWholeText(text, clearFirst = clearViaImeNeeded)) {
            return InputRoute.IME_COMMIT_TEXT
        }

        val pasteFailure = tryMousePaste(text, focusedTarget)
        if (pasteFailure == null) {
            return InputRoute.MOUSE_PASTE_MENU
        }

        if (tryPageKeypad(text)) {
            return InputRoute.PAGE_KEYPAD_TAP
        }

        if (!isShortSoftKeyboardEligible(text)) {
            throw TextInputException(
                "直填与粘贴菜单均不可用（$pasteFailure），超长或含非短文本字符（长度=${text.length}，上限=$maxSoftKeyboardLength），已安全中止，请用户手动输入",
            )
        }

        if (trySoftKeyboard(text, focusedTarget)) {
            return InputRoute.SOFT_KEYBOARD_TAP
        }

        throw TextInputException(
            "免键盘文字输入失败：直填不可用；粘贴失败（$pasteFailure）；未定位到页面数字盘或软键盘按键，已安全中止，请用户手动输入",
        )
    }

    private fun evaluateReadback(
        requestedText: String,
        clearFirst: Boolean,
        postField: InputFieldSnapshot?,
    ): Triple<Boolean, String?, String> {
        if (postField == null) {
            return Triple(true, null, "")
        }
        if (postField.isPassword) {
            return Triple(false, null, "密码框已禁止明文回读")
        }
        val actual = postField.text.orEmpty()
        val normWanted = requestedText.replace(Regex("\\s+"), "")
        val normActual = actual.replace(Regex("\\s+"), "")
        val matched = when {
            normWanted.isEmpty() -> true
            clearFirst -> actual == requestedText || normActual.equals(normWanted, ignoreCase = true)
            else -> actual == requestedText || actual.contains(requestedText) || normActual.contains(normWanted, ignoreCase = true)
        }
        val note = if (matched) "" else "期望包含「${requestedText.take(20)}」，实际框内为「${actual.take(24)}」"
        return Triple(matched, actual, note)
    }

    private fun isAlreadyFocusedAt(writer: NodeTextWriter, targetPoint: NormalizedPoint): Boolean {
        val current = writer.focusedInputCenter() ?: return false
        return kotlin.math.abs(current.x - targetPoint.x) <= FOCUS_MATCH_TOLERANCE &&
            kotlin.math.abs(current.y - targetPoint.y) <= FOCUS_MATCH_TOLERANCE
    }

    private fun tryMousePaste(text: String, target: TextInputTarget): String? {
        val paster = clipboardPaster ?: return "未配置鼠标粘贴菜单路径"
        return when (val result = paster.paste(text, target)) {
            PasteAttemptResult.Pasted -> null
            is PasteAttemptResult.NotPasted -> result.reason
        }
    }

    private fun tryPageKeypad(text: String): Boolean {
        val activePointer = pointer ?: return false
        val locator = keypadLocator ?: return false
        val pageKeys = locator.findPageKeypad(text) ?: return false
        if (pageKeys.size != text.length) return false
        tapSequence(activePointer, pageKeys)
        return true
    }

    private fun trySoftKeyboard(text: String, target: TextInputTarget): Boolean {
        val activePointer = pointer ?: return false
        val locator = keypadLocator ?: return false
        var softKeys = locator.findSoftKeyboardKeys(text)
        if (softKeys == null) {
            val wakeAnchor = nodeWriter?.focusedInputCenter() ?: target.point
            if (wakeAnchor != null) {
                activePointer.tap(wakeAnchor.x, wakeAnchor.y)
                if (softKeyboardSettleMs > 0) sleeper(softKeyboardSettleMs)
                softKeys = locator.findSoftKeyboardKeys(text)
            }
        }
        if (softKeys == null || softKeys.size != text.length) return false
        tapSequence(activePointer, softKeys)
        return true
    }

    private fun isShortSoftKeyboardEligible(text: String): Boolean =
        text.length <= maxSoftKeyboardLength && text.all { ch -> ch.code in 32..126 }

    private fun tapSequence(activePointer: PointerTapper, points: List<NormalizedPoint>) {
        points.forEachIndexed { index, point ->
            if (index > 0 && keyTapIntervalMs > 0) sleeper(keyTapIntervalMs)
            activePointer.tap(point.x, point.y)
        }
    }

    companion object {
        const val DEFAULT_MAX_SOFT_KEYBOARD_LENGTH = 24
        private const val FOCUS_MATCH_TOLERANCE = 25
    }
}
