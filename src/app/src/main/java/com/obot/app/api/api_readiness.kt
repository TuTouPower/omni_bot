package com.obot.app.api

import com.obot.app.ui.CheckupReport
import org.json.JSONArray
import org.json.JSONObject

/**
 * 就绪状态 JSON：与手机端体检共用 `ReadinessDiagnostics` 的四灯与条目清单。
 * bridge 变体已随 t0182 删除，不再有端侧 VLM 不适用的变体口径。
 */
internal object ApiReadiness {
    const val VLM_ITEM_ID = "vlm_config"

    fun toJson(report: CheckupReport): JSONObject {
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
            items.put(
                JSONObject()
                    .put("id", item.id)
                    .put("light", item.light.name.lowercase())
                    .put("title", item.title)
                    .put("ready", item.ready)
                    .put("severity", item.severity.name.lowercase())
                    .put("reason", item.reason)
                    .put("fix_action", item.fixAction.name.lowercase())
                    .put("fix_label", item.fixLabel)
                    .put("applicable", true),
            )
        }
        val abnormal = items.length().let { count ->
            (0 until count).count { index -> !items.getJSONObject(index).getBoolean("ready") }
        }
        return JSONObject()
            .put("ok", true)
            .put("edition", OpenApiController.EDITION_STANDALONE)
            .put("vlm_applicable", true)
            .put("all_ready", abnormal == 0)
            .put("abnormal_count", abnormal)
            .put("overall_summary", if (abnormal == 0) "整机可用：四项核心能力均已就绪" else "发现 $abnormal 项待处理")
            .put("lights", lights)
            .put("items", items)
    }
}
