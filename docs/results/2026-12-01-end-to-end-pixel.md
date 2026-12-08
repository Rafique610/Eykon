# End to end on the Pixel: pick, put away, ask (EYKO-154), 1 December 2026

Head 12 acceptance run, following `docs/phone-kit/run-end-to-end.md` (clips and seven questions with answers fixed
before the run). Rafique ran the phone (picker, airplane mode, unplugged); the agent prepared, logged, typed the
questions and judged them against the fixed answers. **Pixel only so far**; the A32 pass and the voice questions are not
done yet. The three timed runs, the reboot check, duplicates, place and the frame list were added on 2 December (section below).
The clean timing (unplugged, nothing playing, fixed library) and the reboot with the whole log kept were added on 7 December.

**Verdict: the whole product works on one phone with no laptop and no network, but answers only 4 of 7 right.** The two
"what did they say" questions lose to a visually similar frame, and a transcript proof shows the wrong second.

## Device sheet

| | |
|---|---|
| Phone | Pixel 9 Pro XL, Android 17 |
| App | built from `b18bd13` (feature/video-memory: speech EYKO-7/8, one Ask screen EYKO-151) |
| Library before | 23 videos, all ready, speech back-filled (59 speech segments, 14 transcript chunks) |
| Backup | app data 839 MB, `D:/eykon-cache/backups/eyko154-2026-12-01/app-data.tar` (sha256 `ef86fc85…`) |
| During processing | airplane mode on, unplugged (owner); battery 99 % → 97 % at most (read after plugging back in) |
| Free storage | 0.9 GB before |

## Processing (raw log `end-to-end/pixel-2026-12-01-run.log`, recorded on the phone while offline)

| Clip | Length | Added → ready | Kept frames | Speech | Transcript | Notes |
|---|---|---|---|---|---|---|
| C1 kit `…094359202` | 74.5 s | **59 s** (22:08:31 → 22:09:30) | 10 of 224 | 6 segments, 14.3 s | 38 words, 4.0× real time | the owner's own narration ("I'm putting my keys down on the table …") |
| C3 meeting | 600 s | **~92 s** (job 22:09:20 → 22:10:52) | 0 of 1,856 (all dark: black picture, expected) | 39 segments, 443 s | 1,098 words, **9.5× real time** | |
| C2 glasses `…094903187` | 75 s | not added | | | | the picker added C1 twice instead (see duplicates) |

Stage times, C1: split 7.4 s, filter 1.0 s, dedup 6.3 s, scene 6.2 s, small_objects 17.5 s, speech 0.9 s, transcribe
3.6 s, latest 9.5 s. Peak native memory in the log: 1,005 MB (dedup, C3). **No crash and no out-of-memory**; Android
closed other background apps for room (Play Store, a game, WebView), never Eykon.

### Duplicates (card step 3, EYKO-152)

- C1's second add was refused: `refused PXL_20261014_094359202.mp4: This video is already saved (recorded 2026-10-14).`
- But C1's **first** add was accepted although the library already held C1 from 14 October (`19cfc266…`, 74.5 s): rows
  saved before fingerprints existed have no `content_hash`, so they are never matched. The library now holds C1 twice,
  and answers show the same moment twice (Q1). C2's old copy (`51f5aa8d…`) answered Q2.

## The seven questions (typed; screenshots `end-to-end/pixel-2026-12-01-q1…q7.png`, log `…-ask-logcat.txt`)

| # | Question | Top answer | Right? | Time |
|---|---|---|---|---|
| Q1 | where are my keys | C1, 14 Oct 14:46, at 46 s: "pen, keys and desk …" (keys on the desk) | ✅ | 0.20 s |
| Q2 | where are my glasses | C2, 14 Oct 14:50, at 17 s: "wallet, glasses and earbuds …", said "I'm putting my glasses down on the table" | ✅ | 0.19 s |
| Q3 | what is the selling price of the remote | a C1 frame captioned "keys, **remote** and desk" (the phone, misnamed); the meeting's price is not in the top proofs | ❌ | 0.20 s |
| Q4 | what did they say about losing the remote | the same kind of C1 "remote" frame | ❌ | 0.20 s |
| Q5 | what was happening on the whiteboard | the meeting: "try out the whiteboard … their favourite animal", but shown **at 2 min 4 s** (said at about 4:08–4:22), and the same quote twice | ❌ (right content, wrong time) | 0.18 s |
| Q6 | where is my passport | "I could not find that in your notes or videos." | ✅ | 0.15 s |
| Q7 | did I see a giraffe | "I could not find that in your notes or videos." | ✅ | 0.23 s |

