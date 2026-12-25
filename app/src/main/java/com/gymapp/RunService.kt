package com.gymapp

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.location.Location
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices

private const val GOOD_ACCURACY = 30f // metres; up to this, short steps can be trusted
private const val MAX_SPEED = 12f // m/s; faster than this is a GPS jump, not running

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
    private var startedAt = 0L // wall clock, for display
    private var startedElapsed = 0L
    private var day = ""

    fun millis() = banked + if (active && !paused) SystemClock.elapsedRealtime() - since else 0L

    private fun totalMillis() = if (active) SystemClock.elapsedRealtime() - startedElapsed else 0L
    fun pausedMillis() = if (active) totalMillis() - millis() else 0L

    fun start() {
        startedAt = System.currentTimeMillis(); startedElapsed = SystemClock.elapsedRealtime(); day = today()
        meters = 0f; accuracy = null; route.clear(); last = null; banked = 0L
        since = SystemClock.elapsedRealtime(); paused = false; active = true
    }

    fun togglePause() {
        if (paused) since = SystemClock.elapsedRealtime() else banked = millis()
        paused = !paused
        last = null // do not count distance moved while paused
    }

    /** Saves and returns the run, or null if nothing worth saving happened. */
    fun finish(): Run? {
        val run = Run(day, meters, millis() / 1000, startedAt, totalMillis() / 1000, Route.encode(route))
        active = false
        if (run.meters < 10f && run.seconds < 60) return null
        Store.update { it.copy(runs = it.runs + run) }
        return run
    }
}

/** Foreground service so GPS keeps recording with the screen off. */
class RunService : Service() {
    private val client by lazy { LocationServices.getFusedLocationProviderClient(this) }
    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) = result.locations.forEach(::record)
    }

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
        client.removeLocationUpdates(callback) // never register twice
        client.requestLocationUpdates(locationRequest(), callback, Looper.getMainLooper())
        return START_NOT_STICKY
    }

    /**
     * Distance is the sum of small steps along the path, so laps and circles count in full
     * even when you end where you started.
     */
    private fun record(location: Location) {
        Tracker.accuracy = location.accuracy
        val limit = Store.data.gpsLimit.toFloat() // chosen on the Run screen
        if (Tracker.paused || location.accuracy > limit) return
        val previous = Tracker.last
        // Start from a good point, unless the user has chosen to accept weak GPS.
        if (previous == null && location.accuracy > if (limit > GOOD_ACCURACY) limit else minOf(limit, 20f)) return
        if (previous != null) {
            val step = previous.distanceTo(location)
            val elapsed = (location.elapsedRealtimeNanos - previous.elapsedRealtimeNanos) / 1e9f
            if (elapsed <= 0f || step / elapsed > MAX_SPEED) return
            // While moving with good GPS, take short steps to follow curves.
            // Otherwise a step must be bigger than its own error, so drift is not counted.
            val moving = location.hasSpeed() && location.speed > 0.7f && location.accuracy <= GOOD_ACCURACY
            if (step < if (moving) 3f else maxOf(8f, location.accuracy)) return
            Tracker.meters += step
        }
        Tracker.route.add(Point(location.latitude, location.longitude, previous == null))
        Tracker.last = location
    }

    override fun onDestroy() {
        client.removeLocationUpdates(callback)
        super.onDestroy()
    }
}
