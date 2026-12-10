package com.obot.app.service

internal object CaptureGate {
    fun shouldCapture(isInteractive: Boolean, isKeyguardLocked: Boolean): Boolean =
        isInteractive && !isKeyguardLocked
}
