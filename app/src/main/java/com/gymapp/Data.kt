package com.gymapp

import android.content.Context
import android.util.AtomicFile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.util.concurrent.Executors

/** kg is everything together. left, right and bar say how it was loaded (see Load); at is the time it was logged. */
data class SetLog(
    val date: String, val exercise: String, val kg: Float, val reps: Int,
    val left: List<Float> = emptyList(), val right: List<Float> = emptyList(), val bar: Float = 0f, val at: Long = 0,
)
/** slot is Breakfast, Lunch, Snack or Dinner; empty for meals logged before slots existed. detail says how much. */
data class Meal(
    val id: Long, val date: String, val name: String, val kcal: Int, val protein: Int,
    val carbs: Int = 0, val fat: Int = 0, val slot: String = "", val detail: String = "",
)
/** Food you often eat together, added again with one tap. */
data class Usual(val name: String, val meals: List<Meal>)
/** seconds is running time without pauses; total includes them. */
data class Run(
    val date: String, val meters: Float, val seconds: Long,
    val start: Long = 0, val total: Long = seconds, val route: String = "", val note: String = "",
)
data class Goals(val kcal: Int = 2200, val protein: Int = 120, val water: Int = 8, val weekKm: Int = 20)

data class Profile(val name: String = "", val heightCm: String = "", val weightKg: String = "", val goal: String = "")

data class AppData(
    val habits: List<String> = listOf("Sleep 7+ hours", "Stretch 10 minutes", "No junk food"),
    val done: Map<String, Set<String>> = emptyMap(),
    val water: Map<String, Int> = emptyMap(),
    val sets: List<SetLog> = emptyList(),
    val meals: List<Meal> = emptyList(),
    val runs: List<Run> = emptyList(),
    val goals: Goals = Goals(),
    val music: String = "https://music.youtube.com",
    val profile: Profile = Profile(),
    /** Date to the names of what was trained that day. */
    val workouts: Map<String, Set<String>> = emptyMap(),
    /** Workouts you added with the + button. */
    val myWorkouts: List<String> = emptyList(),
    /** Dates with a morning run ticked by hand. */
    val ran: Set<String> = emptySet(),
    /** Run tracking ignores GPS readings that are less accurate than this many metres. */
    val gpsLimit: Int = 30,
    /** Your own recipes and packet foods. */
    val myFoods: List<Food> = emptyList(),
    val usuals: List<Usual> = emptyList(),
    /** Grams of food in your katori, and of flour in your medium 7-inch roti. */
    val katori: Int = 150,
    val rotiFlour: Int = 30,
    /** Workout plans you arranged yourself, by muscles ("Chest+Triceps"). */
    val plans: Map<String, List<PlanItem>> = emptyMap(),
    /** Seconds of rest between sets. */
    val rest: Int = 90,
    /** When the last workout was started, in milliseconds. */
    val started: Long = 0,
)

fun today(): String = LocalDate.now().toString()

/** All app data lives in one JSON file on the phone. Writes happen off the main thread. */
object Store {
    var data by mutableStateOf(AppData())
        private set
    private var file: AtomicFile? = null
    private val io = Executors.newSingleThreadExecutor()
    var loadFailed = false
        private set
    var onChanged: () -> Unit = {}

    fun init(context: Context) {
        if (file != null) return
        val f = AtomicFile(File(context.filesDir, "data.json"))
        file = f
        if (f.baseFile.exists()) {
            runCatching { data = fromJson(JSONObject(String(f.readFully()))) }
                // Keep a copy of an unreadable file so the next save does not destroy it.
                .onFailure {
                    loadFailed = true
                    f.baseFile.copyTo(File(context.filesDir, "data.bad.json"), overwrite = true)
                }
        }
    }

    fun update(change: (AppData) -> AppData) {
        data = change(data)
        save()
        onChanged()
    }

    fun export(): String = toJson(data).toString()

