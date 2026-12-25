package com.gymapp

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import android.widget.Toast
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.osmdroid.config.Configuration
import org.osmdroid.mapsforge.MapsForgeTileProvider
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.tileprovider.util.SimpleRegisterReceiver
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.TilesOverlay
import java.io.File

/** Esri satellite photos. Needs internet and a free API key in .env. */
private val satelliteTiles = object : OnlineTileSourceBase(
    "EsriImagery", 0, 18, 256, "",
    arrayOf("https://ibasemaps-api.arcgis.com/arcgis/rest/services/World_Imagery/MapServer/tile/"),
    "Powered by Esri",
) {
    override fun getTileURLString(pMapTileIndex: Long) =
        "$baseUrl${MapTileIndex.getZoom(pMapTileIndex)}/${MapTileIndex.getY(pMapTileIndex)}/" +
            "${MapTileIndex.getX(pMapTileIndex)}?token=${BuildConfig.ESRI_API_KEY}"
}

/** A dark map that uses the downloaded region when there is one, or satellite photos. */
fun newMapView(context: Context, satellite: Boolean = false): MapView {
    Configuration.getInstance().apply {
        userAgentValue = context.packageName
        osmdroidBasePath = File(context.cacheDir, "osmdroid")
        osmdroidTileCache = File(context.cacheDir, "osmdroid/tiles")
    }
    return MapView(context).apply {
        val source = if (satellite) null else OfflineMap.tileSource()
        if (source != null) tileProvider = MapsForgeTileProvider(SimpleRegisterReceiver(context), source, null)
        else setTileSource(if (satellite) satelliteTiles else TileSourceFactory.MAPNIK)
        isTilesScaledToDpi = true
        setMultiTouchControls(true)
        zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
        if (!satellite) overlayManager.tilesOverlay.setColorFilter(TilesOverlay.INVERT_COLORS)
        controller.setZoom(17.0)
    }
}

private val places = listOf(
    Triple("Nagpur", GeoPoint(21.146, 79.088), 12.0),
    Triple("Wardha", GeoPoint(20.745, 78.602), 12.0),
    Triple("Yavatmal", GeoPoint(20.389, 78.120), 12.0),
    Triple("All", GeoPoint(19.5, 76.8), 7.0),
)

/** Full screen map for looking around. Zoom in to see talukas and villages. */
@Composable
fun ExploreMap(close: () -> Unit) {
    var map by remember { mutableStateOf<MapView?>(null) }
    DisposableEffect(Unit) {
        onDispose { map?.onPause(); map?.onDetach() }
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Bg).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                places.forEach { (name, at, zoom) ->
                    Text(
                        name,
                        Modifier.bounceClick { map?.controller?.setZoom(zoom); map?.controller?.setCenter(at) }
                            .clip(RoundedCornerShape(50)).background(CardHigh).padding(horizontal = 14.dp, vertical = 10.dp),
                        fontSize = 13.sp,
                    )
                }
            }
            AndroidView(
                modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds(),
                factory = { context ->
                    newMapView(context).apply {
                        controller.setZoom(places[0].third)
                        controller.setCenter(places[0].second)
                        onResume()
                        map = this
                    }
                },
            )
            Text("© OpenStreetMap contributors", color = Muted, fontSize = 10.sp)
            PillButton("Close", Modifier.fillMaxWidth(), filled = false, onClick = close)
        }
    }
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
 * OpenStreetMap with the route on it. Uses the downloaded region if there is one, else online pictures.
 * live follows the runner until the map is dragged; otherwise the whole route is fitted on screen.
 */
