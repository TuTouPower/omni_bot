package com.aiou.agent.ui

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.os.Handler
import android.os.Looper

/**
 * 短扫 BLE 列表：只收集 `AI Fei-*` 前缀板并按 RSSI 由强到弱返回，
 * 供扫码取消/无相机权限时按尾号选板。扫描窗口有界，结束即 stopScan。
 */
internal class BoardBleScanner(
    private val adapterProvider: () -> BluetoothAdapter? = {
        @Suppress("DEPRECATION")
        BluetoothAdapter.getDefaultAdapter()
    },
    private val handler: Handler = Handler(Looper.getMainLooper()),
    private val scanTimeoutMs: Long = DEFAULT_SCAN_MS,
) {
    private val found = LinkedHashMap<String, BoardCandidate>()
    private var scanner: android.bluetooth.le.BluetoothLeScanner? = null
    private var callback: ScanCallback? = null
    private var onResult: ((List<BoardCandidate>) -> Unit)? = null
    private var finishTask: Runnable? = null

    @SuppressLint("MissingPermission")
    fun scan(onResult: (List<BoardCandidate>) -> Unit) {
        stop()
        this.onResult = onResult
        found.clear()
        val adapter = adapterProvider()
        if (adapter == null || !adapter.isEnabled) {
            deliver()
            return
        }
        val le = runCatching { adapter.bluetoothLeScanner }.getOrNull()
        if (le == null) {
            deliver()
            return
        }
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        val listener = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                record(result)
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                results.forEach(::record)
            }
        }
        scanner = le
        callback = listener
        val started = runCatching { le.startScan(null, settings, listener) }.isSuccess
        if (!started) {
            scanner = null
            callback = null
            deliver()
            return
        }
        val task = Runnable { deliver() }
        finishTask = task
        handler.postDelayed(task, scanTimeoutMs)
    }

    fun stop() {
        finishTask?.let { handler.removeCallbacks(it) }
        finishTask = null
        val le = scanner
        val listener = callback
        scanner = null
        callback = null
        if (le != null && listener != null) {
            runCatching { le.stopScan(listener) }
        }
    }

    private fun record(result: ScanResult) {
        val name = (result.scanRecord?.deviceName ?: runCatching { result.device?.name }.getOrNull())
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: return
        if (!BoardCandidates.isCandidate(name)) return
        val address = runCatching { result.device?.address }.getOrNull().orEmpty()
        if (address.isBlank()) return
        val candidate = BoardCandidate(name = name, address = address, rssi = result.rssi)
        val existing = found[address.uppercase()]
        if (existing == null || candidate.rssi > existing.rssi) {
            found[address.uppercase()] = candidate
        }
    }

    private fun deliver() {
        val listener = onResult ?: return
        onResult = null
        stop()
        listener(BoardCandidates.rank(found.values.toList()))
    }

    companion object {
        const val DEFAULT_SCAN_MS = 6_000L
    }
}
