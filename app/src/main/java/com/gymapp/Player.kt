package com.gymapp

import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/* The live workout: one exercise at a time, set by set, with the weight you load shown on the figure. */

/** The pause between sets. It is kept above the pages, so it goes on while you look something up. */
class Rest(val left: Int, val total: Int, val start: () -> Unit, val add: (Int) -> Unit, val skip: () -> Unit)

/** Where you are in the live workout, and weights set up but not logged yet, so looking something up loses nothing. */
class Live(at: Int) {
    var at by mutableIntStateOf(at)
    val drafts = HashMap<String, Pair<Load, Int>>()
}

private fun clock(seconds: Long) =
    if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60) else "%d:%02d".format(seconds / 60, seconds % 60)

/** Turned so that the plates on both ends of a bar can be seen, from the side where the muscles are. */
private fun loadedView(e: Exercise) = when {
    e.kit != Kit.BAR && e.kit != Kit.SLED || e.front -> e.view
    e.view < -90 -> -145f
    else -> -35f
}

@Composable
private fun Elapsed(started: Long) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    Text(clock(((now - started) / 1000).coerceAtLeast(0)), color = Muted, fontSize = 13.sp)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Player(day: String, all: List<Exercise>, items: List<PlanItem>, live: Live, rest: Rest, learn: (Exercise) -> Unit, finish: () -> Unit, close: () -> Unit) {
    val d = Store.data
    val index = live.at.coerceIn(items.indices)
    var listing by remember { mutableStateOf(false) }
    var newBest by remember { mutableStateOf<String?>(null) }
    val haptic = LocalHapticFeedback.current

    // The phone lies on the bench between sets: keep it awake.
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    LaunchedEffect(newBest) { if (newBest != null) { delay(3500); newBest = null } }

    fun log(item: PlanItem, e: Exercise, load: Load, reps: Int) {
        val set = SetLog(day, e.name, load.kg, reps, load.left, load.right, load.bar, System.currentTimeMillis())
        // Said once: later sets have to beat this one too.
        val before = best(Store.data.setsOn(day, e.name))
        if (Store.data.isBest(set) && (before == null || best(listOf(before, set)) !== before)) newBest = set.text(e)
        Store.update { it.withSet(set, e, all) }
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        val next = if (Store.data.setsOn(day, e.name).size >= item.sets) Store.data.nextUnfinished(day, items, index) else index
        if (next == null) {
            rest.skip()
            finish()
        } else {
            live.at = next
            rest.start()
        }
    }

    Box(Modifier.fillMaxSize().imePadding()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(close) { Text("✕ Close") }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(inOrder(d.training(day)).joinToString(" + "), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Elapsed(d.started)
                }
                TextButton({ listing = true }) { Text("☰ Order") }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), Arrangement.spacedBy(4.dp)) {
                items.forEachIndexed { i, item ->
                    val part by animateFloatAsState(
                        (d.setsOn(day, item.exercise).size / item.sets.toFloat()).coerceAtMost(1f), tween(500), label = "part",
                    )
                    Box(
                        Modifier.weight(1f).height(7.dp).clip(RoundedCornerShape(50))
                            .background(if (i == index) Violet.copy(alpha = 0.55f) else CardHigh),
                    ) { Box(Modifier.fillMaxWidth(part).fillMaxHeight().clip(RoundedCornerShape(50)).background(Lime)) }
                }
            }
            AnimatedContent(
                index,
                Modifier.weight(1f),
                transitionSpec = {
                    val way = if (targetState > initialState) 1 else -1
                    (slideInHorizontally(tween(300)) { way * it } + fadeIn(tween(300))) togetherWith
                        (slideOutHorizontally(tween(300)) { -way * it } + fadeOut(tween(200)))
                },
                label = "exercise",
            ) { i ->
                val item = items.getOrNull(i)
                val e = item?.let { all.firstOrNull { e -> e.name == item.exercise } }
                if (item != null && e != null) SetPage(
                    day, e, item, "${i + 1} of ${items.size}", live, rest,
                    previous = if (i > 0) ({ live.at = i - 1 }) else null,
                    next = if (i < items.lastIndex) ({ live.at = i + 1 }) else null,
                    learn = { learn(e) },
                    addSet = {
                        Store.update { a -> a.withPlan(day, items.map { if (it.exercise == e.name) it.copy(sets = maxOf(it.sets, a.setsOn(day, e.name).size) + 1) else it }) }
                    },
                ) { load, reps -> log(item, e, load, reps) }
            }
        }
        AnimatedVisibility(
            newBest != null,
            Modifier.align(Alignment.TopCenter).padding(top = 64.dp),
            enter = scaleIn(spring(0.5f, 300f)) + fadeIn(),
            exit = scaleOut() + fadeOut(),
        ) {
            // Keeps its words while it fades away.
            var words by remember { mutableStateOf("") }
            newBest?.let { words = it }
            Text(
                "🏆 New best! $words",
                Modifier.clip(RoundedCornerShape(50)).background(Accent).padding(horizontal = 22.dp, vertical = 14.dp),
                color = Bg, fontSize = 17.sp, fontWeight = FontWeight.Black,
            )
        }
    }

    if (listing) ModalBottomSheet({ listing = false }, sheetState = rememberModalBottomSheetState(true), containerColor = Card) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Jump to an exercise", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            items.forEachIndexed { i, item ->
                val done = d.setsOn(day, item.exercise).size
                Row(
                    Modifier.fillMaxWidth().bounceClick { live.at = i; listing = false }.clip(RoundedCornerShape(18.dp))
                        .background(if (i == index) Violet.copy(alpha = 0.3f) else CardHigh).padding(16.dp),
                ) {
                    Text("${i + 1}", Modifier.width(28.dp), color = Violet, fontWeight = FontWeight.Black)
                    Text(item.exercise, Modifier.weight(1f), fontWeight = FontWeight.Bold)
                    Text(if (done >= item.sets) "✓ $done" else "$done / ${item.sets}", color = if (done >= item.sets) Lime else Muted)
                }
            }
            PillButton("Finish workout", Modifier.fillMaxWidth().padding(top = 8.dp), filled = false) { listing = false; rest.skip(); finish() }
        }
    }
}

