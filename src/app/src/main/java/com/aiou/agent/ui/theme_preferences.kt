package com.aiou.agent.ui

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate

internal enum class ThemeMode(val storageValue: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    fun toNightMode(): Int = when (this) {
        SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
        DARK -> AppCompatDelegate.MODE_NIGHT_YES
    }

    companion object {
        fun fromStorage(raw: String?): ThemeMode =
            entries.firstOrNull { it.storageValue == raw } ?: SYSTEM
    }
}

internal object ThemePreferences {
    private const val PREFS_NAME = "omni_ui_prefs"
    private const val KEY_THEME_MODE = "theme_mode"

    /** 主题读-改-写临界区：本机 UI 保存与开放 API PATCH 共用，旧值在锁内取得。 */
    private val lock = Any()

    fun load(context: Context): ThemeMode {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_THEME_MODE, ThemeMode.SYSTEM.storageValue)
        return ThemeMode.fromStorage(raw)
    }

    fun applySaved(context: Context): ThemeMode {
        val mode = load(context)
        if (AppCompatDelegate.getDefaultNightMode() != mode.toNightMode()) {
            AppCompatDelegate.setDefaultNightMode(mode.toNightMode())
        }
        return mode
    }

    fun saveAndApply(context: Context, mode: ThemeMode) {
        synchronized(lock) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_THEME_MODE, mode.storageValue)
                .apply()
            if (AppCompatDelegate.getDefaultNightMode() != mode.toNightMode()) {
                AppCompatDelegate.setDefaultNightMode(mode.toNightMode())
            }
        }
    }

    /** 锁内读旧值并写入新值，返回真实旧值（t0158：杜绝锁外快照审计竞态）。 */
    fun replaceAndApply(context: Context, mode: ThemeMode): ThemeMode =
        synchronized(lock) {
            val previous = load(context)
            saveAndApply(context, mode)
            previous
        }
}
