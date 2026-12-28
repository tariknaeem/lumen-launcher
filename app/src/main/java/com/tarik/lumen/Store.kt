package com.tarik.lumen

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.content.res.Configuration
import org.json.JSONArray
import org.json.JSONObject

enum class Style(val label: String) { LUMEN("Lumen"), GLASS("Glass"), NIGHT("Night"), TINT("Tinted"), ORIGINAL("Original") }
enum class Shape(val label: String) { SQUIRCLE("Squircle"), CIRCLE("Circle"), ROUND("Rounded"), PETAL("Petal"), COOKIE("Cookie") }
enum class Fx(val label: String) { SLIDE("Slide"), DEPTH("Depth"), TILT("Tilt"), FADE("Fade") }

class Store(ctx: Context) {
    val sp = ctx.getSharedPreferences("lumen", Context.MODE_PRIVATE)
    private inline fun <reified E : Enum<E>> en(k: String, d: E) = enumValues<E>().firstOrNull { it.name == sp.getString(k, null) } ?: d
    private fun put(k: String, v: Any) = sp.edit().apply { when (v) { is Int -> putInt(k, v); is Boolean -> putBoolean(k, v); is String -> putString(k, v) } }.apply()

    var style get() = en("style", Style.LUMEN); set(v) = put("style", v.name)
    var shape get() = en("shape", Shape.SQUIRCLE); set(v) = put("shape", v.name)
    var fx get() = en("fx", Fx.DEPTH); set(v) = put("fx", v.name)
    var iconDp get() = sp.getInt("iconDp", 60); set(v) = put("iconDp", v)
    var labels get() = sp.getBoolean("labels", true); set(v) = put("labels", v)
    var dim get() = sp.getInt("dim", 10); set(v) = put("dim", v)
    /** 0 = follow the wallpaper. */
    var accent get() = sp.getInt("accent", 0); set(v) = put("accent", v)
    var hidden: Set<String> get() = sp.getStringSet("hidden", emptySet())!!.toSet(); set(v) = sp.edit().putStringSet("hidden", v).apply()

    fun grid(inner: Boolean) = (if (inner) sp.getString("gridInner", "8x6")!! else sp.getString("gridCover", "4x6")!!).split("x").map { it.toInt() }.let { it[0] to it[1] }
    fun setGrid(inner: Boolean, g: String) = put(if (inner) "gridInner" else "gridCover", g)

    fun launches(key: String) = sp.getInt("n:$key", 0)
    fun launched(key: String) = put("n:$key", launches(key) + 1)

    fun load(inner: Boolean): Layout? {
        val o = sp.getString(if (inner) "inner" else "cover", null)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return null
        val a = o.getJSONArray("items")
        val l = Layout(o.getInt("cols"), o.getInt("rows"))
        for (n in 0 until a.length()) a.getJSONObject(n).let { j ->
            val kids = j.optJSONArray("kids")
            l.items += Item(Kind.valueOf(j.getString("kind")), j.getInt("p"), j.getInt("x"), j.getInt("y"), j.getInt("w"), j.getInt("h"),
                j.optString("key"), j.optString("name"), MutableList(kids?.length() ?: 0) { kids!!.getString(it) }, j.optInt("id", -1))
        }
        return l
    }

    fun export(): String = JSONObject().also { o -> sp.all.forEach { (k, v) -> o.put(k, if (v is Set<*>) JSONArray(v.toList()) else v) } }.toString(1)

    /** Restore a backup. Hosted widgets are dropped: their ids only mean something on the phone that made them. False = not a Lumen backup, nothing changed. */
    fun import(text: String): Boolean {
        val before = sp.all
        fun write(all: Map<String, Any?>) = sp.edit().clear().apply { all.forEach { (k, v) -> when (v) { is Int -> putInt(k, v); is Boolean -> putBoolean(k, v); is String -> putString(k, v); is Set<*> -> putStringSet(k, v.map { it.toString() }.toSet()) } } }.commit()
        return try {
            val o = JSONObject(text)
            require(o.has("cover") || o.has("inner"))
            write(o.keys().asSequence().associateWith { k -> o.get(k).let { if (it is JSONArray) List(it.length()) { n -> it.getString(n) }.toSet() else it } })
            for (i in listOf(true, false)) {
                val (c, r) = grid(i); require(c in 3..12 && r in 3..12); require(iconDp in 40..90)
                load(i)?.let { l ->
                    l.items.removeAll { it.kind == Kind.WIDGET || (it.kind == Kind.BUILTIN && Gadget.entries.none { g -> g.name == it.key }) }
                    require(l.cols in 3..12 && l.rows in 3..12 && l.items.all { it.w in 1..12 && it.h in 1..12 && it.page in DOCK..50 }); l.tidy(); save(i, l)
                }
            }
            true
        } catch (e: Exception) { write(before); false }
    }

    fun save(inner: Boolean, l: Layout) = put(if (inner) "inner" else "cover", JSONObject().put("cols", l.cols).put("rows", l.rows).put("items", JSONArray().also { a ->
        for (i in l.items) a.put(JSONObject().put("kind", i.kind.name).put("p", i.page).put("x", i.x).put("y", i.y).put("w", i.w).put("h", i.h)
            .put("key", i.key).put("name", i.name).put("kids", JSONArray(i.kids)).put("id", i.widgetId))
    }).toString())
}

/** Colours for the current theme, rebuilt when settings or the system theme change. */
class Look(ctx: Context, s: Store) {
    val d = ctx.resources.displayMetrics.density
    val dark = ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    val accent = if (s.accent != 0) s.accent else ctx.getColor(if (dark) android.R.color.system_accent1_200 else android.R.color.system_accent1_600)
    val onAccent = if (Color.luminance(accent) > .4f) 0xFF15161C.toInt() else Color.WHITE
    val tintBg = if (s.accent != 0) mix(s.accent, if (dark) Color.BLACK else Color.WHITE, .72f) else ctx.getColor(if (dark) android.R.color.system_accent1_800 else android.R.color.system_accent1_100)
    val tintFg = if (s.accent != 0) mix(s.accent, if (dark) Color.WHITE else Color.BLACK, .35f) else ctx.getColor(if (dark) android.R.color.system_accent1_100 else android.R.color.system_accent1_700)
    val panel = if (dark) 0xFF1B1D25.toInt() else 0xFFF6F7FB.toInt()
    val field = if (dark) 0x1FFFFFFF else 0x12000000
    val text = if (dark) 0xFFF3F4F8.toInt() else 0xFF17181D.toInt()
    val sub = if (dark) 0xFFA9ADBB.toInt() else 0xFF5C6070.toInt()
    fun dp(v: Number) = (v.toFloat() * d).toInt()
    fun box(color: Int, radius: Number, stroke: Int = 0) = GradientDrawable().apply { setColor(color); cornerRadius = radius.toFloat() * d; if (stroke != 0) setStroke(maxOf(1, dp(1)), stroke) }
    fun glass(radius: Number = 28) = box(panel, radius, if (dark) 0x24FFFFFF else 0x14000000)
}

fun mix(a: Int, b: Int, t: Float) = Color.argb(
    (Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * t).toInt(), (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
    (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(), (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt())
fun weight(w: Int): Typeface = Typeface.create(Typeface.SANS_SERIF, w, false)
fun alpha(c: Int, a: Int) = (c and 0xFFFFFF) or (a shl 24)
