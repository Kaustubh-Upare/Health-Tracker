package com.gymapp

import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.math.*

/*
 * A tiny 3D renderer for the exercise figure: it fills an array of pixels, with a depth buffer and soft
 * lighting. It runs off the main thread and uses no Android code.
 */

internal class V3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: V3) = V3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: V3) = V3(x - o.x, y - o.y, z - o.z)
    operator fun times(k: Float) = V3(x * k, y * k, z * k)
    infix fun dot(o: V3) = x * o.x + y * o.y + z * o.z
    infix fun cross(o: V3) = V3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    val length get() = sqrt(x * x + y * y + z * z)
    fun unit() = length.let { if (it < 0.0001f) V3(0f, 1f, 0f) else this * (1 / it) }
}

internal val X = V3(1f, 0f, 0f)
internal val Y = V3(0f, 1f, 0f)
internal val Z = V3(0f, 0f, 1f)

internal fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
internal fun mix(a: V3, b: V3, t: Float) = a + (b - a) * t
internal fun rad(degrees: Float) = degrees * (PI.toFloat() / 180)

/** angle is where the camera stands: 0 front, 180 back. It looks slightly down ("tilt"). */
internal class Camera(degrees: Float, val tilt: Float) {
    val c = cos(rad(degrees))
    val s = sin(rad(degrees))
    val toward = V3(s, -tilt, c)
    val right = V3(c, 0f, -s)
    private val forward = toward.unit()
    val down = (right cross forward).unit().let { if (it.y < 0) it * -1f else it }
    fun depth(p: V3) = p dot toward
    // The stage is 100 wide; slightly smaller than that leaves headroom for a bar held overhead.
    fun x(p: V3) = 50 + (p.x * c - p.z * s) * ZOOM
    fun y(p: V3) = 6 + (p.y + (p.x * s + p.z * c) * tilt) * ZOOM

    companion object {
        const val ZOOM = 0.92f
    }
}

/** Added to a colour to say "this muscle is working", which makes its fibres show. */
internal const val ACTIVE = 1 shl 24

/** A grid of points (for equipment): rows along the part, columns around it. */
internal class Mesh(val rows: Int, val cols: Int) {
    val point = arrayOfNulls<V3>(rows * cols)
    val normal = arrayOfNulls<V3>(rows * cols)
}

/** Light for every direction a surface can face, worked out once. */
private object Light {
    const val N = 64
    val mulR = IntArray(N * N)
    val mulG = IntArray(N * N)
    val mulB = IntArray(N * N)
    val addR = IntArray(N * N)
    val addG = IntArray(N * N)
    val addB = IntArray(N * N)

    init {
        val key = V3(-0.45f, -0.55f, 0.7f).unit()
        val half = (key + Z).unit()
        for (i in 0 until N) for (j in 0 until N) {
            var nx = (j + 0.5f) / N * 2 - 1
            var ny = (i + 0.5f) / N * 2 - 1
            val r = sqrt(nx * nx + ny * ny)
            if (r > 1) { nx /= r; ny /= r }
            val n = V3(nx, ny, sqrt(max(0f, 1 - nx * nx - ny * ny)))
            // Soft studio light, like a sculpture.
            val k = ((n dot key) * 0.62f + 0.38f).coerceIn(0f, 1f)
            val shine = max(0f, n dot half).pow(18) * 30
            val rim = (1 - n.z).pow(3) * max(0f, nx * 0.8f - ny * 0.2f + 0.25f)
            val at = i * N + j
            mulR[at] = (mix(0.42f, 1.04f, k) * 256).toInt()
            mulG[at] = (mix(0.41f, 1.04f, k) * 256).toInt()
            mulB[at] = (mix(0.50f, 1.05f, k) * 256).toInt()
            addR[at] = (shine + rim * 60).toInt()
            addG[at] = (shine + rim * 52).toInt()
            addB[at] = (shine + rim * 130).toInt()
        }
    }
}

/** Stripes across a muscle, faint at rest and clearer when it works. */
private object Fibres {
    val resting = IntArray(256) { (256 * (1 + 0.025f * sin(it * 2 * PI.toFloat() * 32 / 256))).toInt() }
    val working = IntArray(256) { (256 * (1 + 0.085f * sin(it * 2 * PI.toFloat() * 32 / 256))).toInt() }
}

/** A mesh already turned into screen positions, waiting to be filled. */
private class Job(
    val colour: Int, val alpha: Int, val id: Int, val triangles: IntArray, val stripes: ByteArray?,
    screen: Screen, val top: Float, val bottom: Float,
) {
    val x = screen.x
    val y = screen.y
    val z = screen.z
    val lx = screen.lx
    val ly = screen.ly
    val away = screen.away
}