@Composable
private fun SetPage(
    day: String, e: Exercise, item: PlanItem, position: String, live: Live, rest: Rest,
    previous: (() -> Unit)?, next: (() -> Unit)?, learn: () -> Unit, addSet: () -> Unit,
    log: (Load, Int) -> Unit,
) {
    val d = Store.data
    val done = d.setsOn(day, e.name)
    val draft = "${e.name} ${done.size}"
    var load by remember(draft) { mutableStateOf(live.drafts[draft]?.first ?: d.nextLoad(day, e)) }
    var reps by remember(draft) { mutableIntStateOf(live.drafts[draft]?.second ?: item.reps) }
    fun change(newLoad: Load, newReps: Int) {
        load = newLoad
        reps = newReps
        live.drafts[draft] = newLoad to newReps
    }
    var editing by remember { mutableStateOf<Int?>(null) }
    val angle = remember(e) { Animatable(loadedView(e)) }
    val scope = rememberCoroutineScope()
    val resting = rest.left > 0
    // The figure rests with you, which also saves battery.
    val phase = rememberPhase(!resting, e.repMillis)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The figure stays in view while you load the bar. It gives way when the keyboard takes the space.
        val figure = (maxHeight - 525.dp).coerceIn(190.dp, 290.dp).takeIf { maxHeight > 470.dp }
        Column {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Jump("‹", previous)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$position · ${e.group}", color = workout(e.group).color, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold)
                    Text(e.name, fontSize = 21.sp, lineHeight = 25.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
                }
                Jump("›", next)
            }
            Text(
                d.advice(day, e, item), Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
                color = Muted, fontSize = 12.sp, lineHeight = 16.sp, textAlign = TextAlign.Center,
            )
            if (figure != null) Box(
                Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(figure)
                    .draggable(
                        rememberDraggableState { dx -> scope.launch { angle.snapTo(angle.value - dx * 0.35f) } },
                        Orientation.Horizontal,
                    )
                    .clip(RoundedCornerShape(30.dp)).background(Card)
                    .border(1.dp, Brush.linearGradient(listOf(Lime.copy(alpha = 0.5f), Violet.copy(alpha = 0.5f))), RoundedCornerShape(30.dp)),
            ) {
                Figure(e, phase, Modifier.fillMaxSize().padding(4.dp), load = load) { angle.value }
                Column(Modifier.align(Alignment.TopStart).padding(16.dp)) {
                    Label("Set")
                    Text("${done.size + 1}", fontSize = 44.sp, lineHeight = 46.sp, fontWeight = FontWeight.Black, color = Lime)
                    Text(if (done.size < item.sets) "of ${item.sets}" else "extra", color = Muted, fontSize = 13.sp)
                }
                if (resting) RestClock(rest, Modifier.align(Alignment.CenterEnd).padding(12.dp))
                else Text(
                    "How to",
                    Modifier.align(Alignment.TopEnd).padding(12.dp).bounceClick(learn).clip(RoundedCornerShape(50))
                        .background(CardHigh).padding(horizontal = 14.dp, vertical = 9.dp),
                    fontSize = 12.sp, fontWeight = FontWeight.Bold,
                )
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
                    for (i in 0 until maxOf(item.sets, done.size)) {
                        val set = done.getOrNull(i)
                        val current = i == done.size
                        Column(
                            Modifier.bounceClick { if (set != null) editing = i }.clip(RoundedCornerShape(16.dp))
                                .background(if (current) Lime else CardHigh)
                                .border(1.dp, if (set != null) Lime.copy(alpha = 0.6f) else Color.Transparent, RoundedCornerShape(16.dp))
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                if (set != null) "Set ${i + 1} ✓" else "Set ${i + 1}",
                                color = if (current) Bg else if (set != null) Lime else Muted, fontSize = 11.sp, lineHeight = 15.sp,
                            )
                            Text(
                                set?.text(e) ?: if (e.hold) "${item.reps} s" else "× ${item.reps}",
                                color = if (current) Bg else if (set != null) Color.White else Muted,
                                fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Black,
                            )
                        }
                    }
                    Box(
                        Modifier.fillMaxHeight().bounceClick(addSet).clip(RoundedCornerShape(16.dp)).background(CardHigh).padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text("+ Set", color = Lime, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                }
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Card).padding(14.dp)) {
                    LoadEditor(e, load) { change(it, reps) }
                }
            }
            Dock(e, item, done.size, load, reps, { change(load, it) }) { if (reps > 0) log(load, reps) }
        }
    }

    editing?.let { i ->
        val set = done.getOrNull(i)
        if (set == null) editing = null
        else SetSheet(
            e, "set ${i + 1}", set.load(e.kit), set.reps, close = { editing = null },
            delete = { Store.update { a -> a.copy(sets = a.sets.toMutableList().also { it.removeAt(it.lastIndexOf(set)) }) } },
        ) { newLoad, newReps -> replaceSet(set, newLoad, newReps) }
    }
}

