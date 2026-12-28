package com.tarik.lumen

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.util.Log
import java.io.File
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

class App(val key: String, val cn: ComponentName, val user: UserHandle, val label: String, val updated: Long)

/** Installed apps and their rendered icons. Both are cached on disk so a cold start can draw before any package query returns. */
class Repo(private val ctx: Context, private val store: Store, var look: Look, private val changed: () -> Unit) {
    val la: LauncherApps = ctx.getSystemService(LauncherApps::class.java)
    private val um = ctx.getSystemService(UserManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val pool = Executors.newFixedThreadPool(4) { Thread(it, "icons").apply { priority = Thread.NORM_PRIORITY - 1 } }
    private val scan = Executors.newSingleThreadExecutor()
    private val list = File(ctx.filesDir, "apps.tsv")
    private val icons = ConcurrentHashMap<String, Bitmap>()
    private val waiting = HashMap<String, MutableList<(Bitmap) -> Unit>>()
    @Volatile private var generation = 0
    var apps: List<App> = emptyList(); private set
    private var byKey: Map<String, App> = emptyMap()
    val visible get() = store.hidden.let { h -> apps.filter { it.key !in h } }

    private val cb = object : LauncherApps.Callback() {
        override fun onPackageRemoved(p: String, u: UserHandle) = refresh()
        override fun onPackageAdded(p: String, u: UserHandle) = refresh()
        override fun onPackageChanged(p: String, u: UserHandle) = refresh()
        override fun onPackagesAvailable(p: Array<out String>, u: UserHandle, r: Boolean) = refresh()
        override fun onPackagesUnavailable(p: Array<out String>, u: UserHandle, r: Boolean) = refresh()
    }

    init {
        runCatching {
            if (list.exists()) set(list.readLines().mapNotNull { line ->
                val (k, label, t) = line.split('\t')
                val user = um.getUserForSerialNumber(k.substringAfterLast('#').toLong()) ?: return@mapNotNull null
                App(k, ComponentName.unflattenFromString(k.substringBeforeLast('#'))!!, user, label, t.toLong())
            })
        }
        la.registerCallback(cb, main)
        refresh()
    }

    fun close() { la.unregisterCallback(cb); pool.shutdownNow(); scan.shutdownNow() }
    operator fun get(key: String) = byKey[key]
    private fun set(l: List<App>) { apps = l; byKey = l.associateBy { it.key } }

    fun refresh() = scan.execute {
        // A locked or quiet profile can throw; keep the last good list rather than wiping the home screen.
        val fresh = runCatching {
            la.profiles.flatMap { u ->
                val serial = um.getSerialNumberForUser(u)
                la.getActivityList(null, u).map { App(it.componentName.flattenToString() + "#" + serial, it.componentName, u, it.label.toString().replace(Regex("\\s+"), " "), updated(it)) }
            }.filter { it.cn.packageName != ctx.packageName }.sortedBy { norm(it.label) }
        }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return@execute
        val text = fresh.joinToString("\n") { it.key + "\t" + it.label + "\t" + it.updated }
        if (list.exists() && list.readText() == text && apps.isNotEmpty()) return@execute
        list.writeText(text)
        main.post {
            val old = byKey
            set(fresh)
            fresh.forEach { if (old[it.key]?.updated != it.updated) icons.remove(it.key) }
            changed()
        }
    }

    private fun updated(i: LauncherActivityInfo) = runCatching { ctx.packageManager.getPackageInfo(i.componentName.packageName, 0).lastUpdateTime }.getOrDefault(0L)

    fun info(a: App): LauncherActivityInfo? = la.getActivityList(a.cn.packageName, a.user).firstOrNull { it.componentName == a.cn }

    /** Drop rendered icons after a style, shape, size or theme change. */
    fun restyle(l: Look) { look = l; generation++; icons.clear(); waiting.clear() }

    fun peek(key: String): Bitmap? = icons[key]

    /** Main thread only. Calls back at once when the icon is in memory. */
    fun icon(key: String, done: (Bitmap) -> Unit) {
        icons[key]?.let { return done(it) }
        val app = byKey[key] ?: return
        waiting[key]?.let { it += done; return }
        waiting[key] = mutableListOf(done)
        val gen = generation; val lk = look; val style = store.style; val shape = store.shape; val px = lk.dp(store.iconDp)
        pool.execute {
            val bmp = runCatching { load(app, lk, style, shape, px) }.onFailure { Log.w("Lumen", "icon failed: ${app.key}", it) }.getOrNull()
            main.post {
                if (gen != generation) return@post
                if (bmp != null) icons[key] = bmp
                waiting.remove(key)?.let { w -> if (bmp != null) w.forEach { it(bmp) } }
            }
        }
    }

    private fun load(app: App, lk: Look, style: Style, shape: Shape, px: Int): Bitmap {
        val glyph = Glyph.of(app.cn.packageName)
        val day = if (glyph == Glyph.CALENDAR) LocalDate.now().dayOfMonth else 0
        val tint = if (style == Style.TINT) lk.tintBg xor lk.tintFg else 0
        val dir = File(ctx.cacheDir, "icons/${Icons.VERSION}-$style-$shape-$px-$tint")
        val f = File(dir, app.key.replace(Regex("[^A-Za-z0-9.]"), "_") + "-${app.updated}-$day.webp")
        BitmapFactory.decodeFile(f.path)?.let { return it }
        val d = info(app)?.getIcon(640) ?: ctx.packageManager.defaultActivityIcon
        val b = Icons.render(d, glyph, px, style, shape, lk)
        dir.mkdirs()
        val tmp = File.createTempFile("icon", null, dir)
        tmp.outputStream().use { b.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 20, it) }
        tmp.renameTo(f)
        return b
    }

    fun find(query: String): List<App> = visible.map { it to score(query, it.label) }.filter { it.second > 0 }
        .sortedWith(compareBy({ -it.second }, { -store.launches(it.first.key) })).map { it.first }

    fun frequent(n: Int) = visible.filter { store.launches(it.key) > 0 }.sortedByDescending { store.launches(it.key) }.take(n)
    val myUser: UserHandle = Process.myUserHandle()
}
