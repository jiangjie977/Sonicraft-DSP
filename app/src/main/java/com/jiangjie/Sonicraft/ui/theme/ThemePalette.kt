/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * 多配色主题调色板（9 套 × 明暗）。
 *
 * 配色取自 WEcho 项目 lib/models/app_theme.dart 的 AppTheme（已在本机长期验证），
 * DSP 侧只借用「色相」，中性面/文字/语义色仍用本项目 DesignTokens 的青调轻拟物规范，
 * 保持与 EQ 面板定稿同源，不引入 WEcho 的 surface 色值。
 *
 * 天花板：9 套为固定枚举，新增需同时补 ThemeChoice / 中英文案 / 本表；
 * 若配色数量继续增长，应改为从 resources 的 typed array 读取，而不是继续堆代码常量。
 */
package com.jiangjie.Sonicraft.ui.theme

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/** 9 套配色（与 WEcho AppTheme 一一对应），索引即 prefs 存储值 */
enum class ThemeChoice(val index: Int, val labelZh: String, val labelEn: String) {
    DEFAULT(0, "默认蓝", "Default Blue"),
    GREEN(1, "清新绿", "Fresh Green"),
    AMBER(2, "琥珀金", "Amber Gold"),
    ROSE(3, "玫瑰红", "Rose Red"),
    NIGHT(4, "暗夜黑", "Night Black"),
    CORAL(5, "珊瑚洋红", "Coral Magenta"),
    LAVENDER(6, "薰衣草紫", "Lavender Purple"),
    TEAL(7, "松石绿", "Turquoise"),
    TERRACOTTA(8, "落日橘", "Sunset Orange");

    companion object {
        fun fromIndex(i: Int): ThemeChoice = entries.find { it.index == i } ?: DEFAULT
    }
}

/** 主题模式：跟随系统 / 强制浅色 / 强制深色 */
enum class ThemeModeChoice(val index: Int, val labelZh: String, val labelEn: String) {
    SYSTEM(0, "跟随系统", "System"),
    LIGHT(1, "浅色", "Light"),
    DARK(2, "深色", "Dark");

    companion object {
        fun fromIndex(i: Int): ThemeModeChoice = entries.find { it.index == i } ?: SYSTEM
    }
}

/**
 * 一套完整调色板：品牌色随 [ThemeChoice] 变，中性面/文字/语义色随明暗变。
 * 字段与 DesignTokens.ScColors 一一对应，便于平滑迁移。
 */
data class ThemePalette(
    // 品牌色（随配色）
    val primary: Color,
    val primaryLight: Color,
    val primaryDark: Color,
    val knobTeal: Color,
    // 中性面（随明暗，9 套共用）
    val page: Color,
    val cardTop: Color,
    val cardBottom: Color,
    val inset: Color,
    val divider: Color,
    // 文字（随明暗）
    val textMain: Color,
    val textSub: Color,
    val textMuted: Color,
    // 语义（随明暗）
    val ok: Color,
    val warn: Color,
    val danger: Color,
    val dangerStrong: Color,
    val star: Color,
    val glowGreen: Color,
    // 胶囊底色（随明暗；Teal 系随配色 accent 派生，避免深色下浅底亮字突兀）
    val pillTealBg: Color,
    val pillWarnBg: Color,
    val pillGoodBg: Color,
    val pillNeutralBg: Color,
    val pillDangerBg: Color,
    // 星云 AI 层（固定，不随配色/明暗，设计规范⑥双强调分工）
    val nebPurple: Color = Color(0xFF8A7EFF),
    val nebCore: Color = Color(0xFF736FFA),
    val nebBlue: Color = Color(0xFF4797FE),
    val nebShadow: Color = Color(0x52736FFA),
)

/** 品牌 accent 三色 + 旋钮色：来自 WEcho AppTheme 的 primary 族 */
private data class Accent(val base: Color, val light: Color, val dark: Color, val knob: Color)

/**
 * 浅色 accent 三色 + 旋钮色：base 承担按钮/胶囊文字前景，
 * 统一保证在最暗灰白蒙面 #EAEFF1 上对比度 ≥4.5:1（WCAG AA），
 * light/dark/knob 保留原渐变层次不动。
 */
