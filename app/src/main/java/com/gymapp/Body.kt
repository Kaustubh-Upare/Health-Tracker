package com.gymapp

import kotlin.math.*

/*
 * How the figure is posed for each exercise, its colours, and the equipment around it. No Android code.
 *
 * assets/exercises.json describes a start pose (a) and an end pose (b) on a 100 x 100 stage, y pointing down.
 * Side exercises are drawn as seen from the side (stage x = forward), "front" ones as seen from the front
 * (stage x = sideways). "w" adds the sideways part for side ones, "z" the forward part for front ones.
 * Angles are in degrees: 0 down, 90 forward, 180 up.
 */

class P2(val x: Float, val y: Float)

/** An arm or leg: either "reach this point" (to + bend) or "hold these two angles". */
class Limb(val to: P2?, val bend: Float, val upper: Float, val lower: Float, val upperScale: Float, val lowerScale: Float)

class Pose(
    val hip: P2, val torso: Float, val lift: Float,
    val arm: Limb, val leg: Limb, val arm2: Limb?, val leg2: Limb?, val toe: P2?,
)

class Exercise(
    val name: String, val group: String, val verb: String, val gear: String,
    val front: Boolean, val oneHand: Boolean, val hold: Boolean, val repMillis: Int,
    /** Muscles doing the work, and muscles helping a little. */
    val muscles: List<String>, val helpers: List<String>,
    /** Rough estimate, 0-100, of how hard each of those muscles works. */
    val effort: Map<String, Int>,
    /** Camera angle that shows this exercise best. */
    val view: Float, val seated: Boolean, val neutral: Boolean,
    val width: List<Float>, val depth: List<Float>, val stance: List<Float>,
    val cable: P2?, val props: List<List<Any?>>, val tips: List<String>,
    val a: Pose, val b: Pose,
)

private fun Any?.num(fallback: Float = 0f) = (this as? Number)?.toFloat() ?: fallback
private fun Any?.nums(fallback: List<Float>) = (this as? List<*>)?.map { it.num() } ?: fallback
private fun Any?.point() = (this as? List<*>)?.let { P2(it[0].num(), it[1].num()) }
private fun Any?.strings() = (this as? List<*>)?.map { it as String }.orEmpty()

@Suppress("UNCHECKED_CAST")
private fun Any?.obj() = this as? Map<String, Any?>

private fun limb(o: Map<String, Any?>): Limb {
    val angles = o["ang"].nums(listOf(0f, 0f))
    return Limb(o["to"].point(), o["bend"].num(1f), angles[0], angles[1], o["us"].num(1f), o["fs"].num(1f))
}

private fun pose(o: Map<String, Any?>) = Pose(
    o["hip"].point()!!, o["torso"].num(180f), o["sh"].num(),
    limb(o["arm"].obj()!!), limb(o["leg"].obj()!!),
    o["arm2"].obj()?.let(::limb), o["leg2"].obj()?.let(::limb), o["toe"].point(),
)

fun parseExercise(o: Map<String, Any?>): Exercise {
    val a = o["a"].obj()!!
    // The end pose only lists what changes from the start pose.
    val b = a.toMutableMap()
    o["b"].obj()!!.forEach { (key, value) ->
        val old = a[key].obj()
        val new = value.obj()
        b[key] = if (old != null && new != null) old + new else value
    }
    val front = o["front"] == true
    return Exercise(
        o["name"] as String, o["group"] as String, o["verb"] as String, o["gear"] as String,
        front, o["one"] == true, o["hold"] == true, o["ms"].num(3200f).toInt(),
        o["muscles"].strings(), o["also"].strings(),
        o["effort"].obj().orEmpty().mapValues { it.value.num().toInt() },
        o["view"].num(if (front) 28f else -62f), o["seated"] == true, o["neutral"] == true,
        o["w"].nums(listOf(10f, 10f, 10f, 10f)), o["z"].nums(listOf(0f, 0f, 0f, 0f)), o["s"].nums(listOf(5f, 6f)),
        o["cable"].point(), (o["props"] as? List<*>)?.map { it as List<Any?> }.orEmpty(), o["tips"].strings(),
        pose(a), pose(b),
    )
}

/**
 * The same muscles on a person just standing, arms a little out. Some muscles face the floor or a bench
 * during the exercise itself, so this is where all of them can be seen.
 */
fun standing(e: Exercise) = standing(e.name, e.muscles, e.helpers, e.effort)

