package com.obot.app.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/**
 * 按需授权承载 Activity（t0180 方案 A）：透明无界面，不依赖任何主界面存活。
 * 仅在调用方已向用户说明并征得同意、且经统一拉起接口触发时拉起系统运行时
 * 权限弹窗；全部授予或拒绝后即结束，永久拒绝时转应用详情设置页供恢复。
 */
class PermissionRequestActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val permissions = intent.getStringArrayExtra(EXTRA_PERMISSIONS)
            ?.filter { it.isNotBlank() }
            .orEmpty()
        if (permissions.isEmpty()) {
            finish()
            return
        }
        val missing = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            finish()
            return
        }
        ActivityCompat.requestPermissions(this, missing.toTypedArray(), REQUEST_CODE)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_CODE) return
        val denied = permissions.filterIndexed { index, _ ->
            grantResults.getOrNull(index) != PackageManager.PERMISSION_GRANTED
        }
        if (shouldOpenSettingsAfterDenial(denied) { shouldShowRequestPermissionRationale(it) }) {
            runCatching {
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                        .setData(Uri.fromParts("package", packageName, null))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
        finish()
    }

    internal companion object {
        internal const val REQUEST_CODE = 4211

        /** 任一被拒权限已永久拒绝（不再展示理由）时转应用详情设置页恢复。 */
        internal fun shouldOpenSettingsAfterDenial(
            denied: List<String>,
            rationale: (String) -> Boolean,
        ): Boolean = denied.isNotEmpty() && denied.any { !rationale(it) }
        const val EXTRA_PERMISSIONS = "permissions"

        fun request(context: Context, permissions: List<String>): Boolean {
            if (permissions.isEmpty()) return false
            return runCatching {
                context.startActivity(
                    Intent(context, PermissionRequestActivity::class.java)
                        .putExtra(EXTRA_PERMISSIONS, permissions.toTypedArray())
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                )
                true
            }.getOrDefault(false)
        }
    }
}
