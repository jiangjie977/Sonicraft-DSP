/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft.ui.components

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import com.jiangjie.Sonicraft.ui.glass.backdrop.backdrops.LayerBackdrop
import com.jiangjie.Sonicraft.ui.glass.backdrop.drawBackdrop
import com.jiangjie.Sonicraft.ui.glass.backdrop.effects.blur
import com.jiangjie.Sonicraft.ui.glass.backdrop.effects.lens
import com.jiangjie.Sonicraft.ui.glass.backdrop.highlight.Highlight
import com.jiangjie.Sonicraft.ui.glass.backdrop.shadow.InnerShadow
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.Canvas
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.delay
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jiangjie.Sonicraft.R
import com.jiangjie.Sonicraft.ui.theme.AdaptiveTextScope
import com.jiangjie.Sonicraft.ui.theme.BgMode
import com.jiangjie.Sonicraft.ui.theme.ScAdaptiveRole
import com.jiangjie.Sonicraft.ui.theme.adaptiveText
import com.jiangjie.Sonicraft.ui.theme.ScCardBrush
import com.jiangjie.Sonicraft.ui.theme.CurrentAppearance
import com.jiangjie.Sonicraft.ui.theme.ScColors
import com.jiangjie.Sonicraft.ui.theme.ScType
import com.jiangjie.Sonicraft.ui.theme.ScDecorative
import com.jiangjie.Sonicraft.ui.theme.ScPalette
import com.jiangjie.Sonicraft.ui.theme.ScElevation
import com.jiangjie.Sonicraft.ui.theme.ScCardBorder
import com.jiangjie.Sonicraft.ui.theme.ScHighlightBorder
import com.jiangjie.Sonicraft.ui.theme.ScMotionEasing
import com.jiangjie.Sonicraft.ui.theme.ScPrimaryBrush
import com.jiangjie.Sonicraft.ui.theme.ScRadius
import com.jiangjie.Sonicraft.ui.theme.ScStarBrush
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

/**
 * Sonicraft 卡片语言组件库（U1 批次沉淀，可复用资产）。
 * 对应设计稿 docs/ui/UI_DESIGN_PREVIEW.html 的 HL-1/HL-2 层级与胶囊规范。
 */

/**
 * HL-1 内容卡：白渐变面 + L1 阴影 + 顶部受光高光描边，圆角 20。
 * 轻拟物规范：凸面语义 = 可点击/承载内容的容器。
 */
@Composable
fun ScCard(
    modifier: Modifier = Modifier,
    background: Brush = ScCardBrush,
    /**
     * 是否画 L1 投影。
     *
     * **嵌套在另一张卡里时必须传 false**：两层阴影会叠加，内层卡边缘出现一圈灰雾，
     * 看起来像"卡片没对齐"而不是"卡片浮在上面"。关掉后靠 1dp 高光描边 + 渐变底
     * 与父卡区分，反而更干净 —— 这层语义本来就是"卡内分区"，不是"浮起的另一张卡"。
     */
    elevated: Boolean = true,
    /**
     * 是否由卡片自己加 16dp 内边距。
     *
     * **卡片头需要整行可点时必须传 false**：16dp 内边距是"死区"——
     * 点在里面不会触发任何东西，用户表现为"要点好几次才成功"。
     * 传 false 后由调用方给头部/内容各自加内边距，头部就能贴到卡片边缘。
     */
    padded: Boolean = true,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(ScRadius.Card)
    // 毛玻璃开启时跳过 Modifier.shadow：RenderNode 的阴影底填充会透过半透明卡面
    // （浅色主题表现为卡内一圈发灰+内容区方角亮块），改为只靠 1dp 高光描边定界。
    val appearance = CurrentAppearance.snapshot
    val glass = appearance.glassEnabled
    // 卡片内容（槽卡展开/收起、列表显隐）高度变化时用弹簧平滑过渡，
    // 放在 clip 外层确保动画过程中内容按当前高度裁剪，而不是瞬间撑开/塌缩。
    val sizeSpec = if (appearance.reduceAnimation) {
        snap()
    } else {
        spring(dampingRatio = 0.86f, stiffness = 380f, visibilityThreshold = androidx.compose.ui.unit.IntSize(1, 1))
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = sizeSpec)
            .then(
                if (elevated && !glass) Modifier.shadow(ScElevation.L1, shape, clip = false)
                else Modifier,
            )
            .clip(shape)
            .glassSurface(background, ScRadius.Card)
            // 描边分三种：
            //   自定义照片下 ScCardBorder 为透明（高亮白框破坏玻璃通透观感，用户裁定）；
            //   有阴影时用 ScCardBorder（浅色+纯色背景冷灰细线；内置纹理/深色用白高光边）——
            //     纯色浅底下纯白高光会融进底色，只有该组合需要可见细灰线定界
            //   无阴影时改用 ScColors.Divider（0xFFE4E9EC 浅灰）——
            //     高光边失去阴影衬托后与白底完全融为一体，卡片边界会"消失"；
            //     换成可见的灰线才能看出这是一块独立的区域
            .border(
                1.dp,
                if (elevated) ScCardBorder else ScColors.Divider,
                shape,
            ),
    ) {
        if (padded) {
            Column(modifier = Modifier.padding(16.dp)) {
                content()
            }
        } else {
            content()
        }
    }
}

