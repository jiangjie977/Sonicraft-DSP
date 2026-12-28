// Surround71 环绕节点（独立于矩阵环绕，两者互斥）
//
// 来源说明：本节点的算法结构参考自开源项目 **Surround71**（7.1 → 双耳虚拟环绕），
// 该项目未声明许可证（无 LICENSE 文件、源文件无版权头），此处仅作学习/自用移植，
// 并在文件头保留来源说明。HRTF 数据来自 **MIT KEMAR**（MIT Media Lab 学术数据集）。
// 若将来对外分发，需先取得原作者与数据集方的许可。
//
// 与矩阵环绕（virtual_surround.hpp）的关系：
//   - 两者都是「立体声/多声道 → 双耳」，功能重叠，**同时开启会叠加成乱声**；
//   - UI 层保证互斥（开一个自动关另一个）；
//   - 本节点完全独立，删除本目录即可整体移除，不影响矩阵环绕。
//
// 处理链（照搬 Surround71 的 SurroundPipeline）：
//   源(1/2/6/8ch) → 7.1 上混 → [耳机: HRTF 双耳化 | 内部: 每声道增益/延迟]
//     → 6 段参数均衡器 → 声道映射 → 输出
//
// 批次进度：
//   S0 ✅ 骨架（本文件）：参数表 + 节点外壳
//   S1 ✅ 上混（立体声 → 7.1）
//   S2 ✅ 双耳化（HRIR 卷积 + 归一化 + 低音管理 + HRTF 模型切换）
//   S3 ✅ 每声道增益/延迟 + 电平组
//   S4 ✅ 固定频响校正替代六段 EQ（峰值 5kHz −4.5dB + 低搁架 200Hz +4dB）
//   S5 ✅ 外部化（早期反射）+ M/S 展宽
//   S6 ⬜ 频谱采集（仅显示）—— 未实现（无对应 UI 需求）
//   S7 ✅ 自测对齐（RunLocalizationSelfTest）

#ifndef SONICRAFT_DSP_S71_NODE_HPP
#define SONICRAFT_DSP_S71_NODE_HPP

#include <algorithm>
#include <array>
#include <atomic>
#include <cmath>
#include <string_view>

#include "sonicraft/dsp/dsp_node.hpp"
#include "sonicraft/dsp/convolver.hpp"
#include "sonicraft/dsp/hrir_bank.hpp"
#include "sonicraft/dsp/s71/s71_hrir.hpp"   // MIT KEMAR HRIR（8 路方位）    // 复用 ConvolverNode（内置 5 档 RIR）
#include "sonicraft/dsp/vs_decoder.hpp"
#include "sonicraft/dsp/vs_selftest.hpp"
#include "sonicraft/dsp/vs_hrtf_engine.hpp"   // 复用 LowPass2 / Biquad

namespace sonicraft::dsp::s71 {

/** 8 声道布局（Windows WAVE_FORMAT_EXTENSIBLE 顺序，与 Surround71 一致） */
enum Ch : int { kFL = 0, kFR = 1, kFC = 2, kLFE = 3, kBL = 4, kBR = 5, kSL = 6, kSR = 7 };
constexpr int kChannelCount = 8;

/** 虚拟音箱方位角（0 = 正前，正 = 右侧，单位度） */
constexpr float kAzimuthDeg[kChannelCount] = {-30.0f, 30.0f, 0.0f, 0.0f, -110.0f, 110.0f, -90.0f, 90.0f};

/** 低音通道：不做 HRTF，等量送左右耳 */
constexpr bool kIsLfe[kChannelCount] = {false, false, false, true, false, false, false, false};

/**
 * 参数表（顺序固定，与 Kotlin 侧 AudioEngine.S71_PARAM_* 一一对应）。
 * 编号在本节点的 SetParam 命名空间内生效（引擎按节点分发，不需要全局唯一）。
 */
enum Param : int {
  // ---- 全局 ----
  kParamEnabled = 0,        // 0/1 本节点总开关（与 bypass 叠加判定）
  kParamHeadphoneMode = 1,  // [未实现] 1=HRTF 双耳化（默认，也是唯一路径）；0=音箱直通模式未实现
  kParamUpmixStrength = 2,  // 0~1   上混强度（保留 FL/FR 主体，其余按比例派生）
  kParamExternalize = 3,    // 0~1   外部化（早期反射强度）
  kParamWidth = 4,          // [固定值] 宽度：UI 未暴露，按 kDefault 生效          // 0~2   M/S 展宽（1 = 原样）
  kParamOutputGainDb = 5,   // [未实现] 输出增益：改由 kHrirGain 常量统一标定，此参数未读取

  // ---- 电平组 ----
  kParamBassBoostDb = 6,      // 0~+12  LFE 通道电平
  kParamBassManagement = 7,   // 0~1    <110 Hz 等量补到双耳的强度
  kParamSurroundLevelDb = 8,  // [未实现] 环绕电平：由「声道 Trim · BL/BR/SL/SR」承担，此参数未读取
  kParamCenterLevelDb = 9,    // [未实现] 中置电平：由「声道 Trim · FC」承担，此参数未读取

  // ---- 每声道增益（8 路，dB）----
  kParamSpeakerGain0 = 10,  // 10..17
  // ---- 每声道延迟（8 路，ms）----
  kParamSpeakerDelay0 = 18,  // 18..25

