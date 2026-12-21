/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.jiangjie.Sonicraft.privilege

import android.net.LocalSocket
import android.os.IBinder
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * ROOT 后端 loopback 探针的「本地实现」。
 *
 * 与 Stellar/Shizuku 后端的区别：那边 `onConnected(probe)` 给的是**跨进程 binder**，
 * 这里给的是**同进程的本地对象**——它实现了 [ILoopbackProbe] 接口，方法体经
 * LocalSocket 转发到 root 探针进程（[RootLoopbackMain]）。上游 [com.jiangjie.Sonicraft.StellarLoopbackSource]
 * 只认 [ILoopbackProbe] 接口，不关心背后是 binder 还是 socket，因此零改动。
 *
 * 协议（App ↔ 探针，App 侧是 LocalServerSocket owner）：
 *   - 请求：`writeUTF("方法 参数...")`
 *   - 响应：`writeInt(0)` + `writeUTF(结果)`（文本）
 *   - PCM：`writeInt(1)` + `writeInt(len)` + `write(bytes)`（startStream 后的二进制帧）
 * 读线程统一按 type 分派：0 → 响应队列，1 → 当前 PCM 回调。
 */
class RootLocalProbe(
    socket: LocalSocket,
) : ILoopbackProbe.Stub() {

    private val input = DataInputStream(BufferedInputStream(socket.inputStream))
    private val output = DataOutputStream(BufferedOutputStream(socket.outputStream))
    private val responses = LinkedBlockingQueue<String>()

    @Volatile
    private var pcmCb: ILoopbackCallback? = null

    private val reader = Thread({ readLoop() }, "root-probe-reader").apply {
        isDaemon = true
        start()
    }

    private fun readLoop() {
        try {
            while (true) {
                when (val type = input.readInt()) {
                    TYPE_TEXT -> responses.offer(input.readUTF())
                    TYPE_PCM -> {
                        val len = input.readInt()
                        val bytes = ByteArray(len)
                        input.readFully(bytes)
                        val cb = pcmCb
                        if (cb != null) runCatching { cb.onPcm(bytes, len / BYTES_PER_FRAME) }
                    }
                    else -> return
                }
            }
        } catch (_: Throwable) {
            // socket 断开：通知上层
            val cb = pcmCb
            if (cb != null) runCatching { cb.onError("root 探针 socket 断开") }
        }
    }

    private fun request(cmd: String): String {
        synchronized(output) {
            output.writeUTF(cmd)
            output.flush()
        }
        return responses.poll(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS) ?: "失败:探针响应超时"
    }

    override fun getServiceUid(): Int = request("getServiceUid").toIntOrNull() ?: -1

    override fun start(sampleRate: Int, excludeUid: Int): String =
        request("start $sampleRate $excludeUid")

    override fun startStream(sampleRate: Int, excludeUid: Int, cb: ILoopbackCallback?): String {
        if (cb == null) return "失败:callback 为空"
        pcmCb = cb
        return request("startStream $sampleRate $excludeUid")
    }

    override fun stop() {
        runCatching { request("stop") }
    }

    override fun getLevel(): Float = request("getLevel").toFloatOrNull() ?: 0f

    override fun getTrail(): String = request("getTrail")

    // 以下高级能力（静音/重路由/特权静音器/uid 探针）ROOT 后端首版不实现，
    // 返回空结果；loopback 主链路（startStream/stop/getLevel/getTrail）已覆盖。
    override fun startUidProbe(sampleRate: Int, targetUid: Int): String = "失败:ROOT 后端未实现"

    override fun muteSessions(sids: IntArray?): String = "失败:ROOT 后端未实现"

    override fun startSilencer16k(excludeUid: Int): String = "失败:ROOT 后端未实现"

    override fun stopSilencer() = Unit

    override fun nudgeRouting(): String = "失败:ROOT 后端未实现"

    override fun ensureRerouted(excludeUid: Int): String = "失败:ROOT 后端未实现"

    override fun unmuteAll(): String = "失败:ROOT 后端未实现"

    override fun attachClient(client: IBinder?) = Unit

    private companion object {
        const val TYPE_TEXT = 0
        const val TYPE_PCM = 1
        const val BYTES_PER_FRAME = 4 // PCM16 交织 2 声道：2 sample × 2 bytes
        const val REQUEST_TIMEOUT_MS = 8_000L
    }
}
