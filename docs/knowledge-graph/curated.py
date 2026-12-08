"""The hand-written half of the knowledge graph. Everything here was written from the source on 3 December 2026.

build.py extracts the rest (files, functions, line numbers, table reads and writes, code references) from the source,
and refuses to build when something named here no longer exists. After changing a file's description, or after
re-reading a file that changed, run `python3 docs/knowledge-graph/build.py --reviewed`.

Node ids: app files are paths under android/app/src/main/java/com/eykon/memory without ".kt";
"native/eykonvec" is the C file; "table:", "file:", "model:" and "asset:" are data nodes.
"""

# ── Lanes of the app view, left to right ────────────────────────────────────
LANES = [
    ("screens", "Screens and app start"),
    ("intake", "Adding a video"),
    ("jobs", "Job engine"),
    ("stages", "Processing stages (run in this order)"),
    ("helpers", "Media and maths helpers"),
    ("ml", "Model wrappers"),
    ("models", "Model files and assets"),
    ("data", "Tables and files on disk"),
    ("search", "Search and ask"),
    ("notes", "Typed and spoken notes"),
    ("unwired", "Not reached from the running app"),
]

# ── App files: id -> (lane, purpose) ────────────────────────────────────────
FILES = {
    # screens and app start
    "MemoryApp": ("screens", "Application object. Builds the database, job queue and worker once per process; on start requeues interrupted jobs, redoes videos after a pipeline version change, and kicks the worker."),
    "MainActivity": ("screens", "The only activity. Wires the three view models (add note, ask, video), asks for the notification permission, and kicks the video worker every time the app is opened."),
    "ui/navigation/AppNavigation": ("screens", "Bottom tabs: add a memory, ask, video."),
    "ui/screens/VideoScreen": ("screens", "The Video tab: system file picker, saved-video list with each job's status in plain words, Retry, and the per-video frame list (kept or dropped, and why)."),
    "ui/viewmodels/VideoViewModel": ("screens", "State of the Video tab. Saves the picked video, kicks the worker, and re-reads the list once a second only while a job is queued or running."),
    "ui/screens/AskQuestionScreen": ("screens", "The one Ask screen: question box, the answer, and proof cards (note or video moment with picture and quote)."),
    "ui/viewmodels/AskQuestionViewModel": ("screens", "State of the Ask screen. Runs one question through AskService off the main thread."),
    "ui/screens/AddMemoryScreen": ("screens", "The add-a-memory tab: type or speak a note, save it, see saved notes."),
    "ui/viewmodels/AddMemoryViewModel": ("screens", "State of the add-a-memory tab: records a spoken note, has it written down on the phone, and saves the text as note rows."),
    "ui/components/SpeakButton": ("screens", "The Speak button on the Ask and Capture tabs: asks for the microphone, then shows Speak, Stop, Understanding."),
    "ui/components/MemoryCountBadge": ("screens", "Header bar with the number of saved notes."),
    "ui/theme/Theme": ("screens", "App colour theme."),
    "ui/theme/Color": ("screens", "Colour constants."),
    "ui/theme/Type": ("screens", "Text styles."),
    # intake
    "video/VideoCapture": ("intake", "Checks a picked video, reads it in place (or copies it if the phone will not keep the read permission), reads its metadata, refuses duplicates, and adds the video row and its job in one transaction."),
    "video/VideoMetadata": ("intake", "Pure parsers: accepted file types, recording time, GPS location."),
    "video/VideoCopy": ("intake", "Copies or reads the file while fingerprinting it, and refuses when the phone is too full."),
    "video/VideoFingerprint": ("intake", "SHA-256 of the picture and sound data only, so a copy with the recording place removed is still recognised as the same video."),
    "video/VideoSource": ("intake", "Says where a video's bytes are (gallery link or local copy) and opens them for the decoders."),
    "video/VideoRepository": ("intake", "Reads and writes the videos table, and builds the list and frame views for the screen. Also deletes a video with everything found in it, refusing while it is being processed; the gallery file is never touched."),
    # jobs
    "video/VideoJobs": ("jobs", "The job queue, kept in SQLite: claim, record the stage reached, retry, fail, requeue."),
    "video/VideoJobWorker": ("jobs", "WorkManager long-running worker with a foreground notification, so processing continues in the background and after a reboot. Also the scheduler that enqueues it."),
    "video/VideoWorker": ("jobs", "Runs one job at a time through the stages, saving each finished stage so a job resumes where it stopped. Three attempts, or one for a permanent failure."),
    "video/VideoPipeline": ("jobs", "The ordered list of 12 stages and the pipeline version. Also holds the last stage, 'finish', which marks the video ready and deletes dropped frame pictures. The two speech stages are optional: if one fails, the video stays searchable without speech."),
    "video/VideoSchema": ("jobs", "Creates the video tables, indexes and keyword-index triggers, and adds new columns to old databases."),
    # stages
    "video/VideoSplit": ("stages", "Stage 1, split: decodes 3 frames a second into JPEGs and the sound into a 16 kHz mono WAV, and writes one frames row per picture."),
    "video/VideoFilter": ("stages", "Stage 2, filter: looks at each slot of 9 frames and marks dark, bright, blurred or unchanged frames as dropped, with the reason."),
    "video/VideoDedup": ("stages", "Stage 3, dedup: drops a frame that repeats an earlier unique one, first by a 64-bit picture hash, then by image-vector similarity. Saves the unique vectors."),
    "video/VideoScene": ("stages", "Stage 4, scene: for every kept frame writes objects, people, place, action and a caption."),
    "video/VideoSmallObjects": ("stages", "Stage 5, small_objects: on frames flagged as likely to hold small personal things, looks for keys and earbuds and rewrites the caption."),
    "video/VideoEmbedImages": ("stages", "Stage 6, embed_images: stores one 512-number vector for every kept frame, reusing the ones dedup computed."),
    "video/VideoSpeech": ("stages", "Stages 7 and 8, speech and transcribe: cuts the WAV into speech and loud-sound segments, then writes the speech down as transcript chunks."),
    "video/VideoEmbedTexts": ("stages", "Stage 9, embed_texts: turns every caption and transcript chunk into a searchable text row with a 384-number vector."),
    "video/VideoLink": ("stages", "Stage 10, link: checks that every row points at its video and moment; fails the job for good if not."),
    "video/VideoLatest": ("stages", "Stage 11, latest: records a sighting for each detected object and marks which sighting of the same object is the newest."),
    # helpers
    "video/FrameExtractor": ("helpers", "Hardware video decoding: one pass over the file, or seeking frame by frame as a fallback."),
    "video/AudioExtractor": ("helpers", "Decodes the video's sound track into a WAV file (silence if there is no track)."),
    "video/MonoResampler": ("helpers", "Mixes channels to one and lowers the sample rate to 16 kHz."),
    "video/FrameFilters": ("helpers", "The picture measurements and thresholds the filter stage uses (brightness, sharpness, change)."),
    "video/FrameHash": ("helpers", "64-bit difference hash of a frame and the distance between two hashes."),
    "video/OptionA": ("helpers", "Describes one frame: runs the two detectors, merges their boxes, and picks place and action by comparing the image vector with stored phrase vectors. A frame showing room furniture can never be 'inside a car'."),
    "video/VideoVectors": ("helpers", "The vector store: writes vectors to SQLite, mirrors them into a memory-mapped file, and scores every row against a query."),
    "video/VectorBlock": ("helpers", "One block of vectors in memory or a mapped file, in the storage modes that were compared; the app uses MAPPED_NATIVE."),
    "native/eykonvec": ("helpers", "C with ARM NEON: dot product of the query with every row of the mapped vector file."),
    "video/SearchWindows": ("helpers", "Grows a time window around a hit over neighbouring frames that score almost as well."),
    "video/FrameTime": ("helpers", "Formats a number of seconds for the screen."),
    "video/MakerSettings": ("helpers", "Which battery setting to point the person to on phone brands that stop background work."),
    # ml
    "ml/vision/ImageEmbedder": ("ml", "MobileCLIP-S2 image encoder: a picture in, 512 numbers out."),
    "ml/vision/TextEmbedder": ("ml", "MobileCLIP-S2 text encoder: a phrase in, 512 numbers out, comparable with picture vectors."),
    "ml/vision/ClipTokenizer": ("ml", "CLIP's word-piece tokenizer in Kotlin."),
    "ml/vision/ObjectDetector": ("ml", "YOLOX-Tiny detector (80 everyday classes); also provides box overlap."),
    "ml/vision/DfineDetector": ("ml", "D-FINE S detector (365 classes)."),
    "ml/vision/YoloeDetector": ("ml", "YOLOE-11L detector with a fixed word list; the app uses it for keys and earbuds."),
    "ml/vision/ImagePrep": ("ml", "Turns a picture into a detector's square input."),
    "video/SpeechEngine": ("ml", "The only file that knows the speech engine: Silero voice detection and Moonshine speech-to-text on ONNX Runtime."),
    "ml/embedder/BgeEmbedder": ("ml", "bge-small text embedder: a sentence in, 384 numbers out."),
    "ml/embedder/WordPieceTokenizer": ("ml", "BERT-style tokenizer for bge-small."),
    "assistant/ModelManager": ("ml", "Says which folder on the phone holds the model files (also tracks the Gemma file)."),
    # search and ask
    "retrieval/AskService": ("search", "Answers one question: searches notes, video frames, video words and video meaning, then lets AskAnswer fuse them."),
    "retrieval/AskAnswer": ("search", "The answer rules in plain Kotlin: content words, keyword query, reciprocal-rank fusion, the 'not found' rule and the answer sentence. A question of two or more content words needs at least half of them in a proof; a 'where' question shows the last moment the thing was seen first."),
    "video/VideoSearch": ("search", "Finds frames matching a phrase: scores every kept frame of the ready videos and returns the best distinct time windows."),
    # notes
    "retrieval/QuestionSpeech": ("notes", "Writes down a spoken question or note on the phone with the videos' speech engine, then deletes the recording."),
    "capture/AudioCaptureService": ("notes", "Records microphone sound into a WAV file."),
    "capture/TextCaptureService": ("notes", "Cleans and chunks note text into note rows. Its embedder is never set, so notes are saved without a vector."),
    "ml/embedder/TokenizerHelper": ("notes", "Chunks long text (also used for transcript chunk sizes)."),
    "data/MemoryDatabase": ("notes", "The Room database: note table, its keyword index, and it creates the video tables."),
    "data/MemoryDao": ("notes", "Queries on the note table."),
    "data/MemoryRecord": ("notes", "One note row."),
    "data/Converters": ("notes", "Stores a note's vector as text."),
    # unwired
    "ml/embedder/LocalEmbedder": ("unwired", "The earlier note embedder. Nothing in the app creates one."),
    "retrieval/SearchService": ("unwired", "The earlier note search (meaning, keywords, re-ranking). The app no longer creates it; the Ask screen uses AskService."),
    "retrieval/QueryExpander": ("unwired", "Adds related words to a query; only used by SearchService."),
    "ml/reranker/LocalCrossEncoder": ("unwired", "Re-ranker model wrapper; only used by SearchService."),
    "assistant/LiteRTGenerator": ("unwired", "Runs Gemma 4 on the phone. Only the test screen uses it, and no navigation leads there."),
    "assistant/PromptBuilder": ("unwired", "Builds the Gemma prompt."),
    "assistant/GenerationParams": ("unwired", "Gemma generation settings."),
    "ui/screens/GenerationTestScreen": ("unwired", "Developer screen to try Gemma; not in the navigation."),
    "ui/viewmodels/GenerationTestViewModel": ("unwired", "State of that developer screen."),
    "ui/components/RetrievedMemoryCard": ("unwired", "Card for the earlier search results; nothing shows it."),
}

