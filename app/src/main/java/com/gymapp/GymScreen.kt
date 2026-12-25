package com.gymapp

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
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
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

private const val REST_SECONDS = 90

/** Names match the workout choices on Home. */
private val groups = listOf("Chest", "Back", "Shoulder", "Leg", "Biceps", "Triceps", "Abs")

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

private fun logSet(day: String, exercise: Exercise, kg: Float, reps: Int) = Store.update {
    // Logging a set also ticks the muscle group on Home.
    val trained = it.workouts[day].orEmpty() - "Rest" + exercise.group
    it.copy(sets = it.sets + SetLog(day, exercise.name, kg, reps), workouts = it.workouts + (day to trained))
}

@Composable
fun GymScreen() {
    val context = LocalContext.current
    val all = remember { Exercises.all(context) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var picked by rememberSaveable { mutableStateOf<String?>(null) } // null follows today's plan
    var restUntil by rememberSaveable { mutableLongStateOf(0L) }
    var left by remember { mutableIntStateOf(0) }
    val listState = rememberLazyListState()
    LaunchedEffect(restUntil) {
        do {
            left = ((restUntil - SystemClock.elapsedRealtime() + 999) / 1000).toInt().coerceAtLeast(0)
            delay(250)
        } while (left > 0)
    }
    BackHandler(open != null) { open = null }

    Column(Modifier.fillMaxSize()) {
        if (left > 0) Panel(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Label("Rest")
                    Text("%d:%02d".format(left / 60, left % 60), fontSize = 34.sp, fontWeight = FontWeight.Black, color = Lime)
                }
                TextButton({ restUntil = 0L }) { Text("Skip") }
            }
            Bar(left / REST_SECONDS.toFloat())
        }
        AnimatedContent(
            open,
            Modifier.weight(1f),
            transitionSpec = {
                val way = if (targetState != null) 1 else -1
                (slideInHorizontally(tween(260)) { way * it / 3 } + fadeIn(tween(260))) togetherWith
                    (slideOutHorizontally(tween(180)) { -way * it / 3 } + fadeOut(tween(120)))
            },
            label = "train",
        ) { name ->
            val exercise = all.firstOrNull { it.name == name }
            if (exercise == null) ExerciseList(all, listState, picked, { picked = it }) { open = it }
            else ExerciseDetail(exercise, { open = null }) { restUntil = SystemClock.elapsedRealtime() + REST_SECONDS * 1000L }
        }
    }
}

@Composable
private fun ExerciseList(
    all: List<Exercise>,
    state: androidx.compose.foundation.lazy.LazyListState,
    picked: String?,
    pick: (String) -> Unit,
    open: (String) -> Unit,
) {
    val d = Store.data
    val day = today()
    val chosen = d.workouts[day].orEmpty()
    val planned = groups.filter { it in chosen }

    fun lastTrained(group: String) = d.workouts.filter { it.key < day && group in it.value }.keys.maxOrNull()
    // Nothing picked today: suggest the group that has waited longest (never logged comes first).
    val suggested = groups.minBy { lastTrained(it).orEmpty() }
    val shown = picked ?: planned.firstOrNull() ?: suggested

    val headline = when {
        planned.isNotEmpty() -> "Today: ${planned.joinToString(" + ")}"
        "Rest" in chosen -> "Rest day 😌"
        else -> "Train $suggested today"
    }
    val reason = when {
        planned.isNotEmpty() -> "You picked this on Home. Tap an exercise to learn it."
        "Rest" in chosen -> "Muscles grow while you rest. You can still look around."
        else -> lastTrained(suggested)?.let {
            "You last trained it ${ChronoUnit.DAYS.between(LocalDate.parse(it), LocalDate.parse(day))} days ago."
        } ?: "You have not logged it yet."
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        state = state,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Label("Train")
            Title(headline)
            Text(reason, color = Muted, fontSize = 13.sp)
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                groups.forEach { group ->
                    val on = group == shown
                    val star = group in planned || (planned.isEmpty() && "Rest" !in chosen && group == suggested)
                    Text(
                        if (star) "★ $group" else group,
                        Modifier.bounceClick { pick(group) }.clip(RoundedCornerShape(50))
                            .background(if (on) workout(group).color else CardHigh)
                            .padding(horizontal = 16.dp, vertical = 11.dp),
                        color = if (on) Bg else Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    )
                }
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
                            sets.isNotEmpty() -> "Best ${sets.maxOf { it.kg }} kg"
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
private fun ExerciseDetail(e: Exercise, back: () -> Unit, startRest: () -> Unit) {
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
        TextButton(back) { Text("← ${e.group}") }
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
            // Held at the top of the movement, so the colours are at their strongest.
            val still = remember { mutableFloatStateOf(0.4f) }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                listOf("Front" to 0f, "Back" to 180f).forEach { (side, degrees) ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Figure(map, still, Modifier.fillMaxWidth().aspectRatio(0.66f), maxPixels = 520, crop = true) { degrees }
                        Text(side, color = Muted, fontSize = 12.sp)
                    }
                }
            }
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
                sets.lastOrNull()?.let { "Last: ${it.kg} kg × ${it.reps}  ·  Best: ${sets.maxOf { s -> s.kg }} kg" }
                    ?: "No sets yet. Start light and learn the movement.",
                color = Muted, fontSize = 13.sp,
            )
            todays.forEachIndexed { i, s -> Text("✓ Set ${i + 1}   ${s.kg} kg × ${s.reps}", color = Lime) }
            PillButton("+ Log a set", Modifier.fillMaxWidth()) { logging = true }
            if (todays.isNotEmpty()) TextButton({
                val remove = todays.last()
                Store.update { a -> a.copy(sets = a.sets.toMutableList().also { it.removeAt(it.lastIndexOf(remove)) }) }
            }) { Text("Undo last set") }
        }
        PillButton("▶ Watch a real video", Modifier.fillMaxWidth(), filled = false) { searchVideo(context, e.name) }
    }

    if (logging) {
        val last = sets.lastOrNull()
        FormDialog(
            e.name,
            listOf("Weight (kg), 0 for body weight", "Reps (or seconds)"),
            initial = listOf(last?.kg?.toString() ?: "0", last?.reps?.toString() ?: "10"),
            numeric = listOf(true, true),
            onDismiss = { logging = false },
        ) { (kgText, repsText) ->
            val kg = kgText.toFloatOrNull()
            val reps = repsText.toIntOrNull()
            if (kg != null && kg >= 0 && reps != null && reps > 0) {
                logSet(day, e, kg, reps)
                startRest()
                logging = false
            }
        }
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
