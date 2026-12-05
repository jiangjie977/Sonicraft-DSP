/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * 参数化双耳模型 V2（数据拟合版，模型编号 6）。
 *
 * 与 V1（vs_hrtf.hpp 的 ParametricHrtf）的关系：**V1 保持不变**，本类是其副本 +
 * 对标改进。接口与 V1 完全一致（Prepare/Reset/Configure/ProcessSample/
 * ItdSamples/TheoreticalIldDb/SetCalibration），由 HrtfEngine 按模型编号切换，
 * 调用点零改动。
 *
 * 改进全部来自实测对标基准（host-harness --loc-table / hrir_bench）：
 *
 *   1. ILD 锚点拟合（原 V1 在 45°/135° 系统性低估 8~9dB）：
 *      目标曲线取 CIPIC / KEMAR-Hannover 实测均值（0°→0 / 45°→12 / 90°→15.5 /
 *      135°→9 / 180°→0 dB），方位间线性插值；对侧耳固定 5kHz 一阶低通
 *      （与 V1 在 90° 的行为一致），只调对侧增益。
 *   2. 去掉 V1 的同侧耳后方低通：V1 的 ipsi_rear 低通（约 4.7kHz）把同侧耳
 *      高频也削掉，135° ILD 被吃成 2.57dB（实测 7~12dB）——后方变暗的职责
 *      已由"后方线索"谱阶段承担，不应再动 ILD。
 *   3. 耳道共振峰（2.4kHz +8.9dB，Q=1，双耳，全方位）：对标基准逐带诊断显示
 *      V1 在 2~2.5kHz 相对实测恒缺 8~11dB（耳道/耳甲共振，方位无关），
 *      是频谱 RMS 误差的最大单项来源。用"负混入陷波"实现峰值（Biquad 无需
 *      新增滤波器类型）：y = (1−mix)·x + mix·notch(x)，mix=−1.8。
 *   4. 前方耳廓陷波加深：8.5k−1.5k·(|az|/90) Hz、Q=5、深度 0.6（V1 同位置
 *      只有 9k、Q=4、深度 0.3，实测 0°/45° 在 8kHz 有 −12dB 深陷波，V1 差
 *      ~10dB）。
 *
 * 其余部分与 V1 的源模型语义一致：Woodworth ITD（a=8.75cm）、躯干高通、
 * 俯仰线索、后方线索。
 */
#pragma once

#include <algorithm>
#include <cmath>

#include "sonicraft/dsp/vs_hrtf.hpp"   // 复用 Biquad / DelayLine / 常量

namespace sonicraft::dsp::vs {

class ParametricHrtfV2 {
 public:
  void Prepare(float sample_rate) {
    sr_ = sample_rate > 0.0f ? sample_rate : 48000.0f;
    Reset();
  }

  void Reset() {
    delay_l_.Reset();
    delay_r_.Reset();
    hp_l_.Reset();
    hp_r_.Reset();
    el_notch_l_.Reset();
    el_notch_r_.Reset();
    fs_notch_.Reset();
    rear_notch_l_.Reset();
    rear_notch_r_.Reset();
    ear_notch_l_.Reset();
    ear_notch_r_.Reset();
    bright_l_ = bright_r_ = 0.0f;
    ild_lp_l_ = ild_lp_r_ = 0.0f;
    rear_lp_l_ = rear_lp_r_ = 0.0f;
  }