# ── Data nodes: id -> (lane, purpose) ───────────────────────────────────────
DATA = {
    "file:picked": ("data", "The person's own video file in the gallery, read in place through a kept permission (or a private copy)."),
    "file:frames": ("data", "videos/<id>/frames/NNNNNN.jpg: decoded frames, longer side at most 640."),
    "file:wav": ("data", "videos/<id>/audio16k.wav: the sound, 16 kHz mono."),
    "file:clipvec": ("data", "videos/<id>/clip_vectors.bin: image vectors of the unique frames, saved by dedup for later stages."),
    "file:vecfile": ("data", "<database>.<table>.vec and .ids: memory-mapped copy of a vector table, built at search time."),
    "table:videos": ("data", "One row per video: path, source link, times, place, status (processing, ready, failed)."),
    "table:jobs": ("data", "One job per video: status, last finished stage, attempts, error."),
    "table:frames": ("data", "One row per decoded frame: time, file, hash, kept or dropped and why."),
    "table:scene_records": ("data", "Per kept frame: objects with boxes, place, action, people, caption."),
    "table:audio_segments": ("data", "Speech and loud-sound stretches of the sound track."),
    "table:transcript_chunks": ("data", "What was said, with start, end, confidence and each word's start second."),
    "table:video_texts": ("data", "Searchable texts: captions and transcript chunks."),
    "table:video_texts_fts": ("data", "Keyword index over video_texts, kept in step by triggers."),
    "table:image_vec": ("data", "512-number vector per kept frame."),
    "table:text_vec": ("data", "384-number vector per video text."),
    "table:object_sightings": ("data", "Each time an object is seen, with a crop vector and which sighting is the latest."),
    "table:audio_windows": ("data", "Sound windows. Nothing writes it yet."),
    "table:audio_vec": ("data", "Sound vectors. Nothing writes it yet."),
    "table:memories": ("data", "Typed and spoken notes."),
    "table:memories_fts": ("data", "Keyword index over notes, kept in step by triggers."),
    "model:mobileclip_image": ("models", "mobileclip_s2_image.onnx (research-only licence). Pushed to the phone, not in the app."),
    "model:mobileclip_text": ("models", "mobileclip_s2_text.onnx (research-only licence)."),
    "model:yolox": ("models", "yolox_tiny.onnx."),
    "model:dfine": ("models", "dfine_s_obj365.onnx."),
    "model:yoloe": ("models", "yoloe_11l_own.onnx (AGPL-3.0)."),
    "model:silero": ("models", "silero_vad.onnx."),
    "model:moonshine": ("models", "moonshine-base-en/ (four ONNX files and tokens.txt)."),
    "model:bge": ("models", "bge_small_en_v1.5.onnx."),
    "model:gemma": ("models", "gemma-4-E2B-it.litertlm. Only the unwired developer screen uses it."),
    "asset:scene_prompts": ("models", "scene_prompts.json in the app: vectors of the place, action and small-object phrases."),
    "asset:dfine_labels": ("models", "dfine_labels.json: D-FINE's class names."),
    "asset:yoloe_words": ("models", "yoloe_words.json: YOLOE's word list and which words the app uses."),
    "asset:clip_bpe_merges": ("models", "clip_bpe_merges.txt: CLIP tokenizer rules."),
    "asset:bge_vocab": ("models", "bge_vocab.txt: bge tokenizer vocabulary."),
}