private val ACCENTS_LIGHT = mapOf(
    ThemeChoice.DEFAULT to Accent(Color(0xFF3368BF), Color(0xFF79ACFF), Color(0xFF2C5FC4), Color(0xFF5E9BFF)),
    ThemeChoice.GREEN to Accent(Color(0xFF006D2F), Color(0xFF3D9E63), Color(0xFF004B20), Color(0xFF2E9E5B)),
    ThemeChoice.AMBER to Accent(Color(0xFF856514), Color(0xFFF2C454), Color(0xFF9E7610), Color(0xFFE8B84B)),
    ThemeChoice.ROSE to Accent(Color(0xFFB61E40), Color(0xFFE05A78), Color(0xFF8A152F), Color(0xFFD9506F)),
    ThemeChoice.NIGHT to Accent(Color(0xFF2B2B2F), Color(0xFF55555B), Color(0xFF101012), Color(0xFF4A4A50)),
    ThemeChoice.CORAL to Accent(Color(0xFFC13162), Color(0xFFF0709C), Color(0xFFA82454), Color(0xFFE85B8C)),
    ThemeChoice.LAVENDER to Accent(Color(0xFF6750A4), Color(0xFF9B83D4), Color(0xFF4A3A7A), Color(0xFF8B74C8)),
    ThemeChoice.TEAL to Accent(Color(0xFF006A6A), Color(0xFF2E9A9A), Color(0xFF004848), Color(0xFF168A8A)),
    ThemeChoice.TERRACOTTA to Accent(Color(0xFF8C4A2F), Color(0xFFBC7D5A), Color(0xFF66331E), Color(0xFFA05B3D)),
)

/** 深色 accent：WEcho 各主题 _xxxDark() 的 primary（浅一档、暗底上发亮） */
private val ACCENTS_DARK = mapOf(
    ThemeChoice.DEFAULT to Accent(Color(0xFF82B1FF), Color(0xFFB4D0FF), Color(0xFF5B8AD8), Color(0xFF82B1FF)),
    ThemeChoice.GREEN to Accent(Color(0xFF7ADB8F), Color(0xFFA8EDB7), Color(0xFF4FA867), Color(0xFF7ADB8F)),
    ThemeChoice.AMBER to Accent(Color(0xFFFFB869), Color(0xFFFFD9A4), Color(0xFFC98E42), Color(0xFFFFB869)),
    ThemeChoice.ROSE to Accent(Color(0xFFFF7A95), Color(0xFFFFAEBD), Color(0xFFD45470), Color(0xFFFF7A95)),
    ThemeChoice.NIGHT to Accent(Color(0xFFE8E8EC), Color(0xFFFFFFFF), Color(0xFFA8A8AE), Color(0xFFD8D8DE)),
    ThemeChoice.CORAL to Accent(Color(0xFFFFB1C4), Color(0xFFFFD4E0), Color(0xFFD686A1), Color(0xFFFFB1C4)),
    ThemeChoice.LAVENDER to Accent(Color(0xFFD0BCFF), Color(0xFFE6DAFF), Color(0xFFA68FDB), Color(0xFFD0BCFF)),
    ThemeChoice.TEAL to Accent(Color(0xFF4ED3D3), Color(0xFF86E9E9), Color(0xFF2FA3A3), Color(0xFF4ED3D3)),
    ThemeChoice.TERRACOTTA to Accent(Color(0xFFFFB596), Color(0xFFFFD3BF), Color(0xFFD18C6B), Color(0xFFFFB596)),
)

/**
 * 浅色中性面：次要文字/语义前景按灰白蒙面 #EAEFF1 上 ≥4.5:1 加深，
 * 解决浅色下胶囊/凹面块/按钮的灰白底让字发糊的问题；星标保留原亮金色。
 */