**4 of 7 right; 2 of 2 absent questions correctly not found; every answer under 0.25 s.**

## Failures (each becomes its own card; app code is not changed in this card)

1. **A weak frame beats a transcript that holds the question's words (Q3, Q4)** → EYKO-177. The frame channel lets "remote" frames
   in (the detector calls the phone a remote; MobileCLIP scores them over the cut-off), and RRF ranks frame + caption of
   one moment above the meeting chunk that contains "selling price … remote". Log: `ask "what is the selling price of
   the remote" words=[selling, price, remote] hits={notes=0, frames=5, video_words=12, …} proofs=[frames, frames,
   frames, frames, video_words]`.
2. **A transcript proof shows its chunk's start, not the matched words' time (Q5)** → EYKO-178; overlapping chunks (30 words) give
   the same quote twice. Proof `at 2 min 4 s` for words said at about 4:10.
3. **Old videos without a fingerprint are added again (C1)** → EYKO-152 (comment added).
4. **Typing by adb dropped letters** on this phone's keyboard (test harness only, not the app): the first attempt asked
   garbled questions and was thrown away; the questions were then typed one character at a time and the text box read
   back before every Ask.

After EYKO-177 and EYKO-178 were fixed the same evening, the seven questions were asked again: **7 of 7 right**
(`2026-12-01-ask-fixes.md`, screenshots in `end-to-end/after-177-178/`).

## 2 December: three timed runs, reboot mid-job, duplicates, place, frame list

Second Pixel session, agent alone on the phone over USB (owner not holding it). App built from `da80717`
(feature/video-memory with the frame list, EYKO-49). Backup first: 863 MB, `D:/eykon-cache/backups/eyko154-2026-12-02/app-data.tar`
(sha256 `d80ea769…`); restored afterwards (below).

**Conditions differ from 1 Dec, so these times are not directly comparable:** phone **plugged in** (AC) and on Wi-Fi
(adb over USB), battery 70 %, 32.7 °C; a YouTube video was playing in picture-in-picture during runs 1 to 3; the library
held 25 videos and grew by one per run (the `latest` stage compares against the whole library).

### Three runs of C1 (card step 2)

Each run adds a byte-different copy of C1 (the clip plus 1 to 3 empty `free` atoms, as in the Head 3 harness, because the
app refuses identical bytes) through the picker, then Home. Raw logs `end-to-end/pixel-2026-12-02-run1…3.log`.

| stage (s) | run 1 | run 2 | run 3 | median | worst |
|---|---|---|---|---|---|
| **added → ready** | 95.9 | 92.4 | 91.8 | **92.4** | 95.9 |
| split (frames + audio, one pass) | 9.7 | 8.6 | 8.2 | 8.6 | 9.7 |
| filter | 1.1 | 1.0 | 0.9 | 1.0 | 1.1 |
| dedup | 6.7 | 6.0 | 6.0 | 6.0 | 6.7 |
| scene | 12.0 | 10.7 | 11.0 | 11.0 | 12.0 |
| small_objects | 24.7 | 25.2 | 25.4 | 25.2 | 25.4 |
| transcribe | 3.9 | 3.6 | 3.6 | 3.6 | 3.9 |
| embed_texts | 0.9 | 0.4 | 0.3 | 0.4 | 0.9 |
| latest | 27.3 | 28.6 | 28.7 | 28.6 | 28.7 |

Every run gave the same output: 10 of 224 frames kept (less sharp 199, duplicate 15), 6 speech segments, 38 words,
54 sightings, place 33.6562, 73.0172. Peak native memory 739 MB (dedup). No crash, no out-of-memory.
**Slower than the single 1 Dec run (59 s):** `latest` 9.5 → 28.6 s and `small_objects` 17.5 → 25 s. Not explained
here; candidates are the larger library (`latest`) and the video playing in picture-in-picture. Worth one clean re-run
(unplugged, nothing else playing) before quoting a number.

### Reboot in the middle of a job (card step: one reboot)

A fourth copy was added; `adb reboot` at 20:58:47, after `scene` and during `small_objects`. Logs
`end-to-end/pixel-2026-12-02-reboot-before.log` and `…-reboot-after.log`.

