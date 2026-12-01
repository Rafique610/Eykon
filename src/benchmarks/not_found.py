"""EYKO-138 (for EYKO-151): a "not found" cut-off for the frame search, chosen by measurement. Run: task not-found-epic

Phrases were written before any score (docs/results/not-found/phrases.json): 20 things named in the 8 EPIC-Kitchens
clips' narrations, 30 things that cannot be in a kitchen. Frames: every 3 fps frame of those clips, MobileCLIP-S2 image
vectors (the app's model), phrases through the MobileCLIP-S2 text encoder (the app's model). Three rules, as the card
names them, each a number compared with a threshold:
  (a) top          the best frame's cosine with the phrase
  (b) relative     the best cosine minus the phrase's mean cosine over all frames
  (c) neutral      the best cosine minus the neutral phrase's ("a photo") cosine on that same frame
Pass rule (card): at least 80 % of absent phrases rejected, at most 10 % of present phrases lost. Each rule's threshold
is chosen on the tuning half (the highest that loses at most 10 % of present phrases); the held-out half is reported
once. Writes docs/results/not-found/epic-not-found.json.
"""

import json
from pathlib import Path

import numpy as np
import onnxruntime as ort
import open_clip

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "docs/results/not-found"
EPIC = Path("D:/eykon-cache/datasets/epic100/cache")
TEXT_MODEL = Path("D:/eykon-cache/models/mobileclip_s2_text.onnx")
CLIPS = ["P02_119", "P03_06", "P04_14", "P07_13", "P11_24", "P16_02", "P26_11", "P30_01"]
MAX_PRESENT_LOST = 0.10
MIN_ABSENT_REJECTED = 0.80


def unit(x):
    return x / np.linalg.norm(x, axis=-1, keepdims=True)


def rates(rows, half, rule, threshold, split):
    lost = np.mean([rows["present"][ph][rule] < threshold for ph in half["present"][split]])
    rejected = np.mean([rows["absent"][ph][rule] < threshold for ph in half["absent"][split]])
    return {"present_lost": round(float(lost), 3), "absent_rejected": round(float(rejected), 3),
            "passes": bool(lost <= MAX_PRESENT_LOST and rejected >= MIN_ABSENT_REJECTED)}


def main():
    p = json.loads((OUT / "phrases.json").read_text(encoding="utf-8"))
    frames = unit(np.concatenate([np.load(EPIC / f"{c}.npz")["vectors"] for c in CLIPS]).astype(np.float32))
    tok = open_clip.get_tokenizer("MobileCLIP-S2")
    text = ort.InferenceSession(str(TEXT_MODEL), providers=["CPUExecutionProvider"])
    vec = lambda s: unit(text.run(None, {"tokens": tok([s]).numpy().astype(np.int64)})[0][0])
    neutral = frames @ vec(p["neutral"])

    def measures(phrase):
        s = frames @ vec(phrase)
        best = int(np.argmax(s))
        return {"top": float(s[best]), "relative": float(s[best] - s.mean()), "neutral": float(s[best] - neutral[best])}

    rows = {kind: {ph: measures(ph) for ph in p[kind]} for kind in ("present", "absent")}
    half = {kind: {"tuning": p[kind][0::2], "held": p[kind][1::2]} for kind in ("present", "absent")}
    result = {"frames": len(frames), "phrases": rows, "rules": {}}
    for rule in ("top", "relative", "neutral"):
        pres = sorted(rows["present"][ph][rule] for ph in half["present"]["tuning"])
        threshold = pres[int(MAX_PRESENT_LOST * len(pres))]  # keeps at least 90 % of the tuning present phrases
        result["rules"][rule] = {"threshold": round(threshold, 4), "tuning": rates(rows, half, rule, threshold, "tuning"),
                                 "held": rates(rows, half, rule, threshold, "held")}
        print(rule, result["rules"][rule])
    passing = [r for r, x in result["rules"].items() if x["tuning"]["passes"]]
    result["chosen"] = max(passing, key=lambda r: result["rules"][r]["tuning"]["absent_rejected"]) if passing else None
    print("chosen on tuning:", result["chosen"])
    (OUT / "epic-not-found.json").write_text(json.dumps(result, indent=1), encoding="utf-8")


if __name__ == "__main__":
    main()
