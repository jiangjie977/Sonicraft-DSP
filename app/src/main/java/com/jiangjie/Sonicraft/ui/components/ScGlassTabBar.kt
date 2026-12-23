/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft.ui.components

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jiangjie.Sonicraft.R
import com.jiangjie.Sonicraft.ui.glass.ScGlassRole
import com.jiangjie.Sonicraft.ui.glass.backdrop.Backdrop
import com.jiangjie.Sonicraft.ui.glass.backdrop.backdrops.LayerBackdrop
import com.jiangjie.Sonicraft.ui.glass.backdrop.backdrops.layerBackdrop
import com.jiangjie.Sonicraft.ui.glass.backdrop.backdrops.rememberLayerBackdrop
import com.jiangjie.Sonicraft.ui.glass.backdrop.drawBackdrop
import com.jiangjie.Sonicraft.ui.glass.backdrop.highlight.Highlight
import com.jiangjie.Sonicraft.ui.glass.backdrop.shadow.Shadow
import com.jiangjie.Sonicraft.ui.glass.scApplyGlassEffects
import com.jiangjie.Sonicraft.ui.glass.scBackdropScale
import com.jiangjie.Sonicraft.ui.glass.isLowEndGlassDevice
import com.jiangjie.Sonicraft.ui.glass.scClearShadow
import com.jiangjie.Sonicraft.ui.glass.scGlassDark
import com.jiangjie.Sonicraft.ui.glass.scOpticalGlassFill
import com.jiangjie.Sonicraft.ui.theme.CurrentAppearance
import com.jiangjie.Sonicraft.ui.theme.GlassStyle
import com.jiangjie.Sonicraft.ui.theme.LocalLiquidGlassBackdrop
import com.jiangjie.Sonicraft.ui.theme.ScCardBorder
import com.jiangjie.Sonicraft.ui.theme.ScCardBrush
import com.jiangjie.Sonicraft.ui.theme.ScColors
import com.jiangjie.Sonicraft.ui.theme.ScRadius
import com.jiangjie.Sonicraft.ui.theme.ScType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val TabBarHeight = 64.dp
private val TabBarContentInset = 4.dp
private val TabPillGrow = 9.dp
private val TabFoldSpring = spring<Float>(
    dampingRatio = 0.50f,
    stiffness = 36f,
    visibilityThreshold = 0.0005f,
)

private fun foldEased(f: Float): Float {
    val v = f.coerceIn(0f, 1f)
    return v * v * (3f - 2f * v)
}

/**
 * 底部导航玻璃胶囊（三页：音效库 / 收藏 / 我的）。
 *
 * - 选中胶囊带独立物理循环：位移、抬起、速度拉伸、刹车挤压、落地交接；
 *   抬起时折射“页面内容层 + 导航栏玻璃层 + 标签行”，松手落地后切回平面底。
 * - 支持横向拖拽胶囊跨 Tab（松手吸附最近项），点击已选 Tab 有按压缩放反馈。
 * - 在页面向下滚动时收成当前 Tab 的圆形胶囊，向上滚动/点击圆形重新展开。
 * - 无 backdrop / 减少动态模糊 / API<31 时自动退化为静态半透明卡面。
 */
