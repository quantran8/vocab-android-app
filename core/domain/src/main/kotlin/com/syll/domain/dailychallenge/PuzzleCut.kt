package com.syll.domain.dailychallenge

import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin

/**
 * iOS `PuzzleCut`: how a square picture is cut into 5, 8, 10 or 15 jigsaw pieces. The four cuts serve every picture.
 * Pieces are numbered from 0, left to right, top to bottom. Pure geometry: the view turns [Piece.start] and
 * [Piece.curves] into a path (every segment is a cubic Bézier; straight lines have their ends as control points).
 */
class PuzzleCut private constructor(knob: Double, rows: List<List<Double>>, seed: Int) {
    data class Point(val x: Double, val y: Double)

    data class Rect(val x: Double, val y: Double, val width: Double, val height: Double) {
        val maxX: Double get() = x + width
        val maxY: Double get() = y + height
    }

    data class Curve(val control1: Point, val control2: Point, val end: Point) {
        companion object {
            fun line(from: Point, to: Point) = Curve(from, to, to)
        }
    }

    class Piece(
        val id: Int,
        /** In picture units: the picture is [SIDE] wide. */
        val start: Point,
        val curves: List<Curve>,
        /** Of the piece's own cell, knobs left out. */
        val center: Point,
    ) {
        /** The outline flattened into a polygon, for hit tests and bounds. */
        val polygon: List<Point> by lazy {
            val points = mutableListOf(start)
            var from = start
            for (curve in curves) {
                for (step in 1..FLATTEN_STEPS) {
                    val t = step.toDouble() / FLATTEN_STEPS
                    points += cubic(from, curve, t)
                }
                from = curve.end
            }
            points
        }

        /** Around the outline, knobs included. */
        val box: Rect by lazy {
            val xs = polygon.map { it.x }
            val ys = polygon.map { it.y }
            Rect(xs.min(), ys.min(), xs.max() - xs.min(), ys.max() - ys.min())
        }

        /** Even-odd point in polygon. */
        fun contains(point: Point): Boolean {
            var inside = false
            var j = polygon.size - 1
            for (i in polygon.indices) {
                val a = polygon[i]
                val b = polygon[j]
                if ((a.y > point.y) != (b.y > point.y) && point.x < (b.x - a.x) * (point.y - a.y) / (b.y - a.y) + a.x) inside = !inside
                j = i
            }
            return inside
        }

        private companion object {
            const val FLATTEN_STEPS = 12

            fun cubic(from: Point, curve: Curve, t: Double): Point {
                val u = 1 - t
                val a = u * u * u
                val b = 3 * u * u * t
                val c = 3 * u * t * t
                val d = t * t * t
                return Point(
                    a * from.x + b * curve.control1.x + c * curve.control2.x + d * curve.end.x,
                    a * from.y + b * curve.control1.y + c * curve.control2.y + d * curve.end.y,
                )
            }
        }
    }

    val pieces: List<Piece>

    /** The empty place a dropped piece is nearest to, if it is near enough to mean one. */
    fun place(nearest: Point, placed: List<Int>): Int? = pieces
        .filter { it.id !in placed }
        .map { it.id to hypot(it.center.x - nearest.x, it.center.y - nearest.y) }
        .minByOrNull { it.second }
        ?.takeIf { it.second < SIDE * 0.14 }
        ?.first