/** Where a mesh's points land on screen. Kept and reused, so animating does not keep asking for memory. */
private class Screen(count: Int) {
    val x = FloatArray(count)
    val y = FloatArray(count)
    val z = FloatArray(count)
    val lx = FloatArray(count)
    val ly = FloatArray(count)
    val away = BooleanArray(count)
}

/** The picture is filled in horizontal strips, several at once, on the phone's cores. */
private val cores = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)
private val workers = Executors.newFixedThreadPool(cores) { task -> Thread(task, "figure").apply { isDaemon = true } }

class Renderer(val size: Int, internal val anatomy: Anatomy) {
    /** The finished picture, ARGB, transparent where there is nothing. */
    val pixels = IntArray(size * size)
    private val depth = FloatArray(size * size)
    private val part = IntArray(size * size)
    private val stamp = IntArray(size * size)
    private val solidJobs = ArrayList<Job>()
    private val clearJobs = ArrayList<Job>()
    private var parts = 0
    private val screens = HashMap<Int, Screen>()
    /** Parts of the body (not equipment) get a thin line where two of them meet. */
    private val body = BooleanArray(1024)
    internal lateinit var cam: Camera

    /** Working space for each piece of the model, kept between pictures. */
    internal val bentPoints = HashMap<Piece, Pair<FloatArray, FloatArray>>()

    /** Small pictures use the lighter model. */
    internal val pieces get() = if (size <= 300) anatomy.light else anatomy.detail

    fun render(exercise: Exercise, t: Float, angle: Float, load: Load? = null): IntArray {
        pixels.fill(0)
        depth.fill(-1e9f)
        part.fill(0)
        stamp.fill(0)
        body.fill(false)
        solidJobs.clear()
        clearJobs.clear()
        parts = 0
        drawScene(exercise, t, angle, load)
        inStrips { top, bottom ->
            solidJobs.forEach { fill(it, top, bottom) }
            clearJobs.forEach { fill(it, top, bottom) } // see-through things go on top of the solid ones
        }
        inStrips(::outline)
        return pixels
    }

    private fun inStrips(work: (top: Int, bottom: Int) -> Unit) {
        // More strips than cores, so one busy strip does not hold up the rest.
        val strips = cores * 3
        workers.invokeAll(List(strips) { Callable { work(size * it / strips, size * (it + 1) / strips - 1) } })
            .forEach { it.get() }
    }

    /** Adds a piece of equipment to the picture. Alpha below 1 makes it see-through. */
    internal fun draw(mesh: Mesh, colour: Int, alpha: Float = 1f) {
        val count = mesh.rows * mesh.cols
        val points = FloatArray(count * 3)
        val normals = FloatArray(count * 3)
        for (i in 0 until count) {
            val p = mesh.point[i]!!
            val n = mesh.normal[i]!!
            points[i * 3] = p.x; points[i * 3 + 1] = p.y; points[i * 3 + 2] = p.z
            normals[i * 3] = n.x; normals[i * 3 + 1] = n.y; normals[i * 3 + 2] = n.z
        }
        val triangles = IntArray((mesh.rows - 1) * (mesh.cols - 1) * 6)
        var at = 0
        for (row in 0 until mesh.rows - 1) for (col in 0 until mesh.cols - 1) {
            val a = row * mesh.cols + col
            val b = a + 1
            val c = a + mesh.cols + 1
            val d = a + mesh.cols
            triangles[at++] = a; triangles[at++] = b; triangles[at++] = c
            triangles[at++] = a; triangles[at++] = c; triangles[at++] = d
        }
        draw(points, normals, triangles, colour and 0xFFFFFF, null, alpha, isBody = false)
    }