/**
 * HL-2 凹面块：浅灰容纳面（内凹语义 = 展示/容纳，不可按），圆角 14。
 * Compose 无原生内阴影，以「灰面 + 深灰细描边」模拟凹感（设计稿已认可该近似）。
 */
@Composable
fun ScInset(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(ScRadius.Inset)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(ScColors.Inset)
            .border(1.dp, ScPalette.LineAlt, shape),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            content()
        }
    }
}

/**
 * U8p 凸面软按钮（胶囊）：白渐变面 + 受光描边 + L1 阴影，轻拟物「可点击」语义。
 * danger=true 时文字警示红（清空库等破坏性操作）。文本单行，宽度由调用方（weight）控制。
 */
@Composable
fun ScSoftButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    danger: Boolean = false,
) {
    val shape = RoundedCornerShape(99.dp)
    val glass = CurrentAppearance.snapshot.glassEnabled
    Box(
        modifier = modifier
            .then(if (glass) Modifier else Modifier.shadow(ScElevation.L1, shape, clip = false))
            .clip(shape)
            .background(ScCardBrush)
            .border(1.dp, ScHighlightBorder, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = ScType.S11,
            fontWeight = FontWeight.Medium,
            color = if (danger) ScColors.Danger else ScColors.TextMain,
            maxLines = 1,
        )
    }
}

/** 星云渐变头像/图标位（AI 层）。 */
@Composable
fun ScAvatar(
    text: String,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = 32.dp,
    fontSize: TextUnit = 12.sp,
) {
    val shape = CircleShape
    Box(
        modifier = modifier
            .size(size)
            .shadow(ScElevation.L1, shape)
            .clip(shape)
            .background(ScStarBrush)
            .border(1.dp, ScHighlightBorder, shape),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, color = Color.White, fontSize = fontSize, fontWeight = FontWeight.Bold)
    }
}

enum class ScPillVariant { Teal, Warn, Good, Neb, Neutral, Danger }

/**
 * 状态胶囊徽章。
 * 语义：Teal=功能态（当前/导入），Warn=警示/待办，Good=健康/生效中，
 * Neb=引擎运行态（星云 AI 层），Neutral=中性说明。
 */
