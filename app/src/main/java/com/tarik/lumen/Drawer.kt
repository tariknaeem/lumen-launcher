package com.tarik.lumen

import android.annotation.SuppressLint
import android.graphics.*
import android.text.Editable
import android.text.TextWatcher
import android.view.*
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*

/** All apps: suggestions, an A to Z grid, and a search box within thumb reach. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class Drawer(private val act: Main) : FrameLayout(act) {
    private val look = act.look
    private val cols = act.drawerCols
    private val cellH = look.dp(act.store.iconDp + 40)
    private var shown: List<App> = emptyList()
    private val field = EditText(act)
    private val web = act.tv("", 15f, Color.WHITE, 600)
    private val sug = LinearLayout(act)
    private val letters = Letters()

    private val list = object : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(p: Int) = shown[p]
        override fun getItemId(p: Int) = p.toLong()
        override fun getView(p: Int, old: View?, parent: ViewGroup) = (old as? Cell ?: cell().apply { layoutParams = AbsListView.LayoutParams(-1, cellH) }).also { it.app(shown[p].key) }
    }
    private val grid = GridView(act).apply {
        numColumns = cols; stretchMode = GridView.STRETCH_COLUMN_WIDTH; selector = android.graphics.drawable.ColorDrawable(0)
        isVerticalScrollBarEnabled = false; clipToPadding = false; overScrollMode = OVER_SCROLL_ALWAYS; isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(look.dp(28))
        adapter = list
    }

    private fun cell() = Cell(act, Color.WHITE).apply {
        setOnClickListener { act.launch(key, this) }
        setOnLongClickListener { act.root.hold(Item(Kind.APP, key = key), this, null); true }
    }

    init {
        val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        col.addView(sug, LinearLayout.LayoutParams(-1, -2).apply { setMargins(look.dp(14), look.dp(8), look.dp(14), look.dp(6)) })
        sug.background = look.box(0x26FFFFFF, 26)
        val mid = FrameLayout(act)
        mid.addView(grid, LayoutParams(-1, -1).apply { leftMargin = look.dp(12); rightMargin = look.dp(26) })
        mid.addView(letters, LayoutParams(look.dp(28), -1, Gravity.END))
        col.addView(mid, LinearLayout.LayoutParams(-1, 0, 1f))
        web.setPadding(look.dp(20), look.dp(12), look.dp(20), look.dp(12)); web.visibility = GONE; web.setOnClickListener { act.web(field.text.toString()) }
        col.addView(web, LinearLayout.LayoutParams(-1, -2))
        field.apply {
            hint = "Search apps and web"; textSize = 17f; setTextColor(Color.WHITE); setHintTextColor(0xB3FFFFFF.toInt()); isSingleLine = true
            background = look.box(0x26FFFFFF, 26); setPadding(look.dp(22), 0, look.dp(22), 0); imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) = refresh()
            })
            setOnEditorActionListener { _, _, _ -> val q = text.toString(); if (q.isNotBlank()) shown.firstOrNull()?.let { act.launch(it.key, null) } ?: act.web(q); true }
        }
        col.addView(field, LinearLayout.LayoutParams(if (act.inner) look.dp(460) else -1, look.dp(52)).apply { gravity = Gravity.CENTER_HORIZONTAL; setMargins(look.dp(16), look.dp(8), look.dp(16), look.dp(12)) })
        addView(col, LayoutParams(-1, -1))
        visibility = INVISIBLE
        refresh()
    }

    fun refresh() {
        val q = field.text.toString()
        val all = act.repo.visible
        shown = if (q.isBlank()) all else act.repo.find(q)
        list.notifyDataSetChanged()
        val top = if (q.isBlank()) act.repo.frequent(cols) else emptyList()
        sug.visibility = if (top.size >= minOf(4, cols)) VISIBLE else GONE
        sug.removeAllViews()
        if (sug.visibility == VISIBLE) top.forEach { a -> sug.addView(cell().also { it.app(a.key) }, LinearLayout.LayoutParams(0, cellH, 1f)) }
        letters.visibility = if (q.isBlank()) VISIBLE else GONE; letters.set(all)
        web.visibility = if (q.isBlank()) GONE else VISIBLE; web.text = "Search the web for “$q”"
    }

    fun redraw() { grid.invalidateViews(); for (n in 0 until sug.childCount) sug.getChildAt(n).invalidate() }
    fun pad(t: Int, b: Int, s: Int) { if (paddingTop != t || paddingBottom != b || paddingLeft != s) setPadding(s, t, s, b) }
    fun reset() { hideKeys(); if (field.text.isNotEmpty()) field.setText("") else refresh(); grid.setSelection(0); field.clearFocus() }
    fun focus() { field.requestFocus(); field.post { act.getSystemService(InputMethodManager::class.java).showSoftInput(field, 0) } }
    fun hideKeys() { act.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(windowToken, 0); field.clearFocus() }
    /** May a downward drag from here close the drawer? */
    fun atTop(x: Float, y: Float) = x < width - look.dp(30) && (!grid.canScrollVertically(-1) || y > height - paddingBottom - look.dp(72))

    /** The A to Z strip: slide a finger along it to jump. */
    private inner class Letters : View(act) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = weight(600) }
        private var marks: List<Pair<String, Int>> = emptyList()
        private var on = -1
        fun set(l: List<App>) {
            marks = l.mapIndexed { i, a -> (norm(a.label).firstOrNull()?.takeIf { it.isLetter() }?.uppercase() ?: "#") to i }.distinctBy { it.first }; invalidate()
        }
        private val step get() = minOf(look.d * 20, height / maxOf(1f, marks.size.toFloat()))
        private val y0 get() = (height - step * marks.size) / 2
        override fun onDraw(c: Canvas) {
            marks.forEachIndexed { i, (s, _) ->
                val near = if (on < 0) 0f else (1 - kotlin.math.abs(i - on) / 4f).coerceAtLeast(0f)
                p.textSize = minOf(step * .72f, look.d * 12) * (1 + near * .9f); p.color = if (i == on) Color.WHITE else 0xA6FFFFFF.toInt()
                c.drawText(s, width / 2f - near * look.d * 26, y0 + step * (i + .5f) + p.textSize * .36f, p)
            }
        }
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    parent.requestDisallowInterceptTouchEvent(true)
                    val i = ((e.y - y0) / step).toInt().coerceIn(0, maxOf(0, marks.size - 1))
                    if (i != on && marks.isNotEmpty()) { on = i; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); grid.setSelection(marks[i].second); invalidate() }
                }
                else -> { on = -1; invalidate() }
            }
            return true
        }
        init { (this as View).setWillNotDraw(false) }
    }
}
