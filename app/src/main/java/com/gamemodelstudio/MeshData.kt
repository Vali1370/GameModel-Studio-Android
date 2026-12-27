package com.gamemodelstudio

/** Renderer-independent mesh representation with stable element IDs. */
data class MeshVec3(val x: Float, val y: Float, val z: Float)
data class MeshVertex(val id: Int, val position: MeshVec3)
data class MeshFace(val id: Int, val vertexIds: List<Int>)

/** Per-face-corner UVs allow shared vertices to use different coordinates at texture seams. */
data class MeshCornerUv(val faceId: Int, val vertexId: Int, val u: Float, val v: Float)

data class MeshEdge private constructor(val firstVertexId: Int, val secondVertexId: Int) {
    companion object {
        fun of(a: Int, b: Int): MeshEdge {
            require(a != b) { "An edge cannot connect a vertex to itself" }
            return if (a < b) MeshEdge(a, b) else MeshEdge(b, a)
        }
    }
}

class MeshData(
    vertices: List<MeshVertex>,
    faces: List<MeshFace>,
    cornerUvs: List<MeshCornerUv> = emptyList()
) {
    val vertices: List<MeshVertex> = vertices.toList()
    val faces: List<MeshFace> = faces.map { it.copy(vertexIds = it.vertexIds.toList()) }
    val cornerUvs: List<MeshCornerUv> = cornerUvs.toList()
    private val vertexIds: Set<Int>

    init {
        require(this.vertices.map { it.id }.distinct().size == this.vertices.size) { "Vertex IDs must be unique" }
        require(this.faces.map { it.id }.distinct().size == this.faces.size) { "Face IDs must be unique" }
        vertexIds = this.vertices.map { it.id }.toSet()
        this.faces.forEach { face ->
            require(face.vertexIds.size >= 3) { "A face must contain at least three vertices" }
            require(face.vertexIds.distinct().size == face.vertexIds.size) { "A face cannot repeat a vertex" }
            require(face.vertexIds.all { it in vertexIds }) { "Face references a missing vertex" }
        }
        val facesById = this.faces.associateBy { it.id }
        require(this.cornerUvs.map { it.faceId to it.vertexId }.distinct().size == this.cornerUvs.size) {
            "A face corner can have only one UV coordinate"
        }
        this.cornerUvs.forEach { uv ->
            val face = facesById[uv.faceId] ?: throw IllegalArgumentException("UV references a missing face")
            require(uv.vertexId in face.vertexIds) { "UV vertex is not a corner of its face" }
            require(uv.u.isFinite() && uv.v.isFinite()) { "UV coordinates must be finite" }
        }
    }
}

class MeshTopology(mesh: MeshData) {
    val edges: Set<MeshEdge>
    val vertexToFaces: Map<Int, Set<Int>>
    val edgeToFaces: Map<MeshEdge, Set<Int>>
    val vertexNeighbors: Map<Int, Set<Int>>

    init {
        val mutableEdges = linkedSetOf<MeshEdge>()
        val vertexFaces = mesh.vertices.associate { it.id to linkedSetOf<Int>() }
        val edgeFaces = linkedMapOf<MeshEdge, MutableSet<Int>>()
        val neighbors = mesh.vertices.associate { it.id to linkedSetOf<Int>() }
        mesh.faces.forEach { face ->
            val ids = face.vertexIds
            ids.forEach { id -> vertexFaces.getValue(id).add(face.id) }
            ids.indices.forEach { index ->
                val a = ids[index]
                val b = ids[(index + 1) % ids.size]
                val edge = MeshEdge.of(a, b)
                mutableEdges.add(edge)
                edgeFaces.getOrPut(edge) { linkedSetOf() }.add(face.id)
                neighbors.getValue(a).add(b)
                neighbors.getValue(b).add(a)
            }
        }
        edges = mutableEdges.toSet()
        vertexToFaces = vertexFaces.mapValues { it.value.toSet() }
        edgeToFaces = edgeFaces.mapValues { it.value.toSet() }
        vertexNeighbors = neighbors.mapValues { it.value.toSet() }
    }
}

