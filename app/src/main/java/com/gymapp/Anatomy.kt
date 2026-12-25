package com.gymapp

import java.io.DataInputStream
import java.io.InputStream
import kotlin.math.*

/*
 * The 3D anatomy model and how it bends. No Android code.
 *
 * The meshes come from BodyParts3D, (c) The Database Center for Life Science, licensed under CC Attribution
 * 4.0 International. tools/anatomy/make_anatomy.py turns them into assets/anatomy.bin.
 */

/* What a piece is. */
internal const val MUSCLE = 0
internal const val SKIN_PART = 1
internal const val BONE = 2
internal const val SHORTS_PART = 3
internal const val UNDER = 4

private val MUSCLES = listOf(
    "", "chest", "fdelt", "sdelt", "rdelt", "biceps", "triceps", "forearm", "abs",
    "obliques", "traps", "lats", "lowback", "glutes", "quads", "hams", "calves",
)

/* Bones the model hangs on; left is one more than right. */
internal const val TORSO_BONE = 0
internal const val HEAD_BONE = 1
internal const val UPPER_ARM_BONE = 2
internal const val FOREARM_BONE = 4
internal const val HAND_BONE = 6
internal const val THIGH_BONE = 8
internal const val SHIN_BONE = 10
internal const val FOOT_BONE = 12
private const val BONES = 14
private const val LEVELS = 11

private fun parent(bone: Int) = when (bone) {
    TORSO_BONE, HEAD_BONE, UPPER_ARM_BONE, UPPER_ARM_BONE + 1, THIGH_BONE, THIGH_BONE + 1 -> TORSO_BONE
    else -> bone - 2
}

class Piece internal constructor(
    /** Muscle name as used in exercises.json, or empty. */
    internal val muscle: String,
    internal val kind: Int,
    /** -1 the figure's right, 1 its left, 0 both or the middle. */
    internal val side: Int,
    /** 1 an open hand, 2 a closed one, 0 not a hand. */
    internal val hand: Int,
    internal val points: FloatArray,
    internal val normals: FloatArray,
    /** Place across the muscle, for its stripes. */
    internal val stripes: ByteArray,
    internal val slot: IntArray,
    internal val shrug: FloatArray,
    internal val triangles: IntArray,
)

/** A bone as the model stands: where it starts and which way it, its front and its side point. */
internal class Bone(val origin: V3, val side: V3, val axis: V3, val front: V3, val length: Float) {
    val hand = if ((side dot (axis cross front)) >= 0) 1f else -1f
}

class Anatomy internal constructor(
    internal val bones: List<Bone>,
    internal val detail: List<Piece>,
    internal val light: List<Piece>,
) {
    companion object {
        fun load(stream: InputStream): Anatomy = DataInputStream(stream.buffered(1 shl 16)).use { input ->
            check(input.readInt() == 0x414E4154) { "not an anatomy file" }
            fun v() = V3(input.readFloat(), input.readFloat(), input.readFloat())
            val bones = List(BONES) { Bone(v(), v(), v(), v(), input.readFloat()) }
            fun pieces() = List(input.readUnsignedShort()) {
                val muscle = MUSCLES[input.readUnsignedByte()]
                val kind = input.readUnsignedByte()
                val side = input.readByte().toInt()
                val hand = input.readUnsignedByte()
                val count = input.readUnsignedShort()
                val triangles = IntArray(input.readInt() * 3)
                val points = FloatArray(count * 3)
                val normals = FloatArray(count * 3)
                val stripes = ByteArray(count)
                val slot = IntArray(count)
                val shrug = FloatArray(count)
                val bytes = ByteArray(count * 13)
                input.readFully(bytes)
                var at = 0
                fun short() = ((bytes[at++].toInt() shl 8) or (bytes[at++].toInt() and 255)).toFloat()
                for (i in 0 until count) {
                    for (k in 0 until 3) points[i * 3 + k] = short() / 10
                    for (k in 0 until 3) normals[i * 3 + k] = bytes[at++] / 127f
                    stripes[i] = bytes[at++]
                    val bone = bytes[at++].toInt()
                    slot[i] = bone * LEVELS + bytes[at++]
                    shrug[i] = (bytes[at++].toInt() and 255) / 255f
                }
                val faces = ByteArray(triangles.size * 2)
                input.readFully(faces)
                for (i in triangles.indices) {
                    triangles[i] = ((faces[i * 2].toInt() and 255) shl 8) or (faces[i * 2 + 1].toInt() and 255)
                }
                Piece(muscle, kind, side, hand, points, normals, stripes, slot, shrug, triangles)
            }
            Anatomy(bones, pieces(), pieces())
        }
    }
}

