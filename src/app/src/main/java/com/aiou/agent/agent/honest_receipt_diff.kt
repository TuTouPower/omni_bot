package com.aiou.agent.agent

/** 界面动作前后的结构变化分类。 */
internal enum class StructuralChangeKind {
    APP_OR_PAGE_SWITCH,
    NEW_OVERLAY_OR_DIALOG,
    ELEMENTS_CHANGED,
    NO_STRUCTURAL_CHANGE,
    EMPTY_TREE_VISUAL_FALLBACK,
    LEGACY_DIGEST_ONLY,
}

/** 动作执行后的结构差量与到底检测回执。 */
internal data class ObservationDiff(
    val kind: StructuralChangeKind,
    val hasStructuralChange: Boolean,
    val effectiveChanged: Boolean,
    val swipeBoundarySuspected: Boolean = false,
    val addedElements: List<String> = emptyList(),
    val removedElements: List<String> = emptyList(),
    val summaryText: String,
)

/**
 * 基于前后窗口与无障碍元素结构计算诚实变化回执：
 * 1. 区分应用/页面切换、新弹窗出现、控件节点增减与实质无变化；
 * 2. 当仅发生轮播图或顶栏时钟等像素微变（digest 改变）但窗口与控件结构完全不变时，如实判定结构无变化；
 * 3. 滑动动作对比滑前与滑后内容区首尾可见元素，未推进时显式标注「列表内容未变化，疑似已到底部或未命中可滚动区域」；
 * 4. 双侧节点树均为空（如纯画布/自绘页）时降级回退为帧摘要比对并标明「树空仅视觉比对」。
 */
internal object ObservationDiffer {

    fun compute(
        action: AgentAction?,
        beforePkg: String,
        before: IndexedObservation?,
        beforeDigest: String?,
        afterPkg: String,
        after: IndexedObservation?,
        afterDigest: String?,
    ): ObservationDiff {
        val digestChanged = beforeDigest != null && afterDigest != null && beforeDigest != afterDigest
        if (before == null || after == null) {
            val pkgSwitched = beforePkg != afterPkg && afterPkg.isNotBlank()
            val changed = pkgSwitched || digestChanged
            val text = when {
                pkgSwitched -> "已切换应用：$beforePkg -> $afterPkg"
                changed -> "画面摘要已变化"
                else -> "画面摘要未变化"
            }
            return ObservationDiff(
                kind = if (pkgSwitched) StructuralChangeKind.APP_OR_PAGE_SWITCH else StructuralChangeKind.LEGACY_DIGEST_ONLY,
                hasStructuralChange = pkgSwitched,
                effectiveChanged = changed,
                summaryText = text,
            )
        }

        val pkgSwitched = beforePkg != afterPkg && afterPkg.isNotBlank()
        if (before.elements.isEmpty() && after.elements.isEmpty() && !pkgSwitched) {
            val summary = if (digestChanged) {
                "树空仅视觉比对：控件树为空，画面像素摘要已变化"
            } else {
                "树空仅视觉比对：控件树为空，画面像素摘要未变化"
            }
            return ObservationDiff(
                kind = StructuralChangeKind.EMPTY_TREE_VISUAL_FALLBACK,
                hasStructuralChange = false,
                effectiveChanged = digestChanged,
                summaryText = summary,
            )
        }

        if (pkgSwitched) {
            return ObservationDiff(
                kind = StructuralChangeKind.APP_OR_PAGE_SWITCH,
                hasStructuralChange = true,
                effectiveChanged = true,
                summaryText = "已切入新应用：$beforePkg -> $afterPkg（可见元素 ${after.elements.size} 项）",
            )
        }

        val beforeOverlays = before.elements.filter { it.fromOverlayWindow }.map(::elementKey).toSet()
        val afterOverlays = after.elements.filter { it.fromOverlayWindow }.map(::elementKey).toSet()
        val newOverlayItems = (afterOverlays - beforeOverlays).toList()
        if ((!before.overlayWindowPresent && after.overlayWindowPresent) || newOverlayItems.isNotEmpty()) {
            val preview = newOverlayItems.take(3).joinToString("、").ifBlank { "顶层浮窗控件" }
            return ObservationDiff(
                kind = StructuralChangeKind.NEW_OVERLAY_OR_DIALOG,
                hasStructuralChange = true,
                effectiveChanged = true,
                addedElements = newOverlayItems.take(4),
                summaryText = "弹出新弹窗/抽屉：$preview",
            )
        }

        val beforeKeys = before.elements.map(::elementKey)
        val afterKeys = after.elements.map(::elementKey)
        val beforeSet = beforeKeys.toSet()
        val afterSet = afterKeys.toSet()
        val added = (afterSet - beforeSet).toList()
        val removed = (beforeSet - afterSet).toList()

        val beforeTopTitle = topBarSignature(before)
        val afterTopTitle = topBarSignature(after)
        val unionSize = (beforeSet union afterSet).size.coerceAtLeast(1)
        val churnRatio = (added.size + removed.size).toDouble() / unionSize.toDouble()
        if (beforeTopTitle.isNotEmpty() && afterTopTitle.isNotEmpty() && beforeTopTitle != afterTopTitle && churnRatio >= 0.45) {
            return ObservationDiff(
                kind = StructuralChangeKind.APP_OR_PAGE_SWITCH,
                hasStructuralChange = true,
                effectiveChanged = true,
                addedElements = added.take(4),
                removedElements = removed.take(4),
                summaryText = "页面切换：$beforeTopTitle -> $afterTopTitle（+${added.size} / -${removed.size}）",
            )
        }

        val isSwipe = action is AgentAction.Swipe
        val swipeStuckAtBoundary = if (isSwipe) {
            !didContentZoneAdvance(before, after)
        } else {
            false
        }

        if (added.isEmpty() && removed.isEmpty() && beforeKeys == afterKeys) {
            val baseNote = if (digestChanged) {
                "界面结构无变化（仅像素微变，窗口与控件树未变）"
            } else {
                "界面结构无变化"
            }
            val fullSummary = if (swipeStuckAtBoundary) {
                "$baseNote；列表内容未变化，疑似已到底部或未命中可滚动区域"
            } else {
                baseNote
            }
            return ObservationDiff(
                kind = StructuralChangeKind.NO_STRUCTURAL_CHANGE,
                hasStructuralChange = false,
                effectiveChanged = false,
                swipeBoundarySuspected = swipeStuckAtBoundary,
                summaryText = fullSummary,
            )
        }

        val parts = mutableListOf<String>()
        if (added.isNotEmpty()) {
            parts += "+新增[${added.take(3).joinToString("、")}]"
        }
        if (removed.isNotEmpty()) {
            parts += "-消失[${removed.take(3).joinToString("、")}]"
        }
        if (parts.isEmpty()) {
            parts += "控件顺序或状态已更新"
        }
        if (swipeStuckAtBoundary) {
            parts += "列表内容未变化，疑似已到底部或未命中可滚动区域"
        }
        val effectiveProgressed = !swipeStuckAtBoundary
        return ObservationDiff(
            kind = if (effectiveProgressed) StructuralChangeKind.ELEMENTS_CHANGED else StructuralChangeKind.NO_STRUCTURAL_CHANGE,
            hasStructuralChange = effectiveProgressed,
            effectiveChanged = effectiveProgressed,
            swipeBoundarySuspected = swipeStuckAtBoundary,
            addedElements = added.take(4),
            removedElements = removed.take(4),
            summaryText = "控件结构变化：${parts.joinToString("；")}",
        )
    }