fun replaceSet(old: SetLog, load: Load, reps: Int) = Store.update { a ->
    val new = old.copy(kg = load.kg, reps = reps, left = load.left, right = load.right, bar = load.bar)
    a.copy(sets = a.sets.toMutableList().also { it[it.lastIndexOf(old)] = new })
}

@Composable
private fun Jump(sign: String, go: (() -> Unit)?) = Box(
    Modifier.size(46.dp).then(if (go != null) Modifier.bounceClick(go) else Modifier)
        .clip(RoundedCornerShape(50)).background(if (go != null) CardHigh else Bg),
    contentAlignment = Alignment.Center,
) { Text(sign, color = if (go != null) Color.White else CardHigh, fontSize = 24.sp, fontWeight = FontWeight.Bold) }

/** Sits beside the figure, so the bar can be loaded for the next set meanwhile. */
@Composable
private fun RestClock(rest: Rest, modifier: Modifier) = Column(modifier, Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
    val part by animateFloatAsState(rest.left / rest.total.coerceAtLeast(1).toFloat(), tween(300, easing = LinearEasing), label = "rest")
    Box(Modifier.size(88.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(5.dp)) {
            val stroke = Stroke(8.dp.toPx(), cap = StrokeCap.Round)
            drawArc(CardHigh, 0f, 360f, false, style = stroke)
            drawArc(Accent, -90f, 360f * part.coerceIn(0f, 1f), false, style = stroke)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Rest", color = Lime, fontSize = 11.sp, lineHeight = 13.sp)
            Text(clock(rest.left.toLong()), fontSize = 21.sp, lineHeight = 25.sp, fontWeight = FontWeight.Black)
        }
    }
    @Composable
    fun Small(text: String, modifier: Modifier = Modifier, action: () -> Unit) = Text(
        text, modifier.bounceClick(action).clip(RoundedCornerShape(50)).background(CardHigh).padding(vertical = 9.dp),
        fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
    )
    Row(Modifier.width(100.dp), Arrangement.spacedBy(6.dp)) {
        Small("−15", Modifier.weight(1f)) { rest.add(-15) }
        Small("+15", Modifier.weight(1f)) { rest.add(15) }
    }
    Small("Skip", Modifier.width(100.dp), rest.skip)
}

