# EYKO-135: the "Last seen" list on the Infinix

7 December 2026, one run, Zara Tahir. Phone: Infinix X670, Android 13. App: `feature/video-memory` @ `dd59640` plus this card's change. Library emptied first (data backed up), then the two kit clips: C1 `PXL_20261014_094359202.mp4` and C2 `PXL_20261014_094903187.mp4` (75 s each). Both sighting counts below come from a copy of that test database.

![list](screens/eyko135-infinix-last-seen.png) ![one row opened](screens/eyko135-infinix-last-seen-frame.png)

## What was checked on the phone

- Empty library: "Nothing seen yet".
- After processing: the list shows, personal things first; five rows, then "Show all 79"; "Show fewer" closes it again.
- Tapping a row opens its frame with date, time and second.
- Deleting C2 left 28 rows, all from C1.

## Are the rows right?

Rule, set before looking: **right** if the boxed thing is what the row says, **wrong** if it is not, **unsure** if the picture cannot settle it (slivers of a seat, "dining table" or "bench" for a classroom desk, boxes that are partly an arm). Judged by an AI from the frames with the box drawn; **not yet checked by a person**. Row by row: `last-seen/infinix-rows.tsv`.

| Rows | Right | Wrong | Unsure |
|---|---|---|---|
| Personal things (22) | 10 | 12 | 0 |
| Everything else (57) | 30 | 10 | 17 |
| **All 79** | **40** | **22** | **17** |

Newest row of each personal thing (what a person reads first): glasses, wallet, pen and keys right (4 of 7); cell phone (shows the earbuds case), earbuds (shows the glasses) and remote (shows the phone) wrong.

## Found while testing

- **Fixed here:** pictures cut to fill their box lost the object: the top row, glasses, did not show the glasses. This list and its pop-up now show the whole frame. The Ask tab's pop-up still cuts to fill (not changed).
- **Open:** one object appears as several rows (10 "cell phone" rows, 18 "chair", 16 "desk"; 187 sightings, 79 still latest). That is the same-object rule (EYKO-136), not changed here. One row per name was not done: the newest "cell phone" row is wrong and would hide the right ones.
- **Open:** wrong names come from the detectors ("bird" and "airplane" for the keys, "dog" for an arm). Places are also doubtful ("an office", "a kitchen" for a classroom).

## How this could be lying

Two clips of one classroom, one run, one AI judge. "Right" means the name fits the picture, not that this is where the thing is now.
