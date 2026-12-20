/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * 调起系统安装器（不静默安装）：
 * FileProvider 暴露 filesDir/updates/ 下的已校验 APK → ACTION_VIEW + 安装包 MIME。
 * 未授予“安装未知应用”时返回 NeedPermission，由界面引导去系统设置授权。
 */
package com.jiangjie.Sonicraft.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.jiangjie.Sonicraft.R
import com.jiangjie.Sonicraft.core.common.SonicraftLog
import java.io.File

object UpdateInstaller {
    private const val TAG = "UpdateInstaller"
    private const val MIME_APK = "application/vnd.android.package-archive"

    sealed interface Result {
        data object Launched : Result
        data object NeedPermission : Result
        data class Failed(val message: String) : Result
    }

    fun install(context: Context, apkFile: File): Result {
        val app = context.applicationContext
        if (!apkFile.isFile) {
            return Result.Failed(app.getString(R.string.update_install_missing))
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !app.packageManager.canRequestPackageInstalls()
        ) {
            return Result.NeedPermission
        }
        return try {
            val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, MIME_APK)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            app.startActivity(intent)
            Result.Launched
        } catch (e: Exception) {
            SonicraftLog.w(TAG, "launch installer failed: ${e.message}")
            Result.Failed(app.getString(R.string.update_install_failed, e.message ?: e.javaClass.simpleName))
        }
    }

    /** 打开系统「安装未知应用」授权页（当前应用）。 */
    fun openUnknownSourcesSettings(context: Context): Boolean {
        val app = context.applicationContext
        return runCatching {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${app.packageName}"),
            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            app.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
