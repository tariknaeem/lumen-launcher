package com.tarik.lumen

import android.annotation.SuppressLint
import android.app.role.RoleManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.*
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.provider.Settings
import android.view.*
import android.view.animation.PathInterpolator
import android.widget.*
import kotlin.math.roundToInt

/** A panel above the home screen. A tap outside [body] closes it. */
@SuppressLint("ViewConstructor")
open class Overlay(private val act: Main, scrim: Int, val fadeHome: Boolean = false) : FrameLayout(act) {
    lateinit var body: View; private set
    var onClose: (() -> Unit)? = null
    private var pivot: PointF? = null
    init { setBackgroundColor(scrim); setOnClickListener { act.root.close() } }

    fun hold(v: View, lp: LayoutParams, from: PointF? = null) { body = v; pivot = from; v.isClickable = true; addView(v, lp) }
    private fun origin() { pivot?.let { body.pivotX = it.x - body.left; body.pivotY = it.y - body.top } }
    fun enter() {
        alpha = 0f; animate().alpha(1f).setDuration(120).start()
        if (!::body.isInitialized) return
        post { origin(); val z = if (pivot != null) .4f else 1f
            body.scaleX = z; body.scaleY = z; if (pivot == null) body.translationY = act.look.d * 60
            body.animate().scaleX(1f).scaleY(1f).translationY(0f).setDuration(280).setInterpolator(PathInterpolator(.2f, 1.15f, .3f, 1f)).start() }
    }
    fun leave(done: () -> Unit) {
        if (::body.isInitialized && pivot != null) { origin(); body.animate().scaleX(.5f).scaleY(.5f).setDuration(150).start() }
        animate().alpha(0f).setDuration(150).withEndAction(done).start()
    }
}

fun Main.tv(s: String, size: Float, col: Int = look.text, weight: Int = 500) = TextView(this).apply { text = s; textSize = size; setTextColor(col); typeface = weight(weight) }
private fun Main.column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
private fun Main.ripple(v: View, r: Int = 16) = v.apply { background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33888C9A), null, look.box(-1, r)) }

// ---- long-press menus -------------------------------------------------------------------------------------------

private fun Main.menuRow(label: String, icon: android.graphics.drawable.Drawable? = null, red: Boolean = false, act: () -> Unit) = ripple(LinearLayout(this)).also { row ->
    (row as LinearLayout).apply {
        gravity = Gravity.CENTER_VERTICAL; minimumHeight = look.dp(46); setPadding(look.dp(14), 0, look.dp(18), 0)
        if (icon != null) addView(ImageView(this@menuRow).apply { setImageDrawable(icon) }, LinearLayout.LayoutParams(look.dp(26), look.dp(26)).apply { marginEnd = look.dp(12) })
        addView(tv(label, 15.5f, if (red) 0xFFF2555A.toInt() else look.text).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        setOnClickListener { root.close(); act() }
    }
}

fun Main.itemMenu(i: Item, at: RectF, origin: Spot?, folder: Item?) {
    val rows = mutableListOf<View>()
    if (i.kind == Kind.APP) {
        repo[i.key]?.let { a ->
            if (repo.la.hasShortcutHostPermission()) runCatching {
                val q = LauncherApps.ShortcutQuery().setPackage(a.cn.packageName).setActivity(a.cn).setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST)
                repo.la.getShortcuts(q, a.user).orEmpty().filter { it.isEnabled }.sortedWith(compareBy({ !it.isDeclaredInManifest }, { it.rank })).take(4).forEach { s ->
                    rows += menuRow((s.shortLabel ?: s.id).toString(), repo.la.getShortcutIconDrawable(s, resources.displayMetrics.densityDpi)) { runCatching { repo.la.startShortcut(s, null, null) }.onFailure { toast("Could not open that shortcut") } }
                }
            }
        }
        if (rows.isNotEmpty()) rows += View(this).apply { setBackgroundColor(look.field) }
        rows += menuRow("App info") { appInfo(i.key) }
        if (origin == null && folder == null) {
            rows += menuRow("Add to home screen") { layout.place(Item(Kind.APP, key = i.key), layout.free(1, 1, root.work.page)); commit(); toast("Added to home screen") }
            rows += menuRow("Hide app") { store.hidden = store.hidden + i.key; root.drawer.refresh(); toast("Hidden. Find it under Lumen settings.") }
        }
    }
    if (i.kind == Kind.WIDGET || i.kind == Kind.BUILTIN) rows += menuRow("Resize") { resize(i) }
    if (folder != null) rows += menuRow("Remove from folder") { folder.kids.remove(i.key); commit() }
    else if (origin != null) rows += menuRow(if (i.kind == Kind.FOLDER) "Remove folder" else "Remove") { if (i.widgetId >= 0) dropWidget(i.widgetId); layout.remove(i); commit() }
    if (i.kind == Kind.APP && canUninstall(i.key)) rows += menuRow("Uninstall", red = true) { uninstall(i.key) }
    popup(rows, at)
}

