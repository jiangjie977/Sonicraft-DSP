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
 * 差分环绕（Difference Surround：经典单侧延迟 / 双声道独立延迟）。
 *
 * 两条独立延迟线，每样本先做 250Hz 一阶分频：
 *   hp_l = L − lp250(L),  hp_r = R − lp250(R)   —— 低频直通不动
 *
 * 延迟过渡采用「固定延迟交叉淡化」而非连续扫延迟：
 *   参数变化时把旧延迟 d_old 与新延迟 d_new 都固定不变，40ms 内输出
 *   y = (1−fade)·hp_d(d_old) + fade·hp_d(d_new)，fade 收敛后只保留 d_new。
 *   两路延迟各自恒定 → 过渡期间不产生频率调制（无「带速突变」听感）。
 *
 * 参数：
 *   0 = delay_ms（经典 0~30；双声道延迟 0~50；0 = 完全透传；分数延迟线性插值）
 *   1 = mode（0 = 经典差分：按 side 只延迟一侧的 lp+hp_d；
 *             1 = 双声道延迟：L' = lp(L) + hp_d(L), R' = lp(R) + hp_d(R)）
 *   2 = side（0 = 延迟右声道；1 = 延迟左声道；仅 mode=0 使用）
 *
 * 默认 mode = 1、side = 0；切换模式/方向/滑块时清零分频与延迟线历史。
 *
 * 已知天花板与升级路径：
 *  - 一阶 250 Hz 分频 + 单抽头延迟会产生高频梳状染色；
 *  - delay_ms 上限：经典 30 ms、双声道 50 ms（按用户实听需求设定，不建议再放大）；
 *  - 若需要更平滑的扩散感，可升级为多抽头全通去相关链。
 */
class DifferenceSurroundNode : public DspNode {
 public:
  static constexpr int kParamDelayMs = 0;
  static constexpr int kParamMode = 1;
  static constexpr int kParamSide = 2;
  static constexpr int kParamCount = 3;
  static constexpr int kModeClassic = 0;
  static constexpr int kModeCross = 1;
  static constexpr int kSideRight = 0;
  static constexpr int kSideLeft = 1;

  std::string_view id() const override { return "difference_surround"; }

  void Prepare(int sample_rate, int /*max_frames*/) override {
    sample_rate_ = sample_rate > 0 ? sample_rate : 48000;
    const double w0 = 2.0 * 3.14159265358979323846 * 250.0 / static_cast<double>(sample_rate_);
    const double a = 1.0 - std::exp(-w0);
    lp_a_ = static_cast<float>(a < 0.0 ? 0.0 : (a > 1.0 ? 1.0 : a));
    fade_a_ = 1.0f - std::exp(-1.0f / (0.040f * sample_rate_));  // 40ms 交叉淡化
    target_delay_ = 0.0f;
    mode_ = kModeCross;
    side_ = kSideRight;
    delay_line_l_.assign(static_cast<std::size_t>(sample_rate_ * 0.050f + 2), 0.0f);
    delay_line_r_.assign(static_cast<std::size_t>(sample_rate_ * 0.050f + 2), 0.0f);
    Reset();
  }

  void Reset() override {
    lp_l_y1_ = 0.0f;
    lp_r_y1_ = 0.0f;
    d_ms_l_[0] = d_ms_l_[1] = 0.0f;
    d_ms_r_[0] = d_ms_r_[1] = 0.0f;
    fade_l_ = 1.0f;
    fade_r_ = 1.0f;
    std::fill(delay_line_l_.begin(), delay_line_l_.end(), 0.0f);
    std::fill(delay_line_r_.begin(), delay_line_r_.end(), 0.0f);
    delay_pos_ = 0;
  }

  void Process(float* const* channels, int frames) override {
    if (bypass_) return;
    if (d_ms_l_[0] == 0.0f && d_ms_l_[1] == 0.0f &&
        d_ms_r_[0] == 0.0f && d_ms_r_[1] == 0.0f) return;  // 透明短路

    const int cap = static_cast<int>(delay_line_l_.size());
    float* l = channels[0];
    float* r = channels[1];
    const bool delay_right = (side_ == kSideRight);
    for (int i = 0; i < frames; ++i) {
      const float xl = l[i];
      const float xr = r[i];
      lp_l_y1_ += lp_a_ * (xl - lp_l_y1_);
      lp_r_y1_ += lp_a_ * (xr - lp_r_y1_);
      const float hp_l = xl - lp_l_y1_;
      const float hp_r = xr - lp_r_y1_;
      delay_line_l_[delay_pos_] = hp_l;
      delay_line_r_[delay_pos_] = hp_r;

      const float hp_l_d = ReadCross(delay_line_l_, hp_l, d_ms_l_, fade_l_, cap);
      const float hp_r_d = ReadCross(delay_line_r_, hp_r, d_ms_r_, fade_r_, cap);
      fade_l_ += (1.0f - fade_l_) * fade_a_;
      fade_r_ += (1.0f - fade_r_) * fade_a_;
      delay_pos_ = (delay_pos_ + 1) % cap;

      if (mode_ == kModeClassic) {
        if (delay_right) r[i] = lp_r_y1_ + hp_r_d;
        else l[i] = lp_l_y1_ + hp_l_d;
      } else {
        l[i] = lp_l_y1_ + hp_l_d;
        r[i] = lp_r_y1_ + hp_r_d;
      }
    }
  }

