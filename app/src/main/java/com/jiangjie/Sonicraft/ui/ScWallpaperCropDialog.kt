/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jiangjie.Sonicraft.R
import com.jiangjie.Sonicraft.ui.theme.ScColors
import com.jiangjie.Sonicraft.ui.theme.ScType
import com.jiangjie.Sonicraft.ui.theme.WallpaperStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import com.jiangjie.Sonicraft.ui.components.ScAlertDialog

/**
 * 自定义壁纸裁剪对话框：9:16 预览框，双指缩放（1x~5x）+ 拖动（始终 clamp 到铺满，不露黑边）。
 * 确认后按同样几何渲染 1080×1920 JPEG 存私有目录，回调路径（失败回调 null）。
 */
@Composable
fun ScWallpaperCropDialog(
    bitmap: Bitmap,
    onDismiss: () -> Unit,
    onSaved: (String?) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var saving by remember { mutableStateOf(false) }

    ScAlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = {
            Text(text = stringResource(R.string.appearance_crop_title), fontSize = ScType.S15)
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(220.dp)
                        .aspectRatio(9f / 16f)
                        .background(ScColors.Inset, RoundedCornerShape(12.dp))
                        .onSizeChanged { boxSize = it }
                        .pointerInput(bitmap) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val bw = boxSize.width.toFloat()
                                val bh = boxSize.height.toFloat()
                                if (bw <= 0f || bh <= 0f) return@detectTransformGestures
                                val ns = (scale * zoom).coerceIn(1f, 5f)
                                val baseScale = max(bw / bitmap.width, bh / bitmap.height)
                                val drawnW = bitmap.width * baseScale * ns
                                val drawnH = bitmap.height * baseScale * ns
                                val maxX = ((drawnW - bw) / 2f).coerceAtLeast(0f)
                                val maxY = ((drawnH - bh) / 2f).coerceAtLeast(0f)
                                offset = Offset(
                                    (offset.x + pan.x).coerceIn(-maxX, maxX),
                                    (offset.y + pan.y).coerceIn(-maxY, maxY),
                                )
                                scale = ns
                            }
                        },
                ) {
                    Image(
                        bitmap = imageBitmap,
                        contentDescription = stringResource(R.string.appearance_crop_title),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offset.x
                                translationY = offset.y
                            },
                    )
                }
                Text(
                    text = stringResource(R.string.appearance_crop_hint),
                    fontSize = ScType.S11,
                    color = ScColors.TextSub,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving,
                onClick = {
                    saving = true
                    val bw = boxSize.width.toFloat()
                    val bh = boxSize.height.toFloat()
                    val s = scale
                    val ox = offset.x
                    val oy = offset.y
                    scope.launch {
                        val path = withContext(Dispatchers.IO) {
                            WallpaperStore.renderCropAndSave(context, bitmap, bw, bh, s, ox, oy)
                        }
                        saving = false
                        onSaved(path)
                    }
                },
            ) { Text(stringResource(R.string.appearance_crop_confirm)) }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}
