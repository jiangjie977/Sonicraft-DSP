/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft

import android.content.Context
import android.media.AudioManager
import android.os.Binder
import android.os.IBinder
import com.jiangjie.Sonicraft.core.audio.AudioFormat
import com.jiangjie.Sonicraft.core.audio.EngineMode
import com.jiangjie.Sonicraft.core.common.DiagDirs
import com.jiangjie.Sonicraft.core.engine.AudioEngine
import com.jiangjie.Sonicraft.core.engine.EngineState
import com.jiangjie.Sonicraft.core.engine.StopReason
import com.jiangjie.Sonicraft.privilege.ILoopbackProbe
import com.jiangjie.Sonicraft.privilege.LoopbackProbeCallback
import com.jiangjie.Sonicraft.privilege.OrphanProbeGuard
import com.jiangjie.Sonicraft.privilege.PrivilegedClient
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * 进程级音频链路管理器。
 *
 * 为什么需要它：原先「建链/停链/参数重放」全部长在 `MainViewModel` 里，而 ViewModel
 * 会随 Activity 销毁。这导致两个后果：
 *  ① 从桌面重开 App 会误判链断并全量重建（已由 [LoopbackChainHolder] 缓解）；
 *  ② **前台服务无法自救** —— 息屏被杀后 `onStartCommand` 只能尝试拉起 Activity
 *     （Android 10+ 后台启动 Activity 受限），没有 Activity 就没有人建链。
 *
 * 本类把「无界面也能建链」这件事单独实现：不依赖 Compose、不依赖 ViewModel，
 * 由 [ForegroundDspService] 在判定「被系统终止」时直接调用。
 *
 * 参数重放只覆盖可序列化的标量项（增益/平衡/宽度/卷积/FDN/限幅/压限/EQ 10 段）；
 * 用户下次打开 App 时，ViewModel 的完整 `applyEqSettings` 会再对齐一次。
 */