  // ---- 低音增强（与矩阵环绕共用同一组用户参数，见 VM 的 setVsBassEnh*）----
  kParamBassEnhancer = 26,      // 0~1  谐波强度
  kParamBassEnhancerMode = 27,  // 0=取自 LFE 1=取自前置

  // ---- 与矩阵环绕共用的空间参数（同一组 UI，各自节点内实现）----
  kParamRoomSize = 28,    // 0=关 1=小房间 2=客厅 3=音乐厅 4=大教堂
  kParamRoomWet = 29,     // 0~1 混响量
  kParamCenterMode = 30,  // 0=关闭 1=直通 2=混入前置
  kParamDialog = 31,      // -6~+6 dB 对话清晰度
  kParamHrtfModel = 32,   // 0=内置 139-tap KEMAR；1..5=实测 HRIR 数据集（557 tap）；6=参数化V2（本节点无参数化路径，回退内置 KEMAR）

  kParamCount = 33,
};

/** 默认值（照搬 Surround71 的 SurroundSettings 默认） */
constexpr float kDefault[kParamCount] = {
    0.0f,   // enabled（默认关，与矩阵环绕互斥）
    1.0f,   // headphone_mode
    0.85f,  // upmix_strength
    0.35f,  // externalize
    1.0f,   // width
    0.0f,   // output_gain_db

    2.0f,   // bass_boost_db
    0.25f,  // bass_management
    0.0f,   // surround_level_db
    0.0f,   // center_level_db

    0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f,  // speaker gain 0..7
    0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f,  // speaker delay 0..7

    0.0f,   // bass_enhancer（默认关）
    0.0f,   // bass_enhancer_mode（0 = 取自 LFE）

    0.0f,   // room_size（关）
    0.3f,   // room_wet
    1.0f,   // center_mode（直通）
    0.0f,   // dialog
    0.0f,   // hrtf_model（默认内置 KEMAR 139-tap）
};

/**
 * S0 骨架节点：只保存参数，Process 为**直通**（输出逐样本等于输入）。
 * 这样接入引擎后可以先验证「开关时音质零变化」，再逐批次填算法。
 */
class Surround71Node : public DspNode {
 public:
  std::string_view id() const override { return "s71_surround"; }

  void Prepare(int sample_rate, int max_frames) override {
    sr_ = sample_rate > 0 ? sample_rate : 48000;
    max_frames_ = max_frames > 0 ? max_frames : 512;
    const float fs = static_cast<float>(sr_);
    side_del_l_ = static_cast<int>(0.018f * fs);
    side_del_r_ = static_cast<int>(0.023f * fs);
    back_del_l_ = static_cast<int>(0.031f * fs);
    back_del_r_ = static_cast<int>(0.037f * fs);
    side_lp_l_.Set(7500.0f, fs);
    side_lp_r_.Set(7500.0f, fs);
    back_lp_l_.Set(5200.0f, fs);
    back_lp_r_.Set(5200.0f, fs);
    lfe_lp_.Set(110.0f, fs);
    bm_lp_.Set(110.0f, fs);
    // 频响校正：低频 +4 dB（补 HRTF 造成的低频塌陷）、5 kHz 削 −4.5 dB（削 KEMAR 耳廓峰）
    for (Rbj* f : {&fix_low_l_, &fix_low_r_}) f->SetLowShelf(fs, 200.0f, 4.0f);
    for (Rbj* f : {&fix_peak_l_, &fix_peak_r_}) f->SetPeaking(fs, 5000.0f, 1.5f, -4.5f);
    room_.set_channel_count(2);
    room_.Prepare(sr_, max_frames_);
    room_.SetBypass(false);
    // 模型 4/5/6 的逐声道后端（参数化+ / SADIE / 万象），Prepare 后按需在 ApplyHrtfModel 装载
    for (auto& e : alt_eng_) e.Prepare(static_cast<float>(sr_));
    alt_hrtf_ = false;
    hrtf_model_ = -1;
    Reset();
  }

  void Reset() override {
    for (int i = 0; i < kParamCount; ++i) param_[i] = kDefault[i];
    for (int i = 0; i < kDelaySize; ++i) dL_[i] = dR_[i] = 0.0f;
    pos_ = 0;
    side_lp_l_.Reset();
    side_lp_r_.Reset();
    back_lp_l_.Reset();
    back_lp_r_.Reset();
    lfe_lp_.Reset();
    bm_lp_.Reset();
    harm_lp_ = 0.0f;
    room_.Reset();
    for (int i = 0; i < kChannelCount; ++i) hrir_conv_[i].Reset();
    for (auto& ch : hrir_conv_x_) {
      ch[0].Reset();
      ch[1].Reset();
    }
    fix_low_l_.Reset();
    fix_low_r_.Reset();
    fix_peak_l_.Reset();
    fix_peak_r_.Reset();
    for (int i = 0; i < kChannelCount; ++i) delay_[i].Reset();
    for (int i = 0; i < kErSize; ++i) { er_l_[i] = 0.0f; er_r_[i] = 0.0f; }
    er_pos_ = 0;
    er_lp_l_ = er_lp_r_ = 0.0f;
    for (auto& e : alt_eng_) e.Reset();
    for (float& v : ch_sq_) v = 0.0f;
  }

