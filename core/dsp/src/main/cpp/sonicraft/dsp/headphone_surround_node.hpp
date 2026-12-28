/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */
#pragma once

#include <algorithm>
#include <cmath>
#include <cstdio>
#include <string>
#include <string_view>
#include <vector>

#include "sonicraft/dsp/biquad.hpp"
#include "sonicraft/dsp/dsp_node.hpp"
#include "sonicraft/dsp/headphone_surround/engine.hpp"

namespace sonicraft::dsp {

/**
 * 耳机环绕节点：5 档 HRIR 卷积虚拟环绕（44.1k/48k 双采样率）+ 两个后处理旋钮。
 *
 * 参数（跨语言契约，与 Kotlin `AudioEngine.HEADPHONE_SURROUND_PARAM_*` 对齐）：
 *   0 = enabled       0/1 开关
 *   1 = level         0..4 档位（L0–L4，5 套 HRIR 核）
 *   2 = itd_ms        −1.0..+1.0 ms 声像偏移（ITD）：正值延迟左耳→声像偏右；
 *                     卷积输出后对一侧耳做分数延迟（线性插值）；0 = 不做延时
 *   3 = brightness_db −6..+6 dB 高频亮度：卷积输出后 high shelf（6 kHz, Q=0.707）；0 = 逐位透明
 *
 * 默认值（enabled=0, level=0, itd=0, brightness=0）与旧行为逐位一致。
 */
class HeadphoneSurroundNode : public DspNode {
 public:
  static constexpr int kParamEnabled = 0;
  static constexpr int kParamLevel = 1;
  static constexpr int kParamItdMs = 2;
  static constexpr int kParamBrightnessDb = 3;
  static constexpr int kParamCount = 4;
  static constexpr float kDefault[kParamCount] = {0.0f, 0.0f, 0.0f, 0.0f};
  static constexpr float kItdMaxMs = 1.0f;
  static constexpr float kBrightMaxDb = 6.0f;
  static constexpr float kBrtShelfHz = 6000.0f;

  std::string_view id() const override { return "headphone_surround"; }

  void set_channel_count(int channels) {
    channels_ = channels < 1 ? 1 : (channels > 2 ? 2 : channels);
  }

  void Prepare(int sample_rate, int max_frames) override {
    sample_rate_ = sample_rate > 0 ? sample_rate : 48000;
    engine_.Prepare(sample_rate_, max_frames);
    engine_.SetEnable(enabled_);
    engine_.SetLevel(level_);
    // 后处理参数回默认（引擎重建后由重放补发用户值）
    itd_ms_ = kDefault[kParamItdMs];
    brightness_db_ = kDefault[kParamBrightnessDb];
    Reset();
  }

  void Reset() override {
    engine_.Reset();
    for (int i = 0; i < kItdRingSize; ++i) {
      itd_ring_l_[i] = 0.0f;
      itd_ring_r_[i] = 0.0f;
    }
    itd_pos_ = 0;
    cur_itd_ms_ = itd_ms_;
    cur_brightness_db_ = brightness_db_;
    ConfigureShelf(cur_brightness_db_);
    shelf_[0].ResetState();
    shelf_[1].ResetState();
    shelf_[0].CommitTarget();
    shelf_[1].CommitTarget();
    configured_brightness_ = cur_brightness_db_;
  }

  void SetBypass(bool bypass) override { bypass_ = bypass; }
  bool Bypassed() const override { return bypass_; }

  void SetParam(int param_id, float value) override {
    if (param_id == kParamEnabled) {
      enabled_ = value > 0.5f;
      engine_.SetEnable(enabled_);
    } else if (param_id == kParamLevel) {
      const auto lvl = static_cast<uint32_t>(Clamp(value, 0.0f, 4.0f));
      if (lvl != level_) {
        level_ = lvl;
        engine_.SetLevel(level_);
      }
    } else if (param_id == kParamItdMs) {
      itd_ms_ = Clamp(value, -kItdMaxMs, kItdMaxMs);
    } else if (param_id == kParamBrightnessDb) {
      brightness_db_ = Clamp(value, -kBrightMaxDb, kBrightMaxDb);
    }
  }

