package com.gymapp

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val muscleNames = mapOf(
    "chest" to "Chest", "fdelt" to "Front shoulder", "sdelt" to "Side shoulder", "rdelt" to "Rear shoulder",
    "biceps" to "Biceps", "triceps" to "Triceps", "forearm" to "Forearms", "abs" to "Stomach",
    "obliques" to "Side stomach", "traps" to "Upper back", "lats" to "Back wings (lats)", "lowback" to "Lower back",
    "glutes" to "Glutes", "quads" to "Front thighs", "hams" to "Back thighs", "calves" to "Calves",
)

private fun names(e: Exercise, muscles: List<String>) =
    muscles.joinToString(" · ") { "${muscleNames[it] ?: it} ${e.effort[it]}%" }

/** The same colour as the helping muscles on the figure. */
private val Helper = Color(0xFF8F6BFF)

/** Shortest way round the circle, -180 to 180. */
private fun turnBetween(from: Float, to: Float) = ((to - from) % 360 + 540) % 360 - 180

private fun searchVideo(context: Context, name: String) {
    val url = "https://www.youtube.com/results?search_query=" + Uri.encode("$name proper form")
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        .onFailure { Toast.makeText(context, "Could not open YouTube", Toast.LENGTH_SHORT).show() }
}

/** Two short pulses when the rest is over. */
private fun buzz(context: Context) = runCatching {
    context.getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createWaveform(longArrayOf(0, 250, 150, 350), -1))
}