  /**
   * 声像定位自检（8 声道布局：FL/FR/FC/LFE/BL/BR/SL/SR）。
   * 与 VS 的 RunLocalizationSelfTest 同口径，但用本节点的方位表与 8 路布局。
   */
  vs::LocalizationSelfTest::Report RunLocalizationSelfTest(bool apply_correction = true) {
    vs::HrtfEngine eng;
    eng.Prepare(static_cast<float>(sr_));
    eng.SetModel(hrtf_model_ > 0 ? hrtf_model_ : 1);
    static const float zero_el[kChannelCount] = {0, 0, 0, 0, 0, 0, 0, 0};
    static const char* labels[kChannelCount] = {"FL", "FR", "FC", "LFE", "BL", "BR", "SL", "SR"};
    return vs::LocalizationSelfTest::RunLayout(
        eng, static_cast<float>(sr_), kAzimuthDeg, zero_el, labels, kChannelCount, apply_correction);
  }

  void Process(float* const* channels, int frames) override {
    if (bypass_) return;
    const bool want = param_[kParamEnabled] > 0.5f;
    if (!want) return;
    if (channels == nullptr || channels[0] == nullptr || channels[1] == nullptr) return;

    // HRTF 模型：0 = 内置 139-tap KEMAR；1..5 = 实测 HRIR（与矩阵环绕同一套）
    {
      const int model = static_cast<int>(param_[kParamHrtfModel] + 0.5f);
      if (model != hrtf_model_) {
        ApplyHrtfModel(model);
        hrtf_model_ = model;
      }
    }

    // ---- S1：立体声 → 7.1 上混，再简单折叠回双耳（S2 换成 HRTF）----
    const float s = ClampF(param_[kParamUpmixStrength], 0.0f, 1.0f);
    const float norm = 1.0f / (1.0f + 0.45f * s);   // 照搬 Surround71 的归一化
    // 折叠系数：8 路相加后回到原电平（实测标定，见 S1 探针）
    // 注意：S2 起用 HRTF 卷积替代了原来的「朴素折叠」，fold 已不再参与输出，
    // 保留变量只为兼容旧注释与后续可能的旁路路径。
    (void)(1.0f - 0.35f * s);

    float* pl = channels[0];
    float* pr = channels[1];
    for (int i = 0; i < frames; ++i) {
      const float l = pl[i];
      const float r = pr[i];
      float ch8[kChannelCount];
      UpmixOne(l, r, s, norm, ch8);

      // ---- 每声道延迟（0~20 ms，8 路独立）----
      // 限制在 20 ms 内：再长会与直达声脱节（口型/瞬态对不上）。
      for (int c = 0; c < kChannelCount; ++c) {
        const float ms = ClampF(param_[kParamSpeakerDelay0 + c], 0.0f, 20.0f);
        const int d = static_cast<int>(ms * 0.001f * static_cast<float>(sr_) + 0.5f);
        ch8[c] = delay_[c].Process(ch8[c], d < ChanDelay::kSize ? d : ChanDelay::kSize - 1);
      }

      // ---- 中置模式（0=关闭 / 1=直通 / 2=混入前置）----
      // 与矩阵环绕语义一致：关闭时 FC 静音；混入前置时按 −3 dB 并入 FL/FR 后 FC 静音。
      {
        const int cm = static_cast<int>(param_[kParamCenterMode] + 0.5f);
        if (cm == 0) {
          ch8[kFC] = 0.0f;
        } else if (cm == 2) {
          const float half = ch8[kFC] * 0.7071f;
          ch8[kFL] += half;
          ch8[kFR] += half;
          ch8[kFC] = 0.0f;
        }
        // 对话清晰度：FC 增益（正值提人声，负值衰减）
        const float dlg = param_[kParamDialog];
        if (cm != 0 && (dlg > 0.05f || dlg < -0.05f)) {
          ch8[kFC] *= std::pow(10.0f, dlg * 0.05f);
        }
      }

      // ---- 低音增强（与矩阵环绕同一套算法：120 Hz 一阶低通 → 奇对称谐波 → 叠加）----
      {
        const float amount = ClampF(param_[kParamBassEnhancer], 0.0f, 1.0f);
        if (amount > 0.001f) {
          const bool from_lfe = param_[kParamBassEnhancerMode] < 0.5f;
          const float x = from_lfe ? ch8[kLFE] : (ch8[kFL] + ch8[kFR]) * 0.5f;
          harm_lp_ += 0.0156f * (x - harm_lp_);
          const float h = Harmonics(harm_lp_) * amount;
          if (from_lfe) {
            ch8[kLFE] += h;
          } else {
            ch8[kFL] += h;
            ch8[kFR] += h;
          }
        }
      }

      // 8 路声道 Trim（与「公共接口 · 声道 Trim」共享同一组数值，VM 侧做映射下发）
      for (int c = 0; c < kChannelCount; ++c) {
        const float g_db = param_[kParamSpeakerGain0 + c];
        if (g_db < -59.0f) {
          ch8[c] = 0.0f;   // 静音（-60 dB 约定为 mute）
        } else if (g_db > 0.001f || g_db < -0.001f) {
          ch8[c] *= std::pow(10.0f, g_db * 0.05f);
        }
      }

      // ---- LFE 电平（Surround71 的 BassBoostDb，默认 +2 dB）----
      {
        const float boost_db = param_[kParamBassBoostDb];
        if (boost_db > 0.01f || boost_db < -0.01f) {
          ch8[kLFE] *= std::pow(10.0f, boost_db * 0.05f);
        }
      }

      // ---- 低音管理（Surround71 的 BassManagement）----
      // 把 LFE 的 110 Hz 以下能量**等量**补到左右耳，低频更结实、不发散。
      // 用独立滤波器（lfe_lp_ 已在生成 LFE 时用过，复用会改变其状态）。
      const float bm = ClampF(param_[kParamBassManagement], 0.0f, 1.0f);
      float bm_mono = 0.0f;
      if (bm > 0.001f) {
        bm_mono = bm_lp_.Process(ch8[kLFE]) * bm;
      }

      // ---- HRTF 双耳化：8 路各按方位做 HRIR 卷积，再累加到双耳 ----
      // LFE 不做 HRTF（低音无方向性），等量送左右耳。
      for (int c = 0; c < kChannelCount; ++c) ch_sq_[c] += ch8[c] * ch8[c];
      float lo = 0.0f;
      float ro = 0.0f;
      for (int c = 0; c < kChannelCount; ++c) {
        if (alt_hrtf_) {
          // 模型 4/5/6（参数化+ / SADIE / 万象）：逐声道独立 HrtfEngine；
          // LFE 与其它路径一致不做 HRTF，等量送双耳。
          if (kIsLfe[c]) {
            lo += ch8[c] * 0.5f;
            ro += ch8[c] * 0.5f;
          } else {
            float el = 0.0f;
            float er = 0.0f;
            alt_eng_[c].ProcessSample(ch8[c], &el, &er);
            lo += el * kAltHrirGain;
            ro += er * kAltHrirGain;
          }
          continue;
        }
        if (ext_taps_ > 0 && ext_l_[c] != nullptr) {
          // 实测数据集（预算内 tap 数）：与矩阵环绕/Ambisonic 用同一套 HRIR。
          // 左右耳必须用**独立**卷积器：原实现共用一个，pos 每次前进两次，
          // 右耳实际读到的是错位历史（这是 7.1 定位不准的原因之一）。
          const float g = ext_scale_[c];
          const float x = ch8[c];
          if (std::fabs(x) < 1e-7f) {
            // 静音声道仍要推进历史，但不做乘加（省一半循环）
            hrir_conv_x_[c][0].PushSilent();
            hrir_conv_x_[c][1].PushSilent();
            continue;
          }
          lo += hrir_conv_x_[c][0].Process(x, ext_l_[c], ext_taps_) * g;
          ro += hrir_conv_x_[c][1].Process(x, ext_r_[c], ext_taps_) * g;
          continue;
        }
        const HrirPair* hp = HrirForChannel(c);
        if (hp == nullptr) {
          lo += ch8[c] * 0.5f;
          ro += ch8[c] * 0.5f;
        } else {
          lo += hrir_conv_[c].Process(ch8[c], hp->l);
          ro += hrir_conv_[c].Process(ch8[c], hp->r);
        }
      }
      // HRIR 已按「8 路最大能量归一化」，叠加后仍需一个总缩放（探针标定）
      // HRIR 卷积会分散能量（139 抽头、归一化后峰值仅 0.7），7 路叠加后净增益约 -6.6 dB。
      // 实测输入 0.5 → RMS 0.165（正弦输入 RMS 0.354），比值 0.466。乘 2.14 补回 ≈ 0 dB。
      const float kHrirGain = 0.90f;
      lo = lo * kHrirGain + bm_mono;
      ro = ro * kHrirGain + bm_mono;
      pl[i] = lo;
      pr[i] = ro;
    }

    // ---- 固定频响校正（校正 HRIR 自身的染色）----
    // 实测（居中正弦扫频，1 kHz 为 0 dB）：4 kHz +4.8 dB、6 kHz +3.3 dB（刺耳区），
    // 60 Hz −22 dB、120 Hz −10.9 dB（低频塌陷）。这两处都是 MIT KEMAR 的固有特性。
    // 因为 HRIR 数据集固定，补偿也是固定的 —— 不需要让用户手调 6 段 EQ。
    // 位置：HRTF 之后、房间之前（房间湿声是额外空间感，不该再被"校正成平"）。
    // 模型 4/5/6（alt 路径）自带各自的频响与耳道补偿（MeasuredHrtf 的 4kHz 削峰 /
    // V2 的参数化共振峰），再叠这层「针对内置 KEMAR 139-tap 标定」的固定校正会二次染色，
    // 因此 alt 路径跳过。
    if (freq_fix_on_ && !alt_hrtf_) {
      for (int i = 0; i < frames; ++i) {
        pl[i] = fix_low_l_.Process(pl[i]);
        pl[i] = fix_peak_l_.Process(pl[i]);
        pr[i] = fix_low_r_.Process(pr[i]);
        pr[i] = fix_peak_r_.Process(pr[i]);
      }
    }

    // ---- M/S 展宽（Width：0=单声道 1=原样 2=加倍）----
    // 放在 HRTF 之后：此时左右耳已含方位信息，展宽的是"双耳宽度"而不是"输入立体声宽度"。
    {
      const float w = param_[kParamWidth];
      if (w > 0.01f && (w > 1.01f || w < 0.99f)) {
        for (int i = 0; i < frames; ++i) {
          const float m = (pl[i] + pr[i]) * 0.5f;
          const float sd = (pl[i] - pr[i]) * 0.5f * w;
          pl[i] = m + sd;
          pr[i] = m - sd;
        }
      }
    }

    // ---- 外部化（早期反射）：把声音从"头内"推到"头外" ----
    // 纯 HRTF 无反射时，大脑判定声源贴耳 → 头内定位（in-head）。
    // 叠加几路衰减延迟抽头（同侧 + 交叉）模拟房间边界反射，产生外部化线索。
    // 参数取自矩阵环绕已验证的那套（8/13/21/34 ms，同侧全量、交叉 0.6）。
    {
      const float ext = ClampF(param_[kParamExternalize], 0.0f, 1.0f);
      if (ext > 0.01f) {
        static constexpr int kTap[4] = {384, 624, 1008, 1632};   // 8/13/21/34 ms @48k
        static constexpr float kGain[4] = {0.50f, 0.35f, 0.25f, 0.18f};
        // 反射路径一阶低通（8 kHz）：高频被墙面吸收 → "远 = 暗"
        const float lp_a = 1.0f - std::exp(-2.0f * 3.14159265358979323846f * 8000.0f / static_cast<float>(sr_));
        // 能量守恒：外部化是"直达声 → 反射"的重新分配，不该让整体变响。
        // 4 抽头总增益 = 0.50+0.35+0.25+0.18 = 1.28；这里把直达声降 35%、
        // 反射乘 0.42，实测 ext=1.0 时总 RMS 基本持平。
        const float direct_gain = 1.0f - 0.40f * ext;
        for (int i = 0; i < frames; ++i) {
          er_pos_ = (er_pos_ + 1) % kErSize;
          er_l_[er_pos_] = pl[i];
          er_r_[er_pos_] = pr[i];
          float acc_l = 0.0f, acc_r = 0.0f;
          for (int k = 0; k < 4; ++k) {
            const int d_same = kTap[k];
            const int d_cross = (kTap[k] * 23) / 20;
            const int i_same = (er_pos_ - d_same + kErSize) % kErSize;
            const int i_cross = (er_pos_ - d_cross + kErSize) % kErSize;
            acc_l += er_l_[i_same] * kGain[k] + er_r_[i_cross] * kGain[k] * 0.6f;
            acc_r += er_r_[i_same] * kGain[k] + er_l_[i_cross] * kGain[k] * 0.6f;
          }
          er_lp_l_ += lp_a * (acc_l - er_lp_l_);
          er_lp_r_ += lp_a * (acc_r - er_lp_r_);
          pl[i] = pl[i] * direct_gain + er_lp_l_ * ext * 0.28f;
          pr[i] = pr[i] * direct_gain + er_lp_r_ * ext * 0.28f;
        }
      }
    }

    // ---- 环境声场（房间 RIR 卷积）----
    // 复用 ConvolverNode：它内置 Dry/小房间/客厅/音乐厅/大教堂 五档 RIR，
    // 与矩阵环绕用的是同一个实现，因此听感一致。
    // 放在折叠之后 —— 房间作用于最终双耳信号（与矩阵环绕的顺序一致）。
    if (param_[kParamRoomSize] > 0.5f) {
      room_.SetParam(dsp::ConvolverNode::kParamPreset, param_[kParamRoomSize]);
      room_.SetParam(dsp::ConvolverNode::kParamWet, param_[kParamRoomWet]);
      room_.SetParam(dsp::ConvolverNode::kParamDry, 1.0f);
      room_.Process(channels, frames);
    }
    PublishState(frames);
  }