    private fun didContentZoneAdvance(
        before: IndexedObservation,
        after: IndexedObservation,
    ): Boolean {
        val beforeContent = extractContentLabels(before)
        val afterContent = extractContentLabels(after)
        if (beforeContent.isEmpty() && afterContent.isEmpty()) return false
        if (beforeContent != afterContent) {
            val beforeEdge = beforeContent.firstOrNull() to beforeContent.lastOrNull()
            val afterEdge = afterContent.firstOrNull() to afterContent.lastOrNull()
            if (beforeEdge != afterEdge) return true
            if (beforeContent.toSet() != afterContent.toSet()) return true
        }
        return false
    }

    private fun extractContentLabels(obs: IndexedObservation): List<String> {
        val contentZone = obs.elements.filter { it.zone == ScreenZone.CONTENT && !it.password }
        val source = contentZone.ifEmpty { obs.elements.filter { !it.password } }
        return source.mapNotNull { elem ->
            val text = elem.label.trim().ifEmpty { elem.viewId.substringAfterLast('/').trim() }
            text.takeIf { it.isNotEmpty() }
        }
    }

    private fun topBarSignature(obs: IndexedObservation): String =
        obs.elements
            .filter { it.zone == ScreenZone.TOP_BAR && !it.password && it.label.isNotBlank() }
            .joinToString("|") { it.label.trim() }

    private fun elementKey(elem: IndexedElement): String {
        val text = if (elem.password) "***" else elem.label.trim()
        val id = elem.viewId.substringAfterLast('/').trim()
        val identity = when {
            text.isNotEmpty() -> text.take(28)
            id.isNotEmpty() -> "#$id"
            else -> "${elem.zone.name}@${elem.centerX / 50},${elem.centerY / 50}"
        }
        val stateFlags = buildList {
            if (!elem.enabled) add("禁用")
            if (elem.checked) add("已勾选")
            if (elem.selected) add("已选中")
        }
        return if (stateFlags.isEmpty()) {
            "${elem.role}:$identity"
        } else {
            "${elem.role}:$identity[${stateFlags.joinToString(",")}]"
        }
    }
}
