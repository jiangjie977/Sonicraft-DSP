/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft.core.engine

import android.media.projection.MediaProjection
import com.jiangjie.Sonicraft.core.audio.AudioFormat
import com.jiangjie.Sonicraft.core.audio.EngineMode
import kotlinx.coroutines.flow.StateFlow

/**
 * 音效引擎门面。
 *
 * 职责：编排 DSP 管线，维护单一状态流。实际信号路径（架构澄清，随
 * AudioSource/AudioSink 死接口清理）：
 * Kotlin 采集层（CaptureRelaySource 内录推送回调）→ JNI pushInput → native 引擎
 * （DspGraph 与 AAudio 输出均在 native 侧）；投影 token 经 [startCapture] 传入。
 */
interface AudioEngine {
    val state: StateFlow<EngineState>
    val stats: StateFlow<EngineStats>
    val currentMode: EngineMode?

    /**
     * 输出流停摆警示：看门狗检测到 processCount 5s 不增长
     * 且重建失败时挂非 null 描述，重建成功自动清空。事故里看门狗每 5s
     * 静默重试全败 22 分钟零日志零感知——此处保证「流在死、在重建、在失败」对 UI 可见。
     */
    val outputStalled: StateFlow<String?>
        get() = kotlinx.coroutines.flow.MutableStateFlow(null)

    /** 准备引擎：创建 DSP 图并自检。成功进入 [EngineState.Ready]。 */
    suspend fun prepare(mode: EngineMode, format: AudioFormat = AudioFormat.STEREO_48K)

    fun start()
    fun suspend()
    fun resume()

    /** Mode B 专用入口：持有 MediaProjection 后接线内录源 + 输出。[excludedUids] 为不捕获的 app uid。 */
    fun startCapture(projection: MediaProjection, excludedUids: IntArray = IntArray(0))

    /**
     * P1 专用入口：用 [LoopbackPcmSource]（特权侧 AudioPolicy/LOOP_BACK）
     * 作为输入源，替代 MediaProjection。可抓 opt-out app（酷狗 ALLOW_CAPTURE_BY_SYSTEM
     * + 0x400）的流。
     * @return false = 源启动失败（调用方回退）
     */
    fun startLoopback(source: LoopbackPcmSource): Boolean = false

    /** 运行时设置噪声门限（RMS）：0 = 禁用，>0 = 输入 RMS 低于该值时输出平滑静音。 */
    fun setNoiseGateThreshold(threshold: Float) {}

    /** 测试模式：引擎输出替换为 440Hz 正弦波（验证输出通路）。 */
    fun setTestTone(enabled: Boolean) {}

    /**
     * 音频取证（M6.1）：开始双端抓 seconds 秒 PCM 到 dir。返回 false = 未运行/失败。
     * 默认空实现（false）。
     */
    fun dumpAudio(dir: String, seconds: Int): Boolean = false

    /** 运行时下发 DSP 节点参数（非旁路型）。默认空实现。 */
    fun setParam(nodeIndex: Int, paramId: Int, value: Float) {}

    /** 运行时切换节点旁路（A/B 标尺）。默认空实现。 */
    fun setBypass(nodeIndex: Int, bypass: Boolean)
    fun nodeBypassed(nodeIndex: Int): Boolean { return false }

    /** 回读校验：返回「下发期望值 ≠ 节点实际 bypass」的条目，空表示一致。 */
    fun verifyBypass(): List<String> = emptyList()

    /** 已记录的 bypass 期望项数（用于日志判断校验是否真的覆盖到）。 */
    fun bypassExpectationCount(): Int = 0

    /** 空间环绕声像定位自检（非实时；返回多行文本报告）。默认空实现。 */
    fun vsSelfTest(): String = ""

    /** 耳机环绕节点运行状态探针（非实时诊断）。默认空实现。 */
    fun hsProbe(): String = ""

    /** 虚拟 5.1 节点运行状态探针（非实时诊断）。默认空实现。 */
    fun ambi51Probe(): String = ""

    /** 矩阵环绕上混方位只读快照（18 项；[0]=解码器 id，[17]=1 旁路，5..16=12 路能量）。默认全旁路。 */
    fun upmixState(): FloatArray = FloatArray(18) { 0f }.also { it[0] = -1f; it[17] = 1f }

