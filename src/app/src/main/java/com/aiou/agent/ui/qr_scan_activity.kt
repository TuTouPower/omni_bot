package com.aiou.agent.ui

import android.Manifest
import android.annotation.SuppressLint
import android.hardware.Camera
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.aiou.agent.R
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * App 内扫码：系统相机预览 + 纯本地 ZXing core QR 解码，零 GMS、零联网。
 * 只接受能解析成板 MAC 的二维码（明文 MAC 或 `aiou://` 参数），
 * 取消、超时或无相机权限时返回取消，由设置页回退到 `AI Fei-*` 尾号候选列表。
 */
class QrScanActivity : AppCompatActivity(), SurfaceHolder.Callback {
    private var camera: Camera? = null
    private var surfaceView: SurfaceView? = null
    private val decoding = AtomicBoolean(false)
    private val reader = MultiFormatReader().apply {
        setHints(
            mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.TRY_HARDER to true,
            ),
        )
    }

    @Volatile
    private var lastDecodeAtMs = 0L

    @Volatile
    private var finished = false

    private val cameraPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            surfaceView?.holder?.let { if (it.surface?.isValid == true) openAndStart() }
        } else {
            finishWithReason(REASON_NO_PERMISSION)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = FrameLayout(this)
        val preview = SurfaceView(this).also {
            it.holder.addCallback(this)
            root.addView(
                it,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )
        }
        surfaceView = preview
        val hint = TextView(this).apply {
            text = "对准设备上的配对二维码\n（识别到板 MAC 后自动拉起系统配对弹窗）"
            setTextColor(ContextCompat.getColor(this@QrScanActivity, R.color.text_primary))
            textSize = 14f
            gravity = Gravity.CENTER
            setBackgroundColor(0x99000000.toInt())
            setPadding(24, 24, 24, 24)
        }
        root.addView(
            hint,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            ),
        )
        setContentView(root)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            cameraPermission.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onResume() {
        super.onResume()
        if (camera == null &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED &&
            surfaceView?.holder?.surface?.isValid == true
        ) {
            openAndStart()
        }
    }

    override fun onPause() {
        releaseCamera()
        super.onPause()
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            openAndStart()
        }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        releaseCamera()
    }

    @SuppressLint("MissingPermission")
    private fun openAndStart() {
        if (camera != null || finished) return
        val holder = surfaceView?.holder ?: return
        try {
            val opened = Camera.open()
            val params = opened.parameters
            val target = params.supportedPreviewSizes
                ?.filter { it.width >= 640 && it.height >= 480 }
                ?.minByOrNull { kotlin.math.abs(it.width - 1280) + kotlin.math.abs(it.height - 720) }
            if (target != null) {
                params.setPreviewSize(target.width, target.height)
                opened.parameters = params
            }
            val width = target?.width ?: 1280
            val height = target?.height ?: 720
            opened.setPreviewDisplay(holder)
            val frameBytes = width * height * 3 / 2
            opened.addCallbackBuffer(ByteArray(frameBytes))
            opened.setPreviewCallbackWithBuffer { data, _ ->
                if (data != null && !finished) decodeFrame(data, width, height)
                runCatching { opened.addCallbackBuffer(data ?: ByteArray(frameBytes)) }
            }
            opened.startPreview()
            camera = opened
        } catch (_: Exception) {
            runCatching { camera?.release() }
            camera = null
            finishWithReason(REASON_NO_CAMERA)
        }
    }

    private fun decodeFrame(data: ByteArray, width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastDecodeAtMs < DECODE_INTERVAL_MS) return
        if (!decoding.compareAndSet(false, true)) return
        lastDecodeAtMs = now
        try {
            val source = PlanarYUVLuminanceSource(data, width, height, 0, 0, width, height, false)
            val result = runCatching { reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))) }.getOrNull()
            val payload = result?.text?.let { PairingQrPayload.parse(it) } ?: return
            finishWithResult(payload.address)
        } finally {
            decoding.set(false)
        }
    }

    private fun finishWithResult(address: String) {
        if (finished) return
        finished = true
        setResult(RESULT_OK, intentFor(address))
        finish()
    }

    private fun finishWithReason(reason: String) {
        if (finished) return
        finished = true
        setResult(RESULT_CANCELED, intentFor(null).putExtra(EXTRA_REASON, reason))
        finish()
    }

    private fun intentFor(address: String?) = android.content.Intent().apply {
        address?.let { putExtra(EXTRA_MAC, it) }
    }

    private fun releaseCamera() {
        val current = camera ?: return
        camera = null
        runCatching { current.setPreviewCallbackWithBuffer(null) }
        runCatching { current.stopPreview() }
        runCatching { current.release() }
    }

    companion object {
        const val EXTRA_MAC = "com.aiou.agent.extra.PAIRING_MAC"
        const val EXTRA_REASON = "com.aiou.agent.extra.PAIRING_SCAN_CANCEL_REASON"
        const val REASON_NO_PERMISSION = "camera_permission_denied"
        const val REASON_NO_CAMERA = "camera_unavailable"
        private const val DECODE_INTERVAL_MS = 150L
    }
}
