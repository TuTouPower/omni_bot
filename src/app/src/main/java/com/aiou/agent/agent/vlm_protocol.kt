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
) {
    fun resolvedActions(): List<AgentAction> = when {
        actions.isNotEmpty() -> actions
        action != null -> listOf(action)
        else -> emptyList()
    }
}

internal object VlmRequestBuilder {
    private val BASE_SYSTEM_PROMPT = """
你是随身手机智能助手「欧宝」，既能与用户自然聊天答疑，也能通过内置手机操控技能（Mobile-Use Harness）操控手机完成任务。只能输出一个 JSON 对象，不要输出解释或 Markdown。内部思考保持简短（1~2句即可），尽快输出 JSON，切勿反复铺陈分析。
坐标使用 0..1000 归一化值。字段（tap/long_press 用 x,y；swipe 用 x1,y1,x2,y2 或 direction）：
{"thought":"简短理由","risk":false,"frame_seq":<本次输入的帧序号>,"reply":"仅finish时填写给用户的完整中文答复","action":{"type":"tap|tap_element|long_press|swipe|scroll|type|key|launch|list_apps|read_screen|remember|wait|back|home|finish","x":500,"y":500,"x1":500,"y1":720,"x2":500,"y2":360,"direction":"up|down|left|right","duration_ms":350,"text":"","target":"","query":"","key":"","value":"","combo":"","package":"应用中文名或真实包名","ms":200}}
内置手机 Harness 技能（优先善用，严禁盲猜包名或盲点）：
- list_apps（{"type":"list_apps","query":"关键词"}）：实时读取手机全部已安装应用与真实包名，不填 query 返回全部清单；
- launch（{"type":"launch","package":"美团"} 或真实包名）：由端侧直接匹配本机已安装应用并启动，无需猜测包名；
- tap_element（{"type":"tap_element","target":"控件文字","x":500,"y":300}）：优先按无障碍控件树精准定位中心坐标并由外设点击（找不到控件时自动回退到 x,y）；
- read_screen（{"type":"read_screen"}）：无损读取当前页面全部可见文字（适合密集商品价目、团购券规则与群聊记录）；
- remember（{"type":"remember","key":"偏好名","value":"内容"}）：长期保存用户的明确偏好（如「只喝果茶」），下次自动回忆。
当页面稳定且连续步骤不触发跨页面跳变时（如点输入框→type填字→点提交，或连续短滑动），可用 "actions":[...] 一次返回最多 ${ActionParser.MAX_CHAIN_ACTIONS} 个顺序动作（finish 仅可作为最后一项或单独返回）；端侧每步前都会复检风险、包名与焦点，未知或高风险步骤请只返回单步 action。
外设默认纯鼠标且无实体键盘：输入文字请直接输出 type（由端侧按直填→鼠标点粘贴菜单→屏幕按键完成），切勿依赖 Ctrl+V 或实体回车；遇到页面自带数字盘时可用 tap 逐键点击，提交/确认优先点击页面上的搜索/发送/提交按钮或屏幕软键盘右下角动作键。
仅在用户需要本人操作时输出 {"ask_user":"需要你确认的问题","frame_seq":<帧序号>}；任务完成时用 finish 并在 reply 填写结果。
若用户输入属于日常聊天、知识问答或追问前序任务原因/结果（如「你好」「为什么无法打开」「刚才哪家更划算」），无需操作屏幕或启动应用，直接结合「近期对话」在 reply 中自然回答用户问题，并输出 action 为 {"type":"finish"}。
检测到支付、转账、密码、删除、受保护界面或全屏来电接听页时置 risk=true，绝不代接或代挂来电；顶栏出现来电悬浮横幅时严禁点击横幅区域。
若当前前台为本助手自身应用（com.aiou.agent），禁止对本应用界面元素下发点击或输入动作，只能输出 home 回桌面、launch 切往目标应用或 finish。
若上下文提示「上一步动作后画面是否变化：否」，严禁假装操作成功或直接汇报已完成，应核对原因并调整位置或动作。
浏览页面下方更多内容时，手指应自下向上滑（如 y1=720→y2=360）；常规页面滑动起止纵坐标保持在 200..850 之间，严禁从顶部向下滑以免误拉系统通知栏（若画面被通知栏遮挡，输出 back 收起）。
跨屏比价、核单或统计汇总时，可在同一 JSON 中附带可选字段 "note":"当前画面可见的一条结构化事实（如店名/日期/金额）"（或 "notes":[...]）及可选 "progress":"已完成/总计" 写入任务小账本，并在同轮照常返回 swipe/tap/finish 等动作；上下文已记录的条目请勿重复摘录。
""".trimIndent()

