package com.tarik.lumen

import org.junit.Assert.*
import org.junit.Test

class LogicTest {
    private fun app(k: String, p: Int, x: Int, y: Int, w: Int = 1, h: Int = 1) = Item(Kind.APP, p, x, y, w, h, k)

    @Test fun freeSkipsOccupiedAndOverflowsToNewPage() {
        val l = Layout(2, 2, mutableListOf(app("a", 0, 0, 0, 2, 1), app("b", 0, 0, 1)))
        l.free(1, 1).let { assertEquals(listOf(0, 1, 1), listOf(it.page, it.x, it.y)) }
        assertEquals(1, l.free(2, 1).page)
    }

    @Test fun reflowNeverOverlapsOrLosesItems() {
        val l = Layout(8, 6)
        l.items += app("w", 0, 0, 0, 5, 3)
        repeat(40) { n -> l.free(1, 1).let { l.items += app("i$n", it.page, it.x, it.y) } }
        val r = l.reflow(4, 5)
        assertEquals(41, r.items.size)
        for (i in r.items) assertTrue(r.fits(i.page, i.x, i.y, i.w, i.h, i))
    }

    @Test fun dockKeepsOrder() {
        val l = Layout(4, 4)
        listOf("a", "b", "c").forEachIndexed { n, k -> l.dockInsert(Item(Kind.APP, key = k), n) }
        l.dockInsert(l.dock[2], 0)
        assertEquals(listOf("c", "a", "b"), l.dock.map { it.key })
        l.remove(l.dock[1])
        assertEquals(listOf(0, 1), l.dock.map { it.x })
    }

    @Test fun pruneCollapsesFolderAndPages() {
        val f = Item(Kind.FOLDER, 2, 1, 1, kids = mutableListOf("a", "gone"))
        val l = Layout(4, 4, mutableListOf(app("gone", 0, 0, 0), f))
        assertTrue(l.prune { it != "gone" })
        assertEquals(Kind.APP, f.kind); assertEquals("a", f.key); assertEquals(0, f.page); assertEquals(1, l.pages)
        assertFalse(l.prune { true })
    }

    @Test fun searchRanking() {
        assertTrue(score("ca", "Calendar") > score("ca", "My Calls"))
        assertTrue(score("gm", "Google Maps") > score("gm", "Gym Tycoon"))
        assertTrue(score("cafe", "Café") == 100)
        assertEquals(0, score("xyz", "Camera")); assertEquals(0, score("", "Camera"))
    }
}
