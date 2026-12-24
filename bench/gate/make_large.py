#!/usr/bin/env python3
"""Synthesize benchmark PDFs (stdlib + pillow + numpy): small (5 pages text), medium (100 pages text+vector), large (scan-like, >50 MB of JPEG pages).
Usage: make_large.py <out_dir>"""
import sys, io, os, random, math
import numpy as np
from PIL import Image
sys.path.insert(0, os.path.join(os.path.dirname(__file__), "..", "..", "scripts"))
out = sys.argv[1]; os.makedirs(out, exist_ok=True)

def build(objs):
    b = bytearray(b"%PDF-1.4\n%\xe2\xe3\xcf\xd3\n"); offs = []
    for i, o in enumerate(objs, 1):
        offs.append(len(b)); b += f"{i} 0 obj\n".encode() + (o if isinstance(o, bytes) else o.encode()) + b"\nendobj\n"
    x = len(b); b += f"xref\n0 {len(objs)+1}\n0000000000 65535 f \n".encode()
    for o in offs: b += f"{o:010d} 00000 n \n".encode()
    b += f"trailer\n<< /Size {len(objs)+1} /Root 1 0 R >>\nstartxref\n{x}\n%%EOF\n".encode(); return bytes(b)

def text_doc(n, seed):
    rnd = random.Random(seed); words = "alpha beta gamma delta epsilon zeta eta theta iota kappa lambda mu nu xi omicron pi rho sigma tau".split()
    objs = ["<< /Type /Catalog /Pages 2 0 R >>", "<< /Type /Pages /Count %d /Kids [%s] >>" % (n, " ".join(f"{4+i} 0 R" for i in range(n))), "<< /Type /Font /Subtype /Type1 /BaseFont /Times-Roman >>"]
    for i in range(n): objs.append(f"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 3 0 R >> >> /Contents {4+n+i} 0 R >>")
    for i in range(n):
        c = ["BT /F1 10 Tf 12 TL 40 760 Td"] + ["(%s) Tj T*" % " ".join(rnd.choice(words) for _ in range(14)) for _ in range(58)] + ["ET"]
        for k in range(150): c.append(f"{rnd.random():.2f} {rnd.random():.2f} {rnd.random():.2f} rg {320+250*math.cos(k/24)*(k/150):.1f} {400+250*math.sin(k/24)*(k/150):.1f} {20+k%20} {10+k%12} re f")
        body = "\n".join(c).encode(); objs.append(b"<< /Length %d >>\nstream\n" % len(body) + body + b"\nendstream")
    return build(objs)

def scan_doc(n, seed):
    rng = np.random.default_rng(seed); objs = ["<< /Type /Catalog /Pages 2 0 R >>", "<< /Type /Pages /Count %d /Kids [%s] >>" % (n, " ".join(f"{3+i} 0 R" for i in range(n)))]
    for i in range(n): objs.append(f"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /XObject << /Im0 {3+n+2*i} 0 R >> >> /Contents {4+n+2*i} 0 R >>")
    # one noisy base image per page (noise keeps JPEG large, like a scan)
    for i in range(n):
        a = (rng.integers(0, 256, (1100, 850), dtype=np.uint8) // 2 + 100).astype(np.uint8)
        buf = io.BytesIO(); Image.fromarray(a, "L").save(buf, "JPEG", quality=85); j = buf.getvalue()
        objs.append(b"<< /Type /XObject /Subtype /Image /Width 850 /Height 1100 /ColorSpace /DeviceGray /BitsPerComponent 8 /Filter /DCTDecode /Length %d >>\nstream\n" % len(j) + j + b"\nendstream")
        body = b"q 612 0 0 792 0 0 cm /Im0 Do Q"; objs.append(b"<< /Length %d >>\nstream\n" % len(body) + body + b"\nendstream")
    return build(objs)

open(os.path.join(out, "small-5p.pdf"), "wb").write(text_doc(5, 1))
open(os.path.join(out, "medium-100p.pdf"), "wb").write(text_doc(100, 2))
open(os.path.join(out, "large-scan.pdf"), "wb").write(scan_doc(140, 3))
for f in sorted(os.listdir(out)): print(f, os.path.getsize(os.path.join(out, f)))
