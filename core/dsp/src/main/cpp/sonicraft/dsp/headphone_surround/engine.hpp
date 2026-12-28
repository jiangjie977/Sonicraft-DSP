/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */
#pragma once

#include <algorithm>
#include <array>
#include <cmath>
#include <cstddef>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <mutex>
#include <string>

#include "sonicraft/dsp/headphone_surround/ir_l0.h"
#include "sonicraft/dsp/headphone_surround/ir_l1.h"
#include "sonicraft/dsp/headphone_surround/ir_l2.h"
#include "sonicraft/dsp/headphone_surround/ir_l3.h"
#include "sonicraft/dsp/headphone_surround/ir_l4.h"

namespace sonicraft::dsp::headphone_surround {

/**
 * 均匀分区重叠保留卷积参数。
 *
 * 为什么是 1024（而不是 4096）：
 *   旧实现虽叫「分区卷积」，但每来一小块输入（每次音频回调 ~128 样本）都会把
 *   整段 8192 点 FFT 重算一遍（零延迟，但每次回调 2 声道 × 前向+逆向 = 4 次
 *   8192 点 FFT）——这是 avgNs 2.2ms / xRun 的根因。
 *   现在改为真正的分块：每凑满一个 1024 样本段才算一次（每声道 1 次前向 + 1 次
 *   逆向 2048 点 FFT），平均负载约降一个数量级；代价是固定 1024 样本延迟
 *   （21.3 ms @48k / 23.2 ms @44.1k）。
 *   4096-tap 核切成 4 段 × 1024，数学上与整段卷积等价（重叠保留）。
 */
inline constexpr int kSegmentSize = 1024;
inline constexpr int kFftSize = kSegmentSize * 2;
inline constexpr int kMaxSegments = 4;   // 4096-tap 核 / 1024
inline constexpr int kLevelCount = 5;

/** 2048 点基 2 复数 FFT；位反转/旋转因子表按 kFftSize 固定 */
inline void Fft(float* re, float* im, int n, bool inverse) {
    static constexpr int kN = kFftSize;
    struct Tables {
        std::array<int, kN> rev{};
        std::array<float, kN> cos_t{}, sin_t{};  // 含 stride=kN/2（len=2）索引
        Tables() {
            for (int i = 0; i < kN; ++i) {
                int v = 0, x = i;
                for (int b = 0; b < 11; ++b) { v = (v << 1) | (x & 1); x >>= 1; }
                rev[i] = v;
            }
            for (int k = 0; k < kN; ++k) {
                const double a = -6.283185307179586 * k / kN;
                cos_t[k] = static_cast<float>(std::cos(a));
                sin_t[k] = static_cast<float>(std::sin(a));
            }
        }
    };
    static const Tables tables;
    for (int i = 0; i < n; ++i) {
        const int j = tables.rev[i];
        if (i < j) { std::swap(re[i], re[j]); std::swap(im[i], im[j]); }
    }
    for (int len = 2; len <= n; len <<= 1) {
        const int stride = kN / len;
        const int half = len >> 1;
        // 每级固定步长 e^{∓i2π/len}，逐级递推 wr/wi；用 k*stride 会导致相位二次累积
        const float c = tables.cos_t[stride];
        const float s = inverse ? (-tables.sin_t[stride]) : tables.sin_t[stride];
        for (int start = 0; start < n; start += len) {
            float wr = 1.0f, wi = 0.0f;
            for (int k = 0; k < half; ++k) {
                const int a = start + k;
                const int b = a + half;
                const float tr = (re[b] * wr) - (im[b] * wi);
                const float ti = (re[b] * wi) + (im[b] * wr);
                re[b] = re[a] - tr;
                im[b] = im[a] - ti;
                re[a] += tr;
                im[a] += ti;
                const float nwr = (wr * c) - (wi * s);
                wi = (wr * s) + (wi * c);
                wr = nwr;
            }
        }
    }
    if (inverse) {
        const float inv = 1.0f / static_cast<float>(n);
        for (int i = 0; i < n; ++i) { re[i] *= inv; im[i] *= inv; }
    }
}

struct Spectrum {
    std::array<float, kFftSize> re{}, im{};
};

/** 每档 × 每采样率预计算好的核频谱（5 档 × {44.1k, 48k}） */
struct CachedKernelSet {
    int seg_count = 0;
    std::array<Spectrum, kMaxSegments> l{};
    std::array<Spectrum, kMaxSegments> r{};
};

/** 选档位/采样率对应的 HRIR 核与固定补偿增益（原 Engine::Reset 里的 switch） */
inline bool SelectKernel(int level, int sr, const float** kl, const float** kr,
                         float* gain, uint32_t* size) {
    namespace K = kernels;
    if (sr != 44100 && sr != 48000) return false;
    switch (level) {
        case 0:
            *kl = (sr == 44100) ? K::kIrL0_44100_L : K::kIrL0_48000_L;
            *kr = (sr == 44100) ? K::kIrL0_44100_R : K::kIrL0_48000_R;
            *gain = 2.94595f; *size = 4096; break;
        case 1:
            *kl = (sr == 44100) ? K::kIrL1_44100_L : K::kIrL1_48000_L;
            *kr = (sr == 44100) ? K::kIrL1_44100_R : K::kIrL1_48000_R;
            *gain = 0.944061f; *size = 2047; break;
        case 2:
            *kl = (sr == 44100) ? K::kIrL2_44100_L : K::kIrL2_48000_L;
            *kr = (sr == 44100) ? K::kIrL2_44100_R : K::kIrL2_48000_R;
            *gain = (sr == 44100) ? 1.544582f : 1.531516f; *size = 4096; break;
        case 3:
            *kl = (sr == 44100) ? K::kIrL3_44100_L : K::kIrL3_48000_L;
            *kr = (sr == 44100) ? K::kIrL3_44100_R : K::kIrL3_48000_R;
            *gain = (sr == 44100) ? 1.584257f : 1.567789f; *size = 4096; break;
        case 4:
            *kl = (sr == 44100) ? K::kIrL4_44100_L : K::kIrL4_48000_L;
            *kr = (sr == 44100) ? K::kIrL4_44100_R : K::kIrL4_48000_R;
            *gain = (sr == 44100) ? 1.466681f : 1.487227f; *size = 4096; break;
        default:
            return false;
    }
    return true;
}

inline CachedKernelSet* KernelCacheTable() {
    static CachedKernelSet table[kLevelCount * 2];
    return table;
}

inline void FillEarSpectra(std::array<Spectrum, kMaxSegments>* dst, const float* kernel,
                           float gain, uint32_t size, int seg_count) {
    for (int i = 0; i < seg_count; ++i) {
        std::array<float, kFftSize> re{};
        std::array<float, kFftSize> im{};
        const uint32_t off = static_cast<uint32_t>(i) * kSegmentSize;
        const uint32_t cnt =
            off < size ? std::min(size - off, static_cast<uint32_t>(kSegmentSize)) : 0u;
        for (uint32_t k = 0; k < cnt; ++k) re[k] = kernel[off + k] * gain;
        Fft(re.data(), im.data(), kFftSize, false);
        (*dst)[i].re = re;
        (*dst)[i].im = im;
    }
}

/**
 * 一次性预计算全部 5 档 × 2 采样率的核频谱并缓存（只读）。
 * 首次在 Prepare/Reset 的非实时路径构建；之后 SetLevel/SetSampleRate 只换指针，
 * 实时线程切档零 FFT、零分配（旧实现切档会在实时线程里做 2×8192 FFT）。
 */
inline void EnsureKernelCache() {
    static std::once_flag once;
    std::call_once(once, []() {
        CachedKernelSet* table = KernelCacheTable();
        for (int lvl = 0; lvl < kLevelCount; ++lvl) {
            for (int si = 0; si < 2; ++si) {
                const int sr = si == 0 ? 44100 : 48000;
                const float* kl = nullptr;
                const float* kr = nullptr;
                float gain = 1.0f;
                uint32_t size = 0;
                if (!SelectKernel(lvl, sr, &kl, &kr, &gain, &size)) continue;
                CachedKernelSet& set = table[lvl * 2 + si];
                const int segs =
                    static_cast<int>((size + kSegmentSize - 1) / kSegmentSize);
                set.seg_count = std::min(segs, kMaxSegments);
                FillEarSpectra(&set.l, kl, gain, size, set.seg_count);
                FillEarSpectra(&set.r, kr, gain, size, set.seg_count);
            }
        }
    });
}

inline const CachedKernelSet* CachedKernelFor(int level, int sr) {
    EnsureKernelCache();
    return KernelCacheTable() + level * 2 + (sr == 44100 ? 0 : 1);
}

/**
 * 单声道均匀分区重叠保留卷积（真分块，实时零分配）。
 *
 * 每凑满一个 1024 样本段才执行 1 次 2048 点前向 FFT + 1 次逆向 FFT + 段数复乘；
 * 输出从上一块计算好的 `out_buf_` 中取，固定延迟 1 段（1024 样本）。
 * 初始 `out_buf_` 全零：前 1024 个输出为 0（延迟填充），此后每 1024 样本
 * 输出前一输入块的卷积结果。
 */
class PConvSingle {
 public:
    void Reset() {
        for (auto& h : input_history_) h = Spectrum{};
        overlap_.fill(0.0f);
        in_buf_.fill(0.0f);
        out_buf_.fill(0.0f);
        delay_index_ = 0;
        in_fill_ = 0;
        out_read_ = 0;
    }

