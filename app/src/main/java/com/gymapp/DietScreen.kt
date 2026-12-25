package com.gymapp

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

val Orange = Color(0xFFFFB45A)

private val slotIcons = mapOf("Breakfast" to "🌅", "Lunch" to "🍛", "Snack" to "🍵", "Dinner" to "🌙")

@Composable
fun DietScreen() {
    val context = LocalContext.current.applicationContext
    val foods by produceState(emptyList<Food>()) { value = withContext(Dispatchers.Default) { Foods.all(context) } }
    var page by rememberSaveable { mutableStateOf("day") }
    var daysAgo by rememberSaveable { mutableIntStateOf(0) }
    var slot by rememberSaveable { mutableStateOf(slotNow()) }
    val date = LocalDate.now().minusDays(daysAgo.toLong()).toString()
    val listState = rememberLazyListState()
    val mine = Store.data.myFoods
    val all = remember(foods, mine) { mine + foods }
    BackHandler(page != "day") { page = "day" }

    AnimatedContent(
        page,
        Modifier.fillMaxSize(),
        transitionSpec = {
            val way = if (targetState != "day") 1 else -1
            (slideInHorizontally(tween(260)) { way * it / 3 } + fadeIn(tween(260))) togetherWith
                (slideOutHorizontally(tween(180)) { -way * it / 3 } + fadeOut(tween(120)))
        },
        label = "diet",
    ) { shown ->
        val back = { page = "day" }
        when (shown) {
            "add" -> AddFood(all, date, slot, { slot = it }, { page = "recipe" }, back)
            "roti" -> RotiPage(all, date, slot, { slot = it }, back)
            "chicken" -> ChickenPage(all, date, slot, { slot = it }, back)
            "recipe" -> RecipePage(all, back)
            else -> Day(date, daysAgo, { daysAgo = it }, listState) { next, where ->
                slot = where ?: slotNow()
                page = next
            }
        }
    }
}

@Composable
private fun Day(
    date: String, daysAgo: Int, go: (Int) -> Unit,
    state: androidx.compose.foundation.lazy.LazyListState,
    open: (page: String, slot: String?) -> Unit,
) {
    val d = Store.data
    val meals = d.meals.filter { it.date == date }
    var naming by remember { mutableStateOf<List<Meal>?>(null) }
    var removing by remember { mutableStateOf<Usual?>(null) }

    LazyColumn(
        Modifier.fillMaxSize(),
        state = state,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Label("Diet")
                    Title(
                        when (daysAgo) {
                            0 -> "Today's food"
                            1 -> "Yesterday"
                            else -> LocalDate.parse(date).format(DateTimeFormatter.ofPattern("d MMM, EEE"))
                        },
                    )
                }
                Pill("‹", false) { go(daysAgo + 1) }
                if (daysAgo > 0) {
                    Spacer(Modifier.width(8.dp))
                    Pill("›", false) { go(daysAgo - 1) }
                }
            }
        }
        item { Summary(meals, d.goals) }
        item {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                listOf(
                    Triple("🔎", "Search", "add"), Triple("🍞", "Roti", "roti"),
                    Triple("🍗", "Chicken", "chicken"), Triple("⭐", "My recipe", "recipe"),
                ).forEach { (icon, name, page) ->
                    Column(
                        Modifier.weight(1f).bounceClick { open(page, null) }.clip(RoundedCornerShape(22.dp))
                            .background(Card).padding(vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(icon, fontSize = 26.sp)
                        Text(name, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
        if (d.usuals.isNotEmpty()) item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Label("My usual · tap to add")
                Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                    d.usuals.forEach { u ->
                        Row(
                            Modifier.clip(RoundedCornerShape(50)).background(CardHigh),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${u.name} · ${u.meals.sumOf { it.kcal }}",
                                Modifier.bounceClick {
                                    logMeals(u.meals, date, u.meals.firstOrNull()?.slot?.takeIf { it in slots } ?: slotNow())
                                }.padding(start = 16.dp, top = 11.dp, bottom = 11.dp),
                                fontSize = 14.sp, fontWeight = FontWeight.Bold,
                            )
                            Icon(
                                Icons.Rounded.Close, "Forget ${u.name}",
                                Modifier.bounceClick { removing = u }.padding(10.dp).size(16.dp), tint = Muted,
                            )
                        }
                    }
                }
            }
        }
        // Meals from before there were slots are shown at the end.
        items(slots + if (meals.any { it.slot !in slots }) listOf("") else emptyList(), key = { "slot$it" }) { slot ->
            val here = meals.filter { if (slot.isEmpty()) it.slot !in slots else it.slot == slot }
            Panel(Modifier.animateItem().animateContentSize()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(slotIcons[slot] ?: "🍽️", fontSize = 22.sp)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(slot.ifEmpty { "Other" }, fontSize = 18.sp, fontWeight = FontWeight.Black)
                        Text(
                            if (here.isEmpty()) "Nothing yet" else "${here.sumOf { it.kcal }} kcal · ${here.sumOf { it.protein }} g protein",
                            color = Muted, fontSize = 12.sp,
                        )
                    }
                    if (slot.isNotEmpty()) Pill("+ Add", here.isEmpty() && slot == slotNow() && daysAgo == 0) { open("add", slot) }
                }
                here.forEach { m ->
                    key(m.id) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(m.name, fontWeight = FontWeight.Bold)
                                Text(
                                    listOf(m.detail, "${m.protein} g protein").filter { it.isNotEmpty() }.joinToString(" · "),
                                    color = Muted, fontSize = 12.sp,
                                )
                            }
                            Text("${m.kcal}", color = Lime, fontWeight = FontWeight.Black)
                            Icon(
                                Icons.Rounded.Close, "Delete ${m.name}",
                                Modifier.bounceClick { Store.update { a -> a.copy(meals = a.meals.filter { it.id != m.id }) } }
                                    .padding(start = 12.dp, top = 6.dp, bottom = 6.dp).size(20.dp),
                                tint = Muted,
                            )
                        }
                    }
                }
                if (slot.isNotEmpty() && here.isNotEmpty()) TextButton({ naming = here }) { Text("☆ Save as my usual") }
            }
        }
        item {
            Text(
                "Calories are estimates. Weighing your food makes them much closer.",
                color = Muted, fontSize = 11.sp,
            )
        }
    }

    naming?.let { chosen ->
        FormDialog("Save as my usual", listOf("Name"), listOf("My ${chosen.first().slot.lowercase()}"), onDismiss = { naming = null }) { (name) ->
            if (name.isNotEmpty()) {
                Store.update { a -> a.copy(usuals = a.usuals.filter { it.name != name } + Usual(name, chosen)) }
                naming = null
            }
        }
    }
    removing?.let { u ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Forget \"${u.name}\"?") },
            text = { Text("Food you already logged stays.") },
            confirmButton = {
                TextButton({
                    Store.update { a -> a.copy(usuals = a.usuals - u) }
                    removing = null
                }) { Text("Forget") }
            },
            dismissButton = { TextButton({ removing = null }) { Text("Keep") } },
        )
    }
}

