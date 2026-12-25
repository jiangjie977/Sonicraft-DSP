/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.core.view.WindowCompat
import com.jiangjie.Sonicraft.ui.MainScreen
import com.jiangjie.Sonicraft.ui.PrivacyConsentScreen
import com.jiangjie.Sonicraft.ui.EffectCardPrefs
import com.jiangjie.Sonicraft.ui.theme.AppearanceManager
import com.jiangjie.Sonicraft.ui.theme.ScAppBackground
import com.jiangjie.Sonicraft.ui.theme.ScColors
import com.jiangjie.Sonicraft.ui.theme.SonicraftTheme
import com.jiangjie.Sonicraft.ui.theme.StatusBarBrightness
import com.jiangjie.Sonicraft.ui.theme.ThemeChoice
import com.jiangjie.Sonicraft.ui.theme.ThemeModeChoice
import com.jiangjie.Sonicraft.ui.theme.isSonicraftDark
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ThemeManager.attach(this)
        AppearanceManager.attach(this)
        EffectCardPrefs.attach(this)
        setContent {
            // 主题状态由独立单例持有（不能提前创建 MainViewModel——隐私同意前创建会触发自动建链）。
            // 设置页写同一份 prefs 键，ThemeManager 通过 SharedPreferences 监听即时同步。
            val choice by ThemeManager.choice.collectAsStateWithLifecycle()
            val mode by ThemeManager.mode.collectAsStateWithLifecycle()
            val appearance by AppearanceManager.state.collectAsStateWithLifecycle()
            // 系统栏图标深浅：状态栏按背后实际背景亮度（由 ScAppBackground 采样照片顶部），
            // 导航栏沿用 App 明暗。enableEdgeToEdge 下状态栏透明透出照片，
            // 只按主题明暗设色会让「浅色主题 + 暗照片」的深色图标消失在深色照片上。
            val dark = isSonicraftDark(mode)
            val statusLightIcons by StatusBarBrightness.lightIcons
            SideEffect {
                val controller = WindowCompat.getInsetsController(
                    this@MainActivity.window, this@MainActivity.window.decorView,
                )
                controller.isAppearanceLightStatusBars = statusLightIcons
                controller.isAppearanceLightNavigationBars = !dark
            }
            SonicraftTheme(choice = choice, mode = mode, appearance = appearance) {
                // 全局背景层（纯色/内置淡纹理/自定义照片 + 主题遮罩 + 可选背景模糊）
                ScAppBackground(
                    appearance = appearance,
                    dark = dark,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = Color.Transparent,
                        // 根 Surface 透明后必须显式给 contentColor：否则未指定颜色的
                        // Material Text（如首页「音效」小节标题）退回默认黑色，
                        // 在深色主题/自定义照片背景上变成不可读黑字。
                        contentColor = ScColors.TextMain,
                    ) {
                        // 合规门控：未同意隐私政策前**不进入 MainScreen**。
                        // MainScreen 一旦组合就会创建 MainViewModel → autoStartCaptureIfNeeded()
                        // → 检查/申请录音权限并建链。挡在这一层才能保证「同意前零动作」。
                        // 用 remember（**非** saveable）：用户点「撤回同意」后调用 Activity.recreate()，
                        // 重建时重新读 prefs 得到 false，才能回到隐私页。saveable 会把 true 恢复回来。
                        var accepted by remember { mutableStateOf(hasAcceptedPrivacy()) }
                        if (accepted) {
                            MainScreen()
                        } else {
                            PrivacyConsentScreen(
                                onAgree = {
                                    getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                                        .edit()
                                        .putBoolean(KEY_PRIVACY_ACCEPTED, true)
                                        .putInt(KEY_PRIVACY_VERSION, CURRENT_PRIVACY_VERSION)
                                        .apply()
                                    accepted = true
                                },
                                // 不同意直接退出：不留后台进程、不残留任何状态
                                onDecline = { finishAffinity() },
                            )
                        }
                    }
                }
            }
        }
    }

    /**
     * 是否已同意**当前版本**的隐私条款。
     *
     * 为什么不能只看布尔值：《个保法》第 14 条要求条款有实质变更时**重新征得同意**。
     * 只存 `privacy_accepted=true` 的话，条款改了老用户也不会被重新询问。
     * 这里比较版本号，`CURRENT_PRIVACY_VERSION` 递增时老用户会自动重新看到同意页。
     *
     * 兼容迁移：历史版本只存了布尔值（无版本号）→ 视为已同意当前版本，避免升级时打扰。
     */
    private fun hasAcceptedPrivacy(): Boolean {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val version = prefs.getInt(KEY_PRIVACY_VERSION, 0)
        if (version >= CURRENT_PRIVACY_VERSION) return true
        if (version == 0 && prefs.getBoolean(KEY_PRIVACY_ACCEPTED, false)) {
            prefs.edit().putInt(KEY_PRIVACY_VERSION, CURRENT_PRIVACY_VERSION).apply()
            return true
        }
        return false
    }

    private companion object {
        /** 与 MainViewModel.PREFS_NAME 保持一致 */
        const val PREFS_NAME = "sonicraft_settings"
        const val KEY_PRIVACY_ACCEPTED = "privacy_accepted"
        const val KEY_PRIVACY_VERSION = "privacy_accepted_version"

        /**
         * 隐私政策版本号。**条款有实质变更时 +1**（新增权限、新增数据处理方式等），
         * 老用户会被重新弹一次同意页。
         */
        const val CURRENT_PRIVACY_VERSION = 2
    }
}
