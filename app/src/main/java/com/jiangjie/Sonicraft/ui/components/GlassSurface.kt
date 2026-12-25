/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft.ui.components

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.jiangjie.Sonicraft.ui.glass.ScGlassRole
import com.jiangjie.Sonicraft.ui.glass.clearGlassSolid
import com.jiangjie.Sonicraft.ui.glass.scApplyGlassEffects
import com.jiangjie.Sonicraft.ui.glass.scBackdropScale
import com.jiangjie.Sonicraft.ui.glass.isLowEndGlassDevice
import com.jiangjie.Sonicraft.ui.glass.scGlassDark
import com.jiangjie.Sonicraft.ui.glass.scOpticalGlassFill
import com.jiangjie.Sonicraft.ui.glass.backdrop.backdrops.LayerBackdrop
import com.jiangjie.Sonicraft.ui.glass.backdrop.drawBackdrop
import com.jiangjie.Sonicraft.ui.theme.AppearanceState
import com.jiangjie.Sonicraft.ui.theme.CurrentAppearance
import com.jiangjie.Sonicraft.ui.theme.GlassBackdrop
import com.jiangjie.Sonicraft.ui.theme.GlassStyle
import com.jiangjie.Sonicraft.ui.theme.LocalGlassBackdrop
import com.jiangjie.Sonicraft.ui.theme.LocalLiquidGlassBackdrop
import com.jiangjie.Sonicraft.ui.theme.ScColors
import kotlin.math.roundToInt

/**
 * 卡片玻璃材质的统一入口。
 *
 * 两套风格：
 * - 毛玻璃（FROST）：降分辨率录制（0.33×）+ 提饱和 + 模糊 + 1dp 边缘高光（无边缘折射）。
 * - 液态玻璃（LIQUID）：整页分辨率采样 + 量化模糊 + 光学边缘透镜（AGSL）+ 边缘高光/光晕 + 主题底色。
 *
 * 无背景录制层 / 关闭玻璃 / 低端 SoC 时自动回落为静态半透明卡面，
 * 不逐卡采样（低端机用预模糊快照）。底部 Tab 栏也复用本入口，保证与卡片立体感一致。
 */
@Composable
fun Modifier.glassSurface(
    fallback: Brush,
    cornerRadius: Dp,
    /** 需要把本表面玻璃导出给子层（如 Tab 栏选中胶囊）时传入导出层。 */
    exportedBackdrop: LayerBackdrop? = null,
): Modifier {
    val appearance = CurrentAppearance.snapshot
    val layerBackdrop = LocalLiquidGlassBackdrop.current
    val dark = scGlassDark()
    val density = LocalDensity.current
    val noise = remember { makeGlassNoise() }
    val radiusPx = with(density) { cornerRadius.toPx() }

    if (layerBackdrop == null || !appearance.glassEnabled) {
        return this.drawBehind {
            drawGlassFinish(fallback, appearance, dark, radiusPx, noise, enabled = appearance.glassEnabled)
        }
    }

    val lowEnd = isLowEndGlassDevice()
    if (lowEnd || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        val snapshot = LocalGlassBackdrop.current
        if (appearance.glassStyle == GlassStyle.FROST && snapshot != null) {
            return snapshotGlassSurface(snapshot, fallback, appearance, dark, cornerRadius, noise)
        }
        return this.drawBehind {
            drawGlassFinish(fallback, appearance, dark, radiusPx, noise, enabled = true)
        }
    }

    if (appearance.reduceDynamicBlur) {
        return this.drawBehind {
            drawGlassFinish(fallback, appearance, dark, radiusPx, noise, enabled = true)
        }
    }

    val shape = RoundedCornerShape(cornerRadius)
    val clearFill = scOpticalGlassFill(appearance, dark, ScGlassRole.Card)
    val onSurface: DrawScope.() -> Unit = {
        if (appearance.glassStyle == GlassStyle.FROST) {
            drawGlassFinish(
                fallback = fallback,
                appearance = appearance,
                dark = dark,
                radiusPx = radiusPx,
                noise = noise,
                enabled = true,
            )
        } else {
            // 光学玻璃：主题底色 + 极淡噪点 + 顶部柔光（100% 通透时柔光同步退场，避免泛白）
            drawRect(clearFill)
            drawRect(
                brush = ShaderBrush(ImageShader(noise, TileMode.Repeated, TileMode.Repeated)),
                alpha = 2f / 255f,
            )
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(
                            alpha = (if (dark) 0.07f else 0.16f) *
                                clearGlassSolid(appearance.glassClarity01()),
                        ),
                        Color.Transparent,
                    ),
                ),
            )
        }
    }

    return this.drawBackdrop(
        backdrop = layerBackdrop,
        shape = { shape },
        effects = { scApplyGlassEffects(appearance, dark, ScGlassRole.Card) },
        highlight = null,
        shadow = null,
        exportedBackdrop = exportedBackdrop,
        onDrawSurface = onSurface,
        backdropScale = scBackdropScale(appearance),
    )
}

/**
 * 毛玻璃：采样预模糊快照（GlassBackdrop，降采样 + box blur），替代逐卡 drawLayer 采样。
 * drawImage 单次纹理采样远低于 drawBackdrop 的 drawLayer，是中低端流畅的关键。
 * 天花板：快照是静态的（背景壁纸/纹理），不折射滚动内容。
 */
