package com.tarik.lumen

import android.app.Activity
import android.app.ActivityOptions
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.*
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.View
import android.widget.Toast
import android.window.OnBackInvokedDispatcher
import kotlin.math.ceil

class Main : Activity() {
    lateinit var store: Store; private set
    lateinit var look: Look; private set
    lateinit var repo: Repo; private set
    lateinit var root: Root; private set
    lateinit var layout: Layout
    lateinit var awm: AppWidgetManager; private set
    lateinit var host: AppWidgetHost; private set
    private val hostViews = HashMap<Int, View>()
    private var pending = -1
    var inner = false; private set
    var wallText = Color.WHITE; private set
    var canBlur = false; private set
    val drawerCols get() = if (inner) 8 else 4
    private val ui = Handler(Looper.getMainLooper())

    private val onColors = WallpaperManager.OnColorsChangedListener { _, w -> if (w and WallpaperManager.FLAG_SYSTEM != 0) ui.post { if (readWall()) rebuild() } }
    private val minute = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { if (i.action == Intent.ACTION_DATE_CHANGED) restyle() else tick() }
    }

    private fun isInner(c: Configuration) = c.smallestScreenWidthDp >= 580

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        store = Store(this); look = Look(this, store); inner = isInner(resources.configuration)
        awm = AppWidgetManager.getInstance(this); host = AppWidgetHost(applicationContext, 7)
        window.setDecorFitsSystemWindows(false)
        repo = Repo(this, store, look) { appsChanged() }
        readWall()
        windowManager.addCrossWindowBlurEnabledListener { canBlur = it; if (::root.isInitialized) root.paintShade() }
        canBlur = windowManager.isCrossWindowBlurEnabled
        root = Root(this)
        loadLayout()
        setContentView(root)
        root.build(); show()
        onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) { root.back() }
        WallpaperManager.getInstance(this).addOnColorsChangedListener(onColors, ui)
        Dots.listener = { ui.post { redraw() } }
        ui.postDelayed({ sweepWidgets() }, 4000)
        reportFullyDrawn()
    }

    override fun onDestroy() {
        super.onDestroy()
        Dots.listener = null; repo.close(); WallpaperManager.getInstance(this).removeOnColorsChangedListener(onColors)
    }
    override fun onStart() { super.onStart(); runCatching { host.startListening() }; registerReceiver(minute, IntentFilter(Intent.ACTION_TIME_TICK).apply { addAction(Intent.ACTION_TIME_CHANGED); addAction(Intent.ACTION_TIMEZONE_CHANGED); addAction(Intent.ACTION_DATE_CHANGED); addAction(Intent.ACTION_POWER_CONNECTED); addAction(Intent.ACTION_POWER_DISCONNECTED) }); tick() }
    override fun onStop() { super.onStop(); runCatching { host.stopListening() }; unregisterReceiver(minute); if (root.overlay == null) root.glide(0f, 1) }

    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        if (i.action == Intent.ACTION_MAIN && !root.back() && hasWindowFocus()) root.work.snap(0)
    }

    /** Folding and unfolding land here: each screen has its own saved layout. */
    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        root.cancelDrag()
        val now = isInner(c)
        if (now != inner) { inner = now; loadLayout() }
        restyle()
    }

    private fun tick() { for (v in root.work.views.values) if (v is Builtin) v.invalidate() }
    fun redraw() { (root.work.views.values + root.dock.views.values).forEach { it.invalidate() }; root.drawer.redraw() }

    private fun readWall(): Boolean {
        val hint = runCatching { WallpaperManager.getInstance(this).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)?.colorHints }.getOrNull() ?: 0
        val t = if (hint and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0 && store.dim < 25) 0xFF17181D.toInt() else Color.WHITE
        window.decorView.windowInsetsController?.setSystemBarsAppearance(if (t == Color.WHITE) 0 else 24, 24)
        return (t != wallText).also { wallText = t }
    }

    private var blurred = 0
    /** Stepped, because every new radius is a round trip to the window server. */
    fun blur(k: Float) { val r = (k * 7).toInt() * look.dp(4); if (canBlur && r != blurred) { blurred = r; window.setBackgroundBlurRadius(r) } }

    // ---- layout -------------------------------------------------------------------------------------------------

    private fun loadLayout() {
        val (c, r) = store.grid(inner)
        val saved = store.load(inner)
        layout = when { saved == null -> starter(c, r); saved.cols != c || saved.rows != r -> saved.reflow(c, r); else -> saved }
        if (saved == null && layout.items.any { it.kind == Kind.APP }) store.save(inner, layout)
    }

    /** First run: a clock, useful widgets, and the apps this phone answers common intents with. */
    private fun starter(c: Int, r: Int): Layout {
        val l = Layout(c, r)
        fun gadget(g: Gadget, x: Int, y: Int, w: Int = g.w, h: Int = g.h) { l.items += Item(Kind.BUILTIN, 0, x, y, w, h, key = g.name) }
        if (inner) { gadget(Gadget.CLOCK, 0, 0); gadget(Gadget.MONTH, 4, 0); gadget(Gadget.BATTERY, 6, 0) }
        else { gadget(Gadget.CLOCK, 0, 0, c.coerceAtMost(4)); gadget(Gadget.MONTH, 0, 2); gadget(Gadget.BATTERY, 2, 2) }
        if (repo.apps.isEmpty()) return l
        val pm = packageManager
        fun by(i: Intent) = pm.resolveActivity(i, 0)?.activityInfo?.packageName?.let { p -> repo.apps.firstOrNull { it.cn.packageName == p } }
        fun cat(s: String) = by(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, s))
        fun glyph(g: Glyph) = repo.apps.firstOrNull { Glyph.of(it.cn.packageName) == g }
        val used = HashSet<String>()
        listOfNotNull(by(Intent(Intent.ACTION_DIAL)), cat(Intent.CATEGORY_APP_MESSAGING), by(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))) ?: cat(Intent.CATEGORY_APP_BROWSER), by(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) ?: glyph(Glyph.CAMERA))
            .distinctBy { it.key }.forEach { used += it.key; l.items += Item(Kind.APP, DOCK, l.dock.size, key = it.key) }
        val wanted = listOf(cat(Intent.CATEGORY_APP_GALLERY), glyph(Glyph.GALLERY), cat(Intent.CATEGORY_APP_CALENDAR), by(Intent(AlarmClock.ACTION_SHOW_ALARMS)), by(Intent(Settings.ACTION_SETTINGS)), cat(Intent.CATEGORY_APP_MAPS),
            cat(Intent.CATEGORY_APP_EMAIL), cat(Intent.CATEGORY_APP_MUSIC), cat(Intent.CATEGORY_APP_CALCULATOR), cat(Intent.CATEGORY_APP_MARKET), cat(Intent.CATEGORY_APP_CONTACTS)) +
            listOf("whatsapp", "youtube", "instagram", "photos", "drive", "spotify", "shealth", "notes", "myfiles", "claude").map { k -> repo.apps.firstOrNull { it.cn.packageName.contains(k) } }
        val room = c * (r - if (inner) 2 else 4) - if (inner) c else 0
        wanted.filterNotNull().filter { used.add(it.key) }.take(room).forEach { a -> l.free(1, 1, 0).let { l.items += Item(Kind.APP, it.page, it.x, it.y, key = a.key) } }
        return l
    }

    private fun appsChanged() {
        if (!::root.isInitialized) return
        if (store.load(inner) == null) loadLayout() else if (layout.prune { repo[it] != null }) store.save(inner, layout)
        if (root.dragging) return
        show(); (root.work.views.values + root.dock.views.values).forEach { (it as? Cell)?.invalidate() }
    }

    private fun show() { root.work.sync(); root.dock.sync(); root.drawer.refresh() }
    /** Save and show the layout after any edit. */
    fun commit() { layout.collapseFolders(); store.save(inner, layout); root.work.sync(); root.dock.sync() }

    fun rebuild() { root.cancelDrag(); val p = root.work.page; root.close(true); root.build(); show(); root.work.post { root.work.snap(p) } }
    /** Re-render everything for new colours, icons or grid. [keep] leaves the open panel in place. */
    fun restyle(keep: Boolean = false) {
        look = Look(this, store); readWall(); repo.restyle(look)
        if (!keep) return rebuild()
        root.place(); root.paintShade()
        (root.work.views + root.dock.views).forEach { (i, v) -> if (v is Cell) { v.reload(); fillCell(v, i) } else v.invalidate() }
        root.work.requestLayout(); root.dock.requestLayout(); root.dock.invalidate()
    }
    fun regrid(g: String) {
        store.setGrid(inner, g); val (c, r) = store.grid(inner)
        layout = layout.reflow(c, r); store.save(inner, layout); root.work.sync(); root.work.requestLayout()
        for (n in 0 until root.work.childCount) root.work.getChildAt(n).requestLayout()
    }

    fun viewFor(i: Item): View = when (i.kind) {
        Kind.APP, Kind.FOLDER -> Cell(this).apply { setOnClickListener { if (i.kind == Kind.FOLDER) openFolder(i, this) else launch(i.key, this) } }
        Kind.BUILTIN -> Builtin(this, Gadget.valueOf(i.key))
        Kind.WIDGET -> hostViews.getOrPut(i.widgetId) { host.createView(applicationContext, i.widgetId, awm.getAppWidgetInfo(i.widgetId)).apply { val p = look.dp(5); setPadding(p, p, p, p) } }
    }.also { it.tag = i }

    fun fillCell(v: Cell, i: Item) {
        v.tag = i; v.showLabel = store.labels && i.page != DOCK
        if (i.kind == Kind.FOLDER) v.folder(i.name, i.kids.toList()) else v.app(i.key, i.name.ifEmpty { null })
    }

    // ---- actions ------------------------------------------------------------------------------------------------

    fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    fun go(i: Intent) = try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { toast("No app can open this") }
    fun web(q: String) = go(Intent(Intent.ACTION_WEB_SEARCH).putExtra("query", q))

    fun launch(key: String, v: View?) {
        val a = repo[key] ?: return toast("App is not installed")
        store.launched(key)
        val r = (v as? Cell)?.iconRect()
        val o = if (v != null && r != null) ActivityOptions.makeClipRevealAnimation(v, r.left.toInt(), r.top.toInt(), r.width().toInt(), r.height().toInt()) else null
        val at = v?.let { root.where(it) }?.let { Rect(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt()) }
        try { repo.la.startMainActivity(a.cn, a.user, at, o?.toBundle()) } catch (e: Exception) { toast("Could not open ${a.label}"); repo.refresh() }
    }
    fun uninstall(key: String) { repo[key]?.let { go(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", it.cn.packageName, null)).putExtra(Intent.EXTRA_USER, it.user)) } }
    fun canUninstall(key: String) = repo[key]?.let { repo.info(it) }?.applicationInfo?.let { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 } ?: false
    fun appInfo(key: String) { repo[key]?.let { runCatching { repo.la.startAppDetailsActivity(it.cn, it.user, null, null) } } }

    @Suppress("WrongConstant")
    fun shadeDown() { runCatching { Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(getSystemService("statusbar")) } }

    // ---- hosted widgets -----------------------------------------------------------------------------------------

    fun addWidget(info: AppWidgetProviderInfo) {
        pending = host.allocateAppWidgetId()
        if (awm.bindAppWidgetIdIfAllowed(pending, info.profile, info.provider, null)) configure(pending)
        else startActivityForResult(Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pending)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider).putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile), BIND)
    }
    private fun configure(id: Int) {
        val i = awm.getAppWidgetInfo(id) ?: return dropWidget(id)
        val skip = AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE or AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL
        if (i.configure == null || i.widgetFeatures and skip == skip) placeWidget(id)
        else try { host.startAppWidgetConfigureActivityForResult(this, id, 0, SETUP, null) } catch (e: Exception) { placeWidget(id) }
    }
    private fun placeWidget(id: Int) {
        pending = -1
        val i = awm.getAppWidgetInfo(id) ?: return dropWidget(id)
        val p = root.work.current
        fun span(min: Int, target: Int, cell: Float, max: Int) = maxOf(ceil(min / cell).toInt(), if (min == 0) target else 1).coerceIn(1, max)
        add(Item(Kind.WIDGET, w = span(i.minWidth, i.targetCellWidth, p.cw, layout.cols), h = span(i.minHeight, i.targetCellHeight, p.ch, layout.rows), widgetId = id))
    }
    fun add(i: Item) {
        i.w = i.w.coerceAtMost(layout.cols); i.h = i.h.coerceAtMost(layout.rows)
        layout.place(i, layout.free(i.w, i.h, root.work.page)); commit(); root.close(); root.work.snap(i.page)
    }
    fun dropWidget(id: Int) { hostViews.remove(id); host.deleteAppWidgetId(id) }

    /** Free widget ids that no saved layout uses, such as from an add that was interrupted. */
    private fun sweepWidgets() {
        val keep = (layout.items + (store.load(true)?.items ?: emptyList()) + (store.load(false)?.items ?: emptyList())).map { it.widgetId }.toSet() + pending
        host.appWidgetIds.filter { it !in keep }.forEach { host.deleteAppWidgetId(it) }
    }

    @Deprecated("The widget bind and configure flow still reports here")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        if (req == EXPORT || req == IMPORT) { if (res == RESULT_OK) data?.data?.let { if (req == EXPORT) exportTo(it) else importFrom(it) }; return }
        val id = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pending) ?: pending
        if (id < 0) return
        if (res != RESULT_OK) { pending = -1; dropWidget(id) } else if (req == BIND) configure(id) else placeWidget(id)
    }

    companion object { const val BIND = 1; const val SETUP = 2; const val EXPORT = 3; const val IMPORT = 4 }
}