    /**
     * 自定义脚本效果器：下发类 C（SCVM）脚本源。非实时线程调用；
     * 旁路状态下即时重载，否则下次引擎重建生效。默认空实现。
     */
    fun setScriptSource(source: String, instance: Int = 0) {}

    /** 自定义脚本效果器：脚本使用的 slider 位图（bit i = slider(i+1) 被引用）。默认 0。 */
    fun scriptSliderMask(instance: Int = 0): Int = 0

    /** 自定义脚本效果器：各 slider 范围（out[2i]=min,[2i+1]=max）。默认 false。 */
    fun scriptSliderRanges(out: FloatArray, instance: Int = 0): Boolean = false

    /** 自定义脚本效果器：toggle/select/button 控件描述（JSON）。默认空数组。 */
    fun scriptControls(instance: Int = 0): String = "[]"

    /** 自定义脚本效果器：只做编译检查（不生效）。默认无错误。 */
    fun checkScript(source: String): String = ""

    /** 自定义脚本效果器：启停某个 lane（0..2）。默认空实现。 */
    fun setScriptLaneEnabled(instance: Int, enabled: Boolean) = Unit

    /** 自定义脚本效果器：槽位拓扑（true = 并联）。默认空实现。 */
    fun setScriptLaneParallel(instance: Int, parallel: Boolean) = Unit

    /** 自定义脚本效果器：并联支路混合比例（0..2）。默认空实现。 */
    fun setScriptLaneWet(instance: Int, wet: Float) = Unit

    /** 自定义脚本效果器：槽位处理顺序（lane 索引排列）。默认空实现。 */
    fun setScriptLaneOrder(a: Int, b: Int, c: Int) = Unit

    /** 自定义脚本效果器：RMS 探针（后台诊断，不进 UI）。默认无数据。 */
    fun scriptRmsLevels(out: FloatArray): Boolean = false

    /** 自定义脚本效果器：机架级干湿（0 全干 / 1 全湿）。默认空实现。 */
    fun setScriptRackWet(wet: Float) = Unit

    /** 自定义脚本效果器：机架整体延迟（样本）。默认 0。 */
    fun scriptLatency(): Int = 0

    /** 自定义脚本效果器：各 slider 默认值（out[0..7]=值,[8..15]=是否声明）。默认 false。 */
    fun scriptSliderDefaults(out: FloatArray, instance: Int = 0): Boolean = false

    /** 自定义脚本效果器：最近一次编译错误（空 = 无错误）。默认空。 */
    fun scriptError(instance: Int = 0): String = ""

    /**
     * 输出缓冲帧数（用户可调）。
     * 越大越抗尖峰（不爆音）、延迟越高；frames<=0 恢复默认（2×burst，下限 384 帧）。
     */
    fun setBufferFrames(frames: Int) {}

    /** 输出缓冲状态：[0] 可调性(-1 未知 / 0 设备固定 / 1 可调)，[1] 实际缓冲帧数。 */
    fun bufferState(): IntArray = intArrayOf(-1, 0)

    /**
     * 加载外部 IR 文件（wav/.irs/.ir/pcm/fir；iir 递归系数不适用卷积架构会被拒绝）
     * 到卷积混响 slot 4（M4c.2）。非实时线程调用（调用方协程内）。
     * 返回 null = 成功（之后 SetParam(CONVOLVER, PRESET, 4) 切换）；
     * 非 null = 失败原因。IR 会被重采样到引擎采样率、截断到 2.7s 上限并做 -80dB 尾部裁剪。
     */
    fun loadImpulseResponse(path: String): String? = "引擎未就绪"

    /**
     * 卷积尾分区上限（低端机负载分档）：各预设有效尾分区钳到 min(t_, limit)，
     * 0 = 不限制。引擎未创建时实现方应暂存，创建后补发。默认空实现。
     */
    fun setTailPartitionLimit(maxParts: Int) {}

    /**
     * 多频段每段计量：9 个 float，[band*3 + 0/1/2] = 入峰值 / GR(dB) / 出峰值，
     * band 0=低 1=中 2=高。null = 引擎未就绪或不支持。
     * 供多段压限 UI 的 IN/GR/OUT 电平表，UI 侧按 ~10fps 轮询即可（块级快照，非采样级）。
     */
    fun multibandMeters(): FloatArray? = null