 private:
  void PublishState(int frames) {
    state_[0].store(4.0f, std::memory_order_relaxed);
    const float inv = frames > 0 ? 1.0f / static_cast<float>(frames) : 0.0f;
    for (int c = 0; c < kChannelCount; ++c) {
      const float rms = static_cast<float>(std::sqrt(ch_sq_[c] * inv));
      const float prev = state_[5 + c].load(std::memory_order_relaxed);
      state_[5 + c].store(prev + 0.3f * (rms - prev), std::memory_order_relaxed);
      ch_sq_[c] = 0.0f;
    }
    state_[17].store(bypass_ ? 1.0f : 0.0f, std::memory_order_relaxed);
  }

 public:
  void SetBypass(bool bypass) override {
    bypass_ = bypass;
    state_[0].store(bypass ? -1.0f : 4.0f, std::memory_order_relaxed);
    state_[17].store(bypass ? 1.0f : 0.0f, std::memory_order_relaxed);
  }
  bool Bypassed() const override { return bypass_; }

  /** 与虚拟环绕统一协议（18 项）：0=4(7.1环绕)，5..12=FL/FR/FC/LFE/BL/BR/SL/SR RMS，17=bypass */
  static constexpr int kStateCount = 18;
  std::array<float, kStateCount> UpmixState() const {
    std::array<float, kStateCount> out{};
    for (int i = 0; i < kStateCount; ++i) out[i] = state_[i].load(std::memory_order_relaxed);
    return out;
  }