NAMES = {
    "file:picked": "picked video", "file:frames": "frames/*.jpg", "file:wav": "audio16k.wav", "file:clipvec": "clip_vectors.bin",
    "file:vecfile": "*.vec and *.ids",
    "model:mobileclip_image": "mobileclip_s2_image.onnx", "model:mobileclip_text": "mobileclip_s2_text.onnx", "model:yolox": "yolox_tiny.onnx",
    "model:dfine": "dfine_s_obj365.onnx", "model:yoloe": "yoloe_11l_own.onnx", "model:silero": "silero_vad.onnx",
    "model:moonshine": "moonshine-base-en/", "model:bge": "bge_small_en_v1.5.onnx", "model:gemma": "gemma-4-E2B-it.litertlm",
}

# ── What passes between nodes: (from, to, what) ─────────────────────────────
FLOWS = [
    # app start and screens
    ("MainActivity", "MemoryApp", "app opened: kickVideoWorker()"),
    ("MainActivity", "ui/navigation/AppNavigation", "three view models"),
    ("ui/navigation/AppNavigation", "ui/screens/VideoScreen", "Video tab"),
    ("ui/navigation/AppNavigation", "ui/screens/AskQuestionScreen", "Ask tab"),
    ("ui/navigation/AppNavigation", "ui/screens/AddMemoryScreen", "Add tab"),
    ("file:picked", "ui/screens/VideoScreen", "the file chosen in the system picker"),
    ("ui/screens/VideoScreen", "ui/viewmodels/VideoViewModel", "picked file Uri; Retry job id; open frame list"),
    ("ui/viewmodels/VideoViewModel", "ui/screens/VideoScreen", "videos with job status, 'ready to search' notice, frame list"),
    ("ui/viewmodels/VideoViewModel", "video/VideoCapture", "Uri to save"),
    ("video/VideoCapture", "ui/viewmodels/VideoViewModel", "SavedVideo, or a refusal message"),
    ("ui/viewmodels/VideoViewModel", "MemoryApp", "kickVideoWorker()"),
    ("ui/viewmodels/VideoViewModel", "video/VideoRepository", "list and frame queries"),
    ("video/VideoRepository", "ui/viewmodels/VideoViewModel", "videos with jobs; frames with drop reasons"),
    ("ui/viewmodels/VideoViewModel", "video/VideoJobs", "retry(jobId)"),
    # intake
    ("file:picked", "video/VideoCapture", "bytes and metadata of the video"),
    ("video/VideoCapture", "video/VideoMetadata", "mime type, raw date and location strings"),
    ("video/VideoMetadata", "video/VideoCapture", "extension, recording time, (lat, lon)"),
    ("video/VideoCapture", "video/VideoCopy", "input stream"),
    ("video/VideoCopy", "video/VideoCapture", "size and fingerprints (or a no-room refusal)"),
    ("video/VideoRepository", "video/VideoLatest", "forget a deleted video's sightings"),
    ("video/VideoRepository", "video/VideoVectors", "drop the search copy after a delete"),
    ("video/VideoCopy", "video/VideoFingerprint", "the file's bytes as they stream past"),
    ("video/VideoFingerprint", "video/VideoCopy", "hash of the media data; hash of every byte"),
    ("video/VideoCapture", "video/VideoSource", "gallery link or copy path"),
    ("video/VideoCapture", "video/VideoRepository", "findByHash; the new Video row"),
    ("video/VideoCapture", "video/VideoJobs", "enqueue(videoId)"),
    ("video/VideoRepository", "table:videos", "insert row"),
    ("video/VideoJobs", "table:jobs", "queue rows and status changes"),
    ("video/VideoSchema", "data/MemoryDatabase", "CREATE TABLE and trigger statements"),
    # job engine
    ("MemoryApp", "video/VideoJobWorker", "WorkManager request"),
    ("video/VideoJobWorker", "video/VideoWorker", "drainWhenIdle(shouldStop)"),
    ("video/VideoWorker", "video/VideoJobWorker", "current video and stage, for the notification"),
    ("video/VideoWorker", "video/VideoJobs", "claim, stageDone, done, attemptFailed"),
    ("video/VideoJobs", "video/VideoWorker", "the claimed Job and its last finished stage"),
    ("video/VideoPipeline", "video/VideoWorker", "ordered list of (stage name, function)"),
    ("video/VideoPipeline", "table:videos", "status = 'ready'"),
    ("video/VideoPipeline", "file:frames", "deletes pictures of dropped frames"),
    *[("video/VideoWorker", s, "(database, video id)") for s in (
        "video/VideoSplit", "video/VideoFilter", "video/VideoDedup", "video/VideoScene", "video/VideoSmallObjects",
        "video/VideoEmbedImages", "video/VideoSpeech", "video/VideoEmbedTexts", "video/VideoLink", "video/VideoLatest")],
    # split
    ("file:picked", "video/FrameExtractor", "compressed video"),
    ("video/VideoSplit", "video/VideoSource", "is the file still readable?"),
    ("video/VideoSplit", "video/FrameExtractor", "source, frame times (3 a second)"),
    ("video/FrameExtractor", "video/VideoSplit", "(frame number, second) of each saved picture"),
    ("video/FrameExtractor", "file:frames", "JPEG, longer side <= 640, quality 90"),
    ("video/VideoSplit", "video/AudioExtractor", "source, duration, 16 000 Hz"),
    ("file:picked", "video/AudioExtractor", "compressed sound"),
    ("video/AudioExtractor", "video/MonoResampler", "decoded PCM"),
    ("video/MonoResampler", "video/AudioExtractor", "16 kHz mono samples"),
    ("video/AudioExtractor", "file:wav", "WAV file"),
    ("video/VideoSplit", "table:frames", "one row per frame"),
    # filter
    ("file:frames", "video/VideoFilter", "frame pictures, one slot of 9 at a time"),
    ("video/VideoFilter", "video/FrameFilters", "small grey copies"),
    ("video/FrameFilters", "video/VideoFilter", "drop reason or keep; brightness, sharpness"),
    ("video/VideoFilter", "table:frames", "kept, drop_reason, brightness, sharpness"),
    # dedup
    ("file:frames", "video/VideoDedup", "kept frame pictures"),
    ("video/VideoDedup", "video/FrameHash", "small grey picture"),
    ("video/FrameHash", "video/VideoDedup", "64-bit hash, bit distance"),
    ("video/VideoDedup", "ml/vision/ImageEmbedder", "frame file"),
    ("ml/vision/ImageEmbedder", "video/VideoDedup", "512-number vector"),
    ("video/VideoDedup", "file:clipvec", "vectors of unique frames"),
    ("video/VideoDedup", "table:frames", "phash; duplicates marked kept = 0"),
    # scene
    ("file:frames", "video/VideoScene", "kept frame pictures"),
    ("file:clipvec", "video/VideoScene", "saved image vectors"),
    ("video/VideoScene", "video/OptionA", "frame file and its vector"),
    ("video/OptionA", "video/VideoScene", "Perception: objects, people, place, action"),
    ("asset:scene_prompts", "video/OptionA", "phrase vectors"),
    ("video/OptionA", "ml/vision/ObjectDetector", "picture, confidence >= 0.35"),
    ("ml/vision/ObjectDetector", "video/OptionA", "boxes, including people"),
    ("video/OptionA", "ml/vision/DfineDetector", "picture"),
    ("ml/vision/DfineDetector", "video/OptionA", "boxes (its 'person' is left out)"),
    ("video/VideoScene", "table:scene_records", "objects, action, place, people, caption"),
    # small objects
    ("file:clipvec", "video/VideoSmallObjects", "image vectors, to decide which frames to flag"),
    ("table:scene_records", "video/VideoSmallObjects", "records of kept frames"),
    ("video/VideoSmallObjects", "video/OptionA", "flagged(vector)?"),
    ("video/VideoSmallObjects", "ml/vision/YoloeDetector", "flagged frame picture"),
    ("ml/vision/YoloeDetector", "video/VideoSmallObjects", "keys / earbuds boxes"),
    ("video/VideoSmallObjects", "video/VideoScene", "buildCaption, objectsJson"),
    ("video/VideoSmallObjects", "table:scene_records", "updated objects and caption"),
    # embed images
    ("file:clipvec", "video/VideoEmbedImages", "vectors computed by dedup"),
    ("video/VideoEmbedImages", "ml/vision/ImageEmbedder", "only frames with no saved vector"),
    ("video/VideoEmbedImages", "video/VideoVectors", "put(image_vec, frame id, vector)"),
    ("video/VideoVectors", "table:image_vec", "vector blob"),
    # speech
    ("file:wav", "video/VideoSpeech", "samples"),
    ("video/VideoSpeech", "video/SpeechEngine", "samples; speech stretches to write down"),
    ("video/SpeechEngine", "video/VideoSpeech", "speech segments; words with times and confidence"),
    ("video/VideoSpeech", "table:audio_segments", "speech and sound segments"),
    ("video/VideoSpeech", "table:transcript_chunks", "chunks of 195 words, 30 overlapping"),
    # embed texts
    ("table:scene_records", "video/VideoEmbedTexts", "captions"),
    ("table:transcript_chunks", "video/VideoEmbedTexts", "transcript text"),
    ("video/VideoEmbedTexts", "ml/embedder/BgeEmbedder", "each text"),
    ("ml/embedder/BgeEmbedder", "video/VideoEmbedTexts", "384-number vector"),
    ("video/VideoEmbedTexts", "table:video_texts", "one row per text"),
    ("table:video_texts", "table:video_texts_fts", "triggers keep the keyword index in step"),
    ("video/VideoEmbedTexts", "video/VideoVectors", "put(text_vec, text id, vector)"),
    ("video/VideoVectors", "table:text_vec", "vector blob"),
    # latest
    ("table:scene_records", "video/VideoLatest", "detected objects per kept frame"),
    ("file:frames", "video/VideoLatest", "pictures to crop"),
    ("video/VideoLatest", "ml/vision/ImageEmbedder", "object crops"),
    ("video/VideoLatest", "video/VideoLink", "moment(recorded_at, second)"),
    ("video/VideoLatest", "table:object_sightings", "sightings, latest marked"),
    # models
    ("model:mobileclip_image", "ml/vision/ImageEmbedder", "weights"),
    ("model:mobileclip_text", "ml/vision/TextEmbedder", "weights"),
    ("model:yolox", "ml/vision/ObjectDetector", "weights"),
    ("model:dfine", "ml/vision/DfineDetector", "weights"),
    ("asset:dfine_labels", "ml/vision/DfineDetector", "class names"),
    ("model:yoloe", "ml/vision/YoloeDetector", "weights"),
    ("asset:yoloe_words", "ml/vision/YoloeDetector", "word list"),
    ("model:silero", "video/SpeechEngine", "voice detector weights"),
    ("model:moonshine", "video/SpeechEngine", "speech-to-text weights"),
    ("model:bge", "ml/embedder/BgeEmbedder", "weights"),
    ("asset:bge_vocab", "ml/embedder/WordPieceTokenizer", "vocabulary"),
    ("ml/embedder/WordPieceTokenizer", "ml/embedder/BgeEmbedder", "token ids"),
    ("asset:clip_bpe_merges", "ml/vision/ClipTokenizer", "merge rules"),
    ("ml/vision/ClipTokenizer", "ml/vision/TextEmbedder", "token ids"),
    ("model:gemma", "assistant/LiteRTGenerator", "weights"),
    # search and ask
    ("ui/screens/AskQuestionScreen", "ui/viewmodels/AskQuestionViewModel", "typed or spoken question"),
    ("ui/viewmodels/AskQuestionViewModel", "ui/screens/AskQuestionScreen", "Answer with proofs"),
    ("ui/viewmodels/AskQuestionViewModel", "retrieval/AskService", "ask(question)"),
    ("retrieval/AskService", "ui/viewmodels/AskQuestionViewModel", "Answer"),
    ("retrieval/AskService", "retrieval/AskAnswer", "question; four ranked proof lists"),
    ("retrieval/AskAnswer", "retrieval/AskService", "content words; fused answer"),
    ("retrieval/AskService", "data/MemoryDao", "keyword query on notes"),
    ("table:memories_fts", "data/MemoryDao", "matching notes"),
    ("retrieval/AskService", "video/VideoSearch", "the question's content words"),
    ("video/VideoSearch", "retrieval/AskService", "frame hits with time windows"),
    ("table:video_texts_fts", "retrieval/AskService", "keyword matches in captions and transcripts"),
    ("retrieval/AskService", "ml/embedder/BgeEmbedder", "the question"),
    ("table:video_texts", "retrieval/AskService", "texts for the best rows"),
    ("video/VideoVectors", "retrieval/AskService", "text_vec scores"),
    ("video/VideoSearch", "ml/vision/TextEmbedder", "phrase"),
    ("ml/vision/TextEmbedder", "video/VideoSearch", "512-number vector"),
    ("video/VideoSearch", "video/VideoVectors", "scores(image_vec, query)"),
    ("table:image_vec", "video/VideoVectors", "vectors"),
    ("table:text_vec", "video/VideoVectors", "vectors"),
    ("video/VideoVectors", "file:vecfile", "mapped copy of the table"),
    ("video/VideoVectors", "video/VectorBlock", "mapped rows"),
    ("video/VectorBlock", "native/eykonvec", "buffer and query"),
    ("native/eykonvec", "video/VectorBlock", "one score per row"),
    ("video/VideoVectors", "video/VideoSearch", "ids and scores of every row"),
    ("video/VideoSearch", "video/SearchWindows", "times and scores of one video"),
    ("video/SearchWindows", "video/VideoSearch", "(start, end) window"),
    ("table:frames", "video/VideoSearch", "kept frames of ready videos"),
    # notes
    ("ui/screens/AddMemoryScreen", "ui/viewmodels/AddMemoryViewModel", "typed text; record, stop, save"),
    ("ui/components/SpeakButton", "ui/screens/AddMemoryScreen", "button tapped"),
    ("ui/components/SpeakButton", "ui/screens/AskQuestionScreen", "button tapped"),
    ("ui/viewmodels/AddMemoryViewModel", "capture/AudioCaptureService", "record the note to a WAV"),
    ("ui/viewmodels/AskQuestionViewModel", "capture/AudioCaptureService", "record the question to a WAV"),
    ("capture/AudioCaptureService", "retrieval/QuestionSpeech", "WAV file, deleted after use"),
    ("retrieval/QuestionSpeech", "video/SpeechEngine", "samples"),
    ("video/SpeechEngine", "retrieval/QuestionSpeech", "speech segments; words"),
    ("retrieval/QuestionSpeech", "ui/viewmodels/AddMemoryViewModel", "the words said"),
    ("retrieval/QuestionSpeech", "ui/viewmodels/AskQuestionViewModel", "the question as text"),
    ("ui/viewmodels/AddMemoryViewModel", "capture/TextCaptureService", "note text and source"),
    ("capture/TextCaptureService", "ml/embedder/TokenizerHelper", "long text to chunk"),
    ("capture/TextCaptureService", "ui/viewmodels/AddMemoryViewModel", "note rows (empty vector)"),
    ("ui/viewmodels/AddMemoryViewModel", "data/MemoryDao", "insertAll(notes)"),
    ("data/MemoryDao", "table:memories", "note rows"),
    ("table:memories", "table:memories_fts", "triggers keep the keyword index in step"),
]


