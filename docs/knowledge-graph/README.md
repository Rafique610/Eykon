# Eykon knowledge graph

A map of the implementation: which file does what, what passes between files, and a step-by-step walk of a video from
picking it to searching it.

Open `index.html` in a browser (no server, no network).

It opens on the **walkthrough**: a progress bar on top, the file at work in the middle, what comes in on the left, what
goes out on the right. The layout stays put; only the contents change.

| You want | Do |
|---|---|
| To *see* what happens to a video | open `animation.html` |
| To follow a video through the app | Next / Back (or ← →), or Play; click a name on the progress bar to jump |
| The code line, log line and everything so far | open **Details** |
| The ask, note and failure paths | pick them in the first list (they follow the code; no run was recorded) |
| What any file is for, its inputs and outputs | **Map: phone app**, click its box |
| To find a file or function | type in the map's search box |
| A direct link | `index.html#sim=video:14` or `index.html#node=video/VideoSearch` |

## What is extracted and what is written by hand

| Part | Comes from |
|---|---|
| Files, functions, line numbers, doc comments | the source (`build.py`) |
| Which function reads or writes which table | SQL in the source (`build.py`) |
| "uses" links between files, tests that mention a file, "not reached from the app" | names in the source (`build.py`) |
| Purposes, what passes along an edge, simulation steps | `curated.py`, written from the source |
| Numbers shown in a simulation | log lines in `runs/` |

The code links are found by name, so they show what *can* call what, not what ran. If the graph and the source
disagree, the source is right and `curated.py` needs fixing.

## The animation

`animation.html` shows the two recorded clips being processed. Its pictures and sound shape are decoded from the clips and
its counts, times, transcript and scores are read from the log. The phone did not log its per-frame decisions, so
`animation_data.py` recomputes the filter rule on the laptop and writes nothing unless the counts match the phone's.
Caption text, vector values and speech positions were not recorded and are labelled as such. Remake the data with
`python3 docs/knowledge-graph/animation_data.py path/to/speech0.mp4` (the speech clip is the test clip's picture with a
6.7 s speech recording; it is not in the repository).

The side panel ("technical side") shows the model at work with its file size and runtime, the speed-up used at that
stage, and what is stored where on the phone so far. Model sizes are file sizes; speed-up measurements name their phone
and card and were not taken in the animated run unless it says so.

## Keeping it true

Without `task`, run `python3 docs/knowledge-graph/build.py` with the same options.

```bash
task knowledge-graph                  # rebuild index.html and graph.json
task knowledge-graph -- --check       # verify only
task knowledge-graph -- --reviewed    # after re-reading changed files and updating curated.py
```

The build fails when a source file has no description, or a description, edge or simulation step names a file,
function, table, asset or log line that no longer exists. A file edited since its description was last reviewed is
marked "changed!" in the graph.

`graph.json` holds the same data for scripts and coding agents.

## The recorded runs

`runs/tecno-lc8-2026-12-03.log`: two clips on a TECNO LC8 (Android 10). That phone is below the app's minimum, so the
build used was commit `da80717` plus a few uncommitted changes (lower minimum version, guards for newer Android calls,
and the one-line transcription fix proposed in PR #39). The clips are short test clips, each ending with one kept frame.
Phone tests ran the processing directly, so the screens, the WorkManager worker and the Ask screen have no recorded run.
To add a run, put its `EykonVideo` log lines under a new `## run:` heading, name it in `RUNS`, and point the steps at it.
