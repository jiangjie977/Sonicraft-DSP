# NX733J 音频信号路径与 DTS 处理位置（实测记录）

> 目的：把「捕获点在哪里、DTS 在哪一层、我们的输出是否经过 DTS」讲清楚，
> 避免再次用错误前提解释「接管后声音变小」。
>
> 实测日期：2026-11-24 ｜ 设备：NX733J / NebulaAIOS2.0.14MR2 / Android 16

## 一、结论先行

| 问题 | 答案 | 依据 |
|---|---|---|
| Loopback 捕获点在 DTS 之前还是之后？ | **之前**（架构决定） | `AudioOut_AD` 是 AudioFlinger 独立输出线程，dev=`0x8000 REMOTE_SUBMIX` |
| 我们的输出是否经过 DTS？ | **是**（扬声器路由） | `AAUDIO_USAGE_MEDIA` + `CONTENT_TYPE_MUSIC`（`native_audio_engine.cpp:259`），且 `customer.cfg: disable_route_int_speaker=false` |
| 接管后「声音变小」是 DTS 响度丢失吗？ | **不成立**（旧结论已推翻） | 输出侧 DTS 仍在，捕获点差异不能推成因果 |

## 二、信号路径

```
App AudioTrack
      │
      ▼
AudioFlinger mixer ─┬─→ AudioOut_15 / 1D / 25 / 2D / 55  (SPEAKER 0x2)
      │             │        │
      │             │        ▼
      │             │      HAL → [DTS 处理] → 扬声器 / 蓝牙
      │             │
      │             └─→ AudioOut_AD  (REMOTE_SUBMIX 0x8000)   ← 捕获点
      │                      │
      │                      ▼
      │              Loopback 副本 → 我们的 DSP 链
      │
我们自己的输出（DSP 处理后）：
  AAudio (USAGE_MEDIA / CONTENT_TYPE_MUSIC) → SPEAKER → HAL → [DTS 处理] → 扬声器
```

**关键**：捕获点在 mixer 出口（DTS 之前），但**输出侧仍会经过 DTS**。

## 三、证据

### 3.1 输出线程与设备（`dumpsys media.audio_flinger`）

```
Output thread ... name AudioOut_15 ...  dev=0x2     (AUDIO_DEVICE_OUT_SPEAKER)
Output thread ... name AudioOut_AD ...  dev=0x8000  (AUDIO_DEVICE_OUT_REMOTE_SUBMIX)
Input  thread ... name AudioIn_8E  ...  dev=0x80000100 (AUDIO_DEVICE_IN_REMOTE_SUBMIX)
```

`AudioOut_AD` 是**独立**输出线程，数据来自 AudioFlinger 的混合结果，物理位置在 HAL 之前。

### 3.2 DTS 在 HAL 层

- `Dts Mixer buffer` / `Dts Effect buffer` 由 HAL 打印，**不出现在任何 AudioFlinger 线程段**；
- `dumpsys media.audio_flinger` 里 `0 Effect Chains` —— DTS **不走标准 AudioEffect 框架**；
- `/vendor/etc/dts/` 下的 74 个 preset（各 11552 字节）是**纯二进制**，无可读参数名；
- `com.dts.dtsxultra` 无 launcher Activity（纯系统服务）。

### 3.3 我们的输出属性

```cpp
// core/dsp/src/main/cpp/sonicraft/engine/native_audio_engine.cpp:259
AAudioStreamBuilder_setUsage(builder, AAUDIO_USAGE_MEDIA);
AAudioStreamBuilder_setContentType(builder, AAUDIO_CONTENT_TYPE_MUSIC);
```

标准媒体路径，与普通音乐播放器一致 → 会走厂商的媒体音效处理链。

### 3.4 `/vendor/etc/dts/customer.cfg` 的真实含义

```ini
disable_route_line_out=false
disable_route_bluetooth=true        # 蓝牙不经 DTS
disable_route_int_speaker=false     # 内部扬声器经 DTS（关键）
disable_route_usb=false
disable_route_submix=true           # DTS 不回灌处理结果到 submix
disable_treble_level=true
disable_bass_level=true
disable_dialog_level=true
enable_offload_support=true
per_mode_geq=true
```

`disable_route_submix=true` 只说明 **DTS 不会把处理结果再送一份给 REMOTE_SUBMIX**，
它**不涉及**「我们的输出是否被 DTS 处理」。

## 四、被推翻的旧结论（更正记录）

> ~~「`customer.cfg` 里 `disable_route_submix=true`，所以我们接管后 DTS 的响度预增益不生效，
> 主观上声音变小。」~~

**为什么错**：

1. 捕获点确实在 DTS 之前——这是 **AudioFlinger 架构**决定的，与那行配置无关；
2. 我们的输出走 `USAGE_MEDIA` + 内部扬声器，`disable_route_int_speaker=false`，
   **输出侧 DTS 仍然生效**；
3. 「捕获到的副本没经过 DTS」与「输出丢了 DTS 处理」是两件事，不能推成因果。

## 五、「接管后声音变小」仍未定位

三种待验可能（均无证据）：

| 代号 | 假设 | 验证方式 |
|---|---|---|
| **A** | DTS 对「新出现的 AudioTrack」处理不同（原流被 mute、我们新开一条流，状态机重新初始化） | 闭源不可静态验证，只能实测 |
| **B** | 感知差异（DTS 的 bass boost / 虚拟环绕让原声更「厚」，我们的链中性） | RMS 实测差异 <1 dB 即为此类 |
| **C** | 接管前后播放器音量被系统音量策略改动 | 记录接管前后 `dumpsys audio` 的 stream volume |

## 六、排查方法（照做即可）

**第一步：RMS 实测**（决定要不要继续查）

```
固定媒体音量（不要动音量键）
① 关 App，播同一段 20s → 录 A
② 开 App 接管，播同一段 20s → 录 B
③ 比 RMS：A − B
```

- 差 **< 1 dB** → 属 B（感知差异），不是缺陷，**不要**去改 DSP 输出增益；
- 差 **> 3 dB** → 真实电平损失，继续查 A。

**第二步：确认系统音效没有被关**（仅适用于「开不开 App 都一样小」）

```bash
adb shell settings get system sound_effects_enabled     # 应为 1
adb shell pm list packages -d | grep -iE 'dts|audio'     # 不应有 dtsxultra
```

## 七、别再做的事

- ❌ 用 `disable_route_submix=true` 解释「接管后变小」；
- ❌ 不做实测就直接调 DSP 输出增益"补响度"；
- ❌ 把 `LoudnessEnhancer`（系统 effect）当解决方案——它在限幅器之后，会绕开防削波安全网。
