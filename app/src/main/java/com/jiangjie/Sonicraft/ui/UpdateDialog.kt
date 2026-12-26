/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.jiangjie.Sonicraft.ui

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jiangjie.Sonicraft.R
import com.jiangjie.Sonicraft.ui.components.ScAlertDialog
import com.jiangjie.Sonicraft.ui.theme.ScColors
import com.jiangjie.Sonicraft.ui.theme.ScType
import com.jiangjie.Sonicraft.update.DownloadState
import com.jiangjie.Sonicraft.update.UpdateCenter
import com.jiangjie.Sonicraft.update.UpdateChecker

/**
 * 全局更新弹窗：检查到新版本 / 自动检查命中时由 MainScreen 根部承载。
 * 下载与安装全部由 UpdateCenter 状态机驱动；本文件只做展示。
 */
@Composable
fun UpdateCenterDialog() {
    val context = LocalContext.current
    val release by UpdateCenter.release.collectAsStateWithLifecycle()
    val download by UpdateCenter.download.collectAsStateWithLifecycle()
    val installMessage by UpdateCenter.installMessage.collectAsStateWithLifecycle()
    val manifest = release ?: return
    val currentVersion = remember { UpdateChecker.currentVersionName(context) }

    ScAlertDialog(
        onDismissRequest = {
            if (download !is DownloadState.Downloading) UpdateCenter.dismissRelease()
        },
        title = { Text(stringResource(R.string.update_found_title, manifest.versionName)) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.update_current_version, currentVersion.ifBlank { "-" }),
                    fontSize = ScType.S12,
                    color = ScColors.TextSub,
                )
                if (manifest.note.isNotBlank()) {
                    Text(
                        text = manifest.note,
                        fontSize = ScType.S13,
                        lineHeight = 19.sp,
                        color = ScColors.TextMain,
                    )
                }
                when (val d = download) {
                    is DownloadState.Downloading -> {
                        val pct = (d.progress * 100).toInt()
                        val done = Formatter.formatShortFileSize(context, d.downloaded)
                        val total = if (d.total > 0L) Formatter.formatShortFileSize(context, d.total) else "?"
                        Text(
                            text = stringResource(R.string.update_downloading, pct, done, total),
                            fontSize = ScType.S12,
                            color = ScColors.TextSub,
                        )
                    }
                    is DownloadState.Failed -> {
                        Text(
                            text = stringResource(R.string.update_download_failed, d.message),
                            fontSize = ScType.S12,
                            color = ScColors.Danger,
                        )
                    }
                    is DownloadState.Ready -> {
                        Text(
                            text = installMessage ?: stringResource(R.string.update_install_ready),
                            fontSize = ScType.S12,
                            color = if (installMessage != null) ScColors.Danger else ScColors.TextSub,
                        )
                    }
                    DownloadState.Idle -> {
                        installMessage?.let {
                            Text(text = it, fontSize = ScType.S12, color = ScColors.Danger)
                        }
                    }
                }
            }
        },
        confirmButton = {
            when (val d = download) {
                is DownloadState.Downloading -> {
                    Text(
                        text = "${(d.progress * 100).toInt()}%",
                        fontSize = ScType.S12,
                        color = ScColors.Primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
                is DownloadState.Failed -> {
                    TextButton(onClick = { UpdateCenter.startDownload(context, manifest) }) {
                        Text(stringResource(R.string.update_retry))
                    }
                }
                is DownloadState.Ready -> {
                    TextButton(onClick = { UpdateCenter.installNow(context, d.filePath) }) {
                        Text(stringResource(R.string.update_install_now))
                    }
                }
                DownloadState.Idle -> {
                    TextButton(onClick = { UpdateCenter.startDownload(context, manifest) }) {
                        Text(stringResource(R.string.update_now))
                    }
                }
            }
        },
        dismissButton = {
            if (download is DownloadState.Downloading) {
                TextButton(onClick = { UpdateCenter.cancelDownload() }) {
                    Text(stringResource(R.string.update_cancel_download))
                }
            } else {
                TextButton(onClick = { UpdateCenter.dismissRelease() }) {
                    Text(stringResource(R.string.update_later))
                }
            }
        },
    )
}
