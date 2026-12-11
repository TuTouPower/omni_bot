package com.obot.testapp

import android.view.WindowManager
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** t0169：安全页窗口必须置 FLAG_SECURE，否则截图护栏补验无对象可测。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class TestSecureActivityTest {
    @Test
    fun secureActivitySetsFlagSecure() {
        val activity = Robolectric.buildActivity(TestSecureActivity::class.java).create().get()
        val flags = activity.window.attributes.flags
        assertTrue(flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
    }
}
