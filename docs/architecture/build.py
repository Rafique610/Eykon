#!/usr/bin/env python3
"""Draws the architecture diagrams of the phone app.

Writes eykon-architecture.drawio (editable, one page per diagram) and index.html (the same pages with tabs).
Edit the content here, then run:  python3 docs/architecture/build.py
Every number comes from the code or from docs/results and docs/adr; keep it that way.
"""
import json
import math
from pathlib import Path
from xml.sax.saxutils import escape, quoteattr

HERE = Path(__file__).parent

BASE = "rounded=1;arcSize=10;whiteSpace=wrap;html=1;verticalAlign=middle;spacing=8;fontSize=12;"
STYLE = {
    "person": BASE + "fillColor=#dae8fc;strokeColor=#6c8ebf;",
    "step": BASE + "fillColor=#d5e8d4;strokeColor=#82b366;",
    "screen": BASE + "fillColor=#dae8fc;strokeColor=#6c8ebf;",
    "model": BASE + "fillColor=#e1d5e7;strokeColor=#9673a6;",
    "store": "shape=cylinder3;size=8;boundedLbl=1;whiteSpace=wrap;html=1;fontSize=11;fillColor=#f5f5f5;strokeColor=#666666;fontColor=#333333;",
    "why": "shape=note;size=12;whiteSpace=wrap;html=1;align=left;verticalAlign=middle;spacing=10;fontSize=11;fillColor=#fff2cc;strokeColor=#d6b656;",
    "exit": BASE + "fillColor=#f8cecc;strokeColor=#b85450;fontSize=11;",
    "warn": BASE + "fillColor=#f8cecc;strokeColor=#b85450;strokeWidth=2;align=left;",
    "band": "rounded=1;arcSize=4;whiteSpace=wrap;html=1;verticalAlign=top;align=left;spacing=8;fontSize=13;fontStyle=1;dashed=1;fillColor=none;strokeColor=#999999;",
    "title": "text;html=1;whiteSpace=wrap;align=left;verticalAlign=middle;fontSize=22;fontStyle=1;",
    "sub": "text;html=1;whiteSpace=wrap;align=left;verticalAlign=top;fontSize=13;",
    "head": "text;html=1;whiteSpace=wrap;align=center;verticalAlign=middle;fontSize=11;fontStyle=1;fontColor=#777777;",
}
EDGE = "edgeStyle=orthogonalEdgeStyle;rounded=1;html=1;fontSize=11;labelBackgroundColor=default;strokeColor=#666666;"


def label(title, *lines):
    """A bold first line and plain lines under it."""
    body = "".join(f"<br>{escape(line)}" for line in lines)
    return f"<b>{escape(title)}</b>{body}" if title else body[4:]


class Page:
    def __init__(self, name, title, subtitle, width=1250):
        self.name, self.cells, self.n = name, [], 1
        self.box("title", title, 40, 20, width - 80, 32, raw=True)
        self.box("sub", subtitle, 40, 56, width - 80, 40, raw=True)

    def _id(self):
        self.n += 1
        return f"c{self.n}"

    def box(self, kind, value, x, y, w, h, raw=False, extra=""):
        cid = self._id()
        value = value if raw else escape(value)
        self.cells.append(
            f'<mxCell id="{cid}" value={quoteattr(value)} style="{STYLE[kind]}{extra}" vertex="1" parent="1">'
            f'<mxGeometry x="{x}" y="{y}" width="{w}" height="{h}" as="geometry"/></mxCell>')
        return cid

    def edge(self, a, b, text="", extra=""):
        cid = self._id()
        self.cells.append(
            f'<mxCell id="{cid}" value={quoteattr(escape(text))} style="{EDGE}{extra}" edge="1" parent="1" source="{a}" target="{b}">'
            '<mxGeometry relative="1" as="geometry"/></mxCell>')

    def xml(self):
        return ('<mxGraphModel adaptiveColors="auto"><root><mxCell id="0"/><mxCell id="1" parent="0"/>'
                + "".join(self.cells) + "</root></mxGraphModel>")


def height(text_lines, width, minimum=56):
    chars = max(10, (width - 22) / 6.4)
    rows = sum(max(1, math.ceil(len(t) / chars)) for t in text_lines if t)
    return max(minimum, rows * 17 + 22)