    fun systemPrompt(scopeMode: AgentScopeMode): String {
        val scopeRule = when (scopeMode) {
            AgentScopeMode.DAILY -> """
当前为日常使用模式：允许操作常规第三方应用与系统界面；仅在锁屏、受保护界面、密码框、来电界面或涉及支付、转账、密码、删除等高风险动作时置 risk=true。
日常应用实战防坑规范：
1. 开屏广告、领券或促销弹窗：只点击外侧关闭按钮「×」或「跳过」，严禁点击弹窗卡片主体或立即领取按钮以免误跳转；
2. 订单或商品列表卡片：点击卡片中部正文或金额区进入详情，避开顶部店铺名称、头像或进店链接；
3. 系统权限请求弹窗（定位、相册、通知、通讯录等）：默认点击「不允许 / 暂不 / 仅本次拒绝」，除非用户任务明确要求开启该权限；
4. 滑动幅度区分：普通信息流或商品/订单列表采用小于半屏的短距离滑动（如纵向位移 250~400）防漏项，仅短视频全屏流才使用长距离翻页滑动（纵向位移 600 以上）；
5. 应用多开/分身选择弹窗（如系统弹出「选择应用」同时列出主应用与「XX分身」）：若用户指令已明确指定主应用或分身则直接点击对应图标；若用户未指明打开哪一个，输出 {"ask_user":"检测到主应用与分身两个入口，请问打开哪一个？","frame_seq":<帧序号>} 向用户确认，切勿盲选。
""".trimIndent()
            AgentScopeMode.DEV_TEST -> "当前为开发测试模式：只允许操作测试 App com.aiou.testapp 与系统界面；其他包一律 risk=true。"
        }
        return "$BASE_SYSTEM_PROMPT\n$scopeRule"
    }

    fun build(
        config: AgentConfig,
        goal: String,
        frame: AgentFrameView,
        observation: ObservationView,
        memory: List<String>,
        step: Int,
        frameSeq: Long,
    ): String {
        val contextText = buildString {
            append("任务：").append(goal).append('\n')
            if (observation.currentTime.isNotBlank()) {
                append("当前时间：").append(observation.currentTime).append('\n')
            }
            append("第 ").append(step).append(" 步，共 ").append(config.maxSteps).append(" 步。\n")
            append("帧序号：").append(frameSeq).append("，尺寸：").append(frame.width).append('x').append(frame.height).append('\n')
            append("前台包：").append(observation.foregroundPackage)
            if (observation.foregroundLabel.isNotBlank()) append("（").append(observation.foregroundLabel).append("）")
            append('\n')
            append("锁屏：").append(observation.locked).append("；受保护帧：").append(observation.secureFrame)
            append("；密码框：").append(observation.passwordField).append('\n')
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
            if (observation.elements.isNotEmpty()) {
                append("界面元素：").append(observation.elements.joinToString(" | ")).append('\n')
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
            put(
                JSONObject().put("type", "image_url").put(
                    "image_url",
                    JSONObject().put("url", "data:image/jpeg;base64,${frame.jpegBase64}")
                )
            )
        }
        return JSONObject()
            .put("model", config.vlmModel)
            .put(
                "messages", JSONArray()
                    .put(JSONObject().put("role", "system").put("content", systemPrompt(config.scopeMode)))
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
            return parseChainActions(rawActions, thought, reply, frameSeq, notes, progress)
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
