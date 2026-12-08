# End-to-end run: pick a video, put the phone away, ask, get an answer with proof

The acceptance run for Heads 9 to 12, the same on every phone: EYKO-154 (Pixel, one A32 pass) and EYKO-153 (Infinix).
Written 1 December 2026, **before any run**; the questions and their answers below are fixed and are not changed after.

## Clips

| # | Clip | What it is | Why |
|---|---|---|---|
| C1 | `PXL_20261014_094359202.mp4` (S1-01, 1:14, 186 MB) | Object kit, classroom front desk: Keys A, a phone and a pen put down; the phone and pen picked up; **Keys A left on the front desk** (`D:/eykon-cache/datasets/evals/clips/log.xlsx`) | "where is X now" |
| C2 | `PXL_20261014_094903187.mp4` (S1-02, 1:14, 188 MB) | Classroom window sill: wallet, glasses, earbuds put down; wallet and earbuds picked up; **glasses left on the window sill** (same log) | "where is X now" |
| C3 | `meeting-10min.mp4` (10:00, black picture, AMI IS1009a headset mix, held-out meeting, CC BY 4.0) | Four people plan a new TV remote control; person-written transcript with word times | speech, long clip (≥ 8 min), "what did they say", "what was happening" |

No own speech clip exists (no recording sessions, owner's decision 25 Nov), so the speech and the long clip are one public
meeting. C3 is made from the AMI file with the existing clip maker (black picture, so its frames carry no objects; it
tests the sound path only):

```
uv run --no-project --python 3.10 --with onnxruntime --with imageio-ffmpeg --with jiwer --with soundfile --with numpy==2.2.6 python -I -c "import sys; sys.path.insert(0, 'src/benchmarks'); from speech_phone import make_video; from speech_data import ami; make_video('meeting-10min', ami('IS1009a', 'headset', seconds=600)['audio'])"
```
 The clip files go to the phone's gallery
(`/sdcard/Movies/Eykon-run/`) and are added through the app's picker like any video.

## Questions (fixed before the run)

| # | Question (typed) | Kind | Right answer (from the clip's own record) | Right if the top proof is … |
|---|---|---|---|---|
| Q1 | where are my keys | where is X now | Keys A on the classroom front desk (C1) | a C1 frame showing the keys on the desk |
| Q2 | where are my glasses | where is X now | glasses on the classroom window sill (C2) | a C2 frame showing the glasses on the sill |
| Q3 | what is the selling price of the remote | what did I say | "selling price is supposed to be twenty five Euro" (C3, 6:07–6:15) | a C3 moment between 6:00 and 6:30 whose quote has the price |
| Q4 | what did they say about losing the remote | what did I say | it should beep when you clap, because people lose them (C3, 9:04–9:28) | a C3 moment between 9:00 and 9:45 about losing it / beeping |
| Q5 | what was happening on the whiteboard | what was happening | drawing animals on the white board: a fat cat, then a snake (C3, 4:22–5:47) | a C3 moment between 4:15 and 6:00 about drawing |
| Q6 | where is my passport | absent | in no video | "I could not find that" |
| Q7 | did I see a giraffe | absent | in no video | "I could not find that" |

Asked typed first; then Q1 and Q3 again **by voice**. Judged by the person running it, right or wrong against this table.

## Steps

1. **Device sheet**: model, Android version, free storage, battery %, app commit (`git rev-parse --short HEAD`), build
   installed with `adb install -r` (never `connectedDebugAndroidTest`). Back up the app's data first (it holds real videos).
2. Copy C1–C3 to the gallery folder. **Airplane mode on, phone unplugged.** `adb logcat -c`; start a raw `EykonVideo` log.
3. In the app, Video tab: add C1, C2, C3 through the picker. Press Home, open two other apps, lock the screen. Do not
   reopen Eykon until the notification says the videos are ready.
4. Record: time until each video is ready, stage times from the log, battery drop, peak memory, storage added.
5. Ask Q1–Q7 typed on the Ask tab; then Q1 and Q3 by voice. For each: the answer, the proofs, time to answer, right or
   wrong. Screenshot every answer; screen-record the asking part.
6. Q6 and Q7 must say "I could not find that".
7. Reboot the phone in the middle of one job: does it continue, and by which path (log lines).
8. Airplane mode stayed on throughout; note any prompt that asked for a network.

**Not in this run** (the feature does not exist yet, each has its own card): deleting a video (EYKO-66), the "Last seen"
list (EYKO-135), the frame list (EYKO-49), time-range answers such as "between 3 and 4 pm" (EYKO-150).

## Results go to

`docs/results/<date>-end-to-end-<phone>.md`, raw logs and screenshots in `docs/results/end-to-end/`. No people's faces
in committed images.
