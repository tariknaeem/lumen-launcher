package com.tarik.lumen

import java.text.Normalizer

enum class Kind { APP, FOLDER, WIDGET, BUILTIN }

const val DOCK = -1

/** One thing on the home screen. page == DOCK means the dock, where x is the order. Identity matters, so not a data class. */
class Item(
    var kind: Kind, var page: Int = 0, var x: Int = 0, var y: Int = 0, var w: Int = 1, var h: Int = 1,
    var key: String = "", var name: String = "", val kids: MutableList<String> = mutableListOf(), var widgetId: Int = -1,
)

class Spot(val page: Int, val x: Int, val y: Int)

class Layout(val cols: Int, val rows: Int, val items: MutableList<Item> = mutableListOf()) {
    val pages get() = maxOf(0, items.maxOfOrNull { it.page } ?: 0) + 1
    val dock get() = items.filter { it.page == DOCK }.sortedBy { it.x }

    fun hits(page: Int, x: Int, y: Int, w: Int = 1, h: Int = 1, except: Item? = null) = items.filter {
        it !== except && it.page == page && it.x < x + w && x < it.x + it.w && it.y < y + h && y < it.y + it.h
    }

    fun fits(page: Int, x: Int, y: Int, w: Int, h: Int, except: Item? = null) =
        x >= 0 && y >= 0 && x + w <= cols && y + h <= rows && hits(page, x, y, w, h, except).isEmpty()

    /** First free spot from page [from] on. An untouched page always fits, so this ends. */
    fun free(w: Int, h: Int, from: Int = 0): Spot {
        require(w <= cols && h <= rows)
        var p = maxOf(0, from)
        while (true) {
            for (y in 0..rows - h) for (x in 0..cols - w) if (fits(p, x, y, w, h)) return Spot(p, x, y)
            p++
        }
    }

    fun place(i: Item, s: Spot) { i.page = s.page; i.x = s.x; i.y = s.y; if (i !in items) items += i; tidy() }

    fun dockInsert(i: Item, index: Int) {
        val d = dock.filter { it !== i }.toMutableList()
        d.add(index.coerceIn(0, d.size), i)
        i.page = DOCK; i.y = 0
        d.forEachIndexed { n, it -> it.x = n }
        if (i !in items) items += i
        tidy()
    }

    fun remove(i: Item) { items.removeAll { it === i }; tidy() }

    /** Close gaps in the dock and drop empty pages. */
    fun tidy() {
        dock.forEachIndexed { n, it -> it.x = n }
        val used = items.map { it.page }.filter { it >= 0 }.distinct().sorted()
        items.forEach { if (it.page >= 0) it.page = used.indexOf(it.page) }
    }

    /** Same items on another grid size: keep positions that still fit, move the rest to the next free spot. */
    fun reflow(c: Int, r: Int): Layout {
        val out = Layout(c, r)
        items.filter { it.page == DOCK }.forEach { out.items += it }
        for (i in items.filter { it.page >= 0 }.sortedWith(compareBy({ it.page }, { it.y }, { it.x }))) {
            i.w = i.w.coerceAtMost(c); i.h = i.h.coerceAtMost(r)
            if (!out.fits(i.page, i.x, i.y, i.w, i.h)) out.free(i.w, i.h, i.page).let { i.page = it.page; i.x = it.x; i.y = it.y }
            out.items += i
        }
        out.tidy()
        return out
    }

    /** Forget apps that are gone; a folder left with one app becomes that app. */
    fun prune(alive: (String) -> Boolean): Boolean {
        var changed = items.removeAll { it.kind == Kind.APP && !alive(it.key) }
        for (f in items.filter { it.kind == Kind.FOLDER }) if (f.kids.removeAll { !alive(it) }) changed = true
        if (items.any { it.kind == Kind.FOLDER && it.kids.size < 2 }) { collapseFolders(); changed = true }
        if (changed) tidy()
        return changed
    }

    fun collapseFolders() {
        items.removeAll { it.kind == Kind.FOLDER && it.kids.isEmpty() }
        items.filter { it.kind == Kind.FOLDER && it.kids.size == 1 }.forEach { it.kind = Kind.APP; it.key = it.kids[0]; it.kids.clear(); it.name = "" }
        tidy()
    }
}

private val marks = Regex("\\p{Mn}+")
fun norm(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(marks, "").trim()

/** 0 = no match, higher = better. */
fun score(query: String, label: String): Int {
    val q = norm(query); val l = norm(label)
    if (q.isEmpty() || l.isEmpty()) return 0
    if (l == q) return 100
    if (l.startsWith(q)) return 90
    val words = l.split(' ', '-', '_', '.', '&').filter { it.isNotEmpty() }
    if (words.any { it.startsWith(q) }) return 75
    if (words.joinToString("") { it.take(1) }.startsWith(q)) return 65
    if (q in l) return 50
    var n = 0
    for (ch in l) if (n < q.length && ch == q[n]) n++
    return if (n == q.length && q.length > 1) 20 else 0
}
