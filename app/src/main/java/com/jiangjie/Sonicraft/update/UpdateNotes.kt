/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft.update

/**
 * 把 RELEASE_NOTES.md 的指定版本段转成弹窗可直接显示的纯文本。
 *
 * 发行说明源文件是 Markdown，直接塞进更新弹窗会裸露 `#` / `**` / `>` 且被截断；
 * 这里按版本标题截取并做轻量清洗：版本标题留纯文本，`### 小节` 转 `【小节】`，
 * `> 引言` 去引用符，`**加粗**` 去星号，保留 `- ` 条目与空行分段。
 *
 * 天花板：仅支持当前 RELEASE_NOTES.md 的 `## vX.Y.Z` 标题格式；
 * 若远端改了标题层级，会回退到 update.json 的 note 文本。
 * 升级路径：把发行说明拆成独立纯文本文件（如 release_notes/vX.Y.Z.txt），
 * 客户端直接读取，不再依赖 Markdown 解析。
 */
object UpdateNotes {
    fun extractPlain(markdown: String, versionName: String? = null): String {
        val lines = markdown.replace("\r\n", "\n").split("\n")
        val prefix = versionName?.let { "## v$it" }
        val start = lines.indexOfFirst { line ->
            val t = line.trimStart()
            if (prefix != null) {
                t.startsWith(prefix) && (
                    t.length == prefix.length ||
                        !t[prefix.length].isLetterOrDigit() && t[prefix.length] != '.'
                    )
            } else {
                t.startsWith("## v")
            }
        }
        if (start < 0) return ""
        val end = (start + 1 until lines.size).firstOrNull { i ->
            lines[i].trimStart().startsWith("## v")
        } ?: lines.size
        val out = ArrayList<String>()
        for (line in lines.subList(start, end)) {
            val t = line.trim().trimEnd()
            val cleaned = when {
                t.startsWith("## v") && out.isEmpty() -> t.removePrefix("## ").trim()
                t.startsWith("### ") -> "【" + t.removePrefix("### ").trim() + "】"
                t.startsWith("> ") -> cleanInline(t.removePrefix("> ").trim())
                t.startsWith("# ") -> ""
                t.startsWith("- ") -> "- " + cleanInline(t.removePrefix("- ").trim())
                t.isEmpty() -> ""
                else -> cleanInline(t)
            }
            if (cleaned.isEmpty() && out.isNotEmpty() && out.last().isEmpty()) continue
            out.add(cleaned)
        }
        return out.joinToString("\n").trim()
    }

    private fun cleanInline(s: String): String = s
        .replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
        .replace(Regex("`([^`]+)`"), "$1")
        .replace(Regex("\\[([^\\]]+)\\]\\([^)]+\\)"), "$1")
}
