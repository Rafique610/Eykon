# EYKO-152: the same video must not get two fingerprints (Head 12, Head 3)

6 December 2026. Infinix X670, Android 13, 46 % battery on the charger. Base commit `0bc8674` (`feature/video-memory`), branch `zara/eyko-152-duplicate-two-hashes`.
Builds: `before.apk` (base commit) and `after.apk` (the fix), both `adb install -r`, kept in `C:\eykon-kit\apk-152`.

## Result in one line

The fingerprint is now the SHA-256 of the video's picture and sound data (the MP4 `mdat` boxes), so a copy with its recording place removed or zeroed is the same video. The old build stored such a copy as a second video; the new build refuses it. A different clip is still accepted, and videos saved by the old build are still found.

## What was wrong

EYKO-71 refuses a video whose SHA-256 is already in `videos.content_hash`. That hash covered every byte of the file, including the header box that holds the recording place. EYKO-127 wrote that Android hands the app the file with the place zeroed when the app may not read media locations. Two reads of one file could then give two hashes, and the video was stored, processed and searched twice.

## What was measured on the Infinix

| # | Build | Step | Result |
|---|---|---|---|
| 1 | before | Kit clip + a 16-byte `free` atom (`eyko152_v1.mp4`, byte-different from the copy already in the library), permission `ACCESS_MEDIA_LOCATION` allowed | Saved, place 33.6562, 73.0172. Stored hash equals the laptop SHA-256 of the file (`9cfdc086...`): original bytes |
| 2 | before | Permission revoked (`pm revoke`), same file again | **Refused as already saved.** On this phone (Android 13, file picker) the bytes were the same with and without the permission, so the card's two-hash case did **not** happen here |
| 3 | before | `eyko152_v1z.mp4`: the same file with its place atom turned into a `free` atom and its bytes zeroed (24 bytes differ, same length): **simulated** redaction | **Saved as a new video** (7 saved instead of 6): the bug, shown with real bytes |
| 4 | after | Library from steps 1 to 3 (old hashes). Add `v1`, then `v1z` | Both refused as already saved: videos saved by the old build are still found through the old whole-file hash |
| 5 | after | Library reset to the backup (5 videos). Add `v1` | Saved. Stored hash `b716b709...` equals an independent Python SHA-256 of the file's `mdat` data |
| 6 | after | Add `v1z` (place zeroed) | **Refused: "This video is already saved (recorded 2026-10-14)"** (`docs/results/screens/2026-12-06-eyko152-place-zeroed-copy-refused.png`) |
| 7 | after | Add a different clip (`PXL_20261014_094903187`, 75 s, recorded 14:50) | Saved (`...different-clip-accepted.png`): a different clip is not refused |

Python check: `mdat` hash of `v1` and `v1z` are both `b716b709...`; their whole-file hashes differ (`9cfdc086...` and `5db0ad3e...` in the first attempt).

JVM: 166 tests, 0 failures, 0 errors (155 before + 11 new in `VideoFingerprintTest`: place zeroed or not, mdat before or after moov, 64-bit box size, read size, non-MP4 and cut-off files keep the whole-file hash, empty file, `hashOnly`). The schema parity test still passes.

## What the fix does and does not do

- New videos: fingerprint over `mdat` data only. Not an MP4 (mkv, webm), cut inside a box, or no `mdat`: the hash of every byte, as before.
- A new add is compared with the fingerprint **and** with the whole-file hash, so rows saved since EYKO-71 still match.
- Old rows keep their hash (the `content_hash` column holds the old kind for them). Rows saved **before EYKO-71 have no hash at all** and are still never matched: that is the library duplicate seen in the 1 December Pixel run, and it is not changed here. It would need a backfill that reads each old video again.
- A re-encoded or trimmed copy has different picture data and is a different video.

## What was not shown

The two-hash case itself did not happen on the Infinix; it is shown with a simulated zeroed copy and by the JVM test. The Pixel and the A32 repeat the check in EYKO-154. Android 13 only.

## Phone restored

App data put back from `C:\eykon-kit\db-before-152` (SHA-256 `4d2e903e...` before and after), the two test video folders removed (5 videos, as before), test files and the `Movies/eyko152` folder deleted, `ACCESS_MEDIA_LOCATION` granted again. The phone keeps the new build.
