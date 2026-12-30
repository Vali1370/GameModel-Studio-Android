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
