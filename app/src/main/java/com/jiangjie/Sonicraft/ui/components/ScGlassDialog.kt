/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft.ui.components

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.jiangjie.Sonicraft.ui.glass.ScGlassRole
import com.jiangjie.Sonicraft.ui.glass.clearGlassSolid
import com.jiangjie.Sonicraft.ui.glass.backdrop.Backdrop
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
import com.jiangjie.Sonicraft.ui.theme.ScCardBorder
import com.jiangjie.Sonicraft.ui.theme.ScCardBrush
import com.jiangjie.Sonicraft.ui.theme.ScColors

/** 一次弹窗请求（同一窗口内的浮层）。 */
class ScDialogRequest(
    val id: Long,
    val onDismiss: () -> Unit,
    val modifier: Modifier = Modifier,
    val title: (@Composable () -> Unit)? = null,
    val text: (@Composable () -> Unit)? = null,
    val confirmButton: @Composable () -> Unit,
    val dismissButton: (@Composable () -> Unit)? = null,
)

@Stable
class ScGlassDialogController {
    var request by mutableStateOf<ScDialogRequest?>(null)
        private set
    private var nextId = 0L

    fun show(
        onDismiss: () -> Unit,
        modifier: Modifier,
        title: (@Composable () -> Unit)?,
        text: (@Composable () -> Unit)?,
        confirmButton: @Composable () -> Unit,
        dismissButton: (@Composable () -> Unit)?,
    ): Long {
        val id = ++nextId
        request = ScDialogRequest(id, onDismiss, modifier, title, text, confirmButton, dismissButton)
        return id
    }

    fun update(
        token: Long,
        modifier: Modifier,
        title: (@Composable () -> Unit)?,
        text: (@Composable () -> Unit)?,
        confirmButton: @Composable () -> Unit,
        dismissButton: (@Composable () -> Unit)?,
    ) {
        val cur = request ?: return
        if (cur.id != token) return
        request = ScDialogRequest(token, cur.onDismiss, modifier, title, text, confirmButton, dismissButton)
    }

    fun dismiss(token: Long) {
        val cur = request ?: return
        if (cur.id != token) return
        val cb = cur.onDismiss
        request = null
        cb()
    }

    fun close(token: Long) {
        if (request?.id == token) request = null
    }
}

val LocalScGlassDialog = staticCompositionLocalOf<ScGlassDialogController?> { null }

/**
 * 页面级弹窗浮层宿主（与页面同窗口，可折射实时页面内容）。
 *
 * 打开时整卡按 spring 缩放 + 淡入（0.92→1），关闭时快速淡出；
 * 玻璃材质与卡片同源（随当前毛玻璃/液态玻璃风格）。
 */
@Composable
fun ScGlassDialogHost(
    controller: ScGlassDialogController,
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
) {
    val request = controller.request
    var shown by remember { mutableStateOf<ScDialogRequest?>(null) }
    val progress = remember { Animatable(0f) }
    val appearance = CurrentAppearance.snapshot
    val dark = scGlassDark()
    val density = LocalDensity.current
    val noise = remember { makeGlassNoise() }

    val requestId = request?.id
    LaunchedEffect(requestId) {
        if (requestId != null) {
            if (shown?.id != requestId) {
                progress.snapTo(0f)
                shown = controller.request
                if (appearance.reduceAnimation) {
                    progress.snapTo(1f)
                } else {
                    progress.animateTo(
                        1f,
                        spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
                    )
                }
            }
        } else if (shown != null) {
            if (appearance.reduceAnimation) {
                progress.snapTo(0f)
                shown = null
            } else {
                progress.animateTo(0f, tween(170))
                shown = null
            }
        }
    }
    SideEffect {
        val r = controller.request
        if (r != null && shown?.id == r.id && shown !== r) shown = r
    }

    BackHandler(enabled = shown != null) {
        shown?.let { controller.dismiss(it.id) }
    }

    val current = shown ?: return
    Box(modifier = modifier.fillMaxSize()) {
        // 遮罩：随进度淡入淡出
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = progress.value.coerceIn(0f, 1f) }
                .background(Color.Black.copy(alpha = 0.34f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { controller.dismiss(current.id) },
        )
        val shape = RoundedCornerShape(24.dp)
        val radiusPx = with(density) { 24.dp.toPx() }
        val clearFill = scOpticalGlassFill(appearance, dark, ScGlassRole.Overlay)
        val canGlass = appearance.glassEnabled &&
            !appearance.reduceDynamicBlur &&
            !isLowEndGlassDevice() &&
            backdrop != null &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val surfaceModifier: Modifier = if (canGlass && backdrop != null) {
            Modifier.drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = { scApplyGlassEffects(appearance, dark, ScGlassRole.Overlay) },
                highlight = if (appearance.glassStyle == GlassStyle.FROST) {
                    { Highlight.Default }
                } else {
                    null
                },
                shadow = if (appearance.glassStyle == GlassStyle.FROST) {
                    { Shadow.Default.copy(alpha = if (dark) 0.5f else 0.32f) }
                } else {
                    { scClearShadow(dark) }
                },
                onDrawSurface = {
                    if (appearance.glassStyle == GlassStyle.FROST) {
                        drawGlassFinish(
                            fallback = ScCardBrush,
                            appearance = appearance,
                            dark = dark,
                            radiusPx = radiusPx,
                            noise = noise,
                            enabled = true,
                        )
                    } else {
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
                },
                backdropScale = scBackdropScale(appearance),
            )
        } else {
            Modifier.drawBehind {
                drawGlassFinish(
                    fallback = ScCardBrush,
                    appearance = appearance,
                    dark = dark,
                    radiusPx = radiusPx,
                    noise = noise,
                    enabled = appearance.glassEnabled,
                )
            }
        }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                modifier = current.modifier
                    .graphicsLayer {
                        val p = progress.value.coerceIn(0f, 1f)
                        alpha = p
                        val s = 0.92f + 0.08f * p
                        scaleX = s
                        scaleY = s
                    }
                    .widthIn(min = 280.dp, max = 340.dp)
                    .fillMaxWidth()
                    .then(surfaceModifier)
                    .border(1.dp, ScCardBorder, shape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { }
                    .padding(horizontal = 24.dp, vertical = 20.dp),
            ) {
                current.title?.let {
                    CompositionLocalProvider(LocalContentColor provides ScColors.TextMain) { it() }
                }
                current.text?.let {
                    if (current.title != null) Spacer(Modifier.height(12.dp))
                    CompositionLocalProvider(LocalContentColor provides ScColors.TextMain) { it() }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    current.dismissButton?.invoke()
                    if (current.dismissButton != null) Spacer(Modifier.width(8.dp))
                    current.confirmButton()
                }
            }
        }
    }
}
