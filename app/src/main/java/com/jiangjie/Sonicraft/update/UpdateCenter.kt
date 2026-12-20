/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * 应用内更新中心：全局单例状态机（检查 / 每日自动检查 / 自研下载 / 安装 / 缓存清理）。
 *
 * 状态流供设置页和全局更新弹窗共用：
 *  - release：非空即显示更新弹窗；下载成功后自动调系统安装器（未授权则引导去授权）
 *  - download：Idle / Downloading(进度) / Ready(本地已校验 APK) / Failed(原因)
 *  - checking / manualMessage：设置页手动检查用
 */
package com.jiangjie.Sonicraft.update

import android.content.Context
import android.content.SharedPreferences
import com.jiangjie.Sonicraft.R
import com.jiangjie.Sonicraft.core.common.SonicraftLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicBoolean

sealed interface DownloadState {
    data object Idle : DownloadState
    data class Downloading(val downloaded: Long, val total: Long) : DownloadState {
        val progress: Float
            get() = if (total > 0L) (downloaded.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f) else 0f
    }
    data class Ready(val filePath: String, val versionCode: Int) : DownloadState
    data class Failed(val message: String) : DownloadState
}

object UpdateCenter {
    private const val TAG = "UpdateCenter"
    private const val PREFS = "sonicraft_update"
    private const val KEY_SOURCE = "update_source"
    private const val KEY_LAST_AUTO = "last_auto_check_day"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val checkingGuard = AtomicBoolean(false)
    private var appContext: Context? = null
    private var prefs: SharedPreferences? = null
    private var downloadJob: Job? = null

    private val _source = MutableStateFlow(UpdateSource.DEFAULT)
    val source: StateFlow<UpdateSource> = _source.asStateFlow()

    private val _checking = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = _checking.asStateFlow()

    private val _release = MutableStateFlow<UpdateManifest?>(null)
    val release: StateFlow<UpdateManifest?> = _release.asStateFlow()

    private val _download = MutableStateFlow<DownloadState>(DownloadState.Idle)
    val download: StateFlow<DownloadState> = _download.asStateFlow()

    private val _manualMessage = MutableStateFlow<String?>(null)
    val manualMessage: StateFlow<String?> = _manualMessage.asStateFlow()

    private val _installMessage = MutableStateFlow<String?>(null)
    val installMessage: StateFlow<String?> = _installMessage.asStateFlow()

    private val _currentVersionName = MutableStateFlow("")
    val currentVersionName: StateFlow<String> = _currentVersionName.asStateFlow()

    /** 幂等初始化：读 prefs 的更新源与当前版本；不联网。 */
    @Synchronized
    fun init(context: Context) {
        if (appContext != null) return
        val app = context.applicationContext
        appContext = app
        prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _source.value = UpdateSource.fromKey(prefs?.getString(KEY_SOURCE, null))
        _currentVersionName.value = UpdateChecker.currentVersionName(app)
    }

    private fun appOf(context: Context): Context {
        init(context)
        return appContext ?: context.applicationContext
    }

    fun setSource(context: Context, source: UpdateSource) {
        val app = appOf(context)
        _source.value = source
        prefs?.edit()?.putString(KEY_SOURCE, source.key)?.apply()
        _manualMessage.value = null
        SonicraftLog.i(TAG, "update source -> ${source.key} (${app.packageName})")
    }

    /**
     * 启动时调用：清理旧缓存包；每个自然日最多自动检查一次；
     * 发现新版只弹窗（由用户决定是否下载安装），失败静默不打扰。
     */
    suspend fun autoCheckIfDue(context: Context) {
        val app = appOf(context)
        val p = prefs ?: return
        withContext(Dispatchers.IO) { runCatching { UpdateDownloader.cleanup(app) } }
        val today = LocalDate.now().toString()
        if (p.getString(KEY_LAST_AUTO, null) == today) return
        p.edit().putString(KEY_LAST_AUTO, today).apply()
        check(app, manual = false)
    }

