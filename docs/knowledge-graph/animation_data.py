#!/usr/bin/env python3
"""Make animation-data.js: the real frames and sound shape of the recorded clips, for animation.html.

    python3 docs/knowledge-graph/animation_data.py path/to/speech0.mp4

Needs google-chrome (it decodes the video; no other packages). The phone's per-frame decisions were not logged, so the
filter rule of FrameFilters.kt is recomputed here on the laptop's decoded frames, and the counts must match the phone's log
or nothing is written.
"""
import base64, http.server, json, re, subprocess, sys, tempfile, threading
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]

PAGE = """<script>
const SRC = /*SRC*/null;
(async () => {
 const out = {};
 for (const [key, url] of Object.entries(SRC)) {
  const bytes = await (await fetch(url)).arrayBuffer();
  const video = document.createElement("video"); video.muted = true; video.preload = "auto";
  video.src = URL.createObjectURL(new Blob([bytes], {type: "video/mp4"}));
  await new Promise((ok, no) => { video.onloadeddata = ok; video.onerror = () => no("cannot decode " + key); });
  const W = video.videoWidth, H = video.videoHeight, n = Math.ceil(video.duration * 3 - 1e-6), frames = [];
  const k = Math.max(1, Math.ceil(Math.max(W, H) / 640)), fw = Math.floor(W / k), fh = Math.floor(H / k);
  const full = Object.assign(document.createElement("canvas"), {width: fw, height: fh}), g = full.getContext("2d", {willReadFrequently: true});
  const small = Object.assign(document.createElement("canvas"), {width: 192, height: Math.round(192 * fh / fw)});
  for (let i = 0; i < n; i++) {
   await new Promise(ok => { video.onseeked = ok; video.currentTime = i / 3 + 0.001; });
   g.drawImage(video, 0, 0, fw, fh); small.getContext("2d").drawImage(full, 0, 0, small.width, small.height);
   frames.push({t: i / 3, jpg: small.toDataURL("image/jpeg", 0.78), ...measure(g.getImageData(0, 0, fw, fh).data, fw, fh)});
  }
  const audio = await new OfflineAudioContext(1, 16000, 16000).decodeAudioData(bytes.slice(0));
  const a = audio.getChannelData(0), bins = 240, wave = [];
  for (let b = 0; b < bins; b++) { let m = 0; for (let j = Math.floor(b * a.length / bins); j < Math.floor((b + 1) * a.length / bins); j++) m = Math.max(m, Math.abs(a[j])); wave.push(+m.toFixed(3)); }
  decide(frames);
  for (const f of frames) f.hash = dHash(f.gray, f.gw, f.gh);
  out[key] = {width: W, height: H, duration: video.duration, audioSeconds: audio.duration, wave, frames: frames.map(({gray, gw, gh, ...f}) => f)};
 }
 await fetch("/done", {method: "POST", body: JSON.stringify(out)});
})().catch(e => fetch("/done", {method: "POST", body: JSON.stringify({error: String(e)})}));
// the maths of FrameFilters.kt
function measure(d, W, H) {
 const k = Math.max(1, Math.round(Math.max(W, H) / 320)), w = Math.floor(W / k), h = Math.floor(H / k), p = new Int32Array(w * h);
 for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) { let s = 0; for (let dy = 0; dy < k; dy++) for (let dx = 0; dx < k; dx++) { const i = 4 * ((y * k + dy) * W + x * k + dx); s += (d[i] * 9798 + d[i + 1] * 19235 + d[i + 2] * 3735 + 16384) >> 15; } p[y * w + x] = Math.floor((s + Math.floor(k * k / 2)) / (k * k)); }
 let sum = 0, sq = 0, bright = 0;
 for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) { const up = (y === 0 ? 1 : y - 1) * w, down = (y === h - 1 ? h - 2 : y + 1) * w, row = y * w, l = x === 0 ? 1 : x - 1, r = x === w - 1 ? w - 2 : x + 1; const v = p[up + x] + p[down + x] + p[row + l] + p[row + r] - 4 * p[row + x]; sum += v; sq += v * v; bright += p[row + x]; }
 const N = w * h; return {brightness: bright / N, sharpness: sq / N - (sum / N) ** 2, gray: p, gw: w, gh: h};
}
// FrameHash.kt: area-average to 9x8 gray values, one bit per value brighter than its left neighbour
function dHash(p, w, h) {
 const sx = w / 9, sy = h / 8, tiny = [];
 for (let oy = 0; oy < 8; oy++) for (let ox = 0; ox < 9; ox++) {
  const top = oy * sy, bottom = (oy + 1) * sy, left = ox * sx, right = (ox + 1) * sx; let s = 0;
  for (let y = Math.floor(top); y < Math.min(h, Math.ceil(bottom)); y++) { const wy = Math.min(bottom, y + 1) - Math.max(top, y); for (let x = Math.floor(left); x < Math.min(w, Math.ceil(right)); x++) s += p[y * w + x] * (Math.min(right, x + 1) - Math.max(left, x)) * wy; }
  tiny.push(Math.round(s / (sx * sy)));
 }
 let bits = ""; for (let y = 0; y < 8; y++) for (let x = 1; x < 9; x++) bits += tiny[y * 9 + x] > tiny[y * 9 + x - 1] ? "1" : "0";
 return bits;
}
function hist(p) { const b = new Array(64).fill(0); for (const v of p) b[Math.floor(v * 64 / 256)]++; return b; }
function still(a, b) { let s = 0; for (let i = 0; i < a.length; i++) s += Math.abs(a[i] - b[i]); const x = hist(a), y = hist(b); let sh = 0; for (let i = 0; i < 64; i++) sh += Math.sqrt(x[i] * y[i]); return s / a.length < 6 && Math.sqrt(Math.max(0, 1 - sh / a.length)) < 0.10; }
function decide(frames) {
 let prev = null;
 for (let s = 0; s < frames.length; s += 9) {
  const slot = frames.slice(s, s + 9); let best = null;
  for (const f of slot) { f.reason = f.brightness < 25 ? "dark" : f.brightness > 235 ? "bright" : "less sharp"; if (f.reason === "less sharp" && (!best || f.sharpness > best.sharpness)) best = f; }
  if (!best) continue;
  best.reason = best.sharpness < 60 ? "blurry" : prev && still(prev, best.gray) ? "still" : null;
  if (!best.reason) prev = best.gray;
 }
}
</script>"""