    /** Adds a mesh given as arrays. */
    internal fun draw(
        points: FloatArray, normals: FloatArray, triangles: IntArray,
        colour: Int, stripes: ByteArray?, alpha: Float = 1f, isBody: Boolean = true,
    ) {
        val count = points.size / 3
        val scale = size / 100f
        val solid = alpha >= 0.99f
        val id = ++parts
        val screen = screens[id]?.takeIf { it.x.size == count } ?: Screen(count).also { screens[id] = it }
        val x = screen.x
        val y = screen.y
        val z = screen.z
        val lx = screen.lx
        val ly = screen.ly
        val away = screen.away
        val c = cam.c
        val s = cam.s
        val tilt = cam.tilt
        val facing = cam.toward.unit()
        val right = cam.right
        val down = cam.down
        val last = Light.N - 1f
        var top = Float.MAX_VALUE
        var bottom = -Float.MAX_VALUE
        for (i in 0 until count) {
            val px = points[i * 3]
            val py = points[i * 3 + 1]
            val pz = points[i * 3 + 2]
            x[i] = (50 + (px * c - pz * s) * Camera.ZOOM) * scale
            y[i] = (6 + (py + (px * s + pz * c) * tilt) * Camera.ZOOM) * scale
            z[i] = px * s - py * tilt + pz * c
            top = min(top, y[i])
            bottom = max(bottom, y[i])
            val nx = normals[i * 3]
            val ny = normals[i * 3 + 1]
            val nz = normals[i * 3 + 2]
            lx[i] = ((nx * right.x + ny * right.y + nz * right.z + 1) * 0.5f * last).coerceIn(0f, last)
            ly[i] = ((nx * down.x + ny * down.y + nz * down.z + 1) * 0.5f * last).coerceIn(0f, last)
            away[i] = nx * facing.x + ny * facing.y + nz * facing.z < -0.25f
        }
        body[id] = isBody
        val job = Job(colour, if (solid) 256 else (alpha * 256).toInt(), id, triangles, stripes, screen, top, bottom)
        (if (solid) solidJobs else clearJobs).add(job)
    }

    private fun fill(job: Job, stripTop: Int, stripBottom: Int) {
        if (job.bottom < stripTop || job.top > stripBottom + 1) return
        val t = job.triangles
        val y = job.y
        val away = job.away
        var n = 0
        while (n < t.size) {
            val i = t[n]
            val j = t[n + 1]
            val k = t[n + 2]
            n += 3
            // Corners all facing away: the far side of the part, never seen.
            if (away[i] && away[j] && away[k]) continue
            val y0 = y[i]; val y1 = y[j]; val y2 = y[k]
            if (y0 < stripTop - 0.5f && y1 < stripTop - 0.5f && y2 < stripTop - 0.5f) continue
            if (y0 > stripBottom + 1.5f && y1 > stripBottom + 1.5f && y2 > stripBottom + 1.5f) continue
            triangle(job, i, j, k, stripTop, stripBottom)
        }
    }

