#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""高密度 HRIR 数据头生成脚本（方案 A：density=1 的数据侧）。

用法（数据已下载到本地后）：
  python tools/hrir_gen/gen_hd.py <kemar_48000.h> <cipic.mat> <out_dir>

产出：
  hrir_kemar_hd.hpp   KEMAR 水平面 37 方位（0~180°，5°步进）256 tap @48k
  hrir_cipic_hd.hpp   CIPIC 水平面 25 方位（非等距 -80~80°）256 tap @48k

数据来源：
  KEMAR: https://github.com/theall/mit-hrtf-lib (source/normal/mit_hrtf_normal_48000.h)
  CIPIC: https://github.com/amini-allight/cipic-hrtf-database
         (standard_hrir_database/subject_003/hrir_final.mat)
"""
import sys, re, json
import numpy as np
from scipy.signal import resample_poly
import scipy.io as sio

TAPS = 256

def norm_rms(L, R, target):
    """**逐方位** RMS 归一化到旧表的同一水平（KEMAR 0.0628 / CIPIC 0.0604）。
    旧 8 方位表每个方位的 RMS 都是 0.0628（逐方位归一化）；
    若只做整体平均归一化，45°/90° 等能量低的方位会低 8~9 dB，切表时方位响度分布变了。"""
    out_L, out_R = [], []
    for i in range(len(L)):
        vals = L[i] + R[i]
        cur = (sum(v * v for v in vals) / len(vals)) ** 0.5
        g = target / cur if cur > 1e-9 else 1.0
        out_L.append([x * g for x in L[i]])
        out_R.append([x * g for x in R[i]])
    return out_L, out_R

def parse_sofa_kemar(path):
    """从 SOFA 读 KEMAR 水平面（512 tap @44.1k），抽项目右正的 72 方位（5° 步进）。

    SOFA 坐标：+y = 左（azimuth 逆时针），项目约定 +az = 右 -> 查表用 (360-a)%360。
    """
    import sofa as sofa_mod
    db = sofa_mod.Database.open(path)
    ir = np.array(db.Data.IR.get_values())          # (M, 2, N)
    pos = np.array(db.Source.Position.get_values())  # (M, 3)
    sr = float(db.Data.SamplingRate.get_values().flat[0])
    h = np.abs(pos[:, 1]) < 0.01
    ir_h, az_h = ir[h], pos[h][:, 0]
    taps = 512
    az_full = list(range(0, 360, 5))
    L, R = [], []
    for a in az_full:
        sofa_az = (360 - a) % 360
        i = int(np.argmin(np.abs(az_h - sofa_az)))
        l = resample_poly(ir_h[i, 0, :], 160, 147)   # 44.1k -> 48k
        r = resample_poly(ir_h[i, 1, :], 160, 147)
        L.append(np.pad(l, (0, taps))[:taps].tolist())
        R.append(np.pad(r, (0, taps))[:taps].tolist())
    return az_full, norm_rms(L, R, 0.0628)


def parse_kemar(path):
    s = open(path, encoding='utf-8', errors='replace').read()
    m = re.search(r'// elev0\b', s); assert m
    nxt = re.search(r'// elev\d+', s[m.end():])
    seg = s[m.end():m.end()+(nxt.start() if nxt else len(s))]
    arrays = [[int(x) for x in p.split(',') if x.strip() != '']
              for p in re.findall(r'\{(-?[\d,\s-]+)\}', seg)]
    az = list(range(0, 181, 5))
    L = [(arrays[2*i] + [0]*TAPS)[:TAPS] for i in range(len(az))]
    R = [(arrays[2*i+1] + [0]*TAPS)[:TAPS] for i in range(len(az))]
    L = [[x/32768.0 for x in a] for a in L]; R = [[x/32768.0 for x in a] for a in R]
    return az, norm_rms(L, R, 0.0628)

def parse_cipic(path):
    m = sio.loadmat(path)
    L, R, OnL, OnR = m['hrir_l'], m['hrir_r'], m['OnL'], m['OnR']
    el = 8
    az = [-80,-65,-55,-45,-40,-35,-30,-25,-20,-15,-10,-5,0,5,10,15,20,25,30,35,40,45,55,65,80]
    Lo, Ro = [], []
    for i in range(len(az)):
        o = int(OnL[i, el]); l = L[i, el, o:o+200]
        o = int(OnR[i, el]); r = R[i, el, o:o+200]
        l = np.pad(resample_poly(l, 160, 147), (0, TAPS))[:TAPS]
        r = np.pad(resample_poly(r, 160, 147), (0, TAPS))[:TAPS]
        Lo.append(l.tolist()); Ro.append(r.tolist())
    return az, norm_rms(Lo, Ro, 0.0604)

def expand_kemar(az, L, R):
    """KEMAR 只存 0~180°（右半场，右为正），这里展开成 -175~180（72 方位，5° 步进）。
    左半场（负角度）用镜像：IR 取 |az|，左右耳交换。与 CIPIC（-80~80）统一 -180~180 口径。"""
    az_full = list(range(-175, 181, 5))
    Lf, Rf = [], []
    for a in az_full:
        i = az.index(abs(a))
        if a >= 0:
            Lf.append(L[i]); Rf.append(R[i])
        else:
            Lf.append(R[i]); Rf.append(L[i])   # 镜像：交换左右耳
    return az_full, Lf, Rf


def gen(name, az, L, R, out, note):
    n = len(az)
    t = len(L[0])   # 从数据推断 taps（SOFA 512 / CIPIC 256）
    o = ['/*', ' * SPDX-FileCopyrightText: 2026 jiangjie', ' * SPDX-License-Identifier: GPL-3.0-only',
         ' *', f' * {name} 高密度水平面 HRIR：{n} 方位 {t} tap @48kHz。', f' * {note}',
         ' * 用于「方位密度」模式（density=1），与旧 8 方位表并存。', ' */', '', '#pragma once', '',
         f'static constexpr int {name}_TAPS = {t};', f'static constexpr int {name}_AZ_COUNT = {n};', '',
         f'static const float {name}_AZ[{n}] = {{ {", ".join(map(str, az))} }};', '']
    def arr(v):
        return '{ ' + ',\n    '.join(', '.join(f'{x:.6f}f' for x in v[i:i+8]) for i in range(0, len(v), 8)) + ' }'
    for i, a in enumerate(az):
        o += [f'// 方位 {a}°', f'static const float {name}_AZ_{i:03d}_L[{t}] = {arr(L[i])};',
              f'static const float {name}_AZ_{i:03d}_R[{t}] = {arr(R[i])};', '']
    o += [f'static const float* {name}_L[{n}] = {{ {", ".join(f"{name}_AZ_{i:03d}_L" for i in range(n))} }};',
          f'static const float* {name}_R[{n}] = {{ {", ".join(f"{name}_AZ_{i:03d}_R" for i in range(n))} }};', '']
    open(out, 'w', encoding='utf-8', newline='\n').write('\n'.join(o))

if __name__ == '__main__':
    kemar_path, cipic_path, out_dir = sys.argv[1], sys.argv[2], sys.argv[3]
    if kemar_path.lower().endswith(".sofa"):
        az, (L, R) = parse_sofa_kemar(kemar_path)
    else:
        az, (L, R) = parse_kemar(kemar_path)
        az, L, R = expand_kemar(az, L, R)
    gen('KEMAR_HD', az, L, R, out_dir + '/hrir_kemar_hd.hpp',
        '来源 MIT KEMAR compact 140-tap 版（mit-hrtf-lib 48kHz 重采样），0~180° 5° 步进，左右镜像补全 360°。')
    az, (L, R) = parse_cipic(cipic_path)
    gen('CIPIC_HD', az, L, R, out_dir + '/hrir_cipic_hd.hpp',
        '来源 CIPIC subject_003 水平面 25 方位（非等距 -80~80°），44.1k 重采样 48k，onset 对齐。')
    print('done')