@Composable
private fun Modifier.snapshotGlassSurface(
    snapshot: GlassBackdrop,
    fallback: Brush,
    appearance: AppearanceState,
    dark: Boolean,
    cornerRadius: Dp,
    noise: ImageBitmap,
    withVeil: Boolean = true,
): Modifier {
    val radiusPx = with(LocalDensity.current) { cornerRadius.toPx() }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val saturationFilter = remember(dark) {
        ColorFilter.colorMatrix(
            ColorMatrix().apply { setToSaturation(if (dark) 1.35f else 0.95f) },
        )
    }
    return this
        .onGloballyPositioned { origin = it.positionInRoot() }
        .drawBehind {
            val bmp = snapshot.image
            val sw = (size.width / snapshot.viewWidthPx.toFloat() * bmp.width)
                .roundToInt().coerceIn(1, bmp.width)
            val sh = (size.height / snapshot.viewHeightPx.toFloat() * bmp.height)
                .roundToInt().coerceIn(1, bmp.height)
            val zoom = 1.06f
            val srcW = (sw * zoom).roundToInt().coerceIn(1, bmp.width)
            val srcH = (sh * zoom).roundToInt().coerceIn(1, bmp.height)
            val cx = (origin.x + size.width / 2f) / snapshot.viewWidthPx.toFloat() * bmp.width
            val cy = (origin.y + size.height / 2f) / snapshot.viewHeightPx.toFloat() * bmp.height
            val srcX = (cx - srcW / 2f).roundToInt().coerceIn(0, bmp.width - srcW)
            val srcY = (cy - srcH / 2f).roundToInt().coerceIn(0, bmp.height - srcH)
            drawImage(
                image = bmp,
                srcOffset = IntOffset(srcX, srcY),
                srcSize = IntSize(srcW, srcH),
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                colorFilter = saturationFilter,
            )
            if (withVeil) {
                val tintAlpha = ((if (dark) 0.40f else 0.42f) - 0.22f * appearance.glassClarityBias())
                    .coerceIn(0.18f, 0.62f)
                drawRect(ScColors.Page.copy(alpha = tintAlpha))
                if (!dark) {
                    drawRect(Color.White.copy(alpha = 0.05f))
                }
            }
            drawGlassFinish(fallback, appearance, dark, radiusPx, noise, enabled = true)
        }
}

/** 主题遮罩 + 浅色奶白层（卡片采样后与 Tab 栏共用同一层） */
internal fun DrawScope.drawGlassVeil(appearance: AppearanceState, dark: Boolean, scrimAlpha: Float) {
    if (scrimAlpha > 0f) {
        drawRect(ScColors.Page.copy(alpha = scrimAlpha))
    }
    if (!dark) {
        drawRect(Color.White.copy(alpha = appearance.glassMilkAlpha()))
    }
}

/**
 * 玻璃材质收尾层（弹窗静态回退 / 快照采样 / 弱设备共用）：
 * 原半透明卡面 brush → 噪点(2/255) → 顶部高光 → 深色底部阴影 → 1dp 边缘高光。
 */
internal fun DrawScope.drawGlassFinish(
    fallback: Brush,
    appearance: AppearanceState,
    dark: Boolean,
    radiusPx: Float,
    noise: ImageBitmap,
    enabled: Boolean,
    edgeHighlight: Boolean = true,
) {
    drawRect(brush = fallback)

    if (enabled) {
        drawRect(
            brush = ShaderBrush(ImageShader(noise, TileMode.Repeated, TileMode.Repeated)),
            alpha = 2f / 255f,
        )
        val clar = appearance.glassClarityBias()
        drawRect(
            brush = Brush.verticalGradient(
                listOf(
                    Color.White.copy(
                        alpha = if (dark) 0.085f else (
                            0.20f + clar.coerceAtLeast(0f) * 0.075f +
                                clar.coerceAtMost(0f) * 0.05f
                            ).coerceIn(0.15f, 0.275f),
                    ),
                    Color.Transparent,
                ),
            ),
        )
        if (dark) {
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.08f),
                    ),
                ),
            )
        }
    }

    val clarEdge = appearance.glassClarityBias()
    if (edgeHighlight) drawRoundRect(
        brush = Brush.linearGradient(
            listOf(
                Color.White.copy(
                    alpha = if (dark) 0.16f else (
                        0.80f + clarEdge.coerceAtLeast(0f) * 0.12f +
                            clarEdge.coerceAtMost(0f) * 0.08f
                        ).coerceIn(0.72f, 0.92f),
                ),
                Color.White.copy(
                    alpha = if (dark) 0.04f else (
                        0.20f + clarEdge.coerceAtLeast(0f) * 0.06f +
                            clarEdge.coerceAtMost(0f) * 0.04f
                        ).coerceIn(0.16f, 0.26f),
                ),
            ),
        ),
        cornerRadius = CornerRadius(radiusPx),
        style = Stroke(width = 1.dp.toPx()),
    )
}

internal fun makeGlassNoise(): ImageBitmap {
    val size = 64
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val px = IntArray(size * size)
    val random = java.util.Random(20261218)
    for (i in px.indices) {
        val v = random.nextInt(256)
        px[i] = (v shl 24) or 0xFFFFFF
    }
    bmp.setPixels(px, 0, size, 0, 0, size, size)
    return bmp.asImageBitmap()
}
