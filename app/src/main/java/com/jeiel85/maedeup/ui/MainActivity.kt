package com.jeiel85.maedeup.ui

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.jeiel85.maedeup.core.Untying
import com.jeiel85.maedeup.core.Spot
import com.jeiel85.maedeup.core.Knot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random

class MainActivity : ComponentActivity() {
    private lateinit var sound: Sound
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sound = Sound(this)
        val sp = getSharedPreferences("play", Context.MODE_PRIVATE)
        setContent {
            var number by remember { mutableIntStateOf(sp.getInt("knot", 1)) }
            var album by rememberSaveable { mutableStateOf(false) }
            var on by remember { mutableStateOf(sp.getBoolean("sound", true)) }
            val untying = remember(number) { Untying(Knot(number), sp.getString("log", "").orEmpty()) }
            val hour = if (album) CLOTHS[0] else untying.knot.cloth
            sound.on = on
            LaunchedEffect(hour) { (if (hour.ground.luminance() < .4f) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)).let { enableEdgeToEdge(it, it) } }
            MaterialTheme(lightColorScheme(primary = hour.ink, surface = hour.ground, onSurface = hour.ink)) {
                Box(Modifier.fillMaxSize().background(hour.ground)) {
                    if (album) Album(if (untying.done) number else number - 1, hour) { album = false }
                    else key(number) {
                        Play(untying, sound, on, { on = !on; sp.edit { putBoolean("sound", on) } }, { sp.edit { putString("log", it) } }, { album = true }) {
                            sp.edit { putInt("knot", number + 1); putString("log", "") }; number++
                        }
                    }
                }
            }
        }
    }
    override fun onDestroy() { sound.release(); super.onDestroy() }
}

private val WORDS = listOf("엉킨 줄도 한 가닥씩 풀려요.", "서두르지 않으면 매듭은 풀려요.", "줄은 제 길을 알고 있어요.", "하나를 옮기면 둘이 풀리기도 해요.", "오늘도 매듭 하나를 풀었어요.")

private class Mote(var at: Offset, val speed: Offset, var life: Float, val size: Float, val beat: Float, val hue: Int)

