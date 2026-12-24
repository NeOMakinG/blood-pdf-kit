package bench

import android.graphics.Bitmap
import android.os.Debug
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Test
import java.io.File

class Bench {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private fun pss(): Int { val m = Debug.MemoryInfo(); Debug.getMemoryInfo(m); return m.totalPss / 1024 }
    private fun breakdown(): JSONObject {
        val m = Debug.MemoryInfo(); Debug.getMemoryInfo(m)
        val j = JSONObject()
        for ((k, v) in m.memoryStats) j.put(k, v.toLong() / 1024)   // MB
        return j
    }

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
        var peakBreak = breakdown()
        val baseBreak = peakBreak
        val open = ArrayList<Double>(); val first = ArrayList<Double>(); val page = ArrayList<Double>()
        repeat(10) {
            val t0 = System.nanoTime()
            Engine(ctx, path.path).use { e ->
                val t1 = System.nanoTime(); open.add((t1 - t0) / 1e6)
                e.render(0, width).recycle(); first.add((System.nanoTime() - t1) / 1e6)
                for (i in 0 until minOf(e.pageCount, 30)) {
                    val s = System.nanoTime(); val b = e.render(i, width); page.add((System.nanoTime() - s) / 1e6)
                    val now = pss(); if (now > peak) { peak = now; peakBreak = breakdown() }
                    b.recycle()
                }
            }
        }
        // Memory growth probe: one fresh document, native-heap MB after each of 30 pages (bitmap recycled each time).
        val series = org.json.JSONArray()
        Engine(ctx, path.path).use { e ->
            for (i in 0 until 30) { e.render(i, width).recycle(); series.put(breakdown().getLong("summary.native-heap")) }
        }
        // Same probe, but reusing one bitmap (engine.renderInto) if the engine supports it.
        val reuse = org.json.JSONArray()
        Engine(ctx, path.path).use { e ->
            val bmp = android.graphics.Bitmap.createBitmap(width, Math.round(width * 792f / 612f), android.graphics.Bitmap.Config.ARGB_8888)
            for (i in 0 until 30) { e.renderInto(i, bmp); reuse.put(breakdown().getLong("summary.native-heap")) }
        }
        System.gc()
        val afterClose = breakdown().getLong("summary.native-heap")
        fun med(l: List<Double>) = l.sorted()[l.size / 2]
        fun p95(l: List<Double>) = l.sorted()[(l.size * 0.95).toInt().coerceAtMost(l.size - 1)]
        val j = JSONObject()
            .put("engine", flavor).put("abi", android.os.Build.SUPPORTED_ABIS[0]).put("device", android.os.Build.MODEL)
            .put("sdk", android.os.Build.VERSION.SDK_INT).put("renderWidthPx", width)
            .put("open_ms_median", med(open)).put("first_page_ms_median", med(first))
            .put("page_render_ms_median", med(page)).put("page_render_ms_p95", p95(page))
            .put("breakdown_mb_base", baseBreak).put("breakdown_mb_at_peak", peakBreak).put("native_heap_mb_series_30_pages", series).put("native_heap_mb_series_reused_bitmap", reuse).put("native_heap_mb_after_close", afterClose).put("pss_mb_base", base).put("pss_mb_peak", peak).put("samples_pages", page.size)
        Log.i("BLOODBENCH", j.toString())
        File(ctx.getExternalFilesDir(null), "result-${flavor}.json").writeText(j.toString())
    }

    private fun flavor() = if (runCatching { Class.forName("io.legere.pdfiumandroid.PdfiumCore") }.isSuccess) "pdfium" else "platform"
    private fun mem(reuse: Boolean) {
        val ctx = inst.targetContext
        val path = File(ctx.cacheDir, "bench.pdf")
        inst.context.assets.open("bench.pdf").use { i -> path.outputStream().use { i.copyTo(it) } }
        val width = 1080
        val base = pss(); var peakPss = base; var peakNative = 0L
        Engine(ctx, path.path).use { e ->
            val bmp = if (reuse) Bitmap.createBitmap(width, Math.round(width * 792f / 612f), Bitmap.Config.ARGB_8888) else null
            for (i in 0 until 60) {
                val live = if (reuse) { e.renderInto(i % e.pageCount, bmp!!); null } else e.render(i % e.pageCount, width)
                peakPss = maxOf(peakPss, pss()); peakNative = maxOf(peakNative, breakdown().getLong("summary.native-heap"))  // sampled while the bitmap is live
                live?.recycle()
            }
        }
        val j = JSONObject().put("engine", flavor()).put("mode", if (reuse) "reuse_bitmap" else "alloc_per_page")
            .put("pss_base_mb", base).put("pss_peak_mb", peakPss).put("native_heap_peak_mb", peakNative)
        Log.i("BLOODBENCH", j.toString())
        File(ctx.getExternalFilesDir(null), "mem-${flavor()}-${if (reuse) "reuse" else "alloc"}.jsonl").appendText(j.toString() + "\n")
    }
    @Test fun memAlloc() = mem(false)
    @Test fun memReuse() = mem(true)

    /** Fresh process per run: cold = first Engine in the process (library load + one-time init), warm = later opens/renders. */
    @Test fun timing() {
        val ctx = inst.targetContext
        val path = File(ctx.cacheDir, "bench.pdf")
        inst.context.assets.open("bench.pdf").use { i -> path.outputStream().use { i.copyTo(it) } }
        val width = 1080
        val t0 = System.nanoTime()
        val e0 = Engine(ctx, path.path)
        val coldOpen = (System.nanoTime() - t0) / 1e6
        val t1 = System.nanoTime(); e0.render(0, width).recycle(); val coldFirst = (System.nanoTime() - t1) / 1e6
        e0.close()
        val warmOpen = ArrayList<Double>(); val warmFirst = ArrayList<Double>(); val page = ArrayList<Double>()
        repeat(20) {
            val a = System.nanoTime(); val e = Engine(ctx, path.path); val b = System.nanoTime()
            e.render(0, width).recycle(); val c = System.nanoTime()
            warmOpen.add((b - a) / 1e6); warmFirst.add((c - b) / 1e6)
            for (i in 1 until 21) { val s = System.nanoTime(); e.render(i, width).recycle(); page.add((System.nanoTime() - s) / 1e6) }
            e.close()
        }
        fun med(l: List<Double>) = l.sorted()[l.size / 2]
        val j = JSONObject().put("engine", flavor()).put("cold_open_ms", coldOpen).put("cold_first_page_ms", coldFirst)
            .put("warm_open_ms_median", med(warmOpen)).put("warm_first_page_ms_median", med(warmFirst)).put("page_render_ms_median", med(page))
        Log.i("BLOODBENCH", j.toString())
        File(ctx.getExternalFilesDir(null), "timing-${flavor()}.jsonl").appendText(j.toString() + "\n")
    }
}
