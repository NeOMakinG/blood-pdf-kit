// Hermes entry: PDF bytes are injected as base64 in globalThis.__PDF_B64 (array of strings). No Node APIs here.
import { PDFDocument } from 'LIB';
const T = globalThis.__T || [];
function b64(s) { const L = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/'; const m = new Int16Array(128).fill(-1); for (let i = 0; i < 64; i++) m[L.charCodeAt(i)] = i;
  let n = s.length; while (s.charCodeAt(n - 1) === 61) n--; const out = new Uint8Array((n * 3) >> 2); let o = 0, acc = 0, bits = 0;
  for (let i = 0; i < n; i++) { acc = (acc << 6) | m[s.charCodeAt(i)]; bits += 6; if (bits >= 8) { bits -= 8; out[o++] = (acc >> bits) & 255; acc &= (1 << bits) - 1; } } return out.subarray(0, o); }
async function main() {
  const inputs = globalThis.__PDF_B64.map(b64);
  const op = globalThis.__OP, spec = globalThis.__SPEC;
  const reps = globalThis.__REPS || 1; const times = []; let size = 0;
  for (let r = 0; r < reps; r++) {
    const t0 = Date.now();
    if (op === 'extract') {
      const src = await PDFDocument.load(inputs[0]); const dst = await PDFDocument.create();
      const n = src.getPageCount(); const k = Math.max(1, Math.ceil(n / 2)); const idx = Array.from({ length: k }, (_, i) => i);
      const pages = await dst.copyPages(src, idx); pages.forEach(p => dst.addPage(p)); size = (await dst.save()).length;
    } else {
      const dst = await PDFDocument.create();
      for (const b of inputs) { const s = await PDFDocument.load(b); const ps = await dst.copyPages(s, s.getPageIndices()); ps.forEach(p => dst.addPage(p)); }
      size = (await dst.save()).length;
    }
    times.push(Date.now() - t0);
  }
  print('ok ' + JSON.stringify({ times, size }));
}
main().catch(e => print('err ' + String(e && e.message || e).slice(0, 200)));