    /**
     * 单段压缩器计量：{输入峰值, 增益衰减 dB, 输出峰值, GR 峰值保持 dB}。
     * null = 引擎未就绪或无压缩器节点（调用方跳过本次刷新，不清零已有读数）。
     */
    fun compressorMeters(): FloatArray? = null

    /**
     * 病态脏前置自动对齐开关（方案 A）：开=装载 IR 时裁除脏前置
     * （-96~-60dB 且 >30ms）静音前缀，干湿对齐；纯零前置（设计型延迟）不裁。
     * 引擎未创建时实现方应暂存，创建后补发。默认开。默认空实现。
     */
    fun setTrimSickHead(enabled: Boolean) {}

    /** 用户 IR 分析数据：[energyL, energyR, frames, L包络(512), R包络(512)]；未加载返回 null */
    fun irAnalysis(): FloatArray? = null

    /**
     * EQ 输出实时频谱（64 带 dB，-60..0，峰值保持）：手绘区衬底用。
     * FFT 在 UI 拉取线程；引擎未运行返回 null。默认空实现（null）。
     */
    fun eqSpectrum(): FloatArray? = null

    /**
     * 卷积混响预设显示名（native X-macro 单源下发；索引与 companion 的 REVERB_PRESET_*
     * 常量对齐）。null/空 = 不可用（native 库未加载），UI 侧需按序号降级显示。
     */
    fun convolverPresetNames(): Array<String>? = null

    fun stop(reason: StopReason = StopReason.USER_REQUESTED)

