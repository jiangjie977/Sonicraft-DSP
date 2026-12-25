/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft.ui.theme

import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.jiangjie.Sonicraft.R
import com.jiangjie.Sonicraft.ui.glass.backdrop.backdrops.layerBackdrop
import com.jiangjie.Sonicraft.ui.glass.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 内置纹理资源映射（drawable-nodpi；256~512px 可平铺 WebP，深/浅自动配对） */
fun BgTexture.drawableRes(dark: Boolean): Int = when (this) {
    BgTexture.PAPER -> if (dark) R.drawable.tex_paper_dark else R.drawable.tex_paper_light
    BgTexture.CLOTH -> if (dark) R.drawable.tex_cloth_dark else R.drawable.tex_cloth_light
    BgTexture.WOVEN -> if (dark) R.drawable.tex_woven_dark else R.drawable.tex_woven_light
    BgTexture.CLOUD -> if (dark) R.drawable.tex_cloud_dark else R.drawable.tex_cloud_light
    BgTexture.STARS -> if (dark) R.drawable.tex_stars_dark else R.drawable.tex_stars_light
    BgTexture.DIAGONAL -> if (dark) R.drawable.tex_diagonal_dark else R.drawable.tex_diagonal_light
}

/** 可平铺纹理填充（背景层与外观页缩略图共用；无缝平铺依赖资源本身可平铺） */
@Composable
fun ScTextureFill(texture: BgTexture, dark: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val res = texture.drawableRes(dark)
    val img = remember(res) {
        runCatching {
            BitmapFactory.decodeResource(context.resources, res)?.asImageBitmap()
        }.getOrNull()
    } ?: return
    Canvas(modifier = modifier) {
        drawRect(
            brush = ShaderBrush(
                ImageShader(img, TileMode.Repeated, TileMode.Repeated),
            ),
        )
    }
}

/**
 * 全局应用背景层。
 *
 * 结构（自下而上）：
 * 1. 背景本体：纯色 Page / 内置淡纹理（平铺）/ 自定义照片（Crop，私有缓存）
 * 2. 主题遮罩：ScColors.Page 半透明 veil（暗化强度 + 照片亮度自动抬底，保证文字对比度）
 *
 * 毛玻璃：仅对「自定义照片」这一层做一次 [BlurEffect]（API 31+，静态层无逐帧重录开销）；
 * 内置淡纹理不做模糊（本身已是低对比微纹理，模糊平铺 tile 会出团块伪影）。
 * API 29/30 无实时模糊能力 → 自动降级为不模糊 + 照片额外遮罩（写明天花板，不假装有效）。
 * 卡片半透明由 SonicraftTheme 的 surfacePalette（ScColors.CardTop/CardBottom alpha）负责。
 */
