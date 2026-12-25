package com.gymapp

import kotlin.math.min

/* Which exercises to do today, in which order, and how the logged sets compare with last time. No screens here. */

/** One line of a workout plan. reps means seconds for exercises you hold, like the plank. */
data class PlanItem(val exercise: String, val sets: Int = 3, val reps: Int = 10)

/** Names match the workout choices on Home. */
val muscleGroups = listOf("Chest", "Back", "Shoulder", "Leg", "Biceps", "Triceps", "Abs")
private val bigGroups = setOf("Chest", "Back", "Shoulder", "Leg")

/** The order a suggested plan starts with: heavy lifts for many muscles first, small ones last. */
private val suggestedOrder = mapOf(
    "Chest" to listOf("Bench Press", "Incline Dumbbell Press", "Pec Deck Fly", "Cable Crossover", "Chest Dip", "Push Up"),
    "Back" to listOf("Lat Pulldown", "Barbell Row", "Seated Cable Row", "One-Arm Dumbbell Row", "Deadlift", "Face Pull", "Pull Up"),
    "Shoulder" to listOf("Overhead Press", "Lateral Raise", "Reverse Pec Deck", "Dumbbell Shrug", "Front Raise", "Upright Row"),
    "Leg" to listOf("Back Squat", "Leg Press", "Romanian Deadlift", "Leg Extension", "Leg Curl", "Calf Raise", "Lunge", "Goblet Squat"),
    "Biceps" to listOf("Biceps Curl", "Hammer Curl", "Preacher Curl", "Alternating Dumbbell Curl", "Cable Curl"),
    "Triceps" to listOf("Triceps Pushdown", "Skull Crusher", "Overhead Extension", "Close-Grip Bench Press", "Bench Dip"),
    "Abs" to listOf("Crunch", "Lying Leg Raise", "Plank", "Cable Crunch", "Hanging Knee Raise", "Mountain Climber"),
)

/** What was picked for a day, without the things that have no gym exercises. */
fun AppData.training(day: String): Set<String> = workouts[day].orEmpty() - REST - "Running"

/** The same muscles always share one plan, whatever order they were picked in. */
fun planKey(names: Collection<String>) = names.sorted().joinToString("+")

/** Muscle groups in training order, then the ones you typed yourself. */
fun inOrder(names: Collection<String>) = muscleGroups.filter { it in names } + (names - muscleGroups.toSet()).sorted()

fun usualReps(e: Exercise) = when {
    e.hold -> 30
    e.group == "Abs" || e.name == "Calf Raise" -> 15
    e.kit == Kit.BAR || e.kit == Kit.SLED || e.kit == Kit.BODY -> 10
    else -> 12
}

/** "of" is how many groups share the workout: the more there are, the fewer exercises each gets. */
fun suggestedPlan(names: Collection<String>, all: List<Exercise>, of: Int = names.size): List<PlanItem> =
    inOrder(names).flatMap { group ->
        val big = group in bigGroups
        val count = when (of) {
            1 -> if (big) 6 else 4
            2 -> if (big) 4 else 3
            else -> if (big) 3 else 2
        }
        suggestedOrder[group].orEmpty().mapNotNull { name -> all.firstOrNull { it.name == name } }
            .take(count).map { PlanItem(it.name, 3, usualReps(it)) }
    }

/** Your own plan for these muscles if you changed it, otherwise the suggested one. */
fun AppData.plan(day: String, all: List<Exercise>): List<PlanItem> {
    val names = training(day)
    if (names.isEmpty()) return emptyList()
    return plans[planKey(names)]?.filter { item -> all.any { it.name == item.exercise } } ?: suggestedPlan(names, all)
}

fun AppData.withPlan(day: String, items: List<PlanItem>) = copy(plans = plans + (planKey(training(day)) to items))

/**
 * Changes what is trained on a day. If you had arranged a plan of your own, adding or removing a muscle keeps
 * your order instead of starting again.
 */
fun AppData.choose(day: String, next: Set<String>, all: List<Exercise>): AppData {
    val changed = copy(workouts = if (next.isEmpty()) workouts - day else workouts + (day to next))
    val before = training(day)
    val after = changed.training(day)
    val mine = plans[planKey(before)]
    if (mine == null || after.isEmpty() || before == after || planKey(after) in plans) return changed
    val groupOf = all.associate { it.name to it.group }
    val kept = mine.filter { groupOf[it.exercise] !in before - after }
    val added = suggestedPlan(after - before, all, after.size).filter { new -> kept.none { it.exercise == new.exercise } }
    // Big muscles go before small ones.
    val first = muscleGroups.indexOf(added.firstOrNull()?.let { groupOf[it.exercise] })
    val then = muscleGroups.indexOf(kept.firstOrNull()?.let { groupOf[it.exercise] })
    return changed.withPlan(day, if (first in 0 until then) added + kept else kept + added)
}

/* ---------- Sets ---------- */

fun AppData.setsOn(day: String, exercise: String) = sets.filter { it.date == day && it.exercise == exercise }

