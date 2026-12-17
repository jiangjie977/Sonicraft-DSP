/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Sonicraft UI 设计令牌（U1 批次立项落地）。
 * 唯一来源：docs/ui/UI_DESIGN_PREVIEW.html 设计稿规范（含 ⑥ 星云 AIOS 贴合规范）。
 * 规则：UI 端一律引用本文件令牌，禁止在组件里散写 Color(0x…) 字面量。
 */

/**
 * 语义色门面：所有属性读当前生效调色板（见 CurrentPalette）。
 *
 * 2026-12-16 多配色改造：名称与调用方式保持不变（500+ 处引用零改动），
 * 值改为随主题动态解析；SonicraftTheme 切主题时以 key(palette) 强制重组，
 * 因此这些 val 虽非 @Composable，仍能在重组后取到新色。
 */
object ScColors {
    val Primary get() = CurrentPalette.snapshot.primary
    val PrimaryLight get() = CurrentPalette.snapshot.primaryLight
    val PrimaryDark get() = CurrentPalette.snapshot.primaryDark
    val Page get() = CurrentPalette.snapshot.page
    val CardTop get() = CurrentPalette.snapshot.cardTop
    val CardBottom get() = CurrentPalette.snapshot.cardBottom
    val Inset get() = CurrentPalette.snapshot.inset
    val Divider get() = CurrentPalette.snapshot.divider
    val TextMain get() = CurrentPalette.snapshot.textMain
    val TextSub get() = CurrentPalette.snapshot.textSub
    val Ok get() = CurrentPalette.snapshot.ok
    val Warn get() = CurrentPalette.snapshot.warn
    val Danger get() = CurrentPalette.snapshot.danger
    val Star get() = CurrentPalette.snapshot.star
    val DangerStrong get() = CurrentPalette.snapshot.dangerStrong
    val TextMuted get() = CurrentPalette.snapshot.textMuted
    val KnobTeal get() = CurrentPalette.snapshot.knobTeal
    val GlowGreen get() = CurrentPalette.snapshot.glowGreen
    // AI 层固定色：不随配色/明暗变化（设计规范⑥双强调分工）
    val NebPurple get() = CurrentPalette.snapshot.nebPurple
    val NebCore get() = CurrentPalette.snapshot.nebCore
    val NebBlue get() = CurrentPalette.snapshot.nebBlue
    val NebShadow get() = CurrentPalette.snapshot.nebShadow
}

/** HL-1 内容卡面：面→底 180° 极缓渐变（随主题重组重新构造） */
val ScCardBrush: Brush get() = Brush.verticalGradient(listOf(ScColors.CardTop, ScColors.CardBottom))

/** 星云渐变（135°，AI 层专用，固定不随配色变） */
val ScStarBrush: Brush get() = Brush.linearGradient(
    listOf(ScColors.NebPurple, ScColors.NebCore, ScColors.NebBlue),
)

/** 主按钮/激活胶囊渐变（随当前配色 135°） */
val ScPrimaryBrush: Brush get() = Brush.linearGradient(listOf(ScColors.PrimaryLight, ScColors.Primary))

/** 顶部 1px 白高光（浅色用白、深色用极低透明度，随明暗切换） */
val ScHighlightBorder: Color get() = if (CurrentPalette.snapshot.page.red < 0.3f)
    Color(0x10FFFFFF) else Color(0xE6FFFFFF)

object ScRadius {
    val Card = 20.dp // HL-1 内容卡
    val Float = 18.dp // HL-3 浮层
    val Inset = 14.dp // HL-2 凹面块
    val Chip = 10.dp // 图标位/小圆角
}

object ScElevation {
    val L1: Dp = 2.dp // 内容卡基线（星云 AIOS：同层只保留 L1，阴影克制）
    val L2: Dp = 6.dp // 激活态抬升
    val L3: Dp = 12.dp // 浮层（Tab 栏/播放条）
}

/** 星云 AIOS 动效气质：先快后慢（设计稿规范 ⑥）。 */
val ScMotionEasing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

/**
 * 扩展调色板：原散落在 8 个 UI 文件里的重复硬编码色（各 >=2 处），
 * 值严格不变、只统一命名，便于集中调整。**一次性装饰色不走这里**（就近保留并注明用途）。
 */
object ScPalette {
    val SurfaceAlt = Color(0xFFF2F4F7)
    val Line = Color(0xFFE4EBED)
    val LineAlt = Color(0xFFDFE5E8)
    val TextFaint = Color(0xFF8A8A8A)
    val Gray = Color(0xFFB0B0B0)
    val Slate = Color(0xFF566276)
    val SlateBlue = Color(0xFF3B6A8A)
    val Blue = Color(0xFF42A5F5)
    val Teal = Color(0xFF26A69A)
    val Green = Color(0xFF3BA55C)
    val Amber = Color(0xFFFFC94D)
    val Gold = Color(0xFFE0A12F)
    val Brown = Color(0xFF8A6D3B)
    val Coral = Color(0xFFFF5A4D)
    val Red = Color(0xFFD9483B)
    val RedDeep = Color(0xFFC0392B)
    val RedSoft = Color(0xFFFDECEA)
    val Violet = Color(0xFF6B4A8A)
    val Purple = Color(0xFFAB47BC)
    val Scrim = Color(0x1A000000)
    val White85 = Color(0xD8FFFFFF)
}

/** 错误态语义色：Material 默认红与 Material3 error 红，集中在状态标签/错误提示。 */
object ScStatus {
    val Error = Color(0xFFB00020)
    val ErrorStrong = Color(0xFFB3261E)
}
