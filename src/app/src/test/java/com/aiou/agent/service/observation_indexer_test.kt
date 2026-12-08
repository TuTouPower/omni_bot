package com.aiou.agent.service

import android.graphics.Rect
import android.view.accessibility.AccessibilityWindowInfo
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class ObservationIndexerTest {
    @Test
    fun `unlabeled clickable count only includes nodes with visible area`() {
        val nodes = listOf(
            Rect(10, 10, 20, 20),
            Rect(-10, 10, 5, 20),
            Rect(-20, 10, -10, 20),
            Rect(100, 10, 120, 20),
            Rect(20, 20, 20, 30),
            Rect(20, 20, 30, 20),
        ).map { bounds ->
            ObservedNode(label = "", bounds = bounds, clickable = true, editable = false, password = false)
        }
        val window = ObservedWindow(
            type = AccessibilityWindowInfo.TYPE_APPLICATION,
            isActive = true,
            packageName = "com.aiou.testapp",
            bounds = Rect(0, 0, 100, 100),
            nodes = nodes,
        )

        val observation = ObservationIndexer.buildIndexedObservation(listOf(window), 100, 100)

        assertEquals(2, observation.unlabeledInteractiveCount)
    }
}
