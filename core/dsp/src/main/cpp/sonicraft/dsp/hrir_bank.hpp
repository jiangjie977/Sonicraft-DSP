/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * 实测 HRIR 数据集访问层。
 *
 * 四套公开学术数据集（KEMAR / KEMAR-Hannover / CIPIC / SADIE / 万象），
 * 每套 8 个水平方位（0/45/…/315°）× 左右耳 × 557 tap @48 kHz。
 *
 * 用途：耳机虚拟环绕的卷积核。模型编号与 UI 一一对应：
 *   0 = 参数化模型（无实测数据，走 ParametricHrtf）
 *   1 = KEMAR（MIT）
 *   2 = KEMAR-Hannover
 *   3 = CIPIC
 */
#pragma once

#include <cmath>

#include "sonicraft/dsp/hrir/hrir_cipic.hpp"
#include "sonicraft/dsp/hrir/hrir_cipic_elev.hpp"
#include "sonicraft/dsp/hrir/hrir_cipic_hd.hpp"
#include "sonicraft/dsp/hrir/hrir_kemar_hd.hpp"
#include "sonicraft/dsp/hrir/hrir_kemar.hpp"
#include "sonicraft/dsp/hrir/hrir_kemar_hannover.hpp"

namespace sonicraft::dsp::vs {

/** 一对双耳脉冲响应（原始数据，未做任何归一化） */
struct HrirPair {
  const float* l = nullptr;
  const float* r = nullptr;
  int taps = 0;
  bool valid() const { return l != nullptr && r != nullptr && taps > 0; }
};

/**
 * 高密度方位表（density=1 用）。与旧 8 方位表并存：
 * - az 是真实角度数组（非等距），l/r 是每方位左右耳 IR 指针表；
 * - 无高密度数据的模型（KEMAR-Hannover / CIPIC 以外）返回 nullptr，
 *   调用方回退到 8 方位表。
 */
struct HdTable {
  const float* az = nullptr;
  const float* const* l = nullptr;
  const float* const* r = nullptr;
  int az_count = 0;
  int taps = 0;
};

class HrirBank {
 public:
  static constexpr int kModelCount = 4;         // 0 参数化 + 3 实测
  static constexpr int kAzimuthCount = 8;
  static constexpr int kMaxTaps = 557;
  static constexpr float kAzimuthDeg[kAzimuthCount] = {
      0.0f, 45.0f, 90.0f, 135.0f, 180.0f, 225.0f, 270.0f, 315.0f,
  };

  /** 模型名（ASCII，供 JNI 直接返回，避免非 ASCII 字节问题） */
  static const char* ModelName(int model) {
    switch (model) {
      case 1: return "KEMAR";
      case 2: return "KEMAR-Hannover";
      case 3: return "CIPIC";
      default: return "Parametric";
    }
  }

  static bool IsValidModel(int model) { return model >= 0 && model < kModelCount; }

  static int TapsOf(int model) {
    switch (model) {
      case 1: return KEMAR_AZ_0_N;
      case 2: return KEMAR_HANNOVER_AZ_0_N;
      case 3: return CIPIC_AZ_0_N;
      default: return 0;
    }
  }

  /**
   * 取**最近方位**的实测 IR。
   *
   * 为什么用最近而不是插值：解码扬声器正好落在 45° 网格上（0/45/…/315），
   * 与数据集方位一一对应，不需要插值；用插值反而会把两侧 IR 的 ITD 平均掉。
   */
  static HrirPair Lookup(int model, float azimuth_deg) {
    // ① 方位约定各数据集不一致，必须按模型换算成「项目方位（右为正）」再查表：
    //    - KEMAR：数据是「左为正」（az=90° 实测 L 耳更响、峰值更早），查表前取负；
    //    - KEMAR-Hannover / CIPIC：数据是「右为正」（az=90° 实测 R 耳更响、峰值更早），
    //      直接查。**不能统一取负** —— 否则这两个模型的左右声像整体翻转
    //      （真实数据实测，见 harness 的 handedness 断言）。
    //
    // ② 左右对称性由**数据侧**保证：
    //    - 5 套水平数据本身左右差异仅 0.1~0.9 样本，落在自检判据（1.5）之内；
    //    - CIPIC 仰角数据在生成时就强制以右侧为准做镜像（见 hrir_cipic_elev.hpp）。
    //    运行时**不要**再做左右交换：那等于把左侧方向的左右耳对调，
    //    ITD/ILD 符号会整体翻反（实测踩过：handedness 由 OK 变 FAIL）。
    const float data_az = (model == 1) ? -azimuth_deg : azimuth_deg;
    const int idx = NearestIndex(data_az);
    return PickByIndex(model, idx);
  }