private fun Main.popup(rows: List<View>, at: RectF) {
    val col = column().apply { background = look.glass(24); setPadding(look.dp(6), look.dp(6), look.dp(6), look.dp(6)); elevation = look.d * 10; rows.forEach { addView(it, LinearLayout.LayoutParams(-1, if (it is LinearLayout) -2 else look.dp(1))) } }
    val w = look.dp(236)
    col.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), 0)
    val h = col.measuredHeight; val gap = look.dp(10); val rw = root.width; val rh = root.height
    val x = (at.centerX() - w / 2).coerceIn(gap.toFloat(), (rw - w - gap).toFloat())
    val top = at.top - gap - h; val low = at.bottom + gap * 2
    val y = when { top > root.insetTop + gap -> top; low + h < rh - root.insetBottom - gap -> low; else -> ((rh - h) / 2f) }
    root.show(Overlay(this, 0x33000000).apply { hold(col, FrameLayout.LayoutParams(w, -2).apply { leftMargin = x.toInt(); topMargin = y.toInt() }, PointF(at.centerX(), if (y < at.top) y + h else y)) })
}

fun Main.homeMenu() {
    val c = RectF(root.width / 2f, root.height * .62f, root.width / 2f, root.height * .62f)
    popup(listOf(menuRow("Widgets") { widgetPicker() }, menuRow("Wallpaper") { wallpapers() }, menuRow("Lumen settings") { settings() }), c)
}

@SuppressLint("ClickableViewAccessibility")
fun Main.resize(i: Item) {
    val page = root.work.current; val v = root.work.views[i] ?: return
    val at = root.where(v); val frame = RectF(at); val p = Paint(Paint.ANTI_ALIAS_FLAG)
    var held = false
    root.show(object : Overlay(this, 0x22000000) {
        private fun near(e: MotionEvent) = dist(e.x, e.y, frame.right, frame.bottom) < look.d * 44
        override fun onDraw(c: Canvas) {
            p.style = Paint.Style.STROKE; p.strokeWidth = look.d * 2.5f; p.color = Color.WHITE; c.drawRoundRect(frame, look.d * 26, look.d * 26, p)
            p.style = Paint.Style.FILL; c.drawCircle(frame.right - look.d * 6, frame.bottom - look.d * 6, look.d * 13, p)
            p.color = 0xFF17181D.toInt(); p.style = Paint.Style.STROKE; val x = frame.right - look.d * 6; val y = frame.bottom - look.d * 6; val s = look.d * 4.5f
            c.drawLine(x - s, y - s, x + s, y + s, p)
        }
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> held = near(e)
                MotionEvent.ACTION_MOVE -> if (held) {
                    val w = ((e.x - frame.left) / page.cw).roundToInt().coerceIn(1, layout.cols - i.x); val h = ((e.y - frame.top) / page.ch).roundToInt().coerceIn(1, layout.rows - i.y)
                    if ((w != i.w || h != i.h) && layout.fits(i.page, i.x, i.y, w, h, i)) {
                        i.w = w; i.h = h; v.requestLayout(); performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        val r = page.rect(i.x, i.y, w, h); frame.right = frame.left + r.width(); frame.bottom = frame.top + r.height(); invalidate()
                    }
                }
                MotionEvent.ACTION_UP -> { if (!held) root.close(); held = false }
            }
            return true
        }
        init { setWillNotDraw(false); onClose = { commit() } }
    })
}

