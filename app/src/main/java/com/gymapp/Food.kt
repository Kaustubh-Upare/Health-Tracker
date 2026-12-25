package com.gymapp

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalTime
import kotlin.math.roundToInt

/* Foods and the arithmetic behind the Diet tab. The lists are made by tools/food/make_foods.py. */

data class Nutrition(val kcal: Float = 0f, val protein: Float = 0f, val carbs: Float = 0f, val fat: Float = 0f) {
    operator fun plus(o: Nutrition) = Nutrition(kcal + o.kcal, protein + o.protein, carbs + o.carbs, fat + o.fat)
    operator fun times(x: Float) = Nutrition(kcal * x, protein * x, carbs * x, fat * x)
}

/** Pure oil or ghee. */
fun oil(grams: Float) = Nutrition(kcal = grams * 9, fat = grams)

data class Portion(val unit: String, val grams: Float)

data class Food(
    val name: String,
    /** Other names people search for. */
    val other: String = "",
    val group: String,
    val source: String,
    /** In 100 g. */
    val per100: Nutrition,
    /** Grams 0 means "the user's katori". */
    val portions: List<Portion> = emptyList(),
    val recipe: String = "",
    /** Grams of cooking oil or ghee in 100 g. */
    val oil: Float = 0f,
    val maharashtrian: Boolean = false,
) {
    val key = " " + plainSpelling("$name $other")
    private val nameKey = plainSpelling(name)

    /** Your own pot is known per katori only: its cooked weight differs from what went in. */
    fun units(katori: Int): List<Portion> =
        portions.map { if (it.grams == 0f) it.copy(grams = katori.toFloat()) else it } +
            if (source == POT) emptyList() else listOf(Portion("gram", 1f))

    /** oilChange: -0.5 is half the usual oil, +0.5 is half more. */
    fun nutrition(grams: Float, oilChange: Float = 0f) = per100 * (grams / 100) + oil(grams * oil / 100 * oilChange)

    /** Smaller is a better match; null is no match. */
    fun rank(words: List<String>): Int? {
        if (words.any { it !in key }) return null
        val first = words.firstOrNull() ?: return 0
        val place = when {
            nameKey.startsWith(first) -> 0
            " $first" in " $nameKey" -> 1
            " $first" in key -> 2
            else -> 3
        }
        return place * 2 + if (source == BOOK) 3 else 0
    }

    fun toJson(): JSONObject = JSONObject().put("n", name).put("a", other).put("g", group).put("s", source)
        .put("k", per100.kcal.toDouble()).put("p", per100.protein.toDouble())
        .put("c", per100.carbs.toDouble()).put("f", per100.fat.toDouble())
        .put("u", JSONArray(portions.map { JSONArray(listOf(it.unit, it.grams.toDouble())) }))
        .put("r", recipe).put("o", oil.toDouble())

    companion object {
        const val BOOK = "INDB"
        const val HOME = "HOME"
        const val POT = "POT"
        const val PACKET = "PACKET"
    }
}

fun foodFromJson(o: JSONObject): Food {
    fun number(key: String) = o.optDouble(key, 0.0).toFloat()
    val units = o.optJSONArray("u") ?: JSONArray()
    return Food(
        o.getString("n"), o.optString("a"), o.getString("g"), o.getString("s"),
        Nutrition(number("k"), number("p"), number("c"), number("f")),
        List(units.length()) { units.getJSONArray(it).run { Portion(getString(0), getDouble(1).toFloat()) } },
        o.optString("r"), number("o"), o.optInt("m") == 1,
    )
}

/** Marathi and Hindi words are typed in many ways: bhaaji/bhaji, wada/vada, thecha/techa. */
fun plainSpelling(text: String): String {
    val s = text.lowercase().replace("aa", "a").replace("ee", "i").replace("oo", "u")
        .replace("ck", "k").replace("w", "v").replace("z", "j").replace("th", "t").replace("dh", "d").replace("bh", "b").replace("ph", "f")
    val out = StringBuilder()
    for (c in s) when {
        !c.isLetterOrDigit() -> if (out.isNotEmpty() && out.last() != ' ') out.append(' ')
        out.isEmpty() || out.last() != c -> out.append(c)
    }
    return out.toString().trim()
}