  /** 高密度表（density=1）；无数据的模型返回 nullptr */
  static const HdTable* HdTableFor(int model) {
    static const HdTable kKemar{KEMAR_HD_AZ, KEMAR_HD_L, KEMAR_HD_R, KEMAR_HD_AZ_COUNT, KEMAR_HD_TAPS};
    static const HdTable kCipic{CIPIC_HD_AZ, CIPIC_HD_L, CIPIC_HD_R, CIPIC_HD_AZ_COUNT, CIPIC_HD_TAPS};
    switch (model) {
      case 1: return &kKemar;
      case 3: return &kCipic;
      default: return nullptr;
    }
  }

  /**
   * density=1 的最近邻查表。
   *
   * 坐标系：高密度表统一为「右为正」（az>0 = 右，与项目约定一致），
   * 因此**不做镜像**——这与旧 8 方位表（历史数据左为正，Lookup 需取负）不同。
   * 实测：KEMAR az=45° ILD=-11.3（右响）、CIPIC az=+45° ILD=-13.0（右响），
   * 两个数据集都是右为正。
   *
   * 注意边界：
   * - KEMAR_HD 是完整 72 方位（0~355，5° 步进），全 360° 覆盖；
   * - CIPIC_HD 只覆盖 ±80°（25 方位），查询正后方时会被钳到最近边界（±80°）——
   *   这是 CIPIC 数据集本身没有后方数据的限制，属已知行为。
   * - 插值留给调用方（HrtfEngine）做，这里只提供最近邻。
   */
  static HrirPair LookupHd(int model, float azimuth_deg) {
    const HdTable* t = HdTableFor(model);
    if (t == nullptr) return {};
    float az = std::fmod(azimuth_deg, 360.0f);
    if (az > 180.0f) az -= 360.0f;   // 归一化到 -180~180（与高密度表的方位口径一致）
    int best = 0;
    float best_d = 1e9f;
    for (int i = 0; i < t->az_count; ++i) {
      // 环形距离：先对差值取 fmod 再折叠。注意 az 是 -180~180、表是 0~360，
      // 直接 |az - taz| 可能得到 400 这类值，360-d 会变成负数（曾致 -45° 选到 355°）。
      float d = std::fmod(std::fabs(az - t->az[i]), 360.0f);
      if (d > 180.0f) d = 360.0f - d;
      if (d < best_d) { best_d = d; best = i; }
    }
    return {t->l[best], t->r[best], t->taps};
  }

