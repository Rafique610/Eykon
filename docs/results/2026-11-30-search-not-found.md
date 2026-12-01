# Search "not found" cut-off for the frame search (EYKO-138, light version for EYKO-151), 30 November 2026

Head 7. `VideoSearch.frames` always returns the closest frames, so "a dog" found something even when no video had a dog.
The one Ask screen (EYKO-151) must be able to say "I could not find that". The owner chose to measure a cut-off quickly
(30 Nov) instead of the card's full own-clip question set, which does not exist (no own recordings).

**Verdict.** Rule (a), the best frame's MobileCLIP cosine **≥ 0.2407**, is the best of the three rules the card names. It
keeps 90 % of present things and turns away 79 % (tuning) / 86 % (held out) of absent ones. It misses the pre-written
mark (≥ 80 % absent turned away) on the tuning half by one phrase (11 of 14), and passes on the held-out half. It is
used in `AskService.FRAME_CUTOFF`. It does not close EYKO-138: an earlier study found the same weakness (below).

## Set-up (written before any score: `docs/results/not-found/phrases.json`)

- Frames: every 3 fps frame of the 8 EPIC-Kitchens-100 clips used in Head 4 (2,200 frames), MobileCLIP-S2 image vectors,
  phrases through the MobileCLIP-S2 text encoder: the app's own models.
- Present: 20 things named in the clips' person-written narrations. Absent: 30 things that cannot be in a kitchen,
  checked against the full EPIC narrations of the 8 videos (none named).
- Split: tuning = phrases at even positions, held out = odd. Threshold per rule: the highest that loses at most 10 % of
  the tuning present phrases. Pass rule (card): ≥ 80 % absent turned away and ≤ 10 % present lost.
- Run: `task not-found-epic` (`src/benchmarks/not_found.py`); raw numbers `docs/results/not-found/epic-not-found.json`.

## Results

| Rule | Threshold | Tuning: present lost / absent turned away | Held out: present lost / absent turned away |
|---|---|---|---|
| **(a) top cosine** | **0.2407** | 10 % / **79 %** (11 of 14) | 10 % / **86 %** (12 of 14) |
| (b) top minus the phrase's mean | 0.0783 | 10 % / 21 % | 10 % / 14 % |
| (c) top minus "a photo" on that frame | 0.0819 | 10 % / 79 % | 20 % / 93 % |

These are after one label correction. **"A sofa" and "a bed" were wrong labels**: their best frames show a sofa-bed in
clip P11_24 (`not-found/absent-best-frames.png`, top left and middle), so they were removed from "absent". As written,
before the correction, rule (a) gave 73 % / 80 % (tuning / held out), still the best; both versions are in the JSON.

Absent phrases that still pass rule (a) and what their best frame shows: "a tennis racket" (a hand holding a dustpan),
"a motorbike" (a blurred frame), "a television" (a black appliance front), "an umbrella" (a white bag held up).
"A dog" (0.221) and "a cat" (0.236) are turned away. Present phrases lost: "cheese" (0.2407, on the line), "a lid", "a mug".

## The earlier study agrees, and its verdict still stands

Taha's decision re-check (26 Nov, `2026-11-26-decision-recheck.md` § 9b, `not-found/not-found.json`, `task not-found-cutoff`)
asked the same question on 300 COCO photos and 78 names: the fixed score was also the best single rule (best cut-off
0.202, AUC 0.83, relative 0.80), but about **one call in four** was wrong, so the verdict was "one score cannot say 'not
seen' reliably; EYKO-138 needs a second signal (for example a detector naming the thing in the best frames)". Today's
EPIC run is the same picture: about one in six wrong (10 % of present things hidden, 14-21 % of absent ones answered).
So the cut-off is used because an answer screen needs one, **not because it settles EYKO-138**: the second signal is
still owed. In the one Ask screen the keyword channels already act as a second way in (a thing named in a caption or a
transcript is found even when its frame scores under the cut-off), but a frame hit alone is decided by this score only.

## Limits

1. Kitchen frames only, 50 phrases, one person's labels; a home or a street will score differently.
2. The phone searches kept frames only (fewer than every 3 fps frame), so an absent phrase there has fewer chances to
   score high: if anything the cut-off is stricter on the phone than here.
3. Rule (c)'s "frame that attracts every phrase" check (card step 4) is not done.
4. On the Pixel the cut-off turned away "where is the giraffe" and kept keys, laptop, helmet and glasses
   (`2026-11-30-one-ask-screen.md`).
