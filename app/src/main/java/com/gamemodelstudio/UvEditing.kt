package com.gamemodelstudio

/** Non-destructive per-face UV island transforms. */
object UvEditing {
    fun setCorner(
        source: MeshData,
        faceId: Int,
        vertexId: Int,
        u: Float,
        v: Float
    ): MeshData {
        require(u.isFinite() && v.isFinite()) { "UV coordinates must be finite" }
        require(source.faces.any { it.id == faceId && vertexId in it.vertexIds }) {
            "Selected face corner was not found"
        }
        val mapped = if (source.cornerUvs.isEmpty()) MeshOperations.generatePlanarUvs(source) else source
        val keyExists = mapped.cornerUvs.any { it.faceId == faceId && it.vertexId == vertexId }
        require(keyExists) { "Selected face corner has no UV coordinates" }
        val updated = mapped.cornerUvs.map { uv ->
            if (uv.faceId == faceId && uv.vertexId == vertexId) {
                uv.copy(u = u.coerceIn(0f, 1f), v = v.coerceIn(0f, 1f))
            } else uv
        }
        return MeshData(mapped.vertices, mapped.faces, updated)
    }

    fun transformFace(
        source: MeshData,
        faceId: Int,
        scale: Float,
        offsetU: Float,
        offsetV: Float
    ): MeshData {
        require(scale.isFinite() && scale > 0f) { "UV scale must be finite and positive" }
        require(offsetU.isFinite() && offsetV.isFinite()) { "UV offsets must be finite" }
        require(source.faces.any { it.id == faceId }) { "Face $faceId was not found" }
        val mapped = if (source.cornerUvs.isEmpty()) MeshOperations.generatePlanarUvs(source) else source
        val faceUvs = mapped.cornerUvs.filter { it.faceId == faceId }
        require(faceUvs.isNotEmpty()) { "Selected face has no UV coordinates" }
        val centerU = faceUvs.map { it.u }.average().toFloat()
        val centerV = faceUvs.map { it.v }.average().toFloat()
        val transformed = mapped.cornerUvs.map { uv ->
            if (uv.faceId != faceId) uv else uv.copy(
                u = (centerU + (uv.u - centerU) * scale + offsetU).coerceIn(0f, 1f),
                v = (centerV + (uv.v - centerV) * scale + offsetV).coerceIn(0f, 1f)
            )
        }
        return MeshData(mapped.vertices, mapped.faces, transformed)
    }

    /** Packs per-face UV islands into the unit square, allowing 90-degree island rotation. */
    fun packIslands(source: MeshData, padding: Float = 0.004f): MeshData {
        require(padding.isFinite() && padding >= 0f && padding < 0.1f) {
            "UV packing padding must be between 0 and 0.1"
        }
        val mapped = if (source.cornerUvs.isEmpty()) MeshOperations.generatePlanarUvs(source) else source
        val islands = mapped.faces.mapNotNull { face ->
            val uvs = mapped.cornerUvs.filter { it.faceId == face.id }
            if (uvs.isEmpty()) null else IslandBounds(
                face.id,
                uvs.minOf { it.u }, uvs.minOf { it.v },
                uvs.maxOf { it.u }, uvs.maxOf { it.v }
            )
        }
        if (islands.isEmpty()) return mapped

        data class Placement(
            val island: IslandBounds,
            val x: Float,
            val y: Float,
            val rotated: Boolean
        )
        fun layout(scale: Float): List<Placement>? {
            val result = mutableListOf<Placement>()
            var x = 0f
            var y = 0f
            var rowHeight = 0f
            for (island in islands.sortedByDescending { (it.maxV - it.minV) * (it.maxU - it.minU) }) {
                val originalWidth = (island.maxU - island.minU) * scale
                val originalHeight = (island.maxV - island.minV) * scale
                val options = listOf(
                    Triple(originalWidth + padding, originalHeight + padding, false),
                    Triple(originalHeight + padding, originalWidth + padding, true)
                )
                var fitting = options.filter { (w, h, _) -> w <= 1f && h <= 1f && x + w <= 1f }
                if (fitting.isEmpty()) {
                    x = 0f
                    y += rowHeight
                    rowHeight = 0f
                    fitting = options.filter { (w, h, _) -> w <= 1f && h <= 1f && y + h <= 1f }
                }
                if (fitting.isEmpty()) return null
                val chosen = fitting.minBy { it.second }
                val width = chosen.first
                val height = chosen.second
                result += Placement(island, x + padding / 2f, y + padding / 2f, chosen.third)
                x += width
                rowHeight = maxOf(rowHeight, height)
            }
            return result
        }

        var low = 0f
        var high = 1f
        var best = layout(low) ?: throw IllegalArgumentException("Too many UV islands for the selected padding")
        repeat(40) {
            val mid = (low + high) / 2f
            val candidate = layout(mid)
            if (candidate != null) {
                low = mid
                best = candidate
            } else high = mid
        }
        val placements = best.associateBy { it.island.faceId }
        val packed = mapped.cornerUvs.map { uv ->
            val placement = placements[uv.faceId] ?: return@map uv
            val bounds = placement.island
            if (placement.rotated) {
                uv.copy(
                    u = placement.x + (bounds.maxV - uv.v) * low,
                    v = placement.y + (uv.u - bounds.minU) * low
                )
            } else {
                uv.copy(
                    u = placement.x + (uv.u - bounds.minU) * low,
                    v = placement.y + (uv.v - bounds.minV) * low
                )
            }
        }
        return MeshData(mapped.vertices, mapped.faces, packed)
    }