@Composable
fun ScPill(
    text: String,
    modifier: Modifier = Modifier,
    variant: ScPillVariant = ScPillVariant.Neutral,
    showDot: Boolean = false,
    elevated: Boolean = false,
) {
    // 底色随主题：浅色沿用原浅底深字，深色改为深底亮字（原固定浅底在深色下很突兀/对比度差）
    val p = com.jiangjie.Sonicraft.ui.theme.CurrentPalette.snapshot
    val (bg: Color, fg: Color, brush: Brush?) = when (variant) {
        ScPillVariant.Teal -> Triple(p.pillTealBg, ScColors.Primary, null)
        ScPillVariant.Warn -> Triple(p.pillWarnBg, if (p.page.red < 0.3f) p.warn else ScDecorative.PillWarnTextLight, null)
        ScPillVariant.Good -> Triple(p.pillGoodBg, ScColors.Ok, null)
        ScPillVariant.Neb -> Triple(Color.Transparent, Color.White, ScStarBrush)
        ScPillVariant.Neutral -> Triple(p.pillNeutralBg, ScColors.OnInset, null)
        // 强提示：深色用亮红字，浅色用深红字
        ScPillVariant.Danger -> Triple(p.pillDangerBg, if (p.page.red < 0.3f) p.danger else ScPalette.RedDeep, null)
    }
    val shape = RoundedCornerShape(50)
    val glass = CurrentAppearance.snapshot.glassEnabled
    Row(
        modifier = modifier
            .then(
                when {
                    // 渐变底（Neb）或 elevated：L1 阴影 + 受光高光描边包裹（U9i）
                    brush != null || elevated -> Modifier
                        .then(if (glass) Modifier else Modifier.shadow(ScElevation.L1, shape))
                        .clip(shape)
                        .background(brush ?: ScCardBrush)
                        .border(1.dp, ScHighlightBorder, shape)
                    else -> Modifier
                        .clip(shape)
                        .background(bg)
                        .border(1.dp, ScDecorative.BorderWhite08, shape)
                },
            )
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        // U9h：内容水平居中——wrap 宽度时无视觉变化，fillMaxWidth 等宽场景（Running/Stellar 对齐）文字居中
        horizontalArrangement = Arrangement.Center,
    ) {
        if (showDot) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (brush != null) Color.White else fg),
            )
            Box(modifier = Modifier.size(5.dp))
        }
        Text(
            text = text,
            color = fg,
            fontSize = ScType.S11,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** 区块标题行（卡片内首行：左标题右说明/徽章）。 */
@Composable
fun ScCardHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            fontSize = ScType.S13,
            fontWeight = FontWeight.Bold,
            color = ScColors.TextMain,
            modifier = Modifier.weight(1f),
        )
        trailing()
    }
}

/** 电平条（替代散写的 meter：轨道 + 值条），U1 仅样式统一，数据仍由调用方给。 */
@Composable
fun ScMeter(
    level: Float,
    modifier: Modifier = Modifier,
    track: Color = ScColors.Inset,
    fill: Brush = Brush.horizontalGradient(listOf(ScColors.Primary, ScColors.PrimaryLight)),
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(track),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(level.coerceIn(0f, 1f))
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(fill),
        )
    }
}

/**
 * U2 效果卡（设计稿 P1 效果卡网格）：图标位 + 名称 + 副文本。
 * `onToggle` 非空时右上角放拟物开关（设计稿 swx），onClick 交给调用方
 * 语义（如卷积混响卡=打开 P2 详情页）；为空时保持「整卡点击切换开关」。
 * 激活语义（规范）：L2 抬升 + 主色描边，不放大；未激活：L1 + 受光描边。
 * 按压 scale 0.98 + ScMotionEasing（星云动效规范 ⑥ 在此落地，全 app 复用）。
 */
