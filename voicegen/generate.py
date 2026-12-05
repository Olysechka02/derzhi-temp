"""Генерирует голосовые клипы Silero (kseniya, prosody pitch=low rate=medium, 48 кГц, обработка post.py — вариант 03)
в ogg/vorbis и manifest.json.

Запуск из корня проекта:
    voicegen/.venv/Scripts/python voicegen/generate.py --out android/app/src/main/assets/voice
Только проверка уже сгенерированных файлов:
    voicegen/.venv/Scripts/python voicegen/generate.py --out ... --check
"""
import argparse
import io
import json
import os
import sys
from pathlib import Path
from xml.sax.saxutils import escape

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
from clips import all_clips  # noqa: E402
from post import post  # noqa: E402

VOICE = "kseniya"
SAMPLE_RATE = 48000
OGG_QUALITY = 0.3     # compression_level vorbis: 0 — лучшее качество, 1 — меньше файл
PAD_S = 0.06          # тишина, оставляемая по краям после обрезки
TRIM_LEVEL = 0.01     # порог «тишины» для обрезки краёв
MIN_S, MAX_S = 0.3, 8.0
MIN_RMS = 0.01


def write_manifest(out: Path, clips: dict):
    manifest = {
        "voice": VOICE,
        "sampleRate": SAMPLE_RATE,
        "clips": [{"id": cid, "text": text, "file": f"{cid}.ogg"} for cid, text in clips.items()],
    }
    (out / "manifest.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=1), encoding="utf-8")


def ssml(text: str) -> str:
    return f'<speak><prosody pitch="low" rate="medium">{escape(text)}</prosody></speak>'


def trim(audio):
    import numpy as np
    idx = np.nonzero(np.abs(audio) > TRIM_LEVEL)[0]
    if len(idx) == 0:
        return audio
    pad = int(PAD_S * SAMPLE_RATE)
    return audio[max(0, idx[0] - pad): min(len(audio), idx[-1] + pad)]


def generate(out: Path, clips: dict, only=None):
    import torch
    import soundfile as sf

    os.environ.setdefault("TORCH_HOME", str(HERE / ".torch"))
    torch.hub.set_dir(str(Path(os.environ["TORCH_HOME"]) / "hub"))
    torch.set_num_threads(max(1, os.cpu_count() or 1))
    from torch import package
    pt = Path(os.environ["TORCH_HOME"]) / "hub/snakers4_silero-models_master/src/silero/model/v4_ru.pt"
    model = package.PackageImporter(io.BytesIO(pt.read_bytes())).load_pickle("tts_models", "model")
    todo = {k: v for k, v in clips.items() if not only or k in only}
    for i, (cid, text) in enumerate(todo.items(), start=1):
        audio = model.apply_tts(ssml_text=ssml(text), speaker=VOICE, sample_rate=SAMPLE_RATE)
        audio = post(trim(audio.numpy()), SAMPLE_RATE, variant="B")
        min_len = int((MIN_S + 0.05) * SAMPLE_RATE)
        if len(audio) < min_len:   # очень короткие слова добиваем тишиной
            import numpy as np
            audio = np.pad(audio, (0, min_len - len(audio)))
        sf.write(str(out / f"{cid}.ogg"), audio, SAMPLE_RATE, format="OGG", subtype="VORBIS", compression_level=OGG_QUALITY)
        print(f"[{i}/{len(todo)}] {cid}: {text}", flush=True)


def check(out: Path, clips: dict) -> bool:
    import numpy as np
    import soundfile as sf

    ok = True
    total = 0
    for cid in clips:
        path = out / f"{cid}.ogg"
        if not path.exists():
            print(f"MISSING {cid}")
            ok = False
            continue
        total += path.stat().st_size
        data, sr = sf.read(str(path), dtype="float32")
        dur = len(data) / sr
        rms = float(np.sqrt(np.mean(np.square(data)))) if len(data) else 0.0
        if sr != SAMPLE_RATE or not (MIN_S <= dur <= MAX_S) or rms < MIN_RMS:
            print(f"BAD {cid}: sr={sr} dur={dur:.2f}s rms={rms:.4f}")
            ok = False
    extra = {p.stem for p in out.glob("*.ogg")} - set(clips)
    for e in sorted(extra):
        print(f"EXTRA {e}.ogg (not in clips.py)")
        ok = False
    print(f"checked {len(clips)} clips, total {total / 1024 / 1024:.2f} MB, {'OK' if ok else 'PROBLEMS'}")
    return ok


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", required=True)
    ap.add_argument("--check", action="store_true", help="только проверить готовые файлы")
    ap.add_argument("--only", nargs="+", help="перегенерировать только эти id")
    ap.add_argument("--manifest-only", action="store_true", help="только manifest.json (без озвучки)")
    args = ap.parse_args()
    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    clips = all_clips()
    if not args.check:
        if not args.manifest_only:
            unknown = set(args.only or []) - set(clips)
            if unknown:
                sys.exit(f"unknown clip ids: {sorted(unknown)}")
            generate(out, clips, args.only)
        write_manifest(out, clips)
    if not args.manifest_only:
        sys.exit(0 if check(out, clips) else 1)


if __name__ == "__main__":
    main()