/** One body map for a whole workout: every muscle, by how many sets worked it and how hard. */
fun standing(work: List<Pair<Exercise, Int>>): Exercise {
    val total = HashMap<String, Float>()
    for ((e, sets) in work) for (muscle in e.muscles + e.helpers) {
        total[muscle] = (total[muscle] ?: 0f) + (e.effort[muscle] ?: 60) * sets
    }
    val most = total.values.maxOrNull()?.coerceAtLeast(1f) ?: 1f
    val effort = total.mapValues { (it.value / most * 100).roundToInt() }
    val main = work.filter { it.second > 0 }.flatMap { it.first.muscles }.toSet()
    return standing("Workout", effort.keys.filter { it in main }, effort.filter { it.key !in main && it.value > 0 }.keys.toList(), effort)
}

private fun standing(name: String, muscles: List<String>, helpers: List<String>, effort: Map<String, Int>): Exercise {
    val pose = Pose(
        P2(50f, 52f), 180f, 0f,
        Limb(null, 1f, 17f, 12f, 1f, 1f), Limb(null, 1f, 9f, 4f, 1f, 1f), null, null, null,
    )
    return Exercise(
        name, "", "", "none", front = true, oneHand = false, hold = true, repMillis = 3200,
        muscles, helpers, effort, view = 0f, seated = false, neutral = false,
        listOf(10f, 10f, 10f, 10f), listOf(0f, 0f, 0f, 0f), listOf(5f, 6f), null, emptyList(), emptyList(), pose, pose,
    )
}

private const val TORSO = 23f
private const val UPPER_ARM = 13.4f
private const val FOREARM = 13f
private const val THIGH = 19f
private const val SHIN = 18f
private const val SHOULDER = 9.6f
private const val TILT = 0.14f
/** Stage units for one millimetre of the anatomy model. */
private const val SCALE = 0.047f

private fun rgb(value: Long) = value.toInt()

private val FLESH = rgb(0xFFD7DAE2)
private val UNDERNEATH = rgb(0xFF8F95A6)
private val SKIN = rgb(0xFFC2C6D1)
private val IVORY = rgb(0xFFE9E5DA)
private val SHORTS = rgb(0xFF46406B)
private val MAIN = rgb(0xFFBFF23C)
private val HELPER = rgb(0xFF8F6BFF)
private val METAL = rgb(0xFFC3CBD8)
private val PLATE = rgb(0xFF7465E8)
private val PAD = rgb(0xFF4B4290)
private val FRAME = rgb(0xFF5B6272)
private val WIRE = rgb(0xFF9AA1AF)

private fun blend(a: Int, b: Int, t: Float): Int {
    fun part(shift: Int) = mix(((a shr shift) and 255).toFloat(), ((b shr shift) and 255).toFloat(), t).toInt().coerceIn(0, 255) shl shift
    return (0xFF shl 24) or part(16) or part(8) or part(0)
}

private fun mix(a: P2, b: P2, t: Float) = P2(mix(a.x, b.x, t), mix(a.y, b.y, t))

/** Rotates v the same way that turns "from" into "to". */
private fun turned(from: V3, to: V3, v: V3, ifOpposite: V3): V3 {
    val k = from cross to
    val s = k.length
    val c = from dot to
    val axis = if (s > 0.0001f) k * (1 / s) else if (c > 0) return v else ifOpposite
    return v * c + (axis cross v) * s + axis * ((axis dot v) * (1 - c))
}

/** The middle joint and the hand or foot, on the flat stage, part way between two poses. */
private fun joints(root: P2, a: Limb, b: Limb, t: Float, first: Float, second: Float): Pair<P2, P2> {
    if (a.to != null && b.to != null) {
        // Two-bone reach: the hand follows a straight line, the elbow or knee works itself out.
        val target = mix(a.to, b.to, t)
        val dx = target.x - root.x
        val dy = target.y - root.y
        val d = hypot(dx, dy).coerceIn(abs(first - second) + 0.01f, first + second - 0.01f)
        val angle = atan2(dy, dx) +
            a.bend * acos(((first * first + d * d - second * second) / (2 * first * d)).coerceIn(-1f, 1f))
        val mid = P2(root.x + cos(angle) * first, root.y + sin(angle) * first)
        val rx = target.x - mid.x
        val ry = target.y - mid.y
        val n = hypot(rx, ry).coerceAtLeast(0.001f)
        return mid to P2(mid.x + rx / n * second, mid.y + ry / n * second)
    }
    val upper = rad(mix(a.upper, b.upper, t))
    val lower = rad(mix(a.lower, b.lower, t))
    val us = first * mix(a.upperScale, b.upperScale, t)
    val ls = second * mix(a.lowerScale, b.lowerScale, t)
    val mid = P2(root.x + sin(upper) * us, root.y + cos(upper) * us)
    return mid to P2(mid.x + sin(lower) * ls, mid.y + cos(lower) * ls)
}

