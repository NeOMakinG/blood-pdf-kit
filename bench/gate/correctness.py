#!/usr/bin/env python3
"""Correctness gate: run extract (first half of pages) and merge (file+file) through each tool on every corpus file,
then validate each output with qpdf's checker (pikepdf), page count, and pdfium render comparison against the source.
Usage: correctness.py <corpus_dir> <work_dir> <bin_dir> <js_dir> <out.json> [tools=blood,pdf-lib,cantoo,pdfium]"""
import sys, os, json, subprocess, math, warnings, concurrent.futures as cf
import pikepdf, pypdfium2 as pdfium, numpy as np
warnings.filterwarnings("ignore")
corpus, work, binp, jsd, outj = sys.argv[1:6]
tools = (sys.argv[6] if len(sys.argv) > 6 else "blood,pdf-lib,cantoo,pdfium").split(",")
os.makedirs(work, exist_ok=True)
man = json.load(open(os.path.join(corpus, "manifest.json")))["files"]

def run(cmd, timeout=120):
    try:
        r = subprocess.run(cmd, capture_output=True, text=True, timeout=timeout)
        line = (r.stdout.strip().splitlines() or [""])[-1]
        return line if line.startswith(("ok", "err")) else "err " + (r.stderr.strip()[-100:] or f"exit {r.returncode}")
    except subprocess.TimeoutExpired:
        return "err timeout"

def tool_extract(tool, src, spec, out):
    if tool == "blood": return run([f"{binp}/blood_cli", "extract", src, spec, out])
    if tool in ("pdf-lib", "cantoo"): return run(["node", "pdflib_cli.mjs", "pdf-lib" if tool == "pdf-lib" else "@cantoo/pdf-lib", "extract", src, spec, out], 120)
    if tool == "pdfium":
        try:
            s = pdfium.PdfDocument(src); d = pdfium.PdfDocument.new()
            d.import_pages(s, pages=list(range(int(spec.split("-")[1])))); d.save(out); return "ok"
        except Exception as e: return "err " + str(e)[:100]
def tool_merge(tool, a, b, out):
    if tool == "blood": return run([f"{binp}/blood_cli", "merge", out, "1", a, b])
    if tool in ("pdf-lib", "cantoo"): return run(["node", "pdflib_cli.mjs", "pdf-lib" if tool == "pdf-lib" else "@cantoo/pdf-lib", "merge", out, a, b], 120)
    if tool == "pdfium":
        try:
            d = pdfium.PdfDocument.new()
            for f in (a, b): s = pdfium.PdfDocument(f); d.import_pages(s)
            d.save(out); return "ok"
        except Exception as e: return "err " + str(e)[:100]

def feats(path, pages=None):
    with pikepdf.open(path, suppress_warnings=True) as p:
        pgs = list(p.pages) if pages is None else [p.pages[i] for i in pages if i < len(p.pages)]
        links = sum(1 for pg in pgs if "/Annots" in pg for a in pg.Annots if a.get("/Subtype") == "/Link")
        widgets = sum(1 for pg in pgs if "/Annots" in pg for a in pg.Annots if a.get("/Subtype") == "/Widget")
        return {"pages": len(p.pages), "links": links, "widgets": widgets, "outline": "/Outlines" in p.Root and len(p.open_outline().root) > 0}

def render(path, idx):
    d = pdfium.PdfDocument(path)
    if idx >= len(d): return None
    bm = d[idx].render(scale=0.25).to_numpy().astype(np.int16)
    return bm

def diff(a, b):
    if a is None or b is None: return None
    if a.shape != b.shape: return 999
    return float(np.abs(a - b).mean())

def validate(out, expect_pages, src_pairs):
    r = {"opens": False, "clean": False, "pages_ok": False, "render_ok": None, "loss": {}}
    try:
        with pikepdf.open(out, suppress_warnings=True) as p:
            r["opens"] = True; r["pages_ok"] = len(p.pages) == expect_pages
            probs = [x for x in p.check() if "jbig2" not in x.lower()]
            r["clean"] = len(probs) == 0
            if probs: r["problem"] = probs[0][:120]
    except Exception as e:
        r["error"] = type(e).__name__ + ":" + str(e)[:80]; return r
    try:
        ds = []
        for (oi, src, si) in src_pairs:
            ds.append(diff(render(out, oi), render(src, si)))
        ds = [d for d in ds if d is not None]
        if ds: r["render_ok"] = max(ds) < 8.0; r["render_max_diff"] = round(max(ds), 2)
    except Exception as e:
        r["render_error"] = type(e).__name__
    return r

def one(m, tool):
    name = m["name"]; src = os.path.join(corpus, name); res = {"file": name, "tool": tool}
    # processable input: opens in qpdf, not encrypted, renders page 0 in pdfium
    if m["encrypted"] or m.get("open_error"):
        res["input"] = "encrypted" if m["encrypted"] else "unopenable"; return res
    try:
        n = feats(src)["pages"]; render(src, 0)
    except Exception:
        res["input"] = "unprocessable"; return res
    res["input"] = "ok"; res["pages"] = n
    k = max(1, math.ceil(n / 2)); spec = f"1-{k}"
    o = os.path.join(work, f"{tool}-ex-{name}"); st = tool_extract(tool, src, spec, o)
    e = {"status": st[:140]}
    if st.startswith("ok"):
        e.update(validate(o, k, [(0, src, 0), (k - 1, src, k - 1)]))
        sel = list(range(k)); a, b = feats(src, sel), (feats(o) if e.get("opens") else {})
        e["loss"] = {"links": a["links"] - b.get("links", 0) if a["links"] else 0, "widgets": a["widgets"] - b.get("widgets", 0) if a["widgets"] else 0}
        os.remove(o)
    res["extract"] = e
    o2 = os.path.join(work, f"{tool}-mg-{name}"); st = tool_merge(tool, src, src, o2)
    g = {"status": st[:140]}
    if st.startswith("ok"):
        g.update(validate(o2, 2 * n, [(0, src, 0), (2 * n - 1, src, n - 1)])); os.remove(o2)
    res["merge"] = g
    return res

jobs = [(m, t) for m in man for t in tools]
results = []
def _job(a):
    try: return one(*a)
    except Exception as e: return {'file': a[0]['name'], 'tool': a[1], 'input': 'harness-error', 'error': repr(e)[:100]}

if __name__ == '__main__':
  with cf.ProcessPoolExecutor(max_workers=8) as ex:
    for r in ex.map(_job, jobs, chunksize=2): results.append(r)
  json.dump(results, open(outj, "w"), indent=0)
  print("done", len(results))
