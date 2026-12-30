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

    @Test fun editsOnlyOneCornerAndPreservesOtherFaceIslands() {
        val source = MeshOperations.generatePlanarUvs(MeshPrimitiveFactory.create("Cube"))
        val target = source.cornerUvs.first { it.faceId == 0 }
        val beforeOtherFaces = source.cornerUvs.filter { it.faceId != 0 }
        val beforeOtherCorners = source.cornerUvs.filterNot {
            it.faceId == target.faceId && it.vertexId == target.vertexId
        }
        val edited = UvEditing.setCorner(source, target.faceId, target.vertexId, 0.23f, 0.71f)
        val changed = edited.cornerUvs.first {
            it.faceId == target.faceId && it.vertexId == target.vertexId
        }
        assertEquals(0.23f, changed.u, 0.0001f)
        assertEquals(0.71f, changed.v, 0.0001f)
        assertEquals(beforeOtherFaces, edited.cornerUvs.filter { it.faceId != 0 })
        assertEquals(beforeOtherCorners, edited.cornerUvs.filterNot {
            it.faceId == target.faceId && it.vertexId == target.vertexId
        })
    }

    @Test fun clampsDraggedCornerToUvSquare() {
        val source = MeshOperations.generatePlanarUvs(MeshPrimitiveFactory.create("Cube"))
        val target = source.cornerUvs.first()
        val edited = UvEditing.setCorner(source, target.faceId, target.vertexId, -2f, 3f)
        val changed = edited.cornerUvs.first {
            it.faceId == target.faceId && it.vertexId == target.vertexId
        }
        assertEquals(0f, changed.u, 0f)
        assertEquals(1f, changed.v, 0f)
    }

    @Test fun rejectsMissingCornerAndNonFiniteCoordinates() {
        val source = MeshOperations.generatePlanarUvs(MeshPrimitiveFactory.create("Cube"))
        assertThrows(IllegalArgumentException::class.java) {
            UvEditing.setCorner(source, 999, 999, 0.5f, 0.5f)
        }
        val target = source.cornerUvs.first()
        assertThrows(IllegalArgumentException::class.java) {
            UvEditing.setCorner(source, target.faceId, target.vertexId, Float.NaN, 0.5f)
        }
    }

    @Test fun translatesOnlySelectedIslandAndKeepsItsShapeInsideUvSquare() {
        val planar = MeshOperations.generatePlanarUvs(MeshPrimitiveFactory.create("Cube"))
        // Pack first so the test island has room to move inside the UV square.
        val source = UvEditing.packIslands(planar, padding = 0.01f)
        val other = source.cornerUvs.filter { it.faceId != 0 }
        val before = source.cornerUvs.filter { it.faceId == 0 }
        val minU = before.minOf { it.u }
        val maxU = before.maxOf { it.u }
        val minV = before.minOf { it.v }
        val expectedU = minOf(0.12f, 1f - maxU)
        val expectedV = maxOf(-0.08f, -minV)
        val moved = UvEditing.translateFace(source, 0, 0.12f, -0.08f)
        val after = moved.cornerUvs.filter { it.faceId == 0 }
        assertEquals(other, moved.cornerUvs.filter { it.faceId != 0 })
        assertEquals(before.size, after.size)
        assertEquals(expectedU, after.first().u - before.first().u, 0.0001f)
        assertEquals(expectedV, after.first().v - before.first().v, 0.0001f)
        assert(moved.cornerUvs.all { it.u in 0f..1f && it.v in 0f..1f })
    }

    @Test fun translatesIslandAsAWholeAtUvBounds() {
        val source = MeshOperations.generatePlanarUvs(MeshPrimitiveFactory.create("Cube"))
        val face = source.faces.first()
        val moved = UvEditing.translateFace(source, face.id, 5f, 5f)
        val before = source.cornerUvs.filter { it.faceId == face.id }
        val after = moved.cornerUvs.filter { it.faceId == face.id }
        assertEquals(before.size, after.size)
        assertEquals(1f, after.maxOf { it.u }, 0.0001f)
        assertEquals(1f, after.maxOf { it.v }, 0.0001f)
        assertEquals(source.cornerUvs.filter { it.faceId != face.id }, moved.cornerUvs.filter { it.faceId != face.id })
    }

    @Test fun translatesMultipleSelectedIslandsTogetherAndPreservesOthers() {
        val source = UvEditing.packIslands(
            MeshOperations.generatePlanarUvs(MeshPrimitiveFactory.create("Cube")),
            padding = 0.01f
        )
        val selected = source.faces.take(2).map { it.id }.toSet()
        val beforeSelected = source.cornerUvs.filter { it.faceId in selected }
        val beforeOther = source.cornerUvs.filter { it.faceId !in selected }
        val maxU = beforeSelected.maxOf { it.u }
        val maxV = beforeSelected.maxOf { it.v }
        val expectedU = minOf(0.03f, 1f - maxU)
        val expectedV = minOf(0.02f, 1f - maxV)

        val moved = UvEditing.translateFaces(source, selected, 0.03f, 0.02f)
        val afterSelected = moved.cornerUvs.filter { it.faceId in selected }

        assertEquals(beforeOther, moved.cornerUvs.filter { it.faceId !in selected })
        assertEquals(beforeSelected.size, afterSelected.size)
        beforeSelected.zip(afterSelected).forEach { (before, after) ->
            assertEquals(expectedU, after.u - before.u, 0.0001f)
            assertEquals(expectedV, after.v - before.v, 0.0001f)
        }
        assert(moved.cornerUvs.all { it.u in 0f..1f && it.v in 0f..1f })
    }

    @Test fun rejectsEmptyOrUnknownUvIslandGroup() {
        val source = MeshOperations.generatePlanarUvs(MeshPrimitiveFactory.create("Cube"))
        assertThrows(IllegalArgumentException::class.java) {
            UvEditing.translateFaces(source, emptySet(), 0.1f, 0.1f)
        }
        assertThrows(IllegalArgumentException::class.java) {
            UvEditing.translateFaces(source, setOf(999), 0.1f, 0.1f)
        }
    }

    @Test fun rotatesOnlySelectedFaceIsland() {
        val source = MeshOperations.generatePlanarUvs(MeshPrimitiveFactory.create("Cube"))
        val other = source.cornerUvs.filter { it.faceId != 0 }
        val before = source.cornerUvs.filter { it.faceId == 0 }
        val rotated = UvEditing.rotateFace(source, 0, 90f)
        assertEquals(other, rotated.cornerUvs.filter { it.faceId != 0 })
        assertNotEquals(before, rotated.cornerUvs.filter { it.faceId == 0 })
    }

    @Test fun packsAllFaceIslandsInsideUvSquare() {
        val source = MeshOperations.generatePlanarUvs(MeshPrimitiveFactory.create("Cube"))
        val packed = UvEditing.packIslands(source)
        assertEquals(source.faces.size, packed.faces.size)
        assertEquals(source.vertices.size, packed.vertices.size)
        assertEquals(source.cornerUvs.size, packed.cornerUvs.size)
        assert(packed.cornerUvs.all { it.u in 0f..1f && it.v in 0f..1f })
        assertEquals(source.cornerUvs.map { it.faceId to it.vertexId }, packed.cornerUvs.map { it.faceId to it.vertexId })
    }

    @Test fun packGeneratesMissingUvsAndRejectsInvalidPadding() {
        val source = MeshPrimitiveFactory.create("Cube")
        val packed = UvEditing.packIslands(source)
        assertEquals(source.faces.sumOf { it.vertexIds.size }, packed.cornerUvs.size)
        assertThrows(IllegalArgumentException::class.java) {
            UvEditing.packIslands(source, Float.NaN)
        }
    }

    @Test fun rejectsInvalidRotation() {
        val source = MeshOperations.generatePlanarUvs(MeshPrimitiveFactory.create("Cube"))
        assertThrows(IllegalArgumentException::class.java) {
            UvEditing.rotateFace(source, 0, Float.POSITIVE_INFINITY)
        }
    }

    @Test fun packedUvIslandBoundsDoNotOverlap() {
        val source = MeshOperations.generatePlanarUvs(MeshPrimitiveFactory.create("Cube"))
        val packed = UvEditing.packIslands(source, padding = 0.01f)
        val bounds = packed.faces.map { face ->
            val uvs = packed.cornerUvs.filter { it.faceId == face.id }
            floatArrayOf(
                uvs.minOf { it.u }, uvs.minOf { it.v },
                uvs.maxOf { it.u }, uvs.maxOf { it.v }
            )
        }
        for (i in bounds.indices) {
            for (j in i + 1 until bounds.size) {
                val a = bounds[i]
                val b = bounds[j]
                val separated = a[2] <= b[0] || b[2] <= a[0] ||
                    a[3] <= b[1] || b[3] <= a[1]
                assert(separated) { "Packed UV island bounds $i and $j overlap" }
            }
        }
    }

    @Test fun packsCylinderAndSphereWithoutIslandOverlap() {
        for (primitive in listOf("Cylinder", "UV Sphere")) {
            val source = MeshOperations.generatePlanarUvs(MeshPrimitiveFactory.create(primitive))
            val packed = UvEditing.packIslands(source, padding = 0.002f)
            assert(packed.cornerUvs.all { it.u in 0f..1f && it.v in 0f..1f }) {
                "$primitive produced UVs outside the unit square"
            }
            val bounds = packed.faces.map { face ->
                val uvs = packed.cornerUvs.filter { it.faceId == face.id }
                floatArrayOf(uvs.minOf { it.u }, uvs.minOf { it.v },
                    uvs.maxOf { it.u }, uvs.maxOf { it.v })
            }
            for (i in bounds.indices) for (j in i + 1 until bounds.size) {
                val a = bounds[i]; val b = bounds[j]
                assert(a[2] <= b[0] || b[2] <= a[0] || a[3] <= b[1] || b[3] <= a[1]) {
                    "$primitive UV island bounds $i and $j overlap"
                }
            }
        }
    }
}