@Composable
fun ScTabBar(
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    contentBackdrop: LayerBackdrop? = null,
    folded: Boolean = false,
    onExpand: () -> Unit = {},
) {
    val tabs = listOf(
        Triple(stringResource(R.string.tab_effects), ScTabIconKind.GRID, stringResource(R.string.tab_effects_sub)),
        Triple(stringResource(R.string.tab_presets), ScTabIconKind.HEART, stringResource(R.string.tab_presets_sub)),
        Triple(stringResource(R.string.tab_mine), ScTabIconKind.PERSON, stringResource(R.string.tab_mine_sub)),
    )
    val count = tabs.size
    val appearance = CurrentAppearance.snapshot
    val dark = scGlassDark()
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val reduceAnimation = appearance.reduceAnimation
    val backgroundBackdrop = LocalLiquidGlassBackdrop.current
    val glassBackdrop: Backdrop? = contentBackdrop ?: backgroundBackdrop
    val useGlass = appearance.glassEnabled &&
        !appearance.reduceDynamicBlur &&
        !isLowEndGlassDevice() &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        glassBackdrop != null
    val useGlassPill = useGlass

    val fold = remember { Animatable(if (folded) 1f else 0f) }
    LaunchedEffect(folded) {
        val target = if (folded) 1f else 0f
        if (reduceAnimation) fold.snapTo(target) else fold.animateTo(target, TabFoldSpring)
    }

    val scope = rememberCoroutineScope()
    val pill = remember { GlassPillMotion(scope, selected) }
    pill.reduceMotion = reduceAnimation
    pill.motionStyle = PillMotionStyle.DEFAULT
    pill.sampleModel = false

    var lastSelected by remember { mutableStateOf(selected) }
    var suppressPillTravel by remember { mutableStateOf(false) }
    val reselectPress = remember { Animatable(1f) }
    val currentOnExpand by rememberUpdatedState(onExpand)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentSelected by rememberUpdatedState(selected)

    LaunchedEffect(selected) {
        if (selected != lastSelected) {
            if (suppressPillTravel) {
                suppressPillTravel = false
            } else if (fold.value > 0.05f) {
                pill.snapTo(selected)
            } else {
                pill.animateTo(selected)
            }
            lastSelected = selected
        }
    }

    val shape = RoundedCornerShape(percent = 50)
    val noise = remember { makeGlassNoise() }
    val barGlassLayer = rememberLayerBackdrop()
    val tabRowLayer = rememberLayerBackdrop()

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
            .height(TabBarHeight),
    ) {
        val expandedW = maxWidth
        val densityScope = density
        val expandedPx = with(densityScope) { expandedW.toPx() }
        val circlePx = with(densityScope) { TabBarHeight.toPx() }
        val insetPx = with(densityScope) { TabBarContentInset.toPx() }
        val contentW = (expandedPx - insetPx * 2f).coerceAtLeast(1f)
        val cellPx = contentW / count
        val rowHeightPx = circlePx - insetPx * 2f
        val rowHeightDp = TabBarHeight - TabBarContentInset * 2
        val restSize = Size(cellPx, rowHeightPx)
        val liftedHeightPx = circlePx + with(densityScope) { TabPillGrow.toPx() }
        val liftedSize = Size(cellPx * 1.25f, liftedHeightPx)

        // 胶囊宽度随折叠进度收缩（布局期读值，不重组）
        val capsuleModifier = Modifier
            .fillMaxWidth()
            .height(TabBarHeight)
            .layout { measurable, constraints ->
                val expanded = constraints.maxWidth
                val circle = TabBarHeight.roundToPx()
                val raw = fold.value
                val e = raw.coerceIn(0f, 1f)
                val baseW = expanded + (circle - expanded) * e
                // 过冲回弹：收起末段（raw>1）略微压小再回弹；展开末段（raw<0）略微超出再收回
                val overCollapse = (raw - 1f).coerceIn(0f, 0.16f)
                val overExpand = raw.coerceIn(-0.10f, 0f)
                val bouncedW = when {
                    overCollapse > 0f -> baseW * (1f - overCollapse * 0.45f)
                    overExpand < 0f -> baseW * (1f - overExpand * 0.45f)
                    else -> baseW
                }
                val w = bouncedW.roundToInt().coerceIn((circle * 0.84f).roundToInt(), (expanded * 1.04f).roundToInt())
                val placeable = measurable.measure(Constraints.fixed(w, constraints.maxHeight))
                layout(expanded, constraints.maxHeight) { placeable.place((expanded - w) / 2, 0) }
            }

        val capsuleSurface: Modifier = if (useGlass && glassBackdrop != null) {
            val clearFill = scOpticalGlassFill(appearance, dark, ScGlassRole.TabBar)
            val fallbackBrush = Brush.verticalGradient(
                listOf(
                    ScColors.CardTop.copy(alpha = ScColors.CardTop.alpha * 0.9f),
                    ScColors.CardBottom.copy(alpha = ScColors.CardBottom.alpha * 0.9f),
                ),
            )
            Modifier
                .drawBackdrop(
                    backdrop = glassBackdrop,
                    shape = { shape },
                    effects = { scApplyGlassEffects(appearance, dark, ScGlassRole.TabBar) },
                    highlight = if (appearance.glassStyle == GlassStyle.FROST) {
                        { Highlight.Default }
                    } else {
                        null
                    },
                    shadow = if (appearance.glassStyle == GlassStyle.FROST) {
                        {
                            Shadow(
                                radius = 18.dp,
                                offset = DpOffset(0.dp, 6.dp),
                                color = Color.Black.copy(alpha = if (dark) 0.28f else 0.14f),
                            )
                        }
                    } else {
                        { scClearShadow(dark) }
                    },
                    exportedBackdrop = barGlassLayer,
                    onDrawSurface = {
                        if (appearance.glassStyle == GlassStyle.FROST) {
                            drawGlassFinish(
                                fallback = fallbackBrush,
                                appearance = appearance,
                                dark = dark,
                                radiusPx = size.minDimension / 2f,
                                noise = noise,
                                enabled = true,
                            )
                        } else {
                            drawRect(clearFill)
                            drawRect(
                                brush = Brush.verticalGradient(
                                    listOf(
                                        Color.White.copy(alpha = if (dark) 0.07f else 0.16f),
                                        Color.Transparent,
                                    ),
                                ),
                            )
                        }
                    },
                    backdropScale = scBackdropScale(appearance),
                )
        } else {
            Modifier
                .clip(shape)
                .drawBehind {
                    val r = size.minDimension / 2f
                    drawRoundRect(
                        brush = ScCardBrush,
                        cornerRadius = CornerRadius(r, r),
                    )
                    drawGlassFinish(
                        fallback = Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent)),
                        appearance = appearance,
                        dark = dark,
                        radiusPx = r,
                        noise = noise,
                        enabled = appearance.glassEnabled,
                    )
                }
        }

        // 胶囊本体（同时承载玻璃材质与裁剪后的标签行）
        Box(
            modifier = capsuleModifier
                .scTabBarShadow(ScRadius.Float)
                .then(capsuleSurface)
                .border(1.dp, ScCardBorder, shape)
                .pointerInput(folded, cellPx) {
                    if (folded) return@pointerInput
                    var dragPos = selected.toFloat()
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            pill.startDrag()
                            dragPos = ((offset.x - insetPx) / cellPx).coerceIn(0f, count - 1f)
                            pill.dragTo(dragPos)
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            dragPos = (dragPos + dragAmount / cellPx).coerceIn(0f, count - 1f)
                            pill.dragTo(dragPos)
                        },
                        onDragEnd = {
                            // 以手指位置判定落点（胶囊物理位置有跟手平滑延迟，不能用来选 Tab）
                            val next = dragPos.roundToInt().coerceIn(0, count - 1)
                            if (next != currentSelected) {
                                suppressPillTravel = true
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                currentOnSelect(next)
                            }
                            pill.release(next)
                        },
                        onDragCancel = { pill.release(currentSelected) },
                    )
                },
        ) {
            Box(
                modifier = Modifier
                    .layerBackdrop(tabRowLayer)
                    .fillMaxSize(),
            ) {
                Row(
                    modifier = Modifier
                        .layout { measurable, constraints ->
                            val full = expandedPx.roundToInt().coerceAtLeast(1)
                            val h = constraints.maxHeight
                            val placeable = measurable.measure(Constraints.fixed(full, h))
                            layout(constraints.maxWidth, h) { placeable.place(0, 0) }
                        }
                        .graphicsLayer {
                            val e = foldEased(fold.value)
                            val w = expandedPx + (circlePx - expandedPx) * e
                            val selectedCenter = insetPx + (selected + 0.5f) * cellPx
                            // 展开态不位移；折叠时把当前 Tab 平移到胶囊中心
                            translationX = e * (w / 2f - selectedCenter)
                        }
                        .padding(horizontal = TabBarContentInset, vertical = TabBarContentInset),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    tabs.forEachIndexed { index, (title, icon, _) ->
                        val active = index == selected
                        // 选中/取消时的标签回弹：新选中从 0.70 弹到 1.0（过冲后回稳），旧选中缩回
                        val pop by animateFloatAsState(
                            targetValue = if (active) 1f else 0f,
                            animationSpec = if (reduceAnimation) {
                                snap()
                            } else {
                                spring(dampingRatio = 0.38f, stiffness = 300f, visibilityThreshold = 0.001f)
                            },
                            label = "tabPop",
                        )
                        val bounceScale = 0.70f + 0.30f * pop
                        val tint by animateColorAsState(
                            targetValue = if (active) ScColors.Primary else ScColors.TextSub,
                            animationSpec = androidx.compose.animation.core.tween(160),
                            label = "tabTint",
                        )
                        val cellInteraction = remember { MutableInteractionSource() }
                        val cellPressed by cellInteraction.collectIsPressedAsState()
                        val pressScale by animateFloatAsState(
                            targetValue = if (cellPressed) 0.92f else 1f,
                            animationSpec = if (reduceAnimation) {
                                snap()
                            } else {
                                spring(dampingRatio = 0.5f, stiffness = 700f)
                            },
                            label = "tabPress",
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                // 去掉按压时的矩形灰色涟漪；按下反馈改由标签轻微缩小承担
                                .clickable(
                                    interactionSource = cellInteraction,
                                    indication = null,
                                ) {
                                    if (folded) {
                                        currentOnExpand()
                                        return@clickable
                                    }
                                    if (active) {
                                        scope.launchReselect(reselectPress)
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    } else {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        currentOnSelect(index)
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                                modifier = Modifier.graphicsLayer {
                                    val e = foldEased(fold.value)
                                    translationY = e * with(densityScope) { 7.dp.toPx() }
                                    alpha = if (active) 1f else (1f - e).coerceIn(0f, 1f)
                                    val press = if (active) reselectPress.value else 1f
                                    scaleX = bounceScale * press * pressScale
                                    scaleY = bounceScale * press * pressScale
                                },
                            ) {
                                ScTabIcon(kind = icon, tint = tint)
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = title,
                                    fontSize = ScType.S10,
                                    lineHeight = 13.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    color = tint,
                                    modifier = Modifier.graphicsLayer {
                                        alpha = (1f - foldEased(fold.value) * 1.7f).coerceIn(0f, 1f)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        // 选中胶囊（玻璃 / 平面兜底共用同一套物理位移）+ 折叠态点击展开热区
        val currentSelected by rememberUpdatedState(selected)
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer { alpha = (1f - foldEased(fold.value)).coerceIn(0f, 1f) },
        ) {
            val fillColor = scSelectionPillFill(appearance, dark)
            Box(
                modifier = Modifier.pillPlacement(
                    center = {
                        Offset(
                            insetPx + (pill.position + 0.5f) * cellPx,
                            circlePx / 2f,
                        )
                    },
                    size = {
                        if (!pill.isFlat) pill.liveSize(restSize, liftedSize) else restSize
                    },
                ),
            ) {
                if (!useGlassPill || glassBackdrop == null || pill.isFlat) {
                    FlatSelectionPill(
                        color = fillColor,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    GlassSelectionPill(
                        motion = pill,
                        fillColor = fillColor,
                        page = glassBackdrop,
                        barGlass = barGlassLayer,
                        tabRow = tabRowLayer,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        // 折叠态：圆形胶囊点击即展开
        if (folded) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .width(TabBarHeight)
                    .height(TabBarHeight)
                    .pointerInput(Unit) {
                        detectTapGestures {
                            currentOnExpand()
                        }
                    },
            )
        }
    }
}

private fun scSelectionPillFill(
    appearance: com.jiangjie.Sonicraft.ui.theme.AppearanceState,
    dark: Boolean,
): Color {
    val clearStyle = appearance.glassStyle == GlassStyle.LIQUID
    val clarity = appearance.glassClarity01()
    val milky = (0.14f + clarity * 0.25f).coerceIn(0.15f, 0.40f)
    return when {
        clearStyle -> if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f)
        dark -> Color.White.copy(alpha = milky)
        else -> Color.Black.copy(alpha = 0.12f)
    }
}

/** 重复点击已选 Tab 的小幅按压回弹。 */
private fun CoroutineScope.launchReselect(
    press: Animatable<Float, *>,
) {
    launch {
        press.animateTo(0.86f, androidx.compose.animation.core.tween(90))
        press.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 620f))
    }
}

/** 导航栏外沿柔和投影（只画在胶囊外侧，内部透明保持玻璃通透）。 */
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