@Composable
fun ScEffectCard(
    title: String,
    subtitle: String,
    icon: ScEffectIconKind,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    comingSoon: Boolean = false,
    onToggle: (() -> Unit)? = null,
    /** 长按 2 秒回调（音效库卡片用于进入排序/隐藏设置） */
    onLongPress: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(ScRadius.Card)
    // 深色下主色是「提亮过的」高亮色，全不透明度描边过亮；激活态边框降为半透明，
    // 浅色保持原主色描边（设计规范：L2 抬升 + 主色描边，不放大）。
    val dark = ScColors.Page.red < 0.3f
    val activeBorder = if (dark) ScColors.Primary.copy(alpha = 0.5f) else ScColors.Primary
    // 选中态高亮描边只在纯色背景使用；自定义照片/内置纹理靠玻璃折射定界，不再画选中框线
    val selectionBorderOnSolidOnly = CurrentAppearance.snapshot.bgMode == BgMode.NONE
    val pressed = remember { mutableStateOf(false) }
    // 长按 2 秒计时：按下记下 pressedAt（非 0），抬手归零；LaunchedEffect 负责启动/取消 2 秒计时
    var pressedAt by remember { mutableStateOf(0L) }
    var longPressFired by remember { mutableStateOf(false) }
    // lambda 每次重组都会重建；用 rememberUpdatedState 保持回调最新，pointerInput key 用 Unit 免得
    // 父级重组时把进行中的 2 秒长按手势重启打断
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    LaunchedEffect(pressedAt) {
        if (pressedAt != 0L) {
            delay(2000L)
            longPressFired = true
            currentOnLongPress?.invoke()
        }
    }
    val glass = CurrentAppearance.snapshot.glassEnabled
    val scale by animateFloatAsState(
        targetValue = if (pressed.value) 0.98f else 1f,
        animationSpec = tween(durationMillis = 250, easing = ScMotionEasing),
        label = "scEffectPress",
    )
    val clickable = if (comingSoon) {
        Modifier
    } else {
        Modifier.pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                pressed.value = true
                longPressFired = false
                pressedAt = System.nanoTime().let { if (it == 0L) 1L else it }
                val up = waitForUpOrCancellation()
                pressed.value = false
                pressedAt = 0L
                if (up != null && !longPressFired) {
                    currentOnClick()
                }
            }
        }
    }
    AdaptiveTextScope(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            // 统一卡高（音效库 8 张效果卡一致），矮内容垂直居中
            .heightIn(min = 60.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .alpha(if (comingSoon) 0.55f else 1f)
            .then(
                if (glass) Modifier
                else Modifier.shadow(if (enabled) ScElevation.L2 else ScElevation.L1, shape, clip = false),
            )
            .clip(shape)
            .glassSurface(ScCardBrush, ScRadius.Card)
            .then(
                if (enabled && !selectionBorderOnSolidOnly) Modifier
                else Modifier.border(
                    if (enabled) 1.5.dp else 1.dp,
                    if (enabled) activeBorder else ScCardBorder,
                    shape,
                ),
            )
            .then(clickable)
            .padding(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = if (onToggle != null) Modifier.padding(end = 42.dp) else Modifier,
        ) {
            // 图标位（U6：设计稿线性图标，激活=青绿主色，未激活=次级灰）
            ScEffectIcon(
                kind = icon,
                tint = if (enabled) adaptiveText(ScAdaptiveRole.Primary) else adaptiveText(ScAdaptiveRole.Sub),
                modifier = Modifier.padding(end = 10.dp),
            )
            // 窄屏两卡并排时（360dp 级），不设 weight 会被右侧开关挤成竖排；
            // 且标题/副标题都不允许折行
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = ScType.S13,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = adaptiveText(ScAdaptiveRole.Main),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    // 两卡并排的窄屏：标题自动缩字号而不是省略（10~13sp，1sp 步进）
                    autoSize = TextAutoSize.StepBased(
                        minFontSize = 10.sp,
                        maxFontSize = 13.sp,
                        stepSize = 1.sp,
                    ),
                )
                Text(
                    text = if (comingSoon) stringResource(R.string.effect_coming_soon) else subtitle,
                    fontSize = ScType.S10,
                    lineHeight = 13.sp,
                    color = adaptiveText(ScAdaptiveRole.Sub),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // U5：右上角拟物开关（设计稿 P1 fx 卡 swx 位；自身消费点击，不影响整卡 onTap）
        if (onToggle != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 2.dp),
            ) {
                ScSwitch(checked = enabled, onCheckedChange = onToggle)
            }
        } else if (comingSoon) {
            // U6：敬请期待橙 pill（设计稿 P1 低频增强卡右上角）
            ScPill(
                text = stringResource(R.string.effect_coming_soon),
                variant = ScPillVariant.Warn,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 2.dp),
            )
        }
    }
}

/**
 * 拟物开关（42×24 语义内 40×22 胶囊）：选中 = 主色渐变轨道 + 白钮右移；
 * 未选中 = 凹面灰轨 + 受光描边；白钮带 1px 投影。
 * 切换时轨道颜色、白钮位移走欠阻尼弹簧（轻微回弹），按下白钮放大；
 * 「减少动画」开启时直接落位。供效果卡右上角与设置页使用。
 */
