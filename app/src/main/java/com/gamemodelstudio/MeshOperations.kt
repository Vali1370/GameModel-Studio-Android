package com.gamemodelstudio

import kotlin.math.sqrt

/**
 * Pure polygon-mesh editing operations. Every operation returns a new validated MeshData
 * instance and leaves the source mesh untouched.
 */
object MeshOperations {
    /**
     * Creates independent planar UV islands for every polygon face.
     * Each face is projected along its dominant normal axis and normalized to [0, 1].
     */
    fun generatePlanarUvs(mesh: MeshData): MeshData {
        val byId = mesh.vertices.associateBy { it.id }
        val generated = mutableListOf<MeshCornerUv>()
        mesh.faces.forEach { face ->
            val points = face.vertexIds.map { byId.getValue(it).position }
            var nx = 0f; var ny = 0f; var nz = 0f
            points.indices.forEach { index ->
                val current = points[index]
                val next = points[(index + 1) % points.size]
                nx += (current.y - next.y) * (current.z + next.z)
                ny += (current.z - next.z) * (current.x + next.x)
                nz += (current.x - next.x) * (current.y + next.y)
            }
            val absX = kotlin.math.abs(nx)
            val absY = kotlin.math.abs(ny)
            val absZ = kotlin.math.abs(nz)
            val projected = points.map { point ->
                when {
                    absX >= absY && absX >= absZ -> point.y to point.z
                    absY >= absZ -> point.x to point.z
                    else -> point.x to point.y
                }
            }
            val minU = projected.minOf { it.first }
            val maxU = projected.maxOf { it.first }
            val minV = projected.minOf { it.second }
            val maxV = projected.maxOf { it.second }
            val spanU = (maxU - minU).coerceAtLeast(0.000001f)
            val spanV = (maxV - minV).coerceAtLeast(0.000001f)
            face.vertexIds.forEachIndexed { index, vertexId ->
                val point = projected[index]
                generated += MeshCornerUv(
                    face.id, vertexId,
                    ((point.first - minU) / spanU).coerceIn(0f, 1f),
                    ((point.second - minV) / spanV).coerceIn(0f, 1f)
                )
            }
        }
        return MeshData(mesh.vertices, mesh.faces, generated)
    }

    fun extrudeFace(mesh: MeshData, faceId: Int, distance: Float): MeshData {
        require(distance.isFinite() && distance != 0f) { "Extrusion distance must be finite and non-zero" }
        val face = mesh.faces.firstOrNull { it.id == faceId } ?: error("Face $faceId was not found")
        val byId = mesh.vertices.associateBy { it.id }
        val points = face.vertexIds.map { byId.getValue(it).position }
        val normal = faceNormal(points)
        val firstVertexId = (mesh.vertices.maxOfOrNull { it.id } ?: -1) + 1
        val firstFaceId = (mesh.faces.maxOfOrNull { it.id } ?: -1) + 1
        val topIds = face.vertexIds.mapIndexed { index, id -> firstVertexId + index }
        val addedVertices = points.mapIndexed { index, point ->
            val moved = MeshVec3(
                point.x + normal.x * distance,
                point.y + normal.y * distance,
                point.z + normal.z * distance
            )
            MeshVertex(topIds[index], moved)
        }
        val sideFaces = face.vertexIds.indices.map { index ->
            val next = (index + 1) % face.vertexIds.size
            MeshFace(firstFaceId + index, listOf(face.vertexIds[index], face.vertexIds[next], topIds[next], topIds[index]))
        }
        val topFace = MeshFace(firstFaceId + face.vertexIds.size, topIds)
        val remainingFaces = mesh.faces.filterNot { it.id == faceId }
        return MeshData(mesh.vertices + addedVertices, remainingFaces + sideFaces + topFace)
    }

