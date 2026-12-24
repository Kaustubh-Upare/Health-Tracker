package com.gymapp

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

@Composable
fun HomeScreen(go: (Tab) -> Unit, openProfile: () -> Unit) {
    val context = LocalContext.current
    val d = Store.data
    val day = today()
    val done = d.done[day].orEmpty()
    val water = d.water[day] ?: 0
    val protein = d.meals.filter { it.date == day }.sumOf { it.protein }
    // Score: equal parts habits, water and protein.
    val score = listOf(
        if (d.habits.isEmpty()) 0f else d.habits.count { it in done } / d.habits.size.toFloat(),
        water / d.goals.water.coerceAtLeast(1).toFloat(),
        protein / d.goals.protein.coerceAtLeast(1).toFloat(),
    ).map { it.coerceIn(0f, 1f) }.average().toFloat()

    var dialog by remember { mutableStateOf("") }
    val greeting = when (LocalTime.now().hour) { in 0..11 -> "Good morning"; in 12..16 -> "Good afternoon"; else -> "Good evening" }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Label(LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE · MMM d")))
                    Title(if (d.profile.name.isEmpty()) "$greeting 🔥" else "$greeting,\n${d.profile.name}")
                }
                Box(
                    Modifier.size(52.dp).bounceClick(openProfile).clip(CircleShape).background(Accent),
                    contentAlignment = Alignment.Center,
                ) { Text(d.profile.name.take(1).uppercase().ifEmpty { "☺" }, color = Bg, fontSize = 22.sp, fontWeight = FontWeight.Black) }
            }
        }
        item {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ScoreRing(score)
                    Spacer(Modifier.width(20.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Habits  ${d.habits.count { it in done }}/${d.habits.size}")
                        Text("Water  $water/${d.goals.water} glasses")
                        Text("Protein  $protein/${d.goals.protein} g")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton("+ Water", Modifier.weight(1f)) {
                        Store.update { it.copy(water = it.water + (day to water + 1)) }
                    }
                    PillButton("Undo", filled = false) {
                        Store.update { it.copy(water = it.water + (day to (water - 1).coerceAtLeast(0))) }
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Start workout", Modifier.weight(1f)) { go(Tab.Gym) }
                PillButton("♫ Music", filled = false) { openMusic(context) }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Daily habits", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                TextButton({ dialog = "habit" }) { Text("+ Add") }
            }
        }
        items(d.habits, key = { it }) { habit ->
            val checked = habit in done
            Row(
                Modifier.animateItem().fillMaxWidth()
                    .bounceClick {
                        Store.update { it.copy(done = it.done + (day to if (checked) done - habit else done + habit)) }
                    }
                    .clip(RoundedCornerShape(20.dp)).background(Card).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(28.dp).clip(CircleShape).background(if (checked) Lime else CardHigh),
                    contentAlignment = Alignment.Center,
                ) { if (checked) Icon(Icons.Rounded.Check, "Done", tint = Bg) }
                Text(habit, Modifier.padding(start = 14.dp).weight(1f))
                Icon(
                    Icons.Rounded.Close, "Remove habit",
                    Modifier.bounceClick { Store.update { it.copy(habits = it.habits - habit) } }.padding(4.dp).size(16.dp),
                    tint = Muted,
                )
            }
        }
        item { WeekRuns(d) }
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

@Composable
private fun ScoreRing(score: Float) {
    val p by animateFloatAsState(score, tween(700), label = "score")
    Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(6.dp)) {
            val stroke = Stroke(10.dp.toPx(), cap = StrokeCap.Round)
            drawArc(CardHigh, 0f, 360f, false, style = stroke)
            drawArc(Accent, -90f, 360f * p, false, style = stroke)
        }
        Text("${(score * 100).toInt()}", fontSize = 34.sp, fontWeight = FontWeight.Black)
    }
}

@Composable
private fun WeekRuns(d: AppData) {
    val days = (6 downTo 0).map { LocalDate.now().minusDays(it.toLong()) }
    val km = days.map { day -> d.runs.filter { it.date == day.toString() }.sumOf { it.meters.toDouble() } / 1000 }
    val max = km.max().coerceAtLeast(1.0)
    Panel {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Label("Running · last 7 days")
            Text("%.1f / %d km".format(km.sum(), d.goals.weekKm), fontWeight = FontWeight.Bold)
        }
        Canvas(Modifier.fillMaxWidth().height(90.dp)) {
            val slot = size.width / 7
            km.forEachIndexed { i, v ->
                val h = (size.height * (v / max).toFloat()).coerceAtLeast(6.dp.toPx())
                drawRoundRect(
                    if (v > 0) Lime else CardHigh,
                    Offset(slot * i + slot * 0.2f, size.height - h),
                    Size(slot * 0.6f, h),
                    androidx.compose.ui.geometry.CornerRadius(8.dp.toPx()),
                )
            }
        }
        Row { days.forEach { Text(it.dayOfWeek.name.take(1), Modifier.weight(1f), Muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center) } }
    }
}
