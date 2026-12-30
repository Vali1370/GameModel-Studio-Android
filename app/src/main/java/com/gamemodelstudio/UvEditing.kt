package com.gamemodelstudio

/** Non-destructive per-face UV island transforms. */
object UvEditing {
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
}
