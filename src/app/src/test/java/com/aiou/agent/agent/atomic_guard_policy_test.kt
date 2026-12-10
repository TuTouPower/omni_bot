package com.aiou.agent.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AtomicGuardPolicyTest {
    private val unlockedApp = UiSnapshot(foregroundPackage = "com.tencent.mm", allowedPackage = true)
    private val lockedApp = unlockedApp.copy(locked = true)

    @Test
    fun `null snapshot fails closed for effectful actions`() {
        listOf<AgentAction>(
            AgentAction.Tap(10, 20),
            AgentAction.TapElement("提交"),
            AgentAction.LongPress(10, 20),
            AgentAction.Swipe(1, 2, 3, 4, 300),
            AgentAction.Pinch(500, 500, directionIn = true, magnitude = "short"),
            AgentAction.DoubleTap(500, 500),
            AgentAction.Drag(1, 2, 3, 4),
            AgentAction.Type("hello"),
            AgentAction.Key("enter"),
            AgentAction.Launch("com.aiou.testapp"),
            AgentAction.Back,
        ).forEach { action ->
            assertEquals(
                "空快照下 ${action.javaClass.simpleName} 必须 fail-closed",
                AtomicGuardPolicy.SNAPSHOT_UNAVAILABLE,
                AtomicGuardPolicy.evaluate(action, riskGuardEnabled = false, snapshot = null),
            )
        }
    }

    @Test
    fun `null snapshot still allows wait home and read only actions`() {
        listOf<AgentAction>(
            AgentAction.Wait(500),
            AgentAction.Home,
            AgentAction.ReadScreen,
            AgentAction.RequestImage,
            AgentAction.ListApps(),
            AgentAction.Remember("k", "v"),
        ).forEach { action ->
            assertNull(
                "空快照下非效应动作 ${action.javaClass.simpleName} 应放行",
                AtomicGuardPolicy.evaluate(action, riskGuardEnabled = true, snapshot = null),
            )
        }
    }

    @Test
    fun `lock screen touch ban survives turning risk guard off`() {
        assertEquals(
            AtomicGuardPolicy.LOCKED,
            AtomicGuardPolicy.evaluate(AgentAction.Tap(10, 20), riskGuardEnabled = false, snapshot = lockedApp),
        )
        assertEquals(
            AtomicGuardPolicy.LOCKED,
            AtomicGuardPolicy.evaluate(AgentAction.Type("secret"), riskGuardEnabled = false, snapshot = lockedApp),
        )
        assertEquals(
            AtomicGuardPolicy.LOCKED,
            AtomicGuardPolicy.evaluate(AgentAction.Tap(10, 20), riskGuardEnabled = true, snapshot = lockedApp),
        )
    }

    @Test
    fun `risk guard off allows actions on unlocked ordinary apps`() {
        assertNull(AtomicGuardPolicy.evaluate(AgentAction.Tap(10, 20), false, unlockedApp))
        assertNull(
            AtomicGuardPolicy.evaluate(
                AgentAction.Tap(10, 20),
                false,
                unlockedApp.copy(passwordField = true, secureFrame = true, allowedPackage = false),
            ),
        )
        // AC-0003：关闭风险拦截后支付类动作同样放行。
        assertNull(
            AtomicGuardPolicy.evaluate(
                AgentAction.Tap(10, 20),
                false,
                unlockedApp.copy(suspiciousText = "确认支付"),
            ),
        )
        assertNull(AtomicGuardPolicy.evaluate(AgentAction.Wait(10), false, lockedApp))
    }

    @Test
    fun `risk guard on still blocks password secure frames and incoming calls`() {
        assertTrue(
            AtomicGuardPolicy.evaluate(AgentAction.Tap(10, 20), true, unlockedApp.copy(passwordField = true))!!
                .contains("密码"),
        )
        assertTrue(
            AtomicGuardPolicy.evaluate(AgentAction.Tap(10, 20), true, unlockedApp.copy(secureFrame = true))!!
                .contains("受保护"),
        )
        assertTrue(
            AtomicGuardPolicy.evaluate(AgentAction.Tap(10, 20), true, unlockedApp.copy(incomingCall = true))!!
                .contains("来电"),
        )
        assertNull(AtomicGuardPolicy.evaluate(AgentAction.Tap(10, 20), true, unlockedApp))
    }

    @Test
    fun `self app guard still allows non effectful wait and reads`() {
        assertTrue(ActionGuardrailState.isAllowedOnSelfApp(AgentAction.Wait(100)))
        assertTrue(ActionGuardrailState.isAllowedOnSelfApp(AgentAction.ReadScreen))
        assertFalse(ActionGuardrailState.isAllowedOnSelfApp(AgentAction.Tap(1, 2)))
    }

    @Test
    fun `effectful action classification excludes read only and terminal actions`() {
        assertTrue(RiskGuard.isEffectfulAction(AgentAction.Tap(1, 2)))
        assertTrue(RiskGuard.isEffectfulAction(AgentAction.TapElement("提交")))
        assertTrue(RiskGuard.isEffectfulAction(AgentAction.Type("a")))
        assertTrue(RiskGuard.isEffectfulAction(AgentAction.Launch("com.aiou.testapp")))
        assertTrue(RiskGuard.isEffectfulAction(AgentAction.Back))
        assertFalse(RiskGuard.isEffectfulAction(AgentAction.Wait(10)))
        assertFalse(RiskGuard.isEffectfulAction(AgentAction.Home))
        assertFalse(RiskGuard.isEffectfulAction(AgentAction.ReadScreen))
        assertFalse(RiskGuard.isEffectfulAction(AgentAction.RequestImage))
        assertFalse(RiskGuard.isEffectfulAction(AgentAction.ListApps()))
        assertFalse(RiskGuard.isEffectfulAction(AgentAction.Remember("k", "v")))
        assertFalse(RiskGuard.isEffectfulAction(AgentAction.Finish))
    }

    /**
     * 动作全集对账：新增 sealed 子类必须在此显式归类，否则用例失败。
     * 生产实现为 fail-safe 白名单（未列出即按效应动作），本用例保证分类不会悄悄漂移。
     */
    @Test
    fun `every agent action subclass is explicitly classified`() {
        val effectful = setOf("Tap", "TapElement", "LongPress", "Swipe", "Pinch", "DoubleTap", "Drag", "Type", "Key", "Launch", "Back")
        val nonEffectful = setOf("Wait", "ListApps", "ReadScreen", "RequestImage", "Remember", "Home", "Finish")
        val declared = AgentAction::class.java.declaredClasses
            .filter { AgentAction::class.java.isAssignableFrom(it) }
            .map { it.simpleName }
            .toSet()
        assertEquals(
            "新增动作必须同时更新 effectful/nonEffectful 归类",
            effectful + nonEffectful,
            declared,
        )
    }
}
