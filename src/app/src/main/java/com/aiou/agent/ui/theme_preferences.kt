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
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_THEME_MODE, mode.storageValue)
            .apply()
        if (AppCompatDelegate.getDefaultNightMode() != mode.toNightMode()) {
            AppCompatDelegate.setDefaultNightMode(mode.toNightMode())
        }
    }
}
