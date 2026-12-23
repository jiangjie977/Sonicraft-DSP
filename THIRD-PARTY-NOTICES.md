# 第三方组件与许可声明 / Third-Party Components & License Notices

**语言 / Language：** [简体中文](#zh) ｜ [English](#en)

<a id="zh"></a>

# 第三方组件与许可声明

本文件是 Sonicraft 分发时的第三方许可归属声明。**分发 APK 或源码时必须随附本文件。**

## 一、总体许可结构

本项目采用**混合许可**，不是单一许可证：

| 范围 | 许可证 | 文件 |
|---|---|---|
| 项目主体（app / core / 自研 DSP / UI） | **GPL-3.0-only** | `LICENSE`、`licenses/GPL-3.0.txt` |
| `integration/stellar/src/main/java/roro/**` | **MPL-2.0** | `licenses/MPL-2.0.txt` |
| `integration/stellar/src/main/java/com/stellar/**` | **MPL-2.0** | 同上 |
| `integration/stellar/src/main/aidl/com/stellar/**` | **MPL-2.0** | 同上 |
| `ui/glass/backdrop/**`（玻璃渲染层，源码内嵌） | **Apache-2.0** | 各文件头部声明 |

**为什么要分开写**：GPL-3.0 覆盖「更大作品」，但 MPL-2.0 是**文件级** copyleft——MPL 覆盖的文件
必须继续以 MPL-2.0 提供，不能因为被并入 GPL 项目就改称 GPL。两者可以共存（MPL-2.0 与
GPL-3.0 兼容），但声明必须准确，否则属于错误的许可证声明。

## 二、Stellar 特权框架（MPL-2.0）

| 项 | 内容 |
|---|---|
| 名称 | Stellar（Shizuku 的深度定制分支） |
| 上游仓库 | https://github.com/roro2239/Stellar |
| 作者 | roro2239 及贡献者 |
| 许可证 | Mozilla Public License 2.0 |
| 本项目中的位置 | `integration/stellar/src/main/java/roro/**`、`java/com/stellar/**`、`aidl/com/stellar/**` |
| 引入方式 | **源码内嵌（vendored）**，非二进制依赖 |

**义务履行说明（MPL-2.0 §3.2）**：本项目对上述文件若有修改，修改后的文件仍按 MPL-2.0 分发；
由于本项目自身即公开源码分发，源码可得性义务已由仓库本身满足。

**用途**：通过 Stellar 的 `UserService` 机制，在获得用户授权的 ADB/Shell 权限下执行系统级
音频策略操作（建立 LOOP_BACK 音频混音、读取 `dumpsys` 音频快照）。不涉及对 Stellar 上游代码的
再分发以外的商业利用限制。

**本项目对该目录的修改**（MPL-2.0 §3.2 要求可识别修改）：

| 日期 | 文件 | 修改内容 |
|---|---|---|
| 2026-11-08 | `userservice/StellarUserService.kt` | `bindUserService` 的异常捕获由仅 `RemoteException` 扩展为 `SecurityException`（新错误码 `-3`）+ `Exception` 兜底。原实现漏捕获 Binder 权限拒绝（`SecurityException` 是 RuntimeException），未授权时异常逃逸到主线程，导致 Activity 崩溃—重启—再崩溃的循环 |

## 三、上游 GPL-3.0 音频项目（源码派生来源）

本项目对上游 GPL-3.0 音频项目（下称「上游项目」）的使用分两类，版权归属分别说明。

### 3.1 派生自原作者代码（保留版权声明）

| 项 | 内容 |
|---|---|
| 名称 | 上游项目（Flutter + C++ DSP 音频应用） |
| 原始作者 | **Copyright (C) 2026 qumolangmo** |
| 许可证 | **GNU General Public License v3.0**（与本项目同许可证，互相兼容） |
| 引入方式 | **源码派生（移植 + 参数一致）**，非二进制依赖 |

**派生范围**（仅以下两个 DSP 节点，源自原作者上游源码的实现）：

- 低音增强：`core/dsp/.../bass_enhance.hpp`（动态模式与经典模式均派生自上游 `BassEffect` 实现）
- 虚拟低音：`core/dsp/.../virtual_bass.hpp`（默认参数、`Harmonic<3>` 多项式、混合公式与上游一致）

**义务履行说明（GPL-3.0 §5）**：

- 上述两个文件顶部保留 `SPDX-FileCopyrightText: 2026 qumolangmo`，并注明移植来源与本项目修改日期。
- 本项目以 GPL-3.0 分发，与上游许可证兼容；上游源码可得性义务由本仓库满足。

### 3.2 作者本人后续开发的部分（本项目版权）

| 项 | 内容 |
|---|---|
| 范围 | 空间环绕（矩阵环绕 / Ambisonic / Surround71）、HRIR 渲染与数据集接入、采集与接管、UI 与配置栈 |
| 归属 | 由本项目作者独立开发，本项目版权（`SPDX-FileCopyrightText: 2026 jiangjie`） |
| 说明 | 不包含上游项目源码；UI 交互方案由作者在自有分支上迭代，文件头不标注第三方版权 |

### 3.3 实测 HRIR 数据集（第三方数据，仅作卷积核）

| 数据集 | 来源 | 用途 |
|---|---|---|
| MIT KEMAR | sound.media.mit.edu/resources/KEMAR.html | 8 方位 × 557 tap 双耳脉冲响应 |
| KEMAR-Hannover | 公开学术数据集 | 同上 |
| CIPIC | 公开学术数据集（UCDavis CIPIC HRTF Database，subject 021） | 8 方位 × 557 tap（水平）；**8 个上方方向 × 256 tap @48kHz（仰角 35°，用于 4+4 只上方扬声器）** |
| ARI | 公开学术数据集（ARI HRTF Database） | 同上 |
| LISTEN | 公开学术数据集（IRCAM LISTEN） | 同上 |

数据仅以常量数组形式内置为卷积核，未修改数值；数据集本身的使用仍受其原始许可条款约束
（学术研究用途）。若需商用分发，须逐一核对各数据集的最新许可声明。

## 四、构建期依赖与内嵌组件（Apache-2.0）

以下依赖通过 Gradle 引入，随 APK 分发二进制。均为 Apache-2.0，与本项目 GPL-3.0 兼容：

| 组件 | 许可证 |
|---|---|
| AndroidX Core / Activity / Lifecycle | Apache-2.0 |
| Jetpack Compose（UI / Material3 / Icons） | Apache-2.0 |
| Dagger Hilt（含 hilt-navigation-compose） | Apache-2.0 |
| Kotlinx Coroutines | Apache-2.0 |
| Zip4j 2.11.5 | Apache-2.0 |
| backdrop 玻璃渲染层（`ui/glass/backdrop/**`，源码内嵌） | Apache-2.0 |

Apache-2.0 要求保留版权与许可声明。各库的完整声明随其 AAR 内 `META-INF/` 一同打包，
应用内「我的 → 隐私与合规 → 开源许可」入口也提供了查阅路径。

其中 backdrop 玻璃渲染层以源码内嵌方式置于 `ui/glass/backdrop/**`（归属：Kyant0/backdrop，
Apache License 2.0，Copyright 2025 Kyant0），替代原二进制依赖，不是二进制依赖。

## 五、明确不存在的第三方内容

以免审核方反复确认，这里逐项声明：

- **无任何闭源/商业 SDK**：无统计、广告、推送、崩溃上报、社交分享、支付 SDK
- **无内置音频素材**：卷积混响的脉冲响应由算法生成（合成 RIR），不采样自任何录音制品
- **无第三方字体/图标资源**：图标为 Canvas 自绘或 Compose Material Icons（Apache-2.0）
- **native 层无第三方二进制库**：`core/dsp` 仅链接 Android 系统库 `liblog`、`libaaudio`；
  FFT、分区卷积（UPC）、EQ、动态处理、FDN 混响全部为自研实现，无 FFTW / Oboe / FFmpeg。
  （注：低音增强与虚拟低音两个节点派生自上游 GPL-3.0 项目，已在第三节声明；其余 DSP 实现为本项目作者开发）
- **无 GPL 传染性第三方库**：项目自身即为 GPL-3.0，不存在「GPL 库污染闭源项目」问题

## 六、获取源码

本项目以 GPL-3.0 分发，依据 GPL-3.0 第 3 条，获得二进制的用户有权获得对应源代码。

- 源码仓库：https://github.com/jiangjie977/Sonicraft-DSP
- 备用获取方式：通过应用内「我的 → 隐私与合规 → 开源许可」所列联系方式，或在仓库提交 Issue 索取

## 七、变更记录

| 日期 | 变更 |
|---|---|
| 2026-11-08 | 初版：补充 Stellar（MPL-2.0）归属声明、构建期依赖清单、缺失内容声明 |
| 2026-11-12 | 补充 上游项目（GPL-3.0，Copyright (C) 2026 qumolangmo）派生来源声明，修正第五节「全部自研」表述；移植文件补充上游版权行；版本升至 0.2.2 |
| 2026-12-22 | 改为中/英双语；补充内嵌 backdrop 玻璃渲染层（Apache-2.0，Copyright 2025 Kyant0）归属声明 |

---

<a id="en"></a>

# Third-Party Components & License Notices

This file is Sonicraft's third-party license attribution notice. **It must be included when distributing the APK or source code.**

## 1. Overall License Structure

This project uses a **mixed license**, not a single license:

| Scope | License | File |
|---|---|---|
| Main project (app / core / own DSP / UI) | **GPL-3.0-only** | `LICENSE`, `licenses/GPL-3.0.txt` |
| `integration/stellar/src/main/java/roro/**` | **MPL-2.0** | `licenses/MPL-2.0.txt` |
| `integration/stellar/src/main/java/com/stellar/**` | **MPL-2.0** | Same as above |
| `integration/stellar/src/main/aidl/com/stellar/**` | **MPL-2.0** | Same as above |
| `ui/glass/backdrop/**` (glass rendering layer, embedded source) | **Apache-2.0** | Per-file headers |

**Why list them separately**: GPL-3.0 covers the "larger work", while MPL-2.0 is **file-level** copyleft — files covered by MPL must continue to be provided under MPL-2.0 and cannot be relabeled GPL just because they are incorporated into a GPL project. Both can coexist (MPL-2.0 is compatible with GPL-3.0), but the declaration must be accurate; otherwise it is an incorrect license statement.

## 2. Stellar Privileged Framework (MPL-2.0)

| Item | Details |
|---|---|
| Name | Stellar (a deeply customized fork of Shizuku) |
| Upstream repository | https://github.com/roro2239/Stellar |
| Authors | roro2239 and contributors |
| License | Mozilla Public License 2.0 |
| Location in this project | `integration/stellar/src/main/java/roro/**`, `java/com/stellar/**`, `aidl/com/stellar/**` |
| How it is included | **Vendored source**, not a binary dependency |

**How obligations are met (MPL-2.0 §3.2)**: If this project modifies the files above, the modified files continue to be distributed under MPL-2.0; because this project itself is distributed as public source, the source availability obligation is satisfied by the repository itself.

**Purpose**: Through Stellar's `UserService` mechanism, the app performs system-level audio policy operations (creating a LOOP_BACK audio mix, reading `dumpsys` audio snapshots) with ADB/shell privileges granted by the user. This does not involve commercial-use restrictions beyond redistribution of the upstream Stellar code.

**Modifications by this project to that directory** (identifiable modifications required by MPL-2.0 §3.2):

| Date | File | Change |
|---|---|---|
| 2026-11-08 | `userservice/StellarUserService.kt` | `bindUserService` exception handling was extended from only `RemoteException` to also catch `SecurityException` (new error code `-3`) plus an `Exception` fallback. The original implementation failed to catch Binder permission denials (`SecurityException` is a RuntimeException); when unauthorized the exception escaped to the main thread, causing an Activity crash → restart → crash loop |

## 3. Upstream GPL-3.0 Audio Project (Source Derivative Origin)

This project's use of the upstream GPL-3.0 audio project (the "upstream project") falls into two categories, with copyright ownership stated separately.

### 3.1 Derived from the Original Author's Code (copyright notice retained)

| Item | Details |
|---|---|
| Name | Upstream project (Flutter + C++ DSP audio app) |
| Original author | **Copyright (C) 2026 qumolangmo** |
| License | **GNU General Public License v3.0** (same license as this project, mutually compatible) |
| How it is included | **Source derivative (ported + parameters matched)**, not a binary dependency |

**Scope of derivation** (only the two DSP nodes below, based on the upstream source implementation):

- Bass enhancement: `core/dsp/.../bass_enhance.hpp` (both dynamic and classic modes are derived from the upstream `BassEffect` implementation)
- Virtual bass: `core/dsp/.../virtual_bass.hpp` (default parameters, `Harmonic<3>` polynomial, and mix formula match upstream item by item)

**How obligations are met (GPL-3.0 §5)**:

- The two files above retain `SPDX-FileCopyrightText: 2026 qumolangmo` at the top and note the porting origin and date of modification by this project.
- This project is distributed under GPL-3.0, compatible with the upstream license; the upstream source availability obligation is satisfied by this repository.

### 3.2 Subsequent Development by This Project's Author (project copyright)

| Item | Details |
|---|---|
| Scope | Spatial surround (matrix surround / Ambisonic / Surround71), HRIR rendering and dataset integration, capture and takeover, UI and configuration stack |
| Ownership | Independently developed by this project's author; copyright of this project (`SPDX-FileCopyrightText: 2026 jiangjie`) |
| Notes | Contains no upstream project source; the UI interaction design was iterated by the author on their own branch, and file headers carry no third-party copyright |

### 3.3 Measured HRIR Datasets (third-party data used only as convolution kernels)

| Dataset | Source | Usage |
|---|---|---|
| MIT KEMAR | sound.media.mit.edu/resources/KEMAR.html | 8 directions × 557-tap binaural impulse responses |
| KEMAR-Hannover | Public academic dataset | Same as above |
| CIPIC | Public academic dataset (UCDavis CIPIC HRTF Database, subject 021) | 8 directions × 557 taps (horizontal); **8 elevated directions × 256 taps @48kHz (35° elevation, for 4+4 height speakers)** |
| ARI | Public academic dataset (ARI HRTF Database) | Same as above |
| LISTEN | Public academic dataset (IRCAM LISTEN) | Same as above |

The data is embedded only as constant arrays for convolution kernels, with values unmodified; use of the datasets themselves remains subject to their original license terms (academic research use). For commercial distribution, the latest license statement of each dataset must be checked individually.

## 4. Build-time Dependencies and Embedded Components (Apache-2.0)

The following dependencies are introduced through Gradle and ship as binaries with the APK. All are Apache-2.0 and compatible with this project's GPL-3.0:

| Component | License |
|---|---|
| AndroidX Core / Activity / Lifecycle | Apache-2.0 |
| Jetpack Compose (UI / Material3 / Icons) | Apache-2.0 |
| Dagger Hilt (including hilt-navigation-compose) | Apache-2.0 |
| Kotlinx Coroutines | Apache-2.0 |
| Zip4j 2.11.5 | Apache-2.0 |
| backdrop glass rendering layer (`ui/glass/backdrop/**`, embedded source) | Apache-2.0 |

Apache-2.0 requires retaining copyright and license notices. Full notices for each library ship with its AAR under `META-INF/`; the in-app "Mine → Privacy & Compliance → Open-source licenses" entry also provides a way to view them.

The backdrop glass rendering layer is embedded as source under `ui/glass/backdrop/**` (attribution: Kyant0/backdrop, Apache License 2.0, Copyright 2025 Kyant0), replacing the former binary dependency; it is not a binary dependency.

## 5. Third-Party Content Explicitly Not Present

To save reviewers from repeated checks, we state each item explicitly:

- **No closed-source/commercial SDKs**: no analytics, ads, push, crash reporting, social sharing or payment SDK
- **No built-in audio assets**: impulse responses for convolution reverb are generated algorithmically (synthetic RIR), not sampled from any recording
- **No third-party font/icon assets**: icons are drawn with Canvas or use Compose Material Icons (Apache-2.0)
- **No third-party binary libraries in the native layer**: `core/dsp` links only the Android system libraries `liblog` and `libaaudio`; FFT, partitioned convolution (UPC), EQ, dynamics and FDN reverb are all implemented in-house, with no FFTW / Oboe / FFmpeg. (Note: the bass enhancement and virtual bass nodes are derived from the upstream GPL-3.0 project, as declared in Section 3; the remaining DSP implementations were developed by this project's author)
- **No GPL-contagious third-party libraries**: this project itself is GPL-3.0, so there is no "GPL library polluting a closed-source project" issue

## 6. Obtaining Source Code

This project is distributed under GPL-3.0. Under GPL-3.0 Section 3, users who receive the binary have the right to obtain the corresponding source code.

- Source repository: https://github.com/jiangjie977/Sonicraft-DSP
- Alternative: use the contact listed in the app under "Mine → Privacy & Compliance → Open-source licenses", or open an issue in the repository to request it

## 7. Change History

| Date | Change |
|---|---|
| 2026-11-08 | Initial version: added Stellar (MPL-2.0) attribution, build-time dependency list, and absent-content declarations |
| 2026-11-12 | Added the upstream project (GPL-3.0, Copyright (C) 2026 qumolangmo) derivative origin declaration, corrected the "all in-house" wording in Section 5; added upstream copyright lines to ported files; version raised to 0.2.2 |
| 2026-12-22 | Bilingual Chinese/English version; added attribution for the embedded backdrop glass rendering layer (Apache-2.0, Copyright 2025 Kyant0) |