- Boot finished 20:59:42. Without opening the app, Android started Eykon at **21:00:54** (`Start proc … for broadcast
  androidx.work.impl.background.systemalarm.RescheduleReceiver`) and ran `VideoJobWorker`; the job was ready at **21:02:03**
  (`Worker result SUCCESS`, job row `done`, `attempts` 0).
- Same output as the clean runs (224 frames, 10 scene records, 8 audio segments, 1 transcript chunk, 11 texts, 54
  sightings): nothing written twice.
- Which stage it resumed at is **not proven**: the boot filled the log buffer and the app's lines from 21:00:55 to 21:01:31
  were overwritten. The times point to the cut stage, not the start: 69 s from the app starting to ready, against 92 s for a
  whole run and about 58 s from `scene`'s end to ready in the clean runs (the rest is loading models after a cold boot). A run with `logcat -G 16M` or the app's own
  file log would settle it.

### Duplicates both ways (EYKO-152) and the place (EYKO-127)

- Byte-different copies are accepted (four times above); re-adding `C1-run1.mp4` after its bytes were stored is refused:
  `refused C1-run1.mp4: This video is already saved (recorded 2026-10-14).` Screenshot
  `end-to-end/pixel-2026-12-02-duplicate-refused.jpg`. (The 1 Dec gap stands: old rows without a fingerprint are not matched.)
- Place kept on every new add: "Saved. Recorded 14 Oct 2026, 14:45, 75 s, at 33.6562, 73.0172."

### Frame list (EYKO-49, merged today)

- C1 (14 Oct, 74.5 s): 224 decoded, 10 kept at 1.0, 20.7, 26.7, 32.7, 43.0, 46.7, 48.0, 52.3, 54.3, 71.7 s, each with
  thumbnail, caption, action and place; dropped 214 = less sharp 199 + duplicate 15. Matches the phone's `memories.db` and
  Zara's Infinix check exactly. Screenshot `end-to-end/pixel-2026-12-02-frame-list.jpg`.
- C3 meeting: 1856 decoded, 0 kept, all "dark" (brightness 16.0 on every frame, a black picture as made).
  `end-to-end/pixel-2026-12-02-frame-list-meeting.jpg`.

### Restore

App stopped; the four test videos' folders removed and `databases/`, `no_backup/` (job queue) and `shared_prefs/` put back
from the backup; test copies deleted from the gallery folder. The app then showed "Saved videos (25)" as before, and
"where are my keys" gave the 1 Dec answer (14 Oct 14:46, at 46 s, "pen, keys and desk") in 1.3 s (first ask, cold).

### Q1 and Q3 by voice (card step 5)

The owner spoke both questions on the Ask tab (Voice Memo); the screen was recorded
(`end-to-end/pixel-2026-12-02-voice.mp4`), the answers read from `EykonAsk` in logcat. Phone on Wi-Fi.

| # | Spoken | Heard as | Top answer | Right? | Time |
|---|---|---|---|---|---|
| Q1 | where are my keys | "where are my keys" | 14 Oct 14:46, at 46 s: "pen, keys and desk …" (as typed) | ✅ | 0.35 s |
| Q3 | what is the selling price of the remote | "what is the selling price of the remote" | the meeting at 6 min 13 s: "selling price is supposed to be twenty five euro" | ✅ | 0.28 s |

**Caveat:** Voice Memo hands the speech to Google's recogniser (`RecognizerIntent`), not to the app's own speech model.
This run was on Wi-Fi; in airplane mode it fails (next section). Small wording slip: the voice prompt on the Ask tab says "Speak your memory
note...".

### Voice in airplane mode: does not work

Same two questions, airplane mode on and Wi-Fi off (checked from the laptop: `Active default network: none`, ping
"Network is unreachable"); screen recorded (`end-to-end/pixel-2026-12-02-voice-offline.mp4`). **Neither question reached
the app** (no `EykonAsk` line). Google's log, every attempt:

```
SodaSpeechRecognizer: Offline recognizer - start listening
SodaSpeechRecognizer: Initialize Soda [locale: en-PK], [applicationDomain: AMBIENT_ONESHOT]
SodaSpeechRecognizer: Failed to get language pack of required locale: error 12
NetworkSpeechRecognizer: #failWithException
NetworkSpeechRecognizer: Recognizer network error
```

The phone's language is English (Pakistan); Google has no offline speech pack for `en-PK` on it, so it falls back to its
online recogniser, which needs the network. Eykon shows nothing: the old answer stays on screen and no error is given.