@SuppressLint("ClickableViewAccessibility")
@Composable
fun RunMap(points: List<Point>, live: Boolean, modifier: Modifier = Modifier, allowed: Boolean = true) {
    val context = LocalContext.current
    var follow by remember { mutableStateOf(true) }
    val position = livePosition(live && allowed && points.isEmpty())
    val here = position.location?.let { GeoPoint(it.latitude, it.longitude) }
    val offline = OfflineMap.file
    var satellite by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf<MapView?>(null) }
    var camera by remember { mutableStateOf<Pair<GeoPoint, Double>?>(null) } // kept when switching views

    Box(modifier.clip(RoundedCornerShape(28.dp)).clipToBounds()) {
        key(offline?.path, satellite) { // a new map view when the pictures change
            var map by remember { mutableStateOf<MapView?>(null) }
            DisposableEffect(Unit) {
                onDispose { map?.onPause(); map?.onDetach() }
            }
            AndroidView(
                modifier = Modifier.fillMaxSize().clipToBounds(),
                factory = { context ->
                    newMapView(context, satellite).apply {
                        camera?.let { controller.setZoom(it.second); controller.setCenter(it.first) }
                        // Keep the scrolling page from stealing drags and pinches.
                        setOnTouchListener { view, event ->
                            view.parent.requestDisallowInterceptTouchEvent(true)
                            if (event.actionMasked == MotionEvent.ACTION_MOVE) follow = false
                            false
                        }
                        onResume()
                        map = this
                        shown = this
                    }
                },
                update = { view ->
                    val density = view.resources.displayMetrics.density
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
                            outlinePaint.strokeWidth = 6 * density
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
                    } else if (here != null) {
                        // The circle shows how sure the phone is: the real position is inside it.
                        view.overlays.add(Polygon(view).apply {
                            setPoints(Polygon.pointsAsCircle(here, position.location.accuracy.toDouble()))
                            fillPaint.color = Violet.copy(alpha = 0.18f).toArgb()
                            outlinePaint.color = Violet.toArgb()
                            outlinePaint.strokeWidth = density
                        })
                        view.overlays.add(view.dot(here, Violet.toArgb(), "You"))
                        if (follow) view.controller.setCenter(here)
                    }
                    view.invalidate()
                },
            )
        }

        // Without a position the map would show an empty patch of ocean.
        if (live && points.isEmpty() && here == null) Box(
            Modifier.fillMaxSize().background(Card)
                .then(if (position.off) Modifier.bounceClick { (context as? Activity)?.let(::turnOnLocation) } else Modifier),
            Alignment.Center,
        ) {
            Text(
                when {
                    !allowed -> "Allow location to see the map"
                    position.off -> "Location is off · tap to turn on"
                    else -> "Finding you…"
                },
                color = if (position.off) Lime else Muted,
            )
        }
        val chip = Modifier.clip(RoundedCornerShape(50)).background(Card).padding(horizontal = 12.dp, vertical = 8.dp)
        if (live && points.isEmpty() && position.location != null) Text(
            "Accurate to ±${position.location.accuracy.toInt()} m",
            Modifier.align(Alignment.TopStart).padding(12.dp).then(chip), fontSize = 12.sp,
        )
        Column(
            Modifier.align(Alignment.TopEnd).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.End,
        ) {
            Text(
                if (satellite) "Map" else "Satellite",
                Modifier.bounceClick {
                    if (BuildConfig.ESRI_API_KEY.isEmpty()) Toast.makeText(
                        context, "Satellite needs a free key: see SETUP.md", Toast.LENGTH_LONG,
                    ).show() else {
                        shown?.let { camera = GeoPoint(it.mapCenter.latitude, it.mapCenter.longitude) to it.zoomLevelDouble }
                        satellite = !satellite
                    }
                }.then(chip),
                fontSize = 12.sp,
            )
            if (live && !follow) Text(
                "◎ Recenter",
                Modifier.bounceClick { follow = true }.then(chip),
                color = Lime, fontSize = 12.sp,
            )
        }
        val bounds = if (satellite) null else OfflineMap.tileSource()?.boundsOsmdroid
        val spot = here ?: points.lastOrNull()?.let { GeoPoint(it.lat, it.lon) }
        if (bounds != null && spot != null &&
            (spot.latitude !in bounds.latSouth..bounds.latNorth || spot.longitude !in bounds.lonWest..bounds.lonEast)
        ) Text(
            "You are outside the downloaded region",
            Modifier.align(Alignment.Center).then(chip), color = Lime, fontSize = 12.sp,
        )
        Text(
            if (satellite) "Powered by Esri · Esri, Maxar, Earthstar Geographics, GIS User Community"
            else "© OpenStreetMap contributors",
            Modifier.align(Alignment.BottomStart).background(Bg.copy(alpha = 0.7f)).padding(horizontal = 8.dp, vertical = 2.dp),
            color = Muted, fontSize = 9.sp,
        )
    }
}
