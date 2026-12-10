package com.aiou.agent.api

import com.aiou.agent.ui.CheckupReport
import org.json.JSONArray
import org.json.JSONObject

/**
 * 就绪状态 JSON：与手机端体检共用 `ReadinessDiagnostics` 的四灯与条目清单，
 * `bridge` 变体显式标记端侧 VLM 不适用（由电脑侧提供决策模型）。
 */
internal object ApiReadiness {
    fun toJson(report: CheckupReport, edition: ApiEdition, vlmApplicable: Boolean): JSONObject {
        val lights = JSONArray()
        report.lights.forEach { light ->
            lights.put(
                JSONObject()
                    .put("id", light.id.name.lowercase())
                    .put("title", light.title)
                    .put("ready", light.ready)
                    .put("severity", light.severity.name.lowercase())
                    .put("badge", light.badgeText)
                    .put("summary", light.summary),
            )
        }
        val items = JSONArray()
        report.items.forEach { item ->
            val notApplicable = !vlmApplicable && item.id == VLM_ITEM_ID
            items.put(
                JSONObject()
                    .put("id", item.id)
                    .put("light", item.light.name.lowercase())
                    .put("title", item.title)
                    .put("ready", if (notApplicable) true else item.ready)
                    .put("severity", if (notApplicable) "ready" else item.severity.name.lowercase())
                    .put("reason", if (notApplicable) VLM_NOT_APPLICABLE_REASON else item.reason)
                    .put("fix_action", item.fixAction.name.lowercase())
                    .put("fix_label", item.fixLabel)
                    .put("applicable", !notApplicable),
            )
        }
        val abnormal = items.length().let { count ->
            (0 until count).count { index -> !items.getJSONObject(index).getBoolean("ready") }
        }
        return JSONObject()
            .put("ok", true)
            .put("edition", edition.wireName)
            .put("vlm_applicable", vlmApplicable)
            .put("all_ready", abnormal == 0)
            .put("abnormal_count", abnormal)
            .put("overall_summary", if (abnormal == 0) "整机可用：四项核心能力均已就绪" else "发现 $abnormal 项待处理")
            .put("lights", lights)
            .put("items", items)
    }

    const val VLM_ITEM_ID = "vlm_config"
    const val VLM_NOT_APPLICABLE_REASON = "bridge 变体不适用端侧 VLM，由电脑侧提供决策模型"
}
