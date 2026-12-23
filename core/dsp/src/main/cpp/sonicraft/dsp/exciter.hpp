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
 * 清晰度激励（Harmonic Exciter）：用高频带的谐波给声音加「清晰度 / 空气感」。
 *
 * 结构（每声道）：
 *   x ──HPF(4 阶 @ freq)──▶ h ──tanh(g·h)──▶ LP(ceil)──▶ shaped
 *   out = x + mix · drive · shaped
 *
 * - HPF 只取高频带（默认 2800 Hz，覆盖人声齿音/气息与乐器泛音）；
 * - tanh 软饱和把正弦揉出奇次谐波（3f/5f/…），再叠回原信号 → 听感「更透亮、细节更多」；
 * - LP（默认 16 kHz）压住多余的超高频，避免过亮刺耳；
 * - drive=0 或 mix=0 时输出与输入逐位相等（透明性探针覆盖）。
 *
 * 参数：
 *   param 0 = freq_hz    激励起点频率（1200~9000 Hz，默认 2800）
 *   param 1 = drive      激励强度/饱和量（0~1，默认 0.35；0 = 不做任何事）
 *   param 2 = mix        加入量（0~1，默认 0.35；0 = 逐位透传）
 *   param 3 = ceil_hz    高频上限（6000~20000 Hz，默认 16000）
 *
 * 天花板：不做过采样（48k 下强 drive 的 tanh 谐波可能轻微混叠）。
 *         升级路径：仿 CompressorNode 的 2x 过采样，在整形前后加半带 LP/HP。
 */
class ExciterNode : public DspNode {
 public:
  static constexpr int kParamFreqHz = 0;
  static constexpr int kParamDrive = 1;
  static constexpr int kParamMix = 2;
  static constexpr int kParamCeilHz = 3;
  static constexpr int kParamCount = 4;
  static constexpr float kDefault[kParamCount] = {
      2800.0f, 0.35f, 0.35f, 16000.0f,
  };

  std::string_view id() const override { return "exciter"; }

  /** 外部在 AddNode 前设置声道数（与 StereoWidthNode 同一约定） */
  void set_channel_count(int channels) {
    channels_ = channels < 1 ? 1 : (channels > 2 ? 2 : channels);
  }

  void Prepare(int sample_rate, int /*max_frames*/) override {
    sample_rate_ = sample_rate > 0 ? sample_rate : 48000;
    tgt_freq_ = kDefault[kParamFreqHz];
    tgt_drive_ = kDefault[kParamDrive];
    tgt_mix_ = kDefault[kParamMix];
    tgt_ceil_ = kDefault[kParamCeilHz];
    cur_drive_ = tgt_drive_;
    cur_mix_ = tgt_mix_;
    ConfigureFilters();
    CommitFilters();
    Reset();
  }

  void Reset() override {
    for (auto& f : hp1_) f.ResetState();
    for (auto& f : hp2_) f.ResetState();
    for (auto& f : lp_) f.ResetState();
  }