/** The sets of the last day before this one on which the exercise was done. */
fun AppData.lastTime(day: String, exercise: String): List<SetLog> {
    val earlier = sets.filter { it.exercise == exercise && it.date < day }
    val date = earlier.maxOfOrNull { it.date } ?: return emptyList()
    return earlier.filter { it.date == date }
}

/** Sets done out of sets planned. Extra sets do not count twice. */
fun AppData.progress(day: String, items: List<PlanItem>): Pair<Int, Int> =
    items.sumOf { min(setsOn(day, it.exercise).size, it.sets) } to items.sumOf { it.sets }

/** The next exercise that still has sets left, looking onward from "from" and then from the top. */
fun AppData.nextUnfinished(day: String, items: List<PlanItem>, from: Int): Int? =
    (from until items.size).plus(0 until min(from, items.size))
        .firstOrNull { setsOn(day, items[it].exercise).size < items[it].sets }

/** The weight as it was loaded. Sets from before the app knew about sides only have a total. */
fun SetLog.load(kit: Kit): Load {
    if (left.isNotEmpty() || right.isNotEmpty() || bar > 0 || kg == 0f) return Load(left, right, bar)
    return when (kit) {
        Kit.BAR, Kit.SLED -> {
            val side = platesFor((kg - if (kit == Kit.BAR) 20 else 0) / 2)
            Load(side, side, kg - 2 * side.sum())
        }
        Kit.PAIR, Kit.STACKS -> Load(listOf(kg), listOf(kg))
        else -> Load(bar = kg)
    }
}

private fun firstLoad(e: Exercise) = when (e.kit) {
    Kit.BAR -> Load(bar = if (e.gear == "ez") 10f else 20f)
    Kit.SLED -> Load(listOf(10f), listOf(10f))
    Kit.PAIR, Kit.STACKS -> Load(listOf(5f), listOf(5f))
    Kit.ONE -> Load(bar = 10f)
    Kit.STACK -> Load(bar = 15f)
    Kit.BODY -> Load()
}

/** A starting point for the next set, so most sets need no typing. */
fun AppData.nextLoad(day: String, e: Exercise): Load {
    val today = setsOn(day, e.name)
    val last = lastTime(day, e.name)
    val same = last.getOrNull(today.size) // the set with this number last time
    val before = today.lastOrNull() ?: return (same ?: return firstLoad(e)).load(e.kit)
    // Follow last time's steps if the weight changed from set to set. Otherwise stay with today's weight.
    return if (same != null && same.kg != last[today.size - 1].kg) same.load(e.kit) else before.load(e.kit)
}

fun AppData.advice(day: String, e: Exercise, item: PlanItem): String {
    val last = lastTime(day, e.name)
    if (last.isEmpty()) return "First time: start light and learn the movement."
    val then = last.getOrNull(setsOn(day, e.name).size) ?: last.last()
    val text = "Last time: ${then.text(e)}"
    val finished = last.size >= item.sets && last.all { it.reps >= item.reps }
    return when {
        !finished -> text
        e.kit == Kit.BODY && then.kg == 0f -> "$text · all sets done, try ${if (e.hold) "5 s" else "1–2 reps"} more"
        else -> "$text · all sets done, try a bit heavier"
    }
}

/** Heavier than ever before this day, or the same weight for more reps. */
fun AppData.isBest(set: SetLog): Boolean {
    val earlier = sets.filter { it.exercise == set.exercise && it.date < set.date }
    val top = earlier.maxOfOrNull { it.kg } ?: return false
    return set.kg > top || (set.kg == top && set.reps > earlier.filter { it.kg == top }.maxOf { it.reps })
}

fun best(sets: List<SetLog>) = sets.maxWithOrNull(compareBy({ it.kg }, { it.reps }))

/** "60 kg", or "15 + 15 kg" for a pair of dumbbells. */
fun SetLog.weight() = when {
    kg == 0f -> "body weight"
    bar == 0f && left.size == 1 && right.size == 1 -> "${kilos(left[0])} + ${kilos(right[0])} kg"
    else -> "${kilos(kg)} kg"
}

/** How a bar was loaded, for sets that have plates on it. */
fun SetLog.parts() = if (bar > 0 && kg > bar) "Left ${kilos(left.sum())} · bar ${kilos(bar)} · right ${kilos(right.sum())} kg" else null

fun SetLog.text(e: Exercise?) = weight() + if (e?.hold == true) " for $reps s" else " × $reps"

/** Adds a set. It also ticks the muscle on Home, unless the exercise is already part of today's plan. */
fun AppData.withSet(set: SetLog, e: Exercise, all: List<Exercise>): AppData {
    val logged = copy(sets = sets + set)
    val now = plan(set.date, all)
    if (now.any { it.exercise == e.name }) return logged
    val before = training(set.date)
    val after = before + e.group
    val next = logged.copy(workouts = workouts + (set.date to workouts[set.date].orEmpty() - REST + e.group))
    // An extra exercise for another muscle joins today's plan at the end, so the order you are following stays.
    return if (before.isEmpty() || after == before || planKey(after) in plans) next
    else next.withPlan(set.date, now + PlanItem(e.name, 3, usualReps(e)))
}

/** Rough length: about 45 seconds a set, then the rest. */
fun minutes(sets: Int, rest: Int) = (sets * (45 + rest) + 59) / 60
