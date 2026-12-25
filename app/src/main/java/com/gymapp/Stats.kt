package com.gymapp

import java.time.LocalDate

/** Everything logged on one day. */
data class DayStats(
    val habitsDone: Set<String> = emptySet(),
    val water: Int = 0,
    val meals: List<Meal> = emptyList(),
    val sets: List<SetLog> = emptyList(),
    val runs: List<Run> = emptyList(),
    val workouts: Set<String> = emptySet(),
    val ranByHand: Boolean = false,
) {
    val morningRun get() = ranByHand || runs.isNotEmpty()

    val active get() = habitsDone.isNotEmpty() || water > 0 || meals.isNotEmpty() || sets.isNotEmpty() || runs.isNotEmpty() || workouts.isNotEmpty() || ranByHand
    val kcal get() = meals.sumOf { it.kcal }
    val protein get() = meals.sumOf { it.protein }
    val km get() = runs.sumOf { it.meters.toDouble() } / 1000

    /** 0..1: equal parts habits, water and protein. */
    fun score(d: AppData): Float = listOf(
        if (d.habits.isEmpty()) 0f else d.habits.count { it in habitsDone } / d.habits.size.toFloat(),
        water / d.goals.water.coerceAtLeast(1).toFloat(),
        protein / d.goals.protein.coerceAtLeast(1).toFloat(),
    ).map { it.coerceIn(0f, 1f) }.average().toFloat()
}

class History(d: AppData, val today: LocalDate) {
    private val days: Map<LocalDate, DayStats>
    val start: LocalDate
    val activeDays: Int
    val streak: Int
    val best: Int

    init {
        val meals = d.meals.groupBy { it.date }
        val sets = d.sets.groupBy { it.date }
        val runs = d.runs.groupBy { it.date }
        days = (d.done.keys + d.water.keys + meals.keys + sets.keys + runs.keys + d.workouts.keys + d.ran).associate { key ->
            LocalDate.parse(key) to DayStats(
                d.done[key].orEmpty(), d.water[key] ?: 0, meals[key].orEmpty(), sets[key].orEmpty(), runs[key].orEmpty(),
                d.workouts[key].orEmpty(),
                key in d.ran,
            )
        }
        val active = days.filterValues { it.active }.keys.sorted()
        start = active.firstOrNull() ?: today
        activeDays = active.size

        var run = 0
        var longest = 0
        var previous: LocalDate? = null
        for (day in active) {
            run = if (previous?.plusDays(1) == day) run + 1 else 1
            longest = maxOf(longest, run)
            previous = day
        }
        best = longest

        // Today does not break the streak until it is over.
        var day = if (isActive(today)) today else today.minusDays(1)
        var count = 0
        while (isActive(day)) { count++; day = day.minusDays(1) }
        streak = count
    }

    fun day(date: LocalDate) = days[date] ?: DayStats()
    fun isActive(date: LocalDate) = days[date]?.active == true
}