@Composable
private fun Play(untying: Untying, sound: Sound, soundOn: Boolean, setSound: () -> Unit, save: (String) -> Unit, album: () -> Unit, next: () -> Unit) {
    val knot = untying.knot; val cloth = knot.cloth; val count = knot.count
    val haptic = LocalHapticFeedback.current
    var version by remember { mutableIntStateOf(0) }
    var time by remember { mutableFloatStateOf(0f) }
    var finished by remember { mutableStateOf(untying.done) }
    // What is drawn runs a little behind what has happened: where every bead is drawn, in the measure of the board, on its way to where it lies.
    val shown = remember { Array(count) { untying.at(it).let { s -> Offset(s.x.toFloat(), s.y.toFloat()) } } }
    val motes = remember { ArrayList<Mote>() }
    // The bead a finger holds (or -1), the place it is held over, and how many tangles there are with it there.
    var held by remember { mutableIntStateOf(-1) }
    var grip by remember { mutableStateOf(Spot(0, 0)) }
    var tangles by remember { mutableIntStateOf(untying.crossings) }
    // How tall the panel of an undone knot is, and how far the board has moved up out of its way.
    var panel by remember { mutableIntStateOf(0) }
    var rise by remember { mutableFloatStateOf(if (untying.done) 1f else 0f) }
    // How tall the bars at the top and at the bottom really are: large type makes them taller than reckoned.
    var head by remember { mutableIntStateOf(0) }
    var foot by remember { mutableIntStateOf(0) }

    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val px = LocalDensity.current.density
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        // The bars stand beside the board only where the window is wide enough for a column of them; a window a little wider than tall keeps them above and below.
        val wide = w > h && w >= 500 * px; val bar = 60 * px; val gap = 16 * px
        val side = if (wide) maxOf(.42f, 300 * px / w).coerceAtMost(.62f) else 1f
        val top = maxOf(bar, head.toFloat())
        val area = if (wide) Rect(gap, gap, w * (1f - side), h - gap) else Rect(gap, top + 8 * px, w - gap, h - maxOf(bar, foot.toFloat()) - 16 * px)
        val frame = remember(w, h, head, foot) { Frame.within(area) }
        // A drag goes on over a board that changes under it (the window is turned, or a bar grows): the gesture always asks for the board as it is now.
        val board by androidx.compose.runtime.rememberUpdatedState(frame)
        // Where the undone knot lies: above the panel, where the panel would lie over it and leaves room enough.
        val above = remember(w, h, panel, head, foot) { if (!wide && panel > 0 && h - panel - top - 16 * px >= area.height * .45f) Frame.within(Rect(gap, top + 8 * px, w - gap, h - panel - 12 * px)) else null }

        /** Where every bead lies, the one a finger holds lying where it is held. */
        fun lay(): List<Spot> = if (held in 0 until count) untying.lay.toMutableList().also { it[held] = grip } else untying.lay
        /** A bead has gone back where it belongs, by the bulb or by a screen reader: the count follows, and the move is kept. */
        fun sent() { tangles = untying.crossings; version++; sound.place(untying.count); haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); save(untying.log) }

        LaunchedEffect(w, h) {
            var last = 0L
            while (true) withFrameNanos { t ->
                val dt = if (last == 0L) 0f else ((t - last) / 1e9f).coerceAtMost(.04f); last = t
                var moving = false
                for (b in 0 until count) if (b != held) {
                    val goal = untying.at(b).let { Offset(it.x.toFloat(), it.y.toFloat()) }; val d = goal - shown[b]
                    if (d.getDistanceSquared() > .5f) { moving = true; shown[b] += d * minOf(1f, dt * 13f) } else shown[b] = goal
                }
                // The board is drawn anew only while something on it moves.
                if (moving || held >= 0 || finished || motes.isNotEmpty()) time += dt
                if (!finished && untying.done && !moving && held < 0) { finished = true; sound.bowl(); haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                if (finished && rise < 1f) rise = (rise + dt / .6f).coerceAtMost(1f)
                motes.removeAll { f -> f.at += f.speed * dt; f.life -= dt * .14f; f.life <= 0 }
                if (finished && motes.size < 24 && Random.nextFloat() < dt * 5) motes += Mote(Offset(Random.nextFloat() * w, -8 * px + Random.nextFloat() * h * .4f), Offset((Random.nextFloat() - .5f) * 22 * px, (18 + Random.nextFloat() * 26) * px), 1f, (2.5f + Random.nextFloat() * 2.5f) * px, Random.nextFloat() * 6f, Random.nextInt(BEADS.size))
            }
        }

        Canvas(Modifier.fillMaxSize().pointerInput(px) {
            awaitEachGesture {
                val down = awaitFirstDown(); if (finished || untying.done) return@awaitEachGesture
                val bead = board.beadAt(down.position, shown, maxOf(board.bead * 1.6f, 24 * px)) ?: return@awaitEachGesture
                down.consume(); val before = untying.crossings
                // The bead keeps under the finger the place it was caught at.
                val hold = board.at(shown[bead]) - down.position
                grip = untying.at(bead); held = bead; version++
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                // Where the bead is let go: nowhere when the touch is taken away, by the system or with this screen.
                var end: Spot? = null
                try {
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        // A touch that the system takes away comes as a lift already used up: the bead is not moved for that.
                        val taken = !change.pressed && change.isConsumed
                        val spot = board.spot(change.position + hold)
                        if (spot != grip) {
                            grip = spot; shown[bead] = Offset(spot.x.toFloat(), spot.y.toFloat())
                            val now = knot.crossings(lay())
                            if (now != tangles) { if (now < tangles) sound.tok(.1f); tangles = now; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                        }
                        change.consume()
                        if (!change.pressed) { if (!taken) end = grip; break }
                    }
                } finally {
                    // Whatever ended the drag, the bead is held no more; one that was not moved after all glides back to where it lies.
                    held = -1
                    end?.let { if (untying.move(bead, it.x, it.y)) { if (untying.crossings < before) sound.place(untying.count) else sound.tok(.12f); save(untying.log) } }
                    tangles = untying.crossings; version++
                }
            }
        }) {
            time; version
            val seen = if (above != null && rise > 0f) frame.towards(above, rise * rise * (3 - 2 * rise)) else frame
            mat(seen, cloth)
            val now = lay(); val snag = knot.tangles(now); val crowd = knot.crowds(now)
            val free = if (finished) androidx.compose.ui.graphics.lerp(cloth.cord, GOLD, .75f * rise) else cloth.cord
            // Cords that lie free first, the tangled ones over them.
            for (over in 0..1) for ((i, link) in knot.links.withIndex()) if (snag[i] == (over == 1)) cord(seen.at(shown[link.first]), seen.at(shown[link.second]), if (snag[i]) SNAG else free, seen.scale * CORD)
            for (b in 0 until count) if (b != held) bead(seen.at(shown[b]), seen.bead * if (finished) 1f + .05f * sin(time * 2.2f + b) else 1f, BEADS[b % BEADS.size], 0f, if (crowd[b]) SNAG else null)
            if (held in 0 until count) bead(seen.at(shown[held]), seen.bead, BEADS[held % BEADS.size], 1f, if (crowd[held]) SNAG else null)
            for (f in motes) { val a = (f.life * 3).coerceAtMost(1f); drawCircle(BEADS[f.hue].copy(alpha = .9f * a), f.size * (.8f + .2f * sin(time * 3f + f.beat)), f.at + Offset(sin(time * 1.2f + f.beat) * 6 * px, 0f)) }
        }
        // The knot as a screen reader meets it: the board, and every bead with the beads it is tied to. A bead can be sent to where it lies free.
        val crowded = if (version >= 0) untying.crowded else 0
        val saying = if (finished) "${knot.number}번째 매듭을 다 풀었어요" else "${knot.number}번째 매듭, 구슬 ${count}개, 줄 ${knot.links.size}개, 엉킨 곳 ${tangles}군데"
        frame.mat.let { m -> Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset(m.left.roundToInt(), m.top.roundToInt()) }.size((m.width / px).dp, (m.height / px).dp).semantics { contentDescription = saying }) }
        if (version >= 0 && !finished) {
            val snag = knot.tangles(untying.lay); val crowd = knot.crowds(untying.lay); val size = maxOf(frame.bead * 2, 8f)
            for (b in 0 until count) {
                val tied = knot.links.filter { it.first == b || it.second == b }
                val words = "${b + 1}번 구슬, ${tied.joinToString("·") { (if (it.first == b) it.second else it.first).plus(1).toString() }}번 구슬과 이어짐, 엉킨 줄 ${tied.count { snag[knot.links.indexOf(it)] }}개" + if (crowd[b]) ", 다른 구슬과 너무 가까움" else ""
                val at = frame.at(untying.at(b))
                Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset((at.x - size / 2).roundToInt(), (at.y - size / 2).roundToInt()) }.size((size / px).dp).semantics {
                    contentDescription = words
                    onClick("풀리는 자리로 보내기") { if (held < 0 && untying.home(b)) sent(); true }
                })
            }
        }
        Row(Modifier.align(Alignment.TopEnd).fillMaxWidth(side).heightIn(min = 60.dp).onSizeChanged { head = it.height }.padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${knot.number}번째 매듭", fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, color = cloth.ink, maxLines = 1, softWrap = false)
                Text(if (finished) "다 풀렸어요 · ${cloth.name}" else "엉킨 곳 ${tangles} · ${cloth.name}", color = cloth.ink, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            Tool(if (soundOn) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff, if (soundOn) "소리 끄기" else "소리 켜기", cloth.ink, setSound)
            Tool(Icons.Outlined.GridView, "풀어낸 매듭 보기", cloth.ink, album)
        }
        if (!finished) Row(Modifier.align(if (wide) Alignment.BottomEnd else Alignment.BottomCenter).fillMaxWidth(side).heightIn(min = 60.dp).onSizeChanged { if (!wide) foot = it.height }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (tangles == 0 && crowded > 0 && held < 0) "구슬끼리 너무 가까워요. 조금 떼어 놓아 주세요" else if (untying.count > 0 && version >= 0) "${untying.count}번 옮겼어요"
                else if (knot.number == 1) "구슬을 끌어 옮겨요. 줄이 서로 가로지르지 않게 풀어 주세요" else if (knot.number == 2) "붉은 줄이 엉킨 줄이에요" else if (knot.number == 3) "구슬이 늘었어요. 하나씩 바깥으로 빼 보세요" else "",
                Modifier.weight(1f).padding(start = 4.dp), color = cloth.ink, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Tool(Icons.AutoMirrored.Outlined.Undo, "하나 되돌리기", cloth.ink) { if (held < 0 && untying.undo()) { tangles = untying.crossings; version++; save(untying.log); sound.tok(.18f) } }
            Tool(Icons.Outlined.Lightbulb, "구슬 하나 풀어 주기", cloth.ink) { if (held < 0 && untying.help() != null) sent() }
        }
        // The panel stays under the top bar, so the sound and album buttons can still be pressed; a window too low for both gives the panel all of its height.
        AnimatedVisibility(finished, Modifier.align(if (wide) Alignment.CenterEnd else Alignment.BottomCenter).padding(top = if (h / px >= 320) (top / px).dp else 0.dp).fillMaxWidth(side), enter = slideInVertically { it / 2 } + fadeIn()) {
            Column(Modifier.onSizeChanged { panel = it.height }.verticalScroll(rememberScrollState()).background(cloth.ground.copy(alpha = .94f)).padding(24.dp)) {
                Text("줄 ${knot.links.size}가닥이\n모두 풀렸어요", color = cloth.ink, fontSize = 30.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold)
                Text("구슬을 ${untying.count}번 옮겨 풀었어요. " + WORDS[knot.number % WORDS.size], Modifier.padding(top = 8.dp, bottom = 20.dp), color = cloth.ink, fontSize = 16.sp)
                Button(next, Modifier.widthIn(max = 360.dp).fillMaxWidth().height(56.dp), shape = RoundedCornerShape(28.dp), colors = ButtonDefaults.buttonColors(cloth.ink, cloth.ground)) { Text("다음 매듭으로", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}
@Composable
private fun Tool(icon: ImageVector, name: String, ink: Color, onClick: () -> Unit) = IconButton(onClick) { Icon(icon, name, tint = ink) }

@Composable
private fun Album(done: Int, hour: Cloth, back: () -> Unit) {
    BackHandler(onBack = back)
    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = WindowInsets.safeDrawing.add(WindowInsets(16.dp, 0.dp, 16.dp, 24.dp)).asPaddingValues(), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(bottom = 8.dp)) {
                IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로", tint = hour.ink) }
                Text(if (done == 0) "아직 풀어낸 매듭이\n없어요" else "풀어낸 매듭\n${done}개", fontSize = 28.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold, color = hour.ink)
            }
        }
        items(done) { k ->
            val i = done - k
            // Drawn once and off the main thread, so that scrolling only moves pictures.
            val card by produceState<Pair<Knot, ImageBitmap>?>(null, i) { value = withContext(Dispatchers.Default) { Knot(i).let { it to portrait(it) } } }
            val light = card?.first?.cloth ?: hour
            Column(Modifier.clip(RoundedCornerShape(20.dp)).background(if (card == null) hour.ink.copy(alpha = .08f) else lerpGround(light))) {
                Canvas(Modifier.fillMaxWidth().aspectRatio(1f).semantics { contentDescription = "${i}번째 매듭" }) {
                    card?.let { drawImage(it.second, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Medium) }
                }
                Text("${i}번째 · ${light.name}", Modifier.padding(start = 14.dp, bottom = 12.dp), color = if (card == null) hour.ink else light.ink, fontSize = 14.sp)
            }
        }
    }
}

/** A card is a little apart from the page it lies on, also when both have the same light. */
private fun lerpGround(hour: Cloth) = androidx.compose.ui.graphics.lerp(hour.ground, hour.ink, .07f)
