package com.tarik.lumen

import android.graphics.*
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import java.time.LocalDate
import kotlin.math.*

/** The icon engine: every app icon is re-lit on one tile shape, and system apps get Lumen's own artwork. */
object Icons {
    const val VERSION = 4

    /** Outline of [shape] filling [r]. Superellipse curves have no visible join between side and corner. */
    fun outline(shape: Shape, r: RectF): Path = when (shape) {
        Shape.CIRCLE -> Path().apply { addOval(r, Path.Direction.CW) }
        Shape.ROUND -> Path().apply { addRoundRect(r, r.width() * .2f, r.width() * .2f, Path.Direction.CW) }
        else -> Path().apply {
            val n = 180
            for (i in 0 until n) {
                val t = 2 * PI * i / n
                val (x, y) = when (shape) {
                    Shape.SQUIRCLE -> sup(cos(t), 5.0) to sup(sin(t), 5.0)
                    Shape.PETAL -> (.93 + .07 * cos(4 * (t - PI / 4))).let { it * sup(cos(t), 2.7) to it * sup(sin(t), 2.7) }
                    else -> (.955 + .045 * cos(10 * t)).let { it * cos(t) to it * sin(t) }
                }
                val px = r.centerX() + (x * r.width() / 2).toFloat(); val py = r.centerY() + (y * r.height() / 2).toFloat()
                if (i == 0) moveTo(px, py) else lineTo(px, py)
            }
            close()
        }
    }
    private fun sup(v: Double, n: Double) = sign(v) * abs(v).pow(2 / n)

