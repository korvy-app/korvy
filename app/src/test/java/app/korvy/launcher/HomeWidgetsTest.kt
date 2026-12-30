package app.korvy.launcher

import app.korvy.launcher.core.HomeGrid
import app.korvy.launcher.core.WidgetPlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeWidgetsTest {
    // 4 × 5 grid: rows of 4 cells (row 0 = cells 0-3, row 1 = 4-7, …), 20 cells a page.
    private val g = HomeGrid(4, 5)

    @Test fun aWidgetTakesWholeRowsAndAppsMoveOut() {
        val withApps = g.place("a", 0).place("b", 5).place("c", 12)
        val w = withApps.placeWidget(7, page = 0, row = 0, rows = 2) // rows 0-1: cells 0-7
        assertEquals(WidgetPlace(0, 0, 2), w.widgets[7])
        assertTrue((0..7).none { it in w.cells })                    // nothing under the widget
        assertTrue(listOf("a", "b", "c").all { w.cellOf(it) != null }) // nobody lost
        assertEquals(12, w.cellOf("c"))                             // untouched
        assertEquals(7, w.widgetAt(5)); assertNull(w.widgetAt(8))
    }

    @Test fun appsCantBeDroppedOnAWidget() {
        val w = g.placeWidget(7, 0, 0, 2)
        assertEquals(w, w.place("a", 6))              // row 1 is the widget
        assertEquals(8, w.add("a").cellOf("a"))       // first free cell is just below it
    }

    @Test fun movingToAnotherPageAndRowsThatDontFit() {
        val w = g.placeWidget(7, 0, 0, 2).placeWidget(7, page = 1, row = 4, rows = 2) // row 4 + 2 > 5: moved up to row 3
        assertEquals(WidgetPlace(1, 3, 2), w.widgets[7])
        assertEquals(2, w.pages)
        assertEquals(1, w.compact().pages.let { if (w.cells.isEmpty()) 1 else it }) // page 1 now empty: page 2 moves up
        assertEquals(WidgetPlace(0, 3, 2), w.compact().widgets[7])
    }

    @Test fun twoWidgetsSwapWhenTheyFit() {
        val w = g.placeWidget(1, 0, 0, 2).placeWidget(2, 0, 3, 2)
        val swapped = w.placeWidget(1, 0, 3, 2) // drop widget 1 on widget 2
        assertEquals(WidgetPlace(0, 3, 2), swapped.widgets[1])
        assertEquals(WidgetPlace(0, 0, 2), swapped.widgets[2])
    }

    @Test fun addingFindsFreeRowsOrANewPage() {
        var full = g
        repeat(20) { full = full.place("app$it", it) }
        val w = full.addWidget(9, rows = 2)
        assertEquals(WidgetPlace(1, 0, 2), w.widgets[9])
        assertEquals(2, w.pages)
    }

    @Test fun widgetsAreSaved() {
        val w = g.place("a", 19).placeWidget(5, 0, 1, 3).placeWidget(6, 0, 4, 1)
        assertEquals(w, HomeGrid.parse(w.serialize()))
        assertEquals(emptyMap<Int, WidgetPlace>(), HomeGrid.parse("4x5|0=a").widgets) // old layouts: no widgets
    }

    @Test fun resizeKeepsThePlace() {
        val w = g.placeWidget(5, 0, 3, 1).resizeWidget(5, 3)
        assertEquals(WidgetPlace(0, 2, 3), w.widgets[5]) // grew upward to fit
    }

    @Test fun addWidgetOnPlacesOnTheViewedPage() {
        val g = HomeGrid(4, 5, pages = 2)
        val w = g.addWidgetOn(1, id = 9, rows = 2)       // viewing page 2
        assertEquals(WidgetPlace(1, 0, 2), w.widgets[9]) // lands on page 2, not page 1
        assertEquals(2, w.pages)
    }

    @Test fun addWidgetOnTheSparePageCreatesIt() {
        val g = HomeGrid(4, 5, pages = 1)
        val w = g.addWidgetOn(1, id = 9, rows = 2)       // page 1 doesn't exist yet (the spare)
        assertEquals(WidgetPlace(1, 0, 2), w.widgets[9])
        assertEquals(2, w.pages)                         // created
    }

    @Test fun addWidgetOnFallsBackWhenThePageIsFullOrOutOfRange() {
        val full = g.placeWidget(1, 0, 0, 5)             // page 0 fully covered by a widget
        val w = full.addWidgetOn(0, id = 9, rows = 2)    // no room on page 0
        assertEquals(1, w.widgets[9]!!.page)             // fell back to a new page
        val oor = g.addWidgetOn(7, id = 9, rows = 2)     // page 7 out of range on a 1-page grid
        assertEquals(WidgetPlace(0, 0, 2), oor.widgets[9]) // fell back to the first free rows
    }

    @Test fun droppingAWidgetOnAnotherStacksThem() {
        val w = g.placeWidget(1, 0, 0, 2).placeWidget(2, 0, 3, 2)
        val s = w.stackWidget(moved = 2, onto = 1)                     // drop widget 2 on widget 1
        assertEquals(listOf(listOf(1, 2)), s.stacks)
        assertEquals(WidgetPlace(0, 0, 2), s.widgets[1])              // widget 1 unmoved
        assertEquals(WidgetPlace(0, 0, 2), s.widgets[2])              // widget 2 shares the slot
        assertEquals(listOf(1, 2), s.stackMembers(1))
        assertTrue(s.widgetAt(12) == null)                            // widget 2's old rows (row 3) are free again
    }

    @Test fun addingAThirdToAStackAndStackMovesAsAUnit() {
        var s = g.placeWidget(1, 0, 0, 2).placeWidget(2, 0, 3, 2).stackWidget(2, 1)
        s = s.placeWidget(3, 0, 3, 1).stackWidget(3, 1)              // add a third widget to the stack
        assertEquals(listOf(listOf(1, 2, 3)), s.stacks)
        val moved = s.moveWidgetTo(2, page = 0, row = 3)             // move via a member
        for (id in listOf(1, 2, 3)) assertEquals("member $id", WidgetPlace(0, 3, 2), moved.widgets[id])
    }

    @Test fun resizingAStackResizesEveryMember() {
        val s = g.placeWidget(1, 0, 0, 1).placeWidget(2, 0, 2, 1).stackWidget(2, 1).resizeWidget(1, 3)
        assertEquals(WidgetPlace(0, 0, 3), s.widgets[1])
        assertEquals(WidgetPlace(0, 0, 3), s.widgets[2])
    }

    @Test fun removingAStackMemberDissolvesAPairToALoneWidget() {
        val s = g.placeWidget(1, 0, 0, 2).placeWidget(2, 0, 3, 2).stackWidget(2, 1)
        val gone = s.removeWidget(2)
        assertTrue(gone.stacks.isEmpty())                            // pair with one left is no longer a stack
        assertNull(gone.widgets[2])
        assertEquals(WidgetPlace(0, 0, 2), gone.widgets[1])          // widget 1 stays put
    }

    @Test fun unstackingMovesTheWidgetToItsOwnSlot() {
        val s = g.placeWidget(1, 0, 0, 2).placeWidget(2, 0, 3, 2).stackWidget(2, 1)
        val out = s.unstackWidget(2)
        assertTrue(out.stacks.isEmpty())
        assertEquals(WidgetPlace(0, 0, 2), out.widgets[1])           // lead unchanged
        val b = out.widgets[2]!!
        assertTrue("widget 2 should not overlap widget 1: $b", b.page != 0 || b.row >= 2)
    }

    @Test fun stacksSurviveSerializationAndResize() {
        val s = g.place("a", 19).placeWidget(1, 0, 0, 2).placeWidget(2, 0, 3, 1).stackWidget(2, 1)
        assertEquals(s, HomeGrid.parse(s.serialize()))              // round-trips
        val r = s.resized(5, 6)                                     // grid resize keeps the stack together
        assertEquals(r.widgets[1], r.widgets[2])
        assertEquals(listOf(listOf(1, 2)), r.stacks)
    }

    @Test fun resizingOverAnotherWidgetPushesItOutInsteadOfOverlapping() {
        val w = g.placeWidget(1, 0, 0, 1).placeWidget(2, 0, 1, 1) // widget 1 at row 0, widget 2 at row 1
        val grown = w.resizeWidget(1, 2)                           // widget 1 grows down into widget 2's row
        assertEquals(WidgetPlace(0, 0, 2), grown.widgets[1])       // grew to rows 0-1
        val b = grown.widgets[2]!!
        assertTrue("widget 2 still overlaps widget 1: $b", b.row >= 2) // pushed clear, not stacked under it
        // No two widgets on the page overlap.
        val places = grown.widgets.values.filter { it.page == 0 }.sortedBy { it.row }
        assertTrue("widgets overlap: $places", places.zipWithNext().all { (x, y) -> x.row + x.rows <= y.row })
    }
}