    /** Replaces everything with a backup. Returns false and changes nothing if it cannot be read. */
    fun import(text: String): Boolean {
        val restored = runCatching { fromJson(JSONObject(text)) }.getOrNull() ?: return false
        file?.baseFile?.takeIf { it.exists() }?.let { it.copyTo(File(it.parentFile, "data.before-restore.json"), overwrite = true) }
        update { restored }
        return true
    }

    fun isEmpty() = data.run {
        profile == Profile() && sets.isEmpty() && meals.isEmpty() && runs.isEmpty() && myFoods.isEmpty() && usuals.isEmpty() &&
            workouts.isEmpty() && myWorkouts.isEmpty() && ran.isEmpty() && plans.isEmpty() && done.values.all { it.isEmpty() } && water.values.all { it == 0 }
    }

    private fun save() {
        val snapshot = data
        val f = file ?: return
        io.execute {
            val out = f.startWrite()
            try {
                out.write(toJson(snapshot).toString().toByteArray())
                f.finishWrite(out)
            } catch (e: Exception) {
                f.failWrite(out)
            }
        }
    }

    private fun <T> list(items: List<T>, map: (T) -> JSONObject) = JSONArray(items.map(map))

    private fun <T> JSONObject.items(key: String, map: (JSONObject) -> T): List<T> {
        val a = optJSONArray(key) ?: return emptyList()
        return List(a.length()) { map(a.getJSONObject(it)) }
    }

    private fun JSONArray.strings() = List(length()) { getString(it) }

    private fun JSONArray?.kilos() = if (this == null) emptyList() else List(length()) { getDouble(it).toFloat() }

    private fun setToJson(s: SetLog) = JSONObject().put("d", s.date).put("e", s.exercise).put("kg", s.kg.toDouble()).put("r", s.reps).also {
        if (s.left.isNotEmpty()) it.put("l", JSONArray(s.left.map(Float::toDouble)))
        if (s.right.isNotEmpty()) it.put("rt", JSONArray(s.right.map(Float::toDouble)))
        if (s.bar > 0) it.put("b", s.bar.toDouble())
        if (s.at > 0) it.put("at", s.at)
    }

    private fun setFromJson(o: JSONObject) = SetLog(
        o.getString("d"), o.getString("e"), o.getDouble("kg").toFloat(), o.getInt("r"),
        o.optJSONArray("l").kilos(), o.optJSONArray("rt").kilos(), o.optDouble("b", 0.0).toFloat(), o.optLong("at"),
    )

    private fun mealToJson(m: Meal) = JSONObject().put("id", m.id).put("d", m.date).put("n", m.name).put("k", m.kcal)
        .put("p", m.protein).put("c", m.carbs).put("f", m.fat).put("s", m.slot).put("t", m.detail)

    private fun mealFromJson(o: JSONObject) = Meal(
        o.getLong("id"), o.getString("d"), o.getString("n"), o.getInt("k"), o.getInt("p"),
        o.optInt("c"), o.optInt("f"), o.optString("s"), o.optString("t"),
    )

