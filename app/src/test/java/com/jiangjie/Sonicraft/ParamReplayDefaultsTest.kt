/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 参数重放表的出厂默认值回归。
 *
 * 背景：默认值同时存在于两处——`MainViewModel` 的 StateFlow 初值与 `ParamReplay` 的表。
 * 2026-12 出现过 `fdn_dry` 一处 0.5、一处 1f 的分叉：重放与 UI 显示不同步，用户看到
 * 「干声=0」而引擎实际 0.5。本测试锁死表侧的值；StateFlow 侧由代码审查保证一致。
 */
class ParamReplayDefaultsTest {

    @Test
    fun `算法混响 FDN 出厂默认值`() {
        val d = ParamReplay.fdnDefaultsForTest()
        assertEquals("房间尺寸", 0.87f, d["fdn_room_size"]!!, 1e-6f)
        assertEquals("高频阻尼", 0.05f, d["fdn_humidity"]!!, 1e-6f)
        assertEquals("混响宽度", 0.5f, d["fdn_stereo_width"]!!, 1e-6f)
        assertEquals("湿声", 0.3f, d["fdn_wet"]!!, 1e-6f)
        assertEquals("干声", 1.0f, d["fdn_dry"]!!, 1e-6f)
    }

    @Test
    fun `卷积混响出厂默认值`() {
        val d = ParamReplay.convolverDefaultsForTest()
        assertEquals("湿声增益", 1.0f, d["user_wet_gain"]!!, 1e-6f)
        assertEquals("干声", 1.0f, d["reverb_dry"]!!, 1e-6f)
        assertEquals("低切", 0f, d["reverb_lowcut"]!!, 1e-6f)
    }

    @Test
    fun `混响默认值必须落在 0 到 1 区间`() {
        // 越界默认值会让节点内部 Clamp 后的实际值与 UI 显示不一致
        for ((key, v) in ParamReplay.fdnDefaultsForTest()) {
            assertTrue("$key=$v 越界", v in 0f..1f)
        }
        for ((key, v) in ParamReplay.convolverDefaultsForTest()) {
            assertTrue("$key=$v 越界", v in 0f..1f)
        }
    }

    @Test
    fun `同一条表内键名不得重复`() {
        // 重复键 = 两条参数抢同一个 prefs 值，改一处另一处跟着动（极难排查）
        for (keys in ParamReplay.allFloatKeyListsForTest()) {
            assertEquals("表内键名重复: $keys", keys.size, keys.toSet().size)
        }
    }
}
