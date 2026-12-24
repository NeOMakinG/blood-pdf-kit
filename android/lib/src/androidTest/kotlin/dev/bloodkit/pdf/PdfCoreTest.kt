package dev.bloodkit.pdf

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class PdfCoreTest {
    private fun asset(n: String) = InstrumentationRegistry.getInstrumentation().context.assets.open(n).use { it.readBytes() }
    @Test fun version() { assertEquals(1L, PdfCore.version()) }  // fails (not skips) if libpdfk is not packaged

    @Test fun pageCountSelectMerge() {
        val five = asset("5pages.pdf"); val three = asset("3pages.pdf")
        assertEquals(5, PdfCore.pageCount(five))
        assertEquals(3, PdfCore.checkSpec("2,4-5", 5))
        assertEquals(3, PdfCore.pageCount(PdfCore.select(five, "2,4-5")))
        assertEquals(8, PdfCore.pageCount(PdfCore.merge(listOf(three, five))))
        assertTrue(PdfCore.text(three).contains("Page 2 hello"))
    }

    @Test fun largeOutputRetry() {
        // > 64 KiB output exercises the capacity-probe retry in the JNI shim
        val big = asset("big.pdf")
        assertTrue(big.size > 70_000)
        val out = PdfCore.select(big, "1-")
        assertTrue(out.size > 65_536)
        assertEquals(PdfCore.pageCount(big), PdfCore.pageCount(out))
    }

    @Test fun errors() {
        assertEquals("E_CORE_-1", (runCatching { PdfCore.pageCount("nope".toByteArray()) }.exceptionOrNull() as PdfException).code)
        assertEquals("E_CORE_-14", (runCatching { PdfCore.checkSpec("9", 5) }.exceptionOrNull() as PdfException).code)
        assertEquals("E_CORE_-17", (runCatching { PdfCore.merge(emptyList()) }.exceptionOrNull() as PdfException).code)
        assertEquals("E_ARG", (runCatching { PdfCore.checkSpec("1", -1) }.exceptionOrNull() as PdfException).code)
        // selection is renderable by the platform engine
        val eng = PdfEngine(); val f = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "sel.pdf")
        f.writeBytes(PdfCore.select(asset("5pages.pdf"), "1-2"))
        val h = eng.open(f.path); assertEquals(2, eng.pageCount(h)); eng.close(h)
    }
}
