#!/usr/bin/env python3
"""Build the project knowledge graph from the source tree plus curated.py.

    python3 docs/knowledge-graph/build.py              build graph.json and index.html (fails if curated.py is wrong)
    python3 docs/knowledge-graph/build.py --check      verify only, write nothing
    python3 docs/knowledge-graph/build.py --reviewed   also record today's file contents as matching the descriptions

Extracted from source: files, functions with line numbers and doc comments, SQL table reads and writes per function,
references between files, tests that mention a file, whether a file is reached from the app's entry points.
Hand-written (curated.py): purposes, what passes along each edge, and the simulation steps. Standard library only.
"""
import ast
import hashlib
import json
import re
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.path.insert(0, str(HERE))
sys.dont_write_bytecode = True
import curated as C  # noqa: E402

MAIN = "android/app/src/main"
APP = f"{MAIN}/java/com/eykon/memory"
ENTRY = ("MainActivity", "MemoryApp")


def tracked(*patterns):
    """Tracked and new (not ignored) files, so a file just added already shows up."""
    out = subprocess.run(["git", "ls-files", "--cached", "--others", "--exclude-standard", *patterns],
                         cwd=ROOT, capture_output=True, text=True, check=True).stdout
    return sorted(p for p in set(out.splitlines()) if (ROOT / p).is_file())


def digest(text):
    return hashlib.sha256(text.encode()).hexdigest()[:12]


def blank(text, strings):
    """Comments (and string contents when [strings]) replaced by spaces, keeping line numbers."""
    pattern = re.compile(r'"""[\s\S]*?"""|"(?:\\.|[^"\\\n])*"|\'(?:\\.|[^\'\\\n])\'|/\*[\s\S]*?\*/|//[^\n]*')

    def repl(m):
        s = m.group(0)
        if s[0] in "\"'" and not strings:
            return s
        return re.sub(r"[^\n]", " ", s)
    return pattern.sub(repl, text)


def first_sentence(comment):
    text = re.sub(r"^\s*/?\*+/?", " ", comment, flags=re.M).replace("*/", " ")
    text = re.sub(r"\[(\w[\w.]*)\]", r"\1", " ".join(text.split()))
    m = re.match(r"(.+?[.!?])(\s|$)", text)
    return (m.group(1) if m else text)[:240]


FUN = re.compile(r"^[ \t]*(?:@[\w.()\"=, ]+[ \t]+)*(?:(?:private|internal|public|protected|override|suspend|inline|external|operator)[ \t]+)*"
                 r"fun[ \t]+(?:<[^>\n]+>[ \t]+)?(?:[\w<>?]+\.)?(\w+)", re.M)


def kotlin_functions(text):
    code = blank(text, strings=True)
    lines = text.splitlines()
    found = []
    for m in FUN.finditer(code):
        line = code.count("\n", 0, m.start(1)) + 1
        i = line - 2
        while i >= 0 and (lines[i].strip().startswith("@") or not lines[i].strip()):
            i -= 1
        doc = ""
        if i >= 0 and lines[i].strip().endswith("*/"):
            j = i
            while j >= 0 and "/*" not in lines[j]:
                j -= 1
            doc = first_sentence("\n".join(lines[j:i + 1]))
        found.append({"name": m.group(1), "line": line, "doc": doc, "private": "private " in m.group(0)})
    return found


def c_functions(text):
    return [{"name": m.group(1), "line": text.count("\n", 0, m.start(1)) + 1, "doc": "", "private": "static" in m.group(0)}
            for m in re.finditer(r"^(?:static[ \t]+inline[ \t]+\w+|JNIEXPORT[ \t]+\w+[ \t]+JNICALL)[ \t]+(\w+)\(", text, re.M)]


def owner(functions, line):
    """The nearest function that starts at or above [line] ('' for file level)."""
    best = ""
    for f in functions:
        if f["line"] <= line:
            best = f["name"]
    return best


