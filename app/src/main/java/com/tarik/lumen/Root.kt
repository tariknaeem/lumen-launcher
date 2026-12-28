package com.tarik.lumen

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.graphics.*
import android.os.SystemClock
import android.view.*
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/** Everything on screen, and the only place that decides what a touch means. */
@SuppressLint("ViewConstructor")
class Root(private val act: Main) : FrameLayout(act) {
    private val look get() = act.look
    private val shade = View(act)
    lateinit var dots: PageDots; private set
    lateinit var work: Workspace; private set
    lateinit var dock: Dock; private set
    lateinit var drawer: Drawer; private set
    private var bar: LinearLayout? = null
    var overlay: Overlay? = null; private set
    var insetTop = 0; private set
    var insetBottom = 0; private set
    private var insetSide = 0

    /** 0 = home, 1 = app drawer fully open. */
    var open = 0f; private set
    private var settle: ValueAnimator? = null
    private val ease = PathInterpolator(.2f, .9f, .25f, 1f)

    private val slop = ViewConfiguration.get(act).scaledTouchSlop
    private enum class Mode { NONE, PAGES, DRAWER, DOWN, DEAD }
    private var mode = Mode.NONE
    private var x0 = 0f; private var y0 = 0f; private var scroll0 = 0; private var open0 = 0f
    private var lastX = 0f; private var lastY = 0f
    private var vt: VelocityTracker? = null
    private var tapAt = 0L
    private var drag: Drag? = null
    val dragging get() = drag?.live == true

    fun build() {
        removeAllViews()
        dots = PageDots(act); work = Workspace(act); dock = Dock(act); drawer = Drawer(act)
        clipChildren = false
        addView(shade, LayoutParams(-1, -1)); addView(work, LayoutParams(-1, -1)); addView(dots, LayoutParams(-1, look.dp(18), Gravity.BOTTOM))
        addView(dock, LayoutParams(-1, 0, Gravity.BOTTOM)); addView(drawer, LayoutParams(-1, -1))
        place(); setOpen(0f)
        setOnApplyWindowInsetsListener { _, i ->
            val s = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            if (s.top != insetTop || s.bottom != insetBottom || maxOf(s.left, s.right) != insetSide) { insetTop = s.top; insetBottom = s.bottom; insetSide = maxOf(s.left, s.right); place() }
            drawer.pad(insetTop, maxOf(s.bottom, i.getInsets(WindowInsets.Type.ime()).bottom), insetSide)
            i
        }
        requestApplyInsets()
    }

    /** Position the fixed parts for the current insets and icon size. */
    fun place() {
        val dh = look.dp(act.store.iconDp + 24); val foot = insetBottom + look.dp(8)
        (dock.layoutParams as LayoutParams).apply { height = dh; bottomMargin = foot; leftMargin = look.dp(10) + insetSide; rightMargin = leftMargin }
        (dots.layoutParams as LayoutParams).bottomMargin = foot + dh + look.dp(4)
        (work.layoutParams as LayoutParams).apply { topMargin = insetTop + look.dp(6); bottomMargin = foot + dh + look.dp(24); leftMargin = insetSide; rightMargin = insetSide }
        drawer.pad(insetTop, insetBottom, insetSide)
        requestLayout()
    }

    // ---- drawer -------------------------------------------------------------------------------------------------

    private fun setOpen(v: Float) {
        open = v.coerceIn(0f, 1f)
        val shut = open == 0f
        if (drawer.visibility == VISIBLE == shut) { drawer.visibility = if (shut) INVISIBLE else VISIBLE; if (shut) drawer.reset() }
        val layer = if (open > 0f && open < 1f) LAYER_TYPE_HARDWARE else LAYER_TYPE_NONE
        if (drawer.layerType != layer) for (v2 in listOf(work, dock, drawer)) v2.setLayerType(layer, null)
        drawer.alpha = ((open - .15f) / .6f).coerceIn(0f, 1f); drawer.translationY = (1 - open) * height * .22f
        val home = (1 - open * 1.8f).coerceIn(0f, 1f); val k = 1 - .07f * open
        for (v2 in listOf(work, dock, dots)) { v2.alpha = home; v2.scaleX = k; v2.scaleY = k; v2.visibility = if (home == 0f) INVISIBLE else VISIBLE }
        paintShade()
        act.blur(open)
    }
    fun paintShade() {
        val dim = act.store.dim * 255 / 100
        val full = (if (act.canBlur) 0x9E0B0D14 else 0xF00F1118).toInt()
        shade.setBackgroundColor(mix(alpha(if (open > 0) full else 0, dim), full, open))
    }
    fun glide(to: Float, ms: Long = 300) {
        settle?.cancel()
        if (open == to) { setOpen(to); return }
        settle = ValueAnimator.ofFloat(open, to).apply { duration = ms; interpolator = ease; addUpdateListener { setOpen(it.animatedValue as Float) }; start() }
    }
    fun openSearch() { glide(1f); drawer.focus() }

