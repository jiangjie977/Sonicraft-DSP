/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

#pragma once

#include "sonicraft/dsp/dsp_node.hpp"
#include "sonicraft/dsp/hrir/hrir_sadie3d.hpp"
#include "sonicraft/dsp/vs_hrtf.hpp"

#include <algorithm>
#include <cmath>
#include <cstring>

namespace sonicraft::dsp {

using vs::SADIE3D_ELEV;
using vs::SADIE3D_AZ_COUNT;
using vs::SADIE3D_LEVEL_OFFSET;
using vs::SADIE3D_LEVELS;
using vs::SADIE3D_TAPS;
using vs::SADIE3D_L;
using vs::SADIE3D_R;
using vs::SADIE3D_ITD_L;
using vs::SADIE3D_ITD_R;

/**
 * 3D 空间音频（独立效果器，SADIE II D1 真人 HRTF）。
 *
 * 与 VirtualSurroundNode / S71Node **完全独立**：不共享参数、不读写对方的 prefs、
 * 不依赖 7 声道布局。输入立体声 → 双耳渲染。
 *
 * 算法借鉴 OpenAL Soft（core/mixer/hrtfbase.hpp）：
 *  - **最小相位 IR（64 tap）+ 独立 ITD 延迟**：卷积量约为全长度 557-tap 的 1/8；
 *  - 方位查表用最近邻（72 方位 / 5° 步进），切换时 32 样本交叉淡入淡出防爆音；
 *  - 单声道化后渲染：输出 = HRTF(方位) 对 (L+R)/2 的双耳响应。
 *
 * 参数：
 *  - 0：enabled（0/1）
 *  - 1：azimuth_deg（-180~180，0=正前，正=右）
 *
 * 实时性：Process 内无分配/无锁/无日志；参数经 SetParam 投递后逐块平滑。
 */
class Spatial3DNode : public DspNode {
 public:
  static constexpr int kParamEnabled = 0;
  static constexpr int kParamAzimuth = 1;
  static constexpr int kParamElevation = 2;
  /** 前后方位增强（0/1）：方位在后方（|az|>150°）时加深 8k 陷波，强化"后"感 */
  static constexpr int kParamFrontBackBoost = 3;
  static constexpr int kMaxDelay = 128;   // ITD 最大约 32 样本，留足余量
  static constexpr int kMask = kMaxDelay - 1;
  static constexpr int kBlendLen = 96;    // 方位/层切换交叉淡化样本（2ms@48k）

  std::string_view id() const override { return "spatial3d"; }

  void Prepare(int sample_rate, int /*max_frames*/) override {
    sample_rate_ = sample_rate > 0 ? sample_rate : 48000;
    std::memset(hist_, 0, sizeof(hist_));
    pos_ = 0;
    target_az_ = 0.0f;
    cur_az_ = 0.0f;
    target_el_ = 0.0f;
    cur_el_ = 0.0f;
    fb_boost_ = false;
    fb_l_.SetPeaking(8000.0f, 8.0f, -6.0f, static_cast<float>(sample_rate_));
    fb_r_.SetPeaking(8000.0f, 8.0f, -6.0f, static_cast<float>(sample_rate_));
    fb_l_.Reset();
    fb_r_.Reset();
    enabled_ = 0.0f;
    cur_delay_l_ = 0.0f;
    cur_delay_r_ = 0.0f;
    UpdateLookup(0.0f, 0.0f);
  }

  void Reset() override {
    std::memset(hist_, 0, sizeof(hist_));
    pos_ = 0;
    blend_ = 0;
    cur_delay_l_ = 0.0f;
    cur_delay_r_ = 0.0f;
  }

  void SetBypass(bool bypass) override { bypass_ = bypass; }
  bool Bypassed() const override { return bypass_; }

  void SetParam(int param_id, float value) override {
    if (param_id == kParamEnabled) {
      enabled_ = value > 0.5f ? 1.0f : 0.0f;
    } else if (param_id == kParamAzimuth) {
      target_az_ = std::clamp(value, -180.0f, 180.0f);
    } else if (param_id == kParamElevation) {
      target_el_ = std::clamp(value, -90.0f, 90.0f);
    } else if (param_id == kParamFrontBackBoost) {
      fb_boost_ = value > 0.5f;
    }
  }

