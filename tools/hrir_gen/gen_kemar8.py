# -*- coding: utf-8 -*-
"""用 SOFA 的 KEMAR（512 tap @44.1k）重生成 8 方位 hrir_kemar.hpp。

用法：
    python tools/hrir_gen/gen_kemar8.py  <KEMAR.sofa>  <out.hpp>

要点（踩过的坑，改前必读）：
1. **左为正**：SOFA 与本项目历史 8 方位表都是"左为正"（+az 在左手边），
   而 HrirBank::Lookup 会先取负再查表 —— 所以这里**直接用 az 查 SOFA，不要镜像**。
   镜像一次 = 左右整体互换（harness 的 --hd-check 会报 ILD 符号反）。
2. **保留原始 ILD**：旧 557-tap 版左右耳能量被归一化成 0，靠 ±3dB high-shelf
   假补，空间感"扁"。这里逐方位 RMS 归一化到 0.0628（同响度），但**不抹平左右差**。
3. 重采样 44.1k→48k（512→558，截 557），补零到 557 保持旧结构。
"""
import sys
import numpy as np
from scipy.signal import resample_poly
import sofa


def main(src: str, out: str) -> int:
    taps = 557
    db = sofa.Database.open(src)
    ir = np.array(db.Data.IR.get_values())        # (M, 2, N)
    pos = np.array(db.Source.Position.get_values())
    h = np.abs(pos[:, 1]) < 0.01                 # 只取水平面
    ir_h, az_h = ir[h], pos[h][:, 0]

    def arr(v):
        return '{ ' + ',\n    '.join(
            ', '.join(f'{x:.6f}f' for x in v[i:i + 8]) for i in range(0, len(v), 8)
        ) + ' }'

    def lookup(sofa_az):
        i = int(np.argmin(np.abs(az_h - sofa_az)))
        l = resample_poly(ir_h[i, 0, :], 160, 147)
        r = resample_poly(ir_h[i, 1, :], 160, 147)
        l = np.pad(l, (0, taps))[:taps]
        r = np.pad(r, (0, taps))[:taps]
        cur = float(np.sqrt(np.mean(np.concatenate([l, r]) ** 2)))
        g = 0.0628 / cur if cur > 1e-12 else 1.0
        return l * g, r * g

    head = '''/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * MIT KEMAR 数据集：8 个水平方位（0/45/90/135/180/225/270/315°）的实测双耳脉冲响应，
 * 每方位左右耳各 557 tap @48 kHz。
 *
 * 数据来源：spatialaudio/lf-corrected-kemar-hrtfs 的 KEMAR_HRTFs_lfcorr.sofa
 * （360 方位 × 512 tap @44.1kHz，低频已校正），重采样 48k 并逐方位 RMS 归一化 0.0628。
 *
 * 坐标约定：**左为正**（与 5 套历史数据一致）；HrirBank::Lookup 会先取负再查表。
 * 生成脚本：tools/hrir_gen/gen_kemar8.py
 */

#include <array>

// 8 水平方位角（0°, 45°, 90°, 135°, 180°, 225°, 270°, 315°）
// 每个方位角: [左声道 N samples, 右声道 N samples]
'''
    out_s = [head]
    for az in [0, 45, 90, 135, 180, 225, 270, 315]:
        l, r = lookup(az)   # 直接用 az（SOFA 与项目同为左为正）
        ild = 10 * np.log10((np.sum(l ** 2) + 1e-20) / (np.sum(r ** 2) + 1e-20))
        print(f'az={az:3d} ILD={ild:+.1f} dB')
        out_s.append(f'\n// 方位角 {az}°\n')
        out_s.append(f'static constexpr int KEMAR_AZ_{az}_N = {taps};\n')
        out_s.append(f'static const float KEMAR_AZ_{az}_L[{taps}] = {arr(l)};\n')
        out_s.append(f'static const float KEMAR_AZ_{az}_R[{taps}] = {arr(r)};\n')

    with open(out, 'w', encoding='utf-8', newline='\n') as f:
        f.write(''.join(out_s))
    print('wrote', out)
    return 0


if __name__ == '__main__':
    if len(sys.argv) != 3:
        print(__doc__)
        sys.exit(2)
    sys.exit(main(sys.argv[1], sys.argv[2]))
