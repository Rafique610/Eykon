# Final report: what is not complete (as of 5 December 2026)

For the final report's "Limitations" and "Future work". Written from the repository (`feature/video-memory` at
`5b9b350`, plus the unmerged EYKO-179 branch), the result files in `docs/results/`, the head documents 9 to 13, the
Synverk board (project Eykon) and Zara's review on EYKO-35 (3 Dec). Every line names its card so a reader can check it.
Nothing here is guessed; where a number exists it is given with its source.

**One-line position for the report:** Eykon runs end to end on one phone (Pixel 9 Pro XL) with no laptop and no
network: it processes a picked video in the background (pictures, objects, speech), and answers a typed question with
proof or says it could not find it. What is **not** complete is mostly **proof**: the comparison with a vision-language
model, scores on our own footage judged by people, and the runs on the two cheaper phones.

---

## 1. Evaluation not done (say these first)

| # | Not complete | What exists instead | Cards |
|---|---|---|---|
| 1 | **Cheap pipeline against a VLM**, accuracy and cost on the same videos and questions. This is the project's central claim. | VLM licences and phone formats checked (14 Oct); no VLM in the pipeline. | EYKO-26, 33 |
| 2 | **Own footage with person-made labels** (objects, events, places, actions, speech transcripts). | Seven own clips, three used in the Pixel run; no sealed labelled set. Public data instead (Ego4D, EPIC-Kitchens, LibriSpeech, AMI, COCO). | EYKO-50, 142, 143, 82 |
| 3 | **Answers judged by people**, blind, with agreement between judges, on 30 questions per category. | Seven questions with answers fixed beforehand, judged by the agent: 4 of 7, then 7 of 7 after two fixes (Pixel). | EYKO-33, 157 |
| 4 | **The final build on the Infinix and the A32** (and the three-phone comparison, worst case and P90). | Pixel end to end. The other phones ran earlier heads (intake, vectors, background work), not speech or the Ask screen. | EYKO-34, 153, 154 |
| 5 | **Golden test set** (same inputs checked on laptop and every phone) and the parity re-check after the later changes. | Phone–laptop parity measured for Ego4D frames (Head 8) and for speech (two clips, 0 % and 3.1 % text difference). | EYKO-156, 87 |
| 6 | **Thresholds tuned on our own clips** (blur, dedup, detector and prompt cut-offs). | Starting values; several checked on public data only. | EYKO-77, 78, 79, 74 |
| 7 | **Reproduction of the final numbers** on a second machine. | Clean-clone reproduction of the early setup and vector-storage results (6–7 Nov, Zara). | EYKO-158 |
| 8 | **How sure the Ego4D gains are.** | Intervals computed (26 Nov): hit@1 24.4 % is 16–35 %, last seen 46.2 % is 32–61 %; the ±6 s smoothing and the 0.85 setting are not shown by the data. | EYKO-80, 139 |

## 2. Features not built

| # | Not complete | Today's behaviour | Cards |
|---|---|---|---|
| 9 | **Actions and richer captions** (Head 10). | Fixed MobileCLIP action phrases (held-out F1 16.7 %); captions are lists of detected objects. | EYKO-26, 53, 146, 147, 25 |
| 10 | **"Where did I last leave X" uses the newest sighting.** | Answers with the best-matching frame, which may be older. | EYKO-184 |
| 11 | **Date, latest-only and time-range questions** ("yesterday", "between 3 and 4 pm"). | Date words are dropped. | EYKO-18, 150 |
| 12 | **Re-ranking, BM25 and a language-model answer.** | Fusion by RRF, ranked by question words matched; a template answer built from the top proof. | EYKO-149, 21, 24 |
| 13 | **Notes search equal to the laptop's** (meaning + keywords; laptop Hit@5 93.3 %). | Keyword only on the phone. | EYKO-148 |
| 14 | **Spoken questions and notes fully offline.** | Ask tab done with the app's own speech model (committed `3b9198a`, not merged, airplane-mode run not done); the notes mic still uses Google's recogniser. | EYKO-179 |
| 15 | **A reliable "not found".** | One score cut-off (0.2407): about one call in six wrong on kitchen frames; a second signal is owed. | EYKO-138 |
| 16 | **"Last seen" list in the app.** | Sightings are stored, not shown. | EYKO-135 |
| 17 | **Later scope:** sounds (CLAP), 30-minute live capture, faces and names, named places, meetings, hand-centred crops, redesign showing the pipeline live. | Not started, by decision. | EYKO-13, 22, 161, 27, 28, 29, 32, 65 |

