package com.tarik.lumen

import android.app.Activity
import android.graphics.*
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.View

/** Debug only: every Lumen glyph in every style, for checking artwork by eye. */
class IconSheet : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val look = Look(this, Store(this))
        setContentView(object : View(this) {
            override fun onDraw(c: Canvas) {
                c.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), intArrayOf(0xFF27407A.toInt(), 0xFF8A4F8F.toInt(), 0xFFE08A5B.toInt()), null, Shader.TileMode.CLAMP) })
                val s = width / 9; var n = 0
                for (st in listOf(Style.LUMEN, Style.GLASS, Style.NIGHT, Style.TINT)) { for (g in Glyph.entries) {
                    c.drawBitmap(Icons.render(ColorDrawable(0), g, s * 7 / 8, st, Shape.SQUIRCLE, look), (n % 9) * s + s / 16f, (n / 9) * s + 90f, null); n++ } }
            }
        })
    }
}
