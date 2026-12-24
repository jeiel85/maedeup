package com.jeiel85.maedeup.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.jeiel85.maedeup.core.Knot
import com.jeiel85.maedeup.core.Spot
import kotlin.math.roundToInt

/** The cloth a knot lies on: what is around it, the mat itself, its ink, and the colour of a cord that lies free. */
class Cloth(val name: String, ground: Long, mat: Long, ink: Long, cord: Long) { val ground = Color(ground); val mat = Color(mat); val ink = Color(ink); val cord = Color(cord) }
val CLOTHS = listOf(Cloth("무명", 0xFFF3E6D0, 0xFFFCF5E6, 0xFF43362A, 0xFF9B8468), Cloth("쪽빛", 0xFFDCE6F1, 0xFFF3F7FC, 0xFF24364D, 0xFF6F86A3),
    Cloth("쑥빛", 0xFFE1EBD9, 0xFFF5F9F0, 0xFF2D4030, 0xFF7C9477), Cloth("홍시", 0xFFF8E2D4, 0xFFFEF5EE, 0xFF4B2E22, 0xFFB08B76))
val Knot.cloth get() = CLOTHS[(number - 1) % CLOTHS.size]
/** The colours of the beads, by their number, the colour of a tangled cord, and the colour cords take when the knot is undone. */
val BEADS = listOf(0xFFE8836B, 0xFFF2B950, 0xFF8FC97A, 0xFF5FB8C9, 0xFF8E9BE8, 0xFFD58BD0, 0xFF6FCFA9, 0xFFF29A6B).map { Color(it) }
val SNAG = Color(0xFFE0604C); val GOLD = Color(0xFFE2A93B)
/** How big a bead is and how broad a cord, in the measure of the board. */
const val BEAD = 38f
const val CORD = 14f

/** Where the board of a knot lies on the screen: [scale] pixels to one of its thousandths, its top left corner at [origin]. */
class Frame private constructor(val scale: Float, private val origin: Offset) {
    companion object {
        /** The board as large as fits in the middle of [area]. A split screen can leave no room at all; the board is then small, never of no size. */
        fun within(area: Rect): Frame {
            val scale = minOf(area.width / Knot.W, area.height / Knot.H).coerceAtLeast(.02f)
            return Frame(scale, Offset(area.center.x - scale * Knot.W / 2, area.center.y - scale * Knot.H / 2))
        }
    }
    /** This frame on its way to [other], [t] of the way there. */
    fun towards(other: Frame, t: Float) = Frame(scale + (other.scale - scale) * t, origin + (other.origin - origin) * t)

    val mat get() = Rect(origin, Size(scale * Knot.W, scale * Knot.H))
    val bead get() = BEAD * scale
    /** Where a place on the board, in its own measure, is on the screen. */
    fun at(place: Offset) = origin + place * scale
    fun at(spot: Spot) = origin + Offset(spot.x * scale, spot.y * scale)
    /** The place on the board under [at], kept inside its rim. */
    fun spot(at: Offset) = Spot(((at.x - origin.x) / scale).roundToInt().coerceIn(Knot.EDGE, Knot.W - Knot.EDGE), ((at.y - origin.y) / scale).roundToInt().coerceIn(Knot.EDGE, Knot.H - Knot.EDGE))
    /** The bead nearest to [at] of those drawn at [lay], if one is within [reach] of it. */
    fun beadAt(at: Offset, lay: Array<Offset>, reach: Float): Int? {
        var best: Int? = null; var near = reach * reach
        for (b in lay.indices) { val d = (this.at(lay[b]) - at).getDistanceSquared(); if (d <= near) { near = d; best = b } }
        return best
    }
}

/** The mat the knot lies on, with a seam stitched round it. */
fun DrawScope.mat(frame: Frame, cloth: Cloth) {
    val r = frame.mat; val s = frame.scale
    drawRoundRect(cloth.ink.copy(alpha = .08f), r.topLeft + Offset(0f, s * 10f), r.size, CornerRadius(s * 60f))
    drawRoundRect(cloth.mat, r.topLeft, r.size, CornerRadius(s * 60f))
    val seam = r.deflate(s * 22f)
    drawRoundRect(cloth.cord.copy(alpha = .32f), seam.topLeft, seam.size, CornerRadius(s * 42f), style = Stroke(s * 4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(s * 16f, s * 12f))))
}

/** A cord from [a] to [b]: a strand of yarn, with the lighter strokes of its twist along it. */
fun DrawScope.cord(a: Offset, b: Offset, color: Color, breadth: Float) {
    drawLine(color, a, b, breadth, StrokeCap.Round)
    drawLine(Color.White.copy(alpha = .3f), a, b, breadth * .42f, StrokeCap.Butt, PathEffect.dashPathEffect(floatArrayOf(breadth * .9f, breadth * 1.1f)))
}

/** A bead of radius [r] at [at]: lifted off the mat by [lift] of the way while a finger holds it, and with a [ring] round it when it crowds another. */
fun DrawScope.bead(at: Offset, r: Float, color: Color, lift: Float = 0f, ring: Color? = null) {
    val big = r * (1f + .14f * lift)
    drawCircle(Color.Black.copy(alpha = .14f), big, at + Offset(0f, r * (.14f + .3f * lift)))
    if (ring != null) drawCircle(ring, big * 1.3f, at, style = Stroke(r * .16f))
    drawCircle(color, big, at)
    drawCircle(Color.Black.copy(alpha = .15f), big - r * .07f, at, style = Stroke(r * .14f))
    drawCircle(Color.White.copy(alpha = .5f), big * .24f, at + Offset(-big * .36f, -big * .38f))
    // The hole the cords run through.
    drawCircle(Color.Black.copy(alpha = .3f), big * .2f, at)
}

/** A knot undone, as it lay when it was made, for the album. */
fun portrait(knot: Knot, side: Int = 420) = ImageBitmap(side, side).also {
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(it), Size(side.toFloat(), side.toFloat())) {
        val frame = Frame.within(Rect(0f, 0f, side.toFloat(), side.toFloat()).deflate(side * .05f)); val cloth = knot.cloth
        drawRect(cloth.ground); mat(frame, cloth)
        for ((a, b) in knot.links) cord(frame.at(knot.home[a]), frame.at(knot.home[b]), lerp(cloth.cord, GOLD, .5f), frame.scale * CORD)
        for (b in 0 until knot.count) bead(frame.at(knot.home[b]), frame.bead, BEADS[b % BEADS.size])
    }
}
