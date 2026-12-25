package com.gymapp

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

@Composable
fun HomeScreen(go: (Tab) -> Unit, openProfile: () -> Unit) {
    val context = LocalContext.current
    val d = Store.data
    val today = LocalDate.now()
    val history = remember(d, today) { History(d, today) }
    var picked by rememberSaveable { mutableStateOf<String?>(null) } // null means today
    val selected = picked?.let(LocalDate::parse) ?: today
    var dialog by remember { mutableStateOf("") }
    val greeting = when (LocalTime.now().hour) { in 0..11 -> "Good morning"; in 12..16 -> "Good afternoon"; else -> "Good evening" }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(Modifier.enter(0), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Label(today.format(DateTimeFormatter.ofPattern("EEEE · MMM d")))
                    Title(if (d.profile.name.isEmpty()) "$greeting 🔥" else "$greeting,\n${d.profile.name}")
                }
                Box(
                    Modifier.size(52.dp).bounceClick(openProfile).clip(CircleShape).background(Accent),
                    contentAlignment = Alignment.Center,
                ) { Text(d.profile.name.take(1).uppercase().ifEmpty { "☺" }, color = Bg, fontSize = 22.sp, fontWeight = FontWeight.Black) }
            }
        }
        item { SplitCard(d, selected, today, Modifier.enter(1), { go(Tab.Run) }) { go(Tab.Gym) } }
        item { StreakCard(history, Modifier.enter(2)) }
        item {
            Box(Modifier.enter(3)) {
                CalendarCard(d, history, selected) { picked = if (it == today) null else it.toString() }
            }
        }
        item {
            // Slides left or right depending on whether the new day is earlier or later.
            AnimatedContent(
                selected,
                Modifier.enter(4),
                transitionSpec = {
                    val way = if (targetState > initialState) 1 else -1
                    (slideInHorizontally(tween(280)) { way * it / 4 } + fadeIn(tween(280))) togetherWith
                        (slideOutHorizontally(tween(180)) { -way * it / 4 } + fadeOut(tween(120)))
                },
                label = "day",
            ) { date -> DayDetails(d, history, date) }
        }
        if (selected == today) {
            item {
                val water = d.water[today.toString()] ?: 0
                fun setWater(n: Int) = Store.update { it.copy(water = it.water + (today.toString() to n.coerceAtLeast(0))) }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PillButton("+ Water", Modifier.weight(1f)) { setWater(water + 1) }
                        PillButton("Undo water", filled = false) { setWater(water - 1) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PillButton("Start workout", Modifier.weight(1f), filled = false) { go(Tab.Gym) }
                        PillButton("♫ Music", filled = false) { openMusic(context) }
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Habits", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                if (selected == today) TextButton({ dialog = "habit" }) { Text("+ Add") }
            }
        }
        items(d.habits.size, key = { d.habits[it] }) { i ->
            val habit = d.habits[i]
            val editable = selected == today
            val done = d.done[selected.toString()].orEmpty()
            val checked = habit in done
            HabitRow(
                habit, checked, editable,
                Modifier.animateItem(),
                onToggle = {
                    Store.update { it.copy(done = it.done + (selected.toString() to if (checked) done - habit else done + habit)) }
                },
                onRemove = { Store.update { it.copy(habits = it.habits - habit) } },
            )
        }
        item {
            Row {
                TextButton({ dialog = "goals" }) { Text("Edit goals") }
                TextButton({ dialog = "music" }) { Text("Set music playlist") }
            }
        }
    }

    when (dialog) {
        "habit" -> FormDialog("New habit", listOf("Name"), onDismiss = { dialog = "" }) { (name) ->
            if (name.isNotEmpty() && name !in d.habits) Store.update { it.copy(habits = it.habits + name) }
            dialog = ""
        }
        "goals" -> FormDialog(
            "Daily goals",
            listOf("Calories", "Protein (g)", "Water (glasses)", "Running km per week"),
            initial = d.goals.run { listOf(kcal, protein, water, weekKm).map { it.toString() } },
            numeric = List(4) { true },
            onDismiss = { dialog = "" },
        ) { v ->
            val old = d.goals
            val n = listOf(old.kcal, old.protein, old.water, old.weekKm)
                .mapIndexed { i, o -> v[i].toIntOrNull()?.takeIf { it > 0 } ?: o }
            Store.update { it.copy(goals = Goals(n[0], n[1], n[2], n[3])) }
            dialog = ""
        }
        "music" -> FormDialog("Playlist link", listOf("YT Music URL"), listOf(d.music), onDismiss = { dialog = "" }) { (url) ->
            if (url.startsWith("https://")) Store.update { it.copy(music = url) }
            dialog = ""
        }
    }
}

/** Fades and slides a block in, once, a little after the one above it. */
@Composable
private fun Modifier.enter(index: Int): Modifier {
    var shown by rememberSaveable { mutableStateOf(false) }
    val progress = remember { Animatable(if (shown) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!shown) {
            delay(index * 70L)
            progress.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 220f))
            shown = true
        }
    }
    return graphicsLayer {
        alpha = progress.value.coerceIn(0f, 1f)
        translationY = (1f - progress.value) * 40.dp.toPx()
    }
}