**So, as built, typed questions are offline and voice questions are not.** Ways out (a decision, and app code, so its own
card, not this one): (a) ask Google for US English with "prefer offline" and have the person download that pack;
(b) transcribe the spoken question with the app's own speech model, already on the phone for video audio (EYKO-8), so
voice needs no Google service at all; (c) at the least, say so on screen when voice fails.

### 7 December: voice in airplane mode with the app's own model (EYKO-179)

The owner chose (b). The Ask tab now records the question (`AudioCaptureService`, 16 kHz WAV in the app's cache),
Silero VAD keeps the speech and Moonshine base writes it down, the same engine as the videos' speech; the recording is
deleted straight after, and the model is freed (about 0.8 GB). The notes mic (Capture tab) now does the same; nothing in
the app opens Google's recogniser any more (`git grep RecognizerIntent android/app/src/main` finds nothing).

Airplane mode, no network. First round (owner, `EykonAsk` log): Q1 "where are my keys" heard as "There are my keys."
twice and right once, all three answered with the keys, because the search only uses "keys"; Q3 heard word for word
and answered at 6:13; one try came out as "Well, I'm a". Second round, Q1 five times with the recordings kept (a debug
build only, removed again after):

| Try | Speech found at | Heard |
|---|---|---|
| 1 | 1.86–2.89 s | "Where are my keys?" |
| 2 | 0.87–1.95 s | "Where are my keys?" |
| 3 | 0.90–2.37 s | "There are maggies." |
| 4 | 0.77–1.87 s | "Where are my keys?" |
| 5 | 0.84–2.11 s | "There are my keys." |

Writing a question down takes 1.4–1.7 s on the phone; asking it, about 0.2 s.

**Is the start cut?** No. Every recording has sound from 0.2–0.3 s in and the speech starts at 0.77 s or later, with
the right and the wrong tries looking the same, so the mic is not clipping the "w".

**Known limit:** Moonshine base sometimes hears "where" as "there" in the owner's accent (2 of 5, and 2 of 3 in the
first round), and now and then a word at the end comes out wrong ("maggies"). With "keys" heard the answer is still
right; with "maggies" it is not. Not checked: whether the speech detector drops the first few milliseconds of the
"w" (the per-sample look at the kept recordings did not run). Possible later step (not built): show what was heard and
let the person fix it before it is asked.

**Spoken note (Capture tab).** Airplane mode on, Wi-Fi off (`ping 8.8.8.8`: "Network is unreachable"): "the spare key
is under the mat" was heard as "The spare keys is under the mat." in 1.6 s (`EykonNote` log); the text is shown in the
box to check, the owner fixed "keys" and saved it as an audio note (screenshot on EYKO-179). A first note, "My passport
is in the blue drawer.", was heard word for word, but Wi-Fi was on then, so it does not count as offline. No Google
recogniser line (`SodaSpeech`, `NetworkSpeechRecognizer`) in the log.

## 7 December: clean timing ×3, and the reboot with the whole log kept

App built from `feature/video-memory` 6d46ec3. Backup first: 863 MB, 276 entries,
`D:/eykon-cache/backups/eyko154-2026-12-07/app-data.tar` (sha256 `f9872f26…`); restored afterwards (below).

### Three clean runs of C1 (card step 2)

**Conditions:** phone **unplugged** (`AC powered: false`, `USB powered: false`), airplane mode on with the mobile radio
off and Wi-Fi on only for wireless adb (the app sends nothing), no media playing (0 playing sessions), no battery saver,
thermal status 0. Battery 66 → 64 %, 24.9 → 26.7 °C. The library was kept at **23 videos for every run**: both earlier
C1 copies were deleted in the app first (EYKO-66), and each run's C1 was deleted again before the next, because since
EYKO-152 a byte-different copy counts as the same video. Each run: the picker, C1, Home; nothing else touched.
Raw logs `end-to-end/pixel-2026-12-07-run1…3.log`.