// ---- folder -----------------------------------------------------------------------------------------------------

fun Main.openFolder(f: Item, from: Cell) {
    val cols = if (inner) 4 else 3; val cellH = look.dp(store.iconDp + 40)
    val dark = look.dark || store.style == Style.GLASS; val ink = if (dark) Color.WHITE else look.text
    val col = column().apply { background = if (dark) look.box(0xF0262A38.toInt(), 34, 0x24FFFFFF) else look.glass(34); setPadding(look.dp(14), look.dp(16), look.dp(14), look.dp(14)) }
    val name = EditText(this).apply {
        setText(f.name); hint = "Folder name"; textSize = 21f; setTextColor(ink); setHintTextColor(alpha(ink, 130)); background = null; gravity = Gravity.CENTER; isSingleLine = true
        typeface = weight(600); imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
    }
    col.addView(name, LinearLayout.LayoutParams(-1, -2))
    val grid = GridLayout(this).apply { columnCount = cols }
    val w = look.dp(if (inner) 420 else 330)
    f.kids.forEach { k ->
        val c = Cell(this, ink).apply { app(k); setOnClickListener { launch(k, this) }; setOnLongClickListener { root.hold(Item(Kind.APP, key = k), this, null, f); true } }
        grid.addView(c, ViewGroup.LayoutParams((w - look.dp(28)) / cols, cellH))
    }
    col.addView(ScrollView(this).apply { addView(grid) }, LinearLayout.LayoutParams(-1, minOf(cellH * ((f.kids.size + cols - 1) / cols), cellH * 4)))
    val a = root.where(from); val r = from.iconRect()
    root.show(Overlay(this, 0x59000000, true).apply {
        hold(col, FrameLayout.LayoutParams(w, -2, Gravity.CENTER), PointF(a.left + r.centerX(), a.top + r.centerY()))
        onClose = { f.name = name.text.toString().trim(); root.drawer.hideKeys(); if (!root.dragging) commit() }
    })
}

// ---- sheets: settings and widgets -------------------------------------------------------------------------------

/** Bottom sheet on the cover screen, side panel on the inner one, so the home screen stays in view as a live preview. */
private fun Main.sheet(title: String, part: Float, fill: LinearLayout.() -> Unit) {
    val col = column().apply { setPadding(look.dp(20), look.dp(4), look.dp(20), look.dp(24)) }
    col.fill()
    val box = column().apply {
        background = look.glass(32); clipToOutline = true
        addView(LinearLayout(this@sheet).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(look.dp(22), look.dp(16), look.dp(12), look.dp(8))
            addView(tv(title, 22f, look.text, 700), LinearLayout.LayoutParams(0, -2, 1f))
            addView(ripple(tv("Done", 15f, look.accent, 600).apply { setPadding(look.dp(14), look.dp(10), look.dp(14), look.dp(10)); setOnClickListener { root.close() } }))
        })
        addView(ScrollView(this@sheet).apply { isVerticalScrollBarEnabled = false; addView(col) }, LinearLayout.LayoutParams(-1, 0, 1f))
    }
    val m = look.dp(8)
    val lp = if (inner) FrameLayout.LayoutParams(look.dp(390), -1, Gravity.END).apply { setMargins(m, root.insetTop + m, m, root.insetBottom + m) }
    else FrameLayout.LayoutParams(-1, (root.height * part).toInt(), Gravity.BOTTOM).apply { setMargins(m, 0, m, root.insetBottom + m) }
    root.show(Overlay(this, 0).apply { hold(box, lp) })
}

private fun Main.head(s: String) = tv(s, 13f, look.sub, 600).apply { setPadding(look.dp(2), look.dp(20), 0, look.dp(8)) }

