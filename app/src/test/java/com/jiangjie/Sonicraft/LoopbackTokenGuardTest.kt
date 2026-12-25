/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft

import com.jiangjie.Sonicraft.privilege.OrphanProbeGuard
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * code=-2 自愈的「通话/铃声/闹钟优先」判定。
 *
 * 0.7.5 回归：守卫把普通媒体/任意 USAGE_* 活跃音轨都算保护态，播放中 -2 永远
 * 无法清理 loopback_probe，音效开关卡死。这里锁住修复后的口径：
 * 只有通话/铃声/闹钟保护，普通媒体/通知/不可判定不阻塞自愈。
 */
class LoopbackTokenGuardTest {

    private val modeNormal = 0
    private val modeRingtone = 1
    private val modeInCommunication = 3

    private fun line(usage: String, state: String = "started"): String =
        "AudioPlaybackConfiguration piid:1 u/pid:10514/5950 state:$state " +
            "attr:AudioAttributes: usage=$usage content=CONTENT_TYPE_UNKNOWN"

    @Test
    fun `普通媒体播放不阻塞 code=-2 清理自愈`() {
        assertFalse(OrphanProbeGuard.isCallOrAlertActive(modeNormal, line("USAGE_MEDIA")))
    }

    @Test
    fun `普通通知与未知 usage 不算保护态`() {
        val dump = listOf(line("USAGE_NOTIFICATION"), line("USAGE_UNKNOWN")).joinToString("\n")
        assertFalse(OrphanProbeGuard.isCallOrAlertActive(modeNormal, dump))
    }

    @Test
    fun `语音通话 usage 属于保护态`() {
        assertTrue(
            OrphanProbeGuard.isCallOrAlertActive(
                modeNormal,
                line("USAGE_VOICE_COMMUNICATION"),
            ),
        )
        assertTrue(
            OrphanProbeGuard.isCallOrAlertActive(
                modeNormal,
                line("USAGE_VOICE_COMMUNICATION_SIGNALLING"),
            ),
        )
    }

    @Test
    fun `铃声与闹钟属于保护态`() {
        assertTrue(
            OrphanProbeGuard.isCallOrAlertActive(
                modeNormal,
                line("USAGE_NOTIFICATION_RINGTONE"),
            ),
        )
        assertTrue(OrphanProbeGuard.isCallOrAlertActive(modeNormal, line("USAGE_ALARM")))
    }

    @Test
    fun `非 NORMAL 音频模式一律保护（通话或响铃）`() {
        assertTrue(OrphanProbeGuard.isCallOrAlertActive(modeRingtone, null))
        assertTrue(OrphanProbeGuard.isCallOrAlertActive(modeInCommunication, ""))
        assertTrue(
            OrphanProbeGuard.isCallOrAlertActive(
                modeInCommunication,
                line("USAGE_MEDIA"),
            ),
        )
    }

    @Test
    fun `dumpsys 文本取不到或无 started 时按媒体降级不阻塞`() {
        assertFalse(OrphanProbeGuard.isCallOrAlertActive(modeNormal, null))
        assertFalse(OrphanProbeGuard.isCallOrAlertActive(modeNormal, "  "))
        assertFalse(
            OrphanProbeGuard.isCallOrAlertActive(
                modeNormal,
                line("USAGE_VOICE_COMMUNICATION", state = "stopped"),
            ),
        )
    }
}
