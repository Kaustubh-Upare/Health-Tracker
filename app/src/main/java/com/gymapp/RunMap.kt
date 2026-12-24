package com.gymapp

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.view.MotionEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.TilesOverlay
import java.io.File

@SuppressLint("MissingPermission")
private fun lastKnown(context: Context): GeoPoint? {
    if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
    val manager = context.getSystemService(LocationManager::class.java)
    return manager.getProviders(true).mapNotNull { manager.getLastKnownLocation(it) }
        .maxByOrNull { it.time }?.let { GeoPoint(it.latitude, it.longitude) }
}

/** One position for the map before a run starts. Stops listening after the first answer. */
@SuppressLint("MissingPermission")
@Composable
private fun currentPosition(wanted: Boolean): GeoPoint? {
    val context = LocalContext.current
    var here by remember { mutableStateOf<GeoPoint?>(null) }
    DisposableEffect(wanted) {
        val manager = context.getSystemService(LocationManager::class.java)
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                here = GeoPoint(location.latitude, location.longitude)
                manager.removeUpdates(this)
            }
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
            @Deprecated("Required on Android 10 and older")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        }
        if (wanted) {
            here = lastKnown(context)
            listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
                .filter { it in manager.allProviders }
                .forEach { manager.requestLocationUpdates(it, 0L, 0f, listener) }
        }
        onDispose { manager.removeUpdates(listener) }
    }
    return here
}

private fun MapView.dot(at: GeoPoint, fill: Int, label: String) = Marker(this).apply {
    position = at
    title = label
    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
    val size = (18 * resources.displayMetrics.density).toInt()
    icon = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(fill)
        setStroke(size / 6, android.graphics.Color.WHITE)
        setSize(size, size)
    }
}

/**
 * OpenStreetMap with the route on it: free, no API key. Map pictures need internet, the route does not.
 * live follows the runner until the map is dragged; otherwise the whole route is fitted on screen.
 */
@SuppressLint("ClickableViewAccessibility")
@Composable
fun RunMap(points: List<Point>, live: Boolean, modifier: Modifier = Modifier, allowed: Boolean = true) {
    val here = currentPosition(live && allowed && points.isEmpty())
    var follow by remember { mutableStateOf(true) }
    var map by remember { mutableStateOf<MapView?>(null) }
    DisposableEffect(Unit) {
        onDispose { map?.onPause(); map?.onDetach() }
    }
    Box(modifier.clip(RoundedCornerShape(28.dp)).clipToBounds()) {
        AndroidView(
            modifier = Modifier.fillMaxSize().clipToBounds(),
            factory = { context ->
                Configuration.getInstance().apply {
                    userAgentValue = context.packageName
                    osmdroidBasePath = File(context.cacheDir, "osmdroid")
                    osmdroidTileCache = File(context.cacheDir, "osmdroid/tiles")
                }
                MapView(context).apply {
                    setTileSource(TileSourceFactory.MAPNIK)
                    setMultiTouchControls(true)
                    zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
                    overlayManager.tilesOverlay.setColorFilter(TilesOverlay.INVERT_COLORS)
                    controller.setZoom(17.5)
                    lastKnown(context)?.let { controller.setCenter(it) }
                    // Keep the scrolling page from stealing drags and pinches.
                    setOnTouchListener { view, event ->
                        view.parent.requestDisallowInterceptTouchEvent(true)
                        if (event.actionMasked == MotionEvent.ACTION_MOVE) follow = false
                        false
                    }
                    onResume()
                    map = this
                }
            },
            update = { view ->
                view.overlays.clear()
                val segments = mutableListOf<MutableList<GeoPoint>>()
                points.forEach {
                    if (it.newSegment || segments.isEmpty()) segments.add(mutableListOf())
                    segments.last().add(GeoPoint(it.lat, it.lon))
                }
                segments.forEach { segment ->
                    view.overlays.add(Polyline(view).apply {
                        setPoints(segment)
                        outlinePaint.color = Violet.toArgb()
                        outlinePaint.strokeWidth = 6 * view.resources.displayMetrics.density
                        outlinePaint.strokeCap = android.graphics.Paint.Cap.ROUND
                    })
                }
                if (points.isNotEmpty()) {
                    val all = segments.flatten()
                    view.overlays.add(view.dot(all.first(), Lime.toArgb(), "Start"))
                    view.overlays.add(view.dot(all.last(), Violet.toArgb(), if (live) "You" else "Finish"))
                    if (live && follow) view.controller.animateTo(all.last())
                    if (!live) view.post {
                        if (all.size > 1) view.zoomToBoundingBox(BoundingBox.fromGeoPoints(all).increaseByScale(1.4f), false)
                        else view.controller.setCenter(all.first())
                    }
                }
                if (points.isEmpty() && here != null) {
                    view.overlays.add(view.dot(here, Violet.toArgb(), "You"))
                    if (follow) { view.controller.setZoom(17.5); view.controller.setCenter(here) }
                }
                view.invalidate()
            },
        )
        // Without a position the map would show an empty patch of ocean.
        if (live && points.isEmpty() && here == null) Box(Modifier.fillMaxSize().background(Card), Alignment.Center) {
            Text(if (allowed) "Finding you… keep location on" else "Allow location to see the map", color = Muted)
        }
        if (live && !follow) Text(
            "◎ Recenter",
            Modifier.align(Alignment.TopEnd).padding(12.dp).bounceClick { follow = true }
                .clip(RoundedCornerShape(50)).background(Card).padding(horizontal = 12.dp, vertical = 8.dp),
            color = Lime, fontSize = 12.sp,
        )
        Text(
            "© OpenStreetMap contributors",
            Modifier.align(Alignment.BottomStart).background(Bg.copy(alpha = 0.7f)).padding(horizontal = 8.dp, vertical = 2.dp),
            color = Muted, fontSize = 9.sp,
        )
    }
}