    // ---- overlays -----------------------------------------------------------------------------------------------

    fun show(o: Overlay) {
        close(true); overlay = o
        addView(o, LayoutParams(-1, -1)); o.enter()
        if (o.fadeHome) for (v in listOf(work, dock, dots)) v.animate().alpha(.12f).setDuration(180).start()
    }
    fun close(now: Boolean = false) {
        val o = overlay ?: return
        overlay = null; o.onClose?.invoke()
        if (o.fadeHome && open == 0f) for (v in listOf(work, dock, dots)) v.animate().alpha(1f).setDuration(160).start()
        o.isEnabled = false
        if (now) removeView(o) else o.leave { removeView(o) }
    }
    /** Back or Home. True when something was closed. */
    fun back(): Boolean = when {
        overlay != null -> { close(); true }
        open > 0f -> { glide(0f, 220); true }
        else -> false
    }

    // ---- touch --------------------------------------------------------------------------------------------------

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        lastX = e.x; lastY = e.y
        val d = drag ?: return super.dispatchTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> { if (!d.live && dist(e.x, e.y, x0, y0) > slop * 1.4f) begin(d); if (d.live) move(d) }
            MotionEvent.ACTION_UP -> { if (d.live) drop(d, true); drag = null }
            MotionEvent.ACTION_CANCEL -> { if (d.live) drop(d, false); drag = null }
        }
        return true
    }

    private val press = Runnable {
        if (overlay != null || open > 0f || mode != Mode.NONE) return@Runnable
        val inDock = lastY >= dock.top
        val item = if (inDock) dock.itemAt(lastX - dock.left) else work.itemAt(lastX - work.left, lastY - work.top)
        val view = item?.let { if (inDock) dock.views[it] else work.views[it] }
        if (item != null && view != null) hold(item, view, Spot(item.page, item.x, item.y))
        else { performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); mode = Mode.DEAD; act.homeMenu() }
    }

    override fun onInterceptTouchEvent(e: MotionEvent) = overlay == null && track(e)
    override fun onTouchEvent(e: MotionEvent): Boolean { if (overlay == null) track(e); return true }

    private fun canScroll(v: View, dx: Int, dy: Int, x: Float, y: Float): Boolean {
        if (v is ViewGroup) for (n in v.childCount - 1 downTo 0) v.getChildAt(n).let {
            val cx = x + v.scrollX - it.left; val cy = y + v.scrollY - it.top
            if (it.visibility == VISIBLE && cx >= 0 && cy >= 0 && cx < it.width && cy < it.height && canScroll(it, dx, dy, cx, cy)) return true
        }
        return (dy != 0 && v.canScrollVertically(dy)) || (dx != 0 && v.canScrollHorizontally(dx))
    }
    private fun widgetScrolls(dx: Int, dy: Int): Boolean {
        val i = work.itemAt(x0 - work.left, y0 - work.top)?.takeIf { it.kind == Kind.WIDGET } ?: return false
        val v = work.views[i] ?: return false
        return canScroll(v, dx, dy, x0 - work.left - v.left, y0 - work.top - v.top)
    }

    private fun track(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                x0 = e.x; y0 = e.y; mode = Mode.NONE; scroll0 = work.scrollX; open0 = open
                work.halt(); vt?.recycle(); vt = VelocityTracker.obtain().apply { addMovement(e) }
                removeCallbacks(press); if (open == 0f) postDelayed(press, 380)
            }
            MotionEvent.ACTION_POINTER_DOWN -> removeCallbacks(press)
            MotionEvent.ACTION_MOVE -> {
                vt?.addMovement(e)
                val dx = e.x - x0; val dy = e.y - y0
                if (mode == Mode.NONE && (abs(dx) > slop || abs(dy) > slop)) {
                    removeCallbacks(press)
                    mode = when {
                        open > 0f -> if (dy > slop && dy > abs(dx) && drawer.atTop(x0, y0)) Mode.DRAWER else Mode.NONE
                        abs(dx) > abs(dy) -> if (widgetScrolls(if (dx < 0) 1 else -1, 0)) Mode.NONE else Mode.PAGES
                        widgetScrolls(0, if (dy < 0) 1 else -1) -> Mode.NONE
                        dy < 0 -> Mode.DRAWER
                        else -> Mode.DOWN
                    }
                    if (mode != Mode.NONE) { x0 = e.x; y0 = e.y; settle?.cancel(); open0 = open }
                }
                when (mode) {
                    Mode.PAGES -> work.drag(scroll0, e.x - x0)
                    Mode.DRAWER -> setOpen(open0 - (e.y - y0) / (height * .5f))
                    Mode.DOWN -> if (e.y - y0 > look.d * 24) { mode = Mode.DEAD; act.shadeDown() }
                    else -> {}
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(press)
                val v = vt; vt = null
                v?.computeCurrentVelocity(1000)
                val vx = v?.xVelocity ?: 0f; val vy = v?.yVelocity ?: 0f
                v?.recycle()
                when (mode) {
                    Mode.PAGES -> work.release(vx)
                    Mode.DRAWER -> { val up = if (abs(vy) > look.d * 300) vy < 0 else open > .5f; if (!up) drawer.hideKeys(); glide(if (up) 1f else 0f) }
                    Mode.NONE -> if (open == 0f && work.scrollX % maxOf(1, work.width) != 0) work.release(0f)
                    else -> {}
                }
                if (mode != Mode.NONE) { mode = Mode.NONE; return true }
            }
        }
        return mode != Mode.NONE
    }

    // ---- drag and drop ------------------------------------------------------------------------------------------

    /** Long press on an item: show its menu, and let the same finger pick it up. */
    fun hold(item: Item, view: View, origin: Spot?, folder: Item? = null) {
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        removeCallbacks(press)
        MotionEvent.obtain(0, SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, lastX, lastY, 0).let { super.dispatchTouchEvent(it); it.recycle() }
        mode = Mode.NONE; x0 = lastX; y0 = lastY
        val at = where(view)
        val icon = (view as? Cell)?.iconRect() ?: RectF(0f, 0f, view.width.toFloat(), view.height.toFloat())
        drag = Drag(item, origin, view, lastX - at.left - icon.left, lastY - at.top - icon.top, folder)
        act.itemMenu(item, RectF(icon).apply { offset(at.left, at.top) }, origin, folder)
    }

    fun where(v: View): RectF {
        val a = IntArray(2); val b = IntArray(2); v.getLocationInWindow(a); getLocationInWindow(b)
        return RectF((a[0] - b[0]).toFloat(), (a[1] - b[1]).toFloat(), (a[0] - b[0] + v.width).toFloat(), (a[1] - b[1] + v.height).toFloat())
    }

    private fun begin(d: Drag) {
        d.live = true
        val pic = if (d.cell is Cell) d.cell.snapshot() else Bitmap.createBitmap(maxOf(1, d.cell.width), maxOf(1, d.cell.height), Bitmap.Config.ARGB_8888).also { d.cell.draw(Canvas(it)) }
        close(true)
        if (open > 0f) { drawer.hideKeys(); glide(0f, 220) }
        act.layout.items.removeAll { it === d.item }
        work.extra = true; work.sync(); dock.sync()
        d.ghost = ImageView(act).apply { setImageBitmap(pic); elevation = look.d * 12; outlineProvider = null }.also {
            addView(it, LayoutParams(pic.width, pic.height)); it.animate().scaleX(1.12f).scaleY(1.12f).setDuration(140).start()
        }
        val app = d.item.kind == Kind.APP && act.canUninstall(d.item.key)
        bar = LinearLayout(act).apply {
            gravity = Gravity.CENTER
            for (t in listOfNotNull(if (d.origin != null) "Remove" else "Cancel", if (app) "Uninstall" else null)) addView(TextView(act).apply {
                text = t; textSize = 14f; setTextColor(Color.WHITE); typeface = weight(600); gravity = Gravity.CENTER; background = look.box(0xCC1B1D25.toInt(), 24, 0x33FFFFFF)
            }, LinearLayout.LayoutParams(0, look.dp(46), 1f).apply { setMargins(look.dp(6), 0, look.dp(6), 0) })
            alpha = 0f; animate().alpha(1f).setDuration(160).start()
        }.also { addView(it, LayoutParams(-1, look.dp(56), Gravity.TOP).apply { topMargin = insetTop; leftMargin = look.dp(10); rightMargin = look.dp(10) }) }
    }

    private val edge = object : Runnable {
        override fun run() {
            if (drag?.live != true) return
            work.snap(work.page + if (lastX < width / 2) -1 else 1); performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            postDelayed(this, 750)
        }
    }
    private var atEdge = false

    private fun move(d: Drag) {
        val g = d.ghost ?: return
        g.translationX = lastX - d.ox; g.translationY = lastY - d.oy
        d.target = null; var gap = -1; var hint: Rect? = null
        val i = d.item; val l = act.layout; val b = bar!!
        val small = i.kind == Kind.APP || i.kind == Kind.FOLDER
        val over = if (lastY < b.bottom + look.dp(6)) (if (b.childCount == 2 && lastX > width / 2) 1 else 0) else -1
        for (n in 0 until b.childCount) b.getChildAt(n).background.mutate().setTint(if (n == over) 0xFFE5484D.toInt() else 0xCC1B1D25.toInt())

        val e = over < 0 && lastY < dock.top && (lastX < look.d * 22 || lastX > width - look.d * 22)
        if (e != atEdge) { atEdge = e; removeCallbacks(edge); if (e) postDelayed(edge, 420) }

        if (over == 0) d.target = { if (d.origin != null && i.widgetId >= 0) act.dropWidget(i.widgetId) }
        else if (over == 1) d.target = { restore(d); act.uninstall(i.key) }
        else if (small && lastY > dock.top - look.dp(8)) {
            if (l.dock.size < dock.cap) { gap = dock.index(lastX - dock.left); val at = gap; d.target = { l.dockInsert(i, at) } }
        } else if (lastY < dock.top) {
            val p = work.current; val px = lastX - work.left; val py = lastY - work.top
            val x: Int; val y: Int
            if (small) { x = p.column(px); y = p.row(py) }
            else { x = p.column(g.translationX - work.left + p.cw / 2).coerceAtMost(l.cols - i.w); y = p.row(g.translationY - work.top + p.ch / 2).coerceAtMost(l.rows - i.h) }
            val n = work.page; val hits = l.hits(n, x, y, i.w, i.h); val one = hits.singleOrNull()
            if (hits.isEmpty()) { hint = p.rect(x, y, i.w, i.h); d.target = { l.place(i, Spot(n, x, y)) } }
            else if (small && one != null && (one.kind == Kind.APP || one.kind == Kind.FOLDER)) {
                val r = p.rect(x, y); hint = r
                if (i.kind == Kind.APP && dist(px, py, r.exactCenterX(), r.exactCenterY()) < p.cw * .34f) d.target = {
                    if (one.kind == Kind.APP) { one.kids += one.key; one.kind = Kind.FOLDER; one.key = ""; one.name = "" }
                    if (i.key !in one.kids) one.kids += i.key
                } else d.target = {
                    val o = d.origin
                    l.items.removeAll { it === one }
                    i.page = n; i.x = x; i.y = y; l.items += i
                    val s = if (o != null && o.page >= 0 && l.fits(o.page, o.x, o.y, 1, 1)) o else l.free(1, 1, n)
                    l.place(one, s)
                }
            }
        }
        for (n in 0 until work.childCount) (work.getChildAt(n) as Page).hint = if (n == work.page) hint else null
        dock.gap = gap
    }

    /** Put a held item back, before folding or a theme change swaps the layout under it. */
    fun cancelDrag() { drag?.let { if (it.live) drop(it, false) }; drag = null }
    private fun restore(d: Drag) { if (d.origin != null) act.layout.items += d.item }

    private fun drop(d: Drag, keep: Boolean) {
        removeCallbacks(edge); atEdge = false
        val t = d.target
        if (keep && t != null) {
            t()
            if (d.folder != null && act.layout.items.any { it === d.item || (it !== d.folder && d.item.key in it.kids) }) d.folder.kids.remove(d.item.key)
            performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        } else restore(d)
        d.ghost?.let { g -> g.animate().alpha(0f).scaleX(.9f).scaleY(.9f).setDuration(140).setInterpolator(DecelerateInterpolator()).withEndAction { removeView(g) }.start() }
        bar?.let { removeView(it) }; bar = null
        dock.gap = -1; for (n in 0 until work.childCount) (work.getChildAt(n) as Page).hint = null
        work.extra = false
        act.commit()
    }
}