def table_access(text, functions, tables):
    code = blank(text, strings=False)
    names = "|".join(sorted(tables, key=len, reverse=True))
    rules = [
        ("write", rf"\b(?:INSERT(?:\s+OR\s+\w+)?\s+INTO|DELETE\s+FROM|UPDATE)\s+({names})\b"),
        ("read", rf"(?<!DELETE )\b(?:FROM|JOIN)\s+({names})\b"),
        ("write", rf"\.delete\(\s*\"({names})\""),
        ("write", rf"VideoVectors\.put\(\s*\w+\s*,\s*\"({names})\""),
        ("read", rf"VideoVectors\.scores\(\s*\w+\s*,\s*\"({names})\""),
    ]
    seen = {}
    for kind, rule in rules:
        for m in re.finditer(rule, code):
            line = code.count("\n", 0, m.start()) + 1
            note = code.rfind("@Query", 0, m.start())
            if note >= 0 and not re.search(r"\bfun\b", code[note:m.start()]):
                fn = next((f["name"] for f in functions if f["line"] >= line), "")
            else:
                fn = owner(functions, line)
            seen.setdefault((kind, m.group(1), fn), line)
    return [{"kind": k, "table": t, "fn": fn, "line": line} for (k, t, fn), line in sorted(seen.items(), key=lambda x: x[1])]


def declarations(code):
    """Top-level, non-private names a Kotlin file offers to other files."""
    out = set()
    for m in re.finditer(r"^((?:@\w+(?:\([^)\n]*\))?\s+)*(?:[a-z]+\s+)*?)(?:class|object|interface|typealias|fun|val|var)\s+(?:<[^>\n]+>\s+)?(?:[\w<>?]+\.)?(\w+)", code, re.M):
        if "private" not in m.group(1):
            out.add(m.group(2))
    return out


def app_files():
    nodes, raw = {}, {}
    paths = [p for p in tracked(f"{APP}/*.kt") ]
    for p in paths:
        nid = p[len(APP) + 1:-3]
        text = (ROOT / p).read_text(encoding="utf-8")
        raw[nid] = text
        head = re.search(r"^/\*\*[\s\S]*?\*/", text, re.M)
        nodes[nid] = {"id": nid, "type": "source", "name": Path(p).name, "path": p, "lines": text.count("\n") + 1,
                      "functions": kotlin_functions(text), "doc": first_sentence(head.group(0)) if head else "", "hash": digest(text)}
    c = f"{MAIN}/cpp/eykonvec.c"
    text = (ROOT / c).read_text(encoding="utf-8")
    nodes["native/eykonvec"] = {"id": "native/eykonvec", "type": "source", "name": "eykonvec.c", "path": c, "lines": text.count("\n") + 1,
                                "functions": c_functions(text), "doc": first_sentence(text.split("*/")[0]), "hash": digest(text)}
    return nodes, raw


def references(raw):
    """(user, used, [member names]) for every file that names something another file declares and can see it."""
    info = {}
    for nid, text in raw.items():
        code = blank(text, strings=True)
        pkg = re.search(r"^package\s+([\w.]+)", text, re.M).group(1)
        imports = set(re.findall(r"^import\s+([\w.]+(?:\.\*)?)", text, re.M))
        body = re.sub(r"^(?:import|package)\s.*$", "", code, flags=re.M)
        info[nid] = (pkg, imports, body, declarations(code))
    out = []
    for user, (pkg, imports, body, _) in info.items():
        for used, (upkg, _, _, decls) in info.items():
            if user == used:
                continue
            members, hit = set(), []
            for name in decls:
                visible = pkg == upkg or f"{upkg}.{name}" in imports or f"{upkg}.*" in imports or f"{upkg}.{name}" in body
                if visible and re.search(rf"(?<![\w.]){name}\b|{re.escape(upkg)}\.{name}\b", body):
                    hit.append(name)
                    members.update(f"{name}.{m}" for m in re.findall(rf"\b{name}\??\.(\w+)", body))
            if hit:
                out.append((user, used, sorted(members) or sorted(hit)))
    return out


def tests_for(nodes):
    tests = {p: blank((ROOT / p).read_text(encoding="utf-8"), strings=True)
             for p in tracked("android/app/src/test/*.kt", "android/app/src/androidTest/*.kt")}
    for nid, node in nodes.items():
        stem = Path(node["name"]).stem
        node["tests"] = [p for p, code in tests.items() if re.search(rf"\b{stem}\b", code)]