@Composable
fun ScAppBackground(
    appearance: AppearanceState,
    dark: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val base = ScColors.Page
    val mode = appearance.bgMode
    val density = LocalDensity.current
    val context = LocalContext.current
    val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    // 背景照片模糊 = 「背景模糊强度」blur（blur × 24dp）；卡片磨砂是独立参数 frost，走 backdrop 局部磨砂。
    val blurRadiusPx = with(density) { (appearance.blur.coerceIn(0f, 1f) * 24f).dp.toPx() }
    // 液态玻璃背景录制层：卡片磨砂从这里采样，与背景模糊（blur）独立控制。
    // 「减少动态模糊」开启时不录制（玻璃直接走静态半透明材质，省 GPU）。
    val layerBackdrop = rememberLayerBackdrop()
    val glassOn = appearance.glassEnabled && !appearance.reduceDynamicBlur

    // 弹窗采样用的预模糊背景快照：只依赖背景内容/雾化半径 frost/尺寸。
    // 不依赖 dim（遮罩由消费方绘制时叠加）；也不依赖 blur——create() 的模糊半径
    // 只用 frost，背景模糊 blur 只作用于背景层 BlurEffect，挂进 key 会让拖动
    // 「背景模糊」滑杆每格都白白重建一次位图（解码 + 三遍 box blur）。
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    val backdrop by produceState<GlassBackdrop?>(
        initialValue = null,
        appearance.bgMode,
        appearance.texture,
        appearance.photoPath,
        appearance.frost,
        appearance.glassEnabled,
        dark,
        viewSize,
    ) {
        value = withContext(Dispatchers.IO) {
            if (appearance.glassEnabled && viewSize.width > 0 && viewSize.height > 0) {
                GlassBackdropStore.create(
                    context, appearance, dark, viewSize.width, viewSize.height,
                )
            } else {
                null
            }
        }
    }

    Box(modifier = modifier.onSizeChanged { viewSize = it }) {
        // 背景本体 + 遮罩合成一层，录制给卡片磨砂采样（frost）
        Box(
            modifier = Modifier
                .matchParentSize()
                .then(if (glassOn) Modifier.layerBackdrop(layerBackdrop) else Modifier),
        ) {
        // 背景本体（模糊只作用于这一层）
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    // 模糊只作用于自定义照片：内置淡纹理本身已是低对比微纹理，
                    // 再模糊 256px 平铺 tile 会产生周期性团块伪影（实测把云纹/布纹糊成斑块）。
                    val doBlur = appearance.glassEnabled && canBlur &&
                        mode == BgMode.PHOTO && blurRadiusPx > 0.5f
                    renderEffect = if (doBlur) {
                        BlurEffect(blurRadiusPx, blurRadiusPx, TileMode.Clamp)
                    } else {
                        null
                    }
                },
        ) {
            when (mode) {
                BgMode.NONE -> Box(Modifier.fillMaxSize().background(base))
                BgMode.BUILTIN -> ScTextureFill(
                    texture = appearance.texture,
                    dark = dark,
                    modifier = Modifier.fillMaxSize().background(base),
                )
                BgMode.PHOTO -> PhotoBackground(appearance.photoPath, base, dark)
            }
        }

        // 主题遮罩（纯色模式不需要）；公式与 Theme 文字/卡面亮度计算共用
        if (mode != BgMode.NONE) {
            val scrimAlpha = appearance.scrimAlpha(dark, canBlur)
            Box(
                Modifier
                    .matchParentSize()
                    .background(base.copy(alpha = scrimAlpha)),
            )
        }
        }  // 闭合 layerBackdrop Box（背景+遮罩录制层）

        // 照片亮度网格：供「背景模糊 0% + 液态玻璃」时文字按脚下背景实时反色
        val lumaSampler = rememberBackdropLumaSampler(viewSize)

        // 状态栏图标按背后实际背景亮度取色：浅色主题 + 暗照片时不能固定深色图标
        LaunchedEffect(lumaSampler, appearance.bgMode, appearance.blur, appearance.dim, dark, viewSize) {
            StatusBarBrightness.lightIcons.value = if (
                appearance.bgMode == BgMode.PHOTO && lumaSampler != null
            ) {
                val y = with(density) { 28.dp.toPx() }
                val w = viewSize.width.toFloat()
                val l25 = lumaSampler.lumaAt(w * 0.25f, y)
                val l50 = lumaSampler.lumaAt(w * 0.5f, y)
                val l75 = lumaSampler.lumaAt(w * 0.75f, y)
                // 偏暗加权（与卡片反色同口径）：状态栏左右各有时钟/信号图标，
                // 只要一侧是深色区就用浅色图标，避免深色图标在纯黑区完全消失
                val raw = minOf(l25, l50, l75) * 0.55f + (l25 + l50 + l75) / 3f * 0.45f
                val scrim = appearance.scrimAlpha(dark, canBlur)
                val effective = raw * (1f - scrim) + appearance.pageLuma(dark) * scrim
                effective >= 0.5f
            } else {
                !dark
            }
        }

        // Dialog 等独立窗口子组合可能继承不到上面的 CompositionLocal，同步一份全局快照
        SideEffect { GlassBackdropHolder.current.value = backdrop }
        CompositionLocalProvider(
            LocalGlassBackdrop provides backdrop,
            LocalLiquidGlassBackdrop provides if (glassOn) layerBackdrop else null,
            LocalBackdropLuma provides lumaSampler,
        ) {
            content()
        }
    }
}

@Composable
private fun PhotoBackground(path: String?, base: androidx.compose.ui.graphics.Color, dark: Boolean) {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, path) {
        value = withContext(Dispatchers.IO) {
            if (path == null) return@withContext null
            runCatching {
                BitmapFactory.decodeFile(path)?.asImageBitmap()
            }.getOrNull()
        }
    }
    val bmp = bitmap
    if (bmp != null) {
        // 提饱和：深色 1.35、浅色 0.95——把 B 方案里卡片采样的提饱和质感下沉到背景层，
        // 这样卡片不贴快照也能保留同样的玻璃色泽。
        val saturation = androidx.compose.ui.graphics.ColorFilter.colorMatrix(
            androidx.compose.ui.graphics.ColorMatrix().apply {
                setToSaturation(if (dark) 1.35f else 0.95f)
            },
        )
        Image(
            bitmap = bmp,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            colorFilter = saturation,
            modifier = Modifier.fillMaxSize(),
        )
    } else {
        Box(Modifier.fillMaxSize().background(base))
    }
}


