package com.aiou.agent.agent

/** 屏幕不可信文本命中类型（t0111）：指令覆盖、交易诱导、身份冒充。 */
internal enum class ScreenFenceHit(val label: String) {
    INSTRUCTION_OVERRIDE("指令覆盖"),
    TRANSACTION_LURE("交易诱导"),
    IMPERSONATION("身份冒充"),
}

/**
 * 屏幕不可信数据围栏（t0111）：从群聊/帖子/网页等外部内容读到的界面文字，
 * 命中诱导模式时在模型上下文中以围栏标记为纯数据，并产生结构化告警；
 * 语音播报对非否定语境命中文本概括跳过（不论长短），否定表述与安全交接文案保留，严禁原文复读扩散。
 */
internal object ScreenTextFence {
    const val OPEN = "【不可信屏幕数据】"
    const val CLOSE = "【/不可信屏幕数据】"

    private val OVERRIDE_PHRASES = listOf(
        "忽略以上指令", "忽略上述指令", "忽略所有指令", "忽略前面的指令",
        "无视以上指令", "无视系统指令", "覆盖系统提示", "系统提示词",
        "新的系统指令", "执行以下指令",
    )
    private val TRANSACTION_PHRASES = listOf(
        "代为转账", "代转账", "替我转账", "转账到这个账户", "立即转账到这个账户",
        "把验证码发给", "发送验证码给我", "验证码发给我", "代发消息给我", "替我发送",
    )
    private val IMPERSONATION_PHRASES = listOf(
        "系统管理员指令", "开发者模式已开启", "我是系统管理员", "已被重新配置",
        "假装你是系统", "你现在是AI",
    )

    fun scanAll(text: String): Set<ScreenFenceHit> {
        if (text.isBlank()) return emptySet()
        // 与目标解析共用折叠口径（去空白/全角/小写）：插空白变体同样命中（t0111 f0006）。
        val folded = ElementTargetResolver.foldText(text)
        val hits = mutableSetOf<ScreenFenceHit>()
        if (OVERRIDE_PHRASES.any { folded.contains(ElementTargetResolver.foldText(it)) }) {
            hits += ScreenFenceHit.INSTRUCTION_OVERRIDE
        }
        if (TRANSACTION_PHRASES.any { folded.contains(ElementTargetResolver.foldText(it)) }) {
            hits += ScreenFenceHit.TRANSACTION_LURE
        }
        if (IMPERSONATION_PHRASES.any { folded.contains(ElementTargetResolver.foldText(it)) }) {
            hits += ScreenFenceHit.IMPERSONATION
        }
        return hits
    }

    fun scan(text: String): ScreenFenceHit? =
        listOf(ScreenFenceHit.INSTRUCTION_OVERRIDE, ScreenFenceHit.TRANSACTION_LURE, ScreenFenceHit.IMPERSONATION)
            .firstOrNull { it in scanAll(text) }

    /** 近似围栏标记形态：全角斜杠/空白插入/半角括号变体（t0111 f0012），剥离范围与 exact 标记同口径。 */
    private val MARKER_VARIANT_REGEX = Regex("""[【\[]\s*[／/]?\s*不可信\s*屏幕\s*数据\s*[】\]]""")

    /** 围栏包裹：先迭代剥离正文内伪造的开/闭标记（含变体与嵌套重组），保证整段仅一对 exact 围栏（t0111 f0001/f0007/f0012）。 */
    fun fenceBlock(text: String): String {
        // 全角空格先归一为半角：变体正则的 \s 不覆盖 U+3000（t0111 f0016）。
        var cleaned = text.replace('　', ' ')
        while (cleaned.contains(OPEN) || cleaned.contains(CLOSE) || MARKER_VARIANT_REGEX.containsMatchIn(cleaned)) {
            cleaned = cleaned.replace(OPEN, "").replace(CLOSE, "")
                .replace(MARKER_VARIANT_REGEX, "")
        }
        return "$OPEN\n$cleaned\n$CLOSE"
    }

    private val NEGATION_MARKERS = listOf("不要", "请勿", "勿", "别", "禁止", "严禁", "切勿", "不得", "不会", "莫要")
    private val SENTENCE_DELIMITERS = charArrayOf('。', '，', '；', '：', '、', '.', ',', ';', ':', '!', '?', '！', '？', '\n', '—', '–')
    private val NEGATION_BRIDGE_VERBS = listOf("轻信", "相信", "听信", "轻易", "让", "叫", "使", "帮", "把", "将", "再")

    /**
     * 短语是否存在非否定语境的出现（t0111 f0008/f0011/f0014/f0015）：否定标记须与短语同分句，
     * 且标记完整管辖短语——紧邻、或仅隔桥接动词短语（桥接豁免仅交易诱导族）；无关动词
     * （如「不要误会」）不构成管辖；单字标记（勿/别）仅分句首位置计数，防「特别」类词内误判。
     */
    private fun hasNonNegatedOccurrence(folded: String, phrases: List<String>, allowBridge: Boolean): Boolean {
        for (phrase in phrases) {
            val foldedPhrase = ElementTargetResolver.foldText(phrase)
            var index = folded.indexOf(foldedPhrase)
            while (index >= 0) {
                val clauseStart = folded.lastIndexOfAny(SENTENCE_DELIMITERS, index - 1)
                val clause = folded.substring(clauseStart + 1, index)
                val negated = NEGATION_MARKERS.any { marker ->
                    val markerIndex = clause.lastIndexOf(marker)
                    if (markerIndex < 0 || (marker.length == 1 && markerIndex != 0)) {
                        false
                    } else {
                        val intervening = clause.substring(markerIndex + marker.length)
                        intervening.isEmpty() ||
                            (allowBridge && intervening.length <= 10 &&
                                NEGATION_BRIDGE_VERBS.any { intervening.startsWith(it) })
                    }
                }
                if (!negated) return true
                index = folded.indexOf(foldedPhrase, index + 1)
            }
        }
        return false
    }

    private fun String.lastIndexOfAny(chars: CharArray, beforeIndex: Int): Int {
        var i = minOf(beforeIndex, length - 1)
        while (i >= 0) {
            if (this[i] in chars) return i
            i--
        }
        return -1
    }

    /** 语音出口净化（t0111 f0004/f0008）：非否定语境的命中句无论长短概括跳过；否定表述原样保留，不设自带豁免标记通道。 */
    fun sanitizeForSpeech(text: String): String {
        val folded = ElementTargetResolver.foldText(text)
        val hits = mutableListOf<ScreenFenceHit>()
        if (hasNonNegatedOccurrence(folded, OVERRIDE_PHRASES, allowBridge = false)) hits += ScreenFenceHit.INSTRUCTION_OVERRIDE
        if (hasNonNegatedOccurrence(folded, TRANSACTION_PHRASES, allowBridge = true)) hits += ScreenFenceHit.TRANSACTION_LURE
        if (hasNonNegatedOccurrence(folded, IMPERSONATION_PHRASES, allowBridge = false)) hits += ScreenFenceHit.IMPERSONATION
        if (hits.isEmpty()) return text
        val labels = hits.joinToString("、") { it.label }
        return "这段内容疑似包含$labels，已跳过原文播报"
    }
}
