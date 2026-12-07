# Ego4D licence status (EYKO-139), 7 December 2026

## Dates

| | Old access | New access |
|---|---|---|
| Granted | October 2026 (AWS keys from the Ego4D consortium) | **28 Nov 2026**, Lab22 email "Individual license approved" |
| Holder | project (Rafique) | Muhammad Rafique, Individual licence, Ego4D v2.0 (Lab22 Licenses page: "Licensed") |
| Ends | 1 Nov 2026 | no end date in the agreement; the Lab22 CLI reports `key: never expires` for the API key |
| Download tool | `ego4d` CLI with AWS credentials | `lab22` 0.1.4 with a Lab22 API key (kept in the person's own shell, never in the repo) |

Ego4D access moved to Lab22 (ego4d-data.org "Start here" page, read 7 Dec 2026).

## What was downloaded again on 7 Dec 2026 (the October copy had been removed from `D:/eykon-cache/ego4d`)

| Part | Command | Size |
|---|---|---|
| EM annotations v2_1 (NLQ, VQ, moments) | `lab22 download ego4d -o D:\eykon-cache\ego4d --parts annotations --benchmarks NLQ VQ MQ --no-metadata` | 9 files, 143.8 MB (same 0.1404 GB as October) |
| Set A + set B validation clips | `lab22 download ego4d -o D:\eykon-cache\ego4d --parts clips --uid-file D:\eykon-cache\ego4d\sets\AB_clip_uids.txt --no-metadata` | 48 files, 3.4 GB, 0 failed |

Sets rebuilt with `task ego4d-select -- A` and `task ego4d-select -- B A`: A 24 clips / 7 videos / 90 NLQ / 39 VQ,
B 24 clips / 5 videos / 36 NLQ / 38 VQ, the same counts as October; the 4 clip ids saved in
`docs/results/ego4d/phone-map-2026-10-20.json` are all in the rebuilt set A.

## The agreement (read by the owner, 7 Dec 2026)

- **End date:** the executed agreement states none. If access ends, the owner renews on Lab22 before any new run.
- **Use:** academic use only; using it for the FYP and its defence, with our own scores reported, is allowed.

## Never

No Ego4D frame, clip, screenshot or question text in git, on the board, or in a head document; no copying of the
Ego4D files to teammates. Only our own scores go in `docs/results/ego4d/`.
