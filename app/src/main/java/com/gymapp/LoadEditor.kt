package com.gymapp

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/* Entering a weight by loading it: plates on a bar, dumbbells in the hands, the pin in a machine. */

private const val BOTH = "Both"
private const val LEFT = "Left"
private const val RIGHT = "Right"
private const val MOST_PLATES = 8

/** Shaded like a round metal part seen from the side. */
private fun metal(color: Color) = Brush.verticalGradient(
    0f to lerp(color, Color.Black, 0.55f), 0.22f to lerp(color, Color.White, 0.35f),
    0.5f to color, 1f to lerp(color, Color.Black, 0.6f),
)

private val Steel = Color(0xFFC3CBD8)
private val Rubber = Color(0xFF7465E8)

@Composable
fun LoadEditor(e: Exercise, load: Load, onChange: (Load) -> Unit) {
    when (e.kit) {
        Kit.BAR, Kit.SLED -> PlateEditor(e, load, onChange)
        Kit.PAIR, Kit.STACKS -> PairEditor(e.kit, load, onChange)
        Kit.ONE, Kit.STACK -> SingleEditor(e.kit, load.bar) { onChange(Load(bar = it)) }
        Kit.BODY -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                if (load.bar > 0) "Body weight + ${kilos(load.bar)} kg" else "Body weight",
                fontSize = 22.sp, fontWeight = FontWeight.Black, color = Lime,
            )
            Stepper(load.bar, 2.5f, "kg extra (belt, vest or plate)", Modifier.fillMaxWidth(), max = 200f) { onChange(Load(bar = it)) }
        }
    }
}

/* ---------- Bar and leg press ---------- */

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlateEditor(e: Exercise, load: Load, onChange: (Load) -> Unit) {
    val sled = e.kit == Kit.SLED
    var side by remember(e.name) { mutableStateOf(if (load.left == load.right) BOTH else LEFT) }
    var changingBar by remember(e.name) { mutableStateOf(false) }

    // The heaviest plate sits closest to the hands, as on a real bar.
    fun List<Float>.with(kg: Float) = if (size >= MOST_PLATES) this else (this + kg).sortedDescending()
    fun add(kg: Float) = onChange(
        load.copy(
            left = if (side != RIGHT) load.left.with(kg) else load.left,
            right = if (side != LEFT) load.right.with(kg) else load.right,
        ),
    )
    fun remove(fromLeft: Boolean) {
        if ((if (fromLeft) load.left else load.right).isEmpty()) return
        val both = side == BOTH && load.left.lastOrNull() == load.right.lastOrNull()
        onChange(
            load.copy(
                left = if (fromLeft || both) load.left.dropLast(1) else load.left,
                right = if (!fromLeft || both) load.right.dropLast(1) else load.right,
            ),
        )
    }

    Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BigWeight(load.kg, Modifier.weight(1f))
            Row(Modifier.clip(RoundedCornerShape(50)).background(Bg).padding(3.dp)) {
                listOf(BOTH, LEFT, RIGHT).forEach { name ->
                    Text(
                        name,
                        Modifier.bounceClick { side = name }.clip(RoundedCornerShape(50))
                            .background(if (side == name) Violet else Bg).padding(horizontal = 14.dp, vertical = 9.dp),
                        color = if (side == name) Bg else Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().height(104.dp).clip(RoundedCornerShape(22.dp)).background(Bg).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LoadedSide(load.left, left = true, Modifier.weight(1f)) { remove(fromLeft = true) }
            if (sled) Box(
                Modifier.size(82.dp, 62.dp).clip(RoundedCornerShape(10.dp)).background(metal(Rubber)),
                contentAlignment = Alignment.Center,
            ) { Text("SLED", color = Bg, fontSize = 12.sp, fontWeight = FontWeight.Black) }
            else Box(Modifier.width(82.dp).height(8.dp).background(metal(Steel)))
            LoadedSide(load.right, left = false, Modifier.weight(1f)) { remove(fromLeft = false) }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            SideWeight("Left side", load.left.sum(), side != RIGHT, Modifier.weight(1f)) { side = LEFT }
            SideWeight(if (sled) "Sled ▾" else "Bar ▾", load.bar, changingBar, Modifier.weight(1f)) { changingBar = !changingBar }
            SideWeight("Right side", load.right.sum(), side != LEFT, Modifier.weight(1f)) { side = RIGHT }
        }
        if (changingBar) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                (if (sled) listOf(0f, 20f, 30f, 40f, 50f) else listOf(20f, 15f, 12f, 10f, 8f, 5f)).forEach { kg ->
                    Pill("${kilos(kg)} kg", load.bar == kg) { onChange(load.copy(bar = kg)) }
                }
            }
            Stepper(load.bar, 0.5f, if (sled) "kg, empty sled" else "kg, empty bar", Modifier.fillMaxWidth(), max = 200f) {
                onChange(load.copy(bar = it))
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(5.dp)) {
            plates.forEach { p -> Coin(p, Modifier.weight(1f)) { add(p.kg) } }
        }
        Text(
            when {
                side == BOTH -> "Tap a plate to add one on each side. Tap the bar to take it off."
                side == LEFT -> "Adding to your left side only. Tap the bar to take a plate off."
                else -> "Adding to your right side only. Tap the bar to take a plate off."
            },
            color = Muted, fontSize = 11.sp,
        )
    }
}

