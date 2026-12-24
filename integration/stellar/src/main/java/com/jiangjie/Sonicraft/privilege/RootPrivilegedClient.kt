/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.jiangjie.Sonicraft.privilege

import android.content.Context
import android.media.projection.MediaProjection
import android.net.LocalServerSocket
import android.os.IBinder
import com.jiangjie.Sonicraft.core.common.SonicraftLog
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ROOT 后端（su）。
 *
 * 用 `su` 直接以 root(0) 身份执行特权命令，不依赖 Stellar / Shizuku 框架。
 * 适用于已 root 设备（Magisk / KernelSU / APatch / userdebug 工程机）。
 *
 * 能力现状（M1 骨架）：
 *  - [runCommand] / [grantMediaProjectionSilently]（appops 权限固化）可用；
 *  - [bindLoopbackProbe] 留 M2：需要「su 起 shell 进程跑 AudioPolicy 反射链 + PCM 回传」，
 *    难点是 app_process 无 ActivityThread 拿不到 Context（`AudioPolicy$Builder` 强制
 *    `(Context)` 构造），以及 su 起进程与 App 的 IPC。M1 先占位返回失败，让后端仲裁
 *    能跑通，loopback 探针单独落地。
 */
@Singleton
class RootPrivilegedClient @Inject constructor(
    @ApplicationContext private val context: Context,
) : PrivilegedClient {

    private val _state = MutableStateFlow(PrivilegeState())
    override val state: StateFlow<PrivilegeState> = _state.asStateFlow()

    override val kind: BackendKind get() = BackendKind.ROOT

    override val uid: Int
        get() = _state.value.uid

    /** 已连接的 root 探针（零打断复用；只有启动失败才清理旧进程） */
    @Volatile
    private var liveProbe: RootLocalProbe? = null

    override fun isAlive(): Boolean = suAvailable()

    /** 快速探测：`su -c true` 是否成功。 */
    private fun suAvailable(): Boolean {
        val p = runCatching {
            ProcessBuilder("su", "-c", "true").redirectErrorStream(true).start()
        }.getOrNull() ?: return false
        return runCatching { p.waitFor() == 0 }.getOrDefault(false)
    }

    override fun refresh() {
        val alive = suAvailable()
        val uid = if (alive) {
            val r = runCommandRaw("id")
            if (r.exitCode == 0 && r.stdout.contains("uid=0")) 0 else -1
        } else -1
        val managerPkg = rootManagerInstalled()
        _state.value = PrivilegeState(
            managerInstalled = managerPkg != null,  // root 管理器装与否（区分「待授权」vs「未装」）
            serviceRunning = alive,
            permissionGranted = alive,  // su 可用即视为已授权
            uid = uid,
            stellarInstalled = false,
            backend = BackendKind.ROOT,
            managerPackage = managerPkg,
        )
    }

    /** 检测 root 授权管理器（Magisk / KernelSU / APatch）是否安装，返回实际包名。 */
    private fun rootManagerInstalled(): String? =
        ROOT_MANAGERS.firstOrNull { context.isPackageInstalled(it) }

    override fun requestPermission() {
        // root 后端无独立授权流程：第一次 `su` 调用时由 su 管理器（Magisk/KSU）弹授权。
        // 这里主动跑一次触发授权弹窗（若有）。
        runCatching { ProcessBuilder("su", "-c", "true").start() }
    }

    override fun grantMediaProjectionSilently(): Boolean {
        if (!isAlive()) return false
        val r = runCommandRaw("cmd appops set ${context.packageName} PROJECT_MEDIA allow")
        val ok = r.exitCode == 0
        if (!ok) SonicraftLog.w(TAG, "appops 授权失败: ${r.stderr.trim()}")
        return ok
    }

    override fun createMediaProjectionSilently(onFailureDetail: ((String) -> Unit)?): MediaProjection? =
        null // ROOT 后端暂不支持免弹窗投影，降级系统弹窗

    override fun getSystemService(name: String): IBinder? = null

    override fun runCommand(vararg cmd: String): CommandResult = runCommandRaw(cmd.joinToString(" "))

    private fun runCommandRaw(shellCmd: String): CommandResult {
        val process = try {
            ProcessBuilder("su", "-c", shellCmd).start()
        } catch (e: Throwable) {
            SonicraftLog.e(TAG, "su 命令创建失败", e)
            return CommandResult(-1, "", e.message ?: "unknown error")
        }
        return consumeProcess(process)
    }

    override fun bindLoopbackProbe(
        processSuffix: String,
        version: Long,
        callback: LoopbackProbeCallback,
    ) {
        if (!isAlive()) {
            callback.onFailed(-1, "root 不可用")
            return
        }
        // 零打断：先复用已连接的探针，不在启动时 pkill 旧进程。
        liveProbe?.let {
            callback.onConnected(it)
            return
        }
        // 异步：App 监听 LocalServerSocket → su 起探针进程（root 连 socket）→
        // 拿 socket 构造本地 ILoopbackProbe 实现（RootLocalProbe，方法走 socket 转发）。
        // socket owner 是 App 自己，绕开 SELinux servicemanager 限制 + Parcel 传 binder 限制。
        streamPool.submit {
            try {
                val server = try {
                    LocalServerSocket(RootLoopbackMain.SOCKET_NAME)
                } catch (e: Throwable) {
                    // 旧 root 探针占住 socket：仅确认无活跃媒体播放才清理后重试一次；
                    // 播放中宁可本次启动失败，也不撤掉旧 policy 打断播放。
                    if (OrphanProbeGuard.activeMediaPlaying(this@RootPrivilegedClient) == false) {
                        runCatching {
                            ProcessBuilder("su", "-c", "pkill -f ${RootLoopbackMain::class.java.name}")
                                .start().waitFor()
                        }
                        LocalServerSocket(RootLoopbackMain.SOCKET_NAME)
                    } else {
                        throw IllegalStateException("旧 root 探针占用 socket 且正在播放，零打断跳过清理")
                    }
                }
                val apk = context.applicationInfo.sourceDir
                val mainCls = RootLoopbackMain::class.java.name
                runCatching {
                    ProcessBuilder("su", "-c", "CLASSPATH=$apk app_process /system/bin $mainCls").start()
                }
                // accept 阻塞，放独立线程 + 超时，避免探针起不来时永久挂起
                val acceptFuture = streamPool.submit(Callable { server.accept() })
                val socket = acceptFuture.get(POLL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                server.close()
                val probe = RootLocalProbe(socket)
                liveProbe = probe
                callback.onConnected(probe)
            } catch (e: Exception) {
                SonicraftLog.e(TAG, "socket 连接探针失败", e)
                callback.onFailed(-1, "socket 连接探针失败: ${e.javaClass.simpleName}")
            }
        }
    }

    override fun unbindLoopbackProbe(processSuffix: String) {
        liveProbe = null
        runCatching {
            ProcessBuilder("su", "-c", "pkill -f ${RootLoopbackMain::class.java.name}").start().waitFor()
        }
    }

    private fun consumeProcess(process: Process): CommandResult {
        val stdoutF = streamPool.submit(Callable { process.inputStream.bufferedReader().readText() })
        val stderrF = streamPool.submit(Callable { process.errorStream.bufferedReader().readText() })
        val exitF = streamPool.submit(Callable { process.waitFor() })
        return try {
            val exitCode = exitF.get(CMD_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            CommandResult(exitCode, stdoutF.get(2, TimeUnit.SECONDS), stderrF.get(2, TimeUnit.SECONDS))
        } catch (e: TimeoutException) {
            runCatching { process.destroy() }
            CommandResult(-2, "", "超时（>${CMD_TIMEOUT_MS}ms，已强制销毁）")
        } catch (e: Throwable) {
            runCatching { process.destroy() }
            SonicraftLog.e(TAG, "su 命令执行失败", e)
            CommandResult(-1, "", e.message ?: "unknown error")
        } finally {
            runCatching { process.destroy() }
        }
    }

    private companion object {
        const val TAG = "RootPriv"
        const val CMD_TIMEOUT_MS = 8_000L

        /** 等 root 探针进程注册 binder 的超时。 */
        const val POLL_TIMEOUT_MS = 5_000L

        /** 常见 root 授权管理器包名（用于检测「已装但未授权」的待授权态）。 */
        val ROOT_MANAGERS = listOf(
            "me.weishu.kernelsu",      // KernelSU
            "com.topjohnwu.magisk",    // Magisk
            "me.bmax.apatch",          // APatch
        )

        val streamPool = Executors.newCachedThreadPool { r ->
            Thread(r, "root-cmd-io").apply { isDaemon = true }
        }
    }
}
