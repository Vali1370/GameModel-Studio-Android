package com.gamemodelstudio

import kotlin.math.abs

data class MeshTriangle(val a: MeshVec3, val b: MeshVec3, val c: MeshVec3)

/**
 * Ear-clipping triangulation for simple polygon faces.
 * Projects the polygon onto the plane that drops its dominant normal axis,
 * preserving the original winding order in the returned triangles.
 */
object MeshTriangulator {
    private const val EPSILON = 0.000001f

    fun triangulate(face: MeshFace, verticesById: Map<Int, MeshVertex>): List<MeshTriangle> {
        if (face.vertexIds.size < 3) return emptyList()
        val points = face.vertexIds.map { id -> verticesById[id]?.position ?: return emptyList() }
        if (points.size == 3) return listOf(MeshTriangle(points[0], points[1], points[2]))

        var nx = 0f
        var ny = 0f
        var nz = 0f
        points.indices.forEach { index ->
            val current = points[index]
            val next = points[(index + 1) % points.size]
            nx += (current.y - next.y) * (current.z + next.z)
            ny += (current.z - next.z) * (current.x + next.x)
            nz += (current.x - next.x) * (current.y + next.y)
        }
        val ax = abs(nx); val ay = abs(ny); val az = abs(nz)
        if (maxOf(ax, ay, az) <= EPSILON) return emptyList()

        val projected = points.map { point ->
            when {
                ax >= ay && ax >= az -> Point2(point.y, point.z)
                ay >= az -> Point2(point.x, point.z)
                else -> Point2(point.x, point.y)
            }
        }
        val areaTwice = projected.indices.sumOf { index ->
            val current = projected[index]
            val next = projected[(index + 1) % projected.size]
            (current.x * next.y - next.x * current.y).toDouble()
        }.toFloat()
        if (abs(areaTwice) <= EPSILON) return emptyList()
        val winding = if (areaTwice > 0f) 1f else -1f

        val remaining = projected.indices.toMutableList()
        val triangles = mutableListOf<MeshTriangle>()
        var attempts = 0
        val maxAttempts = points.size * points.size
        while (remaining.size > 3 && attempts++ < maxAttempts) {
            var clipped = false
            for (i in remaining.indices) {
                val previous = remaining[(i - 1 + remaining.size) % remaining.size]
                val current = remaining[i]
                val next = remaining[(i + 1) % remaining.size]
                val turn = cross(projected[previous], projected[current], projected[next]) * winding
                if (turn <= EPSILON) {
                    if (abs(turn) <= EPSILON) {
                        remaining.removeAt(i)
                        clipped = true
                        break
                    }
                    continue
                }
                val containsOther = remaining.any { candidate ->
                    candidate != previous && candidate != current && candidate != next &&
                        pointInTriangle(projected[candidate], projected[previous], projected[current], projected[next], winding)
                }
                if (containsOther) continue
                triangles += MeshTriangle(points[previous], points[current], points[next])
                remaining.removeAt(i)
                clipped = true
                break
            }
            if (!clipped) return emptyList()
        }
        if (remaining.size == 3) {
            val a = remaining[0]; val b = remaining[1]; val c = remaining[2]
            if (abs(cross(projected[a], projected[b], projected[c])) > EPSILON) {
                triangles += MeshTriangle(points[a], points[b], points[c])
            }
        }
        return triangles
    }

    private data class Point2(val x: Float, val y: Float)

    private fun cross(a: Point2, b: Point2, c: Point2): Float =
        (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x)

    private fun pointInTriangle(
        point: Point2, a: Point2, b: Point2, c: Point2, winding: Float
    ): Boolean {
        val ab = cross(a, b, point) * winding
        val bc = cross(b, c, point) * winding
        val ca = cross(c, a, point) * winding
        // A vertex exactly on an ear boundary must not block clipping:
        // concave polygons often place a reflex vertex on a candidate diagonal.
        return ab > EPSILON && bc > EPSILON && ca > EPSILON
    }
}