def module(name, title, subtitle, rows):
    """One module: a column of steps, with what can go wrong, what is saved and why beside each step."""
    page = Page(name, title, subtitle)
    X = {"exit": (40, 200), "step": (290, 330), "saved": (670, 190), "why": (910, 330)}
    for key, head in (("exit", "Stopped or thrown away"), ("step", "What happens, in order (file that does it)"),
                      ("saved", "Saved on the phone"), ("why", "Why it is done this way")):
        page.box("head", head, X[key][0], 104, X[key][1], 20)
    y, previous = 134, None
    for row in rows:
        title_, what, where = row["step"]
        if "section" in row:
            page.box("band", row["section"], 40, y, 1200, 28, extra="dashed=0;strokeColor=none;")
            y, previous = y + 40, None
        lines = {
            "step": [title_, what, where],
            "saved": row.get("saved", "").split("\n"),
            "why": row.get("why", "").split("\n"),
            "exit": row.get("exit", "").split("\n"),
        }
        h = max(height(v, X[k][1]) for k, v in lines.items() if any(v))
        value = f"<b>{escape(title_)}</b><br>{escape(what)}<br><font style=\"font-size:10px\" color=\"#555555\">{escape(where)}</font>"
        step = page.box(row.get("kind", "step"), value, *_at(X["step"], y, h), raw=True)
        if previous and not row.get("aside"):
            page.edge(previous, step)
        if row.get("saved"):
            page.edge(step, page.box("store", "<br>".join(map(escape, lines["saved"])), *_at(X["saved"], y, h), raw=True))
        if row.get("exit"):
            page.edge(step, page.box("exit", "<br>".join(map(escape, lines["exit"])), *_at(X["exit"], y, h), raw=True))
        if row.get("why"):
            page.box("why", "<br>".join(map(escape, lines["why"])), *_at(X["why"], y, h), raw=True)
        previous, y = (None if row.get("aside") else step), y + h + 28
    return page


def _at(column, y, h):
    return column[0], y, column[1], h


# ---------------------------------------------------------------- 1. plain words

def simple():
    p = Page("1. In plain words", "Eykon in plain words",
             "A memory for your phone. You give it videos and notes; later you ask a question and it shows you the moment that answers it.", 1100)

    def b(kind, x, y, w, h, title, *lines):
        return p.box(kind, label(title, *lines), x, y, w, h, raw=True, extra="fontSize=14;")

    add = b("person", 300, 110, 360, 60, "🎥 You give it a video")
    split = b("step", 300, 210, 360, 60, "✂️ The phone takes it apart", "into still pictures and sound")
    clean = b("step", 90, 320, 360, 70, "🖼️ Pictures", "Throws away dark, blurry and repeated ones")
    talk = b("step", 510, 320, 360, 70, "🔊 Sound", "Finds the parts where someone is talking")
    see = b("step", 90, 430, 360, 70, "👀 Notes what it can see", "Things, people, the place, what is going on")
    write = b("step", 510, 430, 360, 70, "✍️ Writes down the words", "and remembers the second each was said")
    memory = p.box("store", label("🧠 The memory, kept on your phone", "what was seen and said, and when"),
                   300, 550, 360, 90, raw=True, extra="fontSize=14;")
    note = b("person", 760, 560, 270, 70, "📝 Your own notes", "typed or spoken")
    ask = b("person", 300, 690, 360, 60, "❓ You ask: “Where are my keys?”", "typed or spoken")
    look = b("step", 300, 790, 360, 60, "🔎 It looks through the memory")
    yes = b("step", 90, 900, 360, 70, "✅ Answers, with proof", "the picture or the words, and when")
    no = b("exit", 510, 900, 360, 70, "🤷 Or says it could not find it", "when nothing matches well enough")
    for a, c in ((add, split), (split, clean), (split, talk), (clean, see), (talk, write), (see, memory), (write, memory)):
        p.edge(a, c)
    p.edge(note, memory)
    p.edge(ask, look)
    p.edge(memory, ask, "", "dashed=1;endArrow=none;")
    p.edge(look, yes)
    p.edge(look, no)
    p.box("why", label("📱 Where the work happens", "On the phone itself. It was tested in airplane mode: adding a video, asking, and speaking all worked."),
          90, 1010, 360, 90, raw=True, extra="fontSize=13;")
    p.box("warn", label("⚠️ One open privacy issue", "A building block we use can send technical usage reports to Microsoft when the phone is online. "
                        "It is not switched off yet."), 510, 1010, 360, 90, raw=True, extra="fontSize=13;")
    return p