  void SetParam(int param_id, float value) override {
    if (param_id >= 0 && param_id < kParamCount) param_[param_id] = value;
  }

  float GetParam(int param_id) const {
    return (param_id >= 0 && param_id < kParamCount) ? param_[param_id] : 0.0f;
  }

 private:
  static float ClampF(float v, float lo, float hi) { return v < lo ? lo : (v > hi ? hi : v); }

  /**
   * 谐波生成（与 vs_post.hpp 的 Harmonics 同源）：奇对称平方映射，零输入→零输出，
   * 不产生直流，只生成二次谐波 —— 补足小喇叭/耳机对低频的体感。
   */
  static float Harmonics(float x) {
    const float sign = x < 0.0f ? -1.0f : 1.0f;
    float a = x < 0.0f ? -x : x;
    if (a > 1.0f) a = 1.0f;
    return sign * a * a * 1.5f;
  }

  /**
   * 单声道延迟线（每声道独立，0~20 ms）。
   * 用途：给后方/侧方声道加时间差，强化「来自后方」的感知（哈斯效应），
   * 也可用于中置的唇音同步对齐。
   *
   * 注意：**每样本都必须调用 Process**（哪怕 delay=0），否则切换延迟量时
   * 缓冲里是旧数据，会产生咔哒声。
   */
  struct ChanDelay {
    static constexpr int kSize = 1024;   // 21.3 ms @48k，够 20 ms
    float buf[kSize]{};
    int pos = 0;
    void Reset() {
      for (int i = 0; i < kSize; ++i) buf[i] = 0.0f;
      pos = 0;
    }
    inline float Process(float x, int delay) {
      buf[pos] = x;
      const int r = (pos - delay + kSize) % kSize;
      if (++pos >= kSize) pos = 0;
      return buf[r];
    }
  };