@Composable
fun ScSwitch(
    checked: Boolean,
    onCheckedChange: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduceAnimation = CurrentAppearance.snapshot.reduceAnimation
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val toggleSpec = if (reduceAnimation) {
        snap()
    } else {
        spring(dampingRatio = 0.52f, stiffness = 620f, visibilityThreshold = 0.001f)
    }
    val progress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = toggleSpec,
        label = "scSwitchProgress",
    )
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 1.12f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 700f),
        label = "scSwitchPress",
    )
    val t = progress.coerceIn(0f, 1f)
    val trackStart = lerp(ScColors.Inset, ScColors.PrimaryLight, t)
    val trackEnd = lerp(ScColors.Inset, ScColors.Primary, t)
    val borderAlpha = (1f - t).coerceIn(0f, 1f)
    val thumbSize = 18.dp
    val thumbInset = 2.dp
    val travelPx = with(density) { (40.dp - thumbInset * 2 - thumbSize).toPx() }

    Box(
        modifier = modifier
            .size(40.dp, 22.dp)
            // toggleable（Role.Switch）+ 去水波纹：TalkBack 可播报，按下反馈由白钮放大承担。
            .toggleable(
                value = checked,
                role = androidx.compose.ui.semantics.Role.Switch,
                interactionSource = interaction,
                indication = null,
                onValueChange = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCheckedChange()
                },
            ),
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val r = size.height / 2f
            drawRoundRect(
                brush = Brush.linearGradient(listOf(trackStart, trackEnd)),
                cornerRadius = CornerRadius(r, r),
            )
            if (borderAlpha > 0.01f) {
                drawRoundRect(
                    color = ScColors.Divider.copy(alpha = ScColors.Divider.alpha * borderAlpha),
                    cornerRadius = CornerRadius(r, r),
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .graphicsLayer {
                    translationX = travelPx * progress
                    scaleX = pressScale
                    scaleY = pressScale
                }
                .padding(start = thumbInset)
                .size(thumbSize)
                .shadow(1.dp, CircleShape, clip = false)
                .clip(CircleShape)
                .background(Color.White),
        ) {
            // 打开状态：白钮内画主色对勾，随弹簧进度淡入并轻微放大回弹
            Canvas(modifier = Modifier.matchParentSize()) {
                val mark = progress.coerceIn(0f, 1f)
                if (mark > 0.02f) {
                    val k = 0.55f + 0.45f * mark
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    fun pt(nx: Float, ny: Float) = Offset(
                        cx + (nx - 0.5f) * size.width * k,
                        cy + (ny - 0.5f) * size.height * k,
                    )
                    val check = Path().apply {
                        moveTo(pt(0.26f, 0.52f).x, pt(0.26f, 0.52f).y)
                        lineTo(pt(0.43f, 0.69f).x, pt(0.43f, 0.69f).y)
                        lineTo(pt(0.75f, 0.33f).x, pt(0.75f, 0.33f).y)
                    }
                    drawPath(
                        path = check,
                        color = ScColors.PrimaryDark.copy(alpha = mark),
                        style = Stroke(
                            width = 1.6.dp.toPx(),
                            cap = androidx.compose.ui.graphics.StrokeCap.Round,
                            join = androidx.compose.ui.graphics.StrokeJoin.Round,
                        ),
                    )
                }
            }
        }
    }
}

/** U5 Tab 图标种类（设计稿 tabs 四枚 20px 线性 SVG 图标）。 */
enum class ScTabIconKind { GRID, SEARCH, HEART, PERSON }

/** U6 效果卡线性图标种类（设计稿 P1 fx 卡：青绿描边 SVG 线性风格，无底色圆块）。 */
enum class ScEffectIconKind { WAVE, EQ, BURST, PULSE, RINGS, BASS, LIMITER, RACK, VOICE }

/**
 * U9a 电源图标（20dp Canvas 自绘，stroke 1.7dp 圆头规范）：竖线 + 顶部开口圆弧。
 * U9b：`brush` 非空时圆弧用画刷（星云紫蓝渐变，开启态），竖线仍用 tint；null 时全 tint。
 * 音效库设备卡的启停内录按钮用——运行中星云紫蓝/停止灰，颜色由调用方给。
 */
