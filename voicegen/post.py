"""Обработка клипов голоса (вариант 03 из голоса-пробы-3; в приложении с 23.10.2026 используется вариант B (меньше металла, выбор Олеси)):
high-shelf −3 дБ @ 6,5 кГц, low-shelf +2 дБ @ 200 Гц, лёгкий де-эссер, реверб 8 %,
громкость ≈ −16 LUFS с потолком пика −1 дБ.

Вариант «меньше металла» (B): high-shelf −6 дБ @ 5,5 кГц и мягкий low-pass 9 кГц, остальное так же.
"""
import numpy as np
import pyloudnorm as pyln
from scipy import signal

TARGET_LUFS = -16.0
PEAK_CEILING = 0.89  # ≈ −1 dBFS


def shelf(x, sr, f, gain, hi):
    """Полочный фильтр RBJ (S = 1)."""
    A = 10 ** (gain / 40)
    w = 2 * np.pi * f / sr
    c, s = np.cos(w), np.sin(w)
    al = s / 2 * np.sqrt(2)
    q = 2 * np.sqrt(A) * al
    if hi:
        b = [A * ((A + 1) + (A - 1) * c + q), -2 * A * ((A - 1) + (A + 1) * c), A * ((A + 1) + (A - 1) * c - q)]
        a = [(A + 1) - (A - 1) * c + q, 2 * ((A - 1) - (A + 1) * c), (A + 1) - (A - 1) * c - q]
    else:
        b = [A * ((A + 1) - (A - 1) * c + q), 2 * A * ((A - 1) - (A + 1) * c), A * ((A + 1) - (A - 1) * c - q)]
        a = [(A + 1) + (A - 1) * c + q, -2 * ((A - 1) + (A + 1) * c), (A + 1) + (A - 1) * c - q]
    return signal.lfilter(np.array(b) / a[0], np.array(a) / a[0], x)


def deess(x, sr):
    sos = signal.butter(4, [5000, 9000], "band", fs=sr, output="sos")
    band = signal.sosfilt(sos, x)
    k = np.exp(-1 / (.005 * sr))
    env = signal.lfilter([1 - k], [1, -k], np.abs(band))
    thr = 0.02
    g = np.where(env > thr, (thr / np.maximum(env, 1e-9)) ** 0.5, 1.0)
    g = signal.lfilter([.05], [1, -.95], g)
    g = np.minimum(g, 1.0)
    return x - band + band * g


def reverb(x, sr, wet=.08):
    rng = np.random.default_rng(1)
    n = int(.25 * sr)
    t = np.arange(n) / sr
    ir = rng.standard_normal(n) * np.exp(-t / .07)
    ir[0] = 0
    ir /= np.sqrt((ir ** 2).sum())
    r = signal.fftconvolve(x, ir)[:len(x)]
    return (1 - wet) * x + wet * r * np.sqrt((x ** 2).mean() / max((r ** 2).mean(), 1e-12))


def loudness(x, sr):
    """−16 LUFS; короткий клип (< 0,4 с — меньше блока измерения) меряется повторённым."""
    probe = x
    if len(probe) < int(0.5 * sr):
        probe = np.tile(x, int(np.ceil(0.5 * sr / max(len(x), 1))) + 1)
    lufs = pyln.Meter(sr).integrated_loudness(probe)
    if np.isfinite(lufs):
        x = x * (10 ** ((TARGET_LUFS - lufs) / 20))
    pk = np.abs(x).max() if len(x) else 0.0
    if pk > PEAK_CEILING:
        x = x * (PEAK_CEILING / pk)
    return x


def post(x, sr, variant="A"):
    x = np.asarray(x, dtype=np.float64)
    if variant == "B":
        x = shelf(x, sr, 5500, -6, True)
        x = signal.sosfilt(signal.butter(2, 9000, "low", fs=sr, output="sos"), x)
    else:
        x = shelf(x, sr, 6500, -3, True)
    x = shelf(x, sr, 200, 2, False)
    x = deess(x, sr)
    x = reverb(x, sr)
    return loudness(x, sr).astype(np.float32)