## 3. Known defects and risks

| # | Item | Cards |
|---|---|---|
| 18 | Videos saved before fingerprints existed can be added again, so an answer can show the same moment twice. | EYKO-152 |
| 19 | If speech fails, the video stays searchable by its pictures (fixed 3 Dec), but nothing on screen says it has no transcript. | EYKO-182 |
| 20 | English only; Urdu or mixed speech untested. The user's own voice and microphone untested. | ADR 0002, EYKO-143 |
| 21 | Timing not settled: a 74.5 s clip was ready in 59 s on one run and 92 s (median of three) under different conditions; not explained. After a reboot the job resumed by itself, but the stage it resumed at is not proven. | EYKO-154 |
| 22 | Licences: MobileCLIP is research-only and YOLOE is AGPL. Fine for an academic project, must be re-decided before any release. | EYKO-88 |
| 23 | Models are copied to the phone by adb from a laptop; a user cannot set the app up alone. | none yet (Zara's review, point 9) |
| 24 | Storage: about 126 MB of app storage per camera hour (115 MB of it the audio file), calculated from one clip; the original "5 MB per hour" target was never re-decided. | Head 2/3 results |
| 25 | Backup to the cloud was switched off on 3 Dec (EYKO-181); the phone check of that build is still owed. | EYKO-181 |
| 26 | The Ego4D licence ran until 1 Nov 2026; no new Ego4D run until it is checked. | EYKO-139 |

## 4. Researched, not adopted or not merged

| # | Item | Cards |
|---|---|---|
| 27 | int8 first-pass search (exact on the laptop, 53 MB read instead of 205 MB), giving memory back in the background, model accelerators: code on `taha/recheck-phone-pending` (draft PR #31), phone runs never made. | EYKO-121, PR #31 |
| 28 | Keyframes against existing methods on phones (Katna done on the laptop only). | EYKO-45 |
| 29 | Fast first search on the slowest phone (partly fixed 8 Nov). | EYKO-103 |

## 5. Documentation and housekeeping

| # | Item | Cards |
|---|---|---|
| 30 | README and the domain index describe an older pipeline. | EYKO-68, 69 |
| 31 | `main` is 68 commits behind `feature/video-memory` (merging needs the owner's yes). | — |
| 32 | The board lags the code (EYKO-8, 17, 20, 23, 24, 151, 177, 178 built but not in Done); its GitHub connection has expired. | EYKO-155 |
| 33 | Unused code: SearchService, a placeholder tokenizer, the re-ranker, a Gemma test screen, a Whisper stub. | Zara's review, point 11 |
| 34 | CI on every PR is in progress. | EYKO-180 |
| 35 | Head documents: Heads 9–13 written 5 Dec; hard-question tables for Heads 4–8 and the stale parts of Heads 2, 3, 7 are not done. | EYKO-160 |

---

## Suggested wording for the report

**Limitations.** Eykon was shown to work end to end on one phone, offline, on a small set of our own clips and seven
questions fixed in advance, and its components were measured on public data (Ego4D, EPIC-Kitchens, LibriSpeech, AMI,
COCO). We did not record and label our own evaluation footage, did not have answers judged blind by people, and did not
run the final build on our two lower-cost phones, so the accuracy we report describes public data and a small
demonstration, not everyday use. The project's central comparison, specialised small models against a
vision-language model on the same videos for accuracy and cost, was planned but not carried out. Speech is English
only. The "not found" decision rests on one similarity score and is wrong in roughly one case in six on our test.
Two models we use (MobileCLIP, YOLOE) have licences that allow research use but would have to be replaced or
re-licensed before any release.

**Future work.** (1) Record and label our own footage and run the cheap-versus-VLM comparison on it with blind human
judging. (2) Run the final build on the Infinix and A32 and report worst case and P90. (3) Answer "where did I last
leave X" from the newest sighting, read dates and time ranges, and add re-ranking. (4) Make spoken notes and questions
fully offline. (5) Describe actions with a small VLM on a few frames per moment. (6) Package the models so a user can
install the app without a laptop.