    fun insetFace(mesh: MeshData, faceId: Int, amount: Float): MeshData {
        require(amount.isFinite() && amount > 0f && amount < 0.5f) { "Inset amount must be between 0 and 0.5" }
        val faceIndex = mesh.faces.indexOfFirst { it.id == faceId }
        require(faceIndex >= 0) { "Face $faceId was not found" }
        val face = mesh.faces[faceIndex]
        val byId = mesh.vertices.associateBy { it.id }
        val points = face.vertexIds.map { byId.getValue(it).position }
        val center = MeshVec3(
            points.map { it.x }.average().toFloat(),
            points.map { it.y }.average().toFloat(),
            points.map { it.z }.average().toFloat()
        )
        val firstVertexId = (mesh.vertices.maxOfOrNull { it.id } ?: -1) + 1
        val firstFaceId = (mesh.faces.maxOfOrNull { it.id } ?: -1) + 1
        val innerIds = points.indices.map { firstVertexId + it }
        val innerVertices = points.mapIndexed { index, point ->
            MeshVertex(innerIds[index], MeshVec3(
                center.x + (point.x - center.x) * (1f - 2f * amount),
                center.y + (point.y - center.y) * (1f - 2f * amount),
                center.z + (point.z - center.z) * (1f - 2f * amount)
            ))
        }
        val borderFaces = face.vertexIds.indices.map { index ->
            val next = (index + 1) % face.vertexIds.size
            MeshFace(firstFaceId + index, listOf(face.vertexIds[index], face.vertexIds[next], innerIds[next], innerIds[index]))
        }
        val updatedFaces = mesh.faces.toMutableList().apply {
            this[faceIndex] = face.copy(vertexIds = innerIds)
        }
        return MeshData(mesh.vertices + innerVertices, updatedFaces + borderFaces)
    }

    /** Chamfers a manifold edge by replacing it with a quad strip between its two adjacent faces. */
    fun bevelEdge(mesh: MeshData, edge: MeshEdge, amount: Float): MeshData {
        require(amount.isFinite() && amount > 0f && amount < 0.5f) { "Bevel amount must be between 0 and 0.5" }
        val adjacentFaces = MeshTopology(mesh).edgeToFaces[edge].orEmpty()
        require(adjacentFaces.size == 2) { "Bevel currently requires an edge shared by exactly two faces" }
        val byId = mesh.vertices.associateBy { it.id }
        val a = byId[edge.firstVertexId]?.position ?: error("Edge vertex was not found")
        val b = byId[edge.secondVertexId]?.position ?: error("Edge vertex was not found")
        val nextVertexId = (mesh.vertices.maxOfOrNull { it.id } ?: -1) + 1
        val nextFaceId = (mesh.faces.maxOfOrNull { it.id } ?: -1) + 1
        data class Side(val faceId: Int, val aId: Int, val bId: Int, val face: MeshFace)
        val sides = mutableListOf<Side>()
        val replacements = mutableMapOf<Int, MeshFace>()
        val newVertices = mutableListOf<MeshVertex>()
        adjacentFaces.sorted().forEachIndexed { sideIndex, adjacentId ->
            val face = mesh.faces.first { it.id == adjacentId }
            val ids = face.vertexIds
            val edgeIndex = ids.indices.firstOrNull { i ->
                val n = (i + 1) % ids.size
                (ids[i] == edge.firstVertexId && ids[n] == edge.secondVertexId) ||
                    (ids[i] == edge.secondVertexId && ids[n] == edge.firstVertexId)
            } ?: error("Adjacent face does not contain the selected edge")
            val nextIndex = (edgeIndex + 1) % ids.size
            val previousId = ids[(edgeIndex - 1 + ids.size) % ids.size]
            val afterId = ids[(nextIndex + 1) % ids.size]
            val forward = ids[edgeIndex] == edge.firstVertexId
            val aPoint = if (forward) lerp(a, byId.getValue(previousId).position, amount)
                else lerp(a, byId.getValue(afterId).position, amount)
            val bPoint = if (forward) lerp(b, byId.getValue(afterId).position, amount)
                else lerp(b, byId.getValue(previousId).position, amount)
            val aId = nextVertexId + sideIndex * 2
            val bId = aId + 1
            newVertices += MeshVertex(aId, aPoint)
            newVertices += MeshVertex(bId, bPoint)
            val rotatedIds = ids.drop(edgeIndex) + ids.take(edgeIndex)
            val replacement = if (forward) {
                listOf(aId, bId) + rotatedIds.drop(2)
            } else {
                listOf(bId, aId) + rotatedIds.drop(2)
            }
            replacements[face.id] = face.copy(vertexIds = replacement)
            sides += Side(face.id, aId, bId, face)
        }
        val bevelFace = MeshFace(nextFaceId, listOf(sides[0].aId, sides[0].bId, sides[1].bId, sides[1].aId))
        val updatedFaces = mesh.faces.map { replacements[it.id] ?: it }
        return MeshData(mesh.vertices + newVertices, updatedFaces + bevelFace)
    }


