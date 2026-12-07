# EYKO-153: end to end on the Infinix (pick a video, put the phone away, ask, get an answer with proof)

7 December 2026, one run, Zara Tahir. Script: `docs/phone-kit/run-end-to-end.md`. Raw logs, screenshots and the screen recording of the typed questions (`infinix-asking-typed.mp4`; its first seconds still show the last answer of the discarded pass): `docs/results/end-to-end/infinix-*`.

## Device sheet

| | |
|---|---|
| Phone | Infinix X670, MT6781V, Android 13, 7.9 GB RAM |
| Free storage | 44 GB |
| App | `feature/video-memory` @ `0bc8674`, `adb install -r` |
| Speech models | `silero_vad.onnx` and `moonshine-base-en/` from Rafique; SHA-256 checked on the laptop and on the phone against his `SHA256SUMS.txt` |
| Battery | 70 % at unplug, 68 % when all three were ready (unplugged about 10 min) |
| Temperature | 27.1 C at unplug, 31.9 C when plugged back in (not sampled in between, so the highest is not known) |
| Network | airplane mode on for the whole run (checked at each stage), Do Not Disturb on |
| Library | emptied first (data backed up), so only the three clips could answer |
| Clips | C1 `PXL_20261014_094359202.mp4` (75 s), C2 `PXL_20261014_094903187.mp4` (75 s), C3 `meeting-10min.mp4` from Rafique (**619 s**, not the 600 s the plan says; speech stage reports 600 s of audio) |

## Time until ready (phone unplugged, screen locked, two other apps opened)

| Clip | Added | Ready | Minutes from adding (they queue) |
|---|---|---|---|
| C1 | 11:31:48 | 11:33:49 | 2.0 |
| C2 | 11:32:18 | 11:36:56 | 4.6 |
| C3 | 11:32:42 | 11:43:17 | 10.6 |

Eykon was not reopened until its notification had gone (reported 11:43). Stage times are in `infinix-processing-eykonvideo.txt`. C3: all 1,856 frames dropped as dark (black picture, expected); 39 speech segments, 1,096 words, 7 chunks. Its `transcribe` line says 120 s of work but came 311 s after the `speech` line; the cause of the gap was not measured.

Memory: native up to 731 MB in the stage logs; one sample of the whole process while processing showed 1.04 GB PSS (not a measured peak). Storage added by the three videos: about 25 MB of files and 2 MB of database.

## Questions (typed), judged against the fixed table

| # | Question | Top proof | Time | Verdict |
|---|---|---|---|---|
| Q1 | where are my keys | C1 at 46 s, keys on the desk | 248 ms | right |
| Q2 | where are my glasses | C2 at 17 s, glasses **held in a hand** above a table | 280 ms | **wrong** (the table asks for the glasses on the sill; the second proof shows them lying on a desk) |
| Q3 | what is the selling price of the remote | C3 at 6:13, "selling price is supposed to be twenty five euro" | 298 ms | right |
| Q4 | what did they say about losing the remote | C3 at 9:11, "people lose them, they can't find it" | 385 ms | right |
| Q5 | what was happening on the whiteboard | C3 at 4:21, "try out the whiteboard" | 275 ms | **borderline**: inside 4:15 to 6:00, but the quote does not mention drawing |
| Q6 | where is my passport | "I could not find that in your notes or videos." | 278 ms | right |
| Q7 | did I see a giraffe | the same | 307 ms | right |

Q2 is wrong by the fixed rule. As a clue it was still useful: the top proof shows the glasses at the table in clip 2, and the second proof shows them lying on a desk. For finding an object, the app's aim is to give any clue to where it was left, so whether this rule is too strict is a question for the team.

**5 of 7 right, 1 wrong, 1 borderline.** Both absent questions said "could not find". The first question of the session took 2,404 ms (before the recorded pass); the others 221 to 473 ms. Times are the app's own figure on screen.

By voice (spoken by Zara, airplane mode): Q1 heard as "Where are my keys", Q3 as "What is the selling price of the remote"; both gave the same proof as typed (250 and 272 ms).

A first typed pass was thrown away from Q4 on: the test script left words from earlier questions in the box. The table is the second, clean pass.

## Delete one video (EYKO-66), then ask again

C3 deleted in the app. Q3 again: the price answer is **gone**, but the app did **not** say "could not find": it answered with C1 at 20 s ("keys, remote and desk ... inside a car"), matching the word "remote". See failures.

## Reboot in the middle of a job

C3 added again; the phone was restarted 20 s after its `speech` line, so `transcribe` was running (11:58:55). Unlocked about 11:59:50. Eykon did **not** start by itself in 5 minutes (`infinix-reboot-wait.txt`); auto-start for Eykon was Prohibited, as found (see EYKO-173). Opened at 12:05:05: it continued at `transcribe` (earlier stages not repeated) and was ready at 12:06:51.

## Network

Airplane mode stayed on through processing, typing, voice and the reboot. Zara saw no prompt asking for a connection; the screenshots and the recording show none.

## Failures, for their own cards (nothing was fixed here)

1. **Q2:** the top proof for "where are my glasses" is not the resting place (a useful clue all the same, see under the questions).
2. **After delete:** a question whose answer no longer exists returns an unrelated moment instead of "could not find". Log: `infinix-answer-q3-after-delete.txt`.
3. **Captions:** C1 at 20 s is captioned "inside a car" (it is a classroom desk).
4. **Reboot:** the job does not resume until the app is opened while auto-start is Prohibited (known, EYKO-173).

## How this could be lying

Seven questions is a demonstration, not a score. One run, one cool phone, one judge (verdicts proposed from the screenshots while running, then agreed by Zara). The speech and the long clip are one public meeting, not our own recording. The Q3 typed screenshot is a frame taken from the screen recording.

## Phone afterwards

App data restored from the backup (1,247 files, SHA-256 identical). Test clip folder and recording deleted from the phone. The speech models were left on the phone.
