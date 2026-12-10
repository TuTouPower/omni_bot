package com.aiou.agent.agent

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 护栏 fail-closed 在生产原子动作入口上的接线验证（不只是纯策略单测）。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class AtomicGuardWiringTest {
    @Before
    fun setUp() {
        StandaloneAgentHost.resetForTest()
    }

    @After
    fun tearDown() {
        StandaloneAgentHost.resetForTest()
    }

    @Test
    fun `atomic tap without an accessibility snapshot is rejected as risk blocked`() {
        val result = StandaloneAgentHost.executeAtomicAction(AgentAction.Tap(10, 20), riskGuardEnabled = false)
        assertFalse(result.ok)
        assertEquals(ActionErrorCode.RISK_BLOCKED, result.error?.code)
        assertTrue(result.reason.contains(AtomicGuardPolicy.SNAPSHOT_UNAVAILABLE))
    }

    @Test
    fun `atomic type without an accessibility snapshot is rejected even with risk guard off`() {
        val result = StandaloneAgentHost.executeAtomicAction(AgentAction.Type("hello"), riskGuardEnabled = false)
        assertFalse(result.ok)
        assertEquals(ActionErrorCode.RISK_BLOCKED, result.error?.code)
    }

    @Test
    fun `atomic wait without a snapshot is not blocked by the guard`() {
        val result = StandaloneAgentHost.executeAtomicAction(AgentAction.Wait(10), riskGuardEnabled = false)
        assertNotEquals(ActionErrorCode.RISK_BLOCKED, result.error?.code)
    }
}
