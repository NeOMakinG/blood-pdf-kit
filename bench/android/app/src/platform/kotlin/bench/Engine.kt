package bench
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.File

/** Same engine react-native-pdf-renderer and this kit use on Android. */
class Engine(ctx: Context, path: String) : AutoCloseable {
    private val pfd = ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY)
    private val r = PdfRenderer(pfd)
    val pageCount get() = r.pageCount
    fun render(i: Int, width: Int): Bitmap = r.openPage(i).use { p ->
        val h = Math.round(width.toFloat() * p.height / p.width)
        val b = Bitmap.createBitmap(width, h, Bitmap.Config.ARGB_8888); b.eraseColor(Color.WHITE)
        p.render(b, null, Matrix().apply { setScale(width.toFloat() / p.width, h.toFloat() / p.height) }, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY); b
    }
    fun renderInto(i: Int, b: Bitmap) = r.openPage(i).use { p ->
        b.eraseColor(Color.WHITE)
        p.render(b, null, Matrix().apply { setScale(b.width.toFloat() / p.width, b.height.toFloat() / p.height) }, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
    }
    override fun close() { r.close(); pfd.close() }
}
