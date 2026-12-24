package dev.bloodkit.pdf

import java.io.ByteArrayOutputStream

/** Blood core operations (independent of the OS PDF engine; Android 9+ / API 28+ because Blood's android-arm64 target needs API 28): page count, select/split, merge, raw text. See docs/abi.md. */
object PdfCore {
    init { System.loadLibrary("pdfk"); System.loadLibrary("pdfk_jni") }

    @JvmStatic private external fun nVersion(): Long
    @JvmStatic private external fun nPageCount(d: ByteArray): Long
    @JvmStatic private external fun nCheckSpec(spec: String, total: Long): Long
    @JvmStatic private external fun nSelect(d: ByteArray, spec: String, err: LongArray): ByteArray?
    @JvmStatic private external fun nMerge(frames: ByteArray, err: LongArray): ByteArray?
    @JvmStatic private external fun nText(d: ByteArray, err: LongArray): ByteArray?

    private fun fail(code: Long): Nothing = throw PdfException(if (code == -12L) "E_UNSUPPORTED" else "E_CORE_$code", "core error $code")

    fun version(): Long = nVersion()
    fun pageCount(pdf: ByteArray): Int { val r = nPageCount(pdf); if (r < 0) fail(r); return r.toInt() }
    /** Number of pages selected by a 1-based spec such as "1-3,5,8-". */
    fun checkSpec(spec: String, total: Int): Int { if (total < 0) throw PdfException("E_ARG"); val r = nCheckSpec(spec, total.toLong()); if (r < 0) fail(r); return r.toInt() }
    fun select(pdf: ByteArray, spec: String): ByteArray { val e = LongArray(1); return nSelect(pdf, spec, e) ?: fail(e[0]) }
    fun merge(pdfs: List<ByteArray>): ByteArray {
        val b = ByteArrayOutputStream()
        for (p in pdfs) { val n = p.size; b.write(n and 0xFF); b.write((n shr 8) and 0xFF); b.write((n shr 16) and 0xFF); b.write((n shr 24) and 0xFF); b.write(p) }
        val e = LongArray(1); return nMerge(b.toByteArray(), e) ?: fail(e[0])
    }
    fun text(pdf: ByteArray): String { val e = LongArray(1); return String(nText(pdf, e) ?: fail(e[0]), Charsets.ISO_8859_1) }
}
