/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft.ui.components

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jiangjie.Sonicraft.ui.theme.AppearanceState
import com.jiangjie.Sonicraft.ui.theme.CurrentAppearance
import com.jiangjie.Sonicraft.ui.theme.ScColors

/**
 * 玻璃卡面材质层（听汐式，Compose 实现）。
 *
 * 卡片**不贴背景快照**：背景层 BlurEffect（API 31+）+ 卡片半透明令牌直接透出
 * 已模糊/提饱和的背景，本 Modifier 只补材质收尾：
 * 1) 浅色奶白层（scrim 传 0：背景层已叠过遮罩，卡片再叠会发闷）
 * 2) 原半透明卡面 brush（深色/浅色 alpha 由 appearance 自动决定）
 * 3) 极淡噪点 + 顶部高光 + 深色底部阴影 + 1dp 内边缘高光
 *
 * 天花板：卡片不折射滚动中的其它 UI（只有 Tab 栏走真 backdrop）；
 * 预模糊快照（GlassBackdrop）现仅供弹窗采样，与本层无关。
 */
@Composable
fun Modifier.glassSurface(
    fallback: Brush,
    cornerRadius: Dp,
): Modifier {
    val appearance = CurrentAppearance.snapshot
    val enabled = appearance.glassEnabled
    val dark = ScColors.Page.red < 0.3f

    val noise = remember { makeGlassNoise() }

    return this
        .drawBehind {
            val r = cornerRadius.toPx()
            if (enabled) {
                // 卡片不贴快照，直接半透明透出背景层（背景层已用「模糊强度」实时模糊 + 提饱和）。
                // scrim 传 0：背景层已叠过遮罩，卡片再叠会发闷。
                drawGlassVeil(appearance, dark, 0f)
            }

            // 半透明卡面 + 噪点/高光/阴影/边缘高光（保留 B 的玻璃质感）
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
