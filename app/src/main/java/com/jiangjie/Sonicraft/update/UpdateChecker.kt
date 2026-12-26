/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * 应用内更新检查器：零第三方依赖（HttpURLConnection + org.json）。
 *
 * 设计约束：
 *  - 清单字段严格校验：versionCode > 0、https URL、sha256 必须为 64 位 hex；
 *    缺失/畸形直接判失败，不带病进入下载。
 *  - 更新源失败自动回退：当前源失败（网络/HTTP/解析）才试其余源；已拿到
 *    “有新版本 / 已最新”的有效结果则不再请求别的源。
 *  - 所有网络调用在 Dispatchers.IO；单次连接/读取超时 8s（主源失败再回退另一源）。
 */
package com.jiangjie.Sonicraft.update

import android.content.Context
import com.jiangjie.Sonicraft.R
import com.jiangjie.Sonicraft.core.common.SonicraftLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

object UpdateChecker {
    private const val TAG = "UpdateChecker"
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 8_000
    private const val MAX_MANIFEST_CHARS = 256 * 1024
    private val SHA256_RE = Regex("^[0-9a-f]{64}$")

    fun currentVersionName(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
    }.getOrDefault("")

    fun currentVersionCode(context: Context): Long = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        @Suppress("DEPRECATION")
        if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
    }.getOrDefault(0L)

    /**
     * 按当前源优先、其余源兜底的顺序检查更新。
     * 只有网络/HTTP/解析失败才回退；成功拿到结果即返回。
     */
    suspend fun checkWithFallback(
        context: Context,
        selected: UpdateSource,
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val currentCode = currentVersionCode(app)
        val currentName = currentVersionName(app)
        val errors = ArrayList<String>()
        for ((index, source) in selected.fallbackOrder().withIndex()) {
            when (val result = checkSource(app, source, currentCode, currentName)) {
                is UpdateCheckResult.Available -> {
                    if (index > 0) {
                        SonicraftLog.i(TAG, "source ${source.key} succeeded as fallback")
                    }
                    // 发行说明优先按当前版本从 RELEASE_NOTES.md 动态提取纯文本；
                    // 拉取失败时保留 update.json 的 note（发版脚本同样生成纯文本）作为兜底。
                    val notes = fetchReleaseNotes(app, source, result.manifest.versionName)
                    return@withContext UpdateCheckResult.Available(
                        manifest = if (notes.isNullOrBlank()) {
                            result.manifest
                        } else {
                            result.manifest.copy(note = notes)
                        },
                        source = source,
                        fallbackUsed = index > 0,
                    )
                }
                is UpdateCheckResult.UpToDate -> {
                    return@withContext UpdateCheckResult.UpToDate(source, currentName)
                }
                is UpdateCheckResult.Failed -> {
                    errors.add("${source.key}: ${result.message}")
                }
            }
        }
        UpdateCheckResult.Failed(errors.joinToString("; "))
    }

    private fun checkSource(
        context: Context,
        source: UpdateSource,
        currentCode: Long,
        currentName: String,
    ): UpdateCheckResult {
        return try {
            val text = fetchManifest(context, source, currentName)
            val manifest = parseManifest(text).getOrElse { e ->
                return UpdateCheckResult.Failed(
                    context.getString(R.string.update_manifest_invalid, e.message ?: ""),
                )
            }
            if (manifest.versionCode > currentCode) {
                UpdateCheckResult.Available(manifest, source, false)
            } else {
                UpdateCheckResult.UpToDate(source, currentName)
            }
        } catch (e: Exception) {
            SonicraftLog.w(TAG, "check ${source.key} failed: ${e.message}")
            UpdateCheckResult.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    private fun fetchManifest(context: Context, source: UpdateSource, currentName: String): String =
        fetchText(
            context = context,
            baseUrl = source.manifestUrl,
            headers = source.extraHeaders,
            currentName = currentName,
        )

    /** 按当前源优先、其余源兜底拉取 RELEASE_NOTES.md 的指定版本纯文本。 */
    private fun fetchReleaseNotes(
        context: Context,
        source: UpdateSource,
        versionName: String,
    ): String? {
        val currentName = currentVersionName(context)
        for (s in source.fallbackOrder()) {
            val plain = runCatching {
                val text = fetchText(
                    context = context,
                    baseUrl = s.releaseNotesUrl,
                    headers = mapOf("Cache-Control" to "no-cache"),
                    currentName = currentName,
                )
                UpdateNotes.extractPlain(text, versionName)
            }.getOrNull()
            if (!plain.isNullOrBlank()) {
                SonicraftLog.i(TAG, "release notes loaded from ${s.key} for v$versionName")
                return plain
            }
        }
        SonicraftLog.w(TAG, "release notes unavailable for v$versionName, using manifest.note")
        return null
    }

    private fun fetchText(
        context: Context,
        baseUrl: String,
        headers: Map<String, String>,
        currentName: String,
    ): String {
        val sep = if (baseUrl.contains('?')) '&' else '?'
        val url = URL(baseUrl + sep + "t=" + System.currentTimeMillis())
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            requestMethod = "GET"
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Sonicraft/${currentName.ifBlank { "unknown" }}")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException(context.getString(R.string.update_http_error, code))
            }
            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                val sb = StringBuilder()
                val buf = CharArray(4096)
                while (true) {
                    val n = reader.read(buf)
                    if (n < 0) break
                    sb.append(buf, 0, n)
                    if (sb.length > MAX_MANIFEST_CHARS) {
                        throw IllegalStateException(context.getString(R.string.update_manifest_too_large))
                    }
                }
                return sb.toString()
            }
        } finally {
            conn.disconnect()
        }
    }

    /** 解析并严格校验 update.json（不依赖 Android，可单测）。 */
    internal fun parseManifest(text: String): Result<UpdateManifest> = runCatching {
        val json = JSONObject(text)
        val versionCode = json.getInt("versionCode")
        val versionName = json.optString("versionName", "").trim()
        val url = json.getString("url").trim()
        val sha256 = json.optString("sha256", "")
            .trim()
            .lowercase()
            .removePrefix("sha256:")
        val size = if (json.has("size")) json.optLong("size", -1L) else -1L
        val note = json.optString("note", "")
        require(versionCode > 0) { "versionCode must be > 0" }
        require(versionName.isNotEmpty()) { "versionName is required" }
        require(url.startsWith("https://", ignoreCase = true)) { "url must be https" }
        require(SHA256_RE.matches(sha256)) { "sha256 must be 64 hex chars" }
        require(size >= 0L) { "size must be >= 0" }
        UpdateManifest(
            versionCode = versionCode,
            versionName = versionName,
            url = url,
            sha256 = sha256,
            size = size,
            note = note,
        )
    }
}