@Composable
private fun StreakCard(history: History, modifier: Modifier) {
    val streak by animateIntAsState(history.streak, tween(900), label = "streak")
    val flame = rememberInfiniteTransition(label = "flame")
    val pulse by flame.animateFloat(
        1f, 1.14f, infiniteRepeatable(tween(850, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse",
    )
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(listOf(Lime, Violet))).padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "🔥", fontSize = 46.sp,
                modifier = Modifier.graphicsLayer {
                    if (history.streak > 0) { scaleX = pulse; scaleY = pulse }
                },
            )
            Column(Modifier.padding(start = 14.dp)) {
                Text("$streak day streak", color = Bg, fontSize = 30.sp, fontWeight = FontWeight.Black)
                Text(
                    when {
                        history.streak == 0 -> "Log anything today to start one"
                        !history.isActive(history.today) -> "Log something today to keep it"
                        else -> "Today is counted. Keep going!"
                    },
                    color = Bg,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            "Best ${history.best}  ·  ${history.activeDays} active days  ·  since " +
                history.start.format(DateTimeFormatter.ofPattern("d MMM yyyy")),
            color = Bg, fontSize = 13.sp, fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun DayDetails(d: AppData, history: History, date: LocalDate) {
    val day = history.day(date)
    Panel {
        Label(if (date == history.today) "Today" else date.format(DateTimeFormatter.ofPattern("EEEE, d MMMM")))
        if (day.morningRun) Text("🏃 Morning run done", fontSize = 13.sp)
        if (day.workouts.isNotEmpty()) Text(
            workoutTitle(day.workouts), color = workoutColor(day.workouts), fontSize = 20.sp, fontWeight = FontWeight.Black,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            ScoreRing(day.score(d))
            Spacer(Modifier.width(20.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Habits  ${d.habits.count { it in day.habitsDone }}/${d.habits.size}")
                Text("Water  ${day.water}/${d.goals.water} glasses")
                Text("Protein  ${day.protein}/${d.goals.protein} g")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tile("Calories", "${day.kcal}", "of ${d.goals.kcal}", Modifier.weight(1f))
            Tile("Running", "%.1f".format(day.km), "km", Modifier.weight(1f))
            Tile("Gym", "${day.sets.size}", "sets", Modifier.weight(1f))
        }
        if (day.sets.isNotEmpty()) {
            day.sets.groupBy { it.exercise }.forEach { (name, sets) ->
                Text("$name  ·  ${sets.size} sets  ·  best ${best(sets)?.weight()}", fontSize = 13.sp)
            }
        }
        day.meals.forEach { Text("${it.name}  ·  ${it.kcal} kcal", color = Muted, fontSize = 13.sp) }
        if (!day.active) Text(
            when {
                date < history.start -> "This was before you started."
                date == history.today -> "Nothing logged yet today."
                else -> "Nothing was logged. A rest day."
            },
            color = Muted,
        )
    }
}

@Composable
private fun Tile(label: String, value: String, unit: String, modifier: Modifier) = Column(
    modifier.clip(RoundedCornerShape(18.dp)).background(CardHigh).padding(12.dp),
) {
    Text(label, color = Muted, fontSize = 11.sp)
    Text(value, fontSize = 24.sp, fontWeight = FontWeight.Black)
    Text(unit, color = Lime, fontSize = 11.sp)
}

@Composable
private fun HabitRow(
    habit: String, checked: Boolean, editable: Boolean, modifier: Modifier, onToggle: () -> Unit, onRemove: () -> Unit,
) {
    val tick by animateFloatAsState(if (checked) 1f else 0f, spring(dampingRatio = 0.45f, stiffness = 500f), label = "tick")
    Row(
        modifier.fillMaxWidth()
            .then(if (editable) Modifier.bounceClick(onToggle) else Modifier)
            .clip(RoundedCornerShape(20.dp)).background(Card).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(CardHigh), contentAlignment = Alignment.Center) {
            Box(
                Modifier.fillMaxSize().graphicsLayer { scaleX = tick; scaleY = tick }.clip(CircleShape).background(Lime),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Check, if (checked) "Done" else null, tint = Bg) }
        }
        Text(habit, Modifier.padding(start = 14.dp).weight(1f))
        if (editable) Icon(
            Icons.Rounded.Close, "Remove habit",
            Modifier.bounceClick(onRemove).padding(4.dp).size(16.dp),
            tint = Muted,
        )
    }
}

@Composable
private fun ScoreRing(score: Float) {
    var target by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(score) { target = score }
    val p by animateFloatAsState(target, tween(800, easing = FastOutSlowInEasing), label = "score")
    Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(6.dp)) {
            val stroke = Stroke(10.dp.toPx(), cap = StrokeCap.Round)
            drawArc(CardHigh, 0f, 360f, false, style = stroke)
            drawArc(Accent, -90f, 360f * p, false, style = stroke)
        }
        Text("${(p * 100).toInt()}", fontSize = 34.sp, fontWeight = FontWeight.Black)
    }
}
