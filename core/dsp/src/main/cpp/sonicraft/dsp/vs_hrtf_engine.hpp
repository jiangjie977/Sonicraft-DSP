/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * 双耳渲染引擎：一套接口，三个后端。
 *
 *   后端 A（model = 0）：ParametricHrtf —— 参数化模型（ITD + ILD + 陷波），算力极低
 *   后端 B（model = 1..5）：MeasuredHrtf —— 实测 HRIR 卷积（557 tap），音色与定位以测量为准
 *   后端 C（model = 6）：ParametricHrtfV2 —— 参数化模型数据拟合版（ILD 锚点拟合 +
 *   同侧耳廓陷波，见 vs_hrtf_parametric_v2.hpp），算力与 A 同级
 *
 * 为什么做成一个壳而不是直接改调用方：定位自检、12 路渲染、校正写回都只依赖
 * Configure/ProcessSample/ItdSamples/TheoreticalIldDb/SetCalibration 这五个方法，
 * 统一后切换后端不需要改任何调用点，也方便 A/B 回退。
 */
#pragma once

#include "sonicraft/dsp/vs_hrtf.hpp"
#include "sonicraft/dsp/vs_hrtf_measured.hpp"
#include "sonicraft/dsp/vs_hrtf_parametric_v2.hpp"

namespace sonicraft::dsp::vs {

class HrtfEngine {
 public:
  /** 模型编号：0=参数化(原) 1..5=实测数据集 6=参数化V2（比 HrirBank 多一个 V2） */
  static constexpr int kModelCount = HrirBank::kModelCount + 3;   // 0~3 + 4(V2) + 5(SADIE) + 6(万象)

  void Prepare(float sample_rate) {
    sr_ = sample_rate;
    param_.Prepare(sample_rate);
    v2_.Prepare(sample_rate);
    measured_.Prepare(sample_rate);
    measured_.SetModel(model_);
    use_measured_ = (model_ >= 1 && model_ <= 5);
    use_v2_ = (model_ == 6);
    Configure(az_deg_, el_deg_);
  }

  void Reset() {
    param_.Reset();
    v2_.Reset();
    measured_.Reset();
  }

  /** 0 = 参数化(原)；1..3 = 实测数据集；4 = 参数化V2；5 = SADIE；6 = 万象 */
  void SetModel(int model) {
    const int m = (model >= 0 && model < kModelCount) ? model : 0;
    if (m == model_) return;
    model_ = m;
    measured_.SetModel((m >= 1 && m <= 3) ? m : ((m == 5 || m == 6) ? m : 0));
    use_measured_ = (m >= 1 && m <= 3) || m == 5 || m == 6;
    use_v2_ = (m == 4);
    Configure(az_deg_, el_deg_);   // 换后端后按当前方位重新装载
  }

  int Model() const { return model_; }
  bool UsingMeasured() const { return use_measured_; }
  bool UsingV2() const { return use_v2_; }
  const char* ModelName() const {
    if (model_ == 6) return "ParametricV2";
    if (model_ == 5) return "SADIE";
    if (model_ == 6) return "万象HRTF";
    return HrirBank::ModelName(model_);
  }

  /** 0=8 方位最近邻（现状） 1=高密度表（仅实测模型生效） */
  void SetDensity(bool high) {
    measured_.SetDensity(high);
    Configure(az_deg_, el_deg_);
  }
  bool HighDensity() const { return measured_.HighDensity(); }

  void Configure(float azimuth_deg, float elevation_deg) {
    az_deg_ = azimuth_deg;
    el_deg_ = elevation_deg;
    param_.Configure(azimuth_deg, elevation_deg);
    v2_.Configure(azimuth_deg, elevation_deg);
    measured_.Configure(azimuth_deg, elevation_deg);
  }

  inline void ProcessSample(float x, float* out_l, float* out_r) {
    if (use_measured_) {
      measured_.ProcessSample(x, out_l, out_r);
    } else if (use_v2_) {
      v2_.ProcessSample(x, out_l, out_r);
    } else {
      param_.ProcessSample(x, out_l, out_r);
    }
  }

  float ItdSamples() const {
    return use_measured_ ? measured_.ItdSamples() : (use_v2_ ? v2_.ItdSamples() : param_.ItdSamples());
  }
  float ItdScale() const {
    return use_measured_ ? measured_.ItdScale() : (use_v2_ ? v2_.ItdScale() : param_.ItdScale());
  }
  float TheoreticalIldDb() const {
    return use_measured_ ? measured_.TheoreticalIldDb()
                         : (use_v2_ ? v2_.TheoreticalIldDb() : param_.TheoreticalIldDb());
  }
  void SetCalibration(float itd_scale, float ild_trim) {
    param_.SetCalibration(itd_scale, ild_trim);
    v2_.SetCalibration(itd_scale, ild_trim);
    measured_.SetCalibration(itd_scale, ild_trim);
  }

  float IldTrim() const {
    return use_measured_ ? measured_.IldTrim() : (use_v2_ ? v2_.IldTrim() : param_.IldTrim());
  }
  /** 实测后端的卷积核长度（参数化后端返回 0），供诊断显示 */
  int Taps() const { return use_measured_ ? HrirBank::TapsOf(model_) : 0; }
  /** 当前实际装载的卷积核长度（density=1 时为 256，density=0 为 557） */
  int TapsActual() const { return use_measured_ ? measured_.Taps() : 0; }

 private:
  float sr_ = 48000.0f;
  float az_deg_ = 0.0f;
  float el_deg_ = 0.0f;
  int model_ = 0;
  bool use_measured_ = false;
  bool use_v2_ = false;

  ParametricHrtf param_;
  ParametricHrtfV2 v2_;
  MeasuredHrtf measured_;
};

}  // namespace sonicraft::dsp::vs
