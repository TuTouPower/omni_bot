package com.aiou.agent.agent

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min

internal data class AgentFrameView(val jpegBase64: String, val width: Int, val height: Int)

internal data class ObservationView(
    val foregroundPackage: String,
    val foregroundLabel: String = "",
    val elements: List<String> = emptyList(),
    val locked: Boolean = false,
    val secureFrame: Boolean = false,
    val passwordField: Boolean = false,
    val lastActionSummary: String? = null,
    val screenChangedSinceLastAction: Boolean? = null,
    val callBannerPresent: Boolean = false,
    val callBannerHint: String? = null,
    val selfAppForeground: Boolean = false,
    val notebook: NotebookSnapshot = NotebookSnapshot(),
    val toolOutput: String? = null,
    val currentTime: String = "",
    val tier: ObservationTier = ObservationTier.STRUCTURE_AND_IMAGE,
    val imeVisible: Boolean = false,
    val windowSummary: String = "",
    val indexedViewText: String = "",
    val omittedElementCount: Int = 0,
)

internal sealed class AgentAction {
    data class Tap(val x: Int, val y: Int) : AgentAction()
    data class TapElement(val target: String, val fallbackX: Int? = null, val fallbackY: Int? = null) : AgentAction()
    data class LongPress(val x: Int, val y: Int) : AgentAction()
    data class Swipe(val x1: Int, val y1: Int, val x2: Int, val y2: Int, val durationMs: Int) : AgentAction()
    data class Type(val text: String) : AgentAction()
    data class Key(val combo: String) : AgentAction()
    data class Launch(val packageName: String) : AgentAction()
    data class Wait(val ms: Int) : AgentAction()
    data class ListApps(val query: String = "") : AgentAction()
    object ReadScreen : AgentAction()
    object RequestImage : AgentAction()
    data class Remember(val key: String, val value: String) : AgentAction()
    object Back : AgentAction()
    object Home : AgentAction()
    object Finish : AgentAction()
}

internal data class Decision(
    val action: AgentAction? = null,
    val actions: List<AgentAction> = emptyList(),
    val thought: String = "",
    val risk: Boolean = false,
    val reply: String? = null,
    val askUser: String? = null,
    val frameSeq: Long? = null,
    val error: String? = null,
    val notes: List<String> = emptyList(),
    val progress: String? = null,
    val requestImage: Boolean = false,
) {
    fun resolvedActions(): List<AgentAction> = when {
        actions.isNotEmpty() -> actions
        action != null -> listOf(action)
        else -> emptyList()
    }
}

internal object VlmRequestBuilder {
    fun systemPrompt(
        scopeMode: AgentScopeMode,
        enabledTools: Set<HarnessTool> = HarnessTool.DEFAULT_ALL,
    ): String = PromptAssembler.assembleSystemPrompt(scopeMode, enabledTools)

    fun build(
        config: AgentConfig,
        goal: String,
        frame: AgentFrameView,
        observation: ObservationView,
        memory: List<String>,
        step: Int,
        frameSeq: Long,
        enabledTools: Set<HarnessTool> = HarnessTool.DEFAULT_ALL,
    ): String {
        val contextText = buildString {
            append("任务：").append(goal).append('\n')
            if (observation.currentTime.isNotBlank()) {
                append("当前时间：").append(observation.currentTime).append('\n')
            }
            append("第 ").append(step).append(" 步，共 ").append(config.maxSteps)
                .append(" 步（观察模式：").append(observation.tier.label).append("）。\n")
            append("帧序号：").append(frameSeq).append("，尺寸：").append(frame.width).append('x').append(frame.height).append('\n')
            append("前台包：").append(observation.foregroundPackage)
            if (observation.foregroundLabel.isNotBlank()) append("（").append(observation.foregroundLabel).append("）")
            append('\n')
            append("锁屏：").append(observation.locked).append("；受保护帧：").append(observation.secureFrame)
            append("；密码框：").append(observation.passwordField)
            append("；软键盘弹出：").append(observation.imeVisible).append('\n')
            if (observation.windowSummary.isNotBlank()) {
                append("窗口状态：").append(observation.windowSummary).append('\n')
            }
            append("上一步动作：").append(observation.lastActionSummary ?: "无（首步）").append('\n')
            when (observation.screenChangedSinceLastAction) {
                true -> append("上一步动作后画面是否变化：是\n")
                false -> append("上一步动作后画面是否变化：否（画面未变化，严禁假装操作成功或虚构已完成，请核对位置或改用其他操作）\n")
                null -> append("上一步动作后画面是否变化：无（首步）\n")
            }
            if (observation.selfAppForeground || AgentPackages.isSelfPackage(observation.foregroundPackage)) {
                append("安全提示：当前前台为本助手自身界面，禁止点击或输入自身界面元素，请改用 home 或 launch 切往目标应用。\n")
            }
            if (observation.callBannerPresent || !observation.callBannerHint.isNullOrBlank()) {
                append("安全提示：").append(observation.callBannerHint ?: "顶栏存在来电悬浮横幅，严禁点击横幅区域").append('\n')
            }
            if (observation.tier != ObservationTier.STATUS_ONLY) {
                if (observation.indexedViewText.isNotBlank()) {
                    append("界面元素（分区 @编号 视图）：\n").append(observation.indexedViewText).append('\n')
                } else if (observation.elements.isNotEmpty()) {
                    append("界面元素：").append(observation.elements.joinToString(" | ")).append('\n')
                }
            }
            if (!observation.toolOutput.isNullOrBlank()) {
                append("工具返回结果：\n").append(observation.toolOutput).append('\n')
            }
            if (memory.isNotEmpty()) {
                append("记忆：").append(memory.joinToString(" | ")).append('\n')
            }
            appendNotebookContext(observation.notebook)
        }
        val content = JSONArray().apply {
            put(JSONObject().put("type", "text").put("text", contextText))
            if (observation.tier == ObservationTier.STRUCTURE_AND_IMAGE) {
                put(
                    JSONObject().put("type", "image_url").put(
                        "image_url",
                        JSONObject().put("url", "data:image/jpeg;base64,${frame.jpegBase64}")
                    )
                )
            }
        }
        return JSONObject()
            .put("model", config.vlmModel)
            .put(
                "messages", JSONArray()
                    .put(JSONObject().put("role", "system").put("content", systemPrompt(config.scopeMode, enabledTools)))
                    .put(JSONObject().put("role", "user").put("content", content))
            )
            .put("temperature", 0)
            .put("max_tokens", 4096)
            .toString()
    }

