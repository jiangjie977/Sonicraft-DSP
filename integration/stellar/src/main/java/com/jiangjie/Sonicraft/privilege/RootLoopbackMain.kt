/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.jiangjie.Sonicraft.privilege

import android.content.Context
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.os.Looper
import android.os.Process
import android.util.Log
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

/**
 * ROOT 后端 loopback 探针的 app_process 入口（LocalSocket 版）。
 *
 * 由 [RootPrivilegedClient] 用 `su -c "CLASSPATH=<apk> app_process ... RootLoopbackMain"`
 * 以 root 身份拉起。进程内：
 *  1. hidden API 全豁免；
 *  2. `Looper.prepareMainLooper` + `ActivityThread.systemMain` + `ContextImpl.createSystemContext`
 *     反射构造 system Context（app_process 裸进程没有 ActivityThread）；
 *  3. 反射实例化 [LoopbackProbeUserService]（复用 Stellar/Shizuku 同一套反射链）；
 *  4. 连接 App 侧的 LocalServerSocket，进入服务循环：收「方法 参数」命令 → 调 service →
 *     回「type=0 文本响应」；startStream 的 PCM 经「type=1 二进制帧」回传。
 *
 * 为什么 LocalSocket 传 PCM 而不是传 binder：`Parcel.marshall()` 不支持 binder/FD，
 * Android 没有公开的「socket 字节流传 binder」API；且 ServiceManager 注册会被 SELinux
 * 拦 untrusted_app find 自定义服务。改「App 监听、root 进程连接 + 直接传 PCM」后，
 * socket owner 是 App 自己，绕开两个坑。
 */
class RootLoopbackMain {

    companion object {
        /** App 侧 LocalServerSocket 监听名（abstract namespace），两侧约定。 */
        const val SOCKET_NAME = "sonicraft_loopback_probe"

        private const val TAG = "RootLoopback"
        private const val TYPE_TEXT = 0
        private const val TYPE_PCM = 1

        @JvmStatic
        fun main(args: Array<String>) {
            try {
                // 1. hidden API 全豁免
                runCatching {
                    val vm = Class.forName("dalvik.system.VMRuntime")
                    val rt = vm.getMethod("getRuntime").invoke(null)
                    vm.getMethod("setHiddenApiExemptions", Array<String>::class.java)
                        .invoke(rt, arrayOf("L"))
                }

                // 2. 反射构造 system Context
                Looper.prepareMainLooper()
                val atCls = Class.forName("android.app.ActivityThread")
                val at = atCls.getMethod("systemMain").invoke(null)
                val ciCls = Class.forName("android.app.ContextImpl")
                val createCtx = ciCls.getDeclaredMethod("createSystemContext", atCls)
                createCtx.isAccessible = true
                val ctx = createCtx.invoke(null, at) as Context

                // 3. 实例化 loopback 探针（复用同一份反射链）
                val service = LoopbackProbeUserService(ctx)

                // 4. 连接 App 的 LocalServerSocket，进入服务循环
                serve(service)
            } catch (t: Throwable) {
                Log.e(TAG, "root loopback probe failed", t)
                Process.killProcess(Process.myPid())
            }
        }

        /** 连接 App 侧 socket，循环处理命令直到 socket 断开。 */
        private fun serve(service: LoopbackProbeUserService) {
            val socket = LocalSocket()
            socket.connect(LocalSocketAddress(SOCKET_NAME, LocalSocketAddress.Namespace.ABSTRACT))
            val input = DataInputStream(BufferedInputStream(socket.inputStream))
            val output = DataOutputStream(BufferedOutputStream(socket.outputStream))
            Log.i(TAG, "probe connected uid=${Process.myUid()} pid=${Process.myPid()}")
            while (true) {
                val cmd = input.readUTF()
                val parts = cmd.split(' ')
                val result = when (parts[0]) {
                    "getServiceUid" -> service.getServiceUid().toString()
                    "start" -> service.start(parts[1].toInt(), parts[2].toInt())
                    "startStream" -> {
                        val cb = object : ILoopbackCallback.Stub() {
                            override fun onPcm(data: ByteArray, frames: Int) {
                                synchronized(output) {
                                    output.writeInt(TYPE_PCM)
                                    output.writeInt(data.size)
                                    output.write(data)
                                    output.flush()
                                }
                            }

                            override fun onError(msg: String) {
                                synchronized(output) {
                                    output.writeInt(TYPE_TEXT)
                                    output.writeUTF("E:$msg")
                                    output.flush()
                                }
                            }
                        }
                        service.startStream(parts[1].toInt(), parts[2].toInt(), cb)
                    }
                    "stop" -> {
                        service.stop()
                        "ok"
                    }
                    "getLevel" -> service.getLevel().toString()
                    "getTrail" -> service.getTrail()
                    else -> "失败:未知命令 $cmd"
                }
                synchronized(output) {
                    output.writeInt(TYPE_TEXT)
                    output.writeUTF(result)
                    output.flush()
                }
            }
        }
    }
}
