/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft.ui.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jiangjie.Sonicraft.ui.components.ScEffectIconKind
import com.jiangjie.Sonicraft.ui.ScSlotHeader
import com.jiangjie.Sonicraft.ui.components.ScCard
import com.jiangjie.Sonicraft.ui.components.ScCardHeader
import com.jiangjie.Sonicraft.ui.components.ScEffectCard
import com.jiangjie.Sonicraft.ui.components.ScInset
import com.jiangjie.Sonicraft.ui.components.ScKnob
import com.jiangjie.Sonicraft.ui.theme.ScColors
import com.jiangjie.Sonicraft.ui.theme.ScType
import com.jiangjie.Sonicraft.ui.theme.SonicraftTheme

/**
 * 组件预览画廊：只依赖参数、不依赖 ViewModel 的可视组件都在这里给一组基准状态。
 * 作用：改设计令牌/间距时能在 IDE 里直接看效果，不必装机点进详情页。
 * 新增可视组件时，请在此补一个开/关或空/满的对照预览。
 */

@Composable
private fun PreviewSurface(content: @Composable () -> Unit) {
    SonicraftTheme {
        Column(
            modifier = Modifier
                .background(ScColors.Page)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) { content() }
    }
}

@Preview(name = "效果卡 开/关", widthDp = 360)
@Composable
private fun PreviewEffectCard() {
    PreviewSurface {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ScEffectCard(
                title = "均衡器",
                subtitle = "多段曲线校正",
                icon = ScEffectIconKind.EQ,
                enabled = true,
                onClick = {},
                onToggle = {},
                modifier = Modifier.width(160.dp),
            )
            ScEffectCard(
                title = "混响",
                subtitle = "卷积 + 算法",
                icon = ScEffectIconKind.WAVE,
                enabled = false,
                onClick = {},
                onToggle = {},
                modifier = Modifier.width(160.dp),
            )
        }
    }
}

@Preview(name = "槽卡头 展开/收起", widthDp = 360)
@Composable
private fun PreviewSlotHeader() {
    PreviewSurface {
        ScCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                ScSlotHeader(
                    title = "差分环绕",
                    checked = true,
                    onCheckedChange = {},
                    switchEnabled = true,
                    expanded = true,
                    onToggleExpand = {},
                )
                ScSlotHeader(
                    title = "低频管家",
                    checked = false,
                    onCheckedChange = {},
                    switchEnabled = true,
                    expanded = false,
                    onToggleExpand = {},
                )
            }
        }
    }
}

@Preview(name = "卡片 + 凹面块", widthDp = 360)
@Composable
private fun PreviewCardAndInset() {
    PreviewSurface {
        ScCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(20.dp)) {
                ScCardHeader(title = "输出电平")
                ScInset(modifier = Modifier.fillMaxWidth()) {
                    Text("凹面内容区", fontSize = ScType.S12, color = ScColors.TextSub)
                }
            }
        }
    }
}

@Preview(name = "旋钮 单极/双极", widthDp = 360)
@Composable
private fun PreviewKnob() {
    PreviewSurface {
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            ScKnob(label = "干声", value = 0f, min = 0f, max = 1f, signed = false, onValueChange = {})
            ScKnob(label = "增益", value = 3f, min = -12f, max = 12f, bipolar = true, onValueChange = {})
            ScKnob(label = "频率", value = 1000f, min = 20f, max = 20000f, log = true, onValueChange = {})
        }
    }
}
