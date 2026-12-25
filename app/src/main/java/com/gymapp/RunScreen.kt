package com.gymapp

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private fun clock(seconds: Long) =
    if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60)
    else "%02d:%02d".format(seconds / 60, seconds % 60)

private fun pace(meters: Float, seconds: Long) =
    if (meters < 50f) "--:--" else clock((seconds * 1000 / meters).toLong())

private fun distance(meters: Float) =
    if (meters < 1000f) "${meters.toInt()} m" else "%.2f km".format(meters / 1000)

private fun time(millis: Long) =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("h:mm a"))

private fun start(context: Context) {
    if (!context.getSystemService(LocationManager::class.java).isProviderEnabled(LocationManager.GPS_PROVIDER)) {
        Toast.makeText(context, "Turn on location, then press START", Toast.LENGTH_SHORT).show()
        (context as? Activity)?.let(::turnOnLocation)
        return
    }
    Tracker.start()
    context.startForegroundService(Intent(context, RunService::class.java))
}

@Composable
fun RunScreen() {
    val context = LocalContext.current
    val view = LocalView.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted[Manifest.permission.ACCESS_FINE_LOCATION] == true) start(context)
        else Toast.makeText(context, "Precise location is needed to track a run", Toast.LENGTH_LONG).show()
    }
    fun hasLocation() = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    var allowed by remember { mutableStateOf(hasLocation()) }
    val askForMap = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { allowed = hasLocation() }
    LaunchedEffect(Unit) {
        if (!allowed) askForMap.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    var seconds by remember { mutableLongStateOf(Tracker.millis() / 1000) }
    var paused by remember { mutableLongStateOf(Tracker.pausedMillis() / 1000) }
    var confirmFinish by remember { mutableStateOf(false) }
    var opened by remember { mutableStateOf<Run?>(null) }
    LaunchedEffect(Tracker.active, Tracker.paused) {
        do {
            seconds = Tracker.millis() / 1000
            paused = Tracker.pausedMillis() / 1000
            delay(250)
        } while (Tracker.active)
    }
    DisposableEffect(Tracker.active) {
        view.keepScreenOn = Tracker.active
        onDispose { view.keepScreenOn = false }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val accuracy = Tracker.accuracy
        val limit = Store.data.gpsLimit
        Label(
            when {
                !Tracker.active -> "Run · ready"
                Tracker.paused -> "Run · paused"
                accuracy == null -> "Run · searching for GPS"
                accuracy > limit -> "Weak GPS ±${accuracy.toInt()} m · not counting"
                else -> "● Recording · GPS ±${accuracy.toInt()} m"
            }
        )
        RunMap(if (Tracker.active) Tracker.route.toList() else emptyList(), live = true, Modifier.fillMaxWidth().height(300.dp), allowed || Tracker.active)
        Column {
            Label("Distance")
            Text(distance(Tracker.meters), fontSize = 64.sp, fontWeight = FontWeight.Black, color = Lime)
        }
        Row(Modifier.fillMaxWidth()) {
            Stat("Time", clock(seconds), Modifier.weight(1f))
            Stat("Pace · /km", pace(Tracker.meters, seconds), Modifier.weight(1f))
        }
        if (paused > 0) Text("Paused for ${clock(paused)}", color = Muted)
        GpsLimit(limit)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            if (!Tracker.active) {
                PillButton("START", Modifier.weight(1f)) {
                    if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) start(context)
                    else ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }
            } else {
                PillButton(if (Tracker.paused) "Resume" else "Pause", Modifier.weight(1f)) { Tracker.togglePause() }
                PillButton("Stop", Modifier.weight(1f), filled = false) { confirmFinish = true }
            }
            PillButton("♫", filled = false) { openMusic(context) }
        }
        if (!Tracker.active) OfflineMapCard()
        Store.data.runs.takeLast(10).reversed().forEach { run ->
            Panel(Modifier.bounceClick { opened = run }) {
                Text(distance(run.meters), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("${run.date}  ·  ${clock(run.seconds)}  ·  ${pace(run.meters, run.seconds)} /km  ↗", color = Muted)
                if (run.note.isNotEmpty()) Text("“${run.note}”", fontSize = 13.sp)
            }
        }
    }

    if (confirmFinish) AlertDialog(
        onDismissRequest = { confirmFinish = false },
        title = { Text("Stop this run?") },
        confirmButton = {
            TextButton({
                confirmFinish = false
                val run = Tracker.finish()
                context.stopService(Intent(context, RunService::class.java))
                if (run == null) Toast.makeText(context, "Too short to save", Toast.LENGTH_SHORT).show()
                opened = run
            }) { Text("Stop and save") }
        },
        dismissButton = { TextButton({ confirmFinish = false }) { Text("Keep running") } },
    )

    opened?.let { RunSummary(it) { opened = null } }
}

