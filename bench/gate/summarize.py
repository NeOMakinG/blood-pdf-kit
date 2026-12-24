#!/usr/bin/env python3
import json, sys, collections
R = json.load(open(sys.argv[1]))
tools = sorted({r["tool"] for r in R}, key=lambda t: ["blood","pdf-lib","cantoo","pdfium","pdfkit"].index(t) if t in ["blood","pdf-lib","cantoo","pdfium","pdfkit"] else 9)
print("inputs:", collections.Counter(r["input"] for r in R if r["tool"] == tools[0]))
for op in ("extract", "merge"):
    print(f"\n## {op}  (processable inputs only)")
    print("tool | produced output | opens in qpdf | qpdf-clean | pages correct | renders match | ALL OK | n")
    for t in tools:
        rs = [r[op] for r in R if r["tool"] == t and r["input"] == "ok"]
        n = len(rs); prod = sum(x["status"].startswith("ok") for x in rs)
        opn = sum(bool(x.get("opens")) for x in rs); cl = sum(bool(x.get("clean")) for x in rs)
        pg = sum(bool(x.get("pages_ok")) for x in rs); rn = sum(x.get("render_ok") is not False and bool(x.get("opens")) for x in rs)
        allok = sum(bool(x.get("opens") and x.get("clean") and x.get("pages_ok") and x.get("render_ok") is not False) for x in rs)
        print(f"{t} | {prod} | {opn} | {cl} | {pg} | {rn} | {allok} ({100*allok/n:.1f}%) | {n}")
print("\n## losses on extract (outputs that opened): files where links/widgets were dropped")
for t in tools:
    rs = [r for r in R if r["tool"] == t and r["input"] == "ok" and r["extract"].get("opens")]
    ll = sum(1 for r in rs if r["extract"]["loss"]["links"] > 0); ww = sum(1 for r in rs if r["extract"]["loss"]["widgets"] > 0)
    print(f"{t}: links lost in {ll} files, form widgets lost in {ww} files (of {len(rs)} opened)")
print("\n## top errors")
for t in tools:
    c = collections.Counter(r["extract"]["status"][:60] for r in R if r["tool"] == t and r["input"] == "ok" and not r["extract"]["status"].startswith("ok"))
    print(t, c.most_common(4))