@Composable
private fun BigWeight(kg: Float, modifier: Modifier = Modifier) {
    val shown by animateFloatAsState(kg, spring(stiffness = 300f), label = "kg")
    Row(modifier, verticalAlignment = Alignment.Bottom) {
        // Whole numbers while it counts up, the exact weight once it arrives.
        Text(if (shown == kg) kilos(kg) else "${shown.roundToInt()}", fontSize = 32.sp, lineHeight = 36.sp, fontWeight = FontWeight.Black, color = Lime, maxLines = 1)
        Text(" kg", Modifier.padding(bottom = 4.dp), color = Muted, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun SideWeight(label: String, kg: Float, on: Boolean, modifier: Modifier, onClick: () -> Unit) = Column(
    modifier.bounceClick(onClick).clip(RoundedCornerShape(16.dp)).background(if (on) CardHigh else Bg).padding(vertical = 6.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Text(label, color = Muted, fontSize = 11.sp, lineHeight = 15.sp, maxLines = 1)
    Text("${kilos(kg)} kg", fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Black, maxLines = 1)
}

/** One end of the bar. The list runs from the hands outward. */
@Composable
private fun LoadedSide(side: List<Float>, left: Boolean, modifier: Modifier, remove: () -> Unit) {
    // Counting equal plates gives each its own name, so only a newly added one slides in.
    val named = side.mapIndexed { i, kg -> "$kg-${side.take(i).count { it == kg }}" to plate(kg) }
    BoxWithConstraints(
        modifier.fillMaxHeight().bounceClick(remove),
        contentAlignment = if (left) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        val wanted = named.sumOf { (_, p) -> p.width * 8.0 + 1.5 }.toFloat()
        val fit = (((maxWidth - 14.dp).value) / wanted.coerceAtLeast(1f)).coerceAtMost(1f)
        Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(3.dp)).background(metal(Steel)))
        Row(verticalAlignment = Alignment.CenterVertically) {
            @Composable
            fun Collar() = Box(Modifier.size(6.dp, 24.dp).clip(RoundedCornerShape(2.dp)).background(metal(Steel)))
            if (!left) Collar()
            (if (left) named.asReversed() else named).forEach { (name, p) ->
                key(name) {
                    val arrive = remember { Animatable(0f) }
                    LaunchedEffect(Unit) { arrive.animateTo(1f, spring(0.62f, 420f)) }
                    val color = Color(p.color)
                    Box(
                        Modifier.padding(horizontal = (0.75f * fit).dp)
                            .graphicsLayer {
                                translationX = (1 - arrive.value) * 70.dp.toPx() * if (left) -1 else 1
                                alpha = arrive.value.coerceIn(0f, 1f)
                            }
                            .size((p.width * 8 * fit).dp, (94 * p.size).dp)
                            .clip(RoundedCornerShape(4.dp)).background(metal(color)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (p.kg >= 10 && fit > 0.8f) Text(
                            kilos(p.kg), color = Bg, fontSize = 9.sp, fontWeight = FontWeight.Black, softWrap = false, maxLines = 1,
                        )
                    }
                }
            }
            if (left) Collar()
        }
    }
}

/** A plate seen from the front, to tap. */
@Composable
private fun Coin(p: Plate, modifier: Modifier, onClick: () -> Unit) {
    val color = Color(p.color)
    Box(
        modifier.aspectRatio(1f).bounceClick(onClick).clip(CircleShape)
            .drawBehind {
                drawCircle(Brush.linearGradient(listOf(lerp(color, Color.White, 0.35f), color, lerp(color, Color.Black, 0.35f))))
                drawCircle(Bg.copy(alpha = 0.28f), size.minDimension * 0.41f, style = Stroke(size.minDimension * 0.05f))
            },
        contentAlignment = Alignment.Center,
    ) { Text(kilos(p.kg), color = Bg, fontSize = if (p.kg == 1.25f) 11.sp else 14.sp, fontWeight = FontWeight.Black, softWrap = false) }
}

/* ---------- Dumbbells and machines ---------- */

@Composable
private fun PairEditor(kit: Kit, load: Load, onChange: (Load) -> Unit) {
    val left = load.left.sum()
    val right = load.right.sum()
    var linked by remember(kit) { mutableStateOf(left == right) }
    fun set(l: Float, r: Float) = onChange(Load(listOf(l), listOf(r)))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BigWeight(left + right, Modifier.weight(1f))
            Pill(if (linked) "Same both sides ✓" else "Same both sides", linked, color = Violet) {
                linked = !linked
                if (linked) set(left, left)
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            listOf(true, false).forEach { isLeft ->
                val kg = if (isLeft) left else right
                fun change(new: Float) = when {
                    linked -> set(new, new)
                    isLeft -> set(new, right)
                    else -> set(left, new)
                }
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).background(Bg).padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(if (isLeft) "Left" else "Right", color = Muted, fontSize = 12.sp)
                    Equipment(kit, kg, Modifier.fillMaxWidth().height(82.dp), ::change)
                    Stepper(kg, 2.5f, "kg", Modifier.fillMaxWidth(), max = 200f, onChange = ::change)
                }
            }
        }
    }
}

