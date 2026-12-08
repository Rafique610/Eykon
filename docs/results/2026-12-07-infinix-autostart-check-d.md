# EYKO-173 (and EYKO-170): does allowing auto-start fix the reboot check D on the Infinix?

7 December 2026. Infinix X670 (MT6781V, Android 13, 7.9 GB), on the charger at 51 %, 24 to 27 C. Build: `feature/video-memory` @ `0bc8674`, installed 6 Dec (`adb install -r`). Zara Tahir.
PR #23, which this card waits for, was **closed, not merged**; its code (the maker hint, `dataSync|mediaProcessing`) is already in `feature/video-memory`, so that branch was tested.

## Answer for Head 3 D1

**Yes: on this phone, allowing auto-start for Eykon fixes check D.** With auto-start left as it was (Prohibited), a job saved before a reboot did not start for 10 minutes and only continued once the app was opened. With auto-start allowed (and battery Unrestricted), the same reboot let Eykon start by itself and finish the job with the app never opened. The hint's text names the right place for this phone, but not the exact route (see below).

## Table

Clips are our kit clips with the sound track removed (`ffmpeg -an -c copy`): a 75 s clip (PXL_20261014_094903187) and two 300 s clips cut from p2m-a and p2m-b. Sound was removed so a missing speech model could not fail the job; it turned out the speech stage is only skipped with a warning in this build (see log), so it was not needed.

| Step | Setting | What was done | Started by itself? | Seconds | Reached ready | Log |
|---|---|---|---|---|---|---|
| 1 | as found (auto-start Prohibited, battery Optimized) | 75 s clip, Home, screen off, app never reopened | n/a (never stopped) | ready after 199 s | yes | `step1-clip75s-eykonvideo.txt` |
| 2 | as found | Hint on the video screen; "Open Eykon's settings" | opens Eykon's own app page | | | screenshots `step2-*` |
| 3 | as found | 300 s clip, Home, restart when the split stage ended (the filter stage was running, 15:47), no unlock-and-open, wait 10 min | **No.** No Eykon process, no log line, 11 min | none | no | `d1-*` |
| 3b | as found | then opened Eykon at 00:28:48 | job continued by itself after the open, ready at 00:31:45 (about 3 min) | | yes | `d1-after-opening-eykonvideo.txt` |
| 4 | auto-start **Allowed**, battery **Unrestricted** | a different 300 s clip, Home, restart when the split stage ended (00:37:44), app never opened | **Yes.** Eykon's process started at 00:39:17 from WorkManager's reschedule receiver | 50 s after the boot broadcast (BOOT_COMPLETED posted 00:38:27) | yes, 00:44:18, 6.5 min after the restart, without opening the app | `d2-*` |
| 5 | battery Unrestricted | video screen | the maker card is **gone** (the app reads the battery setting, not auto-start) | | | `step5-hint-gone.png` |

How a stage was hit: the restart was issued by a script the moment the log showed `split ... frames` done, so the filter stage was the one running. The job record was not read, so "filter" is by the log, not the database.

## What the logs show

- **Step 3 (auto-start Prohibited):** the boot broadcast went out (`Posting BOOT_COMPLETED` 00:16:32) and `com.eykon.memory` never appears in the 10 minutes after it. No unlock was needed to trigger it: this phone had no credential lock at boot, so BOOT_COMPLETED came about 6 s after boot.
- **Step 4 (Allowed):** `Start proc ... com.eykon.memory ... for broadcast {androidx.work.impl.background.systemalarm.RescheduleReceiver}` at 00:39:17, then `Background started FGS: Allowed` and the pipeline resumed with `filter` at 00:39:24 (5 s).
- **Speech:** with the speech models missing the stage is skipped (`speech ... skipped, the video stays searchable without it`), the video still reaches ready. The older video in the library that shows "Failed at stage 7 (speech)" comes from an older build.

## Settings and what was not shown

- Auto-start is not in the phone's system Settings, and this Phone Master version (6.5.0) has no "Toolbox" tile. It is reached through Phone Master only by the activity `AutoStartActivity` ("App Launch" screen, a list with a switch per app, shown as Allowed / Prohibited). The hint's route "Phone Master, Toolbox, Auto-start management" was not found as written; a person would have to find the "App Launch" screen another way. **The hint text needs checking for this version.**
- Two entries called "Eykon Memory" are in that list (our `com.eykon.memory` and the `com.eykon.memory.recheck` copy from 26 Nov). I could not tell which was which, so both were set to Allowed for step 4 and both set back to Prohibited.
- The foreground service type could not be read: `dumpsys activity services` does not print it on this phone. The manifest declares `dataSync|mediaProcessing`; Android 13 only knows `dataSync`, and the system started the service (`Background started FGS: Allowed`, job finished with the screen off).
- One restart per setting: two runs in total, not repeated. Battery Unrestricted and auto-start Allowed were changed **together** in step 4, so which one is needed was not separated. The Pixel and the A32 are other cards.
- The screen was only locked by the phone's own timeout; I did not unlock it.

## Phone put back

Auto-start Prohibited for both entries, battery Optimized (the battery exemption list no longer holds Eykon), app data restored from the backup (1,245 files, SHA-256 of every file identical to before), the three videos this card added removed by id, `Movies/eyko173` deleted. One thing was changed and not recorded first: the screen-sleep timeout was set to 10 minutes during the test (see the hand-off note).
