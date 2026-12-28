/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */
#pragma once

#include <algorithm>
#include <array>
#include <atomic>
#include <cmath>
#include <cstdio>
#include <string>
#include <string_view>

#include "sonicraft/dsp/dsp_node.hpp"

namespace sonicraft::dsp::ambi51 {

inline int g_sample_rate = 48000;

struct Biquad_ {
    float b0 = 1.0f, b1 = 0.0f, b2 = 0.0f;
    float a1 = 0.0f, a2 = 0.0f;
    float z1 = 0.0f, z2 = 0.0f;
};

inline void biquad_reset(Biquad_& b) {
    b.z1 = 0.0f;
    b.z2 = 0.0f;
}

inline void biquad_set_lp(Biquad_& b, float fc, float q) {
    const double w0 = 6.283185307179586 * fc / static_cast<double>(g_sample_rate);
    const double alpha = std::sin(w0) / (2.0 * q);
    const double cw = std::cos(w0);
    const double a0 = 1.0 + alpha;
    b.b0 = static_cast<float>((1.0 - cw) * 0.5 / a0);
    b.b1 = static_cast<float>((1.0 - cw) / a0);
    b.b2 = b.b0;
    b.a1 = static_cast<float>((-2.0 * cw) / a0);
    b.a2 = static_cast<float>((1.0 - alpha) / a0);
}

inline float biquad_process(Biquad_& b, float x) {
    const float y = b.b0 * x + b.z1;
    b.z1 = b.b1 * x - b.a1 * y + b.z2;
    b.z2 = b.b2 * x - b.a2 * y;
    return y;
}

// ===== 用户可调参数 =====
inline float surround_strength = 0.8f;
inline float width = 1.0f;
inline float center_focus = 1.0f;

// ===== Ambisonics 16通道状态 =====
static float ambi[16];

// ===== 上混延迟线（提取环绕声） =====
static float upmix_delayL[4096];
static float upmix_delayR[4096];
static int upmix_idx;

// ===== 串扰消除延迟线 =====
static float cross_delayL[2048];
static float cross_delayR[2048];
static int cross_idx;

// ===== 低通滤波器（用于LFE提取） =====
static Biquad_ lpf_lfe;

// ===== 5.1 → 4阶Ambisonics 编码矩阵 (SN3D归一化) =====
// 输入顺序: L, R, C, LFE, SL, SR
static const float kEnc[16][6] = {
    // W   (0阶, 全向)
    {0.7071f, 0.7071f, 0.7071f, 0.0f,    0.7071f, 0.7071f},
    // Y   (1阶, 前后)
    {0.5774f,-0.5774f, 0.0f,    0.0f,    0.8165f,-0.8165f},
    // Z   (1阶, 上下) - 5.1无高度
    {0.0f,    0.0f,    0.0f,    0.0f,    0.0f,    0.0f   },
    // X   (1阶, 左右)
    {0.5774f, 0.5774f, 0.0f,    0.0f,   -0.2887f,-0.2887f},
    // V   (2阶)
    {0.0f,    0.0f,    0.0f,    0.0f,    0.0f,    0.0f   },
    // T   (2阶)
    {0.0f,    0.0f,    0.0f,    0.0f,    0.0f,    0.0f   },
    // R   (2阶, 左右扩展)
    {0.5f,    0.5f,    0.0f,    0.0f,    0.25f,   0.25f  },
    // S   (2阶)
    {0.0f,    0.0f,    0.0f,    0.0f,    0.0f,    0.0f   },
    // U~P (3-4阶, 5.1信号中均为0)
    {0.0f,    0.0f,    0.0f,    0.0f,    0.0f,    0.0f   },
    {0.0f,    0.0f,    0.0f,    0.0f,    0.0f,    0.0f   },
    {0.0f,    0.0f,    0.0f,    0.0f,    0.0f,    0.0f   },
    {0.0f,    0.0f,    0.0f,    0.0f,    0.0f,    0.0f   },
    {0.0f,    0.0f,    0.0f,    0.0f,    0.0f,    0.0f   },
    {0.0f,    0.0f,    0.0f,    0.0f,    0.0f,    0.0f   },
    {0.0f,    0.0f,    0.0f,    0.0f,    0.0f,    0.0f   },
    {0.0f,    0.0f,    0.0f,    0.0f,    0.0f,    0.0f   }
};

// ===== 4阶Ambisonics → 立体声 解码矩阵 =====
static const float kDec[2][16] = {
    // 左耳 (W, Y, Z, X, V, T, R, S, U, Q, O, M, K, L, N, P)
    {0.7071f,  0.5774f,  0.0f,  0.5774f,  0.0f,  0.0f,  -0.65f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f},
    // 右耳
    {0.7071f, -0.5774f,  0.0f,  0.5774f,  0.0f,  0.0f, -0.65f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f,  0.0f}
};

// ===== 串扰消除系数 =====
constexpr float kCrossDry = 0.65f;
constexpr float kCrossWet = 0.35f;
constexpr int kCrossDelay = 10;  // samples @48kHz ≈ 0.21ms

// ===== 上混延迟参数（Haas效应） =====
constexpr int kSurroundDelayL = 480;  // 10ms @48kHz
constexpr int kSurroundDelayR = 540;  // 11.25ms @48kHz

// ===== 初始化 =====
inline void initState(float strength, float w, float c) {
    int i;

    surround_strength = strength;
    width = w;
    center_focus = c;

    // 重置Ambisonics状态
    for (i = 0; i < 16; i++) {
        ambi[i] = 0.0f;
    }

    // 重置上混延迟线
    for (i = 0; i < 4096; i++) {
        upmix_delayL[i] = 0.0f;
        upmix_delayR[i] = 0.0f;
    }
    upmix_idx = 0;

    // 重置串扰消除延迟线
    for (i = 0; i < 2048; i++) {
        cross_delayL[i] = 0.0f;
        cross_delayR[i] = 0.0f;
    }
    cross_idx = 0;

    // 初始化LFE低通滤波器 (120Hz)
    lpf_lfe = Biquad_{};
    biquad_reset(lpf_lfe);
    biquad_set_lp(lpf_lfe, 120.0f, 0.7071f);
}

// ===== 立体声上混 → 虚拟5.1 =====
inline void upmixStereoTo51(float inL, float inR, float out[6]) {
    float mid, side;
    float surroundL, surroundR;
    float center, lfe;
    int idxL, idxR;

    // 1. M/S分解
    mid = (inL + inR) * 0.5f;
    side = (inL - inR) * 0.5f;

    // 2. 提取环绕声（延迟 + 衰减）
    upmix_delayL[upmix_idx] = side * 0.8f;
    upmix_delayR[upmix_idx] = -side * 0.8f;
    upmix_idx = (upmix_idx + 1) % 4096;

    idxL = (upmix_idx - kSurroundDelayL + 4096) % 4096;
    idxR = (upmix_idx - kSurroundDelayR + 4096) % 4096;

    surroundL = upmix_delayL[idxL] * surround_strength;
    surroundR = upmix_delayR[idxR] * surround_strength;

    // 3. 中置提取（mid信号为主）
    center = mid * 0.8f * center_focus;

    // 4. LFE提取（低通滤波后的mid）
    lfe = biquad_process(lpf_lfe, mid) * 0.3f;

    // 5. 构建5.1信号
    out[0] = inL * 0.6f + side * 0.2f;  // L
    out[1] = inR * 0.6f - side * 0.2f;  // R
    out[2] = center;                    // C
    out[3] = lfe;                       // LFE
    out[4] = surroundL;                 // SL
    out[5] = surroundR;                 // SR
}

// ===== 5.1 → 16通道Ambisonics编码 =====
inline void encode51(const float* in) {
    float L, R, C, LFE, SL, SR;
    int ch;

    L = in[0];
    R = in[1];
    C = in[2];
    LFE = in[3];
    SL = in[4];
    SR = in[5];

    for (ch = 0; ch < 16; ch++) {
        ambi[ch] = kEnc[ch][0] * L + kEnc[ch][1] * R + kEnc[ch][2] * C +
                   kEnc[ch][4] * SL + kEnc[ch][5] * SR;
        if (ch == 0) {
            ambi[ch] += LFE * 0.5f;  // W通道加LFE
        }
    }
}

// ===== Ambisonics解码 + 串扰消除 =====
inline void decodeAndCrossfeed(float* outL, float* outR) {
    float rawL, rawR;
    float mid, side;
    float delayedL, delayedR;
    int ch;

    // 1. Ambisonics解码
    rawL = 0.0f;
    rawR = 0.0f;
    for (ch = 0; ch < 16; ch++) {
        rawL += kDec[0][ch] * ambi[ch];
        rawR += kDec[1][ch] * ambi[ch];
    }

    // 2. 宽度控制（M/S处理）
    mid = (rawL + rawR) * 0.5f;
    side = (rawL - rawR) * 0.5f * width;
    rawL = mid + side;
    rawR = mid - side;

    // 3. 串扰消除
    delayedL = cross_delayL[(cross_idx - kCrossDelay + 2048) % 2048];
    delayedR = cross_delayR[(cross_idx - kCrossDelay + 2048) % 2048];

    cross_delayL[cross_idx] = rawL;
    cross_delayR[cross_idx] = rawR;
    cross_idx = (cross_idx + 1) % 2048;

    *outL = kCrossDry * rawL + kCrossWet * delayedR;
    *outR = kCrossDry * rawR + kCrossWet * delayedL;
}

}  // namespace sonicraft::dsp::ambi51

