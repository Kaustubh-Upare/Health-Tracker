package com.gymapp

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter

val Orange = Color(0xFFFF9F5A)
private val Pink = Color(0xFFFF6FA5)
private val Cyan = Color(0xFF5AD8F0)
private val Mint = Color(0xFF5AF0A8)
private val Coral = Color(0xFFFF7A6B)
private val Yellow = Color(0xFFFFD75A)
private val Sky = Color(0xFFB8C4FF)

/** tag is shown under a calendar date; code is used when a day has more than one. */
data class Workout(val name: String, val tag: String, val code: String, val color: Color)

const val REST = "Rest"

/** The built-in choices, A-Z. Saved days store these names. */
val workouts = listOf(
    Workout("Abs", "ABS", "AB", Coral),
    Workout("Back", "BACK", "BK", Cyan),
    Workout("Biceps", "BIC", "BI", Pink),
    Workout("Chest", "CHE", "CH", Orange),
    Workout("Leg", "LEG", "LG", Lime),
    Workout(REST, "REST", "RE", Muted),
    Workout("Running", "RUN", "RN", Mint),
    Workout("Shoulder", "SHO", "SH", Violet),
    Workout("Triceps", "TRI", "TR", Yellow),
)

/** Also covers the ones you added yourself. */
fun workout(name: String) = workouts.firstOrNull { it.name == name }
    ?: Workout(name, name.take(3).uppercase(), name.take(2).uppercase(), Sky)

private fun Collection<String>.aToZ() = sortedBy { it.lowercase() }

/** "Chest + Triceps" */
fun workoutTitle(names: Collection<String>) = names.aToZ().joinToString(" + ")

fun workoutColor(names: Collection<String>) = names.aToZ().firstOrNull()?.let { workout(it).color } ?: Violet

/** Short enough to fit under a calendar date. */
fun workoutTag(names: Collection<String>): String {
    val sorted = names.aToZ()
    if (sorted.size <= 1) return sorted.firstOrNull()?.let { workout(it).tag }.orEmpty()
    return sorted.take(2).joinToString("·") { workout(it).code } + if (sorted.size > 2) "+" else ""
}

/** Adds or removes one workout on a day. Rest and training cannot both be chosen. */
fun toggleWorkout(date: LocalDate, name: String, all: List<Exercise>) = Store.update {
    val key = date.toString()
    val now = it.workouts[key].orEmpty()
    val next = when {
        name in now -> now - name
        name == REST -> setOf(REST)
        else -> now - REST + name
    }
    it.choose(key, next, all)
}

/** A run tracked with GPS ticks this by itself; the button covers runs done without the phone. */
@Composable
private fun MorningRun(data: AppData, date: LocalDate, today: LocalDate, whenText: String, onTrackRun: () -> Unit) {
    val key = date.toString()
    val runs = data.runs.filter { it.date == key }
    val byHand = key in data.ran
    val done = byHand || runs.isNotEmpty()
    fun toggle() = Store.update { it.copy(ran = if (byHand) it.ran - key else it.ran + key) }

    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Card)
            .border(1.dp, Mint.copy(alpha = if (done) 0.8f else 0.2f), RoundedCornerShape(24.dp))
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("🏃", fontSize = 30.sp)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Label("$whenText · morning")
            Text(
                when {
                    runs.isNotEmpty() -> "Ran %.2f km ✓".format(runs.sumOf { it.meters.toDouble() } / 1000)
                    byHand -> "Run done ✓"
                    else -> "Morning run"
                },
                fontSize = 18.sp, fontWeight = FontWeight.Black,
            )
            if (!done && date == today) Text("Track with GPS ↗", Modifier.bounceClick(onTrackRun).padding(vertical = 4.dp), color = Mint, fontSize = 13.sp)
        }
        when {
            runs.isNotEmpty() -> {}
            byHand -> TextButton({ toggle() }) { Text("Undo") }
            else -> PillButton("I ran", filled = false) { toggle() }
        }
    }
}