# ---------------------------------------------------------------- 2. technical

def technical():
    p = Page("2. Technical map", "Technical architecture of the Android app",
             "Read top to bottom: screens → logic → models → storage. Pages 4 to 11 open up each part; page 12 lists the models.", 1250)

    def band(title, y, h):
        p.box("band", title, 40, y, 1170, h)

    def b(kind, x, y, w, h, title, *lines):
        return p.box(kind, label(title, *lines), x, y, w, h, raw=True)

    band("Screens (Jetpack Compose) and their ViewModels", 104, 120)
    video_ui = b("screen", 70, 140, 300, 66, "Video tab", "add, watch progress, retry, delete", "VideoScreen · VideoViewModel")
    note_ui = b("screen", 480, 140, 300, 66, "Capture tab", "type or speak a note", "AddMemoryScreen · AddMemoryViewModel")
    ask_ui = b("screen", 890, 140, 300, 66, "Ask tab", "question, answer, proof", "AskQuestionScreen · AskQuestionViewModel")

    band("Logic (Kotlin)", 250, 360)
    intake = b("step", 70, 290, 300, 80, "A · Intake (page 4)", "check, fingerprint, read date and place", "VideoCapture · VideoCopy · VideoFingerprint")
    queue = b("step", 70, 400, 300, 80, "B · Job queue and worker (page 5)", "one job per video, 12 stages, retries", "VideoJobs · VideoWorker · WorkManager")
    s1 = b("step", 70, 510, 220, 80, "C · Choose frames (page 6)", "split → filter → dedup")
    s2 = b("step", 310, 510, 220, 80, "D · Pictures (page 7)", "scene → small_objects → embed_images")
    s3 = b("step", 550, 510, 220, 80, "E · Sound (page 8)", "speech → transcribe")
    s4 = b("step", 790, 400, 190, 190, "F · Index (page 9)", "embed_texts → link → latest → finish")
    notes = b("step", 480, 290, 300, 80, "H · Notes and voice (page 11)", "record, write down, save", "QuestionSpeech · TextCaptureService")
    search = b("step", 1000, 290, 190, 300, "G · Ask and answer (page 10)", "4 searches, merged by rank, answer sentence with proof",
               "AskService · AskAnswer · VideoSearch")

    band("Models, all run by ONNX Runtime on the CPU (files copied to the phone by hand, about 990 MB)", 640, 130)
    m1 = b("model", 70, 680, 220, 70, "MobileCLIP-S2 image", "picture → 512 numbers", "143 MB")
    m2 = b("model", 310, 680, 220, 70, "YOLOX-Tiny · D-FINE S · YOLOE-11L", "object detectors", "20 · 42 · 111 MB")
    m3 = b("model", 550, 680, 220, 70, "Silero VAD · Moonshine base", "find speech · write it down", "0.6 · 287 MB")
    m4 = b("model", 790, 680, 190, 70, "bge-small", "text → 384 numbers", "133 MB")
    m5 = b("model", 1000, 680, 190, 70, "MobileCLIP-S2 text", "phrase → 512 numbers", "254 MB")

    band("Storage, all inside the app (every stage writes its result here)", 800, 130)
    files = p.box("store", label("Files, one folder per video", "frame JPEGs, 16 kHz sound"), 70, 840, 300, 76, raw=True)
    db = p.box("store", label("memories.db (SQLite, through Room)", "videos, jobs, frames, scene_records, transcripts, texts + keyword index, sightings, notes, vectors"),
               400, 840, 450, 76, raw=True)
    vec = p.box("store", label("Vector search files", "memory-mapped, scored by C code (libeykonvec)"), 950, 840, 240, 76, raw=True)

    p.edge(video_ui, intake)
    p.edge(intake, queue, "job")
    p.edge(queue, s1)
    p.edge(s1, s2)
    p.edge(s2, s3)
    p.edge(s3, s4)
    p.edge(note_ui, notes)
    p.edge(ask_ui, search)
    p.edge(s1, m1)
    p.edge(s2, m2)
    p.edge(s3, m3)
    p.edge(s4, m4)
    p.edge(search, m5)
    p.edge(db, vec, "copy")
    p.edge(vec, search, "", "exitX=1;exitY=0.5;entryX=1;entryY=0.8;")
    p.box("warn", label("⚠️ Open issue: not fully offline",
                        "onnxruntime-android 1.31.1 adds the INTERNET permission and Microsoft telemetry (mobile.events.data.microsoft.com), "
                        "on by default per Microsoft's privacy notes. The app does not switch it off. Traffic has not been measured by us."),
          40, 950, 1170, 66, raw=True)
    return p


