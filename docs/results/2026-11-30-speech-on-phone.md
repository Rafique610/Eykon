# Speech on the phone: segments and transcripts (EYKO-7, EYKO-8), 30 November 2026

Head 9. A video's sound is now found, cut and written down on the phone, and the words become searchable like the
captions. Engine chosen by EYKO-144 (ADR 0002): Silero VAD v4 for speech segments, Moonshine base (English, int8) for
the words. Rafique, Pixel 9 Pro XL (Android 17), with the agent; one batched step for both cards.

**Short answer.** Both stages run in the app's job on the Pixel. On two clips with real speech the phone's text is the
laptop's text (identical on the quiet clip, 3 % different on the meeting), its speech segments are identical, every
chunk is searchable, and a word from each transcript is found through the keyword index. Transcribing runs at
3.7–4.3× real time; the whole job took 20 s for 64 s of speech and 42 s for a 3-minute meeting; peak memory 1.18 GB.

## What was built

| Stage | File | Writes |
|---|---|---|
| `speech` (EYKO-7) | `video/VideoSpeech.kt` → `SpeechEngine.speechSegments` | `audio_segments`: speech segments (Silero) and loud non-speech runs between them (100 ms windows over −40 dB, at least 0.3 s, both starting values); loudness in dB, never −∞ |
| `transcribe` (EYKO-8) | `video/VideoSpeech.kt` → `SpeechEngine.words` | `transcript_chunks`: the words of every speech segment, cut like the notes (195 words, 30 overlap), `start_s`/`end_s` from the words, `language` "en", `confidence` = mean token probability, `speaker` NULL |

- Placed between `embed_images` and `embed_texts`, so `embed_texts` (unchanged) turns the chunks into `video_texts`
  rows, keyword index and `text_vec` vectors. `VideoPipeline.VERSION` 6 redoes older videos from after `embed_images`.
- `SpeechEngine.kt` is the only file that knows the engine. Models load on first use and are released after each
  video's transcription (about 0.8 GB while loaded). Every call is one at a time (see "Found and fixed").
- Idempotent: each stage deletes the video's rows first, in one transaction.

### No sherpa-onnx in the app

EYKO-144 measured the models through sherpa-onnx. Its Android library brings a second `libonnxruntime.so` beside the
app's ONNX Runtime 1.31.1, and EYKO-7 says to add no new runtime. So the phone runs the same model files on the app's own
ONNX Runtime, with sherpa's decoding and segmenting rules copied over. The recipe was proven on the laptop first
(`src/benchmarks/speech_plain_ort.py`, `task speech-parity`) against sherpa-onnx 2.0.3:

| Check | Result |
|---|---|
| Moonshine base text, 40 LibriSpeech utterances | **40 / 40 identical** |
| Silero segments, 8 AMI recordings (10 min each, headset and far) | same count on all 8; boundaries within 0.13 s (≤ 4 windows of 32 ms) |

Moonshine has no word times, so a segment's time is shared out evenly between its words. Segments are at most about
28 s, so a word's time is off by a few seconds at most; a chunk's start and end come from its first and last words.

## Pixel run (`VideoSpeechPhoneTest`)

Two clips made by `task speech-phone -- clips`: real speech with a person-written transcript, black picture at 3 fps,
AAC sound, so they go through every stage of the job like a picked video. Own in-memory database, never `memories.db`.
The laptop's text is the same recipe on the same audio, decoded from the mp4.

| Clip | Speech / length | WER, phone | WER, laptop | Phone vs laptop | Speech segments phone / laptop (max boundary diff) | Sound segments | Transcribe speed | Whole job | Mean confidence | Keyword check |
|---|---|---|---|---|---|---|---|---|---|---|
| Quiet: LibriSpeech held-out speakers | 55.5 s / 64.5 s | 7.95 % | 7.95 % | **0 %** | 8 / 8 (0.000 s) | 2 | 3.7× real time | 19.9 s | 0.938 | "April": found |
| Meeting: AMI IS1009a headset, first 3 min (held out) | 108.2 s / 180 s | 23.2 % | 25.7 % | 3.1 % | 8 / 8 (0.000 s) | 19 | 4.3× real time | 42.5 s | 0.913 | "chair": found |

Peak memory of the test process: 1,184 MB (the whole job: detectors, MobileCLIP, bge and the speech models).
Raw: `docs/results/speech/phone/` (`result-*.json` from the phone, `quiet.json`/`meeting.json` with the reference and
laptop text, `score.json`, `pixel-2026-11-30-logcat.txt`).

The quiet clip's WER (7.95 %) is above EYKO-144's per-utterance 3.7 % because here the utterances are joined and
re-cut by Silero, as a real video would be: words at the cuts are lost or doubled. It is under the card's 20 % target.

## Found and fixed

- **Crash when two jobs transcribed at once.** On the first run the test's job and the app's own job (adding speech to
  the phone's 22 older videos) used the speech models together; one released them while the other was running
  (native SIGSEGV). Every `SpeechEngine` call is now synchronised; the re-run passed with both jobs active, no crash.
- **Pixel storage.** The phone was too full to reinstall (436 MB free). With the owner's yes, the unused OWLv2 model
  (148 MB, replaced by YOLOE on 15 Oct) and `eval_clips_old/` (199 MB, copies on D:) were deleted from the app's folder.

## Limits (how this could be lying)

1. **Public voices only.** No own recordings (owner's decision 25 Nov); the user's voice, room and phone microphone are
   not tested. The EYKO-143 per-condition tables (quiet, noisy, two people, 30 minutes each) are not done.
2. **Two clips, one phone.** 4 minutes of audio on the Pixel; the A32 and Infinix are not run (Pixel by default).
3. **Word times are spread, not measured** (Moonshine gives none).
4. The test clips' video track runs longer than the sound (83.7 s and 202.7 s against 64.5 s and 180 s), a side effect
   of how they were made; it adds silent frames, not speech.
5. Speed was measured with the app's own job running beside the test, so it is if anything an underestimate.

## Done-when check (EYKO-8 / EYKO-7)

- Every chunk has start, end, language and confidence; chunks inside the video; the link stage passed (jobs `done`).
- The engine is named in one Kotlin file only (`SpeechEngine.kt`).
- JVM suite: 130 tests, 0 failures, including `VideoSpeechTest` (a tone between silences gives one sound segment,
  silence gives no rows, chunking equals the notes chunker, tokens become words inside the segment).
- Not done: `heads/head9.json` (no Head 9 file exists yet; the head documents are EYKO-160).
