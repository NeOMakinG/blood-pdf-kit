#!/usr/bin/env python3
"""Text gate: Blood raw text vs PDFium (pypdfium2) and poppler pdftotext on the corpus.
Metric: word-level recall of the reference's words in the tool's text (multiset), per file. Files are grouped by script of the reference text.
Usage: text_gate.py <corpus_dir> <bin_dir> <out.json>"""
import sys, os, json, subprocess, re, collections, unicodedata, warnings
import pypdfium2 as pdfium
warnings.filterwarnings("ignore")
corpus, binp, outj = sys.argv[1:4]
man = json.load(open(os.path.join(corpus, "manifest.json")))["files"]
tok = lambda s: re.findall(r"\w+", s.lower())
def script(s):
    cj = sum(1 for c in s if "぀" <= c <= "ヿ" or "一" <= c <= "鿿" or "가" <= c <= "힯")
    rtl = sum(1 for c in s if "֐" <= c <= "ࣿ")
    nonascii = sum(1 for c in s if ord(c) > 0x24f and unicodedata.category(c).startswith("L"))
    lig = sum(1 for c in s if c in "ﬀﬁﬂﬃﬄ")
    return "cjk" if cj > 20 else "rtl" if rtl > 20 else "other-nonlatin" if nonascii > 20 else "latin"
res = []
for m in man:
    if m["encrypted"] or m.get("open_error"): continue
    p = os.path.join(corpus, m["name"])
    try:
        d = pdfium.PdfDocument(p); ref = "\n".join(d[i].get_textpage().get_text_range() for i in range(len(d)))
    except Exception: continue
    pt = subprocess.run(["pdftotext", "-q", "-enc", "UTF-8", p, "-"], capture_output=True, text=True).stdout
    r = subprocess.run([f"{binp}/blood_cli", "text", p, "/tmp/bt.txt"], capture_output=True, text=True)
    ok = r.stdout.startswith("ok"); bt = open("/tmp/bt.txt", "rb").read().decode("latin-1") if ok else ""
    rt = collections.Counter(tok(ref))
    if sum(rt.values()) < 5: res.append({"file": m["name"], "kind": "no-ref-text", "blood_ok": ok}); continue
    def recall(txt):
        c = collections.Counter(tok(txt)); return sum(min(v, c[k]) for k, v in rt.items()) / sum(rt.values())
    res.append({"file": m["name"], "kind": script(ref), "words": sum(rt.values()), "blood_ok": ok, "blood_recall": round(recall(bt), 3) if ok else 0.0, "pdftotext_recall": round(recall(pt), 3)})
json.dump(res, open(outj, "w"), indent=0)
by = collections.defaultdict(list)
for r in res: by[r["kind"]].append(r)
print("kind | files | blood errors | blood median recall | blood >=90% | pdftotext median recall (vs pdfium)")
import statistics as st
for k, v in by.items():
    if k == "no-ref-text": print(k, len(v), "n/a"); continue
    br = [x["blood_recall"] for x in v]; pr = [x["pdftotext_recall"] for x in v]
    print(f"{k} | {len(v)} | {sum(not x['blood_ok'] for x in v)} | {st.median(br):.2f} | {sum(b>=0.9 for b in br)} ({100*sum(b>=0.9 for b in br)/len(v):.0f}%) | {st.median(pr):.2f}")