  void Process(float* const* channels, int frames) override {
    if (bypass_ || frames <= 0) return;
    if (channels == nullptr || channels[0] == nullptr) return;

    const float block_t = static_cast<float>(frames) / static_cast<float>(sample_rate_);
    Approach(cur_drive_, tgt_drive_, block_t);
    Approach(cur_mix_, tgt_mix_, block_t);

    // drive=0 或 mix=0：完全透传（逐位相等）
    if (cur_drive_ <= 1.0e-6f && tgt_drive_ <= 1.0e-6f) return;
    if (cur_mix_ <= 1.0e-6f && tgt_mix_ <= 1.0e-6f) return;

    if (std::fabs(configured_freq_ - tgt_freq_) > 0.01f ||
        std::fabs(configured_ceil_ - tgt_ceil_) > 0.01f) {
      ConfigureFilters();
    }
    hp1_[0].BeginBlockRamp(frames);
    hp2_[0].BeginBlockRamp(frames);
    lp_[0].BeginBlockRamp(frames);
    hp1_[1].BeginBlockRamp(frames);
    hp2_[1].BeginBlockRamp(frames);
    lp_[1].BeginBlockRamp(frames);

    const bool stereo = channels_ >= 2 && channels[1] != nullptr;
    float* l = channels[0];
    float* r = stereo ? channels[1] : nullptr;
    const float g = 1.0f + cur_drive_ * 11.0f;   // 饱和驱动 1..12
    const float amount = cur_mix_ * cur_drive_;

    for (int i = 0; i < frames; ++i) {
      const float xl = l[i];
      const float h1 = hp2_[0].Process(hp1_[0].Process(xl));
      hp1_[0].StepCoeffs();
      hp2_[0].StepCoeffs();
      float s1 = std::tanh(g * h1);
      s1 = lp_[0].Process(s1);
      lp_[0].StepCoeffs();
      l[i] = xl + amount * s1;
      if (stereo) {
        const float xr = r[i];
        const float h2 = hp2_[1].Process(hp1_[1].Process(xr));
        hp1_[1].StepCoeffs();
        hp2_[1].StepCoeffs();
        float s2 = std::tanh(g * h2);
        s2 = lp_[1].Process(s2);
        lp_[1].StepCoeffs();
        r[i] = xr + amount * s2;
      }
    }
    hp1_[0].SnapCoeffs();
    hp2_[0].SnapCoeffs();
    lp_[0].SnapCoeffs();
    hp1_[1].SnapCoeffs();
    hp2_[1].SnapCoeffs();
    lp_[1].SnapCoeffs();
  }

  void SetBypass(bool bypass) override { bypass_ = bypass; }
  bool Bypassed() const override { return bypass_; }

  void SetParam(int param_id, float value) override {
    switch (param_id) {
      case kParamFreqHz:
        tgt_freq_ = Clamp(value, 1200.0f, 9000.0f);
        break;
      case kParamDrive:
        tgt_drive_ = Clamp(value, 0.0f, 1.0f);
        break;
      case kParamMix:
        tgt_mix_ = Clamp(value, 0.0f, 1.0f);
        break;
      case kParamCeilHz:
        tgt_ceil_ = Clamp(value, 6000.0f, 20000.0f);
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

  void ConfigureFilters() {
    hp1_[0].ConfigureTarget(tgt_freq_, sample_rate_, true);
    hp1_[1].ConfigureTarget(tgt_freq_, sample_rate_, true);
    hp2_[0].ConfigureTarget(tgt_freq_, sample_rate_, true);
    hp2_[1].ConfigureTarget(tgt_freq_, sample_rate_, true);
    lp_[0].ConfigureTarget(tgt_ceil_, sample_rate_, false);
    lp_[1].ConfigureTarget(tgt_ceil_, sample_rate_, false);
    configured_freq_ = tgt_freq_;
    configured_ceil_ = tgt_ceil_;
  }

  void CommitFilters() {
    hp1_[0].CommitTarget();
    hp1_[1].CommitTarget();
    hp2_[0].CommitTarget();
    hp2_[1].CommitTarget();
    lp_[0].CommitTarget();
    lp_[1].CommitTarget();
  }

  int sample_rate_ = 48000;
  int channels_ = 2;
  bool bypass_ = true;

  float tgt_freq_ = 2800.0f;
  float tgt_drive_ = 0.35f;
  float tgt_mix_ = 0.35f;
  float tgt_ceil_ = 16000.0f;

  float cur_drive_ = 0.35f;
  float cur_mix_ = 0.35f;

  float configured_freq_ = -1.0f;
  float configured_ceil_ = -1.0f;
  Biquad hp1_[2];
  Biquad hp2_[2];
  Biquad lp_[2];
};

}  // namespace sonicraft::dsp