def lab_files():
    nodes, edges = {}, []
    paths = tracked("src/*.py")
    modules = {p[:-3].replace("/", "."): p for p in paths}
    for p in paths:
        text = (ROOT / p).read_text(encoding="utf-8")
        tree = ast.parse(text.lstrip("\ufeff"))
        doc = ast.get_docstring(tree) or ""
        funs = [{"name": n.name, "line": n.lineno, "doc": first_sentence(ast.get_docstring(n) or ""), "private": n.name.startswith("_")}
                for n in ast.walk(tree) if isinstance(n, (ast.FunctionDef, ast.AsyncFunctionDef))]
        named = sorted(set(re.findall(r"[\"']((?:docs/results|data|models|android/app/src)/[\w./{}-]*)[\"']", text)))
        parts = p.split("/")
        group = "/".join(parts[:2]) if len(parts) > 2 else "src"
        nodes[p] = {"id": p, "type": "lab", "lane": group, "name": parts[-1], "path": p, "lines": text.count("\n") + 1,
                    "functions": sorted(funs, key=lambda f: f["line"]), "purpose": " ".join(doc.split("\n\n")[0].split())[:400], "paths": named, "hash": digest(text)}
        here = p[:-3].replace("/", ".")
        for n in ast.walk(tree):
            targets = []
            if isinstance(n, ast.ImportFrom):
                base = n.module or ""
                targets = [(f"{base}.{a.name}", a.name) for a in n.names] + [(base, ", ".join(a.name for a in n.names))]
            elif isinstance(n, ast.Import):
                targets = [(a.name, a.name) for a in n.names]
            for mod, what in targets:
                # benchmarks import their neighbours by bare name after putting their folder on sys.path
                full = mod if mod in modules else f"{here.rsplit('.', 1)[0]}.{mod}"
                if full in modules and modules[full] != p:
                    edges.append({"from": modules[full], "to": p, "what": f"imports {what}", "kind": "import"})
                    break
    unique = {(e["from"], e["to"]): e for e in edges}
    return nodes, list(unique.values())


def log_runs():
    runs, current = {}, None
    for line in (HERE / C.LOG_FILE).read_text(encoding="utf-8").splitlines():
        if line.startswith("## run:"):
            current = list(C.RUNS)[len(runs)]
            runs[current] = []
        elif current:
            runs[current].append(line)
    return runs


