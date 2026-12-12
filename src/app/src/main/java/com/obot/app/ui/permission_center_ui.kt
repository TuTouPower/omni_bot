package com.obot.app.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.obot.app.R
import com.obot.app.api.AndroidPermissionGrantProbe
import com.obot.app.api.OptionalPermissionSpec
import com.obot.app.api.PermissionAuthType
import com.obot.app.api.PermissionGrantProbe
import com.obot.app.api.PermissionRegistry

/**
 * 权限中心行构建器（t0187）：设置页「权限与能力」分区与极简面板权限卡共用同一条目源
 * （[PermissionRegistry]）、同一授予判定与同一授权拉起，不维护第二份权限逻辑。
 */
internal object PermissionCenterUi {

    const val ID_FILES_ALL = "files_all"
    const val TAG_ROW_PREFIX = "perm_row_"
    const val TAG_ACTION_PREFIX = "perm_action_"

    /**
     * 授予判定与 API 同源（t0188）：全部条目走注册表同一谓词 + 同一探针实现
     * （[AndroidPermissionGrantProbe]），UI 不再自备特殊条目分支；
     * 通知使用权以服务连接态为准，与通知列表门禁一致。
     */
    fun isGranted(
        context: Context,
        spec: OptionalPermissionSpec,
        probe: PermissionGrantProbe = AndroidPermissionGrantProbe(context),
    ): Boolean = PermissionRegistry.isGranted(spec) { probe.isPermissionGranted(it) }

    fun statuses(
        context: Context,
        probe: PermissionGrantProbe = AndroidPermissionGrantProbe(context),
    ): List<Pair<OptionalPermissionSpec, Boolean>> =
        PermissionRegistry.specs().map { spec -> spec to isGranted(context, spec, probe) }

    fun grantedCount(
        context: Context,
        probe: PermissionGrantProbe = AndroidPermissionGrantProbe(context),
    ): Pair<Int, Int> {
        val all = statuses(context, probe)
        return all.count { it.second } to all.size
    }

    /** 返回（已授予数， 总数），与行内判定同一次探针结果，保证汇总与逐行一致。 */
    fun buildRows(
        context: Context,
        group: LinearLayout,
        probe: PermissionGrantProbe = AndroidPermissionGrantProbe(context),
    ): Pair<Int, Int> {
        group.removeAllViews()
        val all = statuses(context, probe)
        all.forEachIndexed { index, (spec, granted) ->
            group.addView(buildRow(context, spec, granted))
            if (index < all.lastIndex) {
                group.addView(View(context).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dp(context, 1),
                    ).apply { marginStart = dp(context, 15) }
                    setBackgroundColor(ContextCompat.getColor(context, R.color.app_divider))
                })
            }
        }
        return all.count { it.second } to all.size
    }

    private fun buildRow(
        context: Context,
        spec: OptionalPermissionSpec,
        granted: Boolean,
    ): LinearLayout {
        val row = LinearLayout(context).apply {
            tag = TAG_ROW_PREFIX + spec.id
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(context, 52)
            setPadding(dp(context, 15), dp(context, 10), dp(context, 12), dp(context, 10))
        }
        val labels = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        labels.addView(
            TextView(context).apply {
                text = spec.title
                textSize = 14.5f
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            }
        )
        labels.addView(
            TextView(context).apply {
                text = if (granted) "已授予" else "未授予 · ${authLabel(spec)}"
                textSize = 11.5f
                setTextColor(
                    ContextCompat.getColor(
                        context,
                        if (granted) R.color.esp_online_fg else R.color.text_muted,
                    )
                )
            }
        )
        row.addView(labels)
        if (granted) {
            row.addView(
                TextView(context).apply {
                    tag = TAG_ACTION_PREFIX + spec.id
                    text = "已授予"
                    textSize = 12.5f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    setTextColor(ContextCompat.getColor(context, R.color.brand_primary))
                    setPadding(dp(context, 12), dp(context, 6), dp(context, 2), dp(context, 6))
                }
            )
        } else {
            row.addView(
                TextView(context).apply {
                    tag = TAG_ACTION_PREFIX + spec.id
                    text = "去授权"
                    textSize = 12.5f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    setTextColor(ContextCompat.getColor(context, R.color.brand_primary))
                    setPadding(dp(context, 12), dp(context, 10), dp(context, 4), dp(context, 10))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { launchAuth(context, spec) }
                }
            )
        }
        return row
    }

    private fun authLabel(spec: OptionalPermissionSpec): String = when (spec.authType) {
        PermissionAuthType.RUNTIME_DIALOG -> "系统弹窗授权"
        PermissionAuthType.SPECIAL_SETTINGS -> "系统设置页授权"
        PermissionAuthType.APP_SETTINGS -> "应用设置页授权"
    }

    /** 与 API 侧同一拉起分流：运行时弹窗走透明承载页，特殊设置跳系统页。 */
    fun launchAuth(context: Context, spec: OptionalPermissionSpec): Boolean = when (spec.authType) {
        PermissionAuthType.RUNTIME_DIALOG ->
            PermissionRequestActivity.request(
                context,
                PermissionRegistry.launchPermissions(spec, android.os.Build.VERSION.SDK_INT),
            )

        PermissionAuthType.SPECIAL_SETTINGS -> runCatching {
            val intent = Intent(spec.authTarget)
            if (spec.id == ID_FILES_ALL) {
                intent.data = Uri.fromParts("package", context.packageName, null)
            }
            if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrDefault(false)

        PermissionAuthType.APP_SETTINGS -> runCatching {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.fromParts("package", context.packageName, null))
            if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}
