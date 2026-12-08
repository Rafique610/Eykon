# Ego4D final benchmark: pre-registration (EYKO-185), 7 December 2026

Written and committed **before any set C clip was downloaded, processed or scored**. The download log
(`D:\eykon-cache\ego4d\.lab22\logs\`) must be newer than this file's commit. Nothing below is changed after a
result is seen; anything that has to change is added at the end under "Deviations", dated, with the reason.

## Why a new set

Sets A and B (October, `2026-10-20-ego4d-baseline.md`, `2026-10-21-ego4d-improvements.md`) were both used to keep or
drop changes, so neither is unseen. The final numbers come from **set C** only. A and B stay development sets.

## Set C

- Rule: `task ego4d-select -- --nlq C A B` (`src/benchmarks/ego4d_select.py`, `main_nlq`, n_nlq 10, n_other 8):
  among Ego4D EM **validation** videos used by neither A nor B, each video's NLQ clip with the most questions; the 10
  of those with the most questions, one per video; then from the same 10 videos the 8 VQ clips with the most valid
  queries and the 8 MQ clips with the most labels (only 3 exist). Ties go to the smaller clip uid. The rule reads
  question counts only: no answers, no difficulty, none of our results.
- Result: **21 clips from 10 videos, 267 min of video; 364 NLQ questions (10 People-template), 48 VQ queries,
  26 MQ labels.** Clip and video ids: [`ego4d/set-C-clip_uids.txt`](ego4d/set-C-clip_uids.txt),
  [`ego4d/set-C-video_uids.txt`](ego4d/set-C-video_uids.txt) (sha-256 of the clip list starts `22e10ff5cff101cb`).
- Sized to one night on the Pixel (≈ 1.4 min per video minute in October, so ≈ 6 h).
- Annotations: Ego4D v2_1 via Lab22 (licence: `2026-12-07-ego4d-licence-status.md`).

## What runs where

| Run | Code | Role |
|---|---|---|
| **Pixel 9 Pro XL** | app built from `1ecdaac` (`feature/video-memory`, 7 Dec) processes the clips, as any picked video; plugged in, airplane mode | **the result** |
| Pixel, questions | a later build that adds only debug-only, read-only code (the question hook, and each answer's window carried into `Proof`); its hash is added under "Deviations" before it is installed (an addition, not a change); installed with `adb install -r`, data kept | asks the 364 questions through the Ask search |
| Laptop | `task ego4d-pipeline` (October pipeline, unchanged since `6fb620f` except per-question output) on the same 21 clips | the "before", and a cross-check of the scorer |

Dry run first: 2 clips of set C through phone processing, hook, pull and scorer. The dry run's numbers are not read
as results and are not reported.

## Measures (all fixed now)

Times are seconds from the clip's start. An answer at second t without a window stands for [t − 1.5, t + 1.5].

**NLQ ("where/when did I …?") — two ways, both reported:**
- **A, headline: as a person sees it.** The question goes through the app's `AskService.ask`, exactly as on the Ask
  screen (all videos on the phone searched together, the 0.2407 "not found" cut-off, fusion of frames, captions,
  transcripts, notes). Its proofs, in order, are the answers. A proof is right if it is in the question's clip and:
  - **hit@1 / hit@5:** its second lies inside the true window widened by 1.5 s each side, for the first / any of the 5 proofs the screen shows (`AskAnswer.TOP`);
  - **R@1 / R@5 at tIoU 0.3 and 0.5:** its window overlaps the true window by at least that much;
  - **not found:** the share of questions the app answers "I could not find that".
  - The phone keeps the owner's own videos and notes; they stay, as distractors, and their count is recorded before the run.
- **B, comparable: as October and Ego4D measure it.** The app's frame search (`VideoSearch.frames`, MobileCLIP text
  vector, windows rule of `SearchWindows.kt`) over **the question's own clip only**, no cut-off, top 5 windows:
  hit@1, hit@5, R@1 and R@5 at tIoU 0.3 and 0.5 (Ego4D's definitions). The laptop's October pipeline is scored the
  same way on the same questions.
- Object questions (Objects + Place templates) and People questions are reported separately; People is **reported,
  not dropped** (the app has no faces by design, expected ≈ 0).
- Random baseline for every NLQ hit@1: the share of the clip's kept frames inside the widened true window.

**VQ ("when did I last see this?"):** from the pulled phone database: the query crop embedded with MobileCLIP; among the
app's object crops before the query moment, the latest with cosine ≥ 0.87, else the most alike. **success** (answer
frame inside the response track ± 1.5 s) and **seen**, as `ego4d_eval.py`.

**MQ (actions):** from the pulled database, the app's per-frame action, as `ego4d_eval.py`: found, R@1 tIoU 0.5,
precision. 26 labels in 3 clips: reported, with no claim drawn from it.

**Cost (same run):** wall-clock per video minute (job created → ready), battery % used, database size, frames on disk,
size of the model files.

## Statistics

- 95 % intervals: bootstrap **by video** (10 videos resampled with replacement, 10,000 times, seed 185), because
  questions from one video are not independent. Wilson intervals are shown beside them for reference.
- Before vs after: exact McNemar on per-question hit@1 and R@1 tIoU 0.3, measure B, laptop October pipeline vs Pixel.
  Stated as "the app as a whole", not as the effect of any one change (several changed since October).
- Scorer check: Ego4D's official NLQ evaluation script is run on measure B's predictions in its JSON format; its
  R@1/R@5 at tIoU 0.3/0.5 must equal ours to 0.1 point, or the difference is reported and ours is not compared with
  published numbers.

## Rules of the run

- One run. No change to code, constants or questions after any set C result is seen.
- A clip the phone fails to process: its questions count as misses for A and B, and the failure is reported.
- If the phone run cannot finish: the laptop result on set C is reported instead, labelled as the laptop copy, with
  the October phone-parity check (`2026-10-20-ego4d-baseline.md`).
- Comparison with published results: a table whose columns state the differences (val subset vs test server,
  zero-shot vs trained on Ego4D, phone vs GPU); each published number checked against its paper first.
- Licence: no Ego4D frame, clip, screenshot or question text in git, on the board or in a document; only ids and our
  own scores. The clips are deleted from the phone after the run.

## Deviations

**7 Dec, after the dry run, before the full run (no set C result has been looked at):**

1. *Addition, the question build:* the hook (`src/debug/…/debug/AskBench.kt`, debug builds only), each frame proof's
   window carried into `Proof` (`startS`/`endS`, kept through fusion; new JVM test) and an optional one-video filter on
   `VideoSearch.frames` (for measure B). Nothing that processes videos changed. Commit: see the next commit on this
   branch. The scorer is `src/benchmarks/ego4d_final.py` (`task ego4d-final`).
2. *Distractors recorded:* before the dry run the phone held the owner's 25 videos (all ready), 8 notes, 4,031 frames.
3. *Dry run:* clips `a18c5454…` (NLQ, 20 min) and `0e3d78ad…` (VQ, 5 min), processed by build `1ecdaac` in about
   12 min (≈ 0.5 min per video minute, against 1.4 in October), battery 39 → 36 % on the charger. Hook: 30 questions,
   0 errors, 1 min. Scorer ran end to end with its numbers hidden; the output file was deleted unread.
4. *Kept from the dry run:* those two clips stay processed and are part of the full run (same build; processing is
   not a result). Their questions are asked again in the full run; the dry-run answers are not used.
5. *Phone storage:* 4.5 GB free, so set C is added one clip at a time and each pushed copy is deleted once the app has
   its own copy.
6. *Correction to 5, and re-added clips:* the app reads the picked file in place and keeps no copy of its own, so
   deleting the pushed copies made 19 of the clips fail ("the original video was deleted"), and they could not be
   retried. Those 19 failed rows were deleted in the app, the files were pushed again and picked again, and this time
   the pushed copies stay until processing ends. Same build, same files, same settings. Nothing about any result had
   been seen. Their processing time is measured from the second pick.

**8 Dec, after processing, before any set C result is seen (phone answers being asked, laptop not yet scored):**

7. *Processing finished:* all 21 clips ready, none failed (46 videos on the phone: the owner's 25 + set C 21).
8. *Laptop run:* 4 clips ran out of memory in the first pass (other apps open); they were run again with the same
   code (2 + 1 + 1 at a time) and all 21 have output. Nothing in the pipeline changed.
9. *"Before" fixed for McNemar:* the laptop's October scorer (`ego4d_eval.py`, set C) gives several window rules; the
   "before" is **`frame`** (one frame ± 1.5 s, the app's search in October), and `grow 0.85` is shown beside it as the
   October laptop-only windows. hit@1 does not depend on the rule. Questions are paired by their order in
   `nlq_val.json` (the October scorer numbers them per area across clips, the final scorer per clip; both walk the
   file in the same order).
10. *Scorer check, addition:* `task ego4d-final -- official` writes measure B in Ego4D's own prediction format; the
    official `evaluate_ego4d_nlq.py` (EGO4D/episodic-memory, main) is run on it. Known difference: Ego4D counts a hit
    when tIoU is **above** the threshold, ours at or above. On made-up answers the two gave identical R@1/R@5.
11. *Question hook stalled, then ran:* started at 17:08 with the app cold, Android froze the app process
    (`isFrozen=true`) and nothing was asked for 20 min. Opening Eykon on screen unfroze it; the same hook then asked all
    364 questions by 17:29 (0 errors, every question's clip found). No code, constant or question changed. Answers and
    database were pulled at 17:30 and scored once.

**8 Dec, after the NLQ results were read:**

12. *VQ and MQ scored late:* they were not ready by the first write-up.
    - They were scored afterwards from the database pulled at 17:30, by the rules above, exactly as `ego4d_eval.py`
      writes them.
    - The only code change feeds the phone's stored sightings and actions into those same functions
      (`task ego4d-final -- vqmq`). The laptop run is scored by the same call.
    - MQ counts each moment's primary label, as October did: 20 of the 26 labels.
    - These two tasks were not used to decide anything.
