/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jiangjie.Sonicraft.R
import com.jiangjie.Sonicraft.MainViewModel
import com.jiangjie.Sonicraft.ui.components.ScCard
import com.jiangjie.Sonicraft.ui.theme.ScColors
import com.jiangjie.Sonicraft.ui.theme.ScType
import com.jiangjie.Sonicraft.ui.components.ScAlertDialog

/** 弹窗类型（一个 state 管三种全文展示，避免三个布尔量互相打架） */
private enum class ComplianceDoc { POLICY, PERMISSION, LICENSE }

/**
 * 「我的 → 隐私与合规」。
 *
 * 合规依据：
 *  - 工信部要求隐私政策**随时可查阅**，不能只在首启弹一次（否则属「未提供查阅途径」）；
 *  - 用户需有**撤回同意**与**清除数据**的入口；
 *  - 项目以 GPL-3.0-only 分发，**分发 APK 时有义务告知源码获取方式**。
 */
@Composable
fun PrivacyComplianceSection(viewModel: MainViewModel) {
    val ctx = LocalContext.current
    var doc by remember { mutableStateOf<ComplianceDoc?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmRevoke by remember { mutableStateOf(false) }
    var readmeOpen by remember { mutableStateOf(false) }

    val version = remember {
        runCatching {
            val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
            "${pi.versionName} (${pi.longVersionCode})"
        }.getOrDefault("-")
    }

    // 标题**放回卡内**：与「⚠ 内录机制说明」同一处理。
    // 这两张都是页面尾部的说明/合规章节，不与上方那些设置分组并列，
    // 标题在卡内更像一张独立卡片，也不会被误读成又一个分组。
    // 字号仍用 15sp Bold（与卡外 ScSectionTitle 同款），只换位置、不换层级。
    ScCard {
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = stringResource(R.string.pv_title),
                fontSize = ScType.S15,
                fontWeight = FontWeight.Bold,
                color = ScColors.TextMain,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            ComplianceRow(stringResource(R.string.pv_policy), stringResource(R.string.pv_policy_sub)) { doc = ComplianceDoc.POLICY }
            ComplianceRow(stringResource(R.string.pv_permission), stringResource(R.string.pv_permission_sub)) { doc = ComplianceDoc.PERMISSION }
            Text(
                text = stringResource(R.string.pv_collect_none),
                fontSize = ScType.S11,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            ComplianceRow(stringResource(R.string.pv_license), stringResource(R.string.pv_license_sub)) { doc = ComplianceDoc.LICENSE }
            ComplianceRow(stringResource(R.string.readme_row_title), stringResource(R.string.readme_sub)) { readmeOpen = true }
            ComplianceRow(stringResource(R.string.pv_clear_data), stringResource(R.string.pv_clear_data_sub)) {
                confirmClear = true
            }
            ComplianceRow(stringResource(R.string.pv_revoke), stringResource(R.string.pv_revoke_sub)) {
                confirmRevoke = true
            }
            Text(
                text = stringResource(R.string.pv_version, version),
                fontSize = ScType.S11,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }

    // ---- 全文弹窗 ----
    val docTitle = when (doc) {
        ComplianceDoc.POLICY -> stringResource(R.string.pv_policy)
        ComplianceDoc.PERMISSION -> stringResource(R.string.pv_permission)
        ComplianceDoc.LICENSE -> stringResource(R.string.pv_license)
        null -> ""
    }
    if (doc != null) {
        ScAlertDialog(
            onDismissRequest = { doc = null },
            title = { Text(text = docTitle, fontSize = ScType.S16, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    when (doc) {
                        ComplianceDoc.POLICY -> {
                            Text(text = privacySummary(), fontSize = ScType.S12)
                            for ((t, b) in privacySections()) {
                                Text(
                                    text = t,
                                    fontSize = ScType.S13,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(text = b, fontSize = ScType.S12, lineHeight = 17.sp)
                            }
                        }

                        ComplianceDoc.PERMISSION -> {
                            for ((name, why) in permissionRows()) {
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = "$name：",
                                        fontSize = ScType.S12,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(text = why, fontSize = ScType.S12)
                                }
                            }
                            Text(
                                text = stringResource(R.string.pv_perm_note),
                                fontSize = ScType.S11,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(
                                onClick = {
                                    runCatching {
                                        ctx.startActivity(
                                            Intent(
                                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                Uri.fromParts("package", ctx.packageName, null),
                                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    }
                                },
                            ) { Text(text = stringResource(R.string.pv_open_settings), fontSize = ScType.S12) }
                        }

                        ComplianceDoc.LICENSE -> {
                            Text(
                                text = stringResource(R.string.pv_license_body1),
                                fontSize = ScType.S12,
                                lineHeight = 17.sp,
                            )
                            // 混合许可必须写清：Stellar 代码是 MPL-2.0，不能笼统说"全项目 GPL"
                            Text(
                                text = stringResource(R.string.pv_license_body2),
                                fontSize = ScType.S12,
                                lineHeight = 17.sp,
                            )
                            Text(
                                text = stringResource(R.string.pv_license_body3),
                                fontSize = ScType.S12,
                                lineHeight = 17.sp,
                            )
                            Text(
                                text = stringResource(R.string.pv_license_contact),
                                fontSize = ScType.S12,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = stringResource(R.string.pv_license_footnote),
                                fontSize = ScType.S11,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 16.sp,
                            )
                        }

                        null -> Unit
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { doc = null }) { Text(stringResource(R.string.common_close)) }
            },
        )
    }

    // ---- 清除诊断数据确认 ----
    if (confirmClear) {
        ScAlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.pv_clear_data)) },
            text = {
                Text(
                    text = stringResource(R.string.pv_clear_msg),
                    fontSize = ScType.S12,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    viewModel.clearDiagnosticData()
                }) { Text(stringResource(R.string.pv_clear_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.common_cancel)) }
            },
        )
    }

    // ---- 撤回同意确认 ----
    if (confirmRevoke) {
        ScAlertDialog(
            onDismissRequest = { confirmRevoke = false },
            title = { Text(stringResource(R.string.pv_revoke)) },
            text = {
                Text(
                    text = stringResource(R.string.pv_revoke_msg),
                    fontSize = ScType.S12,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmRevoke = false
                    viewModel.revokePrivacyConsent()
                    // 重建 Activity：门控开关用 remember（非 saveable），重建后会重新读 prefs
                    (ctx as? Activity)?.recreate()
                }) { Text(stringResource(R.string.pv_revoke_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRevoke = false }) { Text(stringResource(R.string.common_cancel)) }
            },
        )
    }

    // ---- README（应用内说明）· 页内可切 简体中文 / English ----
    if (readmeOpen) {
        // 用 resources.configuration 判断当前生效语言（per-app locale 已应用到 Resources；
        // LocalConfiguration 在本机取到的仍是系统语言，会把英文界面默认成中文）
        val resLocales = ctx.resources.configuration.locales
        val sysZh = resLocales[0]?.language?.startsWith("zh") == true
        var readmeZh by remember { mutableStateOf(sysZh) }
        val readmeScroll = rememberScrollState()
        androidx.compose.runtime.LaunchedEffect(readmeZh) { readmeScroll.scrollTo(0) }
        ScAlertDialog(
            onDismissRequest = { readmeOpen = false },
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.readme_title),
                        fontSize = ScType.S16,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { readmeZh = true }) {
                        Text(
                            text = stringResource(R.string.readme_lang_zh),
                            fontSize = ScType.S11,
                            fontWeight = if (readmeZh) FontWeight.Bold else FontWeight.Normal,
                            color = if (readmeZh) ScColors.Primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { readmeZh = false }) {
                        Text(
                            text = stringResource(R.string.readme_lang_en),
                            fontSize = ScType.S11,
                            fontWeight = if (readmeZh) FontWeight.Normal else FontWeight.Bold,
                            color = if (readmeZh) MaterialTheme.colorScheme.onSurfaceVariant else ScColors.Primary,
                        )
                    }
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(readmeScroll),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val sections = if (readmeZh) README_SECTIONS_ZH else README_SECTIONS_EN
                    for (sec in sections) {
                        Text(text = sec.title, fontSize = ScType.S13, fontWeight = FontWeight.Bold)
                        Text(text = sec.body, fontSize = ScType.S12, lineHeight = 17.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { readmeOpen = false }) { Text(stringResource(R.string.common_close)) }
            },
        )
    }
}

@Composable
private fun ComplianceRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, fontSize = ScType.S13)
            Text(
                text = subtitle,
                fontSize = ScType.S11,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = "›",
            fontSize = ScType.S18,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
