package com.tarik.lumen

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import android.view.animation.OvershootInterpolator
import kotlin.math.min

/** Icon plus label. [ink] is the label colour; null means "readable on the wallpaper". Used on pages, in the dock, folders, drawer and search. */
@SuppressLint("ViewConstructor")
class Cell(private val act: Main, private val ink: Int? = null) : View(act) {
    var key = ""; private set
    private var icon: Bitmap? = null
    private var folder: List<String>? = null
    private var mini = arrayOfNulls<Bitmap>(4)
    private var label = ""
    private var cut: String? = null
    var showLabel = true
    private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val ip = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private var tile: Path? = null

    init { isClickable = true; isHapticFeedbackEnabled = true; style() }

    private fun style() {
        tp.textSize = 12f * resources.displayMetrics.scaledDensity
        tp.color = ink ?: act.wallText
        if (ink == null && act.wallText == Color.WHITE) tp.setShadowLayer(act.look.d * 2.5f, 0f, act.look.d, 0x99000000.toInt()) else tp.clearShadowLayer()
        tp.typeface = weight(500)
    }

    fun app(key: String, name: String? = null) {
        this.key = key; folder = null; icon = act.repo.peek(key)
        setLabel(name ?: act.repo[key]?.label ?: "")
        if (icon == null) act.repo.icon(key) { if (this.key == key) { icon = it; invalidate() } }
        invalidate()
    }

    fun folder(name: String, kids: List<String>) {
        key = ""; icon = null; folder = kids; setLabel(name.ifEmpty { "Folder" }); mini = arrayOfNulls(4)
        kids.take(4).forEachIndexed { i, k -> act.repo.icon(k) { if (folder === kids) { mini[i] = it; invalidate() } } }
        invalidate()
    }

    private fun setLabel(s: String) { label = s; cut = null; contentDescription = s }
    /** Re-read theme, size and icons after a settings change. */
    fun reload(name: String? = null) { style(); tile = null; cut = null; requestLayout(); folder?.let { folder(label, it) } ?: app(key, name) }

    private val size get() = min(act.look.dp(act.store.iconDp), width).toFloat()
    private fun top(): Float {
        val text = if (showLabel) tp.textSize * 1.5f else 0f
        return ((height - size - text) / 2).coerceAtLeast(0f)
    }
    /** The icon's square in this view. */
    fun iconRect() = RectF((width - size) / 2, top(), (width + size) / 2, top() + size)

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { cut = null; tile = null; pivotX = w / 2f; pivotY = top() + size / 2 }

    override fun onDraw(c: Canvas) {
        val r = iconRect()
        val f = folder
        if (f != null) {
            val t = tile ?: Icons.outline(act.store.shape, RectF(r).apply { inset(size * .05f, size * .05f) }).also { tile = it }
            ip.style = Paint.Style.FILL; ip.color = if (ink == null) 0x52FFFFFF else act.look.field; c.drawPath(t, ip)
            ip.style = Paint.Style.STROKE; ip.strokeWidth = act.look.d; ip.color = 0x5CFFFFFF; c.drawPath(t, ip); ip.color = Color.WHITE
            val s = size * .33f; val gap = size * .045f
            for (i in 0 until min(4, f.size)) mini[i]?.let {
                val x = r.centerX() + if (i % 2 == 0) -s - gap / 2 else gap / 2
                val y = r.centerY() + if (i < 2) -s - gap / 2 else gap / 2
                c.drawBitmap(it, null, RectF(x, y, x + s, y + s), ip)
            }
        } else icon?.let { c.drawBitmap(it, null, r, ip) }
        if (act.store.sp.getBoolean("dots", true) && Dots.has(act, f ?: listOf(key))) {
            ip.style = Paint.Style.FILL; ip.color = Color.WHITE; c.drawCircle(r.right - size * .1f, r.top + size * .1f, size * .105f, ip)
            ip.color = 0xFFFF4D4F.toInt(); c.drawCircle(r.right - size * .1f, r.top + size * .1f, size * .08f, ip); ip.color = Color.WHITE
        }
        if (showLabel) {
            val s = cut ?: TextUtils.ellipsize(label, tp, width - act.look.d * 6, TextUtils.TruncateAt.END).toString().also { cut = it }
            c.drawText(s, width / 2f, r.bottom + tp.textSize * 1.25f, tp)
        }
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        val to = if (isPressed) .9f else 1f
        if (scaleX != to) animate().scaleX(to).scaleY(to).setDuration(if (isPressed) 90 else 260).setInterpolator(if (isPressed) null else OvershootInterpolator(2.5f)).start()
    }

    /** Just the icon, for dragging and launch animations. */
    fun snapshot(): Bitmap {
        val r = iconRect()
        val b = Bitmap.createBitmap(maxOf(1, r.width().toInt()), maxOf(1, r.height().toInt()), Bitmap.Config.ARGB_8888)
        val l = showLabel; showLabel = false
        val r2 = iconRect()
        Canvas(b).let { it.translate(-r2.left, -r2.top); draw(it) }
        showLabel = l; tile = null
        return b
    }
}