    /** 手动/自动检查统一入口；失败时自动回退到另一个更新源。 */
    suspend fun check(context: Context, manual: Boolean): UpdateCheckResult {
        val app = appOf(context)
        if (!checkingGuard.compareAndSet(false, true)) {
            return UpdateCheckResult.Failed(app.getString(R.string.update_busy))
        }
        _checking.value = true
        if (manual) {
            _manualMessage.value = null
            _installMessage.value = null
        }
        try {
            val result = UpdateChecker.checkWithFallback(app, _source.value)
            when (result) {
                is UpdateCheckResult.Available -> {
                    val manifest = result.manifest
                    val cached = withContext(Dispatchers.IO) { UpdateDownloader.findValidCached(app, manifest) }
                    _installMessage.value = null
                    _download.value = if (cached != null) {
                        DownloadState.Ready(cached.absolutePath, manifest.versionCode)
                    } else {
                        DownloadState.Idle
                    }
                    _release.value = manifest
                    SonicraftLog.i(
                        TAG,
                        "update available: ${manifest.versionName} (${manifest.versionCode}) via ${result.source.key}" +
                            if (result.fallbackUsed) " [fallback]" else "",
                    )
                }
                is UpdateCheckResult.UpToDate -> {
                    if (manual) {
                        _manualMessage.value = app.getString(R.string.update_up_to_date, result.currentVersionName)
                    }
                }
                is UpdateCheckResult.Failed -> {
                    if (manual) {
                        _manualMessage.value = app.getString(R.string.update_check_failed, result.message)
                    } else {
                        SonicraftLog.w(TAG, "auto check failed: ${result.message}")
                    }
                }
            }
            return result
        } finally {
            _checking.value = false
            checkingGuard.set(false)
        }
    }

    /** 开始下载并自动拉起安装器（已有有效缓存则直接进入安装）。 */
    fun startDownload(context: Context, manifest: UpdateManifest) {
        val app = appOf(context)
        if (downloadJob?.isActive == true) return
        _installMessage.value = null
        _download.value = DownloadState.Downloading(0L, manifest.size)
        downloadJob = scope.launch {
            try {
                val file = UpdateDownloader.download(app, manifest) { downloaded, total ->
                    _download.value = DownloadState.Downloading(downloaded, total)
                }
                _download.value = DownloadState.Ready(file.absolutePath, manifest.versionCode)
                withContext(Dispatchers.Main) { launchInstall(app, file) }
            } catch (ce: CancellationException) {
                _download.value = DownloadState.Idle
                throw ce
            } catch (e: Exception) {
                _download.value = DownloadState.Failed(
                    e.message ?: app.getString(R.string.update_download_failed_generic),
                )
            } finally {
                downloadJob = null
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        _download.value = DownloadState.Idle
        _installMessage.value = null
        _release.value = null
    }

    /** 弹窗“立即安装”按钮（缓存/下载完成后的主动重试）。 */
    fun installNow(context: Context, filePath: String) {
        val app = appOf(context)
        launchInstall(app, File(filePath))
    }

    private fun launchInstall(app: Context, file: File) {
        when (val result = UpdateInstaller.install(app, file)) {
            UpdateInstaller.Result.Launched -> {
                _installMessage.value = null
                _release.value = null
                _download.value = DownloadState.Idle
            }
            UpdateInstaller.Result.NeedPermission -> {
                _installMessage.value = app.getString(R.string.update_need_install_permission)
                UpdateInstaller.openUnknownSourcesSettings(app)
            }
            is UpdateInstaller.Result.Failed -> {
                _installMessage.value = result.message
            }
        }
    }

    fun dismissRelease() {
        if (_download.value is DownloadState.Downloading) return
        _release.value = null
        _download.value = DownloadState.Idle
        _installMessage.value = null
    }
}
