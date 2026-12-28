package com.tarik.lumen

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.content.Intent
import android.content.IntentFilter
import android.graphics.*
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.provider.AlarmClock
import android.provider.Settings
import android.text.format.DateFormat
import android.view.View
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Date
import java.util.Locale
import kotlin.math.min

enum class Gadget(val label: String, val w: Int, val h: Int) {
    CLOCK("Big clock", 4, 2), ANALOG("Analog clock", 2, 2), MONTH("Month", 2, 2), TODAY("Today", 2, 1), BATTERY("Battery", 2, 2), STORAGE("Storage", 2, 1), SEARCH("Search", 4, 1)
}

/** Lumen's own widgets. Drawn once a minute at most, so they cost nothing while the screen is idle. */
@SuppressLint("ViewConstructor")
class Builtin(private val act: Main, val gadget: Gadget) : View(act) {
    private val d = act.look.d
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val now get() = LocalTime.now()
    private val accent get() = act.look.let { if (it.dark || act.store.accent != 0) it.accent else mix(it.accent, Color.WHITE, .55f) }

    init {
        setOnClickListener { act.tapGadget(gadget) }
        contentDescription = gadget.label
    }

    private fun face(size: Float, weight: Int, col: Int = Color.WHITE, align: Paint.Align = Paint.Align.LEFT) = p.apply {
        reset(); isAntiAlias = true; color = col; textSize = size; textAlign = align; typeface = weight(weight)
    }

    private fun card(c: Canvas): RectF {
        val m = d * 6
        val r = RectF(m, m, width - m, height - m)
        val rad = min(d * 26, r.height() / 2)
        p.reset(); p.isAntiAlias = true
        p.shader = LinearGradient(0f, r.top, 0f, r.bottom, 0x73202432, 0x8C10121B.toInt(), Shader.TileMode.CLAMP)
        c.drawRoundRect(r, rad, rad, p)
        p.shader = LinearGradient(0f, r.top, 0f, r.bottom, 0x66FFFFFF, 0x14FFFFFF, Shader.TileMode.CLAMP)
        p.style = Paint.Style.STROKE; p.strokeWidth = d
        c.drawRoundRect(r, rad, rad, p); p.shader = null; p.style = Paint.Style.FILL
        return r
    }

    private fun fit(t: String, max: Float) { val w = p.measureText(t); if (w > max) p.textSize *= max / w }

    override fun onDraw(c: Canvas) = when (gadget) {
        Gadget.CLOCK -> clock(c); Gadget.ANALOG -> analog(c); Gadget.MONTH -> month(c); Gadget.TODAY -> today(c)
        Gadget.BATTERY -> battery(c); Gadget.STORAGE -> storage(c); Gadget.SEARCH -> search(c)
    }

    private fun clock(c: Canvas) {
        val t = DateFormat.getTimeFormat(context).format(Date()).replace(Regex("[^0-9:.]"), "")
        val dark = act.wallText != Color.WHITE
        face(height * .52f, 300, act.wallText, Paint.Align.CENTER); p.letterSpacing = -.03f; fit(t, width * .92f)
        if (!dark) p.setShadowLayer(d * 10, 0f, d * 2, 0x55000000)
        val base = height * .56f
        c.drawText(t, width / 2f, base, p)
        val day = LocalDate.now().format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEMMMMd"), Locale.getDefault()))
        val alarm = context.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime?.takeIf { it - System.currentTimeMillis() < 86_400_000 }
            ?.let { "   ·   Alarm " + DateFormat.getTimeFormat(context).format(Date(it)) } ?: ""
        face(d * 16, 500, act.wallText, Paint.Align.CENTER); fit(day + alarm, width * .92f)
        if (!dark) p.setShadowLayer(d * 4, 0f, d, 0x88000000.toInt())
        c.drawText(day + alarm, width / 2f, base + d * 28, p)
    }