namespace sonicraft::dsp {

/** 立体声 → 虚拟 5.1 → Ambisonics 解码 → 耳机串扰消除节点。 */
class Ambi51Node : public DspNode {
 public:
    static constexpr int kParamStrength = 0;
    static constexpr int kParamWidth = 1;
    static constexpr int kParamCenterFocus = 2;
    static constexpr int kParamCount = 3;
    // 原解码矩阵固有电平约 -20dB，试听适配增益（设为 1.0 即完全还原原脚本电平）
    static constexpr float kMakeup = 3.0f;

    std::string_view id() const override { return "ambi51"; }

    void Prepare(int sample_rate, int /*max_frames*/) override {
        ambi51::g_sample_rate = sample_rate > 0 ? sample_rate : 48000;
        Reset();
    }

    void Reset() override {
        ambi51::initState(strength_, width_, center_focus_);
        for (float& v : ch_sq_) v = 0.0f;
    }

    void SetBypass(bool bypass) override {
        bypass_ = bypass;
        state_[0].store(bypass ? -1.0f : 3.0f, std::memory_order_relaxed);
        state_[17].store(bypass ? 1.0f : 0.0f, std::memory_order_relaxed);
    }
    bool Bypassed() const override { return bypass_; }

    /** 与虚拟环绕统一协议（18 项）：0=3(虚拟5.1)，5..10=FL/FR/C/LFE/SL/SR RMS，17=bypass */
    static constexpr int kStateCount = 18;
    std::array<float, kStateCount> UpmixState() const {
        std::array<float, kStateCount> out{};
        for (int i = 0; i < kStateCount; ++i) out[i] = state_[i].load(std::memory_order_relaxed);
        return out;
    }

