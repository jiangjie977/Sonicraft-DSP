/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * 应用内更新的来源枚举。
 *
 * 只描述“去哪读更新清单”，不承载下载/解析逻辑；业务层只认 UpdateSource，
 * 不写死 URL。持久化存稳定的 key（不存 ordinal / name，避免枚举改名/重排后失效）。
 *
 * 当前托管假设（待发布时最终确认）：
 *  - GITEE：Gitee 展示仓根目录 update.json（raw 直链，国内可匿名访问）
 *  - GITHUB：GitHub 源码仓根目录 update.json（raw 直链，作为备源自动回退）
 * 清单内的 url 字段决定 APK 实际下载地址（可指向对象存储 / Release 资产 / 仓库直存）。
 */
package com.jiangjie.Sonicraft.update

import androidx.annotation.StringRes
import com.jiangjie.Sonicraft.R

enum class UpdateSource(
    val key: String,
    @StringRes val labelRes: Int,
    val manifestUrl: String,
    /** 发行说明源文件（按版本段提取纯文本，不依赖 update.json 的静态 note）。 */
    val releaseNotesUrl: String,
    val extraHeaders: Map<String, String> = emptyMap(),
) {
    GITEE(
        key = "gitee",
        labelRes = R.string.update_source_gitee,
        manifestUrl = "https://gitee.com/jiangjie977/Sonicraft-DSP/raw/master/update.json",
        releaseNotesUrl = "https://gitee.com/jiangjie977/Sonicraft-DSP/raw/master/RELEASE_NOTES.md",
        extraHeaders = mapOf(
            "Accept" to "application/json",
            "Cache-Control" to "no-cache",
        ),
    ),
    GITHUB(
        key = "github",
        labelRes = R.string.update_source_github,
        manifestUrl = "https://raw.githubusercontent.com/jiangjie977/Sonicraft-DSP/main/update.json",
        releaseNotesUrl = "https://raw.githubusercontent.com/jiangjie977/Sonicraft-DSP/main/RELEASE_NOTES.md",
        extraHeaders = mapOf(
            "Accept" to "application/json",
            "Cache-Control" to "no-cache",
        ),
    ),
    ;

    /** 失败自动回退顺序：当前源优先，其余源按枚举顺序兜底。 */
    fun fallbackOrder(): List<UpdateSource> = listOf(this) + entries.filter { it != this }

    companion object {
        /** 默认主源（国内优先）。 */
        val DEFAULT = GITEE

        /** 未知/空/脏值一律回落默认，不崩。 */
        fun fromKey(key: String?): UpdateSource =
            entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}