@Composable
fun ScPowerIcon(tint: Color, modifier: Modifier = Modifier, brush: Brush? = null) {
    Canvas(modifier = modifier.size(20.dp)) {
        // 加粗：1.7dp → 2.6dp
        val stroke = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = size.minDimension / 2f - 2.6.dp.toPx()
        // 竖线（12 点方向）
        drawLine(
            tint,
            start = Offset(cx, cy - r * 0.95f),
            end = Offset(cx, cy - r * 0.3f),
            strokeWidth = 2.6.dp.toPx(),
            cap = StrokeCap.Round,
        )
        // 顶部开口圆弧（缺口 80° 朝上）
        drawArc(
            brush ?: androidx.compose.ui.graphics.SolidColor(tint), -40f, 260f, false,
            topLeft = Offset(cx - r, cy - r),
            size = Size(r * 2, r * 2),
            style = stroke,
        )
    }
}

/**
 * U6 效果卡线性图标（24dp Canvas 自绘，stroke 1.7dp 圆头，同 ScTabIcon 画法规范）：
 * WAVE=正弦（卷积）/ EQ=三滑杆（参量均衡）/ BURST=星芒（压限）/ PULSE=心电（宽度）/
 * RINGS=同心弧（FDN）/ BASS=点+扩散弧（低频增强）/ LIMITER=钳位线+顶线正弦（限幅器，U7b）。
 */
@Composable
fun ScEffectIcon(
    kind: ScEffectIconKind,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(24.dp)) {
        val stroke = Stroke(width = 1.7.dp.toPx(), cap = StrokeCap.Round)
        val w = size.width
        val h = size.height
        when (kind) {
            ScEffectIconKind.WAVE -> {
                val path = Path()
                val midY = h * 0.5f
                path.moveTo(w * 0.06f, midY)
                path.cubicTo(w * 0.18f, h * 0.12f, w * 0.32f, h * 0.12f, w * 0.44f, midY)
                path.cubicTo(w * 0.56f, h * 0.88f, w * 0.70f, h * 0.88f, w * 0.82f, midY)
                path.lineTo(w * 0.94f, midY)
                drawPath(path, color = tint, style = stroke)
            }
            ScEffectIconKind.EQ -> {
                val ys = listOf(0.22f, 0.5f, 0.78f)
                val dots = listOf(0.62f, 0.34f, 0.7f)
                ys.forEachIndexed { i, y ->
                    val cy = h * y
                    drawLine(tint, Offset(w * 0.08f, cy), Offset(w * 0.92f, cy), stroke.width, StrokeCap.Round)
                    drawCircle(tint, radius = 2.4.dp.toPx(), center = Offset(w * dots[i], cy), style = stroke)
                }
            }
            ScEffectIconKind.BURST -> {
                val cx = w * 0.5f
                val cy = h * 0.5f
                val rIn = w * 0.14f
                val rOut = w * 0.4f
                for (i in 0 until 8) {
                    val ang = Math.PI * 2.0 * i / 8.0
                    val dx = Math.cos(ang).toFloat()
                    val dy = Math.sin(ang).toFloat()
                    drawLine(
                        tint,
                        Offset(cx + dx * rIn, cy + dy * rIn),
                        Offset(cx + dx * rOut, cy + dy * rOut),
                        stroke.width,
                        StrokeCap.Round,
                    )
                }
            }
            ScEffectIconKind.PULSE -> {
                val midY = h * 0.5f
                val path = Path().apply {
                    moveTo(w * 0.06f, midY)
                    lineTo(w * 0.3f, midY)
                    lineTo(w * 0.4f, h * 0.2f)
                    lineTo(w * 0.52f, h * 0.8f)
                    lineTo(w * 0.62f, midY)
                    lineTo(w * 0.94f, midY)
                }
                drawPath(path, color = tint, style = stroke)
            }
            ScEffectIconKind.RINGS -> {
                drawArc(
                    tint, startAngle = -60f, sweepAngle = 300f, useCenter = false,
                    topLeft = Offset(w * 0.3f, h * 0.3f), size = Size(w * 0.4f, h * 0.4f), style = stroke,
                )
                drawArc(
                    tint, startAngle = -60f, sweepAngle = 300f, useCenter = false,
                    topLeft = Offset(w * 0.1f, h * 0.1f), size = Size(w * 0.8f, h * 0.8f), style = stroke,
                )
            }
            ScEffectIconKind.BASS -> {
                drawCircle(tint, radius = 2.6.dp.toPx(), center = Offset(w * 0.3f, h * 0.5f), style = stroke)
                drawArc(
                    tint, startAngle = -55f, sweepAngle = 110f, useCenter = false,
                    topLeft = Offset(w * 0.24f, h * 0.3f), size = Size(w * 0.4f, h * 0.4f), style = stroke,
                )
                drawArc(
                    tint, startAngle = -55f, sweepAngle = 110f, useCenter = false,
                    topLeft = Offset(w * 0.24f, h * 0.14f), size = Size(w * 0.72f, h * 0.72f), style = stroke,
                )
            }
            ScEffectIconKind.LIMITER -> {
                // 钳位线：顶部水平线（天花板）
                drawLine(tint, Offset(w * 0.06f, h * 0.22f), Offset(w * 0.94f, h * 0.22f), strokeWidth = 1.7.dp.toPx(), cap = StrokeCap.Round)
                // 正弦：波峰钳在天花板下（限幅语义）
                val path = Path()
                path.moveTo(w * 0.06f, h * 0.58f)
                path.cubicTo(w * 0.18f, h * 0.16f, w * 0.30f, h * 0.16f, w * 0.42f, h * 0.58f)
                path.cubicTo(w * 0.54f, h * 0.94f, w * 0.68f, h * 0.94f, w * 0.80f, h * 0.58f)
                path.lineTo(w * 0.94f, h * 0.58f)
                drawPath(path, color = tint, style = stroke)
            }
            ScEffectIconKind.RACK -> {
                // 三根竖向推子轨道 + 各自的推子帽（与 EQ 的水平曲线+圆点明确区分）
                val xs = listOf(0.22f, 0.5f, 0.78f)
                val knobYs = listOf(0.62f, 0.38f, 0.7f)
                xs.forEachIndexed { i, x ->
                    val cx = w * x
                    drawLine(
                        tint,
                        Offset(cx, h * 0.16f),
                        Offset(cx, h * 0.84f),
                        stroke.width,
                        StrokeCap.Round,
                    )
                    val ky = h * knobYs[i]
                    drawLine(
                        tint,
                        Offset(cx - w * 0.085f, ky),
                        Offset(cx + w * 0.085f, ky),
                        stroke.width * 1.7f,
                        StrokeCap.Round,
                    )
                }
            }
            ScEffectIconKind.VOICE -> {
                // 话筒：胶囊头 + 托弧 + 立柱底座
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.37f, h * 0.13f),
                    size = Size(w * 0.26f, h * 0.46f),
                    cornerRadius = CornerRadius(w * 0.13f, w * 0.13f),
                    style = stroke,
                )
                drawArc(
                    color = tint,
                    startAngle = 0f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(w * 0.25f, h * 0.30f),
                    size = Size(w * 0.5f, h * 0.44f),
                    style = stroke,
                )
                drawLine(
                    tint, Offset(w * 0.5f, h * 0.74f), Offset(w * 0.5f, h * 0.88f),
                    stroke.width, StrokeCap.Round,
                )
                drawLine(
                    tint, Offset(w * 0.35f, h * 0.88f), Offset(w * 0.65f, h * 0.88f),
                    stroke.width, StrokeCap.Round,
                )
            }
        }
    }
}

