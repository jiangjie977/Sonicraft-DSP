/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 弹窗采样的背景快照。
 *
 * 思路：背景一次性降采样 + box blur 成静态位图，**弹窗**按自身在窗口中的
 * 位置从这张图裁一小块，避免每次弹窗做实时模糊。卡片不消费快照（直接半透明透出
 * `ScAppBackground` 已模糊的背景层）；Tab 栏走内容层真 backdrop，也不消费快照。
 *
 * 天花板：快照是静态的，弹窗透出的是背景纹理/照片，不折射身后页面内容；
 * 若将来要真·动态折射，需要 GraphicsLayer.record + BlurEffect（高开销，不建议）。
 */
data class GlassBackdrop(
    val image: ImageBitmap,
    /** 生成快照时根视图的像素尺寸（用于卡片坐标 → 快照坐标换算） */
    val viewWidthPx: Int,
    val viewHeightPx: Int,
)

val LocalGlassBackdrop = compositionLocalOf<GlassBackdrop?> { null }

/** backdrop 库的背景录制层（LayerBackdrop），卡片磨砂采样用；非毛玻璃时为 null。 */
val LocalLiquidGlassBackdrop = compositionLocalOf<com.jiangjie.Sonicraft.ui.glass.backdrop.backdrops.LayerBackdrop?> { null }

/**
 * 全局背景快照持有者（Compose State）。
 * Dialog 是独立窗口子组合，部分场景取不到 CompositionLocal（实测弹窗里
 * LocalGlassBackdrop 为 null → 误走不透明兜底、浅色弹窗发白），弹窗等窗口外消费方
 * 用 `LocalGlassBackdrop.current ?: GlassBackdropHolder.current.value` 兜底。
 */
object GlassBackdropHolder {
    val current = mutableStateOf<GlassBackdrop?>(null)
}

object GlassBackdropStore {
    private const val MAX_WIDTH = 540

    /** 卡片玻璃底的最低雾化半径（dp 等效，不随「模糊强度」降到 0） */
    private const val MIN_CARD_FROST_DP = 12f

    /**
     * 生成快照；在 IO 线程调用。遮罩（dim）不在此处合成，由卡片绘制时按当前 appearance
     * 叠加，避免拖动暗化滑杆时反复重建位图。
     */
    fun create(
        context: Context,
        appearance: AppearanceState,
        dark: Boolean,
        viewW: Int,
        viewH: Int,
    ): GlassBackdrop? = runCatching {
        if (viewW <= 0 || viewH <= 0) return null
        val scale = MAX_WIDTH.toFloat() / viewW.toFloat()
        val w = MAX_WIDTH.coerceAtMost(viewW)
        val h = max(1, (viewH * scale).roundToInt())
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val pageArgb = ScColors.Page.toArgb()
        when (appearance.bgMode) {
            BgMode.NONE -> canvas.drawColor(pageArgb)
            BgMode.BUILTIN -> {
                canvas.drawColor(pageArgb)
                val tile = BitmapFactory.decodeResource(context.resources, appearance.texture.drawableRes(dark))
                if (tile != null) {
                    val shader = BitmapShader(tile, android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT)
                    val p = Paint().apply { this.shader = shader }
                    canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
                }
            }
            BgMode.PHOTO -> {
                val path = appearance.photoPath
                val src = if (path != null) {
                    runCatching { decodeSampledPhoto(path, w, h) }.getOrNull()
                } else {
                    null
                }
                if (src != null) {
                    val s = max(w.toFloat() / src.width, h.toFloat() / src.height)
                    val dx = (w - src.width * s) / 2f
                    val dy = (h - src.height * s) / 2f
                    val m = Matrix().apply { setScale(s, s); postTranslate(dx, dy) }
                    canvas.drawBitmap(src, m, null)
                    src.recycle()
                } else {
                    canvas.drawColor(pageArgb)
                }
            }
        }

        // 快照雾化半径只由卡片雾化参数 frost 决定（frost × 32dp，独立于背景模糊 blur），
        // 按快照宽度比例换算：radiusSnapshot = effectiveDp × density × (w / viewW)。
        // 最低雾化 12dp 兜底：frost=0 时弹窗也不会把清晰花瓣/文字等照片细节
        // 直接漏进玻璃面——否则落花区像残留、平滑绿底区看不出，观感不一致
        //（2026-12-19 实机反馈）。
        val density = context.resources.displayMetrics.density
        val effectiveDp = maxOf(appearance.frost.coerceIn(0f, 1f) * 24f, MIN_CARD_FROST_DP)
        val radius = (effectiveDp * density * (w.toFloat() / viewW.toFloat())).roundToInt()
        if (radius >= 1 && appearance.glassEnabled) {
            val pixels = IntArray(w * h)
            bmp.getPixels(pixels, 0, w, 0, 0, w, h)
            boxBlur(pixels, w, h, radius)
            bmp.setPixels(pixels, 0, w, 0, 0, w, h)
        }
        GlassBackdrop(bmp.asImageBitmap(), viewW, viewH)
    }.getOrNull()