# ---------------------------------------------------------------- 3. thinking

def thinking():
    p = Page("3. Why built this way", "The thinking behind the main choices",
             "Each row: the problem, what we chose, and what we actually measured. Where a number was never tuned or a choice did not win, it says so.", 1250)
    X = ((40, 300), (390, 330), (770, 470))
    for (x, w), head in zip(X, ("Question we had", "What we chose", "Evidence (docs/results, docs/adr)")):
        p.box("head", head, x, 104, w, 20)
    rows = [
        ("Where should it run?", "Everything on the phone; the laptop is only a lab for testing models.",
         "Project decision, 12 October. Goal: a private, local-first memory."),
        ("One big vision-language model, or several small ones?", "Small specialised models. The big model (Gemma) stays an optional last resort.",
         "Captioning every frame was too heavy: about 13 s per frame in a laptop soak test; the Infinix averaged 4.68 W."),
        ("Which frames are worth the expensive work?", "Cheap checks first (dark, blurry, unchanged), then repeat removal, then the models.",
         "Honest limit: in our tests, evenly spaced frames found as many moments, give or take one, and cost about ten times less on short busy clips. Our rule beat scene-change tools."),
        ("What counts as a repeated frame?", "Picture hash within 6 bits, or image-vector similarity 0.95 or more, against every unique frame of the video.",
         "6 bits was set on the first card and is not tuned. Comparing only with the last 30 s was tested on 27 November and failed the pass rule."),
        ("Can a normal detector find keys or earbuds?", "Two common-object detectors, plus YOLOE with a short list of the person's own things.",
         "The standard 80-class list has no keys, wallet, glasses or earbuds. YOLOX-Tiny found 18 of 32 everyday things, the smaller Nano only 4. YOLOE's licence allows academic use only."),
        ("Which speech-to-text?", "Silero to find speech, Moonshine base to write it.",
         "3.4 % word errors on read speech, best of the candidates; invents 0 to 1.2 words a minute on silence, Whisper up to 34."),
        ("How to store and search vectors?", "SQLite keeps the true copy; search reads a memory-mapped copy scored by a small C function.",
         "Samsung A32, 100,000 vectors: 565 ms → 102 ms. The old way ran out of memory at 50,000. sqlite-vec was impossible or 2.5× slower."),
        ("When should the app say “I could not find that”?", "A picture match only counts at similarity 0.2407 or more; the meaning search alone never answers.",
         "0.2407 keeps 90 % of present things and rejects 79 to 86 % of absent ones (public kitchen videos, not our own)."),
        ("How to order answers from different searches?", "First by how many of the question's words they contain, then by rank fusion.",
         "Same seven questions on the Pixel: 4 of 7 right before, 7 of 7 after (1 December). Infinix, 7 December: 5 right, 1 wrong, 1 borderline."),
        ("Should a language model write the answer?", "Not yet: a fixed sentence filled from the best proof.",
         "Owner's decision, 30 November: get the screen working end to end first."),
    ]
    y = 134
    for q, c, e in rows:
        h = max(height([q], 300), height([c], 330), height([e], 470))
        a = p.box("person", q, X[0][0], y, X[0][1], h)
        b = p.box("step", c, X[1][0], y, X[1][1], h)
        w = p.box("why", e, X[2][0], y, X[2][1], h)
        p.edge(a, b)
        p.edge(b, w, "", "dashed=1;endArrow=none;")
        y += h + 20
    return p


# ---------------------------------------------------------------- 4 to 11. modules

