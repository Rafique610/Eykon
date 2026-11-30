"""EYKO-8: Silero VAD and Moonshine base run with plain ONNX Runtime (no sherpa-onnx), as the phone will run them.

The phone already ships ONNX Runtime; sherpa-onnx would add a second copy of it. This is the recipe the Kotlin port
follows step for step, checked here against sherpa-onnx (the engine EYKO-144 measured): the texts must be identical.
Run: task speech-parity   (LibriSpeech tuning utterances + Silero segments of one AMI meeting)
"""

import sys
from pathlib import Path

import numpy as np
import onnxruntime as ort

sys.path.insert(0, str(Path(__file__).resolve().parent))
from speech_data import SR, ami, librispeech

M = Path("D:/eykon-cache/models/speech")
MOON = M / "sherpa-onnx-moonshine-base-en-int8"
BOS, EOS = 1, 2
MAX_TOKENS_PER_S = 6  # sherpa's own limit for Moonshine, so a loop cannot run forever
VAD_WINDOW, VAD_THRESHOLD, MIN_SILENCE_S, MIN_SPEECH_S, MAX_SPEECH_S = 512, 0.5, 0.5, 0.25, 28.0


def session(path, threads=4):
    o = ort.SessionOptions()
    o.intra_op_num_threads = threads
    return ort.InferenceSession(str(path), o, providers=["CPUExecutionProvider"])


class Moonshine:
    def __init__(self):
        self.pre, self.enc = session(MOON / "preprocess.onnx"), session(MOON / "encode.int8.onnx")
        self.first, self.next = session(MOON / "uncached_decode.int8.onnx"), session(MOON / "cached_decode.int8.onnx")
        self.pieces = [line.rsplit("\t", 1)[0] if "\t" in line else line.rsplit(" ", 1)[0]
                       for line in (MOON / "tokens.txt").read_text(encoding="utf-8").splitlines()]

    def tokens(self, audio):
        feats = self.pre.run(None, {"args_0": audio[None, :].astype(np.float32)})[0]
        enc = self.enc.run(None, {"args_0": feats, "args_1": np.array([feats.shape[1]], np.int32)})[0]
        out = self.first.run(None, {"args_0": np.array([[BOS]], np.int32), "args_1": enc, "args_2": np.array([1], np.int32)})
        ids, limit = [], max(1, int(len(audio) / SR * MAX_TOKENS_PER_S))
        while True:
            tok = int(np.argmax(out[0][0, -1]))
            if tok == EOS or len(ids) >= limit:
                return ids
            ids.append(tok)
            feed = {"args_0": np.array([[tok]], np.int32), "args_1": enc, "args_2": np.array([len(ids) + 1], np.int32)}
            feed.update({f"args_{i + 3}": c for i, c in enumerate(out[1:])})
            out = self.next.run(None, feed)

    def text(self, audio):
        raw = bytearray()
        for t in self.tokens(audio):
            p = self.pieces[t]
            raw += bytes([int(p[3:5], 16)]) if p.startswith("<0x") and p.endswith(">") else p.replace("\u2581", " ").encode("utf-8")
        return raw.decode("utf-8", errors="ignore").strip()


def silero_segments(audio, vad=None):
    """Silero v4 with sherpa-onnx's own rules (silero-vad-model.cc and vad.cc), so the phone runs the detector EYKO-144
    measured: speech starts when p > 0.5 has lasted 0.25 s, continues while p > 0.35, ends after 0.5 s below 0.5;
    a segment starts 2 windows + 0.25 s before the trigger and ends where the silence began; past 28 s the threshold
    goes to 0.9 and the silence to 0.1 s until it ends."""
    vad = vad or session(M / "silero_vad.onnx", threads=1)
    h = np.zeros((2, 1, 64), np.float32)
    c = np.zeros((2, 1, 64), np.float32)
    min_speech, max_speech = int(MIN_SPEECH_S * SR), int(MAX_SPEECH_S * SR)
    thr, min_silence = VAD_THRESHOLD, int(MIN_SILENCE_S * SR)
    cur = temp_start = temp_end = 0
    triggered, seg_start, segs = False, None, []
    for i in range(len(audio) // VAD_WINDOW):
        x = audio[i * VAD_WINDOW:(i + 1) * VAD_WINDOW][None, :]
        p, h, c = vad.run(None, {"x": x, "h": h, "c": c})
        p = float(p[0, 0])
        cur += VAD_WINDOW
        if p > thr and temp_end:
            temp_end = 0
        if p > thr and not temp_start:
            temp_start, speech = cur, False
        elif p > thr and temp_start and not triggered:
            speech = cur - temp_start >= min_speech
            triggered = speech
        elif p < thr and not triggered:
            temp_start = temp_end = 0; speech = False
        elif p > thr - 0.15 and triggered:
            speech = True
        elif p < thr and triggered:
            temp_end = temp_end or cur
            speech = cur - temp_end < min_silence
            if not speech:
                temp_start = temp_end = 0; triggered = False
        else:
            speech = False
        if speech and seg_start is None:
            seg_start = max(cur - 2 * VAD_WINDOW - min_speech, 0)
        if seg_start is not None and not speech:  # ended by silence: the segment ends where the silence began
            segs.append((seg_start, cur - min_silence)); seg_start = None
            thr, min_silence = VAD_THRESHOLD, int(MIN_SILENCE_S * SR)
        elif seg_start is not None and cur - seg_start > max_speech:  # too long: end it at the next short dip
            thr, min_silence = 0.9, int(0.1 * SR)
    if seg_start is not None:
        segs.append((seg_start, cur))
    return [(s / SR, e / SR) for s, e in segs]


if __name__ == "__main__":
    import sherpa_onnx
    from speech_models import recognizer, silero, transcribe
    ours, ref = Moonshine(), recognizer("moonshine-base")
    same = total = 0
    for uid, audio, _ in librispeech("tuning")[:40]:
        a, b = ours.text(audio), transcribe(ref, audio).strip()
        total += 1; same += a == b
        if a != b:
            print("DIFF", uid, "\n  ours  ", a, "\n  sherpa", b)
    d = ami("ES2004a", "headset")
    s_ours, s_ref = silero_segments(d["audio"]), silero(d["audio"])
    print(f"Moonshine texts identical: {same}/{total}; sherpa-onnx {sherpa_onnx.__version__}")
    print(f"Silero segments: ours {len(s_ours)}, sherpa {len(s_ref)}; max boundary difference "
          f"{max((abs(x[0] - y[0]) + abs(x[1] - y[1]) for x, y in zip(s_ours, s_ref)), default=0):.3f} s")
    print("ours  ", [(round(a, 2), round(b, 2)) for a, b in s_ours[:6]])
    print("sherpa", [(round(a, 2), round(b, 2)) for a, b in s_ref[:6]])