    companion object {
        /**
         * 运行图节点索引（链序约定，与 NativeAudioEngine 构造顺序一致；
         * 加入脚本效果器后共 14 节点）：
         * 输入Gain(0) → Balance(1) → EQ(2) → 动态低音(3) → 虚拟低音(4) → 低音增强(5) →
         * Comp(6) → 多频段(7) → Conv(8) → 算法混响(9) → Width(10) → 输出Gain(11) →
         * 脚本效果器(12) → Lim(13)
         * 铁律：输入 Gain/Balance 钉死链首（源校正区）、Comp/多频段/输出 Gain/Lim 钉死
         * 链尾（动态尾段）、Lim 绝对末级、效果类节点在两者之间。卷积混响与算法混响并列于
         * 效果区（index 5/6），运行时二者互斥激活（其一旁路）；单段压缩器(3) 与多频段(4)
         * 互斥激活由 Kotlin 层状态机联动。
         */
        const val INPUT_GAIN_NODE_INDEX = 0
        const val BALANCE_NODE_INDEX = 1
        const val EQ_NODE_INDEX = 2

    /** AutoEq 耳机校正节点：与 [EQ_NODE_INDEX] 同为 ParametricEqNode，参数区完全独立 */
    const val AUTO_EQ_NODE_INDEX = 3
        // 多段 EQ：93 参容量（[0,31)增益 [31,62)Q [62,93)频率 93=段数 10/15/31）
        const val EQ_PARAM_BAND_COUNT = 93
        const val EQ_PARAM_PREGAIN_DB = 94  // M9 批3 总增益（dB ±12）
        const val EQ_Q_BASE = 31
        const val EQ_FREQ_BASE = 62
        const val EQ_TYPE_BASE = 95  // M9 AutoEQ 前置：段类型（0=PK 1=LSC 2=HSC，95~125）
        /**
         * 虚拟环绕节点：位于 AutoEq 之后、低频/动态之前。
         * 默认 bypass=true，由 prefs `vs_enabled` 控制；参数 id 见 [VS_PARAM_*]。
         */
        const val VIRTUAL_SURROUND_NODE_INDEX = 4

        const val DYNAMIC_BASS_NODE_INDEX = 5
        const val VIRTUAL_BASS_NODE_INDEX = 6
        const val BASS_ENHANCE_NODE_INDEX = 7

        /**
         * 低切（扬声器）：低频管家收尾节点，切掉 0~300 Hz 低频。
         * 位于低音增强之后、压缩器之前（放前面会被低音增强/虚拟低音补回低频而失效）。
         * 默认 bypass=true，由 prefs `low_cut_enabled` 控制；参数 id 见 [LOW_CUT_PARAM_*]。
         */
        const val LOW_CUT_NODE_INDEX = 8

        const val COMPRESSOR_NODE_INDEX = 9
        const val MULTIBAND_NODE_INDEX = 10

        /** 多段参数个数（[0,20) 为可调参数 id）。单一真相源，Kotlin 侧引用本常量 */
        const val MULTIBAND_PARAM_COUNT = 20
        const val CONVOLVER_NODE_INDEX = 11
        const val ALGORITHMIC_REVERB_NODE_INDEX = 12
        const val STEREO_WIDTH_NODE_INDEX = 13
        const val OUTPUT_GAIN_NODE_INDEX = 14

        /**
         * 自定义脚本效果器：位于 OutputGain 之后、Limiter 之前，
         * 保证 Limiter 仍是绝对末级（用户脚本 boost 也会被限幅兜住）。
         * 默认 bypass=true，由 prefs `script_effect_enabled` 控制。
         */
        const val SCRIPT_EFFECT_NODE_INDEX = 15

        /**
     * Surround71 环绕节点：与矩阵环绕（[VIRTUAL_SURROUND_NODE_INDEX]）
     * **互斥**，开一个要关另一个。参数 id 见 [S71_PARAM_*]，与本节点内部枚举一一对应。
     *
     * 注意：低切节点插入低频管家末尾后，本节点由 15 顺延到 16；**Limiter 索引由 21 变 22**。
     */
    const val S71_NODE_INDEX = 16

    /** 3D 空间音频（SADIE II 真人 HRTF，独立节点）：17（跨语言契约，必须与 C++ kNodeSpatial3D 一致） */
    const val SPATIAL3D_NODE_INDEX = 17

    /** 差分环绕（Difference Surround）：18（跨语言契约，必须与 C++ kNodeDifferenceSurround 一致） */
    const val DIFFERENCE_SURROUND_NODE_INDEX = 18

    /** 人声与清晰度组：齿音控制（De-esser）+ 清晰度激励（Exciter）+ 清晰度（Clarity），插在 Limiter 之前 */
    const val DEESSER_NODE_INDEX = 19
    const val EXCITER_NODE_INDEX = 20
    const val CLARITY_NODE_INDEX = 21

    /** 耳机环绕（5 档 HRIR 卷积）：插在 Clarity 之后、Limiter 之前，参数 id 见 [HEADPHONE_SURROUND_PARAM_*] */
    const val HEADPHONE_SURROUND_NODE_INDEX = 22
    const val HEADPHONE_SURROUND_PARAM_ENABLED = 0
    const val HEADPHONE_SURROUND_PARAM_LEVEL = 1
    /** 声像偏移（ITD）：−1.0~+1.0 ms，正=延迟左耳→声像偏右 */
    const val HEADPHONE_SURROUND_PARAM_ITD_MS = 2
    /** 高频亮度（6 kHz high shelf）：−6~+6 dB */
    const val HEADPHONE_SURROUND_PARAM_BRIGHTNESS_DB = 3

    /** 虚拟 5.1（Ambisonic 第三种解码方式，独立节点）：插在 Limiter 之前 */
    const val AMBI51_NODE_INDEX = 23
    const val AMBI51_PARAM_STRENGTH = 0
    const val AMBI51_PARAM_WIDTH = 1
    const val AMBI51_PARAM_CENTER_FOCUS = 2

    /** Limiter 绝对末级（index 24，新节点一律插在它之前） */
    const val LIMITER_NODE_INDEX = 24

        // ---- 虚拟环绕参数 id（与 native `vs::Param` 一一对应，跨语言契约）----
        const val VS_PARAM_ENABLED = 0

    /**
     * Surround71 环绕节点的参数 id（与 C++ `sonicraft::dsp::s71::Param` 一一对应）。
     * 注意与 VS_PARAM_* 是**独立命名空间**（引擎按节点分发），可以重号。
     */
    // ---- 3D 空间音频参数 id（与 native Spatial3DNode 一一对应）----
    const val SPATIAL3D_PARAM_ENABLED = 0
    const val SPATIAL3D_PARAM_AZIMUTH = 1
    const val SPATIAL3D_PARAM_ELEVATION = 2
    const val SPATIAL3D_PARAM_FRONTBACK = 3

    const val S71_PARAM_ENABLED = 0
    const val S71_PARAM_HEADPHONE_MODE = 1
    const val S71_PARAM_UPMIX = 2
    const val S71_PARAM_EXTERNALIZE = 3
    const val S71_PARAM_WIDTH = 4
    const val S71_PARAM_OUTPUT_GAIN_DB = 5
    const val S71_PARAM_BASS_BOOST_DB = 6
    const val S71_PARAM_BASS_MANAGEMENT = 7
    const val S71_PARAM_SURROUND_LEVEL_DB = 8
    const val S71_PARAM_CENTER_LEVEL_DB = 9
    /** 8 路声道增益起点（FL/FR/FC/LFE/BL/BR/SL/SR 各 +0..+7） */
    const val S71_PARAM_SPEAKER_GAIN0 = 10
    /** 低音增强（与矩阵环绕共用同一组用户参数） */
    const val S71_PARAM_BASS_ENHANCER = 26
    const val S71_PARAM_BASS_ENHANCER_MODE = 27
    /** 与矩阵环绕共用同一组 UI 的空间参数（各节点内独立实现） */
    const val S71_PARAM_ROOM_SIZE = 28
    const val S71_PARAM_ROOM_WET = 29
    const val S71_PARAM_CENTER_MODE = 30
    const val S71_PARAM_DIALOG = 31

        /**
         * HRTF 模型：0 = 内置 139-tap KEMAR；1..5 = 实测 HRIR 数据集（557 tap）；
         * 6 = 参数化V2（仅矩阵环绕生效，本节点回退内置 KEMAR）。
         */
        const val S71_PARAM_HRTF_MODEL = 32
    /** 8 路声道延迟（ms）起点：FL/FR/FC/LFE/BL/BR/SL/SR 各 +0..+7 */
    const val S71_PARAM_SPEAKER_DELAY0 = 18
        const val VS_PARAM_MODE = 1
        const val VS_PARAM_SURROUND_GAIN = 2
        const val VS_PARAM_CENTER_GAIN = 3
        const val VS_PARAM_REAR_GAIN = 4
        const val VS_PARAM_FRONT_GAIN = 5
        const val VS_PARAM_DISTANCE = 6
        const val VS_PARAM_ENCODE_STRENGTH = 7
        const val VS_PARAM_CENTER_MODE = 8
        const val VS_PARAM_DIALOG = 9
        const val VS_PARAM_DIALOG_ENABLED = 10
        const val VS_PARAM_BASS_ENHANCER = 11
        const val VS_PARAM_BASS_ENHANCER_MODE = 12
        const val VS_PARAM_REAR_CENTER_ENABLED = 13
        const val VS_PARAM_REAR_CENTER_DELAY_MS = 14
        /** HRTF 模型：0=参数化(原) 1..5=实测数据集 6=参数化V2(数据拟合) */
        const val VS_PARAM_HRTF_MODEL = 15
        const val VS_PARAM_HRTF_MODE = 16
        const val VS_PARAM_HEIGHT_STRENGTH = 17
        const val VS_PARAM_EARLY_REFLECTION = 18
        const val VS_PARAM_AMBISONIC = 19
        const val VS_PARAM_STEREO_EXPAND = 20
        const val VS_PARAM_HEAD_TRACK = 21
        const val VS_PARAM_HEAD_YAW = 22
        const val VS_PARAM_ROOM_SIZE = 23
        const val VS_PARAM_ROOM_WET_DRY = 24

        // ---- 逐声道 trim（dB，−12~+12）与静音 ----
        // 顺序固定 FL/FR/C/SL/SR/CS/LFE，与 native vs::Param 的 25~38 一一对应
        const val VS_PARAM_TRIM_L = 25
        const val VS_PARAM_TRIM_C = 26
        const val VS_PARAM_TRIM_R = 27
        const val VS_PARAM_TRIM_SL = 28
        const val VS_PARAM_TRIM_SR = 29
        const val VS_PARAM_TRIM_CS = 30
        const val VS_PARAM_TRIM_LFE = 31
        const val VS_PARAM_MUTE_L = 32
        const val VS_PARAM_MUTE_C = 33
        const val VS_PARAM_MUTE_R = 34
        const val VS_PARAM_MUTE_SL = 35
        const val VS_PARAM_MUTE_SR = 36
        const val VS_PARAM_MUTE_CS = 37
        const val VS_PARAM_MUTE_LFE = 38

        /** 仅解码测试：解码 → trim → 双耳，其余旁通 */
        const val VS_PARAM_DEBUG_RAW = 39

        /** BS.775 等响：环绕补偿到与前置同响 */
        const val VS_PARAM_BS775 = 40
    const val VS_PARAM_TRANSIENT_PROTECT = 41

        /** Ambisonic 解码器：前向聚焦（0~1，0=最宽 1=max-rE） */
        const val VS_PARAM_AMBI_FOCUS = 42

        /** VBAP 解码器：扩散量（0~1，0=纯 VBAP 只点亮 2 只扬声器） */
        const val VS_PARAM_VBAP_SPREAD = 43

        /** HRTF 方位密度：0=8 方位最近邻（现状） 1=高密度表（KEMAR 72 / CIPIC 25） */
        const val VS_PARAM_HRTF_DENSITY = 44


        /**
         * 低音增强参数 id（与 native `BassEnhanceNode` 常量对齐）。
         * **跨语言契约**：任一侧改动都要同步。
         */
        // 动态模式参数
        const val BASS_ENHANCE_PARAM_AMOUNT = 0
        const val BASS_ENHANCE_PARAM_DEEP = 1
        const val BASS_ENHANCE_PARAM_PUNCH = 2
        // 模式切换与经典模式参数
        const val BASS_ENHANCE_PARAM_MODE = 3
        const val BASS_ENHANCE_PARAM_CLASSIC_GAIN = 4
        const val BASS_ENHANCE_PARAM_CLASSIC_Q = 5
        const val BASS_ENHANCE_PARAM_CLASSIC_CENTER = 6

        /** 模式取值（与 C++ `kModeClassic` / `kModeDynamic` 对齐） */
        const val BASS_ENHANCE_MODE_CLASSIC = 0
        const val BASS_ENHANCE_MODE_DYNAMIC = 1

        /**
         * 低切（扬声器）参数 id（与 native `LowCutNode` 常量对齐）。
         * **跨语言契约**：任一侧改动都要同步。
         *   · FREQ_HZ：0~300 Hz（0 = 不切，逐位透传）
         *   · SLOPE：档位索引 0..3 → 6 / 12 / 18 / 24 dB/oct（默认 3 = 24）
         *   · DEPTH_DB：0~60 dB 最大衰减深度（0 = 透明，默认 30）
         */
        const val LOW_CUT_PARAM_FREQ_HZ = 0
        const val LOW_CUT_PARAM_SLOPE = 1
        const val LOW_CUT_PARAM_DEPTH_DB = 2

        /**
         * 虚拟低音参数 id（与 native `VirtualBassNode` 常量对齐）。
         * **跨语言契约**：任一侧改动都要同步。
         */
        const val VIRTUAL_BASS_PARAM_AMOUNT = 0
        const val VIRTUAL_BASS_PARAM_HARMONIC = 1
        const val VIRTUAL_BASS_PARAM_MID_GAIN = 2
        const val VIRTUAL_BASS_PARAM_HIGH_GAIN = 3
        const val VIRTUAL_BASS_PARAM_ENVELOPE_RATE = 4

        /**
         * 动态低音参数 id（与 native `DynamicBassNode` 常量对齐）。
         * **跨语言契约**：任一侧改动都要同步，漏改会让参数打到错误 id 上（静默失效）。
         */
        const val DYNAMIC_BASS_PARAM_AMOUNT = 0
        const val DYNAMIC_BASS_PARAM_SUBSONIC_HZ = 1
        const val DYNAMIC_BASS_PARAM_FOCUS_HZ = 2
        const val DYNAMIC_BASS_PARAM_BOOST_DEPTH = 3
        const val DYNAMIC_BASS_PARAM_PROTECT_LEVEL = 4

        /** GainNode 参数 id（输入/输出增益共用，与 native GainNode 常量对齐）。 */
        const val GAIN_PARAM_GAIN = 0

    /**
     * 输出增益上限（线性，5.6234 = +15 dB）。
     *
     * 输入增益仍为 2.0（+6 dB）：前端过载不可逆，一旦采进来的波形被削平，
     * 后面任何处理都救不回来。输出增益之后只剩脚本效果器与限幅器，
     * 超出部分会被限幅兜住，所以可以放宽。
     */
    const val OUTPUT_GAIN_MAX = 2.0f

    /** 输出级内建基准（0 dB = ×1.0，当前不烘焙提升），在 native 侧设定，不经过旋钮 */
    const val OUTPUT_MAKEUP_DB = 0.0f

    /** 输入增益上限（+6 dB），不要放宽 */
    const val INPUT_GAIN_MAX = 2.0f

        /** BalanceNode 参数 id（-1=全左，0=居中，+1=全右）。 */
        const val BALANCE_PARAM_BALANCE = 0

        /** StereoWidthNode 参数 id（与 native StereoWidthNode 常量对齐）。 */
        const val STEREO_WIDTH_PARAM_WIDTH = 0

        // ---- 齿音控制（De-esser）参数 id（与 native DeEsserNode 常量一一对应）----
        const val DEESSER_PARAM_FREQ_HZ = 0
        const val DEESSER_PARAM_THRESHOLD_DB = 1
        const val DEESSER_PARAM_RATIO = 2
        const val DEESSER_PARAM_ATTACK_MS = 3
        const val DEESSER_PARAM_RELEASE_MS = 4
        const val DEESSER_PARAM_MIX = 5

        // ---- 清晰度激励（Exciter）参数 id（与 native ExciterNode 常量一一对应）----
        const val EXCITER_PARAM_FREQ_HZ = 0
        const val EXCITER_PARAM_DRIVE = 1
        const val EXCITER_PARAM_MIX = 2
        const val EXCITER_PARAM_CEIL_HZ = 3

        // ---- 清晰度（Clarity：三模式高频提亮）参数 id（与 native ClarityNode 常量一一对应）----
        const val CLARITY_PARAM_MODE = 0
        const val CLARITY_PARAM_GAIN_DB = 1
        /** 模式 3（高音增强）的高架中心频率 3000~12000 Hz（默认 8000；其它模式固定 4.5 kHz） */
        const val CLARITY_PARAM_SHELF_HZ = 2

        // 差分环绕（Difference Surround）：M/S 侧信息高频延迟，中置直通不漂移
        const val DIFFERENCE_SURROUND_PARAM_DELAY_MS = 0 // 侧信息高频延迟 0~30ms
        const val DIFFERENCE_SURROUND_PARAM_MODE = 1     // 0=经典差分 1=中置保护(减弱回补)
        const val DIFFERENCE_SURROUND_PARAM_SIDE = 2     // 0=延迟右声道 1=延迟左声道

        /** ConvolverNode 参数 id（与 native ConvolverNode 常量对齐）。 */
        const val CONVOLVER_PARAM_PRESET = 0

        /** ConvolverNode 湿声电平参数（0~2，全预设生效，1 = 各预设归一基准）。 */
        const val CONVOLVER_PARAM_WET = 1

        /** ConvolverNode 干声电平参数（0~1.2，乘各预设干声增益，1 = 原表值）。 */
        const val CONVOLVER_PARAM_DRY = 2

        /** ConvolverNode 湿声低切 Hz（0=关，40~400，RBJ highpass Q=0.707）。 */
        const val CONVOLVER_PARAM_LOWCUT = 3

        /** ReverbNode（FDN 算法混响，index 5）参数 id（与 native ReverbNode 常量对齐）。 */
        const val REVERB_PARAM_ROOM_SIZE = 0
        const val REVERB_PARAM_HUMIDITY = 1
        const val REVERB_PARAM_STEREO_WIDTH = 2
        const val REVERB_PARAM_WET = 3
        const val REVERB_PARAM_DRY = 4
        const val REVERB_PARAM_MODE = 5

        /** 混响预设（索引与 native ConvolverNode X-macro 枚举强同步，harness 7p 锁值；
         *  显示名经 [convolverPresetNames] 由 native 下发，勿在此硬编码文案）。
         *  1-4 = 实测 RIR（680ms 完整尾）。 */
        const val REVERB_PRESET_DRY = 0
        const val REVERB_PRESET_SMALL_ROOM = 1
        const val REVERB_PRESET_MEDIUM_ROOM = 2   // 客厅 RIR
        const val REVERB_PRESET_HALL = 3          // 大房间 RIR
        const val REVERB_PRESET_CATHEDRAL = 4     // 教堂 RIR（源 2.5s，截 680ms）
        const val REVERB_PRESET_USER = 5          // 自定义 IR（loadImpulseResponse 成功后可选）

        /** LimiterNode 参数 id（与 native LimiterNode 常量对齐）。 */
        const val LIMITER_PARAM_CEILING_DB = 0
        const val LIMITER_PARAM_RELEASE_MS = 1

        /** LimiterNode true-peak 检测开关（1=开）：BS.1770 式 4x 过采样重构真峰估计，
         *  防 DAC Gibbs 过冲穿透 ceiling。native 默认 0（harness 默认链 bit-exact 不破），
         *  Kotlin 引擎构链后由 applyAllParams 统一下发 1。 */
        const val LIMITER_PARAM_TRUE_PEAK = 2

    /** 分段门限（相对输出上限的 dB 偏移，负值）：低 / 中 / 高 */
    const val LIMITER_PARAM_GATE_LOW_DB = 3
    const val LIMITER_PARAM_GATE_MID_DB = 4
    const val LIMITER_PARAM_GATE_HIGH_DB = 5

    /** 去直流开关（0/1）：抵消单极性限幅累积的偏移 */
    const val LIMITER_PARAM_DC_BLOCK = 6

        /** CompressorNode 参数 id（与 native CompressorNode 常量对齐）。 */
        const val COMPRESSOR_PARAM_THRESHOLD_DB = 0
        const val COMPRESSOR_PARAM_RATIO = 1
        const val COMPRESSOR_PARAM_ATTACK_MS = 2
        const val COMPRESSOR_PARAM_RELEASE_MS = 3
        const val COMPRESSOR_PARAM_MAKEUP_DB = 4
    /** 拐点宽度（dB，0 = 硬拐点） */
    const val COMPRESSOR_PARAM_KNEE_DB = 5
    /** 侧链高通截止（Hz，0 = 关闭；默认 120，暂未暴露 UI） */
    const val COMPRESSOR_PARAM_SIDECHAIN_HP_HZ = 6
    /** 并联混合（0 = 全干 / 1 = 全湿） */
    const val COMPRESSOR_PARAM_MIX = 7
    /** 检测模式（0 = peak / 1 = RMS） */
    const val COMPRESSOR_PARAM_DETECT_MODE = 8
    /** 前瞻（ms，0~10） */
    const val COMPRESSOR_PARAM_LOOKAHEAD_MS = 9
    /** 过采样（1 = 关闭 / 2 = 2x） */
    const val COMPRESSOR_PARAM_OVERSAMPLE = 10

        /**
         * MultibandNode（多频段压限，index 4）参数 id（与 native MultibandNode
         * 常量对齐）。每段六参：thr(dB)/ratio(:1)/atk(ms)/rel(ms)/knee(dB)/gain(dB)，
         * 三段独立 knee；+ 两个分频点。knee 区间 [0,12]dB，段增益 [-12,12]dB。
         */
        const val MULTIBAND_PARAM_LOW_THRESHOLD_DB = 0
        const val MULTIBAND_PARAM_LOW_RATIO = 1
        const val MULTIBAND_PARAM_LOW_ATTACK_MS = 2
        const val MULTIBAND_PARAM_LOW_RELEASE_MS = 3
        const val MULTIBAND_PARAM_LOW_KNEE_DB = 4
        const val MULTIBAND_PARAM_LOW_GAIN_DB = 5
        const val MULTIBAND_PARAM_MID_THRESHOLD_DB = 6
        const val MULTIBAND_PARAM_MID_RATIO = 7
        const val MULTIBAND_PARAM_MID_ATTACK_MS = 8
        const val MULTIBAND_PARAM_MID_RELEASE_MS = 9
        const val MULTIBAND_PARAM_MID_KNEE_DB = 10
        const val MULTIBAND_PARAM_MID_GAIN_DB = 11
        const val MULTIBAND_PARAM_HIGH_THRESHOLD_DB = 12
        const val MULTIBAND_PARAM_HIGH_RATIO = 13
        const val MULTIBAND_PARAM_HIGH_ATTACK_MS = 14
        const val MULTIBAND_PARAM_HIGH_RELEASE_MS = 15
        const val MULTIBAND_PARAM_HIGH_KNEE_DB = 16
        const val MULTIBAND_PARAM_HIGH_GAIN_DB = 17
        const val MULTIBAND_PARAM_SPLIT1_HZ = 18
        const val MULTIBAND_PARAM_SPLIT2_HZ = 19
    }
}
