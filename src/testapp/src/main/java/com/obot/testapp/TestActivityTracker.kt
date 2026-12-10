package com.obot.testapp

import android.app.Activity
import java.lang.ref.WeakReference

object TestActivityTracker {
    var current: WeakReference<Activity>? = null
}
