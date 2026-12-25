/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft.privilege

import android.media.AudioManager

/**
 * 孤儿 loopback 探针清理保护（零打断）。
 *
 * 正常启动不 pkill 旧探针：Stellar 服务端按版本/令牌复用，Shizuku 按版本复用；
 * 仅在确认「存在同 suffix 残留探针进程」且「当前没有活跃媒体播放」时才清理，
 * 避免服务端重启后残留旧进程与新探针两份 AudioPolicy 抢路由。
 *
 * 三态原则：无法判定播放状态时不清理（保守优先保播放）。
 */
object OrphanProbeGuard {

    /** 真正需要「通话优先」保护的通话/铃声/闹钟 usage（普通媒体/提示音不算）。 */
    private val CALL_ALERT_USAGES = listOf(
        "usage=USAGE_VOICE_COMMUNICATION", // 覆盖 USAGE_VOICE_COMMUNICATION_SIGNALLING
        "usage=USAGE_NOTIFICATION_RINGTONE",
        "usage=USAGE_ALARM",
    )

    /**
     * 通话/铃声/闹钟保护态：仅这三类场景阻止 code=-2 自愈清理探针。
     *
     * 口径修正（0.7.5 无法开启音效事故）：旧实现把「任意 state:started 且 usage=USAGE_*」
     * 都算保护态，普通音乐/第三方音效 App 的活跃 track（甚至 dumpsys 失败）都会把唯一
     * 自愈路径（pkill 旧探针后重试）锁死。code=-2 表示旧探针令牌与本次连接失配、本客户端
     * 用它必失败，不清理就永远开不了音效；只保留通话/来电、VoIP 语音、铃声、闹钟。
     *
     * 天花板：dumpsys 失败/空白时退化为只看 [audioMode]（本地必可取，mode != NORMAL 覆盖
     * 通话/响铃）；若将来发现「mode=NORMAL 且 dumpsys 不可用」时确实存在通话/铃声，
     * 补本地通道（如 AudioManager.isMusicActive / TelephonyManager），不回到 fail-closed 卡死。
     */
    fun callOrAlertActive(client: PrivilegedClient, audioMode: Int): Boolean {
        if (audioMode != AudioManager.MODE_NORMAL) return true
        val r = runCatching { client.runCommand("dumpsys", "audio") }.getOrNull() ?: return false
        return isCallOrAlertActive(audioMode, if (r.exitCode == 0) r.stdout else null)
    }

    /** 纯函数（便于单测）：mode 非 NORMAL，或 dumpsys 文本中存在保护 usage 的 state:started 行。 */
    fun isCallOrAlertActive(audioMode: Int, dumpStdout: String?): Boolean {
        if (audioMode != AudioManager.MODE_NORMAL) return true
        if (dumpStdout.isNullOrBlank()) return false
        return dumpStdout.lineSequence().any { line ->
            line.contains("state:started") && CALL_ALERT_USAGES.any { line.contains(it) }
        }
    }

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