private fun Main.chips(names: List<String>, on: Int, pics: List<Bitmap>? = null, pick: (Int) -> Unit): View {
    val row = LinearLayout(this)
    val all = mutableListOf<View>()
    fun mark(n: Int) = all.forEachIndexed { i, v -> v.background = look.box(if (i == n) alpha(look.accent, 56) else look.field, 18, if (i == n) look.accent else 0); v.isSelected = i == n }
    names.forEachIndexed { i, s ->
        val c = column().apply {
            gravity = Gravity.CENTER; setPadding(look.dp(14), look.dp(10), look.dp(14), look.dp(10)); minimumHeight = look.dp(44); contentDescription = s
            pics?.let { addView(ImageView(this@chips).apply { setImageBitmap(it[i]) }, LinearLayout.LayoutParams(look.dp(48), look.dp(48)).apply { bottomMargin = look.dp(6) }) }
            addView(tv(s, 13f), LinearLayout.LayoutParams(-2, -2)); setOnClickListener { mark(i); pick(i) }
        }
        all += c; row.addView(c, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = look.dp(8) })
    }
    mark(on)
    return HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) }
}

private fun Main.slide(min: Int, max: Int, now: Int, unit: String, set: (Int) -> Unit): View = LinearLayout(this).apply {
    gravity = Gravity.CENTER_VERTICAL
    val out = tv("$now$unit", 14f, look.sub).apply { gravity = Gravity.END }
    addView(SeekBar(this@slide).apply {
        this.min = min; this.max = max; progress = now; val tint = android.content.res.ColorStateList.valueOf(look.accent); progressTintList = tint; thumbTintList = tint
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, v: Int, u: Boolean) { out.text = "$v$unit" }
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) = set(s.progress)
        })
    }, LinearLayout.LayoutParams(0, look.dp(44), 1f))
    addView(out, LinearLayout.LayoutParams(look.dp(56), -2))
}

private fun Main.toggle(s: String, on: Boolean, set: (Boolean) -> Unit) = Switch(this).apply {
    text = s; textSize = 16f; setTextColor(look.text); isChecked = on; minHeight = look.dp(52)
    thumbTintList = android.content.res.ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(look.accent, 0xFFB9BCC8.toInt()))
    trackTintList = android.content.res.ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(alpha(look.accent, 130), 0x55888C9A))
    setOnCheckedChangeListener { _, v -> set(v) }
}
private fun Main.link(s: String, note: String = "", go: () -> Unit) = ripple(column()).also { r -> (r as LinearLayout).apply {
    gravity = Gravity.CENTER_VERTICAL; minimumHeight = look.dp(52); setPadding(look.dp(2), look.dp(8), look.dp(2), look.dp(8)); addView(tv(s, 16f)); if (note.isNotEmpty()) addView(tv(note, 13f, look.sub, 400)); setOnClickListener { go() } } }

