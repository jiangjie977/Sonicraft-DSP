/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * 主题状态单例：Activity 与 MainViewModel 共用同一真相源。
 *
 * 为什么不放在 MainViewModel：隐私同意页在 MainScreen 之前显示，若提前创建 MainViewModel
 * 会触发其 init 的自动建链（违反「同意前零动作」）。主题切换必须在隐私页也生效，
 * 因此主题状态独立于 ViewModel，用 prefs 持久化 + SharedPreferences.OnSharedPreferenceChangeListener
 * 让设置页（写 prefs）与 Activity（读状态）即时同步。
 */
package com.jiangjie.Sonicraft

import android.content.Context
import android.content.SharedPreferences
import com.jiangjie.Sonicraft.ui.theme.ThemeChoice
import com.jiangjie.Sonicraft.ui.theme.ThemeModeChoice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object ThemeManager {
    private const val KEY_CHOICE = "theme_choice"
    private const val KEY_MODE = "theme_mode"

    private val _choice = MutableStateFlow(ThemeChoice.DEFAULT)
    val choice: StateFlow<ThemeChoice> = _choice.asStateFlow()

    private val _mode = MutableStateFlow(ThemeModeChoice.SYSTEM)
    val mode: StateFlow<ThemeModeChoice> = _mode.asStateFlow()

    private var prefs: SharedPreferences? = null
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
        when (key) {
            KEY_CHOICE -> _choice.value = ThemeChoice.fromIndex(sp.getInt(KEY_CHOICE, 0))
            KEY_MODE -> _mode.value = ThemeModeChoice.fromIndex(sp.getInt(KEY_MODE, 0))
        }
    }

    /** 在 Activity.onCreate 尽早调用；重复调用幂等 */
    fun attach(context: Context) {
        if (prefs != null) return
        val sp = context.applicationContext.getSharedPreferences(
            "sonicraft_settings", Context.MODE_PRIVATE,
        )
        prefs = sp
        _choice.value = ThemeChoice.fromIndex(sp.getInt(KEY_CHOICE, ThemeChoice.DEFAULT.index))
        _mode.value = ThemeModeChoice.fromIndex(sp.getInt(KEY_MODE, ThemeModeChoice.SYSTEM.index))
        sp.registerOnSharedPreferenceChangeListener(listener)
    }

    fun setChoice(choice: ThemeChoice) {
        prefs?.edit()?.putInt(KEY_CHOICE, choice.index)?.apply()
        _choice.value = choice
    }

    fun setMode(mode: ThemeModeChoice) {
        prefs?.edit()?.putInt(KEY_MODE, mode.index)?.apply()
        _mode.value = mode
    }
}
