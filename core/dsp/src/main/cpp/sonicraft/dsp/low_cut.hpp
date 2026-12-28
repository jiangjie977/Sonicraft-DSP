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
 * 低切（扬声器）：切掉 0~300 Hz 的低频，保护小尺寸扬声器单元 / 减少破音。
 *
 * 参数（跨语言契约，与 Kotlin `AudioEngine.LOW_CUT_PARAM_*` 一一对应）：
 *   param 0 = freq_hz（0~300 Hz，默认 150；**0 = 不切**，逐位透传）
 *   param 1 = slope（档位索引 0..3：0=6、1=12、2=18、3=24 dB/oct，默认 3）
 *   param 2 = depth_db（0~60 dB，默认 30；**0 = 透明**）
 *
 * 结构：
 *   · 高通按斜率档位切换级联：6 = 1 阶；12 = 2 阶 Butterworth；
 *     18 = 2 阶 + 1 阶；24 = 2 阶 ×2（4 阶，同系数级联）。
 *     各级用权重 0/1 做 30 ms 平滑串入/旁出，切换档位不咔哒。
 *   · 深度 = 低频平台的最大衰减量：out = HPF(x) + 10^(-depth/20) · LP(x)。
 *     LP 为同截止频率的 1 阶低通，只补回低于 -depth dB 的残余，
 *     通带（>fc）不受叠加影响（LP 在 fc 以上已大幅衰减）。
 *   · freq=0 或 depth=0 时输出原信号（逐位透明）；透明↔激活之间用
 *     30 ms 的 wet 权重交叉淡化，不会突然跳出瞬态。
 *
 * 默认 bypass=true（与所有节点一致，持久化状态由引擎 Running 后重放补发）。
 */
class LowCutNode : public DspNode {
 public:
  static constexpr int kParamFreqHz = 0;
  static constexpr int kParamSlope = 1;
  static constexpr int kParamDepthDb = 2;
  static constexpr int kParamCount = 3;
  static constexpr float kDefault[kParamCount] = {150.0f, 3.0f, 30.0f};
  static constexpr float kFreqMin = 0.0f;
  static constexpr float kFreqMax = 300.0f;
  static constexpr float kDepthMax = 60.0f;
  static constexpr int kSlopeLevels = 4;

  std::string_view id() const override { return "low_cut"; }

  /** 外部在 AddNode 前设置声道数（与其它节点同一约定） */
  void set_channel_count(int channels) {
    channels_ = channels < 1 ? 1 : (channels > 2 ? 2 : channels);
  }

  void Prepare(int sample_rate, int /*max_frames*/) override {
    sample_rate_ = sample_rate > 0 ? sample_rate : 48000;
    // 参数复位出厂默认（重放补发用户值）
    tgt_freq_hz_ = kDefault[kParamFreqHz];
    tgt_slope_ = static_cast<int>(kDefault[kParamSlope]);
    tgt_depth_db_ = kDefault[kParamDepthDb];
    cur_freq_hz_ = tgt_freq_hz_;
    cur_depth_db_ = tgt_depth_db_;
    cur_wet_ = 0.0f;
    engaged_ = false;
    configured_fc_ = -1.0f;
    stage_w2_[0] = 0.0f;
    stage_w2_[1] = 0.0f;
    stage_w1_ = 0.0f;
    SlopeWeights(tgt_slope_, stage_w2_[0], stage_w2_[1], stage_w1_);
    tgt_w2a_ = stage_w2_[0];
    tgt_w2b_ = stage_w2_[1];
    tgt_w1_ = stage_w1_;
    Reset();
  }

  void Reset() override {
    for (int c = 0; c < 2; ++c) {
      hp2_[0][c].ResetState();
      hp2_[1][c].ResetState();
      hp1_[c].ResetState();
      res_lp_[c].ResetState();
    }
  }