fun Main.settings() = sheet("Lumen settings", .6f) {
    val px = look.dp(48)
    val any = repo.apps.firstNotNullOfOrNull { a -> repo.info(a)?.getIcon(320) } ?: ColorDrawable(look.accent)
    fun wash(a: Int) = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF31478C.toInt(), 0xFF8A5096.toInt(), 0xFFD98663.toInt())).apply { cornerRadius = look.d * a }
    fun pic(st: Style, sh: Shape, g: Glyph?) = Icons.render(any, g, px, st, sh, look).let { i ->
        if (st != Style.GLASS) i else Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).also { b -> val c = Canvas(b); wash(12).run { setBounds(0, 0, px, px); draw(c) }; c.drawBitmap(i, 0f, 0f, null) }
    }
    // The sheet covers most of the cover screen, so show the change on real icons here.
    val shown = (listOf(Glyph.CALENDAR, Glyph.WEATHER, Glyph.GALLERY, Glyph.SETTINGS).mapNotNull { g -> repo.visible.firstOrNull { Glyph.of(it.cn.packageName) == g } } + repo.visible.filter { Glyph.of(it.cn.packageName) == null }).take(4)
    val strip = LinearLayout(this@settings).apply { background = wash(22); shown.forEach { a -> addView(Cell(this@settings, Color.WHITE).apply { app(a.key); isClickable = false; showLabel = store.labels }, LinearLayout.LayoutParams(0, look.dp(118), 1f)) } }
    fun fresh() { restyle(true); for (n in 0 until strip.childCount) (strip.getChildAt(n) as Cell).let { it.showLabel = store.labels; it.reload() } }
    addView(strip, LinearLayout.LayoutParams(-1, -2).apply { topMargin = look.dp(4) })
    val role = getSystemService(RoleManager::class.java)
    if (!role.isRoleHeld(RoleManager.ROLE_HOME)) addView(link("Make Lumen your home screen", "Turns on app shortcuts and the Home gesture") { go(Intent(Settings.ACTION_HOME_SETTINGS)) })
    addView(head("Icon style"))
    addView(chips(Style.entries.map { it.label }, store.style.ordinal, Style.entries.map { pic(it, store.shape, if (it == Style.ORIGINAL) null else Glyph.BROWSER) }) { store.style = Style.entries[it]; fresh() })
    addView(head("Icon shape"))
    addView(chips(Shape.entries.map { it.label }, store.shape.ordinal, Shape.entries.map { pic(store.style, it, Glyph.WEATHER) }) { store.shape = Shape.entries[it]; fresh() })
    addView(head("Icon size")); addView(slide(44, 80, store.iconDp, " dp") { store.iconDp = it; fresh() })
    addView(toggle("App names", store.labels) { store.labels = it; fresh() })
    addView(head(if (inner) "Inner screen grid" else "Cover screen grid"))
    val grids = if (inner) listOf("6x5", "8x6", "8x7", "10x7") else listOf("4x5", "4x6", "5x6", "5x7")
    addView(chips(grids.map { it.replace("x", " × ") }, grids.indexOf(store.grid(inner).let { "${it.first}x${it.second}" })) { regrid(grids[it]) })
    addView(head("Page effect")); addView(chips(Fx.entries.map { it.label }, store.fx.ordinal) { store.fx = Fx.entries[it] })
    addView(head("Accent colour"))
    val tones = listOf(0, 0xFF5B8CFF.toInt(), 0xFF8B6CFF.toInt(), 0xFFFF6B8B.toInt(), 0xFFFF8A4C.toInt(), 0xFFF2B632.toInt(), 0xFF35C28A.toInt(), 0xFF2BB8C9.toInt())
    val names = listOf("Wallpaper", "Blue", "Violet", "Rose", "Orange", "Gold", "Green", "Teal")
    addView(chips(names, tones.indexOf(store.accent), tones.map { t -> Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).also { b ->
        val p = Paint(Paint.ANTI_ALIAS_FLAG); if (t == 0) p.shader = SweepGradient(px / 2f, px / 2f, tones.drop(1).toIntArray(), null) else p.color = t; Canvas(b).drawCircle(px / 2f, px / 2f, px * .42f, p) } }) { store.accent = tones[it]; fresh() })
    addView(head("Dim wallpaper")); addView(slide(0, 60, store.dim, "%") { store.dim = it; fresh() })
    addView(head("More"))
    addView(toggle("Notification dots", store.sp.getBoolean("dots", true)) { store.sp.edit().putBoolean("dots", it).apply(); redraw() })
    addView(link("Allow notification dots", "Android asks for notification access. Lumen only counts apps; it never reads text.") { go(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) })
    addView(link("Hidden apps", "${store.hidden.size} hidden") { hiddenApps() })
    @Suppress("DEPRECATION")
    addView(link("Back up layout and settings") { startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE, "lumen-backup.json"), Main.EXPORT) })
    @Suppress("DEPRECATION")
    addView(link("Restore a backup") { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE), Main.IMPORT) })
}