@Composable
private fun SingleEditor(kit: Kit, kg: Float, onChange: (Float) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    BigWeight(kg)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Bg).padding(10.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
    ) {
        Equipment(kit, kg, Modifier.weight(1f).height(96.dp), onChange)
        Stepper(kg, if (kit == Kit.STACK) 5f else 2.5f, "kg", Modifier.weight(1.4f), max = 400f, onChange = onChange)
    }
    if (kit == Kit.STACK) Text("Tap the stack to move the pin, or use − and +.", color = Muted, fontSize = 11.sp)
}

private const val SLABS = 15

@Composable
private fun Equipment(kit: Kit, kg: Float, modifier: Modifier, onChange: (Float) -> Unit) {
    val shown by animateFloatAsState(kg, spring(0.7f, 260f), label = "size")
    if (kit == Kit.PAIR || kit == Kit.ONE) {
        Canvas(modifier) { dumbbell(shown) }
        return
    }
    // A taller step per slab once the weight no longer fits.
    val step = when { kg <= SLABS * 5 -> 5f; kg <= SLABS * 10 -> 10f; else -> 30f }
    val change by rememberUpdatedState(onChange)
    Canvas(
        modifier.pointerInput(step) {
            detectTapGestures { at -> change((((at.y / size.height) * SLABS).toInt() + 1).coerceIn(1, SLABS) * step) }
        },
    ) { slabs(shown / step) }
}

