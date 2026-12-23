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
        assertEquals(12 * 6, mesh.faces.size)
        assertEquals(mesh.vertices.size, topology.vertexNeighbors.size)
        assert(mesh.faces.all { it.vertexIds.size == 3 || it.vertexIds.size == 4 })
    }

    @Test fun cylinderHasSideQuadsAndTriangularCaps() {
        val mesh = MeshPrimitiveFactory.create("Cylinder", segments = 16)
        assertEquals(18, mesh.vertices.size)
        assertEquals(16 * 3, mesh.faces.size)
        assertEquals(16 * 2, mesh.faces.count { it.vertexIds.size == 3 })
        assertEquals(16, mesh.faces.count { it.vertexIds.size == 4 })
    }
}