def build():
    errors = []
    nodes, raw = app_files()
    for nid in sorted(set(nodes) - set(C.FILES)):
        errors.append(f"new file without a description in curated.FILES: {nid}")
    for nid in sorted(set(C.FILES) - set(nodes)):
        errors.append(f"curated.FILES describes a file that is gone: {nid}")
    for nid, node in nodes.items():
        node["lane"], node["purpose"] = C.FILES.get(nid, ("unwired", node["doc"]))
    tests_for(nodes)

    schema = (ROOT / APP / "video/VideoSchema.kt").read_text(encoding="utf-8")
    tables = set(re.findall(r"CREATE (?:VIRTUAL )?TABLE IF NOT EXISTS (\w+)", schema)) | {"memories", "memories_fts"}
    for t in sorted(tables):
        if f"table:{t}" not in C.DATA:
            errors.append(f"table without a node in curated.DATA: {t}")
    for nid, (lane, purpose) in C.DATA.items():
        if nid.startswith("table:") and nid[6:] not in tables:
            errors.append(f"curated.DATA names a table the schema does not have: {nid}")
        kind = nid.split(":")[0]
        nodes[nid] = {"id": nid, "type": kind, "lane": lane, "name": C.NAMES.get(nid, nid.split(":", 1)[1]), "purpose": purpose, "functions": [], "tests": []}
        if kind == "asset":
            hits = list((ROOT / MAIN / "assets").glob(nid.split(":")[1] + ".*"))
            if not hits:
                errors.append(f"asset not found: {nid}")
            else:
                nodes[nid]["name"] = hits[0].name
                nodes[nid]["path"] = str(hits[0].relative_to(ROOT))
    nodes["table:video_texts_fts"].setdefault("tables", [])

    edges = []
    for a, b, what in C.FLOWS:
        for x in (a, b):
            if x not in nodes:
                errors.append(f"curated.FLOWS names an unknown node: {x}")
        edges.append({"from": a, "to": b, "what": what, "kind": "data"})
    covered = {(e["from"], e["to"]) for e in edges}
    for nid, text in raw.items():
        access = table_access(text, nodes[nid]["functions"], tables)
        nodes[nid]["tables"] = access
        if nid == "video/VideoSchema":
            continue
        for a in access:
            pair = (nid, f"table:{a['table']}") if a["kind"] == "write" else (f"table:{a['table']}", nid)
            if pair not in covered:
                covered.add(pair)
                where = f" in {a['fn']}()" if a["fn"] else ""
                edges.append({"from": pair[0], "to": pair[1], "what": f"SQL {a['kind']}{where}", "kind": "sql"})

    refs = references(raw)
    for user, used, members in refs:
        edges.append({"from": user, "to": used, "what": "uses " + ", ".join(members[:8]) + (" …" if len(members) > 8 else ""), "kind": "code"})
    reached, queue = set(ENTRY), list(ENTRY)
    while queue:
        n = queue.pop()
        for user, used, _ in refs:
            if user == n and used not in reached:
                reached.add(used)
                queue.append(used)
    for nid in raw:
        nodes[nid]["reached"] = nid in reached
        if nid not in reached and nodes[nid]["lane"] != "unwired":
            errors.append(f"{nid} is not reached from {ENTRY} but is not in the 'unwired' lane")
        if nid in reached and nodes[nid]["lane"] == "unwired":
            # the unwired classes may be named by other code (a field type, a test hook); say so instead of failing
            nodes[nid]["note"] = "Named in code reachable from the app, but never created or shown there."

    runs = log_runs()
    for sc in C.SCENARIOS:
        for i, s in enumerate(sc["steps"], 1):
            at = f"scenario {sc['id']} step {i} ({s['title']})"
            if s["node"] not in nodes:
                errors.append(f"{at}: unknown node {s['node']}")
                continue
            have = {f["name"] for f in nodes[s["node"]]["functions"]}
            for fn in s["fns"]:
                if fn not in have:
                    errors.append(f"{at}: {s['node']} has no function {fn}")
            for other, _ in s["take"] + s["give"]:
                if other not in nodes:
                    errors.append(f"{at}: unknown node {other}")
            for key, needle in list(s["log"].items()):
                if key not in sc["runs"]:
                    continue
                hit = [line for line in runs.get(key, []) if needle in line]
                if not hit:
                    errors.append(f"{at}: no line in run {key} contains {needle!r}")
                else:
                    s["log"][key] = hit[0]

    lab, lab_edges = lab_files()
    reviewed_file = HERE / "reviewed.json"
    hashes = {n["id"]: n["hash"] for n in nodes.values() if "hash" in n}
    if "--reviewed" in sys.argv:
        reviewed_file.write_text(json.dumps(hashes, indent=1, sort_keys=True) + "\n", encoding="utf-8")
    reviewed = json.loads(reviewed_file.read_text(encoding="utf-8")) if reviewed_file.exists() else {}
    stale = sorted(k for k, h in hashes.items() if reviewed.get(k) != h)
    for k in stale:
        nodes[k]["stale"] = True

    if errors:
        print("\n".join(errors))
        sys.exit(f"{len(errors)} problem(s): fix curated.py")

    commit = subprocess.run(["git", "log", "-1", "--format=%h %ad", "--date=short"], cwd=ROOT, capture_output=True, text=True).stdout.strip()
    graph = {"commit": commit, "lanes": C.LANES, "nodes": list(nodes.values()), "edges": edges,
             "lab": {"nodes": list(lab.values()), "edges": lab_edges}, "scenarios": C.SCENARIOS, "runs": C.RUNS, "log_file": C.LOG_FILE}
    fns = sum(len(n["functions"]) for n in nodes.values())
    print(f"app: {len(raw) + 1} source files, {fns} functions, {len(C.DATA)} data nodes, {len(edges)} edges "
          f"({sum(e['kind'] == 'data' for e in edges)} described, {sum(e['kind'] == 'sql' for e in edges)} SQL, {sum(e['kind'] == 'code' for e in edges)} code)")
    print(f"lab: {len(lab)} Python files, {len(lab_edges)} imports; scenarios: " + ", ".join(f"{s['id']} {len(s['steps'])} steps" for s in C.SCENARIOS))
    if stale:
        print(f"{len(stale)} file(s) changed since their description was checked: {', '.join(stale)}")
    if "--check" in sys.argv:
        return
    (HERE / "graph.json").write_text(json.dumps(graph, indent=1, ensure_ascii=False) + "\n", encoding="utf-8")
    page = (HERE / "template.html").read_text(encoding="utf-8")
    data = json.dumps(graph, ensure_ascii=False, separators=(",", ":")).replace("</", "<\\/")
    (HERE / "index.html").write_text(page.replace("/*GRAPH*/null", data), encoding="utf-8")
    print(f"wrote {HERE.relative_to(ROOT)}/index.html and graph.json")


if __name__ == "__main__":
    build()
