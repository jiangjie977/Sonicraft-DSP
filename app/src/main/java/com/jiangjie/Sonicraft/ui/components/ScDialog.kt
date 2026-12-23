/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft.ui.components

import android.view.View
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.jiangjie.Sonicraft.ui.theme.CurrentAppearance
import com.jiangjie.Sonicraft.ui.theme.GlassBackdropHolder
import com.jiangjie.Sonicraft.ui.theme.LocalGlassBackdrop
import com.jiangjie.Sonicraft.ui.theme.ScCardBorder
import com.jiangjie.Sonicraft.ui.theme.ScCardBrush
import com.jiangjie.Sonicraft.ui.theme.ScColors
import kotlin.math.roundToInt

/**
 * 统一玻璃弹窗（替代 Material3 默认不透明 AlertDialog，避免实心死灰）。
 *
 * 与卡片同一套材质，但**不依赖系统跨窗口模糊**（实测部分 ROM 即便
 * `isCrossWindowBlurEnabled=true` 也不糊身后窗口，会透出清晰底字）：
 * 1) 毛玻璃开：从预模糊背景快照按弹窗位置采样（1.06 主折射 + 提饱和），再叠
 *    「弹窗独立透度」底色（通透度 +100% 时仅 18~20%，约 80% 透光）、高光/噪点/描边；
 *    预模糊就已把背景照片糊开，任何 ROM 都是稳定干净的毛玻璃且不会透底字。
 * 2) 毛玻璃关：不透明 `ScCardBrush` 实底，行为与旧弹窗一致。
 *
 * 天花板：Dialog 是独立窗口，无法录制主窗口当前内容做真 backdrop，
 * 弹窗透出的是预模糊背景快照（与卡片一致），不是身后设置页内容。
 */
@Composable
fun ScAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
) {
    // 页面内浮层宿主存在时：直接在同一窗口绘制（可折射实时页面背景 + spring 入场动画），
    // 避免独立 Dialog 窗口无法采样页面内容。
    val overlayController = LocalScGlassDialog.current
    if (overlayController != null) {
        val latestDismiss by rememberUpdatedState(onDismissRequest)
        var token by remember { mutableLongStateOf(-1L) }
        LaunchedEffect(overlayController) {
            token = overlayController.show(
                onDismiss = { latestDismiss() },
                modifier = modifier,
                title = title,
                text = text,
                confirmButton = confirmButton,
                dismissButton = dismissButton,
            )
        }
        SideEffect {
            if (token >= 0) {
                overlayController.update(token, modifier, title, text, confirmButton, dismissButton)
            }
        }
        DisposableEffect(overlayController) {
            onDispose { if (token >= 0) overlayController.close(token) }
        }
        return
    }
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val view = LocalView.current
        val windowProvider = remember(view) { findDialogWindowProvider(view) }
        val dark = ScColors.Page.red < 0.3f
        SideEffect {
            // 仅压低弹窗遮罩，让弹窗玻璃与周围背景通透衔接（模糊不靠系统窗口模糊）
            val window = windowProvider?.window ?: return@SideEffect
            runCatching { window.setDimAmount(if (dark) 0.28f else 0.16f) }
            // 快照采样坐标对齐：主窗口 enableEdgeToEdge，快照根视图含状态栏/导航栏；
            // Dialog 窗口默认 decorFitsSystemWindows=true，其 Compose root 从状态栏下方
            // 开始 → positionInRoot 与快照坐标空间错位（采样整体偏上、纵向比例偏差）。
            // 关掉 decor 适配后两个窗口 root 同为全屏，坐标直接可比。
            // 弹窗内容自身有 24/40dp padding + 居中，不会顶进系统栏。
            runCatching { WindowCompat.setDecorFitsSystemWindows(window, false) }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 40.dp),
            contentAlignment = Alignment.Center,
        ) {
            val shape = RoundedCornerShape(24.dp)
            Column(
                modifier = modifier
                    .widthIn(min = 280.dp, max = 340.dp)
                    .fillMaxWidth()
                    .clip(shape)
                    .dialogGlassSurface(24.dp)
                    .border(1.dp, ScCardBorder, shape)
                    .padding(horizontal = 24.dp, vertical = 20.dp),
            ) {
                title?.let {
                    CompositionLocalProvider(LocalContentColor provides ScColors.TextMain) { it() }
                }
                text?.let {
                    if (title != null) Spacer(Modifier.height(12.dp))
                    CompositionLocalProvider(LocalContentColor provides ScColors.TextMain) { it() }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    dismissButton?.invoke()
                    if (dismissButton != null) Spacer(Modifier.width(8.dp))
                    confirmButton()
                }
            }
        }
    }
}

@Composable
private fun Modifier.dialogGlassSurface(cornerRadius: Dp): Modifier {
    val appearance = CurrentAppearance.snapshot
    val dark = ScColors.Page.red < 0.3f
    // Dialog 独立窗口可能取不到 CompositionLocal → 回退全局快照持有者
    val backdrop = LocalGlassBackdrop.current ?: GlassBackdropHolder.current.value
    val noise = remember { makeGlassNoise() }
    val radiusPx = with(LocalDensity.current) { cornerRadius.toPx() }

    if (!appearance.glassEnabled) {
        return this.drawBehind {
            drawGlassFinish(ScCardBrush, appearance, dark, radiusPx, noise, enabled = false)
        }
    }

    val clearBrush = Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
    if (backdrop == null) {
        // 极少数无快照时序：高不透明卡面兜底，避免半透明透底文字
        val fallback = Brush.verticalGradient(
            listOf(
                ScColors.CardTop.copy(alpha = 0.94f),
                ScColors.CardBottom.copy(alpha = 0.94f),
            ),
        )
        return this.drawBehind {
            drawGlassFinish(fallback, appearance, dark, radiusPx, noise, enabled = true)
        }
    }

    var origin by remember { mutableStateOf(Offset.Zero) }
    val saturationFilter = remember(dark) {
        ColorFilter.colorMatrix(
            ColorMatrix().apply { setToSaturation(if (dark) 1.35f else 0.95f) },
        )
    }
    // 弹窗独立透度：通透度 +100% → 深色约 18%、浅色约 20%（+5% 奶白）= 约 80% 透光；
    // 0 居中约 40~42%；向左更实最多 62%。
    val clarity = appearance.glassClarityBias()
    val tintAlpha = ((if (dark) 0.40f else 0.42f) - 0.22f * clarity).coerceIn(0.18f, 0.62f)

    return this
        .onGloballyPositioned { origin = it.positionInRoot() }
        .drawBehind {
            val bmp = backdrop.image
            val sw = (size.width / backdrop.viewWidthPx.toFloat() * bmp.width)
                .roundToInt().coerceAtLeast(1).coerceAtMost(bmp.width)
            val sh = (size.height / backdrop.viewHeightPx.toFloat() * bmp.height)
                .roundToInt().coerceAtLeast(1).coerceAtMost(bmp.height)
            // 与卡片一致：中心 1.06 主折射采样预模糊背景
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
            drawRect(ScColors.Page.copy(alpha = tintAlpha))
            if (!dark) {
                drawRect(Color.White.copy(alpha = 0.05f))
            }
            drawGlassFinish(
                fallback = clearBrush,
                appearance = appearance,
                dark = dark,
                radiusPx = radiusPx,
                noise = noise,
                enabled = true,
            )
        }
}

private tailrec fun findDialogWindowProvider(view: View?): DialogWindowProvider? {
    if (view == null) return null
    val parent = view.parent ?: return null
    if (parent is DialogWindowProvider) return parent
    return findDialogWindowProvider(parent as? View)
}
