#!/usr/bin/env python3
"""Generate deterministic PDF fixtures (stdlib only): tests/fixtures/{n}pages.pdf."""
import sys, pathlib

def make(n, text_prefix="Page"):
    objs = []
    objs.append("<< /Type /Catalog /Pages 2 0 R >>")
    kids = " ".join(f"{4 + i} 0 R" for i in range(n))
    objs.append(f"<< /Type /Pages /Count {n} /Kids [{kids}] >>")
    objs.append("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>")
    for i in range(n):
        objs.append(f"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 200 200] "
                    f"/Resources << /Font << /F1 3 0 R >> >> /Contents {4 + n + i} 0 R >>")
    for i in range(n):
        body = f"BT /F1 18 Tf 20 100 Td ({text_prefix} {i + 1} hello) Tj ET"
        objs.append(f"<< /Length {len(body)} >>\nstream\n{body}\nendstream")
    out = bytearray(b"%PDF-1.4\n")
    offs = []
    for i, o in enumerate(objs, 1):
        offs.append(len(out))
        out += f"{i} 0 obj\n{o}\nendobj\n".encode()
    x = len(out)
    out += f"xref\n0 {len(objs) + 1}\n0000000000 65535 f \n".encode()
    for o in offs:
        out += f"{o:010d} 00000 n \n".encode()
    out += f"trailer\n<< /Size {len(objs) + 1} /Root 1 0 R >>\nstartxref\n{x}\n%%EOF\n".encode()
    return bytes(out)

if __name__ == "__main__":
    d = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else "tests/fixtures")
    d.mkdir(parents=True, exist_ok=True)
    for n in (1, 3, 5):
        (d / f"{n}pages.pdf").write_bytes(make(n))
