package com.aiou.agent.api

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenApiSkillContractTest {
    private fun skillDoc(): String {
        var dir = File(System.getProperty("user.dir") ?: error("缺少工作目录")).absoluteFile
        while (!File(dir, ".agents/skills/omni-bot-api/SKILL.md").isFile) {
            dir = dir.parentFile ?: error("无法定位仓库根目录")
        }
        return File(dir, ".agents/skills/omni-bot-api/SKILL.md").readText(Charsets.UTF_8)
    }

    @Test
    fun `skill document covers every route and shared contracts`() {
        val doc = skillDoc()
        val required = listOf(
            "/v1/health",
            "/v1/tasks",
            "/v1/tasks/{task_id}",
            "/v1/tasks/{task_id}/reply",
            "/v1/tasks/{task_id}/stop",
            "/v1/tasks/stop",
            "/v1/observation",
            "/v1/actions/tap",
            "/v1/actions/long_press",
            "/v1/actions/swipe",
            "/v1/actions/type",
            "/v1/actions/key",
            "/v1/actions/launch",
            "/v1/actions/back",
            "/v1/actions/home",
            "/v1/peripheral",
            "/v1/peripheral/connect",
            "/v1/peripheral/disconnect",
            "/v1/peripheral/unpair",
            "/v1/peripheral/firmware-upgrade",
            "/v1/wake-words",
            "/v1/wake-words/select",
            "/v1/speech",
            "/v1/voice/listen",
            "/v1/history",
            "/v1/settings",
            "/v1/vlm-profiles",
            "/v1/vlm-profiles/{id}/activate",
            "/v1/vlm-profiles/{id}/probe",
            "/v1/runtime-logs",
            "/v1/runtime-logs/{task_id}",
            "/v1/runtime-logs/{task_id}/screenshots/{step}",
            "Authorization: Bearer",
            "401",
            "409",
            "413",
            "429",
            "ask_user",
            "任务级 vs 原子级",
        )
        required.forEach { fragment ->
            assertTrue("Skill 缺少契约片段：$fragment", doc.contains(fragment))
        }
    }

    @Test
    fun `skill never embeds a real bearer token`() {
        val doc = skillDoc()
        val literal = Regex("""Bearer\s+(?!<token>|<HID Token>|\${'$'}TOKEN)([A-Za-z0-9_-]{32,})""")
        assertTrue(literal.find(doc) == null)
        assertTrue(doc.contains("OMNI_BOT_API_TOKEN"))
    }
}
