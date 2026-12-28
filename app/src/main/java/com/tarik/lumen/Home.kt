package com.tarik.lumen

import android.annotation.SuppressLint
import android.app.WallpaperManager
import android.appwidget.AppWidgetHostView
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.OverScroller
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/** One home page: a plain grid. On the inner screen the middle gutter keeps icons off the fold. */
@SuppressLint("ViewConstructor")
class Page(private val act: Main) : ViewGroup(act) {
    private val side = act.look.dp(10)
    private val fold get() = if (act.inner && act.layout.cols % 2 == 0) act.look.dp(24) else 0
    val cw get() = (width - side * 2 - fold) / act.layout.cols.toFloat()
    val ch get() = height / act.layout.rows.toFloat()
    var hint: Rect? = null; set(v) { if (field != v) { field = v; invalidate() } }
    private val hp = Paint(Paint.ANTI_ALIAS_FLAG)

    init { setWillNotDraw(false); clipChildren = false }

    fun rect(x: Int, y: Int, w: Int = 1, h: Int = 1): Rect {
        val half = act.layout.cols / 2
        fun left(c: Int) = side + c * cw + if (c >= half) fold else 0
        return Rect(left(x).toInt(), (y * ch).toInt(), (left(x + w - 1) + cw).toInt(), ((y + h) * ch).toInt())
    }
    fun column(px: Float): Int { val g = if (px > width / 2f) fold else 0; return ((px - side - g) / cw).toInt().coerceIn(0, act.layout.cols - 1) }
    fun row(py: Float) = (py / ch).toInt().coerceIn(0, act.layout.rows - 1)

    override fun onMeasure(ws: Int, hs: Int) {
        val nw = MeasureSpec.getSize(ws); val nh = MeasureSpec.getSize(hs)
        setMeasuredDimension(nw, nh)
        val cols = act.layout.cols; val cellW = (nw - side * 2 - fold) / cols.toFloat(); val cellH = nh / act.layout.rows.toFloat()
        for (n in 0 until childCount) getChildAt(n).let { v ->
            val i = v.tag as Item
            val over = i.x < cols / 2 && i.x + i.w > cols / 2
            v.measure(MeasureSpec.makeMeasureSpec((cellW * i.w).toInt() + if (over) fold else 0, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec((cellH * i.h).toInt(), MeasureSpec.EXACTLY))
        }
    }

    override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (n in 0 until childCount) getChildAt(n).let { v ->
            val i = v.tag as Item; val q = rect(i.x, i.y, i.w, i.h)
            v.layout(q.left, q.top, q.left + v.measuredWidth, q.top + v.measuredHeight)
            if (v is AppWidgetHostView) v.updateAppWidgetSize(null, (v.measuredWidth / act.look.d).toInt(), (v.measuredHeight / act.look.d).toInt(), (v.measuredWidth / act.look.d).toInt(), (v.measuredHeight / act.look.d).toInt())
        }
    }

    override fun onDraw(c: Canvas) {
        val h = hint ?: return
        val r = RectF(h).apply { inset(act.look.d * 5, act.look.d * 5) }; val rad = act.look.d * 22
        hp.style = Paint.Style.FILL; hp.color = 0x2EFFFFFF; c.drawRoundRect(r, rad, rad, hp)
        hp.style = Paint.Style.STROKE; hp.strokeWidth = act.look.d * 1.5f; hp.color = 0x8CFFFFFF.toInt(); c.drawRoundRect(r, rad, rad, hp)
    }
}

@SuppressLint("ViewConstructor")
class Workspace(private val act: Main) : ViewGroup(act) {
    val views = IdentityHashMap<Item, View>()
    private val scroller = OverScroller(act) { t -> val u = t - 1; u * u * u * u * u + 1 }
    private val wall = WallpaperManager.getInstance(act)
    var page = 0; private set
    val current get() = getChildAt(page.coerceIn(0, childCount - 1)) as Page
    var extra = false

    init { clipChildren = false; clipToPadding = false }