def intake():
    return module("4. A Adding a video", "A · Adding a video", "From tapping “Add video” to a job waiting in the queue.", [
        dict(step=("Pick a video", "The system picker returns a link to the file.", "VideoScreen → VideoViewModel"), kind="person"),
        dict(step=("Keep a link, or copy", "Keeps read access to the gallery file; copies it only if access cannot be kept.", "VideoCapture"),
             saved="folder videos/<id>/", why="No second copy of a big video unless it is needed."),
        dict(step=("Check the file", "Right type, readable as video, enough free room.", "VideoCapture"),
             exit="Refused: not a video, damaged, or phone too full", why="200 MB is always kept free."),
        dict(step=("Fingerprint it", "Reads the file once and hashes the picture and sound data only.", "VideoCopy → VideoFingerprint"),
             why="Android may remove the recording place from a copy. Hashing only picture and sound gives the same fingerprint either way (EYKO-152)."),
        dict(step=("Look for the same video, read details", "Date, place and length from the video's own metadata.", "VideoCapture.register · VideoMetadata"), exit="Same video already added"),
        dict(step=("Save the video and its job", "One transaction.", "VideoRepository · VideoJobs"),
             saved="tables videos, jobs", why="Both rows or neither, so no video is left without a job."),
        dict(step=("Wake the worker", "Page 5 continues.", "MemoryApp.kickVideoWorker")),
    ])


def queue():
    return module("5. B Job queue", "B · The job queue and background worker",
                  "How a video keeps being processed with the app closed, and what happens when something breaks.", [
        dict(step=("Android starts the worker", "A notification shows progress.", "VideoJobScheduler → VideoJobWorker (WorkManager)"),
             why="Processing takes minutes, so it must run outside the screen."),
        dict(step=("Claim the oldest queued job", "First puts jobs cut off mid-run back in the queue.", "VideoWorker"), saved="jobs: queued → running"),
        dict(step=("Run the stages one by one", "split, filter, dedup, scene, small_objects, embed_images, speech, transcribe, embed_texts, link, latest, finish", "VideoPipeline"),
             saved="jobs.stage = last finished stage", why="Work resumes at the stage that stopped; finished stages are not repeated."),
        dict(step=("Job done", "The video shows “Ready to search”.", "VideoWorker"), saved="jobs: done"),
        dict(step=("If a stage fails", "Try again, up to 3 times.", "VideoJobs.attemptFailed"), kind="exit", aside=True, section="When something goes wrong or changes",
             exit="Failed for good: shown with a Retry button", why="A damaged file fails at once, since retrying cannot help."),
        dict(step=("If speech fails", "The two speech stages are skipped, their half-written rows removed.", "VideoPipeline.optional"), aside=True,
             why="A missing speech model should not hide the video's pictures from search (EYKO-182)."),
        dict(step=("Later app updates", "Videos processed by an older pipeline (version 7 now) are redone from the stage that changed.", "MemoryApp.onCreate"), aside=True),
        dict(step=("After a reboot", "Continues from the finished stage.", "MemoryApp"), aside=True,
             why="On the Infinix the app did not restart by itself until opened (auto-start was prohibited)."),
    ])


def frames():
    return module("6. C Choosing frames", "C · Choosing the frames worth keeping",
                  "A video is thousands of nearly identical pictures. This part cuts them down before any heavy model runs.", [
        dict(step=("Stage 1: split", "3 pictures a second, at most 640 px, plus the sound as 16 kHz.", "VideoSplit · FrameExtractor · AudioExtractor"),
             saved="frame JPEGs, audio16k.wav", why="Decoding in one pass made this step about 3× faster on the Pixel."),
        dict(step=("Stage 2: filter", "Brightness, sharpness and change, on small grey copies. Works in slots of 9 frames (3 s).", "VideoFilter · FrameFilters"),
             exit="Too dark, too bright, blurred or unchanged", saved="frames: reason for each",
             why="Plain arithmetic, no model. The thresholds are starting values, not tuned."),
        dict(step=("Stage 3a: picture hash", "A 64-bit fingerprint of the picture; within 6 bits of an earlier one means repeat.", "VideoDedup · FrameHash"),
             exit="Near-identical picture", why="Very cheap. The 6 has no cited source and is not tuned."),
        dict(step=("Stage 3b: meaning check", "MobileCLIP turns the picture into 512 numbers; similarity 0.95 or more means repeat.", "VideoDedup · ImageEmbedder"),
             exit="Same scene again", saved="clip_vectors.bin",
             why="Catches the same scene when the camera moved. The numbers are reused later, so the model runs once per frame."),
        dict(step=("Unique frames go on", "Example from a recorded 10 s test clip: 30 frames → 3 → 1.", "Page 7"), kind="person"),
    ])


