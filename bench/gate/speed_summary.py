#!/usr/bin/env python3
import json, sys, statistics as st, collections
R = json.load(open(sys.argv[1]))
g = collections.defaultdict(list)
for r in R: g[(r["file"], r["op"], r["tool"])].append(r)
base = {r["file"]: st.median([x["rss_mb"] for x in R if x["file"] == r["file"] and x["op"] == "baseline"]) for r in R if r["op"] == "baseline"}
tools = ["blood", "pdfkit", "pdfium(py)", "pdf-lib/node", "pdflib/hermes", "cantoo/hermes"]
def f(v): return f"{st.median(v):.1f} [{min(v):.1f}-{max(v):.1f}]" if v else "n/a"
for fn in ("small-5p", "medium-100p", "large-scan"):
    for op in ("extract", "merge"):
        print(f"\n### {fn} / {op}   (inner time ms median [min-max]; whole-process wall ms; peak RSS MB)")
        for t in tools:
            rs = g.get((fn, op, t), [])
            ok = [r for r in rs if r["out"].startswith("ok")]
            print(f"{t:14s} ok {len(ok)}/{len(rs)}  inner {f([r['ms'] for r in ok if r.get('ms') is not None])}  wall {f([r['wall_ms'] for r in ok])}  rss {f([r['rss_mb'] for r in ok if r['rss_mb']])}")
print("\nHermes decode-only baseline RSS (embedding the input as base64 costs this much before any PDF work):", {k: round(v) for k, v in base.items()})
