"""EYKO-144: the speech test sets and their person-written truth, as fixed in docs/results/2026-11-27-speech-models-laptop.md.

LibriSpeech test-clean: 40 speakers; tuning = the first 20 speaker ids (numeric order), held out = the other 20; per
speaker its first 10 utterances (sorted by id), so 200 + 200. AMI: the first 10 minutes of ES2004a/b (tuning) and
IS1009a, TS3003a (held out), headset mix and far microphone (Array1-01); truth from the person-written word times.
Data lives on D: only (`D:/eykon-cache/datasets/speech`), never in git.
"""

import re
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

import numpy as np
import soundfile as sf

DATA = Path("D:/eykon-cache/datasets/speech")
LIBRI = DATA / "librispeech/LibriSpeech/test-clean"
AMI = DATA / "ami"
AMI_ZIP = AMI / "ami_public_manual_1.6.2.zip"
SR = 16_000
AMI_SECONDS = 600  # first 10 minutes of each meeting (cost), fixed before any run
MEETINGS = {"tuning": ["ES2004a", "ES2004b"], "held": ["IS1009a", "TS3003a"]}
MICS = {"headset": "Mix-Headset", "far": "Array1-01"}
WORD_GAP_MERGE = 0.3  # pauses shorter than this between words count as speech (normal pauses inside a sentence)
MIN_SILENCE_GAP = 5.0  # "no speech" stretches used for the invented-words test


def normalize(text):
    """Lower case, no punctuation (apostrophes kept inside words, hyphens become spaces); numbers left as written."""
    text = text.lower().replace("-", " ")
    text = re.sub(r"[^a-z0-9' ]+", " ", text)
    text = re.sub(r"(^|\s)'|'(\s|$)", " ", text)
    return " ".join(text.split())


def librispeech(split):
    """[(utterance id, float32 audio, reference text)] for 'tuning' or 'held'."""
    speakers = sorted((p for p in LIBRI.iterdir() if p.is_dir()), key=lambda p: int(p.name))
    chosen = speakers[:20] if split == "tuning" else speakers[20:]
    out = []
    for spk in chosen:
        texts = {}
        for trans in spk.glob("*/*.trans.txt"):
            for line in trans.read_text(encoding="utf-8").splitlines():
                uid, text = line.split(" ", 1)
                texts[uid] = text
        for uid in sorted(texts)[:10]:
            chapter = uid.split("-")[1]
            audio, sr = sf.read(spk / chapter / f"{uid}.flac", dtype="float32")
            assert sr == SR
            out.append((uid, audio, texts[uid]))
    return out


def ami_words(meeting):
    """Every speaker's spoken words (no punctuation marks) as (start, end, word), in time order."""
    words = []
    with zipfile.ZipFile(AMI_ZIP) as z:
        for name in z.namelist():
            if name.startswith(f"words/{meeting}.") and name.endswith(".words.xml"):
                for el in ET.fromstring(z.read(name)).iter():
                    if el.tag == "w" and el.get("punc") != "true" and el.get("starttime") and el.text:
                        words.append((float(el.get("starttime")), float(el.get("endtime")), el.text))
    return sorted(words)


def merge(intervals, gap):
    out = []
    for s, e in sorted(intervals):
        if out and s - out[-1][1] <= gap:
            out[-1][1] = max(out[-1][1], e)
        else:
            out.append([s, e])
    return [tuple(x) for x in out]


def ami(meeting, mic, seconds=AMI_SECONDS):
    """The first `seconds` of one meeting: audio, reference text, true speech intervals and the no-speech gaps (>= 5 s)."""
    audio, sr = sf.read(AMI / f"{meeting}.{MICS[mic]}.wav", dtype="float32", frames=seconds * SR)
    assert sr == SR
    words = [w for w in ami_words(meeting) if w[0] < seconds]
    speech = merge([(s, min(e, seconds)) for s, e, _ in words if e > s], WORD_GAP_MERGE)
    gaps, last = [], 0.0
    for s, e in merge([(s, min(e, seconds)) for s, e, _ in words], 0.0):
        if s - last >= MIN_SILENCE_GAP:
            gaps.append((last, s))
        last = max(last, e)
    if seconds - last >= MIN_SILENCE_GAP:
        gaps.append((last, float(seconds)))
    return {"audio": audio, "text": " ".join(w for _, _, w in words), "speech": speech, "gaps": gaps,
            "seconds": len(audio) / SR}


def frame_mask(intervals, seconds, step=0.01):
    """True for each 10 ms step inside any interval."""
    mask = np.zeros(round(seconds / step), dtype=bool)
    for s, e in intervals:
        mask[int(s / step):int(np.ceil(e / step))] = True
    return mask


def vad_scores(found, truth, seconds):
    """Share of true speech time found, and share of non-speech time marked as speech."""
    f, t = frame_mask(found, seconds), frame_mask(truth, seconds)
    return {"speech_found": float((f & t).sum() / max(t.sum(), 1)), "nonspeech_marked": float((f & ~t).sum() / max((~t).sum(), 1)),
            "true_speech_s": float(t.sum() / 100), "found_s": float(f.sum() / 100)}
