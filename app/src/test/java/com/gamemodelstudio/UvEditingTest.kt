package com.gamemodelstudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class UvEditingTest {
    @Test fun transformsOnlySelectedFaceAndPreservesOtherIslands() {
        val source = MeshOperations.generatePlanarUvs(MeshPrimitiveFactory.create("Cube"))
        val beforeOther = source.cornerUvs.filter { it.faceId == 1 }
        val edited = UvEditing.transformFace(source, faceId = 0, scale = 0.5f, offsetU = 0.1f, offsetV = -0.1f)
        assertEquals(beforeOther, edited.cornerUvs.filter { it.faceId == 1 })
        assertNotEquals(source.cornerUvs.filter { it.faceId == 0 }, edited.cornerUvs.filter { it.faceId == 0 })
        assertEquals(source.faces.size, edited.faces.size)
        assertEquals(source.vertices.size, edited.vertices.size)
    }

    @Test fun generatesPlanarUvsBeforeEditingWhenMissing() {
        val source = MeshPrimitiveFactory.create("Cube")
        val edited = UvEditing.transformFace(source, faceId = 0, scale = 1f, offsetU = 0f, offsetV = 0f)
        assertEquals(source.faces.sumOf { it.vertexIds.size }, edited.cornerUvs.size)
    }

    @Test fun rejectsInvalidFaceAndNonFiniteValues() {
        val source = MeshPrimitiveFactory.create("Cube")
        assertThrows(IllegalArgumentException::class.java) {
            UvEditing.transformFace(source, 999, 1f, 0f, 0f)
        }
        assertThrows(IllegalArgumentException::class.java) {
            UvEditing.transformFace(source, 0, Float.NaN, 0f, 0f)
        }
    }
}
