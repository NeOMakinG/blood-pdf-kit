package bench

import android.os.Debug
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Test
import java.io.File

class Bench {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private fun pss(): Int { val m = Debug.MemoryInfo(); Debug.getMemoryInfo(m); return m.totalPss / 1024 }

    @Test fun run() {
        val ctx = inst.targetContext
        val path = File(ctx.cacheDir, "bench.pdf")
        inst.context.assets.open("bench.pdf").use { i -> path.outputStream().use { i.copyTo(it) } }
        val flavor = if (runCatching { Class.forName("io.legere.pdfiumandroid.PdfiumCore") }.isSuccess) "pdfium" else "platform"
        val width = 1080
        // warm-up (JIT, page cache)
        Engine(ctx, path.path).use { e -> repeat(3) { e.render(it, width).recycle() } }
        System.gc()
        val base = pss()
        var peak = base
        val open = ArrayList<Double>(); val first = ArrayList<Double>(); val page = ArrayList<Double>()
        repeat(10) {
            val t0 = System.nanoTime()
            Engine(ctx, path.path).use { e ->
                val t1 = System.nanoTime(); open.add((t1 - t0) / 1e6)
                e.render(0, width).recycle(); first.add((System.nanoTime() - t1) / 1e6)
                for (i in 0 until minOf(e.pageCount, 30)) {
                    val s = System.nanoTime(); val b = e.render(i, width); page.add((System.nanoTime() - s) / 1e6); b.recycle()
                    peak = maxOf(peak, pss())
                }
            }
        }
        fun med(l: List<Double>) = l.sorted()[l.size / 2]
        fun p95(l: List<Double>) = l.sorted()[(l.size * 0.95).toInt().coerceAtMost(l.size - 1)]
        val j = JSONObject()
            .put("engine", flavor).put("abi", android.os.Build.SUPPORTED_ABIS[0]).put("device", android.os.Build.MODEL)
            .put("sdk", android.os.Build.VERSION.SDK_INT).put("renderWidthPx", width)
            .put("open_ms_median", med(open)).put("first_page_ms_median", med(first))
            .put("page_render_ms_median", med(page)).put("page_render_ms_p95", p95(page))
            .put("pss_mb_base", base).put("pss_mb_peak", peak).put("samples_pages", page.size)
        Log.i("BLOODBENCH", j.toString())
        File(ctx.getExternalFilesDir(null), "result-${flavor}.json").writeText(j.toString())
    }
}
