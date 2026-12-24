package com.gymapp

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.IBinder
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

data class Point(val lat: Double, val lon: Double, val newSegment: Boolean)

/** Live state of the current run, shared by the service and the screen. */
object Tracker {
    var active by mutableStateOf(false)
        private set
    var paused by mutableStateOf(false)
        private set
    var meters by mutableFloatStateOf(0f)
    var accuracy by mutableStateOf<Float?>(null)
    val route = mutableStateListOf<Point>()
    var last: Location? = null
    private var banked = 0L
    private var since = 0L

    fun millis() = banked + if (active && !paused) SystemClock.elapsedRealtime() - since else 0L

    fun start() {
        meters = 0f; accuracy = null; route.clear(); last = null; banked = 0L
        since = SystemClock.elapsedRealtime(); paused = false; active = true
    }

    fun togglePause() {
        if (paused) since = SystemClock.elapsedRealtime() else banked = millis()
        paused = !paused
        last = null // do not count distance moved while paused
    }

    fun finish() {
        val seconds = millis() / 1000
        if (meters >= 50f) Store.update { it.copy(runs = it.runs + Run(today(), meters, seconds)) }
        active = false
    }
}

/** Foreground service so GPS keeps recording with the screen off. */
class RunService : Service(), LocationListener {
    private val locations by lazy { getSystemService(LocationManager::class.java) }

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("MissingPermission") // the screen asks for permission before starting this
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("run", "Run tracking", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        startForeground(
            1,
            Notification.Builder(this, "run").setSmallIcon(R.drawable.ic_app)
                .setContentTitle("Recording your run").setContentIntent(open).setOngoing(true).build(),
        )
        locations.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this)
        return START_NOT_STICKY
    }

    override fun onLocationChanged(location: Location) {
        Tracker.accuracy = location.accuracy
        if (Tracker.paused || location.accuracy > 25f) return
        val previous = Tracker.last
        if (previous != null) {
            val step = previous.distanceTo(location)
            if (step < 4f) return // GPS jitter while standing still
            Tracker.meters += step
        }
        Tracker.route.add(Point(location.latitude, location.longitude, previous == null))
        Tracker.last = location
    }

    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}

    @Deprecated("Required on Android 10 and older")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

    override fun onDestroy() {
        locations.removeUpdates(this)
        super.onDestroy()
    }
}
