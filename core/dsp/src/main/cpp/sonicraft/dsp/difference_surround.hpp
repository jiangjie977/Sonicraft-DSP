/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */
#pragma once

#include "sonicraft/dsp/dsp_node.hpp"

#include <cmath>
#include <vector>

namespace sonicraft::dsp {

/**
 * 差分环绕（Difference Surround）。
 *
 * 算法：只对**右声道**做 250 Hz 分频，低频直通、高频延迟 delay_ms ——
 * 制造左右耳时间差（ITD），把声像往左拉 / 展宽声场。左声道不动。
 *
 *  - 分频：250 Hz 一阶低通（lp）+ 互补高通（hp = x − lp），二者相加恒等于原信号
 *  - 延迟：环形延迟线，长度 = delay_ms × sr / 1000
 *  - 透明性：delay_ms = 0 时右声道逐位不变（短路）
 *
 *  参数：0 = delay_ms（0~30，0 = 完全透传）
 */
class DifferenceSurroundNode : public DspNode {
 public:
  static constexpr int kParamDelayMs = 0;

  std::string_view id() const override { return "difference_surround"; }

  void Prepare(int sample_rate, int /*max_frames*/) override {
    sample_rate_ = sample_rate > 0 ? sample_rate : 48000;
    const double w0 = 2.0 * 3.14159265358979323846 * 250.0 / static_cast<double>(sample_rate_);
    const double a = 1.0 - std::exp(-w0);
    lp_a_ = static_cast<float>(a < 0.0 ? 0.0 : (a > 1.0 ? 1.0 : a));
    target_delay_ = 0.0f;
    current_delay_ = 0.0f;
    delay_line_.assign(static_cast<std::size_t>(sample_rate_ * 0.030f + 2), 0.0f);
    delay_pos_ = 0;
  }

  void Reset() override {
    lp_y1_ = 0.0f;
    std::fill(delay_line_.begin(), delay_line_.end(), 0.0f);
    delay_pos_ = 0;
  }

  void Process(float* const* channels, int frames) override {
    if (bypass_) return;
    // delay_ms 平滑（30ms 时间常数）
    const float alpha =
        1.0f - std::exp(-static_cast<float>(frames) / (0.030f * sample_rate_));
    current_delay_ += (target_delay_ - current_delay_) * alpha;
    const int d = static_cast<int>(current_delay_ * sample_rate_ / 1000.0f + 0.5f);
    if (d <= 0) return;  // 透明短路：delay=0 逐位透传

    const int cap = static_cast<int>(delay_line_.size());
    float* r = channels[1];
    for (int i = 0; i < frames; ++i) {
      const float x = r[i];
      // 一阶低通（250Hz）：y = y + a·(x − y)
      lp_y1_ += lp_a_ * (x - lp_y1_);
      const float lp = lp_y1_;
      const float hp = x - lp;  // 互补高通
      const std::size_t rd = (delay_pos_ - d + cap) % cap;   // 读 d 样本之前（延迟）
      delay_line_[delay_pos_] = hp;
      r[i] = lp + delay_line_[rd];
      delay_pos_ = (delay_pos_ + 1) % cap;
    }
  }

  void SetBypass(bool bypass) override { bypass_ = bypass; }
  bool Bypassed() const override { return bypass_; }

  void SetParam(int param_id, float value) override {
    if (param_id == kParamDelayMs) {
      target_delay_ = value < 0.0f ? 0.0f : (value > 30.0f ? 30.0f : value);
    }
  }

  void set_channel_count(int channels) { channels_ = channels; }

 private:
  int sample_rate_ = 48000;
  int channels_ = 2;
  bool bypass_ = true;
  float target_delay_ = 0.0f;
  float current_delay_ = 0.0f;
  float lp_a_ = 0.0f;
  float lp_y1_ = 0.0f;
  std::vector<float> delay_line_;
  int delay_pos_ = 0;
};

}  // namespace sonicraft::dsp
