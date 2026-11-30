"""EYKO-7 and EYKO-8: test clips for the phone, and the score of what the phone wrote.

  clips   two videos with real speech and a person-written transcript, black picture (3 fps), AAC sound:
          quiet  = LibriSpeech held-out speakers, utterances joined to about 60 s (0.6 s apart)
          meeting = AMI IS1009a headset mix, first 180 s (held-out meeting)
          plus the laptop recipe (speech_plain_ort.py) on the same audio, decoded from the mp4 like the phone does
  score   reads result-<clip>.json pulled from the phone: word error rate against the person-written text and against
          the laptop's text (same model files), speech segments against the laptop's
Clips go to D:/eykon-cache/datasets/speech/phone-clips (not in git); texts and scores to docs/results/speech/phone/.
Run: task speech-phone -- clips | score
"""

import json
import subprocess
import sys
from pathlib import Path

import imageio_ffmpeg
import jiwer
import numpy as np
import soundfile as sf

sys.path.insert(0, str(Path(__file__).resolve().parent))
from speech_data import SR, ami, librispeech, normalize

ROOT = Path(__file__).resolve().parents[2]
CLIPS = Path("D:/eykon-cache/datasets/speech/phone-clips")
OUT = ROOT / "docs/results/speech/phone"
FF = imageio_ffmpeg.get_ffmpeg_exe()
OVERLAP_WORDS = 30  # the phone's chunks overlap by 30 words (VideoSpeech.OVERLAP_WORDS)


def make_video(name, audio):
    wav = CLIPS / f"{name}.wav"
    sf.write(wav, audio, SR)
    mp4 = CLIPS / f"{name}.mp4"
    subprocess.run([FF, "-y", "-loglevel", "error", "-f", "lavfi", "-i", "color=c=black:s=640x360:r=3", "-i", str(wav),
                    "-shortest", "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", "-b:a", "96k", str(mp4)], check=True)
    # What the phone will hear: the mp4's AAC decoded to 16 kHz mono.
    raw = subprocess.run([FF, "-loglevel", "error", "-i", str(mp4), "-f", "f32le", "-ac", "1", "-ar", str(SR), "-"], check=True, capture_output=True).stdout
    return np.frombuffer(raw, dtype=np.float32).copy()


def clips():
    from speech_plain_ort import Moonshine, silero_segments
    CLIPS.mkdir(parents=True, exist_ok=True); OUT.mkdir(parents=True, exist_ok=True)
    parts, texts, total = [], [], 0.0
    for _, audio, text in librispeech("held"):
        if total > 60:
            break
        parts += [audio, np.zeros(int(0.6 * SR), np.float32)]; texts.append(text); total += len(audio) / SR + 0.6
    d = ami("IS1009a", "headset", seconds=180)
    sets = {"quiet": (np.concatenate(parts), " ".join(texts)), "meeting": (d["audio"], d["text"])}
    moon = Moonshine()
    for name, (audio, ref) in sets.items():
        heard = make_video(name, audio)
        segs = silero_segments(heard)
        laptop = " ".join(moon.text(heard[int(s * SR):int(e * SR)]) for s, e in segs)
        (OUT / f"{name}.json").write_text(json.dumps({"reference": ref, "laptop_text": laptop, "laptop_segments": segs,
                                                      "seconds": len(heard) / SR}, indent=1), encoding="utf-8")
        print(name, f"{len(heard) / SR:.1f} s,", len(segs), "segments, laptop WER", round(jiwer.wer(normalize(ref), normalize(laptop)), 3))


def phone_words(chunks):
    """The transcript in order, without the 30 words each chunk repeats from the one before."""
    words = []
    for i, c in enumerate(sorted(chunks, key=lambda c: c["start_s"])):
        w = c["text"].split()
        words += w if i == 0 else w[OVERLAP_WORDS:]
    return " ".join(words)


def score():
    rows = {}
    for name in ("quiet", "meeting"):
        lap = json.loads((OUT / f"{name}.json").read_text(encoding="utf-8"))
        ph = json.loads((OUT / f"result-{name}.json").read_text(encoding="utf-8"))
        text = phone_words(ph["chunks"])
        segs = [(s[0], s[1]) for s in ph["segments"] if s[2] == 1]
        diff = [abs(a[0] - b[0]) + abs(a[1] - b[1]) for a, b in zip(segs, lap["laptop_segments"])]
        rows[name] = {"seconds": round(ph["duration_s"], 1), "wer_vs_reference": round(jiwer.wer(normalize(lap["reference"]), normalize(text)), 4),
                      "laptop_wer_vs_reference": round(jiwer.wer(normalize(lap["reference"]), normalize(lap["laptop_text"])), 4),
                      "phone_vs_laptop_wer": round(jiwer.wer(normalize(lap["laptop_text"]), normalize(text)), 4),
                      "speech_segments_phone": len(segs), "speech_segments_laptop": len(lap["laptop_segments"]),
                      "sound_segments_phone": sum(1 for s in ph["segments"] if s[2] == 0),
                      "max_segment_boundary_diff_s": round(max(diff, default=0.0), 3), "chunks": len(ph["chunks"]),
                      "mean_confidence": round(float(np.mean([c["confidence"] for c in ph["chunks"]])), 3) if ph["chunks"] else None,
                      "keyword": ph["keyword"], "keyword_hits": ph["keyword_hits"], "job_s": round(ph["job_s"], 1), "peak_mb": ph["peak_mb"]}
        print(name, rows[name])
    (OUT / "score.json").write_text(json.dumps(rows, indent=1), encoding="utf-8")


if __name__ == "__main__":
    {"clips": clips, "score": score}[sys.argv[1]]()