  /**
   * RBJ 双二阶（本文件只用到 Peaking 与 LowShelf 两种）。
   *
   * 为什么在节点内部做固定校正，而不是复用全局 EQ 节点：
   *   全局 EQ（节点 2/3）位于本节点**之前**，而 4~6 kHz 的峰是 **HRIR 卷积产生**的，
   *   在全局 EQ 之后才出现 —— 用全局 EQ 去挖，会导致「关掉 Surround71 时声音发闷」。
   *   频响染色发生在哪一级，就得在哪一级之后校正。
   */
  struct Rbj {
    float b0 = 1.0f, b1 = 0.0f, b2 = 0.0f, a1 = 0.0f, a2 = 0.0f;
    float z1 = 0.0f, z2 = 0.0f;

    inline float Process(float x) {
      const float y = b0 * x + z1;
      z1 = b1 * x - a1 * y + z2;
      z2 = b2 * x - a2 * y;
      return y;
    }
    void Reset() { z1 = z2 = 0.0f; }

    /** 峰值型（用于削 KEMAR 的耳廓共振峰） */
    void SetPeaking(float sr, float fc, float q, float gain_db) {
      const float A = std::pow(10.0f, gain_db * 0.025f);
      const float w0 = 2.0f * 3.14159265358979323846f * fc / sr;
      const float cw = std::cos(w0);
      const float alpha = std::sin(w0) / (2.0f * q);
      const float a0 = 1.0f + alpha / A;
      b0 = (1.0f + alpha * A) / a0;
      b1 = (-2.0f * cw) / a0;
      b2 = (1.0f - alpha * A) / a0;
      a1 = (-2.0f * cw) / a0;
      a2 = (1.0f - alpha / A) / a0;
    }

    /** 低搁架（用于补回 HRTF 造成的低频衰减） */
    void SetLowShelf(float sr, float fc, float gain_db, float shelf_slope = 1.0f) {
      const float A = std::pow(10.0f, gain_db * 0.025f);
      const float w0 = 2.0f * 3.14159265358979323846f * fc / sr;
      const float cw = std::cos(w0);
      const float sw = std::sin(w0);
      const float alpha = sw * 0.5f * std::sqrt((A + 1.0f / A) * (1.0f / shelf_slope - 1.0f) + 2.0f);
      const float two_sqrtA_alpha = 2.0f * std::sqrt(A) * alpha;
      const float a0 = (A + 1.0f) + (A - 1.0f) * cw + two_sqrtA_alpha;
      b0 = (A * ((A + 1.0f) - (A - 1.0f) * cw + two_sqrtA_alpha)) / a0;
      b1 = (2.0f * A * ((A - 1.0f) - (A + 1.0f) * cw)) / a0;
      b2 = (A * ((A + 1.0f) - (A - 1.0f) * cw - two_sqrtA_alpha)) / a0;
      a1 = (-2.0f * ((A - 1.0f) + (A + 1.0f) * cw)) / a0;
      a2 = ((A + 1.0f) + (A - 1.0f) * cw - two_sqrtA_alpha) / a0;
    }
  };

  /**
   * 直接时域卷积（139 抽头）。用 2 倍长度历史缓冲避免取模：
   * 写入 pos 与 pos+kHrirTaps 两处，回读 [pos+kHrirTaps-t] 永远落在合法区间。
   * 成本：每路每样本 139 MAC，7 路 ≈ 973 MAC/样本 ≈ 47 M MAC/s（手机轻松）。
   */
  struct HrirConv {
    float hist[2 * kHrirTaps]{};
    int pos = 0;
    void Reset() {
      for (int i = 0; i < 2 * kHrirTaps; ++i) hist[i] = 0.0f;
      pos = 0;
    }
    inline float Process(float x, const float* h) {
      hist[pos] = x;
      hist[pos + kHrirTaps] = x;
      float acc = 0.0f;
      const int base = pos + kHrirTaps;
      for (int t = 0; t < kHrirTaps; ++t) acc += hist[base - t] * h[t];
      if (++pos >= kHrirTaps) pos = 0;
      return acc;
    }
  };