/**
 * U5 Tab 线性图标（20dp Canvas 自绘，stroke 1.7dp 圆头——对齐设计稿 1.7px SVG 线性风格，
 * 项目未引 material-icons 依赖）。
 */
@Composable
fun ScTabIcon(
    kind: ScTabIconKind,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(20.dp)) {
        val stroke = Stroke(width = 1.7.dp.toPx(), cap = StrokeCap.Round)
        when (kind) {
            ScTabIconKind.GRID -> {
                val gap = 2.4.dp.toPx()
                val cell = (size.width - gap * 3f) / 2f
                val r = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                listOf(0f, cell + gap).forEach { dx ->
                    listOf(0f, cell + gap).forEach { dy ->
                        drawRoundRect(
                            color = tint,
                            topLeft = Offset(gap / 2f + dx, gap / 2f + dy),
                            size = Size(cell, cell),
                            cornerRadius = r,
                            style = stroke,
                        )
                    }
                }
            }
            ScTabIconKind.SEARCH -> {
                val r = size.width * 0.32f
                drawCircle(
                    color = tint,
                    radius = r,
                    center = Offset(size.width * 0.42f, size.width * 0.42f),
                    style = stroke,
                )
                drawLine(
                    color = tint,
                    start = Offset(
                        size.width * 0.42f + r * 0.7071f,
                        size.width * 0.42f + r * 0.7071f,
                    ),
                    end = Offset(size.width * 0.92f, size.width * 0.92f),
                    strokeWidth = stroke.width,
                    cap = StrokeCap.Round,
                )
            }
            ScTabIconKind.HEART -> {
                val w = size.width
                val h = size.height
                val path = Path().apply {
                    moveTo(w * 0.5f, h * 0.84f)
                    cubicTo(w * 0.20f, h * 0.62f, w * 0.06f, h * 0.47f, w * 0.06f, h * 0.34f)
                    cubicTo(w * 0.06f, h * 0.20f, w * 0.17f, h * 0.12f, w * 0.28f, h * 0.12f)
                    cubicTo(w * 0.37f, h * 0.12f, w * 0.46f, h * 0.18f, w * 0.5f, h * 0.26f)
                    cubicTo(w * 0.54f, h * 0.18f, w * 0.63f, h * 0.12f, w * 0.72f, h * 0.12f)
                    cubicTo(w * 0.83f, h * 0.12f, w * 0.94f, h * 0.20f, w * 0.94f, h * 0.34f)
                    cubicTo(w * 0.94f, h * 0.47f, w * 0.80f, h * 0.62f, w * 0.5f, h * 0.84f)
                    close()
                }
                drawPath(path, color = tint, style = stroke)
            }
            ScTabIconKind.PERSON -> {
                val w = size.width
                drawCircle(
                    color = tint,
                    radius = w * 0.17f,
                    center = Offset(w * 0.5f, w * 0.33f),
                    style = stroke,
                )
                drawArc(
                    color = tint,
                    startAngle = 200f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(w * 0.16f, w * 0.44f),
                    size = Size(w * 0.68f, w * 0.62f),
                    style = stroke,
                )
            }
        }
    }
}

