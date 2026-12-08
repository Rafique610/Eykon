"""The final Ego4D NLQ run on the phone (card EYKO-185); rules in docs/results/2026-12-07-ego4d-final-preregistration.md.
    task ego4d-final -- questions            writes D:/eykon-cache/ego4d/phone/questions.tsv (id, clip file, question)
    task ego4d-final -- score <answers.jsonl> <pulled memories.db> [name]
                                             writes docs/results/ego4d/<name>-C-<date>.json (scores only, no Ego4D text)
    task ego4d-final -- official <answers.jsonl> <out.json>
                                             measure B in the format of Ego4D's own NLQ scorer, for the scorer check
    task ego4d-final -- vqmq <pulled memories.db>
                                             VQ (last seen) and MQ (actions) on set C, as ego4d_eval.py scores them, from
                                             the phone's stored sightings and actions and from the laptop run

answers.jsonl comes from the debug hook (AskBench): "a" is the Ask screen's answer (measure A), "b" the frame search
over the question's own video (measure B). Question ids are "<clip uid>#<n>", n counted as in ego4d_eval.py.
"""
import datetime
import json
import math
import random
import sqlite3
import sys
from collections import defaultdict
from pathlib import Path

from src.benchmarks.ego4d_select import set_dir

EGO = Path("D:/eykon-cache/ego4d")
ANN = EGO / "v2/annotations"
PHONE = EGO / "phone"
OUT = Path("docs/results/ego4d")
HALF = 1.5
SEED, RESAMPLES = 185, 10_000


def questions() -> list[dict]:
    """Every NLQ question of set C with a text and an answer window, in a fixed order."""
    sel = set((set_dir("C") / "clip_uids.txt").read_text().split())
    rows = []
    for v in json.loads((ANN / "nlq_val.json").read_text())["videos"]:
        for c in v["clips"]:
            if c["clip_uid"] not in sel:
                continue
            n = 0
            for ann in c["annotations"]:
                for qi, q in enumerate(ann["language_queries"]):
                    if not q.get("query") or q.get("clip_start_sec") is None:
                        continue
                    rows.append({"id": f"{c['clip_uid']}#{n}", "clip": c["clip_uid"], "video": v["video_uid"], "query": q["query"],
                                 "gt": (q["clip_start_sec"], q["clip_end_sec"]),
                                 "ann": ann["annotation_uid"], "qi": qi,
                                 "area": "people" if (q.get("template") or "").startswith("People") else "objects"})
                    n += 1
    return rows


def write_questions() -> None:
    rows = questions()
    PHONE.mkdir(parents=True, exist_ok=True)
    text = "".join(f"{r['id']}\t{r['clip']}.mp4\t{' '.join(r['query'].split())}\n" for r in rows)
    (PHONE / "questions.tsv").write_text(text, encoding="utf-8", newline="\n")
    print(f"{len(rows)} questions ({sum(r['area'] == 'people' for r in rows)} people) -> {PHONE / 'questions.tsv'}")


def tiou(a, b) -> float:
    inter = max(0.0, min(a[1], b[1]) - max(a[0], b[0]))
    return inter / (max(a[1], b[1]) - min(a[0], b[0]) + 1e-9)


def window(p: dict) -> tuple[float, float] | None:
    """A proof's stretch: its window when it has one, else its second ± 1.5 s."""
    if p.get("start_s") is not None and p.get("end_s") is not None:
        return p["start_s"], p["end_s"]
    t = point(p)
    return None if t is None else (t - HALF, t + HALF)


def point(p: dict) -> float | None:
    """The second a proof shows: its frame or its words."""
    return p.get("at_s") if "at_s" in p else p.get("t_s")


def judge(answers: list[tuple[tuple[float, float], float] | None], gt, k: int) -> dict:
    """answers: (window, second) per proof, best first; None for a proof from another video."""
    wide = (gt[0] - HALF, gt[1] + HALF)
    top = [x for x in answers[:k] if x is not None]
    out = {f"hit@{k}": any(wide[0] <= t <= wide[1] for _, t in top)}
    out |= {f"R@{k} {x}": any(tiou(w, gt) >= x for w, _ in top) for x in (0.3, 0.5)}
    return out


def wilson(p: float, n: int, z: float = 1.96) -> tuple[float, float]:
    if n == 0:
        return 0.0, 0.0
    d = 1 + z * z / n
    c = (p + z * z / (2 * n)) / d
    h = z * math.sqrt(p * (1 - p) / n + z * z / (4 * n * n)) / d
    return round(100 * (c - h), 1), round(100 * (c + h), 1)


def by_video(rows: list[dict], key: str) -> tuple[float, float]:
    """95 % interval by resampling videos (questions of one video are not independent)."""
    groups = defaultdict(list)
    for r in rows:
        groups[r["video"]].append(r[key])
    vids = sorted(groups)
    rng = random.Random(SEED)
    stats = []
    for _ in range(RESAMPLES):
        pick = [x for v in rng.choices(vids, k=len(vids)) for x in groups[v]]
        stats.append(sum(pick) / len(pick))
    stats.sort()
    return round(100 * stats[int(0.025 * RESAMPLES)], 1), round(100 * stats[int(0.975 * RESAMPLES) - 1], 1)


def chance(db: sqlite3.Connection, video_id: str | None, gt) -> float:
    """The share of the video's kept frames inside the widened answer window: what a random kept frame scores."""
    if video_id is None:
        return 0.0
    times = [t for (t,) in db.execute("SELECT t_s FROM frames WHERE video_id = ? AND kept = 1", (video_id,))]
    return sum(gt[0] - HALF <= t <= gt[1] + HALF for t in times) / len(times) if times else 0.0