    private fun analog(c: Canvas) {
        val r = min(width, height) / 2f - d * 8; val x = width / 2f; val y = height / 2f
        p.reset(); p.isAntiAlias = true
        p.shader = LinearGradient(0f, y - r, 0f, y + r, 0xB3252A3A.toInt(), 0xD90D0F16.toInt(), Shader.TileMode.CLAMP); c.drawCircle(x, y, r, p); p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = d * 1.2f; p.color = 0x4DFFFFFF; c.drawCircle(x, y, r, p); p.strokeCap = Paint.Cap.ROUND
        for (i in 0 until 60) {
            val big = i % 5 == 0
            p.color = if (big) 0xE6FFFFFF.toInt() else 0x47FFFFFF; p.strokeWidth = d * if (big) 2.4f else 1f
            c.save(); c.rotate(i * 6f, x, y); c.drawLine(x, y - r * .9f, x, y - r * if (big) .8f else .86f, p); c.restore()
        }
        val m = now.minute; val h = now.hour % 12 + m / 60f
        fun hand(deg: Float, len: Float, w: Float, col: Int) { c.save(); c.rotate(deg, x, y); p.color = col; p.strokeWidth = w * d; c.drawLine(x, y + r * .1f, x, y - r * len, p); c.restore() }
        hand(h * 30, .48f, 6f, Color.WHITE); hand(m * 6f, .74f, 4f, accent)
        p.style = Paint.Style.FILL; p.color = Color.WHITE; c.drawCircle(x, y, d * 5, p); p.color = 0xFF14161E.toInt(); c.drawCircle(x, y, d * 2, p)
    }

    private fun month(c: Canvas) {
        val r = card(c); val today = LocalDate.now(); val loc = Locale.getDefault()
        val pad = d * 14; val w = (r.width() - pad * 2) / 7
        face(min(d * 15, r.height() * .11f), 700, accent)
        c.drawText(today.month.getDisplayName(TextStyle.FULL_STANDALONE, loc).replaceFirstChar { it.uppercase() }, r.left + pad + d * 3, r.top + r.height() * .16f, p)
        val first = WeekFields.of(loc).firstDayOfWeek
        val lead = Math.floorMod(today.withDayOfMonth(1).dayOfWeek.value - first.value, 7)
        val rows = (lead + today.lengthOfMonth() + 6) / 7
        val top = r.top + r.height() * .28f; val step = (r.bottom - pad * .7f - top) / rows
        val size = min(w * .56f, step * .62f)
        for (i in 0..6) { face(size * .85f, 600, 0x8CFFFFFF.toInt(), Paint.Align.CENTER); c.drawText(first.plus(i.toLong()).getDisplayName(TextStyle.NARROW, loc), r.left + pad + w * (i + .5f), top, p) }
        for (n in 1..today.lengthOfMonth()) {
            val i = lead + n - 1; val x = r.left + pad + w * (i % 7 + .5f); val y = top + step * (i / 7 + .5f) + size * .5f
            val on = n == today.dayOfMonth
            if (on) { face(size, 700, accent); c.drawCircle(x, y, min(w, step) * .48f, p) }
            val ink = if (!on) 0xE6FFFFFF.toInt() else if (Color.luminance(accent) > .4f) 0xFF14161E.toInt() else Color.WHITE
            face(size, if (on) 700 else 500, ink, Paint.Align.CENTER); c.drawText("$n", x, y + size * .36f, p)
        }
    }

