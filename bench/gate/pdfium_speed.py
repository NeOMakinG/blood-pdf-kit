# Appends PDFium (pypdfium2) proxy rows to speed.json, same method (fresh process, /usr/bin/time -l, interleaving not needed: run after the main run on an idle machine)
import json, subprocess, re, sys, time, os
G = os.getcwd(); out = sys.argv[1]; rounds = int(sys.argv[2])
R = json.load(open(out)); py = os.path.join(os.environ.get("GATE_TOOLS", os.path.expanduser("~/gate-tools")), "venv/bin/python")
files = {"small-5p": "large/small-5p.pdf", "medium-100p": "large/medium-100p.pdf", "large-scan": "large/large-scan.pdf"}
for r in range(rounds):
    for fn, p in files.items():
        for op, args in (("extract", [p, "work/p.pdf"]), ("merge", ["work/p.pdf", p, p])):
            t0 = time.time(); x = subprocess.run(["/usr/bin/time", "-l", py, "pdfium_cli.py", op] + args, capture_output=True, text=True)
            m = re.search(r"(\d+)\s+maximum resident set size", x.stderr)
            o = x.stdout.strip(); R.append({"round": r, "file": fn, "op": op, "tool": "pdfium(py)", "out": o[:100], "wall_ms": round((time.time()-t0)*1000, 1), "ms": float(o.split()[1]) if o.startswith("ok") else None, "rss_mb": int(m.group(1))/1e6 if m else None})
json.dump(R, open(out, "w"), indent=0)
