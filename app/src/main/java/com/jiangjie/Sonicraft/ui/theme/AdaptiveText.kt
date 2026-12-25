/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 背景照片亮度采样器：把照片降采样成小亮度网格，按屏幕坐标查询当前区域的感知亮度 0..1。
 *
 * 仅用于「背景模糊 0% + 液态玻璃 + 自定义照片」时的文字实时反色：
 * 背景无模糊、无遮罩，卡片又完全通透，文字必须跟随脚下像素的明暗切换深/浅。
 *
 * 天花板：亮度网格最长边固定 64 格，每次按容器中心与上下四分点三点加权采样；
 * 卡片跨越极陡的亮暗边界时仍按一个色值显示（不做逐像素文字反色）。
 * 升级路径：若要逐字反色，需改用 RenderNode + BlendMode.Difference，代价是每文字一层离屏合成。
 */
class BackdropLumaSampler(
    private val lumaGrid: FloatArray,
    private val gridW: Int,
    private val gridH: Int,
    private val viewW: Int,
    private val viewH: Int,
    private val imgW: Int,
    private val imgH: Int,
) {
    /** 查询屏幕（窗口）坐标处的背景感知亮度 0..1，按 ContentScale.Crop 映射到照片。 */
    fun lumaAt(x: Float, y: Float): Float {
        if (gridW <= 0 || gridH <= 0 || viewW <= 0 || viewH <= 0) return 0.5f
        val scale = max(viewW.toFloat() / imgW, viewH.toFloat() / imgH)
        val dx = (viewW - imgW * scale) / 2f
        val dy = (viewH - imgH * scale) / 2f
        val gx = ((x - dx) / scale / imgW * gridW).toInt().coerceIn(0, gridW - 1)
        val gy = ((y - dy) / scale / imgH * gridH).toInt().coerceIn(0, gridH - 1)
        return lumaGrid[gy * gridW + gx]
    }

    /**
     * 取容器中心与上下四分点的亮度，按「偏暗加权」合成（0.55×最暗 + 0.45×均值）。
     * 背景模糊 0% 时照片亮暗交错，只要卡内存在明显暗区就优先浅色字，可读性优于纯均值。
     */
    fun lumaForRegion(x: Float, y: Float, w: Float, h: Float): Float {
        val a = lumaAt(x + w / 2f, y + h * 0.5f)
        val b = lumaAt(x + w / 2f, y + h * 0.25f)
        val c = lumaAt(x + w / 2f, y + h * 0.75f)
        return minOf(a, b, c) * 0.55f + (a + b + c) / 3f * 0.45f
    }

    companion object {
        /** 降采样解码并在 IO 线程计算亮度网格；失败返回 null，文字色自动回落全局调色板。 */
        fun fromPhoto(context: Context, path: String, viewSize: IntSize): BackdropLumaSampler? {
            if (viewSize.width <= 0 || viewSize.height <= 0) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            val imgW = bounds.outWidth
            val imgH = bounds.outHeight
            if (imgW <= 0 || imgH <= 0) return null
            val longEdge = maxOf(imgW, imgH)
            var sample = 1
            while (longEdge / (sample * 2) >= 64) sample *= 2
            val bmp = BitmapFactory.decodeFile(
                path,
                BitmapFactory.Options().apply { inSampleSize = sample },
            ) ?: return null
            val w = bmp.width
            val h = bmp.height
            val px = IntArray(w * h)
            bmp.getPixels(px, 0, w, 0, 0, w, h)
            bmp.recycle()
            val grid = FloatArray(w * h) { i ->
                val c = px[i]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                (0.2126f * r + 0.7152f * g + 0.0722f * b) / 255f
            }
            return BackdropLumaSampler(grid, w, h, viewSize.width, viewSize.height, imgW, imgH)
        }
    }
}

val LocalBackdropLuma = compositionLocalOf<BackdropLumaSampler?> { null }

/**
 * 状态栏图标是否应为深色（光图标 = false，暗图标 = true）。
 * 由 ScAppBackground 按状态栏背后实际背景亮度（照片 + 遮罩）实时写入，
 * MainActivity 读取后设置 WindowInsetsController.isAppearanceLightStatusBars。
 * 天花板：自定义照片用亮度网格顶部 28dp 处三点采样；不同机型状态栏高度 24~36dp，
 * 极端窄状态栏或顶部骤变照片可能误判，升级路径改用 WindowInsets.statusBars.getTop 精确取高。
 */
object StatusBarBrightness {
    val lightIcons = mutableStateOf(true)
}

/** 需要按脚下背景反色的语义角色（按角色取值，避免颜色反查被主题动态色打乱）。 */
enum class ScAdaptiveRole { Main, Sub, Muted, Primary, PrimaryLight, PrimaryDark, KnobTeal }

/** 当前容器的自适应文字色（null = 不启用反色，沿用全局 ScColors）。 */
data class AdaptiveTextColors(
    val main: Color,
    val sub: Color,
    val muted: Color,
    val primary: Color,
    val primaryLight: Color,
    val primaryDark: Color,
    val knobTeal: Color,
) {
    fun resolve(role: ScAdaptiveRole): Color = when (role) {
        ScAdaptiveRole.Main -> main
        ScAdaptiveRole.Sub -> sub
        ScAdaptiveRole.Muted -> muted
        ScAdaptiveRole.Primary -> primary
        ScAdaptiveRole.PrimaryLight -> primaryLight
        ScAdaptiveRole.PrimaryDark -> primaryDark
        ScAdaptiveRole.KnobTeal -> knobTeal
    }
}