def score(answers_path: str, db_path: str, name: str = "final") -> None:
    qs = {q["id"]: q for q in questions()}
    got = {}
    for line in Path(answers_path).read_text(encoding="utf-8").splitlines():
        if line.strip():
            r = json.loads(line)
            got[r["id"]] = r
    db = sqlite3.connect(db_path)
    rows = defaultdict(list)
    for qid, q in qs.items():
        r = got.get(qid, {})
        video = r.get("video_id")
        a = r.get("a") or {"found": False, "proofs": []}
        own = [(window(p), point(p)) if p.get("video_id") == video and video is not None and point(p) is not None else None
               for p in a["proofs"]]
        b = [(window(h), point(h)) for h in (r.get("b") or [])]
        row = {"q": qid, "video": q["video"], "processed": video is not None, "a found": bool(a["found"]),
               "chance@1": chance(db, video, q["gt"])}
        row |= {f"A {k}": v for kk in (1, 5) for k, v in judge(own, q["gt"], kk).items()}
        row |= {f"B {k}": v for kk in (1, 5) for k, v in judge(b, q["gt"], kk).items()}
        rows[q["area"]].append(row)
    result = {"date": datetime.date.today().isoformat(), "set": "C", "answers": Path(answers_path).name,
              "missing": sorted(set(qs) - set(got))}
    for area, rs in rows.items():
        keys = [k for k, v in rs[0].items() if isinstance(v, bool) and k != "processed"]
        summary = {"n": len(rs), "videos": len({r["video"] for r in rs}), "not processed": sum(not r["processed"] for r in rs),
                   "chance@1": round(100 * sum(r["chance@1"] for r in rs) / len(rs), 1)}
        for k in keys:
            p = sum(r[k] for r in rs) / len(rs)
            summary[k] = {"pct": round(100 * p, 1), "by_video_95": by_video(rs, k), "wilson_95": wilson(p, len(rs))}
        summary["per_question"] = {r["q"]: {k: r[k] for k in keys} for r in rs}
        result[area] = summary
    OUT.mkdir(parents=True, exist_ok=True)
    out = OUT / f"{name}-C-{result['date']}.json"
    out.write_text(json.dumps(result, indent=1) + "\n", encoding="utf-8")
    for area in rows:
        s = result[area]
        print(area, f"n={s['n']}", f"chance@1={s['chance@1']}",
              {k: v["pct"] for k, v in s.items() if isinstance(v, dict) and "pct" in v})
    print("->", out)


def official(answers_path: str, out_path: str) -> None:
    """Measure B's top 5 windows in the format of Ego4D's own NLQ scorer (episodic-memory, evaluate_ego4d_nlq.py)."""
    got = {}
    for line in Path(answers_path).read_text(encoding="utf-8").splitlines():
        if line.strip():
            r = json.loads(line)
            got[r["id"]] = r
    results = []
    for q in questions():
        wins = [list(w) for w in (window(h) for h in (got.get(q["id"], {}).get("b") or [])) if w]
        results.append({"clip_uid": q["clip"], "annotation_uid": q["ann"], "query_idx": q["qi"],
                        "predicted_times": wins or [[0.0, 0.0]]})
    Path(out_path).write_text(json.dumps({"version": "1.0", "challenge": "ego4d_nlq_challenge", "results": results}), encoding="utf-8")
    print(f"{len(results)} predictions -> {out_path}")


def phone_run(db_path: str):
    """The phone's stored data per clip in ego4d_eval's run_of shape: kept frames (time, action, objects) and crop vectors."""
    import numpy as np
    db = sqlite3.connect(db_path)
    ids = {name[:-4]: vid for vid, name in db.execute("SELECT video_id, display_name FROM videos") if name}

    def run(uid: str):
        frames = {fid: {"t": t, "action": action, "objects": []} for fid, t, action in db.execute(
            "SELECT f.id, f.t_s, s.action FROM frames f LEFT JOIN scene_records s ON s.frame_id = f.id "
            "WHERE f.video_id = ? AND f.kept = 1 ORDER BY f.t_s", (ids[uid],))}
        crops = []
        for fid, blob in db.execute("SELECT frame_id, embedding FROM object_sightings WHERE video_id = ? ORDER BY id", (ids[uid],)):
            frames[fid]["objects"].append({"crop": len(crops)})
            crops.append(np.frombuffer(blob, "<f4"))
        return list(frames.values()), None, np.array(crops).reshape(-1, 512)
    return run


def vqmq(db_path: str) -> None:
    from src.benchmarks import ego4d_eval
    ego4d_eval.SET = "C"
    result = {"date": datetime.date.today().isoformat(), "set": "C"}
    for who, run in (("phone", phone_run(db_path)), ("laptop October", ego4d_eval.run_of)):
        v = ego4d_eval.vq(run)["objects (last seen)"]
        for k in ("success", "seen"):
            v[f"{k} wilson_95"] = wilson(v[k] / 100, v["n"])
        result[who] = {"vq": v, "mq": ego4d_eval.mq(run=run)}
        print(who, {k: x for k, x in v.items() if k != "per_question"}, result[who]["mq"]["summary"])
    out = OUT / f"vq-mq-C-{result['date']}.json"
    out.write_text(json.dumps(result, indent=1) + "\n", encoding="utf-8")
    print("->", out)


if __name__ == "__main__":
    if sys.argv[1] == "questions":
        write_questions()
    elif sys.argv[1] == "score":
        score(*sys.argv[2:])
    elif sys.argv[1] == "official":
        official(*sys.argv[2:])
    elif sys.argv[1] == "vqmq":
        vqmq(*sys.argv[2:])
    else:
        raise SystemExit(__doc__)