fun Main.wallpapers() = sheet("Wallpaper", .5f) {
    addView(head("Lumen"))
    val row = LinearLayout(this@wallpapers)
    Wall.entries.forEach { w ->
        val c = column().apply { setOnClickListener { setWall(w) }; contentDescription = w.label }
        c.addView(ImageView(this@wallpapers).apply { setImageBitmap(w.paint(look.dp(118), look.dp(190))); background = look.box(0, 20); clipToOutline = true })
        c.addView(tv(w.label, 13.5f).apply { setPadding(look.dp(4), look.dp(8), 0, 0) }); row.addView(c, LinearLayout.LayoutParams(look.dp(118), -2).apply { marginEnd = look.dp(12) })
    }
    addView(HorizontalScrollView(this@wallpapers).apply { isHorizontalScrollBarEnabled = false; addView(row) })
    addView(link("More wallpapers", "Photos and other wallpaper apps") { go(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Wallpaper")) })
}

private fun Main.hiddenApps() = sheet("Hidden apps", .6f) {
    if (store.hidden.isEmpty()) addView(tv("Long-press an app in the drawer to hide it.", 15f, look.sub))
    store.hidden.mapNotNull { repo[it] }.forEach { a -> addView(toggle(a.label, true) { on -> store.hidden = if (on) store.hidden + a.key else store.hidden - a.key; root.drawer.refresh() }) }
}

fun Main.exportTo(u: Uri) = toast(if (runCatching { contentResolver.openOutputStream(u, "wt")!!.use { it.write(store.export().toByteArray()) } }.isSuccess) "Backup saved" else "Could not save the backup")
fun Main.importFrom(u: Uri) {
    val text = runCatching { contentResolver.openInputStream(u)!!.use { String(it.readNBytes(2_000_000)) } }.getOrNull()
    if (text != null && store.import(text)) { toast("Backup restored"); recreate() } else toast("That file is not a Lumen backup")
}

fun Main.widgetPicker() = sheet("Widgets", .74f) {
    addView(head("Lumen"))
    val row = LinearLayout(this@widgetPicker)
    Gadget.entries.forEach { g ->
        val c = column().apply { gravity = Gravity.CENTER; setPadding(look.dp(8), look.dp(8), look.dp(8), look.dp(10)); background = look.box(if (look.dark) 0x14FFFFFF else 0xFF3C4258.toInt(), 22) }
        val h = look.dp(118)
        c.addView(Builtin(this@widgetPicker, g).apply { setOnClickListener { add(Item(Kind.BUILTIN, w = g.w, h = g.h, key = g.name)) } }, LinearLayout.LayoutParams(if (g.w > 2) look.dp(220) else if (g.h == 1) look.dp(150) else h, if (g.h == 1) look.dp(74) else h))
        c.addView(tv(g.label, 13f, if (look.dark) look.text else Color.WHITE), LinearLayout.LayoutParams(-2, -2)); row.addView(c, LinearLayout.LayoutParams(-2, -1).apply { marginEnd = look.dp(10) })
    }
    addView(HorizontalScrollView(this@widgetPicker).apply { isHorizontalScrollBarEnabled = false; addView(row) })
    addView(head("From your apps"))
    val pm = packageManager
    val all = repo.la.profiles.flatMap { runCatching { awm.getInstalledProvidersForProfile(it) }.getOrDefault(emptyList()) }.filter { it.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0 }
    all.groupBy { it.provider.packageName }.map { (p, l) -> (runCatching { pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString() }.getOrDefault(p)) to l }.sortedBy { norm(it.first) }.forEach { (name, l) ->
        val body = column().apply { visibility = View.GONE }
        val r = ripple(LinearLayout(this@widgetPicker)) as LinearLayout
        r.gravity = Gravity.CENTER_VERTICAL; r.minimumHeight = look.dp(56)
        val icon = ImageView(this@widgetPicker); icon.setImageDrawable(runCatching { pm.getApplicationIcon(l[0].provider.packageName) }.getOrNull())
        r.addView(icon, LinearLayout.LayoutParams(look.dp(38), look.dp(38)).apply { marginEnd = look.dp(14) })
        r.addView(tv(name, 16f), LinearLayout.LayoutParams(0, -2, 1f)); r.addView(tv("${l.size}", 14f, look.sub))
        r.setOnClickListener {
            if (body.childCount == 0) l.forEach { w ->
                val b = ripple(column(), 20) as LinearLayout; b.gravity = Gravity.CENTER; b.setPadding(look.dp(10), look.dp(12), look.dp(10), look.dp(12)); b.setOnClickListener { addWidget(w) }
                (w.loadPreviewImage(this@widgetPicker, 0) ?: w.loadIcon(this@widgetPicker, 0))?.let { d -> b.addView(ImageView(this@widgetPicker).apply { setImageDrawable(d); adjustViewBounds = true; maxHeight = look.dp(130) }, LinearLayout.LayoutParams(-2, -2)) }
                b.addView(tv(w.loadLabel(pm), 13.5f, look.sub).apply { setPadding(0, look.dp(8), 0, 0) }, LinearLayout.LayoutParams(-2, -2)); body.addView(b)
            }
            body.visibility = if (body.visibility == View.GONE) View.VISIBLE else View.GONE
        }
        addView(r); addView(body)
    }
}
