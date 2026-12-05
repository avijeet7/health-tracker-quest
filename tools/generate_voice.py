"""Records the coach's voice: one WAV clip per sentence, with Piper (offline neural text-to-speech).

The Quest's built-in text-to-speech is switched off by Meta, so the app plays these clips instead.

1. Export the sentences the app can say (from the app's own CoachLines, so they never drift):
     gradlew testDebugUnitTest --tests "*CoachLinesTest*" -PcoachLinesOut=<sentences.tsv> --rerun
2. Run this with Piper's Python (G:\\Apps\\Piper\\venv, package piper-tts):
     G:\\Apps\\Piper\\venv\\Scripts\\python.exe tools\\generate_voice.py <sentences.tsv>

Clips go to ../quest-assets/voice/ (next to trainer.glb), which the app build adds to the APK's
assets. Clips that already exist are kept, and clips for sentences the app no longer says are
deleted. Voice: en_US-joe-medium, trained on a CC0 dataset.
"""

import argparse
import pathlib
import wave

from piper_tts import PiperVoice, SynthesisConfig

ROOT = pathlib.Path(__file__).resolve().parents[1]
DEFAULT_OUT = ROOT.parent / "quest-assets" / "voice"
DEFAULT_VOICE = pathlib.Path("G:/Apps/Piper/voices/en_US-joe-medium.onnx")


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("sentences", type=pathlib.Path, help="TSV of clip name and sentence")
    parser.add_argument("--voice", type=pathlib.Path, default=DEFAULT_VOICE)
    parser.add_argument("--out", type=pathlib.Path, default=DEFAULT_OUT)
    parser.add_argument("--force", action="store_true", help="re-record existing clips")
    args = parser.parse_args()

    rows = [line.split("\t", 1) for line in args.sentences.read_text("utf-8").splitlines() if line]
    args.out.mkdir(parents=True, exist_ok=True)

    wanted = {name for name, _ in rows}
    for stale in args.out.glob("*.wav"):
        if stale.name not in wanted:
            stale.unlink()
            print("removed", stale.name)

    voice = PiperVoice.load(str(args.voice))
    # A touch slower than default, and lively: a trainer, not a newsreader.
    config = SynthesisConfig(length_scale=1.05, noise_scale=0.7, noise_w_scale=0.8)
    made = 0
    for name, sentence in rows:
        path = args.out / name
        if path.exists() and not args.force:
            continue
        with wave.open(str(path), "wb") as wav:
            voice.synthesize_wav(sentence, wav, syn_config=config)
        made += 1
    total = sum(p.stat().st_size for p in args.out.glob("*.wav"))
    print(f"{len(rows)} sentences, {made} recorded, {total / 1e6:.1f} MB in {args.out}")


if __name__ == "__main__":
    main()
