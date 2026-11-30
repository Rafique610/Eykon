"""EYKO-144: choose the speech detector and the speech-to-text model by measurement. Run: task speech-models

Steps (rules fixed before any run in docs/results/2026-11-27-speech-models-laptop.md):
  vad              Silero VAD and an energy threshold on the AMI tuning meetings -> choose the detector
  asr --model M    one model on one split, in its own process (so its peak memory is its own)
  choose           apply the pass rule to the tuning results -> choice.json (before any held-out run)
  all              vad, every model on tuning, choose, then every model on held out once
Raw outputs: docs/results/speech/. Laptop under the mobile profile: CPU only, 4 threads.
"""

import argparse
import json
import subprocess
import sys
import time
from pathlib import Path

import jiwer
import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
from speech_data import MEETINGS, SR, ami, librispeech, normalize, vad_scores

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "docs/results/speech"
M = Path("D:/eykon-cache/models/speech")
THREADS = 4
MAX_CHUNK_S = 28  # Whisper reads at most 30 s; longer pieces are cut evenly
MAX_TOKENS_PER_S = None  # None = sherpa's Whisper default (6 a second, what the phone runs); --max-tokens 15 is the side check
MODELS = {  # name -> (kind, size on disk counted from these files, phone form)
    "whisper-tiny.en": ("whisper", ["tiny.en-encoder.int8.onnx", "tiny.en-decoder.int8.onnx"], "sherpa-onnx Android (ONNX Runtime)"),
    "whisper-base.en": ("whisper", ["base.en-encoder.int8.onnx", "base.en-decoder.int8.onnx"], "sherpa-onnx Android (ONNX Runtime)"),
    "moonshine-tiny": ("moonshine", None, "sherpa-onnx Android (ONNX Runtime)"),
    "moonshine-base": ("moonshine", None, "sherpa-onnx Android (ONNX Runtime)"),
    "faster-whisper-small.en": ("faster", None, "none (CTranslate2 has no Android build): reference only"),
}
DIRS = {"whisper-tiny.en": "sherpa-onnx-whisper-tiny.en", "whisper-base.en": "sherpa-onnx-whisper-base.en",
        "moonshine-tiny": "sherpa-onnx-moonshine-tiny-en-int8", "moonshine-base": "sherpa-onnx-moonshine-base-en-int8",
        "faster-whisper-small.en": "fw-small.en"}


def model_bytes(name):
    d = M / DIRS[name]
    files = MODELS[name][1]
    return sum((d / f).stat().st_size for f in files) if files else sum(p.stat().st_size for p in d.iterdir() if p.suffix in (".onnx", ".bin"))


def recognizer(name):
    import sherpa_onnx
    kind, d = MODELS[name][0], M / DIRS[name]
    if kind == "whisper":
        size = name.split("-")[1]
        return sherpa_onnx.OfflineRecognizer.from_whisper(encoder=str(d / f"{size}-encoder.int8.onnx"), decoder=str(d / f"{size}-decoder.int8.onnx"),
                                                         tokens=str(d / f"{size}-tokens.txt"), language="en", task="transcribe", num_threads=THREADS)
    if kind == "moonshine":
        return sherpa_onnx.OfflineRecognizer.from_moonshine(preprocessor=str(d / "preprocess.onnx"), encoder=str(d / "encode.int8.onnx"),
                                                           uncached_decoder=str(d / "uncached_decode.int8.onnx"),
                                                           cached_decoder=str(d / "cached_decode.int8.onnx"), tokens=str(d / "tokens.txt"), num_threads=THREADS)
    from faster_whisper import WhisperModel
    return WhisperModel(str(d), device="cpu", compute_type="int8", cpu_threads=THREADS)


def transcribe(rec, audio):
    """Text for one piece of audio; pieces over 28 s are cut evenly and the texts joined."""
    n = int(np.ceil(len(audio) / (MAX_CHUNK_S * SR))) or 1
    texts = []
    for part in np.array_split(audio, n):
        if hasattr(rec, "create_stream"):
            s = rec.create_stream()
            if MAX_TOKENS_PER_S:  # only Whisper reads it
                s.set_option("max_tokens_per_second", str(MAX_TOKENS_PER_S))
            s.accept_waveform(SR, part)
            rec.decode_stream(s)
            texts.append(s.result.text)
        else:  # faster-whisper, greedy like the sherpa decoders, no built-in VAD (segments come from ours)
            segs, _ = rec.transcribe(part, language="en", beam_size=1, vad_filter=False, condition_on_previous_text=False)
            texts.append(" ".join(x.text for x in segs))
    return " ".join(t.strip() for t in texts)


