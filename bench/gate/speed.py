#!/usr/bin/env python3
"""Speed + peak memory gate (run on the Mac mini, arm64 native). Interleaved rounds; each run is a fresh process measured with /usr/bin/time -l.
Usage: GATE_TOOLS=<dir with tools/node-*, tools/hermes, venv> speed.py <gate_dir> <out.json> [rounds=5]
Memory is the process max RSS. Hermes runs embed the input as base64 in the script, so a baseline run (decode only) is recorded and subtracted in the summary."""
import sys, os, json, subprocess, re, base64, statistics as st, time
G, outj = sys.argv[1], sys.argv[2]; rounds = int(sys.argv[3]) if len(sys.argv) > 3 else 5
env = dict(os.environ, PATH=os.path.join(os.environ.get("GATE_TOOLS", os.path.expanduser("~/gate-tools")), "tools/node-v22.12.0-darwin-arm64/bin") + ":" + os.environ["PATH"])
HERMES = os.path.join(os.environ.get("GATE_TOOLS", os.path.expanduser("~/gate-tools")), "tools/hermes/hermes")
files = {"small-5p": "large/small-5p.pdf", "medium-100p": "large/medium-100p.pdf", "large-scan": "large/large-scan.pdf"}
def timed(cmd, timeout=900):
    t0 = time.time()
    r = subprocess.run(["/usr/bin/time", "-l"] + cmd, capture_output=True, text=True, timeout=timeout, cwd=G, env=env)
    wall = (time.time() - t0) * 1000
    m = re.search(r"(\d+)\s+maximum resident set size", r.stderr); rss = int(m.group(1)) / 1e6 if m else None
    return r.stdout.strip(), wall, rss
def hermes_script(lib, op, paths, tag):
    out = os.path.join(G, "work", f"h-{lib}-{op}-{tag}.js")
    b64 = [base64.b64encode(open(os.path.join(G, p), "rb").read()).decode() for p in paths]
    pre = "globalThis.__PDF_B64=[" + ",".join('"%s"' % b for b in b64) + f'];globalThis.__OP="{op}";globalThis.__REPS=1;\n'
    bundle = open(os.path.join(G, f"h-{lib}.js")).read()
    open(out, "w").write(pre + bundle); return out
def cases():
    for fn, p in files.items():
        yield fn, "extract", [p]
        yield fn, "merge", [p, p]
results = []
scripts = {}
for fn, op, paths in cases():
    for lib in ("pdflib", "cantoo"):
        scripts[(lib, fn, op)] = hermes_script(lib, op, paths, fn)
    # baseline: decode only (op=none)
base = {}
for fn, p in files.items():
    s = os.path.join(G, "work", f"h-base-{fn}.js")
    b = base64.b64encode(open(os.path.join(G, p), "rb").read()).decode()
    open(s, "w").write('globalThis.__PDF_B64=["%s"];' % b + open(os.path.join(G, "h-pdflib.js")).read().replace("main().catch", "(globalThis.__NOOP=1,Promise.resolve()).then(()=>{print('ok {\"times\":[0]}');}) //"))
    base[fn] = s
for r in range(rounds):
    for fn, op, paths in cases():
        spec = "1-%d" % 1
        row = lambda tool, out, wall, rss, ms=None: results.append({"round": r, "file": fn, "op": op, "tool": tool, "out": out[:100], "wall_ms": round(wall, 1), "ms": ms, "rss_mb": rss})
        # Blood core
        if op == "extract":
            n = {"small-5p": 5, "medium-100p": 100, "large-scan": 140}[fn]; k = max(1, (n + 1) // 2)
            o, w, rs = timed(["bin/blood_cli", "extract", paths[0], f"1-{k}", "work/b.pdf", "1"]); row("blood", o, w, rs, float(o.split()[1]) if o.startswith("ok") else None)
            o, w, rs = timed(["bin/pdfkit_cli", "extract", paths[0], "work/k.pdf"]); row("pdfkit", o, w, rs, float(o.split()[1]) if o.startswith("ok") else None)
            o, w, rs = timed(["node", "pdflib_cli.mjs", "pdf-lib", "extract", paths[0], f"1-{k}", "work/n.pdf"]); row("pdf-lib/node", o, w, rs, float(o.split()[1]) if o.startswith("ok") else None)
        else:
            o, w, rs = timed(["bin/blood_cli", "merge", "work/b.pdf", "1"] + paths); row("blood", o, w, rs, float(o.split()[1]) if o.startswith("ok") else None)
            o, w, rs = timed(["bin/pdfkit_cli", "merge", "work/k.pdf"] + paths); row("pdfkit", o, w, rs, float(o.split()[1]) if o.startswith("ok") else None)
            o, w, rs = timed(["node", "pdflib_cli.mjs", "pdf-lib", "merge", "work/n.pdf"] + paths); row("pdf-lib/node", o, w, rs, float(o.split()[1]) if o.startswith("ok") else None)
        for lib in ("pdflib", "cantoo"):
            try:
                o, w, rs = timed([HERMES, "-O", "-Xes6-class", scripts[(lib, fn, op)]]); ms = json.loads(o[3:])["times"][0] if o.startswith("ok") else None
            except Exception as e: o, w, rs, ms = "err " + str(e)[:80], 0, None, None
            row(f"{lib}/hermes", o, w, rs, ms)
    for fn in files:
        try:
            o, w, rs = timed([HERMES, "-O", base[fn]]); results.append({"round": r, "file": fn, "op": "baseline", "tool": "hermes-decode-only", "out": o[:40], "wall_ms": round(w, 1), "rss_mb": rs})
        except Exception as e: pass
    json.dump(results, open(outj, "w"), indent=0)
    print("round", r, "done", flush=True)
