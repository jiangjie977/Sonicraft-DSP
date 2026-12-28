/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jiangjie.Sonicraft.MainViewModel
import com.jiangjie.Sonicraft.R
import com.jiangjie.Sonicraft.ui.components.ScCard
import com.jiangjie.Sonicraft.ui.theme.ScColors
import com.jiangjie.Sonicraft.ui.theme.ScType

/**
 * 人声与清晰度组详情：齿音控制（De-esser）+ 清晰度激励（Exciter）。
 * 两个槽都可独立开关、可同时开启（职责不同、互不冲突）。
 */
@Composable
internal fun ScVocalClarityDetailContent(viewModel: MainViewModel) {
    val sectionEnabled by viewModel.vocalSectionEnabled.collectAsStateWithLifecycle()
    val deesserEnabled by viewModel.deesserEnabled.collectAsStateWithLifecycle()
    val exciterEnabled by viewModel.exciterEnabled.collectAsStateWithLifecycle()
    val clarityEnabled by viewModel.clarityEnabled.collectAsStateWithLifecycle()

    val deesserGate = deesserEnabled && sectionEnabled
    val exciterGate = exciterEnabled && sectionEnabled
    val clarityGate = clarityEnabled && sectionEnabled
    var deesserExpanded by rememberExpandedFollowing(deesserGate, "vocal_deesser")
    var exciterExpanded by rememberExpandedFollowing(exciterGate, "vocal_exciter")
    var clarityExpanded by rememberExpandedFollowing(clarityGate, "vocal_clarity")

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // 槽 1：齿音控制
        ScCard(
            padded = false,
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (!deesserExpanded) Modifier.clickable { deesserExpanded = true } else Modifier,
                ),
        ) {
            Column(
                modifier = Modifier.padding(
                    start = 20.dp,
                    end = 20.dp,
                    bottom = if (deesserExpanded) 20.dp else 0.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ScSlotHeader(
                    title = stringResource(R.string.vocal_section_deesser),
                    checked = deesserGate,
                    onCheckedChange = { viewModel.setDeEsserEnabled(!deesserEnabled) },
                    switchEnabled = sectionEnabled,
                    expanded = deesserExpanded,
                    onToggleExpand = { deesserExpanded = !deesserExpanded },
                )
                if (deesserExpanded) ScDeEsserDetailContent(viewModel)
            }
        }

        // 槽 2：清晰度激励
        ScCard(
            padded = false,
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (!exciterExpanded) Modifier.clickable { exciterExpanded = true } else Modifier,
                ),
        ) {
            Column(
                modifier = Modifier.padding(
                    start = 20.dp,
                    end = 20.dp,
                    bottom = if (exciterExpanded) 20.dp else 0.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ScSlotHeader(
                    title = stringResource(R.string.vocal_section_exciter),
                    checked = exciterGate,
                    onCheckedChange = { viewModel.setExciterEnabled(!exciterEnabled) },
                    switchEnabled = sectionEnabled,
                    expanded = exciterExpanded,
                    onToggleExpand = { exciterExpanded = !exciterExpanded },
                )
                if (exciterExpanded) ScExciterDetailContent(viewModel)
            }
        }

        // 槽 3：清晰度（三模式高频提亮）
        ScCard(
            padded = false,
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (!clarityExpanded) Modifier.clickable { clarityExpanded = true } else Modifier,
                ),
        ) {
            Column(
                modifier = Modifier.padding(
                    start = 20.dp,
                    end = 20.dp,
                    bottom = if (clarityExpanded) 20.dp else 0.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ScSlotHeader(
                    title = stringResource(R.string.vocal_section_clarity),
                    checked = clarityGate,
                    onCheckedChange = { viewModel.setClarityEnabled(!clarityEnabled) },
                    switchEnabled = sectionEnabled,
                    expanded = clarityExpanded,
                    onToggleExpand = { clarityExpanded = !clarityExpanded },
                )
                if (clarityExpanded) ScClarityDetailContent(viewModel)
            }
        }
    }
}

