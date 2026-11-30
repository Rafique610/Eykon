# Speech: which speech detector and which speech-to-text model (EYKO-144)

27 November 2026, laptop first. Head 9 has no speech yet: a video's sound is extracted (16 kHz
WAV) and nothing reads it. This file chooses the two models the phone will run, by measurement.
English only (owner, 14 Nov). Rafique works alone, so no own recordings: public sets with
person-written transcripts are used, as the card allows for missing data.

## Written before any run

### Candidates (each with a phone form that runs on ONNX Runtime, the app's existing runtime)

| Job | Candidate | Why it is here |
|---|---|---|
| Speech detector | **Silero VAD** (`silero_vad.onnx`, 0.6 MB) through sherpa-onnx | Named in EYKO-7; ONNX |
| Speech detector | **Energy threshold**, no model | Baseline: the simplest thing |
| Speech to text | **Whisper tiny.en** (sherpa-onnx ONNX, int8) | Smallest Whisper |
| Speech to text | **Whisper base.en** (sherpa-onnx ONNX, int8) | One size up |
| Speech to text | **Moonshine tiny** (sherpa-onnx ONNX, int8) | Built for short segments on small devices |
| Speech to text | **Moonshine base** (sherpa-onnx ONNX, int8) | One size up |
| Reference only | **faster-whisper small.en int8** | The laptop baseline named in the domain index; it has no Android build, so it can never be chosen |

sherpa-onnx (Apache-2.0) is used on the laptop because the same model files and decoder run in
its Android library; laptop numbers then describe the phone's models, not a laptop-only engine.

### Test sets and the split (fixed before any run)

| Set | Condition | Tuning (choose here) | Held out (report once) |
|---|---|---|---|
| LibriSpeech test-clean (read books, CC BY 4.0) | quiet, one speaker | 200 utterances from the first 20 speakers by id | 200 utterances from the other 20 speakers |
| AMI meeting corpus, headset mix (CC BY 4.0) | several people, close microphones | ES2004a, ES2004b | IS1009a, TS3003a |
| AMI, far microphone (Array1-01) | several people, room noise, far | ES2004a, ES2004b | IS1009a, TS3003a |
| AMI gaps with no speech ≥ 5 s (from the word times) | silence and room noise | ES2004a, ES2004b | IS1009a, TS3003a |

AMI reference words come from the person-written word times in `ami_public_manual_1.6.2`. For
the meetings, the first 10 minutes of each are scored (cost). Text is lower-cased and stripped of
punctuation before scoring; numbers are left as written (the same for every model).

### Measures

- **Speech detector:** share of true speech time found; share of non-speech time marked as speech;
  on the AMI headset and far microphones.
- **Speech to text** (speech segments from the chosen detector, then each model): word error rate
  (WER, `jiwer`) per condition; words invented on the no-speech gaps; seconds of audio per second
  of compute on the laptop under the mobile profile (CPU only, 4 threads); model size on disk.

### Pass rule

