// pdf-lib / @cantoo/pdf-lib runner.  node pdflib_cli.mjs <pdf-lib|@cantoo/pdf-lib> extract <in> <spec> <out>   |  merge <out> <in...>
import fs from 'node:fs';
const [lib, op, ...a] = process.argv.slice(2);
const { PDFDocument } = await import(lib);
function parseSpec(spec, n) { const r = []; for (const part of spec.split(',')) { const m = part.match(/^(\d*)-(\d*)$/); if (m) { const s = m[1] ? +m[1] : 1, e = m[2] ? +m[2] : n; for (let i = s; i <= e; i++) r.push(i - 1); } else r.push(+part - 1); } return r; }
try {
  const t0 = performance.now();
  if (op === 'extract') {
    const [inp, spec, out] = a; const src = await PDFDocument.load(fs.readFileSync(inp), { ignoreEncryption: false });
    const dst = await PDFDocument.create(); const idx = parseSpec(spec, src.getPageCount());
    const pages = await dst.copyPages(src, idx); pages.forEach(p => dst.addPage(p));
    const bytes = await dst.save(); fs.writeFileSync(out, bytes);
    console.log(`ok ${(performance.now() - t0).toFixed(3)} ${bytes.length} ${process.memoryUsage().rss}`);
  } else if (op === 'merge') {
    const [out, ...ins] = a; const dst = await PDFDocument.create();
    for (const f of ins) { const s = await PDFDocument.load(fs.readFileSync(f)); const ps = await dst.copyPages(s, s.getPageIndices()); ps.forEach(p => dst.addPage(p)); }
    const bytes = await dst.save(); fs.writeFileSync(out, bytes);
    console.log(`ok ${(performance.now() - t0).toFixed(3)} ${bytes.length} ${process.memoryUsage().rss}`);
  }
} catch (e) { console.log('err ' + String(e && e.message || e).replace(/\s+/g, ' ').slice(0, 160)); process.exit(1); }
