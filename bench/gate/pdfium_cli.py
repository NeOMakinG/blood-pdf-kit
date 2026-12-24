# PDFium (pypdfium2) as a proxy for PDFium-based editors such as react-native-pdf-jsi. Prints: ok <ms> <bytes> | err
import sys, time, os, pypdfium2 as pdfium
t0 = time.time(); op = sys.argv[1]
try:
    if op == "extract":
        s = pdfium.PdfDocument(sys.argv[2]); d = pdfium.PdfDocument.new(); k = max(1, (len(s) + 1) // 2); d.import_pages(s, pages=list(range(k))); d.save(sys.argv[3]); out = sys.argv[3]
    else:
        out = sys.argv[2]; d = pdfium.PdfDocument.new()
        for f in sys.argv[3:]: d.import_pages(pdfium.PdfDocument(f))
        d.save(out)
    print("ok %.3f %d" % ((time.time() - t0) * 1000, os.path.getsize(out)))
except Exception as e: print("err", str(e)[:80])