  /** 按数据集索引取一对 IR（不含方位镜像逻辑） */
  static HrirPair PickByIndex(int model, int idx) {
    switch (model) {
      case 1:
        return Pick<KEMAR_AZ_0_L, KEMAR_AZ_0_R, KEMAR_AZ_0_N,
                    KEMAR_AZ_45_L, KEMAR_AZ_45_R, KEMAR_AZ_45_N,
                    KEMAR_AZ_90_L, KEMAR_AZ_90_R, KEMAR_AZ_90_N,
                    KEMAR_AZ_135_L, KEMAR_AZ_135_R, KEMAR_AZ_135_N,
                    KEMAR_AZ_180_L, KEMAR_AZ_180_R, KEMAR_AZ_180_N,
                    KEMAR_AZ_225_L, KEMAR_AZ_225_R, KEMAR_AZ_225_N,
                    KEMAR_AZ_270_L, KEMAR_AZ_270_R, KEMAR_AZ_270_N,
                    KEMAR_AZ_315_L, KEMAR_AZ_315_R, KEMAR_AZ_315_N>(idx);
      case 2:
        return Pick<KEMAR_HANNOVER_AZ_0_L, KEMAR_HANNOVER_AZ_0_R, KEMAR_HANNOVER_AZ_0_N,
                    KEMAR_HANNOVER_AZ_45_L, KEMAR_HANNOVER_AZ_45_R, KEMAR_HANNOVER_AZ_45_N,
                    KEMAR_HANNOVER_AZ_90_L, KEMAR_HANNOVER_AZ_90_R, KEMAR_HANNOVER_AZ_90_N,
                    KEMAR_HANNOVER_AZ_135_L, KEMAR_HANNOVER_AZ_135_R, KEMAR_HANNOVER_AZ_135_N,
                    KEMAR_HANNOVER_AZ_180_L, KEMAR_HANNOVER_AZ_180_R, KEMAR_HANNOVER_AZ_180_N,
                    KEMAR_HANNOVER_AZ_225_L, KEMAR_HANNOVER_AZ_225_R, KEMAR_HANNOVER_AZ_225_N,
                    KEMAR_HANNOVER_AZ_270_L, KEMAR_HANNOVER_AZ_270_R, KEMAR_HANNOVER_AZ_270_N,
                    KEMAR_HANNOVER_AZ_315_L, KEMAR_HANNOVER_AZ_315_R, KEMAR_HANNOVER_AZ_315_N>(idx);
      case 3:
        return Pick<CIPIC_AZ_0_L, CIPIC_AZ_0_R, CIPIC_AZ_0_N,
                    CIPIC_AZ_45_L, CIPIC_AZ_45_R, CIPIC_AZ_45_N,
                    CIPIC_AZ_90_L, CIPIC_AZ_90_R, CIPIC_AZ_90_N,
                    CIPIC_AZ_135_L, CIPIC_AZ_135_R, CIPIC_AZ_135_N,
                    CIPIC_AZ_180_L, CIPIC_AZ_180_R, CIPIC_AZ_180_N,
                    CIPIC_AZ_225_L, CIPIC_AZ_225_R, CIPIC_AZ_225_N,
                    CIPIC_AZ_270_L, CIPIC_AZ_270_R, CIPIC_AZ_270_N,
                    CIPIC_AZ_315_L, CIPIC_AZ_315_R, CIPIC_AZ_315_N>(idx);
      default:
        return {};
    }
  }

  /**
   * 仰角 ≥10° 时取 CIPIC 的**真实仰角** IR（8 个方向：±30/±45/±110/±135 @35°）。
   *
   * 为什么单独一套：水平面的 5 套数据只有仰角 0，上方扬声器只能靠陷波假装。
   * CIPIC 的仰角匹配误差实测 ≤4.9°（±30 为 0.9°，±45/±135 为 0.5°）。
   *
   * 注意：这套数据**自带真实 ILD**（±10~15 dB），调用方不应再叠加头影补偿。
   */
  static HrirPair LookupElevation(float azimuth_deg, float elevation_deg) {
    if (std::fabs(elevation_deg) < 10.0f) return {};
    constexpr float kDeg = 3.14159265358979f / 180.0f;
    int best = -1;
    float best_d = 1e9f;
    for (int i = 0; i < hrir::kCipicElevDirections; ++i) {
      const hrir::CipicElevDir& d = hrir::kCipicElevDirs[i];
      float d_az = std::fabs(AngDiff(azimuth_deg, d.az_deg)) * std::cos(elevation_deg * kDeg);
      float d_el = std::fabs(elevation_deg - d.el_deg);
      const float dist = std::sqrt(d_az * d_az + d_el * d_el);
      if (dist < best_d) {
        best_d = dist;
        best = i;
      }
    }
    if (best < 0) return {};
    return {hrir::kCipicElevDirs[best].l, hrir::kCipicElevDirs[best].r, hrir::kCipicElevTaps};
  }