/* ---------- Shapes for the equipment ---------- */

private fun ball(centre: V3, radius: Float): Mesh {
    val rows = 7
    val cols = 13
    val mesh = Mesh(rows, cols)
    for (row in 0 until rows) for (col in 0 until cols) {
        val down = row * PI.toFloat() / (rows - 1)
        val round = col * 2 * PI.toFloat() / (cols - 1)
        val n = V3(sin(down) * cos(round), -cos(down), sin(down) * sin(round))
        mesh.point[row * cols + col] = centre + n * radius
        mesh.normal[row * cols + col] = n
    }
    return mesh
}

/** A cylinder with flat ends: bars, plates, pads, cables. */
private fun rod(from: V3, to: V3, radius: Float, around: Int = 12): Mesh {
    val axis = (to - from).unit()
    val u = (axis cross (if (abs(axis.y) < 0.9f) Y else Z)).unit()
    val v = (axis cross u).unit()
    val mesh = Mesh(6, around + 1)
    for (col in 0..around) {
        val phi = col * 2 * PI.toFloat() / around
        val out = u * cos(phi) + v * sin(phi)
        val back = axis * -1f
        val ends = arrayOf(from, from + out * radius, from + out * radius, to + out * radius, to + out * radius, to)
        val normals = arrayOf(back, back, out, out, axis, axis)
        for (row in 0 until 6) {
            mesh.point[row * (around + 1) + col] = ends[row]
            mesh.normal[row * (around + 1) + col] = normals[row]
        }
    }
    return mesh
}

/** Block with eight corners: 0-3 one end, 4-7 the other, in the same order. */
private fun faces(c: List<V3>): List<Mesh> {
    var centre = V3(0f, 0f, 0f)
    c.forEach { centre += it * 0.125f }
    return listOf(
        intArrayOf(0, 1, 2, 3), intArrayOf(4, 5, 6, 7), intArrayOf(0, 1, 5, 4),
        intArrayOf(1, 2, 6, 5), intArrayOf(2, 3, 7, 6), intArrayOf(3, 0, 4, 7),
    ).map { f ->
        var n = ((c[f[1]] - c[f[0]]) cross (c[f[3]] - c[f[0]])).unit()
        if ((n dot (c[f[0]] - centre)) < 0) n *= -1f
        Mesh(2, 2).also { mesh ->
            val order = intArrayOf(f[0], f[1], f[3], f[2])
            for (i in 0 until 4) {
                mesh.point[i] = c[order[i]]
                mesh.normal[i] = n
            }
        }
    }
}

/* ---------- Posing and drawing ---------- */

private class ArmAt(val shoulder: V3, val elbow: V3, val hand: V3)
private class LegAt(val hip: V3, val knee: V3, val ankle: V3, val toe: V3)

/** Radius of the biggest plate, in stage units. */
private const val PLATE_RADIUS = 9f