  void Process(float* const* channels, int frames) override {
    if (bypass_ || channels == nullptr || frames <= 0 || channels_ < 2) return;
    if (channels[0] == nullptr || channels[1] == nullptr) return;
    float* lch = channels[0];
    float* rch = channels[1];
    // 双平面就地卷积（去掉原先"交织到 scratch 再拆回"的两次拷贝）
    engine_.ProcessPlanar(lch, rch, frames);

    // ---- 后处理 1：高频亮度（high shelf 6 kHz；0 dB 时整段跳过 = 逐位透明）----
    const float block_t = static_cast<float>(frames) / static_cast<float>(sample_rate_);
    Approach(cur_brightness_db_, brightness_db_, block_t);
    const bool shelf_on = std::fabs(cur_brightness_db_) > 1e-3f ||
                          std::fabs(brightness_db_) > 1e-3f;
    if (shelf_on) {
      if (std::fabs(configured_brightness_ - cur_brightness_db_) > 0.01f) {
        ConfigureShelf(cur_brightness_db_);
        configured_brightness_ = cur_brightness_db_;
      }
      shelf_[0].BeginBlockRamp(frames);
      shelf_[1].BeginBlockRamp(frames);
    }

    // ---- 后处理 2：声像偏移（ITD，对一侧耳做分数延迟；正值延迟左耳 → 声像偏右）----
    Approach(cur_itd_ms_, itd_ms_, block_t);
    const bool itd_on = std::fabs(cur_itd_ms_) > 1e-4f;
    const float d_samples =
        std::fabs(cur_itd_ms_) * static_cast<float>(sample_rate_) / 1000.0f;
    const int di = static_cast<int>(d_samples);
    const float frac = d_samples - static_cast<float>(di);
    const bool delay_left = cur_itd_ms_ > 0.0f;
    const bool delay_usable = itd_on && di >= 0 && di < kItdRingSize - 2;

    for (int n = 0; n < frames; ++n) {
      float l = lch[n];
      float r = rch[n];
      if (shelf_on) {
        l = shelf_[0].Process(l);
        shelf_[0].StepCoeffs();
        r = shelf_[1].Process(r);
        shelf_[1].StepCoeffs();
      }
      // 两路始终写入延迟环：切换偏移方向/幅度时读出的历史保持连续
      itd_ring_l_[itd_pos_] = l;
      itd_ring_r_[itd_pos_] = r;
      float ol = l;
      float orr = r;
      if (delay_usable) {
        const int i0 = (itd_pos_ - di + kItdRingSize) & (kItdRingSize - 1);
        const int i1 = (itd_pos_ - di - 1 + kItdRingSize) & (kItdRingSize - 1);
        if (delay_left) {
          const float s0 = itd_ring_l_[i0];
          const float s1 = itd_ring_l_[i1];
          ol = s0 + frac * (s1 - s0);
        } else {
          const float s0 = itd_ring_r_[i0];
          const float s1 = itd_ring_r_[i1];
          orr = s0 + frac * (s1 - s0);
        }
      }
      itd_pos_ = (itd_pos_ + 1) & (kItdRingSize - 1);
      lch[n] = ol;
      rch[n] = orr;
    }
    if (shelf_on) {
      shelf_[0].SnapCoeffs();
      shelf_[1].SnapCoeffs();
    }
  }

  std::string Probe() const {
    char tail[96];
    std::snprintf(tail, sizeof(tail), " itd=%.2f bright=%.1f", itd_ms_, brightness_db_);
    return engine_.Probe() + tail;
  }

 private:
  static float Clamp(float v, float lo, float hi) {
    if (!(v == v)) return 0.0f;   // NaN → 0（默认透明）
    return v < lo ? lo : (v > hi ? hi : v);
  }

  static void Approach(float& cur, float tgt, float block_t) {
    const float a = 1.0f - std::exp(-block_t / 0.03f);
    cur += (tgt - cur) * a;
    if (std::fabs(tgt - cur) < 1.0e-5f) cur = tgt;
  }

  void ConfigureShelf(float gain_db) {
    shelf_[0].ConfigureShelf(kBrtShelfHz, sample_rate_, gain_db, 0.70710678f, false);
    shelf_[1].ConfigureShelf(kBrtShelfHz, sample_rate_, gain_db, 0.70710678f, false);
  }

  // ITD 延迟环：1 ms @ 96 kHz = 96 样本，取 128（44.1k/48k 最大约 48/44 样本）
  static constexpr int kItdRingSize = 128;

  int sample_rate_ = 48000;
  int channels_ = 2;
  bool bypass_ = true;
  bool enabled_ = false;
  uint32_t level_ = 0;
  float itd_ms_ = 0.0f;             // 目标值
  float cur_itd_ms_ = 0.0f;         // 30 ms 平滑当前值
  float brightness_db_ = 0.0f;      // 目标值
  float cur_brightness_db_ = 0.0f;  // 30 ms 平滑当前值
  float configured_brightness_ = 0.0f;
  Biquad shelf_[2];
  float itd_ring_l_[kItdRingSize] = {};
  float itd_ring_r_[kItdRingSize] = {};
  int itd_pos_ = 0;
  headphone_surround::HeadphoneSurroundEngine engine_;
};

}  // namespace sonicraft::dsp
