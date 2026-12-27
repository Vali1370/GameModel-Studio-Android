package com.gamemodelstudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MeshTopologyTest {
    private fun quadMesh() = MeshData(
        listOf(
            MeshVertex(10, MeshVec3(0f, 0f, 0f)),
            MeshVertex(20, MeshVec3(1f, 0f, 0f)),
            MeshVertex(30, MeshVec3(1f, 1f, 0f)),
            MeshVertex(40, MeshVec3(0f, 1f, 0f))
        ),
        listOf(MeshFace(7, listOf(10, 20, 30, 40)))
    )

    @Test fun quadProducesFourEdgesAndCorrectAdjacency() {
        val topology = MeshTopology(quadMesh())
        assertEquals(4, topology.edges.size)
        assertEquals(setOf(20, 40), topology.vertexNeighbors.getValue(10))
        assertEquals(setOf(7), topology.vertexToFaces.getValue(30))
        assertEquals(setOf(7), topology.edgeToFaces.getValue(MeshEdge.of(40, 30)))
    }

    @Test fun adjacentFacesShareOneUndirectedEdge() {
        val mesh = MeshData(
            listOf(
                MeshVertex(1, MeshVec3(0f, 0f, 0f)), MeshVertex(2, MeshVec3(1f, 0f, 0f)),
                MeshVertex(3, MeshVec3(1f, 1f, 0f)), MeshVertex(4, MeshVec3(0f, 1f, 0f))
            ),
            listOf(MeshFace(1, listOf(1, 2, 3)), MeshFace(2, listOf(1, 3, 4)))
        )
        val topology = MeshTopology(mesh)
        assertEquals(5, topology.edges.size)
        assertEquals(setOf(1, 2), topology.edgeToFaces.getValue(MeshEdge.of(1, 3)))
    }

    @Test fun cornerUvAllowsDifferentCoordinatesForSharedVertexAcrossFaces() {
        val mesh = MeshData(
            listOf(MeshVertex(1, MeshVec3(0f,0f,0f)), MeshVertex(2, MeshVec3(1f,0f,0f)),
                MeshVertex(3, MeshVec3(1f,1f,0f)), MeshVertex(4, MeshVec3(0f,1f,0f))),
            listOf(MeshFace(10, listOf(1,2,3)), MeshFace(11, listOf(1,3,4))),
            listOf(MeshCornerUv(10, 1, 0f, 0f), MeshCornerUv(11, 1, 0.5f, 0.5f))
        )
        assertEquals(2, mesh.cornerUvs.count { it.vertexId == 1 })
    }

    @Test fun invalidCornerUvReferencesAreRejected() {
        val vertices = listOf(MeshVertex(1, MeshVec3(0f,0f,0f)), MeshVertex(2, MeshVec3(1f,0f,0f)),
            MeshVertex(3, MeshVec3(0f,1f,0f)))
        val faces = listOf(MeshFace(7, listOf(1,2,3)))
        assertThrows(IllegalArgumentException::class.java) {
            MeshData(vertices, faces, listOf(MeshCornerUv(99, 1, 0f, 0f)))
        }
        assertThrows(IllegalArgumentException::class.java) {
            MeshData(vertices, faces, listOf(MeshCornerUv(7, 1, Float.NaN, 0f)))
        }
    }

    @Test fun missingVertexReferenceIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            MeshData(listOf(MeshVertex(1, MeshVec3(0f, 0f, 0f))), listOf(MeshFace(1, listOf(1, 2, 3))))
        }
    }
}

class MeshPrimitiveFactoryTest {
    @Test fun cubeHasEightVerticesSixPolygonFacesAndTwelveEdges() {
        val mesh = MeshPrimitiveFactory.create("Cube")
        assertEquals(8, mesh.vertices.size)
        assertEquals(6, mesh.faces.size)
        assertEquals(12, MeshTopology(mesh).edges.size)
        assertEquals(4, mesh.faces.first().vertexIds.size)
    }

    @Test fun sphereTopologyContainsOnlyValidReferences() {
        val mesh = MeshPrimitiveFactory.create("Sphere", segments = 12, rings = 8)
        val topology = MeshTopology(mesh)
        assertEquals(12 * 8, mesh.faces.size)
        assertEquals(mesh.vertices.size, topology.vertexNeighbors.size)
        assert(mesh.faces.all { it.vertexIds.size == 3 || it.vertexIds.size == 4 })
    }