def pictures():
    return module("7. D Understanding pictures", "D · Understanding the pictures", "For each unique frame: what is in it, and a form that search can use.", [
        dict(step=("Stage 4: find objects", "YOLOX-Tiny and D-FINE S look for objects and people; their lists are merged.", "OptionA · ObjectDetector · DfineDetector"),
             why="The two know different lists of things."),
        dict(step=("Stage 4: place and action", "Compares the picture's numbers with stored phrases; the best one counts only with a share of 0.30 or more.", "OptionA · scene_prompts.json"),
             why="A picture with desks or chairs can no longer be “inside a car”: that happened on 9 of 113 frames."),
        dict(step=("Stage 4: write a caption", "Personal things are named first; actions are smoothed over 6 s.", "VideoScene"),
             saved="scene_records", why="A caption can be searched by words."),
        dict(step=("Stage 5: small things", "Only frames that look likely (0.15) go to YOLOE, which looks for keys, earbuds and the like.", "VideoSmallObjects · YoloeDetector"),
             saved="scene_records updated", why="The common detectors cannot name these. On everyday video the gate runs YOLOE on only 15 to 20 % of frames."),
        dict(step=("Stage 6: store picture numbers", "One 512-number MobileCLIP-S2 vector per kept frame.", "VideoEmbedImages · VideoVectors"),
             saved="image_vec", why="This is what lets a typed phrase find a picture with no caption word in it."),
    ])


def sound():
    return module("8. E Understanding sound", "E · Understanding the sound", "Turning speech into searchable words that point at the right second.", [
        dict(step=("Stage 7: find the speech", "Silero marks where someone talks (segments at most 28 s).", "VideoSpeech · SpeechEngine"),
             exit="Silence is left out", saved="audio_segments",
             why="The writing model only hears speech. A simple loudness rule found 52 % of speech where Silero found 84 %."),
        dict(step=("Stage 7: mark loud sounds", "Loud stretches without speech (-40 dB, 0.3 s or more) are noted as “sound”.", "VideoSpeech.segments"),
             why="Starting values, not tuned. Nothing searches these yet."),
        dict(step=("Stage 8: write it down", "Moonshine base writes the words, English only.", "SpeechEngine · Moonshine int8"),
             why="Chosen by measurement (ADR 0002). Runs on the app's own ONNX Runtime, so no second runtime is shipped."),
        dict(step=("Stage 8: cut into chunks", "195 words each, overlapping by 30, keeping the start second of every word.", "VideoSpeech.chunks"),
             saved="transcript_chunks", why="Per-word times let an answer point at the second the word was said (EYKO-178)."),
    ])


def index():
    return module("9. F Building the memory", "F · Building the memory (index)", "Making captions and speech searchable, and tracking where things were last seen.", [
        dict(step=("Stage 9: index the text", "Every caption and transcript chunk gets a keyword entry and a 384-number meaning vector.", "VideoEmbedTexts · bge-small"),
             saved="video_texts, video_texts_fts, text_vec",
             why="Keywords find exact words; meaning vectors find similar wording. The phone's SQLite has FTS4, not FTS5."),
        dict(step=("Stage 10: check the links", "Every row must have its partner and a time inside the video.", "VideoLink"),
             exit="Any problem fails the job", why="An answer must never point at proof that does not exist."),
        dict(step=("Stage 11: latest sighting", "Each detected object is cut out and compared with MobileCLIP-S2; same label with similarity 0.87 or more is the same thing.", "VideoLatest"),
             saved="object_sightings", why="Meant for “where did I last see it?”. No screen or search reads it yet."),
        dict(step=("Stage 12: finish", "The video is marked ready; pictures of dropped frames are deleted.", "VideoPipeline"),
             saved="videos: ready", why="Saves storage."),
        dict(step=("Search copy of the vectors", "Written next to the database and rebuilt if it no longer matches.", "VideoVectors · VectorBlock · eykonvec.c"),
             saved="memories.db.*.vec / .ids", why="Fast search without filling the app's memory (page 3)."),
        dict(step=("Delete a video", "Removes everything found in it. The gallery file is never touched.", "VideoRepository.delete"), kind="person", aside=True, section="Separately, when you delete",
             exit="Refused while it is processing"),
    ])