  /** 有符号角差（−180..180） */
  static float AngDiff(float a, float b) {
    float d = std::fmod(a - b, 360.0f);
    if (d > 180.0f) d -= 360.0f;
    if (d < -180.0f) d += 360.0f;
    return d;
  }

  /** 方位 → 最近数据集索引（0..7）；az 允许任意实数（内部归一化到 0..360） */
  static int NearestIndex(float azimuth_deg) {
    float az = std::fmod(azimuth_deg, 360.0f);
    if (az < 0.0f) az += 360.0f;
    int best = 0;
    float best_d = 1e9f;
    for (int i = 0; i < kAzimuthCount; ++i) {
      float d = std::fabs(az - kAzimuthDeg[i]);
      if (d > 180.0f) d = 360.0f - d;   // 环形距离
      if (d < best_d) {
        best_d = d;
        best = i;
      }
    }
    return best;
  }

  /**
   * 从 IR 现场测量 ITD（样本，正 = 右耳滞后）。
   *
   * 为什么要测：实测 IR 的时延已经包含在数据里，自检需要拿它当"期望值"，
   * 不能再用 Woodworth 公式估算（各数据集的假头尺寸不同）。
   * 方法：双耳互相关在 ±64 样本内取峰，抛物线插值到亚样本。
   */
  static float MeasuredItdSamples(const HrirPair& ir) {
    if (!ir.valid()) return 0.0f;
    constexpr int kMaxLag = 64;
    double best = -1e30;
    int best_lag = 0;
    double corr[2 * kMaxLag + 1] = {};
    const int n = ir.taps;
    for (int lag = -kMaxLag; lag <= kMaxLag; ++lag) {
      double acc = 0.0;
      const int lo = lag > 0 ? lag : 0;
      const int hi = lag < 0 ? n + lag : n;
      for (int i = lo; i < hi; i += 2) {   // 隔点取样，够用且省一半
        acc += static_cast<double>(ir.r[i]) * static_cast<double>(ir.l[i - lag]);
      }
      corr[lag + kMaxLag] = acc;
      if (acc > best) {
        best = acc;
        best_lag = lag;
      }
    }
    double delta = 0.0;
    const int idx = best_lag + kMaxLag;
    if (idx > 0 && idx < 2 * kMaxLag) {
      const double y0 = corr[idx - 1], y1 = corr[idx], y2 = corr[idx + 1];
      const double den = y0 - 2.0 * y1 + y2;
      if (std::fabs(den) > 1e-20) delta = 0.5 * (y0 - y2) / den;
    }
    return static_cast<float>(best_lag) + static_cast<float>(delta);
  }

  /** 从 IR 测量 ILD（dB，正 = 左耳更响） */
  static float MeasuredIldDb(const HrirPair& ir) {
    if (!ir.valid()) return 0.0f;
    double e_l = 0.0, e_r = 0.0;
    for (int i = 0; i < ir.taps; ++i) {
      e_l += static_cast<double>(ir.l[i]) * ir.l[i];
      e_r += static_cast<double>(ir.r[i]) * ir.r[i];
    }
    e_l += 1e-20;
    e_r += 1e-20;
    return static_cast<float>(10.0 * std::log10(e_l / e_r));
  }

 private:
  template <const float* A0L, const float* A0R, int A0N,
            const float* A1L, const float* A1R, int A1N,
            const float* A2L, const float* A2R, int A2N,
            const float* A3L, const float* A3R, int A3N,
            const float* A4L, const float* A4R, int A4N,
            const float* A5L, const float* A5R, int A5N,
            const float* A6L, const float* A6R, int A6N,
            const float* A7L, const float* A7R, int A7N>
  static HrirPair Pick(int idx) {
    switch (idx) {
      case 0: return {A0L, A0R, A0N};
      case 1: return {A1L, A1R, A1N};
      case 2: return {A2L, A2R, A2N};
      case 3: return {A3L, A3R, A3N};
      case 4: return {A4L, A4R, A4N};
      case 5: return {A5L, A5R, A5N};
      case 6: return {A6L, A6R, A6N};
      default: return {A7L, A7R, A7N};
    }
  }
};

}  // namespace sonicraft::dsp::vs
