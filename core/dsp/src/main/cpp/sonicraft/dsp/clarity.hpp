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
 * 清晰度（Clarity）：高频提亮，三模式（纯线性滤波：无谐波、无动态包络）。
 *
 * 增益参数 gain_db（0~14）→ sharp = gain_db * 0.10：
 *   —— 一阶差分锐化：y[n] = x[n] + sharp * (x[n] - x[n-1])
 *      （6 dB/oct 高频倾斜，低频几乎不动、越往高频提升越多）
 *   —— 高架滤波：4.5 kHz RBJ high shelf
 * 模式：
 *   0 = 自然   ：仅差分锐化
 *   1 = 醇氧+  ：差分锐化 + 4.5 kHz 高架（增益 = 0.5 × gain_db）
 *   2 = 高保真 ：仅 4.5 kHz 高架（增益 = 0.8 × gain_db）
 *
 * 参数：
 *   param 0 = mode（0/1/2，默认 0）
 *   param 1 = gain_db（0~14 dB，默认 6；0 = 逐位透传）
 *
 * 透明性：gain_db=0 时 sharp=0 且高架 0 dB → 提前返回，输出与输入逐位相等。
 */
class ClarityNode : public DspNode {
 public:
  static constexpr int kParamMode = 0;
  static constexpr int kParamGainDb = 1;
  static constexpr int kParamCount = 2;
  static constexpr float kDefault[kParamCount] = {0.0f, 6.0f};
  static constexpr float kShelfHz = 4500.0f;
  static constexpr float kSharpScale = 0.10f;

  std::string_view id() const override { return "clarity"; }

  /** 外部在 AddNode 前设置声道数（与 StereoWidthNode 同一约定） */
  void set_channel_count(int channels) {
    channels_ = channels < 1 ? 1 : (channels > 2 ? 2 : channels);
  }

  void Prepare(int sample_rate, int /*max_frames*/) override {
    sample_rate_ = sample_rate > 0 ? sample_rate : 48000;
    tgt_mode_ = 0;
    tgt_gain_db_ = kDefault[kParamGainDb];
    tgt_sharp_ = TargetSharp(tgt_mode_, tgt_gain_db_);
    tgt_shelf_db_ = TargetShelfDb(tgt_mode_, tgt_gain_db_);
    cur_sharp_ = tgt_sharp_;
    cur_shelf_db_ = tgt_shelf_db_;
    ConfigureShelf();
    shelf_[0].CommitTarget();
    shelf_[1].CommitTarget();
    Reset();
  }

  void Reset() override {
    prev_[0] = 0.0f;
    prev_[1] = 0.0f;
    shelf_[0].ResetState();
    shelf_[1].ResetState();
  }

  void Process(float* const* channels, int frames) override {
    if (bypass_ || frames <= 0) return;
    if (channels == nullptr || channels[0] == nullptr) return;

    // 参数目标（从 mode/gain 推导，块级平滑 30 ms）
    tgt_sharp_ = TargetSharp(tgt_mode_, tgt_gain_db_);
    tgt_shelf_db_ = TargetShelfDb(tgt_mode_, tgt_gain_db_);

    const float block_t = static_cast<float>(frames) / static_cast<float>(sample_rate_);
    Approach(cur_sharp_, tgt_sharp_, block_t);
    Approach(cur_shelf_db_, tgt_shelf_db_, block_t);

    // 全零（gain=0）：锐化 0 且无高架 → 逐位透传
    if (cur_sharp_ <= 1.0e-6f && cur_shelf_db_ <= 1.0e-6f &&
        tgt_sharp_ <= 1.0e-6f && tgt_shelf_db_ <= 1.0e-6f) {
      return;
    }

    const bool shelf_on = cur_shelf_db_ > 1.0e-4f || tgt_shelf_db_ > 1.0e-4f;
    if (shelf_on) {
      if (std::fabs(configured_shelf_db_ - cur_shelf_db_) > 0.005f) {
        ConfigureShelf();
      }
      shelf_[0].BeginBlockRamp(frames);
      shelf_[1].BeginBlockRamp(frames);
    }

    const bool stereo = channels_ >= 2 && channels[1] != nullptr;
    float* l = channels[0];
    float* r = stereo ? channels[1] : nullptr;

    for (int i = 0; i < frames; ++i) {
      const float xl = l[i];
      // 一阶差分锐化：高频倾斜
      float yl = xl + cur_sharp_ * (xl - prev_[0]);
      prev_[0] = xl;
      if (shelf_on) {
        yl = shelf_[0].Process(yl);
        shelf_[0].StepCoeffs();
      }
      l[i] = yl;

      if (stereo) {
        const float xr = r[i];
        float yr = xr + cur_sharp_ * (xr - prev_[1]);
        prev_[1] = xr;
        if (shelf_on) {
          yr = shelf_[1].Process(yr);
          shelf_[1].StepCoeffs();
        }
        r[i] = yr;
      }
    }

    if (shelf_on) {
      shelf_[0].SnapCoeffs();
      shelf_[1].SnapCoeffs();
    }
  }

  void SetBypass(bool bypass) override { bypass_ = bypass; }
  bool Bypassed() const override { return bypass_; }

  void SetParam(int param_id, float value) override {
    switch (param_id) {
      case kParamMode: {
        const int m = static_cast<int>(std::lround(IsNan(value) ? 0.0f : value));
        tgt_mode_ = m < 0 ? 0 : (m > 2 ? 2 : m);
        break;
      }
      case kParamGainDb:
        tgt_gain_db_ = Clamp(value, 0.0f, 14.0f);
        break;
      default:
        break;
    }
  }

 private:
  static bool IsNan(float v) { return !(v == v); }

  static float Clamp(float v, float lo, float hi) {
    if (IsNan(v)) return lo;
    return v < lo ? lo : (v > hi ? hi : v);
  }

  static float TargetSharp(int mode, float gain_db) {
    if (mode != 0 && mode != 1) return 0.0f;
    return gain_db * kSharpScale;
  }

  static float TargetShelfDb(int mode, float gain_db) {
    if (mode == 2) return gain_db * 0.8f;
    if (mode == 1) return gain_db * 0.5f;
    return 0.0f;
  }

  void Approach(float& cur, float tgt, float block_t) {
    const float a = 1.0f - std::exp(-block_t / 0.03f);
    cur += (tgt - cur) * a;
    if (std::fabs(tgt - cur) < 1.0e-5f) cur = tgt;
  }

  void ConfigureShelf() {
    // RBJ high shelf，Q≈0.7071（斜率约 0.9）
    shelf_[0].ConfigureShelf(kShelfHz, sample_rate_, cur_shelf_db_, 0.70710678f, false);
    shelf_[1].ConfigureShelf(kShelfHz, sample_rate_, cur_shelf_db_, 0.70710678f, false);
    configured_shelf_db_ = cur_shelf_db_;
  }

  int sample_rate_ = 48000;
  int channels_ = 2;
  bool bypass_ = true;

  int tgt_mode_ = 0;
  float tgt_gain_db_ = 6.0f;
  float tgt_sharp_ = 0.6f;
  float tgt_shelf_db_ = 0.0f;

  float cur_sharp_ = 0.6f;
  float cur_shelf_db_ = 0.0f;
  float configured_shelf_db_ = 0.0f;

  float prev_[2] = {0.0f, 0.0f};
  Biquad shelf_[2];
};

}  // namespace sonicraft::dsp