    /** Removes selected polygon faces and prunes vertices that are no longer referenced. */
    fun deleteFaces(mesh: MeshData, faceIds: Set<Int>): MeshData {
        require(faceIds.isNotEmpty()) { "Select at least one face to delete" }
        require(faceIds.all { id -> mesh.faces.any { it.id == id } }) { "One or more selected faces do not exist" }
        val remainingFaces = mesh.faces.filterNot { it.id in faceIds }
        val usedVertexIds = remainingFaces.flatMap { it.vertexIds }.toSet()
        val remainingVertices = mesh.vertices.filter { it.id in usedVertexIds }
        return MeshData(remainingVertices, remainingFaces)
    }

    /** Removes selected vertices and every face that depends on them, then prunes orphan vertices. */
    fun deleteVertices(mesh: MeshData, vertexIds: Set<Int>): MeshData {
        require(vertexIds.isNotEmpty()) { "Select at least one vertex to delete" }
        require(vertexIds.all { id -> mesh.vertices.any { it.id == id } }) {
            "One or more selected vertices do not exist"
        }
        val remainingFaces = mesh.faces.filterNot { face -> face.vertexIds.any { it in vertexIds } }
        val usedVertexIds = remainingFaces.flatMap { it.vertexIds }.toSet()
        val remainingVertices = mesh.vertices.filter { it.id in usedVertexIds }
        return MeshData(remainingVertices, remainingFaces)
    }

    /** Merges two or more vertices at their centroid, keeping the smallest selected ID. */
    fun mergeVertices(mesh: MeshData, vertexIds: Set<Int>): MeshData {
        require(vertexIds.size >= 2) { "Select at least two vertices to merge" }
        val selected = mesh.vertices.filter { it.id in vertexIds }
        require(selected.size == vertexIds.size) { "One or more selected vertices do not exist" }
        val survivorId = vertexIds.minOrNull()!!
        val center = MeshVec3(
            selected.map { it.position.x }.average().toFloat(),
            selected.map { it.position.y }.average().toFloat(),
            selected.map { it.position.z }.average().toFloat()
        )
        val remainingVertices = mesh.vertices.filter { it.id !in vertexIds || it.id == survivorId }
            .map { if (it.id == survivorId) it.copy(position = center) else it }
        val mergedFaces = mesh.faces.mapNotNull { face ->
            val collapsed = face.vertexIds.map { if (it in vertexIds) survivorId else it }
                .fold(mutableListOf<Int>()) { acc, id ->
                    if (acc.lastOrNull() != id) acc.add(id)
                    acc
                }.toMutableList()
            if (collapsed.size > 1 && collapsed.first() == collapsed.last()) collapsed.removeAt(collapsed.lastIndex)
            val unique = collapsed.distinct()
            if (unique.size < 3) null else face.copy(vertexIds = unique)
        }
        return MeshData(remainingVertices, mergedFaces)
    }

    private fun lerp(from: MeshVec3, to: MeshVec3, amount: Float) = MeshVec3(
        from.x + (to.x - from.x) * amount,
        from.y + (to.y - from.y) * amount,
        from.z + (to.z - from.z) * amount
    )

    private fun faceNormal(points: List<MeshVec3>): MeshVec3 {
        var x = 0f
        var y = 0f
        var z = 0f
        points.indices.forEach { index ->
            val current = points[index]
            val next = points[(index + 1) % points.size]
            x += (current.y - next.y) * (current.z + next.z)
            y += (current.z - next.z) * (current.x + next.x)
            z += (current.x - next.x) * (current.y + next.y)
        }
        val length = sqrt(x * x + y * y + z * z)
        require(length > 0.000001f) { "Cannot edit a degenerate face" }
        return MeshVec3(x / length, y / length, z / length)
    }
}