# ── Simulations ─────────────────────────────────────────────────────────────
def step(node, fns, title, what, take=(), give=(), log=None, state=None):
    """node: the file at work; fns: its functions, in call order; take/give: [(other node, data)];
    log: {run: text that must appear in a log line of that run}; state: {what now exists: value per run}."""
    return dict(node=node, fns=list(fns), title=title, what=what, take=list(take), give=list(give), log=log or {}, state=state or {})


def intake():
    return [
        step("ui/screens/VideoScreen", ["VideoScreen"], "Pick a video",
             "The person taps Add video. The system file picker returns a link to the file; on first use the app also asks to read recording places.",
             take=[("file:picked", "chosen file")], give=[("ui/viewmodels/VideoViewModel", "Uri")]),
        step("ui/viewmodels/VideoViewModel", ["onVideoPicked"], "Hand the file to intake",
             "Shows 'saving', then calls VideoCapture.save off the main thread.",
             take=[("ui/screens/VideoScreen", "Uri")], give=[("video/VideoCapture", "Uri")]),
        step("video/VideoCapture", ["save", "saveChecked", "keepReadPermission", "refuseUnreadable"], "Check the file",
             "Checks the type, keeps the read permission, checks there is room, and refuses a file the phone cannot read as video. If the permission cannot be kept, saveStream copies the file instead.",
             take=[("ui/viewmodels/VideoViewModel", "Uri"), ("file:picked", "type, header")], give=[("video/VideoCopy", "input stream")]),
        step("video/VideoCopy", ["roomProblem", "hashOnly"], "Fingerprint the video",
             "Reads the whole file once to get its size and fingerprint, without making a copy.",
             take=[("video/VideoCapture", "input stream")], give=[("video/VideoCapture", "size, SHA-256")]),
        step("video/VideoCapture", ["register", "originalLocation"], "Read metadata and refuse duplicates",
             "Looks both fingerprints up, reads recording time, place and duration, and builds the Video row.",
             take=[("file:picked", "metadata")], give=[("video/VideoMetadata", "raw date and place"), ("video/VideoRepository", "findByHash")]),
        step("video/VideoRepository", ["findByHash", "transaction", "insert"], "Save the video row",
             "The video row and its job are written in one transaction: both or neither.",
             take=[("video/VideoCapture", "Video")], give=[("table:videos", "row, status processing")], state={"videos row": "status = processing"}),
        step("video/VideoJobs", ["enqueue"], "Queue the job", "One job row: status queued, no stage done yet.",
             take=[("video/VideoCapture", "video id")], give=[("table:jobs", "queued job")], state={"jobs row": "queued"}),
        step("ui/viewmodels/VideoViewModel", ["onVideoPicked", "watchJobs"], "Start processing and watch",
             "Asks the app to start the worker, and re-reads the list every second while a job is queued or running.",
             take=[("video/VideoCapture", "SavedVideo")], give=[("MemoryApp", "kickVideoWorker()")]),
        step("MemoryApp", ["kickVideoWorker"], "Ask Android to run the worker", "VideoJobScheduler appends a unique WorkManager request.",
             give=[("video/VideoJobWorker", "work request")]),
        step("video/VideoJobWorker", ["doWork", "run", "foregroundInfo", "launchProgressUpdates"], "Run in the background",
             "Shows the notification and starts the queue loop. The phone-test runs below skip this and the screens: they call the worker directly.",
             take=[("MemoryApp", "work request")], give=[("video/VideoWorker", "drainWhenIdle")]),
        step("video/VideoWorker", ["drainWhenIdle", "drain", "runOnce", "stagesAfter"], "Claim the job",
             "Requeues cut-off jobs, claims the oldest queued one, and runs every stage after the last finished one, recording each.",
             take=[("video/VideoPipeline", "12 stages"), ("video/VideoJobs", "Job")], give=[("video/VideoJobs", "claim / stageDone")], state={"jobs row": "running"}),
    ]