/**
 * 底部 Tab 栏自绘阴影：只画在圆角矩形外侧（ClipOp.Difference 挖掉内部）。
 *
 * 为什么不用 Modifier.shadow：它的阴影垫在节点内容下方，半透明/毛玻璃底
 * 会把它透出来，浅色主题下形成一条硬边亮矩形 + 深浅渐变（2026-12-17 真机排查结论）。
 * 这里用 Skia BlurMaskFilter（工程纪律：高斯模糊/阴影的标准工具）只向外画柔和阴影，
 * 胶囊内部保持透明，不干扰玻璃通透感。
 */
private fun Modifier.scTabBarShadow(radius: Dp): Modifier = drawBehind {
    val r = radius.toPx()
    val path = Path().apply {
        addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(r, r)))
    }
    val dark = ScColors.Page.red < 0.3f
    val blurPx = 14.dp.toPx()
    val offsetY = 5.dp.toPx()
    val shadowAlpha = if (dark) 0.45f else 0.18f
    clipPath(path, ClipOp.Difference) {
        drawIntoCanvas { canvas ->
            val paint = android.graphics.Paint().apply {
                color = android.graphics.Color.argb(
                    (shadowAlpha * 255f).toInt(), 0, 0, 0,
                )
                style = android.graphics.Paint.Style.FILL
                maskFilter = android.graphics.BlurMaskFilter(
                    blurPx, android.graphics.BlurMaskFilter.Blur.NORMAL,
                )
                isAntiAlias = true
            }
            canvas.nativeCanvas.drawRoundRect(
                0f, offsetY, size.width, size.height + offsetY, r, r, paint,
            )
        }
    }
}

/**
 * 卡片头整行点击：**去掉涟漪**，只保留行为。
 *
 * 为什么不用默认 clickable：卡片头本来就宽（整行），涟漪会铺满一整条灰带，
 * 看起来像"选中/未实现"，用户明确反馈影响观感。这里显式传
 * `indication = null`，并复用同一个 InteractionSource（不创建多余对象）。
 */
fun Modifier.scNoRippleClick(onClick: () -> Unit): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    clickable(interactionSource = interaction, indication = null, onClick = onClick)
}

