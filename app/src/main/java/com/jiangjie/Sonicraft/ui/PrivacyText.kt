/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.jiangjie.Sonicraft.R

/**
 * 隐私政策正文（中文在 values/，英文在 values-en/，跟随系统语言）。
 *
 * **单一来源**：首启同意页与「我的 → 隐私与合规」的全文弹窗都从这里取，
 * 避免两处文案漂移（合规要求用户随时可查阅的版本与首次同意的一致）。
 * 同步维护：`PRIVACY_POLICY.md`（仓库根目录）是提交给商店的正式版本，两者内容需保持一致。
 */
@Composable
fun privacySections(): List<Pair<String, String>> = listOf(
    stringResource(R.string.pv_sec1_title) to stringResource(R.string.pv_sec1_body),
    stringResource(R.string.pv_sec2_title) to stringResource(R.string.pv_sec2_body),
    stringResource(R.string.pv_sec3_title) to stringResource(R.string.pv_sec3_body),
    stringResource(R.string.pv_sec4_title) to stringResource(R.string.pv_sec4_body),
    stringResource(R.string.pv_sec5_title) to stringResource(R.string.pv_sec5_body),
)

/** 隐私政策顶部摘要（两处复用） */
@Composable
fun privacySummary(): String = stringResource(R.string.pv_summary)

/** 权限逐项说明（「我的 → 隐私与合规 → 权限说明」用） */
@Composable
fun permissionRows(): List<Pair<String, String>> = listOf(
    stringResource(R.string.pm_rec_title) to stringResource(R.string.pm_rec_body),
    stringResource(R.string.pm_notif_title) to stringResource(R.string.pm_notif_body),
    stringResource(R.string.pm_audio_title) to stringResource(R.string.pm_audio_body),
    stringResource(R.string.pm_pkg_title) to stringResource(R.string.pm_pkg_body),
    stringResource(R.string.pm_alarm_title) to stringResource(R.string.pm_alarm_body),
    stringResource(R.string.pm_batt_title) to stringResource(R.string.pm_batt_body),
)
