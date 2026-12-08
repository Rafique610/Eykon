# /// script
# requires-python = ">=3.11,<3.14"
# dependencies = ["matplotlib==3.9.2"]
# ///
"""Graphs for the Head 9 to 13 documents (EYKO-160), drawn only from raw files in docs/results/.

head9-speech-models.png    word error rate of the four phone candidates, three conditions (speech/asr-tuning-*.json)
head9-speech-detector.png  speech found and non-speech marked, Silero against an energy threshold (speech/vad-tuning.json)
head11-not-found.png       best-frame score of present and absent phrases, and the 0.2407 cut-off (not-found/epic-not-found.json)
head12-stage-times.png     seconds per stage for clip C1 on the Pixel, 1 Dec and the three 2 Dec runs (end-to-end/*.log)

Run from the repo root:  uv run docs/documents/source/figures/heads9_13.py
"""
import json
import re
from collections import OrderedDict
from pathlib import Path

import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt  # noqa: E402

HERE = Path(__file__).parent
RESULTS = HERE.parents[2] / "results"
INK, MUTED, GRID = "#191919", "#666666", "#e4e3df"
# Reference categorical order (dataviz palette.md), never cycled; validated light mode, 3 and 7 slots.
SLOTS = ["#257de0", "#f47230", "#00b894", "#f2a600", "#ee7fac", "#008a17", "#6a4ce2"]
plt.rcParams.update({"font.family": "Arial", "font.size": 10, "text.color": INK, "axes.labelcolor": MUTED})


def axes_style(ax, grid_axis="x"):
    ax.grid(True, axis=grid_axis, color=GRID, linewidth=0.8)
    ax.set_axisbelow(True)
    for side in ("top", "right"):
        ax.spines[side].set_visible(False)
    for side in ("left", "bottom"):
        ax.spines[side].set_color(MUTED)
    ax.tick_params(colors=MUTED)


def save(fig, name):
    fig.savefig(HERE / name, dpi=200, bbox_inches="tight", facecolor="white")
    plt.close(fig)
    print(f"wrote {name}")


def speech_models():
    models = OrderedDict([("whisper-tiny.en", "Whisper tiny.en"), ("whisper-base.en", "Whisper base.en"),
                          ("moonshine-tiny", "Moonshine tiny"), ("moonshine-base", "Moonshine base (chosen)")])
    conds = [("librispeech", "Quiet, one reader (LibriSpeech)"), ("ami_headset", "Meeting, headset mic (AMI)"),
             ("ami_far", "Meeting, far mic (AMI)")]
    data = {m: json.loads((RESULTS / "speech" / f"asr-tuning-{m}.json").read_text(encoding="utf-8")) for m in models}
    fig, ax = plt.subplots(figsize=(7.2, 4.2))
    h = 0.26
    for ci, (key, label) in enumerate(conds):
        ys = [i + (ci - 1) * (h + 0.02) for i in range(len(models))]
        vals = [data[m][key]["wer"] * 100 for m in models]
        ax.barh(ys, vals, height=h, color=SLOTS[ci], label=label)
        for y, v in zip(ys, vals):
            ax.text(v + 0.8, y, f"{v:.1f} %", va="center", fontsize=8, color=INK)
    ax.set_yticks(range(len(models)), list(models.values()))
    ax.invert_yaxis()
    ax.axvline(20, color=MUTED, linewidth=1, linestyle="--")
    ax.text(20.5, -0.62, "20 % pass mark (quiet set)", fontsize=8, color=MUTED, va="bottom")
    ax.set_xlabel("Word error rate, tuning sets (lower is better)")
    ax.set_xlim(0, 66)
    axes_style(ax)
    ax.legend(ncol=3, loc="upper center", bbox_to_anchor=(0.45, -0.14), frameon=False, fontsize=8)
    save(fig, "head9-speech-models.png")


def speech_detector():
    d = json.loads((RESULTS / "speech" / "vad-tuning.json").read_text(encoding="utf-8"))["per_set"]
    sets = [("ES2004a/headset", "ES2004a headset"), ("ES2004b/headset", "ES2004b headset"),
            ("ES2004a/far", "ES2004a far"), ("ES2004b/far", "ES2004b far")]
    fig, axs = plt.subplots(1, 2, figsize=(7.2, 3.0), sharey=True)
    for ax, (measure, title) in zip(axs, [("speech_found", "Speech time found (higher is better)"),
                                          ("nonspeech_marked", "Non-speech marked as speech (lower is better)")]):
        h = 0.36
        for si, (det, label) in enumerate([("silero", "Silero VAD (chosen)"), ("energy", "Energy threshold −40 dBFS")]):
            ys = [i + (si - 0.5) * (h + 0.03) for i in range(len(sets))]
            vals = [d[f"{s}/{det}"][measure] * 100 for s, _ in sets]
            ax.barh(ys, vals, height=h, color=SLOTS[si], label=label)
            for y, v in zip(ys, vals):
                ax.text(v + 1, y, f"{v:.0f}", va="center", fontsize=8)
        ax.set_title(title, fontsize=9, color=INK, loc="left")
        ax.set_xlim(0, 105 if measure == "speech_found" else 30)
        ax.set_xlabel("% of the time")
        axes_style(ax)
    axs[0].set_yticks(range(len(sets)), [n for _, n in sets])
    axs[0].invert_yaxis()
    fig.legend(*axs[0].get_legend_handles_labels(), ncol=2, loc="upper center", bbox_to_anchor=(0.5, -0.02), frameon=False, fontsize=8)
    save(fig, "head9-speech-detector.png")


