package com.gymapp

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/* Today's workout: pick the muscles, put the exercises in your order, start. */

/** The figure standing still at the hardest moment. Cheap enough for a long list. */
@Composable
private fun StillFigure(e: Exercise, modifier: Modifier) =
    Figure(e, remember { mutableFloatStateOf(0.4f) }, modifier, maxPixels = 220)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TodayPlan(
    day: String, all: List<Exercise>, state: LazyListState,
    tabs: @Composable () -> Unit, learn: (Exercise) -> Unit, start: () -> Unit, summary: () -> Unit,
) {
    val d = Store.data
    val chosen = d.training(day)
    val items = remember(d.workouts, d.plans, day) { d.plan(day, all) }
    val (done, total) = d.progress(day, items)
    var editing by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    val date = LocalDate.parse(day)
    fun save(new: List<PlanItem>) = Store.update { it.withPlan(day, new) }

    fun lastTrained(group: String) = d.workouts.filter { it.key < day && group in it.value }.keys.maxOrNull()
    // The group that has waited longest; never trained comes first.
    val waiting = remember(d.workouts, day) { muscleGroups.minBy { lastTrained(it).orEmpty() } }

    LazyColumn(
        Modifier.fillMaxSize(), state,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { tabs() }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Title(if (chosen.isEmpty()) "What are you training today?" else inOrder(chosen).joinToString(" + "))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    (muscleGroups + (chosen - muscleGroups.toSet())).forEach { group ->
                        Pill(if (chosen.isEmpty() && group == waiting) "★ $group" else group, group in chosen, color = workout(group).color) {
                            toggleWorkout(date, group, all)
                        }
                    }
                }
                if (chosen.isEmpty()) Text(
                    if (REST in d.workouts[day].orEmpty()) "Today is marked as a rest day 😌. Pick a muscle if you want to train anyway."
                    else "Pick one or more, like Chest and Triceps. ★ $waiting " + (
                        lastTrained(waiting)?.let { "has waited longest: ${ChronoUnit.DAYS.between(LocalDate.parse(it), date)} days." }
                            ?: "has not been trained yet."
                        ),
                    color = Muted, fontSize = 13.sp,
                )
            }
        }
        if (chosen.isNotEmpty()) {
            if (items.isNotEmpty()) item {
                val map = remember(items) { standing(items.mapNotNull { i -> all.firstOrNull { it.name == i.exercise }?.let { it to i.sets } }) }
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp))
                        .background(Brush.linearGradient(listOf(workoutColor(chosen).copy(alpha = 0.3f), Card)))
                        .border(1.dp, workoutColor(chosen).copy(alpha = 0.6f), RoundedCornerShape(30.dp)).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MuscleMap(map, Modifier.weight(1.35f), names = false, pixels = 320)
                        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Stat("Exercises", "${items.size}")
                            Stat("Sets", if (done > 0) "$done/$total" else "$total")
                            Stat("About", "${minutes(total, d.rest)} min")
                        }
                    }
                    if (done > 0) Bar(done / total.toFloat())
                    PillButton(
                        when { done == 0 -> "▶ Start workout"; done < total -> "▶ Continue workout"; else -> "Done ✓  See summary" },
                        Modifier.fillMaxWidth(), onClick = if (done < total) start else summary,
                    )
                    if (done in 1 until total) TextButton(summary, Modifier.align(Alignment.CenterHorizontally)) { Text("Summary so far") }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Your order", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text(
                            if (items.isEmpty()) "No exercises yet. Add the ones you want."
                            else "Drag ≡ to change it. Tap one to set its sets and reps.",
                            color = Muted, fontSize = 12.sp,
                        )
                    }
                    if (planKey(chosen) in d.plans) TextButton({ Store.update { it.copy(plans = it.plans - planKey(chosen)) } }) { Text("Reset") }
                }
            }
            if (items.isNotEmpty()) item {
                OrderList(items, all, { d.setsOn(day, it).size }, { editing = it }, ::save)
            }
            item { PillButton("+ Add exercise", Modifier.fillMaxWidth(), filled = false) { adding = true } }
            item {
                Panel {
                    Label("Rest between sets")
                    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                        listOf(45, 60, 90, 120, 180).forEach { s ->
                            Pill(if (s < 120) "$s s" else "${s / 60} min", d.rest == s) { Store.update { it.copy(rest = s) } }
                        }
                    }
                }
            }
        }
    }

    editing?.let { name ->
        val at = items.indexOfFirst { it.exercise == name }
        val e = all.firstOrNull { it.name == name }
        if (at < 0 || e == null) editing = null
        else ItemSheet(
            e, items[at], close = { editing = null },
            change = { new -> save(items.map { if (it.exercise == name) new else it }) },
            learn = { editing = null; learn(e) },
            remove = { editing = null; save(items - items[at]) },
        )
    }
    if (adding) AddSheet(all.filter { e -> items.none { it.exercise == e.name } }, inOrder(chosen).firstOrNull { it in muscleGroups } ?: muscleGroups[0], { adding = false }) { e ->
        save(items + PlanItem(e.name, 3, usualReps(e)))
    }
}

private val rowHeight = 92.dp