  void Process(float* const* channels, int frames) override {
    if (bypass_ || frames <= 0) return;
    if (channels == nullptr || channels[0] == nullptr) return;

    const float block_t = static_cast<float>(frames) / static_cast<float>(sample_rate_);

    // ---- 块级目标平滑（30 ms，与 clarity 同口径）----
    Approach(cur_freq_hz_, tgt_freq_hz_, block_t);
    Approach(cur_depth_db_, tgt_depth_db_, block_t);
    ApplySlopeTargetsTo(tgt_w2a_, tgt_w2b_, tgt_w1_);
    Approach(stage_w2_[0], tgt_w2a_, block_t);
    Approach(stage_w2_[1], tgt_w2b_, block_t);
    Approach(stage_w1_, tgt_w1_, block_t);

    const bool want_active = tgt_freq_hz_ > 0.5f && tgt_depth_db_ > 0.05f;
    if (!want_active && !engaged_) return;      // 透明态：逐位透传
    if (want_active && !engaged_) {
      // 从透明态切入：清状态、强制重配、wet 从 0 淡入
      Reset();
      cur_wet_ = 0.0f;
      configured_fc_ = -1.0f;
      engaged_ = true;
    }
    const float tgt_wet = want_active ? 1.0f : 0.0f;
    Approach(cur_wet_, tgt_wet, block_t);
    if (!want_active && cur_wet_ <= 1.0e-4f) {
      engaged_ = false;
      cur_wet_ = 0.0f;
      return;
    }

    // ---- 按平滑后的频率配置/重配滤波器 ----
    float fc = cur_freq_hz_;
    if (fc < 1.0f) fc = 1.0f;
    if (fc > kFreqMax) fc = kFreqMax;
    const float nyq_limit = 0.45f * static_cast<float>(sample_rate_);
    if (fc > nyq_limit) fc = nyq_limit;
    if (configured_fc_ < 0.0f || std::fabs(fc - configured_fc_) > 0.05f) {
      ConfigureFilters(fc, configured_fc_ < 0.0f);
    }

    const int nch = channels_ > 2 ? 2 : channels_;
    const float residual = std::pow(10.0f, -cur_depth_db_ / 20.0f);

    for (int c = 0; c < nch; ++c) {
      hp2_[0][c].BeginBlockRamp(frames);
      hp2_[1][c].BeginBlockRamp(frames);
      hp1_[c].BeginBlockRamp(frames);
      res_lp_[c].BeginBlockRamp(frames);
    }

    for (int i = 0; i < frames; ++i) {
      for (int c = 0; c < nch; ++c) {
        const float x = channels[c][i];
        float y = x;
        // 二阶级联（级权重 0 = 只跟踪状态不参与输出）
        const float f2a = hp2_[0][c].Process(y);
        hp2_[0][c].StepCoeffs();
        y = y + stage_w2_[0] * (f2a - y);
        const float f2b = hp2_[1][c].Process(y);
        hp2_[1][c].StepCoeffs();
        y = y + stage_w2_[1] * (f2b - y);
        // 一阶（6/18 dB/oct 的奇数阶）
        const float f1 = hp1_[c].Process(y);
        hp1_[c].StepCoeffs();
        y = y + stage_w1_ * (f1 - y);

        const float lp = res_lp_[c].Process(x);
        res_lp_[c].StepCoeffs();
        const float wet_sig = y + residual * lp;
        channels[c][i] = x + cur_wet_ * (wet_sig - x);
      }
    }

    for (int c = 0; c < nch; ++c) {
      hp2_[0][c].SnapCoeffs();
      hp2_[1][c].SnapCoeffs();
      hp1_[c].SnapCoeffs();
      res_lp_[c].SnapCoeffs();
    }
  }

  void SetBypass(bool bypass) override { bypass_ = bypass; }
  bool Bypassed() const override { return bypass_; }

  void SetParam(int param_id, float value) override {
    switch (param_id) {
      case kParamFreqHz:
        tgt_freq_hz_ = Clamp(value, kFreqMin, kFreqMax);
        break;
      case kParamSlope: {
        const float v = IsNan(value) ? kDefault[kParamSlope] : value;
        int lv = static_cast<int>(std::lround(v));
        lv = lv < 0 ? 0 : (lv > kSlopeLevels - 1 ? kSlopeLevels - 1 : lv);
        tgt_slope_ = lv;
        break;
      }
      case kParamDepthDb:
        tgt_depth_db_ = Clamp(value, 0.0f, kDepthMax);
        break;
      default:
        break;
    }
  }

 private:
  /** 一阶 IIR（带块级系数 ramp）：6/18 dB/oct 的 1 阶高通 + 深度残余 1 阶低通。 */
  struct OnePole {
    float b0 = 1.0f, b1 = 0.0f, a1 = 0.0f;
    float tb0 = 1.0f, tb1 = 0.0f, ta1 = 0.0f;
    float db0 = 0.0f, db1 = 0.0f, da1 = 0.0f;
    float x1 = 0.0f, y1 = 0.0f;

    float Process(float x) {
      const float y = b0 * x + b1 * x1 - a1 * y1;
      x1 = x;
      y1 = y;
      return y;
    }

    /** 双线性一阶高通：H(z) = (1 - z^-1) / ((1+K) + (K-1)z^-1)，K = tan(π fc/fs) */
    void ConfigureHighPassTarget(float fc, int sample_rate) {
      const float k = std::tan(kBiquadPi * fc / static_cast<float>(sample_rate));
      const float inv = 1.0f / (1.0f + k);
      tb0 = inv;
      tb1 = -inv;
      ta1 = (k - 1.0f) * inv;
    }

