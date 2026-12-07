# 7 December: five flagged bugs fixed (no cards, owner's choice)

Pixel 9 Pro XL, build from branch `rafique/fix-flagged-bugs` on top of `feature/video-memory` c0b9338. JVM 182 tests, 0 failures.

## 1. Note times shown in UTC

Notes are stored as UTC (`Instant.now()`, "…Z"); the Capture list and the memory card showed the first 19 characters,
so note #8 said 07:50 for 12:50 in Pakistan. Both now use `AskAnswer.whenText` (phone's own time zone).
Pixel after: #8 "7 Dec 12:50", #7 "7 Dec 12:48", #1 "2 Oct 09:51".

## 2. Phone Master hint names a route that does not exist

Phone Master 6.5.0 on the Infinix has no "Toolbox" tile; the auto-start list is the "App Launch" screen
([EYKO-173 results](2026-12-07-infinix-autostart-check-d.md)). The hint now names the list ("App Launch" or
"Auto-start management", depending on the version) instead of a route. Not seen on screen: the Pixel shows no maker
hint, and no Infinix was connected.

## 3. After a video is deleted, a question about it gets an unrelated answer

Cause: a keyword hit decided an answer when it held any one of the question's words. With C3 deleted, "what is the
selling price of the remote" answered with C1's caption, which only says "remote".
Rule now: a question with two or more content words needs a proof holding at least half of them (rounded up); one-word
questions are unchanged. "happening", "going", "doing" are treated as question words like "say", so Q5 is about
"whiteboard" only.

Pixel, typed, after the change:

| Question | Words needed | Answer | Same as 1 Dec? |
|---|---|---|---|
| Q1 where are my keys | 0 (one word) | C1 at 46 s, keys on the desk | yes |
| Q2 where are my glasses | 0 | C2 at 1 min 8 s, glasses on the table (see 4) | changed, better |
| Q3 what is the selling price of the remote | 2 of 3 | C3 at 6:13, "selling price is supposed to be twenty five euro" | yes |
| Q4 what did they say about losing the remote | 1 of 2 | C3 at 9:11, "people lose them" | yes |
| Q5 what was happening on the whiteboard | 0 (whiteboard) | C3 at 4:21, "try out the whiteboard" | yes |
| Q6 where is my passport | 0 | the note "My passport is in the blue drawer" (typed on this phone today) | right for this phone |
| Q7 did I see a giraffe | 0 | could not find | yes |
| what colour was the wallet strap | 2 of 3 | could not find (7 captions say "wallet", none the rest) | new check |

C3 was not deleted on the Pixel (it is the demo video); the wallet-strap question is the same situation: one of three
words present.

## 4. Q2 shows the glasses in a hand, not where they were left

C2's captions name glasses at 17.3 s (held in a hand), 55.0 s (lying on the desk) and 68.0 s (lying on the far
table). For a "where" question the answer now moves to the front the last moment of the same video whose caption
holds the same words. The video stays the one ranking chose: newer clips (15 Oct) also show glasses, someone else's.
Q1 is not moved: its last keys frame (48 s) is in the same 15 s slot as 46 s.

## 5. C1 captioned "inside a car"

The Pixel's 113 kept frames (database copied with `run-as`), place phrase replayed on the laptop from the stored
MobileCLIP vectors and `scene_prompts.json` (matches the stored place for 113 of 113):

- "inside a car" on 9 frames of 7 clips, none filmed in a car. Its share is 0.54 to 1.0 (median 0.97), so a higher
  threshold cannot separate it: at 0.60 it keeps 6 of 9 cars and drops 8 office and 3 classroom frames.
- Averaging over neighbours (6 s, 15 s, 30 s, whole video) leaves 8, 9, 7, 7.
- The pictures are first-person laps, hands and padded seats. 5 of the 9 show a desk or chair.

Rule now: a frame whose detectors name room furniture (desk, chair, table, cabinet, bed, couch, blackboard, bench,
bookshelf) picks its place from the other phrases. Replayed: those 5 become office (0.49, 0.49, 0.43, 0.96) and
classroom (0.84); no other frame changes. Left as car: two padded-seat frames with only sneakers, one frame with no
objects, one frame whose detector saw a car.

Not re-run on the phone: stored captions change only when a video is processed again, so C1 on the Pixel still says
"inside a car" until it is added again. The laptop benchmark scripts (`best_prompt`) do not have this rule.
