/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jiangjie.Sonicraft.ui.components.ScEffectIcon
import com.jiangjie.Sonicraft.ui.theme.ScColors
import com.jiangjie.Sonicraft.ui.theme.ScType
import kotlin.math.roundToInt

/**
 * 音效卡「排序与隐藏」设置全屏页（音效库卡片长按 2 秒进入）。
 * - 无列表框：行直接浮在页面背景上，仅以细分隔线分隔；
 * - 拖拽排序：长按行拖动，拖动行放大 + 阴影浮起（抓起态），其余行让位带 180ms 动画，松手落位；
 * - 隐藏：右侧眼睛开关（眼睛=显示 / 带斜杠=隐藏），本页始终展示全部 8 张，可重新开启；
 * - 恢复默认：清空顺序/隐藏偏好。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ScEffectCardEditorPage(onBack: () -> Unit) {
    val config by EffectCardPrefs.state.collectAsStateWithLifecycle()
    val orderState = remember { mutableStateOf(config.order) }

    // 外部配置变化（恢复默认 / 隐藏切换）时同步顺序；拖拽进行中不覆盖
    LaunchedEffect(config.order) {
        orderState.value = config.order
    }

    val order = orderState.value
    val rowHeight = 56.dp
    val rowHeightPx = with(LocalDensity.current) { rowHeight.toPx() }
    var draggingId by remember { mutableStateOf<EffectCardId?>(null) }
    var dragOffset by remember { mutableStateOf(0f) }
    val rowShape = RoundedCornerShape(14.dp)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScEffectDetailPage(
            title = "音效卡排序与隐藏",
            subtitle = "长按拖动调整顺序 · 点眼睛隐藏卡片",
            onBack = onBack,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = { EffectCardPrefs.reset() }) {
                    Text("恢复默认", fontSize = ScType.S12)
                }
            }
            // 绝对定位 + animateFloatAsState：拖动时跟手（snap），松手/让位时平滑过渡（tween）
            // 不再用 ScCard 框住整列列表，行直接浮在页面背景上
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(rowHeight * order.size),
            ) {
                order.forEachIndexed { index, id ->
                    key(id) {
                        val isDragging = draggingId == id
                        val targetY = index * rowHeightPx
                        val animatedY by animateFloatAsState(
                            targetValue = targetY + if (isDragging) dragOffset else 0f,
                            animationSpec = if (isDragging) snap() else tween(180),
                            label = "effectCardRowY_$id",
                        )
                        // 「抓起」态：放大 + 阴影浮起
                        val dragScale by animateFloatAsState(
                            targetValue = if (isDragging) 1.06f else 1f,
                            animationSpec = tween(160),
                            label = "effectCardRowScale_$id",
                        )
                        val dragElevation by animateDpAsState(
                            targetValue = if (isDragging) 16.dp else 0.dp,
                            animationSpec = tween(160),
                            label = "effectCardRowElev_$id",
                        )
                        val rowBg = if (isDragging) ScColors.CardTop.copy(alpha = 0.92f) else Color.Transparent
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(rowHeight)
                                .zIndex(if (isDragging) 1f else 0f)
                                .offset { IntOffset(0, animatedY.roundToInt()) }
                                .graphicsLayer {
                                    scaleX = dragScale
                                    scaleY = dragScale
                                    shadowElevation = dragElevation.toPx()
                                    shape = rowShape
                                    clip = true
                                }
                                .background(color = rowBg, shape = rowShape)
                                .drawBehind {
                                    if (!isDragging && index < order.lastIndex) {
                                        val stroke = 1.dp.toPx()
                                        drawRect(
                                            color = ScColors.Divider,
                                            topLeft = Offset(0f, size.height - stroke),
                                            size = Size(size.width, stroke),
                                        )
                                    }
                                }
                                .pointerInput(id) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            draggingId = id
                                            dragOffset = 0f
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragOffset += dragAmount.y
                                            val cur = orderState.value
                                            val from = cur.indexOf(id)
                                            if (from >= 0) {
                                                val target = (from + (dragOffset / rowHeightPx).roundToInt())
                                                    .coerceIn(0, cur.lastIndex)
                                                if (target != from) {
                                                    orderState.value = cur.toMutableList().also {
                                                        it.removeAt(from)
                                                        it.add(target, id)
                                                    }
                                                    dragOffset -= (target - from) * rowHeightPx
                                                }
                                            }
                                        },
                                        onDragEnd = {
                                            draggingId = null
                                            dragOffset = 0f
                                            EffectCardPrefs.setOrder(orderState.value)
                                        },
                                        onDragCancel = {
                                            draggingId = null
                                            dragOffset = 0f
                                            EffectCardPrefs.setOrder(orderState.value)
                                        },
                                    )
                                }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("≡", fontSize = ScType.S18, color = ScColors.TextSub)
                            Spacer(Modifier.width(10.dp))
                            ScEffectIcon(
                                kind = id.icon,
                                tint = if (id !in config.hidden) ScColors.Primary else ScColors.TextSub,
                                modifier = Modifier.padding(end = 10.dp),
                            )
                            Text(
                                text = stringResource(id.titleRes),
                                fontSize = ScType.S13,
                                color = if (id in config.hidden) ScColors.TextSub else ScColors.TextMain,
                                modifier = Modifier.weight(1f),
                            )
                            // 隐藏开关：眼睛（显示）/ 眼睛加斜杠（隐藏）
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        val next = if (id in config.hidden) config.hidden - id else config.hidden + id
                                        EffectCardPrefs.setHidden(next)
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                val hidden = id in config.hidden
                                Icon(
                                    imageVector = if (hidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = if (hidden) "显示" else "隐藏",
                                    tint = if (hidden) ScColors.TextSub else ScColors.Primary,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
