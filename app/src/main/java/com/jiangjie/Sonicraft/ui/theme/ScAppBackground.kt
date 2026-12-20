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
    val blurRadiusPx = with(density) { (appearance.blur.coerceIn(0f, 1f) * 24f).dp.toPx() }

    // 玻璃卡片采样用的预模糊背景快照：只依赖背景内容/模糊强度/尺寸，不依赖 dim
    //（dim 由卡片绘制时叠加，避免拖动暗化滑杆反复重建位图）。
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    val backdrop by produceState<GlassBackdrop?>(
        initialValue = null,
        appearance.bgMode,
        appearance.texture,
        appearance.photoPath,
        appearance.blur,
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
                BgMode.PHOTO -> PhotoBackground(appearance.photoPath, base)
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

        // Dialog 等独立窗口子组合可能继承不到上面的 CompositionLocal，同步一份全局快照
        SideEffect { GlassBackdropHolder.current.value = backdrop }
        CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
            content()
        }
    }
}

@Composable
private fun PhotoBackground(path: String?, base: androidx.compose.ui.graphics.Color) {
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
        Image(
            bitmap = bmp,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    } else {
        Box(Modifier.fillMaxSize().background(base))
    }
}


