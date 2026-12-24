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

data class SetLog(val date: String, val exercise: String, val kg: Float, val reps: Int)
data class Meal(val id: Long, val date: String, val name: String, val kcal: Int, val protein: Int)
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
    /** Date to position in splitDays. */
    val split: Map<String, Int> = emptyMap(),
    /** Dates with a morning run ticked by hand. */
    val ran: Set<String> = emptySet(),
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
        profile == Profile() && sets.isEmpty() && meals.isEmpty() && runs.isEmpty() &&
            split.isEmpty() && ran.isEmpty() && done.values.all { it.isEmpty() } && water.values.all { it == 0 }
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

    private fun toJson(d: AppData) = JSONObject()
        .put("habits", JSONArray(d.habits))
        .put("done", JSONObject().also { o -> d.done.forEach { (k, v) -> o.put(k, JSONArray(v.toList())) } })
        .put("water", JSONObject().also { o -> d.water.forEach { (k, v) -> o.put(k, v) } })
        .put("sets", list(d.sets) { JSONObject().put("d", it.date).put("e", it.exercise).put("kg", it.kg.toDouble()).put("r", it.reps) })
        .put("meals", list(d.meals) { JSONObject().put("id", it.id).put("d", it.date).put("n", it.name).put("k", it.kcal).put("p", it.protein) })
        .put("runs", list(d.runs) { JSONObject().put("d", it.date).put("m", it.meters.toDouble()).put("s", it.seconds).put("at", it.start).put("t", it.total).put("r", it.route).put("n", it.note) })
        .put("goals", JSONObject().put("k", d.goals.kcal).put("p", d.goals.protein).put("w", d.goals.water).put("km", d.goals.weekKm))
        .put("music", d.music)
        .put("ran", JSONArray(d.ran.toList()))
        .put("split", JSONObject().also { o -> d.split.forEach { (k, v) -> o.put(k, v) } })
        .put("profile", JSONObject().put("n", d.profile.name).put("h", d.profile.heightCm).put("w", d.profile.weightKg).put("g", d.profile.goal))

    private fun fromJson(o: JSONObject): AppData {
        val done = o.getJSONObject("done")
        val water = o.getJSONObject("water")
        val g = o.getJSONObject("goals")
        return AppData(
            habits = o.getJSONArray("habits").strings(),
            done = done.keys().asSequence().associateWith { done.getJSONArray(it).strings().toSet() },
            water = water.keys().asSequence().associateWith { water.getInt(it) },
            sets = o.items("sets") { SetLog(it.getString("d"), it.getString("e"), it.getDouble("kg").toFloat(), it.getInt("r")) },
            meals = o.items("meals") { Meal(it.getLong("id"), it.getString("d"), it.getString("n"), it.getInt("k"), it.getInt("p")) },
            runs = o.items("runs") { Run(
                it.getString("d"), it.getDouble("m").toFloat(), it.getLong("s"),
                it.optLong("at"), it.optLong("t", it.getLong("s")), it.optString("r"), it.optString("n"),
            ) },
            goals = Goals(g.getInt("k"), g.getInt("p"), g.getInt("w"), g.getInt("km")),
            music = o.getString("music"),
            ran = o.optJSONArray("ran")?.strings()?.toSet().orEmpty(),
            split = o.optJSONObject("split")?.let { s -> s.keys().asSequence().associateWith { s.getInt(it) } }.orEmpty(),
            // Data saved by the first version has no profile.
            profile = o.optJSONObject("profile")?.let { Profile(it.optString("n"), it.optString("h"), it.optString("w"), it.optString("g")) } ?: Profile(),
        )
    }
}
