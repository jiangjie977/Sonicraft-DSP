/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.jiangjie.Sonicraft.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp

private val ScShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp), // ScRadius.Chip
    small = RoundedCornerShape(14.dp), // ScRadius.Inset
    medium = RoundedCornerShape(20.dp), // ScRadius.Card
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

/**
 * 当前是否深色：供主题与系统栏外观共用同一口径（SonicraftTheme / MainActivity）。
 * 跟随系统时读系统深色模式；手动浅/深则只认 App 自身设置。
 */
@Composable
fun isSonicraftDark(mode: ThemeModeChoice): Boolean {
    val systemDark = isSystemInDarkTheme()
    return mode == ThemeModeChoice.DARK || (mode == ThemeModeChoice.SYSTEM && systemDark)
}

/**
 * Sonicraft 主题（9 配色 × 明暗）。
 *
 * 实现要点：
 * 1. `dark = mode==DARK || (mode==SYSTEM && isSystemInDarkTheme())`
 * 2. `palette = resolvePalette(choice, dark)`，写入 CurrentPalette.snapshot 供 ScColors 静态门面读取
 * 3. ScColors 的属性读 CurrentPalette.state.value（Compose State），读取处自动订阅、
 *    主题变化时**原地重组不销毁状态**（不用 key，否则 MainScreen 的 remember 会全部重置）
 * 4. CompositionLocalProvider 提供 LocalPalette，供后续新增控件用可组合方式读色
 *
 * 天花板：主题切换读取 ScColors 的控件会重组一次（低频操作可接受）；
 * 若做逐控件渐变动画需迁移到 LocalPalette。
 */
@Composable
fun SonicraftTheme(
    choice: ThemeChoice = ThemeChoice.DEFAULT,
    mode: ThemeModeChoice = ThemeModeChoice.SYSTEM,
    appearance: AppearanceState = AppearanceState(),
    content: @Composable () -> Unit,
) {
    val dark = isSonicraftDark(mode)
    val palette = resolvePalette(choice, dark)

    // 外观快照：背景层/毛玻璃在 SonicraftTheme 组装前即可读取
    CurrentAppearance.update(appearance)
    // 毛玻璃开启时卡片表面令牌转为半透明，透明度按背景亮度自动融合（AppearanceState 统一公式）；
    // 关闭毛玻璃时恢复不透明。Material3 colorScheme 的背景面仍用不透明 palette.page
    //（弹窗/输入框等系统表面不透明，避免文字透底），文字色统一走动态 surfacePalette 下文。
    val cardAlpha = appearance.glassCardAlpha(dark)
    // 凹面内嵌块（详情页读数框/方位盘/方式按钮/EQ 段块等）跟随玻璃：
    // 深色用 52% 半透明 + 7% 主色微染（避免大片实心 #273234 死灰）；
    // 浅色轻微通透（80%）保持干净；毛玻璃关闭时恢复不透明原样。
    val insetSurface = when {
        !appearance.glassEnabled -> palette.inset
        dark -> androidx.compose.ui.graphics.lerp(
            palette.inset, palette.primary, 0.07f,
        ).copy(alpha = 0.52f)
        else -> palette.inset.copy(alpha = 0.80f)
    }
    var surfacePalette = palette.copy(
        cardTop = palette.cardTop.copy(alpha = cardAlpha),
        cardBottom = palette.cardBottom.copy(alpha = cardAlpha),
        inset = insetSurface,
    )

    // 自定义照片模式：文字颜色动态适配实际背景/卡面亮度（不再固定沿用主题文字色）。
    // 浅色纸底用深字、深色底用浅字；副文字随卡面变暗/变亮向主文字色混合，保证可读性。
    if (appearance.bgMode == BgMode.PHOTO) {
        val canBlur = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
        val lightP = resolvePalette(choice, false)
        val darkP = resolvePalette(choice, true)
        val pageEff = appearance.effectivePageLuma(dark, canBlur)
        val cardEff = appearance.effectiveCardLuma(dark, canBlur)
        val lightSurface = pageEff >= 0.62f
        val main = if (lightSurface) lightP.textMain else darkP.textMain
        val subBase = if (lightSurface) lightP.textSub else darkP.textSub
        val mutedBase = if (lightSurface) lightP.textMuted else darkP.textMuted
        // 取页面与卡面中对文字最不利的一侧计算副文字混合量
        val worst = if (lightSurface) minOf(pageEff, cardEff) else maxOf(pageEff, cardEff)
        val mix = if (lightSurface) {
            ((0.95f - worst) / 0.35f).coerceIn(0f, 1f)
        } else {
            ((worst - 0.25f) / 0.30f).coerceIn(0f, 1f)
        }
        val sub = androidx.compose.ui.graphics.lerp(subBase, main, 0.65f * mix)
        val muted = androidx.compose.ui.graphics.lerp(mutedBase, main, 0.65f * mix)
        surfacePalette = surfacePalette.copy(
            textMain = main,
            textSub = sub,
            textMuted = muted,
        )
    }

    // 更新 State 门面（必须在组合阶段、content 之前；读 ScColors 的控件自动订阅并原地重组）
    CurrentPalette.update(surfacePalette)

    val colorScheme = if (dark) {
        darkColorScheme(
            primary = palette.primary,
            secondary = palette.primaryLight,
            tertiary = palette.primaryDark,
            surface = palette.page,
            background = palette.page,
            // 关键：Material 默认文字色/默认 TextStyle/ScKnob labelColor 等都读 colorScheme，
            // 必须用动态适配后的 surfacePalette，否则自定义照片/深色下会出现固定黑字看不清。
            onSurface = surfacePalette.textMain,
            onBackground = surfacePalette.textMain,
            surfaceVariant = palette.inset,
            onSurfaceVariant = surfacePalette.textSub,
            outline = palette.divider,
            error = palette.danger,
        )
    } else {
        lightColorScheme(
            primary = palette.primary,
            secondary = palette.primaryLight,
            tertiary = palette.primaryDark,
            // U3 补：清退 baseline 紫残留槽位（真机彩色槽位实验定位）
            secondaryContainer = palette.divider,
            surface = palette.page,
            background = palette.page,
            onSurface = surfacePalette.textMain,
            onBackground = surfacePalette.textMain,
            surfaceVariant = palette.inset,
            surfaceContainerHighest = palette.cardBottom,
            surfaceContainerHigh = palette.inset,
            surfaceContainer = palette.page,
            surfaceContainerLow = palette.page,
            onSurfaceVariant = surfacePalette.textSub,
            outline = palette.divider,
            outlineVariant = palette.inset,
            error = palette.danger,
        )
    }

    CompositionLocalProvider(LocalPalette provides surfacePalette) {
        MaterialTheme(
            colorScheme = colorScheme,
            shapes = ScShapes,
            content = content,
        )
    }
}