  void Process(float* const* channels, int frames) override {
    if (bypass_ || channels == nullptr || channels[0] == nullptr || channels[1] == nullptr) return;
    if (enabled_ < 0.5f) return;

    float* l = channels[0];
    float* r = channels[1];
    for (int i = 0; i < frames; ++i) {
      // 参数平滑（逐样本，约 20ms@48k）
      cur_az_ += (target_az_ - cur_az_) * 0.002f;
      cur_el_ += (target_el_ - cur_el_) * 0.002f;
      UpdateLookup(cur_az_, cur_el_);

      // 单声道化
      const float mono = 0.5f * (l[i] + r[i]);

      // 环形历史
      hist_[pos_] = mono;
      hist_[pos_ + kMaxDelay] = mono;
      const int base = pos_ + kMaxDelay;

      // ITD 延迟（线性插值）
      const float dl = cur_iterd_l_();
      const float dr = cur_iterd_r_();
      const float in_l = ReadDelayed(hist_, base, dl);
      const float in_r = ReadDelayed(hist_, base, dr);

      // 最小相位卷积（64 tap）；切表时与旧 IR 交叉淡化，消除咔哒
      float ol = 0.0f, orr = 0.0f;
      const float* hL = SADIE3D_L[cur_idx_];
      const float* hR = SADIE3D_R[cur_idx_];
      for (int t = 0; t < SADIE3D_TAPS; ++t) {
        ol += hist_[base - t] * hL[t];
        orr += hist_[base - t] * hR[t];
      }
      if (blend_ > 0) {
        const float w = static_cast<float>(blend_) / kBlendLen;   // 1→0 淡出旧 IR
        const float* oL = SADIE3D_L[old_idx_];
        const float* oR = SADIE3D_R[old_idx_];
        float al = 0.0f, ar = 0.0f;
        for (int t = 0; t < SADIE3D_TAPS; ++t) {
          al += hist_[base - t] * oL[t];
          ar += hist_[base - t] * oR[t];
        }
        ol = ol * (1.0f - w) + al * w;
        orr = orr * (1.0f - w) + ar * w;
        --blend_;
      }
      // 混合输出（HRTF 输出电平约 0.4，乘 1.6 补回）
      float yl = ol * 1.6f * enabled_;
      float yr = orr * 1.6f * enabled_;
      // 前后增强：仅在后方（|az|>150°）时应用 8k 陷波，强化"后"感
      if (fb_boost_ && std::fabs(cur_az_) > 150.0f) {
        yl = fb_l_.Process(yl);
        yr = fb_r_.Process(yr);
      }
      l[i] = yl;
      r[i] = yr;

      pos_ = (pos_ + 1) & kMask;
    }
  }

 private:
  float cur_iterd_l_() const { return cur_delay_l_; }
  float cur_iterd_r_() const { return cur_delay_r_; }

  static float ReadDelayed(const float* hist, int base, float delay) {
    const float d = std::clamp(delay, 0.0f, static_cast<float>(kMaxDelay - 4));
    const int i0 = static_cast<int>(d);
    const float t = d - static_cast<float>(i0);
    const float a = hist[base - i0];
    const float b = hist[base - i0 - 1];
    return a + (b - a) * t;
  }

  /** 按方位+仰角更新查表索引与 ITD（最近层 + 层内最近方位；切换交叉淡化） */
  void UpdateLookup(float az_deg, float el_deg) {
    // 层：-90 + level*10
    int level = static_cast<int>(std::lround((el_deg + 90.0f) / 10.0f));
    level = std::clamp(level, 0, SADIE3D_LEVELS - 1);
    // 层内方位数随层变化（极点 1，赤道 72）
    const int n = SADIE3D_AZ_COUNT[level];
    float az = std::fmod(az_deg, 360.0f);
    if (az < 0.0f) az += 360.0f;
    int ai = static_cast<int>(std::lround(az / (360.0f / n))) % n;
    const int idx = SADIE3D_LEVEL_OFFSET[level] + ai;
    if (idx != cur_idx_) {
      // 最近邻切表是硬切 → 后 180° 左右微动时 IR 在相邻格来回跳，产生咔哒。
      // 用 32 样本（0.67ms）把旧 IR 淡出、新 IR 淡入。
      old_idx_ = cur_idx_;
      cur_idx_ = idx;
      blend_ = kBlendLen;
    }
    cur_delay_l_ += (SADIE3D_ITD_L[cur_idx_] - cur_delay_l_) * 0.02f;
    cur_delay_r_ += (SADIE3D_ITD_R[cur_idx_] - cur_delay_r_) * 0.02f;
  }

  int sample_rate_ = 48000;
  bool bypass_ = false;
  float enabled_ = 0.0f;
  float target_az_ = 0.0f;
  float cur_az_ = 0.0f;
  float target_el_ = 0.0f;
  float cur_el_ = 0.0f;

  int pos_ = 0;
  float hist_[2 * kMaxDelay]{};

  int cur_idx_ = 0;
  int old_idx_ = 0;
  int blend_ = 0;      // 剩余交叉淡化样本（0 = 无淡化）

  float cur_delay_l_ = 0.0f;
  float cur_delay_r_ = 0.0f;

  bool fb_boost_ = false;
  vs::Biquad fb_l_, fb_r_;
};

}  // namespace sonicraft::dsp