@Composable
private fun GpsLimit(chosen: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Label("Ignore GPS worse than")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(10, 20, 30, 50, 100).forEach { metres ->
                Text(
                    "±$metres m",
                    Modifier.weight(1f).bounceClick { Store.update { it.copy(gpsLimit = metres) } }
                        .clip(RoundedCornerShape(50)).background(if (metres == chosen) Lime else CardHigh)
                        .padding(vertical = 10.dp),
                    color = if (metres == chosen) Bg else Color.White,
                    fontSize = 12.sp, textAlign = TextAlign.Center, maxLines = 1,
                )
            }
        }
        Text(
            when {
                chosen < 30 -> "Strict: more exact, but may record nothing if GPS is weak"
                chosen > 30 -> "Loose: records with weak GPS, but distance is less exact"
                else -> "Normal: best for most runs"
            },
            color = Muted, fontSize = 12.sp,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RunSummary(run: Run, close: () -> Unit) {
    var note by remember(run) { mutableStateOf(run.note) }
    var deleting by remember { mutableStateOf(false) }
    val points = remember(run) { Route.decode(run.route) }
    fun done() {
        if (note.trim() != run.note) Store.update { d -> d.copy(runs = d.runs.map { if (it == run) it.copy(note = note.trim()) else it }) }
        close()
    }
    ModalBottomSheet(
        onDismissRequest = { done() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Card,
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Label(LocalDate.parse(run.date).format(DateTimeFormatter.ofPattern("EEEE, d MMMM")))
            Title("${distance(run.meters)} 🎉")
            if (points.isNotEmpty()) RunMap(points, live = false, Modifier.fillMaxWidth().height(240.dp))
            Row {
                Stat("Running time", clock(run.seconds), Modifier.weight(1f))
                Stat("Pace · /km", pace(run.meters, run.seconds), Modifier.weight(1f))
            }
            // Runs saved by earlier versions have no start time.
            if (run.start > 0) {
                Row {
                    Stat("Total time", clock(run.total), Modifier.weight(1f))
                    Stat("Paused", clock((run.total - run.seconds).coerceAtLeast(0)), Modifier.weight(1f))
                }
                Text("Started ${time(run.start)}  ·  ended ${time(run.start + run.total * 1000)}", color = Muted)
            }
            if (run.seconds > 0) Text("Average speed %.1f km/h".format(run.meters / run.seconds * 3.6f))
            Store.data.profile.weightKg.toFloatOrNull()?.let {
                Text("About ${(it * run.meters / 1000).toInt()} kcal burned (estimate)", color = Muted)
            }
            OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("Note: how did it feel?") })
            PillButton("Done", Modifier.fillMaxWidth()) { done() }
            TextButton({ deleting = true }) { Text("Delete this run", color = Muted) }
        }
    }
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text("Delete this run?") },
        confirmButton = { TextButton({ Store.update { it.copy(runs = it.runs - run) }; close() }) { Text("Delete") } },
        dismissButton = { TextButton({ deleting = false }) { Text("Cancel") } },
    )
}