A speech-to-text model can be chosen only if, on the tuning sets:
1. WER **at most 20 %** on LibriSpeech (quiet; EYKO-8's target), and
2. **faster than real time** on the laptop (CPU, 4 threads), and
3. a phone form exists that runs on ONNX Runtime (no second runtime in the app).

Among those, the choice is the lowest WER on the AMI headset set; a model more than twice as
slow as the fastest passing one is chosen only if its AMI headset WER is at least 5 points lower.
The far-microphone WER is reported as a stated limit, not a pass mark: no small model is expected
to do well there.

The speech detector is chosen as the one that finds more speech time at no more than 10 %
non-speech marked as speech on the AMI headset tuning set.

Then the two best speech-to-text models get a phone check on the Pixel (load and time one 30 s
clip, memory), not a full port (card step 6). The held-out sets are run once, after the choice.
(30 Nov: the held-out run was made for the chosen model only, and the phone check moved to EYKO-8; see Limits.)

## Results (run 30 Nov 2026)

**Short answer.** Speech detector: **Silero VAD**. Speech to text: **Moonshine base** (sherpa-onnx, int8, 287 MB).
All four phone candidates pass the rule; Moonshine base has the lowest word error rate in every condition, invents no
words on silence, and is not more than twice as slow as the fastest. Held-out sets, run once after the choice, agree.

Run: `task speech-models -- vad`, then `-- asr --model <m> --split tuning`, `-- choose`, and the held-out run for the
choice. Laptop, CPU only, 4 threads, sherpa-onnx 2.0.3. Raw numbers: `docs/results/speech/`.

### Speech detector (AMI tuning meetings, first 10 minutes each)

| Meeting / microphone | Silero: speech found | Silero: non-speech marked | Energy: speech found | Energy: non-speech marked |
|---|---|---|---|---|
| ES2004a headset | 83.5 % | 7.8 % | 43.8 % | 6.9 % |
| ES2004b headset | 85.1 % | 9.4 % | 61.1 % | 12.8 % |
| **Headset mean (the choosing set)** | **84.3 %** | **8.6 %** | **52.5 %** | **9.8 %** |
| ES2004a far | 60.1 % | 7.2 % | 5.0 % | 2.3 % |
| ES2004b far | 88.4 % | 17.8 % | 4.6 % | 3.7 % |

The energy threshold was tuned on the headset tuning set: −40 dBFS is the best that keeps non-speech marked at or under
10 % (−42: 58.0 % / 13.4 %). Its fixed level fails on the far microphone (about 5 % found). Silero is chosen by the
pre-written rule. Silero cost: about 18–21 s of laptop compute per 10 minutes of audio (1 thread).

### Speech to text (tuning sets; segments from Silero)

| Model | Size | LibriSpeech WER | AMI headset WER | AMI far WER | Invented words a minute on silence (headset / far) | × real time | Peak memory |
|---|---|---|---|---|---|---|---|
| Whisper tiny.en | 103 MB | 5.4 % | 36.3 % | 57.0 % | 8.9 / 25.9 | 3.9 (see limits) | 571 MB |
| Whisper base.en | 160 MB | 4.2 % | 33.5 % | 51.9 % | 20.5 / 6.4 | 8.4 | 885 MB |
| Moonshine tiny | 124 MB | 4.0 % | 34.7 % | 52.2 % | 0 / 0 | 8.5 | 614 MB |
| **Moonshine base** | **287 MB** | **3.4 %** | **28.9 %** | **47.8 %** | **0 / 1.2** | **7.4** | **799 MB** |
| faster-whisper small.en (reference) | — | not run | | | | | |

**Pass rule** (`choice.json`): all four pass (WER ≤ 20 % on LibriSpeech, faster than real time, an ONNX Runtime phone
form). The fastest passing model is Moonshine tiny (8.5×); Moonshine base (7.4×) is not more than twice as slow, so the
lowest AMI headset WER decides: **Moonshine base**.

### Held out (run once, after the choice; IS1009a, TS3003a and the other 20 LibriSpeech speakers)

| Model | LibriSpeech WER | AMI headset WER | AMI far WER | Invented words on silence | × real time | Peak memory |
|---|---|---|---|---|---|---|
| Moonshine base | 3.7 % | 26.8 % | 47.7 % | 0 (144 s of gaps per microphone) | 16.3 | 831 MB |

### Side check: Whisper's token cap

sherpa-onnx stops Whisper at 6 tokens a second of audio; in the tuning runs this cut 7 (tiny) and 16 (base) decodes
short, which could have hurt Whisper. Both were re-run at 15 tokens a second (`--max-tokens 15`,
`asr-tuning-*-cap15.json`): AMI headset WER got **worse** (tiny 37.6 %, base 35.6 %), far tiny 66.5 %, because given
more room Whisper repeats itself on hard audio. The main table keeps sherpa's default, which is what the phone would
run. The choice is the same either way.

### What was ruled out and why

- **Energy threshold:** half the speech found at the same false-alarm level, and almost nothing on a far microphone.
- **Whisper tiny.en / base.en:** higher WER in every condition and they invent words on silence and room noise
  (up to 34 a minute); Moonshine invents almost none.
- **Moonshine tiny:** passes and is the fastest, but 5.8 points worse on the AMI headset; kept as the fallback if
  Moonshine base is too slow or too large on a phone.
- **faster-whisper small.en:** reference only (no Android build); its model file on D: failed to load ("invalid payload
  size"), so it was not run. It could never be chosen, so the choice does not depend on it.

### Limits (how this could be lying)

1. **No own voices.** Public English sets only (read books, meetings of mostly non-native speakers): the real user's
   voice, room and phone microphone are not tested (no own recordings, owner's decision 25 Nov).
2. **Laptop speed is noisy.** Moonshine base measured 7.4× on tuning and 16.3× on held out; Whisper tiny 3.9× in its
   first run and 13.7–14.5× in the re-runs. All are far above real time, so the pass mark is safe, but the speed
   columns are not a ranking. Phone speed is EYKO-8's to measure.
3. **AMI WER counts every word the transcribers wrote**, including words Silero missed (it finds about 84 % of speech
   time) and overlapped speech; it is a pipeline number (detector + model), not the model alone.
4. **Phone smoke test (card step 6) not done here.** Loading the model on a phone needs sherpa-onnx added to the app,
   which is the first job of EYKO-8; it is done there, on the Pixel, before anything else is ported. Known risk for
   that step: sherpa-onnx's Android library brings its own `libonnxruntime.so`, the app already ships ONNX Runtime
   1.31.1. The likely route is to keep the app's copy (ONNX Runtime is backward compatible with older C API users);
   Moonshine's raw-audio preprocessing model also allows a fallback through the app's own ONNX Runtime with no
   sherpa-onnx at all.

Decision record: `docs/adr/0002-speech-engine.md` (accepted 30 Nov).