@Composable
private fun Summary(meals: List<Meal>, goals: Goals) {
    val kcal = meals.sumOf { it.kcal }
    val protein = meals.sumOf { it.protein }
    val carbs = meals.sumOf { it.carbs }
    val fat = meals.sumOf { it.fat }
    val moving by animateFloatAsState(kcal.toFloat(), tween(700, easing = FastOutSlowInEasing), label = "kcal")
    val goal = goals.kcal.coerceAtLeast(1)
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(138.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize().padding(8.dp)) {
                    val line = Stroke(13.dp.toPx(), cap = StrokeCap.Round)
                    drawArc(CardHigh, -90f, 360f, false, style = line)
                    val sweep = (moving / goal).coerceIn(0f, 1f) * 360
                    if (sweep > 0) drawArc(Accent, -90f, sweep, false, style = line)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${moving.roundToInt()}", fontSize = 30.sp, fontWeight = FontWeight.Black)
                    Text("of ${goals.kcal} kcal", color = Muted, fontSize = 11.sp)
                }
            }
            Column(Modifier.weight(1f).padding(start = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val energy = (protein * 4 + carbs * 4 + fat * 9).coerceAtLeast(1).toFloat()
                Macro("Protein", "$protein / ${goals.protein} g", protein / goals.protein.coerceAtLeast(1).toFloat(), Lime)
                Macro("Carbs", "$carbs g", carbs * 4 / energy, Violet)
                Macro("Fat", "$fat g", fat * 9 / energy, Orange)
            }
        }
        val left = goals.kcal - kcal
        Text(
            when {
                meals.isEmpty() -> "Nothing logged. Tap a meal below to start."
                left >= 0 && protein < goals.protein -> "$left kcal left, and ${goals.protein - protein} g protein to go."
                left >= 0 -> "$left kcal left. Protein goal done 💪"
                else -> "${-left} kcal over your goal."
            },
            color = Muted, fontSize = 13.sp,
        )
    }
}

@Composable
fun Macro(label: String, value: String, progress: Float, color: Color) {
    val p by animateFloatAsState(progress.coerceIn(0f, 1f), tween(600), label = label)
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row {
            Text(label, Modifier.weight(1f), color = Muted, fontSize = 12.sp)
            Text(value, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)).background(CardHigh)) {
            Box(Modifier.fillMaxWidth(p).fillMaxHeight().background(color))
        }
    }
}