def stages():
    return [
        step("video/VideoSplit", ["run", "clearEarlierRun", "frameTimes", "resetDir"], "Stage 1: split (start)",
             "Finds the source, removes anything an earlier run left, and lists the times to sample: 3 a second.",
             take=[("video/VideoWorker", "video id")], give=[("video/FrameExtractor", "source, times")]),
        step("video/FrameExtractor", ["decodeInOnePass", "toJpeg", "rotate"], "Decode the frames",
             "Plays the file through the hardware decoder once, saving a shrunken JPEG at each wanted time. seekEachFrame is the fallback.",
             take=[("file:picked", "compressed video")], give=[("file:frames", "JPEGs")],
             log={"clip10": "split real: 30 frames", "speech": "split speech0: 20 frames"}, state={"frame pictures": {"clip10": "30", "speech": "20"}}),
        step("video/AudioExtractor", ["toWav", "decode"], "Extract the sound",
             "Decodes the sound track, resamples it to 16 kHz mono, writes the WAV; then split writes the frames rows.",
             take=[("file:picked", "compressed sound")], give=[("file:wav", "WAV"), ("video/VideoSplit", "sample count")],
             log={"clip10": "audio 10.0 s", "speech": "audio 6.7 s"}, state={"frames rows": {"clip10": "30", "speech": "20"}, "WAV": {"clip10": "10.0 s", "speech": "6.7 s"}}),
        step("video/VideoFilter", ["run", "loadSmallGray"], "Stage 2: filter",
             "Per slot of 9 frames, FrameFilters drops dark, bright, blurred and unchanged pictures. Every frame gets its reason, brightness and sharpness.",
             take=[("file:frames", "pictures")], give=[("video/FrameFilters", "grey copies"), ("table:frames", "decisions")],
             log={"clip10": "filter real: kept 3 of 30", "speech": "filter speech0: kept 3 of 20"}, state={"kept frames": {"clip10": "3 of 30", "speech": "3 of 20"}}),
        step("video/VideoDedup", ["run", "cosine", "writeVectors"], "Stage 3: dedup",
             "Layer 1: picture hash within 6 bits of an earlier unique frame. Layer 2: image vector with cosine 0.95 or more. Unique vectors are saved.",
             take=[("file:frames", "kept pictures"), ("video/FrameHash", "hash"), ("ml/vision/ImageEmbedder", "vector")], give=[("file:clipvec", "unique vectors"), ("table:frames", "duplicates")],
             log={"clip10": "dedup real: kept 1 of 3", "speech": "dedup speech0: kept 1 of 3"}, state={"kept frames": {"clip10": "1", "speech": "1"}, "saved vectors": {"clip10": "1", "speech": "1"}}),
        step("video/OptionA", ["describe", "merge", "perception", "bestPlace", "bestPrompt", "probabilities"], "Stage 4: describe each kept frame",
             "YOLOX-Tiny and D-FINE detect objects; the merged list gives objects and the people count; place and action are the best phrase if its share reaches 0.30.",
             take=[("video/VideoScene", "frame and vector"), ("ml/vision/ObjectDetector", "boxes"), ("ml/vision/DfineDetector", "boxes"), ("asset:scene_prompts", "phrases")], give=[("video/VideoScene", "Perception")]),
        step("video/VideoScene", ["run", "buildCaption", "objectsJson"], "Stage 4: scene (write)",
             "Smooths the actions over 6 s, builds a caption (personal things named first) and writes one record per kept frame.",
             take=[("video/OptionA", "Perception")], give=[("table:scene_records", "records")],
             log={"clip10": "scene real: 1 frames", "speech": "scene speech0: 1 frames"}, state={"scene records": {"clip10": "1", "speech": "1"}}),
        step("video/VideoSmallObjects", ["run"], "Stage 5: small objects",
             "Only frames whose vector is close to a small-object phrase (0.15) go to YOLOE. Its keys and earbuds are added and the caption rewritten.",
             take=[("table:scene_records", "records"), ("file:clipvec", "vectors")], give=[("ml/vision/YoloeDetector", "flagged frames"), ("table:scene_records", "update")],
             log={"clip10": "small_objects real: 1 frames looked at, 0 found", "speech": "small_objects speech0: 1 frames looked at, 0 found"}, state={"small objects found": {"clip10": "0", "speech": "0"}}),
        step("video/VideoEmbedImages", ["run"], "Stage 6: embed images",
             "Stores a vector for every kept frame, reusing what dedup computed.",
             take=[("file:clipvec", "vectors")], give=[("video/VideoVectors", "put")],
             log={"clip10": "embed_images real: 1 vectors stored (1 reused", "speech": "embed_images speech0: 1 vectors stored (1 reused"}, state={"image_vec rows": {"clip10": "1", "speech": "1"}}),
        step("video/SpeechEngine", ["speechSegments", "vad"], "Stage 7: find the speech",
             "Silero reads the sound in windows of 512 samples; VideoSpeech.segments adds loud non-speech stretches.",
             take=[("video/VideoSpeech", "samples"), ("model:silero", "weights")], give=[("video/VideoSpeech", "speech stretches")]),
        step("video/VideoSpeech", ["runSegments", "readWav", "segments", "loudness"], "Stage 7: speech (write)", "Writes the audio_segments rows.",
             take=[("file:wav", "samples")], give=[("table:audio_segments", "segments")],
             log={"clip10": "speech real: 0 speech + 1 sound", "speech": "speech speech0: 1 speech + 0 sound"}, state={"audio segments": {"clip10": "0 speech, 1 sound", "speech": "1 speech, 0 sound"}}),
        step("video/SpeechEngine", ["words", "moonshine", "argmaxSoftmax", "toWords", "release"], "Stage 8: write the speech down",
             "Moonshine turns each speech stretch into tokens, one at a time, then words. With no speech this does nothing.",
             take=[("video/VideoSpeech", "speech samples"), ("model:moonshine", "weights")], give=[("video/VideoSpeech", "words")]),
        step("video/VideoSpeech", ["runTranscribe", "chunks", "encodeStarts"], "Stage 8: transcribe (write)", "Groups words into chunks and keeps each word's start second.",
             take=[("video/SpeechEngine", "words")], give=[("table:transcript_chunks", "chunks")],
             log={"clip10": "transcribe real: 0 words", "speech": "transcribe speech0: 18 words in 1 chunks"}, state={"transcript chunks": {"clip10": "0", "speech": "1 (18 words)"}}),
        step("video/VideoEmbedTexts", ["run"], "Stage 9: embed texts",
             "Every caption and transcript chunk becomes a video_texts row; triggers index its words; bge gives it a vector.",
             take=[("table:scene_records", "captions"), ("table:transcript_chunks", "transcript"), ("ml/embedder/BgeEmbedder", "vectors")], give=[("table:video_texts", "rows"), ("video/VideoVectors", "put")],
             log={"clip10": "embed_texts real: 1 texts (1 captions, 0", "speech": "embed_texts speech0: 2 texts (1 captions, 1"}, state={"video texts": {"clip10": "1", "speech": "2"}, "text_vec rows": {"clip10": "1", "speech": "2"}}),
        step("video/VideoLink", ["run", "problems"], "Stage 10: link check", "Counts rows that are missing a partner or timed outside the video. Any problem fails the job for good.",
             take=[("table:video_texts", "rows")], log={"clip10": "link real: every row", "speech": "link speech0: every row"}, state={"link check": "passed"}),
        step("video/VideoLatest", ["run", "runFrames", "cropVectors", "cropSquare", "relink", "link"], "Stage 11: latest sighting",
             "Embeds a crop of every detected object; crops of the same label with cosine 0.87 or more are the same thing, and the newer one replaces the older as latest.",
             take=[("table:scene_records", "objects"), ("file:frames", "pictures")], give=[("table:object_sightings", "sightings")],
             log={"clip10": "latest real: 0 sightings", "speech": "latest speech0: 0 sightings"}, state={"object sightings": {"clip10": "0", "speech": "0"}}),
        step("video/VideoPipeline", ["run", "deleteDropped"], "Stage 12: finish", "Marks the video ready and deletes the pictures of dropped frames.",
             give=[("table:videos", "ready"), ("file:frames", "delete dropped")],
             log={"clip10": "finish real: ready; 29", "speech": "finish speech0: ready; 19"}, state={"videos row": "status = ready", "frame pictures": {"clip10": "1", "speech": "1"}}),
        step("video/VideoWorker", ["runOnce"], "Job done", "Marks the job done. The Video tab's next poll shows 'Ready to search'.",
             give=[("video/VideoJobs", "done")], state={"jobs row": "done"},
             log={"speech": "job 32.5 s"}),
    ]


