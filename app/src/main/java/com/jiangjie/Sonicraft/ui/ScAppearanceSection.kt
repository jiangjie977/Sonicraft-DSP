/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft.ui

import android.graphics.BitmapFactory
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jiangjie.Sonicraft.R
import com.jiangjie.Sonicraft.ui.components.ScSwitch
import com.jiangjie.Sonicraft.ui.theme.AppearanceManager
import com.jiangjie.Sonicraft.ui.theme.BgMode
import com.jiangjie.Sonicraft.ui.theme.BgTexture
import com.jiangjie.Sonicraft.ui.theme.GlassStyle
import com.jiangjie.Sonicraft.ui.theme.ScColors
import com.jiangjie.Sonicraft.ui.theme.ScType
import com.jiangjie.Sonicraft.ui.theme.ScTextureFill
import com.jiangjie.Sonicraft.ui.theme.WallpaperStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.graphics.Bitmap
import kotlin.math.roundToInt

/** 「外观」卡内的「背景设置」子块（配色方案下方）：背景类型 / 6 套内置纹理 / 自定义照片 /
 *  暗化 / 模糊 / 毛玻璃开关。自身不包 ScCard，直接嵌入外观卡。 */
@Composable
fun ScAppearanceSection() {
    val appearance by AppearanceManager.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dark = ScColors.Page.red < 0.3f
    val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    // 选图 -> 解码（IO）-> 裁剪对话框
    var cropBitmap by remember { mutableStateOf<Bitmap?>(null) }
    val pickLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val bmp = withContext(Dispatchers.IO) { WallpaperStore.decodeForCrop(context, uri) }
                if (bmp != null) {
                    cropBitmap = bmp
                } else {
                    Toast.makeText(
                        context,
                        context.getString(R.string.appearance_photo_error),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 11.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 与「明暗模式 / 配色方案」之间同款分割线
        ScSettingDivider()
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(R.string.appearance_title),
                fontSize = ScType.S14,
                color = ScColors.TextMain,
            )
            Text(
                text = stringResource(R.string.appearance_subtitle),
                fontSize = ScType.S11,
                color = ScColors.TextSub,
            )
        }

            // ---- 背景类型 ----
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BgMode.entries.forEach { m ->
                    val selected = appearance.bgMode == m
                    val label = when (m) {
                        BgMode.NONE -> stringResource(R.string.appearance_mode_none)
                        BgMode.BUILTIN -> stringResource(R.string.appearance_mode_builtin)
                        BgMode.PHOTO -> stringResource(R.string.appearance_mode_photo)
                    }
                    val shape = RoundedCornerShape(10.dp)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(shape)
                            .background(
                                if (selected) ScColors.Primary.copy(alpha = 0.16f) else ScColors.Inset,
                            )
                            .border(
                                1.dp,
                                if (selected) ScColors.Primary.copy(alpha = 0.55f) else ScColors.Divider,
                                shape,
                            )
                            .clickable {
                                when (m) {
                                    BgMode.NONE -> AppearanceManager.setMode(BgMode.NONE)
                                    BgMode.BUILTIN -> AppearanceManager.setMode(BgMode.BUILTIN)
                                    BgMode.PHOTO -> if (appearance.photoPath != null &&
                                        WallpaperStore.exists(context)
                                    ) {
                                        AppearanceManager.setMode(BgMode.PHOTO)
                                    } else {
                                        pickLauncher.launch("image/*")
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            fontSize = ScType.S12,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (selected) ScColors.Primary else ScColors.OnInset,
                            maxLines = 1,
                        )
                    }
                }
            }

            // ---- 内置纹理 5 套缩略图 ----
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BgTexture.entries.forEach { tex ->
                    val selected = appearance.bgMode == BgMode.BUILTIN && appearance.texture == tex
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        val shape = RoundedCornerShape(10.dp)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(shape)
                                .background(ScColors.Page)
                                .border(
                                    if (selected) 2.dp else 1.dp,
                                    if (selected) ScColors.Primary else ScColors.Divider,
                                    shape,
                                )
                                .clickable { AppearanceManager.setTexture(tex) },
                        ) {
                            ScTextureFill(
                                texture = tex,
                                dark = dark,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Text(
                            text = when (tex) {
                                BgTexture.PAPER -> stringResource(R.string.appearance_texture_paper)
                                BgTexture.CLOTH -> stringResource(R.string.appearance_texture_cloth)
                                BgTexture.WOVEN -> stringResource(R.string.appearance_texture_woven)
                                BgTexture.CLOUD -> stringResource(R.string.appearance_texture_cloud)
                                BgTexture.STARS -> stringResource(R.string.appearance_texture_stars)
                                BgTexture.DIAGONAL -> stringResource(R.string.appearance_texture_diagonal)
                            },
                            fontSize = ScType.S10,
                            color = if (selected) ScColors.Primary else ScColors.TextSub,
                            maxLines = 1,
                        )
                    }
                }
            }

            // ---- 自定义照片 ----
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val photoPath = appearance.photoPath
                val thumb by produceState<ImageBitmap?>(initialValue = null, photoPath) {
                    value = if (photoPath != null && WallpaperStore.exists(context)) {
                        withContext(Dispatchers.IO) {
                            runCatching {
                                BitmapFactory.decodeFile(photoPath)?.asImageBitmap()
                            }.getOrNull()
                        }
                    } else {
                        null
                    }
                }
                val shape = RoundedCornerShape(8.dp)
                Box(
                    modifier = Modifier
                        .width(44.dp)
                        .height(74.dp)
                        .clip(shape)
                        .background(ScColors.Inset)
                        .border(
                            if (appearance.bgMode == BgMode.PHOTO) 2.dp else 1.dp,
                            if (appearance.bgMode == BgMode.PHOTO) ScColors.Primary else ScColors.Divider,
                            shape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    val b = thumb
                    if (b != null) {
                        Image(
                            bitmap = b,
                            contentDescription = stringResource(R.string.appearance_mode_photo),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.appearance_photo_none),
                            fontSize = ScType.S10,
                            color = ScColors.TextSub,
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.appearance_mode_photo),
                        fontSize = ScType.S12,
                        fontWeight = FontWeight.Bold,
                        color = ScColors.TextMain,
                    )
                    Text(
                        text = stringResource(R.string.appearance_photo_hint),
                        fontSize = ScType.S10,
                        color = ScColors.TextSub,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { pickLauncher.launch("image/*") }) {
                            Text(
                                text = stringResource(
                                    if (appearance.photoPath != null) R.string.appearance_photo_replace
                                    else R.string.appearance_photo_pick,
                                ),
                                fontSize = ScType.S12,
                            )
                        }
                        if (appearance.photoPath != null) {
                            TextButton(onClick = {
                                WallpaperStore.delete(context)
                                AppearanceManager.removePhoto()
                            }) {
                                Text(text = stringResource(R.string.appearance_photo_remove), fontSize = ScType.S12)
                            }
                        }
                    }
                }
            }

            // ---- 玻璃总开关与玻璃样式：置于暗化/模糊/磨砂滑块之上 ----
            ScSettingDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.appearance_glass),
                        fontSize = ScType.S13,
                        fontWeight = FontWeight.Bold,
                        color = ScColors.TextMain,
                    )
                    Text(
                        text = stringResource(
                            if (canBlur) R.string.appearance_glass_sub else R.string.appearance_blur_low_api,
                        ),
                        fontSize = ScType.S10,
                        color = ScColors.TextSub,
                    )
                }
                ScSwitch(
                    checked = appearance.glassEnabled,
                    onCheckedChange = { AppearanceManager.setGlassEnabled(!appearance.glassEnabled) },
                )
            }

            // ---- 玻璃样式：毛玻璃 / 液态玻璃 并排单选 ----
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GlassStyle.entries.forEach { style ->
                    val selected = appearance.glassStyle == style
                    val label = when (style) {
                        GlassStyle.FROST -> stringResource(R.string.appearance_glass_frost)
                        GlassStyle.LIQUID -> stringResource(R.string.appearance_glass_liquid)
                    }
                    val shape = RoundedCornerShape(10.dp)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(shape)
                            .background(if (selected) ScColors.Primary.copy(alpha = 0.16f) else ScColors.Inset)
                            .border(1.dp, if (selected) ScColors.Primary.copy(alpha = 0.55f) else ScColors.Divider, shape)
                            .clickable(enabled = appearance.glassEnabled) { AppearanceManager.setGlassStyle(style) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            fontSize = ScType.S12,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (selected) ScColors.Primary else ScColors.OnInset,
                        )
                    }
                }
            }

            // ---- 暗化强度 / 模糊强度 / 卡片磨砂（背景） ----
            SliderRow(
                label = stringResource(R.string.appearance_dim),
                value = appearance.dim,
                valueText = "${(appearance.dim * 100).toInt()}%",
                onValueChange = { AppearanceManager.setDim(it) },
            )
            SliderRow(
                label = stringResource(R.string.appearance_blur),
                value = appearance.blur,
                valueText = "${(appearance.blur * 100).toInt()}%",
                enabled = appearance.glassEnabled && appearance.bgMode == BgMode.PHOTO && canBlur,
                onValueChange = { AppearanceManager.setBlur(it) },
            )
            SliderRow(
                label = stringResource(R.string.appearance_frost),
                value = appearance.frost,
                valueText = "${(appearance.frost * 100).toInt()}%",
                enabled = appearance.glassEnabled,
                onValueChange = { AppearanceManager.setFrost(it) },
            )

            // 玻璃通透度：中线=自动（随背景亮度），向右更透、向左更实；毛玻璃关闭时置灰
            val clarity = appearance.glassClarity
            SliderRow(
                label = stringResource(R.string.appearance_glass_clarity),
                value = clarity,
                valueText = when {
                    kotlin.math.abs(clarity) < 0.005f -> stringResource(R.string.appearance_glass_clarity_auto)
                    clarity > 0f -> stringResource(
                        R.string.appearance_glass_clarity_clearer,
                        (clarity * 100f).roundToInt(),
                    )
                    else -> stringResource(
                        R.string.appearance_glass_clarity_solid,
                        (-clarity * 100f).roundToInt(),
                    )
                },
                enabled = appearance.glassEnabled,
                valueRange = -1f..1f,
                onValueChange = { AppearanceManager.setGlassClarity(it) },
            )

            // 玻璃折射强度仅对液态玻璃生效：毛玻璃已定稿，切到毛玻璃时隐藏该滑块
            if (appearance.glassStyle == GlassStyle.LIQUID) {
                SliderRow(
                    label = stringResource(R.string.appearance_glass_refraction),
                    value = appearance.glassRefraction,
                    valueText = "%.2f×".format(appearance.glassRefraction),
                    enabled = appearance.glassEnabled,
                    valueRange = 0f..1.5f,
                    onValueChange = { AppearanceManager.setGlassRefraction(it) },
                )
            }

            ScSettingDivider()
            AppearanceSwitchRow(
                title = stringResource(R.string.appearance_reduce_blur),
                subtitle = stringResource(R.string.appearance_reduce_blur_sub),
                checked = appearance.reduceDynamicBlur,
                onCheckedChange = { AppearanceManager.setReduceDynamicBlur(!appearance.reduceDynamicBlur) },
            )
            AppearanceSwitchRow(
                title = stringResource(R.string.appearance_reduce_anim),
                subtitle = stringResource(R.string.appearance_reduce_anim_sub),
                checked = appearance.reduceAnimation,
                onCheckedChange = { AppearanceManager.setReduceAnimation(!appearance.reduceAnimation) },
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = {
                    AppearanceManager.resetDefaults()
                    WallpaperStore.delete(context)
                }) {
                    Text(text = stringResource(R.string.appearance_reset), fontSize = ScType.S12)
                }
            }
    }

    // 裁剪对话框（选图解码成功后弹出）
    val crop = cropBitmap
    if (crop != null) {
        ScWallpaperCropDialog(
            bitmap = crop,
            onDismiss = { cropBitmap = null },
            onSaved = { path ->
                cropBitmap = null
                if (path != null) {
                    AppearanceManager.setPhoto(path)
                } else {
                    Toast.makeText(
                        context,
                        context.getString(R.string.appearance_save_error),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            },
        )
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    valueText: String,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    onValueChange: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                fontSize = ScType.S12,
                color = if (enabled) ScColors.TextMain else ScColors.TextSub.copy(alpha = 0.55f),
                modifier = Modifier.weight(1f),
            )
            Text(
                text = valueText,
                fontSize = ScType.S11,
                color = if (enabled) ScColors.TextSub else ScColors.TextSub.copy(alpha = 0.55f),
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            enabled = enabled,
            valueRange = valueRange,
            modifier = Modifier.fillMaxWidth().height(28.dp),
        )
    }
}

@Composable
private fun AppearanceSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, fontSize = ScType.S13, fontWeight = FontWeight.Bold, color = ScColors.TextMain)
            Text(text = subtitle, fontSize = ScType.S10, color = ScColors.TextSub)
        }
        ScSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
