# ADR 0002: Which speech detector and speech-to-text model the phone runs

**Status:** **Accepted** by the owner (Rafique), 30 November 2026. Proposed the same day.
**Decided by:** Rafique (owner, works alone from 25 Nov). Runs made by Rafique with the agent; Zara Tahir (card owner) was unavailable.
**Card:** EYKO-144 · **Head:** 9 (Audio and speech) · **Feeds:** EYKO-7 (speech segments), EYKO-8 (transcripts on the phone).
**Supersedes:** the domain index's "phone engine (whisper.cpp tiny.en / base.en) measured at the phone gate", named before any measurement.

## Decision

1. **Speech segments: Silero VAD** (`silero_vad.onnx`, 0.6 MB, MIT), sherpa-onnx defaults (threshold 0.5, at least 0.5 s
   of silence to end a segment, segments at most 28 s).
2. **Speech to text: Moonshine base, English** (sherpa-onnx int8 export, 287 MB, MIT), run through sherpa-onnx.
3. **Fallback:** Moonshine tiny (124 MB) if Moonshine base is too slow or too large on the phones (EYKO-8 measures it).

## Why

Measured on the laptop under the mobile profile (CPU only, 4 threads), on public English sets with person-written
transcripts. The pass rule and the choosing rule were written before any run
(`docs/results/2026-11-27-speech-models-laptop.md`).

| | Moonshine base | Next best |
|---|---|---|
| LibriSpeech WER (quiet, read speech) | 3.4 % (held out 3.7 %) | Moonshine tiny 4.0 % |
| AMI meetings, headset WER | 28.9 % (held out 26.8 %) | Whisper base.en 33.5 % |
| AMI meetings, far microphone WER | 47.8 % (held out 47.7 %) | Whisper base.en 51.9 % |
| Words invented on silence | 0–1.2 a minute | Whisper: up to 34 a minute |
| Speed, laptop | 7.4–16.3× real time | all candidates far above real time |

Silero finds 84 % of the speech time at 8.6 % non-speech marked on the headset meetings; an energy threshold finds
52 % at the same level and about 5 % on a far microphone.

## What we accept (the costs)

- **Size:** 287 MB of model files on the phone, more than Whisper base.en (160 MB). Pushed with the other models,
  never in the APK.
- **Memory:** about 0.8 GB peak on the laptop while transcribing; to be measured on the phones in EYKO-8.
- **A second native library:** sherpa-onnx's Android library. It ships its own `libonnxruntime.so`, and the app already
  ships ONNX Runtime 1.31.1; EYKO-8 must make one copy serve both, or fall back to running Moonshine's ONNX files
  through the app's own ONNX Runtime (its preprocessing model takes raw audio, so no feature code is needed).

## Limits of the evidence

No own voices or rooms (no recordings, owner's decision); laptop speed varies a lot between runs; AMI word error
includes the detector's misses; the phone was not tested yet. Details: the results file, "Limits".

## Update, 30 November (EYKO-7, 8): no sherpa-onnx in the app

The phone runs the same model files on the app's own ONNX Runtime, with sherpa-onnx's decoding and segmenting rules
copied into `SpeechEngine.kt` (the fallback named above, taken first because EYKO-7 forbids a second runtime). Checked
against sherpa-onnx on the laptop: Moonshine text identical on 40 of 40 utterances, Silero segments the same count on
8 recordings with boundaries within 0.13 s. On the Pixel: 3.7–4.3× real time, phone text identical to the laptop's
on the quiet clip and 3 % different on the meeting clip. `docs/results/2026-11-30-speech-on-phone.md`.

## When to revisit

- EYKO-8 shows Moonshine base slower than real time on the Pixel, or too large in memory: take Moonshine tiny.
- The one-library problem has no clean answer: run Moonshine through the app's ONNX Runtime directly.
- A non-English user: every candidate here is English only.
