package dev.bloodkit.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.pdf.LoadParams
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** Uniform view over PdfRenderer (API 35), PdfRendererPreV (API 31-34 with SDK extension 13, opt-in) and legacy PdfRenderer. */
internal interface Pg : AutoCloseable {
    val width: Int; val height: Int
    fun render(bmp: Bitmap, m: Matrix)
    fun texts(): List<String>
    fun search(q: String): List<List<RectF>>
    fun forms(): List<android.graphics.pdf.models.FormWidgetInfo>
}
internal interface Rdr : AutoCloseable { val pageCount: Int; fun openPage(i: Int): Pg }

private class NewPg(val p: PdfRenderer.Page) : Pg {
    override val width get() = p.width; override val height get() = p.height
    override fun render(bmp: Bitmap, m: Matrix) = p.render(bmp, null, m, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
    override fun texts() = p.textContents.map { it.text }
    override fun search(q: String) = p.searchText(q).map { it.bounds }
    override fun forms() = p.formWidgetInfos
    override fun close() = p.close()
}
private class NewRdr(val r: PdfRenderer) : Rdr {
    override val pageCount get() = r.pageCount
    override fun openPage(i: Int): Pg = NewPg(r.openPage(i))
    override fun close() = r.close()
}
@androidx.annotation.RequiresApi(31)
private class PreVPg(val p: android.graphics.pdf.PdfRendererPreV.Page) : Pg {
    override val width get() = p.width; override val height get() = p.height
    override fun render(bmp: Bitmap, m: Matrix) = p.render(bmp, null, m, android.graphics.pdf.RenderParams.Builder(PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY).build())
    override fun texts() = p.textContents.map { it.text }
    override fun search(q: String) = p.searchText(q).map { it.bounds }
    override fun forms() = p.formWidgetInfos
    override fun close() = p.close()
}
@androidx.annotation.RequiresApi(31)
private class PreVRdr(val r: android.graphics.pdf.PdfRendererPreV) : Rdr {
    override val pageCount get() = r.pageCount
    override fun openPage(i: Int): Pg = PreVPg(r.openPage(i))
    override fun close() = r.close()
}
private class LegacyPg(val p: PdfRenderer.Page) : Pg {
    override val width get() = p.width; override val height get() = p.height
    override fun render(bmp: Bitmap, m: Matrix) = p.render(bmp, null, m, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
    override fun texts(): List<String> = throw PdfException("E_UNSUPPORTED", "needs Android 15, or Android 12+ with SDK extension 13")
    override fun search(q: String): List<List<RectF>> = texts().let { emptyList() }
    override fun forms(): List<android.graphics.pdf.models.FormWidgetInfo> = texts().let { emptyList() }
    override fun close() = p.close()
}
private class LegacyRdr(val r: PdfRenderer) : Rdr {
    override val pageCount get() = r.pageCount
    override fun openPage(i: Int): Pg = LegacyPg(r.openPage(i))
    override fun close() = r.close()
}

class PdfException(val code: String, message: String = code) : Exception(message)

data class SearchHit(val page: Int, val rects: List<RectF>, val snippet: String)
data class FormField(val page: Int, val type: String, val label: String?, val value: String?, val readOnly: Boolean)

/** Wraps the platform android.graphics.pdf.PdfRenderer. Text, search, forms and passwords need SDK extension 13+. */
class PdfEngine {
    private class Doc(val renderer: Rdr, val pfd: ParcelFileDescriptor, val lock: Any = Any()) { var closed = false; val pool = java.util.LinkedHashMap<Long, Bitmap>(8, 0.75f, true) }

    private val docs = ConcurrentHashMap<Int, Doc>()
    private val next = AtomicInteger(1)

