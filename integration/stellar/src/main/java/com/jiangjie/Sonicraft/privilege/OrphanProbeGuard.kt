/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft.privilege

/**
 * 孤儿 loopback 探针清理保护（零打断）。
 *
 * 正常启动不 pkill 旧探针：Stellar 服务端按版本/令牌复用，Shizuku 按版本复用；
 * 仅在确认「存在同 suffix 残留探针进程」且「当前没有活跃媒体播放」时才清理，
 * 避免服务端重启后残留旧进程与新探针两份 AudioPolicy 抢路由。
 *
 * 三态原则：无法判定播放状态时不清理（保守优先保播放）。
 */
internal object OrphanProbeGuard {

    /**
     * 任意活跃音频播放：true / false / null=不可判定。
     *
     * 不只 MEDIA：来电/微信语音通话(VOICE_COMMUNICATION)、系统铃声/通知
     * (NOTIFICATION_RINGTONE/NOTIFICATION)、闹钟(ALARM)、提示音等都必须算「活跃」，
     * 这些期间禁止 nudgeRouting（切 speakerphone）、清理探针、重启链路，遵守通话优先。
     */
    fun activeMediaPlaying(client: PrivilegedClient): Boolean? {
        val r = runCatching { client.runCommand("dumpsys", "audio") }.getOrNull() ?: return null
        if (r.exitCode != 0 || r.stdout.isBlank()) return null
        return r.stdout.lineSequence().any {
            it.contains("state:started") && it.contains("usage=USAGE_")
        }
    }

    /** 是否存在名字精确匹配的残留探针进程：true / false / null=不可判定 */
    fun hasProcess(client: PrivilegedClient, procName: String): Boolean? {
        val r = runCatching { client.runCommand("ps", "-A") }.getOrNull() ?: return null
        if (r.exitCode != 0 || r.stdout.isBlank()) return null
        return r.stdout.lineSequence().any { line ->
            line.trim().split(Regex("\\s+")).lastOrNull() == procName
        }
    }

    /**
     * 仅当「无活跃媒体播放」且「存在同 suffix 探针残留」时清理一次。
     *
     * @param procName 进程名（如 `com.jiangjie.Sonicraft:loopback_probe`）
     * @param pkillPattern 传给 `pkill -f` 的匹配串
     * @return true 表示已执行清理
     */
    fun cleanupOrphanIfSafe(
        client: PrivilegedClient,
        procName: String,
        pkillPattern: String = procName,
    ): Boolean {
        if (hasProcess(client, procName) != true) return false
        if (activeMediaPlaying(client) != false) return false
        runCatching { client.runCommand("pkill", "-f", pkillPattern) }
        return true
    }
}