    void UnloadKernel() {
        usable_ = false;
        filter_segments_ = nullptr;
        seg_count_ = 0;
    }

    bool Usable() const { return usable_; }

    /** 装载预计算的核频谱指针（无 FFT、无内存分配） */
    bool LoadKernel(const Spectrum* segs, int seg_count) {
        if (segs == nullptr || seg_count < 1 || seg_count > kMaxSegments) return false;
        filter_segments_ = segs;
        seg_count_ = seg_count;
        usable_ = true;
        Reset();
        return true;
    }

    /** 单声道就地卷积；调用 n 次共输入 n 个样本、输出 n 个样本（延迟 1 段） */
    void Convolve(float* io, uint32_t n) {
        if (!usable_ || io == nullptr || n == 0) return;
        for (uint32_t i = 0; i < n; ++i) {
            in_buf_[in_fill_++] = io[i];
            io[i] = out_buf_[out_read_++];
            if (in_fill_ == kSegmentSize) {
                // in_fill_ 与 out_read_ 同步推进（永远相等），此时也消费完上一块输出
                ComputeBlock();
            }
        }
    }

 private:
    void ComputeBlock() {
        std::memcpy(fft_re_.data(), overlap_.data(), kSegmentSize * sizeof(float));
        std::memcpy(fft_re_.data() + kSegmentSize, in_buf_.data(),
                    kSegmentSize * sizeof(float));
        fft_im_.fill(0.0f);
        Fft(fft_re_.data(), fft_im_.data(), kFftSize, false);
        input_history_[delay_index_].re = fft_re_;
        input_history_[delay_index_].im = fft_im_;

        accum_re_.fill(0.0f);
        accum_im_.fill(0.0f);
        for (int k = 0; k < seg_count_; ++k) {
            const int idx = (delay_index_ - k + seg_count_) % seg_count_;
            const auto& x = input_history_[idx];
            const auto& h = filter_segments_[k];
            for (int m = 0; m < kFftSize; ++m) {
                accum_re_[m] += (x.re[m] * h.re[m]) - (x.im[m] * h.im[m]);
                accum_im_[m] += (x.re[m] * h.im[m]) + (x.im[m] * h.re[m]);
            }
        }
        Fft(accum_re_.data(), accum_im_.data(), kFftSize, true);
        // 逆变换已含 1/N 归一；取后半段（1024..2047）作为本块输出
        std::memcpy(out_buf_.data(), accum_re_.data() + kSegmentSize,
                    kSegmentSize * sizeof(float));
        overlap_ = in_buf_;
        delay_index_ = (delay_index_ + 1) % seg_count_;
        in_fill_ = 0;
        out_read_ = 0;
    }