val LocalAdaptiveText = compositionLocalOf<AdaptiveTextColors?> { null }

/**
 * 由背景亮度推导文字色：亮底用深字、暗底用浅字，0.50~0.66 区间平滑过渡防闪变。
 * 独立高对比色板（不复用当前主题中性色），因为照片模式下全局 ScColors 已按整图亮度
 * 做过一次适配，再以它为基准会与局部亮度互相抵消。
 * 品牌色保留当前配色色相，按明暗向白/黑靠拢保证对比度。
 */
private fun adaptiveColorsForLuma(luma: Float): AdaptiveTextColors {
    // t=0 暗背景（浅字），t=1 亮背景（深字）
    val t = ((luma - 0.50f) / 0.16f).coerceIn(0f, 1f)
    val p = CurrentPalette.snapshot
    val onDarkMain = Color(0xFFF2F8F8)
    val onDarkSub = Color(0xFFCFDCDD)
    val onDarkMuted = Color(0xFFB5C6C9)
    val onLightMain = Color(0xFF122022)
    val onLightSub = Color(0xFF3A4C50)
    val onLightMuted = Color(0xFF55686D)
    fun accent(base: Color, toWhite: Float, toBlack: Float): Color = androidx.compose.ui.graphics.lerp(
        androidx.compose.ui.graphics.lerp(base, Color.White, toWhite),
        androidx.compose.ui.graphics.lerp(base, Color.Black, toBlack),
        t,
    )
    return AdaptiveTextColors(
        main = androidx.compose.ui.graphics.lerp(onDarkMain, onLightMain, t),
        sub = androidx.compose.ui.graphics.lerp(onDarkSub, onLightSub, t),
        muted = androidx.compose.ui.graphics.lerp(onDarkMuted, onLightMuted, t),
        primary = accent(p.primary, 0.40f, 0.34f),
        primaryLight = accent(p.primaryLight, 0.32f, 0.30f),
        primaryDark = accent(p.primaryDark, 0.48f, 0.36f),
        knobTeal = accent(p.knobTeal, 0.38f, 0.32f),
    )
}

/** 启用时返回当前容器的自适应反色；未启用时返回当前主题的对应语义色。 */
@Composable
fun adaptiveText(role: ScAdaptiveRole): Color {
    val local = LocalAdaptiveText.current
    if (local != null) return local.resolve(role)
    val p = CurrentPalette.snapshot
    return when (role) {
        ScAdaptiveRole.Main -> p.textMain
        ScAdaptiveRole.Sub -> p.textSub
        ScAdaptiveRole.Muted -> p.textMuted
        ScAdaptiveRole.Primary -> p.primary
        ScAdaptiveRole.PrimaryLight -> p.primaryLight
        ScAdaptiveRole.PrimaryDark -> p.primaryDark
        ScAdaptiveRole.KnobTeal -> p.knobTeal
    }
}

/**
 * 局部反色作用域：仅在「背景模糊 0% + 液态玻璃 + 自定义照片」下按所在位置采样背景亮度，
 * 对子树提供 [LocalAdaptiveText]。可直接替代普通 Box 使用，不改变布局。
 */
@Composable
fun AdaptiveTextScope(
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    val appearance = CurrentAppearance.snapshot
    val sampler = LocalBackdropLuma.current
    val enabled = sampler != null &&
        appearance.glassEnabled &&
        appearance.glassStyle == GlassStyle.LIQUID &&
        appearance.blur <= 0f &&
        appearance.bgMode == BgMode.PHOTO
    var bounds by remember { mutableStateOf<FloatArray?>(null) }
    val track = if (enabled) Modifier.onGloballyPositioned { c ->
        val pos = c.positionInWindow()
        val s = c.size
        val next = floatArrayOf(pos.x, pos.y, s.width.toFloat(), s.height.toFloat())
        val old = bounds
        if (old == null || old.size != 4 ||
            kotlin.math.abs(old[0] - next[0]) > 2f ||
            kotlin.math.abs(old[1] - next[1]) > 2f ||
            kotlin.math.abs(old[2] - next[2]) > 2f ||
            kotlin.math.abs(old[3] - next[3]) > 2f
        ) {
            bounds = next
        }
    } else Modifier
    val b = bounds
    val s = sampler
    val adaptive = if (enabled && b != null && s != null) {
        // 量化到 0.04 亮度阶梯防抖：滚动时不至于每像素重组整棵子树
        val raw = s.lumaForRegion(b[0], b[1], b[2], b[3])
        val quantized = (raw * 25f).roundToInt() / 25f
        adaptiveColorsForLuma(quantized)
    } else null
    androidx.compose.foundation.layout.Box(
        modifier = modifier.then(track),
        contentAlignment = contentAlignment,
    ) {
        CompositionLocalProvider(LocalAdaptiveText provides adaptive) {
            content()
        }
    }
}

/** 在 ScAppBackground 中按当前照片与视口尺寸构建亮度采样器（IO 线程，仅照片模式）。 */
@Composable
internal fun rememberBackdropLumaSampler(viewSize: IntSize): BackdropLumaSampler? {
    val context = LocalContext.current
    val appearance = CurrentAppearance.snapshot
    val path = appearance.photoPath
    val sampler by produceState<BackdropLumaSampler?>(
        initialValue = null,
        path,
        appearance.bgMode,
        viewSize,
    ) {
        value = withContext(Dispatchers.IO) {
            if (appearance.bgMode == BgMode.PHOTO && path != null) {
                BackdropLumaSampler.fromPhoto(context, path, viewSize)
            } else {
                null
            }
        }
    }
    return sampler
}
