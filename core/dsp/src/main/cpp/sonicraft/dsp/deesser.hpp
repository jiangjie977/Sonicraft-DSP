/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */
#pragma once

#include <algorithm>
#include <cmath>
#include <string_view>

#include "sonicraft/dsp/biquad.hpp"
#include "sonicraft/dsp/dsp_node.hpp"

namespace sonicraft::dsp {

/**
 * 齿音控制（De-esser）：动态峰值衰减（dynamic peaking cut），专门压 4~12 kHz 的「齿音」。
 *
 * 结构：
 *   bp = BandPass(x, freq, Q=1.4)（中心频率处增益 1、相位 0）
 *   det = max(|bpL|, |bpR|) → 包络（attack/release）→ dB → 过阈值按 ratio 算衰减量
 *   g = 10^(-gr_db/20)（≤1）
 *   out = x + (g - 1) * bp
 *
 * 为什么不是「x - 带通」的硬切分：因果滤波器有相位，`x - 带通` 在分频处会相消出梳状；
 * 而 `x + (g-1)*bp` 数学上就是一个峰值 EQ（fc 处增益 g、两侧回到 0 dB），
 * 且 g=1 时两项相加逐位等于 x（(g-1)=0），天然透明、无梳状。
 * 包络 / 增益在逐样本平滑，两声道检测取大（stereo-linked），声像不漂移。
 *
 * 参数（node 内自洽）：
 *   param 0 = freq_hz       齿音带中心（3000~12000 Hz，默认 6500）
 *   param 1 = threshold_db  起控阈值（-60~0 dBFS，默认 -24）
 *   param 2 = ratio         压缩比（1~12，默认 4；1 = 不做任何事）
 *   param 3 = attack_ms     起控时间（0.1~10 ms，默认 1）
 *   param 4 = release_ms    释放时间（10~500 ms，默认 80）
 *   param 5 = mix           干湿比（0~1，默认 1；0 = 逐位透传）
 *
 * 透明性：mix=0 或 ratio=1 时输出与输入逐位相等（探针覆盖）。
 */
class DeEsserNode : public DspNode {
 public:
  static constexpr int kParamFreqHz = 0;
  static constexpr int kParamThresholdDb = 1;
  static constexpr int kParamRatio = 2;
  static constexpr int kParamAttackMs = 3;
  static constexpr int kParamReleaseMs = 4;
  static constexpr int kParamMix = 5;
  static constexpr int kParamCount = 6;
  static constexpr float kDefault[kParamCount] = {
      6500.0f, -24.0f, 4.0f, 1.0f, 80.0f, 1.0f,
  };
  static constexpr float kBandQ = 1.4f;

  std::string_view id() const override { return "deesser"; }

  /** 外部在 AddNode 前设置声道数（与 StereoWidthNode 同一约定） */
  void set_channel_count(int channels) {
    channels_ = channels < 1 ? 1 : (channels > 2 ? 2 : channels);
  }

  void Prepare(int sample_rate, int /*max_frames*/) override {
    sample_rate_ = sample_rate > 0 ? sample_rate : 48000;
    tgt_freq_ = kDefault[kParamFreqHz];
    tgt_thresh_ = kDefault[kParamThresholdDb];
    tgt_ratio_ = kDefault[kParamRatio];
    tgt_attack_ = kDefault[kParamAttackMs];
    tgt_release_ = kDefault[kParamReleaseMs];
    tgt_mix_ = kDefault[kParamMix];
    cur_thresh_ = tgt_thresh_;
    cur_ratio_ = tgt_ratio_;
    cur_mix_ = tgt_mix_;
    ConfigureBandPass();
    CommitFilters();
    Reset();
  }

  void Reset() override {
    for (auto& f : bpf_) f.ResetState();
    env_ = 0.0f;
    gain_ = 1.0f;
  }