def ask():
    return module("10. G Ask and answer", "G · Asking a question", "Four searches run, their results are merged, and the best proof becomes the answer.", [
        dict(step=("Ask", "Typed, or spoken and written down on the phone (page 11).", "AskQuestionScreen"), kind="person"),
        dict(step=("Take the important words", "“Where are my keys” → keys.", "AskAnswer.contentWords")),
        dict(step=("Search 1: notes", "Keyword search of your notes.", "AskService.notes"), saved="memories_fts"),
        dict(step=("Search 2: pictures", "MobileCLIP-S2 text turns the words into 512 numbers, compared with every kept frame.", "VideoSearch · TextEmbedder · eykonvec.c"),
             saved="image_vec", exit="Matches under 0.2407 are ignored", why="Without a cut-off there is always a “closest” picture, even for a dog that was never filmed."),
        dict(step=("Search 3: video words", "Keyword search of captions and transcripts.", "AskService.videoWords"), saved="video_texts_fts"),
        dict(step=("Search 4: video meaning", "bge-small finds similar wording.", "AskService.videoMeaning"), saved="text_vec",
             why="Only supports a result another search found; it never answers alone."),
        dict(step=("Merge and filter", "Order by question words matched, then rank fusion (k = 60). With 2 or more words, a proof needs at least half of them.", "AskAnswer.fuse"),
             exit="Nothing left: “I could not find that”", why="One shared word once gave a wrong answer after a video was deleted."),
        dict(step=("“Where” questions", "The last moment the thing was seen in that video goes first.", "AskAnswer.lastSeenFirst"),
             why="Where it was left matters, not when it was picked up."),
        dict(step=("Show the answer", "One sentence and up to 5 proofs; a video proof opens its picture.", "AskQuestionScreen"), kind="person",
             why="No language model writes the answer yet."),
    ])


def voice():
    return module("11. H Notes and voice", "H · Notes and voice", "Saving your own notes, and speaking instead of typing.", [
        dict(step=("Type, or tap Speak", "Listening stops by itself after 60 s for a note, 15 s for a question.", "SpeakButton · AddMemoryViewModel"), kind="person"),
        dict(step=("Record", "16 kHz sound into a temporary file.", "AudioCaptureService"), saved="temporary WAV in the cache"),
        dict(step=("Write the words down", "The same Silero and Moonshine as for videos.", "QuestionSpeech"),
             exit="Nothing heard: asks to try again", why="Works with no network, and Google's recogniser is not used (EYKO-179). The recording is then deleted."),
        dict(step=("Check, then save", "The words are shown so you can correct them.", "AddMemoryViewModel.saveMemory")),
        dict(step=("Store the note", "Long text is cut into chunks and indexed by keyword.", "TextCaptureService · MemoryDao"),
             saved="memories, memories_fts", why="Notes have no meaning vector yet, so they are found by their words only."),
    ])


def models():
    p = Page("12. Models", "The models in the pipeline",
             "Eight model files, about 990 MB, run by ONNX Runtime on the phone's CPU. Copied to the phone by hand, not packed inside the app.", 1250)
    X = ((40, 220), (290, 270), (590, 180), (800, 440))
    for (x, w), head in zip(X, ("Model", "Where it is used", "Size and licence", "Why this one (what is recorded)")):
        p.box("head", head, x, 104, w, 20)
    rows = [
        ("MobileCLIP-S2 image", "Picture → 512 numbers. Repeat check (page 6), place and action, picture search, object crops (pages 7 and 9).",
         "143 MB. Apple research licence: research and academic use only.",
         "We found no recorded comparison with another picture model."),
        ("MobileCLIP-S2 text", "Question words → 512 numbers, compared with the picture numbers (page 10, search 2).",
         "254 MB. Same licence.", "It is the partner of the image model: both give numbers that can be compared with each other."),
        ("YOLOX-Tiny", "Stage 4: common objects and the number of people.", "20 MB. Apache-2.0.",
         "Found 18 of 32 everyday things in our frames; the smaller Nano found 4."),
        ("D-FINE S (Objects365)", "Stage 4: a second detector with a longer list of things (365).", "42 MB. Apache-2.0.",
         "Objects365 was the best fixed-list option with a free licence (14 October test)."),
        ("YOLOE-11L", "Stage 5: keys and earbuds, only on frames MobileCLIP flags.", "111 MB. AGPL-3.0: academic use only.",
         "Replaced OWLv2: on the Pixel 2.3 s a frame against 13.3 s, about 570 MB of memory against 5 GB. Its word list is fixed when exported."),
        ("Silero VAD", "Finds where someone is speaking (pages 8 and 11).", "0.6 MB. MIT.",
         "Found 84 % of speech time; a loudness rule found 52 %."),
        ("Moonshine base (int8)", "Writes speech as text (pages 8 and 11). English only.", "287 MB. MIT.",
         "3.4 % word errors on read speech, best of those tried. Moonshine tiny is the fallback if base is too slow."),
        ("bge-small-en-v1.5", "Text → 384 numbers for captions, transcripts and questions (pages 9 and 10).", "133 MB. MIT.",
         "The same model the laptop prototype used; the phone's copy was checked against it."),
    ]
    y = 134
    for name, use, size, why in rows:
        h = max(height([use], 270), height([size], 180), height([why], 440))
        p.box("model", label(name), X[0][0], y, X[0][1], h, raw=True, extra="fontSize=13;")
        p.box("step", use, X[1][0], y, X[1][1], h)
        p.box("screen", size, X[2][0], y, X[2][1], h)
        p.box("why", why, X[3][0], y, X[3][1], h)
        y += h + 14
    p.box("warn", label("Before any public release", "MobileCLIP (research only) and YOLOE (AGPL) would have to be replaced or re-licensed."),
          40, y + 8, 1200, 52, raw=True)
    p.box("why", label("Not part of the pipeline", "Gemma 4 (a language model) is only an optional last resort; no answer or caption in the app comes from it."),
          40, y + 74, 1200, 52, raw=True)
    return p