def not_found():
    d = json.loads((RESULTS / "not-found" / "epic-not-found.json").read_text(encoding="utf-8"))
    removed = set(d["corrected_labels"]["removed_from_absent"])
    cut = d["corrected_labels"]["rules"]["top"]["threshold"]
    groups = [("present", "Present in\nthe clips", SLOTS[0]), ("absent", "Absent\n(not in a kitchen)", SLOTS[1])]
    fig, ax = plt.subplots(figsize=(7.2, 3.2))
    ticks = []
    for gi, (key, label, color) in enumerate(groups):
        items = sorted((v["top"], p) for p, v in d["phrases"][key].items() if p not in removed)
        wrong = []
        for j, (score, phrase) in enumerate(items):
            y = gi + ((j % 5) - 2) * 0.08  # small vertical spread so dots do not hide each other
            ax.scatter(score, y, s=46, color=color, edgecolor="white", linewidth=1.5, zorder=3)
            if (key == "absent" and score >= cut) or (key == "present" and score <= cut + 1e-9):
                wrong.append((y, score, phrase))
        # Wrong calls named in a column beside the group, in the dots' own top-to-bottom order so leader lines never cross.
        for n, (y, score, phrase) in enumerate(sorted(wrong, reverse=True)):
            lx, ly = (0.300, gi + 0.42 - n * 0.13) if key == "absent" else (0.165, gi - 0.18 - n * 0.13)
            ax.annotate(phrase, (score, y), xytext=(lx, ly), fontsize=7.5, va="center",
                        arrowprops={"arrowstyle": "-", "color": MUTED, "linewidth": 0.6})
        ticks.append(f"{label} ({len(items)})")
    ax.axvline(cut, color=INK, linewidth=1.2)
    ax.text(cut + 0.002, -0.72, f"cut-off {cut:.4f}: answer only above (cheese sits on the line)", fontsize=8)
    ax.set_yticks([0, 1], ticks)
    ax.set_ylim(-0.8, 1.55)
    ax.set_xlim(0.15, 0.345)
    ax.set_xlabel("Best frame's MobileCLIP score (EPIC kitchen frames); named dots are wrong calls")
    axes_style(ax)
    save(fig, "head11-not-found.png")


STAGE_RE = re.compile(r"EykonVideo(?:\(\d+\))?: (\w+) (\w{32}): .*?(?:in (\d+) ms|, (\d+) ms)")
SHOWN = ["split", "dedup", "scene", "small_objects", "transcribe", "latest"]


def stage_times(log, pick):
    """{stage: seconds} for the video in [log] chosen by [pick] (a text found in its speech line)."""
    per = {}
    target = None
    for line in log.read_text(encoding="utf-8", errors="replace").splitlines():
        m = STAGE_RE.search(line)
        if not m:
            continue
        stage, vid, ms = m.group(1), m.group(2), int(m.group(3) or m.group(4))
        per.setdefault(vid, {})[stage] = ms / 1000
        if stage == "speech" and pick in line:
            target = vid
    return per[target] if target else next(iter(per.values()))


def e2e_stages():
    e2e = RESULTS / "end-to-end"
    runs = [("1 Dec, unplugged,\nairplane mode", stage_times(e2e / "pixel-2026-12-01-run.log", "in 74.5 s"))]
    for n in (1, 2, 3):
        runs.append((f"2 Dec run {n}, plugged in,\nvideo playing", stage_times(e2e / f"pixel-2026-12-02-run{n}.log", "in 74.5 s")))
    fig, ax = plt.subplots(figsize=(7.2, 3.4))
    for ri, (label, st) in enumerate(runs):
        left = 0.0
        parts = [(s, st.get(s, 0.0)) for s in SHOWN] + [("other stages", sum(v for k, v in st.items() if k not in SHOWN))]
        for si, (name, sec) in enumerate(parts):
            ax.barh(ri, sec, left=left, height=0.55, color=SLOTS[si], edgecolor="white", linewidth=2,
                    label=name.replace("_", " ") if ri == 0 else None)
            left += sec
        ax.text(left + 1, ri, f"{left:.0f} s", va="center", fontsize=8.5)
    ax.set_yticks(range(len(runs)), [r[0] for r in runs], fontsize=8)
    ax.invert_yaxis()
    ax.set_xlabel("Seconds of work per stage, clip C1 (74.5 s, own narration), Pixel 9 Pro XL")
    ax.set_xlim(0, 105)
    axes_style(ax)
    ax.legend(ncol=4, loc="upper center", bbox_to_anchor=(0.5, -0.22), frameon=False, fontsize=8)
    save(fig, "head12-stage-times.png")
    for label, st in runs:
        print(label.replace("\n", " "), {k: round(v, 1) for k, v in st.items()}, "sum", round(sum(st.values()), 1))


if __name__ == "__main__":
    speech_models()
    speech_detector()
    not_found()
    e2e_stages()