    companion object {
        const val POOL_SIZE = 3
        const val MAX_RENDER_WIDTH = 16_384
        const val MAX_RENDER_PIXELS = 64_000_000L
        /** True when password, text, search and form APIs of PdfRenderer are available (Android 15 / API 35+; PdfRendererPreV on 31-34 is not used yet). */
        fun hasExtendedApi(): Boolean = mode() != Mode.LEGACY

        /** Experimental, off by default and untested on hardware: use PdfRendererPreV on Android 12-14 with SDK extension 13. */
        @Volatile var experimentalPreV = false

        enum class Mode { PLATFORM, PREV, LEGACY }
        /** PLATFORM: API 35+. PREV: API 31-34 with SDK extension 13, only when [experimentalPreV] is set (untested on hardware). LEGACY: render only. */
        fun mode(): Mode = when {
            Build.VERSION.SDK_INT >= 35 -> Mode.PLATFORM
            experimentalPreV && Build.VERSION.SDK_INT >= 31 && android.os.ext.SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= 13 -> Mode.PREV
            else -> Mode.LEGACY
        }
    }

    fun open(path: String, password: String? = null): Int {
        val f = File(path)
        if (!f.exists()) throw PdfException("E_NOT_FOUND")
        if (password != null && !hasExtendedApi()) throw PdfException("E_UNSUPPORTED", "passwords need Android 15")
        val pfd = try { ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY) } catch (e: java.io.IOException) { throw PdfException("E_NOT_FOUND") }
        try {
            val r: Rdr = when (mode()) {
                Mode.PLATFORM -> NewRdr(PdfRenderer(pfd, loadParams(password)))
                Mode.PREV -> PreVRdr(android.graphics.pdf.PdfRendererPreV(pfd, loadParams(password)))
                Mode.LEGACY -> LegacyRdr(PdfRenderer(pfd))
            }
            val h = next.getAndIncrement()
            docs[h] = Doc(r, pfd)
            return h
        } catch (e: SecurityException) {
            pfd.close()
            if (!hasExtendedApi()) throw PdfException("E_UNSUPPORTED", "password-protected files need Android 15")
            throw PdfException(if (password == null) "E_LOCKED" else "E_WRONG_PASSWORD")
        } catch (e: java.io.IOException) {
            pfd.close(); throw PdfException("E_INVALID_PDF")
        } catch (e: IllegalArgumentException) {
            pfd.close(); throw PdfException("E_INVALID_PDF")
        }
    }

    private fun loadParams(password: String?): LoadParams = LoadParams.Builder().also { if (password != null) it.setPassword(password) }.build()

    fun close(h: Int) { docs.remove(h)?.let { synchronized(it.lock) { if (!it.closed) { it.closed = true; it.pool.values.forEach { b -> b.recycle() }; it.pool.clear(); it.renderer.close(); it.pfd.close() } } } }

    private fun doc(h: Int) = docs[h] ?: throw PdfException("E_BAD_HANDLE")

    private inline fun <T> withPage(h: Int, i: Int, f: (Pg) -> T): T {
        val d = doc(h)
        synchronized(d.lock) {
            if (d.closed) throw PdfException("E_BAD_HANDLE")
            if (i < 0 || i >= d.renderer.pageCount) throw PdfException("E_BAD_PAGE")
            d.renderer.openPage(i).use { return f(it) }
        }
    }

    fun pageCount(h: Int): Int { val d = doc(h); synchronized(d.lock) { if (d.closed) throw PdfException("E_BAD_HANDLE"); return d.renderer.pageCount } }

    /** Page size in PDF points. */
    fun pageSize(h: Int, i: Int): Pair<Int, Int> = withPage(h, i) { it.width to it.height }

    private fun draw(p: Pg, bmp: Bitmap) {
        bmp.eraseColor(Color.WHITE)  // PdfRenderer does not paint a background
        p.render(bmp, Matrix().apply { setScale(bmp.width.toFloat() / p.width, bmp.height.toFloat() / p.height) })
    }

    private fun checkedHeight(p: Pg, width: Int): Int {
        if (width <= 0 || width > MAX_RENDER_WIDTH) throw PdfException("E_RENDER")
        val ph = Math.max(1, Math.round(width.toFloat() * p.height / p.width))
        if (width.toLong() * ph > MAX_RENDER_PIXELS) throw PdfException("E_RENDER")
        return ph
    }

