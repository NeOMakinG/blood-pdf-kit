package dev.bloodkit.pdf

import android.graphics.pdf.PdfDocument
import android.graphics.Paint
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class PdfEngineTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val eng = PdfEngine()

    /** Build an n-page PDF with the platform PdfDocument writer. */
    private fun makePdf(n: Int, name: String = "t.pdf"): String {
        val f = File(ctx.cacheDir, name)
        val doc = PdfDocument()
        val paint = Paint().apply { textSize = 18f }
        for (k in 1..n) {
            val pg = doc.startPage(PdfDocument.PageInfo.Builder(200, 300, k).create())
            pg.canvas.drawText("Page $k hello", 20f, 150f, paint)
            doc.finishPage(pg)
        }
        f.outputStream().use { doc.writeTo(it) }
        doc.close()
        return f.path
    }

    @Test fun openAndCount() {
        val h = eng.open(makePdf(3))
        assertEquals(3, eng.pageCount(h))
        assertEquals(200 to 300, eng.pageSize(h, 0))
        eng.close(h)
    }

    @Test fun errors() {
        assertEquals("E_NOT_FOUND", runCatching { eng.open("/nonexistent.pdf") }.exceptionOrNull().let { (it as PdfException).code })
        val bad = File(ctx.cacheDir, "bad.pdf").apply { writeText("nope") }
        assertEquals("E_INVALID_PDF", (runCatching { eng.open(bad.path) }.exceptionOrNull() as PdfException).code)
        assertEquals("E_BAD_HANDLE", (runCatching { eng.pageCount(999) }.exceptionOrNull() as PdfException).code)
        val h = eng.open(makePdf(1))
        assertEquals("E_BAD_PAGE", (runCatching { eng.pageSize(h, 7) }.exceptionOrNull() as PdfException).code)
        eng.close(h)
        assertEquals("E_BAD_HANDLE", (runCatching { eng.pageCount(h) }.exceptionOrNull() as PdfException).code)
    }

    @Test fun renderPngJpeg() {
        val h = eng.open(makePdf(1))
        val bmp = eng.render(h, 0, 100)
        assertEquals(100, bmp.width); assertEquals(150, bmp.height)
        var dark = false
        val big = eng.render(h, 0, 200)
        for (x in 0 until big.width) for (y in 0 until big.height) if ((big.getPixel(x, y) and 0xFF) < 100) dark = true
        assertTrue("page should contain text pixels", dark)
        val png = File(eng.renderToFile(h, 0, 80, "png", 90, File(ctx.cacheDir, "a.png").path)).readBytes()
        val jpg = File(eng.renderToFile(h, 0, 80, "jpeg", 80, File(ctx.cacheDir, "a.jpg").path)).readBytes()
        assertEquals(0x89.toByte(), png[0]); assertEquals(0xFF.toByte(), jpg[0])
        assertTrue(runCatching { eng.render(h, 0, 0) }.isFailure)
        assertEquals("E_ARG", (runCatching { eng.renderToFile(h, 0, 50, "webp", 80, File(ctx.cacheDir, "x").path) }.exceptionOrNull() as PdfException).code)
        assertEquals("E_WRITE", (runCatching { eng.renderToFile(h, 0, 50, "png", 80, "/nonexistent-dir/x.png") }.exceptionOrNull() as PdfException).code)
        eng.close(h)
    }

    @Test fun textAndSearch() {
        assumeTrue("needs SDK extension 13", PdfEngine.hasExtendedApi())
        val h = eng.open(makePdf(3))
        assertTrue(eng.text(h, 1).contains("Page 2 hello"))
        val hits = eng.search(h, "page 2")
        assertEquals(1, hits.size); assertEquals(1, hits[0].page)
        assertTrue(hits[0].rects.isNotEmpty())
        assertEquals(3, eng.search(h, "hello").size)
        assertEquals(0, eng.search(h, "").size)
        assertEquals(2, eng.search(h, "hello", 2).size)
        assertEquals(0, eng.search(h, "hello", -1).size)
        assertTrue(eng.formFields(h).isEmpty())
        eng.close(h)
    }

    private fun asset(name: String): String {
        val f = File(ctx.cacheDir, name)
        InstrumentationRegistry.getInstrumentation().context.assets.open(name).use { i -> f.outputStream().use { i.copyTo(it) } }
        return f.path
    }

    @Test fun password() {
        assumeTrue("needs SDK extension 13", PdfEngine.hasExtendedApi())
        val p = asset("encrypted.pdf")
        assertEquals("E_LOCKED", (runCatching { eng.open(p) }.exceptionOrNull() as PdfException).code)
        assertEquals("E_WRONG_PASSWORD", (runCatching { eng.open(p, "bad") }.exceptionOrNull() as PdfException).code)
        val h = eng.open(p, "s3cret")
        assertEquals(2, eng.pageCount(h))
        assertTrue(eng.text(h, 1).contains("Secret page 2"))
        eng.close(h)
    }

    @Test fun closeRace() {
        val h = eng.open(makePdf(3))
        val errs = java.util.concurrent.ConcurrentLinkedQueue<Throwable>()
        val ts = (0 until 4).map { Thread { try { for (i in 0 until 50) eng.render(h, i % 3, 60).recycle() } catch (e: Throwable) { errs.add(e) } }.also { it.start() } }
        Thread.sleep(5); eng.close(h); ts.forEach { it.join() }
        assertTrue(errs.all { it is PdfException && it.code == "E_BAD_HANDLE" })
    }

    @Test fun formFields() {
        assumeTrue("needs API 35", PdfEngine.hasExtendedApi())
        val h = eng.open(asset("form.pdf"))
        val f = eng.formFields(h)
        assertEquals(1, f.size)
        assertEquals("text", f[0].type); assertEquals("a@b.c", f[0].value); assertEquals(0, f[0].page)
        eng.close(h)
    }

    @Test fun scrollMemoryCeiling() {
        // 60 pages, 3 visible at a time, 1080 px wide: allocation churn must stay bounded.
        val f = File(ctx.cacheDir, "scroll.pdf")
        val doc = PdfDocument()
        for (k in 1..60) { val pg = doc.startPage(PdfDocument.PageInfo.Builder(612, 792, k).create()); pg.canvas.drawText("p$k", 50f, 50f, Paint()); doc.finishPage(pg) }
        f.outputStream().use { doc.writeTo(it) }; doc.close()
        val h = eng.open(f.path)
        val out = File(ctx.cacheDir, "s.png").path
        val m = android.os.Debug.MemoryInfo()
        var peak = 0
        for (i in 0 until 60) {
            for (v in 0 until 3) eng.renderToFile(h, (i + v) % 60, 1080, "jpeg", 70, out)
            android.os.Debug.getMemoryInfo(m); peak = maxOf(peak, m.totalPss / 1024)
        }
        eng.close(h)
        assertTrue("peak PSS $peak MB exceeded ceiling", peak < 200)
    }

    @Test fun renderLimits() {
        val h = eng.open(makePdf(1))
        assertEquals("E_RENDER", (runCatching { eng.render(h, 0, 1_000_000) }.exceptionOrNull() as PdfException).code)
        eng.close(h)
    }

    @Test fun concurrentUse() {
        assumeTrue("needs SDK extension 13", PdfEngine.hasExtendedApi())
        val h = eng.open(makePdf(3))
        val ts = (0 until 4).map { t -> Thread { for (i in 0 until 20) { eng.render(h, (i + t) % 3, 100).recycle(); eng.search(h, "hello") } }.also { it.start() } }
        ts.forEach { it.join() }
        assertEquals(3, eng.pageCount(h))
        eng.close(h)
    }

    @Test fun unsupportedBelowExt13() {
        assumeTrue(!PdfEngine.hasExtendedApi())
        val h = eng.open(makePdf(1))
        assertEquals("E_UNSUPPORTED", (runCatching { eng.text(h, 0) }.exceptionOrNull() as PdfException).code)
    }
}
