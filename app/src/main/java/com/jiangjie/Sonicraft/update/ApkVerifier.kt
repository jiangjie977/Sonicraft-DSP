/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * 安装包安全校验：下载完成后、安装前对 APK 文件做完整校验。
 *
 * 校验顺序（任一失败即拒绝并给出原因）：
 *  1. 大小（>=512KB）与 ZIP 文件头 PK\x03\x04
 *  2. ZIP 可打开且包含 AndroidManifest.xml
 *  3. getPackageArchiveInfo 可解析
 *  4. 包名必须等于当前应用包名
 *  5. 签名证书集合必须与当前已安装应用一致（防替换安装）
 *  6. versionCode 必须严格高于当前已安装版本（防降级/同版重装）
 *  7. SHA-256 必须存在且与清单一致（缺失/格式错直接拒绝）
 */
package com.jiangjie.Sonicraft.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import com.jiangjie.Sonicraft.R
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.zip.ZipFile

object ApkVerifier {
    private const val MIN_APK_BYTES = 512L * 1024L
    private val SHA256_RE = Regex("^[0-9a-f]{64}$")
    private const val HEX = "0123456789abcdef"

    data class Result(val valid: Boolean, val reason: String?)

    fun validate(context: Context, file: File, expectedSha256: String?): Result {
        if (!file.isFile || file.length() < MIN_APK_BYTES) {
            return fail(context.getString(R.string.update_verify_incomplete))
        }
        val magic = ByteArray(4)
        try {
            FileInputStream(file).use { ins ->
                if (ins.read(magic) < 4) return fail(context.getString(R.string.update_verify_incomplete))
            }
        } catch (e: Exception) {
            return fail(context.getString(R.string.update_verify_incomplete))
        }
        if (magic[0] != 0x50.toByte() || magic[1] != 0x4B.toByte() ||
            magic[2] != 0x03.toByte() || magic[3] != 0x04.toByte()
        ) {
            return fail(context.getString(R.string.update_verify_incomplete))
        }
        try {
            ZipFile(file).use { zip ->
                val manifest = zip.getEntry("AndroidManifest.xml")
                if (manifest == null || !zip.entries().hasMoreElements()) {
                    return fail(context.getString(R.string.update_verify_zip))
                }
            }
        } catch (e: Exception) {
            return fail(context.getString(R.string.update_verify_zip))
        }

        val pm = context.packageManager
        val archiveInfo = try {
            pm.getPackageArchiveInfo(file.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
        } catch (e: Exception) {
            return fail(context.getString(R.string.update_verify_exception, e.message ?: e.javaClass.simpleName))
        } ?: return fail(context.getString(R.string.update_verify_parse))

        if (archiveInfo.packageName != context.packageName) {
            return fail(
                context.getString(
                    R.string.update_verify_package,
                    archiveInfo.packageName ?: "-",
                    context.packageName,
                ),
            )
        }

        val installedInfo = try {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        } catch (e: Exception) {
            return fail(context.getString(R.string.update_verify_exception, e.message ?: e.javaClass.simpleName))
        }
        val installedSigners = signerDigests(pm, context.packageName, installedInfo, isArchive = false)
        val archiveSigners = signerDigests(pm, archiveInfo.packageName, archiveInfo, isArchive = true, archivePath = file.absolutePath)
        if (installedSigners.isEmpty() || archiveSigners.isEmpty() || installedSigners != archiveSigners) {
            return fail(context.getString(R.string.update_verify_signer))
        }

        val installedCode = versionCodeOf(installedInfo)
        val archiveCode = versionCodeOf(archiveInfo)
        if (archiveCode <= installedCode) {
            return fail(context.getString(R.string.update_verify_version, archiveCode, installedCode))
        }

        val expected = expectedSha256?.trim()?.lowercase()?.removePrefix("sha256:")
        if (expected.isNullOrEmpty() || !SHA256_RE.matches(expected)) {
            return fail(context.getString(R.string.update_verify_sha_missing))
        }
        val actual = try {
            sha256Hex(file)
        } catch (e: Exception) {
            return fail(context.getString(R.string.update_verify_exception, e.message ?: e.javaClass.simpleName))
        }
        if (actual != expected) {
            return fail(context.getString(R.string.update_verify_sha))
        }
        return Result(true, null)
    }

    private fun fail(reason: String) = Result(false, reason)

    private fun versionCodeOf(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= 28) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }

    private fun signerDigests(
        pm: PackageManager,
        packageName: String?,
        info: PackageInfo,
        isArchive: Boolean,
        archivePath: String? = null,
    ): Set<String> {
        var sigs = extractSignatures(info)
        if (sigs.isEmpty()) {
            // 兜底：部分 ROM 对 archive 的 signingInfo 不填充，退回旧版 GET_SIGNATURES。
            try {
                val legacy = if (isArchive && archivePath != null) {
                    pm.getPackageArchiveInfo(archivePath, PackageManager.GET_SIGNATURES)
                } else if (packageName != null) {
                    pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
                } else {
                    null
                }
                if (legacy != null) sigs = extractSignatures(legacy)
            } catch (_: Exception) {
                // 保持空集合，由调用方判签名不一致
            }
        }
        return sigs.map { sha256Hex(it.toByteArray()) }.toSet()
    }

    private fun extractSignatures(info: PackageInfo): List<android.content.pm.Signature> {
        if (Build.VERSION.SDK_INT >= 28) {
            val si = info.signingInfo
            if (si != null) {
                val arr = if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
                if (arr != null && arr.isNotEmpty()) return arr.toList()
            }
        }
        @Suppress("DEPRECATION")
        val legacy = info.signatures
        return if (legacy != null) legacy.toList() else emptyList()
    }

    fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { ins ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = ins.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return hex(digest.digest())
    }

    fun sha256Hex(bytes: ByteArray): String = hex(MessageDigest.getInstance("SHA-256").digest(bytes))

    private fun hex(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            sb.append(HEX[v ushr 4]).append(HEX[v and 0x0F])
        }
        return sb.toString()
    }
}
