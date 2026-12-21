/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.jiangjie.Sonicraft.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jiangjie.Sonicraft.R
import com.jiangjie.Sonicraft.ui.components.ScCard
import com.jiangjie.Sonicraft.ui.theme.ScColors
import com.jiangjie.Sonicraft.ui.theme.ScType
import com.jiangjie.Sonicraft.update.UpdateCenter
import com.jiangjie.Sonicraft.update.UpdateSource
import kotlinx.coroutines.launch

/** 设置页「应用更新」段：更新源选择 + 当前版本 + 手动检查（结果/错误显示在下方）。 */
@Composable
fun ScUpdateSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val source by UpdateCenter.source.collectAsStateWithLifecycle()
    val checking by UpdateCenter.checking.collectAsStateWithLifecycle()
    val message by UpdateCenter.manualMessage.collectAsStateWithLifecycle()
    val versionName by UpdateCenter.currentVersionName.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { UpdateCenter.init(context) }

    ScSectionTitle(stringResource(R.string.dev_update_section))
    ScCard {
        Column {
            ScSettingBlock(
                title = stringResource(R.string.dev_update_source),
                subtitle = stringResource(R.string.dev_update_source_sub),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    UpdateSource.entries.forEach { s ->
                        ScAdvChip(
                            text = stringResource(s.labelRes),
                            active = source == s,
                            onClick = { UpdateCenter.setSource(context, s) },
                        )
                    }
                }
            }
            ScSettingBlock(
                title = stringResource(R.string.dev_update_check),
                subtitle = stringResource(
                    R.string.dev_update_current,
                    versionName.ifBlank { "-" },
                ),
                showDivider = false,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = { scope.launch { UpdateCenter.check(context, manual = true) } },
                        enabled = !checking,
                    ) {
                        Text(
                            stringResource(
                                if (checking) R.string.update_checking else R.string.update_check_now,
                            ),
                        )
                    }
                    message?.let {
                        Text(text = it, fontSize = ScType.S11, color = ScColors.TextSub)
                    }
                }
            }
        }
    }
}