def search():
    return [
        step("video/VideoSearch", ["frames"], "Search the frames", "Takes the phrase and asks for scores of every stored frame vector.",
             give=[("ml/vision/TextEmbedder", "phrase")]),
        step("ml/vision/TextEmbedder", ["embed", "tokenizer", "session"], "Phrase to vector", "Tokenizes the phrase and runs the text encoder.",
             take=[("ml/vision/ClipTokenizer", "token ids"), ("model:mobileclip_text", "weights")], give=[("video/VideoSearch", "512 numbers")]),
        step("video/VideoVectors", ["scores", "loadMapped", "load"], "Load the vectors", "Checks MAX(id), then maps the vector file (an in-memory database, as in the phone tests, loads into memory instead).",
             take=[("table:image_vec", "vectors")], give=[("video/VectorBlock", "rows")]),
        step("native/eykonvec", ["Java_com_eykon_memory_video_VectorNative_scoreF32"], "Score every row", "NEON dot product per row. The in-memory test path uses VideoVectors.dot instead of this.",
             take=[("video/VectorBlock", "buffer, query")], give=[("video/VectorBlock", "scores")]),
        step("video/VideoSearch", ["frames", "hit"], "Rank and build windows", "Best score first; each hit grows a window (neighbours at 0.85 of the hit, gaps up to 10 s, plus 1.5 s each side) and later hits inside a window are skipped. Up to 20 hits.",
             take=[("video/SearchWindows", "windows"), ("table:frames", "frames of ready videos")], give=[("retrieval/AskService", "hits")],
             log={"clip10": "search test_clip.mp4 \"a laptop\""}, state={"best hit for 'a laptop'": {"clip10": "0.7 s, score 0.157"}}),
    ]


