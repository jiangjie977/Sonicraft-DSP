/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft.ui

/** 应用内 README 小节。页面里有 简体中文 / English 两个按钮，直接切换所选列表。 */
data class ReadmeSection(val title: String, val body: String)

/** 中文版 README（与仓库 README.md 的定位一致，App 内做精简呈现）。 */
val README_SECTIONS_ZH: List<ReadmeSection> = listOf(
    ReadmeSection(
        "Sonicraft 是什么",
        "Android 上的旁路式 DSP 音效引擎：抓取本机正在播放的音频流（任意播放器），" +
            "在自有 DSP 图上实时处理，再送回当前输出设备。不是音乐播放器，对音源 App 无侵入。",
    ),
    ReadmeSection(
        "主要功能",
        "· 参数均衡器（PEQ）：1~31 段、对数频率轴、节点拖拽、段类型 PK/LSC/HSC；实际频响曲线实时精算。\n" +
            "· AutoEq 耳机校正：支持 ParametricEQ / FixedBandEQ / GraphicEQ / 结果 CSV 导入、曲线预览与本地库。\n" +
            "· 卷积混响 + 算法混响（FDN）：分区卷积，支持自定义脉冲响应（脉冲库）与内置预设，两者可叠加。\n" +
            "· 多段压限 / 单段压缩器 / 限幅器：三段限幅 + 真峰值保护，支持并联混合、前瞻、2× 过采样、侧链高通。\n" +
            "· 低频管家：低音保护（次低频清理 + 峰值保护）、低音增强（经典 / 动态）、虚拟低音（更适合外放）。\n" +
            "· 空间环绕：经典环绕 / Ambisonic / 7.1 环绕 / 3D 空间音频 / 差分环绕。\n" +
            "· 立体声宽度、声道平衡、输入/输出增益、输出缓冲。\n" +
            "· 输出设备自适应：按设备自动恢复最近一次参数。\n" +
            "· 脚本效果器（SCVM 类 C 栈 VM）：3 槽机架、内置示例与脚本库。\n" +
            "· 诊断与取证：引擎健康、水位欠载、脉冲诊断、配置导出/导入。",
    ),
    ReadmeSection(
        "使用前提",
        "· Android 10（API 29）及以上。\n" +
            "· 需要特权通道（Stellar 授权）建立系统音频回环；未授权时可回退到系统录屏授权（MediaProjection），功能受限。\n" +
            "· 首次启动需同意隐私政策；应用未声明网络权限，全部处理在本机完成。",
    ),
    ReadmeSection(
        "快速上手",
        "1) 在「我的 → 隐私与合规」确认授权状态；\n" +
            "2) 在「音效库」点电源键启动引擎；\n" +
            "3) 打开想要的效果器并调整参数；\n" +
            "4) 播放任意音乐，音效实时生效。",
    ),
    ReadmeSection(
        "提示",
        "· 引擎建链后约 1~3 秒开始生效。\n" +
            "· 切换输出设备（耳机 / 扬声器 / 蓝牙）会自动恢复该设备上次参数。\n" +
            "· 虚拟低音更适合外放，耳机模式默认关闭。\n" +
            "· 输出缓冲由设备能力决定：设备固定缓冲时滑块会禁用并显示实际值。",
    ),
    ReadmeSection(
        "许可与源码",
        "本应用以 GPL-3.0-only 分发（Stellar 相关代码为 MPL-2.0）。" +
            "源码、发行说明与许可全文见仓库 README / LICENSE。",
    ),
)

/** English README (in-app condensed version of README.md). */
val README_SECTIONS_EN: List<ReadmeSection> = listOf(
    ReadmeSection(
        "What is Sonicraft",
        "A bypass-style DSP audio engine on Android: it captures the audio stream currently " +
            "playing on the device (any player), processes it in real time on its own DSP graph, " +
            "then sends it back to the current output device. Not a music player; no intrusion into source apps.",
    ),
    ReadmeSection(
        "Features",
        "· Parametric EQ (PEQ): 1–31 bands, log frequency axis, draggable nodes, PK/LSC/HSC types; live computed response curve.\n" +
            "· AutoEq headphone correction: import ParametricEQ / FixedBandEQ / GraphicEQ / result CSV, curve preview and local library.\n" +
            "· Convolution reverb + algorithmic reverb (FDN): partitioned convolution, custom impulse responses (impulse library) and built-in presets; stackable.\n" +
            "· Multiband limiter / single-band compressor / limiter: three-band limiting with true-peak protection, parallel mix, lookahead, 2× oversampling, sidechain HP.\n" +
            "· Bass Manager: Bass Protection (subsonic cleanup + peak protection), Bass Boost (Classic / Dynamic), Virtual Bass (works best on speakers).\n" +
            "· Spatial surround: Classic Surround / Ambisonic / 7.1 Surround / 3D Spatial Audio / Difference Surround.\n" +
            "· Stereo width, channel balance, input/output gain, output buffer.\n" +
            "· Output device adaptation: restores the last settings for each device automatically.\n" +
            "· Script effect (SCVM, a C-like stack VM): 3-slot rack, built-in examples and script library.\n" +
            "· Diagnostics: engine health, watermark underruns, impulse diagnostics, config export/import.",
    ),
    ReadmeSection(
        "Requirements",
        "· Android 10 (API 29) or later.\n" +
            "· A privileged channel (Stellar authorization) is needed for system audio loopback; " +
            "without it the app can fall back to a MediaProjection screen-capture consent (limited features).\n" +
            "· Privacy policy consent is required on first launch; the app declares no network permission — everything runs on-device.",
    ),
    ReadmeSection(
        "Quick start",
        "1) Check authorization under Mine → Privacy & Compliance;\n" +
            "2) Tap the power button in Effects to start the engine;\n" +
            "3) Enable the effects you want and adjust their parameters;\n" +
            "4) Play any music — effects apply in real time.",
    ),
    ReadmeSection(
        "Tips",
        "· Effects start working about 1–3 seconds after the chain is built.\n" +
            "· Switching output devices (headphones / speaker / Bluetooth) restores that device's previous settings.\n" +
            "· Virtual Bass is meant for speakers and is off by default in headphone mode.\n" +
            "· Output buffer depends on device capability: when fixed by the device, the slider is disabled and shows the actual value.",
    ),
    ReadmeSection(
        "License & source",
        "This app is distributed under GPL-3.0-only (Stellar-related code is MPL-2.0). " +
            "Source code, release notes and full license texts are in the repository README / LICENSE.",
    ),
)