    /**
     * 按快照目标尺寸降采样解码照片（inSampleSize 取 2 的幂，解码结果两边都 ≥ 目标，
     * 保证后续 center-crop 不放大）。快照只有 540px 宽，原尺寸解码几千像素的照片
     * 纯属浪费——拖动 frost 滑杆时每次重建都要全尺寸解码一遍（jank + 内存 churn）。
     */
    private fun decodeSampledPhoto(path: String, reqW: Int, reqH: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= reqW &&
            bounds.outHeight / (sample * 2) >= reqH
        ) {
            sample *= 2
        }
        return BitmapFactory.decodeFile(
            path,
            BitmapFactory.Options().apply { inSampleSize = sample },
        )
    }

    /**
     * 三遍可分离 box blur（水平 + 垂直），近似高斯；纯 Java，无 API 依赖。
     * 半径按快照尺寸计算出来可达 ~30px；上限按短边 1/4 夹住，避免大半径退化。
     */
    private fun boxBlur(px: IntArray, w: Int, h: Int, radius: Int) {
        val r = radius.coerceIn(1, (minOf(w, h) / 4).coerceAtLeast(1))
        val tmp = IntArray(px.size)
        for (pass in 0 until 3) {
            // horizontal
            for (y in 0 until h) {
                val row = y * w
                var sr = 0; var sg = 0; var sb = 0
                for (x in -r..r) {
                    val c = px[row + x.coerceIn(0, w - 1)]
                    sr += (c shr 16) and 0xFF; sg += (c shr 8) and 0xFF; sb += c and 0xFF
                }
                val n = 2 * r + 1
                for (x in 0 until w) {
                    tmp[row + x] = (0xFF000000.toInt()) or ((sr / n) shl 16) or ((sg / n) shl 8) or (sb / n)
                    if (x < w - 1) {
                        // 边缘 clamp：原实现 x-r 在左侧为负直接越界（整个快照生成失败）
                        val add = px[row + (x + r + 1).coerceIn(0, w - 1)]
                        val sub = px[row + (x - r).coerceIn(0, w - 1)]
                        sr += ((add shr 16) and 0xFF) - ((sub shr 16) and 0xFF)
                        sg += ((add shr 8) and 0xFF) - ((sub shr 8) and 0xFF)
                        sb += (add and 0xFF) - (sub and 0xFF)
                    }
                }
            }
            // vertical
            for (x in 0 until w) {
                var sr = 0; var sg = 0; var sb = 0
                for (y in -r..r) {
                    val c = tmp[y.coerceIn(0, h - 1) * w + x]
                    sr += (c shr 16) and 0xFF; sg += (c shr 8) and 0xFF; sb += c and 0xFF
                }
                val n = 2 * r + 1
                for (y in 0 until h) {
                    px[y * w + x] = (0xFF000000.toInt()) or ((sr / n) shl 16) or ((sg / n) shl 8) or (sb / n)
                    if (y < h - 1) {
                        val add = tmp[(y + r + 1).coerceIn(0, h - 1) * w + x]
                        val sub = tmp[(y - r).coerceIn(0, h - 1) * w + x]
                        sr += ((add shr 16) and 0xFF) - ((sub shr 16) and 0xFF)
                        sg += ((add shr 8) and 0xFF) - ((sub shr 8) and 0xFF)
                        sb += (add and 0xFF) - (sub and 0xFF)
                    }
                }
            }
        }
    }
}