    init {
        val height = SIDE / rows.size
        // Column borders of each row, from 0 to the picture's width.
        val borders = rows.map { widths ->
            var x = 0.0
            val inner = widths.dropLast(1).map { width -> x += width * SIDE; x }
            listOf(0.0) + inner + listOf(SIDE)
        }
        var nextSeed = seed

        class Span(val from: Double, val to: Double, val edge: Edge)

        // Horizontal edges, cut wherever a column above or below ends, so both neighbours share each one.
        val across = (0..rows.size).map { row ->
            val isOuter = row == 0 || row == rows.size
            val cuts = if (isOuter) borders[if (row == 0) 0 else row - 1] else (borders[row - 1] + borders[row]).toSet().sorted()
            val y = row * height
            cuts.zipWithNext().map { (from, to) ->
                nextSeed += 1
                Span(from, to, Edge.make(Point(from, y), Point(to, y), if (isOuter) 0.0 else knob, nextSeed))
            }
        }
        val down = borders.mapIndexed { row, xs ->
            xs.mapIndexed { column, x ->
                nextSeed += 1
                val isOuter = column == 0 || column == xs.size - 1
                Edge.make(Point(x, row * height), Point(x, (row + 1) * height), if (isOuter) 0.0 else knob, nextSeed)
            }
        }
        val result = mutableListOf<Piece>()
        borders.forEachIndexed { row, xs ->
            for (column in 0 until xs.size - 1) {
                val left = xs[column]
                val right = xs[column + 1]
                fun edges(border: Int) = across[border].filter { it.from >= left - 0.01 && it.to <= right + 0.01 }.map { it.edge }
                val outline = edges(row) + listOf(down[row][column + 1]) + edges(row + 1).reversed().map { it.reversed } +
                    listOf(down[row][column].reversed)
                result += Piece(
                    id = result.size,
                    start = outline[0].start,
                    curves = outline.flatMap { it.curves },
                    center = Point((left + right) / 2, (row + 0.5) * height),
                )
            }
        }
        pieces = result
    }

    /** One side of a piece: straight, or with a knob that points to either side. */
    private class Edge(val start: Point, val curves: List<Curve>) {
        /** The same line, walked the other way by the neighbour. */
        val reversed: Edge
            get() {
                val starts = listOf(start) + curves.dropLast(1).map { it.end }
                return Edge(curves.last().end, curves.zip(starts).map { (curve, from) -> Curve(curve.control2, curve.control1, from) }.reversed())
            }

        companion object {
            fun make(from: Point, to: Point, knob: Double, seed: Int): Edge {
                val length = hypot(to.x - from.x, to.y - from.y)
                // Too short for a knob.
                if (knob <= 0 || length < knob * 3.6) return Edge(from, listOf(Curve.line(from, to)))
                val ux = (to.x - from.x) / length
                val uy = (to.y - from.y) / length
                // Fixed noise: the cut is the same on every device and every launch.
                fun noise(k: Double): Double {
                    val value = sin(seed * 12.9898 + k * 78.233) * 43758.5453
                    return value - floor(value)
                }
                val side = if (noise(1.0) < 0.5) -1.0 else 1.0
                val middle = length * (0.42 + noise(2.0) * 0.16)
                /** `along` from the knob's middle and `out` from the edge, both in knob sizes. */
                fun point(along: Double, out: Double): Point {
                    val u = middle + along * knob
                    val v = out * knob * side
                    return Point(from.x + ux * u - uy * v, from.y + uy * u + ux * v)
                }
                return Edge(
                    from,
                    listOf(
                        Curve.line(from, point(-0.62, 0.0)),
                        Curve(point(-0.3, 0.0), point(-0.34, 0.3), point(-0.55, 0.62)),
                        Curve(point(-0.98, 1.12), point(-0.6, 1.72), point(0.0, 1.72)),
                        Curve(point(0.6, 1.72), point(0.98, 1.12), point(0.55, 0.62)),
                        Curve(point(0.34, 0.3), point(0.3, 0.0), point(0.62, 0.0)),
                        Curve.line(point(0.62, 0.0), to),
                    ),
                )
            }
        }
    }

    companion object {
        const val SIDE = 220.0
        val counts = listOf(5, 8, 10, 15)

        private val all: Map<Int, PuzzleCut> by lazy {
            mapOf(
                5 to PuzzleCut(12.0, listOf(listOf(0.46, 0.54), listOf(0.36, 0.3, 0.34)), 5),
                8 to PuzzleCut(9.5, listOf(listOf(0.3, 0.36, 0.34), listOf(0.46, 0.54), listOf(0.34, 0.3, 0.36)), 8),
                10 to PuzzleCut(8.5, listOf(listOf(0.3, 0.36, 0.34), listOf(0.27, 0.24, 0.23, 0.26), listOf(0.36, 0.3, 0.34)), 10),
                15 to PuzzleCut(
                    7.0,
                    listOf(listOf(0.27, 0.22, 0.23, 0.28), listOf(0.36, 0.3, 0.34), listOf(0.25, 0.27, 0.22, 0.26), listOf(0.22, 0.28, 0.26, 0.24)),
                    15,
                ),
            )
        }

        fun cut(count: Int): PuzzleCut = all[count] ?: error("No cut into $count pieces")
    }
}