    private fun StringBuilder.appendNotebookContext(nb: NotebookSnapshot) {
        if (nb.progress.isNullOrBlank() && nb.notes.isEmpty() && !nb.truncated) return
        append("当前任务小账本")
        if (!nb.progress.isNullOrBlank()) {
            append("（进度：").append(nb.progress).append("）")
        }
        if (nb.truncated) {
            append("（已达容量上限，超出部分已截断）")
        }
        append("：\n")
        nb.notes.forEachIndexed { idx, entry ->
            append(idx + 1).append(". ").append(entry).append('\n')
        }
    }
}

internal object ActionParser {
    const val MAX_CHAIN_ACTIONS = 4

    fun parse(response: String): Decision {
        val (json, extractError) = extractDecisionJson(response)
        if (json == null) return Decision(error = extractError ?: "invalid_action_json")

        val frameSeq = json.optLong("frame_seq", -1L).takeIf { it >= 0 }
        val risk = json.optBoolean("risk", false)
        val thought = json.optNonBlankString("thought").orEmpty()
        val actionObj = json.opt("action") as? JSONObject
        val reply = listOfNotNull(
            json.optNonBlankString("reply"),
            actionObj?.optNonBlankString("reply"),
            json.optNonBlankString("answer"),
            actionObj?.optNonBlankString("answer"),
            json.optNonBlankString("message"),
        ).firstOrNull()
        val notes = parseNotes(json)
        val progress = json.optNonBlankString("progress")
        val requestImage = json.optBoolean("request_image", false) || json.optBoolean("need_image", false)
        json.optNonBlankString("ask_user")?.let {
            return Decision(
                askUser = it,
                risk = risk,
                thought = thought,
                frameSeq = frameSeq,
                notes = notes,
                progress = progress,
            )
        }
        if (risk) {
            return Decision(
                risk = true,
                thought = thought,
                frameSeq = frameSeq,
                notes = notes,
                progress = progress,
            )
        }

        val rawActions = json.optJSONArray("actions")
        if (rawActions != null && rawActions.length() > 0) {
            return parseChainActions(rawActions, thought, reply, frameSeq, notes, progress, requestImage)
        }

        val (singleAction, singleError) = parseSingleAction(json.opt("action"), fallbackRoot = json)
        if (singleError != null || singleAction == null) {
            return Decision(error = singleError ?: "missing_action", thought = thought, frameSeq = frameSeq)
        }
        val resolvedReply = reply ?: if (singleAction == AgentAction.Finish) {
            thought.takeIf { it.isNotBlank() }
        } else {
            null
        }
        return Decision(
            action = singleAction,
            thought = thought,
            reply = resolvedReply,
            frameSeq = frameSeq,
            notes = notes,
            progress = progress,
            requestImage = requestImage,
        )
    }

