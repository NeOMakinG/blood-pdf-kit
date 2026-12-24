#!/usr/bin/env python3
"""Select a deterministic corpus from a pdf.js test/pdfs checkout and write manifest.json (features per file).
Files are NOT committed (per-file licences vary); the manifest records source path, sha256, size and features.
Usage: corpus.py <pdfjs_test_pdfs_dir> <out_dir> [count=260]"""
import sys, os, json, hashlib, shutil, re
import pikepdf

src, out = sys.argv[1], sys.argv[2]
count = int(sys.argv[3]) if len(sys.argv) > 3 else 260
os.makedirs(out, exist_ok=True)
names = sorted(f for f in os.listdir(src) if f.lower().endswith(".pdf") and os.path.getsize(os.path.join(src, f)) < 8_000_000 and os.path.getsize(os.path.join(src, f)) > 200)
names.sort(key=lambda n: hashlib.sha256(n.encode()).hexdigest())  # deterministic shuffle
man = []
for n in names:
    if len(man) >= count: break
    p = os.path.join(src, n)
    data = open(p, "rb").read()
    feat = {"xref_stream": False, "objstm": False, "incremental": data.count(b"%%EOF") > 1, "encrypted": False,
            "forms": False, "outline": False, "links": False, "damaged": False, "cjk_name": bool(re.search(r"(?i)chinese|japan|korean|cjk|arabic|hebrew|thai|bidi|rtl|vertical", n)), "pages": None}
    feat["xref_stream"] = b"/Type/XRef" in data or b"/Type /XRef" in data
    feat["objstm"] = b"/ObjStm" in data
    try:
        with pikepdf.open(p, suppress_warnings=True) as pdf:
            feat["pages"] = len(pdf.pages)
            feat["encrypted"] = pdf.is_encrypted
            feat["forms"] = "/AcroForm" in pdf.Root
            feat["outline"] = "/Outlines" in pdf.Root
            feat["links"] = any("/Annots" in pg and any(a.get("/Subtype") == "/Link" for a in pg.Annots) for pg in list(pdf.pages)[:20])
            probs = pdf.check()
            feat["damaged"] = len(probs) > 0
    except pikepdf.PasswordError:
        feat["encrypted"] = True
    except Exception as e:
        feat["damaged"] = True; feat["open_error"] = type(e).__name__
    shutil.copy(p, os.path.join(out, n))
    man.append({"name": n, "bytes": len(data), "sha256": hashlib.sha256(data).hexdigest(), **feat})
json.dump({"source": "mozilla/pdf.js test/pdfs (Apache-2.0 repository; per-file provenance varies, files not redistributed here)", "files": man}, open(os.path.join(out, "manifest.json"), "w"), indent=1)
def c(k): return sum(1 for m in man if m[k])
print(len(man), "files;", {k: c(k) for k in ["xref_stream", "objstm", "incremental", "encrypted", "forms", "outline", "links", "damaged", "cjk_name"]})
