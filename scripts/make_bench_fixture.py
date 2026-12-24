#!/usr/bin/env python3
"""Deterministic 60-page benchmark PDF: dense text + vector art per page (stdlib only)."""
import math, sys, random
def make(n=60):
    rnd = random.Random(7)
    objs = ["<< /Type /Catalog /Pages 2 0 R >>",
            "<< /Type /Pages /Count %d /Kids [%s] >>" % (n, " ".join(f"{4+i} 0 R" for i in range(n))),
            "<< /Type /Font /Subtype /Type1 /BaseFont /Times-Roman >>"]
    for i in range(n):
        objs.append(f"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 3 0 R >> >> /Contents {4+n+i} 0 R >>")
    words = "alpha beta gamma delta epsilon zeta eta theta iota kappa lambda mu nu xi omicron pi rho sigma tau".split()
    for i in range(n):
        c = ["BT /F1 10 Tf 12 TL 40 760 Td"]
        for _ in range(58):
            c.append("(%s) Tj T*" % " ".join(rnd.choice(words) for _ in range(14)))
        c.append("ET")
        for k in range(150):
            x = 320 + 250 * math.cos(k / 24) * (k / 150); y = 400 + 250 * math.sin(k / 24) * (k / 150)
            c.append(f"{rnd.random():.2f} {rnd.random():.2f} {rnd.random():.2f} rg {x:.1f} {y:.1f} {20+k%20} {10+k%12} re f")
        c.append(f"(Page {i+1} marker) Tj")
        body = "\n".join(c)
        objs.append(f"<< /Length {len(body)} >>\nstream\n{body}\nendstream")
    out = bytearray(b"%PDF-1.4\n"); offs = []
    for i, o in enumerate(objs, 1):
        offs.append(len(out)); out += f"{i} 0 obj\n{o}\nendobj\n".encode()
    x = len(out); out += f"xref\n0 {len(objs)+1}\n0000000000 65535 f \n".encode()
    for o in offs: out += f"{o:010d} 00000 n \n".encode()
    out += f"trailer\n<< /Size {len(objs)+1} /Root 1 0 R >>\nstartxref\n{x}\n%%EOF\n".encode()
    return bytes(out)
if __name__ == "__main__":
    open(sys.argv[1], "wb").write(make())