    private data class IslandBounds(
        val faceId: Int,
        val minU: Float,
        val minV: Float,
        val maxU: Float,
        val maxV: Float
    )

    fun translateFace(source: MeshData, faceId: Int, deltaU: Float, deltaV: Float): MeshData =
        translateFaces(source, setOf(faceId), deltaU, deltaV)

    /** Moves multiple UV islands by one shared offset, preserving their relative layout. */
    fun translateFaces(source: MeshData, faceIds: Set<Int>, deltaU: Float, deltaV: Float): MeshData {
        require(deltaU.isFinite() && deltaV.isFinite()) { "UV offsets must be finite" }
        require(faceIds.isNotEmpty()) { "Select at least one UV island" }
        val existingIds = source.faces.map { it.id }.toSet()
        require(faceIds.all { it in existingIds }) { "One or more selected faces were not found" }
        val mapped = if (source.cornerUvs.isEmpty()) MeshOperations.generatePlanarUvs(source) else source
        val selectedUvs = mapped.cornerUvs.filter { it.faceId in faceIds }
        require(selectedUvs.isNotEmpty()) { "Selected islands have no UV coordinates" }
        val minU = selectedUvs.minOf { it.u }
        val maxU = selectedUvs.maxOf { it.u }
        val minV = selectedUvs.minOf { it.v }
        val maxV = selectedUvs.maxOf { it.v }
        val safeU = deltaU.coerceIn(-minU, 1f - maxU)
        val safeV = deltaV.coerceIn(-minV, 1f - maxV)
        val transformed = mapped.cornerUvs.map { uv ->
            if (uv.faceId in faceIds) uv.copy(u = uv.u + safeU, v = uv.v + safeV) else uv
        }
        return MeshData(mapped.vertices, mapped.faces, transformed)
    }

    fun rotateFace(source: MeshData, faceId: Int, degrees: Float): MeshData {
        require(degrees.isFinite()) { "UV rotation must be finite" }
        require(source.faces.any { it.id == faceId }) { "Face $faceId was not found" }
        val mapped = if (source.cornerUvs.isEmpty()) MeshOperations.generatePlanarUvs(source) else source
        val faceUvs = mapped.cornerUvs.filter { it.faceId == faceId }
        require(faceUvs.isNotEmpty()) { "Selected face has no UV coordinates" }
        val centerU = faceUvs.map { it.u }.average().toFloat()
        val centerV = faceUvs.map { it.v }.average().toFloat()
        val radians = Math.toRadians(degrees.toDouble())
        val cosine = kotlin.math.cos(radians).toFloat()
        val sine = kotlin.math.sin(radians).toFloat()
        val transformed = mapped.cornerUvs.map { uv ->
            if (uv.faceId != faceId) uv else {
                val du = uv.u - centerU
                val dv = uv.v - centerV
                uv.copy(
                    u = (centerU + du * cosine - dv * sine).coerceIn(0f, 1f),
                    v = (centerV + du * sine + dv * cosine).coerceIn(0f, 1f)
                )
            }
        }
        return MeshData(mapped.vertices, mapped.faces, transformed)
    }
}