def decode(sources):
    result = {}
    done = threading.Event()

    class Handler(http.server.BaseHTTPRequestHandler):
        def do_GET(self):
            key = self.path.strip("/")
            body = sources[key].read_bytes() if key in sources else PAGE.replace("/*SRC*/null", json.dumps({k: "/" + k for k in sources})).encode()
            self.send_response(200)
            self.send_header("Content-Type", "video/mp4" if key in sources else "text/html")
            self.end_headers()
            self.wfile.write(body)

        def do_POST(self):
            result.update(json.loads(self.rfile.read(int(self.headers["Content-Length"]))))
            self.send_response(204)
            self.end_headers()
            done.set()

        def log_message(self, *args):
            pass

    server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Handler)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    with tempfile.TemporaryDirectory() as profile:
        chrome = subprocess.Popen(["google-chrome", "--headless=new", "--disable-gpu", f"--user-data-dir={profile}", "--remote-debugging-port=0",
                                   f"http://127.0.0.1:{server.server_port}/"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        try:
            if not done.wait(90):
                sys.exit("chrome did not finish decoding")
        finally:
            chrome.terminate()
            chrome.wait(10)
            server.shutdown()
    if "error" in result:
        sys.exit(result["error"])
    return result


def facts(lines, name):
    """The numbers the animation shows, read from the phone's log lines of one run."""
    def find(stage, pattern):
        for line in lines:
            m = re.search(rf" {stage} {name}: .*?{pattern}", line)
            if m:
                return [int(x) if x.isdigit() else x for x in m.groups()]
        sys.exit(f"log has no {stage} line for {name}")
    out = dict(zip(("frames",), find("split", r"(\d+) frames")))
    out.update(zip(("kept", "total"), find("filter", r"kept (\d+) of (\d+)")))
    still = [re.search(rf"filter {name}:.*still (\d+)", x) for x in lines]
    out["still"] = next((int(m.group(1)) for m in still if m), 0)
    out.update(zip(("unique",), find("dedup", r"kept (\d+) of")))
    out.update(zip(("captions",), find("scene", r"(\d+) frames described")))
    out.update(zip(("looked", "found"), find("small_objects", r"(\d+) frames looked at, (\d+) found")))
    out.update(zip(("vectors",), find("embed_images", r"(\d+) vectors")))
    out.update(zip(("speech", "sound", "speechSeconds"), find("speech", r"(\d+) speech \+ (\d+) sound segments, ([\d.]+) s")))
    out.update(zip(("words", "chunks"), find("transcribe", r"(\d+) words in (\d+) chunks")))
    out.update(zip(("texts",), find("embed_texts", r"(\d+) texts")))
    out.update(zip(("sightings",), find("latest", r"(\d+) sightings")))
    out.update(zip(("deleted",), find("finish", r"(\d+) dropped frame files")))
    out.update(zip(("audio",), find("split", r"audio ([\d.]+) s")))
    out.update(zip(("javaMB", "nativeMB"), find("dedup", r"java (\d+) MB, native (\d+) MB")))
    peak = [re.search(rf"{name}: .*peak (\d+) MB", x) for x in lines]
    out["peakMB"] = next((int(m[1]) for m in peak if m), None)
    out["ms"] = {}
    for line in lines:
        m = re.search(rf" (\w+) {name}: .*?(\d+) ms", line)
        if m:
            out["ms"][m[1]] = int(m[2])
    return out


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    log = (HERE / "runs/tecno-lc8-2026-12-03.log").read_text(encoding="utf-8").splitlines()
    sources = {"clip10": ROOT / "android/app/src/androidTest/assets/test_clip.mp4", "speech": Path(sys.argv[1]).resolve()}
    data = decode(sources)
    for key, name, title in (("clip10", "real", "10 s clip with a tone"), ("speech", "speech0", "6.7 s clip with speech")):
        run, f = data[key], facts(log, name)
        reasons = [x["reason"] for x in run["frames"]]
        got = (len(reasons), reasons.count(None), reasons.count("still"))
        want = (f["frames"], f["kept"], f["still"])
        print(f"{key}: laptop frames/kept/still {got}, phone log {want}")
        if got != want:
            sys.exit("the laptop does not reproduce the phone's counts; nothing written")
        kept = [x["hash"] for x in run["frames"] if x["reason"] is None]
        run["hashDistances"] = [sum(a != b for a, b in zip(kept[0], h)) for h in kept[1:]]
        if sum(dist <= 6 for dist in run["hashDistances"]) != f["kept"] - f["unique"]:
            sys.exit(f"{key}: recomputed hash distances {run['hashDistances']} do not explain the phone's dedup; nothing written")
        run.update(facts=f, title=title)
    data["speech"]["transcript"] = next(x.split(": ", 1)[1] for x in log if x.startswith("transcript speech0:"))
    hits = (re.search(r'search \S+ "(.+?)" \((\d+) ms\): ([\d.]+) s ([\d.]+)', x) for x in log)
    data["clip10"]["searches"] = [{"query": m[1], "ms": int(m[2]), "second": float(m[3]), "score": m[4]} for m in hits if m]
    (HERE / "animation-data.js").write_text("// made by animation_data.py\nconst RUNS = " + json.dumps(data, separators=(",", ":")) + ";\n", encoding="utf-8")
    print(f"wrote animation-data.js, {(HERE / 'animation-data.js').stat().st_size // 1024} KB")


if __name__ == "__main__":
    main()
