package com.aiou.agent.service

import android.content.pm.ServiceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MicrophoneForegroundServiceTypeTest {

    @Test
    fun `microphone type is applied in the same startForeground call`() {
        val controller = Robolectric.buildService(AiOuAccessibilityService::class.java).create()
        val service = controller.get()
        try {
            assertTrue(service.setMicrophoneForeground(true))
            val applied = ReflectionHelpers.callInstanceMethod<Int>(
                shadowOf(service),
                "getForegroundServiceType",
            )
            assertEquals(
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
                applied,
            )
        } finally {
            controller.destroy()
        }
    }
}