@Singleton
class AudioChainManager @Inject constructor(
    private val engine: AudioEngine,
    private val chain: LoopbackChainHolder,
    private val privileged: PrivilegedClient,
    private val deviceMonitor: OutputDeviceMonitor,
    @ApplicationContext private val context: Context,
) {

    private val prefs = context.getSharedPreferences("sonicraft_settings", Context.MODE_PRIVATE)
    private val diagFile = File(DiagDirs.crashDir, "autostart_diag.txt")
    private val clientBinder: IBinder = Binder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** 回读校验进行中标志：防止重放再次触发校验导致递归。 */
    @Volatile private var bypassVerifyPending = false

    @Volatile
    private var restoring = false

    init {
        // 双后端：当前后端死亡 → PrivilegeBroker 自动切到另一个。
        // 旧链的 probe 绑在旧后端进程上，必须 stop + detach 后按新后端重建，
        // 否则旧 AudioPolicy 残留（双份 submix）或链路停摆。
        scope.launch {
            privileged.events.collect { ev ->
                diag("特权后端切换 ${ev.from} → ${ev.to}（${ev.reason}）")
                if (ev.allDead) {
                    diag("特权后端全灭：无法自动恢复，等待 UI 提示用户处理")
                    return@collect
                }
                if (!isLoopbackMode()) return@collect
                if (chain.isAlive) {
                    runCatching { chain.probe?.stop() }
                    chain.detach()
                    runCatching { engine.stop(StopReason.CAPTURE_DEAD) }
                    delay(500)
                }
                restoreLoopbackIfNeeded()
            }
        }

        // 设备监听下沉到进程级（2026-12-01）：
        // 旧实现挂在 MainViewModel.init（Activity 被回收即失效），而后台自动拉起时
        // 进程里没有 ViewModel —— 蓝牙连上后没人切参数，播放用的是扬声器那套。
        // 这里在进程级常驻监听（@Singleton + start 幂等），设备变化即按设备快照重放。
        runCatching { deviceMonitor.start() }
        scope.launch {
            deviceMonitor.current.collect { cur ->
                applyDevicePresetHeadless(cur.key, "设备变化")
            }
        }
    }

    /**
     * 后台/进程级按设备应用参数（不依赖 MainViewModel）。
     *
     * 参数来源 = `device_last_<key>`（MainViewModel.saveLiveConfig 写的快照，键名即 prefs 键）。
     * 应用方式 = 写入 prefs → replaySettings()（表驱动重放，与 headless 建链同一套）。
     *
     * 注意：speaker 也走同一路径——有快照就应用，没有就保持全局值。
     */
    private fun applyDevicePresetHeadless(deviceKey: String, reason: String) {
        if (deviceKey.isBlank()) return
        val json = prefs.getString("device_last_$deviceKey", null) ?: return
        runCatching {
            val obj = org.json.JSONObject(json)
            val editor = prefs.edit()
            var count = 0
            obj.keys().forEach { k ->
                // 必须按 **prefs 现有键的类型** 写回：JSON 解析会丢 Float/Int/Boolean 的区分
                // （0.5 变 Double、1 变 Int），直接 when(v) 会让 Float 键被写成 Int，
                // 随后 ParamReplay 读 getFloat 就 ClassCastException。
                val v = obj.get(k)
                // `*_enabled` 一律按 Boolean 写：JSON 快照会把 1.0 序列化成 `1`，
                // 若按 Int 写回，EffectGroups.getBoolean 会崩、整段旁路重放静默中断。
                if (k.endsWith("_enabled")) {
                    editor.putBoolean(k, when (v) {
                        is Boolean -> v
                        is Number -> v.toDouble() != 0.0
                        else -> v.toString().equals("true", ignoreCase = true)
                    })
                    count++
                    return@forEach
                }
                when (prefs.all[k]) {
                    is Boolean -> editor.putBoolean(k, when (v) {
                        is Boolean -> v
                        is Number -> v.toDouble() != 0.0          // JSON 里 1/0 可能被写成 Int
                        else -> v.toString().equals("true", ignoreCase = true)
                    })
                    is Int -> editor.putInt(k, (v as Number).toInt())
                    is Float -> editor.putFloat(k, (v as Number).toFloat())
                    is Long -> editor.putLong(k, (v as Number).toLong())
                    is String -> editor.putString(k, v.toString())
                    else -> return@forEach   // 新键跳过：没有类型依据，宁可不写
                }
                count++
            }
            editor.apply()
            replaySettings()
            diag("headless 设备参数应用[$reason]: $deviceKey（$count 项）")
        }.onFailure {
            diag("headless 设备参数失败[$reason]: ${it.javaClass.simpleName}: ${it.message}")
        }
    }

    /** 最近一次绑定失败码（-2 = 令牌不匹配） */
    @Volatile
    private var lastBindError = 0

    private fun diag(msg: String) {
        runCatching {
            diagFile.parentFile?.mkdirs()
            diagFile.appendText("ts=${System.currentTimeMillis()} $msg\n")
        }
    }

    fun isLoopbackMode(): Boolean =
        (prefs.getString("audio_mode", "loopback") ?: "loopback") == "loopback"

    /** 链路是否真的在跑（Binder 在手 + 引擎 Running） */
    fun isChainAlive(): Boolean =
        chain.isAlive && engine.state.value is EngineState.Running

    /**
     * 无界面恢复 Loopback 链路（供前台服务在「被系统终止」时调用）。
     *
     * @return true = 已在跑或恢复成功；false = 不适用/失败
     */
    suspend fun restoreLoopbackIfNeeded(): Boolean {
        if (!isLoopbackMode()) {
            diag("headless restore: 跳过（当前不是 Loopback 模式）")
            return false
        }
        // 前台正在建链时**必须让路**：重复 bindUserService 会拿到 code=-2 令牌不匹配
        if (chain.building) {
            diag("headless restore: 前台正在建链，等待其完成（≤12s）")
            val waited = withTimeoutOrNull(12_000) {
                while (chain.building) kotlinx.coroutines.delay(200)
                true
            }
            if (waited != null && isChainAlive()) {
                diag("headless restore: 前台已建链完成，跳过")
                return true
            }
        }
        // 另一种「正在跑」：ViewModel 那边刚开始建链（Preparing），等它一会儿，
        // 不要抢着再绑一次（会造成 Stellar 重复绑定 + 令牌竞争）
        if (engine.state.value is EngineState.Preparing) {
            diag("headless restore: 引擎 Preparing，等待其完成（≤10s）")
            val done = withTimeoutOrNull(10_000) {
                while (engine.state.value is EngineState.Preparing) {
                    kotlinx.coroutines.delay(200)
                }
                true
            }
            if (done != null && isChainAlive()) {
                diag("headless restore: 链路已由前台建链完成，跳过")
                return true
            }
        }
        if (isChainAlive()) {
            diag("headless restore: 跳过（链路已在运行）")
            return true
        }
        if (restoring) return false
        restoring = true
        // 让前台路径等待（否则两边抢绑 → code=-2）
        chain.building = true
        return try {
            var probe = bindProbe()
            // code=-2（令牌不匹配）：旧 loopback_probe 进程仍持有上一版令牌。
            // 与前台路径同款自愈：清进程后重试一次。
            if (probe == null && lastBindError == -2) {
                // 通话/铃声/闹钟优先：仅这三类保护态阻止清理；普通媒体/第三方音效的
                // 活跃音轨不再拦住 -2 自愈（0.7.5 卡死修复，与前台路径同口径）。
                val audioMode = runCatching {
                    context.getSystemService(AudioManager::class.java)?.mode
                }.getOrNull() ?: AudioManager.MODE_NORMAL
                if (OrphanProbeGuard.callOrAlertActive(privileged, audioMode)) {
                    diag("headless restore: 令牌不匹配但处于通话/铃声/闹钟 → 跳过清理（通话优先）")
                } else {
                    diag("headless restore: 令牌不匹配 → 清理 loopback_probe 后重试一次")
                    runCatching {
                        privileged.runCommand(
                            "pkill", "-f",
                            "${context.packageName}:${PrivilegedClient.PROBE_SUFFIX}",
                        )
                    }
                    kotlinx.coroutines.delay(1_500)
                    probe = bindProbe()
                }
            }
            if (probe == null) {
                diag("headless restore: 绑定 UserService 超时/失败（err=$lastBindError）")
                return false
            }
            val source = StellarLoopbackSource(
                probe = probe,
                sampleRate = 48_000,
                excludeUid = android.os.Process.myUid(),
                onError = { msg -> diag("headless restore 源错误: $msg") },
            )
            engine.prepare(EngineMode.CaptureRelay, AudioFormat.STEREO_48K)
            val ok = engine.startLoopback(source)
            if (!ok) {
                diag("headless restore: engine.startLoopback 返回 false")
                return false
            }
            chain.attach(probe, source)
            replaySettings()
            // 建链时用的可能还是上次设备（扬声器）那套；按当前实际输出设备再对齐一次
            applyDevicePresetHeadless(deviceMonitor.current.value.key, "建链后")
            prefs.edit()
                .putBoolean(ForegroundDspService.KEY_SESSION_WAS_RUNNING, true)
                .putBoolean(ForegroundDspService.KEY_SYSTEM_KILLED_UNACKED, false)
                .apply()
            // headless 恢复成功必须撤掉开机瞬间挂的「内录授权失效」警示——
            // 重启后 Shevery 服务端晚起（binder 未到 → 首启探测失败挂通知），
            // 晚几秒恢复成功却不撤，用户会看到「已经恢复但通知还说失效」。
            runCatching { KeepAliveJobService.clearWarningNotification(context) }
            diag("headless restore: 成功（已重放用户参数）")
            true
        } catch (t: Throwable) {
            diag("headless restore 异常: ${t.javaClass.simpleName}: ${t.message}")
            false
        } finally {
            restoring = false
            chain.building = false
        }
    }

    /** 绑定（或复用）Loopback UserService，最多等 8s（后端由 PrivilegeBroker 决定） */
    private suspend fun bindProbe(): ILoopbackProbe? {
        chain.probe?.let { return it }
        return withTimeoutOrNull(8_000) {
            suspendCancellableCoroutine { cont ->
                privileged.bindLoopbackProbe(
                    processSuffix = PrivilegedClient.PROBE_SUFFIX,
                    version = PrivilegedClient.PROBE_VERSION,
                    callback = object : LoopbackProbeCallback {
                        override fun onConnected(probe: ILoopbackProbe) {
                            runCatching { probe.attachClient(clientBinder) }
                            if (cont.isActive) cont.resume(probe)
                        }

                        override fun onDisconnected() {
                            diag("headless restore: 服务断开")
                            if (cont.isActive) cont.resume(null)
                        }

                        override fun onFailed(errorCode: Int, message: String) {
                            // code=-2 = 验证令牌不匹配（Stellar 复用旧 loopback_probe 进程），
                            // 落日志便于判断是否需要 pkill 后重试
                            lastBindError = errorCode
                            diag("headless restore: 服务启动失败 code=$errorCode $message")
                            if (cont.isActive) cont.resume(null)
                        }
                    },
                )
            }
        }
    }

    /**
     * 参数重放（标量项）。键名与 `MainViewModel` 持久化一致；读不到就用默认值跳过，
     * 因此不会把引擎写成异常状态。
     */
    private fun replaySettings() {
        fun f(key: String, def: Float) = prefs.getFloat(key, def)
        fun b(key: String, def: Boolean) = prefs.getBoolean(key, def)

        runCatching {
            // 增益 / 平衡 / 宽度
            // 增益 / 平衡 / 宽度（含中性值旁路判断，与前台同一套语义）
            runCatching { ParamReplay.applyGainBalanceWidth(engine, prefs) }
                .onFailure { diag("重放失败 applyGainBalanceWidth: ${it.javaClass.simpleName}: ${it.message}") }
            runCatching { ParamReplay.applyDifferenceSurround(engine, prefs) }
                .onFailure { diag("重放失败 applyDifferenceSurround: ${it.javaClass.simpleName}: ${it.message}") }
            // Surround71：旁路 + enabled 参数 + 四参统一走表
            runCatching { ParamReplay.applyS71(engine, prefs) }
                .onFailure { diag("重放失败 applyS71: ${it.javaClass.simpleName}: ${it.message}") }
            runCatching { ParamReplay.applySpatial3D(engine, prefs) }
                .onFailure { diag("重放失败 applySpatial3D: ${it.javaClass.simpleName}: ${it.message}") }
            runCatching { ParamReplay.applyHeadphoneSurround(engine, prefs) }
                .onFailure { diag("重放失败 applyHeadphoneSurround: ${it.javaClass.simpleName}: ${it.message}") }
            // 虚拟环绕：旁路 + 全量参数统一走表（含 Ambisonic/HRTF/Trim/Mute，headless 此前全缺）
            runCatching { ParamReplay.applyVs(engine, prefs) }
                .onFailure { diag("重放失败 applyVs: ${it.javaClass.simpleName}: ${it.message}") }
            // 虚拟 5.1（Ambisonic 解码方式 3）：独立节点，旁路 + 三参数
            runCatching { ParamReplay.applyAmbi51(engine, prefs) }
                .onFailure { diag("重放失败 applyAmbi51: ${it.javaClass.simpleName}: ${it.message}") }
            engine.setBypass(AudioEngine.STEREO_WIDTH_NODE_INDEX, !b("stereo_width_enabled", true))
            // 三个 Gain/Balance 节点的旁路：
            // 前台 applyEqSettings 有 setBypass，headless 此前只发 setParam ——
            // engine.prepare 后它们保持默认 bypass=true，用户调过的输入/输出增益
            // 与平衡会在「系统杀进程自愈」后静默失效。中性值时不启用，与前台语义一致。
            // 低频管家三节点（动态低音 / 低音增强 / 虚拟低音）
            runCatching { ParamReplay.applyLowfreq(engine, prefs) }
                .onFailure { diag("重放失败 applyLowfreq: ${it.javaClass.simpleName}: ${it.message}") }
            // 人声与清晰度：齿音控制 + 清晰度激励（旁路由下方 EffectGroups 循环统一处理）
            runCatching { ParamReplay.applyVocalClarity(engine, prefs) }
                .onFailure { diag("重放失败 applyVocalClarity: ${it.javaClass.simpleName}: ${it.message}") }

            // EQ：段数（eq_mode 即段数）+ 增益/Q/频率/类型/预增益，含 AutoEQ 旁路
            runCatching { ParamReplay.applyEq(engine, prefs) }
                .onFailure { diag("重放失败 applyEq: ${it.javaClass.simpleName}: ${it.message}") }

            // 卷积混响 + 算法混响（FDN）
            runCatching { ParamReplay.applyReverb(engine, prefs) }
                .onFailure { diag("重放失败 applyReverb: ${it.javaClass.simpleName}: ${it.message}") }

            // 限幅 / 压限 / 多段（限幅器自带 true-peak 安全常量，一并走表）
            runCatching { ParamReplay.applyLimiter(engine, prefs) }
                .onFailure { diag("重放失败 applyLimiter: ${it.javaClass.simpleName}: ${it.message}") }
            // 自定义脚本效果器：恢复用户脚本（新节点默认旁路可重载）+ 旁路
            val scriptSrc = prefs.getString("script_effect_source", "") ?: ""
            if (scriptSrc.isNotEmpty()) engine.setScriptSource(scriptSrc)
            engine.setBypass(AudioEngine.SCRIPT_EFFECT_NODE_INDEX, !b("script_effect_enabled", false))
            // P1-6 补齐：脚本机架 3 lane 的完整状态（此前 headless 只恢复脚本内容，
            // lane 开关/滑块/toggle/select/list/顺序/并联/wet 全丢 → 引擎重建后机架参数重置）
            val scriptNode = AudioEngine.SCRIPT_EFFECT_NODE_INDEX
            fun sk(base: String) = base
            for (lane in 0 until 3) {
                fun lk(base: String) = if (lane == 0) base else "${base}_$lane"
                val base = lane * 64
                runCatching {
                    for (i in 0 until 8) {
                        engine.setParam(scriptNode, base + i, prefs.getFloat(lk("script_slider_$i"), 0.5f))
                        engine.setParam(scriptNode, base + 8 + i, prefs.getFloat(lk("script_toggle_$i"), 0f))
                        engine.setParam(scriptNode, base + 16 + i, prefs.getInt(lk("script_select_$i"), 0).toFloat())
                        engine.setParam(scriptNode, base + 32 + i, prefs.getInt(lk("script_list_$i"), 0).toFloat())
                    }
                }.onFailure { diag("重放失败 script lane$lane params: ${it.javaClass.simpleName}: ${it.message}") }
                runCatching { engine.setScriptLaneEnabled(lane, prefs.getBoolean("script_lane_on_$lane", true)) }
                    .onFailure { diag("重放失败 script lane$lane on: ${it.message}") }
                runCatching { engine.setScriptLaneParallel(lane, prefs.getBoolean("script_lane_parallel_$lane", false)) }
                    .onFailure { diag("重放失败 script lane$lane parallel: ${it.message}") }
                runCatching { engine.setScriptLaneWet(lane, prefs.getFloat("script_lane_wet_$lane", 1f / 3f)) }
                    .onFailure { diag("重放失败 script lane$lane wet: ${it.message}") }
            }
            runCatching {
                val order = (prefs.getString("script_lane_order", "0,1,2") ?: "0,1,2")
                    .split(",").mapNotNull { it.trim().toIntOrNull() }
                if (order.size == 3) engine.setScriptLaneOrder(order[0], order[1], order[2])
            }.onFailure { diag("重放失败 script lane order: ${it.message}") }
            // 单段压缩器（六参 + 侧链/混合/检测/前瞻/过采样）
            runCatching { ParamReplay.applyCompressor(engine, prefs) }
                .onFailure { diag("重放失败 applyCompressor: ${it.javaClass.simpleName}: ${it.message}") }
            // 效果组的旁通重放：遍历 [EffectGroups.all]，
            // 每组每槽都按「总闸 && 该槽记忆」下发。
            // 这样新增一个效果组只需在 EffectGroups 里加一条 spec ——
            // 不必再回来改这里，也就不会出现「加了新组忘了重放」。
            for (group in EffectGroups.all) {
                for (slot in group.slots) {
                    engine.setBypass(slot.nodeIndex, !group.shouldPlay(prefs, slot.key))
                }
            }
            runCatching { ParamReplay.applyMultiband(engine, prefs) }
                .onFailure { diag("重放失败 applyMultiband: ${it.javaClass.simpleName}: ${it.message}") }
        }.onFailure { diag("参数重放部分失败: ${it.javaClass.simpleName}: ${it.message}") }

        // 兜底：headless 建链后同样存在「graph 刚建 / 命令尚未被实时线程消费」的时序，
        // 延迟回读 verifyBypass() 与下发期望比对；不一致才重放一次并二次校验。
        // 与前台 applyEqSettings 同口径（ARCHITECTURE §2.1 规则 4）。
        if (!bypassVerifyPending) {
            bypassVerifyPending = true
            scope.launch {
                // 等首个有输入的块（最多 15s）再校验：空载时命令不被消费，读回无意义。
                var waited = 0
                // 天花板：15s 内无输入即放弃（headless 场景避免协程长期挂起）。
                // 超出：需要更长的场景改事件驱动；空载阈值 <0.001 见前台同口径说明。
                while (waited < 15_000) {
                    val lvl = runCatching { engine.stats.value.inputLevel }.getOrDefault(0f)
                    if (lvl >= 0.001f) break
                    kotlinx.coroutines.delay(500)
                    waited += 500
                }
                if (waited >= 15_000) {
                    diag("bypass 校验放弃（headless 15s 无输入）")
                    bypassVerifyPending = false
                    return@launch
                }
                // 天花板：400ms 覆盖实时线程消费积压（比前台多留 100ms，headless 建链更慢）。
                // 超出：仍不一致时先看 diag 的 "param queue FULL" 计数，再决定是否加长。
                kotlinx.coroutines.delay(400)
                val d1 = runCatching { engine.verifyBypass() }.getOrElse { emptyList() }
                if (d1.isEmpty()) {
                    diag("bypass 校验通过（headless，期望 ${engine.bypassExpectationCount()} 项）")
                } else {
                    diag("bypass 校验不一致 ${d1.size}/${engine.bypassExpectationCount()} 项 → 重放：${d1.take(6)}")
                    replaySettings()
                    kotlinx.coroutines.delay(400)
                    val d2 = runCatching { engine.verifyBypass() }.getOrElse { emptyList() }
                    diag("bypass 二次校验：仍不一致 ${d2.size} 项 ${d2.take(6)}")
                }
                bypassVerifyPending = false
            }
        }
    }
}