def ask():
    return [
        step("ui/screens/AskQuestionScreen", ["AskQuestionScreen"], "Ask a question", "Typed or spoken.", give=[("ui/viewmodels/AskQuestionViewModel", "question")]),
        step("ui/viewmodels/AskQuestionViewModel", ["askQuestion"], "Send it", "One call to AskService.ask off the main thread.",
             give=[("retrieval/AskService", "question")]),
        step("retrieval/AskAnswer", ["contentWords", "stem", "stems", "ftsQuery"], "Take the content words", "Drops filler words, trims endings, and builds an OR query.",
             take=[("retrieval/AskService", "question")], give=[("retrieval/AskService", "words")]),
        step("retrieval/AskService", ["ask", "channel", "notes"], "Channel 1: notes", "Keyword search of typed and spoken notes; more matched words rank first.",
             take=[("table:memories_fts", "matches")], give=[("data/MemoryDao", "query")]),
        step("retrieval/AskService", ["frames", "said"], "Channel 2: video frames", "VideoSearch on the content words; only hits scoring 0.2407 or more count. The words being said at that moment are attached.",
             take=[("video/VideoSearch", "hits")]),
        step("retrieval/AskService", ["videoWords", "rows", "textProof", "frameNear"], "Channel 3: video words", "Keyword search of captions and transcripts; a transcript hit points at the second the matched word was said.",
             take=[("table:video_texts_fts", "matches")]),
        step("retrieval/AskService", ["videoMeaning"], "Channel 4: video meaning", "bge vector of the question against every text vector; top 20. It can only support a proof another channel found.",
             take=[("ml/embedder/BgeEmbedder", "vector"), ("video/VideoVectors", "scores")]),
        step("retrieval/AskAnswer", ["answer", "wordsNeeded", "isWhere", "lastSeenFirst", "fuse", "template"], "Decide and answer",
             "If notes, frames and video words are all empty: 'I could not find that'. Otherwise fuse by rank (k = 60), drop proofs with fewer than half of the question's content words, put the last sighting first for a 'where' question, keep 5, and fill the answer sentence.",
             take=[("retrieval/AskService", "four lists")], give=[("retrieval/AskService", "Answer")]),
        step("ui/screens/AskQuestionScreen", ["AskQuestionScreen", "ProofCard", "FrameDialog"], "Show answer and proof", "The sentence, then the proof cards; a video proof opens its picture.",
             take=[("ui/viewmodels/AskQuestionViewModel", "Answer")]),
    ]


