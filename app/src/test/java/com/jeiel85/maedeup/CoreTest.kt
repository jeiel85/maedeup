package com.jeiel85.maedeup

import com.jeiel85.maedeup.core.Knot
import com.jeiel85.maedeup.core.Spot
import com.jeiel85.maedeup.core.Untying
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class CoreTest {
    /**
     * Whether two cords have a point in common, worked out here another way than the game does: each cord as a start and a direction,
     * the place where the two lines meet as a share of each cord (between 0 and 1 for both, the ends included), and for cords along one line whether their stretches overlap.
     */
    private fun common(a: Spot, b: Spot, c: Spot, d: Spot): Boolean {
        val rx = (b.x - a.x).toLong(); val ry = (b.y - a.y).toLong(); val sx = (d.x - c.x).toLong(); val sy = (d.y - c.y).toLong()
        // A cord of no length is a point: it has a point in common with the other when it lies on it. (Without this, the sums below would call a point "along one line" with every cord.)
        if (rx == 0L && ry == 0L) return if (sx == 0L && sy == 0L) a == c else common(c, d, a, b)
        val qx = (c.x - a.x).toLong(); val qy = (c.y - a.y).toLong(); val cross = rx * sy - ry * sx
        if (cross != 0L) {
            val t = qx * sy - qy * sx; val u = qx * ry - qy * rx
            return if (cross > 0) t in 0..cross && u in 0..cross else t in cross..0 && u in cross..0
        }
        if (qx * ry - qy * rx != 0L) return false
        // Along one line: where c and d fall along the first cord, measured in its own length squared.
        val len = rx * rx + ry * ry; val t0 = qx * rx + qy * ry; val t1 = t0 + sx * rx + sy * ry
        return maxOf(minOf(t0, t1), 0L) <= minOf(maxOf(t0, t1), len)
    }

    /**
     * Whether two cords of a knot are tangled on a lay of beads, found here with [common]: cords with no bead in common that share a point,
     * and cords with one bead in common that run the same way from it, so that they share more than that bead.
     * A cord of no length (both its beads on one spot) counts as running every way: it lies on any cord from that spot.
     */
    private fun hit(k: Knot, lay: List<Spot>, i: Int, j: Int): Boolean {
        val (a, b) = k.links[i]; val (c, d) = k.links[j]; val shared = listOf(a, b).filter { it == c || it == d }
        if (shared.isEmpty()) return common(lay[a], lay[b], lay[c], lay[d])
        val joint = shared[0]; val p = lay[if (a == joint) b else a]; val q = lay[if (c == joint) d else c]; val o = lay[joint]
        return (p.x - o.x).toLong() * (q.y - o.y) - (p.y - o.y).toLong() * (q.x - o.x) == 0L && (p.x - o.x).toLong() * (q.x - o.x) + (p.y - o.y).toLong() * (q.y - o.y) >= 0
    }
    private fun pairs(k: Knot, lay: List<Spot>) = k.links.indices.sumOf { i -> (i + 1 until k.links.size).count { j -> hit(k, lay, i, j) } }
    private fun tangled(k: Knot, lay: List<Spot>) = k.links.indices.map { i -> k.links.indices.any { j -> i != j && hit(k, lay, minOf(i, j), maxOf(i, j)) } }

    private fun apart(a: Spot, b: Spot) = Math.hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble())
    private fun inside(s: Spot) = s.x in Knot.EDGE..Knot.W - Knot.EDGE && s.y in Knot.EDGE..Knot.H - Knot.EDGE

    @Test fun knotsAreLaidOutByTheirNumber() {
        for (n in 1..150) {
            val k = Knot(n)
            assertEquals("knot $n", if (n <= 2) 4 else if (n <= 4) 5 else minOf(5 + (n - 2) / 3, 14), k.count)
            assertEquals("knot $n", if (n <= 2) k.count else if (n <= 20) k.count + k.count / 2 else 2 * k.count - 3, k.links.size)
            assertTrue(k.links.all { (a, b) -> a in 0 until k.count && b in 0 until k.count && a < b }); assertEquals(k.links.size, k.links.distinct().size)
            assertEquals(k.links, k.links.sortedWith(compareBy({ it.first }, { it.second })))
            // Every bead hangs on the others by cords, and none takes more than five.
            val seen = HashSet<Int>(); val todo = ArrayDeque(listOf(0)); seen += 0
            while (todo.isNotEmpty()) { val s = todo.removeFirst(); for ((a, b) in k.links) { val t = if (a == s) b else if (b == s) a else continue; if (seen.add(t)) todo += t } }
            assertEquals("knot $n", k.count, seen.size); assertTrue((0 until k.count).all { b -> k.links.count { it.first == b || it.second == b } in 1..5 })
            // As it was made nothing is tangled, the beads lie well apart and inside the rim; at the start they lie inside the rim, apart, and tangled.
            assertEquals(k.count, k.home.size); assertEquals(k.count, k.start.size); assertTrue(k.home.all { inside(it) } && k.start.all { inside(it) })
            assertTrue("knot $n", k.tangles(k.home).none { it }); assertEquals(0, k.crossings(k.home)); assertTrue(k.crowds(k.home).none { it })
            for (a in 0 until k.count) for (b in a + 1 until k.count) { assertTrue("knot $n", apart(k.home[a], k.home[b]) >= 215); assertTrue("knot $n", apart(k.start[a], k.start[b]) >= 150) }
            assertTrue("knot $n", k.crossings(k.start) >= 1); assertTrue(k.crowds(k.start).none { it })
            assertEquals(k.start, Knot(n).start); assertEquals(k.home, Knot(n).home); assertEquals(k.links, Knot(n).links)
        }
        // The first two knots are tangled in one place only; later ones in many.
        assertEquals(listOf(1, 1), listOf(Knot(1), Knot(2)).map { it.crossings(it.start) }); assertTrue((21..40).all { Knot(it).crossings(Knot(it).start) >= 20 })
    }

    @Test fun cordsThatCrossTouchOrLieOnEachOtherAreTangled() {
        fun s(x: Int, y: Int) = Spot(x, y)
        assertTrue(Knot.meet(s(0, 0), s(10, 10), s(0, 10), s(10, 0)))            // crossing
        assertFalse(Knot.meet(s(0, 0), s(10, 0), s(0, 5), s(10, 5)))             // side by side
        assertFalse(Knot.meet(s(0, 0), s(4, 4), s(6, 6), s(9, 9)))               // on one line, apart
        assertTrue(Knot.meet(s(0, 0), s(6, 6), s(4, 4), s(9, 9)))                // on one line, overlapping
        assertTrue(Knot.meet(s(0, 0), s(10, 0), s(5, 0), s(5, 7)))               // one ends on the other
        assertTrue(Knot.meet(s(0, 0), s(10, 0), s(10, 0), s(15, 9)))             // end to end
        assertFalse(Knot.meet(s(0, 0), s(10, 0), s(11, 0), s(11, 9)))            // just past the end
        assertFalse(Knot.meet(s(0, 0), s(10, 10), s(0, 1), s(9, 10)))            // close and parallel
        assertTrue(Knot.on(s(0, 0), s(10, 10), s(3, 3))); assertFalse(Knot.on(s(0, 0), s(10, 10), s(11, 11))); assertFalse(Knot.on(s(0, 0), s(10, 10), s(3, 4)))
        // On knots, with beads thrown about at random (on a coarse grid, so that beads on a cord and cords along each other do come up), the game finds the cords tangled that are found here.
        val random = Random(5); var hits = 0; var misses = 0; var onLine = 0
        for (n in 1..60) {
            val k = Knot(n)
            repeat(40) { round ->
                val step = if (round % 2 == 0) 1 else 100
                val lay = List(k.count) { Spot(Knot.EDGE + random.nextInt((Knot.W - 2 * Knot.EDGE) / step + 1) * step, Knot.EDGE + random.nextInt((Knot.H - 2 * Knot.EDGE) / step + 1) * step) }
                val here = tangled(k, lay); assertEquals("knot $n lay $lay", here, k.tangles(lay).toList())
                assertEquals("knot $n lay $lay", pairs(k, lay), k.crossings(lay))
                hits += here.count { it }; misses += here.count { !it }
                if (step == 100 && k.links.any { (a, b) -> (0 until k.count).any { it != a && it != b && Knot.on(lay[a], lay[b], lay[it]) } }) onLine++
            }
        }
        assertTrue("$hits tangled, $misses free, $onLine lays with a bead on a cord", hits > 3000 && misses > 3000 && onLine > 30)
    }

    @Test fun aBeadIsMovedAnywhereInsideTheRim() {
        val k = Knot(6); val untying = Untying(k)
        assertEquals(k.start, untying.lay); assertEquals(0, untying.count)
        assertTrue(untying.move(2, 400, 500)); assertEquals(Spot(400, 500), untying.at(2)); assertEquals("2:400:500", untying.log); assertEquals(1, untying.count)
        // The place it lies on already, a place off the board or in its rim, and a bead that is none are no moves.
        assertFalse(untying.move(2, 400, 500)); assertFalse(untying.move(1, Knot.EDGE - 1, 500)); assertFalse(untying.move(1, 500, Knot.H - Knot.EDGE + 1)); assertFalse(untying.move(1, -5, 500))
        assertFalse(untying.move(-1, 400, 400)); assertFalse(untying.move(k.count, 400, 400)); assertEquals(1, untying.count)
        assertTrue(untying.move(1, Knot.EDGE, Knot.H - Knot.EDGE)); assertTrue(untying.move(2, Knot.W - Knot.EDGE, Knot.EDGE)); assertEquals("2:400:500,1:${Knot.EDGE}:${Knot.H - Knot.EDGE},2:${Knot.W - Knot.EDGE}:${Knot.EDGE}", untying.log)
        // The other beads stay where they were.
        assertTrue((0 until k.count).all { it == 1 || it == 2 || untying.at(it) == k.start[it] })
        assertEquals(k.crossings(untying.lay), untying.crossings); assertEquals(tangled(k, untying.lay), k.tangles(untying.lay).toList())
    }

    @Test fun theKnotIsUndoneWhenNothingIsTangledAndNoBeadsCrowd() {
        for (n in listOf(1, 5, 14, 30)) {
            val k = Knot(n); val untying = Untying(k)
            assertFalse(untying.done); assertTrue(untying.crossings >= 1); assertEquals(0, untying.crowded)
            // Bead after bead back where it lay when the knot was made: undone with the last of them at the latest, and then nothing more is taken.
            for (b in 0 until k.count) if (!untying.done) untying.move(b, k.home[b].x, k.home[b].y)
            assertTrue("knot $n", untying.done); assertEquals(0, untying.crossings); assertEquals(0, untying.crowded)
            assertFalse(untying.move(0, 500, 500)); assertNull(untying.hint()); assertNull(untying.help())
        }
        // Two beads nearer than NEAR crowd each other, and then the knot is not undone, whatever its cords do.
        // Bead 0 goes right beside where bead 1 belongs, the others go home: both crowd, until bead 0 goes home too.
        val knot = Knot(3); val two = Untying(knot)
        val near = Spot((knot.home[1].x + 40).coerceIn(Knot.EDGE, Knot.W - Knot.EDGE), (knot.home[1].y + 40).coerceIn(Knot.EDGE, Knot.H - Knot.EDGE))
        assertTrue(apart(near, knot.home[1]) > 0 && apart(near, knot.home[1]) < Knot.NEAR)
        assertTrue(two.move(0, near.x, near.y)); assertFalse(two.done)
        for (b in 1 until knot.count) assertTrue(two.move(b, knot.home[b].x, knot.home[b].y))
        assertEquals(2, two.crowded); assertTrue(knot.crowds(two.lay)[0] && knot.crowds(two.lay)[1]); assertFalse(two.done)
        assertEquals(0, two.hint()); assertEquals(0, two.help()); assertTrue(two.done); assertEquals(0, two.crowded)
    }

    @Test fun helpUndoesEveryKnotBeadByBead() {
        for (n in 1..150) {
            val k = Knot(n); val untying = Untying(k); var presses = 0
            while (!untying.done) {
                val bead = untying.hint(); assertNotNull("knot $n", bead); assertTrue(untying.at(bead!!) != k.home[bead])
                assertEquals(bead, untying.help()); assertEquals(k.home[bead], untying.at(bead)); presses++
                assertTrue("knot $n", presses <= k.count)
            }
            // From wherever a player may have dragged the beads, too.
            val lost = Untying(k); val random = Random(n * 5L); var more = 0
            repeat(12) { lost.move(random.nextInt(k.count), Knot.EDGE + random.nextInt(Knot.W - 2 * Knot.EDGE), Knot.EDGE + random.nextInt(Knot.H - 2 * Knot.EDGE)) }
            while (!lost.done) { assertNotNull(lost.help()); more++; assertTrue("knot $n", more <= k.count) }
        }
        // Any bead can be sent home by itself: once, and not a bead that is none.
        val k = Knot(8); val sent = Untying(k)
        assertTrue(sent.home(3)); assertEquals(k.home[3], sent.at(3)); assertEquals("3:${k.home[3].x}:${k.home[3].y}", sent.log)
        assertFalse(sent.home(3)); assertFalse(sent.home(-1)); assertFalse(sent.home(k.count)); assertEquals(1, sent.count)
        // The gentle first knots, tangled in one place, take help one or two beads.
        assertTrue((1..2).all { n -> val u = Untying(Knot(n)); var p = 0; while (!u.done) { u.help(); p++ }; p <= 2 })
    }

    @Test fun theLastMoveCanBeTakenBack() {
        val k = Knot(9); val untying = Untying(k)
        assertFalse(untying.undo())
        untying.move(0, 300, 300); untying.move(4, 600, 800); untying.move(0, 350, 900)
        assertTrue(untying.undo()); assertEquals(Spot(300, 300), untying.at(0)); assertEquals(Spot(600, 800), untying.at(4)); assertEquals("0:300:300,4:600:800", untying.log)
        assertTrue(untying.undo()); assertEquals(k.start[4], untying.at(4)); assertTrue(untying.undo()); assertEquals(k.start, untying.lay); assertEquals("", untying.log)
        assertFalse(untying.undo())
        // An undone knot stays undone.
        while (!untying.done) untying.help()
        val log = untying.log; assertFalse(untying.undo()); assertEquals(log, untying.log)
        untying.reset(); assertEquals("", untying.log); assertEquals(k.start, untying.lay); assertFalse(untying.done)
    }

    @Test fun whatWasMovedIsWrittenDownAndReadBack() {
        val k = Knot(17); val untying = Untying(k); val random = Random(2)
        repeat(8) { untying.move(random.nextInt(k.count), Knot.EDGE + random.nextInt(Knot.W - 2 * Knot.EDGE), Knot.EDGE + random.nextInt(Knot.H - 2 * Knot.EDGE)) }
        assertEquals(8, untying.count)
        val again = Untying(k, untying.log)
        assertEquals(untying.log, again.log); assertEquals(untying.lay, again.lay); assertEquals(untying.crossings, again.crossings)
        // A log with a move that could not have been made, or that is not a log at all, is not used.
        for (bad in listOf("0:5:500", "0:500:${Knot.H}", "${k.count}:500:500", "-1:500:500", "0:500", "0:500:500:1", "a:b:c", "0;500;500", "0:500.5:500", "0:400:400,0:400:400")) {
            val fresh = Untying(k, bad); assertEquals(bad, "", fresh.log); assertEquals(k.start, fresh.lay)
        }
        assertEquals("", Untying(k, "").log); assertEquals("0:400:400", Untying(k, ",0:400:400,,").log)
        // The log of an undone knot reads back as undone, and a log that goes on after that is not used.
        while (!untying.done) untying.help()
        assertTrue(Untying(k, untying.log).done); assertEquals("", Untying(k, untying.log + ",0:500:500").log)
    }
}