    /** 双线性一阶低通：H(z) = K(1 + z^-1) / ((1+K) + (K-1)z^-1) */
    void ConfigureLowPassTarget(float fc, int sample_rate) {
      const float k = std::tan(kBiquadPi * fc / static_cast<float>(sample_rate));
      const float inv = 1.0f / (1.0f + k);
      tb0 = k * inv;
      tb1 = k * inv;
      ta1 = (k - 1.0f) * inv;
    }

    void BeginBlockRamp(int frames) {
      const float inv = 1.0f / static_cast<float>(frames);
      db0 = (tb0 - b0) * inv;
      db1 = (tb1 - b1) * inv;
      da1 = (ta1 - a1) * inv;
    }

    void StepCoeffs() {
      b0 += db0;
      b1 += db1;
      a1 += da1;
    }

    void SnapCoeffs() {
      b0 = tb0;
      b1 = tb1;
      a1 = ta1;
      db0 = db1 = da1 = 0.0f;
    }

    void CommitTarget() { SnapCoeffs(); }
    void ResetState() { x1 = 0.0f; y1 = 0.0f; }
  };

  static bool IsNan(float v) { return !(v == v); }

  static float Clamp(float v, float lo, float hi) {
    if (IsNan(v)) return lo;
    return v < lo ? lo : (v > hi ? hi : v);
  }

  void Approach(float& cur, float tgt, float block_t) {
    const float a = 1.0f - std::exp(-block_t / 0.03f);
    cur += (tgt - cur) * a;
    if (std::fabs(tgt - cur) < 1.0e-5f) cur = tgt;
  }

  /**
   * 斜率档位 → 各级权重：
   *   0 = 6  dB/oct：一阶
   *   1 = 12 dB/oct：二阶 Butterworth
   *   2 = 18 dB/oct：二阶 + 一阶
   *   3 = 24 dB/oct：二阶 ×2（同系数级联）
   */
  static void SlopeWeights(int level, float& w2a, float& w2b, float& w1) {
    switch (level) {
      case 0: w2a = 0.0f; w2b = 0.0f; w1 = 1.0f; break;
      case 1: w2a = 1.0f; w2b = 0.0f; w1 = 0.0f; break;
      case 2: w2a = 1.0f; w2b = 0.0f; w1 = 1.0f; break;
      default: w2a = 1.0f; w2b = 1.0f; w1 = 0.0f; break;
    }
  }

  void ApplySlopeTargetsTo(float& w2a, float& w2b, float& w1) const {
    SlopeWeights(tgt_slope_, w2a, w2b, w1);
  }

  /** 重新配置四个滤波器的目标系数；commit=true（首次激活）时直接落位，否则由 ramp 过渡。 */
  void ConfigureFilters(float fc, bool commit) {
    for (int c = 0; c < 2; ++c) {
      hp2_[0][c].ConfigureTarget(fc, sample_rate_, true);
      hp2_[1][c].ConfigureTarget(fc, sample_rate_, true);
      hp1_[c].ConfigureHighPassTarget(fc, sample_rate_);
      res_lp_[c].ConfigureLowPassTarget(fc, sample_rate_);
      if (commit) {
        hp2_[0][c].CommitTarget();
        hp2_[1][c].CommitTarget();
        hp1_[c].CommitTarget();
        res_lp_[c].CommitTarget();
      }
    }
    configured_fc_ = fc;
  }

  int sample_rate_ = 48000;
  int channels_ = 2;
  bool bypass_ = true;

  // 参数目标（SetParam 写入）
  float tgt_freq_hz_ = kDefault[kParamFreqHz];
  int tgt_slope_ = static_cast<int>(kDefault[kParamSlope]);
  float tgt_depth_db_ = kDefault[kParamDepthDb];

  // 块级平滑后的当前值
  float cur_freq_hz_ = kDefault[kParamFreqHz];
  float cur_depth_db_ = kDefault[kParamDepthDb];
  float cur_wet_ = 0.0f;
  bool engaged_ = false;

  // 斜率级权重（当前/目标）
  float stage_w2_[2] = {0.0f, 0.0f};
  float stage_w1_ = 0.0f;
  float tgt_w2a_ = 0.0f;
  float tgt_w2b_ = 0.0f;
  float tgt_w1_ = 0.0f;

  float configured_fc_ = -1.0f;

  Biquad hp2_[2][2];     // [级 0/1][声道 0/1]
  OnePole hp1_[2];       // [声道]
  OnePole res_lp_[2];    // [声道] 深度残余低通
};

}  // namespace sonicraft::dsp
