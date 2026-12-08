package com.aiou.agent.bridge

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.view.InputDevice
import com.aiou.agent.agent.PeripheralStatusSnapshot

internal data class BleHogpPolicy(
    val hogpPriorityYieldMs: Long = 1_800L,
    val pollIntervalMs: Long = 100L,
    val smpSettleBeforeMtuMs: Long = 350L,
    val splitBrainSettleWaitMs: Long = 1_600L,
    val aclReleaseWindowMs: Long = 2_600L,
    val maxSplitBrainRecoveries: Int = 2,
) {
    companion object {
        val DEFAULT = BleHogpPolicy()
    }
}

/**
 * 协调 Android 系统蓝牙输入服务（HidHostService / HOGP 0x1812）与 App 私有 GATT 会话的时序：
 * 1) 建连前若系统尚未挂载外接输入设备，优先让出 HOGP 窗口，避免并发抢占链路加密与广播；
 * 2) 若出现「控制已连但 HID 未就绪」脑裂，有界释放 GATT 让外设恢复广播供系统建连，随后自动回连。
 */
internal class BleHogpCoordinator(
    private val policy: BleHogpPolicy = BleHogpPolicy.DEFAULT,
    private val isHidInputMounted: () -> Boolean,
    private val nudgeHidHost: () -> Unit = {},
    private val sleeper: (Long) -> Unit = { Thread.sleep(it) },
) {
    fun yieldForSystemHogpBeforeGatt() {
        if (policy.hogpPriorityYieldMs <= 0L || isHidInputMounted()) return
        nudgeHidHost()
        waitUntilOrTimeout(policy.hogpPriorityYieldMs) { isHidInputMounted() }
    }

    fun smpSettleDelayMs(): Long =
        if (isHidInputMounted()) 0L else policy.smpSettleBeforeMtuMs.coerceAtLeast(0L)

    fun recoverSplitBrainIfNeeded(
        initial: PeripheralStatusSnapshot,
        pollCurrentSnapshot: () -> PeripheralStatusSnapshot,
        releaseGattSession: () -> Unit,
        reconnectGattSession: () -> PeripheralStatusSnapshot,
    ): PeripheralStatusSnapshot {
        if (!initial.connected || initial.hidReady || initial.mode == HidMode.USB_ABS) {
            return initial
        }
        var current = initial
        if (policy.splitBrainSettleWaitMs > 0L) {
            val step = policy.pollIntervalMs.coerceAtLeast(10L)
            var waited = 0L
            while (waited < policy.splitBrainSettleWaitMs) {
                val slice = minOf(step, policy.splitBrainSettleWaitMs - waited)
                sleeper(slice)
                waited += slice
                current = pollCurrentSnapshot()
                if (!current.connected || current.hidReady || current.mode == HidMode.USB_ABS) {
                    return current
                }
            }
        }
        repeat(policy.maxSplitBrainRecoveries.coerceAtLeast(0)) {
            releaseGattSession()
            nudgeHidHost()
            waitUntilOrTimeout(policy.aclReleaseWindowMs) { isHidInputMounted() }
            current = reconnectGattSession()
            if (!current.connected || current.hidReady || current.mode == HidMode.USB_ABS) {
                return current
            }
        }
        return current.copy(
            lastError = current.lastError ?: "系统蓝牙输入通道未就绪，请在蓝牙设置中确认已开启「输入设备」",
        )
    }

    private inline fun waitUntilOrTimeout(totalMs: Long, condition: () -> Boolean) {
        if (totalMs <= 0L) return
        val step = policy.pollIntervalMs.coerceAtLeast(10L)
        var elapsed = 0L
        while (elapsed < totalMs && !condition()) {
            val slice = minOf(step, totalMs - elapsed)
            sleeper(slice)
            elapsed += slice
        }
    }

    companion object {
        private const val PROFILE_HID_HOST = 4

        fun isPeripheralInputDeviceMounted(
            deviceNamePrefix: String = BleControlGatt.DEVICE_NAME_PREFIX,
        ): Boolean = runCatching {
            InputDevice.getDeviceIds().any { id ->
                val dev = InputDevice.getDevice(id) ?: return@any false
                if (dev.isVirtual) return@any false
                val matchesName = dev.name?.startsWith(deviceNamePrefix, ignoreCase = true) == true
                val isPointer = (dev.sources and InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE ||
                    (dev.sources and InputDevice.SOURCE_TOUCHSCREEN) == InputDevice.SOURCE_TOUCHSCREEN
                matchesName && isPointer
            }
        }.getOrDefault(false)

        @SuppressLint("MissingPermission")
        fun bestEffortNudgeHidHost(context: Context, device: BluetoothDevice?) {
            if (device == null) return
            runCatching {
                val adapter = BluetoothAdapter.getDefaultAdapter() ?: return
                adapter.getProfileProxy(
                    context.applicationContext,
                    object : BluetoothProfile.ServiceListener {
                        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                            try {
                                val m = proxy.javaClass.methods.firstOrNull {
                                    it.name == "connect" && it.parameterTypes.size == 1
                                }
                                m?.invoke(proxy, device)
                            } catch (_: Throwable) {
                            } finally {
                                runCatching { adapter.closeProfileProxy(profile, proxy) }
                            }
                        }

                        override fun onServiceDisconnected(profile: Int) = Unit
                    },
                    PROFILE_HID_HOST,
                )
            }
        }
    }
}