/** Always at the bottom: the repetitions and the button that logs the set. */
@Composable
private fun Dock(e: Exercise, item: PlanItem, done: Int, load: Load, reps: Int, setReps: (Int) -> Unit, log: () -> Unit) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(Card).padding(14.dp)) {
        val set = SetLog("", e.name, load.kg, reps, load.left, load.right, load.bar)
        Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) {
            RepsStepper(e, reps, Modifier.weight(1f), setReps)
            Column(
                Modifier.weight(1.15f).fillMaxHeight().bounceClick(log).graphicsLayer { alpha = if (reps > 0) 1f else 0.4f }
                    .clip(RoundedCornerShape(50)).background(Accent),
                Arrangement.Center, Alignment.CenterHorizontally,
            ) {
                Text(if (done < item.sets) "Set ${done + 1} done ✓" else "Extra set done ✓", color = Bg, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Black)
                Text(set.text(e), color = Bg, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    }
}

/* ---------- After the workout ---------- */

/** Front and back of the body with the worked muscles lit up. */
@Composable
fun MuscleMap(map: Exercise, modifier: Modifier = Modifier, names: Boolean = true, pixels: Int = 520) {
    // Held at the top of the movement, so the colours are at their strongest.
    val still = remember { mutableFloatStateOf(0.4f) }
    Row(modifier, Arrangement.spacedBy(8.dp)) {
        listOf("Front" to 0f, "Back" to 180f).forEach { (side, degrees) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Figure(map, still, Modifier.fillMaxWidth().aspectRatio(0.66f), maxPixels = pixels, crop = true) { degrees }
                if (names) Text(side, color = Muted, fontSize = 12.sp)
            }
        }
    }
}

@Composable
fun Summary(day: String, all: List<Exercise>, close: () -> Unit) {
    val d = Store.data
    val sets = d.sets.filter { it.date == day }
    val byName = remember(all) { all.associateBy { it.name } }
    val worked = sets.groupBy { it.exercise }
    val map = remember(sets) { standing(worked.mapNotNull { (name, list) -> byName[name]?.let { it to list.size } }) }
    // Seconds held are not repetitions, so holds do not count as weight lifted.
    val lifted = sets.filter { byName[it.exercise]?.hold != true }.sumOf { (it.kg * it.reps).toDouble() }
    val times = sets.map { it.at }.filter { it > 0 }
    val seconds = times.maxOrNull()?.let { (it - (d.started.takeIf { s -> s in 1..it } ?: times.min())) / 1000 } ?: 0
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, spring(0.55f, 180f)) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().graphicsLayer { scaleX = 0.8f + 0.2f * shown.value; scaleY = scaleX; alpha = shown.value.coerceIn(0f, 1f) }
                .clip(RoundedCornerShape(30.dp)).background(Accent).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(if (sets.isEmpty()) "💪" else "🏆", fontSize = 44.sp)
            Text(if (sets.isEmpty()) "No sets logged yet" else "Workout done!", color = Bg, fontSize = 32.sp, lineHeight = 36.sp, fontWeight = FontWeight.Black)
            Text(inOrder(d.training(day)).joinToString(" + "), color = Bg, fontWeight = FontWeight.Bold)
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            listOf("Time" to clock(seconds), "Sets" to "${sets.size}", "Kg lifted" to "%,d".format(lifted.toLong())).forEach { (label, value) ->
                Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(Card).padding(14.dp)) {
                    Label(label)
                    Text(value, fontSize = 20.sp, fontWeight = FontWeight.Black, maxLines = 1)
                }
            }
        }
        if (sets.isNotEmpty()) Panel {
            Label("What you worked")
            MuscleMap(map, Modifier.fillMaxWidth())
        }
        worked.forEach { (name, list) ->
            val e = byName[name]
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    if (best(list)?.let(d::isBest) == true) Text("🏆 New best", color = Lime, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Text(list.joinToString("   ·   ") { it.text(e) }, color = Muted, fontSize = 13.sp)
                best(list)?.parts()?.let { Text("Heaviest: $it", color = Muted, fontSize = 12.sp) }
            }
        }
        PillButton("Done", Modifier.fillMaxWidth(), onClick = close)
    }
}
