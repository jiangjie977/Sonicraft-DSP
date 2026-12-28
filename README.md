# Sonicraft

**语言 / Language:** [简体中文](#zh) ｜ [English](#en)

<a id="zh"></a>

## 简体中文

> Android 上的**旁路式 DSP 音效引擎**：把系统正在播放的音频接进自己的处理链，加完音效再送回输出设备。

Sonicraft 不是音乐播放器。它抓取本机正在播放的音频流（任何播放器），在自有 DSP 图上做实时处理，再输出到当前音频设备——因此对音源 App 无侵入，也不需要它们支持音效接口。

---

### 功能

| 模块 | 说明 |
|---|---|
| **卷积混响** | 分区卷积（非均匀分区 UPC），支持自定义脉冲响应；内置多种空间预设与 FDN 算法混响 |
| **参数均衡器（PEQ）** | 1~31 段可调、对数频率轴、节点拖拽、段类型（PK/LSC/HSC）；实际频响曲线实时精算 |
| **AutoEq 耳机校正** | **独立的校正模块**（不改写你的 EQ）：支持 `ParametricEQ` / `FixedBandEQ` / `GraphicEQ` / 结果 CSV 四种导出；导入前曲线预览；耳机曲线库可装载/多选删除 |
| **多段限幅 / 压缩** | 多段动态处理、单段压缩器（并联混合 / 前瞻 / 2× 过采样 / 侧链高通）与真峰值限幅，防止削波 |
| **低频管家** | 四个可独立开关、也可叠加的低频方案：**低音保护**（次低频清理 + 峰值保护）、**低音增强**（经典低通增益 / 动态自适应双模式）、**低切（扬声器）**（切除 0~300 Hz 低频，三旋钮：切割频率 / 斜率 / 最大深度；仅扬声器模式推荐，切到耳机时自动关闭并弹风险确认）、**虚拟低音**（把小型扬声器放不出的低频翻译成可放出的谐波；耳机输出时默认关闭，手动开启会给出风险提示） |
| **空间环绕** | 经典矩阵环绕 / Ambisonic（HOA / VBAP / **虚拟5.1**，三旋钮：环绕强度/声场宽度/中置聚焦）/ 7.1 环绕、3D 空间音频、差分环绕，以及**耳机环绕**（5 档 HRIR 卷积，声像偏移 ±1 ms、高频亮度 ±6 dB；三大环绕引擎三选一互斥，3D/差分独立可叠，全部受空间环绕总闸控制；虚拟5.1 由独立节点处理，不使用公共接口；详情页跟随生效解码器显示 3D 上混方位锚点卡，含方位/相关性/前置主导与 4 层高度参考） |
| **立体声宽度 / 平衡 / 增益** | 全链路 float32 |
| **输出设备自适应** | 换耳机/扬声器时自动恢复该设备最近一次的参数；也支持按设备固定配置 |
| **外观与背景** | 深/浅各 6 套内置淡纹理（纸纹/布纹/布匹条纹/云纹/星点/斜纹）+ 自定义照片（手势平移/缩放裁剪）；背景暗化/模糊/玻璃通透度可调；全局毛玻璃卡片 + 玻璃样式可选（毛玻璃 / 液态玻璃，液态玻璃含折射与色散）；Android 12+ 实时背景模糊，低版本自动降级 |
| **诊断工具** | 端到端音频 dump、频响/失真取证、前台服务状态可视化 |

### 版本

当前 **v0.8.0**（`versionCode 22`）。逐版变更与升级说明见 [`RELEASE_NOTES.md`](RELEASE_NOTES.md)。

### 系统要求

- Android 10（API 29）及以上
- **需要特权通道**：本项目的音频捕获依赖系统级音频策略能力，需通过
  [Stellar](https://github.com/roro2239/Stellar)（Shizuku 的定制分支）以 ADB / Root 方式授权
- 未授权时可退化为 MediaProjection 录制方案（需一次系统录屏授权），功能受限

### 机型支持

本项目开发与调试在真机 **nubia Z70 Ultra** 上完成，**其他机型未进行过验证测试**。

音效接管依赖系统级音频路由（`AudioPolicy` / `AudioMix` / 隐藏 API），各厂商 ROM 的策略差异较大，
因此不保证在其他机型上可用。如在某些机型上无法使用，开发者可下载源码自行进行适配。

### 构建

```bash
# 环境：JDK 21、Android SDK（compileSdk 36 / minSdk 29）、NDK 27.0.12077973、
#       CMake 3.22.1、AGP 8.13.2、Kotlin 2.2.0
./gradlew :app:assembleDebug
```

Windows 下使用 `gradlew.bat`。

产物：`app/build/outputs/apk/debug/app-debug.apk`

**DSP 单元验证**（宿主机自检，不依赖 Android 真机）：

```powershell
.\tools\host-harness\build_host.bat
```

预期输出 `host-harness: ALL PASS`。该脚本按 Windows + Visual Studio 2022 BuildTools +
CMake/Ninja 编写，头部写有开发机的工具链路径；在其它机器上请先按本机环境调整脚本头部再运行。

### 结构

```
app/                 Android UI（Jetpack Compose）、服务、ViewModel
core/audio/          音频格式与引擎接口
core/engine/         引擎状态机与 AAudio 绑定
core/dsp/            native DSP（C++）：FFT、分区卷积、EQ、动态、低频、混响
core/common/         公共工具与诊断目录
integration/stellar/ 特权通道（Stellar UserService 接入）
tools/               主机侧 DSP 自检与取证工具
docs/                设计文档、用户手册、架构决策记录
```

### 隐私

- **仅更新时联网**：`INTERNET` 仅用于检查更新/下载更新包（公开 Gitee/GitHub 更新清单与 APK），不在线上传任何数据；`REQUEST_INSTALL_PACKAGES` 仅用于下载完成后调起系统安装器，安装由用户确认
- 不含统计、广告、推送等第三方 SDK
- 捕获的音频仅在本机内存与 DSP 中处理，不落盘、不外传（主动抓样除外，存于应用私有目录）
- 详见 [隐私政策](PRIVACY_POLICY.md)

### 许可

**混合许可**：

- 项目主体：**GPL-3.0-only**（`LICENSE`）
- `integration/stellar/` 下的 Stellar 代码：**MPL-2.0**（`licenses/MPL-2.0.txt`）

**源码仓库**：<https://github.com/jiangjie977/Sonicraft-DSP>（GPL-3.0 第 3 条要求的源码获取入口）

第三方组件归属与义务说明见 [`THIRD-PARTY-NOTICES.md`](THIRD-PARTY-NOTICES.md)。

### 致谢

本项目在 DSP 算法上**派生自上游 GPL-3.0 开源项目（Copyright (C) 2026 qumolangmo）**，在此致谢：

- **低音增强（BassEffect）**：低频质感的多段增益 / 动态 / 次谐波结构
- **虚拟低音**：把小型扬声器放不出的低频翻译为可放出的谐波（默认参数与原式对齐）

界面交互（PEQ 数字精确输入、UI 自适应缩放、设置页层级等）参照本人维护的 早期定制版 studio_rack 定制分支，不属于对原作者代码的复制。

早期定制版 的完整许可见其上游发布页；本项目沿用 GPL-3.0 分发，相关义务已在 [`THIRD-PARTY-NOTICES.md`](THIRD-PARTY-NOTICES.md) 第三节声明。

### 免责声明

本项目为个人音频处理工具，按「现状」提供，不保证音质效果与设备兼容性。
请遵守当地法律法规，不要将其用于侵犯他人隐私或著作权的内容获取。

---

<a id="en"></a>

## English

> **Bypass-style DSP audio engine on Android**: captures the audio currently playing on the system, runs it through its own processing chain, and sends the processed sound back to the output device.

Sonicraft is not a music player. It captures the audio stream playing on the device (from any player), processes it in real time on its own DSP graph, and outputs it to the current audio device — so it does not intrude into source apps and does not require them to support any effect API.

---

### Features

| Module | Description |
|---|---|
| **Convolution reverb** | Partitioned convolution (non-uniform partitioned UPC); supports custom impulse responses; built-in room presets and FDN algorithmic reverb |
| **Parametric EQ (PEQ)** | 1–31 bands, logarithmic frequency axis, draggable nodes, band types (PK/LSC/HSC); live-computed response curve |
| **AutoEq headphone correction** | **Separate correction module** (does not overwrite your EQ): supports `ParametricEQ` / `FixedBandEQ` / `GraphicEQ` / result CSV exports; curve preview before import; headphone curve library with load / multi-select delete |
| **Multiband limiter / compression** | Multiband dynamics, single-band compressor (parallel mix / lookahead / 2× oversampling / sidechain high-pass) and true-peak limiting to prevent clipping |
| **Bass Manager** | Three independent, stackable bass options: **Bass Protection** (subsonic cleanup + peak protection), **Bass Boost** (classic low-pass gain / dynamic adaptive dual mode), **Virtual Bass** (translates bass that small speakers cannot reproduce into harmonics they can; off by default for headphone output, manual enabling shows a risk warning) |
| **Stereo width / balance / gain** | Full-chain float32 |
| **Output device adaptation** | Restores the last-used settings for a device when switching headphones/speakers; also supports per-device fixed configuration |
| **Appearance & background** | 6 subtle built-in textures per mode (paper / cloth / woven stripe / cloud / stars / diagonal) + custom photo with pinch-zoom/drag crop; adjustable dim/blur/glass clarity and global frosted-glass cards (live background blur on Android 12+, graceful fallback on older versions) |
| **Diagnostics** | End-to-end audio dump, frequency response / distortion capture, foreground service status visualization |

### Version

Current **v0.7.5** (`versionCode 20`). See [`RELEASE_NOTES.md`](RELEASE_NOTES.md) for per-release changes and upgrade notes.

### Requirements

- Android 10 (API 29) or later
- **Privileged channel required**: audio capture here relies on system-level audio policy capabilities and must be authorized through [Stellar](https://github.com/roro2239/Stellar) (a customized Shizuku fork) via ADB / Root
- If not authorized, it can fall back to a MediaProjection recording approach (requires a one-time screen-capture grant) with limited functionality

### Device support

Development and debugging were done on a real **nubia Z70 Ultra**; **no other devices have been tested**.

Audio takeover relies on system-level audio routing (`AudioPolicy` / `AudioMix` / hidden APIs). ROM policies vary widely across vendors, so availability on other devices is not guaranteed. Developers can download the source and adapt it themselves if needed.

### Build

```bash
# Requirements: JDK 21, Android SDK (compileSdk 36 / minSdk 29), NDK 27.0.12077973,
#               CMake 3.22.1, AGP 8.13.2, Kotlin 2.2.0
./gradlew :app:assembleDebug
```

On Windows use `gradlew.bat`.

Output: `app/build/outputs/apk/debug/app-debug.apk`

**DSP unit verification** (host-side self-test, no Android device required):

```powershell
.\tools\host-harness\build_host.bat
```

Expected output: `host-harness: ALL PASS`. The script targets Windows + Visual Studio 2022 BuildTools + CMake/Ninja and contains the dev machine's toolchain paths at the top; on other machines adjust those paths to your environment before running.

### Structure

```
app/                 Android UI (Jetpack Compose), services, ViewModel
core/audio/          audio formats and engine interfaces
core/engine/         engine state machine and AAudio binding
core/dsp/            native DSP (C++): FFT, partitioned convolution, EQ, dynamics, bass, reverb
core/common/         shared utilities and diagnostic directories
integration/stellar/ privileged channel (Stellar UserService integration)
tools/               host-side DSP self-test and forensic tools
docs/                design documents, user manuals, architecture decision records
```

### Privacy

- **No network permission**: the app does not declare `INTERNET` and technically cannot upload any data
- No analytics, ads, push or other third-party SDKs
- Captured audio is processed only in local memory and the DSP; not written to disk, not transmitted (except manual capture samples, stored in the app-private directory)
- See [Privacy Policy](PRIVACY_POLICY.md)

### License

**Mixed licensing**:

- Main project: **GPL-3.0-only** (`LICENSE`)
- Stellar code under `integration/stellar/`: **MPL-2.0** (`licenses/MPL-2.0.txt`)

**Source repository**: <https://github.com/jiangjie977/Sonicraft-DSP> (source availability entry required by GPL-3.0 section 3)

Third-party attributions and obligations: see [`THIRD-PARTY-NOTICES.md`](THIRD-PARTY-NOTICES.md).

### Acknowledgements

For DSP algorithms this project **derives from an upstream GPL-3.0 open-source project (Copyright (C) 2026 qumolangmo)**, with thanks:

- **BassEffect**: multi-band gain / dynamics / subharmonic structure for low-end texture
- **Virtual Bass**: translates low frequencies that small speakers cannot reproduce into reproducible harmonics (default parameters match the original formulas)

UI interactions (PEQ numeric precision input, adaptive UI scaling, settings hierarchy, etc.) refer to the author-maintained 早期定制版 studio_rack custom branch and are not copies of the original author's code.

The full license of 早期定制版 is on its upstream release page; this project continues under GPL-3.0 and the related obligations are declared in section 3 of [`THIRD-PARTY-NOTICES.md`](THIRD-PARTY-NOTICES.md).

### Disclaimer

This project is a personal audio processing tool provided 「as is」, with no guarantee of sound quality or device compatibility.
Please follow local laws and regulations and do not use it to capture content that infringes others' privacy or copyright.