/** training is the live workout, which uses the whole screen. */
@Composable
fun GymScreen(training: Boolean, setTraining: (Boolean) -> Unit) {
    val context = LocalContext.current
    val d = Store.data
    val all = remember { Exercises.all(context) }
    // A workout that runs past midnight still belongs to the day it was started.
    fun startDay() = Instant.ofEpochMilli(d.started).atZone(ZoneId.systemDefault()).toLocalDate().toString()
    val day = if (training && System.currentTimeMillis() - d.started < 6 * 3600_000L) startDay() else today()
    val items = remember(d.workouts, d.plans, day) { d.plan(day, all) }
    val live = remember { Live(d.nextUnfinished(day, items, 0) ?: 0) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var library by rememberSaveable { mutableStateOf(false) }
    var summary by rememberSaveable { mutableStateOf<String?>(null) } // the day to look back on
    var picked by rememberSaveable { mutableStateOf<String?>(null) } // null follows today's plan
    var restUntil by rememberSaveable { mutableLongStateOf(0L) }
    var restTotal by rememberSaveable { mutableIntStateOf(d.rest) }
    var left by remember { mutableIntStateOf(0) }
    val listState = rememberLazyListState()
    val planState = rememberLazyListState()
    LaunchedEffect(restUntil) {
        val waiting = restUntil > SystemClock.elapsedRealtime()
        while (true) {
            left = ((restUntil - SystemClock.elapsedRealtime() + 999) / 1000).toInt().coerceAtLeast(0)
            if (left == 0) break
            delay(250)
        }
        if (waiting) buzz(context)
    }
    fun startRest() {
        restTotal = Store.data.rest
        restUntil = SystemClock.elapsedRealtime() + restTotal * 1000L
    }
    val rest = Rest(
        left, restTotal, ::startRest,
        add = { seconds ->
            restUntil += seconds * 1000L
            restTotal = maxOf(restTotal, left + seconds)
        },
        skip = { restUntil = 0L },
    )
    val playing = training && items.isNotEmpty()
    BackHandler(library || playing || summary != null || open != null) {
        when {
            open != null -> open = null
            summary != null -> summary = null
            playing -> setTraining(false)
            else -> library = false
        }
    }
    // Emptying the plan ends the workout, so the tabs come back.
    LaunchedEffect(training, items.isEmpty()) { if (training && items.isEmpty()) setTraining(false) }

    val page = when {
        open != null -> "learn $open"
        summary != null -> "summary"
        playing -> "live"
        library -> "library"
        else -> "today"
    }
    val tabs: @Composable () -> Unit = {
        Row(Modifier.clip(RoundedCornerShape(50)).background(Card).padding(4.dp)) {
            listOf("Today's workout" to false, "All exercises" to true).forEach { (name, isLibrary) ->
                val on = library == isLibrary
                Text(
                    name,
                    Modifier.weight(1f).bounceClick { library = isLibrary }.clip(RoundedCornerShape(50))
                        .background(if (on) Lime else Card).padding(vertical = 12.dp),
                    color = if (on) Bg else Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                )
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        // The live workout shows the rest clock itself.
        if (left > 0 && page != "live") Panel(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Label("Rest")
                    Text("%d:%02d".format(left / 60, left % 60), fontSize = 34.sp, fontWeight = FontWeight.Black, color = Lime)
                }
                TextButton(rest.skip) { Text("Skip") }
            }
            Bar(left / restTotal.coerceAtLeast(1).toFloat())
        }
        AnimatedContent(
            page,
            Modifier.weight(1f),
            transitionSpec = {
                val depth = listOf("today", "library", "live", "summary")
                fun level(p: String) = depth.indexOf(p).let { if (it < 0) depth.size else it }
                val way = if (level(targetState) >= level(initialState)) 1 else -1
                (slideInHorizontally(tween(260)) { way * it / 3 } + fadeIn(tween(260))) togetherWith
                    (slideOutHorizontally(tween(180)) { -way * it / 3 } + fadeOut(tween(120)))
            },
            label = "train",
        ) { shown ->
            when (shown) {
                "today" -> TodayPlan(
                    day, all, planState, tabs, { open = it.name },
                    start = {
                        // Coming back to the same workout keeps its clock.
                        val fresh = items.all { d.setsOn(day, it.exercise).isEmpty() } || startDay() != day
                        if (fresh) Store.update { it.copy(started = System.currentTimeMillis()) }
                        live.at = d.nextUnfinished(day, items, 0) ?: 0
                        live.drafts.clear()
                        setTraining(true)
                    },
                    summary = { summary = day },
                )
                "library" -> ExerciseList(all, listState, picked, tabs, { picked = it }) { open = it }
                "live" -> if (items.isNotEmpty()) Player(
                    day, all, items, live, rest, { open = it.name },
                    finish = { summary = day; setTraining(false) }, close = { setTraining(false) },
                )
                "summary" -> Summary(summary ?: day, all) { summary = null }
                else -> all.firstOrNull { "learn ${it.name}" == shown }?.let { e ->
                    ExerciseDetail(e, all, { open = null }, ::startRest)
                }
            }
        }
    }
}

@Composable
private fun ExerciseList(
    all: List<Exercise>,
    state: androidx.compose.foundation.lazy.LazyListState,
    picked: String?,
    tabs: @Composable () -> Unit,
    pick: (String) -> Unit,
    open: (String) -> Unit,
) {
    val d = Store.data
    val day = today()
    val shown = picked ?: muscleGroups.firstOrNull { it in d.training(day) } ?: muscleGroups[0]

    LazyColumn(
        Modifier.fillMaxSize(),
        state = state,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { tabs() }
        item {
            Title("Learn any exercise")
            Text("Tap one to see how it is done and which muscles work.", color = Muted, fontSize = 13.sp)
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                muscleGroups.forEach { Pill(it, it == shown, color = workout(it).color) { pick(it) } }
            }
        }
        items(all.filter { it.group == shown }, key = { it.name }) { e ->
            val sets = d.sets.filter { it.exercise == e.name }
            val todays = sets.count { it.date == day }
            Row(
                Modifier.animateItem().fillMaxWidth().bounceClick { open(e.name) }
                    .clip(RoundedCornerShape(26.dp)).background(Card).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Figure(e, rememberPhase(true, e.repMillis), Modifier.size(116.dp), steps = 24, maxPixels = 260)
                Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(e.name, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(names(e, e.muscles), color = Muted, fontSize = 12.sp)
                    Text(
                        when {
                            todays > 0 -> "✓ $todays sets today"
                            sets.isNotEmpty() -> "Best ${best(sets)?.text(e)}"
                            else -> "Learn it ↗"
                        },
                        color = Lime, fontSize = 12.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun ExerciseDetail(e: Exercise, all: List<Exercise>, back: () -> Unit, startRest: () -> Unit) {
    val context = LocalContext.current
    var playing by remember { mutableStateOf(true) }
    var slow by remember { mutableStateOf(false) }
    var logging by remember { mutableStateOf(false) }
    val phase = rememberPhase(playing, if (slow) e.repMillis * 2 else e.repMillis)
    val angle = remember(e) { Animatable(e.view) }
    val scope = rememberCoroutineScope()
    val views = remember(e) { listOf("Best" to e.view, "Front" to 0f, "Back" to 180f, "Left" to 90f, "Right" to -90f) }
    val viewing by remember(e) {
        derivedStateOf { views.indexOfFirst { abs(turnBetween(angle.targetValue, it.second)) < 1f } }
    }
    // Changes only twice per repetition, so the screen is not rebuilt every frame.
    val breathing by remember(e) {
        derivedStateOf {
            when {
                e.hold -> "Hold · keep breathing"
                phase.floatValue < 0.46f -> "▲ ${e.verb} · breathe out"
                else -> "▼ Return slowly · breathe in"
            }
        }
    }
    val day = today()
    val sets = Store.data.sets.filter { it.exercise == e.name }
    val todays = sets.filter { it.date == day }
    val chip = Modifier.clip(RoundedCornerShape(50)).background(CardHigh).padding(horizontal = 14.dp, vertical = 9.dp)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TextButton(back) { Text("← Back") }
        Title(e.name)
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f)
                .draggable(
                    rememberDraggableState { dx -> scope.launch { angle.snapTo(angle.value - dx * 0.35f) } },
                    Orientation.Horizontal,
                )
                .bounceClick { playing = !playing }
                .clip(RoundedCornerShape(32.dp)).background(Card)
                .border(1.dp, Brush.linearGradient(listOf(Lime.copy(alpha = 0.5f), Violet.copy(alpha = 0.5f))), RoundedCornerShape(32.dp)),
        ) {
            Figure(e, phase, Modifier.fillMaxSize().padding(6.dp)) { angle.value }
            Text(
                if (slow) "Slow ✓" else "Slow",
                Modifier.align(Alignment.TopEnd).padding(14.dp).bounceClick { slow = !slow }.then(chip),
                color = if (slow) Lime else Color.White, fontSize = 12.sp,
            )
            Text(
                if (playing) breathing else "Paused · tap to play",
                Modifier.align(Alignment.TopStart).padding(14.dp).then(chip),
                color = Lime, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            )
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
            views.forEachIndexed { i, (label, degrees) ->
                val on = i == viewing
                Text(
                    label,
                    Modifier.weight(1f)
                        .bounceClick {
                            scope.launch {
                                angle.animateTo(angle.value + turnBetween(angle.value, degrees), spring(0.85f, 90f))
                            }
                        }
                        .clip(RoundedCornerShape(50)).background(if (on) Violet else CardHigh)
                        .padding(vertical = 11.dp),
                    color = if (on) Bg else Color.White, fontSize = 13.sp,
                    fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                )
            }
        }
        Text("Swipe the figure to turn it any way · tap to pause", color = Muted, fontSize = 12.sp)
        Panel {
            Label("Muscles · estimated effort")
            val map = remember(e) { standing(e) }
            MuscleMap(map, Modifier.fillMaxWidth())
            MuscleGroup(e, "Main work", e.muscles, Lime)
            if (e.helpers.isNotEmpty()) MuscleGroup(e, "Helping a little", e.helpers, Helper)
            Text(
                "A rough guide from general gym knowledge, not measured on your body. Form and weight change it.",
                color = Muted, fontSize = 11.sp,
            )
            // The licence of the 3D model asks for this credit.
            Text(
                "3D anatomy: BodyParts3D, © The Database Center for Life Science, CC BY 4.0 (simplified and posed).",
                color = Muted, fontSize = 10.sp,
            )
        }
        Panel {
            Label("How to do it")
            e.tips.forEachIndexed { i, tip ->
                Row {
                    Text("${i + 1}", Modifier.width(24.dp), color = Violet, fontWeight = FontWeight.Black)
                    Text(tip)
                }
            }
        }
        Panel {
            Label("Your sets")
            Text(
                best(sets)?.let { "Best: ${it.text(e)}" + it.parts()?.let { p -> "\n$p" }.orEmpty() } ?: "No sets yet. Start light and learn the movement.",
                color = Muted, fontSize = 13.sp,
            )
            sets.groupBy { it.date }.toSortedMap(compareByDescending { it }).entries.take(6).forEach { (date, list) ->
                Column {
                    Text(
                        if (date == day) "Today" else LocalDate.parse(date).format(DateTimeFormatter.ofPattern("EEE, d MMM")),
                        color = if (date == day) Lime else Muted, fontSize = 12.sp,
                    )
                    Text(list.joinToString("   ·   ") { it.text(e) }, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
            PillButton("+ Log a set", Modifier.fillMaxWidth()) { logging = true }
            if (todays.isNotEmpty()) TextButton({
                val remove = todays.last()
                Store.update { a -> a.copy(sets = a.sets.toMutableList().also { it.removeAt(it.lastIndexOf(remove)) }) }
            }) { Text("Undo last set") }
        }
        PillButton("▶ Watch a real video", Modifier.fillMaxWidth(), filled = false) { searchVideo(context, e.name) }
    }

    if (logging) SetSheet(
        e, "set ${todays.size + 1}", Store.data.nextLoad(day, e), todays.lastOrNull()?.reps ?: usualReps(e), close = { logging = false },
    ) { load, reps ->
        val set = SetLog(day, e.name, load.kg, reps, load.left, load.right, load.bar, System.currentTimeMillis())
        Store.update { it.withSet(set, e, all) }
        startRest()
    }
}

@Composable
private fun MuscleGroup(e: Exercise, title: String, muscles: List<String>, color: Color) {
    Text(title, color = color, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    muscles.sortedByDescending { e.effort[it] }.forEach { muscle ->
        val percent = e.effort[muscle] ?: 0
        // The bar fills up when the exercise opens.
        val fill = remember(e, muscle) { Animatable(0f) }
        LaunchedEffect(e, muscle) { fill.animateTo(percent / 100f, tween(900)) }
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row {
                Text(muscleNames[muscle] ?: muscle, Modifier.weight(1f))
                Text("$percent%", color = color, fontWeight = FontWeight.Black)
            }
            Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)).background(CardHigh)) {
                Box(Modifier.fillMaxWidth(fill.value).fillMaxHeight().clip(RoundedCornerShape(50)).background(color))
            }
        }
    }
}