    fun render(d: Drawable, glyph: Glyph?, px: Int, style: Style, shape: Shape, look: Look): Bitmap {
        val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val s = px.toFloat()
        val r = RectF(s * .05f, s * .035f, s * .95f, s * .935f)
        val path = outline(shape, r)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        if (style != Style.GLASS) {
            p.color = 0x52000000; p.maskFilter = BlurMaskFilter(s * .03f, BlurMaskFilter.Blur.NORMAL)
            c.save(); c.translate(0f, s * .022f); c.drawPath(path, p); c.restore()
            p.maskFilter = null
        }

        val tile = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val t = Canvas(tile)
        val art = if (style == Style.ORIGINAL) null else glyph
        when (style) {
            Style.LUMEN, Style.ORIGINAL -> if (art != null) { fill(t, r, art.c1, art.c2); draw(t, r, art, Color.WHITE, art.c2) } else full(t, r, d)
            Style.NIGHT -> {
                fill(t, r, 0xFF2C2F3B.toInt(), 0xFF0D0E13.toInt())
                if (art != null) draw(t, r, art, bright(art.c1), 0xFF15171D.toInt()) else front(t, r, d, null)
            }
            Style.GLASS -> {
                fill(t, r, 0x70FFFFFF, 0x2EFFFFFF)
                if (art != null) draw(t, r, art, Color.WHITE, 0x40405070) else mono(t, r, d, Color.WHITE)
            }
            Style.TINT -> {
                fill(t, r, mix(look.tintBg, Color.WHITE, .12f), look.tintBg)
                if (art != null) draw(t, r, art, look.tintFg, look.tintBg) else mono(t, r, d, look.tintFg)
            }
        }
        if (style != Style.ORIGINAL) light(t, r, path, s, if (style == Style.GLASS) 1.5f else if (style == Style.NIGHT) .8f else 1f)

        p.color = Color.WHITE
        p.shader = BitmapShader(tile, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        c.drawPath(path, p)
        return out
    }

    private fun fill(c: Canvas, r: RectF, a: Int, b: Int) = c.drawRect(r, Paint(Paint.DITHER_FLAG).apply { shader = LinearGradient(r.left, r.top, r.right * .8f, r.bottom, a, b, Shader.TileMode.CLAMP) })

    /** Light from above: soft top glow, a darker foot and a thin bright rim. */
    private fun light(c: Canvas, r: RectF, path: Path, s: Float, k: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        p.shader = RadialGradient(r.centerX(), r.top - s * .12f, s * .82f, intArrayOf(alpha(-1, (52 * k).toInt()), alpha(-1, (14 * k).toInt()), 0xFFFFFF), floatArrayOf(0f, .6f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(r, p)
        p.shader = LinearGradient(0f, r.top + r.height() * .62f, 0f, r.bottom, 0, 0x12000000, Shader.TileMode.CLAMP)
        c.drawRect(r, p)
        p.shader = LinearGradient(0f, r.top, 0f, r.bottom, intArrayOf(alpha(-1, min(255, (150 * k).toInt())), alpha(-1, 22), alpha(-1, (58 * k).toInt())), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP)
        p.style = Paint.Style.STROKE; p.strokeWidth = s * .022f
        c.drawPath(path, p)
    }

    private fun draw(c: Canvas, r: RectF, g: Glyph, a: Int, b: Int) {
        val n = 256
        val layer = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        Canvas(layer).run { scale(n / 100f, n / 100f); scale(1.13f, 1.13f, 50f, 50f); Pen(this, a, b).run(g.art) }
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val off = IntArray(2)
        val shadow = layer.extractAlpha(Paint().apply { maskFilter = BlurMaskFilter(n * .025f, BlurMaskFilter.Blur.NORMAL) }, off)
        c.save(); c.translate(r.left, r.top); c.scale(r.width() / n, r.height() / n)
        p.color = 0x38000000; c.drawBitmap(shadow, off[0].toFloat(), off[1] + n * .025f, p)
        p.color = Color.WHITE; c.drawBitmap(layer, 0f, 0f, p)
        c.restore()
    }

    private fun layer(c: Canvas, r: RectF, d: Drawable?, grow: Float = .25f) {
        d ?: return
        val g = r.width() * grow
        d.setBounds((r.left - g).toInt(), (r.top - g).toInt(), ceil(r.right + g).toInt(), ceil(r.bottom + g).toInt())
        d.draw(c)
    }

    private fun flat(d: Drawable, n: Int = 96) = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888).also { d.setBounds(0, 0, n, n); d.draw(Canvas(it)) }

    private fun blank(d: Drawable?): Boolean {
        d ?: return true
        val px = IntArray(24 * 24); flat(d, 24).getPixels(px, 0, 24, 0, 0, 24, 24)
        return px.count { Color.alpha(it) > 40 } < 24
    }

    /** The icon's own colours, edge to edge. Old non-adaptive icons sit on a pale tile of their average colour. */
    private fun full(c: Canvas, r: RectF, d: Drawable) {
        if (d is AdaptiveIconDrawable) { c.drawColor(Color.WHITE); layer(c, r, d.background); layer(c, r, d.foreground) }
        else {
            val avg = Bitmap.createScaledBitmap(flat(d), 1, 1, true).getPixel(0, 0)
            fill(c, r, mix(alpha(avg, 255), Color.WHITE, .86f), mix(alpha(avg, 255), Color.WHITE, .66f)); layer(c, r, d, -.14f)
        }
    }

    private fun front(c: Canvas, r: RectF, d: Drawable, f: ColorFilter?) {
        val fg = if (d is AdaptiveIconDrawable) d.foreground else d
        val n = c.saveLayer(r, Paint().apply { colorFilter = f })
        if (d is AdaptiveIconDrawable && blank(fg)) { // the artwork is all in the background layer: show it as a badge
            c.clipPath(Path().apply { addCircle(r.centerX(), r.centerY(), r.width() * .31f, Path.Direction.CW) })
            layer(c, r, d.background, .02f); layer(c, r, fg, .02f); c.restoreToCount(n); return
        }
        layer(c, r, fg, if (d is AdaptiveIconDrawable) .25f else -.18f)
        c.restoreToCount(n)
    }

    /** One-colour version: the app's own monochrome layer, or its artwork reduced to light and dark. */
    private fun mono(c: Canvas, r: RectF, d: Drawable, tint: Int) {
        val m = (d as? AdaptiveIconDrawable)?.monochrome
        if (m != null) {
            val n = c.saveLayer(r, Paint().apply { colorFilter = PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN) })
            layer(c, r, m); c.restoreToCount(n)
        } else {
            val k = floatArrayOf(Color.red(tint) / 255f, Color.green(tint) / 255f, Color.blue(tint) / 255f)
            val lum = floatArrayOf(.26f, .52f, .12f)
            front(c, r, d, ColorMatrixColorFilter(FloatArray(20).also { a ->
                for (row in 0..2) { for (i in 0..2) a[row * 5 + i] = lum[i] * k[row]; a[row * 5 + 4] = 255 * k[row] * .12f }
                a[18] = .95f
            }))
        }
    }

    private fun bright(c: Int) = FloatArray(3).let { Color.colorToHSV(c, it); it[1] = min(it[1], .72f); it[2] = 1f; Color.HSVToColor(it) }
}

/** Draws in a 100 x 100 box. a = main colour, b = the colour behind it, for cut-outs and details. */
class Pen(private val c: Canvas, val a: Int, val b: Int) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private fun f(col: Int) = p.apply { style = Paint.Style.FILL; shader = null; color = col }
    private fun s(col: Int, w: Float) = f(col).apply { style = Paint.Style.STROKE; strokeWidth = w; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    val soft get() = alpha(a, Color.alpha(a) * 150 / 255)
    fun box(l: Float, t: Float, r: Float, b: Float, rad: Float, col: Int = a) = c.drawRoundRect(l, t, r, b, rad, rad, f(col))
    fun dot(x: Float, y: Float, r: Float, col: Int = a) = c.drawCircle(x, y, r, f(col))
    fun ring(x: Float, y: Float, r: Float, w: Float, col: Int = a) = c.drawCircle(x, y, r, s(col, w))
    fun line(x1: Float, y1: Float, x2: Float, y2: Float, w: Float, col: Int = a) = c.drawLine(x1, y1, x2, y2, s(col, w))
    fun arc(l: Float, t: Float, r: Float, b: Float, from: Float, sweep: Float, w: Float, col: Int = a) = c.drawArc(l, t, r, b, from, sweep, false, s(col, w))
    fun shape(col: Int = a, round: Float = 0f, make: Path.() -> Unit) {
        val path = Path().apply(make)
        c.drawPath(path, f(col))
        if (round > 0) c.drawPath(path, s(col, round))
    }
    fun cut(make: Pen.() -> Unit) { p.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR); make(); p.xfermode = null }
    fun turn(deg: Float, x: Float = 50f, y: Float = 50f, make: Pen.() -> Unit) { c.save(); c.rotate(deg, x, y); make(); c.restore() }
    fun text(t: String, x: Float, y: Float, size: Float, col: Int = a) = c.drawText(t, x, y, f(col).apply { textSize = size; textAlign = Paint.Align.CENTER; typeface = weight(700) })
}

