package com.aiou.agent.agent

import java.util.Locale

internal enum class ScreenZone(val title: String) {
    TOP_BAR("顶栏"),
    CONTENT("内容区"),
    BOTTOM_BAR("底栏"),
}

internal enum class HorizontalPosition(val label: String) {
    LEFT("左"), CENTER("中"), RIGHT("右");

    companion object {
        fun fromScreenX(x: Int): HorizontalPosition = when {
            x < 333 -> LEFT
            x > 667 -> RIGHT
            else -> CENTER
        }
    }
}

internal data class IndexedElement(
    val ref: String,
    val index: Int,
    val zone: ScreenZone,
    val role: String,
    val label: String,
    val viewId: String = "",
    val centerX: Int,
    val centerY: Int,
    val bounds: NormalizedRect,
    val clickable: Boolean,
    val editable: Boolean,
    val password: Boolean,
    val enabled: Boolean = true,
    val focused: Boolean = false,
    val checked: Boolean = false,
    val selected: Boolean = false,
    val fromOverlayWindow: Boolean = false,
    val scrollable: Boolean = false,
    val horizontalPosition: HorizontalPosition? = null,
) {
    fun nonDefaultStates(): List<String> = buildList {
        horizontalPosition?.let { add(it.label) }
        if (fromOverlayWindow) add("弹窗")
        if (scrollable) add("可滚")
        if (!enabled) add("禁用")
        if (focused) add("已聚焦")
        if (checked) add("已勾选")
        if (selected) add("已选中")
    }

    fun formatCompactLine(maxLabelChars: Int = 36): String {
        val safeText = if (password) {
            "***"
        } else {
            label.replace('\n', ' ').trim().take(maxLabelChars)
        }
        val shortId = viewId.substringAfterLast('/').trim()
        val display = when {
            password -> "***"
            safeText.isNotEmpty() -> safeText
            shortId.isNotEmpty() -> "#$shortId"
            else -> ""
        }
        val badges = nonDefaultStates()
        val stateSuffix = if (badges.isEmpty()) "" else " [${badges.joinToString(",")}]"
        return "$ref $role:$display($centerX,$centerY)$stateSuffix"
    }

    companion object {
        fun synthetic(target: String, x: Int, y: Int): IndexedElement = IndexedElement(
            ref = "@0",
            index = 0,
            zone = ScreenZone.CONTENT,
            role = "可点",
            label = target,
            centerX = x,
            centerY = y,
            bounds = NormalizedRect(
                left = (x - 10).coerceAtLeast(0),
                top = (y - 10).coerceAtLeast(0),
                right = (x + 10).coerceAtMost(1000),
                bottom = (y + 10).coerceAtMost(1000),
            ),
            clickable = true,
            editable = false,
            password = false,
        )
    }
}

internal data class IndexedObservation(
    val foregroundPackage: String,
    val windowCount: Int = 1,
    val overlayWindowPresent: Boolean = false,
    val imeVisible: Boolean = false,
    val elements: List<IndexedElement> = emptyList(),
    val formattedText: String = "",
    val shownCount: Int = elements.size,
    val omittedCount: Int = 0,
    val imageOrCanvasHeavy: Boolean = false,
    val unlabeledInteractiveCount: Int = 0,
    val hasScrollableContainer: Boolean = false,
) {
    fun hasScrollableArea(): Boolean = hasScrollableContainer || elements.any { it.scrollable }
    fun windowSummary(): String = buildString {
        append("活动应用窗")
        if (overlayWindowPresent) {
            append("+顶层弹窗/抽屉(共").append(windowCount).append("窗)")
        }
        if (imeVisible) {
            append("，输入法已弹出(已滤除键盘噪声)")
        }
    }
}

internal sealed class TargetResolution {
    data class Matched(
        val element: IndexedElement,
        val centerX: Int = element.centerX,
        val centerY: Int = element.centerY,
        val matchedBy: String,
    ) : TargetResolution()

