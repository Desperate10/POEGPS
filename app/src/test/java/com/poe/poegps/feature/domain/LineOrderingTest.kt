package com.poe.poegps.feature.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LineOrderingTest {

    // poles ~11 m apart going north; GIS stores them in no particular order
    private fun pole(name: String, step: Int, east: Int = 0) = GisPoint(name, 50.0 + step * 0.0001, 34.0 + east * 0.0001)
    private fun at(p: GisPoint, jitterM: Double = 0.0) = (p.lat + jitterM / 111_320.0) to p.lng

    private val p1 = pole("1", 1)
    private val p2 = pole("2", 2)
    private val p3 = pole("3", 3)
    private val p4 = pole("4", 4)
    private val t1 = pole("1", 3, east = 1)   // a tap pole that reuses the name "1"
    private val t2 = pole("2", 3, east = 2)

    @Test
    fun `main line order comes from its geometry, not from the table`() {
        val shapes = listOf(GisShape("ПЛ-0,4 кВ Л-1", listOf(at(p1), at(p2), at(p3), at(p4))))
        val result = LineOrdering.order("ПЛ-0,4 кВ Л-1", listOf(p3, p1, p4, p2), shapes)
        assertTrue(result.fromShape)
        assertEquals(listOf("1", "2", "3", "4"), result.poles.map { it.name })
    }

    @Test
    fun `a stub drawing under the same name doesn't hide the real one`() {
        // PO-F-23-L1740: a 2-point stub, both points the same, sent before the 145-vertex line
        val stub = GisShape("Л-1", listOf(50.1 to 34.1, 50.1 to 34.1))
        val real = GisShape("Л-1", listOf(at(p1), at(p2), at(p3), at(p4)))
        val result = LineOrdering.order("Л-1", listOf(p3, p1, p4, p2), listOf(stub, real))
        assertTrue(result.fromShape)
        assertEquals(listOf("1", "2", "3", "4"), result.poles.map { it.name })
    }

    @Test
    fun `a line GIS draws in pieces under its name loads whole`() {
        // PO-F-05-L0008: 9-17, 18а-32 and 33-77 drawn apart (a cable between 32 and 33), the longest last,
        // the middle one drawn backwards, plus a stub off the line
        val p5 = pole("5", 5); val p6 = pole("6", 6); val p7 = pole("7", 7); val p8 = pole("8", 8); val p9 = pole("9", 9)
        val shapes = listOf(
            GisShape("Л-1", listOf(at(p1), at(p2))),
            GisShape("Л-1", listOf(at(p5), at(p4), at(p3))),
            GisShape("Л-1", listOf(50.2 to 34.2, 50.2 to 34.2)),
            GisShape("Л-1", listOf(at(p6), at(p7), at(p8), at(p9))),
        )
        val result = LineOrdering.order("Л-1", listOf(p8, p3, p1, p9, p6, p5, p2, p4, p7), shapes)
        assertTrue(result.fromShape)
        assertEquals(listOf("1", "2", "3", "4", "5", "6", "7", "8", "9"), result.poles.map { it.name })
    }

    @Test
    fun `pieces join on also when the drawings are named unlike the line`() {
        // PO-F-05-L0008 again: the drawings say "ПЛ-10 кВ …", the line "ПЛ-10кВ …"
        val p5 = pole("5", 5)
        val shapes = listOf(
            GisShape("ПЛ-10 кВ Л-1", listOf(at(p1), at(p2))),
            GisShape("ПЛ-10 кВ Л-1", listOf(at(p3), at(p4), at(p5))),
            GisShape("Відп. від оп. 3 до оп. 1", listOf(at(p3), at(t1), at(t2))),
        )
        val result = LineOrdering.order("ПЛ-10кВ Л-1", listOf(p5, t1, p1, p3, t2, p2, p4), shapes)
        assertTrue(result.fromShape)
        assertEquals(listOf(p1, p2, p3, p4, p5), result.poles)
    }

    @Test
    fun `a piece hanging from the middle of the line is not joined on`() {
        // drawn under the line's name but off pole 2: joined to an end it would draw a span 4 → t1
        val shapes = listOf(
            GisShape("Л-1", listOf(at(p1), at(p2), at(p3), at(p4))),
            GisShape("Л-1", listOf(at(pole("x", 2, east = 1)), at(pole("y", 2, east = 2)))),
        )
        val x = pole("x", 2, east = 1); val y = pole("y", 2, east = 2)
        assertEquals(listOf(p1, p2, p3, p4), LineOrdering.order("Л-1", listOf(p1, p2, p3, p4, x, y), shapes).poles)
    }

    @Test
    fun `a tap's pieces are not joined`() {
        val tap = "Відп. від оп. 1 до оп. 2"
        val shapes = listOf(
            GisShape(tap, listOf(at(p1), at(p2), at(p3))),
            GisShape(tap, listOf(at(p4), at(pole("5", 5)))),
        )
        assertEquals(listOf(p1, p2, p3), LineOrdering.order(tap, listOf(p1, p2, p3, p4, pole("5", 5)), shapes).poles)
    }

    @Test
    fun `a piece that only repeats poles of the line adds nothing`() {
        val shapes = listOf(
            GisShape("Л-1", listOf(at(p1), at(p2), at(p3), at(p4))),
            GisShape("Л-1", listOf(at(p2), at(p3))),
        )
        assertEquals(listOf(p1, p2, p3, p4), LineOrdering.order("Л-1", listOf(p1, p2, p3, p4), shapes).poles)
    }

    @Test
    fun `vertices drawn a little off the poles still match`() {
        val shapes = listOf(GisShape("Л-1", listOf(at(p1, 1.5), at(p2, -2.0), at(p3, 2.5))))
        assertEquals(listOf("1", "2", "3"), LineOrdering.order("Л-1", listOf(p1, p2, p3), shapes).poles.map { it.name })
    }

    @Test
    fun `tap poles are not loaded into the main line`() {
        val shapes = listOf(
            GisShape("Л-1", listOf(at(p1), at(p2), at(p3), at(p4))),
            GisShape("Відп. від оп. 3 до оп. 1", listOf(at(p3), at(t1), at(t2))),
        )
        val result = LineOrdering.order("Л-1", listOf(p1, t1, p2, t2, p3, p4), shapes)
        assertEquals(listOf(p1, p2, p3, p4), result.poles)
    }

    @Test
    fun `line name differing only in case still finds the geometry`() {
        val shapes = listOf(GisShape("ПЛ-0,4 кВ Л-1", listOf(at(p1), at(p2))))
        assertTrue(LineOrdering.order("ПЛ-0,4 КВ Л-1", listOf(p2, p1), shapes).fromShape)
    }

    @Test
    fun `a main line drawn under another name or none is found by its poles`() {
        for (drawn in listOf("", "ПЛ-10 кВ Л-3 (як у ГІС)")) {
            val shapes = listOf(
                GisShape(drawn, listOf(at(p1), at(p2), at(p3), at(p4))),
                GisShape("Відп. від оп. 3 до оп. 1", listOf(at(p3), at(t1), at(t2))),
            )
            val result = LineOrdering.order("Л-1", listOf(p4, t1, p2, t2, p3, p1), shapes)
            assertTrue(result.fromShape)
            assertEquals(listOf(p1, p2, p3, p4), result.poles)
        }
    }

    @Test
    fun `a tap GIS doesn't draw yet is not given the main line's poles`() {
        val shapes = listOf(GisShape("", listOf(at(p1), at(p2), at(p3), at(p4))))
        val result = LineOrdering.order("Відп. від оп. 3 до оп. 999", listOf(p1, p2, p3, p4), shapes)
        assertFalse(result.fromShape)
    }

    @Test
    fun `two drawings through as many poles give no main line`() {
        val shapes = listOf(
            GisShape("", listOf(at(p1), at(p2))),
            GisShape("", listOf(at(p3), at(p4))),
        )
        val result = LineOrdering.order("Л-1", listOf(p1, p2, p3, p4), shapes)
        assertFalse(result.fromShape)
    }

    @Test
    fun `no geometry at all orders by number with letters after their number`() {
        val poles = listOf("10", "2", "13а", "1", "13", "13/1").map { GisPoint(it, 50.0, 34.0) }
        assertEquals(listOf("1", "2", "10", "13", "13/1", "13а"), LineOrdering.order("Л-1", poles, emptyList()).poles.map { it.name })
    }
}