    /** Match pages and views to the layout, reusing every view that already exists. */
    fun sync() {
        val l = act.layout
        val want = l.pages + if (extra) 1 else 0
        while (childCount < want) addView(Page(act))
        while (childCount > want) { (getChildAt(childCount - 1) as Page).removeAllViews(); removeViewAt(childCount - 1) }
        views.keys.filter { k -> l.items.none { it === k } }.forEach { k -> views.remove(k)?.let { (it.parent as? ViewGroup)?.removeView(it) } }
        for (i in l.items) if (i.page >= 0) {
            val v = views.getOrPut(i) { act.viewFor(i) }
            if (v is Cell) act.fillCell(v, i)
            val p = getChildAt(i.page) as Page
            if (v.parent !== p) { (v.parent as? ViewGroup)?.removeView(v); p.addView(v) }
            v.requestLayout()
        } else views.remove(i)?.let { (it.parent as? ViewGroup)?.removeView(it) }
        if (page >= childCount) snap(childCount - 1)
        effects()
    }

    fun clear() { for (n in 0 until childCount) (getChildAt(n) as Page).removeAllViews(); removeAllViews(); views.clear(); page = 0; scrollTo(0, 0) }

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h))
        for (n in 0 until childCount) getChildAt(n).measure(MeasureSpec.makeMeasureSpec(measuredWidth, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(measuredHeight, MeasureSpec.EXACTLY))
    }
    override fun onLayout(c: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (n in 0 until childCount) getChildAt(n).layout(n * width, 0, (n + 1) * width, height)
        if (c) { scroller.abortAnimation(); scrollTo(page * width, 0) }
    }

    /** While moving, each page is one GPU texture, so fades and scales cost nothing. */
    private var moving = false; set(v) { if (field != v) { field = v; for (n in 0 until childCount) getChildAt(n).setLayerType(if (v) LAYER_TYPE_HARDWARE else LAYER_TYPE_NONE, null) } }

    fun halt() { if (!scroller.isFinished) scroller.abortAnimation() }
    fun drag(from: Int, dx: Float) {
        moving = true
        val max = (childCount - 1) * width; val raw = from - dx
        scrollTo((if (raw < 0) raw * .3f else if (raw > max) max + (raw - max) * .3f else raw).toInt(), 0)
    }
    fun release(v: Float) {
        val at = scrollX / width.toFloat()
        snap(if (abs(v) > act.look.d * 280) (if (v < 0) kotlin.math.floor(at).toInt() + 1 else kotlin.math.ceil(at).toInt() - 1) else at.roundToInt(), v)
    }
    fun snap(to: Int, v: Float = 0f) {
        page = to.coerceIn(0, maxOf(0, childCount - 1))
        val dx = page * width - scrollX
        val ms = if (v == 0f) 420 else (420 - min(180f, abs(v) / act.look.d / 18)).toInt()
        moving = dx != 0
        scroller.startScroll(scrollX, 0, dx, 0, ms); postInvalidateOnAnimation()
    }
    override fun computeScroll() { if (scroller.computeScrollOffset()) { scrollTo(scroller.currX, 0); postInvalidateOnAnimation() } else moving = false }

    override fun onScrollChanged(l: Int, t: Int, ol: Int, ot: Int) {
        effects()
        act.root.dots.at = scrollX / maxOf(1f, width.toFloat())
        if (childCount > 1) windowToken?.let { wall.setWallpaperOffsets(it, (scrollX / ((childCount - 1f) * width)).coerceIn(0f, 1f), .5f) }
    }

    private fun effects() {
        if (width == 0) return
        for (n in 0 until childCount) getChildAt(n).let { v ->
            val o = (n * width - scrollX) / width.toFloat(); val a = abs(o)
            v.visibility = if (a < 1.02f) VISIBLE else INVISIBLE
            if (a >= 1.02f) return@let
            v.translationX = 0f; v.rotationY = 0f; v.scaleX = 1f; v.scaleY = 1f; v.alpha = 1f
            when (act.store.fx) {
                Fx.SLIDE -> {}
                Fx.DEPTH -> { v.scaleX = 1 - .14f * a; v.scaleY = v.scaleX; v.alpha = 1 - .7f * a }
                Fx.TILT -> { v.cameraDistance = act.look.d * 9000; v.pivotX = if (o < 0) width.toFloat() else 0f; v.rotationY = 32 * o; v.alpha = 1 - .5f * a }
                Fx.FADE -> { v.translationX = -o * width * .82f; v.alpha = (1 - 1.8f * a).coerceAtLeast(0f) }
            }
            if (act.store.fx != Fx.TILT) v.pivotX = width / 2f
        }
    }

    fun itemAt(x: Float, y: Float): Item? {
        if (y < 0 || y > height) return null
        val p = current
        for (n in p.childCount - 1 downTo 0) p.getChildAt(n).let { if (x >= it.left && x < it.right && y >= it.top && y < it.bottom) return it.tag as Item }
        return null
    }
}