  void Process(float* const* channels, int frames) override {
    if (bypass_ || frames <= 0) return;
    if (channels == nullptr || channels[0] == nullptr) return;

    const float block_t = static_cast<float>(frames) / static_cast<float>(sample_rate_);
    // 参数块级平滑（30 ms）：阈值/压缩比/干湿比
    Approach(cur_thresh_, tgt_thresh_, block_t);
    Approach(cur_ratio_, tgt_ratio_, block_t);
    Approach(cur_mix_, tgt_mix_, block_t);

    // 干湿比 0：完全透传（逐位相等）
    if (cur_mix_ <= 1.0e-6f && tgt_mix_ <= 1.0e-6f) return;

    if (std::fabs(configured_freq_ - tgt_freq_) > 0.01f) ConfigureBandPass();
    bpf_[0].BeginBlockRamp(frames);
    bpf_[1].BeginBlockRamp(frames);

    const float att_coef =
        std::exp(-1.0f / (std::max(0.05f, tgt_attack_) * 0.001f * static_cast<float>(sample_rate_)));
    const float rel_coef =
        std::exp(-1.0f / (std::max(1.0f, tgt_release_) * 0.001f * static_cast<float>(sample_rate_)));
    // 增益平滑（3 ms 一阶）：防止增益值阶跃造成咔声
    const float gain_coef =
        1.0f - std::exp(-1.0f / (0.003f * static_cast<float>(sample_rate_)));

    const bool stereo = channels_ >= 2 && channels[1] != nullptr;
    float* l = channels[0];
    float* r = stereo ? channels[1] : nullptr;
    const float ratio_eff = std::max(1.0f, cur_ratio_);

    for (int i = 0; i < frames; ++i) {
      const float xl = l[i];
      const float xr = stereo ? r[i] : 0.0f;

      const float bpl = bpf_[0].Process(xl);
      bpf_[0].StepCoeffs();
      float bpr = 0.0f;
      if (stereo) {
        bpr = bpf_[1].Process(xr);
        bpf_[1].StepCoeffs();
      }

      const float det = stereo ? std::max(std::fabs(bpl), std::fabs(bpr)) : std::fabs(bpl);
      const float coef = (det > env_) ? att_coef : rel_coef;
      env_ = coef * env_ + (1.0f - coef) * det;

      const float env_db = 20.0f * std::log10(std::max(env_, 1.0e-7f));
      const float over = std::max(0.0f, env_db - cur_thresh_);
      const float gr_db = over * (1.0f - 1.0f / ratio_eff);
      const float target_gain = std::pow(10.0f, -gr_db / 20.0f);
      gain_ += (target_gain - gain_) * gain_coef;

      // 峰值衰减：g=1 时 (g-1)=0 → 逐位透传；mix 控制衰减深度
      const float g_minus_1 = (gain_ - 1.0f) * cur_mix_;
      l[i] = xl + g_minus_1 * bpl;
      if (stereo) r[i] = xr + g_minus_1 * bpr;
    }
    bpf_[0].SnapCoeffs();
    bpf_[1].SnapCoeffs();
  }

  void SetBypass(bool bypass) override { bypass_ = bypass; }
  bool Bypassed() const override { return bypass_; }

  void SetParam(int param_id, float value) override {
    switch (param_id) {
      case kParamFreqHz:
        tgt_freq_ = Clamp(value, 3000.0f, 12000.0f);
        break;
      case kParamThresholdDb:
        tgt_thresh_ = Clamp(value, -60.0f, 0.0f);
        break;
      case kParamRatio:
        tgt_ratio_ = Clamp(value, 1.0f, 12.0f);
        break;
      case kParamAttackMs:
        tgt_attack_ = Clamp(value, 0.1f, 10.0f);
        break;
      case kParamReleaseMs:
        tgt_release_ = Clamp(value, 10.0f, 500.0f);
        break;
      case kParamMix:
        tgt_mix_ = Clamp(value, 0.0f, 1.0f);
        break;
      default:
        break;
    }
  }

 private:
  static float Clamp(float v, float lo, float hi) {
    if (!(v == v)) return lo;   // NaN 兜底
    return v < lo ? lo : (v > hi ? hi : v);
  }

  void Approach(float& cur, float tgt, float block_t) {
    const float a = 1.0f - std::exp(-block_t / 0.03f);
    cur += (tgt - cur) * a;
    if (std::fabs(tgt - cur) < 1.0e-5f) cur = tgt;
  }

  void ConfigureBandPass() {
    bpf_[0].ConfigureBandPass(tgt_freq_, sample_rate_, kBandQ);
    bpf_[1].ConfigureBandPass(tgt_freq_, sample_rate_, kBandQ);
    configured_freq_ = tgt_freq_;
  }

  void CommitFilters() {
    bpf_[0].CommitTarget();
    bpf_[1].CommitTarget();
  }

  int sample_rate_ = 48000;
  int channels_ = 2;
  bool bypass_ = true;

  float tgt_freq_ = 6500.0f;
  float tgt_thresh_ = -24.0f;
  float tgt_ratio_ = 4.0f;
  float tgt_attack_ = 1.0f;
  float tgt_release_ = 80.0f;
  float tgt_mix_ = 1.0f;

  float cur_thresh_ = -24.0f;
  float cur_ratio_ = 4.0f;
  float cur_mix_ = 1.0f;

  float configured_freq_ = -1.0f;
  Biquad bpf_[2];
  float env_ = 0.0f;
  float gain_ = 1.0f;
};

}  // namespace sonicraft::dsp
