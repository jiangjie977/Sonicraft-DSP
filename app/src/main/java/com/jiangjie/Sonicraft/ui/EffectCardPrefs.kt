/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft.ui

import android.content.Context
import android.content.SharedPreferences
import com.jiangjie.Sonicraft.R
import com.jiangjie.Sonicraft.ui.components.ScEffectIconKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 音效库效果卡的标识与展示元数据（固定 8 张，顺序 / 隐藏由用户偏好决定）。
 * 顺序与隐藏是全局 UI 偏好，不随逐设备快照变化。
 */
enum class EffectCardId(
    val key: String,
    val titleRes: Int,
    val subtitleRes: Int,
    val icon: ScEffectIconKind,
) {
    COMPRESSOR("compressor", R.string.effect_compressor, R.string.home_card_compressor_sub, ScEffectIconKind.BURST),
    LIMITER("limiter", R.string.effect_limiter, R.string.home_card_limiter_sub, ScEffectIconKind.LIMITER),
    REVERB("reverb", R.string.effect_reverb, R.string.home_card_reverb_sub, ScEffectIconKind.RINGS),
    WIDTH("width", R.string.effect_width, R.string.home_card_width_sub, ScEffectIconKind.PULSE),
    LOWFREQ("lowfreq", R.string.effect_lowfreq, R.string.home_card_lowfreq_sub, ScEffectIconKind.BASS),
    EQ("eq", R.string.effect_eq, R.string.home_card_eq_sub, ScEffectIconKind.EQ),
    SURROUND("surround", R.string.effect_surround, R.string.home_card_surround_sub, ScEffectIconKind.WAVE),
    RACK("rack", R.string.effect_rack, R.string.home_card_rack_sub, ScEffectIconKind.RACK),
    VOCAL("vocal", R.string.effect_vocal, R.string.home_card_vocal_sub, ScEffectIconKind.VOICE),
}

/** 音效卡顺序 + 隐藏集合（全局 UI 偏好） */
data class EffectCardConfig(
    val order: List<EffectCardId> = EffectCardId.entries.toList(),
    val hidden: Set<EffectCardId> = emptySet(),
)

/**
 * 音效卡排序 / 隐藏偏好的持久化单例（与 AppearanceManager 同构，存同一份 prefs 文件）。
 * 键：ui_effect_card_order（顺序，逗号分隔 id key）/ ui_effect_card_hidden（隐藏集合）。
 */
object EffectCardPrefs {
    private const val PREFS_NAME = "sonicraft_settings"
    private const val KEY_ORDER = "ui_effect_card_order"
    private const val KEY_HIDDEN = "ui_effect_card_hidden"

    private val _state = MutableStateFlow(EffectCardConfig())
    val state: StateFlow<EffectCardConfig> = _state.asStateFlow()

    private var prefs: SharedPreferences? = null
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
        if (key == KEY_ORDER || key == KEY_HIDDEN) _state.value = read(sp)
    }

    /** 在 Activity.onCreate 尽早调用；重复调用幂等 */
    fun attach(context: Context) {
        if (prefs != null) return
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sp
        _state.value = read(sp)
        sp.registerOnSharedPreferenceChangeListener(listener)
    }

    private fun read(sp: SharedPreferences): EffectCardConfig {
        val savedOrder = sp.getString(KEY_ORDER, null)
            ?.split(',')
            ?.mapNotNull { key -> EffectCardId.entries.firstOrNull { it.key == key } }
            ?.distinct()
            ?: emptyList()
        // 现存顺序在前，缺失的（新版本新增的卡片）按默认顺序补到末尾，保证不丢卡
        val order = (savedOrder + EffectCardId.entries.filter { it !in savedOrder }).distinct()
        val hidden = sp.getString(KEY_HIDDEN, null)
            ?.split(',')
            ?.mapNotNull { key -> EffectCardId.entries.firstOrNull { it.key == key } }
            ?.toSet()
            ?: emptySet()
        return EffectCardConfig(order = order, hidden = hidden)
    }

    fun setOrder(order: List<EffectCardId>) {
        val sanitized = (order.distinct() + EffectCardId.entries.filter { it !in order }).distinct()
        _state.value = _state.value.copy(order = sanitized)
        prefs?.edit()?.putString(KEY_ORDER, sanitized.joinToString(",") { it.key })?.apply()
    }

    fun setHidden(hidden: Set<EffectCardId>) {
        _state.value = _state.value.copy(hidden = hidden)
        prefs?.edit()?.putString(KEY_HIDDEN, hidden.joinToString(",") { it.key })?.apply()
    }

    fun reset() {
        _state.value = EffectCardConfig()
        prefs?.edit()?.remove(KEY_ORDER)?.remove(KEY_HIDDEN)?.apply()
    }
}
