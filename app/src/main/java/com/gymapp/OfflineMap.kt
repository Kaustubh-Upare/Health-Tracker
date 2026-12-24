package com.gymapp

import android.app.Application
import android.app.DownloadManager
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.mapsforge.map.reader.MapFile
import org.osmdroid.mapsforge.MapsForgeTileSource
import java.io.File

data class Region(val file: String, val name: String, val states: String, val mb: Int)

/** India zones from download.mapsforge.org (OpenStreetMap data). */
val regions = listOf(
    Region("western-zone.map", "Maharashtra", "All of Maharashtra, incl. Nagpur, Wardha, Yavatmal (+ Goa, Gujarat)", 213),
    Region("southern-zone.map", "South India", "Andhra, Karnataka, Kerala, Tamil Nadu, Telangana, Puducherry", 520),
    Region("northern-zone.map", "North India", "Delhi, Haryana, Himachal, J&K, Ladakh, Punjab, Rajasthan", 208),
    Region("central-zone.map", "Central India", "Chhattisgarh, Madhya Pradesh, Uttar Pradesh, Uttarakhand", 316),
    Region("eastern-zone.map", "East India", "Bihar, Jharkhand, Odisha, West Bengal", 212),
    Region("north-eastern-zone.map", "North-East India", "Assam, Arunachal, Manipur, Meghalaya, Mizoram, Nagaland, Sikkim, Tripura", 117),
)

private const val BASE = "https://download.mapsforge.org/maps/v5/asia/india/"

data class Download(val doneMb: Long, val totalMb: Long, val waiting: Boolean)

/** One downloaded region. Android's DownloadManager keeps downloading even if the app is closed. */
object OfflineMap {
    var file by mutableStateOf<File?>(null)
        private set
    var download by mutableStateOf<Download?>(null)
        private set
    var error by mutableStateOf("")
        private set
    private lateinit var app: Application
    private lateinit var prefs: SharedPreferences
    private var source: MapsForgeTileSource? = null
    private val manager get() = app.getSystemService(DownloadManager::class.java)
    private fun path(name: String) = File(app.getExternalFilesDir("maps"), name)

    fun init(application: Application) {
        if (::app.isInitialized) return
        app = application
        prefs = app.getSharedPreferences("maps", Context.MODE_PRIVATE)
        MapsForgeTileSource.createInstance(app)
        val name = prefs.getString("name", null)
        if (prefs.getLong("id", 0) != 0L) refresh()
        else if (name != null) file = path(name).takeIf { it.exists() }
    }

    val region get() = regions.firstOrNull { it.file == file?.name }
    var asked
        get() = prefs.getBoolean("asked", false)
        set(value) { prefs.edit().putBoolean("asked", value).apply() }

    fun tileSource(): MapsForgeTileSource? {
        val f = file ?: return null
        return source ?: runCatching { MapsForgeTileSource.createFromFiles(arrayOf(f)) }.getOrNull().also { source = it }
    }

    fun start(region: Region) {
        error = ""
        val free = app.getExternalFilesDir(null)?.usableSpace ?: 0
        if (free < (region.mb + 200) * 1_000_000L) {
            error = "Not enough space: free up at least ${region.mb + 200} MB."
            return
        }
        delete()
        path(region.file).delete()
        val request = DownloadManager.Request(Uri.parse(BASE + region.file))
            .setTitle("Offline map · ${region.name}")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(app, "maps", region.file)
        runCatching { manager.enqueue(request) }
            .onSuccess {
                prefs.edit().putLong("id", it).putString("name", region.file).apply()
                download = Download(0, region.mb.toLong(), true)
            }
            .onFailure { error = "Could not start the download: ${it.message}" }
    }