    @Test fun cylinderHasSideQuadsAndTriangularCaps() {
        val mesh = MeshPrimitiveFactory.create("Cylinder", segments = 16)
        assertEquals(34, mesh.vertices.size)
        assertEquals(16 * 3, mesh.faces.size)
        assertEquals(16 * 2, mesh.faces.count { it.vertexIds.size == 3 })
        assertEquals(16, mesh.faces.count { it.vertexIds.size == 4 })
    }
}


class MeshOperationsTest {
    @Test fun extrudeFaceAddsTopAndSideFacesWithoutMutatingSource() {
        val source = MeshPrimitiveFactory.create("Cube")
        val edited = MeshOperations.extrudeFace(source, faceId = 0, distance = 0.5f)
        assertEquals(8, source.vertices.size)
        assertEquals(12, edited.vertices.size)
        assertEquals(10, edited.faces.size)
        assertEquals(5, edited.faces.count { it.vertexIds.size == 4 && it.id >= 6 })
        assertEquals(4, edited.faces.last().vertexIds.size)
        MeshTopology(edited)
    }

    @Test fun insetFaceCreatesInnerFaceAndBorderQuads() {
        val source = MeshPrimitiveFactory.create("Cube")
        val edited = MeshOperations.insetFace(source, faceId = 0, amount = 0.2f)
        assertEquals(12, edited.vertices.size)
        assertEquals(10, edited.faces.size)
        assertEquals(4, edited.faces.count { it.id >= 6 })
        assertEquals(4, edited.faces.first { it.id == 0 }.vertexIds.size)
        MeshTopology(edited)
    }

    @Test fun bevelManifoldCubeEdgeCreatesChamferStrip() {
        val source = MeshPrimitiveFactory.create("Cube")
        val edited = MeshOperations.bevelEdge(source, MeshEdge.of(0, 3), amount = 0.15f)
        assertEquals(12, edited.vertices.size)
        assertEquals(7, edited.faces.size)
        assertEquals(4, edited.faces.last().vertexIds.size)
        MeshTopology(edited)
    }

    @Test fun deletingFaceRemovesFaceAndPrunesOnlyUnusedVertices() {
        val source = MeshPrimitiveFactory.create("Cube")
        val edited = MeshOperations.deleteFaces(source, setOf(0))
        assertEquals(5, edited.faces.size)
        assertEquals(8, edited.vertices.size)
        assert(edited.faces.none { it.id == 0 })
        MeshTopology(edited)
    }

    @Test fun deletingAllFacesProducesValidEmptyTopology() {
        val source = MeshPrimitiveFactory.create("Cube")
        val edited = MeshOperations.deleteFaces(source, source.faces.map { it.id }.toSet())
        assertEquals(0, edited.faces.size)
        assertEquals(0, edited.vertices.size)
        assertEquals(0, MeshTopology(edited).edges.size)
    }

    @Test fun deletingVerticesRemovesIncidentFacesAndPrunesUnusedVertices() {
        val source = MeshPrimitiveFactory.create("Cube")
        val selected = setOf(0, 1)
        val edited = MeshOperations.deleteVertices(source, selected)
        assert(edited.vertices.none { it.id in selected })
        assert(edited.faces.all { face -> face.vertexIds.none { it in selected } })
        assert(edited.vertices.map { it.id }.toSet() == edited.faces.flatMap { it.vertexIds }.toSet())
        assert(edited.faces.size < source.faces.size)
        MeshTopology(edited)
    }

    @Test fun deletingLastVertexSelectionIsRejectedWhenEmpty() {
        val source = MeshPrimitiveFactory.create("Cube")
        assertThrows(IllegalArgumentException::class.java) {
            MeshOperations.deleteVertices(source, emptySet())
        }
    }

    @Test fun mergeVerticesKeepsStableSurvivorAndValidFaces() {
        val source = MeshPrimitiveFactory.create("Cube")
        val edited = MeshOperations.mergeVertices(source, setOf(0, 1))
        assertEquals(7, edited.vertices.size)
        assertEquals(0, edited.vertices.first().id)
        assertEquals(6, edited.faces.size)
        MeshTopology(edited)
    }
}

