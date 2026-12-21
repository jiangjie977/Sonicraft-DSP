/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp

val SonicraftTypography = Typography(
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontSize = 16.sp,
    ),
)

/**
 * 字号音阶（唯一来源）。全 UI 树内联 fontSize 一律引用这里，不再散写字面量。
 * 消灭 9sp 及以下（8.5/9 → S10），半档值归整到最近整数档（10.5→S11、11.5→S12、
 * 12.5→S13、13.5→S14）。以后调字号只改这里。
 */
object ScType {
    val S10 = 10.sp
    val S11 = 11.sp
    val S12 = 12.sp
    val S13 = 13.sp
    val S14 = 14.sp
    val S15 = 15.sp
    val S16 = 16.sp
    val S18 = 18.sp
    val S22 = 22.sp
}