/** The whole picture for one moment. t goes from 0 (start of the movement) to 1 (end). load shows the real weights. */
internal fun Renderer.drawScene(e: Exercise, t: Float, angle: Float, load: Load?) {
    val a = e.a
    val b = e.b
    val lying = !e.front && abs(sin(rad(a.torso))) > 0.7f
    cam = Camera(angle, if (lying) 0.3f else TILT)
    val hip2 = mix(a.hip, b.hip, t)
    val lean = rad(mix(a.torso, b.torso, t))
    val lift = mix(a.lift, b.lift, t)

    // Stage (x, y) to space: forward for side exercises, sideways for front ones.
    fun place(p: P2, sideways: Float = 0f, forward: Float = 0f) =
        if (e.front) V3(p.x - 50, p.y, forward) else V3(sideways, p.y, p.x - 50)

    val up = if (e.front) V3(0f, -1f, 0f) else V3(0f, cos(lean), sin(lean))
    val ahead = if (e.front) Z else V3(0f, sin(lean), -cos(lean))
    val down = up * -1f
    val hip = place(hip2)
    val top = hip + up * TORSO
    val neck = top - V3(0f, lift, 0f)
    val neck2 = P2(hip2.x + sin(lean) * TORSO, hip2.y + cos(lean) * TORSO - lift)

    fun widths(i: Int) = mix(e.width[i], e.width[i + 2], t)
    fun depths(i: Int) = mix(e.depth[i], e.depth[i + 2], t)

    /** side: -1 is the figure's right, +1 its left. */
    fun arm(side: Float): ArmAt {
        val own = side > 0 && a.arm2 != null && b.arm2 != null
        val from = if (own) a.arm2!! else a.arm
        val to = if (own) b.arm2!! else b.arm
        if (e.front) {
            val root = P2(hip2.x + SHOULDER, neck2.y + 1.5f)
            val (mid, end) = joints(root, from, to, t, UPPER_ARM, FOREARM)
            // A limb drawn shorter than it is must be pointing towards us: give it that depth.
            fun towards(a: Float, b: Float, length: Float) = mix(a, b, t).let { sqrt(max(0f, 1 - it * it)) * length }
            val elbowZ = depths(0) + towards(from.upperScale, to.upperScale, UPPER_ARM)
            val handZ = depths(1) + towards(from.upperScale, to.upperScale, UPPER_ARM) +
                towards(from.lowerScale, to.lowerScale, FOREARM)
            fun at(p: P2, z: Float) = V3(side * (p.x - 50), p.y, z)
            return ArmAt(at(root, 0f), at(mid, elbowZ), at(end, handZ))
        }
        val (mid, end) = joints(neck2, from, to, t, UPPER_ARM, FOREARM)
        val support = own && e.oneHand
        return ArmAt(
            place(P2(neck2.x, neck2.y + 0.5f), side * SHOULDER),
            place(mid, side * if (support) 10f else widths(0)),
            place(end, side * if (support) 10f else widths(1)),
        )
    }

    fun leg(side: Float): LegAt {
        val own = side > 0 && a.leg2 != null && b.leg2 != null
        val from = if (own) a.leg2!! else a.leg
        val to = if (own) b.leg2!! else b.leg
        val root = V3(side * 4.2f, hip2.y + 0.5f, if (e.front) 0f else hip2.x - 50)
        if (e.front && e.seated) {
            return LegAt(root, V3(side * 8f, hip2.y + 2, 17f), V3(side * 8.5f, 89f, 17f), V3(side * 9.5f, 90.5f, 22.5f))
        }
        if (e.front) {
            val (mid, end) = joints(P2(hip2.x, hip2.y), from, to, t, THIGH, SHIN)
            val back = mix(from.lowerScale, to.lowerScale, t).let { -sqrt(max(0f, 1 - it * it)) * SHIN }
            val knee = V3(side * (mid.x - 50 + 4.5f), mid.y, 0f)
            val ankle = V3(side * (end.x - 50 + 4.5f), end.y, back)
            return LegAt(root, knee, ankle, ankle + V3(side * 1.5f, 1.2f, 5.5f))
        }
        val (mid, end) = joints(hip2, from, to, t, THIGH, SHIN)
        val flat = P2(end.x + 5.5f, end.y + 1.2f)
        val toe = mix(a.toe ?: flat, b.toe ?: flat, t)
        return LegAt(root, place(mid, side * e.stance[0]), place(end, side * e.stance[1]), place(toe, side * e.stance[1]))
    }

    val rightArm = arm(-1f)
    val leftArm = arm(1f)
    val rightLeg = leg(-1f)
    val leftLeg = leg(1f)
    val singleArm = e.oneHand && a.arm2 != null

    // A soft round stage on the floor.
    val floorCentre = V3(0f, 93.5f, 0f)
    floor(cam.x(floorCentre), cam.y(floorCentre), 40f, 40 * max(cam.tilt, TILT) * Camera.ZOOM)

    // Which way every bone of the model should point.
    fun muscular(origin: V3, axis: V3, front: V3, long: Float, girth: Float = 1f) =
        Placed(origin, axis, front, long, SCALE * girth)

    fun bones(index: Int) = anatomy.bones[index]
    val placed = arrayOfNulls<Placed>(anatomy.bones.size)
    val shoulderSpan = abs(bones(UPPER_ARM_BONE + 1).origin.x - bones(UPPER_ARM_BONE).origin.x) / 2
    placed[TORSO_BONE] = Placed(hip, up, ahead, (TORSO - 1) / bones(TORSO_BONE).length, SHOULDER / shoulderSpan, SCALE)
    placed[HEAD_BONE] = muscular(hip + up * (TORSO - 1), up, ahead, SCALE)

    fun placeArm(j: ArmAt, side: Int) {
        val outward = V3(if (side == 0) -1f else 1f, 0f, 0f)
        val first = (j.elbow - j.shoulder).unit()
        val second = (j.hand - j.elbow).unit()
        // The biceps side faces the way the elbow bends. A straight arm keeps its resting twist.
        fun across(v: V3) = v - first * (v dot first)
        val resting = if ((first dot up) > 0.6f) across(ahead) else turned(down, first, ahead, ahead)
        var front = (across(second) + resting.unit() * 0.3f).unit()
        // With the arm raised sideways the upper arm turns a little, so the side shoulder is not hidden on top.
        val roll = rad(30 * max(0f, first dot outward))
        front = front * cos(roll) + (first cross front) * (sin(roll) * if (side == 0) 1f else -1f)
        val lowerFront = turned(first, second, front, outward)
        placed[UPPER_ARM_BONE + side] = muscular(j.shoulder, first, front, (j.elbow - j.shoulder).length / bones(UPPER_ARM_BONE + side).length, 1.08f)
        placed[FOREARM_BONE + side] = muscular(j.elbow, second, lowerFront, (j.hand - j.elbow).length / bones(FOREARM_BONE + side).length, 1.08f)
        placed[HAND_BONE + side] = muscular(j.hand, second, lowerFront, SCALE)
    }

    fun placeLeg(j: LegAt, side: Int) {
        val first = (j.knee - j.hip).unit()
        val second = (j.ankle - j.knee).unit()
        val front = turned(down, first, ahead, X)
        placed[THIGH_BONE + side] = muscular(j.hip, first, front, (j.knee - j.hip).length / bones(THIGH_BONE + side).length, 1.05f)
        placed[SHIN_BONE + side] = muscular(j.knee, second, turned(first, second, front, X), (j.ankle - j.knee).length / bones(SHIN_BONE + side).length, 1.05f)
        // The toe point is drawn a little below the ankle; the foot itself lies along the rest of it.
        val along = (j.toe - j.ankle - V3(0f, 1.2f, 0f)).unit()
        val footSide = (along cross Y).let { if (it.length < 0.01f) X else it.unit() }
        val footUp = (footSide cross along).unit().let { if (it.y > 0) it * -1f else it }
        placed[FOOT_BONE + side] = muscular(j.ankle, along, footUp, SCALE)
    }

    placeArm(rightArm, 0)
    placeArm(leftArm, 1)
    placeLeg(rightLeg, 0)
    placeLeg(leftLeg, 1)
    val skeleton = Skeleton(anatomy, Array(placed.size) { placed[it]!! }, lift)

    // Colours. A working muscle glows more as it contracts, and more the harder it works.
    fun colour(key: String, active: Boolean): Int {
        fun working(with: Int, strength: Float) = (blend(FLESH, with, strength) and 0xFFFFFF) or ACTIVE
        val effort = (e.effort[key] ?: 60) / 100f
        return when {
            active && key in e.muscles -> working(MAIN, (0.45f + 0.55f * effort) * (0.75f + 0.25f * t))
            active && key in e.helpers -> working(HELPER, (0.35f + 0.65f * effort) * (0.8f + 0.2f * t))
            else -> FLESH and 0xFFFFFF
        }
    }

    // Hands close round whatever they hold.
    val hands = if (e.gear != "none" || e.props.isNotEmpty()) 2 else 1
    for (piece in pieces) {
        if (piece.hand != 0 && piece.hand != hands) continue
        val (points, normals) = bentPoints.getOrPut(piece) {
            FloatArray(piece.points.size) to FloatArray(piece.points.size)
        }
        skeleton.bend(piece, points, normals)
        val lit = piece.kind == MUSCLE && !(singleArm && piece.side > 0)
        // A working muscle swells a little as it contracts.
        if (lit && (piece.muscle in e.muscles || piece.muscle in e.helpers)) {
            val swell = (if (piece.muscle in e.muscles) 0.4f else 0.2f) * t * (e.effort[piece.muscle] ?: 60) / 100f
            for (i in points.indices) points[i] += normals[i] * swell
        }
        val colour = when (piece.kind) {
            MUSCLE -> colour(piece.muscle, lit)
            UNDER -> UNDERNEATH and 0xFFFFFF
            BONE -> IVORY and 0xFFFFFF
            SHORTS_PART -> SHORTS and 0xFFFFFF
            else -> SKIN and 0xFFFFFF
        }
        draw(points, normals, piece.triangles, colour, if (piece.kind == MUSCLE) piece.stripes else null)
    }

    val torsoDepth = cam.depth(mix(hip, neck, 0.5f))

    // Benches and machines. One that stands between us and the body turns see-through.
    fun seeThrough(centre: V3) = if (cam.depth(centre) > torsoDepth + 7) 0.28f else 1f
    fun block(c: List<V3>, color: Int) {
        val alpha = seeThrough((c[0] + c[6]) * 0.5f)
        faces(c).forEach { draw(it, color, alpha) }
    }
    e.props.forEach { p ->
        fun n(i: Int) = p[i].num()
        when (p[0]) {
            "rect" -> {
                val half = if (p.size > 5) n(5) else if (e.front) 9f else 7.5f
                val c = if (e.front) {
                    val x0 = n(1) - 50; val x1 = x0 + n(3); val y0 = n(2); val y1 = y0 + n(4)
                    listOf(V3(x0, y0, -half), V3(x1, y0, -half), V3(x1, y1, -half), V3(x0, y1, -half), V3(x0, y0, half), V3(x1, y0, half), V3(x1, y1, half), V3(x0, y1, half))
                } else {
                    val z0 = n(1) - 50; val z1 = z0 + n(3); val y0 = n(2); val y1 = y0 + n(4)
                    listOf(V3(-half, y0, z0), V3(-half, y0, z1), V3(-half, y1, z1), V3(-half, y1, z0), V3(half, y0, z0), V3(half, y0, z1), V3(half, y1, z1), V3(half, y1, z0))
                }
                block(c, PAD)
            }
            "line" -> {
                val half = if (p.size > 6) n(6) else if (e.front) 1.5f else 2.5f
                val length = hypot(n(3) - n(1), n(4) - n(2)).coerceAtLeast(0.001f)
                val ox = -(n(4) - n(2)) / length * n(5) / 2
                val oy = (n(3) - n(1)) / length * n(5) / 2
                val face = listOf(P2(n(1) + ox, n(2) + oy), P2(n(3) + ox, n(4) + oy), P2(n(3) - ox, n(4) - oy), P2(n(1) - ox, n(2) - oy))
                // A seventh number makes a pair, one on each side of the body (dip bars, rack posts).
                val apart = if (p.size > 7) floatArrayOf(-n(7), n(7)) else floatArrayOf(0f)
                // Thick pieces are padded, thin ones are the metal frame.
                for (x in apart) block(listOf(-half, half).flatMap { d -> face.map { place(it, x + d, d) } }, if (n(5) >= 5) PAD else FRAME)
            }
            else -> {
                val at = place(P2(n(1), n(2)))
                draw(ball(at, n(3)), WIRE, seeThrough(at))
            }
        }
    }

    // Weights, bars and cables.
    val r = rightArm.hand
    val l = leftArm.hand
    val between = (r + l) * 0.5f

    fun piece(from: V3, to: V3, radius: Float, color: Int, alpha: Float = 1f) = draw(rod(from, to, radius), color, alpha)

    /** A heavier dumbbell is drawn bigger. */
    fun dumbbell(at: V3, axis: V3, kg: Float?) {
        val radius = if (kg == null) 3.4f else (2f + sqrt(kg) * 0.42f).coerceAtMost(5.2f)
        val end = 2.8f + radius * 0.7f
        piece(at - axis * 3.6f, at + axis * 3.6f, 0.85f, METAL)
        for (way in floatArrayOf(-1f, 1f)) {
            piece(at + axis * (way * 2.8f), at + axis * (way * end), radius, PLATE)
            piece(at + axis * (way * end), at + axis * (way * (end + 0.5f)), 1.2f, METAL)
        }
    }

    /** The plates on one end of a bar or sled, from "from" outward. Returns how far they reach. */
    fun stack(from: V3, out: V3, side: List<Float>): Float {
        // Plates between us and the body turn see-through, more so when they would cover it completely.
        val facing = abs(out dot cam.toward)
        val alpha = when {
            cam.depth(from) < torsoDepth -> 1f
            facing > 0.6f -> 1 - (0.55f).pow(1f / side.size.coerceAtLeast(1))
            else -> 1f
        }
        var at = 0f
        for (kg in side) {
            val p = plate(kg)
            piece(from + out * at, from + out * (at + p.width - 0.25f), p.size * PLATE_RADIUS, p.color.toInt(), alpha)
            at += p.width
        }
        return at
    }

    /** The bar with the plates that are really on it. */
    fun loadedBar(extra: Float, load: Load) {
        val half = max(abs(r.x - l.x) / 2 + extra, 15f) - 2
        for ((way, side) in listOf(-1f to load.right, 1f to load.left)) {
            val out = X * way
            val inner = V3(between.x + way * half, between.y, between.z)
            val reach = stack(inner, out, side)
            piece(between, inner + out * max(reach + 1.8f, 5f), 0.95f, METAL)
            piece(inner - out * 0.9f, inner, 1.8f, METAL)
        }
    }

    /** A bar through the hands, with a plate on each end. */
    fun bar(extra: Float, plate: Float) {
        val half = max(abs(r.x - l.x) / 2 + extra, 15f)
        val ends = listOf(-1f, 1f).map { V3(between.x + it * half, between.y, between.z) }
        piece(ends[0], ends[1], 0.95f, METAL)
        if (plate <= 0) return
        // Looking along the bar the plate hides nothing important; looking across it, it would hide the arms.
        val alpha = if (abs(X dot cam.toward) > 0.75f) 0.4f else 1f - 0.45f * (1 - abs(X dot cam.toward))
        ends.forEachIndexed { i, end ->
            val out = X * (if (i == 0) -1f else 1f)
            piece(end - out * 1.4f, end + out * 1.4f, plate, PLATE, alpha)
            piece(end + out * 1.4f, end + out * 2.4f, 1.6f, METAL, alpha)
        }
    }

    e.cable?.let { anchor ->
        if (e.front && e.gear != "lat" && abs(anchor.x - 50) > 1) {
            for ((side, hand) in listOf(1f to r, -1f to l)) {
                val from = V3(side * (anchor.x - 50), anchor.y, -3f)
                // The hand nearest the anchor's own side holds that cable.
                val to = if (side * hand.x > 0) hand else if (hand === r) l else r
                piece(from, to, 0.45f, WIRE)
                draw(ball(from, 2.4f), FRAME)
            }
        } else {
            val from = place(anchor)
            piece(from, between, 0.45f, WIRE)
            draw(ball(from, 2.4f), FRAME)
        }
    }

    when (e.gear) {
        "bar" -> if (load != null) loadedBar(10f, load) else bar(10f, 6.5f)
        "ez" -> if (load != null) loadedBar(8f, load) else bar(7f, 5f)
        "lat" -> bar(5f, 0f)
        "handle" -> listOf(r, l).forEach { piece(it - X * 2.8f, it + X * 2.8f, 1.15f, PLATE) }
        "dumbbell" -> when {
            singleArm -> dumbbell(r, Z, load?.bar)
            e.oneHand -> dumbbell(between, Y, load?.bar) // one dumbbell held with both hands
            else -> {
                val axis = if (e.neutral) Z else X
                dumbbell(r, axis, load?.right?.sum())
                dumbbell(l, axis, load?.left?.sum())
            }
        }
        "pad" -> {
            val at = (rightLeg.ankle + leftLeg.ankle) * 0.5f
            val half = e.stance[1] + 3.5f
            piece(at - X * half, at + X * half, 3.2f, PAD)
        }
        "sled" -> {
            val feet = (rightLeg.ankle + leftLeg.ankle) * 0.5f
            val push = (feet - V3(0f, hip.y, hip.z)).unit()
            val across = V3(0f, -push.z, push.y)
            val centre = feet + push * 5f
            val c = listOf(-1.6f, 1.6f).flatMap { d ->
                listOf(-1f to -1f, -1f to 1f, 1f to 1f, 1f to -1f).map { (u, v) -> centre + push * d + X * (u * 11f) + across * (v * 11f) }
            }
            block(c, PLATE)
            if (load != null) for ((way, side) in listOf(-1f to load.right, 1f to load.left)) {
                val peg = centre + X * (way * 11f)
                val reach = stack(peg, X * way, side)
                piece(peg, peg + X * (way * max(reach + 1f, 4f)), 0.8f, METAL)
            }
        }
    }
}