/** A rounded button. mark is a small sign after the name; give onMark to make the sign its own button. */
@Composable
private fun Chip(name: String, background: Color, text: Color, mark: String?, onMark: (() -> Unit)? = null, onClick: () -> Unit) {
    Row(
        Modifier.bounceClick(onClick).clip(RoundedCornerShape(50)).background(background)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, color = text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        if (mark != null) Text(
            mark,
            (if (onMark != null) Modifier.bounceClick(onMark) else Modifier).padding(start = 10.dp),
            color = text.copy(alpha = 0.6f), fontSize = 12.sp,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SplitCard(data: AppData, date: LocalDate, today: LocalDate, modifier: Modifier = Modifier, onTrackRun: () -> Unit, onTrain: () -> Unit) {
    val context = LocalContext.current
    val all = remember { Exercises.all(context) }
    var picking by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    val chosen = data.workouts[date.toString()].orEmpty()
    val color by animateColorAsState(workoutColor(chosen), tween(300), label = "color")
    val whenText = if (date == today) "Today" else date.format(DateTimeFormatter.ofPattern("EEE, d MMM"))
    val builtIn = workouts.map { it.name }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        MorningRun(data, date, today, whenText, onTrackRun)
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
                .background(Brush.linearGradient(listOf(color.copy(alpha = 0.32f), Card)))
                .border(1.dp, color.copy(alpha = if (chosen.isEmpty()) 0.25f else 0.8f), RoundedCornerShape(28.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val plan = if (date == today) data.plan(date.toString(), all) else emptyList()
            val (done, total) = data.progress(date.toString(), plan)
            Label(
                "$whenText · workout" + when {
                    chosen.isEmpty() -> ""
                    done > 0 -> " · $done of $total sets"
                    plan.isNotEmpty() -> " · planned"
                    else -> " · done ✓"
                },
            )
            AnimatedContent(
                chosen,
                transitionSpec = {
                    (slideInVertically(tween(260)) { it / 2 } + fadeIn(tween(260))) togetherWith
                        (slideOutVertically(tween(160)) { -it / 2 } + fadeOut(tween(120)))
                },
                label = "workout",
            ) { names ->
                Text(
                    if (names.isEmpty()) { if (date == today) "What are you training?" else "What did you train?" } else workoutTitle(names),
                    fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Black,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                chosen.aToZ().forEach { name ->
                    Chip(name, workout(name).color, Bg, "✕") { toggleWorkout(date, name, all) }
                }
                Text(
                    if (chosen.isEmpty()) "+ Add workout" else "+",
                    Modifier.bounceClick { picking = true }.clip(RoundedCornerShape(50)).background(Accent)
                        .padding(horizontal = 18.dp, vertical = 8.dp),
                    color = Bg, fontSize = if (chosen.isEmpty()) 15.sp else 18.sp, fontWeight = FontWeight.Black,
                )
            }
            if (chosen.isNotEmpty()) Text("Tap + to add more. Tap a workout to remove it.", color = Muted, fontSize = 12.sp)
            if (plan.isNotEmpty()) {
                if (done > 0) Bar(done / total.toFloat())
                PillButton(
                    when { done == 0 -> "Open workout plan →"; done < total -> "Continue workout →"; else -> "Workout done ✓" },
                    Modifier.fillMaxWidth(), filled = done < total, onClick = onTrain,
                )
            }
        }
    }

    // The list leaves out what is already picked for this day. Rest is only offered on an empty day.
    if (picking) ModalBottomSheet(
        onDismissRequest = { picking = false },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Card,
    ) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Add workout · $whenText", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                (builtIn + data.myWorkouts).aToZ()
                    .filter { it !in chosen && (it != REST || chosen.isEmpty()) }
                    .forEach { name ->
                        // Your own entries can be taken off the list. Days already logged keep them.
                        val mine = name in data.myWorkouts
                        Chip(
                            name, CardHigh, Color.White, if (mine) "✕" else null,
                            onMark = { Store.update { it.copy(myWorkouts = it.myWorkouts - name) } },
                        ) { toggleWorkout(date, name, all); picking = false }
                    }
            }
            PillButton("Type your own", Modifier.fillMaxWidth(), filled = false) { picking = false; adding = true }
        }
    }

    if (adding) FormDialog("Add workout", listOf("Name, e.g. Forearms"), onDismiss = { adding = false }) { (text) ->
        val typed = text.take(24).replaceFirstChar { it.uppercase() }
        if (typed.isNotEmpty()) {
            // Typing "chest" picks the existing Chest instead of making a second one.
            val name = (builtIn + data.myWorkouts).firstOrNull { it.equals(typed, ignoreCase = true) } ?: typed
            if (name !in builtIn && name !in data.myWorkouts) Store.update { it.copy(myWorkouts = it.myWorkouts + name) }
            if (name !in chosen) toggleWorkout(date, name, all)
        }
        adding = false
    }
}