    /** Reads the download's progress; switches to the new map once it is complete and readable. */
    fun refresh() {
        val id = prefs.getLong("id", 0)
        val name = prefs.getString("name", null) ?: return
        if (id == 0L) return
        manager.query(DownloadManager.Query().setFilterById(id))?.use { c ->
            if (!c.moveToFirst()) return forget("") // cancelled from the notification
            fun long(column: String) = c.getLong(c.getColumnIndexOrThrow(column))
            when (val status = long(DownloadManager.COLUMN_STATUS).toInt()) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    val f = path(name)
                    if (runCatching { MapFile(f).close() }.isSuccess) {
                        prefs.edit().remove("id").apply()
                        download = null
                        source = null
                        file = f
                    } else forget("The downloaded file was broken. Please try again.")
                }
                DownloadManager.STATUS_FAILED ->
                    forget("Download failed (code ${long(DownloadManager.COLUMN_REASON)}). Please try again.")
                else -> {
                    val total = long(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                    download = Download(
                        long(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR) / 1_000_000,
                        if (total > 0) total / 1_000_000 else regions.first { it.file == name }.mb.toLong(),
                        status != DownloadManager.STATUS_RUNNING,
                    )
                }
            }
        }
    }

    private fun forget(message: String) {
        val id = prefs.getLong("id", 0)
        if (id != 0L) manager.remove(id) // also deletes the partial file
        prefs.edit().remove("id").remove("name").apply()
        download = null
        error = message
    }

    fun cancel() = forget("")

    fun delete() {
        file?.delete()
        file = null
        source = null
        forget("")
    }
}

@Composable
fun OfflineMapCard() {
    var choosing by remember { mutableStateOf(!OfflineMap.asked && OfflineMap.file == null && OfflineMap.download == null) }
    LaunchedEffect(Unit) {
        while (true) {
            OfflineMap.refresh()
            delay(700)
        }
    }
    val download = OfflineMap.download
    var exploring by remember { mutableStateOf(false) }
    if (exploring) ExploreMap { exploring = false }
    Panel {
        when {
            download != null -> {
                val part = if (download.totalMb > 0) download.doneMb.toFloat() / download.totalMb else 0f
                Label("Downloading offline map")
                Text("${(part * 100).toInt()}%", fontSize = 40.sp, fontWeight = FontWeight.Black, color = Lime)
                Bar(part)
                Text(
                    "${download.doneMb} of ${download.totalMb} MB" + if (download.waiting) " · waiting for network" else "",
                    color = Muted,
                )
                Text("You can leave this page. The download continues.", color = Muted, fontSize = 13.sp)
                TextButton({ OfflineMap.cancel() }) { Text("Cancel") }
            }
            OfflineMap.file != null -> {
                Label("Offline map ready ✓")
                Text(OfflineMap.region?.name ?: "Downloaded region")
                PillButton("View full map", Modifier.fillMaxWidth()) { exploring = true }
                Row {
                    TextButton({ choosing = true }) { Text("Change region") }
                    TextButton({ OfflineMap.delete() }) { Text("Delete") }
                }
            }
            else -> {
                Label("Offline map")
                Text("Download once, then the map works without internet.")
                PillButton("Download map", Modifier.fillMaxWidth()) { choosing = true }
            }
        }
        if (OfflineMap.error.isNotEmpty()) Text(OfflineMap.error, color = Lime)
    }

    if (choosing) {
        fun close() { OfflineMap.asked = true; choosing = false }
        AlertDialog(
            onDismissRequest = { close() },
            title = { Text("Download offline map") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Choose where you run. Wi-Fi is recommended.", color = Muted)
                    LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(regions) { region ->
                            Column(
                                Modifier.fillMaxWidth().bounceClick { OfflineMap.start(region); close() }
                                    .clip(RoundedCornerShape(16.dp)).background(Card).padding(14.dp),
                            ) {
                                Text("${region.name}  ·  ${region.mb} MB", fontWeight = FontWeight.Bold)
                                Text(region.states, color = Muted, fontSize = 12.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton({ close() }) { Text("Not now") } },
        )
    }
}