/** Where a bone is wanted on the stage, and how much to stretch it along and across. */
internal class Placed(
    val origin: V3, val axis: V3, val front: V3,
    val long: Float, val wide: Float, val deep: Float = wide,
)

/** A 3 x 3 matrix, row by row. */
private typealias Matrix = FloatArray

private fun outer(into: Matrix, a: V3, b: V3, k: Float) {
    into[0] += a.x * b.x * k; into[1] += a.x * b.y * k; into[2] += a.x * b.z * k
    into[3] += a.y * b.x * k; into[4] += a.y * b.y * k; into[5] += a.y * b.z * k
    into[6] += a.z * b.x * k; into[7] += a.z * b.y * k; into[8] += a.z * b.z * k
}

private fun times(a: Matrix, b: Matrix) = FloatArray(9) {
    val r = it / 3
    val c = it % 3
    a[r * 3] * b[c] + a[r * 3 + 1] * b[3 + c] + a[r * 3 + 2] * b[6 + c]
}

private fun apply(m: Matrix, v: V3) = V3(
    m[0] * v.x + m[1] * v.y + m[2] * v.z,
    m[3] * v.x + m[4] * v.y + m[5] * v.z,
    m[6] * v.x + m[7] * v.y + m[8] * v.z,
)

/** Model space has y up and the stage has y down. */
private val flip = floatArrayOf(1f, 0f, 0f, 0f, -1f, 0f, 0f, 0f, 1f)

private fun quaternion(m: Matrix): FloatArray {
    val trace = m[0] + m[4] + m[8]
    val q = FloatArray(4)
    if (trace > 0) {
        val s = sqrt(trace + 1) * 2
        q[0] = s / 4; q[1] = (m[7] - m[5]) / s; q[2] = (m[2] - m[6]) / s; q[3] = (m[3] - m[1]) / s
    } else if (m[0] > m[4] && m[0] > m[8]) {
        val s = sqrt(1 + m[0] - m[4] - m[8]) * 2
        q[0] = (m[7] - m[5]) / s; q[1] = s / 4; q[2] = (m[1] + m[3]) / s; q[3] = (m[2] + m[6]) / s
    } else if (m[4] > m[8]) {
        val s = sqrt(1 + m[4] - m[0] - m[8]) * 2
        q[0] = (m[2] - m[6]) / s; q[1] = (m[1] + m[3]) / s; q[2] = s / 4; q[3] = (m[5] + m[7]) / s
    } else {
        val s = sqrt(1 + m[8] - m[0] - m[4]) * 2
        q[0] = (m[3] - m[1]) / s; q[1] = (m[2] + m[6]) / s; q[2] = (m[5] + m[7]) / s; q[3] = s / 4
    }
    return q
}

/** Part of the way from one turn to another, going the short way round. */
private fun between(a: FloatArray, b: FloatArray, t: Float): Matrix {
    var d = a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3]
    val sign = if (d < 0) -1f else 1f
    d *= sign
    var from = 1 - t
    var to = t
    if (d < 0.9995f) {
        val angle = acos(d)
        from = sin((1 - t) * angle) / sin(angle)
        to = sin(t * angle) / sin(angle)
    }
    val q = FloatArray(4) { a[it] * from + b[it] * to * sign }
    val n = sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3])
    val w = q[0] / n
    val x = q[1] / n
    val y = q[2] / n
    val z = q[3] / n
    return floatArrayOf(
        1 - 2 * (y * y + z * z), 2 * (x * y - w * z), 2 * (x * z + w * y),
        2 * (x * y + w * z), 1 - 2 * (x * x + z * z), 2 * (y * z - w * x),
        2 * (x * z - w * y), 2 * (y * z + w * x), 1 - 2 * (x * x + y * y),
    )
}

