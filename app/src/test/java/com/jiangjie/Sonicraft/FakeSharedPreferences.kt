/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft

import android.content.SharedPreferences
import java.util.concurrent.ConcurrentHashMap

/**
 * JVM 单测用的内存 SharedPreferences。
 *
 * 关键点：**故意不宽容**——`getBoolean` 遇到非 Boolean 时按真实实现抛
 * `ClassCastException`。被测代码（如 [prefBool]）正是为规避这个异常而写宽容读取，
 * 如果 fake 自己偷偷宽容，测试就永远发现不了「类型事故」类回归。
 */
class FakeSharedPreferences(initial: Map<String, Any?> = emptyMap()) : SharedPreferences {

    // ConcurrentHashMap 不接受 null value：构造时过滤（null 语义等价于"键不存在"）
    private val map = ConcurrentHashMap<String, Any?>(initial.filterValues { it != null })

    fun raw(): Map<String, Any?> = HashMap(map)

    override fun getAll(): MutableMap<String, *> = HashMap(map)

    override fun getString(key: String, defValue: String?): String? =
        when (val v = map[key]) {
            null -> defValue
            is String -> v
            else -> throw ClassCastException("value of $key is ${v.javaClass.name}, not String")
        }

    override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? {
        @Suppress("UNCHECKED_CAST")
        val v = map[key] as? Set<String> ?: return defValues
        return v.toMutableSet()
    }

    override fun getInt(key: String, defValue: Int): Int =
        when (val v = map[key]) {
            null -> defValue
            is Int -> v
            else -> throw ClassCastException("value of $key is ${v.javaClass.name}, not Int")
        }

    override fun getLong(key: String, defValue: Long): Long =
        when (val v = map[key]) {
            null -> defValue
            is Long -> v
            else -> throw ClassCastException("value of $key is ${v.javaClass.name}, not Long")
        }

    override fun getFloat(key: String, defValue: Float): Float =
        when (val v = map[key]) {
            null -> defValue
            is Float -> v
            else -> throw ClassCastException("value of $key is ${v.javaClass.name}, not Float")
        }

    override fun getBoolean(key: String, defValue: Boolean): Boolean =
        when (val v = map[key]) {
            null -> defValue
            is Boolean -> v
            else -> throw ClassCastException("value of $key is ${v.javaClass.name}, not Boolean")
        }

    override fun contains(key: String): Boolean = map.containsKey(key)

    override fun edit(): SharedPreferences.Editor = Editor()

    override fun registerOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?,
    ) = Unit

    override fun unregisterOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?,
    ) = Unit

    /** commit/apply 都立即生效（单测无需异步语义）。 */
    inner class Editor : SharedPreferences.Editor {
        private val pending = HashMap<String, Any?>()
        private var clearFirst = false

        override fun putString(key: String, value: String?): SharedPreferences.Editor = apply { pending[key] = value }
        override fun putStringSet(key: String, values: MutableSet<String>?): SharedPreferences.Editor =
            apply { pending[key] = values?.toSet() }

        override fun putInt(key: String, value: Int): SharedPreferences.Editor = apply { pending[key] = value }
        override fun putLong(key: String, value: Long): SharedPreferences.Editor = apply { pending[key] = value }
        override fun putFloat(key: String, value: Float): SharedPreferences.Editor = apply { pending[key] = value }
        override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor = apply { pending[key] = value }
        override fun remove(key: String): SharedPreferences.Editor = apply { pending[key] = REMOVED }
        override fun clear(): SharedPreferences.Editor = apply { clearFirst = true }

        override fun commit(): Boolean {
            if (clearFirst) map.clear()
            pending.forEach { (k, v) -> if (v === REMOVED) map.remove(k) else map[k] = v }
            pending.clear()
            return true
        }

        override fun apply() {
            commit()
        }
    }

    private companion object {
        val REMOVED = Any()
    }
}
