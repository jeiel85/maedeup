package com.jeiel85.maedeup.core

import kotlin.math.abs
import kotlin.random.Random

/** A place on the board, in thousandths of its width: across from 0 to [Knot.W], down from 0 to [Knot.H]. */
class Spot(val x: Int, val y: Int) {
    override fun equals(other: Any?) = other is Spot && other.x == x && other.y == y
    override fun hashCode() = x * 4099 + y
    override fun toString() = "$x:$y"
}

/**
 * Knot [number]: beads joined by cords. A cord runs straight from bead to bead, and the knot is undone when no two cords cross or lie on each other and no two beads crowd each other.
 * The number seeds everything, so a knot is the same for everyone. It is made undone: beads are set out apart, and cords are added, shortest first, wherever they cross nothing.
 * Then the beads are set round a ring in another order, so that the cords cross. Putting every bead back where it was made undoes it, so every knot can be undone.
 */
class Knot(val number: Int) {
    /** How many beads there are. */
    val count = if (number <= 2) 4 else if (number <= 4) 5 else minOf(5 + (number - 2) / 3, 14)
    /** The cords, each between two beads, the lower first. */
    val links: List<Pair<Int, Int>>
    /** Where the beads lay when the knot was made: a way to lay them with nothing tangled. */
    val home: List<Spot>
    /** Where the beads lie at the start. */
    val start: List<Spot>

    init {
        // The first knots have as many cords as beads; later ones half as many again, and after the twentieth nearly twice as many.
        val want = if (number <= 2) count else if (number <= 20) count + count / 2 else 2 * count - 3
        var made: Pair<List<Spot>, List<Pair<Int, Int>>>? = null; var turn = 0
        while (made == null) made = make(Random(number * 7919L + 139 + turn++ * 43L), want)
        home = made.first; links = made.second
        // Round a ring in a shuffled order: the order that tangles most of a few tried, and at least one crossing in any case.
        val random = Random(number * 7919L + 149); var best: List<Spot>? = null; var most = -1; var tries = 0
        while (tries++ < 12 || most < 1) {
            val order = (0 until count).shuffled(random); val round = List(count) { ring(order[it]) }
            val crossed = tangles(round).count { it }
            // The first two knots are gentle: the fewest crossings that still tangle them.
            val better = if (number <= 2) crossed >= 1 && (most < 1 || crossed < most) else crossed > most
            if (better) { best = round; most = crossed }
        }
        start = best!!
    }

    /** The place of the [k]th bead round the ring. */
    private fun ring(k: Int): Spot {
        val angle = 2 * Math.PI * k / count + .3
        return Spot((W / 2 + 370 * Math.cos(angle)).toInt(), (H / 2 + 450 * Math.sin(angle)).toInt())
    }

    private fun make(random: Random, want: Int): Pair<List<Spot>, List<Pair<Int, Int>>>? {
        // Beads apart from one another, as far as the board allows for their number.
        val apart = if (count <= 6) 300 else if (count <= 10) 250 else 215; val spots = ArrayList<Spot>(); var tries = 0
        while (spots.size < count && tries++ < 3000) {
            val s = Spot(EDGE + random.nextInt(W - 2 * EDGE + 1), EDGE + random.nextInt(H - 2 * EDGE + 1))
            if (spots.all { far(it, s) >= apart.toLong() * apart }) spots += s
        }
        if (spots.size < count) return null
        // Cords, shortest first: one that would cross another, lie on one, or pass close by a bead it does not join is left out. No bead takes more than five.
        val links = ArrayList<Pair<Int, Int>>(); val cords = IntArray(count)
        val pairs = (0 until count).flatMap { a -> (a + 1 until count).map { a to it } }.sortedBy { far(spots[it.first], spots[it.second]) }
        for ((a, b) in pairs) {
            if (links.size == want) break
            if (cords[a] >= 5 || cords[b] >= 5) continue
            if ((0 until count).any { it != a && it != b && near(spots[a], spots[b], spots[it], 90) }) continue
            if (tangles(spots, links + (a to b)).any { it }) continue
            links += a to b; cords[a]++; cords[b]++
        }
        if (links.size < want || !joined(links)) return null
        return spots to links.sortedWith(compareBy({ it.first }, { it.second }))
    }