/** Creates editable polygon topology for the same primitive families shown by the viewport. */
object MeshPrimitiveFactory {
    fun create(shape: String, segments: Int = 24, rings: Int = 12): MeshData {
        return when (shape.lowercase()) {
            "sphere" -> sphere(segments.coerceAtLeast(6), rings.coerceAtLeast(4))
            "cylinder" -> cylinder(segments.coerceAtLeast(6))
            else -> cube()
        }
    }

    private fun cube(): MeshData {
        val p = listOf(
            MeshVec3(-1f,-1f,-1f), MeshVec3(1f,-1f,-1f),
            MeshVec3(1f,1f,-1f), MeshVec3(-1f,1f,-1f),
            MeshVec3(-1f,-1f,1f), MeshVec3(1f,-1f,1f),
            MeshVec3(1f,1f,1f), MeshVec3(-1f,1f,1f)
        )
        val faces = listOf(
            listOf(0,3,2,1), listOf(4,5,6,7),
            listOf(0,1,5,4), listOf(3,7,6,2),
            listOf(0,4,7,3), listOf(1,2,6,5)
        )
        return MeshData(p.mapIndexed { i, v -> MeshVertex(i, v) },
            faces.mapIndexed { i, ids -> MeshFace(i, ids) })
    }

    private fun sphere(segments: Int, rings: Int): MeshData {
        val vertices = mutableListOf<MeshVertex>()
        val faces = mutableListOf<MeshFace>()
        vertices.add(MeshVertex(0, MeshVec3(0f, 1f, 0f)))
        for (r in 1 until rings) {
            val phi = Math.PI * r / rings
            for (s in 0 until segments) {
                val theta = 2.0 * Math.PI * s / segments
                vertices.add(MeshVertex(vertices.size, MeshVec3(
                    (kotlin.math.sin(phi) * kotlin.math.cos(theta)).toFloat(),
                    kotlin.math.cos(phi).toFloat(),
                    (kotlin.math.sin(phi) * kotlin.math.sin(theta)).toFloat()
                )))
            }
        }
        val bottomId = vertices.size
        vertices.add(MeshVertex(bottomId, MeshVec3(0f, -1f, 0f)))
        for (s in 0 until segments) {
            val next = (s + 1) % segments
            faces.add(MeshFace(faces.size, listOf(0, 1 + s, 1 + next)))
        }
        for (r in 0 until rings - 2) {
            val rowA = 1 + r * segments
            val rowB = rowA + segments
            for (s in 0 until segments) {
                val next = (s + 1) % segments
                val a = rowA + s
                val b = rowA + next
                val c = rowB + next
                val d = rowB + s
                faces.add(MeshFace(faces.size, listOf(a, d, c, b)))
            }
        }
        val lastRow = 1 + (rings - 2) * segments
        for (s in 0 until segments) {
            val next = (s + 1) % segments
            faces.add(MeshFace(faces.size, listOf(bottomId, lastRow + next, lastRow + s)))
        }
        return MeshData(vertices, faces)
    }

    private fun cylinder(segments: Int): MeshData {
        val vertices = mutableListOf<MeshVertex>()
        for (y in listOf(-1f, 1f)) {
            for (s in 0 until segments) {
                val angle = 2.0 * Math.PI * s / segments
                vertices.add(MeshVertex(vertices.size, MeshVec3(
                    kotlin.math.cos(angle).toFloat(), y, kotlin.math.sin(angle).toFloat()
                )))
            }
        }
        val bottomCenter = vertices.size
        vertices.add(MeshVertex(bottomCenter, MeshVec3(0f, -1f, 0f)))
        val topCenter = vertices.size
        vertices.add(MeshVertex(topCenter, MeshVec3(0f, 1f, 0f)))
        val faces = mutableListOf<MeshFace>()
        for (s in 0 until segments) {
            val next = (s + 1) % segments
            faces.add(MeshFace(faces.size, listOf(s, next, segments + next, segments + s)))
            faces.add(MeshFace(faces.size, listOf(bottomCenter, next, s)))
            faces.add(MeshFace(faces.size, listOf(topCenter, segments + s, segments + next)))
        }
        return MeshData(vertices, faces)
    }
}