  void SetBypass(bool bypass) override { bypass_ = bypass; }
  bool Bypassed() const override { return bypass_; }

  void SetParam(int param_id, float value) override {
    if (param_id == kParamDelayMs) {
      const float max_ms = (mode_ == kModeCross) ? 50.0f : 30.0f;
      target_delay_ = value < 0.0f ? 0.0f : (value > max_ms ? max_ms : value);
    } else if (param_id == kParamMode) {
      const int m = static_cast<int>(value + 0.5f);
      mode_ = (m == kModeClassic) ? kModeClassic : kModeCross;
      const float max_ms = (mode_ == kModeCross) ? 50.0f : 30.0f;
      if (target_delay_ > max_ms) target_delay_ = max_ms;
    } else if (param_id == kParamSide) {
      side_ = (static_cast<int>(value + 0.5f) == kSideLeft) ? kSideLeft : kSideRight;
    } else {
      return;
    }
    UpdateTargets();
  }

  void set_channel_count(int channels) { channels_ = channels; }

 private:
  /** 按固定 d_ms 做分数读取；两条固定延迟做交叉淡化，绝不连续扫延迟 */
  float ReadAt(const std::vector<float>& line, float hp, float d_ms, int cap) const {
    const float d_f = d_ms * sample_rate_ / 1000.0f;
    if (d_f <= 0.0f) return hp;
    const int d0 = static_cast<int>(std::floor(d_f));
    const float frac = d_f - static_cast<float>(d0);
    const std::size_t rd0 = (delay_pos_ - d0 + cap) % cap;
    const std::size_t rd1 = (delay_pos_ - d0 - 1 + cap) % cap;
    return line[rd0] * (1.0f - frac) + line[rd1] * frac;
  }

  float ReadCross(const std::vector<float>& line, float hp,
                  const float d_ms[2], float fade, int cap) const {
    const float y_new = ReadAt(line, hp, d_ms[1], cap);
    if (fade >= 0.999f || d_ms[0] == d_ms[1]) return y_new;
    const float y_old = ReadAt(line, hp, d_ms[0], cap);
    return y_old * (1.0f - fade) + y_new * fade;
  }

  void SetSideTarget(float d_ms[2], float& fade, float target) {
    if (d_ms[1] == target) return;
    // 每次参数跳变都从当前有效延迟起一段固定延迟交叉淡化（绝不连续扫延迟）
    d_ms[0] = fade >= 0.999f ? d_ms[1] : d_ms[0] * (1.0f - fade) + d_ms[1] * fade;
    d_ms[1] = target;
    fade = 0.0f;
  }

  void UpdateTargets() {
    const bool delay_right = (side_ == kSideRight);
    const float tl = (mode_ == kModeCross || !delay_right) ? target_delay_ : 0.0f;
    const float tr = (mode_ == kModeCross || delay_right) ? target_delay_ : 0.0f;
    SetSideTarget(d_ms_l_, fade_l_, tl);
    SetSideTarget(d_ms_r_, fade_r_, tr);
  }

  int sample_rate_ = 48000;
  int channels_ = 2;
  int mode_ = kModeCross;
  int side_ = kSideRight;
  bool bypass_ = true;
  float target_delay_ = 0.0f;
  float fade_a_ = 0.0f;
  float lp_a_ = 0.0f;
  float lp_l_y1_ = 0.0f;
  float lp_r_y1_ = 0.0f;
  float d_ms_l_[2]{0.0f, 0.0f};  // [旧固定延迟, 新固定延迟]
  float d_ms_r_[2]{0.0f, 0.0f};
  float fade_l_ = 1.0f;
  float fade_r_ = 1.0f;
  std::vector<float> delay_line_l_;
  std::vector<float> delay_line_r_;
  int delay_pos_ = 0;
};

}  // namespace sonicraft::dsp