    data class NotFound(
        val query: String,
        val candidates: List<IndexedElement>,
        val diagnosticHint: String,
    ) : TargetResolution()

    data class Ambiguous(val query: String, val candidates: List<IndexedElement>) : TargetResolution() {
        fun candidateDescriptions(): List<String> = candidates.map { element ->
            val position = element.horizontalPosition ?: HorizontalPosition.fromScreenX(element.centerX)
            "${element.ref} ${element.zone.title}${position.label} (${element.centerX},${element.centerY})"
        }
    }
}

internal object ElementTargetResolver {
    private val REF_REGEX = Regex("""^@(\d+)(?:\s.*)?$""")

    /** 大小写、空白与全角半角统一折叠，用于容错匹配与相近候选打分。 */
    fun foldText(input: String): String {
        if (input.isEmpty()) return ""
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when {
                ch == '\u3000' || ch.isWhitespace() -> continue
                ch in '\uFF01'..'\uFF5E' -> sb.append((ch.code - 0xFEE0).toChar())
                ch == '￥' -> sb.append('¥')
                ch == '【' -> sb.append('[')
                ch == '】' -> sb.append(']')
                ch == '“' || ch == '”' -> sb.append('"')
                ch == '‘' || ch == '’' -> sb.append('\'')
                else -> sb.append(ch)
            }
        }
        return sb.toString().lowercase(Locale.ROOT)
    }

    fun resolve(
        target: String,
        elements: List<IndexedElement>,
        allowPasswordFields: Boolean = false,
    ): TargetResolution {
        val query = target.trim()
        val usable = elements.filter { (allowPasswordFields || !it.password) && it.enabled }
        val interactive = usable.filter { it.clickable || it.editable }
        if (query.isEmpty()) {
            val top = interactive.take(MAX_CANDIDATES)
            return TargetResolution.NotFound(
                query = "",
                candidates = top,
                diagnosticHint = formatCandidateHint("空目标", top),
            )
        }

        REF_REGEX.matchEntire(query)?.let { m ->
            val refNum = m.groupValues[1].toIntOrNull()
            val byRef = if (refNum != null) elements.firstOrNull { it.index == refNum } else null
            if (byRef != null && (allowPasswordFields || !byRef.password) && byRef.enabled) {
                return TargetResolution.Matched(byRef, byRef.centerX, byRef.centerY, matchedBy = "ref")
            }
            val top = interactive.take(MAX_CANDIDATES)
            val rangeNote = if (elements.isEmpty()) {
                "当前画面无编号控件"
            } else {
                "当前画面有效编号范围为 @1..@${elements.maxOf { it.index }}"
            }
            val reason = when {
                byRef == null -> "未找到编号 $query（$rangeNote）"
                byRef.password -> "编号 $query 为密码框，禁止自动点击或读取"
                else -> "编号 $query 当前处于禁用态"
            }
            return TargetResolution.NotFound(
                query = query,
                candidates = top,
                diagnosticHint = "$reason；${formatCandidateHint(query, top)}",
            )
        }

        val foldedQuery = foldText(query)
        val matchingLabels = interactive.filter { foldText(it.label) == foldedQuery }
        if (matchingLabels.size > 1) return TargetResolution.Ambiguous(query, matchingLabels)

        // 2) 文本或 viewId 精确匹配
        val exactMatch = interactive.firstOrNull { it.label == query }
            ?: usable.firstOrNull { it.label == query }
            ?: interactive.firstOrNull { matchesViewIdExact(it.viewId, query) }
            ?: usable.firstOrNull { matchesViewIdExact(it.viewId, query) }
        if (exactMatch != null) {
            return TargetResolution.Matched(exactMatch, exactMatch.centerX, exactMatch.centerY, matchedBy = "exact")
        }

        // 3) 大小写、空白与全角半角折叠后的等值匹配
        if (foldedQuery.isNotEmpty()) {
            val foldedMatch = matchingLabels.firstOrNull()
                ?: usable.firstOrNull { foldText(it.label) == foldedQuery }
                ?: interactive.firstOrNull { matchesViewIdFolded(it.viewId, foldedQuery) }
                ?: usable.firstOrNull { matchesViewIdFolded(it.viewId, foldedQuery) }
            if (foldedMatch != null) {
                return TargetResolution.Matched(foldedMatch, foldedMatch.centerX, foldedMatch.centerY, matchedBy = "folded")
            }
        }

        // 4) 精确与折叠等值均未命中：计算折叠后相似度并返回最相近候选提示供模型用 @编号 纠偏
        val ranked = usable
            .map { el -> el to similarityScore(foldedQuery, el) }
            .filter { (_, score) -> score >= MIN_FUZZY_SCORE }
            .sortedByDescending { (_, score) -> score }
            .take(MAX_CANDIDATES)
            .map { (el, _) -> el }
        val candidates = ranked.ifEmpty { interactive.take(MAX_CANDIDATES) }
        return TargetResolution.NotFound(
            query = query,
            candidates = candidates,
            diagnosticHint = formatCandidateHint(query, candidates),
        )
    }

    private fun matchesViewIdExact(viewId: String, query: String): Boolean {
        if (viewId.isBlank()) return false
        return viewId == query || viewId.endsWith("/$query")
    }

    private fun matchesViewIdFolded(viewId: String, foldedQuery: String): Boolean {
        if (viewId.isBlank()) return false
        val shortId = viewId.substringAfterLast('/')
        return foldText(viewId) == foldedQuery || foldText(shortId) == foldedQuery
    }

    private fun similarityScore(foldedQuery: String, el: IndexedElement): Double {
        if (foldedQuery.isEmpty()) return 0.0
        val foldedLabel = foldText(el.label)
        val foldedId = foldText(el.viewId.substringAfterLast('/'))
        val base = maxOf(
            stringSimilarity(foldedQuery, foldedLabel),
            stringSimilarity(foldedQuery, foldedId) * 0.9,
        )
        val interactiveBonus = if (base > 0.0 && (el.clickable || el.editable)) 0.05 else 0.0
        return (base + interactiveBonus).coerceAtMost(1.0)
    }

    private fun stringSimilarity(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a == b) return 1.0
        val minLen = minOf(a.length, b.length).toDouble()
        val maxLen = maxOf(a.length, b.length).toDouble()
        if (b.contains(a) || a.contains(b)) {
            return 0.65 + 0.30 * (minLen / maxLen)
        }
        val biScore = diceCoefficient(ngrams(a, 2), ngrams(b, 2))
        val uniScore = diceCoefficient(ngrams(a, 1), ngrams(b, 1))
        return if (a.length >= 2 && b.length >= 2) {
            biScore * 0.65 + uniScore * 0.35
        } else {
            uniScore
        }
    }

    private fun ngrams(s: String, n: Int): List<String> {
        if (s.length < n) return listOf(s)
        return (0..s.length - n).map { idx -> s.substring(idx, idx + n) }
    }

    private fun diceCoefficient(a: List<String>, b: List<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val counts = mutableMapOf<String, Int>()
        for (token in b) {
            counts[token] = (counts[token] ?: 0) + 1
        }
        var overlap = 0
        for (token in a) {
            val remaining = counts[token] ?: 0
            if (remaining > 0) {
                overlap++
                counts[token] = remaining - 1
            }
        }
        return (2.0 * overlap) / (a.size + b.size).toDouble()
    }

    private fun formatCandidateHint(query: String, candidates: List<IndexedElement>): String {
        if (candidates.isEmpty()) {
            return "未在当前界面控件树找到「$query」，请改用滑动查找或请求附带截图定位"
        }
        val summary = candidates.joinToString("、") { el ->
            "${el.ref} ${el.role}:${el.label}(${el.centerX},${el.centerY})"
        }
        return "未精确匹配控件「$query」，相近候选：$summary；请改用对应 @编号 精准点击"
    }

    private const val MAX_CANDIDATES = 4
    private const val MIN_FUZZY_SCORE = 0.18
}
