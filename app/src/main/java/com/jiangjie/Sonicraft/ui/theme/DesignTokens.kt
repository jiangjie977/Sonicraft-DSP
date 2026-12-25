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
    /**
     * 凹面/灰白蒙面（ScColors.Inset）上的固定对比文字色。
     * 照片模式下全局 textMain/textSub 会随背景明暗切换，浅色主题 + 暗照片会把文字切成白色，
     * 而 Inset 仍是浅灰白蒙面 → 白字不可读；本令牌按蒙面自身明暗取色，不受全局反色影响。
     */
    val OnInset get() = if (CurrentPalette.snapshot.inset.red < 0.3f)
        Color(0xFFE6F0F0) else Color(0xFF303F43)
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

/**
 * 内容卡外描边：
 * - 浅色 + 纯色背景：白高光边在浅底/玻璃白卡上会消失 → 冷灰细线（TextSub 42%）定界；
 * - 浅色 + 内置纹理/自定义照片：卡片采样自带明暗/色彩差，沿用原白高光边，不额外压线；
 * - 深色三种背景：沿用原白受光边，不动。
 */
val ScCardBorder: Color get() {
    // 自定义照片下卡片靠玻璃折射与背景色差定界，白色高亮框线会破坏通透观感（用户裁定）
    if (CurrentAppearance.snapshot.bgMode == BgMode.PHOTO) return Color.Transparent
    if (CurrentPalette.snapshot.page.red < 0.3f) return ScHighlightBorder
    return when (CurrentAppearance.snapshot.bgMode) {
        BgMode.NONE -> ScColors.TextSub.copy(alpha = 0.42f)
        else -> ScHighlightBorder
    }
}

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
    val TextFaint = Color(0xFF6A6A6A)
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

