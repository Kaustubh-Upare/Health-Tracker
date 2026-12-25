package com.gymapp

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/* Loads the exercises and puts the figure from Body.kt on screen. It is drawn by code (Render.kt), so it works offline. */

object Exercises {
    private var cache: List<Exercise>? = null
    private var model: Anatomy? = null

    /** The 3D body, read once. Call it away from the main thread. */
    @Synchronized
    fun anatomy(context: Context): Anatomy =
        model ?: Anatomy.load(context.assets.open("anatomy.bin")).also { model = it }

    @Suppress("UNCHECKED_CAST")
    fun all(context: Context): List<Exercise> = cache ?: run {
        val list = JSONArray(context.assets.open("exercises.json").bufferedReader().use { it.readText() })
        List(list.length()) { parseExercise(plain(list.getJSONObject(it)) as Map<String, Any?>) }.also { cache = it }
    }

    private fun plain(value: Any?): Any? = when (value) {
        is JSONObject -> value.keys().asSequence().associateWith { plain(value.get(it)) }
        is JSONArray -> List(value.length()) { plain(value.get(it)) }
        else -> value
    }
}

/** Runs from 0 to 1 once per repetition. Read it while drawing, so only the canvas redraws. */
@Composable
fun rememberPhase(playing: Boolean, millis: Int): FloatState {
    val phase = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing, millis) {
        if (!playing) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) withFrameNanos { now ->
            phase.floatValue = (phase.floatValue + (now - last) / 1e6f / millis) % 1f
            last = now
        }
    }
    return phase
}

private fun ease(x: Float) = x * x * (3 - 2 * x)

/** 0 is the start position, 1 the end: lift, short hold, slower return, short hold. */
private fun progress(phase: Float) = when {
    phase < 0.36f -> ease(phase / 0.36f)
    phase < 0.46f -> 1f
    phase < 0.9f -> 1f - ease((phase - 0.46f) / 0.44f)
    else -> 0f
}

/**
 * The figure. angle is where the camera stands (0 front, 180 back). The picture is worked out off the main
 * thread, only when the movement advances one of "steps" or the view turns, so the screen stays responsive.
 */
@Composable
fun Figure(
    exercise: Exercise, phase: FloatState, modifier: Modifier = Modifier, steps: Int = 100, maxPixels: Int = 600,
    /** Fill a tall box and cut off the empty sides, instead of fitting the whole square in. */
    crop: Boolean = false,
    /** The weights to show, for exercises done with a bar, dumbbells or plates. */
    load: Load? = null,
    angle: () -> Float = { exercise.view },
) {
    var pixels by remember { mutableIntStateOf(0) }
    var frame by remember(exercise) { mutableStateOf<ImageBitmap?>(null) }
    val currentAngle by rememberUpdatedState(angle)
    val currentLoad by rememberUpdatedState(load)
    val context = LocalContext.current.applicationContext
    LaunchedEffect(exercise, phase, pixels) {
        // Fixed for this round: the box can change size while a picture is still being drawn.
        val side = pixels
        if (side == 0) return@LaunchedEffect
        val renderer = Renderer(side, withContext(Dispatchers.Default) { Exercises.anatomy(context) })
        // Two bitmaps, so the one on screen is never the one being written.
        val bitmaps = Array(2) { Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888) }
        var next = 0
        snapshotFlow { Triple((progress(phase.floatValue) * steps).roundToInt(), currentAngle().roundToInt(), currentLoad) }
            .conflate() // if a picture takes too long, skip to the newest moment
            .collect { (step, degrees, weights) ->
                val bitmap = bitmaps[next]
                withContext(Dispatchers.Default) {
                    val picture = renderer.render(exercise, step / steps.toFloat(), degrees.toFloat(), weights)
                    bitmap.setPixels(picture, 0, side, 0, 0, side, side)
                }
                frame = bitmap.asImageBitmap()
                next = 1 - next
            }
    }
    Canvas(
        modifier.clipToBounds().onSizeChanged {
            pixels = minOf(if (crop) maxOf(it.width, it.height) else minOf(it.width, it.height), maxPixels)
        },
    ) {
        val image = frame ?: return@Canvas
        val side = (if (crop) size.maxDimension else size.minDimension).roundToInt()
        drawImage(
            image,
            dstOffset = IntOffset((size.width.roundToInt() - side) / 2, (size.height.roundToInt() - side) / 2),
            dstSize = IntSize(side, side),
            filterQuality = FilterQuality.Medium,
        )
    }
}
