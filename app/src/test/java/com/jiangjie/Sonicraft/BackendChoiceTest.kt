/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.jiangjie.Sonicraft

import com.jiangjie.Sonicraft.privilege.BackendChoice
import com.jiangjie.Sonicraft.privilege.BackendKind
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 特权后端仲裁：先 root 后 shell；已授权优先于「先到先得」。
 */
class BackendChoiceTest {

    @Test
    fun `三者都授权时优先 ROOT`() {
        assertEquals(
            BackendKind.ROOT,
            BackendChoice.choose(
                stellarAlive = true, stellarGranted = true,
                shizukuAlive = true, shizukuGranted = true,
                rootAlive = true, rootGranted = true,
            ),
        )
    }

    @Test
    fun `ROOT 未授权时让位给已授权的 Stellar`() {
        assertEquals(
            BackendKind.STELLAR,
            BackendChoice.choose(
                stellarAlive = true, stellarGranted = true,
                shizukuAlive = true, shizukuGranted = true,
                rootAlive = false, rootGranted = false,
            ),
        )
    }

    @Test
    fun `ROOT 与 Stellar 都未授权时用已授权的 Shizuku`() {
        assertEquals(
            BackendKind.SHIZUKU,
            BackendChoice.choose(
                stellarAlive = true, stellarGranted = false,
                shizukuAlive = true, shizukuGranted = true,
                rootAlive = false, rootGranted = false,
            ),
        )
    }

    @Test
    fun `只有 ROOT 活着时用 ROOT`() {
        assertEquals(
            BackendKind.ROOT,
            BackendChoice.choose(
                stellarAlive = false, stellarGranted = false,
                shizukuAlive = false, shizukuGranted = false,
                rootAlive = true, rootGranted = true,
            ),
        )
    }

    @Test
    fun `全灭返回 NONE`() {
        assertEquals(
            BackendKind.NONE,
            BackendChoice.choose(
                stellarAlive = false, stellarGranted = false,
                shizukuAlive = false, shizukuGranted = false,
                rootAlive = false, rootGranted = false,
            ),
        )
    }

    @Test
    fun `ROOT 未授权而 Stellar 已授权时用 Stellar`() {
        assertEquals(
            BackendKind.STELLAR,
            BackendChoice.choose(
                stellarAlive = true, stellarGranted = true,
                shizukuAlive = true, shizukuGranted = false,
                rootAlive = true, rootGranted = false,
            ),
        )
    }
}
