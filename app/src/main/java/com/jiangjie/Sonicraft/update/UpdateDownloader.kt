/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * 自研更新包下载器（不依赖 DownloadManager / 第三方库）。
 *
 * 行为：
 *  - 下载到 filesDir/updates/Sonicraft-<versionCode>.apk.part，可取消（取消/异常删临时文件）；
 *  - 64KB 缓冲流式写盘，边下边抛进度（downloaded / total）；
 *  - 校验 HTTP 2xx、Content-Length 与实际长度、清单 size，再跑 ApkVerifier
 *    （包名/签名/versionCode/SHA-256）；全部通过才 rename 成正式 .apk；
 *  - 已有通过校验的同版本缓存直接复用，不重复下载。
 */
package com.jiangjie.Sonicraft.update

import android.content.Context
import com.jiangjie.Sonicraft.R
import com.jiangjie.Sonicraft.core.common.SonicraftLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

object UpdateDownloader {
    private const val TAG = "UpdateDownloader"
    private const val CONNECT_TIMEOUT_MS = 30_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val BUFFER_BYTES = 64 * 1024

    class UpdateDownloadException(message: String) : Exception(message)

    fun updatesDir(context: Context): File = File(context.filesDir, "updates")

    /** 已有同版本缓存且校验通过 → 返回缓存文件；否则 null。 */
    fun findValidCached(context: Context, manifest: UpdateManifest): File? {
        val file = File(updatesDir(context), manifest.apkFileName())
        if (!file.isFile) return null
        val verify = ApkVerifier.validate(context, file, manifest.sha256)
        if (!verify.valid) {
            runCatching { file.delete() }
            return null
        }
        return file
    }

    suspend fun download(
        context: Context,
        manifest: UpdateManifest,
        onProgress: (downloaded: Long, total: Long) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val dir = updatesDir(app)
        if (!dir.exists() && !dir.mkdirs()) {
            throw UpdateDownloadException(app.getString(R.string.update_download_dir_failed))
        }
        findValidCached(app, manifest)?.let { cached ->
            onProgress(cached.length(), cached.length())
            return@withContext cached
        }
        val finalFile = File(dir, manifest.apkFileName())
        val partFile = File(dir, manifest.apkFileName() + ".part")
        runCatching { if (partFile.exists()) partFile.delete() }

        val conn: HttpURLConnection
        try {
            conn = (URL(manifest.url).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Sonicraft/${manifest.versionName.ifBlank { "unknown" }}")
                // 禁压缩，避免 Content-Length 与实际落盘字节不一致
                setRequestProperty("Accept-Encoding", "identity")
            }
        } catch (e: Exception) {
            throw UpdateDownloadException(e.message ?: app.getString(R.string.update_download_failed_generic))
        }

        var output: FileOutputStream? = null
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw UpdateDownloadException(app.getString(R.string.update_download_http, code))
            }
            val contentLength = conn.contentLengthLong
            val total = if (contentLength > 0) contentLength else manifest.size
            var downloaded = 0L
            onProgress(0L, total)
            conn.inputStream.use { input ->
                FileOutputStream(partFile).also { output = it }.use { out ->
                    val buf = ByteArray(BUFFER_BYTES)
                    while (true) {
                        if (!isActive) throw CancellationException("download cancelled")
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        downloaded += n
                        onProgress(downloaded, total)
                    }
                    out.flush()
                    runCatching { out.fd.sync() }
                }
                output = null
            }

            val actualSize = partFile.length()
            if (contentLength >= 0L && actualSize != contentLength) {
                throw UpdateDownloadException(
                    app.getString(R.string.update_download_incomplete, actualSize, contentLength),
                )
            }
            if (manifest.size >= 0L && actualSize != manifest.size) {
                throw UpdateDownloadException(
                    app.getString(R.string.update_download_incomplete, actualSize, manifest.size),
                )
            }

            val verify = ApkVerifier.validate(app, partFile, manifest.sha256)
            if (!verify.valid) {
                throw UpdateDownloadException(
                    verify.reason ?: app.getString(R.string.update_verify_failed),
                )
            }
            if (finalFile.exists()) runCatching { finalFile.delete() }
            if (!partFile.renameTo(finalFile)) {
                throw UpdateDownloadException(app.getString(R.string.update_download_rename_failed))
            }
            onProgress(actualSize, actualSize)
            return@withContext finalFile
        } catch (ce: CancellationException) {
            runCatching { output?.close() }
            runCatching { partFile.delete() }
            throw ce
        } catch (e: UpdateDownloadException) {
            runCatching { output?.close() }
            runCatching { partFile.delete() }
            SonicraftLog.w(TAG, "download failed: ${e.message}")
            throw e
        } catch (e: Exception) {
            runCatching { output?.close() }
            runCatching { partFile.delete() }
            SonicraftLog.w(TAG, "download failed: ${e.message}")
            throw UpdateDownloadException(e.message ?: app.getString(R.string.update_download_failed_generic))
        } finally {
            conn.disconnect()
        }
    }

    /** 启动时清理：删 .part、删不高于当前 versionCode 的旧包，只保留最高版本的一个候选包。 */
    fun cleanup(context: Context) {
        val dir = updatesDir(context)
        val files = dir.listFiles() ?: return
        val currentCode = UpdateChecker.currentVersionCode(context)
        val nameRe = Regex("^Sonicraft-(\\d+)\\.apk$")
        var best: File? = null
        var bestCode = -1L
        for (f in files) {
            if (!f.isFile) continue
            when {
                f.name.endsWith(".part") -> runCatching { f.delete() }
                f.name.endsWith(".apk") -> {
                    val code = nameRe.find(f.name)?.groupValues?.get(1)?.toLongOrNull() ?: -1L
                    if (code <= currentCode) {
                        runCatching { f.delete() }
                    } else if (code > bestCode) {
                        runCatching { best?.delete() }
                        best = f
                        bestCode = code
                    } else {
                        runCatching { f.delete() }
                    }
                }
            }
        }
    }
}