/** 齿音控制参数：6 个滑块（频段/阈值/压缩比/起控/释放/干湿比）。 */
@Composable
private fun ScDeEsserDetailContent(viewModel: MainViewModel) {
    val freq by viewModel.deesserFreqHz.collectAsStateWithLifecycle()
    val threshold by viewModel.deesserThresholdDb.collectAsStateWithLifecycle()
    val ratio by viewModel.deesserRatio.collectAsStateWithLifecycle()
    val attack by viewModel.deesserAttackMs.collectAsStateWithLifecycle()
    val release by viewModel.deesserReleaseMs.collectAsStateWithLifecycle()
    val mix by viewModel.deesserMix.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = stringResource(R.string.vocal_deesser_freq, "%.0f".format(freq)),
            fontSize = ScType.S12, color = ScColors.TextMain,
        )
        Slider(value = freq, onValueChange = viewModel::setDeEsserFreqHz, valueRange = 3000f..12000f)

        Text(
            text = stringResource(R.string.vocal_deesser_threshold, "%.0f".format(threshold)),
            fontSize = ScType.S12, color = ScColors.TextMain,
        )
        Slider(value = threshold, onValueChange = viewModel::setDeEsserThresholdDb, valueRange = -60f..0f)

        Text(
            text = stringResource(R.string.vocal_deesser_ratio, "%.1f".format(ratio)),
            fontSize = ScType.S12, color = ScColors.TextMain,
        )
        Slider(value = ratio, onValueChange = viewModel::setDeEsserRatio, valueRange = 1f..12f)

        Text(
            text = stringResource(R.string.vocal_deesser_attack, "%.1f".format(attack)),
            fontSize = ScType.S12, color = ScColors.TextMain,
        )
        Slider(value = attack, onValueChange = viewModel::setDeEsserAttackMs, valueRange = 0.1f..10f)

        Text(
            text = stringResource(R.string.vocal_deesser_release, "%.0f".format(release)),
            fontSize = ScType.S12, color = ScColors.TextMain,
        )
        Slider(value = release, onValueChange = viewModel::setDeEsserReleaseMs, valueRange = 10f..500f)

        Text(
            text = stringResource(R.string.vocal_deesser_mix, "%.2f".format(mix)),
            fontSize = ScType.S12, color = ScColors.TextMain,
        )
        Slider(value = mix, onValueChange = viewModel::setDeEsserMix, valueRange = 0f..1f)

        ScInfoChip(
            body = stringResource(R.string.vocal_deesser_info),
            title = stringResource(R.string.vocal_section_deesser),
            trailing = {
                ScAdvChip(
                    text = stringResource(R.string.common_reset_default),
                    active = false,
                ) { viewModel.resetDeEsserDefaults() }
            },
        )
    }
}

/** 清晰度激励参数：4 个滑块（起点/强度/加入量/上限）。 */
@Composable
private fun ScExciterDetailContent(viewModel: MainViewModel) {
    val freq by viewModel.exciterFreqHz.collectAsStateWithLifecycle()
    val drive by viewModel.exciterDrive.collectAsStateWithLifecycle()
    val mix by viewModel.exciterMix.collectAsStateWithLifecycle()
    val ceil by viewModel.exciterCeilHz.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = stringResource(R.string.vocal_exciter_freq, "%.0f".format(freq)),
            fontSize = ScType.S12, color = ScColors.TextMain,
        )
        Slider(value = freq, onValueChange = viewModel::setExciterFreqHz, valueRange = 1200f..9000f)

        Text(
            text = stringResource(R.string.vocal_exciter_drive, "%.2f".format(drive)),
            fontSize = ScType.S12, color = ScColors.TextMain,
        )
        Slider(value = drive, onValueChange = viewModel::setExciterDrive, valueRange = 0f..1f)

        Text(
            text = stringResource(R.string.vocal_exciter_mix, "%.2f".format(mix)),
            fontSize = ScType.S12, color = ScColors.TextMain,
        )
        Slider(value = mix, onValueChange = viewModel::setExciterMix, valueRange = 0f..1f)

        Text(
            text = stringResource(R.string.vocal_exciter_ceil, "%.0f".format(ceil)),
            fontSize = ScType.S12, color = ScColors.TextMain,
        )
        Slider(value = ceil, onValueChange = viewModel::setExciterCeilHz, valueRange = 6000f..20000f)

        ScInfoChip(
            body = stringResource(R.string.vocal_exciter_info),
            title = stringResource(R.string.vocal_section_exciter),
            trailing = {
                ScAdvChip(
                    text = stringResource(R.string.common_reset_default),
                    active = false,
                ) { viewModel.resetExciterDefaults() }
            },
        )
    }
}

/** 清晰度（四模式高频提亮）：模式四选一 + 强度 0~14 dB；高音增强模式可调高架频率。 */
@Composable
private fun ScClarityDetailContent(viewModel: MainViewModel) {
    val mode by viewModel.clarityMode.collectAsStateWithLifecycle()
    val gain by viewModel.clarityGainDb.collectAsStateWithLifecycle()
    val shelfHz by viewModel.clarityShelfHz.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.vocal_clarity_mode),
                fontSize = ScType.S11,
                color = ScColors.TextSub,
            )
            Spacer(Modifier.width(6.dp))
            val modes = listOf(
                0 to R.string.vocal_clarity_mode_natural,
                1 to R.string.vocal_clarity_mode_ozone,
                2 to R.string.vocal_clarity_mode_hifi,
                3 to R.string.vocal_clarity_mode_treble,
            )
            for ((m, res) in modes) {
                ScAdvChip(
                    text = stringResource(res),
                    active = mode == m,
                ) { viewModel.setClarityMode(m) }
                Spacer(Modifier.width(4.dp))
            }
        }

        if (mode == 3) {
            Text(
                text = stringResource(R.string.vocal_clarity_freq, "%.0f".format(shelfHz)),
                fontSize = ScType.S12,
                color = ScColors.TextMain,
            )
            Slider(
                value = shelfHz,
                onValueChange = viewModel::setClarityShelfHz,
                valueRange = 3000f..12000f,
            )
        }

        Text(
            text = stringResource(R.string.vocal_clarity_gain, "%.1f".format(gain)),
            fontSize = ScType.S12,
            color = ScColors.TextMain,
        )
        Slider(value = gain, onValueChange = viewModel::setClarityGainDb, valueRange = 0f..14f)

        ScInfoChip(
            body = stringResource(R.string.vocal_clarity_info),
            title = stringResource(R.string.vocal_section_clarity),
        )
    }
}