    private fun triangle(job: Job, i: Int, j: Int, k: Int, stripTop: Int, stripBottom: Int) {
        val x = job.x
        val y = job.y
        val z = job.z
        val y0 = y[i]; val y1 = y[j]; val y2 = y[k]
        val top = max(stripTop, floor(min(y0, min(y1, y2))).toInt())
        val bottom = min(stripBottom, ceil(max(y0, max(y1, y2))).toInt())
        if (top > bottom) return
        val x0 = x[i]; val x1 = x[j]; val x2 = x[k]
        val area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0)
        if (abs(area) < 0.0001f) return
        val left = max(0, floor(min(x0, min(x1, x2))).toInt())
        val right = min(size - 1, ceil(max(x0, max(x1, x2))).toInt())
        if (left > right) return
        val colour = job.colour
        val stripes = job.stripes
        val table = if (colour and ACTIVE != 0) Fibres.working else Fibres.resting
        // Bytes are signed: keep neighbouring values next to each other when reading them as 0..255.
        val s0 = if (stripes == null) 0 else stripes[i].toInt() and 255
        val s1 = if (stripes == null) 0 else stripes[j].toInt() and 255
        val s2 = if (stripes == null) 0 else stripes[k].toInt() and 255
        val alpha = job.alpha
        val id = job.id
        val lx = job.lx
        val ly = job.ly
        val red = (colour shr 16) and 255
        val green = (colour shr 8) and 255
        val blue = colour and 255
        val inv = 1 / area
        // How the two weights change one pixel to the right and one pixel down.
        val ax = (y1 - y2) * inv
        val ay = (x2 - x1) * inv
        val bx = (y2 - y0) * inv
        val by = (x0 - x2) * inv
        val startX = left + 0.5f
        val startY = top + 0.5f
        var rowA = ((x1 - startX) * (y2 - startY) - (x2 - startX) * (y1 - startY)) * inv
        var rowB = ((x2 - startX) * (y0 - startY) - (x0 - startX) * (y2 - startY)) * inv
        for (py in top..bottom) {
            var wa = rowA
            var wb = rowB
            var at = py * size + left
            for (px in left..right) {
                val wc = 1 - wa - wb
                if (wa >= -0.001f && wb >= -0.001f && wc >= -0.001f) {
                    val near = wa * z[i] + wb * z[j] + wc * z[k]
                    if (near > depth[at] && (alpha == 256 || stamp[at] != id)) {
                        val tone = if (stripes == null) 256 else table[(wa * s0 + wb * s1 + wc * s2).toInt() and 255]
                        val light = (wa * ly[i] + wb * ly[j] + wc * ly[k]).toInt() * Light.N +
                            (wa * lx[i] + wb * lx[j] + wc * lx[k]).toInt()
                        val r = min(255, (((red * tone) shr 8) * Light.mulR[light] shr 8) + Light.addR[light])
                        val g = min(255, (((green * tone) shr 8) * Light.mulG[light] shr 8) + Light.addG[light])
                        val b = min(255, (((blue * tone) shr 8) * Light.mulB[light] shr 8) + Light.addB[light])
                        if (alpha == 256) {
                            depth[at] = near
                            part[at] = id
                            pixels[at] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                        } else {
                            stamp[at] = id
                            pixels[at] = over(r, g, b, alpha, pixels[at])
                        }
                    }
                }
                wa += ax
                wb += bx
                at++
            }
            rowA += ay
            rowB += by
        }
    }

    /** Lays a colour with the given strength (0-256) over a pixel that may itself be see-through. */
    private fun over(r: Int, g: Int, b: Int, alpha: Int, under: Int): Int {
        val below = (under ushr 24) * (256 - alpha) shr 8
        val above = min(255, alpha)
        val total = min(255, above + below)
        if (total == 0) return 0
        fun part(top: Int, shift: Int) = min(255, (top * above + ((under shr shift) and 255) * below) / total)
        return (total shl 24) or (part(r, 16) shl 16) or (part(g, 8) shl 8) or part(b, 0)
    }

    /** A soft round stage under the figure. */
    internal fun floor(centreX: Float, centreY: Float, radiusX: Float, radiusY: Float) {
        val scale = size / 100f
        val cx = centreX * scale
        val cy = centreY * scale
        val rx = radiusX * scale
        val ry = radiusY * scale
        for (py in max(0, (cy - ry).toInt())..min(size - 1, (cy + ry).toInt())) {
            for (px in max(0, (cx - rx).toInt())..min(size - 1, (cx + rx).toInt())) {
                val d = hypot((px - cx) / rx, (py - cy) / ry)
                if (d > 1) continue
                val glow = (70 * (1 - d * d)).toInt()
                val ring = (90 * max(0f, 1 - abs(d - 0.93f) / 0.05f)).toInt()
                pixels[py * size + px] =
                    if (ring > glow) (ring shl 24) or 0xC8F45A else (glow shl 24) or 0x8B7CF6
            }
        }
    }

    private fun shade(c: Int, by: Int) = (c and 0xFF000000.toInt()) or
        ((((c shr 16) and 255) * by shr 8) shl 16) or ((((c shr 8) and 255) * by shr 8) shl 8) or ((c and 255) * by shr 8)

    /** Dark lines where one part passes in front of another or meets its neighbour, and smooth outer edges. */
    private fun outline(top: Int, bottom: Int) {
        val reach = max(1, size / 380)
        for (py in max(reach, top)..min(size - reach - 1, bottom)) {
            var at = py * size + reach
            for (px in reach until size - reach) {
                val id = part[at]
                if (id == 0) {
                    val next = when {
                        part[at - 1] != 0 -> at - 1
                        part[at + 1] != 0 -> at + 1
                        part[at - size] != 0 -> at - size
                        part[at + size] != 0 -> at + size
                        else -> -1
                    }
                    if (next >= 0) {
                        val c = pixels[next]
                        pixels[at] = over((c shr 16) and 255, (c shr 8) and 255, c and 255, 100, pixels[at])
                    }
                } else {
                    val d = depth[at] + 1.6f
                    val behind = (part[at - reach] != id && depth[at - reach] > d) ||
                        (part[at + reach] != id && depth[at + reach] > d) ||
                        (part[at - reach * size] != id && depth[at - reach * size] > d) ||
                        (part[at + reach * size] != id && depth[at + reach * size] > d)
                    if (behind) {
                        pixels[at] = shade(pixels[at], 110)
                    } else if (body[id]) {
                        val right = part[at + 1]
                        val under = part[at + size]
                        if ((right != id && body[right]) || (under != id && body[under])) pixels[at] = shade(pixels[at], 190)
                    }
                }
                at++
            }
        }
    }
}