def silero(audio):
    import sherpa_onnx
    cfg = sherpa_onnx.VadModelConfig()
    cfg.silero_vad.model = str(M / "silero_vad.onnx")  # defaults: threshold 0.5, min silence 0.5 s, min speech 0.25 s
    cfg.silero_vad.max_speech_duration = MAX_CHUNK_S
    cfg.sample_rate, cfg.num_threads = SR, 1
    vad = sherpa_onnx.VoiceActivityDetector(cfg, buffer_size_in_seconds=len(audio) / SR + 5)
    w = cfg.silero_vad.window_size
    for i in range(0, len(audio), w):
        vad.accept_waveform(audio[i:i + w])
    vad.flush()
    out = []
    while not vad.empty():
        out.append((vad.front.start / SR, (vad.front.start + len(vad.front.samples)) / SR))
        vad.pop()
    return out


def energy(audio, threshold_db, frame=0.03, min_speech=0.25, merge_gap=0.5):
    """Frames louder than `threshold_db` (dBFS), pauses under 0.5 s bridged, pieces under 0.25 s dropped."""
    n = int(frame * SR)
    frames = audio[: len(audio) // n * n].reshape(-1, n)
    db = 20 * np.log10(np.sqrt((frames ** 2).mean(axis=1)) + 1e-9)
    segs, start = [], None
    for i, loud in enumerate(db > threshold_db):
        if loud and start is None:
            start = i
        if not loud and start is not None:
            segs.append([start * frame, i * frame]); start = None
    if start is not None:
        segs.append([start * frame, len(db) * frame])
    merged = []
    for s in segs:
        if merged and s[0] - merged[-1][1] < merge_gap:
            merged[-1][1] = s[1]
        else:
            merged.append(s)
    return [(s, e) for s, e in merged if e - s >= min_speech]


def run_vad():
    """Energy threshold tuned on the headset tuning meetings (best speech found at <= 10 % non-speech marked); then both
    methods scored on every tuning meeting and microphone. The detector is chosen on the headset tuning set (pre-written rule)."""
    sets = {(m, mic): ami(m, mic) for m in MEETINGS["tuning"] for mic in ("headset", "far")}
    sweep = {}
    for t in range(-60, -14, 2):
        scores = [vad_scores(energy(sets[(m, "headset")]["audio"], t), sets[(m, "headset")]["speech"], sets[(m, "headset")]["seconds"]) for m in MEETINGS["tuning"]]
        sweep[t] = {k: float(np.mean([s[k] for s in scores])) for k in ("speech_found", "nonspeech_marked")}
    ok = [t for t, s in sweep.items() if s["nonspeech_marked"] <= 0.10]
    best_t = max(ok, key=lambda t: sweep[t]["speech_found"]) if ok else min(sweep, key=lambda t: sweep[t]["nonspeech_marked"])
    result = {"energy_sweep_headset_tuning": sweep, "energy_threshold_db": best_t, "per_set": {}}
    for (m, mic), d in sets.items():
        for method, fn in (("silero", silero), ("energy", lambda a: energy(a, best_t))):
            t0 = time.perf_counter()
            segs = fn(d["audio"])
            result["per_set"][f"{m}/{mic}/{method}"] = {**vad_scores(segs, d["speech"], d["seconds"]), "segments": len(segs),
                                                        "compute_s": round(time.perf_counter() - t0, 2)}
    head = {meth: {k: float(np.mean([result["per_set"][f"{m}/headset/{meth}"][k] for m in MEETINGS["tuning"]])) for k in ("speech_found", "nonspeech_marked")}
            for meth in ("silero", "energy")}
    passing = [m for m, s in head.items() if s["nonspeech_marked"] <= 0.10]
    result["headset_tuning_mean"] = head
    result["chosen"] = max(passing, key=lambda m: head[m]["speech_found"]) if passing else min(head, key=lambda m: head[m]["nonspeech_marked"])
    (OUT / "vad-tuning.json").write_text(json.dumps(result, indent=1), encoding="utf-8")
    print("vad", head, "chosen", result["chosen"], "energy threshold", best_t)
    return result


def detector():
    v = json.loads((OUT / "vad-tuning.json").read_text(encoding="utf-8"))
    return v["chosen"], (silero if v["chosen"] == "silero" else (lambda a: energy(a, v["energy_threshold_db"])))


def peak_mb():
    import psutil
    mi = psutil.Process().memory_info()
    return round(getattr(mi, "peak_wset", mi.rss) / 2**20)


def wer(refs, hyps):
    pairs = [(normalize(r), normalize(h)) for r, h in zip(refs, hyps) if normalize(r)]
    return float(jiwer.wer([r for r, _ in pairs], [h for _, h in pairs]))


def run_asr(name, split):
    det_name, det = detector()
    rec = recognizer(name)
    audio_s = compute_s = 0.0
    res = {"model": name, "split": split, "detector": det_name, "size_mb": round(model_bytes(name) / 1e6, 1),
           "phone_form": MODELS[name][2], "threads": THREADS}
    refs, hyps, sample = [], [], []
    for uid, audio, text in librispeech(split):
        t0 = time.perf_counter()
        hyp = transcribe(rec, audio)
        compute_s += time.perf_counter() - t0; audio_s += len(audio) / SR
        refs.append(text); hyps.append(hyp)
        if len(sample) < 5:
            sample.append({"id": uid, "ref": normalize(text), "hyp": normalize(hyp)})
    res["librispeech"] = {"utterances": len(refs), "wer": wer(refs, hyps), "examples": sample}
    invented, gap_s = {}, {}
    for mic in ("headset", "far"):
        refs, hyps = [], []
        invented[mic], gap_s[mic] = 0, 0.0
        for meeting in MEETINGS[split]:
            d = ami(meeting, mic)
            t0 = time.perf_counter()
            pieces = [transcribe(rec, d["audio"][int(s * SR):int(e * SR)]) for s, e in det(d["audio"])]
            compute_s += time.perf_counter() - t0; audio_s += d["seconds"]
            refs.append(d["text"]); hyps.append(" ".join(pieces))
            for s, e in d["gaps"]:  # straight to the model, no detector: the worst case for invented words
                e = min(e, s + MAX_CHUNK_S)
                invented[mic] += len(normalize(transcribe(rec, d["audio"][int(s * SR):int(e * SR)])).split())
                gap_s[mic] += e - s
        res[f"ami_{mic}"] = {"meetings": MEETINGS[split], "wer": wer(refs, hyps)}
    res["no_speech_gaps"] = {mic: {"gap_seconds": round(gap_s[mic], 1), "words_invented": invented[mic],
                                   "words_per_minute": round(invented[mic] / max(gap_s[mic], 1) * 60, 2)} for mic in invented}
    res["speed"] = {"audio_s": round(audio_s, 1), "compute_s": round(compute_s, 1), "x_real_time": round(audio_s / compute_s, 2)}
    res["peak_mb"] = peak_mb()
    res["max_tokens_per_second"] = MAX_TOKENS_PER_S or "sherpa default (6)"
    (OUT / f"asr-{split}-{name}{'-cap' + str(MAX_TOKENS_PER_S) if MAX_TOKENS_PER_S else ''}.json").write_text(json.dumps(res, indent=1), encoding="utf-8")
    print(name, split, "libri", round(res["librispeech"]["wer"], 3), "ami headset", round(res["ami_headset"]["wer"], 3),
          "far", round(res["ami_far"]["wer"], 3), "speed", res["speed"]["x_real_time"], "x, peak", res["peak_mb"], "MB")


def choose():
    """The pre-written pass rule, on the tuning results only."""
    r = {n: json.loads((OUT / f"asr-tuning-{n}.json").read_text(encoding="utf-8")) for n in MODELS if (OUT / f"asr-tuning-{n}.json").exists()}
    checks = {n: {"wer_libri_le_20": x["librispeech"]["wer"] <= 0.20, "faster_than_real_time": x["speed"]["x_real_time"] > 1,
                  "phone_form_on_onnx_runtime": MODELS[n][0] != "faster"} for n, x in r.items()}
    passing = [n for n, c in checks.items() if all(c.values())]
    out = {"checks": checks, "passing": passing, "chosen": None}
    if passing:
        fastest = max(passing, key=lambda n: r[n]["speed"]["x_real_time"])
        eligible = [n for n in passing if r[n]["speed"]["x_real_time"] * 2 >= r[fastest]["speed"]["x_real_time"]
                    or r[n]["ami_headset"]["wer"] <= r[fastest]["ami_headset"]["wer"] - 0.05]
        out.update(fastest=fastest, eligible=eligible, chosen=min(eligible, key=lambda n: r[n]["ami_headset"]["wer"]))
    out["chosen_at"] = time.strftime("%Y-%m-%d %H:%M:%S")
    (OUT / "choice.json").write_text(json.dumps(out, indent=1), encoding="utf-8")
    print("choice", out)


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("step", choices=["vad", "asr", "choose", "all"])
    ap.add_argument("--model", choices=list(MODELS))
    ap.add_argument("--split", choices=["tuning", "held"], default="tuning")
    ap.add_argument("--max-tokens", type=int, help="Whisper tokens a second (side check); default: sherpa's own")
    a = ap.parse_args()
    MAX_TOKENS_PER_S = a.max_tokens
    OUT.mkdir(parents=True, exist_ok=True)
    if a.step == "vad":
        run_vad()
    elif a.step == "asr":
        run_asr(a.model, a.split)
    elif a.step == "choose":
        choose()
    else:
        run_vad()
        for split in ("tuning", "held"):
            if split == "held":
                choose()
            for n in MODELS:
                subprocess.run([sys.executable, "-I", __file__, "asr", "--model", n, "--split", split], check=True)