@SuppressLint("ViewConstructor")
class Dock(private val act: Main) : ViewGroup(act) {
    val views = IdentityHashMap<Item, View>()
    val cap get() = if (act.inner) 9 else 5
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    var gap = -1; set(v) { if (field != v) { field = v; requestLayout(); invalidate() } }
    private val slots get() = childCount + if (gap >= 0) 1 else 0
    private val cw get() = min(width / maxOf(1, maxOf(slots, 4)).toFloat(), act.look.dp(act.store.iconDp + 26).toFloat())
    private val left0 get() = (width - cw * slots) / 2
    init { setWillNotDraw(false) }

    fun sync() {
        val d = act.layout.dock
        views.keys.filter { k -> d.none { it === k } }.forEach { views.remove(it) }
        removeAllViews()
        d.forEach { i -> addView(views.getOrPut(i) { act.viewFor(i) }.also { act.fillCell(it as Cell, i); it.showLabel = false }) }
        invalidate()
    }
    fun index(x: Float) = ((x - left0) / cw).toInt().coerceIn(0, childCount)
    fun itemAt(x: Float) = getChildAt(((x - left0) / cw).let { if (it < 0) -1 else it.toInt() })?.tag as Item?

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h))
    override fun onLayout(c: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (n in 0 until childCount) {
            val x = left0 + cw * (n + if (gap in 0..n) 1 else 0)
            getChildAt(n).let { it.measure(MeasureSpec.makeMeasureSpec(cw.toInt(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)); it.layout(x.toInt(), 0, (x + cw).toInt(), height) }
        }
    }
    override fun onDraw(c: Canvas) {
        if (slots == 0) return
        val d = act.look.d; val m = d * 6
        val r = RectF(left0 - m, 0f, left0 + cw * slots + m, height.toFloat()).apply { left = left.coerceAtLeast(d); right = right.coerceAtMost(width - d) }
        val rad = d * 30
        p.style = Paint.Style.FILL; p.shader = LinearGradient(0f, 0f, 0f, height.toFloat(), 0x42FFFFFF, 0x24FFFFFF, Shader.TileMode.CLAMP); c.drawRoundRect(r, rad, rad, p)
        r.inset(d / 2, d / 2); p.style = Paint.Style.STROKE; p.strokeWidth = d; p.shader = LinearGradient(0f, 0f, 0f, height.toFloat(), 0x80FFFFFF.toInt(), 0x1FFFFFFF, Shader.TileMode.CLAMP); c.drawRoundRect(r, rad, rad, p)
    }
}

@SuppressLint("ViewConstructor")
class PageDots(private val act: Main) : View(act) {
    var at = 0f; set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        val n = act.root.work.childCount; if (n < 2) return
        val d = act.look.d; val step = d * 13; var x = width / 2f - (n - 1) * step / 2
        for (i in 0 until n) {
            val k = (1 - abs(at - i)).coerceIn(0f, 1f)
            p.color = alpha(act.wallText, (90 + 165 * k).toInt())
            val w = d * (3 + 5 * k); c.drawRoundRect(x - w, height / 2f - d * 3, x + w, height / 2f + d * 3, d * 3, d * 3, p); x += step
        }
    }
}

/** An item in the hand. [origin] is null when it came from the drawer or a folder. */
class Drag(val item: Item, val origin: Spot?, val cell: View, val ox: Float, val oy: Float, val folder: Item? = null) {
    var live = false; var ghost: View? = null; var target: (() -> Unit)? = null
    var tx = 0f; var ty = 0f; var edgeAt = 0L
}

fun dist(ax: Float, ay: Float, bx: Float, by: Float) = hypot(ax - bx, ay - by)
fun MotionEvent.cancelled(): MotionEvent = MotionEvent.obtain(this).apply { action = MotionEvent.ACTION_CANCEL }
