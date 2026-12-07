# EYKO-170: does allowing auto-start alone let a video job resume after a reboot on the Infinix?

7 December 2026, one run, Zara Tahir. Infinix X670, Android 13, charging on USB, 53 %, 27.1 C at the start. App: `feature/video-memory` @ `1ecdaac`, `adb install -r`.

## Answer

**Yes, on this run.** With auto-start **Allowed** for Eykon and the battery setting left at **Optimized**, a job cut by a restart continued by itself and finished, with the app never opened.

| Auto-start | Battery | Resumed by itself? | Source |
|---|---|---|---|
| Prohibited | Optimized | No, nothing for 10 minutes | [EYKO-173 run](2026-12-07-infinix-autostart-check-d.md), build `0bc8674` |
| **Allowed** | **Optimized** | **Yes, 61 s after the boot broadcast** | this run, build `1ecdaac` |
| Allowed | Unrestricted | Yes, 50 s after the boot broadcast | EYKO-173 run, build `0bc8674` |

So battery "Unrestricted" was not needed for the resume after a reboot.

![before](screens/eyko170-autostart-before.png)
![allowed](screens/eyko170-autostart-allowed.png)

## What happened

Clip: 300 s kit cut with no sound track. Added in the app, then Home.

| Time | Event |
|---|---|
| 17:06:24 | `split` done (901 frames) |
| 17:06:26 | `adb reboot`, with `filter` running (by the log; the job row was not read) |
| 17:07:11 | `Posting BOOT_COMPLETED` |
| about 17:07 | Zara unlocked the screen |
| 17:08:12 | Eykon's process starts for WorkManager's `RescheduleReceiver`; foreground service allowed |
| 17:08:18 | job continues at `filter` (`split` not repeated) |
| 17:11:13 | `finish`: ready |

Logs: `head3/infinix-autostart-alone/`.

## Limits

- One restart. The "Prohibited" row and the "Unrestricted" row are from an earlier run with an older build.
- The screen was unlocked before the app started, so this run does not show what happens if the phone stays locked.
- Two entries called "Eykon Memory" are in the auto-start list (the app and an older `recheck` copy). Both were set to Allowed.
- Only the reboot case was tested, not whether Optimized battery use is enough for long jobs.

## Also seen

The Video tab's hint now reads "in Phone Master, find the auto-start list (\"App Launch\" or \"Auto-start management\", depending on the version) and allow Eykon; and in Settings, Apps, Eykon, Battery, choose \"Unrestricted\"". This is the first sight of the 7 December wording on the Infinix. The list was opened here with `adb`, so the route a person would tap was not checked.

## Phone afterwards

Auto-start back to Prohibited for both entries, battery unchanged, app data restored (1,247 files, SHA-256 identical), test clip deleted. The `1ecdaac` build stays installed.
