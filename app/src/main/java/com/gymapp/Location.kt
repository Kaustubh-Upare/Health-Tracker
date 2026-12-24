package com.gymapp

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.google.android.gms.common.api.ResolvableApiException
import com.google.android.gms.location.*

/** Google's location service: mixes GPS, Wi-Fi, mobile towers and sensors. GPS still works offline. */
fun locationRequest(): LocationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000L)
    .setMinUpdateIntervalMillis(1000L)
    .setWaitForAccurateLocation(true)
    .build()

/** Shows Android's own "turn on location" popup. */
fun turnOnLocation(activity: Activity) {
    val settings = LocationSettingsRequest.Builder().addLocationRequest(locationRequest()).build()
    LocationServices.getSettingsClient(activity).checkLocationSettings(settings).addOnFailureListener { e ->
        if (e is ResolvableApiException) e.startResolutionForResult(activity, 1)
        else activity.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
    }
}

data class Position(val location: Location?, val off: Boolean)

/** Follows the phone's position while the screen is visible, so it keeps getting more accurate. */
@SuppressLint("MissingPermission")
@Composable
fun livePosition(wanted: Boolean): Position {
    val context = LocalContext.current
    var here by remember { mutableStateOf<Location?>(null) }
    var off by remember { mutableStateOf(false) }
    DisposableEffect(wanted) {
        val activity = context as? ComponentActivity
        val client = LocationServices.getFusedLocationProviderClient(context)
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) { result.lastLocation?.let { here = it } }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                off = !context.getSystemService(LocationManager::class.java).isProviderEnabled(LocationManager.GPS_PROVIDER)
                client.requestLocationUpdates(locationRequest(), callback, Looper.getMainLooper())
            }
            if (event == Lifecycle.Event.ON_PAUSE) client.removeLocationUpdates(callback)
        }
        if (wanted) activity?.lifecycle?.addObserver(observer)
        onDispose {
            activity?.lifecycle?.removeObserver(observer)
            client.removeLocationUpdates(callback)
        }
    }
    return Position(here, off)
}