private fun DrawScope.dumbbell(kg: Float) {
    val middle = center
    val head = ((30 + sqrt(max(0f, kg)) * 8).dp.toPx()).coerceAtMost(size.height)
    val thick = head * 0.34f
    val grip = 40.dp.toPx()
    fun part(x: Float, width: Float, height: Float, color: Color, corner: Float) = drawRoundRect(
        Brush.verticalGradient(
            0f to lerp(color, Color.Black, 0.5f), 0.25f to lerp(color, Color.White, 0.35f),
            0.55f to color, 1f to lerp(color, Color.Black, 0.55f),
            startY = middle.y - height / 2, endY = middle.y + height / 2,
        ),
        Offset(x - width / 2, middle.y - height / 2), Size(width, height), CornerRadius(corner),
    )
    part(middle.x, grip + thick, 10.dp.toPx(), Steel, 4f)
    for (way in intArrayOf(-1, 1)) {
        part(middle.x + way * (grip / 2 + thick / 2), thick, head, Rubber, 6.dp.toPx())
        part(middle.x + way * (grip / 2 + thick + 3.dp.toPx()), 6.dp.toPx(), head * 0.4f, Steel, 3.dp.toPx())
    }
}

/** A machine's weight stack: the slabs above the pin are the ones that move. */
private fun DrawScope.slabs(count: Float) {
    val height = size.height / SLABS
    val width = minOf(size.width * 0.78f, 120.dp.toPx())
    val x = (size.width - width) / 2
    drawLine(Steel, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 3.dp.toPx())
    val pin = count.roundToInt()
    for (i in 0 until SLABS) {
        val color = if (i < pin) Lime else CardHigh
        drawRoundRect(
            Brush.verticalGradient(listOf(lerp(color, Color.White, 0.25f), color, lerp(color, Color.Black, 0.3f)), i * height, (i + 1) * height),
            Offset(x, i * height), Size(width, height - 1.5.dp.toPx()), CornerRadius(2.dp.toPx()),
        )
    }
    if (pin in 1..SLABS) drawCircle(Orange, 5.dp.toPx(), Offset(x + width + 2.dp.toPx(), (pin - 0.5f) * height))
}

/* ---------- One set in a sheet ---------- */

@Composable
fun RepsStepper(e: Exercise, reps: Int, modifier: Modifier = Modifier, onChange: (Int) -> Unit) = Stepper(
    reps.toFloat(), if (e.hold) 5f else 1f,
    when { e.hold -> "seconds"; e.kit == Kit.ONE && e.neutral -> "reps each side"; else -> "reps" },
    modifier, max = 999f,
) { onChange(it.roundToInt()) }

/** For correcting a logged set, or logging one outside a workout. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetSheet(
    e: Exercise, title: String, start: Load, startReps: Int,
    delete: (() -> Unit)? = null, close: () -> Unit, save: (Load, Int) -> Unit,
) {
    var load by remember { mutableStateOf(start) }
    var reps by remember { mutableIntStateOf(startReps) }
    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Card,
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("${e.name} · $title", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            LoadEditor(e, load) { load = it }
            RepsStepper(e, reps, Modifier.fillMaxWidth()) { reps = it }
            PillButton("Save", Modifier.fillMaxWidth()) { if (reps > 0) { save(load, reps); close() } }
            if (delete != null) TextButton({ delete(); close() }, Modifier.align(Alignment.CenterHorizontally)) {
                Text("Delete this set", color = Orange, textAlign = TextAlign.Center)
            }
        }
    }
}
