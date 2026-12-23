package com.gamemodelstudio

/** Renderer-independent mesh representation with stable element IDs. */
data class MeshVec3(val x: Float, val y: Float, val z: Float)
data class MeshVertex(val id: Int, val position: MeshVec3)
data class MeshFace(val id: Int, val vertexIds: List<Int>)

data class MeshEdge private constructor(val firstVertexId: Int, val secondVertexId: Int) {
    companion object {
        fun of(a: Int, b: Int): MeshEdge {
            require(a != b) { "An edge cannot connect a vertex to itself" }
            return if (a < b) MeshEdge(a, b) else MeshEdge(b, a)
        }
    }
}

class MeshData(vertices: List<MeshVertex>, faces: List<MeshFace>) {
    val vertices: List<MeshVertex> = vertices.toList()
    val faces: List<MeshFace> = faces.map { it.copy(vertexIds = it.vertexIds.toList()) }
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