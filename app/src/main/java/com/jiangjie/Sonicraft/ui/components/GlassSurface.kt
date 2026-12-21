/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft.ui.components

import android.graphics.Bitmap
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import com.jiangjie.Sonicraft.ui.theme.AppearanceState
import com.jiangjie.Sonicraft.ui.theme.CurrentAppearance
import com.jiangjie.Sonicraft.ui.theme.GlassStyle
import com.jiangjie.Sonicraft.ui.theme.LocalLiquidGlassBackdrop
import com.jiangjie.Sonicraft.ui.theme.ScColors
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.drawPlainBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow

/**
 * 玻璃卡面材质层（Compose 实现）。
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
    val layerBackdrop = LocalLiquidGlassBackdrop.current
    val enabled = appearance.glassEnabled && layerBackdrop != null
    val dark = ScColors.Page.red < 0.3f
    val density = LocalDensity.current
    // 中心点光源：光源在屏幕中心，卡片暗部朝「远离光源」（背光）方向发散。
    // 屏幕中心用屏幕 dp 折算成 px（近似，状态栏/导航栏偏移可忽略，不影响明暗方向观感）。
    val config = LocalConfiguration.current
    val screenCenter = with(density) {
        Offset(config.screenWidthDp.dp.toPx() / 2f, config.screenHeightDp.dp.toPx() / 2f)
    }
    // 卡片中心（root 坐标），滚动/布局时由 onGloballyPositioned 更新
    var cardCenter by remember { mutableStateOf(Offset.Zero) }
    // 卡片磨砂 = frost × 32dp（独立于背景模糊 blur）；非毛玻璃时为 0
    val frostPx = with(density) { (appearance.frost.coerceIn(0f, 1f) * 32f).dp.toPx() }
    // 液态玻璃：极轻磨砂（1dp）+ 强折射（立体感），区别于毛玻璃的重度磨砂；参数固定
    val liqBlurPx = with(density) { 1f.dp.toPx() }
    val liqLensPx = with(density) { 18f.dp.toPx() }
    val liqLensZoomPx = with(density) { 45f.dp.toPx() }

    val noise = remember { makeGlassNoise() }

    if (layerBackdrop == null) {
        // 无背景录制层（弹窗等独立窗口 / 非毛玻璃）：回落不透明卡面
        return this.drawBehind {
            drawGlassFinish(fallback, appearance, dark, cornerRadius.toPx(), noise, enabled)
        }
    }

    val shape = RoundedCornerShape(cornerRadius)
    // 液态玻璃卡面更通透：半透明卡面 alpha 降到 55%
    val liqFallback = Brush.verticalGradient(
        listOf(
            ScColors.CardTop.copy(alpha = ScColors.CardTop.alpha * 0.55f),
            ScColors.CardBottom.copy(alpha = ScColors.CardBottom.alpha * 0.55f),
        ),
    )
    val onSurface: DrawScope.() -> Unit = {
        // 半透明卡面 + 噪点/高光/阴影/边缘高光（保留玻璃质感）
        drawGlassFinish(
            if (appearance.glassStyle == GlassStyle.LIQUID) liqFallback else fallback,
            appearance, dark, cornerRadius.toPx(), noise, enabled,
        )
    }
    // 中心点光源内阴影：暗部朝「远离屏幕中心」的方向发散，强度 8dp、alpha 0.16（比固定底影轻）。
    val innerShadow: () -> InnerShadow = {
        val d = cardCenter - screenCenter
        val len = d.getDistance()
        val dir = if (len > 1f) Offset(d.x / len, d.y / len) else Offset(0f, 1f)
        // InnerShadow 的 offset 是「挖孔偏移」：阴影落在 offset 反方向，
        // 故 offset 取 -dir，暗部才落在 dir（背光，即远离光源）一侧。
        InnerShadow(
            radius = 10.dp,
            offset = DpOffset((-dir.x * 8f).dp, (-dir.y * 8f).dp),
            color = Color.Black.copy(alpha = 0.16f),
        )
    }
    return if (appearance.glassStyle == GlassStyle.LIQUID) {
        // 液态玻璃：折射（lens）+ 小模糊 + 高光 + 中心点光源内阴影
        this
            .onGloballyPositioned { coords ->
                val sz = coords.size
                cardCenter = coords.positionInRoot() + Offset(sz.width / 2f, sz.height / 2f)
            }
            .drawBackdrop(
                backdrop = layerBackdrop,
                shape = { shape },
                effects = {
                    if (enabled) {
                        blur(liqBlurPx)
                        lens(liqLensPx, liqLensZoomPx)
                    }
                },
                highlight = { Highlight(1.dp) },
                innerShadow = innerShadow,
                onDrawSurface = onSurface,
            )
    } else {
        // 毛玻璃：磨砂
        this.drawPlainBackdrop(
            backdrop = layerBackdrop,
            shape = { shape },
            effects = {
                if (enabled && frostPx > 0f) {
                    blur(frostPx)
                }
            },
            onDrawSurface = onSurface,
        )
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
        // 极淡噪点（alpha 2/255）
        drawRect(
            brush = ShaderBrush(ImageShader(noise, TileMode.Repeated, TileMode.Repeated)),
            alpha = 2f / 255f,
        )
        // 顶部高光 + 底部阴影（强度收着，避免压过主题色）；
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
