/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * 「同一参数的出厂默认值」在系统里存在两份：
 * 1. `MainViewModel` 的 StateFlow 初值 —— `MutableStateFlow(prefs.getFloat(KEY_X, 默认))`
 * 2. `ParamReplay` 的表 —— `P(id, "x", 默认, node)`
 *
 * 两者分叉过：`fdn_dry` 一处 0.5、一处 1f，导致「UI 显示干声=0，引擎实际 0.5」，
 * 且用户在 UI 上怎么调都对不上。默认值只在 prefs 缺键时生效，因此这类分叉极难在运行期发现。
 *
 * 本测试用源码静态解析 + 表读取做交叉比对（与 DeviceProfileCoverageTest 同一手法）。
 */
class DefaultValueConsistencyTest {

    private val vmSource: String by lazy {
        val f = File("src/main/java/com/jiangjie/Sonicraft/MainViewModel.kt")
        assertTrue("找不到 MainViewModel.kt（工作目录=${File(".").absolutePath}）", f.exists())
        f.readText()
    }

    /** `const val KEY_X = "x"` → 常量名到键名的映射。 */
    private val constants: Map<String, String> by lazy {
        Regex("""const val (KEY_[A-Z0-9_]+)\s*=\s*"([^"]+)"""")
            .findAll(vmSource)
            .associate { it.groupValues[1] to it.groupValues[2] }
    }

    /** 解析 `MutableStateFlow(prefs.getFloat(KEY_X, 0.5f))` 的 (key → 默认值)。 */
    private fun parseFlowFloatDefaults(): Map<String, Float> {
        val re = Regex(
            """MutableStateFlow\(\s*prefs\.getFloat\(\s*(KEY_[A-Z0-9_]+|"[^"]+")\s*,\s*(-?\d+(?:\.\d+)?)f?\s*\)""",
        )
        val out = linkedMapOf<String, Float>()
        for (m in re.findAll(vmSource)) {
            val raw = m.groupValues[1]
            val key = if (raw.startsWith("\"")) raw.trim('"') else constants[raw] ?: continue
            out[key] = m.groupValues[2].toFloat()
        }
        return out
    }

    @Test
    fun `解析到足够的 StateFlow float 初值`() {
        val flows = parseFlowFloatDefaults()
        // 解析失效时这条先红，避免下面的比对"因为没有可比项而空过"
        assertTrue("只解析到 ${flows.size} 个 float StateFlow（正则可能失效）", flows.size >= 20)
    }

    @Test
    fun `ParamReplay 表默认值与 StateFlow 初值一致`() {
        val table = ParamReplay.allFloatDefaultsForTest()
        val flows = parseFlowFloatDefaults()
        val common = table.keys.intersect(flows.keys)
        assertTrue("可交叉比对的键只有 ${common.size} 个，检查键名是否改过", common.size >= 15)

        val mismatches = common
            .filter { abs(table.getValue(it) - flows.getValue(it)) > 1e-6f }
            .sorted()
            .map { "$it：ParamReplay=${table.getValue(it)}  StateFlow=${flows.getValue(it)}" }

        assertTrue(
            "以下参数的出厂默认值在两处分叉（改一处忘另一处）：\n  " + mismatches.joinToString("\n  ") +
                "\n统一到同一个值：要么改 ParamReplay 表，要么改 MainViewModel 的 StateFlow 初值。",
            mismatches.isEmpty(),
        )
    }
}
