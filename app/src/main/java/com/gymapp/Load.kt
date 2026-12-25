package com.gymapp

import kotlin.math.abs
import kotlin.math.roundToInt

/* What is lifted in one set. No Android code. */

/**
 * Kilos in one set. A barbell or leg press has plates on each side of the bar (or sled). A dumbbell in each hand,
 * or two cables, is one number per side. Everything else, like a machine, only uses "bar".
 * Left and right are your own left and right.
 */
data class Load(val left: List<Float> = emptyList(), val right: List<Float> = emptyList(), val bar: Float = 0f) {
    val kg get() = left.sum() + right.sum() + bar
}

/** size is 0-1, the real height next to the biggest plate; width is how thick it is drawn. */
class Plate(val kg: Float, val color: Long, val size: Float, val width: Float)

/** The usual gym colours. */
val plates = listOf(
    Plate(25f, 0xFFFF5A5F, 1f, 2.6f),
    Plate(20f, 0xFF4D8DFF, 1f, 2.3f),
    Plate(15f, 0xFFFFD75A, 0.88f, 2.1f),
    Plate(10f, 0xFF4CD98A, 0.75f, 1.9f),
    Plate(5f, 0xFFF2F4F8, 0.58f, 1.6f),
    Plate(2.5f, 0xFFFF9F5A, 0.46f, 1.4f),
    Plate(1.25f, 0xFFB8BDC8, 0.36f, 1.2f),
)

fun plate(kg: Float) = plates.minBy { abs(it.kg - kg) }

/** The fewest plates that make up this weight on one side. Anything smaller than the smallest plate is left out. */
fun platesFor(kg: Float): List<Float> {
    var left = kg
    return buildList {
        for (p in plates) while (left >= p.kg - 0.001f) {
            add(p.kg)
            left -= p.kg
        }
    }
}

/** 60, 62.5, 61.25 */
fun kilos(kg: Float) = ((kg * 100).roundToInt() / 100.0).toString().removeSuffix(".0")

/** What you hold or load, which decides how the weight is entered. */
enum class Kit { BAR, SLED, PAIR, ONE, STACK, STACKS, BODY }

val Exercise.kit: Kit
    get() = when (gear) {
        "bar", "ez" -> Kit.BAR
        "sled" -> Kit.SLED
        "dumbbell" -> if (oneHand) Kit.ONE else Kit.PAIR
        "none" -> Kit.BODY
        // A cable on each side means two separate weight stacks.
        else -> if (front && gear == "handle" && cable != null) Kit.STACKS else Kit.STACK
    }
