# One Ask screen: notes and videos together, one answer with proof (EYKO-151), 30 November 2026

Head 12. Before this, the Ask tab answered from notes only (Gemma) and the Video tab had its own frame search with no
answer. Now one question searches both and answers with proof. Owner's choices (30 Nov): a template answer now, the
language-model answer after the screen works end to end; the "not found" cut-off measured quickly
(`2026-11-30-search-not-found.md`). Rafique, Pixel 9 Pro XL, with the agent.

## What was built

`retrieval/AskService.kt` (`ask(question)`) and `retrieval/AskAnswer.kt` (the rules, no Android):

| Channel | How | Decides an answer? |
|---|---|---|
| notes | keyword (fts4) on typed and spoken notes | yes |
| frames | MobileCLIP text-to-frame, only frames ≥ 0.2407 (EYKO-138, measured) | yes |
| video_words | keyword (fts4) on captions and transcripts (EYKO-7, 8) | yes |
| video_meaning | bge-small cosine on the same captions and transcripts | no: ranks only (its cut-off is not measured) |

- The question's content words are searched (question words such as "where", "my", "leave" are dropped); keyword hits
  are ranked by how many different content words they contain (fts4 on the phone has no bm25; EYKO-21 is later).
- The lists are fused with RRF (k = 60, Phase 1); each proof keeps its kind. A frame and the words said in the same 15 s
  of the same video become one proof (frame + caption + quote).
- Nothing from a deciding channel → "I could not find that in your notes or videos." No answer is shown without proof.
- The answer is a template from the top proof: "In your video of 7 Oct 18:42, at 48 s: <caption>. Said: “…”" or
  "Your note of 2 Oct 10:00: “…”". Times are in the phone's time zone; a video moment is its recording time plus the second.
- Each proof shows its kind, date and time, the second in the video, the caption and the spoken quote; a video proof
  shows its frame and opens it full size when tapped. At most 5 proofs.
- The Video tab's own search box is removed (it now says to ask on the Ask tab); adding videos and the list stay.
- A channel that fails (a model file missing) is logged and left empty; the others still answer.

## Pixel run (the phone's own library: 6 notes, 23 videos, real screen)

| Question | Kind | Answer (top proof) | Proofs | Time |
|---|---|---|---|---|
| my glasses | video | 12 Oct 21:04, at 2 s: "glasses, cell phone and laptop, … typing on a laptop" (frame shows them) | 1 | 3.3 s (first question: models load) |
| where are my keys | video + note | 14 Oct 14:46, at 46 s: "pen, keys and desk, … putting something down" (keys visible); the note "i left my keys on the table" is the 5th proof | 5 | 0.48 s |
| where is my laptop | video | 12 Oct 21:04, at 1 s: "laptop, desk and mouse …" (laptop visible) | 5 | 0.43 s |
| did I wear a helmet | video, with speech | 13 Oct 11:25, at 3 s: "helmet, desk and dining table, 4 people …", said: "I know we do it's just a pipe thing in you" | 2 | 0.21 s |
| a dog dancing in the garden | note | the note naming the dog: "… i just saw a dog walking by, he is dancing in the garden" | 3 | 1.5 s (first after reinstall) |
| where is the giraffe | absent | "I could not find that in your notes or videos." | 0 | 0.26 s |

Screenshots: `docs/results/ask/pixel-2026-11-30-*.png`; log lines: `ask/pixel-2026-11-30-logcat.txt`.

## Found and fixed on the phone

- **Notes came back unranked.** "A dog dancing in the garden" first put two notes that only matched "dance" and
  "garden" above the one naming the dog. Keyword hits are now ranked by content words matched (notes and video texts);
  the re-run puts the dog note first. JVM test `keywordHitsWithMoreOfTheQuestionsWordsComeFirst`.
- **"leave" was searched as a word** ("where did I leave my keys") - added to the question words.

## Found, not fixed here

- **The same video twice.** "where is my laptop" shows one moment twice (15 Oct 11:03, at 0 s): the library holds the
  same file under two ids, the known fingerprint bug EYKO-152. Not hidden here.
- **A testing incident:** the first scripted run sent taps and keys partly into Spotify (the phone was in use). The
  owner was told; the later runs checked that Eykon had focus before every input and used no Back key.

## Limits (against the card's "Done when")

1. Six questions judged by the agent from the frames, not the card's 30 questions judged by a person.
2. Pixel only; no A32 timing.
3. Template mode only; the language-model mode is the next step if time allows.
4. Date and "latest" questions (EYKO-18) are not read: "yesterday" is dropped as a question word, not used as a filter.
5. The "impeccable" UI review (card step 8) is not done: that skill is not installed in this session.

## Tests

JVM suite 143 tests, 0 failures. `AskAnswerTest` (11): a question answered only by a note, only by a video, and by both
each returns the right kind first; a frame and the words said in the same slot merge; meaning-only hits never answer
alone; nothing found says so; at most 5 proofs; question words dropped; times and quotes formatted.
`AskQuestionViewModelTest` (7) rewritten for the one `ask()` call, including "not found" and a failure shown, not swallowed.