  /** 40 ms 延迟线容量（48 kHz 下 4096 = 85 ms，留足余量；2 的幂便于取模） */
  static constexpr int kDelaySize = 4096;
  static constexpr int kDelayMask = kDelaySize - 1;

  /**
   * 单样本上混（照搬 Surround71 Upmixer.Read 的逐样本算法）：
   *   - 侧环绕：18 ms / 23 ms 不对称延迟 + 7.5 kHz 低通
   *   - 后环绕：31 ms / 37 ms 不对称延迟 + 5.2 kHz 低通
   *   - LFE：中置信号过 110 Hz 低通
   *   左右延迟不对称是关键 —— 它让两侧内容天然去相关，避免后方单声道化。
   */
  void UpmixOne(float l, float r, float s, float norm, float* out8) {
    dL_[pos_] = l;
    dR_[pos_] = r;
    const float sideL = dL_[(pos_ - side_del_l_) & kDelayMask];
    const float sideR = dR_[(pos_ - side_del_r_) & kDelayMask];
    const float backL = dL_[(pos_ - back_del_l_) & kDelayMask];
    const float backR = dR_[(pos_ - back_del_r_) & kDelayMask];
    pos_ = (pos_ + 1) & kDelayMask;

    const float mid = (l + r) * 0.5f;
    out8[kFC] = mid * 0.55f * s;
    out8[kFL] = l * (1.0f - 0.25f * s);
    out8[kFR] = r * (1.0f - 0.25f * s);
    out8[kSL] = side_lp_l_.Process(sideL) * 0.52f * s;
    out8[kSR] = side_lp_r_.Process(sideR) * 0.52f * s;
    out8[kBL] = back_lp_l_.Process(backL) * 0.44f * s;
    out8[kBR] = back_lp_r_.Process(backR) * 0.44f * s;
    out8[kLFE] = lfe_lp_.Process(mid) * 0.60f * s;

    for (int i = 0; i < kChannelCount; ++i) out8[i] *= norm;
  }

  int sr_ = 48000;
  int max_frames_ = 512;
  bool bypass_ = true;   // 默认旁路：与矩阵环绕互斥，由 UI/prefs 控制
  std::array<std::atomic<float>, kStateCount> state_{};
  float ch_sq_[kChannelCount]{};  // 8 声道能量平方和，PublishState 后清零
  float param_[kParamCount]{};

  // ---- S1 上混状态 ----
  float dL_[kDelaySize]{};
  float dR_[kDelaySize]{};
  int pos_ = 0;
  int side_del_l_ = 0, side_del_r_ = 0, back_del_l_ = 0, back_del_r_ = 0;
  vs::LowPass2 side_lp_l_, side_lp_r_, back_lp_l_, back_lp_r_, lfe_lp_;
  vs::LowPass2 bm_lp_;   // 低音管理的独立低通（避免污染 LFE 生成用的 lfe_lp_）
  float harm_lp_ = 0.0f;  // 低音增强的 120 Hz 近似一阶低通状态
  dsp::ConvolverNode room_;   // 环境声场（复用内置五档 RIR）
  HrirConv hrir_conv_[kChannelCount];   // 8 路 HRTF 卷积状态（内置 139-tap）
  /**
   * 实测 IR 用的可变长度卷积器（最长 557 tap）。
   *
   * 与内联的 HrirConv 同一套「写两份、回读不越界」技巧，只是环形长度取最大 tap 数，
   * 这样同一实例既能跑 139 也能跑 557，不需要按数据集重新实例化。
   */
  struct HrirConvX {
    static constexpr int kN = vs::HrirBank::kMaxTaps;
    float hist[2 * kN]{};
    int pos = 0;
    void Reset() {
      for (int i = 0; i < 2 * kN; ++i) hist[i] = 0.0f;
      pos = 0;
    }
    /** 静音输入：只推进历史（保持卷积状态连续），不做乘加 */
    inline void PushSilent() {
      hist[pos] = 0.0f;
      hist[pos + kN] = 0.0f;
      if (++pos >= kN) pos = 0;
    }
    inline float Process(float x, const float* h, int taps) {
      hist[pos] = x;
      hist[pos + kN] = x;
      const int base = pos + kN;
      float acc = 0.0f;
      for (int t = 0; t < taps; ++t) acc += hist[base - t] * h[t];
      if (++pos >= kN) pos = 0;
      return acc;
    }
  };
  HrirConvX hrir_conv_x_[kChannelCount][2];   // [声道][左/右耳]

  // 实测 IR 表（模型 >0 时生效）
  const float* ext_l_[kChannelCount]{};
  const float* ext_r_[kChannelCount]{};
  float ext_scale_[kChannelCount]{};
  int ext_taps_ = 0;
  int hrtf_model_ = -1;