private val NEUTRAL_LIGHT = ThemePalette(
    primary = Color.Transparent, primaryLight = Color.Transparent,
    primaryDark = Color.Transparent, knobTeal = Color.Transparent,
    page = Color(0xFFF4F7F8), cardTop = Color(0xFFFFFFFF), cardBottom = Color(0xFFFAFCFC),
    inset = Color(0xFFEDF1F3), divider = Color(0xFFE4E9EC),
    textMain = Color(0xFF1A2B2B), textSub = Color(0xFF606D70), textMuted = Color(0xFF5E6C75),
    ok = Color(0xFF237845), warn = Color(0xFF866423), danger = Color(0xFFB44542),
    dangerStrong = Color(0xFFBE3C40), star = Color(0xFFE0A63A), glowGreen = Color(0xFF4DFFC8),
    pillTealBg = Color(0xFFE2F0F0), pillWarnBg = Color(0xFFFDF3DE),
    pillGoodBg = Color(0xFFE4F4EA), pillNeutralBg = Color(0xFFEAEFF1),
    pillDangerBg = Color(0xFFFCE7E7),
)

/** 深色中性面：轻拟物黑金，文字对比度 ≥4.5:1 */
private val NEUTRAL_DARK = ThemePalette(
    primary = Color.Transparent, primaryLight = Color.Transparent,
    primaryDark = Color.Transparent, knobTeal = Color.Transparent,
    page = Color(0xFF121819), cardTop = Color(0xFF1E2628), cardBottom = Color(0xFF1A2224),
    inset = Color(0xFF273234), divider = Color(0xFF334042),
    textMain = Color(0xFFE6F0F0), textSub = Color(0xFF9FB0B3), textMuted = Color(0xFF8FA3B2),
    ok = Color(0xFF5FC98A), warn = Color(0xFFF0C463), danger = Color(0xFFF0736F),
    dangerStrong = Color(0xFFFF8A80), star = Color(0xFFF0C463), glowGreen = Color(0xFF6EFFD6),
    pillTealBg = Color(0xFF1E3335), pillWarnBg = Color(0xFF3A3020),
    pillGoodBg = Color(0xFF1C3A2A), pillNeutralBg = Color(0xFF273234),
    pillDangerBg = Color(0xFF3A2323),
)

fun resolvePalette(choice: ThemeChoice, dark: Boolean): ThemePalette {
    val neutral = if (dark) NEUTRAL_DARK else NEUTRAL_LIGHT
    val a = if (dark) ACCENTS_DARK.getValue(choice) else ACCENTS_LIGHT.getValue(choice)
    return neutral.copy(
        primary = a.base, primaryLight = a.light, primaryDark = a.dark, knobTeal = a.knob,
        // 深色胶囊底：用 accent 与中性底 lerp 18%，让胶囊带当前配色色相，不再是固定浅青
        pillTealBg = if (dark) lerp(neutral.inset, a.base, 0.18f) else neutral.pillTealBg,
    )
}

/** CompositionLocal：默认青绿浅色（theme 初始化前的安全 fallback） */
val LocalPalette = compositionLocalOf { resolvePalette(ThemeChoice.DEFAULT, dark = false) }

/**
 * 当前生效调色板的全局快照（Compose State）。
 *
 * 为什么需要它：UI 层有 500+ 处 `ScColors.X` 静态引用，逐处改成 `LocalPalette.current.x`
 * 风险与工作量都过大。这里让 ScColors 的属性读本 State 的 `.value`：
 * - 在 Composable 中读取 → 自动订阅，主题变化时**原地重组**（不销毁屏幕状态）
 * - 在非 Composable 中读取 → 只取值不订阅，行为与旧静态 val 一致
 *
 * 为什么用 mutableStateOf 而非 @Volatile 普通变量：后者只能靠 key() 强制整树重组，
 * 会销毁 MainScreen 内所有 remember 状态（Tab 选择、详情页开合），是严重回归。
 *
 * 天花板：主题切换是低频主线程操作，State 写在主线程即可；不要把它用于实时音频线程。
 * 升级路径：若将来做「逐控件渐变动画」，再逐步把高频控件迁到 LocalPalette.current。
 */
object CurrentPalette {
    val state = mutableStateOf(resolvePalette(ThemeChoice.DEFAULT, dark = false))
    val snapshot: ThemePalette get() = state.value
    fun update(palette: ThemePalette) { state.value = palette }
}