/**
 * Every transform the model needs for one moment: for each bone, eleven steps from "moves with the parent
 * bone" to "moves with this bone", so joints bend smoothly instead of pinching.
 */
internal class Skeleton(anatomy: Anatomy, placed: Array<Placed>, private val lift: Float) {
    private val move = FloatArray(BONES * LEVELS * 12)
    private val turn = FloatArray(BONES * LEVELS * 9)
    private val shrugs = FloatArray(BONES * LEVELS)

    init {
        val turns = arrayOfNulls<FloatArray>(BONES)
        val stretches = arrayOfNulls<Matrix>(BONES)
        val full = arrayOfNulls<Matrix>(BONES)
        for (i in 0 until BONES) {
            val rest = anatomy.bones[i]
            val to = placed[i]
            val axis = to.axis.unit()
            val front = (to.front - axis * (to.front dot axis)).unit()
            val side = (axis cross front) * -rest.hand
            val rigid = FloatArray(9)
            outer(rigid, side, rest.side, 1f)
            outer(rigid, axis, rest.axis, 1f)
            outer(rigid, front, rest.front, 1f)
            val stretch = FloatArray(9)
            outer(stretch, rest.side, rest.side, to.wide)
            outer(stretch, rest.axis, rest.axis, to.long)
            outer(stretch, rest.front, rest.front, to.deep)
            turns[i] = quaternion(times(rigid, flip))
            stretches[i] = stretch
            full[i] = times(rigid, stretch)
        }
        for (i in 0 until BONES) {
            val p = parent(i)
            val joint = anatomy.bones[i].origin
            val carried = placed[p].origin + apply(full[p]!!, joint - anatomy.bones[p].origin)
            val fromTorso = p == TORSO_BONE
            for (level in 0 until LEVELS) {
                val w = level / (LEVELS - 1f)
                val spin = between(turns[p]!!, turns[i]!!, w)
                val a = stretches[p]!!
                val b = stretches[i]!!
                val turned = times(spin, flip)
                val m = times(turned, FloatArray(9) { mix(a[it], b[it], w) })
                val at = if (i == TORSO_BONE) placed[i].origin - apply(m, joint) else mix(carried, placed[i].origin, w) - apply(m, joint)
                val slot = i * LEVELS + level
                for (r in 0 until 3) {
                    for (c in 0 until 3) {
                        move[slot * 12 + r * 4 + c] = m[r * 3 + c]
                        turn[slot * 9 + r * 3 + c] = turned[r * 3 + c]
                    }
                }
                move[slot * 12 + 3] = at.x
                move[slot * 12 + 7] = at.y
                move[slot * 12 + 11] = at.z
                shrugs[slot] = if (fromTorso) 1 - w else 0f
            }
        }
    }

    /** Puts a piece into place: fills stage positions and directions. */
    fun bend(piece: Piece, outPoints: FloatArray, outNormals: FloatArray) {
        val p = piece.points
        val n = piece.normals
        for (i in piece.slot.indices) {
            val slot = piece.slot[i]
            val m = slot * 12
            val k = i * 3
            val x = p[k]
            val y = p[k + 1]
            val z = p[k + 2]
            outPoints[k] = move[m] * x + move[m + 1] * y + move[m + 2] * z + move[m + 3]
            outPoints[k + 1] = move[m + 4] * x + move[m + 5] * y + move[m + 6] * z + move[m + 7] -
                lift * piece.shrug[i] * shrugs[slot]
            outPoints[k + 2] = move[m + 8] * x + move[m + 9] * y + move[m + 10] * z + move[m + 11]
            val t = slot * 9
            val nx = n[k]
            val ny = n[k + 1]
            val nz = n[k + 2]
            outNormals[k] = turn[t] * nx + turn[t + 1] * ny + turn[t + 2] * nz
            outNormals[k + 1] = turn[t + 3] * nx + turn[t + 4] * ny + turn[t + 5] * nz
            outNormals[k + 2] = turn[t + 6] * nx + turn[t + 7] * ny + turn[t + 8] * nz
        }
    }
}
