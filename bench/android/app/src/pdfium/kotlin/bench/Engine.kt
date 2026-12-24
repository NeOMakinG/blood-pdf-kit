package bench
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.ParcelFileDescriptor
import io.legere.pdfiumandroid.PdfiumCore
import java.io.File

/** PDFium via io.legere:pdfiumandroid, the engine react-native-pdf 7.x bundles. */
class Engine(ctx: Context, path: String) : AutoCloseable {
    private val core = PdfiumCore(ctx)
    private val pfd = ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY)
    private val doc = core.newDocument(pfd)
    val pageCount get() = doc.getPageCount()
    fun render(i: Int, width: Int): Bitmap = doc.openPage(i).use { p ->
        val h = Math.round(width.toFloat() * p.getPageHeightPoint() / p.getPageWidthPoint())
        val b = Bitmap.createBitmap(width, h, Bitmap.Config.ARGB_8888); b.eraseColor(Color.WHITE)
        p.renderPageBitmap(b, 0, 0, width, h); b
    }
    fun renderInto(i: Int, b: Bitmap) = doc.openPage(i).use { p -> b.eraseColor(Color.WHITE); p.renderPageBitmap(b, 0, 0, b.width, b.height) }
    override fun close() { doc.close(); pfd.close() }
}
