/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * 特权后端选择（纯逻辑，可单测）。
 */
package com.jiangjie.Sonicraft.privilege

/**
 * 决定当前该用哪个特权后端。
 *
 * 优先级（先 root 后 shell，2026-12-21 用户指定）：
 * 1. **已授权优先于「先到先得」**——只看 `isAlive` 会让「活着但未授权」的占位；
 * 2. **ROOT 最优先**——已 root 设备用 su 最直接（不依赖第三方框架常驻）；
 * 3. 其次 shell 端（Stellar > Shizuku，Stellar 链路已验证、坑都踩过）；
 * 4. 都不可用 → `NONE`，由 UI 弹「特权框架未就绪」。
 */
object BackendChoice {

    fun choose(
        stellarAlive: Boolean,
        stellarGranted: Boolean,
        shizukuAlive: Boolean,
        shizukuGranted: Boolean,
        rootAlive: Boolean,
        rootGranted: Boolean,
    ): BackendKind = when {
        rootAlive && rootGranted -> BackendKind.ROOT
        stellarAlive && stellarGranted -> BackendKind.STELLAR
        shizukuAlive && shizukuGranted -> BackendKind.SHIZUKU
        rootAlive -> BackendKind.ROOT
        stellarAlive -> BackendKind.STELLAR
        shizukuAlive -> BackendKind.SHIZUKU
        else -> BackendKind.NONE
    }
}