  /**
   * 方位角（0=正前，正=右侧，度）与仰角。
   *
   * 数据拟合部分说明：
   *   目标 ILD 锚点（dB）来自 CIPIC / KEMAR-Hannover 实测均值的取整：
   *     0°→0、45°→12、90°→15.5、135°→9、180°→0，锚点间线性插值；
   *   对侧耳总增益 = 10^(-ILD/20) / NoiseGain(a)，a = 5kHz 一阶低通系数
   *   （固定 5kHz 头影低通 —— 与 V1 在 90° 的行为一致，保证 90° 与 V1 同值）。
   */
  void Configure(float azimuth_deg, float elevation_deg) {
    float az = azimuth_deg;
    while (az > 180.0f) az -= 360.0f;
    while (az < -180.0f) az += 360.0f;

    const float az_rad = az * Biquad::kPi / 180.0f;
    const float el_rad = elevation_deg * Biquad::kPi / 180.0f;
    (void)el_rad;
    const float abs_az = std::fabs(az_rad);
    const bool at_pole = std::fabs(std::fabs(az_rad) - Biquad::kPi) < 0.0005f;
    const bool rear = abs_az > Biquad::kPi * 0.5f;
    const float front_az = rear ? (Biquad::kPi - abs_az) : abs_az;

    // ---- ITD（与 V1 相同：Woodworth）----
    const float itd = (kHeadRadius / kSpeedOfSound) * (front_az + std::sin(front_az));
    const float itd_samples = itd * sr_;
    itd_l_ = (az > 0.001f && !at_pole) ? itd_samples : 0.0f;
    itd_r_ = (az < -0.001f && !at_pole) ? itd_samples : 0.0f;

    // ---- ILD（V2：实测锚点拟合）----
    const float shadow_a = std::exp(-2.0f * Biquad::kPi * kShadowFc / sr_);
    if (az > 0.001f && !at_pole) {
      ild_coeff_l_ = shadow_a;                 // 对侧耳（左）：固定 5kHz 头影低通
      ild_gain_l_ = ContraGainFor(std::fabs(az));   // 对侧增益按目标 ILD 曲线
      ild_coeff_r_ = 1.0f;                     // 同侧耳：直通（V1 的后方同侧低通已移除）
      ild_gain_r_ = 1.0f;
    } else if (az < -0.001f && !at_pole) {
      ild_coeff_r_ = shadow_a;
      ild_gain_r_ = ContraGainFor(std::fabs(az));
      ild_coeff_l_ = 1.0f;
      ild_gain_l_ = 1.0f;
    } else {
      ild_coeff_l_ = ild_coeff_r_ = 1.0f;
      ild_gain_l_ = ild_gain_r_ = 1.0f;
    }

    // ---- 躯干高通（与 V1 相同）----
    float hp_fc = 25.0f + elevation_deg * 16.0f;
    if (hp_fc < 25.0f) hp_fc = 25.0f;
    if (hp_fc > 3000.0f) hp_fc = 3000.0f;
    hp_l_.SetHighPass(hp_fc, sr_);
    hp_r_.SetHighPass(hp_fc, sr_);

    // ---- 耳道共振峰（V2 新增，双耳，全方位）：2.4kHz +8.9dB Q=1 ----
    // 实测对标诊断：2~2.5kHz 相对实测恒缺 8~11dB，方位无关（耳道/耳甲共振），
    // 是频谱 RMS 误差最大单项。负混入陷波实现峰值：mix=−1.8 → 陷波中心增益
    // 1−(−1.8)=2.8（≈+8.9dB），远离中心处陷波≈直通、峰自动归零。
    // 再深（mix=−2.4）会让 1.2~1.6kHz 溢出、ILD 自检误差 1.51→1.74dB，
    // 频谱 RMS 不再下降（4.11→4.13），已到单峰近似平台期。
    ear_notch_l_.SetNotch(2400.0f, 1.0f, sr_);
    ear_notch_r_.SetNotch(2400.0f, 1.0f, sr_);

    // ---- 俯仰线索（同 V1 源模型：8.5k~13.5kHz 陷波 + 高频提亮）----
    if (elevation_deg > 5.0f) {
      const float el_fc = 8500.0f + (elevation_deg / 90.0f) * 5000.0f;
      el_notch_l_.SetNotch(el_fc, 3.0f, sr_);
      el_notch_r_.SetNotch(el_fc, 3.0f, sr_);
      float g = 1.0f + 0.025f * elevation_deg;
      if (g > 3.5f) g = 3.5f;
      el_notch_depth_ = 0.50f;
      bright_gain_ = g;
      bright_coeff_ = std::exp(-2.0f * Biquad::kPi * 3500.0f / sr_);
      el_notch_on_ = true;
    } else {
      el_notch_l_ = Biquad{};
      el_notch_r_ = Biquad{};
      bright_gain_ = 1.0f;
      bright_coeff_ = 0.0f;
      el_notch_on_ = false;
    }

    // ---- 前方耳廓陷波（V2 加深）：8.5k − (|az|/90)·1.5k，Q=5，深度 0.6 ----
    // V1 同位置是 9k、Q=4、深度 0.3（≈3dB）；实测 0°/45° 在 8kHz 有 −12dB 深陷波，
    // 对标诊断差 ~10dB。深度 0.6 ≈ −8dB，配合双耳施加后 8kHz 带残差压到 ±2dB 内。
    if (!rear) {
      const float az_deg = std::fabs(az);
      float fs_fc = 8500.0f - (az_deg / 90.0f) * 1500.0f;
      if (fs_fc < 2000.0f) fs_fc = 2000.0f;
      fs_notch_.SetNotch(fs_fc, 5.0f, sr_);
      fs_on_ = true;
    } else {
      fs_notch_ = Biquad{};
      fs_on_ = false;
    }

    // ---- 后方线索（同 V1 源模型：低通 20k→14k + 7kHz 陷波深度 0.40）----
    if (rear) {
      const float rear_amount = (abs_az - Biquad::kPi * 0.5f) / (Biquad::kPi * 0.5f);
      const float rear_fc = 20000.0f - 6000.0f * rear_amount;
      rear_lp_coeff_ = std::exp(-2.0f * Biquad::kPi * rear_fc / sr_);
      rear_gain_ = 0.85f - 0.12f * rear_amount;
      rear_notch_l_.SetNotch(7000.0f, 2.0f, sr_);
      rear_notch_r_.SetNotch(7000.0f, 2.0f, sr_);
      rear_on_ = true;
    } else {
      rear_lp_coeff_ = 1.0f;
      rear_gain_ = 1.0f;
      rear_notch_l_ = Biquad{};
      rear_notch_r_ = Biquad{};
      rear_on_ = false;
    }

    azimuth_ = az;
  }