    void SetParam(int param_id, float value) override {
        switch (param_id) {
            case kParamStrength:
                strength_ = std::clamp(value, 0.0f, 3.0f);
                ambi51::surround_strength = strength_;
                break;
            case kParamWidth:
                width_ = std::clamp(value, 0.5f, 3.0f);
                ambi51::width = width_;
                break;
            case kParamCenterFocus:
                center_focus_ = std::clamp(value, 0.5f, 1.5f);
                ambi51::center_focus = center_focus_;
                break;
            default:
                break;
        }
    }

    void Process(float* const* channels, int frames) override {
        if (bypass_ || channels == nullptr || channels[0] == nullptr ||
            channels[1] == nullptr || frames <= 0) return;
        float in6[6];
        for (int i = 0; i < frames; ++i) {
            ambi51::upmixStereoTo51(channels[0][i], channels[1][i], in6);
            for (int c = 0; c < 6; ++c) ch_sq_[c] += in6[c] * in6[c];
            ambi51::encode51(in6);
            float out_l = 0.0f, out_r = 0.0f;
            ambi51::decodeAndCrossfeed(&out_l, &out_r);
            channels[0][i] = out_l * kMakeup;
            channels[1][i] = out_r * kMakeup;
        }
        PublishState(frames);
    }

    std::string Probe() const {
        char buf[128];
        std::snprintf(buf, sizeof(buf), "bypass=%d sr=%d strength=%.3f width=%.3f center=%.3f",
                      bypass_ ? 1 : 0, ambi51::g_sample_rate,
                      ambi51::surround_strength,
                      ambi51::width,
                      ambi51::center_focus);
        return buf;
    }

 private:
    void PublishState(int frames) {
        state_[0].store(3.0f, std::memory_order_relaxed);
        const float inv = frames > 0 ? 1.0f / static_cast<float>(frames) : 0.0f;
        for (int c = 0; c < 6; ++c) {
            const float rms = static_cast<float>(std::sqrt(ch_sq_[c] * inv));
            const float prev = state_[5 + c].load(std::memory_order_relaxed);
            state_[5 + c].store(prev + 0.3f * (rms - prev), std::memory_order_relaxed);
            ch_sq_[c] = 0.0f;
        }
        state_[17].store(bypass_ ? 1.0f : 0.0f, std::memory_order_relaxed);
    }

    bool bypass_ = true;
    float strength_ = 0.8f;
    float width_ = 1.0f;
    float center_focus_ = 1.0f;
    std::array<std::atomic<float>, kStateCount> state_{};
    float ch_sq_[6]{};  // 上混 5.1 六声道能量平方和，PublishState 后清零
};

}  // namespace sonicraft::dsp