    private fun today(c: Canvas) {
        val r = card(c); val t = LocalDate.now()
        face(r.height() * .6f, 700); val n = "${t.dayOfMonth}"
        c.drawText(n, r.left + d * 18, r.centerY() + p.textSize * .36f, p)
        val x = r.left + d * 18 + p.measureText(n) + d * 12
        val s = min(d * 16, r.height() * .24f)
        face(s, 700, accent); val day = t.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()); fit(day, r.right - x - d * 12); c.drawText(day, x, r.centerY() - s * .2f, p)
        face(s * .9f, 500, 0xB3FFFFFF.toInt()); c.drawText(t.month.getDisplayName(TextStyle.FULL, Locale.getDefault()), x, r.centerY() + s * 1.05f, p)
    }

    private fun bar(c: Canvas, x: Float, y: Float, w: Float, part: Float, col: Int) {
        p.reset(); p.isAntiAlias = true; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = d * 7
        p.color = 0x29FFFFFF; c.drawLine(x, y, x + w, y, p); p.color = col; c.drawLine(x, y, x + w * part.coerceIn(.01f, 1f), y, p)
    }

    private fun battery(c: Canvas) {
        val r = card(c)
        val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val pct = i?.let { it.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / maxOf(1, it.getIntExtra(BatteryManager.EXTRA_SCALE, 100)) } ?: 0
        val on = (i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val rad = min(r.width(), r.height()) * .36f; val x = r.centerX(); val y = r.centerY()
        val col = if (pct <= 15 && !on) 0xFFFF6464.toInt() else if (on) 0xFF5BE584.toInt() else accent
        p.reset(); p.isAntiAlias = true; p.style = Paint.Style.STROKE; p.strokeWidth = rad * .2f; p.strokeCap = Paint.Cap.ROUND
        p.color = 0x29FFFFFF; c.drawCircle(x, y, rad, p); p.color = col; c.drawArc(x - rad, y - rad, x + rad, y + rad, -90f, 3.6f * pct, false, p)
        face(rad * .62f, 700, Color.WHITE, Paint.Align.CENTER); c.drawText("$pct%", x, y + rad * .14f, p)
        face(rad * .24f, 500, 0xB3FFFFFF.toInt(), Paint.Align.CENTER); c.drawText(if (on) "Charging" else "Battery", x, y + rad * .48f, p)
    }

    private fun storage(c: Canvas) {
        val r = card(c); val s = StatFs(Environment.getDataDirectory().path)
        val free = s.availableBytes / 1e9; val all = s.totalBytes / 1e9; val x = r.left + d * 18; val w = r.width() - d * 36
        val t = min(d * 15, r.height() * .22f)
        face(t, 700); val msg = "%.0f GB free".format(free); fit(msg, w); c.drawText(msg, x, r.centerY() - t * .35f, p)
        bar(c, x + d * 3, r.centerY() + t * .75f, w - d * 6, (1 - free / all).toFloat(), accent)
    }

    private fun search(c: Canvas) {
        val m = d * 6; val h = min(d * 54, height - m * 2); val y = height / 2f
        val r = RectF(m, y - h / 2, width - m, y + h / 2)
        p.reset(); p.isAntiAlias = true; p.color = 0x4DFFFFFF; c.drawRoundRect(r, h / 2, h / 2, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = d; p.color = 0x59FFFFFF; c.drawRoundRect(r, h / 2, h / 2, p)
        p.color = Color.WHITE; p.strokeWidth = d * 2.4f; p.strokeCap = Paint.Cap.ROUND
        val x = r.left + d * 25; c.drawCircle(x, y - d, d * 6.5f, p); c.drawLine(x + d * 5, y + d * 4, x + d * 9, y + d * 8, p)
        face(d * 16, 500); c.drawText("Search apps and web", x + d * 21, y + d * 5.5f, p)
    }
}

fun Main.tapGadget(g: Gadget) = when (g) {
    Gadget.CLOCK, Gadget.ANALOG -> go(Intent(AlarmClock.ACTION_SHOW_ALARMS))
    Gadget.MONTH, Gadget.TODAY -> go(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR))
    Gadget.BATTERY -> go(Intent(Intent.ACTION_POWER_USAGE_SUMMARY))
    Gadget.STORAGE -> go(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
    Gadget.SEARCH -> root.openSearch()
}