PAGES = [simple(), technical(), thinking(), intake(), queue(), frames(), pictures(), sound(), index(), ask(), voice(), models()]

VIEWER = """<!doctype html><html lang="en"><head><meta charset="utf-8"><title>Eykon architecture</title>
<meta name="viewport" content="width=device-width,initial-scale=1"><style>
body{margin:0;font:14px system-ui,sans-serif;background:#fff;color:#222}
nav{position:sticky;top:0;z-index:5;background:#fff;border-bottom:1px solid #ddd;padding:8px;display:flex;flex-wrap:wrap;gap:6px}
button{border:1px solid #bbb;background:#f6f6f6;border-radius:6px;padding:6px 10px;cursor:pointer}
button.on{background:#222;color:#fff;border-color:#222}
#view{max-width:1290px;margin:0 auto;padding:8px}
</style></head><body><nav id="tabs"></nav><div id="view">Loading the draw.io viewer (needs internet the first time)…</div>
<script>
const PAGES = __PAGES__;
function show(i){
  const view=document.getElementById('view'); view.innerHTML='';
  const el=document.createElement('div'); el.style.maxWidth='100%';
  el.setAttribute('data-mxgraph',JSON.stringify({xml:PAGES[i].xml,nav:false,resize:true,toolbar:'zoom',lightbox:false,'dark-mode':false}));
  view.appendChild(el); GraphViewer.createViewerForElement(el);
  document.querySelectorAll('button').forEach((b,k)=>b.classList.toggle('on',k===i));
  history.replaceState(null,'','#'+(i+1)); scrollTo(0,0);
}
function start(){
  PAGES.forEach((p,i)=>{const b=document.createElement('button');b.textContent=p.name;b.onclick=()=>show(i);document.getElementById('tabs').appendChild(b)});
  show(Math.min(PAGES.length,Math.max(1,parseInt(location.hash.slice(1))||1))-1);
}
</script>
<script src="https://viewer.diagrams.net/js/viewer-static.min.js" onload="start()"
 onerror="document.getElementById('view').textContent='Could not load the draw.io viewer. Open eykon-architecture.drawio in draw.io instead.'"></script>
</body></html>
"""

if __name__ == "__main__":
    mxfile = "".join(f'<diagram id="p{i}" name={quoteattr(p.name)}>{p.xml()}</diagram>' for i, p in enumerate(PAGES, 1))
    (HERE / "eykon-architecture.drawio").write_text(f"<mxfile>{mxfile}</mxfile>\n", encoding="utf-8")
    data = json.dumps([{"name": p.name, "xml": p.xml()} for p in PAGES]).replace("</", "<\\/")
    (HERE / "index.html").write_text(VIEWER.replace("__PAGES__", data), encoding="utf-8")
    import xml.dom.minidom
    xml.dom.minidom.parse(str(HERE / "eykon-architecture.drawio"))
    print(f"wrote {len(PAGES)} pages to {HERE.name}/eykon-architecture.drawio and index.html")