    const Spectrum* filter_segments_ = nullptr;
    int seg_count_ = 0;
    std::array<Spectrum, kMaxSegments> input_history_{};
    std::array<float, kSegmentSize> overlap_{}, in_buf_{}, out_buf_{};
    std::array<float, kFftSize> fft_re_{}, fft_im_{}, accum_re_{}, accum_im_{};
    int delay_index_ = 0;
    uint32_t in_fill_ = 0;
    uint32_t out_read_ = 0;
    bool usable_ = false;
};

/** 耳机环绕：5 档 HRIR 卷积，44.1k / 48k 双采样率内核。 */
class HeadphoneSurroundEngine {
 public:
    void Prepare(int sample_rate, int /*max_frames*/ = 4096) {
        sr_ = sample_rate;
        Reset();
    }

    void Reset() {
        conv_l_.UnloadKernel();
        conv_r_.UnloadKernel();
        if (level_ > 4 || (sr_ != 44100 && sr_ != 48000)) return;
        const CachedKernelSet* set = CachedKernelFor(static_cast<int>(level_), sr_);
        if (set == nullptr || set->seg_count <= 0) return;
        conv_l_.LoadKernel(set->l.data(), set->seg_count);
        conv_r_.LoadKernel(set->r.data(), set->seg_count);
    }

    void SetEnable(bool on) {
        if (enable_ == on) return;
        enable_ = on;
        if (enable_) Reset();
    }
    bool Enabled() const { return enable_; }

    void SetLevel(uint32_t lvl) {
        if (level_ == lvl || lvl > 4) return;
        level_ = lvl;
        Reset();
    }
    uint32_t Level() const { return level_; }

    void SetSampleRate(int sr) {
        if (sr_ == sr) return;
        sr_ = sr;
        Reset();
    }

    /** 双平面就地卷积（延迟 1 段 = 1024 样本）；未启用时不动缓冲区 */
    void ProcessPlanar(float* left, float* right, int frames) {
        if (!enable_ || left == nullptr || right == nullptr || frames <= 0) return;
        if (!conv_l_.Usable() || !conv_r_.Usable()) return;
        const uint32_t n = static_cast<uint32_t>(frames);
        conv_l_.Convolve(left, n);
        conv_r_.Convolve(right, n);
    }

    std::string Probe() const {
        char buf[128];
        std::snprintf(buf, sizeof(buf), "enable=%d level=%u sr=%d conv=%d/%d",
                      enable_ ? 1 : 0, level_, sr_,
                      conv_l_.Usable() ? 1 : 0, conv_r_.Usable() ? 1 : 0);
        return buf;
    }

 private:
    bool enable_ = false;
    uint32_t level_ = 0;
    int sr_ = 48000;
    PConvSingle conv_l_, conv_r_;
};

}  // namespace sonicraft::dsp::headphone_surround
