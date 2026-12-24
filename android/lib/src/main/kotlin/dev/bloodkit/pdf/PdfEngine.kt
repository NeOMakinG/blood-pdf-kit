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

class PdfException(val code: String, message: String = code) : Exception(message)

data class SearchHit(val page: Int, val rects: List<RectF>, val snippet: String)
data class FormField(val page: Int, val type: String, val label: String?, val value: String?, val readOnly: Boolean)

/** Wraps the platform android.graphics.pdf.PdfRenderer. Text, search, forms and passwords need SDK extension 13+. */
class PdfEngine {
    private class Doc(val renderer: PdfRenderer, val pfd: ParcelFileDescriptor, val lock: Any = Any()) { var closed = false }

    private val docs = ConcurrentHashMap<Int, Doc>()
    private val next = AtomicInteger(1)

    companion object {
        const val MAX_RENDER_WIDTH = 16_384
        const val MAX_RENDER_PIXELS = 64_000_000L
        /** True when password, text, search and form APIs of PdfRenderer are available (Android 15 / API 35+; PdfRendererPreV on 31-34 is not used yet). */
        fun hasExtendedApi(): Boolean = Build.VERSION.SDK_INT >= 35
    }

    fun open(path: String, password: String? = null): Int {
        val f = File(path)
        if (!f.exists()) throw PdfException("E_NOT_FOUND")
        if (password != null && !hasExtendedApi()) throw PdfException("E_UNSUPPORTED", "passwords need Android 15")
        val pfd = try { ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY) } catch (e: java.io.IOException) { throw PdfException("E_NOT_FOUND") }
        try {
            val r = if (hasExtendedApi()) {
                val b = LoadParams.Builder()
                if (password != null) b.setPassword(password)
                PdfRenderer(pfd, b.build())
            } else {
                PdfRenderer(pfd)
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

    fun close(h: Int) { docs.remove(h)?.let { synchronized(it.lock) { if (!it.closed) { it.closed = true; it.renderer.close(); it.pfd.close() } } } }

    private fun doc(h: Int) = docs[h] ?: throw PdfException("E_BAD_HANDLE")

    private inline fun <T> withPage(h: Int, i: Int, f: (PdfRenderer.Page) -> T): T {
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

    fun render(h: Int, i: Int, width: Int): Bitmap {
        if (width <= 0 || width > MAX_RENDER_WIDTH) throw PdfException("E_RENDER")
        return withPage(h, i) { p ->
            val ph = Math.max(1, Math.round(width.toFloat() * p.height / p.width))
            if (width.toLong() * ph > MAX_RENDER_PIXELS) throw PdfException("E_RENDER")
            val bmp = Bitmap.createBitmap(width, ph, Bitmap.Config.ARGB_8888)
            Canvas(bmp).drawColor(Color.WHITE)  // PdfRenderer does not paint a background
            val m = Matrix().apply { setScale(width.toFloat() / p.width, ph.toFloat() / p.height) }
            p.render(bmp, null, m, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bmp
        }
    }

    fun renderToFile(h: Int, i: Int, width: Int, format: String, quality: Int, path: String): String {
        val fmt = format.lowercase()
        if (fmt != "png" && fmt != "jpeg" && fmt != "jpg") throw PdfException("E_ARG")
        val bmp = render(h, i, width)
        try {
            FileOutputStream(path).use {
                if (!bmp.compress(if (fmt == "png") Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, quality.coerceIn(0, 100), it)) throw PdfException("E_WRITE")
            }
        } catch (e: java.io.IOException) { throw PdfException("E_WRITE") } finally { bmp.recycle() }
        return path
    }

    private fun requireExt() { if (!hasExtendedApi()) throw PdfException("E_UNSUPPORTED", "needs Android 15 / SDK extension 13") }

    fun text(h: Int, i: Int): String {
        requireExt()
        return withPage(h, i) { p -> p.textContents.joinToString("\n") { it.text } }
    }

    fun search(h: Int, query: String, limit: Int = 500): List<SearchHit> {
        requireExt()
        if (query.isEmpty() || limit <= 0) return emptyList()
        val out = ArrayList<SearchHit>()
        for (i in 0 until pageCount(h)) {
            withPage(h, i) { p ->
                // Snippet is the query as matched (platform returns bounds, not text); no index-based slicing.
                for (m in p.searchText(query)) out.add(SearchHit(i, m.bounds, query))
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
                for (w in p.formWidgetInfos) {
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
