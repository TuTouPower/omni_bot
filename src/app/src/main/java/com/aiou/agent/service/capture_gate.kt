package com.aiou.agent.service

internal object CaptureGate {
    fun shouldCapture(isInteractive: Boolean, isKeyguardLocked: Boolean): Boolean =
        isInteractive && !isKeyguardLocked
}