/** 组件级固定装饰色（本轮从 UI 文件全量收口；值保持不变，集中管理便于后续主题化） */
object ScDecorative {
    // 胶囊 / 通用边框
    val PillWarnTextLight = Color(0xFF8D6213)
    val BorderWhite08 = Color(0x14FFFFFF)
    // 旋钮
    val KnobHot = Color(0xFFE5453A)
    val KnobSphereDarkStart = Color(0xFF8A9BA9)
    val KnobSphereDarkMid = Color(0xFF6E7F8D)
    val KnobSphereDarkLow = Color(0xFF55656F)
    val KnobSphereDarkEnd = Color(0xFF3E4C58)
    val KnobSphereLightStart = Color(0xFFFBFCFF)
    val KnobSphereLightMid = Color(0xFFEEF1F6)
    val KnobSphereLightLow = Color(0xFFDCE2EA)
    val KnobSphereLightEnd = Color(0xFFCDD4DE)
    val KnobRim = Color(0x1F5A6B7F)
    val KnobLedGlowTeal = Color(0xB32AA0A0)
    val KnobLedCoreHigh = Color(0xFF55CDCD)
    val KnobLedCoreEdge = Color(0xFF249494)
    val KnobLedDotOff = Color(0xFFD4D9E0)
    val KnobLedDarkEdge = Color(0xFF1A1A1A)
    // 均衡器面板
    val EqLockRedBg = Color(0x1AB00020)
    val EqBandGreen = Color(0xFF4CAF50)
    val EqBandYellow = Color(0xFFFDD835)
    val EqBandOrange = Color(0xFFFF7043)
    val EqBandPink = Color(0xFFEC407A)
    val EqBandCyan = Color(0xFF26C6DA)
    val EqBandLime = Color(0xFF9CCC65)
    val EqSpecInFill = Color(0x2E8A8A8A)
    val EqSpecOutFill = Color(0x3D4A4A4A)
    // 深色模式下频谱提亮：EQ 前 80% 白度（#CCCCCC）、EQ 后 60% 白度（#999999），
    // 不透明度沿用浅色口径（0x2E≈18% / 0x3D≈24%），仍是半透灰雾而非实白。
    val EqSpecInFillDark = Color(0x2ECCCCCC)
    val EqSpecOutFillDark = Color(0x3D999999)
    val EqLegendIn = Color(0x5F9E9E9E)
    val EqLegendOut = Color(0x5F4A4A4A)
    val EqLegendInDark = Color(0x5FCCCCCC)
    val EqLegendOutDark = Color(0x5F999999)
    val EqGridFineLight = Color(0xFFE4E4E4)
    val EqGridMajorLight = Color(0xFFBDBDBD)
    val EqGridZeroLight = Color(0xFF6A6A6A)
    val EqFreqTickDark = Color(0x14FFFFFF)
    val EqFreqTickLight = Color(0x1E000000)
    val EqCurve = Color(0xFFB25E12)
    val EqDragGlowStart = Color(0x66888888)
    val EqDragGlowEnd = Color(0x00888888)
    val EqAutoGridDark = Color(0x33000000)
    // 电平表 / 压缩器
    val MeterGrPurple = Color(0xFF8E44AD)
    val MeterOffSeg = Color(0xFF3A4753)
    val MeterPeakLine = Color(0xFFE8EFF5)
    val MeterIdleDim = Color(0xFF6B7C8A)
    val GrGreenDark = Color(0xFF2E8B4F)
    val GrAmberDark = Color(0xFFC08A20)
    val GrDeepRed = Color(0xFFB02A1F)
    val GrWarnLineGreen = Color(0x8A3BA55C)
    val GrWarnLineRed = Color(0x8AD9483B)
    val SliderDisabledTrackLight = Color(0xFFE2E7ED)
    val SliderBorderLight = Color(0xFFCCD3DC)
    val SliderThumbOffLight = Color(0xFFF7F9FB)
    val ScrubBorderLight = Color(0xFFAAB6C4)
    // 压限器 VFD / 分频条
    val VfdScreenBg = Color(0xFF1A2830)
    val VfdOffText = Color(0xFF3A5C52)
    val VfdOffSeg = Color(0xFF2A3A42)
    val VfdOffDigit = Color(0xFF2A423B)
    val KnobWindowBg = Color(0xFF46545F)
    val SplitLowBgLight = Color(0xFFF7EFE1)
    val SplitMidBgLight = Color(0xFFDDEAF6)
    val SplitHighBgLight = Color(0xFFEDE2F6)
    val SplitLowBgDark = Color(0xFF3A3024)
    val SplitMidBgDark = Color(0xFF23343E)
    val SplitHighBgDark = Color(0xFF2E2740)
    val SplitLowFgDark = Color(0xFFD8B36A)
    val SplitMidFgDark = Color(0xFF8CC0E4)
    val SplitHighFgDark = Color(0xFFC0A2E3)
    val SplitGuideDark = Color(0xFF9AAABA)
    val SplitHandleShadow = Color(0x2E2C3644)
    val SplitHandleDark = Color(0xFFE8EEF5)
    val SplitHandleLight = Color(0xFFFDFEFF)
    // 混响 / 空间环绕 / 脚本编辑器
    val Channel4 = Color(0xFFEF6C00)
    val CodeBg = Color(0xFF1E1E1E)
    val CodeBorder = Color(0xFF3A3A3A)
    val CodeText = Color(0xFFD4D4D4)
    val CodeComment = Color(0xFF6A9955)
    val CodeKeyword = Color(0xFF569CD6)
    val CodeNumber = Color(0xFFB5CEA8)
    val CodeBuiltin = Color(0xFFDCDCAA)
    val CodeGlobal = Color(0xFF9CDCFE)
    val CodeGutter = Color(0xFF6E7681)
    val CodeOverlayBg = Color(0xCC1F1F1F)
    val ScriptErrorText = Color(0xFFFF6B6B)
    val ScriptErrorBg = Color(0x33E5484D)
    val ScriptOk = Color(0xFF2E9E6B)
    val SphereRing = Color(0xFFC9D6D8)
    val SphereAxis = Color(0xFFDCE5E7)
}
