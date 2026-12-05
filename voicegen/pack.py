"""Пакеты озвучки из записей Олеси: озвучка-женская/ и озвучка-мужская/ → assets/voice_packs/<packId>/.

Файл записи называется по id клипа (`fast_go.m4a`; id — из assets/voice/manifest.json и фразы-для-озвучки.md),
формат любой: m4a, mp3, wav, ogg. Каждый файл: моно 48 кГц, срез низкого гула (80 Гц), обрезка тишины по краям,
по желанию лёгкое шумоподавление (--denoise), громкость как у стандартного голоса (≈ −16 LUFS, пик ≤ −1 дБ),
ogg/vorbis. Манифест пакета перечисляет только записанные id — остальные приложение берёт из стандартного голоса.
Пустая папка — пакета нет (папка в assets удаляется, в настройках его не видно).

Декодирование — ffmpeg из колеса imageio-ffmpeg внутри voicegen/.venv (системный ffmpeg не нужен):
    voicegen/.venv/Scripts/python -m pip --cache-dir voicegen/.pipcache install imageio-ffmpeg

Запуск из корня проекта:
    voicegen/.venv/Scripts/python voicegen/pack.py            # оба пакета
    voicegen/.venv/Scripts/python voicegen/pack.py --denoise  # с шумоподавлением
"""
import argparse
import json
import shutil
import subprocess
import sys
from pathlib import Path

import numpy as np
import soundfile as sf
from scipy import signal

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
from post import loudness  # noqa: E402

SR = 48000
EXTS = (".m4a", ".mp3", ".wav", ".ogg")
PAD_S = 0.06
TRIM_REL = 0.04      # «тишина» — тише 4 % от пика записи
MIN_S = 0.3
OGG_QUALITY = 0.3

PACKS = {
    "female": ("озвучка-женская", "Мой женский"),
    "male": ("озвучка-мужская", "Мой мужской"),
}


def ffmpeg_exe() -> str:
    try:
        import imageio_ffmpeg
    except ImportError:
        sys.exit("нет imageio-ffmpeg: voicegen/.venv/Scripts/python -m pip --cache-dir voicegen/.pipcache install imageio-ffmpeg")
    return imageio_ffmpeg.get_ffmpeg_exe()


def decode(path: Path, denoise: bool) -> np.ndarray:
    cmd = [ffmpeg_exe(), "-v", "error", "-i", str(path), "-ac", "1", "-ar", str(SR)]
    if denoise:
        cmd += ["-af", "afftdn=nr=12:nf=-50"]
    cmd += ["-f", "f32le", "-"]
    raw = subprocess.run(cmd, check=True, capture_output=True).stdout
    return np.frombuffer(raw, dtype=np.float32).astype(np.float64)


def trim(x: np.ndarray) -> np.ndarray:
    peak = np.abs(x).max() if len(x) else 0.0
    if peak <= 0:
        return x
    idx = np.nonzero(np.abs(x) > TRIM_REL * peak)[0]
    pad = int(PAD_S * SR)
    return x[max(0, idx[0] - pad): min(len(x), idx[-1] + pad)]


def process(path: Path, denoise: bool) -> np.ndarray:
    x = decode(path, denoise)
    x = signal.sosfilt(signal.butter(2, 80, "high", fs=SR, output="sos"), x)
    x = trim(x)
    x = loudness(x, SR)
    min_len = int(MIN_S * SR)
    if len(x) < min_len:
        x = np.pad(x, (0, min_len - len(x)))
    return x.astype(np.float32)


def known_ids(root: Path) -> set:
    m = json.loads((root / "android/app/src/main/assets/voice/manifest.json").read_text(encoding="utf-8"))
    return {c["id"] for c in m["clips"]}


def build(pack_id: str, src: Path, name: str, out_root: Path, ids: set, denoise: bool) -> int:
    out = out_root / pack_id
    files = {}
    if src.is_dir():
        for p in sorted(src.iterdir()):
            if p.suffix.lower() not in EXTS:
                continue
            if p.stem not in ids:
                print(f"  ? {p.name}: такого id нет в manifest.json — пропущен")
                continue
            if p.stem in files:
                print(f"  ? {p.name}: второй файл для {p.stem} — взят первый")
                continue
            files[p.stem] = p
    if out.exists():
        shutil.rmtree(out)
    if not files:
        print(f"{pack_id}: записей нет ({src.name}/) — пакета не будет")
        return 0
    out.mkdir(parents=True)
    for cid, p in files.items():
        sf.write(str(out / f"{cid}.ogg"), process(p, denoise), SR, format="OGG", subtype="VORBIS", compression_level=OGG_QUALITY)
        print(f"  {cid} <- {p.name}")
    manifest = {
        "id": pack_id,
        "name": name,
        "sampleRate": SR,
        "clips": [{"id": cid, "file": f"{cid}.ogg"} for cid in files],
    }
    (out / "manifest.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=1), encoding="utf-8")
    print(f"{pack_id}: {len(files)} из {len(ids)} фраз")
    return len(files)


def main():
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    ap = argparse.ArgumentParser()
    ap.add_argument("--root", default=str(HERE.parent), help="корень проекта (папки озвучки и android/)")
    ap.add_argument("--out", help="куда класть пакеты (по умолчанию android/app/src/main/assets/voice_packs)")
    ap.add_argument("--denoise", action="store_true", help="лёгкое шумоподавление (ffmpeg afftdn)")
    args = ap.parse_args()
    root = Path(args.root)
    out_root = Path(args.out) if args.out else root / "android/app/src/main/assets/voice_packs"
    ids = known_ids(HERE.parent)
    total = 0
    for pack_id, (folder, name) in PACKS.items():
        total += build(pack_id, root / folder, name, out_root, ids, args.denoise)
    if out_root.exists() and not any(out_root.iterdir()):
        out_root.rmdir()
    print(f"готово: {total} файлов")


if __name__ == "__main__":
    main()
