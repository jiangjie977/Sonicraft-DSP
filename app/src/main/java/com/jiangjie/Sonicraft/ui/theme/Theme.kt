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
    content: @Composable () -> Unit,
) {
    val dark = isSonicraftDark(mode)
    val palette = resolvePalette(choice, dark)

    // 更新 State 门面（必须在组合阶段、content 之前；读 ScColors 的控件自动订阅并原地重组）
    CurrentPalette.update(palette)

    val colorScheme = if (dark) {
        darkColorScheme(
            primary = palette.primary,
            secondary = palette.primaryLight,
            tertiary = palette.primaryDark,
            surface = palette.page,
            background = palette.page,
            onSurface = palette.textMain,
            onBackground = palette.textMain,
            surfaceVariant = palette.inset,
            onSurfaceVariant = palette.textSub,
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
            onSurface = palette.textMain,
            onBackground = palette.textMain,
            surfaceVariant = palette.inset,
            surfaceContainerHighest = palette.cardBottom,
            surfaceContainerHigh = palette.inset,
            surfaceContainer = palette.page,
            surfaceContainerLow = palette.page,
            onSurfaceVariant = palette.textSub,
            outline = palette.divider,
            outlineVariant = palette.inset,
            error = palette.danger,
        )
    }

    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            shapes = ScShapes,
            content = content,
        )
    }
}