enum class Glyph(val c1: Int, val c2: Int, private val match: String, val art: Pen.() -> Unit) {
    PHONE(0xFF5BE584.toInt(), 0xFF0FA958.toInt(), "dialer|incallui|\\.phone$", {
        turn(45f) {
            arc(23f, 12f, 77f, 66f, 24f, 132f, 12f)
            turn(-14f, 27f, 49f) { box(18f, 38f, 36f, 58f, 7f) }
            turn(14f, 73f, 49f) { box(64f, 38f, 82f, 58f, 7f) }
        }
    }),
    MESSAGE(0xFF5AB8FF.toInt(), 0xFF2563F5.toInt(), "samsung.android.messaging|apps.messaging|android.mms", {
        box(24f, 27f, 76f, 67f, 18f)
        shape(round = 2f) { moveTo(31f, 58f); lineTo(29f, 77f); lineTo(50f, 64f); close() }
        for (x in listOf(38f, 50f, 62f)) dot(x, 47f, 4f, if (Color.alpha(b) < 255) b else mix(b, Color.WHITE, .15f))
    }),
    CAMERA(0xFF5A6072.toInt(), 0xFF23262F.toInt(), "android.app.camera|GoogleCamera|android.camera", {
        shape(round = 5f) { moveTo(39f, 36f); lineTo(43f, 27f); lineTo(57f, 27f); lineTo(61f, 36f); close() }
        box(22f, 34f, 78f, 74f, 12f)
        dot(50f, 54f, 15f, b); ring(50f, 54f, 10f, 3f, soft); dot(50f, 54f, 5.5f, 0xFF4F9BFF.toInt()); dot(45f, 48f, 2.6f)
        dot(69f, 43f, 3f, 0xFFFFB340.toInt())
    }),
    GALLERY(0xFFFF8AC6.toInt(), 0xFFE0388D.toInt(), "gallery3d|gallery2|android.gallery", {
        box(23f, 27f, 77f, 73f, 12f)
        dot(62f, 41f, 6f, 0xFFFFB53E.toInt())
        shape(b, 4f) { moveTo(30f, 66f); lineTo(44f, 46f); lineTo(58f, 66f); close() }
        shape(mix(b, Color.WHITE, .35f), 4f) { moveTo(50f, 66f); lineTo(61f, 53f); lineTo(70f, 66f); close() }
    }),
    CLOCK(0xFF4A4F63.toInt(), 0xFF171920.toInt(), "clockpackage|deskclock", {
        dot(50f, 50f, 29f)
        for (i in 0 until 12) turn(i * 30f) { line(50f, 25.5f, 50f, if (i % 3 == 0) 30f else 27f, 2.2f, mix(b, a, .45f)) }
        line(50f, 50f, 39f, 40f, 5f, b); line(50f, 50f, 64f, 36f, 4f, b)
        line(50f, 50f, 50f, 69f, 2f, 0xFFFF6B3D.toInt()); dot(50f, 50f, 3.6f, 0xFFFF6B3D.toInt())
    }),
    CALENDAR(0xFFFF7B6B.toInt(), 0xFFE5383B.toInt(), "android.calendar|android.app.calendar", {
        box(24f, 25f, 76f, 77f, 12f)
        cut { box(24f, 36.5f, 76f, 39f, 0f) }
        line(38f, 20f, 38f, 29f, 5f); line(62f, 20f, 62f, 29f, 5f)
        text(LocalDate.now().dayOfMonth.toString(), 50f, 69f, 29f, b)
    }),
    SETTINGS(0xFFA9B1C4.toInt(), 0xFF596079.toInt(), "android.settings$", {
        shape(round = 3f) {
            val n = 8
            for (i in 0 until n) for ((k, r) in listOf(-.30f to 21f, -.17f to 28f, .17f to 28f, .30f to 21f)) {
                val t = (i + k) * 2 * PI.toFloat() / n - PI.toFloat() / 2
                val x = 50 + r * cos(t); val y = 50 + r * sin(t)
                if (isEmpty) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
        cut { dot(50f, 50f, 11.5f) }
        dot(50f, 50f, 5.5f, soft)
    }),
    BROWSER(0xFF8B7BFF.toInt(), 0xFF4A35D9.toInt(), "sbrowser|android.browser", {
        dot(50f, 50f, 21f)
        shape(b) { addOval(41f, 29f, 59f, 71f, Path.Direction.CW) }
        shape { addOval(44f, 29f, 56f, 71f, Path.Direction.CW) }
        line(31f, 50f, 69f, 50f, 3f, b)
        turn(-24f) { arc(16f, 40f, 84f, 60f, -28f, 236f, 5f) }
    }),
    CALCULATOR(0xFFFFB54A.toInt(), 0xFFF07A13.toInt(), "^com\\.(sec|samsung|google|android)\\..*calculator", {
        line(28f, 36f, 44f, 36f, 6f); line(36f, 28f, 36f, 44f, 6f)
        line(57f, 36f, 73f, 36f, 6f)
        line(30f, 59f, 42f, 71f, 6f); line(42f, 59f, 30f, 71f, 6f)
        line(57f, 60f, 73f, 60f, 6f); line(57f, 70f, 73f, 70f, 6f)
    }),
    CONTACTS(0xFFFFA06B.toInt(), 0xFFEB5A3C.toInt(), "app.contacts|android.contacts", {
        dot(50f, 38f, 13f)
        shape { addArc(25f, 55f, 75f, 101f, 180f, 180f); close() }
    }),
    FILES(0xFFFFD15C.toInt(), 0xFFF29D12.toInt(), "myfiles|documentsui|apps.nbu.files", {
        box(24f, 28f, 52f, 50f, 7f, soft); box(24f, 34f, 76f, 72f, 9f, soft)
        box(24f, 43f, 76f, 73f, 9f)
    }),
    MAIL(0xFF63C6FF.toInt(), 0xFF1B78E8.toInt(), "android.email", {
        box(22f, 30f, 78f, 71f, 10f)
        shape(b.let { alpha(it, 90) }) { moveTo(24f, 34f); lineTo(50f, 58f); lineTo(76f, 34f); lineTo(76f, 38f); lineTo(50f, 62f); lineTo(24f, 38f); close() }
    }),
    MUSIC(0xFFFF6FA3.toInt(), 0xFFD6246E.toInt(), "app.music|android.music", {
        shape(round = 3f) { moveTo(41f, 34f); lineTo(70f, 27f); lineTo(70f, 36f); lineTo(41f, 43f); close() }
        line(41f, 36f, 41f, 67f, 5f); line(70f, 30f, 70f, 60f, 5f)
        dot(34f, 67f, 9.5f); dot(63f, 60f, 9.5f)
    }),
    STORE(0xFF6BE0D0.toInt(), 0xFF0E9C94.toInt(), "samsungapps", {
        arc(38f, 22f, 62f, 50f, 180f, 180f, 5f)
        box(26f, 37f, 74f, 76f, 11f)
        shape(b, 3f) { moveTo(45f, 48f); lineTo(59f, 56.5f); lineTo(45f, 65f); close() }
    }),
    NOTES(0xFFFFDF70.toInt(), 0xFFF5B21A.toInt(), "samsung.android.app.notes", {
        box(27f, 22f, 73f, 78f, 9f)
        for ((y, x) in listOf(36f to 62f, 47f to 62f, 58f to 50f)) line(38f, y, x, y, 4f, alpha(b, 170))
        turn(40f, 66f, 64f) { box(62f, 45f, 70f, 74f, 2f, 0xFFFF7A4D.toInt()); shape(0xFF3A3D48.toInt()) { moveTo(62f, 75f); lineTo(70f, 75f); lineTo(66f, 83f); close() } }
    }),
    WEATHER(0xFF6CC4FF.toInt(), 0xFF2D7FF0.toInt(), "daemonapp|(samsung|sec|google).*weather", {
        dot(61f, 40f, 14f, 0xFFFFCB45.toInt())
        dot(40f, 57f, 13f); dot(56f, 54f, 15f); box(27f, 55f, 78f, 72f, 8.5f)
    }),
    RECORDER(0xFFFF7D7D.toInt(), 0xFFD92D45.toInt(), "voicenote|soundrecorder|apps.recorder", {
        listOf(12f, 28f, 46f, 22f, 36f, 14f).forEachIndexed { i, h -> line(25f + i * 10, 50 - h / 2, 25f + i * 10, 50 + h / 2, 5f) }
    }),
    HEALTH(0xFF62E6B0.toInt(), 0xFF12A87B.toInt(), "shealth", {
        shape(round = 4f) { moveTo(50f, 72f); cubicTo(16f, 48f, 28f, 26f, 40f, 28f); cubicTo(46f, 29f, 50f, 36f, 50f, 38f); cubicTo(50f, 36f, 54f, 29f, 60f, 28f); cubicTo(72f, 26f, 84f, 48f, 50f, 72f); close() }
        line(30f, 50f, 42f, 50f, 3.6f, b); line(42f, 50f, 47f, 41f, 3.6f, b); line(47f, 41f, 53f, 59f, 3.6f, b); line(53f, 59f, 58f, 50f, 3.6f, b); line(58f, 50f, 70f, 50f, 3.6f, b)
    }),
    REMINDER(0xFF7FA8FF.toInt(), 0xFF3F5BE0.toInt(), "app.reminder", {
        shape(round = 4f) { moveTo(31f, 62f); cubicTo(36f, 57f, 35f, 50f, 35f, 45f); cubicTo(35f, 24f, 65f, 24f, 65f, 45f); cubicTo(65f, 50f, 64f, 57f, 69f, 62f); close() }
        line(50f, 25f, 50f, 29f, 6f); arc(43f, 62f, 57f, 76f, 20f, 140f, 5f)
        dot(67f, 33f, 8f, 0xFFFF6B5E.toInt())
    }),
    WALLET(0xFF6E7BFF.toInt(), 0xFF2B2FA8.toInt(), "android.spay", {
        box(27f, 27f, 69f, 50f, 6f, 0xFFFFC55C.toInt()); box(25f, 33f, 73f, 56f, 6f, 0xFF5BE3B0.toInt())
        box(23f, 40f, 77f, 74f, 9f); box(60f, 51f, 80f, 63f, 6f, b); dot(67f, 57f, 2.6f)
    }),
    WATCH(0xFF7D8699.toInt(), 0xFF333A4C.toInt(), "watchmanager", {
        box(39f, 20f, 61f, 80f, 6f, soft); dot(50f, 50f, 22f); dot(50f, 50f, 17f, b)
        line(50f, 50f, 50f, 40f, 3.4f); line(50f, 50f, 57f, 54f, 3.4f)
    }),
    GAME(0xFFB07CFF.toInt(), 0xFF6A2BD9.toInt(), "game.gamehome|gametools", {
        shape(round = 6f) { moveTo(34f, 37f); lineTo(66f, 37f); cubicTo(76f, 37f, 80f, 66f, 73f, 68f); cubicTo(67f, 69f, 64f, 60f, 60f, 60f); lineTo(40f, 60f); cubicTo(36f, 60f, 33f, 69f, 27f, 68f); cubicTo(20f, 66f, 24f, 37f, 34f, 37f); close() }
        line(38f, 43f, 38f, 53f, 4f, b); line(33f, 48f, 43f, 48f, 4f, b); dot(60f, 45f, 3f, b); dot(66f, 51f, 3f, b)
    }),
    VIDEO(0xFFFF8F6B.toInt(), 0xFFD63A55.toInt(), "samsung.android.video|android.app.videoplayer", {
        box(22f, 30f, 78f, 70f, 11f); shape(b, 4f) { moveTo(44f, 41f); lineTo(60f, 50f); lineTo(44f, 59f); close() }
    }),
    HOME(0xFF5CC8F2.toInt(), 0xFF1C6FD1.toInt(), "oneconnect", {
        shape(round = 6f) { moveTo(27f, 48f); lineTo(50f, 28f); lineTo(73f, 48f); close() }
        box(32f, 44f, 68f, 74f, 6f); box(44f, 55f, 56f, 74f, 3f, b)
    }),
    TIPS(0xFFFFD257.toInt(), 0xFFF08A1D.toInt(), "app.tips", {
        dot(50f, 43f, 18f); box(41f, 54f, 59f, 67f, 5f); line(44f, 73f, 56f, 73f, 5f, soft); line(50f, 45f, 50f, 58f, 3.4f, b); line(44f, 43f, 50f, 47f, 3.4f, b); line(56f, 43f, 50f, 47f, 3.4f, b)
    });

    private val re by lazy { Regex(match) }
    companion object { fun of(pkg: String): Glyph? = entries.firstOrNull { it.re.containsMatchIn(pkg) } }
}