| stage (s) | run 1 | run 2 | run 3 | median | worst | 2 Dec median | 1 Dec |
|---|---|---|---|---|---|---|---|
| **added → ready** | 101.4 | 95.4 | 96.4 | **96.4** | 101.4 | 92.4 | 59 |
| split (frames + audio, one pass) | 12.9 | 10.8 | 12.7 | 12.7 | 12.9 | 8.6 | 7.4 |
| filter | 1.3 | 1.1 | 0.9 | 1.1 | 1.3 | 1.0 | 1.0 |
| dedup | 7.0 | 5.9 | 5.9 | 5.9 | 7.0 | 6.0 | 6.3 |
| scene | 11.6 | 11.0 | 10.8 | 11.0 | 11.6 | 11.0 | 6.2 |
| small_objects | 23.4 | 23.4 | 23.2 | 23.4 | 23.4 | 25.2 | 17.5 |
| speech | 1.0 | 0.9 | 0.9 | 0.9 | 1.0 | | 0.9 |
| transcribe | 4.2 | 3.8 | 3.7 | 3.8 | 4.2 | 3.6 | 3.6 |
| embed_texts | 1.0 | 0.4 | 0.3 | 0.4 | 1.0 | 0.4 | |
| latest | 28.0 | 28.0 | 28.0 | 28.0 | 28.0 | 28.6 | 9.5 |

Same output every run: 10 of 224 frames kept (less sharp 199, duplicate 15), 6 speech + 2 sound segments, 38 words, 11
texts, 54 sightings. Peak native memory 738 MB (dedup). No crash, no out-of-memory.

**What this settles:** unplugged, nothing playing and a fixed library give the same time as 2 Dec (96 s against 92 s),
so neither charging, the picture-in-picture video nor the growing library explains the gap. **The 1 Dec run is the odd
one:** scene, small_objects and latest were faster then (scene 0.62 s a frame against 1.1 s; small_objects 17.5 s
against 23.4 s; latest 9.5 s against 28.0 s), while filter, dedup and transcribe match. Not explained; what differed on
1 Dec was the battery at 99 %, the app build (`b18bd13`) and C1 being the first job after the picker. **Quote 96 s (median of three) for C1 on the Pixel**, and 59 s only as a single earlier reading.

### Reboot in the middle of a job, whole log kept

The log was streamed to the laptop over USB from before the reboot and again from the moment adb came back, so the boot
could not overwrite it (full log 17.6 MB, kept with the backup; the lines that matter in
`end-to-end/pixel-2026-12-07-reboot.log`). Phone plugged in for this part, airplane mode on.

| time | what |
|---|---|
| 14:35:14.8 | C1 picked (`read`), library 23 |
| 14:35:55.1 | `scene` done; `small_objects` starts (it takes about 23 s) |
| 14:36:04 | `adb reboot`: `small_objects` cut part-way, its line never written |
| 14:36:48 | boot finished; the phone stays locked (`RUNNING_LOCKED`: the app's data is not readable before the first unlock) |
| 14:36:52 | unlocked by the owner; Eykon **not** opened |
| 14:37:24 | Android starts Eykon by itself: `Start proc … for broadcast …systemalarm.RescheduleReceiver` |
| 14:37:25 | `Starting work for com.eykon.memory.video.VideoJobWorker` |
| 14:39:01 | **first stage line after the boot is `small_objects`**: no `split`, `filter`, `dedup` or `scene` again |
| 14:41:23 | `finish …: ready`; `Worker result SUCCESS` |

- **Resumed at the stage that was cut, not from the start: now proven** (the 2 Dec gap).
- Nothing written twice: 224 frames, 10 kept, 10 scene records, 8 audio segments, 1 transcript chunk, 11 texts,
  54 sightings, the same as the clean runs; the job row is `done`, stage `finish`, `attempts` 0.
- The stages after the boot were 4 to 6 times slower than in the clean runs (small_objects 92 s, speech 5.7 s,
  transcribe 23 s, latest 106 s): the phone's own work after a boot. 3 min 59 s from Eykon starting to ready.

### Restore

App stopped; all of the app's folders replaced from the backup (copied to the phone first and checked: same sha256).
276 entries, 844 MB; `memories.db` and its WAL identical to the backup. The app shows "Saved videos (25)" as before
and "where are my keys" gives the same answer (14 Oct 14:46, at 46 s). Airplane mode turned off again; the copy on the
phone deleted.

## Not done yet (card steps)

- The A32 pass (clean install, models load, peak memory, one run) and the three-phone comparison: needs the A32 on the cable.
- Why the 1 Dec run was faster (see 7 December).
- "Last seen" (EYKO-135) not checked against the clips here. Deleting a video (EYKO-66) exists and was used on 7 December.

## How this could be lying

One run, a cool phone that was charged to 99 %; seven questions judged by the agent against answers fixed beforehand,
not a score. The battery reading was taken after plugging back in.
