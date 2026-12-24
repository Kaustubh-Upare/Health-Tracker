package com.gymapp

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.cos

private fun clock(seconds: Long) =
    if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60)
    else "%02d:%02d".format(seconds / 60, seconds % 60)

private fun pace(meters: Float, seconds: Long) =
    if (meters < 50f) "--:--" else clock((seconds * 1000 / meters).toLong())

private fun start(context: Context) {
    if (!context.getSystemService(LocationManager::class.java).isProviderEnabled(LocationManager.GPS_PROVIDER)) {
        Toast.makeText(context, "Turn on location first", Toast.LENGTH_SHORT).show()
        context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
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
    var seconds by remember { mutableLongStateOf(Tracker.millis() / 1000) }
    LaunchedEffect(Tracker.active, Tracker.paused) {
        do {
            seconds = Tracker.millis() / 1000
            delay(250)
        } while (Tracker.active && !Tracker.paused)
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
        Label(
            when {
                !Tracker.active -> "Run · ready"
                Tracker.paused -> "Run · paused"
                accuracy == null -> "Run · searching for GPS"
                else -> "● Recording · GPS ±${accuracy.toInt()} m"
            }
        )
        RouteView(Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(28.dp)).background(Card))
        Column {
            Label("Duration")
            Text(clock(seconds), fontSize = 72.sp, fontWeight = FontWeight.Black, color = Lime)
        }
        Row(Modifier.fillMaxWidth()) {
            Stat("Distance · km", "%.2f".format(Tracker.meters / 1000), Modifier.weight(1f))
            Stat("Pace · /km", pace(Tracker.meters, seconds), Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            if (!Tracker.active) {
                PillButton("START", Modifier.weight(1f)) {
                    if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) start(context)
                    else ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }
            } else {
                PillButton(if (Tracker.paused) "Resume" else "Pause", Modifier.weight(1f)) { Tracker.togglePause() }
                PillButton("Finish", Modifier.weight(1f), filled = false) {
                    if (Tracker.meters < 50f) Toast.makeText(context, "Under 50 m, not saved", Toast.LENGTH_SHORT).show()
                    Tracker.finish()
                    context.stopService(Intent(context, RunService::class.java))
                }
            }
            PillButton("♫", filled = false) { openMusic(context) }
        }
        Store.data.runs.takeLast(5).reversed().forEach {
            Panel {
                Text("%.2f km".format(it.meters / 1000), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("${it.date}  ·  ${clock(it.seconds)}  ·  ${pace(it.meters, it.seconds)} /km", color = Muted)
            }
        }
    }
}

/** Draws the shape of the route. There are no map tiles, so it needs no API key or internet. */
@Composable
private fun RouteView(modifier: Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        val route = Tracker.route
        if (route.size < 2) Text("Your route appears here", color = Muted)
        Canvas(Modifier.fillMaxSize().padding(24.dp)) {
            var x = 0f
            while (x < size.width) { drawLine(CardHigh, Offset(x, 0f), Offset(x, size.height)); x += 40.dp.toPx() }
            var y = 0f
            while (y < size.height) { drawLine(CardHigh, Offset(0f, y), Offset(size.width, y)); y += 40.dp.toPx() }
            if (route.size < 2) return@Canvas
            val k = cos(Math.toRadians(route[0].lat)) // shrink longitude to match latitude
            val xs = route.map { ((it.lon - route[0].lon) * k).toFloat() }
            val ys = route.map { (route[0].lat - it.lat).toFloat() }
            val w = xs.max() - xs.min()
            val h = ys.max() - ys.min()
            // 0.001 degrees is about 100 m: avoids zooming far into a very short route.
            val scale = minOf(size.width / maxOf(w, 0.001f), size.height / maxOf(h, 0.001f))
            fun at(i: Int) = Offset(
                (xs[i] - xs.min() - w / 2) * scale + size.width / 2,
                (ys[i] - ys.min() - h / 2) * scale + size.height / 2,
            )
            val path = Path()
            route.indices.forEach { i ->
                val p = at(i)
                if (route[i].newSegment) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            }
            drawPath(path, Accent, style = Stroke(6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawCircle(Lime, 8.dp.toPx(), at(route.lastIndex))
        }
    }
}