/** The exercises, dragged into place by their handle. Every row knows its own height, so rows can slide freely. */
@Composable
private fun OrderList(
    items: List<PlanItem>, all: List<Exercise>, done: (String) -> Int, open: (String) -> Unit, save: (List<PlanItem>) -> Unit,
) {
    val height = with(LocalDensity.current) { rowHeight.toPx() }
    var order by remember { mutableStateOf(items) }
    var held by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(items) { order = items }
    val saveNow by rememberUpdatedState(save)
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    Box(Modifier.fillMaxWidth().height(rowHeight * order.size)) {
        order.forEachIndexed { index, item ->
            val e = all.firstOrNull { it.name == item.exercise } ?: return@forEachIndexed
            key(item.exercise) {
                val y = remember { Animatable(index * height) }
                val lifted = held == item.exercise
                LaunchedEffect(index, lifted) { if (!lifted) y.animateTo(index * height, spring(0.75f, 500f)) }
                val scale by animateFloatAsState(if (lifted) 1.03f else 1f, label = "lift")
                val count = done(item.exercise)
                val finished = count >= item.sets
                Row(
                    Modifier.offset { IntOffset(0, y.value.roundToInt()) }.zIndex(if (lifted) 1f else 0f)
                        .graphicsLayer { scaleX = scale; scaleY = scale }
                        .fillMaxWidth().height(rowHeight).padding(bottom = 10.dp)
                        .bounceClick { open(item.exercise) }
                        .clip(RoundedCornerShape(24.dp)).background(if (lifted) CardHigh else Card)
                        .border(1.dp, if (lifted) Violet else if (finished) Lime.copy(alpha = 0.5f) else Color.Transparent, RoundedCornerShape(24.dp))
                        .padding(start = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (finished) "✓" else "${index + 1}", Modifier.width(24.dp),
                        color = if (finished) Lime else workout(e.group).color, fontSize = 20.sp, fontWeight = FontWeight.Black,
                    )
                    StillFigure(e, Modifier.size(76.dp))
                    Column(Modifier.weight(1f).padding(start = 6.dp)) {
                        Text(e.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            (if (count > 0) "$count of ${item.sets} sets" else "${item.sets} sets") + " · ${item.reps} ${if (e.hold) "seconds" else "reps"}",
                            color = if (count > 0) Lime else Muted, fontSize = 13.sp, maxLines = 1,
                        )
                        Text(e.group, color = workout(e.group).color, fontSize = 11.sp)
                    }
                    Box(
                        Modifier.fillMaxHeight().width(54.dp).pointerInput(item.exercise) {
                            var top = 0f
                            fun drop() {
                                held = null
                                saveNow(order)
                            }
                            detectDragGestures(
                                onDragStart = { top = y.value; held = item.exercise; haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                                onDragEnd = ::drop, onDragCancel = ::drop,
                            ) { change, amount ->
                                change.consume()
                                top = (top + amount.y).coerceIn(0f, (order.size - 1) * height)
                                val now = top
                                scope.launch { y.snapTo(now) }
                                val from = order.indexOfFirst { it.exercise == item.exercise }
                                val to = (now / height).roundToInt()
                                if (from >= 0 && from != to) {
                                    order = order.toMutableList().apply { add(to, removeAt(from)) }
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Rounded.DragHandle, "Drag to change the order", tint = Muted) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ItemSheet(e: Exercise, item: PlanItem, close: () -> Unit, change: (PlanItem) -> Unit, learn: () -> Unit, remove: () -> Unit) {
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Card) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Figure(e, rememberPhase(true, e.repMillis), Modifier.size(110.dp), steps = 24, maxPixels = 260)
                Column(Modifier.padding(start = 12.dp)) {
                    Text(e.group, color = workout(e.group).color, fontSize = 12.sp)
                    Text(e.name, fontSize = 20.sp, fontWeight = FontWeight.Black)
                }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                Stepper(item.sets.toFloat(), 1f, "sets", Modifier.weight(1f), max = 12f) { if (it >= 1) change(item.copy(sets = it.roundToInt())) }
                Stepper(item.reps.toFloat(), if (e.hold) 5f else 1f, if (e.hold) "seconds" else "reps", Modifier.weight(1f), max = 300f) {
                    if (it >= 1) change(item.copy(reps = it.roundToInt()))
                }
            }
            PillButton("How to do it", Modifier.fillMaxWidth(), filled = false, onClick = learn)
            TextButton(remove, Modifier.align(Alignment.CenterHorizontally)) { Text("Remove from this plan", color = Orange) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddSheet(free: List<Exercise>, first: String, close: () -> Unit, add: (Exercise) -> Unit) {
    var group by remember { mutableStateOf(first) }
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Card) {
        Column(Modifier.fillMaxHeight(0.8f).padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Add exercise", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                muscleGroups.forEach { Pill(it, it == group, color = workout(it).color) { group = it } }
            }
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val shown = free.filter { it.group == group }
                if (shown.isEmpty()) item { Text("All $group exercises are already in your plan.", color = Muted) }
                items(shown, key = { it.name }) { e ->
                    Row(
                        Modifier.animateItem().fillMaxWidth().bounceClick { add(e) }.clip(RoundedCornerShape(22.dp)).background(CardHigh)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StillFigure(e, Modifier.size(76.dp))
                        Text(e.name, Modifier.weight(1f).padding(start = 10.dp), fontWeight = FontWeight.Bold)
                        Text("+", Modifier.padding(horizontal = 12.dp), color = Lime, fontSize = 26.sp, fontWeight = FontWeight.Black)
                    }
                }
            }
        }
    }
}
