package com.tarik.lumen

import android.app.WallpaperManager
import android.graphics.*
import android.view.WindowManager
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/** Wallpapers drawn in code: soft light folded into silk-like layers. */
enum class Wall(val label: String, private val sky: IntArray, private val folds: IntArray) {
    DAWN("Dawn", intArrayOf(0xFF1B2350.toInt(), 0xFF7A4E9B.toInt(), 0xFFFFB48A.toInt()), intArrayOf(0xFFFF9A76.toInt(), 0xFFC95D8C.toInt(), 0xFF5B3A8E.toInt(), 0xFF1C1B4B.toInt())),
    LAGOON("Lagoon", intArrayOf(0xFF06202E.toInt(), 0xFF0F6C7C.toInt(), 0xFF9AE6CF.toInt()), intArrayOf(0xFF58CDB8.toInt(), 0xFF1B8C9C.toInt(), 0xFF0E4B69.toInt(), 0xFF061B2E.toInt())),
    EMBER("Ember", intArrayOf(0xFF1A0B12.toInt(), 0xFF7E1F2F.toInt(), 0xFFFFA25C.toInt()), intArrayOf(0xFFFF7A45.toInt(), 0xFFC2303F.toInt(), 0xFF621433.toInt(), 0xFF1D0A1B.toInt())),
    ORCHID("Orchid", intArrayOf(0xFF150E33.toInt(), 0xFF5A35B8.toInt(), 0xFFF0A8E4.toInt()), intArrayOf(0xFFD178E0.toInt(), 0xFF7F4FE0.toInt(), 0xFF3B2A9C.toInt(), 0xFF120D38.toInt())),
    GRAPHITE("Graphite", intArrayOf(0xFF07080B.toInt(), 0xFF20242E.toInt(), 0xFF5A6377.toInt()), intArrayOf(0xFF4C566B.toInt(), 0xFF2D3442.toInt(), 0xFF191D27.toInt(), 0xFF08090D.toInt()));

    fun paint(w: Int, h: Int): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        val fw = w.toFloat(); val fh = h.toFloat()
        p.shader = LinearGradient(0f, 0f, fw * .3f, fh * .8f, sky, null, Shader.TileMode.CLAMP); c.drawPaint(p)
        p.shader = RadialGradient(fw * .72f, fh * .34f, fw * .55f, alpha(sky[2], 170), alpha(sky[2], 0), Shader.TileMode.CLAMP); c.drawPaint(p)
        folds.forEachIndexed { i, col ->
            val base = fh * (.46f + i * .135f); val amp = fh * (.085f - i * .008f); val phase = ordinal * 1.3 + i * 1.9
            fun y(x: Float): Float { val u = x / fw * 2 * PI; return base + amp * (sin(u * .8 + phase) + .35 * sin(u * 1.7 + phase * 2)).toFloat() - fh * .06f * (x / fw) }
            val path = Path().apply { moveTo(0f, fh); var x = 0f; while (x <= fw + 8) { lineTo(x, y(x)); x += 8 }; lineTo(fw + 8, fh); close() }
            p.shader = null; p.color = alpha(Color.BLACK, 70); p.maskFilter = BlurMaskFilter(max(1f, fh * .025f), BlurMaskFilter.Blur.NORMAL); c.save(); c.translate(0f, -fh * .008f); c.drawPath(path, p); c.restore(); p.maskFilter = null
            p.shader = LinearGradient(fw * .15f, base - amp, fw * .6f, base + fh * .34f, intArrayOf(mix(col, Color.WHITE, .2f), col, mix(col, Color.BLACK, .42f)), floatArrayOf(0f, .35f, 1f), Shader.TileMode.CLAMP); c.drawPath(path, p)
            p.shader = LinearGradient(0f, 0f, fw, 0f, intArrayOf(0x00FFFFFF, 0x70FFFFFF, 0x10FFFFFF), null, Shader.TileMode.CLAMP); p.style = Paint.Style.STROKE; p.strokeWidth = max(1f, fh / 900); c.drawPath(path, p); p.style = Paint.Style.FILL
        }
        // Fine grain hides banding on long gradients.
        val n = 128; val r = Random(7); val g = Bitmap.createBitmap(IntArray(n * n) { val v = r.nextInt(256); Color.argb(9, v, v, v) }, n, n, Bitmap.Config.ARGB_8888)
        p.shader = BitmapShader(g, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT); c.drawPaint(p)
        return b
    }
}

private val painter = Executors.newSingleThreadExecutor()

/** Home screen only, sized as a square so it covers both the cover and the inner screen. */
fun Main.setWall(w: Wall) {
    toast("Setting ${w.label}")
    val m = getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds; val s = max(m.width(), m.height())
    painter.execute { val ok = runCatching { WallpaperManager.getInstance(this).setBitmap(w.paint(s, s), null, true, WallpaperManager.FLAG_SYSTEM) }.isSuccess; if (!ok) runOnUiThread { toast("Could not set the wallpaper") } }
}