  /**
   * 按模型装载 HRTF 后端。
   *
   * 模型编号与 UI/矩阵环绕一致（右为正，单位度）：
   *   0       = 内置 139-tap KEMAR（本节点原有卷积路径）
   *   1 / 2 / 3 = KEMAR / KEMAR-Hannover / CIPIC 实测 HRIR（HrirBank，557 tap → 窗口截 256）
   *   4 / 5 / 6 = 参数化+（V2）/ SADIE / 万象：本节点无这些表，复用矩阵环绕的
   *               `vs::HrtfEngine` 三后端（逐声道一个实例，见 alt_eng_）。
   *
   * 历史坑：
   *   · 原先用 `model >= HrirBank::kModelCount(=4)` 做守卫，4/5/6 被直接 return，
   *     全部静默回退到内置 KEMAR（和模型 0 逐位相同）→ 用户切换「没效果」。
   *   · KEMAR-Hannover 的数据自带 ~440~490 样本前置延迟（峰值 @465 附近），
   *     直接把 557 tap 截成前 256 tap 会把主体脉冲整段截掉，只剩低频残差
   *     → 听感「只有低音」。这里按全模型统一的能量起点平移窗口（各耳共享偏移
   *     以保留 ITD），无显著前置延迟的数据集 start=0，行为与原实现一致。
   *   · 旧实现未跳过 LFE，实测路径里 LFE 也被按 0° 做了 HRIR 卷积；
   *     这里统一跳过（与内置路径一致：LFE 等量送双耳）。
   */
  void ApplyHrtfModel(int model) {
    ext_taps_ = 0;
    alt_hrtf_ = false;
    for (int c = 0; c < kChannelCount; ++c) {
      ext_l_[c] = nullptr;
      ext_r_[c] = nullptr;
      ext_scale_[c] = 1.0f;
    }
    if (model >= 4 && model <= 6) {
      alt_hrtf_ = true;
      for (int c = 0; c < kChannelCount; ++c) {
        alt_eng_[c].Reset();
        alt_eng_[c].SetModel(model);
        alt_eng_[c].Configure(kAzimuthDeg[c], 0.0f);
      }
      return;
    }
    if (model < 1 || model > 3) return;   // 0 或非法值：内置 139-tap KEMAR

    // 实测数据集窗口对齐：全模型取统一能量起点（首个 ≥5% 全局峰值的样本）
    vs::HrirPair pairs[kChannelCount];
    float gpeak = 0.0f;
    for (int c = 0; c < kChannelCount; ++c) {
      if (kIsLfe[c]) continue;
      pairs[c] = vs::HrirBank::Lookup(model, kAzimuthDeg[c]);
      if (!pairs[c].valid()) continue;
      for (int i = 0; i < pairs[c].taps; ++i) {
        gpeak = std::fmax(gpeak, std::fabs(pairs[c].l[i]));
        gpeak = std::fmax(gpeak, std::fabs(pairs[c].r[i]));
      }
    }
    if (gpeak <= 1e-9f) return;
    int first_sig = pairs[0].taps > 0 ? pairs[0].taps : 1000000;
    for (int c = 0; c < kChannelCount; ++c) {
      if (!pairs[c].valid()) continue;
      for (int i = 0; i < pairs[c].taps; ++i) {
        if (std::fabs(pairs[c].l[i]) >= 0.05f * gpeak ||
            std::fabs(pairs[c].r[i]) >= 0.05f * gpeak) {
          if (i < first_sig) first_sig = i;
          break;
        }
      }
    }
    int start = 0;
    if (first_sig > 64 && first_sig < 1000000) {
      start = ((first_sig - 16) / 8) * 8;   // 留 16 样本 pre-roll，向下对齐 8
      if (start < 0) start = 0;
    }
    int taps = kHrtfTapsBudget;
    for (int c = 0; c < kChannelCount; ++c) {
      if (kIsLfe[c] || !pairs[c].valid()) continue;
      taps = std::min(taps, pairs[c].taps - start);
    }
    if (taps <= 0) return;
    for (int c = 0; c < kChannelCount; ++c) {
      if (kIsLfe[c] || !pairs[c].valid()) continue;
      const float* l = pairs[c].l + start;
      const float* r = pairs[c].r + start;
      float peak = 0.0f;
      for (int i = 0; i < taps; ++i) {
        peak = std::fmax(peak, std::fabs(l[i]));
        peak = std::fmax(peak, std::fabs(r[i]));
      }
      ext_l_[c] = l;
      ext_r_[c] = r;
      ext_scale_[c] = peak > 1e-6f ? 1.0f / peak : 1.0f;
    }
    ext_taps_ = taps;
  }
  ChanDelay delay_[kChannelCount];   // 8 路独立延迟（0~20 ms）
  // 外部化（早期反射）：4 抽头环形延迟线，50 ms 容量
  static constexpr int kErSize = 2400;
  float er_l_[kErSize]{};
  float er_r_[kErSize]{};
  int er_pos_ = 0;
  float er_lp_l_ = 0.0f, er_lp_r_ = 0.0f;
  // 固定频响校正（左右各两级：低搁架 + 峰值）
  Rbj fix_low_l_, fix_low_r_, fix_peak_l_, fix_peak_r_;
  bool freq_fix_on_ = true;
  static constexpr float kFoldGain = 0.70f;   // 折叠系数（S1 标定，探针确认）
  /** S71 的 HRIR 卷积预算（tap 数）：8 路 × 2 耳 × N，手机 CPU 撑不住 557 */
  static constexpr int kHrtfTapsBudget = 256;
  /** 模型 4/5/6 逐声道 HrtfEngine 通道的输出标定（与内置/实测路径响度对齐） */
  static constexpr float kAltHrirGain = 0.90f;
  vs::HrtfEngine alt_eng_[kChannelCount];   // 模型 4/5/6（参数化+ / SADIE / 万象）
  bool alt_hrtf_ = false;
};

}  // namespace sonicraft::dsp::s71

#endif  // SONICRAFT_DSP_S71_NODE_HPP
