package com.gymapp

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val programs = linkedMapOf(
    "Full Body" to listOf("Bench Press", "Back Squat", "Overhead Press", "Deadlift", "Barbell Row"),
    "Push" to listOf("Bench Press", "Overhead Press", "Incline Dumbbell Press", "Lateral Raise", "Triceps Pushdown"),
    "Pull" to listOf("Deadlift", "Pull Up", "Barbell Row", "Face Pull", "Biceps Curl"),
    "Legs" to listOf("Back Squat", "Romanian Deadlift", "Leg Press", "Leg Curl", "Calf Raise"),
)

private const val REST_SECONDS = 90

@Composable
fun GymScreen() {
    var program by rememberSaveable { mutableStateOf<String?>(null) }
    var restUntil by rememberSaveable { mutableLongStateOf(0L) }
    var editing by remember { mutableStateOf<String?>(null) }
    var left by remember { mutableIntStateOf(0) }
    LaunchedEffect(restUntil) {
        do {
            left = ((restUntil - SystemClock.elapsedRealtime() + 999) / 1000).toInt().coerceAtLeast(0)
            delay(250)
        } while (left > 0)
    }
    BackHandler(program != null) { program = null }
    val d = Store.data
    val day = today()
    val open = program

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (open == null) {
            item { Label("Train"); Title("Workout programs") }
            items(programs.keys.toList()) { name ->
                Column(
                    Modifier.fillMaxWidth().height(130.dp).bounceClick { program = name }
                        .clip(RoundedCornerShape(28.dp))
                        .background(Brush.linearGradient(listOf(CardHigh, Card, Violet.copy(alpha = 0.35f))))
                        .padding(20.dp),
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    Text(name, fontSize = 24.sp, fontWeight = FontWeight.Black)
                    Text("${programs.getValue(name).size} exercises  ↗", color = Lime)
                }
            }
        } else {
            item {
                TextButton({ program = null }) { Text("← Programs") }
                Title("$open workout")
            }
            if (left > 0) item {
                Panel {
                    Label("Rest")
                    Text("%d:%02d".format(left / 60, left % 60), fontSize = 44.sp, fontWeight = FontWeight.Black, color = Lime)
                    Bar(left / REST_SECONDS.toFloat())
                    TextButton({ restUntil = 0L }) { Text("Skip") }
                }
            }
            items(programs.getValue(open)) { exercise ->
                val all = d.sets.filter { it.exercise == exercise }
                val todays = all.filter { it.date == day }
                val last = all.lastOrNull()
                Panel {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(exercise, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text(
                                if (last == null) "No sets yet" else "Last: ${last.kg} kg × ${last.reps}  ·  Best: ${all.maxOf { it.kg }} kg",
                                color = Muted, fontSize = 13.sp,
                            )
                        }
                        PillButton("+ Set") { editing = exercise }
                    }
                    if (todays.isNotEmpty()) {
                        todays.forEachIndexed { i, s -> Text("✓ Set ${i + 1}   ${s.kg} kg × ${s.reps}", color = Lime) }
                        TextButton({
                            val remove = todays.last()
                            Store.update { a -> a.copy(sets = a.sets.toMutableList().also { it.removeAt(it.lastIndexOf(remove)) }) }
                        }) { Text("Undo last set") }
                    }
                }
            }
        }
    }

    editing?.let { exercise ->
        val last = d.sets.lastOrNull { it.exercise == exercise }
        FormDialog(
            exercise,
            listOf("Weight (kg)", "Reps"),
            initial = listOf(last?.kg?.toString() ?: "20", last?.reps?.toString() ?: "10"),
            numeric = listOf(true, true),
            onDismiss = { editing = null },
        ) { (kgText, repsText) ->
            val kg = kgText.toFloatOrNull()
            val reps = repsText.toIntOrNull()
            if (kg != null && kg >= 0 && reps != null && reps > 0) {
                Store.update { it.copy(sets = it.sets + SetLog(day, exercise, kg, reps)) }
                restUntil = SystemClock.elapsedRealtime() + REST_SECONDS * 1000L
                editing = null
            }
        }
    }
}