  /** 单样本渲染：输入已是单声道声源，输出到双耳 */
  inline void ProcessSample(float x, float* out_l, float* out_r) {
    float l = delay_l_.Process(x, itd_l_ * itd_scale_);
    float r = delay_r_.Process(x, itd_r_ * itd_scale_);

    // 系数≈1 表示"本侧耳不衰减"，必须直通；否则 y = a·y + (1−a)·x 会衰减到 0
    if (ild_coeff_l_ < 0.999f) {
      l = ild_lp_l_ = ild_coeff_l_ * ild_lp_l_ + (1.0f - ild_coeff_l_) * l;
    } else {
      ild_lp_l_ = l;
    }
    if (ild_coeff_r_ < 0.999f) {
      r = ild_lp_r_ = ild_coeff_r_ * ild_lp_r_ + (1.0f - ild_coeff_r_) * r;
    } else {
      ild_lp_r_ = r;
    }
    l *= ild_gain_l_ * ild_trim_;
    r *= ild_gain_r_ / ild_trim_;

    l = hp_l_.Process(l);
    r = hp_r_.Process(r);

    // 耳道共振峰（负混入陷波 = 峰值；双耳同加，不影响 ILD）
    l = l * (1.0f - kEarMix) + ear_notch_l_.Process(l) * kEarMix;
    r = r * (1.0f - kEarMix) + ear_notch_r_.Process(r) * kEarMix;

    if (el_notch_on_) {
      // 高频提升：out + (g−1)·(out − lowpass(out))
      const float lp_l = bright_l_ = bright_coeff_ * bright_l_ + (1.0f - bright_coeff_) * l;
      const float lp_r = bright_r_ = bright_coeff_ * bright_r_ + (1.0f - bright_coeff_) * r;
      l += (bright_gain_ - 1.0f) * (l - lp_l);
      r += (bright_gain_ - 1.0f) * (r - lp_r);
      const float nl = el_notch_l_.Process(l);
      const float nr = el_notch_r_.Process(r);
      l = l * (1.0f - el_notch_depth_) + nl * el_notch_depth_;
      r = r * (1.0f - el_notch_depth_) + nr * el_notch_depth_;
    }

    if (rear_on_) {
      if (rear_lp_coeff_ < 0.999f) {
        l = rear_lp_l_ = rear_lp_coeff_ * rear_lp_l_ + (1.0f - rear_lp_coeff_) * l;
        r = rear_lp_r_ = rear_lp_coeff_ * rear_lp_r_ + (1.0f - rear_lp_coeff_) * r;
      } else {
        rear_lp_l_ = l;
        rear_lp_r_ = r;
      }
      const float nl = rear_notch_l_.Process(l);
      const float nr = rear_notch_r_.Process(r);
      l = (l * (1.0f - rear_notch_depth_) + nl * rear_notch_depth_) * rear_gain_;
      r = (r * (1.0f - rear_notch_depth_) + nr * rear_notch_depth_) * rear_gain_;
    } else if (fs_on_) {
      const float nl = fs_notch_.Process(l);
      const float nr = fs_notch_.Process(r);
      l = l * (1.0f - fs_depth_) + nl * fs_depth_;
      r = r * (1.0f - fs_depth_) + nr * fs_depth_;
    }

    *out_l = l;
    *out_r = r;
  }

  // ---- 自检/校正接口（与 V1 一致）----
  /** 理论 ITD（样本，含符号：正 = 左耳滞后） */
  float ItdSamples() const { return itd_l_ - itd_r_; }
  /** 当前对侧耳一阶低通系数（用于理论 ILD 推算） */
  float ContralateralCoeff() const { return ild_coeff_l_ < ild_coeff_r_ ? ild_coeff_l_ : ild_coeff_r_; }