def note():
    return [
        step("ui/screens/AddMemoryScreen", ["AddMemoryScreen", "CaptureInputCard"], "Type or speak a note", "", give=[("ui/viewmodels/AddMemoryViewModel", "text or voice")]),
        step("ui/viewmodels/AddMemoryViewModel", ["onVoiceTapped", "startListening", "stopListening"], "Voice, if used",
             "Records the sound, and stops by itself after 60 seconds.", give=[("capture/AudioCaptureService", "record to a WAV")]),
        step("retrieval/QuestionSpeech", ["transcribe"], "Write the words down", "Silero finds the speech and Moonshine writes it, on the phone, then the recording is deleted.",
             take=[("capture/AudioCaptureService", "WAV file")], give=[("ui/viewmodels/AddMemoryViewModel", "the words, to check before saving")]),
        step("ui/viewmodels/AddMemoryViewModel", ["saveMemory"], "Save", "", give=[("capture/TextCaptureService", "text")]),
        step("capture/TextCaptureService", ["createMemoriesFromText"], "Make note rows", "Chunks the text. No embedder is set, so the vector is empty: notes are found by keywords only.",
             take=[("ml/embedder/TokenizerHelper", "chunks")], give=[("ui/viewmodels/AddMemoryViewModel", "rows")]),
        step("data/MemoryDao", ["insertAll"], "Write", "Triggers add the words to the keyword index.", give=[("table:memories", "rows"), ("table:memories_fts", "words")]),
    ]


def failure():
    return [
        step("video/VideoWorker", ["runOnce"], "A stage throws", "The error's type and a short message are kept; no stage after it runs.", give=[("video/VideoJobs", "attemptFailed")]),
        step("video/VideoJobs", ["attemptFailed"], "Count the attempt", "Back to queued, or failed after 3 attempts (at once for a PermanentFailure). A failed job marks the video failed.",
             give=[("table:jobs", "queued or failed"), ("table:videos", "failed")]),
        step("ui/viewmodels/VideoViewModel", ["onRetry"], "The person taps Retry", "", give=[("video/VideoJobs", "retry")]),
        step("video/VideoJobs", ["retry"], "Queue again", "Attempts reset; the finished stage is kept, so work resumes at the stage that failed. Every stage first removes its own old rows.",
             give=[("table:jobs", "queued")]),
        step("MemoryApp", ["onCreate"], "Or the app was killed", "On the next start a job left 'running' is requeued, and finished videos from an older pipeline version are redone.",
             give=[("video/VideoJobs", "requeueInterrupted, requeueAfter, requeueBehind")]),
    ]


def chaptered(steps):
    """Give each step the short chapter name shown on the progress bar."""
    short = {"1": "Split", "2": "Filter", "3": "Dedup", "4": "Scene", "5": "Small objects", "6": "Image vectors",
             "7": "Speech", "8": "Transcribe", "9": "Text vectors", "10": "Link", "11": "Latest", "12": "Finish"}
    stage = None
    for s in steps:
        if s["title"].startswith("Stage "):
            n = s["title"].split()[1].rstrip(":")
            stage = s["chapter"] = f"{n} {short[n]}"
        elif s["title"] == "Job done":
            s["chapter"] = "Done"
        elif s["node"] in ("MemoryApp", "video/VideoJobWorker", "video/VideoWorker"):
            s["chapter"] = "Start job"
        elif stage is None:
            s["chapter"] = "Add video"
        elif s["node"] in ("video/FrameExtractor", "video/AudioExtractor"):
            s["chapter"] = stage  # helpers of the stage in progress
        else:
            s["chapter"] = "Search"
    return steps


RUNS = {
    "clip10": "10 s test clip, TECNO LC8, 3 Dec 2026 (processing and a search; run by a phone test)",
    "speech": "6.7 s clip with speech, TECNO LC8, 3 Dec 2026 (processing; run by a phone test)",
}
LOG_FILE = "runs/tecno-lc8-2026-12-03.log"

SCENARIOS = [
    dict(id="video", name="Add a video: pick, process, search", runs=["clip10", "speech"], steps=chaptered(intake() + stages() + search())),
    dict(id="ask", name="Ask a question (code path only, no recorded run)", runs=[], steps=ask()),
    dict(id="note", name="Save a typed or spoken note (code path only)", runs=[], steps=note()),
    dict(id="failure", name="A stage fails, or the app is killed (code path only)", runs=[], steps=failure()),
]
