/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 效果组门控（总闸 && 槽记忆）与开关读取的回归。
 *
 * 这两条是 2026-12 那串「UI 显示已开、引擎仍在旁路」事故的直接根因：
 * 1. 旁路计算只判子开关、漏判组总闸 → 总闸关时节点仍在跑；
 * 2. prefs 类型被快照写混（Float 1.0 → Int 1）→ `getBoolean` 抛异常被 runCatching 吞
 *    → 整段旁路重放静默中断。
 */
class EffectGateTest {

    @Test
    fun `总闸显式关闭时，即使槽记忆开启也不出声`() {
        val prefs = FakeSharedPreferences(
            mapOf(
                "reverb_section_enabled" to false,
                "reverb_enabled" to true,
            ),
        )
        assertFalse(
            "组总闸关 = 该组所有槽都必须视为不播（今天的事故形态）",
            EffectGroups.REVERB.shouldPlay(prefs, "reverb"),
        )
        assertFalse(EffectGroups.REVERB.shouldPlay(prefs, "fdn"))
    }

    @Test
    fun `总闸开启且槽记忆开启时出声`() {
        val prefs = FakeSharedPreferences(
            mapOf(
                "reverb_section_enabled" to true,
                "reverb_enabled" to true,
            ),
        )
        assertTrue(EffectGroups.REVERB.shouldPlay(prefs, "reverb"))
        assertFalse("未开启的槽不应出声", EffectGroups.REVERB.shouldPlay(prefs, "fdn"))
    }

    @Test
    fun `总闸键缺失时按任一槽开启兼容`() {
        // 老版本没有 *_section_enabled 键，此时不能把用户已开的槽判成关（会"升级后没音效"）
        val prefs = FakeSharedPreferences()
        prefs.edit().putBoolean("bass_enhance_enabled", true).commit()

        assertTrue(EffectGroups.LOWFREQ.readSection(prefs))
        assertTrue(EffectGroups.LOWFREQ.shouldPlay(prefs, "bass_enhance"))
    }

    @Test
    fun `开关读取对 Int Float String 三种历史类型都容错`() {
        // 模拟设备快照把 1.0 写成 Int 1 的历史事故
        val prefs = FakeSharedPreferences(
            mapOf(
                "a_enabled" to 1,          // Int
                "b_enabled" to 1.0f,       // Float
                "c_enabled" to "TRUE",     // String
                "d_enabled" to 0,          // Int 0
                "e_enabled" to 0.0f,       // Float 0
                "f_enabled" to "false",    // String false
            ),
        )
        assertTrue(prefBool(prefs, "a_enabled", false))
        assertTrue(prefBool(prefs, "b_enabled", false))
        assertTrue(prefBool(prefs, "c_enabled", false))
        assertFalse(prefBool(prefs, "d_enabled", true))
        assertFalse(prefBool(prefs, "e_enabled", true))
        assertFalse(prefBool(prefs, "f_enabled", true))
        assertTrue("键缺失时必须回落到默认值", prefBool(prefs, "missing_key", true))
    }

    @Test
    fun `快照写混类型时 getBoolean 会抛异常 而 prefBool 不会`() {
        val prefs = FakeSharedPreferences(mapOf("x_enabled" to 1.0f))
        var threw = false
        try {
            prefs.getBoolean("x_enabled", false)
        } catch (_: ClassCastException) {
            threw = true
        }
        assertTrue("前提：直接 getBoolean 应抛 ClassCastException（fake 不宽容）", threw)
        assertTrue("prefBool 必须能安全读出", prefBool(prefs, "x_enabled", false))
    }

    @Test
    fun `每个效果组的节点索引互不重复`() {
        val seen = mutableMapOf<Int, String>()
        for (group in EffectGroups.all) {
            for (slot in group.slots) {
                val prev = seen.put(slot.nodeIndex, "${group.id}/${slot.key}")
                assertEquals(
                    "节点 ${slot.nodeIndex} 被两处登记：$prev 与 ${group.id}/${slot.key}",
                    null,
                    prev,
                )
            }
        }
    }
}
