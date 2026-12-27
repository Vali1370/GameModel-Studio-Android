package com.gamemodelstudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ProjectCodecTest {
    @Test fun roundTripPreservesMeshIdsGeometryAndObjectTransforms() {
        val mesh = MeshOperations.extrudeFace(MeshPrimitiveFactory.create("Cube"), 0, 0.4f)
        val project = ProjectDocument(
            objects = listOf(
                ProjectObject(
                    name = "Edited Cube", mesh = mesh,
                    x = 1.25f, y = -2f, z = 0.5f,
                    rotationX = 12f, rotationY = 45f, rotationZ = -8f,
                    scaleX = 1.2f, scaleY = 0.8f, scaleZ = 1.1f,
                    colorR = 0.91f, colorG = 0.22f, colorB = 0.34f,
                    metallic = 0.75f, roughness = 0.31f
                ),
                ProjectObject("Empty", MeshData(emptyList(), emptyList()))
            ),
            selectedObjectIndex = 1
        )

        val decoded = ProjectCodec.decode(ProjectCodec.encode(project))
        assertEquals(1, decoded.selectedObjectIndex)
        assertEquals(project.objects.size, decoded.objects.size)
        val original = project.objects.first()
        val restored = decoded.objects.first()
        assertEquals(original.name, restored.name)
        assertEquals(original.mesh.vertices, restored.mesh.vertices)
        assertEquals(original.mesh.faces, restored.mesh.faces)
        assertEquals(original.x, restored.x, 0f)
        assertEquals(original.y, restored.y, 0f)
        assertEquals(original.rotationY, restored.rotationY, 0f)
        assertEquals(original.scaleX, restored.scaleX, 0f)
        assertEquals(original.colorR, restored.colorR, 0f)
        assertEquals(original.colorG, restored.colorG, 0f)
        assertEquals(original.colorB, restored.colorB, 0f)
        assertEquals(original.metallic, restored.metallic, 0f)
        assertEquals(original.roughness, restored.roughness, 0f)
        MeshTopology(restored.mesh)
    }

    @Test fun emptySceneRoundTrips() {
        val decoded = ProjectCodec.decode(ProjectCodec.encode(ProjectDocument(emptyList())))
        assertEquals(0, decoded.objects.size)
        assertEquals(0, decoded.selectedObjectIndex)
    }

    @Test fun rejectsUnknownFormatVersionAndInvalidSelection() {
        assertThrows(IllegalArgumentException::class.java) {
            ProjectCodec.decode("""{"format":"other","version":1,"objects":[]}""")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ProjectCodec.decode("""{"format":"gamemodelstudio","version":99,"objects":[]}""")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ProjectCodec.encode(ProjectDocument(listOf(
                ProjectObject("Cube", MeshPrimitiveFactory.create("Cube"))
            ), selectedObjectIndex = 3))
        }
    }

}