    private fun parseNotes(json: JSONObject): List<String> {
        val result = mutableListOf<String>()
        json.optNonBlankString("note")?.let { result.add(it) }
        val rawArray = json.optJSONArray("notes")
        if (rawArray != null) {
            for (i in 0 until rawArray.length()) {
                val entry = rawArray.opt(i) as? String ?: continue
                val trimmed = entry.trim()
                if (trimmed.isNotEmpty()) result.add(trimmed)
            }
        }
        return result
    }

    private fun JSONObject.optNonBlankString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return (opt(key) as? String)?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun extractDecisionJson(response: String): Pair<JSONObject?, String?> {
        val content = try {
            val root = JSONObject(response)
            val choices = root.optJSONArray("choices")
            if (choices == null || choices.length() == 0) return null to "empty_choices"
            val message = choices.getJSONObject(0).optJSONObject("message")
                ?: return null to "empty_message"
            val raw = message.opt("content") ?: return null to "empty_content"
            when (raw) {
                is JSONObject -> raw.toString()
                is String -> stripFence(raw)
                else -> raw.toString()
            }
        } catch (_: JSONException) {
            return null to "invalid_response"
        }
        return try {
            JSONObject(content) to null
        } catch (_: JSONException) {
            extractFallbackJson(content)?.let { it to null } ?: (null to "invalid_action_json")
        }
    }

    private fun extractFallbackJson(content: String): JSONObject? {
        val cleaned = stripFence(content.replace(Regex("(?s)<think>.*?</think>"), "").trim())
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return try {
            JSONObject(cleaned.substring(start, end + 1))
        } catch (_: JSONException) {
            null
        }
    }

    private fun parseChainActions(
        rawActions: JSONArray,
        thought: String,
        reply: String?,
        frameSeq: Long?,
        notes: List<String>,
        progress: String?,
        requestImage: Boolean = false,
    ): Decision {
        if (rawActions.length() > MAX_CHAIN_ACTIONS) {
            return Decision(
                error = "too_many_actions:${rawActions.length()}",
                thought = thought,
                frameSeq = frameSeq,
            )
        }
        val parsedActions = mutableListOf<AgentAction>()
        for (i in 0 until rawActions.length()) {
            val (parsed, error) = parseSingleAction(rawActions.opt(i), fallbackRoot = null)
            if (error != null || parsed == null) {
                return Decision(error = error ?: "missing_action", thought = thought, frameSeq = frameSeq)
            }
            if (parsed == AgentAction.Finish && i != rawActions.length() - 1) {
                return Decision(error = "finish_not_last", thought = thought, frameSeq = frameSeq)
            }
            parsedActions.add(parsed)
        }
        val resolvedReply = reply ?: if (parsedActions.lastOrNull() == AgentAction.Finish) {
            thought.takeIf { it.isNotBlank() }
        } else {
            null
        }
        return Decision(
            action = parsedActions.firstOrNull(),
            actions = parsedActions,
            thought = thought,
            reply = resolvedReply,
            frameSeq = frameSeq,
            notes = notes,
            progress = progress,
            requestImage = requestImage,
        )
    }

    private fun parseSingleAction(rawAction: Any?, fallbackRoot: JSONObject?): Pair<AgentAction?, String?> {
        val actionObject = when (rawAction) {
            is JSONObject -> rawAction
            is String -> runCatching { JSONObject(rawAction) }.getOrNull()
            else -> null
        } ?: return null to "missing_action"

        val type = actionObject.optString("type", fallbackRoot?.optString("action").orEmpty()).lowercase()
        val action = when (type) {
            "tap" -> {
                val x = optCoord(actionObject, "x", "x1")
                val y = optCoord(actionObject, "y", "y1")
                if (x == null || y == null) return null to "missing_coordinates"
                AgentAction.Tap(x, y)
            }
            "tap_element", "tap_text" -> AgentAction.TapElement(
                target = actionObject.optString("target").ifBlank { actionObject.optString("text") }.trim(),
                fallbackX = optCoord(actionObject, "x", "x1"),
                fallbackY = optCoord(actionObject, "y", "y1"),
            )
            "long_press" -> {
                val x = optCoord(actionObject, "x", "x1")
                val y = optCoord(actionObject, "y", "y1")
                if (x == null || y == null) return null to "missing_coordinates"
                AgentAction.LongPress(x, y)
            }
            "swipe", "scroll" -> {
                val (swipeAction, swipeError) = parseSwipeOrScroll(type, actionObject)
                if (swipeError != null || swipeAction == null) return null to (swipeError ?: "missing_swipe_coordinates")
                swipeAction
            }
            "type" -> AgentAction.Type(actionObject.optString("text"))
            "key" -> AgentAction.Key(actionObject.optString("combo"))
            "launch", "open_app" -> AgentAction.Launch(
                actionObject.optString("package")
                    .ifBlank { actionObject.optString("package_name") }
                    .ifBlank { actionObject.optString("app") }
            )
            "list_apps", "find_app" -> AgentAction.ListApps(
                actionObject.optString("query").ifBlank { actionObject.optString("text") }.trim()
            )
            "read_screen" -> AgentAction.ReadScreen
            "request_image", "inspect_image", "view_image" -> AgentAction.RequestImage
            "remember" -> AgentAction.Remember(
                key = actionObject.optString("key").trim(),
                value = actionObject.optString("value").ifBlank { actionObject.optString("text") }.trim(),
            )
            "wait" -> AgentAction.Wait(bounded(actionObject.optInt("ms", 200), 0, 5000))
            "back" -> AgentAction.Back
            "home" -> AgentAction.Home
            "finish" -> AgentAction.Finish
            else -> return null to "unknown_action:$type"
        }
        if (action is AgentAction.Type && action.text.isEmpty()) {
            return null to "empty_text"
        }
        if (action is AgentAction.Launch && action.packageName.isEmpty()) {
            return null to "empty_package"
        }
        if (action is AgentAction.TapElement && action.target.isEmpty()) {
            return null to "empty_target"
        }
        if (action is AgentAction.Remember && (action.key.isEmpty() || action.value.isEmpty())) {
            return null to "empty_memory"
        }
        return action to null
    }

