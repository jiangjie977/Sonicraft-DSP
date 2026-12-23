# -*- coding: utf-8 -*-
"""
设备快照覆盖率检查（防止「新增音效参数忘了进快照」再次发生）。

    python scripts/check_snapshot_coverage.py

检查内容：
  1. 所有「音效类」prefs 键（KEY_ 常量）是否都出现在设备快照里
     （snapshotParams 的 mapOf 字面量 + 动态模板 + snapshotStringParams）；
  2. 白名单内的键允许缺席（互斥组开关 / 用户库 / 确认标记 / 无 setter 的死键）。

退出码：0 = 通过；1 = 有音效类键不在快照里。

## 为什么需要它

2026-12-01 实测发现：压缩器 attack/release/knee/makeup/mix/detect/lookahead/
oversample/sidechain_hp、EQ 段数、VS/S71 的 Trim/Mute、渲染偏好等
在切耳机/扬声器时不跟随——`snapshotParams` 是手写 map，新增参数忘加就静默漏掉。
本脚本把「漏掉」变成 CI 红灯。
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
VM = ROOT / "app/src/main/java/com/jiangjie/Sonicraft/MainViewModel.kt"

# 音效类前缀（会跟随设备切换的参数/开关）
AUDIO_PREFIXES = (
    "eq_", "autoeq_", "compressor_", "multiband_", "reverb_", "fdn_",
    "limiter_", "bass_", "dynamic_bass_", "virtual_bass_", "stereo_width",
    "gate_", "vs_", "s71_", "script_", "spatial_",
    "deesser_", "exciter_", "vocal_", "clarity_",
)

# 允许缺席快照的键（每条都要有原因）
ALLOWED_MISSING = {
    # 三个空间环绕引擎是互斥组：进快照会互相覆盖（2026-11-26 实锤）
    "vs_enabled", "vs_ambisonic_enabled", "s71_enabled", "last_surround_engine",
    # 3D 空间音频与三种解码器四选一互斥，开关同样不进逐设备快照
    "spatial3d_enabled",
    # 用户库/预设（全局数据，不是设备配置）
    "eq_user_presets_json", "auto_eq_library_json", "auto_eq_source",
    # 确认标记
    "virtual_bass_headphone_ack",
    # 无 setter / 无 UI 的死键（补快照也没人能改）
    "eq_pregain", "auto_eq_mode", "auto_eq_pregain",
    "vs_center_gain", "vs_surround_gain",
}


def snapshot_keys(src: str) -> set[str]:
    """提取 snapshotParams() 与 snapshotStringParams() 覆盖的键（含动态模板）。"""
    keys: set[str] = set()

    # snapshotParams: mapOf( ... )
    start = src.index("private fun snapshotParams()")
    i = src.index("mapOf(", start) + len("mapOf(")
    depth = 0
    j = i
    while j < len(src):
        c = src[j]
        if c == "(":
            depth += 1
        elif c == ")":
            if depth == 0:
                break
            depth -= 1
        j += 1
    body = src[i:j]

    # 字面量 "key" to
    keys.update(re.findall(r'"([a-z0-9_]+)"\s+to\s', body))
    # 动态模板 add("eq_gain_$i" to ...)
    for tpl in re.findall(r'add\("([a-z0-9_]+?)_\$', body):
        for n in range(40):
            keys.add(f"{tpl}_{n}")
    # KEY_XXX + pid 拼接
    for const in re.findall(r'(KEY_[A-Z0-9_]+)\s*\+\s*pid', body):
        keys.update(k for k in all_prefs_keys(src) if k.startswith(const_value(src, const)))
    # 字符串表：put("vs_trims", ...)
    keys.update(re.findall(r'put\("([a-z0-9_]+)"', src))

    return keys


def all_prefs_keys(src: str) -> set[str]:
    return {v for _, v in re.findall(r'const val (KEY_[A-Z0-9_]+)\s*=\s*"([a-z0-9_]+)"', src)}


def const_value(src: str, name: str) -> str:
    m = re.search(rf'const val {name}\s*=\s*"([a-z0-9_]+)"', src)
    return m.group(1) if m else ""


def main() -> int:
    src = VM.read_text(encoding="utf-8")
    covered = snapshot_keys(src)
    audio = sorted(k for k in all_prefs_keys(src) if k.startswith(AUDIO_PREFIXES))
    missing = [k for k in audio if k not in covered and k not in ALLOWED_MISSING]

    print(f"音效类 prefs 键 {len(audio)} 个，快照覆盖 {len(audio) - len(missing)} 个")
    if missing:
        print("以下音效类键不在设备快照里（切耳机/扬声器时不会跟随）：")
        for k in missing:
            print(f"  - {k}")
        print("修复：补进 snapshotParams()/snapshotStringParams() + applyParam/applyStringParam；")
        print("      若确实不该跟随，加进本脚本的 ALLOWED_MISSING 并写明原因。")
        return 1
    print("快照覆盖率检查通过")
    return 0


if __name__ == "__main__":
    sys.exit(main())
