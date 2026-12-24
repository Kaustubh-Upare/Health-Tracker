package com.gymapp

import kotlin.math.roundToInt

data class Point(val lat: Double, val lon: Double, val newSegment: Boolean)

/**
 * Stores a route as short text ("encoded polyline", a few bytes per point) so backups stay small.
 * A space separates the parts before and after a pause.
 */
object Route {
    fun encode(points: List<Point>): String {
        val out = StringBuilder()
        var lastLat = 0
        var lastLon = 0
        fun write(delta: Int) {
            var v = if (delta < 0) (delta shl 1).inv() else delta shl 1
            while (v >= 0x20) { out.append(((0x20 or (v and 0x1f)) + 63).toChar()); v = v shr 5 }
            out.append((v + 63).toChar())
        }
        points.forEachIndexed { i, p ->
            if (p.newSegment && i > 0) { out.append(' '); lastLat = 0; lastLon = 0 }
            val lat = (p.lat * 1e5).roundToInt()
            val lon = (p.lon * 1e5).roundToInt()
            write(lat - lastLat); write(lon - lastLon)
            lastLat = lat; lastLon = lon
        }
        return out.toString()
    }

    fun decode(text: String): List<Point> = text.split(' ').filter { it.isNotEmpty() }.flatMap { part ->
        var i = 0
        var lat = 0
        var lon = 0
        fun read(): Int {
            var shift = 0
            var result = 0
            var b: Int
            do {
                if (i >= part.length) return 0
                b = part[i++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20)
            return if (result and 1 != 0) (result shr 1).inv() else result shr 1
        }
        buildList {
            while (i < part.length) {
                lat += read(); lon += read()
                add(Point(lat / 1e5, lon / 1e5, isEmpty()))
            }
        }
    }
}
