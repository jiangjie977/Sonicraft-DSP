/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft.ui.components

import android.graphics.Bitmap
import android.os.Build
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.jiangjie.Sonicraft.ui.theme.AppearanceState
import com.jiangjie.Sonicraft.ui.theme.CurrentAppearance
import com.jiangjie.Sonicraft.ui.theme.LocalGlassBackdrop
import com.jiangjie.Sonicraft.ui.theme.ScColors
import kotlin.math.roundToInt

/**
 * 玻璃卡面材质层（听汐式，Compose 实现）。
 *
 * 保留原有毛玻璃：背景层 BlurEffect + 卡片半透明令牌仍生效；本 Modifier 只补材质：
 * 1) 从预模糊背景快照按卡片窗口位置裁一小块（1.06 主折射）
 * 2) 提饱和（浅 0.95 / 深 1.35）
 * 3) 叠当前主题遮罩 + 浅色奶白层（与 Theme 文字/卡面亮度同一口径）
 * 4) 原半透明卡面 brush（深色/浅色 alpha 由 appearance 自动决定）
 * 5) 极淡噪点 + 顶部高光 + 底部阴影 + 1dp 内边缘高光
 *
 * 天花板：快照是静态背景，卡片不折射滚动中的其它 UI；无快照时回落原背景 brush。
 */
@Composable
fun Modifier.glassSurface(
    fallback: Brush,
    cornerRadius: Dp,
): Modifier {
    val backdrop = LocalGlassBackdrop.current
    val appearance = CurrentAppearance.snapshot
    val enabled = appearance.glassEnabled && backdrop != null
    val dark = ScColors.Page.red < 0.3f
    val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val scrimAlpha = if (enabled) appearance.scrimAlpha(dark, canBlur) else 0f

    var origin by remember { mutableStateOf(Offset.Zero) }
    val noise = remember { makeGlassNoise() }
    // 浅色：轻微降饱和 + 奶白层 = 干净磨砂；深色保留 1.35 提饱和增强色泽
    val saturationFilter = remember(dark) {
        ColorFilter.colorMatrix(
            ColorMatrix().apply { setToSaturation(if (dark) 1.35f else 0.95f) },
        )
    }

    return this
        .onGloballyPositioned { origin = it.positionInRoot() }
        .drawBehind {
            val r = cornerRadius.toPx()
            if (enabled && backdrop != null) {
                val bmp = backdrop.image
                val sw = (size.width / backdrop.viewWidthPx.toFloat() * bmp.width)
                    .roundToInt().coerceAtLeast(1).coerceAtMost(bmp.width)
                val sh = (size.height / backdrop.viewHeightPx.toFloat() * bmp.height)
                    .roundToInt().coerceAtLeast(1).coerceAtMost(bmp.height)

                // 1) 预模糊背景采样（主折射 1.06）：以卡片中心为基准放大 6%，
                // 源尺寸同步 ×zoom；原实现只把源矩形往左上挪了 3%，会与身后背景错位出重影。
                val zoom = 1.06f
                val srcW = (sw * zoom).roundToInt().coerceIn(1, bmp.width)
                val srcH = (sh * zoom).roundToInt().coerceIn(1, bmp.height)
                val cx = (origin.x + size.width / 2f) / backdrop.viewWidthPx.toFloat() * bmp.width
                val cy = (origin.y + size.height / 2f) / backdrop.viewHeightPx.toFloat() * bmp.height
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
                // 2) 主题遮罩 + 浅色奶白层
                drawGlassVeil(appearance, dark, scrimAlpha)
            }

            // 3) 原半透明卡面 + 噪点/高光/阴影/边缘高光
            drawGlassFinish(fallback, appearance, dark, r, noise, enabled)
        }
}

/** 主题遮罩 + 浅色奶白层（卡片采样后与 Tab 栏真 backdrop 后共用同一层） */
internal fun DrawScope.drawGlassVeil(appearance: AppearanceState, dark: Boolean, scrimAlpha: Float) {
    if (scrimAlpha > 0f) {
        drawRect(ScColors.Page.copy(alpha = scrimAlpha))
    }
    if (!dark) {
        drawRect(Color.White.copy(alpha = appearance.glassMilkAlpha()))
    }
}

/**
 * 玻璃材质收尾层（卡片 / Tab 栏共用）：
 * 原半透明卡面 brush → 噪点(2/255) → 顶部高光 → 深色底部阴影 → 1dp 边缘高光。
 * 圆角由调用方 clip(shape) 完成；`enabled=false` 时只画不透卡面 brush + 边缘。
 */
internal fun DrawScope.drawGlassFinish(
    fallback: Brush,
    appearance: AppearanceState,
    dark: Boolean,
    radiusPx: Float,
    noise: ImageBitmap,
    enabled: Boolean,
) {
    drawRect(brush = fallback)

    if (enabled) {
        // 极淡噪点（听汐 alpha 2/255）
        drawRect(
            brush = ShaderBrush(ImageShader(noise, TileMode.Repeated, TileMode.Repeated)),
            alpha = 2f / 255f,
        )
        // 顶部高光 + 底部阴影（弱于听汐，避免压过主题色）；
        // 浅色高光随通透度略增，让更透时仍保持清亮光泽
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
        // 底部阴影只给深色：浅色叠黑影是发灰发脏的主要来源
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

    // 1dp 内边缘高光
    val clarEdge = appearance.glassClarityBias()
    drawRoundRect(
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