object Foods {
    @Volatile private var cache: List<Food>? = null

    /** Reads the lists once. Call it away from the main thread. */
    @Synchronized
    fun all(context: Context): List<Food> = cache ?: listOf("foods.json", "dishes.json").flatMap { file ->
        // dishes.json is not in git, so a fresh copy of the project may be without it.
        val text = runCatching { context.assets.open(file).bufferedReader().use { it.readText() } }.getOrNull()
        if (text == null) emptyList() else JSONArray(text).let { a -> List(a.length()) { foodFromJson(a.getJSONObject(it)) } }
    }.also { cache = it }

    fun search(foods: List<Food>, query: String): List<Food> {
        val words = plainSpelling(query).split(' ').filter { it.isNotEmpty() }
        return foods.mapNotNull { f -> f.rank(words)?.let { it to f } }.sortedBy { it.first }.map { it.second }
    }
}

val slots = listOf("Breakfast", "Lunch", "Snack", "Dinner")

fun slotNow(): String = when (LocalTime.now().hour) {
    in 4..10 -> "Breakfast"
    in 11..15 -> "Lunch"
    in 16..18 -> "Snack"
    else -> "Dinner"
}

/** Grams of flour in one roti. It grows with the area, so with the size squared. */
fun rotiFlour(inches: Float, thickness: Float, mediumSeven: Int) = mediumSeven * (inches / 7) * (inches / 7) * thickness

fun emoji(group: String) = when (group) {
    "Bread" -> "🍞"
    "Rice" -> "🍚"
    "Dal & usal" -> "🍲"
    "Sabji" -> "🥘"
    "Chicken & meat" -> "🍗"
    "Fish" -> "🐟"
    "Egg" -> "🥚"
    "Snack" -> "🍟"
    "Sweet" -> "🍮"
    "Drink" -> "☕"
    "Milk" -> "🥛"
    "Fruit" -> "🍎"
    "Nuts & oil" -> "🥜"
    "Vegetable" -> "🥕"
    "Chutney" -> "🌶️"
    "Protein" -> "💪"
    "Raw" -> "🌾"
    "Mine" -> "⭐"
    else -> "📖"
}

fun sourceNote(food: Food) = when (food.source) {
    Food.HOME -> "Worked out from a usual home recipe with the Indian Food Composition Tables 2017. Your home may differ."
    Food.BOOK -> "One textbook recipe from the Indian Nutrient Databank. A rough guide."
    Food.POT -> "Your own recipe."
    Food.PACKET -> "Typed in by you."
    "LABEL" -> "A usual packet value. Brands differ, so check yours."
    "USDA" -> "US food tables (USDA)."
    "UK" -> "UK food tables."
    else -> "Indian Food Composition Tables 2017."
}

/** 2 not 2.0, and always with a point, whatever the phone language. */
fun show(x: Float): String {
    val tenths = (x * 10).roundToInt()
    return if (tenths % 10 == 0) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}"
}

fun amount(count: Float, unit: String) = if (unit == "gram") "${show(count)} g" else "${show(count)} $unit"

fun meal(name: String, detail: String, n: Nutrition) =
    Meal(0, "", name, n.kcal.roundToInt(), n.protein.roundToInt(), n.carbs.roundToInt(), n.fat.roundToInt(), "", detail)

fun logMeals(meals: List<Meal>, date: String, slot: String) = Store.update { d ->
    // Ids are the time, but several meals can be added within one millisecond.
    val first = maxOf(System.currentTimeMillis(), (d.meals.maxOfOrNull { it.id } ?: 0) + 1)
    d.copy(meals = d.meals + meals.mapIndexed { i, m -> m.copy(id = first + i, date = date, slot = slot) })
}
