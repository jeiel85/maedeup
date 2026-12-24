package com.jeiel85.maedeup.core

/** One knot being undone: the beads moved so far. [log] is an earlier [Untying.log]. */
class Untying(val knot: Knot, log: String = "") {
    private val spots = knot.start.toMutableList()
    private val moves = ArrayList<Pair<Int, Spot>>()

    init {
        // A log is used only when every move in it could have been made.
        val old = log.split(",").filter { it.isNotEmpty() }
        if (!old.all { m -> m.split(":").let { it.size == 3 && it.all { n -> n.toIntOrNull() != null } && move(it[0].toInt(), it[1].toInt(), it[2].toInt()) } }) reset()
    }

    fun reset() { for (i in spots.indices) spots[i] = knot.start[i]; moves.clear() }

    /** Where bead [bead] lies. */
    fun at(bead: Int) = spots[bead]
    /** Where every bead lies. */
    val lay: List<Spot> get() = spots
    val log get() = moves.joinToString(",") { "${it.first}:${it.second}" }
    /** How many moves have been made. */
    val count get() = moves.size
    /** How many pairs of cords are tangled, and how many beads crowd another. */
    val crossings get() = knot.crossings(spots)
    val crowded get() = knot.crowds(spots).count { it }
    val done get() = crossings == 0 && crowded == 0

    /** Moves [bead] to ([x], [y]). False for a bead that is none, a place off the board or too near its rim, the place the bead lies on already, or once the knot is undone. */
    fun move(bead: Int, x: Int, y: Int): Boolean {
        if (done || bead !in spots.indices || x !in Knot.EDGE..Knot.W - Knot.EDGE || y !in Knot.EDGE..Knot.H - Knot.EDGE || spots[bead] == Spot(x, y)) return false
        spots[bead] = Spot(x, y); moves += bead to Spot(x, y)
        return true
    }

    /** Takes the last move back; false when there is none, or the knot is undone. */
    fun undo(): Boolean {
        if (moves.isEmpty() || done) return false
        val keep = moves.dropLast(1); reset()
        for ((bead, spot) in keep) move(bead, spot.x, spot.y)
        return true
    }

    /**
     * A bead to put back where it lay when the knot was made: of those that lie elsewhere, the one whose going home leaves the fewest tangles (the lowest of several).
     * Null when the knot is undone. Every bead put back stays right, so the knot is undone after as many of these as there are beads, at most.
     */
    fun hint(): Int? {
        if (done) return null
        return spots.indices.filter { spots[it] != knot.home[it] }.minByOrNull { b ->
            val after = spots.toMutableList().also { it[b] = knot.home[b] }
            knot.crossings(after) * 2 + knot.crowds(after).count { it }
        }
    }

    /** Puts [bead] back where it lay when the knot was made. False for a bead that is none or lies there already, or once the knot is undone. */
    fun home(bead: Int) = bead in spots.indices && move(bead, knot.home[bead].x, knot.home[bead].y)

    /** Puts the bead [hint] names back where it lay when the knot was made, and gives it. */
    fun help(): Int? = hint()?.also { home(it) }
}
