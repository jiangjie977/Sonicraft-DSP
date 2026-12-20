/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.jiangjie.Sonicraft.update

/** 一份远程更新清单（update.json）。 */
data class UpdateManifest(
    val versionCode: Int,
    val versionName: String,
    val url: String,
    val sha256: String,
    /** 清单里的 APK 字节数；-1 表示未提供。 */
    val size: Long,
    val note: String,
) {
    /** 下载落盘的确定性文件名（按 versionCode，避免同版本名覆盖）。 */
    fun apkFileName(): String = "Sonicraft-${versionCode}.apk"
}

/** 检查更新的结果。 */
sealed interface UpdateCheckResult {
    data class Available(
        val manifest: UpdateManifest,
        val source: UpdateSource,
        val fallbackUsed: Boolean,
    ) : UpdateCheckResult

    data class UpToDate(
        val source: UpdateSource,
        val currentVersionName: String,
    ) : UpdateCheckResult

    data class Failed(val message: String) : UpdateCheckResult
}
