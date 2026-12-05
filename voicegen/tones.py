"""Короткие сигналы степпера (не голос, в пакеты озвучки не входят): assets/tones/<id>.ogg.

    tone_seg_start — один высокий сигнал (1320 Гц, 140 мс): начало отрезка;
    tone_seg_end   — два коротких (880 Гц, 2 × 90 мс, пауза 80 мс): конец отрезка.

Запуск из корня проекта:
    voicegen/.venv/Scripts/python voicegen/tones.py --out android/app/src/main/assets/tones
"""
import argparse
from pathlib import Path

import numpy as np
import soundfile as sf

SR = 48000
TARGET_LUFS = -18.0  # чуть тише голоса (−16): сигнал короткий и резкий


def beep(freq, ms):
    n = int(SR * ms / 1000)
    t = np.arange(n) / SR
    x = np.sin(2 * np.pi * freq * t) + 0.25 * np.sin(2 * np.pi * 2 * freq * t)
    ramp = int(SR * 0.008)  # без щелчков на краях
    env = np.ones(n)
    env[:ramp] = np.linspace(0, 1, ramp)
    env[-ramp:] = np.linspace(1, 0, ramp)
    return x * env


def silence(ms):
    return np.zeros(int(SR * ms / 1000))


def level(x):
    import pyloudnorm as pyln
    probe = np.tile(x, 4)
    lufs = pyln.Meter(SR).integrated_loudness(probe)
    x = x * (10 ** ((TARGET_LUFS - lufs) / 20))
    pk = np.abs(x).max()
    return x * (0.89 / pk) if pk > 0.89 else x


TONES = {
    "tone_seg_start": lambda: np.concatenate([silence(20), beep(1320, 140), silence(60)]),
    "tone_seg_end": lambda: np.concatenate([silence(20), beep(880, 90), silence(80), beep(880, 90), silence(60)]),
}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", required=True)
    out = Path(ap.parse_args().out)
    out.mkdir(parents=True, exist_ok=True)
    for tid, make in TONES.items():
        sf.write(str(out / f"{tid}.ogg"), level(make()).astype(np.float32), SR, format="OGG", subtype="VORBIS")
        print(tid)


if __name__ == "__main__":
    main()