    /** Test/diagnostic only: caller-owned bitmap. The public API is [renderToFile], which reuses a bounded bitmap pool, to avoid per-page allocation churn. Clear with Bitmap.eraseColor, not a Canvas: a Canvas keeps the pixels alive until GC. */
    internal fun render(h: Int, i: Int, width: Int): Bitmap = withPage(h, i) { p ->
        val bmp = Bitmap.createBitmap(width.also { checkedHeight(p, it) }, checkedHeight(p, width), Bitmap.Config.ARGB_8888)
        draw(p, bmp); bmp
    }

    fun renderToFile(h: Int, i: Int, width: Int, format: String, quality: Int, path: String): String {
        val fmt = format.lowercase()
        if (fmt != "png" && fmt != "jpeg" && fmt != "jpg") throw PdfException("E_ARG")
        val d = doc(h)
        withPage(h, i) { p ->
            val ph = checkedHeight(p, width)
            val key = (width.toLong() shl 32) or ph.toLong()
            var bmp = d.pool[key]
            if (bmp == null) {
                // Bounded LRU pool: a viewer shows several pages at once, but never more than POOL_SIZE bitmaps stay alive.
                while (d.pool.size >= POOL_SIZE) { val e = d.pool.entries.iterator().next(); e.value.recycle(); d.pool.remove(e.key) }
                bmp = Bitmap.createBitmap(width, ph, Bitmap.Config.ARGB_8888); d.pool[key] = bmp
            }
            draw(p, bmp)
            try {
                FileOutputStream(path).use {
                    if (!bmp.compress(if (fmt == "png") Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, quality.coerceIn(0, 100), it)) throw PdfException("E_WRITE")
                }
            } catch (e: java.io.IOException) { throw PdfException("E_WRITE") }
        }
        return path
    }

    private fun requireExt() { if (!hasExtendedApi()) throw PdfException("E_UNSUPPORTED", "needs Android 15 / SDK extension 13") }

    fun text(h: Int, i: Int): String {
        requireExt()
        return withPage(h, i) { p -> p.texts().joinToString("\n") }
    }

    fun search(h: Int, query: String, limit: Int = 500): List<SearchHit> {
        requireExt()
        if (query.isEmpty() || limit <= 0) return emptyList()
        val out = ArrayList<SearchHit>()
        for (i in 0 until pageCount(h)) {
            withPage(h, i) { p ->
                // Snippet is the query as matched (platform returns bounds, not text); no index-based slicing.
                for (b in p.search(query)) out.add(SearchHit(i, b, query))
            }
            if (out.size >= limit) return out.subList(0, limit)
        }
        return out
    }

    fun formFields(h: Int): List<FormField> {
        requireExt()
        val out = ArrayList<FormField>()
        for (i in 0 until pageCount(h)) {
            withPage(h, i) { p ->
                for (w in p.forms()) {
                    val t = when (w.widgetType) {
                        android.graphics.pdf.models.FormWidgetInfo.WIDGET_TYPE_TEXTFIELD -> "text"
                        android.graphics.pdf.models.FormWidgetInfo.WIDGET_TYPE_CHECKBOX,
                        android.graphics.pdf.models.FormWidgetInfo.WIDGET_TYPE_RADIOBUTTON,
                        android.graphics.pdf.models.FormWidgetInfo.WIDGET_TYPE_PUSHBUTTON -> "button"
                        android.graphics.pdf.models.FormWidgetInfo.WIDGET_TYPE_COMBOBOX,
                        android.graphics.pdf.models.FormWidgetInfo.WIDGET_TYPE_LISTBOX -> "choice"
                        android.graphics.pdf.models.FormWidgetInfo.WIDGET_TYPE_SIGNATURE -> "signature"
                        else -> "unknown"
                    }
                    out.add(FormField(i, t, w.accessibilityLabel, w.textValue, w.isReadOnly))
                }
            }
        }
        return out
    }
}
