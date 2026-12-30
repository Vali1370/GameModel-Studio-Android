package com.gamemodelstudio

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class GlbExporterTest {
    @Test fun cubeExportsAsValidGlbWithGeometryAndNodeTransform() {
        val project = ProjectDocument(listOf(
            ProjectObject(
                name = "Export Cube",
                mesh = MeshPrimitiveFactory.create("Cube"),
                x = 1.5f, y = -2f, z = 0.25f,
                rotationX = 15f, rotationY = 30f, rotationZ = 5f,
                scaleX = 2f, scaleY = 1f, scaleZ = 0.5f
            )
        ))
        val glb = GlbExporter.export(project)
        val header = ByteBuffer.wrap(glb).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0x46546C67, header.int)
        assertEquals(2, header.int)
        assertEquals(glb.size, header.int)
        val jsonLength = header.int
        assertEquals(0x4E4F534A, header.int)
        val jsonBytes = ByteArray(jsonLength)
        header.get(jsonBytes)
        val root = JSONObject(String(jsonBytes, Charsets.UTF_8).trimEnd(' '))
        assertEquals("2.0", root.getJSONObject("asset").getString("version"))
        assertEquals(1, root.getJSONArray("meshes").length())
        assertEquals(1, root.getJSONArray("nodes").length())
        val node = root.getJSONArray("nodes").getJSONObject(0)
        assertEquals("Export Cube", node.getString("name"))
        assertEquals(1.5, node.getJSONArray("translation").getDouble(0), 0.0001)
        assertEquals(-2.0, node.getJSONArray("translation").getDouble(1), 0.0001)
        assertEquals(2.0, node.getJSONArray("scale").getDouble(0), 0.0001)
        assertEquals(3, root.getJSONArray("bufferViews").length())
        assertEquals(36, root.getJSONArray("accessors").getJSONObject(2).getInt("count"))
        assertTrue(node.getJSONArray("rotation").getDouble(3) in -1.0..1.0)
        val binaryLength = header.int
        assertEquals(0x004E4942, header.int)
        assertEquals(glb.size, 12 + 8 + jsonLength + 8 + binaryLength)
    }

    @Test fun concavePolygonExportsThreeTriangles() {
        val vertices = listOf(
            MeshVertex(1, MeshVec3(0f, 0f, 0f)),
            MeshVertex(2, MeshVec3(2f, 0f, 0f)),
            MeshVertex(3, MeshVec3(2f, 2f, 0f)),
            MeshVertex(4, MeshVec3(1f, 1f, 0f)),
            MeshVertex(5, MeshVec3(0f, 2f, 0f))
        )
        val mesh = MeshData(vertices, listOf(MeshFace(1, listOf(1, 2, 3, 4, 5))))
        val glb = GlbExporter.export(ProjectDocument(listOf(ProjectObject("Concave", mesh))))
        val buffer = ByteBuffer.wrap(glb).order(ByteOrder.LITTLE_ENDIAN)
        buffer.position(12)
        val jsonLength = buffer.int
        buffer.int
        val bytes = ByteArray(jsonLength)
        buffer.get(bytes)
        val root = JSONObject(String(bytes, Charsets.UTF_8).trimEnd(' '))
        assertEquals(9, root.getJSONArray("accessors").getJSONObject(2).getInt("count"))
    }

    @Test fun rejectsNonFiniteVertexCoordinates() {
        val mesh = MeshData(
            listOf(
                MeshVertex(1, MeshVec3(Float.NaN, 0f, 0f)),
                MeshVertex(2, MeshVec3(1f, 0f, 0f)),
                MeshVertex(3, MeshVec3(0f, 1f, 0f))
            ),
            listOf(MeshFace(1, listOf(1, 2, 3)))
        )
        assertThrows(IllegalArgumentException::class.java) {
            GlbExporter.export(ProjectDocument(listOf(ProjectObject("Invalid mesh", mesh))))
        }
    }

    @Test fun rejectsNonFiniteObjectTransforms() {
        val item = ProjectObject(
            name = "Invalid transform",
            mesh = MeshPrimitiveFactory.create("Cube"),
            x = Float.POSITIVE_INFINITY
        )
        assertThrows(IllegalArgumentException::class.java) {
            GlbExporter.export(ProjectDocument(listOf(item)))
        }
    }

    @Test fun exportsSeparatePbrMaterialsForEachObject() {
        val project = ProjectDocument(listOf(
            ProjectObject("Red", MeshPrimitiveFactory.create("Cube"),
                colorR = 0.9f, colorG = 0.1f, colorB = 0.2f, metallic = 0.7f, roughness = 0.25f),
            ProjectObject("Blue", MeshPrimitiveFactory.create("Cube"),
                colorR = 0.1f, colorG = 0.2f, colorB = 0.9f, metallic = 0.1f, roughness = 0.8f)
        ))
        val glb = GlbExporter.export(project)
        val buffer = ByteBuffer.wrap(glb).order(ByteOrder.LITTLE_ENDIAN)
        buffer.position(12)
        val jsonLength = buffer.int
        buffer.int
        val bytes = ByteArray(jsonLength)
        buffer.get(bytes)
        val root = JSONObject(String(bytes, Charsets.UTF_8).trimEnd(' '))
        val materials = root.getJSONArray("materials")
        assertEquals(2, materials.length())
        assertEquals(0.9, materials.getJSONObject(0).getJSONObject("pbrMetallicRoughness")
            .getJSONArray("baseColorFactor").getDouble(0), 0.0001)
        assertEquals(0.25, materials.getJSONObject(0).getJSONObject("pbrMetallicRoughness")
            .getDouble("roughnessFactor"), 0.0001)
        assertEquals(1, root.getJSONArray("meshes").getJSONObject(1)
            .getJSONArray("primitives").getJSONObject(0).getInt("material"))
    }

    @Test fun rejectsOutOfRangeMaterialValues() {
        val item = ProjectObject("Bad material", MeshPrimitiveFactory.create("Cube"), colorR = 1.5f)
        assertThrows(IllegalArgumentException::class.java) {
            GlbExporter.export(ProjectDocument(listOf(item)))
        }
    }

    @Test fun texturedObjectExportsEmbeddedJpegAndTexcoordAccessor() {
        val jpeg = java.util.Base64.getEncoder().encodeToString(byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte()
        ))
        val mesh = MeshPrimitiveFactory.create("Cube")
        val project = ProjectDocument(listOf(ProjectObject(
            name = "Textured Cube", mesh = mesh, textureData = jpeg
        )))
        val glb = GlbExporter.export(project)
        val buffer = ByteBuffer.wrap(glb).order(ByteOrder.LITTLE_ENDIAN)
        buffer.position(12)
        val jsonLength = buffer.int
        buffer.int
        val jsonBytes = ByteArray(jsonLength)
        buffer.get(jsonBytes)
        val root = JSONObject(String(jsonBytes, Charsets.UTF_8).trimEnd(' '))
        val primitive = root.getJSONArray("meshes").getJSONObject(0)
            .getJSONArray("primitives").getJSONObject(0)
        val uvAccessorIndex = primitive.getJSONObject("attributes").getInt("TEXCOORD_0")
        val uvAccessor = root.getJSONArray("accessors").getJSONObject(uvAccessorIndex)
        assertEquals("VEC2", uvAccessor.getString("type"))
        assertEquals(36, uvAccessor.getInt("count"))
        assertEquals("image/jpeg", root.getJSONArray("images").getJSONObject(0).getString("mimeType"))
        assertEquals(0, root.getJSONArray("textures").getJSONObject(0).getInt("source"))
        val sampler = root.getJSONArray("samplers").getJSONObject(0)
        assertEquals(33071, sampler.getInt("wrapS"))
        assertEquals(33071, sampler.getInt("wrapT"))
        assertEquals(0, root.getJSONArray("materials").getJSONObject(0)
            .getJSONObject("pbrMetallicRoughness").getJSONObject("baseColorTexture").getInt("index"))
        assertTrue(root.getJSONArray("bufferViews").length() >= 5)
    }

    @Test fun rejectsMalformedEmbeddedTextureData() {
        val item = ProjectObject(
            "Bad texture", MeshPrimitiveFactory.create("Cube"), textureData = "not-base64!"
        )
        assertThrows(IllegalArgumentException::class.java) {
            GlbExporter.export(ProjectDocument(listOf(item)))
        }
    }


    @Test fun exportsTextureScaleAndVerticalFlipInUvCoordinates() {
        val jpeg = java.util.Base64.getEncoder().encodeToString(byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte()
        ))
        val mesh = MeshPrimitiveFactory.create("Cube")
        val withUvs = MeshOperations.generatePlanarUvs(mesh)
        val item = ProjectObject(
            name = "Mapped texture", mesh = withUvs, textureData = jpeg,
            textureScale = 2f, textureFlipV = true
        )
        val glb = GlbExporter.export(ProjectDocument(listOf(item)))
        val buffer = ByteBuffer.wrap(glb).order(ByteOrder.LITTLE_ENDIAN)
        buffer.position(12)
        val jsonLength = buffer.int
        buffer.int
        val jsonBytes = ByteArray(jsonLength)
        buffer.get(jsonBytes)
        val root = JSONObject(String(jsonBytes, Charsets.UTF_8).trimEnd(' '))
        val primitive = root.getJSONArray("meshes").getJSONObject(0)
            .getJSONArray("primitives").getJSONObject(0)
        val uvAccessor = root.getJSONArray("accessors")
            .getJSONObject(primitive.getJSONObject("attributes").getInt("TEXCOORD_0"))
        val uvView = root.getJSONArray("bufferViews").getJSONObject(uvAccessor.getInt("bufferView"))
        val binStart = 12 + 8 + ((jsonLength + 3) and -4) + 8
        val uvStart = binStart + uvView.getInt("byteOffset")
        val uvs = ByteBuffer.wrap(glb).order(ByteOrder.LITTLE_ENDIAN)
        uvs.position(uvStart)
        val exportedU = mutableListOf<Float>()
        val exportedV = mutableListOf<Float>()
        repeat(uvAccessor.getInt("count")) {
            exportedU += uvs.float
            exportedV += uvs.float
        }
        assertEquals(-0.5f, exportedU.minOrNull() ?: 0f, 0.0001f)
        assertEquals(1.5f, exportedU.maxOrNull() ?: 0f, 0.0001f)
        assertEquals(0f, exportedV.minOrNull() ?: -1f, 0.0001f)
        assertEquals(1f, exportedV.maxOrNull() ?: 0f, 0.0001f)
    }


}