    private fun toJson(d: AppData) = JSONObject()
        .put("habits", JSONArray(d.habits))
        .put("done", JSONObject().also { o -> d.done.forEach { (k, v) -> o.put(k, JSONArray(v.toList())) } })
        .put("water", JSONObject().also { o -> d.water.forEach { (k, v) -> o.put(k, v) } })
        .put("sets", list(d.sets, ::setToJson))
        .put("plans", JSONObject().also { o ->
            d.plans.forEach { (k, v) -> o.put(k, list(v) { JSONObject().put("e", it.exercise).put("s", it.sets).put("r", it.reps) }) }
        })
        .put("rest", d.rest)
        .put("started", d.started)
        .put("meals", list(d.meals, ::mealToJson))
        .put("myFoods", list(d.myFoods) { it.toJson() })
        .put("usuals", list(d.usuals) { JSONObject().put("n", it.name).put("m", list(it.meals, ::mealToJson)) })
        .put("katori", d.katori)
        .put("rotiFlour", d.rotiFlour)
        .put("runs", list(d.runs) { JSONObject().put("d", it.date).put("m", it.meters.toDouble()).put("s", it.seconds).put("at", it.start).put("t", it.total).put("r", it.route).put("n", it.note) })
        .put("goals", JSONObject().put("k", d.goals.kcal).put("p", d.goals.protein).put("w", d.goals.water).put("km", d.goals.weekKm))
        .put("music", d.music)
        .put("gps", d.gpsLimit)
        .put("ran", JSONArray(d.ran.toList()))
        .put("workouts", JSONObject().also { o -> d.workouts.forEach { (k, v) -> o.put(k, JSONArray(v.toList())) } })
        .put("myWorkouts", JSONArray(d.myWorkouts))
        .put("profile", JSONObject().put("n", d.profile.name).put("h", d.profile.heightCm).put("w", d.profile.weightKg).put("g", d.profile.goal))

    /** Earlier versions saved a position in this fixed list. Keeps those days (also in old backups). */
    private val oldRotation = listOf(
        "Chest,Triceps", "Back,Biceps", "Shoulder", "Leg", "Rest", "Biceps,Triceps", "Chest,Back", "Shoulder",
        "Chest or Shoulder", "Back or Shoulder", "Chest", "Back", "Biceps", "Triceps,Shoulder", "Triceps", "Running",
    )

    private fun oldWorkouts(o: JSONObject): Map<String, Set<String>> {
        val split = o.optJSONObject("split") ?: return emptyMap()
        return split.keys().asSequence().mapNotNull { date ->
            oldRotation.getOrNull(split.getInt(date))?.let { date to it.split(",").toSet() }
        }.toMap()
    }

    private fun fromJson(o: JSONObject): AppData {
        val done = o.getJSONObject("done")
        val water = o.getJSONObject("water")
        val g = o.getJSONObject("goals")
        return AppData(
            habits = o.getJSONArray("habits").strings(),
            done = done.keys().asSequence().associateWith { done.getJSONArray(it).strings().toSet() },
            water = water.keys().asSequence().associateWith { water.getInt(it) },
            sets = o.items("sets", ::setFromJson),
            plans = o.optJSONObject("plans")?.let { p ->
                p.keys().asSequence().associateWith { key -> p.items(key) { PlanItem(it.getString("e"), it.getInt("s"), it.getInt("r")) } }
            }.orEmpty(),
            rest = o.optInt("rest", 90),
            started = o.optLong("started"),
            meals = o.items("meals", ::mealFromJson),
            myFoods = o.items("myFoods", ::foodFromJson),
            usuals = o.items("usuals") { u -> Usual(u.getString("n"), u.items("m", ::mealFromJson)) },
            katori = o.optInt("katori", 150),
            rotiFlour = o.optInt("rotiFlour", 30),
            runs = o.items("runs") { Run(
                it.getString("d"), it.getDouble("m").toFloat(), it.getLong("s"),
                it.optLong("at"), it.optLong("t", it.getLong("s")), it.optString("r"), it.optString("n"),
            ) },
            goals = Goals(g.getInt("k"), g.getInt("p"), g.getInt("w"), g.getInt("km")),
            music = o.getString("music"),
            gpsLimit = o.optInt("gps", 30),
            ran = o.optJSONArray("ran")?.strings()?.toSet().orEmpty(),
            workouts = o.optJSONObject("workouts")?.let { w -> w.keys().asSequence().associateWith { w.getJSONArray(it).strings().toSet() } }
                ?: oldWorkouts(o),
            myWorkouts = o.optJSONArray("myWorkouts")?.strings().orEmpty(),
            // Data saved by the first version has no profile.
            profile = o.optJSONObject("profile")?.let { Profile(it.optString("n"), it.optString("h"), it.optString("w"), it.optString("g")) } ?: Profile(),
        )
    }
}