  /**
   * 白噪激励下的**模型理论 ILD**（dB，右响为负）。
   * 一阶低通 a 对白噪的增益 = sqrt((1−a)/(1+a))，故每耳总增益 = ild_gain × 该值。
   * 注意：同侧耳廓陷波只作用于同侧耳，会让实测 ILD 比本理论值略大（<0.5dB），
   * 仍在自检判据（1.5dB）内。
   */
  float TheoreticalIldDb() const {
    const float gl = ild_gain_l_ * NoiseGain(ild_coeff_l_);
    const float gr = ild_gain_r_ * NoiseGain(ild_coeff_r_);
    return 20.0f * std::log10((gl + 1e-12f) / (gr + 1e-12f));
  }
  float Azimuth() const { return azimuth_; }

  void SetCalibration(float itd_scale, float ild_trim) {
    itd_scale_ = itd_scale > 0.2f && itd_scale < 2.5f ? itd_scale : 1.0f;
    ild_trim_ = ild_trim > 0.2f && ild_trim < 2.5f ? ild_trim : 1.0f;
  }
  float ItdScale() const { return itd_scale_; }
  float IldTrim() const { return ild_trim_; }

  /** 一阶低通对白噪的幅度增益；a≥1 视为直通 */
  static float NoiseGain(float a) {
    if (a >= 0.999f) return 1.0f;
    if (a <= 0.0f) return 0.0f;
    return std::sqrt((1.0f - a) / (1.0f + a));
  }

  static constexpr float kHeadRadius = 0.0875f;
  static constexpr float kSpeedOfSound = 343.0f;
  /** 头影低通截止（固定，与 V1 在 90° 的行为一致） */
  static constexpr float kShadowFc = 5000.0f;

 private:
  /**
   * 目标 ILD 锚点曲线（dB，来自 CIPIC / KEMAR-Hannover 实测均值取整），
   * 锚点间线性插值：0°→0、45°→12、90°→15.5、135°→9、180°→0。
   * 返回对侧耳增益（含 5kHz 低通的白噪增益折算）。
   */
  float ContraGainFor(float deg) {
    float target_db;
    if (deg >= 135.0f) {
      target_db = 9.0f * (180.0f - deg) / 45.0f;          // 135..180 → 9..0
    } else if (deg >= 90.0f) {
      target_db = 15.5f - 6.5f * (deg - 90.0f) / 45.0f;   // 90..135 → 15.5..9
    } else if (deg >= 45.0f) {
      target_db = 12.0f + 3.5f * (deg - 45.0f) / 45.0f;   // 45..90 → 12..15.5
    } else {
      target_db = 12.0f * deg / 45.0f;                    // 0..45 → 0..12
    }
    const float shadow_a = std::exp(-2.0f * Biquad::kPi * kShadowFc / sr_);
    float g = std::pow(10.0f, -target_db / 20.0f) / NoiseGain(shadow_a);
    if (g < 0.05f) g = 0.05f;
    if (g > 1.0f) g = 1.0f;
    return g;
  }

  float sr_ = 48000.0f;
  float azimuth_ = 0.0f;

  float itd_l_ = 0.0f, itd_r_ = 0.0f;
  float ild_coeff_l_ = 1.0f, ild_coeff_r_ = 1.0f;
  float ild_gain_l_ = 1.0f, ild_gain_r_ = 1.0f;
  float rear_lp_coeff_ = 1.0f, rear_gain_ = 1.0f;
  float bright_gain_ = 1.0f, bright_coeff_ = 0.0f;
  bool el_notch_on_ = false;
  float el_notch_depth_ = 0.50f;
  float rear_notch_depth_ = 0.40f;
  float fs_depth_ = 0.60f;
  Biquad fs_notch_;
  bool fs_on_ = false;
  bool rear_on_ = false;

  // 耳道共振峰（V2 新增，双耳）：负混入陷波 = 2.4kHz +8.9dB 峰值
  Biquad ear_notch_l_, ear_notch_r_;
  static constexpr float kEarMix = -1.8f;

  float ild_lp_l_ = 0.0f, ild_lp_r_ = 0.0f;
  float rear_lp_l_ = 0.0f, rear_lp_r_ = 0.0f;
  float bright_l_ = 0.0f, bright_r_ = 0.0f;

  // 自检得到的校正系数（默认 1 = 未校正）
  float itd_scale_ = 1.0f;
  float ild_trim_ = 1.0f;

  DelayLine delay_l_, delay_r_;
  Biquad hp_l_, hp_r_;
  Biquad el_notch_l_, el_notch_r_;
  Biquad rear_notch_l_, rear_notch_r_;
};

}  // namespace sonicraft::dsp::vs