    private fun joined(links: List<Pair<Int, Int>>): Boolean {
        val seen = BooleanArray(count); val todo = ArrayDeque(listOf(0)); seen[0] = true
        while (todo.isNotEmpty()) { val s = todo.removeFirst(); for ((a, b) in links) { val t = if (a == s) b else if (b == s) a else continue; if (!seen[t]) { seen[t] = true; todo += t } } }
        return seen.all { it }
    }

    /** Whether two cords are tangled with the beads lying on [spots]: they cross or touch, having no bead in common, or one lies along the other from the bead they share. */
    private fun hit(spots: List<Spot>, one: Pair<Int, Int>, other: Pair<Int, Int>): Boolean {
        val (a, b) = one; val (c, d) = other
        if (a != c && a != d && b != c && b != d) return meet(spots[a], spots[b], spots[c], spots[d])
        val joint = if (a == c || a == d) a else b; val p = spots[if (joint == a) b else a]; val q = spots[if (joint == c) d else c]
        return on(spots[joint], p, q) || on(spots[joint], q, p)
    }

    /** For every cord whether it is tangled with another, with the beads lying on [spots]. */
    fun tangles(spots: List<Spot>, links: List<Pair<Int, Int>> = this.links): BooleanArray {
        val out = BooleanArray(links.size)
        for (i in links.indices) for (j in i + 1 until links.size) if (hit(spots, links[i], links[j])) { out[i] = true; out[j] = true }
        return out
    }

    /** How many pairs of cords are tangled with each other. */
    fun crossings(spots: List<Spot>): Int {
        var n = 0
        for (i in links.indices) for (j in i + 1 until links.size) if (hit(spots, links[i], links[j])) n++
        return n
    }

    /** For every bead whether another lies within [NEAR] of it. */
    fun crowds(spots: List<Spot>) = BooleanArray(count) { a -> (0 until count).any { it != a && far(spots[a], spots[it]) < NEAR.toLong() * NEAR } }

    companion object {
        const val W = 1000; const val H = 1200
        /** No bead lies nearer to the rim of the board than this, and two beads nearer to each other than [NEAR] crowd each other. */
        const val EDGE = 70; const val NEAR = 90

        private fun far(a: Spot, b: Spot) = (a.x - b.x).toLong() * (a.x - b.x) + (a.y - b.y).toLong() * (a.y - b.y)
        /** Which side of the line from [a] to [b] the spot [c] lies on: above 0 one side, below 0 the other, 0 on the line. */
        private fun side(a: Spot, b: Spot, c: Spot) = (b.x - a.x).toLong() * (c.y - a.y) - (b.y - a.y).toLong() * (c.x - a.x)
        /** Whether [p] lies on the cord from [a] to [b], its ends included. */
        fun on(a: Spot, b: Spot, p: Spot) = side(a, b, p) == 0L && p.x in minOf(a.x, b.x)..maxOf(a.x, b.x) && p.y in minOf(a.y, b.y)..maxOf(a.y, b.y)
        /** Whether the cord from [a] to [b] and the cord from [c] to [d] have a point in common: crossing, touching and lying on each other all count. */
        fun meet(a: Spot, b: Spot, c: Spot, d: Spot): Boolean {
            val s1 = side(a, b, c); val s2 = side(a, b, d); val s3 = side(c, d, a); val s4 = side(c, d, b)
            if (((s1 > 0 && s2 < 0) || (s1 < 0 && s2 > 0)) && ((s3 > 0 && s4 < 0) || (s3 < 0 && s4 > 0))) return true
            return on(a, b, c) || on(a, b, d) || on(c, d, a) || on(c, d, b)
        }
        /** Whether [p] lies within [reach] of the cord from [a] to [b]. */
        private fun near(a: Spot, b: Spot, p: Spot, reach: Int): Boolean {
            val len = far(a, b).toDouble(); val t = (((p.x - a.x).toDouble() * (b.x - a.x) + (p.y - a.y).toDouble() * (b.y - a.y)) / len).coerceIn(0.0, 1.0)
            val dx = a.x + t * (b.x - a.x) - p.x; val dy = a.y + t * (b.y - a.y) - p.y
            return dx * dx + dy * dy < reach.toDouble() * reach
        }
    }
}