class MeshPlanarUvTest {
    @Test fun planarUvGenerationCreatesNormalizedIndependentIslandForEveryFace() {
        val source = MeshPrimitiveFactory.create("Cube")
        val mapped = MeshOperations.generatePlanarUvs(source)
        assertEquals(source.faces.sumOf { it.vertexIds.size }, mapped.cornerUvs.size)
        mapped.faces.forEach { face ->
            val uvs = mapped.cornerUvs.filter { it.faceId == face.id }
            assertEquals(face.vertexIds.size, uvs.size)
            assertEquals(0f, uvs.minOf { it.u }, 0.0001f)
            assertEquals(1f, uvs.maxOf { it.u }, 0.0001f)
            assertEquals(0f, uvs.minOf { it.v }, 0.0001f)
            assertEquals(1f, uvs.maxOf { it.v }, 0.0001f)
        }
        assertEquals(0, source.cornerUvs.size)
    }

    @Test fun planarUvGenerationHandlesTriangleAndDegenerateProjectionSafely() {
        val mesh = MeshData(
            listOf(MeshVertex(1, MeshVec3(0f,0f,0f)), MeshVertex(2, MeshVec3(1f,0f,0f)),
                MeshVertex(3, MeshVec3(2f,0f,0f))),
            listOf(MeshFace(5, listOf(1,2,3)))
        )
        val mapped = MeshOperations.generatePlanarUvs(mesh)
        assertEquals(3, mapped.cornerUvs.size)
        assert(mapped.cornerUvs.all { it.u.isFinite() && it.v.isFinite() })
    }
}

class MeshTriangulatorTest {
    private fun polygon(points: List<MeshVec3>, reverse: Boolean = false): Pair<MeshFace, Map<Int, MeshVertex>> {
        val ids = points.indices.map { it + 1 }.let { if (reverse) it.reversed() else it }
        val vertices = points.mapIndexed { index, point -> MeshVertex(index + 1, point) }.associateBy { it.id }
        return MeshFace(1, ids) to vertices
    }

    private fun triangleArea2D(triangle: MeshTriangle): Float {
        val abx = triangle.b.x - triangle.a.x
        val aby = triangle.b.y - triangle.a.y
        val acx = triangle.c.x - triangle.a.x
        val acy = triangle.c.y - triangle.a.y
        return kotlin.math.abs(abx * acy - aby * acx) * 0.5f
    }

    @Test fun concavePolygonIsTriangulatedWithoutAreaLoss() {
        val (face, vertices) = polygon(listOf(
            MeshVec3(0f, 0f, 0f), MeshVec3(2f, 0f, 0f),
            MeshVec3(2f, 2f, 0f), MeshVec3(1f, 1f, 0f),
            MeshVec3(0f, 2f, 0f)
        ))
        val triangles = MeshTriangulator.triangulate(face, vertices)
        assert(triangles.size >= 2)
        assertEquals(3f, triangles.sumOf { triangleArea2D(it).toDouble() }.toFloat(), 0.0001f)
    }

    @Test fun reversedWindingStillTriangulatesConcavePolygon() {
        val (face, vertices) = polygon(listOf(
            MeshVec3(0f, 0f, 0f), MeshVec3(2f, 0f, 0f),
            MeshVec3(2f, 2f, 0f), MeshVec3(1f, 1f, 0f),
            MeshVec3(0f, 2f, 0f)
        ), reverse = true)
        val triangles = MeshTriangulator.triangulate(face, vertices)
        assert(triangles.size >= 2)
        assertEquals(3f, triangles.sumOf { triangleArea2D(it).toDouble() }.toFloat(), 0.0001f)
    }

    @Test fun convexQuadProducesTwoTriangles() {
        val (face, vertices) = polygon(listOf(
            MeshVec3(0f, 0f, 0f), MeshVec3(1f, 0f, 0f),
            MeshVec3(1f, 1f, 0f), MeshVec3(0f, 1f, 0f)
        ))
        assertEquals(2, MeshTriangulator.triangulate(face, vertices).size)
    }
}