    private fun parseSwipeOrScroll(
        type: String,
        actionObject: JSONObject,
    ): Pair<AgentAction.Swipe?, String?> {
        val duration = bounded(actionObject.optInt("duration_ms", 350), 100, 2000)
        val rawX1 = optCoord(actionObject, "x1", "x", "start_x", "from_x")
        val rawY1 = optCoord(actionObject, "y1", "y", "start_y", "from_y")
        val rawX2 = optCoord(actionObject, "x2", "end_x", "to_x")
        val rawY2 = optCoord(actionObject, "y2", "end_y", "to_y")
        if (rawX1 != null && rawY1 != null && rawX2 != null && rawY2 != null) {
            // 防护顶部状态栏下拉误触：起手落入 y < 80 的向下滑动统一夹紧到内容区安全起点
            val safeY1 = if (rawY1 < MIN_SAFE_SWIPE_START_Y && rawY2 > rawY1) SAFE_SWIPE_DOWN_START_Y else rawY1
            val safeY2 = if (rawY1 < MIN_SAFE_SWIPE_START_Y && rawY2 > rawY1) {
                max(rawY2, min(850, safeY1 + 240))
            } else {
                rawY2
            }
            return AgentAction.Swipe(rawX1, safeY1, rawX2, safeY2, duration) to null
        }
        val direction = actionObject.optNonBlankString("direction")?.lowercase()
        if (direction != null) {
            val coords = if (type == "scroll") {
                when (direction) {
                    "down" -> intArrayOf(500, 720, 500, 360)
                    "up" -> intArrayOf(500, 320, 500, 680)
                    "right" -> intArrayOf(780, 500, 220, 500)
                    "left" -> intArrayOf(220, 500, 780, 500)
                    else -> null
                }
            } else {
                when (direction) {
                    "up" -> intArrayOf(500, 720, 500, 360)
                    "down" -> intArrayOf(500, 320, 500, 680)
                    "left" -> intArrayOf(780, 500, 220, 500)
                    "right" -> intArrayOf(220, 500, 780, 500)
                    else -> null
                }
            } ?: return null to "invalid_swipe_direction:$direction"
            return AgentAction.Swipe(coords[0], coords[1], coords[2], coords[3], duration) to null
        }
        return null to "missing_swipe_coordinates"
    }

    private fun stripFence(raw: String): String {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("```")) return trimmed
        val firstNewline = trimmed.indexOf('\n')
        if (firstNewline < 0) return trimmed
        val lastFence = trimmed.lastIndexOf("```")
        if (lastFence <= firstNewline) return trimmed.substring(firstNewline + 1)
        return trimmed.substring(firstNewline + 1, lastFence).trim()
    }

    private fun optCoord(json: JSONObject, vararg keys: String): Int? {
        for (key in keys) {
            if (!json.has(key) || json.isNull(key)) continue
            val raw = json.opt(key)
            val parsed = when (raw) {
                is Number -> raw.toInt()
                is String -> raw.trim().toIntOrNull()
                else -> null
            }
            if (parsed != null) return bounded(parsed, 0, 1000)
        }
        return null
    }

    private fun bounded(value: Int, min: Int, max: Int): Int = max(min, min(max, value))

    private const val MIN_SAFE_SWIPE_START_Y = 80
    private const val SAFE_SWIPE_DOWN_START_Y = 240
}
